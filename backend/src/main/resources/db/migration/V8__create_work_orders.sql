-- V8: work orders (the actual job) and technician assignments. Design: docs/DATABASE_DESIGN.md section 3.9.

CREATE TABLE work_orders (
    id                   UUID          PRIMARY KEY,
    tenant_id            UUID          NOT NULL REFERENCES tenants (id),
    work_order_number    BIGINT        NOT NULL,
    service_request_id   UUID,
    customer_id          UUID          NOT NULL,
    asset_id             UUID,
    title                VARCHAR(150)  NOT NULL,
    description          VARCHAR(4000) NOT NULL,
    priority             VARCHAR(20)   NOT NULL,
    status               VARCHAR(20)   NOT NULL,
    started_at           TIMESTAMPTZ,
    completed_at         TIMESTAMPTZ,
    completion_notes     VARCHAR(4000),
    cancellation_reason  VARCHAR(1000),
    created_at           TIMESTAMPTZ   NOT NULL,
    updated_at           TIMESTAMPTZ   NOT NULL,
    created_by           UUID,
    updated_by           UUID,
    version              BIGINT        NOT NULL DEFAULT 0,

    CONSTRAINT fk_work_orders_service_request FOREIGN KEY (tenant_id, service_request_id)
        REFERENCES service_requests (tenant_id, id),
    CONSTRAINT fk_work_orders_customer FOREIGN KEY (tenant_id, customer_id) REFERENCES customers (tenant_id, id),
    CONSTRAINT fk_work_orders_asset    FOREIGN KEY (tenant_id, asset_id)    REFERENCES assets (tenant_id, id),

    CONSTRAINT uq_work_orders_number UNIQUE (tenant_id, work_order_number),
    CONSTRAINT uq_work_orders_tenant_id_id UNIQUE (tenant_id, id),
    CONSTRAINT ck_work_orders_priority CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH', 'URGENT')),
    CONSTRAINT ck_work_orders_status CHECK (status IN ('OPEN', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED')),
    CONSTRAINT ck_work_orders_started CHECK (status NOT IN ('IN_PROGRESS', 'COMPLETED') OR started_at IS NOT NULL),
    CONSTRAINT ck_work_orders_completed
        CHECK ((status = 'COMPLETED') = (completed_at IS NOT NULL AND completion_notes IS NOT NULL)),
    CONSTRAINT ck_work_orders_cancelled CHECK ((status = 'CANCELLED') = (cancellation_reason IS NOT NULL))
);

-- One work order per service request (a request that needs two visits is still one job with one history)
CREATE UNIQUE INDEX uq_work_orders_service_request ON work_orders (tenant_id, service_request_id)
    WHERE service_request_id IS NOT NULL;
CREATE INDEX ix_work_orders_tenant_status ON work_orders (tenant_id, status, created_at);
CREATE INDEX ix_work_orders_tenant_customer ON work_orders (tenant_id, customer_id, created_at);

-- ---------------------------------------------------------------------------
-- work_order_assignments: which technicians are on a job and whether they accepted.
-- One row per (work order, technician); re-assigning a technician who declined reuses the row.
-- ---------------------------------------------------------------------------
CREATE TABLE work_order_assignments (
    id              UUID          PRIMARY KEY,
    tenant_id       UUID          NOT NULL,
    work_order_id   UUID          NOT NULL,
    technician_id   UUID          NOT NULL,
    status          VARCHAR(20)   NOT NULL,
    decline_reason  VARCHAR(1000),
    assigned_by     UUID          NOT NULL,
    assigned_at     TIMESTAMPTZ   NOT NULL,
    responded_at    TIMESTAMPTZ,

    CONSTRAINT fk_wo_assignments_work_order FOREIGN KEY (tenant_id, work_order_id) REFERENCES work_orders (tenant_id, id),
    CONSTRAINT fk_wo_assignments_technician FOREIGN KEY (tenant_id, technician_id) REFERENCES users (tenant_id, id),
    CONSTRAINT fk_wo_assignments_assigned_by FOREIGN KEY (tenant_id, assigned_by) REFERENCES users (tenant_id, id),
    CONSTRAINT uq_wo_assignments_technician UNIQUE (work_order_id, technician_id),
    CONSTRAINT ck_wo_assignments_status CHECK (status IN ('PENDING', 'ACCEPTED', 'DECLINED', 'REMOVED')),
    CONSTRAINT ck_wo_assignments_decline_reason CHECK ((status = 'DECLINED') = (decline_reason IS NOT NULL))
);

-- "My jobs" for a technician
CREATE INDEX ix_wo_assignments_technician ON work_order_assignments (tenant_id, technician_id, status);
