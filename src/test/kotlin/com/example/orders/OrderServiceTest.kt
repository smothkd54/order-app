package com.example.orders

import com.example.orders.application.CustomerLookup
import com.example.orders.application.CustomerNotFoundException
import com.example.orders.application.NewOrderItem
import com.example.orders.application.OrderNotFoundException
import com.example.orders.application.OrderRepository
import com.example.orders.application.OrderService
import com.example.orders.application.ProductPrices
import com.example.orders.domain.InvalidOrderStateException
import com.example.orders.domain.Order
import com.example.orders.domain.OrderItem
import com.example.orders.domain.OrderStatus
import com.example.shared.events.InProcessEventBus
import com.example.shared.events.OrderPlaced
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import java.math.BigDecimal
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Service-level tests for the invariants. No database, no HTTP: the ports are
 * fakes, so these run in milliseconds and never touch corporate_dev.
 */
class OrderServiceTest {

    private val customerId = UUID.randomUUID()
    private val productId = UUID.randomUUID()

    private fun service(
        repository: InMemoryOrderRepository = InMemoryOrderRepository(),
        customers: CustomerLookup = CustomerLookup { true },
        events: InProcessEventBus = InProcessEventBus(),
    ) = OrderService(
        orders = repository,
        customers = customers,
        prices = ProductPrices { BigDecimal("10.00") },
        events = events,
    )

    private fun orderWith(
        status: OrderStatus,
        items: List<OrderItem> = listOf(item(UUID.randomUUID())),
    ): Order = Order(UUID.randomUUID(), customerId, status, Instant.now(), items)

    private fun item(orderId: UUID) =
        OrderItem(orderId, productId, quantity = 1, unitPrice = BigDecimal("10.00"))

    @Test
    fun `confirming an order without items is rejected`() {
        val repository = InMemoryOrderRepository()
        val order = repository.save(orderWith(OrderStatus.PENDING, items = emptyList()))

        val error = assertFailsWith<InvalidOrderStateException> {
            service(repository).confirmOrder(order.id)
        }
        assertTrue(error.message!!.contains("no items"), error.message)
    }

    @Test
    fun `confirming a cancelled order is rejected`() {
        val repository = InMemoryOrderRepository()
        val order = repository.save(orderWith(OrderStatus.CANCELLED))

        assertFailsWith<InvalidOrderStateException> {
            service(repository).confirmOrder(order.id)
        }
    }

    @Test
    fun `cancelling a shipped order is rejected`() {
        val repository = InMemoryOrderRepository()
        val order = repository.save(orderWith(OrderStatus.SHIPPED))

        val error = assertFailsWith<InvalidOrderStateException> {
            service(repository).cancelOrder(order.id)
        }
        assertTrue(error.message!!.contains("SHIPPED"), error.message)
    }

    @Test
    fun `cancelling an already cancelled order is rejected`() {
        val repository = InMemoryOrderRepository()
        val order = repository.save(orderWith(OrderStatus.CANCELLED))

        assertFailsWith<InvalidOrderStateException> {
            service(repository).cancelOrder(order.id)
        }
    }

    @Test
    fun `placing an order for an unknown customer is rejected`() = runTest {
        val repository = InMemoryOrderRepository()

        assertFailsWith<CustomerNotFoundException> {
            service(repository, customers = CustomerLookup { false })
                .placeOrder(UUID.randomUUID(), listOf(NewOrderItem(productId, 1)))
        }
        assertTrue(repository.findPendingOrders().isEmpty())
    }

    @Test
    fun `placing an order copies the catalogue price`() = runTest {
        val repository = InMemoryOrderRepository()
        val order = service(repository).placeOrder(
            customerId,
            listOf(NewOrderItem(productId, quantity = 2)),
        )

        assertEquals(OrderStatus.PENDING, order.status)
        assertEquals(0, BigDecimal("20.00").compareTo(order.total))
        assertEquals(BigDecimal("10.00"), order.items.single().unitPrice)
    }

    @Test
    fun `placeOrder publishes OrderPlaced after the order is stored`() = runTest {
        val repository = InMemoryOrderRepository()
        val bus = InProcessEventBus()
        val received = CompletableDeferred<OrderPlaced>()

        val collector = launch(start = CoroutineStart.UNDISPATCHED) {
            bus.events.collect { event ->
                if (event is OrderPlaced) received.complete(event)
            }
        }

        val order = service(repository, events = bus)
            .placeOrder(customerId, listOf(NewOrderItem(productId, 1)))

        val event = withTimeout(2_000) { received.await() }
        assertEquals(order.id, event.orderId)
        assertEquals(customerId, event.customerId)
        assertNotNull(
            repository.findById(event.orderId),
            "the event must arrive only after the order is committed",
        )
        collector.cancel()
    }

    @Test
    fun `getOrder throws when the id does not exist`() {
        assertFailsWith<OrderNotFoundException> {
            service().getOrder(UUID.randomUUID())
        }
    }

    @Test
    fun `changeStatus confirms a pending order`() {
        val repository = InMemoryOrderRepository()
        val order = repository.save(orderWith(OrderStatus.PENDING))

        val updated = service(repository).changeStatus(order.id, OrderStatus.CONFIRMED)

        assertEquals(OrderStatus.CONFIRMED, updated.status)
    }

    @Test
    fun `changeStatus cancels a pending order`() {
        val repository = InMemoryOrderRepository()
        val order = repository.save(orderWith(OrderStatus.PENDING))

        val updated = service(repository).changeStatus(order.id, OrderStatus.CANCELLED)

        assertEquals(OrderStatus.CANCELLED, updated.status)
    }

    @Test
    fun `changeStatus rejects targets the domain cannot reach`() {
        val repository = InMemoryOrderRepository()
        val order = repository.save(orderWith(OrderStatus.PENDING))
        val service = service(repository)

        for (target in listOf(OrderStatus.PENDING, OrderStatus.SHIPPED)) {
            assertFailsWith<InvalidOrderStateException> {
                service.changeStatus(order.id, target)
            }
        }
    }

    private class InMemoryOrderRepository : OrderRepository {
        private val stored = linkedMapOf<UUID, Order>()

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
}
