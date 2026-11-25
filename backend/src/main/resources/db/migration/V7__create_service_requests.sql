-- V7: service requests ("our lobby AC is leaking") and per-organization reference numbers.
-- Design: docs/DATABASE_DESIGN.md sections 3.7 and 3.8.

-- ---------------------------------------------------------------------------
-- tenant_counters: gap-free running numbers per organization (SR-000001, later WO-..., INV-...).
-- Incremented with one atomic INSERT ... ON CONFLICT DO UPDATE ... RETURNING (row lock until commit).
-- ---------------------------------------------------------------------------
CREATE TABLE tenant_counters (
    tenant_id   UUID        NOT NULL REFERENCES tenants (id),
    name        VARCHAR(40) NOT NULL,
    last_value  BIGINT      NOT NULL,

    CONSTRAINT pk_tenant_counters PRIMARY KEY (tenant_id, name),
    CONSTRAINT ck_tenant_counters_positive CHECK (last_value > 0)
);

-- ---------------------------------------------------------------------------
-- service_requests: a customer's request for service, reviewed by staff.
-- ---------------------------------------------------------------------------
CREATE TABLE service_requests (
    id                    UUID          PRIMARY KEY,
    tenant_id             UUID          NOT NULL REFERENCES tenants (id),
    request_number        BIGINT        NOT NULL,
    customer_id           UUID          NOT NULL,
    asset_id              UUID,
    title                 VARCHAR(150)  NOT NULL,
    description           VARCHAR(4000) NOT NULL,
    priority              VARCHAR(20)   NOT NULL,
    status                VARCHAR(20)   NOT NULL,
    preferred_date        DATE,
    raised_by             UUID          NOT NULL,
    reviewed_by           UUID,
    reviewed_at           TIMESTAMPTZ,
    rejection_reason      VARCHAR(1000),
    created_at            TIMESTAMPTZ   NOT NULL,
    updated_at            TIMESTAMPTZ   NOT NULL,
    created_by            UUID,
    updated_by            UUID,
    version               BIGINT        NOT NULL DEFAULT 0,

    -- every reference stays inside the same organization
    CONSTRAINT fk_service_requests_customer  FOREIGN KEY (tenant_id, customer_id) REFERENCES customers (tenant_id, id),
    CONSTRAINT fk_service_requests_asset     FOREIGN KEY (tenant_id, asset_id)    REFERENCES assets (tenant_id, id),
    CONSTRAINT fk_service_requests_raised_by FOREIGN KEY (tenant_id, raised_by)   REFERENCES users (tenant_id, id),
    CONSTRAINT fk_service_requests_reviewer  FOREIGN KEY (tenant_id, reviewed_by) REFERENCES users (tenant_id, id),

    CONSTRAINT uq_service_requests_number UNIQUE (tenant_id, request_number),
    CONSTRAINT uq_service_requests_tenant_id_id UNIQUE (tenant_id, id),
    CONSTRAINT ck_service_requests_priority CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH', 'URGENT')),
    CONSTRAINT ck_service_requests_status CHECK (status IN ('SUBMITTED', 'APPROVED', 'REJECTED', 'CANCELLED')),
    -- a rejection always says why; only rejected requests carry a reason
    CONSTRAINT ck_service_requests_rejection_reason CHECK ((status = 'REJECTED') = (rejection_reason IS NOT NULL)),
    -- approved/rejected requests record who decided and when
    CONSTRAINT ck_service_requests_reviewed
        CHECK (status NOT IN ('APPROVED', 'REJECTED') OR (reviewed_by IS NOT NULL AND reviewed_at IS NOT NULL))
);

-- Review queue: "SUBMITTED requests of my organization, newest first"
CREATE INDEX ix_service_requests_tenant_status ON service_requests (tenant_id, status, created_at);
-- Customer portal and customer detail screen
CREATE INDEX ix_service_requests_tenant_customer ON service_requests (tenant_id, customer_id, created_at);
