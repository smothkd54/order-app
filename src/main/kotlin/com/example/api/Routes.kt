package com.example.api

import com.example.customers.application.CustomerService
import com.example.orders.application.NewOrderItem
import com.example.orders.application.OrderService
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.application
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.application.log
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.ContentTransformationException
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import kotlinx.serialization.json.Json
import java.util.UUID

/**
 * The two endpoints Lab 4 asks for: customer registration and order placement.
 * GET /customers/{id} and the status transitions belong to later labs, so they
 * are not here yet.
 */
fun Application.module(customerService: CustomerService, orderService: OrderService) {
    install(ContentNegotiation) {
        json(Json { prettyPrint = true })
    }

    install(StatusPages) {
        exception<ContentTransformationException> { call, _ ->
            call.respond(HttpStatusCode.BadRequest, ErrorResponse("malformed request body"))
        }
        exception<BadRequestException> { call, cause ->
            call.respond(HttpStatusCode.BadRequest, ErrorResponse(cause.message ?: "invalid request"))
        }
        exception<IllegalArgumentException> { call, cause ->
            call.respond(HttpStatusCode.BadRequest, ErrorResponse(cause.message ?: "invalid request"))
        }
        exception<NoSuchElementException> { call, cause ->
            call.respond(HttpStatusCode.NotFound, ErrorResponse(cause.message ?: "not found"))
        }
        exception<Throwable> { call, cause ->
            call.application.log.error("unhandled request failure", cause)
            call.respond(HttpStatusCode.InternalServerError, ErrorResponse("internal error"))
        }
    }

    routing {
        route("/api/v1") {
            post("/customers") {
                val body = call.receive<RegisterCustomerRequest>()
                val customer = customerService.registerCustomer(body.name, body.email)
                call.respond(
                    HttpStatusCode.Created,
                    CustomerResponse(customer.id.toString(), customer.name, customer.email),
                )
            }

            post("/orders") {
                val body = call.receive<PlaceOrderRequest>()
                val order = orderService.placeOrder(
                    customerId = UUID.fromString(body.customerId),
                    items = body.items.map { NewOrderItem(UUID.fromString(it.productId), it.quantity) },
                )
                call.respond(HttpStatusCode.Created, order.toResponse())
            }
        }
    }
}
