-- V3: refresh tokens for the auth milestone. Design: docs/DATABASE_DESIGN.md section 3.3 (approved 2026-11-25).
--
-- We store only a SHA-256 hash of each token: if this table ever leaks, the hashes cannot be used to log in.
-- family_id links every token produced by rotation from one login, so a replayed (stolen) token can kill
-- the whole chain at once.
CREATE TABLE refresh_tokens (
    id          UUID        PRIMARY KEY,
    user_id     UUID        NOT NULL REFERENCES users (id),
    token_hash  VARCHAR(64) NOT NULL,
    family_id   UUID        NOT NULL,
    expires_at  TIMESTAMPTZ NOT NULL,
    revoked_at  TIMESTAMPTZ,
    created_at  TIMESTAMPTZ NOT NULL,

    CONSTRAINT uq_refresh_tokens_hash UNIQUE (token_hash)
);

CREATE INDEX ix_refresh_tokens_user   ON refresh_tokens (user_id);
CREATE INDEX ix_refresh_tokens_family ON refresh_tokens (family_id);
