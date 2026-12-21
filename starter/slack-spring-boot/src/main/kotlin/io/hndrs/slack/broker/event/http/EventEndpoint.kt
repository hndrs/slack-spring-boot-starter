package io.hndrs.slack.broker.event.http

import io.hndrs.slack.broker.SlackContext
import io.hndrs.slack.broker.SlackInterceptor
import io.hndrs.slack.broker.dispatch
import io.hndrs.slack.broker.event.EventHandler
import io.hndrs.slack.broker.event.EventRequest
import io.hndrs.slack.broker.event.SlackChallenge
import io.hndrs.slack.broker.event.SlackEvent
import io.hndrs.slack.broker.installation.SlackWorkspace
import io.hndrs.slack.broker.installation.SlackWorkspaceResolver
import io.hndrs.slack.broker.installation.resolveChecked
import io.hndrs.slack.broker.intercept
import io.hndrs.slack.broker.store.event.EventStore
import org.slf4j.LoggerFactory
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

/**
 * EventBroker that forwards all incoming [SlackEvent]s to the [EventHandler]s
 *
 * @property handlers
 * @property resolver
 * @property eventStore
 */
@SuppressWarnings("detekt:TooGenericExceptionCaught")
@RestController
class EventEndpoint(
    private val handlers: List<EventHandler>,
    private val resolver: SlackWorkspaceResolver,
    private val eventStore: EventStore,
    private val interceptors: List<SlackInterceptor> = emptyList(),
) {

    /**
     * Endpoint that receives the events
     */
    @ResponseStatus(HttpStatus.OK)
    @PostMapping(
        "\${slack.events.path:/events}",
        consumes = [MediaType.APPLICATION_JSON_VALUE],
        produces = [MediaType.APPLICATION_JSON_VALUE]
    )
    fun receiveEvents(@Event event: EventRequest, @RequestHeader headers: HttpHeaders): Map<String, String> {
        if (event is SlackChallenge) {
            return mapOf(Pair("challenge", event.challenge))
        }
        if (event is SlackEvent) {
            try {
                eventStore.process(event) {
                    invoke(event, headers, resolver.resolveChecked(event.teamId))
                }
            } catch (failure: Exception) {
                throw EventDeliveryException(failure)
            }
        }

        return mapOf()
    }

    @ExceptionHandler(EventDeliveryException::class)
    fun retryDelivery(error: Exception): ResponseEntity<Void> {
        LoggerFactory.getLogger(EventEndpoint::class.java)
            .warn("Slack event processing failed with {}", error.cause?.javaClass?.name)
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build()
    }

    private fun invoke(event: SlackEvent, headers: HttpHeaders, workspace: SlackWorkspace) {
        interceptors.intercept(SlackContext(workspace.team.id, event, headers)) {
            handlers.dispatch(
                workspace,
                supports = { it.supportsEvent(event) },
                order = EventHandler::order,
                propagate = EventHandler::shouldThrowException,
            ) { it.onReceiveEvent(event, headers, workspace) }
        }
    }
}

private class EventDeliveryException(cause: Exception) : RuntimeException("Slack event delivery failed", cause)
