package io.hndrs.slack.webhook

import com.slack.api.Slack
import com.slack.api.webhook.Payload
import com.slack.api.webhook.WebhookResponse
import org.springframework.beans.factory.ObjectProvider
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import java.io.IOException
import java.net.URI

@ConfigurationProperties("slack")
class WebhookProperties(val webhooks: Map<String, Destination> = emptyMap()) {
    class Destination(val url: String)
}

@AutoConfiguration
@ConditionalOnBooleanProperty(prefix = "slack", name = ["enabled"], matchIfMissing = true)
@EnableConfigurationProperties(WebhookProperties::class)
class SlackWebhookAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean
    fun slackWebhooks(properties: WebhookProperties, client: ObjectProvider<Slack>) =
        SlackWebhooks(client.getIfAvailable { Slack.getInstance() }, properties.webhooks.mapValues { it.value.url })
}

class WebhookDeliveryException(val status: Int?) :
    RuntimeException("Slack webhook delivery failed" + (status?.let { " (HTTP $it)" } ?: ""))

class SlackWebhooks(private val slack: Slack, private val destinations: Map<String, String>) {
    private companion object {
        const val HTTPS_PORT = 443
        val SUCCESS = 200..299
    }

    fun send(name: String, text: String) = send(name, Payload.builder().text(text).build())

    fun send(name: String, payload: Payload): WebhookResponse =
        deliver(requireNotNull(destinations[name]) { "Unknown webhook: $name" }, payload)

    /** Only pass response URLs from verified Slack requests. */
    fun respond(responseUrl: String, payload: Payload): WebhookResponse {
        val uri = runCatching { URI(responseUrl) }.getOrNull()
        require(uri != null && uri.scheme == "https" && uri.host in setOf("hooks.slack.com", "hooks.slack-gov.com") &&
            uri.userInfo == null && uri.port in setOf(-1, HTTPS_PORT) && uri.path.startsWith("/actions/")) {
            "Invalid Slack response URL"
        }
        return deliver(responseUrl, payload)
    }

    private fun deliver(url: String, payload: Payload): WebhookResponse {
        val response = try {
            slack.send(url, payload)
        } catch (_: IOException) {
            // HTTP client exceptions can contain the secret webhook URL.
            throw WebhookDeliveryException(null)
        }
        if (response.code !in SUCCESS) throw WebhookDeliveryException(response.code)
        return response
    }
}
