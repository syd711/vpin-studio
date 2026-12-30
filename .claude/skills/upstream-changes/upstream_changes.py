"""Collects the changes of Visual Pinball X that can affect VPin Studio, see SKILL.md.

  upstream_changes.py prepare <vpinball clone> [head] [base] [--source]
        writes the changes between two release tags (or other refs) to ~/.vpin-upstream. Default: the newest 10.9+ release tag
        and the one before it. --source also exports the sources of both, for a Claude without a shell.

Only for the workflow upstream-changes.yml:

  upstream_changes.py select <releases.json> <branches.txt> <issues.txt> [tag]
        prints "<tag> <base>" of the release to review, nothing if there is none
  upstream_changes.py result <tag> <claude json> <patch> <out folder>
        writes title.txt and body.md of the pull request
"""
import io
import json
import os
import re
import shutil
import subprocess
import sys
import tarfile
import urllib.error
import urllib.request
from pathlib import Path

FOLDER = Path.home() / ".vpin-upstream"
WATCHLIST = json.loads((Path(__file__).resolve().parent / "watchlist.json").read_text(encoding="utf-8"))
TAG = re.compile(r"v(\d+)\.(\d+)\.(\d+)-(\d+)-[0-9a-f]+", re.ASCII)
MIN_VERSION = (10, 9, 0)
BRANCH_PREFIX = "upstream/vpx-"
ISSUE_PREFIX = "VPX change review failed: "
# folders Claude can read besides the diffs
SOURCE_PATHS = ["docs", "plugins", "src"]
SOURCE_FILE = re.compile(r".+\.(?:cpp|h|inl|c|idl|md|txt|vbs|cfg|yaml|ini|sh)", re.IGNORECASE)
# platforms/config.sh pins the commits of the bundled libraries
DEPENDENCIES = {
    "PINMAME_SHA": ("vpinball/pinmame", ["release/whatsnew.txt"]),
    "LIBDOF_SHA": ("vpinball/libdof", []),
    "LIBDMDUTIL_SHA": ("vpinball/libdmdutil", []),
    "LIBALTSOUND_SHA": ("vpinball/libaltsound", []),
    "LIBSERUM_SHA": ("PPUC/libserum", []),
    "LIBPUPDMD_SHA": ("PPUC/libpupdmd", []),
    "LIBVNI_SHA": ("PPUC/libvni", []),
}


def fail(message):
    sys.exit("ERROR: " + message)


def clean(text):
    """Commit messages and sources are written by strangers: no control characters."""
    return re.sub(r"[\x00-\x08\x0b-\x1f\x7f-\x9f\u202a-\u202e\u2066-\u2069]", "", str(text))


def version_key(tag):
    match = TAG.fullmatch(tag)
    return tuple(map(int, match.groups())) if match else None


def is_supported(tag):
    key = version_key(tag)
    return key is not None and key[:3] >= MIN_VERSION


# ---------------------------------------------------------------- select

def select(releases_file, branches_file, issues_file, wanted=""):
    releases = json.loads(Path(releases_file).read_text(encoding="utf-8"))
    tags = sorted({r["tag_name"] for r in releases if not r.get("draft") and is_supported(r["tag_name"])}, key=version_key)
    branches = Path(branches_file).read_text(encoding="utf-8").splitlines()
    reviewed = {b.removeprefix(BRANCH_PREFIX) for b in branches if b.startswith(BRANCH_PREFIX)}
    failed = {t.removeprefix(ISSUE_PREFIX) for t in Path(issues_file).read_text(encoding="utf-8").splitlines()}
    if wanted:
        if wanted not in tags:
            fail("No release tag of VPX 10.9 or newer")
        tag = wanted
    else:
        # only the newest one: its review includes the releases before it that have none
        if not tags or tags[-1] in reviewed or tags[-1] in failed:
            return
        tag = tags[-1]
    older = [t for t in tags if version_key(t) < version_key(tag)]
    if not older:
        fail("There is no older release to compare with")
    print(tag, next((t for t in reversed(older) if t in reviewed), older[-1]))


# ---------------------------------------------------------------- prepare

def git(repo, *args, binary=False):
    result = subprocess.run(["git", "-C", str(repo), *args], capture_output=True)
    if result.returncode != 0:
        fail(f"git {args[0]}: {clean(result.stderr.decode(errors='replace')).strip()}")
    return result.stdout if binary else result.stdout.decode("utf-8", errors="replace")


def commit_of(repo, ref):
    return git(repo, "rev-parse", "--verify", "--end-of-options", ref + "^{commit}").strip()


def write(name, text):
    file = FOLDER / name
    file.parent.mkdir(parents=True, exist_ok=True)
    file.write_text(text, encoding="utf-8", newline="\n")


def pinned(repo, commit):
    text = git(repo, "show", f"{commit}:platforms/config.sh")
    return dict(re.findall(r"^(\w+_SHA)=([0-9a-f]{40})\s*$", text, re.MULTILINE))


def compare(repository, base, head):
    headers = {"Accept": "application/vnd.github+json"}
    if os.environ.get("GH_TOKEN"):
        headers["Authorization"] = "Bearer " + os.environ["GH_TOKEN"]
    url = f"https://api.github.com/repos/{repository}/compare/{base}...{head}"
    with urllib.request.urlopen(urllib.request.Request(url, headers=headers), timeout=60) as response:
        return json.loads(response.read())


def dependencies(repo, base, head):
    before, after = pinned(repo, base), pinned(repo, head)
    lines = []
    for key, (repository, details) in DEPENDENCIES.items():
        old, new = before.get(key), after.get(key)
        if old == new:
            continue
        lines += [f"## {repository}: {old} -> {new}", ""]
        if not old or not new:
            continue
        try:
            data = compare(repository, old, new)
        except (urllib.error.URLError, TimeoutError) as e:
            lines += [f"The commits could not be read: {clean(e)}", ""]
            continue
        commits, files = data.get("commits", []), data.get("files", [])
        lines += [f"{data.get('total_commits')} commits, {len(commits)} listed (oldest first):", ""]
        lines += [f"- {c['sha'][:9]} {clean(c['commit']['message'].splitlines()[0]) if c['commit']['message'] else ''}" for c in commits]
        lines += ["", "Changed files" + (" (first 300)" if len(files) >= 300 else "") + ":", ""]
        lines += [f"- {clean(f['filename'])} (+{f['additions']} -{f['deletions']})" for f in files]
        for f in files:
            if f["filename"] in details:
                lines += ["", f"Changes of {f['filename']}:", "", clean(f.get("patch", ""))]
        lines.append("")
    return "\n".join(lines) or "No bundled library changed."


def export_sources(repo, commit, target):
    data = git(repo, "archive", "--format=tar", commit, "--", *SOURCE_PATHS, binary=True)
    with tarfile.open(fileobj=io.BytesIO(data)) as archive:
        members = [m for m in archive.getmembers() if m.isfile() and SOURCE_FILE.fullmatch(m.name)]
        archive.extractall(target, members=members, filter="data")


def prepare(*args):
    source = "--source" in args
    args = [a for a in args if a != "--source"]
    repo = Path(args[0])
    tags = sorted((t for t in git(repo, "tag").split() if is_supported(t)), key=version_key)
    head_ref = args[1] if len(args) > 1 else tags[-1] if tags else fail("No release tags, run git fetch --tags")
    if len(args) > 2:
        base_ref = args[2]
    else:
        older = [t for t in tags if head_ref not in tags or version_key(t) < version_key(head_ref)]
        base_ref = older[-1] if older else fail("There is no older release tag, pass the base")
    head, base = commit_of(repo, head_ref), commit_of(repo, base_ref)

    shutil.rmtree(FOLDER, ignore_errors=True)
    write("commits.log", clean(git(repo, "log", "--no-merges", "--stat=160", "--format=%n=== %h %cs %an%n%B", f"{base}..{head}")))

    overview = [f"# Visual Pinball X {base_ref} -> {head_ref}", "",
                f"Commits: {base[:9]} -> {head[:9]}, {git(repo, 'rev-list', '--count', '--no-merges', f'{base}..{head}').strip()} without merges", "",
                "| Area | Diff | Lines | Studio code |", "|---|---|---|---|"]
    watched = []
    for entry in WATCHLIST:
        paths = entry["paths"]
        watched += paths
        if missing := [p for p in paths if not git(repo, "ls-tree", "--name-only", head, "--", p.rstrip("/")).strip()]:
            overview.append(f"| {entry['area']} | **missing in {head_ref}, moved?** | | {', '.join(missing)} |")
        diff = git(repo, "diff", "--no-ext-diff", "--no-color", base, head, "--", *paths)
        if diff:
            write(f"diffs/{entry['area']}.diff", clean(diff))
            overview.append(f"| {entry['area']} | diffs/{entry['area']}.diff | {len(diff.splitlines())} | {entry['studio']} |")
    unchanged = [e["area"] for e in WATCHLIST if not (FOLDER / f"diffs/{e['area']}.diff").exists()]
    overview += ["", "Areas without changes: " + (", ".join(unchanged) or "none")]
    write("overview.md", "\n".join(overview) + "\n")

    others = git(repo, "diff", "--no-ext-diff", "--no-color", "--stat=200,160", base, head, "--", ".", *(f":(exclude){p.rstrip('/')}" for p in watched))
    write("other-files.txt", clean(others))
    write("dependencies.md", dependencies(repo, base, head) + "\n")
    if source:
        export_sources(repo, head, FOLDER / "source/new")
        export_sources(repo, base, FOLDER / "source/old")
    print("\n".join(overview))
    print(f"\nWritten to {FOLDER}")


# ---------------------------------------------------------------- result

def publishable(text):
    text = clean(text)
    # "fix #12" of a VPX commit would close an issue of the Studio, and links would show up in the issues of VPX
    text = re.sub(r"#(?=\d)", "#\u200b", text)
    text = re.sub(r"(?<![\w.])(?:www\.)?github\.com(?=/[\w.-]+/[\w.-]+/(?:issues|pull|discussions)/)", "redirect.github.com", text, flags=re.IGNORECASE)
    # no notifications of GitHub users, no remote images
    text = re.sub(r"@(?=\w)", "@\u200b", text)
    return re.sub(r"!\[|<img\b", "[", text, flags=re.IGNORECASE)


def result(tag, claude_file, patch_file, out):
    answer = json.loads(Path(claude_file).read_text(encoding="utf-8"))
    data = answer.get("structured_output")
    if answer.get("is_error") or not isinstance(data, dict):
        fail(f"No result of the review ({clean(answer.get('subtype'))}, {answer.get('num_turns')} turns)")
    if data["impact"] not in ("critical", "relevant", "none"):
        fail("Invalid impact")
    major, minor, revision, build = version_key(tag)
    title = " ".join(publishable(data["title"]).split())[:120]
    out = Path(out)
    (out / "title.txt").write_text(f"VPX {major}.{minor}.{revision} build {build}: {title}", encoding="utf-8")
    (out / "body.md").write_text(publishable(data["body"])[:50000], encoding="utf-8")
    (out / "impact.txt").write_text(data["impact"], encoding="utf-8")
    has_fix = bool(Path(patch_file).read_bytes().strip())
    print(f"Impact {data['impact']}, {'with' if has_fix else 'without'} a fix, {answer.get('num_turns')} turns")


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    commands = {"select": select, "prepare": prepare, "result": result}
    if len(sys.argv) < 3 or sys.argv[1] not in commands:
        sys.exit(__doc__)
    commands[sys.argv[1]](*sys.argv[2:])
