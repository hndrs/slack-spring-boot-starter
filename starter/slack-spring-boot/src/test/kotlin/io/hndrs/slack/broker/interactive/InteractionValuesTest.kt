package io.hndrs.slack.broker.interactive

import com.slack.api.model.kotlin_extension.block.element.ButtonElementBuilder
import com.slack.api.model.view.ViewState
import com.slack.api.util.json.GsonFactory
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

class InteractionValuesTest : FunSpec({
    val gson = GsonFactory.createSnakeCase()

    fun decode(fields: String, type: Class<*> = String::class.java): Any {
        val payload = gson.fromJson(
            """{"team":{"id":"T"},"actions":[{"action_id":"pick",$fields}]}""",
            BlockActionPayload::class.java,
        )
        return ActionValue.decode(payload, "pick", type)
    }

    test("strings retain their exact contents and the button limit counts Unicode code points") {
        val value = "🚀".repeat(2000)
        ActionValue.encode(value) shouldBe value
        shouldThrow<IllegalArgumentException> { ActionValue.encode(value + "!") }
        val json = """{"raw":true}"""
        decode(""""value":${gson.toJson(json)}""") shouldBe json
    }

    test("the SDK button DSL preserves plain strings and checks the serialized size of typed values") {
        val button = ButtonElementBuilder()
        button.value("production")
        button.build().value shouldBe "production"
        shouldThrow<IllegalArgumentException> { button.value(mapOf("id" to "a".repeat(2000))) }
    }

    test("action values include native Slack selections and scalar conversions") {
        val id = UUID.randomUUID()
        decode(""""selected_option":{"value":"$id"}""", UUID::class.java) shouldBe id
        decode(""""selected_user":"U1"""") shouldBe "U1"
        decode(""""selected_channel":"C1"""") shouldBe "C1"
        decode(""""selected_conversation":"D1"""") shouldBe "D1"
        decode(""""selected_date":"2026-03-04"""", LocalDate::class.java) shouldBe LocalDate.of(2026, 3, 4)
        decode(""""selected_time":"14:05"""", LocalTime::class.java) shouldBe LocalTime.of(14, 5)
        decode(""""selected_date_time":1713900000""", Long::class.java) shouldBe 1713900000L
        decode(""""selected_users":["U1"]""", List::class.java) shouldBe listOf("U1")
        decode(""""selected_channels":["C1"]""", List::class.java) shouldBe listOf("C1")
        decode(""""selected_conversations":[]""", List::class.java) shouldBe emptyList<String>()
    }

    test("the form keeps text as text, extracts IDs and preserves empty selections") {
        val state = gson.fromJson(
            """{"values":{"block":{
                "subject":{"value":"hello"},
                "user":{"selected_user":"U"},
                "channel":{"selected_channel":"C"},
                "conversation":{"selected_conversation":"D"},
                "time":{"selected_time":"15:30"},
                "instant":{"selected_date_time":1713900000},
                "channels":{"selected_channels":["C"]},
                "conversations":{"selected_conversations":["D"]},
                "choices":{"selected_options":[{"value":"one"},{"value":"two"}]},
                "empty":{"selected_options":[]},
                "attachments":{"files":[{"id":"F"}]}
            }}}""", ViewState::class.java,
        )
        FormValues.decode(state, Map::class.java) shouldBe mapOf(
            "subject" to "hello", "user" to "U", "channel" to "C", "conversation" to "D",
            "time" to "15:30", "instant" to 1713900000, "channels" to listOf("C"),
            "conversations" to listOf("D"), "choices" to listOf("one", "two"),
            "empty" to emptyList<String>(), "attachments" to listOf("F"),
        )
        shouldThrow<IllegalArgumentException> { FormValues.decode(null, Map::class.java) }
    }
})
