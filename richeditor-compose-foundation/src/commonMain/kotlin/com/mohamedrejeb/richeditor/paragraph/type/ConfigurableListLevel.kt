package com.mohamedrejeb.richeditor.paragraph.type

import com.mohamedrejeb.richeditor.platform.usesAppleFonts

/** A list item. */
internal interface ConfigurableListLevel {

    var level: Int

    /** The state of a task, an item with a checkbox, or null for an item without one. */
    val checked: Boolean?

    /**
     * This item with another [checked] state. A box in place of another keeps the width of the marker
     * until the next layout measures it, so the text does not jump.
     */
    fun withChecked(checked: Boolean?): ParagraphType
}

// The two boxes have the same length, so checking an item never moves the text.
private const val UncheckedBox = "☐ "
// Apple platforms draw ☑ from the colour emoji font, which ignores the text colour. See [SquareMarker].
private val CheckedBox = if (usesAppleFonts) "☒ " else "☑ "

/** The number of characters the checkbox of a task takes at the end of its marker. */
internal const val TaskBoxLength: Int = 2

/** The checkbox at the end of the marker of an item, empty for one that is not a task. */
internal fun taskBox(checked: Boolean?): String = when (checked) {
    null -> ""
    false -> UncheckedBox
    true -> CheckedBox
}

/** Whether this is an item with a checkbox, numbered or not. */
internal val ParagraphType.isTask: Boolean
    get() = (this as? ConfigurableListLevel)?.checked != null
