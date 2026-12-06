package com.example.api

import com.example.customers.application.CustomerService
import com.example.customers.infrastructure.CustomerSubscriber
import com.example.customers.infrastructure.ExposedCustomerRepository
import com.example.orders.application.OrderService
import com.example.orders.infrastructure.ExposedAuditTrail
import com.example.orders.infrastructure.ExposedOrderRepository
import com.example.orders.infrastructure.ExposedProductPrices
import com.example.security.AuthService
import com.example.security.BcryptPasswordHasher
import com.example.security.ExposedUserRepository
import com.example.security.JwtService
import com.example.shared.events.InProcessEventBus
import com.example.shared.infrastructure.DatabaseFactory
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Composition root. The only place that knows both modules: it builds the
 * repositories, wires the CustomerLookup adapter, starts the event subscriber
 * before the HTTP server binds, and then serves the two routes.
 *
 * Start it from the IDE, or with the installDist script under build/install.
 */
fun main() {
    val database = DatabaseFactory.connect()
    val events = InProcessEventBus()

    val customerService = CustomerService(ExposedCustomerRepository(database))
    val orderService = OrderService(
        orders = ExposedOrderRepository(database),
        customers = CustomerLookupAdapter(customerService),
        prices = ExposedProductPrices(database),
        events = events,
        auditTrail = ExposedAuditTrail(database),
    )

    // Lab 8: the HMAC secret is deployment configuration. The fallback exists
    // only so the lab runs locally; production must set JWT_SECRET.
    val jwtService = JwtService(
        secret = System.getenv("JWT_SECRET") ?: "lab8-dev-secret-change-me-32-bytes-min",
        issuer = System.getenv("JWT_ISSUER") ?: "corporate-api",
        audience = System.getenv("JWT_AUDIENCE") ?: "corporate-clients",
    )
    val authService = AuthService(
        users = ExposedUserRepository(database),
        passwords = BcryptPasswordHasher(),
        tokens = jwtService,
    )

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    // UNDISPATCHED runs collect() up to its first suspension before launch returns,
    // so the subscriber is attached before the server can accept a request.
    scope.launch(start = CoroutineStart.UNDISPATCHED) {
        CustomerSubscriber(events.events).run()
    }

    println("Listening on http://localhost:8080")
    embeddedServer(Netty, port = 8080) {
        module(customerService, orderService, authService, jwtService)
    }.start(wait = true)
}
