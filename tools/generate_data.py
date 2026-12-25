#!/usr/bin/env python3
"""Generates Immersive Brewing's JSON resources from the tables below.

  python3 tools/generate_data.py            # --check (default): verify every generated file exists and matches
  python3 tools/generate_data.py --write    # write every generated file

Covers: the vanilla infusion plans (every mix of PotionBrewing.bootStrap in Forge 1.20.1-47.4.23, for drinkable,
splash and lingering bottles), the generic container conversions, reagent and brew profiles, the hands-on workshop
profiles that refine them (1.2) and the client presentation profiles they name (1.2.0 close-up workshop), Alembic recipes,
crafting recipes, block loot tables, tags, blockstates and block/item models, and the data for the optional potion mods
under compat/ (plans, reagent profiles, effect policies and Alembic recipes, each conditioned on its mod). Hand-written files (lang, the spec's
swiftness example, advancements) are not touched.
"""
import argparse
import hashlib
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / 'src/main/resources'
DATA = RES / 'data/immersive_brewing'
ASSETS = RES / 'assets/immersive_brewing'
MOD = 'immersive_brewing'

# ---- vanilla mixes (from net.minecraft.world.item.alchemy.PotionBrewing.bootStrap, 1.20.1) ----
# (from potion, reagent item, to potion)
MIXES = [
    ('water', 'glistering_melon_slice', 'mundane'), ('water', 'ghast_tear', 'mundane'), ('water', 'rabbit_foot', 'mundane'),
    ('water', 'blaze_powder', 'mundane'), ('water', 'spider_eye', 'mundane'), ('water', 'sugar', 'mundane'),
    ('water', 'magma_cream', 'mundane'), ('water', 'glowstone_dust', 'thick'), ('water', 'redstone', 'mundane'),
    ('water', 'nether_wart', 'awkward'),
    ('awkward', 'golden_carrot', 'night_vision'), ('night_vision', 'redstone', 'long_night_vision'),
    ('night_vision', 'fermented_spider_eye', 'invisibility'), ('long_night_vision', 'fermented_spider_eye', 'long_invisibility'),
    ('invisibility', 'redstone', 'long_invisibility'),
    ('awkward', 'magma_cream', 'fire_resistance'), ('fire_resistance', 'redstone', 'long_fire_resistance'),
    ('awkward', 'rabbit_foot', 'leaping'), ('leaping', 'redstone', 'long_leaping'), ('leaping', 'glowstone_dust', 'strong_leaping'),
    ('leaping', 'fermented_spider_eye', 'slowness'), ('long_leaping', 'fermented_spider_eye', 'long_slowness'),
    ('slowness', 'redstone', 'long_slowness'), ('slowness', 'glowstone_dust', 'strong_slowness'),
    ('awkward', 'turtle_helmet', 'turtle_master'), ('turtle_master', 'redstone', 'long_turtle_master'),
    ('turtle_master', 'glowstone_dust', 'strong_turtle_master'),
    ('swiftness', 'fermented_spider_eye', 'slowness'), ('long_swiftness', 'fermented_spider_eye', 'long_slowness'),
    ('awkward', 'sugar', 'swiftness'), ('swiftness', 'redstone', 'long_swiftness'), ('swiftness', 'glowstone_dust', 'strong_swiftness'),
    ('awkward', 'pufferfish', 'water_breathing'), ('water_breathing', 'redstone', 'long_water_breathing'),
    ('awkward', 'glistering_melon_slice', 'healing'), ('healing', 'glowstone_dust', 'strong_healing'),
    ('healing', 'fermented_spider_eye', 'harming'), ('strong_healing', 'fermented_spider_eye', 'strong_harming'),
    ('harming', 'glowstone_dust', 'strong_harming'),
    ('poison', 'fermented_spider_eye', 'harming'), ('long_poison', 'fermented_spider_eye', 'harming'),
    ('strong_poison', 'fermented_spider_eye', 'strong_harming'),
    ('awkward', 'spider_eye', 'poison'), ('poison', 'redstone', 'long_poison'), ('poison', 'glowstone_dust', 'strong_poison'),
    ('awkward', 'ghast_tear', 'regeneration'), ('regeneration', 'redstone', 'long_regeneration'),
    ('regeneration', 'glowstone_dust', 'strong_regeneration'),
    ('awkward', 'blaze_powder', 'strength'), ('strength', 'redstone', 'long_strength'), ('strength', 'glowstone_dust', 'strong_strength'),
    ('water', 'fermented_spider_eye', 'weakness'), ('weakness', 'redstone', 'long_weakness'),
    ('awkward', 'phantom_membrane', 'slow_falling'), ('slow_falling', 'redstone', 'long_slow_falling'),
]
CONTAINERS = ['potion', 'splash_potion', 'lingering_potion']
BASES = {'water', 'awkward', 'mundane', 'thick'}

FAMILY = {
    'swiftness': 'light_foam', 'strength': 'dense_sediment', 'turtle_master': 'dense_sediment',
    'healing': 'delicate_shimmer', 'regeneration': 'delicate_shimmer', 'fire_resistance': 'magma_streaks',
    'water_breathing': 'suspended_bubbles', 'poison': 'dark_whorls', 'weakness': 'dark_whorls', 'harming': 'dark_whorls',
    'night_vision': 'aligning_glints', 'invisibility': 'aligning_glints', 'slow_falling': 'floating_motes',
    'leaping': 'floating_motes', 'slowness': 'floating_motes',
}


def family(potion):
    base = potion.removeprefix('long_').removeprefix('strong_')
    return FAMILY.get(base)


def role(src, reagent, dst):
    if src == 'water' and dst in BASES:
        return 'bloom', 'base'
    if reagent in ('redstone', 'glowstone_dust'):
        return 'settle', 'modifier'
    if reagent == 'fermented_spider_eye' and src != 'water':
        return 'infuse', 'corruption'
    return 'infuse', 'effect'


def infusion(src, reagent, dst, container):
    phase, rl = role(src, reagent, dst)
    recipe = {
        'type': f'{MOD}:infusion',
        'schema_version': 1,
        'adapter': f'{MOD}:forge_registry',
        'input': {'item': f'minecraft:{container}', 'potion': f'minecraft:{src}', 'match': 'canonical'},
        'steps': [{'reagent': {'item': f'minecraft:{reagent}'}, 'phase': phase, 'role': rl}],
        'expected_output': {'item': f'minecraft:{container}', 'potion': f'minecraft:{dst}'},
        'batch': {'max_servings': 6, 'servings_per_reagent': 3},
    }
    profile = family(dst)
    if profile:
        recipe['brew_profile'] = f'{MOD}:{profile}'
    if rl in ('effect', 'corruption') and reagent in PREPARABLE:
        recipe['steps'][0]['preparation_profile'] = f'{MOD}:{reagent}'
    return recipe


# ---- reagent profiles ----
# reagent: (mode, duration, endpoint, pressure limit, overwork, reaction profile, cooling, sensitivity)
PREPARABLE = {
    'sugar': ('crystalline', 240, [0.60, 0.78], 0.70, 0.86, 'light_foam', 0.08, 0.65),
    'blaze_powder': ('crystalline', 220, [0.62, 0.80], 0.65, 0.88, 'dense_sediment', 0.05, 1.0),
    'glistering_melon_slice': ('fibrous', 260, [0.55, 0.75], 0.60, 0.85, 'delicate_shimmer', 0.07, 0.8),
    'ghast_tear': ('brittle', 220, [0.58, 0.76], 0.65, 0.86, 'delicate_shimmer', 0.06, 0.7),
    'magma_cream': ('liquid', 260, [0.60, 0.80], 0.80, 0.90, 'magma_streaks', 0.03, 1.0),
    'pufferfish': ('soft', 260, [0.55, 0.75], 0.50, 0.85, 'suspended_bubbles', 0.10, 0.9),
    'golden_carrot': ('fibrous', 260, [0.58, 0.78], 0.60, 0.87, 'aligning_glints', 0.07, 0.8),
    'spider_eye': ('soft', 240, [0.55, 0.75], 0.50, 0.85, 'dark_whorls', 0.07, 1.0),
    'fermented_spider_eye': ('soft', 240, [0.55, 0.75], 0.50, 0.85, 'dark_whorls', 0.07, 1.2),
    'rabbit_foot': ('fibrous', 240, [0.55, 0.75], 0.60, 0.85, 'floating_motes', 0.06, 0.8),
    'phantom_membrane': ('fibrous', 260, [0.58, 0.78], 0.55, 0.87, 'floating_motes', 0.06, 0.9),
    'turtle_helmet': ('brittle', 280, [0.55, 0.72], 0.75, 0.84, 'dense_sediment', 0.10, 1.0),
}
# Catalysts and modifiers: no preparation (spec 6), but they still cool the brew when added.
UNPREPARED = {'nether_wart': 0.04, 'redstone': 0.03, 'glowstone_dust': 0.03, 'gunpowder': 0.04, 'dragon_breath': 0.05}


def reagent_profile(item):
    if item in PREPARABLE:
        mode, duration, endpoint, limit, overwork, profile, cooling, sensitivity = PREPARABLE[item]
        out = {'schema_version': 1, 'priority': 100, 'selector': {'items': [f'minecraft:{item}']},
               'preparation': {'mode': mode, 'duration_ticks': duration, 'endpoint': endpoint, 'pressure_limit': limit,
                               'overwork_threshold': overwork},
               'reaction': {'profile': f'{MOD}:{profile}', 'addition_cooling': cooling, 'foam_sensitivity': sensitivity}}
        return out
    return {'schema_version': 1, 'priority': 100, 'selector': {'items': [f'minecraft:{item}']},
            'reaction': {'addition_cooling': UNPREPARED[item], 'sensitivity': 1.0}}


# ---- brew profiles: infuse (and optional settle) reactions ----
ALL_DISTURBANCES = ['cold_draft', 'burner_flare', 'surge']
BUILTIN_FAMILIES = [
    'generic', 'light_foam', 'dense_sediment', 'delicate_shimmer',
    'magma_streaks', 'suspended_bubbles', 'dark_whorls', 'aligning_glints', 'floating_motes',
]
CUSTOM_FAMILIES = {
    'arcane_resonance': {
        'schema_version': 1, 'preset': 'aligning_glints', 'visual_preset': 'aligning_glints',
        'accent': '#8C64FF', 'display_name': 'Arcane Resonance',
        'cue': 'Aetheric rings chime on surface folds; ease back once dissolved.',
        'temperature': {'ideal': [0.42, 0.56]}, 'dose_kick': 0.34,
        'agitation': {'calm_ceiling': 0.52, 'overstir_gain': 0.90, 'minimum_circulation': 0.16,
                      'still_gain': 0.12, 'incorporation_rate': 0.72, 'posture': 'surface', 'posture_weight': 0.70},
        'heat_response': {'onset': 0.72, 'growth': 0.70, 'decay': 0.35},
        'settling': {'rest_decay': 0.36, 'rest_seconds': 3.5},
    },
    'viscous_ichor': {
        'schema_version': 1, 'preset': 'magma_streaks', 'visual_preset': 'magma_streaks',
        'accent': '#9E3452', 'display_name': 'Viscous Ichor',
        'cue': 'Thick ichor pools below; sweep slowly across the base when warm.',
        'temperature': {'ideal': [0.52, 0.68]}, 'dose_kick': 0.42,
        'agitation': {'calm_ceiling': 0.62, 'overstir_gain': 0.65, 'minimum_circulation': 0.18,
                      'still_gain': 0.15, 'incorporation_rate': 0.60, 'posture': 'bottom', 'posture_weight': 0.75},
        'heat_response': {'onset': 0.84, 'growth': 0.55, 'decay': 0.32},
        'settling': {'rest_decay': 0.30, 'rest_seconds': 4.0},
    },
    'volatile_spores': {
        'schema_version': 1, 'preset': 'floating_motes', 'visual_preset': 'floating_motes',
        'accent': '#6FE89A', 'display_name': 'Volatile Spores',
        'cue': 'Spores skate on top; fold gently at the surface and guard heat.',
        'temperature': {'ideal': [0.36, 0.50]}, 'dose_kick': 0.38,
        'agitation': {'calm_ceiling': 0.44, 'overstir_gain': 1.15, 'minimum_circulation': 0.10,
                      'still_gain': 0.08, 'incorporation_rate': 0.68, 'posture': 'surface', 'posture_weight': 0.65},
        'heat_response': {'onset': 0.62, 'growth': 1.05, 'decay': 0.40},
        'settling': {'rest_decay': 0.40, 'rest_seconds': 3.0},
    },
    'crystalline_bloom': {
        'schema_version': 1, 'preset': 'dense_sediment', 'visual_preset': 'aligning_glints',
        'accent': '#5AE2E8', 'display_name': 'Crystalline Bloom',
        'cue': 'Grains bed down fast; sweep broad bottom arcs and settle patiently.',
        'temperature': {'ideal': [0.48, 0.64]}, 'dose_kick': 0.36,
        'agitation': {'calm_ceiling': 0.58, 'overstir_gain': 0.75, 'minimum_circulation': 0.22,
                      'still_gain': 0.18, 'incorporation_rate': 0.66, 'posture': 'bottom', 'posture_weight': 0.72},
        'heat_response': {'onset': 0.80, 'growth': 0.55, 'decay': 0.35},
        'settling': {'rest_decay': 0.28, 'rest_seconds': 4.5},
    },
}


def reaction_family_def(name):
    if name in CUSTOM_FAMILIES:
        return CUSTOM_FAMILIES[name]
    return {'schema_version': 1, 'preset': name}


BREW = {
    'generic': {'infuse': ('none', [0.46, 0.60], [0.25, 0.55]), 'accent': '#E8EEF8', 'particle': 'steam'},
    'light_foam': {'infuse': ('light_foam', [0.46, 0.60], [0.30, 0.58]), 'accent': '#F4F6FF', 'particle': 'foam'},
    'dense_sediment': {'infuse': ('dense_sediment', [0.50, 0.64], [0.25, 0.52]), 'accent': '#7A1E1E', 'particle': 'steam'},
    'delicate_shimmer': {'infuse': ('delicate_shimmer', [0.38, 0.52], [0.10, 0.36]), 'accent': '#FFE0F0', 'particle': 'glint'},
    'magma_streaks': {'infuse': ('magma_streaks', [0.50, 0.66], [0.40, 0.70]),
                      'settle': ('settle_clear', [0.30, 0.42], [0.0, 0.22]), 'accent': '#FF8A30', 'particle': 'steam'},
    'suspended_bubbles': {'infuse': ('suspended_bubbles', [0.44, 0.58], [0.25, 0.55]), 'accent': '#A0D8FF', 'particle': 'bubble'},
    'dark_whorls': {'infuse': ('dark_whorls', [0.42, 0.56], [0.05, 0.30]), 'accent': '#3A2A40', 'particle': 'steam'},
    'aligning_glints': {'infuse': ('aligning_glints', [0.44, 0.58], [0.20, 0.45]),
                        'settle': ('aligning_glints', [0.36, 0.48], [0.0, 0.22]), 'accent': '#FFF8C0', 'particle': 'glint'},
    'floating_motes': {'infuse': ('floating_motes', [0.44, 0.58], [0.15, 0.40]), 'accent': '#E8F0E0', 'particle': 'mote'},
    'arcane_resonance': {'infuse': ('aligning_glints', [0.42, 0.56], [0.22, 0.46]),
                         'settle': ('aligning_glints', [0.34, 0.46], [0.0, 0.20]), 'accent': '#8C64FF', 'particle': 'glint'},
    'viscous_ichor': {'infuse': ('magma_streaks', [0.52, 0.68], [0.36, 0.64]),
                      'settle': ('settle_clear', [0.32, 0.44], [0.0, 0.22]), 'accent': '#9E3452', 'particle': 'steam'},
    'volatile_spores': {'infuse': ('floating_motes', [0.36, 0.50], [0.14, 0.38]), 'accent': '#6FE89A', 'particle': 'mote'},
    'crystalline_bloom': {'infuse': ('dense_sediment', [0.48, 0.64], [0.28, 0.54]),
                          'settle': ('aligning_glints', [0.36, 0.48], [0.0, 0.22]), 'accent': '#5AE2E8', 'particle': 'glint'},
}


def brew_profile(name):
    spec = BREW[name]
    sig, heat, circ = spec['infuse']
    out = {'schema_version': 1, 'infuse': {'signature': sig, 'heat_band': heat, 'circulation_band': circ}}
    if 'settle' in spec:
        s, h, c = spec['settle']
        out['settle'] = {'signature': s, 'heat_band': h, 'circulation_band': c, 'initial_trouble': 0.3}
    out['disturbances'] = ALL_DISTURBANCES
    out['inertia'] = 1.0
    out['presentation'] = {'accent': spec['accent'], 'particle': spec['particle']}
    return out


# ---- workshop profiles (hands-on processes, 1.2): refine the reagent and brew profiles above ----
# Material operations and the effort window each preparation family rewards.
WORK_OPS = {'crystalline': ['press', 'grind', 'fold'], 'fibrous': ['press', 'grind', 'fold'], 'soft': ['press', 'grind', 'fold'],
            'brittle': ['press', 'grind', 'fold'], 'liquid': ['grind', 'fold', 'sweep']}
USEFUL_EFFORT = {'crystalline': [0.25, 0.70], 'fibrous': [0.25, 0.65], 'soft': [0.20, 0.55], 'brittle': [0.20, 0.60],
                 'liquid': [0.15, 0.50]}
# brew profile: (reaction family, ideal temperature, workable temperature, seconds per reaction step, seconds of rest)
BREW_WORKSHOP = {
    'generic': ('generic', [0.46, 0.60], [0.34, 0.74], 9.0, 3.0),
    'light_foam': ('light_foam', [0.46, 0.60], [0.34, 0.74], 9.0, 3.0),
    'dense_sediment': ('dense_sediment', [0.50, 0.64], [0.38, 0.78], 10.0, 4.0),
    'delicate_shimmer': ('delicate_shimmer', [0.38, 0.52], [0.26, 0.66], 9.0, 3.0),
    'magma_streaks': ('magma_streaks', [0.50, 0.66], [0.38, 0.80], 10.0, 3.0),
    'suspended_bubbles': ('suspended_bubbles', [0.44, 0.58], [0.32, 0.72], 9.0, 3.0),
    'dark_whorls': ('dark_whorls', [0.42, 0.56], [0.30, 0.70], 8.0, 3.0),
    'aligning_glints': ('aligning_glints', [0.44, 0.58], [0.32, 0.72], 9.0, 4.0),
    'floating_motes': ('floating_motes', [0.44, 0.58], [0.32, 0.72], 9.0, 3.0),
    'arcane_resonance': (f'{MOD}:arcane_resonance', None, None, 9.0, None),
    'viscous_ichor': (f'{MOD}:viscous_ichor', None, None, 10.0, None),
    'volatile_spores': (f'{MOD}:volatile_spores', None, None, 8.5, None),
    'crystalline_bloom': (f'{MOD}:crystalline_bloom', None, None, 10.0, None),
}


def preparation_workshop(item):
    mode, duration, endpoint, limit, overwork, profile, cooling, sensitivity = PREPARABLE[item]
    return {'schema_version': 1, 'kind': 'preparation', 'priority': 100, 'selector': {'items': [f'minecraft:{item}']},
            'source_profile': f'{MOD}:{item}', 'material': mode,
            'work': {'operations': WORK_OPS[mode], 'required_work': round(duration / 240, 2), 'max_work_per_tick': 0.05,
                     'useful_effort': USEFUL_EFFORT[mode], 'endpoint': endpoint, 'overwork_starts': overwork}}


def brewing_workshop(name):
    family, ideal, workable, step, rest = BREW_WORKSHOP[name]
    temp = {'inertia': 1.0}
    if ideal is not None:
        temp['ideal'] = ideal
    if workable is not None:
        temp['workable'] = workable
    treat = {'step_seconds': step}
    if rest is not None:
        treat['rest_seconds'] = rest
    return {'schema_version': 1, 'kind': 'brewing', 'target': f'{MOD}:{name}', 'reaction': family,
            'temperature': temp, 'treatment': treat, 'presentation': f'{MOD}:brewing/{name}'}


# ---- client presentation profiles (1.2.0 close-up workshop): how a batch looks, never what it costs or makes ----
# assets/<ns>/immersive_brewing/presentation/<path>.json, named by a workshop profile's `presentation` field.
PRESENTATION = {
    'generic': {'material': 'generic', 'liquid': {'clarity': 0.75, 'foam': '#F4F6FF'}, 'effects': {'bubbles': 0.5, 'steam': 0.5}},
    'light_foam': {'material': 'generic', 'liquid': {'clarity': 0.8, 'foam': '#FBFDFF'}, 'effects': {'bubbles': 0.7, 'steam': 0.4}},
    'dense_sediment': {'material': 'crystal', 'liquid': {'clarity': 0.45, 'foam': '#E8DCD0'}, 'effects': {'bubbles': 0.4, 'steam': 0.5},
                       'fragments': {'count': 4, 'scale': 1.2}},
    'delicate_shimmer': {'material': 'particulate', 'liquid': {'clarity': 0.95, 'foam': '#FFF0F8'}, 'effects': {'glints': 0.8, 'bubbles': 0.3}},
    'magma_streaks': {'material': 'paste', 'liquid': {'clarity': 0.5, 'foam': '#FFD8B0', 'tint': '#E06A1C'}, 'effects': {'bubbles': 0.6, 'steam': 0.7}},
    'suspended_bubbles': {'material': 'generic', 'liquid': {'clarity': 0.85, 'foam': '#E8F6FF'}, 'effects': {'bubbles': 1.0, 'steam': 0.3}},
    'dark_whorls': {'material': 'fibrous', 'liquid': {'clarity': 0.4, 'foam': '#D8D0E0'}, 'effects': {'bubbles': 0.4, 'steam': 0.4}},
    'aligning_glints': {'material': 'crystal', 'liquid': {'clarity': 0.9, 'foam': '#FFF8E0'}, 'effects': {'glints': 1.0, 'bubbles': 0.3}},
    'floating_motes': {'material': 'particulate', 'liquid': {'clarity': 0.9, 'foam': '#F0F8E8'}, 'effects': {'motes': 1.0, 'bubbles': 0.3}},
    'arcane_resonance': {'material': 'crystal', 'liquid': {'clarity': 0.92, 'foam': '#DDD0FF', 'tint': '#7E54F0'}, 'effects': {'glints': 1.0, 'bubbles': 0.4}},
    'viscous_ichor': {'material': 'paste', 'liquid': {'clarity': 0.42, 'foam': '#DFB8C4', 'tint': '#8C2845'}, 'effects': {'bubbles': 0.4, 'steam': 0.65}},
    'volatile_spores': {'material': 'particulate', 'liquid': {'clarity': 0.85, 'foam': '#D8F8E2', 'tint': '#54CC80'}, 'effects': {'motes': 1.0, 'bubbles': 0.5}},
    'crystalline_bloom': {'material': 'crystal', 'liquid': {'clarity': 0.78, 'foam': '#D6FAFA', 'tint': '#46CED8'},
                          'effects': {'glints': 0.85, 'bubbles': 0.35}, 'fragments': {'count': 4, 'scale': 1.1}},
}

# How each core reagent arrives in the liquid (handoff 8.2): its family, a colour for grains and trails, a size.
REAGENT_PRESENTATION = {
    'minecraft:nether_wart': ('fibrous', '#7A1E22', 1.1), 'minecraft:sugar': ('crystal', '#F4F1EA', 0.6),
    'minecraft:redstone': ('crystal', '#C41E1E', 0.6), 'minecraft:glowstone_dust': ('crystal', '#F2C94C', 0.6),
    'minecraft:gunpowder': ('crystal', '#5C5C5C', 0.6), 'minecraft:spider_eye': ('fibrous', '#8E1B2B', 1.0),
    'minecraft:fermented_spider_eye': ('fibrous', '#5A2A3A', 1.0), 'minecraft:magma_cream': ('paste', '#E06A1C', 1.1),
    'minecraft:blaze_powder': ('crystal', '#F08A24', 0.6), 'minecraft:ghast_tear': ('liquid', '#D8E8F0', 0.8),
    'minecraft:rabbit_foot': ('fibrous', '#C9A27E', 1.0), 'minecraft:glistering_melon_slice': ('particulate', '#F5D26B', 0.9),
    'minecraft:golden_carrot': ('fibrous', '#E8A33A', 1.0), 'minecraft:pufferfish': ('fibrous', '#D8B34A', 1.0),
    'minecraft:turtle_helmet': ('crystal', '#4F8A3C', 1.2), 'minecraft:phantom_membrane': ('particulate', '#B9C4D6', 0.9),
    'minecraft:dragon_breath': ('liquid', '#B04AD8', 0.8), 'minecraft:honey_bottle': ('paste', '#E8A82A', 1.0),
    'minecraft:sweet_berries': ('fibrous', '#B02A2A', 0.9), 'minecraft:glow_berries': ('fibrous', '#F0B040', 0.9),
}


def presentation_profile(name):
    out = {'schema_version': 1, 'station': 'kettle'}
    out.update(PRESENTATION[name])
    return out


def reagent_presentation():
    return {'schema_version': 1, 'reagents': {item: {'material': m, 'color': c, 'size': size}
                                               for item, (m, c, size) in REAGENT_PRESENTATION.items()}}


def distillation_workshop(recipe):
    return {'schema_version': 1, 'kind': 'distillation', 'target': f'{MOD}:{recipe}', 'fractions': [0.20, 0.78], 'run_seconds': 27.0}


# ---- crafting ----
def shaped(pattern, key, result, count=1, conditions=None):
    out = {'type': 'minecraft:crafting_shaped', 'category': 'misc', 'pattern': pattern, 'key': key,
           'result': {'item': result, 'count': count} if count != 1 else {'item': result}}
    if conditions:
        out['conditions'] = conditions
    return out


def shapeless(ingredients, result, count=1):
    return {'type': 'minecraft:crafting_shapeless', 'category': 'misc', 'ingredients': ingredients,
            'result': {'item': result, 'count': count} if count != 1 else {'item': result}}


CRAFTING = {
    'apothecary_mortar': shaped(['S S', 'PSP'], {'S': {'tag': 'minecraft:stone_crafting_materials'}, 'P': {'tag': 'minecraft:planks'}},
                                f'{MOD}:apothecary_mortar'),
    'brewers_kettle': shaped(['CBC', 'RLR', 'OOO'], {'C': {'item': 'minecraft:copper_ingot'}, 'B': {'item': 'minecraft:brewing_stand'},
                                                     'R': {'item': 'minecraft:brick'}, 'L': {'item': 'minecraft:cauldron'},
                                                     'O': {'tag': 'forge:cobblestone'}}, f'{MOD}:brewers_kettle'),
    'alembic': shaped(['CGC', 'CUC', 'RIR'], {'C': {'item': 'minecraft:copper_ingot'}, 'G': {'item': 'minecraft:glass_bottle'},
                                              'U': {'item': 'minecraft:bucket'}, 'R': {'item': 'minecraft:brick'},
                                              'I': {'item': 'minecraft:iron_ingot'}}, f'{MOD}:alembic'),
    'wooden_brewing_paddle': shaped(['P', 'P', 'S'], {'P': {'tag': 'minecraft:planks'}, 'S': {'item': 'minecraft:stick'}},
                                    f'{MOD}:wooden_brewing_paddle'),
    'iron_brewing_paddle': shaped(['N', 'N', 'S'], {'N': {'item': 'minecraft:iron_nugget'}, 'S': {'item': 'minecraft:stick'}},
                                  f'{MOD}:iron_brewing_paddle',
                                  conditions=[{'type': f'{MOD}:smithing_fallback'}]),
    'brewers_notebook': shapeless([{'item': 'minecraft:book'}, {'item': 'minecraft:glass_bottle'}], f'{MOD}:brewers_notebook'),
    'batch_carrier': shaped([' P ', 'PBP', ' P '], {'P': {'tag': 'minecraft:planks'}, 'B': {'item': 'minecraft:glass_bottle'}},
                            f'{MOD}:batch_carrier'),
    'apothecary_rack': shaped(['S S', 'PPP', 'S S'], {'S': {'item': 'minecraft:stick'}, 'P': {'tag': 'minecraft:planks'}}, f'{MOD}:apothecary_rack'),
    'light_gray_glass_from_spent_salt': shapeless([{'item': f'{MOD}:spent_alchemical_salt'}, {'item': 'minecraft:glass'}], 'minecraft:light_gray_stained_glass'),
    'light_gray_pane_from_spent_salt': shapeless([{'item': f'{MOD}:spent_alchemical_salt'}, {'item': 'minecraft:glass_pane'}], 'minecraft:light_gray_stained_glass_pane'),
    'gray_dye_from_spent_salt': shapeless([{'item': f'{MOD}:spent_alchemical_salt'}, {'item': 'minecraft:ink_sac'}], 'minecraft:gray_dye', 2),
}

# ---- optional sister-mod recipes: each loads only with its mod present and its integration on (spec 17) ----
INTEGRATION_RECIPES = {
    # Smithing's own recipe format (inspected in immersive-smithing 1.1.0); 2 metal units = the fallback's 2 nuggets.
    'smithing/iron_brewing_paddle': {
        'conditions': [{'type': 'forge:mod_loaded', 'modid': 'immersive_smithing'}, {'type': f'{MOD}:smithing_active'}],
        'type': 'immersive_smithing:smithing', 'material': 'minecraft:iron', 'metal_units': 2,
        'auxiliary': [{'ingredient': {'item': 'minecraft:stick'}, 'count': 1}],
        'result': {'item': f'{MOD}:iron_brewing_paddle'},
        'forge_pattern': 'immersive_smithing:standard', 'anvil_pattern': 'immersive_smithing:shovel'},
    # A leather carrying strap: presentation only. forge:leather is the verified tag Tanning adds Binding Leather to.
    'tanning/strapped_batch_carrier': {
        'conditions': [{'type': 'forge:mod_loaded', 'modid': 'immersive_tanning'}, {'type': f'{MOD}:tanning_enabled'}],
        'type': 'minecraft:crafting_shaped', 'category': 'misc', 'pattern': [' L ', 'PBP', ' P '],
        'key': {'L': {'tag': 'forge:leather'}, 'P': {'tag': 'minecraft:planks'}, 'B': {'item': 'minecraft:glass_bottle'}},
        'result': {'item': f'{MOD}:batch_carrier', 'nbt': '{Strapped:1b}'}},
}

ALEMBIC_INPUT = {'items': ['minecraft:potion', 'minecraft:splash_potion', 'minecraft:lingering_potion'],
                 'potion_namespaces': ['minecraft'], 'requires_effects': True}
ALEMBIC = {
    'distillation/vanilla_potions': {'type': f'{MOD}:distillation', 'schema_version': 1, 'input': ALEMBIC_INPUT,
                                     'group_size': 3, 'yield': 2, 'fuel_charges': 1, 'quality_cap': 70,
                                     'container': {'item': 'minecraft:glass_bottle'}},
    'reclamation/vanilla_potions': {'type': f'{MOD}:reclamation', 'schema_version': 1,
                                    'input': dict(ALEMBIC_INPUT, requires_effects=False),
                                    'group_size': 3, 'result': {'item': f'{MOD}:spent_alchemical_salt', 'count': 1},
                                    'container': {'item': 'minecraft:glass_bottle'}, 'fuel_charges': 1, 'duration_ticks': 200},
}

# ---- optional potion mods (spec 18, "broader mod support"), all under compat/<modid>/ ----
# Plans for the brewing recipes each mod registers with Forge's brewing registry (read from its jar in libs/ at the
# version gradle.properties names, with its config defaults), profiles for its reagents, effect policies for the effects
# whose duration quality may scale, and Alembic recipes for its potions. Every file loads only with its mod
# (forge:mod_loaded), and every plan is still replayed through the live registry when the plan index is built: a changed
# config or another mod answering first for the same reagent leaves a plan unsupported in the report, never offered.
AWKWARD, MUNDANE = 'minecraft:awkward', 'minecraft:mundane'
FSE, REDSTONE, GLOWSTONE = 'minecraft:fermented_spider_eye', 'minecraft:redstone', 'minecraft:glowstone_dust'


def mod_loaded(*mods):
    tests = [{'type': 'forge:mod_loaded', 'modid': m} for m in mods]
    return tests if len(tests) == 1 else [{'type': 'forge:or', 'values': tests}]


def mods_all_loaded(*mods):
    return [{'type': 'forge:mod_loaded', 'modid': m} for m in mods]


def variants(base, reagent, potion, long_id=None, strong_id=None):
    """A potion brewed from base with reagent, then its redstone (long) and glowstone (strong) steps where the mod has them."""
    out = [(base, reagent, potion)]
    if long_id:
        out.append((potion, REDSTONE, long_id))
    if strong_id:
        out.append((potion, GLOWSTONE, strong_id))
    return out


def ap(base, reagent, name, long=True, strong=True):
    a = 'apothecary:'
    return variants(base if ':' in base else a + base, reagent, a + name, long and a + 'long_' + name, strong and a + 'strong_' + name)


def mp(reagent, name, long=True, strong=True):
    p = f'morepotions:{name}_potion'
    return variants(AWKWARD, reagent, p, long and p + '_longer', strong and p + '_amplified')


# Apothecary 1.5.2: net.gobies.apothecary.recipe.ABrewing (strict-input recipes, drinkable bottles only; the ingredients
# are its CommonConfig defaults). Mana Regeneration and Mana Exhaustion need Iron's Spellbooks and are left to contextual
# queries. Its Luck recipes are kept as registered: redstone and glowstone on Luck give long and strong Health Boost.
APOTHECARY_MIXES = (
    ap(AWKWARD, 'minecraft:iron_block', 'iron_skin') + ap(AWKWARD, 'minecraft:diamond_block', 'diamond_skin')
    + ap(AWKWARD, 'minecraft:lapis_block', 'magic_shield') + ap(AWKWARD, 'minecraft:skeleton_skull', 'archery')
    + ap(AWKWARD, 'minecraft:wither_skeleton_skull', 'quick_draw') + ap(AWKWARD, 'minecraft:crimson_fungus', 'wrath')
    + ap(AWKWARD, 'minecraft:dragon_head', 'flight', False, False) + ap(AWKWARD, 'minecraft:end_rod', 'reach')
    + ap(AWKWARD, 'minecraft:anvil', 'repairing') + ap(AWKWARD, 'minecraft:lapis_lazuli', 'magic_power')
    + ap(AWKWARD, 'minecraft:cactus', 'thorns') + ap(AWKWARD, 'minecraft:heart_of_the_sea', 'purification', False, False)
    + ap(AWKWARD, 'minecraft:raw_gold_block', 'spelunker') + ap(AWKWARD, 'minecraft:amethyst_cluster', 'extension', False)
    + ap(AWKWARD, 'minecraft:sniffer_egg', 'confusion', strong=False) + ap(AWKWARD, 'minecraft:magma_block', 'burning')
    + ap(AWKWARD, 'minecraft:copper_block', 'shocked') + ap(AWKWARD, 'minecraft:lightning_rod', 'lightning', False)
    + ap(AWKWARD, 'minecraft:trapped_chest', 'shuffling', False, False) + ap(AWKWARD, 'minecraft:warped_fungus', 'resistance')
    + ap(AWKWARD, 'minecraft:golden_apple', 'health_boost') + ap(AWKWARD, 'minecraft:wither_rose', 'wither')
    + ap('iron_skin', FSE, 'broken_armor') + ap('diamond_skin', FSE, 'ruptured_armor')
    + ap('archery', FSE, 'misfire', strong=False) + ap('quick_draw', FSE, 'lethargy', strong=False)
    + ap('wrath', FSE, 'frail') + ap('resistance', FSE, 'vulnerable') + ap('repairing', FSE, 'corrosion')
    + ap('magic_power', FSE, 'magic_drain') + ap('purification', FSE, 'corruption', False, False)
    + ap('extension', FSE, 'reversion', False)
    + [(AWKWARD, 'minecraft:emerald_block', 'minecraft:luck'), ('minecraft:luck', REDSTONE, 'apothecary:long_health_boost'),
       ('minecraft:luck', GLOWSTONE, 'apothecary:strong_health_boost')]
)
# Potions, Potions And More Potions 1.0.4: net.embersalvatore.MorePotions#commonSetup (matches the potion in any
# container and keeps the container).
MOREPOTIONS_MIXES = (mp('minecraft:iron_nugget', 'weight') + mp('minecraft:flint', 'archery') + mp('minecraft:feather', 'leap', False, False)
                     + mp('minecraft:allium', 'acrobatics') + mp('minecraft:iron_ingot', 'sinking')
                     + mp('minecraft:copper_ingot', 'lightning', False, False) + mp('minecraft:gold_nugget', 'martyr')
                     + mp('minecraft:magma_block', 'fire') + mp('minecraft:cobweb', 'climbing'))
# PotionsMaster 0.6.0: PotionsMaster.setupMod#registerPotions (Mundane plus a calcinated powder; the result is always a
# drinkable bottle). Aluminium Sight is registered as potionsmaster:aluminum_sight.
PM_ORES = ['coal', 'iron', 'redstone', 'lapis', 'gold', 'diamond', 'emerald', 'aluminium', 'copper', 'tin', 'nickel', 'uranium',
           'lead', 'silver', 'zinc', 'osmium', 'quartz', 'bismuth', 'crimsoniron', 'platinum', 'netherite', 'allthemodium',
           'vibranium', 'unobtainium']
POTIONSMASTER_MIXES = [(MUNDANE, f'potionsmaster:calcinated{ore}_powder', 'potionsmaster:' + ('aluminum' if ore == 'aluminium' else ore) + '_sight')
                       for ore in PM_ORES]
# RPG Potions 1.2.0 (its mods.toml says 1.1.3): brewing.PotionBrewingRegistry, Awkward plus one reagent. These are plain
# Forge recipes with a vanilla ingredient, so a stand also accepts any other drinkable potion for them; the Kettle offers
# what they declare (RegistryQuery: loose matches are refused).
RPG_MIXES = [(AWKWARD, f'minecraft:{reagent}', f'rpg_potions:{potion}') for reagent, potion in [
    ('charcoal', 'smoke'), ('carved_pumpkin', 'decoy'), ('tnt', 'knockback'), ('obsidian', 'phantom_armor'),
    ('slime_ball', 'paralysis'), ('arrow', 'projectile_rebound'), ('compass', 'heat_mark'), ('ink_sac', 'black_stain')]]

# mod: (bottles its recipes accept, mixes, brew profile per potion family)
COMPAT = {
    'apothecary': (['potion'], APOTHECARY_MIXES, {
        'iron_skin': 'dense_sediment', 'diamond_skin': 'dense_sediment', 'resistance': 'dense_sediment', 'wrath': 'dense_sediment',
        'repairing': 'dense_sediment', 'magic_shield': 'delicate_shimmer', 'magic_power': 'delicate_shimmer',
        'purification': 'delicate_shimmer', 'extension': 'delicate_shimmer', 'health_boost': 'delicate_shimmer',
        'archery': 'light_foam', 'quick_draw': 'light_foam', 'flight': 'floating_motes', 'reach': 'aligning_glints',
        'spelunker': 'aligning_glints', 'shocked': 'aligning_glints', 'lightning': 'aligning_glints', 'luck': 'aligning_glints',
        'burning': 'magma_streaks', 'thorns': 'dark_whorls', 'broken_armor': 'dark_whorls', 'ruptured_armor': 'dark_whorls',
        'misfire': 'dark_whorls', 'lethargy': 'dark_whorls', 'frail': 'dark_whorls', 'vulnerable': 'dark_whorls',
        'corrosion': 'dark_whorls', 'magic_drain': 'dark_whorls', 'corruption': 'dark_whorls', 'reversion': 'dark_whorls',
        'confusion': 'dark_whorls', 'shuffling': 'dark_whorls', 'wither': 'dark_whorls'}),
    'morepotions': (CONTAINERS, MOREPOTIONS_MIXES, {
        'weight': 'dense_sediment', 'archery': 'light_foam', 'leap': 'floating_motes', 'acrobatics': 'floating_motes',
        'sinking': 'suspended_bubbles', 'lightning': 'aligning_glints', 'martyr': 'delicate_shimmer', 'fire': 'magma_streaks',
        'climbing': 'light_foam'}),
    'potionsmaster': (['potion'], POTIONSMASTER_MIXES, {'sight': 'aligning_glints'}),
    'rpg_potions': (['potion'], RPG_MIXES, {
        'smoke': 'dark_whorls', 'decoy': 'floating_motes', 'knockback': 'dense_sediment', 'phantom_armor': 'delicate_shimmer',
        'paralysis': 'dark_whorls', 'projectile_rebound': 'light_foam', 'heat_mark': 'magma_streaks', 'black_stain': 'dark_whorls'}),
}


def compat_family(mod, potion):
    base = potion.split(':')[1].removeprefix('long_').removeprefix('strong_')
    base = base.removesuffix('_longer').removesuffix('_amplified').removesuffix('_potion')
    return COMPAT[mod][2]['sight' if base.endswith('_sight') else base]


# Preparation presets per mode, taken from the vanilla profiles above: (duration, endpoint, pressure limit, overwork, sensitivity).
PREP = {'crystalline': (240, [0.60, 0.78], 0.70, 0.86, 0.8), 'fibrous': (260, [0.55, 0.75], 0.60, 0.85, 0.8),
        'soft': (240, [0.55, 0.75], 0.50, 0.85, 1.0), 'brittle': (220, [0.58, 0.76], 0.65, 0.86, 0.8),
        'liquid': (260, [0.60, 0.80], 0.80, 0.90, 1.0)}
# reagent: (mods using it, preparation mode or None for a reagent used raw (the Mortar refuses it), addition cooling).
# Organic and crystal reagents are ground; metal blocks, tools, explosives and other crafted blocks go in raw.
COMPAT_REAGENTS = {
    'minecraft:iron_block': (('apothecary',), None, 0.10), 'minecraft:diamond_block': (('apothecary',), None, 0.10),
    'minecraft:lapis_block': (('apothecary',), None, 0.08), 'minecraft:skeleton_skull': (('apothecary',), 'brittle', 0.06),
    'minecraft:wither_skeleton_skull': (('apothecary',), 'brittle', 0.06), 'minecraft:crimson_fungus': (('apothecary',), 'soft', 0.07),
    'minecraft:dragon_head': (('apothecary',), 'brittle', 0.06), 'minecraft:end_rod': (('apothecary',), None, 0.05),
    'minecraft:anvil': (('apothecary',), None, 0.12), 'minecraft:lapis_lazuli': (('apothecary',), 'crystalline', 0.06),
    'minecraft:cactus': (('apothecary',), 'soft', 0.08), 'minecraft:heart_of_the_sea': (('apothecary',), 'brittle', 0.08),
    'minecraft:raw_gold_block': (('apothecary',), None, 0.10), 'minecraft:amethyst_cluster': (('apothecary',), 'crystalline', 0.07),
    'minecraft:sniffer_egg': (('apothecary',), None, 0.06), 'minecraft:copper_block': (('apothecary',), None, 0.10),
    'minecraft:lightning_rod': (('apothecary',), None, 0.06), 'minecraft:trapped_chest': (('apothecary',), None, 0.08),
    'minecraft:warped_fungus': (('apothecary',), 'soft', 0.07), 'minecraft:golden_apple': (('apothecary',), 'soft', 0.07),
    'minecraft:wither_rose': (('apothecary',), 'fibrous', 0.06), 'minecraft:emerald_block': (('apothecary',), None, 0.10),
    'minecraft:magma_block': (('apothecary', 'morepotions'), None, 0.02),
    'minecraft:iron_nugget': (('morepotions',), None, 0.04), 'minecraft:flint': (('morepotions',), 'brittle', 0.05),
    'minecraft:feather': (('morepotions',), 'fibrous', 0.04), 'minecraft:allium': (('morepotions',), 'fibrous', 0.06),
    'minecraft:iron_ingot': (('morepotions',), None, 0.06), 'minecraft:copper_ingot': (('morepotions',), None, 0.06),
    'minecraft:gold_nugget': (('morepotions',), None, 0.04), 'minecraft:cobweb': (('morepotions',), 'fibrous', 0.05),
    'minecraft:charcoal': (('rpg_potions',), 'brittle', 0.04), 'minecraft:carved_pumpkin': (('rpg_potions',), 'soft', 0.08),
    'minecraft:tnt': (('rpg_potions',), None, 0.05), 'minecraft:obsidian': (('rpg_potions',), None, 0.10),
    'minecraft:slime_ball': (('rpg_potions',), 'liquid', 0.06), 'minecraft:arrow': (('rpg_potions',), None, 0.03),
    'minecraft:compass': (('rpg_potions',), None, 0.04), 'minecraft:ink_sac': (('rpg_potions',), 'soft', 0.06),
}
for _ore in PM_ORES:
    COMPAT_REAGENTS[f'potionsmaster:calcinated{_ore}_powder'] = (('potionsmaster',), 'crystalline', 0.05)


def compat_reaction(item, preferred_mod=None):
    """The reaction a reagent decides on its own (contextual queries): the family of the first potion it brews."""
    if preferred_mod in COMPAT:
        for src, reagent, dst in COMPAT[preferred_mod][1]:
            if reagent == item:
                return compat_family(preferred_mod, dst)
    for mod, (_, mixes, _) in COMPAT.items():
        for src, reagent, dst in mixes:
            if reagent == item:
                return compat_family(mod, dst)
    raise KeyError(item)


def compat_profile_id(item, mod=None):
    mods = COMPAT_REAGENTS[item][0]
    owner = mod if mod in mods else mods[0]
    return f'{MOD}:compat/{owner}/{item.split(":")[1]}'


def compat_reagent_profile(item, mod, priority=100):
    _, mode, cooling = COMPAT_REAGENTS[item]
    out = {'schema_version': 1, 'conditions': mod_loaded(mod), 'priority': priority, 'selector': {'items': [item]}}
    sensitivity = 1.0
    if mode:
        duration, endpoint, limit, overwork, sensitivity = PREP[mode]
        out['preparation'] = {'mode': mode, 'duration_ticks': duration, 'endpoint': endpoint, 'pressure_limit': limit,
                              'overwork_threshold': overwork}
    out['reaction'] = {'profile': f'{MOD}:{compat_reaction(item, mod)}', 'addition_cooling': cooling, 'foam_sensitivity': sensitivity}
    return out


def compat_role(reagent):
    if reagent in (REDSTONE, GLOWSTONE):
        return 'settle', 'modifier'
    if reagent == FSE:
        return 'infuse', 'corruption'
    return 'infuse', 'effect'


def compat_infusion(mod, src, reagent, dst, container):
    phase, rl = compat_role(reagent)
    step = {'reagent': {'item': reagent}, 'phase': phase, 'role': rl}
    if rl in ('effect', 'corruption'):
        if reagent in COMPAT_REAGENTS and COMPAT_REAGENTS[reagent][1]:
            step['preparation_profile'] = compat_profile_id(reagent, mod)
        elif reagent.removeprefix('minecraft:') in PREPARABLE:
            step['preparation_profile'] = f'{MOD}:{reagent.removeprefix("minecraft:")}'
    return {'conditions': mod_loaded(mod), 'type': f'{MOD}:infusion', 'schema_version': 1, 'adapter': f'{MOD}:forge_registry',
            'input': {'item': f'minecraft:{container}', 'potion': src, 'match': 'canonical'}, 'steps': [step],
            'expected_output': {'item': f'minecraft:{container}', 'potion': dst},
            'batch': {'max_servings': 6, 'servings_per_reagent': 3}, 'brew_profile': f'{MOD}:{compat_family(mod, dst)}'}


# Effects whose finite duration quality may scale, per mod: each was read in the mod's source (attribute, per-tick or
# event effects that only need to be active) and is drunk at quality 0 and 100 in CompatGameTests. Not listed, so
# metadata-only: instant effects (they never scale), Apothecary's Mana Regeneration and Mana Exhaustion (Iron's
# Spellbooks attributes, untested here) and Potion Sickness (not a potion effect), More Potions' Leap (it removes itself
# one tick after its jump, so a duration means nothing) and RPG Potions' Smoke (its impact handler takes splash and
# lingering Smoke bottles over and spawns the cloud with the bottle's own duration, so only drinking would follow quality).
COMPAT_EFFECTS = {
    'apothecary': ['iron_skin', 'diamond_skin', 'magic_shield', 'archery', 'quick_draw', 'wrath', 'flight', 'reach', 'repairing',
                   'magic_power', 'thorns', 'spelunker', 'broken_armor', 'ruptured_armor', 'misfire', 'lethargy', 'frail',
                   'vulnerable', 'corrosion', 'magic_drain', 'confusion', 'burning', 'shocked'],
    'morepotions': ['weight', 'archery', 'sinking', 'acrobatics', 'martyr', 'climbing'],
    'potionsmaster': [f'{ore}potioneffect' for ore in PM_ORES],
    'rpg_potions': ['phantom_armor', 'paralysis', 'projectile_rebound', 'heat_mark', 'black_stain'],
}


def compat_effect_policy(mod):
    return {'schema_version': 1, 'conditions': mod_loaded(mod), 'priority': 0, 'effects': [f'{mod}:{e}' for e in COMPAT_EFFECTS[mod]],
            'quality_mode': 'duration', 'minimum_multiplier': 0.80, 'maximum_multiplier': 1.20, 'allow_amplifier_change': False,
            'allow_infinite_duration_change': False}


def compat_alembic(mod):
    inp = dict(ALEMBIC_INPUT, potion_namespaces=[mod])
    return {
        'distillation': {'conditions': mod_loaded(mod), **ALEMBIC['distillation/vanilla_potions'], 'input': inp},
        'reclamation': {'conditions': mod_loaded(mod), **ALEMBIC['reclamation/vanilla_potions'], 'input': dict(inp, requires_effects=False)},
    }


# ---- 1.4.1 extended mod integrations (Groups 2, 3, 4 & Wave 2) ----
WATER = 'minecraft:water'
AMETHYST_SHARD, AMETHYST_CLUSTER = 'minecraft:amethyst_shard', 'minecraft:amethyst_cluster'
IRON_INGOT, GOLD_INGOT, COPPER_INGOT = 'minecraft:iron_ingot', 'minecraft:gold_ingot', 'minecraft:copper_ingot'


def nsp(ns, base, reagent, name, long=True, strong=True, suffix='', long_prefix='long_', strong_prefix='strong_'):
    out = [(base if ':' in base else f'{ns}:{base}', reagent, f'{ns}:{name}{suffix}')]
    if long:
        lname = f'{ns}:{name}{long_prefix}' if long_prefix.startswith('_') else f'{ns}:{long_prefix}{name}{suffix}'
        out.append((f'{ns}:{name}{suffix}', REDSTONE, lname))
    if strong:
        sname = f'{ns}:{name}{strong_prefix}' if strong_prefix.startswith('_') else f'{ns}:{strong_prefix}{name}{suffix}'
        out.append((f'{ns}:{name}{suffix}', GLOWSTONE, sname))
    return out


def abn(ns, base, reagent, name, long=True, strong=True):
    return nsp(ns, base, reagent, name, long=long, strong=strong, long_prefix='_long', strong_prefix='_strong')


def ftt(base, reagent, name, long=True, strong=True, suffix='_potion'):
    return nsp('floral_tonics_and_tinctures', base, reagent, name, long=long, strong=strong,
               suffix=suffix, long_prefix=f'{suffix}_long', strong_prefix=f'{suffix}_strong')


def ars(base, reagent, name):
    return nsp('ars_nouveau', base, reagent, name, suffix='_potion', long_prefix='_potion_long', strong_prefix='_potion_strong')


def mu(base, reagent, name, long=True, strong=True):
    return nsp('mythicupgrades', base, reagent, name, long=long, strong=strong)


# Apothecary + Iron's Spellbooks conditional mana routes (only active when both mods are installed)
APOTHECARY_IRONS_MIXES = (
    [('irons_spellbooks:instant_mana_two', 'irons_spellbooks:arcane_essence', 'apothecary:mana_regeneration'),
     ('apothecary:mana_regeneration', REDSTONE, 'apothecary:long_mana_regeneration'),
     ('apothecary:mana_regeneration', GLOWSTONE, 'apothecary:strong_mana_regeneration'),
     ('apothecary:mana_regeneration', 'irons_spellbooks:arcane_essence', 'apothecary:mana_exhaustion'),
     ('apothecary:mana_exhaustion', REDSTONE, 'apothecary:long_mana_exhaustion'),
     ('apothecary:mana_exhaustion', GLOWSTONE, 'apothecary:strong_mana_exhaustion')]
)

APOTHEOSIS_MIXES = (
    nsp('apotheosis', AWKWARD, 'minecraft:shulker_shell', 'resistance')
    + [('apotheosis:resistance', FSE, 'apotheosis:sundering'),
       ('apotheosis:long_resistance', FSE, 'apotheosis:long_sundering'),
       ('apotheosis:strong_resistance', FSE, 'apotheosis:strong_sundering'),
       ('apotheosis:sundering', REDSTONE, 'apotheosis:long_sundering'),
       ('apotheosis:sundering', GLOWSTONE, 'apotheosis:strong_sundering')]
    + nsp('apotheosis', AWKWARD, 'minecraft:golden_apple', 'absorption')
    + nsp('apotheosis', AWKWARD, 'minecraft:mushroom_stew', 'haste')
    + [('apotheosis:haste', FSE, 'apotheosis:fatigue'),
       ('apotheosis:long_haste', FSE, 'apotheosis:long_fatigue'),
       ('apotheosis:strong_haste', FSE, 'apotheosis:strong_fatigue'),
       ('apotheosis:fatigue', REDSTONE, 'apotheosis:long_fatigue'),
       ('apotheosis:fatigue', GLOWSTONE, 'apotheosis:strong_fatigue'),
       ('apotheosis:wither', REDSTONE, 'apotheosis:long_wither'),
       ('apotheosis:wither', GLOWSTONE, 'apotheosis:strong_wither'),
       (AWKWARD, 'minecraft:experience_bottle', 'apotheosis:knowledge'),
       ('apotheosis:knowledge', REDSTONE, 'apotheosis:long_knowledge'),
       ('apotheosis:knowledge', 'minecraft:experience_bottle', 'apotheosis:strong_knowledge'),
       (AWKWARD, 'apotheosis:lucky_foot', 'minecraft:luck')]
    + nsp('apotheosis', AWKWARD, 'minecraft:sweet_berries', 'vitality')
    + [('apotheosis:vitality', FSE, 'apotheosis:grievous'),
       ('apotheosis:long_vitality', FSE, 'apotheosis:long_grievous'),
       ('apotheosis:strong_vitality', FSE, 'apotheosis:strong_grievous'),
       ('apotheosis:grievous', REDSTONE, 'apotheosis:long_grievous'),
       ('apotheosis:grievous', GLOWSTONE, 'apotheosis:strong_grievous'),
       ('minecraft:slow_falling', FSE, 'apotheosis:levitation'),
       ('apotheosis:levitation', 'minecraft:popped_chorus_fruit', 'apotheosis:flying'),
       ('apotheosis:flying', REDSTONE, 'apotheosis:long_flying'),
       ('apotheosis:long_flying', REDSTONE, 'apotheosis:extra_long_flying')]
)

ALEXSMOBS_MIXES = (
    nsp('alexsmobs', 'minecraft:strength', 'alexsmobs:bear_fur', 'knockback_resistance')
    + [('alexsmobs:lava_vision', REDSTONE, 'alexsmobs:long_lava_vision'),
       ('alexsmobs:poison_resistance', 'alexsmobs:komodo_spit', 'alexsmobs:long_poison_resistance'),
       ('minecraft:strong_swiftness', 'alexsmobs:gazelle_horn', 'alexsmobs:speed_iii')]
    + nsp('alexsmobs', AWKWARD, 'alexsmobs:cockroach_wing', 'bug_pheromones', strong=False)
    + nsp('alexsmobs', AWKWARD, 'alexsmobs:soul_heart', 'soulsteal')
    + nsp('alexsmobs', AWKWARD, 'alexsmobs:dropbear_claw', 'clinging', strong=False)
)

ALEXSCAVES_MIXES = (
    nsp('alexscaves', AWKWARD, 'alexscaves:ferrouslime_ball', 'magnetizing', strong=False)
    + nsp('alexscaves', AWKWARD, 'alexscaves:lanternfish', 'deepsight', strong=False)
    + nsp('alexscaves', AWKWARD, 'alexscaves:bioluminesscence', 'glowing', strong=False)
    + nsp('alexscaves', AWKWARD, 'alexscaves:corrodent_teeth', 'haste')
    + nsp('alexscaves', 'minecraft:strong_swiftness', 'alexscaves:sweet_tooth', 'sugar_rush', strong=False)
)

IRONS_MIXES = [
    (AWKWARD, 'irons_spellbooks:arcane_essence', 'irons_spellbooks:instant_mana_one'),
    ('irons_spellbooks:instant_mana_one', GLOWSTONE, 'irons_spellbooks:instant_mana_two'),
    ('irons_spellbooks:instant_mana_two', AMETHYST_SHARD, 'irons_spellbooks:instant_mana_three'),
    ('irons_spellbooks:instant_mana_three', AMETHYST_CLUSTER, 'irons_spellbooks:instant_mana_four'),
]

BREWING_NOTES_MIXES = [
    (AWKWARD, 'minecraft:bamboo', 'brewing_notes:bamboo_infusion'),
    ('brewing_notes:bamboo_infusion', 'minecraft:crafting_table', 'brewing_notes:builder'),
    (AWKWARD, 'minecraft:glow_berries', 'brewing_notes:companion_sight'),
    ('brewing_notes:companion_sight', REDSTONE, 'brewing_notes:long_companion_sight'),
    (AWKWARD, IRON_INGOT, 'brewing_notes:iron_infusion'),
    ('brewing_notes:iron_infusion', 'minecraft:golden_carrot', 'brewing_notes:miner'),
    ('brewing_notes:miner', REDSTONE, 'brewing_notes:long_miner'),
    (AWKWARD, 'minecraft:golden_apple', 'brewing_notes:lifeforce'),
    ('brewing_notes:lifeforce', REDSTONE, 'brewing_notes:long_lifeforce'),
    (AWKWARD, COPPER_INGOT, 'brewing_notes:magnetism'),
    ('brewing_notes:magnetism', REDSTONE, 'brewing_notes:long_magnetism'),
    (AWKWARD, 'minecraft:soul_sand', 'brewing_notes:soul_reaping'),
    ('brewing_notes:soul_reaping', REDSTONE, 'brewing_notes:long_soul_reaping'),
]
# HomewardMixGuardMixin blocks splash/lingering brewing for movement/utility brewing_notes potions
BREWING_NOTES_DRINK_ONLY = [
    (AWKWARD, 'minecraft:gold_ingot', 'brewing_notes:gold_infusion'),
    ('brewing_notes:gold_infusion', 'minecraft:chorus_fruit', 'brewing_notes:wormhole'),
    (AWKWARD, 'minecraft:ender_pearl', 'brewing_notes:ender_infusion'),
    ('brewing_notes:ender_infusion', AMETHYST_SHARD, 'brewing_notes:homeward'),
    (AWKWARD, 'minecraft:chorus_fruit', 'brewing_notes:return'),
    ('minecraft:leaping', 'minecraft:white_wool', 'brewing_notes:lightfoot'),
    ('minecraft:regeneration', IRON_INGOT, 'brewing_notes:renewal'),
    ('minecraft:leaping', 'minecraft:red_mushroom', 'brewing_notes:tiny'),
]

FTT_MIXES = (
    [(AWKWARD, 'floral_tonics_and_tinctures:four_leaf_clover', 'minecraft:luck')]
    + ftt(AWKWARD, 'minecraft:sculk', 'blindness', strong=False)
    + ftt(AWKWARD, 'minecraft:nautilus_shell', 'dolphins_grace', strong=False)
    + ftt(AWKWARD, 'minecraft:glow_ink_sac', 'glowing', strong=False)
    + ftt(AWKWARD, 'minecraft:golden_apple', 'haste')
    + ftt(AWKWARD, 'minecraft:chorus_flower', 'levitation')
    + ftt(AWKWARD, 'minecraft:warped_wart_block', 'nausea', strong=False)
    + ftt(AWKWARD, 'minecraft:wither_skeleton_skull', 'wither')
    + [('floral_tonics_and_tinctures:resistance', REDSTONE, 'floral_tonics_and_tinctures:resistance_long'),
       ('floral_tonics_and_tinctures:resistance', GLOWSTONE, 'floral_tonics_and_tinctures:resistance_strong'),
       ('floral_tonics_and_tinctures:fiery', REDSTONE, 'floral_tonics_and_tinctures:fiery_long'),
       ('floral_tonics_and_tinctures:floral_scent', REDSTONE, 'floral_tonics_and_tinctures:floral_scent_long'),
       ('floral_tonics_and_tinctures:frosty', REDSTONE, 'floral_tonics_and_tinctures:frosty_long'),
       ('floral_tonics_and_tinctures:gold_rush', REDSTONE, 'floral_tonics_and_tinctures:gold_rush_long'),
       ('floral_tonics_and_tinctures:magic_resistance', REDSTONE, 'floral_tonics_and_tinctures:magic_resistance_long'),
       ('floral_tonics_and_tinctures:prickly', REDSTONE, 'floral_tonics_and_tinctures:prickly_long'),
       ('floral_tonics_and_tinctures:prickly', GLOWSTONE, 'floral_tonics_and_tinctures:prickly_strong'),
       ('floral_tonics_and_tinctures:purifying', REDSTONE, 'floral_tonics_and_tinctures:purifying_long'),
       ('floral_tonics_and_tinctures:wayfaring', REDSTONE, 'floral_tonics_and_tinctures:wayfaring_long')]
)

ARS_MIXES = (
    [(WATER, 'ars_nouveau:abjuration_essence', AWKWARD),
     (WATER, 'ars_nouveau:wilden_wing', 'minecraft:leaping'),
     (WATER, 'ars_nouveau:wilden_horn', 'minecraft:strength'),
     (WATER, 'ars_nouveau:wilden_spike', 'minecraft:long_water_breathing')]
    + ars(AWKWARD, 'ars_nouveau:magebloom', 'spell_damage')
    + ars(AWKWARD, 'ars_nouveau:sourceberry_bush', 'mana_regen')
    + ars(AWKWARD, 'ars_nouveau:mendosteen_pod', 'recovery')
    + ars(AWKWARD, 'ars_nouveau:bombegranate_pod', 'blasting')
    + ars(AWKWARD, 'ars_nouveau:frostaya_pod', 'freezing')
    + ars(AWKWARD, 'ars_nouveau:bastion_pod', 'shielding')
)

AUTUMNITY_MIXES = [(AWKWARD, 'autumnity:snail_goo', 'autumnity:extension')]

UPGRADE_AQUATIC_MIXES = (
    abn('upgrade_aquatic', AWKWARD, 'minecraft:cocoa_beans', 'restfulness', long=False)
    + [('upgrade_aquatic:restfulness', FSE, 'upgrade_aquatic:insomnia'),
       ('upgrade_aquatic:insomnia', GLOWSTONE, 'upgrade_aquatic:insomnia_strong')]
    + abn('upgrade_aquatic', AWKWARD, 'upgrade_aquatic:lionfish', 'repellence')
    + [('upgrade_aquatic:repellence', FSE, 'upgrade_aquatic:vibing'),
       ('upgrade_aquatic:vibing', REDSTONE, 'upgrade_aquatic:vibing_long'),
       ('upgrade_aquatic:vibing', GLOWSTONE, 'upgrade_aquatic:vibing_strong')]
)

ATMOSPHERIC_MIXES = (
    abn('atmospheric', AWKWARD, 'atmospheric:aloe_leaves', 'relief')
    + [('atmospheric:relief', FSE, 'atmospheric:worsening'),
       ('atmospheric:worsening', REDSTONE, 'atmospheric:worsening_long'),
       ('atmospheric:worsening', GLOWSTONE, 'atmospheric:worsening_strong')]
)

BUZZIER_BEES_MIXES = [
    (AWKWARD, 'buzzier_bees:four_leaf_clover', 'minecraft:luck'),
    ('minecraft:luck', REDSTONE, 'buzzier_bees:long_luck'),
    ('minecraft:luck', GLOWSTONE, 'buzzier_bees:strong_luck'),
    ('minecraft:luck', FSE, 'buzzier_bees:unluck'),
    ('buzzier_bees:unluck', REDSTONE, 'buzzier_bees:long_unluck'),
    ('buzzier_bees:unluck', GLOWSTONE, 'buzzier_bees:strong_unluck'),
    ('buzzier_bees:long_luck', FSE, 'buzzier_bees:long_unluck'),
    ('buzzier_bees:strong_luck', FSE, 'buzzier_bees:strong_unluck'),
]

CAVERNS_CHASMS_MIXES = [
    (AWKWARD, 'caverns_and_chasms:bejeweled_pearl', 'caverns_and_chasms:rewind'),
    ('caverns_and_chasms:rewind', REDSTONE, 'caverns_and_chasms:long_rewind'),
    (AWKWARD, 'caverns_and_chasms:cavefish', 'caverns_and_chasms:blindness'),
    ('caverns_and_chasms:blindness', REDSTONE, 'caverns_and_chasms:long_blindness'),
    (AWKWARD, 'caverns_and_chasms:living_flesh', 'caverns_and_chasms:revenant'),
    ('caverns_and_chasms:revenant', REDSTONE, 'caverns_and_chasms:long_revenant'),
    ('caverns_and_chasms:revenant', GLOWSTONE, 'caverns_and_chasms:strong_revenant'),
]

BUMBLEZONE_MIXES = [
    (AWKWARD, 'the_bumblezone:glistering_honey_crystal', 'minecraft:luck'),
    (AWKWARD, 'the_bumblezone:bee_stinger', 'minecraft:long_poison'),
    (AWKWARD, 'the_bumblezone:bee_soup', 'the_bumblezone:neurotoxin'),
    ('the_bumblezone:neurotoxin', REDSTONE, 'the_bumblezone:long_neurotoxin'),
]

NETHERDEPTHS_MIXES = [
    (AWKWARD, 'netherdepthsupgrade:lava_pufferfish', 'netherdepthsupgrade:lava_puffer_wither'),
    ('netherdepthsupgrade:lava_puffer_wither', REDSTONE, 'netherdepthsupgrade:lava_puffer_long_wither'),
    (AWKWARD, 'netherdepthsupgrade:eyeball', 'netherdepthsupgrade:lava_vision'),
    (AWKWARD, 'netherdepthsupgrade:eyeball_fish', 'netherdepthsupgrade:lava_vision'),
    ('netherdepthsupgrade:lava_vision', REDSTONE, 'netherdepthsupgrade:long_lava_vision'),
    (AWKWARD, 'netherdepthsupgrade:obsidianfish', 'netherdepthsupgrade:obsidianfish_resistance'),
    ('netherdepthsupgrade:obsidianfish_resistance', REDSTONE, 'netherdepthsupgrade:obsidianfish_long_resistance'),
    ('netherdepthsupgrade:obsidianfish_resistance', GLOWSTONE, 'netherdepthsupgrade:obsidianfish_strong_resistance'),
    (AWKWARD, 'netherdepthsupgrade:glowdine', 'netherdepthsupgrade:glowdine_glowing'),
    ('netherdepthsupgrade:glowdine_glowing', REDSTONE, 'netherdepthsupgrade:glowdine_long_glowing'),
]

L2C_MIXES = (
    nsp('l2complements', AWKWARD, 'l2complements:soul_flame', 'flame')
    + nsp('l2complements', AWKWARD, 'l2complements:hard_ice', 'frozen', strong=False)
    + nsp('l2complements', AWKWARD, 'l2complements:blackstone_core', 'stone_cage', strong=False)
    + nsp('l2complements', AWKWARD, 'l2complements:cursed_droplet', 'curse', strong=False)
    + nsp('l2complements', AWKWARD, 'l2complements:life_essence', 'cleanse', strong=False)
    + [('minecraft:weakness', 'minecraft:magma_cream', 'l2complements:armor_reduce'),
       ('minecraft:long_weakness', 'minecraft:magma_cream', 'l2complements:long_armor_reduce'),
       ('minecraft:fire_resistance', FSE, 'l2complements:armor_reduce'),
       ('minecraft:long_fire_resistance', FSE, 'l2complements:long_armor_reduce'),
       ('l2complements:armor_reduce', REDSTONE, 'l2complements:long_armor_reduce'),
       ('l2complements:armor_reduce', GLOWSTONE, 'l2complements:strong_armor_reduce')]
    + nsp('l2complements', AWKWARD, 'l2complements:captured_shulker_bullet', 'levitation', strong=False)
    + nsp('l2complements', AWKWARD, 'l2complements:explosion_shard', 'resistance')
    + [(AWKWARD, 'l2complements:heirophant_green', 'l2complements:emerald_splash'),
       ('l2complements:emerald_splash', 'l2complements:force_field', 'l2complements:long_emerald_splash'),
       ('l2complements:emerald_splash', 'l2complements:resonant_feather', 'l2complements:strong_emerald_splash')]
)

MYTHIC_MIXES = (
    mu(AWKWARD, 'mythicupgrades:aquamarine_crystal_shard', 'ice_shield')
    + mu(AWKWARD, 'mythicupgrades:citrine_crystal_shard', 'static_field')
    + mu(AWKWARD, 'mythicupgrades:topaz_crystal_shard', 'topaz_reaction')
    + mu(AWKWARD, 'mythicupgrades:peridot_crystal_shard', 'miasma')
    + mu(AWKWARD, 'mythicupgrades:ruby_crystal_shard', 'blood_thirst')
    + mu(AWKWARD, 'mythicupgrades:sapphire_crystal_shard', 'damage_deflection')
    + mu(AWKWARD, 'mythicupgrades:jade_crystal_shard', 'jade_aura')
    + mu(AWKWARD, 'mythicupgrades:ametrine_crystal_shard', 'arcane_aura')
    + mu(AWKWARD, 'mythicupgrades:necoium_ingot', 'necoium_share', strong=False)
    + mu('mythicupgrades:ice_shield', FSE, 'ice_bomb')
    + mu('mythicupgrades:ice_bomb', FSE, 'freeze')
    + mu('mythicupgrades:static_field', FSE, 'charged')
    + mu('mythicupgrades:miasma', FSE, 'lethal_incubation')
)

UNDERGARDEN_MIXES = (
    nsp('undergarden', AWKWARD, 'undergarden:blood_globule', 'brittleness')
    + nsp('undergarden', AWKWARD, 'undergarden:veil_mushroom', 'featherweight')
    + nsp('undergarden', AWKWARD, 'undergarden:gloomgourd', 'virulent_resistance', strong=False)
    + nsp('undergarden', AWKWARD, 'undergarden:droopvine_item', 'glowing', strong=False)
)

EIDOLON_MIXES = (
    [(WATER, 'eidolon:fungus_sprouts', AWKWARD)]
    + nsp('eidolon', AWKWARD, 'eidolon:wraith_heart', 'chilled', strong=False)
    + nsp('eidolon', AWKWARD, 'eidolon:warped_sprouts', 'anchored', strong=False)
    + nsp('eidolon', AWKWARD, 'minecraft:nautilus_shell', 'reinforced')
    + nsp('eidolon', AWKWARD, 'eidolon:tattered_cloth', 'vulnerable')
    + nsp('eidolon', AWKWARD, 'eidolon:death_essence', 'undeath', strong=False)
    + nsp('eidolon', AWKWARD, 'eidolon:withered_heart', 'decay')
)

FORBIDDEN_MIXES = [(WATER, 'forbidden_arcanus:strange_root', AWKWARD)]
MALUM_MIXES = [
    (WATER, 'malum:rotting_essence', MUNDANE), (AWKWARD, 'malum:rotting_essence', 'minecraft:poison'),
    (WATER, 'malum:astral_weave', MUNDANE), (AWKWARD, 'malum:astral_weave', 'minecraft:invisibility'),
]

SIZESHIFT_MIXES = (
    abn('sizeshiftingpotions', 'minecraft:strength', 'minecraft:red_mushroom', 'growing')
    + [('sizeshiftingpotions:growing', FSE, 'sizeshiftingpotions:widening'),
       ('sizeshiftingpotions:growing_long', FSE, 'sizeshiftingpotions:widening_long'),
       ('sizeshiftingpotions:growing_strong', FSE, 'sizeshiftingpotions:widening_strong')]
    + abn('sizeshiftingpotions', 'minecraft:weakness', 'minecraft:brown_mushroom', 'shrinking')
    + [('sizeshiftingpotions:shrinking', FSE, 'sizeshiftingpotions:thinning'),
       ('sizeshiftingpotions:shrinking_long', FSE, 'sizeshiftingpotions:thinning_long'),
       ('sizeshiftingpotions:shrinking_strong', FSE, 'sizeshiftingpotions:thinning_strong')]
)

CYCLIC_MIXES = [
    (AWKWARD, 'minecraft:emerald', 'cyclic:haste'),
    ('cyclic:haste', REDSTONE, 'cyclic:strong_haste'),
    (AWKWARD, 'minecraft:clay', 'cyclic:stun'),
    (AWKWARD, 'minecraft:dried_kelp_block', 'cyclic:swimspeed'),
    ('minecraft:night_vision', 'minecraft:beetroot', 'cyclic:blind'),
    ('minecraft:slow_falling', FSE, 'cyclic:levitation'),
    ('minecraft:strength', IRON_INGOT, 'cyclic:resistance'),
    ('minecraft:weakness', 'minecraft:nether_brick', 'cyclic:wither'),
    ('minecraft:thick', 'minecraft:rotten_flesh', 'cyclic:hunger'),
    ('cyclic:hunger', REDSTONE, 'cyclic:strong_hunger'),
    (AWKWARD, 'minecraft:prismarine_shard', 'cyclic:waterwalk'),
    ('minecraft:thick', 'minecraft:cod', 'cyclic:waterwalk'),
    (AWKWARD, 'minecraft:snowball', 'cyclic:snowwalk'),
    (AWKWARD, GOLD_INGOT, 'cyclic:butter'),
    (AWKWARD, 'minecraft:ice', 'cyclic:frost_walker'),
    (AWKWARD, 'minecraft:lapis_lazuli', 'cyclic:magnetic'),
    ('minecraft:leaping', COPPER_INGOT, 'cyclic:gravity'),
    (AWKWARD, AMETHYST_SHARD, 'cyclic:reach_distance'),
    (AWKWARD, 'minecraft:pointed_dripstone', 'cyclic:attack_range'),
    ('cyclic:gravity', FSE, 'cyclic:antigravity'),
    ('minecraft:strong_healing', 'minecraft:chorus_fruit', 'cyclic:flight'),
]

DAVES_MIXES = [('minecraft:invisibility', GLOWSTONE, 'davespotioneering:strong_invisibility')]

GULLIVER_MIXES = (
    nsp('gulliver', AWKWARD, 'minecraft:red_mushroom', 'tiny')
    + nsp('gulliver', AWKWARD, 'minecraft:brown_mushroom', 'huge')
)

EXTENDED_COMPAT = {
    'apotheosis': (CONTAINERS, APOTHEOSIS_MIXES, {
        'resistance': 'crystalline_bloom', 'sundering': 'dark_whorls', 'absorption': 'delicate_shimmer',
        'haste': 'light_foam', 'fatigue': 'dark_whorls', 'wither': 'viscous_ichor', 'knowledge': 'arcane_resonance',
        'luck': 'arcane_resonance', 'vitality': 'delicate_shimmer', 'grievous': 'viscous_ichor',
        'levitation': 'volatile_spores', 'flying': 'arcane_resonance',
    }),
    'alexsmobs': (['potion'], ALEXSMOBS_MIXES, {
        'knockback_resistance': 'dense_sediment', 'lava_vision': 'magma_streaks', 'poison_resistance': 'viscous_ichor',
        'speed_iii': 'light_foam', 'bug_pheromones': 'volatile_spores', 'soulsteal': 'viscous_ichor',
        'clinging': 'viscous_ichor',
    }),
    'alexscaves': (['potion'], ALEXSCAVES_MIXES, {
        'magnetizing': 'crystalline_bloom', 'deepsight': 'arcane_resonance', 'glowing': 'aligning_glints',
        'haste': 'volatile_spores', 'sugar_rush': 'volatile_spores',
    }),
    'irons_spellbooks': (CONTAINERS, IRONS_MIXES, {'instant_mana_one': 'arcane_resonance', 'instant_mana_two': 'arcane_resonance',
                                                    'instant_mana_three': 'arcane_resonance', 'instant_mana_four': 'arcane_resonance'}),
    'brewing_notes': (CONTAINERS, BREWING_NOTES_MIXES, {
        'bamboo_infusion': 'volatile_spores', 'builder': 'crystalline_bloom', 'companion_sight': 'arcane_resonance',
        'iron_infusion': 'crystalline_bloom', 'miner': 'crystalline_bloom', 'lifeforce': 'delicate_shimmer',
        'magnetism': 'crystalline_bloom', 'soul_reaping': 'viscous_ichor', 'gold_infusion': 'arcane_resonance',
        'wormhole': 'arcane_resonance', 'ender_infusion': 'arcane_resonance', 'homeward': 'arcane_resonance',
        'return': 'floating_motes', 'lightfoot': 'light_foam', 'renewal': 'delicate_shimmer', 'tiny': 'volatile_spores',
    }),
    'floral_tonics_and_tinctures': (CONTAINERS, FTT_MIXES, {
        'luck': 'volatile_spores', 'blindness_potion': 'dark_whorls', 'dolphins_grace_potion': 'suspended_bubbles',
        'glowing_potion': 'aligning_glints', 'haste_potion': 'light_foam', 'levitation_potion': 'floating_motes',
        'nausea_potion': 'volatile_spores', 'wither_potion': 'dark_whorls', 'resistance': 'crystalline_bloom',
        'fiery': 'magma_streaks', 'floral_scent': 'volatile_spores', 'frosty': 'crystalline_bloom',
        'gold_rush': 'light_foam', 'magic_resistance': 'arcane_resonance', 'prickly': 'volatile_spores',
        'purifying': 'delicate_shimmer', 'wayfaring': 'floating_motes',
    }),
    'ars_nouveau': (CONTAINERS, ARS_MIXES, {
        'awkward': 'arcane_resonance', 'leaping': 'floating_motes', 'strength': 'dense_sediment',
        'water_breathing': 'suspended_bubbles', 'spell_damage': 'arcane_resonance', 'mana_regen': 'arcane_resonance',
        'recovery': 'delicate_shimmer', 'blasting': 'magma_streaks', 'freezing': 'crystalline_bloom', 'shielding': 'arcane_resonance',
    }),
    'autumnity': (CONTAINERS, AUTUMNITY_MIXES, {'extension': 'volatile_spores'}),
    'upgrade_aquatic': (CONTAINERS, UPGRADE_AQUATIC_MIXES, {
        'restfulness': 'delicate_shimmer', 'insomnia': 'dark_whorls', 'repellence': 'volatile_spores', 'vibing': 'volatile_spores',
    }),
    'atmospheric': (CONTAINERS, ATMOSPHERIC_MIXES, {'relief': 'volatile_spores', 'worsening': 'dark_whorls'}),
    'buzzier_bees': (CONTAINERS, BUZZIER_BEES_MIXES, {'luck': 'volatile_spores', 'unluck': 'dark_whorls'}),
    'caverns_and_chasms': (CONTAINERS, CAVERNS_CHASMS_MIXES, {
        'rewind': 'crystalline_bloom', 'blindness': 'dark_whorls', 'revenant': 'viscous_ichor',
    }),
    'the_bumblezone': (CONTAINERS, BUMBLEZONE_MIXES, {
        'luck': 'viscous_ichor', 'poison': 'viscous_ichor', 'neurotoxin': 'viscous_ichor',
    }),
    'netherdepthsupgrade': (CONTAINERS, NETHERDEPTHS_MIXES, {
        'lava_puffer_wither': 'viscous_ichor', 'lava_puffer_long_wither': 'viscous_ichor',
        'lava_vision': 'magma_streaks', 'obsidianfish_resistance': 'dense_sediment', 'obsidianfish_long_resistance': 'dense_sediment',
        'obsidianfish_strong_resistance': 'dense_sediment', 'glowdine_glowing': 'aligning_glints', 'glowdine_long_glowing': 'aligning_glints',
    }),
    'l2complements': (CONTAINERS, L2C_MIXES, {
        'flame': 'magma_streaks', 'frozen': 'crystalline_bloom', 'stone_cage': 'crystalline_bloom',
        'curse': 'dark_whorls', 'cleanse': 'delicate_shimmer', 'armor_reduce': 'dark_whorls',
        'levitation': 'arcane_resonance', 'resistance': 'crystalline_bloom', 'emerald_splash': 'crystalline_bloom',
    }),
    'mythicupgrades': (CONTAINERS, MYTHIC_MIXES, {
        'ice_shield': 'crystalline_bloom', 'ice_bomb': 'crystalline_bloom', 'freeze': 'crystalline_bloom',
        'static_field': 'crystalline_bloom', 'charged': 'arcane_resonance', 'topaz_reaction': 'crystalline_bloom',
        'miasma': 'volatile_spores', 'lethal_incubation': 'dark_whorls', 'blood_thirst': 'viscous_ichor',
        'damage_deflection': 'crystalline_bloom', 'jade_aura': 'crystalline_bloom', 'arcane_aura': 'arcane_resonance',
        'necoium_share': 'crystalline_bloom',
    }),
    'undergarden': (CONTAINERS, UNDERGARDEN_MIXES, {
        'brittleness': 'viscous_ichor', 'featherweight': 'volatile_spores',
        'virulent_resistance': 'viscous_ichor', 'glowing': 'aligning_glints',
    }),
    'eidolon': (CONTAINERS, EIDOLON_MIXES, {
        'awkward': 'arcane_resonance', 'chilled': 'crystalline_bloom', 'anchored': 'arcane_resonance',
        'reinforced': 'crystalline_bloom', 'vulnerable': 'dark_whorls', 'undeath': 'arcane_resonance', 'decay': 'dark_whorls',
    }),
    'forbidden_arcanus': (CONTAINERS, FORBIDDEN_MIXES, {'awkward': 'arcane_resonance'}),
    'malum': (CONTAINERS, MALUM_MIXES, {'mundane': 'arcane_resonance', 'poison': 'viscous_ichor', 'invisibility': 'arcane_resonance'}),
    'sizeshiftingpotions': (['potion'], SIZESHIFT_MIXES, {
        'growing': 'volatile_spores', 'shrinking': 'volatile_spores', 'widening': 'volatile_spores', 'thinning': 'volatile_spores',
    }),
    'cyclic': (['potion'], CYCLIC_MIXES, {
        'haste': 'light_foam', 'stun': 'dense_sediment', 'swimspeed': 'suspended_bubbles', 'blind': 'dark_whorls',
        'levitation': 'floating_motes', 'resistance': 'dense_sediment', 'wither': 'dark_whorls', 'hunger': 'viscous_ichor',
        'waterwalk': 'suspended_bubbles', 'snowwalk': 'floating_motes', 'butter': 'light_foam', 'frost_walker': 'crystalline_bloom',
        'magnetic': 'crystalline_bloom', 'gravity': 'dense_sediment', 'reach_distance': 'arcane_resonance',
        'attack_range': 'crystalline_bloom', 'antigravity': 'floating_motes', 'flight': 'arcane_resonance',
    }),
    'enigmaticlegacy': ([], [], {'recall': 'arcane_resonance', 'twisted': 'viscous_ichor'}),
    'davespotioneering': (['potion'], DAVES_MIXES, {'invisibility': 'aligning_glints', 'milk': 'light_foam'}),
    'gulliver': (CONTAINERS, GULLIVER_MIXES, {'tiny': 'volatile_spores', 'huge': 'volatile_spores'}),
}

# Custom non-PotionItem, conditional, or container-conversion routes that go beyond uniform (Potion, Item -> Potion)
EXTENDED_EXTRA_PLANS = [
    # Apotheosis wither fork (SKULL_FRAGMENT if registered vs vanilla wither_skeleton_skull fallback)
    *[('apotheosis', f'apotheosis/{c}/awkward__skull_fragment',
       mods_all_loaded('apotheosis') + [{'type': 'forge:item_exists', 'item': 'apotheosis:skull_fragment'}],
       {'item': f'minecraft:{c}', 'potion': AWKWARD, 'match': 'canonical'},
       {'item': 'apotheosis:skull_fragment'}, 'infuse', 'effect',
       {'item': f'minecraft:{c}', 'potion': 'apotheosis:wither'}, 'viscous_ichor', 'apotheosis:compat/apotheosis/skull_fragment')
      for c in CONTAINERS],
    *[('apotheosis', f'apotheosis/{c}/awkward__wither_skeleton_skull',
       mods_all_loaded('apotheosis') + [{'type': 'forge:not', 'value': {'type': 'forge:item_exists', 'item': 'apotheosis:skull_fragment'}}],
       {'item': f'minecraft:{c}', 'potion': AWKWARD, 'match': 'canonical'},
       {'item': 'minecraft:wither_skeleton_skull'}, 'infuse', 'effect',
       {'item': f'minecraft:{c}', 'potion': 'apotheosis:wither'}, 'viscous_ichor', 'apotheosis:compat/apotheosis/wither_skeleton_skull')
      for c in CONTAINERS],
    # Brewing Refined drink-only routes (HomewardMixGuardMixin blocks splash/lingering)
    *[('brewing_notes', f'brewing_notes/potion/{src.split(":")[1]}__{reagent.split(":")[1]}', mod_loaded('brewing_notes'),
       {'item': 'minecraft:potion', 'potion': src, 'match': 'canonical'}, {'item': reagent},
       'settle' if reagent in (REDSTONE, GLOWSTONE) else 'infuse', 'effect',
       {'item': 'minecraft:potion', 'potion': dst},
       EXTENDED_COMPAT['brewing_notes'][2].get(dst.split(':')[1], 'arcane_resonance'), None)
      for src, reagent, dst in BREWING_NOTES_DRINK_ONLY],
    # Alex's Mobs custom bottles & non-PotionItem poison_bottle
    ('alexsmobs', 'alexsmobs/custom/lava_bottle__bone_serpent_tooth', mod_loaded('alexsmobs'),
     {'item': 'alexsmobs:lava_bottle', 'match': 'canonical'}, {'item': 'alexsmobs:bone_serpent_tooth'},
     'infuse', 'effect', {'item': 'minecraft:potion', 'potion': 'alexsmobs:lava_vision'}, 'magma_streaks', None),
    ('alexsmobs', 'alexsmobs/custom/poison__rattlesnake_rattle', mod_loaded('alexsmobs'),
     {'item': 'minecraft:potion', 'potion': 'minecraft:poison', 'match': 'canonical'}, {'item': 'alexsmobs:rattlesnake_rattle'},
     'infuse', 'effect', {'item': 'alexsmobs:poison_bottle', 'match': 'canonical'}, 'viscous_ichor', None),
    ('alexsmobs', 'alexsmobs/custom/poison_bottle__centipede_leg', mod_loaded('alexsmobs'),
     {'item': 'alexsmobs:poison_bottle', 'match': 'canonical'}, {'item': 'alexsmobs:centipede_leg'},
     'infuse', 'effect', {'item': 'minecraft:potion', 'potion': 'alexsmobs:poison_resistance'}, 'viscous_ichor', None),
    ('alexsmobs', 'alexsmobs/custom/komodo_spit_bottle__centipede_leg', mod_loaded('alexsmobs'),
     {'item': 'alexsmobs:komodo_spit_bottle', 'match': 'canonical'}, {'item': 'alexsmobs:centipede_leg'},
     'infuse', 'effect', {'item': 'minecraft:potion', 'potion': 'alexsmobs:poison_resistance'}, 'viscous_ichor', None),
    # Forbidden & Arcanus aureal_bottle + #forge:gunpowder -> splash_aureal_bottle
    ('forbidden_arcanus', 'forbidden_arcanus/custom/aureal_bottle__gunpowder', mod_loaded('forbidden_arcanus'),
     {'item': 'forbidden_arcanus:aureal_bottle', 'match': 'canonical'}, {'tag': 'forge:gunpowder'},
     'settle', 'container', {'item': 'forbidden_arcanus:splash_aureal_bottle', 'match': 'canonical'}, 'arcane_resonance', None),
    # Enigmatic Legacy custom standalone potion bottles
    ('enigmaticlegacy', 'enigmaticlegacy/custom/awkward__ender_eye', mod_loaded('enigmaticlegacy'),
     {'item': 'minecraft:potion', 'potion': AWKWARD, 'match': 'canonical'}, {'item': 'minecraft:ender_eye'},
     'infuse', 'effect', {'item': 'enigmaticlegacy:recall_potion', 'match': 'canonical'}, 'arcane_resonance', None),
    ('enigmaticlegacy', 'enigmaticlegacy/custom/recall_potion__twisted_heart', mod_loaded('enigmaticlegacy'),
     {'item': 'enigmaticlegacy:recall_potion', 'match': 'canonical'}, {'item': 'enigmaticlegacy:twisted_heart'},
     'infuse', 'effect', {'item': 'enigmaticlegacy:twisted_potion', 'match': 'canonical'}, 'viscous_ichor', None),
    # Dave's Potioneering milk splash/lingering upgrades
    ('davespotioneering', 'davespotioneering/container/milk_splash', mod_loaded('davespotioneering'),
     {'item': 'minecraft:potion', 'potion': 'davespotioneering:milk', 'match': 'canonical'}, {'item': 'minecraft:gunpowder'},
     'settle', 'container', {'item': 'minecraft:splash_potion', 'potion': 'davespotioneering:milk'}, 'light_foam', None),
    ('davespotioneering', 'davespotioneering/container/milk_lingering', mod_loaded('davespotioneering'),
     {'item': 'minecraft:splash_potion', 'potion': 'davespotioneering:milk', 'match': 'canonical'}, {'item': 'minecraft:dragon_breath'},
     'settle', 'container', {'item': 'minecraft:lingering_potion', 'potion': 'davespotioneering:milk'}, 'light_foam', None),
    ('davespotioneering', 'davespotioneering/container/milk_lingering_direct', mod_loaded('davespotioneering'),
     {'item': 'minecraft:potion', 'potion': 'davespotioneering:milk', 'match': 'canonical'}, {'item': 'minecraft:dragon_breath'},
     'settle', 'container', {'item': 'minecraft:lingering_potion', 'potion': 'davespotioneering:milk'}, 'light_foam', None),
    # Generic preservation routes: Floral Tonics tonic -> potion, Caverns & Chasms spinel container upgrades
    ('floral_tonics_and_tinctures', 'floral_tonics_and_tinctures/container/tonic_to_potion', mod_loaded('floral_tonics_and_tinctures'),
     {'item': 'floral_tonics_and_tinctures:tonic', 'match': 'item'}, {'item': 'minecraft:nether_wart'},
     'bloom', 'container', {'item': 'minecraft:potion', 'potion': 'same'}, 'volatile_spores', None),
    ('caverns_and_chasms', 'caverns_and_chasms/container/tether_potion', mod_loaded('caverns_and_chasms'),
     {'item': 'minecraft:potion', 'match': 'item'}, {'item': 'caverns_and_chasms:spinel'},
     'settle', 'container', {'item': 'caverns_and_chasms:tether_potion', 'potion': 'same'}, 'crystalline_bloom', None),
    ('caverns_and_chasms', 'caverns_and_chasms/container/impact_potion', mod_loaded('caverns_and_chasms'),
     {'item': 'minecraft:splash_potion', 'match': 'item'}, {'item': 'caverns_and_chasms:spinel'},
     'settle', 'container', {'item': 'caverns_and_chasms:impact_potion', 'potion': 'same'}, 'crystalline_bloom', None),
    ('caverns_and_chasms', 'caverns_and_chasms/container/trail_potion', mod_loaded('caverns_and_chasms'),
     {'item': 'minecraft:lingering_potion', 'match': 'item'}, {'item': 'caverns_and_chasms:spinel'},
     'settle', 'container', {'item': 'caverns_and_chasms:trail_potion', 'potion': 'same'}, 'crystalline_bloom', None),
    ('caverns_and_chasms', 'caverns_and_chasms/container/tether_to_impact', mod_loaded('caverns_and_chasms'),
     {'item': 'caverns_and_chasms:tether_potion', 'match': 'item'}, {'item': 'minecraft:gunpowder'},
     'settle', 'container', {'item': 'caverns_and_chasms:impact_potion', 'potion': 'same'}, 'crystalline_bloom', None),
    ('caverns_and_chasms', 'caverns_and_chasms/container/impact_to_trail', mod_loaded('caverns_and_chasms'),
     {'item': 'caverns_and_chasms:impact_potion', 'match': 'item'}, {'item': 'minecraft:dragon_breath'},
     'settle', 'container', {'item': 'caverns_and_chasms:trail_potion', 'potion': 'same'}, 'crystalline_bloom', None),
    *[('caverns_and_chasms', f'caverns_and_chasms/subtle/{cid.split(":")[1]}', mod_loaded('caverns_and_chasms'),
       {'item': cid, 'match': 'item'}, {'item': 'caverns_and_chasms:turquoise'},
       'settle', 'modifier', {'item': cid, 'match': 'item'}, 'crystalline_bloom', None)
      for cid in ('minecraft:potion', 'minecraft:splash_potion', 'minecraft:lingering_potion',
                  'caverns_and_chasms:tether_potion', 'caverns_and_chasms:impact_potion', 'caverns_and_chasms:trail_potion')],
]

# Reagent profiles for all 1.4.1 mods: (mods_tuple, preparation_mode_or_None, family, cooling, priority, extra_conditions)
EXTENDED_REAGENTS = {
    # Apotheosis (95 on shared vanilla items so Apothecary's 100 takes precedence when both are installed)
    'apotheosis:lucky_foot': (('apotheosis',), 'fibrous', 'arcane_resonance', 0.06, 100, None),
    'apotheosis:skull_fragment': (('apotheosis',), 'brittle', 'viscous_ichor', 0.06, 100, [{'type': 'forge:item_exists', 'item': 'apotheosis:skull_fragment'}]),
    'minecraft:shulker_shell': (('apotheosis',), 'brittle', 'crystalline_bloom', 0.08, 95, None),
    'minecraft:mushroom_stew': (('apotheosis',), 'liquid', 'light_foam', 0.05, 95, None),
    'minecraft:experience_bottle': (('apotheosis',), 'liquid', 'arcane_resonance', 0.05, 95, None),
    'minecraft:sweet_berries': (('apotheosis',), 'soft', 'delicate_shimmer', 0.06, 95, None),
    'minecraft:popped_chorus_fruit': (('apotheosis',), 'brittle', 'arcane_resonance', 0.06, 95, None),
    # Alex's Mobs
    'alexsmobs:bear_fur': (('alexsmobs',), 'fibrous', 'dense_sediment', 0.06, 100, None),
    'alexsmobs:bone_serpent_tooth': (('alexsmobs',), 'brittle', 'magma_streaks', 0.05, 100, None),
    'alexsmobs:rattlesnake_rattle': (('alexsmobs',), 'brittle', 'viscous_ichor', 0.06, 100, None),
    'alexsmobs:centipede_leg': (('alexsmobs',), 'fibrous', 'viscous_ichor', 0.06, 100, None),
    'alexsmobs:komodo_spit': (('alexsmobs',), 'liquid', 'viscous_ichor', 0.05, 100, None),
    'alexsmobs:gazelle_horn': (('alexsmobs',), 'brittle', 'light_foam', 0.06, 100, None),
    'alexsmobs:cockroach_wing': (('alexsmobs',), 'fibrous', 'volatile_spores', 0.05, 100, None),
    'alexsmobs:soul_heart': (('alexsmobs',), 'soft', 'viscous_ichor', 0.07, 100, None),
    'alexsmobs:dropbear_claw': (('alexsmobs',), 'brittle', 'viscous_ichor', 0.06, 100, None),
    # Alex's Caves
    'alexscaves:ferrouslime_ball': (('alexscaves',), 'liquid', 'crystalline_bloom', 0.06, 100, None),
    'alexscaves:lanternfish': (('alexscaves',), 'soft', 'arcane_resonance', 0.07, 100, None),
    'alexscaves:bioluminesscence': (('alexscaves',), 'soft', 'aligning_glints', 0.06, 100, None),
    'alexscaves:corrodent_teeth': (('alexscaves',), 'brittle', 'volatile_spores', 0.06, 100, None),
    'alexscaves:sweet_tooth': (('alexscaves',), 'crystalline', 'volatile_spores', 0.05, 100, None),
    # Iron's Spellbooks
    'irons_spellbooks:arcane_essence': (('irons_spellbooks',), 'crystalline', 'arcane_resonance', 0.05, 100, None),
    # Brewing Refined (brewing_notes)
    'minecraft:bamboo': (('brewing_notes',), 'fibrous', 'volatile_spores', 0.06, 95, None),
    'minecraft:crafting_table': (('brewing_notes',), None, 'crystalline_bloom', 0.08, 95, None),
    'minecraft:glow_berries': (('brewing_notes',), 'soft', 'arcane_resonance', 0.06, 95, None),
    'minecraft:soul_sand': (('brewing_notes',), 'crystalline', 'viscous_ichor', 0.06, 95, None),
    'minecraft:ender_pearl': (('brewing_notes',), 'crystalline', 'arcane_resonance', 0.06, 95, None),
    'minecraft:chorus_fruit': (('brewing_notes', 'cyclic'), 'soft', 'arcane_resonance', 0.06, 95, None),
    'minecraft:white_wool': (('brewing_notes',), 'fibrous', 'light_foam', 0.05, 95, None),
    'minecraft:red_mushroom': (('brewing_notes', 'sizeshiftingpotions', 'gulliver'), 'soft', 'volatile_spores', 0.05, 95, None),
    # Size Shifting Potions (useNetherFungus=false default) & Gulliver Unbound
    'minecraft:brown_mushroom': (('sizeshiftingpotions', 'gulliver'), 'soft', 'volatile_spores', 0.05, 95, None),
    # Floral Tonics & Tinctures
    'floral_tonics_and_tinctures:four_leaf_clover': (('floral_tonics_and_tinctures',), 'fibrous', 'volatile_spores', 0.05, 100, None),
    'minecraft:sculk': (('floral_tonics_and_tinctures',), 'soft', 'dark_whorls', 0.06, 95, None),
    'minecraft:nautilus_shell': (('floral_tonics_and_tinctures', 'eidolon'), 'brittle', 'suspended_bubbles', 0.07, 95, None),
    'minecraft:glow_ink_sac': (('floral_tonics_and_tinctures',), 'liquid', 'aligning_glints', 0.05, 95, None),
    'minecraft:chorus_flower': (('floral_tonics_and_tinctures',), 'fibrous', 'floating_motes', 0.06, 95, None),
    'minecraft:warped_wart_block': (('floral_tonics_and_tinctures',), 'soft', 'volatile_spores', 0.07, 95, None),
    # Ars Nouveau
    'ars_nouveau:abjuration_essence': (('ars_nouveau',), 'crystalline', 'arcane_resonance', 0.04, 100, None),
    'ars_nouveau:magebloom': (('ars_nouveau',), 'fibrous', 'arcane_resonance', 0.06, 100, None),
    'ars_nouveau:sourceberry_bush': (('ars_nouveau',), 'soft', 'arcane_resonance', 0.06, 100, None),
    'ars_nouveau:mendosteen_pod': (('ars_nouveau',), 'soft', 'delicate_shimmer', 0.06, 100, None),
    'ars_nouveau:bombegranate_pod': (('ars_nouveau',), 'brittle', 'magma_streaks', 0.06, 100, None),
    'ars_nouveau:frostaya_pod': (('ars_nouveau',), 'crystalline', 'crystalline_bloom', 0.07, 100, None),
    'ars_nouveau:bastion_pod': (('ars_nouveau',), 'brittle', 'arcane_resonance', 0.07, 100, None),
    'ars_nouveau:wilden_wing': (('ars_nouveau',), 'fibrous', 'floating_motes', 0.06, 100, None),
    'ars_nouveau:wilden_horn': (('ars_nouveau',), 'brittle', 'dense_sediment', 0.06, 100, None),
    'ars_nouveau:wilden_spike': (('ars_nouveau',), 'brittle', 'suspended_bubbles', 0.06, 100, None),
    # Abnormals
    'autumnity:snail_goo': (('autumnity',), 'liquid', 'volatile_spores', 0.05, 100, None),
    'upgrade_aquatic:lionfish': (('upgrade_aquatic',), 'soft', 'volatile_spores', 0.08, 100, None),
    'minecraft:cocoa_beans': (('upgrade_aquatic',), 'brittle', 'delicate_shimmer', 0.05, 95, None),
    'atmospheric:aloe_leaves': (('atmospheric',), 'fibrous', 'volatile_spores', 0.06, 100, None),
    'buzzier_bees:four_leaf_clover': (('buzzier_bees',), 'fibrous', 'volatile_spores', 0.05, 100, None),
    'caverns_and_chasms:bejeweled_pearl': (('caverns_and_chasms',), 'crystalline', 'crystalline_bloom', 0.06, 100, None),
    'caverns_and_chasms:cavefish': (('caverns_and_chasms',), 'soft', 'dark_whorls', 0.07, 100, None),
    'caverns_and_chasms:living_flesh': (('caverns_and_chasms',), 'soft', 'viscous_ichor', 0.07, 100, None),
    'caverns_and_chasms:spinel': (('caverns_and_chasms',), 'crystalline', 'crystalline_bloom', 0.04, 100, None),
    'caverns_and_chasms:turquoise': (('caverns_and_chasms',), 'crystalline', 'crystalline_bloom', 0.04, 100, None),
    # Bumblezone
    'the_bumblezone:glistering_honey_crystal': (('the_bumblezone',), 'crystalline', 'viscous_ichor', 0.06, 100, None),
    'the_bumblezone:bee_stinger': (('the_bumblezone',), 'brittle', 'viscous_ichor', 0.05, 100, None),
    'the_bumblezone:bee_soup': (('the_bumblezone',), 'liquid', 'viscous_ichor', 0.06, 100, None),
    # Nether Depths Upgrade
    'netherdepthsupgrade:lava_pufferfish': (('netherdepthsupgrade',), 'soft', 'viscous_ichor', 0.06, 100, None),
    'netherdepthsupgrade:eyeball': (('netherdepthsupgrade',), 'soft', 'magma_streaks', 0.05, 100, None),
    'netherdepthsupgrade:eyeball_fish': (('netherdepthsupgrade',), 'soft', 'magma_streaks', 0.06, 100, None),
    'netherdepthsupgrade:obsidianfish': (('netherdepthsupgrade',), 'brittle', 'dense_sediment', 0.06, 100, None),
    'netherdepthsupgrade:glowdine': (('netherdepthsupgrade',), 'soft', 'aligning_glints', 0.06, 100, None),
    # L2Complements
    'l2complements:soul_flame': (('l2complements',), 'crystalline', 'magma_streaks', 0.04, 100, None),
    'l2complements:hard_ice': (('l2complements',), 'crystalline', 'crystalline_bloom', 0.12, 100, None),
    'l2complements:blackstone_core': (('l2complements',), 'brittle', 'crystalline_bloom', 0.08, 100, None),
    'l2complements:cursed_droplet': (('l2complements',), 'liquid', 'dark_whorls', 0.06, 100, None),
    'l2complements:life_essence': (('l2complements',), 'crystalline', 'delicate_shimmer', 0.06, 100, None),
    'l2complements:captured_shulker_bullet': (('l2complements',), None, 'arcane_resonance', 0.06, 100, None),
    'l2complements:explosion_shard': (('l2complements',), 'brittle', 'crystalline_bloom', 0.05, 100, None),
    'l2complements:heirophant_green': (('l2complements',), 'crystalline', 'crystalline_bloom', 0.06, 100, None),
    'l2complements:force_field': (('l2complements',), None, 'crystalline_bloom', 0.05, 100, None),
    'l2complements:resonant_feather': (('l2complements',), 'fibrous', 'crystalline_bloom', 0.05, 100, None),
    # Mythic Upgrades
    'mythicupgrades:aquamarine_crystal_shard': (('mythicupgrades',), 'crystalline', 'crystalline_bloom', 0.07, 100, None),
    'mythicupgrades:citrine_crystal_shard': (('mythicupgrades',), 'crystalline', 'crystalline_bloom', 0.06, 100, None),
    'mythicupgrades:topaz_crystal_shard': (('mythicupgrades',), 'crystalline', 'crystalline_bloom', 0.06, 100, None),
    'mythicupgrades:peridot_crystal_shard': (('mythicupgrades',), 'crystalline', 'volatile_spores', 0.06, 100, None),
    'mythicupgrades:ruby_crystal_shard': (('mythicupgrades',), 'crystalline', 'viscous_ichor', 0.06, 100, None),
    'mythicupgrades:sapphire_crystal_shard': (('mythicupgrades',), 'crystalline', 'crystalline_bloom', 0.06, 100, None),
    'mythicupgrades:jade_crystal_shard': (('mythicupgrades',), 'crystalline', 'crystalline_bloom', 0.06, 100, None),
    'mythicupgrades:ametrine_crystal_shard': (('mythicupgrades',), 'crystalline', 'arcane_resonance', 0.06, 100, None),
    'mythicupgrades:necoium_ingot': (('mythicupgrades',), None, 'crystalline_bloom', 0.07, 100, None),
    # Undergarden
    'undergarden:blood_globule': (('undergarden',), 'soft', 'viscous_ichor', 0.06, 100, None),
    'undergarden:veil_mushroom': (('undergarden',), 'soft', 'volatile_spores', 0.06, 100, None),
    'undergarden:gloomgourd': (('undergarden',), 'soft', 'viscous_ichor', 0.07, 100, None),
    'undergarden:droopvine_item': (('undergarden',), 'fibrous', 'aligning_glints', 0.05, 100, None),
    # Eidolon
    'eidolon:fungus_sprouts': (('eidolon',), 'fibrous', 'arcane_resonance', 0.05, 100, None),
    'eidolon:wraith_heart': (('eidolon',), 'soft', 'crystalline_bloom', 0.08, 100, None),
    'eidolon:warped_sprouts': (('eidolon',), 'fibrous', 'arcane_resonance', 0.05, 100, None),
    'eidolon:tattered_cloth': (('eidolon',), 'fibrous', 'dark_whorls', 0.05, 100, None),
    'eidolon:death_essence': (('eidolon',), 'crystalline', 'arcane_resonance', 0.06, 100, None),
    'eidolon:withered_heart': (('eidolon',), 'soft', 'dark_whorls', 0.06, 100, None),
    # Forbidden & Arcanus / Malum / Enigmatic Legacy
    'forbidden_arcanus:strange_root': (('forbidden_arcanus',), 'fibrous', 'arcane_resonance', 0.05, 100, None),
    'malum:rotting_essence': (('malum',), 'soft', 'viscous_ichor', 0.06, 100, None),
    'malum:astral_weave': (('malum',), 'fibrous', 'arcane_resonance', 0.05, 100, None),
    'enigmaticlegacy:astral_dust': (('enigmaticlegacy',), 'crystalline', 'arcane_resonance', 0.05, 100, None),
    'enigmaticlegacy:twisted_heart': (('enigmaticlegacy',), 'soft', 'viscous_ichor', 0.07, 100, None),
    # Cyclic vanilla-item reagents (95 so shipped integrations keep priority)
    'minecraft:emerald': (('cyclic',), 'crystalline', 'light_foam', 0.06, 95, None),
    'minecraft:clay': (('cyclic',), None, 'dense_sediment', 0.08, 95, None),
    'minecraft:dried_kelp_block': (('cyclic',), None, 'suspended_bubbles', 0.08, 95, None),
    'minecraft:beetroot': (('cyclic',), 'fibrous', 'dark_whorls', 0.06, 95, None),
    'minecraft:nether_brick': (('cyclic',), 'brittle', 'dark_whorls', 0.07, 95, None),
    'minecraft:rotten_flesh': (('cyclic',), 'soft', 'viscous_ichor', 0.06, 95, None),
    'minecraft:prismarine_shard': (('cyclic',), 'crystalline', 'suspended_bubbles', 0.06, 95, None),
    'minecraft:cod': (('cyclic',), 'soft', 'suspended_bubbles', 0.07, 95, None),
    'minecraft:snowball': (('cyclic',), None, 'floating_motes', 0.10, 95, None),
    'minecraft:ice': (('cyclic',), None, 'crystalline_bloom', 0.12, 95, None),
    'minecraft:pointed_dripstone': (('cyclic',), 'brittle', 'crystalline_bloom', 0.07, 95, None),
    # Shule's Potions (Stage A reagent preparation & reaction profiles; native Potion Cauldron alchemy stays untouched)
    'shulespotions:mandrake_seed': (('shulespotions',), 'fibrous', 'volatile_spores', 0.06, 100, None),
    'shulespotions:allay_essence': (('shulespotions',), 'crystalline', 'arcane_resonance', 0.05, 100, None),
    'shulespotions:bat_ear': (('shulespotions',), 'soft', 'dark_whorls', 0.06, 100, None),
    'shulespotions:dolphin_fin': (('shulespotions',), 'soft', 'suspended_bubbles', 0.07, 100, None),
    'shulespotions:fermented_carrot': (('shulespotions',), 'soft', 'dark_whorls', 0.07, 100, None),
    'shulespotions:ghast_heart': (('shulespotions',), 'soft', 'viscous_ichor', 0.08, 100, None),
    'shulespotions:relic_of_instability': (('shulespotions',), 'brittle', 'arcane_resonance', 0.08, 100, None),
    'shulespotions:emerald_dust': (('shulespotions',), 'crystalline', 'crystalline_bloom', 0.05, 100, None),
    'shulespotions:iron_dust': (('shulespotions',), 'crystalline', 'dense_sediment', 0.06, 100, None),
    'shulespotions:amethyst_dust': (('shulespotions',), 'crystalline', 'arcane_resonance', 0.05, 100, None),
    'shulespotions:gold_dust': (('shulespotions',), 'crystalline', 'aligning_glints', 0.05, 100, None),
    'shulespotions:copper_dust': (('shulespotions',), 'crystalline', 'magma_streaks', 0.05, 100, None),
    'shulespotions:diamond_dust': (('shulespotions',), 'crystalline', 'crystalline_bloom', 0.05, 100, None),
    'shulespotions:crushed_totem': (('shulespotions',), 'brittle', 'delicate_shimmer', 0.07, 100, None),
    'shulespotions:crushed_eye': (('shulespotions',), 'soft', 'arcane_resonance', 0.06, 100, None),
    'shulespotions:netherite_dust': (('shulespotions',), 'crystalline', 'magma_streaks', 0.07, 100, None),
    'shulespotions:fragmented_ender_pearl': (('shulespotions',), 'brittle', 'arcane_resonance', 0.06, 100, None),
    'shulespotions:onyx': (('shulespotions',), 'crystalline', 'dark_whorls', 0.07, 100, None),
    'shulespotions:bastion_fragment': (('shulespotions',), 'brittle', 'magma_streaks', 0.07, 100, None),
    'shulespotions:nitro_spores': (('shulespotions',), 'soft', 'volatile_spores', 0.05, 100, None),
}

# Verified finite non-instant effects for 1.4.1 integrations (duration scales within [0.80, 1.20]).
# Instant effects (irons_spellbooks:instant_mana, upgrade_aquatic:insomnia/restfulness,
# davespotioneering:milk, the_bumblezone:wrath_of_the_hive) are intentionally metadata_only.
EXTENDED_EFFECTS = {
    'apotheosis': ('duration', ['attributeslib:sundering', 'attributeslib:knowledge', 'attributeslib:vitality',
                                'attributeslib:grievous', 'attributeslib:flying']),
    'alexsmobs': ('duration', ['alexsmobs:knockback_resistance', 'alexsmobs:lava_vision', 'alexsmobs:poison_resistance',
                               'alexsmobs:bug_pheromones', 'alexsmobs:soulsteal', 'alexsmobs:clinging']),
    'alexscaves': ('duration', ['alexscaves:magnetizing', 'alexscaves:deepsight', 'alexscaves:sugar_rush']),
    'irons_spellbooks': ('metadata_only', ['irons_spellbooks:instant_mana']),
    'brewing_notes': ('duration', [
        'brewing_notes:builders_reach', 'brewing_notes:companion_sight', 'brewing_notes:iron_guard',
        'brewing_notes:lifeforce', 'brewing_notes:lightfoot', 'brewing_notes:magnetism',
        'brewing_notes:miners_haste', 'brewing_notes:small', 'brewing_notes:soul_reaping',
    ]),
    'floral_tonics_and_tinctures': ('duration', [
        'floral_tonics_and_tinctures:fiery', 'floral_tonics_and_tinctures:floral_scent',
        'floral_tonics_and_tinctures:frosty', 'floral_tonics_and_tinctures:gold_rush',
        'floral_tonics_and_tinctures:magic_resistance', 'floral_tonics_and_tinctures:prickly',
        'floral_tonics_and_tinctures:purifying', 'floral_tonics_and_tinctures:volatility',
        'floral_tonics_and_tinctures:wayfaring',
    ]),
    'ars_nouveau': ('duration', [
        'ars_nouveau:spell_damage', 'ars_nouveau:mana_regen', 'ars_nouveau:recovery',
        'ars_nouveau:blasting', 'ars_nouveau:freezing', 'ars_nouveau:shielding',
    ]),
    'autumnity': ('duration', ['autumnity:extension']),
    'upgrade_aquatic': ('duration', ['upgrade_aquatic:repellence', 'upgrade_aquatic:vibing']),
    'atmospheric': ('duration', ['atmospheric:relief', 'atmospheric:worsening']),
    'buzzier_bees': ('duration', ['minecraft:unluck']),
    'caverns_and_chasms': ('duration', ['caverns_and_chasms:rewind', 'caverns_and_chasms:vampirism']),
    'the_bumblezone': ('duration', ['the_bumblezone:paralyzed']),
    'netherdepthsupgrade': ('duration', ['netherdepthsupgrade:lava_vision']),
    'l2complements': ('duration', [
        'l2complements:flame', 'l2complements:frozen', 'l2complements:stone_cage',
        'l2complements:curse', 'l2complements:cleanse', 'l2complements:armor_reduce', 'l2complements:emerald_splash',
    ]),
    'mythicupgrades': ('duration', [
        'mythicupgrades:ice_shield', 'mythicupgrades:ice_bomb', 'mythicupgrades:freeze',
        'mythicupgrades:static_field', 'mythicupgrades:charged', 'mythicupgrades:topaz_reaction',
        'mythicupgrades:miasma', 'mythicupgrades:lethal_incubation', 'mythicupgrades:blood_thirst',
        'mythicupgrades:damage_deflection', 'mythicupgrades:jade_aura', 'mythicupgrades:arcane_aura',
        'mythicupgrades:necoium_share',
    ]),
    'undergarden': ('duration', ['undergarden:brittleness', 'undergarden:featherweight', 'undergarden:virulent_resistance']),
    'eidolon': ('duration', ['eidolon:chilled', 'eidolon:anchored', 'eidolon:reinforced', 'eidolon:vulnerable', 'eidolon:undeath']),
    'sizeshiftingpotions': ('duration', [
        'sizeshiftingpotions:growing', 'sizeshiftingpotions:shrinking',
        'sizeshiftingpotions:widening', 'sizeshiftingpotions:thinning',
    ]),
    'cyclic': ('duration', [
        'cyclic:stun', 'cyclic:swimspeed', 'cyclic:waterwalk', 'cyclic:snowwalk', 'cyclic:butter',
        'cyclic:frost_walker', 'cyclic:magnetic', 'cyclic:gravity', 'cyclic:reach_distance',
        'cyclic:attack_range', 'cyclic:antigravity', 'cyclic:flight',
    ]),
    'davespotioneering': ('metadata_only', ['davespotioneering:milk']),
    'gulliver': ('duration', ['gulliver:tiny', 'gulliver:huge']),
    'shulespotions': ('duration', [
        'shulespotions:butter_fingers', 'shulespotions:craft_master', 'shulespotions:ender_disruption',
        'shulespotions:explosive_sneeze', 'shulespotions:fertilizer', 'shulespotions:fly',
        'shulespotions:frost_walk', 'shulespotions:high_gravity', 'shulespotions:infested',
        'shulespotions:leech', 'shulespotions:low_gravity', 'shulespotions:nether_corruption',
        'shulespotions:oozing', 'shulespotions:orbital_gravity', 'shulespotions:shadow_manipulation',
        'shulespotions:stone_crusher',
    ]),
}

EXTENDED_ALEMBIC_SKIP = {'malum', 'forbidden_arcanus', 'enigmaticlegacy'}


def extended_family(mod, potion):
    table = EXTENDED_COMPAT[mod][2]
    key = potion.split(':')[1]
    if key in table:
        return table[key]
    stem = key.removeprefix('extra_').removeprefix('long_').removeprefix('strong_')
    stem = stem.removesuffix('_long').removesuffix('_strong').removesuffix('_potion')
    return table.get(stem) or table.get(f'{stem}_potion', 'arcane_resonance')


def compat_files():
    out = {}
    for mod, (containers, mixes, _) in COMPAT.items():
        for container in containers:
            for src, reagent, dst in mixes:
                path = DATA / f'recipes/compat/{mod}/{container}/{src.split(":")[1]}__{reagent.split(":")[1]}.json'
                assert path not in out, path
                out[path] = compat_infusion(mod, src, reagent, dst, container)
        for kind, recipe in compat_alembic(mod).items():
            out[DATA / f'recipes/compat/{mod}/{kind}.json'] = recipe
        out[DATA / f'{MOD}/effect_policies/compat/{mod}.json'] = compat_effect_policy(mod)
    for item in COMPAT_REAGENTS:
        for idx, mod in enumerate(COMPAT_REAGENTS[item][0]):
            out[DATA / f'{MOD}/reagent_profiles/{compat_profile_id(item, mod).split(":")[1]}.json'] = compat_reagent_profile(
                item, mod, 100 - idx)

    # Conditional Apothecary + Iron's Spellbooks routes
    both = mods_all_loaded('apothecary', 'irons_spellbooks')
    for src, reagent, dst in APOTHECARY_IRONS_MIXES:
        phase, rl = compat_role(reagent)
        step = {'reagent': {'item': reagent}, 'phase': phase, 'role': rl}
        if reagent == 'irons_spellbooks:arcane_essence':
            step['preparation_profile'] = f'{MOD}:compat/irons_spellbooks/arcane_essence'
        slug = f'irons_{src.split(":")[1]}__{reagent.split(":")[1]}'
        path = DATA / f'recipes/compat/apothecary/potion/{slug}.json'
        assert path not in out, path
        out[path] = {
            'conditions': both, 'type': f'{MOD}:infusion', 'schema_version': 1, 'adapter': f'{MOD}:forge_registry',
            'input': {'item': 'minecraft:potion', 'potion': src, 'match': 'canonical'}, 'steps': [step],
            'expected_output': {'item': 'minecraft:potion', 'potion': dst},
            'batch': {'max_servings': 6, 'servings_per_reagent': 3}, 'brew_profile': f'{MOD}:arcane_resonance',
        }
    out[DATA / f'{MOD}/effect_policies/compat/apothecary/irons_mana.json'] = {
        'schema_version': 1, 'conditions': both, 'priority': 0,
        'effects': ['apothecary:mana_regeneration', 'apothecary:mana_exhaustion'],
        'quality_mode': 'duration', 'minimum_multiplier': 0.80, 'maximum_multiplier': 1.20,
        'allow_amplifier_change': False, 'allow_infinite_duration_change': False,
    }

    # Extended 1.4.1 mod packs under compat/<modid>/
    for item, (mods, mode, fam, cooling, prio, extra_cond) in EXTENDED_REAGENTS.items():
        for idx, mod in enumerate(mods):
            pid = f'compat/{mod}/{item.split(":")[1]}'
            conds = mod_loaded(mod) + (extra_cond or [])
            prof = {'schema_version': 1, 'conditions': conds, 'priority': prio - idx, 'selector': {'items': [item]}}
            sens = 1.0
            if mode:
                dur, endp, lim, over, sens = PREP[mode]
                prof['preparation'] = {'mode': mode, 'duration_ticks': dur, 'endpoint': endp,
                                       'pressure_limit': lim, 'overwork_threshold': over}
            prof['reaction'] = {'profile': f'{MOD}:{fam}', 'addition_cooling': cooling, 'foam_sensitivity': sens}
            p_path = DATA / f'{MOD}/reagent_profiles/{pid}.json'
            assert p_path not in out, p_path
            out[p_path] = prof

    for mod, (containers, mixes, _) in EXTENDED_COMPAT.items():
        for container in containers:
            for src, reagent, dst in mixes:
                phase, rl = compat_role(reagent)
                step = {'reagent': {'item': reagent}, 'phase': phase, 'role': rl}
                if rl in ('effect', 'corruption'):
                    if reagent in EXTENDED_REAGENTS and EXTENDED_REAGENTS[reagent][1]:
                        mods = EXTENDED_REAGENTS[reagent][0]
                        owner = mod if mod in mods else mods[0]
                        step['preparation_profile'] = f'{MOD}:compat/{owner}/{reagent.split(":")[1]}'
                    elif reagent in COMPAT_REAGENTS and COMPAT_REAGENTS[reagent][1]:
                        step['preparation_profile'] = compat_profile_id(reagent, mod)
                    elif reagent.removeprefix('minecraft:') in PREPARABLE:
                        step['preparation_profile'] = f'{MOD}:{reagent.removeprefix("minecraft:")}'
                prefix = 'water_' if src == WATER else (src.split(':')[1] + '__')
                path = DATA / f'recipes/compat/{mod}/{container}/{prefix}{reagent.split(":")[1]}.json'
                assert path not in out, path
                out[path] = {
                    'conditions': mod_loaded(mod), 'type': f'{MOD}:infusion', 'schema_version': 1,
                    'adapter': f'{MOD}:forge_registry',
                    'input': {'item': f'minecraft:{container}', 'potion': src, 'match': 'canonical'},
                    'steps': [step], 'expected_output': {'item': f'minecraft:{container}', 'potion': dst},
                    'batch': {'max_servings': 6, 'servings_per_reagent': 3},
                    'brew_profile': f'{MOD}:{extended_family(mod, dst)}',
                }
        if mod not in EXTENDED_ALEMBIC_SKIP:
            for kind, recipe in compat_alembic(mod).items():
                out[DATA / f'recipes/compat/{mod}/{kind}.json'] = recipe

    for mod, rel, conds, inp, reag, phase, rl, exp_out, fam, prep_prof in EXTENDED_EXTRA_PLANS:
        step = {'reagent': reag, 'phase': phase, 'role': rl}
        if prep_prof:
            step['preparation_profile'] = prep_prof
        elif 'item' in reag and reag['item'] in EXTENDED_REAGENTS and EXTENDED_REAGENTS[reag['item']][1]:
            mods = EXTENDED_REAGENTS[reag['item']][0]
            owner = mod if mod in mods else mods[0]
            step['preparation_profile'] = f'{MOD}:compat/{owner}/{reag["item"].split(":")[1]}'
        path = DATA / f'recipes/compat/{rel}.json'
        assert path not in out, path
        out[path] = {
            'conditions': conds, 'type': f'{MOD}:infusion', 'schema_version': 1, 'adapter': f'{MOD}:forge_registry',
            'input': inp, 'steps': [step], 'expected_output': exp_out,
            'batch': {'max_servings': 6, 'servings_per_reagent': 3}, 'brew_profile': f'{MOD}:{fam}',
        }

    for mod, (mode, effects) in EXTENDED_EFFECTS.items():
        pol_path = DATA / f'{MOD}/effect_policies/compat/{mod}.json'
        assert pol_path not in out, pol_path
        out[pol_path] = {
            'schema_version': 1, 'conditions': mod_loaded(mod), 'priority': 0,
            'effects': effects, 'quality_mode': mode,
            'minimum_multiplier': 0.80, 'maximum_multiplier': 1.20,
            'allow_amplifier_change': False, 'allow_infinite_duration_change': False,
        }
    return out


# ---- advancements: a root plus one per milestone, each awarded only from a committed server outcome ----
def advancement(name, icon, parent, frame='task', criteria=None, toast=True):
    display = {'icon': {'item': icon}, 'title': {'translate': f'advancements.{MOD}.{name}.title'},
               'description': {'translate': f'advancements.{MOD}.{name}.description'}, 'frame': frame,
               'show_toast': toast, 'announce_to_chat': toast, 'hidden': False}
    topic = {'root': 'start', 'first_brew': 'controls', 'prepare_kit': 'reagents', 'resume': 'recovery', 'fine_batch': 'quality', 'masterwork_batch': 'quality'}.get(name, 'stations')
    display['description']['extra'] = [{'text': ' — '}, {'translate': f'item.{MOD}.brewers_notebook'}, {'text': ': '}, {'translate': f'notebook.{MOD}.tab.{topic}'}]
    if parent is None:
        display['background'] = 'minecraft:textures/block/bricks.png'
    out = {'display': display}
    if parent is not None:
        out['parent'] = f'{MOD}:{parent}'
    out['criteria'] = criteria or {name: {'trigger': f'{MOD}:milestone', 'conditions': {'milestone': name}}}
    return out


ADVANCEMENTS = {
    'root': advancement('root', f'{MOD}:brewers_kettle', None, toast=False, criteria={
        'has_station': {'trigger': 'minecraft:inventory_changed', 'conditions': {'items': [
            {'items': [f'{MOD}:apothecary_mortar', f'{MOD}:brewers_kettle', f'{MOD}:alembic']}]}}}),
    'prepare_kit': advancement('prepare_kit', f'{MOD}:prepared_reagent_kit', 'root'),
    'first_brew': advancement('first_brew', 'minecraft:potion', 'root'),
    'resume': advancement('resume', f'{MOD}:recovery_batch', 'first_brew'),
    'fine_batch': advancement('fine_batch', f'{MOD}:wooden_brewing_paddle', 'first_brew'),
    'masterwork_batch': advancement('masterwork_batch', f'{MOD}:iron_brewing_paddle', 'fine_batch', frame='challenge'),
    'six_servings': advancement('six_servings', f'{MOD}:batch_carrier', 'first_brew', frame='goal'),
    'purify': advancement('purify', f'{MOD}:alembic', 'first_brew'),
    'reclaim': advancement('reclaim', f'{MOD}:spent_alchemical_salt', 'purify'),
}

# ---- tags ----
CARRIER_STORABLE_OPTIONAL = [
    'apotheosis:potion_charm',
    'alexsmobs:lava_bottle', 'alexsmobs:poison_bottle', 'alexsmobs:komodo_spit_bottle',
    'irons_spellbooks:evasion_elixir', 'irons_spellbooks:greater_evasion_elixir',
    'irons_spellbooks:invisibility_elixir', 'irons_spellbooks:greater_invisibility_elixir',
    'irons_spellbooks:oakskin_elixir', 'irons_spellbooks:greater_oakskin_elixir',
    'irons_spellbooks:greater_healing_potion', 'irons_spellbooks:netherward_tincture',
    'irons_spellbooks:tincture_of_forgetfulness', 'irons_spellbooks:blood_vial',
    'irons_spellbooks:ice_venom_vial', 'irons_spellbooks:lightning_bottle',
    'floral_tonics_and_tinctures:tonic', 'floral_tonics_and_tinctures:tincture',
    'reliquary:potion', 'reliquary:splash_potion', 'reliquary:lingering_potion',
    'reliquary:aphrodite_potion', 'reliquary:fertile_potion', 'reliquary:angelheart_vial',
    'ars_nouveau:potion_flask', 'ars_nouveau:potion_flask_extend_time', 'ars_nouveau:potion_flask_amplify',
    'botania:brew_vial', 'botania:brew_flask', 'botania:vial', 'botania:flask', 'botania:incense_stick',
    'bloodmagic:alchemy_flask', 'bloodmagic:alchemy_flask_throwable', 'bloodmagic:alchemy_flask_lingering',
    'thermal:potion_infuser', 'thermal:potion_quiver',
    'potionbundles:potion_bundle', 'potionbundles:splash_potion_bundle', 'potionbundles:lingering_potion_bundle',
    'caverns_and_chasms:tether_potion', 'caverns_and_chasms:impact_potion', 'caverns_and_chasms:trail_potion',
    'forbidden_arcanus:aureal_bottle', 'forbidden_arcanus:splash_aureal_bottle',
    'enigmaticlegacy:common_potion', 'enigmaticlegacy:common_potion_splash', 'enigmaticlegacy:common_potion_lingering',
    'enigmaticlegacy:ultimate_potion', 'enigmaticlegacy:ultimate_potion_splash', 'enigmaticlegacy:ultimate_potion_lingering',
    'enigmaticlegacy:recall_potion', 'enigmaticlegacy:redemption_potion', 'enigmaticlegacy:twisted_potion',
    'enigmaticlegacy:wormhole_potion',
    'herbalbrews:flask', 'herbalbrews:green_tea', 'herbalbrews:black_tea', 'herbalbrews:hibiscus_tea',
    'herbalbrews:lavender_tea', 'herbalbrews:oolong_tea', 'herbalbrews:rooibos_tea',
    'herbalbrews:yerba_mate_tea', 'herbalbrews:coffee', 'herbalbrews:milk_coffee',
    'hexalia:rustic_bottle', 'hexalia:brew_of_arachnid_grace', 'hexalia:brew_of_bloodlust',
    'hexalia:brew_of_daybloom', 'hexalia:brew_of_gravebloom', 'hexalia:brew_of_hollow_silence',
    'hexalia:brew_of_homestead', 'hexalia:brew_of_siphon', 'hexalia:brew_of_slimewalker',
    'hexalia:brew_of_spikeskin',
    'elixirum:elixir',
    'shulespotions:small_potion_bottle', 'shulespotions:throwable_potion_bottle',
]

TAGS = {
    'items/brewing_paddles': [f'{MOD}:wooden_brewing_paddle', f'{MOD}:iron_brewing_paddle'],
    'items/burner_fuel': ['minecraft:blaze_powder'],
    # Shulker boxes need no entry: their items already refuse to fit inside container items.
    'items/carrier_excluded': [f'{MOD}:recovery_batch', f'{MOD}:batch_carrier', 'minecraft:bundle'],
    'items/carrier_storable': [{'id': item_id, 'required': False} for item_id in CARRIER_STORABLE_OPTIONAL],
}
VANILLA_TAGS = {
    'blocks/mineable/pickaxe': [f'{MOD}:apothecary_mortar', f'{MOD}:brewers_kettle', f'{MOD}:alembic'],
    'blocks/mineable/axe': [f'{MOD}:apothecary_rack'],
}

STATIONS = ['apothecary_mortar', 'brewers_kettle', 'alembic']


def loot(block):
    return {'type': 'minecraft:block', 'pools': [{
        'rolls': 1, 'bonus_rolls': 0,
        'entries': [{'type': 'minecraft:item', 'name': f'{MOD}:{block}', 'functions': [{
            'function': 'minecraft:copy_nbt', 'source': 'block_entity',
            'ops': [{'source': 'FuelCharges', 'target': 'BlockEntityTag.FuelCharges', 'op': 'replace'}]}]}],
        'conditions': [{'condition': 'minecraft:survives_explosion'}]}]}


# ---- models ----
def box(frm, to, tex, faces='all', uv=None):
    out = {'from': frm, 'to': to, 'faces': {}}
    names = ['north', 'south', 'east', 'west', 'up', 'down'] if faces == 'all' else faces
    for f in names:
        face = {'texture': tex}
        if f in ('north', 'south'):
            face['uv'] = [frm[0], 16 - to[1], to[0], 16 - frm[1]]
        elif f in ('east', 'west'):
            face['uv'] = [frm[2], 16 - to[1], to[2], 16 - frm[1]]
        else:
            face['uv'] = [frm[0], frm[2], to[0], to[2]]
        if f == 'down':
            face['cullface'] = 'down' if frm[1] == 0 else None
            if face['cullface'] is None:
                del face['cullface']
        out['faces'][f] = face
    return out


def _uv_span(a, b):
    """A face's UV span for model coordinates a..b, kept inside one texture (parts may reach past the block)."""
    size = b - a
    if size >= 16:
        return 0, 16
    shift = 0
    while a + shift < 0:
        shift += 16
    while b + shift > 16:
        shift -= 16
    if a + shift < 0:
        return 0, size
    return a + shift, b + shift


def part(frm, to, faces, rotation=None, shade=True):
    """One model element with a texture per face ({'north': '#copper', ...}); UVs follow the coordinates."""
    out = {'from': [round(v, 4) for v in frm], 'to': [round(v, 4) for v in to], 'faces': {}}
    for f, tex in faces.items():
        if f in ('north', 'south'):
            u0, u1 = _uv_span(frm[0], to[0])
            v0, v1 = _uv_span(16 - to[1], 16 - frm[1])
        elif f in ('east', 'west'):
            u0, u1 = _uv_span(frm[2], to[2])
            v0, v1 = _uv_span(16 - to[1], 16 - frm[1])
        else:
            u0, u1 = _uv_span(frm[0], to[0])
            v0, v1 = _uv_span(frm[2], to[2])
        face = {'texture': tex, 'uv': [round(u0, 4), round(v0, 4), round(u1, 4), round(v1, 4)]}
        if f == 'down' and frm[1] == 0:
            face['cullface'] = 'down'
        out['faces'][f] = face
    if rotation:
        out['rotation'] = rotation
    if not shade:
        out['shade'] = False
    return out


ALL = ('north', 'south', 'east', 'west', 'up', 'down')


def solid(frm, to, tex, skip=()):
    return part(frm, to, {f: tex for f in ALL if f not in skip})


def kettle_model(lit=False):
    """The close-up kettle (1.2.0): an open copper pot with a lowered near rim over an iron firebox; the bottle rail in
    front, the spout carriage's pipe along the near side, the dose tray and book stand on the left, the paddle's handle
    loop and the by-product basket on the right. Moving parts (paddle, carriage, knob, lid, cups, bottles, book pages)
    are drawn by the block entity renderer at the same coordinates as WorkshopParts."""
    t = {'particle': f'{MOD}:block/kettle_iron', 'iron': f'{MOD}:block/kettle_iron', 'copper': f'{MOD}:block/kettle_copper', 'rim': f'{MOD}:block/kettle_rim',
         'burner': f'{MOD}:block/kettle_burner', 'vent': f'{MOD}:block/kettle_vent' if lit else f'{MOD}:block/kettle_vent_cold',
         'wood': f'{MOD}:block/kettle_rack'}
    C, I, W, B, R = '#copper', '#iron', '#wood', '#burner', '#rim'
    els = [
        # firebox and its draft vent
        part([0.6, 0, 0.8], [15.4, 4, 15.4], {'south': B, 'east': B, 'west': B, 'up': B, 'down': B}),
        part([0.6, 0, 0.79], [15.4, 4, 0.8], {'north': '#vent'}),
        # front deck: fuel hatch (right), flame grate (centre), burner dial plate (left)
        solid([1.4, 4, 1.0], [4.4, 5.6, 2.8], I),
        solid([2.4, 5.6, 1.6], [3.4, 5.8, 2.2], C),
        solid([5.0, 4.0, 1.1], [10.0, 4.15, 2.9], I),
        solid([4.9, 4.15, 1.1], [5.15, 4.35, 2.9], I),
        solid([9.85, 4.15, 1.1], [10.1, 4.35, 2.9], I),
        solid([12.4, 4.0, 0.8], [15.4, 4.3, 3.0], C),
        # vessel floor and walls: copper outside, dark iron inside; the near wall is lowered and the sides step down to it
        part([3, 4, 4], [11, 5, 14], {'up': I}),
        part([2, 4, 14], [12, 12.5, 15], {'north': I, 'south': C, 'east': C, 'west': C, 'up': C}),
        part([3, 4, 3], [11, 10, 4], {'north': C, 'south': I, 'up': C}),
        part([2, 4, 3], [3, 10.5, 6], {'west': C, 'east': I, 'north': C, 'up': C}),
        part([2, 4, 6], [3, 11.25, 9.5], {'west': C, 'east': I, 'up': C}),
        part([2, 10.7, 6], [3, 11.05, 6], {'north': C}),
        part([2, 4, 9.5], [3, 12, 14], {'west': C, 'east': I, 'up': C}),
        part([2, 11.45, 9.5], [3, 11.8, 9.5], {'north': C}),
        part([11, 4, 3], [12, 10.5, 6], {'east': C, 'west': I, 'north': C, 'up': C}),
        part([11, 4, 6], [12, 11.25, 9.5], {'east': C, 'west': I, 'up': C}),
        part([11, 10.7, 6], [12, 11.05, 6], {'north': C}),
        part([11, 4, 9.5], [12, 12, 14], {'east': C, 'west': I, 'up': C}),
        part([11, 11.45, 9.5], [12, 11.8, 9.5], {'north': C}),
        # rims: the near lip curls outward, the back rim stands proud
        solid([2.6, 9.6, 2.5], [11.4, 10.2, 3.0], R),
        solid([1.7, 12.2, 13.8], [12.3, 12.8, 15.3], R),
        # Rolled side lips meet the front/back bands. Every rise has a copper end cap.
        solid([1.8, 10.3, 2.8], [3.08, 10.7, 6], R),
        solid([1.8, 11.05, 6], [3.08, 11.45, 9.5], R),
        solid([1.8, 11.8, 9.5], [3.08, 12.2, 13.8], R),
        solid([10.92, 10.3, 2.8], [12.2, 10.7, 6], R),
        solid([10.92, 11.05, 6], [12.2, 11.45, 9.5], R),
        solid([10.92, 11.8, 9.5], [12.2, 12.2, 13.8], R),
        # A stepped lower shell gives the vessel weight, below its liquid and clear of every control.
        solid([2.5, 4.0, 3.5], [11.5, 4.8, 14.5], C),
        solid([1.75, 5.0, 5.0], [2.0, 9.2, 13.0], C),
        solid([12.0, 5.0, 5.0], [12.25, 9.2, 13.0], C),
        # rivet band
        solid([2.8, 6.2, 2.85], [11.2, 6.7, 3.0], I),
        part([1.85, 6.2, 3.0], [2.0, 6.7, 15.0], {'west': I, 'north': I, 'up': I, 'down': I}),
        part([12.0, 6.2, 3.0], [12.15, 6.7, 15.0], {'east': I, 'north': I, 'up': I, 'down': I}),
        # the right handle loop (the paddle's rest)
        solid([0.6, 10.4, 6.6], [2.0, 11.0, 10.2], I),
        solid([0.6, 9.2, 6.6], [1.2, 10.4, 7.2], I),
        solid([0.6, 9.2, 9.6], [1.2, 10.4, 10.2], I),
        # spout pipe along the near side on two posts, fed through the near wall; kept forward and low so the close-up
        # camera sees the dose cups and the tray's first row past it
        solid([0.6, 4.3, 0.8], [1.2, 9.9, 1.6], I),
        solid([14.8, 4.3, 0.8], [15.4, 9.9, 1.6], I),
        solid([1.2, 9.2, 0.8], [14.8, 9.8, 1.6], C),
        solid([6.6, 8.4, 1.4], [7.4, 9.6, 3.2], C),
        # the bottle rail: board, front lip and brackets
        solid([0.6, 3.2, -2.6], [15.4, 3.6, 0.6], W),
        solid([0.6, 3.6, -2.6], [15.4, 4.0, -2.3], W),
        solid([1.6, 1.6, -0.6], [2.4, 3.2, 0.8], W),
        solid([13.6, 1.6, -0.6], [14.4, 3.2, 0.8], W),
        # dose tray (left), its rim, and the book stand behind it
        solid([12.2, 4.0, 4.1], [15.8, 4.4, 11.9], W),
        solid([15.5, 4.4, 4.1], [15.8, 4.9, 11.9], W),
        solid([13.4, 4.0, 13.1], [14.6, 8.0, 14.3], W),
        part([12.4, 8.0, 12.1], [15.6, 8.6, 15.9], {f: W for f in ALL}, {'origin': [14, 8.3, 14.0], 'axis': 'x', 'angle': -22.5}),
        # by-product basket (right, back)
        solid([0.2, 4.0, 11.4], [2.2, 4.4, 15.4], W),
        solid([0.2, 4.4, 11.4], [0.5, 6.6, 15.4], W),
        solid([1.9, 4.4, 11.4], [2.2, 6.6, 15.4], W),
        solid([0.5, 4.4, 11.4], [1.9, 6.6, 11.7], W),
        solid([0.5, 4.4, 15.1], [1.9, 6.6, 15.4], W),
    ]
    return {'parent': 'block/block', 'render_type': 'minecraft:cutout', 'textures': t, 'elements': els, 'display': {'gui': {'rotation': [30, 225, 0], 'translation': [0, 0, 0], 'scale': [0.76, 0.76, 0.76]}}}


def mortar_model():
    """The close-up mortar: a stone bowl with its near wall lowered so the material and the pestle's contact stay in
    view, on a wooden base; ledges for the dose cup (front left) and the kit shelf (back right)."""
    t = {'particle': f'{MOD}:block/mortar_stone', 'stone': f'{MOD}:block/mortar_stone', 'wood': f'{MOD}:block/mortar_wood',
         'pestle': f'{MOD}:block/mortar_pestle', 'inner': f'{MOD}:block/mortar_inner', 'handle': f'{MOD}:block/apparatus_wood'}
    S, W, D = '#stone', '#wood', '#inner'
    els = [
        solid([3, 0, 3], [13, 3, 13], W),
        solid([3.2, 3, 3.2], [12.8, 4.0, 12.8], S),
        part([3.5, 4, 3.5], [12.5, 5, 12.5], {'up': D, 'down': S}),
        part([2.5, 3, 2.5], [13.5, 7.5, 3.5], {f: D if f == 'south' else S for f in ALL}),
        part([2.5, 3, 12.5], [13.5, 9, 13.5], {f: D if f == 'north' else S for f in ALL}),
        part([2.5, 3, 3.5], [3.5, 8.2, 8], {f: D if f == 'east' else S for f in ALL}),
        part([2.5, 3, 8], [3.5, 9, 12.5], {f: D if f == 'east' else S for f in ALL}),
        part([12.5, 3, 3.5], [13.5, 8.2, 8], {f: D if f == 'west' else S for f in ALL}),
        part([12.5, 3, 8], [13.5, 9, 12.5], {f: D if f == 'west' else S for f in ALL}),
        # rim lip and chamfered corners
        solid([2.3, 7.5, 2.3], [13.7, 7.9, 2.7], S),
        solid([2.3, 9.0, 13.3], [13.7, 9.4, 13.7], S),
        # ledges: dose cup (front left), kit shelf (back right), scraper rest peg (front right)
        solid([11.6, 0, -2.0], [16, 0.8, 2.0], W),
        solid([0, 0, 11.2], [5.4, 0.8, 16], W),
        solid([0.8, 3, 1.0], [2.6, 7.2, 2.6], W),
    ]
    return {'parent': 'block/block', 'render_type': 'minecraft:cutout', 'textures': t, 'elements': els}


def mortar_item_model():
    """Inventory silhouette is assembled; only the placed block delegates the pestle to the BER."""
    model = mortar_model()
    # The item and live pestle use the same pale head and wooden grip.
    model['elements'].extend([
        solid([9.1, 5.2, 5.1], [10.8, 6.6, 6.8], '#pestle'),
        solid([9.35, 6.6, 5.35], [10.55, 7.2, 6.55], '#pestle'),
        solid([9.55, 7.2, 5.55], [10.35, 14.6, 6.35], '#handle')])
    return model


def alembic_model():
    """The close-up alembic: boiler with a front sight window -> hood with the charge funnel, clamp and the
    purify/reclaim fitting -> vapour neck -> raised condenser jacket at the back (glass, in alembic_glass) with the
    coolant funnel -> diverter -> the receiver flask (glass, front left) or the separate waste crock (front centre), both
    in view. Burner knob and the bottles to charge stand on the base in front; the fuel hatch is on its front face.
    Moving parts are drawn by the renderer at WorkshopParts."""
    t = {'particle': f'{MOD}:block/alembic_copper', 'copper': f'{MOD}:block/alembic_copper', 'brick': f'{MOD}:block/alembic_brick',
         'glass': f'{MOD}:block/alembic_glass', 'iron': f'{MOD}:block/kettle_iron'}
    C, Br, I = '#copper', '#brick', '#iron'
    els = [
        solid([1, 0, 1], [15, 3, 15], Br),
        # fuel hatch on the front face
        solid([10, 0.4, 0.75], [14, 2.8, 1.0], I),
        solid([11.4, 1.2, 0.5], [12.6, 1.8, 0.75], C),
        # boiler: walls built around the sight window (x 2.8..6.8, y 4.2..8.4) on its front
        solid([1.6, 3, 5], [8.0, 3.25, 11.6], I),
        solid([1.6, 3.25, 5], [2.8, 9.4, 5.6], C),
        solid([6.8, 3, 5], [8, 9.4, 5.6], C),
        solid([2.8, 3, 5], [6.8, 4.2, 5.6], C),
        solid([2.8, 8.4, 5], [6.8, 9.4, 5.6], C),
        solid([1.6, 3, 11], [8, 9.4, 11.6], C),
        part([1.6, 3, 5.6], [2.2, 9.4, 11], {'west': C, 'east': I, 'up': C}),
        part([7.4, 3, 5.6], [8, 9.4, 11], {'east': C, 'west': I, 'up': C}),
        part([2.2, 3, 5.6], [7.4, 3.6, 11], {'up': I}),
        solid([1.6, 9.0, 5.6], [8, 9.4, 11], C),
        # hood and funnel collar
        solid([2.6, 9.4, 6.0], [7.0, 10.2, 10.6], C),
        solid([3.0, 10.2, 6.4], [6.6, 11.8, 10.2], C),
        solid([4.0, 11.8, 7.4], [5.6, 12.4, 9.2], C),
        # vapour neck: up from the hood, across and back, down into the condenser cap
        solid([6.2, 11.8, 8.0], [7.0, 13.6, 8.8], C),
        solid([6.2, 13.6, 8.0], [11.6, 14.4, 8.8], C),
        solid([10.8, 13.6, 8.8], [11.6, 14.4, 11.0], C),
        solid([10.8, 12.4, 10.2], [11.6, 13.6, 11.0], C),
        # condenser at the back: caps, stand, outlet pipe; the jacket itself is glass
        solid([10.2, 12.0, 9.4], [14.2, 12.4, 15.2], C),
        solid([10.2, 7.0, 9.4], [14.2, 7.4, 15.2], C),
        solid([10.6, 3, 9.8], [11.2, 7.0, 10.4], I),
        solid([13.2, 3, 14.2], [13.8, 7.0, 14.8], I),
        solid([11.8, 6.4, 8.6], [12.6, 7.0, 9.8], C),
        # coolant funnel: narrow stem below an open, broad mouth at the existing interaction target
        solid([12.2, 12.4, 11.4], [13.2, 13.1, 12.6], C),
        part([11.95, 13.0, 11.15], [13.45, 13.05, 12.85], {'up': I}),
        solid([11.6, 13.0, 10.8], [13.8, 13.8, 11.15], C),
        solid([11.6, 13.0, 12.85], [13.8, 13.8, 13.2], C),
        solid([11.6, 13.0, 11.15], [11.95, 13.8, 12.85], C),
        solid([13.45, 13.0, 11.15], [13.8, 13.8, 12.85], C),
        # handwheel spindle (the wheel turns in the renderer)
        solid([14.0, 8.4, 11.9], [14.8, 9.0, 12.5], I),
        # diverter body and its two outlets: forward to the receiver flask, right to the waste crock
        solid([11.2, 6.0, 7.4], [13.2, 7.4, 8.6], C),
        solid([13.0, 6.6, 5.0], [13.6, 7.0, 7.4], C),
        solid([10.4, 6.4, 7.6], [11.2, 7.0, 8.2], C),
        # waste crock (front centre): dark earthenware, open
        part([8.6, 3, 6.2], [11.0, 3.4, 9.2], {'up': I}),
        solid([8.6, 3.4, 6.2], [9.0, 5.2, 9.2], Br),
        solid([10.6, 3.4, 6.2], [11.0, 5.2, 9.2], Br),
        solid([9.0, 3.4, 6.2], [10.6, 5.2, 6.6], Br),
        solid([9.0, 3.4, 8.8], [10.6, 5.2, 9.2], Br),
        # the stand for the bottles to charge (front right)
        solid([0.6, 3, 0.6], [7.0, 3.4, 4.6], I),
    ]
    return {'parent': 'block/block', 'render_type': 'minecraft:cutout', 'textures': t, 'elements': els, 'display': {'gui': {'rotation': [30, 225, 0], 'translation': [0, 0, 0], 'scale': [0.76, 0.76, 0.76]}}}


def alembic_glass_model():
    G = '#glass'
    return {'parent': 'block/block', 'render_type': 'minecraft:translucent',
            'textures': {'particle': f'{MOD}:block/alembic_glass', 'glass': f'{MOD}:block/alembic_glass'},
            'elements': [
                part([2.8, 4.2, 5.05], [6.8, 8.4, 5.15], {'north': G, 'south': G}),
                part([10.4, 7.4, 9.6], [14.0, 12.0, 15.0], {f: G for f in ('north', 'south', 'east', 'west')}),
                part([11.8, 3, 3.4], [15.0, 5.8, 7.2], {f: G for f in ('north', 'south', 'east', 'west', 'up')}),
                part([12.8, 5.8, 4.6], [14.0, 6.6, 5.8], {f: G for f in ('north', 'south', 'east', 'west')}),
            ]}


def rack_model():
    # Match the station furniture: joined shelf boards, solid timber uprights and darker cut edges.
    textures = {'particle': f'{MOD}:block/kettle_rack', 'wood': f'{MOD}:block/kettle_rack',
                'edge': f'{MOD}:block/apparatus_wood'}
    shelves = [part([0, y, 2], [16, y + 2, 8],
                    {face: '#edge' if face in ('north', 'east', 'west') else '#wood' for face in ALL})
               for y in (0, 7, 14)]
    uprights = [solid([x, 0, 7], [x + 1, 16, 9], '#edge') for x in (0, 15)]
    dividers = [solid([x, 2, 6.8], [x + .5, 14, 8], '#edge', skip=('up', 'down')) for x in (5.2, 10.3)]
    return {'parent': 'block/block', 'textures': textures, 'elements': shelves + uprights + dividers}


def blockstate(block):
    if block == 'alembic':
        parts = []
        for facing, y in (('north', 0), ('east', 90), ('south', 180), ('west', 270)):
            when = {'facing': facing}
            opaque = {'model': f'{MOD}:block/alembic'}
            glass = {'model': f'{MOD}:block/alembic_glass'}
            if y: opaque['y'] = y; glass['y'] = y
            parts.extend([{'when': when, 'apply': opaque}, {'when': when, 'apply': glass}])
        return {'multipart': parts}
    variants = {}
    for facing, y in (('north', 0), ('east', 90), ('south', 180), ('west', 270)):
        for lit in ('false', 'true'):
            v = {'model': f'{MOD}:block/{block}' + ('_lit' if block == 'brewers_kettle' and lit == 'true' else '')}
            if y:
                v['y'] = y
            variants[f'facing={facing},lit={lit}'] = v
    return {'variants': variants}


ITEM_MODELS = {
    'wooden_brewing_paddle': {'parent': 'minecraft:item/handheld', 'textures': {'layer0': f'{MOD}:item/wooden_brewing_paddle'}},
    'iron_brewing_paddle': {'parent': 'minecraft:item/handheld', 'textures': {'layer0': f'{MOD}:item/iron_brewing_paddle'}},
}
for name in ('prepared_reagent_kit', 'recovery_batch', 'batch_carrier', 'batch_carrier_strapped', 'brewers_notebook', 'spent_alchemical_salt'):
    ITEM_MODELS[name] = {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'{MOD}:item/{name}'}}
ITEM_MODELS['batch_carrier']['overrides'] = [{'predicate': {f'{MOD}:strapped': 1}, 'model': f'{MOD}:item/batch_carrier_strapped'}]
for block in STATIONS:
    ITEM_MODELS[block] = {'parent': f'{MOD}:block/{block}'}
ITEM_MODELS['apothecary_mortar'] = {'parent': f'{MOD}:block/apothecary_mortar_item'}


def files():
    out = {}
    for c in CONTAINERS:
        for src, reagent, dst in MIXES:
            out[DATA / f'recipes/infusion/{c}/{src}__{reagent}.json'] = infusion(src, reagent, dst, c)
    out[DATA / 'recipes/infusion/container/splash.json'] = {
        'type': f'{MOD}:infusion', 'schema_version': 1, 'adapter': f'{MOD}:forge_registry',
        'input': {'item': 'minecraft:potion', 'match': 'item'},
        'steps': [{'reagent': {'item': 'minecraft:gunpowder'}, 'phase': 'settle', 'role': 'container'}],
        'expected_output': {'item': 'minecraft:splash_potion', 'potion': 'same'},
        'batch': {'max_servings': 6, 'servings_per_reagent': 3}}
    out[DATA / 'recipes/infusion/container/lingering.json'] = {
        'type': f'{MOD}:infusion', 'schema_version': 1, 'adapter': f'{MOD}:forge_registry',
        'input': {'item': 'minecraft:splash_potion', 'match': 'item'},
        'steps': [{'reagent': {'item': 'minecraft:dragon_breath'}, 'phase': 'settle', 'role': 'container'}],
        'expected_output': {'item': 'minecraft:lingering_potion', 'potion': 'same'},
        'batch': {'max_servings': 6, 'servings_per_reagent': 3}}
    for item in list(PREPARABLE) + list(UNPREPARED):
        out[DATA / f'{MOD}/reagent_profiles/{item}.json'] = reagent_profile(item)
    for name in BUILTIN_FAMILIES + list(CUSTOM_FAMILIES):
        out[DATA / f'{MOD}/reaction_families/{name}.json'] = reaction_family_def(name)
    for name in BREW:
        out[DATA / f'{MOD}/brew_profiles/{name}.json'] = brew_profile(name)
    for item in PREPARABLE:
        out[DATA / f'{MOD}/workshop_profiles/preparation/{item}.json'] = preparation_workshop(item)
    for name in BREW:
        out[DATA / f'{MOD}/workshop_profiles/brewing/{name}.json'] = brewing_workshop(name)
    out[DATA / f'{MOD}/workshop_profiles/distillation/vanilla_potions.json'] = distillation_workshop('distillation/vanilla_potions')
    for name in PRESENTATION:
        out[ASSETS / f'{MOD}/presentation/brewing/{name}.json'] = presentation_profile(name)
    out[ASSETS / f'{MOD}/presentation/reagents.json'] = reagent_presentation()
    for name, recipe in ALEMBIC.items():
        out[DATA / f'recipes/{name}.json'] = recipe
    for name, recipe in CRAFTING.items():
        out[DATA / f'recipes/{name}.json'] = recipe
    for name, recipe in INTEGRATION_RECIPES.items():
        out[DATA / f'recipes/{name}.json'] = recipe
    compat = compat_files()
    out.update(compat)
    out[RES / 'immersive_brewing-compat.json'] = compat_ownership_manifest(compat)
    for name, adv in ADVANCEMENTS.items():
        out[DATA / f'advancements/{name}.json'] = adv
    for path, values in TAGS.items():
        out[DATA / f'tags/{path}.json'] = {'replace': False, 'values': values}
    for path, values in VANILLA_TAGS.items():
        out[RES / f'data/minecraft/tags/{path}.json'] = {'replace': False, 'values': values}
    for block in STATIONS:
        out[DATA / f'loot_tables/blocks/{block}.json'] = loot(block)
        out[ASSETS / f'blockstates/{block}.json'] = blockstate(block)
    # Additional model dependency keeps presentation-only materials and cutout effect masks in the block atlas.
    presentation = [
        'apparatus_common', 'station_kettle', 'station_alembic', 'station_mortar', 'station_rack',
        'ember_bed', 'brew_still', 'brew_flow', 'fx_shadow',
        'apparatus_ceramic', 'apparatus_paper', 'apparatus_neutral', 'apparatus_steel', 'apparatus_wood',
        'mortar_stone', 'mortar_pestle', 'alembic_glass',
    ] + ['fx_' + n for n in ('bubble', 'ripple', 'foam', 'flame', 'shard', 'flake', 'spark')]
    out[ASSETS / 'models/block/presentation_assets.json'] = {
        'textures': {name: f'{MOD}:block/{name}' for name in presentation},
        'elements': [part([0, 0, 0], [16, 16, 0], {'north': '#' + name}) for name in presentation]}
    # Station block models (brewers_kettle, brewers_kettle_lit, apothecary_mortar, apothecary_mortar_item,
    # alembic, alembic_glass, apothecary_rack) are authored directly in src/main/resources/assets/immersive_brewing/models/block/.
    out[ASSETS / 'models/item/apothecary_rack.json'] = {'parent': f'{MOD}:block/apothecary_rack'}
    rack_loot = loot('apothecary_rack')
    rack_loot['pools'][0]['entries'][0].pop('functions', None)
    out[DATA / 'loot_tables/blocks/apothecary_rack.json'] = rack_loot
    out[ASSETS / 'blockstates/apothecary_rack.json'] = {'variants': {f'facing={facing}': {'model': f'{MOD}:block/apothecary_rack', **({'y': angle} if angle else {})} for facing, angle in [('north', 0), ('east', 90), ('south', 180), ('west', 270)]}}
    for name, model in ITEM_MODELS.items():
        out[ASSETS / f'models/item/{name}.json'] = model
    return out


def _extract_required_mods(conditions):
    mods = []
    for cond in conditions or []:
        if not isinstance(cond, dict):
            continue
        ctype = cond.get('type')
        if ctype == 'forge:mod_loaded' and isinstance(cond.get('modid'), str):
            mid = cond['modid'].strip().lower()
            if mid and mid not in mods:
                mods.append(mid)
        elif ctype in ('forge:and', 'forge:or'):
            for sub in _extract_required_mods(cond.get('values', [])):
                if sub not in mods:
                    mods.append(sub)
    return mods


def compat_ownership_manifest(compat):
    entries = {
        'recipes': {},
        'reagent_profiles': {},
        'effect_policies': {},
        'brew_profiles': {},
        'workshop_profiles': {},
        'reaction_families': {},
    }
    known_mods = list(COMPAT.keys()) + list(EXTENDED_COMPAT.keys())
    # Ensure every mod that appears in EXTENDED_REAGENTS/EXTENDED_EFFECTS/EXTENDED_EXTRA_PLANS is listed once.
    extra_known = [
        'apotheosis', 'alexsmobs', 'alexscaves', 'irons_spellbooks',
        'brewing_notes', 'floral_tonics_and_tinctures',
        'ars_nouveau',
        'autumnity', 'upgrade_aquatic', 'atmospheric', 'buzzier_bees', 'caverns_and_chasms',
        'the_bumblezone', 'netherdepthsupgrade', 'l2complements', 'mythicupgrades',
        'undergarden', 'eidolon', 'forbidden_arcanus', 'malum',
        'sizeshiftingpotions', 'cyclic', 'enigmaticlegacy', 'davespotioneering',
        'miners_delight', 'deeperdarker', 'illagerinvasion', 'rottencreatures',
        'mowziesmobs', 'parcool', 'iceandfire', 'gulliver', 'shulespotions',
    ]
    ordered_known = []
    for m in ['apothecary', 'morepotions', 'potionsmaster', 'rpg_potions'] + extra_known + known_mods:
        if m not in ordered_known:
            ordered_known.append(m)

    all_compat = {}
    for path in sorted(DATA.rglob('*.json')):
        rel = path.relative_to(DATA).as_posix()
        if '/compat/' in f'/{rel}':
            raw = path.read_bytes()
            all_compat[path] = (json.loads(raw.decode('utf-8')), raw)
    for path, obj in compat.items():
        all_compat[path] = (obj, render(obj).encode('utf-8'))

    for path in sorted(all_compat.keys()):
        obj, raw_bytes = all_compat[path]
        rel = path.relative_to(DATA).as_posix()
        if rel.startswith('recipes/'):
            kind = 'recipes'
            res_path = rel[len('recipes/'):-len('.json')]
        elif rel.startswith(f'{MOD}/reagent_profiles/'):
            kind = 'reagent_profiles'
            res_path = rel[len(f'{MOD}/reagent_profiles/'):-len('.json')]
        elif rel.startswith(f'{MOD}/effect_policies/'):
            kind = 'effect_policies'
            res_path = rel[len(f'{MOD}/effect_policies/'):-len('.json')]
        elif rel.startswith(f'{MOD}/brew_profiles/'):
            kind = 'brew_profiles'
            res_path = rel[len(f'{MOD}/brew_profiles/'):-len('.json')]
        elif rel.startswith(f'{MOD}/workshop_profiles/'):
            kind = 'workshop_profiles'
            res_path = rel[len(f'{MOD}/workshop_profiles/'):-len('.json')]
        elif rel.startswith(f'{MOD}/reaction_families/'):
            kind = 'reaction_families'
            res_path = rel[len(f'{MOD}/reaction_families/'):-len('.json')]
        else:
            raise AssertionError(f'Unexpected compat path: {rel}')
        assert res_path.startswith('compat/'), res_path
        rest = res_path[len('compat/'):]
        owner = rest.split('/', 1)[0]
        required = _extract_required_mods(obj.get('conditions', []))
        if not required:
            required = [owner]
        elif owner not in required:
            required = [owner] + required
        sha = hashlib.sha256(raw_bytes).hexdigest()
        rec = {'owner': owner, 'required_mods': required, 'sha256': sha}
        if kind == 'recipes':
            rec['recipe_type'] = obj['type']
        entries[kind][f'{MOD}:{res_path}'] = rec
    return {
        'schema_version': 1,
        'known_mods': ordered_known,
        'entries': entries,
    }


def render(obj):
    return json.dumps(obj, indent=2) + '\n'


def main():
    parser = argparse.ArgumentParser()
    group = parser.add_mutually_exclusive_group()
    group.add_argument('--write', action='store_true')
    group.add_argument('--check', action='store_true')
    args = parser.parse_args()
    generated = files()
    differing = []
    for path, obj in generated.items():
        text = render(obj)
        if args.write:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text)
        elif not path.exists() or path.read_text() != text:
            differing.append(path.relative_to(ROOT))
    if args.write:
        print(f'wrote {len(generated)} files')
        return 0
    for p in differing:
        print(f'differs {p}')
    print(f'{len(generated) - len(differing)}/{len(generated)} generated files up to date')
    return 1 if differing else 0


if __name__ == '__main__':
    sys.exit(main())
