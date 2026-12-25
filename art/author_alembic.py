#!/usr/bin/env python3
"""Authors Phase V3 assets for the Alembic visual overhaul (sections 6.3 & 7.4):
  - textures/block/station_alembic.png (128x64, strictly Section 5.1 palette)
  - models/block/alembic.json & alembic_glass.json (1:1 UVs, M2/M3/M4/M5/M6/M8)
  - geo/alembic_apparatus.geo.json & animations/alembic_apparatus.animation.json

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
    # Glass & Glint
    "GB": (0xCF, 0xE6, 0xE6, 62),    # ~24% alpha glass body (60..92 allowed)
    "GE": (0x7F, 0xA6, 0xA8, 255),   # crisp glass edge
    "GE_S": (0x7F, 0xA6, 0xA8, 124), # soft translucent glass rim
    "GL": (0xFF, 0xFF, 0xFF, 255),   # specular glint
    "GL_S": (0xFF, 0xFF, 0xFF, 155), # soft translucent specular glint
    # Line
    "LN": (0x17, 0x13, 0x1A, 0xFF),
}


def paint_rect(px, x0: int, y0: int, w: int, h: int, fn) -> None:
    for dy in range(h):
        for dx in range(w):
            px[x0 + dx, y0 + dy] = PAL[fn(dx, dy, w, h)]


def paint_grid(px, x0: int, y0: int, grid: list[str], tok_map: dict[str, str]) -> None:
    for dy, row in enumerate(grid):
        for dx, ch in enumerate(row):
            px[x0 + dx, y0 + dy] = PAL[tok_map[ch]]


def build_station_alembic() -> Image.Image:
    img = Image.new("RGBA", (128, 64), (0, 0, 0, 0))
    px = img.load()

    # 1. (0, 0)..(32, 16): Shared Slate Plinth (M6 bevelled slab)
    def slate_top(x: int, y: int, w: int, h: int) -> str:
        if x in (0, w - 1) or y in (0, h - 1):
            return "S3" if (x == 0 or y == 0) else "S0"
        if x in (1, w - 2) or y in (1, h - 2):
            return "S2" if (x == 1 or y == 1) else "S1"
        return "S2" if ((x + y) % 5 == 0) else "S1"

    def slate_side(x: int, y: int, w: int, h: int) -> str:
        if y % 4 == 0:
            return "S3" if x % 3 != 2 else "S2"
        if x in (0, w - 1):
            return "S0"
        return "S1"

    paint_rect(px, 0, 0, 16, 16, slate_top)
    paint_rect(px, 16, 0, 16, 16, slate_side)

    # 2. (0, 16)..(32, 32): Hammered Copper Cucurbit & Swan-Neck / Onion Head
    def copper_body(x: int, y: int, w: int, h: int) -> str:
        # Riveted hoop seam near y=3 and y=11, tiny patina specks tucked right into y=3 seam (<3%)
        if y == 3:
            if x in (2, 13):
                return "T0"
            if x % 4 == 0:
                return "I3"
            return "I1"
        if y == 4:
            if x in (5, 11):
                return "T1"
            return "C3" if x % 2 == 0 else "C2"
        if y >= 13:
            return "C0" if (x % 3 == 0) else "C1"
        if x == 0 or y == 0:
            return "C3"
        if x == w - 1 or y == h - 1:
            return "C0"
        return "C3" if (x + y * 2) % 7 == 0 and x < 10 else ("C1" if (x * 3 + y) % 8 == 0 else "C2")

    def copper_swan(x: int, y: int, w: int, h: int) -> str:
        if y == 0:
            return "C3" if x % 3 != 0 else "C4"
        if y == h - 1:
            return "C0"
        return "C2" if (x + y * 2) % 4 != 0 else "C1"

    paint_rect(px, 0, 16, 16, 16, copper_body)
    paint_rect(px, 16, 16, 16, 16, copper_swan)

    # 3. (32, 0)..(48, 32): Wrought Iron (firebox, trestles, cradle, clamp)
    def iron_plate(x: int, y: int, w: int, h: int) -> str:
        if x in (0, w - 1) or y in (0, h - 1):
            return "I2" if (x == 0 or y == 0) else "I0"
        if (x in (2, 13) and y in (2, 13)) or (x in (2, 13) and y == 7):
            return "I3"
        return "I1" if ((x + y) % 3 != 0) else "I2"

    def iron_dark(x: int, y: int, w: int, h: int) -> str:
        if x == 0 or y == 0:
            return "I2"
        return "I0" if (x + y) % 2 == 0 else "I1"

    paint_rect(px, 32, 0, 16, 16, iron_plate)
    paint_rect(px, 32, 16, 16, 16, iron_dark)

    # 4. (48, 0)..(64, 32): Oiled Walnut (input tray w/ subtle rings, receiver stand, lever handle)
    def walnut_tray(x: int, y: int, w: int, h: int) -> str:
        # Crisp beveled walnut border + 2 subtle worn rings matching input bottle area
        if x == 0 or y == 0:
            return "W3"
        if x == w - 1 or y == h - 1:
            return "W0"
        for cx, cy in ((3, 3), (8, 3), (3, 8)):
            d = abs(x - cx) + abs(y - cy)
            if d == 2:
                return "W1"
        return "W3" if (y % 4 == 1 and x % 3 != 0) else "W2"

    def walnut_plank(x: int, y: int, w: int, h: int) -> str:
        if x == 0 or y == 0:
            return "W3"
        if y == h - 1 or x == w - 1:
            return "W0"
        return "W2" if ((x + y * 2) % 3 != 0) else "W1"

    paint_rect(px, 48, 0, 16, 16, walnut_tray)
    paint_rect(px, 48, 16, 16, 16, walnut_plank)

    # 5. (64, 0)..(80, 32): Brass Fittings, Mode Plate, Ceramic Dial Face & Manifold
    def brass_plate(x: int, y: int, w: int, h: int) -> str:
        if x == 0 or y == 0:
            return "B3"
        if x == w - 1 or y == h - 1:
            return "B0"
        if (x in (1, w - 2) and y in (1, h - 2)):
            return "B4"
        return "B2" if (x + y) % 4 != 0 else "B1"

    paint_rect(px, 64, 0, 8, 8, brass_plate)     # Solid chamfered brass (64..72, 0..8)
    paint_rect(px, 64, 8, 8, 8, brass_plate)     # Mode plate housing (64..72, 8..16)
    # Engraved brass mode plate front (72..80, 0..8): Purify-up / Reclaim-down tick marks
    def mode_face(x: int, y: int, w: int, h: int) -> str:
        if x == 0 or y == 0:
            return "B3"
        if x == w - 1 or y == h - 1:
            return "B0"
        if x == 1 and y == 0:
            return "B4"
        if x == 1 and y == 1:
            return "I0"
        return "B2"

    paint_rect(px, 72, 0, 8, 8, mode_face)
    # Small burner ceramic dial face (72..80, 8..16) with 4 brass detent ticks
    def dial_face(x: int, y: int, w: int, h: int) -> str:
        if x == 0 or y == 0 or x == w - 1 or y == h - 1:
            return "B1" if (x + y) % 2 == 0 else "K1"
        return "K3" if (x in (1, 2) and y in (1, 2)) else "K2"

    paint_rect(px, 72, 8, 8, 8, dial_face)
    # Coolant riser & manifold bronze/copper bands (64..80, 16..32)
    paint_rect(px, 64, 16, 16, 16, copper_swan)

    # Condenser rings: dark wrought iron collar w/ brass rivet trim (80..96, 32..48)
    def iron_collar(x: int, y: int, w: int, h: int) -> str:
        if x == 0 or y == 0:
            return "B2" if x % 3 == 1 else "I3"
        if x == w - 1 or y == h - 1:
            return "I0"
        return "I1" if (x + y) % 3 != 0 else "I2"

    paint_rect(px, 80, 32, 16, 16, iron_collar)

    # 6. (80, 0)..(96, 32): Translucent Glass Panels (clear interior so coil, coolant & receiver fill shine through)
    def paint_glass_panel(x0: int, y0: int, w: int, h: int, *, side_rims_only: bool = False, glint: bool = True) -> None:
        rw = max(1, int(math.ceil(w)))
        rh = max(1, int(math.ceil(h)))
        for dy in range(rh):
            for dx in range(rw):
                on_border = (dx == 0 or dx == rw - 1) if side_rims_only else (dx == 0 or dy == 0 or dx == rw - 1 or dy == rh - 1)
                is_glint = glint and (rw >= 3 and rh >= 3 and dx == 1 and dy == 1)
                if is_glint:
                    tok = "GL_S"
                elif on_border:
                    tok = "GE_S"
                else:
                    tok = "GB"
                px[x0 + dx, y0 + dy] = PAL[tok]

    paint_glass_panel(80, 0, 4, 4, side_rims_only=True)   # cond_glass_core 3.6x4.0
    paint_glass_panel(84, 0, 5, 4, side_rims_only=True)   # cond_glass_ns 4.4x4.0
    for dy in range(4):                                   # sight_glass 1.0x3.6
        px[90, dy] = PAL["GL_S" if dy == 1 else "GB"]
    # receiver_glass_body (x/z 3.0..3.6 x 2.8): clear top/interior, soft rim on sides & base, 1 glint px
    for dy in range(3):
        for dx in range(4):
            if dx == 1 and dy == 1:
                tok = "GL_S"
            elif dx in (0, 3) or dy == 2:
                tok = "GE_S"
            else:
                tok = "GB"
            px[80 + dx, 8 + dy] = PAL[tok]
    paint_glass_panel(85, 8, 4, 4, glint=False)           # receiver_glass caps
    px[90, 8] = PAL["GL_S"]                               # receiver_glass_neck (1.4 x 1.0)
    px[91, 8] = PAL["GB"]
    paint_glass_panel(80, 16, 8, 8)                       # shared fallback glass pane
    px[81, 18] = PAL["GL_S"]

    # 7. (96, 0)..(112, 32): Ceramic Waste Crock & Alchemical Salt Crust
    def ceramic_ext(x: int, y: int, w: int, h: int) -> str:
        if y == 0:
            return "K4"
        if y == h - 1:
            return "K0"
        if x == 0:
            return "K3"
        return "K1" if (x + y) % 5 == 0 else "K2"

    def salt_crust(x: int, y: int, w: int, h: int) -> str:
        return "K4" if (x * 3 + y) % 4 == 0 else ("P3" if (x + y) % 2 == 0 else "K3")

    paint_rect(px, 96, 0, 16, 16, ceramic_ext)
    paint_rect(px, 96, 16, 16, 16, salt_crust)

    # 8. (112, 0)..(128, 32): Rig Parts (Dial knob, Reward pips, Drip, Spoke & Brass Ring Regions)
    # (112, 0)..(120, 8): Burner dial ticks / pips / brass knob
    paint_rect(px, 112, 0, 8, 8, brass_plate)
    # Quality reward pip sprite (120, 0)..(124, 4)
    paint_grid(px, 120, 0, [
        ".32.",
        "3421",
        "2310",
        ".10.",
    ], {".": ".", "0": "B0", "1": "B1", "2": "B2", "3": "B3", "4": "B4"})
    # Dial indicator & tick dot (124, 0)..(128, 8)
    paint_rect(px, 124, 0, 4, 4, lambda x, y, w, h: "B4" if y == 0 else "B2")
    paint_rect(px, 124, 4, 4, 4, lambda x, y, w, h: "I2")

    # Drip droplet sprite at (112, 8)..(114, 10) for 1x1x1 drip cube (and 2x2 fallback)
    px[112, 8] = PAL["GB"]
    px[113, 8] = PAL["GL"]
    px[112, 9] = PAL["GE"]
    px[113, 9] = PAL["GB"]

    # 9. (0, 32)..(128, 48): Crossed-Plane Copper Coil Sprite + Valve Housing + Fuel Hatch + Clamp
    # (0, 32)..(8, 40): Helical copper condenser coil (transparent cutout background)
    paint_grid(px, 0, 32, [
        "..3421..",
        ".3421.0.",
        ".013421.",
        "..01342.",
        ".3421.0.",
        ".13421..",
        "..01342.",
        "...0120.",
    ], {".": ".", "0": "C0", "1": "C1", "2": "C2", "3": "C3", "4": "C4"})

    # (16, 32)..(32, 48): Fuel hatch door w/ brass pull & iron rivets
    def fuel_door(x: int, y: int, w: int, h: int) -> str:
        if x in (0, w - 1) or y in (0, h - 1):
            return "I2" if (x == 0 or y == 0) else "I0"
        if x in (1, 2) and y == 1:
            return "B3"
        return "I1"

    paint_rect(px, 16, 32, 8, 8, fuel_door)

    # (32, 32)..(48, 48): Clamp strap iron + clamp thumbscrew
    paint_rect(px, 32, 32, 8, 8, iron_plate)
    paint_rect(px, 40, 32, 8, 8, brass_plate)

    # (48, 32)..(64, 48): Valve body brass block w/ dark gland & rim
    paint_rect(px, 48, 32, 8, 8, brass_plate)
    paint_rect(px, 56, 32, 8, 8, walnut_plank)

    # (64, 32)..(80, 48): Waste crock interior & stoneware shadow
    paint_rect(px, 64, 32, 8, 8, ceramic_ext)
    paint_rect(px, 72, 32, 8, 8, lambda x, y, w, h: "S1" if (x + y) % 2 == 0 else "S0")

    return img


def _uv128(px0: float, py0: float, gw: float, gh: float) -> list[float]:
    return [round(px0 / 8.0, 4), round(py0 / 4.0, 4), round((px0 + gw) / 8.0, 4), round((py0 + gh) / 4.0, 4)]


def _box(name: str, frm: list[float], to: list[float], face_specs: dict, rot: dict | None = None) -> dict:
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
        uv = _uv128(px0, py0, gw, gh)
        fobj = {"texture": tex_var, "uv": uv}
        if fname == "down" and frm[1] == 0:
            fobj["cullface"] = "down"
        if len(spec) > 3:
            fobj.update(spec[3])
        faces[fname] = fobj
    el = {"name": name, "from": frm, "to": to, "faces": faces}
    if rot:
        el["rotation"] = rot
    return el


def _all_faces(tex: str, u: float, v: float) -> dict:
    return {f: (tex, u, v) for f in ("north", "south", "east", "west", "up", "down")}


def build_alembic_models() -> tuple[str, str]:
    opaque = []

    # 1. Shared 14x14 Slate Plinth & Chamfer (M6)
    opaque.append(_box("slate_slab", [1.0, 0.0, 1.0], [15.0, 1.0, 15.0], {
        "up": ("#sheet", 0, 0), "down": ("#sheet", 0, 0),
        "north": ("#sheet", 16, 4), "south": ("#sheet", 16, 4),
        "east": ("#sheet", 16, 4), "west": ("#sheet", 16, 4),
    }))
    opaque.append(_box("slate_chamfer", [1.5, 1.0, 1.5], [14.5, 2.0, 14.5], {
        "up": ("#sheet", 1, 1),
        "north": ("#sheet", 16, 0), "south": ("#sheet", 16, 0),
        "east": ("#sheet", 16, 0), "west": ("#sheet", 16, 0),
    }))

    # 2. Front-Right Oiled Walnut Input Tray (lowered/pulled back slightly so the firebox hearth shows clearly)
    opaque.append(_box("input_tray", [0.8, 2.0, 0.8], [7.0, 3.0, 4.0], {
        "up": ("#sheet", 48, 0), "down": ("#sheet", 48, 16),
        "north": ("#sheet", 48, 16), "south": ("#sheet", 48, 16),
        "east": ("#sheet", 48, 16), "west": ("#sheet", 48, 16),
    }))

    # 3. Burner Console & Riveted Fuel Bay (grounded on slate, bridging to firebox)
    opaque.append(_box("burner_console", [7.2, 2.0, 0.9], [9.8, 3.0, 5.2], {
        "up": ("#sheet", 72, 8), "north": ("#sheet", 32, 0),
        "east": ("#sheet", 32, 0), "west": ("#sheet", 32, 0),
    }))
    opaque.append(_box("fuel_bay", [9.8, 1.0, 0.8], [14.0, 3.0, 3.4], {
        "up": ("#sheet", 32, 0), "south": ("#sheet", 32, 0),
        "east": ("#sheet", 32, 0), "west": ("#sheet", 32, 0),
        "north": ("#sheet", 16, 32),
    }))

    # 4. Iron Firebox, Side Cradle Legs & Open Front Hearth Mouth
    opaque.append(_box("firebox_body", [2.0, 2.0, 5.2], [8.0, 4.2, 11.2], _all_faces("#sheet", 32, 0)))
    opaque.append(_box("firebox_pier_right", [2.0, 2.0, 4.2], [3.0, 4.2, 5.2], _all_faces("#sheet", 32, 0)))
    opaque.append(_box("firebox_pier_left", [7.0, 2.0, 4.2], [8.0, 4.2, 5.2], _all_faces("#sheet", 32, 0)))
    opaque.append(_box("firebox_lintel", [3.0, 3.2, 4.2], [7.0, 4.2, 5.2], _all_faces("#sheet", 32, 16)))
    opaque.append(_box("cradle_west", [1.4, 2.02, 6.2], [2.4, 5.62, 10.2], _all_faces("#sheet", 32, 0)))
    opaque.append(_box("cradle_east", [7.6, 2.02, 6.2], [8.6, 5.62, 10.2], _all_faces("#sheet", 32, 0)))

    # 5. Pot-Bellied Chamfered Copper Cucurbit (M2) + Vertical Sight Strip Brass Caps
    opaque.append(_box("cucurbit_core", [2.0, 4.2, 5.7], [8.0, 9.6, 10.9], _all_faces("#sheet", 0, 16)))
    opaque.append(_box("cucurbit_ns", [2.5, 4.22, 5.2], [7.5, 9.58, 11.4], _all_faces("#sheet", 0, 16)))
    opaque.append(_box("sight_cap_bot", [4.0, 4.2, 4.2], [6.0, 5.2, 5.2], _all_faces("#sheet", 64, 0)))
    opaque.append(_box("sight_cap_top", [4.0, 8.6, 4.2], [6.0, 9.6, 5.2], _all_faces("#sheet", 64, 0)))

    # 6. Three-Tier Onion Head, Clamp Collar, Charge Funnel & Mode Boss
    opaque.append(_box("head_clamp_collar", [1.8, 9.4, 5.6], [7.8, 10.4, 11.0], _all_faces("#sheet", 32, 32)))
    opaque.append(_box("head_tier1", [2.8, 10.4, 6.1], [7.2, 11.4, 10.5], _all_faces("#sheet", 0, 16)))
    opaque.append(_box("head_tier2", [3.4, 11.4, 6.7], [6.6, 12.4, 9.9], _all_faces("#sheet", 0, 16)))
    opaque.append(_box("head_crown", [4.0, 12.4, 7.3], [6.0, 13.4, 9.3], _all_faces("#sheet", 16, 16)))
    opaque.append(_box("charge_funnel", [4.2, 13.4, 7.5], [6.2, 14.6, 9.5], {
        "north": ("#sheet", 16, 16), "south": ("#sheet", 16, 16),
        "east": ("#sheet", 16, 16), "west": ("#sheet", 16, 16),
        "up": ("#sheet", 64, 0),
    }))
    opaque.append(_box("mode_boss", [6.4, 10.6, 7.4], [7.8, 12.6, 9.4], _all_faces("#sheet", 64, 0)))

    # 7. Swan Neck (single M4 rotated group at -22.5 deg Z)
    opaque.append(_box("swan_riser", [5.4, 13.4, 7.8], [6.6, 15.2, 9.0], _all_faces("#sheet", 16, 16)))
    opaque.append(_box(
        "swan_arm", [6.4, 14.2, 7.9], [12.4, 15.4, 9.1], _all_faces("#sheet", 16, 16),
        rot={"origin": [6.6, 14.8, 8.5], "axis": "z", "angle": -22.5},
    ))
    opaque.append(_box("swan_bridge", [11.6, 12.0, 8.0], [12.8, 13.2, 12.4], _all_faces("#sheet", 16, 16)))

    # 8. Condenser Stand, Jacket Collars, Coolant Funnel & Plumbed Left-Side Valve Column
    opaque.append(_box("cond_trestle_right", [10.0, 2.0, 10.2], [11.0, 6.8, 14.2], _all_faces("#sheet", 32, 0)))
    opaque.append(_box("cond_trestle_left", [13.2, 2.0, 10.2], [14.2, 6.8, 14.2], _all_faces("#sheet", 32, 0)))
    # Condenser ring collars & swan union collars -> dark iron + brass trim
    opaque.append(_box("cond_bot_ring", [10.2, 6.8, 9.8], [14.2, 7.8, 14.6], _all_faces("#sheet", 80, 32)))
    opaque.append(_box("cond_top_ring", [10.2, 11.8, 9.8], [14.2, 12.8, 14.6], _all_faces("#sheet", 80, 32)))
    opaque.append(_box("coolant_funnel", [12.0, 12.8, 10.8], [14.0, 14.2, 12.8], _all_faces("#sheet", 64, 0)))

    # Plumbed left-side coolant valve manifold (zero floating parts!)
    opaque.append(_box("valve_riser", [13.8, 2.02, 11.7], [14.8, 8.1, 12.7], {
        "north": ("#sheet", 16, 16, {"uv": [2.0, 4.0, 2.125, 5.525]}),
        "south": ("#sheet", 16, 16, {"uv": [2.0, 4.0, 2.125, 5.525]}),
        "east": ("#sheet", 16, 16, {"uv": [2.0, 4.0, 2.125, 5.525]}),
        "west": ("#sheet", 16, 16, {"uv": [2.0, 4.0, 2.125, 5.525]}),
        "up": ("#sheet", 16, 16),
        "down": ("#sheet", 16, 16),
    }))
    opaque.append(_box("valve_body", [13.2, 8.0, 11.4], [15.0, 9.4, 13.0], _all_faces("#sheet", 48, 32)))
    opaque.append(_box("valve_upper_return", [13.8, 9.4, 11.7], [14.8, 12.0, 12.7], _all_faces("#sheet", 16, 16)))

    # 9. Condensate Drain, Diverter Support, Walnut Receiver Stand & Hollow Ceramic Waste Crock
    opaque.append(_box("cond_drain_pipe", [11.7, 6.4, 8.0], [12.7, 7.4, 12.2], _all_faces("#sheet", 16, 16)))
    opaque.append(_box("diverter_housing", [11.4, 6.2, 7.4], [13.0, 7.6, 8.8], _all_faces("#sheet", 64, 0)))
    opaque.append(_box("diverter_post", [11.7, 2.0, 7.8], [12.7, 6.2, 8.8], _all_faces("#sheet", 32, 0)))
    opaque.append(_box("receiver_stand", [11.6, 2.0, 3.6], [15.0, 3.0, 7.0], _all_faces("#sheet", 48, 16)))

    opaque.append(_box("waste_base", [8.8, 2.0, 6.4], [10.8, 3.4, 8.8], {
        "up": ("#sheet", 72, 32), "down": ("#sheet", 96, 0),
        "north": ("#sheet", 96, 0), "south": ("#sheet", 96, 0),
        "east": ("#sheet", 96, 0), "west": ("#sheet", 96, 0),
    }))
    opaque.append(_box("waste_wall_n", [8.8, 3.4, 6.4], [10.8, 5.2, 6.9], _all_faces("#sheet", 96, 0)))
    opaque.append(_box("waste_wall_s", [8.8, 3.4, 8.3], [10.8, 5.2, 8.8], _all_faces("#sheet", 96, 0)))
    opaque.append(_box("waste_wall_w", [8.8, 3.4, 6.9], [9.3, 5.2, 8.3], _all_faces("#sheet", 96, 0)))
    opaque.append(_box("waste_wall_e", [10.3, 3.4, 6.9], [10.8, 5.2, 8.3], _all_faces("#sheet", 96, 0)))

    glass = [
        _box("sight_glass", [4.5, 5.0, 4.2], [5.5, 8.6, 5.2], _all_faces("#glass", 90, 0)),
        _box("cond_glass_core", [10.4, 7.8, 10.4], [14.0, 11.8, 14.0], {
            "east": ("#glass", 80, 0), "west": ("#glass", 80, 0),
            "north": ("#glass", 80, 0), "south": ("#glass", 80, 0),
        }),
        _box("cond_glass_ns", [10.9, 7.8, 10.0], [13.5, 11.8, 14.4], {
            "north": ("#glass", 80, 0), "south": ("#glass", 80, 0),
            "east": ("#glass", 84, 0), "west": ("#glass", 84, 0),
        }),
        _box("receiver_glass_body", [11.9, 3.0, 3.5], [14.9, 5.8, 7.1], {
            "north": ("#glass", 80, 8), "south": ("#glass", 80, 8),
            "east": ("#glass", 80, 8), "west": ("#glass", 80, 8),
            "up": ("#glass", 85, 8), "down": ("#glass", 85, 8),
        }),
        _box("receiver_glass_neck", [12.7, 5.8, 4.5], [14.1, 6.8, 5.9], {
            "north": ("#glass", 90, 8), "south": ("#glass", 90, 8),
            "east": ("#glass", 90, 8), "west": ("#glass", 90, 8),
        }),
    ]

    assert len(opaque) + len(glass) <= 48, f"Alembic combined M5 budget exceeded: {len(opaque)} + {len(glass)}"

    opaque_model = {
        "parent": "block/block",
        "textures": {
            "particle": "immersive_brewing:block/station_alembic",
            "sheet": "immersive_brewing:block/station_alembic",
        },
        "elements": opaque,
    }
    glass_model = {
        "parent": "block/block",
        "render_type": "minecraft:translucent",
        "textures": {
            "particle": "immersive_brewing:block/station_alembic",
            "glass": "immersive_brewing:block/station_alembic",
        },
        "elements": glass,
    }
    return json.dumps(opaque_model, indent=2) + "\n", json.dumps(glass_model, indent=2) + "\n"


def _geo_cube(origin_mc: list[float], size: list[float], face_uvs: dict[str, tuple[float, float]] | tuple[float, float]) -> dict:
    x0, y0, z0 = origin_mc
    sx, sy, sz = size
    origin_geo = [round(-(x0 + sx), 4), round(y0, 4), round(z0, 4)]
    face_dims = {
        "north": (sx, sy), "south": (sx, sy),
        "east": (sz, sy), "west": (sz, sy),
        "up": (sx, sz), "down": (sx, sz),
    }
    uv = {}
    for fname, (gw, gh) in face_dims.items():
        px0, py0 = face_uvs[fname] if isinstance(face_uvs, dict) else face_uvs
        uv[fname] = {"uv": [px0, py0], "uv_size": [round(gw, 4), round(gh, 4)]}
    return {"origin": origin_geo, "size": [sx, sy, sz], "uv": uv}


def build_alembic_rig() -> tuple[str, str]:
    geo = {
        "format_version": "1.12.0",
        "minecraft:geometry": [
            {
                "description": {
                    "identifier": "geometry.immersive_brewing.alembic_apparatus",
                    "texture_width": 128,
                    "texture_height": 64,
                    "visible_bounds_width": 2,
                    "visible_bounds_height": 2,
                    "visible_bounds_offset": [0, 1, 0],
                },
                "bones": [
                    {"name": "root", "pivot": [0.0, 0.0, 0.0]},
                    {
                        "name": "clamp",
                        "parent": "root",
                        "pivot": [-2.2, 10.0, 8.3],
                        "cubes": [
                            _geo_cube([1.6, 9.6, 7.1], [1.0, 2.8, 2.4], (32, 32)),
                            _geo_cube([1.3, 12.0, 7.7], [1.2, 1.0, 1.2], (40, 32)),
                            _geo_cube([1.5, 9.4, 7.8], [1.0, 1.0, 1.0], (32, 0)),
                        ],
                    },
                    {
                        "name": "fitting",
                        "parent": "root",
                        "pivot": [-7.8, 11.6, 8.4],
                        "cubes": [
                            _geo_cube([7.4, 10.6, 7.4], [1.0, 2.0, 2.0], (72, 0)),
                        ],
                    },
                    {
                        "name": "fitting_pointer",
                        "parent": "fitting",
                        "pivot": [-8.4, 11.6, 8.4],
                        "cubes": [
                            _geo_cube([7.9, 11.2, 7.9], [1.0, 1.4, 1.0], (56, 32)),
                        ],
                    },
                    {
                        "name": "burner_knob",
                        "parent": "root",
                        "pivot": [-8.5, 3.0, 2.0],
                        "cubes": [
                            _geo_cube([7.5, 3.0, 1.0], [2.0, 1.0, 2.0], (112, 0)),
                            _geo_cube([8.0, 4.0, 1.0], [1.0, 1.0, 1.0], (124, 0)),
                        ],
                    },
                    {
                        "name": "handwheel",
                        "parent": "root",
                        "pivot": [-15.2, 8.7, 12.2],
                        "cubes": [
                            _geo_cube([14.2, 8.2, 11.7], [1.75, 1.0, 1.0], (32, 0)),
                            _geo_cube([15.0, 9.7, 11.2], [1.0, 1.0, 2.0], (64, 0)),
                            _geo_cube([15.0, 6.7, 11.2], [1.0, 1.0, 2.0], (64, 0)),
                            _geo_cube([15.0, 7.7, 10.2], [1.0, 2.0, 1.0], (64, 0)),
                            _geo_cube([15.0, 7.7, 13.2], [1.0, 2.0, 1.0], (64, 0)),
                            _geo_cube([14.9, 7.7, 11.7], [1.0, 2.0, 1.0], (112, 0)),
                            _geo_cube([14.8, 8.2, 11.2], [1.0, 1.0, 2.0], (112, 0)),
                        ],
                    },
                    {
                        "name": "diverter",
                        "parent": "root",
                        "pivot": [-12.2, 7.0, 8.0],
                        "rotation": [0.0, -180.0, 0.0],
                        "cubes": [
                            _geo_cube([11.7, 6.6, 7.5], [1.0, 1.0, 1.0], (48, 32)),
                            _geo_cube([11.7, 6.2, 8.0], [1.0, 1.0, 2.0], (56, 32)),
                        ],
                    },
                    {
                        "name": "drip",
                        "parent": "root",
                        "pivot": [-12.2, 6.2, 8.0],
                        "cubes": [
                            _geo_cube([11.7, 5.2, 7.5], [1.0, 1.0, 1.0], (112, 8)),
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
            "clamp_close": {
                "animation_length": 1.0,
                "bones": {
                    "clamp": {
                        "rotation": {
                            "0": [0.0, 0.0, 52.0],
                            "0.82": {"vector": [0.0, 0.0, -3.5], "easing": "easeInOutSine"},
                            "1": {"vector": [0.0, 0.0, 0.0], "easing": "easeOutQuad"},
                        }
                    }
                },
            },
            "fitting_swap": {
                "animation_length": 1.0,
                "bones": {
                    "fitting_pointer": {
                        "rotation": {
                            "0": [0.0, 0.0, 0.0],
                            "0.82": {"vector": [-185.0, 0.0, 0.0], "easing": "easeInOutSine"},
                            "1": {"vector": [-180.0, 0.0, 0.0], "easing": "easeOutQuad"},
                        }
                    }
                },
            },
            "diverter_swing": {
                "animation_length": 1.0,
                "bones": {
                    "diverter": {
                        "rotation": {
                            "0": [0.0, -180.0, 0.0],
                            "0.82": {"vector": [0.0, -276.0, 0.0], "easing": "easeInOutSine"},
                            "1": {"vector": [0.0, -270.0, 0.0], "easing": "easeOutQuad"},
                        }
                    }
                },
            },
            "drip_pulse": {
                "animation_length": 1.0,
                "loop": True,
                "bones": {
                    "drip": {
                        "scale": {
                            "0": [1.0, 1.0, 1.0],
                            "0.7": {"vector": [1.1, 1.25, 1.1], "easing": "easeInQuad"},
                            "0.82": {"vector": [1.0, 0.9, 1.0], "easing": "easeOutQuad"},
                            "1": [1.0, 1.0, 1.0],
                        }
                    }
                },
            },
            "receiver_seat": {
                "animation_length": 0.5,
                "bones": {
                    "diverter": {
                        "position": {
                            "0": [0.0, 0.0, 0.0],
                            "0.12": {"vector": [0.0, 0.14, 0.0], "easing": "easeOutQuad"},
                            "0.5": {"vector": [0.0, 0.0, 0.0], "easing": "easeOutBack"},
                        }
                    }
                },
            },
        },
    }
    anim_text = json.dumps(anim, indent=2) + "\n"
    return geo_text, anim_text


def outputs() -> dict[str, Image.Image | str]:
    opaque_text, glass_text = build_alembic_models()
    geo_text, anim_text = build_alembic_rig()
    return {
        f"{ASSET_REL}/textures/block/station_alembic.png": build_station_alembic(),
        f"{ASSET_REL}/models/block/alembic.json": opaque_text,
        f"{ASSET_REL}/models/block/alembic_glass.json": glass_text,
        f"{ASSET_REL}/geo/alembic_apparatus.geo.json": geo_text,
        f"{ASSET_REL}/animations/alembic_apparatus.animation.json": anim_text,
    }


def main(argv: list[str] | None = None) -> int:
    return run_cli("author_alembic", outputs, argv)


if __name__ == "__main__":
    sys.exit(main())
