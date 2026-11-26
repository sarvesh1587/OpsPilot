-- V13: brute-force protection for logins (D-044). One row per login key (organization code + email, or
-- "platform" + email), stored as a SHA-256 hash so this table is not a list of who tried to log in.

CREATE TABLE login_throttle (
    key_hash          VARCHAR(64)  PRIMARY KEY,
    failures          INT          NOT NULL,
    window_started_at TIMESTAMPTZ  NOT NULL,
    locked_until      TIMESTAMPTZ,
    updated_at        TIMESTAMPTZ  NOT NULL,

    CONSTRAINT ck_login_throttle_failures CHECK (failures >= 0)
);
CREATE INDEX ix_login_throttle_updated ON login_throttle (updated_at);
