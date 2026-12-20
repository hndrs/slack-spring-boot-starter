package io.hndrs.slack.webhook

import com.slack.api.webhook.Payload
import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import java.net.InetSocketAddress

class SlackWebhooksTest {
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
