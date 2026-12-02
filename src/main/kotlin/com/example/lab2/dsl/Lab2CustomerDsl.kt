package com.example.lab2.dsl

import com.example.customers.domain.Customer
import com.example.customers.infrastructure.Customers
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import java.util.UUID

/**
 * Customer CRUD with the Exposed DSL, used only by the Laboratory 2 script.
 * Every function must run inside a `transaction { }` block; it does not open
 * transactions itself.
 *
 * Lab 4's CustomerRepository (an interface in customers.application) is the
 * production path; this object stays because Lab 2's checkpoints exercise the
 * raw DSL directly.
 */
object Lab2CustomerDsl {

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
