package com.example.orders.application

import com.example.orders.domain.InvalidOrderStateException
import com.example.orders.domain.Order
import com.example.orders.domain.OrderItem
import com.example.orders.domain.OrderStatus
import com.example.shared.events.InProcessEventBus
import com.example.shared.events.OrderPlaced
import java.time.Instant
import java.util.UUID

/**
 * Use cases for the orders module.
 *
 * It depends only on ports and the shared event contract: no Exposed, no
 * customers types, no Ktor. That is what makes the service tests below run
 * against fakes in milliseconds.
 */
class OrderService(
    private val orders: OrderRepository,
    private val customers: CustomerLookup,
    private val prices: ProductPrices,
    private val events: InProcessEventBus,
    // Lab 8: a no-op default keeps the existing service tests unchanged;
    // the composition root injects ExposedAuditTrail.
    private val auditTrail: AuditTrail = AuditTrail { },
) {

    suspend fun placeOrder(customerId: UUID, items: List<NewOrderItem>): Order {
        require(items.isNotEmpty()) { "an order needs at least one item" }
        if (!customers.exists(customerId)) throw CustomerNotFoundException(customerId)

        val orderId = UUID.randomUUID()
        val lines = items.map { item ->
            // Price is read from the catalogue here, not supplied by the client.
            OrderItem(
                orderId = orderId,
                productId = item.productId,
                quantity = item.quantity,
                unitPrice = prices.priceOf(item.productId),
            )
        }
        val order = orders.create(
            Order(orderId, customerId, OrderStatus.PENDING, Instant.now(), lines)
        )
        // create() owns its transaction, so by this line the row is committed.
        events.publish(OrderPlaced(order.id, customerId))
        return order
    }

    fun getOrder(orderId: UUID): Order =
        orders.findWithItems(orderId) ?: throw OrderNotFoundException(orderId)

    fun listOrders(status: OrderStatus?): List<Order> = orders.findByStatus(status)

    /**
     * Lab 6: the HTTP status target is translated into the aggregate's own
     * transitions. PENDING and SHIPPED have no transition on Order, so they are
     * rejected as invalid states rather than written raw.
     *
     * Lab 8: [actorId] is the authenticated user from the JWT. When present, the
     * transition also writes an audit row.
     */
    fun changeStatus(orderId: UUID, target: OrderStatus, actorId: UUID? = null): Order = when (target) {
        OrderStatus.CONFIRMED -> confirmOrder(orderId, actorId)
        OrderStatus.CANCELLED -> cancelOrder(orderId, actorId)
        OrderStatus.PENDING, OrderStatus.SHIPPED ->
            throw InvalidOrderStateException("order $orderId cannot be moved to $target")
    }

    fun confirmOrder(orderId: UUID, actorId: UUID? = null): Order {
        val order = orders.findById(orderId) ?: throw OrderNotFoundException(orderId)
        val saved = orders.save(order.confirm())
        recordAudit(actorId, ACTION_CONFIRMED, orderId)
        return saved
    }

    fun cancelOrder(orderId: UUID, actorId: UUID? = null): Order {
        val order = orders.findById(orderId) ?: throw OrderNotFoundException(orderId)
        val saved = orders.save(order.cancel())
        recordAudit(actorId, ACTION_CANCELLED, orderId)
        return saved
    }

    private fun recordAudit(actorId: UUID?, action: String, orderId: UUID) {
        if (actorId != null) auditTrail.record(StatusChangeAudit(actorId, action, orderId))
    }

    private companion object {
        const val ACTION_CONFIRMED = "ORDER_CONFIRMED"
        const val ACTION_CANCELLED = "ORDER_CANCELLED"
    }
}
