package io.hndrs.slack.broker.util

import com.fasterxml.jackson.annotation.JacksonAnnotationsInside
import tools.jackson.core.JsonGenerator
import tools.jackson.core.JsonParser
import tools.jackson.databind.DeserializationContext
import tools.jackson.databind.ValueDeserializer
import tools.jackson.databind.ValueSerializer
import tools.jackson.databind.SerializationContext
import tools.jackson.databind.annotation.JsonDeserialize
import tools.jackson.databind.annotation.JsonSerialize
import java.time.Instant

@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.VALUE_PARAMETER)
@JacksonAnnotationsInside
@JsonSerialize(using = InstantToUnixTimestampStringSerializer::class)
@JsonDeserialize(using = UnixTimestampStringToInstantDeserializer::class)
annotation class InstantToString

class InstantToUnixTimestampStringSerializer : ValueSerializer<Instant>() {

    override fun serialize(value: Instant, gen: JsonGenerator, serializers: SerializationContext?) {
        val microSeconds = (value.nano / THOUSAND_MILLI_SECONDS).toLong()

        if (microSeconds == 0L) {
            gen.writeString("${value.epochSecond}")
        } else {
            gen.writeString("${value.epochSecond}.${value.nano / THOUSAND_MILLI_SECONDS}")
        }
    }

    companion object {
        private const val THOUSAND_MILLI_SECONDS = 1000
    }
}

class UnixTimestampStringToInstantDeserializer : ValueDeserializer<Instant>() {

    override fun deserialize(p: JsonParser, ctxt: DeserializationContext?): Instant {
        val split = p.string.split(".").map { it.toLong() }
        return if (split.size == 2) {
            Instant.ofEpochSecond(split[0], split[1] * THOUSAND_MILLI_SECONDS)
        } else {
            Instant.ofEpochSecond(split[0])
        }
    }

    companion object {
        private const val THOUSAND_MILLI_SECONDS = 1000
    }
}
