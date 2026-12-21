package io.hndrs.slack.broker.autoconfiguration

import com.slack.api.model.event.MessageEvent
import com.slack.api.model.view.View
import io.hndrs.slack.broker.annotation.DirectMention
import io.hndrs.slack.broker.annotation.DirectMessage
import io.hndrs.slack.broker.annotation.FromMessage
import io.hndrs.slack.broker.annotation.FromModal
import io.hndrs.slack.broker.annotation.GroupMessage
import io.hndrs.slack.broker.annotation.IgnoreBots
import io.hndrs.slack.broker.annotation.IgnoreSelf
import io.hndrs.slack.broker.annotation.InThread
import io.hndrs.slack.broker.annotation.Matches
import io.hndrs.slack.broker.annotation.PrivateChannel
import io.hndrs.slack.broker.annotation.PublicChannel
import io.hndrs.slack.broker.annotation.SlackAction
import io.hndrs.slack.broker.annotation.SlackCommand
import io.hndrs.slack.broker.annotation.SlackEvent
import io.hndrs.slack.broker.annotation.TopLevel
import io.hndrs.slack.broker.capability.SlackMessage
import io.hndrs.slack.broker.capability.UpdateModal
import io.hndrs.slack.broker.command.SlashCommand
import io.hndrs.slack.broker.credentials.BotCredentials
import io.hndrs.slack.broker.event.SlackEvent as Envelope
import io.hndrs.slack.broker.event.http.EventEndpoint
import io.hndrs.slack.broker.installation.ConfiguredWorkspace
import io.hndrs.slack.broker.installation.Installation
import io.hndrs.slack.broker.installation.SlackWorkspaceResolver
import io.hndrs.slack.broker.interactive.BlockActionPayload
import io.hndrs.slack.broker.store.event.InMemoryEventStore
import io.hndrs.slack.broker.store.team.Team
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.time.Instant
import org.springframework.beans.factory.getBean
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.http.HttpHeaders

class BuiltInFiltersTest : FunSpec() {
    @DirectMessage
    @IgnoreBots
    @TopLevel
    annotation class IncomingDM

    class Conversations {
        @SlackEvent @IncomingDM @Matches("hello.*")
        fun dm(event: MessageEvent) = Unit

        @SlackEvent("message") @GroupMessage
        fun group() = Unit

        @SlackEvent("message") @PublicChannel
        fun publicChannel() = Unit

        @SlackEvent("message") @PrivateChannel
        fun privateChannel() = Unit
    }

    class Threads {
        @SlackEvent("message") @TopLevel
        fun parent() = Unit

        @SlackEvent("message") @InThread
        fun reply() = Unit
    }

    class Mentions {
        @SlackEvent("app_mention") @DirectMention
        fun mention() = Unit
    }

    class Senders {
        val calls = mutableListOf<String>()

        @SlackEvent("message") @IgnoreSelf
        fun other(event: Envelope) { calls.add(event.eventId) }
    }

    class Actions {
        @SlackAction("review") @FromModal("deploy")
        fun deploy() = Unit

        @SlackAction("review") @FromModal
        fun modal() = Unit

        @SlackAction("review") @FromMessage
        fun message() = Unit
    }

    class Commands {
        @SlackCommand("/deploy") @Matches("staging|production")
        fun deploy() = Unit
    }

    class BadChannel {
        @SlackEvent("message") @DirectMessage @PublicChannel
        fun receive() = Unit
    }

    class BadThread {
        @SlackEvent("message") @TopLevel @InThread
        fun receive() = Unit
    }

    class BadEvent {
        @SlackEvent("reaction_added") @IgnoreBots
        fun receive() = Unit
    }

    class BadAction {
        @SlackAction("x") @FromMessage @FromModal
        fun receive() = Unit
    }

    class BadSurface {
        @SlackCommand("/x") @FromModal
        fun receive() = Unit
    }

    class ModalMessage {
        @SlackAction("review") @FromModal
        fun receive(message: SlackMessage) = Unit
    }

    class MessageModal {
        @SlackAction("review") @FromMessage
        fun receive(update: UpdateModal) = Unit
    }

    class BadPattern {
        @SlackAction("x") @Matches("yes")
        fun receive() = Unit
    }

    class BrokenRegex {
        @SlackEvent("message") @Matches("[")
        fun receive() = Unit
    }

    private val context = TestApplicationContext.base()
        .withConfiguration(AutoConfigurations.of(BaseAutoConfiguration::class.java))
    private val team = Team("T")
    private val token = BotCredentials("token")
    private val oauth = Installation(team, token, "A", "Ubot", "Uadmin", Instant.EPOCH, emptySet())

    private fun event(vararg fields: Pair<String, Any>) =
        Envelope("event_callback", "", "T", "A", null, "E", 1, mapOf("type" to "message", "ts" to "2") + fields)

    private fun Iterable<*>.names() = map { (it as NamedSlackHandler).observationName.substringAfterLast('.') }.toSet()

    init {
        test("composed DM filters reject replies, bot posts and nonmatching text") {
            context.withBean(Conversations::class.java).run { app ->
                val handlers = app.getBean<SlackHandlerRegistry>().events
                fun matching(vararg fields: Pair<String, Any>) = handlers.filter {
                    it.supportsEvent(event("channel_type" to "im", "text" to "hello there", *fields), oauth)
                }.names()
                matching() shouldBe setOf("dm")
                matching("channel_type" to "mpim") shouldBe setOf("group")
                matching("channel_type" to "channel") shouldBe setOf("publicChannel")
                matching("channel_type" to "group") shouldBe setOf("privateChannel")
                matching("channel_type" to "unknown") shouldBe emptySet()
                matching("thread_ts" to "1") shouldBe emptySet()
                matching("text" to "say hello") shouldBe emptySet()
                matching("user" to "Ubot") shouldBe emptySet()
                matching("bot_id" to "B") shouldBe emptySet()
                matching("bot_profile" to mapOf("app_id" to "A2")) shouldBe emptySet()
                matching("subtype" to "bot_message") shouldBe emptySet()
                matching("subtype" to "message_changed", "message" to mapOf("text" to "hello")) shouldBe setOf("dm")
                matching("subtype" to "message_changed", "message" to mapOf("text" to "hello", "bot_id" to "B")) shouldBe emptySet()
                handlers.none { it.supportsEvent(event()) } shouldBe true
            }
        }

        test("a thread root with its own thread_ts is still top level") {
            context.withBean(Threads::class.java).run { app ->
                val handlers = app.getBean<SlackHandlerRegistry>().events
                fun matching(payload: Envelope) = handlers.filter { it.supportsEvent(payload) }.names()
                matching(event()) shouldBe setOf("parent")
                matching(event("thread_ts" to "2")) shouldBe setOf("parent")
                matching(event("thread_ts" to "1")) shouldBe setOf("reply")
                matching(event("subtype" to "message_changed", "message" to mapOf("ts" to "2", "thread_ts" to "1"))) shouldBe setOf("reply")
            }
        }

        test("a direct mention requires the leading bot user for this workspace") {
            context.withBean(Mentions::class.java).run { app ->
                val handler = app.getBean<SlackHandlerRegistry>().events.single()
                fun mention(text: String) = event("type" to "app_mention", "text" to text)
                handler.supportsEvent(mention(" <@Ubot> hey"), oauth) shouldBe true
                handler.supportsEvent(mention("hello <@Ubot>"), oauth) shouldBe false
                handler.supportsEvent(mention("<@Uother>"), oauth) shouldBe false
                val configured = ConfiguredWorkspace(team, token)
                val payload = mention("<@Ubot|name> hey")
                handler.supportsEvent(payload, configured) shouldBe false
                val authorized = payload.copy(authorizations = listOf(Envelope.Authorization("T", "Ubot", true)))
                handler.supportsEvent(authorized, configured) shouldBe true
            }
        }

        test("per-handler self protection works with global protection disabled and permits other bots") {
            context.withBean(Senders::class.java).run { app ->
                val registry = app.getBean<SlackHandlerRegistry>()
                val endpoint = EventEndpoint(registry.events, SlackWorkspaceResolver { oauth }, InMemoryEventStore(), ignoreSelf = false)
                endpoint.receiveEvents(event("user" to "Ubot"), HttpHeaders.EMPTY)
                endpoint.receiveEvents(event("bot_id" to "B2").copy(eventId = "other"), HttpHeaders.EMPTY)
                app.getBean<Senders>().calls shouldBe listOf("other")
            }
        }

        test("the same action ID can be routed by surface and modal callback") {
            context.withBean(Actions::class.java).run { app ->
                val handlers = app.getBean<SlackHandlerRegistry>().actions
                val action = BlockActionPayload(team = BlockActionPayload.Team("T"),
                    actions = listOf(BlockActionPayload.Action(actionId = "review")))
                fun matching(payload: BlockActionPayload) = handlers.filter { it.supports(payload) }.names()
                fun view(type: String, id: String) = action.copy(view = View.builder().type(type).callbackId(id).build())
                matching(action) shouldBe emptySet()
                matching(view("modal", "deploy")) shouldBe setOf("modal", "deploy")
                matching(view("modal", "other")) shouldBe setOf("modal")
                matching(view("home", "deploy")) shouldBe emptySet()
                matching(action.copy(container = BlockActionPayload.Container(type = "message", ephemeral = true))) shouldBe setOf("message")
            }
        }

        test("a command pattern matches all of the arguments") {
            context.withBean(Commands::class.java).run { app ->
                val handler = app.getBean<SlackHandlerRegistry>().commands.single()
                val cmd = SlashCommand("", "T", "", "C", "", "U", "", "/deploy", "staging", "", "", null, null, "")
                handler.supportsCommand(cmd) shouldBe true
                handler.supportsCommand(cmd.copy(text = "production now")) shouldBe false
            }
        }

        test("incompatible filters and malformed patterns fail during registration") {
            fun rejected(type: Class<*>, reason: String) {
                context.withBean(type).run { it.startupFailure?.message shouldContain reason }
            }
            rejected(BadChannel::class.java, "conversation")
            rejected(BadThread::class.java, "TopLevel")
            rejected(BadEvent::class.java, "Message filters")
            rejected(BadAction::class.java, "FromMessage")
            rejected(BadSurface::class.java, "SlackAction")
            rejected(ModalMessage::class.java, "SlackMessage")
            rejected(MessageModal::class.java, "UpdateModal")
            rejected(BadPattern::class.java, "Matches")
            rejected(BrokenRegex::class.java, "Unclosed")
        }
    }
}
