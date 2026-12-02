package com.example.orders.infrastructure

import com.example.customers.infrastructure.Customers
import com.example.orders.domain.OrderStatus
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.java.javaUUID
import org.jetbrains.exposed.v1.javatime.CurrentTimestamp
import org.jetbrains.exposed.v1.javatime.timestamp

object Orders : Table("orders") {
    val id = javaUUID("id").autoGenerate()
    val customerId = javaUUID("customer_id") references Customers.id
    val status = enumerationByName("status", 20, OrderStatus::class)
    val createdAt = timestamp("created_at").defaultExpression(CurrentTimestamp)

    override val primaryKey = PrimaryKey(id)
}
