package io.hndrs.slack.broker.autoconfiguration

import com.slack.api.model.event.AppMentionEvent
import com.slack.api.model.event.Event
import com.slack.api.model.event.MessageBotEvent
import com.slack.api.model.event.MessageChangedEvent
import com.slack.api.model.event.MessageEvent
import com.slack.api.model.view.View
import io.hndrs.slack.broker.annotation.SlackAction
import io.hndrs.slack.broker.annotation.SlackCommand
import io.hndrs.slack.broker.annotation.SlackEvent
import io.hndrs.slack.broker.annotation.SlackFilter
import io.hndrs.slack.broker.annotation.SlackViewClosed
import io.hndrs.slack.broker.annotation.SlackViewSubmission
import io.hndrs.slack.broker.capability.Reply
import io.hndrs.slack.broker.command.CommandEndpoint
import io.hndrs.slack.broker.command.SlashCommand
import io.hndrs.slack.broker.command.UnknownCommandHandler
import io.hndrs.slack.broker.credentials.BotCredentials
import io.hndrs.slack.broker.event.SlackEvent as Envelope
import io.hndrs.slack.broker.event.http.EventEndpoint
import io.hndrs.slack.broker.filter.SlackPredicate
import io.hndrs.slack.broker.installation.ConfiguredWorkspace
import io.hndrs.slack.broker.installation.SlackWorkspace
import io.hndrs.slack.broker.installation.SlackWorkspaceResolver
import io.hndrs.slack.broker.interactive.BlockActionPayload
import io.hndrs.slack.broker.interactive.views.ViewClosedPayload
import io.hndrs.slack.broker.interactive.views.ViewSubmissionPayload
import io.hndrs.slack.broker.store.event.InMemoryEventStore
import io.hndrs.slack.broker.store.team.Team
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.mockk.mockk
import io.mockk.verify
import org.springframework.beans.factory.getBean
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.http.HttpHeaders

class HandlerFiltersTest : FunSpec() {
    class Direct : SlackPredicate<MessageEvent> {
        override fun matches(payload: MessageEvent) = payload.channelType == "im"
    }

    class Human : SlackPredicate<MessageEvent> {
        override fun matches(payload: MessageEvent) = payload.botId == null
    }

    @SlackFilter(Direct::class)
    annotation class DirectMessage

    @DirectMessage
    @SlackFilter(Human::class)
    annotation class UserDM

    class Messages {
        val received = mutableListOf<String>()

        @SlackEvent("message")
        @UserDM
        fun receive(message: MessageEvent, envelope: Envelope) {
            received.add("${envelope.teamId}:${message.user}:${message.text}")
        }
    }

    class Edits {
        @SlackEvent
        fun edit(event: MessageChangedEvent) = Unit
    }

    class AllowedTeam : SlackPredicate<SlackWorkspace> {
        val checked = mutableListOf<String>()
        override fun matches(payload: SlackWorkspace): Boolean {
            checked.add(payload.team.id)
            return payload.team.id == "T"
        }
    }

    @SlackFilter(AllowedTeam::class)
    annotation class EnabledWorkspace

    class Shared {
        val calls = mutableListOf<String>()

        @SlackEvent
        @EnabledWorkspace
        fun message(event: MessageEvent, reply: Reply) { calls.add(event.text) }

        @SlackCommand("/probe")
        @EnabledWorkspace
        fun probe() { calls.add("probe") }
    }

    class MissingType {
        @SlackEvent
        fun receive(envelope: Envelope) = Unit
    }

    class AmbiguousType {
        @SlackEvent
        fun receive(message: MessageEvent, mention: AppMentionEvent) = Unit
    }

    class Settings(val channel: String)

    class Channel(private val settings: Settings) : SlackPredicate<SlashCommand> {
        var calls = 0
        override fun matches(payload: SlashCommand): Boolean {
            calls++
            return payload.channelId == settings.channel
        }
    }

    class HasText : SlackPredicate<SlashCommand> {
        override fun matches(payload: SlashCommand) = payload.text.isNotBlank()
    }

    class Commands {
        var calls = 0
        @SlackCommand("/deploy")
        @SlackFilter(Channel::class)
        @SlackFilter(HasText::class)
        fun deploy() { calls++ }
    }

    class Enabled : SlackPredicate<Any> {
        var enabled = false
        override fun matches(payload: Any) = enabled
    }

    class Interactions {
        @SlackAction("review")
        @SlackFilter(Enabled::class)
        fun action() = Unit

        @SlackViewSubmission("review")
        @SlackFilter(Enabled::class)
        fun submit() = Unit

        @SlackViewClosed("review")
        @SlackFilter(Enabled::class)
        fun close() = Unit
    }

    class BadCommand {
        @SlackCommand("/deploy")
        @DirectMessage
        fun deploy() = Unit
    }

    class AbstractEvent {
        @SlackEvent("message")
        fun receive(event: Event) = Unit
    }

    class BadEvent {
        @SlackEvent("app_mention")
        fun mention(message: MessageEvent) = Unit
    }

    class BadFilter {
        @SlackEvent("message")
        @SlackFilter(HasText::class)
        fun receive() = Unit
    }

    class ConflictingEvents {
        @SlackEvent("message")
        fun receive(edit: MessageChangedEvent, bot: MessageBotEvent) = Unit
    }

    private val context = TestApplicationContext.base()
        .withConfiguration(AutoConfigurations.of(
            BaseAutoConfiguration::class.java, SlackCredentialsAutoConfiguration::class.java,
            CommandEndpointAutoConfiguration::class.java,
        ))
        .withBean(SlackWorkspaceResolver::class.java, {
            SlackWorkspaceResolver { id -> ConfiguredWorkspace(Team(id), BotCredentials("token")) }
        })

    private fun event(vararg fields: Pair<String, String>) = Envelope(
        "event_callback", "", "T", "A", null, "E", 1,
        mapOf("type" to "message", "channel_type" to "im", "text" to "hello", "user" to "U") + fields,
    )

    init {
        test("composed predicates match the SDK event while the handler can also request its envelope") {
            context.withBean(Direct::class.java).withBean(Human::class.java).withBean(Messages::class.java).run { app ->
                val handler = app.getBean<SlackHandlerRegistry>().events.single()
                handler.supportsEvent(event("type" to "app_mention")) shouldBe false
                handler.supportsEvent(event("channel_type" to "channel")) shouldBe false
                handler.supportsEvent(event("bot_id" to "B")) shouldBe false
                handler.supportsEvent(event()) shouldBe true
                val workspace = app.getBean<SlackWorkspaceResolver>().resolve("T")
                handler.onReceiveEvent(event(), HttpHeaders.EMPTY, workspace)
                app.getBean<Messages>().received shouldBe listOf("T:U:hello")
            }
        }

        test("the same workspace predicate gates commands and inferred events after routing") {
            context.withBean(AllowedTeam::class.java).withBean(Shared::class.java)
                .withPropertyValues("slack.commands.unknown-command.enabled=false").run { app ->
                    val registry = app.getBean<SlackHandlerRegistry>()
                    registry.isRegistered("event", "message") shouldBe true
                    val events = EventEndpoint(registry.events, app.getBean<SlackWorkspaceResolver>(), InMemoryEventStore())
                    val commands = app.getBean<CommandEndpoint>()
                    val command = SlashCommand("", "T", "", "C", "", "U", "", "/probe", "", "", "", null, null, "")
                    commands.receiveCommand(command.copy(command = "/unrelated"), HttpHeaders.EMPTY)
                    events.receiveEvents(event("type" to "app_mention").copy(eventId = "other"), HttpHeaders.EMPTY)
                    for (id in listOf("T", "T2")) {
                        events.receiveEvents(event().copy(teamId = id, eventId = id), HttpHeaders.EMPTY)
                        commands.receiveCommand(command.copy(teamId = id), HttpHeaders.EMPTY)
                    }
                    app.getBean<Shared>().calls shouldBe listOf("hello", "probe")
                    app.getBean<AllowedTeam>().checked shouldBe listOf("T", "T", "T2", "T2")
                }
        }

        test("inference requires an unambiguous SDK event parameter") {
            context.withBean(MissingType::class.java).run { it.startupFailure?.message shouldContain "single SDK event" }
            context.withBean(AmbiguousType::class.java).run { it.startupFailure?.message shouldContain "single SDK event" }
        }

        test("SDK message subtypes narrow the mapping") {
            context.withBean(Edits::class.java).run { app ->
                val handler = app.getBean<SlackHandlerRegistry>().events.single()
                handler.supportsEvent(event()) shouldBe false
                handler.supportsEvent(event("subtype" to "message_changed")) shouldBe true
            }
        }

        test("repeatable predicates use injected settings and preserve unknown command fallback") {
            val fallback = mockk<UnknownCommandHandler>(relaxed = true)
            context.withBean(Commands::class.java).withBean(Channel::class.java).withBean(HasText::class.java)
                .withBean(Settings::class.java, { Settings("C") })
                .withBean(UnknownCommandHandler::class.java, { fallback }).run { app ->
                    val endpoint = app.getBean<CommandEndpoint>()
                    val cmd = SlashCommand("", "T", "", "C", "", "U", "", "/deploy", "go", "", "", null, null, "")
                    endpoint.receiveCommand(cmd.copy(command = "/other"), HttpHeaders.EMPTY)
                    app.getBean<Channel>().calls shouldBe 0
                    endpoint.receiveCommand(cmd.copy(channelId = "other"), HttpHeaders.EMPTY)
                    endpoint.receiveCommand(cmd.copy(text = ""), HttpHeaders.EMPTY)
                    endpoint.receiveCommand(cmd, HttpHeaders.EMPTY)
                    app.getBean<Commands>().calls shouldBe 1
                    verify(exactly = 3) { fallback.onUnknownCommand(any(), any(), any()) }
                }
        }

        test("actions, submissions and closes evaluate the predicate on each delivery") {
            context.withBean(Interactions::class.java).withBean(Enabled::class.java).run { app ->
                val registry = app.getBean<SlackHandlerRegistry>()
                val action = BlockActionPayload(team = BlockActionPayload.Team("T"),
                    actions = listOf(BlockActionPayload.Action(actionId = "review")))
                val team = ViewClosedPayload.Team("T")
                val user = ViewClosedPayload.User("U")
                val view = View.builder().callbackId("review").build()
                for (enabled in listOf(false, true)) {
                    app.getBean<Enabled>().enabled = enabled
                    registry.actions.single().supports(action) shouldBe enabled
                    registry.submissions.single().supports(ViewSubmissionPayload(team, user, view, null)) shouldBe enabled
                    registry.closed.single().supports(ViewClosedPayload(team = team, user = user, view = view)) shouldBe enabled
                }
            }
        }

        test("invalid filter beans and incompatible event signatures fail at startup") {
            context.withBean(Messages::class.java).run { it.startupFailure?.message shouldContain "No qualifying bean" }
            context.withBean(BadCommand::class.java).withBean(Direct::class.java).run {
                it.startupFailure?.message shouldContain "MessageEvent"
            }
            context.withBean(AbstractEvent::class.java).run {
                it.startupFailure?.message shouldContain "concrete SDK event"
            }
            context.withBean(BadEvent::class.java).run { it.startupFailure?.message shouldContain "MessageEvent" }
            context.withBean(BadFilter::class.java).run { it.startupFailure?.message shouldContain "SlashCommand" }
            context.withBean(ConflictingEvents::class.java).run {
                it.startupFailure?.message shouldContain "Conflicting SDK event subtypes"
            }
        }
    }
}
