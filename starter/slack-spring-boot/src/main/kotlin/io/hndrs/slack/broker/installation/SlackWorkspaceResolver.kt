package io.hndrs.slack.broker.installation

import io.hndrs.slack.broker.credentials.BotCredentials
import io.hndrs.slack.broker.credentials.SlackCredentialException
import io.hndrs.slack.broker.store.installation.InstallationStore
import io.hndrs.slack.broker.store.team.Team

/** Resolve the current workspace and credentials together for a verified delivery. */
fun interface SlackWorkspaceResolver {
    fun resolve(teamId: String): SlackWorkspace

    companion object {
        @JvmStatic
        fun fromStore(store: InstallationStore) = SlackWorkspaceResolver { teamId ->
            store.findByTeamId(teamId)?.requireTeam(teamId)
                ?: throw SlackCredentialException("No Slack installation for the requested workspace")
        }

        @JvmStatic
        fun singleWorkspace(teamId: String, token: String): SlackWorkspaceResolver {
            require(teamId.isNotBlank()) { "Slack team ID must not be blank" }
            val workspace = ConfiguredWorkspace(Team(teamId), BotCredentials(token))
            return SlackWorkspaceResolver { requested -> workspace.requireTeam(requested) }
        }
    }
}

/** Enforce workspace isolation even when the application supplies its own resolver. */
internal fun SlackWorkspaceResolver.resolveChecked(teamId: String): SlackWorkspace = resolve(teamId).requireTeam(teamId)

private fun SlackWorkspace.requireTeam(teamId: String): SlackWorkspace {
    if (team.id != teamId) throw SlackCredentialException("Unexpected Slack workspace")
    return this
}
