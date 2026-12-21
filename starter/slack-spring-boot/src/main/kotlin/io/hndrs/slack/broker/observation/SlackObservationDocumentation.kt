package io.hndrs.slack.broker.observation

import io.micrometer.common.docs.KeyName
import io.micrometer.observation.Observation
import io.micrometer.observation.ObservationConvention
import io.micrometer.observation.docs.ObservationDocumentation

/** Default observation names and low-cardinality keys for the Slack starter. */
enum class SlackObservationDocumentation(
    private val convention: ObservationConvention<out Observation.Context>,
    private vararg val extraKeys: KeyName,
) : ObservationDocumentation {
    /** Synchronous MVC processing through response rendering. */
    ACKNOWLEDGEMENT(SlackAcknowledgementObservationConvention(), SlackKey.RETRY),

    /** A delivery or OAuth operation. */
    REQUEST(SlackRequestObservationConvention()) {
        override fun getHighCardinalityKeyNames(): Array<KeyName> = TraceKey.entries.toTypedArray()
        override fun getEvents(): Array<Observation.Event> = TraceEvent.entries.toTypedArray()
    },

    /** One invocation of a matched handler. */
    HANDLER(SlackHandlerObservationConvention(), SlackKey.HANDLER);

    override fun getName() = convention.name
    override fun getDefaultConvention() = convention.javaClass
    override fun getLowCardinalityKeyNames(): Array<KeyName> = arrayOf(SlackKey.TYPE, SlackKey.OUTCOME, *extraKeys)
}

internal enum class SlackKey : KeyName {
    TYPE, OUTCOME, HANDLER, RETRY;

    override fun asString() = name.lowercase()
}

internal enum class TraceKey(private val key: String) : KeyName {
    TEAM("slack.team.id"),
    USER("slack.user.id"),
    CHANNEL("slack.channel.id"),
    EVENT("slack.event.id"),
    RETRY_NUMBER("slack.retry.number"),
    RETRY_REASON("slack.retry.reason");

    override fun asString() = key
    override fun isRequired() = false
}

internal enum class TraceEvent(private val eventName: String) : Observation.Event {
    RETRY("slack.retry.received"),
    DUPLICATE("slack.event.duplicate"),
    UNMATCHED("slack.handler.unmatched"),
    DECLINED("slack.installation.declined");

    override fun getName() = eventName
}
