#!/usr/bin/env python3
"""Exports or verifies the demonstration (Ponder) structures: vanilla structure templates under
assets/immersive_brewing/ponder/<name>.nbt, written deterministically (gzip with a fixed timestamp), and validates them by
reading them back (a renamed JSON file is not a schematic).

  python3 tools/generate_ponder.py            # --check (default)
  python3 tools/generate_ponder.py --write

Layouts (layer y=0 is the floor under Ponder's base plate; stations face north, toward Ponder's camera):
  kettle      5x2x5, Brewer's Kettle at (2,1,2)
  mortar      5x2x5, Apothecary's Mortar at (2,1,2)
  alembic     5x2x5, Alembic at (2,1,2)
  rack        5x2x5, Apothecary Rack at (2,1,2)
  workshop    7x2x5, Mortar at (1,1,2), Kettle at (3,1,2), Alembic at (5,1,2)
  cooperation 5x2x5, Kettle at (2,1,2) (two demonstrators stand at it)
  stands      5x2x5, Kettle at (1,1,2), brewing stand at (3,1,2)
  automation  5x3x5, Kettle at (2,1,2) with a hopper above it and a chest below the hopper chain, Rack at (4,1,2)
"""
import argparse
import gzip
import io
import struct
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / 'src/main/resources/assets/immersive_brewing/ponder'
DATA_VERSION = 3465  # Minecraft 1.20.1

TAG_END, TAG_INT, TAG_STRING, TAG_LIST, TAG_COMPOUND = 0, 3, 8, 9, 10


class Int(int):
    pass


def _name(out, name):
    data = name.encode('utf-8')
    out.write(struct.pack('>H', len(data)))
    out.write(data)


def _kind(value):
    if isinstance(value, Int):
        return TAG_INT
    if isinstance(value, str):
        return TAG_STRING
    if isinstance(value, list):
        return TAG_LIST
    if isinstance(value, dict):
        return TAG_COMPOUND
    raise TypeError(value)


def _payload(out, value):
    if isinstance(value, Int):
        out.write(struct.pack('>i', value))
    elif isinstance(value, str):
        _name(out, value)
    elif isinstance(value, list):
        kind = _kind(value[0]) if value else TAG_END
        out.write(struct.pack('>bi', kind, len(value)))
        for item in value:
            _payload(out, item)
    elif isinstance(value, dict):
        for key in value:
            out.write(struct.pack('>b', _kind(value[key])))
            _name(out, key)
            _payload(out, value[key])
        out.write(struct.pack('>b', TAG_END))
    else:
        raise TypeError(value)


def nbt(root):
    out = io.BytesIO()
    out.write(struct.pack('>b', TAG_COMPOUND))
    _name(out, '')
    _payload(out, root)
    packed = io.BytesIO()
    with gzip.GzipFile(fileobj=packed, mode='wb', mtime=0) as g:
        g.write(out.getvalue())
    return packed.getvalue()


def read(data):
    """Reads a gzipped NBT compound back (ints, strings, lists, compounds): the check that a file really is a template."""
    raw = io.BytesIO(gzip.decompress(data))

    def name():
        (n,) = struct.unpack('>H', raw.read(2))
        return raw.read(n).decode('utf-8')

    def payload(kind):
        if kind == TAG_INT:
            return struct.unpack('>i', raw.read(4))[0]
        if kind == TAG_STRING:
            return name()
        if kind == TAG_LIST:
            inner, n = struct.unpack('>bi', raw.read(5))
            return [payload(inner) for _ in range(n)]
        if kind == TAG_COMPOUND:
            out = {}
            while True:
                (k,) = struct.unpack('>b', raw.read(1))
                if k == TAG_END:
                    return out
                key = name()
                out[key] = payload(k)
        raise ValueError('unsupported tag %d' % kind)

    (kind,) = struct.unpack('>b', raw.read(1))
    if kind != TAG_COMPOUND:
        raise ValueError('not a compound')
    name()
    return payload(TAG_COMPOUND)


FLOOR_A = {'Name': 'minecraft:spruce_planks'}
FLOOR_B = {'Name': 'minecraft:stripped_spruce_wood', 'Properties': {'axis': 'x'}}


def station(block, lit=True):
    props = {'facing': 'north'}
    if lit:
        props['lit'] = 'false'
    return {'Name': 'immersive_brewing:' + block, 'Properties': props}


KETTLE = station('brewers_kettle')
MORTAR = station('apothecary_mortar')
ALEMBIC = station('alembic')
RACK = station('apothecary_rack', lit=False)
STAND = {'Name': 'minecraft:brewing_stand', 'Properties': {'has_bottle_0': 'false', 'has_bottle_1': 'false', 'has_bottle_2': 'false'}}
HOPPER = {'Name': 'minecraft:hopper', 'Properties': {'enabled': 'true', 'facing': 'down'}}
CHEST = {'Name': 'minecraft:chest', 'Properties': {'facing': 'north', 'type': 'single', 'waterlogged': 'false'}}


def template(width, height, depth, placed):
    palette = [FLOOR_A, FLOOR_B]
    blocks = []
    for x in range(width):
        for z in range(depth):
            blocks.append({'pos': [Int(x), Int(0), Int(z)], 'state': Int((x + z) % 2)})
    for (x, y, z), state in placed:
        if state not in palette:
            palette.append(state)
        blocks.append({'pos': [Int(x), Int(y), Int(z)], 'state': Int(palette.index(state))})
    return {
        'DataVersion': Int(DATA_VERSION),
        'size': [Int(width), Int(height), Int(depth)],
        'palette': palette,
        'blocks': blocks,
        'entities': [],
    }


LAYOUTS = {
    'kettle': template(5, 2, 5, [((2, 1, 2), KETTLE)]),
    'mortar': template(5, 2, 5, [((2, 1, 2), MORTAR)]),
    'alembic': template(5, 2, 5, [((2, 1, 2), ALEMBIC)]),
    'rack': template(5, 2, 5, [((2, 1, 2), RACK)]),
    'workshop': template(7, 2, 5, [((1, 1, 2), MORTAR), ((3, 1, 2), KETTLE), ((5, 1, 2), ALEMBIC)]),
    'cooperation': template(5, 2, 5, [((2, 1, 2), KETTLE)]),
    'stands': template(5, 2, 5, [((1, 1, 2), KETTLE), ((3, 1, 2), STAND)]),
    'automation': template(6, 3, 5, [((2, 1, 2), KETTLE), ((2, 2, 2), HOPPER), ((4, 1, 2), RACK), ((3, 2, 2), CHEST)]),
}


def validate(name, data):
    root = read(data)
    problems = []
    for key in ('DataVersion', 'size', 'palette', 'blocks', 'entities'):
        if key not in root:
            problems.append('%s: no %s' % (name, key))
    size = root.get('size', [0, 0, 0])
    for block in root.get('blocks', []):
        if not all(0 <= block['pos'][i] < size[i] for i in range(3)):
            problems.append('%s: block outside the size at %s' % (name, block['pos']))
        if not 0 <= block['state'] < len(root.get('palette', [])):
            problems.append('%s: unknown palette index %d' % (name, block['state']))
    return problems


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--write', action='store_true')
    parser.add_argument('--check', action='store_true')
    args = parser.parse_args()
    stale, problems = [], []
    for name, layout in LAYOUTS.items():
        data = nbt(layout)
        problems += validate(name, data)
        path = OUT / (name + '.nbt')
        if args.write:
            OUT.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
        elif not path.exists() or path.read_bytes() != data:
            stale.append(path.name)
        if path.exists():
            problems += validate(name + ' (on disk)', path.read_bytes())
    if OUT.exists():
        for path in OUT.glob('*.nbt'):
            if path.stem not in LAYOUTS:
                stale.append(path.name + ' (not generated)')
    if problems:
        print('\n'.join(problems))
        return 1
    if args.write:
        print('wrote %d demonstration structures' % len(LAYOUTS))
        return 0
    if stale:
        print('stale demonstration structures (run tools/generate_ponder.py --write): ' + ', '.join(stale))
        return 1
    print('demonstration structures up to date and readable (%d)' % len(LAYOUTS))
    return 0


if __name__ == '__main__':
    sys.exit(main())
