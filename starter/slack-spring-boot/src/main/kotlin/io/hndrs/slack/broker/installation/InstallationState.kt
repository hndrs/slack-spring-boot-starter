package io.hndrs.slack.broker.installation

import jakarta.servlet.http.HttpSession
import java.time.Instant
import java.util.UUID

/** Generate a state for the Slack authorization URL in the initiating browser's session. */
object InstallationState {
    private const val LIFETIME_SECONDS = 600L
    private const val KEY = "io.hndrs.slack.installation.state"

    @JvmStatic
    fun issue(session: HttpSession): String = synchronized(session) {
        val state = UUID.randomUUID().toString()
        session.setAttribute(KEY, state)
        session.setAttribute("$KEY.expiry", Instant.now().plusSeconds(LIFETIME_SECONDS))
        state
    }

    internal fun consume(session: HttpSession, state: String): Boolean = synchronized(session) {
        if (session.getAttribute(KEY) != state) return false
        val expiry = session.getAttribute("$KEY.expiry") as? Instant ?: return false
        session.removeAttribute(KEY)
        session.removeAttribute("$KEY.expiry")
        Instant.now().isBefore(expiry)
    }
}
