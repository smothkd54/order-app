package com.example.orders.application

import com.example.orders.domain.Order
import com.example.orders.domain.OrderStatus
import java.util.UUID

/**
 * One requested line of a new order. It deliberately carries no price: the unit
 * price is read from `products` when the order is placed, so a client cannot
 * choose what it pays.
 */
data class NewOrderItem(
    val productId: UUID,
    val quantity: Int,
) {
    init {
        require(quantity > 0) { "quantity must be positive, was $quantity" }
    }
}

/** Port for order persistence, implemented by ExposedOrderRepository. */
interface OrderRepository {

    /** Lab 5: inserts the order and all of its items in one transaction. */
    fun create(order: Order): Order

    /**
     * Lab 4's aggregate save, now optimistic: a new order is inserted, an existing
     * one is updated with `WHERE id = ? AND version = ?`. Zero rows updated means
     * another writer won the race, so this throws [OptimisticLockException].
     */
    fun save(order: Order): Order

    fun findById(id: UUID): Order?

    /** Lab 5: one join query that returns the order and its items. */
    fun findWithItems(orderId: UUID): Order?

    fun findPendingOrders(): List<Order>

    /**
     * Lab 6: every order when [status] is null, otherwise only that status.
     * Newest first (`created_at DESC`, then `id ASC`) so list responses are stable.
     */
    fun findByStatus(status: OrderStatus?): List<Order>

    /** Lab 5: PENDING orders older than [days], served by the partial index. */
    fun findPendingOlderThan(days: Long): List<Order>

    /**
     * Lab 5: raw status update. The status change and version bump are one
     * atomic statement, so false means only that the id does not exist.
     */
    fun updateStatus(orderId: UUID, newStatus: OrderStatus): Boolean
}
