#!/usr/bin/env python3
"""Updates the bundled list of the ROM sets VPMU creates (VpmuRomSets) from a VPMU release.

    python update_romsets.py [tag] [--source <vpmu checkout>] [--check]

Without a tag the latest release is used, with --source the files of a local checkout. --check only reports the new sets and exits
with 1 if there are any. The workflow vpmu-romsets.yml runs this for every release.

Sources: the README (machines, files, keys, downloads) and src/vpmu-app/rombuild/sets_data.cpp (the SPIKE 1 sets for PinMAME and the
clones that are played from the file of another set). Sets that are not listed anymore are kept, as are the key and download flags
of sets without an entry in the README. VpmuReadme.java reads the README the same way, keep both in sync.
"""
import argparse
import json
import os
import re
import sys
import urllib.request

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..")
OUT = os.path.join(ROOT, "vpin-studio-rest-client", "src", "main", "resources", "de", "mephisto", "vpin", "restclient", "vpmu", "romsets.txt")
REPOSITORY = "VPMUnleashed/vpmu"
README = "README.md"
SETS_DATA = "src/vpmu-app/rombuild/sets_data.cpp"
SPIKE1 = "Stern SPIKE 1"


def get(url):
    headers = {"User-Agent": "vpmu-romsets"}
    token = os.environ.get("GITHUB_TOKEN")
    if token and url.startswith("https://api.github.com/"):
        headers["Authorization"] = "Bearer " + token
    with urllib.request.urlopen(urllib.request.Request(url, headers=headers), timeout=60) as response:
        return response.read().decode("utf-8")


def latest_tag():
    # the repository also has releases of the Python versions VPMU uses, so "latest" is not reliable
    releases = json.loads(get(f"https://api.github.com/repos/{REPOSITORY}/releases?per_page=50"))
    tags = [r["tag_name"] for r in releases if not r["draft"] and not r["prerelease"] and re.fullmatch(r"v\d+(\.\d+)*", r["tag_name"])]
    return max(tags, key=lambda t: [int(n) for n in t[1:].split(".")])


def parse_files(text, title):
    archive = re.search(r"unzip `([^`]+)` first", text)
    if archive:
        return [archive.group(1)]
    files = []
    for part in text.split("; "):
        version = re.fullmatch(r"for (?:\S+'s )?(\d[\d.]*) .*", part)
        if version and version.group(1) not in title:
            continue
        files += re.findall(r"`([^`]+)`", part)
    return files


def parse_readme(text):
    machines, requirements, system, table = [], [], None, False
    for line in (l.strip() for l in text.splitlines()):
        heading = re.fullmatch(r"### (.+)", line)
        machine = re.fullmatch(r"\| (.+) \| `([a-z0-9]+_[a-z0-9]+)` \|", line)
        if heading:
            system = heading.group(1)
        elif line.startswith("## "):
            system = None
        elif system and machine:
            machines.append((machine.group(2), system, machine.group(1)))
        elif line.startswith("| Game | The update you give |"):
            table = True
        elif table and line.startswith("|"):
            cells = line.split("|")
            if len(cells) == 6 and not cells[1].startswith("-"):
                requirements.append([c.strip() for c in cells[1:5]])
        else:
            table = False

    def find(title):
        found = [r for r in requirements if title.startswith(re.sub(r" Pinball\)$", "", r[0]))]
        return max(found, key=lambda r: len(r[0])) if found else None

    listed = {m[1] for m in machines if find(m[2])}
    sets = {}
    for name, system, title in machines:
        row = find(title)
        if row:
            _, update, key, download = row
            keys = 0 if key.lower().startswith("no") else 2 if "then" in key else 1
            size = re.search(r"(\d+) MB", download)
            flags = "K" * keys + ("" if download.startswith("nothing") else "D") + ("G" if "game folder" in update else "")
            sets[name] = [system, title, flags, ",".join(parse_files(update, title)), size.group(1) if size else "", ""]
        else:
            # None: unknown, the flags of the current list are kept
            sets[name] = [system, title, None if system in listed else "", "", "", ""]
    return sets


def parse_sets_data(text):
    spike1 = {}
    block = re.search(r"KnownSet spike1_sets\[\] = \{(.*?)\n\};", text, re.S)
    for name, title, key in re.findall(r'\{ "(\w+)", "[^"]*", "([^"]+)", (true|false),', block.group(1)):
        spike1[name] = [SPIKE1, title, "PK" if key == "true" else "P", "", "", ""]
    clones = {clone: parent for parent, clone in re.findall(r'\{ "(\w+)", "[^"]*", "[^"]*", \w+, \w+, "(\w+) \([^"]*"\s*\}', text)}
    return spike1, clones


def read_current():
    current = {}
    with open(OUT, encoding="utf-8") as f:
        for line in f:
            if line.strip() and not line.startswith("#"):
                name, *values = line.rstrip("\n").split("|")
                current[name] = (values + [""] * 6)[:6]
    return current


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("tag", nargs="?")
    parser.add_argument("--source")
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    if args.source:
        read = lambda path: open(os.path.join(args.source, path), encoding="utf-8").read()
        version = args.tag or "checkout"
    else:
        tag = version = args.tag or latest_tag()
        read = lambda path: get(f"https://raw.githubusercontent.com/{REPOSITORY}/{tag}/{path}")
    version = version.lstrip("v")

    current = read_current()
    readme = parse_readme(read(README))
    spike1, clones = parse_sets_data(read(SETS_DATA))
    if len(readme) < 100 or len(spike1) < 10:
        sys.exit(f"Only {len(readme)} + {len(spike1)} sets found, the format of the VPMU sources has changed.")
    sets = {**spike1, **readme}
    for name, values in sets.items():
        if values[2] is None:
            values[2] = current[name][2] if name in current else "KD"
        if name in clones:
            values[5] = clones[name]
    added = [name for name in sets if name not in current]
    for name, values in current.items():
        sets.setdefault(name, values)

    # the titles are foreign text: nothing that breaks the file format or mentions somebody in the pull request
    for values in sets.values():
        values[1] = re.sub(r"[|@`<>\r\n]", " ", values[1]).strip()
        values[3] = re.sub(r"[|\s]", "", values[3])

    for name in added:
        print(f"- `{name}`: {sets[name][1]} ({sets[name][0]})")
    if args.check:
        sys.exit(1 if added else 0)
    # a system stays together, sets that are not listed anymore are at its end
    systems = list(dict.fromkeys(values[0] for values in sets.values()))
    lines = [f"# The ROM sets VPMU (github.com/{REPOSITORY}) {version} creates, generated by vpin-tools/vpmu/update_romsets.py:",
             "# set|system|title|flags|files|download size in MB|set whose file it is played from",
             "# flags: P = played by PinMAME, not by the VPMU plugin, K = needs a key (KK: two), D = needs parts that are downloaded,",
             "# G = also needs the game folder of the machine"]
    lines += ["|".join([name] + values) for system in systems for name, values in sets.items() if values[0] == system]
    with open(OUT, "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(lines) + "\n")


if __name__ == "__main__":
    main()
