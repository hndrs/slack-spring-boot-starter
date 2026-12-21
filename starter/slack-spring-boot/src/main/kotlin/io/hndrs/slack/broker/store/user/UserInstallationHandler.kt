package io.hndrs.slack.broker.store.user

import com.slack.api.Slack
import com.slack.api.methods.request.users.UsersListRequest
import io.hndrs.slack.broker.installation.Installation
import io.hndrs.slack.broker.installation.InstallationHandler

/** Fetch the full directory before writing so a failed page cannot publish a partial refresh. */
class UserInstallationHandler(
    private val slack: Slack,
    private val userStore: UserStore,
) : InstallationHandler<Unit> {

    @Suppress("SpreadOperator")
    override fun onInstallation(installation: Installation, context: Unit) {
        val client = slack.methods(installation.credentials.accessToken)
        val users = mutableListOf<User>()
        val seen = mutableSetOf<String>()
        var cursor: String? = null
        do {
            val request = UsersListRequest.builder().limit(BATCH_SIZE).includeLocale(true).cursor(cursor).build()
            val page = client.usersList(request)
            check(page.isOk) { "Slack rejected users.list" }
            users.addAll(page.members.map { userOfMember(it, installation.team.id) })
            cursor = page.responseMetadata?.nextCursor?.trim()?.takeIf { it.isNotEmpty() }
            check(cursor == null || seen.add(cursor)) { "Slack repeated a users.list cursor" }
        } while (cursor != null)
        userStore.put(*users.toTypedArray())
    }

    private companion object {
        const val BATCH_SIZE = 100
    }
}
