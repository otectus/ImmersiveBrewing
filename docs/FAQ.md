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
- **Modded potions:** Potions from other mods scale only if an **Effect Policy** covers their effects (built-in conditional packs cover **`31+`** potion and magic mods—including Apothecary, Apotheosis, Alex's Mobs, Alex's Caves, Ars Nouveau, More Potions, PotionsMaster, RPG Potions, Brewing Refined, Floral Tonics, Iron's Spellbooks, Cyclic, Eidolon, Undergarden, Abnormals, L2 Complements, Mythic Upgrades, and more) or if the mod implements [`IEffectQualityHandler`](API.md#ieffectqualityhandler).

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

### My batch is stuck in "held for recovery" (`RECOVERY`). How do I fix it?
A job is held when a required mod, adapter version, or datapack recipe went missing after the batch started, or if an event listener vetoed completion. Restore the missing mod/datapack, run `/reload`, and run `/immersivebrewing recover <x> <y> <z>` (or open the station) to revalidate and resume.

---

## Bug Report Checklist

When reporting an issue on the [Immersive Brewing issue tracker](https://github.com/otectus/ImmersiveBrewing/issues), please include:

1. **Versions:** Minecraft (`1.20.1` Forge `47.4.23` with Immersive Brewing `1.4.3`, or `1.21.1` NeoForge `21.1.268` with Immersive Brewing `1.4.2`), loader version, and versions of Patchouli, GeckoLib, Ponder (`1.0.91` / `1.0.69`), Flywheel, playerAnimator, JEI, Jade, or sister/potion mods present.
2. **Environment:** Singleplayer vs Dedicated Server, and whether client & server mod lists match.
3. **Diagnostics (if reproducible in-world):**
   - Output of `/immersivebrewing report` (`<world>/immersive_brewing/coverage-report.txt`)
   - Output of `/immersivebrewing inspect <x> <y> <z>` for the affected station
   - Output of `/immersivebrewing explain` while holding the affected potion
4. **Logs:** `logs/latest.log` (from both client and server if multiplayer).
