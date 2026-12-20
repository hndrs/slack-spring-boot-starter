package io.hndrs.slack.broker.credentials

import io.hndrs.slack.broker.store.team.TeamStore
import io.hndrs.slack.broker.store.team.Team
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class SlackTokenProviderTest {
    @Test
    fun rejectsBlankTokens() {
        val provider = SlackTokenProvider { "   " }
        assertThrows(SlackCredentialException::class.java) { provider.workspace("T1") }
    }

    @Test
    fun rejectsInstallationForAnotherWorkspace() {
        val teams = mockk<TeamStore>()
        every { teams.findById("T1") } returns Team("T2", null, "other-token")
        val provider = TeamStoreTokenProvider(teams)
        assertThrows(SlackCredentialException::class.java) { provider.workspace("T1") }
    }
}
