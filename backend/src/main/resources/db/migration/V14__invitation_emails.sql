-- V14: invitation emails through the outbox (D-057).
-- kind = INVITATION: the stored body contains only a {{SETUP_LINK}} placeholder. The worker creates a fresh one-time
-- token at send time and puts the link into the email in memory, so no usable secret is ever stored in this table.
ALTER TABLE email_outbox ADD COLUMN kind VARCHAR(20) NOT NULL DEFAULT 'PLAIN';
ALTER TABLE email_outbox ADD CONSTRAINT ck_email_outbox_kind CHECK (kind IN ('PLAIN', 'INVITATION'));

-- CANCELLED: the email no longer makes sense (e.g. the person already set their password). Not an error.
ALTER TABLE email_outbox DROP CONSTRAINT ck_email_outbox_status;
ALTER TABLE email_outbox ADD CONSTRAINT ck_email_outbox_status CHECK (status IN ('PENDING', 'SENT', 'FAILED', 'CANCELLED'));
