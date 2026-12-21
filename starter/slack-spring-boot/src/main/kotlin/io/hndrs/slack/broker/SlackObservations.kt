package io.hndrs.slack.broker

import io.hndrs.slack.broker.observation.SlackAcknowledgementObservationContext
import io.hndrs.slack.broker.observation.SlackAcknowledgementObservationConvention
import io.hndrs.slack.broker.observation.SlackHandlerObservationContext
import io.hndrs.slack.broker.observation.SlackHandlerObservationConvention
import io.hndrs.slack.broker.observation.SlackObservationDocumentation
import io.hndrs.slack.broker.observation.SlackRequestObservationContext
import io.hndrs.slack.broker.observation.SlackRequestObservationConvention
import io.hndrs.slack.broker.observation.TraceEvent
import io.micrometer.observation.Observation
import io.micrometer.observation.ObservationRegistry
import org.springframework.http.HttpHeaders

/** Uses the application's registry so metrics and tracing share a single observation scope. */
class SlackObservations(
    val registry: ObservationRegistry = ObservationRegistry.NOOP,
    private val requestConvention: SlackRequestObservationConvention? = null,
    private val handlerConvention: SlackHandlerObservationConvention? = null,
    private val acknowledgementConvention: SlackAcknowledgementObservationConvention? = null,
    private val includeIdentifiers: Boolean = false,
    private val isRegistered: (String, String) -> Boolean = { _, _ -> false },
    private val handlerName: (Any) -> String = { it.javaClass.name.substringBefore('/') },
) {
    internal fun <T> request(
        type: String,
        headers: HttpHeaders? = null,
        work: (SlackRequestObservationContext) -> T,
    ): T {
        val context = SlackRequestObservationContext(type)
        if (registry.isNoop) return work(context)
        val observation = SlackObservationDocumentation.REQUEST
            .start(requestConvention, DEFAULT_REQUEST, { context }, registry)
        return observation.scopedWork {
            if (headers != null) observation.recordRetry(headers)
            val result = work(context)
            when (context.outcome) {
                "duplicate" -> observation.event(TraceEvent.DUPLICATE)
                "unmatched" -> observation.event(TraceEvent.UNMATCHED)
                "declined" -> observation.event(TraceEvent.DECLINED)
                "failure" -> observation.error(IllegalStateException("Slack $type failed"))
            }
            result
        }
    }

    internal fun handler(type: String, handler: Any, work: () -> Unit) {
        if (registry.isNoop) return work()
        SlackObservationDocumentation.HANDLER
            .start(handlerConvention, DEFAULT_HANDLER, { SlackHandlerObservationContext(type, handlerName(handler)) }, registry)
            .scopedWork(work)
    }

    // Exception messages can contain Slack payloads or credentials. Propagate the original only to the caller.
    @Suppress("TooGenericExceptionCaught") // Record every failure before rethrowing it unchanged.
    private fun <T> Observation.scopedWork(work: () -> T): T = try {
        openScope().use { work() }
    } catch (failure: Throwable) {
        error(IllegalStateException(failure.javaClass.name))
        throw failure
    } finally {
        stop()
    }

    internal fun describe(context: SlackRequestObservationContext, payload: Any) {
        if (!registry.isNoop) context.describe(payload, includeIdentifiers, isRegistered)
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
