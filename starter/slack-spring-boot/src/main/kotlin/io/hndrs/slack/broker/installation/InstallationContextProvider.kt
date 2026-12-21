package io.hndrs.slack.broker.installation

import jakarta.servlet.http.HttpServletRequest

/** Create an immutable, session-safe value from the authorized installation request. */
fun interface InstallationContextProvider<out T : Any> {
    fun provide(request: HttpServletRequest): T
}
