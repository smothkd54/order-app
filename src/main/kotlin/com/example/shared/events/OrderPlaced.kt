package com.example.shared.events

import java.time.Instant
import java.util.UUID

/**
 * Published by the orders module once an order has been committed.
 *
 * This is the one recorded deviation from "define the event in the Orders
 * module": the type sits in `shared` because `customers` must not depend on
 * `orders`, and the syllabus's own ArchUnit rule forbids that dependency.
 */
data class OrderPlaced(
    val orderId: UUID,
    val customerId: UUID,
    override val occurredAt: Instant = Instant.now(),
) : DomainEvent
