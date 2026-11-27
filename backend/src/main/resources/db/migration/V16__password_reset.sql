-- V16: forgot password (D-072). Same pattern as invitations: only the SHA-256 of a one-time token is stored, the raw
-- token exists only in the email the worker sends. One hour validity; a newer request revokes older links.
CREATE TABLE password_reset_tokens (
    id          UUID         PRIMARY KEY,
    tenant_id   UUID         NOT NULL,
    user_id     UUID         NOT NULL,
    token_hash  VARCHAR(64)  NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL,
    expires_at  TIMESTAMPTZ  NOT NULL,
    used_at     TIMESTAMPTZ,
    revoked_at  TIMESTAMPTZ,

    CONSTRAINT fk_password_reset_user FOREIGN KEY (tenant_id, user_id) REFERENCES users (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT ck_password_reset_expiry CHECK (expires_at > created_at)
);
CREATE UNIQUE INDEX uq_password_reset_token_hash ON password_reset_tokens (token_hash);
CREATE INDEX ix_password_reset_user_open ON password_reset_tokens (user_id) WHERE used_at IS NULL AND revoked_at IS NULL;

-- PASSWORD_RESET emails carry a {{SETUP_LINK}} placeholder like invitations; the worker fills in a fresh link.
ALTER TABLE email_outbox DROP CONSTRAINT ck_email_outbox_kind;
ALTER TABLE email_outbox ADD CONSTRAINT ck_email_outbox_kind CHECK (kind IN ('PLAIN', 'INVITATION', 'PASSWORD_RESET'));
