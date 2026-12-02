package com.example.shared.events

import java.time.Instant

/**
 * Marker for in-process domain events.
 *
 * The contract lives in `shared` rather than in the publishing module so that
 * `customers` can subscribe without importing `orders`; see
 * docs/lab4-boundaries.md for the reasoning.
 */
interface DomainEvent {
    val occurredAt: Instant
}
