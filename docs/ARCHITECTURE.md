# Immersive Brewing - Architecture

Decisions, their evidence and every deviation from `docs/Immersive_Brewing_Development_Spec.md` (design 1.0) and, for
the hands-on workshop, from `docs/handoffs/Immersive_Brewing_Hands_On_Overhaul_Handoff.md` (ADR-5) and, for the close-up camera,
direct setup and continuous transfers, from `docs/handoffs/Immersive_Brewing_Cinematic_Hands_On_Overhaul_Handoff.md` (ADR-6), and, for
the 1.3.0 presentation libraries (GeckoLib, playerAnimator, Patchouli, Ponder; Diegesis later removed in 1.4.0 per ADR-8), from
`docs/handoffs/Immersive_Brewing_Patchouli_Ponder_GeckoLib_PlayerAnimator_Diegesis_Integration_Handoff.md` (ADR-6's 1.3.0 update and
ADR-7; asset inventory in `docs/ASSET_MANIFEST.md`). The
dependency-ordered build plan is `docs/IMPLEMENTATION_PLAN.md`; datapack formats are in `docs/DATAPACKS.md`, the Java
API in `docs/API.md`, configuration scope/snapshots in `docs/CONFIGURATION.md`, and test commands/evidence in
`docs/TESTING.md`.

Baseline: Minecraft 1.20.1, Forge 47.4.23, Java 17, ForgeGradle 6.0.54, official mappings (versions only in
`gradle.properties`). The current tree is a development version, not a release claim.

## Package map

| Package | Responsibility |
|---|---|
| `potion` | `BrewingMetadata` (the one compound this mod writes on a stack), `PotionContentsService` (canonical vs effective contents), `EffectPolicies`, `QualityMath`, `Grade`, tooltips, quality inheritance |
| `workshop` | The hands-on domain (ADR-5): pure, deterministic processes (`KettleProcess`, `MortarProcess`, `AlembicProcess`, `FinishingProcess`), reaction families, part volumes and their geometry per facing, bounded tool tracks, leases, workshop profiles and their resolution. No client code |
| `interaction` | Server side of the working view: presence (who is working where), intent validation and budgets, rack actions |
| `minigame.{preparation,brewing,distillation}` | The 1.1 simulations: pure and deterministic, `SimData` long-array encoding. Kept so batches saved by 1.1 finish through their original interface |
| `data` | Datapack definitions (reagent profiles, brew profiles, effect policies, exclusions), strict JSON readers, precedence (`ProfileSelector`), atomic reload (`BrewingDataLoader`) |
| `recipe` | Infusion, distillation and reclamation recipe types, adapters, incremental destination catalogs, direct stable-key replay, compatibility reporting, coverage for replacement mode, container-only finishing proof and the tipped-arrow override |
| `batch` | Job ledgers (schema 3 with a versioned process payload; schema 2 for 1.1 batches): reserved stacks, fuel, owed remainders, output snapshots, recovery packaging |
| `session` | The 1.1 server sessions (controller locks, the tick clock, input validation, sealing and resuming), used only to finish migrated batches |
| `block`, `blockentity`, `menu`, `item` | Stations and their bounded inventories, capabilities, persistence and synced views |
| `network` | Versioned, bounded packets: intent from clients, state and results from the server |
| `client` | Screens, renderers, particles, sounds, key mappings, the synced server catalog and JEI plugin (everything client-only). `client.workshop` is the working view: part picking and keyboard cycling, the local hand, camera framing (`WorkshopCamera`), first-use teaching and the client-only practice bench |
| `client.presentation.{geo,anim}` | GeckoLib rigs (`BrewingRigs`, `RigRenderer`, `RigClip`) and the brewer's body poses on playerAnimator (`BrewerPoses`, `BrewerLayer`, pure `PoseRules`); `PresentationClock` and `PresentationScope` keep demonstrations on their own clock and caches (ADR-7) |
| `client.guide`, `client.compat.ponder` | The Patchouli Notebook (opener, navigator, live cards, Watch and workspace buttons) and the Ponder demonstrations (plugin, scene kit, storyboards, process drivers) (ADR-7) |
| `compat`, `integration` | Jade (found by annotation); Smithing's exclusion IMC (reached only after a `ModList` check). The smithed paddle and the Tanning strap are conditioned data recipes; Enchanting and Jewelry need no code (coexistence). `PotionMods` names the four third-party potion mods whose data lives under `compat/` (no class of theirs is referenced) |
| `api` | Small public API and events, including additive API-v1 incremental catalog pages and exact stable-key resolution; the legacy bounded `plans(...)` query remains unchanged |
| `guide` | Versioned player Notebook state: preferences, explicit-capacity favourites, pinned authoritative costs and 32 compact journal entries |
| `command`, `advancement`, `config`, `event`, `mixin`, `registry` | As named |

## ADR-1: Where quality is applied (spec 11, 12)

**Decision.** A finished potion keeps its canonical contents exactly as the brewing operation returned them. This mod
adds one compound, `immersive_brewing` (schema 1), holding extraction, control, quality, lineage token, purification
count, brewer UUID and name, refiner, label and note. Every effect path resolves *effective* contents through
`PotionContentsService`, which reads canonical contents plus metadata and never writes, so resolution is idempotent.

Hooks, verified against the 47.4.23 bytecode (`javap -c` on the mapped jar) and Forge sources:

| Path | Vanilla code | Hook | Why not a Forge event |
|---|---|---|---|
| Drinking | `PotionItem.finishUsingItem` calls `PotionUtils.getMobEffects(stack)` once, server side | `PotionItemMixin` `@Redirect` of that call | `LivingEntityUseItemEvent.Finish` fires after the effects are applied; `MobEffectEvent.Applicable` can only allow or deny |
| Drinking time | `LivingEntity.startUsingItem` asks `ForgeEventFactory.onItemUseStart` on both sides | `PotionUseEvents` (`LivingEntityUseItemEvent.Start#setDuration`), no mixin | Forge event exists |
| First-person use animation | `ItemInHandRenderer.applyEatTransform` asks the stack for its fixed use duration | `ClientDrinkTiming` observes the final client `Start` event at lowest priority; `ItemInHandRendererMixin` redirects the animation denominator to that observed duration for the matching stack | The renderer does not expose a Forge event for this denominator |
| Splash | `ThrownPotion.onHit` reads `getMobEffects(stack)` once and passes it to `applySplash` (distance attenuation) | `ThrownPotionMixin` `@Redirect` | No Forge hook; `ProjectileImpactEvent` can only cancel |
| Lingering | `ThrownPotion.makeAreaOfEffectCloud` sets the potion id; `AreaEffectCloud.tick` maps `potion.getEffects()` to a quarter and adds custom effects verbatim | `ThrownPotionMixin` `@ModifyArg` on `addFreshEntity` tags the cloud's persistent data; `AreaEffectCloudMixin` `@Redirect` of `Potion.getEffects()` in `tick` | No hook |
| Tipped-arrow crafting | `TippedArrowRecipe.assemble` builds a fresh stack from potion id and custom effects | Data override of `minecraft:tipped_arrow` with `immersive_brewing:tipped_arrow` (`BrewingTippedArrowRecipe` extends the vanilla class and copies the metadata) | `ItemCraftedEvent` fires after assembly and not for the result preview |
| Arrow impact | `Arrow.setEffectsFromItem` stores the potion; `doPostHurtEffects` maps `potion.getEffects()` to an eighth | `ArrowMixin`: `@Inject` at the tail of `setEffectsFromItem` (tag), `@Redirect` in `doPostHurtEffects`, `@Inject` at the return of `getPickupItem` (restore) | No hook |
| Dispensers | Splash/lingering behaviours call `ThrownPotion.setItem`; tipped arrows call `setEffectsFromItem` | Covered by the hooks above | n/a |

Rules that follow from the hooks:

- Quality scales only a potion's **registered** effects (`Potion.getEffects()`). `CustomPotionEffects` are foreign data
  and stay exact on every path; this keeps drinking, splash, cloud and arrow consistent, because vanilla applies cloud
  and arrow custom effects verbatim.
- Only finite durations of effects an effect policy names scale; instant effects, infinite durations and unknown modded
  effects are metadata-only. A potion whose own effects mix beneficial and harmful categories (Turtle Master) is a
  bundle: metadata and drinking time only.
- Effective instances are fresh: they go through the instance's own NBT round trip, which keeps amplifier, ambient,
  particles, icon, hidden-effect chain, factor data and Forge curative items. Registry potions are never mutated.
- Only the vanilla potion, splash, lingering and tipped-arrow items are hooked. Other potion-like items keep their own
  behaviour; their quality is recorded but changes nothing (spec 11.3).
- Clouds and arrows carry the metadata in `getPersistentData()` (saved with the entity), which makes them the "tagged
  entities" the spec requires; they never hold a second active base list.

**Evidence.** `PotionPathGameTests` (13 tests, all passing in the first M0 run): drinking at quality 0/50/100,
untagged vanilla, use time 36/32/28, instant health once, Turtle Master bundle, idempotent resolution and save/load,
custom effects exact, splash at two distances, instant damage once, lingering cloud quarter once, tipped-arrow crafting,
arrow eighth and pickup, dispenser throw.

**Consequences and limits.**

- The first-person animation now follows the final client-side duration observed after Forge's use-start listeners.
  This is designed to compose rather than apply quality twice. Runtime coexistence with other drink-speed mods has not
  been claimed without the separate compatibility matrix.
- Another mod that redirects the same calls will fail loudly at load (`defaultRequire = 1`).
- If another datapack replaces `minecraft:tipped_arrow`, arrows crafted from graded potions are ordinary; the server logs
  this at start (`CommonEvents.checkTippedArrowOverride`) and the report command lists it.

## ADR-2: Clock policy (spec 21.2)

Since 1.2 this governs only the 1.1 sessions that finish batches saved by 1.1. Hands-on work has no session clock: the
station's own tick advances it (ADR-5).

**Decision.** All three games advance in fixed 50 ms logical steps, exactly one per server game tick. Immersive Jewelry
uses 20 ms steps; brewing reads slower physical cues (heat inertia, foam, condensate), so one step per tick is enough and
lets the server's own tick, not the client's frame rate or wall clock, authorise every elapsed step.

- The client records its input every client tick and sends batches of at most four frames tagged with session id,
  sequence and step. Clients never send outcomes.
- The server simulates step *k* a playout buffer after it was due (three ticks by default, growing with the player's
  measured latency up to `maxInputBufferTicks`). A frame that has not arrived by then is neutral: stirring stops,
  settings (draft, valves, receiver) stay where they were. The buffer is also the bounded grace before finalisation;
  it never adds scored time.
- The client predicts with the same pure simulation and reconciles to the server's periodic snapshots. When the server
  falls behind (low TPS, a paused integrated server), the client stops at most a few steps ahead: the brew slows down
  instead of skipping a stage.
- While the controller has the help overlay open the session is paused: the client stops stepping and sends a pause,
  and the server's clock stops when it arrives (count-in included). Closing the help mid-run counts in again on the
  client; the resume then says which step the client simulates next and after how many ticks, and the server
  restarts its clock from that: the step falls due that many ticks after the resume arrives, plus two ticks of slack,
  and is simulated a playout buffer later, however late the pause was handled. Repeated, impossible or flooding
  toggles are violations.
- GameTests drive sessions tick by tick, so they need no real-time clock (Enchanting's `SessionClock` problem does not
  arise).

## ADR-3: Persistent ownership (spec 20)

**Decision.** Every station keeps a versioned job ledger in its block entity. Starting a job *moves* the reserved stacks
(bottles, reagents, kits) out of the public slots into the ledger and moves the needed fuel charges from the station's
charge counter into it, so the ledger is their only owner. While a job is reserved, running, sealed or held for recovery,
the bottle rack and ingredient tray refuse insertion, so cancelling before the reaction starts can always put every
stack back where it came from.

- Completion is one server-thread transition: the adapter's authoritative result (checked against the snapshot taken
  at start) replaces the bottles in the rack, remainders go to the station's by-product slots (capacity checked at
  reservation), the ledger closes and only then do events fire. A second completion finds no running job.
- Sealing stores the full simulation state, parameters and seed; resuming never rerolls.
- A job snapshots its plan, simulation parameters and caps when it starts, so no configuration change invalidates it
  (spec 23.1 seals only on changes that would); a config edit just rebuilds the plan and effect-policy caches.
- Breaking a station with an open ledger drops one Recovery Batch item holding the ledger, plus the unrelated
  inventory and the block itself. A job still counting in is packaged as it is rather than released, so the drops are
  the same whether the block's loot is computed before its removal (explosions, `destroyBlock`) or after (a player
  breaking it). Installing the batch at an empty compatible station consumes the item and transfers the ledger
  atomically: a sealed job resumes, a passive job carries on, and a reservation that never started is released into
  that station (cancel before start).
- Minecraft's save is not a transaction across chunks and player files: the guarantee is that every material has one
  owner at every save point, not protection against filesystem rollback.

Ledger schema 2 adds the operation kind needed by quick finishing and retains the bounded schema-1 fields. Schema-1
ledgers load through the same reader. A schema newer than 2, an invalid older marker, or a ledger naming an item that is
not in the current registry becomes a held recovery job whose original compound is saved byte-for-byte. It is never
partially interpreted and rewritten by this version.

## ADR-4: 1.1 staging, transport and journal authority

**Decision.** Convenience features do not become alternate authorities or score sources.

- `BatchStaging` builds a private draft from the open Kettle, the player's 36 ordinary inventory slots and at most one
  explicitly selected carrier. The carrier contributes exact bottle inputs only; it is not guessed as a source of
  reagents, fuel or tools. The draft checks canonical bottles, reagent/kit choice, fuel, paddle durability,
  remainder space and serving limits without mutation. Commit occurs once on the server thread only if the inventory
  revision still matches.
- The Apothecary Rack and Batch Carrier store independent exact `ItemStack`s. Filters/templates are ghosts, not owned
  ingredients. Simulation is non-mutating; packing commits each known remainder. Neither container changes quality,
  lineage, labels or foreign tags.
- Quick finishing is permitted only when every resolved step is a proven vanilla-winner container conversion and the
  canonical potion contents remain equivalent. It preserves the complete source tag/capabilities, consumes the live
  plan's costs, returns remainders, snapshots its loaded-world duration and produces no new craftsmanship score or
  completion milestone.
- Journal repeat and pin requests carry stable plan identities as hints. The server directly replays current authored
  segments and recalculates costs. Repeat is accepted only for the currently open nearby Kettle; saved input identity
  and quantity do not grant access to an unopened inventory.
- Player guide data version 2 adds bounded history and view preferences. Known older data receives defaults; a payload
  with a newer data version is not migrated. Favourite capacity requires an explicit replacement target.
- Guided generic practice is client-only. Favourite practice first asks the server to re-resolve the exact route and
  build fresh Kettle parameters/profile display with a fresh seed; the returned description then opens a client-only
  practice. Neither path creates a productive server session, output, advancement or result event.

These paths deliberately reuse existing quality and milestone rules; 1.1.0 does not add a second score curve, an
automation score or new progression rewards.

## ADR-5: The hands-on workshop (1.2)

**Decision.** New work happens at the apparatus. The 1.1 minigame screens no longer start anything; a transparent
working view lets the player pick the station's parts and sends intents, and the block entity owns the work. The
quality formula, recipes, adapters, potion data, items, carriers, racks and recovery are unchanged.

**Diegesis (1.2 evaluation; adopted in 1.3.0/1.3.2, removed in 1.4.0 per ADR-8).** For 1.2 the pinned Diegesis source (commit `c60c89b`)
was evaluated as the handoff asks and not used: it had no keyboard target navigation, always moved the camera, ticked
station logic only while a station is in use, and had no published artifact this toolchain could resolve. Following the
handoff's fallback, Brewing owned a small local substitute: server-defined part volumes per facing (`WorkshopParts`,
`WorkshopGeometry`) and the client picking, keyboard cycling and camera in `client.workshop`, with no runtime or build
dependency. *That decision no longer stands:* since 1.3.0 Diegesis presents the close-up view (a required dependency in 1.3.0,
optional on both sides since 1.3.2, when the native host presents every view without it).
Its four reasons, checked again against Diegesis 1.0.0-beta.19.3 and beta.19.4 (1.3.2):

- *No artifact:* gone. Every release is published on CurseForge and Modrinth and resolved by exact file (ADR-7).
- *No keyboard navigation between targets:* still so. The library's screen knows Escape, the inventory key, Tab for its
  inventory, a menu's own keys and the neighbour keys, so Brewing's own screen takes every input over the session (ADR-6,
  *Screens and input*).
- *Always moves the camera:* still so. The shortest flight is 0.01 s, not none; `INSTANT` and `EYE` keep the native camera.
- *Ticks logic only while in use:* still so (`idleLogic` runs a copy on clients and is no authority). The block entities stay
  the only process tick.

The substitute is therefore not retired but shared: both hosts work through the same parts, picking and keys.

**Single tick owner.** Each process is advanced exactly once per server tick by its block entity
(`StationBlockEntity.workshopTick`), never by packet arrival. Input only moves a held tool's track or sets a control;
`ToolTrack` credits bounded movement per tick (a jump over 7 px or a step over 3 px earns nothing, at most 6 px is banked,
a 10-tick gap ends a stroke, and the rate is smoothed so 10 Hz and 20 Hz senders earn the same). The Mortar adds a
token bucket on work per tick, so frantic input is not faster than steady input.

**Intents.** `WorkshopIntentC2S` carries the dimension, position, job id, the view epoch, a sequence number, part,
action, argument, model-space coordinates, flags (contact, off hand, batch, effort, acknowledgement, posture, setup)
and an expected revision (protocol 6, ADR-6). `WorkshopIntents` checks, in order: alive, same
dimension, increasing sequence, the token budget (40 actions per second with a refill of 2 per tick; tool samples 25
with 1.25 per tick), finite and bounded values, presence (a working view opened by a real block use), reach
(`maxStationDistance` + 1), `mayInteract`, and line of sight to the part's server volume. The station then checks state,
leases and resources. 60 violations close the view. Every intent ends ACCEPTED, REFUSED (with a reason the player sees)
or IGNORED, and a refused intent changes nothing.

**Leases and cooperation.** Tools and controls are leased per part (`Leases`, 60 ticks, renewed by use). Other players
can work the free parts of the same batch at the same time; a held part names its holder. Productive actions add the
player to the batch's participants. The original brewer keeps the credit; helpers keep an attended batch alive.

**Attended batches and safe stopping.** A running physical batch advances while a participant is within
`participantRange` (default 8 blocks). After 40 ticks with none in range it seals itself; the Kettle's lid or `L` seal
it by hand, and the lid, clamp or bowl reopen it. Sealing shuts the burner, stills the liquid and resets the tool tracks; every other value is stored and does not
change while sealed. Reopening continues from exactly that state. A RUNNING physical ledger loads SEALED (no offline
progress). Breaking a station flushes the live process into the Recovery Batch, and installing it restores the batch
sealed. A Kettle batch can be withdrawn with everything returned only before its first dose; an Alembic charge only
before it begins to condense (its coolant is returned).

**Persistence.** Ledger schema 3 adds an opaque, versioned `process` payload (at most 32 KiB) holding the resolved setup
and the live state. The payload is replaced only after a successful decode; one that this version can not read holds the
job (`recovery.immersive_brewing.process_unreadable`) and keeps its NBT unchanged. Jobs saved by 1.1 stay schema 2 and
are finished through the original session path (`LEGACY_RESUME` at the route book stand). That path is migration-only:
nothing can create a new 1.1 job.

**Chemistry and scoring.** Q = round((E + 3C) / 4) as before. E comes from the Mortar's evaluation when the batch is
scraped into the cup (texture against the endpoint, fines, clumping and overwork). C comes from the Kettle's conditions
per step: heat against the profile's ideal band, the family's trouble (agitation-driven and heat-driven trouble are
separate, so one mistake is never charged twice), doses tipped into cold liquid and the rest before bottling.
Purification scores the routing of heads, heart and tails and the steadiness of heat and coolant. At chemical
completion the Kettle replays the plan's adapters once, holds the batch on a veto, freezes quality and owes remainders,
paddle wear, events, experience, milestones and the journal entry once. Bottling only moves those finalized outputs; a
full position pauses it.

**Container finishing.** Quick finishing stays a proven, container-only transformation with no score. It is now a short
physical step: the modifier is tipped into the finishing fitting, the fitting is closed and the bottles settle for the
server's finishing time (`brewing.finishingSeconds`), fixed when the batch is set out.

**Presentation.** Snapshots go to the players tracking the chunk at most every 3 ticks (immediately for discrete
changes), quantized to bytes. One apparatus model is drawn from them for idle, focused and spectator views; only the
local player's own held tool follows the local hand. Left-handed mirroring and the close-up camera are presentation
only. While the working view is open the crosshair, experience bar and jump bar are hidden; the hotbar (the supply
strip) and the health and food bars stay visible (ADR-6).

**Practice.** The server resolves a practice setup and sends only its description (`OpenPracticeS2C`); the client runs
the same domain classes locally at an idle station of that kind (`PracticeBench`). Practice sends no work to the server,
opens no real drawer or book and changes nothing.

**Performance.** `PerformanceGameTests` tends 32 kettles with 8 observers for 200 ticks and records the workshop's
share of the server tick, snapshot counts and sizes and notices per player (`docs/TESTING.md`). The dense client smoke
(`-Pvariant=dense`) measures frames with 0, 1, 8 and 32 tended kettles.

## ADR-6: The close-up workshop (1.2.0)

**Decision.** The working view looks into the apparatus. The render camera moves to a station-relative close-up, the
Kettle's routine setup happens at the apparatus without a planner, bottles and dose cups are carried and tipped as
continuous, replicated transfers, and the material answers the tools. The server stays the only authority: the camera,
transfers, liquid surface and guidance are client presentation, and every action is still validated from the player's
eyes, reach and the station's part volumes (ADR-5).

**Camera.** `WorkshopCamera` is a client-only controller with the lifecycle `WORLD -> ENTERING -> WORKING <->
INSPECTING -> LEAVING -> WORLD`. Forge 1.20.1 has no camera-position event (`ViewportEvent` only turns the camera), so
`CameraMixin` runs at the end of `Camera.setup` (main camera only, mixin priority 1500, only while the controller frames
a station): vanilla's or a camera mod's pose for the frame is where the glide starts and ends. The field of view comes
from `ViewportEvent.ComputeFov`. Each station has an authored working shot and inspect shot (`WorkshopShots`): a target
inside the apparatus, a pitch, a yaw offset, a preferred vertical field of view and the parts that must be in frame.
`CameraFit` fits the shot to the window against both the vertical and the horizontal field of view, keeps the bottom
11 % of the frame for the hotbar and status bars, clamps the distance to 0.75-2.4 blocks and widens the field of view in
2.5° steps up to 62° before it gives up framing everything. The destination needs 0.16 blocks of clearance, the view to
the apparatus must be open and the travel path clear (otherwise the move is a cut); when no authored alternative is
clear the view works from the eyes and says why once. The glide is an eased move on real time (`cameraSeconds`); the
framing never moves while an action is under way. Any interruption (screen replaced, death, teleport, dimension change,
disconnect, station removed, resource reload, another camera entity) ends it and leaves no override behind.

**Picking through the rendered camera.** `WorkshopProjector` keeps the projection and view matrices and the camera
position of the frame that was actually drawn (`RenderLevelStageEvent`, after solid blocks). The cursor's ray, part
hints and the screen positions of parts all come from those matrices, so what is under the cursor is what is drawn
there, at any window shape, field of view or camera style.

**Camera styles and migration.** `cameraStyle` is `CLOSE_UP`, `INSTANT` (the same shot as a cut), `EYE` (no camera
movement) or `AUTO`. `AUTO` reads the 1.2.0-development `cameraMode`: `DIRECT` resolves to `EYE`, so a player who chose
to keep their own view is never given a moving camera by this update; otherwise reduced motion resolves to `INSTANT`
and everything else to `CLOSE_UP` (`ClientConfig.cameraStyle()`).

**Diegesis, second evaluation.** Diegesis now publishes 1.0.0-beta.8 for Minecraft 1.20.1 (Forge), so the artifact
objection of ADR-5 no longer holds. It is still not adopted: it is a complete scene, input and station-authority engine
of its own, and Brewing already has a server-owned part, intent, lease and process model that every station, test and
saved job depends on; running both would make two authorities for the same click. It would also be a beta, hard
client-and-server dependency for a single camera hook. Its camera mechanism (the `Camera.setup` tail injection that
places the camera after vanilla and camera mods) was adapted for `CameraMixin`; Diegesis is MIT-licensed (Copyright (c)
2026 Pocky) and the notice ships as `META-INF/licenses/THIRD-PARTY-MIT.txt` (named `Diegesis-MIT.txt` before 1.4.0, covering `CameraMixin` and `SeeThroughItems`). Nothing else is taken from it.

**1.3.0–1.3.2 (historical, removed in 1.4.0 per ADR-8): Diegesis adopted as an optional presentation host.** The library handoff asked for the default close-up to run through
real Diegesis stations, and Diegesis 1.0.0-beta.10 offers what that needs through public API: station registration with
an empty schema, scene resources, behaviours and the session lifecycle, child screens and focus queries. The objection
above (two authorities for one click) is answered by keeping the library to presentation only:

- *Stations.* `integration/diegesis/BrewingStations` registers `immersive_brewing:brewers_kettle`, `apothecary_mortar`,
  `alembic` and `apothecary_rack` as server stations with `StationSchema.EMPTY` (no library slots, tanks, controls, outputs
  or seats), turned with the block (`Orientation.BLOCK`), shared (never `exclusive()`: Brewing's 60-tick part leases decide
  who holds what) and with a generous reach (Brewing's presence enforces the configured station distance and closes the
  session). `BrewingStationLogic` refuses every slot, pour, output, control, button and custom action, and its `tick` is
  empty: `StationBlockEntity.workshopTick` stays the only process tick, and attendance stays Brewing's.
- *Admission.* Diegesis begins a session from the client's block-use hook (since beta.14 its last listener of Forge's
  block-use event; *Starting a session* below) and the server confirms it through `openWhen`.
  The condition is false everywhere except for one single-use ticket that `DiegesisHost.viewOpened` issues only after
  Brewing's ordinary validated use (reach, protection, Forge's right-click event) opened the working view
  (`WorkshopPresence.enter`): one player, one station, the view's epoch, 100 ticks. The library's open consumes it, so it
  can not be replayed, admit another player or position, or outlive its view. On the client the condition is true only for
  the station the client host is starting a session for, which happens only after the server's focus message; an
  ordinary block use always reaches Brewing first. No private library class is imported.
- *Hosts.* Each client tells the server its preferred host (`WorkshopHostC2S`, sent at login and when options change):
  CLOSE_UP views use the Diegesis host by default (`cinematicHost`); INSTANT (a cut) and EYE (no camera movement, which the
  library can not promise: a zero transition is not a stationary camera) use the native `WorkshopCamera`, as does a view
  where Brewing's obstruction-aware fit finds no clear close-up, a session the library refused, and any library failure
  (logged once, the session switches to the native host). Exactly one camera provider runs per frame: the native camera
  is never started for a cinematic view and its mixin checks `WorkshopCamera.active()`.
- *Framing.* Before a session starts, `WorkshopCamera.framing` (the same fit as before, with its clearance, sight-line,
  path and variant search) solves the shot for this station, facing and window; `StationScenes` registers it as the
  station's scene, in station pixels, with the inspect shot as a key-only glance, the player's flight time, and Brewing's
  invariants (`workshop/StationSceneOptions`): the survival HUD and chat stay, no clear view (walls are never made
  see-through), the library's neighbour flights and keys off (the validated Next station action is the only switch), no
  library inventory of any kind (drawer, panel, laid out or placed), no feedback reactions, nothing idle-visible. The
  authored scenes live in
  `assets/immersive_brewing/diegesis/stations/`; a resource pack can still put a complete scene in `diegesis/scenes/`.
- *Screens and input.* The library opens its own screen; Brewing's `WorkshopScreen` replaces it at once and is a
  registered child screen, so every input path (mouse picking through `WorkshopProjector`, keyboard cycling, toggles,
  efforts, posture, batch actions, rebindable keys, focus-loss release) is the native host's, unchanged, and each gesture
  has one transport (`WorkshopIntentC2S`). The drawer, the route planner, legacy screens, JEI's recipe pages opened from
  them and the Notebook opened from the view are child screens too; when one closes the working screen returns before the
  next frame and a validated FOCUS refreshes the view's epoch. Closing the working screen ends the session; the server
  ending the view ends the session (`viewClosed`); the library ending a session ends the view (`closedByLibrary`); a guard
  stops each from echoing the other. Diegesis hides the HUD when a session begins; the host restores it each frame unless
  the player had hidden it.
- *Neighbour switching* keeps its validation: the server moves the presence after its checks and issues a new ticket; the
  client lets the previous session fly back and begins the next one.

The `CameraMixin` adapted under MIT stays for the native camera, and the MIT notice stays with it (`META-INF/licenses/THIRD-PARTY-MIT.txt` in 1.4.0+).

**1.3.2: Diegesis 1.0.0-beta.15 to beta.19.4.** Everything the library added or changed since beta.13 was audited item by
item (`docs/reports/1.3.2-diegesis-beta19.md` lists each with its verdict). The boundary above is unchanged: an empty
schema, a logic that refuses everything, one ticket per view. What changed around it:

- *Beta.19.4* (26 November 2026, after the first matrix): four fixes, and no file of `com.pockyl.diegesis.api` changed. None
  needs Brewing code. Its inventory rows over the hotbar start over at each open (Brewing's scenes have none); blocks it hides are
  read as air only while a chunk's mesh is built (Brewing hides none, and clear view stays off); with Spatial GUI it tells that
  mod to leave every screen flat while a library session holds the camera, which keeps the working screen, the drawer and JEI's
  pages flat in the Diegesis host (the native host has no such hook, and Spatial GUI is not tested here); and its own liquids no
  longer show through their vessel (Brewing draws its own). Certified as the recommended file.

- *Starting a session.* Beta.14 moved the library's hook from the head of `MultiPlayerGameMode.useItemOn` to its last
  listener of Forge's client `RightClickBlock` event, and drops the use packet only when it took the event. The game sends
  that packet whatever the event's result, so the synthetic use of 1.3.0 would become a real right-click with whatever is
  in hand whenever another mod takes the event first: on a Rack it could insert the held potion, and at any station it
  opened the view again, which asked for the next session. `DiegesisClientHost.begin` therefore posts the event alone
  (`ForgeHooks.onRightClickBlock`) and never sends a use; if the library did not take it the native host presents the view.
  `Diegesis.open` from the server would be the natural call, but a server-side open does not start a client's focus. One trace
  stays in the library: having taken the event, it drops the next use packet, which the game's own use resets before it sends
  one; only a mod that sends such a packet itself, without the game's use, would lose that one.
- *The player's own body.* The library draws it once its camera is 0.75 blocks from the eyes. At the Rack the close-up is where
  the player's head is, and it filled the view. `interface.hide_player` is now an invariant, as the native camera always did;
  others still see the player, and the local arm stays the working view's own.
- *Framing in shared company.* The library binds a scene when a station appears on a client, not when the local player's
  session begins, so at a station another player already works at its camera flew to whatever shot had been registered.
  The shot each shown station is bound to is remembered (`onSceneReady`); the local session moves the library's camera onto
  the fit (`StationView.moveCamera`) when both look the same way and the bound one is at least as wide, and is left to the
  native host when they do not. When a session ends the authored shot is registered again for the stations that appear next.
- *Cuts.* Where the way to the shot is not clear the native camera cuts; the Diegesis host flew through the block. Its
  session is now registered with the shortest flight, and the way is checked along the library's own bow
  (`WorkshopCamera.Flight`). The inspect glance keeps its time.
- *Coming back while leaving.* A station used again while its camera was still flying back was taken for a view that never
  left, and opened without a camera. The session is begun again; the library turns its camera round.
- *What opens over a view.* The working screen used to come back through a task queued when the child screen closed. Closed in
  the client tick, as a controller mod's button does, the library looked for its screen in the same frame first, found none and
  ended the session and the view. The working screen now returns at `RenderTickEvent` START, before the library's own step of
  that frame (`DiegesisClientHost.resume`), or in the tick if that comes first; the native host returns the same way, at once and
  without its camera leaving first. The planner opened over a view no longer keeps the old working screen as its parent, so its
  return is validated like the drawer's (a FOCUS that asks reach and permission again). A search sends its results in parts, and
  each part used to open a planner: one that came after the planner was closed opened it again, over the view, where the library
  took it for a foreign screen. Results now open the planner only for a player who asked for it and is still on that screen
  (`ClientPacketHandler.planList`; a route chosen elsewhere always opens it); later parts go to the planner that is open or covered.
- *A failure in the middle of a view* used to end it, and a session the server never confirmed could leave the view with the
  library's camera and no HUD. Both now go one way (`giveUp`): the host tells the server it presents natively
  (`WorkshopHostC2S`) before the library lets go, and keeps saying so until that view closes; `closedByLibrary` ends a view only
  while the client still asks for the library, so the view, its epoch, what is held and the batch go on under the native camera.
  A library too broken to let go of the session keeps the native camera waiting for two seconds at most.
- *Notices at other mods' stations.* A Diegesis station hides the HUD unless its scene keeps it, and Brewing's notices with it:
  a batch that sealed itself, or why a brewing stand another mod hosts (Hands-On Vanilla does) will not brew a covered potion.
  `NoticeCaptions`, added with `DiegesisClient.addBehavior` beside every station's own behaviour, shows the newest unseen
  notice as that station's caption. It takes no input, sends nothing and does nothing at Brewing's stations, whose HUD stays.
- *Ghosts of missing supplies* are drawn through `DiegesisClient.tinted` (`SeeThroughItems`) instead of one fixed
  see-through type, which gave a shield or a skull the block atlas for a texture and drew a glint as solid colour.
- *Being watched.* `Diegesis.addListener` lets any mod watch any station. A listener runs after the station's own logic and
  can only refuse more: at Brewing's stations it hears who comes and goes (and custom actions, which do nothing there), is
  never asked anything, and changes nothing; one that throws is logged by the library (`DiegesisSessionGameTests`,
  `docs/API.md`). Brewing registers none: its own logic is the authority, and nothing in it depends on another mod's station.
- *What the library relays without asking.* Two look-only messages reach nearby clients past the station's logic: a player's
  presence (cursor and carried item, checked against what they really hold) and, since beta.15, shared effects
  (`StationAction.Effect`: an existing effect id, at most ten a second and 256 bytes). Neither changes any state. A modified
  client can make an installed pack's particles or sound play at a station someone is working at; it can not touch the work.
- *Not used:* effect files, particle styles and reactions. Scenes are drawn before the block entities and their particles write
  no depth, so Brewing's liquid and apparatus, which the block entities draw, would paint over them, and Brewing's accepted
  effects already reach every watcher in both hosts under the player's accessibility options. Slots, placing and its physics, ghosts in slots, tanks and
  masses, seats, `PLAYER_FREE`, block sets and menu stations have nothing to attach to (no library slots, tanks or controls by
  design). Clear view stays off: its blocks fade more gently since beta.18, but a wall is still never made see-through.

**1.3.2: Diegesis is optional on both sides.** The library only ever presents the view, so nothing of the work needs it: its
`mods.toml` row is `mandatory=false` (the accepted range still holds wherever it is installed), and a game without it, on
either side, presents every view with the native host, for every camera style, with the same work, items and results.

- *Isolation.* `integration/diegesis/DiegesisPresence` names no library type and says whether the library is installed. Only
  `BrewingStations` and `BrewingStationLogic` (common) and `DiegesisClientHost`, `BrewingStationBehavior`, `NoticeCaptions`,
  `StationScenes` and `LibraryTint` (client) name library types, and every path into them asks `DiegesisPresence` first: the mod
  constructor registers the stations only then (a failed registration is logged and leaves those views native), `DiegesisHost`
  and `HostPreference` are the server's library-free boundary and `WorkshopHosts` the client's. `tools/check_linkage.py` refuses
  any other shipped class that names a library type.
- *One side without it.* A server without Diegesis keeps every player on the native host (`HostPreference`), issues no tickets
  and never reaches the library. A client asks for the Diegesis host only when it has the library and so does its server (the
  integrated server runs the client's own mods; a remote one names its mods in Forge's handshake), so it never posts the
  session's use event to a server that could not confirm the session; the library would not begin a server station's session
  there anyway. The protocol (7) and saves are unchanged: the server still learns only which host the client asks for.
- *See-through hints.* `SeeThroughItems` uses `DiegesisClient.tinted` (through `LibraryTint`) when the library is installed, and
  otherwise Brewing's own twin of it, adapted under MIT: the solid and cutout block sheets drawn through the translucent item
  sheet (the chunk layers through the translucent layer, keeping their vertex format), opaque entity types through
  `itemEntityTranslucentCull` of the same texture, the glint as it is, and every vertex at the hint's alpha.
- *Tests.* The GameTests that name library types are registered only when it is loaded (`DiegesisGameTests`; Forge reads every
  declared method of a `@GameTestHolder` class), and `HostBoundaryGameTests` runs either way. `-PnoDiegesis` leaves the library
  out of every development runtime (`verifyDependencyGraph` then proves there is none); the dependency matrix adds
  `gametest-without-diegesis`, `server-without-diegesis` (a start, where it used to be a loader refusal),
  `client-without-diegesis` and, on dedicated servers, two players without it anywhere (`multiplayer-without-diegesis`), one with
  it beside one without (`multiplayer-mixed-<v>`) and a client with it on a server without it (`optional-client-<v>-server-none`).

**Direct setup.** `KettleSetupService` (server) keeps a pure, bounded, debounced preview of the batch the Kettle's
staged bottles and tray would make: the supported routes ranked by how much of the staged ingredients they use, the
servings, steps and exact costs, a revision number, and ghosts (what is missing and the part it belongs on). Several
equally good routes become pages turned at the book stand (`SETUP_PAGE`); none is chosen by registry order. A route
picked in the optional planner pins that page. The page is sent in the snapshot; lifting a staged bottle and tipping it
over the mouth (or the batch shortcut) sends a commit with the `SETUP` flag and the revision the player saw. The server
recomputes the preview and refuses with a reason, consuming nothing, if it changed; otherwise it sets the batch out
through the same transaction as the planner (`setOut`) and pours the tipped bottle. The searchable planner stays one
deliberate step away (the book's secondary action or `K`) and is never needed for a routine batch.

**Transfers.** Lifting a rack bottle or dose cup is a carry lease on that part with a pose (`GRAB` with an
acknowledgement). The carrier's samples move the pose, which every tracking client receives in the snapshot's `held`
list (`carry`, `x`, `z`); tipping commits the pour or dose. Ownership moves once, when the server accepts the commit;
a refused commit is acknowledged with its reason and the object returns. `WorkshopTransfers` plays lift, travel, align,
tip, flow, return and settle: predicted for the sender, reconstructed from snapshots for observers, and never an
authority. Batch pours and fills are paced on the server (a pour every 14 ticks after an 11-tick lead, a fill every 16
after 5) and the snapshot names the next commit's game time, so each bottle's visible lift ends as the server commits
it.

**Protocol 6.** The intent envelope gains the view epoch (incremented each time a working view opens; an intent from
an earlier view is ignored), the sequence as the operation id, the expected revision and the flags `ACK`, `DEEP`
(posture) and `SETUP`. `WorkshopAckS2C` answers each acknowledged commit with ACCEPTED, REFUSED (and the reason) or
IGNORED. `SETUP_PAGE` turns the recipe page; `SWITCH_STATION` moves the view to a station at most three blocks away,
validated as an ordinary use there (reach, `mayInteract`, line of sight, Forge's right-click event). Client and server
need the same build.

**Posture, process version 2.** The paddle can work along the bottom (held left button, or `V`). `ToolTrack` keeps the
share of credited movement made deep; version 2 Kettle rules feed it to `ReactionFamily.mixRate`, where it matters most
for dense sediment. A process payload records the rules it was set out under: batches saved before this change keep
version 1 rules and their original cue wording, and only batches set out now use version 2.

**Material feedback.** The liquid is a client height field (`KettleSurface`): the paddle's wake, rings where a pour or
dose lands, and fragments of each dose drawn by its arrival family from client presentation profiles (`docs/DATAPACKS.md`). Held tools follow
`ToolMotion` (a little weight, a lean into the stroke, an eased return to the rest), and the paddle disturbs the
surface only while its pose reports contact, the same contact flag its samples carry to the server. None of it is sent
to the server or affects scoring. A kettle more than 10 blocks from the camera that nobody on this client is working
at simulates its liquid at 20 Hz, draws it flat and leaves its recipe page's icons and print undrawn; its state,
material accents and transfers are drawn as usual.

**Guidance and HUD.** `guidance` (MINIMAL, GUIDED, DETAILED) decides how much is said in words (`WorkshopGuidance`):
the hovered part's short label always, the next useful action and first-use demonstrations when guided, numbers and the
full control help when detailed. Refusals and urgent warnings always show. The hotbar is the supply strip (its keys,
and the wheel with empty hands, choose what is in hand), and the health and food bars stay visible.

**Stations.** The Kettle was recomposed for the close-up (a wider opening, the bottle rail in front, the dose tray and
book stand on the left, the paddle rest on the right); the Alembic reads as boiler, vapour path, condenser, diverter,
receiver and a separate waste crock, and its idle fitting chooses purification or reclamation, showing the other
operation's outcome before anything is used (`A_MODE`, committed when charged). Block shapes, render bounds, part
volumes and picking were changed together, and the parts' arms are drawn with the player's skin at the grip
(`hands`). `WorkshopArmRenderer` uses separately baked vanilla classic/slim arm and sleeve parts, translated and
rotated without scaling for every tool and transfer. It queues their poses and draws a culled translucent pass after
the particles, once the station's glass, liquid and reaction effects have been drawn. Dynamic apparatus translucency
uses `translucentMovingBlock`, and arms use `itemEntityTranslucentCull`, so both enter Fabulous's item/entity target
before its final composite (the chunk translucent target is cleared after block entity rendering). The default
`armOpacity` is 0.45, fading toward the shoulder with a lighter sleeve overlay; neither the shared player model nor ordinary player rendering is
modified. Reload and disconnect clear its queued poses and cached models.

## Third-party potion mods (spec 18)

Apothecary 1.5.2, Potions, Potions And More Potions 1.0.4, PotionsMaster 0.6.0 and RPG Potions 1.2.0 (jars in `libs/`,
compile-only, joined to the dev runtime by Gradle flags) all brew through Forge's brewing registry, so the built-in
adapter already performs their steps. Their support is data, generated by `tools/generate_data.py` from their source:
plans for every recipe they register (Apothecary's config defaults; its six that need Iron's Spellbooks stay contextual),
reagent profiles, effect policies and Alembic recipes, all under `compat/<modid>/` and conditioned on `forge:mod_loaded`
(definition files accept Forge conditions for this). Every plan is still replayed through the live registry, so a
changed config or another mod answering first leaves a plan reported and never offered.

- **Loose matches.** A plain Forge `BrewingRecipe` with a vanilla `Ingredient` input compares items only, so RPG
  Potions' Awkward-based recipes also turn Water or any drinkable potion into theirs at a stand. `RegistryQuery` finds
  the recipe that answered and the Forge adapter refuses a match against a declared input that names other contents
  (`NbtUtils.compareNbt`, partial); subclasses with their own `isInput` decide for themselves. The Kettle brews what a
  recipe declares, as JEI shows it; discovery reports such matches as loose.
- **Effects.** A policy lists an effect only after its mechanic was read: attribute, per-tick or event effects that
  just need to be active scale like vanilla ones. Instant effects never scale; Leap (removes itself after its jump),
  Smoke (RPG Potions spawns splash and lingering smoke from the bottle's own duration) and the Iron's Spellbooks mana
  effects are metadata-only.
- **Plan search.** Destination search is a shortest-first incremental graph traversal on the server thread, cached for
  32 canonical inputs. The scheduler spends at most 256 edges per server tick and 64 per active request slice. One
  catalog stops at 32,768 examined edges or 8,192 pending nodes, searches at most the configured eight transformation
  steps, and reports incomplete/budget-limited results rather than treating omitted alternatives as unsupported.
  Contextual adapters are queried from the currently open tray and are intentionally not promised to be enumerable.
  A selected stable key is replayed directly against current recipes, independent of page and tray-list limits.
- **Notebook.** The recipe, favourite and Compatibility pages consume the authoritative server report in atomic pages
  of at most 256 entries. Statuses distinguish effect-scaling support, metadata-only output, exclusion and validation
  failure. Client recipe data supplies presentation, never recipe authority.
- **Additive API v1.** `catalog(...)` advances bounded discovery work and returns 24-route pages with generation,
  incomplete, budget-limited and omitted-alternative fields. Callers schedule repeated server-thread calls instead of
  spinning. `resolve(...)` validates one stable key directly. The existing `plans(...)` method retains its legacy
  512-route cap and behavior for existing callers.

## ADR-7: Presentation libraries (1.3.0)

**Decision.** Historically (1.3.0–1.3.2) Diegesis hosted the close-up view (removed in 1.4.0 per ADR-8; `WorkshopCamera` now presents every view); GeckoLib animates the apparatus mechanisms, playerAnimator poses
the brewers' bodies, Patchouli is the Notebook's reference, and Ponder plays demonstrations. Each library has one job and
none is an alternate crafting engine: no clip end, rendered frame, page read or demonstration ever moves an item, claims a
part, ticks a job, records history or awards anything.

**Dependencies.** Diegesis was optional in 1.3.2 and removed completely in 1.4.0 (ADR-8). Patchouli (`1.20.1-85`) and GeckoLib
(`4.8.4`) are required on both sides. Ponder (`1.0.91`, with the Flywheel it needs) and playerAnimator (`1.0.2-rc1`) are
optional client libraries, range-checked when present, the same ranges as the sister mods so one pack resolves one copy;
Create is not required. Brewing needs nothing of Ponder on a server, but Ponder 1.0.91's own network channel refuses a
connection when only one side has it, so a pack that gives clients Ponder needs it on the server too. Without Ponder the
Watch buttons say why and practice stays; without playerAnimator nobody's body is posed. `OptionalLibraries` names neither,
and `PresentationResourcesTest` holds that each library is imported only from its own packages and that common code never
imports client code (client-bound packets, client mixins and the mod constructor are the documented exceptions).

**One description of what is seen.** The synced workshop snapshot (with its lease list naming each holder and pose),
accepted station effects and the transfer schedule remain the presentation source for every consumer: renderers, rigs,
body poses, Notebook cards and Ponder fixtures read them and never infer stages of their own. Protocol 7 added
`StationEffectEvent.actor` (the player whose validated action caused the effect, stamped by the
server through `EffectActor` around the station call; none for the station's own tick) and `WorkshopHostC2S` (removed in Protocol 8, 1.4.0). Racks emit
the same accepted effects for placements, takes, group takes, packing and unpacking.

**GeckoLib.** Five rigs (`kettle_apparatus`, `mortar_tools`, `mortar_station`, `alembic_apparatus`, `apothecary_rack`) are
authored in `art/brewing_rigs.py` (exported and checked by `tools/generate_rigs.py`), in the renderers' own station-pixel
frame, so bones line up with part volumes, anchors and arms in all four facings. GeckoLib 4.8.4 runs controllers on one
model-wide clock that can not give a paused game, a late observer or a Ponder scene its own phase, so `RigClip` samples the
baked clips at a phase named by synced state: persistent poses from the snapshot (burner step, clamp, fitting, diverter,
coolant valve, lid, a sealed bowl's linen), continuous motion from bounded state (the carriage riding to the bottle being
filled and its valve opening with the accepted flow, the scraper bending in contact, condensate while the still runs) and
transients timed from the moment a synced value changed (the burner's detent, the lid lifting, the recipe leaf turning,
the pestle's press, the cup settling, rack tags swinging, the cradle's catch). A station seen for the first time never
replays an old change; reduced motion keeps every state pose and drops transients. Each station instance has its own
animatable and memory (`StationRig`, weakly keyed); block entities hold no library type. Liquids, materials, bottles,
doses, kits and every item keep their procedural or `ItemStack` rendering, so potion identity, colour and glint are
unchanged, and the Kettle's height field is untouched. A missing or failing rig is reported once and the renderer draws its
previous plain parts.

**playerAnimator.** One layer per client player (`BrewerPoses.LAYER`, priority 1100: above idle weapon poses, below combat
attack layers), first person disabled (the working view's own arm renderer is the one owner of the local hands). `PoseRules`
choose a held clip from the part the lease list says this player holds (paddle at the surface or the bottom, pestle,
scraper, a carried bottle or cup, an Alembic control) and a one-shot from an accepted effect naming this player; a helper
on the burner is posed for the burner, never for the brewer's paddle, and nobody without a claimed part is posed by holding.
The layer stops at once when the lease ends, and is never kept while riding, swimming, sleeping, gliding, using an item,
spectating or dead. Repeated or stale effects (by position, incarnation and sequence, and by game time) change nothing.
Clips (28, each with a `_reduced` twin) are authored in `art/brewing_poses.py`; legs, root and movement are never keyed.
`bodyAnimation` (FULL, REDUCED, OFF) is a client option; reduced motion calms FULL to REDUCED.

**Patchouli.** The existing `brewers_notebook` item opens `immersive_brewing:brewers_notebook` through Patchouli's API
(`custom_book_item`, `dont_generate_book`: no second guidebook, the one-time grant and the item's recipe unchanged). A
finished potion in the other hand keeps priority: the label editor, exactly as before. The book is i18n: 12 categories, 44
entries, live cards (`client/guide`) that read only cached client data (`ServerCatalog`, synced server config, synced
definitions, the player's own guide data, the key bindings) and compute once per display. The operational workspace
(`NotebookScreen`: live search, favourites, journal actions, compatibility report, practice) stays and is reached from the
book's Workspace buttons (`NotebookScreen.at(page)`) and back through its Reference button; an old saved tab opens the
matching entry (`NotebookTopics.forTab`). `notebookClassic` opens the workspace directly; a broken book falls back to it.
At a station, `J` reads the entry for the station; with a running batch it asks first: seal it and read (the existing seal
intent), or read while it runs. The player's own input is neutralised and their own claims released first; nobody else's
batch pauses; returning re-validates the view and resumes nothing.

**Ponder.** One plugin (`client/compat/ponder`), registered once at client setup when Ponder runs: 20 lessons, each a
storyboard on a generated structure template (`tools/generate_ponder.py`, `assets/immersive_brewing/ponder/*.nbt`), listed
under its items, five topic tags and a hidden tag per lesson that the Watch buttons open (`PonderUI.of(item, tag)`).
Demonstrations run the real pure processes (`KettleProcess`, `MortarProcess`, `AlembicProcess`) with scripted hands on the
stations of Ponder's own level (`DemoBench`, `Timeline`, `FrameInstruction`): the real renderers, rigs and cues draw them.
Every change is a Ponder instruction, so pause stops it and seek or replay rebuilds it from the start; drivers are made
fresh per stretch. `PresentationClock` gives demonstration levels the scene's time and `PresentationScope` keeps their
liquid surfaces and tool motion apart from a real station at the same coordinates (with the scene clock: a seek back is a
bounded reset), and keeps the local working view, transfers and practice out of them. Demonstration stations make no world
sounds or particles. The demonstrating brewer (`BrewerActor`) is a posed player model, not a player. Watching a lesson from
a book opened at a station leaves the working view first (Ponder is not a child screen of a station).

**Execution contexts.** Real work (intents), interactive practice (`PracticeBench`, client only, unchanged) and Ponder
demonstrations are separate: practice and demonstrations can never send `WorkshopIntentC2S`, and a demonstration never
reads the local hand or practice state.

## ADR-8: Single presentation host (1.4.0)

**Decision.** Remove all compile-time and runtime integration with Diegesis. `WorkshopCamera` paired with `WorkshopScreen` is the sole presentation host for every working view (`CLOSE_UP`, `EYE`, `INSTANT`), and the mod neither depends on nor detects Diegesis at runtime.

**Consequences.**
- Removed `integration.diegesis.*`, `client.workshop.host.*`, `WorkshopHostC2S`, `StationSceneOptions`, `assets/immersive_brewing/diegesis/stations/*.json`, `ClientConfig`'s `cinematicHost` (`CINEMATIC_HOST` / `workshop.cinematicHost`) option, and `WorkshopCamera.Flight`.
- Moved `SeeThroughItems` into `client/render/` and replaced `META-INF/licenses/Diegesis-MIT.txt` with `META-INF/licenses/THIRD-PARTY-MIT.txt` covering `CameraMixin` and `SeeThroughItems` (adapted from MIT-licensed code).
- Bumped `ModNetwork.VERSION` from `"7"` to `"8"`. Old client configs containing `cinematicHost` under `[workshop]` are ignored cleanly on load, and servers/clients running Diegesis alongside 1.4.0 run without interaction.

## Deviations from the spec

| Spec | Deviation | Effect | Reason |
|---|---|---|---|
| 8.1 heat model | Two-stage lag: a burner value follows the draft target and the liquid follows the burner (same form as the spec's formula with the target replaced by the burner) | High draft held too long overshoots, as spec 7 describes | The spec's single-stage form approaches the target exponentially and can never overshoot |
| 8.1 "must not add the same error penalty twice" | Signature trouble (foam, sediment, ...) is driven only by circulation and additions; heat errors are scored only by the thermal term | Visual heat effects (boil size, shimmer) follow heat without costing circulation credit | Avoids counting one heat mistake in two terms |
| 8.2 participation | A phase's thermal and circulation credit counts only if the player gave any input during it or in the 3 s before it began; no input at all gives C = 0 | A default setting that happens to fit one phase earns nothing | The spec's "low activity must not be accidentally rewarded" |
| 14 replacement guard | `@Inject` at the head of the private `isBrewable` instead of a `@Redirect` of its call in `serverTick` | Same behaviour: `isBrewable` has exactly one caller | Simpler and immune to call-site drift |
| 11.2 drinking time | Baseline is the duration the use event carries (32 for vanilla), shifted by `round(4 - 0.08Q)`; a client render redirect uses the final observed event duration for the first-person animation | Intended to compose with other use-time listeners without applying quality twice; other-mod runtime behavior is not claimed until matrix-tested | The gameplay duration remains event-based; only the renderer denominator needs the client mixin |
| 16.7 effect-quality handlers | Handlers are consulted on `DRINK` and `SPLASH` only; on `LINGERING` and `ARROW` other mods' items stay metadata-only | A handler declaring those paths is not called there | Clouds and arrows keep only the potion, not the item, so there is no stack to hand a handler; documented in `docs/API.md` |
| 5.1 water filling | The Kettle's fluid handler reports no tanks and only fills whole bottles | Pipes and buckets fill bottles; overlays show no reservoir | The Kettle stores no water; a tank would invite overlays and pipes to treat it as storage |
| 16.1 brew profiles | A profile sets phases, bands, disturbances and inertia; phase timing comes from the plan's difficulty tier (spec 8.3), not the profile. `presentation.accent` and the bounded `steam`/`foam`/`bubble`/`glint`/`mote` vocabulary are synced and rendered | Packs tune a reaction's feel and safe presentation, not its length; accessible palettes and particle/reduced-motion settings remain authoritative | One timing rule for every plan keeps durations within the spec's caps while presentation stays cosmetic |
| 17 Smithing durability | No durability multiplier of our own: Smithing's `ItemStack.hurt` hook scales paddle wear from its quality data | Tested: a masterwork smithed paddle wears less | The spec forbids a second, conflicting multiplier |
| Plan file names | `ControllerLock`, `InputValidator`, `GraceWindow` live in `SessionManager`/`ActiveSession`; `StationItemHandler`/`StationFluidHandler` are `AutomationHandler` and the Kettle's `WaterHandler`; `integration/tanning` is data only | None | Fewer, smaller classes with the same responsibilities |
| Handoff 12 Diegesis | A local part-volume and working-view substitute instead of the Diegesis library | Same interaction model; keyboard navigation and a no-camera mode are available | Diegesis lacks both and had no resolvable artifact (ADR-5). Superseded in 1.3.0, removed in 1.4.0 (ADR-8) |
| Cinematic handoff, Diegesis | Not adopted in 1.2.0; its camera hook is adapted under MIT | Brewing kept one authority for parts, intents and jobs | Adopted as optional host in 1.3.0/1.3.2, removed in 1.4.0 (ADR-8); MIT notice kept in `THIRD-PARTY-MIT.txt` |
| Library handoff, Ponder and playerAnimator | Optional client dependencies instead of required ones | Without them: Watch buttons disabled with a reason, no body poses; everything else unchanged | One pack resolves one copy with Create's bundled Ponder and the sister mods' ranges; servers never need them (ADR-7) |
| Library handoff, Diegesis camera modes | INSTANT and EYE keep the native camera | The same domain, input and geometry in both hosts | Removed in 1.4.0 (ADR-8); `WorkshopCamera` now handles every mode directly |
| Handoff, keyboard tool work | Holding the Work key moves the held tool in a steady circle around the work point at a speed set by the effort (gentle, normal, firm); the arrow and page keys move the work point | Keyboard play reaches the same work rates as the mouse with single keys | No key chords, and the server's bounds apply to both |
| Handoff, datapack reload | `/reload` does not seal hands-on batches; their setup is in the payload and completion revalidates the recipe | A reload mid-batch changes nothing; unresolvable work is held | The handoff's "invalidate only what can no longer be validated" |
| Assistance | The time multiplier has no hands-on counterpart; the band multiplier widens the Kettle's ideal heat band | Assistance keeps the full scoring range | Hands-on work has no cue clock to slow down |

## Deferred roadmap

The authoritative 1.1.0 recommendations leave the following explicitly deferred:

- **P2 / optional later:** direct drinking from a carrier, shareable formula cards, reagent jars, unattended Kettle
  production, additional Alembic salvage uses/group sizes, scripting bridges, broader rack/apparatus cosmetic variants
  and newly advertised mod adapters after their complete journey matrices. (Physical loading and collection arrived
  with the hands-on workshop.)
- **P3 / future expansion:** native blending, coatings, herbalism, fermentation, solvents, multidose flasks, incense,
  village commissions, simultaneous cooperative brewing, full world-space/VR brewing and other loaders.

They are not hidden 1.1.0 features. Existing extension points remain the adapter registry, reagent/brew/effect data,
exact-stack metadata and committed result events.
