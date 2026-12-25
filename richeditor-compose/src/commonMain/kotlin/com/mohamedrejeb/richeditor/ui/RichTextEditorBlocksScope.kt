package com.mohamedrejeb.richeditor.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.document.RichTextTable

/**
 * Says what the blocks inside an editor look like. Every function adds an entry for one kind of block, and a kind
 * without an entry is drawn by the library, the way a viewer such as [BasicRichTextViewer] draws it.
 *
 * Dividers and checkboxes are always there. The other kinds are text until
 * [com.mohamedrejeb.richeditor.model.RichTextConfig.embeddedBlocks] turns them on, and their entries are not used before.
 *
 * ```kotlin
 * state.config.embeddedBlocks = EmbeddedBlocks(tables = true, codeLanguages = setOf("video"))
 *
 * BasicRichTextEditor(
 *     state = state,
 *     blocks = {
 *         divider { HorizontalDivider() }
 *         codeBlock("video") { block, onCodeChange -> VideoPlayer(url = block.code) }
 *     },
 * )
 * ```
 *
 * The content of an entry gets the width of the text at most, and the line in the text is as tall as the content. A tap
 * that the content does not use selects the block. The functions that change a block, such as `onTableChange`, do
 * nothing when the editor is read-only, see [RichTextEditorBlockScope.isEditable]. Each change is one undo
 * step, and letters typed in one place of a block quickly after each other are one step together, as in the text.
 */
@ExperimentalRichTextApi
@RichTextViewerDsl
public sealed interface RichTextEditorBlocksScope {
    /** Replaces the line of dividers. */
    public fun divider(content: @Composable RichTextEditorBlockScope.() -> Unit)

    /** Replaces images that are a paragraph of their own. `onImageChange` gives the image another size, description or address. */
    public fun image(
        content: @Composable RichTextEditorBlockScope.(
            image: ImageBlockInfo,
            onImageChange: (RichTextSpanMark.Image) -> Unit,
        ) -> Unit,
    )

    /** Replaces tables. */
    public fun table(
        content: @Composable RichTextEditorBlockScope.(table: RichTextTable, onTableChange: (RichTextTable) -> Unit) -> Unit,
    )

    /** Replaces formulas on a line of their own. The default content is the LaTeX source. */
    public fun math(
        content: @Composable RichTextEditorBlockScope.(formula: MathBlockInfo, onLatexChange: (String) -> Unit) -> Unit,
    )

    /**
     * Replaces the code blocks that name one of [languages], or every embedded code block when none is given. An entry for a
     * language goes before the one for every code block. Upper and lower case are the same.
     */
    public fun codeBlock(
        vararg languages: String,
        content: @Composable RichTextEditorBlockScope.(block: CodeBlockInfo, onCodeChange: (String) -> Unit) -> Unit,
    )

    /**
     * Replaces the checkboxes of tasks. The content goes in the middle of the box in the text and is not given more room
     * than the line has, so a checkbox with a minimum touch size is larger than what is drawn. `onCheckedChange` is null when the
     * editor is read-only.
     */
    public fun taskCheckbox(content: @Composable (checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?) -> Unit)
}

/** The receiver of the content of a block in a [RichTextEditorBlocksScope]. */
@ExperimentalRichTextApi
@RichTextViewerDsl
@Stable
public sealed interface RichTextEditorBlockScope : RichTextBlockScope {
    /** Whether the user selected the block, alone or with the text around it. */
    public val isSelected: Boolean

    /** Whether the block can be changed. It is false when the editor is read-only or not enabled. */
    public val isEditable: Boolean

    /** Selects the block, as a tap on it does. */
    public fun select()

    /** Removes the block with its line, when [isEditable]. */
    public fun remove()
}

/** The entries of one editor. It is filled once and only read afterwards. */
@OptIn(ExperimentalRichTextApi::class)
@Stable
internal class RichTextEditorBlockSlots : RichTextEditorBlocksScope {
    var divider: (@Composable RichTextEditorBlockScope.() -> Unit)? = null
        private set
    var image: (@Composable RichTextEditorBlockScope.(ImageBlockInfo, (RichTextSpanMark.Image) -> Unit) -> Unit)? = null
        private set
    var table: (@Composable RichTextEditorBlockScope.(RichTextTable, (RichTextTable) -> Unit) -> Unit)? = null
        private set
    var math: (@Composable RichTextEditorBlockScope.(MathBlockInfo, (String) -> Unit) -> Unit)? = null
        private set
    var taskCheckbox: (@Composable (Boolean, ((Boolean) -> Unit)?) -> Unit)? = null
        private set
    private var anyCodeBlock: (@Composable RichTextEditorBlockScope.(CodeBlockInfo, (String) -> Unit) -> Unit)? = null
    private val codeBlocks = mutableMapOf<String, @Composable RichTextEditorBlockScope.(CodeBlockInfo, (String) -> Unit) -> Unit>()

    fun codeBlockFor(language: String?): (@Composable RichTextEditorBlockScope.(CodeBlockInfo, (String) -> Unit) -> Unit)? =
        language?.let { codeBlocks[languageKey(it)] } ?: anyCodeBlock

    override fun divider(content: @Composable RichTextEditorBlockScope.() -> Unit) {
        divider = content
    }

    override fun image(
        content: @Composable RichTextEditorBlockScope.(image: ImageBlockInfo, onImageChange: (RichTextSpanMark.Image) -> Unit) -> Unit,
    ) {
        image = content
    }

    override fun table(
        content: @Composable RichTextEditorBlockScope.(table: RichTextTable, onTableChange: (RichTextTable) -> Unit) -> Unit,
    ) {
        table = content
    }

    override fun math(
        content: @Composable RichTextEditorBlockScope.(formula: MathBlockInfo, onLatexChange: (String) -> Unit) -> Unit,
    ) {
        math = content
    }

    override fun codeBlock(
        vararg languages: String,
        content: @Composable RichTextEditorBlockScope.(block: CodeBlockInfo, onCodeChange: (String) -> Unit) -> Unit,
    ) {
        if (languages.isEmpty()) anyCodeBlock = content
        languages.forEach { codeBlocks[languageKey(it)] = content }
    }

    override fun taskCheckbox(content: @Composable (checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?) -> Unit) {
        taskCheckbox = content
    }
}
