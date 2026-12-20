package io.hndrs.slack.broker.command

import tools.jackson.databind.ObjectMapper
import io.hndrs.slack.broker.security.VerificationMethodArgumentResolver
import org.springframework.core.MethodParameter

/**
 * Argument resolver that resolves incoming commands
 *
 * @param signingSecret the signing secret to verify the request
 */
class SlashCommandArgumentResolver(signingSecret: String) : VerificationMethodArgumentResolver(signingSecret) {

    private val objectMapper = ObjectMapper()

    override fun supportsParameter(parameter: MethodParameter): Boolean {
        return parameter.getParameterAnnotation(Command::class.java) != null &&
            parameter.parameterType == SlashCommand::class.java
    }

    override fun parse(body: String) = objectMapper.convertValue(form(body), SlashCommand::class.java)
}

/**
 * used to annotate incoming commands
 */
@Target(AnnotationTarget.VALUE_PARAMETER)
@Retention(AnnotationRetention.RUNTIME)
annotation class Command
