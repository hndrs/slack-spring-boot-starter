package io.hndrs.slack.broker.autoconfiguration

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties("slack")
data class BaseConfigurationProperties(
    val enabled: Boolean = true,
    val observability: Observability = Observability(),
    val logging: Logging = Logging(),
) {
    data class Observability(
        val enabled: Boolean = true,
        val includeIdentifiers: Boolean = false,
    )

    data class Logging(
        val enabled: Boolean = true,
    )
}
