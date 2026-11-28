ALTER TABLE maintenance_reports
    ADD COLUMN labor_cost_cop bigint NOT NULL DEFAULT 0 CHECK (labor_cost_cop >= 0),
    ADD COLUMN deduct_inventory boolean NOT NULL DEFAULT false,
    ADD COLUMN parts_request_hash bytea CHECK (octet_length(parts_request_hash) = 32),
    ADD CONSTRAINT maintenance_inventory_needs_parts CHECK (NOT deduct_inventory OR parts_request_hash IS NOT NULL);

CREATE TABLE maintenance_report_parts (
    report_id bigint NOT NULL REFERENCES maintenance_reports(id) ON DELETE RESTRICT,
    line_number integer NOT NULL CHECK (line_number BETWEEN 1 AND 50),
    product_id bigint REFERENCES products(id) ON DELETE RESTRICT,
    product_name text NOT NULL CHECK (length(product_name) BETWEEN 1 AND 180),
    quantity integer NOT NULL CHECK (quantity BETWEEN 1 AND 10000),
    unit_price_cop bigint NOT NULL CHECK (unit_price_cop >= 0),
    PRIMARY KEY (report_id, line_number),
    UNIQUE (report_id, product_id)
);
