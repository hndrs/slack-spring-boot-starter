package io.hndrs.slack.broker.interactive

import com.slack.api.util.json.GsonFactory
import io.hndrs.slack.broker.SlackContext
import io.hndrs.slack.broker.SlackInterceptor
import io.hndrs.slack.broker.TestObservations
import io.hndrs.slack.broker.extensions.sample
import io.hndrs.slack.broker.installation.Installation
import io.hndrs.slack.broker.installation.SlackWorkspace
import io.hndrs.slack.broker.interactive.views.ViewClosedPayload
import io.hndrs.slack.broker.interactive.views.ViewClosedReceiver
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import org.junit.jupiter.api.Test
import org.springframework.http.HttpHeaders

class InteractiveComponentBrokerTest {
    private val metrics = TestObservations()

    private val workspace = Installation.sample()
    private val testBlockAction = TestBlockAction()
    private val testViewClosed = TestViewClosed()

    private val received = mutableListOf<Any>()
    private val interceptor = object : SlackInterceptor {
        override fun preHandle(context: SlackContext): Boolean = received.add(context.payload)
    }

    private val underTest: InteractiveComponentBroker = InteractiveComponentBroker(
        blockActionReceivers = setOf(testBlockAction),
        observations = metrics.observations,
        viewClosedReceivers = setOf(testViewClosed),
        resolver = { workspace },
        interceptors = listOf(interceptor),
        gson = spyk(GsonFactory.createSnakeCase()) {
            every { fromJson(any<String>(), BlockActionPayload::class.java) } returns mockk()
            every { fromJson(any<String>(), ViewClosedPayload::class.java) } returns mockk()
        }
    )

    @Test
    fun `execute block action`() {
        underTest.receiveCommand(
            """
            {
                "type" : "${BlockActionPayload.TYPE}",
                "team" : {
                    "id" : "${workspace.team.id}"
                }
            }
            """.trimIndent(),
            HttpHeaders()
        )

        (received.single() is BlockActionPayload) shouldBe true
        testBlockAction.executed shouldBe true
        metrics.count("request", "interaction", "success") shouldBe 1L
        metrics.count("handler", "block_actions", "success") shouldBe 1L
    }

    @Test
    fun `execute view closed`() {
        underTest.receiveCommand(
            """
            {
                "type" : "${ViewClosedPayload.TYPE}",
                "team" : {
                    "id" : "${workspace.team.id}"
                }
            }
            """.trimIndent(),
            HttpHeaders()
        )

        (received.single() is ViewClosedPayload) shouldBe true
        testViewClosed.executed shouldBe true
    }

    internal class TestBlockAction : BlockActionReceiver {
        var executed = false
        override fun onBlockAction(payload: BlockActionPayload, headers: HttpHeaders, workspace: SlackWorkspace) {
            executed = true
        }
    }

    internal class TestViewClosed : ViewClosedReceiver {
        var executed = false
        override fun onViewClosed(payload: ViewClosedPayload, headers: HttpHeaders, workspace: SlackWorkspace) {
            executed = true
        }
    }
}
