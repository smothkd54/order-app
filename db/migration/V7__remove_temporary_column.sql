-- ============================================================
-- Laboratory 7 - rollback simulation, step 2
--
-- Drops the column added by V6. The pair V6/V7 is the rollback:
-- a new forward migration that removes the change, not an undo
-- script. Production history stays append-only and every
-- environment converges on the same version.
-- ============================================================

ALTER TABLE customers
    DROP COLUMN temp_column;
