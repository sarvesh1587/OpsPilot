-- V11: billing. Invoices (with lines whose prices are copied at invoicing time) and payments (full or partial).
-- Design: docs/DATABASE_DESIGN.md section 3.12. Money: NUMERIC(14,2), BigDecimal in Java, never floating point.

CREATE TABLE invoices (
    id            UUID          PRIMARY KEY,
    tenant_id     UUID          NOT NULL REFERENCES tenants (id),
    -- INV-000001, gap-free per tenant (tenant_counters 'INVOICE'); assigned when the invoice is ISSUED, NULL for drafts
    number        BIGINT,
    customer_id   UUID          NOT NULL,
    work_order_id UUID,
    status        VARCHAR(20)   NOT NULL,
    currency      VARCHAR(3)    NOT NULL,
    issue_date    DATE,
    due_date      DATE,
    subtotal      NUMERIC(14,2) NOT NULL DEFAULT 0,
    tax_total     NUMERIC(14,2) NOT NULL DEFAULT 0,
    total         NUMERIC(14,2) NOT NULL DEFAULT 0,
    amount_paid   NUMERIC(14,2) NOT NULL DEFAULT 0,
    notes         VARCHAR(2000),
    issued_at     TIMESTAMPTZ,
    issued_by     UUID,
    void_reason   VARCHAR(1000),
    voided_at     TIMESTAMPTZ,
    voided_by     UUID,
    created_at    TIMESTAMPTZ   NOT NULL,
    updated_at    TIMESTAMPTZ   NOT NULL,
    created_by    UUID,
    updated_by    UUID,
    version       BIGINT        NOT NULL DEFAULT 0,

    CONSTRAINT uq_invoices_tenant_id_id UNIQUE (tenant_id, id),
    CONSTRAINT fk_invoices_customer   FOREIGN KEY (tenant_id, customer_id)   REFERENCES customers (tenant_id, id),
    CONSTRAINT fk_invoices_work_order FOREIGN KEY (tenant_id, work_order_id) REFERENCES work_orders (tenant_id, id),
    CONSTRAINT fk_invoices_issued_by  FOREIGN KEY (tenant_id, issued_by)     REFERENCES users (tenant_id, id),
    CONSTRAINT fk_invoices_voided_by  FOREIGN KEY (tenant_id, voided_by)     REFERENCES users (tenant_id, id),
    CONSTRAINT ck_invoices_status CHECK (status IN ('DRAFT', 'ISSUED', 'PARTIALLY_PAID', 'PAID', 'VOID')),
    CONSTRAINT ck_invoices_currency CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT ck_invoices_amounts CHECK (subtotal >= 0 AND tax_total >= 0 AND total = subtotal + tax_total
                                          AND amount_paid >= 0 AND amount_paid <= total),
    CONSTRAINT ck_invoices_dates CHECK (due_date IS NULL OR issue_date IS NULL OR due_date >= issue_date),
    -- a number and issue details exist exactly when the invoice left DRAFT (a VOID draft never got a number)
    CONSTRAINT ck_invoices_issued CHECK (
        (number IS NULL AND issued_at IS NULL) OR (number IS NOT NULL AND issued_at IS NOT NULL AND issued_by IS NOT NULL
                                                   AND issue_date IS NOT NULL AND due_date IS NOT NULL)),
    CONSTRAINT ck_invoices_number_status CHECK (status IN ('DRAFT', 'VOID') OR number IS NOT NULL),
    CONSTRAINT ck_invoices_draft_unnumbered CHECK (status <> 'DRAFT' OR number IS NULL),
    -- the status always agrees with the money
    CONSTRAINT ck_invoices_paid_status CHECK (
        (status = 'PAID' AND amount_paid = total)
     OR (status = 'PARTIALLY_PAID' AND amount_paid > 0 AND amount_paid < total)
     OR (status IN ('DRAFT', 'ISSUED', 'VOID') AND amount_paid = 0)),
    CONSTRAINT ck_invoices_void CHECK ((status = 'VOID') = (voided_at IS NOT NULL AND void_reason IS NOT NULL))
);
CREATE UNIQUE INDEX uq_invoices_tenant_number ON invoices (tenant_id, number) WHERE number IS NOT NULL;
-- one live invoice per job; a voided one can be replaced
CREATE UNIQUE INDEX uq_invoices_work_order_live ON invoices (tenant_id, work_order_id)
    WHERE work_order_id IS NOT NULL AND status <> 'VOID';
CREATE INDEX ix_invoices_tenant_customer ON invoices (tenant_id, customer_id);
CREATE INDEX ix_invoices_tenant_status_due ON invoices (tenant_id, status, due_date);

CREATE TABLE invoice_lines (
    id            UUID          PRIMARY KEY,
    tenant_id     UUID          NOT NULL,
    invoice_id    UUID          NOT NULL,
    position      INT           NOT NULL,
    kind          VARCHAR(20)   NOT NULL,
    item_id       UUID,
    description   VARCHAR(300)  NOT NULL,
    quantity      NUMERIC(14,3) NOT NULL,
    unit_price    NUMERIC(12,2) NOT NULL,
    tax_rate      NUMERIC(5,2)  NOT NULL DEFAULT 0,
    line_subtotal NUMERIC(14,2) NOT NULL,
    line_tax      NUMERIC(14,2) NOT NULL,

    CONSTRAINT fk_invoice_lines_invoice FOREIGN KEY (tenant_id, invoice_id) REFERENCES invoices (tenant_id, id)
        ON DELETE CASCADE,
    CONSTRAINT fk_invoice_lines_item FOREIGN KEY (tenant_id, item_id) REFERENCES inventory_items (tenant_id, id),
    CONSTRAINT ck_invoice_lines_kind CHECK (kind IN ('PART', 'LABOUR', 'OTHER')),
    CONSTRAINT ck_invoice_lines_item CHECK (kind <> 'PART' OR item_id IS NOT NULL),
    CONSTRAINT ck_invoice_lines_numbers CHECK (quantity > 0 AND unit_price >= 0 AND tax_rate >= 0 AND tax_rate <= 100
                                               AND line_subtotal >= 0 AND line_tax >= 0),
    CONSTRAINT ck_invoice_lines_position CHECK (position >= 1)
);
CREATE INDEX ix_invoice_lines_invoice ON invoice_lines (invoice_id);

-- ---------------------------------------------------------------------------
-- invoice_payments: money received. Append-only like the stock ledger (a wrong entry will be corrected by a reversal,
-- not by editing history). invoices.amount_paid = SUM(amount) is maintained in the same transaction.
-- ---------------------------------------------------------------------------
CREATE TABLE invoice_payments (
    id           UUID          PRIMARY KEY,
    tenant_id    UUID          NOT NULL,
    invoice_id   UUID          NOT NULL,
    amount       NUMERIC(14,2) NOT NULL,
    method       VARCHAR(20)   NOT NULL,
    reference    VARCHAR(100),
    received_on  DATE          NOT NULL,
    note         VARCHAR(500),
    recorded_at  TIMESTAMPTZ   NOT NULL,
    recorded_by  UUID          NOT NULL,

    CONSTRAINT fk_invoice_payments_invoice FOREIGN KEY (tenant_id, invoice_id) REFERENCES invoices (tenant_id, id),
    CONSTRAINT fk_invoice_payments_recorded_by FOREIGN KEY (tenant_id, recorded_by) REFERENCES users (tenant_id, id),
    CONSTRAINT ck_invoice_payments_amount CHECK (amount > 0),
    CONSTRAINT ck_invoice_payments_method CHECK (method IN ('CASH', 'BANK_TRANSFER', 'UPI', 'CARD', 'CHEQUE', 'OTHER'))
);
CREATE INDEX ix_invoice_payments_invoice ON invoice_payments (tenant_id, invoice_id);

CREATE FUNCTION invoice_payments_append_only() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'invoice_payments is append-only: % is not allowed', TG_OP
        USING ERRCODE = 'restrict_violation';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_invoice_payments_append_only
    BEFORE UPDATE OR DELETE ON invoice_payments
    FOR EACH ROW EXECUTE FUNCTION invoice_payments_append_only();
