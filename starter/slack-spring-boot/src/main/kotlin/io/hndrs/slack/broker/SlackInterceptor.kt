package io.hndrs.slack.broker

import org.slf4j.LoggerFactory
import org.springframework.http.HttpHeaders

/** One verified delivery. The workspace token is deliberately excluded. */
class SlackContext(val teamId: String, val payload: Any, val headers: HttpHeaders)

/** Spring orders these beans before dispatch. Completion runs in reverse order for accepted interceptors. */
interface SlackInterceptor {
    /** Return false to acknowledge the delivery without running further interceptors or handlers. */
    fun preHandle(context: SlackContext): Boolean = true

    /** Receives the synchronous failure, if any. Completion failures do not change the acknowledgement. */
    fun afterCompletion(context: SlackContext, exception: Throwable?) {
        // Interceptors that only filter requests have no cleanup to perform.
    }
}

@Suppress("TooGenericExceptionCaught") // Preserve the dispatch failure and always unwind previously accepted interceptors.
internal fun List<SlackInterceptor>.intercept(context: SlackContext, dispatch: () -> Unit) {
    var accepted = 0
    var failure: Throwable? = null
    try {
        for (interceptor in this) {
            if (!interceptor.preHandle(context)) return
            accepted++
        }
        dispatch()
    } catch (error: Throwable) {
        failure = error
        throw error
    } finally {
        for (index in accepted - 1 downTo 0) {
            try {
                this[index].afterCompletion(context, failure)
            } catch (error: Exception) {
                LoggerFactory.getLogger(SlackInterceptor::class.java)
                    .warn("Slack interceptor completion failed with {}", error.javaClass.name)
            }
        }
    }
}
