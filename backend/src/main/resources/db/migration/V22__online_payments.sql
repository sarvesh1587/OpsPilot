-- Milestone 41 (D-082): customers pay an invoice online through Razorpay (TEST mode).

ALTER TABLE invoice_payments DROP CONSTRAINT ck_invoice_payments_method;
ALTER TABLE invoice_payments ADD CONSTRAINT ck_invoice_payments_method
    CHECK (method IN ('CASH', 'BANK_TRANSFER', 'UPI', 'CARD', 'CHEQUE', 'OTHER', 'ONLINE'));

-- One row per Razorpay order we created. The order id is how a webhook finds its invoice and organization:
-- nothing in the webhook body is trusted for that.
CREATE TABLE online_payments (
    id                   UUID          PRIMARY KEY,
    tenant_id            UUID          NOT NULL,
    invoice_id           UUID          NOT NULL,
    provider             VARCHAR(20)   NOT NULL DEFAULT 'RAZORPAY',
    provider_order_id    VARCHAR(64)   NOT NULL,
    provider_payment_id  VARCHAR(64),
    amount               NUMERIC(14,2) NOT NULL,
    currency             VARCHAR(3)    NOT NULL,
    status               VARCHAR(20)   NOT NULL DEFAULT 'CREATED',
    created_by           UUID          NOT NULL,
    created_at           TIMESTAMPTZ   NOT NULL,
    paid_at              TIMESTAMPTZ,

    CONSTRAINT fk_online_payments_invoice FOREIGN KEY (tenant_id, invoice_id) REFERENCES invoices (tenant_id, id),
    CONSTRAINT fk_online_payments_created_by FOREIGN KEY (tenant_id, created_by) REFERENCES users (tenant_id, id),
    CONSTRAINT uq_online_payments_order UNIQUE (provider, provider_order_id),
    CONSTRAINT uq_online_payments_payment UNIQUE (provider, provider_payment_id),
    CONSTRAINT ck_online_payments_amount CHECK (amount > 0),
    -- PAID: recorded on the invoice. REVIEW: money arrived but no longer fits the invoice (the office checks it).
    CONSTRAINT ck_online_payments_status CHECK (status IN ('CREATED', 'PAID', 'REVIEW')),
    CONSTRAINT ck_online_payments_paid CHECK ((status = 'CREATED') = (provider_payment_id IS NULL AND paid_at IS NULL))
);
CREATE INDEX ix_online_payments_invoice ON online_payments (tenant_id, invoice_id);
