# Upgrading to 1.5

1.5 is not released yet. This page lists what behaves differently from 1.4 so far.

## Editor

- `state.annotatedString` no longer has ranges with an empty `SpanStyle()`, which the editor added to plain text and to
  paragraphs without a list marker. Its text and its look are the same. Code that counts `spanStyles`, or reads them by
  index, can get another result. The range of a custom `RichSpanStyle` stays, also when it only draws.

## Viewer

- `RichTextViewer` lays out a code block of more than 80 lines in parts of 40 lines. It looks the same and is copied
  whole, but a screen reader and a UI test find several texts. A test that looks for the whole code with
  `onNodeWithText` has to look for some of its lines with `substring = true`.
