package io.hndrs.slack.broker

import io.hndrs.slack.broker.installation.SlackWorkspace

/** Optional handler predicate evaluated before payload matching and fallback selection. */
fun interface WorkspaceMatcher {
    fun supportsWorkspace(workspace: SlackWorkspace): Boolean
}
