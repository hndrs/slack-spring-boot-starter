package io.hndrs.slack.broker.credentials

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

class SlackCredentialException(message: String) : RuntimeException(message)
