package io.hndrs.slack.broker.extensions

import io.hndrs.slack.broker.credentials.BotCredentials
import io.hndrs.slack.broker.installation.Installation
import io.hndrs.slack.broker.store.team.Team
import java.time.Instant

fun Installation.Companion.sample(id: String = "TestTeamId") =
    Installation(Team(id, "TestTeamName"), BotCredentials("accessToken"), "A1", "B1", "U1", Instant.EPOCH, emptySet())
