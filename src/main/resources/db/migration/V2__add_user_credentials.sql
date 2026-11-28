-- V2: credentials and preferences needed for registration/login.
-- password_hash holds a BCrypt hash (60 chars); the column is wider to allow
-- a future switch of hashing algorithm without another migration.
-- NOT NULL without a default is safe here because no users exist before auth ships.

ALTER TABLE users
    ADD COLUMN password_hash    VARCHAR(100) NOT NULL,
    ADD COLUMN default_currency VARCHAR(3)   NOT NULL,
    ADD CONSTRAINT ck_users_default_currency CHECK (default_currency ~ '^[A-Z]{3}$');
