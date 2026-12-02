package com.example.customers.application

import com.example.customers.domain.Customer
import java.util.UUID

/** Thrown when registration would violate the UNIQUE constraint on email. */
class DuplicateEmailException(val email: String) :
    IllegalArgumentException("a customer with email '$email' already exists")

/**
 * Use cases for the customers module. It knows nothing about orders, Exposed or
 * HTTP: the repository is a port and the implementation is injected.
 */
class CustomerService(private val repository: CustomerRepository) {

    fun registerCustomer(name: String, email: String): Customer {
        repository.findByEmail(email)?.let { throw DuplicateEmailException(email) }
        return repository.save(Customer(UUID.randomUUID(), name, email))
    }

    fun findCustomer(id: UUID): Customer? = repository.findById(id)
}
