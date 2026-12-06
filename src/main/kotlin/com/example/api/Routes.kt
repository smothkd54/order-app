package com.example.api

import com.example.customers.application.CustomerService
import com.example.orders.application.NewOrderItem
import com.example.orders.application.OptimisticLockException
import com.example.orders.application.OrderNotFoundException
import com.example.orders.application.OrderService
import com.example.orders.domain.InvalidOrderStateException
import com.example.orders.domain.OrderStatus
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
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import kotlinx.serialization.json.Json
import java.util.UUID

/**
 * The order API. Lab 6 adds read and status endpoints; the two customer/order
 * routes from Lab 4 stay under the same /api/v1 prefix.
 *
 * The routes translate HTTP requests into use-case calls. They never touch the
 * repository or the Exposed tables directly, and they never write a status raw:
 * confirm/cancel go through the aggregate so the 409 transition rules hold.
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
        // OrderNotFound extends NoSuchElementException, so this specific handler
        // must exist and be resolved before the customer/product fallback.
        exception<OrderNotFoundException> { call, cause ->
            call.respond(HttpStatusCode.NotFound, ErrorResponse(cause.message ?: "order not found"))
        }
        exception<InvalidOrderStateException> { call, cause ->
            call.respond(HttpStatusCode.Conflict, ErrorResponse(cause.message ?: "invalid order state"))
        }
        exception<OptimisticLockException> { call, cause ->
            call.respond(
                HttpStatusCode.Conflict,
                ErrorResponse(cause.message ?: "order was modified concurrently"),
            )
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

            route("/orders") {
                post {
                    val body = call.receive<CreateOrderRequest>()
                    val errors = validateCreateOrder(body)
                    if (errors.isNotEmpty()) {
                        call.respond(
                            HttpStatusCode.BadRequest,
                            ErrorResponse("validation failed", errors),
                        )
                        return@post
                    }

                    val order = orderService.placeOrder(
                        customerId = requireNotNull(parseUuid(body.customerId)),
                        items = body.items.map { item ->
                            NewOrderItem(
                                productId = parseUuid(item.productId)
                                    ?: throw IllegalArgumentException("productId must be a valid UUID"),
                                quantity = item.quantity,
                            )
                        },
                    )
                    call.respond(HttpStatusCode.Created, order.toResponse())
                }

                get {
                    // null means "no filter"; an empty ?status= is a value and
                    // therefore a 400, not an alias for "all".
                    val rawStatus = call.request.queryParameters["status"]
                    var status: OrderStatus? = null
                    if (rawStatus != null) {
                        status = OrderStatus.entries.firstOrNull { it.name == rawStatus }
                        if (status == null) {
                            call.respond(
                                HttpStatusCode.BadRequest,
                                ErrorResponse("status must be one of ${OrderStatus.entries.joinToString()}"),
                            )
                            return@get
                        }
                    }
                    call.respond(orderService.listOrders(status).map { it.toResponse() })
                }

                get("/{id}") {
                    val id = parseUuid(call.parameters["id"] ?: "")
                    if (id == null) {
                        call.respond(HttpStatusCode.BadRequest, ErrorResponse("id must be a valid UUID"))
                        return@get
                    }
                    call.respond(orderService.getOrder(id).toResponse())
                }

                put("/{id}/status") {
                    val id = parseUuid(call.parameters["id"] ?: "")
                    if (id == null) {
                        call.respond(HttpStatusCode.BadRequest, ErrorResponse("id must be a valid UUID"))
                        return@put
                    }

                    val body = call.receive<UpdateOrderStatusRequest>()
                    val target = OrderStatus.entries.firstOrNull { it.name == body.status }
                    if (target == null) {
                        call.respond(
                            HttpStatusCode.BadRequest,
                            ErrorResponse("status must be one of ${OrderStatus.entries.joinToString()}"),
                        )
                        return@put
                    }

                    call.respond(orderService.changeStatus(id, target).toResponse())
                }
            }
        }
    }
}
