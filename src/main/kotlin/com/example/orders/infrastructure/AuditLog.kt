package com.example.orders.infrastructure

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.java.javaUUID
import org.jetbrains.exposed.v1.javatime.CurrentTimestamp
import org.jetbrains.exposed.v1.javatime.timestamp

/** Exposed mapping for V9's audit_log table. */
object AuditLog : Table("audit_log") {
    val id = javaUUID("id").autoGenerate()
    val userId = javaUUID("user_id")
    val action = varchar("action", 50)
    val orderId = javaUUID("order_id")
    val occurredAt = timestamp("occurred_at").defaultExpression(CurrentTimestamp)

    override val primaryKey = PrimaryKey(id)
}
