package io.hndrs.slack.broker.observation

import io.micrometer.common.KeyValues
import io.micrometer.observation.Observation
import io.micrometer.observation.ObservationConvention

/** Framework metadata excludes raw payloads and credentials. */
sealed class SlackObservationContext(val type: String) : Observation.Context() {
    var outcome: String = "success"
        internal set
        get() = if (error == null) field else "failure"
}

class SlackRequestObservationContext(type: String) : SlackObservationContext(type) {
    var operation: String = type
        internal set
    var mapping: String? = null
        internal set
}

class SlackHandlerObservationContext(type: String, val handler: String) : SlackObservationContext(type)

class SlackAcknowledgementObservationContext(type: String, val retry: Boolean) : SlackObservationContext(type) {
    var status: Int? = null
        private set

    fun complete(status: Int, successful: Boolean) {
        this.status = status
        outcome = if (successful) "success" else "failure"
    }
}

abstract class SlackObservationConvention<T : SlackObservationContext>(
    private val contextType: Class<T>,
) : ObservationConvention<T> {
    final override fun supportsContext(context: Observation.Context) = contextType.isInstance(context)

    override fun getContextualName(context: T) = "$name ${context.type}"

    override fun getLowCardinalityKeyValues(context: T): KeyValues =
        KeyValues.of(SlackKey.TYPE.withValue(context.type), SlackKey.OUTCOME.withValue(context.outcome))
}

open class SlackRequestObservationConvention :
    SlackObservationConvention<SlackRequestObservationContext>(SlackRequestObservationContext::class.java) {
    override fun getName() = "slack.request"

    override fun getContextualName(context: SlackRequestObservationContext) = when (context.type) {
        "install" -> "slack.installation start"
        "oauth_callback" -> "slack.installation callback"
        else -> "slack.${context.operation}" + (context.mapping?.let { " $it" } ?: "")
    }
}

open class SlackHandlerObservationConvention :
    SlackObservationConvention<SlackHandlerObservationContext>(SlackHandlerObservationContext::class.java) {
    override fun getName() = "slack.handler"

    override fun getContextualName(context: SlackHandlerObservationContext) = "$name ${context.handler}"

    override fun getLowCardinalityKeyValues(context: SlackHandlerObservationContext): KeyValues =
        super.getLowCardinalityKeyValues(context).and(SlackKey.HANDLER.withValue(context.handler))
}

open class SlackAcknowledgementObservationConvention :
    SlackObservationConvention<SlackAcknowledgementObservationContext>(SlackAcknowledgementObservationContext::class.java) {
    override fun getName() = "slack.acknowledgement"

    override fun getContextualName(context: SlackAcknowledgementObservationContext) = name

    override fun getLowCardinalityKeyValues(context: SlackAcknowledgementObservationContext): KeyValues =
        super.getLowCardinalityKeyValues(context).and(SlackKey.RETRY.withValue(context.retry.toString()))
}
