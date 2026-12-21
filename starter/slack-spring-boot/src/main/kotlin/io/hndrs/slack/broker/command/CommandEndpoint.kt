package io.hndrs.slack.broker.command

import io.hndrs.slack.broker.SlackContext
import io.hndrs.slack.broker.SlackInterceptor
import io.hndrs.slack.broker.SlackObservations
import io.hndrs.slack.broker.dispatch
import io.hndrs.slack.broker.installation.SlackWorkspaceResolver
import io.hndrs.slack.broker.installation.resolveChecked
import io.hndrs.slack.broker.intercept
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

/**
 * CommandBroker that forwards incoming [SlashCommand]s to all [CommandHandler]s
 */
@SuppressWarnings("detekt:TooGenericExceptionCaught")
@RestController
class CommandEndpoint(
    private val slackCommandReceivers: List<CommandHandler>,
    private val resolver: SlackWorkspaceResolver,
    private val unknownCommandHandler: UnknownCommandHandler? = null,
    private val interceptors: List<SlackInterceptor> = emptyList(),
    private val observations: SlackObservations = SlackObservations(),
) {

    /**
     * Endpoint that receives the commands
     */
    @ResponseStatus(HttpStatus.OK)
    @PostMapping(
        "\${slack.commands.path:/commands}",
        consumes = ["application/x-www-form-urlencoded"],
        produces = [MediaType.APPLICATION_JSON_VALUE]
    )
    fun receiveCommand(@Command slashCommand: SlashCommand, @RequestHeader headers: HttpHeaders) = observations.request("command", headers) { request ->
        observations.describe(request, slashCommand)
        val workspace = this.resolver.resolveChecked(slashCommand.teamId)
        interceptors.intercept(SlackContext(workspace.team.id, slashCommand, headers)) {
            slackCommandReceivers.dispatch(
                workspace, observations, "command",
                supports = { it.supportsCommand(slashCommand) },
                order = CommandHandler::order,
                propagate = CommandHandler::shouldThrowException,
                onNoMatch = {
                    request.outcome = "unmatched"
                    unknownCommandHandler?.let { handler ->
                        observations.handler("unknown_command", handler) { handler.onUnknownCommand(slashCommand, headers, workspace) }
                    }
                },
            ) { it.onSlashCommand(slashCommand, headers, workspace) }
        }
    }
}
