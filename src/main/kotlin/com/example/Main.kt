package com.example

import com.example.shared.infrastructure.DatabaseFactory
import org.jetbrains.exposed.v1.jdbc.transactions.transaction

private val HINT = """
    |Checklist:
    |  1. Is the service running?        Get-Service postgresql-x64-14
    |  2. Start it (Administrator):      Start-Service postgresql-x64-14
    |  3. Is the server reachable?       pg_isready -h localhost -p 5434
    |  4. Is DB_PASSWORD set?            [Environment]::GetEnvironmentVariable('DB_PASSWORD')
    |  5. Override the target:           DB_URL / DB_USER / DB_PASSWORD
""".trimMargin()

fun main() {
    println("Connecting to ${DatabaseFactory.targetDescription()} ...")

    try {
        val database = DatabaseFactory.connect()

        val version = transaction(database) {
            exec("SELECT version()") { rs -> if (rs.next()) rs.getString(1) else "no rows" }
        }
        val one = transaction(database) {
            exec("SELECT 1") { rs -> if (rs.next()) rs.getInt(1) else null }
        }

        println("Connected successfully.")
        println("PostgreSQL : $version")
        println("SELECT 1   : $one")
    } catch (e: Exception) {
        System.err.println()
        System.err.println("Could not reach PostgreSQL: ${e.message}")
        System.err.println()
        System.err.println(HINT)
        kotlin.system.exitProcess(1)
    }
}
