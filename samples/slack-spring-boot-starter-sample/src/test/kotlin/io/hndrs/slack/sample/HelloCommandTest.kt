package io.hndrs.slack.sample

import io.hndrs.slack.broker.capability.Reply
import io.kotest.core.spec.style.FunSpec
import io.mockk.mockk
import io.mockk.verify

class HelloCommandTest : FunSpec({
    test("hello replies with a greeting") {
        val reply = mockk<Reply>(relaxed = true)

        HelloCommand().hello(reply)

        verify(exactly = 1) { reply("Hello!") }
    }
})
