package io.hndrs.slack.broker.autoconfiguration

import io.hndrs.slack.broker.SlackObservations
import io.hndrs.slack.broker.annotation.SlackCommand
import io.hndrs.slack.broker.annotation.SlackEvent
import io.hndrs.slack.broker.installation.SlackWorkspaceResolver
import io.hndrs.slack.broker.observation.SlackAcknowledgementObservationContext
import io.hndrs.slack.broker.observation.SlackAcknowledgementObservationConvention
import io.hndrs.slack.broker.observation.SlackHandlerObservationContext
import io.hndrs.slack.broker.observation.SlackHandlerObservationConvention
import io.hndrs.slack.broker.observation.SlackRequestObservationConvention
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.micrometer.common.KeyValues
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.observation.ObservationRegistry
import io.micrometer.tracing.handler.DefaultTracingObservationHandler
import io.micrometer.tracing.otel.bridge.OtelCurrentTraceContext
import io.micrometer.tracing.otel.bridge.OtelTracer
import io.opentelemetry.api.common.AttributeKey
import io.opentelemetry.api.trace.StatusCode
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter
import io.opentelemetry.sdk.trace.SdkTracerProvider
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor
import java.time.Instant
import java.util.HexFormat
import java.util.concurrent.TimeUnit
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import org.springframework.beans.factory.getBean
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.micrometer.metrics.autoconfigure.MetricsAutoConfiguration
import org.springframework.boot.micrometer.metrics.autoconfigure.export.simple.SimpleMetricsExportAutoConfiguration
import org.springframework.boot.micrometer.observation.autoconfigure.ObservationAutoConfiguration
import org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.setup.DefaultMockMvcBuilder
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.filter.ServerHttpObservationFilter

class SlackObservabilityTest : FunSpec() {
    private val runner = TestApplicationContext.base()
        .withPropertyValues("slack.events.path=/custom/events")
        .withBean(SlackWorkspaceResolver::class.java, { SlackWorkspaceResolver.singleWorkspace("team-private", "secret") })
        .withBean("listener", Listener::class.java)
        .withConfiguration(AutoConfigurations.of(
            BaseAutoConfiguration::class.java, SlackCredentialsAutoConfiguration::class.java,
            EventEndpointAutoConfiguration::class.java, EventStoreAutoConfiguration::class.java,
            CommandEndpointAutoConfiguration::class.java, WebMvcAutoConfiguration::class.java,
        ))

    private val monitored = runner.withConfiguration(AutoConfigurations.of(
        MetricsAutoConfiguration::class.java, SimpleMetricsExportAutoConfiguration::class.java,
        ObservationAutoConfiguration::class.java,
    ))

    class Listener {
        var attempts = 0

        @SlackCommand("/probe")
        fun probe() {
            error("private-command-failure")
        }

        @SlackEvent("test_event")
        fun receive() {
            check(++attempts > 1) { "private-error-detail" }
        }
    }

    private fun deliver(mvc: MockMvc, attempt: Int, event: String = "test_event"): Int {
        val body = """{"type":"event_callback","team_id":"team-private","api_app_id":"A","token":"t",
            "event_id":"private-id","event_time":1,"event":{"type":"$event","user":"private-user","channel":"private-channel","text":"private-text"}}"""
        return signedPost(mvc, "/custom/events", MediaType.APPLICATION_JSON, body, attempt)
    }

    private fun signedPost(mvc: MockMvc, path: String, mediaType: MediaType, body: String, attempt: Int): Int {
        val timestamp = Instant.now().epochSecond
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec("signingsecret".toByteArray(), "HmacSHA256"))
        val signature = HexFormat.of().formatHex(mac.doFinal("v0:$timestamp:$body".toByteArray()))
        val request = post(path).contentType(mediaType).content(body)
            .header("X-Slack-Request-Timestamp", timestamp)
        if (attempt >= 0) request.header("X-Slack-Signature", "v0=$signature")
        if (attempt > 0) request.header("X-Slack-Retry-Num", attempt).header("X-Slack-Retry-Reason", "http_error")
        return mvc.perform(request).andReturn().response.status
    }

    private fun trace(
        identifiers: Boolean = false,
        http: Boolean = false,
        block: (MockMvc, InMemorySpanExporter, MeterRegistry) -> Unit,
    ) {
        val exporter = InMemorySpanExporter.create()
        SdkTracerProvider.builder().addSpanProcessor(SimpleSpanProcessor.create(exporter)).build().use { provider ->
            val tracer = OtelTracer(provider.get("slack-test"), OtelCurrentTraceContext()) {}
            val app = if (identifiers) monitored.withPropertyValues("slack.observability.include-identifiers=true") else monitored
            app.run { context ->
                val registry = context.getBean<ObservationRegistry>()
                registry.observationConfig().observationHandler(DefaultTracingObservationHandler(tracer))
                val builder = MockMvcBuilders.webAppContextSetup(context)
                if (http) builder.addFilters<DefaultMockMvcBuilder>(ServerHttpObservationFilter(registry))
                block(builder.build(), exporter, context.getBean())
                registry.currentObservation shouldBe null
                tracer.currentSpan() shouldBe null
            }
        }
    }

    init {
        test("failed deliveries nest the request and handler under the acknowledgement and redact errors") {
            trace(http = true) { mvc, exporter, _ ->
                deliver(mvc, 0) shouldBe 503
                val spans = exporter.finishedSpanItems
                val acknowledgement = spans.single { it.name == "slack.acknowledgement" }
                val request = spans.single { it.name == "slack.event test_event" }
                val handler = spans.single { it.name == "slack.handler listener.receive" }
                val server = spans.single { !it.name.startsWith("slack.") }
                acknowledgement.parentSpanId shouldBe server.spanId
                request.parentSpanId shouldBe acknowledgement.spanId
                handler.parentSpanId shouldBe request.spanId
                listOf(acknowledgement, request, handler).all { it.status.statusCode == StatusCode.ERROR } shouldBe true
                spans.toString().contains("private") shouldBe false
            }
        }

        test("a best-effort command handler can fail while the delivery succeeds") {
            trace { mvc, exporter, _ ->
                val body = "token=t&team_id=team-private&team_domain=d&channel_id=C&channel_name=c&user_id=U&user_name=u" +
                    "&command=%2Fprobe&text=private-text&response_url=url&trigger_id=i&api_app_id=A"
                signedPost(mvc, "/commands", MediaType.APPLICATION_FORM_URLENCODED, body, 0) shouldBe 200
                val spans = exporter.finishedSpanItems
                spans.single { it.name == "slack.handler listener.probe" }.status.statusCode shouldBe StatusCode.ERROR
                spans.single { it.name == "slack.command /probe" }.status.statusCode shouldBe StatusCode.UNSET
                spans.single { it.name == "slack.acknowledgement" }.status.statusCode shouldBe StatusCode.UNSET
                spans.toString().contains("private") shouldBe false
            }
        }

        test("retry and duplicate events preserve trace context without repeating a handler") {
            trace { mvc, exporter, _ ->
                deliver(mvc, 0) shouldBe 503
                deliver(mvc, 1) shouldBe 200
                exporter.reset()
                deliver(mvc, 2) shouldBe 200
                val spans = exporter.finishedSpanItems
                spans.size shouldBe 2
                val request = spans.single { it.name == "slack.event test_event" }
                request.events.map { it.name } shouldBe listOf("slack.retry.received", "slack.event.duplicate")
                request.attributes.get(AttributeKey.stringKey("slack.retry.number")) shouldBe "2"
                request.attributes.get(AttributeKey.stringKey("slack.retry.reason")) shouldBe "http_error"
                request.status.statusCode shouldBe StatusCode.UNSET
            }
        }

        test("only opted-in traces carry identifiers and unmatched names stay bounded") {
            trace(identifiers = true) { mvc, exporter, meters ->
                deliver(mvc, 0, "private-unregistered") shouldBe 200
                val request = exporter.finishedSpanItems.single { it.name == "slack.event" }
                request.events.map { it.name } shouldBe listOf("slack.handler.unmatched")
                fun attribute(key: String) = request.attributes.get(AttributeKey.stringKey("slack.$key.id"))
                attribute("user") shouldBe "private-user"
                attribute("team") shouldBe "team-private"
                attribute("channel") shouldBe "private-channel"
                attribute("event") shouldBe "private-id"
                request.toString().contains("private-text") shouldBe false
                request.toString().contains("private-unregistered") shouldBe false
                meters.meters.flatMap { it.id.tags }.any { "private" in it.value } shouldBe false
            }
        }

        test("retries and duplicates are distinct from handler invocations") {
            monitored.run { context ->
                val mvc = MockMvcBuilders.webAppContextSetup(context).build()
                (-1..2).map { deliver(mvc, it) } shouldBe listOf(401, 503, 200, 200)
                val meters = context.getBean<MeterRegistry>()
                fun count(name: String, vararg tags: String) =
                    meters.get("slack.$name").tag("type", "event").tags(*tags).timers().sumOf { it.count() }
                count("acknowledgement", "retry", "true", "outcome", "success") shouldBe 2L
                count("acknowledgement", "retry", "false", "outcome", "failure") shouldBe 2L
                count("request", "outcome", "failure") shouldBe 1L
                count("request", "outcome", "success") shouldBe 1L
                count("request", "outcome", "duplicate") shouldBe 1L
                count("handler", "handler", "listener.receive", "outcome", "failure") shouldBe 1L
                count("handler", "handler", "listener.receive", "outcome", "success") shouldBe 1L
                meters.meters.flatMap { it.id.tags }.any { "private" in it.value } shouldBe false
                context.getBean<ObservationRegistry>().currentObservation shouldBe null
            }
        }

        test("the timer uses application buckets without classifying latency") {
            monitored.withPropertyValues("management.metrics.distribution.slo.slack.acknowledgement=100ms,700ms").run { context ->
                deliver(MockMvcBuilders.webAppContextSetup(context).build(), -1) shouldBe 401
                val timer = context.getBean<MeterRegistry>().get("slack.acknowledgement").timer()
                timer.id.getTag("latency") shouldBe null
                timer.count() shouldBe 1L
                timer.takeSnapshot().histogramCounts().map { it.bucket(TimeUnit.MILLISECONDS) } shouldBe listOf(100.0, 700.0)
            }
        }

        test("custom conventions control names and tags") {
            monitored
                .withBean(SlackRequestObservationConvention::class.java, {
                    object : SlackRequestObservationConvention() {
                        override fun getName() = "app.delivery"
                    }
                })
                .withBean(SlackHandlerObservationConvention::class.java, {
                    object : SlackHandlerObservationConvention() {
                        override fun getLowCardinalityKeyValues(context: SlackHandlerObservationContext) =
                            KeyValues.of("operation", context.handler, "result", context.outcome)
                    }
                })
                .withBean(SlackAcknowledgementObservationConvention::class.java, {
                    object : SlackAcknowledgementObservationConvention() {
                        override fun getLowCardinalityKeyValues(context: SlackAcknowledgementObservationContext) =
                            super.getLowCardinalityKeyValues(context).and("status", context.status.toString())
                    }
                })
                .run { context ->
                    deliver(MockMvcBuilders.webAppContextSetup(context).build(), 0) shouldBe 503
                    val meters = context.getBean<MeterRegistry>()
                    meters.get("app.delivery").tag("outcome", "failure").timer().count() shouldBe 1L
                    meters.find("slack.request").timer() shouldBe null
                    val handler = meters.get("slack.handler").tag("operation", "listener.receive").timer()
                    handler.id.getTag("result") shouldBe "failure"
                    handler.id.getTag("handler") shouldBe null
                    meters.get("slack.acknowledgement").tags("status", "503", "retry", "false").timer().count() shouldBe 1L
                }
        }

        test("observations are optional") {
            runner.run { it.getBean<SlackObservations>().registry shouldBe ObservationRegistry.NOOP }
            monitored.withPropertyValues("slack.observability.enabled=false").run {
                it.getBean<SlackObservations>().registry shouldBe ObservationRegistry.NOOP
            }
        }
    }
}
