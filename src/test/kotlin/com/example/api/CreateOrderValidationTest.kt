package com.example.api

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Pure validator tests: no server, no database, no Ktor. One test per rule.
 */
class CreateOrderValidationTest {

    private fun request(
        customerId: String = "11111111-1111-4111-8111-111111111111",
        items: List<OrderItemRequest> = listOf(
            OrderItemRequest("22222222-2222-4222-8222-222222222201", 1),
        ),
    ) = CreateOrderRequest(customerId, items)

    @Test
    fun `customer id must be a strict uuid`() {
        // UUID.fromString accepts both of these, so the regex is what rejects them.
        for (bad in listOf("not-a-uuid", "1-1-1-1-1")) {
            val errors = validateCreateOrder(request(customerId = bad))
            assertTrue(
                errors.any { it.contains("customerId") },
                "expected a customerId error for '$bad', got $errors",
            )
        }

        assertTrue(validateCreateOrder(request()).isEmpty())
    }

    @Test
    fun `items must not be empty`() {
        val errors = validateCreateOrder(request(items = emptyList()))

        assertEquals(listOf("items must not be empty"), errors)
    }

    @Test
    fun `quantity must be positive`() {
        val errors = validateCreateOrder(
            request(
                items = listOf(
                    OrderItemRequest("22222222-2222-4222-8222-222222222201", 0),
                ),
            ),
        )

        assertTrue(
            errors.any { it.contains("quantity") },
            "expected a quantity error, got $errors",
        )
    }
}
