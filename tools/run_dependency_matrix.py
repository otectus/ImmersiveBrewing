#!/usr/bin/env python3
"""The dependency compatibility matrix for one release candidate (docs/COMPATIBILITY.md).

The candidate is the jar already built in build/libs: it is never rebuilt here, and every result records its SHA-256.
Cases:

  gametest                  GameTests (development classes) with the required and optional dev libraries
  server                    production dedicated server: the packaged jar, Patchouli and GeckoLib only
  client                    production client: the packaged jar and the smoke agent's walkthrough
  client-keyboard           the same walkthrough played by keyboard only at eye level
  client-accessible         the same walkthrough with reduced motion, high contrast, large markers and numeric display
  client-keyboard-closeup   the same walkthrough played by keyboard only in the close-up view
  multiplayer               production server and two production clients (a brewer, a late-joining observer)
  ponder-client-only        a client with the optional Ponder against a server without it (informational)
  pack-intersection         every dependency interval declared in the pack contains the selected version

Status is PASS, FAIL, NOT RUN (skipped, never a pass) or BLOCKED (a fixture or environment was unavailable). Server cases
need --accept-eula (or IB_ACCEPT_MINECRAFT_EULA=true): running a Minecraft server means accepting the Minecraft EULA, which
this script never does on its own. Usage:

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
AGENT_KINDS = frozenset({'client', 'multiplayer', 'ponder-probe'})
QUIET = Path('/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh')
LINKAGE = re.compile(r'NoClassDefFoundError|ClassNotFoundException|NoSuchMethodError|NoSuchFieldError|AbstractMethodError|'
                     r'IncompatibleClassChangeError|Attempted to load class .* for invalid dist|LinkageError')
PORT_BASE = 25700


@dataclass
class Case:
    name: str
    kind: str
    required: bool
    variant: str | None = None
    note: str = ''


@dataclass
class Result:
    status: str
    reason: str = ''
    evidence: dict = field(default_factory=dict)


def fixtures_by_role(manifest, mod, role):
    return [f for f in manifest['fixtures'] if f['modId'] == mod and role in f.get('roles', [])]


def build_cases(manifest) -> dict[str, Case]:
    cases: list[Case] = [
        Case('gametest', 'gametest', True),
        Case('server', 'server', True),
        Case('client', 'client', True),
        Case('client-keyboard', 'client', True, variant='keyboard'),
        Case('client-accessible', 'client', True, variant='accessible'),
        Case('client-keyboard-closeup', 'client', True, variant='keyboard_closeup'),
        Case('multiplayer', 'multiplayer', True),
        Case('ponder-client-only', 'ponder-probe', False,
             note='records whether a client with the optional Ponder joins a server without it'),
        Case('pack-intersection', 'pack', True),
    ]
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

    def required_libraries(self) -> list[Path]:
        return [self.jar(self.fixture('patchouli')), self.jar(self.fixture('geckolib'))]

    def client_libraries(self, ponder: bool = True) -> list[Path]:
        optional = ('jei', 'jade', 'ponder', 'flywheel', 'playeranimator') if ponder else ('jei', 'jade', 'playeranimator')
        return self.required_libraries() + [self.jar(self.fixture(mod)) for mod in optional]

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
    d = m.fresh(case.name)
    work = ROOT / 'run-gametest/matrix'
    if work.exists():
        shutil.rmtree(work)
    work.mkdir(parents=True)
    code = gradle(['runGameTestServer', f'-PgameTestDirectory={work}'], d / 'gradle.log')
    latest = work / 'logs/latest.log'
    text = latest.read_text(errors='replace') if latest.exists() else ''
    shutil.copy2(latest, d / 'server.log') if latest.exists() else None
    inventory_file = work / 'mod-inventory.json'
    evidence = {'subject': 'development classes', 'work': str(work)}
    passed = re.search(r'All (\d+) required tests passed', text)
    failed = re.search(r'(\d+) required tests failed', text)
    evidence['tests'] = passed.group(1) if passed else None
    if not inventory_file.exists():
        return Result('FAIL', f'no mod inventory (Gradle exit {code})', evidence)
    inventory = json.loads(inventory_file.read_text())
    shutil.copy2(inventory_file, d / 'mod-inventory.json')
    expected = {'immersive_brewing': m.props['mod_version'],
                'patchouli': m.fixture('patchouli')['version'],
                'geckolib': m.fixture('geckolib')['version']}
    report = contract.check_inventory(inventory['mods'], expected)
    if not report.ok:
        return Result('FAIL', '; '.join(msg for _, msg in report.problems), evidence)
    if code != 0 or not passed:
        return Result('FAIL', f'{failed.group(1) if failed else "?"} GameTests failed (Gradle exit {code})', evidence)
    return Result('PASS', f'{passed.group(1)} GameTests passed', evidence)


def run_server(m: Matrix, case: Case) -> Result:
    if not m.accept_eula:
        return Result('NOT RUN', 'a dedicated server needs the Minecraft EULA accepted: pass --accept-eula')
    d = m.fresh(case.name)
    server = m.server_dir(d, [m.candidate] + m.required_libraries(), m.next_port())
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
    expected = {'immersive_brewing': m.props['mod_version'], 'patchouli': m.fixture('patchouli')['version'],
                'geckolib': m.fixture('geckolib')['version'], 'forge': m.manifest['platform']['forge'],
                'minecraft': m.manifest['platform']['minecraft']}
    check = contract.check_inventory(inventory, expected, absent=['ponder', 'flywheel', 'playeranimator', 'jei', 'jade'])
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
    return Result('PASS', f'production server ready with exactly the packaged jar, Patchouli and GeckoLib (no client library); '
                  + f'report: {report_line.group(0)}; stopped with exit {code}', evidence)


def client_result(output: Path) -> dict | None:
    f = output / 'smoketest-result.json'
    return json.loads(f.read_text()) if f.is_file() else None


def run_client(m: Matrix, case: Case) -> Result:
    if not m.display():
        return Result('NOT RUN', 'no display for a client')
    if m.agent is None:
        return Result('BLOCKED', 'no smoke agent jar (build/test-agents): run the smokeTestJar task')
    d = m.fresh(case.name)
    output = d / 'smoketest'
    props = {'immersive_brewing.smoketest.output': str(output)}
    if case.variant:
        props['immersive_brewing.smoketest.variant'] = case.variant
    process, stop, log = m.client(d, 'client', [m.candidate, m.agent] + m.client_libraries(), 'Brewer', props)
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
    evidence.update({'agent_pass': result.get('pass'), 'agent_reason': result.get('reason'),
                     'failed_checks': [k for k, c in checks.items() if c is False]})
    settled = {k: checks.get(k) for k in ('camera_settled_mortar', 'camera_settled_kettle', 'camera_settled_alembic', 'camera_settled_rack')}
    evidence['camera_settled'] = settled
    if not result.get('pass'):
        return Result('FAIL', f'walkthrough failed: {result.get("reason")}; false checks: {evidence["failed_checks"][:8]}', evidence)
    if any(value is not True for value in settled.values()):
        return Result('FAIL', f'camera settling not proven for every station: {settled}', evidence)
    return Result('PASS', f'{len(checks)} checks passed on a production client ({case.variant or "default"})', evidence)


def run_multiplayer(m: Matrix, case: Case, probe: bool = False, client_ponder: bool = False) -> Result:
    if not m.accept_eula:
        return Result('NOT RUN', 'a dedicated server needs the Minecraft EULA accepted: pass --accept-eula')
    if not m.display():
        return Result('NOT RUN', 'no display for the clients')
    if m.agent is None:
        return Result('BLOCKED', 'no smoke agent jar (build/test-agents): run the smokeTestJar task')
    d = m.fresh(case.name)
    port = m.next_port()
    server = m.server_dir(d, [m.candidate] + m.required_libraries(), port, spawn_protection=4)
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
    for i, role in enumerate(roles):
        if i:
            time.sleep(45)  # the observer joins late, while the brewer works
        output = d / f'{role}-result'
        props = {'immersive_brewing.smoketest.output': str(output), 'immersive_brewing.smoketest.multiplayer': role}
        name = {'brewer': 'Brewer1', 'observer': 'Brewer2', 'probe': 'Prober'}[role]
        # Ponder 1.0.91's channel refuses a server without Ponder (ponder-client-only records that), so these clients carry
        # the optional libraries that work against a server without them: JEI, Jade and playerAnimator.
        mods = [m.candidate, m.agent] + m.client_libraries(ponder=client_ponder)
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
                'server_exit': code,
                'server_linkage': [l for l in lines if LINKAGE.search(l)][:5],
                'server_errors': [l for l in lines if '/ERROR]' in l][:10]}
    results = {}
    for role, output, *_ in processes:
        results[role] = client_result(output)
        evidence[role] = None if results[role] is None else {'pass': results[role]['pass'], 'reason': results[role]['reason'],
                                                             'failed_checks': [k for k, c in results[role]['checks'].items() if c is False],
                                                             'checks': results[role]['checks']}
    if probe and not case.required:
        r = results['probe']
        outcome = None if r is None else r['checks'].get('connection_outcome')
        evidence['connection_outcome'] = outcome
        if outcome is None:
            return Result('FAIL', 'the probe recorded no connection outcome', evidence)
        return Result('PASS', f'recorded: {outcome}', evidence)
    if evidence['server_linkage']:
        return Result('FAIL', f'server linkage failure: {evidence["server_linkage"][0][:200]}', evidence)
    missing = [role for role, r in results.items() if r is None]
    if missing:
        return Result('FAIL', f'no result from {missing}', evidence)
    failed = [role for role, r in results.items() if not r['pass']]
    if failed:
        return Result('FAIL', '; '.join(f'{role}: {results[role]["reason"]} {evidence[role]["failed_checks"][:6]}' for role in failed), evidence)
    return Result('PASS', f'brewer and late observer on a dedicated server: '
                          f'{sum(len(r["checks"]) for r in results.values())} checks passed', evidence)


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
    kettle_items = ','.join([f'{{Slot:{i},id:"minecraft:potion",Count:1b,tag:{{Potion:"minecraft:water"}}}}' for i in range(3)]
                            + ['{Slot:6,id:"minecraft:nether_wart",Count:1b}', '{Slot:7,id:"minecraft:sugar",Count:1b}',
                               '{Slot:12,id:"minecraft:blaze_powder",Count:1b}', '{Slot:13,id:"immersive_brewing:wooden_brewing_paddle",Count:1b}'])
    potions = ['swiftness', 'strength', 'fire_resistance', 'night_vision', 'water_breathing', 'slow_falling']
    rack_items = ','.join(f'{{Slot:{i},id:"minecraft:potion",Count:1b,tag:{{Potion:"minecraft:{p}"}}}}' for i, p in enumerate(potions))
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
    jars = [m.candidate] + m.client_libraries()
    jars += [p for f in m.manifest['fixtures'] if f.get('provision') == 'local' and (p := contract.fixture_location(f))]
    select = {mod: m.fixture(mod)['version'] for mod in ('patchouli', 'geckolib', 'ponder', 'flywheel', 'playeranimator', 'jei', 'jade')}
    oracle = contract.RangeOracle(m.manifest)
    report = contract.pack_intersection(jars, select, oracle)
    evidence = {'jars': [j.name for j in jars], 'rows': report.notes}
    if not report.ok:
        return Result('FAIL', '; '.join(msg for _, msg in report.problems), evidence)
    return Result('PASS', f'every dependency interval in the pack ({len(report.notes)} row(s)) matches', evidence)


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('cases', nargs='*')
    parser.add_argument('--list', action='store_true')
    parser.add_argument('--accept-eula', action='store_true', default=os.environ.get('IB_ACCEPT_MINECRAFT_EULA') == 'true')
    parser.add_argument('--kinds', nargs='*', help='run every case of these kinds (gametest server client multiplayer '
                                                     'ponder-probe pack)')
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
            elif c.kind == 'client':
                r = run_client(m, c)
            elif c.kind == 'multiplayer':
                r = run_multiplayer(m, c)
            elif c.kind == 'ponder-probe':
                r = run_multiplayer(m, c, probe=True, client_ponder=True)
            else:
                r = run_pack(m, c)
        except contract.ContractError as e:
            r = Result('BLOCKED', str(e))
        except Exception as e:  # noqa: BLE001 - a runner failure is reported as the case's failure, never as a pass
            r = Result('FAIL', f'runner error: {type(e).__name__}: {e}')
        data['cases'][name] = {'status': r.status, 'required': c.required, 'kind': c.kind, 'reason': r.reason,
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
