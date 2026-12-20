package io.hndrs.slack.broker.autoconfiguration

import io.hndrs.slack.broker.autoconfiguration.credentials.SlackSigningSecret
import io.hndrs.slack.broker.credentials.SlackTokenProvider
import io.hndrs.slack.broker.interactive.BlockActionReceiver
import io.hndrs.slack.broker.interactive.InteractiveComponentBroker
import io.hndrs.slack.broker.interactive.InteractivePayloadResolver
import io.hndrs.slack.broker.interactive.views.ViewClosedReceiver
import io.hndrs.slack.broker.interactive.views.ViewSubmissionReceiver
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.web.method.support.HandlerMethodArgumentResolver
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer

@AutoConfiguration
open class InteractiveComponentAutoConfiguration(private val signingSecret: SlackSigningSecret) : WebMvcConfigurer {
    override fun addArgumentResolvers(resolvers: MutableList<HandlerMethodArgumentResolver>) {
        resolvers.add(InteractivePayloadResolver(signingSecret.value))
    }

    @Bean
    open fun interactiveComponentBroker(
        blockActionReceivers: Set<BlockActionReceiver>,
        viewClosedReceivers: Set<ViewClosedReceiver>,
        registry: SlackHandlerRegistry,
        submissions: Set<ViewSubmissionReceiver>,
        tokens: SlackTokenProvider,
    ): InteractiveComponentBroker {
        registry.submissions.addAll(submissions)
        registry.actions.addAll(blockActionReceivers)
        registry.closed.addAll(viewClosedReceivers)
        return InteractiveComponentBroker(registry.actions, registry.closed, tokens, registry.submissions)
    }
}
