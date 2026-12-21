package io.hndrs.slack.sample

import io.hndrs.slack.broker.annotation.SlackCommand
import io.hndrs.slack.broker.capability.Reply
import org.springframework.stereotype.Component
import org.springframework.scheduling.annotation.Async

@Component
class HelloCommand {
    @Async
    @SlackCommand("/hello")
    fun hello(reply: Reply) {
        reply("Hello!")
    }
}
