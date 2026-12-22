package com.mohamedrejeb.richeditor.model

import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi

/**
 * A kind of formatting the editor can hold. More kinds can be added in a minor release, so a
 * `when` over a feature needs an `else` branch.
 *
 * [RichTextConfig.features] lists the kinds an editor supports; everything else is stripped from
 * content entering it and ignored by the formatting mutators. Each entry corresponds to one
 * [com.mohamedrejeb.richeditor.document.RichTextSpanMark] or one block attribute of a
 * [com.mohamedrejeb.richeditor.document.RichTextBlock].
 */
@ExperimentalRichTextApi
public enum class RichTextFeature {
    /** Font weight 700, `<b>` and `<strong>`. */
    Bold,

    /** Italic font style. */
    Italic,

    /** Underline text decoration. */
    Underline,

    /** Line-through text decoration. */
    Strikethrough,

    /** Text color. */
    TextColor,

    /** Background color behind the text. */
    Highlight,

    /** An explicit font size. */
    FontSize,

    /** Any explicit font weight other than 700, which is [Bold]. */
    FontWeight,

    /** Letter spacing. */
    LetterSpacing,

    /** Subscript and superscript. */
    BaselineShift,

    /** Text shadow. */
    Shadow,

    /** Links, [RichSpanStyle.Link]. */
    Link,

    /** Inline code, [RichSpanStyle.Code]. */
    CodeSpan,

    /** Inline images, [RichSpanStyle.Image]. They have no text form, so a disallowed image is removed. */
    Image,

    /** Mention-like tokens, [RichSpanStyle.Token]. */
    Token,

    /** Every app-defined [RichSpanStyle]. */
    CustomSpanStyle,

    /** Ordered list items. */
    OrderedList,

    /** Unordered list items. */
    UnorderedList,

    /**
     * The checked state of a list item. Without it a task is a plain list item. A task without a
     * number also needs [UnorderedList], and a numbered one [OrderedList].
     */
    TaskList,

    /** Heading levels 1 to 6. */
    Heading,

    /** Multi-line code blocks. */
    CodeBlock,

    /** Quotes and alerts. */
    Quote,

    /** Horizontal dividers. They have no text form, so a disallowed divider is removed. */
    Divider,

    /** Tables. */
    Table,

    /** Formulas, inside the text and on a line of their own. */
    Math,

    /** Paragraph alignment, direction, first-line indent and line height. */
    ParagraphStyle;

    public companion object {
        /** Every feature, the default of [RichTextConfig.features]. */
        public val All: Set<RichTextFeature> = entries.toSet()
    }
}
