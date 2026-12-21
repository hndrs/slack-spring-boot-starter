package io.hndrs.slack.broker.autoconfiguration

import io.hndrs.slack.broker.annotation.DirectMention
import io.hndrs.slack.broker.annotation.DirectMessage
import io.hndrs.slack.broker.annotation.FromMessage
import io.hndrs.slack.broker.annotation.FromModal
import io.hndrs.slack.broker.annotation.GroupMessage
import io.hndrs.slack.broker.annotation.IgnoreBots
import io.hndrs.slack.broker.annotation.IgnoreSelf
import io.hndrs.slack.broker.annotation.InThread
import io.hndrs.slack.broker.annotation.Matches
import io.hndrs.slack.broker.annotation.PrivateChannel
import io.hndrs.slack.broker.annotation.PublicChannel
import io.hndrs.slack.broker.annotation.TopLevel
import io.hndrs.slack.broker.capability.SlackMessage
import io.hndrs.slack.broker.capability.UpdateModal
import io.hndrs.slack.broker.command.SlashCommand
import io.hndrs.slack.broker.event.SlackEvent
import io.hndrs.slack.broker.event.isBotUser
import io.hndrs.slack.broker.event.isSelfMessage
import io.hndrs.slack.broker.installation.SlackWorkspace
import io.hndrs.slack.broker.interactive.BlockActionPayload
import java.lang.reflect.Method
import org.springframework.core.annotation.MergedAnnotations

/** Read composed annotations and compile patterns once per mapped method. */
internal class BuiltInFilters(method: Method, annotations: MergedAnnotations, payload: Class<*>, eventName: String?) {
    private val channels = channelTypes.filterKeys { annotations.isPresent(it) }.values
    private val threaded = annotations.isPresent(InThread::class.java)
    private val topLevel = annotations.isPresent(TopLevel::class.java)
    private val ignoreBots = annotations.isPresent(IgnoreBots::class.java)
    private val ignoreSelf = annotations.isPresent(IgnoreSelf::class.java)
    private val mention = annotations.isPresent(DirectMention::class.java)
    private val fromMessage = annotations.isPresent(FromMessage::class.java)
    private val modalIds = annotations.stream(FromModal::class.java).map { it.getString("value") }.distinct().toList()
    private val patterns = annotations.stream(Matches::class.java).map { Regex(it.getString("value")) }.toList()

    private val needsMessage = channels.isNotEmpty() || threaded || topLevel || ignoreBots || ignoreSelf || mention

    init {
        require(channels.size <= 1) { "Conflicting conversation filters on $method" }
        require(!threaded || !topLevel) { "@InThread and @TopLevel conflict on $method" }
        require(!fromMessage || modalIds.isEmpty()) { "@FromMessage and @FromModal conflict on $method" }
        require(modalIds.count { it.isNotEmpty() } <= 1) { "Conflicting modal callback IDs on $method" }
        require(payload == BlockActionPayload::class.java || (!fromMessage && modalIds.isEmpty())) {
            "@FromModal and @FromMessage require @SlackAction on $method"
        }
        require(modalIds.isEmpty() || SlackMessage::class.java !in method.parameterTypes) {
            "@FromModal cannot supply a SlackMessage on $method"
        }
        require(!fromMessage || UpdateModal::class.java !in method.parameterTypes) {
            "@FromMessage cannot supply UpdateModal on $method"
        }
        val message = eventName == "message" || eventName == "app_mention"
        require(message || !needsMessage) { "Message filters require a message or app_mention event on $method" }
        require(patterns.isEmpty() || message || payload == SlashCommand::class.java) {
            "@Matches requires message text or a slash command on $method"
        }
    }

    fun matches(payload: Any, workspace: SlackWorkspace?): Boolean = when (payload) {
        is SlackEvent -> matchesEvent(payload, workspace)
        is SlashCommand -> matchesText(payload.text)
        is BlockActionPayload -> matchesAction(payload)
        else -> true
    }

    private fun matchesAction(action: BlockActionPayload): Boolean = when {
        fromMessage -> action.view == null && (action.container?.type == "message" || action.message != null)
        modalIds.isNotEmpty() -> action.view?.type == "modal" && modalIds.all { it.isEmpty() || it == action.view?.callbackId }
        else -> true
    }

    private fun matchesText(text: String?) = patterns.all { text != null && it.matches(text) }

    private fun matchesEvent(envelope: SlackEvent, workspace: SlackWorkspace?): Boolean {
        if (!needsMessage && patterns.isEmpty()) return true
        val event = envelope.event
        val message = if (event["subtype"] == "message_changed") event["message"] as? Map<*, *> else event
        val text = message?.get("text") as? String
        return matchesChannel(event) && matchesThread(message) && matchesText(text) &&
            matchesSender(envelope, workspace, message) && matchesMention(text, envelope, workspace)
    }

    private fun matchesChannel(event: Map<String, Any>) =
        channels.isEmpty() || event["channel_type"] == channels.single()

    private fun matchesThread(message: Map<*, *>?): Boolean {
        val root = message?.get("thread_ts") as? String
        val reply = !root.isNullOrBlank() && root != message["ts"]
        return (!threaded || reply) && (!topLevel || !reply)
    }

    private fun matchesSender(envelope: SlackEvent, workspace: SlackWorkspace?, message: Map<*, *>?): Boolean {
        val bot = message?.get("subtype") == "bot_message" || message?.get("bot_id") != null || message?.get("bot_profile") != null
        return when {
            ignoreBots && bot -> false
            ignoreSelf || ignoreBots -> !envelope.isSelfMessage(workspace)
            else -> true
        }
    }

    private fun matchesMention(text: String?, envelope: SlackEvent, workspace: SlackWorkspace?): Boolean {
        if (!mention) return true
        val user = leadingMention.find(text.orEmpty())?.groupValues?.get(1)
        return user != null && envelope.isBotUser(user, workspace)
    }

    companion object {
        private val leadingMention = Regex("""^\s*<@([^>|]+)(?:\|[^>]*)?>""")
        private val channelTypes = mapOf(
            DirectMessage::class.java to "im", GroupMessage::class.java to "mpim",
            PublicChannel::class.java to "channel", PrivateChannel::class.java to "group",
        )
    }
}
