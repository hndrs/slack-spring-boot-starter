package io.hndrs.slack.broker.autoconfiguration

import com.slack.api.Slack
import io.hndrs.slack.broker.autoconfiguration.credentials.ApplicationCredentialsException
import io.hndrs.slack.broker.autoconfiguration.credentials.CredentialsProvider
import io.hndrs.slack.broker.autoconfiguration.credentials.SlackSigningSecret
import io.hndrs.slack.broker.installation.InstallationEndpoint
import io.hndrs.slack.broker.installation.InstallationHandler
import io.hndrs.slack.broker.store.team.TeamStore
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean

@AutoConfiguration
@EnableConfigurationProperties(InstallationEndpointConfigurationProperties::class)
open class InstallationEndpointAutoConfiguration {

    /**
     * Registers the InstallationBroker if error-redirect-url and success-redirect-url are set
     */
    @ConditionalOnProperty(
        prefix = InstallationEndpointConfigurationProperties.PREFIX,
        name = ["error-redirect-url", "success-redirect-url"]
    )
    @Bean
    open fun installationBroker(
        installationHandlers: List<InstallationHandler>,
        teamStore: TeamStore,
        slackClient: Slack,
        credentialsProvider: CredentialsProvider,
        signingSecret: SlackSigningSecret,
        properties: InstallationEndpointConfigurationProperties,
    ): InstallationEndpoint {
        val applicationCredentials = credentialsProvider.applicationCredentials()
        if (applicationCredentials.signingSecret != signingSecret.value) {
            throw ApplicationCredentialsException("OAuth credentials must belong to the app used for request verification")
        }

        return InstallationEndpoint(
            installationHandlers,
            teamStore,
            InstallationEndpoint.Config(
                applicationCredentials.clientId,
                applicationCredentials.clientSecret,
                properties.successRedirectUrl!!,
                properties.errorRedirectUrl!!
            ),
            slackClient,
        )
    }
}
