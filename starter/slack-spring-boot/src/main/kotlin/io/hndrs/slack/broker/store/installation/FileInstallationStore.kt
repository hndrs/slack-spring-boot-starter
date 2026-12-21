package io.hndrs.slack.broker.store.installation

import com.fasterxml.jackson.annotation.JsonProperty
import io.hndrs.slack.broker.credentials.BotCredentials
import io.hndrs.slack.broker.installation.ConfiguredWorkspace
import io.hndrs.slack.broker.installation.Installation
import io.hndrs.slack.broker.installation.SlackWorkspace
import io.hndrs.slack.broker.store.team.Team
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.time.Instant
import tools.jackson.module.kotlin.jacksonObjectMapper
import tools.jackson.module.kotlin.readValue

/** Development-only, single-process storage. Both access and refresh tokens are plaintext. */
class FileInstallationStore(
    private val file: File = File(requireNotNull(System.getProperty("user.home")), ".slack/team-store.json"),
) : InstallationStore {
    init {
        synchronized(lock) {
            file.absoluteFile.parentFile.mkdirs()
            check(!file.exists() || file.isFile) { "Installation store must be a regular file" }
            if (file.length() == 0L) write(emptyList())
        }
    }

    // Existing files may contain duplicate workspaces. Keep the most recent record.
    private fun load() = mapper.readValue<List<Record>>(file).associateByTo(linkedMapOf()) { it.teamId }

    private fun write(records: Collection<Record>) {
        val temp = Files.createTempFile(file.absoluteFile.parentFile.toPath(), "installations", ".tmp")
        try {
            mapper.writeValue(temp.toFile(), records)
            Files.move(temp, file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temp)
        }
    }

    override fun findByTeamId(teamId: String): SlackWorkspace? = synchronized(lock) {
        load()[teamId]?.workspace()
    }

    override fun save(installation: Installation) = synchronized(lock) {
        val updated = load()
        updated[installation.team.id] = Record(
            installation.team.id, installation.team.name, installation.credentials.accessToken,
            installation.credentials.refreshToken, installation.credentials.expiresAt, installation.appId,
            installation.botUserId, installation.installedBy, installation.installedAt, installation.scopes,
        )
        write(updated.values)
    }

    override fun deleteByTeamId(teamId: String) = synchronized(lock) {
        val updated = load()
        if (updated.remove(teamId) != null) write(updated.values)
    }

    private class Record(
        @param:JsonProperty("team_id") @get:JsonProperty("team_id") val teamId: String,
        @param:JsonProperty("team_name") @get:JsonProperty("team_name") val teamName: String?,
        val accessToken: String,
        val refreshToken: String? = null,
        val expiresAt: Instant? = null,
        val appId: String? = null,
        val botUserId: String? = null,
        val installedBy: String? = null,
        val installedAt: Instant? = null,
        val scopes: Set<String> = emptySet(),
    ) {
        fun workspace(): SlackWorkspace {
            val team = Team(teamId, teamName)
            val credentials = BotCredentials(accessToken, refreshToken, expiresAt)
            return when {
                appId == null || botUserId == null -> ConfiguredWorkspace(team, credentials)
                installedBy == null || installedAt == null -> ConfiguredWorkspace(team, credentials)
                else -> Installation(team, credentials, appId, botUserId, installedBy, installedAt, scopes)
            }
        }
    }

    private companion object {
        val lock = Any()
        val mapper = jacksonObjectMapper()
    }
}
