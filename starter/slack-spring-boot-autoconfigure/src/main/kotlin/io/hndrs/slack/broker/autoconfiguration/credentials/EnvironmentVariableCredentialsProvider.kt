package io.hndrs.slack.broker.autoconfiguration.credentials

/**
 * [CredentialsProvider] that fetches the Credentials from the environment variables
 */
class EnvironmentVariableCredentialsProvider(private val variables: Map<String, String> = System.getenv()) : CredentialsProvider {

    override fun signingSecret(): String = variables[SLACK_APP_SIGNING_SECRET_VAR]?.trim()
        ?: throw ApplicationCredentialsException("Missing SLACK_APP_SIGNING_SECRET")

    override fun applicationCredentials(): ApplicationCredentials {
        val clientId = variables[SLACK_APP_CLIENT_ID_VAR]
        val clientSecret = variables[SLACK_APP_CLIENT_SECRET_VAR]
        val signingSecret = variables[SLACK_APP_SIGNING_SECRET_VAR]

        if (clientId != null && clientSecret != null && signingSecret != null) {
            return ApplicationCredentials(clientId, clientSecret, signingSecret)
        }
        throw ApplicationCredentialsException(
            "Unable to load credentials: not all environment variables have been set"
        )
    }

    companion object {
        private const val SLACK_APP_CLIENT_ID_VAR = "SLACK_APP_CLIENT_ID"
        private const val SLACK_APP_CLIENT_SECRET_VAR = "SLACK_APP_CLIENT_SECRET"
        private const val SLACK_APP_SIGNING_SECRET_VAR = "SLACK_APP_SIGNING_SECRET"
    }
}
