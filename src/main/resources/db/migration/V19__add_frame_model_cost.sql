ALTER TABLE frame_models
    ADD COLUMN cost NUMERIC(12, 2),
    ADD CONSTRAINT ck_frame_models_cost_non_negative
        CHECK (cost IS NULL OR cost >= 0);
