"""Creates the list of the PinMAME ROM sets that the ROM check of VPin Studio uses.

Usage: python build_romsets.py <checkout of github.com/vpinball/pinmame> [<listinfo.txt to compare with>]

The driver sources are run through the C preprocessor of Visual Studio, so all ROM macros are resolved like in PinMAME.
Output: vpin-studio-server/src/main/resources/pinmame/romsets.txt, one line per set:

    <set> <parent or -> [<file>=<crc32> ...]

Files without a known dump and optional ones are left out. Blanks in file names are written as "?".
"""
import glob
import os
import re
import shutil
import subprocess
import sys
import tempfile
from concurrent.futures import ThreadPoolExecutor

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "vpin-studio-server", "src", "main", "resources", "pinmame", "romsets.txt")
DEFINES = ["INLINE=static __inline", "PINMAME=1", "LSB_FIRST=1", "PI=3.1415926535", "NDEBUG", "WIN32", "_WIN32", "_CRT_SECURE_NO_WARNINGS",
           "VPINMAME", "PROC_SUPPORT=0", "strcasecmp=_stricmp"]
MACROS = re.compile(r"ROM_?START|ROM_?END|ROM_LOAD|\bGAMEX?\b|\bCORE_|GAMEDEF|CLONEDEF|DRIVER")

STRING = r'(?:"(?:[^"\\]|\\.)*"\s*)+'
MODULE = re.compile(r"static\s+const\s+struct\s+RomModule\s+rom_(\w+)\s*\[\]\s*=\s*\{(.*?)\}\s*;", re.S)
ROM = re.compile(r"\{\s*(" + STRING + r")\s*,([^{}]*?),\s*(" + STRING + r")\s*\}", re.S)
DRIVER = re.compile(r"const\s+struct\s+GameDriver\s+driver_(\w+)\s*=\s*\{(.*?)\}\s*;", re.S)
CLONE = re.compile(r"&\s*driver_(\w+)")
ROMREF = re.compile(r"\brom_(\w+)")
LISTED = re.compile(r"extern\s+struct\s+GameDriver\s+driver_(\w+)\s*;")


def environment():
    roots = [os.environ.get("ProgramFiles", ""), os.environ.get("ProgramFiles(x86)", "")]
    bats = [b for r in roots for b in glob.glob(os.path.join(r, "Microsoft Visual Studio", "*", "*", "VC", "Auxiliary", "Build", "vcvars64.bat"))]
    if not bats:
        sys.exit("The C++ build tools of Visual Studio are required.")
    bat = bats[0]
    out = subprocess.run(f'"{bat}" >nul && set', shell=True, capture_output=True, text=True).stdout
    return dict(line.split("=", 1) for line in out.splitlines() if "=" in line)


def text(literal):
    return "".join(re.findall(r'"((?:[^"\\]|\\.)*)"', literal))


def main():
    root = os.path.abspath(sys.argv[1])
    src = os.path.join(root, "src")
    env = environment()
    cl = next(os.path.join(p, "cl.exe") for p in env.get("PATH", env.get("Path", "")).split(";") if os.path.isfile(os.path.join(p, "cl.exe")))
    includes = [src, os.path.join(src, "wpc"), os.path.join(src, "windows"), os.path.join(src, "libpinmame"), os.path.join(root, "ext")]
    files = []
    for folder, _, names in os.walk(os.path.join(src, "wpc")):
        for name in names:
            path = os.path.join(folder, name)
            if name.endswith(".c"):
                with open(path, encoding="latin-1") as f:
                    if MACROS.search(f.read()):
                        files.append(path)

    # the system headers are not needed for the macros, missing ones (no Windows SDK) are replaced by empty files
    stubs = tempfile.mkdtemp()

    def preprocess(path):
        cmd = [cl, "/nologo", "/EP", "/TC"] + ["/I" + i for i in includes + [os.path.dirname(path), stubs]] + ["/D" + d for d in DEFINES] + [path]
        for _ in range(60):
            result = subprocess.run(cmd, capture_output=True, env=env, cwd=stubs)
            error = result.stderr.decode("latin-1").strip()
            missing = re.search(r'C1083.*"([^"]+\.h)"', error)
            if result.returncode == 0 or not missing:
                break
            stub = os.path.join(stubs, missing[1])
            os.makedirs(os.path.dirname(stub), exist_ok=True)
            open(stub, "a").close()
            missing_headers.add(missing[1])
        if result.returncode != 0:
            print("FAILED", os.path.relpath(path, root), error[-300:])
        return result.stdout.decode("latin-1")

    missing_headers = set()
    modules, drivers, listed = {}, {}, set()
    with ThreadPoolExecutor(8) as pool:
        for path, code in zip(files, pool.map(preprocess, files)):
            for m in MODULE.finditer(code):
                roms = []
                for r in ROM.finditer(m[2]):
                    crc = re.search(r"c:([0-9a-fA-F]+)#", text(r[3]).replace(" ", ""))
                    # ROM_OPTIONAL is resolved to a number
                    flags = r[2].split(",", 2)[2] if r[2].count(",") >= 2 else ""
                    if crc and "0x00000800" not in flags:
                        roms.append((text(r[1]).lower(), crc[1].lower().zfill(8)))
                modules[(path, m[1])] = roms
            for m in DRIVER.finditer(code):
                clone = CLONE.search(m[2])
                rom = ROMREF.findall(m[2])
                drivers[m[1]] = (clone[1] if clone and clone[1] != "0" else None, (path, rom[-1]) if rom else None)
            if os.path.basename(path) == "driver.c":
                listed.update(LISTED.findall(code))

    shutil.rmtree(stubs)
    print("empty headers:", " ".join(sorted(missing_headers)))

    lines = []
    sets = {}
    for name in sorted(listed):
        if name not in drivers:
            print("no definition of", name)
            continue
        parent, module = drivers[name]
        roms = sorted(set(modules.get(module, [])))
        sets[name] = (parent, roms)
    # base sets that are no games themselves, e.g. gts80s
    todo = [p for p, _ in sets.values() if p]
    while todo:
        name = todo.pop()
        if name not in sets and name in drivers:
            parent, module = drivers[name]
            sets[name] = (parent, sorted(set(modules.get(module, []))))
            if parent:
                todo.append(parent)
    for name in sorted(sets):
        parent, roms = sets[name]
        lines.append(" ".join([name, parent or "-"] + [f"{n.replace(' ', '?')}={c}" for n, c in roms]))

    head = subprocess.run(["git", "-C", root, "log", "-1", "--format=%h %cs"], capture_output=True, text=True).stdout.strip()
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w", encoding="utf-8", newline="\n") as f:
        f.write(f"# ROM sets of PinMAME {head}: set, parent, file=crc32 ... Created by vpin-tools/romsets/build_romsets.py\n")
        f.write("\n".join(lines) + "\n")
    print(len(files), "files,", len(sets), "sets,", sum(len(r) for _, r in sets.values()), "ROM files,", sum(1 for _, r in sets.values() if not r), "without files")

    if len(sys.argv) > 2:
        compare(sets, sys.argv[2])


def compare(sets, listinfo):
    """Compares with the output of "PinMAME.exe -listinfo" of any version."""
    old = {}
    with open(listinfo, encoding="latin-1") as f:
        for game in re.split(r"\n(?:game|resource) \(", "\n" + f.read())[1:]:
            name = re.search(r"\n\tname (\S+)", game)[1]
            parent = re.search(r"\n\tromof (\S+)", game)
            roms = {m[1] for m in re.finditer(r"\n\trom \(.*? crc ([0-9a-f]{8}) ", game) if "nodump" not in m[0]}
            old[name] = (parent[1] if parent else None, roms)
    both = old.keys() & sets.keys()
    print("listinfo:", len(old), "sets,", len(both), "in both, only there:", sorted(old.keys() - sets.keys())[:20])
    parents = [n for n in both if old[n][0] != sets[n][0]]
    roms = [n for n in both if old[n][1] != {c for _, c in sets[n][1]}]
    print("other parent:", len(parents), parents[:10], "other files:", len(roms), roms[:20])


if __name__ == "__main__":
    main()
