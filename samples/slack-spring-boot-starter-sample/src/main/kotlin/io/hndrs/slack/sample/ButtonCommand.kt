package io.hndrs.slack.sample

import com.slack.api.Slack
import com.slack.api.methods.kotlin_extension.request.chat.blocks
import com.slack.api.model.kotlin_extension.block.element.ButtonStyle
import io.hndrs.slack.broker.command.CommandHandler
import io.hndrs.slack.broker.command.SlashCommand
import io.hndrs.slack.broker.installation.Installation
import io.hndrs.slack.broker.util.methods
import java.util.*
import org.slf4j.LoggerFactory
import org.springframework.http.HttpHeaders
import org.springframework.stereotype.Component

@Component
class ButtonCommand(
    private val slack: Slack,
) : CommandHandler {
    override fun onSlashCommand(slashCommand: SlashCommand, headers: HttpHeaders, installation: Installation) {
        slack.methods(installation).chatPostMessage {
            it.blocks {
                actions {
                    button {
                        actionId(UUID.randomUUID().toString())
                        style(ButtonStyle.PRIMARY)
                        text("Primary Button")
                    }
                    button {
                        actionId(UUID.randomUUID().toString())
                        style(ButtonStyle.DANGER)
                        text("Danger Button")
                    }
                    button {
                        actionId(UUID.randomUUID().toString())
                        text("Default Button")
                    }
                }
            }
                .text("Components")
                .channel(slashCommand.channelId)
        }.also {
            LOG.info("{}", it)
        }
    }

    override fun supportsCommand(slashCommand: SlashCommand): Boolean {
        return slashCommand.command == "/demo" && slashCommand.text == "buttons"
    }

    companion object {
        private val LOG = LoggerFactory.getLogger(ButtonCommand::class.java)
    }
}
