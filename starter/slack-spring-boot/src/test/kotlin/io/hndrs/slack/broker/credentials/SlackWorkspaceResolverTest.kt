package io.hndrs.slack.broker.credentials

import io.hndrs.slack.broker.installation.ConfiguredWorkspace
import io.hndrs.slack.broker.installation.SlackWorkspaceResolver
import io.hndrs.slack.broker.installation.resolveChecked
import io.hndrs.slack.broker.store.installation.InstallationStore
import io.hndrs.slack.broker.store.team.Team
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class SlackWorkspaceResolverTest {
    @Test
    fun missingInstallationCannotSupplyAToken() {
        val store = mockk<InstallationStore>()
        every { store.findByTeamId("missing") } returns null
        assertThrows(SlackCredentialException::class.java) { SlackWorkspaceResolver.fromStore(store).resolve("missing") }
    }

    @Test
    fun rejectsBlankTokens() {
        val provider = SlackWorkspaceResolver { ConfiguredWorkspace(Team(it), BotCredentials("   ")) }
        assertThrows(SlackCredentialException::class.java) { provider.resolveChecked("T1") }
    }

    @Test
    fun rejectsCustomResolverReturningAnotherWorkspace() {
        val resolver = SlackWorkspaceResolver { ConfiguredWorkspace(Team("T2"), BotCredentials("other-token")) }
        assertThrows(SlackCredentialException::class.java) { resolver.resolveChecked("T1") }
    }

    @Test
    fun rejectsInstallationForAnotherWorkspace() {
        val teams = mockk<InstallationStore>()
        every { teams.findByTeamId("T1") } returns ConfiguredWorkspace(Team("T2", null), BotCredentials("other-token"))
        val provider = SlackWorkspaceResolver.fromStore(teams)
        assertThrows(SlackCredentialException::class.java) { provider.resolveChecked("T1") }
    }
}
