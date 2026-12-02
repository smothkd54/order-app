package com.example.orders.application

import java.math.BigDecimal
import java.util.UUID

/**
 * Port that answers "does this customer exist?" without importing anything from
 * the customers module. The adapter is wired in the composition root (api) and
 * delegates to CustomerService.
 */
fun interface CustomerLookup {
    fun exists(customerId: UUID): Boolean
}

/**
 * Port for reading the current unit price of a product. Implemented by
 * ExposedProductPrices in orders.infrastructure.
 */
fun interface ProductPrices {
    fun priceOf(productId: UUID): BigDecimal
}
