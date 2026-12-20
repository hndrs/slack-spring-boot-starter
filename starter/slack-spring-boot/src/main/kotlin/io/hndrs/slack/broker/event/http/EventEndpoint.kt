package io.hndrs.slack.broker.event.http

import io.hndrs.slack.broker.dispatch
import io.hndrs.slack.broker.event.EventHandler
import io.hndrs.slack.broker.event.EventRequest
import io.hndrs.slack.broker.event.SlackChallenge
import io.hndrs.slack.broker.event.SlackEvent
import io.hndrs.slack.broker.store.event.EventStore
import io.hndrs.slack.broker.store.team.Team
import io.hndrs.slack.broker.store.team.TeamStore
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

/**
 * EventBroker that forwards all incoming [SlackEvent]s to the [EventHandler]s
 *
 * @property handlers
 * @property teamStore
 * @property eventStore
 * @property metricsCollector
 */
@SuppressWarnings("detekt:TooGenericExceptionCaught")
@RestController
class EventEndpoint(
    private val handlers: List<EventHandler>,
    private val teamStore: TeamStore,
    private val eventStore: EventStore,
) {

    /**
     * Endpoint that receives the events
     */
    @ResponseStatus(HttpStatus.OK)
    @PostMapping(
        "/events",
        consumes = [MediaType.APPLICATION_JSON_VALUE],
        produces = [MediaType.APPLICATION_JSON_VALUE]
    )
    fun receiveEvents(@Event event: EventRequest, @RequestHeader headers: HttpHeaders): Map<String, String> {
        if (event is SlackChallenge) {
            return mapOf(Pair("challenge", event.challenge))
        } else if (event is SlackEvent && eventStore.claim(event)) {
            val team = this.teamStore.findById(event.teamId)
            this.invoke(event, headers, team)
        }

        return mapOf()
    }

    private fun invoke(event: SlackEvent, headers: HttpHeaders, team: Team) {
        handlers.dispatch(
            supports = { it.supportsEvent(event) },
            order = EventHandler::order,
            propagate = EventHandler::shouldThrowException,
        ) { it.onReceiveEvent(event, headers, team) }
    }
}
