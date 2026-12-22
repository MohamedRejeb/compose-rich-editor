# Documentation and skill guidelines

How `docs/` and the agent skill in `skills/` stay right as the library changes. The public API itself is covered by `API_GUIDELINES.md`, once that file is there. Every rule has an id, so a reviewer, human or agent, can name the rule a change breaks.

`skills/compose-rich-editor` teaches coding agents to use this library in other people's apps. Users install it with `npx skills add MohamedRejeb/compose-rich-editor --skill compose-rich-editor`, see [Using a coding agent](docs/coding_agents.md).

## When a pull request must update them

A pull request that changes what a user of the library can call or observe updates the documentation in the same pull request.

| Id | The change | Update |
|---|---|---|
| **S1** | New public API | The `docs/` page of its area. The skill too, if an agent would write worse code without knowing it |
| **S2** | Changed default or behavior | Every page and skill file that states the old one, and the current `docs/upgrading_*.md` |
| **S3** | Deprecated or removed API | Remove it from `docs/` and `skills/`, and add it to "Old names" in `references/upgrading.md` |
| **S4** | Fixed or new limitation | The places in `docs/` and `skills/` that mention it |
| **S5** | Internal change, or a fix that restores documented behavior | Nothing |

- **S6.** Until it is released, new API in the skill carries its version, for example "since 1.4.0", because users install the skill from `main`.
- **S7.** A release updates the version in the skill's `library-version`, its dependency table and its documentation links, the tables in `references/upgrading.md`, and the versions in `docs/`.

## Rules for the content

- **W1.** A `kotlin` block with imports is a complete file. It compiles against the library.
- **W2.** Every library name in an example or a table is public API that is not deprecated. Experimental API is shown with `@OptIn`, or the page says that it is experimental.
- **W3.** A claim about behavior is backed by a test, the source, or a run. The pull request says which.
- **W4.** `SKILL.md` stays under 500 lines and holds what every task needs. Details for one task go in `references/`, one level deep, with a link from `SKILL.md`.
- **W5.** The skill's `name` matches its folder, and its `description` is at most 1024 characters.
- **W6.** A new page is in the `nav` of `mkdocs.yml`, and relative links resolve.

## How to check

These can be scripted:

1. **Trigger for S1 to S3.** The diff touches a file under `*/api/` and neither `docs/` nor `skills/`. Changed defaults do not show in those files, so also look at the diff of `RichTextConfig.kt` and of public function signatures.
2. **W1.** Copy each complete `kotlin` block of `skills/` to a file with a package of its own, and compile the files against the pull request's build of the library, not the published version.
3. **W2.** For each name removed from an `.api` file or newly marked `@Deprecated`, search `docs/` and `skills/`.
4. **W5, W6.** `agentskills validate skills/compose-rich-editor`, from the `skills-ref` Python package, and `mkdocs build --strict`.

These need a reader: whether the skill should mention a new API (S1), stale statements about behavior (S2, S4), and unproven claims (W3).

A pull request that breaks S1 to S4 without a reason in its description does not land by itself. The reviewer names the page to update.

## What waits for Mohamed

- Removing a page or a skill, adding a second skill, or renaming one, because installed copies and links depend on the names.
- A statement about the future: planned features, release dates, support promises.
- Changing the recommended way to do something, such as the storage format or the default composable.
- Changing these guidelines.

Other documentation and skill changes can land when the review passes.
