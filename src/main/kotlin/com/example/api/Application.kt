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
import io.ktor.server.engine.EngineConnectorBuilder
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.micrometer.prometheusmetrics.PrometheusConfig
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.slf4j.LoggerFactory
import java.util.concurrent.CountDownLatch

/** Lab 10: time Ktor waits before refusing new work, and the hard drain deadline. */
private const val SHUTDOWN_GRACE_MILLIS = 2_000L
private const val SHUTDOWN_TIMEOUT_MILLIS = 20_000L

private val log = LoggerFactory.getLogger("com.example.api.Application")

/**
 * Composition root. The only place that knows both modules: it builds the
 * repositories, wires the CustomerLookup adapter, starts the event subscriber
 * before the HTTP server binds, and then serves the routes.
 *
 * Lab 10: binds 0.0.0.0 so the Docker port mapping reaches the server, exposes
 * /health and /metrics, and owns one coordinated shutdown hook: Ktor drains
 * in-flight requests first, then the HikariCP pool is closed.
 */
fun main() {
    // Disable Ktor's own shutdown hook; ours below controls the order so the
    // connection pool is not closed while a request is still being served.
    System.setProperty("io.ktor.server.engine.ShutdownHook", "false")

    val handle = DatabaseFactory.openFromEnvironment(registerShutdownHook = false)
    val database = handle.database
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

    // Lab 10: one registry per process; GET /metrics scrapes this instance.
    val prometheusRegistry = PrometheusMeterRegistry(PrometheusConfig.DEFAULT)

    // Lab 10: /health is a real database round-trip, not just "HTTP is up".
    val healthCheck = HealthCheck {
        transaction(database) { exec("SELECT 1") }
    }

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    // UNDISPATCHED runs collect() up to its first suspension before launch returns,
    // so the subscriber is attached before the server can accept a request.
    scope.launch(start = CoroutineStart.UNDISPATCHED) {
        CustomerSubscriber(events.events).run()
    }

    val server = embeddedServer(
        factory = Netty,
        configure = {
            connectors.add(EngineConnectorBuilder().apply {
                host = "0.0.0.0"
                port = 8080
            })
            shutdownGracePeriod = SHUTDOWN_GRACE_MILLIS
            shutdownTimeout = SHUTDOWN_TIMEOUT_MILLIS
        },
    ) {
        module(
            customerService = customerService,
            orderService = orderService,
            authService = authService,
            jwtService = jwtService,
            prometheusRegistry = prometheusRegistry,
            healthCheck = healthCheck,
        )
    }

    val shutdownComplete = CountDownLatch(1)
    Runtime.getRuntime().addShutdownHook(Thread({
        log.info(
            "Shutdown signal received; draining in-flight requests (grace={} ms, timeout={} ms)",
            SHUTDOWN_GRACE_MILLIS,
            SHUTDOWN_TIMEOUT_MILLIS,
        )
        try {
            server.stop(SHUTDOWN_GRACE_MILLIS, SHUTDOWN_TIMEOUT_MILLIS)
            handle.dataSource.close()
            log.info("Shutdown complete; HTTP server stopped and connection pool closed")
        } finally {
            shutdownComplete.countDown()
        }
    }, "order-app-shutdown"))

    server.start(wait = false)
    shutdownComplete.await()
}
