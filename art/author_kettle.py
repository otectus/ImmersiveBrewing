#!/usr/bin/env python3
"""Authors Phase V1 assets for the Brewer's Kettle vertical slice:
  - textures/block/station_kettle.png (128x64, strictly Section 5.1 palette)
  - textures/block/ember_bed.png (16x64 animated strip + .mcmeta)
  - textures/block/brew_still.png (16x128 animated greyscale + .mcmeta)
  - textures/block/brew_flow.png (16x128 animated greyscale + .mcmeta)
  - textures/block/fx_shadow.png (16x16 soft greyscale shadow)
  - textures/block/fx_{bubble,flake,flame,foam,ripple,shard,spark}.png (+ fx_flame.png.mcmeta)
  - models/block/brewers_kettle.json & brewers_kettle_lit.json (1:1 UVs, M2/M3/M5/M6/M7/M8)
  - geo/kettle_apparatus.geo.json & animations/kettle_apparatus.animation.json

Every pixel is authored from explicit palette tables and deterministic geometric rules (no noise functions).
"""
from __future__ import annotations

import json
import math
import sys
from pathlib import Path
from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parent))
from author_common import ASSET_REL, run_cli  # noqa: E402

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / ASSET_REL
TEX = ASSETS / "textures/block"

# Exact Section 5.1 palette RGBA tokens
PAL = {
    ".": (0, 0, 0, 0),
    # Copper
    "C0": (0x5A, 0x2A, 0x22, 0xFF),
    "C1": (0x8A, 0x45, 0x30, 0xFF),
    "C2": (0xB8, 0x68, 0x3F, 0xFF),
    "C3": (0xD9, 0x8F, 0x5A, 0xFF),
    "C4": (0xF2, 0xBE, 0x8A, 0xFF),
    # Patina (<3% copper seams only)
    "T0": (0x2F, 0x6B, 0x5E, 0xFF),
    "T1": (0x4E, 0x9A, 0x82, 0xFF),
    "T2": (0x86, 0xC7, 0xA6, 0xFF),
    # Wrought iron
    "I0": (0x1E, 0x1F, 0x26, 0xFF),
    "I1": (0x30, 0x32, 0x3B, 0xFF),
    "I2": (0x47, 0x4A, 0x55, 0xFF),
    "I3": (0x66, 0x6A, 0x75, 0xFF),
    "I4": (0x8E, 0x92, 0x9B, 0xFF),
    # Slate
    "S0": (0x33, 0x31, 0x3A, 0xFF),
    "S1": (0x4A, 0x48, 0x52, 0xFF),
    "S2": (0x65, 0x63, 0x6B, 0xFF),
    "S3": (0x84, 0x82, 0x8A, 0xFF),
    "S4": (0xA7, 0xA5, 0xA8, 0xFF),
    # Walnut
    "W0": (0x2E, 0x1C, 0x16, 0xFF),
    "W1": (0x4A, 0x2E, 0x20, 0xFF),
    "W2": (0x6B, 0x46, 0x30, 0xFF),
    "W3": (0x8C, 0x62, 0x42, 0xFF),
    "W4": (0xAD, 0x84, 0x59, 0xFF),
    # Brass
    "B0": (0x6A, 0x4A, 0x1C, 0xFF),
    "B1": (0x9A, 0x72, 0x26, 0xFF),
    "B2": (0xC9, 0x9A, 0x35, 0xFF),
    "B3": (0xE8, 0xC5, 0x5A, 0xFF),
    "B4": (0xFB, 0xE9, 0xA0, 0xFF),
    # Ceramic
    "K0": (0x8C, 0x84, 0x74, 0xFF),
    "K1": (0xB8, 0xB0, 0x9E, 0xFF),
    "K2": (0xDC, 0xD5, 0xC3, 0xFF),
    "K3": (0xF1, 0xEC, 0xDD, 0xFF),
    "K4": (0xFF, 0xFD, 0xF2, 0xFF),
    # Paper & linen
    "P0": (0xA8, 0x94, 0x6A, 0xFF),
    "P1": (0xCD, 0xBB, 0x90, 0xFF),
    "P2": (0xE8, 0xDB, 0xB8, 0xFF),
    "P3": (0xF6, 0xEF, 0xD8, 0xFF),
    # Ember
    "E0": (0x7A, 0x1E, 0x12, 0xFF),
    "E1": (0xC8, 0x40, 0x1A, 0xFF),
    "E2": (0xF0, 0x7A, 0x1E, 0xFF),
    "E3": (0xFF, 0xB5, 0x34, 0xFF),
    "E4": (0xFF, 0xE9, 0x8A, 0xFF),
    # Glint & Line
    "GL": (0xFF, 0xFF, 0xFF, 0xFF),
    "LN": (0x17, 0x13, 0x1A, 0xFF),
}


def paint_rect(px, x0: int, y0: int, w: int, h: int, fn) -> None:
    for dy in range(h):
        for dx in range(w):
            px[x0 + dx, y0 + dy] = PAL[fn(dx, dy, w, h)]


def paint_grid(px, x0: int, y0: int, grid: list[list[str]]) -> None:
    for dy, row in enumerate(grid):
        for dx, tok in enumerate(row):
            px[x0 + dx, y0 + dy] = PAL[tok]


def build_station_kettle() -> Image.Image:
    img = Image.new("RGBA", (128, 64), (0, 0, 0, 0))
    px = img.load()

    # 1. (0, 0) 14x14: Slate base top (top-left chamfer S4/S3, S2 flat, clean stone seam, S1 bottom-right edge)
    def slate_top(x, y, w, h):
        if x == 0 or y == 0:
            return "S4" if (x + y) < w else "S3"
        if x == w - 1 or y == h - 1:
            return "S0" if (x == w - 1 and y == h - 1) else "S1"
        if x == 1 or y == 1:
            return "S3"
        if y == 6 or x == 8 and y > 6 or x == 5 and y < 6:
            return "S1"
        return "S2"
    paint_rect(px, 0, 0, 14, 14, slate_top)

    # 2. (16, 0) 14x8: Slate sides (rows 0..3 bright chamfer edge, rows 4..7 darker lower slab)
    def slate_side(x, y, w, h):
        if y == 0:
            return "S3" if x < w - 1 else "S2"
        if y == 3 or y == 7:
            return "S0"
        if x in (4, 9) and y in (1, 2, 5):
            return "S1"
        return "S2" if y < 4 else "S1"
    paint_rect(px, 16, 0, 14, 8, slate_side)

    # 3. (0, 16) 16x16: Copper vessel exterior (cold) — rolled rim, 2 wrought-iron riveted hoops, <3% patina in seams
    def vessel_ext_cold(x, y, w, h):
        if y == 0:
            return "C4" if x < 12 else "C3"
        if y == 1:
            return "C3" if x < 10 else "C2"
        if y == 3 or y == 9:
            # Riveted iron hoops (3px rivets every 5px)
            if x % 5 == 2:
                return "I4"
            return "I2" if x < 10 else "I1"
        if y == 4:
            if x in (3, 11):
                return "T1"  # subtle seam patina
            return "C2" if x < 9 else "C1"
        if y == 10:
            if x in (5, 13):
                return "T0"
            return "C1"
        if y >= 13:
            return "C0" if y == 15 or x >= 8 else "C1"
        if x == 0:
            return "C3"
        if x == w - 1:
            return "C1"
        return "C3" if (x < 4 and y < 8) else ("C2" if x < 12 else "C1")
    paint_rect(px, 0, 16, 16, 16, vessel_ext_cold)

    # 4. (16, 16) 16x16: Copper vessel exterior (lit) — warm Ember glow bounce on lower band
    def vessel_ext_lit(x, y, w, h):
        if y == 15:
            return "E2" if 3 <= x <= 11 else "E1"
        if y == 14:
            return "E1" if 4 <= x <= 10 else "C1"
        if y == 13:
            return "C2" if 5 <= x <= 9 else "C1"
        return vessel_ext_cold(x, y, w, h)
    paint_rect(px, 16, 16, 16, 16, vessel_ext_lit)

    # 5. (32, 0) 16x16: Copper hammered interior walls (1 ramp step darker than exterior, clean horizontal bands)
    def vessel_int_wall(x, y, w, h):
        if y == 0:
            return "C2" if x < 12 else "C1"
        if y == 1:
            return "C1"
        if y >= 11:
            return "C0"
        if (x in (2, 7, 13)) and y == 5:
            return "C0"
        return "C1"
    paint_rect(px, 32, 0, 16, 16, vessel_int_wall)

    # 6. (32, 16) 16x16: Copper interior floor (soot-warmed dark copper center)
    def vessel_floor(x, y, w, h):
        if x in (0, 15) or y in (0, 15):
            return "C1"
        if 3 <= x <= 12 and 3 <= y <= 12:
            return "C0"
        return "C1"
    paint_rect(px, 32, 16, 16, 16, vessel_floor)

    # 7. (48, 0) 16x16: Wrought iron firebox & drawer plates (top-left bevel, panel seam, corner rivets)
    def iron_plate(x, y, w, h):
        if x == 0 or y == 0:
            return "I3"
        if x == w - 1 or y == h - 1:
            return "I0"
        if x in (1, w - 2) and y in (1, h - 2):
            return "I4"
        if x == 8 or y == 8:
            return "I1"
        return "I2" if (x + y) < 18 else "I1"
    paint_rect(px, 48, 0, 16, 16, iron_plate)

    # 8. (48, 16) 16x16: Wrought iron brackets, grate bars, spout rail & paddle hook
    def iron_trim(x, y, w, h):
        if y == 0 or x == 0:
            return "I3"
        if y == h - 1 or x == w - 1:
            return "I0"
        if x % 4 == 0:
            return "I1"
        return "I2"
    paint_rect(px, 48, 16, 16, 16, iron_trim)

    # 9. (64, 0) 16x8: Walnut bottle rail top (6 subtle worn circular seat rings spaced evenly)
    def rail_top(x, y, w, h):
        if y == 0:
            return "W4"
        if y == h - 1:
            return "W0"
        # Seat centers across 16px band at x=1,4,7,10,12,15 approx — nice dark wood rings
        ring_xs = (1, 4, 6, 9, 12, 14)
        for rx in ring_xs:
            if abs(x - rx) <= 1 and 1 <= y <= 3 and not (x == rx and y == 2):
                return "W1"
        return "W3" if y < 3 else "W2"
    paint_rect(px, 64, 0, 16, 8, rail_top)

    # 10. (64, 8) 16x24: Walnut shelf, dose tray & lectern wood grain
    def walnut_wood(x, y, w, h):
        if y == 0 or x == 0:
            return "W4"
        if y == h - 1 or x == w - 1:
            return "W0"
        if y % 4 == 0:
            return "W1"
        if (x + y * 2) % 7 == 0:
            return "W3"
        return "W2"
    paint_rect(px, 64, 8, 16, 24, walnut_wood)

    # 11. (80, 0) 16x16: Brass operable trim & hardware (bright gold ramp)
    def brass_plate(x, y, w, h):
        if x == 0 or y == 0:
            return "B4"
        if x == w - 1 or y == h - 1:
            return "B0"
        if x == 1 or y == 1:
            return "B3"
        return "B2" if (x + y) < 20 else "B1"
    paint_rect(px, 80, 0, 16, 16, brass_plate)

    # 12. (96, 0) 16x16: Ceramic dial base plate (clean pale ceramic + 4 Brass/Line detent ticks)
    def ceramic_plate(x, y, w, h):
        if x == 0 or y == 0:
            return "K4"
        if x == w - 1 or y == h - 1:
            return "K1"
        return "K3" if (x + y) < 16 else "K2"
    paint_rect(px, 96, 0, 16, 16, ceramic_plate)
    # 4 ticks on small 4x4 dial backing at (96,0)..(100,4)
    for tx, ty in ((96, 3), (96, 0), (99, 0), (99, 3)):
        px[tx, ty] = PAL["B1"]

    # 13. (112, 0) 8x8: Paper recipe page with warm ruled lines & corner mark
    paint_rect(px, 112, 0, 8, 8, lambda x, y, w, h: "P3" if (x == 0 or y == 0) else ("P1" if (x == 7 or y == 7) else ("P0" if y in (2, 4, 6) and 1 <= x <= 6 else "P2")))
    px[113, 1] = PAL["C0"]
    # (120, 0) 8x8: Book dark walnut cover
    paint_rect(px, 120, 0, 8, 8, lambda x, y, w, h: "W3" if x == 0 or y == 0 else ("W0" if x == 7 or y == 7 else "W1"))
    # (112, 8) 16x8: Left 12x8 woven linen sash + twine border; Right 4x8 crimson wax seal tile
    def linen_seal(x, y, w, h):
        if x >= 12:
            if x in (12, 15) or y in (0, 7):
                return "E0"
            if x == 13 and y in (1, 5):
                return "E2"
            return "E1"
        if x in (0, 11):
            return "P0"
        return "P3" if (x + y) % 2 == 0 else "P2"
    paint_rect(px, 112, 8, 16, 8, linen_seal)

    # ---- Lower Half (y = 32..63): Rig parts, dynamic paddles & small props ----
    # 14. (0, 32) 16x16: Domed copper lid (top-left highlight + riveted copper rim)
    def lid_tex(x, y, w, h):
        if y == 0 or x == 0:
            return "C4"
        if y == h - 1 or x == w - 1:
            return "C0"
        if x == 1 or y == 1:
            return "C3"
        if x in (2, 13) and y in (2, 13):
            return "C0"
        return "C2" if (x + y) < 16 else "C1"
    paint_rect(px, 0, 32, 16, 16, lid_tex)

    # 15. (16, 32) 16x16: Copper spout pipe & carriage (left 8x16) + Brass tap/nozzle (right 8x16)
    paint_rect(px, 16, 32, 8, 16, lambda x, y, w, h: "C4" if x == 0 or y == 0 else ("C0" if x == 7 or y == 15 else ("C3" if x < 3 else "C2")))
    paint_rect(px, 24, 32, 8, 16, lambda x, y, w, h: "B4" if x == 0 or y == 0 else ("B0" if x == 7 or y == 15 else ("B3" if x < 3 else "B2")))

    # 16. (32, 32) 16x16: Brass burner dial knob (left 8x16) + Ceramic dial ticks/cap (right 8x16)
    paint_rect(px, 32, 32, 8, 16, lambda x, y, w, h: "B4" if x == 0 or y == 0 else ("B0" if x == 7 or y == 15 else ("B1" if x % 2 == 1 else "B3")))
    paint_rect(px, 40, 32, 8, 16, lambda x, y, w, h: "K4" if x == 0 or y == 0 else ("K0" if x == 7 or y == 15 else "K2"))

    # 17. (48, 32) 16x16: Hinged iron fuel door (left 8x16) + Blaze fuel ember heap (right 8x16)
    def fuel_door(x, y, w, h):
        if x == 0 or y == 0:
            return "I3"
        if x == w - 1 or y == h - 1:
            return "I0"
        if x == 1 and y in (1, 2):
            return "B3"
        return "I2" if (x + y) < 10 else "I1"
    paint_rect(px, 48, 32, 8, 16, fuel_door)
    paint_rect(px, 56, 32, 8, 16, lambda x, y, w, h: "E4" if (x in (2, 3) and y in (2, 3)) else ("E3" if (x + y) % 3 == 0 else ("E2" if (x + y) % 2 == 0 else "E1")))

    # 18. (64, 32) 16x16: Kettle paddles (left 8x16 Walnut paddle, right 8x16 Iron blade + Brass ferrule)
    paint_rect(px, 64, 32, 8, 16, lambda x, y, w, h: "W4" if x == 0 or y == 0 else ("W0" if x == 7 or y == 15 else ("W3" if x < 3 else "W2")))
    paint_rect(px, 72, 32, 8, 16, lambda x, y, w, h: "B3" if y == 0 else ("I4" if x == 0 else ("I0" if x == 7 or y == 15 else ("I3" if x < 3 else "I2"))))

    # 19. (80, 32) 16x16: Roasted sediment patch (left 8x8) & Iron by-product drawer interior (right 8x8) & trim
    paint_rect(px, 80, 32, 8, 8, lambda x, y, w, h: "C0" if (x + y) % 2 == 0 else "W0")
    paint_rect(px, 88, 32, 8, 8, lambda x, y, w, h: "I1" if (x + y) % 2 == 0 else "I0")
    paint_rect(px, 80, 40, 16, 8, iron_plate)

    # 20. (96, 32) 32x32: Brass reward pips & guide marks & extra copper lip
    paint_rect(px, 96, 32, 8, 8, lambda x, y, w, h: "B4" if x < 3 and y < 3 else ("B3" if x < 6 and y < 6 else "B1"))
    paint_rect(px, 104, 32, 8, 8, lambda x, y, w, h: "B4" if (x + y) < 8 else "B2")
    paint_rect(px, 112, 32, 16, 16, vessel_ext_cold)

    return img


def build_ember_bed() -> tuple[Image.Image, str]:
    # 16x64 animated strip (4 frames of 16x16, strictly Iron + Ember ramps)
    img = Image.new("RGBA", (16, 64), (0, 0, 0, 0))
    px = img.load()
    ramp = ["E0", "E1", "E2", "E3", "E4"]
    for frame in range(4):
        oy = frame * 16
        for y in range(16):
            for x in range(16):
                if y in (0, 5, 10, 15) or x in (0, 15):
                    tok = "I1" if (x + y) % 3 == 0 else "I0"
                else:
                    phase = (x * 3 + y * 5 + frame) % 7
                    idx = min(4, 1 + abs(3 - phase))
                    tok = ramp[idx]
                px[x, oy + y] = PAL[tok]
    return img, json.dumps({"animation": {"frametime": 8}}, indent=2) + "\n"


def build_liquids_and_fx() -> dict[str, Image.Image | str]:
    out: dict[str, Image.Image | str] = {}
    # brew_still.png (16x128, 8 greyscale frames)
    still = Image.new("RGBA", (16, 128), (0, 0, 0, 0))
    spx = still.load()
    for frame in range(8):
        oy = frame * 16
        for y in range(16):
            for x in range(16):
                wave = math.sin((x + frame * 2) * math.pi / 8.0) + 0.6 * math.cos((y - frame) * math.pi / 8.0)
                v = max(195, min(255, int(226 + 22 * wave)))
                spx[x, oy + y] = (v, v, v, 255)
    out["brew_still.png"] = still
    out["brew_still.png.mcmeta"] = json.dumps({"animation": {"frametime": 4, "interpolate": True}}, indent=2) + "\n"

    # brew_flow.png (16x128, 8 downward-scrolling greyscale frames)
    flow = Image.new("RGBA", (16, 128), (0, 0, 0, 0))
    fpx = flow.load()
    for frame in range(8):
        oy = frame * 16
        for y in range(16):
            sy = (y - frame * 2) % 16
            for x in range(16):
                streak = math.sin((sy * 2 + (x % 4) * 3) * math.pi / 8.0)
                edge = 248 if x in (0, 7, 8, 15) else 224
                v = max(185, min(255, int(edge + 24 * streak)))
                fpx[x, oy + y] = (v, v, v, 255)
    out["brew_flow.png"] = flow
    out["brew_flow.png.mcmeta"] = json.dumps({"animation": {"frametime": 2}}, indent=2) + "\n"

    # fx_shadow.png (16x16 soft round contact shadow, strict greyscale R==G==B)
    shadow = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    shpx = shadow.load()
    for y in range(16):
        for x in range(16):
            dx = (x - 7.5) / 7.5
            dy = (y - 7.5) / 7.5
            d2 = dx * dx + dy * dy
            if d2 < 1.0:
                a = int(170 * (1.0 - d2) ** 1.4)
                shpx[x, y] = (24, 24, 24, a)
    out["fx_shadow.png"] = shadow

    def save_grey_mask(name: str, grid: list[str], legend: dict[str, tuple[int, int]]) -> None:
        im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
        px = im.load()
        for y, row in enumerate(grid):
            for x, ch in enumerate(row):
                v, a = legend[ch]
                px[x, y] = (0, 0, 0, 0) if a == 0 else (v, v, v, a)
        out[f"{name}.png"] = im

    # fx_bubble.png (16x16 greyscale ring with crisp top-left glint)
    save_grey_mask("fx_bubble", [
        "................",
        ".....OOOOOO.....",
        "...OO++++##OO...",
        "..O++######++O..",
        "..O+########+O..",
        ".O+##......##+O.",
        ".O+#........#+O.",
        ".O+#........#+O.",
        ".O+#........#+O.",
        ".O+#........#+O.",
        ".O+##......##+O.",
        "..O##########O..",
        "..O##########O..",
        "...OO######OO...",
        ".....OOOOOO.....",
        "................",
    ], {".": (0, 0), "O": (200, 160), "#": (232, 215), "+": (255, 245)})

    # fx_ripple.png (concentric ring)
    save_grey_mask("fx_ripple", [
        "................",
        ".....OOOOOO.....",
        "...OO######OO...",
        "..O##......##O..",
        ".O#...OOOO...#O.",
        ".O#..O++++O..#O.",
        ".O#.O+....+O.#O.",
        ".O#.O......O.#O.",
        ".O#.O......O.#O.",
        ".O#.O+....+O.#O.",
        ".O#..O++++O..#O.",
        ".O#...OOOO...#O.",
        "..O##......##O..",
        "...OO######OO...",
        ".....OOOOOO.....",
        "................",
    ], {".": (0, 0), "O": (195, 135), "#": (225, 185), "+": (255, 225)})

    # fx_foam.png (clustered cellular froth caps)
    save_grey_mask("fx_foam", [
        "................",
        "....OOO..OOO....",
        "..OO++#OO#++OO..",
        ".O++####+###++O.",
        ".O+##########+O.",
        "O+###OOOOOO###+O",
        "O##OO++++++OO##O",
        "O##O++++++++O##O",
        "O##O++++++++O##O",
        "O##OO++++++OO##O",
        "O+###OOOOOO###+O",
        ".O+##########+O.",
        ".O############O.",
        "..OO########OO..",
        "....OOO..OOO....",
        "................",
    ], {".": (0, 0), "O": (210, 165), "#": (235, 215), "+": (255, 245)})

    # fx_flake.png
    save_grey_mask("fx_flake", [
        ".......++.......",
        "......+##O......",
        "...O..+##O..O...",
        "..+##O+##O+##O..",
        "...O##+##+##O...",
        "....O++##++O....",
        ".OO..O+##+O..OO.",
        "+++##O+##+O##+++",
        "OOO##O+##+O##OOO",
        ".OO..O+##+O..OO.",
        "....O++##++O....",
        "...O##+##+##O...",
        "..+##O+##O+##O..",
        "...O..+##O..O...",
        "......+##O......",
        ".......OO.......",
    ], {".": (0, 0), "O": (195, 170), "#": (230, 215), "+": (255, 250)})

    # fx_shard.png
    save_grey_mask("fx_shard", [
        "................",
        ".......++.......",
        "......++++......",
        ".....++##+O.....",
        "....++####O.....",
        "...++#####+O....",
        "...+#######O....",
        "..+########O....",
        "..O########O....",
        "...O######O.....",
        "...O######O.....",
        "....O####O......",
        "....O###O.......",
        ".....O#O........",
        "......O.........",
        "................",
    ], {".": (0, 0), "O": (195, 195), "#": (228, 225), "+": (255, 255)})

    # fx_spark.png (Ember + Brass + Glint)
    spark = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    spx2 = spark.load()
    spark_grid = [
        ".......B3.......",
        ".......B4.......",
        "......B3B3......",
        "...E2..GL..E2...",
        "....E3B4GLB4E3..",
        "......GLGL......",
        "..B3GLGLGLGLB3..",
        "B2B4GLGLGLGLB4B2",
        "..B3GLGLGLGLB3..",
        "......GLGL......",
        "....E3B4GLB4E3..",
        "...E2..GL..E2...",
        "......B3B3......",
        ".......B4.......",
        ".......B3.......",
        "................",
    ]
    for y, row in enumerate(spark_grid):
        for x in range(16):
            ch = row[x * 2] if False else None  # use token list below cleanly
    # Direct crisp spark pixel placement using exact palette tokens:
    for (x, y), tok in [
        ((7, 1), "B3"), ((8, 1), "B3"), ((7, 2), "B4"), ((8, 2), "B4"),
        ((7, 13), "B3"), ((8, 13), "B3"), ((7, 12), "B4"), ((8, 12), "B4"),
        ((1, 7), "B3"), ((1, 8), "B3"), ((2, 7), "B4"), ((2, 8), "B4"),
        ((14, 7), "B3"), ((14, 8), "B3"), ((13, 7), "B4"), ((13, 8), "B4"),
        ((4, 4), "E2"), ((11, 4), "E2"), ((4, 11), "E2"), ((11, 11), "E2"),
        ((5, 5), "E3"), ((10, 5), "E3"), ((5, 10), "E3"), ((10, 10), "E3"),
    ]:
        spx2[x, y] = PAL[tok]
    for y in range(3, 13):
        for x in range(6, 10):
            spx2[x, y] = PAL["GL"] if 7 <= x <= 8 and 5 <= y <= 10 else PAL["E4"]
    for x in range(3, 13):
        for y in range(6, 10):
            spx2[x, y] = PAL["GL"] if 7 <= y <= 8 and 5 <= x <= 10 else PAL["E4"]
    out["fx_spark.png"] = spark

    # fx_flame.png (16x48 animated 3 frames, Ember ramp)
    flame_img = Image.new("RGBA", (16, 48), (0, 0, 0, 0))
    flpx = flame_img.load()
    flame_frames = [
        [
            "................",
            ".......2........",
            "......232.......",
            ".....12421......",
            ".....13431......",
            "....1244421.....",
            "....1234321.....",
            "...012343210....",
            "...012333210....",
            "...012232210....",
            "....0122210.....",
            "....0011100.....",
            ".....00000......",
            "................",
            "................",
            "................",
        ],
        [
            ".......2........",
            "......23........",
            "......132.......",
            ".....12431......",
            "....1234421.....",
            "....1234321.....",
            "...012443210....",
            "...012343210....",
            "...012332210....",
            "...012232100....",
            "....0122210.....",
            ".....01110......",
            "......000.......",
            "................",
            "................",
            "................",
        ],
        [
            "........2.......",
            ".......32.......",
            "......231.......",
            ".....13421......",
            ".....124321.....",
            "....0134321.....",
            "....01244210....",
            "...012343210....",
            "...012333210....",
            "....0123210.....",
            "....0122210.....",
            ".....01110......",
            "......000.......",
            "................",
            "................",
            "................",
        ],
    ]
    fl_map = {".": ".", "0": "E0", "1": "E1", "2": "E2", "3": "E3", "4": "E4"}
    for f, rows in enumerate(flame_frames):
        oy = f * 16
        for y, row in enumerate(rows):
            for x, ch in enumerate(row):
                flpx[x, oy + y] = PAL[fl_map[ch]]
    out["fx_flame.png"] = flame_img
    out["fx_flame.png.mcmeta"] = json.dumps({"animation": {"frametime": 3}}, indent=2) + "\n"
    return out


def _uv128(px0: float, py0: float, gw: float, gh: float) -> list[float]:
    return [px0 / 8.0, py0 / 4.0, (px0 + gw) / 8.0, (py0 + gh) / 4.0]


def _box(name: str, frm: list[float], to: list[float], face_specs: dict, rot: dict | None = None,
         forge_data: dict | None = None) -> dict:
    dx, dy, dz = abs(to[0] - frm[0]), abs(to[1] - frm[1]), abs(to[2] - frm[2])
    faces = {}
    for fname, spec in face_specs.items():
        if fname in ("up", "down"):
            gw, gh = dx, dz
        elif fname in ("north", "south"):
            gw, gh = dx, dy
        else:
            gw, gh = dz, dy
        tex_var, px0, py0 = spec[:3]
        uv = [px0, py0, px0 + gw, py0 + gh] if tex_var == "#ember" else _uv128(px0, py0, gw, gh)
        fobj = {"texture": tex_var, "uv": uv}
        if fname == "down" and frm[1] == 0:
            fobj["cullface"] = "down"
        if len(spec) > 3:
            fobj.update(spec[3])
        faces[fname] = fobj
    el = {"name": name, "from": frm, "to": to, "faces": faces}
    if rot:
        el["rotation"] = rot
    if forge_data:
        el["neoforge_data"] = forge_data
    return el


def _kettle_model(lit: bool) -> dict:
    v_y = 16  # cold copper (0,16), lit copper (16,16)
    v_x = 16 if lit else 0
    elements = []

    # M6 Shared Slate Base: 14x14x1 + 12x12x1 chamfer course
    elements.append(_box("slate_slab", [1, 0, 1], [15, 1, 15], {
        "up": ("#sheet", 0, 0), "down": ("#sheet", 0, 0),
        "north": ("#sheet", 16, 4), "south": ("#sheet", 16, 4),
        "east": ("#sheet", 16, 4), "west": ("#sheet", 16, 4),
    }))
    elements.append(_box("slate_chamfer", [2, 1, 2], [14, 2, 14], {
        "up": ("#sheet", 1, 1),
        "north": ("#sheet", 16, 0), "south": ("#sheet", 16, 0),
        "east": ("#sheet", 16, 0), "west": ("#sheet", 16, 0),
    }))

    # Wrought-iron Firebox (on slate y=2..4.8) with 3-slit front grate peeking cleanly over bottle rail
    elements.append(_box("firebox_core", [2, 2, 3], [14, 4.8, 14], {
        "up": ("#sheet", 48, 0), "down": ("#sheet", 48, 0),
        "north": ("#sheet", 48, 0), "south": ("#sheet", 48, 0),
        "east": ("#sheet", 48, 0), "west": ("#sheet", 48, 0),
    }))
    # Front iron firebox left pier & fuel hatch frame (x=1..5, z=1..3)
    elements.append(_box("firebox_front_left", [1, 2, 1], [5, 4.8, 3], {
        "up": ("#sheet", 48, 0), "north": ("#sheet", 48, 0), "west": ("#sheet", 48, 0), "east": ("#sheet", 48, 0),
    }))
    # Front iron firebox right pier & dial plinth (x=11..15, z=1..3)
    elements.append(_box("firebox_front_right", [11, 2, 1], [15, 4.3, 3], {
        "up": ("#sheet", 48, 0), "north": ("#sheet", 48, 0), "east": ("#sheet", 48, 0), "west": ("#sheet", 48, 0),
    }))
    # Ceramic burner dial base plate at (13.9, 4.3, 1.9)
    elements.append(_box("burner_dial_face", [12, 4.3, 0.9], [15, 5.3, 2.9], {
        "up": ("#sheet", 96, 0), "north": ("#sheet", 96, 0), "south": ("#sheet", 96, 0),
        "east": ("#sheet", 96, 0), "west": ("#sheet", 96, 0),
    }))
    # Grate front bars (4 narrow vertical iron bars across x=5..11 leaving 3 visible slits up to y=4.8)
    for gx in (5, 7, 9, 10):
        elements.append(_box(f"grate_bar_{gx}", [gx, 2, 1], [gx + 1, 4.8, 2], {
            "north": ("#sheet", 48, 16), "east": ("#sheet", 48, 16), "west": ("#sheet", 48, 16), "up": ("#sheet", 48, 16),
        }))
    # Ember bed behind the slits (lit uses #ember with forge_data block_light 15)
    elements.append(_box(
        "ember_grate_bed", [5, 2.8, 2], [11, 4.8, 3],
        {"north": ("#ember", 5, 8, {"shade": False}) if lit else ("#sheet", 88, 32)},
        forge_data={"block_light": 15} if lit else None,
    ))

    # M2 Chamfered Copper Cauldron around interior [3..11] x [4..14], flat level rim y=12 all around
    elements.append(_box("cauldron_floor", [3, 4, 4], [11, 5, 14], {
        "up": ("#sheet", 32, 16), "down": ("#sheet", v_x, v_y),
    }))
    elements.append(_box("cauldron_wall_near", [3, 5, 3], [11, 12, 4], {
        "north": ("#sheet", v_x, v_y + 2), "south": ("#sheet", 32, 2),
        "east": ("#sheet", v_x, v_y + 2), "west": ("#sheet", v_x, v_y + 2),
        "up": ("#sheet", v_x, v_y), "down": ("#sheet", v_x, v_y + 14),
    }))
    elements.append(_box("cauldron_wall_back", [3, 5, 14], [11, 12, 15], {
        "south": ("#sheet", v_x, v_y + 2), "north": ("#sheet", 32, 2),
        "east": ("#sheet", v_x, v_y + 2), "west": ("#sheet", v_x, v_y + 2),
        "up": ("#sheet", v_x, v_y), "down": ("#sheet", v_x, v_y + 14),
    }))
    elements.append(_box("cauldron_wall_west", [2, 5, 4], [3, 12, 14], {
        "west": ("#sheet", v_x, v_y + 2), "east": ("#sheet", 32, 2),
        "north": ("#sheet", v_x, v_y + 2), "south": ("#sheet", v_x, v_y + 2),
        "up": ("#sheet", v_x, v_y), "down": ("#sheet", v_x, v_y + 14),
    }))
    elements.append(_box("cauldron_wall_east", [11, 5, 4], [12, 12, 14], {
        "east": ("#sheet", v_x, v_y + 2), "west": ("#sheet", 32, 2),
        "north": ("#sheet", v_x, v_y + 2), "south": ("#sheet", v_x, v_y + 2),
        "up": ("#sheet", v_x, v_y), "down": ("#sheet", v_x, v_y + 14),
    }))
    # Pouring lip & top rim accents
    elements.append(_box("cauldron_pour_lip", [6, 9, 2], [8, 10, 3], {
        "up": ("#sheet", 32, 0), "down": ("#sheet", v_x, v_y + 14),
        "north": ("#sheet", v_x, v_y), "east": ("#sheet", v_x, v_y), "west": ("#sheet", v_x, v_y),
    }))
    # Cradle hoops on flanks (wrought iron)
    elements.append(_box("cradle_strap_west", [1, 7, 6], [2, 8, 12], {
        "west": ("#sheet", 48, 20), "north": ("#sheet", 48, 20), "south": ("#sheet", 48, 20),
        "up": ("#sheet", 48, 20), "down": ("#sheet", 48, 20),
    }))

    # M7 Bracketed Walnut Bottle Rail (y=2.6..3.6, z=-2.4..0.6, keeping RAIL_TOP=3.6, RAIL_Z=-1.1)
    elements.append(_box("bottle_rail", [0.5, 2.6, -2.4], [15.5, 3.6, 0.6], {
        "up": ("#sheet", 64, 0), "down": ("#sheet", 64, 8),
        "north": ("#sheet", 64, 10), "south": ("#sheet", 64, 10),
        "east": ("#sheet", 64, 10), "west": ("#sheet", 64, 10),
    }))
    for bx in (1.5, 13.0):
        elements.append(_box(f"rail_bracket_{int(bx)}", [bx, 1, -1.4], [bx + 1.5, 2.6, 1.0], {
            "north": ("#sheet", 64, 14), "east": ("#sheet", 64, 14), "west": ("#sheet", 64, 14),
            "down": ("#sheet", 64, 14),
        }))

    # Spout Rail Posts + Horizontal Bar + Copper Feed Pipe
    for px0, y0 in ((0.5, 4.8), (14.5, 4.5)):
        elements.append(_box(f"spout_post_{int(px0)}", [px0, y0, 1], [px0 + 1, 10, 2], {
            "north": ("#sheet", 48, 16), "south": ("#sheet", 48, 16),
            "east": ("#sheet", 48, 16), "west": ("#sheet", 48, 16), "up": ("#sheet", 48, 16),
        }))
    elements.append(_box("spout_rail_bar", [1.5, 9, 1], [14.5, 10, 2], {
        "north": ("#sheet", 48, 16), "south": ("#sheet", 48, 16),
        "up": ("#sheet", 48, 16), "down": ("#sheet", 48, 16),
    }))
    elements.append(_box("spout_feed_pipe", [6.5, 5.0, 2.0], [7.5, 9.0, 3.0], {
        "up": ("#sheet", v_x, v_y + 2), "down": ("#sheet", v_x, v_y + 2),
        "north": ("#sheet", v_x, v_y + 2), "east": ("#sheet", v_x, v_y + 2), "west": ("#sheet", v_x, v_y + 2),
    }))

    # Walnut Dose Tray (right-to-left: x=12.2..15.8, z=4..10)
    elements.append(_box("dose_tray_base", [12, 3.5, 4], [16, 4.5, 10], {
        "up": ("#sheet", 64, 8), "down": ("#sheet", 64, 12),
        "north": ("#sheet", 64, 12), "south": ("#sheet", 64, 12),
        "east": ("#sheet", 64, 12), "west": ("#sheet", 64, 12),
    }))

    # M4 One Rotated Element Group: 22.5 deg Walnut Lectern & Open Recipe Book (on iron stem)
    elements.append(_box("lectern_stem", [13.5, 4.8, 13], [14.5, 8.5, 14], {
        "north": ("#sheet", 48, 16), "south": ("#sheet", 48, 16),
        "east": ("#sheet", 48, 16), "west": ("#sheet", 48, 16),
    }))
    lectern_rot = {"origin": [14.0, 8.5, 13.5], "axis": "x", "angle": 22.5}
    elements.append(_box("lectern_board", [12, 8.0, 11.5], [16, 9.0, 15.5], {
        "up": ("#sheet", 120, 0), "down": ("#sheet", 64, 20),
        "north": ("#sheet", 64, 20), "south": ("#sheet", 64, 20),
        "east": ("#sheet", 64, 20), "west": ("#sheet", 64, 20),
    }, rot=lectern_rot))
    elements.append(_box("lectern_page_block", [12.5, 8.2, 12.0], [15.5, 9.2, 15.0], {
        "up": ("#sheet", 112, 0),
        "north": ("#sheet", 112, 0), "south": ("#sheet", 112, 0),
        "east": ("#sheet", 112, 0), "west": ("#sheet", 112, 0),
    }, rot=lectern_rot))

    # Iron Paddle Hook (x=0..2, y=10..12, z=7..9)
    elements.append(_box("paddle_hook", [0, 10, 7], [2, 11, 9], {
        "up": ("#sheet", 48, 24), "down": ("#sheet", 48, 24),
        "north": ("#sheet", 48, 24), "south": ("#sheet", 48, 24), "west": ("#sheet", 48, 24),
    }))
    elements.append(_box("lid_hook", [6, 11, 15], [8, 12, 16], {
        "up": ("#sheet", 48, 24), "down": ("#sheet", 48, 24),
        "south": ("#sheet", 48, 24), "east": ("#sheet", 48, 24), "west": ("#sheet", 48, 24),
    }))

    # By-product Iron Drawer (x=0..2, y=4.5..7, z=11..15)
    elements.append(_box("byproduct_drawer", [0, 4.5, 11], [2, 7.5, 15], {
        "up": ("#sheet", 88, 32), "down": ("#sheet", 48, 0),
        "north": ("#sheet", 48, 0), "south": ("#sheet", 48, 0), "west": ("#sheet", 48, 0),
    }))

    assert len(elements) <= 48, f"Kettle budget exceeded: {len(elements)}"
    textures = {
        "particle": "immersive_brewing:block/station_kettle",
        "sheet": "immersive_brewing:block/station_kettle",
    }
    if lit:
        textures["ember"] = "immersive_brewing:block/ember_bed"
    return {"parent": "block/block", "textures": textures, "elements": elements}


def _geo_cube(origin_mc: list[float], size: list[float], px0: float, py0: float) -> dict:
    # Convert Minecraft [0..16] origin (min corner) to Bedrock geo (-X) origin
    x0, y0, z0 = origin_mc
    sx, sy, sz = size
    origin_geo = [-(x0 + sx), y0, z0]
    uv = {}
    face_dims = {
        "north": (sx, sy), "south": (sx, sy),
        "east": (sz, sy), "west": (sz, sy),
        "up": (sx, sz), "down": (sx, sz),
    }
    for fname, (gw, gh) in face_dims.items():
        uv[fname] = {"uv": [px0, py0], "uv_size": [gw, gh]}
    return {"origin": origin_geo, "size": [sx, sy, sz], "uv": uv}


def build_kettle_rig() -> tuple[str, str]:
    geo = {
        "format_version": "1.12.0",
        "minecraft:geometry": [
            {
                "description": {
                    "identifier": "geometry.immersive_brewing.kettle_apparatus",
                    "texture_width": 128,
                    "texture_height": 64,
                    "visible_bounds_width": 2,
                    "visible_bounds_height": 2,
                    "visible_bounds_offset": [0, 1, 0],
                },
                "bones": [
                    {"name": "root", "pivot": [0.0, 0.0, 0.0]},
                    {
                        "name": "burner_knob",
                        "parent": "root",
                        "pivot": [-13.5, 5.0, 1.9],
                        "cubes": [
                            _geo_cube([12.5, 5.0, 0.9], [2.0, 1.0, 2.0], 32, 32),
                            _geo_cube([13.0, 6.0, 0.9], [1.0, 1.0, 1.0], 40, 32),
                        ],
                    },
                    {
                        "name": "fuel_door",
                        "parent": "root",
                        "pivot": [-1.2, 2.6, 0.8],
                        "cubes": [
                            _geo_cube([1.2, 2.6, 0.5], [3.0, 2.0, 1.0], 48, 32),
                            _geo_cube([2.2, 3.1, 0.0], [1.0, 1.0, 1.0], 80, 0),
                        ],
                    },
                    {
                        "name": "carriage",
                        "parent": "root",
                        "pivot": [-8.0, 9.5, 1.5],
                        "cubes": [
                            _geo_cube([7.0, 8.8, 0.5], [2.0, 1.6, 2.0], 16, 32),
                            _geo_cube([7.5, 9.2, -1.5], [1.0, 1.0, 2.0], 16, 36),
                            _geo_cube([7.5, 8.2, -1.6], [1.0, 1.0, 1.0], 24, 32),
                        ],
                    },
                    {
                        "name": "nozzle_valve",
                        "parent": "carriage",
                        "pivot": [-8.0, 10.1, -1.0],
                        "cubes": [
                            _geo_cube([7.0, 10.1, -1.5], [2.0, 1.0, 1.0], 24, 38),
                        ],
                    },
                    {
                        "name": "lid",
                        "parent": "root",
                        "pivot": [-7.0, 12.0, 15.0],
                        "rotation": [-80.0, 0.0, 0.0],
                        "cubes": [
                            _geo_cube([2.5, 12.0, 15.5], [9.0, 1.0, 9.0], 0, 32),
                            _geo_cube([3.5, 12.0, 14.5], [7.0, 1.0, 1.0], 1, 32),
                            _geo_cube([3.5, 12.0, 24.5], [7.0, 1.0, 1.0], 1, 46),
                            _geo_cube([3.5, 13.0, 16.0], [7.0, 1.0, 8.0], 1, 33),
                            _geo_cube([5.0, 14.0, 19.5], [1.0, 1.0, 1.0], 80, 0),
                            _geo_cube([8.0, 14.0, 19.5], [1.0, 1.0, 1.0], 80, 0),
                            _geo_cube([5.0, 15.0, 19.5], [4.0, 1.0, 1.0], 64, 8),
                        ],
                    },
                    {
                        "name": "page",
                        "parent": "root",
                        "pivot": [-14.0, 9.4, 13.5],
                        "rotation": [22.5, 0.0, 0.0],
                        "cubes": [
                            _geo_cube([12.6, 9.3, 12.1], [1.4, 0.5, 2.8], 112, 0),
                        ],
                    },
                ],
            }
        ],
    }
    geo_text = json.dumps(geo, indent=2) + "\n"

    anim = {
        "format_version": "1.8.0",
        "animations": {
            "burner_click": {
                "animation_length": 0.3,
                "bones": {
                    "burner_knob": {
                        "position": {
                            "0": [0.0, 0.0, 0.0],
                            "0.08": {"vector": [0.0, -0.15, 0.0], "easing": "easeOutQuad"},
                            "0.3": {"vector": [0.0, 0.0, 0.0], "easing": "easeOutBack"},
                        }
                    }
                },
            },
            "fuel_open": {
                "animation_length": 0.6,
                "bones": {
                    "fuel_door": {
                        "rotation": {
                            "0": [0.0, 0.0, 0.0],
                            "0.16": {"vector": [0.0, -40.0, 0.0], "easing": "easeOutCubic"},
                            "0.42": {"vector": [0.0, -32.0, 0.0], "easing": "easeInOutSine"},
                            "0.6": {"vector": [0.0, 0.0, 0.0], "easing": "easeOutBack"},
                        }
                    }
                },
            },
            "spout_open": {
                "animation_length": 1.0,
                "bones": {
                    "nozzle_valve": {
                        "rotation": {
                            "0": [0.0, 0.0, 0.0],
                            "1": {"vector": [0.0, 90.0, 0.0], "easing": "easeOutBack"},
                        }
                    },
                    "carriage": {
                        "position": {
                            "0": [0.0, 0.0, 0.0],
                            "1": {"vector": [0.0, -0.18, 0.0], "easing": "easeOutQuad"},
                        }
                    },
                },
            },
            "lid_lift": {
                "animation_length": 0.8,
                "bones": {
                    "lid": {
                        "rotation": {
                            "0": [0.0, 0.0, 0.0],
                            "0.25": {"vector": [14.0, 0.0, 0.0], "easing": "easeOutQuad"},
                            "0.6": {"vector": [-4.0, 0.0, 0.0], "easing": "easeInOutSine"},
                            "0.8": {"vector": [0.0, 0.0, 0.0], "easing": "easeOutQuad"},
                        },
                        "position": {
                            "0": [0.0, 0.0, 0.0],
                            "0.25": {"vector": [0.0, 0.45, 0.0], "easing": "easeOutQuad"},
                            "0.8": {"vector": [0.0, 0.0, 0.0], "easing": "easeOutBack"},
                        },
                    }
                },
            },
            "page_turn": {
                "animation_length": 0.6,
                "bones": {
                    "page": {
                        "rotation": {
                            "0": [0.0, 0.0, 0.0],
                            "0.42": {"vector": [0.0, -172.0, 0.0], "easing": "easeOutCubic"},
                            "0.6": {"vector": [0.0, -180.0, 0.0], "easing": "easeOutBack"},
                        }
                    }
                },
            },
        },
    }
    anim_text = json.dumps(anim, indent=2) + "\n"
    return geo_text, anim_text


def outputs() -> dict[str, Image.Image | str]:
    files: dict[str, Image.Image | str] = {
        f"{ASSET_REL}/textures/block/station_kettle.png": build_station_kettle(),
    }
    ember_img, ember_meta = build_ember_bed()
    files[f"{ASSET_REL}/textures/block/ember_bed.png"] = ember_img
    files[f"{ASSET_REL}/textures/block/ember_bed.png.mcmeta"] = ember_meta
    for name, content in build_liquids_and_fx().items():
        files[f"{ASSET_REL}/textures/block/{name}"] = content
    files[f"{ASSET_REL}/models/block/brewers_kettle.json"] = json.dumps(_kettle_model(False), indent=2) + "\n"
    files[f"{ASSET_REL}/models/block/brewers_kettle_lit.json"] = json.dumps(_kettle_model(True), indent=2) + "\n"
    geo_text, anim_text = build_kettle_rig()
    files[f"{ASSET_REL}/geo/kettle_apparatus.geo.json"] = geo_text
    files[f"{ASSET_REL}/animations/kettle_apparatus.animation.json"] = anim_text
    return files


def main(argv: list[str] | None = None) -> int:
    return run_cli("author_kettle", outputs, argv)


if __name__ == "__main__":
    sys.exit(main())
