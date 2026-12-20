package io.hndrs.slack.webhook

import com.slack.api.Slack
import com.slack.api.webhook.Payload
import com.slack.api.webhook.WebhookResponse
import com.sun.net.httpserver.HttpServer
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import java.io.IOException
import java.net.InetSocketAddress

class SlackWebhooksTest {
    @Test
    fun globalSwitchDisablesWebhooks() {
        ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(SlackWebhookAutoConfiguration::class.java))
            .withPropertyValues("slack.enabled=false")
            .run { assertTrue(it.getBeansOfType(SlackWebhooks::class.java).isEmpty()) }
    }

    @Test
    fun responseUrlsDeliverTheOriginalPayloadOnlyToSlack() {
        val client = mockk<Slack>()
        val hooks = SlackWebhooks(client, emptyMap())
        val payload = Payload.builder().text("Done").build()
        for (host in listOf("hooks.slack.com", "hooks.slack-gov.com")) {
            val url = "https://$host/actions/T/A/key"
            every { client.send(url, payload) } returns WebhookResponse.builder().code(200).build()
            assertEquals(200, hooks.respond(url, payload).code)
            verify(exactly = 1) { client.send(url, payload) }
        }
    }

    @Test
    fun invalidResponseUrlsAreRejectedBeforeDelivery() {
        val client = mockk<Slack>()
        val hooks = SlackWebhooks(client, emptyMap())
        val payload = Payload.builder().text("Done").build()
        for (url in listOf(
            "malformed URL",
            "http://hooks.slack.com/actions/key",
            "https://hooks.slack.com.example.org/actions/key",
            "https://user@hooks.slack.com/actions/key",
            "https://hooks.slack.com:8443/actions/key",
            "https://hooks.slack.com/services/key",
        )) {
            assertThrows(IllegalArgumentException::class.java) { hooks.respond(url, payload) }
        }
        verify(exactly = 0) { client.send(any<String>(), any<Payload>()) }
    }

    @Test
    fun transportErrorsDoNotExposeSecretUrls() {
        val url = "https://hooks.slack.com/services/secret"
        val client = mockk<Slack>()
        every { client.send(url, any<Payload>()) } throws IOException("Connection failed for $url")
        val hooks = SlackWebhooks(client, mapOf("alerts" to url))
        val error = assertThrows(WebhookDeliveryException::class.java) { hooks.send("alerts", "hello") }
        assertEquals(null, error.status)
        assertFalse(error.stackTraceToString().contains(url))
    }

    @Test
    fun standaloneDelivery() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        var body = ""
        server.createContext("/") { exchange ->
            body = exchange.requestBody.bufferedReader().readText()
            exchange.sendResponseHeaders(if (exchange.requestURI.path == "/ok") 200 else 403, -1)
            exchange.close()
        }
        server.start()
        try {
            val url = "http://127.0.0.1:${server.address.port}"
            ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(SlackWebhookAutoConfiguration::class.java))
                .withPropertyValues("slack.webhooks.alerts.url=$url/ok", "slack.webhooks.bad.url=$url/secret")
                .run {
                    val hooks = it.getBean(SlackWebhooks::class.java)
                    assertEquals(200, hooks.send("alerts", "hello").code)
                    assertTrue(body.contains("hello"))
                    val failure = assertThrows(WebhookDeliveryException::class.java) { hooks.send("bad", "hello") }
                    assertEquals(403, failure.status)
                    assertFalse(failure.message!!.contains("secret"))
                    assertThrows(IllegalArgumentException::class.java) { hooks.send("missing", "hello") }
                    assertThrows(IllegalArgumentException::class.java) { hooks.respond(url, Payload.builder().build()) }
                }
        } finally {
            server.stop(0)
        }
    }
}
