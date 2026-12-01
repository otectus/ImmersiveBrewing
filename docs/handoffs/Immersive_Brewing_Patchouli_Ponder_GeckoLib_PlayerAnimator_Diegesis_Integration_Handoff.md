# Immersive Brewing — full Patchouli, Ponder, GeckoLib, playerAnimator and Diegesis integration

**Coding-agent implementation handoff · 15 November 2026**

## 1. Assignment and verified starting point

Implement complete, coordinated integration of **Patchouli, Ponder, GeckoLib, playerAnimator and Diegesis** with [otectus/ImmersiveBrewing](https://github.com/otectus/ImmersiveBrewing). Deliver finished workstation scenes, animation assets, an integrated Brewer’s Notebook, replayable demonstrations, reliable multiplayer behavior, migration coverage and release documentation. Adding dependencies, sample pages or one animated prop does not complete this assignment.

This is a Brewing-specific integration. Its central concerns are exact potion identity, multi-serving batches, preparation, heat and agitation, timed transfers, distillation fractions, cooperative tool use, and preserving recoverable work. Do not transplant Jewelry’s single-workpiece workflow or another mod’s station classes, ownership rules or quality formula.

### 1.1 Baseline inspected

| Property | Reviewed baseline |
|---|---|
| Repository / branch | `otectus/ImmersiveBrewing`, `main` |
| Commit | `4bd550a81e5e57ac21ca0a51f22aa49c4c5b2fe9` |
| Mod version | `1.2.0`, unreleased development |
| Platform | Minecraft `1.20.1`, Forge `47.4.23`, Java `17` |
| Namespace / package | `immersive_brewing` / `com.otectus.immersivebrewing` |
| Network protocol | `6` |
| Batch persistence | `LedgerCodec` schema `3`, with schema `2` legacy support |
| Existing Diegesis use | Adapted camera hook with MIT attribution; no declared runtime library dependency |

The reviewed implementation **already contains the hands-on overhaul**: a true close-up camera, four physical workstation views, persistent processes, direct Kettle setup, carried bottles and dose cups, paced transfers, cooperative part leases, keyboard controls, a local liquid surface simulation and classic/slim player arms. Preserve these systems and integrate the libraries around them. The earlier cinematic-overhaul brief is design context, not proof that these features remain unimplemented.

Start by recording the actual checkout and comparing it with this baseline. If a newer checkout already integrates a library, extend that implementation instead of creating another host or synchronization path. Existing paths and behavior in this document refer to the reviewed commit. Suggested new class names, scene IDs and content IDs are proposals, to be mapped onto the actual codebase.

No repository builds, dedicated-server sessions or gameplay tests were run while preparing this handoff. Existing test reports are evidence about the baseline only; the integrated release requires new runs.

### 1.2 Division of responsibilities

| Owner | Responsibility |
|---|---|
| Brewing domain | Recipes, exact inventory custody, reservations, input validation, per-part cooperation, attendance, process ticks, scoring, finalization, quality inheritance, persistence and rewards |
| Diegesis | Default cinematic station host, scene composition, interactive parts, camera presentation and scene lifecycle |
| GeckoLib | Authored mechanical movement and tool poses, combined with Brewing’s procedural liquids, material response and item rendering |
| playerAnimator | Player body and arm poses visible in the world, driven by accepted work and bounded presentation state |
| Patchouli | The Notebook’s complete reference experience, contextual explanations and navigation to live operational tools |
| Ponder | Isolated, deterministic demonstrations linked to the Notebook, station items, tools and supplies |

There must be one owner for each camera, hand, carried stack, process tick and completed result. Library callbacks never become an alternate crafting engine.

## 2. Coverage inventory and source map

### 2.1 Gameplay that the integration must cover

| System | Existing behavior to preserve and polish |
|---|---|
| Apothecary’s Mortar — `apothecary_mortar` | Prepare 1–4 reagent units using pressure, grinding, folding and scraping; recognizable texture endpoints; prepared kits retain reagent identity and extraction quality |
| Brewer’s Kettle — `brewers_kettle` | 1–6 compatible bottles; direct route preview and first-pour setup; fuel, doses, heat, agitation, settling and sequential bottling; container-only finishing |
| Alembic — `alembic` | Purification and reclamation fittings; charge, coolant, burner, clamp, fraction diversion and receiver; distinct output economics and interruption rules |
| Apothecary Rack — `apothecary_rack` | Six exact stack positions, reservation ghosts, labels, direct placement/taking, group actions and carrier packing |
| Brewer’s Notebook — `brewers_notebook` | Reference, server catalog, favorites, history, compatibility report, pinned guidance, practice, and other-hand potion labeling |
| Batch Carrier | Six exact stacks, selected slot, named loadout, staging and transport; preserve metadata and existing equip-selected behavior |
| Recovery Batch | Portable custody of a whole saved job; install sealed, preserve opaque unsupported data, avoid partial reconstruction |
| Wooden / iron paddles | Different durability; iron is not an automatic quality upgrade; preserve Smithing-dependent wear and enchantment rules |
| Prepared Reagent Kits | Extraction-bearing inputs, original reagent identity, existing stack limits and return/remainder rules |
| Spent Alchemical Salt | Reclamation product with its existing dye/stained-glass uses; explain it without introducing a new progression grind |

Use registered items and actual data definitions for illustrations and examples. Do not introduce another manual item, replacement potion family, duplicate station block, generic “alchemical fluid” inventory or compulsory Mortar step for every first brew.

### 2.2 Begin with these existing files

Java paths below are relative to `src/main/java/com/otectus/immersivebrewing/`.

| Area | Existing implementation |
|---|---|
| Architecture and rules | `docs/ARCHITECTURE.md`, especially ADR-5 and ADR-6; `docs/API.md`; `docs/DATAPACKS.md`; `docs/CONFIGURATION.md`; `docs/TESTING.md` |
| Authority and setup | `interaction/WorkshopIntents.java`, `blockentity/StationBlockEntity.java`, `blockentity/KettleSetupService.java`, `blockentity/BatchStaging.java` |
| Work and persistence | `workshop/WorkshopAction.java`, `workshop/WorkshopProfile.java`, `workshop/ReactionFamily.java`, `batch/JobLedger.java`, `batch/LedgerCodec.java`, the concrete workshop processes |
| Client orchestration | `client/workshop/ClientWorkshop.java`, `WorkshopScreen.java`, `WorkshopCamera.java`, `WorkshopProjector.java`, `WorkshopTargets.java`, `WorkshopTransfers.java` |
| Teaching and access | `client/workshop/WorkshopGuidance.java`, `WorkshopKeys.java`, `WorkshopTutorial.java`, `PracticeBench.java` |
| Rendering | `client/render/KettleRenderer.java`, `MortarRenderer.java`, `AlembicRenderer.java`, `ApothecaryRackRenderer.java`, `WorkshopArmRenderer.java` |
| Procedural presentation | `client/presentation/KettleSurface.java`, `ToolMotion.java`, `PresentationProfiles.java`, `PresentationPolicy.java`, `StationAnchors.java`, `StationVisualCache.java` |
| Notebook and catalog | `guide/PlayerGuide.java`, `guide/GuideHooks.java`, `item/BrewersNotebookItem.java`, `client/screen/NotebookScreen.java`, `client/ServerCatalog.java` |
| Pack integrations | `api/ImmersiveBrewingAPI.java`, `api/BrewingAdapter.java`, `api/event/`, `integration/`, `client/compat/jei/`, `compat/jade/` |
| Protocol and quality | `network/ModNetwork.java`, `network/packet/`, `potion/QualityMath.java`, `potion/QualityInheritance.java` |

Before changing the host, trace one real Mortar preparation, one multi-step Kettle brew, one purification, one recovery installation and one Rack-to-carrier transfer from input to final inventory. Document where each action validates, commits, synchronizes and persists.

## 3. Non-negotiable Brewing invariants

### 3.1 Potion identity and quality

Keep the existing output contract: the live brewing adapters determine the actual vanilla or modded potion result, with Brewing metadata added according to current policy. Preserve foreign NBT, custom effects, labels, lineage, brewer/refiner information, container types and remainders.

The existing quality formula remains `Q = round((E + 3C) / 4)`. Raw preparable reagents count as extraction 50. Grades remain Crude 0–34, Standard 35–69, Fine 70–89 and Masterwork 90–100. At quality 50, supported effects match their ordinary behavior. Finite durations permitted by policy scale from 0.8× at quality 0 to 1.2× at quality 100; amplifiers, instant effects, infinite durations and mixed bundles such as Turtle Master retain their existing protections. Drinking-time adjustments remain bounded to four ticks in either direction.

Rebrewing a finished potion must not wash away a lower score. Preserve the existing minimum-quality rule for modifiers, container-only behavior, brewing-stand behavior and purification lineage. Purification remains once per lineage, with its current configured improvement cap, normally 70. That cap limits improvement; it must not reduce an input already above the cap. Preserve the existing weak-run behavior as well. Carry the same rules through drinking, splash application, lingering clouds and tipped arrows.

Render color is not potion identity. Two visually identical bottles may be incompatible inputs. Neither Diegesis tanks nor a GeckoLib bottle model may collapse them into a color, fluid ID or floating-point volume. A six-serving batch must still produce exactly six entitled servings, including after disconnects and retries.

### 3.2 Custody and commitment

Every visible item must have an identifiable authoritative owner: player inventory, station inventory, reserved job, finalized output, carrier or recovery payload. A held-tool pose or transfer animation is not another inventory.

Preserve the existing atomic boundaries:

- A displayed route is only a preview. The accepted, revision-checked first pour commits direct setup and the associated input movement together.
- Grabbing and returning a bottle or dose follow the existing acknowledgments and carry ownership rules. Never also remove it through a Diegesis cursor inventory.
- Chemical completion validates the output through current adapters, honors vetoes, freezes results and records rewards exactly once. Filling bottles subsequently moves already-finalized output.
- A full destination pauses delivery; it does not delete output, reroll quality or award another completion.
- Untouched withdrawal follows each process’s current rules. A Kettle’s first dose and an Alembic’s first condensation matter; do not substitute “the animation started” as a commitment boundary.
- Breaking a station flushes authoritative work into the existing recovery pathway. Unsupported or newer payloads remain recoverable as opaque data.

Reagent preparation, brewing and refinement events must still fire once per committed result. Do not award XP, advancements, notebook milestones or rewards when a clip ends, a Ponder scene plays, a page is read or a spout finishes animating.

### 3.3 Cooperation and attendance

Brewing uses leases on individual parts, not a single exclusive station operator. Keep the current 60-tick renewable part leases and their validation. Two players may contribute through different tools or controls; competing claims to one part resolve on the server. Productive helpers participate without taking away the original brewer’s credit.

`StationBlockEntity.workshopTick` remains the sole server process tick. Physical work follows current attendance rules: a participant within the configured distance, normally eight blocks, keeps the batch attended; after the existing 40-tick absence grace, physical work seals and freezes. Sealing extinguishes or neutralizes the relevant machinery and releases tool tracks. Reloaded running physical jobs reopen sealed, without offline progress. Autonomous reclamation retains its existing exception.

Closing a view is not inherently the same as sealing a batch. A player reading a book may still be nearby, and another participant may still be working. Preserve that distinction throughout help screens, camera changes and scene exits.

## 4. Dependencies and platform setup

Use Forge 1.20.1 artifacts. These are concrete integration targets verified or established from the upstream project sources for this handoff, not instructions to select an unqualified latest version. Resolve and inspect their actual jars and dependency metadata before finalizing the build.

| Library | Target artifact / version | Repository or release source |
|---|---|---|
| Diegesis | `curse.maven:diegesis-1790227:9624632` — Forge `1.0.0-beta.10+1.20.1` | Curse Maven; upstream release linked in section 17 |
| Patchouli | `vazkii.patchouli:Patchouli:1.20.1-85-FORGE` | `https://maven.blamejared.com/` |
| Ponder | `net.createmod.ponder:Ponder-Forge-1.20.1:1.0.91` | `https://maven.createmod.net/` |
| Flywheel | `dev.engine-room.flywheel:flywheel-forge-1.20.1:1.0.5` | `https://maven.createmod.net/` |
| GeckoLib | `software.bernie.geckolib:geckolib-forge-1.20.1:4.8.4` | `https://dl.cloudsmith.io/public/geckolib3/geckolib/maven/`; Forge release file `8285794` |
| playerAnimator | `dev.kosmx.player-anim:player-animation-lib-forge:1.0.2-rc1+1.20` | `https://maven.kosmx.dev/` |

For Patchouli, use its API classifier for compilation where appropriate and the complete artifact at runtime. Add the Flywheel API artifact only if code imports it. Do not add Create or Registrate merely to obtain Ponder. Do not shade these libraries or redistribute optional potion-mod jars.

Make all five integrations part of the normal supported release. A presentation toggle changes how an installed integration behaves; it is not a reason to leave the default experience incomplete. Declare required dependencies and loader-side constraints accurately in `mods.toml` and the distribution metadata. Verify the dependency graph with Create absent and present, resolving one compatible Ponder/Flywheel version rather than loading duplicates.

Keep Diegesis server registration, common GeckoLib contracts and any common Patchouli references compatible with a dedicated server. Ponder screens, Flywheel rendering, playerAnimator client classes, Patchouli GUI code and all Minecraft client classes must remain behind client entry points. Do not force client-only libraries onto a server through an accidental common-class initializer. Test both the ordinary distributed pack and a minimal server installation containing its actual required common dependencies.

Diegesis is a beta API. Pin the tested artifact and a justified compatibility range; avoid an open-ended promise of compatibility with future betas. Keep imports within its public `api` packages. Inspect implementation sources to understand behavior, but do not depend on internal focus/session classes.

Update ADR-6 to explain the new decision: adopt Diegesis as the presentation host while retaining Brewing’s process and transaction authority. Keep the existing Diegesis MIT notice wherever adapted code remains. Remove obsolete camera hooks only after the replacement and accessibility paths are proven; preserve unrelated potion-quality and brewing-stand mixins.

## 5. Diegesis: a complete host over the existing workshop

### 5.1 Adapter boundary

Introduce a small boundary between the existing workshop controller and its presentation host. Suggested responsibilities are `BrewingStationHost`, `DiegesisWorkshopHost`, a native accessible host, and a shared scene/presentation snapshot. Reuse existing classes when they already fulfill these roles.

The default `CLOSE_UP` experience must run through real Diegesis station registration, scene resources, behaviors and lifecycle. Reusing one copied camera method or placing a decorative library screen over the old controller is not full integration.

Register all four stations under `immersive_brewing`. Use the public station/scene APIs, `StationBehavior`, `StationView`, scene events and render hooks. Use shared station access; do not call `.exclusive()` as a shortcut around Brewing’s part leases. Avoid library seats becoming a second ownership system unless seats are purely presentational and cannot exclude a legitimate cooperating player.

Continue routing semantic actions into `WorkshopIntents` and its current packet/acknowledgment path. A Diegesis callback should translate scene input into the same action the native keyboard path produces. Do not send both an existing workshop packet and `StationView.sendAction` for one gesture. If a custom-action bridge is necessary, make it the single transport for that action and immediately delegate to the same validated domain handler.

Do not migrate the workstation into Diegesis’s generic menu authority merely because beta.10 supports menu stations. Brewing’s reserved jobs and paced transfers require its existing transactions. Bind any library-visible inventory only where it genuinely maps to canonical inventory and every mutation preserves those transactions. Otherwise use non-owning rendered item nodes and semantic commands.

### 5.2 Opening, closing and transitions

Normal block use must pass Brewing’s ordinary server validation, including reach, permissions and applicable interaction events, before the server opens the Diegesis view. Retain station/job/view-epoch identity. Align Diegesis admission with that approved opening without bypassing server authority.

The public `.openWhen` condition also affects explicit openings: setting it permanently false is not a valid way to disable automatic interception and still allow `Diegesis.open`. If scoped admission is required, implement a narrowly scoped server-side condition that recognizes the validated request and cannot leak permission to later calls. Do not import private station-manager classes to defeat the check.

On exit, damage, death, logout, dimension change, invalid reach or station removal:

1. Stop local tool contact and key/button repetition immediately.
2. Release or expire this player’s part leases through the existing authority path.
3. Resolve carried-item ownership through the existing return/cancel rules.
4. Stop the player’s own presentation layer and transient effects.
5. Close only the matching station session and restore the prior camera, input and HUD state.
6. Let the domain decide whether the batch continues, seals or remains recoverable.

Window-focus loss must immediately neutralize held keys, buttons and contact, following the existing focus-loss policy; it need not forcibly close a valid view. Do not resume productive contact automatically when focus returns. Do not close another player’s session or a newer session reached through a rapid station switch. Late acknowledgments from the previous view must not animate or mutate the new one.

Preserve deliberate neighboring-station navigation. The existing `SWITCH_STATION` path validates the offset, ordinary block use and release of the old view. Do not enable a library camera-neighbor feature that silently opens arbitrary stations or skips the current three-block switch constraint.

### 5.3 Camera and accessibility

Preserve the existing `CLOSE_UP`, `INSTANT`, `EYE` and `AUTO` choices and the legacy configuration migration. Reduced motion must retain its instant/static behavior; an eye-level mode must not move the camera. The current Diegesis camera API does not provide a documented universal stationary-camera switch. A transition duration of zero is not proof of no camera movement, and `moveCamera` is an offset tool, not a stationary-mode guarantee.

Use Diegesis for the default cinematic host. Retain or adapt the native host for camera modes the public library cannot express safely. Both hosts must share commands, snapshots, tool geometry, accessibility and gameplay semantics. This explicit fallback is preferable to forcing camera movement or reaching into library internals.

Keep collision-aware framing, safe view restoration, inspect-and-return behavior, the lower screen area reserved for hotbar/health, and framing for all four block orientations. Evaluate low ceilings, adjacent walls, narrow rooms, GUI scale, wide and narrow displays and modified FOV. Never move the actual player to fake a close-up or to satisfy reach.

Exactly one camera provider is active per frame. Gate the existing `Camera.setup` hook and FOV handler when Diegesis owns the view; do not allow two handlers to overwrite one another. Resume the appropriate native host only through an explicit transition that revalidates session state.

### 5.4 Input geometry and all current actions

Diegesis continuous-stroke events are expressed on its scene interaction plane; they are not automatically Brewing’s bowl, liquid surface or depth coordinate system. Reuse `WorkshopProjector` and canonical station geometry to transform the actual rendered ray into the correct local work plane. Account for station rotation, camera inspection, GUI scale, hand mirroring, depth posture and both host modes.

Send bounded semantic samples, not client-computed progress. Preserve `ToolTrack` normalization and limits: implausible jumps or steps earn no work; banking, contact gaps and sample-rate normalization prevent mouse speed, FPS or packet spam from becoming a quality advantage. Preserve existing action budgets, increasing sequences, finite coordinate checks, line of sight, server part-volume checks and view-epoch validation.

Audit every current action, not just stirring:

| Current `WorkshopAction` values | Required scene behavior |
|---|---|
| `GRAB`, `RELEASE`, `SAMPLE`, `PRESS` | Claim/return a tool, acknowledge held state, move in canonical space and press only when valid |
| `SET_CONTROL`, `FOCUS` | Operate burner/valves and focus parts without authorizing work through visual focus alone |
| `POUR`, `DOSE`, `FILL`, `STOP` | Use the current carried-item and paced-transfer state machines; stop without inventing refunds |
| `SEAL`, `UNSEAL`, `CANCEL`, `FINISH` | Apply actual lifecycle, untouched withdrawal and finishing rules |
| `INSERT`, `TAKE`, `TAKE_GROUP`, `PACK`, `UNPACK` | Exact item movement, reservation-aware group behavior and carrier packing |
| `DRAWER`, `BOOK`, `LEAVE`, `LEGACY_RESUME` | Open supported child tools, leave cleanly and retain recovery of old jobs |
| `BEGIN`, `SETUP_PAGE`, `SWITCH_STATION` | Begin through validated setup, page the current preview and switch through existing admission checks |

All 26 actions require mouse/keyboard parity where applicable. Preserve toggle work, discrete effort, bottom-sweep toggle, batch action, part cycling and all rebindable keys. Library defaults for scrolling, offhand swaps, throwing items, shift-click and inventory keys must not steal or duplicate a Brewing action.

### 5.5 Snapshot and render discipline

Keep the current domain snapshot as the authoritative presentation source. Diegesis state may expose a bounded derived view, not a second persisted ledger. If using `StationState.data`, respect its copy/update semantics and coalesce complete updates instead of treating the returned compound as live mutable storage.

`StationLogic.tick` must not advance Brewing processes. Its station-user lifecycle is unsuitable for preserving Brewing’s attendance and autonomous reclamation behavior. `NodePainter`, scene measurement and frame callbacks must be pure presentation; some draw/measurement paths can run more than once per frame. No item mutation, packet emission, particles, sound or random process advancement from those callbacks.

If the library hides a block while its scene is active, ensure exactly one visible station body remains. Use public visibility predicates such as `StationView.isBlockHidden` / `DiegesisClient.isSceneDrawn` as appropriate to the pinned API. Render world observers and the local scene from the same presentation state without duplicating bowls, liquid surfaces, bottles or tools. Rebind node references after `onSceneReady` and resource reloads.

## 6. Station-by-station experience

### 6.1 Apothecary’s Mortar

Build the scene around the real bowl, pestle, scraper, input shelf, prepared-kit shelf and dose cup. Make the selected tool and useful working area obvious without putting a permanent minigame meter across the bowl.

Show the five existing material families: **crystalline, fibrous, soft, brittle and liquid**. Their treatment should read through piece size, strands, cohesion, wetness and distribution. Pressing fractures or compresses; grinding changes texture; folding brings uneven material back into the working area; scraping transfers the prepared result only when accepted. Overworking must look like deterioration rather than another rewarding shower of particles.

Maintain the actual required-work and endpoint windows from `WorkshopProfile`. A prettier contact path does not alter scoring. Keyboard-generated motion must cover the same useful regions and effort choices. The Mortar remains optional when the recipe accepts raw reagents.

Provide contextual help for the material currently loaded, an endpoint illustration, a relevant Ponder lesson and the existing practice entry. Use current server data to explain counts and extraction; do not imply every reagent is ground identically or that prepared kits can substitute for arbitrary ingredients.

### 6.2 Brewer’s Kettle

Keep the direct physical route as the default: place compatible bottles, inspect the recipe stand’s ranked preview, add fuel and reagents, take the paddle and work. The searchable planner remains an available operational tool. A first Swiftness batch should be teachable with bottles, wart, sugar, fuel and paddle without requiring a tour of menus.

The route book must display the selected output, servings, next missing input, relevant costs and why a route cannot start. Ghosts remain previews. Changing page or losing preview revision before the first pour must cause a clean refusal or refresh, not silently choose another brew. Starting from an existing potion charges only the remaining route steps.

Keep bottle and dose transfers continuous and legible: lift, travel, align, tip, flow, return and settle. The current server schedule controls commitment; the reviewed implementation uses paced pours and fills with distinct lead/interval timings. Read those constants and adapt animation to them. Do not delay delivery until a GeckoLib clip reaches a hardcoded timestamp, or visually empty a bottle that the server refused.

The liquid should reveal thermal inertia, dissolution, agitation, trouble and rest using the existing `KettleSurface`, family signatures and presentation profiles. Preserve the distinction between agitation and heat penalties, and the existing calm decay that prevents stuck reactions. A settled surface is a meaningful work state, not an idle animation to cover with constant swirls.

| `ReactionFamily` | Required readable treatment and lesson emphasis |
|---|---|
| `GENERIC` | Understand heat, incorporation, useful motion and settling without specialized cues |
| `LIGHT_FOAM` | Gentle folding; excessive agitation creates readable froth |
| `DENSE_SEDIMENT` | Lift settled material with broad/deep work where the process version supports it; show sediment returning and eventual rest |
| `DELICATE_SHIMMER` | Preserve a fragile shimmer through careful treatment; hard stirring visibly disrupts it |
| `MAGMA_STREAKS` | Warm and fold viscous streaks; communicate the bottom-work requirement of current versioned rules |
| `SUSPENDED_BUBBLES` | Distinguish trapped gas from useful activity; calm treatment vents excessive bubbles |
| `DARK_WHORLS` | Disperse concentrated dark regions through mixing |
| `ALIGNING_GLINTS` | Incorporate undissolved material, then allow glints to align during rest |
| `FLOATING_MOTES` | Incorporate floating matter with gentle suitable motion; turbulence visibly throws it out of useful circulation |

These are presentation requirements around actual process logic, not new scoring rules. Kettle process version 1 saves retain their historical behavior; version 2’s deep-paddle posture must not be retroactively imposed on them. Help and cues must match the loaded process version.

For container-only finishing, show the fitting, modifier and closure, then the existing timed transformation. Do not add a second quality game, re-charge earlier recipe steps or replay brewing rewards. At the spout, each accepted bottle must match one finalized serving and its exact metadata.

### 6.3 Alembic

Present the charge, mode fitting, coolant jacket, burner, clamp, condenser, fraction diverter, waste destination and receiver as a coherent apparatus. Selecting purification or reclamation before charging must explain the actual alternative result.

Purification must visibly teach heads, hearts and tails, useful heat and coolant response, and which fraction reaches the receiver. Preserve the 3-to-2 or 6-to-4 serving economy, once-per-lineage limit and improvement cap without downgrading an already better input. Untouched withdrawal must return the actual reserved charge and coolant under existing rules. After condensation begins, do not offer a fictitious full refund.

Reclamation has its own existing autonomous behavior and outputs: spent salt and glass. It must continue correctly without a Diegesis viewer. Do not animate a player repeatedly tending a machine after they leave, or accidentally make the library’s presence requirement stop the process.

Use restrained vapor, visible condensate and readable receiver changes. Fraction clarity cannot depend only on color. Show short text or icon cues and a numeric option where helpful; keep decorative vapor from obscuring the diverter.

### 6.4 Apothecary Rack and Batch Carrier

Represent six exact positions with readable short labels and reservation ghosts. Draw each stack with its actual item model, tint, glint and count. Distinguish an empty reserved position from an occupied one and an available output from a reserved input.

Support place, take, take group, pack and unpack through the same canonical operations as the native interface. A group animation may move bottles sequentially for readability, but must not grant partial duplicated ownership between the carrier and Rack. Full inventory, mismatched reservation, changed slot or removed carrier must produce a precise, stable refusal.

Keep named loadouts, selected-slot behavior and the existing equip-selected action. Direct drinking from inside a carrier is outside this integration unless already implemented in the actual checkout. Do not add it accidentally through new inventory shortcuts.

Show strapped and ordinary carrier appearances appropriately, preserving Tanning’s cosmetic contribution. The Rack and carrier do not produce quality, XP or brewing milestones. Keep automation and simulated capability operations consistent with manual interaction.

## 7. GeckoLib: authored apparatus and responsive material

### 7.1 Asset and controller strategy

Use GeckoLib 4 APIs for the pinned artifact. Give each station instance its own animation state/cache; do not share a mutable controller across every Kettle in the world. Use proper per-instance identification for animated items if any are introduced. Resource definitions may be shared, mutable playback state may not.

Separate three kinds of presentation:

1. **Persistent pose:** lid/clamp position, valve angle, fitting selection, filled positions, sealed state and installed tools. Derive these directly from the latest snapshot, including on first render and late join.
2. **Continuous motion:** pestle contact, paddle path/depth, burner response, condenser activity and valve movement. Drive these from bounded state/interpolation rather than repeatedly restarting a one-shot clip.
3. **Transient response:** accepted grab, tap, dose arrival, bottle seating, closure and output presentation. Trigger only from deduplicated accepted events, with sensible cancellation and fade behavior.

Produce complete editable geometry, textures, animations and export instructions. Keep the existing visual language: modest Minecraft-scale tools, recognizable bottles, useful material contrast and restrained ornament. Do not replace the stations with high-poly display pieces that obscure their working surfaces.

### 7.2 Required authored motion

The following clip names are proposed, not claims about current assets. Use a consistent namespaced naming scheme and an asset manifest.

| Rig | Required states and transitions |
|---|---|
| Mortar and tools | Pestle approach/contact/press/grind/release; scraper approach/fold/sweep/return; bowl sealing/unsealing presentation; prepared cup placement and collection |
| Kettle apparatus | Lid open/close/seal, burner control, fitting change, paddle pickup/work/deep posture/return, spout open/close, receiver bottle seating and removal |
| Alembic | Clamp open/close, fitting selection, burner/coolant controls, diverter transitions, condenser pulse, receiver seating and take |
| Rack | Subtle placement, removal, reservation emphasis and carrier docking; static bottles stay stable until an accepted action moves them |
| Carried props | Bottle and dose-cup grip, align, tip, controlled flow, return and settle, driven by the existing transfer schedule |
| Recovery presentation | Install sealed work, show held/recoverable state and resume deliberately; never unpack or consume a payload as an animation side effect |

A rig may share reusable tool submodels; it does not require one separate Geo item for every ordinary bottle. Keep vanilla and modded `ItemStack` rendering for potion containers, ingredient pieces and outputs so custom models, colors, glint and metadata-driven appearances survive.

Use explicit grip, pivot, spout, bowl, liquid-plane, nozzle, receiver and tool-rest anchors. Define their coordinate convention once. The scene host, Gecko model, player arms, particle emitters and hit geometry must agree on those anchors. Validate all station facings and left-handed presentation; do not mirror the server’s canonical coordinates accidentally.

### 7.3 Preserve the procedural renderer

GeckoLib should animate the mechanisms; it should not replace the existing Kettle height field with a flat animated texture. Keep wakes, dose impacts, suspended fragments, reaction signatures and settling responsive to accepted work. Preserve `ToolMotion` weight and return behavior where it contributes to contact quality.

Evaluate the procedural surface once per appropriate update, and render it from cached presentation state. Repeated renders, Ponder previews and scene measurement must not advance it. Use deterministic reconstruction or a bounded reset when seeking a tutorial; never share a surface object between a real station and its demonstration.

Do not rewrite client presentation profiles into gameplay definitions. Their liquid tint, clarity, fragments, vapor and camera accents remain cosmetic. Fields accepted but currently unused, such as `sounds` and `station`, must not silently acquire server meaning. If this update implements them, document their new presentation-only interpretation and compatibility behavior.

### 7.4 First-person hands and render ownership

The existing `WorkshopArmRenderer` already supports classic/slim models, sleeves, translucency and a shoulder fade. Preserve skin/model correctness, left-handed presentation and the existing opacity configuration. Its Fabulous rendering accommodation is a regression target, not disposable code.

Make one system responsible for local first-person hands. A practical boundary is to retain the existing arm renderer, feed it the shared grip/transfer poses, and let GeckoLib animate the apparatus. playerAnimator must suppress its first-person contribution while this rig owns the arms. Diegesis must not add a second pair of hands or another carried bottle.

Check solid, cutout, translucent and emissive render passes, glass/liquid sorting, lighting, shadow behavior and Fabulous output. Never solve missing translucent hands by making all liquids opaque or rendering everything through walls. On resource reload, reacquire baked models and node references cleanly.

## 8. playerAnimator: the brewer in the world

Use playerAnimator’s public per-player animation-layer APIs and the pinned Forge format. Allocate a dedicated layer for Brewing for each player; do not install one global mutable animation player. Author upper-body animations compatible with vanilla walking and the player’s current skin model. Use the library’s actual body-part vocabulary, including its torso conventions, rather than copying GeckoLib bone names.

### 8.1 Required action coverage

| Accepted activity | Player presentation |
|---|---|
| Mortar pressing/grinding | Lean toward the actual bowl, one working hand and a plausible supporting hand where appropriate |
| Mortar folding/scraping | Short controlled scraper motion matching the tool’s target and transfer boundary |
| Kettle stirring | Hand aligned with the paddle grip; distinguish surface work and deep posture without moving the player’s feet |
| Burner/valve adjustment | Brief reach and turn toward the claimed control |
| Pouring a bottle/dose | Lift, align and tip in phase with the acknowledged transfer; return on refusal or cancellation |
| Filling/taking output | Reach to the real receiver position and return after accepted movement |
| Alembic controls | Clamp, fitting and fraction-diverter gestures tied to the particular accepted action |
| Rack/carrier handling | Short placement, group collection and packing gestures consistent with actual custody |
| Seal/unseal | Deliberate closure/opening followed by a neutral pose |

Do not create a generic endless “brewing” loop for everyone near a station. Each participant’s animation follows their own claimed part and accepted activity. A helper operating a burner should not appear to hold the original brewer’s paddle. Reclamation without an operator has machine motion only.

### 8.2 Timing, conflicts and cleanup

Use server-time-aligned start ticks and the existing snapshot/acknowledgment stream where possible. Predict only harmless local hand response, then reconcile accepted or refused work. Remote players should receive bounded action/pose state, not raw mouse samples every rendered frame. Interpolate targets; do not pretend client smoothness proves server acceptance.

Blend in and out, release contact immediately on invalidation, and reset on death, dimension change, disconnection, loss of tracking, station removal or the end of a lease. A late joiner receives the current pose without replaying an old pickup effect. A stale packet cannot reactivate work after a new view epoch begins.

Respect other animation layers. Do not clear every animation, disable vanilla combat globally or steal lower-body locomotion. Document Brewing’s priority and tested behavior with installed animation/combat mods. When another system legitimately owns the player, end or neutralize Brewing’s work through its normal rules and restore a safe pose.

No root-motion teleport, forced yaw lock outside the station interaction contract, movement-speed change or reach extension. Respect spectators and dead players. A remote-pose option may disable body animations while retaining truthful station tools and interaction cues. Keep left/right hand selection consistent with the local rig and actual held item.

## 9. Patchouli: a complete Brewer’s Notebook

### 9.1 Preserve the item and its useful functions

Retain `immersive_brewing:brewers_notebook`, its recipe, one-time grant flag and existing player data. Do not register a second guidebook or grant another copy merely because presentation changed.

Make Patchouli the Notebook’s normal reference and navigation experience. Migrate static explanations into finished book content. Retain or adapt the existing operational screens/components for live searches, favorites, history, labeling and practice; opening those from a polished Patchouli hub is acceptable when it preserves their real functionality. Flattening those functions into static text is not.

**Other-hand potion labeling has priority.** `BrewersNotebookItem` currently passes the opposite hand to `GuideHooks`; holding a potion there opens its label editor. Preserve that gesture, the targeted hand/stack validation and the existing server request. A generic Patchouli opener must not swallow it.

Use Patchouli’s public API with the existing item. For the selected generation, place the book definition under `data/immersive_brewing/patchouli_books/<book_id>/book.json`, use resource-pack content as appropriate, and place localized entries/categories/templates under `assets/immersive_brewing/patchouli_books/<book_id>/<locale>/`. Confirm the exact schema against the pinned version. Keep custom-component runtime fields transient and avoid serialized references to live Minecraft objects.

### 9.2 Required migration of all eleven current pages

| Existing page | Required integrated result |
|---|---|
| `START` | First-batch route, preparation-is-optional explanation, direct links to station lessons and the player’s current pinned guidance |
| `STATIONS` | Four station chapters, physical parts, recipe/placement references, accepted inputs, outputs and automation boundaries |
| `CONTROLS` | Current keybindings, keyboard-only walkthrough, effort/depth/batch controls, camera options and safe exit behavior |
| `QUALITY` | E/C/Q formula, grades, supported duration/drinking changes, protected effects, lineage, modifier and purification rules |
| `RECOVERY` | Seal, leave, untouched withdrawal, break/reinstall, full output, vetoed jobs, old versions and opaque payloads |
| `RECIPES` | Current server-backed catalog, servings, exact costs/remainders, route availability, contextual input and station selection |
| `REAGENTS` | Five material families, actual reagent/workshop profiles, prepared-kit identity, endpoint and overwork guidance |
| `COMPATIBILITY` | Server support report with supported, metadata-only, excluded and unsupported distinctions and current reasons |
| `FAVORITES` | Existing stable route keys, capacity handling, replacement flow, stale entries and availability revalidation |
| `JOURNAL` | Existing batch history, result explanation, inspect/select/repeat setup actions and preserved provenance |
| `PRACTICE` | Existing safe interactive practice plus clearly separate links to Ponder demonstrations |

Retain `PlayerGuide` migration behavior and bounded storage: 16 favorites, 32 history entries, current preferred servings, saved tab/search/filter, tutorial flags, pinned checklist and last-result explanation. Patchouli bookmarks are useful but do not replace server-owned recipe favorites. Map old tab preferences to the appropriate entry or operational workspace; do not discard them because the old enum no longer renders directly.

### 9.3 Book content requirements

Ship complete prose, diagrams/illustrations and links for:

- A first successful batch, including exact supplies resolved from current recipes and a path using raw reagents.
- Preparation and its five material families, with good endpoints and recognizable overwork examples.
- Direct route preview, optional planner, serving sizes, remaining-step brewing and revision-safe setup.
- Heat, useful agitation, depth posture, the nine reaction families, settling and bottling.
- Container-only finishing and why it is not another quality roll.
- Purification, heads/hearts/tails, coolant, reclamation and salt uses.
- The Rack, carrier, selected slot, named loadouts, labels and exact bottle identity.
- Cooperative parts, original brewer credit, attendance, sealing and interruptions.
- Vanilla brewing-stand modes, actual automation boundaries and optional mod support.
- A troubleshooting index that maps real refusal/recovery reasons to the next useful action.

Prefer concrete visual explanations: settled particles beside a useful bottom sweep; a clear receiver beside rejected fractions; a reserved Rack position beside an occupied one. Avoid full-page control tables as the only way to learn an action. Labels and callouts must remain readable at the supported minimum size.

### 9.4 Live data and navigation safety

Do not query the recipe graph or server from a Patchouli draw callback. Reuse `ServerCatalog`, its cached responses and scheduled requests. Preserve generation invalidation, search debounce, bounded work and paging. Public API `plans(...)` is a bounded legacy query, not a complete catalog.

Display catalog completeness honestly. `incomplete`, `budgetLimited` and `omittedAlternatives` all matter; a finished traversal that hit a limit is not exhaustive. A route omitted by search is not automatically unsupported. Contextual adapters require explicit current inputs and cannot be advertised as fully enumerable.

Favorite, journal and repeat actions must resolve the exact stable route again on the server, with current input identity, servings, tray, exclusions and adapter output. Preserve `GuideHooks.JournalAction` behavior for `INSPECT`, `SELECT_AT_STATION` and `REPEAT_SETUP`. Reading from anywhere may inspect; productive actions still require the appropriate validated station context. Do not search or stage from an unopened chest merely to make a book button work.

Live widgets should show the real count, quality/provenance, route state and reason text. UI item stacks are display copies, never input inventory. Support statuses remain `SUPPORTED`, `METADATA_ONLY`, `EXCLUDED` and `UNSUPPORTED`, with their distinct meanings. Offer relevant operator-report guidance without exposing another player’s private history.

Use public custom components/widgets for navigation requiring focus, narration or live content. Ensure tab order, disabled-state explanations, hover text and back navigation work. No hardcoded key names; resolve the current bindings. Reloading resources or server definitions must invalidate stale page data safely.

### 9.5 Reading while a batch exists

Provide an explicit **Seal and read** action that invokes the existing server seal command before opening substantial help. Also permit deliberate reading while others continue working, with a clear indication that the batch is still active. Neutralize this player’s tool input and release their own part claims before the screen transition.

Do not silently pause or seal everyone’s batch when one helper opens the Notebook. Do not automatically unseal or resume contact when they return. Revalidate station, job, generation and view epoch before restoring the work view.

Use Diegesis’s supported child-screen registration for legitimate drawers, planner/recipe-viewer screens and the appropriate book transitions. Do not assume that registering every screen as a child makes Ponder or an unrelated menu safe. Define and test transitions explicitly, including backing out repeatedly, changing dimension mid-book and losing the station while reading.

## 10. Ponder: demonstrations plus existing interactive practice

### 10.1 Integration and isolation

Use standalone Ponder, register one Brewing plugin through its public registration path, and provide scenes, component associations, tags, shared text and localization. Keep registration client-only and idempotent. Do not register a second copy each resource reload.

Author real structure-template `.nbt` schematics and scene timelines. For the pinned generation, schematic resources belong under `assets/immersive_brewing/ponder/`; confirm conventions from the actual API. A JSON file renamed `.nbt` is not a schematic.

Link scenes from station items, Notebook entries, paddles, kits, carrier and recovery items where relevant. `PonderUI.of(...)` opens a registered component’s demonstrations; do not pass arbitrary scene IDs to an API that expects component associations. Implement deliberate lesson navigation using the supported registration/UI contracts.

Ponder must use an isolated demonstration world and read-only presentation fixtures. It must never open a real Diegesis session, claim a real part lease, send `WorkshopIntentC2S`, withdraw an inventory stack, tick a real block entity job, record journal history or award completion events. Keep the existing interactive `PracticeBench` as a separate learning mode.

Define explicit execution contexts — real work, interactive practice and Ponder demonstration — with capabilities that prevent command emission outside real work. Share render descriptors and pure simulation helpers, not live session singletons. A player watching Ponder while a real batch exists must not become its synthetic operator.

### 10.2 Required lesson set

Use short, focused scenes with pause points, named parts, visible inputs and a clear result. Longer workflows may be chapters of one scene or several linked scenes. Every row requires finished content, not a placeholder title.

| Lesson | Required demonstration |
|---|---|
| First brew | Set up a Kettle, read the direct preview, commit the first bottle, fuel/dose/work/rest/fill, then identify the result |
| Choosing a route | Direct book pages versus searchable planner, missing supplies, servings and starting from an intermediate potion |
| Prepared reagents | Mortar-to-kit-to-dose workflow and the difference between extraction quality and brew control |
| Five preparation materials | Separate treatments/endpoints for crystalline, fibrous, soft, brittle and liquid profiles |
| Heat and settling | Thermal inertia, useful temperature, over-agitation and why resting matters |
| Nine reaction families | One readable example for every enum in section 6.2, including the generic family |
| Paddle posture | Surface versus bottom work, effort, keyboard equivalence and version-appropriate cues |
| Controlled transfers | Grab, align, tip, flow, stop, return and sequential fill; show why a refused transfer does not consume input |
| Container finishing | Fit the modifier, close and wait for the existing transformation without a second quality score |
| Purification | Charge economics, coolant, heads/hearts/tails, receiver, lineage limit and cap |
| Reclamation | Select the fitting, charge, autonomous processing and glass/salt outputs |
| Rack and carrier | Exact six-position storage, reservation ghosts, labels, packing/unpacking and selected-slot handling |
| Quality in practice | Raw versus prepared input, control contribution, metadata-only effects and protected effect behavior |
| Cooperative brewing | Two different controls used together, same-part contention, shared work and original brewer credit |
| Seal and recover | Leave/absence, deliberate seal, break, carry and reinstall the intact job sealed |
| Blocked output and veto | A full receiver or rejected result remains safe; resolve the cause without restarting rewards |
| Vanilla stand modes | Explain the actual `COEXIST`, `REPLACE_COVERED` and `DISABLED` behavior without changing configuration from a demo |
| Automation | Idle supplies, fuel, output extraction, Rack water filling and why the Kettle is not a generic fluid tank |
| Optional integrations | Conditionally available examples for supported potion mods and sibling-mod contributions, using current support data |
| Access and controls | Keyboard-only work, minimal cues, reduced motion, eye-level view and explicit return to real play |

A material or family lesson may reuse a schematic, but its motion, captions and failure explanation must match that material’s actual rules. Do not choose an ingredient illustration whose current profile belongs to another family. Generate or validate the fixture mapping from the real data.

### 10.3 Time, seeking and truthfulness

Tie scripted poses, liquids and animation to Ponder’s scene clock. Pause must pause them; rewind and seek must reconstruct the correct state; replay must start cleanly. Use deterministic seeds and bounded fixture resets. GeckoLib’s normal world-time loops and the real station’s game time are not the tutorial clock.

Show before/after consequences accurately. A stylized cutaway may explain a process, but it must not imply unsupported pouring into arbitrary tanks, more servings than the recipe yields or quality amplification prohibited by policy. Accelerate long waits visibly and describe them as shortened demonstrations.

Keep optional-mod lessons absent or clearly unavailable when their actual content is missing. No missing registry references, fabricated supported recipes or crashes from absent potion mods. Prefer current server support summaries for contextual links and local validated fixtures for isolated playback.

Keep narration/captions and non-color markers. Support replay, pause, reasonable camera motion and reduced visual intensity. Ponder is an explanation; the existing practice mode remains the place to try the actual controls without consuming materials.

## 11. Shared presentation, data and assets

### 11.1 One description of what the player sees

Build a bounded, immutable presentation description from existing snapshots: station kind/orientation, job and process version, revision, stage, part leases, tool poses, transfer phase, visible stack copies, reaction/material family, fluid appearance, progress cues and the current refusal/recovery reason.

World renderers, Diegesis scenes, GeckoLib controllers, first-person arms, playerAnimator, Patchouli widgets and Ponder fixtures should consume this shared vocabulary where practical. They must not independently infer contradictory stages from timers or invent their own ownership. Keep the description lean; do not duplicate the full ledger or repeatedly copy large NBT on every frame.

### 11.2 Resource layout and authored deliverables

Use the repository’s generation/validation conventions. Proposed resource families are:

| Resource | Location / treatment |
|---|---|
| Diegesis scenes | `assets/immersive_brewing/diegesis/scenes/`, one complete scene per station with reusable parts as supported |
| GeckoLib models and clips | Conventional `geo/` and `animations/` under the namespace; editable source files and export notes retained |
| playerAnimator clips | Loader-supported player-animation resource directory for the pinned version; validate naming and body-part format from upstream |
| Patchouli | Book definition and localized categories/entries/templates as described in section 9 |
| Ponder | Valid structure schematics, scene scripts, tags, associations and translated text |
| Existing workshop data | `data/<namespace>/immersive_brewing/workshop_profiles/`; remain server gameplay definitions |
| Existing presentation data | `assets/<namespace>/immersive_brewing/presentation/`; remain resource-pack cosmetics |
| Audio and text | Extend existing `sounds.json`, subtitle keys and all supported locale files |

The current locales are `en_us`, `es_es`, `pt_br`, `ru_ru` and `zh_cn`. Keep key coverage across them and provide complete new book/scene content with a documented English fallback where necessary. Human translation review must be identified separately from automated key validation.

Do not hardcode every supported potion or reagent in Java tutorial lists. Preserve current recipe/adaptor validation, exclusions, selectors, priority rules and definition generation. For optional content, gate resources using the appropriate loader/data conditions and validate all references when the mod is absent.

Malformed presentation resources should log a useful bounded warning and fall back to a safe generic appearance. They must not change yield, reach, permissions or quality, and must not make a legitimate batch unusable. Unknown future ledger data follows the stricter opaque-preservation rule rather than a cosmetic fallback.

### 11.3 Feedback and accessibility

Preserve `MINIMAL`, `GUIDED` and `DETAILED` presentation choices. Minimal mode still shows important refusals, lost ownership and recovery problems. Keep health, food and hotbar information available; avoid hiding survival information behind a cinematic overlay.

Retain all current settings: held versus toggled work, sensitivity, dead zone, visual smoothing, hand mirroring, labels, palettes, reduced motion, particles, animation intensity, optional shake, written cues, numeric readings, narration and sound volumes. Client settings never alter acceptance or scoring.

Use a small audio vocabulary: pestle contact, scraper texture, paddle movement, controlled pour, burner response, condenser drops, glass placement and a subdued completion cue. Subtitle meaningful sounds. Drive one-shot effects from deduplicated accepted events, not every render call. Do not replay a pickup sound on acknowledgment if it was already predicted, or play productive sounds for refused work.

Avoid color-only quality and fraction signals, mandatory two-key chords, fast flashing, compulsory camera shake and captions that disappear before they can be read. Preserve keyboard paths to every required action. Disabled controls must explain why, with enough contrast and narration to be useful.

## 12. Protocol, persistence and recovery

### 12.1 Extend the current protocol deliberately

The current workshop protocol already carries dimension/position, job identity, view epoch, action sequence, part, action, arguments, coordinates/flags and expected revision. It includes acknowledgments, focus messages, snapshots and accepted effect events. Reuse it before adding another network channel.

Preserve finite/bounded validation, action-rate budgets, reach and permission checks, current job/view matching, part ownership and stale-revision rejection. New scene IDs, animation IDs or NBT blobs sent by the client are untrusted. Prefer a small server-defined semantic enum rather than letting a client request arbitrary animation/effect resources for other players.

If wire layout or action meaning changes, bump the protocol deliberately and reject incompatible pairs clearly. The reviewed action enum is ordinal-encoded: never reorder it or insert a new member in the middle while claiming compatibility. A protocol increment is conditional on an actual wire change, not something required merely by adding dependencies.

The existing tracking snapshots are rate-limited, with immediate updates for appropriate discrete changes. Preserve that discipline. Send pose updates only to relevant tracking clients; do not broadcast every tool sample globally or serialize the ledger for each frame. Derive visual interpolation from authoritative ticks, revisions and transfer schedules.

Deduplicate transient events with a session/job/action identity suitable for reconnects and retries. A repeated acknowledgment can update current state without replaying a sound, consuming a bottle or awarding a result. Test out-of-order focus, release, transfer and scene-close messages. An old view epoch must never be revived by a delayed packet.

### 12.2 Keep save formats authoritative and bounded

Preserve the current `LedgerCodec` schema 3, legacy schema 2 support and process-version semantics. Presentation-only work normally needs no ledger bump. If new persistent data is necessary, introduce an explicit migration with fixtures, bounds and unknown-field handling; do not opportunistically rewrite all old jobs on scene open.

Respect existing payload bounds, including the process and ledger size limits and bounded stored stacks. Do not persist animation-controller objects, camera positions, live player references, client scene nodes or an expanding history of pointer samples.

Maintain the old `LEGACY_RESUME` route for saved 1.1 jobs. Modern scenes can explain and link to that route, but cannot reinterpret old screen-based process state as a fresh physical job. Retain the original completion and withdrawal rules for those jobs until they finish or recover.

On save/reload, preserve real process values, original inputs, remaining outputs, remainders, quality, lineage, version and finalized status. Reconstruct presentation from them. Running physical work resumes sealed; nothing gains progress because a world was closed or a client animation clock jumped forward.

### 12.3 Lifecycle cases that must remain safe

Cover station break and replacement; chunk unload/reload; server restart; player death/logout/dimension change; output or player inventory filling mid-transfer; a carrier changing while targeted; two players contesting a part; a book opening during work; resource and datapack reloads; and a recovery item installed after its recipe or optional mod changes.

A valid but temporarily unsupported job should explain the cause and preserve materials through the existing recovery mechanism. Never discard unknown data, substitute a generic potion, restart a batch from its visible color or quietly clear a held result. Keep newer metadata intact on downgrade, following the existing preservation policy.

## 13. Compatibility and performance

### 13.1 Existing behavior is part of the contract

| Integration / setting | Required preservation and validation |
|---|---|
| JEI | Four existing categories: brewing, preparation, purification and reclamation; correct fuel/servings/quality notes and validated Kettle transfer; hover and recipe keys must work from supported Diegesis child screens |
| Jade | Current station state, contents, fuel, controller/participation and recovery reason; no stale “working” state after sealing |
| Immersive Smithing | Existing iron-paddle recipe substitution and quality-dependent wear; no automatic brew-quality bonus; carrier/recovery items remain protected from melting |
| Immersive Tanning | Binding Leather or accepted leather produces the strapped carrier appearance without changing capacity or brewing rewards |
| Immersive Enchanting | Existing paddle enchantment rules, including Unbreaking/Mending; no new effect conversion hidden in the animation layer |
| Immersive Jewelry | Existing coexistence and composed drinking-speed/effect behavior; no duplicate drink animation or overwritten attribute calculation |
| Apothecary | Conditional plans/profiles/policies and live recipe/config validation; changed ingredients remain truthfully represented |
| Potions, Potions And More Potions | Conditional plans/profiles/policies; preserve the live registry’s precedence in conflicting recipe cases |
| PotionsMaster | Mundane-based ore-sight routes, calcinated-powder preparation and applicable quality policies |
| RPG Potions | Declared input constraints, native Smoke behavior and accurate packaging/version identification |
| Other potion mods | Use existing adapters/API; metadata-only support stays metadata-only unless a valid quality handler opts in |

The baseline reports JEI 15.20.0.135 and Jade 11.13, sibling-mod testing at 1.1.0, and fixtures for Apothecary 1.5.2, More Potions 1.0.4, PotionsMaster 0.6.0 and RPG Potions’ 1.2.0 distribution. These are recorded test targets, not a promise that every newer release works. Verify the actual jars; RPG Potions’ published file and internal version metadata differ in the existing fixture setup.

Preserve notable registry realities in both Notebook and Ponder: an ingredient conflict may make one authored route unsupported; a changed configuration may leave a contextual live route available; an omitted search alternative is not a failed recipe. Do not force the authored recipe to win merely to match an illustration.

### 13.2 Brewing modes and automation

Keep `COEXIST` as the current default: brewing stands still work, with current quality/lineage behavior. `REPLACE_COVERED` intercepts only the transformations covered under the configured rules, including the existing mixed-covered/uncovered exception and modifier option. `DISABLED` prevents new productive jobs while preserving existing resume/recovery paths and stopping stand interception.

Do not make every instructional example appear usable when the server mode forbids it. Reference and safe demonstrations may remain readable, while productive actions show the real restriction. Changing a book page must never change server configuration.

Preserve idle insertion from the appropriate faces, fuel insertion, extraction of finished unreserved output, simulated capability purity and comparator behavior. The Rack can fill empty bottles from water at the existing 250 mB per bottle; the Kettle stores no generic water tank. Alembic coolant follows its own existing storage/capability rules. Do not generalize a cosmetic liquid stream into new pipe access to reserved potion contents.

Reclamation remains autonomous; other production does not become an unattended factory because Diegesis keeps a scene state alive. Neither a Ponder viewer nor an animation layer counts as a real participating brewer.

### 13.3 Rendering and scaling budgets

Record baseline and integrated frame time, server tick cost, allocations and packet volume on the same machine and scene. Evaluate zero, one, eight and 32 active Kettles, mixed stations, multiple observers and a dense storage Rack arrangement. Keep the existing large-station GameTest/performance fixtures and add the new render paths to them.

Preserve distance and focus-based detail reduction. The current distant unfocused Kettle path already reduces liquid updates/detail; do not bypass it because a Geo controller exists. Cull invisible apparatus, cap fragments/particles, cache models and avoid parsing resources or querying recipes in render loops. Essential state remains readable at reduced detail.

Separate station body motion from expensive liquid effects and player poses so each can reduce detail independently. Avoid a controller for every static bottle, per-frame NBT serialization, geometry rebuilds for unchanged inventories and all-player broadcast packets. One nearby viewer must not force maximum-detail rendering on every station in a chunk.

Report measurements with machine, settings, mod list and scenario. Investigate sustained regressions against the recorded baseline; do not invent a universal FPS guarantee or claim performance from a screenshot.

## 14. Validation plan

### 14.1 Meaningful automated coverage

Extend the repository’s existing test suites instead of writing tests that merely assert a new class exists. Concentrate new tests on the authority boundary, migrations, deterministic presentation and real regressions:

- Both hosts translate equivalent input into the same bounded intents; rotated/mirrored views preserve canonical tool geometry.
- No work arises from opening, rendering, measuring, hovering, reading, tutorial playback or resource reload.
- Duplicate/out-of-order/old-epoch packets cannot consume inputs, take another player’s part or repeat finalized rewards.
- Two players use different parts successfully; two claims to one part resolve correctly; one helper leaving does not cancel another’s valid work.
- Route preview changes before first pour reject safely; contextual routes re-resolve; catalog completeness flags remain truthful.
- Carry, pour, dose and fill transitions preserve exact counts/NBT through refusal, full destinations, stop, disconnect and recovery.
- Process version 1, process version 2, legacy jobs, current ledgers and unknown future payloads retain their correct behavior.
- Result vetoes hold materials; completion events fire once; bottling is delivery only; purification limits survive rebrewing and recovery.
- Ponder pause/seek/replay and interactive practice cannot reach a productive server path or change real player data.
- Notebook grant/preferences/favorites/history survive migration; label editing still targets the correct opposite-hand potion.
- Resource fallbacks remain usable; missing optional mods do not leave broken scene/item references.

Use the existing `WorkshopProtocolGameTests`, `WorkshopRegressionGameTests`, `CloseUpWorkshopGameTests`, `ContentionGameTests`, `LifecycleGameTests`, `ReplayGameTests`, `NotebookGameTests`, `LabelGameTests`, `CarrierGameTests`, `AutomationGameTests` and migration/quality suites as the starting map. Extend or consolidate them according to the actual implementation.

### 14.2 Real client and server matrix

| Area | Required scenarios |
|---|---|
| Loading | Production client; integrated server; dedicated server; minimal valid server dependencies; missing/incompatible required dependency diagnostics |
| Dependency coexistence | Ponder/Flywheel without Create and with a compatible Create installation; animation libraries with supported modpack combinations |
| Four stations | Empty, ready, active, sealed, complete, full output, recovery, invalid/stale setup and all orientations |
| Workstation cooperation | Two real clients using different parts, contending for one part, switching stations, leaving and reconnecting |
| Network conditions | Local latency and injected 100/200 ms RTT with documented jitter/loss; stable and degraded server tick rates |
| Camera/input | Close-up, instant, eye-level, inspect, keyboard-only, remapped keys, toggle controls, left-handed view, focus loss and rapid exit/reopen |
| Rendering | Classic/slim skins, sleeves on/off, both hands, Fast/Fancy/Fabulous, low/high particle settings, reduced motion, supported shader/renderer combinations |
| Screen transitions | Station → drawer/planner/JEI/Notebook/Ponder → return; helper still working; station removed while another screen is open |
| Persistence | Restart/reload mid-stage, break/reinstall, legacy save, removed optional recipe, newer unknown payload |
| Data and text | F3+T, server datapack reload, malformed presentation profile, all five locales, GUI scales 1–4 and existing small-window fixtures |
| Dense scenes | Multiple station kinds, 32 Kettles, remote observers, no viewers, chunk tracking changes and scene culling |

Scripted screenshots and a simulated observer camera do not replace two real connected clients. Review moving footage of arms, tool contact, transfers, liquid response and camera transitions; a correct still frame can hide doubled hands or a discontinuous pour. Listen to overlapping stations for duplicated or excessively loud sounds.

### 14.3 Existing commands and evidence discipline

Use the repository’s documented Java 17 build environment and actual scripts. A representative sequence is:

```bash
./gradlew test
./gradlew runGameTestServer
./gradlew build
python3 tools/generate_data.py --check
python3 tools/generate_textures.py --check
python3 tools/generate_textures.py --project-icon --check
python3 tools/generate_sounds.py --check
python3 tools/check_release.py
python3 tools/check_release.py --fixtures
```

Then run the applicable compatibility and client matrices, using provisioned optional-mod fixtures and the current script documentation:

```bash
python3 tools/run_compat_matrix.py
tools/run_smoke_matrix.sh default keyboard accessible colorblind gui1 gui2 gui3 gui4
tools/run_smoke_matrix.sh visual
tools/run_smoke_matrix.sh journey
SMOKE_GRADLE_ARGS=-PwithPotionMods tools/run_smoke_matrix.sh default
```

Run the release jar check with the actual produced jar path. The compatibility matrix uses local fixture jars and may update fixture configuration temporarily; retain its restoration guarantees. Do not redistribute those jars or claim an unavailable matrix passed. Add checks for the new asset families, book links, Ponder schematics, scene references and client/server class isolation.

The baseline commit reports 57 JUnit tests and 177 GameTests; an existing testing-document heading reports 176. Resolve that count from the current test run and update the documentation. Counts and old “passed” reports are not substitutes for new results.

The earlier overhaul also records pending human validation: genuine first-use testing, a two-client network run, native-language review and moving visual/audio review. Carry those forward honestly. Where the project retains its 80% first-brew/comprehension and repeat-setup interaction-reduction targets, measure them with the stated baseline and participant method. A coding agent without the required humans or GPU environment should complete the implementation and runnable fixtures, then mark those specific checks pending with exact reproduction instructions. Never manufacture playtest outcomes.

## 15. Implementation order and completion checkpoints

### Phase 1 — baseline and library foundation

Record checkout, dependency graph, current tests and unresolved baseline failures. Add pinned dependencies, correct side declarations and isolated client entry points. Create the host boundary and the shared presentation description. Update the architectural decision and preserve attribution. Demonstrate clean client and dedicated-server loading before layering in content.

**Checkpoint:** the unchanged domain runs with the libraries installed; no duplicate camera, process tick or inventory owner exists.

### Phase 2 — one complete vertical slice

Integrate the Mortar end to end: real Diegesis opening, all required controls, server validation, material presentation, Gecko apparatus, local arms, remote player pose, Notebook help and one deterministic Ponder lesson. Validate preparation, refusal, two-client contention, seal/recovery and keyboard access. Use this to prove the adapter boundary, not as the final scope.

**Checkpoint:** a prepared kit has identical entitlement and metadata before/after host migration, and demonstrations cannot produce one in real inventory.

### Phase 3 — full Kettle and transfer coverage

Integrate direct preview setup, planner, route pages, carry acknowledgments, all reaction families, heat/depth/rest, container finishing and bottling. Complete every accepted/refused transfer path, chemical-completion boundary and process-version behavior. Preserve procedural liquids and exact potion rendering.

**Checkpoint:** complete a multi-step, multi-serving batch with two cooperating clients, seal/recover it midway and deliver the same finalized results without duplicate rewards.

### Phase 4 — Alembic, Rack and carrier

Integrate both Alembic modes, autonomous reclamation, coolant and fractions. Complete Rack and carrier interactions, reservation ghosts, labels, group actions, automation and exact stack identity. Validate recovery at each irreversible boundary.

**Checkpoint:** all four stations function under both default and accessible host paths with no placeholder interactions.

### Phase 5 — complete Notebook, lessons and animation set

Finish all eleven Notebook functions, the entire lesson matrix, every material/reaction variant, all player-action poses and localized feedback. Implement context-safe navigation and resource reload behavior. Complete optional-content conditions and current support reporting.

**Checkpoint:** a new player can learn and perform every supported workflow in game; an experienced player can use favorites, repeat setup, labels and direct controls efficiently.

### Phase 6 — migration, pack validation and release

Run the relevant automated, client, dedicated-server, latency, rendering, performance and compatibility matrices. Inspect final jars for assets, metadata, licenses and accidental test/fixture content. Update README, changelog, config documentation, architecture, datapack/API notes and installation requirements with actual behavior and limitations.

**Checkpoint:** publishable implementation and evidence are complete. Stop only for concrete external blockers, identifying the affected checks; do not deliver “integration scaffolding” as full integration.

## 16. Definition of done and coding-agent return package

- [ ] All five libraries are used meaningfully in the default release, with correct dependencies and no unnecessary Create requirement.
- [ ] Diegesis hosts all four cinematic station experiences through public APIs; native accessible camera modes share the same domain.
- [ ] Every current workshop action is accounted for, with rebindable keyboard access and no duplicate input route.
- [ ] GeckoLib assets and controller logic are finished, including grips, contacts, transfers, machine controls and resource reloads.
- [ ] playerAnimator covers every operator action, multiple participants and reliable interruption cleanup without duplicate first-person hands.
- [ ] Brewing’s liquid/material renderer, all five preparation materials and all nine reaction families remain legible and correct.
- [ ] The Patchouli Notebook preserves its item, grant, labeling gesture, all eleven existing functions and server-backed data.
- [ ] Ponder scenes are complete, localized, seekable and isolated; interactive practice remains available and nonproductive.
- [ ] Exact item identity, serving economy, quality/provenance, result vetoes and once-only rewards survive all transitions.
- [ ] Part leases, attendance, autonomous reclamation, current modes and automation retain their existing contracts.
- [ ] Current/legacy/process-version saves and opaque future payloads remain recoverable without destructive migration.
- [ ] Required automated and available real-client checks pass; unperformed human/external checks are explicitly listed.
- [ ] Assets, source files, licenses, release metadata, configuration and user documentation ship together without placeholders.

Return a concise implementation summary, changed subsystem map, dependency/version table, migration notes, measured validation results, screenshot/video locations, performance comparisons and any specific remaining blockers. Include a coverage table tying each section of this handoff to code, resources and evidence. Report the final checkout and produced artifact; do not claim completion from a successful compile alone.

## 17. Primary references and review boundaries

Use the reviewed commit for reproducibility and compare against the actual implementation checkout. Upstream sources establish API behavior; the detailed integration architecture in this document is a proposed implementation contract, not a claim that Brewing already uses these libraries.

### Brewing sources

- [Reviewed repository snapshot](https://github.com/otectus/ImmersiveBrewing/tree/4bd550a81e5e57ac21ca0a51f22aa49c4c5b2fe9)
- [README and current gameplay contract](https://github.com/otectus/ImmersiveBrewing/blob/4bd550a81e5e57ac21ca0a51f22aa49c4c5b2fe9/README.md)
- [Architecture, including ADR-5 and ADR-6](https://github.com/otectus/ImmersiveBrewing/blob/4bd550a81e5e57ac21ca0a51f22aa49c4c5b2fe9/docs/ARCHITECTURE.md)
- [Public API, catalog and result events](https://github.com/otectus/ImmersiveBrewing/blob/4bd550a81e5e57ac21ca0a51f22aa49c4c5b2fe9/docs/API.md)
- [Datapacks, workshop profiles and client presentation profiles](https://github.com/otectus/ImmersiveBrewing/blob/4bd550a81e5e57ac21ca0a51f22aa49c4c5b2fe9/docs/DATAPACKS.md)
- [Configuration](https://github.com/otectus/ImmersiveBrewing/blob/4bd550a81e5e57ac21ca0a51f22aa49c4c5b2fe9/docs/CONFIGURATION.md)
- [Testing and limitations](https://github.com/otectus/ImmersiveBrewing/blob/4bd550a81e5e57ac21ca0a51f22aa49c4c5b2fe9/docs/TESTING.md)

### Upstream libraries

- [Diegesis Forge 1.20.1 beta.10 release](https://www.curseforge.com/minecraft/mc-mods/diegesis/files/9624632)
- [Diegesis public API source at the reviewed upstream snapshot](https://github.com/Pocky-l/diegesis/tree/727c177c27b2963925c667f49e6a1d8b5debc582/common/src/main/java/com/pockyl/diegesis/api)
- [Patchouli source for 1.20.1-85](https://github.com/VazkiiMods/Patchouli/tree/release-1.20.1-85)
- [Patchouli documentation](https://vazkiimods.github.io/Patchouli/)
- [Ponder source snapshot reviewed for API behavior](https://github.com/Creators-of-Create/Ponder/tree/09e008a1406737d2a13beb7d36503a7e6d80258d)
- [Ponder 1.0.91 artifacts](https://maven.createmod.net/net/createmod/ponder/Ponder-Forge-1.20.1/1.0.91/)
- [Official Forge 1.20.1 Ponder/Flywheel dependency example](https://wiki.createmod.net/developers/depend-on-create/forge-1.20.1)
- [GeckoLib Forge 1.20.1 4.8.4 release](https://www.curseforge.com/minecraft/mc-mods/geckolib/files/8285794)
- [GeckoLib official documentation](https://github.com/bernie-g/geckolib/wiki)
- [playerAnimator source snapshot reviewed for 1.20 API behavior](https://github.com/KosmX/minecraftPlayerAnimator/tree/a17ecb85e7978e63286697bc0f5ff8a7348ef055)
- [playerAnimator Forge release file](https://www.curseforge.com/minecraft/mc-mods/playeranimator/files/4587214)

Verify version-specific method signatures against the resolved artifacts. Development source snapshots can differ from published jars; do not copy newer GeckoLib/Ponder APIs into this Forge 1.20.1 implementation. Broader platform ports and unrelated recipe/balance expansion are outside this integration assignment.
