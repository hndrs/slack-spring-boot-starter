package io.hndrs.slack.broker.credentials

import io.hndrs.slack.broker.installation.ConfiguredWorkspace
import io.hndrs.slack.broker.store.installation.InstallationStore
import io.hndrs.slack.broker.store.team.Team
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class SlackTokenProviderTest {
    @Test
    fun missingInstallationCannotSupplyAToken() {
        val store = mockk<InstallationStore>()
        every { store.findByTeamId("missing") } returns null
        assertThrows(SlackCredentialException::class.java) { InstallationTokenProvider(store).resolve("missing") }
    }

    @Test
    fun rejectsBlankTokens() {
        val provider = SlackTokenProvider { "   " }
        assertThrows(SlackCredentialException::class.java) { provider.workspace("T1") }
    }

    @Test
    fun rejectsInstallationForAnotherWorkspace() {
        val teams = mockk<InstallationStore>()
        every { teams.findByTeamId("T1") } returns ConfiguredWorkspace(Team("T2", null), BotCredentials("other-token"))
        val provider = InstallationTokenProvider(teams)
        assertThrows(SlackCredentialException::class.java) { provider.workspace("T1") }
    }
}
