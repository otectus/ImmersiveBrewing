# Commands

Immersive Brewing registers a single root command `/immersivebrewing` with public practice commands and operator-level (`permission level 2`) diagnostics. Diagnostic output is sent **only to the command caller**—never broadcast to public chat—and never reveals private potion labels or foreign NBT. No command completes work or grants items/scores.

---

## Public Commands (Permission Level `0`)

| Syntax | Who Can Run | Effect |
| --- | --- | --- |
| `/immersivebrewing help` | Anyone | Prints a brief summary of public commands (and operator subcommands if caller has permission level `2`). |
| `/immersivebrewing practice <preparation\|brewing\|distillation>` | Any player | Starts a free, client-only Practice session at the player's client using the default setup for that station kind. |
| `/immersivebrewing practice <preparation\|brewing\|distillation> <profile>` | Any player | Starts a free, client-only Practice session using a specific profile ID (e.g., `immersive_brewing:light_foam` or `immersive_brewing:sugar`). |

---

## Operator & Pack-Author Commands (Permission Level `2`)

| Syntax | Arguments | Effect |
| --- | --- | --- |
| `/immersivebrewing report` | None | Audits every loaded infusion recipe, datapack and `reagents.mappings` config error/warning (including `reagents.rejectInvalidReload` status), custom family and `kettle_outputs` counts, built-in compat denial counts (`1,412` ownership records across `37` modules), replacement coverage, and uncovered `BrewingRecipeRegistry` (`1.20.1`) / `PotionBrewing` (`1.21.1`) transformations, writing the full report to `<world>/immersive_brewing/coverage-report.txt` and printing summary counts in chat. |
| `/immersivebrewing recipe` | *(Hold input potion in main hand)* | Lists up to `15` validated Kettle plans starting from the held potion (with reagent costs and fuel charges for `3` servings, plus `[contextual]` tags). |
| `/immersivebrewing recipe <id>` | `<id>`: ResourceLocation of an infusion recipe | Prints the validation status (`supported`, `metadata_only`, `excluded`, `unsupported`), reason, and any warnings for that recipe ID. |
| `/immersivebrewing profile <item>` | `<item>`: Item ID (e.g., `minecraft:sugar`) | Inspects reagent preparation and reaction resolution for an item: whether it is excluded, which reagent profile won (including config provenance such as `serverconfig:reagents.mappings[0]` and `[operator override]`), its selector layer (`explicit`, `recipe`, `id`, `tag`, `namespace`, `fallback`), priority/tie-break notes, preparation parameters, and resolved workshop reaction family ID (plus custom display name when customized). |
| `/immersivebrewing inspect <pos>` | `<pos>`: Loaded block coordinates of a station | Prints live station status, burner fuel charges, active controller, job ledger contents (inputs, reserved slots, resumes, data generation, schema/process version), bounded recovery reason and blocking slot when held, hands-on snapshot (`kettle`/`mortar`/`alembic`/`finishing`), held part leases, and credited assistants. |
| `/immersivebrewing quality` | *(Hold item in main hand)* | Prints the held item's brewing metadata (`immersive_brewing` NBT on `1.20.1` / `immersive_brewing:brewing_metadata` component on `1.21.1`: `Q`, grade, `E`, `C`, purifications, lineage hex, label presence) and compares canonical vs effective effect durations. Reports if an item has newer-schema data or is metadata-only. |
| `/immersivebrewing explain` | *(Hold potion in main hand)* | Runs `/immersivebrewing quality`, then explains the effect-policy treatment for each registered effect (policy ID, selector layer, scaling curve/bounds, bundle/infinite/metadata-only reason, and foreign `CustomPotionEffects` preservation). |
| `/immersivebrewing explain plan <key>` | `<key>`: Stable `PlanKey` string *(from a journal entry or report)* | Re-resolves that exact route against active recipes and the player's currently open Kettle tray (if open). Shows each step's recipe ID, adapter ID/version, inputs/outputs, `contentsPolicy`, quick-finishing eligibility, contextual flag, generation, and resolved hands-on workshop profile/estimated duration. |
| `/immersivebrewing session list` | None | Lists active legacy 1.1 minigame sessions, running hands-on physical station batches, and open working views (player/brewer, station, operation, coordinates, dimension, leases). |
| `/immersivebrewing session seal <player>` | `<player>`: Online player selector or offline brewer name | Seals that player's active legacy 1.1 minigame session and/or any running hands-on station batch they are brewing (even if offline, when given by plain username), assisting, leasing, or viewing (`session.immersive_brewing.end.operator`) without losing materials. |
| `/immersivebrewing session seal <pos>` | `<pos>`: Loaded block coordinates of a station | Seals any active legacy 1.1 session or running hands-on physical batch at `<pos>` (`session.immersive_brewing.end.operator`) so operators can halt an unattended or wedged station cleanly. |
| `/immersivebrewing recover <pos>` | `<pos>`: Loaded block coordinates of a station | Revalidates a held recovery job ledger at `<pos>` against currently loaded mods, recipes, and definitions; reports the resulting state (`SEALED` if resolvable, or `RECOVERY` with the blocking reason). |

---

## Common Workflows

- **Auditing a new modpack or datapack:** Run `/reload`, then `/immersivebrewing report`, and check `<world>/immersive_brewing/coverage-report.txt` for any `UNSUPPORTED` recipes, `EXCLUDED` entries, or `tipped_arrow` override warnings.
- **Debugging why a reagent isn't grinding in the Mortar:** Run `/immersivebrewing profile <mod:item>` to see if an exclusion blocked it or which profile layer won.
- **Diagnosing sync or recovery holds:** Check `/immersivebrewing inspect <x> <y> <z>` for the exact `recoveryReason` and `blockingSlot`, verify `reagents.mappings` lines with `/immersivebrewing report` (especially when `reagents.rejectInvalidReload = true`), and run `/immersivebrewing recover <x> <y> <z>` after restoring missing data or clearing blocked output slots.
