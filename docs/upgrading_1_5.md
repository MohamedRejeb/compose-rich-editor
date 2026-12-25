# Upgrading to 1.5

## Look of a text or an editor

- Texts and editors have overloads with a [`style`](theme.md). Calls without one look as before.
- `ListStyle.markerColor` is now `ListStyle.markerStyle`: `ListStyle(markerColor = color)` becomes
  `ListStyle(markerStyle = SpanStyle(color = color))`.
- Each composable now measures its own list markers. Texts of different sizes on one state no longer share the width of the first one,
  and a list has its final indent in the first frame. The indents in `state.annotatedString` do not have the width of
  the markers any more, which only an app that draws that string itself can see.
- `activeTriggerQuery.caretRect` comes from the editor in use. A `RichText` on the same state no longer sets it.
