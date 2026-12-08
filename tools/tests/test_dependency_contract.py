"""Regression and mutation tests for tools/dependency_contract.py (docs/COMPATIBILITY.md).

Every mutation must be caught with its own problem code. Run: python3 -m unittest discover -s tools/tests -v
(Gradle's testDependencyContract task runs it with the loader's range implementation on the class path.)
"""
import copy
import hashlib
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path

TOOLS = Path(__file__).resolve().parent.parent
ROOT = TOOLS.parent
sys.path.insert(0, str(TOOLS))
import dependency_contract as contract  # noqa: E402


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
    """The oracle matches the loader's maven-artifact version."""

    def test_the_oracle_is_the_loaders_maven_artifact(self):
        self.oracle.contains('[1,2)', '1.5')
        self.assertEqual('3.8.5', self.oracle.implementation)


class MutationTest(ContractTestBase):
    """Each class of metadata mistake the release checker must catch, with its own code."""

    def test_the_unmutated_contract_passes(self):
        report = self.audit()
        self.assertTrue(report.ok, report.render())

    def test_a_recommended_fixture_beyond_the_range(self):
        manifest = copy.deepcopy(self.manifest)
        for f in manifest['fixtures']:
            if f['modId'] == 'geckolib' and 'recommended' in f['roles']:
                f['roles'] = ['supported']
        manifest['fixtures'].append({'id': 'geckolib-5.0.0', 'modId': 'geckolib', 'version': '5.0.0',
                                     'roles': ['supported', 'recommended'], 'file': 'x.jar', 'sha256': '0' * 64})
        report = self.audit(fixtures_manifest=manifest)
        self.assertCaught(report, 'fixture-outside-range')

    def test_a_negative_fixture_inside_the_range(self):
        manifest = copy.deepcopy(self.manifest)
        next(f for f in manifest['fixtures'] if f['id'] == 'geckolib-4.8.4')['roles'] = ['negative']
        self.assertCaught(self.audit(fixtures_manifest=manifest), 'negative-inside-range')

    def test_an_unexpanded_placeholder(self):
        report = self.audit(self.mutate_row('geckolib', 'versionRange', '"${geckolib_version_range}"'))
        self.assertCaught(report, 'placeholder')

    def test_the_unexpanded_template_itself(self):
        self.assertCaught(self.audit(self.template), 'placeholder')

    def test_wrong_side(self):
        self.assertCaught(self.audit(self.mutate_row('geckolib', 'side', '"CLIENT"')), 'side')

    def test_wrong_mandatory(self):
        self.assertCaught(self.audit(self.mutate_row('ponder', 'mandatory', 'true')), 'mandatory')
        self.assertCaught(self.audit(self.mutate_row('patchouli', 'mandatory', 'false')), 'mandatory')

    def test_an_optional_client_library_made_a_requirement(self):
        report = self.audit(self.mutate_row('ponder', 'mandatory', 'true'))
        self.assertCaught(report, 'mandatory')
        report = self.audit(self.mutate_row('playeranimator', 'side', '"BOTH"'))
        self.assertCaught(report, 'side')

    def test_wrong_ordering(self):
        self.assertCaught(self.audit(self.mutate_row('geckolib', 'ordering', '"BEFORE"')), 'ordering')

    def test_a_duplicate_row(self):
        row = '\n[[dependencies.immersive_brewing]]\n    modId="geckolib"\n    mandatory=true\n' \
              '    versionRange="[4.8.4,4.9)"\n    ordering="AFTER"\n    side="BOTH"\n'
        self.assertCaught(self.audit(self.toml + row), 'duplicate-dependency')

    def test_a_missing_row(self):
        lines = self.toml.split('[[dependencies.immersive_brewing]]')
        kept = [chunk for chunk in lines if 'modId="geckolib"' not in chunk]
        self.assertCaught(self.audit('[[dependencies.immersive_brewing]]'.join(kept)), 'missing-dependency')

    def test_malformed_toml(self):
        self.assertCaught(self.audit(self.toml + '\n[[dependencies.immersive_brewing\n'), 'toml')

    def test_a_soft_requirement(self):
        self.assertCaught(self.audit(self.mutate_row('geckolib', 'versionRange', '"4.8.4"')), 'range-invalid')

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
        report = self.audit(manifest_text=jar_manifest(self.props['mod_version'], **{'Candidate-Build': 'exploratory build'}))
        self.assertCaught(report, 'candidate-build')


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
        entry = dict({'id': 'test', 'modId': 'geckolib', 'version': '4.8.4', 'sha256': sha, 'file': jar.name}, **fixture)
        return contract.validate_fixture(entry, jar, self.manifest, self.oracle)

    def test_a_matching_fixture_passes(self):
        jar, sha = self.fixture_jar('ok.jar', self.mod('geckolib', '4.8.4'))
        self.assertTrue(self.validate(jar, sha).ok)

    def test_a_mismatched_embedded_dependency_version(self):
        jar, sha = self.fixture_jar('old.jar', self.mod('geckolib', '4.8.3'))
        self.assertCaught(self.validate(jar, sha), 'fixture-version')

    def test_a_wrong_checksum(self):
        jar, _ = self.fixture_jar('sum.jar', self.mod('geckolib', '4.8.4'))
        self.assertCaught(self.validate(jar, '0' * 64), 'fixture-checksum')

    def test_a_wrong_loader(self):
        jar, sha = self.fixture_jar('neo.jar', None, extra={'META-INF/neoforge.mods.toml': self.mod('geckolib', '4.8.4')})
        self.assertCaught(self.validate(jar, sha), 'fixture-loader')
        jar, sha = self.fixture_jar('fabric.jar', None, extra={'fabric.mod.json': '{}'})
        self.assertCaught(self.validate(jar, sha), 'fixture-loader')

    def test_a_wrong_game_version(self):
        jar, sha = self.fixture_jar('mc121.jar', self.mod('geckolib', '4.8.4', minecraft='[1.21.1,1.21.2)'))
        self.assertCaught(self.validate(jar, sha), 'fixture-game-version')

    def test_a_wrong_mod_id(self):
        jar, sha = self.fixture_jar('other.jar', self.mod('something_else', '4.8.4'))
        self.assertCaught(self.validate(jar, sha), 'fixture-modid')

    def test_jar_version_substitution_keeps_the_qualifier(self):
        jar, sha = self.fixture_jar('patchouli.jar', self.mod('patchouli', '${file.jarVersion}'),
                                    'Manifest-Version: 1.0\nImplementation-Version: 1.20.1-85-FORGE\n\n')
        self.assertTrue(self.validate(jar, sha, modId='patchouli', version='1.20.1-85-FORGE').ok)
        self.assertCaught(self.validate(jar, sha, modId='patchouli', version='1.20.1-85'), 'fixture-version')


class InventoryAndReleaseTest(ContractTestBase):
    def test_a_minimum_case_that_launched_a_newer_file(self):
        report = contract.check_inventory([{'modId': 'geckolib', 'version': '4.8.4'}], {'geckolib': '4.8.3'})
        self.assertCaught(report, 'inventory-version')

    def test_two_providers_of_one_mod(self):
        inventory = [{'modId': 'geckolib', 'version': '4.8.4', 'file': 'a.jar'},
                     {'modId': 'geckolib', 'version': '4.8.3', 'file': 'b.jar'}]
        self.assertCaught(contract.check_inventory(inventory, {'geckolib': '4.8.4'}), 'inventory-duplicate')

    def test_a_missing_and_an_unexpected_library(self):
        self.assertCaught(contract.check_inventory([], {'geckolib': '4.8.4'}), 'inventory-missing')
        report = contract.check_inventory([{'modId': 'ponder', 'version': '1.0.91'}], {}, absent=['ponder'])
        self.assertCaught(report, 'inventory-unexpected')

    def test_a_pack_whose_sibling_needs_a_newer_geckolib(self):
        sibling = make_jar(self.dir / 'sibling.jar', FixtureTest.mod('sibling_mod', '2.0.0') +
                           '[[dependencies.sibling_mod]]\nmodId="geckolib"\nmandatory=true\nversionRange="[5.0,)"\n'
                           'ordering="AFTER"\nside="BOTH"\n', 'Manifest-Version: 1.0\n\n')
        ours = make_jar(self.dir / 'ours.jar', self.toml, jar_manifest(self.props['mod_version']))
        report = contract.pack_intersection([ours, sibling], {'geckolib': '4.8.4'}, self.oracle)
        self.assertCaught(report, 'pack-conflict')
        self.assertIn('versionRange="[5.0,)"', report.render(), 'the conflicting row is reported as declared')
        self.assertTrue(contract.pack_intersection([ours], {'geckolib': '4.8.4'}, self.oracle).ok)

    def test_the_install_manifest_lists_required_and_optional_libraries_correctly(self):
        data = contract.install_manifest(self.props, self.manifest, self.oracle)
        self.assertTrue(contract.check_install_manifest(data, self.manifest).ok)
        self.assertEqual({'patchouli', 'geckolib'}, {e['modId'] for e in data['required']})
        for mod in ('ponder', 'playeranimator'):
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
        results = {'cases': {'server': {'status': 'PASS', 'required': True, 'candidate_sha256': contract.sha256_file(jar)},
                             'client': {'status': 'NOT RUN', 'required': True, 'reason': 'no display'}}}
        record = contract.release_record(jar, results, self.props, self.manifest, self.oracle)
        self.assertFalse(record['approved'], 'NOT RUN must never count as PASS')
        self.assertEqual(['client'], record['requiredNotPassed'])
        self.assertCaught(contract.verify_release(jar, record), 'release-approval')
        record['approved'] = True
        rebuilt = make_jar(self.dir / 'rebuilt.jar', self.toml + '\n# rebuilt\n', jar_manifest(self.props['mod_version']))
        self.assertCaught(contract.verify_release(rebuilt, record), 'release-bytes')
        results['cases']['client'] = {'status': 'PASS', 'required': True, 'candidate_sha256': '0' * 64}
        record = contract.release_record(jar, results, self.props, self.manifest, self.oracle)
        self.assertEqual(['client'], record['resultsForOtherBytes'])
        self.assertFalse(record['approved'], 'a result for other bytes certifies nothing')

    def test_range_oracle_locates_from_gradle_cache_and_reports_clear_offline_error(self):
        import os
        from unittest import mock

        with mock.patch.dict(os.environ, {'IB_RANGE_ORACLE_CLASSPATH': ''}):
            with mock.patch.object(contract, 'download', side_effect=AssertionError('must not download when cached')):
                oracle = contract.RangeOracle(self.manifest)
                self.assertEqual(2, len(oracle.classpath))
                for p in oracle.classpath:
                    self.assertTrue(p.is_file())

        with mock.patch.dict(os.environ, {'IB_RANGE_ORACLE_CLASSPATH': '', 'GRADLE_USER_HOME': str(self.dir / 'empty_gradle')}), \
             mock.patch.object(contract, 'CACHE', self.dir / 'empty_cache'), \
             mock.patch('pathlib.Path.home', return_value=self.dir / 'empty_home'), \
             mock.patch.object(contract, 'download', side_effect=contract.ContractError('offline')):
            with self.assertRaises(contract.ContractError) as ctx:
                contract.RangeOracle(self.manifest)
            msg = str(ctx.exception)
            self.assertIn('IB_RANGE_ORACLE_CLASSPATH', msg)
            self.assertIn('.gradle/caches/modules-2/files-2.1', msg)


if __name__ == '__main__':
    unittest.main()
