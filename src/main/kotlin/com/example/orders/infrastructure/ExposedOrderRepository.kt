package com.example.orders.infrastructure

import com.example.orders.application.OrderRepository
import com.example.orders.domain.Order
import com.example.orders.domain.OrderItem
import com.example.orders.domain.OrderStatus
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import java.util.UUID

/**
 * Exposed implementation of the orders port.
 *
 * `save` upserts: a new aggregate inserts the order and all of its lines in one
 * transaction, an existing one updates the status. Either way the caller sees
 * committed state when the method returns, which is what lets the service emit
 * OrderPlaced afterwards.
 */
class ExposedOrderRepository(private val database: Database) : OrderRepository {

    override fun save(order: Order): Order = transaction(database) {
        val existing = Orders.selectAll()
            .where { Orders.id eq order.id }
            .singleOrNull()

        if (existing == null) {
            Orders.insert {
                it[id] = order.id
                it[customerId] = order.customerId
                it[status] = order.status
                it[createdAt] = order.createdAt
            }
            order.items.forEach { item ->
                OrderItems.insert {
                    it[OrderItems.orderId] = item.orderId
                    it[OrderItems.productId] = item.productId
                    it[OrderItems.quantity] = item.quantity
                    it[OrderItems.unitPrice] = item.unitPrice
                }
            }
        } else {
            Orders.update({ Orders.id eq order.id }) {
                it[status] = order.status
            }
        }
        order
    }

    override fun findById(id: UUID): Order? = transaction(database) {
        Orders.selectAll()
            .where { Orders.id eq id }
            .singleOrNull()
            ?.toOrder(loadItems(id))
    }

    override fun findPendingOrders(): List<Order> = transaction(database) {
        Orders.selectAll()
            .where { Orders.status eq OrderStatus.PENDING }
            .orderBy(Orders.createdAt)
            .map { row -> row.toOrder(loadItems(row[Orders.id])) }
    }

    private fun loadItems(orderId: UUID): List<OrderItem> =
        OrderItems.selectAll()
            .where { OrderItems.orderId eq orderId }
            .map { row ->
                OrderItem(
                    orderId = row[OrderItems.orderId],
                    productId = row[OrderItems.productId],
                    quantity = row[OrderItems.quantity],
                    unitPrice = row[OrderItems.unitPrice],
                )
            }

    private fun ResultRow.toOrder(items: List<OrderItem>) = Order(
        id = this[Orders.id],
        customerId = this[Orders.customerId],
        status = this[Orders.status],
        createdAt = this[Orders.createdAt],
        items = items,
    )
}
