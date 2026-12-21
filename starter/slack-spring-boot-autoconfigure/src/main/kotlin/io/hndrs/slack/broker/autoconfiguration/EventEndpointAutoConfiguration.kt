package io.hndrs.slack.broker.autoconfiguration

import io.hndrs.slack.broker.SlackInterceptor
import io.hndrs.slack.broker.SlackObservations
import io.hndrs.slack.broker.autoconfiguration.credentials.SlackSigningSecret
import io.hndrs.slack.broker.event.http.EventArgumentResolver
import io.hndrs.slack.broker.event.http.EventEndpoint
import io.hndrs.slack.broker.installation.SlackWorkspaceResolver
import io.hndrs.slack.broker.store.event.EventStore
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.web.method.support.HandlerMethodArgumentResolver
import org.springframework.web.servlet.DispatcherServlet
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer

@AutoConfiguration
@ConditionalOnBooleanProperty(prefix = "slack", name = ["enabled"], matchIfMissing = true)
@ConditionalOnClass(DispatcherServlet::class)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(prefix = "slack.events", name = ["enabled"], havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(EventEndpointProperties::class)
open class EventEndpointAutoConfiguration(
    private val signingSecret: SlackSigningSecret,
) : WebMvcConfigurer {

    override fun addArgumentResolvers(resolvers: MutableList<HandlerMethodArgumentResolver>) {
        resolvers.add(EventArgumentResolver(signingSecret.value))
    }

    /**
     * Forwards events to handlers discovered by the registry.
     */
    @Bean
    @ConditionalOnMissingBean
    open fun eventEndpoint(
        observations: SlackObservations,
        registry: SlackHandlerRegistry,
        interceptors: List<SlackInterceptor>,
        resolver: SlackWorkspaceResolver,
        eventStore: EventStore,
        properties: EventEndpointProperties,
    ): EventEndpoint {
        return EventEndpoint(registry.events, resolver, eventStore, interceptors, observations, properties.ignoreSelf)
    }
}
