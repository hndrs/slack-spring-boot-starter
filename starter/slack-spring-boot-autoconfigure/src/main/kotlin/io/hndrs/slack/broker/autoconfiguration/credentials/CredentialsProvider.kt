package io.hndrs.slack.broker.autoconfiguration.credentials

/**
 * Provider interface for slack credentials
 */
interface CredentialsProvider {
    /** MVC requests need only the signing secret. Existing custom providers can supply the full set. */
    fun signingSecret(): String = applicationCredentials().signingSecret

    /**
     * Holds credentials for the Application
     *
     * @return [ApplicationCredentials]
     */
    @Throws(ApplicationCredentialsException::class)
    fun applicationCredentials(): ApplicationCredentials
}

/**
 * Checks if registered [CredentialsProvider]s contain the credentials and returns them
 * @property credentialsProviders a list of [CredentialsProvider]s that will be checked
 */
abstract class CredentialsProviderChain(private val credentialsProviders: List<CredentialsProvider>) :
    CredentialsProvider {

    override fun signingSecret(): String = resolve { it.signingSecret() }

    override fun applicationCredentials(): ApplicationCredentials = resolve { it.applicationCredentials() }

    private fun <T> resolve(read: (CredentialsProvider) -> T): T {
        val exceptions = mutableListOf<String>()
        credentialsProviders.forEach { provider ->
            try {
                return read(provider)
            } catch (e: ApplicationCredentialsException) {
                e.message?.let { exceptions.add(it) }
            }
        }

        throw ApplicationCredentialsException(exceptions.joinToString(separator = "\n"))
    }
}

/**
 * Data class that holds the slack-credentials
 */
data class ApplicationCredentials(val clientId: String, val clientSecret: String, val signingSecret: String) {
    init {
        if (clientId.isBlank() || clientSecret.isBlank() || signingSecret.isBlank()) {
            throw ApplicationCredentialsException("Slack OAuth requires a nonblank client ID, client secret and signing secret")
        }
    }

    override fun toString() = "ApplicationCredentials([redacted])"
}

/** Resolve once when MVC initializes its argument resolvers, without requiring OAuth for inbound requests. */
class SlackSigningSecret(provider: CredentialsProvider) {
    val value: String by lazy {
        provider.signingSecret().takeIf { it.isNotBlank() }
            ?: throw ApplicationCredentialsException("Slack signing secret must not be blank")
    }
}

/**
 * Exception that is thrown when an error occurs while retrieving the credentials
 */
class ApplicationCredentialsException(message: String) : RuntimeException(message)
