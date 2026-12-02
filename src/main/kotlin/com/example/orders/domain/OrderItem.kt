package com.example.orders.domain

import java.math.BigDecimal
import java.util.UUID

/**
 * One line of an order. `unitPrice` is the price copied from `products` when
 * the order is placed, so later product edits cannot rewrite order history.
 */
data class OrderItem(
    val orderId: UUID,
    val productId: UUID,
    val quantity: Int,
    val unitPrice: BigDecimal,
) {
    init {
        require(quantity > 0) { "order item quantity must be positive, was $quantity" }
        require(unitPrice >= BigDecimal.ZERO) { "order item unit price must not be negative, was $unitPrice" }
    }

    val lineTotal: BigDecimal get() = unitPrice.multiply(BigDecimal(quantity))
}
