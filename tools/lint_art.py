#!/usr/bin/env python3
"""Visual overhaul linter for Immersive Brewing (spec section 5.4).

Enforces:
  1. Palette compliance (exact section 5.1 RGBs; greyscale on tintable sprites; no textures/rig/*.png).
  2. Model & rig face UV area == geometric area (1:1 texel density per T2).
  3. Element minimum dimensions (>= 1.0 px, or >= 0.5 px only on the closed M3 list).
  4. Element & per-bone cube count budgets (M5).
  5. Rig bone & clip contract against BrewingRigs.java.
  6. Texture references (no missing referenced textures; no orphan block/item/rig textures).
  7. No 0x[0-9A-Fa-f]{8} literals in client/render/*.java (T8).

Usage:
  python3 tools/lint_art.py                 # full repo strict check
  python3 tools/lint_art.py --only-authored # strict check limited to art/authored_manifest.json
  python3 tools/lint_art.py --report-only   # print full repo findings and exit 0
"""
from __future__ import annotations

import argparse
import json
import re
import sys
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "tools"))
import art_ownership  # noqa: E402

ASSETS = ROOT / "src/main/resources/assets/immersive_brewing"
RENDER_DIR = ROOT / "src/main/java/com/otectus/immersivebrewing/client/render"
BREWING_RIGS_JAVA = ROOT / "src/main/java/com/otectus/immersivebrewing/client/presentation/geo/BrewingRigs.java"
MANIFEST_PATH = ROOT / "art/authored_manifest.json"

# Section 5.1 exact binding RGB palette (tolerance 0)
PALETTE_RGB: set[tuple[int, int, int]] = {
    # Copper
    (0x5A, 0x2A, 0x22), (0x8A, 0x45, 0x30), (0xB8, 0x68, 0x3F), (0xD9, 0x8F, 0x5A), (0xF2, 0xBE, 0x8A),
    # Patina
    (0x2F, 0x6B, 0x5E), (0x4E, 0x9A, 0x82), (0x86, 0xC7, 0xA6),
    # Wrought iron
    (0x1E, 0x1F, 0x26), (0x30, 0x32, 0x3B), (0x47, 0x4A, 0x55), (0x66, 0x6A, 0x75), (0x8E, 0x92, 0x9B),
    # Slate
    (0x33, 0x31, 0x3A), (0x4A, 0x48, 0x52), (0x65, 0x63, 0x6B), (0x84, 0x82, 0x8A), (0xA7, 0xA5, 0xA8),
    # Granite
    (0x5E, 0x5A, 0x57), (0x7D, 0x78, 0x72), (0x9C, 0x96, 0x8D), (0xBD, 0xB6, 0xAA), (0xDA, 0xD4, 0xC6),
    # Walnut
    (0x2E, 0x1C, 0x16), (0x4A, 0x2E, 0x20), (0x6B, 0x46, 0x30), (0x8C, 0x62, 0x42), (0xAD, 0x84, 0x59),
    # Brass
    (0x6A, 0x4A, 0x1C), (0x9A, 0x72, 0x26), (0xC9, 0x9A, 0x35), (0xE8, 0xC5, 0x5A), (0xFB, 0xE9, 0xA0),
    # Ceramic
    (0x8C, 0x84, 0x74), (0xB8, 0xB0, 0x9E), (0xDC, 0xD5, 0xC3), (0xF1, 0xEC, 0xDD), (0xFF, 0xFD, 0xF2),
    # Paper & linen
    (0xA8, 0x94, 0x6A), (0xCD, 0xBB, 0x90), (0xE8, 0xDB, 0xB8), (0xF6, 0xEF, 0xD8),
    # Ember
    (0x7A, 0x1E, 0x12), (0xC8, 0x40, 0x1A), (0xF0, 0x7A, 0x1E), (0xFF, 0xB5, 0x34), (0xFF, 0xE9, 0x8A),
    # Glass
    (0xCF, 0xE6, 0xE6), (0x7F, 0xA6, 0xA8), (0xFF, 0xFF, 0xFF),
    # Line
    (0x17, 0x13, 0x1A),
}

TINTABLE_PREFIXES = (
    "brew_still", "brew_flow", "fx_shadow", "fx_bubble", "fx_flake", "fx_foam", "fx_ripple", "fx_shard",
    "steam_", "bubble_", "droplet", "dust_", "chip",
)
M3_HALF_PX_ALLOW = ("paper", "page", "tag", "blade", "glass", "wall", "sight", "hook", "wire", "liquid", "film", "meniscus", "twine")
MODEL_BUDGETS = {
    "brewers_kettle.json": 48,
    "brewers_kettle_lit.json": 48,
    "apothecary_mortar.json": 24,
    "apothecary_mortar_item.json": 24,
    "apothecary_rack.json": 28,
}
GLASS_BODY_RGB = (0xCF, 0xE6, 0xE6)
GLASS_EDGE_RGB = (0x7F, 0xA6, 0xA8)
GLASS_GLINT_RGB = (0xFF, 0xFF, 0xFF)


def is_tintable_sprite(path: Path) -> bool:
    stem = path.stem
    return any(stem == p or stem.startswith(p) for p in TINTABLE_PREFIXES)


def check_texture_palette(path: Path) -> list[str]:
    findings: list[str] = []
    if path.parent.name == "rig" and "textures/rig/" in path.as_posix():
        findings.append(f"[palette] {rel(path)}: retired textures/rig/ strip must be removed")
    with Image.open(path) as im:
        rgba = im.convert("RGBA")
        w, h = rgba.size
        px = rgba.load()
        tintable = is_tintable_sprite(path)
        bad_colors: dict[tuple[int, int, int, int], tuple[int, int]] = {}
        non_grey: list[tuple[int, int, tuple[int, int, int, int]]] = []
        bad_glass_alpha = 0
        for y in range(h):
            for x in range(w):
                r, g, b, a = px[x, y]
                if a == 0:
                    continue
                rgb = (r, g, b)
                if tintable:
                    if not (r == g == b):
                        non_grey.append((x, y, (r, g, b, a)))
                else:
                    if rgb not in PALETTE_RGB:
                        bad_colors.setdefault((r, g, b, a), (x, y))
                    elif 0 < a < 255 and rgb == GLASS_BODY_RGB and not (60 <= a <= 92):
                        bad_glass_alpha += 1
                    elif 0 < a < 255 and rgb not in (GLASS_BODY_RGB, GLASS_EDGE_RGB, GLASS_GLINT_RGB):
                        bad_colors.setdefault((r, g, b, a), (x, y))
        if non_grey:
            x, y, col = non_grey[0]
            findings.append(f"[palette] {rel(path)}: tintable sprite has non-greyscale pixel {col} at ({x},{y}) ({len(non_grey)} px)")
        if bad_colors:
            sample = ", ".join(f"#{c[0]:02X}{c[1]:02X}{c[2]:02X}@{pos[0]},{pos[1]}" for c, pos in list(bad_colors.items())[:5])
            findings.append(f"[palette] {rel(path)}: {len(bad_colors)} color(s) outside section 5.1 palette: {sample}")
        if bad_glass_alpha:
            findings.append(f"[palette] {rel(path)}: {bad_glass_alpha} glass body pixels outside 25-35% alpha")
    return findings


def _texture_size(tex_ref: str, assets_root: Path) -> tuple[int, int] | None:
    if ":" in tex_ref:
        ns, sub = tex_ref.split(":", 1)
        if ns != "immersive_brewing":
            return (16, 16)
    else:
        sub = tex_ref
    p = assets_root / "textures" / f"{sub}.png"
    if not p.is_file():
        return None
    with Image.open(p) as im:
        tw, th = im.size
    mcmeta = Path(f"{p}.mcmeta")
    if mcmeta.is_file() and th > tw:
        # Animated strip texture: Minecraft UVs [0..16] span one frame (tw x tw).
        return (tw, tw)
    return (tw, th)


def _resolve_texture(var: str, textures: dict[str, str]) -> str | None:
    seen = set()
    cur = var
    while cur.startswith("#"):
        key = cur[1:]
        if key in seen or key not in textures:
            return None
        seen.add(key)
        cur = textures[key]
    return cur


def _face_dims(size: list[float], face_name: str) -> tuple[float, float]:
    dx, dy, dz = size
    if face_name in ("up", "down"):
        return (dx, dz)
    if face_name in ("north", "south"):
        return (dx, dy)
    return (dz, dy)


def _allow_half_px(name: str | None) -> bool:
    if not name:
        return False
    low = name.lower()
    return any(tok in low for tok in M3_HALF_PX_ALLOW)


def check_block_model(path: Path, assets_root: Path = ASSETS) -> list[str]:
    findings: list[str] = []
    if path.name == "presentation_assets.json":
        return findings
    data = json.loads(path.read_text())
    textures = data.get("textures", {})
    elements = data.get("elements", [])

    # M5 budget
    if path.name in MODEL_BUDGETS and len(elements) > MODEL_BUDGETS[path.name]:
        findings.append(f"[budget] {rel(path)}: {len(elements)} elements exceeds M5 limit {MODEL_BUDGETS[path.name]}")

    for idx, el in enumerate(elements):
        frm = el.get("from", [0, 0, 0])
        to = el.get("to", [0, 0, 0])
        dims = [abs(to[i] - frm[i]) for i in range(3)]
        name = el.get("name", "")
        min_dim = min(dims)
        allowed = 0.5 if _allow_half_px(name) else 1.0
        if min_dim < allowed - 1e-4:
            findings.append(f"[m3-min-size] {rel(path)} element[{idx}] ({name or 'unnamed'}): size {dims} < {allowed} px")

        for fname, face in el.get("faces", {}).items():
            ref = _resolve_texture(face.get("texture", ""), textures)
            if not ref:
                findings.append(f"[texture-ref] {rel(path)} element[{idx}].{fname}: unresolved texture {face.get('texture')}")
                continue
            tsize = _texture_size(ref, assets_root)
            if tsize is None:
                findings.append(f"[texture-ref] {rel(path)} element[{idx}].{fname}: missing PNG for {ref}")
                continue
            if "uv" not in face:
                findings.append(f"[uv-missing] {rel(path)} element[{idx}].{fname}: missing explicit uv bounds")
                continue
            u0, v0, u1, v1 = face["uv"]
            tw, th = tsize
            du = abs(u1 - u0) * (tw / 16.0)
            dv = abs(v1 - v0) * (th / 16.0)
            if face.get("rotation", 0) in (90, 270):
                du, dv = dv, du
            gw, gh = _face_dims(dims, fname)
            g_area = gw * gh
            t_area = du * dv
            if abs(t_area - g_area) > 0.05 or abs(du - gw) > 0.05 or abs(dv - gh) > 0.05:
                findings.append(
                    f"[uv-density] {rel(path)} element[{idx}].{fname}: UV ({du:.2f}x{dv:.2f} px) != geometry ({gw:.2f}x{gh:.2f} px)"
                )
    return findings


def check_geo_model(path: Path) -> list[str]:
    findings: list[str] = []
    data = json.loads(path.read_text())
    geoms = data.get("minecraft:geometry", [])
    for geom in geoms:
        for bone in geom.get("bones", []):
            bname = bone.get("name", "")
            cubes = bone.get("cubes", [])
            if len(cubes) > 14:
                findings.append(f"[budget] {rel(path)} bone '{bname}': {len(cubes)} cubes > 14 limit")
            for idx, cube in enumerate(cubes):
                size = [abs(v) for v in cube.get("size", [0, 0, 0])]
                allowed = 0.5 if _allow_half_px(bname) else 1.0
                if size and min(size) < allowed - 1e-4:
                    findings.append(f"[m3-min-size] {rel(path)} bone '{bname}'[{idx}]: size {size} < {allowed} px")
                uv = cube.get("uv", {})
                if isinstance(uv, dict):
                    for fname, face in uv.items():
                        usize = face.get("uv_size")
                        if usize is None:
                            continue
                        du, dv = abs(usize[0]), abs(usize[1])
                        gw, gh = _face_dims(size, fname)
                        if abs(du * dv - gw * gh) > 0.05 or abs(du - gw) > 0.05 or abs(dv - gh) > 0.05:
                            findings.append(
                                f"[uv-density] {rel(path)} bone '{bname}'[{idx}].{fname}: uv_size ({du:.2f}x{dv:.2f}) != geometry ({gw:.2f}x{gh:.2f})"
                            )
    return findings


def check_alembic_combined_budget(models_dir: Path) -> list[str]:
    a = models_dir / "alembic.json"
    g = models_dir / "alembic_glass.json"
    if not (a.is_file() and g.is_file()):
        return []
    count = len(json.loads(a.read_text()).get("elements", [])) + len(json.loads(g.read_text()).get("elements", []))
    if count > 48:
        return [f"[budget] alembic.json + alembic_glass.json combined elements {count} > 48 M5 limit"]
    return []


def check_rig_contracts(
    assets_root: Path = ASSETS,
    brewing_rigs_java: Path = BREWING_RIGS_JAVA,
    only_rigs: set[str] | None = None,
) -> list[str]:
    findings: list[str] = []
    text = brewing_rigs_java.read_text()
    bone_map = {
        "KETTLE_BONES": "kettle_apparatus",
        "TOOL_BONES": "mortar_tools",
        "MORTAR_BONES": "mortar_station",
        "ALEMBIC_BONES": "alembic_apparatus",
        "RACK_BONES": "apothecary_rack",
    }
    rig_const_to_file = {
        "KETTLE": "kettle_apparatus",
        "MORTAR_TOOLS": "mortar_tools",
        "MORTAR_STATION": "mortar_station",
        "ALEMBIC": "alembic_apparatus",
        "RACK": "apothecary_rack",
    }
    for const, rig_name in bone_map.items():
        if only_rigs is not None and rig_name not in only_rigs:
            continue
        m = re.search(rf'{const}\s*=\s*\{{([^}}]+)\}}', text)
        if not m:
            findings.append(f"[rig-contract] {const} not found in BrewingRigs.java")
            continue
        req_bones = re.findall(r'"([^"]+)"', m.group(1))
        geo_path = assets_root / "geo" / f"{rig_name}.geo.json"
        if not geo_path.is_file():
            findings.append(f"[rig-contract] missing {rel(geo_path)}")
            continue
        have_bones = {b["name"] for g in json.loads(geo_path.read_text()).get("minecraft:geometry", []) for b in g.get("bones", [])}
        for b in req_bones:
            if b not in have_bones:
                findings.append(f"[rig-contract] {rel(geo_path)} missing bone '{b}'")

    clip_cache: dict[str, set[str]] = {}
    for rig_name in rig_const_to_file.values():
        if only_rigs is not None and rig_name not in only_rigs:
            continue
        anim_path = assets_root / "animations" / f"{rig_name}.animation.json"
        if anim_path.is_file():
            clip_cache[rig_name] = set(json.loads(anim_path.read_text()).get("animations", {}).keys())
        else:
            clip_cache[rig_name] = set()
            findings.append(f"[rig-contract] missing {rel(anim_path)}")

    for m in re.finditer(r'(KETTLE|MORTAR_TOOLS|MORTAR_STATION|ALEMBIC|RACK)\.animations\(\),\s*"([a-z0-9_]+)"', text):
        rig_name = rig_const_to_file[m.group(1)]
        if only_rigs is not None and rig_name not in only_rigs:
            continue
        clip = m.group(2)
        if clip.endswith("_"):
            for i in range(6):
                if f"{clip}{i}" not in clip_cache[rig_name]:
                    findings.append(f"[rig-contract] {rig_name}.animation.json missing clip '{clip}{i}'")
        elif clip not in clip_cache[rig_name]:
            findings.append(f"[rig-contract] {rig_name}.animation.json missing clip '{clip}'")
    return findings


def strip_comments(java_text: str) -> str:
    return re.sub(r'//[^\n]*|/\*.*?\*/', '', java_text, flags=re.S)


def check_no_hex_literals(java_path: Path) -> list[str]:
    clean = strip_comments(java_path.read_text())
    hits = re.findall(r'0x[0-9A-Fa-f]{8}\b', clean)
    if hits:
        return [f"[no-hex] {rel(java_path)}: {len(hits)} ARGB/32-bit hex literal(s) ({', '.join(hits[:5])})"]
    return []


def collect_referenced_textures(assets_root: Path = ASSETS, java_root: Path = ROOT / "src/main/java") -> set[Path]:
    refs: set[Path] = set()
    for p in list((assets_root / "models").rglob("*.json")):
        data = json.loads(p.read_text())
        for val in data.get("textures", {}).values():
            if isinstance(val, str) and not val.startswith("#"):
                resolved = _ref_to_path(val, "textures", assets_root)
                if resolved:
                    refs.add(resolved)
    for p in (assets_root / "particles").glob("*.json"):
        data = json.loads(p.read_text())
        for val in data.get("textures", []):
            resolved = _ref_to_path(val, "textures/particle", assets_root)
            if resolved:
                refs.add(resolved)
    for jp in java_root.rglob("*.java"):
        text = jp.read_text()
        for m in re.finditer(r'"(block/[a-z0-9_/]+|item/[a-z0-9_/]+|rig/[a-z0-9_/]+|textures/[a-z0-9_/]+)"', text):
            sub = m.group(1)
            if sub.endswith("/"):
                continue
            if not sub.startswith("textures/"):
                sub = "textures/" + sub
            if not sub.endswith(".png"):
                sub += ".png"
            refs.add(assets_root / sub)
        for m in re.finditer(r'RigRenderer\("([a-z0-9_]+)"\)', text):
            refs.add(assets_root / "textures/rig" / f"{m.group(1)}.png")
    return refs


def _ref_to_path(ref: str, prefix: str, assets_root: Path) -> Path | None:
    if ":" in ref:
        ns, sub = ref.split(":", 1)
        if ns != "immersive_brewing":
            return None
    else:
        sub = ref
    return assets_root / prefix / f"{sub}.png"


def check_particle_json(path: Path, assets_root: Path = ASSETS) -> list[str]:
    findings: list[str] = []
    data = json.loads(path.read_text())
    for tex in data.get("textures", []):
        p = _ref_to_path(tex, "textures/particle", assets_root)
        if p is not None and not p.is_file():
            findings.append(f"[texture-ref] {rel(path)}: missing particle sprite {rel(p)}")
    return findings


def rel(p: Path) -> str:
    try:
        return p.relative_to(ROOT).as_posix()
    except ValueError:
        return p.as_posix()


def run_lint(only_authored: bool = False) -> list[str]:
    findings: list[str] = []
    try:
        manifest = art_ownership.load_manifest(MANIFEST_PATH, root=ROOT)
    except art_ownership.OwnershipError as exc:
        findings.append(f"[manifest] {exc}")
        manifest = {}

    if only_authored:
        authored_rigs: set[str] = set()
        authored_models: set[str] = set()
        authored_tex_paths: list[Path] = []
        for t in manifest.get("textures", []):
            p = ROOT / t
            if not p.is_file():
                findings.append(f"[missing] {t}")
            else:
                findings.extend(check_texture_palette(p))
                authored_tex_paths.append(p)
        for m in manifest.get("models", []):
            p = ROOT / m
            authored_models.add(p.name)
            if not p.is_file():
                findings.append(f"[missing] {m}")
            else:
                findings.extend(check_block_model(p))
        for r in manifest.get("rigs", []):
            p = ROOT / r
            if p.name.endswith(".geo.json"):
                authored_rigs.add(p.name[:-len(".geo.json")])
            if not p.is_file():
                findings.append(f"[missing] {r}")
            else:
                findings.extend(check_geo_model(p))
        for a in manifest.get("animations", []):
            p = ROOT / a
            if not p.is_file():
                findings.append(f"[missing] {a}")
        for pj in manifest.get("particles", []):
            p = ROOT / pj
            if not p.is_file():
                findings.append(f"[missing] {pj}")
            else:
                findings.extend(check_particle_json(p))
        for jf in manifest.get("java", []):
            p = ROOT / jf
            if not p.is_file():
                findings.append(f"[missing] {jf}")
            else:
                findings.extend(check_no_hex_literals(p))
        for prot in manifest.get("protected", []):
            if not (ROOT / prot).is_file():
                findings.append(f"[missing] {prot}")
        # Cross-file checks also apply in authored mode for applicable assets (§5.3 item 5).
        if "alembic.json" in authored_models or "alembic_glass.json" in authored_models:
            findings.extend(check_alembic_combined_budget(ASSETS / "models/block"))
        if authored_rigs:
            findings.extend(check_rig_contracts(only_rigs=authored_rigs))
        refs = collect_referenced_textures()
        for p in authored_tex_paths:
            if p.parent.name in ("block", "item", "rig") and p not in refs and not p.stem.startswith("fx_") and not p.stem.startswith("motif_"):
                findings.append(f"[orphan-texture] {rel(p)} is not referenced by models, particles, or Java")
        return findings

    # Full repo lint
    for sub in ("block", "item", "rig", "particle"):
        d = ASSETS / "textures" / sub
        if d.is_dir():
            for p in sorted(d.rglob("*.png")):
                findings.extend(check_texture_palette(p))
    for p in sorted((ASSETS / "models/block").glob("*.json")):
        findings.extend(check_block_model(p))
    findings.extend(check_alembic_combined_budget(ASSETS / "models/block"))
    for p in sorted((ASSETS / "geo").glob("*.geo.json")):
        findings.extend(check_geo_model(p))
    findings.extend(check_rig_contracts())
    if (ASSETS / "particles").is_dir():
        for p in sorted((ASSETS / "particles").glob("*.json")):
            findings.extend(check_particle_json(p))
    refs = collect_referenced_textures()
    for sub in ("block", "item", "rig"):
        d = ASSETS / "textures" / sub
        if d.is_dir():
            for p in sorted(d.glob("*.png")):
                if p not in refs and not p.stem.startswith("fx_") and not p.stem.startswith("motif_"):
                    findings.append(f"[orphan-texture] {rel(p)} is not referenced by models, particles, or Java")
    for p in sorted(RENDER_DIR.glob("*.java")):
        findings.extend(check_no_hex_literals(p))
    return findings


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--only-authored", action="store_true", help="lint only assets listed in art/authored_manifest.json")
    parser.add_argument("--report-only", action="store_true", help="print all findings and exit 0")
    args = parser.parse_args()
    findings = run_lint(only_authored=args.only_authored)
    mode = "authored-only" if args.only_authored else "full"
    print(f"lint_art ({mode}): {len(findings)} finding(s)")
    for item in findings:
        print(" ", item)
    if findings and not args.report_only:
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
