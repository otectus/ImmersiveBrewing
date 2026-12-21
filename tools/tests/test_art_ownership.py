"""Regression and mutation tests for tools/art_ownership.py and tools/verify_brewing_assets.py."""
from __future__ import annotations

import json
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent.parent
sys.path.insert(0, str(ROOT / "tools"))
import art_ownership  # noqa: E402
import verify_brewing_assets  # noqa: E402


class ArtOwnershipTests(unittest.TestCase):
    def test_live_manifest_and_generators_are_disjoint(self):
        problems = verify_brewing_assets.check_ownership_disjoint()
        self.assertEqual(problems, [], f"Ownership problems: {problems}")

    def test_missing_manifest_fails(self):
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            with self.assertRaises(art_ownership.OwnershipError):
                art_ownership.load_manifest(root=root)

    def test_out_of_root_path_rejected(self):
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            manifest = root / "art/authored_manifest.json"
            manifest.parent.mkdir(parents=True)
            manifest.write_text(json.dumps({"textures": ["../outside.png"]}))
            with self.assertRaises(art_ownership.OwnershipError):
                art_ownership.load_manifest(manifest, root=root)

    def test_duplicate_entry_rejected(self):
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            manifest = root / "art/authored_manifest.json"
            manifest.parent.mkdir(parents=True)
            manifest.write_text(json.dumps({
                "textures": ["a.png", "./a.png"],
            }))
            with self.assertRaises(art_ownership.OwnershipError):
                art_ownership.load_manifest(manifest, root=root)

            manifest.write_text(json.dumps({
                "textures": ["a.png"],
                "protected": ["a.png"],
            }))
            with self.assertRaises(art_ownership.OwnershipError):
                art_ownership.load_manifest(manifest, root=root)

    def test_overlap_caught_for_direct_inferred_sidecar_and_protected(self):
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            tex = root / "src/main/resources/assets/immersive_brewing/textures/block/ember_bed.png"
            tex.parent.mkdir(parents=True)
            tex.write_bytes(b"png")
            (root / "src/main/resources/assets/immersive_brewing/textures/block/ember_bed.png.mcmeta").write_text("{}")
            manifest = root / "art/authored_manifest.json"
            manifest.parent.mkdir(parents=True)
            manifest.write_text(json.dumps({
                "textures": ["src/main/resources/assets/immersive_brewing/textures/block/ember_bed.png"],
                "rigs": ["src/main/resources/assets/immersive_brewing/geo/mortar_station.geo.json"],
                "protected": ["src/main/resources/logo.png"],
            }))

            # Disjoint output succeeds.
            art_ownership.assert_no_overlap(
                ["src/main/resources/assets/immersive_brewing/textures/block/other.png"],
                generator_name="test",
                manifest_path=manifest,
                root=root,
            )

            # Direct texture collision fails.
            with self.assertRaises(art_ownership.OwnershipError):
                art_ownership.assert_no_overlap(
                    ["src/main/resources/assets/immersive_brewing/textures/block/ember_bed.png"],
                    generator_name="test",
                    manifest_path=manifest,
                    root=root,
                )

            # PNG .mcmeta sidecar collision fails.
            with self.assertRaises(art_ownership.OwnershipError):
                art_ownership.assert_no_overlap(
                    ["src/main/resources/assets/immersive_brewing/textures/block/ember_bed.png.mcmeta"],
                    generator_name="test",
                    manifest_path=manifest,
                    root=root,
                )

            # Inferred animation sibling collision fails.
            with self.assertRaises(art_ownership.OwnershipError):
                art_ownership.assert_no_overlap(
                    ["src/main/resources/assets/immersive_brewing/animations/mortar_station.animation.json"],
                    generator_name="test",
                    manifest_path=manifest,
                    root=root,
                )

            # Protected logo collision fails.
            with self.assertRaises(art_ownership.OwnershipError):
                art_ownership.assert_no_overlap(
                    ["src/main/resources/logo.png"],
                    generator_name="test",
                    manifest_path=manifest,
                    root=root,
                )


if __name__ == "__main__":
    unittest.main()
