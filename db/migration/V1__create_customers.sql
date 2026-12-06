-- ============================================================
-- Laboratory 7 - baseline migration 1 of 4
--
-- Reproduces the `customers` table exactly as Lab 3 created it.
-- The UUID default needs gen_random_uuid(), which PostgreSQL 13+
-- provides in core (pgcrypto is not required on 14).
-- ============================================================

CREATE TABLE customers (
    id         UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    name       VARCHAR(200) NOT NULL,
    email      VARCHAR(255) NOT NULL,
    created_at TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT customers_email_unique UNIQUE (email)
);
