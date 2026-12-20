package io.hndrs.slack.broker.autoconfiguration

import com.slack.api.Slack
import io.hndrs.slack.broker.credentials.OAuthCredentialsProvider
import io.hndrs.slack.broker.installation.InstallationEndpoint
import io.hndrs.slack.broker.installation.InstallationHandler
import io.hndrs.slack.broker.store.team.TeamStore
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.web.servlet.DispatcherServlet

@AutoConfiguration
@ConditionalOnBooleanProperty(prefix = "slack", name = ["enabled"], matchIfMissing = true)
@ConditionalOnClass(DispatcherServlet::class)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(prefix = "slack.oauth", name = ["enabled"], havingValue = "true")
@EnableConfigurationProperties(InstallationEndpointConfigurationProperties::class)
open class InstallationEndpointAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    open fun installationBroker(
        installationHandlers: List<InstallationHandler>,
        teamStore: TeamStore,
        slackClient: Slack,
        credentialsProvider: OAuthCredentialsProvider,
        properties: InstallationEndpointConfigurationProperties,
    ): InstallationEndpoint {
        val success = requireNotNull(properties.successRedirectUrl?.takeIf { it.isNotBlank() }) {
            "Set slack.oauth.success-redirect-url when OAuth is enabled"
        }
        val error = requireNotNull(properties.errorRedirectUrl?.takeIf { it.isNotBlank() }) {
            "Set slack.oauth.error-redirect-url when OAuth is enabled"
        }
        val credentials = credentialsProvider.credentials()

        return InstallationEndpoint(
            installationHandlers,
            teamStore,
            InstallationEndpoint.Config(
                credentials.clientId,
                credentials.clientSecret,
                success,
                error
            ),
            slackClient,
        )
    }
}
