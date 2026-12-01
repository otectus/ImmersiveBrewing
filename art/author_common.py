#!/usr/bin/env python3
"""Authors the shared 1.5.0 common texture sheet (apparatus_common.png) and initial particle sprites.

Every pixel is authored as an explicit grid (zero random/noise calls). Opaque and glass pixels in
apparatus_common.png come strictly from section 5.1 palette ramps; tintable particle sprites use strict
greyscale (R == G == B) with explicit alpha profiles.
"""
from __future__ import annotations

from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "src/main/resources/assets/immersive_brewing"

# Exact Section 5.1 palette RGBA tuples
P = {
    ".": (0, 0, 0, 0),
    # Glass
    "g": (0xCF, 0xE6, 0xE6, 0x4D),  # GLASS_BODY 30% alpha
    "e": (0x7F, 0xA6, 0xA8, 0xD0),  # GLASS_EDGE
    "h": (0xFF, 0xFF, 0xFF, 0xE0),  # GLASS_GLINT
    # Ceramic
    "c0": (0x8C, 0x84, 0x74, 0xFF),
    "c1": (0xB8, 0xB0, 0x9E, 0xFF),
    "c2": (0xDC, 0xD5, 0xC3, 0xFF),
    "c3": (0xF1, 0xEC, 0xDD, 0xFF),
    "c4": (0xFF, 0xFD, 0xF2, 0xFF),
    # Walnut
    "w0": (0x2E, 0x1C, 0x16, 0xFF),
    "w1": (0x4A, 0x2E, 0x20, 0xFF),
    "w2": (0x6B, 0x46, 0x30, 0xFF),
    "w3": (0x8C, 0x62, 0x42, 0xFF),
    "w4": (0xAD, 0x84, 0x59, 0xFF),
    # Paper & linen
    "p0": (0xA8, 0x94, 0x6A, 0xFF),
    "p1": (0xCD, 0xBB, 0x90, 0xFF),
    "p2": (0xE8, 0xDB, 0xB8, 0xFF),
    "p3": (0xF6, 0xEF, 0xD8, 0xFF),
    # Brass
    "b0": (0x6A, 0x4A, 0x1C, 0xFF),
    "b2": (0xC9, 0x9A, 0x35, 0xFF),
    "b3": (0xE8, 0xC5, 0x5A, 0xFF),
    "b4": (0xFB, 0xE9, 0xA0, 0xFF),
    # Iron
    "i0": (0x1E, 0x1F, 0x26, 0xFF),
    "i1": (0x30, 0x32, 0x3B, 0xFF),
    "i2": (0x47, 0x4A, 0x55, 0xFF),
    "i3": (0x66, 0x6A, 0x75, 0xFF),
    # Ember
    "m0": (0x7A, 0x1E, 0x12, 0xFF),
    "m1": (0xC8, 0x40, 0x1A, 0xFF),
    "m2": (0xF0, 0x7A, 0x1E, 0xFF),
    "m3": (0xFF, 0xB5, 0x34, 0xFF),
    "m4": (0xFF, 0xE9, 0x8A, 0xFF),
    # Line & solid white (tintable helper)
    "k": (0x17, 0x13, 0x1A, 0xFF),
    "W": (0xFF, 0xFF, 0xFF, 0xFF),
}


def blit(img: Image.Image, ox: int, oy: int, rows: list[list[str]]) -> None:
    px = img.load()
    for y, row in enumerate(rows):
        for x, tok in enumerate(row):
            px[ox + x, oy + y] = P[tok]


def author_common_sheet() -> None:
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))

    # (0, 0) 8x8: Glass body / edge / glint
    glass_tile = [
        ["e",  "h",  "e",  "e",  "e",  "e",  "e",  "e"],
        ["h",  "h",  "g",  "g",  "g",  "g",  "g",  "e"],
        ["e",  "g",  "h",  "g",  "g",  "g",  "g",  "e"],
        ["e",  "g",  "g",  "g",  "g",  "g",  "g",  "e"],
        ["e",  "g",  "g",  "g",  "g",  "g",  "g",  "e"],
        ["e",  "g",  "g",  "g",  "g",  "g",  "g",  "e"],
        ["e",  "g",  "g",  "g",  "g",  "g",  "h",  "e"],
        ["e",  "e",  "e",  "e",  "e",  "e",  "e",  "e"],
    ]
    blit(img, 0, 0, glass_tile)

    # (8, 0) 8x8: Ceramic dose cup exterior (top-left lit)
    cup_ext = [
        ["c4", "c4", "c3", "c3", "c2", "c2", "c1", "c1"],
        ["c4", "c3", "c3", "c2", "c2", "c2", "c1", "c0"],
        ["c3", "c3", "c2", "c2", "c2", "c1", "c1", "c0"],
        ["c3", "c2", "c2", "c2", "c1", "c1", "c1", "c0"],
        ["c2", "c2", "c2", "c1", "c1", "c1", "c0", "c0"],
        ["c2", "c2", "c1", "c1", "c1", "c0", "c0", "c0"],
        ["c1", "c1", "c1", "c0", "c0", "c0", "c0", "c0"],
        ["c0", "c0", "c0", "c0", "c0", "c0", "c0", "c0"],
    ]
    blit(img, 8, 0, cup_ext)

    # (16, 0) 8x8: Ceramic dose cup interior & rim
    cup_int = [
        ["c4", "c4", "c4", "c3", "c3", "c2", "c2", "c1"],
        ["c4", "c1", "c1", "c1", "c0", "c0", "c0", "c1"],
        ["c4", "c1", "c1", "c0", "c0", "c0", "c0", "c1"],
        ["c3", "c1", "c0", "c0", "c0", "c0", "c0", "c1"],
        ["c3", "c0", "c0", "c0", "c0", "c0", "c0", "c1"],
        ["c2", "c0", "c0", "c0", "c0", "c0", "c1", "c0"],
        ["c2", "c0", "c0", "c0", "c0", "c1", "c1", "c0"],
        ["c1", "c1", "c1", "c1", "c0", "c0", "c0", "c0"],
    ]
    blit(img, 16, 0, cup_int)

    # (24, 0) 8x8: Bottle cork / stopper (Walnut + Paper)
    cork = [
        ["p3", "p2", "p2", "p1", "p1", "p0", "w2", "w1"],
        ["p2", "p2", "p1", "w3", "p1", "p0", "w2", "w0"],
        ["p2", "p1", "w3", "w2", "p0", "w2", "w1", "w0"],
        ["p1", "p1", "p0", "w2", "w2", "w1", "w1", "w0"],
        ["p1", "p0", "w3", "w2", "w1", "w1", "w0", "w0"],
        ["p0", "w3", "w2", "w1", "w1", "w0", "w0", "w0"],
        ["w3", "w2", "w1", "w1", "w0", "w0", "w0", "w0"],
        ["w1", "w1", "w0", "w0", "w0", "w0", "w0", "w0"],
    ]
    blit(img, 24, 0, cork)

    # (0, 8) 8x8: Paper tag with brass eyelet
    tag = [
        ["p3", "p3", "p3", "b3", "b2", "p2", "p2", "p1"],
        ["p3", "p2", "b3", "k",  "b0", "p2", "p2", "p1"],
        ["p3", "p2", "p2", "b2", "b0", "p2", "p1", "p1"],
        ["p3", "p2", "p1", "p1", "p1", "p2", "p1", "p0"],
        ["p2", "p2", "p2", "p2", "p1", "p1", "p1", "p0"],
        ["p2", "p1", "p1", "p1", "p1", "p1", "p0", "p0"],
        ["p2", "p1", "p1", "p0", "p0", "p0", "p0", "p0"],
        ["p1", "p0", "p0", "p0", "p0", "p0", "p0", "p0"],
    ]
    blit(img, 0, 8, tag)

    # (8, 8) 8x8: Braided twine & ember wax seal
    twine_wax = [
        ["p2", "p1", "p2", "p0", "p2", "p1", "p2", "p0"],
        ["p1", "p0", "p1", "p2", "p1", "p0", "p1", "p2"],
        ["p2", "p2", "m2", "m3", "m3", "m1", "p1", "p0"],
        ["p0", "m2", "m3", "m4", "m2", "m1", "m0", "p1"],
        ["p1", "m1", "m2", "m2", "m1", "m1", "m0", "p0"],
        ["p0", "m0", "m1", "m1", "m0", "m0", "p1", "p0"],
        ["p1", "p0", "p0", "m0", "m0", "p0", "p0", "p0"],
        ["p0", "p0", "p0", "p0", "p0", "p0", "p0", "p0"],
    ]
    blit(img, 8, 8, twine_wax)

    # (16, 8) 16x16: Static ember bed on wrought-iron grate
    ember_row_a = ["i2", "i3", "m2", "m3", "m2", "i1", "i2", "m3", "m4", "m2", "i1", "m1", "m2", "m3", "i2", "i1"]
    ember_row_b = ["i1", "m1", "m3", "m4", "m3", "m1", "i1", "m2", "m3", "m1", "i0", "m0", "m2", "m1", "i1", "i0"]
    ember_grate = ["i2", "i2", "i1", "i1", "i2", "i2", "i1", "i1", "i2", "i2", "i1", "i1", "i2", "i2", "i1", "i0"]
    ember_grid = [
        ember_grate,
        ember_row_a,
        ember_row_b,
        ["i1", "m0", "m2", "m3", "m2", "i0", "m1", "m3", "m4", "m2", "m0", "i1", "m2", "m3", "m1", "i0"],
        ember_grate,
        ["i2", "m2", "m4", "m3", "m1", "i1", "m2", "m2", "m1", "m0", "i2", "m2", "m4", "m3", "m2", "i1"],
        ember_row_b,
        ["i1", "m1", "m2", "m2", "m0", "i0", "i1", "m1", "m2", "m1", "i1", "m1", "m2", "m1", "i0", "i0"],
        ember_grate,
        ember_row_a,
        ["i1", "m2", "m3", "m2", "m1", "i1", "m1", "m3", "m4", "m2", "i0", "m0", "m2", "m3", "m1", "i0"],
        ["i0", "m0", "m1", "m2", "m0", "i0", "m0", "m2", "m2", "m1", "i0", "m0", "m1", "m1", "i0", "i0"],
        ember_grate,
        ember_row_b,
        ["i1", "m1", "m2", "m1", "m0", "i0", "m0", "m1", "m2", "m0", "i0", "i0", "m1", "m1", "i0", "i0"],
        ["i0", "i0", "i0", "i0", "i0", "i0", "i0", "i0", "i0", "i0", "i0", "i0", "i0", "i0", "i0", "i0"],
    ]
    blit(img, 16, 8, ember_grid)

    # (0, 16) 8x8: Solid white tintable meniscus / liquid helper
    blit(img, 0, 16, [["W"] * 8 for _ in range(8)])

    # (8, 16) 8x8: Glass body 30% alpha uniform patch
    blit(img, 8, 16, [["g"] * 8 for _ in range(8)])

    out = RES / "textures/block/apparatus_common.png"
    out.parent.mkdir(parents=True, exist_ok=True)
    img.save(out)


def write_grey_grid(path: Path, grid: list[list[tuple[int, int]]]) -> None:
    """Writes an RGBA sprite where every visible pixel has R==G==B==v and alpha==a."""
    h = len(grid)
    w = len(grid[0])
    img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    px = img.load()
    for y in range(h):
        for x in range(w):
            v, a = grid[y][x]
            if a == 0:
                px[x, y] = (0, 0, 0, 0)
            else:
                px[x, y] = (v, v, v, a)
    path.parent.mkdir(parents=True, exist_ok=True)
    img.save(path)


def mask_from_ascii(rows: list[str], legend: dict[str, tuple[int, int]]) -> list[list[tuple[int, int]]]:
    return [[legend[ch] for ch in row] for row in rows]


def author_particles() -> None:
    pdir = RES / "textures/particle"

    # Steam (8x8, 6 frames, fading & widening greyscale puff)
    steam_alphas = [220, 185, 150, 115, 80, 45]
    steam_shapes = [
        [
            "........",
            "........",
            "...OO...",
            "..O##O..",
            "..O##O..",
            "...OO...",
            "........",
            "........",
        ],
        [
            "........",
            "..OOOO..",
            ".O####O.",
            ".O#++#O.",
            ".O####O.",
            "..OOOO..",
            "........",
            "........",
        ],
        [
            "..OOOO..",
            ".O####O.",
            "O##++##O",
            "O##++##O",
            ".O####O.",
            "..O##O..",
            "........",
            "........",
        ],
        [
            ".OOOOO..",
            "O##++##.",
            "O#++++#O",
            "O##++##O",
            ".O####O.",
            "..OOOO..",
            "........",
            "........",
        ],
        [
            ".OOOOOO.",
            "O######O",
            "O##..##O",
            "O######O",
            ".O####O.",
            "..OOOO..",
            "........",
            "........",
        ],
        [
            "OOOOOOOO",
            "O#....#O",
            "O......O",
            "O#....#O",
            ".O....O.",
            "..OOOO..",
            "........",
            "........",
        ],
    ]
    for i, (shape, alpha) in enumerate(zip(steam_shapes, steam_alphas)):
        legend = {
            ".": (0, 0),
            "O": (220, max(20, alpha // 2)),
            "#": (242, alpha),
            "+": (255, alpha),
        }
        write_grey_grid(pdir / f"steam_{i}.png", mask_from_ascii(shape, legend))

    # Bubble (8x8, 4 frames, rising then popping)
    bubble_shapes = [
        [
            "........",
            "........",
            "...OO...",
            "..O++O..",
            "..O..O..",
            "...OO...",
            "........",
            "........",
        ],
        [
            "........",
            "..OOOO..",
            ".O++##O.",
            ".O+...O.",
            ".O....O.",
            ".O####O.",
            "..OOOO..",
            "........",
        ],
        [
            "..OOOO..",
            ".O+..#O.",
            "O+....#O",
            "O......O",
            "O......O",
            "O#....#O",
            ".O####O.",
            "..OOOO..",
        ],
        [
            ".O....O.",
            "O......O",
            "........",
            ".+....+.",
            "........",
            "O......O",
            ".O....O.",
            "........",
        ],
    ]
    bubble_legend = {".": (0, 0), "O": (210, 175), "#": (235, 210), "+": (255, 250)}
    for i, shape in enumerate(bubble_shapes):
        write_grey_grid(pdir / f"bubble_{i}.png", mask_from_ascii(shape, bubble_legend))

    # Droplet (4x4, greyscale tintable)
    droplet = [
        ".OO.",
        "O++O",
        "O##O",
        ".OO.",
    ]
    write_grey_grid(pdir / "droplet.png", mask_from_ascii(droplet, bubble_legend))

    # Dust (8x8, 4 frames, gentle settling specks)
    dust_shapes = [
        [
            "........",
            "........",
            "...++...",
            "..+##O..",
            "..O##O..",
            "...OO...",
            "........",
            "........",
        ],
        [
            "........",
            "..O..+..",
            "...++O..",
            "..O##...",
            "...OO.+.",
            "........",
            "........",
            "........",
        ],
        [
            "........",
            ".O....O.",
            "...++...",
            ".......O",
            "..O..+..",
            "........",
            "........",
            "........",
        ],
        [
            "........",
            ".O......",
            "......O.",
            "........",
            "..O.....",
            ".....O..",
            "........",
            "........",
        ],
    ]
    dust_alphas = [230, 190, 130, 75]
    for i, (shape, alpha) in enumerate(zip(dust_shapes, dust_alphas)):
        legend = {".": (0, 0), "O": (215, max(25, alpha // 2)), "#": (238, alpha), "+": (255, alpha)}
        write_grey_grid(pdir / f"dust_{i}.png", mask_from_ascii(shape, legend))

    # Chip (4x4, crisp angular shard, greyscale tintable)
    chip = [
        ".++.",
        "+##O",
        "O#OO",
        ".O..",
    ]
    chip_legend = {".": (0, 0), "O": (205, 220), "#": (235, 245), "+": (255, 255)}
    write_grey_grid(pdir / "chip.png", mask_from_ascii(chip, chip_legend))

    # Ember (4x4, section 5.1 Ember ramp)
    ember_img = Image.new("RGBA", (4, 4), (0, 0, 0, 0))
    blit(ember_img, 0, 0, [
        [".",  "m1", "m2", "."],
        ["m1", "m4", "m3", "m1"],
        ["m0", "m3", "m2", "m0"],
        [".",  "m0", "m1", "."],
    ])
    ember_img.save(pdir / "ember.png")

    # Glint (8x8, 3 frames, Brass + Glint)
    glint_shapes = [
        [
            "........",
            "........",
            "........",
            "...bb...",
            "...bb...",
            "........",
            "........",
            "........",
        ],
        [
            "........",
            "...bb...",
            "...WW...",
            ".bWWWWb.",
            "...WW...",
            "...bb...",
            "........",
            "........",
        ],
        [
            "...b....",
            "...W....",
            "..bWb...",
            "bWWWWWWb",
            "..bWb...",
            "...W....",
            "...b....",
            "........",
        ],
    ]
    glint_map = {".": (0, 0, 0, 0), "b": P["b3"], "W": P["GLASS_GLINT"] if "GLASS_GLINT" in P else P["W"]}
    for i, shape in enumerate(glint_shapes):
        gimg = Image.new("RGBA", (8, 8), (0, 0, 0, 0))
        gpx = gimg.load()
        for y, row in enumerate(shape):
            for x, ch in enumerate(row):
                gpx[x, y] = glint_map[ch]
        gimg.save(pdir / f"glint_{i}.png")


def main() -> None:
    author_common_sheet()
    author_particles()
    print("Wrote apparatus_common.png (32x32) and 20 particle sprites")


if __name__ == "__main__":
    main()
