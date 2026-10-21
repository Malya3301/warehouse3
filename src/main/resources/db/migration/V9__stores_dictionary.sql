-- V9: магазины становятся полноценным справочником (шаг «Справочники»).
-- Таблица stores уже существует с V3 (id, name, address, contact_info), поэтому
-- добавляем только недостающие поля. Физического удаления нет: архив — флаг.

ALTER TABLE stores ADD COLUMN IF NOT EXISTS phone VARCHAR(50);
ALTER TABLE stores ADD COLUMN IF NOT EXISTS note TEXT;
ALTER TABLE stores ADD COLUMN IF NOT EXISTS is_archived BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE stores ADD COLUMN IF NOT EXISTS created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW();

-- Название уникально среди активных магазинов, без учёта регистра.
-- Частичный индекс: архивные магазины название не занимают — можно завести магазин
-- с тем же названием заново, если старый закрылся.
-- Перед созданием индекса снимаем регистр у возможных дублей не нужно: при наличии
-- дублей миграция упадёт с понятной ошибкой, дубликаты в пустой БД отсутствуют.
CREATE UNIQUE INDEX IF NOT EXISTS uq_stores_name_active
    ON stores (LOWER(name))
    WHERE is_archived = FALSE;
