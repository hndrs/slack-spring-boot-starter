package io.hndrs.slack.broker.broker

import com.slack.api.Slack
import com.slack.api.methods.request.oauth.OAuthV2AccessRequest
import com.slack.api.methods.response.oauth.OAuthV2AccessResponse
import io.hndrs.slack.broker.credentials.OAuthCredentials
import io.hndrs.slack.broker.extensions.sample
import io.hndrs.slack.broker.installation.Installation
import io.hndrs.slack.broker.installation.InstallationEndpoint
import io.hndrs.slack.broker.installation.InstallationHandler
import io.hndrs.slack.broker.installation.InstallationState
import io.hndrs.slack.broker.store.installation.InMemoryInstallationStore
import io.hndrs.slack.broker.store.team.Team
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.mock.web.MockHttpSession

@DisplayName("Installation Test Broker Tests")
class InstallationEndpointTests {
    private val session = MockHttpSession()

    @Test
    fun stateIsSessionBoundAndSingleUse() {
        val state = InstallationState.issue(session)
        Assertions.assertNull(InstallationState.consume(MockHttpSession(), state))
        Assertions.assertNull(InstallationState.consume(session, "invalid"))
        Assertions.assertNotNull(InstallationState.consume(session, state))
        Assertions.assertNull(InstallationState.consume(session, state))
    }


    @Test
    @DisplayName("Successful Installation")
    fun successfulInstallation() {
        val installationStore = InMemoryInstallationStore()
        installationStore.save(Installation.sample("TestId"))

        val successReceiver = SuccessHandler()
        val errorReceiver = ErrorHandler()

        val mockSlackClient = mockk<Slack>() {
            every {
                methods().oauthV2Access(any<OAuthV2AccessRequest>())
            } returns OAuthV2AccessResponse().apply {
                isOk = true
                team = OAuthV2AccessResponse.Team().apply {
                    this.id = "id"
                    this.name = "name"
                }
                accessToken = "accessToken"
                appId = "A1"
                botUserId = "B1"
                authedUser = OAuthV2AccessResponse.AuthedUser().also { it.id = "U1" }
            }

            every { methods(any(), any()) } returns mockk()
        }

        InstallationEndpoint(listOf(successReceiver, errorReceiver), installationStore, INSTALLATION_CONFIG, mockSlackClient)
            .onInstall("code", InstallationState.issue(session), session)

        InstallationEndpoint(listOf(successReceiver, errorReceiver), installationStore, INSTALLATION_CONFIG, mockSlackClient)
            .onInstall("code", InstallationState.issue(session), session)

        Assertions.assertTrue(successReceiver.executed)
        Assertions.assertTrue(errorReceiver.executed)
    }

    @Test
    @DisplayName("Error Installation")
    fun errorInstallation() {
        val installationStore = InMemoryInstallationStore()

        installationStore.save(Installation.sample("TestId"))

        val successReceiver = SuccessHandler()
        val errorReceiver = ErrorHandler()

        val mockSlackClient = mockk<Slack>() {
            every {
                methods().oauthV2Access(any<OAuthV2AccessRequest>())
            } returns
                OAuthV2AccessResponse().apply {
                    isOk = false
                }
        }

        InstallationEndpoint(listOf(successReceiver, errorReceiver), installationStore, INSTALLATION_CONFIG, mockSlackClient)
            .onInstall("code", InstallationState.issue(session), session)

        InstallationEndpoint(listOf(successReceiver, errorReceiver), installationStore, INSTALLATION_CONFIG, mockSlackClient)
            .onInstall("code", InstallationState.issue(session), session)

        Assertions.assertFalse(successReceiver.executed)
        Assertions.assertFalse(errorReceiver.executed)
    }

    class SuccessHandler : InstallationHandler<Unit> {

        var executed: Boolean = false

        override fun onInstallation(installation: Installation, context: Unit) {
            executed = true
        }
    }

    class ErrorHandler : InstallationHandler<Unit> {

        var executed: Boolean = false

        override fun onInstallation(installation: Installation, context: Unit) {
            executed = true
            error("Failure Test")
        }
    }

    private companion object {
        val INSTALLATION_CONFIG = InstallationEndpoint.Config(OAuthCredentials("id", "secret"), listOf("commands"))
    }
}
