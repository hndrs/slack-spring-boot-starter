package io.hndrs.slack.broker.autoconfiguration

import io.hndrs.slack.broker.SlackInterceptor
import io.hndrs.slack.broker.SlackObservations
import io.hndrs.slack.broker.autoconfiguration.credentials.SlackSigningSecret
import io.hndrs.slack.broker.installation.SlackWorkspaceResolver
import io.hndrs.slack.broker.interactive.InteractiveComponentBroker
import io.hndrs.slack.broker.interactive.InteractivePayloadResolver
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
@ConditionalOnProperty(prefix = "slack.interactivity", name = ["enabled"], havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(InteractiveComponentProperties::class)
open class InteractiveComponentAutoConfiguration(private val signingSecret: SlackSigningSecret) : WebMvcConfigurer {
    override fun addArgumentResolvers(resolvers: MutableList<HandlerMethodArgumentResolver>) {
        resolvers.add(InteractivePayloadResolver(signingSecret.value))
    }

    @Bean
    @ConditionalOnMissingBean
    open fun interactiveComponentBroker(
        observations: SlackObservations,
        registry: SlackHandlerRegistry,
        interceptors: List<SlackInterceptor>,
        resolver: SlackWorkspaceResolver,
    ): InteractiveComponentBroker {
        return InteractiveComponentBroker(
            registry.actions, registry.closed, resolver, registry.submissions,
            interceptors = interceptors, observations = observations,
        )
    }
}
