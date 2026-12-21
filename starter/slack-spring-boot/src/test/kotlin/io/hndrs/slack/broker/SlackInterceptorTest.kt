package io.hndrs.slack.broker

import com.slack.api.model.event.UserChangeEvent
import io.hndrs.slack.broker.event.SlackEvent
import io.hndrs.slack.broker.event.http.EventEndpoint
import io.hndrs.slack.broker.installation.SlackWorkspaceResolver
import io.hndrs.slack.broker.store.event.InMemoryEventStore
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.springframework.http.HttpHeaders

class SlackInterceptorTest {
    private val context = SlackContext("T1", "payload", HttpHeaders.EMPTY)
    private val calls = mutableListOf<String>()

    private fun record(name: String, accept: Boolean = true) = object : SlackInterceptor {
        override fun preHandle(context: SlackContext): Boolean {
            calls.add(name)
            return accept
        }

        override fun afterCompletion(context: SlackContext, exception: Throwable?) {
            calls.add("$name:${exception?.message ?: "ok"}")
        }
    }

    @Test
    fun completionUnwindsInReverseOrder() {
        listOf(record("a"), record("b")).intercept(context) { calls.add("dispatch") }
        assertEquals(listOf("a", "b", "dispatch", "b:ok", "a:ok"), calls)
    }

    @Test
    fun vetoCompletesPreviouslyAcceptedInterceptorsOnly() {
        listOf(record("a"), record("b", false), record("c")).intercept(context) { error("unexpected dispatch") }
        assertEquals(listOf("a", "b", "a:ok"), calls)
    }

    @Test
    fun completionErrorsCannotHideOriginalFailureOrSkipCleanup() {
        val broken = object : SlackInterceptor {
            override fun afterCompletion(context: SlackContext, exception: Throwable?) = error("cleanup")
        }
        val original = IllegalStateException("dispatch")
        val thrown = assertThrows(IllegalStateException::class.java) {
            listOf(record("a"), broken).intercept(context) { throw original }
        }
        assertSame(original, thrown)
        assertEquals(listOf("a", "a:dispatch"), calls)
    }

    @Test
    fun failedPreHandleIsRetryableButVetoCompletesEvent() {
        val event = SlackEvent.sample(UserChangeEvent()).copy(teamId = "T1")
        var requests = 0
        val gate = object : SlackInterceptor {
            override fun preHandle(context: SlackContext): Boolean {
                assertSame(event, context.payload)
                assertEquals("T1", context.teamId)
                if (++requests == 1) error("retry")
                return false
            }
        }
        val endpoint = EventEndpoint(emptyList(), SlackWorkspaceResolver.singleWorkspace("T1", "token"), InMemoryEventStore(), listOf(record("a"), gate))
        assertThrows(RuntimeException::class.java) { endpoint.receiveEvents(event, HttpHeaders.EMPTY) }
        repeat(2) { endpoint.receiveEvents(event, HttpHeaders.EMPTY) }
        assertEquals(2, requests)
        assertEquals(listOf("a", "a:retry", "a", "a:ok"), calls)
    }
}
