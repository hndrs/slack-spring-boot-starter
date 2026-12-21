package io.hndrs.slack.broker.autoconfiguration

import com.slack.api.Slack
import io.hndrs.slack.broker.command.CommandEndpoint
import io.hndrs.slack.broker.credentials.SigningSecretProvider
import io.hndrs.slack.broker.event.http.EventEndpoint
import io.hndrs.slack.broker.installation.InstallationEndpoint
import io.hndrs.slack.broker.installation.SlackWorkspaceResolver
import io.hndrs.slack.broker.interactive.InteractiveComponentBroker
import io.hndrs.slack.broker.receiver.SlackLoggingInterceptor
import io.hndrs.slack.broker.store.event.EventStore
import io.hndrs.slack.broker.store.installation.InstallationStore
import java.time.Duration
import java.util.function.Supplier
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.boot.test.context.runner.WebApplicationContextRunner
import org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration
import org.springframework.context.ApplicationContext
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping

class SlackAutoConfigurationTest {
    private val starter = AutoConfigurations.of(
        BaseAutoConfiguration::class.java, SlackCredentialsAutoConfiguration::class.java,
        EventStoreAutoConfiguration::class.java, InstallationStoreAutoConfiguration::class.java,
        UserStoreAutoConfiguration::class.java, CommandEndpointAutoConfiguration::class.java,
        EventEndpointAutoConfiguration::class.java, InteractiveComponentAutoConfiguration::class.java,
        InstallationEndpointAutoConfiguration::class.java,
    )
    private val web = WebApplicationContextRunner().withConfiguration(starter)
        .withConfiguration(AutoConfigurations.of(WebMvcAutoConfiguration::class.java))

    private fun paths(context: ApplicationContext) =
        context.getBean(RequestMappingHandlerMapping::class.java).handlerMethods.keys.flatMap { it.patternValues }.toSet()

    @Test
    fun globalSwitchDisablesStarter() {
        web.withPropertyValues("slack.enabled=false", "slack.oauth.enabled=true", "slack.store.user.type=memory").run {
            assertNull(it.startupFailure)
            for (type in listOf(Slack::class.java, SigningSecretProvider::class.java, SlackHandlerRegistry::class.java,
                EventStore::class.java, InstallationStore::class.java, InstallationEndpoint::class.java)) {
                assertTrue(it.getBeanNamesForType(type).isEmpty(), type.name)
            }
            assertTrue(paths(it).isEmpty())
        }
    }

    @Test
    fun nonWebApplicationsDiscoverBothHandlerStylesWithoutControllers() {
        ApplicationContextRunner().withConfiguration(starter)
            .withPropertyValues("slack.logging.enabled=false", "slack.oauth.enabled=true")
            .withBean(SlackHandlerRegistryTest.Commands::class.java)
            .run {
                assertNull(it.startupFailure)
                for (type in listOf(CommandEndpoint::class.java, EventEndpoint::class.java,
                    InteractiveComponentBroker::class.java, InstallationEndpoint::class.java, SlackLoggingInterceptor::class.java)) {
                    assertTrue(it.getBeanNamesForType(type).isEmpty(), type.name)
                }
                assertEquals(2, it.getBean(SlackHandlerRegistry::class.java).commands.size)
                assertFalse(it.getBean(BaseConfigurationProperties::class.java).logging.enabled)
            }
    }

    @Test
    fun inboundEndpointsCanBeSwitchedOffWithoutProvidingSecrets() {
        web.withPropertyValues(
            "slack.commands.enabled=false", "slack.events.enabled=false", "slack.interactivity.enabled=false"
        ).run {
            assertNull(it.startupFailure)
            assertTrue(paths(it).isEmpty())
        }
    }

    @Test
    fun replacementControllerKeepsExactlyOneMapping() {
        val replacement = CommandEndpoint(emptyList(), SlackWorkspaceResolver.singleWorkspace("T", "token"))
        web.withPropertyValues("slack.application.signing-secret=signed", "slack.events.enabled=false")
            .withBean("customCommands", CommandEndpoint::class.java, Supplier { replacement })
            .run {
                assertNull(it.startupFailure)
                assertEquals(replacement, it.getBean(CommandEndpoint::class.java))
                assertEquals(setOf("/commands", "/interactive-components"), paths(it))
            }
    }

    @Test
    fun configuredPathsReplaceAllDefaultMappings() {
        web.withPropertyValues(
            "slack.application.signing-secret=signed", "slack.application.client-id=id", "slack.application.client-secret=secret",
            "slack.commands.path=/bot/commands", "slack.interactivity.path=/bot/actions", "slack.events.path=/bot/events",
            "slack.oauth.enabled=true", "slack.oauth.path=/bot/oauth", "slack.oauth.install-path=/bot/install", "slack.oauth.scopes=commands",
            "slack.oauth.success-redirect-url=https://example.com/ok", "slack.oauth.error-redirect-url=https://example.com/error",
            "slack.store.event.capacity=42", "slack.store.event.ttl=2m",
        ).run {
            assertNull(it.startupFailure)
            assertEquals(setOf("/bot/commands", "/bot/actions", "/bot/events", "/bot/oauth", "/bot/install"), paths(it))
            val properties = it.getBean(EventStoreProperties::class.java)
            assertEquals(42, properties.capacity)
            assertEquals(Duration.ofMinutes(2), properties.ttl)
        }
    }

    @Test
    fun enabledOAuthRequiresScopes() {
        web.withPropertyValues(
            "slack.application.signing-secret=signed", "slack.oauth.enabled=true",
            "slack.application.client-id=id", "slack.application.client-secret=secret",
        ).run {
            val cause = generateSequence(it.startupFailure) { failure -> failure.cause }.last()
            assertTrue(cause.message.orEmpty().contains("slack.oauth.scopes"))
        }
    }

    @Test
    fun oauthOnlyNeedsClientCredentialsAndScopes() {
        web.withPropertyValues(
            "slack.commands.enabled=false", "slack.interactivity.enabled=false", "slack.events.enabled=false",
            "slack.application.client-id=id", "slack.application.client-secret=secret",
            "slack.oauth.enabled=true", "slack.oauth.scopes=commands,chat:write",
        ).run {
            assertNull(it.startupFailure)
            assertEquals(setOf("/slack/install", "/slack/oauth/callback"), paths(it))
        }
    }
}
