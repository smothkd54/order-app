package com.example.orders.infrastructure

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.java.javaUUID

object Products : Table("products") {
    val id = javaUUID("id").autoGenerate()
    val name = varchar("name", 200)
    val price = decimal("price", 12, 2)

    override val primaryKey = PrimaryKey(id)
}
