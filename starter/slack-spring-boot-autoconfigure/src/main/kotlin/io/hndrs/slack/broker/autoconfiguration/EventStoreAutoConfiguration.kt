package io.hndrs.slack.broker.autoconfiguration

import io.hndrs.slack.broker.store.event.EventStore
import io.hndrs.slack.broker.store.event.InMemoryEventStore
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean

@AutoConfiguration
@ConditionalOnBooleanProperty(prefix = "slack", name = ["enabled"], matchIfMissing = true)
@EnableConfigurationProperties(EventStoreProperties::class)
open class EventStoreAutoConfiguration {

    /**
     * Registers the [InMemoryEventStore] when no other [EventStore] is registered
     */
    @ConditionalOnMissingBean
    @Bean
    open fun eventStore(properties: EventStoreProperties): EventStore {
        return InMemoryEventStore(properties.capacity, properties.ttl)
    }
}
