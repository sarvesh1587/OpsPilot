-- V19: quotes the customer approves in the portal, and AMC (annual maintenance) contracts that create their visit
-- jobs on their own (Milestone 38, D-079). Money: NUMERIC, rounded like invoices (D-038).

CREATE TABLE quotes (
    id              UUID          PRIMARY KEY,
    tenant_id       UUID          NOT NULL REFERENCES tenants (id),
    number          BIGINT        NOT NULL,                 -- QT-000001, per organization (tenant_counters 'quote')
    customer_id     UUID          NOT NULL,
    asset_id        UUID,
    title           VARCHAR(150)  NOT NULL,
    notes           VARCHAR(2000),                          -- shown to the customer (scope, terms)
    status          VARCHAR(20)   NOT NULL,                 -- DRAFT SENT APPROVED DECLINED CANCELLED
    currency        VARCHAR(3)    NOT NULL,
    valid_until     DATE          NOT NULL,
    subtotal        NUMERIC(14,2) NOT NULL DEFAULT 0,
    tax_total       NUMERIC(14,2) NOT NULL DEFAULT 0,
    total           NUMERIC(14,2) NOT NULL DEFAULT 0,
    sent_at         TIMESTAMPTZ,
    decided_at      TIMESTAMPTZ,
    decided_by      UUID,                                   -- the customer login that approved or declined
    decided_by_name VARCHAR(150),
    decline_reason  VARCHAR(1000),
    work_order_id   UUID,                                   -- the job made from the approved quote
    created_at      TIMESTAMPTZ   NOT NULL,
    updated_at      TIMESTAMPTZ   NOT NULL,
    created_by      UUID          NOT NULL,
    version         BIGINT        NOT NULL DEFAULT 0,

    CONSTRAINT uq_quotes_tenant_id_id UNIQUE (tenant_id, id),
    CONSTRAINT uq_quotes_tenant_number UNIQUE (tenant_id, number),
    CONSTRAINT fk_quotes_customer   FOREIGN KEY (tenant_id, customer_id)   REFERENCES customers (tenant_id, id),
    CONSTRAINT fk_quotes_asset      FOREIGN KEY (tenant_id, asset_id)      REFERENCES assets (tenant_id, id),
    CONSTRAINT fk_quotes_work_order FOREIGN KEY (tenant_id, work_order_id) REFERENCES work_orders (tenant_id, id),
    CONSTRAINT fk_quotes_decided_by FOREIGN KEY (tenant_id, decided_by)    REFERENCES users (tenant_id, id),
    CONSTRAINT fk_quotes_created_by FOREIGN KEY (tenant_id, created_by)    REFERENCES users (tenant_id, id),
    CONSTRAINT ck_quotes_status CHECK (status IN ('DRAFT', 'SENT', 'APPROVED', 'DECLINED', 'CANCELLED')),
    CONSTRAINT ck_quotes_currency CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT ck_quotes_amounts CHECK (subtotal >= 0 AND tax_total >= 0 AND total = subtotal + tax_total),
    CONSTRAINT ck_quotes_sent CHECK (status IN ('DRAFT', 'CANCELLED') OR sent_at IS NOT NULL),
    -- a decision exists exactly for approved and declined quotes, and only a declined one has a reason
    CONSTRAINT ck_quotes_decided CHECK ((status IN ('APPROVED', 'DECLINED')) = (decided_at IS NOT NULL AND decided_by IS NOT NULL)),
    CONSTRAINT ck_quotes_decline_reason CHECK (decline_reason IS NULL OR status = 'DECLINED'),
    CONSTRAINT ck_quotes_job CHECK (work_order_id IS NULL OR status = 'APPROVED')
);
CREATE UNIQUE INDEX uq_quotes_work_order ON quotes (tenant_id, work_order_id) WHERE work_order_id IS NOT NULL;
CREATE INDEX ix_quotes_tenant_customer ON quotes (tenant_id, customer_id, created_at);
CREATE INDEX ix_quotes_tenant_status ON quotes (tenant_id, status, created_at);

CREATE TABLE quote_lines (
    id            UUID          PRIMARY KEY,
    tenant_id     UUID          NOT NULL,
    quote_id      UUID          NOT NULL,
    position      INT           NOT NULL,
    description   VARCHAR(300)  NOT NULL,
    quantity      NUMERIC(14,3) NOT NULL,
    unit_price    NUMERIC(12,2) NOT NULL,
    tax_rate      NUMERIC(5,2)  NOT NULL DEFAULT 0,
    line_subtotal NUMERIC(14,2) NOT NULL,
    line_tax      NUMERIC(14,2) NOT NULL,

    CONSTRAINT fk_quote_lines_quote FOREIGN KEY (tenant_id, quote_id) REFERENCES quotes (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT uq_quote_lines_position UNIQUE (quote_id, position),
    CONSTRAINT ck_quote_lines_numbers CHECK (quantity > 0 AND unit_price >= 0 AND tax_rate >= 0 AND tax_rate <= 100
                                             AND line_subtotal >= 0 AND line_tax >= 0 AND position >= 1)
);

-- ---------------------------------------------------------------------------
-- AMC contracts: the customer pays for regular visits over a period; a visit job is created a few days before each
-- due date by the contract worker. service_contract_visits remembers which due dates already have a job, so a
-- restart or two workers can never create the same visit twice.
-- ---------------------------------------------------------------------------
CREATE TABLE service_contracts (
    id                 UUID          PRIMARY KEY,
    tenant_id          UUID          NOT NULL REFERENCES tenants (id),
    number             BIGINT        NOT NULL,              -- AMC-000001 (tenant_counters 'contract')
    customer_id        UUID          NOT NULL,
    title              VARCHAR(150)  NOT NULL,
    notes              VARCHAR(2000),                       -- what each visit covers; copied into the visit job
    start_date         DATE          NOT NULL,
    end_date           DATE          NOT NULL,
    interval_months    INT           NOT NULL,              -- 1, 2, 3, 4, 6 or 12
    first_visit_date   DATE          NOT NULL,              -- visit n is due on first_visit_date + (n-1) x interval
    next_visit_date    DATE,                                -- NULL once no visit is left before end_date
    technician_id      UUID,                                -- assigned to every visit job (optional)
    contract_value     NUMERIC(14,2),
    currency           VARCHAR(3)    NOT NULL,
    status             VARCHAR(20)   NOT NULL,              -- ACTIVE ENDED CANCELLED
    cancel_reason      VARCHAR(1000),
    created_at         TIMESTAMPTZ   NOT NULL,
    updated_at         TIMESTAMPTZ   NOT NULL,
    created_by         UUID          NOT NULL,              -- also "assigned by" on the visit jobs
    version            BIGINT        NOT NULL DEFAULT 0,

    CONSTRAINT uq_contracts_tenant_id_id UNIQUE (tenant_id, id),
    CONSTRAINT uq_contracts_tenant_number UNIQUE (tenant_id, number),
    CONSTRAINT fk_contracts_customer   FOREIGN KEY (tenant_id, customer_id)   REFERENCES customers (tenant_id, id),
    CONSTRAINT fk_contracts_technician FOREIGN KEY (tenant_id, technician_id) REFERENCES users (tenant_id, id),
    CONSTRAINT fk_contracts_created_by FOREIGN KEY (tenant_id, created_by)    REFERENCES users (tenant_id, id),
    CONSTRAINT ck_contracts_status CHECK (status IN ('ACTIVE', 'ENDED', 'CANCELLED')),
    CONSTRAINT ck_contracts_dates CHECK (end_date > start_date),
    CONSTRAINT ck_contracts_interval CHECK (interval_months IN (1, 2, 3, 4, 6, 12)),
    CONSTRAINT ck_contracts_first CHECK (first_visit_date >= start_date AND first_visit_date <= end_date),
    CONSTRAINT ck_contracts_next CHECK (next_visit_date IS NULL OR (next_visit_date >= start_date AND next_visit_date <= end_date)),
    CONSTRAINT ck_contracts_value CHECK (contract_value IS NULL OR contract_value >= 0),
    CONSTRAINT ck_contracts_currency CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT ck_contracts_cancel CHECK ((status = 'CANCELLED') = (cancel_reason IS NOT NULL))
);
CREATE INDEX ix_contracts_due ON service_contracts (status, next_visit_date);
CREATE INDEX ix_contracts_tenant_customer ON service_contracts (tenant_id, customer_id);

CREATE TABLE service_contract_assets (
    tenant_id   UUID NOT NULL,
    contract_id UUID NOT NULL,
    asset_id    UUID NOT NULL,
    PRIMARY KEY (contract_id, asset_id),
    CONSTRAINT fk_contract_assets_contract FOREIGN KEY (tenant_id, contract_id) REFERENCES service_contracts (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_contract_assets_asset    FOREIGN KEY (tenant_id, asset_id)    REFERENCES assets (tenant_id, id)
);

CREATE TABLE service_contract_visits (
    id            UUID         PRIMARY KEY,
    tenant_id     UUID         NOT NULL,
    contract_id   UUID         NOT NULL,
    visit_number  INT          NOT NULL,
    due_date      DATE         NOT NULL,
    work_order_id UUID         NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL,
    CONSTRAINT fk_contract_visits_contract   FOREIGN KEY (tenant_id, contract_id)   REFERENCES service_contracts (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_contract_visits_work_order FOREIGN KEY (tenant_id, work_order_id) REFERENCES work_orders (tenant_id, id),
    CONSTRAINT uq_contract_visits_due UNIQUE (contract_id, due_date),
    CONSTRAINT uq_contract_visits_number UNIQUE (contract_id, visit_number),
    CONSTRAINT uq_contract_visits_work_order UNIQUE (work_order_id)
);
