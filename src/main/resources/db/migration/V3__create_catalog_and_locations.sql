-- ==========================================
-- СПРАВОЧНИКИ
-- ==========================================

CREATE TABLE colors (
                        id BIGSERIAL PRIMARY KEY,
                        code VARCHAR(50) NOT NULL UNIQUE,
                        name VARCHAR(50) NOT NULL,
                        is_archived BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE TABLE materials (
                           id BIGSERIAL PRIMARY KEY,
                           name VARCHAR(50) NOT NULL UNIQUE,
                           is_archived BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE TABLE shapes (
                        id BIGSERIAL PRIMARY KEY,
                        name VARCHAR(50) NOT NULL UNIQUE,
                        is_archived BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE TABLE genders (
                         id BIGSERIAL PRIMARY KEY,
                         name VARCHAR(20) NOT NULL UNIQUE,
                         is_archived BOOLEAN NOT NULL DEFAULT FALSE
);

-- ==========================================
-- КАТАЛОГ
-- ==========================================

CREATE TABLE brands (
                        id BIGSERIAL PRIMARY KEY,
                        name VARCHAR(100) NOT NULL UNIQUE,
                        is_archived BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE SEQUENCE seq_model_code START WITH 1 INCREMENT BY 1;

CREATE TABLE models (
                        id BIGSERIAL PRIMARY KEY,
                        brand_id BIGINT NOT NULL REFERENCES brands(id),
                        code VARCHAR(20) NOT NULL UNIQUE,
                        factory_article VARCHAR(100),
                        gender_id BIGINT REFERENCES genders(id),
                        material_id BIGINT REFERENCES materials(id),
                        shape_id BIGINT REFERENCES shapes(id),
                        photo_path VARCHAR(500),
                        is_archived BOOLEAN NOT NULL DEFAULT FALSE
);

-- Штрихкоды: 1xxxxxxx для вариантов, 2xxxxxxx для полок, 3xxxxxxx для чемоданов
CREATE SEQUENCE seq_barcode_variant START WITH 1000000 INCREMENT BY 1;
CREATE SEQUENCE seq_barcode_location START WITH 2000000 INCREMENT BY 1;

CREATE TABLE variants (
                          id BIGSERIAL PRIMARY KEY,
                          model_id BIGINT NOT NULL REFERENCES models(id),
                          color_id BIGINT NOT NULL REFERENCES colors(id),
                          size_lens INT NOT NULL,
                          size_bridge INT NOT NULL,
                          size_temple INT NOT NULL,
                          barcode VARCHAR(20) UNIQUE NOT NULL,
                          is_archived BOOLEAN NOT NULL DEFAULT FALSE,
                          UNIQUE(model_id, color_id, size_lens, size_bridge, size_temple)
);

CREATE INDEX idx_variants_barcode ON variants(barcode);

-- ==========================================
-- ПОЛЬЗОВАТЕЛИ И МАГАЗИНЫ
-- ==========================================

ALTER TABLE app_users ADD COLUMN IF NOT EXISTS is_active BOOLEAN NOT NULL DEFAULT TRUE;

CREATE TABLE stores (
                        id BIGSERIAL PRIMARY KEY,
                        name VARCHAR(255) NOT NULL,
                        address TEXT,
                        contact_info VARCHAR(255)
);

-- ==========================================
-- ЛОКАЦИИ
-- ==========================================

CREATE TABLE warehouses (
                            id BIGSERIAL PRIMARY KEY,
                            name VARCHAR(100) NOT NULL,
                            type VARCHAR(20) NOT NULL
);

CREATE TABLE locations (
                           id BIGSERIAL PRIMARY KEY,
                           warehouse_id BIGINT NOT NULL REFERENCES warehouses(id),
                           code VARCHAR(50) NOT NULL UNIQUE,
                           type VARCHAR(20) NOT NULL,
                           name VARCHAR(255),
                           barcode VARCHAR(20) UNIQUE NOT NULL,
                           responsible_user_id BIGINT REFERENCES app_users(id),
                           is_archived BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE INDEX idx_locations_barcode ON locations(barcode);

-- ==========================================
-- УЧЁТ ОСТАТКОВ
-- ==========================================

CREATE TABLE operations (
                            id BIGSERIAL PRIMARY KEY,
                            type VARCHAR(30) NOT NULL,
                            created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
                            user_id BIGINT NOT NULL REFERENCES app_users(id),
                            store_id BIGINT REFERENCES stores(id),
                            location_from_id BIGINT REFERENCES locations(id),
                            location_to_id BIGINT REFERENCES locations(id),
                            comment TEXT,
                            reason VARCHAR(255),
                            reverses_id BIGINT REFERENCES operations(id)
);

CREATE INDEX idx_operations_type ON operations(type);
CREATE INDEX idx_operations_created_at ON operations(created_at);

CREATE TABLE movements (
                           id BIGSERIAL PRIMARY KEY,
                           operation_id BIGINT NOT NULL REFERENCES operations(id),
                           variant_id BIGINT NOT NULL REFERENCES variants(id),
                           location_id BIGINT NOT NULL REFERENCES locations(id),
                           delta INT NOT NULL
);

CREATE INDEX idx_movements_variant ON movements(variant_id);
CREATE INDEX idx_movements_location ON movements(location_id);

CREATE TABLE stock (
                       id BIGSERIAL PRIMARY KEY,
                       variant_id BIGINT NOT NULL REFERENCES variants(id),
                       location_id BIGINT NOT NULL REFERENCES locations(id),
                       qty INT NOT NULL DEFAULT 0,
                       UNIQUE(variant_id, location_id),
                       CONSTRAINT chk_stock_qty_positive CHECK (qty >= 0)
);

CREATE INDEX idx_stock_variant ON stock(variant_id);
CREATE INDEX idx_stock_location ON stock(location_id);

-- ==========================================
-- НАЧАЛЬНЫЕ ДАННЫЕ (seed)
-- ==========================================

INSERT INTO genders (name) VALUES ('Мужские'), ('Женские'), ('Унисекс');

INSERT INTO materials (name) VALUES ('Металл'), ('Пластик'), ('Титан'), ('Комбо'), ('Ацетат');

INSERT INTO shapes (name) VALUES ('Прямоугольные'), ('Круглые'), ('Овальные'), ('Авиатор'),
                                 ('Кошачий глаз'), ('Квадратные'), ('Бабочка');

INSERT INTO colors (code, name) VALUES
                                    ('C1', 'Чёрный'), ('C2', 'Коричневый'), ('C3', 'Золотой'),
                                    ('C4', 'Серебряный'), ('C5', 'Прозрачный'), ('BLACK', 'Чёрный'),
                                    ('GUN', 'Ганметал'), ('BRONZE', 'Бронзовый');

INSERT INTO warehouses (name, type) VALUES
                                        ('Склад 1', 'WAREHOUSE'),
                                        ('Склад 2', 'WAREHOUSE'),
                                        ('Витрина', 'SHOWCASE');