package com.example.lab2

import com.example.shared.infrastructure.DatabaseFactory
import com.example.customers.infrastructure.CustomerEntity
import com.example.customers.domain.Customer
import com.example.orders.domain.OrderStatus
import com.example.orders.domain.Product
import com.example.lab2.dsl.Lab2CustomerDsl
import com.example.lab2.dsl.Lab2OrderItem
import com.example.lab2.dsl.Lab2OrderDsl
import com.example.lab2.dsl.Lab2ProductDsl
import com.example.customers.infrastructure.Customers
import com.example.orders.infrastructure.OrderItems
import com.example.orders.infrastructure.Orders
import com.example.orders.infrastructure.Products
import org.jetbrains.exposed.v1.exceptions.ExposedSQLException
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import java.math.BigDecimal
import java.util.UUID

private const val RULE = "------------------------------------------------------------"

fun main() {
    val database = DatabaseFactory.connect()
    println(RULE)
    println("LAB 2 - domain model, type-safe SQL (DSL) and DAO")
    println("Target: ${DatabaseFactory.targetDescription()}")
    println(RULE)

    transaction(database) {
        // CustomersDao is deliberately absent: Customers owns this table's DDL.
        SchemaUtils.create(Customers, Products, Orders, OrderItems)
    }
    println("[0/8] SCHEMA            customers, products, orders, order_items ready")

    // ---------------------------------------------------------------- [1/8]
    println()
    println("[1/8] DOMAIN VALIDATION")
    expectIllegal("blank customer name") {
        Customer(UUID.randomUUID(), "   ", "valid@example.com")
    }
    expectIllegal("malformed customer email") {
        Customer(UUID.randomUUID(), "Valid Name", "not-an-email")
    }
    expectIllegal("negative product price") {
        Product(UUID.randomUUID(), "Bad product", BigDecimal("-1.00"))
    }

    // Unique suffix so every run inserts new rows instead of colliding.
    val suffix = UUID.randomUUID().toString().take(8)

    // ---------------------------------------------------------------- [2/8]
    val customer = transaction(database) {
        Lab2CustomerDsl.create("Ada Lovelace $suffix", "lab2+$suffix@example.com")
    }
    println()
    println("[2/8] CREATE CUSTOMER")
    println("      id=${customer.id}  name=${customer.name}  email=${customer.email}")

    // ---------------------------------------------------------------- [3/8]
    val (keyboard, hub) = transaction(database) {
        val first = Lab2ProductDsl.create("Mechanical Keyboard $suffix", BigDecimal("129.00"))
        val second = Lab2ProductDsl.create("USB-C Hub $suffix", BigDecimal("59.90"))
        first to second
    }
    val order = transaction(database) {
        Lab2OrderDsl.placeOrder(
            customerId = customer.id,
            items = listOf(
                Lab2OrderItem(keyboard.id, quantity = 2, unitPrice = keyboard.price),
                Lab2OrderItem(hub.id, quantity = 1, unitPrice = hub.price),
                Lab2OrderItem(keyboard.id, quantity = 1, unitPrice = keyboard.price),
            ),
        )
    }
    println()
    println("[3/8] PLACE ORDER")
    println("      order=${order.id}  customer=${order.customerId}  status=${order.status}")
    println("      3 order_items -> 2 x ${keyboard.name}, 1 x ${hub.name}, 1 x ${keyboard.name}")

    // ---------------------------------------------------------------- [4/8]
    val details = transaction(database) { Lab2OrderDsl.details(order.id) }
        ?: error("order ${order.id} not found when reading it back")
    println()
    println("[4/8] RETRIEVE ORDER    (orders innerJoin customers, then items innerJoin products)")
    println("      customer=${details.customerName} <${details.customerEmail}>")
    details.lines.forEach { line ->
        println("      ${line.quantity} x ${line.productName} @ ${line.unitPrice} = ${line.lineTotal}")
    }
    println("      total=${details.total}")

    // ---------------------------------------------------------------- [5/8]
    val updatedRows = transaction(database) {
        Lab2OrderDsl.updateStatus(order.id, OrderStatus.CONFIRMED)
    }
    val reread = transaction(database) { Lab2OrderDsl.findById(order.id) }
    println()
    println("[5/8] UPDATE STATUS")
    println("      rows updated=$updatedRows  status now=${reread?.status}")
    check(reread?.status == OrderStatus.CONFIRMED) { "status update was not visible" }

    // ---------------------------------------------------------------- [6/8]
    val throwaway = transaction(database) {
        Lab2CustomerDsl.create("Throwaway $suffix", "throwaway+$suffix@example.com")
    }
    val deletedRows = transaction(database) { Lab2CustomerDsl.delete(throwaway.id) }
    val stillThere = transaction(database) { Lab2CustomerDsl.findById(throwaway.id) }
    println()
    println("[6/8] DELETE CUSTOMER")
    println("      deleted rows=$deletedRows  still present=${stillThere != null}")
    check(deletedRows == 1 && stillThere == null) { "delete did not remove the row" }

    // ---------------------------------------------------------------- [7/8]
    val daoEmail = "dao+$suffix@example.com"
    val daoId = transaction(database) {
        CustomerEntity.new {
            name = "Grace Hopper $suffix"
            email = daoEmail
        }.id.value
    }
    val daoLoaded = transaction(database) { CustomerEntity.findById(daoId) }
    val renamed = transaction(database) {
        val entity = CustomerEntity.findById(daoId) ?: error("DAO entity $daoId not found")
        entity.name = "Rear Admiral Grace Hopper $suffix"
        entity.flush()
        entity.name
    }
    transaction(database) {
        CustomerEntity.findById(daoId)?.delete() ?: error("DAO entity $daoId not found")
    }
    val daoGone = transaction(database) { CustomerEntity.findById(daoId) }
    println()
    println("[7/8] DAO               CustomerEntity.new / findById / rename / delete")
    println("      created id=$daoId  loaded=${daoLoaded?.name} <${daoLoaded?.email}>")
    println("      renamed to '$renamed'  still present=${daoGone != null}")
    check(daoGone == null) { "DAO delete did not remove the row" }

    // ---------------------------------------------------------------- [8/8]
    // Counts are read in their own transactions; the try/catch wraps the writing
    // transaction from the outside so the rollback has already happened here.
    val before = transaction(database) { Lab2CustomerDsl.count() }
    val freshEmail = "atomic+$suffix@example.com"
    try {
        // A duplicate-key failure is expected here, so set the per-transaction
        // retry budget to 1; otherwise Exposed repeats the failed block three times.
        transaction(database) {
            maxAttempts = 1
            Lab2CustomerDsl.create("Atomic first $suffix", freshEmail)
            // Same email as the customer from [2/8] -> UNIQUE violation.
            Lab2CustomerDsl.create("Atomic second $suffix", customer.email)
        }
        println()
        println("[8/8] ATOMICITY         FAILED: the duplicate email was accepted")
    } catch (e: ExposedSQLException) {
        println()
        println("[8/8] ATOMICITY")
        println("      expected failure: ${e.message?.lineSequence()?.firstOrNull()}")
    }
    val after = transaction(database) { Lab2CustomerDsl.count() }
    println("      customers before=$before  after=$after  (first insert rolled back too)")
    check(before == after) { "transaction was not rolled back: before=$before after=$after" }

    // ------------------------------------------------------------------ summary
    val counts = transaction(database) {
        linkedMapOf(
            "customers" to Customers.selectAll().count(),
            "products" to Products.selectAll().count(),
            "orders" to Orders.selectAll().count(),
            "order_items" to OrderItems.selectAll().count(),
        )
    }
    println()
    println(RULE)
    println("LAB 2 COMPLETE - row counts: " + counts.entries.joinToString(", ") { "${it.key}=${it.value}" })
    println(RULE)
}

private fun expectIllegal(label: String, block: () -> Any?) {
    try {
        block()
        println("      FAILED  $label was accepted")
    } catch (e: IllegalArgumentException) {
        println("      OK      $label -> IllegalArgumentException: ${e.message}")
    }
}
