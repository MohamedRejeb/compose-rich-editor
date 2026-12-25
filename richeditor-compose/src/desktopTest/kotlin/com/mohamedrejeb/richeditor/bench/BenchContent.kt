package com.mohamedrejeb.richeditor.bench

/** Markdown of about [chars] characters: headings, formatted text, lists, a quote, code, a table now and then. */
internal fun benchMarkdown(chars: Int, plain: Boolean = false): String = buildString {
    var i = 0
    while (length < chars) {
        i++
        if (plain) {
            append("Paragraph $i has words that go on for long enough to wrap over a few lines on a phone screen, so that the layout has real work to do each time.\n\n")
            continue
        }
        append("## Section $i\n\n")
        append("Here is paragraph $i with **bold**, *italic* and `inline code`, long enough to wrap over a few lines on a phone screen so that the layout has real work to do. It links to [the docs](https://example.com/$i) too.\n\n")
        append("- First item $i with **bold** words\n- Second item that is long enough to wrap onto another line on a phone\n    - Nested item\n\n")
        append("1. One\n2. Two\n\n")
        append("> A quoted thought number $i.\n\n")
        append("```kotlin\nfun main$i() {\n    val list = listOf(1, 2, 3)\n    println(list.sumOf { it * $i })\n}\n```\n\n")
        append("Another plain paragraph closes section $i, with no formatting in it at all, only words that fill the line and then the next.\n\n")
    }
}

internal fun codeMarkdown(chars: Int) = buildString {
    append("```kotlin\n"); var i = 0
    while (length < chars) { i++; append("    val value$i = compute(\"text $i\", $i) // comment $i\n") }
}

internal fun tableMarkdown(chars: Int) = buildString {
    append("| Name | Value | Notes |\n|---|---:|---|\n"); var i = 0
    while (length < chars) { i++; append("| Row $i | $i | Some **notes** on row $i |\n") }
}
