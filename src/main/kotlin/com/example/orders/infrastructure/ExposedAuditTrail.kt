package com.example.orders.infrastructure

import com.example.orders.application.AuditTrail
import com.example.orders.application.StatusChangeAudit
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.transactions.transaction

/**
 * Writes one audit row per status change.
 *
 * The insert is its own transaction, after the order update has committed. That
 * keeps the audit trail independent of the aggregate's optimistic-lock
 * transaction; a real deployment that needs both-or-neither would move this
 * write into the same transaction as the order update.
 */
class ExposedAuditTrail(private val database: Database) : AuditTrail {

    override fun record(entry: StatusChangeAudit) {
        transaction(database) {
            AuditLog.insert {
                it[userId] = entry.userId
                it[action] = entry.action
                it[orderId] = entry.orderId
            }
        }
    }
}
