-- ============================================================
-- Laboratory 3 - index usage proof
--
-- Part 1: EXPLAIN (ANALYZE, BUFFERS) on the five analytical
--         queries themselves, so the explanation describes the
--         real queries rather than synthetic filters.
-- Part 2: two extra probes for the two B-tree indexes that the
--         analytical queries do not exercise (status, and the
--         partial PENDING index).
-- Part 3: the same plans with SET enable_seqscan = off.
--         With 20 orders every table fits in one or two pages,
--         so the planner correctly prefers sequential scans.
--         Disabling seq scans is a TEACHING DEVICE to confirm
--         each index is usable; it is not the normal plan.
--
-- WHICH QUERIES USED WHICH INDEX (from the plans below)
--
-- 1. Q1 does use idx_orders_customer_id: in the forced plan the
--    customers -> orders side becomes "Index Scan using
--    idx_orders_customer_id" with Index Cond (customer_id = c.id),
--    so the index serves the join; the SUM itself scans order_items.
-- 2. Q2 uses no index: it aggregates every order_items row with a
--    sequential scan and looks each product up by its primary key.
-- 3. Q3 uses idx_orders_customer_id inside the correlated NOT EXISTS,
--    where the Index Cond (customer_id = c.id) is applied per customer
--    and the 30-day comparison becomes a filter on the few matched rows.
-- 4. Q4 uses the GIN index idx_products_attributes: the forced plan
--    shows "Bitmap Index Scan on idx_products_attributes" with Index
--    Cond (attributes @> '{"color": "black"}'::jsonb).
-- 5. Q5 uses no index, because date_trunc('month', created_at) is an
--    expression and only a functional index on that expression could
--    serve it; the lab does not ask for one, so the grouping scans.
-- 6. The two probes confirm idx_orders_status for a plain status
--    equality and idx_orders_pending_created_at (not idx_orders_status)
--    for status = 'PENDING' AND created_at >= ..., while the default
--    plans prefer sequential scans only because 5/10/20/40 rows fit in
--    a single page each.
--
-- Run with:
--   psql -w -h localhost -p 5434 -U gigaide -d corporate_dev -v ON_ERROR_STOP=1 -f lab3/explain.sql
-- ============================================================

-- ------------------------------------------------------------
-- Q1. Revenue per customer
-- ------------------------------------------------------------
EXPLAIN (ANALYZE, BUFFERS)
SELECT c.id,
       c.name,
       SUM(oi.quantity * oi.unit_price) AS revenue
FROM customers c
JOIN orders o       ON o.customer_id = c.id
JOIN order_items oi ON oi.order_id = o.id
GROUP BY c.id, c.name
ORDER BY revenue DESC;

-- ------------------------------------------------------------
-- Q2. Top 3 products by units sold
-- ------------------------------------------------------------
EXPLAIN (ANALYZE, BUFFERS)
SELECT p.name,
       SUM(oi.quantity) AS units_sold
FROM order_items oi
JOIN products p ON p.id = oi.product_id
GROUP BY p.name
ORDER BY units_sold DESC, p.name
LIMIT 3;

-- ------------------------------------------------------------
-- Q3. Customers with no order in the last 30 days
-- ------------------------------------------------------------
EXPLAIN (ANALYZE, BUFFERS)
SELECT c.id,
       c.name,
       c.email
FROM customers c
WHERE NOT EXISTS (
    SELECT 1
    FROM orders o
    WHERE o.customer_id = c.id
      AND o.created_at >= now() - interval '30 days'
)
ORDER BY c.name;

-- ------------------------------------------------------------
-- Q4. JSONB containment on products.attributes
-- ------------------------------------------------------------
EXPLAIN (ANALYZE, BUFFERS)
SELECT p.name,
       p.attributes
FROM products p
WHERE p.attributes @> '{"color": "black"}'::jsonb
ORDER BY p.name;

-- ------------------------------------------------------------
-- Q5. Monthly revenue with LAG
-- ------------------------------------------------------------
EXPLAIN (ANALYZE, BUFFERS)
WITH monthly AS (
    SELECT date_trunc('month', o.created_at) AS month,
           SUM(oi.quantity * oi.unit_price)  AS revenue
    FROM orders o
    JOIN order_items oi ON oi.order_id = o.id
    GROUP BY date_trunc('month', o.created_at)
)
SELECT month,
       revenue,
       LAG(revenue) OVER (ORDER BY month) AS previous_month_revenue,
       revenue - LAG(revenue) OVER (ORDER BY month) AS change
FROM monthly
ORDER BY month;

-- ------------------------------------------------------------
-- Probe A. B-tree idx_orders_status
-- ------------------------------------------------------------
EXPLAIN (ANALYZE, BUFFERS)
SELECT id, status, created_at
FROM orders
WHERE status = 'SHIPPED';

-- ------------------------------------------------------------
-- Probe B. Partial idx_orders_pending_created_at
-- Must be served by the partial index, not idx_orders_status.
-- ------------------------------------------------------------
EXPLAIN (ANALYZE, BUFFERS)
SELECT id, status, created_at
FROM orders
WHERE status = 'PENDING'
  AND created_at >= now() - interval '60 days';

-- ------------------------------------------------------------
-- Forced plans: same queries, sequential scans discouraged.
-- ------------------------------------------------------------
SET enable_seqscan = off;

-- Q1 forced
EXPLAIN (ANALYZE, BUFFERS)
SELECT c.id,
       c.name,
       SUM(oi.quantity * oi.unit_price) AS revenue
FROM customers c
JOIN orders o       ON o.customer_id = c.id
JOIN order_items oi ON oi.order_id = o.id
GROUP BY c.id, c.name
ORDER BY revenue DESC;

-- Q3 forced
EXPLAIN (ANALYZE, BUFFERS)
SELECT c.id,
       c.name,
       c.email
FROM customers c
WHERE NOT EXISTS (
    SELECT 1
    FROM orders o
    WHERE o.customer_id = c.id
      AND o.created_at >= now() - interval '30 days'
)
ORDER BY c.name;

-- Q4 forced
EXPLAIN (ANALYZE, BUFFERS)
SELECT p.name,
       p.attributes
FROM products p
WHERE p.attributes @> '{"color": "black"}'::jsonb
ORDER BY p.name;

-- Probe A forced
EXPLAIN (ANALYZE, BUFFERS)
SELECT id, status, created_at
FROM orders
WHERE status = 'SHIPPED';

-- Probe B forced
EXPLAIN (ANALYZE, BUFFERS)
SELECT id, status, created_at
FROM orders
WHERE status = 'PENDING'
  AND created_at >= now() - interval '60 days';

RESET enable_seqscan;
