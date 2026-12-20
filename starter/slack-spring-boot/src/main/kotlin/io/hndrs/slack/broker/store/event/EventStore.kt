package io.hndrs.slack.broker.store.event

import io.hndrs.slack.broker.event.EventRequest
import io.hndrs.slack.broker.event.SlackEvent

/**
 * Interface that is used to store received events
 */
interface EventStore {
    /**
     * Run delivery once and remember only successful processing. Throw on failure or a busy claim.
     * The compatibility implementation serializes deliveries within this store instance.
     * Shared stores must override this with atomic, owner-scoped claims across nodes.
     */
    fun process(event: SlackEvent, delivery: Runnable) {
        synchronized(this) {
            if (exists(event.eventId)) return
            delivery.run()
            put(event)
        }
    }

    /**
     * determines if the event is already existing in the store
     *
     * @param id the id of the event
     * @return true when the event already exists
     */
    fun exists(id: String): Boolean

    /**
     * adds a new event to the store
     *
     * @param event the received event
     */
    fun put(event: EventRequest)
}
