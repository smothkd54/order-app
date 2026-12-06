-- ============================================================
-- Laboratory 7 - rollback simulation, step 1
--
-- Adds a throwaway column. V7 removes it in a separate forward
-- migration; see docs/lab7-migrations.md for why a forward fix is
-- safer than an undo migration.
-- ============================================================

ALTER TABLE customers
    ADD COLUMN temp_column TEXT;
