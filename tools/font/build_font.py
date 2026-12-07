#!/usr/bin/env python3
"""Builds SIDAmp C64 Mono (app/src/main/res/font/c64_mono.ttf) from tools/font/c64_mono.glyphs.txt.

Usage: python3 tools/font/build_font.py [glyphs.txt] [out.ttf]   (needs fontTools: pip install fonttools)

Each pixel is 100 font units; the em is 800 units (8 pixels), ascent 700, descent 100, so a
character cell is exactly 8x8 pixels with the baseline under row 7, like the C64.
"""
import os
import re
import sys

from fontTools.fontBuilder import FontBuilder
from fontTools.pens.ttGlyphPen import TTGlyphPen

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
SRC = sys.argv[1] if len(sys.argv) > 1 else os.path.join(HERE, "c64_mono.glyphs.txt")
OUT = sys.argv[2] if len(sys.argv) > 2 else os.path.join(ROOT, "app/src/main/res/font/c64_mono.ttf")

PX, EM, ASCENT, DESCENT = 100, 800, 700, 100
VERSION = "1.003"
SET_BASE = {"upper": 0xE000, "mixed": 0xE100}
SET_PREFIX = {"upper": "u", "mixed": "m"}


def parse(path):
    sets = {"upper": {}, "mixed": {}}
    unicode_grids, unicode_alias = {}, {}
    section, key, rows = None, None, []
    lines = [l.split("#", 1)[0].rstrip() if not re.fullmatch(r"[#.]{8}", l.strip()) else l.strip()
             for l in open(path, encoding="utf-8")]
    def flush():
        nonlocal key, rows
        if key is None:
            return
        if len(rows) != 8:
            sys.exit(f"{key}: expected 8 rows, got {len(rows)}")
        if section in sets:
            sets[section][key] = rows
        else:
            unicode_grids[key] = rows
        key, rows = None, []
    for n, line in enumerate(lines, 1):
        s = line.strip()
        if not s:
            continue
        if m := re.fullmatch(r"\[(\w+)\]", s):
            flush(); section = m.group(1); continue
        if re.fullmatch(r"[#.]{8}", s):
            if key is None:
                sys.exit(f"line {n}: grid row without a character")
            rows.append(s); continue
        flush()
        if section in sets and (m := re.fullmatch(r"\$([0-9A-Fa-f]{2})", s)):
            code = int(m.group(1), 16)
            if code > 0x7F:
                sys.exit(f"line {n}: list $00-$7F only; reverse video is generated")
            key = code
        elif section == "unicode" and (m := re.fullmatch(r"U\+([0-9A-Fa-f]{4,6})\s*=\s*(upper|mixed)\s+\$([0-9A-Fa-f]{2})", s)):
            unicode_alias[int(m.group(1), 16)] = (m.group(2), int(m.group(3), 16))
        elif section == "unicode" and (m := re.fullmatch(r"U\+([0-9A-Fa-f]{4,6})", s)):
            key = int(m.group(1), 16)
        else:
            sys.exit(f"line {n}: can't read {s!r}")
    flush()
    for name, glyphs in sets.items():
        missing = [c for c in range(128) if c not in glyphs]
        if missing:
            sys.exit(f"[{name}] is missing ${missing[0]:02X}")
    return sets, unicode_grids, unicode_alias


def inverted(rows):
    return ["".join("." if c == "#" else "#" for c in r) for r in rows]


def outline(rows):
    """One rectangle per horizontal run of pixels, drawn clockwise (TrueType outer contours)."""
    pen = TTGlyphPen(None)
    for r, row in enumerate(rows):
        top, bottom = ASCENT - r * PX, ASCENT - (r + 1) * PX
        for m in re.finditer(r"#+", row):
            x0, x1 = m.start() * PX, m.end() * PX
            pen.moveTo((x0, bottom)); pen.lineTo((x0, top)); pen.lineTo((x1, top)); pen.lineTo((x1, bottom))
            pen.closePath()
    return pen.glyph()


def main():
    sets, unicode_grids, unicode_alias = parse(SRC)
    glyphs = {".notdef": ["########", "#......#", "#......#", "#......#", "#......#", "#......#", "#......#", "########"]}
    cmap = {}
    for set_name, table in sets.items():
        for code in range(256):
            rows = table[code] if code < 0x80 else inverted(table[code - 0x80])
            name = f"{SET_PREFIX[set_name]}_sc_{code:02X}"
            glyphs[name] = rows
            cmap[SET_BASE[set_name] + code] = name
    for cp, rows in unicode_grids.items():
        name = f"uni{cp:04X}"
        glyphs[name] = rows
        cmap[cp] = name
    for cp, (set_name, code) in unicode_alias.items():
        cmap[cp] = f"{SET_PREFIX[set_name]}_sc_{code:02X}"

    order = list(glyphs)
    fb = FontBuilder(EM, isTTF=True)
    fb.setupGlyphOrder(order)
    fb.setupCharacterMap(cmap)
    fb.setupGlyf({n: outline(glyphs[n]) for n in order})
    glyf = fb.font["glyf"]
    fb.setupHorizontalMetrics({n: (EM, getattr(glyf[n], "xMin", 0)) for n in order})
    fb.setupHorizontalHeader(ascent=ASCENT, descent=-DESCENT)
    fb.setupNameTable({
        "familyName": "SIDAmp C64 Mono",
        "styleName": "Regular",
        "uniqueFontIdentifier": f"SIDAmp-C64-Mono-{VERSION}",
        "fullName": "SIDAmp C64 Mono Regular",
        "version": f"Version {VERSION}",
        "psName": "SIDAmpC64Mono-Regular",
        "licenseDescription": "GNU General Public License v3.0 (GPL-3.0-or-later)",
    })
    fb.setupOS2(sTypoAscender=ASCENT, sTypoDescender=-DESCENT, sTypoLineGap=0,
                usWinAscent=ASCENT, usWinDescent=DESCENT, xAvgCharWidth=EM,
                sxHeight=500, sCapHeight=700, fsType=0)
    fb.setupPost(isFixedPitch=1)
    fb.font["head"].fontRevision = float(VERSION)
    fb.save(OUT)
    print(f"wrote {OUT}: {len(order)} glyphs, {len(cmap)} code points")


if __name__ == "__main__":
    main()
