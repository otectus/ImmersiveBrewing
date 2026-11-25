"""GeckoLib rigs of Immersive Brewing: the editable source of every .geo.json, .animation.json and rig texture.

Everything is authored in the renderers' own coordinates (model pixels of the north-facing station: x across the front, y up,
z away from the player; tools in their own frame with the working tip at the origin and the handle along +y), and converted
on export to GeckoLib's Bedrock convention, which mirrors x (GeckoLib's loader negates x of origins, pivots and positions,
and x/y of rotations). The Java side (client/presentation/geo) poses bones in game terms, so it never sees the mirror.

The rigs animate mechanisms only. Liquids (the Kettle's height field), materials in the bowl, bottles, doses, kits and every
item keep their procedural or ItemStack rendering, so potion identity, colour, glint and metadata stay exactly as before.

Rigs (bone names are the contract with client/presentation/geo/BrewingRigs.java and docs/ASSET_MANIFEST.md):

  kettle_apparatus   burner_knob (dial, turns with the burner step), carriage (slides on the spout pipe) > nozzle_valve,
                     lid (leaning behind the vessel), page (a leaf of the recipe stand, shown while it turns)
  mortar_tools       pestle (head, neck, handle), scraper > blade (flexes in contact); each in its own tool frame
  mortar_station     cup (the dose cup on its ledge), cover (the linen tied over a sealed bowl)
  alembic_apparatus  clamp (hood lever), fitting > fitting_pointer (purify / reclaim), burner_knob, handwheel (coolant),
                     diverter (fraction lever), drip (condensate nozzle at the diverter)
  apothecary_rack    tag_0 .. tag_5 (brass label hooks), latch (the carrier cradle's catch)

Clips (sampled at an explicit phase by RigClip, never on GeckoLib's model-wide clock; lengths in seconds):

  kettle_apparatus   burner_click (a turn's detent), spout_open (valve lever and nozzle, 0..1 progress), lid_lift (sealing or
                     opening), page_turn (another route on the stand)
  mortar_tools       pestle_press (the head drives down and squashes), scraper_flex (the blade bends in contact)
  mortar_station     cup_set (the gathered dose cup settles), cover_tie (the cloth drops over the bowl)
  alembic_apparatus  clamp_close (open to clamped, progress), fitting_swap, diverter_swing (receiver to waste, progress),
                     drip_pulse (a drop forms and falls, loop), receiver_seat
  apothecary_rack    tag_swing (a placed or taken bottle's tag), latch_close (a carrier docks, progress)

Run tools/generate_rigs.py --write to export, --check (default) to compare with the committed files.
"""
import math
import random

from PIL import Image

TEXTURE_SIZE = 64
CELL = 8

# Material swatches from the mod's own palettes (art/brewing_art.py): base colour, noise, streak direction. One 8x8 cell each.
MATERIALS = [
    ('iron', (76, 80, 86), 12, None),
    ('iron_dark', (52, 55, 60), 8, None),
    ('copper', (183, 112, 76), 14, 'x'),
    ('copper_dark', (151, 85, 57), 10, 'x'),
    ('patina', (86, 143, 119), 10, None),
    ('wood', (120, 85, 49), 14, 'y'),
    ('wood_dark', (96, 66, 40), 12, 'y'),
    ('steel', (150, 156, 162), 10, 'x'),
    ('brass', (204, 168, 92), 12, 'y'),
    ('stone', (133, 135, 130), 14, None),
    ('stone_light', (151, 153, 147), 10, None),
    ('ceramic', (226, 218, 198), 8, None),
    ('linen', (214, 188, 141), 10, 'x'),
    ('linen_dark', (183, 152, 105), 10, 'x'),
    ('paper', (235, 226, 203), 6, None),
    ('ink', (68, 52, 40), 4, None),
    ('wax', (170, 48, 44), 8, None),
    ('glass', (196, 222, 230), 6, None),
]


def material_index(name):
    for i, entry in enumerate(MATERIALS):
        if entry[0] == name:
            return i
    raise KeyError(name)


def cell(name):
    i = material_index(name)
    per_row = TEXTURE_SIZE // CELL
    return (i % per_row) * CELL, (i // per_row) * CELL


def texture():
    """The rig atlas: one noisy swatch per material (deterministic)."""
    img = Image.new('RGBA', (TEXTURE_SIZE, TEXTURE_SIZE), (0, 0, 0, 0))
    px = img.load()
    for index, (name, base, noise, streak) in enumerate(MATERIALS):
        rng = random.Random(2000 + index)
        u0, v0 = cell(name)
        lines = [rng.uniform(-1, 1) for _ in range(CELL)]
        for y in range(CELL):
            for x in range(CELL):
                n = rng.uniform(-1, 1) * noise * 0.5
                if streak == 'x':
                    n += lines[y] * noise * 0.6
                elif streak == 'y':
                    n += lines[x] * noise * 0.6
                alpha = 210 if name == 'glass' else 255
                px[u0 + x, v0 + y] = tuple(max(0, min(255, int(round(c + n)))) for c in base) + (alpha,)
    return img


# ---------------------------------------------------------------------------------------------------- geometry

class Bone:
    def __init__(self, name, pivot=(0, 0, 0), parent=None, rotation=None):
        self.name = name
        self.pivot = pivot
        self.parent = parent
        self.rotation = rotation
        self.cubes = []

    def box(self, a, b, material, rotation=None, pivot=None):
        """An axis-aligned box from corner a to corner b (model pixels), optionally turned about pivot (game degrees)."""
        x0, y0, z0 = (min(a[i], b[i]) for i in range(3))
        x1, y1, z1 = (max(a[i], b[i]) for i in range(3))
        self.cubes.append(((x0, y0, z0), (x1, y1, z1), material, rotation, pivot))
        return self

    def centred(self, c, half, material, rotation=None, pivot=None):
        return self.box((c[0] - half[0], c[1] - half[1], c[2] - half[2]), (c[0] + half[0], c[1] + half[1], c[2] + half[2]),
                        material, rotation, pivot)


def r4(v):
    return round(float(v), 4) + 0.0


def mirror_point(p):
    return [r4(-p[0]), r4(p[1]), r4(p[2])]


def mirror_rotation(r):
    return [r4(-r[0]), r4(-r[1]), r4(r[2])]


def face_uv(material):
    u, v = cell(material)
    # A swatch region (inset by one texel) stretched over the face: material colour, not a pattern to align.
    return {'uv': [u + 1, v + 1], 'uv_size': [CELL - 2, CELL - 2]}


def cube_json(cube):
    (x0, y0, z0), (x1, y1, z1), material, rotation, pivot = cube
    size = [r4(x1 - x0), r4(y1 - y0), r4(z1 - z0)]
    out = {'origin': [r4(-x1), r4(y0), r4(z0)], 'size': size}
    if rotation:
        out['pivot'] = mirror_point(pivot if pivot else ((x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2))
        out['rotation'] = mirror_rotation(rotation)
    out['uv'] = {face: face_uv(material) for face in ('north', 'south', 'east', 'west', 'up', 'down')}
    return out


def geometry(name, bones, bounds=(2, 2)):
    out = []
    for bone in bones:
        entry = {'name': bone.name, 'pivot': mirror_point(bone.pivot)}
        if bone.parent:
            entry['parent'] = bone.parent
        if bone.rotation:
            entry['rotation'] = mirror_rotation(bone.rotation)
        if bone.cubes:
            entry['cubes'] = [cube_json(c) for c in bone.cubes]
        out.append(entry)
    return {
        'format_version': '1.12.0',
        'minecraft:geometry': [{
            'description': {
                'identifier': 'geometry.immersive_brewing.' + name,
                'texture_width': TEXTURE_SIZE,
                'texture_height': TEXTURE_SIZE,
                'visible_bounds_width': bounds[0],
                'visible_bounds_height': bounds[1],
                'visible_bounds_offset': [0, 1, 0],
            },
            'bones': out,
        }],
    }


def ring(bone, centre, radius, thickness, axis, material, segments=8, height=0.24):
    """A polygonal ring of short bars about `axis` ('x' or 'y') through `centre`."""
    chord = 2 * radius * math.tan(math.pi / segments) * 0.55
    for k in range(segments):
        angle = 360.0 * k / segments
        if axis == 'y':
            bone.box((centre[0] - chord, centre[1] - height / 2, centre[2] + radius - thickness / 2),
                     (centre[0] + chord, centre[1] + height / 2, centre[2] + radius + thickness / 2), material,
                     rotation=(0, angle, 0), pivot=centre)
        else:
            bone.box((centre[0] - height / 2, centre[1] + radius - thickness / 2, centre[2] - chord),
                     (centre[0] + height / 2, centre[1] + radius + thickness / 2, centre[2] + chord), material,
                     rotation=(angle, 0, 0), pivot=centre)


# --- the Brewer's Kettle (KettleRenderer: burner dial at 13.9/4.3/1.9, spout pipe at z 0.5..1.9, lid behind at z 15.2)

BURNER = (13.9, 4.3, 1.9)
CARRIAGE = (8.0, 9.55, 1.2)
LID = (5.5, 9.6, 15.2)
PAGE = (14.0, 7.6, 14.0)


def kettle_apparatus():
    root = Bone('root')
    knob = Bone('burner_knob', BURNER, 'root')
    knob.box((BURNER[0] - 0.8, BURNER[1], BURNER[2] - 0.8), (BURNER[0] + 0.8, BURNER[1] + 1.0, BURNER[2] + 0.8), 'iron')
    knob.box((BURNER[0] - 0.62, BURNER[1] + 1.0, BURNER[2] - 0.62), (BURNER[0] + 0.62, BURNER[1] + 1.12, BURNER[2] + 0.62), 'iron_dark')
    knob.box((BURNER[0] - 0.15, BURNER[1] + 1.0, BURNER[2] - 0.95), (BURNER[0] + 0.15, BURNER[1] + 1.25, BURNER[2] + 0.1), 'copper')
    # The knurl: four ribs that make a turn readable.
    for k in range(4):
        knob.box((BURNER[0] - 0.86, BURNER[1] + 0.2, BURNER[2] - 0.08), (BURNER[0] + 0.86, BURNER[1] + 0.8, BURNER[2] + 0.08), 'iron_dark',
                 rotation=(0, 45 * k, 0), pivot=BURNER)
    carriage = Bone('carriage', CARRIAGE, 'root')
    x = CARRIAGE[0]
    carriage.box((x - 0.6, 8.9, 0.5), (x + 0.6, 10.2, 1.9), 'copper')
    carriage.box((x - 0.68, 9.9, 0.42), (x + 0.68, 10.28, 1.98), 'copper_dark')
    carriage.box((x - 0.25, 9.45, -1.4), (x + 0.25, 9.8, 0.5), 'copper')
    valve = Bone('nozzle_valve', (x, 9.62, -1.1), 'carriage')
    valve.box((x - 0.3, 9.2, -1.45), (x + 0.3, 9.45, -0.75), 'copper_dark')
    valve.box((x - 0.08, 9.8, -1.18), (x + 0.08, 10.7, -1.02), 'brass')
    valve.centred((x, 10.75, -1.1), (0.18, 0.1, 0.18), 'wood_dark')
    lid = Bone('lid', LID, 'root', rotation=(-78, 0, 0))
    lid.box((LID[0] - 2.5, LID[1] - 0.25, LID[2]), (LID[0] + 2.5, LID[1] + 0.25, LID[2] + 5.4), 'wood')
    lid.box((LID[0] - 2.3, LID[1] - 0.3, LID[2] + 0.4), (LID[0] + 2.3, LID[1] - 0.25, LID[2] + 0.7), 'wood_dark')
    lid.box((LID[0] - 2.3, LID[1] - 0.3, LID[2] + 4.7), (LID[0] + 2.3, LID[1] - 0.25, LID[2] + 5.0), 'wood_dark')
    lid.box((LID[0] - 0.5, LID[1] + 0.25, LID[2] + 2.2), (LID[0] + 0.5, LID[1] + 0.9, LID[2] + 3.2), 'iron')
    page = Bone('page', PAGE, 'root')
    page.box((PAGE[0] - 1.6, PAGE[1] - 2.2, PAGE[2] - 0.03), (PAGE[0], PAGE[1] + 2.2, PAGE[2] + 0.03), 'paper')
    page.box((PAGE[0] - 1.3, PAGE[1] + 1.2, PAGE[2] - 0.05), (PAGE[0] - 0.3, PAGE[1] + 1.35, PAGE[2] - 0.03), 'ink')
    page.box((PAGE[0] - 1.3, PAGE[1] + 0.6, PAGE[2] - 0.05), (PAGE[0] - 0.5, PAGE[1] + 0.75, PAGE[2] - 0.03), 'ink')
    return [root, knob, carriage, valve, lid, page]


# --- the Apothecary's Mortar tools, each in its own frame (tip at the origin, the handle along +y)

def mortar_tools():
    root = Bone('root')
    pestle = Bone('pestle', (0, 0, 0), 'root')
    pestle.box((-0.85, 0, -0.85), (0.85, 1.4, 0.85), 'stone')
    pestle.box((-0.95, 0.35, -0.4), (0.95, 1.05, 0.4), 'stone_light')
    pestle.box((-0.6, 1.4, -0.6), (0.6, 2.0, 0.6), 'stone')
    pestle.box((-0.4, 2.0, -0.4), (0.4, 9.4, 0.4), 'wood')
    pestle.box((-0.46, 7.8, -0.46), (0.46, 9.0, 0.46), 'wood_dark')
    scraper = Bone('scraper', (0, 1.5, 0), 'root')
    scraper.box((-0.3, 1.5, -0.25), (0.3, 6.0, 0.25), 'wood')
    scraper.box((-0.36, 5.0, -0.3), (0.36, 5.6, 0.3), 'brass')
    blade = Bone('blade', (0, 1.5, 0), 'scraper')
    blade.box((-1.1, 0, -0.18), (1.1, 1.5, 0.18), 'wood')
    blade.box((-1.15, 0, -0.1), (1.15, 0.2, 0.1), 'wood_dark')
    return [root, pestle, scraper, blade]


# --- the Apothecary's Mortar station parts (MortarRenderer: dose cup ledge at 13..15.2/0.8/-1..1.2, bowl r 4 at 8/8)

CUP = (14.1, 0.8, 0.1)


def mortar_station():
    root = Bone('root')
    cup = Bone('cup', CUP, 'root')
    cup.box((13.0, 0.8, -1.0), (15.2, 2.6, 1.2), 'ceramic')
    cup.box((12.9, 2.45, -1.1), (15.3, 2.7, 1.3), 'ceramic')
    cup.box((15.2, 1.4, -0.2), (15.7, 2.2, 0.4), 'ceramic')
    cover = Bone('cover', (8.0, 9.6, 8.0), 'root')
    cover.box((3.4, 9.5, 3.4), (12.6, 9.75, 12.6), 'linen')
    # Two hanging ends of the tie, either side of the bowl.
    cover.box((3.3, 7.6, 7.6), (3.55, 9.6, 8.4), 'linen_dark')
    cover.box((12.45, 7.6, 7.6), (12.7, 9.6, 8.4), 'linen_dark')
    ring(cover, (8.0, 8.4, 8.0), 4.55, 0.22, 'y', 'linen_dark', segments=12, height=0.3)
    cover.centred((8.0, 9.85, 8.0), (0.5, 0.12, 0.5), 'wax')
    return [root, cup, cover]


# --- the Alembic (AlembicRenderer: clamp lever at 1.8/10.4/8.3, fitting at 7.9/11.4/8.4, burner dial at 8.5/3/2,
#     coolant handwheel at 15.2/8.7/12.2, diverter lever at 12.2/7.4/8.0)

CLAMP = (1.8, 10.4, 8.3)
FITTING = (7.9, 11.4, 8.4)
DIAL = (8.5, 3.0, 2.0)
WHEEL = (15.2, 8.7, 12.2)
DIVERTER = (12.2, 7.4, 8.0)
DRIP = (12.2, 6.9, 8.0)


def alembic_apparatus():
    root = Bone('root')
    clamp = Bone('clamp', CLAMP, 'root')
    clamp.box((CLAMP[0] - 0.35, CLAMP[1] - 0.35, CLAMP[2] - 1.2), (CLAMP[0] + 0.35, CLAMP[1] + 2.4, CLAMP[2] + 1.2), 'steel')
    clamp.box((CLAMP[0] - 0.5, CLAMP[1] + 2.0, CLAMP[2] - 0.4), (CLAMP[0] + 0.5, CLAMP[1] + 2.6, CLAMP[2] + 0.4), 'iron')
    clamp.centred((CLAMP[0], CLAMP[1], CLAMP[2]), (0.45, 0.45, 0.45), 'brass')
    fitting = Bone('fitting', FITTING, 'root')
    fitting.box((FITTING[0], FITTING[1] - 1.1, FITTING[2] - 1.1), (FITTING[0] + 0.4, FITTING[1] + 1.1, FITTING[2] + 1.1), 'copper')
    fitting.box((FITTING[0] - 0.05, FITTING[1] + 0.7, FITTING[2] - 0.15), (FITTING[0] + 0.02, FITTING[1] + 0.95, FITTING[2] + 0.15), 'patina')
    fitting.box((FITTING[0] - 0.05, FITTING[1] - 0.15, FITTING[2] + 0.7), (FITTING[0] + 0.02, FITTING[1] + 0.15, FITTING[2] + 0.95), 'linen')
    pointer = Bone('fitting_pointer', FITTING, 'fitting')
    pointer.box((FITTING[0] + 0.4, FITTING[1] - 0.15, FITTING[2] - 0.15), (FITTING[0] + 0.7, FITTING[1] + 1.0, FITTING[2] + 0.15), 'iron')
    knob = Bone('burner_knob', DIAL, 'root')
    knob.box((DIAL[0] - 0.8, DIAL[1], DIAL[2] - 0.8), (DIAL[0] + 0.8, DIAL[1] + 1.0, DIAL[2] + 0.8), 'iron')
    knob.box((DIAL[0] - 0.15, DIAL[1] + 1.0, DIAL[2] - 0.95), (DIAL[0] + 0.15, DIAL[1] + 1.25, DIAL[2] + 0.1), 'copper')
    for k in range(4):
        knob.box((DIAL[0] - 0.86, DIAL[1] + 0.2, DIAL[2] - 0.08), (DIAL[0] + 0.86, DIAL[1] + 0.8, DIAL[2] + 0.08), 'iron_dark',
                 rotation=(0, 45 * k, 0), pivot=DIAL)
    wheel = Bone('handwheel', WHEEL, 'root')
    ring(wheel, WHEEL, 1.3, 0.24, 'x', 'steel', segments=8, height=0.36)
    wheel.box((WHEEL[0] - 0.15, WHEEL[1] - 1.2, WHEEL[2] - 0.12), (WHEEL[0] + 0.15, WHEEL[1] + 1.2, WHEEL[2] + 0.12), 'iron')
    wheel.box((WHEEL[0] - 0.15, WHEEL[1] - 0.12, WHEEL[2] - 1.2), (WHEEL[0] + 0.15, WHEEL[1] + 0.12, WHEEL[2] + 1.2), 'iron')
    wheel.centred((WHEEL[0] + 0.25, WHEEL[1] + 1.3, WHEEL[2]), (0.16, 0.16, 0.16), 'wood_dark')
    diverter = Bone('diverter', DIVERTER, 'root')
    diverter.box((DIVERTER[0] - 0.2, DIVERTER[1], DIVERTER[2] - 0.2), (DIVERTER[0] + 0.2, DIVERTER[1] + 0.3, DIVERTER[2] + 2.0), 'copper')
    diverter.box((DIVERTER[0] - 0.35, DIVERTER[1], DIVERTER[2] + 1.7), (DIVERTER[0] + 0.35, DIVERTER[1] + 0.6, DIVERTER[2] + 2.2), 'wood')
    diverter.centred(DIVERTER, (0.32, 0.18, 0.32), 'brass')
    drip = Bone('drip', DRIP, 'root')
    drip.box((DRIP[0] - 0.22, DRIP[1] - 0.5, DRIP[2] - 0.22), (DRIP[0] + 0.22, DRIP[1], DRIP[2] + 0.22), 'copper_dark')
    drip.centred((DRIP[0], DRIP[1] - 0.62, DRIP[2]), (0.1, 0.12, 0.1), 'glass')
    return [root, clamp, fitting, pointer, knob, wheel, diverter, drip]


# --- the Apothecary Rack (ApothecaryRackRenderer: columns at x 2.88 + 5.12 k, label rows at y 8 and 1, front z 1.85)

def apothecary_rack():
    root = Bone('root')
    bones = [root]
    for i in range(6):
        column, row = i % 3, i // 3
        x = (0.18 + column * 0.32) * 16
        y = 9.5 if row == 0 else 2.5
        tag = Bone('tag_%d' % i, (x, y, 1.6), 'root')
        tag.box((x - 0.12, y - 0.6, 1.5), (x + 0.12, y, 1.7), 'brass')
        tag.centred((x, y - 0.75, 1.6), (0.2, 0.2, 0.08), 'brass')
        bones.append(tag)
    latch = Bone('latch', (8.0, 1.6, 0.9), 'root')
    latch.box((5.2, 1.4, 0.7), (10.8, 1.75, 1.1), 'iron')
    latch.box((7.6, 1.75, 0.65), (8.4, 2.2, 1.15), 'brass')
    bones.append(latch)
    return bones


RIGS = {
    'kettle_apparatus': kettle_apparatus,
    'mortar_tools': mortar_tools,
    'mortar_station': mortar_station,
    'alembic_apparatus': alembic_apparatus,
    'apothecary_rack': apothecary_rack,
}


# ---------------------------------------------------------------------------------------------------- animations

def channel(points, kind):
    out = {}
    for t, value in sorted(points.items()):
        easing = None
        if isinstance(value, tuple) and len(value) == 2 and isinstance(value[0], tuple):
            value, easing = value
        if kind == 'rotation':
            v = mirror_rotation(value)
        elif kind == 'position':
            v = mirror_point(value)
        else:
            v = [r4(c) for c in value]
        key = '%g' % t
        out[key] = {'vector': v, 'easing': easing} if easing else v
    return out


def clip(length, bones, loop=False):
    out = {'animation_length': length, 'bones': {}}
    if loop:
        out['loop'] = True
    for bone, channels in bones.items():
        out['bones'][bone] = {kind: channel(points, kind) for kind, points in channels.items()}
    return out


def animations(name):
    if name == 'kettle_apparatus':
        clips = {
            'burner_click': clip(0.3, {'burner_knob': {
                'position': {0.0: (0, 0, 0), 0.08: ((0, -0.12, 0), 'easeOutQuad'), 0.3: ((0, 0, 0), 'easeOutBack')}}}),
            'spout_open': clip(1.0, {
                'nozzle_valve': {'rotation': {0.0: (0, 0, 0), 1.0: ((-58, 0, 0), 'easeInOutSine')}},
                'carriage': {'position': {0.0: (0, 0, 0), 1.0: ((0, -0.18, 0), 'easeInOutSine')}}}),
            'lid_lift': clip(0.8, {'lid': {
                'rotation': {0.0: (0, 0, 0), 0.3: ((-14, 0, 0), 'easeOutQuad'), 0.62: ((3, 0, 0), 'easeInOutSine'),
                             0.8: ((0, 0, 0), 'easeOutQuad')},
                'position': {0.0: (0, 0, 0), 0.3: ((0, 0.35, 0), 'easeOutQuad'), 0.8: ((0, 0, 0), 'easeInQuad')}}}),
            'page_turn': clip(0.6, {'page': {
                'rotation': {0.0: (0, 0, 0), 0.45: ((0, 172, 0), 'easeInOutSine'), 0.6: ((0, 180, 0), 'easeOutQuad')},
                'position': {0.0: (0, 0, 0), 0.3: ((0, 0.2, -0.3), 'easeOutQuad'), 0.6: ((0, 0, 0), 'easeInQuad')}}}),
        }
    elif name == 'mortar_tools':
        clips = {
            'pestle_press': clip(0.5, {'pestle': {
                'scale': {0.0: (1, 1, 1), 0.15: ((1.06, 0.93, 1.06), 'easeOutQuad'), 0.5: ((1, 1, 1), 'easeOutBack')},
                'position': {0.0: (0, 0, 0), 0.15: ((0, -0.25, 0), 'easeOutQuad'), 0.5: ((0, 0, 0), 'easeInOutSine')}}}),
            'scraper_flex': clip(1.0, {'blade': {
                'rotation': {0.0: (0, 0, 0), 1.0: ((-16, 0, 0), 'easeOutQuad')}}}),
        }
    elif name == 'mortar_station':
        clips = {
            'cup_set': clip(0.6, {'cup': {
                'position': {0.0: (0, 0.9, 0), 0.32: ((0, 0, 0), 'easeInQuad'), 0.42: (0, 0.12, 0), 0.6: ((0, 0, 0), 'easeOutQuad')}}}),
            'cover_tie': clip(0.7, {'cover': {
                'position': {0.0: (0, 2.2, 0), 0.4: ((0, -0.08, 0), 'easeInQuad'), 0.7: ((0, 0, 0), 'easeOutQuad')},
                'scale': {0.0: (0.92, 1, 0.92), 0.4: ((1.03, 1, 1.03), 'easeOutQuad'), 0.7: ((1, 1, 1), 'easeOutQuad')}}}),
        }
    elif name == 'alembic_apparatus':
        clips = {
            'clamp_close': clip(1.0, {'clamp': {
                'rotation': {0.0: (0, 0, 55), 0.8: ((0, 0, -3), 'easeInOutSine'), 1.0: ((0, 0, 0), 'easeOutQuad')}}}),
            'fitting_swap': clip(1.0, {'fitting_pointer': {
                'rotation': {0.0: (0, 0, 0), 1.0: ((90, 0, 0), 'easeInOutSine')}}}),
            'diverter_swing': clip(1.0, {'diverter': {
                'rotation': {0.0: (0, 180, 0), 1.0: ((0, 270, 0), 'easeInOutSine')}}}),
            'drip_pulse': clip(1.0, {'drip': {
                'scale': {0.0: (1, 1, 1), 0.7: ((1.12, 1.3, 1.12), 'easeInQuad'), 0.8: ((1, 0.9, 1), 'easeOutQuad'), 1.0: (1, 1, 1)}}},
                loop=True),
            'receiver_seat': clip(0.5, {'diverter': {
                'position': {0.0: (0, 0, 0), 0.12: ((0, 0.15, 0), 'easeOutQuad'), 0.5: ((0, 0, 0), 'easeOutBack')}}}),
        }
    else:
        tags = {}
        for i in range(6):
            tags['tag_%d' % i] = {'rotation': {0.0: (0, 0, 0), 0.2: ((0, 0, 0), 'linear'), 0.35: ((-22, 0, 0), 'easeOutQuad'),
                                              0.6: ((12, 0, 0), 'easeInOutSine'), 0.85: ((-5, 0, 0), 'easeInOutSine'),
                                              1.0: ((0, 0, 0), 'easeOutQuad')}}
        clips = {'tag_swing': clip(1.0, {'tag_0': tags['tag_0']})}
        # One authored swing, shared by every tag through RigClip's bone remapping would hide which tag swings; each tag
        # gets its own copy so a pack can tune them separately.
        for i in range(1, 6):
            clips['tag_swing_%d' % i] = clip(1.0, {'tag_%d' % i: tags['tag_%d' % i]})
        clips['tag_swing_0'] = clips.pop('tag_swing')
        clips['latch_close'] = clip(1.0, {'latch': {
            'rotation': {0.0: (-70, 0, 0), 0.8: ((4, 0, 0), 'easeInOutSine'), 1.0: ((0, 0, 0), 'easeOutQuad')}}})
    return {'format_version': '1.8.0', 'animations': clips}
