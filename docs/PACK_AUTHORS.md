# Pack Author Guide

Everything Immersive Brewing knows about potions, reagents, reactions, effect scaling, and hands-on station tuning is data-driven. Pack makers can add plans for third-party potions, tune Mortar preparation and Kettle reaction feel, allow or block quality scaling on modded effects, exclude items/recipes/adapters, and restyle client visuals—all with standard datapacks and resource packs (**`pack_format`: `15`** for Forge `1.20.1` using `recipes/` and `tags/items/`, or **`48`** for NeoForge `1.21.1` using `recipe/`, `tags/item/`, `neoforge:conditions`, `#c:*` tags, and `"result": {"id": ..., "components": ...}`).

> **Core rule:** Data describes and tunes transformations—it never invents potion chemistry. Every Kettle infusion step is verified against its live brewing adapter (built-in `immersive_brewing:forge_registry`, backed by Forge's `BrewingRecipeRegistry` on `1.20.1` or `PotionBrewing` / `RegisterBrewingRecipesEvent` on `1.21.1`) at world load and `/reload`.

For Java integrations (`BrewingAdapter`, `IEffectQualityHandler`, queries, and Forge & NeoForge events), see [API.md](API.md).

---

## Sample `pack.mcmeta`

Use `pack_format: 15` for Forge `1.20.1`, `pack_format: 48` for NeoForge `1.21.1`, or `supported_formats: [15, 48]` for shared packs:

```json
{
  "pack": {
    "description": "Custom Immersive Brewing pack overrides",
    "pack_format": 15,
    "supported_formats": [15, 48]
  }
}
```

---

## Customization Paths & Reload Behavior

| Kind | Forge `1.20.1` Path | NeoForge `1.21.1` Path | Side | Reload Trigger |
| --- | --- | --- | --- | --- |
| **Infusion plan** | `data/<ns>/recipes/<path>.json` (`type: immersive_brewing:infusion`) | `data/<ns>/recipe/<path>.json` | Datapack | `/reload` |
| **Kettle non-potion item output** | `data/<ns>/immersive_brewing/kettle_outputs/<path>.json` *(paired with `"adapter": "immersive_brewing:datapack_output"`)* | Same *(paired with `data/<ns>/recipe/<path>.json`)* | Datapack | `/reload` |
| **Purification recipe** | `data/<ns>/recipes/<path>.json` (`type: immersive_brewing:distillation`) | `data/<ns>/recipe/<path>.json` | Datapack | `/reload` |
| **Reclamation recipe** | `data/<ns>/recipes/<path>.json` (`type: immersive_brewing:reclamation`) | `data/<ns>/recipe/<path>.json` | Datapack | `/reload` |
| **Tipped arrow override** | `data/minecraft/recipes/tipped_arrow.json` | `data/minecraft/recipe/tipped_arrow.json` | Datapack | `/reload` |
| **Reaction family** | `data/<ns>/immersive_brewing/reaction_families/<name>.json` | Same | Datapack | `/reload` |
| **Reagent profile** | `data/<ns>/immersive_brewing/reagent_profiles/<path>.json` | Same | Datapack | `/reload` |
| **Brew profile** | `data/<ns>/immersive_brewing/brew_profiles/<path>.json` | Same | Datapack | `/reload` |
| **Workshop profile** | `data/<ns>/immersive_brewing/workshop_profiles/{preparation,brewing,distillation}/<path>.json` | Same | Datapack | `/reload` |
| **Effect policy** | `data/<ns>/immersive_brewing/effect_policies/<path>.json` | Same | Datapack | `/reload` |
| **Exclusions** | `data/<ns>/immersive_brewing/exclusions/<path>.json` | Same | Datapack | `/reload` |
| **Item tags** | `data/<ns>/tags/items/*.json` | `data/<ns>/tags/item/*.json` | Datapack | `/reload` |
| **Presentation profile** | `assets/<ns>/immersive_brewing/presentation/<path>.json` | Same | Resource pack | `F3 + T` |
| **Reagent arrival table** | `assets/immersive_brewing/immersive_brewing/presentation/reagents.json` | Same | Resource pack | `F3 + T` |
| **GeckoLib apparatus rigs** | `assets/immersive_brewing/{geo,animations}/<rig>.*` and authored `textures/block/station_{kettle,alembic,mortar,rack}.png` (1.5.0+; legacy `textures/rig/` retired) | Same | Resource pack | `F3 + T` |
| **playerAnimator clips** | `assets/immersive_brewing/player_animation/<clip>[_reduced].json` | Resource pack | `F3 + T` |
| **Brewer's Notebook** | `assets/immersive_brewing/patchouli_books/brewers_notebook/...` & `lang/*.json` | Resource pack | `F3 + T` |
| **Ponder scenes & captions** | `assets/immersive_brewing/ponder/<name>.nbt` & `lang/*.json` | Resource pack | `F3 + T` |

### Limits & Atomic Reload Rules
- Definition IDs are `<ns>:<path>`. Up to **`2048`** files per definition kind and **`256`** entries per list are loaded.
- Every definition file requires `"schema_version": 1` (higher versions fail to load). Unknown fields log a warning and are ignored; explicitly invalid/rejected fields fail the file.
- Definition files support Forge `conditions` (`forge:mod_loaded`) on `1.20.1` and NeoForge `neoforge:conditions` (`neoforge:mod_loaded`) on `1.21.1`. When a condition fails, the file is skipped silently.
- **First load:** Invalid files are skipped and logged; valid definitions activate.
- **`/reload`:** The full definition set validates atomically. If any file is invalid, the **entire previous dataset stays active** and errors are logged. Otherwise, the new dataset swaps in atomically and syncs to clients.
- **Active jobs during `/reload`:** Hands-on batches keep running with their snapshotted setup and re-check recipe completion at finish (holding for recovery if invalidated rather than rerolling). Legacy 1.1 sessions seal cleanly before reloading.
- Inspect active results anytime with `/immersivebrewing report`, `/immersivebrewing recipe <id>`, `/immersivebrewing profile <item>`, and `/immersivebrewing explain`.

---

## Datapack Schemas & Inline Examples

Complete runnable examples for `1.4.1+` (ready-to-copy `immersive_brewing-server.toml`, self-contained `custom_family_pack/`, and `alternate_ingredient_guide.md`) live in the repository under `docs/examples/1.4.1/`.

### 0. Reaction Families (`reaction_families`)

Place in `data/<ns>/immersive_brewing/reaction_families/<name>.json`. A custom family becomes a first-class resource ID (`<ns>:<name>`) selectable from `workshop_profiles` (`kind: "brewing"`) and `[reagents].mappings` in `immersive_brewing-server.toml` while keeping existing bare built-in preset names (`generic`, `light_foam`, `dense_sediment`, `delicate_shimmer`, `magma_streaks`, `suspended_bubbles`, `dark_whorls`, `aligning_glints`, `floating_motes`), the 4 additional shipped data families (`immersive_brewing:arcane_resonance`, `immersive_brewing:crystalline_bloom`, `immersive_brewing:viscous_ichor`, `immersive_brewing:volatile_spores`), and older packs unchanged.

```json
{
  "schema_version": 1,
  "preset": "suspended_bubbles",
  "visual_preset": "floating_motes",
  "accent": "#5AB89C",
  "display_name": "Gentle Eddies",
  "cue": "Soft slow eddies lift best near the surface with calm heat.",
  "temperature": { "ideal": [0.44, 0.58] },
  "dose_kick": 0.16,
  "agitation": {
    "calm_ceiling": 0.44,
    "overstir_gain": 1.15,
    "minimum_circulation": 0.08,
    "still_gain": 0.12,
    "incorporation_rate": 0.72,
    "posture": "surface",
    "posture_weight": 0.60
  },
  "heat_response": { "onset": 0.66, "growth": 0.45, "decay": 0.35 },
  "settling": { "rest_decay": 0.42, "rest_seconds": 3.5 }
}
```

| Field | Bounds / Default | Effect on Simulation & Cues |
| --- | --- | --- |
| `schema_version`, `conditions` | `1`, optional `conditions` (`1.20.1`) / `neoforge:conditions` (`1.21.1`) | Standard reload validation and conditional loading. |
| `preset` | One of the 9 built-in names (default `"generic"`) | Supplies default curves for any omitted tuning block. |
| `visual_preset` | One of the 9 built-in names (default `preset`) | Built-in client visual fallback used when no custom resource-pack `presentation` overrides it. |
| `accent` | `#RRGGBB` string (optional) | Hex tint applied directly to built-in Kettle visuals on unmodified clients. |
| `display_name` | Non-empty string (`1..80` chars) | Readable family name shown in client cues, guidance, and `/immersivebrewing profile`. |
| `cue` | Non-empty string (`1..180` chars) | Written actionable cue shown in the Kettle view (`writtenCues`), keyboard/reduced-motion/reduced-particle play, and client diagnostics even without custom textures/particles. |
| `temperature.ideal` | `[low, high]` in `0.20..0.95` (`span >= 0.06`) | Default ideal Kettle heat band inherited whenever a brewing workshop profile omits `temperature.ideal`. |
| `dose_kick` | `0.0..0.85` (default `preset.kick`) | Immediate disturbance added when each reagent dose drops into the Kettle. |
| `agitation.calm_ceiling` | `0.15..0.85` (default `0.50`) | Circulation threshold above which over-stirring adds agitation trouble. |
| `agitation.overstir_gain` | `0.0..2.0` (default `0.85`) | How sharply stirring above `calm_ceiling` builds agitation trouble. |
| `agitation.minimum_circulation` | `0.0..0.45`, `<= calm_ceiling - 0.08` (default `0.0`) | Minimum stirring circulation needed during `REACTING` before stillness adds sediment/streak trouble. |
| `agitation.still_gain` | `0.0..0.40` (default `0.14` if min > 0) | Trouble buildup rate when under-stirring below `minimum_circulation`. |
| `agitation.incorporation_rate` | `0.08..1.5` (default `0.55`) | Base dissolution rate when stirring cleanly inside the calm band. |
| `agitation.posture`, `agitation.posture_weight` | `"either"`, `"bottom"`, `"surface"` (`0.0..0.85`) | Favors surface folding (`"surface"`) or bottom sweeping (`"bottom"`), scaling effective incorporation and over-stir headroom. |
| `heat_response.onset`, `growth`, `decay` | `0.55..0.95`, `0.05..1.5`, `0.15..1.0` | Heat threshold above which overheating builds trouble, buildup rate, and decay rate below onset. |
| `settling.rest_decay`, `rest_seconds` | `0.08..1.0` (default `0.30`), `1.0..10.0` | Trouble calm-down rate at rest (strictly positive so every accepted family can settle and finish) and default rest duration. |

**Precedence with Workshop Profiles:** Inside `workshop_profiles/brewing/<path>.json`, omitting `temperature.ideal`, `temperature.workable`, or `treatment.rest_seconds` inherits those values directly from the referenced `ReactionFamilyDefinition`; setting explicit `temperature` or `treatment.rest_seconds` on the workshop profile overrides the family default (`workable` always widens to contain `ideal`).

### 1. Infusion Plans (`immersive_brewing:infusion`)

Place in `data/<ns>/recipes/<path>.json` (`1.20.1`) or `data/<ns>/recipe/<path>.json` (`1.21.1`).

```json
{
  "type": "immersive_brewing:infusion",
  "schema_version": 1,
  "adapter": "immersive_brewing:forge_registry",
  "input": {
    "item": "minecraft:potion",
    "potion": "minecraft:awkward",
    "match": "canonical"
  },
  "steps": [
    {
      "reagent": { "item": "minecraft:sugar" },
      "phase": "infuse",
      "role": "effect",
      "preparation_profile": "immersive_brewing:sugar"
    }
  ],
  "expected_output": {
    "item": "minecraft:potion",
    "potion": "minecraft:swiftness"
  },
  "batch": {
    "max_servings": 6,
    "servings_per_reagent": 3
  },
  "brew_profile": "immersive_brewing:light_foam"
}
```

**Generic container conversion example** (`Potion → Splash Potion`):

```json
{
  "type": "immersive_brewing:infusion",
  "schema_version": 1,
  "adapter": "immersive_brewing:forge_registry",
  "input": {
    "item": "minecraft:potion",
    "match": "item"
  },
  "steps": [
    {
      "reagent": { "item": "minecraft:gunpowder" },
      "phase": "settle",
      "role": "container"
    }
  ],
  "expected_output": {
    "item": "minecraft:splash_potion",
    "potion": "same"
  },
  "batch": {
    "max_servings": 6,
    "servings_per_reagent": 3
  }
}
```

| Field | Status | Meaning |
| --- | --- | --- |
| `adapter` | Accepted | Adapter ID; default `immersive_brewing:forge_registry`. |
| `input.item` | Required | Input container item ID. |
| `input.potion` | Optional | Required Potion ID. |
| `input.match` | Accepted | `canonical` (default when `potion` is set: item, potion, and tags match plain potion except `display`), `potion` (item + potion ID; allows extra tags), or `item` (default without `potion`: any potion in that container). |
| `steps` | Required | `1–8` steps applied in order (`maxPlanSteps` also caps chained paths). |
| `steps[].reagent` | Required | Standard `Ingredient` (`item` or `tag`). Up to `16` non-excluded items are tested; all must produce the same result. |
| `steps[].phase` | Required | `bloom`, `infuse`, or `settle`. |
| `steps[].role` | Accepted | `base`, `effect`, `corruption`, `modifier`, or `container`. Defaults: `base` (`bloom`), `effect` (`infuse`), `modifier` (`settle`). `effect`/`corruption` generate a new score; `modifier`/`container` keep input extraction and cap quality at input's score. |
| `steps[].preparation_profile` | Optional | Explicit reagent profile ID for this step (highest precedence). |
| `expected_output.item` | Required | Output container item ID. |
| `expected_output.potion` | Optional | Output potion ID, `"same"` (for container conversions), or omitted for any potion. |
| `expected_output.match` | Reserved | Parsed; outputs compare by item and potion. |
| `batch.max_servings` | Accepted | `1–6` (default `6`; server `maxBatchServings` narrows). |
| `batch.servings_per_reagent` | Accepted | `1–6` (default `3`; capped by adapter policy—can only make a plan costlier). |
| `brew_profile` | Optional | Brew profile ID; defaults to the last effect step's reagent profile, else `immersive_brewing:generic`. |
| `conditions` | Optional | Load conditions (`"conditions"` with `forge:*` on `1.20.1`; `"neoforge:conditions"` with `neoforge:*` on `1.21.1`). |

> **Loose input rule:** Plain `BrewingRecipe` / `PotionBrewing` entries whose `getInput()` names a specific potion brew **only** that exact potion at the Kettle (never unrelated potions in the same container). Quick container finishing activates only when every step is a server-proven vanilla `Potion → Splash` or `Splash → Lingering` conversion preserving canonical potion identity.

---

### 1b. Pack-Authored Non-Potion Kettle Item Outputs (`kettle_outputs` + `immersive_brewing:datapack_output`)

Standard `immersive_brewing:forge_registry` infusion plans verify every step against the loader's live brewing registry (including custom-bottle registry transforms such as Alex's Mobs bottles or Floral Tonics), while Alembic **Reclamation** (`immersive_brewing:reclamation`) already outputs configurable non-potion items (`result: { item, count: 1..4 }`). When pack authors want the **Brewer's Kettle** itself to produce an ordinary non-potion item that is **not** registered on vanilla Brewing Stands, add an explicit two-file pair:

1. **Output rule (`data/<ns>/immersive_brewing/kettle_outputs/<name>.json`, `schema_version: 1`):**

```json
{
  "schema_version": 1,
  "priority": 0,
  "input": {
    "item": "minecraft:potion",
    "potion": "minecraft:awkward",
    "match": "canonical"
  },
  "reagent": {
    "item": "minecraft:prismarine_crystals"
  },
  "result": {
    "item": "minecraft:experience_bottle",
    "count": 1
  },
  "remainder": {
    "item": "immersive_brewing:spent_alchemical_salt",
    "count": 2
  },
  "batch": {
    "servings_per_reagent": 3,
    "max_servings": 6,
    "reagents_per_application": 1
  },
  "quality_mode": "neutral"
}
```

2. **Opt-in infusion plan (`data/<ns>/recipes/<path>.json` on `1.20.1`, or `data/<ns>/recipe/<path>.json` on `1.21.1`):**

```json
{
  "type": "immersive_brewing:infusion",
  "schema_version": 1,
  "adapter": "immersive_brewing:datapack_output",
  "input": {
    "item": "minecraft:potion",
    "potion": "minecraft:awkward",
    "match": "canonical"
  },
  "steps": [
    {
      "reagent": { "item": "minecraft:prismarine_crystals" },
      "phase": "infuse",
      "role": "base"
    }
  ],
  "expected_output": {
    "item": "minecraft:experience_bottle"
  },
  "batch": {
    "max_servings": 6,
    "servings_per_reagent": 3
  },
  "brew_profile": "immersive_brewing:crystalline_bloom"
}
```

| `kettle_outputs` Field | Bounds / Default | Semantics & Safety Rules |
| --- | --- | --- |
| `schema_version`, `conditions` | `1`, optional `conditions` (`1.20.1`) / `neoforge:conditions` (`1.21.1`) | Atomic reload validation; higher schema versions fail cleanly. |
| `priority` | `-1000..1000` (default `0`) | Breaks overlaps when two `kettle_outputs` rules match the same input + reagent; equal-priority overlaps log a warning and pick the lowest ID. |
| `input` | `{ item, potion?, match: "canonical"\|"potion" }` | Wildcard `"match": "item"` and arbitrary `nbt`/`tag`/`components` are **rejected**. |
| `reagent` | Standard `Ingredient` object or array | Must resolve to `1..16` items (ingredients expanding past `16` items log a warning and mark dependent plans `UNSUPPORTED`). |
| `result` | `{ item, count: 1, potion?, custom_model_data?: 0..16777215 }` | **Per-serving output:** each reserved Kettle `RACK` slot (`slotLimit == 1`) converts `1` input bottle into `1` `result.item` (`count > 1` is rejected). Arbitrary `nbt`/`tag`/`components` are **denied**; `result.potion` is allowed only on `PotionItem`/`TippedArrowItem`. |
| `remainder` | Optional `{ item, count: 1..4 }` | **Pooled per-application byproduct:** multiplied by `ceil(servings / servings_per_reagent)` and pooled alongside any crafting container remainders into the Kettle's 3-slot `BYPRODUCT` basket. Preflighted via `OutputPlacement` before starting and before finalizing (`output_blocked` holds in `RECOVERY` without dropping overflow). |
| `batch` | `{ servings_per_reagent: 1..6, max_servings: 1..6, reagents_per_application: 1..8 }` | Defaults `3`, `6`, `1`. Consumes `ceil(servings / servings_per_reagent) * reagents_per_application` reagents and `ceil(servings / servings_per_reagent)` fuel charges once. |
| `quality_mode` | `"neutral"` (default) or `"metadata_only"` | `"neutral"` omits `BrewingMetadata` so ordinary items stack cleanly with vanilla items while still recording station `lastResult`, journal history, XP, and milestones once; `"metadata_only"` records `BrewingMetadata` for inspection without scaling effects. |

- **Default-denied privileged & container items:** `KettleOutputDefinition` rejects `minecraft:air`, `SpawnEggItem`, operator/debug items (`CommandBlock`, `StructureBlock`, `JigsawBlock`, `BarrierBlock`, `LightBlock`, `GameMasterBlockItem`, `DebugStickItem`, `KnowledgeBookItem`), `ShulkerBoxBlock`, `BundleItem`, `BatchCarrierItem`, `RecoveryBatchItem`, `#immersive_brewing:carrier_excluded`, items with `canFitInsideContainerItems() == false`, and any stack exposing an item-handler capability.
- **Zero interference with Brewing Stands, contextual discovery, or Carrier storage:** `DatapackOutputAdapter.applies(...)` always returns `false` (no accidental tray wildcard discovery), `PlanIndex.coverage()` never adds `immersive_brewing:datapack_output` steps to `REPLACE_COVERED` stand blocking, and ordinary output items are **not** auto-tagged `#immersive_brewing:carrier_storable` unless explicitly added to that tag.
- **Diagnostics:** `/immersivebrewing report` lists active `kettle outputs` and any rejected/conflicting definitions; JEI labels these routes `Item output (craftsmanship recorded)` instead of showing fake potion-duration scaling.

---

### 2. Purification (`immersive_brewing:distillation`)

Place in `data/<ns>/recipes/<path>.json` (`1.20.1`) or `data/<ns>/recipe/<path>.json` (`1.21.1`).

```json
{
  "type": "immersive_brewing:distillation",
  "schema_version": 1,
  "input": {
    "items": [
      "minecraft:potion",
      "minecraft:splash_potion",
      "minecraft:lingering_potion"
    ],
    "potion_namespaces": ["examplemod"],
    "exclude_potions": ["examplemod:unpurifiable_brew"],
    "requires_effects": true
  },
  "group_size": 3,
  "yield": 2,
  "fuel_charges": 1,
  "quality_cap": 70,
  "container": {
    "item": "minecraft:glass_bottle"
  }
}
```

| Field | Status | Meaning |
| --- | --- | --- |
| `input.items` | Required | Container items accepted (at least one). |
| `input.potions` / `input.potion_namespaces` | Optional | Accepted potion IDs / namespaces (if neither given, any potion matching container is accepted). |
| `input.exclude_potions` | Optional | Potion IDs explicitly blocked. |
| `input.requires_effects` | Accepted | Default `true`: excludes potions with empty effects (e.g., Water, Awkward). |
| `group_size` | Accepted | `2–6` (default `3`; up to `2` groups per Alembic run). |
| `yield` | Accepted | `1–6` (default `2`; must be strictly less than `group_size`). |
| `fuel_charges` | Accepted | `1–20` per group (default `1`). |
| `quality_cap` | Accepted | `35–89` (default `70`; narrowed by server `purificationQualityCap`). |
| `container` | Required | `{ "item": "..." }` returned per sacrificed bottle (`group_size - yield`). |

---

### 3. Reclamation (`immersive_brewing:reclamation`)

Place in `data/<ns>/recipes/<path>.json` (`1.20.1`) or `data/<ns>/recipe/<path>.json` (`1.21.1`). *(On NeoForge `1.21.1`, standard crafting/station outputs use `"result": { "id": ..., "components": ... }`—e.g. `data/minecraft/recipe/tipped_arrow.json` or `strapped_batch_carrier.json`; reclamation recipes still accept `"result": { "item": "...", "count": 1 }`.)*

```json
{
  "type": "immersive_brewing:reclamation",
  "schema_version": 1,
  "input": {
    "items": [
      "minecraft:potion",
      "minecraft:splash_potion",
      "minecraft:lingering_potion"
    ],
    "potion_namespaces": ["examplemod"],
    "requires_effects": false
  },
  "group_size": 3,
  "result": {
    "item": "immersive_brewing:spent_alchemical_salt",
    "count": 1
  },
  "container": {
    "item": "minecraft:glass_bottle"
  },
  "fuel_charges": 1,
  "duration_ticks": 200
}
```

| Field | Status | Meaning |
| --- | --- | --- |
| `input` | Required | Same schema as distillation (`requires_effects` defaults to `true` unless set `false`). |
| `group_size` | Accepted | `1–6` (default `3`). |
| `result` | Required | `{ "item": "...", "count": 1..4 }` yielded per group. |
| `container` | Required | `{ "item": "..." }` returned per consumed potion. |
| `fuel_charges` | Accepted | `0–20` per group (default `1`). |
| `duration_ticks` | Accepted | `20–1200` (default `200`, i.e., `10s`; runs passively). |

---

### 4. Reagent Profiles

Place in `data/<ns>/immersive_brewing/reagent_profiles/<path>.json`.

```json
{
  "schema_version": 1,
  "conditions": [
    { "type": "forge:mod_loaded", "modid": "forge" }
  ],
  "priority": 50,
  "selector": {
    "items": ["minecraft:cookie"]
  },
  "preparation": {
    "mode": "soft",
    "duration_ticks": 220,
    "endpoint": [0.50, 0.70],
    "pressure_limit": 0.55,
    "overwork_threshold": 0.80
  },
  "reaction": {
    "profile": "example_brewing:calm_foam",
    "addition_cooling": 0.06,
    "foam_sensitivity": 0.8
  }
}
```

| Field | Status | Meaning |
| --- | --- | --- |
| `priority` | Accepted | `-100000` to `100000` (default `0`); highest wins within a selector layer. |
| `selector` | Required | `{ items, tags, namespaces, recipes }` (non-empty). |
| `preparation` | Optional | If omitted (or `mode: "none"`), Mortar refuses the item and Kettle uses raw extraction `50`. |
| `preparation.mode` | Accepted | `crystalline`, `fibrous`, `soft`, `brittle`, `liquid`, or `none`. |
| `preparation.duration_ticks` | Accepted | `100–400` (default `240`). |
| `preparation.endpoint` | Required *(if prep)* | `[low, high]` within `0.05–0.95`. |
| `preparation.pressure_limit` | Accepted | `0.1–1.0` (default `0.70`). |
| `preparation.overwork_threshold` | Accepted | `0.06–0.99` above endpoint high (default `min(0.97, high + 0.08)`). |
| `reaction.profile` | Accepted | Existing brew profile ID used when this reagent sets the reaction. |
| `reaction.addition_cooling` | Accepted | `0–0.3` (default `0.06`). |
| `reaction.foam_sensitivity` | Accepted | `0–2.0` (default `1.0`; alias `sensitivity`). |

---

### 5. Brew Profiles

Place in `data/<ns>/immersive_brewing/brew_profiles/<path>.json`.

```json
{
  "schema_version": 1,
  "infuse": {
    "signature": "light_foam",
    "heat_band": [0.44, 0.60],
    "circulation_band": [0.24, 0.50],
    "initial_trouble": 0.1
  },
  "bloom": {
    "signature": "bloom_simmer",
    "heat_band": [0.48, 0.62],
    "circulation_band": [0.08, 0.40]
  },
  "disturbances": ["cold_draft"],
  "inertia": 1.1,
  "presentation": {
    "accent": "#78B8A0",
    "particle": "mote"
  }
}
```

- `infuse` is required; `bloom` and `settle` are optional.
- `<phase>.signature`: `none`, `bloom_simmer`, `settle_clear`, `light_foam`, `dense_sediment`, `delicate_shimmer`, `magma_streaks`, `suspended_bubbles`, `dark_whorls`, `aligning_glints`, `floating_motes`.
- `<phase>.heat_band` (`>= 0.06` wide) and `<phase>.circulation_band` (`>= 0.10` wide) in `0..1`.
- `inertia`: `0.5–2.0` (default `1.0`).
- `presentation.accent`: `#RRGGBB`; `presentation.particle`: `steam`, `foam`, `bubble`, `glint`, or `mote`.
- Without a custom **Brewing Workshop Profile**, hands-on batches automatically translate `infuse.signature`, `infuse.heat_band`, and `inertia`.

---

### 6. Workshop Profiles (Hands-On Station Tuning)

Place in `data/<ns>/immersive_brewing/workshop_profiles/{preparation,brewing,distillation}/<path>.json`.

**Preparation (`"kind": "preparation"`):**
```json
{
  "schema_version": 1,
  "kind": "preparation",
  "priority": 100,
  "selector": { "items": ["minecraft:sugar"] },
  "source_profile": "immersive_brewing:sugar",
  "material": "crystalline",
  "work": {
    "operations": ["press", "grind", "fold"],
    "required_work": 1.0,
    "max_work_per_tick": 0.05,
    "useful_effort": [0.25, 0.70],
    "endpoint": [0.60, 0.78],
    "overwork_starts": 0.86
  }
}
```
- `material`: `crystalline`, `fibrous`, `soft`, `brittle`, `liquid`.
- `work.operations`: `1–4` of `press`, `grind`, `fold`, `sweep` (omitting `press` makes the bowl refuse presses, like `liquid`).
- `work.required_work`: `0.25–4.0` (default `1.0`); `work.max_work_per_tick`: `0.005–0.2` (default `0.05`).
- `work.useful_effort`: `[low, high]` in `0.05–1.0` (`>= 0.05` wide); `work.endpoint`: `[low, high]` in `0.05–0.95` (`>= 0.04` wide); `work.overwork_starts`: `0.06–0.99`.
- **Prep profiles only refine a preparable reagent (1.4.1+).** A preparation workshop profile applies only when the item's resolved **reagent profile** has its own `preparation` block; it never makes an otherwise unprepared reagent preparable (the mortar then reports it as unprofiled). A selector-based prep profile that sets `source_profile` applies only to items resolving to that reagent profile; leave `source_profile` out to tune every matching preparable reagent.

**Brewing (`"kind": "brewing"`):**
```json
{
  "schema_version": 1,
  "kind": "brewing",
  "target": "immersive_brewing:light_foam",
  "reaction": "light_foam",
  "temperature": {
    "ideal": [0.46, 0.60],
    "workable": [0.34, 0.74],
    "inertia": 1.0
  },
  "treatment": {
    "step_seconds": 9.0,
    "rest_seconds": 3.0
  },
  "presentation": "immersive_brewing:brewing/light_foam"
}
```
- `target`: Brew profile ID (`priority` breaks ties).
- `reaction`: Built-in bare family name or `<ns>:<name>` custom family ID from `reaction_families/` (default `generic`).
- `temperature.ideal`: Optional `0.2–0.95` (`>= 0.06` wide; inherits from `reaction` family when omitted); `temperature.workable`: Optional `0.15–0.98` containing `ideal` (derived around `ideal` when omitted); `inertia`: `0.5–2.0`.
- `treatment.step_seconds`: `3–30` (default `9.0`); `treatment.rest_seconds`: Optional `1–10` (inherits from `reaction` family when omitted).
- `presentation`: Optional resource-pack presentation profile ID.

**Distillation (`"kind": "distillation"`):**
```json
{
  "schema_version": 1,
  "kind": "distillation",
  "target": "immersive_brewing:distillation/vanilla_potions",
  "fractions": [0.20, 0.78],
  "run_seconds": 27.0
}
```
- `target`: Distillation recipe ID.
- `fractions`: `[heads_end, tails_start]` in `0.08–0.92` (`heads_end <= 0.40`, `tails_start - heads_end >= 0.25`).
- `run_seconds`: `10–60` (default `27.0`).

---

### 7. Effect Policies

Place in `data/<ns>/immersive_brewing/effect_policies/<path>.json`.

```json
{
  "schema_version": 1,
  "priority": 200,
  "effects": ["minecraft:speed", "examplemod:haste_aura"],
  "quality_mode": "duration",
  "minimum_multiplier": 0.8,
  "maximum_multiplier": 1.2,
  "allow_amplifier_change": false,
  "allow_infinite_duration_change": false
}
```
- Selector uses top-level `effects`, `tags`, `namespaces` (at least one required; `recipes` is rejected).
- `quality_mode`: `duration` (default) or `metadata_only`.
- `minimum_multiplier`: `0–1` (default `0.80`; clamped up by server `qualityDurationMin`); `maximum_multiplier`: `1–4` (default `1.20`; clamped down by server `qualityDurationMax`).
- Setting `allow_amplifier_change: true` or `allow_infinite_duration_change: true` **rejects the file**.

---

### 8. Exclusions

Place in `data/<ns>/immersive_brewing/exclusions/<path>.json`. All exclusion files merge together and always override selectors.

```json
{
  "schema_version": 1,
  "items": ["minecraft:phantom_membrane"],
  "item_tags": ["#forge:mushrooms"],
  "recipes": ["immersive_brewing:infusion/potion/awkward__sugar"],
  "effect_policies": ["immersive_brewing:compat/apothecary"],
  "adapters": []
}
```
*(Use `"#c:mushrooms"` on NeoForge `1.21.1`.)*

---

## Selectors & Precedence

A selector requires **all** present kinds (AND) and **any** entry inside a list (OR). The most specific selector layer wins:

1. **Explicit** (`preparation_profile` on a recipe step, or `source_profile` on a workshop prep profile)
2. **Operator Config Override** (`override=true` entries in `immersive_brewing-server.toml` `[reagents].mappings`: item IDs before `#tag` selectors)
3. **Recipe** (`recipes`, reagent profiles only)
4. **ID** (`items` or `effects`, plus non-override exact-item `reagents.mappings` at default priority `1000`)
5. **Tag** (`tags`, plus non-override `#tag` `reagents.mappings`)
6. **Namespace** (`namespaces`)
7. **Fallback** (built-in default)

Inside the same layer, higher `priority` wins; ties resolve to the lexicographically smallest ID (`/immersivebrewing profile` reports ties and config provenance). Profiles never merge field-by-field.

---

## Tags & Load Conditions

### Item Tags (`data/immersive_brewing/tags/items/*.json` on `1.20.1`, `data/immersive_brewing/tags/item/*.json` on `1.21.1`)

| Tag | Purpose |
| --- | --- |
| `immersive_brewing:burner_fuel` | Items accepted as burner fuel in Kettle & Alembic (default: `minecraft:blaze_powder`). |
| `immersive_brewing:brewing_paddles` | Items accepted in the Kettle paddle slot (default: wooden & iron paddles). |
| `immersive_brewing:carrier_excluded` | Items blocked from all stations and Batch Carriers (`batch_carrier`, `recovery_batch`, `minecraft:bundle`). |
| `immersive_brewing:carrier_storable` | Extra non-vanilla items allowed in Batch Carriers and Apothecary Racks. |

*(Bundled recipe tags also follow loader conventions: `#forge:cobblestone` and `#forge:leather` on `1.20.1`; `#c:cobblestones` and `#c:leathers` on `1.21.1`.)*

**Inline item tag example** (`data/immersive_brewing/tags/items/carrier_storable.json`, or `tags/item/carrier_storable.json` on `1.21.1`):
```json
{
  "replace": false,
  "values": [
    "examplemod:herbal_tea"
  ]
}
```

### Custom Load Conditions

Besides Forge's `forge:mod_loaded` (`conditions`) and NeoForge's `neoforge:mod_loaded` (`neoforge:conditions`), recipes and definition files accept:
- `immersive_brewing:smithing_active` — True when Immersive Smithing is installed and `integrations.smithing = true`.
- `immersive_brewing:smithing_fallback` — True when Immersive Smithing is absent or `integrations.smithing = false`.
- `immersive_brewing:tanning_enabled` — True when Immersive Tanning is installed and `integrations.tanning = true`.

---

## Resource Pack Customization (`F3 + T`)

Resource packs never affect gameplay rules, costs, yields, or quality—invalid client files fall back safely with a client log warning.

### Client Presentation Profiles (`assets/<ns>/immersive_brewing/presentation/<path>.json`)

Referenced by a brewing workshop profile's `"presentation"` field:

```json
{
  "schema_version": 1,
  "station": "kettle",
  "material": "crystal",
  "liquid": { "tint": "#6FB7E0", "clarity": 0.9, "foam": "#FFF8E0" },
  "fragments": { "count": 3, "scale": 1.0, "item": "minecraft:sugar" },
  "effects": { "glints": 1.0, "bubbles": 0.3, "motes": 0.0, "steam": 0.5 },
  "camera": { "pitch": 0, "yaw": 0 }
}
```

- `material`: `crystal`, `fibrous`, `paste`, `liquid`, `particulate`, or `generic`.
- `liquid`: `tint` (`#RRGGBB`), `clarity` (`0.2–1.0`), `foam` (`#RRGGBB`).
- `fragments`: `count` (`0–6`), `scale` (`0.5–2.0`), `item` (registered item ID).
- `effects`: `glints`, `motes`, `bubbles`, `steam` (all `0.0–1.0`).
- `camera`: `pitch` (`-10..10`), `yaw` (`-20..20`).

### Reagent Arrival Table (`assets/immersive_brewing/immersive_brewing/presentation/reagents.json`)

```json
{
  "schema_version": 1,
  "reagents": {
    "minecraft:sugar": { "material": "crystal", "color": "#F4F1EA", "size": 0.6 }
  }
}
```

### Rigs, Body Poses, Patchouli & Ponder Assets
- **GeckoLib Apparatus Rigs** (`geo/<rig>.geo.json`, `animations/<rig>.animation.json`, sampled from authored 128×64 sheets `textures/block/station_{kettle,alembic,mortar,rack}.png`): Replace geometry/keyframes/textures while keeping bone names for `kettle_apparatus` (`root`, `burner_knob`, `fuel_door`, `carriage`, `nozzle_valve`, `lid`, `page`), `mortar_tools` (`root`, `pestle`, `scraper`, `blade`), `mortar_station` (`root`, `cup`, `cover`), `alembic_apparatus` (`root`, `clamp`, `fitting`, `fitting_pointer`, `burner_knob`, `handwheel`, `diverter`, `drip`), and `apothecary_rack` (`root`, `tag_0`–`tag_5`, `latch`). Legacy `textures/rig/*.png` sheets were retired in 1.5.0.
- **Mineable Block Tags:** `data/minecraft/tags/blocks/mineable/axe.json` (additive) covers `immersive_brewing:apothecary_rack`; `mineable/pickaxe.json` (additive) covers `brewers_kettle`, `apothecary_mortar`, and `alembic`.
- **Legacy Family Fallback & Embedded `familySpec` (`1.5.0+`):** Every new Kettle batch embeds its resolved `ReactionFamilyDefinition` (`familySpec`) inside `KettleProcess` v3 so removing or editing a datapack mid-batch never mutates or breaks an active job. Older saved ledgers that stored only a legacy custom family ID without an embedded `familySpec` re-resolve against the server's active definitions on load—and if that custom family is missing, the batch is held safely in `RECOVERY` rather than silently remapped to `generic`.
- **Recipes vs. Mappings:** `reagents.mappings` and `reagent_profiles` define Mortar preparation and Kettle reaction feel only—they **never** create potion chemistry. Every Kettle infusion step must still match a real transformation registered in the active brewing adapter.
- **playerAnimator Clips** (`player_animation/<clip>.json` & `<clip>_reduced.json`): 28 emote clips (`mortar_ready`, `mortar_grind`, `mortar_press`, `mortar_scrape`, `mortar_collect`, `kettle_ready`, `kettle_stir`, `kettle_stir_deep`, `burner_turn`, `carry_hold`, `pour_bottle`, `dose_tip`, `fill_take`, `paddle_take`, `alembic_ready`, `alembic_clamp`, `alembic_fitting`, `alembic_valve`, `alembic_diverter`, `alembic_burner`, `alembic_charge`, `rack_place`, `rack_collect`, `rack_group`, `rack_pack`, `seal_close`, `unseal_open`, `station_place`). Keep legs, body root, and movement unkeyed.
- **Brewer's Notebook** (`assets/immersive_brewing/patchouli_books/brewers_notebook/en_us/...`): Uses Patchouli `i18n` lang keys (`book.immersive_brewing.*`, `lesson.immersive_brewing.*`). Preserve existing entry IDs (`start/welcome`, `stations/kettle`, etc.) so `J` keybindings and buttons stay valid.
- **Ponder Structures** (`assets/immersive_brewing/ponder/*.nbt`): `kettle`, `mortar`, `alembic`, `rack`, `workshop`, `cooperation`, `stands`, `automation`. Replaced structures must keep station coordinates clear; captions use `immersive_brewing.ponder.*` lang keys.

---

## World Upgrades, Migration & Removal Notes

### Upgrading from Older Versions
- **From 1.4.x to 1.5.0:** Always back up the full world directory and all three config files (`immersive_brewing-server.toml`, `immersive_brewing-common.toml`, `immersive_brewing-client.toml`) together; rollback restores that matched backup set. Network protocol bumped to **`10`** (`9 ↔ 10` refused cleanly at handshake) with atomic `EffectivePolicy` + definitions + catalog epoch sync and automatic retry/disconnect cleanup. Existing outer ledger schemas (`1`/`2`/`3`), block entities, racks, carriers, and Notebook guide data remain backward-compatible; new physical processes save as `KettleProcess` v3, `MortarProcess` v2, `AlembicProcess` v2, and `FinishingProcess` v1 while older payloads replay under their original rules and unknown newer schemas stay opaque. All 27 new config keys default to 1.4.4 behavior, and `reagents.enableBuiltInCompat` / `disabledCompatMods` now filter packaged files by generated ownership records (`1,412` entries across `37` modules) without touching user datapacks.
- **From 1.4.1 to 1.4.2 / 1.4.3 / 1.4.4:** Network protocol remained `9`. Integrated servers decode legacy ID-only custom `reaction_families` strictly from server definitions (`RECOVERY` if removed); `1.4.4` resolved block-model Z-fighting across all station models.
- **From 1.4.0 to 1.4.1:** Block entities, Potion NBT (`schema 1` / `ModDataComponents` on `1.21.1`), racks, carriers, and built-in reaction curves remain backward-compatible. New Kettle batches snapshot custom `reaction_families` parameters (`familySpec` in process NBT) so live `/reload` or `reagents.mappings` edits never alter an active/sealed/recovery batch, while pre-1.4.1 v1/v2 process payloads migrate under their original built-in rules. Network protocol bumped to **9** to sync custom reaction families and server-config reagent provenance cleanly to joining clients (clearing server-specific data on disconnect).
- **From 1.2 / 1.3 to 1.4:** Saves, block entities, ledgers, carrier payloads, and racks are **unchanged**. Network protocol bumped to **8** (client and server require matching builds). Old `cinematicHost` keys in client configs are safely ignored.
- **From 1.1 to 1.2+:** New batches use hands-on apparatus work (`schema 3` ledger with `process` payload). Any batch saved mid-run by 1.1 keeps `schema 2` and finishes cleanly through its original minigame interface via the Kettle's route book stand (*Finish the existing batch*).
- **From 1.0.x to 1.1+:** Player Notebook guide data migrates cleanly to version 2; schema-1 ledgers and 1.0 Batch Carriers remain readable without losing contents or overwriting unknown newer schemas.

### Missing Mods / Datapacks & Uninstalling
- **Missing mod or recipe during an active batch:** If a mod or datapack providing an in-progress batch's item or recipe is removed, the station holds the job safely for recovery (`RECOVERY` state) instead of deleting it; restoring the mod/datapack lets `/immersivebrewing recover <pos>` or reopening resume it.
- **Removing Immersive Brewing from a world:** Always back up your world first. Collect/unwrap any items inside **Apothecary Racks**, **Batch Carriers**, and active stations (or install/finish **Recovery Batches**) before removing the mod. Graded vanilla potions keep their vanilla `Potion` IDs and revert to ordinary behavior if the mod is uninstalled.
