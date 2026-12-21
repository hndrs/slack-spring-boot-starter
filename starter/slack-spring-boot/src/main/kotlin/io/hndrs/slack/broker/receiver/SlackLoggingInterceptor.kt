package io.hndrs.slack.broker.receiver

import io.hndrs.slack.broker.SlackContext
import io.hndrs.slack.broker.SlackInterceptor
import io.hndrs.slack.broker.installation.Installation
import io.hndrs.slack.broker.installation.InstallationHandler
import org.slf4j.LoggerFactory
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order

@Order(Ordered.HIGHEST_PRECEDENCE)
class SlackLoggingInterceptor : SlackInterceptor, InstallationHandler<Unit> {
    override fun preHandle(context: SlackContext): Boolean {
        LOG.info("Received Slack payload {}", context.payload.javaClass.simpleName)
        return true
    }

    override fun onInstallation(installation: Installation, context: Unit) {
        LOG.info("Received Slack installation")
    }

    private companion object {
        val LOG = LoggerFactory.getLogger(SlackLoggingInterceptor::class.java)
    }
}
