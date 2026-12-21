package io.hndrs.slack.broker.autoconfiguration

import com.slack.api.Slack
import io.hndrs.slack.broker.SlackObservations
import io.hndrs.slack.broker.credentials.OAuthCredentialsProvider
import io.hndrs.slack.broker.installation.Installation
import io.hndrs.slack.broker.installation.InstallationContextProvider
import io.hndrs.slack.broker.installation.InstallationEndpoint
import io.hndrs.slack.broker.installation.InstallationHandler
import io.hndrs.slack.broker.store.installation.InstallationStore
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.core.ResolvableType
import org.springframework.web.servlet.DispatcherServlet

@AutoConfiguration
@ConditionalOnBooleanProperty(prefix = "slack", name = ["enabled"], matchIfMissing = true)
@ConditionalOnClass(DispatcherServlet::class)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(prefix = "slack.oauth", name = ["enabled"], havingValue = "true")
@EnableConfigurationProperties(InstallationEndpointConfigurationProperties::class)
open class InstallationEndpointAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    open fun installationBroker(
        observations: SlackObservations,
        installationHandlers: List<InstallationHandler<*>>,
        beans: ConfigurableListableBeanFactory,
        installationStore: InstallationStore,
        slackClient: Slack,
        credentialsProvider: OAuthCredentialsProvider,
        properties: InstallationEndpointConfigurationProperties,
        contextProvider: InstallationContextProvider<*>?,
    ): InstallationEndpoint<*> {
        val provided = contextProvider?.let { beans.contextType(it, InstallationContextProvider::class.java) }
        val handlers = installationHandlers.map { handler ->
            val required = beans.contextType(handler, InstallationHandler::class.java)
            bind(handler, required, provided)
        }
        return InstallationEndpoint(
            handlers,
            installationStore,
            InstallationEndpoint.Config(
                credentialsProvider.credentials(),
                properties.scopes,
                properties.redirectUri,
                properties.successRedirectUrl,
                properties.errorRedirectUrl,
            ),
            slackClient,
            observations,
            contextProvider,
        )
    }

    // Kotlin SAM lambdas erase T at runtime. Their @Bean methods retain the declared type.
    private fun ConfigurableListableBeanFactory.contextType(bean: Any, contract: Class<*>): ResolvableType {
        val name = getBeanNamesForType(contract).firstOrNull { getSingleton(it) === bean }
        val declared = name?.takeIf(::containsBeanDefinition)?.let { getMergedBeanDefinition(it).resolvableType }
            ?: ResolvableType.NONE
        val type = declared.`as`(contract).takeUnless { it.hasUnresolvableGenerics() || it == ResolvableType.NONE }
            ?: ResolvableType.forInstance(bean).`as`(contract)
        require(type != ResolvableType.NONE && !type.hasUnresolvableGenerics()) {
            "Declare a concrete context type on ${name ?: contract.simpleName}"
        }
        return type.getGeneric(0)
    }

    @Suppress("UNCHECKED_CAST") // The Spring bean declarations are checked before adapting the handler.
    private fun bind(
        handler: InstallationHandler<*>,
        required: ResolvableType,
        provided: ResolvableType?,
    ): InstallationHandler<Any> {
        if (required.resolve() == Unit::class.java) {
            return object : InstallationHandler<Any>, NamedSlackHandler {
                override val observationName = handler.javaClass.name.substringBefore('/')
                override fun onInstallation(installation: Installation, context: Any) {
                    (handler as InstallationHandler<Unit>).onInstallation(installation, Unit)
                }
            }
        }
        require(provided != null && required.isAssignableFrom(provided)) {
            "InstallationHandler<$required> requires a compatible InstallationContextProvider, found ${provided ?: "none"}"
        }
        return handler as InstallationHandler<Any>
    }
}
