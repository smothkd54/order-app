package com.example.security

/** Port for loading an account by login name, implemented by ExposedUserRepository. */
fun interface UserRepository {
    fun findByUsername(username: String): User?
}
