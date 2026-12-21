package io.hndrs.slack.broker.autoconfiguration

import com.slack.api.Slack
import io.hndrs.slack.broker.SlackInterceptor
import io.hndrs.slack.broker.SlackObservations
import io.hndrs.slack.broker.autoconfiguration.credentials.SlackSigningSecret
import io.hndrs.slack.broker.command.CommandEndpoint
import io.hndrs.slack.broker.command.CommandHandler
import io.hndrs.slack.broker.command.DefaultUnknownCommandHandler
import io.hndrs.slack.broker.command.SlashCommandArgumentResolver
import io.hndrs.slack.broker.command.UnknownCommandHandler
import io.hndrs.slack.broker.installation.SlackWorkspaceResolver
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
@ConditionalOnProperty(prefix = "slack.commands", name = ["enabled"], havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(CommandEndpointConfigurationProperties::class)
open class CommandEndpointAutoConfiguration(
    private val properties: CommandEndpointConfigurationProperties,
    private val signingSecret: SlackSigningSecret,
) : WebMvcConfigurer {

    /**
     * Registers the [CommandEndpoint] which forwards commands to all [CommandHandler]s
     */
    @Bean
    @ConditionalOnMissingBean
    open fun commandEndpoint(
        observations: SlackObservations,
        registry: SlackHandlerRegistry,
        interceptors: List<SlackInterceptor>,
        resolver: SlackWorkspaceResolver,
        unknownCommandHandler: UnknownCommandHandler?,
    ): CommandEndpoint {
        return CommandEndpoint(registry.commands, resolver, unknownCommandHandler, interceptors, observations)
    }

    /**
     * Registers a [UnknownCommandHandler] that responds to unknown commands
     */
    @ConditionalOnMissingBean
    @ConditionalOnProperty(
        prefix = CommandEndpointConfigurationProperties.UNKNOWN_COMMAND_PREFIX,
        name = ["enabled"],
        havingValue = "true",
        matchIfMissing = true
    )
    @Bean
    open fun defaultUnknownCommandHandler(slack: Slack): UnknownCommandHandler {
        return DefaultUnknownCommandHandler(slack, properties.unknownCommand.unknownCommandResponse)
    }

    override fun addArgumentResolvers(resolvers: MutableList<HandlerMethodArgumentResolver>) {
        resolvers.add(SlashCommandArgumentResolver(signingSecret.value))
    }
}
