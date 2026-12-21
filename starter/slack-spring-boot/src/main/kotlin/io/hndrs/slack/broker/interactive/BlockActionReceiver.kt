package io.hndrs.slack.broker.interactive

import io.hndrs.slack.broker.installation.Installation
import org.springframework.http.HttpHeaders

/**
 * Interface which is used to receive slash-commands
 */
interface BlockActionReceiver {
    /**
     * Determines if the implementing receiver should handle the incoming block action
     *
     * @param payload the incoming [BlockActionPayload]
     */
    fun supports(payload: BlockActionPayload): Boolean = true

    /**
     * method that will only be invoked when [supports] returned true
     *
     * @param payload the incoming [BlockActionPayload]
     * @param installation the current workspace bot installation
     */
    fun onBlockAction(payload: BlockActionPayload, headers: HttpHeaders, installation: Installation)
}
