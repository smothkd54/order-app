package com.example.lab2.dsl

import com.example.customers.infrastructure.Customers
import com.example.orders.domain.Order
import com.example.orders.domain.OrderStatus
import com.example.orders.infrastructure.OrderItems
import com.example.orders.infrastructure.Orders
import com.example.orders.infrastructure.Products
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.math.BigDecimal
import java.util.UUID

/** One line of a new order; the price is copied so later product edits cannot change history. */
data class Lab2OrderItem(
    val productId: UUID,
    val quantity: Int,
    val unitPrice: BigDecimal,
)

data class OrderLine(
    val productName: String,
    val quantity: Int,
    val unitPrice: BigDecimal,
) {
    val lineTotal: BigDecimal get() = unitPrice.multiply(BigDecimal(quantity))
}

data class OrderDetails(
    val order: Order,
    val customerName: String,
    val customerEmail: String,
    val lines: List<OrderLine>,
) {
    val total: BigDecimal get() = lines.fold(BigDecimal.ZERO) { sum, line -> sum + line.lineTotal }
}

/**
 * Order CRUD with the Exposed DSL, used only by the Laboratory 2 script.
 * Callers own the transaction.
 */
object Lab2OrderDsl {

    fun placeOrder(customerId: UUID, items: List<Lab2OrderItem>): Order {
        require(items.isNotEmpty()) { "an order needs at least one item" }
        val orderId = UUID.randomUUID()

        Orders.insert {
            it[id] = orderId
            it[Orders.customerId] = customerId
            it[Orders.status] = OrderStatus.PENDING
        }
        items.forEach { item ->
            OrderItems.insert {
                it[OrderItems.orderId] = orderId
                it[OrderItems.productId] = item.productId
                it[OrderItems.quantity] = item.quantity
                it[OrderItems.unitPrice] = item.unitPrice
            }
        }

        return findById(orderId) ?: error("order $orderId disappeared right after insert")
    }

    fun findById(id: UUID): Order? =
        Orders.selectAll()
            .where { Orders.id eq id }
            .singleOrNull()
            ?.toOrder()

    fun findByCustomer(customerId: UUID): List<Order> =
        Orders.selectAll()
            .where { Orders.customerId eq customerId }
            .orderBy(Orders.createdAt)
            .map { it.toOrder() }

    fun updateStatus(id: UUID, status: OrderStatus): Int =
        Orders.update({ Orders.id eq id }) {
            it[Orders.status] = status
        }

    /** Join used by the syllabus's "For complex queries, use joins" step. */
    fun details(id: UUID): OrderDetails? {
        val row = (Orders innerJoin Customers)
            .selectAll()
            .where { Orders.id eq id }
            .singleOrNull()
            ?: return null

        val lines = (OrderItems innerJoin Products)
            .selectAll()
            .where { OrderItems.orderId eq id }
            .map { line ->
                OrderLine(
                    productName = line[Products.name],
                    quantity = line[OrderItems.quantity],
                    unitPrice = line[OrderItems.unitPrice],
                )
            }

        return OrderDetails(
            order = row.toOrder(),
            customerName = row[Customers.name],
            customerEmail = row[Customers.email],
            lines = lines,
        )
    }

    private fun ResultRow.toOrder() = Order(
        id = this[Orders.id],
        customerId = this[Orders.customerId],
        status = this[Orders.status],
        createdAt = this[Orders.createdAt],
        version = this[Orders.version],
    )
}
