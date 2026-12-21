package io.hndrs.slack.broker.annotation

import io.hndrs.slack.broker.filter.SlackPredicate
import kotlin.reflect.KClass

/** All declared predicates must match. May also annotate a custom filter annotation. */
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.ANNOTATION_CLASS)
@Repeatable
annotation class SlackFilter(val value: KClass<out SlackPredicate<*>>)
