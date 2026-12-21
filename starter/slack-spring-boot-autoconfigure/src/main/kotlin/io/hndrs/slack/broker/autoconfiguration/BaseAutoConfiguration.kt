package io.hndrs.slack.broker.autoconfiguration

import com.slack.api.Slack
import io.hndrs.slack.broker.SlackObservations
import io.hndrs.slack.broker.exception.SlackExceptionHandler
import io.hndrs.slack.broker.observation.SlackAcknowledgementObservationConvention
import io.hndrs.slack.broker.observation.SlackHandlerObservationConvention
import io.hndrs.slack.broker.observation.SlackRequestObservationConvention
import io.hndrs.slack.broker.receiver.SlackLoggingInterceptor
import io.micrometer.observation.ObservationRegistry
import org.springframework.aop.support.AopUtils
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Lazy
import org.springframework.web.servlet.handler.MappedInterceptor

@AutoConfiguration
@ConditionalOnBooleanProperty(prefix = "slack", name = ["enabled"], matchIfMissing = true)
@EnableConfigurationProperties(BaseConfigurationProperties::class)
open class BaseAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean
    open fun slackObservations(
        properties: BaseConfigurationProperties,
        registry: ObservationRegistry?,
        handlers: SlackHandlerRegistry,
        request: SlackRequestObservationConvention?,
        handlerConvention: SlackHandlerObservationConvention?,
        acknowledgement: SlackAcknowledgementObservationConvention?,
    ): SlackObservations =
        if (properties.observability.enabled && registry != null) {
            SlackObservations(
                registry, request, handlerConvention, acknowledgement,
                properties.observability.includeIdentifiers, handlers::isRegistered,
            ) { handler ->
                (handler as? NamedSlackHandler)?.observationName
                    ?: AopUtils.getTargetClass(handler).name.substringBefore('/')
            }
        } else SlackObservations()

    @Bean
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    open fun slackAcknowledgementInterceptor(observations: SlackObservations) =
        MappedInterceptor(null, SlackAcknowledgementInterceptor(observations))

    @Bean
    @Lazy(false)
    open fun slackHandlerRegistry(
        beans: org.springframework.beans.factory.config.ConfigurableListableBeanFactory,
        slack: Slack,
    ) = SlackHandlerRegistry(beans, slack)

    /**
     * Registers a [Slack] if no different client is registered
     */
    @ConditionalOnMissingBean
    @Bean
    open fun slackClient(): Slack {
        return Slack.getInstance()
    }

    /**
     * Registers the [SlackExceptionHandler]
     */
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    @Bean
    @ConditionalOnMissingBean
    open fun slackExceptionHandler(): SlackExceptionHandler {
        return SlackExceptionHandler()
    }

    @ConditionalOnProperty(
        prefix = LOGGING_PROPERTY_PREFIX,
        name = ["enabled"],
        havingValue = "true",
        matchIfMissing = true
    )
    @Bean
    @ConditionalOnMissingBean
    open fun slackLoggingInterceptor(): SlackLoggingInterceptor {
        return SlackLoggingInterceptor()
    }

    companion object {
        private const val PROPERTY_PREFIX = "slack"
        private const val LOGGING_PROPERTY_PREFIX = "$PROPERTY_PREFIX.logging"
    }
}
