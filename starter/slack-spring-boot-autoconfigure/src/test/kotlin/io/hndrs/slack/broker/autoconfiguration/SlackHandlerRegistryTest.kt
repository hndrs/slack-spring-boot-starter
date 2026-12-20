package io.hndrs.slack.broker.autoconfiguration

import com.slack.api.Slack
import com.slack.api.methods.MethodsClient
import io.hndrs.slack.broker.annotation.SlackCommand
import io.hndrs.slack.broker.command.CommandEndpoint
import io.hndrs.slack.broker.command.CommandHandler
import io.hndrs.slack.broker.command.SlashCommand
import io.hndrs.slack.broker.command.UnknownCommandHandler
import io.hndrs.slack.broker.store.team.InMemoryTeamStore
import io.hndrs.slack.broker.store.team.Team
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.aop.framework.ProxyFactory
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.test.context.runner.WebApplicationContextRunner
import org.springframework.core.annotation.Order
import org.springframework.http.HttpHeaders
import java.util.function.Supplier

class SlackHandlerRegistryTest {
    class LazyHandler {
        var invoked = false
        @SlackCommand("/probe")
        fun probe() { invoked = true }
    }

    @Test
    fun lazyCommandIsDiscoveredWithoutInstantiation() {
        context.withBean("probe", LazyHandler::class.java, Supplier { LazyHandler() }, { it.isLazyInit = true })
            .withPropertyValues("slack.command-endpoint.unknown-command.enabled=false")
            .run {
                assertTrue(!it.beanFactory.containsSingleton("probe"))
                it.getBean(InMemoryTeamStore::class.java).put(Team("T", null, "test"))
                val command = SlashCommand("", "T", "", "", "", "", "", "/probe", "", "", "", null, null, "")
                it.getBean(CommandEndpoint::class.java).receiveCommand(command, HttpHeaders.EMPTY)
                assertTrue(it.getBean(LazyHandler::class.java).invoked)
            }
    }

    private val context = WebApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(BaseAutoConfiguration::class.java, CommandEndpointAutoConfiguration::class.java))
        .withBean(InMemoryTeamStore::class.java)

    open class Commands : CommandHandler {
        val calls = mutableListOf<String>()
        var client: MethodsClient? = null

        override fun supportsCommand(slashCommand: SlashCommand) = slashCommand.command == "/hello"
        override fun order() = 10
        override fun onSlashCommand(slashCommand: SlashCommand, headers: HttpHeaders, team: Team) {
            calls.add("interface")
        }

        @SlackCommand("/hello")
        @Order(5)
        open fun greet(command: SlashCommand, team: Team, methods: MethodsClient, headers: HttpHeaders) {
            calls.add("${command.text} ${team.teamId} ${headers.getFirst("test")}")
            client = methods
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
                val team = Team("T", null, "token")
                it.getBean(InMemoryTeamStore::class.java).put(team)
                val endpoint = it.getBean(CommandEndpoint::class.java)
                val command = SlashCommand("", "T", "", "", "", "", "", "/hello", "hi", "", "", null, null, "")
                val headers = HttpHeaders().apply { set("test", "value") }
                endpoint.receiveCommand(command, headers)
                assertEquals(listOf("hi T value", "interface"), commands.calls)
                assertSame(methods, commands.client)
                verify(exactly = 0) { fallback.onUnknownCommand(any(), any(), any()) }
                endpoint.receiveCommand(command.copy(command = "/missing"), headers)
                verify(exactly = 1) { fallback.onUnknownCommand(any(), any(), any()) }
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
