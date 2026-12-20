package io.hndrs.slack.broker.autoconfiguration

import com.slack.api.Slack
import io.hndrs.slack.broker.exception.SlackExceptionHandler
import io.hndrs.slack.broker.receiver.SL4JLoggingHandler
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Lazy

@AutoConfiguration
@ConditionalOnBooleanProperty(prefix = "slack", name = ["enabled"], matchIfMissing = true)
@EnableConfigurationProperties(BaseConfigurationProperties::class)
open class BaseAutoConfiguration {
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

    /**
     * Registers a logging receiver that logs all incoming requests
     * Can be turned off by setting `slack.logging.enabled` to `false`
     * @return
     */
    @ConditionalOnProperty(
        prefix = LOGGING_PROPERTY_PREFIX,
        name = ["enabled"],
        havingValue = "true",
        matchIfMissing = true
    )
    @Bean
    @ConditionalOnMissingBean
    open fun slackLoggingHandler(): SL4JLoggingHandler {
        return SL4JLoggingHandler()
    }

    companion object {
        private const val PROPERTY_PREFIX = "slack"
        private const val LOGGING_PROPERTY_PREFIX = "$PROPERTY_PREFIX.logging"
    }
}
