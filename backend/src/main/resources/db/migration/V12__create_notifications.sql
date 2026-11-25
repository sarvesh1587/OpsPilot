-- V12: notifications. In-app notifications per user and an email outbox, both written in the SAME transaction as the
-- business change that caused them (transactional outbox). A background worker delivers the emails.
-- Design: docs/DATABASE_DESIGN.md section 3.13.

CREATE TABLE notifications (
    id            UUID          PRIMARY KEY,
    tenant_id     UUID          NOT NULL,
    recipient_id  UUID          NOT NULL,
    type          VARCHAR(40)   NOT NULL,
    title         VARCHAR(200)  NOT NULL,
    body          VARCHAR(1000) NOT NULL,
    -- frontend route to open, e.g. /technician/jobs/{id}. Never an absolute URL (no open redirects via notifications).
    link          VARCHAR(300),
    created_at    TIMESTAMPTZ   NOT NULL,
    read_at       TIMESTAMPTZ,

    CONSTRAINT fk_notifications_recipient FOREIGN KEY (tenant_id, recipient_id) REFERENCES users (tenant_id, id),
    CONSTRAINT ck_notifications_link CHECK (link IS NULL OR link LIKE '/%')
);
CREATE INDEX ix_notifications_recipient ON notifications (tenant_id, recipient_id, created_at DESC);
CREATE INDEX ix_notifications_unread ON notifications (tenant_id, recipient_id) WHERE read_at IS NULL;

CREATE TABLE email_outbox (
    id               UUID          PRIMARY KEY,
    tenant_id        UUID          NOT NULL,
    recipient_id     UUID          NOT NULL,
    to_address       VARCHAR(254)  NOT NULL,
    subject          VARCHAR(200)  NOT NULL,
    body             TEXT          NOT NULL,
    status           VARCHAR(20)   NOT NULL DEFAULT 'PENDING',
    attempts         INT           NOT NULL DEFAULT 0,
    next_attempt_at  TIMESTAMPTZ   NOT NULL,
    last_error       VARCHAR(500),
    -- how it was delivered: SMTP, or LOG when the environment only logs emails (local/test, D-041)
    sent_via         VARCHAR(10),
    sent_at          TIMESTAMPTZ,
    created_at       TIMESTAMPTZ   NOT NULL,

    CONSTRAINT fk_email_outbox_recipient FOREIGN KEY (tenant_id, recipient_id) REFERENCES users (tenant_id, id),
    CONSTRAINT ck_email_outbox_status CHECK (status IN ('PENDING', 'SENT', 'FAILED')),
    CONSTRAINT ck_email_outbox_sent CHECK ((status = 'SENT') = (sent_at IS NOT NULL AND sent_via IS NOT NULL)),
    CONSTRAINT ck_email_outbox_via CHECK (sent_via IS NULL OR sent_via IN ('SMTP', 'LOG')),
    CONSTRAINT ck_email_outbox_attempts CHECK (attempts >= 0)
);
-- the worker's query: "due PENDING rows, oldest first"
CREATE INDEX ix_email_outbox_due ON email_outbox (next_attempt_at) WHERE status = 'PENDING';
CREATE INDEX ix_email_outbox_tenant_status ON email_outbox (tenant_id, status, created_at);
