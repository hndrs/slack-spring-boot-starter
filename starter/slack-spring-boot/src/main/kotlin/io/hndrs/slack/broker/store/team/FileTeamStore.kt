package io.hndrs.slack.broker.store.team

import com.fasterxml.jackson.annotation.JsonProperty
import io.hndrs.slack.broker.util.JacksonDataClass
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import tools.jackson.databind.ObjectMapper
import tools.jackson.module.kotlin.readValue

/** Development-only, single-process storage. Tokens are written in plaintext. */
class FileTeamStore : TeamStore {
    private val file = dataFile()

    init {
        synchronized(lock) {
            file.parentFile.mkdirs()
            check(!file.exists() || file.isFile) { "$fileName must be a regular file" }
            if (file.length() == 0L) save(emptyList())
        }
    }

    // Older versions appended reinstallations. The latest record for each workspace wins.
    private fun load() = objectMapper.readValue<List<LocalTeam>>(file).associateBy { it.teamId }

    private fun save(teams: Collection<LocalTeam>) {
        val temp = Files.createTempFile(file.parentFile.toPath(), fileName, ".tmp")
        try {
            objectMapper.writeValue(temp.toFile(), teams)
            Files.move(temp, file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temp)
        }
    }

    override fun findById(id: String): Team = synchronized(lock) {
        val team = load()[id] ?: throw TeamNotFoundException("Team $id not found.")
        Team(team.teamId, team.teamName, team.accessToken)
    }

    override fun put(team: Team) = synchronized(lock) {
        val updated = load().toMutableMap()
        updated[team.teamId] = LocalTeam(team.teamId, team.teamName, team.accessToken)
        save(updated.values)
    }

    override fun removeById(id: String) = synchronized(lock) {
        val updated = load().toMutableMap()
        if (updated.remove(id) != null) save(updated.values)
    }

    /**
     * Team that is saved to the file
     */
    @JacksonDataClass
    data class LocalTeam(
        @field: JsonProperty("team_id")
        @param: JsonProperty("team_id")
        val teamId: String,

        @field: JsonProperty("team_name")
        @param: JsonProperty("team_name")
        val teamName: String?,

        @field: JsonProperty("accessToken")
        @param: JsonProperty("accessToken")
        val accessToken: String,
    ) {
        companion object {}
    }

    companion object {

        private val lock = Any()

        private const val fileName = "team-store.json"
        private val objectMapper = ObjectMapper()

        /**
         * Methods to set up the directory and the storage file
         */
        private fun homeDirectory(): String = System.getProperty("user.home")
            ?: throw IllegalArgumentException("Unable to load team-file:'user.home' System property is not set.")

        private fun dataFile(): File = File(homeDirectory(), ".slack/$fileName")
    }
}
