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
        return FailureAnalysis(error.message, "Check the Slack application properties or the corresponding provider bean.", error)
    }
}
