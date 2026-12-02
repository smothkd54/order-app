package com.example.customers.infrastructure

import com.example.customers.application.CustomerRepository
import com.example.customers.domain.Customer
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import java.util.UUID

/**
 * Exposed implementation of the customers port.
 *
 * Each method owns its transaction, so the application layer never sees Exposed
 * and can be unit-tested against an in-memory fake.
 */
class ExposedCustomerRepository(private val database: Database) : CustomerRepository {

    override fun save(customer: Customer): Customer = transaction(database) {
        Customers.insert {
            it[id] = customer.id
            it[Customers.name] = customer.name
            it[Customers.email] = customer.email
        }
        customer
    }

    override fun findById(id: UUID): Customer? = transaction(database) {
        Customers.selectAll()
            .where { Customers.id eq id }
            .singleOrNull()
            ?.toCustomer()
    }

    override fun findByEmail(email: String): Customer? = transaction(database) {
        Customers.selectAll()
            .where { Customers.email eq email }
            .singleOrNull()
            ?.toCustomer()
    }

    private fun ResultRow.toCustomer() = Customer(
        id = this[Customers.id],
        name = this[Customers.name],
        email = this[Customers.email],
    )
}
