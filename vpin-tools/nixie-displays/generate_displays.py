"""
Generates the display data of the PinMAME games for the Nixie layouts of VPX 10.9:

    pip install pcpp
    python generate_displays.py <pinmame checkout> <repo>/vpin-studio-server/src/main/resources/vpx/pinmame-displays.txt

Every line is "<displays>|<rom> <rom> ...". The displays are separated by ";":
    dmd,<width>,<height>    a DMD,  led,<width>,<height> a DMD without known hardware, video,<width>,<height> a video screen
    <elements>,<top>,<left>,<small 0|1>    a segment display, in the order of the ids of the plugin API
The segment displays are grouped like in SetupMsgApiSegDisplays() of libpinmame.cpp, top and left are the positions of the
VPinMAME window: 4 per line and 2 per digit.
"""
import concurrent.futures
import glob
import io
import os
import re
import sys

import pcpp

DIGITS_SMALL = {11, 12}  # CORE_SEG7S, CORE_SEG7SC
DMD, VIDEO, IMPORT, MASK, ROT90 = 14, 15, 0x20, 0x3F, 0x400


class Preprocessor(pcpp.Preprocessor):
    def on_include_not_found(self, is_malformed, is_system_include, curdir, includepath):
        raise pcpp.OutputDirective(pcpp.Action.IgnoreAndRemove)

    def on_error(self, file, line, msg):
        pass


def preprocess(args):
    root, path = args
    src = os.path.join(root, 'src')
    p = Preprocessor()
    p.line_directive = None
    for folder in (src, os.path.join(src, 'wpc'), os.path.join(src, 'libpinmame'), os.path.dirname(path)):
        p.add_path(folder)
    with open(os.path.join(root, 'cmake', 'libpinmame', 'CMakeLists.txt'), encoding='utf-8') as f:
        block = re.search(r'add_compile_definitions\(\s*HAS_M6809=1(.*?)\n\)', f.read(), re.S).group(1)
    for define in ['HAS_M6809=1'] + block.split():
        name, _, value = define.partition('=')
        p.define(name + ' ' + (value.replace('\\"', '"') or '1'))
    for define in ('INLINE static', 'LSB_FIRST 1', 'LIBPINMAME 1'):
        p.define(define)
    with open(path, encoding='latin-1') as f:
        p.parse(f.read(), path)
    out = io.StringIO()
    p.write(out)
    return path, out.getvalue()


def split(text):
    """splits a C initializer at its top level commas"""
    parts, depth, current = [], 0, ''
    for c in text:
        if c == ',' and depth == 0:
            parts.append(current.strip())
            current = ''
            continue
        depth += c in '({'
        depth -= c in ')}'
        current += c
    if current.strip():
        parts.append(current.strip())
    return parts


def body(text, start):
    depth = 0
    for i in range(start, len(text)):
        depth += text[i] == '{'
        depth -= text[i] == '}'
        if depth == 0:
            return text[start + 1:i]
    raise ValueError(text[start:start + 100])


def number(text):
    text = re.sub(r'\bU64\s*\(', '(', text.replace('__extension__', '')).replace('ui64', '')
    text = re.sub(r'\b(0x[0-9a-fA-F]+|\d+)[uUlL]+\b', r'\1', re.sub(r'\(\s*(UINT\d+|int|unsigned)\s*\)', '', text))
    if not re.fullmatch(r'[0-9a-fA-FxX+\-*/()|&<>~\s]+', text):
        raise ValueError(text)
    return int(eval(text.replace('/', '//')))


def layout_rows(name, layouts, seen=()):
    if name not in layouts or name in seen:
        raise KeyError(name)
    rows = []
    for row in split(layouts[name]):
        fields = split(row.strip()[1:-1]) if row.startswith('{') else [row]
        fields += ['0'] * (5 - len(fields))
        top, left, start, length, kind = (number(f) for f in fields[:5])
        if length == 0:
            break
        if kind & MASK & IMPORT:
            rows += layout_rows(re.sub(r'[&()\s]', '', fields[6]), layouts, seen + (name,))
        else:
            rows.append((top, left, start, length, kind))
    return rows


def displays(rows, gen, gens):
    result = []
    for top, left, start, length, kind in rows:
        if kind & MASK in (DMD, VIDEO):
            video = kind & MASK == VIDEO
            width, height = (start, length) if video and kind & ROT90 else (length, start)
            unknown = length < 128 or start < 16 or gen in gens
            result.append(f"{'video' if video else 'led' if unknown else 'dmd'},{width},{height}")
    digits = [(top, left + 2 * j, kind & 0x1F in DIGITS_SMALL) for top, left, start, length, kind in rows
              if kind & MASK not in (DMD, VIDEO) for j in range(length)]
    first = 0
    for i, (top, left, small) in enumerate(digits):
        if i + 1 == len(digits) or digits[i + 1][0] != top or digits[i + 1][1] != left + 2:
            result.append(f'{i + 1 - first},{top},{digits[first][1]},{int(digits[first][2])}')
            first = i + 1
    return ';'.join(result)


def main(root, target):
    files = [f for f in glob.glob(os.path.join(root, 'src', 'wpc', '**', '*.c'), recursive=True)
             if re.search(r'GAMEDEF|CLONEDEF|\bGAMEX?\s*\(|LCDLayout|dispLayout|GameData', open(f, encoding='latin-1').read())]
    layouts, games, inits, roms, texts = {}, {}, {}, {}, {}
    with concurrent.futures.ProcessPoolExecutor(max(1, (os.cpu_count() or 2) // 2)) as pool:
        texts = dict(pool.map(preprocess, [(root, f) for f in files]))
    glob_layouts = {}
    for path, text in texts.items():
        text = re.sub(r'\s+', ' ', text)
        texts[path] = text
        layouts[path] = {m.group(1): body(text, m.end() - 1)
                         for m in re.finditer(r'(?:core_tLCDLayout|struct core_dispLayout) (\w+) ?\[[^\]]*\] ?= ?\{', text)}
        glob_layouts.update(layouts[path])
    problems, result = [], {}
    for path, text in texts.items():
        known = {**glob_layouts, **layouts[path]}
        games = {m.group(1): split(body(text, m.end() - 1)) for m in re.finditer(r'\b(\w+GameData) ?= ?\{', text)}
        # "condition ? &a : &b" of some games: the displays are the same
        inits = {m.group(1): m.group(2) for m in
                 re.finditer(r'void init_(\w+) ?\( ?(?:void)? ?\) ?\{(?:(?!void init_).)*?core_gameData ?=[^;]*?& ?(\w+GameData)', text)}
        for m in re.finditer(r'const struct GameDriver driver_(\w+) ?= ?\{', text):
            init = next((f[5:] for f in split(body(text, m.end() - 1)) if f.startswith('init_')), None)
            rom = m.group(1)
            try:
                data = games[inits[init]]
                if data[0].startswith('{'):  # the core data is wrapped
                    data = split(data[0][1:-1])
                gen = number(data[0])
                name = re.sub(r'[&()\s]|\[0\]|core_tLCDLayout\*?', '', data[1])
                value = displays(layout_rows(name, known), gen, GENS)
                if value:
                    result[rom] = value
            except (KeyError, ValueError, IndexError) as e:
                problems.append(f'{os.path.basename(path)} {rom} {init}: {e!r}'[:200])
    groups = {}
    for rom, value in sorted(result.items()):
        groups.setdefault(value, []).append(rom)
    with open(target, 'w', encoding='utf-8', newline='\n') as f:
        f.write('# Displays of the PinMAME games, generated by vpin-tools/nixie-displays/generate_displays.py\n')
        for value, names in sorted(groups.items()):
            f.write(value + '|' + ' '.join(names) + '\n')
    print(f'{len(result)} games, {len(groups)} different displays, {len(problems)} skipped')
    print('\n'.join(problems))


def generations(root):
    """GEN_SAM, GEN_SPA and GEN_SPIKE1: libpinmame reports their DMDs with unknown hardware"""
    with open(os.path.join(root, 'src', 'wpc', 'gen.h'), encoding='latin-1') as f:
        text = f.read()
    return {number(re.search(r'#define\s+' + g + r'\s+(U64\([^)]*\))', text).group(1)) for g in ('GEN_SAM', 'GEN_SPA', 'GEN_SPIKE1')}


if __name__ == '__main__':
    GENS = generations(sys.argv[1])
    main(sys.argv[1], sys.argv[2])
