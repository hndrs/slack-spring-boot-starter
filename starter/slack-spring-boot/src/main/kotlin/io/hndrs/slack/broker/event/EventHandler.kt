package io.hndrs.slack.broker.event

import com.slack.api.model.event.Event
import com.slack.api.util.json.GsonFactory
import io.hndrs.slack.broker.installation.SlackWorkspace
import kotlin.reflect.KClass
import kotlin.reflect.full.staticProperties
import org.springframework.core.Ordered
import org.springframework.http.HttpHeaders
import tools.jackson.module.kotlin.jacksonObjectMapper

/**
 * EventReceiver that should be implemented to react to incoming events
 */
interface EventHandler {

    /**
     * Method that determines if the incoming event should be handled by the implementing receiver
     *
     * @param slackEvent the incoming event
     */
    fun supportsEvent(slackEvent: SlackEvent): Boolean = true

    /** Evaluate event conditions that also need the resolved bot identity. */
    fun supportsEvent(slackEvent: SlackEvent, workspace: SlackWorkspace): Boolean = supportsEvent(slackEvent)

    /**
     * will be executed if [supportsEvent] returned true
     *
     * @param slackEvent the incoming event
     * @param workspace the resolved Slack workspace
     */
    fun onReceiveEvent(slackEvent: SlackEvent, headers: HttpHeaders, workspace: SlackWorkspace)

    /**
     * Method that determines if an exception in this receiver should be thrown
     * Return false only for best-effort handlers whose failure should be acknowledged.
     *
     * @param exception the exception that occurred
     */
    fun shouldThrowException(exception: Exception): Boolean = true

    /**
     * receivers will be sorted ascending by this order
     */
    fun order(): Int = Ordered.HIGHEST_PRECEDENCE
}

abstract class TypedEventHandler<T : Event>(private val clazz: KClass<T>) : EventHandler {

    final override fun onReceiveEvent(slackEvent: SlackEvent, headers: HttpHeaders, workspace: SlackWorkspace) {
        val event = GsonFactory.createSnakeCase()
            .fromJson(jacksonObjectMapper().writeValueAsString(slackEvent.event), clazz.java)

        if (supports(event)) {
            onReceiveEvent(event, headers, workspace)
        }
    }

    abstract fun onReceiveEvent(event: T, headers: HttpHeaders, workspace: SlackWorkspace)

    final override fun supportsEvent(slackEvent: SlackEvent): Boolean {
        return slackEvent.event["type"] == clazz.staticProperties.first { it.name == "TYPE_NAME" }.get() as String
    }

    open fun supports(event: T): Boolean = true
}
