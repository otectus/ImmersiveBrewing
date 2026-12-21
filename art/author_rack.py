#!/usr/bin/env python3
"""Authors 1.5.0 visual assets for the Apothecary Rack:
  - textures/block/station_rack.png (128x64, strictly Section 5.1 palette)
  - models/block/apothecary_rack.json (<=28 elements, 1:1 UVs)
  - geo/apothecary_rack.geo.json & animations/apothecary_rack.animation.json

Every pixel is authored from explicit palette tables and deterministic geometric rules (no noise functions).

Usage:
  python3 art/author_rack.py                  # --check (default): verify without writing
  python3 art/author_rack.py --check          # verify against repo (or --out <root>)
  python3 art/author_rack.py --write          # write outputs to repo (or --out <root>)
"""
from __future__ import annotations

import json
import sys
from pathlib import Path
from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parent))
from author_common import ASSET_REL, run_cli  # noqa: E402

PAL = {
    ".": (0, 0, 0, 0),
    # Walnut
    "W0": (0x2E, 0x1C, 0x16, 0xFF),
    "W1": (0x4A, 0x2E, 0x20, 0xFF),
    "W2": (0x6B, 0x46, 0x30, 0xFF),
    "W3": (0x8C, 0x62, 0x42, 0xFF),
    "W4": (0xAD, 0x84, 0x59, 0xFF),
    # Wrought iron
    "I0": (0x1E, 0x1F, 0x26, 0xFF),
    "I1": (0x30, 0x32, 0x3B, 0xFF),
    "I2": (0x47, 0x4A, 0x55, 0xFF),
    "I3": (0x66, 0x6A, 0x75, 0xFF),
    "I4": (0x8E, 0x92, 0x9B, 0xFF),
    # Brass
    "B0": (0x6A, 0x4A, 0x1C, 0xFF),
    "B1": (0x9A, 0x72, 0x26, 0xFF),
    "B2": (0xC9, 0x9A, 0x35, 0xFF),
    "B3": (0xE8, 0xC5, 0x5A, 0xFF),
    "B4": (0xFB, 0xE9, 0xA0, 0xFF),
    # Paper
    "P0": (0xA8, 0x94, 0x6A, 0xFF),
    "P1": (0xCD, 0xBB, 0x90, 0xFF),
    "P2": (0xE8, 0xDB, 0xB8, 0xFF),
    "P3": (0xF6, 0xEF, 0xD8, 0xFF),
    # Line
    "LN": (0x17, 0x13, 0x1A, 0xFF),
}


def paint_rect(px, x0: int, y0: int, w: int, h: int, fn) -> None:
    for dy in range(h):
        for dx in range(w):
            px[x0 + dx, y0 + dy] = PAL[fn(dx, dy, w, h)]


def build_station_rack() -> Image.Image:
    img = Image.new("RGBA", (128, 64), (0, 0, 0, 0))
    px = img.load()

    # (0, 0) 16x16: Joined walnut shelf top with three worn bottle-seat rings
    def shelf_top(x: int, y: int, w: int, h: int) -> str:
        if y == 0 or x == 0:
            return "W4"
        if y == h - 1 or x == w - 1:
            return "W0"
        for cx in (3, 8, 13):
            if abs(x - cx) <= 1 and 1 <= y <= 4 and not (x == cx and 2 <= y <= 3):
                return "W1"
        if y % 3 == 0:
            return "W3" if (x % 5 != 0) else "W2"
        return "W2"

    paint_rect(px, 0, 0, 16, 16, shelf_top)

    # (16, 0) 16x16: Walnut shelf front edge & mortised uprights
    def walnut_frame(x: int, y: int, w: int, h: int) -> str:
        if x == 0 or y == 0:
            return "W4"
        if x == w - 1 or y == h - 1:
            return "W0"
        if x in (4, 11) and y in (0, 1, 7, 8, 14, 15):
            return "W1"
        if (x + y * 3) % 7 == 0:
            return "W3"
        if y % 5 == 0:
            return "W1"
        return "W2"

    paint_rect(px, 16, 0, 16, 16, walnut_frame)

    # (32, 0) 16x16: Joined walnut interior dividers & back rails
    def walnut_divider(x: int, y: int, w: int, h: int) -> str:
        if x == 0 or y == 0:
            return "W3"
        if x == w - 1 or y == h - 1:
            return "W0"
        if y % 4 == 0:
            return "W1"
        return "W2"

    paint_rect(px, 32, 0, 16, 16, walnut_divider)

    # (48, 0) 16x16: Wrought iron corner brackets & carrier cradle rails
    def iron_bracket(x: int, y: int, w: int, h: int) -> str:
        if x == 0 or y == 0:
            return "I3"
        if x == w - 1 or y == h - 1:
            return "I0"
        if x in (2, 13) and y in (2, 13):
            return "I4"
        return "I2" if (x + y) % 3 != 0 else "I1"

    paint_rect(px, 48, 0, 16, 16, iron_bracket)

    # (64, 0) 16x16: Brass stops, tag hooks & latch knob
    def brass_trim(x: int, y: int, w: int, h: int) -> str:
        if x == 0 or y == 0:
            return "B4"
        if x == w - 1 or y == h - 1:
            return "B0"
        if x == 1 or y == 1:
            return "B3"
        return "B2" if (x + y) < 18 else "B1"

    paint_rect(px, 64, 0, 16, 16, brass_trim)

    # (80, 0) 16x16: Six paper shelf tags (arranged cleanly with eyelet & ink ruling)
    def paper_tags(x: int, y: int, w: int, h: int) -> str:
        lx, ly = x % 8, y % 8
        if lx == 0 or ly == 0:
            return "P3"
        if lx == 7 or ly == 7:
            return "P0"
        if lx in (3, 4) and ly == 1:
            return "B2"
        if ly in (3, 5) and 2 <= lx <= 5:
            return "W1"
        return "P2"

    paint_rect(px, 80, 0, 16, 16, paper_tags)

    # (96, 0) 16x16: Wrought iron carrier cradle latch crossbar with brass rivets
    def iron_latch(x: int, y: int, w: int, h: int) -> str:
        if x == 0 or y == 0:
            return "I3"
        if x == w - 1 or y == h - 1:
            return "I0"
        if x in (1, 4, 7) and y == 1:
            return "B3"
        return "I1" if (x + y) % 2 == 0 else "I2"

    paint_rect(px, 96, 0, 16, 16, iron_latch)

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


def _rack_model() -> dict:
    shelf_faces = {
        "north": ("#sheet", 16, 0), "south": ("#sheet", 16, 0),
        "east": ("#sheet", 16, 0), "west": ("#sheet", 16, 0),
        "up": ("#sheet", 0, 0), "down": ("#sheet", 32, 0),
    }
    elements = [
        # Three joined walnut shelves (matching ApothecaryRackBlock.SHAPE)
        _box("shelf_bottom", [0.0, 0.0, 2.0], [16.0, 2.0, 8.0], shelf_faces),
        _box("shelf_middle", [0.0, 7.0, 2.0], [16.0, 9.0, 8.0], shelf_faces),
        _box("shelf_top", [0.0, 14.0, 2.0], [16.0, 16.0, 8.0], shelf_faces),
        # Outer walnut uprights
        _box("upright_west", [0.0, 0.0, 8.0], [1.0, 16.0, 9.0], _all_faces(16, 0)),
        _box("upright_east", [15.0, 0.0, 8.0], [16.0, 16.0, 9.0], _all_faces(16, 0)),
        # Back walnut mortised cross rails
        _box("back_rail_bottom", [1.0, 0.0, 8.0], [15.0, 2.0, 9.0], _all_faces(32, 0)),
        _box("back_rail_middle", [1.0, 7.0, 8.0], [15.0, 9.0, 9.0], _all_faces(32, 0)),
        _box("back_rail_top", [1.0, 14.0, 8.0], [15.0, 16.0, 9.0], _all_faces(32, 0)),
        # Interior shelf dividers (between the 3 bottle columns)
        _box("divider_left_lower", [5.0, 2.0, 7.0], [6.0, 7.0, 8.0], _all_faces(32, 0)),
        _box("divider_left_upper", [5.0, 9.0, 7.0], [6.0, 14.0, 8.0], _all_faces(32, 0)),
        _box("divider_right_lower", [10.0, 2.0, 7.0], [11.0, 7.0, 8.0], _all_faces(32, 0)),
        _box("divider_right_upper", [10.0, 9.0, 7.0], [11.0, 14.0, 8.0], _all_faces(32, 0)),
        # Wrought-iron corner brackets under middle and top shelves
        _box("iron_bracket_sw", [0.0, 6.0, 2.0], [1.0, 7.0, 7.0], _all_faces(48, 0)),
        _box("iron_bracket_se", [15.0, 6.0, 2.0], [16.0, 7.0, 7.0], _all_faces(48, 0)),
        _box("iron_bracket_tw", [0.0, 13.0, 2.0], [1.0, 14.0, 7.0], _all_faces(48, 0)),
        _box("iron_bracket_te", [15.0, 13.0, 2.0], [16.0, 14.0, 7.0], _all_faces(48, 0)),
        # Brass outer bottle stops on lower and upper shelves
        _box("brass_stop_lw", [0.0, 2.0, 2.0], [1.0, 3.0, 3.0], _all_faces(64, 0)),
        _box("brass_stop_le", [15.0, 2.0, 2.0], [16.0, 3.0, 3.0], _all_faces(64, 0)),
        _box("brass_stop_uw", [0.0, 9.0, 2.0], [1.0, 10.0, 3.0], _all_faces(64, 0)),
        _box("brass_stop_ue", [15.0, 9.0, 2.0], [16.0, 10.0, 3.0], _all_faces(64, 0)),
        # Wrought-iron carrier cradle rails at bottom front
        _box("cradle_rail_west", [4.0, 0.0, 0.5], [5.0, 1.0, 2.0], _all_faces(48, 0)),
        _box("cradle_rail_east", [11.0, 0.0, 0.5], [12.0, 1.0, 2.0], _all_faces(48, 0)),
    ]
    assert len(elements) <= 28, f"Rack element budget exceeded: {len(elements)}"
    return {
        "parent": "block/block",
        "textures": {
            "particle": "immersive_brewing:block/station_rack",
            "sheet": "immersive_brewing:block/station_rack",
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


def build_rack_rig() -> tuple[str, str]:
    bones = [{"name": "root", "pivot": [0.0, 0.0, 0.0]}]
    for i in range(6):
        col, row = i % 3, i // 3
        x = round((0.18 + col * 0.32) * 16.0, 4)
        y = 9.5 if row == 0 else 2.5
        bones.append({
            "name": f"tag_{i}",
            "parent": "root",
            "pivot": [round(-x, 4), y, 1.6],
            "cubes": [
                _geo_cube([round(x - 0.3, 4), round(y - 0.6, 4), 1.35], [0.6, 0.6, 0.5], (64, 0)),
                _geo_cube([round(x - 0.5, 4), round(y - 1.1, 4), 1.35], [1.0, 0.5, 0.5], (80 + (i % 2) * 8, (i // 2 % 2) * 8)),
            ],
        })
    bones.append({
        "name": "latch",
        "parent": "root",
        "pivot": [-8.0, 1.6, 0.9],
        "cubes": [
            _geo_cube([5.2, 0.6, 0.4], [5.6, 1.0, 1.0], (96, 0)),
            _geo_cube([7.5, 1.6, 0.4], [1.0, 1.0, 1.0], (64, 0)),
        ],
    })
    geo = {
        "format_version": "1.12.0",
        "minecraft:geometry": [
            {
                "description": {
                    "identifier": "geometry.immersive_brewing.apothecary_rack",
                    "texture_width": 128,
                    "texture_height": 64,
                    "visible_bounds_width": 2,
                    "visible_bounds_height": 2,
                    "visible_bounds_offset": [0, 1, 0],
                },
                "bones": bones,
            }
        ],
    }

    clips = {}
    for i in range(6):
        clips[f"tag_swing_{i}"] = {
            "animation_length": 1.0,
            "bones": {
                f"tag_{i}": {
                    "rotation": {
                        "0": [0.0, 0.0, 0.0],
                        "0.2": {"vector": [0.0, 0.0, 0.0], "easing": "linear"},
                        "0.35": {"vector": [22.0, 0.0, 0.0], "easing": "easeOutQuad"},
                        "0.6": {"vector": [-12.0, 0.0, 0.0], "easing": "easeInOutSine"},
                        "0.85": {"vector": [5.0, 0.0, 0.0], "easing": "easeInOutSine"},
                        "1": {"vector": [0.0, 0.0, 0.0], "easing": "easeOutQuad"},
                    }
                }
            },
        }
    clips["latch_close"] = {
        "animation_length": 1.0,
        "bones": {
            "latch": {
                "rotation": {
                    "0": [70.0, 0.0, 0.0],
                    "0.8": {"vector": [-4.0, 0.0, 0.0], "easing": "easeInOutSine"},
                    "1": {"vector": [0.0, 0.0, 0.0], "easing": "easeOutQuad"},
                }
            }
        },
    }
    anim = {"format_version": "1.8.0", "animations": clips}
    return json.dumps(geo, indent=2) + "\n", json.dumps(anim, indent=2) + "\n"


def outputs() -> dict[str, Image.Image | str]:
    geo_text, anim_text = build_rack_rig()
    return {
        f"{ASSET_REL}/textures/block/station_rack.png": build_station_rack(),
        f"{ASSET_REL}/models/block/apothecary_rack.json": json.dumps(_rack_model(), indent=2) + "\n",
        f"{ASSET_REL}/geo/apothecary_rack.geo.json": geo_text,
        f"{ASSET_REL}/animations/apothecary_rack.animation.json": anim_text,
    }


def main(argv: list[str] | None = None) -> int:
    return run_cli("author_rack", outputs, argv)


if __name__ == "__main__":
    sys.exit(main())
