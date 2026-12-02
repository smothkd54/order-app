package com.example.lab2.dsl

import com.example.orders.domain.Product
import com.example.orders.infrastructure.Products
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import java.math.BigDecimal
import java.util.UUID

/**
 * Product CRUD with the Exposed DSL, used only by the Laboratory 2 script.
 * Callers own the transaction.
 */
object Lab2ProductDsl {

    fun create(name: String, price: BigDecimal): Product {
        val product = Product(UUID.randomUUID(), name, price)
        Products.insert {
            it[id] = product.id
            it[Products.name] = product.name
            it[Products.price] = product.price
        }
        return product
    }

    fun all(): List<Product> =
        Products.selectAll().map { it.toProduct() }

    private fun ResultRow.toProduct() = Product(
        id = this[Products.id],
        name = this[Products.name],
        price = this[Products.price],
    )
}
