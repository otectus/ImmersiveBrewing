#!/usr/bin/env python3
"""Encodes the sounds defined in art/brewing_audio.py to OGG Vorbis (needs numpy, and ffmpeg with libvorbis to encode), and writes
sounds.json with a subtitle for every event.

  python3 tools/generate_sounds.py            # --check (default): sounds.json, the shipped files and their sources
  python3 tools/generate_sounds.py --write    # encode every sound, write sounds.json and the lock
  python3 tools/generate_sounds.py --lock     # keep the shipped files and record them (each must decode as its own source)

Vorbis encoding is bit-exact on one ffmpeg/libvorbis build (fixed quality, no metadata), not between builds: an ffmpeg upgrade or
another machine encodes the same samples to other bytes, so a check that re-encodes fails there for no change at all (it failed in
every CI run). --check therefore never encodes. art/brewing_audio.lock.json records, per sound, the SHA-256 of the shipped file and
what it was encoded from: the hash of its 16-bit PCM and a fingerprint (per block of BLOCK samples, the RMS and the spectral
centroid, of the samples before quantization). --check needs only numpy: every shipped file must be the recorded one, and every
source must still synthesize what was encoded, bit for bit or within the fingerprint's tolerances, which floating-point rounding on
another CPU or numpy version stays far inside (about 1e-12 of a value) and any real change to a sound (a level, a pitch, a seed, a
length) goes far beyond. With ffmpeg it also decodes each shipped file and requires it to correlate with its own source: a file
swapped for another sound, or a lock written for the wrong files, fails.
"""
import argparse
import hashlib
import json
import shutil
import subprocess
import sys
import tempfile
import wave
from pathlib import Path

import numpy as np

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / 'art'))
import brewing_audio  # noqa: E402

ASSETS = ROOT / 'src/main/resources/assets/immersive_brewing'
SOUNDS = ASSETS / 'sounds'
LOCK = ROOT / 'art/brewing_audio.lock.json'

BLOCK = 2048
# Fingerprint tolerances: absolute and relative on a block's RMS (samples in [-1, 1]), absolute and relative on its centroid in Hz.
RMS_ABS, RMS_REL = 1e-7, 1e-6
CENTROID_ABS, CENTROID_REL = 1e-3, 1e-6
# A block quieter than this has no meaningful centroid (its spectrum is the edge of a fade), so only its RMS is compared.
CENTROID_MIN_RMS = 1e-4
# A shipped file decoded against its source (measured on the 1.3.2 files: every match at least 0.84, every other pair at most 0.21;
# noise-like sounds score lowest, as Vorbis codes noise by its spectrum, not its waveform).
MATCH_CORRELATION = 0.5
# What an encoder adds or trims at the ends of a file (measured: from 996 samples more to 128 fewer).
LENGTH_SLACK = BLOCK


def quantize(samples):
    return (np.clip(samples, -1, 1) * 32767).astype('<i2')


def encode(samples):
    pcm = quantize(samples).tobytes()
    with tempfile.TemporaryDirectory() as tmp:
        wav = Path(tmp) / 'in.wav'
        ogg = Path(tmp) / 'out.ogg'
        with wave.open(str(wav), 'wb') as w:
            w.setnchannels(1)
            w.setsampwidth(2)
            w.setframerate(brewing_audio.RATE)
            w.writeframes(pcm)
        subprocess.run(['ffmpeg', '-hide_banner', '-loglevel', 'error', '-y', '-i', str(wav), '-c:a', 'libvorbis', '-q:a', '4',
                        '-map_metadata', '-1', '-fflags', '+bitexact', '-flags:a', '+bitexact', str(ogg)], check=True)
        return ogg.read_bytes()


def decode(path):
    """A shipped file as mono samples in [-1, 1] at the palette's rate."""
    raw = subprocess.run(['ffmpeg', '-hide_banner', '-loglevel', 'error', '-i', str(path), '-f', 's16le', '-acodec', 'pcm_s16le',
                          '-ac', '1', '-ar', str(brewing_audio.RATE), '-'], check=True, capture_output=True).stdout
    return np.frombuffer(raw, '<i2').astype(np.float64) / 32767


def fingerprint(samples):
    """Per block of BLOCK samples: [RMS, spectral centroid in Hz] of the samples before quantization."""
    x = np.clip(np.asarray(samples, dtype=np.float64), -1, 1)
    window = np.hanning(BLOCK)
    freqs = np.fft.rfftfreq(BLOCK, 1 / brewing_audio.RATE)
    out = []
    for start in range(0, len(x), BLOCK):
        block = x[start:start + BLOCK]
        padded = np.zeros(BLOCK)
        padded[:len(block)] = block
        magnitude = np.abs(np.fft.rfft(padded * window))
        total = float(magnitude.sum())
        out.append([float(np.sqrt(np.mean(block ** 2))), float((freqs * magnitude).sum() / total) if total > 0 else 0.0])
    return out


def fingerprint_differences(recorded, current):
    """Where two fingerprints differ beyond the tolerances: an empty list when they agree."""
    if len(recorded) != len(current):
        return [f'{len(current)} blocks, recorded {len(recorded)}']
    found = []
    for i, ((rms0, c0), (rms1, c1)) in enumerate(zip(recorded, current)):
        if abs(rms1 - rms0) > RMS_ABS + RMS_REL * abs(rms0):
            found.append(f'block {i}: RMS {rms1:.9g}, recorded {rms0:.9g}')
        elif min(rms0, rms1) >= CENTROID_MIN_RMS and abs(c1 - c0) > CENTROID_ABS + CENTROID_REL * abs(c0):
            found.append(f'block {i}: centroid {c1:.6f} Hz, recorded {c0:.6f} Hz')
    return found


def correlation(source, decoded):
    """The normalized correlation of a source and a decoded file over their common length (both from their start)."""
    n = min(len(source), len(decoded))
    a, b = source[:n], decoded[:n]
    norm = float(np.sqrt(np.dot(a, a) * np.dot(b, b)))
    return float(np.dot(a, b) / norm) if norm > 0 else 0.0


def binding_problems(name, samples, path):
    """Whether the shipped file at path decodes as this sound's source (needs ffmpeg)."""
    source = quantize(samples).astype(np.float64) / 32767
    decoded = decode(path)
    found = []
    if abs(len(decoded) - len(source)) > LENGTH_SLACK:
        found.append(f'{name}: the shipped file decodes to {len(decoded)} samples, its source has {len(source)}')
    score = correlation(source, decoded)
    if score < MATCH_CORRELATION:
        found.append(f'{name}: the shipped file does not decode as its source (correlation {score:.3f}, at least {MATCH_CORRELATION})')
    return found


def entry(samples, data):
    return {'samples': len(samples), 'pcmSha256': hashlib.sha256(quantize(samples).tobytes()).hexdigest(),
            'oggSha256': hashlib.sha256(data).hexdigest(), 'fingerprint': fingerprint(samples)}


def write_lock(entries, encoded_with):
    LOCK.write_text(json.dumps({'note': 'Written by tools/generate_sounds.py --write or --lock; never edit by hand.',
                                'encodedWith': encoded_with, 'block': BLOCK, 'sounds': entries}, indent=1) + '\n')


def sounds_json():
    out = {}
    for name in sorted(brewing_audio.SOUNDS):
        event = name.replace('/', '.')
        names = [name] + [f'{name}_{i}' for i in range(2, 2 + len(brewing_audio.VARIANTS.get(name, [])))]
        out[event] = {'subtitle': f'subtitles.immersive_brewing.{event}', 'sounds': [{'name': f'immersive_brewing:{variant}'} for variant in names]}
    return json.dumps(out, indent=2) + '\n'


def ffmpeg_version():
    run = subprocess.run(['ffmpeg', '-version'], capture_output=True, text=True, check=True)
    return run.stdout.splitlines()[0]


def check(sounds, lock, sound_dir=SOUNDS, manifest=ASSETS / 'sounds.json', decoder=None):
    """Every problem with the shipped sounds against their sources and the lock, and counts for the summary line."""
    problems = []
    counts = {'files': 0, 'exact': 0, 'rounding': 0, 'decoded': 0}
    recorded = lock.get('sounds', {})
    if lock.get('block') != BLOCK:
        problems.append(f'the lock was written with blocks of {lock.get("block")} samples, this check uses {BLOCK}: run --lock')
        return problems, counts
    for name in sorted(set(recorded) - set(sounds)):
        problems.append(f'{name}: in the lock, but no longer defined in art/brewing_audio.py: run --write')
    for name, samples in sorted(sounds.items()):
        path = sound_dir / f'{name}.ogg'
        known = recorded.get(name)
        if known is None:
            problems.append(f'{name}: not in the lock: run --write')
            continue
        if not path.exists():
            problems.append(f'{name}: {path.name} is missing: run --write')
            continue
        if hashlib.sha256(path.read_bytes()).hexdigest() != known['oggSha256']:
            problems.append(f'{name}: the shipped file is not the recorded one: run --write (or --lock, for files encoded elsewhere)')
        else:
            counts['files'] += 1
        if len(samples) != known['samples']:
            problems.append(f'{name}: the source has {len(samples)} samples, {known["samples"]} were encoded: run --write')
        elif hashlib.sha256(quantize(samples).tobytes()).hexdigest() == known['pcmSha256']:
            counts['exact'] += 1
        else:
            differences = fingerprint_differences(known['fingerprint'], fingerprint(samples))
            if differences:
                problems.append(f'{name}: the source no longer synthesizes what was encoded ({"; ".join(differences[:3])}): run --write')
            else:
                counts['rounding'] += 1
        if decoder is not None and path.exists():
            found = decoder(name, samples, path)
            problems += found
            counts['decoded'] += not found
    if not manifest.exists() or manifest.read_text() != sounds_json():
        problems.append('sounds.json differs: run --write')
    return problems, counts


def main():
    parser = argparse.ArgumentParser()
    group = parser.add_mutually_exclusive_group()
    group.add_argument('--write', action='store_true')
    group.add_argument('--lock', action='store_true')
    group.add_argument('--check', action='store_true')
    args = parser.parse_args()
    sounds = brewing_audio.sounds()
    if args.write:
        entries = {}
        for name, samples in sorted(sounds.items()):
            data = encode(samples)
            path = SOUNDS / f'{name}.ogg'
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
            entries[name] = entry(samples, data)
        (ASSETS / 'sounds.json').write_text(sounds_json())
        write_lock(entries, ffmpeg_version())
        print(f'wrote {len(sounds)} sounds, sounds.json and {LOCK.relative_to(ROOT)}')
        return 0
    if args.lock:
        entries, problems = {}, []
        for name, samples in sorted(sounds.items()):
            path = SOUNDS / f'{name}.ogg'
            if not path.exists():
                problems.append(f'{name}: {path.name} is missing')
                continue
            problems += binding_problems(name, samples, path)
            entries[name] = entry(samples, path.read_bytes())
        if problems:
            for p in problems:
                print(f'problem: {p}')
            print('nothing recorded: every shipped file must decode as its own source')
            return 1
        write_lock(entries, 'kept: the shipped files, each checked to decode as its own source (' + ffmpeg_version() + ')')
        print(f'recorded {len(entries)} shipped sounds in {LOCK.relative_to(ROOT)}')
        return 0
    lock = json.loads(LOCK.read_text()) if LOCK.exists() else {}
    if not lock:
        print(f'{LOCK.relative_to(ROOT)} is missing: run --write (or --lock)')
        return 1
    decoder = binding_problems if shutil.which('ffmpeg') else None
    problems, counts = check(sounds, lock, decoder=decoder)
    for p in problems:
        print(f'differs {p}')
    total = len(sounds)
    print(f'{counts["files"]}/{total} shipped sound files are the recorded ones; sources: {counts["exact"]} bit-identical, '
          f'{counts["rounding"]} within floating-point rounding, of {total}; '
          + (f'{counts["decoded"]}/{total} decode as their own source' if decoder else 'decoding not checked (no ffmpeg)')
          + '; sounds.json ' + ('differs' if any(p.startswith('sounds.json') for p in problems) else 'up to date'))
    return 1 if problems else 0


if __name__ == '__main__':
    sys.exit(main())
