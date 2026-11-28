-- V20: each user's own screen language (Milestone 39, D-080). English for everyone until they choose.
ALTER TABLE users ADD COLUMN language VARCHAR(5) NOT NULL DEFAULT 'en';
ALTER TABLE users ADD CONSTRAINT ck_users_language CHECK (language IN ('en', 'hi'));
