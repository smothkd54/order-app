package com.example.security

import com.auth0.jwt.JWT
import com.auth0.jwt.JWTVerifier
import com.auth0.jwt.algorithms.Algorithm
import com.auth0.jwt.interfaces.Payload
import java.time.Duration
import java.time.Instant
import java.util.Date
import java.util.UUID

/** The authenticated caller, built from verified JWT claims. */
data class UserPrincipal(
    val userId: UUID,
    val username: String,
    val role: Role,
)

/**
 * Issues and verifies the Lab 8 tokens.
 *
 * A token carries `userId`, `username` and `role` plus issuer, audience and a
 * one-hour expiry. Verification checks the HMAC signature, issuer, audience and
 * `exp`, so a tampered or expired token never reaches a route.
 *
 * The secret comes from `JWT_SECRET`; the fallback is for this local lab only.
 */
class JwtService(
    secret: String,
    private val issuer: String = "corporate-api",
    private val audience: String = "corporate-clients",
) {
    private val algorithm = Algorithm.HMAC256(secret)

    val verifier: JWTVerifier = JWT.require(algorithm)
        .withIssuer(issuer)
        .withAudience(audience)
        .build()

    fun issue(user: User, ttl: Duration = Duration.ofHours(1)): String {
        val now = Instant.now()
        return JWT.create()
            .withIssuer(issuer)
            .withAudience(audience)
            .withIssuedAt(Date.from(now))
            .withExpiresAt(Date.from(now.plus(ttl)))
            .withClaim(CLAIM_USER_ID, user.id.toString())
            .withClaim(CLAIM_USERNAME, user.username)
            .withClaim(CLAIM_ROLE, user.role.name)
            .sign(algorithm)
    }

    /**
     * Converts verified claims to a principal. Returns null when a claim is
     * missing or malformed, which the authentication plugin treats as a 401.
     */
    fun toPrincipal(payload: Payload): UserPrincipal? {
        val userId = payload.getClaim(CLAIM_USER_ID).asString()
            ?.let { runCatching { UUID.fromString(it) }.getOrNull() }
            ?: return null
        val username = payload.getClaim(CLAIM_USERNAME).asString() ?: return null
        val role = payload.getClaim(CLAIM_ROLE).asString()
            ?.let { name -> Role.entries.firstOrNull { it.name == name } }
            ?: return null
        return UserPrincipal(userId, username, role)
    }

    private companion object {
        const val CLAIM_USER_ID = "userId"
        const val CLAIM_USERNAME = "username"
        const val CLAIM_ROLE = "role"
    }
}
