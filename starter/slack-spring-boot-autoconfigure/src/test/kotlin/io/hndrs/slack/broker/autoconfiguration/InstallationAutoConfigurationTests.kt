package io.hndrs.slack.broker.autoconfiguration

import com.slack.api.Slack
import com.slack.api.methods.request.oauth.OAuthV2AccessRequest
import com.slack.api.methods.response.oauth.OAuthV2AccessResponse
import io.hndrs.slack.broker.installation.InstallationContextProvider
import io.hndrs.slack.broker.installation.InstallationEndpoint
import io.hndrs.slack.broker.installation.InstallationHandler
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.web.util.UriComponentsBuilder

@DisplayName("Test Installation Auto configuration")
class InstallationAutoConfigurationTests {

    private val contextRunner = TestApplicationContext.base()
        .withSystemProperties(
            "slack.oauth.enabled=true", "slack.oauth.scopes=commands",
            "slack.oauth.error-redirect-url:http://localhost:8080/installation/error",
            "slack.oauth.success-redirect-url:http://localhost:8080/installation/success"
        )
        .withConfiguration(
            AutoConfigurations.of(
                BaseAutoConfiguration::class.java, SlackCredentialsAutoConfiguration::class.java,
                InstallationEndpointAutoConfiguration::class.java,
                InstallationStoreAutoConfiguration::class.java,
                WebMvcAutoConfiguration::class.java
            )
        )

    class ContextBeans {
        var calls = 0
        val received = mutableListOf<String>()
        var unitCalls = 0

        @Bean
        fun independent() = InstallationHandler<Unit> { _, _ -> unitCalls++ }

        @Bean
        fun provider() = InstallationContextProvider<String> { request ->
            calls++
            request.getParameter("tenant")
        }

        @Bean
        fun handler() = InstallationHandler<String> { _, tenant -> received.add(tenant) }
    }

    class NumericHandler {
        @Bean
        fun numericHandler() = InstallationHandler<Long> { _, _ -> }
    }

    @Test
    fun capturesContextOnlyWhenInstallationStarts() {
        val slack = mockk<Slack>()
        every { slack.methods().oauthV2Access(any<OAuthV2AccessRequest>()) } returns OAuthV2AccessResponse().apply {
            isOk = true
            team = OAuthV2AccessResponse.Team().also { it.id = "T1" }
            accessToken = "token"
            appId = "A1"
            botUserId = "B1"
            authedUser = OAuthV2AccessResponse.AuthedUser().also { it.id = "U1" }
        }
        contextRunner.withBean(Slack::class.java, { slack }).withUserConfiguration(ContextBeans::class.java).run {
            val beans = it.getBean(ContextBeans::class.java)
            Assertions.assertEquals(0, beans.calls)
            val request = MockHttpServletRequest().apply { setParameter("tenant", "acme") }
            val endpoint = it.getBean(InstallationEndpoint::class.java)
            val url = requireNotNull(endpoint.install(request).headers.location)
            val state = UriComponentsBuilder.fromUri(url).build().queryParams.getFirst("state")
            endpoint.onInstall("code", state, request.session)
            Assertions.assertEquals(listOf("acme"), beans.received)
            Assertions.assertEquals(1, beans.unitCalls)
            Assertions.assertEquals(1, beans.calls)
        }
    }

    @Test
    fun typedHandlerRequiresMatchingProvider() {
        val runner = contextRunner.withUserConfiguration(NumericHandler::class.java)
        runner.run {
            Assertions.assertTrue(it.startupFailure?.message.orEmpty().contains("InstallationHandler<java.lang.Long>"))
        }
        runner.withUserConfiguration(ContextBeans::class.java).run {
            Assertions.assertTrue(it.startupFailure?.message.orEmpty().contains("InstallationHandler<java.lang.Long>"))
        }
    }

    @DisplayName("InstallationBroker Registration")
    @Test
    fun installationBrokerRegistration() {
        contextRunner.run {
            Assertions.assertDoesNotThrow { it.getBean(InstallationEndpoint::class.java) }
        }
    }
}
