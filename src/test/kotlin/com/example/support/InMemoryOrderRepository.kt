package com.example.support

import com.example.orders.application.OrderRepository
import com.example.orders.domain.Order
import com.example.orders.domain.OrderStatus
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * Lab 9: the fake repository used by the unit tests. It implements the same port
 * as ExposedOrderRepository but stores aggregates in a map, so the tests run in
 * milliseconds and need neither Docker nor PostgreSQL.
 *
 * It deliberately does not emulate optimistic locking: the unit tests are about
 * the aggregate and the service, while the real conditional-write behaviour is
 * exercised against the Testcontainers database.
 */
class InMemoryOrderRepository : OrderRepository {

    private val stored = linkedMapOf<UUID, Order>()

    val all: List<Order> get() = stored.values.toList()

    override fun create(order: Order): Order {
        stored[order.id] = order
        return order
    }

    override fun save(order: Order): Order {
        stored[order.id] = order
        return order
    }

    override fun findById(id: UUID): Order? = stored[id]

    override fun findWithItems(orderId: UUID): Order? = stored[orderId]

    override fun findPendingOrders(): List<Order> =
        stored.values.filter { it.status == OrderStatus.PENDING }

    override fun findByStatus(status: OrderStatus?): List<Order> =
        stored.values
            .filter { status == null || it.status == status }
            .sortedWith(compareByDescending<Order> { it.createdAt }.thenBy { it.id })

    override fun findPendingOlderThan(days: Long): List<Order> {
        val cutoff = Instant.now().minus(days, ChronoUnit.DAYS)
        return stored.values.filter {
            it.status == OrderStatus.PENDING && it.createdAt.isBefore(cutoff)
        }
    }

    override fun updateStatus(orderId: UUID, newStatus: OrderStatus): Boolean {
        val order = stored[orderId] ?: return false
        stored[orderId] = order.copy(status = newStatus)
        return true
    }
}
