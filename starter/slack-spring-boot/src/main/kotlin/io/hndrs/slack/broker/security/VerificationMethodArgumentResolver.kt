package io.hndrs.slack.broker.security

import jakarta.servlet.http.HttpServletRequest
import org.apache.commons.codec.digest.HmacAlgorithms
import org.apache.commons.codec.digest.HmacUtils
import org.springframework.core.MethodParameter
import org.springframework.web.bind.support.WebDataBinderFactory
import org.springframework.web.context.request.NativeWebRequest
import org.springframework.web.method.support.HandlerMethodArgumentResolver
import org.springframework.web.method.support.ModelAndViewContainer
import java.net.URLDecoder
import java.security.MessageDigest
import java.time.Instant

class VerificationException(message: String) : RuntimeException(message)

abstract class VerificationMethodArgumentResolver(private val signingSecret: String) : HandlerMethodArgumentResolver {
    @Suppress("ThrowsCount") // Reject each invalid request before parsing.
    final override fun resolveArgument(
        parameter: MethodParameter,
        mavContainer: ModelAndViewContainer?,
        webRequest: NativeWebRequest,
        binderFactory: WebDataBinderFactory?,
    ): Any? {
        val request = webRequest.nativeRequest as HttpServletRequest
        val signature = request.getHeader("x-slack-signature")
            ?: throw VerificationException("No signature present in header")
        val timestamp = request.getHeader("x-slack-request-timestamp")?.toLongOrNull()
            ?: throw VerificationException("No timestamp present in header")
        val now = Instant.now().epochSecond
        if (timestamp > now + MAX_SKEW_SECONDS) throw VerificationException("Request timestamp is in the future")
        if (timestamp < now - MAX_SKEW_SECONDS) throw VerificationException("Request timestamp older than 5 minutes")

        // Servlet parameter parsing can change escaping or merge unsigned query parameters.
        val body = request.inputStream.readNBytes(MAX_BODY_BYTES + 1)
        if (body.size > MAX_BODY_BYTES) throw VerificationException("Request too large")
        val digest = HmacUtils(HmacAlgorithms.HMAC_SHA_256, signingSecret)
            .hmacHex("v0:$timestamp:".toByteArray() + body)
        if (!MessageDigest.isEqual("v0=$digest".toByteArray(), signature.toByteArray())) {
            throw VerificationException("Invalid signature")
        }
        return parse(body.decodeToString())
    }

    protected abstract fun parse(body: String): Any?

    protected fun form(body: String): Map<String, String> = body.split('&').associate {
        URLDecoder.decode(it.substringBefore('='), Charsets.UTF_8) to
            URLDecoder.decode(it.substringAfter('=', ""), Charsets.UTF_8)
    }

    private companion object {
        const val MAX_SKEW_SECONDS = 300L
        const val MAX_BODY_BYTES = 2 * 1024 * 1024
    }
}
