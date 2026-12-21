package io.hndrs.slack.broker.autoconfiguration

import com.slack.api.methods.MethodsClient
import com.slack.api.methods.request.chat.ChatDeleteRequest
import com.slack.api.methods.request.chat.ChatPostMessageRequest
import com.slack.api.methods.request.chat.ChatUpdateRequest
import com.slack.api.methods.request.reactions.ReactionsAddRequest
import io.hndrs.slack.broker.capability.SlackMessage
import io.hndrs.slack.broker.interactive.BlockActionPayload

internal data class MessageTarget(val channel: String, val timestamp: String, val threadRoot: String)

internal fun BlockActionPayload.messageTarget(): MessageTarget? {
    val isMessage = view == null && (container?.type == null || container?.type == "message")
    val unsupported = appUnfurl != null || container?.ephemeral == true || container?.appUnfurl == true
    val channelId = container?.channelId ?: channel?.id ?: message?.channel
    val timestamp = container?.messageTs ?: message?.ts
    return when {
        !isMessage || unsupported -> null
        channelId.isNullOrBlank() || timestamp.isNullOrBlank() -> null
        else -> MessageTarget(channelId, timestamp, message?.threadTs?.takeIf(String::isNotBlank) ?: timestamp)
    }
}

internal fun postMessage(client: MethodsClient, channel: String, text: String, thread: String? = null): SlackMessage {
    val request = ChatPostMessageRequest.builder().channel(channel).text(text).threadTs(thread).build()
    val response = client.chatPostMessage(request)
    check(response.isOk) { "Slack rejected chat.postMessage" }
    val channelId = checkNotNull(response.channel?.takeIf(String::isNotBlank)) { "chat.postMessage returned no channel" }
    val timestamp = checkNotNull(response.ts?.takeIf(String::isNotBlank)) { "chat.postMessage returned no timestamp" }
    return SdkSlackMessage(client, channelId, timestamp, thread ?: timestamp)
}

internal class SdkSlackMessage(
    private val client: MethodsClient,
    override val channelId: String,
    override val timestamp: String,
    private val threadRoot: String,
) : SlackMessage {
    override fun update(text: String): SlackMessage {
        val request = ChatUpdateRequest.builder().channel(channelId).ts(timestamp).text(text).build()
        check(client.chatUpdate(request).isOk) { "Slack rejected chat.update" }
        return this
    }

    override fun delete() {
        val request = ChatDeleteRequest.builder().channel(channelId).ts(timestamp).build()
        check(client.chatDelete(request).isOk) { "Slack rejected chat.delete" }
    }

    override fun react(emoji: String) {
        val request = ReactionsAddRequest.builder().channel(channelId).timestamp(timestamp).name(emoji).build()
        check(client.reactionsAdd(request).isOk) { "Slack rejected reactions.add" }
    }

    override fun replyInThread(text: String) = postMessage(client, channelId, text, threadRoot)
}
