package io.hndrs.slack.broker.autoconfiguration.credentials

import java.io.File
import java.util.Properties

/**
 * [CredentialsProvider] that fetches the Credentials from a file
 */
class CredentialsFileCredentialsProvider : CredentialsProvider {

    override fun signingSecret(): String = readProperties().getProperty(SLACK_APP_SIGNING_SECRET_VAR)?.trim()
        ?: throw ApplicationCredentialsException("No signing secret in ~/.slack/credentials")

    override fun applicationCredentials(): ApplicationCredentials {
        val properties = readProperties()
        return ApplicationCredentials(
            properties.getProperty(SLACK_APP_CLIENT_ID_VAR).orEmpty().trim(),
            properties.getProperty(SLACK_APP_CLIENT_SECRET_VAR).orEmpty().trim(),
            properties.getProperty(SLACK_APP_SIGNING_SECRET_VAR).orEmpty().trim(),
        )
    }

    private fun readProperties(): Properties {
        val file = File(profileDirectory(), CREDENTIALS_PROFILE_FILE_NAME)
        if (!file.isFile) throw ApplicationCredentialsException("No Slack credentials file")
        return Properties().apply { file.inputStream().use { load(it) } }
    }

    companion object {

        private const val CREDENTIALS_PROFILE_FILE_NAME = "credentials"
        const val SLACK_APP_CLIENT_ID_VAR = "slack_app_client_id"
        const val SLACK_APP_CLIENT_SECRET_VAR = "slack_app_client_secret"
        const val SLACK_APP_SIGNING_SECRET_VAR = "slack_app_signing_secret"

        private fun profileDirectory(): File = File(homeDirectory(), ".slack")

        private fun homeDirectory(): String = System.getProperty("user.home")
            ?: throw ApplicationCredentialsException(
                "Unable to load credentials:'user.home' System property is not set."
            )
    }
}
