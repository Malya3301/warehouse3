-- Журнал изменений вариантов и псевдонимы штрихкодов.
-- Только новые таблицы и индексы: существующие данные и их ограничения не меняются.

CREATE TABLE variant_changes (
    id BIGSERIAL PRIMARY KEY,
    variant_id BIGINT NOT NULL REFERENCES variants(id),
    user_id BIGINT NOT NULL REFERENCES app_users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    field VARCHAR(50) NOT NULL,
    old_value TEXT,
    new_value TEXT,
    batch_id VARCHAR(40),
    reason TEXT
);
CREATE INDEX idx_variant_changes_variant_created ON variant_changes(variant_id, created_at DESC, id DESC);
CREATE INDEX idx_variant_changes_batch ON variant_changes(batch_id) WHERE batch_id IS NOT NULL;

CREATE TABLE variant_barcode_aliases (
    id BIGSERIAL PRIMARY KEY,
    barcode VARCHAR(20) NOT NULL UNIQUE,
    variant_id BIGINT NOT NULL REFERENCES variants(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_variant_barcode_aliases_variant ON variant_barcode_aliases(variant_id);
