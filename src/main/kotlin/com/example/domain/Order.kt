package com.example.domain

import java.time.Instant
import java.util.UUID

data class Order(
    val id: UUID,
    val customerId: UUID,
    val status: OrderStatus,
    val createdAt: Instant,
)
