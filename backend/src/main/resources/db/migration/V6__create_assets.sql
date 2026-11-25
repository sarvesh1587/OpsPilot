-- V6: assets = equipment the organization services at a customer (an AC unit, a lift, a generator).
-- Design: docs/DATABASE_DESIGN.md section 3.6.

CREATE TABLE assets (
    id                   UUID          PRIMARY KEY,
    tenant_id            UUID          NOT NULL REFERENCES tenants (id),
    customer_id          UUID          NOT NULL,
    name                 VARCHAR(150)  NOT NULL,
    category             VARCHAR(60)   NOT NULL,
    manufacturer         VARCHAR(100),
    model                VARCHAR(100),
    serial_number        VARCHAR(100),
    installed_on         DATE,
    warranty_expires_on  DATE,
    location             VARCHAR(300),
    notes                VARCHAR(2000),
    status               VARCHAR(20)   NOT NULL DEFAULT 'ACTIVE',
    created_at           TIMESTAMPTZ   NOT NULL,
    updated_at           TIMESTAMPTZ   NOT NULL,
    created_by           UUID,
    updated_by           UUID,
    version              BIGINT        NOT NULL DEFAULT 0,

    -- The asset's customer MUST belong to the same organization as the asset (composite FK, see section 2).
    CONSTRAINT fk_assets_customer FOREIGN KEY (tenant_id, customer_id) REFERENCES customers (tenant_id, id),
    CONSTRAINT ck_assets_status CHECK (status IN ('ACTIVE', 'RETIRED')),
    CONSTRAINT ck_assets_warranty_after_install
        CHECK (warranty_expires_on IS NULL OR installed_on IS NULL OR warranty_expires_on >= installed_on),
    -- Target for composite FKs from service requests and work orders (Milestones 7-8)
    CONSTRAINT uq_assets_tenant_id_id UNIQUE (tenant_id, id)
);

-- One serial number per organization (case-insensitive): the same physical unit registered twice is a data error.
-- Different organizations may both register it (a unit can change service provider).
CREATE UNIQUE INDEX uq_assets_tenant_serial ON assets (tenant_id, lower(serial_number)) WHERE serial_number IS NOT NULL;

-- "All equipment of this customer" (asset list filtered by customer, the customer portal)
CREATE INDEX ix_assets_tenant_customer ON assets (tenant_id, customer_id);
