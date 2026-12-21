package io.hndrs.slack.broker.annotation

/** One-to-one direct messages. */
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.ANNOTATION_CLASS)
annotation class DirectMessage

/** Multi-person direct messages. */
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.ANNOTATION_CLASS)
annotation class GroupMessage

/** Messages in public channels. */
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.ANNOTATION_CLASS)
annotation class PublicChannel

/** Messages in private channels. */
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.ANNOTATION_CLASS)
annotation class PrivateChannel

/** Replies in a thread, excluding the parent message. */
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.ANNOTATION_CLASS)
annotation class InThread

/** Messages outside a thread or at its root. */
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.ANNOTATION_CLASS)
annotation class TopLevel

/** Skip messages identified as bot posts, including this app. */
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.ANNOTATION_CLASS)
annotation class IgnoreBots

/** Skip this app’s messages even when global self-message protection is off. */
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.ANNOTATION_CLASS)
annotation class IgnoreSelf

/** Text starts with a mention of this workspace’s bot user. */
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.ANNOTATION_CLASS)
annotation class DirectMention

/** Match the entire message text or slash command arguments against a regular expression. */
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.ANNOTATION_CLASS)
annotation class Matches(val value: String)

/** Block actions originating in a message, including ephemeral messages. */
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.ANNOTATION_CLASS)
annotation class FromMessage

/** Block actions originating in a modal, optionally restricted to its callback ID. */
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.ANNOTATION_CLASS)
annotation class FromModal(val value: String = "")
