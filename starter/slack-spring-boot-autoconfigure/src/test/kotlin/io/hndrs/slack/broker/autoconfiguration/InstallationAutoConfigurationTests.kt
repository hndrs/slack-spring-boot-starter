package io.hndrs.slack.broker.autoconfiguration

import io.hndrs.slack.broker.installation.InstallationEndpoint
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration

@DisplayName("Test Installation Auto configuration")
class InstallationAutoConfigurationTests {

    private val contextRunner = TestApplicationContext.base()
        .withSystemProperties(
            "slack.oauth.enabled=true", "slack.oauth.scopes=commands",
            "slack.oauth.error-redirect-url:http://localhost:8080/installation/error",
            "slack.oauth.success-redirect-url:http://localhost:8080/installation/success"
        )
        .withConfiguration(
            AutoConfigurations.of(
                BaseAutoConfiguration::class.java, SlackCredentialsAutoConfiguration::class.java,
                InstallationEndpointAutoConfiguration::class.java,
                InstallationStoreAutoConfiguration::class.java,
                WebMvcAutoConfiguration::class.java
            )
        )

    @DisplayName("InstallationBroker Registration")
    @Test
    fun installationBrokerRegistration() {
        contextRunner.run {
            Assertions.assertDoesNotThrow { it.getBean(InstallationEndpoint::class.java) }
        }
    }
}
