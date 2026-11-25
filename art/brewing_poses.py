"""The brewer's body clips for playerAnimator (assets/immersive_brewing/player_animation/<clip>.json).

Upper-body work sized to the stations: a lean over the bowl or vessel, the working hand at the tool's grip and the other
steadying the apparatus, short reaches to controls. Legs are never keyed (walking, stance and every other movement stay with
the game), the head only follows the work lightly, and no clip moves the player.

Every clip has a `_reduced` twin (calmer: departures halved, the stance drawn towards rest) for the bodyAnimation REDUCED
option and reduced motion. Clip ids are the contract with client/presentation/anim/BrewerClip.java.

Angles are degrees in playerAnimator's terms (pitch: negative raises the arm forward; yaw: positive turns it outward for the
right arm). Body part names are playerAnimator's: head, torso, rightArm, leftArm.
"""

PARTS = ('head', 'torso', 'rightArm', 'leftArm')

MORTAR = {'torso': (18, 0, 0), 'head': (24, 0, 0), 'rightArm': (-58, -10, 4), 'leftArm': (-46, 18, -6)}
KETTLE = {'torso': (10, 0, 0), 'head': (20, 0, 0), 'rightArm': (-50, -14, 4), 'leftArm': (-26, 10, -4)}
ALEMBIC = {'torso': (6, 0, 0), 'head': (12, 0, 0), 'rightArm': (-40, -10, 2), 'leftArm': (-22, 10, -2)}
RACK = {'torso': (4, 0, 0), 'head': (8, 0, 0), 'rightArm': (-30, -8, 2), 'leftArm': (-14, 6, -2)}


def merge(base, **parts):
    out = dict(base)
    out.update(parts)
    return out


CLIPS = {
    # --- the Apothecary's Mortar
    'mortar_ready': (24, True, {0: MORTAR, 12: merge(MORTAR, head=(25, 0, 0)), 24: MORTAR}),
    'mortar_grind': (20, True, {
        0: merge(MORTAR, rightArm=(-60, -16, 4), torso=(18, -3, 0)),
        5: merge(MORTAR, rightArm=(-64, -8, 6), torso=(19, 0, 0)),
        10: merge(MORTAR, rightArm=(-60, -2, 4), torso=(18, 3, 0)),
        15: merge(MORTAR, rightArm=(-56, -8, 2), torso=(17, 0, 0)),
        20: merge(MORTAR, rightArm=(-60, -16, 4), torso=(18, -3, 0))}),
    'mortar_press': (10, False, {0: MORTAR, 3: merge(MORTAR, rightArm=(-48, -10, 4), torso=(22, 0, 0), head=(27, 0, 0)),
                                 10: MORTAR}),
    'mortar_scrape': (16, True, {
        0: merge(MORTAR, rightArm=(-52, -24, 2), torso=(16, -4, 0)),
        8: merge(MORTAR, rightArm=(-60, 2, 2), torso=(17, 4, 0)),
        16: merge(MORTAR, rightArm=(-52, -24, 2), torso=(16, -4, 0))}),
    'mortar_collect': (16, False, {0: MORTAR, 6: merge(MORTAR, rightArm=(-44, -30, 0), torso=(14, -8, 0)),
                                   12: merge(MORTAR, rightArm=(-38, -34, 0), torso=(12, -10, 0)), 16: MORTAR}),
    # --- the Brewer's Kettle
    'kettle_ready': (24, True, {0: KETTLE, 12: merge(KETTLE, head=(21, 0, 0)), 24: KETTLE}),
    'kettle_stir': (24, True, {
        0: merge(KETTLE, rightArm=(-54, -22, 4), torso=(10, -4, 0)),
        6: merge(KETTLE, rightArm=(-60, -10, 6), torso=(11, 0, 0)),
        12: merge(KETTLE, rightArm=(-54, 0, 4), torso=(10, 4, 0)),
        18: merge(KETTLE, rightArm=(-48, -10, 2), torso=(9, 0, 0)),
        24: merge(KETTLE, rightArm=(-54, -22, 4), torso=(10, -4, 0))}),
    'kettle_stir_deep': (28, True, {
        0: merge(KETTLE, rightArm=(-34, -20, 4), leftArm=(-34, 12, -4), torso=(20, -4, 0), head=(26, 0, 0)),
        7: merge(KETTLE, rightArm=(-40, -8, 6), leftArm=(-36, 12, -4), torso=(22, 0, 0), head=(27, 0, 0)),
        14: merge(KETTLE, rightArm=(-34, 2, 4), leftArm=(-34, 12, -4), torso=(20, 4, 0), head=(26, 0, 0)),
        21: merge(KETTLE, rightArm=(-28, -8, 2), leftArm=(-32, 12, -4), torso=(19, 0, 0), head=(26, 0, 0)),
        28: merge(KETTLE, rightArm=(-34, -20, 4), leftArm=(-34, 12, -4), torso=(20, -4, 0), head=(26, 0, 0))}),
    'burner_turn': (14, False, {0: KETTLE, 5: merge(KETTLE, rightArm=(-36, -36, 0), torso=(14, -12, 0), head=(26, -14, 0)),
                                9: merge(KETTLE, rightArm=(-36, -36, 24), torso=(14, -12, 0), head=(26, -14, 0)), 14: KETTLE}),
    'carry_hold': (20, True, {0: merge(KETTLE, rightArm=(-62, -10, 0), leftArm=(-30, 10, -4)),
                              10: merge(KETTLE, rightArm=(-63, -10, 0), leftArm=(-30, 10, -4)),
                              20: merge(KETTLE, rightArm=(-62, -10, 0), leftArm=(-30, 10, -4))}),
    'pour_bottle': (18, False, {0: merge(KETTLE, rightArm=(-62, -10, 0)), 5: merge(KETTLE, rightArm=(-72, -6, 0)),
                                9: merge(KETTLE, rightArm=(-72, -6, 52), head=(24, 0, 0)), 14: merge(KETTLE, rightArm=(-72, -6, 52)),
                                18: KETTLE}),
    'dose_tip': (14, False, {0: merge(KETTLE, rightArm=(-60, -14, 0)), 4: merge(KETTLE, rightArm=(-68, -8, 0)),
                             8: merge(KETTLE, rightArm=(-68, -8, 60)), 14: KETTLE}),
    'fill_take': (16, False, {0: KETTLE, 6: merge(KETTLE, rightArm=(-34, -4, 0), leftArm=(-20, 10, -4), torso=(18, 0, 0), head=(30, 0, 0)),
                              12: merge(KETTLE, rightArm=(-50, -8, 0), torso=(12, 0, 0)), 16: KETTLE}),
    'paddle_take': (12, False, {0: KETTLE, 5: merge(KETTLE, rightArm=(-80, -24, 0), torso=(8, -6, 0)), 12: KETTLE}),
    # --- the Alembic
    'alembic_ready': (24, True, {0: ALEMBIC, 12: merge(ALEMBIC, head=(13, 0, 0)), 24: ALEMBIC}),
    'alembic_clamp': (16, False, {0: ALEMBIC, 5: merge(ALEMBIC, rightArm=(-104, 18, 0), torso=(2, 10, 0), head=(-6, 12, 0)),
                                  10: merge(ALEMBIC, rightArm=(-84, 18, -18), torso=(2, 10, 0), head=(-6, 12, 0)), 16: ALEMBIC}),
    'alembic_fitting': (14, False, {0: ALEMBIC, 5: merge(ALEMBIC, rightArm=(-100, -2, 0), head=(-4, 0, 0)),
                                    9: merge(ALEMBIC, rightArm=(-100, -2, 30), head=(-4, 0, 0)), 14: ALEMBIC}),
    'alembic_valve': (18, False, {0: ALEMBIC, 5: merge(ALEMBIC, rightArm=(-70, -34, 0), torso=(4, -14, 0)),
                                  9: merge(ALEMBIC, rightArm=(-70, -34, 30), torso=(4, -14, 0)),
                                  13: merge(ALEMBIC, rightArm=(-70, -34, -10), torso=(4, -14, 0)), 18: ALEMBIC}),
    'alembic_diverter': (14, False, {0: ALEMBIC, 5: merge(ALEMBIC, rightArm=(-52, -24, 0), torso=(10, -10, 0), head=(18, -10, 0)),
                                     9: merge(ALEMBIC, rightArm=(-52, -4, 0), torso=(10, -10, 0), head=(18, -10, 0)), 14: ALEMBIC}),
    'alembic_burner': (14, False, {0: ALEMBIC, 5: merge(ALEMBIC, rightArm=(-24, -4, 0), torso=(22, 0, 0), head=(30, 0, 0)),
                                   9: merge(ALEMBIC, rightArm=(-24, -4, 26), torso=(22, 0, 0), head=(30, 0, 0)), 14: ALEMBIC}),
    'alembic_charge': (18, False, {0: ALEMBIC, 6: merge(ALEMBIC, rightArm=(-110, -8, 0), leftArm=(-96, 12, 0), head=(-8, 0, 0)),
                                   12: merge(ALEMBIC, rightArm=(-110, -8, 40), leftArm=(-96, 12, 0), head=(-8, 0, 0)), 18: ALEMBIC}),
    # --- the Apothecary Rack and the carrier
    'rack_place': (12, False, {0: RACK, 5: merge(RACK, rightArm=(-70, -4, 0), torso=(8, 0, 0)), 12: RACK}),
    'rack_collect': (12, False, {0: RACK, 5: merge(RACK, rightArm=(-72, -6, 0), torso=(8, 0, 0)),
                                 12: merge(RACK, rightArm=(-26, -10, 0))}),
    'rack_group': (20, False, {0: RACK, 5: merge(RACK, rightArm=(-70, -24, 0), torso=(8, -6, 0)),
                               10: merge(RACK, rightArm=(-70, 0, 0), torso=(8, 0, 0)),
                               15: merge(RACK, rightArm=(-70, 20, 0), torso=(8, 6, 0)), 20: RACK}),
    'rack_pack': (18, False, {0: RACK, 6: merge(RACK, rightArm=(-62, -6, 0), leftArm=(-54, 8, 0), torso=(12, 0, 0)),
                              12: merge(RACK, rightArm=(-40, -6, 0), leftArm=(-40, 8, 0), torso=(6, 0, 0)), 18: RACK}),
    # --- every station
    'seal_close': (16, False, {0: KETTLE, 6: merge(KETTLE, rightArm=(-70, -6, 0), leftArm=(-70, 6, 0), torso=(14, 0, 0)),
                               11: merge(KETTLE, rightArm=(-56, -6, 0), leftArm=(-56, 6, 0), torso=(16, 0, 0)), 16: KETTLE}),
    'unseal_open': (16, False, {0: KETTLE, 6: merge(KETTLE, rightArm=(-56, -6, 0), leftArm=(-56, 6, 0), torso=(16, 0, 0)),
                                11: merge(KETTLE, rightArm=(-76, -6, 0), leftArm=(-76, 6, 0), torso=(10, 0, 0)), 16: KETTLE}),
    'station_place': (12, False, {0: KETTLE, 5: merge(KETTLE, rightArm=(-62, -4, 0), torso=(14, 0, 0)), 12: KETTLE}),
}


def reduced(frames):
    """Halve each pose's departure from the first frame's pose, and soften the first frame towards a calm stand."""
    first = frames[min(frames)]
    out = {}
    for tick, pose in frames.items():
        calm = {}
        for part in PARTS:
            a = pose.get(part, (0, 0, 0))
            b = first.get(part, (0, 0, 0))
            calm[part] = tuple(round(b[i] * 0.8 + (a[i] - b[i]) * 0.5, 2) for i in range(3))
        out[tick] = calm
    return out


def emote(name, length, loop, frames):
    moves = []
    for tick in sorted(frames):
        for part in PARTS:
            if part not in frames[tick]:
                continue
            pitch, yaw, roll = frames[tick][part]
            moves.append({'tick': tick, 'easing': 'linear' if tick == 0 else 'easeInOutSine',
                          part: {'pitch': pitch, 'yaw': yaw, 'roll': roll}})
    return {
        'version': 3,
        'name': name,
        'description': 'Immersive Brewing: ' + name.replace('_', ' '),
        'author': 'Immersive Brewing',
        'contact': 0,
        'emote': {
            'beginTick': 0,
            'endTick': length,
            'stopTick': length if loop else length + 4,
            'isLoop': loop,
            'returnTick': 0,
            'degrees': True,
            'easeBeforeKeyframe': True,
            'moves': moves,
        },
    }


def all_clips():
    out = {}
    for name, (length, loop, frames) in CLIPS.items():
        out[name] = emote(name, length, loop, frames)
        out[name + '_reduced'] = emote(name + '_reduced', length, loop, reduced(frames))
    return out


def lengths():
    """name -> (length in ticks, loop): the Java enum's contract."""
    return {name: (length, loop) for name, (length, loop, _) in CLIPS.items()}
