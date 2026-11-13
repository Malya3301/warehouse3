-- Миграция 16: Добавление признака "солнцезащитные очки" для моделей оправ.
-- Поле добавляется со значением по умолчанию false, чтобы существующие записи
-- не нарушали ограничение NOT NULL.

ALTER TABLE frame_models
    ADD COLUMN is_sunglasses BOOLEAN NOT NULL DEFAULT false;

COMMENT ON COLUMN frame_models.is_sunglasses IS 'Признак того, что модель является солнцезащитными очками';