package com.example.repository

import com.example.domain.Customer
import com.example.schema.Customers
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import java.util.UUID

/**
 * Customer CRUD with the Exposed DSL. Every function must run inside a
 * `transaction { }` block; the repository does not open transactions itself.
 */
object CustomerRepository {

    fun create(name: String, email: String): Customer {
        // Constructing the domain object runs the init validation before any SQL.
        val customer = Customer(UUID.randomUUID(), name, email)
        Customers.insert {
            it[id] = customer.id
            it[Customers.name] = customer.name
            it[Customers.email] = customer.email
        }
        return customer
    }

    fun findById(id: UUID): Customer? =
        Customers.selectAll()
            .where { Customers.id eq id }
            .singleOrNull()
            ?.toCustomer()

    fun count(): Long = Customers.selectAll().count()

    fun delete(id: UUID): Int =
        Customers.deleteWhere { Customers.id eq id }

    private fun ResultRow.toCustomer() = Customer(
        id = this[Customers.id],
        name = this[Customers.name],
        email = this[Customers.email],
    )
}
