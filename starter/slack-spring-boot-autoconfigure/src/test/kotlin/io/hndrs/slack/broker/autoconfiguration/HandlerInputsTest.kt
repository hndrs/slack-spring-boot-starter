package io.hndrs.slack.broker.autoconfiguration

import com.google.gson.Gson
import com.slack.api.model.block.ActionsBlock
import com.slack.api.model.block.element.ButtonElement
import com.slack.api.model.kotlin_extension.block.withBlocks
import io.hndrs.slack.broker.annotation.SlackAction
import io.hndrs.slack.broker.annotation.SlackActionValue
import io.hndrs.slack.broker.annotation.SlackCommand
import io.hndrs.slack.broker.annotation.SlackForm
import io.hndrs.slack.broker.annotation.SlackMetadata
import io.hndrs.slack.broker.annotation.SlackViewSubmission
import io.hndrs.slack.broker.capability.UpdateModal
import io.hndrs.slack.broker.installation.SlackWorkspaceResolver
import io.hndrs.slack.broker.interactive.InteractiveComponentBroker
import io.hndrs.slack.broker.interactive.value
import io.hndrs.slack.broker.interactive.views.ViewMetadata
import io.hndrs.slack.broker.interactive.views.ViewSubmissionPayload
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.time.LocalDate
import org.springframework.beans.factory.getBean
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.http.HttpHeaders

class HandlerInputsTest : FunSpec() {
    enum class Environment { STAGING, PRODUCTION }
    data class Project(val id: Long)
    data class Deployment(
        val environment: Environment,
        val replicas: Int,
        val reviewers: List<String>,
        val date: LocalDate,
        val note: String? = null,
        val region: String = "default",
    )

    class Workflow {
        val projects = mutableListOf<Project>()
        val labels = mutableListOf<String>()
        val deployments = mutableListOf<Deployment>()

        @SlackAction("choose")
        fun choose(@SlackActionValue project: Project) { projects.add(project) }

        @SlackAction("labels")
        fun label(@SlackActionValue values: List<String>) { labels.addAll(values) }

        @SlackViewSubmission("deploy")
        fun deploy(
            @SlackForm form: Deployment,
            @SlackMetadata project: Project,
            payload: ViewSubmissionPayload,
            update: UpdateModal,
        ) {
            projects.add(project)
            deployments.add(form)
            update {
                title("Received")
                blocks { section { markdownText("Submitted by ${payload.user.id}") } }
            }
        }
    }

    class BadCommand {
        @SlackCommand("/choose")
        fun choose(@SlackActionValue project: Project) = Unit
    }

    class BadForm {
        @SlackAction("submit")
        fun submit(@SlackForm form: Deployment) = Unit
    }

    class Duplicated {
        @SlackViewSubmission("x")
        fun submit(@SlackForm a: Deployment, @SlackForm b: Deployment) = Unit
    }

    class Mixed {
        @SlackAction("x")
        fun submit(@SlackActionValue @SlackMetadata a: Project) = Unit
    }

    private val context = TestApplicationContext.base()
        .withBean(SlackWorkspaceResolver::class.java, { SlackWorkspaceResolver.singleWorkspace("T", "token") })
        .withConfiguration(AutoConfigurations.of(
            BaseAutoConfiguration::class.java, SlackCredentialsAutoConfiguration::class.java,
            InteractiveComponentAutoConfiguration::class.java,
        ))

    private fun InteractiveComponentBroker.actions(vararg actions: String) = receiveCommand(
        """{"type":"block_actions","team":{"id":"T"},"actions":[${actions.joinToString()}]}""", HttpHeaders.EMPTY,
    )

    private fun InteractiveComponentBroker.submit(values: String) = receiveCommand(
        """{"type":"view_submission","team":{"id":"T"},"user":{"id":"U"},
            "view":{"type":"modal","callback_id":"deploy","private_metadata":${Gson().toJson(ViewMetadata.encode(Project(5)))},
            "state":{"values":$values}}}""", HttpHeaders.EMPTY,
    )

    init {
        test("a button round trips a typed value from the matched action, even when it comes second") {
            context.withBean(Workflow::class.java).run { app ->
                val project = Project(42)
                val blocks = withBlocks {
                    actions {
                        button {
                            actionId("choose")
                            text("Choose project")
                            value(project)
                        }
                    }
                }
                val button = (blocks.single() as ActionsBlock).elements.single() as ButtonElement
                val encoded = Gson().toJson(button.value)
                app.getBean<InteractiveComponentBroker>().actions(
                    """{"action_id":"unrelated","value":"ignore"}""",
                    """{"action_id":"${button.actionId}","type":"button","value":$encoded}""",
                )
                app.getBean<Workflow>().projects shouldBe listOf(project)
            }
        }

        test("multi-select action values preserve generic list arguments and order") {
            context.withBean(Workflow::class.java).run { app ->
                app.getBean<InteractiveComponentBroker>().actions(
                    """{"action_id":"labels","type":"checkboxes","selected_options":[{"value":"beta"},{"value":"prod"}]}""",
                )
                app.getBean<Workflow>().labels shouldBe listOf("beta", "prod")
            }
        }

        test("missing, ambiguous or malformed values prevent invocation without revealing input") {
            context.withBean(Workflow::class.java).run { app ->
                val broker = app.getBean<InteractiveComponentBroker>()
                val duplicate = """{"action_id":"choose","value":"{}"}"""
                shouldThrow<IllegalArgumentException> { broker.actions(duplicate, duplicate) }
                shouldThrow<IllegalArgumentException> { broker.actions("""{"action_id":"choose"}""") }
                for (raw in listOf("{secret", """{"id":42} secret""", "secret", "{}")) {
                    val error = shouldThrow<IllegalArgumentException> {
                        broker.actions("""{"action_id":"choose","value":${Gson().toJson(raw)}}""")
                    }
                    error.message shouldNotContain "secret"
                }
                app.getBean<Workflow>().projects shouldBe emptyList()
            }
        }

        test("form inputs bind across blocks by action ID alongside metadata, the raw payload and an update") {
            context.withBean(Workflow::class.java).run { app ->
                val response = app.getBean<InteractiveComponentBroker>().submit(
                    """{"settings":{
                        "environment":{"type":"static_select","selected_option":{"value":"STAGING"}},
                        "replicas":{"type":"number_input","value":"3"},
                        "region":{"type":"plain_text_input","value":null}},
                        "schedule":{"date":{"type":"datepicker","selected_date":"2026-03-04"}},
                        "people":{"reviewers":{"type":"multi_users_select","selected_users":["U1","U2"]}}}""",
                )
                response shouldContain "Submitted by U"
                app.getBean<Workflow>().projects shouldBe listOf(Project(5))
                app.getBean<Workflow>().deployments shouldBe listOf(
                    Deployment(Environment.STAGING, 3, listOf("U1", "U2"), LocalDate.of(2026, 3, 4)),
                )
            }
        }

        test("duplicate action IDs, missing required fields and invalid form values fail before invocation") {
            context.withBean(Workflow::class.java).run { app ->
                val broker = app.getBean<InteractiveComponentBroker>()
                val duplicate = """{"first":{"note":{"value":null}},"second":{"note":{"value":"secret"}}}"""
                shouldThrow<IllegalArgumentException> { broker.submit(duplicate) }.message shouldContain "Duplicate"
                shouldThrow<IllegalArgumentException> { broker.submit("{}") }.message shouldContain "Invalid Slack form"
                shouldThrow<IllegalArgumentException> {
                    broker.submit("""{"first":{"replicas":{"value":"secret"}}}""")
                }.message shouldNotContain "secret"
                app.getBean<Workflow>().deployments shouldBe emptyList()
            }
        }

        test("reject incompatible, repeated and overlapping input bindings at startup") {
            context.withBean(BadCommand::class.java).run { it.startupFailure?.message shouldContain "@SlackActionValue" }
            context.withBean(BadForm::class.java).run { it.startupFailure?.message shouldContain "@SlackForm" }
            context.withBean(Duplicated::class.java).run { it.startupFailure?.message shouldContain "@SlackForm" }
            context.withBean(Mixed::class.java).run { it.startupFailure?.message shouldContain "@SlackActionValue" }
        }
    }
}
