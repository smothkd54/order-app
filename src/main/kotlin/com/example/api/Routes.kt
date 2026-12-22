package com.example.api

import com.example.customers.application.CustomerService
import com.example.orders.application.NewOrderItem
import com.example.orders.application.OptimisticLockException
import com.example.orders.application.OrderNotFoundException
import com.example.orders.application.OrderService
import com.example.orders.domain.InvalidOrderStateException
import com.example.orders.domain.OrderStatus
import com.example.security.AuthService
import com.example.security.JwtService
import com.example.security.UserPrincipal
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.application
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.application.log
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.jwt
import io.ktor.server.auth.principal
import io.ktor.server.metrics.micrometer.MicrometerMetrics
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.ContentTransformationException
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.micrometer.prometheusmetrics.PrometheusConfig
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry
import kotlinx.serialization.json.Json
import java.util.UUID

private const val AUTH_SCHEME = "auth-jwt"

/**
 * The order API. Lab 6 adds read and status endpoints; Lab 8 puts the order
 * routes behind a JWT and adds the login endpoint.
 *
 * The routes translate HTTP requests into use-case calls. They never touch the
 * repository or the Exposed tables directly, and they never write a status raw:
 * confirm/cancel go through the aggregate so the 409 transition rules hold.
 */
fun Application.module(
    customerService: CustomerService,
    orderService: OrderService,
    authService: AuthService,
    jwtService: JwtService,
    prometheusRegistry: PrometheusMeterRegistry = PrometheusMeterRegistry(PrometheusConfig.DEFAULT),
    healthCheck: HealthCheck = HealthCheck { },
) {
    install(ContentNegotiation) {
        json(Json { prettyPrint = true })
    }

    // Lab 10: one JSON log line per request, with requestId and userId in the MDC.
    install(RequestLogging)

    // Lab 10: Ktor records http.server.requests; Prometheus exposes it as
    // http_server_requests_seconds_count on GET /metrics.
    install(MicrometerMetrics) {
        registry = prometheusRegistry
        // Prometheus renders this timer as http_server_requests_seconds_count.
        metricName = "http.server.requests"
    }

    // Lab 8: bearer-token authentication. The verifier checks signature,
    // issuer, audience and expiry; validate turns the claims into a principal.
    install(Authentication) {
        jwt(AUTH_SCHEME) {
            realm = "corporate-api"
            verifier(jwtService.verifier)
            validate { credential -> jwtService.toPrincipal(credential.payload) }
            challenge { _, _ ->
                call.respond(
                    HttpStatusCode.Unauthorized,
                    ErrorResponse("missing or invalid token"),
                )
            }
        }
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
        // Lab 10 operational endpoints: public, no JWT, used by Docker and Prometheus.
        get("/health") {
            try {
                healthCheck.check()
                call.respondText("""{"status":"UP"}""", ContentType.Application.Json)
            } catch (cause: Exception) {
                call.application.log.warn("health check failed: {}", cause.message)
                call.respondText(
                    """{"status":"DOWN"}""",
                    ContentType.Application.Json,
                    HttpStatusCode.ServiceUnavailable,
                )
            }
        }

        get("/metrics") {
            call.respondText(
                text = prometheusRegistry.scrape(),
                contentType = ContentType.parse("text/plain; version=0.0.4; charset=utf-8"),
            )
        }

        route("/api/v1") {
            // The only public endpoint. Everything below authenticate() needs a token.
            post("/auth/login") {
                val body = call.receive<LoginRequest>()
                val token = authService.login(body.username, body.password)
                if (token == null) {
                    call.respond(
                        HttpStatusCode.Unauthorized,
                        ErrorResponse("invalid username or password"),
                    )
                } else {
                    call.respond(LoginResponse(token))
                }
            }

            post("/customers") {
                val body = call.receive<RegisterCustomerRequest>()
                val customer = customerService.registerCustomer(body.name, body.email)
                call.respond(
                    HttpStatusCode.Created,
                    CustomerResponse(customer.id.toString(), customer.name, customer.email),
                )
            }

            authenticate(AUTH_SCHEME) {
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
                        val principal = call.principal<UserPrincipal>()
                        if (principal == null) {
                            call.respond(HttpStatusCode.Unauthorized, ErrorResponse("authentication required"))
                            return@put
                        }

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

                        // Lab 8 RBAC: CLERK can confirm but cannot cancel. There
                        // is no DELETE route, so CANCELLED is the destructive
                        // operation this lab guards.
                        if (target == OrderStatus.CANCELLED && !principal.role.canCancelOrders) {
                            call.respond(
                                HttpStatusCode.Forbidden,
                                ErrorResponse("role ${principal.role} cannot cancel orders"),
                            )
                            return@put
                        }

                        call.respond(
                            orderService.changeStatus(id, target, principal.userId).toResponse(),
                        )
                    }
                }
            }
        }
    }
}
