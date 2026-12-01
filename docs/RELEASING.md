# Releasing and updating dependencies

How a release is validated and published, and how dependencies are verified. The tools named here are in
`tools/`; the workflows in `.github/workflows/`.

## The dependency contract

| What | Where | Notes |
| --- | --- | --- |
| Accepted ranges | `gradle.properties` (`*_version_range`) | The only place they are written. `processResources` expands them into `META-INF/mods.toml`; they are task inputs, so a changed range rebuilds the processed metadata and the jar. |
| Dependency rows | `src/main/resources/META-INF/mods.toml` | One row per dependency: mandatory flag, ordering, side, the range placeholder. |
| Fixtures and policy | `tools/compat-fixtures.json` | Exact test files (SHA-256, embedded version, loader, game version, roles), the policy every packaged row must follow (mandatory, side, ordering, the reason for each ceiling), the loader's range implementation, and the Forge installer. |
| Install table | `README.md`, between the `dependency-contract` markers | Generated: `python3 tools/dependency_contract.py install-manifest --write-readme`. Every release audit checks it. |

Fixture roles: `compile` (the API floor the code is built against), `minimum`, `supported` (the certified window),
`recommended` (the one file release instructions name; exactly one per required library), `runtime` (the default
development runtime), `negative` (must be refused by the loader), `compat-local` (optional mods provisioned in `libs/`,
never downloaded).

## Support policy

Every ceiling in the policy says why it is there, such as a known incompatibility, a tested release line, the game
version or an API-major boundary. "Tested through" and "known broken from" are kept apart.

## Checks

| Command | Proves | Runs in |
| --- | --- | --- |
| `gradlew-quiet.sh $P build` | JUnit; `verifyDependencyGraph`; `testDependencyContract` (the checker's own regression and mutation tests); `verifyDependencyContract` (`check_release.py --jar` on the final jar) | `core.yml`, every push and pull request |
| `python3 tools/check_release.py --jar <jar> [--release]` | Locales, no test code or tooling shipped, presentation assets, the packaged dependency rows against `gradle.properties` and the policy (Forge's own range semantics), the install manifest, the README table; with `--release`, a committed unmodified source tree and release notes that describe a release | `core.yml`, `release.yml` |
| `python3 tools/dependency_contract.py fixtures --fetch` | Every downloadable fixture is exactly the recorded file (hash), a Forge mod for Minecraft 1.20.1 with the recorded mod id and embedded version | `core.yml` |
| `python3 tools/run_dependency_matrix.py [--accept-eula] [case ...]` | The runtime matrix on the one candidate jar (below) | `dependency-matrix.yml`, `release.yml` |

Range questions are answered by `tools/contract/MavenRangeOracle.java`, run on the maven-artifact and commons-lang3 jars the
target loader resolves (pinned by hash in the manifest; the oracle refuses to run on another maven-artifact version), so
membership is decided exactly as FML decides it: never by string comparison, Python version rules or CurseForge file ids.
TOML is parsed structurally with `tomllib`. Every check reports explicit failures; none relies on Python `assert`.

### The runtime matrix

`tools/run_dependency_matrix.py --list` shows the cases. A case that starts the game gets its own directory under
`build/dependency-matrix/`. Every case records the candidate's SHA-256 (and, when its clients play the smoke agent, the
agent's), and ends PASS, FAIL, NOT RUN (skipped: never a pass) or BLOCKED (an unavailable fixture or environment).
Results for other bytes are discarded.

- `gametest`: the GameTests in a fresh flat world (`prepareGameTestWorld`); the inventory GameTest writes the mods the
  server really loaded.
- `server`: a production Forge server (from the pinned installer) with the packaged jar, Patchouli and GeckoLib only;
  `/forge mods` must list exactly those versions, the server-side report must run, no linkage error.
- `client`, `client-keyboard`, `client-accessible`, `client-keyboard-closeup`: a production client (the packaged jar and
  the reobfuscated smoke agent) plays the walkthrough and the edge checks (`HostEdgeChecks`: the drawer, planner, JEI pages
  and Notebook over every station's view, and see-through hints of every kind of item).
- `multiplayer`: a dedicated server and two production clients: an operator brewer and a late-joining observer who is not
  one; spawn protection, shared stations, contention for one rack position and the paddle, observer updates.
- `ponder-client-only`: a client with the optional Ponder against a server without it; the outcome is recorded (Ponder
  1.0.91's own channel refuses it, so the two-client case gives its clients JEI, Jade and playerAnimator only).
- `pack-intersection`: every dependency row declared by any jar in the pack contains the selected version; conflicting
  rows are reported exactly as declared.

Dedicated-server cases need `--accept-eula` (or `IB_ACCEPT_MINECRAFT_EULA=true`; in CI the repository variable of that
name): running a Minecraft server accepts the [Minecraft EULA](https://aka.ms/MinecraftEULA), which the script never does
on its own. Client cases need a display; under Hyprland the script floats and sizes only its own client windows. A client
window that is hidden (another workspace) or covered gets almost no frames, and its walkthrough stalls, so on a desktop in
use pass `--headless` (or `IB_HEADLESS_CLIENTS=true`): every client then runs inside gamescope's headless backend, with
nothing on the desktop and a steady frame rate. Each client case records which display it used.

## Releasing

1. Commit (and tag) the release revision. A release jar must come from a committed, unmodified tree: its manifest records
   `Build-Commit` and `Build-Tree` (development builds say `modified` and stay identifiable).
2. Run `release.yml` (`publish` off). It builds the candidate once, runs `check_release.py --release`,
   the whole matrix with `--require-all`, and writes `release-manifest.json` (SHA-256, provenance, contract, every case's
   status, `approved`) and `install-manifest.json`. Archives are reproducible (a rebuild of the same revision with the same
   toolchain gave the same SHA-256 here), but the record names exactly one file and publishing accepts only that one.
3. Graphical checks that headless runs can not settle (moving video, shaders, latency) are recorded with their evidence in
   the release report; an unrun check is listed as not run.
4. Run `release.yml` with `publish` on. The protected job checks the bytes against the record (`verify-release`), uploads
   them with the CHANGELOG section as notes and the relations from the install manifest, then downloads the published file
   through the distribution and compares its SHA-256 and manifest. CurseForge relations name projects, not versions, so the
   notes list the exact accepted ranges and recommended files; packs should pin exact files.
5. Check a clean installation through the distribution's own dependency resolution on a client and a server. If a launcher
   picks a version outside the accepted range, fix the guidance or the selection before recommending that path.
