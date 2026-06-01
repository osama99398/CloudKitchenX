CREATE SCHEMA IF NOT EXISTS users;

CREATE TABLE IF NOT EXISTS users.user_profiles (
    user_id UUID PRIMARY KEY,
    email VARCHAR(255) NOT NULL,
    full_name VARCHAR(120) NOT NULL,
    role VARCHAR(50) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE UNIQUE INDEX IF NOT EXISTS idx_user_profiles_email
    ON users.user_profiles (email);

CREATE TABLE IF NOT EXISTS users.user_addresses (
    user_id UUID NOT NULL,
    label VARCHAR(50) NOT NULL,
    line1 VARCHAR(120) NOT NULL,
    city VARCHAR(80) NOT NULL,
    state VARCHAR(80) NOT NULL,
    postal_code VARCHAR(20) NOT NULL,
    country VARCHAR(80) NOT NULL,
    CONSTRAINT fk_user_addresses_profile FOREIGN KEY (user_id)
        REFERENCES users.user_profiles (user_id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_user_addresses_user_id
    ON users.user_addresses (user_id);

