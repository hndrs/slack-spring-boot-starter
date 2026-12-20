package io.hndrs.slack.broker.autoconfiguration.credentials

import io.hndrs.slack.broker.credentials.SlackCredentialException
import org.springframework.beans.BeanInstantiationException
import org.springframework.boot.diagnostics.AbstractFailureAnalyzer
import org.springframework.boot.diagnostics.FailureAnalysis

/**
 * [org.springframework.boot.diagnostics.FailureAnalyzer] that helps to identify Slack credential configuration issues
 */
class CredentialsFailureAnalyzer : AbstractFailureAnalyzer<BeanInstantiationException>() {

    override fun analyze(rootFailure: Throwable, cause: BeanInstantiationException): FailureAnalysis? {
        val error = cause.cause as? SlackCredentialException ?: return null
        return FailureAnalysis(DESCRIPTION, ACTION, error)
    }

    companion object {
        private const val DESCRIPTION = "Could not resolve slack app credentials"

        private const val ACTION = "Set slack.application.signing-secret for Slack requests. OAuth also requires client-id and client-secret."
    }
}
