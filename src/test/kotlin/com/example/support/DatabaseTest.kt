package com.example.support

import com.example.customers.infrastructure.Customers
import com.example.orders.infrastructure.Products
import com.example.shared.infrastructure.DatabaseFactory
import com.example.shared.infrastructure.DatabaseHandle
import org.flywaydb.core.Flyway
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.testcontainers.containers.PostgreSQLContainer
import java.math.BigDecimal
import java.util.UUID

/**
 * Lab 9: a disposable PostgreSQL started by Testcontainers.
 *
 * The container runs `postgres:14.8`, applies the same `db/migration` files as
 * the real application, and is thrown away when the JVM exits. Nothing here
 * touches the native `corporate_test` database used by the older tests.
 *
 * `flyway.postgresql.transactional.lock=false` is required for V5's
 * `CREATE INDEX CONCURRENTLY`, exactly as it is for the Gradle plugin.
 */
abstract class DatabaseTest {

    companion object {
        // SELF is Nothing, so the fluent `with…` calls return Nothing; `apply`
        // keeps the container itself while the builders are used for side effects.
        private val postgres = PostgreSQLContainer<Nothing>("postgres:14.8").apply {
            withDatabaseName("corporate_test")
            withUsername("test")
            withPassword("test")
        }

        private val handle: DatabaseHandle by lazy {
            DatabaseFactory.open(
                url = postgres.jdbcUrl,
                user = postgres.username,
                password = postgres.password,
                poolName = "lab9-container-pool",
            )
        }

        val database: Database get() = handle.database

        @BeforeAll
        @JvmStatic
        fun startContainerAndMigrate() {
            postgres.start()
            Flyway.configure()
                .dataSource(postgres.jdbcUrl, postgres.username, postgres.password)
                .locations("filesystem:db/migration")
                .configuration(mapOf("flyway.postgresql.transactional.lock" to "false"))
                .load()
                .migrate()
        }
    }

    @BeforeEach
    fun truncateTables() {
        transaction(database) {
            exec("TRUNCATE audit_log, order_items, orders, products, customers RESTART IDENTITY CASCADE")
        }
    }

    /** One customer and two products, the same shape as the native test fixtures. */
    protected fun seedFixtures(): Fixtures = transaction(database) {
        val customerId = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa")
        val productA = UUID.fromString("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbb1")
        val productB = UUID.fromString("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbb2")

        Customers.insert {
            it[id] = customerId
            it[name] = "Test Customer"
            it[email] = "test.customer@example.com"
        }
        Products.insert {
            it[id] = productA
            it[name] = "Test Widget"
            it[price] = BigDecimal("10.00")
        }
        Products.insert {
            it[id] = productB
            it[name] = "Test Gadget"
            it[price] = BigDecimal("25.50")
        }

        Fixtures(customerId, productA, productB)
    }
}
