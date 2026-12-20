package io.hndrs.slack.broker.autoconfiguration

import com.slack.api.Slack
import io.hndrs.slack.broker.store.user.FileUserStore
import io.hndrs.slack.broker.store.user.InMemoryUserStore
import io.hndrs.slack.broker.store.user.UserInstallationHandler
import io.hndrs.slack.broker.store.user.UserStore
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.ApplicationContext
import org.springframework.context.annotation.Bean

/**
 * AutoConfiguration that registers a [UserStore]
 */
@EnableConfigurationProperties(UserStoreConfigurationProperties::class)
@AutoConfiguration
@ConditionalOnBooleanProperty(prefix = "slack", name = ["enabled"], matchIfMissing = true)
open class UserStoreAutoConfiguration {

    /**
     * Registers the [InMemoryUserStore] if no other is defined and the property
     * `slack.store.user.type` is set to memory
     */
    @ConditionalOnProperty(
        prefix = UserStoreConfigurationProperties.PREFIX,
        name = ["type"],
        havingValue = "memory"
    )
    @ConditionalOnMissingBean
    @Bean
    open fun userStore(): UserStore {
        return InMemoryUserStore()
    }

    /**
     * Registers the [FileUserStore] if no other is defined and the property
     * `slack.store.user.type` is set to file
     */
    @ConditionalOnProperty(
        prefix = UserStoreConfigurationProperties.PREFIX,
        name = ["type"],
        havingValue = "file"
    )
    @ConditionalOnMissingBean
    @Bean
    open fun localUserStore(): UserStore {
        return FileUserStore()
    }

    /**
     * Registers the [UserInstallationHandler] if a [UserStore]
     * registered, that downloads the user after an installation
     */
    @ConditionalOnBean(UserStore::class)
    @Bean
    open fun userInstallationReceiver(
        applicationContext: ApplicationContext,
        slackClient: Slack,
        userStore: UserStore,
    ): UserInstallationHandler {
        return UserInstallationHandler(slackClient, userStore)
    }
}
