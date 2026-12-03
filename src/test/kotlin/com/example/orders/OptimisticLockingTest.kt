package com.example.orders

import com.example.orders.application.OptimisticLockException
import com.example.orders.domain.Order
import com.example.orders.domain.OrderItem
import com.example.orders.domain.OrderStatus
import com.example.orders.infrastructure.ExposedOrderRepository
import com.example.support.Fixtures
import com.example.support.TestDatabase
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Lab 5 optimistic locking: an update carries the version it read, so the second
 * writer of the same row is rejected instead of silently overwriting the first.
 */
class OptimisticLockingTest {

    private val repository = ExposedOrderRepository(TestDatabase.database)
    private lateinit var fixtures: Fixtures

    @BeforeTest
    fun setUp() {
        fixtures = TestDatabase.truncateAndLoadFixtures()
    }

    @Test
    fun `a stale snapshot is rejected and the first write survives`() {
        val created = repository.create(newOrder())
        val firstSnapshot = repository.findWithItems(created.id)
        val staleSnapshot = repository.findWithItems(created.id)
        assertNotNull(firstSnapshot)
        assertNotNull(staleSnapshot)

        val saved = repository.save(firstSnapshot.copy(status = OrderStatus.CONFIRMED))
        assertEquals(1, saved.version)

        val failure = assertFailsWith<OptimisticLockException> {
            repository.save(staleSnapshot.copy(status = OrderStatus.CANCELLED))
        }
        assertEquals(created.id, failure.orderId)
        assertEquals(0, failure.expectedVersion)

        val current = repository.findWithItems(created.id)
        assertNotNull(current)
        assertEquals(OrderStatus.CONFIRMED, current.status)
        assertEquals(1, current.version)
    }

    @Test
    fun `save rejects a snapshot made stale by updateStatus`() {
        val created = repository.create(newOrder())
        val stale = repository.findWithItems(created.id)
        assertNotNull(stale)

        assertTrue(repository.updateStatus(created.id, OrderStatus.CONFIRMED))

        val failure = assertFailsWith<OptimisticLockException> {
            repository.save(stale.copy(status = OrderStatus.CANCELLED))
        }
        assertEquals(created.id, failure.orderId)
        assertEquals(0, failure.expectedVersion)

        val current = repository.findWithItems(created.id)
        assertNotNull(current)
        assertEquals(OrderStatus.CONFIRMED, current.status)
        assertEquals(1, current.version)
    }

    @Test
    fun `two concurrent writers - exactly one wins`() {
        val created = repository.create(newOrder())
        val barrier = CyclicBarrier(2)
        val executor = Executors.newFixedThreadPool(2)

        val tasks = (1..2).map { writer ->
            executor.submit<Result<Order>> {
                // Both writers read version 0, then release together.
                val snapshot = repository.findWithItems(created.id)
                assertNotNull(snapshot)
                barrier.await(5, TimeUnit.SECONDS)
                val status = if (writer == 1) OrderStatus.CONFIRMED else OrderStatus.CANCELLED
                runCatching { repository.save(snapshot.copy(status = status)) }
            }
        }
        val outcomes = tasks.map { it.get(10, TimeUnit.SECONDS) }
        executor.shutdown()

        assertEquals(1, outcomes.count { it.isSuccess })
        assertEquals(1, outcomes.count { it.isFailure })
        val failure = outcomes.single { it.isFailure }.exceptionOrNull()
        assertTrue(
            failure is OptimisticLockException,
            "expected OptimisticLockException, got $failure",
        )

        val current = repository.findWithItems(created.id)
        assertNotNull(current)
        assertEquals(1, current.version)
        assertEquals(outcomes.single { it.isSuccess }.getOrThrow().status, current.status)
    }

    private fun newOrder(): Order {
        val id = UUID.randomUUID()
        return Order(
            id = id,
            customerId = fixtures.customerId,
            status = OrderStatus.PENDING,
            createdAt = Instant.now(),
            items = listOf(
                OrderItem(
                    orderId = id,
                    productId = fixtures.productA,
                    quantity = 1,
                    unitPrice = BigDecimal("10.00"),
                )
            ),
        )
    }
}
