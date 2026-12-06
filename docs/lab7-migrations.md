# Laboratory 7 — versioned migrations with Flyway

## What was built

`db/migration` holds seven versioned SQL migrations. Together they reproduce the Lab 3 schema and
then evolve it:

| Version | File | Change |
|---|---|---|
| V1 | `V1__create_customers.sql` | `customers` + unique email |
| V2 | `V2__create_products.sql` | `products` with JSONB `attributes` |
| V3 | `V3__create_orders_and_items.sql` | `orders` (status check, `version`) and `order_items` (quantity check, FKs) |
| V4 | `V4__add_indexes.sql` | the four Lab 3 indexes, including the partial pending index |
| V5 | `V5__add_loyalty_points.sql` | `customers.loyalty_points` (default 0) and `idx_customers_loyalty` |
| V6 | `V6__add_temporary_column.sql` | throwaway `temp_column` |
| V7 | `V7__remove_temporary_column.sql` | drops `temp_column` |

V5 has a sibling `V5__add_loyalty_points.sql.conf` with `executeInTransaction=false`. That is
required because `CREATE INDEX CONCURRENTLY` cannot run inside a transaction block.

Configuration lives in `build.gradle.kts`:

```kotlin
flyway {
    url = flywayUrl          // -PflywayUrl / FLYWAY_URL / DB_URL / corporate_dev
    user = flywayUser        // -PflywayUser / FLYWAY_USER / DB_USER / gigaide
    password = flywayPassword
    locations = arrayOf("filesystem:${projectDir}/db/migration")
}
```

The PostgreSQL database module is added to the `buildscript` classpath, because Flyway 10 loads
database types from the buildscript classloader; without it `flywayMigrate` fails with
`No database found to handle jdbc:postgresql://…`. `flyway.conf` adds
`flyway.postgresql.transactional.lock=false`, which is required for V5's
`CREATE INDEX CONCURRENTLY` (the default transactional advisory lock would hold a transaction open
and the concurrent build waits for itself).

The default target is `corporate_dev` on port **5434** (this machine's port, not the syllabus's
5432). Commands:

```powershell
.\gradlew.bat flywayMigrate                     # corporate_dev
.\gradlew.bat flywayInfo
.\gradlew.bat flywayMigrate -PflywayUrl=jdbc:postgresql://localhost:5434/corporate_fresh
```

## `CREATE INDEX CONCURRENTLY` versus a naive `ALTER TABLE`

The V5 migration touches a table that is already in use. Two parts of it behave very differently
on a large `customers` table:

| Operation | Lock | Effect on traffic |
|---|---|---|
| `ALTER TABLE customers ADD COLUMN loyalty_points INTEGER NOT NULL DEFAULT 0` | `ACCESS EXCLUSIVE` for the catalog update | blocks reads and writes for the duration; short on PostgreSQL 11+ because a non-volatile default is stored in the catalog, not rewritten into every row |
| `CREATE INDEX CONCURRENTLY idx_customers_loyalty ...` | no blocking `SHARE` lock; takes `SHARE UPDATE EXCLUSIVE` | reads and writes continue; the build does two table scans and waits for transactions that started before it |

The naive alternative, `CREATE INDEX` without `CONCURRENTLY`, takes a `SHARE` lock. `SHARE` still
allows reads but blocks every `INSERT`, `UPDATE` and `DELETE` until the index is complete. On a
large table that can be minutes of stalled checkout traffic. `CONCURRENTLY` trades speed and extra
I/O for availability, and it leaves an `INVALID` index behind if it fails, which must be dropped and
rebuilt. It also cannot run inside a transaction, hence the `.conf` file.

The `ADD COLUMN` itself is cheap on PostgreSQL 14 when the default is a constant: the default is
recorded in `pg_attribute` and existing rows read it as if it were stored. Only a volatile default
or a later `UPDATE` would rewrite the table. That is why V5 does the column add first and the index
second, and why no backfill is needed.

For a migration that must both add a column and fill it, the safe pattern is: add nullable, backfill
in batches, create the index concurrently, then add the `NOT NULL` constraint as a separate
migration.

## Rollback as a forward migration

V6 adds `temp_column`; V7 drops it. The rollback is a *new* migration, not an undo script or a
manual `DROP COLUMN` outside the history. Three reasons:

1. **History stays append-only.** Every environment applies the same ordered list; there is no
   hidden step that only some databases received.
2. **Undo migrations run backwards, but data is not symmetric.** Dropping a column and re-adding it
   does not restore its values. A forward fix makes the data loss explicit and reviewable.
3. **Production rollbacks are usually partial.** Rolling back V7 does not require reverting V5's
   loyalty points, so an append-only sequence lets a failed change be corrected without unwinding
   unrelated migrations.

The cost is more files and a history that contains both the mistake and the fix. That is desirable:
the `flyway_schema_history` table is the audit trail, and `flywayInfo` shows exactly which versions
each environment has applied.

## Verification

- Fresh database: after `flywayMigrate` on `corporate_fresh`, `flyway_schema_history` contains
  seven `success = t` rows in version order 1–7.
- `customers` has `loyalty_points INTEGER NOT NULL DEFAULT 0` and `idx_customers_loyalty`;
  `temp_column` is absent after V7.
- `corporate_dev` was migrated the same way after a template backup; the Lab 3 data was restored
  afterwards, so it still holds 5 customers / 10 products / 20 orders / 40 items and every existing
  customer has 0 loyalty points.
