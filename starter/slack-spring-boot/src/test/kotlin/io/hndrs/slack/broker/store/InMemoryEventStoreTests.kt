package io.hndrs.slack.broker.store

import io.hndrs.slack.broker.event.EventRequest
import io.hndrs.slack.broker.event.SlackEvent
import io.hndrs.slack.broker.sample
import io.hndrs.slack.broker.store.event.EventStore
import io.hndrs.slack.broker.store.event.InMemoryEventStore
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@DisplayName("InMemoryEventStore")
class InMemoryEventStoreTests {

    @DisplayName("Operations")
    @Test
    fun addAndRemoveTeam() {
        val sampleId = "TestEventId"
        val inMemoryEventStore = InMemoryEventStore()
        inMemoryEventStore.put(SlackEvent.sample().copy(eventId = sampleId))

        assertTrue(inMemoryEventStore.exists(sampleId))
        assertFalse(inMemoryEventStore.exists("UnknownId"))
    }

    @Test
    fun concurrentDeliveriesHaveOneWinner() {
        val store = InMemoryEventStore(capacity = 1)
        val event = SlackEvent.sample().copy(eventId = "first")
        val entered = CountDownLatch(1)
        val finish = CountDownLatch(1)
        val first = CompletableFuture.runAsync {
            store.process(event) {
                entered.countDown()
                check(finish.await(5, TimeUnit.SECONDS))
            }
        }
        try {
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            store.process(event.copy(eventId = "second")) {}
            assertThrows<IllegalStateException> { store.process(event) { throw AssertionError() } }
        } finally {
            finish.countDown()
        }
        first.get(5, TimeUnit.SECONDS)
        assertTrue(store.exists("first"))
        assertFalse(store.exists("second"))
        store.process(event) { throw AssertionError("completed event was redelivered") }
    }

    @Test
    fun legacyStoreOnlyRecordsSuccessfulDelivery() {
        val event = SlackEvent.sample()
        val store = object : EventStore {
            val ids = mutableSetOf<String>()
            override fun exists(id: String) = id in ids
            override fun put(event: EventRequest) {
                ids.add((event as SlackEvent).eventId)
            }
        }
        assertThrows<IllegalStateException> { store.process(event) { error("transient failure") } }
        assertFalse(store.exists(event.eventId))
        store.process(event) {}
        assertTrue(store.exists(event.eventId))
        store.process(event) { throw AssertionError("completed event was redelivered") }
    }

    @Test
    fun failedDeliveryDoesNotConsumeTheId() {
        val event = SlackEvent.sample()
        val store = InMemoryEventStore()
        assertThrows<IllegalArgumentException> { store.process(event) { require(false) } }
        assertFalse(store.exists(event.eventId))
        store.process(event) {}
        assertTrue(store.exists(event.eventId))
    }
}
