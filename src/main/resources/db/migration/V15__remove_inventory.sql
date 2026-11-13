-- Удаление подсистемы инвентаризации. Существующие операции и движения не меняются:
-- они остаются источником остатков и данными для сверки.
ALTER TABLE operations DROP COLUMN IF EXISTS inventory_id;
DROP TABLE IF EXISTS inventory_scans;
DROP TABLE IF EXISTS inventory_lines;
DROP TABLE IF EXISTS inventory_cells;
DROP TABLE IF EXISTS inventories;
DROP TABLE IF EXISTS inventory_reasons;
DROP SEQUENCE IF EXISTS inventory_number_seq;
