package io.hndrs.slack.broker.capability

import com.slack.api.model.view.View

/** Post a message in the originating channel using the workspace bot. */
fun interface Reply {
    operator fun invoke(text: String): SlackMessage
}

/** Post a message visible only to the initiating user in the originating channel. */
fun interface Ephemeral {
    operator fun invoke(text: String)
}

/** Open a modal using the initiating interaction's trigger. */
fun interface OpenModal {
    operator fun invoke(view: View)

    operator fun invoke(configure: ModalBuilder.() -> Unit) {
        invoke(ModalBuilder().apply(configure).build())
    }
}

/** Replace the current modal via views.update or the synchronous submission acknowledgement. */
fun interface UpdateModal {
    operator fun invoke(view: View)

    operator fun invoke(configure: ModalBuilder.() -> Unit) {
        invoke(ModalBuilder().apply(configure).build())
    }
}
