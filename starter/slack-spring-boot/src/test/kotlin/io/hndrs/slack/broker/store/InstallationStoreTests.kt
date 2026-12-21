package io.hndrs.slack.broker.store

import io.hndrs.slack.broker.credentials.BotCredentials
import io.hndrs.slack.broker.installation.ConfiguredWorkspace
import io.hndrs.slack.broker.installation.Installation
import io.hndrs.slack.broker.store.installation.FileInstallationStore
import io.hndrs.slack.broker.store.installation.InMemoryInstallationStore
import io.hndrs.slack.broker.store.installation.InstallationStore
import io.hndrs.slack.broker.store.team.Team
import java.nio.file.Path
import java.time.Instant
import java.util.concurrent.Executors
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class InstallationStoreTests {
    @TempDir
    lateinit var directory: Path
    private val file get() = directory.resolve("nested/team-store.json").toFile()
    private val now = Instant.parse("2026-01-02T03:04:05.123Z")
    private val grant = Installation(
        Team("T1", "workspace"), BotCredentials("access-secret", "refresh-secret", now.plusSeconds(60)),
        "A1", "B1", "U1", now, setOf("commands", "chat:write"),
    )

    @Test
    fun credentialsAreExcludedFromStringRepresentations() {
        assertFalse(grant.toString().contains("access-secret"))
        assertFalse(grant.toString().contains("refresh-secret"))
    }

    @Test
    fun memoryStorage() = verifyStore(InMemoryInstallationStore())

    @Test
    fun fileStorage() = verifyStore(FileInstallationStore(file))

    private fun verifyStore(store: InstallationStore) {
        assertNull(store.findByTeamId("T1"))
        store.save(grant)
        val saved = store.findByTeamId("T1") as Installation
        assertEquals(grant, saved.copy(credentials = grant.credentials))
        assertEquals("access-secret", saved.credentials.accessToken)
        assertEquals("refresh-secret", saved.credentials.refreshToken)
        assertEquals(now.plusSeconds(60), saved.credentials.expiresAt)
        store.save(grant.copy(team = Team("T2")))
        store.save(grant.copy(credentials = BotCredentials("new"), scopes = emptySet()))
        val replacement = store.findByTeamId("T1") as Installation
        assertEquals("new", replacement.credentials.accessToken)
        assertNull(replacement.credentials.refreshToken)
        assertEquals(emptySet<String>(), replacement.scopes)
        repeat(2) { store.deleteByTeamId("T1") }
        assertNull(store.findByTeamId("T1"))
        assertEquals("T2", store.findByTeamId("T2")?.team?.id)
    }

    @Test
    fun readsLatestLegacyGrantAndDoesNotResurrectDeletedDuplicates() {
        file.parentFile.mkdirs()
        file.writeText(
            """[{"team_id":"T1","team_name":"before","accessToken":"old"},
                {"team_id":"T1","team_name":"after","accessToken":"new"}]"""
        )
        val store = FileInstallationStore(file)
        val current = requireNotNull(store.findByTeamId("T1"))
        assertEquals("after", current.team.name)
        assertEquals("new", current.credentials.accessToken)
        assertEquals(ConfiguredWorkspace::class.java, current.javaClass)
        store.deleteByTeamId("T1")
        assertNull(FileInstallationStore(file).findByTeamId("T1"))
    }

    @Test
    fun independentInstancesSerializeConcurrentWrites() {
        val executor = Executors.newFixedThreadPool(4)
        try {
            val writes = (1..20).map { id ->
                executor.submit { FileInstallationStore(file).save(grant.copy(team = Team("T$id"))) }
            }
            writes.forEach { it.get() }
            val store = FileInstallationStore(file)
            for (id in 1..20) assertEquals("T$id", store.findByTeamId("T$id")?.team?.id)
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun rejectsDirectoryAndInitializesEmptyFile() {
        assertThrows(IllegalStateException::class.java) { FileInstallationStore(directory.toFile()) }
        file.parentFile.mkdirs()
        file.createNewFile()
        assertNull(FileInstallationStore(file).findByTeamId("missing"))
    }
}
