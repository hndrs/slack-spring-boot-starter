package io.hndrs.slack.broker.autoconfiguration

import java.net.URI
import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = InstallationEndpointConfigurationProperties.PREFIX)
data class InstallationEndpointConfigurationProperties(
    val enabled: Boolean = false,
    val installPath: String = "/slack/install",
    val path: String = "/slack/oauth/callback",
    val scopes: List<String> = emptyList(),
    /** Public HTTPS callback URL. Omit to use Slack's registered default redirect URL. */
    val redirectUri: String? = null,
    val successRedirectUrl: URI? = null,
    val errorRedirectUrl: URI? = null,
) {
    companion object {
        const val PREFIX = "slack.oauth"
    }
}
