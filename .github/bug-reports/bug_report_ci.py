"""Steps of the workflow bug-reports.yml that are not done by Claude.

  bug_report_ci.py select <handled file> [id]        prints the id of the report to analyze, nothing if there is none
  bug_report_ci.py version <id>                      prints the reported version if it can be a release tag
  bug_report_ci.py result <id> <claude json> <patch> <out folder>
                                                     writes title.txt, body.md and status.txt of the pull request
  bug_report_ci.py check-paths                       checks the staged files of the fix

The repository, its workflow logs and artifacts are public: never print anything of a report here.
"""
import json
import re
import subprocess
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / ".claude/skills/bug-reports"))
import bug_reports  # noqa: E402

RESULT_STATUS = ["confirmed", "fixed", "question", "analyzed", "rejected"]
# no workflows, skills, scripts, build files or bundled binaries
ALLOWED_PATH = re.compile(r"(?:vpin-[a-z-]+|vps-bot)/src/.+\.(?:java|fxml|css|properties|json|html|md|txt|xml)")
EMAIL = re.compile(r"[\w.+-]+@[\w-]+(?:\.[\w-]+)+")
USER_FOLDER = re.compile(r"((?:\b[A-Za-z]:)?[\\/]+(?:Users|home)[\\/]+)[^\\/\s\"'`<>|]+", re.IGNORECASE)
REMOVED = "[removed]"
MIN_VERBATIM = 40


def select(handled_file, value=""):
    if value:
        print(bug_reports.parse_id(value))
        return
    handled = {int(i) for i in re.findall(r"\bBR-(\d+)\b", Path(handled_file).read_text(encoding="utf-8"))}
    ids = [r["id"] for r in json.loads(bug_reports.request("?status=new")) if r["id"] not in handled]
    if ids:
        print(min(ids))


def read_report(report_id):
    file = bug_reports.FOLDER / f"BR-{int(report_id)}" / "report.json"
    return json.loads(file.read_text(encoding="utf-8"))


def version(report_id):
    report = read_report(report_id)
    # written by a stranger and used as a git ref
    value = report.get("serverVersion") or report.get("studioVersion") or ""
    if re.fullmatch(r"\d{1,3}\.\d{1,3}\.\d{1,3}", value, re.ASCII):
        print(value)


def private_texts(report):
    """The contact and longer texts of the reporter, they must not be copied into the public pull request."""
    texts = [line.strip() for field in ("description", "steps") for line in (report.get(field) or "").splitlines()]
    texts = [t for t in texts if len(t) >= MIN_VERBATIM]
    contact = (report.get("contact") or "").strip()
    if len(contact) >= 3:
        texts.append(contact)
    return texts


def contains(text, private):
    return re.compile(r"(?<!\w)" + r"\s+".join(map(re.escape, private.split())) + r"(?!\w)", re.IGNORECASE).search(text)


def redact(text, report):
    for private in private_texts(report):
        while match := contains(text, private):
            text = text[:match.start()] + REMOVED + text[match.end():]
    text = EMAIL.sub(REMOVED, text)
    text = USER_FOLDER.sub(lambda m: m.group(1) + "…", text)
    text = bug_reports.clean(text)
    # no notifications of GitHub users, no remote images
    text = re.sub(r"@(?=\w)", "@\u200b", text)
    return re.sub(r"!\[|<img\b", "[", text, flags=re.IGNORECASE)


def result(report_id, claude_file, patch_file, out):
    answer = json.loads(Path(claude_file).read_text(encoding="utf-8"))
    data = answer.get("structured_output")
    if answer.get("is_error") or not isinstance(data, dict):
        sys.exit(f"ERROR: No result of the analysis ({bug_reports.clean(answer.get('subtype'))}, {answer.get('num_turns')} turns)")
    if data["status"] not in RESULT_STATUS:
        sys.exit("ERROR: Invalid status")

    report = read_report(report_id)
    patch = Path(patch_file).read_text(encoding="utf-8", errors="replace")
    added = "\n".join(line[1:] for line in patch.splitlines() if line.startswith("+") and not line.startswith("+++"))
    if any(contains(added, private) for private in private_texts(report)):
        sys.exit("ERROR: The fix contains texts of the report")

    title = " ".join(redact(data["title"], report).split())[:120]
    out = Path(out)
    (out / "title.txt").write_text(f"BR-{int(report_id)}: {title}", encoding="utf-8")
    (out / "body.md").write_text(redact(data["body"], report)[:50000], encoding="utf-8")
    (out / "status.txt").write_text(data["status"], encoding="utf-8")
    print(f"Status {data['status']}, {'with' if patch.strip() else 'without'} a fix, {answer.get('num_turns')} turns")


def check_paths():
    raw = subprocess.run(["git", "diff", "--cached", "--raw", "--no-renames", "-z"], check=True, capture_output=True).stdout.decode()
    parts = raw.split("\0")[:-1]
    for info, path in zip(parts[::2], parts[1::2]):
        mode = info.split()[1]
        if mode not in ("100644", "100755", "000000") or not ALLOWED_PATH.fullmatch(path) or ".." in path.split("/"):
            sys.exit(f"ERROR: The fix must not change {bug_reports.clean(path)!r}")
    print(f"{len(parts) // 2} file(s) changed")


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    {"select": select, "version": version, "result": result, "check-paths": check_paths}[sys.argv[1]](*sys.argv[2:])
