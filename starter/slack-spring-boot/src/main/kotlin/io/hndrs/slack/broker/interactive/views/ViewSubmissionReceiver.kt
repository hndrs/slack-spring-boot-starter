package io.hndrs.slack.broker.interactive.views

import com.slack.api.model.view.View
import io.hndrs.slack.broker.capability.UpdateModal
import io.hndrs.slack.broker.installation.SlackWorkspace
import org.springframework.http.HttpHeaders

data class ViewSubmissionPayload(
    val team: ViewClosedPayload.Team,
    val user: ViewClosedPayload.User,
    val view: View,
    val triggerId: String?,
)

interface ViewSubmissionReceiver {
    fun supports(payload: ViewSubmissionPayload): Boolean = true
    fun onViewSubmission(
        payload: ViewSubmissionPayload,
        headers: HttpHeaders,
        workspace: SlackWorkspace,
        updateModal: UpdateModal,
    )
}
