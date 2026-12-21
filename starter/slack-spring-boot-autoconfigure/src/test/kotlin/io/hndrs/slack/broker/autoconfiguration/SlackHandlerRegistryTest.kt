package io.hndrs.slack.broker.autoconfiguration

import com.slack.api.Slack
import com.slack.api.methods.MethodsClient
import io.hndrs.slack.broker.SlackContext
import io.hndrs.slack.broker.SlackInterceptor
import io.hndrs.slack.broker.annotation.SlackCommand
import io.hndrs.slack.broker.command.CommandEndpoint
import io.hndrs.slack.broker.command.CommandHandler
import io.hndrs.slack.broker.command.SlashCommand
import io.hndrs.slack.broker.command.UnknownCommandHandler
import io.hndrs.slack.broker.credentials.BotCredentials
import io.hndrs.slack.broker.installation.ConfiguredWorkspace
import io.hndrs.slack.broker.installation.Installation
import io.hndrs.slack.broker.installation.SlackWorkspace
import io.hndrs.slack.broker.installation.SlackWorkspaceResolver
import io.hndrs.slack.broker.store.installation.InMemoryInstallationStore
import io.hndrs.slack.broker.store.team.Team
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.time.Instant
import java.util.function.Supplier
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.aop.framework.ProxyFactory
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.test.context.runner.WebApplicationContextRunner
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.http.HttpHeaders

class SlackHandlerRegistryTest {
    private val grant = Installation(Team("T"), BotCredentials("token"), "A1", "B1", "U1", Instant.EPOCH, setOf("commands"))

    class GrantHandler {
        var received: Installation? = null

        @SlackCommand("/grant")
        fun accept(installation: Installation) {
            received = installation
        }
    }

    @Test
    fun onlyOAuthGrantsMatchInstallationParameters() {
        val handler = GrantHandler()
        val fallback = mockk<UnknownCommandHandler>(relaxed = true)
        val command = SlashCommand("", "T", "", "", "", "", "", "/grant", "", "", "", null, null, "")
        val runner = context.withBean(GrantHandler::class.java, Supplier { handler })
            .withBean(UnknownCommandHandler::class.java, Supplier { fallback })
        runner.withPropertyValues("slack.application.team-id=T", "slack.application.bot-token=static").run {
            it.getBean(CommandEndpoint::class.java).receiveCommand(command, HttpHeaders.EMPTY)
            assertEquals(null, handler.received)
            verify(exactly = 1) { fallback.onUnknownCommand(any(), any(), any()) }
        }
        runner.run {
            it.getBean(InMemoryInstallationStore::class.java).save(grant)
            it.getBean(CommandEndpoint::class.java).receiveCommand(command, HttpHeaders.EMPTY)
            assertSame(grant, handler.received)
            verify(exactly = 1) { fallback.onUnknownCommand(any(), any(), any()) }
        }
    }

    class LazyHandler {
        var invoked = false
        @SlackCommand("/probe")
        fun probe() { invoked = true }
    }

    @Test
    fun customResolverSuppliesAnOAuthGrantWithoutAStoredInstallation() {
        val handler = GrantHandler()
        val requests = mutableListOf<String>()
        val resolver = SlackWorkspaceResolver { id ->
            requests.add(id)
            grant
        }
        context.withBean(GrantHandler::class.java, Supplier { handler })
            .withBean(SlackWorkspaceResolver::class.java, Supplier { resolver })
            .run {
                val command = SlashCommand("", "T", "", "", "", "", "", "/grant", "", "", "", null, null, "")
                it.getBean(CommandEndpoint::class.java).receiveCommand(command, HttpHeaders.EMPTY)
                assertEquals(listOf("T"), requests)
                assertSame(grant, handler.received)
            }
    }

    @Test
    fun lazyCommandIsDiscoveredWithoutInstantiation() {
        context.withBean("probe", LazyHandler::class.java, Supplier { LazyHandler() }, { it.isLazyInit = true })
            .withPropertyValues("slack.commands.unknown-command.enabled=false")
            .run {
                assertTrue(!it.beanFactory.containsSingleton("probe"))
                it.getBean(InMemoryInstallationStore::class.java).save(grant)
                val command = SlashCommand("", "T", "", "", "", "", "", "/probe", "", "", "", null, null, "")
                it.getBean(CommandEndpoint::class.java).receiveCommand(command, HttpHeaders.EMPTY)
                assertTrue(it.getBean(LazyHandler::class.java).invoked)
            }
    }

    private val context = WebApplicationContextRunner()
        .withConfiguration(
            AutoConfigurations.of(
                BaseAutoConfiguration::class.java,
                SlackCredentialsAutoConfiguration::class.java,
                CommandEndpointAutoConfiguration::class.java,
            )
        )
        .withBean(InMemoryInstallationStore::class.java)

    open class Commands : CommandHandler {
        val calls = mutableListOf<String>()
        var client: MethodsClient? = null
        var received: SlackWorkspace? = null

        override fun supportsCommand(slashCommand: SlashCommand) = slashCommand.command == "/hello"
        override fun order() = 10
        override fun onSlashCommand(slashCommand: SlashCommand, headers: HttpHeaders, workspace: SlackWorkspace) {
            calls.add("interface")
        }

        @SlackCommand("/hello")
        @Order(5)
        open fun greet(command: SlashCommand, team: Team, methods: MethodsClient, headers: HttpHeaders, workspace: SlackWorkspace) {
            assertSame(team, workspace.team)
            received = workspace
            calls.add("${command.text} ${team.id} ${headers.getFirst("test")}")
            client = methods
        }
    }

    @Test
    fun springOrdersInterceptorsAndAVetoSkipsTheUnknownCommandResponse() {
        val calls = mutableListOf<Int>()
        class Gate(private val priority: Int) : SlackInterceptor, Ordered {
            override fun getOrder() = priority
            override fun preHandle(context: SlackContext): Boolean {
                calls.add(priority)
                return priority == 1
            }
        }
        val fallback = mockk<UnknownCommandHandler>(relaxed = true)
        context.withBean("second", Gate::class.java, Supplier { Gate(2) })
            .withBean("first", Gate::class.java, Supplier { Gate(1) })
            .withBean(UnknownCommandHandler::class.java, Supplier { fallback })
            .withBean(SlackWorkspaceResolver::class.java, Supplier { SlackWorkspaceResolver.singleWorkspace("T", "token") })
            .run {
                val command = SlashCommand("", "T", "", "", "", "", "", "/missing", "hi", "", "", null, null, "")
                it.getBean(CommandEndpoint::class.java).receiveCommand(command, HttpHeaders.EMPTY)
                assertEquals(listOf(1, 2), calls)
                verify(exactly = 0) { fallback.onUnknownCommand(any(), any(), any()) }
            }
    }

    @Test
    fun mixedHandlersUseTheSameOrderingAndFallback() {
        val commands = Commands()
        val proxy = ProxyFactory(commands).apply { isProxyTargetClass = true }.proxy as Commands
        val methods = mockk<MethodsClient>()
        val slack = mockk<Slack> { every { methods("token") } returns methods }
        val fallback = mockk<UnknownCommandHandler>(relaxed = true)
        context.withBean(Commands::class.java, Supplier { proxy })
            .withBean(Slack::class.java, Supplier { slack })
            .withBean(UnknownCommandHandler::class.java, Supplier { fallback })
            .run {
                val installation = grant
                it.getBean(InMemoryInstallationStore::class.java).save(installation)
                val endpoint = it.getBean(CommandEndpoint::class.java)
                val command = SlashCommand("", "T", "", "", "", "", "", "/hello", "hi", "", "", null, null, "")
                val headers = HttpHeaders().apply { set("test", "value") }
                endpoint.receiveCommand(command, headers)
                assertEquals(listOf("hi T value", "interface"), commands.calls)
                assertSame(methods, commands.client)
                assertSame(installation, commands.received)
                verify(exactly = 0) { fallback.onUnknownCommand(any(), any(), any()) }
                endpoint.receiveCommand(command.copy(command = "/missing"), headers)
                verify(exactly = 1) { fallback.onUnknownCommand(any(), any(), any()) }
            }
    }

    @Test
    fun customWorkspaceResolverNeedsNoInstallationAndResolvesPerRequest() {
        val commands = Commands()
        val methods = mockk<MethodsClient>()
        val slack = mockk<Slack> {
            every { methods("token-T1") } returns methods
            every { methods("token-T2") } returns methods
        }
        val requests = mutableListOf<String>()
        val resolver = SlackWorkspaceResolver { id ->
            requests.add(id)
            ConfiguredWorkspace(Team(id, "Workspace $id"), BotCredentials("token-$id"))
        }
        context.withBean(Commands::class.java, Supplier { commands })
            .withBean(Slack::class.java, Supplier { slack })
            .withBean(SlackWorkspaceResolver::class.java, Supplier { resolver })
            .run {
                val endpoint = it.getBean(CommandEndpoint::class.java)
                for (id in listOf("T1", "T2")) {
                    val command = SlashCommand("", id, "", "", "", "", "", "/hello", "hi", "", "", null, null, "")
                    endpoint.receiveCommand(command, HttpHeaders.EMPTY)
                }
                assertEquals(listOf("T1", "T2"), requests)
                verify(exactly = 1) { slack.methods("token-T1") }
                verify(exactly = 1) { slack.methods("token-T2") }
                assertSame(methods, commands.client)
                assertTrue(commands.received is ConfiguredWorkspace)
                assertEquals(Team("T2", "Workspace T2"), commands.received?.team)
            }
    }

    class Invalid {
        @SlackCommand("/bad")
        fun bad(value: String) = value
    }

    @Test
    fun invalidSignatureFailsStartup() {
        context.withBean(Invalid::class.java).run {
            assertTrue(it.startupFailure.toString().contains("Slack handler"))
        }
    }
}
