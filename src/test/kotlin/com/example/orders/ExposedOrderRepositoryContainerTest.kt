package com.example.orders

import com.example.orders.application.OptimisticLockException
import com.example.orders.domain.Order
import com.example.orders.domain.OrderItem
import com.example.orders.domain.OrderStatus
import com.example.orders.infrastructure.ExposedOrderRepository
import com.example.orders.infrastructure.OrderItems
import com.example.orders.infrastructure.Orders
import com.example.support.DatabaseTest
import org.jetbrains.exposed.v1.exceptions.ExposedSQLException
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import java.math.BigDecimal
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Lab 9: integration tests for the real Exposed repository against the
 * Testcontainers PostgreSQL started by [DatabaseTest]. Nothing here touches the
 * native `corporate_test` database.
 */
class ExposedOrderRepositoryContainerTest : DatabaseTest() {

    // Lazy because the container only starts in @BeforeAll, after construction.
    private val repository by lazy { ExposedOrderRepository(DatabaseTest.database) }

    private fun newOrder(
        customerId: UUID,
        status: OrderStatus = OrderStatus.PENDING,
        createdAt: Instant = Instant.now(),
        items: List<Pair<UUID, Int>> = emptyList(),
    ): Order {
        val orderId = UUID.randomUUID()
        return Order(
            id = orderId,
            customerId = customerId,
            status = status,
            createdAt = createdAt,
            items = items.map { (productId, quantity) ->
                OrderItem(orderId, productId, quantity, BigDecimal("10.00"))
            },
        )
    }

    @Test
    fun `create inserts the order and its items together`() {
        val fixtures = seedFixtures()
        val order = newOrder(
            fixtures.customerId,
            items = listOf(fixtures.productA to 2, fixtures.productB to 1),
        )

        val created = repository.create(order)

        assertEquals(0, created.version)
        val counts = transaction(DatabaseTest.database) {
            Orders.selectAll().count() to OrderItems.selectAll().count()
        }
        assertEquals(1L to 2L, counts)
    }

    @Test
    fun `findWithItems returns the order with items populated`() {
        val fixtures = seedFixtures()
        val stored = repository.create(
            newOrder(fixtures.customerId, items = listOf(fixtures.productA to 2, fixtures.productB to 1)),
        )

        val loaded = assertNotNull(repository.findWithItems(stored.id))

        assertEquals(stored.id, loaded.id)
        assertEquals(2, loaded.items.size)
        assertEquals(setOf(fixtures.productA, fixtures.productB), loaded.items.map { it.productId }.toSet())
        assertEquals(BigDecimal("30.00"), loaded.total)
        assertEquals(fixtures.customerId, loaded.customerId)
    }

    @Test
    fun `a failed insert rolls back the order and all of its items`() {
        val fixtures = seedFixtures()
        val unknownCustomer = UUID.randomUUID()

        assertFailsWith<ExposedSQLException> {
            repository.create(
                newOrder(unknownCustomer, items = listOf(fixtures.productA to 1, fixtures.productB to 1)),
            )
        }

        val counts = transaction(DatabaseTest.database) {
            Orders.selectAll().count() to OrderItems.selectAll().count()
        }
        assertEquals(0L to 0L, counts)
    }

    @Test
    fun `a stale aggregate cannot overwrite a newer version`() {
        val fixtures = seedFixtures()
        val stored = repository.create(newOrder(fixtures.customerId, items = listOf(fixtures.productA to 1)))

        // Two callers load the same version 0 snapshot.
        val first = assertNotNull(repository.findById(stored.id))
        val second = assertNotNull(repository.findById(stored.id))

        repository.save(first.copy(status = OrderStatus.CONFIRMED))

        assertFailsWith<OptimisticLockException> {
            repository.save(second.copy(status = OrderStatus.CANCELLED))
        }

        val current = assertNotNull(repository.findById(stored.id))
        assertEquals(OrderStatus.CONFIRMED, current.status)
        assertEquals(1, current.version)
    }

    @Test
    fun `updateStatus is atomic and bumps the version`() {
        val fixtures = seedFixtures()
        val stored = repository.create(newOrder(fixtures.customerId, items = listOf(fixtures.productA to 1)))

        assertTrue(repository.updateStatus(stored.id, OrderStatus.CONFIRMED))
        assertFalse(repository.updateStatus(UUID.randomUUID(), OrderStatus.CONFIRMED))

        val current = assertNotNull(repository.findById(stored.id))
        assertEquals(OrderStatus.CONFIRMED, current.status)
        assertEquals(1, current.version)
    }

    @Test
    fun `findPendingOlderThan only returns old PENDING orders`() {
        val fixtures = seedFixtures()
        val old = repository.create(
            newOrder(
                fixtures.customerId,
                createdAt = Instant.now().minus(10, ChronoUnit.DAYS),
                items = listOf(fixtures.productA to 1),
            ),
        )
        repository.create(
            newOrder(fixtures.customerId, items = listOf(fixtures.productA to 1)),
        )
        repository.create(
            newOrder(
                fixtures.customerId,
                status = OrderStatus.CONFIRMED,
                createdAt = Instant.now().minus(20, ChronoUnit.DAYS),
                items = listOf(fixtures.productA to 1),
            ),
        )

        val stale = repository.findPendingOlderThan(5)

        assertEquals(listOf(old.id), stale.map { it.id })
    }
}
