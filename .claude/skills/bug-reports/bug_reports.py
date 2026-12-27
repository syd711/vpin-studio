"""Reads the bug reports of VPin Studio from the VPin Mania server, see SKILL.md.

  bug_reports.py list [status]             reports with this status (default: new, "all" for every status)
  bug_reports.py fetch <id>...             downloads and extracts the files of the reports
  bug_reports.py errors <id>...            groups the errors of fetched reports by stack trace
  bug_reports.py update <id> <status> [notes file]

Key: environment variable VPIN_BUG_REPORTS_KEY or the file ~/.vpin-bug-reports/key.txt.
The reports contain private data: they are stored in ~/.vpin-bug-reports, never in the (public) repository.
"""
import datetime
import json
import os
import re
import shutil
import sys
import urllib.error
import urllib.request
import zipfile
from pathlib import Path

HOST = os.environ.get("VPIN_BUG_REPORTS_URL", "https://www.vpin-mania.net")
FOLDER = Path(os.environ.get("VPIN_BUG_REPORTS_DIR", Path.home() / ".vpin-bug-reports"))
RETENTION_DAYS = 60  # promised in the report dialog, also applies to the local copies
MAX_EXTRACTED = 500 * 1024 * 1024
STATUS = ["new", "analyzed", "question", "confirmed", "fixed", "rejected"]
SAFE_NAME = re.compile(r"(?:[A-Za-z0-9][\w.-]*/)*[A-Za-z0-9][\w.-]*\.(?:log|json|txt)", re.ASCII)
LOG_LINE = re.compile(r"(\d\d-\d\d \d\d:\d\d:\d\d)\.\d{3} (\w+)\s+\[(.*?)\] ?(\S+) - (.*)")


class NoRedirect(urllib.request.HTTPRedirectHandler):
    """The key must not be sent to another host."""

    def redirect_request(self, *args):
        return None


def fail(message):
    sys.exit("ERROR: " + message)


def clean(text):
    """Reports are written by strangers: no control characters in the terminal."""
    return re.sub(r"[\x00-\x08\x0b-\x1f\x7f-\x9f\u202a-\u202e\u2066-\u2069]", "", str(text))


def get_key():
    key = os.environ.get("VPIN_BUG_REPORTS_KEY", "").strip()
    file = FOLDER / "key.txt"
    if not key and file.is_file():
        key = file.read_text(encoding="utf-8-sig").strip()
    if not key:
        fail(f"No key. Save the BUG_REPORTS_KEY of the live .env in {file} (outside of the repository).")
    return key


def request(path, method="GET", body=None):
    data = json.dumps(body).encode() if body is not None else None
    headers = {"VPin-Report-Key": get_key(), "Content-Type": "application/json"}
    try:
        with urllib.request.build_opener(NoRedirect).open(
                urllib.request.Request(f"{HOST}/api/bugreports{path}", data, headers, method=method), timeout=60) as response:
            return response.read()
    except urllib.error.HTTPError as e:
        hint = " (wrong key?)" if e.code == 403 else ""
        fail(f"HTTP {e.code}{hint}: {clean(e.read(300).decode(errors='replace'))}")
    except urllib.error.URLError as e:
        fail(f"{HOST} can not be reached: {e.reason}")


def parse_id(value):
    match = re.fullmatch(r"(?:BR-)?(\d+)", value, re.IGNORECASE)
    if not match:
        fail(f"Invalid report id: {value}")
    return int(match.group(1))


def list_reports(status="new"):
    if status not in STATUS + ["all"]:
        fail(f"Invalid status, use one of {STATUS} or all")
    reports = json.loads(request("" if status == "all" else f"?status={status}"))
    print(f"{len(reports)} report(s) with status {status}")
    for r in reports:
        title = clean(r["title"]).replace("\n", " ")
        print(f"{r['number']}  {r['creationDate']}  {r['status']:<9}  {clean(r['studioVersion'])}  {clean(r['operatingSystem'])}  {title}")


def delete_expired():
    limit = datetime.datetime.now() - datetime.timedelta(days=RETENTION_DAYS)
    for folder in FOLDER.glob("BR-*"):
        file = folder / "report.json"
        if folder.is_dir() and file.is_file():
            created = json.loads(file.read_text(encoding="utf-8"))["creationDate"]
            if datetime.datetime.fromisoformat(created) < limit:
                shutil.rmtree(folder)
                print(f"Deleted expired {folder.name}")


def extract(zip_file, target):
    total = 0
    with zipfile.ZipFile(zip_file) as archive:
        for info in archive.infolist():
            if info.is_dir():
                continue
            if not SAFE_NAME.fullmatch(info.filename):
                print(f"Skipped unexpected file {clean(info.filename)!r}")
                continue
            file = target / info.filename
            file.parent.mkdir(parents=True, exist_ok=True)
            # the size of the zip entry can be forged, so the extracted bytes are counted
            with archive.open(info) as source, open(file, "wb") as out:
                while chunk := source.read(1024 * 1024):
                    total += len(chunk)
                    if total > MAX_EXTRACTED:
                        fail("The extracted files are too large, stopped.")
                    out.write(chunk)
            print(f"  {file.relative_to(target).as_posix()} ({file.stat().st_size} bytes)")


def fetch(report_id):
    report = json.loads(request(f"/{report_id}"))
    target = FOLDER / report["number"]
    files = target / "files"
    if files.exists():
        shutil.rmtree(files)
    files.mkdir(parents=True)
    (target / "report.json").write_text(json.dumps(report, indent=2, ensure_ascii=False), encoding="utf-8")
    zip_file = target / "files.zip"
    zip_file.write_bytes(request(f"/{report_id}/file"))
    print(f"{report['number']}: {target}")
    try:
        extract(zip_file, files)
    except zipfile.BadZipFile as e:
        print(f"The zip file is damaged: {e}")
    finally:
        zip_file.unlink()


def signature(logger, message, trace):
    """Same cause and same VPin Studio methods = same error, line numbers differ between versions."""
    causes = [line for line in trace if line and not line[0].isspace() and re.match(r"(?:Caused by: )?[\w.$]+(?:Exception|Error)\b", line)]
    frames = [m.group(1) for line in trace if (m := re.match(r"\s*at (?:[^/(]*/)?(de\.mephisto\.[\w.$<>]+)\(", line))]
    if causes:
        return re.match(r"(?:Caused by: )?([\w.$]+)", causes[-1]).group(1) + " @ " + (" < ".join(frames[:3]) or logger)
    return logger + ": " + re.sub(r"\"[^\"]*\"|'[^']*'|[A-Za-z]:\\\S+|\d+", "#", message)[:160]


def read_errors(file):
    """Yields (time, line number, signature, message) of every ERROR entry."""
    entry = None
    with open(file, encoding="utf-8", errors="replace") as lines:
        for number, line in enumerate(lines, 1):
            match = LOG_LINE.match(line)
            if match:
                if entry:
                    yield entry[0], entry[1], signature(entry[2], entry[3], entry[4]), entry[3]
                time, level, _, logger, message = match.groups()
                entry = (time, number, logger, message, []) if level == "ERROR" else None
            elif entry and len(entry[4]) < 400:
                entry[4].append(line.rstrip("\n"))
    if entry:
        yield entry[0], entry[1], signature(entry[2], entry[3], entry[4]), entry[3]


def errors(ids):
    groups = {}
    for report_id in ids:
        folder = FOLDER / f"BR-{report_id}" / "files"
        if not folder.is_dir():
            fail(f"BR-{report_id} has not been fetched")
        for file in sorted(folder.rglob("vpin-studio-*.log")):
            for time, line, sign, message in read_errors(file):
                group = groups.setdefault(sign, {"count": 0, "reports": set(), "message": message})
                group["count"] += 1
                group["reports"].add(f"BR-{report_id}")
                group["last"] = f"{time} BR-{report_id}/{file.relative_to(folder).as_posix()}:{line}"
    print(f"{len(groups)} different errors")
    for sign, group in sorted(groups.items(), key=lambda g: (-len(g[1]["reports"]), -g[1]["count"]))[:40]:
        print(f"\n{group['count']}x in {', '.join(sorted(group['reports']))}, last {group['last']}")
        print(f"  {clean(sign)}\n  {clean(group['message'])[:300]}")


def update(report_id, status, notes_file=None):
    if status not in STATUS:
        fail(f"Invalid status, use one of {STATUS}")
    body = {"status": status}
    if notes_file:
        body["notes"] = Path(notes_file).read_text(encoding="utf-8")
    report = json.loads(request(f"/{report_id}", "PUT", body))
    print(f"{report['number']}: {report['status']}, notes: {len(report['notes'] or '')} characters")


def main(args):
    sys.stdout.reconfigure(encoding="utf-8")
    command, rest = (args[0], args[1:]) if args else (None, [])
    if command == "list" and len(rest) <= 1:
        delete_expired()
        list_reports(*rest)
    elif command == "fetch" and rest:
        for value in rest:
            fetch(parse_id(value))
    elif command == "errors" and rest:
        errors([parse_id(value) for value in rest])
    elif command == "update" and 2 <= len(rest) <= 3:
        update(parse_id(rest[0]), *rest[1:])
    else:
        sys.exit(__doc__)


if __name__ == "__main__":
    main(sys.argv[1:])
