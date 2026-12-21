package io.hndrs.slack.broker.autoconfiguration

import com.google.gson.Gson
import com.google.gson.JsonParser
import com.slack.api.Slack
import com.slack.api.methods.MethodsClient
import com.slack.api.methods.request.views.ViewsUpdateRequest
import com.slack.api.methods.response.views.ViewsUpdateResponse
import com.slack.api.model.view.View
import io.hndrs.slack.broker.annotation.SlackAction
import io.hndrs.slack.broker.annotation.SlackCommand
import io.hndrs.slack.broker.annotation.SlackMetadata
import io.hndrs.slack.broker.annotation.SlackViewClosed
import io.hndrs.slack.broker.annotation.SlackViewSubmission
import io.hndrs.slack.broker.capability.OpenModal
import io.hndrs.slack.broker.capability.UpdateModal
import io.hndrs.slack.broker.installation.SlackWorkspaceResolver
import io.hndrs.slack.broker.interactive.BlockActionPayload
import io.hndrs.slack.broker.interactive.views.ViewMetadata
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import java.net.URLEncoder
import java.time.Instant
import java.util.HexFormat
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import org.springframework.beans.factory.getBean
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration
import org.springframework.core.annotation.Order
import org.springframework.http.MediaType
import org.springframework.scheduling.annotation.Async
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.setup.MockMvcBuilders

class UpdateModalTest : FunSpec() {
    class Forms {
        lateinit var retained: UpdateModal
        var secondCalled = false

        @SlackAction("review")
        fun review(update: UpdateModal) {
            update {
                callbackId = "confirm"
                title("Review")
                submit("Confirm")
                blocks { section { markdownText("Ready?") } }
            }
        }

        @Order(1)
        @SlackViewSubmission("confirm")
        fun confirm(update: UpdateModal) {
            retained = update
            update {
                callbackId = "done"
                title("Done")
                blocks { section { markdownText("Confirmed!") } }
            }
        }

        @Order(2)
        @SlackViewSubmission("confirm")
        fun second(update: UpdateModal) {
            secondCalled = true
            update(View.builder().type("modal").callbackId("another").build())
        }

        @SlackViewSubmission("done")
        fun finish() = Unit
    }

    data class Deployment(val project: UUID, val environment: String)

    class Workflow {
        val received = mutableListOf<Deployment>()

        @SlackAction("review")
        fun review(@SlackMetadata data: Deployment) {
            received.add(data)
        }

        @SlackViewSubmission("review")
        fun submit(update: UpdateModal, @SlackMetadata data: Deployment) {
            received.add(data)
            update {
                metadata = listOf(data)
                callbackId = "done"
                title("Done")
                blocks { section { markdownText("Confirmed!") } }
            }
        }

        @SlackViewClosed("done")
        fun closed(@SlackMetadata deployments: List<Deployment>) {
            received.addAll(deployments)
        }
    }

    class InvalidMetadata {
        @SlackCommand("/metadata")
        fun command(@SlackMetadata data: Deployment) = Unit
    }

    class AsyncSubmission {
        @Async
        @SlackViewSubmission("form")
        fun submit(update: UpdateModal) = Unit
    }

    class InvalidCommand {
        @SlackCommand("/update")
        fun command(update: UpdateModal) = Unit
    }

    private val runner = TestApplicationContext.base()
        .withBean(SlackWorkspaceResolver::class.java, { SlackWorkspaceResolver.singleWorkspace("T", "token") })
        .withConfiguration(AutoConfigurations.of(
            BaseAutoConfiguration::class.java, SlackCredentialsAutoConfiguration::class.java,
            InteractiveComponentAutoConfiguration::class.java, WebMvcAutoConfiguration::class.java,
        ))

    private fun MockMvc.deliver(
        type: String,
        callback: String,
        metadata: String? = null,
        viewType: String = "modal",
    ): String {
        val payload = """{"type":"$type","team":{"id":"T"},"user":{"id":"U"},"actions":[{"action_id":"review"}],
            "view":{"type":"$viewType","id":"V1","hash":"version-1","callback_id":"$callback",
            "private_metadata":${Gson().toJson(metadata)}}}"""
        val body = "payload=" + URLEncoder.encode(payload, Charsets.UTF_8)
        val timestamp = Instant.now().epochSecond
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec("signingsecret".toByteArray(), "HmacSHA256"))
        val signature = HexFormat.of().formatHex(mac.doFinal("v0:$timestamp:$body".toByteArray()))
        val response = perform(post("/interactive-components").contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .content(body).header("X-Slack-Request-Timestamp", timestamp)
            .header("X-Slack-Signature", "v0=$signature")).andReturn().response
        response.status shouldBe 200
        return response.contentAsString
    }

    init {
        test("private metadata round trips through an action, submission, update and close") {
            val deployment = Deployment(UUID.randomUUID(), "staging")
            lateinit var opened: View
            val openModal = OpenModal { opened = it }
            openModal {
                metadata = deployment
                callbackId = "review"
                title("Confirm")
                blocks { section { markdownText("Ready?") } }
            }
            runner.withBean(Workflow::class.java).run { app ->
                val mvc = MockMvcBuilders.webAppContextSetup(app).build()
                mvc.deliver("block_actions", "review", opened.privateMetadata) shouldBe ""
                val response = mvc.deliver("view_submission", "review", opened.privateMetadata)
                val updated = JsonParser.parseString(response).asJsonObject["view"].asJsonObject
                mvc.deliver("view_closed", "done", updated["private_metadata"].asString) shouldBe ""
                app.getBean<Workflow>().received shouldBe List(3) { deployment }
            }
        }

        test("App Home actions bind the same view metadata") {
            val deployment = Deployment(UUID.randomUUID(), "production")
            runner.withBean(Workflow::class.java).run { app ->
                val mvc = MockMvcBuilders.webAppContextSetup(app).build()
                mvc.deliver("block_actions", "home", ViewMetadata.encode(deployment), "home") shouldBe ""
                app.getBean<Workflow>().received shouldBe listOf(deployment)
            }
        }

        test("missing or malformed metadata never reaches the handler") {
            runner.withBean(Workflow::class.java).run { app ->
                val mvc = MockMvcBuilders.webAppContextSetup(app).build()
                for (raw in listOf(null, "", "null", "not-json", "{}")) {
                    mvc.deliver("block_actions", "review", raw)
                }
                app.getBean<Workflow>().received.isEmpty() shouldBe true
            }
        }

        test("Slack metadata limits apply to encoded JSON and only view handlers accept metadata") {
            ViewMetadata.encode("x".repeat(2998)).length shouldBe 3000
            shouldThrow<IllegalArgumentException> { ViewMetadata.encode("x".repeat(2999)) }
            runner.withBean(InvalidMetadata::class.java).run {
                it.startupFailure?.message shouldContain "@SlackMetadata"
            }
        }

        test("a modal action updates the exact view revision through the workspace client") {
            val request = slot<ViewsUpdateRequest>()
            val client = mockk<MethodsClient> {
                every { viewsUpdate(capture(request)) } returns ViewsUpdateResponse().apply { isOk = true }
            }
            val slack = mockk<Slack> { every { methods("token") } returns client }
            runner.withBean(Forms::class.java).withBean(Slack::class.java, { slack }).run { app ->
                val mvc = MockMvcBuilders.webAppContextSetup(app).build()
                mvc.deliver("block_actions", "start") shouldBe ""
                verify(exactly = 1) { client.viewsUpdate(any<ViewsUpdateRequest>()) }
                request.captured.viewId shouldBe "V1"
                request.captured.hash shouldBe "version-1"
                request.captured.view.callbackId shouldBe "confirm"
                request.captured.view.submit.text shouldBe "Confirm"
            }
        }

        test("the first submission update wins and the next submission closes without an API call") {
            val slack = mockk<Slack>()
            runner.withBean(Forms::class.java).withBean(Slack::class.java, { slack }).run { app ->
                val mvc = MockMvcBuilders.webAppContextSetup(app).build()
                val response = JsonParser.parseString(mvc.deliver("view_submission", "confirm")).asJsonObject
                response["response_action"].asString shouldBe "update"
                val view = response["view"].asJsonObject
                view["callback_id"].asString shouldBe "done"
                view["type"].asString shouldBe "modal"
                view["blocks"].asJsonArray[0].asJsonObject["text"].asJsonObject["text"].asString shouldBe "Confirmed!"
                val forms = app.getBean<Forms>()
                forms.secondCalled shouldBe true
                shouldThrow<IllegalStateException> { forms.retained(View.builder().type("modal").build()) }
                mvc.deliver("view_submission", "done") shouldBe ""
                mvc.deliver("view_submission", "unknown") shouldBe ""
                verify(exactly = 0) { slack.methods(any<String>()) }
            }
        }

        test("only modal actions with a view ID and hash can use views.update") {
            fun update(view: View?) {
                val payload = BlockActionPayload(team = BlockActionPayload.Team("T"), view = view)
                val updater = HandlerCapabilities(payload) { error("unexpected client lookup") }.updateModal()
                updater(View.builder().type("modal").build())
            }
            shouldThrow<IllegalStateException> { update(null) }.message shouldContain "modal"
            shouldThrow<IllegalStateException> { update(View.builder().type("home").build()) }.message shouldContain "modal"
            shouldThrow<IllegalStateException> { update(View.builder().type("modal").build()) }.message shouldContain "view ID"
            shouldThrow<IllegalStateException> { update(View.builder().type("modal").id("V").build()) }.message shouldContain "hash"
        }

        test("the registry rejects asynchronous submission updates and command updates") {
            runner.withBean(AsyncSubmission::class.java).run {
                it.startupFailure?.message shouldContain "synchronous"
            }
            runner.withBean(InvalidCommand::class.java).run {
                it.startupFailure?.message shouldContain "UpdateModal"
            }
        }
    }
}
