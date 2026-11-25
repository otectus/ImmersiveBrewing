# Asset manifest (1.3.0 presentation libraries)

Every asset authored for the Diegesis, GeckoLib, playerAnimator, Patchouli and Ponder integration (ADR-6's 1.3.0 update
and ADR-7 in `docs/ARCHITECTURE.md`). All of it is generated from code in this repository and is part of the same
GPL-3.0 work; nothing is copied from the libraries or other mods. Generated files are never edited by hand: change the
source and regenerate. Paths below are relative to `src/main/resources/assets/immersive_brewing/` unless they start with
`data/`. Resource packs may override any of them (`docs/DATAPACKS.md`, *Presentation assets*).

| Generator | Source | Writes | Check |
| --- | --- | --- | --- |
| `tools/generate_rigs.py` | `art/brewing_rigs.py`, `art/brewing_poses.py` | `geo/`, `animations/`, `textures/rig/`, `player_animation/` | `python3 tools/generate_rigs.py --check` (also validates bone and clip names, keyframe times and that no body clip keys the legs, root or movement) |
| `tools/generate_book.py` | `tools/notebook/outline.py` (structure, English), `tools/notebook/{es_es,pt_br,ru_ru,zh_cn}.py` | `data/immersive_brewing/patchouli_books/brewers_notebook/book.json`, `patchouli_books/brewers_notebook/en_us/`, the book, lesson and Ponder keys of `lang/*.json` | `python3 tools/generate_book.py --check` (links, `$(k:…)` key names, recipes, lesson captions used by the storyboards, placeholders and formatting codes per locale) |
| `tools/generate_ponder.py` | the script itself (block layouts) | `ponder/*.nbt` | `python3 tools/generate_ponder.py --check` (reads each structure back) |
| by hand | — | `diegesis/stations/*.json` | `StationSceneOptionsTest`, `LibraryIntegrationGameTests.authoredScenesParseWithBrewingsInvariants` |

## Diegesis station scenes

| File | Station id | Notes |
| --- | --- | --- |
| `diegesis/stations/brewers_kettle.json` | `immersive_brewing:brewers_kettle` | Over the rim from the front; inspect glance into the vessel |
| `diegesis/stations/apothecary_mortar.json` | `immersive_brewing:apothecary_mortar` | Into the bowl; inspect glance at the bowl's floor |
| `diegesis/stations/alembic.json` | `immersive_brewing:alembic` | The still, valves and receiver; inspect glance at the diverter |
| `diegesis/stations/apothecary_rack.json` | `immersive_brewing:apothecary_rack` | The six positions and the cradle |

Authored defaults in station pixels; each view replaces the shots with the obstruction-aware fit and lays Brewing's
invariants over the rest (`workshop/StationSceneOptions`). A complete replacement scene goes in `diegesis/scenes/`.

## GeckoLib rigs

Each rig is `geo/<rig>.geo.json`, `animations/<rig>.animation.json` and `textures/rig/<rig>.png`, authored in the
renderer's own station-pixel frame (north-facing; Bedrock x is mirrored on export). Bone and clip names are the
contract with `client/presentation/geo/BrewingRigs`.

| Rig | Bones | Clips (sampled at phases chosen by synced state) |
| --- | --- | --- |
| `kettle_apparatus` | `root`, `burner_knob`, `carriage`, `nozzle_valve`, `lid`, `page` | `burner_click` (the dial's detent), `spout_open` (carriage and valve), `lid_lift`, `page_turn` (the recipe leaf) |
| `mortar_tools` | `root`, `pestle`, `scraper`, `blade` | `pestle_press`, `scraper_flex` |
| `mortar_station` | `root`, `cup`, `cover` | `cup_set` (the dose cup settling), `cover_tie` (the linen over a sealed bowl) |
| `alembic_apparatus` | `root`, `clamp`, `fitting`, `fitting_pointer`, `burner_knob`, `handwheel`, `diverter`, `drip` | `clamp_close`, `fitting_swap`, `diverter_swing`, `receiver_seat` (the diverter settling on the receiver), `drip_pulse` |
| `apothecary_rack` | `root`, `tag_0` … `tag_5`, `latch` | `tag_swing_0` … `tag_swing_5`, `latch_close` (the carrier cradle's catch) |

Liquids, materials, bottles, doses, kits and items are not rigged: they keep their procedural and `ItemStack`
rendering.

## playerAnimator body clips

`player_animation/<clip>.json` and `player_animation/<clip>_reduced.json` (28 clips, 56 files, emote format), keyed by
`immersive_brewing:<clip>`, played on the layer `immersive_brewing:work` (priority 1100). Arms, torso and head only;
legs, body root and movement are never keyed.

| Group | Held (looping while the lease lasts) | One-shot (from an accepted effect naming the player) |
| --- | --- | --- |
| Kettle | `kettle_ready`, `kettle_stir`, `kettle_stir_deep` | `paddle_take`, `burner_turn`, `dose_tip`, `pour_bottle`, `fill_take`, `seal_close`, `unseal_open` |
| Mortar | `mortar_ready`, `mortar_grind`, `mortar_scrape` | `mortar_press`, `mortar_collect` |
| Alembic | `alembic_ready` | `alembic_burner`, `alembic_valve`, `alembic_clamp`, `alembic_fitting`, `alembic_diverter`, `alembic_charge` |
| Rack | — | `rack_place`, `rack_collect`, `rack_group`, `rack_pack` |
| Shared | `carry_hold` (a carried bottle or cup) | `station_place` (an item put where it belongs) |

## Patchouli book

`data/immersive_brewing/patchouli_books/brewers_notebook/book.json` (`custom_book_item: immersive_brewing:brewers_notebook`,
`dont_generate_book`, `i18n`, `use_resource_pack`) and `patchouli_books/brewers_notebook/en_us/`: 12 categories, 44
entries and 13 templates. With `i18n`, every text is a lang key, so the one `en_us` tree serves all five locales.

| Category | Entries |
| --- | --- |
| `start` | `welcome`, `first_batch`, `why_prepare`, `notebook` |
| `stations` | `kettle`, `mortar`, `alembic`, `rack` |
| `controls` | `keys`, `keyboard_only`, `camera`, `leaving` |
| `preparation` | `families`, `endpoints`, `kits` |
| `brewing` | `routes`, `heat`, `posture`, `reactions`, `transfers`, `finishing` |
| `alembic` | `purification`, `fractions`, `reclamation` |
| `storage` | `rack`, `carrier`, `labels` |
| `quality` | `score`, `effects`, `lineage` |
| `cooperation` | `parts`, `attendance` |
| `recovery` | `sealing`, `batches`, `blocked`, `troubleshooting` |
| `workspace` | `recipes`, `favorites`, `journal`, `compatibility`, `practice` |
| `world` | `stands`, `automation`, `mods` |

Templates: `keys_card`, `quality_card`, `server_card`, `catalog_card`, `compatibility_card`, `favorites_card`,
`journal_card`, `pinned_card`, `route_card`, `family_card`, `reaction_card` (live cards, `client/guide/*Card`),
`watch` (a lesson's Watch button) and `workspace` (a Workspace button).

Lang keys owned by the generator (476 per locale): `book.immersive_brewing.*`, `lesson.immersive_brewing.*`,
`notebook.immersive_brewing.read.*`, `notebook.immersive_brewing.reference` and `immersive_brewing.ponder.*`. Spanish,
Brazilian Portuguese, Russian and Simplified Chinese are structured translations pending native review.

## Ponder

| Structure (`ponder/<name>.nbt`) | Lessons played on it |
| --- | --- |
| `kettle` | `first_brew`, `choosing_route`, `heat_and_settling`, `reaction_families`, `paddle_posture`, `controlled_transfers`, `container_finishing`, `seal_and_recover`, `optional_integrations`, `access_and_controls` |
| `mortar` | `preparation_materials` |
| `workshop` | `prepared_reagents`, `quality_in_practice` |
| `alembic` | `purification`, `reclamation`, `blocked_output` |
| `rack` | `rack_and_carrier` |
| `cooperation` | `cooperative_brewing` |
| `stands` | `stand_modes` |
| `automation` | `automation` |

Storyboards: `client/compat/ponder/LessonScenes` (one method per lesson). Captions: `immersive_brewing.ponder.<lesson>.header`
and `immersive_brewing.ponder.shared.<lesson>.<n>` (from `PONDER` in `tools/notebook/outline.py`). Topics:
`brewing`, `preparation`, `distillation`, `storage`, `workshop`.

## Licences and notices

`META-INF/licenses/Diegesis-MIT.txt` stays with the MIT-licensed camera hook adapted for the native host (ADR-6). No
library code, texture, model or text is redistributed; the libraries are dependencies resolved by the player's pack.
