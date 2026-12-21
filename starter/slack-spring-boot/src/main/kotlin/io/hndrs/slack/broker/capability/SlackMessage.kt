package io.hndrs.slack.broker.capability

/** A posted message or the source of a message action. Operations use the workspace bot. */
interface SlackMessage {
    val channelId: String
    val timestamp: String

    /** Replace the text and return this message. */
    fun update(text: String): SlackMessage
    fun delete()
    fun react(emoji: String)

    /** Post a new message in the original thread, including when called on a thread reply. */
    fun replyInThread(text: String): SlackMessage
}
