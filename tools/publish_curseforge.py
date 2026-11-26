#!/usr/bin/env python3
"""Uploads exactly the validated jar to CurseForge, then downloads it back and compares it (handoff 7.7; docs/RELEASING.md).

Refuses to upload unless the jar's SHA-256 is the one in the release record and the record says approved (every required
matrix case PASS for those bytes, clean provenance). Release notes are the CHANGELOG section of the version, refused while
they describe the build as unreleased or in development. Relations come from the install manifest: CurseForge can only say
"requires Patchouli" or "Diegesis is optional", not which versions, so the notes carry the exact accepted ranges and recommended
files. After the
upload the file is fetched through the normal distribution path until it is available and its bytes and metadata are
compared with the record. Needs CURSEFORGE_TOKEN (an upload token). Run only by release.yml's protected publish job.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import sys
import time
import urllib.error
import urllib.request
import uuid
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / 'tools'))
import dependency_contract as contract  # noqa: E402

API = 'https://minecraft.curseforge.com/api'
PROJECT = 1762706  # immersive-brewing (curse.maven:immersive-brewing-1762706)


def request(method: str, url: str, token: str, body: bytes | None = None, content_type: str | None = None):
    headers = {'X-Api-Token': token, 'User-Agent': contract.USER_AGENT}
    if content_type:
        headers['Content-Type'] = content_type
    req = urllib.request.Request(url, data=body, method=method, headers=headers)
    with urllib.request.urlopen(req, timeout=300) as response:
        return json.loads(response.read().decode('utf-8'))


def game_version_ids(token: str, wanted: list[str]) -> list[int]:
    versions = request('GET', f'{API}/game/versions', token)
    ids = []
    for name in wanted:
        match = [v['id'] for v in versions if v.get('name') == name]
        if not match:
            raise contract.ContractError(f'CurseForge knows no game version named {name!r}')
        ids.append(match[0])
    return ids


def notes(version: str, install: dict) -> str:
    section, report = contract.release_notes(version)
    if not report.ok:
        raise contract.ContractError(report.render())
    lines = [section, '', '### Requirements (exactly what this file accepts)', '']
    for entry in install['required'] + install['optional']:
        r = entry.get('recommended') or {}
        need = 'required' if entry in install['required'] else 'optional'
        lines.append(f'- {entry["name"]} ({need}, {entry["side"].lower()}): `{entry["range"]}`'
                     + (f'; recommended {r["version"]} ({r["page"]})' if r.get('page') else ''))
    return '\n'.join(lines)


def multipart(fields: dict[str, str], file_field: str, path: Path) -> tuple[bytes, str]:
    boundary = uuid.uuid4().hex
    parts = []
    for name, value in fields.items():
        parts.append(f'--{boundary}\r\nContent-Disposition: form-data; name="{name}"\r\n\r\n{value}\r\n'.encode())
    parts.append(f'--{boundary}\r\nContent-Disposition: form-data; name="{file_field}"; filename="{path.name}"\r\n'
                 f'Content-Type: application/java-archive\r\n\r\n'.encode() + path.read_bytes() + b'\r\n')
    parts.append(f'--{boundary}--\r\n'.encode())
    return b''.join(parts), f'multipart/form-data; boundary={boundary}'


def verify_download(file_id: int, record: dict, deadline_s: int = 1800) -> None:
    """The published file, fetched like any pack would fetch it, is the validated jar."""
    url = f'https://www.cursemaven.com/curse/maven/immersive-brewing-{PROJECT}/{file_id}/immersive-brewing-{PROJECT}-{file_id}.jar'
    target = contract.CACHE / 'published' / str(file_id) / record['jar']
    target.parent.mkdir(parents=True, exist_ok=True)
    started = time.time()
    while True:
        try:
            req = urllib.request.Request(url, headers={'User-Agent': contract.USER_AGENT})
            with urllib.request.urlopen(req, timeout=120) as response:
                target.write_bytes(response.read())
            break
        except urllib.error.HTTPError as e:
            if time.time() - started > deadline_s:
                raise contract.ContractError(f'the uploaded file {file_id} never became downloadable ({e.code})') from e
            time.sleep(60)
    actual = hashlib.sha256(target.read_bytes()).hexdigest()
    if actual != record['sha256']:
        raise contract.ContractError(f'the published file {file_id} is {actual}, the validated jar {record["sha256"]}')
    with zipfile.ZipFile(target) as z:
        attributes = contract.parse_jar_manifest(z.read('META-INF/MANIFEST.MF').decode('utf-8'))
    if attributes.get('Build-Commit') != record['buildCommit'] or attributes.get('Implementation-Version') != record['version']:
        raise contract.ContractError(f'the published file\'s metadata differs: {attributes}')
    print(f'Published file {file_id} downloaded back: SHA-256 {actual}, Build-Commit {record["buildCommit"]}')


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('--jar', type=Path, required=True)
    parser.add_argument('--release-manifest', type=Path, required=True)
    parser.add_argument('--install-manifest', type=Path, required=True)
    parser.add_argument('--dry-run', action='store_true', help='check everything and print the upload metadata, upload nothing')
    args = parser.parse_args(argv)
    try:
        record = json.loads(args.release_manifest.read_text())
        install = json.loads(args.install_manifest.read_text())
        check = contract.verify_release(args.jar, record)
        if not check.ok:
            raise contract.ContractError(check.render())
        manifest = contract.load_manifest()
        policy = contract.check_install_manifest(install, manifest)
        if not policy.ok:
            raise contract.ContractError(policy.render())
        metadata = {'changelog': notes(record['version'], install), 'changelogType': 'markdown',
                    'displayName': f'Immersive Brewing {record["version"]}', 'releaseType': 'release',
                    'relations': {'projects': [{'slug': r['slug'], 'type': r['type']} for r in install['curseforgeRelations']]}}
        if args.dry_run:
            print(json.dumps(metadata, indent=2))
            return 0
        token = os.environ.get('CURSEFORGE_TOKEN')
        if not token:
            raise contract.ContractError('CURSEFORGE_TOKEN is not set')
        metadata['gameVersions'] = game_version_ids(token, [manifest['platform']['minecraft'], 'Forge', f'Java {manifest["platform"]["java"]}'])
        body, content_type = multipart({'metadata': json.dumps(metadata)}, 'file', args.jar)
        answer = request('POST', f'{API}/projects/{PROJECT}/upload-file', token, body, content_type)
        file_id = answer.get('id')
        if not isinstance(file_id, int):
            raise contract.ContractError(f'CurseForge did not return a file id: {answer}')
        print(f'Uploaded {args.jar.name} as CurseForge file {file_id}')
        verify_download(file_id, record)
    except (contract.ContractError, urllib.error.URLError, OSError, KeyError, json.JSONDecodeError) as e:
        print(f'NOT PUBLISHED: {e}', file=sys.stderr)
        return 1
    return 0


if __name__ == '__main__':
    sys.exit(main())
