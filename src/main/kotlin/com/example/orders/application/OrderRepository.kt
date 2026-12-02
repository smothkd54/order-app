package com.example.orders.application

import com.example.orders.domain.Order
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
    /** Inserts a new order or updates the status of an existing one. */
    fun save(order: Order): Order
    fun findById(id: UUID): Order?
    fun findPendingOrders(): List<Order>
}
