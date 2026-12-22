package com.example.api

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
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.math.BigDecimal
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Lab 9: HTTP-level tests with Ktor's `testApplication`. The server runs the real
 * routes, authentication and serialization in-process; only the persistence is a
 * fake, so no database or network port is needed.
 */
class OrderApiTest {

    private val jwtService = JwtService("lab9-test-secret-at-least-32-bytes-long")
    private val admin = User(UUID.randomUUID(), "admin", "unused-hash", Role.ADMIN)
    private val orders = InMemoryOrderRepository()

    private val orderService = OrderService(
        orders = orders,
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

    private val customerId = "11111111-1111-4111-8111-111111111111"
    private val productId = "22222222-2222-4222-8222-222222222201"

    @Test
    fun `POST orders with a valid JWT returns 201 and the created order`() = testApplication {
        application { module(customerService, orderService, authService, jwtService) }

        val response = client.post("/api/v1/orders") {
            header(HttpHeaders.Authorization, "Bearer ${jwtService.issue(admin)}")
            contentType(ContentType.Application.Json)
            setBody("""{"customerId":"$customerId","items":[{"productId":"$productId","quantity":2}]}""")
        }

        assertEquals(HttpStatusCode.Created, response.status)
        val body = Json.parseToJsonElement(response.bodyAsText()).jsonObject
        assertEquals("PENDING", body.getValue("status").jsonPrimitive.content)
        assertEquals(customerId, body.getValue("customerId").jsonPrimitive.content)
        // 2 x 12.50, serialized as a JSON string so the scale survives.
        assertEquals("25.00", body.getValue("total").jsonPrimitive.content)
        assertEquals(1, body.getValue("items").jsonArray.size)
    }

    @Test
    fun `POST orders with an empty item list returns 400`() = testApplication {
        application { module(customerService, orderService, authService, jwtService) }

        val response = client.post("/api/v1/orders") {
            header(HttpHeaders.Authorization, "Bearer ${jwtService.issue(admin)}")
            contentType(ContentType.Application.Json)
            setBody("""{"customerId":"$customerId","items":[]}""")
        }

        assertEquals(HttpStatusCode.BadRequest, response.status)
        val body = Json.parseToJsonElement(response.bodyAsText()).jsonObject
        assertEquals("validation failed", body.getValue("error").jsonPrimitive.content)
        assertTrue(
            body.getValue("details").jsonArray.any {
                it.jsonPrimitive.content == "items must not be empty"
            },
        )
    }

    @Test
    fun `POST orders without a token returns 401`() = testApplication {
        application { module(customerService, orderService, authService, jwtService) }

        val response = client.post("/api/v1/orders") {
            contentType(ContentType.Application.Json)
            setBody("""{"customerId":"$customerId","items":[]}""")
        }

        assertEquals(HttpStatusCode.Unauthorized, response.status)
    }
}
