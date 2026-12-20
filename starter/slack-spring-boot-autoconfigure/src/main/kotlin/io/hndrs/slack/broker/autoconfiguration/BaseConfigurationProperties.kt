package io.hndrs.slack.broker.autoconfiguration

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties("slack")
data class BaseConfigurationProperties(
    val enabled: Boolean = true,
    val logging: Logging = Logging(),
) {
    data class Logging(
        val enabled: Boolean = true,
    )
}
