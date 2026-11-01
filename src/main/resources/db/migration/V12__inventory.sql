CREATE SEQUENCE inventory_number_seq START WITH 1 INCREMENT BY 1;

CREATE TABLE inventories (
    id BIGSERIAL PRIMARY KEY,
    number BIGINT NOT NULL UNIQUE DEFAULT nextval('inventory_number_seq'),
    area_type VARCHAR(20) NOT NULL CHECK (area_type IN ('CELL', 'SHELF', 'RACK', 'WAREHOUSE')),
    area_id BIGINT NOT NULL,
    area_rack_code VARCHAR(10),
    area_shelf_number INTEGER,
    status VARCHAR(20) NOT NULL CHECK (status IN ('DRAFT', 'COUNTING', 'REVIEW', 'POSTED', 'CANCELLED')),
    blind BOOLEAN NOT NULL DEFAULT TRUE,
    created_by BIGINT NOT NULL REFERENCES app_users(id),
    started_by BIGINT REFERENCES app_users(id),
    approved_by BIGINT REFERENCES app_users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    started_at TIMESTAMPTZ,
    review_at TIMESTAMPTZ,
    posted_at TIMESTAMPTZ,
    cancelled_at TIMESTAMPTZ,
    comment TEXT
);
CREATE INDEX idx_inventories_status ON inventories(status);

CREATE TABLE inventory_reasons (
    id BIGSERIAL PRIMARY KEY,
    code VARCHAR(30) NOT NULL UNIQUE,
    name VARCHAR(100) NOT NULL UNIQUE,
    active BOOLEAN NOT NULL DEFAULT TRUE
);
INSERT INTO inventory_reasons(code, name) VALUES
    ('SORTING', 'Пересорт'),
    ('ACCOUNTING_ERROR', 'Ошибка учёта'),
    ('DEFECT', 'Брак'),
    ('LOSS', 'Потеря'),
    ('FOUND', 'Найдено'),
    ('OTHER', 'Прочее');

CREATE TABLE inventory_cells (
    id BIGSERIAL PRIMARY KEY,
    inventory_id BIGINT NOT NULL REFERENCES inventories(id),
    location_id BIGINT NOT NULL REFERENCES locations(id),
    counted BOOLEAN NOT NULL DEFAULT FALSE,
    counted_by BIGINT REFERENCES app_users(id),
    counted_at TIMESTAMPTZ,
    excluded BOOLEAN NOT NULL DEFAULT FALSE,
    exclusion_comment TEXT,
    CONSTRAINT uq_inventory_cell UNIQUE(inventory_id, location_id),
    CONSTRAINT ck_inventory_cell_exclusion CHECK (NOT excluded OR (exclusion_comment IS NOT NULL AND length(trim(exclusion_comment)) > 0))
);
CREATE INDEX idx_inventory_cells_location ON inventory_cells(location_id);

CREATE TABLE inventory_lines (
    id BIGSERIAL PRIMARY KEY,
    inventory_id BIGINT NOT NULL REFERENCES inventories(id),
    location_id BIGINT NOT NULL REFERENCES locations(id),
    variant_id BIGINT NOT NULL REFERENCES variants(id),
    expected_qty INTEGER NOT NULL CHECK (expected_qty >= 0),
    counted_qty INTEGER NOT NULL DEFAULT 0 CHECK (counted_qty >= 0),
    diff INTEGER NOT NULL DEFAULT 0,
    reason_id BIGINT REFERENCES inventory_reasons(id),
    comment TEXT,
    CONSTRAINT uq_inventory_line UNIQUE(inventory_id, location_id, variant_id)
);
CREATE INDEX idx_inventory_lines_inventory ON inventory_lines(inventory_id);

CREATE TABLE inventory_scans (
    id BIGSERIAL PRIMARY KEY,
    inventory_id BIGINT NOT NULL REFERENCES inventories(id),
    location_id BIGINT NOT NULL REFERENCES locations(id),
    variant_id BIGINT NOT NULL REFERENCES variants(id),
    delta INTEGER NOT NULL,
    manual BOOLEAN NOT NULL DEFAULT FALSE,
    previous_qty INTEGER,
    user_id BIGINT NOT NULL REFERENCES app_users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    cancelled BOOLEAN NOT NULL DEFAULT FALSE,
    reverses_scan_id BIGINT REFERENCES inventory_scans(id)
);
CREATE INDEX idx_inventory_scans_inventory_created ON inventory_scans(inventory_id, created_at DESC, id DESC);

ALTER TABLE operations ADD COLUMN inventory_id BIGINT REFERENCES inventories(id);
CREATE INDEX idx_operations_inventory ON operations(inventory_id);
