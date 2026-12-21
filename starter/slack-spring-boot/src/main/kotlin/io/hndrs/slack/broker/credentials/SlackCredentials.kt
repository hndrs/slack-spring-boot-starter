package io.hndrs.slack.broker.credentials

import io.hndrs.slack.broker.installation.ConfiguredWorkspace
import io.hndrs.slack.broker.installation.SlackWorkspace
import io.hndrs.slack.broker.store.installation.InstallationStore
import io.hndrs.slack.broker.store.team.Team
import java.time.Instant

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

/** Keep secrets out of generated string representations and logs. */
class BotCredentials(
    val accessToken: String,
    val refreshToken: String? = null,
    val expiresAt: Instant? = null,
) {
    init {
        if (accessToken.isBlank()) throw SlackCredentialException("Slack bot token must not be blank")
    }
}

fun interface SlackTokenProvider {
    fun resolve(teamId: String): String

    /** A token lambda needs no installation store. */
    fun resolveWorkspace(teamId: String): SlackWorkspace = ConfiguredWorkspace(Team(teamId), BotCredentials(resolve(teamId)))
}

class InstallationTokenProvider(private val store: InstallationStore) : SlackTokenProvider {
    override fun resolve(teamId: String): String = resolveWorkspace(teamId).credentials.accessToken

    override fun resolveWorkspace(teamId: String): SlackWorkspace =
        store.findByTeamId(teamId)?.takeIf { it.team.id == teamId }
            ?: throw SlackCredentialException("No Slack installation for the requested workspace")
}

internal fun SlackTokenProvider.workspace(teamId: String): SlackWorkspace {
    val workspace = resolveWorkspace(teamId)
    if (workspace.team.id != teamId) throw SlackCredentialException("Unexpected Slack workspace")
    return workspace
}

class SlackCredentialException(message: String) : RuntimeException(message)
