package io.hndrs.slack.broker.broker

import com.slack.api.Slack
import io.hndrs.slack.broker.command.CommandEndpoint
import io.hndrs.slack.broker.command.CommandHandler
import io.hndrs.slack.broker.command.SlashCommand
import io.hndrs.slack.broker.command.UnknownCommandHandler
import io.hndrs.slack.broker.extensions.sample
import io.hndrs.slack.broker.installation.Installation
import io.hndrs.slack.broker.installation.SlackWorkspace
import io.hndrs.slack.broker.installation.SlackWorkspaceResolver
import io.hndrs.slack.broker.sample
import io.hndrs.slack.broker.store.installation.InMemoryInstallationStore
import io.mockk.every
import io.mockk.mockk
import java.util.concurrent.atomic.AtomicInteger
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.http.HttpHeaders

@DisplayName("Command Broker Tests")
class CommandEndpointTests {

    @Test
    @DisplayName("exceptions are thrown at the end of the execution")
    fun shouldThrow() {
        val installationStore = InMemoryInstallationStore()
        installationStore.save(Installation.sample("TestId"))
        val sampleEvent = SlashCommand.sample().copy(teamId = "TestId")
        Assertions.assertThrows(Exception::class.java) {
            CommandEndpoint(listOf(ShouldThrowHandler(), ShouldThrowHandler()), SlackWorkspaceResolver.fromStore(installationStore), mockk()).receiveCommand(
                sampleEvent,
                HttpHeaders.EMPTY
            )
        }
    }

    class ShouldThrowHandler : CommandHandler {
        override fun onSlashCommand(slashCommand: SlashCommand, headers: HttpHeaders, workspace: SlackWorkspace) {
            error("Simulated error")
        }

        override fun shouldThrowException(exception: Exception): Boolean {
            return true
        }
    }

    @Test
    @DisplayName("Broker Test")
    fun brokerTest() {
        val installationStore = InMemoryInstallationStore()

        installationStore.save(Installation.sample("TestId"))

        val slack = mockk<Slack> {
            every { methods(any(), any()) } returns mockk()
        }

        val successReceiver = SuccessHandler()
        val errorReceiver = ErrorHandler()
        val mismatchReceiver = Unknown()

        CommandEndpoint(listOf(successReceiver, errorReceiver), SlackWorkspaceResolver.fromStore(installationStore))
            .receiveCommand(SlashCommand.sample().copy(teamId = "TestId"), HttpHeaders.EMPTY)

        CommandEndpoint(listOf(), SlackWorkspaceResolver.fromStore(installationStore), mismatchReceiver)
            .receiveCommand(SlashCommand.sample().copy(teamId = "TestId"), HttpHeaders.EMPTY)

        Assertions.assertTrue(successReceiver.executed)
        Assertions.assertTrue(errorReceiver.executed)
        Assertions.assertTrue(mismatchReceiver.executed)
    }

    @Test
    @DisplayName("Broker Test Without Metrics")
    fun brokerTestWithoutMetrics() {
        val installationStore = InMemoryInstallationStore()

        installationStore.save(Installation.sample("TestId"))

        val successReceiver = SuccessHandler()
        val errorReceiver = ErrorHandler()

        CommandEndpoint(listOf(successReceiver, errorReceiver), SlackWorkspaceResolver.fromStore(installationStore), mockk(relaxed = true))
            .receiveCommand(SlashCommand.sample().copy(teamId = "TestId"), HttpHeaders.EMPTY)

        Assertions.assertTrue(successReceiver.executed)
        Assertions.assertTrue(errorReceiver.executed)
    }

    @Test
    @DisplayName("Test Command Receiver order")
    fun testCommandReceiverExecutionOrder() {
        val atomic = AtomicInteger(0)
        val first = FirstCommandHandler(atomic)
        val second = SecondCommandHandler(atomic)
        val third = ThirdCommandHandler(atomic)
        val event = SlashCommand.sample().copy(teamId = "TestTeamId")
        val store = InMemoryInstallationStore()
        store.save(Installation.sample("TestTeamId"))

        CommandEndpoint(listOf(third, second, first), SlackWorkspaceResolver.fromStore(store), mockk())
            .receiveCommand(event, HttpHeaders.EMPTY)

        Assertions.assertEquals(0, first.currentOrder)
        Assertions.assertEquals(1, second.currentOrder)
        Assertions.assertEquals(2, third.currentOrder)
    }

    class FirstCommandHandler(private val current: AtomicInteger) : CommandHandler {
        var currentOrder: Int? = null

        override fun order(): Int {
            return 1
        }

        override fun onSlashCommand(slashCommand: SlashCommand, headers: HttpHeaders, workspace: SlackWorkspace) {
            currentOrder = current.getAndIncrement()
        }
    }

    class SecondCommandHandler(private val current: AtomicInteger) : CommandHandler {
        var currentOrder: Int? = null
        override fun order(): Int {
            return 2
        }

        override fun onSlashCommand(slashCommand: SlashCommand, headers: HttpHeaders, workspace: SlackWorkspace) {
            currentOrder = current.getAndIncrement()
        }
    }

    class ThirdCommandHandler(private val current: AtomicInteger) : CommandHandler {
        var currentOrder: Int? = null
        override fun order(): Int {
            return 3
        }

        override fun onSlashCommand(slashCommand: SlashCommand, headers: HttpHeaders, workspace: SlackWorkspace) {
            currentOrder = current.getAndIncrement()
        }
    }

    class SuccessHandler : CommandHandler {

        var executed: Boolean = false

        override fun onSlashCommand(slashCommand: SlashCommand, headers: HttpHeaders, workspace: SlackWorkspace) {
            executed = true
        }
    }

    class ErrorHandler : CommandHandler {

        var executed: Boolean = false

        override fun onSlashCommand(slashCommand: SlashCommand, headers: HttpHeaders, workspace: SlackWorkspace) {
            executed = true
            error("Failing Test Case")
        }
    }

    class Unknown : UnknownCommandHandler {

        var executed: Boolean = false
        override fun onUnknownCommand(
            slashCommand: SlashCommand,
            headers: HttpHeaders,
            workspace: SlackWorkspace,
        ) {
            executed = true
        }
    }
}
