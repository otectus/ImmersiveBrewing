# Quality, Potency, and Storage

Every potion crafted in Immersive Brewing keeps its standard Minecraft potion identity (`minecraft:potion`, `minecraft:splash_potion`, `minecraft:lingering_potion`, or `minecraft:tipped_arrow`) and adds brewing metadata recording your craftsmanship (`immersive_brewing` NBT compound on Forge `1.20.1`, or `immersive_brewing:brewing_metadata` in `ModDataComponents` on NeoForge `1.21.1`). Nothing alters amplifiers or invents new potion effects—your skill governs **effect duration** and **drinking speed**.

> **NeoForge `1.21.1` `ModDataComponents`:** In `1.21.1`, Immersive Brewing stores stack state in seven typed data components instead of raw NBT: `immersive_brewing:brewing_metadata` (potions/arrows), `immersive_brewing:prepared_kit` (Prepared Reagent Kits), `immersive_brewing:carrier_contents`, `immersive_brewing:carrier_meta`, `immersive_brewing:strapped` (Batch Carriers), `immersive_brewing:recovery_batch` (Recovery Batches), and `immersive_brewing:fuel_charges` (station fuel charges).

---

## Craftsmanship Math

### Component Scores

1. **Extraction (`E`, 0–100)** — Earned in the **Apothecary's Mortar**:
   $$\text{E} = \text{round}\bigl(100 \times (0.70 \times \text{endpoint\_accuracy} + 0.30 \times \text{restraint})\bigr)$$
   - Using an unprepared raw reagent gives the baseline **`E = 50`**.
   - Multi-step recipes average or update extraction as steps resolve (reagents without a preparation profile stay at baseline `50`).

2. **Control (`C`, 0–100)** — Earned in the **Brewer's Kettle**:
   $$\text{C} = \text{round}\bigl(100 \times (0.40 \times \text{thermal} + 0.35 \times \text{incorporation} + 0.25 \times \text{dosing})\bigr)$$
   - **Thermal (`40%`)**: Staying inside the reaction's ideal heat band while reactions progress.
   - **Incorporation (`35%`)**: Keeping agitation trouble low while reactions progress.
   - **Dosing (`25%`)**: Tipping each dose cup in when the liquid has reached workable heat (`0.55` base + `0.45` band accuracy; dosing into cold liquid hurts this term).
   - Waiting idly, reading the Notebook, or sealing the batch never decays your Control score.

3. **Overall Quality (`Q`, 0–100)** — Weighted `25%` Extraction + `75%` Control (rounded half-up):
   $$\text{Q} = \text{round}\!\left(\frac{\text{E} + 3\text{C}}{4}\right)$$
   - **Example:** Brewing with raw reagents (`E = 50`) and perfect Kettle tending (`C = 100`) yields `Q = 88` (**Fine**). Reaching **Masterwork (`90–100`)** requires preparing reagents in the Mortar first.

### Grades

![Finished brew pouring from the Brewer's Kettle spout into glass bottles beside a stocked Apothecary Rack of Masterwork potions](/screenshots/docs/immersive-brewing/finished-brew-bottle-tooltip.webp "Craftsmanship scores grade finished brews from Crude up to Masterwork duration boosts.")

| Grade | Symbol | Score Range | Notes |
| --- | --- | --- | --- |
| **Crude** | `○` | `0–34` | Shorter durations (`0.80×` to `0.936×`) and slower drinking (`36–34` ticks). |
| **Standard** | `◑` | `35–69` | Score **`50`** is **exact vanilla parity** (`1.00×` duration, `32` ticks drinking). |
| **Fine** | `◆` | `70–89` | Longer durations (`1.08×` to `1.156×`) and faster drinking (`30–29` ticks). |
| **Masterwork** | `★` | `90–100` | Maximum duration bonus (`1.16×` to `1.20×`) and fastest drinking (`29–28` ticks). |

- **Tooltip expansion (`1.5.0+`):** Holding `Shift` over a graded potion with scalable effects also reports the server's purification quality cap and remaining purification attempts for that lineage.

---

## How Quality Affects Potions

### Effect Duration Scaling

For eligible registered potion effects with finite durations, the duration multiplier is:

$$\text{Multiplier} = \frac{200 + \text{Q}}{250} = 0.80 + 0.004 \times \text{Q}$$

- At **`Q = 0`**: **`0.80×`** (clamped by `quality.qualityDurationMin`, default `0.80`)
- At **`Q = 50`**: **`1.00×`** (exact vanilla duration)
- At **`Q = 100`**: **`1.20×`** (clamped by `quality.qualityDurationMax`, default `1.20`)

### Drinking Speed

When `quality.qualityAffectsDrinkTime = true` (default), drinking time for `minecraft:potion` shifts relative to the vanilla `32`-tick baseline (or whatever modified baseline another mod provides):

$$\text{Use Ticks} = \text{baseline} + \text{round}(4 - 0.08 \times \text{Q})$$

- **`Q = 0`**: `36` ticks (`1.80 s`)
- **`Q = 50`**: `32` ticks (`1.60 s`)
- **`Q = 100`**: `28` ticks (`1.40 s`)

### What Never Scales (Metadata-Only Rules)

Quality is always recorded on the bottle, but **never** alters:
- **Effect amplifiers** (e.g., Strength II never becomes Strength III).
- **Instant effects** (Instant Health, Instant Damage).
- **Infinite durations**.
- **Mixed beneficial + harmful bundles** such as **Potion of the Turtle Master** (drinking time still scales, effect durations stay exact).
- **Foreign `CustomPotionEffects`** added outside registered `Potion` contents.
- **Unlisted modded effects** unless selected by an effect policy (or resolved by a mod's `IEffectQualityHandler`).

### Delivery Paths (Drink, Splash, Lingering, Tipped Arrows)

Quality applies consistently once across all vanilla potion delivery paths without compounding:
- **Drinkable Potions:** Scaled on consumption (`PotionItem`).
- **Splash Potions:** Scaled on impact (`ThrownPotion`, preserving vanilla distance attenuation), including Dispensers.
- **Lingering Potions:** `ThrownPotion` tags the spawned `AreaEffectCloud` with the potion's metadata so the cloud applies vanilla's `1/4` quarter-scaling to the effective duration once.
- **Tipped Arrows:** Immersive Brewing overrides `minecraft:tipped_arrow` (`immersive_brewing:tipped_arrow`) so crafting arrows from graded Lingering Potions carries the metadata onto the arrows, tags fired `Arrow` entities (`1/8` scaling applied once), and restores the metadata when an arrow is picked up.

### Quality Inheritance & Alembic Purification

- **Effect & corruption steps** compute a new quality score from the batch's extraction and control.
- **Modifier steps** (Redstone, Glowstone) and **container steps** (Gunpowder, Dragon's Breath) keep the input potion's extraction and **cap final quality at the input potion's quality**—adding Redstone cannot raise a Standard potion to Masterwork.
- **Quick Container Finishing** preserves the input's exact quality, grade, brewer, lineage, and labels directly.
- **Vanilla Brewing Stands (`COEXIST` mode):** Re-brewing a graded potion at an ordinary brewing stand drops its quality to **`50`** unless only the container changed. Since `1.4.2`, anvil-renamed graded potions keep their quality during container-only conversions (`Potion → Splash → Lingering`) in vanilla brewing stands.
- **Alembic Purification:** With a Distillation score `D >= 35`, output quality becomes:
  $$\text{Q}_{\text{out}} = \max\!\left(\text{Q}_{\text{in}},\; \min\!\bigl(\text{cap},\; \text{round}(50 + 0.2 \times \text{D})\bigr)\right)$$
  By default, purification caps at **`70` (Fine)** and can run **once per batch lineage** (`maxPurificationsPerLineage = 1`).

---

## Labeling Brewed Potions

To give finished brews custom titles and tasting notes:
1. Hold any **brewed potion** in one hand and the **Brewer's Notebook** in the other.
2. `Right-Click` with the Notebook to open the **Label Editor** (`LabelScreen`).
3. Enter a **Label** (up to `48` characters) and optional **Note** (up to `120` characters).
   - Plain literal text only: control characters and `§` formatting codes are rejected by the server.
   - Labeling is purely cosmetic and never alters quality, potency, or recipe compatibility.

---

## Apothecary Rack

The **Apothecary Rack** (`apothecary_rack`) is a 6-slot storage and staging shelf organized into **2 rows × 3 columns** that preserves exact stack metadata (`1.20.1` NBT / `1.21.1` `ModDataComponents`) per slot.

![Wooden Apothecary Rack holding six colorful labeled Masterwork potion bottles across two shelves](/screenshots/docs/immersive-brewing/apothecary-rack-storage.webp "Apothecary Racks preserve quality scores and custom bottle labels across shelves.")

### Direct & Working-View Interaction
- **Empty-hand `Right-Click`:** Enters the Rack's working view where each slot is an individual target (`Left-Click` takes that stack; `C` or `Shift+Click` takes all matching stacks across the rack; `I` opens the Rack Drawer). If a Rack contains unreadable newer-schema metadata, workshop interactions are refused safely to avoid altering it; likewise, bottles with unreadable metadata are excluded from grouping with readable bottles during Kettle rack / batch staging (`1.4.2+`).
- **Empty-hand `Shift + Right-Click` (in world):** Immediately extracts the stack at the slot you are looking at.
- **Held-item `Right-Click`:** Inserts storable potions, tipped arrows, or glass bottles into the targeted slot.
- **Held Batch Carrier `Right-Click`:**
  - If the rack holds any items, **packs** matching stacks into the Batch Carrier.
  - If the rack is empty, **restocks** the rack from the Batch Carrier—honoring **reserved slots first** so specific slots receive their intended stacks before unreserved shelves grab them.

### Rack Drawer (`I`)
Open the Rack Drawer to configure long-term organization:
- **Shelf Labels:** Assign a label up to **`16` characters** per slot (shown in the rack view and Jade tooltips). Unsaved local edits are preserved per shelf across resizes and marked if another player edits the shelf remotely (`rack.conflict`).
- **Reservation Plaques (`R`):** Lock a slot's filter to the held cursor stack or current shelf item + exact metadata. Even when empty, a reserved shelf renders a translucent filter ghost inside a bordered shelf outline and rejects non-matching insertions from hoppers, carriers, or hands.
- **Preview-Before-Commit Pack & Restock (`1.5.0+`):** Selecting a Batch Carrier shows its inventory slot and loadout name (`rack.destination`), previews exact moved/remaining counts and shelf mismatches before committing, and confirms with **Pack (`N`)** / **Restock (`N`)** (`RackTransferC2S` / `RackPreviewS2C`).

---

## Batch Carrier

The **Batch Carrier** (`batch_carrier`) is a portable 6-slot potion satchel for carrying, sorting, and hot-equipping exact potion stacks.

- **What fits:** Vanilla `PotionItem`s (drinkable, splash, lingering), `TippedArrowItem`s, `Glass Bottle`s, and items tagged `#immersive_brewing:carrier_storable`. Other Batch Carriers, Recovery Batches, Bundles, and items with item-handler capabilities are blocked (`#immersive_brewing:carrier_excluded`).
- **Carrier Screen (`Right-Click` in air):**
  - **Select Active Slot (`1`–`6`):** Marks the slot equipped by the `Alt + E` keybind.
  - **Save Loadout (`24` characters max):** Saves the carrier's current 6 slots as **ghost templates** under a custom loadout name. Missing, different, or short-count slots display clear indicators (`missing`, `different`, `count_short`) with expected and actual counts in tooltips and screen-reader narration.
  - **Advance (`Advance: On` / `Advance: Off`):** Explicit state label on the button; when enabled, pressing `Alt + E` after emptying the selected slot automatically advances to the next non-empty slot—**skipping harmful-effect potions** automatically for safety.
  - **Color & Emblem:** Cycle between `8` label colors (full 24-bit RGB synced safely across containers) and `6` emblems with luminance-matched contrast ink.
  - **Strapped Variant:** Crafted with `#forge:leather` (`1.20.1`, `{Strapped:1b}` NBT) or `#c:leathers` (`1.21.1`, `immersive_brewing:strapped = true` component) when **Immersive Tanning** is installed—a cosmetic leather-strap model and tooltip.
- **Quick-Equip (`Alt + E` key in-game):** Pulls `1` item from the held Batch Carrier's selected slot into an empty hotbar slot (or swaps with a single-count storable item if the hotbar is full). Works from main hand, off-hand, or—with **Curios** installed and `integrations.curios = true`—a Batch Carrier equipped in a `#curios:belt` slot (or fallback Curios slot) when neither hand holds one. If Curios is absent, disabled, or refuses a write, hands keep working with zero item loss or redirected writes. If the carrier moves or changes while its screen is open, the screen closes cleanly (`carrier.source_changed`).
- **Automation Capability Hiding (`1.4.2+`):** When both `batches.allowAutomationInputs` and `batches.allowAutomationOutputs` are `false`, the Batch Carrier hides its item-handler capability so sorters and backpacks do not treat carriers as containers (and any previously obtained handler re-checks both switches).
- **Station Loading / Collection (`Right-Click` on Kettle or Alembic):**
  - On an idle Kettle or Alembic with **finished bottles**: collects all finished bottles straight into the carrier.
  - On an idle Kettle or Alembic with **no finished bottles**: loads compatible potions/bottles from the carrier into the station's input slots.
