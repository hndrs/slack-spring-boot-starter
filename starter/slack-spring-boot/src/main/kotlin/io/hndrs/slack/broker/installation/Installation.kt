package io.hndrs.slack.broker.installation

import io.hndrs.slack.broker.credentials.BotCredentials
import io.hndrs.slack.broker.store.team.Team
import java.time.Instant

/** One workspace bot grant. Metadata may be unavailable for configured tokens and older installations. */
data class Installation(
    val team: Team,
    val credentials: BotCredentials,
    val appId: String? = null,
    val botUserId: String? = null,
    val installedBy: String? = null,
    val installedAt: Instant? = null,
    val scopes: Set<String> = emptySet(),
) {
    companion object
}
