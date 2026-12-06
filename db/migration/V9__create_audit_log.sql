-- ============================================================
-- Laboratory 8 - audit trail for order status changes
--
-- Deliberately has no foreign keys: an audit row must survive a
-- deleted user or order. The API writes one row per transition,
-- carrying the JWT user id, the action, the order id and the time.
-- ============================================================

CREATE TABLE audit_log (
    id          UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     UUID         NOT NULL,
    action      VARCHAR(50)  NOT NULL,
    order_id    UUID         NOT NULL,
    occurred_at TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_audit_log_order_id ON audit_log (order_id);
