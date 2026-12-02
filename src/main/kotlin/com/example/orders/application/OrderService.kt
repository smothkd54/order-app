package com.example.orders.application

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

    fun confirmOrder(orderId: UUID): Order {
        val order = orders.findById(orderId) ?: throw OrderNotFoundException(orderId)
        return orders.save(order.confirm())
    }

    fun cancelOrder(orderId: UUID): Order {
        val order = orders.findById(orderId) ?: throw OrderNotFoundException(orderId)
        return orders.save(order.cancel())
    }
}
