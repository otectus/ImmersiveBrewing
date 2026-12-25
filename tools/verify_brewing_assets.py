#!/usr/bin/env python3
"""Check-only verification suite for Immersive Brewing art, generators, ownership, and isolated reproduction.

Invoked by Gradle's verifyBrewingAssets task and CI. Never writes to the repository source tree.
"""
from __future__ import annotations

import hashlib
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "tools"))
sys.path.insert(0, str(ROOT / "art"))

import art_ownership  # noqa: E402
import brewing_art  # noqa: E402
import brewing_poses  # noqa: E402
import brewing_rigs  # noqa: E402

AUTHOR_SCRIPTS = (
    "art/author_common.py",
    "art/author_kettle.py",
    "art/author_alembic.py",
    "art/author_mortar.py",
    "art/author_rack.py",
    "art/author_items.py",
)

GENERATOR_CHECKS = (
    ["tools/generate_data.py", "--check"],
    ["tools/generate_textures.py", "--check"],
    ["tools/generate_textures.py", "--project-icon", "--check"],
    ["tools/generate_rigs.py", "--check"],
    ["tools/generate_sounds.py", "--check"],
    ["tools/generate_book.py", "--check"],
    ["tools/generate_ponder.py", "--check"],
)


def _run(cmd: list[str]) -> str | None:
    proc = subprocess.run([sys.executable, *cmd], cwd=ROOT, capture_output=True, text=True)
    if proc.returncode != 0:
        detail = (proc.stdout + "\n" + proc.stderr).strip()
        return f"{' '.join(cmd)} failed (exit {proc.returncode}):\n{detail}"
    return None


def _hash_tree(root: Path) -> dict[str, str]:
    digests: dict[str, str] = {}
    for p in sorted(root.rglob("*")):
        if p.is_file():
            digests[p.relative_to(root).as_posix()] = hashlib.sha256(p.read_bytes()).hexdigest()
    return digests


def check_ownership_disjoint() -> list[str]:
    problems: list[str] = []
    try:
        art_ownership.load_manifest(root=ROOT)
    except art_ownership.OwnershipError as exc:
        return [f"manifest invalid: {exc}"]

    # Verify texture generator outputs are strictly disjoint from authored + protected manifest entries.
    try:
        art_ownership.assert_no_overlap(
            (f"src/main/resources/{rel}" for rel in brewing_art.textures()),
            generator_name="tools/generate_textures.py",
            root=ROOT,
        )
    except art_ownership.OwnershipError as exc:
        problems.append(str(exc))

    # Verify rig/pose generator outputs are strictly disjoint from authored + protected manifest entries.
    rig_outputs = []
    for name in brewing_rigs.RIGS:
        rig_outputs.append(f"src/main/resources/assets/immersive_brewing/geo/{name}.geo.json")
        rig_outputs.append(f"src/main/resources/assets/immersive_brewing/animations/{name}.animation.json")
        rig_outputs.append(f"src/main/resources/assets/immersive_brewing/textures/rig/{name}.png")
    for name in brewing_poses.all_clips():
        rig_outputs.append(f"src/main/resources/assets/immersive_brewing/player_animation/{name}.json")
    try:
        art_ownership.assert_no_overlap(
            rig_outputs,
            generator_name="tools/generate_rigs.py",
            root=ROOT,
        )
    except art_ownership.OwnershipError as exc:
        problems.append(str(exc))
    return problems


def check_author_reproduction() -> list[str]:
    """Run every author script twice into fresh temporary roots and verify deterministic hashes + --check."""
    problems: list[str] = []
    for script in AUTHOR_SCRIPTS:
        err = _run([script, "--check"])
        if err:
            problems.append(err)
            continue
        with tempfile.TemporaryDirectory() as td1, tempfile.TemporaryDirectory() as td2:
            for td in (td1, td2):
                err = _run([script, "--write", "--out", td])
                if err:
                    problems.append(err)
                    break
                err = _run([script, "--check", "--out", td])
                if err:
                    problems.append(err)
                    break
            else:
                h1 = _hash_tree(Path(td1))
                h2 = _hash_tree(Path(td2))
                if not h1:
                    problems.append(f"{script}: produced no outputs in isolated temp root")
                elif h1 != h2:
                    problems.append(f"{script}: non-deterministic outputs across two isolated writes")
    return problems


def main() -> int:
    problems = check_ownership_disjoint()
    for cmd in GENERATOR_CHECKS:
        err = _run(cmd)
        if err:
            problems.append(err)
    problems.extend(check_author_reproduction())
    if problems:
        print(f"verify_brewing_assets FAILED: {len(problems)} problem(s)", file=sys.stderr)
        for p in problems:
            print(f"  {p}", file=sys.stderr)
        return 1
    print(
        f"verify_brewing_assets OK: ownership disjoint, {len(GENERATOR_CHECKS)} generators checked, "
        f"{len(AUTHOR_SCRIPTS)} author scripts reproduced deterministically"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
