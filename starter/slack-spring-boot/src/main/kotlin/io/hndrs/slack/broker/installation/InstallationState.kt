package io.hndrs.slack.broker.installation

import jakarta.servlet.http.HttpSession
import java.io.Serializable
import java.time.Instant
import java.util.UUID

/** Generate a state for the Slack authorization URL in the initiating browser's session. */
object InstallationState {
    private const val LIFETIME_SECONDS = 600L
    private const val KEY = "io.hndrs.slack.installation.state"

    internal data class Pending(
        val state: String,
        val expiresAt: Instant,
        val context: Any?,
    ) : Serializable

    @JvmStatic
    @JvmOverloads
    fun issue(session: HttpSession, context: Any = Unit): String = synchronized(session) {
        val state = UUID.randomUUID().toString()
        session.setAttribute(KEY, Pending(state, Instant.now().plusSeconds(LIFETIME_SECONDS), context.takeUnless { it === Unit }))
        state
    }

    internal fun consume(session: HttpSession, state: String): Any? = synchronized(session) {
        val pending = session.getAttribute(KEY) as? Pending ?: return null
        if (pending.state != state) return null
        session.removeAttribute(KEY)
        (pending.context ?: Unit).takeIf { Instant.now().isBefore(pending.expiresAt) }
    }
}
