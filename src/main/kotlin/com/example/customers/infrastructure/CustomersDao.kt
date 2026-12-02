package com.example.customers.infrastructure

import org.jetbrains.exposed.v1.core.dao.id.java.UUIDTable

/**
 * DAO mapping of the *same physical* `customers` table as [Customers].
 *
 * Two rules, because a duplicated table definition is easy to get wrong:
 *  1. A `UUIDTable` inherits from `IdTable`, not from [Customers], so it must
 *     redeclare `name` and `email` itself. The columns are metadata for the DAO;
 *     they do not create a second table.
 *  2. Never pass this object to `SchemaUtils.create(...)`. [Customers] owns the
 *     DDL, including the UNIQUE constraint on `email`. Creating both would try to
 *     emit `CREATE TABLE customers` twice.
 */
object CustomersDao : UUIDTable("customers") {
    val name = varchar("name", 200)
    val email = varchar("email", 255)
}
