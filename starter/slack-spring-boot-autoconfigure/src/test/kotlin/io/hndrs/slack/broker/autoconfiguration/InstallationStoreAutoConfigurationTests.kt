package io.hndrs.slack.broker.autoconfiguration

import io.hndrs.slack.broker.installation.Installation
import io.hndrs.slack.broker.store.installation.FileInstallationStore
import io.hndrs.slack.broker.store.installation.InMemoryInstallationStore
import io.hndrs.slack.broker.store.installation.InstallationStore
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

class InstallationStoreAutoConfigurationTests {

    @DisplayName("Custom InstallationStore Registration")
    @Test
    fun teamCustomStoreRegistration() {
        TestApplicationContext.base()
            .withConfiguration(
                AutoConfigurations.of(
                    InstallationStoreAutoConfiguration::class.java,
                    WebMvcAutoConfiguration::class.java
                )
            )
            .withUserConfiguration(TestConfiguration::class.java)
            .run {
                Assertions.assertDoesNotThrow { it.getBean(InstallationStore::class.java) }
                Assertions.assertTrue(it.getBean(InstallationStore::class.java) is TestInstallationStore)
            }

        TestApplicationContext.base()
            .withConfiguration(
                AutoConfigurations.of(
                    InstallationStoreAutoConfiguration::class.java,
                    WebMvcAutoConfiguration::class.java
                )
            )
            .withUserConfiguration(TestConfiguration::class.java)
            .withPropertyValues("slack.store.installation.type:memory")
            .run {
                Assertions.assertDoesNotThrow { it.getBean(InstallationStore::class.java) }
                Assertions.assertTrue(it.getBean(InstallationStore::class.java) is TestInstallationStore)
            }

        TestApplicationContext.base()
            .withConfiguration(
                AutoConfigurations.of(
                    InstallationStoreAutoConfiguration::class.java,
                    WebMvcAutoConfiguration::class.java
                )
            )
            .withUserConfiguration(TestConfiguration::class.java)
            .withPropertyValues("slack.store.installation.type:file")
            .run {
                Assertions.assertDoesNotThrow { it.getBean(InstallationStore::class.java) }
                Assertions.assertTrue(it.getBean(InstallationStore::class.java) is TestInstallationStore)
            }
    }

    @DisplayName("InMemoryInstallationStore Registration")
    @Test
    fun installationStoreRegistration() {
        TestApplicationContext.base()
            .withConfiguration(
                AutoConfigurations.of(
                    InstallationStoreAutoConfiguration::class.java,
                    WebMvcAutoConfiguration::class.java
                )
            )
            .withPropertyValues("slack.store.installation.type:memory")
            .run {
                Assertions.assertDoesNotThrow { it.getBean(InstallationStore::class.java) }
                Assertions.assertTrue(it.getBean(InstallationStore::class.java) is InMemoryInstallationStore)
            }
    }

    @DisplayName("File InstallationStore Registration")
    @Test
    fun fileInstallationStoreRegistration() {
        TestApplicationContext.base()
            .withConfiguration(
                AutoConfigurations.of(
                    InstallationStoreAutoConfiguration::class.java,
                    WebMvcAutoConfiguration::class.java
                )
            )
            .withPropertyValues("slack.store.installation.type:file")
            .run {
                Assertions.assertDoesNotThrow { it.getBean(FileInstallationStore::class.java) }
                Assertions.assertTrue(it.getBean(InstallationStore::class.java) is FileInstallationStore)
            }
    }

    @Configuration
    open class TestConfiguration {

        @Bean
        open fun testInstallationStore(): InstallationStore = TestInstallationStore()
    }

    class TestInstallationStore : InstallationStore {

        override fun findByTeamId(teamId: String): Installation? {
            throw NotImplementedError()
        }

        override fun save(installation: Installation) {
            // stub
        }

        override fun deleteByTeamId(teamId: String) {
            // stub
        }
    }
}
