# Configuration (1.5.0 · 109 Options)

Immersive Brewing splits its **109** configuration keys across three Forge / NeoForge TOML files (`ForgeConfigSpec` on Forge `1.20.1`, `ModConfigSpec` on NeoForge `1.21.1`) created after the corresponding side launches once:

| Scope | File Location | Keys | Managed By | Reload & Sync Behavior |
| --- | --- | --- | --- | --- |
| **Server** | `<world>/serverconfig/immersive_brewing-server.toml` | `54` | World / Server operator | Reloaded live by Forge / NeoForge into an immutable `EffectivePolicy` v1 snapshot; invalidates affected caches atomically and syncs to connected and late-joining clients under a bounded sync epoch. Existing 1.4.4 configs keep all valid values; new 1.5.0 keys default to 1.4.4 behavior. |
| **Client** | `config/immersive_brewing-client.toml` | `51` | Each player | Live controls, camera, layout, HUD, visuals, audio, practice, and accessibility preferences. Never mutates server rules or quality formulas (client `assistance.*` requests are always clamped by server caps). |
| **Common** | `config/immersive_brewing-common.toml` | `4` | Pack / Instance | Optional sister-mod and Curios integration switches (`smithing`, `tanning`, `enchanting`, `curios`). Restart required after edits (run `/reload` for recipe conditions). |

> **Multiplayer & Server Default Configs:** For new worlds and dedicated servers, copy your configured `immersive_brewing-server.toml` into `defaultconfigs/` so every newly created world inherits your server rules automatically.

---

## Apply Codes (Live vs. Snapshot Behavior)

Every configuration key below declares its exact **Apply** code matching the 1.5.0 policy contract:

| Code | Effective point and synchronization |
| --- | --- |
| **`L`** | Live client only, next frame/input. Rebuilds layout once on change. No server mutation. |
| **`V`** | Local on next screen/focus; retains the current hand until release. |
| **`A`** | Client preference, next explicit request. Server clamps it and echoes approved values. |
| **`C`** | Common startup setting on both installations. Restart after edits. Server recipe conditions evaluate on load/reload and publish resolved availability to clients (no raw common TOML sync). |
| **`S`** | Server-authoritative, live at next validated operation. Synchronizes its effective display/availability value with the policy epoch. |
| **`J`** | Live edit, applies at next new job/practice setup only. Publishes preview values; **existing active and sealed jobs keep their saved snapshot**. |
| **`D`** | Rebuilds definitions/index or compatibility policy atomically, sends a new sync epoch, and invalidates previews. Active job inputs remain owned. |
| **`R`** | Server restart / trade registration. No forced rewrites of existing offers. |
| **`O`** | Operator only, live. Diagnostic settings and raw mappings are omitted from the mod's custom policy payload (note: Forge and NeoForge can still sync SERVER config independently, so never treat server config values as confidential). |

---

## Server Configuration (`immersive_brewing-server.toml` — 54 Keys)

### `[brewing]` — Brewing Stand & Finishing (`4`)

| Key | Default | Allowed | Apply | Effect |
| --- | --- | --- | --- | --- |
| `brewing.brewingMode` | `COEXIST` | `COEXIST`, `REPLACE_COVERED`, `DISABLED` | `D` | Workshop coexists, replaces covered routes, or refuses new jobs while preserving recovery. |
| `brewing.replaceModifiers` | `false` | boolean | `D` | In `REPLACE_COVERED` mode, also routes covered modifier (`Redstone`, `Glowstone`) and container conversions through the Kettle. |
| `brewing.quickFinishing` | `true` | boolean | `D` | Enables verified container-only finishing (`Potion → Splash → Lingering`) preserving all metadata without a reaction minigame. |
| `brewing.finishingSeconds` | `7` | `5–10` | `J` | Closed-lid settle seconds for newly started quick finishes. |

### `[batches]` — Batch Sizing, Fuel & Automation (`6`)

| Key | Default | Allowed | Apply | Effect |
| --- | --- | --- | --- | --- |
| `batches.maxBatchServings` | `6` | `1–6` | `D` | Caps productive rail servings, staging, and JEI viewer transfer. |
| `batches.servingsPerVanillaReagent` | `3` | `1–3` | `D` | Maximum servings per vanilla reagent unit under `immersive_brewing:forge_registry` (never raises recipe allowance). |
| `batches.fuelChargesPerBlazePowder` | `20` | `1–100` | `J` | Burner charges granted per newly converted `#immersive_brewing:burner_fuel` item. |
| `batches.allowWaterFluidFilling` | `true` | boolean | `S` | Allows manual water filling and gates pipe filling alongside inputs (`250 mB` per empty bottle). |
| `batches.allowAutomationInputs` | `true` | boolean | `S` | Allows machine insertion and fluid input into idle public slots (re-checked live on cached handles). |
| `batches.allowAutomationOutputs` | `true` | boolean | `S` | Allows finished output extraction and free coolant drain (when both automation switches are `false`, Batch Carriers hide their item-handler capability). |

### `[quality]` — Quality Bounds & Drinking Speed (`4`)

| Key | Default | Allowed | Apply | Effect |
| --- | --- | --- | --- | --- |
| `quality.maxBrewDurationSeconds` | `50` | `20–50` | `J` | Legacy 1.1 duration cap; also used as nominal reaction budget when `workshop.applyReactionBudget = true` (preserving a `24 s` pre-assist floor). |
| `quality.qualityDurationMin` | `0.80` | `0.50–1.0` | `S` | Lower duration multiplier bound for eligible effects (inverted `[min, max]` falls back to `[0.80, 1.20]`). |
| `quality.qualityDurationMax` | `1.20` | `1.0–2.0` | `S` | Upper duration multiplier bound for eligible effects (preserves `(200 + Q) / 250` slope). |
| `quality.qualityAffectsDrinkTime` | `true` | boolean | `S` | Enables quality-based drinking speed (`36` ticks at Q `0`, `32` at `50`, `28` at `100`, paired across client and server). |

### `[alembic]` — Purification, Coolant & Reclamation (`11`)

| Key | Default | Allowed | Apply | Effect |
| --- | --- | --- | --- | --- |
| `alembic.allowPurification` | `true` | boolean | `D` | Offers new purification jobs and JEI category. |
| `alembic.purificationQualityCap` | `70` | `35–89` | `J` | Clamps recipe quality cap without changing the scoring formula (never reaches Masterwork). |
| `alembic.maxPurificationsPerLineage` | `1` | `0–3` | `D` | Rejects lineages at the limit (`0` removes purification). |
| `alembic.allowReclamation` | `true` | boolean | `D` | Offers new passive salvage jobs and JEI category. |
| `alembic.coolantCapacityMb` | `1000` | `0–16000` | `S` | Jacket storage in mB (`0` disables new cost; lowering permits withdrawal of existing stock while preserving reservations). |
| `alembic.coolantPerGroupMb` | `250` | `0–4000` | `J` | Water charged per purification group in mB (clamped to capacity; `0` removes cost). |
| `alembic.runTimeMultiplier` | `1.0` | `0.5–2.0` | `J` | Scales nominal distillation time at `0.5` condensate rate (clamped `[10, 60]` s). |
| `alembic.transitionWidth` | `0.03` | `0.01–0.08` | `J` | Half-width of each transitional cut (`heads`/`tails`) in `heartShare` and `condensate`. |
| `alembic.impurityPenalty` | `1.5` | `0.5–3.0` | `J` | Weight of captured impurities in Alembic collection score. |
| `alembic.maxYieldPerGroup` | `5` | `1–5` | `J` | Downward ceiling on recipe yield; extra sacrificed bottles return empty containers. |
| `alembic.reclaimTimeMultiplier` | `1.0` | `0.5–2.0` | `J` | Scales passive salvage ticks (clamped `[20, 1200]` ticks; fractional seconds shown in previews and JEI). |

### `[assistance]` — Server-Approved Accessibility Caps (`3`)

| Key | Default | Allowed | Apply | Effect |
| --- | --- | --- | --- | --- |
| `assistance.allowAssistedControls` | `true` | boolean | `J` | Permits requested help without raising or lowering maximum quality score. |
| `assistance.maxAssistTimeMultiplier` | `1.5` | `1.0–1.5` | `J` | Caps requested slowing of physical work and legacy cues. |
| `assistance.maxAssistBandMultiplier` | `1.25` | `1.0–1.25` | `J` | Caps requested Kettle ideal heat-band widening. |

### `[discovery]` — Recipe Discovery (`2`)

| Key | Default | Allowed | Apply | Effect |
| --- | --- | --- | --- | --- |
| `discovery.maxDiscoveryPairs` | `4096` | `0–65536` | `D` | Maximum `(potion × ingredient)` discovery probes per rebuild. |
| `discovery.maxPlanSteps` | `8` | `1–8` | `D` | Maximum chained transformation steps per plan. |

### `[rewards]` — Villager Trades & XP (`2`)

| Key | Default | Allowed | Apply | Effect |
| --- | --- | --- | --- | --- |
| `rewards.enableVillagerTrades` | `false` | boolean | `R` | Registers optional Cleric villager trades (`Level 1`: `4` Emeralds → `1` Brewer's Notebook; `Level 2`: `2` Emeralds → `3` Nether Wart; `Level 3`: `5` Emeralds → `1` ordinary ungraded Potion of Swiftness; Clerics buy nothing from this mod). Existing offers stay unchanged. |
| `rewards.completionExperience` | `0` | `0–10` | `J` | Saved reward per productive brew, paid once at finalization. |

### `[sessions]` — Reach, Attendance & Legacy Timing (`6`)

| Key | Default | Allowed | Apply | Effect |
| --- | --- | --- | --- | --- |
| `sessions.maxStationDistance` | `6.0` | `2.0–16.0` | `S` | Server reach in blocks (preserves per-interaction buffers and obstruction checks). |
| `sessions.countInTicks` | `60` | `20–200` | `J` | Legacy 1.1 session startup and resume countdown only. |
| `sessions.inputBufferTicks` | `3` | `1–10` | `J` | Legacy 1.1 session playout delay in ticks. |
| `sessions.maxInputBufferTicks` | `8` | `1–20` | `J` | Upper latency adjustment in ticks for legacy 1.1 sessions (`>= inputBufferTicks`). |
| `sessions.participantRange` | `8.0` | `3.0–32.0` | `S` | Attending player radius in blocks (separate from reach). |
| `sessions.debugLogging` | `false` | boolean | `O` | Rate-limited plan, validation, and reload diagnostics in server logs. |

### `[reagents]` — Operator Reagent Mappings & Built-In Compatibility (`4`)

| Key | Default | Allowed | Apply | Effect |
| --- | --- | --- | --- | --- |
| `reagents.mappings` | `[]` | `0–2,048` entries (`<= 512` chars each) | `D` | Ordered mapping expressions feeding `ProfileSelector`: `"<item_or_#tag> = <family>[, <material_or_profile>][, cooling=<0..0.3>][, sensitivity=<0..2.0>][, priority=<int>][, override=<true\|false>]"`. Defines Mortar prep and Kettle reaction feel only—never invents recipes. |
| `reagents.enableBuiltInCompat` | `true` | boolean | `D` | Enables packaged compat data (`1,412` ownership records across `37` modules) while preserving explicit user packs and storage tags. |
| `reagents.disabledCompatMods` | `[]` | `0–256` mod IDs (`<= 64` chars each) | `D` | Normalized owner/dependency IDs suppressed for packaged compat (disabling either owner suppresses shared dual-mod files). Unknown valid mod IDs stay inert. |
| `reagents.rejectInvalidReload` | `true` | boolean | `O` | Keeps the prior effective mapping dataset on invalid live mapping edits and logs indexed errors (`false` admits valid lines while rejecting oversized structural input). |

### `[workshop]` — Hands-On Workshop Pace, Settling & Mortar Tuning (`12`)

| Key | Default | Allowed | Apply | Effect |
| --- | --- | --- | --- | --- |
| `workshop.unattendedGraceTicks` | `40` | `10–200` | `S` | Consecutive unattended ticks before auto-sealing (`40` ticks = `2 s`). |
| `workshop.pourIntervalTicks` | `15` | `4–40` | `J` | Ticks between automatic bottle pours in a Kettle batch pour sequence (includes execution tick). |
| `workshop.fillIntervalTicks` | `17` | `4–40` | `J` | Ticks between automatic bottle fills from the Kettle spout. |
| `workshop.applyReactionBudget` | `false` | boolean | `J` | Activates `quality.maxBrewDurationSeconds` as a nominal reaction budget without forcing completion (preserves `24 s` floor before assist). |
| `workshop.stepTimeMultiplier` | `1.0` | `0.5–2.0` | `J` | Scales productive Kettle per-dose step time (clamped `[3, 30]` s). |
| `workshop.restTimeMultiplier` | `1.0` | `0.5–2.0` | `J` | Scales Kettle calm rest duration (clamped `[1, 10]` s). |
| `workshop.temperatureBandMultiplier` | `1.0` | `0.75–1.25` | `J` | Scales Kettle ideal and workable heat band widths around the midpoint before approved assists. |
| `workshop.settleCirculationMax` | `0.12` | `0.05–0.25` | `J` | Maximum circulation permitted while earning calm rest progress during `RESTING`. |
| `workshop.settleTroubleMax` | `0.25` | `0.10–0.45` | `J` | Maximum surface trouble permitted while earning calm rest progress during `RESTING`. |
| `workshop.restLossPerSecond` | `0.5` | `0.0–1.0` | `J` | Fraction of the full normalized rest bar lost per disturbed second (`0.0` pauses without decay). |
| `workshop.mortarWorkMultiplier` | `1.0` | `0.5–2.0` | `J` | Scales required Mortar grinding work per batch. |
| `workshop.mortarPenaltyMultiplier` | `1.0` | `0.0–2.0` | `J` | Scales Mortar fines, overwork, and clump restraint penalties (`0.0` disables restraint penalties only). |

---

## Common Configuration (`immersive_brewing-common.toml` — 4 Keys)

| Key | Default | Allowed | Apply | Effect |
| --- | --- | --- | --- | --- |
| `integrations.smithing` | `true` | boolean | `C` | Enables the **Immersive Smithing** iron paddle route when available, retaining the crafting fallback when disabled or absent. |
| `integrations.tanning` | `true` | boolean | `C` | Enables the **Immersive Tanning** Strapped Batch Carrier integration when installed. |
| `integrations.enchanting` | `true` | boolean | `C` | Gates paddle enchanting (`Unbreaking`, `Mending`) and book application. |
| `integrations.curios` | `true` | boolean | `C` | Allows optional `#curios:belt` Batch Carrier bridge on matching installations (hands keep working when `false` or Curios is absent). |

---

## Client Configuration (`immersive_brewing-client.toml` — 51 Keys)

### `[controls]` — Input & Tool Behavior (`8`)

| Key | Default | Allowed | Apply | Effect |
| --- | --- | --- | --- | --- |
| `controls.toggleStir` | `false` | boolean | `L` | Tap `Space` (Work) to start/stop working a held tool. |
| `controls.togglePressure` | `false` | boolean | `L` | Toggle firm pestle pressure / Kettle bottom sweeping. |
| `controls.mouseStirring` | `true` | boolean | `L` | Held tools follow the pointer on the work surface. |
| `controls.reducedInput` | `false` | boolean | `L` | One-key accessible actions everywhere (takes priority over `holdToGrab`). |
| `controls.holdToGrab` | `false` | boolean | `L` | Hold Left-Click to retain a tool instead of click latch. |
| `controls.toolSensitivity` | `1.0` | `0.25–3.0` | `L` | Scales pointer and keyboard tool displacement. |
| `controls.toolDeadZone` | `0.0` | `0.0–0.2` | `L` | Ignores small normalized movements. |
| `controls.toolSmoothing` | `0.35` | `0.0–0.9` | `L` | Visual smoothing only; never delays sent input. |

### `[workshop]` — Camera, Guidance, Hands & Poses (`12`)

| Key | Default | Allowed | Apply | Effect |
| --- | --- | --- | --- | --- |
| `workshop.cameraStyle` | `AUTO` | `AUTO`, `CLOSE_UP`, `INSTANT`, `EYE` | `V` | Resolves framing mode (`AUTO` respects legacy `DIRECT`, `INSTANT` under `reducedMotion`, else `CLOSE_UP`). |
| `workshop.cameraMode` | `FOCUS` | `FOCUS`, `DIRECT` | `V` | Legacy `AUTO` input (`DIRECT` keeps eye-level view). |
| `workshop.cameraSeconds` | `0.35` | `0.2–0.6` | `V` | Close-up camera glide transition duration in seconds. |
| `workshop.closeUpFov` | `44` | `35–55` | `V` | Preferred vertical FOV in degrees (widens automatically on narrow windows). |
| `workshop.bodyAnimation` | `FULL` | `FULL`, `REDUCED`, `OFF` | `L` | Optional playerAnimator third-person poses (`FULL` reduces under `reducedMotion`). |
| `workshop.guidance` | `AUTO` | `AUTO`, `MINIMAL`, `GUIDED`, `DETAILED` | `L` | `AUTO` uses `DETAILED` with `numericDisplay`, otherwise `GUIDED`. |
| `workshop.hands` | `ARMS` | `ARMS`, `TOOLS_ONLY` | `L` | First-person workshop arms or tools only. |
| `workshop.armOpacity` | `0.45` | `0.0–1.0` | `L` | Opacity of local workshop arms. |
| `workshop.mirrorTools` | `false` | boolean | `V` | Mirrors tool presentation for left-handed layout without changing part IDs. |
| `workshop.partHints` | `true` | boolean | `L` | Displays selected-part action labels. |
| `workshop.partFill` | `false` | boolean | `L` | Optional highlight fill inside part brackets (suppressed automatically under active shader packs). |
| `workshop.tutorialStage` | `0` | `0–3` | `V` | Persisted first-use milestone (`0` replays demonstrations). |

### `[display]` — Accessibility, Layout, HUD, Visuals & Practice (`24`)

| Key | Default | Allowed | Apply | Effect |
| --- | --- | --- | --- | --- |
| `display.palette` | `STANDARD` | `STANDARD`, `HIGH_CONTRAST`, `COLORBLIND_SAFE` | `L` | Palette for markers and text (preserves real potion identity). |
| `display.largeMarkers` | `false` | boolean | `L` | Enlarges markers, pointers, and full hovered part outlines. |
| `display.reducedMotion` | `false` | boolean | `L` | Suppresses decorative motion, pulses, and camera glide/shake effects. |
| `display.screenShake` | `false` | boolean | `L` | Opt-in legacy shake only (`reducedMotion` overrides). |
| `display.particleDensity` | `1.0` | `0.0–1.0` | `L` | Scales world particle admission probabilities (`0` suppresses all). |
| `display.animationIntensity` | `1.0` | `0.0–1.0` | `L` | Scales decorative apparatus motion without hiding progress. |
| `display.writtenCues` | `true` | boolean | `L` | Shows ordinary descriptive cues (refusals and critical cues always remain visible). |
| `display.numericDisplay` | `false` | boolean | `L` | Shows numeric temperature, circulation, progress, coolant, and quality readings. |
| `display.showTutorial` | `true` | boolean | `L` | Shows first-use demonstrations. |
| `display.stationNotices` | `true` | boolean | `L` | Dedicated notice overlay (with 20-tick identical-event coalescing and `F8` history) or action-bar fallback. |
| `display.noticeSeconds` | `6` | `2–30` | `L` | Seconds before each visible notice expires. |
| `display.pinnedHudAnchor` | `RIGHT` | `LEFT`, `RIGHT` | `L` | Horizontal placement of the pinned recipe checklist HUD. |
| `display.pinnedHudYOffset` | `0` | `-120–120` | `L` | Vertical offset in GUI pixels (clamped within screen; yields to Notices and Inspection). |
| `display.pinnedHudCompact` | `false` | boolean | `L` | Compact icon + count checklist rows. |
| `display.pinnedHudHideWhileScreenOpen` | `true` | boolean | `L` | Suppresses the pinned checklist while another GUI screen is open. |
| `display.inspectionHints` | `true` | boolean | `L` | Master toggle for the built-in inspection panel (subject to `display.inspectionMode`). |
| `display.notebookClassic` | `false` | boolean | `V` | Opens the operational Notebook workspace (`NotebookScreen`) directly instead of the Patchouli book. |
| `display.planLayout` | `AUTO` | `AUTO`, `COMPACT`, `WIDE` | `V` | Preferred Kettle planner layout (`AUTO` switches at `480×300`; `WIDE` falls back cleanly below `420×260`). |
| `display.inspectionMode` | `AUTO` | `AUTO`, `ALWAYS`, `OFF` | `L` | Overlay coexistence with `inspectionHints`: `AUTO` suppresses when `jade`, `theoneprobe`, or `wthit` is installed; `ALWAYS` shows; `OFF` hides. |
| `display.liquidMotion` | `1.0` | `0.0–1.0` | `L` | Scales decorative ripple height and surface scroll in Kettle and Alembic liquids. |
| `display.steamDensity` | `1.0` | `0.0–1.0` | `L` | Scales Kettle steam emission inside the global particle budget. |
| `display.readyGlint` | `true` | boolean | `L` | Single 15-tick ready sparkle when transitioning into `OUTPUT_READY` (never on initial tracking). |
| `display.practiceTips` | `true` | boolean | `L` | Shows optional next-action coaching during Practice (controls, outcome, and safety cues stay visible when `false`). |
| `display.practiceSummarySeconds` | `8` | `3–30` | `L` | Unpaused duration in seconds to display the local Practice retry affordance (`P`). |

### `[sound]` — Layered Audio Mix (`4`)

| Key | Default | Allowed | Apply | Effect |
| --- | --- | --- | --- | --- |
| `sound.apparatusVolume` | `1.0` | `0.0–1.0` | `L` | Master gain for local machinery loops and contact foley (production and Practice). |
| `sound.cueVolume` | `1.0` | `0.0–1.0` | `L` | Master gain for alerts and completion cues. |
| `sound.loopVolume` | `1.0` | `0.0–1.0` | `L` | Gain on continuous machinery loops (`apparatusVolume × loopVolume`). |
| `sound.warningVolume` | `1.0` | `0.0–1.0` | `L` | Gain on warning cues (`cueVolume × warningVolume`). |

### `[assistance]` — Client Assistance Requests (`3`)

| Key | Default | Allowed | Apply | Effect |
| --- | --- | --- | --- | --- |
| `assistance.requestAssist` | `false` | boolean | `A` | Requests server-approved assistance for a new session or Practice. |
| `assistance.assistTime` | `1.25` | `1.0–1.5` | `A` | Requested slowing (clamped by server `maxAssistTimeMultiplier`). |
| `assistance.assistBand` | `1.15` | `1.0–1.25` | `A` | Requested heat-band widening (clamped by server `maxAssistBandMultiplier`). |

---

## Quick-Start Example: Map a Modded Ingredient in One Line

To add Mortar grinding and Kettle reaction handling for Alex's Mobs' Bear Fur (`alexsmobs:bear_fur`):
1. Edit `<world>/serverconfig/immersive_brewing-server.toml` (or `defaultconfigs/immersive_brewing-server.toml`):
   ```toml
   [reagents]
   	mappings = ["alexsmobs:bear_fur = dense_sediment, fibrous"]
   ```
2. Save the file. Forge / NeoForge reloads `immersive_brewing-server.toml` live (if `reagents.rejectInvalidReload = true`, any typo retains the prior working mapping set and logs the indexed error).
3. Verify which mapping won with `/immersivebrewing profile alexsmobs:bear_fur`.
4. **Recipes vs. mappings:** A mapping makes an item grindable in the Mortar and defines its Kettle reaction family **without inventing potion recipes**; the Kettle still requires a real transformation registered in the active brewing adapter.

---

## Preset Snippets

### Artisan Preset (Pure Manual Workshop, Vanilla Stands Intact)
```toml
[brewing]
brewingMode = "COEXIST"
replaceModifiers = false
quickFinishing = false

[assistance]
allowAssistedControls = true

[rewards]
completionExperience = 0
```

### Relaxed Controls Preset (One-Key Toggles, High Contrast, Band Assistance, Calmer Loops)
```toml
[controls]
toggleStir = true
togglePressure = true
mouseStirring = true
reducedInput = true
toolSensitivity = 0.75
toolDeadZone = 0.05

[workshop]
cameraStyle = "INSTANT"
guidance = "DETAILED"
partHints = true

[display]
palette = "HIGH_CONTRAST"
largeMarkers = true
reducedMotion = true
liquidMotion = 0.35
steamDensity = 0.5
screenShake = false
writtenCues = true
stationNotices = true

[sound]
loopVolume = 0.5

[assistance]
requestAssist = true
assistTime = 1.5
assistBand = 1.25
```
