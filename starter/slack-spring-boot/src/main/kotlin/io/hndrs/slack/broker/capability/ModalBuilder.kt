package io.hndrs.slack.broker.capability

import com.slack.api.model.block.InputBlock
import com.slack.api.model.block.LayoutBlock
import com.slack.api.model.kotlin_extension.block.dsl.LayoutBlockDsl
import com.slack.api.model.kotlin_extension.block.withBlocks
import com.slack.api.model.view.View
import com.slack.api.model.view.Views
import io.hndrs.slack.broker.interactive.views.ViewMetadata

/** Builds the view shell. Slack's Kotlin DSL builds the blocks inside it. */
class ModalBuilder internal constructor() {
    var callbackId: String? = null
    var metadata: Any? = null
    private var title: String? = null
    private var submit: String? = null
    private var close: String? = null
    private val blocks = mutableListOf<LayoutBlock>()

    fun title(text: String) { title = text }
    fun submit(text: String) { submit = text }
    fun close(text: String) { close = text }

    fun blocks(configure: LayoutBlockDsl.() -> Unit) {
        blocks.addAll(withBlocks(configure))
    }

    internal fun build(): View {
        val heading = requireNotNull(title?.takeIf(String::isNotBlank)) { "A modal requires a title" }
        require(blocks.isNotEmpty()) { "A modal requires at least one block" }
        require(!submit.isNullOrBlank() || blocks.none { it is InputBlock }) {
            "A modal with input blocks requires a submit button"
        }
        val view = View.builder()
            .type("modal")
            .title(Views.viewTitle { it.type("plain_text").text(heading) })
            .blocks(blocks.toList())
        callbackId?.let { view.callbackId(it) }
        metadata?.let { view.privateMetadata(ViewMetadata.encode(it)) }
        submit?.let { text -> view.submit(Views.viewSubmit { it.type("plain_text").text(text) }) }
        close?.let { text -> view.close(Views.viewClose { it.type("plain_text").text(text) }) }
        return view.build()
    }
}
