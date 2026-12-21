package io.hndrs.slack.broker

import io.hndrs.slack.broker.command.SlashCommand
import io.hndrs.slack.broker.event.SlackEvent
import io.hndrs.slack.broker.installation.Installation
import io.hndrs.slack.broker.interactive.BlockActionPayload
import io.hndrs.slack.broker.interactive.views.ViewClosedPayload
import io.hndrs.slack.broker.interactive.views.ViewSubmissionPayload
import io.hndrs.slack.broker.observation.SlackRequestObservationContext
import io.hndrs.slack.broker.observation.TraceEvent
import io.hndrs.slack.broker.observation.TraceKey
import io.micrometer.observation.Observation
import org.springframework.http.HttpHeaders

private val reasons = setOf("http_timeout", "too_many_redirects", "connection_failed", "ssl_error", "http_error", "unknown_error")

internal fun Observation.recordRetry(headers: HttpHeaders) {
    val number = headers.getFirst("X-Slack-Retry-Num")?.toUIntOrNull() ?: return
    highCardinalityKeyValue(TraceKey.RETRY_NUMBER.withValue(number.toString()))
    headers.getFirst("X-Slack-Retry-Reason")?.takeIf { it in reasons }?.let {
        highCardinalityKeyValue(TraceKey.RETRY_REASON.withValue(it))
    }
    event(TraceEvent.RETRY)
}

internal fun SlackRequestObservationContext.describe(
    payload: Any,
    includeIdentifiers: Boolean,
    registered: (String, String) -> Boolean,
) {
    fun identify(team: String?, user: String?, channel: String? = null, event: String? = null) {
        if (!includeIdentifiers) return
        team?.let { addHighCardinalityKeyValue(TraceKey.TEAM.withValue(it)) }
        user?.let { addHighCardinalityKeyValue(TraceKey.USER.withValue(it)) }
        channel?.let { addHighCardinalityKeyValue(TraceKey.CHANNEL.withValue(it)) }
        event?.let { addHighCardinalityKeyValue(TraceKey.EVENT.withValue(it)) }
    }

    fun route(kind: String, value: String?) {
        operation = kind
        mapping = value?.takeIf { registered(kind, it) }
    }

    when (payload) {
        is SlashCommand -> {
            route("command", payload.command)
            identify(payload.teamId, payload.userId, payload.channelId)
        }
        is SlackEvent -> {
            route("event", payload.event["type"] as? String)
            identify(payload.teamId, payload.event["user"] as? String, payload.event["channel"] as? String, payload.eventId)
        }
        is BlockActionPayload -> {
            operation = "action"
            mapping = payload.actions.orEmpty().firstNotNullOfOrNull { action ->
                action.actionId?.takeIf { registered("action", it) }
            }
            identify(payload.team.id, payload.user?.id, payload.channel?.id)
        }
        is ViewClosedPayload -> {
            route("view_closed", payload.view.callbackId)
            identify(payload.team.id, payload.user.id)
        }
        is ViewSubmissionPayload -> {
            route("view_submission", payload.view.callbackId)
            identify(payload.team.id, payload.user.id)
        }
        is Installation -> identify(payload.team.id, payload.installedBy)
    }
}
