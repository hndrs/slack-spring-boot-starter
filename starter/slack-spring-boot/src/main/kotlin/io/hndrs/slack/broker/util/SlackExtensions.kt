package io.hndrs.slack.broker.util

import com.slack.api.Slack
import com.slack.api.methods.MethodsClient
import io.hndrs.slack.broker.installation.SlackWorkspace

fun Slack.methods(workspace: SlackWorkspace): MethodsClient = this.methods(workspace.credentials.accessToken, workspace.team.id)
