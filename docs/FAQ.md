# FAQ and Troubleshooting

Quick answers for common gameplay, multiplayer, compatibility, and camera questions, plus a checklist for bug reports.

---

## Gameplay & Stations

### Why won't my Brewer's Kettle start when I click a bottle or the book?
Check the route page on the Kettle's book stand for missing-item ghosts and notice cues:
- **Bottles must be identical** (e.g., all Water Bottles or all Awkward Potions—no mixing potion types or empty Glass Bottles).
- **Paddle required:** A Wooden or Iron Brewing Paddle must sit on the right paddle rest.
- **Fuel charges:** Make sure Blaze Powder is loaded in the fuel hatch (`1` charge per reagent step per `3` servings).
- **Empty by-product slots:** Multi-step recipes using Dragon's Breath need free room on the rear by-product shelf.
- **Unfinished batch:** Collect any completed bottles sitting on the rail before setting out a new batch.
- **Start by tipping a bottle:** Staging supplies only previews the route; lift a bottle from the rail and click the Kettle opening (or `Shift+Click` a bottle) to actually start the batch.

### Why did my batch seal itself when I walked away?
Hands-on batches are **attended**: if neither you nor a helper stays within `participantRange` (`8` blocks by default) for ~`2` seconds, or if the chunk unloads / server restarts, the station automatically seals the batch, shuts off the burner, and saves your progress. Nothing is lost or rerolled—click the Kettle **lid**, Alembic **clamp**, or Mortar **bowl** (or press `Enter` on it) to reopen and resume right where you left off.

### I broke my Kettle / Mortar / Alembic mid-batch—did I lose my potions?
No. Breaking a station with an active, sealed, or recovery job drops a fire-resistant **Recovery Batch** item holding every reserved bottle, reagent, fuel charge, and exact process state. Place an idle station of the **same kind**, hold the Recovery Batch, and `Right-Click` the station to reinstall and resume.

### Why won't my Apothecary's Mortar accept Nether Wart, Redstone, Glowstone, or Gunpowder?
Only **effect reagents** with a preparation profile can be ground in the Mortar. Base (`Nether Wart`), modifier (`Redstone`, `Glowstone Dust`), and container (`Gunpowder`, `Dragon's Breath`) ingredients have no preparation step and always count at baseline `50` in the Kettle. Use `/immersivebrewing profile <item>` as an operator to check any item's profile.

### Why did my potion stay at Quality 50, or why didn't its duration change?
- **Exact `Q = 50`:** A score of `50` matches vanilla exactly (`1.00×` duration, `32` ticks drinking).
- **Unscaled effects:** Amplifiers, **Instant Health / Instant Damage**, **infinite durations**, **foreign `CustomPotionEffects`**, and **mixed bundles** like **Potion of the Turtle Master** keep their exact native durations (`metadata-only` for effects; drinking speed still scales).
- **Modifiers / vanilla stands:** Adding Redstone or Glowstone caps quality at the input potion's quality. Re-brewing a graded potion on a **vanilla Brewing Stand** resets quality to `50` unless only the container changed.
- **Modded potions:** Potions from other mods scale only if an **Effect Policy** covers their effects (built-in conditional packs cover **`37`** potion and magic modules—including Apothecary, Apotheosis, Alex's Mobs, Alex's Caves, Ars Nouveau, More Potions, PotionsMaster, RPG Potions, Gulliver Unbound, Shule's Potions, Brewing Refined, Floral Tonics, Iron's Spellbooks, Cyclic, Eidolon, Undergarden, Abnormals, L2 Complements, Mythic Upgrades, and more) or if the mod implements [`IEffectQualityHandler`](API.md#ieffectqualityhandler).

### Why can't I purify my potions in the Alembic?
Check the Alembic's mode preview before pouring:
- **Identical batch required:** All `3` (or `6`) potions must be the exact same potion item, canonical contents, and quality.
- **Already purified or above cap:** By default (`purificationQualityCap = 70`, `maxPurificationsPerLineage = 1`), a batch can be purified **once** and only if its quality is **below `70`**.
- **Coolant required:** The coolant jacket needs at least `250 mB` of water per group of `3` (fill with a Water Bucket, Water Bottle, or water pipe).
- **Empty potions:** Potions with no effects (Water, Awkward, Mundane, Thick) cannot be purified—switch the mode fitting to **Reclaim** to recover Spent Alchemical Salt and glass bottles instead.

### Why can't I reach Masterwork (`90–100`) using raw ingredients?
Quality is `Q = round((E + 3C) / 4)`. Raw preparable reagents default to Extraction `E = 50`, which caps even a perfect `C = 100` Kettle run at **`Q = 88` (`Fine`)**. Prepare your effect reagents in the **Apothecary's Mortar** first to earn `E > 58` and unlock **Masterwork**.

---

## Controls, Camera & Libraries

### Why doesn't the close-up camera glide when I open a station?
Check `config/immersive_brewing-client.toml`:
- **`workshop.cameraStyle`:** If set to `EYE`, the camera stays at your eyes; if `INSTANT` (or `AUTO` with `display.reducedMotion = true`), it cuts instead of gliding.
- **Legacy migration:** If `workshop.cameraMode` was previously `DIRECT` while `cameraStyle = AUTO`, the game preserves your eye-level preference. Set `cameraStyle = "CLOSE_UP"` to enable the close-up glide.
- **Block obstruction:** If solid blocks block the authored overhead shots around the station, the camera safely falls back to your eyes and shows a one-time notice instead of clipping into walls.

### Why can't multiplayer players connect when Ponder is installed?
**Ponder's own network channel refuses connections if only one side has Ponder installed (`1.0.91` on Forge `1.20.1`; `1.0.69` paired with Flywheel `1.0.7` on NeoForge `1.21.1`).** If players have Ponder on their clients, install Ponder on the server too (Flywheel remains client-only). Alternatively, removing Ponder on clients works smoothly on servers without Ponder—the Notebook's Watch buttons disable gracefully while in-game Practice (`P`) stays active.

### Why aren't my graded Tipped Arrows keeping their quality?
Tipped Arrow quality preservation requires Immersive Brewing's override of `minecraft:tipped_arrow`. If another mod or datapack overwrites `data/minecraft/recipes/tipped_arrow.json` (`1.20.1`) or `data/minecraft/recipe/tipped_arrow.json` (`1.21.1`), crafted arrows revert to ordinary quality `50`. Run `/immersivebrewing report` or check the Brewer's Notebook **Compatibility** page to see if an override conflict was detected.

---

## Server & Pack Owners

### Why does a vanilla Brewing Stand refuse to brew my potions?
The world's `<world>/serverconfig/immersive_brewing-server.toml` has `brewing.brewingMode` set to `REPLACE_COVERED` (or `DISABLED`). Switch `brewingMode = "COEXIST"` if you want vanilla Brewing Stands to remain active alongside the Kettle.

### Why does the Kettle planner or Alembic say "Waiting for brewing data from the server..." or refuse starts after joining?
In `1.5.0` (Protocol `10`), the client holds new batch starts and JEI transfers until the server's `EffectivePolicy`, brewing definitions, and catalog support commit as a single matching epoch. If packets are delayed, the client automatically retries once after `200` ticks (`sync_retry`). If the retry still fails (`sync_failed`), reconnect to the server (and confirm both sides run the exact same `1.5.0` build and no proxy/packet-size cap dropped the chunked sync).

### Why is my batch held for "no room for the output" (`output_blocked` / `no_room`)?
Immersive Brewing `1.5.0` validates exact output slot availability before committing Kettle finishing, Mortar kit packaging, or Alembic purification/reclamation and **never drops overflow on the floor**. Look at the highlighted blocking slot (`blockingSlot`) on the station (or run `/immersivebrewing inspect <x> <y> <z>`), clear that specific slot (clearing an unrelated slot will not release the hold), and reopen/resume the station—all finished items and paid costs stay intact and materialize exactly once.

### My batch is stuck in "held for recovery" (`RECOVERY`). How do I fix it?
A job is held when a required mod, adapter version, or datapack recipe/legacy custom family went missing after the batch started, an output slot is obstructed (`output_blocked` / `no_room`), or an event listener vetoed completion. Restore the missing mod/datapack (or clear the highlighted blocking slot), run `/reload` if data changed, and run `/immersivebrewing recover <x> <y> <z>` (or reopen the station) to revalidate and resume.

### Why did EMI not update recipes after `/reload`?
Immersive Brewing provides a native **JEI** plugin that coalesces recipe, tag, policy, and catalog updates into a single refresh. No native EMI plugin is shipped; if you run EMI's JEI compatibility bridge and recipes look stale after a live `/reload`, reconnect or trigger EMI's own recipe reload.

### Can pack makers configure stations to output ordinary items other than potions?
Yes, in two explicit datapack ways (see [Pack Author Guide](PACK_AUTHORS.md#1b-pack-authored-non-potion-kettle-item-outputs-kettle_outputs--immersive_brewingdatapack_output)):
- **Brewer's Kettle (`kettle_outputs` + `immersive_brewing:datapack_output`):** Pair a `data/<ns>/immersive_brewing/kettle_outputs/<name>.json` rule (`result`, optional `remainder` `1..4`, `batch`, and `quality_mode: "neutral"` or `"metadata_only"`) with an `immersive_brewing:infusion` recipe naming `"adapter": "immersive_brewing:datapack_output"`. Each serving slot transforms `1` input bottle into `1` deterministic item output (stackable with vanilla items when `quality_mode = "neutral"`), while privileged/container items and arbitrary NBT/components remain default-denied and vanilla Brewing Stands stay unaffected.
- **Alembic Reclamation (`immersive_brewing:reclamation`):** Reclamation recipes accept any safe registry item and count (`1..4`) in `result`.

### How does Immersive Brewing work with Shule's Potions or other cauldron-alchemy mods?
Mods with their own stateful fluid cauldrons (such as **Shule's Potions** on Forge `1.20.1`, Hexerei, Reliquary, or Botania's Botanical Brewery) keep their native cauldron/brewery mechanics untouched (`REPLACE_COVERED` never disables them). For **Shule's Potions `0.5.1`**, Immersive Brewing ships conditional Mortar/Kettle reagent profiles for 20 Shule ingredients, duration-scaling effect policies for 16 finite Shule effects (leaving instant and internal status markers unscaled), and `#immersive_brewing:carrier_storable` support for single-dose `250 mB` `small_potion_bottle` and `throwable_potion_bottle` items (multi-dose `500`/`750 mB` bottles and `potion_barrel` stay excluded so partial-dose ownership cannot be lost).

### Why didn't my inspection panel show up (or why did two overlays appear)?
Under `display.inspectionMode = AUTO` (default), Immersive Brewing hides its built-in inspection panel whenever **`jade`**, **`theoneprobe`**, or **`wthit`** is installed. If you disabled that external overlay inside its own settings, set `display.inspectionMode = "ALWAYS"` (with `display.inspectionHints = true`). Set `"OFF"` to hide the built-in panel completely.

### Why did an old station open a 2D minigame screen instead of working in-world?
All newly started batches in `1.2.0` through `1.5.0` run hands-on at the in-world apparatus. However, if a world upgraded from **`1.1.x`** still had an unfinished schema-2 batch saved mid-run, Immersive Brewing preserves that batch intact (`LEGACY_RESUME`) and lets you finish it once through its original `1.1` screen via *Finish the existing batch* on the station's book stand or drawer:

![Legacy 1.1 Kettle brewing minigame screen retained solely for finishing saved 1.1 world batches](/screenshots/docs/immersive-brewing/kettle-minigame-heat-control.webp "Saved 1.1 Kettle batches finish once through their original draft-and-circulation screen before the station switches to hands-on brewing.")

![Legacy 1.1 Alembic purification minigame screen retained solely for finishing saved 1.1 world batches](/screenshots/docs/immersive-brewing/alembic-minigame-condenser.webp "Saved 1.1 Alembic batches finish once through their original still-and-receiver screen.")

---

## Bug Report Checklist

When reporting an issue on the [Immersive Brewing issue tracker](https://github.com/otectus/ImmersiveBrewing/issues), please include:

1. **Versions:** Minecraft & loader (`1.20.1` Forge `47.4.23` on Java 17, or `1.21.1` NeoForge `21.1.268` on Java 21, running Immersive Brewing `1.5.0`, Protocol `10`), plus versions of Patchouli, GeckoLib, Ponder (`1.0.91` on `1.20.1` / `1.0.69` on `1.21.1`), Flywheel, playerAnimator, JEI, Jade/TOP/WTHIT, Curios, or sister/potion mods present.
2. **Environment:** Singleplayer vs Dedicated Server, and whether client & server mod lists match.
3. **Diagnostics (if reproducible in-world):**
   - Output of `/immersivebrewing report` (`<world>/immersive_brewing/coverage-report.txt`)
   - Output of `/immersivebrewing inspect <x> <y> <z>` for the affected station
   - Output of `/immersivebrewing explain` while holding the affected potion
4. **Logs:** `logs/latest.log` (from both client and server if multiplayer).
