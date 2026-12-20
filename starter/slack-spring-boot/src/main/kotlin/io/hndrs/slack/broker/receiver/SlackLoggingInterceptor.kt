package io.hndrs.slack.broker.receiver

import io.hndrs.slack.broker.SlackContext
import io.hndrs.slack.broker.SlackInterceptor
import io.hndrs.slack.broker.command.SlashCommand
import io.hndrs.slack.broker.event.SlackEvent
import io.hndrs.slack.broker.installation.InstallationHandler
import io.hndrs.slack.broker.store.team.Team
import org.slf4j.LoggerFactory
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order

@Order(Ordered.HIGHEST_PRECEDENCE)
class SlackLoggingInterceptor : SlackInterceptor, InstallationHandler {
    override fun preHandle(context: SlackContext): Boolean {
        when (val payload = context.payload) {
            is SlashCommand -> LOG.info("Received Slack command {}", payload.command)
            is SlackEvent -> LOG.info("Received Slack event {}", payload.eventId)
            else -> LOG.info("Received Slack interaction {}", payload.javaClass.simpleName)
        }
        return true
    }

    override fun onInstallation(team: Team) {
        LOG.info("Received installation for workspace {}", team.teamId)
    }

    private companion object {
        val LOG = LoggerFactory.getLogger(SlackLoggingInterceptor::class.java)
    }
}
