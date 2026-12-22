package com.example.api

import com.example.security.UserPrincipal
import io.ktor.server.application.createApplicationPlugin
import io.ktor.server.auth.principal
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path
import io.ktor.util.AttributeKey
import org.slf4j.LoggerFactory
import org.slf4j.MDC
import java.util.UUID

/** A health probe that throws when the dependency it checks is unavailable. */
fun interface HealthCheck {
    fun check()
}

/**
 * Lab 10: one access-log line per request, carrying the two correlation fields
 * the structured logs require.
 *
 * `requestId` is taken from a sane `X-Request-ID` request header or generated,
 * echoed back in the response, and `userId` comes from the verified JWT
 * principal (`anonymous` for the public login/customer/health/metrics routes).
 * Both are put into SLF4J's MDC only around the log statement, so the Logback
 * JSON encoder emits them as top-level fields on this event and no stray
 * thread-local state leaks across pooled threads.
 */
val RequestLogging = createApplicationPlugin("RequestLogging") {

    val log = LoggerFactory.getLogger("com.example.api.RequestLog")
    val requestIdKey = AttributeKey<String>("lab10.requestId")
    val startedAtKey = AttributeKey<Long>("lab10.startedAt")
    val requestIdPattern = Regex("^[A-Za-z0-9._-]{1,64}$")

    onCall { call ->
        val incoming = call.request.headers["X-Request-ID"]
        val requestId = incoming?.takeIf { requestIdPattern.matches(it) }
            ?: UUID.randomUUID().toString()
        call.attributes.put(requestIdKey, requestId)
        call.attributes.put(startedAtKey, System.nanoTime())
        call.response.headers.append("X-Request-ID", requestId)
    }

    onCallRespond { call ->
        val requestId = call.attributes.getOrNull(requestIdKey) ?: "-"
        val userId = call.principal<UserPrincipal>()?.userId?.toString() ?: "anonymous"
        val startedAt = call.attributes.getOrNull(startedAtKey) ?: System.nanoTime()
        val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000
        val status = call.response.status()?.value ?: 200

        MDC.put("requestId", requestId)
        MDC.put("userId", userId)
        try {
            log.info(
                "{} {} -> {} in {} ms",
                call.request.httpMethod.value,
                call.request.path(),
                status,
                elapsedMs,
            )
        } finally {
            MDC.remove("requestId")
            MDC.remove("userId")
        }
    }
}
