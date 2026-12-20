package io.hndrs.slack.broker.autoconfiguration.credentials

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.mock.env.MockEnvironment

internal class CredentialsProviderTest {
    @Test
    fun signingOnlySources() {
        assertEquals("environment", EnvironmentVariableCredentialsProvider(
            mapOf("SLACK_APP_SIGNING_SECRET" to "environment")
        ).signingSecret())
        val spring = MockEnvironment().withProperty("slack.application.signing-secret", "spring")
        assertEquals("spring", DefaultCredentialsProviderChain(spring).signingSecret())
    }

    @Test
    fun environmentVariablesAreRead() {
        assertEquals(
            ApplicationCredentials("test-clientId", "test-clientSecret", "test-signingSecret"),
            EnvironmentVariableCredentialsProvider(
                mapOf(
                    "SLACK_APP_CLIENT_ID" to "test-clientId",
                    "SLACK_APP_CLIENT_SECRET" to "test-clientSecret",
                    "SLACK_APP_SIGNING_SECRET" to "test-signingSecret",
                )
            ).applicationCredentials()
        )
    }

    @Test
    fun springConfigurationTakesPrecedenceOverEnvironmentVariables() {
        val environment = MockEnvironment()
            .withProperty("slack.application.client-id", "id")
            .withProperty("slack.application.client-secret", "secret")
            .withProperty("slack.application.signing-secret", "signing")
        assertEquals(
            ApplicationCredentials("id", "secret", "signing"),
            DefaultCredentialsProviderChain(environment).applicationCredentials()
        )
    }
}
