package com.example.shared

import com.example.support.TestDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Lab 5 pool observation: 100 concurrent units of work against a 10-connection
 * HikariCP pool. Each transaction sleeps 200 ms, so the pool is saturated and the
 * remaining callers wait instead of opening extra connections.
 *
 * With `com.zaxxer.hikari` at DEBUG and the shortened housekeeping period from
 * TestDatabase, HikariCP prints its pool-stats line while the load runs.
 */
class ConnectionPoolLoadTest {

    @Test
    fun `hundred concurrent queries share ten connections`() = runBlocking {
        TestDatabase.truncateAndLoadFixtures()
        val pool = TestDatabase.handle.dataSource.hikariPoolMXBean

        val maxActive = AtomicInteger()
        val maxWaiting = AtomicInteger()

        val sampler = launch(Dispatchers.Default) {
            while (isActive) {
                maxActive.accumulateAndGet(pool.activeConnections, ::maxOf)
                maxWaiting.accumulateAndGet(pool.threadsAwaitingConnection, ::maxOf)
                delay(2)
            }
        }

        val startedAt = System.nanoTime()
        val jobs = (1..100).map {
            async(Dispatchers.IO) {
                transaction(TestDatabase.database) {
                    exec("SELECT pg_sleep(0.2)")
                }
            }
        }
        jobs.awaitAll()
        val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000
        sampler.cancelAndJoin()

        assertTrue(
            pool.totalConnections <= 10,
            "pool grew past maximumPoolSize: ${pool.totalConnections}",
        )
        assertTrue(maxActive.get() in 1..10, "active connections were ${maxActive.get()}")
        assertTrue(maxWaiting.get() > 0, "no caller ever waited, so the pool was not saturated")

        println(
            "lab5 pool: 100 queries in ${elapsedMs}ms, " +
                "maxActive=${maxActive.get()}, maxWaiting=${maxWaiting.get()}, " +
                "totalConnections=${pool.totalConnections}, idleConnections=${pool.idleConnections}"
        )
    }
}
