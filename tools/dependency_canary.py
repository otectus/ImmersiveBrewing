#!/usr/bin/env python3
"""Discovers new upstream Diegesis files for Forge 1.20.1 and classifies them (handoff 6.2; docs/RELEASING.md).

Sources: Modrinth's official API (keyless; filtered for loader forge and Minecraft 1.20.1, every release type including
betas), and CurseForge's official API as well when CURSEFORGE_API_KEY is set. Every discovered file is matched by hash
against tools/compat-fixtures.json. An unseen file is a candidate: it is downloaded into the immutable cache by hash, its
embedded version, loader and game version are read, its membership in the packaged range is decided with Forge's own range
semantics, and the packaged jar's static linkage is checked against that exact file. Nothing is widened, certified or
published here: a candidate is a visible needs-validation result for an ordinary, reviewed dependency update.

Exit status: 0 no unseen file; 3 unseen candidate(s) need a decision; 2 discovery failed (an API error, a rate limit or an
unreadable answer is never "no updates"). Writes --report (JSON) and, with --summary, a Markdown summary (CI job summary).
"""
from __future__ import annotations

import argparse
import json
import os
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / 'tools'))
import dependency_contract as contract  # noqa: E402

STATE = contract.CACHE / 'canary'
USER_AGENT = os.environ.get('CANARY_USER_AGENT', contract.USER_AGENT)


class DiscoveryError(Exception):
    pass


def fetch_json(url: str, headers: dict | None = None):
    request = urllib.request.Request(url, headers={'User-Agent': USER_AGENT, 'Accept': 'application/json', **(headers or {})})
    try:
        with urllib.request.urlopen(request, timeout=60) as response:
            return json.loads(response.read().decode('utf-8'))
    except urllib.error.HTTPError as e:
        raise DiscoveryError(f'{url}: HTTP {e.code}{" (rate limited)" if e.code == 429 else ""}') from e
    except (OSError, json.JSONDecodeError) as e:
        raise DiscoveryError(f'{url}: {e}') from e


def modrinth(upstream: dict) -> list[dict]:
    query = urllib.parse.urlencode({'loaders': json.dumps([upstream['loader']]), 'game_versions': json.dumps([upstream['minecraft']]),
                                    'include_changelog': 'false'})
    versions = fetch_json(f'https://api.modrinth.com/v2/project/{upstream["modrinthProject"]}/version?{query}')
    if not isinstance(versions, list):
        raise DiscoveryError('Modrinth answered something other than a version list')
    out = []
    for v in versions:
        if upstream['loader'] not in v.get('loaders', []) or upstream['minecraft'] not in v.get('game_versions', []):
            continue  # the filter is explicit, never assumed from the query
        primary = next((f for f in v.get('files', []) if f.get('primary')), (v.get('files') or [None])[0])
        if primary is None:
            continue
        out.append({'source': 'modrinth', 'id': v['id'], 'title': v.get('version_number'), 'type': v.get('version_type'),
                    'published': v.get('date_published'), 'file': primary['filename'], 'url': primary['url'],
                    'sha1': primary['hashes'].get('sha1'), 'sha512': primary['hashes'].get('sha512')})
    return out


def curseforge(upstream: dict, key: str) -> list[dict]:
    out, index = [], 0
    while True:
        query = urllib.parse.urlencode({'gameVersion': upstream['minecraft'], 'modLoaderType': 1, 'index': index, 'pageSize': 50})
        page = fetch_json(f'https://api.curseforge.com/v1/mods/{upstream["curseforgeProject"]}/files?{query}', {'x-api-key': key})
        files = page.get('data')
        if not isinstance(files, list):
            raise DiscoveryError('CurseForge answered something other than a file list')
        for f in files:
            versions = [v.lower() for v in f.get('gameVersions', [])]
            if upstream['minecraft'] not in versions or upstream['loader'] not in versions:
                continue
            sha1 = next((h['value'] for h in f.get('hashes', []) if h.get('algo') == 1), None)
            out.append({'source': 'curseforge', 'id': f['id'], 'title': f.get('displayName'),
                        'type': {1: 'release', 2: 'beta', 3: 'alpha'}.get(f.get('releaseType')), 'published': f.get('fileDate'),
                        'file': f.get('fileName'), 'url': f.get('downloadUrl')
                        or f'https://www.cursemaven.com/curse/maven/diegesis-{upstream["curseforgeProject"]}/{f["id"]}/'
                           f'diegesis-{upstream["curseforgeProject"]}-{f["id"]}.jar', 'sha1': sha1})
        pagination = page.get('pagination', {})
        index += len(files)
        if not files or index >= pagination.get('totalCount', 0):
            return out


def inspect_candidate(found: dict, manifest: dict, props: dict, oracle: contract.RangeOracle) -> dict:
    """Downloads the exact file once (cached by hash) and reads what Forge would read from it."""
    import hashlib
    target = STATE / 'files' / (found.get('sha1') or found['id']) / found['file']
    if not target.is_file():
        target.parent.mkdir(parents=True, exist_ok=True)
        request = urllib.request.Request(found['url'], headers={'User-Agent': USER_AGENT})
        with urllib.request.urlopen(request, timeout=300) as response:
            target.write_bytes(response.read())
    data = target.read_bytes()
    sha1 = hashlib.sha1(data).hexdigest()
    if found.get('sha1') and sha1 != found['sha1']:
        raise DiscoveryError(f'{found["file"]}: SHA-1 {sha1}, the API said {found["sha1"]}')
    info = {'path': str(target), 'sha256': hashlib.sha256(data).hexdigest(), 'sha1': sha1}
    try:
        mods, attributes, names = contract.embedded_mods(target)
    except (zipfile.BadZipFile, KeyError, ValueError) as e:
        info['problem'] = f'not a readable Forge mod jar: {e}'
        return info
    mod = next((m for m in mods.get('mods', []) if m.get('modId') == 'diegesis'), None)
    info['loader'] = 'forge' if 'META-INF/mods.toml' in names else 'not forge'
    info['version'] = contract.embedded_version(mod, attributes) if mod else None
    rows = mods.get('dependencies', {}).get('diegesis', [])
    mc = next((r.get('versionRange') for r in rows if r.get('modId') == 'minecraft'), None)
    info['minecraftRange'] = mc
    info['forMinecraft'] = bool(mc) and oracle.contains(mc, manifest['platform']['minecraft'])
    spec = props['diegesis_version_range']
    info['insidePackagedRange'] = bool(info['version']) and oracle.contains(spec, info['version'])
    jar = ROOT / 'build/libs' / f'{props["mod_archive"]}-{props["mod_version"]}.jar'
    if jar.is_file() and info['version']:
        import check_linkage
        own = check_linkage.load_jar(jar, check_linkage.OWN)
        use = check_linkage.collect(own)
        floor_fixture = next(f for f in manifest['fixtures'] if f['modId'] == 'diegesis' and 'compile' in f['roles'])
        floor = check_linkage.Library(contract.fetch_fixture(floor_fixture))
        info['linkage'] = {'jar': jar.name, 'jarSha256': contract.sha256_file(jar),
                           'problems': check_linkage.check(own, use, check_linkage.Library(target), floor)}
    else:
        info['linkage'] = {'problems': None, 'note': 'no packaged jar to check (build it first)'}
    return info


def classify(found: list[dict], manifest: dict, oracle: contract.RangeOracle, inspect=None) -> dict:
    """Known fixtures (matched by hash), unseen candidates (need validation) and files older than the supported floor.
    {@code inspect} reads a candidate's embedded version (None: discovery only, so an unseen file stays a candidate)."""
    known = {f['sha1']: f for f in manifest['fixtures'] if f['modId'] == 'diegesis' and f.get('sha1')}
    floor = next(f['version'] for f in manifest['fixtures'] if f['modId'] == 'diegesis' and 'minimum' in f.get('roles', []))
    out = {'files': [], 'candidates': [], 'belowFloor': [], 'problems': []}
    seen = set()
    for found_file in found:
        fixture = known.get(found_file.get('sha1'))
        entry = dict(found_file, known=fixture['id'] if fixture else None, roles=fixture['roles'] if fixture else None)
        out['files'].append(entry)
        if fixture or (found_file.get('sha1') and found_file['sha1'] in seen):
            continue
        seen.add(found_file.get('sha1'))
        candidate = dict(entry)
        if inspect is not None:
            try:
                candidate.update(inspect(found_file))
            except (DiscoveryError, OSError) as e:
                candidate['problem'] = str(e)
                out['problems'].append(f'{found_file["file"]}: {e}')
        # A file older than the floor is history, not a new candidate (Forge's own range semantics decide "older").
        if candidate.get('version') and not oracle.contains(f'[{floor},)', candidate['version']):
            candidate['classification'] = f'older than the supported floor {floor}: informational'
            out['belowFloor'].append(candidate)
            continue
        candidate['classification'] = 'unseen: needs validation (not certified, nothing widened)'
        out['candidates'].append(candidate)
    return out


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('--report', type=Path, default=ROOT / 'build/dependency-canary/report.json')
    parser.add_argument('--summary', type=Path, help='a Markdown summary (for example $GITHUB_STEP_SUMMARY)')
    parser.add_argument('--no-download-cache', action='store_true', help='do not download candidates (discovery and matching only)')
    args = parser.parse_args(argv)
    manifest, props = contract.load_manifest(), contract.load_properties()
    upstream = manifest['upstream']['diegesis']
    known_sha1 = {f['sha1']: f for f in manifest['fixtures'] if f['modId'] == 'diegesis' and f.get('sha1')}
    report = {'checked': time.strftime('%Y-%m-%dT%H:%M:%SZ', time.gmtime()), 'range': props['diegesis_version_range'],
              'recommended': next(f['version'] for f in manifest['fixtures'] if f['modId'] == 'diegesis' and 'recommended' in f['roles']),
              'discovery': {}, 'files': [], 'candidates': []}
    STATE.mkdir(parents=True, exist_ok=True)
    last = STATE / 'last-success.json'
    report['lastSuccessfulDiscovery'] = json.loads(last.read_text()).get('checked') if last.exists() else None
    found: list[dict] = []
    failed = []
    for name, query in [('modrinth', lambda: modrinth(upstream))] + (
            [('curseforge', lambda: curseforge(upstream, os.environ['CURSEFORGE_API_KEY']))] if os.environ.get('CURSEFORGE_API_KEY') else []):
        try:
            files = query()
            report['discovery'][name] = {'ok': True, 'files': len(files)}
            found += files
        except DiscoveryError as e:
            report['discovery'][name] = {'ok': False, 'error': str(e)}
            failed.append(f'{name}: {e}')
    if not os.environ.get('CURSEFORGE_API_KEY'):
        report['discovery']['curseforge'] = {'ok': None, 'note': 'skipped: CURSEFORGE_API_KEY is not set'}
    oracle = contract.RangeOracle(manifest)
    inspect = None if args.no_download_cache else (lambda f: inspect_candidate(f, manifest, props, oracle))
    classified = classify(found, manifest, oracle, inspect)
    report['files'], report['candidates'], report['belowFloor'] = classified['files'], classified['candidates'], classified['belowFloor']
    failed += classified['problems']
    report['compatiblePair'] = f'Immersive Brewing {props["mod_version"]} with Diegesis {report["recommended"]} (accepted: {props["diegesis_version_range"]})'
    if not failed:
        last.write_text(json.dumps({'checked': report['checked']}) + '\n')
    args.report.parent.mkdir(parents=True, exist_ok=True)
    args.report.write_text(json.dumps(report, indent=2) + '\n')
    lines = [f'## Diegesis upstream check ({report["checked"]})', '',
             f'Packaged range `{report["range"]}`; recommended pair: {report["compatiblePair"]}.', '']
    for source, state in report['discovery'].items():
        lines.append(f'- {source}: ' + ('ok, ' + str(state['files']) + ' Forge 1.20.1 file(s)' if state.get('ok')
                                        else state.get('note') or 'FAILED: ' + state.get('error', '')))
    for c in report['candidates']:
        lines.append(f'- **Unseen**: {c.get("title")} ({c["source"]} {c["id"]}, {c["file"]}), embedded version {c.get("version")}, '
                     f'inside the packaged range: {c.get("insidePackagedRange")}, static linkage: '
                     f'{"OK" if c.get("linkage", {}).get("problems") == [] else c.get("linkage", {}).get("problems")}')
    for c in report.get('belowFloor', []):
        lines.append(f'- Older than the floor (ignored): {c.get("title")} ({c["source"]} {c["id"]}), embedded version {c.get("version")}')
    if report['candidates']:
        lines += ['', 'Not certified: follow docs/RELEASING.md ("Updating a dependency"). Nothing was widened or published.']
    elif not failed:
        lines += ['', 'Every Forge 1.20.1 file at or above the floor is a known fixture.']
    text = '\n'.join(lines) + '\n'
    print(text)
    if args.summary:
        with args.summary.open('a', encoding='utf-8') as out:
            out.write(text)
    if failed:
        print('BLOCKED: discovery failed: ' + '; '.join(failed), file=sys.stderr)
        return 2
    return 3 if report['candidates'] else 0


if __name__ == '__main__':
    sys.exit(main())
