-- V10: inventory. Parts catalog, warehouses (incl. technician vans), stock levels and an append-only movement ledger.
-- Design: docs/DATABASE_DESIGN.md section 3.11.

CREATE TABLE inventory_items (
    id           UUID          PRIMARY KEY,
    tenant_id    UUID          NOT NULL REFERENCES tenants (id),
    sku          VARCHAR(60)   NOT NULL,
    name         VARCHAR(150)  NOT NULL,
    unit         VARCHAR(20)   NOT NULL,
    unit_price   NUMERIC(12,2) NOT NULL,
    reorder_level NUMERIC(14,3) NOT NULL DEFAULT 0,
    status       VARCHAR(20)   NOT NULL DEFAULT 'ACTIVE',
    created_at   TIMESTAMPTZ   NOT NULL,
    updated_at   TIMESTAMPTZ   NOT NULL,
    created_by   UUID,
    updated_by   UUID,
    version      BIGINT        NOT NULL DEFAULT 0,

    CONSTRAINT uq_inventory_items_tenant_id_id UNIQUE (tenant_id, id),
    CONSTRAINT ck_inventory_items_status CHECK (status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT ck_inventory_items_price CHECK (unit_price >= 0),
    CONSTRAINT ck_inventory_items_reorder CHECK (reorder_level >= 0)
);
CREATE UNIQUE INDEX uq_inventory_items_tenant_sku ON inventory_items (tenant_id, lower(sku));

CREATE TABLE warehouses (
    id           UUID          PRIMARY KEY,
    tenant_id    UUID          NOT NULL REFERENCES tenants (id),
    code         VARCHAR(30)   NOT NULL,
    name         VARCHAR(150)  NOT NULL,
    type         VARCHAR(20)   NOT NULL,
    address      VARCHAR(300),
    status       VARCHAR(20)   NOT NULL DEFAULT 'ACTIVE',
    created_at   TIMESTAMPTZ   NOT NULL,
    updated_at   TIMESTAMPTZ   NOT NULL,
    created_by   UUID,
    updated_by   UUID,
    version      BIGINT        NOT NULL DEFAULT 0,

    CONSTRAINT uq_warehouses_tenant_id_id UNIQUE (tenant_id, id),
    CONSTRAINT ck_warehouses_type CHECK (type IN ('WAREHOUSE', 'VAN')),
    CONSTRAINT ck_warehouses_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);
CREATE UNIQUE INDEX uq_warehouses_tenant_code ON warehouses (tenant_id, lower(code));

-- ---------------------------------------------------------------------------
-- stock_levels: current quantity of one item in one warehouse. Changed ONLY by single atomic UPDATE/UPSERT statements
-- that also write a stock_movements row in the same transaction. The CHECK makes negative stock impossible.
-- ---------------------------------------------------------------------------
CREATE TABLE stock_levels (
    tenant_id     UUID          NOT NULL,
    warehouse_id  UUID          NOT NULL,
    item_id       UUID          NOT NULL,
    quantity      NUMERIC(14,3) NOT NULL,
    updated_at    TIMESTAMPTZ   NOT NULL,

    CONSTRAINT pk_stock_levels PRIMARY KEY (warehouse_id, item_id),
    CONSTRAINT fk_stock_levels_warehouse FOREIGN KEY (tenant_id, warehouse_id) REFERENCES warehouses (tenant_id, id),
    CONSTRAINT fk_stock_levels_item      FOREIGN KEY (tenant_id, item_id)      REFERENCES inventory_items (tenant_id, id),
    CONSTRAINT ck_stock_levels_not_negative CHECK (quantity >= 0)
);
CREATE INDEX ix_stock_levels_tenant_item ON stock_levels (tenant_id, item_id);

-- ---------------------------------------------------------------------------
-- stock_movements: the ledger. Every change of stock_levels has exactly one row here. Never updated or deleted
-- (a mistake is corrected with a new ADJUSTMENT row), enforced by the trigger below.
-- ---------------------------------------------------------------------------
CREATE TABLE stock_movements (
    id               UUID          PRIMARY KEY,
    tenant_id        UUID          NOT NULL,
    warehouse_id     UUID          NOT NULL,
    item_id          UUID          NOT NULL,
    type             VARCHAR(30)   NOT NULL,
    quantity_change  NUMERIC(14,3) NOT NULL,
    balance_after    NUMERIC(14,3) NOT NULL,
    work_order_id    UUID,
    transfer_id      UUID,
    note             VARCHAR(500),
    created_at       TIMESTAMPTZ   NOT NULL,
    created_by       UUID          NOT NULL,

    CONSTRAINT fk_stock_movements_warehouse  FOREIGN KEY (tenant_id, warehouse_id)  REFERENCES warehouses (tenant_id, id),
    CONSTRAINT fk_stock_movements_item       FOREIGN KEY (tenant_id, item_id)       REFERENCES inventory_items (tenant_id, id),
    CONSTRAINT fk_stock_movements_work_order FOREIGN KEY (tenant_id, work_order_id) REFERENCES work_orders (tenant_id, id),
    CONSTRAINT fk_stock_movements_created_by FOREIGN KEY (tenant_id, created_by)    REFERENCES users (tenant_id, id),
    CONSTRAINT ck_stock_movements_type CHECK (type IN
        ('RECEIPT', 'ADJUSTMENT', 'TRANSFER_OUT', 'TRANSFER_IN', 'ISSUE_TO_WORK_ORDER', 'RETURN_FROM_WORK_ORDER')),
    CONSTRAINT ck_stock_movements_nonzero CHECK (quantity_change <> 0),
    CONSTRAINT ck_stock_movements_balance CHECK (balance_after >= 0),
    -- direction and links must match the type
    CONSTRAINT ck_stock_movements_direction CHECK (
        (type IN ('RECEIPT', 'TRANSFER_IN', 'RETURN_FROM_WORK_ORDER') AND quantity_change > 0)
     OR (type IN ('TRANSFER_OUT', 'ISSUE_TO_WORK_ORDER') AND quantity_change < 0)
     OR  type = 'ADJUSTMENT'),
    CONSTRAINT ck_stock_movements_work_order CHECK (
        (type IN ('ISSUE_TO_WORK_ORDER', 'RETURN_FROM_WORK_ORDER')) = (work_order_id IS NOT NULL)),
    CONSTRAINT ck_stock_movements_transfer CHECK ((type IN ('TRANSFER_OUT', 'TRANSFER_IN')) = (transfer_id IS NOT NULL)),
    CONSTRAINT ck_stock_movements_adjustment_note CHECK (type <> 'ADJUSTMENT' OR note IS NOT NULL)
);
CREATE INDEX ix_stock_movements_tenant_created ON stock_movements (tenant_id, created_at);
CREATE INDEX ix_stock_movements_item ON stock_movements (tenant_id, item_id, created_at);
CREATE INDEX ix_stock_movements_work_order ON stock_movements (tenant_id, work_order_id) WHERE work_order_id IS NOT NULL;

CREATE FUNCTION stock_movements_append_only() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'stock_movements is append-only: % is not allowed (record a correcting ADJUSTMENT instead)', TG_OP
        USING ERRCODE = 'restrict_violation';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_stock_movements_append_only
    BEFORE UPDATE OR DELETE ON stock_movements
    FOR EACH ROW EXECUTE FUNCTION stock_movements_append_only();
