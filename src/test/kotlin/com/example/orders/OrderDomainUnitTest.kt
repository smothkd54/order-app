package com.example.orders

import com.example.orders.application.CustomerLookup
import com.example.orders.application.CustomerNotFoundException
import com.example.orders.application.NewOrderItem
import com.example.orders.application.OrderService
import com.example.orders.application.ProductPrices
import com.example.orders.domain.InvalidOrderStateException
import com.example.orders.domain.Order
import com.example.orders.domain.OrderItem
import com.example.orders.domain.OrderStatus
import com.example.shared.events.InProcessEventBus
import com.example.support.InMemoryOrderRepository
import kotlinx.coroutines.test.runTest
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Lab 9: unit tests for the order use cases against InMemoryOrderRepository.
 * No PostgreSQL, no HTTP, no Docker — these complete in milliseconds.
 */
class OrderDomainUnitTest {

    private val customerId = UUID.randomUUID()
    private val productId = UUID.randomUUID()
    private val repository = InMemoryOrderRepository()

    private fun service(customers: CustomerLookup = CustomerLookup { true }) = OrderService(
        orders = repository,
        customers = customers,
        prices = ProductPrices { BigDecimal("12.50") },
        events = InProcessEventBus(),
    )

    private fun storedOrder(status: OrderStatus): Order {
        val orderId = UUID.randomUUID()
        return repository.save(
            Order(
                id = orderId,
                customerId = customerId,
                status = status,
                createdAt = Instant.now(),
                items = listOf(
                    OrderItem(
                        orderId = orderId,
                        productId = productId,
                        quantity = 1,
                        unitPrice = BigDecimal("12.50"),
                    ),
                ),
            ),
        )
    }

    @Test
    fun `placeOrder creates a PENDING order with the catalogue price`() = runTest {
        val order = service().placeOrder(customerId, listOf(NewOrderItem(productId, 2)))

        assertEquals(OrderStatus.PENDING, order.status)
        assertEquals(1, order.items.size)
        assertEquals(BigDecimal("25.00"), order.total)
        assertEquals(order.id, repository.findById(order.id)?.id)
    }

    @Test
    fun `confirmOrder moves PENDING to CONFIRMED`() = runTest {
        val order = service().placeOrder(customerId, listOf(NewOrderItem(productId, 1)))

        val confirmed = service().confirmOrder(order.id)

        assertEquals(OrderStatus.CONFIRMED, confirmed.status)
        assertEquals(OrderStatus.CONFIRMED, repository.findById(order.id)?.status)
    }

    @Test
    fun `cancelOrder rejects a SHIPPED order`() {
        val shipped = storedOrder(OrderStatus.SHIPPED)

        assertFailsWith<InvalidOrderStateException> {
            service().cancelOrder(shipped.id)
        }
        assertEquals(OrderStatus.SHIPPED, repository.findById(shipped.id)?.status)
    }

    @Test
    fun `placeOrder rejects an empty item list`() = runTest {
        assertFailsWith<IllegalArgumentException> {
            service().placeOrder(customerId, emptyList())
        }
    }

    @Test
    fun `placeOrder rejects an unknown customer`() = runTest {
        assertFailsWith<CustomerNotFoundException> {
            service(customers = CustomerLookup { false })
                .placeOrder(customerId, listOf(NewOrderItem(productId, 1)))
        }
    }

    @Test
    fun `changeStatus rejects PENDING and SHIPPED targets`() {
        val pending = storedOrder(OrderStatus.PENDING)

        OrderStatus.entries
            .filter { it == OrderStatus.PENDING || it == OrderStatus.SHIPPED }
            .forEach { target ->
                assertFailsWith<InvalidOrderStateException> {
                    service().changeStatus(pending.id, target)
                }
            }
    }
}
