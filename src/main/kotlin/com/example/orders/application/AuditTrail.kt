package com.example.orders.application

import java.util.UUID

/**
 * One row for `audit_log`. The user id comes from the authenticated JWT, never
 * from the request body, so a caller cannot attribute a change to someone else.
 */
data class StatusChangeAudit(
    val userId: UUID,
    val action: String,
    val orderId: UUID,
)

/**
 * Port for the audit trail. Lab 8 records every status change from OrderService.
 * Kept as an interface so the service tests stay free of a database.
 */
fun interface AuditTrail {
    fun record(entry: StatusChangeAudit)
}
