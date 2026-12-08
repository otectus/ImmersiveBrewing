#!/usr/bin/env python3
"""Exports or verifies the GeckoLib rigs (art/brewing_rigs.py) and the brewer's body clips (art/brewing_poses.py).

  python3 tools/generate_rigs.py            # --check (default): compare exports, write nothing
  python3 tools/generate_rigs.py --write    # export geo, animations, rig textures and player animations

Writes:
  assets/immersive_brewing/geo/<rig>.geo.json
  assets/immersive_brewing/animations/<rig>.animation.json
  assets/immersive_brewing/textures/rig/<rig>.png
  assets/immersive_brewing/player_animation/<clip>.json
"""
import argparse
import io
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / 'art'))
import brewing_poses  # noqa: E402
import brewing_rigs  # noqa: E402

ASSETS = ROOT / 'src/main/resources/assets/immersive_brewing'


def dump(data):
    return (json.dumps(data, indent=2, ensure_ascii=False) + '\n').encode('utf-8')


def png(image):
    out = io.BytesIO()
    image.save(out, format='PNG', optimize=True)
    return out.getvalue()


def outputs():
    files = {}
    atlas = png(brewing_rigs.texture())
    for name, build in brewing_rigs.RIGS.items():
        files['geo/%s.geo.json' % name] = dump(brewing_rigs.geometry(name, build()))
        files['animations/%s.animation.json' % name] = dump(brewing_rigs.animations(name))
        files['textures/rig/%s.png' % name] = atlas
    for name, clip in brewing_poses.all_clips().items():
        files['player_animation/%s.json' % name] = dump(clip)
    return files


def same_png(path, data):
    from PIL import Image
    try:
        a = Image.open(path).convert('RGBA')
        b = Image.open(io.BytesIO(data)).convert('RGBA')
    except OSError:
        return False
    return a.size == b.size and a.tobytes() == b.tobytes()


def validate(files):
    """Structural checks: every clip names existing bones; bone names are unique; parents exist."""
    problems = []
    for name, build in brewing_rigs.RIGS.items():
        bones = build()
        names = [b.name for b in bones]
        if len(set(names)) != len(names):
            problems.append('%s: duplicate bone names' % name)
        for b in bones:
            if b.parent and b.parent not in names:
                problems.append('%s: bone %s has unknown parent %s' % (name, b.name, b.parent))
        for clip_name, clip in brewing_rigs.animations(name)['animations'].items():
            for bone in clip['bones']:
                if bone not in names:
                    problems.append('%s#%s animates unknown bone %s' % (name, clip_name, bone))
    return problems


def main():
    parser = argparse.ArgumentParser()
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument('--write', action='store_true')
    mode.add_argument('--check', action='store_true')
    args = parser.parse_args()
    files = outputs()
    problems = validate(files)
    if problems:
        for p in problems:
            print('INVALID ' + p)
        return 1
    stale = []
    for rel, data in sorted(files.items()):
        path = ASSETS / rel
        if args.write:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
            continue
        if not path.exists():
            stale.append(rel + ' (missing)')
        elif rel.endswith('.png'):
            if not same_png(path, data):
                stale.append(rel)
        elif path.read_bytes() != data:
            stale.append(rel)
    if args.write:
        print('wrote %d files' % len(files))
        return 0
    authored = set()
    manifest_path = ROOT / 'art/authored_manifest.json'
    if manifest_path.is_file():
        manifest = json.loads(manifest_path.read_text(encoding='utf-8'))
        for entry in manifest.get('rigs', []):
            rel_geo = (ROOT / entry).relative_to(ASSETS).as_posix()
            authored.add(rel_geo)
            if rel_geo.startswith('geo/') and rel_geo.endswith('.geo.json'):
                rig_name = rel_geo[len('geo/'):-len('.geo.json')]
                authored.add(f'animations/{rig_name}.animation.json')
    expected = set(files) | authored
    for folder in ('geo', 'animations', 'textures/rig', 'player_animation'):
        for path in (ASSETS / folder).glob('*') if (ASSETS / folder).exists() else []:
            rel = path.relative_to(ASSETS).as_posix()
            if rel not in expected:
                stale.append(rel + ' (not generated)')
    if stale:
        for s in stale:
            print('STALE ' + s)
        print('run: python3 tools/generate_rigs.py --write')
        return 1
    print('rigs and body clips up to date (%d files)' % len(files))
    return 0


if __name__ == '__main__':
    sys.exit(main())
