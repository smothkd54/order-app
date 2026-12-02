package com.example.orders.domain

import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

/**
 * Order aggregate. The state transitions live on the entity so the service
 * cannot skip them: `confirm()` and `cancel()` are the only ways to move an
 * order, and both reject illegal transitions with InvalidOrderStateException.
 */
data class Order(
    val id: UUID,
    val customerId: UUID,
    val status: OrderStatus,
    val createdAt: Instant,
    val items: List<OrderItem> = emptyList(),
    /** Lab 5: the row version this aggregate was loaded with. New orders start at 0. */
    val version: Int = 0,
) {
    val total: BigDecimal
        get() = items.fold(BigDecimal.ZERO) { sum, item -> sum + item.lineTotal }

    /** PENDING -> CONFIRMED. An order without items cannot be confirmed. */
    fun confirm(): Order {
        if (status != OrderStatus.PENDING) {
            throw InvalidOrderStateException("order $id is $status and can only be confirmed from PENDING")
        }
        if (items.isEmpty()) {
            throw InvalidOrderStateException("order $id has no items and cannot be confirmed")
        }
        return copy(status = OrderStatus.CONFIRMED)
    }

    /**
     * PENDING or CONFIRMED -> CANCELLED. SHIPPED has already left the building,
     * and CANCELLED is already terminal, so neither can be cancelled again.
     */
    fun cancel(): Order {
        if (status == OrderStatus.SHIPPED) {
            throw InvalidOrderStateException("order $id is SHIPPED and cannot be cancelled")
        }
        if (status == OrderStatus.CANCELLED) {
            throw InvalidOrderStateException("order $id is already CANCELLED")
        }
        return copy(status = OrderStatus.CANCELLED)
    }
}
