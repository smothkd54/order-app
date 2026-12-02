package com.example.customers.infrastructure

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.java.javaUUID

/**
 * DSL mapping from the syllabus ("Define Exposed Tables").
 *
 * `javaUUID` is used instead of `uuid` because Exposed 1.0's `uuid()` returns
 * `Column<kotlin.uuid.Uuid>`, while `autoGenerate()`, `references(...)` and the
 * DAO `UUIDTable` all work with `java.util.UUID`. Keeping every UUID column on
 * the same Java type avoids type errors at the DSL/DAO boundary.
 */
object Customers : Table("customers") {
    val id = javaUUID("id").autoGenerate()
    val name = varchar("name", 200)
    val email = varchar("email", 255).uniqueIndex()

    override val primaryKey = PrimaryKey(id)
}
