# Changelog

## 1.5.0 - 2026-12-25

Major reliability, configurability, presentation, compatibility, and UX update for Minecraft 1.21.1 NeoForge (`21.1.268`, Java 21), bringing full feature parity with Forge `1.5.0`. *(Includes the unreleased `1.4.3` firebox ember-layering fix and `1.4.4` station block-model Z-fighting fixes relative to the `1.4.2` CurseForge release.)*

### Upgrade & Migration (1.4.x → 1.5.0)
- **Back up your world and configs before upgrading:** Back up the world directory and all three config files (`<world>/serverconfig/immersive_brewing-server.toml`, `config/immersive_brewing-common.toml`, `config/immersive_brewing-client.toml`). Rolling back requires restoring that matched pre-upgrade backup set.
- **Strict Protocol 10 (`ModNetwork.VERSION = "10"`):** Client and server must run matching 1.5.0 builds; Protocol 9 ↔ 10 connections are refused at handshake.
- **Backward-compatible persistence:** Existing 1.0–1.4.4 NeoForge worlds, `ModDataComponents` item stacks, active/sealed/recovery jobs, racks, carriers, and Notebook guide data load unchanged. New physical jobs store versioned parameters (`KettleProcess` v3, `MortarProcess` v2, `AlembicProcess` v2, `FinishingProcess` v1) while older payloads keep their original rules and unknown newer schemas stay preserved intact.
- **1.4.x defaults preserved; live vs. snapshot rules:** Every new server, common, and client option defaults to 1.4.x behavior. Live settings (reach, automation, duration/drink bounds, visuals/audio/HUD) apply immediately; job-snapshotted (`J`) settings apply to newly started batches and Practice without mutating active or sealed jobs.

### Bug Fixes & Hardening
- **Fixed Practice Bench ending-action client crash ([GitHub #1](https://github.com/otectus/ImmersiveBrewing/issues/1)) & hardened lifecycle:** Fixed the `NullPointerException` in `PracticeBench.act` (`Cannot read field "revision" because "PracticeBench.active" is null`, originally reproduced on `immersive-brewing-neoforge-1.21.1-1.4.2.jar`) when an ending action (`SEAL`, `CANCEL`, or Mortar `FINISH`) stopped the active practice session before incrementing `revision`. Bound active practice to correlated request IDs, committed sync epochs, dimension, and live station instance/incarnation; added strict byte/schema/count validation before simulation startup (`validatePayload`), cancelled active local drag/press gestures on interruption so mid-gesture aborts can never leak productive apparatus packets to the real station, and added structured non-NBT failure diagnostics.
- **Fixed missing lit Brewer's Kettle block model/texture on NeoForge 1.21.1 ([GitHub #2](https://github.com/otectus/ImmersiveBrewing/issues/2)):** Replaced the legacy Forge `"forge_data"` key with `"neoforge_data"` (`{"block_light": 15}`) on `ember_grate_bed` in `models/block/brewers_kettle_lit.json` (and `art/author_kettle.py`), resolving NeoForge `BlockElement$Deserializer`'s `JsonParseException` that turned lit Kettles into a magenta/black missing-model cube while apparatus overlays rendered on top. Added an automated `tools/check_release.py` gate forbidding `"forge_data"` in NeoForge models.
- **Composable first-person drink-speed mixin (`ItemInHandRendererMixin`):** Replaced `@Redirect` on `ItemStack.getUseDuration(LivingEntity)` in `applyEatTransform` with a composable `@ModifyVariable` (`ordinal = 2`), preventing `@Redirect` collisions with resizing/eat-speed mods (such as Gulliver Unbound).
- **Included `1.4.3` & `1.4.4` visual fixes since published `1.4.2`:** Positioned the Brewer's Kettle ember glow behind the firebox grate (`1.4.3`) and eliminated coplanar face Z-fighting across `alembic`, `apothecary_mortar`, `apothecary_mortar_item`, `apothecary_rack`, `brewers_kettle`, and `brewers_kettle_lit` (`1.4.4`).

### Transactions, Persistence, Storage & Stand Coverage
- **Atomic output placement & exact recovery:** Added `OutputPlacement` and `LedgerValidation` so Kettle finishing, Mortar packaging, and Alembic purification/reclamation verify destination space before committing, preserve pending results on late `no_room` / `output_blocked` obstructions, never drop overflow on the floor, and surface bounded `recoveryReason` + `blockingSlot` diagnostics.
- **Wire safety & strict ownership contexts (Protocol 10):** Added `DisplayStacks` (exact `item + DataComponents` grouping, count-1 icons with VarInt totals, `omittedKinds`/`omittedUnits` past 32 rows, 4 KiB stack shortening), `RequestDefinitionsC2S`, `RackTransferC2S`, and `RackPreviewS2C` over `CustomPacketPayload` + `StreamCodec`. Bound station actions, planner queries, batch actions, and carrier/rack operations to verified menu IDs, focus epochs, station incarnations, and monotonic `stateRevision`s.
- **Apothecary Rack, Batch Carrier & Curios hardening:** Added authoritative preview-before-commit Rack packing/restocking with shelf-specific mismatch diagnostics, live reservation checks, duplicate/nested-carrier guards, 24-bit color split without signed-short corruption, strict `integrations.curios` restart toggle, and safe Curios belt read/write fallbacks when Curios is absent or denies writes.
- **Vanilla Brewing Stand coverage (`COEXIST`, `REPLACE_COVERED`, `DISABLED`):** Rebuilt stand coverage checks (`BrewingStandBlockEntityMixin` + `PotionBrewing` + `CoverageIndex`) against resolved step roles and live brewing queries so only fully covered transformations are blocked in `REPLACE_COVERED`, while uncovered, mixed, generic-container, custom-component, and opt-in `datapack_output` brews stay usable and renamed graded potions keep quality on container-only conversions.
- **Strict sided automation & fluid capabilities:** Enforced per-face item/fluid rules, zero-mutation simulation, live `allowAutomationInputs`/`allowAutomationOutputs`/`allowWaterFluidFilling` re-checks on cached capabilities, and reserved-coolant protection.

### Configuration, Definitions, Compatibility & Non-Potion Kettle Outputs
- **Expanded 109-key configuration & `EffectivePolicy` v1:** Added 18 server tuning/reload keys (`[workshop].*`, `[alembic].*`, `[reagents].rejectInvalidReload`), 1 common toggle (`integrations.curios`), and 9 client layout/visual/audio/practice keys (`display.{planLayout,inspectionMode,liquidMotion,steamDensity,readyGlint,practiceTips,practiceSummarySeconds}`, `sound.{loopVolume,warningVolume}`) on `ModConfigSpec`. Server policy, definitions, and catalog support activate and sync as a single bounded epoch with automatic retry (`sync_retry`/`sync_failed`) and full cleanup on disconnect.
- **Origin-aware built-in compat toggles (`1,412` NeoForge ownership records across `37` modules):** `reagents.enableBuiltInCompat` and `reagents.disabledCompatMods` filter packaged compat definitions and singular `recipe/compat/` files (`neoforge:conditions`) by generated SHA-256 ownership metadata—correctly handling all 7 dual-owner `apothecary` + `irons_spellbooks` files—without touching user datapacks or `#immersive_brewing:carrier_storable` tags. Includes conditional data for `gulliver` and `shulespotions` alongside NeoForge 1.21.1's vanilla Tricky Trials potions (`breeze_rod`, `cobweb`, `slime_block`, `stone`).
- **Opt-in pack-authored non-potion Kettle item outputs (`kettle_outputs` + `immersive_brewing:datapack_output`):** Added `data/<ns>/immersive_brewing/kettle_outputs/<name>.json` paired with `"adapter": "immersive_brewing:datapack_output"` under singular `data/<ns>/recipe/` so modpack authors can configure deterministic ordinary item outputs (`1` item per serving slot, optional pooled `remainder` `1..4` in the byproduct basket, `quality_mode: "neutral"` stackable default or `"metadata_only"`, `DataComponents.CUSTOM_MODEL_DATA`, default-denied privileged/container items and arbitrary components/NBT, zero interference with `REPLACE_COVERED` stand rules).
- **Live tuning in production and Practice:** Wired `WorkshopTuning` across Kettle, Mortar, Alembic, and Practice so pace, heat-band width, settling thresholds/loss, mortar work/penalty, alembic runtime/transition/impurity/yield/reclaim multipliers, and approved assists agree across previews, cues, simulation, and persisted setups.

### Art, Visuals, Effects & Audio
- **Complete authored asset pass & zero-finding full lint:** Authored 128×64 sheets, models, and GeckoLib rigs/animations for the Apothecary's Mortar (`station_mortar.png`) and Apothecary Rack (`station_rack.png`), 8 authored 16×16 item sprites (wooden/iron paddles, prepared reagent kit, recovery batch, batch carrier & strapped variant, notebook, spent alchemical salt), and exact palette alignment across remaining legacy materials. Retired superseded legacy rig sheets (`0` findings in full strict `tools/lint_art.py`).
- **Art ownership & reproducible build verification:** Added `tools/art_ownership.py`, `tools/verify_brewing_assets.py`, Gradle `verifyBrewingAssets` and full `lintArt` gates, and packaged NeoForge JAR byte-parity and `neoforge.mods.toml` verification in `tools/check_release.py`.
- **Unified presentation, particles & foley:** Removed raw hex literals from renderers in favor of `BrewingPalette`, added shader-safe fallbacks, routed all particle paths through `StationParticles.claim` with strict per-station and global budgets, added `kettle.settle` and `mortar.scrape` synthesized Ogg sounds with subtitles across all 5 locales, and unified practice/production audio gain routing with `loopVolume` and `warningVolume` layers.

### UI Ergonomics, Guidance, Practice, JEI & Locales
- **Pure `PlanLayout` & responsive screens:** Extracted `PlanLayout` (`AUTO`, `COMPACT`, `WIDE`) with bottom-first allocation, scrollable settings page on short viewports, `<180×120` resize notice, and zero widget overlap across GUI scales 1–4 and all 5 languages. Rebuilt `AlembicScreen` around single-revision `refreshActions()` with prior outputs shown alongside idle previews and a narrow (`<312 px`) toggleable comparison page masking slots; moved `BatchCarrierScreen` advance state into its label (`Advance: On/Off`) with contrast-checked emblem swatch and narrated slot mismatch counts; added `ApothecaryRackScreen` conflict/destination cues and translucent filter ghosts.
- **Actionable guidance, focus coordination & HUD allocation:** Added two-line `StationSummary`, idle Kettle `PROBLEM` branch, ordered Kettle settling blockers (`rest_heat` → `rest_motion` → `rest_trouble`) with calm-rest seconds, `StationInspection` `AUTO`/`ALWAYS`/`OFF` mode (suppressing built-in panel for `jade`, `theoneprobe`, and `wthit`), 20-tick identical notice coalescing, non-overlapping `Notices > Inspection > Pinned` HUD allocation, and `FocusCoordinatorBridge` camera/HUD coordination with sister mods.
- **Practice UX & JEI convergence:** Added 600-tick pending timeout, disconnect/dimension/epoch/occupation interruption cleanup, deterministic filled-potion distillation samples, `PRACTICE_TIPS` toggle, retry prompt (`practiceSummarySeconds`), and productive quality/cap parity (`PracticeResults`). Coalesced JEI recipe/tag/policy/catalog refreshes with full unload cleanup, replaced deprecated tooltip callbacks with `addRichTooltipCallback`, displayed legal count-1 icons with explicit `×N` badges (plus `Item output (craftsmanship recorded)` labels for `datapack_output` routes), and added cosmetic missing-input previews to `KettleBatchTransfer`.
- **Full 5-language parity (`1,813` keys):** Updated `en_us`, `es_es`, `pt_br`, `ru_ru`, and `zh_cn`, Brewer's Notebook chapters, `README.md`, `MODMAP.md`, `art/README.md`, and all 11 guides under `docs/`.

## 1.4.4 - 2026-12-20

- **Fixed station block model Z-fighting (`alembic`, `apothecary_mortar`, `apothecary_mortar_item`, `apothecary_rack`, `brewers_kettle`, `brewers_kettle_lit`):** Eliminated coplanar overlapping faces across boiler straps/cross-sections, mortar base/bowl walls, apothecary rack rear posts and shelf dividers, and brewer's kettle corner brackets to stop texture flickering (especially under Iris/Oculus shaders).

## 1.4.3

- **Fixed the Brewer's Kettle firebox texture when turning up the heat.** The ember glow now sits behind the grate, so it
  stays visible through the slits as the burner gets hotter.

## 1.4.2

A fix release for the close-up workshop and 1.4.1. No world migration, network protocol change (still `9`) or datapack change
is required; client and server should still run the same build.

- **Part highlight no longer covers the part.** Since 1.4.0 the part under the cursor was marked by a pulsing filled box over
  its whole volume. Under Iris/Oculus shader packs (e.g. Complementary) it was drawn as a solid, opaque block hiding the part,
  and even without shaders it washed over the bottle, tool or liquid. The highlight is back to quiet corner brackets (full
  outlines with `largeMarkers`), and every batch the highlight draws is flushed inside its own render stage.
- **New client option `workshop.partFill` (default `false`):** adds a faint, steady tint inside the outline. It is skipped
  automatically while an Iris/Oculus shader pack is active (detected through Iris's public API; no dependency).
- **Hover volumes match the 1.4.0 models.** The Kettle's burner dial, fuel hatch (low on the firebox front) and the full-width
  lid leaning behind the vessel, and the Alembic's mode fitting on the side of the onion head, are picked and outlined where
  they are drawn. Part ids, server reach and obstruction rules are unchanged.
- **Renamed graded potions keep their quality in a vanilla brewing stand.** A container-only conversion (potion to splash or
  lingering) compared the custom name, which vanilla drops, so an anvil-renamed potion fell to baseline quality.
- **Kettle plan list with finished bottles on the rack:** with quick finishing on, only the routes that can finish those
  bottles in place are listed; the rest wait behind "collect the finished bottles" instead of appearing greyed out with no reason.
- **Rack and batch staging agree on what is one batch** (bottles with unreadable metadata are never grouped with readable ones).
- **Batch Carrier:** the item-handler capability is hidden again while automation inputs and outputs are both disabled, so
  sorters and backpacks do not treat carriers as containers; a handler obtained earlier still re-checks both switches.
- **Integrated servers** decode a running Kettle batch's custom reaction family only against the server's own definitions; a
  family removed by `/reload` sends the batch to recovery instead of resolving against the client's stale synced copy.
- **Performance:** JEI's Preparation category reuses its registry scan until the definitions or the compat switches change
  (it rescanned every item on each catalog, definitions and recipe sync); the brewing stand's generic coverage caches are bounded.
- **Rendering polish:**
  - Dose cups show their reagent: the fill was drawn inside the solid cup body and never visible.
  - Liquid meniscus (Alembic receiver, waste crock, coolant jacket, vapour, dose cups) is a single surface quad; the second
    box sharing the liquid's sides flickered as a band under the surface.
  - The Kettle's depth markers are lifted surface quads instead of hair-thin boxes that z-fought the liquid.
  - Opaque apparatus boxes draw through the block atlas's fixed entity-cutout buffer, so a station no longer flushes a draw
    call at every switch between opaque and translucent pieces.
  - See-through supply hints map solid and cutout items to the moving-block translucent type, which Fabulous graphics keeps.
- **Docs:** `docs/PACK_AUTHORS.md` now states that preparation workshop profiles only refine reagents whose reagent profile has
  a `preparation` block, and how `source_profile` scopes selector-based prep profiles (behaviour since 1.4.1).

## 1.4.1

- **Server-Configurable Reagents (`[reagents]` in `immersive_brewing-server.toml`):** Added authoritative, client-synced `reagents.mappings` supporting exact item IDs and `#tags`, built-in or custom reaction family assignment, preparation presets (`crystalline`, `fibrous`, `soft`, `brittle`, `liquid`, `none`) or existing reagent profile reuse, `cooling=`, `sensitivity=`, `priority=`, and `override=true`. Added `reagents.enableBuiltInCompat` and `reagents.disabledCompatMods` to toggle built-in `compat/<modid>/` integrations cleanly without disturbing user-authored datapacks. `/immersivebrewing profile <item>` and `/immersivebrewing report` report config provenance, `[operator override]`, custom family titles, and exact entry index diagnostics.
- **First-Class Custom Reaction Families (`reaction_families/*.json`):** Added datapack `data/<ns>/immersive_brewing/reaction_families/<name>.json` with bounded controls over `preset`, `visual_preset`, `#RRGGBB` `accent`, `display_name`, `cue`, `temperature.ideal`, `dose_kick`, `agitation` (`calm_ceiling`, `overstir_gain`, `minimum_circulation`, `still_gain`, `incorporation_rate`, `posture`, `posture_weight`), `heat_response`, and `settling` (`rest_decay`, `rest_seconds`). Works out of the box on unmodified clients via built-in visual, reduced-motion/particle, and written-cue fallbacks, and snapshots effective family tuning (`familySpec`) into running/sealed/recovery batches while migrating pre-1.4.1 saves untouched.
- **Expanded Forge Brewing & Alchemy Integrations (`compat/`):**
  - Added conditional **Apothecary + Iron's Spellbooks** mana regeneration / mana exhaustion routes alongside regression coverage for all 4 original integrations (`Apothecary`, `More Potions`, `PotionsMaster`, `RPG Potions`).
  - Added mod-conditioned datapack integrations (infusion plans, reagent profiles, effect policies, Alembic purification/reclamation) and optional single-stack `immersive_brewing:carrier_storable` support across verified 1.20.1 Forge potion & magic mods (`Apotheosis`, `Alex's Mobs`, `Alex's Caves`, `Iron's Spells 'n Spellbooks`, `Brewing Refined`, `Floral Tonics & Tinctures`, `Ars Nouveau`, `Botania` flask/incense carrier tagging + station boundary, `Eidolon: Repraised`, `The Undergarden`, `Cyclic`, `The Bumblezone`, Abnormals mods, `Nether Depths Upgrade`, `L2 Complements`, `Mythic Upgrades`, `Size Shifting Potions`, `Dave's Potioneering`, `Enigmatic Legacy`, `Forbidden & Arcanus`, `Malum`, `Miner's Delight`, `Deeper and Darker`, `Illager Invasion`, `Rotten Creatures`, `Mowzie's Mobs`, `ParCool`, `Ice and Fire`, and more; see `docs/COMPATIBILITY.md`).
- **Optional Third-Party Compatibility & Correctness Fixes:**
  - Added `AreaEffectCloud3DMixin` (`IMixinConfigPlugin`-guarded) to preserve lingering potion duration scaling when AreaEffectCloud3D replaces vanilla clouds.
  - Added zero-dependency Curios `belt` slot support for `Batch Carrier` (`#curios:belt` + `EquipCarrierSelectedC2S` fallback).
  - Hardened `RegistryQuery.loose()` against untyped `Items.POTION` wildcards overwriting active potions, updated `DiscoveryIndex` cache invalidation when `maxDiscoveryPairs` changes, and respected `allowAutomationInputs`/`allowAutomationOutputs` in `ApothecaryRackBlockEntity`.
- **Network Protocol & Sync:** Bumped `ModNetwork.VERSION` to **`9`** to carry synced `ReactionFamilyDefinition` entries and server-config reagent provenance atomically on login, live config edit, and `/reload` (resetting cleanly on disconnect). Existing 1.2–1.4.0 world saves and job ledgers load cleanly without data loss.

## 1.4.0

- **Overhauled Models, Textures & Visuals.**
- **Removed Diegesis integration.** The close-up workshop now uses Immersive Brewing's built-in camera (`WorkshopCamera`) and `WorkshopScreen` exclusively, with no dependency on, detection of, or runtime interaction with Diegesis.
- **Removed host selection and packet `WorkshopHostC2S`.** `ModNetwork` protocol bumped to `8` (clients running older protocols are refused cleanly). Removed `ClientConfig`'s `cinematicHost` setting (`CINEMATIC_HOST` / `workshop.cinematicHost`) and simplified `WorkshopCamera` by removing the `Flight` enum.
- **Preserved MIT notice for adapted utilities.** Moved `SeeThroughItems` into `client/render/` and replaced `META-INF/licenses/Diegesis-MIT.txt` with `META-INF/licenses/THIRD-PARTY-MIT.txt` covering `CameraMixin` and `SeeThroughItems`.
- **No gameplay or world-save changes.** Block IDs, item IDs, block entity IDs, recipes, quality scoring, NBT data, ledgers, and existing 1.3.2 world saves load unchanged; any installed Diegesis mod is safely ignored.

## 1.3.2

Moves to the current Diegesis for Minecraft 1.20.1 Forge, 1.0.0-beta.19.4, reworks the edges of the close-up view with it,
and makes Diegesis optional. No world migration is required. Includes everything in 1.3.1, which was never published.

- Diegesis is optional on both sides. Without it, on a client or on the server, Brewing's own close-up camera presents every
  working view, in every camera style, and nothing about the work, the items or the results changes; the Diegesis close-up
  needs it on the client and the server. A client with Diegesis on a server without it uses the built-in camera from the start
  instead of trying a close-up the server can not confirm. The see-through hints for missing supplies look the same without it.
- Accepted Diegesis: `[1.0.0-beta.15,1.0.0-beta.19.4]`, both ends included; recommended: Diegesis 1.0.0-beta.19.4 for Forge
  1.20.1 (CurseForge file 9823842). Beta.10 to beta.14 are no longer accepted: beta.15 changed Diegesis's own network format
  and added the API Immersive Brewing now uses. Wherever it is installed, update it together with Immersive Brewing, and use
  the same Diegesis file on the server and every client that has it. The upper end is the last tested beta, not a known
  incompatibility.
- The close-up view no longer sends a block use of its own when it opens. Since Diegesis beta.14 another mod that takes the
  click first (a wrench, a glue, a selection tool) would have turned it into a second, real right-click on the station with
  whatever was in hand. Now the built-in camera simply presents the view.
- Your own body no longer stands in the close-up (at the Rack it could fill the view).
- A server's `maxStationDistance` also decides when your own client ends a working view: the client closed it at 7.5 blocks
  whatever the server allowed, so a larger distance never took effect.
- On a server with `maxBatchServings` below 6, the planner's servings button cycles within that limit and shows the number the
  server uses; it showed numbers above the limit and, once at the limit, could not be cycled back down to one.
- Opening a station again while its camera is still flying back returns to the close-up (the view opened without a camera).
- At a station another player already works at, the close-up uses the same framing as anywhere else (it flew to a default
  shot). Where the Diegesis camera can not be brought to that framing, the built-in camera shows it.
- Where something stands between you and the close-up, the Diegesis camera cuts to it as the built-in camera always did (it
  flew through the block).
- Closing the drawer, the planner, a recipe page or the Notebook always returns to the close-up, also when another mod closes
  it for you (a controller's button ended the view). With the built-in camera the view returns at once, without leaving first,
  and returning from the planner asks for your permission to use the block again, as returning from the drawer does.
- A planner closed while it was still filling no longer opens itself again, and a recipe page opened over it stays in front.
- If Diegesis fails while you work, the built-in camera takes over and everything goes on: the view stays open, what you hold
  stays in your hand and the batch is not touched (the view used to close). A message says so once. A close-up the server never
  answers goes to the built-in camera too.
- Brewing's messages stay readable at other mods' Diegesis stations that hide the HUD: the newest one appears as that
  station's caption. With `brewingMode = REPLACE_COVERED`, a brewing stand worked through such a mod now says why it will not start.
- The see-through hints for missing supplies draw every item as it is: items with their own model (shields, heads) no longer
  show a wrong texture, and enchanted ones show their glint.
- From Diegesis itself, also at other mods' stations: zoom and field-of-view mods no longer show a station from far away, frost
  and the vignette stay visible, and a crash with other mods' HUDs and a lock-in after another mod's screen are gone; since
  1.0.0-beta.19.4, with Spatial GUI, the working screen and a recipe page opened over the Diegesis close-up stay flat in front of
  you (not tested here). Walls still never become see-through at Brewing's stations: that Diegesis feature stays off here.
- Other mods may watch Brewing's stations with Diegesis's new listeners: they hear players come and go, and can change nothing
  (`docs/API.md`).
- Saves and Immersive Brewing's network protocol (7) are unchanged.
- Tests: the GameTests run in a fresh flat world of their own. They ran in an ordinary overworld with a random seed, where
  gravel could fall into a running test. The release checks' linkage checker reports missing Diegesis methods (it took every one
  for inherited). The real-input journeys no longer count Diegesis's own screen, which gives way before it is drawn, as a menu
  (they could not pass since 1.3.0). The smoke test's world spawns no animals: one pushed the player out of a station's range and
  sealed a batch. The GameTests, the walkthrough and the dependency matrix also run without Diegesis: production dedicated servers
  and clients without it, two players without it, one player with it beside one without, and a client with it on a server without
  it. Details and compatibility context: `docs/COMPATIBILITY.md`.

## 1.3.1 — never published; included in 1.3.2

Adds support for Diegesis 1.0.0-beta.13 on Minecraft 1.20.1 Forge and retains support for beta.10–beta.12. Adds packaged
dependency checks and version-matrix validation. No world migration is required.

- Accepted Diegesis: `[1.0.0-beta.10,1.0.0-beta.13]`, both ends included. 1.3.0 accepted beta.10 to beta.12 only, so Forge
  refused to start next to beta.13 ("requires diegesis 1.0.0-beta.10 or above, and below 1.0.0-beta.13"). Recommended:
  Diegesis 1.0.0-beta.13 for Forge 1.20.1 (CurseForge file 9676013), the same file on the server and every client. The
  upper end is the last tested beta, not a known incompatibility: a newer beta is accepted once it has been tested.
- Use permission is asked again where a working view is entered without a new right-click: when a Diegesis close-up session
  is admitted, and when a view resumes after the drawer, the planner, a recipe page or the Notebook. A claim or spawn
  protection that changed in the meantime now ends the view instead of letting either camera keep working. A protection mod
  may refuse by cancelling the use or by denying the block; both count. Neighbour switching already asked.
- When the close-up host leaves a view to the built-in camera, the log says once why.
- Fixed an intermittent client crash (a NullPointerException in the station sounds) when a client option such as tutorial
  progress was saved during play: Forge's config reload could hand back an empty value for an instant. Every option read
  now falls back to its default in that moment.
- Correction to the 1.3.0 notes: a client with Ponder can join only a server that has Ponder too, and the other way round.
  Ponder 1.0.91's own network channel refuses the connection otherwise ("mismatched mod list"); Immersive Brewing needs
  nothing of Ponder on a server. playerAnimator, JEI and Jade can stay on clients only.
- Immersive Enchanting's 1.3.0 renames it Immersive Enchantment (mod id `immersive_enchantment`). Immersive Brewing
  recognises both names: the Notebook lists the renamed mod among the installed sister mods, and its version is checked
  as the old name's is (1.3 or later; the old name 1.0 or later).
- Saves and the network protocol (7) are unchanged. A 1.3.0 side and a 1.3.1 side were not tested together: update the
  server and every client.
- Release checks: the jar's dependency rows are audited against the build's declared ranges with Forge's own version rules;
  the supported Diegesis files are pinned by hash and tested with this exact jar on production servers and clients,
  including two players on a dedicated server; a scheduled check reports new Diegesis betas for testing instead of
  accepting them unseen. The jar records its source commit and rebuilds byte for byte. Details:
  `docs/COMPATIBILITY.md`.

## 1.3.0 — published as CurseForge file 9683340

The published jar (SHA-256 `99ae2840b599d305037b9d3ea4ea207ecd1bff134172d02d1165bbc728b008e9`) accepts Diegesis
1.0.0-beta.10 to beta.12 only; 1.3.1 adds beta.13.

- New required dependencies on both sides: Diegesis (1.0.0-beta.10 to beta.12), Patchouli (1.20.1-85) and GeckoLib
  (4.8.4 or a later 4.8). Optional client libraries: Ponder (1.0.91 or a later 1.0, with Flywheel) and playerAnimator
  (1.0.2-rc1). Servers never need the optional ones.
- The close-up working view is presented by Diegesis. The four stations are registered as Diegesis stations with no
  library slots, controls or outputs and a logic that refuses every library action, so parts, leases, intents,
  processes, attendance and saved jobs stay Brewing's. A session opens only on a single-use server ticket issued after
  Brewing's own validated use. Brewing's framing (the obstruction-aware fit), controls and screen are unchanged; the
  drawer, planner, recipe pages and Notebook open as child screens and the view returns when they close. The instant and
  eye-level camera styles, and any library failure, use the built-in camera (`cinematicHost = NATIVE` chooses it always).
  Authored scenes: `assets/immersive_brewing/diegesis/stations/`.
- GeckoLib rigs for the Kettle (burner dial, lid, spout carriage and valve, recipe leaf), the Mortar's tools and station
  (pestle, flexing scraper, dose cup, linen cover), the Alembic (clamp, fitting, burner and coolant valves, diverter,
  drip) and the Apothecary Rack (six tags, the carrier cradle's latch). Every pose is sampled from synced state and accepted effects, so a late joiner,
  a paused game or a demonstration sees the same thing; liquids, materials and every item keep their own rendering.
- With playerAnimator, other players see a brewer's arms and body follow the part they hold and the gestures of their
  accepted actions (28 clips, each with a reduced twin). First person is never posed. New client option
  `bodyAnimation` (FULL, REDUCED, OFF).
- The Brewer's Notebook is now a Patchouli book: 12 chapters, 44 entries, live pages for key bindings, the server's
  quality and workshop rules, the recipe catalogue, favourites, the journal, the pinned checklist, routes, reaction
  families and the compatibility report, in all five shipped languages. The searchable workspace and practice stay
  behind its Workspace buttons; the item, its one-time grant and the other-hand labelling gesture are unchanged. New
  client option `notebookClassic`. New key `J`: read this station's chapter (seal first, or read while it runs).
- With Ponder, 20 demonstrations (setup and work at each station, reaction families, sealing and recovery, sharing a
  Kettle, automation, the rack, the stand) run the real station processes with scripted hands on their own stage, under
  five topics and on the Ponder entries of the stations, paddles, kits, carrier, salt, Recovery Batch and Notebook.
  They never touch the world or a real station.
- Network protocol version 7: station effects carry the player who caused them, and clients report their close-up host.
  The rack now sends the same accepted effects as the other stations. Saves are unchanged.
- Details and pack-author asset layout: `docs/PACK_AUTHORS.md`.

## 1.2.0 — Unreleased development

This section describes the current development tree; it is not a release announcement.

- Replaced the Mortar, Kettle and Alembic minigame screens with hands-on work at the apparatus. An ordinary right-click
  opens a transparent working view over the world; the cursor or `Tab` picks the station's parts. Right-clicking while
  holding an item puts it where it belongs. Every action is a server-validated intent against the station's own part
  volumes, reach and line of sight, with a stated reason when it is refused.
- Mortar: one to four units in the bowl, pressed and ground with the pestle, folded with the scraper and scraped into
  the dose cup. Each material has its own texture, endpoint and useful pressure; overworking makes fines.
- Kettle: bottles are tipped in, the burner is set by hand, each dose is lifted from its cup and tipped in when the
  liquid is warm, the paddle is worked while anything is undissolved, the surface rests and each bottle is filled at the
  spout. Nine reaction families ask for different balances of heat and agitation and show what they need.
- Alembic: a water coolant jacket (filled by bucket, bottle or pipe), a clamp, burner and coolant valves and a diverter
  that sends cloudy heads and hazy tails to waste and the clear heart to the receiver. Untouched charges can be
  withdrawn with their coolant.
- Container finishing became a short physical step at the finishing fitting; the Rack's positions and carrier cradle
  take, place, pack and unpack in place.
- Attended batches: a running batch advances while its brewer or a productive helper stays in range and seals itself
  after two seconds without one. The Kettle's lid or `L` seal it by hand; the lid, clamp or bowl reopen it exactly
  where it stopped.
  Players can share one batch by working different parts; the brewer keeps the credit.
- Added datapack `workshop_profiles` (preparation, brewing, distillation) with validation, priorities and a translation
  of existing reagent and brew profiles when none is given.
- Accessibility: every action has a single-key path (no chords), rebindable workshop keys, toggle work, hold-to-grab,
  tool sensitivity, dead zone and smoothing, a left-handed presentation, a no-camera mode, numeric readings, narration
  of the picked part, written cues for what the apparatus shows and first-use demonstrations. Practice runs the same tools on
  the client at an idle station and changes nothing.
- Saves: new batches use ledger schema 3 with a versioned process payload; a running batch loads sealed. Batches saved
  by 1.1 finish through their original interface from the route book stand. Recipes, item and block IDs, potion data and
  the quality formula are unchanged. Network protocol version 6 (client and server need the same build).
- New server options `participantRange`, `coolantCapacityMb` and `coolantPerGroupMb`; new client options for the
  working view. Existing control options keep their keys with their hands-on meaning (`docs/CONFIGURATION.md`).
- Details and hands-on documentation: `docs/STATIONS_AND_BREWING.md`.

Close-up workshop (the cinematic hands-on handoff, also in this development version):

- The working view now looks into the apparatus: the camera glides from your eyes to a close-up above each station and
  back, fitted to the window and kept out of walls, with an inspect view (`Z` or the middle button). `cameraStyle`
  chooses `CLOSE_UP`, `INSTANT` (a cut) or `EYE` (no camera movement); a player who had chosen `DIRECT` keeps their
  own view. The cursor picks through the camera that drew the frame.
- No menu is needed for a routine Kettle batch: a page on the book stand shows the batch the staged bottles and tray
  would make (potion, servings, steps, exact costs) and where a missing supply belongs; equally good routes turn as
  pages. Lifting a bottle and tipping it in starts exactly that page; if the page changed first, nothing is used. The
  searchable planner remains on the book's secondary action and `K`.
- Bottles and dose cups are lifted, carried over the mouth and tipped as one continuous motion; other players see the
  carried object, and batch actions pour or fill one bottle at a time at a visible pace. Supplies go in from the
  hotbar (its keys and the wheel choose what is in hand): a click places one, the batch action places the rest.
- The liquid answers: the paddle leaves a wake, pours and doses ripple where they land and each dose arrives as
  pieces of its own kind. Resource packs can tune this with presentation profiles (`docs/PACK_AUTHORS.md`).
- The paddle can sweep the bottom (hold the left button, or `V`); dense sediment clears far faster that way. Batches
  set out before this change keep their original rules. With the paddle in hand, clicking the next dose cup puts the
  paddle back on its rest and lifts the cup, and clicking the rest puts the paddle down.
- `guidance` sets how much is said (minimal, guided, detailed); the hotbar, health and food stay visible; your arm
  grips the tool or vessel (`hands`). `N` moves the view to a neighbouring station.
- The Kettle was recomposed around a wider opening with the bottle rail in front; the Alembic shows boiler, condenser,
  diverter, receiver and a separate waste crock, and its fitting chooses purification or reclamation before charging.
  In the Rack's working view the bottle under the cursor turns its label toward you.
- Opening a station's or the Rack's menu right after placing it no longer misplaces its contents (the client built the
  menu without the station's slots until the block entity arrived).
- New client options `cameraStyle`, `cameraSeconds`, `closeUpFov`, `guidance` and `hands`; `cameraMode` is kept as a
  legacy setting (`docs/CONFIGURATION.md`). Station usage and controls: `docs/STATIONS_AND_BREWING.md`.

## 1.1.1 — Unreleased development

- Overhauled station presentation: compact layouts, shared accessibility policy, authored material/signature cues, truthful distillation routing, loading/staging guidance, and recovery-aware results.
- Added client presentation/HUD controls, notice history narration, and expanded tooltip details (see `docs/CONFIGURATION.md`).

## 1.1.0 — Unreleased development

This section describes the current development tree; it is not a release announcement.

- Reworked Kettle plan discovery into an incremental, server-thread search with search-before-paging, stable direct
  plan replay and a server-synced compatibility report. The Notebook distinguishes supported effect scaling,
  metadata-only recipes, exclusions, unsupported recipes, contextual searches and budget-limited alternatives. An
  additive API-v1 catalog exposes the same incomplete/budget state and exact-key resolution without changing the
  legacy 512-route query; operator explain commands show route adapters, versions and effect-policy decisions.
- Added transaction-safe batch staging from the open Kettle, the player's ordinary inventory and one explicitly
  selected Batch Carrier. Preview never mutates an inventory; commit requires the same inventory revision.
- Added a six-slot Apothecary Rack with exact-stack storage, reservation ghosts, short labels, comparator output,
  predictable capability behavior and one-action carrier packing/restocking.
- Expanded the Batch Carrier with a selected slot, named loadout, label color/emblem, missing-template preview,
  optional advance-on-empty behavior and a remappable action that moves the selected real stack to a safe hotbar slot.
- Added server-validated quick finishing for eligible potion-to-splash and splash-to-lingering container changes.
  It preserves the complete potion stack data, snapshots its duration and does not create a new score or milestone.
- Expanded the Brewer's Notebook with raw-first onboarding, dynamic loaded crafting diagrams, four staged Kettle
  lessons, server support explanations, explicit favorite replacement, pinned ingredient checklists and a bounded
  32-batch journal with comparable-attempt and assistance-aware summaries. Favourite practice re-resolves the exact
  route/profile on the server with a fresh seed before opening a client-only session; practice produces no items or
  milestones.
- Added in-game control/accessibility settings, no-chord input, textual heat momentum and next-action priority,
  focused narration, server-approved assistance display, profile accents/particles and the documented station-state
  legend. Accessibility options retain the full scoring range.
- Added Alembic operation previews and clearer guidance around yield, quality caps, lineage attempts, returned
  containers and reclamation.
- Player guide data is now version 2. Known version-1 data gains journal/filter defaults; unknown newer data is left
  untouched. Job ledgers are schema 2; schema-1 ledgers remain readable, while newer/unknown or missing-item ledgers
  are held with their raw payload preserved instead of being rewritten.
- The first-person drinking animation now uses the actual client-side Forge-composed use duration observed at use
  start. Compatibility with other drink-speed mods still requires runtime matrix testing; this changelog makes no
  cross-mod validation claim.

Explicitly deferred from 1.1.0 are the roadmap's P2/P3 systems: direct drinking from a carrier, formula cards, reagent
jars, unattended Kettle production, additional Alembic salvage economy, scripting bridges, physical/VR brewing,
workshop cosmetic variants, native blending/coatings/herbalism/fermentation/solvents, village commissions,
simultaneous cooperative brewing and other mod loaders.

## 1.0.2

- Added Spanish, Brazilian Portuguese, Russian, and Simplified Chinese translations.

## 1.0.1

- Resumed sessions at all three stations advance after the count-in without waiting through their previously elapsed time.
- **Apothecary's Mortar**: recovery and resume check output capacity; jobs held by a full shelf (`no_room`) become
  resumable when space opens, preserving their ingredients and earned extraction.
- **Alembic**: purified ordinary potions share one lineage per batch, so the output bottles can be brewed together.
- **Brewer's Kettle**: the paddle stays locked during count-in and brewing, including resumed count-ins, so another
  player cannot remove it to bypass wear; sealed jobs still allow paddle maintenance.

## 1.0.0

First release, for Minecraft 1.20.1 and Forge 47.

- **Apothecary's Mortar**: reagent preparation into up to four Prepared Reagent Kits per session, five textures of work
  (crystalline, fibrous, soft, brittle, liquid), extraction scoring.
- **Brewer's Kettle**: one to six servings in one hands-on reaction (draft, stirring, timed additions, ten reaction
  signatures, seeded disturbances with warnings), plans that chain from any potion and charge only the remaining
  steps, exact reagent, fuel and remainder accounting, quality from extraction and control.
- **Alembic**: purification of three identical potions into two (six into four) up to quality 70, once per potion
  line; passive reclamation into Spent Alchemical Salt and glass bottles.
- Batch Carrier, Brewer's Notebook (guide, plan search, favourites, last-result explanation, practice), Recovery Batch,
  wooden and iron brewing paddles.
- Quality changes finite durations of policy-listed effects (0.8× to 1.2×) and drinking time; 50 is exactly the
  ordinary potion; drinking, splash, lingering clouds, tipped-arrow crafting, arrows and dispensers all apply it once.
- Sessions seal on every interruption and resume exactly; broken stations package their job into one Recovery Batch;
  missing data holds a job instead of deleting it.
- Brewing stand modes: coexist (default), replace covered transformations, disabled.
- Datapack-driven plans, reagent and brew profiles, effect policies and exclusions with atomic reload; a small public
  API (adapters, effect-quality handlers, queries, events).
- JEI and Jade support; Immersive Smithing (smithed iron paddle), Immersive Tanning (strapped carrier), Immersive
  Enchanting and Immersive Jewelry (coexistence) integrations, all optional.
- Accessibility: remappable keys, hold or toggle alternatives, high-contrast and colour-blind palettes, reduced motion,
  written cues, numeric display, server-approved timing and band assistance.
