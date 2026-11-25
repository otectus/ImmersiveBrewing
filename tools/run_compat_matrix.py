#!/usr/bin/env python3
"""Serial, versioned GameTest matrix. IB_COMPAT_FIXTURES_DIR may supply licensed jars on a private CI runner.
Config experiments are restored byte-for-byte even when a test fails. Logs/reports contain no dependency jars.
"""
import argparse
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
# The separately provisioned local fixtures (tools/compat-fixtures.json, provision "local") each Gradle flag needs.
FLAG_FIXTURES = {
    'withApothecary': ['apothecary-1.5.2'], 'withMorePotions': ['morepotions-1.0.4'], 'withPotionsMaster': ['potionsmaster-0.6.0'],
    'withRpgPotions': ['rpg-potions-1.2.0'], 'withSmithing': ['immersive-smithing-1.1.0'], 'withTanning': ['immersive-tanning-1.1.0'],
    'withJewelry': ['immersive-jewelry-1.1.0'], 'withEnchanting': ['immersive-enchanting-1.1.0'],
    'withPotionMods': ['apothecary-1.5.2', 'morepotions-1.0.4', 'potionsmaster-0.6.0', 'rpg-potions-1.2.0'],
}
CASES = {
    'core': [],
    'apothecary': ['withApothecary'],
    'morepotions': ['withMorePotions'],
    'potionsmaster': ['withPotionsMaster'],
    'rpgpotions': ['withRpgPotions'],
    'collision': ['withApothecary', 'withMorePotions'],
    'combined': ['withPotionMods', 'withSmithing', 'withTanning', 'withJewelry', 'withEnchanting'],
    'apothecary_config': ['withApothecary', 'apothecaryConfigFixture'],
}


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('cases', nargs='*', help='Cases: ' + ', '.join(CASES))
    args = parser.parse_args()
    if any(case not in CASES for case in args.cases):
        parser.error('Unknown compatibility case')
    (ROOT / 'libs').mkdir(exist_ok=True)
    fixture_dir = os.environ.get('IB_COMPAT_FIXTURES_DIR')
    manifest = json.loads((ROOT / 'tools/compat-fixtures.json').read_text())
    local = {f['id']: f for f in manifest['fixtures'] if f.get('provision') == 'local'}
    # Only the jars the selected cases use: a missing unrelated optional jar must not stop the others.
    needed = sorted({fid for case in (args.cases or CASES) for flag in CASES[case] for fid in FLAG_FIXTURES.get(flag, [])})
    problems = []
    for fid in needed:
        fixture = local[fid]
        path = ROOT / 'libs' / fixture['file']
        if not path.exists() and fixture_dir and (Path(fixture_dir) / fixture['file']).is_file():
            shutil.copy2(Path(fixture_dir) / fixture['file'], path)
        if not path.is_file():
            problems.append(f'Provision fixture separately: {path.name}')
        elif hashlib.sha256(path.read_bytes()).hexdigest() != fixture['sha256']:
            problems.append(f'Unexpected jar (checksum): {path}')
    if problems:
        print('BLOCKED:\n  ' + '\n  '.join(problems), file=sys.stderr)
        raise SystemExit(2)
    out = ROOT / 'build/compat-matrix'
    out.mkdir(parents=True, exist_ok=True)
    quiet = Path('/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh')
    command = [str(quiet), str(ROOT)] if quiet.exists() else [str(ROOT / 'gradlew'), '--no-daemon']
    results = {}
    for case in args.cases or CASES:
        # Separate worlds prevent one case's removed registries leaking into the next case's logs.
        run_dir = ROOT / 'run-gametest/matrix' / case
        config = run_dir / 'config/apothecary-common.toml'
        if case == 'apothecary_config' and not config.exists():
            baseline = ROOT / 'run-gametest/matrix/apothecary/config/apothecary-common.toml'
            if not baseline.exists():
                baseline = ROOT / 'run-gametest/config/apothecary-common.toml'
            if not (baseline.exists()):
                raise SystemExit('Run apothecary once first to create its normal config')
            config.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(baseline, config)
        old = config.read_bytes() if config.exists() else None
        try:
            if case == 'apothecary_config':
                if not (old is not None):
                    raise SystemExit('Run apothecary once first to create its normal config')
                text = old.decode()
                text, stacks = re.subn(r'(?m)^(\s*Stack_Size\s*=\s*)\d+', r'\g<1>16', text)
                text, ingredient = re.subn(r'(\[Potions\.Iron_Skin\][\s\S]*?Ingredient\s*=\s*)"[^"]+"', r'\g<1>"minecraft:iron_ingot"', text, count=1)
                if not (stacks == 1 and ingredient == 1):
                    raise SystemExit('Fixture config structure changed')
                config.write_text(text)
            cmd = command + ['runGameTestServer', '-PgameTestDirectory=' + str(run_dir)] + ['-P' + flag for flag in CASES[case]]
            with (out / (case + '.log')).open('w') as log:
                result = subprocess.run(cmd, cwd=ROOT, stdout=log, stderr=subprocess.STDOUT)
            latest = run_dir / 'logs/latest.log'
            if latest.exists():
                shutil.copy2(latest, out / (case + '-server.log'))
            report = ROOT / 'docs/reports/gametest-coverage-report.txt'
            if report.exists():
                shutil.copy2(report, out / (case + '-coverage.txt'))
            results[case] = {'passed': result.returncode == 0, 'command': cmd, 'exit_code': result.returncode}
            print(case, 'PASS' if result.returncode == 0 else 'FAIL', flush=True)
        finally:
            if old is not None:
                config.write_bytes(old)
            elif case == 'apothecary_config' and config.exists():
                config.unlink()
        (out / 'results.json').write_text(json.dumps(results, indent=2) + '\n')
    raise SystemExit(0 if all(result['passed'] for result in results.values()) else 1)


if __name__ == '__main__':
    main()
