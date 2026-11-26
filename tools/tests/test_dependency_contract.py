"""Regression and mutation tests for tools/dependency_contract.py (docs/RELEASING.md).

The support tables below are independent of gradle.properties on purpose: ranges are read from packaged metadata (the
published 1.3.0 extract under fixtures/, and the jar this build produced), never from a test-local copy of the setting.
Every mutation must be caught with its own problem code. Run: python3 -m unittest discover -s tools/tests -v
(Gradle's testDependencyContract task runs it with the loader's range implementation on the class path.)
"""
import copy
import hashlib
import io
import json
import sys
import tempfile
import tomllib
import unittest
import zipfile
from pathlib import Path

TOOLS = Path(__file__).resolve().parent.parent
ROOT = TOOLS.parent
sys.path.insert(0, str(TOOLS))
import dependency_contract as contract  # noqa: E402

FIXTURES = Path(__file__).resolve().parent / 'fixtures'

# Versions given to Maven's parser and what each range must decide (handoff section 4.3). Future versions are parser inputs,
# not claims that such files exist.
SHIPPED_130 = {
    '1.0.0-beta.9': False, '1.0.0-beta.10': True, '1.0.0-beta.11': True, '1.0.0-beta.12': True, '1.0.0-beta.13': False,
    '1.0.0-beta.14': False, '1.0.0-beta.100': False, '1.0.0-rc.1': False, '1.0.0': False, '1.1.0': False, '2.0.0': False,
}
CERTIFIED = {
    '1.0.0-beta.9': False, '1.0.0-beta.10': False, '1.0.0-beta.13': False, '1.0.0-beta.14': False, '1.0.0-beta.15': True,
    '1.0.0-beta.16': True, '1.0.0-beta.17': True, '1.0.0-beta.17.1': True, '1.0.0-beta.18': True, '1.0.0-beta.19': True,
    '1.0.0-beta.19.1': True, '1.0.0-beta.19.2': True, '1.0.0-beta.19.3': True, '1.0.0-beta.19.4': True, '1.0.0-beta.19.5': False,
    '1.0.0-beta.20': False, '1.0.0-beta.100': False, '1.0.0-rc.1': False, '1.0.0': False, '1.1.0': False, '2.0.0': False,
}


def diegesis_range(toml_text):
    rows = tomllib.loads(toml_text)['dependencies']['immersive_brewing']
    found = [r['versionRange'] for r in rows if r['modId'] == 'diegesis']
    if len(found) != 1:
        raise AssertionError(f'expected one diegesis row, found {len(found)}')
    return found[0]


def make_jar(path, mods_toml=None, manifest=None, extra=None):
    with zipfile.ZipFile(path, 'w') as z:
        if manifest is not None:
            z.writestr('META-INF/MANIFEST.MF', manifest)
        if mods_toml is not None:
            z.writestr('META-INF/mods.toml', mods_toml)
        for name, data in (extra or {}).items():
            z.writestr(name, data)
    return path


def jar_manifest(version, commit='0123456789abcdef0123456789abcdef01234567', tree='clean', **more):
    lines = ['Manifest-Version: 1.0', f'Implementation-Version: {version}']
    if commit is not None:
        lines.append(f'Build-Commit: {commit}')
    if tree is not None:
        lines.append(f'Build-Tree: {tree}')
    lines += [f'{k}: {v}' for k, v in more.items()]
    return '\n'.join(lines) + '\n\n'


class ContractTestBase(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.manifest = contract.load_manifest()
        cls.props = contract.load_properties()
        cls.oracle = contract.RangeOracle(cls.manifest)
        cls.template = contract.TEMPLATE.read_text(encoding='utf-8')
        cls.toml = contract.expand_template(cls.template, cls.props)
        cls.tmp = tempfile.TemporaryDirectory()
        cls.dir = Path(cls.tmp.name)

    @classmethod
    def tearDownClass(cls):
        cls.tmp.cleanup()

    def audit(self, toml=None, manifest_text=None, fixtures_manifest=None, release=False, allow_candidate=False, name='x.jar'):
        jar = make_jar(self.dir / name, self.toml if toml is None else toml,
                       jar_manifest(self.props['mod_version']) if manifest_text is None else manifest_text)
        return contract.audit_jar(jar, props=self.props, manifest=fixtures_manifest or self.manifest, oracle=self.oracle,
                                  release=release, allow_candidate=allow_candidate)

    def assertCaught(self, report, code):
        self.assertIn(code, report.codes(), report.render())

    def mutate_row(self, mod, key, value, toml=None):
        """The expanded mods.toml with one field of one dependency row replaced."""
        lines, out, inside = (toml or self.toml).splitlines(), [], False
        for line in lines:
            if line.strip().startswith('modId=') or line.strip().startswith('modId ='):
                inside = line.split('=', 1)[1].strip().strip('"') == mod
            if inside and line.strip().startswith(key):
                indent = line[:len(line) - len(line.lstrip())]
                line = f'{indent}{key}={value}'
            out.append(line)
        return '\n'.join(out) + '\n'


class SupportTableTest(ContractTestBase):
    """The exact failure: the shipped 1.3.0 boundary, and the boundary this build packages."""

    def test_the_oracle_is_the_loaders_maven_artifact(self):
        self.oracle.contains('[1,2)', '1.5')
        self.assertEqual('3.8.5', self.oracle.implementation)

    def test_shipped_130_metadata_rejects_beta_13(self):
        spec = diegesis_range((FIXTURES / 'immersive-brewing-1.3.0-mods.toml').read_text(encoding='utf-8'))
        self.assertEqual('[1.0.0-beta.10,1.0.0-beta.13)', spec)
        self.assertEqual(SHIPPED_130, self.oracle.contains_all(spec, list(SHIPPED_130)))

    def test_packaged_metadata_accepts_the_certified_window_and_nothing_else(self):
        jar = ROOT / 'build/libs' / f'{self.props["mod_archive"]}-{self.props["mod_version"]}.jar'
        processed = ROOT / 'build/resources/main/META-INF/mods.toml'
        if jar.is_file():
            with zipfile.ZipFile(jar) as z:
                text = z.read('META-INF/mods.toml').decode('utf-8')
        elif processed.is_file():
            text = processed.read_text(encoding='utf-8')
        else:
            self.fail(f'build the jar first: neither {jar} nor {processed} exists')
        self.assertEqual(CERTIFIED, self.oracle.contains_all(diegesis_range(text), list(CERTIFIED)))

    def test_the_policy_table_agrees_with_the_independent_one(self):
        policy = next(d for d in self.manifest['dependencies'] if d['modId'] == 'diegesis')
        self.assertEqual(CERTIFIED, policy['expectedMembership'])


class MutationTest(ContractTestBase):
    """Each class of metadata mistake the release checker must catch, with its own code."""

    def test_the_unmutated_contract_passes(self):
        report = self.audit()
        self.assertTrue(report.ok, report.render())

    def test_the_shipped_130_jar_metadata_fails(self):
        report = self.audit((FIXTURES / 'immersive-brewing-1.3.0-mods.toml').read_text(encoding='utf-8'),
                            (FIXTURES / 'immersive-brewing-1.3.0-MANIFEST.MF').read_text(encoding='utf-8'))
        for code in ('expected-membership', 'fixture-outside-range', 'range-property', 'build-commit'):
            self.assertCaught(report, code)

    def test_the_original_exclusive_boundary(self):
        """1.3.0's mistake (a ceiling that shut out the recommended file), as shipped and at the window packaged now."""
        for mistake in ('[1.0.0-beta.10,1.0.0-beta.13)', '[1.0.0-beta.15,1.0.0-beta.19.4)'):
            with self.subTest(mistake):
                report = self.audit(self.mutate_row('diegesis', 'versionRange', f'"{mistake}"'))
                self.assertCaught(report, 'expected-membership')
                self.assertCaught(report, 'fixture-outside-range')

    def test_an_open_ceiling_and_a_lower_floor(self):
        """Betas nobody has certified, and betas without the API the floor exists for, must not slip in."""
        for mistake in ('[1.0.0-beta.15,)', '[1.0.0-beta.14,1.0.0-beta.19.4]'):
            with self.subTest(mistake):
                self.assertCaught(self.audit(self.mutate_row('diegesis', 'versionRange', f'"{mistake}"')), 'expected-membership')

    def test_a_recommended_fixture_beyond_the_range(self):
        manifest = copy.deepcopy(self.manifest)
        for f in manifest['fixtures']:
            if f['modId'] == 'diegesis' and 'recommended' in f['roles']:
                f['roles'] = ['supported']
        manifest['fixtures'].append({'id': 'diegesis-1.0.0-beta.20', 'modId': 'diegesis', 'version': '1.0.0-beta.20',
                                     'roles': ['supported', 'recommended', 'runtime'], 'file': 'x.jar', 'sha256': '0' * 64,
                                     'source': {'curseforge': {'file': 9999999}}})
        report = self.audit(fixtures_manifest=manifest)
        self.assertCaught(report, 'fixture-outside-range')
        self.assertCaught(report, 'runtime-fixture')

    def test_a_negative_fixture_inside_the_range(self):
        manifest = copy.deepcopy(self.manifest)
        next(f for f in manifest['fixtures'] if f['id'] == 'diegesis-1.0.0-beta.15')['roles'] = ['negative']
        self.assertCaught(self.audit(fixtures_manifest=manifest), 'negative-inside-range')

    def test_an_unexpanded_placeholder(self):
        report = self.audit(self.mutate_row('diegesis', 'versionRange', '"${diegesis_version_range}"'))
        self.assertCaught(report, 'placeholder')

    def test_the_unexpanded_template_itself(self):
        self.assertCaught(self.audit(self.template), 'placeholder')

    def test_wrong_side(self):
        self.assertCaught(self.audit(self.mutate_row('diegesis', 'side', '"CLIENT"')), 'side')

    def test_wrong_mandatory(self):
        # Diegesis is optional on both sides (1.3.2): a jar that requires it again is refused, as is one that drops a requirement.
        self.assertCaught(self.audit(self.mutate_row('diegesis', 'mandatory', 'true')), 'mandatory')
        self.assertCaught(self.audit(self.mutate_row('patchouli', 'mandatory', 'false')), 'mandatory')

    def test_an_optional_client_library_made_a_requirement(self):
        report = self.audit(self.mutate_row('ponder', 'mandatory', 'true'))
        self.assertCaught(report, 'mandatory')
        report = self.audit(self.mutate_row('playeranimator', 'side', '"BOTH"'))
        self.assertCaught(report, 'side')

    def test_wrong_ordering(self):
        self.assertCaught(self.audit(self.mutate_row('diegesis', 'ordering', '"BEFORE"')), 'ordering')

    def test_a_duplicate_row(self):
        row = '\n[[dependencies.immersive_brewing]]\n    modId="diegesis"\n    mandatory=false\n' \
              '    versionRange="[1.0.0-beta.15,1.0.0-beta.19.3]"\n    ordering="AFTER"\n    side="BOTH"\n'
        self.assertCaught(self.audit(self.toml + row), 'duplicate-dependency')

    def test_a_missing_row(self):
        lines = self.toml.split('[[dependencies.immersive_brewing]]')
        kept = [chunk for chunk in lines if 'modId="geckolib"' not in chunk]
        self.assertCaught(self.audit('[[dependencies.immersive_brewing]]'.join(kept)), 'missing-dependency')

    def test_malformed_toml(self):
        self.assertCaught(self.audit(self.toml + '\n[[dependencies.immersive_brewing\n'), 'toml')

    def test_a_soft_requirement(self):
        self.assertCaught(self.audit(self.mutate_row('diegesis', 'versionRange', '"1.0.0-beta.15"')), 'range-invalid')

    def test_mismatched_mod_and_manifest_versions(self):
        self.assertCaught(self.audit(self.toml.replace(f'version="{self.props["mod_version"]}"', 'version="9.9.9"', 1)), 'mod-version')
        self.assertCaught(self.audit(manifest_text=jar_manifest('9.9.9')), 'manifest-version')

    def test_untraceable_and_unclean_builds(self):
        self.assertCaught(self.audit(manifest_text=jar_manifest(self.props['mod_version'], commit=None, tree=None)), 'build-commit')
        report = self.audit(manifest_text=jar_manifest(self.props['mod_version'], tree='modified'), release=True)
        self.assertCaught(report, 'release-tree')
        self.assertTrue(self.audit(manifest_text=jar_manifest(self.props['mod_version'], tree='modified')).ok,
                        'a development build from a modified tree is identifiable, not an error')

    def test_a_candidate_build_is_never_a_release(self):
        report = self.audit(manifest_text=jar_manifest(self.props['mod_version'], **{'Candidate-Build': 'Diegesis 1.0.0-beta.20 (x)'}))
        self.assertCaught(report, 'candidate-build')

    def test_properties_that_disagree_with_the_fixture_roles(self):
        props = dict(self.props, diegesis_runtime_curse_file='9805616', diegesis_compile_curse_file='9806962')
        report = contract.Report('policy')
        contract.audit_policy(props, self.manifest, report)
        self.assertEqual({'compile-fixture', 'runtime-fixture'}, report.codes())


class FixtureTest(ContractTestBase):
    """Fixture files: checksum, loader, game version, mod id and embedded version."""

    def fixture_jar(self, name, mods_toml, manifest='Manifest-Version: 1.0\n\n', extra=None):
        jar = make_jar(self.dir / name, mods_toml, manifest, extra)
        return jar, hashlib.sha256(jar.read_bytes()).hexdigest()

    @staticmethod
    def mod(mod_id, version, minecraft='[1.20.1,1.20.2)'):
        return (f'modLoader="javafml"\nloaderVersion="[47,)"\nlicense="MIT"\n[[mods]]\nmodId="{mod_id}"\nversion="{version}"\n'
                f'[[dependencies.{mod_id}]]\nmodId="minecraft"\nmandatory=true\nversionRange="{minecraft}"\nordering="NONE"\nside="BOTH"\n')

    def validate(self, jar, sha, **fixture):
        entry = dict({'id': 'test', 'modId': 'diegesis', 'version': '1.0.0-beta.19.3', 'sha256': sha, 'file': jar.name}, **fixture)
        return contract.validate_fixture(entry, jar, self.manifest, self.oracle)

    def test_a_matching_fixture_passes(self):
        jar, sha = self.fixture_jar('ok.jar', self.mod('diegesis', '1.0.0-beta.19.3'))
        self.assertTrue(self.validate(jar, sha).ok)

    def test_a_mismatched_embedded_dependency_version(self):
        jar, sha = self.fixture_jar('beta192.jar', self.mod('diegesis', '1.0.0-beta.19.2'))
        self.assertCaught(self.validate(jar, sha), 'fixture-version')

    def test_a_wrong_checksum(self):
        jar, _ = self.fixture_jar('sum.jar', self.mod('diegesis', '1.0.0-beta.19.3'))
        self.assertCaught(self.validate(jar, '0' * 64), 'fixture-checksum')

    def test_a_wrong_loader(self):
        jar, sha = self.fixture_jar('neo.jar', None, extra={'META-INF/neoforge.mods.toml': self.mod('diegesis', '1.0.0-beta.19.3')})
        self.assertCaught(self.validate(jar, sha), 'fixture-loader')
        jar, sha = self.fixture_jar('fabric.jar', None, extra={'fabric.mod.json': '{}'})
        self.assertCaught(self.validate(jar, sha), 'fixture-loader')

    def test_a_wrong_game_version(self):
        jar, sha = self.fixture_jar('mc121.jar', self.mod('diegesis', '1.0.0-beta.19.3', minecraft='[1.21.1,1.21.2)'))
        self.assertCaught(self.validate(jar, sha), 'fixture-game-version')

    def test_a_wrong_mod_id(self):
        jar, sha = self.fixture_jar('other.jar', self.mod('something_else', '1.0.0-beta.19.3'))
        self.assertCaught(self.validate(jar, sha), 'fixture-modid')

    def test_jar_version_substitution_keeps_the_qualifier(self):
        jar, sha = self.fixture_jar('patchouli.jar', self.mod('patchouli', '${file.jarVersion}'),
                                    'Manifest-Version: 1.0\nImplementation-Version: 1.20.1-85-FORGE\n\n')
        self.assertTrue(self.validate(jar, sha, modId='patchouli', version='1.20.1-85-FORGE').ok)
        self.assertCaught(self.validate(jar, sha, modId='patchouli', version='1.20.1-85'), 'fixture-version')


class InventoryAndReleaseTest(ContractTestBase):
    def test_a_minimum_case_that_launched_a_newer_file(self):
        report = contract.check_inventory([{'modId': 'diegesis', 'version': '1.0.0-beta.19.3'}], {'diegesis': '1.0.0-beta.15'})
        self.assertCaught(report, 'inventory-version')

    def test_two_providers_of_one_mod(self):
        inventory = [{'modId': 'diegesis', 'version': '1.0.0-beta.19.3', 'file': 'a.jar'},
                     {'modId': 'diegesis', 'version': '1.0.0-beta.15', 'file': 'b.jar'}]
        self.assertCaught(contract.check_inventory(inventory, {'diegesis': '1.0.0-beta.19.3'}), 'inventory-duplicate')

    def test_a_missing_and_an_unexpected_library(self):
        self.assertCaught(contract.check_inventory([], {'diegesis': '1.0.0-beta.19.3'}), 'inventory-missing')
        report = contract.check_inventory([{'modId': 'ponder', 'version': '1.0.91'}], {}, absent=['ponder'])
        self.assertCaught(report, 'inventory-unexpected')

    def test_a_pack_whose_sibling_needs_a_newer_diegesis(self):
        sibling = make_jar(self.dir / 'sibling.jar', FixtureTest.mod('sibling_mod', '2.0.0') +
                           '[[dependencies.sibling_mod]]\nmodId="diegesis"\nmandatory=false\nversionRange="[1.0.0-beta.20,)"\n'
                           'ordering="AFTER"\nside="BOTH"\n', 'Manifest-Version: 1.0\n\n')
        ours = make_jar(self.dir / 'ours.jar', self.toml, jar_manifest(self.props['mod_version']))
        report = contract.pack_intersection([ours, sibling], {'diegesis': '1.0.0-beta.19.3'}, self.oracle)
        self.assertCaught(report, 'pack-conflict')
        self.assertIn('versionRange="[1.0.0-beta.20,)"', report.render(), 'the conflicting row is reported as declared')
        self.assertTrue(contract.pack_intersection([ours], {'diegesis': '1.0.0-beta.19.3'}, self.oracle).ok)

    def test_the_install_manifest_lists_required_and_optional_libraries_correctly(self):
        data = contract.install_manifest(self.props, self.manifest, self.oracle)
        self.assertTrue(contract.check_install_manifest(data, self.manifest).ok)
        self.assertEqual({'patchouli', 'geckolib'}, {e['modId'] for e in data['required']})
        diegesis = next(e for e in data['optional'] if e['modId'] == 'diegesis')
        self.assertEqual('BOTH', diegesis['side'], 'Diegesis is optional on both sides, not a client library')
        self.assertIn({'slug': 'diegesis', 'type': 'optionalDependency'}, data['curseforgeRelations'])
        for mod in ('ponder', 'diegesis'):
            with self.subTest(mod):
                moved = copy.deepcopy(data)
                entry = next(e for e in moved['optional'] if e['modId'] == mod)
                moved['optional'].remove(entry)
                moved['required'].append(entry)
                self.assertCaught(contract.check_install_manifest(moved, self.manifest), 'install-optional')
        dropped = copy.deepcopy(data)
        dropped['required'] = [e for e in dropped['required'] if e['modId'] != 'geckolib']
        self.assertCaught(contract.check_install_manifest(dropped, self.manifest), 'install-required')

    def test_publishing_other_bytes_or_an_unapproved_candidate(self):
        jar = make_jar(self.dir / 'release.jar', self.toml, jar_manifest(self.props['mod_version']))
        results = {'cases': {'server-beta.19.3': {'status': 'PASS', 'required': True, 'candidate_sha256': contract.sha256_file(jar)},
                             'client-beta.19.3': {'status': 'NOT RUN', 'required': True, 'reason': 'no display'}}}
        record = contract.release_record(jar, results, self.props, self.manifest, self.oracle)
        self.assertFalse(record['approved'], 'NOT RUN must never count as PASS')
        self.assertEqual(['client-beta.19.3'], record['requiredNotPassed'])
        self.assertCaught(contract.verify_release(jar, record), 'release-approval')
        record['approved'] = True
        rebuilt = make_jar(self.dir / 'rebuilt.jar', self.toml + '\n# rebuilt\n', jar_manifest(self.props['mod_version']))
        self.assertCaught(contract.verify_release(rebuilt, record), 'release-bytes')
        results['cases']['client-beta.19.3'] = {'status': 'PASS', 'required': True, 'candidate_sha256': '0' * 64}
        record = contract.release_record(jar, results, self.props, self.manifest, self.oracle)
        self.assertEqual(['client-beta.19.3'], record['resultsForOtherBytes'])
        self.assertFalse(record['approved'], 'a result for other bytes certifies nothing')


class CanaryTest(ContractTestBase):
    """The upstream check reports an unseen beta as needing validation and changes nothing (offline: no network here)."""

    def test_an_unseen_beta_is_reported_never_enabled(self):
        import dependency_canary as canary
        watched = [ROOT / 'gradle.properties', ROOT / 'tools/compat-fixtures.json', ROOT / 'src/main/resources/META-INF/mods.toml']
        before = {p: p.read_bytes() for p in watched}
        known = next(f for f in self.manifest['fixtures'] if f['id'] == 'diegesis-1.0.0-beta.19.3')
        found = [{'source': 'modrinth', 'id': 'known193', 'file': 'a.jar', 'sha1': known['sha1']},
                 {'source': 'modrinth', 'id': 'new20', 'file': 'b.jar', 'sha1': 'f' * 40},
                 {'source': 'modrinth', 'id': 'old8', 'file': 'c.jar', 'sha1': 'e' * 40}]
        versions = {'new20': '1.0.0-beta.20', 'old8': '1.0.0-beta.8'}
        out = canary.classify(found, self.manifest, self.oracle,
                              lambda f: {'version': versions[f['id']], 'insidePackagedRange':
                                         self.oracle.contains(self.props['diegesis_version_range'], versions[f['id']])})
        self.assertEqual(['diegesis-1.0.0-beta.19.3'], [f['known'] for f in out['files'] if f['known']])
        self.assertEqual(['new20'], [c['id'] for c in out['candidates']])
        self.assertFalse(out['candidates'][0]['insidePackagedRange'], 'beta.20 is outside the packaged range')
        self.assertIn('needs validation', out['candidates'][0]['classification'])
        self.assertEqual(['old8'], [c['id'] for c in out['belowFloor']])
        self.assertEqual(before, {p: p.read_bytes() for p in watched}, 'discovery changed the contract')

    def test_discovery_only_keeps_every_unseen_file_a_candidate(self):
        import dependency_canary as canary
        out = canary.classify([{'source': 'modrinth', 'id': 'x', 'file': 'x.jar', 'sha1': 'd' * 40}], self.manifest, self.oracle)
        self.assertEqual(['x'], [c['id'] for c in out['candidates']])


if __name__ == '__main__':
    unittest.main()
