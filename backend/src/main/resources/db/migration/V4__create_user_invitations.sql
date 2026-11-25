-- V4: invitation-based onboarding (decision D-022).
-- A user can now exist in status INVITED with no password yet; they set it by accepting a one-time invitation.

-- 1) users: allow INVITED, and allow password_hash to be empty ONLY while invited
ALTER TABLE users DROP CONSTRAINT ck_users_status;
ALTER TABLE users ADD CONSTRAINT ck_users_status CHECK (status IN ('INVITED', 'ACTIVE', 'DISABLED'));

ALTER TABLE users ALTER COLUMN password_hash DROP NOT NULL;
ALTER TABLE users ADD CONSTRAINT ck_users_password_unless_invited
    CHECK (status = 'INVITED' OR password_hash IS NOT NULL);

-- 2) one-time invitations (tenant-owned)
CREATE TABLE user_invitations (
    id           UUID        PRIMARY KEY,
    tenant_id    UUID        NOT NULL REFERENCES tenants (id),
    user_id      UUID        NOT NULL,
    token_hash   VARCHAR(64) NOT NULL,
    expires_at   TIMESTAMPTZ NOT NULL,
    accepted_at  TIMESTAMPTZ,
    revoked_at   TIMESTAMPTZ,
    created_at   TIMESTAMPTZ NOT NULL,
    created_by   UUID,

    CONSTRAINT uq_user_invitations_token_hash UNIQUE (token_hash),
    -- First composite FK in OpsPilot: the invited user MUST belong to the same tenant as the invitation.
    CONSTRAINT fk_user_invitations_user FOREIGN KEY (tenant_id, user_id) REFERENCES users (tenant_id, id)
);

CREATE INDEX ix_user_invitations_tenant_user ON user_invitations (tenant_id, user_id);
