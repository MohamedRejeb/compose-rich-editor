# Upgrading to 1.5

## JSON

`toJson` writes a code block as one object with all its lines in `text`. Before, it wrote one object for each line:

```json
{"id": "b0", "type": "code-block", "language": "kotlin", "text": "val a = 1\nval b = 2", "spans": []}
```

- Stored JSON still loads, and 1.3 and 1.4 read the new form. The schema version is the same.
- The string of a document with a code block of several lines differs from the one an earlier version wrote. If you compare or hash
  stored JSON, load it and write it again first.
- Code of your own that reads the JSON must split `text` at `\n`. A `code-block` without `blockStart` still continues the one
  right above it.
- The [document model](rich_text_document.md) is the same: a `RichTextDocument` has one `RichTextBlock` for each line of code.
