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
@JsonSerialize(using = InstantToUnixTimestampIntSerializer::class)
@JsonDeserialize(using = UnixTimestampIntToInstantDeserializer::class)
annotation class InstantToInt

class InstantToUnixTimestampIntSerializer : ValueSerializer<Instant>() {

    override fun serialize(value: Instant, gen: JsonGenerator, serializers: SerializationContext?) {
        gen.writeNumber(value.epochSecond)
    }
}

class UnixTimestampIntToInstantDeserializer : ValueDeserializer<Instant>() {

    override fun deserialize(p: JsonParser, ctxt: DeserializationContext?): Instant =
        Instant.ofEpochSecond(p.longValue)
}
