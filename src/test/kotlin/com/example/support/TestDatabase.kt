package com.example.support

import com.example.customers.infrastructure.Customers
import com.example.orders.infrastructure.Products
import com.example.shared.infrastructure.DatabaseFactory
import com.example.shared.infrastructure.DatabaseHandle
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import java.math.BigDecimal
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID

/** The rows every integration test starts from. */
data class Fixtures(
    val customerId: UUID,
    val productA: UUID,
    val productB: UUID,
)

/**
 * Lab 5's integration-test target: a separate database (`corporate_test` by
 * default), never `corporate_dev`.
 *
 * The schema is the canonical `lab3/schema.sql`, so the tests see the same
 * constraints and partial index as the application. The guard below refuses to
 * run against a database whose name does not end in `_test`, because the reset
 * drops tables.
 */
object TestDatabase {

    init {
        // HikariCP's housekeeper logs the pool stats line every 30 s by default.
        // Lab 5 wants that line inside a short test run, so shorten the period.
        // It is a JVM-wide HikariCP property, read when the first pool starts.
        System.setProperty("com.zaxxer.hikari.housekeeping.periodMs", "500")
    }

    private val url = System.getenv("TEST_DB_URL")
        ?: "jdbc:postgresql://localhost:5434/corporate_test"
    private val user = System.getenv("DB_USER") ?: "gigaide"
    private val password = System.getenv("DB_PASSWORD")
        ?: throw IllegalStateException(
            "DB_PASSWORD is not set; the integration tests connect to $url."
        )
    private val databaseName = url.substringAfterLast('/').substringBefore('?')

    val handle: DatabaseHandle by lazy {
        require(databaseName.endsWith("_test")) {
            "refusing to reset '$databaseName': TEST_DB_URL must point at a *_test database"
        }
        DatabaseFactory.open(url, user, password, poolName = "corporate-test-pool").also {
            resetSchema(it.database)
        }
    }

    val database: Database get() = handle.database

    /** Truncates all four tables and inserts one customer and two products. */
    fun truncateAndLoadFixtures(): Fixtures = transaction(database) {
        exec("TRUNCATE audit_log, order_items, orders, products, customers RESTART IDENTITY CASCADE")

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

    private fun resetSchema(database: Database) {
        val schema = Path.of("lab3", "schema.sql")
        require(Files.exists(schema)) {
            "cannot find ${schema.toAbsolutePath()}; run the tests from the project root"
        }
        val statements = Files.readString(schema)
            .lineSequence()
            .filterNot { it.trimStart().startsWith("--") }
            .joinToString("\n")
            .split(";")
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        transaction(database) {
            statements.forEach { exec(it) }
        }
    }
}
