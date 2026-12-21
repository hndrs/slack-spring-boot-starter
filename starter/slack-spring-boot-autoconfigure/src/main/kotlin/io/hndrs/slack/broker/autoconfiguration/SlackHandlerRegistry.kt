package io.hndrs.slack.broker.autoconfiguration

import com.slack.api.Slack
import com.slack.api.methods.MethodsClient
import com.slack.api.model.event.Event
import io.hndrs.slack.broker.WorkspaceMatcher
import io.hndrs.slack.broker.annotation.SlackAction
import io.hndrs.slack.broker.annotation.SlackCommand
import io.hndrs.slack.broker.annotation.SlackEvent as EventMapping
import io.hndrs.slack.broker.annotation.SlackMetadata
import io.hndrs.slack.broker.annotation.SlackViewClosed
import io.hndrs.slack.broker.annotation.SlackViewSubmission
import io.hndrs.slack.broker.capability.Ephemeral
import io.hndrs.slack.broker.capability.OpenModal
import io.hndrs.slack.broker.capability.Reply
import io.hndrs.slack.broker.capability.SlackMessage
import io.hndrs.slack.broker.capability.UpdateModal
import io.hndrs.slack.broker.command.CommandHandler
import io.hndrs.slack.broker.command.SlashCommand
import io.hndrs.slack.broker.event.EventHandler
import io.hndrs.slack.broker.event.SlackEvent
import io.hndrs.slack.broker.installation.Installation
import io.hndrs.slack.broker.installation.SlackWorkspace
import io.hndrs.slack.broker.interactive.BlockActionPayload
import io.hndrs.slack.broker.interactive.BlockActionReceiver
import io.hndrs.slack.broker.interactive.views.ViewClosedPayload
import io.hndrs.slack.broker.interactive.views.ViewClosedReceiver
import io.hndrs.slack.broker.interactive.views.ViewMetadata
import io.hndrs.slack.broker.interactive.views.ViewSubmissionPayload
import io.hndrs.slack.broker.interactive.views.ViewSubmissionReceiver
import io.hndrs.slack.broker.store.team.Team
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.lang.reflect.Parameter
import org.springframework.aop.support.AopUtils
import org.springframework.beans.factory.SmartInitializingSingleton
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory
import org.springframework.core.MethodIntrospector
import org.springframework.core.Ordered
import org.springframework.core.annotation.AnnotatedElementUtils
import org.springframework.core.annotation.Order
import org.springframework.http.HttpHeaders
import org.springframework.scheduling.annotation.Async
import org.springframework.util.ReflectionUtils

internal interface NamedSlackHandler {
    val observationName: String
}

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

    private val registered = mutableSetOf<Pair<String, String>>()

    internal fun isRegistered(type: String, value: String) = (type to value) in registered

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

    private fun validate(method: Method, payload: Class<*>, mapping: Annotation) {
        val metadata = method.parameters.filter { it.isAnnotationPresent(SlackMetadata::class.java) }
        require(metadata.isEmpty() || (metadata.size == 1 &&
            (mapping is SlackAction || mapping is SlackViewSubmission || mapping is SlackViewClosed))) {
            "@SlackMetadata requires one parameter on a view action, submission or close handler: $method"
        }
        if (mapping is SlackViewSubmission && UpdateModal::class.java in method.parameterTypes) {
            require(!AnnotatedElementUtils.hasAnnotation(method, Async::class.java) &&
                !AnnotatedElementUtils.hasAnnotation(method.declaringClass, Async::class.java)) {
                "UpdateModal requires synchronous view submission handling: $method"
            }
        }
        val allowed = setOf(
            payload, Team::class.java, SlackWorkspace::class.java, Installation::class.java,
            MethodsClient::class.java, HttpHeaders::class.java,
        ) + HandlerCapabilities.supported(mapping)
        require(Modifier.isPublic(method.modifiers) && !Modifier.isStatic(method.modifiers) &&
            method.returnType == Void.TYPE && method.parameters.all {
                it in metadata || it.type in allowed || (mapping is EventMapping && Event::class.java.isAssignableFrom(it.type))
            }) {
            "Slack handler $method must be a public instance method returning Unit/void with arguments from $allowed"
        }
    }

    private fun arguments(
        parameters: Array<Parameter>,
        workspace: SlackWorkspace,
        headers: HttpHeaders,
        value: Any,
        submissionUpdate: UpdateModal?,
    ): List<Any> {
        val capabilities = HandlerCapabilities(value) { slack.methods(workspace.credentials.accessToken) }
        return parameters.map { parameter ->
            if (parameter.isAnnotationPresent(SlackMetadata::class.java)) {
                return@map ViewMetadata.decode(viewMetadata(value), parameter.parameterizedType)
            }
            if (Event::class.java.isAssignableFrom(parameter.type)) {
                return@map HandlerFilters.decode(value as SlackEvent, parameter.type)
            }
            when (parameter.type) {
                HttpHeaders::class.java -> headers
                Team::class.java -> workspace.team
                SlackWorkspace::class.java, Installation::class.java -> workspace
                MethodsClient::class.java -> capabilities.methods
                Reply::class.java -> capabilities.reply()
                SlackMessage::class.java -> capabilities.message()
                Ephemeral::class.java -> capabilities.ephemeral()
                OpenModal::class.java -> capabilities.openModal()
                UpdateModal::class.java -> submissionUpdate ?: capabilities.updateModal()
                else -> value
            }
        }
    }

    private fun viewMetadata(payload: Any) = when (payload) {
        is BlockActionPayload -> payload.view?.privateMetadata
        is ViewSubmissionPayload -> payload.view.privateMetadata
        is ViewClosedPayload -> payload.view.privateMetadata
        else -> null
    }

    private fun traceMapping(mapping: Annotation) = when (mapping) {
        is SlackCommand -> "command" to mapping.value
        is EventMapping -> "event" to mapping.value
        is SlackAction -> "action" to mapping.value
        is SlackViewSubmission -> "view_submission" to mapping.value
        is SlackViewClosed -> "view_closed" to mapping.value
        else -> error("Unknown Slack mapping")
    }

    private fun resolveMapping(method: Method): Annotation {
        val declared = method.annotations.single { it.annotationClass in mappings }
        return if (declared is EventMapping && declared.value.isEmpty()) {
            EventMapping(HandlerFilters.inferEventName(method))
        } else declared
    }

    private fun register(name: String, method: Method) {
        val mapping = resolveMapping(method)
        val payload = mappings.getValue(mapping.annotationClass)
        validate(method, payload, mapping)
        val filters = HandlerFilters(method, payload, (mapping as? EventMapping)?.value, beans)
        val parameters = method.parameters
        val requiresGrant = parameters.any {
            it.type == Installation::class.java && !it.isAnnotationPresent(SlackMetadata::class.java)
        }
        abstract class MappedHandler : NamedSlackHandler, WorkspaceMatcher {
            override val observationName = "$name.${method.name}"
            override fun supportsWorkspace(workspace: SlackWorkspace) =
                (!requiresGrant || workspace is Installation) && filters.matchesWorkspace(workspace)
        }
        // Resolve lazy beans only when a matching request arrives, retaining Spring advice.
        val target by lazy {
            val bean = beans.getBean(name)
            val invocable = AopUtils.selectInvocableMethod(method, bean.javaClass)
            ReflectionUtils.makeAccessible(invocable)
            bean to invocable
        }
        val priority = method.getAnnotation(Order::class.java)?.value ?: Ordered.HIGHEST_PRECEDENCE
        fun invoke(value: Any, headers: HttpHeaders, workspace: SlackWorkspace, update: UpdateModal? = null) {
            val args = arguments(parameters, workspace, headers, value, update)
            val (bean, invocable) = target
            ReflectionUtils.invokeMethod(invocable, bean, *args.toTypedArray())
        }
        registered += traceMapping(mapping)
        when (mapping) {
            is SlackCommand -> {
                require(mapping.value.startsWith("/") && mapping.value.length > 1) { "Invalid command on $method" }
                commands += object : MappedHandler(), CommandHandler {
                    override fun supportsCommand(slashCommand: SlashCommand) =
                        slashCommand.command == mapping.value && filters.matches(slashCommand)
                    override fun order() = priority
                    override fun onSlashCommand(slashCommand: SlashCommand, headers: HttpHeaders, workspace: SlackWorkspace) =
                        invoke(slashCommand, headers, workspace)
                }
            }
            is EventMapping -> events += object : MappedHandler(), EventHandler {
                override fun supportsEvent(slackEvent: SlackEvent) =
                    slackEvent.isOfType(mapping.value) && filters.matches(slackEvent)
                override fun supportsEvent(slackEvent: SlackEvent, workspace: SlackWorkspace) =
                    slackEvent.isOfType(mapping.value) && filters.matches(slackEvent, workspace)
                override fun order() = priority
                override fun onReceiveEvent(slackEvent: SlackEvent, headers: HttpHeaders, workspace: SlackWorkspace) =
                    invoke(slackEvent, headers, workspace)
            }
            is SlackAction -> actions += object : MappedHandler(), BlockActionReceiver, Ordered {
                override fun getOrder() = priority
                private val requiresMessage = parameters.any { it.type == SlackMessage::class.java }
                override fun supports(payload: BlockActionPayload) =
                    payload.actions.orEmpty().any { it.actionId == mapping.value } &&
                        (!requiresMessage || payload.messageTarget() != null) && filters.matches(payload)
                override fun onBlockAction(payload: BlockActionPayload, headers: HttpHeaders, workspace: SlackWorkspace) =
                    invoke(payload, headers, workspace)
            }
            is SlackViewSubmission -> submissions += object : MappedHandler(), ViewSubmissionReceiver, Ordered {
                override fun getOrder() = priority
                override fun supports(payload: ViewSubmissionPayload) =
                    payload.view.callbackId == mapping.value && filters.matches(payload)
                override fun onViewSubmission(
                    payload: ViewSubmissionPayload,
                    headers: HttpHeaders,
                    workspace: SlackWorkspace,
                    updateModal: UpdateModal,
                ) = invoke(payload, headers, workspace, updateModal)
            }
            is SlackViewClosed -> closed += object : MappedHandler(), ViewClosedReceiver, Ordered {
                override fun getOrder() = priority
                override fun supports(payload: ViewClosedPayload) =
                    payload.view.callbackId == mapping.value && filters.matches(payload)
                override fun onViewClosed(payload: ViewClosedPayload, headers: HttpHeaders, workspace: SlackWorkspace) =
                    invoke(payload, headers, workspace)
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
