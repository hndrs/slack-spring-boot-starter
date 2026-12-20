package io.hndrs.slack.broker.event.http

import io.hndrs.slack.broker.event.EventRequest
import io.hndrs.slack.broker.security.VerificationMethodArgumentResolver
import org.springframework.core.MethodParameter
import tools.jackson.module.kotlin.jacksonObjectMapper

/**
 * Argument resolver that resolves incoming events
 *
 * @param signingSecret the signing secret to verify the request
 */
class EventArgumentResolver(signingSecret: String) : VerificationMethodArgumentResolver(signingSecret) {

    private val objectMapper = jacksonObjectMapper()

    override fun supportsParameter(parameter: MethodParameter): Boolean {
        return parameter.getParameterAnnotation(Event::class.java) != null &&
            parameter.parameterType == EventRequest::class.java
    }

    override fun parse(body: String) = objectMapper.readValue(body, EventRequest::class.java)
}

/**
 * used to annotate incoming events
 */
@Target(AnnotationTarget.VALUE_PARAMETER)
@Retention(AnnotationRetention.RUNTIME)
annotation class Event
