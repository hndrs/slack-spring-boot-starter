package io.hndrs.slack.broker.autoconfiguration

import io.hndrs.slack.broker.SlackObservations
import io.hndrs.slack.broker.annotation.SlackEvent
import io.hndrs.slack.broker.installation.SlackWorkspaceResolver
import io.hndrs.slack.broker.observation.SlackAcknowledgementObservationContext
import io.hndrs.slack.broker.observation.SlackAcknowledgementObservationConvention
import io.hndrs.slack.broker.observation.SlackHandlerObservationContext
import io.hndrs.slack.broker.observation.SlackHandlerObservationConvention
import io.hndrs.slack.broker.observation.SlackRequestObservationConvention
import io.kotest.matchers.shouldBe
import io.micrometer.common.KeyValues
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.observation.ObservationRegistry
import java.time.Instant
import java.util.HexFormat
import java.util.concurrent.TimeUnit
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.getBean
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.micrometer.metrics.autoconfigure.MetricsAutoConfiguration
import org.springframework.boot.micrometer.metrics.autoconfigure.export.simple.SimpleMetricsExportAutoConfiguration
import org.springframework.boot.micrometer.observation.autoconfigure.ObservationAutoConfiguration
import org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.setup.MockMvcBuilders

class SlackObservabilityTest {
    private val runner = TestApplicationContext.base()
        .withPropertyValues("slack.events.path=/custom/events")
        .withBean(SlackWorkspaceResolver::class.java, { SlackWorkspaceResolver.singleWorkspace("team-private", "secret") })
        .withBean("listener", Listener::class.java)
        .withConfiguration(AutoConfigurations.of(
            BaseAutoConfiguration::class.java, SlackCredentialsAutoConfiguration::class.java,
            EventEndpointAutoConfiguration::class.java, EventStoreAutoConfiguration::class.java,
            WebMvcAutoConfiguration::class.java,
        ))

    private val monitored = runner.withConfiguration(AutoConfigurations.of(
        MetricsAutoConfiguration::class.java, SimpleMetricsExportAutoConfiguration::class.java,
        ObservationAutoConfiguration::class.java,
    ))

    class Listener {
        var attempts = 0

        @SlackEvent("test_event")
        fun receive() {
            check(++attempts > 1)
        }
    }

    private fun deliver(mvc: MockMvc, attempt: Int): Int {
        val body = """{"type":"event_callback","team_id":"team-private","api_app_id":"A","token":"t",
            "event_id":"private-id","event_time":1,"event":{"type":"test_event"}}"""
        val timestamp = Instant.now().epochSecond
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec("signingsecret".toByteArray(), "HmacSHA256"))
        val signature = HexFormat.of().formatHex(mac.doFinal("v0:$timestamp:$body".toByteArray()))
        val request = post("/custom/events").contentType(MediaType.APPLICATION_JSON).content(body)
            .header("X-Slack-Request-Timestamp", timestamp)
        if (attempt >= 0) request.header("X-Slack-Signature", "v0=$signature")
        if (attempt > 0) request.header("X-Slack-Retry-Num", attempt)
        return mvc.perform(request).andReturn().response.status
    }

    @Test
    fun retriesAndDuplicatesAreDistinctFromHandlerInvocations() {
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

    @Test
    fun timerUsesApplicationBucketsWithoutClassifyingLatency() {
        monitored.withPropertyValues("management.metrics.distribution.slo.slack.acknowledgement=100ms,700ms").run { context ->
            deliver(MockMvcBuilders.webAppContextSetup(context).build(), -1) shouldBe 401
            val timer = context.getBean<MeterRegistry>().get("slack.acknowledgement").timer()
            timer.id.getTag("latency") shouldBe null
            timer.count() shouldBe 1L
            timer.takeSnapshot().histogramCounts().map { it.bucket(TimeUnit.MILLISECONDS) } shouldBe listOf(100.0, 700.0)
        }
    }

    @Test
    fun customConventionsControlNamesAndTags() {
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

    @Test
    fun optionalObservations() {
        runner.run { it.getBean<SlackObservations>().registry shouldBe ObservationRegistry.NOOP }
        monitored.withPropertyValues("slack.observability.enabled=false").run {
            it.getBean<SlackObservations>().registry shouldBe ObservationRegistry.NOOP
        }
    }
}
