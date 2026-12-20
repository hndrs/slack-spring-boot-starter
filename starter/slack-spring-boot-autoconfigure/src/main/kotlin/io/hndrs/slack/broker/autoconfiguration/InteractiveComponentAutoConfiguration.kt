package io.hndrs.slack.broker.autoconfiguration

import io.hndrs.slack.broker.autoconfiguration.credentials.CredentialsProvider
import io.hndrs.slack.broker.interactive.BlockActionReceiver
import io.hndrs.slack.broker.interactive.InteractiveComponentBroker
import io.hndrs.slack.broker.interactive.InteractivePayloadResolver
import io.hndrs.slack.broker.interactive.views.ViewClosedReceiver
import io.hndrs.slack.broker.interactive.views.ViewSubmissionReceiver
import io.hndrs.slack.broker.store.team.TeamStore
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.web.method.support.HandlerMethodArgumentResolver
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer

@AutoConfiguration
open class InteractiveComponentAutoConfiguration(private val credentials: CredentialsProvider) : WebMvcConfigurer {
    override fun addArgumentResolvers(resolvers: MutableList<HandlerMethodArgumentResolver>) {
        resolvers.add(InteractivePayloadResolver(credentials.applicationCredentials().signingSecret))
    }

    @Bean
    open fun interactiveComponentBroker(
        blockActionReceivers: Set<BlockActionReceiver>,
        viewClosedReceivers: Set<ViewClosedReceiver>,
        registry: SlackHandlerRegistry,
        submissions: Set<ViewSubmissionReceiver>,
        teamStore: TeamStore,
    ): InteractiveComponentBroker {
        registry.submissions.addAll(submissions)
        registry.actions.addAll(blockActionReceivers)
        registry.closed.addAll(viewClosedReceivers)
        return InteractiveComponentBroker(registry.actions, registry.closed, teamStore, registry.submissions)
    }
}
