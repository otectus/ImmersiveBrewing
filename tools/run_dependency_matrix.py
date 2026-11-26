#!/usr/bin/env python3
"""The Diegesis compatibility matrix for one release candidate (handoff section 5; docs/RELEASING.md).

The candidate is the jar already built in build/libs: it is never rebuilt here, and every result records its SHA-256.
Cases, generated from tools/compat-fixtures.json:

  gametest-<v>                GameTests (development classes compiled once against the API floor) with Diegesis <v>
  gametest-without-diegesis   the GameTests without Diegesis (-PnoDiegesis): it is optional; its own tests are not registered
  server-<v>                  production dedicated server: the packaged jar, Diegesis <v>, the required libraries only
  server-reject-<v>           production server with a negative fixture: the loader must refuse it, naming diegesis
  server-without-diegesis     production server without Diegesis: it must start and load the packaged jar (Diegesis is optional)
  client-<v>                  production client: the packaged jar and the smoke agent's walkthrough with Diegesis <v>;
                              Diegesis must own every station's view (the native fallback can not pass)
  client-without-diegesis     the same walkthrough on a production client without Diegesis: the native host presents every view
  client-nativehost-<v>       the same walkthrough with the native host selected explicitly
  client-keyboard-closeup-<v> the same walkthrough played by keyboard only in the Diegesis host
  multiplayer-<v>             production server and two production clients (a brewer, a late-joining observer)
  multiplayer-without-diegesis  the same with no Diegesis on the server or either client: every view is the native host's
  multiplayer-mixed-<v>       a server with Diegesis <v>, a brewer with it and an observer without it, working together
  optional-client-<v>-server-none  a client with Diegesis <v> on a server without it: it joins, and the native host presents
  mismatch-...                client and server with different Diegesis files: the connection outcome is recorded
  pack-intersection           every Diegesis interval declared in a pack contains the selected version
  hostfailure-dev             an invalid scene, then a library failure in the middle of a view, injected in a development client
  upstream-discovery          tools/dependency_canary.py: an unseen upstream file needs a recorded decision

Each case gets its own directory under build/dependency-matrix/<case>/ and exactly one Diegesis. Status is PASS, FAIL,
NOT RUN (skipped, never a pass) or BLOCKED (a fixture or environment was unavailable). Server cases need --accept-eula
(or IB_ACCEPT_MINECRAFT_EULA=true): running a Minecraft server means accepting the Minecraft EULA, which this script
never does on its own. Usage:

  run_dependency_matrix.py --list
  run_dependency_matrix.py [--accept-eula] [case ...]      (default: every case)
"""
from __future__ import annotations

import argparse
import json
import os
import re
import shutil
import signal
import subprocess
import sys
import threading
import time
from dataclasses import dataclass, field
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / 'tools'))
import dependency_contract as contract  # noqa: E402
import prod_env  # noqa: E402

OUT = ROOT / 'build/dependency-matrix'
# Case kinds whose clients load the packaged smoke agent jar (the development smoke run compiles the agent from source).
AGENT_KINDS = frozenset({'client', 'multiplayer', 'mismatch', 'ponder-probe', 'optional-probe'})
QUIET = Path('/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh')
LINKAGE = re.compile(r'NoClassDefFoundError|ClassNotFoundException|NoSuchMethodError|NoSuchFieldError|AbstractMethodError|'
                     r'IncompatibleClassChangeError|Attempted to load class .* for invalid dist|LinkageError')
PORT_BASE = 25700


@dataclass
class Case:
    name: str
    kind: str
    required: bool
    diegesis: dict | None = None
    variant: str | None = None
    other: dict | None = None
    note: str = ''
    # Multiplayer cases: the Diegesis fixture (or None, no Diegesis) of each client role whose differs from the server's.
    clients: dict | None = None


@dataclass
class Result:
    status: str
    reason: str = ''
    evidence: dict = field(default_factory=dict)


def fixtures_by_role(manifest, mod, role):
    return [f for f in manifest['fixtures'] if f['modId'] == mod and role in f.get('roles', [])]


def build_cases(manifest) -> dict[str, Case]:
    supported = fixtures_by_role(manifest, 'diegesis', 'supported')
    recommended = fixtures_by_role(manifest, 'diegesis', 'recommended')[0]
    cases: list[Case] = []
    cases += [Case(f'gametest-{f["version"]}', 'gametest', True, f) for f in supported]
    # Diegesis is optional on both sides (1.3.2): without it the mod loads and every view is the native host's.
    cases.append(Case('gametest-without-diegesis', 'gametest', True, None))
    cases += [Case(f'server-{f["version"]}', 'server', True, f) for f in supported]
    cases += [Case(f'server-reject-{f["version"]}', 'server-reject', True, f) for f in fixtures_by_role(manifest, 'diegesis', 'negative')]
    cases.append(Case('server-without-diegesis', 'server', True, None))
    cases += [Case(f'client-{f["version"]}', 'client', True, f) for f in supported]
    cases.append(Case('client-without-diegesis', 'client', True, None))
    cases.append(Case(f'client-nativehost-{recommended["version"]}', 'client', True, recommended, variant='nativehost'))
    # Eye level with keyboard-only play, and reduced motion (an instant cut): both presented by the built-in host.
    cases.append(Case(f'client-keyboard-{recommended["version"]}', 'client', True, recommended, variant='keyboard'))
    cases.append(Case(f'client-accessible-{recommended["version"]}', 'client', True, recommended, variant='accessible'))
    # Keyboard-only play in the default close-up, so in the Diegesis host.
    cases.append(Case(f'client-keyboard-closeup-{recommended["version"]}', 'client', True, recommended, variant='keyboard_closeup'))
    cases.append(Case(f'multiplayer-{recommended["version"]}', 'multiplayer', True, recommended))
    # Diegesis is optional on both sides (1.3.2): two players without it anywhere, players with and without it together, and a
    # client with it on a server without it. Each client's views are the Diegesis host's exactly when it and the server have it.
    cases.append(Case('multiplayer-without-diegesis', 'multiplayer', True, None))
    cases.append(Case(f'multiplayer-mixed-{recommended["version"]}', 'multiplayer', True, recommended, clients={'observer': None},
                      note='the observer has no Diegesis'))
    cases.append(Case(f'optional-client-{recommended["version"]}-server-none', 'optional-probe', True, None,
                      clients={'probe': recommended}))
    older = [f for f in supported if f is not recommended]
    if older:
        cases.append(Case(f'mismatch-client-{older[-1]["version"]}-server-{recommended["version"]}', 'mismatch', False, recommended,
                          other=older[-1], note='records the outcome; the mods.toml interval says nothing about network compatibility'))
    cases.append(Case(f'ponder-client-only-{recommended["version"]}', 'ponder-probe', False, recommended,
                      note='records whether a client with the optional Ponder joins a server without it'))
    cases.append(Case('pack-intersection', 'pack', True, recommended))
    cases.append(Case('hostfailure-dev', 'dev-smoke', True, recommended, variant='hostfailure',
                      note='development client; kept apart from the positive certification'))
    cases.append(Case('upstream-discovery', 'canary', True))
    return {c.name: c for c in cases}


# ---------------------------------------------------------------------------------------------------------------------
# Processes
# ---------------------------------------------------------------------------------------------------------------------

class Console:
    """A server process whose output is collected line by line, with a held stdin for console commands."""

    def __init__(self, command, cwd: Path, log: Path):
        self.lines: list[str] = []
        self.log = log.open('w', encoding='utf-8')
        self.process = subprocess.Popen(command, cwd=cwd, stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                                        text=True, encoding='utf-8', errors='replace', bufsize=1)
        self.reader = threading.Thread(target=self._read, daemon=True)
        self.reader.start()

    def _read(self):
        for line in self.process.stdout:
            self.lines.append(line.rstrip('\n'))
            self.log.write(line)
            self.log.flush()

    def wait_for(self, pattern: str, timeout: float, start: int = 0) -> re.Match | None:
        rx = re.compile(pattern)
        deadline = time.time() + timeout
        seen = start
        while time.time() < deadline:
            while seen < len(self.lines):
                match = rx.search(self.lines[seen])
                seen += 1
                if match:
                    return match
            if self.process.poll() is not None and seen >= len(self.lines):
                self.reader.join(timeout=5)
                if seen >= len(self.lines):
                    return None
            time.sleep(0.2)
        return None

    def command(self, text: str) -> int:
        mark = len(self.lines)
        if self.process.poll() is None:
            try:
                self.process.stdin.write(text + '\n')
                self.process.stdin.flush()
            except (BrokenPipeError, OSError):
                pass
        return mark

    def stop(self, timeout: float = 90) -> int:
        if self.process.poll() is None:
            self.command('stop')
            try:
                self.process.wait(timeout=timeout)
            except subprocess.TimeoutExpired:
                self.process.kill()
                self.process.wait()
        self.reader.join(timeout=10)
        self.log.close()
        return self.process.returncode


def monitor_origin() -> tuple[int, int]:
    """The focused monitor's top-left corner in Hyprland's layout coordinates (0, 0 elsewhere)."""
    if not shutil.which('hyprctl'):
        return 0, 0
    try:
        monitors = json.loads(subprocess.run(['hyprctl', 'monitors', '-j'], capture_output=True, text=True, timeout=10).stdout or '[]')
    except (subprocess.TimeoutExpired, json.JSONDecodeError):
        return 0, 0
    focused = next((mon for mon in monitors if mon.get('focused')), monitors[0] if monitors else None)
    return (focused['x'], focused['y']) if focused else (0, 0)


def float_window(pid: int, width=1280, height=960, stop: threading.Event | None = None, at: tuple[int, int] | None = None):
    """Hyprland only: floats and sizes exactly the window of this PID (never another window), as tools/run_smoke_matrix.sh does;
    {@code at} places it, so two clients side by side are never covered (a covered client gets no frames and stalls)."""
    if not shutil.which('hyprctl'):
        return
    for _ in range(600):
        if stop is not None and stop.is_set():
            return
        try:
            clients = json.loads(subprocess.run(['hyprctl', 'clients', '-j'], capture_output=True, text=True, timeout=10).stdout or '[]')
        except (subprocess.TimeoutExpired, json.JSONDecodeError):
            clients = []
        mine = [c for c in clients if c.get('pid') == pid]
        if mine:
            c = mine[0]
            placed = at is None or c.get('at') == [at[0], at[1]]
            if not (c.get('floating') and not c.get('fullscreen') and c.get('size') == [width, height] and placed):
                dispatches = [f'hl.dsp.window.fullscreen({{ action = "unset", window = "pid:{pid}" }})',
                              f'hl.dsp.window.float({{ action = "enable", window = "pid:{pid}" }})',
                              f'hl.dsp.window.resize({{ x = {width}, y = {height}, relative = false, window = "pid:{pid}" }})']
                if at is not None:
                    dispatches.append(f'hl.dsp.window.move({{ x = {at[0]}, y = {at[1]}, relative = false, window = "pid:{pid}" }})')
                for dispatch in dispatches:
                    subprocess.run(['hyprctl', 'dispatch', dispatch], capture_output=True, timeout=10)
        time.sleep(1)


def gamescope_prefix(width: str, height: str) -> list[str]:
    """gamescope's headless backend: a nested compositor with its own XWayland and no output, so a client renders at a steady
    rate whatever the desktop shows (on the desktop, a hidden or covered client window gets almost no frames and stalls)."""
    return ['gamescope', '--backend', 'headless', '-w', width, '-h', height, '-W', width, '-H', height, '-r', '60', '--']


def gradle(args: list[str], log: Path, prefix: list[str] = ()) -> int:
    command = [str(QUIET), str(ROOT)] + args if QUIET.exists() else [str(ROOT / 'gradlew'), '--no-daemon'] + args
    command = list(prefix) + command
    with log.open('w') as out:
        return subprocess.run(command, cwd=ROOT, stdout=out, stderr=subprocess.STDOUT).returncode


# ---------------------------------------------------------------------------------------------------------------------
# Environments
# ---------------------------------------------------------------------------------------------------------------------

class Matrix:
    def __init__(self, accept_eula: bool, headless: bool = False):
        self.headless = headless
        self.manifest = contract.load_manifest()
        self.props = contract.load_properties()
        self.accept_eula = accept_eula
        self.candidate = ROOT / 'build/libs' / f'{self.props["mod_archive"]}-{self.props["mod_version"]}.jar'
        agents = sorted((ROOT / 'build/test-agents').glob('*-smoketest-agent.jar'))
        self.agent = agents[-1] if agents else None
        self.candidate_sha = contract.sha256_file(self.candidate) if self.candidate.is_file() else None
        self.port = PORT_BASE

    def fixture(self, mod: str, role='recommended') -> dict:
        return fixtures_by_role(self.manifest, mod, role)[0]

    def jar(self, fixture: dict) -> Path:
        return contract.fetch_fixture(fixture)

    def required_libraries(self, diegesis: dict | None) -> list[Path]:
        jars = [self.jar(self.fixture('patchouli')), self.jar(self.fixture('geckolib'))]
        return jars + ([self.jar(diegesis)] if diegesis else [])

    def client_libraries(self, diegesis: dict, ponder: bool = True) -> list[Path]:
        optional = ('jei', 'jade', 'ponder', 'flywheel', 'playeranimator') if ponder else ('jei', 'jade', 'playeranimator')
        return self.required_libraries(diegesis) + [self.jar(self.fixture(mod)) for mod in optional]

    def fresh(self, name: str) -> Path:
        d = OUT / name
        if d.exists():
            shutil.rmtree(d)
        d.mkdir(parents=True)
        return d

    def next_port(self) -> int:
        self.port += 1
        return self.port

    # ---- servers ----

    def server_dir(self, d: Path, mods: list[Path], port: int, spawn_protection: int = 0) -> Path:
        base = prod_env.install_server(self.manifest)
        server = d / 'server'
        (server / 'mods').mkdir(parents=True)
        (server / 'libraries').symlink_to(base / 'libraries')
        (server / 'eula.txt').write_text('# Accepted for this automated test server by --accept-eula '
                                         '(tools/run_dependency_matrix.py; https://aka.ms/MinecraftEULA)\neula=true\n')
        layers = ('{"layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:dirt","height":2},'
                  '{"block":"minecraft:grass_block","height":1}],"biome":"minecraft:plains"}')
        properties = {'server-port': port, 'online-mode': 'false', 'level-type': 'minecraft\\:flat', 'generator-settings': layers,
                      'difficulty': 'peaceful',
                      'spawn-protection': spawn_protection, 'gamemode': 'creative', 'generate-structures': 'false',
                      'spawn-monsters': 'false', 'spawn-animals': 'false', 'view-distance': 6, 'simulation-distance': 6,
                      'motd': 'Immersive Brewing dependency matrix', 'max-players': 4, 'enforce-secure-profile': 'false'}
        (server / 'server.properties').write_text(''.join(f'{k}={v}\n' for k, v in properties.items()))
        for jar in mods:
            shutil.copy2(jar, server / 'mods' / jar.name)
        return server

    def start_server(self, server: Path, d: Path) -> Console:
        return Console(prod_env.server_command(server, self.manifest), server, d / 'server-console.log')

    @staticmethod
    def server_inventory(lines: list[str]) -> list[dict]:
        """The mods a production server loaded, from Forge's own '/forge mods' listing ('• locator file : modid (version) - n')."""
        out = []
        for line in lines:
            m = re.match(r'\W*\S+ (\S+\.jar) : ([a-z0-9_.-]+) \(([^)]*)\) - \d+', line.strip())
            if m:
                out.append({'file': m.group(1), 'modId': m.group(2), 'version': m.group(3)})
        return out

    # ---- clients ----

    def client(self, d: Path, name: str, mods: list[Path], username: str, props: dict[str, str], extra=(), window='1280x960', at=None):
        base = prod_env.install_client(self.manifest)
        game = d / name
        (game / 'mods').mkdir(parents=True)
        for jar in mods:
            shutil.copy2(jar, game / 'mods' / jar.name)
        # Options a fresh launcher profile would ask about interactively.
        (game / 'options.txt').write_text('onboardAccessibility:false\npauseOnLostFocus:false\nskipMultiplayerWarning:true\n'
                                          'joinedFirstServer:true\ntutorialStep:none\nguiScale:2\nrenderDistance:6\n'
                                          'narrator:0\nfullscreen:false\n')
        width, height = window.split('x')
        command = prod_env.client_command(base, self.manifest, game, username, props, ['--width', width, '--height', height] + list(extra))
        if self.headless:
            command = gamescope_prefix(width, height) + command
        log = (d / f'{name}.log').open('w')
        # Headless clients get their own session, so a kill reaches the game gamescope started as well.
        process = subprocess.Popen(command, cwd=game, stdout=log, stderr=subprocess.STDOUT, start_new_session=self.headless)
        stop = threading.Event()
        if not self.headless:
            threading.Thread(target=float_window, args=(process.pid, int(width), int(height), stop, at), daemon=True).start()
        return process, stop, log

    def kill(self, process: subprocess.Popen) -> None:
        if self.headless:
            try:
                os.killpg(process.pid, signal.SIGKILL)
                return
            except ProcessLookupError:
                pass
        process.kill()

    def display(self) -> bool:
        if self.headless:
            return shutil.which('gamescope') is not None
        return bool(os.environ.get('DISPLAY') or os.environ.get('WAYLAND_DISPLAY'))

    def display_kind(self) -> str:
        return 'gamescope headless' if self.headless else 'desktop'


# ---------------------------------------------------------------------------------------------------------------------
# Case runners
# ---------------------------------------------------------------------------------------------------------------------

def run_gametest(m: Matrix, case: Case) -> Result:
    v = case.diegesis['version'] if case.diegesis else None
    d = m.fresh(case.name)
    work = ROOT / 'run-gametest/diegesis' / (v or 'none')
    if work.exists():
        shutil.rmtree(work)
    work.mkdir(parents=True)
    selection = f'-PdiegesisRuntime={v}' if v else '-PnoDiegesis'
    code = gradle(['runGameTestServer', selection, f'-PgameTestDirectory={work}'], d / 'gradle.log')
    latest = work / 'logs/latest.log'
    text = latest.read_text(errors='replace') if latest.exists() else ''
    shutil.copy2(latest, d / 'server.log') if latest.exists() else None
    inventory_file = work / 'mod-inventory.json'
    evidence = {'subject': 'development classes compiled once against the API floor (not the packaged jar)', 'work': str(work)}
    passed = re.search(r'All (\d+) required tests passed', text)
    failed = re.search(r'(\d+) required tests failed', text)
    evidence['tests'] = passed.group(1) if passed else None
    order = re.search(r'\[admission order\] (.*)', text)
    evidence['admission_order'] = order.group(1) if order else None
    if not inventory_file.exists():
        return Result('FAIL', f'no mod inventory (Gradle exit {code})', evidence)
    inventory = json.loads(inventory_file.read_text())
    shutil.copy2(inventory_file, d / 'mod-inventory.json')
    expected = {'immersive_brewing': m.props['mod_version']} | ({'diegesis': v} if v else {})
    report = contract.check_inventory(inventory['mods'], expected, absent=[] if v else ['diegesis'])
    evidence['loaded_diegesis'] = inventory.get('diegesis')
    if not report.ok:
        return Result('FAIL', '; '.join(msg for _, msg in report.problems), evidence)
    if code != 0 or not passed:
        return Result('FAIL', f'{failed.group(1) if failed else "?"} GameTests failed (Gradle exit {code})', evidence)
    return Result('PASS', f'{passed.group(1)} GameTests passed ' + (f'with Diegesis {v} loaded' if v else 'without Diegesis'), evidence)


def run_server(m: Matrix, case: Case) -> Result:
    if not m.accept_eula:
        return Result('NOT RUN', 'a dedicated server needs the Minecraft EULA accepted: pass --accept-eula')
    v = case.diegesis['version'] if case.diegesis else None
    d = m.fresh(case.name)
    server = m.server_dir(d, [m.candidate] + m.required_libraries(case.diegesis), m.next_port())
    console = m.start_server(server, d)
    ready = console.wait_for(r'Done \(\d', 300)
    evidence = {'subject': 'packaged jar', 'mods': sorted(p.name for p in (server / 'mods').iterdir())}
    if not ready:
        code = console.stop(10)
        return Result('FAIL', f'the server never became ready (exit {code}); see server-console.log', evidence)
    mark = console.command('forge mods')
    console.wait_for(r'immersive_brewing \(', 20, mark)
    mark = console.command('immersivebrewing report')
    report_line = console.wait_for(r'Infusion recipes: .*', 30, mark)
    time.sleep(2)
    code = console.stop()
    lines = console.lines
    inventory = m.server_inventory(lines)
    (d / 'mod-inventory.json').write_text(json.dumps({'side': 'dedicated-server', 'mods': inventory}, indent=2) + '\n')
    evidence['inventory'] = inventory
    evidence['report'] = report_line.group(0) if report_line else None
    linkage = [l for l in lines if LINKAGE.search(l)]
    evidence['linkage_errors'] = linkage[:10]
    evidence['errors'] = [l for l in lines if '/ERROR]' in l or 'Exception' in l][:20]
    expected = ({'diegesis': v} if v else {}) | {'immersive_brewing': m.props['mod_version'], 'patchouli': m.fixture('patchouli')['version'],
                'geckolib': m.fixture('geckolib')['version'], 'forge': m.manifest['platform']['forge'],
                'minecraft': m.manifest['platform']['minecraft']}
    check = contract.check_inventory(inventory, expected, absent=['ponder', 'flywheel', 'playeranimator', 'jei', 'jade']
                                     + ([] if v else ['diegesis']))
    if linkage:
        return Result('FAIL', f'class linkage failure on the server: {linkage[0][:200]}', evidence)
    if not check.ok:
        return Result('FAIL', '; '.join(msg for _, msg in check.problems), evidence)
    if len(inventory) != len(expected):
        return Result('FAIL', f'unexpected mods loaded: {[e["modId"] for e in inventory]}', evidence)
    if not report_line:
        return Result('FAIL', 'the server-side report did not run', evidence)
    if evidence['errors']:
        return Result('FAIL', f'server errors: {evidence["errors"][0][:200]}', evidence)
    return Result('PASS', f'production server ready with exactly the packaged jar, ' + (f'Diegesis {v}, ' if v else 'no Diegesis, ')
                  + f'Patchouli and GeckoLib (no client library); report: {report_line.group(0)}; stopped with exit {code}', evidence)


def run_server_reject(m: Matrix, case: Case) -> Result:
    if not m.accept_eula:
        return Result('NOT RUN', 'a dedicated server needs the Minecraft EULA accepted: pass --accept-eula')
    d = m.fresh(case.name)
    server = m.server_dir(d, [m.candidate] + m.required_libraries(case.diegesis), m.next_port())
    console = m.start_server(server, d)
    # Diegesis is optional since 1.3.2: an installed file outside the range is refused as an unsupported optional dependency
    # ("only supports"), with the same per-row report as a mandatory one ("requires").
    hit = console.wait_for(r'Done \(\d|[Mm]issing or unsupported mandatory dependencies|Unsupported installed optional dependencies|'
                           r'requires diegesis|only supports diegesis|Mod ID: .diegesis.', 300)
    time.sleep(3)
    code = console.stop(30)
    lines = [re.sub('\u00a7.', '', l) for l in console.lines]
    # FML's own dependency report, exactly: the row naming diegesis with the packaged range and the version it found.
    expected_version = case.diegesis['version'] if case.diegesis else '[MISSING]'
    rows = [l.strip() for l in lines if re.search(r"Mod ID: 'diegesis', Requested by: 'immersive_brewing', Expected range: '([^']+)', "
                                                    r"Actual version: '([^']+)'", l)]
    failure = [l.strip() for l in lines if re.search(r'Mod immersive_brewing (requires|only supports) diegesis\b', l)]
    evidence = {'subject': 'packaged jar', 'diegesis': case.diegesis['version'] if case.diegesis else None,
                'loader_rows': rows[:2], 'loader_failure': failure[:1], 'exit': code}
    if hit and hit.group(0).startswith('Done'):
        return Result('FAIL', 'the server started: the loader accepted a Diegesis outside the packaged range', evidence)
    declared = m.props['diegesis_version_range']
    if not rows or f"Expected range: '{declared}'" not in rows[0] or f"Actual version: '{expected_version}'" not in rows[0]:
        return Result('FAIL', 'no FML dependency report naming diegesis with the packaged range and the version found '
                              '(a crash or another error is not the expected refusal)', evidence)
    return Result('PASS', f'expected loader refusal: {rows[0]}', evidence)


def client_result(output: Path) -> dict | None:
    f = output / 'smoketest-result.json'
    return json.loads(f.read_text()) if f.is_file() else None


def run_client(m: Matrix, case: Case) -> Result:
    if not m.display():
        return Result('NOT RUN', 'no display for a client')
    if m.agent is None:
        return Result('BLOCKED', 'no smoke agent jar (build/test-agents): run the smokeTestJar task')
    v = case.diegesis['version'] if case.diegesis else None
    d = m.fresh(case.name)
    output = d / 'smoketest'
    props = {'immersive_brewing.smoketest.output': str(output), 'immersive_brewing.smoketest.expectDiegesis': v or 'none'}
    if case.variant:
        props['immersive_brewing.smoketest.variant'] = case.variant
    process, stop, log = m.client(d, 'client', [m.candidate, m.agent] + m.client_libraries(case.diegesis), 'Brewer', props)
    try:
        process.wait(timeout=1500)
    except subprocess.TimeoutExpired:
        m.kill(process)
        process.wait()
    stop.set()
    log.close()
    result = client_result(output)
    evidence = {'subject': 'packaged jar + reobfuscated smoke agent', 'exit': process.returncode, 'display': m.display_kind()}
    if result is None:
        return Result('FAIL', f'no smoketest-result.json (exit {process.returncode}); see client.log', evidence)
    checks = result.get('checks', {})
    hosts = {k: checks[k] for k in checks if k.startswith('host_')}
    evidence.update({'agent_pass': result.get('pass'), 'agent_reason': result.get('reason'), 'hosts': hosts,
                     'diegesis_loaded': checks.get('diegesis_loaded'), 'failed_checks': [k for k, c in checks.items() if c is False]})
    owns = {k: checks.get(k) for k in ('diegesis_owns_mortar', 'diegesis_owns_kettle', 'diegesis_owns_alembic', 'diegesis_owns_rack')}
    evidence['ownership'] = owns
    if not result.get('pass'):
        return Result('FAIL', f'walkthrough failed: {result.get("reason")}; false checks: {evidence["failed_checks"][:8]}', evidence)
    if checks.get('diegesis_loaded') != (v or 'none'):
        return Result('FAIL', f'the client loaded Diegesis {checks.get("diegesis_loaded")}, the case selected {v or "none"}', evidence)
    if any(value is not True for value in owns.values()):
        return Result('FAIL', f'station ownership not proven for every station: {owns}', evidence)
    if v is None:
        native = {k: checks.get(k) for k in ('native_without_diegesis_mortar', 'native_without_diegesis_kettle',
                                             'native_without_diegesis_alembic', 'native_without_diegesis_rack')}
        evidence['native'] = native
        if any(value is not True for value in native.values()):
            return Result('FAIL', f'the native host did not present every station as the host: {native}', evidence)
        return Result('PASS', f'{len(checks)} checks passed on a production client without Diegesis; the native host presented all '
                              'four stations', evidence)
    host = {'nativehost': 'the native host selected explicitly presented all four stations',
            'keyboard': 'eye level, keyboard only: the native host presented all four stations',
            'accessible': 'reduced motion: the native host presented all four stations',
            'keyboard_closeup': 'Diegesis owned all four stations, played by keyboard only'}.get(case.variant, 'Diegesis owned all four stations')
    return Result('PASS', f'{len(checks)} checks passed on a production client with Diegesis {v}; {host}', evidence)


def run_multiplayer(m: Matrix, case: Case, client_diegesis: dict | None = None, probe: bool = False, client_ponder: bool = False) -> Result:
    if not m.accept_eula:
        return Result('NOT RUN', 'a dedicated server needs the Minecraft EULA accepted: pass --accept-eula')
    if not m.display():
        return Result('NOT RUN', 'no display for the clients')
    if m.agent is None:
        return Result('BLOCKED', 'no smoke agent jar (build/test-agents): run the smokeTestJar task')
    v = case.diegesis['version'] if case.diegesis else None
    d = m.fresh(case.name)
    port = m.next_port()
    server = m.server_dir(d, [m.candidate] + m.required_libraries(case.diegesis), port, spawn_protection=4)
    console = m.start_server(server, d)
    if not console.wait_for(r'Done \(\d', 300):
        console.stop(10)
        return Result('FAIL', 'the server never became ready', {})
    for command in multiplayer_staging():
        console.command(command)
        time.sleep(0.3)
    time.sleep(2)
    stop_requests = threading.Event()
    threading.Thread(target=serve_teleports, args=(console, stop_requests), daemon=True).start()
    roles = ['probe'] if probe else ['brewer', 'observer']
    processes = []
    fixtures = {}
    for i, role in enumerate(roles):
        if i:
            time.sleep(45)  # the observer joins late, while the brewer works
        # The client's Diegesis: the mismatch file, a role of its own (None: none), or the server's.
        fixtures[role] = client_diegesis or (case.clients or {}).get(role, case.diegesis)
        client_fixture = fixtures[role]
        output = d / f'{role}-result'
        props = {'immersive_brewing.smoketest.output': str(output), 'immersive_brewing.smoketest.multiplayer': role,
                 'immersive_brewing.smoketest.expectDiegesis': client_fixture['version'] if client_fixture else 'none'}
        if v is None:
            # What the server runs is the runner's to say, not the code's under test: the agent then expects the native host.
            props['immersive_brewing.smoketest.serverDiegesis'] = 'none'
        name = {'brewer': 'Brewer1', 'observer': 'Brewer2', 'probe': 'Prober'}[role]
        # Ponder 1.0.91's channel refuses a server without Ponder (ponder-client-only records that), so these clients carry
        # the optional libraries that work against a server without them: JEI, Jade and playerAnimator.
        mods = [m.candidate, m.agent] + m.client_libraries(client_fixture, ponder=client_ponder)
        ox, oy = monitor_origin()
        processes.append((role, output) + m.client(d, role, mods, name, props, ['--quickPlayMultiplayer', f'localhost:{port}'],
                                                   window='940x700', at=(ox + 960 * i, oy + 40)))
    deadline = time.time() + 1500
    for role, output, process, stop, log in processes:
        try:
            process.wait(timeout=max(10, deadline - time.time()))
        except subprocess.TimeoutExpired:
            m.kill(process)
            process.wait()
        stop.set()
        log.close()
    stop_requests.set()
    console.command('list')
    time.sleep(2)
    code = console.stop()
    lines = console.lines
    evidence = {'subject': f'packaged jar on a dedicated server and {len(roles)} production client(s)', 'display': m.display_kind(),
                'server_exit': code, 'server_diegesis': v,
                'client_diegesis': {role: f['version'] if f else None for role, f in fixtures.items()},
                'server_linkage': [l for l in lines if LINKAGE.search(l)][:5],
                'server_errors': [l for l in lines if '/ERROR]' in l][:10]}
    results = {}
    for role, output, *_ in processes:
        results[role] = client_result(output)
        evidence[role] = None if results[role] is None else {'pass': results[role]['pass'], 'reason': results[role]['reason'],
                                                             'failed_checks': [k for k, c in results[role]['checks'].items() if c is False],
                                                             'checks': results[role]['checks']}
    if v is None and not any('Diegesis is not installed' in l for l in lines):
        return Result('FAIL', 'the server without Diegesis never said it presents every view natively', evidence)
    if probe and not case.required:
        r = results['probe']
        outcome = None if r is None else r['checks'].get('connection_outcome')
        evidence['connection_outcome'] = outcome
        if outcome is None:
            return Result('FAIL', 'the probe recorded no connection outcome', evidence)
        client_v = fixtures['probe']['version'] if fixtures['probe'] else 'none'
        return Result('PASS', f'recorded: client Diegesis {client_v} against server {v or "none"}: {outcome}', evidence)
    if evidence['server_linkage']:
        return Result('FAIL', f'server linkage failure: {evidence["server_linkage"][0][:200]}', evidence)
    missing = [role for role, r in results.items() if r is None]
    if missing:
        return Result('FAIL', f'no result from {missing}', evidence)
    failed = [role for role, r in results.items() if not r['pass']]
    if failed:
        return Result('FAIL', '; '.join(f'{role}: {results[role]["reason"]} {evidence[role]["failed_checks"][:6]}' for role in failed), evidence)
    for role, r in results.items():
        expected = fixtures[role]['version'] if fixtures[role] else 'none'
        if r['checks'].get('diegesis_loaded') != expected:
            return Result('FAIL', f'{role} loaded Diegesis {r["checks"].get("diegesis_loaded")}, the case gave it {expected}', evidence)
    sides = ', '.join(f'{role} {f["version"] if f else "without Diegesis"}' for role, f in fixtures.items())
    if probe:
        r = results['probe']
        evidence['connection_outcome'] = r['checks'].get('connection_outcome')
        return Result('PASS', f'a dedicated server {"with Diegesis " + v if v else "without Diegesis"}, {sides}: '
                              f'{evidence["connection_outcome"]}; {len(r["checks"])} checks passed', evidence)
    return Result('PASS', f'brewer and late observer on a dedicated server {"with Diegesis " + v if v else "without Diegesis"} '
                          f'({sides}): {sum(len(r["checks"]) for r in results.values())} checks passed', evidence)


# Where the dedicated-server cases put their stations (the flat world's surface is y=-60; spawn is at 0,-60,0).
WORKSHOP = (24, -60, 24)
PROTECTED = (0, -60, -3)


def serve_teleports(console: Console, stop: threading.Event) -> None:
    """Moves a player who asked for it in chat ('smoketest:tp:x,y,z'): agents that are not operators can not teleport."""
    seen = 0
    rx = re.compile(r'<(\w+)> smoketest:tp:(-?\d+),(-?\d+),(-?\d+)')
    joined = re.compile(r'\]: (\w+) joined the game')
    while not stop.is_set():
        while seen < len(console.lines):
            line = console.lines[seen]
            seen += 1
            match = rx.search(line)
            if match:
                name, x, y, z = match.groups()
                console.command(f'tp {name} {int(x) + 0.5} {y} {int(z) + 0.5} 180 25')
            # Operator only once the player is known: before that, an offline server would op whoever owns the name online.
            entered = joined.search(line)
            if entered and entered.group(1) in OPERATORS:
                console.command(f'op {entered.group(1)}')
        time.sleep(0.2)


OPERATORS = {'Brewer1'}


def multiplayer_staging() -> list[str]:
    """Console commands that set the shared workshop up before anyone joins (the clients can not stage a dedicated server)."""
    x, y, z = WORKSHOP
    px, py, pz = PROTECTED
    water = '{id:"minecraft:potion",Count:1b,tag:{Potion:"minecraft:water"}}'
    kettle_items = ','.join([f'{{Slot:{i},id:"minecraft:potion",Count:1b,tag:{{Potion:"minecraft:water"}}}}' for i in range(3)]
                            + ['{Slot:6,id:"minecraft:nether_wart",Count:1b}', '{Slot:7,id:"minecraft:sugar",Count:1b}',
                               '{Slot:12,id:"minecraft:blaze_powder",Count:1b}', '{Slot:13,id:"immersive_brewing:wooden_brewing_paddle",Count:1b}'])
    potions = ['swiftness', 'strength', 'fire_resistance', 'night_vision', 'water_breathing', 'slow_falling']
    rack_items = ','.join(f'{{Slot:{i},id:"minecraft:potion",Count:1b,tag:{{Potion:"minecraft:{p}"}}}}' for i, p in enumerate(potions))
    del water
    return [
        'gamerule doDaylightCycle false', 'gamerule doWeatherCycle false', 'gamerule keepInventory true', 'gamerule spawnRadius 0',
        'time set 6000',
        'setworldspawn 0 -60 0',
        f'forceload add {x - 16} {z - 16} {x + 16} {z + 16}',
        f'setblock {x - 2} {y} {z} immersive_brewing:apothecary_mortar[facing=south]',
        f'setblock {x} {y} {z} immersive_brewing:brewers_kettle[facing=south]',
        f'setblock {x + 2} {y} {z} immersive_brewing:alembic[facing=south]',
        f'setblock {x + 4} {y} {z} immersive_brewing:apothecary_rack[facing=south]',
        f'data merge block {x} {y} {z} {{Inventory:{{Items:[{kettle_items}]}}}}',
        f'data merge block {x + 4} {y} {z} {{Inventory:{{Items:[{rack_items}]}}}}',
        f'data merge block {x - 2} {y} {z} {{Inventory:{{Items:[{{Slot:0,id:"minecraft:sugar",Count:2b}}]}}}}',
        f'setblock {px} {py} {pz} immersive_brewing:brewers_kettle[facing=south]',
    ]


def run_pack(m: Matrix, case: Case) -> Result:
    v = case.diegesis['version']
    jars = [m.candidate] + m.client_libraries(case.diegesis)
    jars += [p for f in m.manifest['fixtures'] if f.get('provision') == 'local' and (p := contract.fixture_location(f))]
    oracle = contract.RangeOracle(m.manifest)
    report = contract.pack_intersection(jars, {'diegesis': v}, oracle)
    evidence = {'jars': [j.name for j in jars], 'rows': report.notes}
    if not report.ok:
        return Result('FAIL', '; '.join(msg for _, msg in report.problems), evidence)
    return Result('PASS', f'every Diegesis interval in the pack ({len(report.notes)} row(s)) contains {v}', evidence)


def run_dev_smoke(m: Matrix, case: Case) -> Result:
    if not m.display():
        return Result('NOT RUN', 'no display for a client')
    d = m.fresh(case.name)
    output = ROOT / 'run/smoketest'
    if output.exists():
        shutil.rmtree(output)
    # As tools/run_smoke_matrix.sh does: float and size only this test client's window (found by its unique -D property).
    stop = threading.Event()

    def float_dev_client():
        for _ in range(600):
            if stop.is_set():
                return
            found = subprocess.run(['pgrep', '-f', r'java.*immersive_brewing\.smoketest\.output'], capture_output=True, text=True).stdout.split()
            if found:
                float_window(int(found[0]), stop=stop)
                return
            time.sleep(1)
    if not m.headless:
        threading.Thread(target=float_dev_client, daemon=True).start()
    # Headless, no build daemon: one would outlive the run inside gamescope's process tree.
    code = gradle(['runClient', '-PsmokeTest', f'-Pvariant={case.variant}', f'-PdiegesisRuntime={case.diegesis["version"]}']
                  + (['--no-daemon'] if m.headless else []), d / 'gradle.log', prefix=gamescope_prefix('1280', '960') if m.headless else ())
    stop.set()
    result = client_result(output)
    if result is None:
        return Result('FAIL', f'no smoketest-result.json (Gradle exit {code})', {})
    shutil.copy2(output / 'smoketest-result.json', d / 'smoketest-result.json')
    checks = result['checks']
    evidence = {'subject': 'development client (an injected scene failure is not a release artefact)', 'display': m.display_kind(),
                'failed_checks': [k for k, c in checks.items() if c is False],
                'mortar_host': checks.get('host_mortar'), 'diegesis_loaded': checks.get('diegesis_loaded')}
    log = ROOT / 'run/logs/latest.log'
    text = log.read_text(errors='replace') if log.exists() else ''
    broken = text.count('the station scene of immersive_brewing:apothecary_mortar is broken')
    fallback = len(re.findall(r'did not present the working view at [-\d, ]+ \(the station scene could not be built\)', text))
    # The library is asked again each time the Mortar's view is presented: the walkthrough's visit, the edge checks' visit and every
    # return to that view from a screen over it. Each must log one diagnostic and one fallback line, never more.
    presented = sum(1 for k in checks if k in ('host_mortar', 'overlay_mortar_host') or re.fullmatch(r'overlay_mortar_\w+_returns', k))
    evidence.update({'scene_errors_logged': broken, 'fallback_lines_logged': fallback, 'mortar_presentations': presented})
    if log.exists():
        shutil.copy2(log, d / 'client.log')
    if not result['pass']:
        return Result('FAIL', f'{result["reason"]}; false checks {evidence["failed_checks"][:8]}', evidence)
    if presented == 0 or broken != presented or fallback != presented:
        return Result('FAIL', f'expected one scene error and one fallback line each of the {presented} times the Mortar was presented, '
                              f'logged {broken} and {fallback}', evidence)
    return Result('PASS', f'invalid scene: native fallback for the stated reason, one diagnostic each of the {presented} times the Mortar '
                          'was presented, no session left, the walkthrough\'s outputs exact; library failure in the middle of a view: the '
                          'view, the bottle in hand and the batch went on natively', evidence)


def run_canary(m: Matrix, case: Case, decision: str | None) -> Result:
    d = m.fresh(case.name)
    report = d / 'canary.json'
    code = subprocess.run([sys.executable, str(ROOT / 'tools/dependency_canary.py'), '--report', str(report)],
                          cwd=ROOT, capture_output=True, text=True)
    (d / 'canary.log').write_text(code.stdout + code.stderr)
    data = json.loads(report.read_text()) if report.exists() else {}
    evidence = {'exit': code.returncode, 'candidates': data.get('candidates'), 'discovery': data.get('discovery')}
    if code.returncode == 0:
        return Result('PASS', 'no unseen upstream Diegesis file for Forge 1.20.1', evidence)
    if code.returncode == 3:
        if decision:
            evidence['decision'] = decision
            return Result('PASS', f'unseen upstream file(s) deferred by an explicit decision: {decision}', evidence)
        return Result('FAIL', 'an unseen upstream Diegesis file needs a decision: certify it or defer it with --defer-upstream "<reason>"',
                      evidence)
    return Result('BLOCKED', f'upstream discovery failed (exit {code.returncode}); not "no updates"', evidence)


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('cases', nargs='*')
    parser.add_argument('--list', action='store_true')
    parser.add_argument('--accept-eula', action='store_true', default=os.environ.get('IB_ACCEPT_MINECRAFT_EULA') == 'true')
    parser.add_argument('--defer-upstream', help='a recorded reason for not certifying an unseen upstream file in this release')
    parser.add_argument('--kinds', nargs='*', help='run every case of these kinds (gametest server server-reject client multiplayer '
                                                     'mismatch ponder-probe optional-probe pack dev-smoke canary)')
    parser.add_argument('--require-all', action='store_true', help='release validation: NOT RUN fails too (it never counts as PASS)')
    parser.add_argument('--summary', action='store_true', help='print the recorded results as a Markdown table and exit')
    parser.add_argument('--headless', action='store_true', default=os.environ.get('IB_HEADLESS_CLIENTS') == 'true',
                        help="run every client inside gamescope's headless backend: no window on the desktop, and a steady frame "
                             'rate whatever the desktop shows (IB_HEADLESS_CLIENTS=true)')
    args = parser.parse_args(argv)
    m = Matrix(args.accept_eula, headless=args.headless)
    cases = build_cases(m.manifest)
    if args.list:
        for c in cases.values():
            print(f'{c.name:45} {c.kind:14} {"required" if c.required else "informational"}  {c.note}')
        return 0
    if args.summary:
        return print_summary()
    if args.kinds:
        args.cases = list(args.cases) + [c.name for c in cases.values() if c.kind in args.kinds and c.name not in args.cases]
    unknown = [c for c in args.cases if c not in cases]
    if unknown:
        parser.error(f'unknown cases: {unknown}')
    if m.candidate_sha is None:
        print(f'BLOCKED: no candidate jar {m.candidate}; build it once first', file=sys.stderr)
        return 2
    OUT.mkdir(parents=True, exist_ok=True)
    results_file = OUT / 'results.json'
    previous = json.loads(results_file.read_text()) if results_file.exists() else {}
    if previous.get('candidate', {}).get('sha256') != m.candidate_sha:
        previous = {}  # results for other bytes certify nothing
    agent_sha = contract.sha256_file(m.agent) if m.agent else None
    # Each case that plays the agent records the agent it ran with; the top-level entry names only the latest run's. Cases
    # from a file written before that record took the top-level agent that file named.
    earlier_agent = (previous.get('agent') or {}).get('sha256')
    for case in previous.get('cases', {}).values():
        if case.get('kind') in AGENT_KINDS and case.get('status') != 'NOT RUN':
            case.setdefault('agent_sha256', earlier_agent)
    with zipfile_manifest(m.candidate) as attributes:
        candidate = {'jar': m.candidate.name, 'sha256': m.candidate_sha, 'buildCommit': attributes.get('Build-Commit'),
                     'buildTree': attributes.get('Build-Tree')}
    data = {'candidate': candidate, 'agent': {'jar': m.agent.name, 'sha256': agent_sha} if m.agent else None,
            'platform': m.manifest['platform'], 'cases': previous.get('cases', {})}
    for c in cases.values():
        data['cases'].setdefault(c.name, {'status': 'NOT RUN', 'required': c.required, 'kind': c.kind, 'reason': 'not run yet'})
    for name in args.cases or list(cases):
        c = cases[name]
        started = time.time()
        print(f'{name} ...', flush=True)
        try:
            if c.kind == 'gametest':
                r = run_gametest(m, c)
            elif c.kind == 'server':
                r = run_server(m, c)
            elif c.kind == 'server-reject':
                r = run_server_reject(m, c)
            elif c.kind == 'client':
                r = run_client(m, c)
            elif c.kind == 'multiplayer':
                r = run_multiplayer(m, c)
            elif c.kind == 'mismatch':
                r = run_multiplayer(m, c, client_diegesis=c.other, probe=True)
            elif c.kind == 'ponder-probe':
                r = run_multiplayer(m, c, probe=True, client_ponder=True)
            elif c.kind == 'optional-probe':
                r = run_multiplayer(m, c, probe=True)
            elif c.kind == 'pack':
                r = run_pack(m, c)
            elif c.kind == 'dev-smoke':
                r = run_dev_smoke(m, c)
            else:
                r = run_canary(m, c, args.defer_upstream)
        except contract.ContractError as e:
            r = Result('BLOCKED', str(e))
        except Exception as e:  # noqa: BLE001 - a runner failure is reported as the case's failure, never as a pass
            r = Result('FAIL', f'runner error: {type(e).__name__}: {e}')
        data['cases'][name] = {'status': r.status, 'required': c.required, 'kind': c.kind, 'reason': r.reason,
                               'diegesis': c.diegesis['version'] if c.diegesis else None,
                               'candidate_sha256': m.candidate_sha,
                               'agent_sha256': agent_sha if c.kind in AGENT_KINDS else None,
                               'duration_s': round(time.time() - started),
                               'finished': time.strftime('%Y-%m-%dT%H:%M:%S%z'), 'evidence': r.evidence, 'note': c.note}
        print(f'{name}: {r.status} - {r.reason}', flush=True)
        results_file.write_text(json.dumps(data, indent=2) + '\n')
    summary = {}
    for case in data['cases'].values():
        summary[case['status']] = summary.get(case['status'], 0) + 1
    print('summary:', summary)
    selected = args.cases or list(cases)
    bad = [n for n in selected if data['cases'][n]['status'] in ('FAIL', 'BLOCKED')]
    if args.require_all:
        bad += [n for n, c in data['cases'].items() if c['required'] and c['status'] != 'PASS' and n not in bad]
    if bad:
        print('not passed:', ', '.join(bad))
    return 1 if bad else 0


def print_summary() -> int:
    results = OUT / 'results.json'
    if not results.exists():
        print('No dependency-matrix results recorded.')
        return 1
    data = json.loads(results.read_text())
    c = data['candidate']
    print(f'### Dependency matrix for `{c["jar"]}`\n\nSHA-256 `{c["sha256"]}`, Build-Commit `{c.get("buildCommit")}` ({c.get("buildTree")})\n')
    print('| Case | Status | Required | Agent | Result |\n| --- | --- | --- | --- | --- |')
    for name, case in data['cases'].items():
        reason = (case.get('reason') or '').replace('|', '/').replace('\n', ' ')[:220]
        agent = case.get('agent_sha256')
        print(f'| {name} | **{case["status"]}** | {"yes" if case["required"] else "no"} | {agent[:8] if agent else "-"} | {reason} |')
    return 0


class zipfile_manifest:
    def __init__(self, jar: Path):
        self.jar = jar

    def __enter__(self):
        import zipfile
        with zipfile.ZipFile(self.jar) as z:
            return contract.parse_jar_manifest(z.read('META-INF/MANIFEST.MF').decode('utf-8'))

    def __exit__(self, *exc):
        return False


if __name__ == '__main__':
    sys.exit(main())
