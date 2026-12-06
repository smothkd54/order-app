package com.example.api

import java.util.UUID

/**
 * UUID.fromString accepts malformed forms such as "1-1-1-1-1", so the API checks
 * the canonical 8-4-4-4-12 hex shape first. The same helper parses path and body
 * ids, which keeps every 400 path consistent.
 */
private val uuidPattern = Regex(
    "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$"
)

fun parseUuid(raw: String): UUID? =
    if (uuidPattern.matches(raw)) runCatching { UUID.fromString(raw) }.getOrNull() else null

/**
 * Pure validation for POST /api/v1/orders: no server, no database, no Ktor.
 * Returns every problem at once so the 400 body can list them.
 */
fun validateCreateOrder(request: CreateOrderRequest): List<String> {
    val errors = mutableListOf<String>()

    if (parseUuid(request.customerId) == null) {
        errors += "customerId must be a valid UUID"
    }
    if (request.items.isEmpty()) {
        errors += "items must not be empty"
    }
    request.items.forEachIndexed { index, item ->
        if (item.quantity <= 0) {
            errors += "items[$index].quantity must be greater than 0"
        }
    }

    return errors
}
