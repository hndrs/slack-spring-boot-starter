package io.hndrs.slack.broker.autoconfiguration

import io.hndrs.slack.broker.autoconfiguration.credentials.ApplicationCredentials
import io.hndrs.slack.broker.autoconfiguration.credentials.ApplicationCredentialsException
import io.hndrs.slack.broker.autoconfiguration.credentials.CredentialsProvider
import io.hndrs.slack.broker.store.event.InMemoryEventStore
import io.hndrs.slack.broker.store.team.InMemoryTeamStore
import java.util.function.Supplier
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.test.context.runner.WebApplicationContextRunner
import org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration

class SigningSecretTests {
    private val context = WebApplicationContextRunner()
        .withBean(InMemoryEventStore::class.java)
        .withBean(InMemoryTeamStore::class.java)
        .withConfiguration(
            AutoConfigurations.of(
                BaseAutoConfiguration::class.java, CommandEndpointAutoConfiguration::class.java,
                EventEndpointAutoConfiguration::class.java, InteractiveComponentAutoConfiguration::class.java,
                InstallationEndpointAutoConfiguration::class.java, WebMvcAutoConfiguration::class.java,
            )
        )

    @Test
    fun signingAloneIsEnoughForMvc() {
        context.withPropertyValues("slack.application.signing-secret=only").run { assertNull(it.startupFailure) }
    }

    @Test
    fun missingSigningSecretIsRejected() {
        context.run { assertCredentialFailure(it.startupFailure) }
    }

    private fun assertCredentialFailure(failure: Throwable?) {
        assertTrue(generateSequence(failure) { it.cause }.any { it is ApplicationCredentialsException })
    }

    @Test
    fun blankSigningSecretIsRejected() {
        context.withPropertyValues("slack.application.signing-secret=  ").run {
            assertCredentialFailure(it.startupFailure)
        }
    }

    @Test
    fun oauthRequiresClientCredentials() {
        context.withPropertyValues(
            "slack.application.signing-secret=only",
            "slack.installation-endpoint.error-redirect-url=https://example.org/error",
            "slack.installation-endpoint.success-redirect-url=https://example.org/ok",
        ).run {
            assertCredentialFailure(it.startupFailure)
        }
    }

    @Test
    fun oauthCannotUseCredentialsFromAnotherApp() {
        val provider = object : CredentialsProvider {
            override fun signingSecret() = "first"
            override fun applicationCredentials() = ApplicationCredentials("id", "secret", "second")
        }
        context.withBean(CredentialsProvider::class.java, Supplier { provider })
            .withPropertyValues(
                "slack.installation-endpoint.error-redirect-url=https://example.org/error",
                "slack.installation-endpoint.success-redirect-url=https://example.org/ok",
            ).run { assertCredentialFailure(it.startupFailure) }
    }

    @Test
    fun customProviderIsOnlyReadOnceForMvc() {
        var calls = 0
        val provider = object : CredentialsProvider {
            override fun applicationCredentials(): ApplicationCredentials {
                calls++
                return ApplicationCredentials("id", "secret", "signed")
            }
        }
        context.withBean(CredentialsProvider::class.java, Supplier { provider }).run {
            assertNull(it.startupFailure)
            assertEquals(1, calls)
        }
    }
}
