-- ============================================================
-- Laboratory 7 - baseline migration 4 of 4
--
-- Indexes used by the Lab 3 reporting queries and the Lab 5/6
-- repository methods. `idx_orders_pending_created_at` is partial:
-- it only covers rows that are still PENDING, matching
-- OrderRepository.findPendingOlderThan.
-- ============================================================

CREATE INDEX idx_orders_customer_id ON orders (customer_id);
CREATE INDEX idx_orders_status      ON orders (status);

CREATE INDEX idx_orders_pending_created_at
    ON orders (created_at)
    WHERE status = 'PENDING';

-- GIN index for the JSONB containment operator (@>).
CREATE INDEX idx_products_attributes
    ON products USING gin (attributes);

-- Keep the planner statistics current after the baseline load.
ANALYZE customers;
ANALYZE products;
ANALYZE orders;
ANALYZE order_items;
