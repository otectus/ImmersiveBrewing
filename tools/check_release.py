#!/usr/bin/env python3
"""Check locale parity, NeoForge 1.21.1 model/datapack safety, and the contents and dependency metadata of a built NeoForge release jar.

Every failure is reported explicitly and makes the exit status non-zero (no Python asserts: `python -O` would drop them).
Enforces `META-INF/neoforge.mods.toml`, singular 1.21.1 datapack directories, zero `"forge_data"` keys in block/item models
(regression guard for GitHub #2), full `lint_art`, exact resource byte parity, and 5-locale parity.
"""
from __future__ import annotations

import argparse
import json
import re
import sys
import tomllib
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / 'tools'))
import art_ownership  # noqa: E402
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


def load_properties() -> dict[str, str]:
    props: dict[str, str] = {}
    for line in (ROOT / 'gradle.properties').read_text(encoding='utf-8').splitlines():
        line = line.strip()
        if not line or line.startswith('#') or '=' not in line:
            continue
        k, v = line.split('=', 1)
        props[k.strip()] = v.strip()
    return props


def check_locale_content(locale, entries, source, failures):
    if locale.startswith('zh_'):
        return
    for key, text in entries.items():
        failures.check(not CJK.search(key + text), f'{source}: unexpected CJK content in {key}')


def check_locales(failures):
    locales = ROOT / 'src/main/resources/assets/immersive_brewing/lang'
    english = json.loads((locales / 'en_us.json').read_text(encoding='utf-8'))
    placeholders = lambda text: sorted(re.findall(r'%(?:\d+\$)?[sd]', text))
    locale_files = sorted((ROOT / 'src').glob('**/resources/assets/*/lang/*.json'))
    for directory in sorted({path.parent for path in locale_files}):
        baseline = json.loads((directory / 'en_us.json').read_text(encoding='utf-8'))
        for path in sorted(directory.glob('*.json')):
            translated = json.loads(path.read_text(encoding='utf-8'))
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
        check_locale_content(path.stem, json.loads(path.read_text(encoding='utf-8')), path.relative_to(ROOT), failures)
    print(f'Locale content: {len(locale_files)} source files checked; CJK only in Chinese locales')


def check_neoforge_source_models(failures):
    models_root = ROOT / 'src/main/resources/assets/immersive_brewing/models'
    for mp in sorted(models_root.rglob('*.json')):
        text = mp.read_text(encoding='utf-8')
        failures.check('"forge_data"' not in text, f'{mp.relative_to(ROOT)}: contains Legacy Forge "forge_data" key (must be "neoforge_data")')


def check_jar(jar_path, failures, release=False):
    props = load_properties()
    version = props['mod_version']
    with zipfile.ZipFile(jar_path) as jar:
        names = jar.namelist()
        failures.check(not any(n.endswith('.jar') for n in names), 'Nested dependency jar found')
        failures.check(not any('/smoketest/' in n or '/test/' in n or '/testing/' in n or n.startswith('migration/') for n in names),
                       'Development-only content shipped')
        failures.check(all(n.startswith('com/otectus/immersivebrewing/') for n in names if n.endswith('.class')), 'Foreign classes bundled')
        failures.check(not any(n.startswith('tools/') or n.endswith('.py') or n.endswith('MavenRangeOracle.class') for n in names),
                       'Release tooling shipped')
        failures.check('META-INF/mods.toml' not in names, 'Legacy Forge META-INF/mods.toml shipped in NeoForge jar')
        failures.check('META-INF/neoforge.mods.toml' in names, 'Missing META-INF/neoforge.mods.toml')
        for plural in ('data/immersive_brewing/recipes/', 'data/immersive_brewing/loot_tables/',
                       'data/immersive_brewing/advancements/', 'data/immersive_brewing/tags/items/',
                       'data/immersive_brewing/tags/blocks/'):
            failures.check(not any(n.startswith(plural) for n in names), f'Plural 1.20.1 folder shipped in NeoForge jar: {plural}')
        for name in names:
            if name.startswith('assets/immersive_brewing/models/') and name.endswith('.json'):
                failures.check('"forge_data"' not in jar.read(name).decode('utf-8'),
                               f'Packaged model {name} contains "forge_data" (must use "neoforge_data" on NeoForge 1.21.1)')
            if re.fullmatch(r'assets/[^/]+/lang/[^/]+\.json', name):
                entries = json.loads(jar.read(name))
                check_locale_content(Path(name).stem, entries, name, failures)
                failures.check(not any(key.startswith('smoketest.') for key in entries), 'Test-only translations shipped')
        if 'META-INF/neoforge.mods.toml' in names:
            toml_text = jar.read('META-INF/neoforge.mods.toml').decode('utf-8')
            failures.check('${' not in toml_text, 'Unexpanded ${...} placeholder in META-INF/neoforge.mods.toml')
            parsed = tomllib.loads(toml_text)
            mods = parsed.get('mods', [])
            failures.check(len(mods) == 1 and mods[0].get('modId') == 'immersive_brewing' and mods[0].get('version') == version,
                           f'Wrong modId/version in neoforge.mods.toml: {mods}')
            deps = {d['modId']: d for d in parsed.get('dependencies', {}).get('immersive_brewing', [])}
            expected_ranges = {
                'neoforge': ('required', 'BOTH', props['neo_version_range']),
                'minecraft': ('required', 'BOTH', props['minecraft_version_range']),
                'patchouli': ('required', 'BOTH', props['patchouli_version_range']),
                'geckolib': ('required', 'BOTH', props['geckolib_version_range']),
                'ponder': ('optional', 'CLIENT', props['ponder_version_range']),
                'flywheel': ('optional', 'CLIENT', props['flywheel_version_range']),
                'playeranimator': ('optional', 'CLIENT', props['playeranimator_version_range']),
                'jei': ('optional', 'BOTH', props['jei_version_range']),
                'jade': ('optional', 'BOTH', props['jade_version_range']),
            }
            for dep_id, (dtype, dside, drange) in expected_ranges.items():
                d = deps.get(dep_id)
                if failures.check(d is not None, f'Missing dependency {dep_id} in neoforge.mods.toml'):
                    failures.check(d.get('type') == dtype, f'{dep_id}: expected type={dtype}, got {d.get("type")}')
                    failures.check(d.get('side') == dside, f'{dep_id}: expected side={dside}, got {d.get("side")}')
                    failures.check(d.get('versionRange') == drange, f'{dep_id}: expected versionRange={drange}, got {d.get("versionRange")}')
            failures.check('diegesis' not in deps, 'Diegesis must never return as a dependency')
        check_presentation(jar, set(names), failures)
    print(f'Release jar: {jar_path.name}, version {version}; no test code, tooling, forge_data models or third-party jars/classes')
    print('Presentation: every source rig, body clip, Ponder structure and book file ships; NeoForge dependencies match gradle.properties')


def check_presentation(jar, names, failures):
    lint_findings = lint_art.run_lint(only_authored=False)
    for finding in lint_findings:
        failures.messages.append(f'lint_art: {finding}')

    resources = (ROOT / 'src/main/resources').resolve()
    expected_entries: set[str] = set()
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

    for single in ('assets/immersive_brewing/sounds.json', 'logo.png', 'immersive_brewing-compat.json'):
        if failures.check((resources / single).is_file(), f'Missing source resource {single}'):
            expected_entries.add(single)

    for rel_res in sorted(expected_entries):
        if not failures.check(rel_res in names, f'Packaged jar missing resource: {rel_res}'):
            continue
        src_bytes = (resources / rel_res).read_bytes()
        jar_bytes = jar.read(rel_res)
        failures.check(jar_bytes == src_bytes, f'Packaged jar resource differs from source tree: {rel_res}')

    if 'assets/immersive_brewing/sounds.json' in names and 'assets/immersive_brewing/lang/en_us.json' in names:
        jar_sounds = json.loads(jar.read('assets/immersive_brewing/sounds.json').decode('utf-8'))
        jar_en = json.loads(jar.read('assets/immersive_brewing/lang/en_us.json').decode('utf-8'))
        for event_name, spec in sorted(jar_sounds.items()):
            sub = spec.get('subtitle')
            failures.check(isinstance(sub, str) and sub in jar_en,
                           f'Packaged sounds.json event {event_name}: missing subtitle {sub!r} in packaged en_us.json')

    failures.check('META-INF/licenses/THIRD-PARTY-MIT.txt' in names, 'The third-party MIT notice is missing')


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--jar', type=Path)
    parser.add_argument('--release', action='store_true')
    parser.add_argument('--stamp', type=Path)
    args = parser.parse_args()
    failures = Failures()
    check_locales(failures)
    check_neoforge_source_models(failures)
    if args.jar:
        check_jar(args.jar, failures, release=args.release)
    if failures.messages:
        print(f'FAILED: {len(failures.messages)} problem(s)', file=sys.stderr)
        for message in failures.messages:
            print(f'  {message}', file=sys.stderr)
        return 1
    if args.stamp:
        args.stamp.parent.mkdir(parents=True, exist_ok=True)
        args.stamp.write_text('passed\n', encoding='utf-8')
    print('All release checks passed')
    return 0


if __name__ == '__main__':
    sys.exit(main())
