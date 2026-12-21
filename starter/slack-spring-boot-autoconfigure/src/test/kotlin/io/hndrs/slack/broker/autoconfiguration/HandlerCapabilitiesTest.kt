package io.hndrs.slack.broker.autoconfiguration

import com.slack.api.Slack
import com.slack.api.methods.MethodsClient
import com.slack.api.methods.request.chat.ChatPostEphemeralRequest
import com.slack.api.methods.request.chat.ChatPostMessageRequest
import com.slack.api.methods.request.chat.ChatUpdateRequest
import com.slack.api.methods.request.views.ViewsOpenRequest
import com.slack.api.methods.response.chat.ChatPostEphemeralResponse
import com.slack.api.methods.response.chat.ChatPostMessageResponse
import com.slack.api.methods.response.chat.ChatUpdateResponse
import com.slack.api.methods.response.views.ViewsOpenResponse
import com.slack.api.model.block.InputBlock
import com.slack.api.model.block.element.PlainTextInputElement
import com.slack.api.model.view.View
import com.slack.api.util.json.GsonFactory
import io.hndrs.slack.broker.annotation.SlackAction
import io.hndrs.slack.broker.annotation.SlackCommand
import io.hndrs.slack.broker.annotation.SlackEvent
import io.hndrs.slack.broker.annotation.SlackViewClosed
import io.hndrs.slack.broker.capability.Ephemeral
import io.hndrs.slack.broker.capability.OpenModal
import io.hndrs.slack.broker.capability.Reply
import io.hndrs.slack.broker.capability.SlackMessage
import io.hndrs.slack.broker.command.CommandEndpoint
import io.hndrs.slack.broker.command.SlashCommand
import io.hndrs.slack.broker.event.SlackEvent as EventPayload
import io.hndrs.slack.broker.credentials.BotCredentials
import io.hndrs.slack.broker.installation.ConfiguredWorkspace
import io.hndrs.slack.broker.installation.SlackWorkspaceResolver
import io.hndrs.slack.broker.store.team.Team
import io.hndrs.slack.broker.interactive.BlockActionPayload
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.springframework.beans.factory.getBean
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.http.HttpHeaders

class HandlerCapabilitiesTest : FunSpec() {
    class Commands {
        val clients = mutableListOf<MethodsClient>()

        @SlackCommand("/feedback")
        fun feedback(reply: Reply, ephemeral: Ephemeral, modal: OpenModal, client: MethodsClient) {
            clients.add(client)
            sendFeedback(reply, ephemeral, modal)
        }

        fun sendFeedback(reply: Reply, ephemeral: Ephemeral, modal: OpenModal) {
            reply("Hello")
            ephemeral("For you")
            modal {
                callbackId = "feedback"
                title("Feedback")
                submit("Send")
                close("Cancel")
                blocks {
                    input {
                        blockId("feedback")
                        label("Your feedback")
                        plainTextInput {
                            actionId("message")
                            multiline(true)
                        }
                    }
                }
            }
        }
    }

    class Actions {
        @SlackAction("review")
        fun review(modal: OpenModal) {
            modal(View.builder().type("modal").callbackId("review").build())
        }

        @SlackEvent("app_mention")
        fun mention(reply: Reply, ephemeral: Ephemeral) {
            reply("Hello")
            ephemeral("For you")
        }
    }

    class Approvals {
        @SlackAction("approve")
        fun approve(message: SlackMessage) {
            message.update("Approved")
            message.replyInThread("Recorded")
        }
    }

    class InvalidMessage {
        @SlackCommand("/approve")
        fun approve(message: SlackMessage) = Unit
    }

    class InvalidModal {
        @SlackEvent("app_mention")
        fun mention(modal: OpenModal) = Unit
    }

    class InvalidReply {
        @SlackViewClosed("feedback")
        fun closed(reply: Reply) = Unit
    }

    private val context = TestApplicationContext.base()
        .withConfiguration(AutoConfigurations.of(
            BaseAutoConfiguration::class.java, SlackCredentialsAutoConfiguration::class.java,
            CommandEndpointAutoConfiguration::class.java,
        ))
        .withBean(SlackWorkspaceResolver::class.java, {
            SlackWorkspaceResolver { id -> ConfiguredWorkspace(Team(id), BotCredentials("token-$id")) }
        })

    private fun client() = mockk<MethodsClient> {
        every { chatPostMessage(any<ChatPostMessageRequest>()) } returns ChatPostMessageResponse().apply {
            isOk = true
            channel = "C"
            ts = "1.0"
        }
        every { chatPostEphemeral(any<ChatPostEphemeralRequest>()) } returns ChatPostEphemeralResponse().apply { isOk = true }
        every { viewsOpen(any<ViewsOpenRequest>()) } returns ViewsOpenResponse().apply { isOk = true }
    }

    init {
        test("command capabilities share the authenticated SDK client for just this delivery") {
            val clients = mapOf("T1" to client(), "T2" to client())
            val slack = mockk<Slack>()
            clients.forEach { (id, client) -> every { slack.methods("token-$id") } returns client }
            context.withBean(Commands::class.java).withBean(Slack::class.java, { slack }).run { app ->
                val endpoint = app.getBean<CommandEndpoint>()
                clients.forEach { (id, client) ->
                    val command = SlashCommand("", id, "", "C$id", "", "U$id", "", "/feedback", "", "", "trigger-$id", null, null, "")
                    endpoint.receiveCommand(command, HttpHeaders.EMPTY)
                    verify(exactly = 1) { slack.methods("token-$id") }
                    verify { client.chatPostMessage(match<ChatPostMessageRequest> { it.channel == "C$id" && it.text == "Hello" }) }
                    verify { client.chatPostEphemeral(match<ChatPostEphemeralRequest> {
                        it.user == "U$id" && it.channel == "C$id" && it.text == "For you"
                    }) }
                    val request = slot<ViewsOpenRequest>()
                    verify { client.viewsOpen(capture(request)) }
                    request.captured.triggerId shouldBe "trigger-$id"
                    request.captured.view.callbackId shouldBe "feedback"
                }
                app.getBean<Commands>().clients shouldBe clients.values.toList()
            }
        }

        test("handlers can be tested using lambdas and the official Block Kit model") {
            val messages = mutableListOf<String>()
            val views = mutableListOf<View>()
            Commands().sendFeedback(Reply { text -> messages.add(text); mockk() }, Ephemeral { messages.add(it) }, OpenModal { views.add(it) })
            messages shouldBe listOf("Hello", "For you")
            val view = views.single()
            view.type shouldBe "modal"
            view.title.text shouldBe "Feedback"
            view.submit.text shouldBe "Send"
            view.close.text shouldBe "Cancel"
            val input = view.blocks.single() as InputBlock
            input.blockId shouldBe "feedback"
            input.label.text shouldBe "Your feedback"
            val element = input.element as PlainTextInputElement
            element.actionId shouldBe "message"
            element.isMultiline shouldBe true
        }

        test("missing modal title or blocks fail before invoking the sender") {
            val modal = OpenModal { error("unexpected view") }
            shouldThrow<IllegalArgumentException> { modal { title("Feedback") } }.message shouldContain "block"
            shouldThrow<IllegalArgumentException> { modal {} }.message shouldContain "title"
            shouldThrow<IllegalArgumentException> {
                modal {
                    title("Feedback")
                    blocks {
                        input {
                            label("Feedback")
                            plainTextInput { actionId("message") }
                        }
                    }
                }
            }.message shouldContain "submit"
        }

        test("events and actions use their own payload fields") {
            val client = client()
            val slack = mockk<Slack> { every { methods("token-T") } returns client }
            context.withBean(Actions::class.java).withBean(Slack::class.java, { slack }).run { app ->
                val registry = app.getBean<SlackHandlerRegistry>()
                val workspace = app.getBean<SlackWorkspaceResolver>().resolve("T")
                val action = BlockActionPayload(team = BlockActionPayload.Team("T"), triggerId = "trigger")
                registry.actions.single().onBlockAction(action, HttpHeaders.EMPTY, workspace)
                verify { client.viewsOpen(match<ViewsOpenRequest> { it.triggerId == "trigger" && it.view.callbackId == "review" }) }
                val event = EventPayload("event_callback", "", "T", "A", null, "E", 1,
                    mapOf("type" to "app_mention", "channel" to "C", "user" to "U"))
                registry.events.single().onReceiveEvent(event, HttpHeaders.EMPTY, workspace)
                verify { client.chatPostMessage(match<ChatPostMessageRequest> { it.channel == "C" }) }
                verify { client.chatPostEphemeral(match<ChatPostEphemeralRequest> { it.channel == "C" && it.user == "U" }) }
            }
        }

        test("an action edits the clicked message and replies under the thread root") {
            val client = client()
            every { client.chatUpdate(any<ChatUpdateRequest>()) } returns ChatUpdateResponse().apply { isOk = true }
            val slack = mockk<Slack> { every { methods("token-T") } returns client }
            context.withBean(Approvals::class.java).withBean(Slack::class.java, { slack }).run { app ->
                val handler = app.getBean<SlackHandlerRegistry>().actions.single()
                val workspace = app.getBean<SlackWorkspaceResolver>().resolve("T")
                val payload = GsonFactory.createSnakeCase().fromJson(
                    """{
                        "team":{"id":"T"}, "actions":[{"action_id":"approve"}],
                        "container":{"type":"message","channel_id":"C","message_ts":"2.0"},
                        "message":{"ts":"2.0","thread_ts":"1.0"}
                    }""", BlockActionPayload::class.java,
                )
                handler.supports(payload) shouldBe true
                handler.onBlockAction(payload, HttpHeaders.EMPTY, workspace)
                verify { client.chatUpdate(match<ChatUpdateRequest> {
                    it.channel == "C" && it.ts == "2.0" && it.text == "Approved"
                }) }
                verify { client.chatPostMessage(match<ChatPostMessageRequest> {
                    it.channel == "C" && it.threadTs == "1.0" && it.text == "Recorded"
                }) }
                val container = requireNotNull(payload.container)
                handler.supports(payload.copy(container = container.copy(ephemeral = true))) shouldBe false
                handler.supports(payload.copy(container = container.copy(appUnfurl = true))) shouldBe false
                handler.supports(payload.copy(container = container.copy(type = "view"))) shouldBe false
                handler.supports(payload.copy(container = null)) shouldBe false
                handler.supports(payload.copy(actions = emptyList())) shouldBe false
                handler.supports(payload.copy(container = null, channel = BlockActionPayload.Channel("C"))) shouldBe true
                val topLevel = payload.copy(message = null)
                topLevel.messageTarget() shouldBe MessageTarget("C", "2.0", "2.0")
            }
        }

        test("missing IDs fail only when used and before making a Slack call") {
            val action = BlockActionPayload(team = BlockActionPayload.Team("T"))
            val missing = HandlerCapabilities(action) { error("unexpected client lookup") }
            shouldThrow<IllegalStateException> { missing.reply()("hello") }.message shouldContain "channel ID"
            shouldThrow<IllegalStateException> { missing.openModal()(View.builder().build()) }.message shouldContain "trigger ID"
            val channel = action.copy(container = BlockActionPayload.Container(channelId = "C"))
            val sender = HandlerCapabilities(channel) { error("unexpected client lookup") }
            shouldThrow<IllegalStateException> { sender.ephemeral()("hello") }.message shouldContain "user ID"
        }

        test("an unsuccessful Slack response fails the operation") {
            val client = mockk<MethodsClient> {
                every { chatPostMessage(any<ChatPostMessageRequest>()) } returns ChatPostMessageResponse()
            }
            val action = BlockActionPayload(team = BlockActionPayload.Team("T"), channel = BlockActionPayload.Channel("C"))
            val reply = HandlerCapabilities(action) { client }.reply()
            shouldThrow<IllegalStateException> { reply("hello") }.message shouldContain "chat.postMessage"
        }

        test("incompatible capabilities are rejected at startup") {
            context.withBean(InvalidMessage::class.java).run {
                it.startupFailure?.message shouldContain "SlackMessage"
            }
            context.withBean(InvalidModal::class.java).run {
                it.startupFailure?.message shouldContain "OpenModal"
            }
            context.withBean(InvalidReply::class.java).run {
                it.startupFailure?.message shouldContain "Reply"
            }
        }
    }
}
