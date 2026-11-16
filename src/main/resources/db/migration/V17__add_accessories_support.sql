-- Миграция 17: Поддержка аксессуаров (платки, мешки, футляры и т.д.)
-- Аксессуары хранятся как варианты (variants) с флагом is_accessory = true.
-- Это позволяет переиспользовать всю инфраструктуру: остатки, движения, выгрузку, сканер.

-- 1. Справочник типов аксессуаров
CREATE TABLE accessory_types (
                                 id BIGSERIAL PRIMARY KEY,
                                 name VARCHAR(100) NOT NULL UNIQUE,
                                 is_archived BOOLEAN NOT NULL DEFAULT false
);

-- 2. Справочник материалов аксессуаров (отдельный от материалов оправ)
CREATE TABLE accessory_materials (
                                     id BIGSERIAL PRIMARY KEY,
                                     name VARCHAR(100) NOT NULL UNIQUE,
                                     is_archived BOOLEAN NOT NULL DEFAULT false
);

-- 3. Sequence для штрихкодов аксессуаров (начинается с 4000001)
CREATE SEQUENCE accessory_barcode_seq START WITH 4000001 INCREMENT BY 1;

-- 4. Добавляем поля в таблицу variants
ALTER TABLE variants ADD COLUMN is_accessory BOOLEAN NOT NULL DEFAULT false;
ALTER TABLE variants ADD COLUMN accessory_type_id BIGINT REFERENCES accessory_types(id);
ALTER TABLE variants ADD COLUMN accessory_material_id BIGINT REFERENCES accessory_materials(id);
-- Прямая ссылка на бренд для аксессуаров (у оправ бренд берётся через model_id -> frame_models.brand_id)
ALTER TABLE variants ADD COLUMN brand_id BIGINT REFERENCES brands(id);

-- 5. Делаем model_id опциональным (для аксессуаров он не нужен)
ALTER TABLE variants ALTER COLUMN model_id DROP NOT NULL;

-- 6. Заменяем старое уникальное ограничение на пару частичных индексов.
-- Старое ограничение не умело работать с NULL в model_id и не знало про аксессуары.
ALTER TABLE variants DROP CONSTRAINT IF EXISTS uq_variants_model_size_colors;

-- Страховка от «полу-записей»: оправа обязана иметь model_id, аксессуар — accessory_type_id
ALTER TABLE variants ADD CONSTRAINT uq_variants_unique_sku
    CHECK (
        (is_accessory = false AND model_id IS NOT NULL) OR
        (is_accessory = true AND accessory_type_id IS NOT NULL)
        );

-- Уникальный индекс для оправ (только среди не-аксессуаров)
CREATE UNIQUE INDEX uq_variants_frame_unique
    ON variants (model_id, size_lens, size_bridge, size_temple, colors_key)
    WHERE is_accessory = false;

-- Уникальный индекс для аксессуаров: бренд + тип + цвета (только среди аксессуаров)
CREATE UNIQUE INDEX uq_variants_accessory_unique
    ON variants (brand_id, accessory_type_id, colors_key)
    WHERE is_accessory = true;

-- 7. Индексы для быстрого поиска
CREATE INDEX idx_variants_is_accessory ON variants(is_accessory);
CREATE INDEX idx_variants_accessory_type ON variants(accessory_type_id) WHERE accessory_type_id IS NOT NULL;
CREATE INDEX idx_variants_brand ON variants(brand_id) WHERE brand_id IS NOT NULL;

COMMENT ON COLUMN variants.is_accessory IS 'true = аксессуар (платок, мешок), false = оправа';
COMMENT ON COLUMN variants.accessory_type_id IS 'Тип аксессуара (только для is_accessory = true)';
COMMENT ON COLUMN variants.accessory_material_id IS 'Материал аксессуара (опционально)';
COMMENT ON COLUMN variants.brand_id IS 'Бренд аксессуара (только для is_accessory = true)';