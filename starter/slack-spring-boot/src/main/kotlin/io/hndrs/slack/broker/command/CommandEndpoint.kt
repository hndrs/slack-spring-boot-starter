package io.hndrs.slack.broker.command

import io.hndrs.slack.broker.credentials.SlackTokenProvider
import io.hndrs.slack.broker.credentials.workspace
import io.hndrs.slack.broker.dispatch
import io.hndrs.slack.broker.receiver.SL4JLoggingHandler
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
    private val tokens: SlackTokenProvider,
    private val unknownCommandHandler: UnknownCommandHandler? = null,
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
    fun receiveCommand(@Command slashCommand: SlashCommand, @RequestHeader headers: HttpHeaders) {
        val team = this.tokens.workspace(slashCommand.teamId)
        slackCommandReceivers.dispatch(
            supports = { it.supportsCommand(slashCommand) },
            order = CommandHandler::order,
            propagate = CommandHandler::shouldThrowException,
            beforeDispatch = { matches ->
                if (matches.all { it is SL4JLoggingHandler }) {
                    unknownCommandHandler?.onUnknownCommand(slashCommand, headers, team)
                }
            },
        ) { it.onSlashCommand(slashCommand, headers, team) }
    }
}
