#!/usr/bin/env python3
"""Generate FoodPaths.kt - the 10 ingredient silhouettes, converted from the
Twemoji emoji SVGs (https://github.com/twitter/twemoji, CC-BY 4.0).

Source SVGs live in scripts/twemoji_svg/ (committed, so this generator
runs offline and stays reproducible). Each SVG's <path fill d="..."> are
parsed, converted to absolute M/L/C/Z commands, sampled for their
bounding box and re-centered into a unit box (max extent 0.95), then
emitted as Kotlin Path-building code.

Output: app/src/main/java/com/alair/feedmonster/FoodPaths.kt
(AUTO-GENERATED - do not edit by hand; edit this script instead).

The array order MUST match the ingredient index constants in FoodRenderer.kt
(TOMATO=0 ... NOODLES=9); every entry is labeled with its constant name.

Usage: python3 scripts/gen_foods.py
"""
import os
import re

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
SVG_DIR = os.path.join(os.path.dirname(__file__), "twemoji_svg")
OUT = os.path.join(
    ROOT, "app", "src", "main", "java", "com", "alair", "littlekitchen",
    "FoodPaths.kt",
)

# (index constant, emoji codepoint) in FoodRenderer order
FOODS = [
    ("TOMATO", "1f345"),
    ("EGG", "1f95a"),
    ("SCALLION", "1f33f"),
    ("CARROT", "1f955"),
    ("POTATO", "1f954"),
    ("GREENS", "1f96c"),
    ("APPLE", "1f34e"),
    ("BANANA", "1f34c"),
    ("STRAWBERRY", "1f353"),
    ("NOODLES", "1f35d"),
]

TOKEN = re.compile(r'([MmLlHhVvCcSsZz])|(-?(?:\d+\.\d*|\.\d+|\d+)(?:[eE][-+]?\d+)?)')
ARITY = {"M": 2, "L": 2, "H": 1, "V": 1, "C": 6, "S": 4, "Z": 0}


def tokenize(d):
    for m in TOKEN.finditer(d):
        yield m.group(1) if m.group(1) else float(m.group(2))


def parse(d):
    """SVG path data -> absolute ops: M/L/C/Z only (H/V folded into L,
    S resolved against the previous control point)."""
    ops = []
    cur = (0.0, 0.0)      # current point
    start = (0.0, 0.0)    # subpath start (for z)
    prev_c = None         # previous C/S control point (for s reflection)
    cmd = None
    nums = []
    it = tokenize(d)
    pending = None
    for tok in it:
        if isinstance(tok, str):
            if nums:
                raise ValueError(f"leftover numbers before {tok}: {nums}")
            cmd = tok
            nums = []
        else:
            nums.append(tok)
        upper = cmd.upper()
        arity = ARITY[upper]
        if len(nums) == arity:
            rel = cmd.islower()
            x, y = cur
            if upper == "M":
                dx, dy = nums
                nx, ny = (x + dx, y + dy) if rel else (dx, dy)
                ops.append(("M", nx, ny))
                cur = start = (nx, ny)
                prev_c = None
                # subsequent pairs are implicit line-tos
                cmd = "l" if rel else "L"
            elif upper == "L":
                dx, dy = nums
                nx, ny = (x + dx, y + dy) if rel else (dx, dy)
                ops.append(("L", nx, ny))
                cur = (nx, ny)
                prev_c = None
            elif upper == "H":
                (dx,) = nums
                nx = x + dx if rel else dx
                ops.append(("L", nx, y))
                cur = (nx, y)
                prev_c = None
            elif upper == "V":
                (dy,) = nums
                ny = y + dy if rel else dy
                ops.append(("L", x, ny))
                cur = (x, ny)
                prev_c = None
            elif upper == "C":
                x1, y1, x2, y2, dx, dy = nums
                if rel:
                    x1, y1, x2, y2, dx, dy = x + x1, y + y1, x + x2, y + y2, x + dx, y + dy
                ops.append(("C", x1, y1, x2, y2, dx, dy))
                prev_c = (x2, y2)
                cur = (dx, dy)
            elif upper == "S":
                x2, y2, dx, dy = nums
                if rel:
                    x2, y2, dx, dy = x + x2, y + y2, x + dx, y + dy
                if prev_c is None:
                    rx, ry = x, y
                else:
                    rx, ry = 2 * x - prev_c[0], 2 * y - prev_c[1]
                ops.append(("C", rx, ry, x2, y2, dx, dy))
                prev_c = (x2, y2)
                cur = (dx, dy)
            elif upper == "Z":
                ops.append(("Z",))
                cur = start
                prev_c = None
            nums = []
    if nums:
        raise ValueError(f"trailing numbers: {nums}")
    return ops


def sample_points(ops):
    """Points for the bounding box (curve endpoints + coarse samples)."""
    pts = []
    for op in ops:
        if op[0] == "M" or op[0] == "L":
            pts.append((op[1], op[2]))
        elif op[0] == "C":
            _, x1, y1, x2, y2, x3, y3 = op
            x0, y0 = pts[-1] if pts else (x1, y1)
            for i in range(9):
                t = i / 8.0
                u = 1 - t
                bx = u**3 * x0 + 3 * u * u * t * x1 + 3 * u * t * t * x2 + t**3 * x3
                by = u**3 * y0 + 3 * u * u * t * y1 + 3 * u * t * t * y2 + t**3 * y3
                pts.append((bx, by))
    return pts


def fmt(v):
    s = f"{v:.3f}".rstrip("0").rstrip(".")
    if s in ("-0", ""):
        s = "0"
    return s + "f"


ELEM = re.compile(r'<(path|circle|ellipse|g)\b([^>]*?)(/?)>|</g>')

KAPPA = 0.5522847498


def circle_ops(cx, cy, r):
    k = KAPPA * r
    return [
        ("M", cx + r, cy),
        ("C", cx + r, cy + k, cx + k, cy + r, cx, cy + r),
        ("C", cx - k, cy + r, cx - r, cy + k, cx - r, cy),
        ("C", cx - r, cy - k, cx - k, cy - r, cx, cy - r),
        ("C", cx + k, cy - r, cx + r, cy - k, cx + r, cy),
        ("Z",),
    ]


def ellipse_ops(cx, cy, rx, ry):
    kx, ky = KAPPA * rx, KAPPA * ry
    return [
        ("M", cx + rx, cy),
        ("C", cx + rx, cy + ky, cx + kx, cy + ry, cx, cy + ry),
        ("C", cx - kx, cy + ry, cx - rx, cy + ky, cx - rx, cy),
        ("C", cx - rx, cy - ky, cx - kx, cy - ry, cx, cy - ry),
        ("C", cx + kx, cy - ry, cx + rx, cy - ky, cx + rx, cy),
        ("Z",),
    ]


def convert(svg_text):
    """SVG text -> (ops list, colors, bbox) for every drawable element,
    in document order (= paint order). Handles <path>, <circle>,
    <ellipse> and <g fill=...> fill inheritance (no transforms in the
    Twemoji set - verified)."""
    all_ops = []
    colors = []
    g_fills = []  # stack of enclosing <g fill="...">
    for m in ELEM.finditer(svg_text):
        if m.group(0) == "</g>":
            if g_fills:
                g_fills.pop()
            continue
        tag, attrs, slash = m.group(1), m.group(2), m.group(3)
        if tag == "g":
            fill = re.search(r'fill="([^"]+)"', attrs)
            g_fills.append(fill.group(1) if fill else None)
            continue
        fill = re.search(r'fill="([^"]+)"', attrs)
        color = fill.group(1) if fill else (g_fills[-1] if g_fills else "#000000")
        color = (color or "#000000").upper()
        if color == "NONE":
            continue
        if tag == "path":
            d = re.search(r'\sd="([^"]+)"', attrs)
            if not d:
                continue
            all_ops.append(parse(d.group(1)))
        elif tag == "circle":
            cx = float(re.search(r'\scx="([^"]+)"', attrs).group(1))
            cy = float(re.search(r'\scy="([^"]+)"', attrs).group(1))
            r = float(re.search(r'\sr="([^"]+)"', attrs).group(1))
            all_ops.append(circle_ops(cx, cy, r))
        elif tag == "ellipse":
            cx = float(re.search(r'\scx="([^"]+)"', attrs).group(1))
            cy = float(re.search(r'\scy="([^"]+)"', attrs).group(1))
            rx = float(re.search(r'\srx="([^"]+)"', attrs).group(1))
            ry = float(re.search(r'\sry="([^"]+)"', attrs).group(1))
            all_ops.append(ellipse_ops(cx, cy, rx, ry))
        colors.append(color)
    if not all_ops:
        raise ValueError("no paths")
    pts = [p for sub in all_ops for p in sample_points(sub)]
    xs = [p[0] for p in pts]
    ys = [p[1] for p in pts]
    bbox = (min(xs), min(ys), max(xs), max(ys))
    return all_ops, colors, bbox


def normalize(ops, bbox):
    minx, miny, maxx, maxy = bbox
    cx, cy = (minx + maxx) / 2, (miny + maxy) / 2
    half = max(maxx - minx, maxy - miny) / 2
    s = 0.95 / half if half > 0 else 1.0
    out = []
    for op in ops:
        if op[0] in ("M", "L"):
            out.append((op[0], (op[1] - cx) * s, (op[2] - cy) * s))
        elif op[0] == "C":
            out.append((
                "C",
                (op[1] - cx) * s, (op[2] - cy) * s,
                (op[3] - cx) * s, (op[4] - cy) * s,
                (op[5] - cx) * s, (op[6] - cy) * s,
            ))
        else:
            out.append(op)
    return out


def hex_to_argb(color):
    c = color.lstrip("#")
    if len(c) == 3:
        c = "".join(ch * 2 for ch in c)
    if len(c) != 6:
        raise ValueError(f"bad color {color}")
    return "0xFF" + c + ".toInt()"


def emit_path(ops, indent):
    lines = []
    for op in ops:
        if op[0] == "M":
            lines.append(f"{indent}moveTo({fmt(op[1])}, {fmt(op[2])})")
        elif op[0] == "L":
            lines.append(f"{indent}lineTo({fmt(op[1])}, {fmt(op[2])})")
        elif op[0] == "C":
            args = ", ".join(fmt(v) for v in op[1:])
            lines.append(f"{indent}cubicTo({args})")
        elif op[0] == "Z":
            lines.append(f"{indent}close()")
    return "\n".join(lines)


def main():
    entries = []
    for name, cp in FOODS:
        svg_path = os.path.join(SVG_DIR, cp + ".svg")
        with open(svg_path, encoding="utf-8") as f:
            svg = f.read()
        subs, colors, bbox = convert(svg)
        # one pp{} block per source path, in source order (back to front)
        elems = []
        for sub, color in zip(subs, colors):
            norm = normalize(sub, bbox)
            body = emit_path(norm, "            ")
            elems.append(
                f"            pp({hex_to_argb(color)}) {{\n{body}\n            }}"
            )
        entries.append(
            f"        // {name}\n"
            "        listOf(\n" + ",\n".join(elems) + "\n        )"
        )

    src = '''package com.alair.littlekitchen

import android.graphics.Path

// AUTO-GENERATED by scripts/gen_foods.py from the Twemoji emoji SVGs
// (https://github.com/twitter/twemoji, CC-BY 4.0) - do not edit by hand.
// Array order matches the food index constants in FoodRenderer.kt.

/** One filled subpath of a food, in its signature color. */
internal class FoodPart(val path: Path, val color: Int)

internal object FoodPaths {

    private inline fun pp(color: Int, block: Path.() -> Unit): FoodPart {
        val path = Path()
        path.block()
        return FoodPart(path, color)
    }

    val foods: Array<List<FoodPart>> = arrayOf(
''' + ",\n".join(entries) + '''
    )
}
'''
    with open(OUT, "w", encoding="utf-8") as f:
        f.write(src)
    print(f"wrote {os.path.relpath(OUT, ROOT)} ({len(FOODS)} foods)")


if __name__ == "__main__":
    main()
