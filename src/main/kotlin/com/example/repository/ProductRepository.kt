package com.example.repository

import com.example.domain.Product
import com.example.schema.Products
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import java.math.BigDecimal
import java.util.UUID

object ProductRepository {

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
