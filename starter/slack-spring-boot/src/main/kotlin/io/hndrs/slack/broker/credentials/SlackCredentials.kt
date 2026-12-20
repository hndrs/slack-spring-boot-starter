package io.hndrs.slack.broker.credentials

import io.hndrs.slack.broker.store.team.Team
import io.hndrs.slack.broker.store.team.TeamStore

/** Used only to verify signed requests from Slack. */
fun interface SigningSecretProvider {
    fun signingSecret(): String
}

/** Used only for the OAuth authorization code exchange. */
fun interface OAuthCredentialsProvider {
    fun credentials(): OAuthCredentials
}

class OAuthCredentials(val clientId: String, val clientSecret: String) {
    init {
        if (clientId.isBlank() || clientSecret.isBlank()) {
            throw SlackCredentialException("Slack OAuth requires a nonblank client ID and client secret")
        }
    }
}

/** Resolve the current bot token for the verified workspace on each delivery. */
fun interface SlackTokenProvider {
    fun resolve(teamId: String): String

    /** Store-backed providers can also supply workspace metadata in the same lookup. */
    fun resolveTeam(teamId: String): Team = Team(teamId, null, resolve(teamId))
}

class TeamStoreTokenProvider(private val teams: TeamStore) : SlackTokenProvider {
    override fun resolve(teamId: String): String = resolveTeam(teamId).accessToken
    override fun resolveTeam(teamId: String): Team = teams.findById(teamId)
}

internal fun SlackTokenProvider.workspace(teamId: String): Team {
    val team = resolveTeam(teamId)
    if (team.teamId != teamId || team.accessToken.isBlank()) {
        throw SlackCredentialException("No valid Slack token for the requested workspace")
    }
    return team
}

class SlackCredentialException(message: String) : RuntimeException(message)
