package io.hndrs.slack.broker.event

import io.hndrs.slack.broker.credentials.BotCredentials
import io.hndrs.slack.broker.event.EventHandler
import io.hndrs.slack.broker.event.EventRequest
import io.hndrs.slack.broker.event.SlackEvent as Envelope
import io.hndrs.slack.broker.event.http.EventEndpoint
import io.hndrs.slack.broker.installation.ConfiguredWorkspace
import io.hndrs.slack.broker.installation.Installation
import io.hndrs.slack.broker.installation.SlackWorkspace
import io.hndrs.slack.broker.store.event.InMemoryEventStore
import io.hndrs.slack.broker.store.team.Team
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.time.Instant
import org.springframework.http.HttpHeaders
import tools.jackson.module.kotlin.jacksonObjectMapper

class SelfMessageTest : FunSpec() {
    class Recorder : EventHandler {
        val ids = mutableListOf<String>()
        override fun onReceiveEvent(slackEvent: Envelope, headers: HttpHeaders, workspace: SlackWorkspace) {
            ids.add(slackEvent.eventId)
        }
    }

    private val team = Team("T")
    private val token = BotCredentials("token")
    private val configured = ConfiguredWorkspace(team, token)
    private val installed = Installation(team, token, "A", "Ubot", "Uadmin", Instant.EPOCH, emptySet())

    private fun message(id: String, vararg fields: Pair<String, Any>) =
        Envelope("event_callback", "", "T", "A", null, id, 1, mapOf("type" to "message") + fields)

    init {
        test("OAuth bot messages, mentions and edits are acknowledged without invoking event handlers") {
            val handler = Recorder()
            val store = InMemoryEventStore()
            val endpoint = EventEndpoint(listOf(handler), { installed }, store)
            val messages = listOf(
                message("own", "user" to "Ubot"),
                message("mention", "type" to "app_mention", "user" to "Ubot"),
                message("edit", "subtype" to "message_changed", "message" to mapOf("user" to "Ubot")),
                message("human", "user" to "Uadmin"),
                message("reaction", "type" to "reaction_added", "user" to "Ubot"),
            )
            for (event in messages) {
                endpoint.receiveEvents(event, HttpHeaders.EMPTY) shouldBe emptyMap()
                store.exists(event.eventId) shouldBe true
            }
            handler.ids shouldBe listOf("human", "reaction")
        }

        test("configured tokens use sender app IDs and bot authorizations from the matching team") {
            val handler = Recorder()
            val endpoint = EventEndpoint(listOf(handler), { configured }, InMemoryEventStore())
            val json = """{
                "type":"event_callback","token":"","team_id":"T","api_app_id":"A","event_id":"auth","event_time":1,
                "authorizations":[{"team_id":"T","user_id":"Ubot","is_bot":true,"enterprise_id":null}],
                "event":{"type":"message","user":"Ubot"}
            }"""
            val auth = jacksonObjectMapper().readValue(json, EventRequest::class.java) as Envelope
            val messages = listOf(
                auth,
                auth.copy(eventId = "human", authorizations = listOf(Envelope.Authorization("T", "Ubot", false))),
                auth.copy(eventId = "other-team", authorizations = listOf(Envelope.Authorization("T2", "Ubot", true))),
                message("app", "app_id" to "A"),
                message("profile", "bot_profile" to mapOf("app_id" to "A")),
                message("other-bot", "app_id" to "A2", "bot_id" to "B2"),
                message("unknown", "bot_id" to "B"),
                message("missing-app", "app_id" to "").copy(apiAppId = ""),
            )
            messages.forEach { endpoint.receiveEvents(it, HttpHeaders.EMPTY) }
            handler.ids shouldBe listOf("human", "other-team", "other-bot", "unknown", "missing-app")
        }

    }
}
