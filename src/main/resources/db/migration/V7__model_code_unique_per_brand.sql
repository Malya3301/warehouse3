-- V7: код модели уникален в рамках бренда, артикул удалён.
-- Сейчас в БД нет дублей code между брендами, поэтому миграция безопасна.
ALTER TABLE frame_models DROP CONSTRAINT IF EXISTS models_code_key;
ALTER TABLE frame_models ADD CONSTRAINT uq_frame_models_brand_code UNIQUE (brand_id, code);
ALTER TABLE frame_models DROP COLUMN IF EXISTS factory_article;
