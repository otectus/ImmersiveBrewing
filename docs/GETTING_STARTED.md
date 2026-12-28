# Getting Started with Immersive Brewing

**Immersive Brewing** turns Minecraft potion making into a hands-on workshop beside the vanilla brewing stand. Instead of inventing an incompatible potion system, every potion you brew is the game's real potion plus a craftsmanship record that scales eligible effect durations and drinking speed.

> *The recipe decides the magic; your craftsmanship decides the quality.*

At score **50**, a brewed potion behaves identically to an ordinary vanilla potion. Better workmanship makes eligible effects last up to **20% longer** and drink faster; sloppy work shortens them.

---

## Requirements & Installation

Install **Immersive Brewing** (`immersive_brewing`) on **both the client and the server** in multiplayer, along with its required libraries.

| Mod | Requirement | Install on | Forge `1.20.1` (`1.5.0`) | NeoForge `1.21.1` (`1.5.0`) | Role |
| --- | --- | --- | --- | --- | --- |
| **Minecraft** | Required | Client & Server | `1.20.1` | `1.21.1` | Base game |
| **Loader / Java** | Required | Client & Server | Forge `[47,)` (tested `47.4.23`, Java 17) | NeoForge `[21.1.150,21.2)` (tested `21.1.268`, Java 21) | Mod loader (Network Protocol `10`) |
| **Patchouli** | Required | Client & Server | `[1.20.1-85-FORGE,1.20.1-86)` | `[1.21-87-NEOFORGE,)` (tested `1.21.1-93-NEOFORGE`) | Powers the *Brewer's Notebook* reference book |
| **GeckoLib** | Required | Client & Server | `[4.8.4,4.9)` | `[4.8.3,5.0)` (tested `4.8.3`) | Animates station lids, burners, valves, tools, and racks |
| **Ponder** | Optional | Client *(see note)* | `[1.0.91,1.1)` | `[1.0.0,2.0)` (tested `1.0.69`) | Plays 20 interactive station demonstrations |
| **Flywheel** | Optional | Client only | `[1.0.5,2.0)` (`1.0.5`) | `[1.0.5,2.0)` (tested `1.0.7`) | Renderer required by Ponder when Ponder is installed |
| **playerAnimator** | Optional | Client only | `[1.0.2-rc1,1.0.3)` | `[2.0.0,3.0)` | Animates other brewers' arms and upper bodies at stations |
| **JEI** | Optional | Client & Server | `[15.0,)` (`15.20.0.135`) | `[19,)` (tested `19.44.0.403`) | Displays Kettle, Mortar, Purification & Reclamation recipes + transfer |
| **Jade** | Optional | Client & Server | `[11,)` (`11.13.1+forge`) | `[15,)` (CF file `5444008`) | Shows live station state, fuel, controller, and rack slot tooltips |
| **Curios** | Optional | Client & Server | Any `1.20.1` Forge release *(via `integrations.curios`)* | Any `1.21.1` NeoForge release *(via `integrations.curios`)* | Lets a Batch Carrier sit in `#curios:belt` for quick-equip (`Alt + E`) |

> [!NOTE]
> **Multiplayer note for Ponder:** While Immersive Brewing itself uses nothing from Ponder on a server, **Ponder (`1.0.91` on `1.20.1`; `1.0.69` on `1.21.1`) registers a network channel that refuses connections if only one side has Ponder installed**. If clients install Ponder, also install Ponder on the server (Flywheel stays client-only). Without Ponder, all crafting, brewing, and in-game station Practice still work normally.

---

## Stations, Tools, and Items

### Workstations

**Brewer's Kettle** (`immersive_brewing:brewers_kettle`) — Brews 1–6 bottles as a single hands-on batch.

```text
[Copper Ingot] [Brewing Stand] [Copper Ingot]
[   Brick    ] [  Cauldron   ] [   Brick    ]
[Cobblestone ] [ Cobblestone ] [Cobblestone ]   (#forge:cobblestone on 1.20.1 / #c:cobblestones on 1.21.1)
```

**Apothecary's Mortar** (`immersive_brewing:apothecary_mortar`) — Prepares 1–4 units of an effect reagent into high-extraction Prepared Reagent Kits.

```text
[Stone]  [     ] [Stone]    (any minecraft:stone_crafting_materials)
[Planks] [Stone] [Planks]   (any minecraft:planks)
```

**Alembic** (`immersive_brewing:alembic`) — Purifies 3 identical potions into 2 higher-quality ones (or 6 into 4), or passively reclaims unwanted potions into Spent Alchemical Salt and glass bottles. *(The bucket is consumed as part of the condenser apparatus.)*

```text
[Copper Ingot] [Glass Bottle] [Copper Ingot]
[Copper Ingot] [   Bucket   ] [Copper Ingot]
[   Brick    ] [ Iron Ingot ] [   Brick    ]
```

**Apothecary Rack** (`immersive_brewing:apothecary_rack`) — Six-slot shelf for storing exact potion stacks with reservation plaques, shelf labels, and one-click Batch Carrier packing/restocking.

```text
[Stick ] [      ] [Stick ]
[Planks] [Planks] [Planks]
[Stick ] [      ] [Stick ]
```

### Tools & Utilities

| Item | Crafting Recipe | Notes |
| --- | --- | --- |
| **Wooden Brewing Paddle** (`wooden_brewing_paddle`) | Vertical column: `Planks` / `Planks` / `Stick` | 64 durability (1 wear per completed productive brew). |
| **Iron Brewing Paddle** (`iron_brewing_paddle`) | Vertical column: `Iron Nugget` / `Iron Nugget` / `Stick` *(without Immersive Smithing)* | 256 durability. When **Immersive Smithing** (`[1.1,)` on `1.20.1`, `[1.3,)` on `1.21.1`) is installed, it is smithed from `2` Iron units + `1` Stick instead (and Smithing quality reduces wear). |
| **Batch Carrier** (`batch_carrier`) | Plus shape: `Planks` above, below, left, and right of a `Glass Bottle` | Carries 6 exact potion stacks; supports named loadouts, slot selection, and quick-equip (`Alt + E`). With **Immersive Tanning**, top `#forge:leather` (`1.20.1`) or `#c:leathers` (`1.21.1`) yields the cosmetic **Strapped** look. |
| **Brewer's Notebook** (`brewers_notebook`) | Shapeless: `Book` + `Glass Bottle` | Also granted automatically once when you first craft or pick up a Mortar or Kettle. |
| **Prepared Reagent Kit** (`prepared_reagent_kit`) | Produced at the Apothecary's Mortar | Stacks to 16 per reagent type and extraction score; 1 kit replaces 1 reagent (covering up to 3 servings). |
| **Recovery Batch** (`recovery_batch`) | Dropped if an active station is broken | Fire-resistant item holding an interrupted job whole; right-click an idle station of the same type to restore it. |
| **Spent Alchemical Salt** (`spent_alchemical_salt`) | Produced by Alembic reclamation | Shapeless crafts: `+ Ink Sac → 2× Gray Dye`; `+ Glass → Light Gray Stained Glass`; `+ Glass Pane → Light Gray Stained Glass Pane`. |

---

## Controls at a Glance

Right-clicking any station with an empty hand opens its **working view**—a close-up view over the apparatus with your hotbar kept at the bottom as a supply strip. Right-clicking with a valid supply item in hand inserts one unit directly into place.

All workshop bindings are rebindable under **Options → Controls → Key Binds → Immersive Brewing: Workshop** and never clash with movement keys outside the view.

### Working View Controls

| Action | Mouse | Keyboard |
| --- | --- | --- |
| Select / cycle a part | Point with cursor | `Tab` (next) / `Backspace` (previous) |
| Choose hotbar supply | Scroll wheel *(empty hand, off dials/valves)* | `1`–`9` |
| Use part (take tool, lift/tip bottle or dose, open spout, flip clamp/fitting/diverter) | `Left-Click` | `Enter` |
| Work held tool (stir, grind, fold) | Move mouse over bowl/liquid | Hold `Space` *(or toggle)* + `Arrow Keys` / `Page Up` / `Page Down` |
| Press with pestle | `Left-Click` bowl at target spot | Select bowl, press `Enter` |
| Sweep bottom of Kettle (paddle posture) | Hold `Left-Click` while stirring | `V` (toggles posture) |
| Put tool down / return bottle or dose / secondary action (open search on book) | `Right-Click` or click tool rest | `X` |
| Turn burner dial or Alembic valve | Scroll wheel over dial/valve, or drag | Select control, press `Up` / `Down` |
| Change effort (*Gentle*, *Normal*, *Firm*) | Scroll wheel while holding a tool | `F` |
| Batch action (place rest, pour/fill/collect all) | `Shift + Left-Click` | `C`, then click / `Enter` |
| Look closer / zoom inspect | `Middle-Click` | `Z` |
| Show / hide control help | — | `H` |
| Seal running batch / reopen sealed batch | Click lid or clamp | `L` (seal) / `Enter` on lid, clamp, or bowl |
| Open station inventory drawer | — | `I` |
| Open Kettle full recipe search | `Right-Click` book stand | `K` |
| Switch to nearby station (`3` blocks horiz., `1` block vert.) | — | `]` *(Right Bracket)* |
| Withdraw untouched batch (before 1st dose / condensation) | — | `Delete` |
| Start / stop free Practice (idle stations) | — | `P` |
| Open station's Brewer's Notebook chapter | — | `J` |
| Leave working view | — | `Esc`, `E` (Inventory), or movement key *(with empty hands)* |

### World Keybinds (`Immersive Brewing`)

| Default Key | Action |
| --- | --- |
| `Alt + E` | **Equip selected carrier potion**: moves 1 item from the held (or Curios `#curios:belt`) Batch Carrier's selected slot to your hotbar. |
| `F8` | **Station notice history**: opens a scrollable log of recent workshop notices. |

---

## First 10 Minutes Walkthrough

Here is the fastest path to brewing your first graded batch (**3× Potion of Swiftness**) by hand:

![Complete apothecary workshop featuring Apothecary's Mortar, Brewer's Kettle, Alembic, Apothecary Rack, and framed brewing tools](/screenshots/docs/immersive-brewing/apothecary-workshop-overview.webp "Full apothecary workshop combining Mortar prep, Kettle brewing, Alembic refinement, and Rack storage.")

1. **Craft the essentials:** Craft a **Brewer's Kettle** and a **Wooden Brewing Paddle**. Picking up the Kettle automatically grants you the **Brewer's Notebook** (press `Right-Click` with it anytime to read or launch free practice).
2. **Place and open the Kettle:** Set the Kettle down and `Right-Click` it with an empty hand. The camera glides into the close-up working view: bottle rail in front, dose tray & route book on the left, paddle rest on the right, burner dial & fuel hatch in front.
3. **Stage your supplies from the hotbar:** Gather `3` Water Bottles, `1` Nether Wart, `1` Sugar, and `1` Blaze Powder on your hotbar. Select each item (`1`–`9` or scroll wheel) and click where it belongs:
   - Bottles on the **front rail** (`Shift+Click` places up to all 3 at once)
   - Nether Wart and Sugar on the **left dose tray**
   - Blaze Powder in the **front fuel hatch** (1 powder provides `20` fuel charges)
   - Paddle on the **right paddle rest**
4. **Check the route page:** The open page on the Kettle's book stand updates automatically to show **Potion of Swiftness ×3** (`Nether Wart → Sugar`, `2` fuel charges). If multiple routes match your tray, click the book stand to turn pages.
5. **Pour the bottles:** Click a water bottle on the rail to pick it up, then click over the Kettle opening to pour it in—or `Shift+Click` one bottle to pour all three in sequence. This sets out the batch!
6. **Warm and dose:** Scroll up on the **burner dial** (to step `4`–`5`) until small bubbles begin rising. Pick up the **Nether Wart** dose cup from the tray and click the opening to tip it in.
7. **Stir while dissolving:** Pick up the **paddle** (`Left-Click`) and circle it through the liquid while pieces float. When the reaction settles (`The liquid is warm. Lift the next dose and tip it in.`), click the **Sugar** cup to put the paddle down and tip the sugar in.
8. **Tend the reaction & rest:** Sugar creates **light foam**—stir steadily and gently with the paddle while particles dissolve, keeping the burner around simmering (`46%–60%`), then turn the burner down (`0`–`2`), put the paddle back on its rest (`Right-Click` or `X`), and wait ~3 seconds for the surface to go calm.
9. **Bottle your batch:** When the cue says **Ready**, `Shift+Click` the **spout** to fill all three bottles in turn, then `Shift+Click` a bottle on the rail to collect them! Hover over a bottle to inspect its **Quality** score (`0–100`), grade (`Crude`, `Standard`, `Fine`, `Masterwork`), and effective duration.
10. **Level up with the Mortar:** Next time, grind your Sugar in an **Apothecary's Mortar** first to earn up to **Extraction 100** instead of the raw baseline `50`, unlocking the path to **Masterwork (`90–100`)** potions!

---

## Advancements

Immersive Brewing adds an **Immersive Brewing** advancement tab tracking key workshop milestones:

| Advancement | Trigger |
| --- | --- |
| **Immersive Brewing** *(Root)* | Craft or pick up an Apothecary's Mortar, Brewer's Kettle, or Alembic |
| **Open the Ingredient** | Prepare a reagent kit in an Apothecary's Mortar |
| **Tend the Living Brew** | Complete a brew in a Brewer's Kettle |
| **A Fine Batch** | Brew a batch of **Fine** quality (`70+`) or better |
| **Masterwork** | Brew a **Masterwork** batch (`90+`) |
| **Full Rack** | Complete a full **6-serving** batch |
| **Catch the Heart** | Purify a batch to raise its quality at the Alembic |
| **Nothing Wasted** | Reclaim unwanted potions into Spent Alchemical Salt at the Alembic |
| **Where Was I?** | Resume a sealed batch |

---

## Where to Go Next

- [Stations & Brewing](STATIONS_AND_BREWING.md) — Deep dive into Mortar reagent families, Kettle reaction families, paddle posture, Container Finishing, and Alembic purification/reclamation.
- [Quality & Storage](QUALITY_AND_STORAGE.md) — Exact quality & potency math, potion labeling, Apothecary Rack, and Batch Carrier loadouts.
- [Notebook, Ponder, JEI & Automation](NOTEBOOK_AND_HELPERS.md) — Brewer's Notebook workspace, free Practice, Ponder lessons, JEI/Jade, and hoppers/redstone.
- [FAQ & Troubleshooting](FAQ.md) — Quick answers if a batch seals, refuses to start, or drops a Recovery Batch.
