package io.hndrs.slack.broker.store.team

/**
 * Used to handle App-installations
 */
interface TeamStore {

    /**
     * returns a [Team] by its Id
     * @param id the teamId you want to find a [Team] for
     */
    fun findById(id: String): Team

    /**
     * Insert or replace the installation for this workspace, including its access token.
     * @param team the [Team] you want to add
     */
    fun put(team: Team)

    /**
     * removes a [Team] by its Id
     * @id the id of the [Team] you want to remove
     */
    fun removeById(id: String)
}

/**
 * Exception that is thrown when a requested team is not existing
 *
 * @property message the detailed error message
 */
class TeamNotFoundException(override val message: String?) : RuntimeException(message)

/**
 * describes a Team that installed your App
 */
data class Team(
    val teamId: String,
    val teamName: String?,
    val accessToken: String,
) {
    companion object {}
}
