-- ============================================================
-- Laboratory 7 - baseline migration 3 of 4
--
-- Orders and their lines. This migration must stay in sync with
-- the Kotlin model:
--   * orders_status_check mirrors the OrderStatus enum, so a bad
--     status fails on write instead of on read;
--   * orders.version is the Lab 5 optimistic-lock column and must
--     start at 0;
--   * order_items keeps the surrogate `id`, so one product may
--     appear on two lines of the same order (a deliberate Lab 2
--     deviation from a composite key);
--   * order_items_quantity_check rejects zero and negative lines.
-- ============================================================

CREATE TABLE orders (
    id          UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    customer_id UUID         NOT NULL,
    status      VARCHAR(20)  NOT NULL,
    version     INTEGER      NOT NULL DEFAULT 0,
    created_at  TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT orders_status_check
        CHECK (status IN ('PENDING', 'CONFIRMED', 'SHIPPED', 'CANCELLED')),
    CONSTRAINT fk_orders_customer_id__id
        FOREIGN KEY (customer_id) REFERENCES customers (id)
        ON UPDATE RESTRICT ON DELETE RESTRICT
);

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
