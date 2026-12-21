package io.hndrs.slack.broker.store

import com.slack.api.Slack
import com.slack.api.methods.MethodsClient
import com.slack.api.methods.request.users.UsersListRequest
import com.slack.api.methods.response.users.UsersListResponse
import com.slack.api.model.ResponseMetadata
import com.slack.api.model.User
import io.hndrs.slack.broker.extensions.sample
import io.hndrs.slack.broker.installation.Installation
import io.hndrs.slack.broker.store.user.InMemoryUserStore
import io.hndrs.slack.broker.store.user.UserInstallationHandler
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class UserInstallationHandlerTest {
    private val installation = Installation.sample()
    private val methods = mockk<MethodsClient>()
    private val slack = mockk<Slack> { every { methods(installation.credentials.accessToken) } returns this@UserInstallationHandlerTest.methods }
    private val store = InMemoryUserStore()
    private val handler = UserInstallationHandler(slack, store)

    private fun page(id: String, cursor: String, deleted: Boolean = false) = UsersListResponse().apply {
        isOk = true
        members = listOf(User().also { it.id = id; it.isDeleted = deleted })
        responseMetadata = ResponseMetadata().also { it.nextCursor = cursor }
    }

    @Test
    fun handlesSparseProfilesAndDeletedAccountsAcrossPages() {
        val requests = mutableListOf<UsersListRequest>()
        every { methods.usersList(capture(requests)) } returnsMany listOf(page("one", "next"), page("two", " ", true))
        handler.onInstallation(installation, Unit)
        assertEquals(listOf(null, "next"), requests.map { it.cursor })
        assertEquals(listOf("one"), store.findByTeam(installation.team.id).map { it.id })
        assertEquals(2, store.findByTeam(installation.team.id, includeDeleted = true).size)
    }

    @Test
    fun failedOrRepeatedPagesLeaveTheStoreUntouched() {
        for (last in listOf(UsersListResponse(), page("two", "next"))) {
            every { methods.usersList(any<UsersListRequest>()) } returnsMany listOf(page("one", "next"), last)
            assertThrows(IllegalStateException::class.java) { handler.onInstallation(installation, Unit) }
            assertTrue(store.findByTeam(installation.team.id, includeDeleted = true).isEmpty())
        }
    }
}
