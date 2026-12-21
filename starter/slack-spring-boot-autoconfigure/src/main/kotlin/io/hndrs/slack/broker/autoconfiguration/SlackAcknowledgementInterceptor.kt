package io.hndrs.slack.broker.autoconfiguration

import io.hndrs.slack.broker.SlackObservations
import io.hndrs.slack.broker.command.CommandEndpoint
import io.hndrs.slack.broker.event.http.EventEndpoint
import io.hndrs.slack.broker.interactive.InteractiveComponentBroker
import io.hndrs.slack.broker.observation.SlackAcknowledgementObservationContext
import io.micrometer.observation.Observation
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpStatusCode
import org.springframework.web.method.HandlerMethod
import org.springframework.web.servlet.HandlerInterceptor

/** Time synchronous MVC handling, including argument resolution and response rendering. */
internal class SlackAcknowledgementInterceptor(
    private val observations: SlackObservations,
) : HandlerInterceptor {
    private class Timing(val observation: Observation, val context: SlackAcknowledgementObservationContext) {
        val scope = observation.openScope()
    }

    override fun preHandle(request: HttpServletRequest, response: HttpServletResponse, handler: Any): Boolean {
        val type = when {
            observations.registry.isNoop || handler !is HandlerMethod -> null
            else -> endpointType(handler)
        } ?: return true
        val retry = request.getHeader("X-Slack-Retry-Num") != null
        val context = SlackAcknowledgementObservationContext(type, retry)
        request.setAttribute(KEY, Timing(observations.startAcknowledgement(context), context))
        return true
    }

    private fun endpointType(handler: HandlerMethod) =
        when (handler.beanType) {
            CommandEndpoint::class.java -> "command"
            EventEndpoint::class.java -> "event"
            InteractiveComponentBroker::class.java -> "interaction"
            else -> null
        }

    override fun afterCompletion(request: HttpServletRequest, response: HttpServletResponse, handler: Any, ex: Exception?) {
        val timing = request.getAttribute(KEY) as? Timing ?: return
        request.removeAttribute(KEY)
        try {
            val successful = ex == null && HttpStatusCode.valueOf(response.status).is2xxSuccessful
            timing.context.complete(response.status, successful)
            if (!successful) timing.observation.error(IllegalStateException("Slack acknowledgement failed"))
        } finally {
            timing.scope.close()
            timing.observation.stop()
        }
    }

    private companion object {
        const val KEY = "io.hndrs.slack.acknowledgement"
    }
}
