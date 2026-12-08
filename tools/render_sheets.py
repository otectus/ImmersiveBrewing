#!/usr/bin/env python3
"""Software evidence harness for Immersive Brewing 1.5.0 visual review sheets.

Renders Minecraft block models (models/block/*.json) + GeckoLib rigs (geo/*.geo.json) with nearest-neighbor
UV sampling, top-left shading, alpha blending, and orthographic/isometric projections:
  - <prefix>_<station>_silhouette.png  (Front + 45 deg above pure black silhouettes, rule M1)
  - <prefix>_<station>_turnaround.png  (Front, Right, Back, Left, 45 deg Hero + 45 deg Top)
  - <prefix>_lineup_spruce.png         (All 4 stations on a spruce counter)
  - <prefix>_lineup_stone.png          (All 4 stations on a stone counter)

Also provides `--stitch` to build labelled contact sheets from in-game screenshots for V1-V6.
"""
from __future__ import annotations

import argparse
import json
import math
import re
from dataclasses import dataclass
from pathlib import Path
from typing import Sequence

import numpy as np
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "src/main/resources/assets/immersive_brewing"
BREWING_RIGS_JAVA = ROOT / "src/main/java/com/otectus/immersivebrewing/client/presentation/geo/BrewingRigs.java"

STATION_SPECS = {
    "kettle": {
        "title": "Brewer's Kettle",
        "models": ["brewers_kettle.json"],
        "rigs": [("kettle_apparatus.geo.json", {"page"})],
    },
    "mortar": {
        "title": "Apothecary's Mortar",
        "models": ["apothecary_mortar.json"],
        "rigs": [("mortar_station.geo.json", {"cover"})],
    },
    "alembic": {
        "title": "Alembic",
        "models": ["alembic.json", "alembic_glass.json"],
        "rigs": [("alembic_apparatus.geo.json", set())],
    },
    "rack": {
        "title": "Apothecary Rack",
        "models": ["apothecary_rack.json"],
        "rigs": [("apothecary_rack.geo.json", set())],
    },
}


@dataclass
class Quad:
    verts: np.ndarray  # (4, 3) float32 in model pixels
    uvs: np.ndarray    # (4, 2) float32 normalized [0..1]
    normal: np.ndarray # (3,) float32
    tex_rgba: np.ndarray  # (H, W, 4) uint8
    translucent: bool


def _load_texture(tex_ref: str, cache: dict[str, np.ndarray]) -> np.ndarray:
    if tex_ref in cache:
        return cache[tex_ref]
    if ":" in tex_ref:
        ns, sub = tex_ref.split(":", 1)
    else:
        ns, sub = "immersive_brewing", tex_ref
    if sub.startswith("textures/"):
        sub = sub[len("textures/"):]
    if sub.endswith(".png"):
        sub = sub[:-4]
    path = ASSETS / "textures" / f"{sub}.png"
    if ns == "immersive_brewing" and path.is_file():
        arr = np.asarray(Image.open(path).convert("RGBA"), dtype=np.uint8)
    else:
        arr = np.full((16, 16, 4), (160, 160, 160, 255), dtype=np.uint8)
    cache[tex_ref] = arr
    return arr


def _rot_matrix(axis: str, deg: float) -> np.ndarray:
    rad = math.radians(deg)
    c, s = math.cos(rad), math.sin(rad)
    if axis == "x":
        return np.array([[1, 0, 0], [0, c, -s], [0, s, c]], dtype=np.float32)
    if axis == "y":
        return np.array([[c, 0, s], [0, 1, 0], [-s, 0, c]], dtype=np.float32)
    return np.array([[c, -s, 0], [s, c, 0], [0, 0, 1]], dtype=np.float32)


def _euler_xyz(rx: float, ry: float, rz: float) -> np.ndarray:
    return _rot_matrix("z", rz) @ _rot_matrix("y", ry) @ _rot_matrix("x", rx)


def _resolve_tex(var: str, textures: dict[str, str]) -> str | None:
    cur = var
    seen = set()
    while cur.startswith("#"):
        k = cur[1:]
        if k in seen or k not in textures:
            return None
        seen.add(k)
        cur = textures[k]
    return cur


def _box_face_verts(x0: float, y0: float, z0: float, x1: float, y1: float, z1: float, face: str) -> tuple[np.ndarray, np.ndarray]:
    if face == "north":  # -Z
        v = np.array([[x1, y1, z0], [x0, y1, z0], [x0, y0, z0], [x1, y0, z0]], dtype=np.float32)
        n = np.array([0, 0, -1], dtype=np.float32)
    elif face == "south":  # +Z
        v = np.array([[x0, y1, z1], [x1, y1, z1], [x1, y0, z1], [x0, y0, z1]], dtype=np.float32)
        n = np.array([0, 0, 1], dtype=np.float32)
    elif face == "west":  # -X
        v = np.array([[x0, y1, z0], [x0, y1, z1], [x0, y0, z1], [x0, y0, z0]], dtype=np.float32)
        n = np.array([-1, 0, 0], dtype=np.float32)
    elif face == "east":  # +X
        v = np.array([[x1, y1, z1], [x1, y1, z0], [x1, y0, z0], [x1, y0, z1]], dtype=np.float32)
        n = np.array([1, 0, 0], dtype=np.float32)
    elif face == "up":  # +Y
        v = np.array([[x0, y1, z0], [x1, y1, z0], [x1, y1, z1], [x0, y1, z1]], dtype=np.float32)
        n = np.array([0, 1, 0], dtype=np.float32)
    else:  # down -Y
        v = np.array([[x0, y0, z1], [x1, y0, z1], [x1, y0, z0], [x0, y0, z0]], dtype=np.float32)
        n = np.array([0, -1, 0], dtype=np.float32)
    return v, n


def load_block_model(filename: str, tex_cache: dict[str, np.ndarray]) -> list[Quad]:
    path = ASSETS / "models/block" / filename
    data = json.loads(path.read_text())
    textures = data.get("textures", {})
    quads: list[Quad] = []
    for el in data.get("elements", []):
        x0, y0, z0 = el["from"]
        x1, y1, z1 = el["to"]
        rot = el.get("rotation")
        R = None
        orig = None
        if rot:
            R = _rot_matrix(rot["axis"], rot["angle"])
            orig = np.array(rot["origin"], dtype=np.float32)
        for fname, fdata in el.get("faces", {}).items():
            ref = _resolve_tex(fdata["texture"], textures)
            if not ref:
                continue
            tex = _load_texture(ref, tex_cache)
            u0, v0, u1, v1 = fdata.get("uv", [0, 0, 16, 16])
            uvs = np.array([[u0, v0], [u1, v0], [u1, v1], [u0, v1]], dtype=np.float32) / 16.0
            frot = (fdata.get("rotation", 0) // 90) % 4
            if frot:
                uvs = np.roll(uvs, -frot, axis=0)
            verts, n = _box_face_verts(x0, y0, z0, x1, y1, z1, fname)
            if R is not None:
                verts = (verts - orig) @ R.T + orig
                n = n @ R.T
            has_alpha = bool(np.any((tex[:, :, 3] > 0) & (tex[:, :, 3] < 255)))
            quads.append(Quad(verts=verts, uvs=uvs, normal=n, tex_rgba=tex, translucent=has_alpha))
    return quads


def _rig_texture_for(rig_filename: str) -> str:
    stem = rig_filename.replace(".geo.json", "")
    if BREWING_RIGS_JAVA.is_file():
        src = BREWING_RIGS_JAVA.read_text()
        m = re.search(rf'new RigRenderer\("{re.escape(stem)}",\s*ImmersiveBrewing\.id\("([^"]+)"\)\)', src)
        if m:
            return f"immersive_brewing:{m.group(1)}"
    return f"immersive_brewing:textures/rig/{stem}.png"


def load_geo_rig(rig_filename: str, hidden_bones: set[str], tex_cache: dict[str, np.ndarray]) -> list[Quad]:
    path = ASSETS / "geo" / rig_filename
    data = json.loads(path.read_text())
    tex_ref = _rig_texture_for(rig_filename)
    tex = _load_texture(tex_ref, tex_cache)
    th, tw = tex.shape[:2]
    has_alpha = bool(np.any((tex[:, :, 3] > 0) & (tex[:, :, 3] < 255)))
    quads: list[Quad] = []
    for geom in data.get("minecraft:geometry", []):
        bones = {b["name"]: b for b in geom.get("bones", [])}

        def bone_transform(name: str, pts: np.ndarray, is_dir: bool = False) -> np.ndarray:
            chain = []
            cur = bones.get(name)
            while cur is not None:
                chain.append(cur)
                cur = bones.get(cur.get("parent"))
            for b in chain:
                rot = b.get("rotation")
                if rot:
                    piv = np.array(b.get("pivot", [0, 0, 0]), dtype=np.float32)
                    # Bedrock geo uses (-rx, -ry, rz) or standard euler about pivot
                    R = _euler_xyz(-rot[0], -rot[1], rot[2])
                    if is_dir:
                        pts = pts @ R.T
                    else:
                        pts = (pts - piv) @ R.T + piv
            return pts

        for bname, bone in bones.items():
            if bname in hidden_bones:
                continue
            for cube in bone.get("cubes", []):
                ox, oy, oz = cube["origin"]
                sx, sy, sz = cube["size"]
                x0, y0, z0 = ox, oy, oz
                x1, y1, z1 = ox + sx, oy + sy, oz + sz
                crot = cube.get("rotation")
                cpiv = np.array(cube.get("pivot", [ox + sx / 2, oy + sy / 2, oz + sz / 2]), dtype=np.float32)
                cR = _euler_xyz(-crot[0], -crot[1], crot[2]) if crot else None
                uv_map = cube.get("uv", {})
                if not isinstance(uv_map, dict):
                    continue
                for fname, fdata in uv_map.items():
                    u0, v0 = fdata["uv"]
                    uw, vh = fdata["uv_size"]
                    verts, n = _box_face_verts(x0, y0, z0, x1, y1, z1, fname)
                    if cR is not None:
                        verts = (verts - cpiv) @ cR.T + cpiv
                        n = n @ cR.T
                    verts = bone_transform(bname, verts, is_dir=False)
                    n = bone_transform(bname, n, is_dir=True)
                    # Convert Bedrock geo (-X) to Minecraft block space (+X)
                    verts[:, 0] = -verts[:, 0]
                    n[0] = -n[0]
                    uvs = np.array([
                        [u0 / tw, v0 / th],
                        [(u0 + uw) / tw, v0 / th],
                        [(u0 + uw) / tw, (v0 + vh) / th],
                        [u0 / tw, (v0 + vh) / th],
                    ], dtype=np.float32)
                    quads.append(Quad(verts=verts, uvs=uvs, normal=n, tex_rgba=tex, translucent=has_alpha))
    return quads


def load_station(station: str, tex_cache: dict[str, np.ndarray], offset: tuple[float, float, float] = (0, 0, 0)) -> list[Quad]:
    spec = STATION_SPECS[station]
    quads: list[Quad] = []
    for m in spec["models"]:
        quads.extend(load_block_model(m, tex_cache))
    for r, hidden in spec["rigs"]:
        quads.extend(load_geo_rig(r, hidden, tex_cache))
    if offset != (0, 0, 0):
        off = np.array(offset, dtype=np.float32)
        for q in quads:
            q.verts = q.verts + off
    return quads


def render_quads(
    quads: Sequence[Quad],
    size: tuple[int, int],
    yaw_deg: float,
    pitch_deg: float,
    scale: float,
    center: tuple[float, float, float] = (8.0, 8.0, 8.0),
    bg_rgba: tuple[int, int, int, int] = (0xF6, 0xEF, 0xD8, 0xFF),
    silhouette: bool = False,
) -> Image.Image:
    W, H = size
    img = np.empty((H, W, 4), dtype=np.float32)
    img[:, :] = bg_rgba
    zbuf = np.full((H, W), -1e9, dtype=np.float32)

    # View matrix: look from camera at +Z? Note front of station is -Z (north).
    # Rotate around Y by (180 + yaw_deg) so yaw=0 looks straight at the north (-Z) face!
    Ry = _rot_matrix("y", 180.0 + yaw_deg)
    Rx = _rot_matrix("x", pitch_deg)
    V = Rx @ Ry
    c = np.array(center, dtype=np.float32)

    opaque_tris = []
    trans_tris = []
    for q in quads:
        pts = (q.verts - c) @ V.T
        n = q.normal @ V.T
        # Screen coords: +X right, +Y down
        sx = W * 0.5 + pts[:, 0] * scale
        sy = H * 0.54 - pts[:, 1] * scale
        sz = pts[:, 2]  # larger sz is closer to camera
        # Shade by world normal (Minecraft top-left directional feel)
        wn = q.normal
        shade = 1.0 if wn[1] > 0.5 else 0.55 if wn[1] < -0.5 else 0.72 if abs(wn[0]) > 0.5 else 0.88
        for tri_idx in ((0, 1, 2), (0, 2, 3)):
            i0, i1, i2 = tri_idx
            item = (
                sx[[i0, i1, i2]],
                sy[[i0, i1, i2]],
                sz[[i0, i1, i2]],
                q.uvs[[i0, i1, i2]],
                q.tex_rgba,
                shade,
                float(np.mean(sz[[i0, i1, i2]])),
            )
            if q.translucent:
                trans_tris.append(item)
            else:
                opaque_tris.append(item)

    def rasterize(tri, is_trans: bool) -> None:
        xs, ys, zs, uvs, tex, shade, _ = tri
        area = (xs[1] - xs[0]) * (ys[2] - ys[0]) - (ys[1] - ys[0]) * (xs[2] - xs[0])
        if abs(area) < 1e-4:
            return
        minx = max(0, int(math.floor(min(xs))))
        maxx = min(W - 1, int(math.ceil(max(xs))))
        miny = max(0, int(math.floor(min(ys))))
        maxy = min(H - 1, int(math.ceil(max(ys))))
        if minx > maxx or miny > maxy:
            return
        gx = np.arange(minx, maxx + 1, dtype=np.float32) + 0.5
        gy = np.arange(miny, maxy + 1, dtype=np.float32) + 0.5
        px, py = np.meshgrid(gx, gy)
        w0 = ((xs[1] - px) * (ys[2] - py) - (ys[1] - py) * (xs[2] - px)) / area
        w1 = ((xs[2] - px) * (ys[0] - py) - (ys[2] - py) * (xs[0] - px)) / area
        w2 = 1.0 - w0 - w1
        eps = -1e-4
        inside = (w0 >= eps) & (w1 >= eps) & (w2 >= eps)
        if not np.any(inside):
            return
        pz = w0 * zs[0] + w1 * zs[1] + w2 * zs[2]
        z_mask = inside & (pz > zbuf[miny:maxy + 1, minx:maxx + 1])
        if not np.any(z_mask):
            return
        pu = np.clip(w0 * uvs[0, 0] + w1 * uvs[1, 0] + w2 * uvs[2, 0], 0.0, 0.9999)
        pv = np.clip(w0 * uvs[0, 1] + w1 * uvs[1, 1] + w2 * uvs[2, 1], 0.0, 0.9999)
        th, tw = tex.shape[:2]
        tx = np.clip((pu * tw).astype(np.int32), 0, tw - 1)
        ty = np.clip((pv * th).astype(np.int32), 0, th - 1)
        sampled = tex[ty, tx].astype(np.float32)
        vis = z_mask & (sampled[:, :, 3] > 8.0)
        if not np.any(vis):
            return
        yy, xx = np.where(vis)
        ry = yy + miny
        rx = xx + minx
        if silhouette:
            zbuf[ry, rx] = np.maximum(zbuf[ry, rx], pz[yy, xx])
            img[ry, rx] = (0x17, 0x13, 0x1A, 255.0)
            return
        src = sampled[yy, xx]
        alpha = src[:, 3:4] / 255.0
        rgb = np.clip(src[:, :3] * shade, 0.0, 255.0)
        if not is_trans:
            opaque_mask = alpha[:, 0] > 0.98
            if np.any(opaque_mask):
                ory, orx = ry[opaque_mask], rx[opaque_mask]
                zbuf[ory, orx] = pz[yy[opaque_mask], xx[opaque_mask]]
                img[ory, orx, :3] = rgb[opaque_mask]
                img[ory, orx, 3] = 255.0
        else:
            img[ry, rx, :3] = rgb * alpha + img[ry, rx, :3] * (1.0 - alpha)
            img[ry, rx, 3] = 255.0

    for t in opaque_tris:
        rasterize(t, False)
    trans_tris.sort(key=lambda t: t[6])
    for t in trans_tris:
        rasterize(t, True)

    return Image.fromarray(np.clip(img, 0, 255).astype(np.uint8), "RGBA")


def counter_quads(kind: str, x_min: float, x_max: float) -> list[Quad]:
    # Author a simple clean slate/wood/stone counter slab + back wall behind rack (x around 54..70)
    if kind == "spruce":
        col = np.full((16, 16, 4), (0x6B, 0x46, 0x30, 255), dtype=np.uint8)
        col[:2, :, :3] = (0x8C, 0x62, 0x42)
        col[14:, :, :3] = (0x4A, 0x2E, 0x20)
    else:
        col = np.full((16, 16, 4), (0x7D, 0x78, 0x72, 255), dtype=np.uint8)
        col[:2, :, :3] = (0x9C, 0x96, 0x8D)
        col[14:, :, :3] = (0x5E, 0x5A, 0x57)
    quads: list[Quad] = []
    # Counter top slab under stations (y=-6..0, z=-4..18)
    for fname in ("up", "down", "north", "south", "west", "east"):
        verts, n = _box_face_verts(x_min, -6.0, -4.0, x_max, 0.0, 18.0, fname)
        uvs = np.array([[0, 0], [1, 0], [1, 1], [0, 1]], dtype=np.float32)
        quads.append(Quad(verts=verts, uvs=uvs, normal=n, tex_rgba=col, translucent=False))
    # Back wall behind Apothecary Rack so wall furniture doesn't float in air
    for fname in ("up", "down", "north", "south", "west", "east"):
        verts, n = _box_face_verts(x_max - 20.0, 0.0, 8.0, x_max, 18.0, 18.0, fname)
        uvs = np.array([[0, 0], [1, 0], [1, 1], [0, 1]], dtype=np.float32)
        quads.append(Quad(verts=verts, uvs=uvs, normal=n, tex_rgba=col, translucent=False))
    return quads


def make_station_sheets(station: str, prefix: str, out_dir: Path, tex_cache: dict[str, np.ndarray]) -> list[Path]:
    quads = load_station(station, tex_cache)
    out_dir.mkdir(parents=True, exist_ok=True)
    title = STATION_SPECS[station]["title"]

    # 1. Silhouette sheet (M1: front & 45 deg above)
    sil_front = render_quads(quads, (240, 240), 0.0, 0.0, 9.5, silhouette=True)
    sil_top = render_quads(quads, (240, 240), 0.0, 45.0, 8.8, silhouette=True)
    sil_sheet = Image.new("RGBA", (520, 290), (0xF6, 0xEF, 0xD8, 255))
    sil_sheet.paste(sil_front, (15, 36))
    sil_sheet.paste(sil_top, (265, 36))
    d = ImageDraw.Draw(sil_sheet)
    d.text((15, 10), f"{title} ({prefix}) - Silhouettes (M1)", fill=(0x17, 0x13, 0x1A, 255))
    d.text((95, 270), "Front", fill=(0x17, 0x13, 0x1A, 255))
    d.text((345, 270), "45 deg Above", fill=(0x17, 0x13, 0x1A, 255))
    sil_path = out_dir / f"{prefix}_{station}_silhouette.png"
    sil_sheet.save(sil_path)

    # 2. Turnaround sheet (Front, Right, Back, Left, Hero 45, Top 45)
    views = [
        ("Front", 0.0, 0.0, 8.8),
        ("Right", -90.0, 0.0, 8.8),
        ("Back", 180.0, 0.0, 8.8),
        ("Left", 90.0, 0.0, 8.8),
        ("45 deg Hero", 35.0, 28.0, 8.2),
        ("45 deg Front", 0.0, 45.0, 8.2),
    ]
    turn = Image.new("RGBA", (750, 520), (0xE8, 0xDB, 0xB8, 255))
    td = ImageDraw.Draw(turn)
    td.text((15, 10), f"{title} ({prefix}) - Turnaround", fill=(0x17, 0x13, 0x1A, 255))
    for i, (lbl, yaw, pitch, sc) in enumerate(views):
        col, row = i % 3, i // 3
        cell = render_quads(quads, (230, 220), yaw, pitch, sc, bg_rgba=(0xF6, 0xEF, 0xD8, 255))
        x0, y0 = 15 + col * 245, 38 + row * 240
        turn.paste(cell, (x0, y0))
        td.text((x0 + 8, y0 + 202), lbl, fill=(0x17, 0x13, 0x1A, 255))
    turn_path = out_dir / f"{prefix}_{station}_turnaround.png"
    turn.save(turn_path)
    return [sil_path, turn_path]


def make_lineup_sheets(prefix: str, out_dir: Path, tex_cache: dict[str, np.ndarray]) -> list[Path]:
    out_dir.mkdir(parents=True, exist_ok=True)
    # Kettle @ x=0, Mortar @ x=20, Alembic @ x=40, Rack @ x=60 (shifted toward z=+8 against back wall)
    stations = [
        ("kettle", (0.0, 0.0, 0.0)),
        ("mortar", (20.0, 0.0, 0.0)),
        ("alembic", (40.0, 0.0, 0.0)),
        ("rack", (60.0, 2.0, 0.0)),
    ]
    station_quads: list[Quad] = []
    for name, off in stations:
        station_quads.extend(load_station(name, tex_cache, offset=off))

    out_paths = []
    for counter in ("spruce", "stone"):
        scene = counter_quads(counter, -4.0, 80.0) + station_quads
        hero = render_quads(scene, (960, 380), 20.0, 24.0, 8.2, center=(38.0, 6.0, 6.0), bg_rgba=(0xE8, 0xDB, 0xB8, 255))
        sheet = Image.new("RGBA", (960, 415), (0xE8, 0xDB, 0xB8, 255))
        sheet.paste(hero, (0, 30))
        d = ImageDraw.Draw(sheet)
        d.text((15, 8), f"All 4 Stations ({prefix}) on {counter.title()} Counter", fill=(0x17, 0x13, 0x1A, 255))
        p = out_dir / f"{prefix}_lineup_{counter}.png"
        sheet.save(p)
        out_paths.append(p)
    return out_paths


def stitch_images(inputs: list[Path], cols: int, out_path: Path, title: str) -> None:
    if not inputs:
        raise SystemExit("No input images to stitch")
    opened = [(p.stem, Image.open(p).convert("RGBA")) for p in inputs]
    cell_w = max(im.width for _, im in opened)
    cell_h = max(im.height for _, im in opened)
    rows = (len(opened) + cols - 1) // cols
    sheet = Image.new("RGBA", (cols * cell_w + (cols + 1) * 16, rows * (cell_h + 24) + 48), (0xE8, 0xDB, 0xB8, 255))
    d = ImageDraw.Draw(sheet)
    d.text((16, 12), title, fill=(0x17, 0x13, 0x1A, 255))
    for i, (label, im) in enumerate(opened):
        c, r = i % cols, i // cols
        x = 16 + c * (cell_w + 16)
        y = 40 + r * (cell_h + 24)
        sheet.paste(im, (x, y))
        d.text((x + 4, y + cell_h + 4), label, fill=(0x17, 0x13, 0x1A, 255))
    out_path.parent.mkdir(parents=True, exist_ok=True)
    sheet.save(out_path)


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--prefix", default="before")
    parser.add_argument("--out", type=Path, default=ROOT / "build/reports/1.5.0-visual-overhaul/before")
    parser.add_argument("--stations", nargs="*", default=list(STATION_SPECS.keys()))
    parser.add_argument("--stitch", nargs="*", help="Stitch existing PNGs into a labelled contact sheet")
    parser.add_argument("--cols", type=int, default=3)
    parser.add_argument("--title", default="State Contact Sheet")
    args = parser.parse_args()

    args.out = args.out.resolve()
    if args.stitch:
        inputs = [Path(p) for p in args.stitch]
        stitch_images(inputs, args.cols, args.out, args.title)
        print(f"Stitched {len(inputs)} image(s) -> {args.out}")
        return 0

    tex_cache: dict[str, np.ndarray] = {}
    written: list[Path] = []
    for s in args.stations:
        written.extend(make_station_sheets(s, args.prefix, args.out, tex_cache))
    if set(args.stations) == set(STATION_SPECS.keys()):
        written.extend(make_lineup_sheets(args.prefix, args.out, tex_cache))
    for p in written:
        print(p.resolve().relative_to(ROOT))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
