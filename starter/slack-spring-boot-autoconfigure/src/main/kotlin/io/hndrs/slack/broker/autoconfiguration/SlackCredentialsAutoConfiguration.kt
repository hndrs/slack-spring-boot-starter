package io.hndrs.slack.broker.autoconfiguration

import io.hndrs.slack.broker.autoconfiguration.credentials.SlackSigningSecret
import io.hndrs.slack.broker.credentials.OAuthCredentials
import io.hndrs.slack.broker.credentials.OAuthCredentialsProvider
import io.hndrs.slack.broker.credentials.SigningSecretProvider
import io.hndrs.slack.broker.credentials.SlackTokenProvider
import io.hndrs.slack.broker.credentials.TeamStoreTokenProvider
import io.hndrs.slack.broker.store.team.TeamStore
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Lazy
import org.springframework.core.env.Environment

@AutoConfiguration
class SlackCredentialsAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean
    fun signingSecretProvider(environment: Environment) = SigningSecretProvider {
        environment.slackProperty("signing-secret", "SLACK_APP_SIGNING_SECRET")
    }

    @Bean
    fun slackSigningSecret(provider: SigningSecretProvider) = SlackSigningSecret(provider)

    @Bean
    @ConditionalOnMissingBean
    fun oauthCredentialsProvider(environment: Environment) = OAuthCredentialsProvider {
        OAuthCredentials(
            environment.slackProperty("client-id", "SLACK_APP_CLIENT_ID"),
            environment.slackProperty("client-secret", "SLACK_APP_CLIENT_SECRET"),
        )
    }

    @Bean
    @ConditionalOnMissingBean
    fun slackTokenProvider(@Lazy teams: TeamStore): SlackTokenProvider = TeamStoreTokenProvider(teams)

    private fun Environment.slackProperty(name: String, variable: String): String =
        (getProperty("slack.application.$name") ?: getProperty(variable)).orEmpty().trim()
}
