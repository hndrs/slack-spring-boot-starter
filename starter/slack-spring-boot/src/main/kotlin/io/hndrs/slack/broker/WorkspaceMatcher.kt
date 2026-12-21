package io.hndrs.slack.broker

import io.hndrs.slack.broker.installation.SlackWorkspace

/** Optional handler predicate evaluated after payload matching and before fallback selection. */
fun interface WorkspaceMatcher {
    fun supportsWorkspace(workspace: SlackWorkspace): Boolean
}
