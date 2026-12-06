package com.example.orders

import com.example.orders.application.CustomerLookup
import com.example.orders.application.OrderService
import com.example.orders.application.ProductPrices
import com.example.orders.domain.Order
import com.example.orders.domain.OrderItem
import com.example.orders.domain.OrderStatus
import com.example.orders.infrastructure.AuditLog
import com.example.orders.infrastructure.ExposedAuditTrail
import com.example.orders.infrastructure.ExposedOrderRepository
import com.example.shared.events.InProcessEventBus
import com.example.support.Fixtures
import com.example.support.TestDatabase
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/**
 * Lab 8 audit tests against corporate_test. The schema reset now includes the V9
 * audit_log table, and each test starts from the shared fixtures.
 */
class AuditTrailIntegrationTest {

    private val database = TestDatabase.database
    private val orders = ExposedOrderRepository(database)
    private val actor = UUID.fromString("a0000000-0000-4000-8000-000000000001")

    private fun service() = OrderService(
        orders = orders,
        customers = CustomerLookup { true },
        prices = ProductPrices { BigDecimal("10.00") },
        events = InProcessEventBus(),
        auditTrail = ExposedAuditTrail(database),
    )

    private fun pendingOrder(fixtures: Fixtures): Order {
        val orderId = UUID.randomUUID()
        return Order(
            id = orderId,
            customerId = fixtures.customerId,
            status = OrderStatus.PENDING,
            createdAt = Instant.now(),
            items = listOf(
                OrderItem(
                    orderId = orderId,
                    productId = fixtures.productA,
                    quantity = 1,
                    unitPrice = BigDecimal("10.00"),
                ),
            ),
        )
    }

    private fun auditRows(orderId: UUID) = transaction(database) {
        AuditLog.selectAll()
            .where { AuditLog.orderId eq orderId }
            .toList()
    }

    @Test
    fun `confirming an order writes one audit row for the acting user`() {
        val fixtures = TestDatabase.truncateAndLoadFixtures()
        val order = orders.create(pendingOrder(fixtures))

        service().confirmOrder(order.id, actor)

        val row = auditRows(order.id).single()
        assertEquals(actor, row[AuditLog.userId])
        assertEquals("ORDER_CONFIRMED", row[AuditLog.action])
        assertNotNull(row[AuditLog.occurredAt])
    }

    @Test
    fun `cancelling an order records the cancel action`() {
        val fixtures = TestDatabase.truncateAndLoadFixtures()
        val order = orders.create(pendingOrder(fixtures))

        service().cancelOrder(order.id, actor)

        val row = auditRows(order.id).single()
        assertEquals(actor, row[AuditLog.userId])
        assertEquals("ORDER_CANCELLED", row[AuditLog.action])
    }

    @Test
    fun `each status change appends a separate row`() {
        val fixtures = TestDatabase.truncateAndLoadFixtures()
        val order = orders.create(pendingOrder(fixtures))

        service().confirmOrder(order.id, actor)
        service().cancelOrder(order.id, actor)

        val actions = auditRows(order.id).map { it[AuditLog.action] }.toSet()
        assertEquals(setOf("ORDER_CONFIRMED", "ORDER_CANCELLED"), actions)
        assertEquals(2, auditRows(order.id).size)
    }
}
