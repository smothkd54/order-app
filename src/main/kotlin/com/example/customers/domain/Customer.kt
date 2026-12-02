package com.example.customers.domain

import java.util.UUID

data class Customer(
    val id: UUID,
    val name: String,
    val email: String,
) {
    init {
        require(name.isNotBlank()) { "customer name must not be blank" }
        require(EMAIL.matches(email)) { "customer email is not valid: '$email'" }
    }

    companion object {
        private val EMAIL = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
    }
}
