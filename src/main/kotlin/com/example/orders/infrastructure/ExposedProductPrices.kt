package com.example.orders.infrastructure

import com.example.orders.application.ProductNotFoundException
import com.example.orders.application.ProductPrices
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import java.math.BigDecimal
import java.util.UUID

/** Reads the current unit price from the products table. */
class ExposedProductPrices(private val database: Database) : ProductPrices {

    override fun priceOf(productId: UUID): BigDecimal = transaction(database) {
        Products.selectAll()
            .where { Products.id eq productId }
            .singleOrNull()
            ?.get(Products.price)
            ?: throw ProductNotFoundException(productId)
    }
}
