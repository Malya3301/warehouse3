-- Инвентаризация в мягком режиме: движения не блокируются, а фиксируются.
ALTER TABLE inventory_cells
    ADD COLUMN count_started_at TIMESTAMPTZ,
    ADD COLUMN had_movements_during_count BOOLEAN NOT NULL DEFAULT FALSE;

CREATE INDEX idx_inventory_cells_active_movement
    ON inventory_cells(location_id, inventory_id)
    INCLUDE (had_movements_during_count)
    WHERE NOT excluded AND count_started_at IS NOT NULL AND counted = FALSE;
