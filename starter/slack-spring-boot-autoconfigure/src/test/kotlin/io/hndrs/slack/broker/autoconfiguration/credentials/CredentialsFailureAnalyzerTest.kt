package io.hndrs.slack.broker.autoconfiguration.credentials

import io.hndrs.slack.broker.credentials.SlackCredentialException
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.BeanInstantiationException

internal class CredentialsFailureAnalyzerTest {

    @Test
    @DisplayName("Application Credentials Exceptions")
    fun testFailureAnalyzerWhenCauseSlackCredentialException() {
        val beanInstantiationException =
            BeanInstantiationException(String::class.java, "Message", SlackCredentialException("Any Reason"))

        val analyze = CredentialsFailureAnalyzer().analyze(beanInstantiationException)
        Assertions.assertNotNull(analyze)
    }

    @Test
    @DisplayName("Other Exceptions")
    fun testFailureAnalyzerWhenCauseNotSlackCredentialException() {
        val beanInstantiationException =
            BeanInstantiationException(String::class.java, "Message", IllegalStateException())

        val analyze = CredentialsFailureAnalyzer().analyze(beanInstantiationException)
        Assertions.assertNull(analyze)
    }
}
