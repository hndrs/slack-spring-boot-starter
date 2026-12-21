package io.hndrs.slack.broker.autoconfiguration

import com.slack.api.methods.MethodsClient
import com.slack.api.methods.request.chat.ChatPostEphemeralRequest
import com.slack.api.methods.request.views.ViewsOpenRequest
import com.slack.api.methods.request.views.ViewsUpdateRequest
import io.hndrs.slack.broker.annotation.SlackAction
import io.hndrs.slack.broker.annotation.SlackCommand
import io.hndrs.slack.broker.annotation.SlackEvent as EventMapping
import io.hndrs.slack.broker.annotation.SlackViewSubmission
import io.hndrs.slack.broker.capability.Ephemeral
import io.hndrs.slack.broker.capability.OpenModal
import io.hndrs.slack.broker.capability.Reply
import io.hndrs.slack.broker.capability.SlackMessage
import io.hndrs.slack.broker.capability.UpdateModal
import io.hndrs.slack.broker.command.SlashCommand
import io.hndrs.slack.broker.event.SlackEvent
import io.hndrs.slack.broker.interactive.BlockActionPayload

/** One instance per handler invocation. Resolve optional IDs only when a capability is used. */
internal class HandlerCapabilities(private val payload: Any, client: () -> MethodsClient) {
    val methods by lazy(client)

    fun reply() = Reply { text ->
        val target = channel()
        postMessage(methods, target, text)
    }

    fun message(): SlackMessage {
        val target = checkNotNull((payload as BlockActionPayload).messageTarget()) {
            "SlackMessage requires an action on a non-ephemeral message"
        }
        return SdkSlackMessage(methods, target.channel, target.timestamp, target.threadRoot)
    }

    fun ephemeral() = Ephemeral { text ->
        val request = ChatPostEphemeralRequest.builder().channel(channel()).user(user()).text(text).build()
        check(methods.chatPostEphemeral(request).isOk) { "Slack rejected chat.postEphemeral" }
    }

    fun openModal() = OpenModal { view ->
        val request = ViewsOpenRequest.builder().triggerId(trigger()).view(view).build()
        check(methods.viewsOpen(request).isOk) { "Slack rejected views.open" }
    }

    fun updateModal() = UpdateModal { replacement ->
        val current = (payload as BlockActionPayload).view
        check(current?.type == "modal") { "UpdateModal requires an action from a modal" }
        val request = ViewsUpdateRequest.builder()
            .viewId(required("view ID", current.id))
            .hash(required("view hash", current.hash))
            .view(replacement)
            .build()
        check(methods.viewsUpdate(request).isOk) { "Slack rejected views.update" }
    }

    private fun channel() = required("channel ID", when (payload) {
        is SlashCommand -> payload.channelId
        is BlockActionPayload -> payload.channel?.id ?: payload.container?.channelId
        is SlackEvent -> payload.event["channel"] as? String
        else -> null
    })

    private fun user() = required("user ID", when (payload) {
        is SlashCommand -> payload.userId
        is BlockActionPayload -> payload.user?.id
        is SlackEvent -> payload.event["user"] as? String
        else -> null
    })

    private fun trigger() = required("trigger ID", when (payload) {
        is SlashCommand -> payload.triggerId
        is BlockActionPayload -> payload.triggerId
        else -> null
    })

    private fun required(field: String, value: String?) =
        checkNotNull(value?.takeIf(String::isNotBlank)) { "Slack payload has no $field for this operation" }

    companion object {
        private val messages = setOf(Reply::class.java, Ephemeral::class.java)
        private val interactions = messages + OpenModal::class.java

        fun supported(mapping: Annotation): Set<Class<*>> = when (mapping) {
            is SlackCommand -> interactions
            is SlackAction -> interactions + UpdateModal::class.java + SlackMessage::class.java
            is SlackViewSubmission -> setOf(UpdateModal::class.java)
            is EventMapping -> if (mapping.value == "app_mention" || mapping.value == "message") messages else emptySet()
            else -> emptySet()
        }
    }
}
