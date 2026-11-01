ALTER TABLE colors
    ADD COLUMN hex VARCHAR(7),
    ADD COLUMN color_group VARCHAR(20) NOT NULL DEFAULT 'REGULAR',
    ADD COLUMN sort_order INTEGER,
    ADD COLUMN short_name VARCHAR(50);

UPDATE colors SET hex = CASE
    WHEN lower(code) IN ('c1', 'black', 'черный', 'ч') OR name ILIKE '%чёрн%' OR name ILIKE '%черн%' THEN '#222222'
    WHEN name ILIKE '%корич%' THEN '#795548'
    WHEN name ILIKE '%золот%' THEN '#D4AF37'
    WHEN name ILIKE '%серебр%' THEN '#C0C0C0'
    WHEN name ILIKE '%прозрач%' THEN '#E8F4F8'
    WHEN name ILIKE '%ганмет%' THEN '#55565A'
    WHEN name ILIKE '%бронз%' THEN '#CD7F32'
    ELSE '#808080' END;
UPDATE colors SET color_group = 'METAL' WHERE name ILIKE '%золот%' OR name ILIKE '%серебр%'
    OR name ILIKE '%ганмет%' OR name ILIKE '%бронз%' OR name ILIKE '%медн%';
UPDATE colors SET color_group = 'TRANSPARENT' WHERE name ILIKE '%прозрач%';
ALTER TABLE colors ALTER COLUMN hex SET NOT NULL;
ALTER TABLE colors ADD CONSTRAINT ck_colors_hex CHECK (hex ~ '^#[0-9A-Fa-f]{6}$');
ALTER TABLE colors ADD CONSTRAINT ck_colors_group CHECK (color_group IN ('REGULAR', 'METAL', 'TRANSPARENT'));

CREATE TABLE color_finishes (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(50) NOT NULL UNIQUE,
    sort_order INTEGER NOT NULL,
    is_default BOOLEAN NOT NULL DEFAULT FALSE,
    active BOOLEAN NOT NULL DEFAULT TRUE
);
INSERT INTO color_finishes(name, sort_order, is_default, active) VALUES
    ('Глянцевый', 0, TRUE, TRUE), ('Матовый', 1, FALSE, TRUE),
    ('Прозрачный', 2, FALSE, TRUE), ('Металлик', 3, FALSE, TRUE);
CREATE UNIQUE INDEX uq_color_finish_default ON color_finishes(is_default) WHERE is_default;

INSERT INTO colors(code, name, hex, color_group)
SELECT seed.code, seed.name, seed.hex, seed.color_group
FROM (VALUES
    ('SILVER', 'Серебряный', '#C0C0C0', 'METAL'),
    ('COPPER', 'Медный', '#B87333', 'METAL'),
    ('GOLD', 'Золотой', '#D4AF37', 'METAL'),
    ('TRANSPARENT', 'Прозрачный', '#E8F4F8', 'TRANSPARENT')
) AS seed(code, name, hex, color_group)
WHERE NOT EXISTS (SELECT 1 FROM colors c WHERE lower(c.name) = lower(seed.name))
  AND NOT EXISTS (SELECT 1 FROM colors c WHERE c.code = seed.code);

CREATE TABLE variant_colors (
    id BIGSERIAL PRIMARY KEY,
    variant_id BIGINT NOT NULL REFERENCES variants(id),
    color_id BIGINT NOT NULL REFERENCES colors(id),
    finish_id BIGINT NOT NULL REFERENCES color_finishes(id),
    position INTEGER NOT NULL DEFAULT 0,
    CONSTRAINT uq_variant_colors_pair UNIQUE (variant_id, color_id, finish_id),
    CONSTRAINT ck_variant_colors_position CHECK (position >= 0)
);
CREATE INDEX idx_variant_colors_color ON variant_colors(color_id);

ALTER TABLE variants ADD COLUMN colors_key VARCHAR(1000);
INSERT INTO variant_colors(variant_id, color_id, finish_id, position)
SELECT v.id, v.color_id, f.id, 0
FROM variants v CROSS JOIN color_finishes f
WHERE f.is_default;
UPDATE variants v SET colors_key = vc.color_id::text || ':' || vc.finish_id::text
FROM variant_colors vc WHERE vc.variant_id = v.id;
ALTER TABLE variants ALTER COLUMN colors_key SET NOT NULL;
DO $$
DECLARE old_constraint TEXT;
BEGIN
    SELECT conname INTO old_constraint
    FROM pg_constraint
    WHERE conrelid = 'variants'::regclass AND contype = 'u'
      AND pg_get_constraintdef(oid) LIKE 'UNIQUE (model_id, color_id, size_lens, size_bridge, size_temple)%';
    IF old_constraint IS NOT NULL THEN
        EXECUTE format('ALTER TABLE variants DROP CONSTRAINT %I', old_constraint);
    END IF;
END $$;
ALTER TABLE variants ADD CONSTRAINT uq_variants_model_size_colors
    UNIQUE (model_id, size_lens, size_bridge, size_temple, colors_key);
