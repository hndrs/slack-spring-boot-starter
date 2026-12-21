package io.hndrs.slack.broker.filter

/** A Spring bean that decides whether a mapped handler accepts an incoming payload or resolved workspace. */
fun interface SlackPredicate<T : Any> {
    fun matches(payload: T): Boolean
}
