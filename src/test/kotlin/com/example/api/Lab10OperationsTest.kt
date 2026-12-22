package com.example.api

import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.AppenderBase
import com.example.customers.application.CustomerRepository
import com.example.customers.application.CustomerService
import com.example.customers.domain.Customer
import com.example.orders.application.CustomerLookup
import com.example.orders.application.OrderService
import com.example.orders.application.ProductPrices
import com.example.security.AuthService
import com.example.security.JwtService
import com.example.security.PasswordHasher
import com.example.security.Role
import com.example.security.User
import com.example.security.UserRepository
import com.example.shared.events.InProcessEventBus
import com.example.support.InMemoryOrderRepository
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import io.micrometer.prometheusmetrics.PrometheusConfig
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry
import org.slf4j.LoggerFactory
import java.math.BigDecimal
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Lab 10: operational endpoints and request correlation.
 *
 * These tests use `testApplication` like `OrderApiTest`; only persistence and
 * authentication inputs are faked. The Prometheus registry is the real one used
 * by production, and the log appender reads the SLF4J MDC while each event is
 * still being written.
 */
class Lab10OperationsTest {

    private val jwtService = JwtService("lab10-test-secret-at-least-32-bytes-long")
    private val admin = User(UUID.randomUUID(), "admin", "unused-hash", Role.ADMIN)
    private val orderService = OrderService(
        orders = InMemoryOrderRepository(),
        customers = CustomerLookup { true },
        prices = ProductPrices { BigDecimal("12.50") },
        events = InProcessEventBus(),
    )
    private val customerService = CustomerService(object : CustomerRepository {
        override fun save(customer: Customer): Customer = customer
        override fun findById(id: UUID): Customer? = null
        override fun findByEmail(email: String): Customer? = null
    })
    private val authService = AuthService(
        users = UserRepository { username -> if (username == admin.username) admin else null },
        passwords = object : PasswordHasher {
            override fun verify(password: String, hash: String): Boolean = true
            override fun hash(password: String): String = "unused"
        },
        tokens = jwtService,
    )

    private data class CapturedLog(
        val message: String,
        val mdc: Map<String, String>,
    )

    private class CapturingAppender : AppenderBase<ILoggingEvent>() {
        val events = CopyOnWriteArrayList<CapturedLog>()
        override fun append(event: ILoggingEvent) {
            events.add(CapturedLog(event.formattedMessage, event.mdcPropertyMap.toMap()))
        }
    }

    @Test
    fun `health returns 200 UP after running the database probe`() = testApplication {
        var probes = 0
        application {
            module(
                customerService = customerService,
                orderService = orderService,
                authService = authService,
                jwtService = jwtService,
                healthCheck = HealthCheck { probes++ },
            )
        }

        val response = client.get("/health")

        assertEquals(HttpStatusCode.OK, response.status)
        assertTrue(response.headers[HttpHeaders.ContentType]!!.startsWith("application/json"))
        assertEquals("""{"status":"UP"}""", response.bodyAsText())
        assertEquals(1, probes)
    }

    @Test
    fun `health returns 503 DOWN when the database probe fails`() = testApplication {
        application {
            module(
                customerService = customerService,
                orderService = orderService,
                authService = authService,
                jwtService = jwtService,
                healthCheck = HealthCheck { throw IllegalStateException("database unreachable") },
            )
        }

        val response = client.get("/health")

        assertEquals(HttpStatusCode.ServiceUnavailable, response.status)
        assertEquals("""{"status":"DOWN"}""", response.bodyAsText())
    }

    @Test
    fun `metrics expose http_server_requests_seconds_count with method route and status tags`() = testApplication {
        val registry = PrometheusMeterRegistry(PrometheusConfig.DEFAULT)
        application {
            module(
                customerService = customerService,
                orderService = orderService,
                authService = authService,
                jwtService = jwtService,
                prometheusRegistry = registry,
            )
        }

        assertEquals(HttpStatusCode.OK, client.get("/health").status)
        val response = client.get("/metrics")

        assertEquals(HttpStatusCode.OK, response.status)
        assertTrue(response.headers[HttpHeaders.ContentType]!!.startsWith("text/plain"))
        val metrics = response.bodyAsText()
        assertTrue(metrics.contains("http_server_requests_seconds_count"), metrics)
        assertTrue(metrics.contains("""method="GET""""), metrics)
        assertTrue(metrics.contains("""route="/health""""), metrics)
        assertTrue(metrics.contains("""status="200""""), metrics)
    }

    @Test
    fun `request logs carry requestId and the authenticated userId`() = testApplication {
        val logger = LoggerFactory.getLogger("com.example.api.RequestLog") as ch.qos.logback.classic.Logger
        val appender = CapturingAppender().apply { start() }
        logger.addAppender(appender)
        try {
            application {
                module(
                    customerService = customerService,
                    orderService = orderService,
                    authService = authService,
                    jwtService = jwtService,
                )
            }

            val anonymous = client.get("/health") {
                header("X-Request-ID", "lab10-health-1")
            }
            assertEquals("lab10-health-1", anonymous.headers["X-Request-ID"])

            val authenticated = client.get("/api/v1/orders") {
                header(HttpHeaders.Authorization, "Bearer ${jwtService.issue(admin)}")
                header("X-Request-ID", "lab10-orders-1")
            }
            assertEquals(HttpStatusCode.OK, authenticated.status)
            assertEquals("lab10-orders-1", authenticated.headers["X-Request-ID"])

            val healthLog = appender.events.single { it.message.startsWith("GET /health") }
            assertEquals("lab10-health-1", healthLog.mdc["requestId"])
            assertEquals("anonymous", healthLog.mdc["userId"])

            val ordersLog = appender.events.single { it.message.startsWith("GET /api/v1/orders") }
            assertEquals("lab10-orders-1", ordersLog.mdc["requestId"])
            assertEquals(admin.id.toString(), ordersLog.mdc["userId"])
        } finally {
            logger.detachAppender(appender)
            appender.stop()
        }
    }

    @Test
    fun `missing or invalid X-Request-ID is replaced with a generated id`() = testApplication {
        application {
            module(
                customerService = customerService,
                orderService = orderService,
                authService = authService,
                jwtService = jwtService,
            )
        }

        val uuid = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")

        val missing = client.get("/health")
        val generated = missing.headers["X-Request-ID"]
        assertTrue(generated != null && uuid.matches(generated), "expected generated UUID, got $generated")

        val invalid = client.get("/health") {
            header("X-Request-ID", "not a valid id!")
        }
        val replaced = invalid.headers["X-Request-ID"]
        assertTrue(replaced != null && uuid.matches(replaced), "expected replacement UUID, got $replaced")
        assertTrue(replaced != generated)
    }
}
