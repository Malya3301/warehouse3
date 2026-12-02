ALTER TABLE operations ADD COLUMN shipment_request_key UUID;

CREATE UNIQUE INDEX uq_operations_shipment_request
    ON operations (user_id, shipment_request_key)
    WHERE shipment_request_key IS NOT NULL;
