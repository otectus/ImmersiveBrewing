# Releasing and updating dependencies

How a release is validated and published, and how a dependency such as Diegesis is updated. The tools named here are in
`tools/`; the workflows in `.github/workflows/`. Results of the current validation are in
[`reports/1.3.2-diegesis-beta19.md`](reports/1.3.2-diegesis-beta19.md), those of the process's first use in
[`reports/1.3.1-dependency-compatibility.md`](reports/1.3.1-dependency-compatibility.md).

## The dependency contract

| What | Where | Notes |
| --- | --- | --- |
| Accepted ranges | `gradle.properties` (`*_version_range`) | The only place they are written. `processResources` expands them into `META-INF/mods.toml`; they are task inputs, so a changed range rebuilds the processed metadata and the jar. |
| Dependency rows | `src/main/resources/META-INF/mods.toml` | One row per dependency: mandatory flag, ordering, side, the range placeholder. |
| Fixtures and policy | `tools/compat-fixtures.json` | Exact test files (SHA-256, embedded version, loader, game version, roles), the policy every packaged row must follow (mandatory, side, ordering, the reason for each ceiling, Diegesis's independent support table), the loader's range implementation, the Forge installer and where the canary looks upstream. |
| Install table | `README.md`, between the `dependency-contract` markers | Generated: `python3 tools/dependency_contract.py install-manifest --write-readme`. Every release audit checks it. |

Fixture roles: `compile` (the API floor the code is built against), `minimum`, `supported` (the certified window, every
one of them exercised by the matrix), `recommended` (the one file release instructions name; exactly one per required
library), `runtime` (the default development runtime), `negative` (must be refused by the loader), `compat-local`
(optional mods provisioned in `libs/`, never downloaded). A newly discovered file is never added to `supported` without
the procedure below.

Diegesis is compiled against the floor (`diegesis_compile_curse_file`) and run against one certified file
(`diegesis_runtime_curse_file`, or `-PdiegesisRuntime=<fixture id, embedded version or CurseForge file id>` for a matrix
case). The selection replaces the runtime jar; `verifyDependencyGraph` fails if any class path carries a second Diegesis.

## Support policy

For the Diegesis prerelease series the release accepts an explicit, tested window: every supported file has been run
with the release jar, and nothing newer is accepted until it has been. There is no metadata that is safe for all future
betas: an open range trades a clear loader refusal for linkage failures or broken stations. Every ceiling in the policy
says why it is there, such as a known incompatibility, a validation boundary (Diegesis: "tested through 1.0.0-beta.19.4";
nothing is known to break later), a tested release line, the game version or an API-major boundary. "Tested through" and
"known broken from" are kept apart. When
upstream offers a stable compatibility series, the policy can move to that series once it is tested.

A floor is raised when the code needs it, never for tidiness: Diegesis's is beta.15 because `DiegesisClient.addBehavior`
begins there and because the library's own network protocol changed with it (3; beta.10 to beta.14 speak 2), so no server
could mix the two sides of that line anyway. Upstream releases often (ten files for Forge 1.20.1 from 20 to 25
November 2026), so the closed ceiling needs the canary and prompt certification to stay useful to packs.

## Checks

| Command | Proves | Runs in |
| --- | --- | --- |
| `gradlew-quiet.sh $P build` | JUnit; `verifyDependencyGraph`; `testDependencyContract` (the checker's own regression and mutation tests: the shipped 1.3.0 range must fail); `verifyDependencyContract` (`check_release.py --jar` on the final jar) | `core.yml`, every push and pull request |
| `python3 tools/check_release.py --jar <jar> [--release]` | Locales, no test code or tooling shipped, presentation assets, the packaged dependency rows against `gradle.properties` and the policy (Forge's own range semantics), the install manifest, the README table; with `--release`, a committed unmodified source tree and release notes that describe a release | `core.yml`, `release.yml` |
| `python3 tools/dependency_contract.py fixtures --fetch` | Every downloadable fixture is exactly the recorded file (hash), a Forge mod for Minecraft 1.20.1 with the recorded mod id and embedded version | `core.yml` |
| `python3 tools/check_linkage.py --jar <jar> --fixtures supported negative` | Every Diegesis class, field and method the jar uses resolves with its descriptor and static-ness, publicly, in each supported file (the negative file's problems are listed for information; until 1.3.2 the checker could not see a missing method at all, `tools/tests/test_check_linkage.py`); implemented interfaces are complete; no callback implemented at the floor was removed; no impl/platform/mixin package or reflective name | `core.yml`, the canary |
| `python3 tools/run_dependency_matrix.py [--accept-eula] [case ...]` | The runtime matrix on the one candidate jar (below) | `dependency-matrix.yml`, `release.yml` |
| `python3 tools/dependency_canary.py` | No unseen Diegesis file for Forge 1.20.1 upstream | `dependency-canary.yml` (every six hours), `release.yml` |

Range questions are answered by `tools/contract/MavenRangeOracle.java`, run on the maven-artifact and commons-lang3 jars the
target loader resolves (pinned by hash in the manifest; the oracle refuses to run on another maven-artifact version), so
membership is decided exactly as FML decides it: never by string comparison, Python version rules or CurseForge file ids.
TOML is parsed structurally with `tomllib`. Every check reports explicit failures; none relies on Python `assert`.

### The runtime matrix

`tools/run_dependency_matrix.py --list` shows the cases. A case that starts the game gets its own directory under
`build/dependency-matrix/`, with exactly one Diegesis in each game instance (none in the `-without-diegesis` cases). Every
case records the candidate's SHA-256 (and, when its clients play the smoke agent, the agent's), and ends PASS, FAIL, NOT
RUN (skipped: never a pass) or BLOCKED (an unavailable fixture or environment). Results for other bytes are discarded.

- `gametest-<v>`: the GameTests with Diegesis `<v>`; the inventory GameTest fails unless the loader really loaded `<v>`.
  These run the development classes (compiled once against the floor), not the packaged jar, in a fresh flat world
  (`prepareGameTestWorld`). `gametest-without-diegesis` runs them with `-PnoDiegesis`: Diegesis is optional, the GameTests that
  need it are not registered (`DiegesisGameTests`), and the inventory GameTest fails if any Diegesis was loaded.
- `server-<v>`: a production Forge server (from the pinned installer) with the packaged jar, Diegesis `<v>`, Patchouli and
  GeckoLib only; `/forge mods` must list exactly those versions, the server-side report must run, no linkage error.
- `server-without-diegesis`: the same production server without Diegesis must start with exactly the packaged jar, Patchouli
  and GeckoLib (Diegesis is optional on both sides since 1.3.2; before, this case expected the loader to refuse).
- `server-reject-<negative>`: the loader must refuse with FML's own dependency report naming diegesis, the packaged range and
  the version it found; a crash is not the expected refusal. An optional dependency's range still holds when it is installed.
- `client-<v>`, `client-nativehost-<v>`, `client-keyboard-<v>`, `client-accessible-<v>`, `client-keyboard-closeup-<v>`: a
  production client (the packaged jar and the reobfuscated smoke agent) plays the walkthrough. In `client-<v>` Diegesis must
  own the Mortar, Kettle, Alembic and Rack views (confirmed by the server, no fallback taken), so the native fallback can not
  pass for a working integration, and the host's edges are played (`HostEdgeChecks`: the drawer, planner, JEI pages and
  Notebook over every station's view, a view opened again while its camera flies back, a station shared with another player,
  another mod taking the use event, no clear way to the shot); the next three are the built-in host chosen explicitly, eye
  level with keyboard-only play, and reduced motion, where the native host must present every station; the last is
  keyboard-only play in the Diegesis host. Each station records the requested and effective host, the station id, the loaded
  library version and any fallback reason. `client-without-diegesis` plays the same walkthrough on a production client without
  Diegesis: the native host must present every station as the host (nothing asked for the library, no fallback taken), and the
  see-through hints of every kind of item are Brewing's own.
- `multiplayer-<v>`: a dedicated server and two production clients: an operator brewer and a late-joining observer who is
  not one; spawn protection, shared stations, contention for one rack position and the paddle, observer updates.
- `multiplayer-without-diegesis`, `multiplayer-mixed-<v>`, `optional-client-<v>-server-none`: Diegesis is optional on both sides.
  The same two-player script with Diegesis nowhere, then on the server and the brewer but not the observer, and a client with it
  joining a server without it. Each client's views must be the Diegesis host's exactly when it and the server have it (the runner
  tells the agent when the server has none), the native host's otherwise, with no fallback taken; the server without it must say
  that it presents every view natively, and every client must have loaded exactly the Diegesis (or none) the case gave it.
- `mismatch-...`: client and server with different Diegesis files; the connection outcome is recorded (the mods.toml
  interval says nothing about network compatibility).
- `ponder-client-only-<v>`: a client with the optional Ponder against a server without it; the outcome is recorded (Ponder
  1.0.91's own channel refuses it, so the two-client case gives its clients JEI, Jade and playerAnimator only).
- `pack-intersection`: every Diegesis row declared by any jar in the pack contains the selected version; conflicting rows are
  reported exactly as declared.
- `hostfailure-dev`: a development client with the Mortar's scene broken: native fallback, the reason stated, one diagnostic
  and one fallback line each time the Mortar's view is presented, no session left, the walkthrough's outputs still exact; then
  the library failing in the middle of a Kettle view: the view, the bottle in hand and the batch go on under the native camera.
  Kept apart from the positive certification.
- `upstream-discovery`: the canary; an unseen file needs a recorded decision (`--defer-upstream "<reason>"`).

Dedicated-server cases need `--accept-eula` (or `IB_ACCEPT_MINECRAFT_EULA=true`; in CI the repository variable of that
name): running a Minecraft server accepts the [Minecraft EULA](https://aka.ms/MinecraftEULA), which the script never does
on its own. Client cases need a display; under Hyprland the script floats and sizes only its own client windows. A client
window that is hidden (another workspace) or covered gets almost no frames, and its walkthrough stalls, so on a desktop in
use pass `--headless` (or `IB_HEADLESS_CLIENTS=true`): every client then runs inside gamescope's headless backend, with
nothing on the desktop and a steady frame rate. Each client case records which display it used.

## Updating a dependency (a new Diegesis beta)

1. **Discovery.** The canary reports an unseen file: its version, the packaged range, the recommended pair and a static
   linkage check against that exact file. Nothing has been accepted.
2. **Static checks.** `python3 tools/check_linkage.py --jar <jar> --diegesis <the new file>`; read the upstream changelog and
   the diff of `com.pockyl.diegesis.api` and of the open path (`StationManager`) between the two tags.
3. **Optional runtime experiment.** An isolated build: `-PdiegesisCandidate=<CurseForge file id, or modrinth:<version id>>
   -PdiegesisCandidateVersion=<the embedded version>`. Its metadata admits exactly the certified window plus that one version, its jar is classified
   `candidate-diegesis-<v>` and marked `Candidate-Build`, and every release check refuses it. It is never uploaded.
4. **Certify.** In one reviewed change: add the fixture (hash, embedded version, roles) to `tools/compat-fixtures.json`,
   move `recommended`/`runtime` if it becomes the recommended file, widen `diegesis_version_range`, update the policy's
   `expectedMembership` and `ceiling` and the support table in `tools/tests/test_dependency_contract.py` (deliberately
   independent of the property), bump `mod_version`, regenerate the README table, write the CHANGELOG section.
5. **Validate** the new candidate with the whole matrix, then release it as below. Never edit a published jar, never give
   new bytes an existing version, and never widen metadata or publish on discovery alone.

## Releasing

1. Commit (and tag) the release revision. A release jar must come from a committed, unmodified tree: its manifest records
   `Build-Commit` and `Build-Tree` (development builds say `modified` and stay identifiable).
2. Run `release.yml` (`publish` off). It builds the candidate once, runs `check_release.py --release`, upstream discovery,
   the whole matrix with `--require-all`, and writes `release-manifest.json` (SHA-256, provenance, contract, every case's
   status, `approved`) and `install-manifest.json`. Archives are reproducible (a rebuild of the same revision with the same
   toolchain gave the same SHA-256 here), but the record names exactly one file and publishing accepts only that one.
3. Graphical checks that headless runs can not settle (moving video, shaders, latency) are recorded with their evidence in
   the release report; an unrun check is listed as not run.
4. If the newest upstream file is excluded, the report says why (the deferral reason) and names the exact compatible
   installation.
5. Run `release.yml` with `publish` on. The protected job checks the bytes against the record (`verify-release`), uploads
   them with the CHANGELOG section as notes and the relations from the install manifest, then downloads the published file
   through the distribution and compares its SHA-256 and manifest. CurseForge relations can say only "requires Patchouli" or
   "Diegesis is optional", so the notes list the exact accepted ranges and recommended files; packs should pin exact files.
6. Check a clean installation through the distribution's own dependency resolution on a client and a server. If a launcher
   picks a version outside the accepted range, fix the guidance or the selection before recommending that path.

## When Forge refuses a Diegesis

"Mod immersive_brewing only supports diegesis …" (1.3.2; Diegesis is optional, so its range is checked only where it is
installed, and FML logs "Unsupported installed optional dependencies") or, from 1.3.0, "Mod immersive_brewing requires diegesis
…" is a dependency refusal before the game starts, not a crash or damaged world. Install the recommended Diegesis from the
README table, the same file on the server and every client that has it, one copy, the Forge 1.20.1 build (never Fabric or
NeoForge), or, from 1.3.2, leave Diegesis out. For Immersive Brewing 1.3.2 that is Diegesis 1.0.0-beta.19.4
([file 9823842](https://www.curseforge.com/minecraft/mc-mods/diegesis/files/9823842)), for 1.3.0 Diegesis 1.0.0-beta.12
([file 9658942](https://www.curseforge.com/minecraft/mc-mods/diegesis/files/9658942)); check the whole pack first, as another
mod may need a newer Diegesis, in which case update Immersive Brewing instead. Never delete worlds or bypass dependency
checks.
