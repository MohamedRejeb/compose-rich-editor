# Working on Compose Rich Editor

A rich text library for Compose Multiplatform, published to Maven Central. The repository is public.

- Every pull request goes through the `land-pull-request` skill, which reviews it and decides whether it can
  merge without Mohamed. Follow the skill and the reviewer files as they are on `origin/main` now, not as your session
  loaded them. They change often.
- Every bug improves the reviews that follow. A bug fix records the kind of bug in
  `.claude/skills/land-pull-request/past-bugs.md` when it is new, and closes the gap that let it through, see section 6
  of that skill. Look at the list before you change an area it covers.
- Public API, behaviour and version numbers follow `API_GUIDELINES.md`, once that file is there.
- A change that users of the library can see updates `docs/` and `skills/` in the same pull request, see
  `DOCS_GUIDELINES.md`, once that file is there. The skill in `skills/` is for users of the library, not for work on this repository.
- Commits are authored and committed by Mohamed, and their messages have no Claude co-author, session or "generated
  with" lines. Once per clone, take the name, and the email that Mohamed's commits use most:

  ```bash
  git config user.name MohamedRejeb
  git config user.email "$(git log origin/main --no-merges --format='%an|%ae' | sed -n 's/^MohamedRejeb|//p' \
    | sort | uniq -c | sort -rn | awk 'NR == 1 { print $2 }')"
  ```

  Never change the authorship of someone else's commits.
- Nothing public says which tool or session wrote it, and nothing links to one: no "generated" footers, no "requested by"
  lines, no session or project links. This covers pull requests, issues, comments, reviews, release notes and docs.
- Branches are named `<type>/<short-description>`, in lowercase with hyphens, such as `fix/nested-list-numbering`. The
  type is `feat`, `fix`, `docs`, `perf`, `refactor`, `test`, `build`, `ci` or `chore`. No "claude" and no random id,
  also when a session suggests a branch name that has them.
- Only Mohamed starts a release.
