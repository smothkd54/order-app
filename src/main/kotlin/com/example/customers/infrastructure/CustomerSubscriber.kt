package com.example.customers.infrastructure

import com.example.shared.events.DomainEvent
import com.example.shared.events.OrderPlaced
import kotlinx.coroutines.flow.SharedFlow
import org.slf4j.LoggerFactory

/**
 * Subscribes to the in-process bus and logs the event, which is what Lab 4 asks
 * for ("subscribe to the event and log it"). The syllabus offers a
 * `last_order_date` column as the alternative; that would add a column the lab
 * text never defines, so this stays log-only.
 *
 * The collector must be running before the HTTP server accepts requests; the
 * composition root in com.example.api starts it with an undispatched launch.
 */
class CustomerSubscriber(private val events: SharedFlow<DomainEvent>) {

    private val log = LoggerFactory.getLogger(CustomerSubscriber::class.java)

    suspend fun run() {
        events.collect { event ->
            when (event) {
                is OrderPlaced -> log.info(
                    "OrderPlaced received: order={} customer={} at={}",
                    event.orderId,
                    event.customerId,
                    event.occurredAt,
                )
            }
        }
    }
}
