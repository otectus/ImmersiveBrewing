#!/usr/bin/env python3
"""Check locale parity, fixture checksums and/or the contents and dependency contract of a built release jar.

Every failure is reported explicitly and makes the exit status non-zero (no Python asserts: `python -O` would drop them).
With --jar the dependency contract is audited too (tools/dependency_contract.py: packaged rows against gradle.properties
and tools/compat-fixtures.json, with Forge's own range semantics), and so are the release install manifest and the
README table generated from it. Never downloads mod jars.
"""
import argparse
import json
import re
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / 'tools'))
import dependency_contract as contract  # noqa: E402

CJK = re.compile(r'[ᄀ-ᇿ⺀-㏿㐀-䶿一-鿿ꀀ-꓏ꥠ-꥿'
                 r'가-퟿豈-﫿︐-︟︰-﹏ｦ-ﾟ\U0001b000-\U0001b2ff\U00020000-\U0003ffff]')


class Failures:
    def __init__(self):
        self.messages = []

    def check(self, condition, message):
        if not condition:
            self.messages.append(message)
        return bool(condition)


def check_locale_content(locale, entries, source, failures):
    """Check decoded JSON, so escaped Unicode cannot bypass the language boundary."""
    if locale.startswith('zh_'):
        return
    for key, text in entries.items():
        failures.check(not CJK.search(key + text), f'{source}: unexpected CJK content in {key}')


def check_locales(failures):
    locales = ROOT / 'src/main/resources/assets/immersive_brewing/lang'
    english = json.loads((locales / 'en_us.json').read_text())
    placeholders = lambda text: sorted(re.findall(r'%(?:\d+\$)?[sd]', text))
    locale_files = sorted((ROOT / 'src').glob('**/resources/assets/*/lang/*.json'))
    for directory in sorted({path.parent for path in locale_files}):
        baseline = json.loads((directory / 'en_us.json').read_text())
        for path in sorted(directory.glob('*.json')):
            translated = json.loads(path.read_text())
            if failures.check(translated.keys() == baseline.keys(), f'{path}: missing/extra keys: {translated.keys() ^ baseline.keys()}'):
                for key, text in baseline.items():
                    failures.check(placeholders(text) == placeholders(translated[key]), f'{path}: {key}: format placeholders differ')
    print(f'Locales: {len(english)} keys in all five maintained languages; placeholders match')
    for path in locale_files:
        check_locale_content(path.stem, json.loads(path.read_text()), path.relative_to(ROOT), failures)
    print(f'Locale content: {len(locale_files)} source files checked; CJK only in Chinese locales')


def check_fixtures(failures):
    """The separately provisioned local jars (libs/ or IB_COMPAT_FIXTURES_DIR) are exactly the recorded files."""
    manifest = contract.load_manifest()
    local = [f for f in manifest['fixtures'] if f.get('provision') == 'local']
    for fixture in local:
        path = contract.fixture_location(fixture)
        if failures.check(path is not None, f'Missing separately provisioned fixture: libs/{fixture["file"]}'):
            failures.check(contract.sha256_file(path) == fixture['sha256'], f'Checksum mismatch: {path}')
    print(f'Optional local fixtures: {len(local)} recorded checksums checked')


def check_jar(jar_path, failures, release=False):
    version = re.search(r'^mod_version=(.+)$', (ROOT / 'gradle.properties').read_text(), re.M)[1]
    with zipfile.ZipFile(jar_path) as jar:
        names = jar.namelist()
        failures.check(not any(n.endswith('.jar') for n in names), 'Nested dependency jar found')
        failures.check(not any('/smoketest/' in n or '/test/' in n or '/testing/' in n or n.startswith('migration/') for n in names),
                       'Development-only content shipped')
        failures.check(all(n.startswith('com/otectus/immersivebrewing/') for n in names if n.endswith('.class')), 'Foreign classes bundled')
        failures.check(not any(n.startswith('tools/') or n.endswith('.py') or n.endswith('MavenRangeOracle.class') for n in names),
                       'Release tooling (dependency parsers, the range oracle) shipped')
        for name in names:
            if re.fullmatch(r'assets/[^/]+/lang/[^/]+\.json', name):
                entries = json.loads(jar.read(name))
                check_locale_content(Path(name).stem, entries, name, failures)
                failures.check(not any(key.startswith('smoketest.') for key in entries), 'Test-only translations shipped')
        failures.check(f'version="{version}"' in jar.read('META-INF/mods.toml').decode(), 'Wrong mod version')
        failures.check(not any('apothecary' in n and n.endswith('.class') and not n.startswith('com/otectus/immersivebrewing/') for n in names),
                       'Apothecary classes bundled')
        check_presentation(jar, set(names), failures)
    print(f'Release jar: {jar_path.name}, version {version}; no test code, tooling or third-party jars/classes')
    print('Presentation: every source rig, body clip, station scene, Ponder structure and book file ships; library dependencies '
          'declared (Diegesis optional on both sides)')
    manifest, props = contract.load_manifest(), contract.load_properties()
    oracle = contract.RangeOracle(manifest)
    reports = [contract.audit_jar(jar_path, props=props, manifest=manifest, oracle=oracle, release=release)]
    install = contract.install_manifest(props, manifest, oracle)
    reports.append(contract.check_install_manifest(install, manifest))
    reports.append(contract.check_readme(install))
    if release:
        reports.append(contract.release_notes(props['mod_version'])[1])
    for report in reports:
        print(report.render())
        for code, message in report.problems:
            failures.messages.append(f'[{code}] {message}')


def check_presentation(jar, names, failures):
    """The 1.3.0 presentation assets in the jar match the source tree, and mods.toml declares the libraries as ADR-7 says."""
    resources = ROOT / 'src/main/resources'
    families = ('assets/immersive_brewing/geo/', 'assets/immersive_brewing/animations/', 'assets/immersive_brewing/textures/rig/',
                'assets/immersive_brewing/player_animation/', 'assets/immersive_brewing/diegesis/stations/',
                'assets/immersive_brewing/ponder/', 'assets/immersive_brewing/patchouli_books/brewers_notebook/',
                'data/immersive_brewing/patchouli_books/brewers_notebook/')
    for family in families:
        expected = {p.relative_to(resources).as_posix() for p in (resources / family).rglob('*') if p.is_file()}
        if failures.check(expected, f'No source files under {family}'):
            missing = expected - names
            failures.check(not missing, f'{family}: not in the jar: {sorted(missing)[:5]}')
    failures.check('META-INF/licenses/Diegesis-MIT.txt' in names, 'The Diegesis MIT notice is missing')
    toml = jar.read('META-INF/mods.toml').decode()
    blocks = re.findall(r'\[\[dependencies\.immersive_brewing\]\](.*?)(?=\n\[\[|\Z)', toml, re.S)
    declared = {re.search(r'modId="([^"]+)"', b)[1]: b for b in blocks if re.search(r'modId="([^"]+)"', b)}
    for mod in ('patchouli', 'geckolib'):
        failures.check(mod in declared and re.search(r'mandatory=true|type="required"', declared[mod]), f'{mod} must be required')
        failures.check(mod in declared and 'side="BOTH"' in declared[mod], f'{mod} must be declared on both sides')
    # Diegesis is optional on both sides (ADR-6): its range still holds wherever it is installed.
    failures.check('diegesis' in declared and re.search(r'mandatory=false|type="optional"', declared['diegesis']), 'diegesis must be optional')
    failures.check('diegesis' in declared and 'side="BOTH"' in declared['diegesis'], 'diegesis must be declared on both sides')
    for mod in ('ponder', 'flywheel', 'playeranimator'):
        failures.check(mod in declared and re.search(r'mandatory=false|type="optional"', declared[mod]), f'{mod} must be optional')
        failures.check(mod in declared and 'side="CLIENT"' in declared[mod], f'{mod} is a client library')
    for mod, block in declared.items():
        failures.check('${' not in block, f'{mod}: unexpanded version range')


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--jar', type=Path)
    parser.add_argument('--fixtures', action='store_true')
    parser.add_argument('--release', action='store_true', help='with --jar: also require a committed, unmodified source tree')
    parser.add_argument('--stamp', type=Path, help='written only when every check passed (Gradle up-to-date tracking)')
    args = parser.parse_args()
    failures = Failures()
    try:
        check_locales(failures)
        if args.fixtures:
            check_fixtures(failures)
        if args.jar:
            check_jar(args.jar, failures, release=args.release)
    except contract.ContractError as e:
        print(f'BLOCKED: {e}', file=sys.stderr)
        return 2
    if failures.messages:
        print(f'FAILED: {len(failures.messages)} problem(s)', file=sys.stderr)
        for message in failures.messages:
            print(f'  {message}', file=sys.stderr)
        return 1
    if args.stamp:
        args.stamp.parent.mkdir(parents=True, exist_ok=True)
        args.stamp.write_text('passed\n')
    print('All release checks passed')
    return 0


if __name__ == '__main__':
    sys.exit(main())
