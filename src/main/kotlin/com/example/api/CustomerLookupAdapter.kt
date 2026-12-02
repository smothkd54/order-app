package com.example.api

import com.example.customers.application.CustomerService
import com.example.orders.application.CustomerLookup
import java.util.UUID

/**
 * Adapter that satisfies the orders module's CustomerLookup port by delegating
 * to the customers module's service. It lives in api, the composition root,
 * which is the only place allowed to know both modules.
 */
class CustomerLookupAdapter(private val customers: CustomerService) : CustomerLookup {
    override fun exists(customerId: UUID): Boolean = customers.findCustomer(customerId) != null
}
