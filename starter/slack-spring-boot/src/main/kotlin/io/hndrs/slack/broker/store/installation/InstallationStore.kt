package io.hndrs.slack.broker.store.installation

import io.hndrs.slack.broker.installation.Installation
import io.hndrs.slack.broker.installation.SlackWorkspace
import java.util.concurrent.ConcurrentHashMap

/** One Slack app per store. Saving replaces the complete grant for a workspace. */
interface InstallationStore {
    fun findByTeamId(teamId: String): SlackWorkspace?
    fun save(installation: Installation)
    fun deleteByTeamId(teamId: String)
}

class InMemoryInstallationStore : InstallationStore {
    private val installations = ConcurrentHashMap<String, Installation>()

    override fun findByTeamId(teamId: String): Installation? = installations[teamId]

    override fun save(installation: Installation) {
        installations[installation.team.id] = installation
    }

    override fun deleteByTeamId(teamId: String) {
        installations.remove(teamId)
    }
}
