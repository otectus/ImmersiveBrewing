import json
import sys
import tempfile
import unittest
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent.parent
sys.path.insert(0, str(ROOT / "tools"))
import lint_art  # noqa: E402


class LintArtTests(unittest.TestCase):
    def test_authored_manifest_clean(self):
        findings = lint_art.run_lint(only_authored=True)
        self.assertEqual(findings, [], f"Authored assets failed lint: {findings}")

    def test_full_repo_lint_clean(self):
        findings = lint_art.run_lint(only_authored=False)
        self.assertEqual(findings, [], f"Full repo lint failed: {findings}")

    def test_missing_explicit_uv_rejected(self):
        with tempfile.TemporaryDirectory() as td:
            assets = Path(td)
            tex = assets / "textures/block/station_test.png"
            tex.parent.mkdir(parents=True)
            Image.new("RGBA", (64, 64), (0x5A, 0x2A, 0x22, 0xFF)).save(tex)
            no_uv_model = assets / "no_uv.json"
            no_uv_model.write_text(json.dumps({
                "textures": {"s": "immersive_brewing:block/station_test"},
                "elements": [
                    {"name": "body", "from": [0, 0, 0], "to": [4, 4, 4], "faces": {"north": {"texture": "#s"}}}
                ],
            }))
            findings = lint_art.check_block_model(no_uv_model, assets)
            self.assertTrue(any("[uv-missing]" in f for f in findings), findings)

    def test_retired_rig_texture_rejected(self):
        with tempfile.TemporaryDirectory() as td:
            p = Path(td) / "textures/rig/legacy.png"
            p.parent.mkdir(parents=True)
            Image.new("RGBA", (4, 4), (0x5A, 0x2A, 0x22, 0xFF)).save(p)
            findings = lint_art.check_texture_palette(p)
            self.assertTrue(any("retired textures/rig/" in f for f in findings), findings)

    def test_check_release_catches_stripped_or_mutated_jar_resource(self):
        import zipfile
        import check_release
        resources = ROOT / "src/main/resources"
        with tempfile.TemporaryDirectory() as td:
            # Build a minimal zip containing all expected resources, then omit one texture and mutate one animation.
            stripped = Path(td) / "stripped.jar"
            with zipfile.ZipFile(stripped, "w") as zf:
                for p in sorted(resources.rglob("*")):
                    if not p.is_file():
                        continue
                    rel = p.relative_to(resources).as_posix()
                    if rel == "assets/immersive_brewing/textures/block/station_mortar.png":
                        continue
                    data = p.read_bytes()
                    if rel == "assets/immersive_brewing/animations/apothecary_rack.animation.json":
                        data = b"{}\n"
                    zf.writestr(rel, data)
            failures = check_release.Failures()
            with zipfile.ZipFile(stripped) as zf:
                check_release.check_presentation(zf, set(zf.namelist()), failures)
            self.assertTrue(any("station_mortar.png" in m for m in failures.messages), failures.messages)
            self.assertTrue(any("apothecary_rack.animation.json" in m for m in failures.messages), failures.messages)

    def test_palette_rejects_off_ramp_pixel(self):
        with tempfile.TemporaryDirectory() as td:
            p = Path(td) / "bad.png"
            im = Image.new("RGBA", (4, 4), (0x12, 0x34, 0x56, 0xFF))
            im.save(p)
            findings = lint_art.check_texture_palette(p)
            self.assertTrue(any("[palette]" in f for f in findings))

    def test_tintable_sprite_requires_greyscale(self):
        with tempfile.TemporaryDirectory() as td:
            p = Path(td) / "steam_0.png"
            im = Image.new("RGBA", (4, 4), (200, 190, 180, 255))
            im.save(p)
            findings = lint_art.check_texture_palette(p)
            self.assertTrue(any("non-greyscale" in f for f in findings))

    def test_uv_density_and_m3_check(self):
        with tempfile.TemporaryDirectory() as td:
            assets = Path(td)
            tex = assets / "textures/block/station_test.png"
            tex.parent.mkdir(parents=True)
            Image.new("RGBA", (64, 64), (0x5A, 0x2A, 0x22, 0xFF)).save(tex)

            bad_model = assets / "bad.json"
            bad_model.write_text(json.dumps({
                "textures": {"s": "immersive_brewing:block/station_test"},
                "elements": [
                    {"name": "frame", "from": [0, 0, 0], "to": [4, 0.5, 4], "faces": {"north": {"texture": "#s", "uv": [0, 0, 4, 4]}}}
                ],
            }))
            findings = lint_art.check_block_model(bad_model, assets)
            self.assertTrue(any("[m3-min-size]" in f for f in findings))
            self.assertTrue(any("[uv-density]" in f for f in findings))

            good_model = assets / "good.json"
            good_model.write_text(json.dumps({
                "textures": {"s": "immersive_brewing:block/station_test"},
                "elements": [
                    {"name": "paper_leaf", "from": [0, 0, 0], "to": [4, 2, 0.5], "faces": {"north": {"texture": "#s", "uv": [0, 0, 1, 0.5]}}}
                ],
            }))
            self.assertEqual(lint_art.check_block_model(good_model, assets), [])

    def test_no_hex_literals_ignores_comments(self):
        with tempfile.TemporaryDirectory() as td:
            jp = Path(td) / "Renderer.java"
            jp.write_text("// 0xFF112233\nclass Renderer { int a = 1; }\n")
            self.assertEqual(lint_art.check_no_hex_literals(jp), [])
            jp.write_text("class Renderer { int a = 0xFF112233; }\n")
            self.assertTrue(lint_art.check_no_hex_literals(jp))


if __name__ == "__main__":
    unittest.main()
