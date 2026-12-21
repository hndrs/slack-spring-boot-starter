package io.hndrs.slack.broker.autoconfiguration

import java.time.Duration
import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties("slack.events")
data class EventEndpointProperties(
    val enabled: Boolean = true,
    val path: String = "/events",
    val ignoreSelf: Boolean = true,
)

@ConfigurationProperties("slack.interactivity")
data class InteractiveComponentProperties(
    val enabled: Boolean = true,
    val path: String = "/interactive-components",
)

@ConfigurationProperties("slack.store.event")
data class EventStoreProperties(
    val capacity: Int = 10_000,
    val ttl: Duration = Duration.ofMinutes(DEFAULT_TTL_MINUTES),
)

private const val DEFAULT_TTL_MINUTES = 10L
