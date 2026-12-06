package com.example.security

/**
 * Login use case. Returns a signed token on success and null for both an unknown
 * username and a wrong password, so the caller cannot tell the two apart.
 */
class AuthService(
    private val users: UserRepository,
    private val passwords: PasswordHasher,
    private val tokens: JwtService,
) {
    fun login(username: String, password: String): String? {
        val user = users.findByUsername(username) ?: return null
        if (!passwords.verify(password, user.passwordHash)) return null
        return tokens.issue(user)
    }
}
