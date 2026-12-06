package com.example.security

/**
 * The two roles the lab defines. ADMIN may do everything; CLERK may create and
 * read orders but must not cancel them. A future DELETE endpoint would be
 * guarded by the same flag.
 */
enum class Role {
    ADMIN,
    CLERK;

    val canCancelOrders: Boolean
        get() = this == ADMIN
}
