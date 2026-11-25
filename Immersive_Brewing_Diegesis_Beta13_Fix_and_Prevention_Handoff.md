# Immersive Brewing: Diegesis beta.13 compatibility and dependency release safeguards

Investigation date: November 18, 2026 (America/New_York).

Repository: <https://github.com/otectus/ImmersiveBrewing>

Deliverable: implementation instructions for a coding agent. This investigation did not modify the mod, publish a release, or run Minecraft. The artifact inspection and version-parser checks described below were performed; the game tests specified below remain implementation acceptance gates.

## 1. Objective and confirmed cause

Make the next Immersive Brewing maintenance release load and work correctly with Diegesis `1.0.0-beta.13` on Minecraft 1.20.1 Forge. Preserve support for beta.10–beta.12 unless a reproducible incompatibility requires a documented change. Add checks that catch dependency metadata mistakes, unsupported dependency updates, and differences between tested and published artifacts.

The supplied screenshot says:

```text
Mod immersive_brewing requires diegesis 1.0.0-beta.10 or above, and below 1.0.0-beta.13
Currently, diegesis is 1.0.0-beta.13
```

The direct cause is confirmed in the **published Immersive Brewing 1.3.0 JAR**, not merely inferred from the screenshot. Its `META-INF/mods.toml`, lines 30–37, contains:

```toml
# The close-up working view is a Diegesis station (scenes, camera, session lifecycle); Brewing keeps every item, lease, tick
# and result. Required on both sides: the server opens the station after its own validation.
[[dependencies.immersive_brewing]]
    modId="diegesis"
    mandatory=true
    versionRange="[1.0.0-beta.10,1.0.0-beta.13)"
    ordering="AFTER"
    side="BOTH"
```

`[` includes the lower endpoint; `)` excludes the upper endpoint. Therefore beta.13 is outside the declared interval. Forge rejects the dependency combination during loading, before Brewing's runtime fallback can help. This is not evidence of damaged world data or a rendering crash.

The [1.3.0 release notes](https://www.curseforge.com/minecraft/mc-mods/immersive-brewing/files/9683340) also specify beta.10 through beta.12. Thus the metadata and published support statement agree. Do not describe this as a proven accidental bracket typo. It is a support-window mismatch with the installed dependency. Whether the original ceiling was a precaution or based on a known incompatibility is not established by the available source.

**Do not fix this by deleting the dependency, making it optional, disabling Forge checks, renaming a JAR, or recommending an edited production JAR.** Correct the source contract, verify the integration, and produce a newly versioned release.

## 2. Evidence, scope, and source provenance

### 2.1 Artifacts actually inspected

The artifacts below were obtained through their published Curse Maven coordinates, and their embedded metadata was read directly. All four Diegesis artifacts are **Forge / Minecraft 1.20.1**, not Fabric or NeoForge builds.

| Artifact | CurseForge file ID | Embedded mod version | SHA-256 |
| --- | --- | --- | --- |
| Immersive Brewing | [9683340](https://www.curseforge.com/minecraft/mc-mods/immersive-brewing/files/9683340) | `1.3.0` | `99ae2840b599d305037b9d3ea4ea207ecd1bff134172d02d1165bbc728b008e9` |
| Diegesis beta.10 | [9624632](https://www.curseforge.com/minecraft/mc-mods/diegesis/files/9624632/additional-files) | `1.0.0-beta.10` | `2b7c9f5b24190c70cbc15e6233731680c2e23622f154346b2ede7c4fb8666bed` |
| Diegesis beta.11 | [9643618](https://www.curseforge.com/minecraft/mc-mods/diegesis/files/9643618/additional-files) | `1.0.0-beta.11` | `22b541fb23b41988ac2cd75b52ca8e93e868050fbe56831968f412ee7d844f16` |
| Diegesis beta.12 | [9658942](https://www.curseforge.com/minecraft/mc-mods/diegesis/files/9658942) | `1.0.0-beta.12` | `c10175c14b002c4a01ce74362325c2098fc769d0c18133f4d10917b98833fcb2` |
| Diegesis beta.13 | [9676013](https://www.curseforge.com/minecraft/mc-mods/diegesis/files/9676013) | `1.0.0-beta.13` | `09e42fafaf2019d3e7410205e56bb693e5e8bc8b50c3f413698a794bef1218be` |

Coordinates are `curse.maven:immersive-brewing-1762706:9683340` and `curse.maven:diegesis-1790227:<file-id>`.

The screenshot does not reveal the user's Brewing version or JAR hash. The published 1.3.0 artifact independently reproduces the exact dependency constraint in that screenshot; do not claim the user's local file was hashed.

Diegesis's file display titles include `+1.20.1`, but these JARs report the plain versions shown above. Use the embedded mod version for Forge range checks, not the display title, filename, or numeric CurseForge file ID.

### 2.2 Important source/release mismatch

At investigation time, both GitHub's API and `git ls-remote` returned this Brewing `main` head:

```text
4bd550a81e5e57ac21ca0a51f22aa49c4c5b2fe9
```

At that revision:

- [`gradle.properties:4–16`](https://github.com/otectus/ImmersiveBrewing/blob/4bd550a81e5e57ac21ca0a51f22aa49c4c5b2fe9/gradle.properties#L4-L16) specifies `mod_version=1.2.0`, Minecraft 1.20.1, and Forge 47.4.23.
- [`build.gradle:13–16`](https://github.com/otectus/ImmersiveBrewing/blob/4bd550a81e5e57ac21ca0a51f22aa49c4c5b2fe9/build.gradle#L13-L16) targets Java 17. Its dependencies have no Diegesis runtime integration.
- [`src/main/resources/META-INF/mods.toml`](https://github.com/otectus/ImmersiveBrewing/blob/4bd550a81e5e57ac21ca0a51f22aa49c4c5b2fe9/src/main/resources/META-INF/mods.toml) has no Diegesis dependency at all.
- The available branch listing contained only `main`; the GitHub releases listing was empty.

The published 1.3.0 JAR contains newer integration code absent from that tree. Its manifest identifies version 1.3.0 but contains no source commit identifier. Therefore **the exact 1.3.0 source property name, introducing commit, and current 1.3.0 CI implementation could not be verified**. Do not attribute the shipped restriction to an invented source line.

Before implementing, locate the real 1.3.0 working tree or release commit and reconcile it with the published artifact. If `main` has since advanced, record its new SHA and reassess these findings against that source. Do not implement the entire 1.3.0 integration again on the older 1.2.0 tree, overwrite uncommitted work, or treat the older build's test results as validation of 1.3.0.

### 2.3 Static compatibility results

Every class file in the released Brewing JAR was scanned for Diegesis references. There are **30 distinct direct method/field references across five caller classes**. All 30 referenced declarations are public and present, with the required descriptors, in each of the four inspected Diegesis JARs. No direct member reference into Diegesis `impl`, `platform`, or `mixin` packages was found. No dotted Diegesis class-name string indicating direct reflective access was found in that scan.

The referenced surface includes:

| API area | Referenced members |
| --- | --- |
| `Diegesis` | `station`, `stationFor`, `activeStation`, `close` |
| `StationType.Builder` | `block`, `schema`, `orientation`, `reach`, `openWhen`, `logic`, `register` |
| `DiegesisClient` | `registerScene`, `registerBehavior`, `registerChildScreen`, `isFocused`, `focusedStation`, `isStationScreen`, `arrival`, `goingOver` |
| `StationView` | `type`, `pos`, `currentGlance`, `glance`, `glanceBack` |
| Other members | `StationType.id`, `StationContext.pos`, `StationContext.users`, `StationSchema.EMPTY`, `StationType.Orientation.BLOCK`, `SceneDefinition.CODEC` |

This is evidence against an obvious missing-method/field problem, **not a Minecraft launch, complete ABI certification, or proof that callbacks, scene parsing, protection checks, and multiplayer behavior are unchanged**.

A standalone check with Maven `VersionRange` and `DefaultArtifactVersion` reproduced rejection of beta.13 under the shipped range and acceptance under the proposed inclusive range. The test used `maven-artifact:3.8.5`, which the [Forge 47.4.23 loader POM](https://maven.minecraftforge.net/net/minecraftforge/fmlloader/1.20.1-47.4.23/fmlloader-1.20.1-47.4.23.pom) declares. Eleven boundary inputs passed, including beta.9, beta.10–beta.14, beta.100, a release candidate, and stable versions. No Forge client or server was started.

### 2.4 Relevant beta.13 changes

Upstream comparison: [beta.12 release commit to beta.13 release commit](https://github.com/Pocky-l/diegesis/compare/bd4207f333fee1f36a63bfb5a8cf602ede67d959...59d5ba52721f5cf0d74cad44ed36fc20fb74d0dd).

The changed public API files include `DiegesisClient`, `NodeView`, `InterfaceOptions`, and `SlotBinding`. The latter two retain constructors for the earlier argument lists: [InterfaceOptions:39–50](https://github.com/Pocky-l/diegesis/blob/59d5ba52721f5cf0d74cad44ed36fc20fb74d0dd/common/src/main/java/com/pockyl/diegesis/api/scene/InterfaceOptions.java#L39-L50) and [SlotBinding:27–48](https://github.com/Pocky-l/diegesis/blob/59d5ba52721f5cf0d74cad44ed36fc20fb74d0dd/common/src/main/java/com/pockyl/diegesis/api/scene/SlotBinding.java#L27-L48). Brewing's inspected artifact parses scene JSON through `SceneDefinition.CODEC` instead of directly constructing those two records.

The most important behavior change for this integration is in [StationManager.openWithoutChannelCheck:92–118](https://github.com/Pocky-l/diegesis/blob/59d5ba52721f5cf0d74cad44ed36fc20fb74d0dd/common/src/main/java/com/pockyl/diegesis/impl/server/StationManager.java#L92-L118): after the station's open condition, beta.13 checks world interaction permission and the loader's block-use permission. On Forge, [ForgePlatform.mayUseBlock:33–36](https://github.com/Pocky-l/diegesis/blob/59d5ba52721f5cf0d74cad44ed36fc20fb74d0dd/forge/src/main/java/com/pockyl/diegesis/forge/ForgePlatform.java#L33-L36) invokes the right-click hook.

Brewing already uses one-use tickets for its station open condition. Its shipped `WorkshopIntents.switchStation` also invokes Forge's right-click hook and checks cancellation/use-block denial when navigating to a neighboring station. Verify the combined event sequence, ticket consumption, and refused-open cleanup under beta.13. Do not remove protection checks to make the camera open.

The [upstream changelog](https://github.com/Pocky-l/diegesis/blob/59d5ba52721f5cf0d74cad44ed36fc20fb74d0dd/CHANGELOG.md) also describes rendering, scene, and neighboring-station changes. Test the actual Brewing presentation paths, but do not expand this maintenance fix into an adoption of every new visual feature.

## 3. Immediate implementation

### 3.1 Establish the correct working baseline

1. Read the repository's applicable instructions, inspect `git status`, and preserve existing work.
2. Locate the source used for 1.3.0 and its dependency declarations. Record the release source SHA, current working SHA, exact Java/Forge versions, and any uncommitted differences.
3. Extract the existing release JAR's metadata and compare it with a clean build of that source. Record discrepancies rather than guessing their origin. ZIP timestamps can affect a byte-for-byte rebuild; distinguish content/provenance checks from reproducible ZIP output.
4. Search the actual 1.3.0 source for `diegesis`, `beta.13`, `versionRange`, the dependency file IDs, and upper-bound explanations. Trace from the canonical version property through resource expansion to the packaged `mods.toml`.
5. Preserve the existing production protocol and save formats unless a real code fix requires a change. A dependency metadata correction alone does not require a packet or world-data version bump.

Use the next unused maintenance version, normally **1.3.1** if it remains available. Do not replace 1.3.0 with different bytes under the same version.

### 3.2 Target support contract

After the runtime gates below pass, use this explicit interval:

```properties
diegesis_version_range=[1.0.0-beta.10,1.0.0-beta.13]
```

This property name is the proposed canonical name; reuse the equivalent existing property if the recovered 1.3.0 source already has one. Expand that property into the existing mandatory, `AFTER`, `BOTH` dependency row. Keep exactly one row for `diegesis` under Brewing's dependency table.

The closing `]` includes beta.13. This makes the tested upper boundary unambiguous. Do not simply move the old exclusive ceiling to beta.14 and call the prevention work complete. Do not claim `[1.0.0-beta.10,)` or `[1.0.0-beta.10,2.0.0)` is safe based on these checks; later betas and the stable API have not been validated.

Keep compilation against the lowest supported API, beta.10, while making beta.13 the recommended runtime fixture. A suitable split, adapted to the existing ForgeGradle configuration, is:

```properties
diegesis_compile_curse_file=9624632
diegesis_runtime_curse_file=9676013
```

```groovy
compileOnly fg.deobf("curse.maven:diegesis-1790227:${diegesis_compile_curse_file}")
runtimeOnly fg.deobf("curse.maven:diegesis-1790227:${diegesis_runtime_curse_file}")
```

These are proposed build controls, not claims about the unavailable 1.3.0 build file. Keep any existing equivalent implementation. Ensure custom GameTest/smoke-test source sets do not accidentally bring the compile-only beta.10 JAR into a beta.13 runtime. A version override must replace the runtime fixture, not add a second Diegesis JAR. Verify the resolved graph and the actual launched mod inventory.

Do not introduce unconditional beta.13-only calls or scene fields while retaining beta.10 as the floor. Keep this fix compatible with the existing surface; if an actual repair requires a newer API, either implement a small, explicitly tested adapter or raise the floor with release notes and tests. Do not hide errors behind broad reflective method guessing.

### 3.3 Preserve the actual integration contract

The released artifact provides concrete entry points. Their `.java` source names are recoverable from the class files; the corresponding source contents must be located in the real 1.3.0 tree.

| Shipped class / resource | Implementation responsibility |
| --- | --- |
| `integration/diegesis/BrewingStations` | Four station types, empty Diegesis schemas, open conditions, one-use server tickets, session identity checks. |
| `integration/diegesis/BrewingStationLogic` | Session lifecycle integration; library item placement/taking/pouring/output actions remain unavailable. |
| `integration/diegesis/DiegesisHost` | Server view open/close coordination and protection against recursive close handling. |
| `client/workshop/host/DiegesisClientHost` | Client focus, opening, child-screen lifecycle, pending/queued opens, cleanup, and fallback. |
| `client/workshop/host/BrewingStationBehavior` | Scene/open/close callbacks into the client host. |
| `client/workshop/host/StationScenes` | Authored scene loading, Brewing camera options, codec validation, public scene registration. |
| `interaction/WorkshopIntents` | Brewing's server-side validation and protection checks. |
| `assets/immersive_brewing/diegesis/stations/*.json` | Authored definitions for Mortar, Kettle, Alembic, and Rack. Complete resource-pack scene overrides use the documented `diegesis/scenes` path. |

Class paths above are relative to `com/otectus/immersivebrewing/`.

The existing artifact already has runtime fallback: `StationScenes.register` returns failure for an invalid scene, and `DiegesisClientHost.fail` disables that host and synchronizes native presentation. Keep the distinction clear:

- A recoverable presentation failure can return to the native view for an otherwise authorized Brewing session.
- A loader-level dependency rejection occurs before this fallback runs.
- A server refusal, protection denial, stale ticket, or invalid session must not become permission to operate through the native host.

If beta.13 exposes a lifecycle problem, repair the adapter narrowly. Preserve server ownership of inventories, batch progress, leases, attendance, and results. Ensure each ticket is consumed at most once and failed opens do not retain usable tickets or stale presence. Preserve the library's protection checks and Brewing's own intent validation.

## 4. Dependency contract and packaged-artifact checks

### 4.1 Keep authoritative declarations in one place

Use `gradle.properties` or the project's existing version catalog as the authoritative source for accepted ranges. Use one fixture/policy manifest for exact test artifacts, their hashes, expected embedded versions, and roles such as minimum, recommended, supported, and negative-test-only. Extend the existing `tools/compat-fixtures.json` where practical; do not introduce several competing dependency lists.

Separate these concepts explicitly:

- **Compile artifact:** the API floor used to build the production code.
- **Accepted runtime range:** what the final JAR permits Forge to load.
- **Verified artifacts:** exact releases exercised by the compatibility matrix.
- **Recommended install:** the matching loader/game-version artifact used in release instructions and pack manifests.
- **New upstream candidate:** discovered but not yet certified.

All accepted/recommended fixture versions must satisfy the packaged range. Negative fixtures must be marked explicitly so their expected rejection does not look like a manifest error. Do not silently add a newly discovered beta to the verified list.

The older source already expands properties with `inputs.properties` in [`build.gradle:141–151`](https://github.com/otectus/ImmersiveBrewing/blob/4bd550a81e5e57ac21ca0a51f22aa49c4c5b2fe9/build.gradle#L141-L151). Preserve that pattern for every new property. Verify an incremental build as well as a clean build: changing a dependency range must invalidate `processResources` and update the JAR.

### 4.2 Extend the release checker

At the inspected older revision, [`tools/check_release.py:49–63`](https://github.com/otectus/ImmersiveBrewing/blob/4bd550a81e5e57ac21ca0a51f22aa49c4c5b2fe9/tools/check_release.py#L49-L63) checks the JAR's own version and unwanted bundled/test content, but does not validate dependency intervals. Reconcile with newer source before editing; extend existing checks rather than replacing them.

Implement a task such as `verifyDependencyContract` and a packaged-JAR audit. These names are implementation targets, not existing tasks. Make them fail with actionable diagnostics if:

1. The final JAR has unresolved `${...}` placeholders, malformed TOML, duplicate dependency rows, or mismatched mod/manifest versions.
2. The embedded range, mandatory flag, ordering, or side differs from the canonical declaration.
3. A supported/recommended fixture's **embedded** mod version falls outside that range.
4. A minimum-version test actually launched a newer artifact, or multiple artifacts supply the same required mod ID.
5. A fixture has the wrong checksum, loader, game version, mod ID, or unexpected embedded version.
6. Required dependencies are omitted from the release install manifest/instructions, or an optional client integration becomes a server requirement unintentionally.
7. A release artifact was rebuilt or changed after its recorded validation hash.

Parse TOML structurally, using `tomllib` on the existing Python 3.12 CI environment or an equivalent maintained parser. Use Forge's Maven version semantics for range membership, via `VersionRange` / `DefaultArtifactVersion` at the version resolved by the target loader. Do not compare version strings lexicographically, use Python packaging rules, treat a CurseForge file ID as a mod version, or implement a bespoke prerelease sorter.

Keep test helpers and dependency parsers out of the shipped mod JAR unless they are genuinely needed at runtime. Release verification must use explicit failures, not Python `assert` statements that disappear under `python -O`.

Audit all existing dependency rows with the same mechanism. The shipped 1.3.0 metadata currently includes:

| Dependency | Required | Side | Shipped range |
| --- | --- | --- | --- |
| Diegesis | Yes | Both | `[1.0.0-beta.10,1.0.0-beta.13)` |
| Patchouli | Yes | Both | `[1.20.1-85-FORGE,1.20.1-86)` |
| GeckoLib | Yes | Both | `[4.8.4,4.9)` |
| Ponder | No | Client | `[1.0.91,1.1)` |
| Flywheel | No | Client | `[1.0.5,2.0)` |
| playerAnimator | No | Client | `[1.0.2-rc1,1.0.3)` |

Also cover Forge, Minecraft, JEI, Jade, and the optional sister-mod rows already declared. This is a request to detect drift and validate the intended combinations, not to widen unrelated ranges without evidence. Pay particular attention to actual embedded qualifiers such as Patchouli's `-FORGE` suffix. Optional dependencies can still impose version constraints when installed.

### 4.3 Regression tests for this exact failure

Read the range from processed/packaged metadata, not from a test-local copy of the proposed setting. Keep an independent expected support table:

| Version supplied to Maven's parser | Shipped 1.3.0 range | Proposed maintenance range |
| --- | --- | --- |
| `1.0.0-beta.9` | Reject | Reject |
| `1.0.0-beta.10` | Accept | Accept |
| `1.0.0-beta.11` | Accept | Accept |
| `1.0.0-beta.12` | Accept | Accept |
| `1.0.0-beta.13` | Reject | Accept |
| `1.0.0-beta.14` | Reject | Reject until separately certified |
| `1.0.0-beta.100` | Reject | Reject until separately certified |
| `1.0.0-rc.1`, `1.0.0`, `1.1.0`, `2.0.0` | Reject | Reject until a deliberate policy change |

Future-version strings in this table are parser test inputs, not claims that corresponding JARs were inspected or exist.

Add negative fixtures/mutation tests showing that the checker catches the original exclusive `)` boundary, a recommended fixture beyond the range, an unexpanded placeholder, wrong side/mandatory metadata, and a mismatched embedded dependency version. One original-range fixture is sufficient; do not duplicate an entire historical mod binary in source control.

## 5. Runtime validation and acceptance matrix

Build the production candidate once against the supported API floor. Test that **same packaged JAR** with beta.10, beta.11, beta.12, and beta.13. Record its hash in every result. Compiling a different mod binary for each dependency version does not demonstrate compatibility of the release users will install.

Use Java 17, Minecraft 1.20.1, and the real 1.3.0 branch's pinned Forge version. Include all mandatory libraries at verified versions. Each case gets its own run directory/world/configuration and exactly one Diegesis version. Verify the loaded version from mod metadata/logs rather than assuming a Gradle property selected it.

### 5.1 Required cases

| Case | Required evidence |
| --- | --- |
| Each supported Diegesis beta, client | Packaged mod reaches the title screen and a test world. All four stations open through the Diegesis host and accept normal Brewing interactions. |
| Each supported Diegesis beta, dedicated server | Server reaches ready state with required libraries, without Ponder/playerAnimator or other optional client integrations. No client-class linkage failures. |
| beta.13, dedicated server plus two clients | Both clients use matching Diegesis; station opening, shared work, observer updates, and closing remain consistent. |
| Missing Diegesis / beta.9 | Expected loader rejection identifies the dependency; it is not classified as a crash regression or a passed positive case. |
| Pack includes newer sibling mods | All participating mods' required Diegesis intervals have a nonempty intersection containing the selected version. Report the exact conflicting rows when they do not. |
| Native presentation selected explicitly | Existing native controls and data behavior remain correct, with the required dependency still installed. |
| Invalid scene / injected recoverable host failure | Safe fallback, clear single diagnostic, no duplicate output or leaked session. Run separately from positive Diegesis certification. |
| Mismatched client/server library versions | Record and verify the actual connection outcome; do not assume the broad mod-side compatibility interval proves cross-version network compatibility. |

Use the existing domain tests and GameTests for Brewing invariants, but add a packaged client/server smoke path. The older core workflow only invokes development `runGameTestServer`; a successful development classpath test is not proof that the published JAR's dependency metadata is valid.

**Prevent false-positive compatibility passes:** positive Diegesis cases must assert that Diegesis actually owns the active station view and that the native fallback was not selected automatically. The existing fallback can otherwise make a broken integration appear functional. Log the requested host, effective host, station ID, loaded library version, and fallback reason in the test result.

### 5.2 Interaction and lifecycle coverage

Exercise these paths through the real adapter, not only simulated Brewing domain objects:

- **Mortar:** stage ingredients, open, grind, collect a dose, close, reopen. Check exact item counts.
- **Kettle:** preview a plan, pour, add a dose, stir, seal, reopen, and fill a bottle. Check the accepted action occurs once and quality/progress is preserved.
- **Alembic:** load a charge and coolant, operate the controls, close/reopen, and recover or collect output without changing yield rules.
- **Rack:** take/place and pack/unpack; opening and closing its view must not add a second inventory authority.
- **Child screens:** open and close the drawer, planner, recipe pages, and Notebook; return to the same authorized session without re-consuming inputs or replaying a start action.
- **Camera and input:** default close-up, instant/eye/native options, keyboard path, resize, reduced motion, and a station beside an obstruction. Return HUD and camera state on every exit.
- **Neighbor switching:** use Brewing's validated navigation. Do not accidentally enable Diegesis's independent neighbor route to bypass Brewing's target checks.
- **Interruptions:** walk out of reach, disconnect, die, change dimension, unload/break the station, reconnect, and restart the server with unfinished work. Clear view state/tickets and preserve the existing batch lifecycle.
- **Contention:** two players at one station, two claims on the same output, and a late-joining observer. Maintain single ownership and server-authoritative outcomes.

### 5.3 beta.13 protection and ticket regression tests

This is the highest-priority behavior check after metadata acceptance:

1. Open each station as a permitted non-operator. Confirm the ticket and presence checks still allow the real library session.
2. Deny use through spawn protection and a supported claim-mod fixture. Test initial opening, neighbor switching, and an already-issued ticket when permission changes before the library opens.
3. Distinguish a canceled right-click event from a `useBlock=DENY` result; preserve Brewing's existing checks during neighbor switching and verify the other entry paths. Do not assume every protection mod signals refusal in the same way.
4. Verify that a denied or timed-out open does not leave usable presence, replayable tickets, stuck HUD/camera state, active tool leases, or consumed items.
5. Replay expired and already-used tickets and send intents from a previous epoch or dimension. Require refusal without mutation.
6. Verify fallback cannot turn an authorization refusal into an operational native session. Revalidate server permission before any resumed operation.
7. Inspect the ordering of Brewing's validation, `openWhen`, and Diegesis's new Forge hook. If repeated hook calls expose non-idempotent integration behavior, fix the local lifecycle or coordinate a public upstream hook; do not suppress all protection events or invoke Diegesis internals as a shortcut.

For automated tests that intentionally omit a real network channel, clearly label that limitation. Pair them with a real client/server smoke test; do not certify connection/session behavior solely through mock-player helpers.

## 6. CI and upstream-update prevention

### 6.1 Make the verified contract a release gate

At the older inspected revision, [`core.yml:24–42`](https://github.com/otectus/ImmersiveBrewing/blob/4bd550a81e5e57ac21ca0a51f22aa49c4c5b2fe9/.github/workflows/core.yml#L24-L42) runs resource checks, a clean build, GameTests, and the existing packaged-content checker. [`integration.yml:1–18`](https://github.com/otectus/ImmersiveBrewing/blob/4bd550a81e5e57ac21ca0a51f22aa49c4c5b2fe9/.github/workflows/integration.yml#L1-L18) is manual and uses provisioned fixtures. [`tools/run_compat_matrix.py:15–24`](https://github.com/otectus/ImmersiveBrewing/blob/4bd550a81e5e57ac21ca0a51f22aa49c4c5b2fe9/tools/run_compat_matrix.py#L15-L24) covers potion/sister-mod combinations, not alternate Diegesis versions. These observations concern the older source, not an uninspected 1.3.0 workflow.

After reconciling the newer tree:

- Run contract/parser/JAR checks on every PR and release build.
- Run the supported dependency matrix for dependency or integration changes and before a release. Keep optional integration cases separate so missing optional fixtures do not prevent the mandatory-library matrix from running.
- Wire a single release-validation task/workflow to all required results. A skipped runtime case is `NOT RUN`, never `PASS`.
- Make publishing consume the validated artifact and result manifest. Select one explicit production JAR; do not rely on a wildcard that can accidentally choose a sources/dev/previous-build JAR.
- Retain logs, loaded-version inventories, test counts, candidate checksum, source SHA, effective host, and failure reasons. Include evidence for manually completed graphical checks where headless CI cannot exercise them reliably.
- An unavailable required fixture, failed download, or unavailable client test environment is a visible blocked validation result. Do not silently continue with an older cached dependency.

Keep the old fixture hash verification. Extend it to only the artifacts required by each selected matrix case; the mandatory dependency checks must not unnecessarily require every unrelated optional mod fixture.

### 6.2 Add an upstream compatibility check

Implement a repository workflow, for example `.github/workflows/dependency-canary.yml`, with manual dispatch and a six-hour schedule. This is a requested repository implementation, not a ChatGPT reminder or an automation created by this investigation.

Its job is to discover and classify new Diegesis releases promptly:

1. Query an official upstream release/file source. Include beta/prerelease files, and filter explicitly for Forge and Minecraft 1.20.1. A stable-only `latest` endpoint or an unfiltered cross-loader list is insufficient.
2. Compare the discovered file ID, embedded version, and hash with the verified fixture inventory.
3. If a new candidate exists, produce a visible failing/needs-validation check with its version, current accepted range, and recommended compatible pair. Use ordinary repository CI notifications; avoid opening duplicate issues for the same version.
4. Run static linkage/scene checks against that exact candidate. Keep the normal production metadata untouched.
5. A candidate outside the production range will predictably fail a normal packaged launch. If a runtime experiment is needed, use a clearly marked, isolated test build with only a candidate-specific metadata allowance. Never upload that exploratory artifact as the production release. After an approved source update, rebuild and validate the final production artifact normally.
6. If checks pass, prepare an ordinary reviewed dependency-update change that updates the supported fixture, range, docs, and release version together. Do not auto-widen metadata or publish on discovery alone.
7. Treat API errors/rate limiting as failed discovery, not “no updates.” Cache immutable artifacts by ID/hash, while recording when upstream discovery last succeeded.

Also perform this discovery immediately before release validation. If the newest matching dependency is excluded, require an explicit decision recorded in the release report: either certify it, or document a concrete reason for deferring it and give users an exact compatible installation. Do not ship a newly declared recommendation that the JAR itself rejects.

### 6.3 State the compatibility policy honestly

There is no safe metadata edit that guarantees compatibility with all future beta releases. Broadening the range indefinitely can exchange a clear loader refusal for linkage failures, broken station behavior, or damaged item accounting.

For the current prerelease series, maintain an explicit tested window, a pinned recommended install, and prompt upstream testing. This reduces surprise and prevents unvalidated combinations from being advertised. The window can be widened on evidence, and later changed to a stable compatibility-series policy if upstream provides a usable contract and the integration is tested against it.

Every ceiling must have an explanation: known incompatibility, prerelease validation boundary, or a documented API-major boundary. Keep “tested through” separate from “known broken from.” Do not invent a breaking change at beta.13; none was established by this investigation.

## 7. Release provenance, documentation, and user recovery

1. Make the source for the new release identifiable by a committed/tagged revision and record it in the release manifest. Include a `Build-Commit` or equivalent field in the JAR manifest for future diagnosis. Keep local development builds identifiable without blocking ordinary dirty-tree development.
2. Record the final JAR SHA-256, exact dependency file IDs/hashes, accepted ranges, loader/game versions, test results, and known limitations in `docs/reports/<maintenance-version>-dependency-compatibility.md` or the project's equivalent report.
3. Generate the dependency table used by the README, release notes, and installation guidance from the canonical contract, or validate its marked sections automatically. Inspect rendered output for clarity.
4. Remove contradictory release-state wording from the newly published changelog. The inspected 1.3.0 download page labels an available release as still in development; future release text must describe the artifact actually distributed.
5. Audit distribution dependency relations against the packaged metadata. A project-level “requires Diegesis” relation does not necessarily encode this version interval. Where the platform cannot express it, give exact recommended file links and use exact file pins in managed pack manifests.
6. Validate a clean installation using the distribution's normal dependency resolution. Inspect both client and server dependency inventories. If a launcher selects a version outside the accepted range, fix the published guidance or selection mechanism before recommending that installation path.
7. When publication is separately authorized, upload the same validated artifact, then download it through the normal distribution path and verify its checksum/metadata. Do not rebuild between testing and upload or overwrite an existing version with different bytes.

Suggested maintenance-release wording, only after validation:

> Adds support for Diegesis 1.0.0-beta.13 on Minecraft 1.20.1 Forge and retains support for beta.10–beta.12. Adds packaged dependency checks and version-matrix validation. No world migration is required.

The no-migration statement must remain true of the implemented change; remove it if the eventual patch changes saved data.

Until the maintenance release is available, the metadata-compatible recovery for **Brewing 1.3.0** is Diegesis **beta.12 for Forge 1.20.1**, [file 9658942](https://www.curseforge.com/minecraft/mc-mods/diegesis/files/9658942). Check the entire pack first: another mod may require beta.13 or later. Use the same selected Diegesis version on clients and server, remove duplicate copies, and never substitute a Fabric/NeoForge build. A downgrade is a temporary compatible-pair choice, not a universal solution for a pack with conflicting requirements. Do not instruct users to delete worlds or bypass dependency validation.

## 8. Implementation deliverables and completion criteria

Deliver the following in the actual 1.3.0-derived source tree:

1. A newly versioned, beta.13-compatible release candidate with a canonical dependency declaration and correct resource expansion.
2. A verified fixture inventory with all four supported Diegesis artifacts, independently selectable runtimes, and no accidental duplicate library loads.
3. Automated Maven-range regression tests and structural audits of the final JAR's dependency contract.
4. A static integration-reference check plus scene and lifecycle tests covering the actual adapter.
5. Packaged client/server validation for the supported window, including a positive assertion that Diegesis is active and dedicated multiplayer coverage on beta.13.
6. Release-gating CI, an upstream candidate check, and a documented process for validating and publishing dependency updates.
7. Updated installation/release guidance, exact provenance, and a concise validation report separating passed, failed, and unrun checks.

Completion requires all of the following:

- [ ] The final JAR accepts the real beta.13 artifact; the original exclusive-boundary fixture fails the new contract check.
- [ ] beta.10–beta.12 still work with that same JAR, or any necessary support change is explicitly justified and documented.
- [ ] Normal station work uses Diegesis successfully; automatic fallback cannot conceal a failing positive case.
- [ ] Protection denials and invalid sessions remain denied, without inventory mutation or a fallback bypass.
- [ ] Client, dedicated server, and two-client multiplayer checks have evidence tied to the candidate hash.
- [ ] Source properties, processed resources, packaged metadata, verified fixtures, and published recommendations agree.
- [ ] Existing tests and packaged-content checks pass; no test helpers or foreign library classes were bundled.
- [ ] The release points to its actual source commit, and publishing uses the validated bytes.
- [ ] The upstream check detects an unseen beta and reports it without silently enabling it.
- [ ] No build, game test, or compatibility scenario is described as passed solely because an older report passed it.

If the actual 1.3.0 source or a required runtime test is unavailable, report that specific blocker and keep the candidate unapproved for release. The confirmed diagnosis remains valid, but static artifact inspection alone is not enough to claim that a finished compatibility patch has been validated.

## 9. Primary references

- [Forge 1.20.1 mod metadata and dependency configuration](https://docs.minecraftforge.net/en/1.20.1/gettingstarted/modfiles/): source metadata location, Maven ranges, sides, and dependency checking.
- [Immersive Brewing 1.3.0, CurseForge file 9683340](https://www.curseforge.com/minecraft/mc-mods/immersive-brewing/files/9683340): published artifact identity and support statement. The JAR inspection and hashes above are the authoritative binary evidence used here.
- [Inspected Brewing source commit](https://github.com/otectus/ImmersiveBrewing/tree/4bd550a81e5e57ac21ca0a51f22aa49c4c5b2fe9): older 1.2.0 source; do not confuse it with the 1.3.0 release source.
- [Diegesis beta.13 source commit](https://github.com/Pocky-l/diegesis/tree/59d5ba52721f5cf0d74cad44ed36fc20fb74d0dd) and [beta.12 source commit](https://github.com/Pocky-l/diegesis/tree/bd4207f333fee1f36a63bfb5a8cf602ede67d959).
- [Diegesis dependency/public-API guidance](https://github.com/Pocky-l/diegesis/blob/59d5ba52721f5cf0d74cad44ed36fc20fb74d0dd/docs/getting-started.md): use the public `com.pockyl.diegesis.api` surface; internal packages can change between versions.
- [Diegesis installation guidance](https://github.com/Pocky-l/diegesis/blob/59d5ba52721f5cf0d74cad44ed36fc20fb74d0dd/README.md#installation): matching loader/platform and matching client/server library version for server stations.

Investigation coverage was focused on this dependency incident: the screenshot, Brewing's build/metadata/CI files at the available commit, relevant test documentation, published JAR metadata/resources and Diegesis references, selected integration bytecode, and the relevant upstream changes. This is not a full gameplay audit, a source-level review of the unavailable 1.3.0 tree, or a runtime certification of beta.13.
