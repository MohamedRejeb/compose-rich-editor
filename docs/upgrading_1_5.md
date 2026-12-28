# Upgrading to 1.5

1.5 is not released yet. This page lists what behaves differently from 1.4 so far.

## Editor

- `state.annotatedString` no longer has the ranges without any effect that the editor added: those with an empty
  `SpanStyle()` on plain text and on list markers, and the ranges without a length at the start of a paragraph. Its text
  and its look are the same. Code that counts `spanStyles`, or reads them by index, can get another result. The range of an
  image or of a custom `RichSpanStyle` stays, also when its `SpanStyle` is empty.

## Viewer

- `RichTextViewer` lays out a code block, or the source of a formula, of more than 80 lines in parts of 40 lines. It
  looks the same and is copied whole, but a screen reader and a UI test find several texts. A test that looks for the
  whole code with `onNodeWithText` has to look for some of its lines with `substring = true`, and scrolls their parent.
