package io.hndrs.slack.broker.exception

import io.hndrs.slack.broker.command.CommandEndpoint
import io.hndrs.slack.broker.event.http.EventEndpoint
import io.hndrs.slack.broker.interactive.InteractiveComponentBroker
import io.hndrs.slack.broker.security.VerificationException
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ControllerAdvice
import org.springframework.web.bind.annotation.ExceptionHandler

@ControllerAdvice(assignableTypes = [CommandEndpoint::class, EventEndpoint::class, InteractiveComponentBroker::class])
class SlackExceptionHandler {

    @ExceptionHandler(IllegalArgumentException::class)
    fun handleIllegalArgumentException(ex: IllegalArgumentException): ResponseEntity<Any> {
        return handleExceptionInternal(ex)
    }

    /**
     * Handle [io.hndrs.slack.broker.security.VerificationException]s
     * This will handle signature verification related exception
     * https://api.slack.com/docs/verifying-requests-from-slack
     */
    @ExceptionHandler(VerificationException::class)
    fun handleVerificationException(ex: VerificationException): ResponseEntity<Any> {
        when {
            LOG.isDebugEnabled -> LOG.debug("Unsuccessful verification attempt", ex)
        }
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ex.message)
    }

    /**
     * This will handle any other unmapped exception thrown by during invocation of any of the brokers
     */
    @ExceptionHandler(Exception::class)
    fun handleExceptionInternal(ex: Exception): ResponseEntity<Any> {
        LOG.error("Slack handler failed with {}", ex.javaClass.name)
        return ResponseEntity.ok(INTERNAL_ERROR_RESPONSE)
    }

    companion object {
        private val LOG = LoggerFactory.getLogger(SlackExceptionHandler::class.java)
        const val INTERNAL_ERROR_RESPONSE = "Something went wrong please try again later"
    }
}
