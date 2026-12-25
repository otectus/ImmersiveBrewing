# Art and audio sources

All visual and audio assets in Immersive Brewing are original works generated or authored from Python source scripts in
this directory (nothing is copied, traced, or sampled from Minecraft or any third-party asset pack) under GPL-3.0
(see `../LICENSE`).

## Ownership & Manifest (`art/authored_manifest.json`)

`tools/art_ownership.py` enforces strict disjointness between authored assets and legacy procedural outputs **before any
write** and rejects missing files, out-of-root paths, duplicates, or manifest overlaps.

- **Authored textures & sheets (`art/authored_manifest.json`):**
  - Station sheets (128×64) and shared fittings: `station_kettle.png`, `station_alembic.png`, `station_mortar.png`, `station_rack.png`, `apparatus_common.png`, `ember_bed.png`, `brew_surface.png`, `brew_foam.png`, `brew_sediment.png`, `brew_shimmer.png`, `brew_streaks.png`, `brew_whorls.png`, `brew_motes.png`, `brew_bubbles.png`, `brew_glints.png`, and palette-aligned block materials.
  - Authored 16×16 item sprites (8 items): `wooden_brewing_paddle.png`, `iron_brewing_paddle.png`, `prepared_reagent_kit.png`, `recovery_batch.png`, `batch_carrier.png`, `batch_carrier_strapped.png`, `brewers_notebook.png`, `spent_alchemical_salt.png`.
  - Particle/FX sprites (`fx_*.png`) and particle descriptors (`particles/*.json`).
- **Authored models, GeckoLib rigs & animations:**
  - Block models: `brewers_kettle.json`, `brewers_kettle_lit.json`, `alembic.json`, `alembic_glass.json`, `apothecary_mortar.json`, `apothecary_mortar_item.json`, `apothecary_rack.json`.
  - GeckoLib rigs + paired animations (inferred sibling `.animation.json` tracked automatically by `tools/art_ownership.py`): `kettle_apparatus`, `alembic_apparatus`, `mortar_station`, `mortar_tools`, `apothecary_rack`.
  - Java renderer & presentation files checked for zero raw hex literals (`BrewingPalette` tokens only): `BrewingPalette.java`, `KettleRenderer.java`, `AlembicRenderer.java`, `MortarRenderer.java`, `ApothecaryRackRenderer.java`, `ApparatusBits.java`, `RenderBits.java`.
- **Protected file:** `src/main/resources/logo.png` is tracked under `protected` in `art/authored_manifest.json` so neither procedural generators nor author scripts overwrite it.
- **Procedural generator outputs (non-authored):**
  - `art/brewing_art.py` owns the 16×16 GUI preparation tiles (`textures/gui/preparation/0_0.png`–`4_3.png`), signature motifs (`textures/gui/signatures/0.png`–`10.png`), slot-role icons, and shared neutral/shadow helper textures not listed in `art/authored_manifest.json`.
  - `art/brewing_poses.py` owns the 28 playerAnimator upper-body clips (`player_animation/*.json`).
  - `art/brewing_audio.py` owns all 28 Ogg Vorbis sound variants across 20 sound events (including `kettle.settle` and `mortar.scrape`), `sounds.json`, and `art/brewing_audio.lock.json`.

| File / Tool | Produces / Verifies | Rebuild | Check |
| --- | --- | --- | --- |
| `author_kettle.py`, `author_alembic.py`, `author_mortar.py`, `author_rack.py`, `author_items.py` | Authored station sheets, block models, GeckoLib rigs/animations, and 8 item sprites | `python3 art/author_<name>.py --write` | `python3 art/author_<name>.py --check` |
| `brewing_art.py` / `tools/generate_textures.py` | Procedural GUI and non-authored textures + project icon exports | `python3 tools/generate_textures.py --write` | `python3 tools/generate_textures.py --check` |
| `brewing_poses.py` / `tools/generate_rigs.py` | playerAnimator body clips (legacy station rig outputs retired) | `python3 tools/generate_rigs.py --write` | `python3 tools/generate_rigs.py --check` |
| `brewing_audio.py` / `tools/generate_sounds.py` | Synthesized Ogg Vorbis sounds (`28` files / `20` events, incl. `kettle.settle` & `mortar.scrape`) + `sounds.json` + lockfile | `python3 tools/generate_sounds.py --write` | `python3 tools/generate_sounds.py --check` |
| `tools/art_ownership.py` & `tools/verify_brewing_assets.py` | Disjoint ownership, isolated author reproduction, and all generator `--check` gates | — | `python3 tools/verify_brewing_assets.py` |
| `tools/lint_art.py` | Strict palette, UV density (`<= 0.05`), minimum size, element/bone budgets, rig contracts, orphan & renderer `no-hex` checks (`0` findings gated in full mode) | — | `python3 tools/lint_art.py` |

All generators and author scripts are deterministic and never write on import or no-argument invocation. Textures require
Pillow; sounds require NumPy and `ffmpeg` with `libvorbis` (fixed encoder settings in `tools/generate_sounds.py` for
bit-exact output). `tools/check_release.py --jar <jar>` runs full lint and verifies exact byte parity between tracked
resources and packaged JAR entries.

## Project Listing Icons

The shipped mod-list `logo.png` is a nearest-neighbor enlargement of `project-icon-32.png`, so it uses the same flask
emblem as the project listing. The two independent project-icon masters remain the source for their own exports:

- `../project-icon-64.png` (64×64 master, 32-color quantized, prompt in [`project-icon-prompt.txt`](project-icon-prompt.txt)) → `../project-icon-128.png` (128×128) and `../project-icon.png` (512×512).
- `../project-icon-32.png` (32×32 master, ≤16 colors, prompt in [`project-icon-32-prompt.txt`](project-icon-32-prompt.txt)) → `../project-icon-32-512.png` (512×512).

Rebuild enlarged exports with `python3 tools/generate_textures.py --project-icon --write` and verify with
`python3 tools/generate_textures.py --project-icon --check`. All resizes use `Image.Resampling.NEAREST`.
