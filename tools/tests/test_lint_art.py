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
