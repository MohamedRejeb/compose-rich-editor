# Kinds of bugs this library has already had

Reviewers read the sections for their area and ask each question about the change. An entry is a kind of bug, not a
list of every case, and the numbers are examples of issues and pull requests. The tests of a fix guard its exact
case. This list is for the same mistake in new code.

**It grows with every bug.** Section 6 of `SKILL.md` says when to add an entry. Write the mistake in general terms, the
question that would have caught it, and one or two numbers. Give it the next free number in its section, and never
reuse or renumber one.

## Text, spans and edits (T)

Read for any change to the state, the edit pipeline, spans or paragraphs. The fuzz tests to extend are
`RichTextEditCorruptionFuzzTest`, `EditPipelineImeBatchFuzzTest` and `Issue716StringIndexFuzzTest`.

- **T1. A stale offset.** An offset or range computed before an edit is used after it, or on a text of another
  length. Does anything between the two change the text, such as a list marker that is added, dropped or renumbered?
  (#871, #805, #716, #681)
- **T2. An index at the edge.** Try an empty document, an empty paragraph, the last character, the last line, a
  span that starts or ends exactly at the edit, and `maxLines` that cuts the text. (#127, #396, #404, #667)
- **T3. Wrong only when something follows.** A case that works at the end of the document breaks with a paragraph
  below it. Is there a test with content after the edit, and one with content before it? (#857, #709)
- **T4. A broken span tree.** Spans that move need their `parent` and `paragraph` set, as `adoptChildrenOf` does.
  Splitting, slicing, merging and simplifying must keep the link, token, image and children of a span.
  (#810, #816, #732, #500, #251)
- **T5. One path of several.** The same edit arrives as a list of changes, through `onTextFieldValueChange`, by a
  hardware key, by paste and through the public functions. Is the fix or feature in each? (#865, #871, #905)
- **T6. An input method that does not send minimal edits.** Autocorrect and suggestions replace a whole word or the
  paragraph separator, and web sends the whole text as one change. Does the code assume one character at the caret?
  (#831, #789, #779, #640, #722)
- **T7. Lost or leaked style.** Which style does new text get after a replacement, a newline, an emptied paragraph or
  an autocorrect, and does it leak into the text next to it? Decorations add up and do not replace each other.
  (#812, #794, #358, #741)
- **T8. A unit cut in pieces.** A token or another atomic span is removed, crossed and selected whole, and equal
  neighbours stay two. (#862, #466)
- **T9. Undo.** Every public function that changes the document records one step. Undo and redo restore the selection
  and every field of a paragraph type, so check its `copy()`. A compound action is one step. (#905, #746, #237)
- **T10. A feature in the wrong place.** Triggers, typing shortcuts and automatic links do not run inside code blocks,
  or for a format that `RichTextConfig.features` turns off. (#907)
- **T11. App code that throws or calls back.** A callback or extension of the app runs in the middle of an update.
  Is the state whole when it throws, or when it reads or changes the state? (#906)
- **T12. The style is around the span, not on it.** A text can have its link, code or mark from a parent, or from two spans
  around it. Compare what reports a style (`fullStyle`) with what adds, removes or replaces it: load the style with a
  bold part or a mark inside it, then remove it from all of the text and from a part. (#890)
- **T13. The text changes under a composition.** The library changes the text in the same edit in which a keyboard composes a
  word. The composition is dropped, the keyboard goes on with its word, and the word is in the text twice. Is a
  correction of the text held back until `composition` is null? Are an export and a function that a toolbar calls still right in
  between? (`separateDividers`)
- **T14. An edit that leaves the observed value equal.** Apps notice edits by comparing `annotatedString`, as the docs tell
  them to. After something is left out of it, such as a style without an effect, does every edit still give another
  value, also one that adds a custom style which only draws? (#987)

## Lists (L)

Read when paragraph types, numbering, nesting or markers can change.

- **L1. Neighbours after an edit.** After an item is added, removed, moved, indented or left: are the items below
  renumbered, and is none more than one level deeper than the item above it? (#863, #762, #857)
- **L2. The editor and the export disagree.** Numbering, levels and starts that the user sees must be what HTML and
  Markdown write, also with a bullet, a plain paragraph or a line break between numbered items. (#856, #734, #869)
- **L3. Marker width.** A new list paragraph has no measured marker yet. Does the first frame draw at another indent,
  and do wide markers such as `viii.` and a small indent still fit? (#699, #853, #682, #296)

## HTML, Markdown and JSON (F)

Read when a parser, an encoder, the document model or a style that is exported changes. The tests to extend are
`RichTextHtmlRoundTripFuzzTest`, `RichTextJsonRoundTripFuzzTest` and `MarkdownDocumentRoundTripFuzzTest`. The last one is
for documents. The Markdown that the editor writes has no such test.

- **F1. Content dropped without a trace.** An unknown tag, a new parser token, an empty item, an empty paragraph or
  content in an unusual place must keep its text. A new version of the Markdown parser can add token types.
  (#873, #870, #788, #479, #306)
- **F2. Text that looks like syntax.** `*`, `~`, `=`, `$`, `-` and `<` as ordinary text, and inside code. A pass over
  the raw string, such as `correctMarkdownText`, sees code, fences behind a quote or an indent, and spaced operators
  such as `2 * 3`. It also moves the offsets that the parsed tree uses. (#875, #876, #334, #638)
- **F3. Spaces and line ends.** Spaces in a row, at the edges of a style, underlined spaces, an empty first or last
  line, and `<br>` inside a link, list item or heading. (#726, #391, #915, #875, #586, #832)
- **F4. Nesting.** Styles inside links, images inside links, `<p>` inside `<li>`, nested lists inside their item, and
  bold with italic. (#482, #868, #736, #361)
- **F5. Written but not readable.** Load what is written and compare. Look for a value that was unset, zero or
  infinite, a decimal where the reader takes whole numbers, and over-escaping. (#901, #735, #355)
- **F6. One half of a format.** A style or attribute that is read must be written, and the other way round, in HTML,
  Markdown, the document model and JSON, or the docs say what is lost. (#593, #509, #886)
- **F7. Markdown context.** A block that needs a blank line before it, and a line that reads as something else below
  text. A line of only a tag such as `<br>` starts an HTML block for other readers, up to an empty line, and code in it
  is live HTML. (#441, #959)
- **F8. JSON versions.** A new block or mark that older readers reject needs a schema version. A document that does
  not use it is written as before, and older documents still load. (#878)
- **F9. Units and numbers.** `em` and `%` that reach a Compose API which takes only `sp`, `Unspecified`, and digits
  that are not ASCII. `\d` and number parsing differ between platforms. (#724, #809)

## Layout, drawing and input (U)

Read when a composable, a modifier, drawing, a gesture or the clipboard changes.

- **U1. A layout for another text.** Between an edit and the next layout, the layout result is older than the text.
  An empty last paragraph also adds a character to the laid out text only, so compare with `isForModelText` and not by
  length. (#836)
- **U2. Fine on its own, broken in a parent or beside another.** Try a parent that asks for intrinsic size, a lazy
  list, a fixed line height, a scrolled or clipped editor, right to left, a placeholder at the start of the text, and two of them in a row.
  (#900, #879, #717, #601, #903)
- **U3. A position on a boundary.** A hit test at the end of a line returns the next or previous paragraph. Try taps,
  drags and handles in the empty space after a line and on an empty line. (#304, #748, #836)
- **U4. A loop that never settles.** A composable reads state in measure, layout or composition and writes it too.
  Try two composables on one state, and check that the frame clock becomes idle. (#887, #244)
- **U5. A value that is kept too long.** A result cached per query, or styles built for a selection or config that
  has changed since. Does everything that can change it also refresh it? (#908, #635, #681)
- **U6. A gesture or event taken from others.** Selection, links and the clipboard handlers must leave alone what they
  do not handle, also with a dialog open above the editor. (#165, #715, #730, #747)
- **U7. A default that differs from Compose.** The callback, keyboard action, `enabled` colour or `minLines` must work
  when the app sets nothing. (#909, #486, #643)
- **U8. Characters the font draws another way.** A symbol with an emoji form ignores the text colour on Apple
  platforms. (#883)
- **U9. A copy that leaves something out.** Copy and cut keep line breaks, styles and list markers as the user saw
  them, and cut reads the text before it is removed. (#626, #805)
- **U10. The same text drawn a second way.** Code that draws part of the text on its own, as a scrolling code block
  does, starts without the highlights, span styles, links, semantics and selection of the main text. Is each carried
  over, or named in the docs as missing? (#874)
- **U11. A desktop test that only passes on Linux.** Pull requests run on Ubuntu, and `main` also runs the desktop tests
  on a Mac. There the shortcut key is Cmd and not Ctrl, the square list marker is another character (`SquareMarker`),
  and the fonts have other widths. Does the test read these from the platform or the layout, and not write them
  down? (#933)
- **U12. A test asks Compose where something is, and Compose is wrong.** Outside Android, inline content on one line of
  right to left text is placed left to right in text order, and its reported box says the same. Compare a position with
  the words around it, not with the box of the thing itself. (#950)
- **U13. A line measured without its indent.** On Android `getLineLeft` leaves out the text indent of a line, and other
  platforms include it, so a desktop test passes. Drawing also assumes 0 as the left edge of a paragraph. Does code that
  uses the edge of a line work on a wrapped line of a list item, and was it drawn with Android's text engine? On
  Android only, use `getHorizontalPosition` at the start of the line: elsewhere it is wrong for a line that starts with
  right to left text. (#965)
- **U14. A size chosen without looking at the content.** A column or box has a fixed least or largest width, and a long
  word, code or a large font does not fit in it. Is a word cut in the middle, and was it tried with one that is longer
  than the limit? Text of short words passes. (#973)
- **U15. A paragraph style on a paragraph that wraps.** A line height or indent meant for the edge of a paragraph counts
  for every row of it. Was it tried with a paragraph that wraps, in a narrow view and inside a list item? (#974)
- **U16. Right in the plain editor, covered or shifted by a decoration.** Drawing or a position on the whole field does not know where a
  decoration box puts the text, and its background is drawn over it. Was it looked at in the filled and the outlined Material 3 editor
  with default colors, a label and a leading icon?
- **U17. The browser has a caret of its own.** On web, Compose hands a new text to a hidden field, whose caret goes to
  the end, and the selection only when its offsets changed. Then the caret of the editor jumps there. After a change by
  code, is the caret tried in a browser with an unchanged offset, also with composed input?
- **U18. A key that comes after its own event.** On web, Compose delivers a key a frame after the browser sends the copy,
  cut or paste event that the key causes, so a check of the key in that event is always false. In a read-only editor
  the key comes first. A desktop test shows neither. Was the shortcut pressed in a browser, in an editor that can be
  edited, a read-only one, and with a dialog open above it and closed again?

## Cost and hostile input (C)

Read for performance and for security, whenever code loops over text, spans or paragraphs or reads a document.

- **C1. Time that grows with the square.** A loop that searches again from each position. Think of 200,000 times the
  same character. (#902)
- **C2. Recursion as deep as the input.** Nested tags, quotes and lists overflow the stack. Does every parser
  and every new path have a limit, such as `MaxSpanDepth`? (#911)
- **C3. A crash instead of a skipped value.** A malformed number, colour, size or attribute from a document must be
  ignored. (#809)
- **C4. A value that loads and cannot be drawn.** A number is well formed, but negative, not finite, huge, or multiplied
  by the values around it, and Compose throws when the style is made or later in layout, where no app can catch it.
  Is every number a document can carry limited before it reaches a style or a placeholder, in HTML, Markdown and JSON,
  and is there a test that draws it and does not only load it? (#901)
- **C5. A time limit in a common test.** Pull requests run desktop only. The iOS simulator runs an unoptimised build that
  can be 50 times slower, so a limit that desktop passes easily fails on `main` and holds every merge. Count the
  work instead, such as how often a callback runs. (#934)
- **C6. Input that stops in the middle.** An answer that is still being written ends inside a tag, a marker or an
  address, and a parser throws there or reads the half as something else. Is the input tried cut off at every
  character? (`</b ` in HTML)
- **C7. An address from a document used unchecked.** One composable checks a link before it opens, and an older one
  hands `javascript:` to the system. Does every place that opens or loads an address from a document go through the
  same check? (`BasicRichText` beside the viewer, fixed in 1.4)

## Compatibility (A)

Read for the public API and for dependency updates.

- **A1. Compose internals.** Code that implements or casts a Compose interface breaks with another Compose version,
  also in screens that do not use this library. (#777, #799, #744)
- **A2. Release builds.** Code that is found by name or reflection disappears when an app shrinks its code. (#82)
- **A3. A rewrite that drops behaviour.** When a function or component is replaced, list what the old one did and
  look for each. (#909)
