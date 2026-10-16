-- Добавляем поля для стеллажей и ячеек
ALTER TABLE locations ADD COLUMN IF NOT EXISTS rack_code VARCHAR(10);
ALTER TABLE locations ADD COLUMN IF NOT EXISTS shelf_number INT;
ALTER TABLE locations ADD COLUMN IF NOT EXISTS cell_number INT;

-- Для чемоданов обнуляем полки и ячейки
UPDATE locations SET shelf_number = 0, cell_number = 0 WHERE type = 'SUITCASE';

-- Уникальный индекс для ячеек (чтобы не было дубликатов)
CREATE UNIQUE INDEX IF NOT EXISTS idx_locations_unique_cell
    ON locations (warehouse_id, COALESCE(rack_code, ''), shelf_number, cell_number)
    WHERE type = 'SHELF' AND cell_number > 0;