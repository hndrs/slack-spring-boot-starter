package io.hndrs.slack.broker.extensions

import io.hndrs.slack.broker.credentials.BotCredentials
import io.hndrs.slack.broker.installation.Installation
import io.hndrs.slack.broker.store.team.Team

fun Installation.Companion.sample(id: String = "TestTeamId") =
    Installation(Team(id, "TestTeamName"), BotCredentials("accessToken"))
