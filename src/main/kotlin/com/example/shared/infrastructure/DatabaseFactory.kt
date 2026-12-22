package com.example.shared.infrastructure

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import org.jetbrains.exposed.v1.jdbc.Database

/** The Exposed handle plus the pool behind it, so tests can read Hikari's MXBean. */
data class DatabaseHandle(
    val database: Database,
    val dataSource: HikariDataSource,
)

/**
 * Owns the HikariCP pool and the Exposed database handle.
 *
 * Configuration comes from the environment. Lab 1 uses the native PostgreSQL 14
 * Windows service on port 5434 (5432 belongs to another project on this machine);
 * the same variables point at Testcontainers and the Lab 10 compose stack.
 *
 *   DB_URL      jdbc:postgresql://localhost:5434/corporate_dev
 *   DB_USER     gigaide
 *   DB_PASSWORD required, no default
 */
object DatabaseFactory {

    private val url = System.getenv("DB_URL") ?: "jdbc:postgresql://localhost:5434/corporate_dev"
    private val user = System.getenv("DB_USER") ?: "gigaide"
    // No default on purpose: a hardcoded password would silently target the wrong
    // server. `by lazy` keeps the failure inside connect(), so Main's checklist runs.
    private val secret: String by lazy {
        System.getenv("DB_PASSWORD")
            ?: throw IllegalStateException(
                "DB_PASSWORD is not set. Run: setx DB_PASSWORD \"<password>\" then open a new terminal."
            )
    }

    fun targetDescription(): String = "$url (user '$user')"

    /** The environment-driven pool used by the API server (Lab 10). */
    fun openFromEnvironment(
        poolName: String = "corporate-pool",
        registerShutdownHook: Boolean = true,
    ): DatabaseHandle = open(
        url = url,
        user = user,
        password = secret,
        poolName = poolName,
        registerShutdownHook = registerShutdownHook,
    )

    fun connect(): Database = openFromEnvironment().database

    /**
     * Lab 5 test hook: the same pool configuration against an explicit target.
     * [connect] stays the environment-driven entry point used by the app.
     *
     * Lab 10: the API server passes [registerShutdownHook] = false and closes the
     * pool itself after Ktor has drained in-flight requests, so the two JVM
     * shutdown hooks cannot race each other.
     */
    fun open(
        url: String,
        user: String,
        password: String,
        poolName: String = "corporate-pool",
        registerShutdownHook: Boolean = true,
    ): DatabaseHandle {
        val config = HikariConfig().apply {
            jdbcUrl = url
            username = user
            this.password = password
            this.poolName = poolName
            maximumPoolSize = 10
            minimumIdle = 1
            // Exposed manages transactions; every unit of work commits or rolls back explicitly.
            isAutoCommit = false
            connectionTimeout = 5_000
            validate()
        }

        val dataSource = HikariDataSource(config)
        if (registerShutdownHook) {
            Runtime.getRuntime().addShutdownHook(Thread { dataSource.close() })
        }
        return DatabaseHandle(Database.connect(dataSource), dataSource)
    }
}
