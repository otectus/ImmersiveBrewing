# Brewer's Notebook, Ponder, JEI & Automation

Immersive Brewing integrates tightly with Patchouli, Ponder, JEI, Jade, and vanilla redstone/hopper automation so you always have live, server-accurate guidance without leaving the workshop.

---

## The Brewer's Notebook

You receive the **Brewer's Notebook** (`immersive_brewing:brewers_notebook`) automatically once when you craft or pick up an **Apothecary's Mortar** or **Brewer's Kettle**, or you can craft one anytime from `Book + Glass Bottle`.

![Brewer's Notebook open to the Getting Started page showing crafting recipes for the Brewer's Kettle and Brewing Paddle](/screenshots/docs/immersive-brewing/brewers-notebook-guide.webp "In-game Brewer's Notebook chronicles reaction hints, workstation tips, and discovered brews.")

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

![Brewer's Notebook open to the searchable Recipes catalog listing verified brewing routes, reagent steps, and fuel costs](/screenshots/docs/immersive-brewing/brewers-notebook-recipe-catalog.webp "Search discovered recipes and check exact reagent and fuel costs right inside the Notebook.")

### Free Practice Mode
Press **`P`** in any idle station's working view—or use `/immersivebrewing practice preparation|brewing|distillation`—to run a **client-only Practice session** at a real station.
- Uses the exact same tools, burner inertia, reaction cues, approved assists, and tuning multipliers as a real batch (practising a favorited route even replays that recipe's exact bands; distillation practice always picks a deterministic filled potion sample and applies the real input quality and purification cap).
- **Pending timeout, interruption & retry (`1.5.0+`):** A pending practice request expires after `600` unpaused client ticks (`30 s`), cancels cleanly on disconnect, dimension change, reload epoch change, station removal, or another player starting a real batch, and offers a **`P` retry prompt** for `display.practiceSummarySeconds` (`8 s` default) after finishing. Turning `display.practiceTips = false` hides optional coaching while keeping controls, results, and safety cues visible.
- **Consumes zero ingredients, zero fuel, and zero paddle durability**, creates no real output, grants no advancements or XP, and never reserves or mutates the station on the server.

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

## JEI, EMI & Inspection Overlays

### JEI (`jei`) & EMI Bridges
When JEI is installed, Immersive Brewing registers **4 recipe categories** plus information pages for stations, paddles, kits, carriers, recovery batches, and the Notebook:
1. **Brewer's Kettle (`immersive_brewing:brewing`)**: Lists every server-validated infusion path with reagent steps, fuel per 3 servings, server-clamped max servings (`1–6`), and whether effect durations scale or record metadata only. Includes a **Kettle recipe transfer handler** (`KettleBatchTransfer`) that validates policy sync, clamps servings, and previews missing inputs cosmetically before staging.
2. **Apothecary's Mortar (`immersive_brewing:preparation`)**: Shows all preparable reagents (including tag-matched and `reagents.mappings` overrides), material families (`crystalline`, `fibrous`, `soft`, `brittle`, `liquid`), and resulting `Prepared Reagent Kit`s.
3. **Alembic: purification (`immersive_brewing:distillation`)**: Shows legal count-1 icons with explicit `×N` badges and rich tooltips, policy-clamped yield and quality cap, and fuel per group.
4. **Alembic: reclamation (`immersive_brewing:reclamation`)**: Shows legal count-1 icons with `×N` badges, effective reclamation duration (fractional seconds when `reclaimTimeMultiplier` yields non-whole seconds), and fuel per group.

- **Sync & reload convergence (`1.5.0+`):** JEI waits until the server's `EffectivePolicy`, definitions, and catalog commit as a single epoch, coalesces recipe/tag/policy reloads into one client-thread refresh, prunes obsolete handles, and clears all per-world caches on disconnect or server switch.
- **EMI & other viewers:** Immersive Brewing ships a native JEI plugin only (no native EMI plugin is assumed). When EMI runs through its JEI compatibility bridge, verify whether the installed EMI version refreshes bridged JEI recipe categories after `/reload`; some bridge builds retain initial recipe views until reconnect or reload.

### Jade, The One Probe & WTHIT (`display.inspectionMode`)
- **Native Jade provider (`jade`):** Shows live two-line station state/action summaries, heat band in words, active workers, ready bottle count, servings, brewer name, progress %, fuel charges, rack shelf labels/reservations, and `REPLACE_COVERED` vanilla stand warnings (hold `Shift` for full breakdown).
- **Built-in inspection panel (`display.inspectionMode`):**
  - `AUTO` (default): Shows the concise built-in panel under `display.inspectionHints = true`, and automatically suppresses it whenever **`jade`**, **`theoneprobe`**, or **`wthit`** is installed so overlays never double up.
  - `ALWAYS`: Displays the built-in panel under `display.inspectionHints = true` even if a third-party overlay mod is installed (useful if you disabled that overlay in its own settings).
  - `OFF`: Always hides the built-in inspection panel.
- **HUD layering (`1.5.0+`):** Station Notices, built-in Inspection, and the Pinned Checklist share one per-frame layout (`Notices > Inspection > Pinned`); the pinned checklist collapses to one line before clipping and keeps crosshair, hotbar, and subtitles clear. Identical `(station, reason)` notices coalesce for 20 ticks (`1 s`).

---

## Automation & Sided Ports

Hoppers, pipes, and fluid conduits interact strictly with **idle, public slots** and enforce strict per-face rules (`TOP`/`UP`, `SIDES`/`N/S/E/W`, `BOTTOM`/`DOWN`, and `null`/unsided). Materials belonging to an active, sealed, or recovery job ledger—and coolant reserved for a running Alembic job—are never accessible or drainable. Simulation calls (`simulate = true`) perform zero mutations.

Automation gates (`batches.allowAutomationInputs`, `batches.allowAutomationOutputs`, `batches.allowWaterFluidFilling`) are re-checked live on every operation, even through previously cached capability handles, and invalidation runs cleanly when blocks are removed or unloaded. When both `allowAutomationInputs` and `allowAutomationOutputs` are `false`, **Batch Carriers** hide their item-handler capability so sorters and backpacks do not treat carriers as containers.

### Item & Fluid Face Rules

| Block | Insert from `TOP` (`UP`) | Insert from `SIDES` (`N/S/E/W`) | Extract from `BOTTOM` (`DOWN`) | Unsided (`null`) | Fluid Capability |
| --- | --- | --- | --- | --- | --- |
| **Brewer's Kettle** | Base bottles into rail; reagents into tray *(idle only; never paddles or potions onto tray)* | Burner fuel (`#immersive_brewing:burner_fuel`, e.g., Blaze Powder) at any time | Finished rail bottles & by-product slots *(e.g., empty Dragon's Breath bottles)* | Public idle slots honoring slot roles | **`TOP` / `SIDES` / `null` (never `BOTTOM`) — Water only:** fills empty `Glass Bottle`s in an idle Kettle rail at exact `250 mB` per bottle (`249 mB` fills none, `500 mB` fills two when slots permit; gated by `allowWaterFluidFilling`). Reports `0` tanks (stores no reservoir). |
| **Apothecary's Mortar** | Raw preparable reagent *(idle only)* | Raw preparable reagent *(idle only)* | Prepared Reagent Kits from kit shelf | Public idle slots honoring slot roles | None |
| **Alembic** | Identical potions into input *(idle only)* | Burner fuel (`#immersive_brewing:burner_fuel`) at any time | Purified potions, Spent Alchemical Salt, and returned empty bottles | Public idle slots honoring slot roles | **`TOP` / `SIDES` / `null` — Coolant jacket (Water only):** fills/drains up to `coolantCapacityMb` (default `1000 mB`); never drains coolant reserved by an open job. |
| **Apothecary Rack** | Any `#immersive_brewing:carrier_storable` item *(honors Reservation Plaques; never nested carriers)* | Same as `TOP` | Any stored stack *(all faces)* | Same as `TOP` / `BOTTOM` | None |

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
