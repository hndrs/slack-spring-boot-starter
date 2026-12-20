package io.hndrs.slack.broker.autoconfiguration

import io.hndrs.slack.broker.autoconfiguration.credentials.SlackSigningSecret
import io.hndrs.slack.broker.credentials.SlackTokenProvider
import io.hndrs.slack.broker.event.EventHandler
import io.hndrs.slack.broker.event.http.EventArgumentResolver
import io.hndrs.slack.broker.event.http.EventEndpoint
import io.hndrs.slack.broker.store.event.EventStore
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.web.method.support.HandlerMethodArgumentResolver
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer

@AutoConfiguration
open class EventEndpointAutoConfiguration(
    private val signingSecret: SlackSigningSecret,
) : WebMvcConfigurer {

    override fun addArgumentResolvers(resolvers: MutableList<HandlerMethodArgumentResolver>) {
        resolvers.add(EventArgumentResolver(signingSecret.value))
    }

    /**
     * Registers the [EventEndpoint] which forwards events to all [EventHandler]s
     */
    @Bean
    open fun eventEndpoint(
        eventHandlers: List<EventHandler>,
        registry: SlackHandlerRegistry,
        tokens: SlackTokenProvider,
        eventStore: EventStore,
    ): EventEndpoint {
        registry.events.addAll(eventHandlers)
        return EventEndpoint(registry.events, tokens, eventStore)
    }
}
