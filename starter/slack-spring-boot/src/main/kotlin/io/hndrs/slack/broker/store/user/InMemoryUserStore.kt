package io.hndrs.slack.broker.store.user

/**
 * In Memory UserStore
 * This Default implementation should not be used on production environments
 */
class InMemoryUserStore(private val inMemoryUsers: MutableMap<String, User> = mutableMapOf()) : UserStore {
    @Synchronized
    override fun findByTeam(teamId: String, includeDeleted: Boolean): List<User> {
        return inMemoryUsers.filterValues { it.teamId == teamId && (includeDeleted || !it.isDeleted) }.values.toList()
    }

    @Synchronized
    override fun findById(id: String): User {
        return inMemoryUsers[id] ?: throw UserNotFoundException("User with id $id not found")
    }

    @Synchronized
    override fun put(vararg users: User) {
        users.forEach { user ->
            inMemoryUsers[user.id] = user
        }
    }

    @Synchronized
    override fun update(newUser: User) {
        inMemoryUsers.replace(newUser.id, newUser)
    }
}
