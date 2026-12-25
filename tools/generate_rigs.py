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
sys.path.insert(0, str(ROOT / 'tools'))
import art_ownership  # noqa: E402
import brewing_poses  # noqa: E402
import brewing_rigs  # noqa: E402

ASSETS = ROOT / 'src/main/resources/assets/immersive_brewing'
ASSETS_REL = 'src/main/resources/assets/immersive_brewing'


def dump(data):
    return (json.dumps(data, indent=2, ensure_ascii=False) + '\n').encode('utf-8')


def png(image):
    out = io.BytesIO()
    image.save(out, format='PNG', optimize=True)
    return out.getvalue()


def outputs():
    files = {}
    if brewing_rigs.RIGS:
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
    try:
        art_ownership.assert_no_overlap(
            (f'{ASSETS_REL}/{rel}' for rel in files),
            generator_name='tools/generate_rigs.py',
            root=ROOT,
        )
    except art_ownership.OwnershipError as exc:
        print(f'OWNERSHIP ERROR: {exc}', file=sys.stderr)
        return 1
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
    try:
        owned = art_ownership.authored_paths(root=ROOT, include_inferred=True, include_protected=False, include_java=False)
    except art_ownership.OwnershipError as exc:
        print(f'OWNERSHIP ERROR: {exc}', file=sys.stderr)
        return 1
    authored = {
        p[len(ASSETS_REL) + 1:]
        for p in owned
        if p.startswith(ASSETS_REL + '/')
    }
    expected = set(files) | authored
    for folder in ('geo', 'animations', 'textures/rig', 'player_animation'):
        folder_path = ASSETS / folder
        if not folder_path.is_dir():
            continue
        for path in folder_path.glob('*'):
            if not path.is_file():
                continue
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
