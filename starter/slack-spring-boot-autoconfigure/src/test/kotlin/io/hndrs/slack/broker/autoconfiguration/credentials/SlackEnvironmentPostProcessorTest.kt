package io.hndrs.slack.broker.autoconfiguration.credentials

import io.hndrs.slack.broker.autoconfiguration.SlackCredentialsAutoConfiguration
import io.hndrs.slack.broker.credentials.OAuthCredentialsProvider
import io.hndrs.slack.broker.credentials.SigningSecretProvider
import io.hndrs.slack.broker.credentials.SlackCredentialException
import io.hndrs.slack.broker.installation.SlackWorkspaceResolver
import java.nio.file.Files
import java.nio.file.Path
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.springframework.beans.factory.BeanCreationException
import org.springframework.boot.SpringApplication
import org.springframework.boot.WebApplicationType
import org.springframework.core.env.MapPropertySource
import org.springframework.core.env.StandardEnvironment
import org.springframework.core.env.SystemEnvironmentPropertySource

class SlackEnvironmentPostProcessorTest {
    @TempDir
    lateinit var home: Path

    private fun start(
        vararg args: String,
        variables: Map<String, Any> = emptyMap(),
        system: Map<String, Any> = emptyMap(),
    ) =
        SpringApplication(SlackCredentialsAutoConfiguration::class.java).apply {
            setWebApplicationType(WebApplicationType.NONE)
            setEnvironment(StandardEnvironment().apply {
                propertySources.replace("systemEnvironment", SystemEnvironmentPropertySource("systemEnvironment", variables))
                propertySources.replace("systemProperties", MapPropertySource("systemProperties", system + ("user.home" to home.toString())))
            })
        }.run("--spring.config.location=optional:${home.toUri()}", *args)

    private fun writeCredentials() {
        Files.createDirectory(home.resolve(".slack"))
        Files.writeString(
            home.resolve(".slack/credentials"),
            """
            slack.application.signing-secret=local
            slack.application.team-id=T1
            slack.application.bot-token=local-token
            server.port=12345
            """.trimIndent()
        )
    }

    @Test
    fun localFileIsRestrictedToCredentialsAndTokenIsScoped() {
        writeCredentials()
        start().use {
            assertNull(it.environment.getProperty("server.port"))
            assertEquals("local", it.getBean(SigningSecretProvider::class.java).signingSecret())
            val resolver = it.getBean(SlackWorkspaceResolver::class.java)
            assertEquals("local-token", resolver.resolve("T1").credentials.accessToken)
            assertThrows(SlackCredentialException::class.java) { resolver.resolve("T2") }
        }
    }

    @Test
    fun environmentOverridesApplicationAndFileButCommandLineWins() {
        writeCredentials()
        Files.writeString(home.resolve("application.properties"), "slack.application.signing-secret=app")
        start().use { assertEquals("app", it.getBean(SigningSecretProvider::class.java).signingSecret()) }
        val variables = mapOf(
            "SLACK_APP_SIGNING_SECRET" to "ci", "SLACK_APP_CLIENT_ID" to "id", "SLACK_APP_CLIENT_SECRET" to "secret",
            "SLACK_TEAM_ID" to "T2", "SLACK_BOT_TOKEN" to "ci-token",
        )
        start(variables = variables).use {
            assertEquals("ci", it.getBean(SigningSecretProvider::class.java).signingSecret())
            val oauth = it.getBean(OAuthCredentialsProvider::class.java).credentials()
            assertEquals("id", oauth.clientId)
            assertEquals("secret", oauth.clientSecret)
            assertEquals("ci-token", it.getBean(SlackWorkspaceResolver::class.java).resolve("T2").credentials.accessToken)
        }
        val system = mapOf("slack.application.signing-secret" to "jvm")
        start(variables = variables, system = system).use {
            assertEquals("jvm", it.getBean(SigningSecretProvider::class.java).signingSecret())
        }
        start("--slack.application.signing-secret=cli", variables = variables, system = system).use {
            assertEquals("cli", it.getBean(SigningSecretProvider::class.java).signingSecret())
        }
    }

    @Test
    fun partialDeploymentCannotReuseLocalToken() {
        writeCredentials()
        val failure = assertThrows(BeanCreationException::class.java) {
            start(variables = mapOf("SLACK_TEAM_ID" to "T2")).close()
        }
        assertInstanceOf(SlackCredentialException::class.java, failure.mostSpecificCause)
    }

    @Test
    fun globalSwitchSkipsFileAndAliases() {
        writeCredentials()
        start("--slack.enabled=false", variables = mapOf("SLACK_APP_SIGNING_SECRET" to "ci")).use {
            assertNull(it.environment.getProperty("slack.application.signing-secret"))
            assertNull(it.environment.getProperty("slack.application.bot-token"))
        }
    }

    @Test
    fun fileIsOptionalAndCanBeDisabled() {
        start().use { assertNull(it.environment.getProperty("slack.application.signing-secret")) }
        writeCredentials()
        start("--slack.credentials.file.enabled=false").use {
            assertNull(it.environment.getProperty("slack.application.signing-secret"))
            assertNull(it.environment.getProperty("slack.application.bot-token"))
        }
    }
}
