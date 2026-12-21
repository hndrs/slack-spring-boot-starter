package io.hndrs.slack.broker.installation

import io.hndrs.slack.broker.credentials.BotCredentials
import io.hndrs.slack.broker.store.team.Team
import java.time.Instant

sealed interface SlackWorkspace {
    val team: Team
    val credentials: BotCredentials
}

/** A bot token without a verified OAuth grant, including legacy local records. */
data class ConfiguredWorkspace(
    override val team: Team,
    override val credentials: BotCredentials,
) : SlackWorkspace

/** A complete workspace bot grant returned by Slack OAuth. */
data class Installation(
    override val team: Team,
    override val credentials: BotCredentials,
    val appId: String,
    val botUserId: String,
    val installedBy: String,
    val installedAt: Instant,
    val scopes: Set<String>,
) : SlackWorkspace {
    init {
        require(appId.isNotBlank() && botUserId.isNotBlank() && installedBy.isNotBlank()) {
            "Slack OAuth requires an app ID, bot user ID and installing user ID"
        }
    }

    companion object
}
