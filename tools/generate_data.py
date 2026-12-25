#!/usr/bin/env python3
"""Deterministic NeoForge 1.21.1 data & compat-ownership generator/checker for Immersive Brewing 1.5.0.

Preserves NeoForge 1.21.1 singular datapack directories (`recipe/`, `loot_table/`, `advancement/`, `tags/item/`,
`tags/block/`), 1.21 Tricky Trials potion families (`breeze_rod`, `cobweb`, `slime_block`, `stone`), `c:*` tags, and
`neoforge:conditions` (`neoforge:mod_loaded`), while deterministically maintaining `presentation_assets.json` and
`src/main/resources/immersive_brewing-compat.json` (1,412 entries across 37 integrations with NeoForge SHA-256 digests).
"""
from __future__ import annotations

import argparse
import hashlib
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "src/main/resources"
ASSETS = RES / "assets/immersive_brewing"
DATA = RES / "data/immersive_brewing"
MOD = "immersive_brewing"

KNOWN_MODS = [
    "apothecary", "morepotions", "potionsmaster", "rpg_potions",
    "apotheosis", "alexsmobs", "alexscaves", "irons_spellbooks",
    "brewing_notes", "floral_tonics_and_tinctures",
    "ars_nouveau",
    "autumnity", "upgrade_aquatic", "atmospheric", "buzzier_bees", "caverns_and_chasms",
    "the_bumblezone", "netherdepthsupgrade", "l2complements", "mythicupgrades",
    "undergarden", "eidolon", "forbidden_arcanus", "malum",
    "sizeshiftingpotions", "cyclic", "enigmaticlegacy", "davespotioneering",
    "miners_delight", "deeperdarker", "illagerinvasion", "rottencreatures",
    "mowziesmobs", "parcool", "iceandfire", "gulliver", "shulespotions",
]


def _extract_required_mods(conditions) -> list[str]:
    mods: list[str] = []
    for cond in conditions or []:
        if not isinstance(cond, dict):
            continue
        ctype = cond.get("type")
        if ctype == "neoforge:mod_loaded" and isinstance(cond.get("modid"), str):
            mid = cond["modid"].strip().lower()
            if mid and mid not in mods:
                mods.append(mid)
        elif ctype in ("neoforge:and", "neoforge:or"):
            for sub in _extract_required_mods(cond.get("values", [])):
                if sub not in mods:
                    mods.append(sub)
    return mods


def presentation_assets_model() -> dict:
    presentation = [
        "apparatus_common", "station_kettle", "station_alembic", "station_mortar", "station_rack",
        "ember_bed", "brew_still", "brew_flow", "fx_shadow",
        "apparatus_ceramic", "apparatus_paper", "apparatus_neutral", "apparatus_steel", "apparatus_wood",
        "mortar_stone", "mortar_pestle", "alembic_glass",
    ] + ["fx_" + n for n in ("bubble", "ripple", "foam", "flame", "shard", "flake", "spark")]
    return {
        "textures": {name: f"{MOD}:block/{name}" for name in presentation},
        "elements": [{"from": [0, 0, 0], "to": [16, 16, 0], "faces": {"north": {"texture": "#" + name}}} for name in presentation],
    }


def validate_neoforge_datapack() -> list[str]:
    problems: list[str] = []
    for plural in ("recipes", "loot_tables", "advancements", "tags/items", "tags/blocks"):
        if (DATA / plural).exists():
            problems.append(f"plural 1.20.1 folder exists on NeoForge 1.21.1: data/{MOD}/{plural}")
    for path in sorted(DATA.rglob("*.json")):
        text = path.read_text(encoding="utf-8")
        if '"forge:mod_loaded"' in text or '"forge:and"' in text or '"forge:or"' in text:
            problems.append(f"{path.relative_to(ROOT)}: contains Forge condition type instead of neoforge:*")
    for model_path in sorted((ASSETS / "models").rglob("*.json")):
        if '"forge_data"' in model_path.read_text(encoding="utf-8"):
            problems.append(f"{model_path.relative_to(ROOT)}: contains 'forge_data' (must use 'neoforge_data' on NeoForge 1.21.1)")
    return problems


def compat_ownership_manifest() -> dict:
    entries: dict[str, dict[str, dict]] = {
        "recipes": {},
        "reagent_profiles": {},
        "effect_policies": {},
        "brew_profiles": {},
        "workshop_profiles": {},
        "reaction_families": {},
    }
    for path in sorted(DATA.rglob("*.json")):
        rel = path.relative_to(DATA).as_posix()
        if "/compat/" not in f"/{rel}":
            continue
        raw_bytes = path.read_bytes()
        obj = json.loads(raw_bytes.decode("utf-8"))
        if rel.startswith("recipe/"):
            kind = "recipes"
            res_path = rel[len("recipe/"):-len(".json")]
        elif rel.startswith(f"{MOD}/reagent_profiles/"):
            kind = "reagent_profiles"
            res_path = rel[len(f"{MOD}/reagent_profiles/"):-len(".json")]
        elif rel.startswith(f"{MOD}/effect_policies/"):
            kind = "effect_policies"
            res_path = rel[len(f"{MOD}/effect_policies/"):-len(".json")]
        elif rel.startswith(f"{MOD}/brew_profiles/"):
            kind = "brew_profiles"
            res_path = rel[len(f"{MOD}/brew_profiles/"):-len(".json")]
        elif rel.startswith(f"{MOD}/workshop_profiles/"):
            kind = "workshop_profiles"
            res_path = rel[len(f"{MOD}/workshop_profiles/"):-len(".json")]
        elif rel.startswith(f"{MOD}/reaction_families/"):
            kind = "reaction_families"
            res_path = rel[len(f"{MOD}/reaction_families/"):-len(".json")]
        else:
            raise RuntimeError(f"Unexpected compat path: {rel}")
        if not res_path.startswith("compat/"):
            raise RuntimeError(f"Expected compat/ prefix, got {res_path}")
        rest = res_path[len("compat/"):]
        owner = rest.split("/", 1)[0]
        conds = obj.get("neoforge:conditions") or obj.get("conditions") or []
        required = _extract_required_mods(conds)
        if not required:
            required = [owner]
        elif owner not in required:
            required = [owner] + required
        sha = hashlib.sha256(raw_bytes).hexdigest()
        rec = {"owner": owner, "required_mods": required, "sha256": sha}
        if kind == "recipes":
            rec["recipe_type"] = obj["type"]
        entries[kind][f"{MOD}:{res_path}"] = rec
    return {
        "schema_version": 1,
        "known_mods": KNOWN_MODS,
        "entries": entries,
    }


def render(obj: dict) -> str:
    return json.dumps(obj, indent=2) + "\n"


def main() -> int:
    parser = argparse.ArgumentParser()
    group = parser.add_mutually_exclusive_group()
    group.add_argument("--write", action="store_true")
    group.add_argument("--check", action="store_true")
    args = parser.parse_args()

    problems = validate_neoforge_datapack()
    if problems:
        for p in problems:
            print(f"ERROR: {p}", file=sys.stderr)
        return 1

    generated = {
        ASSETS / "models/block/presentation_assets.json": presentation_assets_model(),
        RES / "immersive_brewing-compat.json": compat_ownership_manifest(),
    }
    differing = []
    for path, obj in generated.items():
        text = render(obj)
        if args.write:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text, encoding="utf-8")
        elif not path.exists() or path.read_text(encoding="utf-8") != text:
            differing.append(path.relative_to(ROOT))
    manifest = generated[RES / "immersive_brewing-compat.json"]
    total = sum(len(v) for v in manifest["entries"].values())
    if total != 1412 or len(manifest["known_mods"]) != 37:
        print(f"ERROR: expected 1412 compat entries across 37 mods, got {total} across {len(manifest['known_mods'])}", file=sys.stderr)
        return 1
    if args.write:
        print(f"wrote {len(generated)} files ({total} NeoForge compat entries tracked across {len(manifest['known_mods'])} mods)")
        return 0
    for p in differing:
        print(f"differs {p}")
    print(f"{len(generated) - len(differing)}/{len(generated)} generated files up to date ({total} compat entries)")
    return 1 if differing else 0


if __name__ == "__main__":
    sys.exit(main())
