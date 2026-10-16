-- Заказы магазинов
CREATE TABLE store_orders (
                              id BIGSERIAL PRIMARY KEY,
                              store_id BIGINT NOT NULL REFERENCES stores(id),
                              created_by BIGINT NOT NULL REFERENCES app_users(id),
                              representative_id BIGINT REFERENCES app_users(id),
                              created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
                              status VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
                              comment TEXT
);

CREATE INDEX idx_store_orders_store ON store_orders(store_id);
CREATE INDEX idx_store_orders_created_by ON store_orders(created_by);
CREATE INDEX idx_store_orders_representative ON store_orders(representative_id);
CREATE INDEX idx_store_orders_status ON store_orders(status);

-- Позиции заказа
CREATE TABLE store_order_items (
                                   id BIGSERIAL PRIMARY KEY,
                                   order_id BIGINT NOT NULL REFERENCES store_orders(id) ON DELETE CASCADE,
                                   variant_id BIGINT NOT NULL REFERENCES variants(id),
                                   qty INT NOT NULL CHECK (qty > 0),
                                   UNIQUE(order_id, variant_id)
);

CREATE INDEX idx_store_order_items_order ON store_order_items(order_id);
CREATE INDEX idx_store_order_items_variant ON store_order_items(variant_id);