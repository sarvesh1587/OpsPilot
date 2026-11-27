-- V15: purchasing. Suppliers, purchase orders (PO-000001 per tenant) and receiving against them.
-- Receiving goes through the same stock ledger as every other stock change (a RECEIPT movement that points at the PO).
-- Design: docs/DATABASE_DESIGN.md section 3.16.

CREATE TABLE suppliers (
    id            UUID          PRIMARY KEY,
    tenant_id     UUID          NOT NULL REFERENCES tenants (id),
    name          VARCHAR(150)  NOT NULL,
    contact_name  VARCHAR(150),
    email         VARCHAR(254),
    phone         VARCHAR(30),
    address       VARCHAR(300),
    tax_id        VARCHAR(30),
    status        VARCHAR(20)   NOT NULL DEFAULT 'ACTIVE',
    created_at    TIMESTAMPTZ   NOT NULL,
    updated_at    TIMESTAMPTZ   NOT NULL,
    created_by    UUID,
    updated_by    UUID,
    version       BIGINT        NOT NULL DEFAULT 0,

    CONSTRAINT uq_suppliers_tenant_id_id UNIQUE (tenant_id, id),
    CONSTRAINT ck_suppliers_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);
CREATE UNIQUE INDEX uq_suppliers_tenant_name ON suppliers (tenant_id, lower(name));

CREATE TABLE purchase_orders (
    id            UUID          PRIMARY KEY,
    tenant_id     UUID          NOT NULL REFERENCES tenants (id),
    number        BIGINT        NOT NULL,              -- PO-000001, tenant_counters 'PURCHASE_ORDER'
    supplier_id   UUID          NOT NULL,
    warehouse_id  UUID          NOT NULL,              -- where the goods are delivered
    status        VARCHAR(20)   NOT NULL,
    currency      VARCHAR(3)    NOT NULL,
    expected_on   DATE,
    notes         VARCHAR(2000),
    total         NUMERIC(14,2) NOT NULL DEFAULT 0,
    ordered_at    TIMESTAMPTZ,
    cancelled_at  TIMESTAMPTZ,
    created_at    TIMESTAMPTZ   NOT NULL,
    updated_at    TIMESTAMPTZ   NOT NULL,
    created_by    UUID,
    updated_by    UUID,
    version       BIGINT        NOT NULL DEFAULT 0,

    CONSTRAINT uq_purchase_orders_tenant_id_id UNIQUE (tenant_id, id),
    CONSTRAINT fk_purchase_orders_supplier  FOREIGN KEY (tenant_id, supplier_id)  REFERENCES suppliers (tenant_id, id),
    CONSTRAINT fk_purchase_orders_warehouse FOREIGN KEY (tenant_id, warehouse_id) REFERENCES warehouses (tenant_id, id),
    CONSTRAINT ck_purchase_orders_status CHECK (status IN
        ('DRAFT', 'ORDERED', 'PARTIALLY_RECEIVED', 'RECEIVED', 'CANCELLED')),
    CONSTRAINT ck_purchase_orders_currency CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT ck_purchase_orders_total CHECK (total >= 0),
    CONSTRAINT ck_purchase_orders_ordered CHECK (status = 'DRAFT' OR status = 'CANCELLED' OR ordered_at IS NOT NULL),
    CONSTRAINT ck_purchase_orders_cancelled CHECK ((status = 'CANCELLED') = (cancelled_at IS NOT NULL))
);
CREATE UNIQUE INDEX uq_purchase_orders_tenant_number ON purchase_orders (tenant_id, number);
CREATE INDEX ix_purchase_orders_tenant_status ON purchase_orders (tenant_id, status);
CREATE INDEX ix_purchase_orders_tenant_supplier ON purchase_orders (tenant_id, supplier_id);

CREATE TABLE purchase_order_lines (
    id                 UUID          PRIMARY KEY,
    tenant_id          UUID          NOT NULL,
    purchase_order_id  UUID          NOT NULL,
    position           INT           NOT NULL,
    item_id            UUID          NOT NULL,
    quantity_ordered   NUMERIC(14,3) NOT NULL,
    quantity_received  NUMERIC(14,3) NOT NULL DEFAULT 0,
    unit_cost          NUMERIC(12,2) NOT NULL,
    line_total         NUMERIC(14,2) NOT NULL,

    CONSTRAINT fk_po_lines_order FOREIGN KEY (tenant_id, purchase_order_id) REFERENCES purchase_orders (tenant_id, id)
        ON DELETE CASCADE,
    CONSTRAINT fk_po_lines_item  FOREIGN KEY (tenant_id, item_id) REFERENCES inventory_items (tenant_id, id),
    CONSTRAINT uq_po_lines_item UNIQUE (purchase_order_id, item_id),
    CONSTRAINT ck_po_lines_quantities CHECK (quantity_ordered > 0 AND quantity_received >= 0
                                             AND quantity_received <= quantity_ordered),
    CONSTRAINT ck_po_lines_cost CHECK (unit_cost >= 0 AND line_total >= 0)
);
CREATE INDEX ix_po_lines_order ON purchase_order_lines (purchase_order_id);
CREATE INDEX ix_po_lines_tenant_item ON purchase_order_lines (tenant_id, item_id);

-- A RECEIPT can now say which purchase order it came from (NULL for a plain receipt without a PO).
ALTER TABLE stock_movements ADD COLUMN purchase_order_id UUID;
ALTER TABLE stock_movements ADD CONSTRAINT fk_stock_movements_purchase_order
    FOREIGN KEY (tenant_id, purchase_order_id) REFERENCES purchase_orders (tenant_id, id);
ALTER TABLE stock_movements ADD CONSTRAINT ck_stock_movements_purchase_order
    CHECK (purchase_order_id IS NULL OR type = 'RECEIPT');
CREATE INDEX ix_stock_movements_purchase_order ON stock_movements (tenant_id, purchase_order_id)
    WHERE purchase_order_id IS NOT NULL;
