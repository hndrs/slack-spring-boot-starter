package io.hndrs.slack.sample

import com.slack.api.methods.MethodsClient
import io.hndrs.slack.broker.annotation.SlackCommand
import io.hndrs.slack.broker.command.SlashCommand
import org.springframework.stereotype.Component
import org.springframework.scheduling.annotation.Async

@Component
class HelloCommand {
    @Async
    @SlackCommand("/hello")
    fun hello(command: SlashCommand, client: MethodsClient) {
        client.chatPostMessage { it.channel(command.channelId).text("Hello!") }
    }
}
