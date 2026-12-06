package com.example.orders

import com.example.orders.domain.Order
import com.example.orders.domain.OrderItem
import com.example.orders.domain.OrderStatus
import com.example.orders.infrastructure.ExposedOrderRepository
import com.example.orders.infrastructure.OrderItems
import com.example.orders.infrastructure.Orders
import com.example.support.Fixtures
import com.example.support.TestDatabase
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.exceptions.ExposedSQLException
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import java.math.BigDecimal
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Lab 5 integration tests against the real `corporate_test` database. Each test
 * starts from an empty schema with one customer and two products.
 */
class OrderRepositoryIntegrationTest {

    private val repository = ExposedOrderRepository(TestDatabase.database)
    private lateinit var fixtures: Fixtures

    @BeforeTest
    fun setUp() {
        fixtures = TestDatabase.truncateAndLoadFixtures()
    }

    @Test
    fun `create inserts the order and its items`() {
        val created = repository.create(
            order(items = listOf(fixtures.productA to 2, fixtures.productB to 1))
        )

        assertEquals(0, created.version)
        val loaded = repository.findWithItems(created.id)
        assertNotNull(loaded)
        assertEquals(OrderStatus.PENDING, loaded.status)
        assertEquals(2, loaded.items.size)
        assertEquals(0, BigDecimal("45.50").compareTo(loaded.total))
        assertEquals(0, loaded.version)
    }

    @Test
    fun `findWithItems returns an order that has no items`() {
        val created = repository.create(order(items = emptyList()))

        val loaded = repository.findWithItems(created.id)
        assertNotNull(loaded)
        assertTrue(loaded.items.isEmpty())
    }

    @Test
    fun `create rolls back when an item references a missing product`() {
        val bad = order(items = listOf(UUID.randomUUID() to 1))

        assertFailsWith<ExposedSQLException> { repository.create(bad) }

        assertEquals(0L, count(Orders))
        assertEquals(0L, count(OrderItems))
    }

    @Test
    fun `updateStatus changes the status and bumps the version`() {
        val created = repository.create(order())

        assertTrue(repository.updateStatus(created.id, OrderStatus.CONFIRMED))

        val loaded = repository.findWithItems(created.id)
        assertNotNull(loaded)
        assertEquals(OrderStatus.CONFIRMED, loaded.status)
        assertEquals(1, loaded.version)
    }

    @Test
    fun `updateStatus returns false for an unknown id`() {
        assertFalse(repository.updateStatus(UUID.randomUUID(), OrderStatus.CONFIRMED))
    }

    @Test
    fun `findPendingOlderThan returns only old pending orders`() {
        val oldPending = repository.create(
            order(createdAt = Instant.now().minus(40, ChronoUnit.DAYS))
        )
        repository.create(order(createdAt = Instant.now().minus(1, ChronoUnit.DAYS)))
        repository.create(
            order(
                status = OrderStatus.CONFIRMED,
                createdAt = Instant.now().minus(40, ChronoUnit.DAYS),
            )
        )

        val result = repository.findPendingOlderThan(30)

        assertEquals(listOf(oldPending.id), result.map { it.id })
    }

    @Test
    fun `findByStatus filters and returns newest first`() {
        val olderPending = repository.create(
            order(createdAt = Instant.parse("2026-01-01T00:00:00Z"))
        )
        val newerConfirmed = repository.create(
            order(
                status = OrderStatus.CONFIRMED,
                createdAt = Instant.parse("2026-02-01T00:00:00Z"),
            )
        )
        val cancelled = repository.create(
            order(
                status = OrderStatus.CANCELLED,
                createdAt = Instant.parse("2025-12-01T00:00:00Z"),
            )
        )

        assertEquals(
            listOf(newerConfirmed.id),
            repository.findByStatus(OrderStatus.CONFIRMED).map { it.id },
        )
        assertEquals(
            listOf(newerConfirmed.id, olderPending.id, cancelled.id),
            repository.findByStatus(null).map { it.id },
        )
    }

    private fun order(
        items: List<Pair<UUID, Int>> = listOf(fixtures.productA to 1),
        status: OrderStatus = OrderStatus.PENDING,
        createdAt: Instant = Instant.now(),
    ): Order {
        val id = UUID.randomUUID()
        return Order(
            id = id,
            customerId = fixtures.customerId,
            status = status,
            createdAt = createdAt,
            items = items.map { (productId, quantity) ->
                OrderItem(
                    orderId = id,
                    productId = productId,
                    quantity = quantity,
                    unitPrice = if (productId == fixtures.productB) {
                        BigDecimal("25.50")
                    } else {
                        BigDecimal("10.00")
                    },
                )
            },
        )
    }

    private fun count(table: Table): Long = transaction(TestDatabase.database) {
        table.selectAll().count()
    }
}
