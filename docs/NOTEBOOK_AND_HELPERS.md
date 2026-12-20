# Brewer's Notebook, Ponder, JEI & Automation

Immersive Brewing integrates tightly with Patchouli, Ponder, JEI, Jade, and vanilla redstone/hopper automation so you always have live, server-accurate guidance without leaving the workshop.

---

## The Brewer's Notebook

You receive the **Brewer's Notebook** (`immersive_brewing:brewers_notebook`) automatically once when you craft or pick up an **Apothecary's Mortar** or **Brewer's Kettle**, or you can craft one anytime from `Book + Glass Bottle`.

![Open Brewer's Notebook guide explaining station fundamentals on parchment pages](/screenshots/docs/immersive-brewing/brewers-notebook-guide.webp "In-game Brewer's Notebook chronicles reaction hints, workstation tips, and discovered brews.")

- **Hold a brewed potion in the other hand + `Right-Click`:** Opens the **Label Editor** (`48`-char label, `120`-char note).
- **Empty off-hand + `Right-Click`:** Opens the **Patchouli Reference Book** (or the classic operational workspace if `display.notebookClassic = true`).
- **Inside a Station Working View (`J`):** Jumps straight to the chapter covering the station and state in front of you. If a batch is actively running, the game asks whether to **1. Seal the batch and read** or **2. Keep the batch running while reading** (your held tool is placed down; helpers are unaffected; closing the book returns you to the working view).

### Reference Book & Live Cards
The Patchouli book contains **12 categories** and **44 entries** (`start`, `stations`, `controls`, `preparation`, `brewing`, `alembic`, `storage`, `quality`, `cooperation`, `recovery`, `workspace`, `world`). Live cards read your active server configuration, keybindings, recipe catalog, favorites, batch journal, pinned checklist, and server compatibility report directly—never static guesses.

### Operational Workspace (`NotebookScreen`)
Accessible from the book's **Workspace** buttons (or directly with `notebookClassic = true`), the workspace provides:
- **Searchable Recipe Catalog:** Searches every server-validated brewing route, shows exact reagent counts, fuel charges, and returned containers for `1–6` servings, and lets you stage supplies from your inventory, open Kettle, or a Batch Carrier.
- **Favorites & Pinned Checklist:** Star frequently brewed routes so they sort first at the Kettle and optionally pin a supply checklist to your HUD (`display.pinnedHudAnchor`, `pinnedHudCompact`, etc.).
- **Batch Journal (`32` entries):** Tracks recent completions with component breakdowns (Extraction, Control, Heat %, Circulation %, Additions %) and a single actionable improvement tip targeting your largest score loss.
- **Compatibility Report:** Displays server-authoritative status (`SUPPORTED`, `METADATA_ONLY`, `EXCLUDED`, `UNSUPPORTED`) and warns if another datapack overwrote `minecraft:tipped_arrow` (`data/minecraft/recipes/tipped_arrow.json` on `1.20.1`; `data/minecraft/recipe/tipped_arrow.json` on `1.21.1`).
- **Free Practice Launcher:** Launch guided practice sessions for Preparation, Brewing, or Distillation.

![Brewer's Notebook catalog view displaying unlocked potion trees and reaction families](/screenshots/docs/immersive-brewing/brewers-notebook-recipe-catalog.webp "Search discovered recipes and check reaction heat bands right inside the Notebook.")

### Free Practice Mode
Press **`P`** in any idle station's working view—or use `/immersivebrewing practice preparation|brewing|distillation`—to run a **client-only Practice session** at a real station.
- Uses the exact same tools, burner inertia, reaction cues, and timing as a real batch (practising a favorited route even replays that recipe's exact bands).
- **Consumes zero ingredients, zero fuel, and zero paddle durability**, creates no real output, grants no advancements or XP, and never reserves the station on the server.

---

## Ponder Demonstrations (Optional)

When **Ponder** (and **Flywheel**) is installed, click **Watch** inside the Brewer's Notebook—or hold **`W`** over any Immersive Brewing station, tool, kit, or the Notebook—to launch **20 animated demonstrations** across **5 topics**:

- **Brewing:** `first_brew`, `choosing_route`, `heat_and_settling`, `reaction_families`, `paddle_posture`, `controlled_transfers`, `container_finishing`
- **Preparation:** `prepared_reagents`, `preparation_materials`
- **Distillation:** `purification`, `reclamation`
- **Storage:** `rack_and_carrier`
- **Workshop:** `quality_in_practice`, `cooperative_brewing`, `seal_and_recover`, `blocked_output`, `stand_modes`, `automation`, `optional_integrations`, `access_and_controls`

Ponder scenes run on an isolated demonstration level with scripted hands—you can pause, scrub, and replay them anytime without touching your world or active batches.

---

## JEI & Jade Integration

### JEI (`jei`)
When JEI is installed, Immersive Brewing registers **4 recipe categories** plus information pages for stations, paddles, kits, carriers, recovery batches, and the Notebook:
1. **Brewer's Kettle (`immersive_brewing:brewing`)**: Lists every server-validated infusion path with reagent steps, fuel per 3 servings, max servings (`1–6`), and whether effect durations scale or record metadata only. Includes a **Kettle recipe transfer handler** to populate staged slots.
2. **Apothecary's Mortar (`immersive_brewing:preparation`)**: Shows all preparable reagents, material families (`crystalline`, `fibrous`, `soft`, `brittle`, `liquid`), and resulting `Prepared Reagent Kit`s.
3. **Alembic: purification (`immersive_brewing:distillation`)**: Shows eligible inputs, `3 → 2` yields, quality cap, and fuel per group.
4. **Alembic: reclamation (`immersive_brewing:reclamation`)**: Shows `3 → Spent Alchemical Salt + 3 containers`, duration (`10s`), and fuel per group.

### Jade (`jade`)
When Jade is installed, looking at stations shows live, server-synced details (hold `Shift` for full breakdown):
- **Stations (Kettle, Mortar, Alembic):** Current action cue, heat band in words (`cold`, `warm`, `simmering`, `boiling`, `at a rolling boil`), active workers, ready bottle count, servings, brewer name, progress %, fuel charges, and last batch grade.
- **Apothecary Rack:** Targeted shelf slot (`1–6`), shelf label, item count/name (or `Reserved`), and potion grade.
- **Vanilla Brewing Stand:** Warns when a brew is blocked by `REPLACE_COVERED` mode (`Covered by the Brewer's Kettle on this server`).
- *(When Jade is absent, `display.inspectionHints = true` provides a concise fallback hint.)*

---

## Automation & Redstone

Hoppers, pipes, and fluid conduits interact strictly with **idle, public slots**. Materials belonging to an active, sealed, or recovery job ledger are locked out of public slots and cannot be extracted mid-batch. Automation can be globally gated in server config via `batches.allowAutomationInputs` and `batches.allowAutomationOutputs`. When both `allowAutomationInputs` and `allowAutomationOutputs` are `false`, **Batch Carriers** also hide their item-handler capability so sorters and backpacks do not treat carriers as containers (and any previously obtained handler re-checks both switches).

### Item & Fluid Face Rules

| Block | Insert from `TOP` (`UP`) | Insert from `SIDES` (`N/S/E/W`) | Extract from `BOTTOM` (`DOWN`) | Fluid Capability (`TOP` / `SIDES`) |
| --- | --- | --- | --- | --- |
| **Brewer's Kettle** | Base bottles into rail; reagents into tray *(idle only; never paddles or potions onto tray)* | Burner fuel (`#immersive_brewing:burner_fuel`, e.g., Blaze Powder) at any time | Finished rail bottles & by-product slots *(e.g., empty Dragon's Breath bottles)* | **Water only:** fills empty `Glass Bottle`s in an idle Kettle rail at `250 mB` each (`allowWaterFluidFilling = true`). Reports `0` tanks (stores no reservoir). |
| **Apothecary's Mortar** | Raw preparable reagent *(idle only)* | Raw preparable reagent *(idle only)* | Prepared Reagent Kits from kit shelf | None |
| **Alembic** | Identical potions into input *(idle only)* | Burner fuel (`#immersive_brewing:burner_fuel`) at any time | Purified potions, Spent Alchemical Salt, and returned empty bottles | **Coolant jacket (Water only):** fills/drains up to `coolantCapacityMb` (default `1000 mB`). |
| **Apothecary Rack** | Any `#immersive_brewing:carrier_storable` item *(all faces)* | Any storable item *(honors slot Reservation Plaques)* | Any stored stack *(all faces)* | None |

### Comparator Signals

#### Brewer's Kettle, Mortar & Alembic
By default, comparators read **how full finished output slots are** (`0` when empty, scaling `1–15`).
- In the **Kettle Drawer (`I`)**, clicking the **Comparator Mode button (`≡` / `☰`)** toggles **Job-Status Mode**, reporting exact operational state:

| Signal | Station State (Job-Status Mode) |
| --- | --- |
| **`0`** | Idle and empty |
| **`4`** | Idle with supplies loaded |
| **`8`** | Running / working |
| **`9`** | Running, waiting for player attention *(Kettle: charging, heating, waiting dose, resting; Mortar: kit usable; Alembic: un-clamped or burner off)* |
| **`11`** | Sealed batch waiting to resume |
| **`13`** | Held for recovery |
| **`14`** | Kettle batch chemically finalized and ready to bottle |
| **`15`** | Finished output sitting ready for collection |

#### Apothecary Rack
Comparators output `0` (empty) up to `15` proportional to the number of occupied shelf slots (`round(15 × occupied / 6)`).
