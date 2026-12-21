package io.hndrs.slack.broker.store.team

/** Slack workspace identity, independent of any bot grant. */
data class Team(val id: String, val name: String? = null)
