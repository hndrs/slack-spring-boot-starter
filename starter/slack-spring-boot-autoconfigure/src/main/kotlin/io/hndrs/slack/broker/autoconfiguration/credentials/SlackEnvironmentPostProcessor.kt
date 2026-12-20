package io.hndrs.slack.broker.autoconfiguration.credentials

import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties
import org.springframework.boot.EnvironmentPostProcessor
import org.springframework.boot.SpringApplication
import org.springframework.core.env.ConfigurableEnvironment
import org.springframework.core.env.MapPropertySource
import org.springframework.core.env.StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME

class SlackEnvironmentPostProcessor : EnvironmentPostProcessor {
    override fun postProcessEnvironment(environment: ConfigurableEnvironment, application: SpringApplication) {
        if (!environment.getProperty("slack.enabled", Boolean::class.java, true)) return
        val sources = environment.propertySources
        sources[SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME]?.let { system ->
            val aliases = keys.mapNotNull { (key, variable) -> system.getProperty(variable)?.let { key to it } }
            if (aliases.isNotEmpty()) {
                sources.addAfter(SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, MapPropertySource("slackEnv", aliases.toMap()))
            }
        }

        if (environment.getProperty("slack.credentials.file.enabled", Boolean::class.java, true)) {
            addLocalCredentials(environment)
        }
    }

    private fun addLocalCredentials(environment: ConfigurableEnvironment) {
        val home = environment.getProperty("user.home") ?: return
        val file = Path.of(home, ".slack", "credentials")
        if (!Files.isRegularFile(file)) return

        val properties = Properties()
        Files.newBufferedReader(file).use { properties.load(it) }
        val defaults = keys.keys.filterNot(environment::containsProperty)
            .mapNotNull { key -> properties.getProperty(key)?.let { key to it } }
            .toMap(mutableMapOf<String, Any>())
        // Never pair a local token with a workspace ID supplied by the deployment, or vice versa.
        if (environment.containsProperty(TEAM_ID) || environment.containsProperty(BOT_TOKEN)) {
            defaults.remove(TEAM_ID)
            defaults.remove(BOT_TOKEN)
        }
        environment.propertySources.addLast(MapPropertySource("slackLocalCredentials", defaults))
    }

    private companion object {
        const val TEAM_ID = "slack.application.team-id"
        const val BOT_TOKEN = "slack.application.bot-token"
        val keys = mapOf(
            "slack.application.signing-secret" to "SLACK_APP_SIGNING_SECRET",
            "slack.application.client-id" to "SLACK_APP_CLIENT_ID",
            "slack.application.client-secret" to "SLACK_APP_CLIENT_SECRET",
            TEAM_ID to "SLACK_TEAM_ID",
            BOT_TOKEN to "SLACK_BOT_TOKEN",
        )
    }
}
