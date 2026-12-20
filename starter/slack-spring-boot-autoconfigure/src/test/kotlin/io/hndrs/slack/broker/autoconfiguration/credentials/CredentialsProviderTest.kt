package io.hndrs.slack.broker.autoconfiguration.credentials

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.mock.env.MockEnvironment

internal class CredentialsProviderTest {
    @Test
    fun environmentVariablesAreRead() {
        assertEquals(
            ApplicationCredentials("test-clientId", "test-clientSecret", "test-signingSecret"),
            EnvironmentVariableCredentialsProvider().applicationCredentials()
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
