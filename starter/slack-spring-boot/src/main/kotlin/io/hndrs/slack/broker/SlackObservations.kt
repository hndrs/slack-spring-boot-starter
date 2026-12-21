package io.hndrs.slack.broker

import io.hndrs.slack.broker.observation.SlackAcknowledgementObservationContext
import io.hndrs.slack.broker.observation.SlackAcknowledgementObservationConvention
import io.hndrs.slack.broker.observation.SlackHandlerObservationContext
import io.hndrs.slack.broker.observation.SlackHandlerObservationConvention
import io.hndrs.slack.broker.observation.SlackObservationDocumentation
import io.hndrs.slack.broker.observation.SlackRequestObservationContext
import io.hndrs.slack.broker.observation.SlackRequestObservationConvention
import io.micrometer.observation.Observation
import io.micrometer.observation.ObservationRegistry
import java.util.function.Supplier

/** Uses the application's registry so metrics and tracing share a single observation scope. */
class SlackObservations(
    val registry: ObservationRegistry = ObservationRegistry.NOOP,
    private val requestConvention: SlackRequestObservationConvention? = null,
    private val handlerConvention: SlackHandlerObservationConvention? = null,
    private val acknowledgementConvention: SlackAcknowledgementObservationConvention? = null,
    private val handlerName: (Any) -> String = { it.javaClass.name.substringBefore('/') },
) {
    internal fun <T> request(type: String, work: (SlackRequestObservationContext) -> T): T {
        val context = SlackRequestObservationContext(type)
        if (registry.isNoop) return work(context)
        return SlackObservationDocumentation.REQUEST
            .observation(requestConvention, DEFAULT_REQUEST, { context }, registry)
            .observe(Supplier { work(context) })
    }

    internal fun handler(type: String, handler: Any, work: () -> Unit) {
        if (registry.isNoop) return work()
        SlackObservationDocumentation.HANDLER
            .observation(handlerConvention, DEFAULT_HANDLER, { SlackHandlerObservationContext(type, handlerName(handler)) }, registry)
            .observe(Runnable { work() })
    }

    fun startAcknowledgement(context: SlackAcknowledgementObservationContext): Observation =
        SlackObservationDocumentation.ACKNOWLEDGEMENT
            .start(acknowledgementConvention, DEFAULT_ACKNOWLEDGEMENT, { context }, registry)

    private companion object {
        val DEFAULT_REQUEST = SlackRequestObservationConvention()
        val DEFAULT_HANDLER = SlackHandlerObservationConvention()
        val DEFAULT_ACKNOWLEDGEMENT = SlackAcknowledgementObservationConvention()
    }
}
