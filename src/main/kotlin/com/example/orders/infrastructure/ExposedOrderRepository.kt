package com.example.orders.infrastructure

import com.example.orders.application.OptimisticLockException
import com.example.orders.application.OrderRepository
import com.example.orders.domain.Order
import com.example.orders.domain.OrderItem
import com.example.orders.domain.OrderStatus
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.core.plus
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * Exposed implementation of the orders port.
 *
 * Every method owns its transaction. `create` inserts the order and all of its
 * lines atomically; `save` is the optimistic upsert used by the service, and
 * `updateStatus` is the raw status update Lab 5 asks for.
 */
class ExposedOrderRepository(private val database: Database) : OrderRepository {

    override fun create(order: Order): Order = transaction(database) {
        insertOrder(order)
        order.copy(version = 0)
    }

    override fun save(order: Order): Order = transaction(database) {
        val currentVersion = Orders.selectAll()
            .where { Orders.id eq order.id }
            .singleOrNull()
            ?.get(Orders.version)

        if (currentVersion == null) {
            insertOrder(order)
            order.copy(version = 0)
        } else {
            // `order.version` is the version the caller loaded. A concurrent
            // writer bumps it, so this statement updates zero rows and we throw.
            updateExisting(order, order.status)
        }
    }

    override fun findById(id: UUID): Order? = transaction(database) {
        loadWithItems(id)
    }

    override fun findWithItems(orderId: UUID): Order? = transaction(database) {
        loadWithItems(orderId)
    }

    override fun findPendingOrders(): List<Order> = transaction(database) {
        Orders.selectAll()
            .where { Orders.status eq OrderStatus.PENDING }
            .orderBy(Orders.createdAt)
            .map { row -> row.toOrder(loadItems(row[Orders.id])) }
    }

    override fun findByStatus(status: OrderStatus?): List<Order> = transaction(database) {
        val base = Orders.selectAll()
        val filtered = if (status == null) base else base.where { Orders.status eq status }
        filtered
            .orderBy(Orders.createdAt to SortOrder.DESC, Orders.id to SortOrder.ASC)
            .map { row -> row.toOrder(loadItems(row[Orders.id])) }
    }

    override fun findPendingOlderThan(days: Long): List<Order> {
        require(days >= 0) { "days must not be negative, was $days" }
        return transaction(database) {
            val cutoff = Instant.now().minus(days, ChronoUnit.DAYS)
            Orders.selectAll()
                .where { (Orders.status eq OrderStatus.PENDING) and (Orders.createdAt less cutoff) }
                .orderBy(Orders.createdAt)
                .map { row -> row.toOrder(loadItems(row[Orders.id])) }
        }
    }

    override fun updateStatus(orderId: UUID, newStatus: OrderStatus): Boolean =
        transaction(database) {
            // One statement: the row lock makes the status change and version bump
            // atomic, so zero rows can only mean the id does not exist.
            val updated = Orders.update({ Orders.id eq orderId }) {
                it[status] = newStatus
                // Exposed 1.0 exposes `plus` as a top-level operator; the old
                // SqlExpressionBuilder receiver is deprecated.
                it.update(Orders.version, Orders.version + 1)
            }
            updated > 0
        }

    private fun insertOrder(order: Order) {
        Orders.insert {
            it[id] = order.id
            it[customerId] = order.customerId
            it[status] = order.status
            it[version] = 0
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
    }

    private fun updateExisting(order: Order, newStatus: OrderStatus): Order {
        val updated = Orders.update({
            (Orders.id eq order.id) and (Orders.version eq order.version)
        }) {
            it[status] = newStatus
            it[version] = order.version + 1
        }
        if (updated == 0) throw OptimisticLockException(order.id, order.version)
        return order.copy(status = newStatus, version = order.version + 1)
    }

    /** One left join, so an order with no items still comes back. */
    private fun loadWithItems(orderId: UUID): Order? {
        val rows = (Orders leftJoin OrderItems)
            .selectAll()
            .where { Orders.id eq orderId }
            .toList()

        val first = rows.firstOrNull() ?: return null
        val items = rows.mapNotNull { row ->
            val itemOrderId = row.getOrNull(OrderItems.orderId) ?: return@mapNotNull null
            OrderItem(
                orderId = itemOrderId,
                productId = row[OrderItems.productId],
                quantity = row[OrderItems.quantity],
                unitPrice = row[OrderItems.unitPrice],
            )
        }
        return first.toOrder(items)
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
        version = this[Orders.version],
    )
}
