package io.hndrs.slack.broker.autoconfiguration

import com.slack.api.Slack
import io.hndrs.slack.broker.store.user.FileUserStore
import io.hndrs.slack.broker.store.user.InMemoryUserStore
import io.hndrs.slack.broker.store.user.User
import io.hndrs.slack.broker.store.user.UserInstallationHandler
import io.hndrs.slack.broker.store.user.UserStore
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.NoSuchBeanDefinitionException
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

class UserStoreAutoConfigurationTests {

    @DisplayName("Custom UserStore Registration")
    @Test
    fun userCustomStoreRegistration() {
        TestApplicationContext.base()
            .withConfiguration(
                AutoConfigurations.of(
                    UserStoreAutoConfiguration::class.java,
                    SlackConfiguration::class.java,
                    WebMvcAutoConfiguration::class.java
                )
            )
            .withUserConfiguration(TestConfiguration::class.java)
            .run {
                Assertions.assertDoesNotThrow { it.getBean(UserStore::class.java) }
                Assertions.assertTrue(it.getBean(UserStore::class.java) is TestUserStore)
            }

        TestApplicationContext.base()
            .withConfiguration(
                AutoConfigurations.of(
                    UserStoreAutoConfiguration::class.java,
                    SlackConfiguration::class.java,
                    WebMvcAutoConfiguration::class.java
                )
            )
            .withUserConfiguration(TestConfiguration::class.java)
            .withPropertyValues("slack.store.user.type:memory")
            .run {
                Assertions.assertDoesNotThrow { it.getBean(UserStore::class.java) }
                Assertions.assertTrue(it.getBean(UserStore::class.java) is TestUserStore)
            }

        TestApplicationContext.base()
            .withConfiguration(
                AutoConfigurations.of(
                    UserStoreAutoConfiguration::class.java,
                    SlackConfiguration::class.java,
                    WebMvcAutoConfiguration::class.java
                )
            )
            .withUserConfiguration(TestConfiguration::class.java)
            .withPropertyValues("slack.store.user.type:file")
            .run {
                Assertions.assertTrue(it.getBeansOfType(UserInstallationHandler::class.java).isEmpty())
                Assertions.assertDoesNotThrow { it.getBean(UserStore::class.java) }
                Assertions.assertTrue(it.getBean(UserStore::class.java) is TestUserStore)
            }
    }

    @Test
    fun synchronizationIsOptInAndRespectsStoreSelection() {
        val runner = TestApplicationContext.base()
            .withConfiguration(AutoConfigurations.of(UserStoreAutoConfiguration::class.java, SlackConfiguration::class.java))
        runner.withPropertyValues("slack.store.user.type=memory").run {
            Assertions.assertTrue(it.getBeansOfType(UserInstallationHandler::class.java).isEmpty())
        }
        val enabled = runner.withPropertyValues("slack.users.synchronization.enabled=true")
        enabled.run {
            Assertions.assertInstanceOf(InMemoryUserStore::class.java, it.getBean(UserStore::class.java))
            Assertions.assertEquals(1, it.getBeansOfType(UserInstallationHandler::class.java).size)
        }
        enabled.withUserConfiguration(TestConfiguration::class.java).run {
            Assertions.assertInstanceOf(TestUserStore::class.java, it.getBean(UserStore::class.java))
            Assertions.assertEquals(1, it.getBeansOfType(UserInstallationHandler::class.java).size)
        }
        enabled.withPropertyValues("slack.store.user.type=file").run {
            Assertions.assertInstanceOf(FileUserStore::class.java, it.getBean(UserStore::class.java))
        }
    }

    @DisplayName("UserManager Registration")
    @Test
    fun userManagerRegistration() {
        TestApplicationContext.base()
            .withConfiguration(
                AutoConfigurations.of(
                    UserStoreAutoConfiguration::class.java,
                    SlackConfiguration::class.java,
                    WebMvcAutoConfiguration::class.java
                )
            )
            .run {
                Assertions.assertThrows(NoSuchBeanDefinitionException::class.java) { it.getBean(UserStore::class.java) }
                Assertions.assertThrows(NoSuchBeanDefinitionException::class.java) {
                    it.getBean(
                        UserInstallationHandler::class.java
                    )
                }
            }
    }

    @DisplayName("InMemoryUserStore Registration")
    @Test
    fun userStoreRegistration() {
        TestApplicationContext.base()
            .withConfiguration(
                AutoConfigurations.of(
                    UserStoreAutoConfiguration::class.java,
                    SlackConfiguration::class.java,
                    WebMvcAutoConfiguration::class.java
                )
            )
            .withPropertyValues("slack.store.user.type:memory")
            .run {
                Assertions.assertDoesNotThrow { it.getBean(UserStore::class.java) }
                Assertions.assertTrue(it.getBean(UserStore::class.java) is InMemoryUserStore)
            }
    }

    @DisplayName("File UserStore Registration")
    @Test
    fun fileUserStoreRegistration() {
        TestApplicationContext.base()
            .withConfiguration(
                AutoConfigurations.of(
                    UserStoreAutoConfiguration::class.java,
                    SlackConfiguration::class.java,
                    WebMvcAutoConfiguration::class.java
                )
            )
            .withPropertyValues("slack.store.user.type:file")
            .run {
                Assertions.assertDoesNotThrow { it.getBean(FileUserStore::class.java) }
                Assertions.assertTrue(it.getBean(UserStore::class.java) is FileUserStore)
            }
    }

    @Configuration
    open class TestConfiguration {

        @Bean
        open fun testUserStore(): UserStore = TestUserStore()
    }

    @Configuration
    open class SlackConfiguration {
        @Bean
        open fun slackClient(): Slack {
            return Slack()
        }
    }

    class TestUserStore : UserStore {
        override fun findByTeam(teamId: String, includeDeleted: Boolean): List<User> = throw NotImplementedError()

        override fun findById(id: String): User = throw NotImplementedError()

        override fun put(vararg users: User) {
            // stub
        }

        override fun update(newUser: User) {
            // stub
        }
    }
}
