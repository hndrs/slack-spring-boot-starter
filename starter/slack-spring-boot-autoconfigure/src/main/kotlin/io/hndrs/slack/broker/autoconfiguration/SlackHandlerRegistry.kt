package io.hndrs.slack.broker.autoconfiguration

import com.slack.api.Slack
import com.slack.api.methods.MethodsClient
import io.hndrs.slack.broker.annotation.SlackAction
import io.hndrs.slack.broker.annotation.SlackCommand
import io.hndrs.slack.broker.annotation.SlackEvent as EventMapping
import io.hndrs.slack.broker.annotation.SlackViewClosed
import io.hndrs.slack.broker.annotation.SlackViewSubmission
import io.hndrs.slack.broker.command.CommandHandler
import io.hndrs.slack.broker.command.SlashCommand
import io.hndrs.slack.broker.event.EventHandler
import io.hndrs.slack.broker.event.SlackEvent
import io.hndrs.slack.broker.installation.Installation
import io.hndrs.slack.broker.interactive.BlockActionPayload
import io.hndrs.slack.broker.interactive.BlockActionReceiver
import io.hndrs.slack.broker.interactive.views.ViewClosedPayload
import io.hndrs.slack.broker.interactive.views.ViewClosedReceiver
import io.hndrs.slack.broker.interactive.views.ViewSubmissionPayload
import io.hndrs.slack.broker.interactive.views.ViewSubmissionReceiver
import io.hndrs.slack.broker.store.team.Team
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import org.springframework.aop.support.AopUtils
import org.springframework.beans.factory.SmartInitializingSingleton
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory
import org.springframework.core.MethodIntrospector
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.http.HttpHeaders
import org.springframework.util.ReflectionUtils

/** Adapt mapped methods once at startup. Always invoke through the Spring bean, including proxies. */
class SlackHandlerRegistry(
    private val beans: ConfigurableListableBeanFactory,
    private val slack: Slack,
) : SmartInitializingSingleton {
    internal val commands = mutableListOf<CommandHandler>()
    internal val events = mutableListOf<EventHandler>()
    internal val actions = mutableSetOf<BlockActionReceiver>()
    internal val submissions = mutableSetOf<ViewSubmissionReceiver>()
    internal val closed = mutableSetOf<ViewClosedReceiver>()

    override fun afterSingletonsInstantiated() {
        commands.addAll(handlers(CommandHandler::class.java))
        events.addAll(handlers(EventHandler::class.java))
        actions.addAll(handlers(BlockActionReceiver::class.java))
        submissions.addAll(handlers(ViewSubmissionReceiver::class.java))
        closed.addAll(handlers(ViewClosedReceiver::class.java))

        for (name in beans.getBeanNamesForType(Any::class.java, false, false)) {
            val existing = beans.getSingleton(name)
            val type = existing?.let(AopUtils::getTargetClass) ?: beans.getType(name, false) ?: continue
            val methods = MethodIntrospector.selectMethods(type, ReflectionUtils.MethodFilter {
                it.annotations.any { annotation -> annotation.annotationClass in mappings }
            })
            for (method in methods) register(name, method)
        }
    }

    private fun <T : Any> handlers(type: Class<T>): List<T> =
        beans.getBeanProvider(type).orderedStream().toList()

    private fun validate(method: Method, payload: Class<*>) {
        val allowed = setOf(payload, Team::class.java, Installation::class.java, MethodsClient::class.java, HttpHeaders::class.java)
        require(Modifier.isPublic(method.modifiers) && !Modifier.isStatic(method.modifiers) &&
            method.returnType == Void.TYPE && method.parameterTypes.all { it in allowed }) {
            "Slack handler $method must be a public instance method returning Unit/void with arguments from $allowed"
        }
    }

    private fun register(name: String, method: Method) {
        val mapping = method.annotations.single { it.annotationClass in mappings }
        val payload = mappings.getValue(mapping.annotationClass)
        validate(method, payload)
        // Resolve lazy beans only when a matching request arrives, retaining Spring advice.
        val target by lazy {
            val bean = beans.getBean(name)
            val invocable = AopUtils.selectInvocableMethod(method, bean.javaClass)
            ReflectionUtils.makeAccessible(invocable)
            bean to invocable
        }
        val priority = method.getAnnotation(Order::class.java)?.value ?: Ordered.HIGHEST_PRECEDENCE
        fun invoke(value: Any, headers: HttpHeaders, installation: Installation) {
            val args = method.parameterTypes.map {
                when (it) {
                    HttpHeaders::class.java -> headers
                    Team::class.java -> installation.team
                    Installation::class.java -> installation
                    MethodsClient::class.java -> slack.methods(installation.credentials.accessToken)
                    else -> value
                }
            }
            val (bean, invocable) = target
            ReflectionUtils.invokeMethod(invocable, bean, *args.toTypedArray())
        }
        when (mapping) {
            is SlackCommand -> {
                require(mapping.value.startsWith("/") && mapping.value.length > 1) { "Invalid command on $method" }
                commands += object : CommandHandler {
                    override fun supportsCommand(slashCommand: SlashCommand) = slashCommand.command == mapping.value
                    override fun order() = priority
                    override fun onSlashCommand(slashCommand: SlashCommand, headers: HttpHeaders, installation: Installation) =
                        invoke(slashCommand, headers, installation)
                }
            }
            is EventMapping -> events += object : EventHandler {
                override fun supportsEvent(slackEvent: SlackEvent) = slackEvent.event["type"] == mapping.value
                override fun order() = priority
                override fun onReceiveEvent(slackEvent: SlackEvent, headers: HttpHeaders, installation: Installation) =
                    invoke(slackEvent, headers, installation)
            }
            is SlackAction -> actions += object : BlockActionReceiver, Ordered {
                override fun getOrder() = priority
                override fun supports(payload: BlockActionPayload) = payload.actions.orEmpty().any { it.actionId == mapping.value }
                override fun onBlockAction(payload: BlockActionPayload, headers: HttpHeaders, installation: Installation) =
                    invoke(payload, headers, installation)
            }
            is SlackViewSubmission -> submissions += object : ViewSubmissionReceiver, Ordered {
                override fun getOrder() = priority
                override fun supports(payload: ViewSubmissionPayload) = payload.view.callbackId == mapping.value
                override fun onViewSubmission(payload: ViewSubmissionPayload, headers: HttpHeaders, installation: Installation) =
                    invoke(payload, headers, installation)
            }
            is SlackViewClosed -> closed += object : ViewClosedReceiver, Ordered {
                override fun getOrder() = priority
                override fun supports(payload: ViewClosedPayload) = payload.view.callbackId == mapping.value
                override fun onViewClosed(payload: ViewClosedPayload, headers: HttpHeaders, installation: Installation) =
                    invoke(payload, headers, installation)
            }
        }
    }

    private companion object {
        val mappings = mapOf(
            SlackCommand::class to SlashCommand::class.java,
            EventMapping::class to SlackEvent::class.java,
            SlackAction::class to BlockActionPayload::class.java,
            SlackViewSubmission::class to ViewSubmissionPayload::class.java,
            SlackViewClosed::class to ViewClosedPayload::class.java,
        )
    }
}
