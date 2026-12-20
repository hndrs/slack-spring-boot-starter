package io.hndrs.slack.broker.autoconfiguration.credentials

import io.hndrs.slack.broker.credentials.SigningSecretProvider
import io.hndrs.slack.broker.credentials.SlackCredentialException

/** All MVC resolvers share one secret. A non-web context never needs to resolve it. */
class SlackSigningSecret(provider: SigningSecretProvider) {
    val value: String by lazy {
        provider.signingSecret().takeIf { it.isNotBlank() }
            ?: throw SlackCredentialException("Slack signing secret must not be blank")
    }
}
