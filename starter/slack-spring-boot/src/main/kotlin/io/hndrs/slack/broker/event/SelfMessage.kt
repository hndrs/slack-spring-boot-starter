package io.hndrs.slack.broker.event

import io.hndrs.slack.broker.installation.Installation
import io.hndrs.slack.broker.installation.SlackWorkspace

/** Compare the sender with this installation using only the verified delivery and workspace. */
fun SlackEvent.isSelfMessage(workspace: SlackWorkspace?): Boolean {
    if (!isOfType("message") && !isOfType("app_mention")) return false
    val sender = if (event["subtype"] == "message_changed") event["message"] as? Map<*, *> else event
    val profile = sender?.get("bot_profile") as? Map<*, *>
    val appId = (workspace as? Installation)?.appId ?: apiAppId
    val user = sender?.get("user") as? String
    return (appId.isNotBlank() && appId == (sender?.get("app_id") ?: profile?.get("app_id"))) ||
        (!user.isNullOrBlank() && isBotUser(user, workspace))
}

/** Match the bot user from OAuth or this workspace's bot authorization. */
fun SlackEvent.isBotUser(user: String, workspace: SlackWorkspace?): Boolean =
    if (workspace is Installation) workspace.botUserId == user
    else authorizations.orEmpty().any { it.isBot && it.teamId == teamId && it.userId == user }
