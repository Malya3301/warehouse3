-- Earlier movements have no reliable historical price.
ALTER TABLE movements
    ADD COLUMN unit_cost NUMERIC(12, 2),
    ADD CONSTRAINT ck_movements_unit_cost_non_negative CHECK (unit_cost >= 0);
