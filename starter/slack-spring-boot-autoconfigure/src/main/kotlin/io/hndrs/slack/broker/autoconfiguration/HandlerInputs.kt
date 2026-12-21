package io.hndrs.slack.broker.autoconfiguration

import io.hndrs.slack.broker.annotation.SlackAction
import io.hndrs.slack.broker.annotation.SlackActionValue
import io.hndrs.slack.broker.annotation.SlackForm
import io.hndrs.slack.broker.annotation.SlackMetadata
import io.hndrs.slack.broker.annotation.SlackViewClosed
import io.hndrs.slack.broker.annotation.SlackViewSubmission
import io.hndrs.slack.broker.interactive.ActionValue
import io.hndrs.slack.broker.interactive.BlockActionPayload
import io.hndrs.slack.broker.interactive.FormValues
import io.hndrs.slack.broker.interactive.views.ViewClosedPayload
import io.hndrs.slack.broker.interactive.views.ViewMetadata
import io.hndrs.slack.broker.interactive.views.ViewSubmissionPayload
import java.lang.reflect.Method
import java.lang.reflect.Parameter

/** Keep submitted data separate from parameters supplied by the framework. */
internal class HandlerInputs(private val method: Method, mapping: Annotation) {
    val parameters = method.parameters
    private val bindings = mutableMapOf<Parameter, (Any) -> Any>()

    init {
        val hasView = mapping is SlackAction || mapping is SlackViewSubmission || mapping is SlackViewClosed
        bind(SlackMetadata::class.java, hasView) { parameter, payload ->
            ViewMetadata.decode(metadata(payload), parameter.parameterizedType)
        }
        bind(SlackActionValue::class.java, mapping is SlackAction) { parameter, payload ->
            ActionValue.decode(payload as BlockActionPayload, (mapping as SlackAction).value, parameter.parameterizedType)
        }
        bind(SlackForm::class.java, mapping is SlackViewSubmission) { parameter, payload ->
            FormValues.decode((payload as ViewSubmissionPayload).view.state, parameter.parameterizedType)
        }
    }

    val unbound = parameters.filterNot { it in bindings }
    fun decode(parameter: Parameter, payload: Any): Any? = bindings[parameter]?.invoke(payload)

    private fun bind(annotation: Class<out Annotation>, allowed: Boolean, decode: (Parameter, Any) -> Any) {
        val annotated = parameters.filter { it.isAnnotationPresent(annotation) }
        if (annotated.isEmpty()) return
        val parameter = annotated.singleOrNull()
        require(allowed && parameter != null && parameter !in bindings) {
            "@${annotation.simpleName} requires a single, separately annotated parameter on a compatible handler: $method"
        }
        bindings[parameter] = { payload -> decode(parameter, payload) }
    }

    private fun metadata(payload: Any) = when (payload) {
        is BlockActionPayload -> payload.view?.privateMetadata
        is ViewSubmissionPayload -> payload.view.privateMetadata
        is ViewClosedPayload -> payload.view.privateMetadata
        else -> null
    }
}
