-- ============================================================
-- Laboratory 7 - evolve the schema
--
-- Loyalty points are additive and default to 0, so every existing
-- customer stays valid without a backfill.
--
-- The index is built CONCURRENTLY: it does not hold a SHARE lock
-- that blocks INSERT/UPDATE on customers while it runs. That
-- statement cannot run inside a transaction block, so the paired
-- V5__add_loyalty_points.sql.conf sets executeInTransaction=false.
-- ============================================================

ALTER TABLE customers
    ADD COLUMN loyalty_points INTEGER NOT NULL DEFAULT 0;

CREATE INDEX CONCURRENTLY idx_customers_loyalty
    ON customers (loyalty_points);
