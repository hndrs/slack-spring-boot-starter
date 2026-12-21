package io.hndrs.slack.broker.interactive

import com.slack.api.model.kotlin_extension.block.element.ButtonElementBuilder
import com.slack.api.model.view.ViewState
import java.lang.reflect.Type
import tools.jackson.core.JacksonException
import tools.jackson.databind.DeserializationFeature
import tools.jackson.module.kotlin.jacksonObjectMapper

private val mapper = jacksonObjectMapper()

/** Encode a typed button value for @SlackActionValue. Strings use the SDK's own overload. */
fun ButtonElementBuilder.value(value: Any) {
    value(ActionValue.encode(value))
}

/** Strings pass through unchanged. Use JSON for structured button values. */
object ActionValue {
    private const val BUTTON_LIMIT = 2000

    @JvmStatic
    fun encode(value: Any): String {
        val text = if (value is String) value else mapper.writeValueAsString(value)
        require(text.codePointCount(0, text.length) <= BUTTON_LIMIT) {
            "Slack button value exceeds $BUTTON_LIMIT characters"
        }
        return text
    }

    @JvmStatic
    fun decode(payload: BlockActionPayload, actionId: String, type: Type): Any {
        val action = requireNotNull(payload.actions.orEmpty().singleOrNull { it.actionId == actionId }) {
            "Expected one Slack action matching the handler's action ID"
        }
        val value = requireNotNull(action.submittedValue()) { "Missing Slack action value" }
        return bind("action value", type) {
            val target = mapper.typeFactory.constructType(type)
            when {
                value !is String -> mapper.convertValue<Any>(value, target)
                type == String::class.java -> value
                value.trimStart().firstOrNull() in jsonPrefixes ->
                    mapper.readerFor(target).with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readValue<Any?>(value)
                else -> mapper.convertValue<Any>(value, target)
            }
        }
    }

    private val jsonPrefixes = setOf('{', '[', '"')

    private fun BlockActionPayload.Action.submittedValue(): Any? =
        value ?: selectedOption?.value ?: selectedUser ?: selectedChannel ?: selectedConversation ?:
        selectedDate ?: selectedTime ?: selectedDateTime ?: selectedUsers ?: selectedChannels ?:
        selectedConversations ?: selectedOptions?.map { it.value }
}

/** Flatten view.state.values[block_id][action_id] using unique action IDs as property names. */
object FormValues {
    @JvmStatic
    fun decode(state: ViewState?, type: Type): Any {
        val blocks = requireNotNull(state?.values) { "Missing Slack form state" }
        val fields = mutableMapOf<String, Any?>()
        for (block in blocks.values) {
            for ((actionId, input) in block) {
                require(actionId !in fields) { "Duplicate action ID in Slack form" }
                fields[actionId] = input.submittedValue()
            }
        }
        return bind("form", type) {
            mapper.convertValue<Any>(fields.filterValues { it != null }, mapper.typeFactory.constructType(type))
        }
    }

    private fun ViewState.Value.submittedValue(): Any? =
        value ?: selectedOption?.value ?: selectedUser ?: selectedChannel ?: selectedConversation ?:
        selectedDate ?: selectedTime ?: selectedDateTime ?: selectedUsers ?: selectedChannels ?:
        selectedConversations ?: selectedOptions?.map { it.value } ?: files?.map { it.id } ?: richTextValue
}

// Jackson exceptions can include submitted data. Only report the binding target.
private inline fun bind(source: String, type: Type, decode: () -> Any?): Any {
    val result = try {
        decode()
    } catch (_: JacksonException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
    return requireNotNull(result) { "Invalid Slack $source for ${type.typeName}" }
}
