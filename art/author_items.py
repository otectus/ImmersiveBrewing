#!/usr/bin/env python3
"""Authors all eight 16x16 item sprites for Immersive Brewing 1.5.0 strictly in the Section 5.1 palette:
  - wooden_brewing_paddle.png
  - iron_brewing_paddle.png
  - prepared_reagent_kit.png
  - recovery_batch.png
  - batch_carrier.png
  - batch_carrier_strapped.png
  - brewers_notebook.png
  - spent_alchemical_salt.png

Every pixel is authored explicitly with zero off-palette colors and distinct silhouettes.

Usage:
  python3 art/author_items.py                  # --check (default): verify without writing
  python3 art/author_items.py --check          # verify against repo (or --out <root>)
  python3 art/author_items.py --write          # write outputs to repo (or --out <root>)
"""
from __future__ import annotations

import sys
from pathlib import Path
from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parent))
from author_common import ASSET_REL, run_cli  # noqa: E402

# Strict Section 5.1 palette RGBA tokens
PAL = {
    ".": (0, 0, 0, 0),
    # Line
    "o": (0x17, 0x13, 0x1A, 0xFF),
    # Walnut
    "w0": (0x2E, 0x1C, 0x16, 0xFF),
    "w1": (0x4A, 0x2E, 0x20, 0xFF),
    "w2": (0x6B, 0x46, 0x30, 0xFF),
    "w3": (0x8C, 0x62, 0x42, 0xFF),
    "w4": (0xAD, 0x84, 0x59, 0xFF),
    # Wrought iron
    "i0": (0x1E, 0x1F, 0x26, 0xFF),
    "i1": (0x30, 0x32, 0x3B, 0xFF),
    "i2": (0x47, 0x4A, 0x55, 0xFF),
    "i3": (0x66, 0x6A, 0x75, 0xFF),
    "i4": (0x8E, 0x92, 0x9B, 0xFF),
    # Slate
    "s3": (0x84, 0x82, 0x8A, 0xFF),
    "s4": (0xA7, 0xA5, 0xA8, 0xFF),
    # Granite
    "g0": (0x5E, 0x5A, 0x57, 0xFF),
    "g1": (0x7D, 0x78, 0x72, 0xFF),
    "g2": (0x9C, 0x96, 0x8D, 0xFF),
    "g3": (0xBD, 0xB6, 0xAA, 0xFF),
    "g4": (0xDA, 0xD4, 0xC6, 0xFF),
    # Copper
    "c0": (0x5A, 0x2A, 0x22, 0xFF),
    "c1": (0x8A, 0x45, 0x30, 0xFF),
    "c2": (0xB8, 0x68, 0x3F, 0xFF),
    "c3": (0xD9, 0x8F, 0x5A, 0xFF),
    "c4": (0xF2, 0xBE, 0x8A, 0xFF),
    # Patina
    "t0": (0x2F, 0x6B, 0x5E, 0xFF),
    "t1": (0x4E, 0x9A, 0x82, 0xFF),
    "t2": (0x86, 0xC7, 0xA6, 0xFF),
    # Brass
    "b0": (0x6A, 0x4A, 0x1C, 0xFF),
    "b1": (0x9A, 0x72, 0x26, 0xFF),
    "b2": (0xC9, 0x9A, 0x35, 0xFF),
    "b3": (0xE8, 0xC5, 0x5A, 0xFF),
    "b4": (0xFB, 0xE9, 0xA0, 0xFF),
    # Ceramic
    "k0": (0x8C, 0x84, 0x74, 0xFF),
    "k1": (0xB8, 0xB0, 0x9E, 0xFF),
    "k2": (0xDC, 0xD5, 0xC3, 0xFF),
    "k3": (0xF1, 0xEC, 0xDD, 0xFF),
    "k4": (0xFF, 0xFD, 0xF2, 0xFF),
    # Paper & linen
    "p0": (0xA8, 0x94, 0x6A, 0xFF),
    "p1": (0xCD, 0xBB, 0x90, 0xFF),
    "p2": (0xE8, 0xDB, 0xB8, 0xFF),
    "p3": (0xF6, 0xEF, 0xD8, 0xFF),
    # Ember (crimson wax)
    "e0": (0x7A, 0x1E, 0x12, 0xFF),
    "e1": (0xC8, 0x40, 0x1A, 0xFF),
    "e2": (0xF0, 0x7A, 0x1E, 0xFF),
    "e3": (0xFF, 0xB5, 0x34, 0xFF),
    # Glass (opaque edge/body/glint on item sprites)
    "ge": (0x7F, 0xA6, 0xA8, 0xFF),
    "gb": (0xCF, 0xE6, 0xE6, 0xFF),
    "gl": (0xFF, 0xFF, 0xFF, 0xFF),
}


def stamp(rows: list[str], cmap: dict[str, str]) -> Image.Image:
    assert len(rows) == 16 and all(len(r) == 16 for r in rows)
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch != ".":
                px[x, y] = PAL[cmap[ch]]
    return img


PADDLE_ROWS = [
    "................",
    "............oo..",
    "...........oHho.",
    "..........oHMMho",
    ".........oHMMMho",
    "........oHMMMho.",
    "........oHMMho..",
    "........oMMho...",
    ".......sffs.....",
    "......sabs......",
    ".....sabs.......",
    "....sabs........",
    "...sabs.........",
    "..sabs..........",
    "..sbs...........",
    "................",
]


def wooden_brewing_paddle() -> Image.Image:
    return stamp(PADDLE_ROWS, {
        "o": "w0", "h": "w1", "M": "w2", "H": "w4",
        "f": "w3", "s": "w0", "a": "w3", "b": "w1",
    })


def iron_brewing_paddle() -> Image.Image:
    # Distinct iron metallic blade + gleaming top edge + brass ferrule on walnut shaft
    return stamp(PADDLE_ROWS, {
        "o": "i0", "h": "i2", "M": "i4", "H": "s4",
        "f": "b3", "s": "w0", "a": "w3", "b": "w1",
    })


def prepared_reagent_kit() -> Image.Image:
    # Paper/linen folded reagent packet tied with walnut twine + legible paper label tag
    return stamp([
        "................",
        ".......tt.......",
        "......tHHt......",
        ".....tHhHht.....",
        "....ooorrooo....",
        ".....123321.....",
        "....12333221....",
        "...1233333221...",
        "..123323332221..",
        "..123223322221..",
        "..1222232PPP21..",
        "..1222222PwP21..",
        "...122222PwwP1..",
        "....11111PPPP...",
        ".....ooooooo....",
        "................",
    ], {
        "o": "w0", "t": "w1", "H": "p3", "h": "p1", "r": "b2",
        "1": "p0", "2": "p1", "3": "p2", "P": "k4", "w": "w1",
    })


def recovery_batch() -> Image.Image:
    # Sealed crate with braided linen recovery cord & bold crimson wax seal (clearly distinct from paper kit)
    return stamp([
        "................",
        ".......hh.......",
        "....hhhnnhhh....",
        "...o11111111o...",
        "..o2333cc3331o..",
        "..o2222cc2221o..",
        "..o211rRRr111o..",
        "..o223rRGr321o..",
        "..o222rRRr221o..",
        "..o2222rr2221o..",
        "..o2333cc3331o..",
        "..o2222cc2221o..",
        "..o2111111111o..",
        "...oooooooooo...",
        "................",
        "................",
    ], {
        "o": "o", "1": "w0", "2": "w2", "3": "w3",
        "h": "gb", "n": "c3", "c": "p2",
        "r": "e0", "R": "e1", "G": "e3",
    })


CARRIER_ROWS = [
    "................",
    ".....oooooo.....",
    "....o122221o....",
    "...o12....21o...",
    "..o1111111111o..",
    "..o2333333331o..",
    "..o2nh.nh.nh1o..",
    "..o2bg.bg.bg1o..",
    "..o2bG.bG.bG1o..",
    "..o2BG.BG.BG1o..",
    "..o2333333331o..",
    "..o2122222211o..",
    "..o2223333221o..",
    "..o2111111111o..",
    "...oooooooooo...",
    "................",
]


def batch_carrier() -> Image.Image:
    return stamp(CARRIER_ROWS, {
        "o": "o", "1": "w0", "2": "w2", "3": "w3",
        "n": "c3", "h": "gb",
        "b": "t1", "g": "t2", "G": "t0", "B": "ge",
    })


def batch_carrier_strapped() -> Image.Image:
    img = batch_carrier()
    px = img.load()
    # Diagonal dark walnut/leather harness strap + iron frame + gleaming brass buckle
    for y in range(3, 14):
        x = 3 + (y - 3) // 3
        px[x, y] = PAL["w0"]
        px[x + 1, y] = PAL["c1"]
    for y in range(8, 11):
        for x in range(5, 8):
            px[x, y] = PAL["i1"]
    px[6, 9] = PAL["b4"]
    px[5, 8] = PAL["b2"]
    px[7, 10] = PAL["b2"]
    return img


def brewers_notebook() -> Image.Image:
    # Rich walnut leather cover, cream parchment pages, brass clasp, patina flask emblem
    return stamp([
        "................",
        "......oooooo....",
        "....oo333332o...",
        "..oo223333321o..",
        "..o1122333321Po.",
        "..o1122nn3321PPo",
        "..o1122hh3321PPo",
        "..o112hGGh32BBBo",
        "..o112hGGh32BKBo",
        "..o112hGgh321PPo",
        "..o1122hh2321PPo",
        "..o1122333321PPo",
        "..o1122222221PPo",
        "...oo11111111Po.",
        ".....oooooooo...",
        "................",
    ], {
        "o": "o", "1": "w0", "2": "w1", "3": "c1",
        "P": "p2", "n": "c3", "h": "gb",
        "G": "t0", "g": "t2",
        "B": "b2", "K": "b4",
    })


def spent_alchemical_salt() -> Image.Image:
    # Faceted crystalline salt pile with glint peaks and granite shadows
    return stamp([
        "................",
        "................",
        "................",
        "................",
        "................",
        "........h.......",
        ".......hHh......",
        ".....h.hHh......",
        "....hHhHSHh.....",
        "...hHHHHLHHh....",
        "..hHSHHLHHSLh...",
        ".hHHHLLHHHLLLh..",
        ".oLLLLLLLLLLLLo.",
        "..oooooooooooo..",
        "................",
        "................",
    ], {
        "o": "g1", "h": "g3", "L": "k2", "H": "k4", "S": "gl",
    })


def outputs() -> dict[str, Image.Image | str]:
    items = {
        "wooden_brewing_paddle": wooden_brewing_paddle(),
        "iron_brewing_paddle": iron_brewing_paddle(),
        "prepared_reagent_kit": prepared_reagent_kit(),
        "recovery_batch": recovery_batch(),
        "batch_carrier": batch_carrier(),
        "batch_carrier_strapped": batch_carrier_strapped(),
        "brewers_notebook": brewers_notebook(),
        "spent_alchemical_salt": spent_alchemical_salt(),
    }
    return {f"{ASSET_REL}/textures/item/{name}.png": img for name, img in items.items()}


def main(argv: list[str] | None = None) -> int:
    return run_cli("author_items", outputs, argv)


if __name__ == "__main__":
    sys.exit(main())
