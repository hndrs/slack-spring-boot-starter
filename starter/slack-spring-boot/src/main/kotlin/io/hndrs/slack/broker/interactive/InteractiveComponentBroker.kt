package io.hndrs.slack.broker.interactive

import com.google.gson.Gson
import com.slack.api.model.view.View
import com.slack.api.util.json.GsonFactory
import io.hndrs.slack.broker.SlackContext
import io.hndrs.slack.broker.SlackInterceptor
import io.hndrs.slack.broker.SlackObservations
import io.hndrs.slack.broker.capability.UpdateModal
import io.hndrs.slack.broker.dispatch
import io.hndrs.slack.broker.installation.SlackWorkspaceResolver
import io.hndrs.slack.broker.installation.resolveChecked
import io.hndrs.slack.broker.interactive.views.ViewClosedPayload
import io.hndrs.slack.broker.interactive.views.ViewClosedReceiver
import io.hndrs.slack.broker.interactive.views.ViewSubmissionPayload
import io.hndrs.slack.broker.interactive.views.ViewSubmissionReceiver
import io.hndrs.slack.broker.intercept
import io.hndrs.slack.broker.security.VerificationMethodArgumentResolver
import org.slf4j.LoggerFactory
import org.springframework.core.MethodParameter
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
class InteractiveComponentBroker(
    private val blockActionReceivers: Set<BlockActionReceiver>,
    private val viewClosedReceivers: Set<ViewClosedReceiver>,
    private val resolver: SlackWorkspaceResolver,
    private val submissions: Set<ViewSubmissionReceiver> = emptySet(),
    private val gson: Gson = GsonFactory.createSnakeCase(),
    private val interceptors: List<SlackInterceptor> = emptyList(),
    private val observations: SlackObservations = SlackObservations(),
) {

    /** Return a JSON acknowledgement only when a submission handler requests a view update. */
    @ResponseStatus(HttpStatus.OK)
    @PostMapping(
        path = ["\${slack.interactivity.path:/interactive-components}"],
        consumes = [MediaType.APPLICATION_FORM_URLENCODED_VALUE],
        produces = [MediaType.APPLICATION_JSON_VALUE]
    )
    fun receiveCommand(
        @InteractivePayload payloadJson: String,
        @RequestHeader headers: HttpHeaders,
    ): String? = observations.request("interaction", headers) { request ->
        val payload = gson.fromJson(payloadJson, Payload::class.java)
        val workspace = this.resolver.resolveChecked(payload.team.id)

        val unmatched: () -> Unit = { request.outcome = "unmatched" }
        when (payload.type) {
            BlockActionPayload.TYPE -> {
                val blockActionPayload = gson.fromJson(payloadJson, BlockActionPayload::class.java)
                observations.describe(request, blockActionPayload)
                interceptors.intercept(SlackContext(workspace.team.id, blockActionPayload, headers)) {
                    blockActionReceivers.dispatch(
                        workspace, observations, "block_actions", supports = { it.supports(blockActionPayload) }, onNoMatch = unmatched,
                    ) {
                        it.onBlockAction(blockActionPayload, headers, workspace)
                    }
                }
            }

            ViewClosedPayload.TYPE -> {
                val viewClosedPayload = gson.fromJson(payloadJson, ViewClosedPayload::class.java)
                observations.describe(request, viewClosedPayload)
                interceptors.intercept(SlackContext(workspace.team.id, viewClosedPayload, headers)) {
                    viewClosedReceivers.dispatch(
                        workspace, observations, "view_closed", supports = { it.supports(viewClosedPayload) }, onNoMatch = unmatched,
                    ) {
                        it.onViewClosed(viewClosedPayload, headers, workspace)
                    }
                }
            }

            "view_submission" -> {
                val submission = gson.fromJson(payloadJson, ViewSubmissionPayload::class.java)
                observations.describe(request, submission)
                return@request SubmissionUpdate().use { update ->
                    interceptors.intercept(SlackContext(workspace.team.id, submission, headers)) {
                        submissions.dispatch(
                            workspace, observations, "view_submission", supports = { it.supports(submission) }, onNoMatch = unmatched,
                        ) {
                            it.onViewSubmission(submission, headers, workspace, update)
                        }
                    }
                    update.view?.let { gson.toJson(mapOf("response_action" to "update", "view" to it)) }
                }
            }

            else -> {
                request.outcome = "unsupported"
                LOG.error("Interactive Payload type `{}` not implemented", payload.type)
            }
        }
        null
    }

    private class SubmissionUpdate : UpdateModal, AutoCloseable {
        private var owner: Thread? = Thread.currentThread()
        var view: View? = null
            private set

        override fun invoke(view: View) {
            check(owner === Thread.currentThread()) { "A submission update must run during synchronous dispatch" }
            if (this.view == null) {
                this.view = view
            } else {
                LOG.warn("Ignoring an additional modal update for the same submission")
            }
        }

        override fun close() {
            owner = null
        }
    }

    /**
     * Helper Json Class to extract payload type and team info from json before parsing
     * to the actual object
     */
    internal data class Payload(
        val type: String,
        val team: Team,
    ) {
        data class Team(
            val id: String,
        )
    }

    companion object {
        private val LOG = LoggerFactory.getLogger(InteractiveComponentBroker::class.java)
    }
}

@Target(AnnotationTarget.VALUE_PARAMETER)
annotation class InteractivePayload

class InteractivePayloadResolver(secret: String) : VerificationMethodArgumentResolver(secret) {
    override fun supportsParameter(parameter: MethodParameter) =
        parameter.hasParameterAnnotation(InteractivePayload::class.java)

    override fun parse(body: String) = form(body).getValue("payload")
}
