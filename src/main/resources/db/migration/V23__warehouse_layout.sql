ALTER TABLE warehouses ADD COLUMN is_archived boolean NOT NULL DEFAULT false;
CREATE SEQUENCE seq_barcode_suitcase_layout START WITH 3000000 MAXVALUE 3999999;
SELECT setval('seq_barcode_suitcase_layout',
              COALESCE(MAX(barcode::bigint) + 1, 3000000), false)
FROM locations WHERE barcode ~ '^3[0-9]{6}$';
ALTER TABLE locations ADD COLUMN archived_by_resize boolean NOT NULL DEFAULT false;
