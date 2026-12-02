package com.example.domain

import java.math.BigDecimal
import java.util.UUID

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
}
