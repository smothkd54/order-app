package com.example.customers.application

import com.example.customers.domain.Customer
import java.util.UUID

/**
 * Port for customer persistence. The application layer depends on this
 * interface; `ExposedCustomerRepository` is the only implementation and lives
 * in customers.infrastructure.
 */
interface CustomerRepository {
    fun save(customer: Customer): Customer
    fun findById(id: UUID): Customer?
    fun findByEmail(email: String): Customer?
}
