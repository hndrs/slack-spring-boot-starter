package io.hndrs.slack.broker.autoconfiguration.credentials

/**
 * Default implementation of a [CredentialsProviderChain]
 * Default order:
 *  - [ApplicationEnvironmentCredentialsProvider] when running in Spring
 *  - [CredentialsFileCredentialsProvider]
 *  - [SystemPropertyCredentialsProvider]
 *  - [EnvironmentVariableCredentialsProvider]
 */
class DefaultCredentialsProviderChain(environment: org.springframework.core.env.Environment? = null) :
    CredentialsProviderChain(
        listOfNotNull(
            environment?.let(::ApplicationEnvironmentCredentialsProvider),
            CredentialsFileCredentialsProvider(),
            SystemPropertyCredentialsProvider(),
            EnvironmentVariableCredentialsProvider()
        )
    )
