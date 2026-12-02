-- ============================================================
-- Laboratory 3 - analytical queries
--
-- Labels are plain SQL comments, so this file runs unchanged in
-- psql and in the GigaIDE SQL console.
--
-- Revenue policy: every order with items counts, including
-- CANCELLED ones. The lab says "total revenue", not "collected
-- revenue". Add `AND o.status <> 'CANCELLED'` if you want realised
-- revenue instead.
--
-- Run with:
--   psql -w -h localhost -p 5434 -U gigaide -d corporate_dev -v ON_ERROR_STOP=1 -f lab3/queries.sql
-- ============================================================

-- ------------------------------------------------------------
-- Q1. Total revenue per customer
-- orders + order_items, SUM(quantity * unit_price), GROUP BY.
-- INNER JOIN: Carol has no orders, so only 4 of the 5 customers.
-- ------------------------------------------------------------
SELECT c.id,
       c.name,
       SUM(oi.quantity * oi.unit_price) AS revenue
FROM customers c
JOIN orders o       ON o.customer_id = c.id
JOIN order_items oi ON oi.order_id = o.id
GROUP BY c.id, c.name
ORDER BY revenue DESC;

-- ------------------------------------------------------------
-- Q2. Top 3 best-selling products by units sold
-- Units, not revenue: SUM(quantity).
-- ------------------------------------------------------------
SELECT p.name,
       SUM(oi.quantity) AS units_sold
FROM order_items oi
JOIN products p ON p.id = oi.product_id
GROUP BY p.name
ORDER BY units_sold DESC, p.name
LIMIT 3;

-- ------------------------------------------------------------
-- Q3. Customers who have not placed an order in the last 30 days
-- NOT EXISTS covers both "no recent order" and "no order at all",
-- which a LEFT JOIN ... IS NULL also does.
-- Expected: Alice (newest order 35 days ago) and Carol (none).
-- ------------------------------------------------------------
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
-- Q4. Products whose JSONB attributes contain "color": "black"
-- The containment operator @> is what the GIN index serves.
-- ------------------------------------------------------------
SELECT p.name,
       p.attributes
FROM products p
WHERE p.attributes @> '{"color": "black"}'::jsonb
ORDER BY p.name;

-- ------------------------------------------------------------
-- Q5. Monthly revenue compared with the previous month (CTE + LAG)
-- The first month has no predecessor, so previous_month_revenue
-- and change are NULL there.
-- ------------------------------------------------------------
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
