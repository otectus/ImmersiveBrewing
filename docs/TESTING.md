# Testing

This file separates the **current development commands and pending gates** (the hands-on workshop and its close-up
camera, 1.2.0, and the 1.3.0 presentation libraries) from historical results. The 1.3.0 libraries' results and pending
checks are in [`docs/reports/1.3.0-presentation-libraries.md`](reports/1.3.0-presentation-libraries.md). The close-up workshop's feature map, exact results and limits are in
[`docs/reports/1.2.0-close-up-workshop.md`](reports/1.2.0-close-up-workshop.md); the earlier hands-on work is in
[`docs/reports/1.2.0-hands-on-overhaul.md`](reports/1.2.0-hands-on-overhaul.md) and the 1.1.0 report remains for its own
revision. A historical pass does not establish that the current tree passed after later fixes. Logs from `gradlew-quiet.sh` are written to
`/tmp/gradle-ImmersiveBrewing-<task>-<timestamp>.log`; durable current matrix output uses the paths under
[Artifacts](#artifacts).

## Commands

```sh
Q=/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh
P=/home/otectus/Projects/ImmersiveBrewing
$Q $P test                                   # JUnit: pure simulations and quality maths
$Q $P runGameTestServer                      # core GameTests; no optional local jars required
$Q $P clean build runGameTestServer          # clean core CI path
python3 tools/run_compat_matrix.py            # serial provisioned matrix; verifies recorded fixture hashes
python3 tools/run_compat_matrix.py core apothecary_config  # selected cases
tools/run_smoke_matrix.sh default keyboard accessible colorblind gui1 gui2 gui3 gui4
tools/run_smoke_matrix.sh visual             # five locales at 320x240; status states, countdowns, lessons and localized carrier labels
tools/run_smoke_matrix.sh journey            # real mouse/keyboard journeys only, uncut footage in run/footage (needs ffmpeg)
tools/run_smoke_matrix.sh nativehost         # the default walkthrough with cinematicHost = NATIVE
tools/run_smoke_matrix.sh edges              # only the presentation host's edges (about a minute)
SMOKE_GRADLE_ARGS="-PnoPonder -PnoPlayerAnimator" tools/run_smoke_matrix.sh default  # without the optional client libraries
SMOKE_GRADLE_ARGS=-PnoDiegesis tools/run_smoke_matrix.sh default   # without Diegesis: the native host presents every view
SMOKE_GRADLE_ARGS=-PwithPotionMods tools/run_smoke_matrix.sh default        # the client with the four potion mods
$Q $P build                                  # JUnit + mod jar (build/libs)
python3 -I /home/otectus/Projects/.mcmod-tools/check_mod.py $P
python3 tools/generate_data.py --check
python3 tools/generate_textures.py --check && python3 tools/generate_textures.py --project-icon --check
python3 tools/generate_sounds.py --check       # every shipped sound is the recorded file and its source still synthesizes what was encoded
                                              # (art/brewing_audio.lock.json; never re-encodes: Vorbis bytes differ between ffmpeg builds)
python3 tools/generate_rigs.py --check        # GeckoLib rigs, clips, rig textures and body clips against art/brewing_{rigs,poses}.py
python3 tools/generate_book.py --check        # the Patchouli book and its lang keys against tools/notebook/; links, captions, placeholders
python3 tools/generate_ponder.py --check      # the Ponder structures, read back and compared
python3 tools/check_release.py                # source-locale key/placeholder parity; rejects CJK in non-Chinese locales
python3 tools/check_release.py --fixtures     # separately provisioned optional-jar checksums
python3 tools/check_release.py --jar build/libs/immersive-brewing-1.3.2.jar   # with --release: clean provenance, release notes
# The dependency contract (docs/RELEASING.md)
$Q $P verifyDependencyGraph                   # one Diegesis per class path: beta.15 to compile, the selected fixture at run time (none with -PnoDiegesis)
$Q $P testDependencyContract                  # the checker's own regression and mutation tests (python3 -m unittest discover -s tools/tests)
$Q $P runGameTestServer -PdiegesisRuntime=1.0.0-beta.16 -PgameTestDirectory=$P/run-gametest/diegesis/1.0.0-beta.16
$Q $P runGameTestServer -PnoDiegesis -PgameTestDirectory=$P/run-gametest/diegesis/none   # Diegesis is optional: its GameTests are not registered
python3 tools/dependency_contract.py audit --jar build/libs/immersive-brewing-1.3.2.jar
python3 tools/dependency_contract.py fixtures --fetch       # every downloadable fixture is exactly the recorded file
python3 tools/dependency_contract.py range '[1.0.0-beta.15,1.0.0-beta.19.4]' 1.0.0-beta.19.4 1.0.0-beta.20
python3 tools/check_linkage.py --jar build/libs/immersive-brewing-1.3.2.jar --fixtures supported negative
python3 tools/run_dependency_matrix.py --list                # every runtime case; --accept-eula for dedicated servers
python3 tools/run_dependency_matrix.py --accept-eula server-1.0.0-beta.19.4 client-1.0.0-beta.19.4
python3 tools/dependency_canary.py                         # unseen upstream Diegesis files (exit 3), discovery failure (exit 2)
```

`tools/run_compat_matrix.py` reads already provisioned jars from `libs/`, or copies them from
`IB_COMPAT_FIXTURES_DIR`; it never downloads or redistributes them. It runs cases serially and restores the changed
Apothecary configuration byte-for-byte even after failure.

## Arm and station rendering refinement (2026-11-14)

This pass replaces task-dependent, stretched/half-size arms with separately baked vanilla classic/slim geometry.
The default hand opacity is 0.45 with a shoulder fade and lighter sleeves. Glass, liquid and arms now use the
item/entity transparency target, fixing the missing apparatus translucency observed in Fabulous mode. Mortar
particles follow the work contact, grinding tracks cannot carry into another station/job/dimension, and reclamation
uses restrained sieve/waste flakes. Alembic animation freezes with inactive batches and respects motion intensity;
missing-supply ghosts also respect reduced motion. Existing pixel-art textures and model materials were inspected
and retained. This is a presentation change; server process rules are unchanged.

`WorkshopArmChecks` measures actual renderer vertices for both vanilla skin models, both hands and sleeve on/off:
24 checks cover dimensions, partial alpha, rigid transforms and wrist/grip alignment. The full walkthrough captures
normal, mirrored, tools-only and Fabulous views. `arms_eye` repeats the affected Mortar/Kettle portion with keyboard
input at eye level, ending after the render-mode comparison; it does not claim the full brewing/purification journey.

| Command | Observed result | Log or artifact |
| --- | --- | --- |
| `/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh /home/otectus/Projects/ImmersiveBrewing build compileSmokeTestJava` | PASS; 57 JUnit tests, no failures/errors/skips | `/tmp/gradle-ImmersiveBrewing-build-20261114-191832.log` |
| `SMOKE_WINDOW=1920x1080 bash tools/run_smoke_matrix.sh default` | PASS; 167 boolean assertions, including all 24 arm checks | `/tmp/gradle-ImmersiveBrewing-runClient-20261114-191920.log`; `run/smoketest-matrix/default.json` |
| `SMOKE_WINDOW=1280x960 SMOKE_GRADLE_ARGS=-PguiScale=4 bash tools/run_smoke_matrix.sh arms_eye` | PASS; 76 assertions; eye-level keyboard input at 320×240 GUI, both graphics modes | `/tmp/gradle-ImmersiveBrewing-runClient-20261114-192337.log`; `run/smoketest-matrix/arms_eye.json` |
| `SMOKE_WINDOW=1920x1080 bash tools/run_smoke_matrix.sh accessible` | PASS; 167 assertions; high contrast, numeric cues, reduced motion/input and both graphics modes | `/tmp/gradle-ImmersiveBrewing-runClient-20261114-192457.log`; `run/smoketest-matrix/accessible.json` |
| `python3 tools/generate_textures.py --check` | PASS; 71/71 | Existing generated textures unchanged |
| `python3 tools/generate_data.py --check` | PASS; 543/543 | Existing generated models/data unchanged |
| `python3 -I /home/otectus/Projects/.mcmod-tools/check_mod.py /home/otectus/Projects/ImmersiveBrewing` | PASS; 0 errors/warnings; existing strapped-carrier override-model note | Source/content check |
| `python3 tools/check_release.py --jar build/libs/immersive-brewing-1.2.0.jar` | PASS; 1,281 keys per maintained locale, matching placeholders; no test or bundled third-party code | `build/libs/immersive-brewing-1.2.0.jar` |

Native captures reviewed include `run/screenshots/smoketest_1920x1080_kettle_stirring.png`,
`smoketest_1920x1080_kettle_left_hand.png`, `smoketest_1920x1080_kettle_translucent_arm_fabulous.png`,
`smoketest_1920x1080_mortar_working.png` and `smoketest_1920x1080_alembic_reclaiming_detail.png` in the same directory.
The minimum-GUI eye-level capture is `run/screenshots/smoketest_arms_eye_1280x960_gui4_kettle_translucent_arm_fabulous.png`;
reduced-motion captures use the `smoketest_accessible_1920x1080_` prefix. `git diff --check` and
`bash -n tools/run_smoke_matrix.sh` also pass. The rendered player uses a slim skin; classic geometry is covered by the baked-vertex checks. Shader packs, alternate
renderers and a second real player's body/arm are not validated here. GameTests were not rerun for these client-only
changes. Earlier visual captures and pass counts remain historical.

Jar SHA-256: `21a7f550b009c7338961988a556dfdf87cf8f0e968e3a8c25107433454c45912`.

## Suites

### JUnit (80 tests declared in the current source, `src/test`)

| Class | Covers |
| --- | --- |
| `StationSceneOptionsTest` | (1.3.0) Brewing's overlay on every authored station scene: the fitted working and inspect shots, flight time clamped to the library's range, HUD, chat and screen overlays kept, clear view, neighbours, every library inventory, placing, feedback, idle drawing and put-away forced off whatever the file says, extra glances kept, notes stripped; (1.3.2) a cut keeps the glance's time, a narrow window keeps the shot's width, and a scene already shown is moved to the wanted shot only when both look the same way and it is at least as wide |
| `PoseRulesTest` | (1.3.0) Body pose choice: a held part's clip from the lease (a helper on the burner gets the burner pose, never the brewer's paddle), nobody without a claimed part is posed by holding, one-shots from accepted effects (a completion is not a gesture), every authored clip reachable by some rule |
| `ProtocolSevenCodecTest` | (1.3.0) Station effects round-trip with an actor and say none without one; the host preference packet round-trips and an unknown value decodes as native |
| `PresentationResourcesTest` | (1.3.0) Every rig names the bones and clips the code samples, every body clip and its reduced twin exist, every lesson has a Ponder scene, structure, captions and a Notebook entry in every locale, the station scenes exist; each library is imported only from its own packages, optional libraries never from common code, and common code never imports client code (client-bound packets, client mixins and the mod constructor excepted) |
| `CloseUpWorkshopTest` | The close-up camera's fit: every framed part in the picture at every facing and window aspect, the camera on the player's side above the apparatus, a narrow window widening the field of view instead of cropping or backing off, the inspect shot closer than the working shot, the camera basis matching Minecraft's look convention; every part picked through its centre at every facing; no overlapping parts except the tray and cups that are never shown together; the liquid below the lowered near rim; posture counting only credited movement; sweeping the bottom clearing sediment only under version 2 rules, and a version 1 batch keeping its version and rules; neighbour-station offsets |
| `WorkshopProcessTest` | The hands-on domain: every reaction family completes with competent tending and also without any stirring (stirring is never mandatory); 10 Hz and 20 Hz tool samples earn the same; stationary, teleporting and in-air tools earn nothing; bursts are capped; no farming after the treatment; save/load round trip; Mortar endpoint and overwork, four units sharing the work, every effort reaching the same ceiling; Alembic routing and an idle still |
| `StationVisualCacheTest` | Bounded client visual cache |
| `QualityMathTest` | Grade bands, component scores, the quality formula, the duration multiplier (exact at 50), drinking time, purification |
| `KettleSimulationTest` | (1.1 simulation, kept for migrated batches) Determinism, seal and resume, competent play reaching Masterwork on every signature, every generated schedule playable, idle and poor play scoring lower, bounded state under arbitrary input, tier durations, addition windows and disturbances following the contract, assistance limits, automatic additions scoring nothing |
| `PreparationSimulationTest` | (1.1 simulation) Competent, poor and idle preparation, determinism with seal and resume, capped motion, parameter encoding |
| `DistillationSimulationTest` | (1.1 simulation) Competent routing scores high and finishes in time; sloppy and idle score lower |
| `GuidedPracticeTest` | (1.1 lessons; the 1.2 Notebook lessons run in the working view) Staged heat/circulation/addition/recovery practice parameters, progression and non-productive result contract |

### GameTests (203 tests declared in the current source, `src/gameTest`)

181 of them run in every game; the 22 that name Diegesis types (`LibraryIntegrationGameTests`, `DiegesisAdmissionGameTests`,
`DiegesisSessionGameTests`) are registered only when Diegesis is loaded (`DiegesisGameTests`), since it is optional.
They run in a fresh flat world (`prepareGameTestWorld` in `build.gradle`). Until 1.3.1 Forge's GameTest server built its
default world, an ordinary overworld with a random seed, around the test cells; in a new directory (CI, every matrix case)
gravel could fall into a running test, stand between a player and a station and fail it with "obstructed", more often under
load (1.3.2 report). Hands-on stations are driven by the reference tenders in `src/testShared` (`KettleTender`, `MortarTender`,
`AlembicTender`), which act only through `WorkshopHand`, the same intent envelope a client sends.

| Class | Tests | Covers (spec) |
| --- | --- | --- |
| `DiegesisAdmissionGameTests` | 12 | (1.3.1) Through the library's real server open path (its documented test seam, without a network channel): all four stations open on a ticket and never without one; a claim that cancels, or one that denies block use, issued after the ticket ends the view, spends the ticket, releases the carry lease and changes nothing, and nothing can be replayed or worked after it; the library's own check comes after Brewing's (two hook calls) and a refusal there keeps a view Brewing allowed; used, expired and earlier-view tickets; intents from an earlier view or another dimension; a resumed view (FOCUS) asks permission again; neighbour switching honours both kinds of refusal; walking out of reach and breaking the station end the library session with the view; no station's library logic changes anything; the Rack's pack and unpack through its view stay exact while the library presents it, and a full position refuses a second bottle; a logout (the server's own event) ends the view, the library session and an unused ticket, and the same player reconnecting starts clean |
| `DiegesisSessionGameTests` | 5 | (1.3.2) What an open library session can do: the library ending it ends the view it presents; a view handed to the native host outlives its session with its epoch, the bottle in hand and the batch; nothing a client can send through the library (item clicks on the station, the inventory and outputs, a spill, controls, buttons, pours, custom actions, shared effects) changes the kettle or the inventory; a mod that watches the station hears it open and close, is never asked and opens nothing; a watcher that throws does no harm |
| `DependencyInventoryGameTests` | 1 | (1.3.1) Writes the mods the server really loaded (`-Dimmersive_brewing.inventoryOut`) and fails unless the Diegesis the loader chose is the one the run selected, or (`-PnoDiegesis`) unless none was loaded |
| `LibraryIntegrationGameTests` | 5 | (1.3.0) The Diegesis stations are registered, shared and empty; the library admits exactly one ticketed session (no other player, position or replay); tickets expire; the library's logic never mutates work or ticks a job; every authored scene parses through the library's codec with Brewing's invariants |
| `HostBoundaryGameTests` | 3 | (1.3.2) With or without Diegesis: the host preference defaults to native and is kept only by a server that has the library (until logout); a view opens and closes whichever host its client asks for, and the boundary's own entry points never end it; protocol 7 and effect actors (the acting player, none for the station's own tick) |
| `PotionPathGameTests` | 13 | Every quality application path, once: drinking (untagged potions unchanged), use time, instant effects, bundles, idempotence, custom effects, splash attenuation and instant damage, lingering clouds, tipped-arrow crafting, arrow impact, dispensers; each of the five mixins has a test here or in replacement mode (12) |
| `KettleGameTests` | 5 | Three-serving Swiftness by hand with exact reagent and fuel accounting, prepared kits, seal and reopen with the state unchanged, withdrawing an untouched batch, a dose making the batch irreversible |
| `LifecycleGameTests` | 14 | A running ledger reloads sealed; a reservation that never started reloads released; an untouched batch reloads sealed and can be withdrawn; break while running drops one Recovery Batch that installs once and finishes; a completion issues once; disconnect, death, walking away and dimension change seal after the grace with progress kept; a helper keeps a batch attended, a passer-by does not; six inputs, two bottled, then broken keeps four portions owned once; an occupied position pauses bottling without a debit (handoff 14, 16) |
| `ContentionGameTests` | 4 | Two players at one Kettle (refused start, leased tools, brewer credited); two players can not both collect one bottle; one player tending two stations; a guessed position does nothing (handoff 16) |
| `CloseUpWorkshopGameTests` | 14 | Direct setup: the recipe page is a pure preview of the staged batch; tipping a staged bottle starts exactly the shown batch; a changed page refuses and consumes nothing; equal routes are offered as pages, never chosen by registry order; a missing supply shows where it belongs. Transfers: a carry belongs to one hand and moves nothing until tipped; disconnecting while carrying leaves the bottle where it was; commits are acknowledged by their sequence; an intent from an earlier view is stale; an ordinary use loads one unit and the batch action the rest; the batch shortcut sets out and pours at the visible pace. Moving the view to a neighbour only through that station's own checks; the Alembic fitting decides what the charge commits; leaving the still never reclaims a batch |
| `WorkshopProtocolGameTests` | 4 | Envelopes that must not act change nothing (stale job, duplicate or replayed sequence, non-finite and out-of-range values, wrong dimension); no open view, remote position and obstruction are refused; a sample flood can not buy work; a refused action keeps the held stack (handoff 15) |
| `Presentation111GameTests` | 3 | Typed snapshots are bounded and do not change the process; frozen material is published truthfully for paused, counting-in and sealed (1.1) batches and for a sealed hands-on batch |
| `AutomationGameTests` | 7 | Face rules for insertion and extraction, nothing reachable during a job, comparator modes, water filling (simulate equals execute, whole bottles, one bucket fills four), real hoppers, Mortar and Alembic faces (22) |
| `ReplayGameTests` | 4 | (1.1 sessions) Duplicate, reordered, oversized, invalid, far-future and stale packets; the wire decoder; a viewer cannot end or steer another session; a flood seals with progress kept; a late addition is carried into the next step (21, ADR-2) |
| `VanillaCoverageGameTests` | 8 | Every vanilla plan replayed through `BrewingRecipeRegistry` at 1-6 servings with costs, fuel and remainders; every registry transformation covered; blaze powder as reagent or fuel; dragon's breath bottle once; Turtle Master metadata-only; Weakness from water; quality inheritance through modifiers and corruptions (13, 15.3, 12.3) |
| `ServingEconomyGameTests` | 9 | One to six servings, kits replacing reagents exactly, kit and raw extraction averaging, four-kit preparation (5.2) |
| `ReplacementModeGameTests` | 8 | COEXIST untouched; stand metadata pass-through; REPLACE_COVERED stops covered stands before fuel or time (mixin) with the `PotionBrewEvent.Pre` backstop, modifiers and mixed cycles pass; DISABLED refuses new jobs but resumes sealed ones (14) |
| `AlembicGameTests` | 13 | 3→2 and 6→4 purification by hand, baseline start, cap and once-per-line refusals, the charge preview, coolant reserved and returned untouched, a run without coolant refused before anything moves, collecting everything earning less than routing the heart, interrupted and broken purifications without duplicates, reclamation conservation, cancel refund, reclamation inside a Recovery Batch (11) |
| `CarrierGameTests` | 7 | Exact transfer, overflow kept, collection, no nesting, narrow handler, never a recipe or station item, Alembic exchange, safe selected-slot equip, empty-selection behavior and newer preference data (10) |
| `LabelGameTests` | 2 | Code-point limits, control and formatting characters rejected whole, literal JSON, identity and power unchanged, batch labelling (10) |
| `NotebookGameTests` | 4 | Explicit bounded favourites, compact 32-entry journal/clear history, guide-v2 unknown-data preservation and notebook granted once (10, 25) |
| `DataGameTests` | 5 | The `ib_test` example pack: a datapack plan and brew profile brew at the Kettle, a datapack reagent profile prepares, equal profiles tie-break with a diagnostic, invalid data is reported and never offered, workshop profiles validate, refine the hands-on setup and fall back to translations, an excluded item stays out of every path (16) |
| `IntegrationGameTests` | 4 | Exactly one iron-paddle recipe (smithed or crafted), Smithing never treats carriers or recovery batches as metal, Smithing quality reduces paddle wear, the Tanning strap is presentation only, paddles take Unbreaking and Mending only (17) |
| `ContentGameTests` | 2 | Advancement tree (root plus one per milestone, no rewards), cleric trades off by default (23.4, 25) |
| `PerformanceGameTests` | 1 | 32 kettles tended at once with 8 observers: the workshop's share of the server tick, snapshot count and size, notices per player (26.6) |
| `PauseGameTests` | 3 | (1.1 batches finished in their original interface) The help overlay pauses a session, count-in included, and the resume restarts the clock from the client's timing; only the controller pauses, repeated or impossible toggles are violations, a flood seals |
| `WorkshopRegressionGameTests` | 8 | Regressions from the workshop audits: clock offsets, output recovery, batch identity, tool locks, and building a station's update packet never recording a chunk change (a re-entrant change stopped later block changes reaching clients) |
| `CompatGameTests` | 16 | The four potion mods (18, 26.5), each only when loaded: their `compat/` data loads exactly with them; every plan validates (Apothecary's Burning is reported once More Potions' Fire claims the magma block); a complete registry probe finds no uncovered transformation; one real brew per mod; every listed effect scales on drinking at quality 0 and 100, the rest keep their duration; Mortar profiles and Alembic recipes; RPG Potions' loose matches refused; stackable potions; the bounded catalog completed by the tray |
| `ApothecaryRackGameTests` | 3 | Six independent mixed-metadata stacks through save/load, capacity/filter carrier transfers, non-mutating automation simulation, access security and exactly-once drops |
| `Migration110GameTests` | 5 | Runtime-extracted 1.0.2 potion, kit, guide, Notebook and schema-1 ledger data; exact first-resave accounting; clearly labeled baseline-derived non-empty carrier fixture; provenance manifest |
| `Workflow110GameTests` | 10 | Atomic staging and failures, grouped-kit ownership/remainders, quick finishing and recovery, schema-1 finishing proof, and long-route catalog replay without tray seeding |

The GameTest world also loads the example pack `src/gameTest/resources/data/ib_test/`, which adds a plan, profiles, an
invalid recipe, an invalid definition and an exclusion; the coverage report written during GameTests
(`docs/reports/gametest-coverage-report.txt`) reflects that pack.

### Client smoke test (`src/smokeTest`, `runClient -PsmokeTest`)

A test-only companion mod drives a development client from the title screen into a fresh flat world (no mob spawning: an animal
that wanders into the player can push them out of a station's range) and works the
stations through the real working view and intent packets with `WorkshopDriver` (mouse-style tool movement, or only
the workshop key bindings in the `keyboard` variant): an ordinary use opens each working view; two sugar kits are
prepared with pestle and scraper; a three-serving Swiftness batch is set out from the route book, poured, heated,
dosed, stirred, sealed with the lid halfway (the stored process must not change while sealed), reopened, rested and
bottled from the spout; one potion is drunk and its applied duration must equal the tooltip; the Alembic's jacket is
filled from a bucket and a purification is routed through the diverter; a client-only practice runs at the idle kettle
and must change nothing on the server; container finishing is done at the fitting; the Rack packs a carrier. A
migration-only path loads a batch in the 1.1 format into a kettle and finishes it through its original interface.
Then the operator report, a gallery of station states and facings (stand-ins tend real batches), a refused plan and
block-sync probes (a marker block placed on the server must reach the client). Since 1.3.0 every run also checks that the
expected host presents the view (`presentation_host_respected`: Diegesis for the default close-up, the built-in camera
for eye level, reduced motion and `nativehost`) and that exactly one camera provider runs (`one_camera_provider`), that
the GeckoLib rigs draw (`geckolib_rigs_working`) and, with playerAnimator, that the body follows the claimed paddle
(`body_pose_follows_paddle`); it opens the Patchouli book and six entries (`patchouli_book_opens`,
`patchouli_entry_*`) and, with Ponder, compiles all 20 lessons and opens four (`ponder_lessons_compile`,
`ponder_opens_*`). Results go to `run/smoketest/smoketest-result.json`, screenshots to `run/screenshots/`.

The `journey` variant (handoff 15.3) replaces that walkthrough with journeys played only through the window's own
input (`RealInput` calls Minecraft's `MouseHandler` and `KeyboardHandler` callbacks in window coordinates; nothing
calls the client hand, a station or the server). The player stands in front of fresh stations with supplies in the
hotbar, opens each with an ordinary right-click and points the cursor at what the working view reports under it
(`RealJourney`; a part that can not be pointed at fails the journey): a Mortar preparation of two sugar, a guided first
batch of three Swiftness from water bottles, nether wart, sugar, blaze powder and a paddle placed from the hotbar
(recipe page, lift and tip the first bottle, the batch action for the rest, the burner by the wheel, both doses
carried and tipped, the paddle circled through the liquid, rest, the batch fill, taking the potions), the same batch
with guidance minimal, tutorials and part labels off, and an Alembic purification with the fitting turned to
reclamation and back. Each journey records the number of clicks, keys, wheel turns and pointer moves, every screen
other than the working view that was opened or drawn (there must be none; Diegesis's own screen opens with its session
and must give way before a frame is drawn), acknowledgements, the camera's offset from the eyes, how much of each part
was visible when it was pointed at, and how often the desktop's own pointer moved the cursor (the journey puts it back
before acting). Then a server-side brewer works another kettle while this client only
watches from the world (the observer view): its carried bottles and cups, paddle, liquid and filled bottles must reach
the client. Every journey is recorded uncut by piping the rendered frames into ffmpeg (`Footage`, 20 frames a second,
real time) to `run/footage/journey_<name>.mp4`.

Variants (`tools/run_smoke_matrix.sh`): `keyboard` works every station through the workshop key bindings only, with
the eye-position camera (`cameraStyle = EYE`; every run checks that the camera style it set is the one in use);
`keyboard_closeup` the same in the default close-up, so through the Diegesis host;
`accessible` uses the high-contrast palette, reduced motion, numeric readings, large markers and master volume 0;
`colorblind` the colour-blind palette; `visual` captures every station's working view and the other screens in all
five languages at GUI scale 4; `nativehost` the default walkthrough with `cinematicHost = NATIVE`; `gui1`-`gui4` set the GUI scale in a 1280×960 window, giving GUI sizes 1280×960,
640×480, 427×320 and exactly 320×240, the smallest Minecraft allows (`gui_scale_applied` checks that the scale asked for is
the one in use: a headless window is still small at the title, where Minecraft clamps a large scale).

Every full run ends with the presentation host's edges (`HostEdgeChecks`, 1.3.2), whichever host presents it: at each of the four
stations the drawer, the Notebook and (the Kettle) the planner with a JEI page over it open from the view with its own keys, the
camera stays on the station, and the same view returns when they close, in the tick or between frames; Brewing's notice as the
caption of another mod's station (the agent registers the vanilla brewing stand as a Diegesis menu station and the server runs
`REPLACE_COVERED`); and see-through hints of seven kinds of item with their own textures. A late part of a planner search, sent over
the drawer, over a recipe page and over the view, must open nothing. Runs the Diegesis host presents
also open a view again while its camera flies back, join a station another (server-side) player works at with a moved and with
a turned shot, let another mod take the event the session starts from, block the way to the shot, and let the wait for the server's
answer run out (twice, so that the regular check of the host preference falls into the tick of the hand-over whichever listener
comes first). `hostfailure` ends with the library failing in the middle of a view. The variant `edges` plays only these, with the
failure.

## Current 1.3.2 validation status (Diegesis optional; beta.15 to beta.19.4)

Recorded in [`docs/reports/1.3.2-diegesis-beta19.md`](reports/1.3.2-diegesis-beta19.md), with every command, its result and
where its evidence is kept. On the final candidate (SHA-256 `af60ec17…`, commit `ed23845`, clean) the whole dependency matrix
passed, 47 cases with the dedicated-server ones (the user accepted the Minecraft EULA for them): the GameTests with each of the ten
supported Diegesis files and without Diegesis, production dedicated servers with each and without, the loader's refusal of beta.14,
production clients with each and without, the four host variants, two players on a dedicated server with Diegesis everywhere,
nowhere and on one of them, a client with Diegesis on a server without it, the mismatch and Ponder probes, the pack and upstream
checks and the injected host failure. The release record approves that candidate. Beside it: the host's edges with Hands-On
Vanilla and the sister mods on beta.19.4 (411 PASS), and the first round's record on beta.19.3 with the negative control of the
edge checks.

## Historical 1.3.1 validation status (Diegesis beta.13 and the dependency contract)

Recorded in [`docs/reports/1.3.1-dependency-compatibility.md`](reports/1.3.1-dependency-compatibility.md): the 38
dependency-contract tests, the packaged-jar audit, the fixture and linkage checks, and the 23-case dependency matrix on one
candidate jar, whose SHA-256 every result records. The matrix covers the 197 GameTests on each of Diegesis beta.10 to
beta.13, production servers and clients with the packaged jar on each supported beta, the loader refusals, two clients on
a dedicated server, the mismatch and Ponder probes, and the injected host failure. On the current candidate 22 cases pass,
and `upstream-discovery` fails as designed: Diegesis 1.0.0-beta.14 appeared upstream on 2026-11-20 and needs a decision
(certify or defer). Two client runs that failed on a desktop in use (hidden windows) passed with `--headless`. The
candidate is not approved for release: it was built from an uncommitted tree, and beta.14 needs that decision. The report
lists the open gates, what did not run, and the earlier candidate's history. The process: [`docs/RELEASING.md`](RELEASING.md).

## Validation status of the 1.3.0 presentation libraries

Recorded in [`docs/reports/1.3.0-presentation-libraries.md`](reports/1.3.0-presentation-libraries.md): JUnit 77 and
GameTests 184 pass; the generator checks, locale checks and the release-jar check (with the new presentation and
dependency assertions) pass; the `default`, `gui4` and `nativehost` client runs pass, and a run without Ponder and
playerAnimator is recorded there. The two-client, latency, Create, shader, performance and native-language gates are
pending (see the report and the list at the end of this file).

## Validation status of the 1.2.0 close-up workshop

Validated on 2026-11-13 against the uncommitted tree recorded in the
[close-up workshop report](reports/1.2.0-close-up-workshop.md), which also lists the commands, log paths and limits.
Human gates remain **PENDING**. Code states: **A** is the final code (one later edit changed only the text of one status
string in five locales, covered by the final build and `check_release.py`); **B** precedes the kettle's distance level
of detail and the observer's framing; **C** also precedes the paddle-to-cup hand-off and the harness's focus and
capture-timing fixes. The report says which runs used which.

| Gate | Result | Durable evidence |
| --- | --- | --- |
| Build + 56 unit tests | **PASS; 0 failures/errors/skips** (final) | `build/test-results/test/`, quiet-wrapper `build` log |
| 177 GameTests (core, no optional jars) | **PASS** (final) | quiet-wrapper `runGameTestServer` log, `docs/reports/gametest-coverage-report.txt` |
| Generated resources, locales, packaged jar, `check_mod` | **PASS; data 542, textures 57, icons 3, sounds 27, 1269 keys in five locales, jar 1.2.0 without test code and with the Diegesis notice; 0 errors/0 warnings (1 note)** (final) | tool output in the report |
| Dense instrumentation, replaying the default walkthrough first (`dense`) | **PASS; 132/132** (A); before/after figures against `8f1faf7` in the report | `run/smoketest-matrix/dense.json` |
| Real-input journeys at 1920×1080 (`capture-journey`) | **PASS; 51/51** (A) | `run/smoketest-matrix/capture-journey.json`, `run/footage/` |
| Real-input journeys at 1280×960 (`journey`) | **PASS; 51/51** (B); an earlier attempt (C) failed when the desktop's pointer moved the cursor mid-action (the journey now puts it back) | `run/smoketest-matrix/journey.json`, `run/footage-1280x960/` |
| Client smoke: keyboard-only with the eye camera, GUI 427×320, five languages at 320×240, the walkthrough at 1920×1080 | **PASS; 125/125, 122/122, 757/757, 122/122** (B) | `run/smoketest-matrix/{keyboard,gui3,visual,capture-default}.json` |
| Client smoke: default, accessible, colour-blind, GUI 1280×960, 640×480, 320×240 | **PASS; 121/121, 122/122, 122/122, 122/122, 122/122, 122/122** (C) | `run/smoketest-matrix/{default,accessible,colorblind,gui1,gui2,gui4}.json` |
| Compatibility matrix (optional jars) | **NOT RUN** in this pass | |

Human formative trials (a new player's guided first batch, an experienced player's repeated batches), a dedicated
server with two real clients under latency, shader and camera-mod combinations, sound listening, native-language
review of the new strings and review of the recorded footage remain **PENDING**.

## Validation status of the first 1.2.0 hands-on tree (2026-11-12)

Validated on 2026-11-12 against the uncommitted tree recorded in the
[1.2.0 hands-on report](reports/1.2.0-hands-on-overhaul.md), before the close-up workshop; kept as history. Automated
gates below; human gates remain **PENDING**.

| Current-tree gate | Result | Durable evidence |
| --- | --- | --- |
| Build + 44 unit tests | **PASS; 0 failures/errors/skips** | `build/test-results/test/`, quiet-wrapper `build` log |
| 162 GameTests (core, no optional jars) | **PASS** | quiet-wrapper `runGameTestServer` log, `docs/reports/gametest-coverage-report.txt` |
| Generated resources, locales, packaged-jar audit, `check_mod` | **PASS; data 532, textures 57, icons 3, sounds 27, 1212 keys in five locales, jar 1.2.0 without test code; 0 errors/0 warnings** | tool output in the report |
| Client smoke: default, keyboard-only, accessible, colour-blind, GUI 640×480 | **PASS; 121/124/121/121/121 boolean checks** | `run/smoketest-matrix/{default,keyboard,accessible,colorblind,gui2}.json` |
| Client smoke: GUI 1280×960, 427×320, 320×240 | **PASS; 121/121/121** after harness fixes for the compact layouts (one intermittent GUI-1 miss of the Alembic receiver step, not reproduced) | `run/smoketest-matrix/{gui1,gui3,gui4}.json` |
| Client smoke: five languages at 320×240 | **755/756**; 185 captures; the one false check is the Mortar's first-use tutorial after an interrupted earlier run saved tutorial progress (the harness now resets it) | `run/smoketest-matrix/visual.json` |
| Client smoke: final-code default journey at 1920×1080 | **PASS; 121/121** | the capture run for `docs/screenshots/` |
| Compatibility matrix (all eight cases; optional jars present in `libs/`) | **PASS; 162/162 GameTests per case** | `build/compat-matrix/results.json`, per-case server logs |

Human formative trials, a dedicated server with two real clients under latency, native-language review of the new
strings and video/rendering review remain **PENDING**.

## Validation status at 1.1.0

Validated on 2026-10-28. All automated gates pass; human release gates remain explicitly pending. Exact commands,
fixture versions, log paths, migration provenance and interpretation limits are in the
[1.1.0 implementation report](reports/1.1.0-implementation.md).

| Current-tree gate | Result | Durable evidence |
| --- | --- | --- |
| Build + 29 unit tests (1.1.0) | **PASS; 0 failures/errors/skips** | `build/test-results/test/`, `build/reports/tests/test/`, quiet-wrapper log |
| Core 144 GameTests | **PASS, including fresh build without optional jars** | `build/compat-matrix/core-server.log`, `docs/reports/gametest-coverage-report.txt` |
| Isolated potion mods, collision, combined optional mods | **PASS; 144 tests per case** | `build/compat-matrix/results.json` and per-case logs/reports |
| Changed Apothecary configuration | **PASS; stack size 16 and changed Iron Skin reagent** | `build/compat-matrix/apothecary_config-server.log`; configuration restored afterward |
| Migration fixtures and material accounting | **PASS** | `src/gameTest/resources/migration/1_0_2/provenance.json`, core GameTest log |
| Generated resources, locales and packaged-jar audit | **PASS; data 507, textures 20, sounds 17, icons 3, locale keys 785** | `build/ib110/validation.json`, `build/libs/immersive-brewing-1.1.0.jar` |
| Original core GUI 4 + combined keyboard/accessibility/colorblind/five-language clients | **PASS; 177/183/179/179/1,076 check entries** | `run/smoketest-matrix/*.json`; original combined visual result: `build/ib110/visual-combined-before-ui-fix.json` |
| Status/locale fix: core five-language client at 320x240 | **PASS; 1,314 boolean assertions, 287 genuine captures** | `build/ui-fix/validation.json`, `run/smoketest-matrix/visual.json`; all heat states/palettes, start/resume countdowns, lessons and localized carrier fields |

Human formative trials, two-client latency fairness, native-language review and video/rendering-environment review
remain **PENDING**. The report supplies their checklist and provisional targets. The sections below are historical.

## Historical results: 1.0.0 (2026-10-10)

Environment: Linux 7.2.7 (CachyOS), Intel Core i7-13700HX (24 threads), 31 GB RAM, NVIDIA GeForce RTX 4050 Laptop GPU,
OpenJDK 17.0.19, Gradle 8.8, Forge 47.4.23, JEI 15.20.0.135, Jade 11.13 (CurseForge file 6271651), Immersive Smithing,
Tanning, Enchanting and Jewelry 1.1.0 (jars in `libs/`). Hyprland 0.56 desktop.

### JUnit

`build` (16:04): 24 tests, 0 failures, 0 errors, 0 skipped (`build/test-results/test/`).

### GameTests and the compatibility matrix

`runGameTestServer` with each sister-mod set (16:00-16:04). The loaded mods were confirmed from each log, not assumed
from the flags.

| Configuration | Flags | Loaded sisters | Result |
| --- | --- | --- | --- |
| Brewing + Smithing + Tanning (default dev run) | none | Smithing, Tanning | 94/94 passed |
| Brewing alone | `-PnoSmithing -PnoTanning` | none | 94/94 passed |
| All four sisters | `-PwithJewelry -PwithEnchanting` | Smithing, Tanning, Enchanting, Jewelry | 94/94 passed |
| Smithing only | `-PnoTanning` | Smithing | 94/94 passed |
| Tanning only | `-PnoSmithing` | Tanning | 94/94 passed |
| Jewelry only | `-PnoSmithing -PnoTanning -PwithJewelry` | Jewelry | 94/94 passed |
| Enchanting only | `-PnoSmithing -PnoTanning -PwithEnchanting` | Enchanting | 94/94 passed |

Vanilla coverage (`VanillaCoverageGameTests`): 939 plans from the vanilla potions (963 before the test pack excludes
phantom membrane) replayed through `BrewingRecipeRegistry` with 5634 serving checks at 1-6 servings, 43 output
families, no mismatch; discovery made 2193 registry queries, found 251 transformations and none without a plan.

### Performance (spec 26.6)

`PerformanceGameTests.thirtyTwoActiveKettles`, in its own batch on the headless GameTest server (no rendering):
32 Kettles brewing at once, each controller sending one input packet per tick, measured over 200 server ticks after
the count-in.

| Run | Session work per tick, mean | Worst tick | Messages per controller in 200 ticks |
| --- | --- | --- | --- |
| Seven matrix runs above | 36-44 µs | 185-515 µs | at most 20 (one snapshot per ten steps) |

No entities were created. Idle stations do no work beyond view sync (code review: `StationBlockEntity.serverTick`),
station sync is a compact view at most twice a second, discovery is bounded by `maxDiscoveryPairs` and cached per
dataset, and client particles are capped at one per station per tick within 24 blocks, scaled by `particleDensity` and
vanilla's particle setting. Client frame rate was not measured; there is no meaningful number to claim from these runs.

### Client smoke test

`tools/run_smoke_matrix.sh default keyboard accessible colorblind gui1 gui2 gui3 gui4` (15:41-16:00), window floated
and sized to 1280×960 by PID. Every run passed every check (63 checks, 67 in the keyboard trial) and captured all 23
screenshots.

| Run | GUI size | Notes |
| --- | --- | --- |
| default | 640×480 | Preparation E 100; brew E 100, C 99, Q 99 (Masterwork), sealed halfway and resumed; drink applied 4306 ticks = tooltip 03:35; purification D 99, quality 70, 3→2; JEI categories brewing 168, preparation 12, distillation 1, reclamation 1; gallery states empty, running, sealed, held and reclaiming all reached; operator report written |
| keyboard | 640×480 | Same scores with every game played through the key bindings only (401 key presses by the end of the brew) |
| accessible | 640×480 | High contrast, reduced motion, numbers beside each cue, large markers, master volume 0; all games completed |
| colorblind | 640×480 | Colour-blind palette; all games completed |
| gui1 / gui2 / gui3 / gui4 | 1280×960 / 640×480 / 427×320 / 320×240 | Layout review at every scale, down to the smallest GUI Minecraft allows |

Screenshot review (`run/screenshots/`, 184 images) found and fixed during this work: overlapping Kettle labels, a
clipped stir hint, buttons under vanilla toasts, invisible plan-list text, unclipped search hints, numbers running under
the tray at 320×240, a misleading empty-tank overlay in Jade, an empty Kettle shown while its batch was sealed, and a
"0× Air" title on refused plans.

### Repository checks

`check_mod.py`: 0 errors, 0 warnings, 1 note (the strapped carrier's override model has no item of its own, by design).
`generate_data.py --check` 239/239, `generate_textures.py --check` 20/20, `generate_sounds.py --check` 17/17 up to date.

### Release jar

`build/libs/immersive-brewing-1.0.0.jar` (952,606 bytes, 654 entries): `MixinConfigs: immersive_brewing.mixins.json`
in the manifest; the mixin config lists the five mixins and its refmap maps all of them with a `searge` block;
`mods.toml` fully expanded with every optional dependency `mandatory=false`; no smoke-test agent, test bots, GameTest
structure or `ib_test` data inside.

## Historical results: 1.0.2 optional potion mods (2026-10-23)

Environment as above, now on Linux 7.2.11 (CachyOS) with OpenJDK 17.0.20.1, plus Apothecary 1.5.2, Potions, Potions And
More Potions 1.0.4, PotionsMaster 0.6.0 and RPG Potions 1.2.0 (its `mods.toml` reports 1.1.3), jars in `libs/`.

### GameTests and the compatibility matrix

`runGameTestServer` per configuration (11:42-11:49), driven by one script; the loaded mods were read from the
"Loaded mods" section of the coverage report each run wrote, not assumed from the flags. JEI is in every run.

| Configuration | Flags | Loaded optional mods | Result |
| --- | --- | --- | --- |
| Default | none | Smithing, Tanning | 120/120 passed |
| Brewing alone | `-PnoSmithing -PnoTanning` | none | 120/120 passed |
| Apothecary | `-PnoSmithing -PnoTanning -PwithApothecary` | Apothecary | 120/120 passed |
| More Potions | `-PnoSmithing -PnoTanning -PwithMorePotions` | More Potions | 120/120 passed |
| PotionsMaster | `-PnoSmithing -PnoTanning -PwithPotionsMaster` | PotionsMaster | 120/120 passed |
| RPG Potions | `-PnoSmithing -PnoTanning -PwithRpgPotions` | RPG Potions | 120/120 passed |
| Apothecary + More Potions | `-PnoSmithing -PnoTanning -PwithApothecary -PwithMorePotions` | both | 120/120 passed |
| Everything | `-PwithJewelry -PwithEnchanting -PwithPotionMods` | the four sisters and the four potion mods | 120/120 passed |

The default and brewing-alone runs reproduce the 1.0.0 vanilla numbers exactly (939 plans, 5634 serving checks, 43
output families). Per potion-mod run (`[compat]` and `[coverage]` log lines):

| Run | Plans validated | Every plan replayed through the registry | Complete probe (queries, time, transformations, loose) | Effects that scale on drinking / keep their duration |
| --- | --- | --- | --- | --- |
| Apothecary | 85 | 1944 plans, 11664 serving checks | 15720, 123 ms, 512, 0 | 26 / Mana Regeneration, Mana Exhaustion |
| More Potions | 69 | 1368, 8208 | 5148, 52 ms, 366, 0 | 6 / Leap; Fire and Lightning are instant |
| PotionsMaster | 24 | 1437, 8622 | 8241, 94 ms, 371, 0 (48 splash or lingering Mundane queries stay contextual) | 24 / none |
| RPG Potions | 8 | 1011, 6066 | 3825, 22 ms, 667, 392 | 5 / Smoke; Decoy is instant |
| Apothecary + More Potions | 84 + 69 (Burning reported: Fire answers first) | 2355, 14130 | 22176, 231 ms, 626, 0 | 32 / as above |
| Everything | 84 + 69 + 24 + 8 | 2586, 15516 | 44640, 821 ms, 2242, 1472 | 61 / the 7 above |

"Effects that scale" counts each distinct effect in a mod's own potions, so Apothecary's include the vanilla Health
Boost, Resistance and Wither (vanilla policy); each was drunk at quality 0 and 100 and matched `round(base x (200 +
Q) / 250)` with its amplifier kept. The complete probe uses `DiscoveryIndex.withBudget(..., 1000000)`; the server's
own discovery keeps the 4096-query default and reports "(budget reached)" with these mods
(`docs/reports/gametest-coverage-report-potion-mods.txt`).

Plans from Water: 158 with vanilla only; the catalog reaches its 512 bound with PotionsMaster (Mundane becomes a hub)
and with everything, where the tray search adds 1 and 5 loaded paths (the five-step lingering Long Swiftness among
them). Building the Kettle's plan list on the server, per press of the Plans button, five warm calls per run
(`loadedPlansSurviveTheCatalogBound`): 4-23 ms in the two vanilla runs, 9-20 ms in the potion-mod runs. 32 sessions: mean
74-115 us per tick across the runs, worst 635-1615 us except one 5852 us tick in the Apothecary run.

### Client smoke test

`tools/run_smoke_matrix.sh default`, then `SMOKE_GRADLE_ARGS=-PwithPotionMods tools/run_smoke_matrix.sh default`
(11:59-12:05, after the harness change below): both passed every check (150 recorded, 104 pass/fail checks) with the
same results, preparation E 100, brew E 100, C 99, Q 99, the drink applying 4306 ticks as the tooltip's 03:35,
purification D 99 to quality 70. With the potion mods the client also loaded their client code (renderers, overlays) next to JEI and Jade,
received 80 reagent profiles instead of 17, and JEI listed brewing 353, preparation 55, distillation 5 and reclamation 5
(168, 12, 1, 1 without them). The first run with the mods failed one check, `scroll_reaches_end_plans_long`: it selects
the listed plan with the most steps and requires its detail panel to overflow, and with the mods the 256-entry list from
Water holds only one- and two-step plans. The overflow requirement now applies without the potion mods (`plans_long_steps`
records 7 there, 2 with them); the scroll itself is still checked in both.

### Repository checks and release jar

`build` (11:50): JUnit 24/24, `build/libs/immersive-brewing-1.0.2.jar` (1,191,891 bytes, 847 entries): no class or jar of
the four mods inside and none of them in `mods.toml`; 194 compat recipes and 67 compat definitions; `MixinConfigs` and
the refmap's five mixins with a `searge` block as before. `check_mod.py`: 0 errors, 0 warnings, the 1 note above.
`generate_data.py --check` 500/500, `generate_textures.py --check` 20/20, `generate_sounds.py --check` 17/17.

## Artifacts

| Path | Content |
| --- | --- |
| `docs/reports/1.2.0-close-up-workshop.md` | The close-up workshop: feature map, handoff requirement map, Diegesis decision, commands, results, real-input journeys, footage, fixed defects, performance and pending gates |
| `run/footage/journey_*.mp4` | Uncut real-input footage of each journey from the `journey` variant, with its ffmpeg log (not committed) |
| `docs/reports/1.2.0-hands-on-overhaul.md` | The hands-on overhaul: work packages, Diegesis decision, coverage map, conservation examples, commands, results, fixed defects and pending gates |
| `docs/reports/1.1.0-implementation.md` | Implementation traceability, decisions, automated results, deferred scope and pending human gates for 1.1.0 |
| `docs/reports/coverage-report.txt` | `/immersivebrewing report` from the clean smoke-test world (no test pack): 168 supported recipes, 251 registry transformations, 0 uncovered |
| `docs/reports/gametest-coverage-report.txt` | The same report from the GameTest world, which includes the `ib_test` pack (its invalid file, unsupported recipe and exclusion appear there on purpose) |
| `docs/reports/gametest-coverage-report-potion-mods.txt` | The GameTest world's report with every optional mod (the "Everything" run): each potion mod's plans by status, the reported Burning plan, loose matches |
| `build/compat-matrix/results.json` | Current serial compatibility case outcomes; per-case Gradle/server logs and copied coverage reports are beside it (not committed) |
| `src/gameTest/resources/migration/1_0_2/provenance.json` | Origin/checksums for data extracted from retained real 1.0.2 worlds; identifies the baseline-derived non-empty carrier separately |
| `run/smoketest-matrix/<run>.json` | Every client check per run (not committed: `run/` is ignored) |
| `run/screenshots/smoketest_*.png` | Screenshots per run (not committed) |

## Human and real-environment gates not closed by automation

These are explicitly **PENDING**, not passed:

- A genuine 8–12-player formative study covering the recommendations' eight onboarding/repeat-workflow tasks and
  provisional targets: 80% first-brew completion without external help, 80% understanding of preparation/purification,
  at least 30% fewer repeat-setup inventory interactions than the measured 1.0.2 baseline, and no color/sound/chord-only
  critical action. Record time, errors, help, missed cues, movements, perceived effort and desire to brew again.
- A dedicated server with two real clients at 0/100/200 ms added round-trip latency, jitter and limited packet loss,
  under healthy and degraded TPS. Test correctness and perceived fairness separately, plus disconnect/rejoin,
  controller handoff, simultaneous viewers and interruption recovery.
- Native-language, in-context review as appropriate for all five maintained locales, including placeholders, narration,
  long/non-Latin labels and the 320×240 GUI. Key parity is not native-language validation.
- Moving-video review of apparatus/reaction animation, reduced motion and fast camera movement, plus maintained
  resource-pack/rendering combinations before any shader-compatibility claim. The recorded journeys in `run/footage`
  are material for that review; nobody has reviewed them yet.
- 1.3.2: a real controller mod closing screens over a view (the checks close them in the tick, as such a mod does). Spatial GUI
  with either host (Diegesis beta.19.4 keeps screens flat in its own host only). Other Diegesis add-ons than Hands-On Vanilla 1.2.5
  and the sister mods. The dedicated-server cases ran on the final candidate (1.3.2 report).
- 1.3.0: two real clients with Diegesis sessions and body poses (poses are only visible to another player), Ponder with
  a real Create 6 installation, playerAnimator beside other animation mods, a production client and dedicated server
  with the published library jars, and client frame time with rigs and poses at 0/1/8/32 Kettles.
- The close-up camera with shader packs and camera mods (first and third person), sound listening review, and the
  handoff's new-player and experienced-player playtests (a fresh player completing the guided first batch without
  coaching; an experienced player's repeated batches). The `journey` variant's scripted player proves the path works
  through real input; it is not a person.
