package io.hndrs.slack.broker.interactive.views

import java.lang.reflect.Type
import tools.jackson.core.JacksonException
import tools.jackson.module.kotlin.jacksonObjectMapper

/** JSON carried by Slack in a view's private_metadata. No server-side state is retained. */
object ViewMetadata {
    private const val MAX_LENGTH = 3000
    private val mapper = jacksonObjectMapper()

    @JvmStatic
    fun encode(value: Any): String {
        val json = mapper.writeValueAsString(value)
        require(json.codePointCount(0, json.length) <= MAX_LENGTH) {
            "Slack view metadata exceeds $MAX_LENGTH characters"
        }
        return json
    }

    @JvmStatic
    fun decode(json: String?, type: Type): Any {
        require(!json.isNullOrBlank()) { "Missing Slack view metadata" }
        return try {
            requireNotNull(mapper.readValue<Any?>(json, mapper.typeFactory.constructType(type))) {
                "Slack view metadata must not be null"
            }
        } catch (_: JacksonException) {
            throw IllegalArgumentException("Invalid Slack view metadata for ${type.typeName}")
        }
    }
}
