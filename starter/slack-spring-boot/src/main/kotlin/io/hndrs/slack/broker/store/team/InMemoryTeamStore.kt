package io.hndrs.slack.broker.store.team

/**
 * In Memory TeamStore
 * This Default implementation should not be used on production environments
 */
class InMemoryTeamStore(private val teams: MutableMap<String, Team> = mutableMapOf()) : TeamStore {

    @Synchronized
    override fun findById(id: String): Team {
        return teams[id] ?: throw TeamNotFoundException("team with id $id not found")
    }

    @Synchronized
    override fun put(team: Team) {
        teams[team.teamId] = team
    }

    @Synchronized
    override fun removeById(id: String) {
        teams.remove(id)
    }
}
