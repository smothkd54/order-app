package com.example.security

import at.favre.lib.crypto.bcrypt.BCrypt

/**
 * BCrypt work factor. 10 is the library default and keeps lab logins fast enough
 * for an interactive demo; production hashes normally use 12 or more.
 */
private const val BCRYPT_COST = 10

interface PasswordHasher {
    fun verify(password: String, hash: String): Boolean
    fun hash(password: String): String
}

class BcryptPasswordHasher : PasswordHasher {

    override fun verify(password: String, hash: String): Boolean =
        BCrypt.verifyer().verify(password.toCharArray(), hash).verified

    override fun hash(password: String): String =
        BCrypt.withDefaults().hashToString(BCRYPT_COST, password.toCharArray())
}
