# Configuration

Immersive Brewing splits its configuration into three Forge / NeoForge TOML files created after the corresponding side launches once:

| Scope | File Location | Managed By | Reload & Sync Behavior |
| --- | --- | --- | --- |
| **Server** | `<world>/serverconfig/immersive_brewing-server.toml` | World / Server operator | Reloaded live by Forge / NeoForge when edited; invalidates effect-policy and plan caches automatically and syncs values to connected clients. New batches read updated settings; active jobs keep their snapshotted parameters. |
| **Client** | `config/immersive_brewing-client.toml` | Each player | Live controls, camera, HUD, audio, and accessibility preferences. Can never change server validation or quality scores (except `assistance.requestAssist`, which asks the server within server caps). |
| **Common** | `config/immersive_brewing-common.toml` | Pack / Instance | Optional sister-mod recipe/integration switches evaluated during startup and datapack load. Restart recommended after changes (run `/reload` for recipe conditions). |

> **Multiplayer & Server Default Configs:** For new worlds and dedicated servers, copy your configured `immersive_brewing-server.toml` into the instance's `defaultconfigs/` directory so every newly created world inherits your server rules automatically.

---

## Active Jobs vs Live Settings

When a Kettle, Mortar, or Alembic job is set out, its **job ledger** snapshots the resolved workshop parameters (`reaction` family, heat bands, step/rest timing, preparation endpoints, distillation cut points, purification cap, reclamation duration, finishing duration, and approved assistance). Datapack `/reload` or config edits **never** mutate a job mid-batch.

Live checks evaluated continuously:
- Reach & distance (`sessions.maxStationDistance`, `sessions.participantRange`)
- Automation capability gates (`batches.allowAutomationInputs`, `batches.allowAutomationOutputs`)
- Potion consumption bounds (`quality.qualityDurationMin`, `quality.qualityDurationMax`, `quality.qualityAffectsDrinkTime`)

---

## Server Configuration (`immersive_brewing-server.toml`)

### `[brewing]` — Brewing Stand & Finishing

| Key | Default | Allowed | Effect |
| --- | --- | --- | --- |
| `brewing.brewingMode` | `COEXIST` | `COEXIST`, `REPLACE_COVERED`, `DISABLED` | `COEXIST`: vanilla Brewing Stands keep working (graded potions re-brewed at a stand drop to quality `50` unless only container changes). `REPLACE_COVERED`: stands refuse covered transformations before spending fuel/time. `DISABLED`: blocks new station jobs (sealed/recovery jobs can still resume). |
| `brewing.replaceModifiers` | `false` | boolean | In `REPLACE_COVERED` mode, also routes covered modifier (`Redstone`, `Glowstone`) and container conversions through the Kettle. Rebuilds caches. |
| `brewing.quickFinishing` | `true` | boolean | Enables the physical finishing fitting for server-proven container conversions (`Potion → Splash → Lingering`) preserving all metadata without a reaction minigame. |
| `brewing.finishingSeconds` | `7` | `5–10` | Loaded-world duration in seconds for container finishing; snapshotted when set out. |

### `[batches]` — Batch Sizing, Fuel & Automation

| Key | Default | Allowed | Effect |
| --- | --- | --- | --- |
| `batches.maxBatchServings` | `6` | `1–6` | Maximum number of bottles allowed in one batch. |
| `batches.servingsPerVanillaReagent` | `3` | `1–3` | Servings covered per reagent step under the built-in Forge registry adapter (may narrow costlier, never cheaper than `3`). Rebuilds plan index. |
| `batches.fuelChargesPerBlazePowder` | `20` | `1–100` | Fuel charges granted per Blaze Powder in Kettle and Alembic burners. |
| `batches.allowWaterFluidFilling` | `true` | boolean | Allows water pipes or Water Buckets to fill empty Glass Bottles in an idle Kettle rail at `250 mB` per bottle. |
| `batches.allowAutomationInputs` | `true` | boolean | Enables hopper/pipe insertion into idle public station slots. |
| `batches.allowAutomationOutputs` | `true` | boolean | Enables hopper/pipe extraction from finished, unreserved output slots. |

### `[quality]` — Quality Bounds & Drinking Speed

| Key | Default | Allowed | Effect |
| --- | --- | --- | --- |
| `quality.maxBrewDurationSeconds` | `50` | `20–50` | Hard duration cap for legacy 1.1 Kettle sessions (hands-on batches follow reaction/workshop profiles). |
| `quality.qualityDurationMin` | `0.80` | `0.50–1.0` | Global floor clamping effect-policy minimum duration multipliers. Inverted `[min, max]` pairs fall back to `[0.80, 1.20]`. |
| `quality.qualityDurationMax` | `1.20` | `1.0–2.0` | Global ceiling clamping effect-policy maximum duration multipliers. Does not change the underlying `(200 + Q) / 250` slope. |
| `quality.qualityAffectsDrinkTime` | `true` | boolean | Toggles quality-based drinking speed changes (`36` ticks at Q `0`, `32` at `50`, `28` at `100`). |

### `[alembic]` — Purification, Coolant & Reclamation

| Key | Default | Allowed | Effect |
| --- | --- | --- | --- |
| `alembic.allowPurification` | `true` | boolean | Allows `3 → 2` (or `6 → 4`) purification jobs at the Alembic. |
| `alembic.purificationQualityCap` | `70` | `35–89` | Maximum quality reachable via Alembic purification (narrows recipe cap; never reaches Masterwork). |
| `alembic.maxPurificationsPerLineage` | `1` | `0–3` | Maximum number of times a batch lineage may be purified. |
| `alembic.allowReclamation` | `true` | boolean | Allows passive Alembic reclamation of unwanted potions into Spent Alchemical Salt and glass bottles. |
| `alembic.coolantCapacityMb` | `1000` | `0–16000` | Alembic coolant jacket capacity in mB. Setting `0` disables coolant storage and cost. |
| `alembic.coolantPerGroupMb` | `250` | `0–4000` | Coolant consumed per purification group of 3 potions (`0` removes coolant cost). |

### `[assistance]` — Server-Approved Accessibility Caps

| Key | Default | Allowed | Effect |
| --- | --- | --- | --- |
| `assistance.allowAssistedControls` | `true` | boolean | Whether the server honors client `requestAssist` requests. Assisted batches still earn the full `0–100` quality range. |
| `assistance.maxAssistTimeMultiplier` | `1.5` | `1.0–1.5` | Maximum cue-slowing multiplier approved for legacy 1.1 sessions (hands-on batches have no cue timer). |
| `assistance.maxAssistBandMultiplier` | `1.25` | `1.0–1.25` | Maximum widening factor for the Kettle's ideal heat band approved at batch start. |

### `[discovery]` — Recipe Discovery

| Key | Default | Allowed | Effect |
| --- | --- | --- | --- |
| `discovery.maxDiscoveryPairs` | `4096` | `0–65536` | Cap on `(potion × ingredient)` probes during discovery rebuilds for non-enumerable `IBrewingRecipe` classes. |
| `discovery.maxPlanSteps` | `8` | `1–8` | Maximum chained transformation steps in a single Kettle plan. |

### `[rewards]` — Villager Trades & XP

| Key | Default | Allowed | Effect |
| --- | --- | --- | --- |
| `rewards.enableVillagerTrades` | `false` | boolean | Enables cleric villager trade registrations for the Notebook, common reagents, and ordinary potions (existing villagers keep their generated offers). |
| `rewards.completionExperience` | `0` | `0–10` | Experience awarded per completed productive brew. Staging, practice, finishing, racks, and carriers grant none. |

### `[sessions]` — Reach, Attendance & Sync

| Key | Default | Allowed | Effect |
| --- | --- | --- | --- |
| `sessions.maxStationDistance` | `6.0` | `2.0–16.0` | Maximum reach in blocks for station work (working views close at `+1.5` blocks; intents refuse at `+1.0`; container menus allow `+2.0`). |
| `sessions.participantRange` | `8.0` | `3.0–32.0` | Distance in blocks within which the brewer or an assistant must remain for an active hands-on batch to keep running (~`2` seconds grace before auto-sealing). |
| `sessions.countInTicks` | `60` | `20–200` | Count-in ticks for legacy 1.1 sessions. |
| `sessions.inputBufferTicks` | `3` | `1–10` | Minimum playout buffer in ticks for legacy 1.1 sessions. |
| `sessions.maxInputBufferTicks` | `8` | `1–20` | Maximum latency-grown playout buffer for legacy 1.1 sessions. |
| `sessions.debugLogging` | `false` | boolean | Enables verbose adapter, plan, and session diagnostics in logs. |

### `[reagents]` — Operator Reagent Mappings & Built-In Compatibility

> Added in `1.4.1`. The world's effective `[reagents]` settings are **authoritative for every player** (including single-player) and synced cleanly to connected and late-joining clients without requiring clients to edit any files or install extra resource packs.

| Key | Default | Allowed | Effect |
| --- | --- | --- | --- |
| `reagents.mappings` | `[]` | List of mapping strings | Operator-defined mappings feeding the same validated `ProfileSelector` as datapacks: `"<item_or_#tag> = <family>[, <material_or_profile>][, cooling=<0..0.3>][, sensitivity=<0..2.0>][, priority=<int>][, override=<true\|false>]"`. Supports exact items, `#ns:tag` tags, built-in or custom `reaction_families` IDs, and preparation presets (`crystalline`, `fibrous`, `soft`, `brittle`, `liquid`, `none`) or existing reagent profile IDs. |
| `reagents.enableBuiltInCompat` | `true` | boolean | Enables Immersive Brewing's built-in `compat/<modid>/` reagent profiles, effect policies, brewing workshop profiles, Kettle infusion plans, and Alembic purification/reclamation recipes. Setting `false` switches off all built-in compat definitions and recipes while keeping your own datapacks and `reagents.mappings` active. |
| `reagents.disabledCompatMods` | `[]` | List of mod IDs | Skips built-in `compat/<modid>/` definitions and Kettle/Alembic compat recipes only for the listed mod IDs (e.g., `["apothecary"]`). |

#### Quick-Start Example: Map a Modded Ingredient in One Line
To add Mortar grinding and Kettle reaction handling for Alex's Mobs' Bear Fur (`alexsmobs:bear_fur`):
1. **Exact file:** `<world>/serverconfig/immersive_brewing-server.toml` *(or `defaultconfigs/immersive_brewing-server.toml` to seed newly created worlds)*.
2. **Exact edit:** Add under `[reagents]`:
   ```toml
   [reagents]
   	mappings = ["alexsmobs:bear_fur = dense_sediment, fibrous"]
   ```
3. **Apply:** Save the file. Forge reloads `immersive_brewing-server.toml` live while the server or single-player world is running (run `/reload` if you also added datapack recipes).
4. **Expected Mortar & Kettle behavior:**
   - **Apothecary's Mortar:** Accepts `alexsmobs:bear_fur` using the `fibrous` preparation preset (`press`, `grind`, `fold`, endpoint `0.55–0.75`), turning it into a `Prepared Reagent Kit` carrying your earned **Extraction (`E`)** score instead of staying unprofiled (`raw extraction 50`).
   - **Brewer's Kettle:** When brewing a real registered transformation that uses `alexsmobs:bear_fur` (such as Alex's Mobs' **Knockback Resistance** potion or a base potion), the Kettle runs the `immersive_brewing:dense_sediment` reaction (ideal heat `50%–66%`, broad bottom sweeps lift settled sediment).
5. **Confirm which mapping won:**
   ```
   /immersivebrewing profile alexsmobs:bear_fur
   ```
   Expected output confirms `immersive_brewing:serverconfig/mapping_0 (serverconfig:reagents.mappings[0]) via id selector, priority 1000`, preparation `fibrous`, and `reaction: ... -> family immersive_brewing:dense_sediment`.

#### Precedence, Overrides & Chemistry Boundary
- **Empty settings:** Leaving `mappings = []`, `enableBuiltInCompat = true`, and `disabledCompatMods = []` reproduces default behavior with zero synthetic profiles.
- **Exact selector precedence:** Config mappings enter the exact same selector resolver (`ProfileSelector`) as datapack `reagent_profiles`:
  1. `EXPLICIT` (`preparation_profile` named directly on an `immersive_brewing:infusion` recipe step) — **always highest**
  2. Operators with **`override=true`** in `reagents.mappings` (item ID overrides beat tag overrides, breaking ties by priority then generated ID `immersive_brewing:serverconfig/mapping_<index>`)
  3. **Recipe** layer (`recipes` selectors in datapacks)
  4. **Item ID** layer (`items` in datapacks and default `override=false` config mappings — default priority `1000` beats built-in compat `95–100` cleanly inside the ID layer)
  5. **Tag** layer (`tags` in datapacks and `#tag` config mappings without `override=true`)
  6. **Namespace** layer (`namespaces` in datapacks)
- **What wins on overlaps:** An exact item datapack profile beats a non-override `#tag` config mapping (`ID > TAG`), while `override=true` on a config mapping beats datapack recipe/ID/tag/namespace layers (unless a recipe step explicitly pins `preparation_profile`).
- **Preparation vs. Chemistry:** Mapping an item makes it grindable in the Mortar and defines how its Kettle reaction behaves, **without inventing recipes**. A Kettle step still requires a real transformation registered in the active brewing adapter (see `docs/examples/1.4.1/alternate_ingredient_guide.md` in the repository). Ready-to-copy server config and custom family files live under `docs/examples/1.4.1/custom_family_pack/`.

---

## Client Configuration (`immersive_brewing-client.toml`)

### `[controls]` — Input & Tool Behavior

| Key | Default | Allowed | Effect |
| --- | --- | --- | --- |
| `controls.toggleStir` | `false` | boolean | Tap the Work key (`Space`) to toggle working a held tool on/off instead of holding it. |
| `controls.togglePressure` | `false` | boolean | Toggle firm pestle pressure / bottom sweeping instead of holding Left-Click. |
| `controls.mouseStirring` | `true` | boolean | Held tools follow mouse cursor motion over the work surface (`false` restricts motion to keys + Work key). |
| `controls.reducedInput` | `false` | boolean | Single-key mode everywhere: converts every hold into a toggle so no action requires holding two inputs simultaneously. |
| `controls.holdToGrab` | `false` | boolean | Require holding Left-Click to keep a tool in hand (releasing returns it to rest). |
| `controls.toolSensitivity` | `1.0` | `0.25–3.0` | Scales held tool displacement per mouse/key movement. |
| `controls.toolDeadZone` | `0.0` | `0.0–0.2` | Minimum mouse movement fraction ignored before moving a held tool (steadies jitter). |
| `controls.toolSmoothing` | `0.35` | `0.0–0.9` | Visual smoothing lag on tool movement (cosmetic only; never delays server inputs). |

### `[workshop]` — Camera, Guidance, Hands & Poses

| Key | Default | Allowed | Effect |
| --- | --- | --- | --- |
| `workshop.cameraStyle` | `AUTO` | `AUTO`, `CLOSE_UP`, `INSTANT`, `EYE` | `CLOSE_UP` glides above the apparatus; `INSTANT` cuts immediately to the close-up; `EYE` keeps normal eye view. `AUTO` resolves to `EYE` if legacy `cameraMode = DIRECT`, `INSTANT` if `reducedMotion = true`, otherwise `CLOSE_UP`. |
| `workshop.cameraMode` | `FOCUS` | `FOCUS`, `DIRECT` | Legacy pre-1.2.0 option consulted only when `cameraStyle = AUTO` (`DIRECT` preserves eye-level view). |
| `workshop.cameraSeconds` | `0.35` | `0.2–0.6` | Glide duration in seconds for `CLOSE_UP` transitions. |
| `workshop.closeUpFov` | `44` | `35–55` | Preferred vertical FOV in degrees for the close-up camera (widens automatically on narrow windows up to `62°`). |
| `workshop.bodyAnimation` | `FULL` | `FULL`, `REDUCED`, `OFF` | Third-person player body poses via playerAnimator (`REDUCED` uses calmer poses, also enforced when `reducedMotion = true`). |
| `workshop.guidance` | `AUTO` | `AUTO`, `MINIMAL`, `GUIDED`, `DETAILED` | `MINIMAL`: part labels, refusals, urgent warnings; `GUIDED`: adds next action & first-use hints; `DETAILED`: adds numeric readings & full control list; `AUTO`: `DETAILED` if `numericDisplay = true`, else `GUIDED`. |
| `workshop.hands` | `ARMS` | `ARMS`, `TOOLS_ONLY` | `ARMS` renders your translucent player arm gripping tools/vessels; `TOOLS_ONLY` draws only the object. |
| `workshop.armOpacity` | `0.45` | `0.0–1.0` | Alpha opacity of workshop arms (`0.0` hidden to `1.0` opaque). |
| `workshop.mirrorTools` | `false` | boolean | Mirrors rests and held tools for a left-handed layout (server part targets remain identical). |
| `workshop.partHints` | `true` | boolean | Shows the short action label next to hovered/selected parts. |
| `workshop.partFill` | `false` | boolean | Adds a faint tint inside the hovered/selected part's outline (1.4.2+). Skipped automatically while an Iris/Oculus shader pack is active. |
| `workshop.tutorialStage` | `0` | `0–3` | Tracks first-use demonstrations seen (`0` resets; `3` means tool, burner, and dose all shown). |

### `[display]` — Accessibility, HUD & Visuals

| Key | Default | Allowed | Effect |
| --- | --- | --- | --- |
| `display.palette` | `STANDARD` | `STANDARD`, `HIGH_CONTRAST`, `COLORBLIND_SAFE` | Color palette for indicators and UI accents (text/shape cues always remain visible). |
| `display.largeMarkers` | `false` | boolean | Enlarges apparatus markers (`markerThickness = 3` vs `1`), increases meter pointer size (`4` vs `3` px), and upgrades hovered part outlines from corner brackets to full bounding-box outlines. |
| `display.reducedMotion` | `false` | boolean | Calms liquid/rig motion, disables screen shake, turns `AUTO` camera to `INSTANT`, and calms body poses. |
| `display.screenShake` | `false` | boolean | Optional subtle shake on boiling over / burner flares (overridden by `reducedMotion`). |
| `display.particleDensity` | `1.0` | `0.0–1.0` | Multiplier on station particle emission (`0` disables). |
| `display.animationIntensity` | `1.0` | `0.0–1.0` | Scales apparatus rig animation intensity. |
| `display.writtenCues` | `true` | boolean | Displays written reaction/texture cues next to stations. |
| `display.numericDisplay` | `false` | boolean | Shows numeric temperature, circulation, reaction %, texture %, coolant, and exact quality numbers. |
| `display.showTutorial` | `true` | boolean | Shows first-use demonstrations in working views (and help overlay on migrated 1.1 batches). |
| `display.stationNotices` | `true` | boolean | Renders readable station notices above the hotbar instead of the vanilla action bar. |
| `display.noticeSeconds` | `6` | `2–30` | Duration in seconds each station notice stays on screen. |
| `display.pinnedHudAnchor` | `RIGHT` | `LEFT`, `RIGHT` | Screen edge for the Notebook's pinned recipe checklist HUD. |
| `display.pinnedHudYOffset` | `0` | `-120–120` | Vertical pixel offset for the pinned checklist HUD. |
| `display.pinnedHudCompact` | `false` | boolean | Shows compact icon + count rows only in the pinned HUD. |
| `display.pinnedHudHideWhileScreenOpen` | `true` | boolean | Hides the pinned HUD when another GUI screen is open. |
| `display.inspectionHints` | `true` | boolean | Shows fallback block inspection status when Jade is not installed. |
| `display.notebookClassic` | `false` | boolean | Opens the operational workspace screen (`NotebookScreen`) directly on Notebook use instead of the Patchouli book. |

### `[sound]` & `[assistance]`

| Key | Default | Allowed | Effect |
| --- | --- | --- | --- |
| `sound.apparatusVolume` | `1.0` | `0.0–1.0` | Volume multiplier for boiling, grinding, swirling, and condensate audio. |
| `sound.cueVolume` | `1.0` | `0.0–1.0` | Volume multiplier for addition, warning, and completion cues. |
| `assistance.requestAssist` | `false` | boolean | Requests server-capped heat band widening (and cue slowing in 1.1 batches) when setting out a batch. |
| `assistance.assistTime` | `1.25` | `1.0–1.5` | Requested timing multiplier (legacy 1.1 sessions only). |
| `assistance.assistBand` | `1.15` | `1.0–1.25` | Requested Kettle ideal heat-band widening multiplier. |

---

## Common Configuration (`immersive_brewing-common.toml`)

| Key | Default | Allowed | Effect |
| --- | --- | --- | --- |
| `integrations.smithing` | `true` | boolean | Enables the **Immersive Smithing** iron paddle recipe (disables crafting fallback when Immersive Smithing is loaded). |
| `integrations.tanning` | `true` | boolean | Enables the **Immersive Tanning** Strapped Batch Carrier recipe (`#forge:leather` on `1.20.1`; `#c:leathers` on `1.21.1`). |
| `integrations.enchanting` | `true` | boolean | Allows wooden and iron brewing paddles to accept **Unbreaking** and **Mending** at enchanting tables, anvils, and Immersive Enchanting / Immersive Enchantment rituals. |

---

## Preset Snippets

### Artisan Preset (Pure Manual Workshop, Vanilla Stands Intact)
In `<world>/serverconfig/immersive_brewing-server.toml`:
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

### Relaxed Controls Preset (One-Key Toggles, High Contrast, Band Assistance)
In `config/immersive_brewing-client.toml`:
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
screenShake = false
writtenCues = true
stationNotices = true

[assistance]
requestAssist = true
assistTime = 1.5
assistBand = 1.25
```
