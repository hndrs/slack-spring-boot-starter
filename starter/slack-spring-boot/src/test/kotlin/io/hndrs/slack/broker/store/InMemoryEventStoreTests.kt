package io.hndrs.slack.broker.store

import io.hndrs.slack.broker.event.SlackEvent
import io.hndrs.slack.broker.sample
import io.hndrs.slack.broker.store.event.InMemoryEventStore
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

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
        val store = InMemoryEventStore(capacity = 2)
        val event = SlackEvent.sample().copy(eventId = "first")
        val winners = java.util.stream.IntStream.range(0, 100).parallel().filter { store.claim(event) }.count()
        org.junit.jupiter.api.Assertions.assertEquals(1L, winners)
        assertTrue(store.claim(event.copy(eventId = "second")))
        assertTrue(store.claim(event.copy(eventId = "third")))
        assertFalse(store.exists("first"))
    }
}
