package io.hndrs.slack.sample

import io.hndrs.slack.broker.annotation.SlackAction
import io.hndrs.slack.broker.annotation.SlackCommand
import io.hndrs.slack.broker.annotation.SlackEvent
import io.hndrs.slack.broker.annotation.SlackViewClosed
import io.hndrs.slack.broker.annotation.SlackViewSubmission
import io.hndrs.slack.broker.command.SlashCommand
import io.hndrs.slack.broker.credentials.BotCredentials
import io.hndrs.slack.broker.installation.Installation
import io.hndrs.slack.broker.store.installation.InstallationStore
import io.hndrs.slack.broker.store.team.Team
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Instant
import java.util.HexFormat
import java.util.concurrent.ConcurrentLinkedQueue
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.context.annotation.Import

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["slack.store.installation.type=memory", "slack.application.signing-secret=sample-secret",
        "slack.application.client-id=test", "slack.application.client-secret=test", "debug=false", "spring.main.lazy-initialization=true"],
)
@Import(SampleApplicationTests.Handlers::class)
class SampleApplicationTests {
    @LocalServerPort private var port = 0
    @Autowired private lateinit var teams: InstallationStore
    @Autowired private lateinit var handlers: Handlers

    @Test
    fun failedDeliveryCanBeRetriedUntilItSucceeds() {
        val event = """
            {"type":"event_callback","team_id":"retry","api_app_id":"A","token":"t",
             "event_id":"retry-id","event_time":1,"event":{"type":"retry_test"}}
        """.trimIndent()
        assertEquals(401, post("events", event, signed = false))
        assertEquals(503, post("events", event))
        teams.save(Installation(Team("retry", null), BotCredentials("token"), "A1", "B1", "U1", Instant.EPOCH, emptySet()))
        assertEquals(503, post("events", event))
        repeat(2) { assertEquals(200, post("events", event)) }
        assertEquals(2, handlers.attempts.get())
    }


    class Handlers {
        val calls = ConcurrentLinkedQueue<String>()
        val attempts = java.util.concurrent.atomic.AtomicInteger()

        @SlackEvent("retry_test")
        fun failOnce() {
            check(attempts.incrementAndGet() > 1)
        }

        @SlackCommand("/probe") fun probe(command: SlashCommand) { calls.add(command.text) }
        @SlackAction("button") fun button() { calls.add("button") }
        @SlackViewClosed("modal") fun closed() { calls.add("closed") }
        @SlackViewSubmission("modal") fun submitted() { calls.add("submitted") }
        @SlackEvent("app_mention") fun mention() { calls.add("mention") }
    }

    @Test
    fun signedRequestsReachOnlyMatchingHandlers() {
        teams.save(Installation(Team("T", null), BotCredentials("token"), "A1", "B1", "U1", Instant.EPOCH, emptySet()))
        val command = "token=t&team_id=T&team_domain=d&channel_id=C&channel_name=c&user_id=U&user_name=u" +
            "&command=%2Fprobe&text=a%2Ab+%2B&response_url=url&trigger_id=i&api_app_id=A"
        assertEquals(200, post("commands", command))
        val event = """{"type":"event_callback","team_id":"T","api_app_id":"A","token":"t","event_id":"E","event_time":1,"event":{"type":"app_mention"}}"""
        repeat(2) { assertEquals(200, post("events", event)) }
        for (type in listOf("block_actions", "view_closed", "view_submission")) {
            val payload = """{"type":"$type","team":{"id":"T"},"user":{"id":"U"},"actions":[{"action_id":"button"}],"view":{"callback_id":"modal"}}"""
            val form = "payload=" + URLEncoder.encode(payload, Charsets.UTF_8)
            assertEquals(401, post("interactive-components", form, signed = false))
            assertEquals(200, post("interactive-components", form))
        }
        assertEquals(listOf("a*b +", "mention", "button", "closed", "submitted"), handlers.calls.toList())
    }

    private fun post(path: String, body: String, signed: Boolean = true): Int {
        val timestamp = Instant.now().epochSecond
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec("sample-secret".toByteArray(), "HmacSHA256"))
        val signature = HexFormat.of().formatHex(mac.doFinal("v0:$timestamp:$body".toByteArray()))
        val request = HttpRequest.newBuilder(URI("http://127.0.0.1:$port/$path"))
            .header("Content-Type", if (path == "events") "application/json" else "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(body))
        if (signed) request.header("X-Slack-Signature", "v0=$signature").header("X-Slack-Request-Timestamp", "$timestamp")
        return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.discarding()).statusCode()
    }
}
