# Using a coding agent

The repository ships an [agent skill](https://agentskills.io) that teaches coding agents how to use this library: which composable to pick, how to build a toolbar, how to load and save content, and the mistakes to avoid. An agent loads it by itself when a task involves the library.

## Install

Run this in your project. It needs Node.js:

```bash
npx skills add MohamedRejeb/compose-rich-editor --skill compose-rich-editor
```

The [`skills` command](https://github.com/vercel-labs/skills) asks which agents to install for, and supports Claude Code, Codex, Cursor, GitHub Copilot, Gemini CLI, Junie and many others. Commit the installed files so that your whole team gets them.

To install without the command, copy [`skills/compose-rich-editor`](https://github.com/MohamedRejeb/compose-rich-editor/tree/main/skills/compose-rich-editor) into your project's skills folder:

| Agent | Folder |
|---|---|
| Claude Code | `.claude/skills/` |
| Android Studio | `.skills/` or `.agent/skills/` |
| Codex, Cursor, GitHub Copilot, Gemini CLI, Junie | `.agents/skills/` |

## Update

Update the skill when you update the library:

```bash
npx skills update compose-rich-editor
```

The skill states the library version it describes. It also tells the agent to check the version your project uses.

## Documentation as Markdown

Every page of this site is a Markdown file in the repository. For an agent that cannot use skills, point it to the pages of your version by using its tag in the address:

```
https://raw.githubusercontent.com/MohamedRejeb/compose-rich-editor/v1.3.0/docs/rich_text_state.md
```
