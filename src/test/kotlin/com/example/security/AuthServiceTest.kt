package com.example.security

import com.auth0.jwt.exceptions.JWTVerificationException
import com.auth0.jwt.exceptions.TokenExpiredException
import java.time.Duration
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Lab 8 authentication tests. They use the same BCrypt hashes that V8 seeds, so
 * a mismatch between the migration and the verifier shows up here.
 */
class AuthServiceTest {

    private val admin = User(
        id = UUID.fromString("a0000000-0000-4000-8000-000000000001"),
        username = "admin",
        // BCrypt hash of "admin123" copied from V8.
        passwordHash = "\$2a\$10\$CAvr.QYgkA11Cg59KaQVf.gnxaeANcX5yfgwJDp6YSpzYShmB8LPa",
        role = Role.ADMIN,
    )
    private val clerk = User(
        id = UUID.fromString("a0000000-0000-4000-8000-000000000002"),
        username = "clerk",
        passwordHash = "\$2a\$10\$sFeOLG49SXF7E8dt4ZuPq.kDbKBzEjhsnT5dnXNG4orwtq23.dOBi",
        role = Role.CLERK,
    )
    private val accounts = listOf(admin, clerk)
    private val jwt = JwtService("unit-test-secret-at-least-32-bytes-long")
    private val auth = AuthService(
        users = UserRepository { name -> accounts.firstOrNull { it.username == name } },
        passwords = BcryptPasswordHasher(),
        tokens = jwt,
    )

    @Test
    fun `admin logs in with the seeded hash and receives admin claims`() {
        val token = assertNotNull(auth.login("admin", "admin123"))
        val principal = assertNotNull(jwt.toPrincipal(jwt.verifier.verify(token)))

        assertEquals(admin.id, principal.userId)
        assertEquals("admin", principal.username)
        assertEquals(Role.ADMIN, principal.role)
    }

    @Test
    fun `clerk logs in with the seeded hash and receives clerk claims`() {
        val token = assertNotNull(auth.login("clerk", "clerk123"))
        val principal = assertNotNull(jwt.toPrincipal(jwt.verifier.verify(token)))

        assertEquals(clerk.id, principal.userId)
        assertEquals(Role.CLERK, principal.role)
    }

    @Test
    fun `a wrong password and an unknown user both fail the same way`() {
        assertNull(auth.login("admin", "not-the-password"))
        assertNull(auth.login("nobody", "admin123"))
    }

    @Test
    fun `tokens expire after one hour`() {
        val token = auth.login("admin", "admin123")!!
        val decoded = jwt.verifier.verify(token)

        val lifetime = decoded.expiresAt.time - decoded.issuedAt.time
        assertEquals(Duration.ofHours(1).toMillis(), lifetime)
    }

    @Test
    fun `an expired token is rejected by the verifier`() {
        val expired = jwt.issue(admin, Duration.ofMinutes(-1))

        assertFailsWith<TokenExpiredException> { jwt.verifier.verify(expired) }
    }

    @Test
    fun `a tampered token is rejected by the verifier`() {
        val token = auth.login("admin", "admin123")!!

        assertFailsWith<JWTVerificationException> { jwt.verifier.verify("${token}x") }
    }

    @Test
    fun `only admins may cancel orders`() {
        assertTrue(Role.ADMIN.canCancelOrders)
        assertFalse(Role.CLERK.canCancelOrders)
    }
}
