package io.hndrs.slack.broker

import io.micrometer.core.instrument.observation.DefaultMeterObservationHandler
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import io.micrometer.observation.ObservationRegistry

internal class TestObservations {
    private val meters = SimpleMeterRegistry()
    val registry = ObservationRegistry.create().apply {
        observationConfig().observationHandler(DefaultMeterObservationHandler.builder(meters).build())
    }
    val observations = SlackObservations(registry)

    fun count(name: String, type: String, outcome: String) =
        meters.get("slack.$name").tags("type", type, "outcome", outcome).timers().sumOf { it.count() }
}
