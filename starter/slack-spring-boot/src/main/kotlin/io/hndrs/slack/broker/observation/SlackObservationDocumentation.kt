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
    REQUEST(SlackRequestObservationConvention()),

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
