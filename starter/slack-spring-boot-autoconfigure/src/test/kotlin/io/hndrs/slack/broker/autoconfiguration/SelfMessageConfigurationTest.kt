package io.hndrs.slack.broker.autoconfiguration

import io.hndrs.slack.broker.annotation.SlackEvent
import io.hndrs.slack.broker.credentials.BotCredentials
import io.hndrs.slack.broker.event.SlackEvent as Envelope
import io.hndrs.slack.broker.event.http.EventEndpoint
import io.hndrs.slack.broker.installation.ConfiguredWorkspace
import io.hndrs.slack.broker.installation.SlackWorkspaceResolver
import io.hndrs.slack.broker.store.event.InMemoryEventStore
import io.hndrs.slack.broker.store.team.Team
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.getBean
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.http.HttpHeaders

class SelfMessageConfigurationTest : FunSpec() {
    class Annotated {
        var calls = 0

        @SlackEvent("message")
        fun receive() { calls++ }
    }

    private val team = Team("T")
    private val token = BotCredentials("token")
    private val configured = ConfiguredWorkspace(team, token)

    private fun message(id: String, vararg fields: Pair<String, Any>) =
        Envelope("event_callback", "", "T", "A", null, id, 1, mapOf("type" to "message") + fields)

    init {
        test("the Spring property opts annotated handlers into self messages") {
            val context = TestApplicationContext.base()
                .withConfiguration(AutoConfigurations.of(
                    BaseAutoConfiguration::class.java, SlackCredentialsAutoConfiguration::class.java,
                    EventEndpointAutoConfiguration::class.java,
                ))
                .withBean(InMemoryEventStore::class.java)
                .withBean(SlackWorkspaceResolver::class.java, { SlackWorkspaceResolver { configured } })
                .withBean(Annotated::class.java)
            for (ignore in listOf(true, false)) {
                val runner = if (ignore) context else context.withPropertyValues("slack.events.ignore-self=false")
                runner.run { app ->
                    app.getBean<EventEndpoint>().receiveEvents(message("own", "app_id" to "A"), HttpHeaders.EMPTY)
                    app.getBean<Annotated>().calls shouldBe if (ignore) 0 else 1
                }
            }
        }
    }
}
