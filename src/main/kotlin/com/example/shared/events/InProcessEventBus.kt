package com.example.shared.events

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Simple in-process event bus built on SharedFlow, as the syllabus suggests.
 *
 * `extraBufferCapacity` matters: with `replay = 0` and no buffer, an emit with
 * no active collector is dropped. The buffer absorbs a short burst, but it does
 * not make delivery reliable - the subscriber is still started before the HTTP
 * server binds, so nothing is published into an empty flow.
 */
class InProcessEventBus {

    private val mutable = MutableSharedFlow<DomainEvent>(
        replay = 0,
        extraBufferCapacity = 64,
    )

    val events: SharedFlow<DomainEvent> = mutable.asSharedFlow()

    /** Suspends only when 64 events are already queued behind a slow collector. */
    suspend fun publish(event: DomainEvent) {
        mutable.emit(event)
    }
}
