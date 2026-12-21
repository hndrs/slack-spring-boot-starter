package io.hndrs.slack.broker.autoconfiguration

import io.hndrs.slack.broker.credentials.BotCredentials
import io.hndrs.slack.broker.credentials.OAuthCredentials
import io.hndrs.slack.broker.credentials.OAuthCredentialsProvider
import io.hndrs.slack.broker.credentials.SigningSecretProvider
import io.hndrs.slack.broker.credentials.SlackCredentialException
import io.hndrs.slack.broker.installation.Installation
import io.hndrs.slack.broker.installation.InstallationEndpoint
import io.hndrs.slack.broker.installation.SlackWorkspaceResolver
import io.hndrs.slack.broker.store.event.InMemoryEventStore
import io.hndrs.slack.broker.store.installation.InMemoryInstallationStore
import io.hndrs.slack.broker.store.team.Team
import java.time.Instant
import java.util.function.Supplier
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.test.context.runner.WebApplicationContextRunner
import org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration

class SigningSecretTests {
    private val context = WebApplicationContextRunner()
        .withBean(InMemoryEventStore::class.java)
        .withBean(InMemoryInstallationStore::class.java)
        .withConfiguration(
            AutoConfigurations.of(
                BaseAutoConfiguration::class.java, SlackCredentialsAutoConfiguration::class.java, CommandEndpointAutoConfiguration::class.java,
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
        assertTrue(generateSequence(failure) { it.cause }.any { it is SlackCredentialException })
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
            "slack.oauth.enabled=true", "slack.oauth.scopes=commands",
            "slack.oauth.error-redirect-url=https://example.org/error",
            "slack.oauth.success-redirect-url=https://example.org/ok",
        ).run {
            assertCredentialFailure(it.startupFailure)
        }
    }

    @Test
    fun customSigningSecretIsReadOnceWithoutCallingOAuth() {
        var calls = 0
        val signing = SigningSecretProvider { calls++; "signed" }
        context.withBean(SigningSecretProvider::class.java, Supplier { signing })
            .withBean(OAuthCredentialsProvider::class.java, Supplier { OAuthCredentialsProvider { error("unused") } })
            .run {
                assertNull(it.startupFailure)
                assertEquals(1, calls)
            }
    }

    @Test
    fun customOAuthOnlySuppliesClientCredentials() {
        val provider = OAuthCredentialsProvider { OAuthCredentials("id", "from-vault") }
        context.withBean(OAuthCredentialsProvider::class.java, Supplier { provider })
            .withPropertyValues(
                "slack.application.signing-secret=signed",
                "slack.oauth.enabled=true", "slack.oauth.scopes=commands",
                "slack.oauth.error-redirect-url=https://example.org/error",
                "slack.oauth.success-redirect-url=https://example.org/ok",
            ).run {
                assertNull(it.startupFailure)
                assertEquals(1, it.getBeansOfType(InstallationEndpoint::class.java).size)
                assertEquals(provider, it.getBean(OAuthCredentialsProvider::class.java))
            }
    }

    @Test
    fun applicationPropertiesSupplyIndependentDefaults() {
        context.withPropertyValues(
            "slack.application.client-id=id", "slack.application.client-secret=from-env", "slack.application.signing-secret=signed"
        ).run {
            assertEquals("signed", it.getBean(SigningSecretProvider::class.java).signingSecret())
            val credentials = it.getBean(OAuthCredentialsProvider::class.java).credentials()
            assertEquals("id", credentials.clientId)
            assertEquals("from-env", credentials.clientSecret)
            assertFalse(credentials.toString().contains("from-env"))
        }
    }

    @Test
    fun incompleteOAuthCredentialsAreRejected() {
        assertThrows(SlackCredentialException::class.java) { OAuthCredentials("id", " ") }
        assertThrows(SlackCredentialException::class.java) { OAuthCredentials(" ", "secret") }
    }

    @Test
    fun defaultResolverUsesCurrentInstallationAndPreservesMetadata() {
        context.withPropertyValues("slack.application.signing-secret=signed").run {
            val store = it.getBean(InMemoryInstallationStore::class.java)
            val resolver = it.getBean(SlackWorkspaceResolver::class.java)
            val installation = Installation(Team("T", "workspace"), BotCredentials("old"), "A1", "B1", "U1", Instant.EPOCH, emptySet())
            store.save(installation)
            assertEquals(installation, resolver.resolve("T"))
            store.save(installation.copy(credentials = BotCredentials("rotated")))
            assertEquals("rotated", resolver.resolve("T").credentials.accessToken)
        }
    }

    @Test
    fun staticTokenRequiresBothProperties() {
        for (setting in listOf("team-id=T", "bot-token=token", "team-id=", "bot-token=")) {
            context.withPropertyValues("slack.application.signing-secret=signed", "slack.application.$setting").run {
                assertCredentialFailure(it.startupFailure)
            }
        }
    }

    @Test
    fun customWorkspaceResolverOverridesStaticConfiguration() {
        val provider = SlackWorkspaceResolver.singleWorkspace("T", "custom")
        context.withBean(SlackWorkspaceResolver::class.java, Supplier { provider })
            .withPropertyValues("slack.application.signing-secret=signed", "slack.application.team-id=T")
            .run { assertEquals(provider, it.getBean(SlackWorkspaceResolver::class.java)) }
    }
}
