package io.hndrs.slack.broker.annotation

/** Match the entire slash command name, including its leading slash. */
@Target(AnnotationTarget.FUNCTION)
annotation class SlackCommand(val value: String)

/** Match an explicit Events API type or infer it from a concrete Slack SDK event parameter. */
@Target(AnnotationTarget.FUNCTION)
annotation class SlackEvent(val value: String = "")

@Target(AnnotationTarget.FUNCTION)
annotation class SlackAction(val value: String)

@Target(AnnotationTarget.FUNCTION)
annotation class SlackViewClosed(val value: String)

@Target(AnnotationTarget.FUNCTION)
annotation class SlackViewSubmission(val value: String)

/** Decode the current view's private_metadata as the annotated parameter's declared type. */
@Target(AnnotationTarget.VALUE_PARAMETER)
annotation class SlackMetadata

/** Bind the submitted value of the action matching the handler's action ID. */
@Target(AnnotationTarget.VALUE_PARAMETER)
annotation class SlackActionValue

/** Bind a submitted view's inputs by action ID to the declared form type. */
@Target(AnnotationTarget.VALUE_PARAMETER)
annotation class SlackForm
