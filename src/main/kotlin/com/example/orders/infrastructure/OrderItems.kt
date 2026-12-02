package com.example.orders.infrastructure

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.java.javaUUID

/**
 * A surrogate key is used rather than a composite (order_id, product_id) key so
 * the same product can appear on two lines of one order. Lab 3 keeps the same shape.
 */
object OrderItems : Table("order_items") {
    val id = javaUUID("id").autoGenerate()
    val orderId = javaUUID("order_id") references Orders.id
    val productId = javaUUID("product_id") references Products.id
    val quantity = integer("quantity")
    val unitPrice = decimal("unit_price", 12, 2)

    override val primaryKey = PrimaryKey(id)
}
