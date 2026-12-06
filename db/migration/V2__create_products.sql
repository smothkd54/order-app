-- ============================================================
-- Laboratory 7 - baseline migration 2 of 4
--
-- `attributes` is the PostgreSQL-specific JSONB column. Its GIN
-- index is created in V4 after both tables exist.
-- ============================================================

CREATE TABLE products (
    id         UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    name       VARCHAR(200)  NOT NULL,
    price      NUMERIC(12,2) NOT NULL,
    attributes JSONB         NOT NULL DEFAULT '{}'::jsonb
);
