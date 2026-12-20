package io.hndrs.slack.sample

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication

@org.springframework.scheduling.annotation.EnableAsync
@SpringBootApplication
class SampleApplication

@Suppress("SpreadOperator")
fun main(args: Array<String>) {
    runApplication<SampleApplication>(*args)
}
