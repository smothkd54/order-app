package com.example.orders.domain

import java.math.BigDecimal
import java.util.UUID

data class Product(
    val id: UUID,
    val name: String,
    val price: BigDecimal,
) {
    init {
        require(name.isNotBlank()) { "product name must not be blank" }
        require(price > BigDecimal.ZERO) { "product price must be greater than zero, was $price" }
    }
}
