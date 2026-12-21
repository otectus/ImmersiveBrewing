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
import art_ownership  # noqa: E402
import dependency_contract as contract  # noqa: E402
import lint_art  # noqa: E402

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
    sounds_manifest = ROOT / 'src/main/resources/assets/immersive_brewing/sounds.json'
    if failures.check(sounds_manifest.is_file(), 'Missing sounds.json'):
        sounds_data = json.loads(sounds_manifest.read_text(encoding='utf-8'))
        for event_name, spec in sorted(sounds_data.items()):
            sub = spec.get('subtitle')
            failures.check(isinstance(sub, str) and sub in english,
                           f'sounds.json event {event_name}: missing subtitle key {sub!r} in en_us.json')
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
    print('Presentation: every source rig, body clip, Ponder structure and book file ships; library dependencies declared')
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
    """Verify full art lint, exact byte parity of packaged presentation/manifest/audio/model/particle assets, and mods.toml."""
    lint_findings = lint_art.run_lint(only_authored=False)
    for finding in lint_findings:
        failures.messages.append(f'lint_art: {finding}')

    resources = (ROOT / 'src/main/resources').resolve()
    expected_entries: set[str] = set()

    # Every resource entry owned or protected by art/authored_manifest.json (plus inferred animations and .mcmeta sidecars).
    try:
        owned = art_ownership.authored_paths(root=ROOT, include_inferred=True, include_protected=True, include_java=False)
    except art_ownership.OwnershipError as exc:
        failures.messages.append(f'art_ownership: {exc}')
        owned = set()
    for rel_repo in sorted(owned):
        src_path = (ROOT / rel_repo).resolve()
        try:
            rel_res = src_path.relative_to(resources).as_posix()
        except ValueError:
            continue
        if failures.check(src_path.is_file(), f'Manifest resource missing in source tree: {rel_repo}'):
            expected_entries.add(rel_res)

    families = (
        'assets/immersive_brewing/textures/',
        'assets/immersive_brewing/models/',
        'assets/immersive_brewing/particles/',
        'assets/immersive_brewing/geo/',
        'assets/immersive_brewing/animations/',
        'assets/immersive_brewing/player_animation/',
        'assets/immersive_brewing/sounds/',
        'assets/immersive_brewing/ponder/',
        'assets/immersive_brewing/patchouli_books/brewers_notebook/',
        'data/immersive_brewing/patchouli_books/brewers_notebook/',
    )
    for family in families:
        fam_root = resources / family
        found = {p.relative_to(resources).as_posix() for p in fam_root.rglob('*') if p.is_file()} if fam_root.is_dir() else set()
        if failures.check(bool(found), f'No source files under {family}'):
            expected_entries.update(found)

    for single in ('assets/immersive_brewing/sounds.json', 'logo.png'):
        if failures.check((resources / single).is_file(), f'Missing source resource {single}'):
            expected_entries.add(single)

    # Exact byte comparison of every expected resource inside the packaged JAR (§5.3 item 5).
    for rel_res in sorted(expected_entries):
        if not failures.check(rel_res in names, f'Packaged jar missing resource: {rel_res}'):
            continue
        src_bytes = (resources / rel_res).read_bytes()
        jar_bytes = jar.read(rel_res)
        failures.check(jar_bytes == src_bytes, f'Packaged jar resource differs from source tree: {rel_res}')

    # Subtitles in packaged sounds.json must resolve in packaged en_us.json.
    if 'assets/immersive_brewing/sounds.json' in names and 'assets/immersive_brewing/lang/en_us.json' in names:
        jar_sounds = json.loads(jar.read('assets/immersive_brewing/sounds.json').decode('utf-8'))
        jar_en = json.loads(jar.read('assets/immersive_brewing/lang/en_us.json').decode('utf-8'))
        for event_name, spec in sorted(jar_sounds.items()):
            sub = spec.get('subtitle')
            failures.check(isinstance(sub, str) and sub in jar_en,
                           f'Packaged sounds.json event {event_name}: missing subtitle {sub!r} in packaged en_us.json')

    failures.check('META-INF/licenses/THIRD-PARTY-MIT.txt' in names, 'The third-party MIT notice is missing')
    toml = jar.read('META-INF/mods.toml').decode()
    blocks = re.findall(r'\[\[dependencies\.immersive_brewing\]\](.*?)(?=\n\[\[|\Z)', toml, re.S)
    declared = {re.search(r'modId="([^"]+)"', b)[1]: b for b in blocks if re.search(r'modId="([^"]+)"', b)}
    for mod in ('patchouli', 'geckolib'):
        failures.check(mod in declared and re.search(r'mandatory=true|type="required"', declared[mod]), f'{mod} must be required')
        failures.check(mod in declared and 'side="BOTH"' in declared[mod], f'{mod} must be declared on both sides')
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
