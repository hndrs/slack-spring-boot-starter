package io.hndrs.slack.broker

import com.slack.api.model.event.Event
import com.slack.api.util.json.GsonFactory
import io.hndrs.slack.broker.event.SlackChallenge
import io.hndrs.slack.broker.event.SlackEvent
import tools.jackson.module.kotlin.jacksonObjectMapper
import tools.jackson.module.kotlin.readValue

fun SlackEvent.Companion.sample(): SlackEvent {
    return SlackEvent(
        "",
        "",
        "",
        "",
        setOf(),
        "",
        0,
        mapOf()
    )
}

fun <T : Event> SlackEvent.Companion.sample(any: T): SlackEvent {
    val json = GsonFactory.createSnakeCase().toJson(any)
    val mapValue: Map<String, Any> = jacksonObjectMapper().readValue(json)
    return SlackEvent(
        "",
        "",
        "",
        "",
        setOf(),
        "",
        0,
        mapValue
    )
}

fun SlackChallenge.Companion.sample(): SlackChallenge {
    return SlackChallenge("", "", "")
}
