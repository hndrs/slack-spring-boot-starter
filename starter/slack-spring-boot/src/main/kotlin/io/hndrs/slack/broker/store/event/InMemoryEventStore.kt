package io.hndrs.slack.broker.store.event

import io.hndrs.slack.broker.event.EventRequest
import io.hndrs.slack.broker.event.SlackEvent
import java.time.Clock
import java.time.Duration

/** Single-process duplicate protection. Only event IDs and expiry times are retained. */
class InMemoryEventStore(
    private val capacity: Int = 10_000,
    private val ttl: Duration = DEFAULT_TTL,
    private val clock: Clock = Clock.systemUTC(),
) : EventStore {
    private companion object {
        val DEFAULT_TTL: Duration = Duration.ofMinutes(10)
    }

    private val events = linkedMapOf<String, Long>()
    private val inFlight = mutableSetOf<String>()

    override fun process(event: SlackEvent, delivery: Runnable) {
        val id = event.eventId
        synchronized(this) {
            if (exists(id)) return
            check(inFlight.add(id)) { "Slack event is already being processed" }
        }
        try {
            delivery.run()
            put(event)
        } finally {
            synchronized(this) { inFlight.remove(id) }
        }
    }

    init {
        require(capacity > 0 && ttl.toMillis() > 0)
    }

    @Synchronized
    override fun put(event: EventRequest) {
        if (event !is SlackEvent) return
        events.remove(event.eventId)
        if (events.size >= capacity) events.remove(events.keys.first())
        events[event.eventId] = clock.millis() + ttl.toMillis()
    }

    @Synchronized
    override fun exists(id: String) = (events[id] ?: Long.MIN_VALUE) > clock.millis()
}
