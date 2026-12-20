package io.hndrs.slack.broker

import org.slf4j.LoggerFactory
import org.springframework.core.Ordered

/** All matching handlers run in ascending order. The endpoint owns the HTTP acknowledgement. */
@Suppress("TooGenericExceptionCaught") // Handler implementations decide which failures should stop dispatch.
internal fun <H : Any> Iterable<H>.dispatch(
    supports: (H) -> Boolean,
    order: (H) -> Int = { (it as? Ordered)?.order ?: Ordered.HIGHEST_PRECEDENCE },
    propagate: (H, Exception) -> Boolean = { _, _ -> true },
    beforeDispatch: (List<H>) -> Unit = {},
    invoke: (H) -> Unit,
) {
    val matches = filter(supports).sortedBy(order)
    beforeDispatch(matches)
    for (handler in matches) {
        try {
            invoke(handler)
        } catch (error: Exception) {
            if (propagate(handler, error)) throw error
            LoggerFactory.getLogger(handler.javaClass).warn("Slack handler failed with {}", error.javaClass.name)
        }
    }
}
