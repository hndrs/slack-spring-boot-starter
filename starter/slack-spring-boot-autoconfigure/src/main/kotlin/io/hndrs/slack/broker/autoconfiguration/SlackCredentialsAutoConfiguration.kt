package io.hndrs.slack.broker.autoconfiguration

import io.hndrs.slack.broker.autoconfiguration.credentials.SlackSigningSecret
import io.hndrs.slack.broker.credentials.InstallationTokenProvider
import io.hndrs.slack.broker.credentials.OAuthCredentials
import io.hndrs.slack.broker.credentials.OAuthCredentialsProvider
import io.hndrs.slack.broker.credentials.SigningSecretProvider
import io.hndrs.slack.broker.credentials.SlackCredentialException
import io.hndrs.slack.broker.credentials.SlackTokenProvider
import io.hndrs.slack.broker.store.installation.InstallationStore
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Lazy

@ConfigurationProperties("slack.application")
class SlackApplicationProperties {
    var signingSecret: String? = null
    var clientId: String? = null
    var clientSecret: String? = null
    var teamId: String? = null
    var botToken: String? = null
}

@AutoConfiguration
@ConditionalOnBooleanProperty(prefix = "slack", name = ["enabled"], matchIfMissing = true)
@EnableConfigurationProperties(SlackApplicationProperties::class)
class SlackCredentialsAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean
    fun signingSecretProvider(properties: SlackApplicationProperties) = SigningSecretProvider {
        properties.signingSecret.orEmpty().trim()
    }

    @Bean
    fun slackSigningSecret(provider: SigningSecretProvider) = SlackSigningSecret(provider)

    @Bean
    @ConditionalOnMissingBean
    fun oauthCredentialsProvider(properties: SlackApplicationProperties) = OAuthCredentialsProvider {
        OAuthCredentials(
            properties.clientId.orEmpty().trim(),
            properties.clientSecret.orEmpty().trim(),
        )
    }

    @Bean
    @ConditionalOnMissingBean
    fun slackTokenProvider(properties: SlackApplicationProperties, @Lazy installations: InstallationStore): SlackTokenProvider {
        val teamId = properties.teamId?.trim()
        val token = properties.botToken?.trim()
        if (teamId == null && token == null) return InstallationTokenProvider(installations)
        if (teamId.isNullOrEmpty() || token.isNullOrEmpty()) {
            throw SlackCredentialException("Set both slack.application.team-id and slack.application.bot-token")
        }
        return SlackTokenProvider { requestedTeam ->
            if (requestedTeam != teamId) throw SlackCredentialException("Unexpected Slack workspace")
            token
        }
    }
}
