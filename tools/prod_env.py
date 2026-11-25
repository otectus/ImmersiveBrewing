#!/usr/bin/env python3
"""Production Forge installations for packaged-jar runs (tools/run_dependency_matrix.py).

A dedicated server and a client are installed from the official Forge installer, pinned by hash in
tools/compat-fixtures.json (loaderInstaller), into .cache/prod/. The client is completed as a launcher would complete it:
Minecraft's own libraries (hash-checked against Mojang's version file) and the asset index; it is launched offline from
the version files' own arguments. Mods are the exact packaged jars a case names, never the development classes.

  prod_env.py install-server
  prod_env.py install-client
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import platform
import shutil
import subprocess
import sys
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / 'tools'))
import dependency_contract as contract  # noqa: E402

PROD = ROOT / '.cache/prod'
JAVA = os.environ.get('IB_JAVA') or shutil.which('java') or 'java'


def _sha1(path: Path) -> str:
    h = hashlib.sha1()
    with path.open('rb') as f:
        for chunk in iter(lambda: f.read(1 << 20), b''):
            h.update(chunk)
    return h.hexdigest()


def _get(url: str, target: Path, sha1: str | None = None) -> Path:
    if target.is_file() and (sha1 is None or _sha1(target) == sha1):
        return target
    target.parent.mkdir(parents=True, exist_ok=True)
    partial = target.with_suffix(target.suffix + '.part')
    request = urllib.request.Request(url, headers={'User-Agent': contract.USER_AGENT})
    try:
        with urllib.request.urlopen(request, timeout=300) as response, partial.open('wb') as out:
            shutil.copyfileobj(response, out)
    except OSError as e:
        partial.unlink(missing_ok=True)
        raise contract.ContractError(f'download failed: {url}: {e}') from e
    if sha1 is not None and _sha1(partial) != sha1:
        partial.unlink(missing_ok=True)
        raise contract.ContractError(f'{url}: SHA-1 mismatch (expected {sha1})')
    partial.replace(target)
    return target


def installer(manifest: dict) -> Path:
    spec = manifest['loaderInstaller']
    path = contract.CACHE / 'fixtures' / spec['sha256'][:16] / spec['file']
    if path.is_file() and contract.sha256_file(path) == spec['sha256']:
        return path
    return contract.download(spec['url'], path, spec['sha256'])


def _names(manifest: dict) -> tuple[str, str]:
    platform_ = manifest['platform']
    return platform_['minecraft'], platform_['forge']


def install_server(manifest: dict) -> Path:
    mc, forge = _names(manifest)
    base = PROD / f'forge-{mc}-{forge}-server'
    marker = base / '.installed'
    args_file = base / f'libraries/net/minecraftforge/forge/{mc}-{forge}/unix_args.txt'
    if marker.is_file() and args_file.is_file():
        return base
    base.mkdir(parents=True, exist_ok=True)
    jar = installer(manifest)
    with (base / 'installer.log').open('w') as log:
        result = subprocess.run([JAVA, '-jar', str(jar), '--installServer', str(base)], cwd=base, stdout=log, stderr=subprocess.STDOUT)
    if result.returncode != 0 or not args_file.is_file():
        raise contract.ContractError(f'Forge server install failed (exit {result.returncode}); see {base / "installer.log"}')
    marker.write_text(manifest['loaderInstaller']['sha256'] + '\n')
    return base


def server_command(base: Path, manifest: dict, memory: str = '2G') -> list[str]:
    mc, forge = _names(manifest)
    return [JAVA, f'-Xmx{memory}', f'@{base / f"libraries/net/minecraftforge/forge/{mc}-{forge}/unix_args.txt"}', 'nogui']


# ---------------------------------------------------------------------------------------------------------------------
# Client
# ---------------------------------------------------------------------------------------------------------------------

def _os_name() -> str:
    return {'Linux': 'linux', 'Darwin': 'osx', 'Windows': 'windows'}.get(platform.system(), 'linux')


def _allowed(rules: list | None) -> bool:
    """Mojang's library/argument rules for this OS, with no optional features enabled."""
    if not rules:
        return True
    allowed = False
    for rule in rules:
        if 'features' in rule:
            continue
        os_rule = rule.get('os')
        if os_rule and os_rule.get('name') not in (None, _os_name()):
            continue
        allowed = rule['action'] == 'allow'
    return allowed


def _version_json(base: Path, name: str) -> dict:
    return json.loads((base / 'versions' / name / f'{name}.json').read_text(encoding='utf-8'))


def install_client(manifest: dict) -> Path:
    mc, forge = _names(manifest)
    base = PROD / f'forge-{mc}-{forge}-client'
    version = f'{mc}-forge-{forge}'
    marker = base / '.installed'
    if marker.is_file():
        return base
    base.mkdir(parents=True, exist_ok=True)
    profiles = base / 'launcher_profiles.json'
    if not profiles.exists():
        profiles.write_text('{"profiles": {}, "selectedProfile": ""}\n')
    jar = installer(manifest)
    with (base / 'installer.log').open('w') as log:
        result = subprocess.run([JAVA, '-jar', str(jar), '--installClient', str(base)], cwd=base, stdout=log, stderr=subprocess.STDOUT)
    if result.returncode != 0 or not (base / 'versions' / version / f'{version}.json').is_file():
        raise contract.ContractError(f'Forge client install failed (exit {result.returncode}); see {base / "installer.log"}')
    vanilla = base / 'versions' / mc / f'{mc}.json'
    if not vanilla.is_file():
        # Launchers fetch Minecraft's own version file from Mojang's manifest; the installer does not.
        listing = json.loads(_get('https://piston-meta.mojang.com/mc/game/version_manifest_v2.json', base / 'version_manifest_v2.json').read_text())
        entry = next((v for v in listing['versions'] if v['id'] == mc), None)
        if entry is None:
            raise contract.ContractError(f'Mojang\'s version manifest has no {mc}')
        _get(entry['url'], vanilla, entry['sha1'])
    # What a launcher adds: Minecraft's own libraries (the installer only fetches Forge's), each checked against Mojang's hash.
    for name in (mc, version):
        for library in _version_json(base, name).get('libraries', []):
            if not _allowed(library.get('rules')):
                continue
            artifact = library.get('downloads', {}).get('artifact')
            if artifact and artifact.get('url'):
                _get(artifact['url'], base / 'libraries' / artifact['path'], artifact.get('sha1'))
    data = _version_json(base, mc)
    client = data['downloads']['client']
    _get(client['url'], base / 'versions' / mc / f'{mc}.jar', client['sha1'])
    marker.write_text(manifest['loaderInstaller']['sha256'] + '\n')
    return base


def assets_dir(base: Path, manifest: dict) -> tuple[Path, str]:
    """The asset index and objects: the development asset cache when it holds this index, else a verified download."""
    mc, _ = _names(manifest)
    data = _version_json(base, mc)
    index = data['assetIndex']
    candidates = [Path(os.environ['IB_ASSETS_DIR'])] if os.environ.get('IB_ASSETS_DIR') else []
    candidates.append(Path.home() / '.gradle/caches/forge_gradle/assets')
    for candidate in candidates:
        if (candidate / 'indexes' / f'{index["id"]}.json').is_file():
            return candidate, index['id']
    target = base / 'assets'
    index_file = _get(index['url'], target / 'indexes' / f'{index["id"]}.json', index['sha1'])
    for obj in json.loads(index_file.read_text())['objects'].values():
        h = obj['hash']
        _get(f'https://resources.download.minecraft.net/{h[:2]}/{h}', target / 'objects' / h[:2] / h, h)
    return target, index['id']


def client_command(base: Path, manifest: dict, game_dir: Path, username: str, jvm_properties: dict[str, str],
                   extra_game_args: list[str] = (), memory: str = '3G') -> list[str]:
    """The launch command a launcher would build from the Forge and Minecraft version files, offline."""
    mc, forge = _names(manifest)
    version = f'{mc}-forge-{forge}'
    forge_json, vanilla_json = _version_json(base, version), _version_json(base, mc)
    libraries, seen = [], set()
    for data in (forge_json, vanilla_json):  # Forge first: its versions win over Minecraft's for the same library
        for library in data.get('libraries', []):
            if not _allowed(library.get('rules')):
                continue
            artifact = library.get('downloads', {}).get('artifact')
            if not artifact:
                continue
            key = ':'.join(library['name'].split(':')[:2] + library['name'].split(':')[3:])
            if key in seen:
                continue
            seen.add(key)
            libraries.append(str(base / 'libraries' / artifact['path']))
    # As a launcher does for an inherited version: Minecraft's jar under the Forge version's own name, which Forge's
    # -DignoreList (…,${version_name}.jar) keeps off the module path (the patched game comes from Forge's libraries).
    game_jar = base / 'versions' / version / f'{version}.jar'
    if not game_jar.is_file():
        shutil.copy2(base / 'versions' / mc / f'{mc}.jar', game_jar)
    libraries.append(str(game_jar))
    assets, index = assets_dir(base, manifest)
    natives = game_dir / '.natives'
    natives.mkdir(parents=True, exist_ok=True)
    values = {
        'natives_directory': str(natives), 'launcher_name': 'dependency-matrix', 'launcher_version': '1',
        'classpath': os.pathsep.join(libraries), 'classpath_separator': os.pathsep, 'library_directory': str(base / 'libraries'),
        'version_name': version, 'game_directory': str(game_dir), 'assets_root': str(assets), 'assets_index_name': index,
        'auth_player_name': username, 'auth_uuid': hashlib.md5(f'OfflinePlayer:{username}'.encode()).hexdigest(),
        'auth_access_token': '0', 'clientid': '0', 'auth_xuid': '0', 'user_type': 'legacy', 'version_type': 'release',
        'user_properties': '{}',
    }

    def expand(arguments):
        out = []
        for argument in arguments:
            if isinstance(argument, dict):
                if not _allowed(argument.get('rules')):
                    continue
                value = argument['value']
                out += value if isinstance(value, list) else [value]
            else:
                out.append(argument)
        result = []
        for item in out:
            for key, value in values.items():
                item = item.replace('${' + key + '}', value)
            result.append(item)
        return result

    jvm = expand(vanilla_json['arguments']['jvm']) + expand(forge_json['arguments'].get('jvm', []))
    game = expand(vanilla_json['arguments']['game']) + expand(forge_json['arguments'].get('game', []))
    props = [f'-D{k}={v}' for k, v in jvm_properties.items()]
    return [JAVA, f'-Xmx{memory}'] + props + jvm + [forge_json['mainClass']] + game + list(extra_game_args)


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('what', choices=['install-server', 'install-client'])
    args = parser.parse_args(argv)
    manifest = contract.load_manifest()
    try:
        print(install_server(manifest) if args.what == 'install-server' else install_client(manifest))
    except contract.ContractError as e:
        print(f'BLOCKED: {e}', file=sys.stderr)
        return 2
    return 0


if __name__ == '__main__':
    sys.exit(main())
