-- V5: customers (the service organization's clients) and their login users. Design: docs/DATABASE_DESIGN.md section 3.5.

-- ---------------------------------------------------------------------------
-- customers: a business or a household that the organization serves. Tenant-owned.
-- Not a login: people who log in for a customer are rows in users (role CUSTOMER) linked via customer_users.
-- ---------------------------------------------------------------------------
CREATE TABLE customers (
    id             UUID          PRIMARY KEY,
    tenant_id      UUID          NOT NULL REFERENCES tenants (id),
    type           VARCHAR(20)   NOT NULL,
    name           VARCHAR(150)  NOT NULL,
    email          VARCHAR(254),
    phone          VARCHAR(30),
    address_line1  VARCHAR(200),
    address_line2  VARCHAR(200),
    city           VARCHAR(100),
    state          VARCHAR(100),
    postal_code    VARCHAR(20),
    country_code   VARCHAR(2),   -- ISO 3166-1 alpha-2, e.g. IN
    notes          VARCHAR(2000),
    status         VARCHAR(20)   NOT NULL DEFAULT 'ACTIVE',
    created_at     TIMESTAMPTZ   NOT NULL,
    updated_at     TIMESTAMPTZ   NOT NULL,
    created_by     UUID,
    updated_by     UUID,
    version        BIGINT        NOT NULL DEFAULT 0,

    CONSTRAINT ck_customers_type CHECK (type IN ('BUSINESS', 'INDIVIDUAL')),
    CONSTRAINT ck_customers_status CHECK (status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT ck_customers_email_lower CHECK (email = lower(email)),
    CONSTRAINT ck_customers_country_code CHECK (country_code ~ '^[A-Z]{2}$'),
    -- Target for composite FKs: assets, service requests, work orders and invoices will reference (tenant_id, id)
    CONSTRAINT uq_customers_tenant_id_id UNIQUE (tenant_id, id)
);

-- Customer list is filtered by tenant and sorted/searched by name
CREATE INDEX ix_customers_tenant_name ON customers (tenant_id, lower(name));

-- ---------------------------------------------------------------------------
-- customer_users: which customer a CUSTOMER-role login belongs to.
-- user_id is the primary key: one login belongs to exactly one customer; a customer can have many logins.
-- Both composite FKs include tenant_id, so a login of tenant A can never be linked to a customer of tenant B.
-- ---------------------------------------------------------------------------
CREATE TABLE customer_users (
    user_id      UUID        PRIMARY KEY,
    tenant_id    UUID        NOT NULL,
    customer_id  UUID        NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL,
    created_by   UUID,

    CONSTRAINT fk_customer_users_customer FOREIGN KEY (tenant_id, customer_id) REFERENCES customers (tenant_id, id),
    CONSTRAINT fk_customer_users_user     FOREIGN KEY (tenant_id, user_id)     REFERENCES users (tenant_id, id)
);

CREATE INDEX ix_customer_users_customer ON customer_users (tenant_id, customer_id);
