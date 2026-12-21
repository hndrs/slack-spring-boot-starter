package io.hndrs.slack.broker.autoconfiguration

import io.hndrs.slack.broker.store.installation.FileInstallationStore
import io.hndrs.slack.broker.store.installation.InMemoryInstallationStore
import io.hndrs.slack.broker.store.installation.InstallationStore
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean

@AutoConfiguration
@ConditionalOnBooleanProperty(prefix = "slack", name = ["enabled"], matchIfMissing = true)
@EnableConfigurationProperties(InstallationStoreConfigurationProperties::class)
class InstallationStoreAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean
    fun installationStore(properties: InstallationStoreConfigurationProperties): InstallationStore =
        when (properties.type) {
            InstallationStoreConfigurationProperties.Type.MEMORY -> InMemoryInstallationStore()
            InstallationStoreConfigurationProperties.Type.FILE -> FileInstallationStore()
        }
}
