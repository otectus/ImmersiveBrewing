#!/usr/bin/env python3
"""Authors 1.5.0 visual assets for the Apothecary's Mortar:
  - textures/block/station_mortar.png (128x64, strictly Section 5.1 palette)
  - models/block/apothecary_mortar.json & apothecary_mortar_item.json (<=24 elements, 1:1 UVs)
  - geo/mortar_tools.geo.json & animations/mortar_tools.animation.json
  - geo/mortar_station.geo.json & animations/mortar_station.animation.json (<=14 cubes/bone)

Every pixel is authored from explicit palette tables and deterministic geometric rules (no noise functions).

Usage:
  python3 art/author_mortar.py                  # --check (default): verify without writing
  python3 art/author_mortar.py --check          # verify against repo (or --out <root>)
  python3 art/author_mortar.py --write          # write outputs to repo (or --out <root>)
"""
from __future__ import annotations

import json
import sys
from pathlib import Path
from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parent))
from author_common import ASSET_REL, run_cli  # noqa: E402

# Exact Section 5.1 palette RGBA tokens
PAL = {
    ".": (0, 0, 0, 0),
    # Granite
    "G0": (0x5E, 0x5A, 0x57, 0xFF),
    "G1": (0x7D, 0x78, 0x72, 0xFF),
    "G2": (0x9C, 0x96, 0x8D, 0xFF),
    "G3": (0xBD, 0xB6, 0xAA, 0xFF),
    "G4": (0xDA, 0xD4, 0xC6, 0xFF),
    # Slate (deep bowl cavity shading)
    "S0": (0x33, 0x31, 0x3A, 0xFF),
    "S1": (0x4A, 0x48, 0x52, 0xFF),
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
    # Ember (crimson wax seal)
    "E0": (0x7A, 0x1E, 0x12, 0xFF),
    "E1": (0xC8, 0x40, 0x1A, 0xFF),
    "E2": (0xF0, 0x7A, 0x1E, 0xFF),
    "E3": (0xFF, 0xB5, 0x34, 0xFF),
    # Iron
    "I0": (0x1E, 0x1F, 0x26, 0xFF),
    "I1": (0x30, 0x32, 0x3B, 0xFF),
    "I2": (0x47, 0x4A, 0x55, 0xFF),
}


def paint_rect(px, x0: int, y0: int, w: int, h: int, fn) -> None:
    for dy in range(h):
        for dx in range(w):
            px[x0 + dx, y0 + dy] = PAL[fn(dx, dy, w, h)]


def build_station_mortar() -> Image.Image:
    img = Image.new("RGBA", (128, 64), (0, 0, 0, 0))
    px = img.load()

    # (0, 0) 16x16: Carved granite bowl exterior walls
    def granite_ext(x: int, y: int, w: int, h: int) -> str:
        if y == 0:
            return "G4" if x < 12 else "G3"
        if y == h - 1:
            return "G0"
        if x == 0:
            return "G3"
        if x == w - 1:
            return "G0"
        if y == 3 or y == 10:
            return "G1" if (x % 4 != 0) else "G0"
        if (x * 3 + y * 5) % 11 == 0:
            return "G3"
        if (x * 5 + y * 2) % 9 == 0:
            return "G1"
        return "G2"

    paint_rect(px, 0, 0, 16, 16, granite_ext)

    # (16, 0) 16x16: Carved granite flared rim top & sides
    def granite_rim(x: int, y: int, w: int, h: int) -> str:
        if x == 0 or y == 0:
            return "G4"
        if x == w - 1 or y == h - 1:
            return "G1"
        if (x + y * 3) % 7 == 0:
            return "G4"
        if (x * 2 + y) % 8 == 0:
            return "G2"
        return "G3"

    paint_rect(px, 16, 0, 16, 16, granite_rim)

    # (32, 0) 16x16: Dark ground-granite bowl interior floor & walls
    def granite_inner(x: int, y: int, w: int, h: int) -> str:
        if x == 0 or y == 0:
            return "G1"
        if x == w - 1 or y == h - 1:
            return "S0"
        if 3 <= x <= 12 and 3 <= y <= 12:
            if (x + y) % 5 == 0:
                return "S1"
            return "S0" if (x * 3 + y) % 7 == 0 else "G0"
        return "S1" if (x + y * 2) % 4 == 0 else "G0"

    paint_rect(px, 32, 0, 16, 16, granite_inner)

    # (48, 0) 16x16: Oiled walnut plinth, ledges & scraper post
    def walnut_plinth(x: int, y: int, w: int, h: int) -> str:
        if x == 0 or y == 0:
            return "W4"
        if x == w - 1 or y == h - 1:
            return "W0"
        if y % 4 == 0:
            return "W1"
        if (x + y * 2) % 7 == 0:
            return "W3"
        return "W2"

    paint_rect(px, 48, 0, 16, 16, walnut_plinth)

    # (64, 0) 16x16: Brass reinforcing band & tool ferrule
    def brass_band(x: int, y: int, w: int, h: int) -> str:
        if y == 0 or x == 0:
            return "B4"
        if y == h - 1 or x == w - 1:
            return "B0"
        if x % 5 == 2 and y == 1:
            return "B4"
        if x % 5 == 2 and y == 2:
            return "B0"
        return "B3" if (x + y) < 14 else "B2"

    paint_rect(px, 64, 0, 16, 16, brass_band)

    # (80, 0) 16x16: Ceramic pestle head & dose cup exterior
    def ceramic_ext(x: int, y: int, w: int, h: int) -> str:
        if x == 0 or y == 0:
            return "K4"
        if x == w - 1 or y == h - 1:
            return "K0"
        if (x + y) < 10:
            return "K3"
        if (x * 3 + y) % 9 == 0:
            return "K1"
        return "K2"

    paint_rect(px, 80, 0, 16, 16, ceramic_ext)

    # (96, 0) 16x16: Ceramic cup interior rim & ear handle
    def ceramic_rim(x: int, y: int, w: int, h: int) -> str:
        if x == 0 or y == 0:
            return "K4"
        if x == w - 1 or y == h - 1:
            return "K1"
        if 2 <= x <= 13 and 2 <= y <= 13:
            return "K1" if (x + y) % 3 == 0 else "K0"
        return "K3"

    paint_rect(px, 96, 0, 16, 16, ceramic_rim)

    # (112, 0) 16x16: Turned walnut tool handle (vertical grain)
    def handle_wood(x: int, y: int, w: int, h: int) -> str:
        if x == 0 or y == 0:
            return "W4"
        if x == w - 1 or y == h - 1:
            return "W0"
        if x % 3 == 1:
            return "W3"
        if (x + y) % 6 == 0:
            return "W1"
        return "W2"

    paint_rect(px, 112, 0, 16, 16, handle_wood)

    # (0, 16) 16x16: Woven linen cover top with braided twine cross
    def linen_top(x: int, y: int, w: int, h: int) -> str:
        if x == 0 or y == 0:
            return "P3"
        if x == w - 1 or y == h - 1:
            return "P0"
        if x in (5, 10) or y in (5, 10):
            return "W2" if (x + y) % 2 == 0 else "P0"
        return "P3" if (x + y) % 2 == 0 else "P2"

    paint_rect(px, 0, 16, 16, 16, linen_top)

    # (16, 16) 16x16: Linen cover drape skirt with horizontal braided twine band
    def linen_drape(x: int, y: int, w: int, h: int) -> str:
        if y == 0:
            return "P3"
        if y == 1:
            return "W3" if x % 2 == 0 else "W1"
        if y == h - 1:
            return "P0"
        return "P2" if (x + y) % 2 == 0 else "P1"

    paint_rect(px, 16, 16, 16, 16, linen_drape)

    # (32, 16) 16x16: Crimson wax seal & twine center
    def wax_seal(x: int, y: int, w: int, h: int) -> str:
        if x == 0 or y == 0:
            return "E2"
        if x == w - 1 or y == h - 1:
            return "E0"
        if x == 1 and y == 1:
            return "E3"
        return "E1"

    paint_rect(px, 32, 16, 16, 16, wax_seal)

    # (48, 16) 16x16: Scraper blade beveled walnut
    def scraper_blade(x: int, y: int, w: int, h: int) -> str:
        if y == 0:
            return "W4"
        if y == h - 1:
            return "W1"
        if x == 0:
            return "W3"
        if x == w - 1:
            return "W0"
        return "W3" if (x + y) % 4 == 0 else "W2"

    paint_rect(px, 48, 16, 16, 16, scraper_blade)

    # (64, 16) 16x16: Turned dark walnut pommel & grip band
    def dark_pommel(x: int, y: int, w: int, h: int) -> str:
        if x == 0 or y == 0:
            return "W3"
        if x == w - 1 or y == h - 1:
            return "W0"
        return "W1" if (x + y) % 3 != 0 else "W2"

    paint_rect(px, 64, 16, 16, 16, dark_pommel)

    return img


def _uv128(px0: float, py0: float, gw: float, gh: float) -> list[float]:
    return [round(px0 / 8.0, 4), round(py0 / 4.0, 4), round((px0 + gw) / 8.0, 4), round((py0 + gh) / 4.0, 4)]


def _box(name: str, frm: list[float], to: list[float], face_specs: dict) -> dict:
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
        fobj = {"texture": tex_var, "uv": _uv128(px0, py0, gw, gh)}
        if fname == "down" and frm[1] == 0:
            fobj["cullface"] = "down"
        if len(spec) > 3:
            fobj.update(spec[3])
        faces[fname] = fobj
    return {"name": name, "from": frm, "to": to, "faces": faces}


def _all_faces(u: float, v: float) -> dict:
    return {f: ("#sheet", u, v) for f in ("north", "south", "east", "west", "up", "down")}


def _mortar_model(include_pestle: bool) -> dict:
    elements = [
        # Grounded oiled walnut plinth
        _box("walnut_plinth", [2.5, 0.0, 2.5], [13.5, 2.0, 13.5], _all_faces(48, 0)),
        # Brass reinforcing band between plinth and granite bowl
        _box("brass_band", [2.8, 2.0, 2.8], [13.2, 3.0, 13.2], _all_faces(64, 0)),
        # Granite lower belly & dark ground interior floor (at MORTAR_FLOOR = 5.2)
        _box("bowl_base", [3.0, 3.0, 3.0], [13.0, 4.0, 13.0], _all_faces(0, 0)),
        _box("bowl_floor", [3.5, 4.0, 3.5], [12.5, 5.2, 12.5], {
            "up": ("#sheet", 32, 0),
            "down": ("#sheet", 0, 0),
        }),
        # Granite outer bowl walls with dark carved interior faces (y=4.0..8.2)
        _box("bowl_wall_north", [2.5, 4.0, 2.5], [13.5, 8.2, 3.5], {
            "north": ("#sheet", 0, 2), "south": ("#sheet", 32, 2),
            "east": ("#sheet", 0, 2), "west": ("#sheet", 0, 2),
            "down": ("#sheet", 0, 10),
        }),
        _box("bowl_wall_south", [2.5, 4.0, 12.5], [13.5, 8.2, 13.5], {
            "north": ("#sheet", 32, 2), "south": ("#sheet", 0, 2),
            "east": ("#sheet", 0, 2), "west": ("#sheet", 0, 2),
            "down": ("#sheet", 0, 10),
        }),
        _box("bowl_wall_west", [2.5, 4.0, 3.5], [3.5, 8.2, 12.5], {
            "north": ("#sheet", 0, 2), "south": ("#sheet", 0, 2),
            "east": ("#sheet", 32, 2), "west": ("#sheet", 0, 2),
            "down": ("#sheet", 0, 2),
        }),
        _box("bowl_wall_east", [12.5, 4.0, 3.5], [13.5, 8.2, 12.5], {
            "north": ("#sheet", 0, 2), "south": ("#sheet", 0, 2),
            "east": ("#sheet", 0, 2), "west": ("#sheet", 32, 2),
            "down": ("#sheet", 0, 2),
        }),
        # Flared carved granite rim (y=8.2..9.4, every dimension >= 1.0 px, zero overlap)
        _box("rim_north", [2.0, 8.2, 2.0], [14.0, 9.4, 3.5], {
            "north": ("#sheet", 16, 0), "south": ("#sheet", 32, 0),
            "east": ("#sheet", 16, 0), "west": ("#sheet", 16, 0),
            "up": ("#sheet", 16, 0), "down": ("#sheet", 0, 12),
        }),
        _box("rim_south", [2.0, 8.2, 12.5], [14.0, 9.4, 14.0], {
            "north": ("#sheet", 32, 0), "south": ("#sheet", 16, 0),
            "east": ("#sheet", 16, 0), "west": ("#sheet", 16, 0),
            "up": ("#sheet", 16, 0), "down": ("#sheet", 0, 12),
        }),
        _box("rim_west", [2.0, 8.2, 3.5], [3.5, 9.4, 12.5], {
            "north": ("#sheet", 16, 0), "south": ("#sheet", 16, 0),
            "east": ("#sheet", 32, 0), "west": ("#sheet", 16, 0),
            "up": ("#sheet", 16, 0), "down": ("#sheet", 0, 2),
        }),
        _box("rim_east", [12.5, 8.2, 3.5], [14.0, 9.4, 12.5], {
            "north": ("#sheet", 16, 0), "south": ("#sheet", 16, 0),
            "east": ("#sheet", 16, 0), "west": ("#sheet", 32, 0),
            "up": ("#sheet", 16, 0), "down": ("#sheet", 0, 2),
        }),
        # Front walnut dose-cup ledge, back walnut kit shelf, and grounded scraper peg
        _box("cup_ledge", [11.6, 0.0, -2.0], [16.0, 1.0, 2.0], _all_faces(48, 0)),
        _box("kit_shelf", [0.0, 0.0, 11.2], [5.4, 1.0, 16.0], _all_faces(48, 0)),
        _box("scraper_peg", [0.8, 0.0, 1.0], [2.6, 6.2, 2.6], _all_faces(48, 0)),
        _box("scraper_peg_collar", [0.6, 6.2, 0.8], [2.8, 7.2, 2.8], _all_faces(64, 0)),
    ]

    if include_pestle:
        elements.extend([
            _box("item_pestle_head", [9.0, 5.2, 5.0], [11.0, 6.8, 7.0], _all_faces(80, 0)),
            _box("item_pestle_collar", [9.4, 6.8, 5.4], [10.6, 7.8, 6.6], _all_faces(64, 0)),
            _box("item_pestle_handle", [9.5, 7.8, 5.5], [10.5, 14.8, 6.5], _all_faces(112, 0)),
        ])

    assert len(elements) <= 24, f"Mortar element budget exceeded: {len(elements)}"
    return {
        "parent": "block/block",
        "render_type": "minecraft:cutout",
        "textures": {
            "particle": "immersive_brewing:block/station_mortar",
            "sheet": "immersive_brewing:block/station_mortar",
        },
        "elements": elements,
    }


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


def build_mortar_tools_rig() -> tuple[str, str]:
    geo = {
        "format_version": "1.12.0",
        "minecraft:geometry": [
            {
                "description": {
                    "identifier": "geometry.immersive_brewing.mortar_tools",
                    "texture_width": 128,
                    "texture_height": 64,
                    "visible_bounds_width": 2,
                    "visible_bounds_height": 2,
                    "visible_bounds_offset": [0, 1, 0],
                },
                "bones": [
                    {"name": "root", "pivot": [0.0, 0.0, 0.0]},
                    {
                        "name": "pestle",
                        "parent": "root",
                        "pivot": [0.0, 0.0, 0.0],
                        "cubes": [
                            _geo_cube([-1.0, 0.0, -1.0], [2.0, 1.6, 2.0], (80, 0)),
                            _geo_cube([-0.6, 1.6, -0.6], [1.2, 1.0, 1.2], (64, 0)),
                            _geo_cube([-0.5, 2.6, -0.5], [1.0, 5.6, 1.0], (112, 0)),
                            _geo_cube([-0.6, 8.2, -0.6], [1.2, 1.2, 1.2], (64, 16)),
                        ],
                    },
                    {
                        "name": "scraper",
                        "parent": "root",
                        "pivot": [0.0, 1.5, 0.0],
                        "cubes": [
                            _geo_cube([-0.5, 1.5, -0.5], [1.0, 3.5, 1.0], (112, 0)),
                            _geo_cube([-0.6, 5.0, -0.6], [1.2, 1.0, 1.2], (64, 0)),
                        ],
                    },
                    {
                        "name": "blade",
                        "parent": "scraper",
                        "pivot": [0.0, 1.5, 0.0],
                        "cubes": [
                            _geo_cube([-1.2, 0.0, -0.25], [2.4, 1.5, 0.5], (48, 16)),
                        ],
                    },
                ],
            }
        ],
    }
    anim = {
        "format_version": "1.8.0",
        "animations": {
            "pestle_press": {
                "animation_length": 0.5,
                "bones": {
                    "pestle": {
                        "scale": {
                            "0": [1.0, 1.0, 1.0],
                            "0.15": {"vector": [1.06, 0.93, 1.06], "easing": "easeOutQuad"},
                            "0.5": {"vector": [1.0, 1.0, 1.0], "easing": "easeOutBack"},
                        },
                        "position": {
                            "0": [0.0, 0.0, 0.0],
                            "0.15": {"vector": [0.0, -0.25, 0.0], "easing": "easeOutQuad"},
                            "0.5": {"vector": [0.0, 0.0, 0.0], "easing": "easeInOutSine"},
                        },
                    }
                },
            },
            "scraper_flex": {
                "animation_length": 1.0,
                "bones": {
                    "blade": {
                        "rotation": {
                            "0": [0.0, 0.0, 0.0],
                            "1": {"vector": [16.0, 0.0, 0.0], "easing": "easeOutQuad"},
                        }
                    }
                },
            },
        },
    }
    return json.dumps(geo, indent=2) + "\n", json.dumps(anim, indent=2) + "\n"


def build_mortar_station_rig() -> tuple[str, str]:
    geo = {
        "format_version": "1.12.0",
        "minecraft:geometry": [
            {
                "description": {
                    "identifier": "geometry.immersive_brewing.mortar_station",
                    "texture_width": 128,
                    "texture_height": 64,
                    "visible_bounds_width": 2,
                    "visible_bounds_height": 2,
                    "visible_bounds_offset": [0, 1, 0],
                },
                "bones": [
                    {"name": "root", "pivot": [0.0, 0.0, 0.0]},
                    {
                        "name": "cup",
                        "parent": "root",
                        "pivot": [-14.1, 1.0, 0.1],
                        "cubes": [
                            _geo_cube([13.0, 1.0, -1.0], [2.2, 1.6, 2.2], {
                                "north": (80, 0), "south": (80, 0), "east": (80, 0), "west": (80, 0),
                                "up": (96, 0), "down": (80, 0),
                            }),
                            _geo_cube([15.2, 1.3, -0.4], [1.0, 1.0, 1.0], (80, 0)),
                        ],
                    },
                    {
                        "name": "cover",
                        "parent": "root",
                        "pivot": [-8.0, 9.6, 8.0],
                        "cubes": [
                            _geo_cube([2.5, 9.4, 2.5], [11.0, 1.0, 11.0], (0, 16)),
                            _geo_cube([2.5, 8.2, 1.5], [11.0, 1.2, 1.0], (16, 16)),
                            _geo_cube([2.5, 8.2, 13.5], [11.0, 1.2, 1.0], (16, 16)),
                            _geo_cube([1.5, 8.2, 2.5], [1.0, 1.2, 11.0], (16, 16)),
                            _geo_cube([13.5, 8.2, 2.5], [1.0, 1.2, 11.0], (16, 16)),
                            _geo_cube([7.0, 10.4, 7.0], [2.0, 1.0, 2.0], (32, 16)),
                        ],
                    },
                ],
            }
        ],
    }
    anim = {
        "format_version": "1.8.0",
        "animations": {
            "cup_set": {
                "animation_length": 0.6,
                "bones": {
                    "cup": {
                        "position": {
                            "0": [0.0, 0.9, 0.0],
                            "0.32": {"vector": [0.0, 0.0, 0.0], "easing": "easeInQuad"},
                            "0.42": [0.0, 0.12, 0.0],
                            "0.6": {"vector": [0.0, 0.0, 0.0], "easing": "easeOutQuad"},
                        }
                    }
                },
            },
            "cover_tie": {
                "animation_length": 0.7,
                "bones": {
                    "cover": {
                        "position": {
                            "0": [0.0, 2.2, 0.0],
                            "0.4": {"vector": [0.0, -0.08, 0.0], "easing": "easeInQuad"},
                            "0.7": {"vector": [0.0, 0.0, 0.0], "easing": "easeOutQuad"},
                        },
                        "scale": {
                            "0": [0.92, 1.0, 0.92],
                            "0.4": {"vector": [1.03, 1.0, 1.03], "easing": "easeOutQuad"},
                            "0.7": {"vector": [1.0, 1.0, 1.0], "easing": "easeOutQuad"},
                        },
                    }
                },
            },
        },
    }
    return json.dumps(geo, indent=2) + "\n", json.dumps(anim, indent=2) + "\n"


def outputs() -> dict[str, Image.Image | str]:
    tools_geo, tools_anim = build_mortar_tools_rig()
    station_geo, station_anim = build_mortar_station_rig()
    return {
        f"{ASSET_REL}/textures/block/station_mortar.png": build_station_mortar(),
        f"{ASSET_REL}/models/block/apothecary_mortar.json": json.dumps(_mortar_model(False), indent=2) + "\n",
        f"{ASSET_REL}/models/block/apothecary_mortar_item.json": json.dumps(_mortar_model(True), indent=2) + "\n",
        f"{ASSET_REL}/geo/mortar_tools.geo.json": tools_geo,
        f"{ASSET_REL}/animations/mortar_tools.animation.json": tools_anim,
        f"{ASSET_REL}/geo/mortar_station.geo.json": station_geo,
        f"{ASSET_REL}/animations/mortar_station.animation.json": station_anim,
    }


def main(argv: list[str] | None = None) -> int:
    return run_cli("author_mortar", outputs, argv)


if __name__ == "__main__":
    sys.exit(main())
