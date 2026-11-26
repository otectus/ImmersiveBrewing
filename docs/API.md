# Immersive Brewing API

API version **1** (`ImmersiveBrewingAPI.VERSION`), package `com.otectus.immersivebrewing.api`. Only the classes in that
package and in `api.event` are public contract; everything else in the mod is internal and may change in any release.
Every call and event below runs on the **server thread** unless stated otherwise.

## Registration

Register during common setup, or send IMC to `immersive_brewing` before IMC processing ends. Adapters freeze when
Immersive Brewing processes its IMC; a later `registerAdapter` call is refused and logged.

```java
// In your mod's InterModEnqueueEvent handler:
InterModComms.sendTo("immersive_brewing", ImmersiveBrewingAPI.IMC_ADAPTER, () -> new MyBrewingAdapter());
InterModComms.sendTo("immersive_brewing", ImmersiveBrewingAPI.IMC_EFFECT_HANDLER, () -> new MyEffectHandler());

// Or directly, during FMLCommonSetupEvent:
ImmersiveBrewingAPI.registerAdapter(new MyBrewingAdapter());   // false if the id is already owned
ImmersiveBrewingAPI.registerEffectHandler(new MyEffectHandler());
```

| IMC method | Payload |
| --- | --- |
| `register_adapter` | a `BrewingAdapter` (a `Supplier` of one is also accepted) |
| `register_effect_handler` | an `IEffectQualityHandler` (likewise) |

## `BrewingAdapter`

An adapter lets the Brewer's Kettle delegate one transformation step to another brewing system. That system decides the
result; Immersive Brewing only reserves materials, runs the reaction game and records quality.

| Method | Contract |
| --- | --- |
| `id()` | Unique id, stored with every job. |
| `version()` | Contract version, stored with every job; a changed version holds sealed jobs for recovery instead of resuming them. |
| `priority()` | Higher runs first among adapters that apply; ties fall to id order. |
| `applies(input, ingredient)` | Cheap check. No heavy allocation. |
| `preview(input, ingredient)` | The result for **one serving**, or `Preview.unsupported(reason)`. Works on copies; must not consume, reroll or mutate anything. |
| `batchPolicy(input, ingredient)` | `BatchPolicy(servingsPerReagent, maxServings, reagentsPerApplication, sharedReaction)`. A step costs `ceil(servings / servingsPerReagent) × reagentsPerApplication` reagents and `ceil(servings / servingsPerReagent)` fuel charges. A recipe may declare fewer servings per reagent than its adapter, never more. |
| `commit(input, ingredient)` | Performs the step for one serving, exactly once. It must return what `preview` returned for the same inputs; otherwise the job is held for recovery with every material intact. |
| `contentsPolicy(output)` | `EFFECTS`: quality changes effect durations and drinking time through the effect policies (vanilla potion items only). `METADATA_ONLY`: quality is recorded and shown, the output behaves exactly as its source made it. |

An adapter that cannot keep the preview/commit promise cannot support queued multi-step plans and should not be
registered. Inputs are canonical (Immersive Brewing's compound removed) count-1 stacks.

The built-in adapter is `immersive_brewing:forge_registry` (version 1, priority 0). It delegates to
`BrewingRecipeRegistry.getOutput`, which covers vanilla mixing and every registered Forge `IBrewingRecipe`; one reagent
serves up to three bottles, as at the brewing stand.

Exclusion files can disable an adapter by id (see [DATAPACKS.md](DATAPACKS.md)).

## `IEffectQualityHandler`

Declares how quality applies to another mod's potion-like item. Without a handler, items other than the vanilla potion,
splash potion, lingering potion and tipped arrow are metadata-only.

| Method | Contract |
| --- | --- |
| `handles(stack)` | Whether this handler resolves the stack. |
| `paths()` | The application paths it resolves: `DRINK`, `SPLASH`, `LINGERING`, `ARROW`. |
| `resolve(stack, quality)` | Effective effects at `quality` (0-100). Must not mutate the stack or any shared list, and must be idempotent. Results are copied before use. |

API version 1 consults handlers on **`DRINK`** (finishing `PotionItem` use) and **`SPLASH`** (splash impact), the two
paths that apply the stack itself. Lingering clouds and arrows keep only the potion, so on `LINGERING` and `ARROW` such
items stay metadata-only. The path is taken from the item class: `LingeringPotionItem`, other `ThrowablePotionItem`,
`TippedArrowItem`, otherwise drinking. Ordinary (ungraded) stacks and quality 50 are never passed to a handler. A handler
that throws is logged and the item's own effects apply.

## Queries

The catalog additions are additive API-v1 members; `ImmersiveBrewingAPI.VERSION` remains `1`, and the existing
`plans(...)` signature and behavior are unchanged. All plan queries run on the logical server thread.

| Call | Returns |
| --- | --- |
| `metadata(stack)` | `Optional<BrewingMetadataView>`: extraction, control, quality, grade (`crude`, `standard`, `fine`, `masterwork`), lineage, purification count, brewer UUID and name, refiner, label, note. Empty for ordinary potions. |
| `quality(stack)` | The recorded quality, or 50 for an ordinary potion. |
| `canonical(stack)` | A copy without Immersive Brewing's compound: what brewing queries and recipe identity use. |
| `plans(server, input, servings)` | Legacy bounded query, retained for API-v1 callers: at most 512 routes from `input`, with exact reagent counts, fuel charges and remainders for `servings`. It is not an exhaustive catalog contract. |
| `catalog(server, input, servings, search, page, workBudget)` | Advances the cached incremental catalog for the canonical input, filters before returning one 24-route page, and reports current traversal state in a `CatalogPage`. `servings` is 1-6, `search` is at most 128 characters, and `page` is 0-4096. |
| `resolve(server, key, input, tray, servings)` | Revalidates one exact stable route against current recipes and adapters, independent of catalog pages and discovery limits. Returns empty for an invalid/stale key, invalid serving count, more than eight tray stacks, a route that no longer resolves, or a serving count above the route's limit. |

`catalog(...)` advances at most `clamp(workBudget, 0, 64)` graph operations in one call. That per-call clamp is not a
global per-tick scheduler. An integration should schedule one bounded advance for each active query on server ticks,
apply its own aggregate per-tick budget and return control between advances; it must not spin repeated calls until the
search finishes. Calls with the same canonical input share the server's cached traversal.

`CatalogPage` has these public record components:

| Component | Meaning |
| --- | --- |
| `generation` | Current server brewing-definition generation used by the page. |
| `plans` | Immutable list for this page, containing at most 24 currently discovered matching routes. |
| `knownMatches` | Number of matching routes discovered so far, before paging. It may grow while `incomplete` is true. |
| `incomplete` | Traversal still has work that a later scheduled call may advance. |
| `budgetLimited` | Traversal stopped at an internal safety limit; the current result is not complete. |
| `omittedAlternatives` | Number of alternative routes skipped by bounded traversal so far. A value above zero forbids an exhaustive-result claim. |

Never describe a page as complete when `incomplete` or `budgetLimited` is true, or when `omittedAlternatives` is above
zero. In particular, `incomplete == false` can mean that a safety limit stopped traversal; check all three fields.

Every returned route is a `PlanQuery` with the active public components `key`, `input`, `output`, parallel `reagents`
and `reagentCounts` lists, `fuelCharges`, `remainders`, and `contextual`. Pass `key` back to `resolve(...)` before acting
on a saved selection. For a contextual route, supply the current explicit tray stacks; the API never guesses unopened
inventory contents.

Read brewing data through `metadata(stack)` rather than the stack's NBT. For reference, it lives in the stack tag under
`immersive_brewing` (schema 1): `schema`, `E`, `C`, `Q` (bytes), optional `lineage` (long), `purified` (byte),
`brewer` (UUID), `brewerName`, `refiner`, `label`, `note` (strings). A compound with a newer schema is preserved and never
rewritten.

## Events

All are posted on `MinecraftForge.EVENT_BUS`, server thread.

| Event | When | Cancel / modify |
| --- | --- | --- |
| `BrewPlanEvent` | `preview() == true`: once per plan listed at a Kettle. `false`: a plan is about to be reserved. No inventory has changed. | Cancelable. A preview cancel hides the plan; a start cancel refuses to reserve anything. |
| `BrewResultEvent.Pre` | A Kettle brew finished its chemistry and every serving was replayed through its adapters; before any output exists. | Cancelable: the job is held for recovery (`vetoed`) with every material intact; nothing already charged is lost. `narrowQuality(q)` can lower the quality, never raise it. |
| `BrewResultEvent.Post` | Once, when the outputs are final. For a hands-on batch that is chemical completion, before the bottles are filled at the spout (filling never fires it again); for a batch from 1.1, after the outputs are in the rack. `output()` carries the final metadata. | Not cancelable. |
| `ReagentPreparedEvent` | Once, after a Mortar placed its prepared kits on its shelf. | Not cancelable. |
| `BatchRefinedEvent` | Once, after an Alembic purification (`purified() == true`, with quality before and after) or reclamation (`false`) placed its output. | Not cancelable. |

Inventory changes always belong to the station's transaction; listeners must not move station items. Use the Post
events for progression and rewards; they fire exactly once per committed result, however many players helped and
however often the batch was sealed and reopened. In a hands-on batch `player()` is the player whose action completed
the work when they are online, otherwise the brewer if online, and may be null.

## Presentation identifiers (1.3.0, 1.3.2)

Other mods, modpacks and resource packs may refer to these ids; they are stable within 1.3. The Java classes behind them
(`integration/diegesis`, `client/workshop/host`, `client/presentation`, `client/guide`, `client/compat/ponder`) are not API.

| What | Ids |
| --- | --- |
| Diegesis stations | `immersive_brewing:brewers_kettle`, `apothecary_mortar`, `alembic`, `apothecary_rack`, registered only where Diegesis is installed (it is optional). Their schema is empty and their logic refuses every library action; a session opens only on Brewing's own ticket, so Diegesis queries see a focused player but no slots, controls or outputs. Do not open them through the library. Watching them is described below. |
| Patchouli book | `immersive_brewing:brewers_notebook` (`custom_book_item`: the mod's `brewers_notebook` item; no generated book item). Entries are `immersive_brewing:<category>/<entry>` with the categories `start`, `stations`, `controls`, `preparation`, `brewing`, `alembic`, `storage`, `quality`, `cooperation`, `recovery`, `workspace`, `world`, for example `immersive_brewing:stations/kettle`. `PatchouliAPI.get().openBookEntry(...)` with these ids is supported. |
| Ponder scenes | `immersive_brewing:<lesson>` for the 20 lessons: `first_brew`, `choosing_route`, `prepared_reagents`, `preparation_materials`, `heat_and_settling`, `reaction_families`, `paddle_posture`, `controlled_transfers`, `container_finishing`, `purification`, `reclamation`, `rack_and_carrier`, `quality_in_practice`, `cooperative_brewing`, `seal_and_recover`, `blocked_output`, `stand_modes`, `automation`, `optional_integrations`, `access_and_controls`. Each also has a hidden tag `immersive_brewing:lesson/<lesson>`. |
| Ponder topics | `immersive_brewing:brewing`, `preparation`, `distillation`, `storage`, `workshop` (in Ponder's index). |
| Structures | `immersive_brewing:kettle`, `mortar`, `alembic`, `rack`, `workshop`, `cooperation`, `stands`, `automation` (`assets/immersive_brewing/ponder/*.nbt`). |
| GeckoLib rigs | `immersive_brewing:kettle_apparatus`, `mortar_tools`, `mortar_station`, `alembic_apparatus`, `apothecary_rack` (`geo/`, `animations/`, `textures/rig/`). |
| playerAnimator clips | `immersive_brewing:<clip>` under `player_animation/` (each with a `<clip>_reduced` twin); the layer is `immersive_brewing:work` at priority 1100. |

The presentation never posts or fires an API event: the events above stay the only signal of committed work.

### Watching Brewing's stations through Diegesis (1.3.2)

Another mod may register a Diegesis listener (`Diegesis.addListener`, server) or behaviour (`DiegesisClient.addBehavior`,
client) for the station ids above. Diegesis is optional: the stations exist only where it is installed, so a mod that watches
them should treat it as optional too. Brewing's own logic runs first and refuses everything, and a listener can only refuse more:

- A listener hears `onOpen` and `onClose` when a player's close-up view begins and ends in the library, `onCustomAction` and
  `onEffect` when a client sends one (Brewing ignores both), and nothing else. `mayPlace`, `mayTake`, `mayPour`, outputs,
  controls and buttons are never reached: the stations have none. An exception it throws is logged by Diegesis and changes nothing.
- It does not hear every player at work: the instant and eye-level views, `cinematicHost = NATIVE`, clients without Diegesis
  and any fallback use the built-in host and have no library session. For the work itself use the events above, which do not
  depend on the host.
- A behaviour sees the session of the local player and of players near them. Input hooks never run at these stations (Brewing's
  own screen takes every input), captions are drawn by the library's screen and so stay hidden behind Brewing's, and a moved or
  mirrored camera fights Brewing's framing: leave the camera alone.

## Stability

Within API version 1: the classes and members above keep their signatures and meaning; new members such as
`CatalogPage`, `catalog(...)` and `resolve(...)` may be added without changing the version. The legacy 512-route
`plans(...)` bound remains part of its existing meaning. A breaking change raises `ImmersiveBrewingAPI.VERSION`.
