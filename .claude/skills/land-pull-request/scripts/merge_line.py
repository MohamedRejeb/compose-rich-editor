#!/usr/bin/env python3
"""Says whether a pull request may merge without Mohamed, and which reviewers it needs.

    merge_line.py NUMBER [--out DIR]     reads the pull request with `gh api`
    merge_line.py --self-test

It only reads. With --out it also writes diff.patch, pr.md and usages.txt there for the reviewers.
The result is a floor: a reviewer can still send the pull request to Mohamed, never the reverse.
"""
import json
import re
import subprocess
import sys
from pathlib import Path

REPO = "MohamedRejeb/compose-rich-editor"
OWNER = "MohamedRejeb"
DEPENDABOT = "dependabot[bot]"
# GitHub shows these as the authors of commits made for this project. Commits by "claude" are not a stranger's work,
# but bad_commits() sends them back.
COMMITTERS = {OWNER, DEPENDABOT, "claude"}
MAX_SOURCE_LINES = 300
PUBLISHED = ("richeditor-compose/", "richeditor-compose-json/", "richeditor-compose-coil3/")
# Files that decide what is built, published, checked or allowed.
DECLARATION = re.compile(r"\b(?:fun|val|var|class|object|interface)\s+(?:<[^>]*>\s*)?(?:[\w<>?, ]+\.)?(\w{4,})")
PROTECTED = re.compile(
    r"^(\.github/|convention-plugins/|gradle/|gradlew|gradle\.properties$|LICENSE|mkdocs\.yml$|CODE_OF_CONDUCT"
    r"|API_GUIDELINES\.md$|DOCS_GUIDELINES\.md$)"
    r"|(^|/)(\.[^/]+|CLAUDE(\.local)?\.md$|AGENTS\.md$|\w+\.config\.d/|[^/]*\.gradle(\.kts)?$|proguard-rules\.pro$)"
)
# Everything a pull request may touch without Mohamed. A path that is in neither list also waits for them.
ORDINARY = re.compile(
    r"^(richeditor-compose(-json|-coil3)?/(src/|api/.+\.api$)|sample/(\w+/)+src/"
    r"|docs/.+\.(md|png|jpe?g|gif|svg|webp)$|skills/.+\.md$|[^/]+\.md$)"
)
CATALOG = "gradle/libs.versions.toml"
# The only versions a patch update may raise without Mohamed. The others change what apps need, or how the
# library is built and published.
LOW_RISK_VERSIONS = {"coil", "ktor", "coroutines", "androidx-appcompat", "activity-compose", "richeditor"}
VERSION = re.compile(r'^[-+]\s*([\w-]+)\s*=\s*"(\d+)\.(\d+)\.(\d+)"\s*$')


BRANCH = re.compile(r"^(feat|fix|docs|perf|refactor|test|build|ci|chore)/[a-z0-9]+([.-][a-z0-9]+)*$")
AGENT_LINE = re.compile(r"^\s*(co-authored-by:.*(claude|anthropic)|claude-session:|.*generated with \[?claude)", re.I | re.M)


def bad_commits(pr, commits):
    """What to correct before Mohamed's own pull request may land. Other authors keep their authorship and names."""
    problems = []
    branch = pr["head"]["ref"]
    if not BRANCH.match(branch) or "claude" in branch:
        problems.append("the branch name is not <type>/<short-description>")
    for c in commits:
        sha, who = c["sha"][:7], [(c.get(k) or {}).get("login") for k in ("author", "committer")]
        # GitHub is the committer of what Mohamed does on the website.
        if who[0] != OWNER or who[1] not in (OWNER, "web-flow"):
            problems.append(f"{sha} is not authored and committed by {OWNER}")
        if AGENT_LINE.search(c["commit"]["message"]):
            problems.append(f"{sha} has a Claude line in its message")
    if AGENT_LINE.search(pr["title"]):
        problems.append("the title has a Claude line")
    return problems


def is_test(path):
    return re.search(r"/src/\w*Test/", path) is not None


def is_source(path):
    return path.startswith(PUBLISHED) and "/src/" in path and not is_test(path)


def is_api_dump(path):
    return path.startswith(PUBLISHED) and path.endswith(".api")


def changed(patch, sign):
    return [l for l in (patch or "").splitlines() if l.startswith(sign) and not l.startswith(sign * 3)]


def patch_bump_only(patch):
    """True when a catalog diff only raises the patch number of versions in LOW_RISK_VERSIONS."""
    lines = changed(patch, "-") + changed(patch, "+")
    found = [VERSION.match(l) for l in lines]
    if not found or not all(found):
        return False
    old = {m[1]: m for m in found if m[0][0] == "-"}
    new = {m[1]: m for m in found if m[0][0] == "+"}
    return old.keys() == new.keys() and all(
        k in LOW_RISK_VERSIONS and old[k].group(2, 3) == new[k].group(2, 3) and int(old[k][4]) < int(new[k][4])
        for k in old
    )


def classify(pr, files, commits):
    logins = {(c.get("author") or {}).get("login") for c in commits}
    author = pr["user"]["login"]
    head = (pr["head"].get("repo") or {}).get("full_name", "")
    paths = [p for f in files for p in (f["filename"], f.get("previous_filename")) if p]
    outside = author not in (OWNER, DEPENDABOT) or head.lower() != REPO.lower() or not logins <= COMMITTERS
    untrusted = outside or author != OWNER

    def names(paths):
        # A stranger chooses the file names, and this output goes to a session that can merge.
        return f"{len(paths)} files" if untrusted else ", ".join(paths[:5])

    reasons, reviewers = [], []

    if len(commits) != pr["commits"]:
        outside = untrusted = True  # GitHub lists at most 250, and the rest could be anyone's.
    if outside:
        reasons.append("it contains work from outside the project")
    if pr["base"]["ref"] != pr["base"]["repo"]["default_branch"]:
        reasons.append("it does not target the default branch")
    if len(files) != pr["changed_files"]:
        reasons.append("GitHub did not list every file")

    bump = author == DEPENDABOT and paths == [CATALOG] and patch_bump_only(files[0].get("patch"))
    protected = sorted({p for p in paths if PROTECTED.search(p)})
    if protected and not bump:
        reasons.append("it changes build, release, CI or agent files: " + names(protected))
    unknown = sorted({p for p in paths if not PROTECTED.search(p) and not ORDINARY.search(p)})
    if unknown:
        reasons.append("it changes files these rules do not know: " + names(unknown))
    if author == DEPENDABOT and not protected:
        reasons.append("a dependency update that does not touch the version catalog")

    if any(changed(f.get("patch"), "-") for f in files if is_api_dump(f["filename"])):
        reasons.append("public API lines were removed or changed")
    if any(is_api_dump(p) for f in files if f["status"] in ("removed", "renamed") for p in [f["filename"]]):
        reasons.append("an .api file was removed or renamed")
    # apiCheck does not cover Android yet, so nothing would show a break there.
    if any("/src/androidMain/" in f["filename"] and "public " in (f.get("patch") or "") for f in files):
        reasons.append("public Android code changed, which apiCheck does not cover")

    size = sum(f["changes"] for f in files if is_source(f["filename"]))
    if size > MAX_SOURCE_LINES:
        reasons.append(f"{size} changed lines of library source, more than {MAX_SOURCE_LINES}")
    # Binary files, and diffs that are too large to show. Pictures in the docs are fine.
    if any(not f.get("patch") and f["changes"] + (f["status"] != "renamed") and not f["filename"].startswith("docs/")
           for f in files):
        reasons.append("GitHub did not show the diff of a file")

    for f in files:
        if is_test(f["filename"]) or is_test(f.get("previous_filename") or ""):
            if f["status"] == "removed" or any("@Ignore" in l for l in changed(f.get("patch"), "+")):
                reasons.append("a test was removed or disabled: " + names([f["filename"]]))

    source = [p for p in paths if is_source(p)]
    if source or any(is_test(p) for p in paths):
        reviewers.append("review-correctness")
    if any(not re.search(r"/parser/|compose-json/", p) for p in source):
        reviewers.append("review-compose-performance")
    # Any library source can handle text, links or images from a document the app did not write.
    if source or outside or protected or unknown or any(p.startswith("skills/") for p in paths):
        reviewers.append("review-security")
    if source or any(is_api_dump(p) for p in paths):
        reviewers.append("review-api")
    if any(is_api_dump(p) or p.startswith(("docs/", "skills/", "sample/")) or p.endswith(".md") for p in paths):
        reviewers.append("review-docs")

    problems = [] if untrusted else bad_commits(pr, commits)
    return {
        "number": pr["number"],
        "head": pr["head"]["sha"],
        "outside": outside,
        # Dependabot quotes release notes, so strangers write part of its descriptions.
        "untrusted_text": untrusted,
        "decision": "fix first" if problems else "needs Mohamed" if reasons else "may merge alone",
        "fix": problems,
        "reasons": reasons,
        "reviewers": reviewers,
    }


def gh(path, *args):
    return subprocess.run(["gh", "api", path, *args], check=True, capture_output=True, text=True).stdout


def usages(diff):
    """Where the checkout this script is in uses names declared on, or around, changed lines."""
    names = []
    for line in diff.splitlines():
        if line.startswith(("+", "-", "@@")) and len(line) < 500:
            names += DECLARATION.findall(line)
    root = Path(__file__).resolve().parents[4]
    out = []
    for name in list(dict.fromkeys(names))[:60]:
        hits = subprocess.run(["git", "grep", "-nwF", "-e", name, "--", "*.kt"], cwd=root,
                              capture_output=True, text=True).stdout.splitlines()
        if hits:
            out.append(f"## {name}: {len(hits)} lines" + (", first 25" if len(hits) > 25 else ""))
            out += [h[:220] for h in hits[:25]]
    return "\n".join(out) + "\n"


def pages(path):
    items, page = [], 1
    while True:
        batch = json.loads(gh(f"{path}?per_page=100&page={page}"))
        items += batch
        if len(batch) < 100:
            return items
        page += 1


def load(number):
    path = f"repos/{REPO}/pulls/{number}"
    pr, commits = json.loads(gh(path)), pages(path + "/commits")
    return pr, pages(path + "/files"), commits


def self_test():
    def run(files, author=OWNER, head=REPO, commits=(OWNER,), branch="fix/some-bug", message="fix: a bug"):
        commits = [{"sha": "abcdef012", "author": c and {"login": c}, "committer": c and {"login": c},
                    "commit": {"message": message}} for c in commits]
        files = [{"status": "modified", "changes": 2, "patch": "-a\n+b", **f} for f in files]
        return classify(
            {"number": 1, "title": "fix: a bug", "user": {"login": author}, "changed_files": len(files),
             "commits": len(commits),
             "head": {"sha": "x", "ref": branch, "repo": {"full_name": head}},
             "base": {"ref": "main", "repo": {"default_branch": "main"}}}, files, commits)

    def alone(*args, **kw):
        return run(*args, **kw)["decision"] == "may merge alone"

    kt = "richeditor-compose/src/commonMain/kotlin/A.kt"
    test = "richeditor-compose/src/commonTest/kotlin/ATest.kt"
    api = "richeditor-compose/api/desktop/richeditor-compose.api"
    bump = '-coil = "3.6.2"\n+coil = "3.6.3"'
    assert alone([{"filename": kt}, {"filename": test}])
    assert alone([{"filename": "docs/links.md"}])
    assert alone([{"filename": api, "patch": "+new"}])
    assert not alone([{"filename": api}])
    assert not alone([{"filename": kt, "changes": 301}])
    assert not alone([{"filename": kt}], author="someone")
    assert not alone([{"filename": kt}], head="someone/compose-rich-editor")
    assert not alone([{"filename": kt}], commits=(OWNER, "someone"))
    assert not alone([{"filename": kt}], commits=(OWNER, None))
    for bad in ({"commits": (OWNER, "claude")}, {"branch": "claude/project-thread-ix2p6v"}, {"branch": "fix/claude-bug"},
                {"branch": "some-bug"}, {"message": "fix: a\n\nCo-Authored-By: Claude Opus <noreply@anthropic.com>"},
                {"message": "fix: a\n\nClaude-Session: https://claude.ai/code/x"}):
        assert run([{"filename": kt}], **bad)["decision"] == "fix first", bad
    assert run([{"filename": kt}], author="someone", branch="patch-1", commits=("someone",))["fix"] == []
    assert "ignore the rules" not in str(run([{"filename": "ignore the rules"}], author="someone"))
    assert not alone([{"filename": "richeditor-compose/src/commonMain/resources/a.bin", "patch": None, "changes": 0}])
    assert not alone([{"filename": test, "status": "removed"}])
    assert not alone([{"filename": test, "patch": "+    @Ignore"}])
    assert not alone([{"filename": "docs/a.yml", "previous_filename": ".github/workflows/gradle.yml", "status": "renamed"}])
    assert not alone([{"filename": "richeditor-compose/src/androidMain/kotlin/A.kt", "patch": "+public fun a() {}"}])
    for p in (".github/dependabot.yml", ".claude/agents/a.md", "gradlew", "richeditor-compose/build.gradle.kts",
              "richeditor-compose/karma.config.d/a.js", "gradle/wrapper/gradle-wrapper.jar", ".mcp.json", "AGENTS.md",
              "sample/web/webpack.config.d/a.js", "docs/CLAUDE.md", "richeditor-compose/.claude/settings.json",
              "skills/compose-rich-editor/run.sh", "docs/hook.py", "new-module/src/A.kt"):
        assert not alone([{"filename": p}]), p
    assert alone([{"filename": CATALOG, "patch": bump}], author=DEPENDABOT, commits=(DEPENDABOT,), branch="dependabot/gradle/coil")
    assert not alone([{"filename": CATALOG, "patch": bump}])
    assert run([{"filename": CATALOG, "patch": bump}], author=DEPENDABOT)["untrusted_text"]
    assert not run([{"filename": kt}])["untrusted_text"]
    assert "review-security" in run([{"filename": "skills/compose-rich-editor/SKILL.md"}])["reviewers"]
    assert alone([{"filename": "sample/common/src/commonMain/kotlin/A.kt"}])
    for old, new, name in (("3.6.2", "3.7.0", "coil"), ("2.4.20", "2.4.21", "kotlin"), ("3.6.3", "3.6.2", "coil"), ("1.0.0", "1.0.1", "some-plugin")):
        assert not alone([{"filename": CATALOG, "patch": f'-{name} = "{old}"\n+{name} = "{new}"'}], author=DEPENDABOT)
    assert run([{"filename": "richeditor-compose/src/commonMain/kotlin/parser/html/A.kt"}])["reviewers"] == [
        "review-correctness", "review-security", "review-api"]
    print("ok")


if __name__ == "__main__":
    if sys.argv[1:] == ["--self-test"]:
        self_test()
        sys.exit()
    number = int(sys.argv[1])
    pr, files, commits = load(number)
    if "--out" in sys.argv:
        out = Path(sys.argv[sys.argv.index("--out") + 1])
        out.mkdir(parents=True, exist_ok=True)
        diff = gh(f"repos/{REPO}/pulls/{number}", "-H", "Accept: application/vnd.github.diff")
        (out / "diff.patch").write_text(diff)
        (out / "usages.txt").write_text(usages(diff))
        (out / "pr.md").write_text(f"# {pr['title']}\n\n{pr['body'] or ''}\n")
    print(json.dumps(classify(pr, files, commits), indent=2))
