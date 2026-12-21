package io.hndrs.slack.broker.broker

import com.slack.api.Slack
import com.slack.api.methods.MethodsClient
import com.slack.api.methods.request.oauth.OAuthV2AccessRequest
import com.slack.api.methods.response.oauth.OAuthV2AccessResponse
import io.hndrs.slack.broker.TestObservations
import io.hndrs.slack.broker.credentials.BotCredentials
import io.hndrs.slack.broker.credentials.OAuthCredentials
import io.hndrs.slack.broker.installation.Installation
import io.hndrs.slack.broker.installation.InstallationEndpoint
import io.hndrs.slack.broker.installation.InstallationHandler
import io.hndrs.slack.broker.installation.InstallationState
import io.hndrs.slack.broker.store.installation.InMemoryInstallationStore
import io.hndrs.slack.broker.store.team.Team
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import java.net.URI
import java.time.Instant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpSession
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.util.UriComponentsBuilder
import org.springframework.web.util.UriUtils

class ManagedOAuthTest {
    private val metrics = TestObservations()
    private val session = MockHttpSession()
    private val teams = InMemoryInstallationStore()
    private val methods = mockk<MethodsClient>()
    private val slack = mockk<Slack> { every { methods() } returns this@ManagedOAuthTest.methods }
    private val credentials = OAuthCredentials("123.456", "client-secret")
    private val scopes = listOf("commands", "chat:write")
    private val callback = "https://example.org/slack/oauth/callback?app=dev&region=eu"
    private val config = InstallationEndpoint.Config(credentials, scopes, callback, URI("/done"), URI("/failed"))
    private val endpoint = InstallationEndpoint<Unit>(emptyList(), teams, config, slack, metrics.observations)
    private val mvc = MockMvcBuilders.standaloneSetup(endpoint).build()

    private fun start(): String {
        val response = mvc.perform(get("/slack/install").session(session)).andReturn().response
        assertEquals(302, response.status)
        assertEquals("no-store", response.getHeader("Cache-Control"))
        val location = requireNotNull(response.redirectedUrl)
        assertFalse(location.contains(credentials.clientSecret))
        val url = UriComponentsBuilder.fromUriString(location).build(true)
        assertEquals("https", url.scheme)
        assertEquals("slack.com", url.host)
        assertEquals("/oauth/v2/authorize", url.path)
        fun parameter(key: String) = UriUtils.decode(requireNotNull(url.queryParams.getFirst(key)), Charsets.UTF_8)
        assertEquals(credentials.clientId, parameter("client_id"))
        assertEquals("commands,chat:write", parameter("scope"))
        assertEquals(callback, parameter("redirect_uri"))
        return parameter("state").also { assertTrue(it.isNotBlank()) }
    }

    private fun finish(state: String, browser: MockHttpSession = session) =
        mvc.perform(get("/slack/oauth/callback").session(browser).param("code", "temporary").param("state", state))
            .andReturn().response.redirectedUrl

    @Test
    fun onlyInitiatingSessionCanInstallAndExchangeOnce() {
        val request = slot<OAuthV2AccessRequest>()
        every { methods.oauthV2Access(capture(request)) } returns OAuthV2AccessResponse().apply {
            isOk = true
            team = OAuthV2AccessResponse.Team().also { it.id = "T1" }
            accessToken = "new-token"
            refreshToken = "refresh"
            expiresIn = 3600
            appId = "A1"
            botUserId = "B1"
            scope = "commands, chat:write,commands"
            authedUser = OAuthV2AccessResponse.AuthedUser().also { it.id = "U1" }
        }
        teams.save(Installation(Team("T1", null), BotCredentials("previous"), "A1", "B1", "U1", Instant.EPOCH, emptySet()))
        val state = start()
        assertEquals("/failed", finish(state, MockHttpSession()))
        assertEquals("/failed", finish("wrong"))
        assertEquals("/done", finish(state))
        assertEquals("/failed", finish(state))
        verify(exactly = 1) { methods.oauthV2Access(any<OAuthV2AccessRequest>()) }
        assertEquals("temporary", request.captured.code)
        assertEquals(callback, request.captured.redirectUri)
        assertEquals(credentials.clientId, request.captured.clientId)
        assertEquals(credentials.clientSecret, request.captured.clientSecret)
        val installed = requireNotNull(teams.findByTeamId("T1"))
        assertEquals("new-token", installed.credentials.accessToken)
        assertEquals("refresh", installed.credentials.refreshToken)
        assertEquals(installed.installedAt.plusSeconds(3600), installed.credentials.expiresAt)
        assertEquals("A1", installed.appId)
        assertEquals("B1", installed.botUserId)
        assertEquals("U1", installed.installedBy)
        assertEquals(setOf("commands", "chat:write"), installed.scopes)
    }

    @Test
    fun onlyTheLatestSessionBoundContextReachesHandlers() {
        data class ProjectContext(val tenant: String)
        val received = mutableListOf<Pair<String, ProjectContext>>()
        val handler = InstallationHandler<ProjectContext> { installation, context ->
            received.add(installation.team.id to context)
        }
        val controller = InstallationEndpoint(listOf(handler), teams, config, slack) { request ->
            ProjectContext(request.getParameter("tenant"))
        }
        val client = MockMvcBuilders.standaloneSetup(controller).build()
        fun begin(tenant: String): String {
            val location = requireNotNull(client.perform(get("/slack/install").session(session).param("tenant", tenant))
                .andReturn().response.redirectedUrl)
            assertFalse(location.contains(tenant))
            return requireNotNull(UriComponentsBuilder.fromUriString(location).build().queryParams.getFirst("state"))
        }
        fun complete(state: String) = client.perform(get("/slack/oauth/callback").session(session)
            .param("code", "temporary").param("state", state).param("tenant", "forged"))
            .andReturn().response.redirectedUrl

        every { methods.oauthV2Access(any<OAuthV2AccessRequest>()) } returns OAuthV2AccessResponse().apply {
            isOk = true
            team = OAuthV2AccessResponse.Team().also { it.id = "T1" }
            accessToken = "token"
            appId = "A1"
            botUserId = "B1"
            authedUser = OAuthV2AccessResponse.AuthedUser().also { it.id = "U1" }
        }
        val old = begin("previous")
        val current = begin("customer-42")
        assertEquals("/failed", complete(old))
        assertEquals("/done", complete(current))
        assertEquals("/failed", complete(current))
        assertEquals(listOf("T1" to ProjectContext("customer-42")), received)
        assertFalse(session.attributeNames.hasMoreElements())
    }

    @Test
    fun denialMissingCodeAndExpiredStateCannotBeReplayed() {
        val state = start()
        val denied = get("/slack/oauth/callback").session(session).param("state", state).param("error", "access_denied")
        assertEquals("/failed", mvc.perform(denied).andReturn().response.redirectedUrl)
        assertEquals("/failed", finish(state))
        assertEquals(URI("/failed"), endpoint.onInstall(null, start(), session).headers.location)
        assertEquals(URI("/failed"), endpoint.onInstall("code", null, session).headers.location)
        val expired = start()
        val key = session.attributeNames.toList().single()
        val pending = session.getAttribute(key) as InstallationState.Pending
        session.setAttribute(key, pending.copy(expiresAt = Instant.EPOCH))
        assertEquals("/failed", finish(expired))
        assertEquals(1L, metrics.count("request", "oauth_callback", "declined"))
        assertEquals(4L, metrics.count("request", "oauth_callback", "rejected"))
        assertEquals(3L, metrics.count("request", "install", "success"))
        verify(exactly = 0) { slack.methods() }
    }

    @Test
    fun registeredCallbackCanBeUsedWithoutExplicitRedirects() {
        val contexts = mutableListOf<Unit>()
        val handler = InstallationHandler<Unit> { _, context -> contexts.add(context) }
        val minimal = InstallationEndpoint(
            listOf(handler), teams, InstallationEndpoint.Config(credentials, scopes), slack, metrics.observations,
        )
        assertFalse(minimal.install(MockHttpServletRequest()).headers.location.toString().contains("redirect_uri"))
        assertEquals(400, minimal.onInstall("code", null, session).statusCode.value())
        val request = slot<OAuthV2AccessRequest>()
        val response = OAuthV2AccessResponse().apply {
            isOk = true
            team = OAuthV2AccessResponse.Team().also { it.id = "T1" }
            accessToken = "token"
            appId = "A1"
            botUserId = "B1"
            authedUser = OAuthV2AccessResponse.AuthedUser().also { it.id = "U1" }
        }
        every { methods.oauthV2Access(capture(request)) } returns response
        assertEquals(200, minimal.onInstall("code", InstallationState.issue(session), session).statusCode.value())
        assertSame(Unit, contexts.single())
        assertNull(request.captured.redirectUri)
        response.accessToken = " "
        assertEquals(502, minimal.onInstall("code", InstallationState.issue(session), session).statusCode.value())
        assertEquals("token", teams.findByTeamId("T1")!!.credentials.accessToken)
        assertEquals(1L, metrics.count("request", "oauth_callback", "success"))
        assertEquals(1L, metrics.count("request", "oauth_callback", "failure"))
        assertEquals(1L, metrics.count("handler", "installation", "success"))
    }

    @Test
    fun incompleteGrantCannotReplaceAnInstallation() {
        val previous = Installation(Team("T1"), BotCredentials("previous"), "A1", "B1", "U1", Instant.EPOCH, scopes.toSet())
        teams.save(previous)
        val response = OAuthV2AccessResponse().apply {
            isOk = true
            team = OAuthV2AccessResponse.Team().also { it.id = "T1" }
            accessToken = "replacement"
        }
        every { methods.oauthV2Access(any<OAuthV2AccessRequest>()) } returns response
        fun rejected() {
            assertEquals("/failed", finish(start()))
            assertSame(previous, teams.findByTeamId("T1"))
        }
        rejected()
        response.appId = "A1"
        rejected()
        response.botUserId = "B1"
        rejected()
        response.authedUser = OAuthV2AccessResponse.AuthedUser().also { it.id = " " }
        rejected()
    }

    @Test
    fun rejectsInvalidConfiguration() {
        for (invalid in listOf("http://example.org", "/callback", "https://user@example.org", "https://example.org/#x")) {
            assertThrows(IllegalArgumentException::class.java) { InstallationEndpoint.Config(credentials, scopes, invalid) }
        }
        assertThrows(IllegalArgumentException::class.java) { InstallationEndpoint.Config(credentials, listOf("a&b")) }
    }
}
