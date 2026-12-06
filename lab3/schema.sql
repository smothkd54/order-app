-- ============================================================
-- Laboratory 3 - schema for the order-management system
--
-- This script RE-CREATES the four tables and therefore destroys
-- their data. It starts with DROP TABLE IF EXISTS so it can be run
-- on a database that still holds the Lab 2 tables, which Exposed
-- created without `customers.created_at`, `products.attributes`
-- and the `order_items.quantity > 0` check.
--
-- Lab 7 replaces this recreate-from-scratch approach with Flyway
-- migrations; until then a full reset is the intended tool.
--
-- Types mirror what Exposed created in Lab 2 (confirmed with \d),
-- so the Kotlin code keeps working unchanged:
--   * UUID ids (javaUUID)
--   * VARCHAR(200) name, VARCHAR(255) email, VARCHAR(20) status
--   * NUMERIC(12,2) price and unit_price
--   * TIMESTAMP WITHOUT TIME ZONE created_at (not TIMESTAMPTZ)
--
-- `orders.status` also carries orders_status_check, which the lab text
-- does not name. The column is VARCHAR(20) mapped by enumerationByName
-- to a four-value enum, so without the check the database accepts any
-- string and a bad value only fails later, on read. Exposed's own DDL
-- does not emit it: a database created by `gradlew lab2` alone has no
-- constraint, and this script is what installs it.
--
-- Lab 7's V3__create_orders_and_items.sql must reproduce this check
-- (and order_items_quantity_check), or a fresh flywayMigrate - and the
-- Testcontainers database in Lab 9 - will build a different schema
-- from this one.
--
-- Lab 5 adds orders.version (INTEGER NOT NULL DEFAULT 0) for optimistic
-- locking. Lab 7's V3 must include it, and Lab 9's Testcontainers schema
-- inherits it from that migration. Existing databases can take the column
-- without a reset:
--   ALTER TABLE orders ADD COLUMN IF NOT EXISTS version INTEGER NOT NULL DEFAULT 0;
--
-- Run with:
--   psql -w -h localhost -p 5434 -U gigaide -d corporate_dev -v ON_ERROR_STOP=1 -f lab3/schema.sql
-- ============================================================

DROP TABLE IF EXISTS audit_log, users, order_items, orders, products, customers CASCADE;

-- ------------------------------------------------------------
-- customers
-- ------------------------------------------------------------
CREATE TABLE customers (
    id         UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    name       VARCHAR(200) NOT NULL,
    email      VARCHAR(255) NOT NULL,
    created_at TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    -- Lab 7: added by V5__add_loyalty_points.sql; kept here so a test reset
    -- produces the same shape as a migrated database.
    loyalty_points INTEGER  NOT NULL DEFAULT 0,
    CONSTRAINT customers_email_unique UNIQUE (email)
);

-- ------------------------------------------------------------
-- products
-- `attributes` is the PostgreSQL-specific column: JSONB, GIN-indexed.
-- ------------------------------------------------------------
CREATE TABLE products (
    id         UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    name       VARCHAR(200)  NOT NULL,
    price      NUMERIC(12,2) NOT NULL,
    attributes JSONB         NOT NULL DEFAULT '{}'::jsonb
);

-- ------------------------------------------------------------
-- orders
-- ------------------------------------------------------------
CREATE TABLE orders (
    id          UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    customer_id UUID         NOT NULL,
    status      VARCHAR(20)  NOT NULL,
    -- Lab 5: incremented by every optimistic update; see OrderRepository.save.
    version     INTEGER      NOT NULL DEFAULT 0,
    created_at  TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    -- Mirrors the OrderStatus enum; see the header note and Lab 7's V3.
    CONSTRAINT orders_status_check
        CHECK (status IN ('PENDING', 'CONFIRMED', 'SHIPPED', 'CANCELLED')),
    CONSTRAINT fk_orders_customer_id__id
        FOREIGN KEY (customer_id) REFERENCES customers (id)
        ON UPDATE RESTRICT ON DELETE RESTRICT
);

-- ------------------------------------------------------------
-- order_items
--
-- Deviation from the lab text: a surrogate `id` key is used instead
-- of a composite (order_id, product_id) key, so the same product can
-- appear on two lines of one order. Lab 2 already modelled it this
-- way and the Kotlin code depends on it.
-- ------------------------------------------------------------
CREATE TABLE order_items (
    id         UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id   UUID          NOT NULL,
    product_id UUID          NOT NULL,
    quantity   INTEGER       NOT NULL,
    unit_price NUMERIC(12,2) NOT NULL,
    CONSTRAINT order_items_quantity_check CHECK (quantity > 0),
    CONSTRAINT fk_order_items_order_id__id
        FOREIGN KEY (order_id) REFERENCES orders (id)
        ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_order_items_product_id__id
        FOREIGN KEY (product_id) REFERENCES products (id)
        ON UPDATE RESTRICT ON DELETE RESTRICT
);

-- ------------------------------------------------------------
-- Indexes required by Lab 3
-- ------------------------------------------------------------
CREATE INDEX idx_orders_customer_id ON orders (customer_id);
CREATE INDEX idx_orders_status      ON orders (status);

-- Partial index: only the rows that are still pending.
CREATE INDEX idx_orders_pending_created_at
    ON orders (created_at)
    WHERE status = 'PENDING';

-- GIN index for the JSONB containment operator (@>).
CREATE INDEX idx_products_attributes
    ON products USING gin (attributes);

-- Lab 7: V5 builds this one CONCURRENTLY in production; a test reset can
-- use the plain form because no readers are attached.
CREATE INDEX idx_customers_loyalty ON customers (loyalty_points);

-- ------------------------------------------------------------
-- Lab 8: accounts and audit trail (mirrors V8 and V9)
--
-- Passwords are BCrypt hashes of admin123 / clerk123. The seed is
-- what the login endpoint and the security .http file use.
-- ------------------------------------------------------------
CREATE TABLE users (
    id            UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    username      VARCHAR(100) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    role          VARCHAR(20)  NOT NULL,
    created_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT users_username_unique UNIQUE (username),
    CONSTRAINT users_role_check CHECK (role IN ('ADMIN', 'CLERK'))
);

INSERT INTO users (id, username, password_hash, role) VALUES
    ('a0000000-0000-4000-8000-000000000001', 'admin',
     '$2a$10$CAvr.QYgkA11Cg59KaQVf.gnxaeANcX5yfgwJDp6YSpzYShmB8LPa', 'ADMIN'),
    ('a0000000-0000-4000-8000-000000000002', 'clerk',
     '$2a$10$sFeOLG49SXF7E8dt4ZuPq.kDbKBzEjhsnT5dnXNG4orwtq23.dOBi', 'CLERK');

CREATE TABLE audit_log (
    id          UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     UUID        NOT NULL,
    action      VARCHAR(50) NOT NULL,
    order_id    UUID        NOT NULL,
    occurred_at TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_audit_log_order_id ON audit_log (order_id);

ANALYZE customers;
ANALYZE products;
ANALYZE orders;
ANALYZE order_items;
