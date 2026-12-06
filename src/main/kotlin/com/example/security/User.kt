package com.example.security

import java.util.UUID

/**
 * A stored account. The hash is BCrypt; the plaintext password never leaves the
 * login request.
 */
data class User(
    val id: UUID,
    val username: String,
    val passwordHash: String,
    val role: Role,
)
