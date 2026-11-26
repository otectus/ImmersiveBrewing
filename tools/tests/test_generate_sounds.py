"""Tests for tools/generate_sounds.py --check (1.3.2): it must not depend on the encoder, must ignore floating-point rounding, and must
catch every real change to a sound or a shipped file. Until 1.3.2 it re-encoded every sound and compared bytes, which fails on any
other ffmpeg/libvorbis build (it failed in every CI run). Run: python3 -m unittest discover -s tools/tests -v
"""
import shutil
import sys
import tempfile
import unittest
from pathlib import Path

try:
    import numpy as np
except ImportError:  # the sound tools need numpy; without it there is nothing to test here
    np = None

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))


@unittest.skipIf(np is None, 'numpy is not installed')
class SoundCheckTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        import generate_sounds
        cls.gs = generate_sounds
        rate = generate_sounds.brewing_audio.RATE
        t = np.arange(int(rate * 0.25)) / rate
        rng = np.random.default_rng(1)
        cls.tone = 0.6 * np.sin(2 * np.pi * 500 * t) * np.exp(-t * 6)
        cls.noise = 0.3 * rng.normal(0, 1, len(t)) * np.exp(-t * 9)
        cls.tmp = tempfile.TemporaryDirectory()
        cls.dir = Path(cls.tmp.name)

    @classmethod
    def tearDownClass(cls):
        cls.tmp.cleanup()

    def shipped(self, sounds):
        """A sound folder, a lock and a sounds.json for these sounds, as --write would leave them (stand-in file contents)."""
        folder = Path(tempfile.mkdtemp(dir=self.dir))
        entries = {}
        for name, samples in sounds.items():
            data = f'stand-in for {name}'.encode()
            (folder / f'{name}.ogg').parent.mkdir(parents=True, exist_ok=True)
            (folder / f'{name}.ogg').write_bytes(data)
            entries[name] = self.gs.entry(samples, data)
        manifest = folder / 'sounds.json'
        manifest.write_text(self.gs.sounds_json())
        return folder, {'block': self.gs.BLOCK, 'sounds': entries}, manifest

    def problems(self, recorded, current, edit=None):
        folder, lock, manifest = self.shipped(recorded)
        if edit:
            edit(folder)
        return self.gs.check(current, lock, sound_dir=folder, manifest=manifest)[0]

    def test_unchanged_sounds_pass(self):
        sounds = {'test/tone': self.tone, 'test/noise': self.noise}
        self.assertEqual([], self.problems(sounds, sounds))

    def test_floating_point_rounding_passes(self):
        """What another CPU or numpy can change: the last bits of a value, not the sound."""
        nudged = {'test/tone': self.tone * (1 + 1e-12), 'test/noise': self.noise + 1e-15}
        self.assertEqual([], self.problems({'test/tone': self.tone, 'test/noise': self.noise}, nudged))

    def test_the_fingerprint_ignores_rounding_and_sees_a_change(self):
        """The comparison used when the 16-bit PCM is not bit-identical (on another platform), on its own."""
        for name, x in (('tone', self.tone), ('noise', self.noise)):
            with self.subTest(name):
                recorded = self.gs.fingerprint(x)
                self.assertEqual([], self.gs.fingerprint_differences(recorded, self.gs.fingerprint(x * (1 + 3e-12) + 1e-14)))
                self.assertNotEqual([], self.gs.fingerprint_differences(recorded, self.gs.fingerprint(x * 0.999)))

    def test_a_changed_level_pitch_seed_or_length_is_caught(self):
        rate = self.gs.brewing_audio.RATE
        t = np.arange(len(self.tone)) / rate
        changes = {
            'level, half a percent': self.tone * 0.995,
            'pitch, one hertz': 0.6 * np.sin(2 * np.pi * 501 * t) * np.exp(-t * 6),
            'seed': 0.3 * np.random.default_rng(2).normal(0, 1, len(t)) * np.exp(-t * 9),
            'length': self.tone[:-100],
        }
        for what, changed in changes.items():
            with self.subTest(what):
                found = self.problems({'test/tone': self.tone}, {'test/tone': changed})
                self.assertEqual(1, len(found), found)
                self.assertIn('run --write', found[0])

    def test_a_shipped_file_that_is_not_the_recorded_one_is_caught(self):
        def swap(folder):
            (folder / 'test/tone.ogg').write_bytes(b'another file')
        found = self.problems({'test/tone': self.tone}, {'test/tone': self.tone}, swap)
        self.assertEqual(1, len(found), found)
        self.assertIn('not the recorded one', found[0])

    def test_a_missing_file_a_missing_entry_and_sounds_json_are_caught(self):
        found = self.problems({'test/tone': self.tone}, {'test/tone': self.tone, 'test/new': self.noise},
                              lambda folder: (folder / 'sounds.json').write_text('{}'))
        self.assertTrue(any('test/new: not in the lock' in p for p in found), found)
        self.assertTrue(any(p.startswith('sounds.json differs') for p in found), found)
        found = self.problems({'test/tone': self.tone}, {'test/tone': self.tone},
                              lambda folder: (folder / 'test/tone.ogg').unlink())
        self.assertTrue(any('is missing' in p for p in found), found)

    @unittest.skipIf(shutil.which('ffmpeg') is None, 'ffmpeg is not installed')
    def test_a_file_decodes_as_its_own_source_and_not_as_another(self):
        folder = Path(tempfile.mkdtemp(dir=self.dir))
        for name, samples in (('tone', self.tone), ('noise', self.noise)):
            (folder / f'{name}.ogg').write_bytes(self.gs.encode(samples))
        self.assertEqual([], self.gs.binding_problems('tone', self.tone, folder / 'tone.ogg'))
        self.assertEqual([], self.gs.binding_problems('noise', self.noise, folder / 'noise.ogg'))
        swapped = self.gs.binding_problems('tone', self.tone, folder / 'noise.ogg')
        self.assertTrue(any('does not decode as its source' in p for p in swapped), swapped)


if __name__ == '__main__':
    unittest.main()
