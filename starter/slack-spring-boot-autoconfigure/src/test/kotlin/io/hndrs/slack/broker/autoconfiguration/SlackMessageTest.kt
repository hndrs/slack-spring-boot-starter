package io.hndrs.slack.broker.autoconfiguration

import com.slack.api.methods.MethodsClient
import com.slack.api.methods.request.chat.ChatDeleteRequest
import com.slack.api.methods.request.chat.ChatPostMessageRequest
import com.slack.api.methods.request.chat.ChatUpdateRequest
import com.slack.api.methods.request.reactions.ReactionsAddRequest
import com.slack.api.methods.response.chat.ChatDeleteResponse
import com.slack.api.methods.response.chat.ChatPostMessageResponse
import com.slack.api.methods.response.chat.ChatUpdateResponse
import com.slack.api.methods.response.reactions.ReactionsAddResponse
import io.hndrs.slack.broker.interactive.BlockActionPayload
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify

class SlackMessageTest : FunSpec({
    fun posted(timestamp: String) = ChatPostMessageResponse().apply {
        isOk = true
        channel = "C1"
        ts = timestamp
    }

    test("each handle targets its own message while all replies share the root") {
        val posts = mutableListOf<ChatPostMessageRequest>()
        val client = mockk<MethodsClient> {
            every { chatPostMessage(capture(posts)) } returnsMany listOf(posted("1"), posted("2"), posted("3"))
            every { chatUpdate(any<ChatUpdateRequest>()) } returns ChatUpdateResponse().apply { isOk = true }
            every { reactionsAdd(any<ReactionsAddRequest>()) } returns ReactionsAddResponse().apply { isOk = true }
            every { chatDelete(any<ChatDeleteRequest>()) } returns ChatDeleteResponse().apply { isOk = true }
        }
        val action = BlockActionPayload(team = BlockActionPayload.Team("T"), channel = BlockActionPayload.Channel("C"))
        val reply = HandlerCapabilities(action) { client }.reply()
        val root = reply("Started")
        root.channelId shouldBe "C1"
        root.timestamp shouldBe "1"
        val child = root.replyInThread("Detail")
        child.update("Done") shouldBe child
        child.react("tada")
        child.replyInThread("More").timestamp shouldBe "3"
        child.delete()

        posts.map { Triple(it.channel, it.threadTs, it.text) } shouldBe listOf(
            Triple("C", null, "Started"), Triple("C1", "1", "Detail"), Triple("C1", "1", "More"),
        )
        verify { client.chatUpdate(match<ChatUpdateRequest> { it.channel == "C1" && it.ts == "2" && it.text == "Done" }) }
        verify { client.reactionsAdd(match<ReactionsAddRequest> {
            it.channel == "C1" && it.timestamp == "2" && it.name == "tada"
        }) }
        verify { client.chatDelete(match<ChatDeleteRequest> { it.channel == "C1" && it.ts == "2" }) }
    }

    test("a successful post needs a channel and timestamp to produce a handle") {
        val client = mockk<MethodsClient> {
            every { chatPostMessage(any<ChatPostMessageRequest>()) } returnsMany listOf(
                posted("1").apply { channel = null }, posted(""),
            )
        }
        shouldThrow<IllegalStateException> { postMessage(client, "C", "hi") }.message shouldContain "channel"
        shouldThrow<IllegalStateException> { postMessage(client, "C", "hi") }.message shouldContain "timestamp"
    }

    test("rejections name the failed operation") {
        val client = mockk<MethodsClient> {
            every { chatPostMessage(any<ChatPostMessageRequest>()) } returnsMany listOf(posted("1"), ChatPostMessageResponse())
            every { chatUpdate(any<ChatUpdateRequest>()) } returns ChatUpdateResponse()
            every { reactionsAdd(any<ReactionsAddRequest>()) } returns ReactionsAddResponse()
            every { chatDelete(any<ChatDeleteRequest>()) } returns ChatDeleteResponse()
        }
        val message = postMessage(client, "C", "hi")
        shouldThrow<IllegalStateException> { message.update("bye") }.message shouldContain "chat.update"
        shouldThrow<IllegalStateException> { message.react("tada") }.message shouldContain "reactions.add"
        shouldThrow<IllegalStateException> { message.delete() }.message shouldContain "chat.delete"
        shouldThrow<IllegalStateException> { message.replyInThread("hi") }.message shouldContain "chat.postMessage"
    }
})
