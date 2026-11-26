"""Regression tests for tools/check_linkage.py (docs/RELEASING.md): whatever a Diegesis file lost must be reported.

Until 1.3.2 the checker took every member it did not find for one inherited from java.lang.Object, so a method the library had
removed (or, for an older file, not yet added) was never reported. Run: python3 -m unittest discover -s tools/tests -v
"""
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
import check_linkage as linkage  # noqa: E402

CLIENT = 'com/pockyl/diegesis/api/client/DiegesisClient'
TYPE = 'com/pockyl/diegesis/api/station/StationType'
PUBLIC, STATIC = linkage.ACC_PUBLIC, linkage.ACC_STATIC


def cls(name, methods=None, fields=None, parent='java/lang/Object', interfaces=(), access=PUBLIC):
    return linkage.ClassInfo(name, access, parent, list(interfaces), dict(fields or {}), dict(methods or {}), [])


def library(*classes):
    made = linkage.Library.__new__(linkage.Library)
    made.path, made.version, made.classes = None, 'test', {c.name: c for c in classes}
    return made


def problems(members, *classes):
    """What the checker says of a jar that uses these members: (kind, owner, name, descriptor, static)."""
    use = linkage.Usage()
    use.members = {m: {'com/otectus/immersivebrewing/Caller'} for m in members}
    return linkage.check({}, use, library(*classes), None)


class LinkageTest(unittest.TestCase):
    ADD = ('Method', CLIENT, 'addBehavior', '(Ljava/lang/Object;)V', True)

    def test_a_present_member_is_fine(self):
        self.assertEqual([], problems([self.ADD], cls(CLIENT, {('addBehavior', '(Ljava/lang/Object;)V'): PUBLIC | STATIC})))

    def test_a_missing_method_is_reported(self):
        found = problems([self.ADD], cls(CLIENT, {('registerBehavior', '()V'): PUBLIC | STATIC}))
        self.assertEqual(1, len(found))
        self.assertIn('addBehavior(Ljava/lang/Object;)V is missing', found[0])

    def test_a_missing_field_is_reported(self):
        self.assertIn('is missing', problems([('Field', CLIENT, 'EMPTY', 'I', True)], cls(CLIENT))[0])

    def test_a_changed_descriptor_is_reported(self):
        self.assertIn('is missing', problems([self.ADD], cls(CLIENT, {('addBehavior', '(I)V'): PUBLIC | STATIC}))[0])

    def test_a_changed_static_ness_and_visibility_are_reported(self):
        self.assertIn('an instance member now', problems([self.ADD], cls(CLIENT, {('addBehavior', '(Ljava/lang/Object;)V'): PUBLIC}))[0])
        self.assertIn('is not public', problems([self.ADD], cls(CLIENT, {('addBehavior', '(Ljava/lang/Object;)V'): STATIC}))[0])

    def test_a_missing_member_of_a_record_enum_or_interface_is_reported(self):
        for parent, access in (('java/lang/Record', PUBLIC), ('java/lang/Enum', PUBLIC), ('java/lang/Object', PUBLIC | linkage.ACC_INTERFACE)):
            with self.subTest(parent):
                self.assertIn('is missing', problems([('Method', TYPE, 'reach', '()D', False)], cls(TYPE, parent=parent, access=access))[0])

    def test_members_every_class_has_resolve(self):
        self.assertEqual([], problems([('Method', TYPE, 'toString', '()Ljava/lang/String;', False)], cls(TYPE)))
        self.assertEqual([], problems([('Method', TYPE, 'ordinal', '()I', False)], cls(TYPE, parent='java/lang/Enum')))
        self.assertIn('is missing', problems([('Method', TYPE, 'ordinal', '()I', False)], cls(TYPE))[0])

    def test_members_inherited_inside_the_library_resolve(self):
        base = cls('com/pockyl/diegesis/api/Base', {('id', '()I'): PUBLIC})
        self.assertEqual([], problems([('Method', TYPE, 'id', '()I', False)], cls(TYPE, parent=base.name), base))
        face = cls('com/pockyl/diegesis/api/Face', {('id', '()I'): PUBLIC}, access=PUBLIC | linkage.ACC_INTERFACE)
        self.assertEqual([], problems([('Method', TYPE, 'id', '()I', False)], cls(TYPE, interfaces=[face.name]), face))

    def test_members_of_other_platform_types_are_taken_on_trust(self):
        screen = cls(TYPE, parent='net/minecraft/client/gui/screens/Screen')
        self.assertEqual([], problems([('Method', TYPE, 'm_7379_', '()V', False)], screen))

    def test_a_missing_class_is_reported(self):
        use = linkage.Usage()
        use.classes = {CLIENT: {'com/otectus/immersivebrewing/Caller'}}
        self.assertIn('is missing', linkage.check({}, use, library(), None)[0])


class IsolationTest(unittest.TestCase):
    """Diegesis is optional: only the isolated classes may name its types (1.3.2)."""
    HOST = 'com/otectus/immersivebrewing/client/workshop/host/DiegesisClientHost'

    def test_the_isolated_classes_and_their_nested_ones_may_name_the_library(self):
        use = linkage.Usage()
        use.classes = {CLIENT: {self.HOST, self.HOST + '$1'}}
        use.members = {('Method', CLIENT, 'isFocused', '()Z', True): {self.HOST}}
        use.implementors = {'com/otectus/immersivebrewing/client/workshop/host/BrewingStationBehavior': [CLIENT]}
        self.assertEqual([], linkage.check_isolation(use))

    def test_any_other_class_naming_the_library_is_reported(self):
        for table in ('classes', 'members', 'sams', 'instantiated'):
            with self.subTest(table):
                use = linkage.Usage()
                setattr(use, table, {('Method', CLIENT, 'x', '()V', True) if table == 'members' else CLIENT:
                                     {'com/otectus/immersivebrewing/client/workshop/host/WorkshopHosts'}})
                found = linkage.check_isolation(use)
                self.assertEqual(1, len(found))
                self.assertIn('WorkshopHosts names Diegesis types', found[0])
        use = linkage.Usage()
        use.implementors = {'com/otectus/immersivebrewing/client/render/Ghost': [CLIENT]}
        self.assertIn('Ghost names Diegesis types', linkage.check_isolation(use)[0])

    def test_the_shipped_classes_keep_to_the_isolated_set(self):
        classes = Path(__file__).resolve().parents[2] / 'build/classes/java/main'
        if not classes.is_dir():
            self.skipTest('compile the main classes first (build/classes/java/main)')
        own = {}
        for path in classes.rglob('*.class'):
            info = linkage.parse_class(path.read_bytes())
            own[info.name] = info
        self.assertEqual([], linkage.check_isolation(linkage.collect(own)))


if __name__ == '__main__':
    unittest.main()
