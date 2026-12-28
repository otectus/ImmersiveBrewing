# Stations and Hands-On Brewing

Every workstation in Immersive Brewing operates directly in the world. When you open a station's **working view** (`Right-Click` with an empty hand), the camera moves smoothly above the vessel so you can load supplies, operate dials and valves, stir or grind with tools, and bottle finished brews without modal GUI minigames.

---

## Working View Mechanics

### Direct World Loading & Batches
- **Empty-hand `Right-Click`:** Opens the working view.
- **Held-item `Right-Click`:** Inserts **1 unit** into the part you are aiming at (bottles onto the Kettle rail or Alembic input, reagents onto the Kettle tray or Mortar bowl, blaze powder into the burner hatch, paddle onto its rest).
- **Inside the working view:** Select supplies from your hotbar (`1`–`9` or scroll wheel) and click the target part to load 1 unit, or `Shift+Click` (`C` then click) to load the rest of the stack.
- **Switching stations (`]` / Right Bracket):** Jumps your working view directly to the nearest station or Apothecary Rack within `3` blocks horizontally and `1` block vertically (if reachable and unobstructed).
- **Opening the drawer (`I`):** Opens the traditional inventory slot view for maintenance, toggling the Kettle's comparator mode, or viewing legacy 1.1 batches.

### Sealing, Interruptions, and Recovery
- **Attended batches:** A running Kettle, Mortar, or Alembic purification advances while the brewer—or any helper who performed a productive action—stays within **`participantRange`** (`8.0` blocks by default).
- **Automatic sealing:** If nobody stays in range for `workshop.unattendedGraceTicks` (`40` ticks / `2` seconds by default), or when the chunk unloads or the server stops, the batch **seals itself**. Sealing shuts off the burner, rests tools, and freezes progress with zero loss or rerolling.
- **No-Room & Output-Blocked Recovery (`1.5.0+`):** Finishing a Kettle batch, packaging Mortar kits, or completing Alembic purification/reclamation validates exact destination space first and **never drops overflow onto the floor**. If a reserved rack hole, by-product shelf, Mortar kit shelf, or Alembic output slot is obstructed when outputs materialize, the station holds the job cleanly in `RECOVERY` (`output_blocked` / `no_room`) and highlights the exact blocking slot (`clear_slot` / `blockingSlot`). Clearing the actual obstruction lets the station revalidate and resume once without losing, duplicating, or rerolling finished outputs.
- **Approved Assists (`1.5.0+`):** Players who enable `assistance.requestAssist` ask the server for wider Kettle ideal heat bands (up to `assistance.maxAssistBandMultiplier`, default `1.25×`). Approved assist multipliers are snapshotted into each new batch and matched identically in free Practice without reducing the `0–100` quality ceiling.
- **Manual sealing (`L` or clicking the Kettle lid / Alembic clamp):** Seal at any time; use `Enter` or click the lid/clamp/bowl to reopen and continue.
- **Cooperation & Part Leases:** Multiple players can tend one station together (up to `5` credited participants). Whichever player grabs a tool or adjusts a control holds a short lease on that part so helpers can tend the burner or cups simultaneously without stealing your paddle. The original brewer stays credited on finished potions.
- **Withdrawing (`Delete`):** You can withdraw a Kettle batch cleanly with all materials returned **before the first dose is tipped in**, or an Alembic purification **before condensation starts** (coolant is refunded too).
- **Recovery Batches:** Breaking a station with an open job drops a single fire-resistant **Recovery Batch** item holding every reserved bottle, reagent, fuel charge, and exact process state. `Right-Click` an idle station of the same type with it to reinstall and resume.

---

## 1. Apothecary's Mortar

The Mortar prepares raw effect reagents into **Prepared Reagent Kits**, raising their **Extraction (`E`)** score from the raw baseline of `50` up to `100`. Preparing reagents is optional for every recipe—raw items still work at `E = 50`—but preparing them is required to reach **Masterwork (`90–100`)** potions.

![Apothecary's Mortar filled with crushed white sugar crystals, stone pestle, wooden scraper, and front dose cup](/screenshots/docs/immersive-brewing/mortar-reagent-grinding.webp "Grind raw reagents at the Mortar to prepare measured reaction doses.")

### How to Use the Mortar
1. **Load 1–4 units** of a preparable reagent into the bowl (4 units take only `1.6×` the work of 1 unit, not `4×`).
2. **Take up the Pestle** (`Left-Click` the pestle rest).
3. **Press (`Left-Click` bowl / `Enter`) and Grind (move cursor / `Space` + movement keys):**
   - The bowl is divided into **5 zones** (center + 4 quarters). Working one spot too hard while leaving others raw hurts your evenness score.
   - Adjust your effort (*Gentle*, *Normal*, *Firm*) with the **scroll wheel** or **`F`**.
   - Avoid **overworking** past the texture endpoint—excess work creates **fines** (dust) or froth, lowering your **Restraint** score.
4. **Fold with the Scraper:** Pick up the **Scraper** and sweep across the bowl to redistribute uneven material between zones and scrape rim paste or froth back into the mix.
5. **Collect into the Dose Cup:** When the cue says the texture is ready (`An even powder`, `A consistent paste`, etc.), click the **Dose Cup** on the front ledge to scrape the finished kits onto the rear kit shelf (`1` kit per input unit, stacking up to `16` for identical extraction).

### Reagent Material Families

| Family | Behavior & Technique | Built-In Vanilla Reagents |
| --- | --- | --- |
| **Crystalline** | Crack coarse crystals with *Firm* presses, then switch to *Gentle* short arcs before they turn to fine dust. | `Sugar`, `Blaze Powder` *(+ `Breeze Rod`, `Stone` on `1.21.1`)* |
| **Fibrous** | Long strands resist heavy crushing; use moderate circular drawing and fold often with the scraper to mix outer zones. | `Glistering Melon Slice`, `Golden Carrot`, `Phantom Membrane`, `Rabbit's Foot` *(+ `Cobweb` on `1.21.1`)* |
| **Soft** | Low, even pressure prevents paste from creeping up the rim; scrape rim paste back in with the scraper. | `Fermented Spider Eye`, `Pufferfish`, `Spider Eye` *(+ `Slime Block` on `1.21.1`)* |
| **Brittle** | Shatters quickly under light presses (`PRESS`); heavy force makes excess fines immediately. | `Ghast Tear`, `Turtle Helmet` |
| **Liquid** | Swept and folded rather than crushed (presses do almost nothing and froth/aerate it); let froth rest and fold gently. | `Magma Cream` |

> **Raw-only reagents (no Mortar preparation):** `Nether Wart`, `Redstone`, `Glowstone Dust`, `Gunpowder`, and `Dragon's Breath` have no preparation profile and are used raw in the Kettle.

---

## 2. Brewer's Kettle

The Kettle brews **1 to 6 bottles** of one potion type in a single batch and generates your **Control (`C`)** score (`75%` of total potion quality).

![Lit copper Brewer's Kettle simmering over live firebox flames with three bottles queued on the front rail](/screenshots/docs/immersive-brewing/brewers-kettle-hearth-setup.webp "Copper Brewer's Kettle simmering over live heat with bottles ready underneath.")

### Kettle Step-by-Step Workflow

![Overhead working view of the Brewer's Kettle showing simmering liquid, open route page on the book stand, reagent dose cups, and queued bottles](/screenshots/docs/immersive-brewing/kettle-hands-on-stirring.webp "Direct hands-on brewing focus: maintain target heat and circulation matching the reaction family.")

1. **Load the Kettle:**
   - **Bottle Rail (front):** `1`–`6` matching base bottles (Water Bottles, Awkward Potions, or existing potions to extend/corrupt/convert). Empty `Glass Bottles` can be filled in an idle Kettle rail by right-clicking with a **Water Bucket** (fills up to 4 bottles at `250 mB` each) or via water pipes.
   - **Dose Tray (left):** Place the reagents for your desired chain in order.
   - **Fuel Hatch (low on firebox front):** Place **Blaze Powder** (`20` charges each by default; `1` charge per reagent step per 3 servings). In `1.4.3+`, the ember glow sits behind the firebox grate so embers remain visible through the slits as heat rises.
   - **Paddle Rest (right):** Place a **Wooden** or **Iron Brewing Paddle**.
   - **Lid (rear):** Full-width copper lid leaning behind the vessel when open; click (`L`) to seal the batch.
2. **Pick or Cycle Route:** The small recipe page on the **book stand** previews what your staged supplies can brew, highlights missing items with translucent ghosts, and shows exact costs. Click the book stand to turn pages if multiple routes fit, or `Right-Click` (`K`) to open the full searchable recipe planner.
   - Plans automatically chain up to `8` steps (e.g., `Water → Awkward → Swiftness → Extended Swiftness → Splash`). Starting from an intermediate potion only charges the remaining steps.
3. **Pour Bottles (`CHARGING`):** Lift a bottle from the rail (`Left-Click`) and click over the Kettle opening to tip it in—or `Shift+Click` (`C`) to pour all staged bottles in sequence. Pouring starts and reserves the batch.
4. **Warm Up (`HEATING`):** Scroll or drag the **burner dial** (`0`–`8`) to heat the liquid. Liquid temperature follows the burner with **thermal inertia** (larger batches warm and cool more slowly), so ease the dial ahead of time to avoid overshooting into a rolling boil.
5. **Tip First Dose (`WAITING_DOSE`):** Once small bubbles appear (the workable heat threshold), click the first **dose cup** and tip it into the opening. Tipping a dose into cold liquid lowers your **Dosing (`25%`)** score and temporarily cools the brew.
6. **Tend the Reaction (`REACTING`):**
   - Use the **Paddle** while undissolved pieces remain, or to tame **agitation trouble** specific to the recipe's reaction family. Stirring is **not** blindly required for every moment—some families punish over-stirring!
   - **Paddle Posture (`Hold Left-Click` while moving, or toggle `V`):** Switch between **surface folding** and **bottom sweeping**. Bottom sweeping lifts **Dense Sediment**, helps blend **Magma Streaks**, and calms **Light Foam**; surface strokes draw in **Floating Motes**.
   - Keep liquid temperature inside the **ideal heat band** (`40%` of Control) and keep surface trouble low (`35%` of Control).
7. **Repeat Doses & Rest (`RESTING`):** Tip each remaining dose cup when prompted (`The liquid is warm. Lift the next dose and tip it in.`). After the final reaction finishes, turn the burner down (`0`–`2`), rest the paddle (`Right-Click` or `X`), and let the surface stay calm for the **rest period** (`3–4` seconds, scaled by `workshop.restTimeMultiplier`). If settling is disturbed, the cue names the exact blocker in priority order: **heat** (`rest_heat`) → **circulation** (`rest_motion`) → **surface trouble** (`rest_trouble`).
8. **Bottle (`READY`):** Once finalized, open the **spout** (`Shift+Click` fills every bottle in turn at `workshop.fillIntervalTicks` spacing) and collect your finished bottles from the rail (`Shift+Click` takes them all). The spout marker appears only once a finalized `READY` portion exists.

![Finished brew pouring from the Brewer's Kettle spout into glass bottles on the front rail beside a stocked Apothecary Rack](/screenshots/docs/immersive-brewing/finished-brew-bottle-tooltip.webp "Bottle finalized brews directly from the Kettle spout onto the front rail.")

### Reaction Families (9 Core Presets + 4 Shipped Data Families)

Every brew follows a reaction family (chosen by the brew profile, final effect reagent, or server reagent config) with its own temperature window, surface cues, and paddle rules. Immersive Brewing ships **9 core reaction presets** plus **4 data-defined reaction families** (`13` total under `data/immersive_brewing/immersive_brewing/reaction_families/*.json`), and server datapacks can define additional custom families on top of those presets ([Pack Author Guide](PACK_AUTHORS.md#0-reaction-families)):

| Family | Ideal Heat Band | Step / Rest Time | How to Handle It | Example Reagents |
| --- | --- | --- | --- | --- |
| **Generic** | `46%–60%` | `9s` / `3s` | Balanced default. Moderate stirring dissolves doses without churning (`< 70%` circulation). | Base / fallback |
| **Light Foam** | `46%–60%` | `9s` / `3s` | Over-stirring whips up rising froth. Use gentle, slow strokes (deep gentle folds calm foam faster). | Sugar |
| **Dense Sediment** | `50%–64%` | `10s` / `4s` | Heavy particles settle if liquid goes still. Use **bottom sweeps** (`Hold Left-Click` / `V`) broadly to lift sediment. | Blaze Powder, Turtle Helmet *(+ `Stone` on `1.21.1`)* |
| **Delicate Shimmer** | `38%–52%` | `9s` / `3s` | Fragile surface breaks under high heat (`> 62%`) or fast stirring (`> 50%`). Keep heat low and fold gently. | Ghast Tear, Glistering Melon |
| **Magma Streaks** | `50%–66%` | `10s` / `3s` | Thick ribbons resist cold liquid (`≤ 52%`). Keep heat warm and circulate steadily (bottom sweeps help) until uniform. | Magma Cream |
| **Suspended Bubbles** | `44%–58%` | `9s` / `3s` | Thrashing traps gas bubbles (`> 60%` circulation). Use calm, moderate stirring (`5%–45%`) and gentle heat. | Pufferfish |
| **Dark Whorls** | `42%–56%` | `8s` / `3s` | Dark ribbons disperse under steady mixing (`> 25%` circulation), then clarify at rest. | Spider Eye, Fermented Spider Eye |
| **Aligning Glints** | `44%–58%` | `9s` / `4s` | Stir while grains remain undissolved (`> 15%`), then **stop stirring** once dissolved so glints align. | Golden Carrot |
| **Floating Motes** | `44%–58%` | `9s` / `3s` | Motes ride the top surface. Use gentle, broad **surface strokes** (avoid deep posture or thrashing). | Rabbit's Foot, Phantom Membrane *(+ `Breeze Rod`, `Cobweb` on `1.21.1`)* |
| **Arcane Resonance** *(data)* | `42%–56%` | `9s` / `3.5s` | Aetheric rings chime on **surface folds** (`< 52%` circulation); ease back once dissolved so rings align cleanly. | Modded arcane & spell reagents |
| **Crystalline Bloom** *(data)* | `48%–64%` | `10s` / `4.5s` | Heavy mineral grains bed down quickly; sweep broad **bottom arcs** (`22%–58%` circulation) and settle patiently. | Modded mineral & crystal reagents |
| **Viscous Ichor** *(data)* | `52%–68%` | `10s` / `4s` | Thick ichor pools below; keep heat warm and sweep slowly across the **bottom** (`18%–62%` circulation). | `Slime Block` *(`1.21.1` Oozing)* & ichor reagents |
| **Volatile Spores** *(data)* | `36%–50%` | `8.5s` / `3s` | Spores skate on top and overheat past `62%`; fold gently at the **surface** (`10%–44%` circulation) and guard low heat. | Modded fungal & spore reagents |

### Quick Container Finishing
When turning already-brewed potions into **Splash** (`Gunpowder`) or **Lingering** (`Dragon's Breath`) variants (when `quickFinishing = true`), the Kettle mounts the **finishing fitting** instead of running a reaction minigame:
1. Tip the modifier (`Gunpowder` / `Dragon's Breath`) into the fitting.
2. Close the fitting and wait for the settle duration (`7` seconds by default).
3. Collect your bottles—all original quality scores, labels, and custom tags are preserved without re-scoring.

> **Finished bottles remaining on the rack (`1.4.2+`):** When finished bottles sit on the Kettle rack and `quickFinishing = true`, the Kettle plan list filters down to only the container-finishing routes that can finish those bottles in place; all other routes wait behind the `"collect the finished bottles"` prompt instead of appearing grayed out.

---

## 3. Alembic

The Alembic has two modes selectable via the **Mode Fitting** on the side of the onion head while idle (and previews the outcome of both operations before you commit):

![Copper and glass Alembic distilling golden potion condensate through its water-cooled condenser into the receiver](/screenshots/docs/immersive-brewing/alembic-distillation-process.webp "Refines finished potions via Purification upgrades or breaks down spare bottles with Reclamation.")

### Mode A: Purification (`3 → 2` or `6 → 4`)
Purifies **3 identical, unrefined potions** (same canonical potion, same quality) into **2 higher-quality bottles** (or **6 into 4**), returning the sacrificed glass bottles (`1` or `2` bottles).
- **Limits:** Can raise quality up to the recipe/server cap (**`70`**, Fine grade—never Masterwork), and each batch lineage can only be purified **once** by default (`maxPurificationsPerLineage = 1`). Potions already at or above the cap cannot be purified.
- **Setup:**
  1. Fill the **Coolant Jacket** with water using a **Water Bucket** (`1000 mB`), Water Bottle, or fluid pipes (`250 mB` per group of 3 by default).
  2. Place `3` or `6` identical potions in the input, plus `1` Blaze Powder fuel charge per group.
  3. Set the **Mode Fitting** to **Purify** and tip the charge into the boiler.
- **Operating the Still:**
  1. Close the **Clamp** (`Left-Click` / `Enter`).
  2. Open the **Burner Valve** (`1`–`4`, aim for steady middle heat `60%–80%`).
  3. Open the **Coolant Valve** (`1`–`4`) to match vapour flow—too little coolant wastes vapour; over-cooling (`coolant > vapour + 0.45`) chokes the coil.
  4. Watch the condensate stream and flip the **Diverter Lever** between **Waste** and **Receiver**:
     - `0%–20%` (**Cloudy Heads**): Route to **Waste**.
     - `20%–78%` (**Clear Heart**): Flip Diverter to **Receiver**!
     - `78%–100%` (**Hazy Tails**): Flip Diverter back to **Waste** before haze contaminates the receiver!
- **Scoring (`D`):** `50%` Collection (heart caught minus `alembic.impurityPenalty` × impurities caught, default `1.5×`), `30%` Thermal steadiness, `20%` Coolant matching. If `D >= 35`, output quality becomes `max(Q_in, min(cap, round(50 + 0.2D)))`; if `D < 35`, original quality is kept. Output count is bounded by `alembic.maxYieldPerGroup` (default `5`), and prior outputs on the Alembic shelf stay visible alongside the idle preview (`collect_first`) instead of hiding it.

### Mode B: Reclamation (`3 → Salt + 3 Bottles`)
Switch the **Mode Fitting** to **Reclaim** to break down unwanted potions (including water/mundane or failed batches) into **Spent Alchemical Salt** (`1` per group of `3`) and **all `3` Glass Bottles** intact.
- Reclamation is **passive**: once started (`1` Blaze Powder charge per group), it runs automatically over `200 × alembic.reclaimTimeMultiplier` ticks (`10` seconds by default) without requiring a player to stand nearby. Stopping early refunds only eligible inputs when input space allows; late `no_room` holds the finished outputs safely in `RECOVERY` until space is cleared.
