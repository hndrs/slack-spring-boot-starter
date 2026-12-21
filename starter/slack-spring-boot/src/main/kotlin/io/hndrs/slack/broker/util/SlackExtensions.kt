package io.hndrs.slack.broker.util

import com.slack.api.Slack
import com.slack.api.methods.MethodsClient
import io.hndrs.slack.broker.installation.Installation

fun Slack.methods(installation: Installation): MethodsClient = this.methods(installation.credentials.accessToken, installation.team.id)
