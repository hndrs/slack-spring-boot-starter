package io.hndrs.slack.broker.autoconfiguration.credentials

import org.springframework.core.env.Environment
import org.springframework.core.env.get

/**
 * [CredentialsProvider] that fetches the Credentials from a spring application [Environment]
 */
class ApplicationEnvironmentCredentialsProvider(private val environment: Environment) : CredentialsProvider {

    override fun signingSecret(): String = environment["$APPLICATION_PROPERTY_PREFIX.signing-secret"]?.trim()
        ?: throw ApplicationCredentialsException("Missing slack.application.signing-secret")

    override fun applicationCredentials(): ApplicationCredentials {
        val clientId = environment["$APPLICATION_PROPERTY_PREFIX.client-id"]?.trim()
        val clientSecret = environment["$APPLICATION_PROPERTY_PREFIX.client-secret"]?.trim()
        val signingSecret = environment["$APPLICATION_PROPERTY_PREFIX.signing-secret"]?.trim()

        if (clientId != null && clientSecret != null && signingSecret != null) {
            return ApplicationCredentials(clientId, clientSecret, signingSecret)
        }
        throw ApplicationCredentialsException("OAuth requires slack.application.client-id, client-secret and signing-secret")
    }

    companion object {
        private const val APPLICATION_PROPERTY_PREFIX = "slack.application"
    }
}
