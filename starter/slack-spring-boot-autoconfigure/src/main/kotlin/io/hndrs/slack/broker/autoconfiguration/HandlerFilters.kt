package io.hndrs.slack.broker.autoconfiguration

import com.slack.api.model.event.Event
import com.slack.api.util.json.GsonFactory
import io.hndrs.slack.broker.annotation.SlackFilter
import io.hndrs.slack.broker.annotation.SlackMetadata
import io.hndrs.slack.broker.event.SlackEvent
import io.hndrs.slack.broker.filter.SlackPredicate
import io.hndrs.slack.broker.installation.SlackWorkspace
import java.lang.reflect.Method
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.BeanFactory
import org.springframework.core.ResolvableType
import org.springframework.core.annotation.MergedAnnotations

/** Resolve predicate beans and SDK event constraints once, when registering the method. */
internal class HandlerFilters(method: Method, payload: Class<*>, eventName: String?, beans: BeanFactory) {
    private val annotations = MergedAnnotations.from(method)
    private val builtIns = BuiltInFilters(method, annotations, payload, eventName)
    private val groups = annotations.stream(SlackFilter::class.java)
        .map { it.synthesize().value.java }
        .distinct()
        .map { type ->
            val input = ResolvableType.forClass(type).`as`(SlackPredicate::class.java).getGeneric(0).resolve()
            requireNotNull(input) { "Declare a concrete SlackPredicate input on ${type.name} for $method" }
            require(input.isAssignableFrom(payload) || input == SlackWorkspace::class.java || Event::class.java.isAssignableFrom(input)) {
                "${type.name} requires ${input.name}, incompatible with $method"
            }
            @Suppress("UNCHECKED_CAST") // The declared input is validated against the mapping at registration.
            Predicate(type.simpleName, input, beans.getBean(type) as SlackPredicate<Any>)
        }.toList().partition { it.input == SlackWorkspace::class.java }

    private val workspacePredicates = groups.first
    private val predicates = groups.second
    private val handlerName = "${method.declaringClass.simpleName}.${method.name}"
    private val subtype: String?

    init {
        val inputs = method.parameters.filterNot { it.isAnnotationPresent(SlackMetadata::class.java) }.map { it.type }
        val events = (inputs + predicates.map { it.input }).distinct().filter { Event::class.java.isAssignableFrom(it) }
        val subtypes = events.mapNotNull { type ->
            val name = requireNotNull(type.constant("TYPE_NAME")) {
                "Declare a concrete SDK event with TYPE_NAME on $method"
            }
            require(name == eventName) {
                "SDK event ${type.name} requires @SlackEvent(\"$name\") on $method"
            }
            type.constant("SUBTYPE_NAME")
        }.distinct()
        require(subtypes.size <= 1) { "Conflicting SDK event subtypes on $method" }
        subtype = subtypes.singleOrNull()
    }

    fun matchesWorkspace(workspace: SlackWorkspace) = workspacePredicates.all { it.accepts(workspace) }

    fun matches(payload: Any, workspace: SlackWorkspace? = null): Boolean =
        (subtype == null || (payload as SlackEvent).event["subtype"] == subtype) &&
            builtIns.matches(payload, workspace) &&
            (predicates.isEmpty() || matchesPredicates(payload))

    private fun matchesPredicates(payload: Any): Boolean {
        val decoded = mutableMapOf<Class<*>, Any>()
        return predicates.all { predicate ->
            val value = if (predicate.input.isInstance(payload)) payload else decoded.getOrPut(predicate.input) {
                decode(payload as SlackEvent, predicate.input)
            }
            predicate.accepts(value)
        }
    }

    private fun Predicate.accepts(value: Any): Boolean {
        val accepted = bean.matches(value)
        if (!accepted) log.debug("Slack predicate {} declined {}", name, handlerName)
        return accepted
    }

    private data class Predicate(val name: String, val input: Class<*>, val bean: SlackPredicate<Any>)

    companion object {
        private val log = LoggerFactory.getLogger(HandlerFilters::class.java)
        private val gson = GsonFactory.createSnakeCase()

        private fun Class<*>.constant(name: String) = fields.firstOrNull { it.name == name }?.get(null) as? String

        fun inferEventName(method: Method): String {
            val names = method.parameterTypes.filter { Event::class.java.isAssignableFrom(it) }
                .map { it.constant("TYPE_NAME") }.distinct()
            return requireNotNull(names.singleOrNull()) {
                "Specify @SlackEvent(\"type\") or declare a single SDK event type on $method"
            }
        }

        fun decode(payload: SlackEvent, type: Class<*>): Any =
            gson.fromJson(gson.toJsonTree(payload.event), type)
    }
}
