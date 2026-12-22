# Public API rules

How this library designs, reviews and versions its public API. It is written for maintainers,
contributors and review agents. Every rule has an id, so a review can name the rule a change breaks.

The rules apply to changes from now on. Code that already breaks one is not a reason to break it
again, and fixing old code is planned separately: a pull request does not have to repair what it did
not touch.

Public API means everything an app can see or depend on:

- every `public`, `protected` and `@PublishedApi internal` declaration in the published modules
  (`richeditor-compose`, `richeditor-compose-json`, `richeditor-compose-coil3`)
- default values and documented behaviour
- the HTML, Markdown and JSON the library writes, and what it accepts
- the supported targets, minimum Android SDK, Kotlin version and Compose version

## 1. Review a change

1. Compare the `.api` files with the base branch. `checkKotlinAbi` only proves that they match the
   code. It says nothing about whether the change is good or compatible.
2. Read the diff for what the `.api` files cannot show: default values, behaviour, output formats,
   opt-in annotations, deprecation levels, targets and dependency versions.
3. Find the highest level in the table that applies. One item is enough to raise the whole change.
4. Check the change against sections 2 to 6.
5. Report in the format at the end of this section.

| Level | What is in the change | Who decides |
|---|---|---|
| **0, none** | No public API change as defined above. A bug fix that restores documented behaviour belongs here. | Nobody, for the API part |
| **1, small addition** | Only new API, all of it `@ExperimentalRichTextApi`, and it follows a pattern the library already has (a new `RichTextConfig` option, a function next to its siblings). Or KDoc only. | The API review. It may land without Mohamed when every rule passes. |
| **2, Mohamed decides** | Anything in the list below | Mohamed, before the merge |

Level 2:

- a new concept: a public type an app has to learn, a new extension point, a new module
- new API that is stable from the start, or removing `@ExperimentalRichTextApi` from existing API. A new
  parameter on a stable function counts, because a parameter cannot be marked experimental on its own.
- removing, renaming or changing the signature of anything, experimental API included
- deprecating stable API, or raising a deprecation level
- a changed default, or behaviour that changes for an app that only updates the version
- a change to the HTML, Markdown or JSON that is written, or input that used to load and no longer does
- dropping a target, raising the minimum Android SDK, or a new dependency visible to apps
- raising the Kotlin or Compose Multiplatform minor or major version
- anything that needs a major version
- a rule in this file that the change needs an exception from

If the level is unclear, use the higher one.

**Broken or extreme input** is the one exception. A fix that changes only what such input does is level 0, although
behaviour changes. All of this has to be true:

- The input is broken, which means that its format does not allow it, such as a font size that is not a number. Or it
  is extreme, which means that no real document has it, such as Roman numbers over 3999, a font size over 1000 or
  hundreds of nested tags. Input that is only unusual, that another editor writes, or that any version of this
  library wrote is neither.
- Every other document behaves as before, and a test shows it at the edge, for example with 3999.
- No public API, default value or written HTML, Markdown or JSON changes.
- The text of the document is kept.
- The "Upgrading" page lists the change.

The report says why the input counts as broken or extreme. If that is not certain, the change is level 2.

### Report format

```
API level: 0 | 1 | 2
Version needed: patch | minor | major
Added: <declarations>
Changed or removed: <declarations, with stable or experimental>
Behaviour or format changes: <list or none>
Broken or extreme input: <why the input counts as that>, or not used
Rules broken: <id, file:line, what to change>, or none
Research: <link or summary, or not needed and why>
Verdict: pass | changes needed | needs Mohamed: <the question, with a recommended answer>
```

## 2. Before writing new API

- **R1. Start from the call site.** The pull request shows the code an app would write, for the simple
  case and for one real case. If the simple case needs more than one new type, simplify.
- **R2. Check that it is needed.** New API has to do something an app cannot do well with what exists.
  Prefer a KDoc or docs fix when the answer is "it is already possible".
- **R3. Research is required for a new concept.** That is any new public type, any new function family
  on `RichTextState`, any new document or format element, and any extension point. It is not needed
  for an option or overload that copies an existing pattern.
- **R4. What the research covers.** Put a short table in the pull request with the call site in each,
  what to take and what to avoid. Read the current official docs, not memory. Cover at least:
  1. Compose Foundation and Material 3, always. If Compose has a type or name for it, use that.
  2. one other Kotlin or Compose editor, such as
     [ComposeTextEditor](https://klibs.io/project/Darkrock-Studios/ComposeTextEditor) or
     [Cascade Editor](https://github.com/linreal/cascade-editor)
  3. one web editor: [Tiptap](https://tiptap.dev/docs/editor/api/commands),
     [ProseMirror](https://prosemirror.net/docs/guide/) or [Lexical](https://lexical.dev/docs/packages/lexical)
  4. one of SwiftUI
     ([AttributedTextSelection](https://developer.apple.com/documentation/swiftui/attributedtextselection)) or
     Flutter ([super_editor](https://pub.dev/documentation/super_editor/latest/),
     [flutter_quill](https://pub.dev/documentation/flutter_quill/latest/flutter_quill/QuillController-class.html))
- **R5. Idiomatic Kotlin wins over parity.** Copy the idea of another editor, not its shape.

What the current comparison (December 2026) says about the shape to aim for:

| Question | What the others do | What to do here |
|---|---|---|
| How is content changed? | Compose edits in one block, `state.edit { }`. Tiptap chains commands into one transaction. ProseMirror applies a transaction. | One user action is one undo step and one state update. Group several calls with `history.group { }`. |
| How does a toolbar know what is possible? | Tiptap has `can()`. A ProseMirror command returns whether it applies. | A command that can be unavailable comes with a readable `can...` property, as `canIncreaseListLevel` does. |
| How does a toolbar know what is active? | Tiptap has `isActive`. SwiftUI lets you ask the selection for its attributes. | An `is...` or `current...` property backed by snapshot state. |
| What happens when typing at the edge of a span? | Compose has `ExpandPolicy`. SwiftUI has `inheritedByAddedText`. | A named policy per style, never a hidden rule. |
| How is allowed formatting limited? | SwiftUI has a formatting definition, ProseMirror a schema, Tiptap a list of extensions. | `RichTextConfig.features`. New formatting always gets a feature entry. |
| Where do search results or squiggles go? | ProseMirror decorations and ComposeTextEditor decoration layers stay out of the document. | Presentation only marks stay out of the document, undo and export, as `highlights` do. |

## 3. Design rules

### Kotlin

- **K1.** Everything is `internal` unless an app needs it. Public types and return types are written out
  (`explicitApi()` enforces this).
- **K2.** No public `data class`. A new property changes the constructor and `copy`, which breaks apps
  that are already compiled. Write a normal class with `equals`, `hashCode` and `toString`, as
  `CodeBlockInfo` does.
- **K3.** Constructors an app does not need are `internal`. When an app does need to build the type,
  optional values have defaults and new ones are added under C2.
- **K4.** An `enum` or `sealed` type is only for a set that will never grow. A new entry breaks a `when`
  without `else`. Use a class with a private constructor and named values in the companion when it may
  grow, as `CodeBlockOverflow` does. Adding an entry to an existing public enum or sealed type is a
  level 2 change.
- **K5.** Collections in the API are read-only types. Copy on the way in. No arrays except `vararg`.
- **K6.** Validate arguments with `require` and state with `check`, and put the bad value in the message,
  but never the user's document text. A function driven by user input, such as a toolbar action with
  nothing selected, does nothing instead of throwing.
- **K7.** Units are in the type: `Color`, `TextUnit`, `Dp`, `TextRange`, `Duration`. No `Long` colours,
  no `...Ms` parameters, no `Int` that is secretly `sp`.
- **K8.** No `Boolean` parameter in the middle of a call that reads badly without its name. If a third
  option is likely, use a type from K4.
- **K9.** A callback with more than two values gets one object, so a value can be added later.
  `codeBlockAction` takes `CodeBlockInfo` for this reason.
- **K10.** An interface an app implements stays small, and every member added after release has a default.
  A single function interface is a `fun interface`.
- **K11.** Types of third party libraries (ksoup, the Markdown parser, serialization) never appear in the
  public API. Coil types may appear only in `richeditor-compose-coil3`. Every library whose types do
  appear is an `api` dependency.
- **K12.** Failures an app can handle are documented exceptions or a `null` result, never a crash from
  inside the editor. Loading damaged input must not throw unless the KDoc says so.

### Compose

- **P1.** Composables are nouns in PascalCase. `Basic...` means no design system. A `remember...` function
  returns remembered state. Composition locals start with `Local`.
- **P2.** Parameter order: required, then `modifier`, then optional, then one trailing composable lambda.
  There is one `modifier`, and it goes to the root.
- **P3.** Never use `null` to mean "use the default". A default is a public value or function, and Material
  ones live in `RichTextEditorDefaults`. `null` may mean "none".
- **P4.** Names, types and defaults match the Compose component they mirror. The current text field is the
  one with `TextFieldState`. New editor parameters follow its names.
- **P5.** No `MutableState<T>` or `State<T>` parameters. Pass a value and a callback, or put it in the state.
- **P6.** Everything readable on a state object that can change is backed by snapshot state, so reading it in
  a composable keeps it current. New state and value types are marked `@Stable` or `@Immutable`, and
  honestly so.
- **P7.** A composition local is for things that belong to the whole tree, such as the image loader. A
  setting of one component is a parameter or a config property.
- **P8.** A parameter added to `BasicRichText` or `BasicRichTextEditor` is added to its Material 2 and
  Material 3 versions in the same pull request, or the pull request says why not.
- **P9.** Do not add new API that exposes a Compose type tied to how text is laid out today, such as
  `TextLayoutResult`, without a level 2 decision. See "Open question" below.

### This library

- **L1. Names.** `toggleX`, `addX`, `removeX`, `isX` and `currentX` for formatting. `setX` replaces all
  content and `toX` exports it. `insertX` puts content at a position. Overloads that take a range name it
  `textRange`.
- **L2. Every mutator** works on the selection, has a `TextRange` overload when that makes sense, records one
  undo step, and respects `RichTextConfig.features`.
- **L3. New formatting is complete.** It covers the state API, a `RichTextFeature`, the document model, HTML,
  Markdown, JSON, copy and paste, and undo. A format that cannot carry it says so in the docs.
- **L4. A new `RichTextConfig` property** is copied in `RichTextState.copy()`, says in its KDoc what the
  default is and whether it is written to the document, and has a test for the copy.
- **L5. New behaviour is off by default** in a minor release when it changes what users of an existing app see
  or what their documents contain. A bug fix is not new behaviour.
- **L6. Platforms.** API lives in `commonMain` and does the same everywhere. A difference is in the KDoc.

## 4. Experimental API

- **E1.** All new API starts as `@ExperimentalRichTextApi`. Use `@InternalRichTextApi` only for what another
  module of this repository needs.
- **E2.** Experimental API may change in a minor release and never in a patch release. The change is in the
  release notes and in the "Upgrading" page, with before and after code. Where it costs little, keep the old
  name one minor release as `@Deprecated` with a working `ReplaceWith`.
- **E3.** Do not put an experimental type in the signature of a stable declaration, not even as an optional
  parameter. Kotlin then asks every caller to opt in, also those who do not use the parameter, and `@OptIn`
  on the declaration does not stop that. Make the type stable first, or put the option on experimental API.
- **E4.** Do not add an opt-in requirement to stable API. Do not pass on someone else's, such as
  `ExperimentalMaterial3Api`, unless one of their experimental types is in the signature.
- **E5. Becoming stable.** Propose it when all of these hold:
  - it shipped in at least one minor release without a signature change since
  - no open issue asks for a different shape
  - it passes section 3, with no exceptions left
  - it has KDoc, a docs page, a sample and tests on every target it behaves differently on
- **E6.** Review the experimental list before each minor release. An API that has been experimental for
  three minor releases gets a decision: make it stable, change it or remove it.

## 5. Compatibility

A stable declaration keeps working for apps that are compiled again (source) and for libraries that are not
(binary) in every 1.x release. The one exception is a deprecation raised to `ERROR` under D3, which stops source from
compiling but not compiled code from running. The `.api` files show binary breaks only.

- **C1. Never in a minor or patch release, for stable API:** remove or rename it, change a parameter or
  return type (a narrower return type too), reorder parameters, add an abstract member to an interface an app
  implements, make a class or function less open or visible, remove a default value, or remove `@Stable` or
  `@Immutable`.
- **C2. Adding an optional parameter to a stable function** breaks compiled code unless the old signature stays:
  1. Put the new parameter last, or just before a trailing lambda, with a default.
  2. Keep the old signature as `@Deprecated("Kept for binary compatibility.", level = DeprecationLevel.HIDDEN)`
     and let it call the new one. `BasicRichText` shows how to keep the old
     signature. Its new parameters use experimental types, which is older than E3 and not an example to follow.
  3. The `.api` diff must still have the old line. It may only gain `synthetic`.

  Do not use `@JvmOverloads`, which does not help Kotlin callers. `@IntroducedAt` from Kotlin 2.4 generates
  these overloads, but it is still experimental and its docs say nothing about composables. Do not use it
  until it is tried on one here.
- **C3. Behaviour is API.** A changed default, a changed undo step or changed export output can break an app
  that still compiles. It is level 2, except for broken or extreme input as section 1 defines it, and it is in the release notes and the "Upgrading" page.
- **C4. Stored documents outlive releases.** Every version reads all JSON written by earlier versions. The
  schema version goes up when an older reader would lose or misread content. A document that does not use the
  new element is still written with the old version number. HTML and Markdown exports load back to the same
  document, except for what the docs say the format cannot carry.
- **C5. The `.api` files are changed on purpose.** Run `./gradlew updateKotlinAbi` and commit the result in the same pull
  request. Each line removed from an `.api` file is explained in the description.

### Deprecation

- **D1.** `@Deprecated` has a message that says what to use instead and why, and a `ReplaceWith` that compiles
  when the IDE applies it. If no automatic replacement is possible, leave `ReplaceWith` out and explain.
- **D2.** The replacement ships in the same release or an earlier one, and it is stable. Do not send users from
  stable to experimental API.
- **D3.** Steps for stable API:

  | Step | When |
  |---|---|
  | `WARNING` | Any minor release |
  | `ERROR` | At least two minor releases and three months later, in a minor release, with Mohamed's approval |
  | Removed | The next major release |

  `HIDDEN` is for C2, where the same source still compiles. It is not a way to remove something early.
- **D4.** A deprecated function keeps working until it is removed.
- **D5.** Deprecated API is not used in the docs, the samples or the library's agent skills.

## 6. Which version number

The highest row that applies to anything since the last release decides.

| Change | Version |
|---|---|
| Stable API removed, or changed in a way C1 forbids | **major** |
| Stored JSON from an earlier version no longer loads | **major** |
| A target dropped. If Compose Multiplatform itself dropped it, a minor release is allowed. | **major** |
| New API, stable or experimental | **minor** |
| API deprecated, or a deprecation raised to `ERROR` | **minor** |
| Experimental API changed, removed or made stable | **minor** |
| New behaviour, a changed default, or changed export output that is not a bug fix | **minor** |
| New JSON schema version | **minor** |
| Kotlin or Compose Multiplatform minor version raised, or minimum Android SDK raised | **minor** |
| Bug fix with no public API change | **patch** |
| Dependency patch update, performance or docs only | **patch** |

- **V1.** All modules are released together with the same version.
- **V2.** A patch release has no change in the `.api` files. A fix that needs new API waits for the next minor
  release.
- **V3.** A minor release with anything from C3 or E2 updates the "Upgrading" page for that version before it
  ships.
- **V4.** A major release is planned, not reached by accident. It has an alpha, a beta where the API is frozen,
  and a release candidate, each marked as a pre-release on GitHub. Everything it removes was deprecated in an
  earlier 1.x release where that was possible, and a migration guide ships with it.
- **V5.** Release notes list in this order: breaking or changed behaviour, new API, deprecations, fixes.
  A generated list of pull requests alone is not enough.

## 7. Done means

- [ ] KDoc on every new public declaration: what it does, the default, and what happens in the edge case
- [ ] tests that use the new API the way an app would
- [ ] `.api` files updated for every module that changed
- [ ] docs page and sample updated, and the library's agent skills when they cover the area
- [ ] "Upgrading" page updated when C3 or E2 applies
- [ ] report from section 1 in the pull request

## Open question

Owning the text layout might mean replacing `onTextLayout` and the other places that hand out Compose's
`TextLayoutResult`. That would break stable API and need 2.0. Keeping the Compose types would allow it in 1.x.
**This is not decided.** Until it is, do not remove or change those declarations, and do not add new ones (P9).

## Sources

- Kotlin: [backward compatibility](https://kotlinlang.org/docs/api-guidelines-backward-compatibility.html),
  [predictability](https://kotlinlang.org/docs/api-guidelines-predictability.html),
  [opt-in requirements](https://kotlinlang.org/docs/opt-in-requirements.html),
  [`@IntroducedAt`](https://kotlinlang.org/docs/whatsnew24.html)
- Compose: [API guidelines](https://android.googlesource.com/platform/frameworks/support/+/androidx-main/compose/docs/compose-api-guidelines.md),
  [component API guidelines](https://android.googlesource.com/platform/frameworks/support/+/androidx-main/compose/docs/compose-component-api-guidelines.md),
  [rich text input in text fields](https://developer.android.com/develop/ui/compose/text/rich-text-input)
- Versions: [Semantic Versioning](https://semver.org/),
  [AndroidX versioning](https://android.googlesource.com/platform/frameworks/support/+/androidx-main/docs/versioning.md)

Where these leave a choice, such as how long a deprecation lasts, the rule here is this project's own.
