package com.example.security

import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction

class ExposedUserRepository(private val database: Database) : UserRepository {

    override fun findByUsername(username: String): User? = transaction(database) {
        Users.selectAll()
            .where { Users.username eq username }
            .singleOrNull()
            ?.let { row ->
                User(
                    id = row[Users.id],
                    username = row[Users.username],
                    passwordHash = row[Users.passwordHash],
                    role = row[Users.role],
                )
            }
    }
}
