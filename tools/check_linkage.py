#!/usr/bin/env python3
"""Static linkage check of the packaged jar against exact Diegesis files (docs/RELEASING.md).

Reads every class Immersive Brewing ships and collects what it uses of Diegesis: classes, field and method references with
their descriptors and the opcode that uses them (a static/instance change breaks linkage too), lambdas and method
references implementing Diegesis functional interfaces, and the Diegesis types Brewing's classes implement or extend. Each
reference is then resolved in each given Diegesis jar the way the JVM resolves it (JVMS 5.4.3): the member must exist with
that descriptor, be public, and have the expected static-ness; every abstract method of an implemented Diegesis type must
be implemented; and every callback Brewing implemented against the API floor must still be declared, or it would silently
never be called. References outside com.pockyl.diegesis.api (impl, platform, mixin) and dotted Diegesis class names in
string constants (reflection) are refused.

Diegesis is optional (ADR-6), so library types may appear only in the classes listed in ISOLATED, which are reached only after
DiegesisPresence said the library is installed; any other class naming one is refused. That gate itself is proven by the runs
without Diegesis (GameTests and a client with -PnoDiegesis), not here.

This is evidence against missing or changed members, not a launch: it proves nothing about callbacks' behaviour, scene
parsing, protection checks or multiplayer. Usage:

  check_linkage.py --jar build/libs/immersive-brewing-<v>.jar --diegesis beta10.jar beta13.jar ... [--floor beta10.jar] [--json out.json]
  check_linkage.py --jar ... --fixtures supported   (the manifest's fixtures with that role, from the verified cache)
"""
from __future__ import annotations

import argparse
import json
import struct
import sys
import zipfile
from dataclasses import dataclass, field
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / 'tools'))

LIBRARY = 'com/pockyl/diegesis/'
API = 'com/pockyl/diegesis/api/'
OWN = 'com/otectus/immersivebrewing/'
ACC_PUBLIC, ACC_PRIVATE, ACC_PROTECTED, ACC_STATIC, ACC_INTERFACE, ACC_ABSTRACT = 0x0001, 0x0002, 0x0004, 0x0008, 0x0200, 0x0400
LAMBDA_METAFACTORY = 'java/lang/invoke/LambdaMetafactory'
# The only classes (with their nested and lambda classes) that may name Diegesis types: every path into them asks
# integration/diegesis/DiegesisPresence first, so a game without the library never loads them.
ISOLATED = frozenset(OWN + name for name in (
    'integration/diegesis/BrewingStations', 'integration/diegesis/BrewingStationLogic',
    'client/workshop/host/DiegesisClientHost', 'client/workshop/host/BrewingStationBehavior', 'client/workshop/host/NoticeCaptions',
    'client/workshop/host/StationScenes', 'client/workshop/host/LibraryTint'))
# Platform supertypes a library type can inherit members from: resolution leaves the jar there and the reference is taken on trust.
PLATFORM_ROOTS = ('java/', 'javax/', 'net/minecraft/', 'com/mojang/', 'net/minecraftforge/', 'org/')
# Except for the roots every class ends in. What they declare is known, so a member found nowhere else is missing.
OBJECT_METHODS = frozenset({
    ('<init>', '()V'), ('getClass', '()Ljava/lang/Class;'), ('hashCode', '()I'), ('equals', '(Ljava/lang/Object;)Z'),
    ('clone', '()Ljava/lang/Object;'), ('toString', '()Ljava/lang/String;'), ('notify', '()V'), ('notifyAll', '()V'),
    ('wait', '()V'), ('wait', '(J)V'), ('wait', '(JI)V'), ('finalize', '()V')})
ROOT_METHODS = {
    'java/lang/Object': OBJECT_METHODS,
    'java/lang/Record': OBJECT_METHODS,
    'java/lang/Enum': OBJECT_METHODS | {
        ('name', '()Ljava/lang/String;'), ('ordinal', '()I'), ('compareTo', '(Ljava/lang/Enum;)I'),
        ('getDeclaringClass', '()Ljava/lang/Class;'), ('describeConstable', '()Ljava/util/Optional;'),
        ('valueOf', '(Ljava/lang/Class;Ljava/lang/String;)Ljava/lang/Enum;')}}


@dataclass
class ClassInfo:
    name: str
    access: int
    super: str | None
    interfaces: list[str]
    fields: dict[tuple[str, str], int]
    methods: dict[tuple[str, str], int]
    pool: list
    member_uses: list[tuple[str, str, str, str, str]] = field(default_factory=list)  # (kind, owner, name, desc, opcode)
    sam_uses: list[tuple[str, str, str]] = field(default_factory=list)  # (interface, name, erased desc)
    strings: list[str] = field(default_factory=list)
    instantiated: list[str] = field(default_factory=list)


def _u1(b, o): return b[o]
def _u2(b, o): return struct.unpack_from('>H', b, o)[0]
def _u4(b, o): return struct.unpack_from('>I', b, o)[0]
def _s4(b, o): return struct.unpack_from('>i', b, o)[0]


def parse_class(data: bytes) -> ClassInfo:
    if _u4(data, 0) != 0xCAFEBABE:
        raise ValueError('not a class file')
    count, o = _u2(data, 8), 10
    pool = [None] * count
    i = 1
    while i < count:
        tag = data[o]
        if tag == 1:
            n = _u2(data, o + 1)
            pool[i] = ('Utf8', data[o + 3:o + 3 + n].decode('utf-8', 'surrogatepass'))
            o += 3 + n
        elif tag in (3, 4):
            o += 5
        elif tag in (5, 6):
            o += 9
            i += 1
        elif tag == 7:
            pool[i] = ('Class', _u2(data, o + 1)); o += 3
        elif tag == 8:
            pool[i] = ('String', _u2(data, o + 1)); o += 3
        elif tag in (9, 10, 11):
            pool[i] = ({9: 'Field', 10: 'Method', 11: 'InterfaceMethod'}[tag], _u2(data, o + 1), _u2(data, o + 3)); o += 5
        elif tag == 12:
            pool[i] = ('NameAndType', _u2(data, o + 1), _u2(data, o + 3)); o += 5
        elif tag == 15:
            pool[i] = ('MethodHandle', data[o + 1], _u2(data, o + 2)); o += 4
        elif tag == 16:
            pool[i] = ('MethodType', _u2(data, o + 1)); o += 3
        elif tag in (17, 18):
            pool[i] = ({17: 'Dynamic', 18: 'InvokeDynamic'}[tag], _u2(data, o + 1), _u2(data, o + 3)); o += 5
        elif tag in (19, 20):
            o += 3
        else:
            raise ValueError(f'constant pool tag {tag}')
        i += 1
    utf = lambda k: pool[k][1]
    cls = lambda k: utf(pool[k][1]) if k else None
    access, this, sup = _u2(data, o), _u2(data, o + 2), _u2(data, o + 4)
    o += 6
    n = _u2(data, o); o += 2
    interfaces = [cls(_u2(data, o + 2 * j)) for j in range(n)]
    o += 2 * n
    info = ClassInfo(cls(this), access, cls(sup), interfaces, {}, {}, pool)

    def attributes(o):
        out = []
        for _ in range(_u2(data, o)):
            name, length = utf(_u2(data, o + 2)), _u4(data, o + 4)
            out.append((name, o + 8, length))
            o += 8 + length
        return out, o + 2 if False else o

    def skip_attributes(o):
        k = _u2(data, o); o += 2
        found = []
        for _ in range(k):
            name, length = utf(_u2(data, o)), _u4(data, o + 2)
            found.append((name, o + 6, length))
            o += 6 + length
        return found, o

    for target in ('fields', 'methods'):
        n = _u2(data, o); o += 2
        for _ in range(n):
            acc, name, desc = _u2(data, o), utf(_u2(data, o + 2)), utf(_u2(data, o + 4))
            attrs, o = skip_attributes(o + 6)
            getattr(info, target)[(name, desc)] = acc
            if target == 'methods':
                for aname, start, _length in attrs:
                    if aname == 'Code':
                        _walk_code(data, start, info)
    class_attrs, o = skip_attributes(o)
    bootstrap = []
    for aname, start, _length in class_attrs:
        if aname == 'BootstrapMethods':
            p = start + 2
            for _ in range(_u2(data, start)):
                ref, nargs = _u2(data, p), _u2(data, p + 2)
                bootstrap.append((ref, [_u2(data, p + 4 + 2 * a) for a in range(nargs)]))
                p += 4 + 2 * nargs
    for entry in pool:
        if entry and entry[0] == 'String':
            info.strings.append(utf(entry[1]))
        if entry and entry[0] == 'InvokeDynamic':
            bsm_ref, args = bootstrap[entry[1]]
            handle = pool[bsm_ref]
            owner = cls(pool[handle[2]][1])
            nat = pool[entry[2]]
            sam, desc = utf(nat[1]), utf(nat[2])
            iface = desc[desc.rindex(')') + 1:]
            if owner == LAMBDA_METAFACTORY and iface.startswith('L') and args and pool[args[0]][0] == 'MethodType':
                info.sam_uses.append((iface[1:-1], sam, utf(pool[args[0]][1])))
    return info


_LENGTHS = {0x10: 2, 0x11: 3, 0x12: 2, 0x13: 3, 0x14: 3, 0x84: 3, 0xa9: 2, 0xbc: 2, 0xb9: 5, 0xba: 5, 0xc5: 4, 0xc8: 5, 0xc9: 5}
_LENGTHS.update({op: 2 for op in range(0x15, 0x1a)})
_LENGTHS.update({op: 2 for op in range(0x36, 0x3b)})
_LENGTHS.update({op: 3 for op in list(range(0x99, 0xa9)) + [0xb2, 0xb3, 0xb4, 0xb5, 0xb6, 0xb7, 0xb8, 0xbb, 0xbd, 0xc0, 0xc1, 0xc6, 0xc7]})
_OPCODES = {0xb2: 'getstatic', 0xb3: 'putstatic', 0xb4: 'getfield', 0xb5: 'putfield', 0xb6: 'invokevirtual',
            0xb7: 'invokespecial', 0xb8: 'invokestatic', 0xb9: 'invokeinterface'}


def _walk_code(data: bytes, start: int, info: ClassInfo) -> None:
    """Records which opcode uses each field/method reference, and which classes are instantiated."""
    code_length = _u4(data, start + 4)
    code = start + 8
    pc = 0
    pool = info.pool
    while pc < code_length:
        op = data[code + pc]
        if op in _OPCODES:
            ref = pool[_u2(data, code + pc + 1)]
            nat = pool[ref[2]]
            owner = pool[pool[ref[1]][1]][1]
            info.member_uses.append((ref[0], owner, pool[nat[1]][1], pool[nat[2]][1], _OPCODES[op]))
        elif op == 0xbb:
            info.instantiated.append(pool[pool[_u2(data, code + pc + 1)][1]][1])
        if op == 0xaa:
            p = (pc + 4) & ~3
            low, high = _s4(data, code + p + 4), _s4(data, code + p + 8)
            pc = p + 12 + 4 * (high - low + 1)
        elif op == 0xab:
            p = (pc + 4) & ~3
            pc = p + 8 + 8 * _s4(data, code + p + 4)
        elif op == 0xc4:
            pc += 6 if data[code + pc + 1] == 0x84 else 4
        else:
            pc += _LENGTHS.get(op, 1)


def types_in(descriptor: str) -> list[str]:
    out, i = [], 0
    while i < len(descriptor):
        if descriptor[i] == 'L':
            j = descriptor.index(';', i)
            out.append(descriptor[i + 1:j])
            i = j
        i += 1
    return out


def load_jar(path: Path, prefix: str) -> dict[str, ClassInfo]:
    classes = {}
    with zipfile.ZipFile(path) as z:
        for name in z.namelist():
            if name.endswith('.class') and name.startswith(prefix) and not name.startswith('META-INF/'):
                info = parse_class(z.read(name))
                classes[info.name] = info
    return classes


@dataclass
class Usage:
    """Everything Brewing uses of the library, from the shipped classes."""
    classes: dict[str, set[str]] = field(default_factory=dict)  # library class -> callers
    members: dict[tuple, set[str]] = field(default_factory=dict)  # (kind, owner, name, desc, static) -> callers
    sams: dict[tuple, set[str]] = field(default_factory=dict)  # (interface, name, desc) -> callers
    implementors: dict[str, list[str]] = field(default_factory=dict)  # Brewing class -> its library supertypes
    instantiated: dict[str, set[str]] = field(default_factory=dict)
    reflective: list[tuple[str, str]] = field(default_factory=list)


def collect(own: dict[str, ClassInfo]) -> Usage:
    use = Usage()

    def note(target: dict, key, caller):
        target.setdefault(key, set()).add(caller)

    for info in own.values():
        supers = [t for t in [info.super] + info.interfaces if t and t.startswith(LIBRARY)]
        if supers:
            use.implementors[info.name] = supers
        for t in supers:
            note(use.classes, t, info.name)
        for (name, desc) in list(info.methods) + list(info.fields):
            for t in types_in(desc):
                if t.startswith(LIBRARY):
                    note(use.classes, t, info.name)
        for kind, owner, name, desc, opcode in info.member_uses:
            for t in [owner] + types_in(desc):
                if t.startswith(LIBRARY) or t.startswith('[') and LIBRARY in t:
                    note(use.classes, t.lstrip('[').removeprefix('L').removesuffix(';'), info.name)
            if owner.startswith(LIBRARY):
                note(use.members, (kind, owner, name, desc, opcode in ('getstatic', 'putstatic', 'invokestatic')), info.name)
        for iface, name, desc in info.sam_uses:
            if iface.startswith(LIBRARY):
                note(use.sams, (iface, name, desc), info.name)
                note(use.classes, iface, info.name)
        for cls in info.instantiated:
            if cls.startswith(LIBRARY):
                note(use.instantiated, cls, info.name)
        for text in info.strings:
            if 'com.pockyl.diegesis' in text or 'com/pockyl/diegesis' in text:
                use.reflective.append((info.name, text))
    return use


class Library:
    """One Diegesis jar's classes, with JVM-style member resolution."""

    def __init__(self, path: Path):
        self.path = path
        self.classes = load_jar(path, LIBRARY)
        with zipfile.ZipFile(path) as z:
            text = z.read('META-INF/mods.toml').decode('utf-8') if 'META-INF/mods.toml' in z.namelist() else ''
        import tomllib
        mods = tomllib.loads(text).get('mods', []) if text else []
        self.version = next((m.get('version') for m in mods if m.get('modId') == 'diegesis'), '?')

    def supertypes(self, name: str):
        """Superclasses first, then all superinterfaces (breadth first); names outside the jar end the walk there."""
        seen, order, queue = set(), [], [name]
        while queue:
            current = queue.pop(0)
            if current in seen or current is None:
                continue
            seen.add(current)
            order.append(current)
            info = self.classes.get(current)
            if info:
                queue += ([info.super] if info.super else []) + info.interfaces
        return order

    def resolve(self, kind: str, owner: str, name: str, desc: str) -> tuple[str, int] | str | None:
        """(declaring class, access), 'external' when resolution reached a platform type, or None when missing."""
        table = 'fields' if kind == 'Field' else 'methods'
        for current in self.supertypes(owner):
            info = self.classes.get(current)
            if info is None:
                if current in ROOT_METHODS:
                    if table == 'methods' and (name, desc) in ROOT_METHODS[current]:
                        return 'external'
                elif current.startswith(PLATFORM_ROOTS):
                    return 'external'
                continue
            access = getattr(info, table).get((name, desc))
            if access is not None:
                return current, access
        return None

    def abstract_methods(self, name: str) -> dict[tuple[str, str], str]:
        """Abstract methods a concrete implementor of {@code name} must provide (defaults and implemented ones removed)."""
        abstract, concrete = {}, set()
        for current in self.supertypes(name):
            info = self.classes.get(current)
            if info is None:
                continue
            for key, access in info.methods.items():
                if key[0] in ('<init>', '<clinit>') or access & ACC_STATIC or access & ACC_PRIVATE:
                    continue
                if access & ACC_ABSTRACT:
                    abstract.setdefault(key, current)
                else:
                    concrete.add(key)
        return {k: v for k, v in abstract.items() if k not in concrete}

    def declared_callbacks(self, name: str) -> set[tuple[str, str]]:
        """Every instance method a library supertype declares (what an implementor can be called back through)."""
        out = set()
        for current in self.supertypes(name):
            info = self.classes.get(current)
            if info:
                out |= {k for k, a in info.methods.items() if k[0] not in ('<init>', '<clinit>') and not a & ACC_STATIC}
        return out


def check_isolation(use: Usage) -> list[str]:
    """Every Brewing class that names a Diegesis type is one of ISOLATED (or nested in one): the library is optional."""
    users = set(use.implementors)
    for table in (use.classes, use.members, use.sams, use.instantiated):
        for callers in table.values():
            users |= callers
    return [f'{name} names Diegesis types but is not one of the isolated library classes (Diegesis is optional: a game without '
            f'it would fail to load this class)' for name in sorted(users) if name.split('$', 1)[0] not in ISOLATED]


def check(own: dict[str, ClassInfo], use: Usage, library: Library, floor: Library | None) -> list[str]:
    problems = []
    for cls, callers in sorted(use.classes.items()):
        if not cls.startswith(API):
            problems.append(f'{cls} is outside com.pockyl.diegesis.api (used by {sorted(callers)})')
        info = library.classes.get(cls)
        if info is None:
            problems.append(f'class {cls} is missing (used by {sorted(callers)})')
        elif not info.access & ACC_PUBLIC:
            problems.append(f'class {cls} is not public')
    for (kind, owner, name, desc, static), callers in sorted(use.members.items()):
        found = library.resolve(kind, owner, name, desc)
        label = f'{owner}.{name}{desc}'
        if found is None:
            problems.append(f'{kind.lower()} {label} is missing (used by {sorted(callers)})')
        elif found != 'external':
            declaring, access = found
            if not access & ACC_PUBLIC:
                problems.append(f'{label} (declared in {declaring}) is not public')
            if bool(access & ACC_STATIC) != static:
                problems.append(f'{label} is {"static" if access & ACC_STATIC else "an instance member"} now; Brewing uses it as '
                                f'{"static" if static else "an instance member"}')
    for (iface, name, desc), callers in sorted(use.sams.items()):
        info = library.classes.get(iface)
        abstract = library.abstract_methods(iface) if info else {}
        if info is None or not info.access & ACC_INTERFACE:
            problems.append(f'functional interface {iface} is missing or not an interface (lambdas in {sorted(callers)})')
        elif (name, desc) not in abstract or len(abstract) != 1:
            problems.append(f'{iface} is no longer a functional interface with {name}{desc} (abstract: {sorted(abstract)})')
    for cls, callers in sorted(use.instantiated.items()):
        info = library.classes.get(cls)
        if info and info.access & (ACC_ABSTRACT | ACC_INTERFACE):
            problems.append(f'{cls} is abstract now; Brewing instantiates it ({sorted(callers)})')
    for brewing, supers in sorted(use.implementors.items()):
        mine = set()
        current = own.get(brewing)
        while current is not None:
            mine |= {k for k, a in current.methods.items() if not a & ACC_ABSTRACT}
            current = own.get(current.super) if current.super and current.super.startswith(OWN) else None
        for sup in supers:
            for key, where in sorted(library.abstract_methods(sup).items()):
                if key not in mine:
                    problems.append(f'{brewing} does not implement {where}.{key[0]}{key[1]} (AbstractMethodError when called)')
            if floor is not None:
                implemented_then = mine & floor.declared_callbacks(sup)
                for key in sorted(implemented_then - library.declared_callbacks(sup)):
                    problems.append(f'{brewing}.{key[0]}{key[1]} implemented {sup} at the API floor but the library no longer '
                                    'declares it: that callback would never be called')
    for caller, text in use.reflective:
        problems.append(f'{caller} names a Diegesis class in a string ({text!r}): reflection is not allowed')
    return problems


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('--jar', type=Path, required=True)
    parser.add_argument('--diegesis', type=Path, nargs='*', default=[])
    parser.add_argument('--fixtures', nargs='*', help='fixture roles to check against (from tools/compat-fixtures.json)')
    parser.add_argument('--floor', type=Path, help='the API floor (default: the compile fixture)')
    parser.add_argument('--json', type=Path)
    args = parser.parse_args(argv)
    import dependency_contract as contract
    manifest = contract.load_manifest()
    jars = list(args.diegesis)
    informational = set()
    if args.fixtures:
        for fixture in contract.select_fixtures(manifest, roles=args.fixtures):
            if fixture['modId'] == 'diegesis':
                path = contract.fetch_fixture(fixture)
                jars.append(path)
                if 'negative' in fixture.get('roles', []):
                    informational.add(path)
    floor_path = args.floor
    if floor_path is None:
        compile_fixture = next(f for f in manifest['fixtures'] if f['modId'] == 'diegesis' and 'compile' in f['roles'])
        floor_path = contract.fetch_fixture(compile_fixture)
    if not jars:
        parser.error('no Diegesis jars given (--diegesis or --fixtures)')
    own = load_jar(args.jar, OWN)
    use = collect(own)
    floor = Library(floor_path)
    callers = set().union(*use.members.values()) if use.members else set()
    print(f'{args.jar.name}: {len(use.members)} distinct field/method references to Diegesis from {len(callers)} classes, '
          f'{len(use.sams)} functional interfaces implemented by lambdas, {len(use.implementors)} classes implementing library types, '
          f'{len(use.classes)} library classes in all')
    isolation = check_isolation(use)
    print('  isolation: ' + ('OK, library types only in the isolated classes' if not isolation else f'{len(isolation)} problem(s)'))
    for p in isolation:
        print(f'    {p}')
    results, failed = {}, bool(isolation)
    for path in jars:
        library = Library(path)
        problems = check(own, use, library, floor)
        negative = path in informational
        results[library.version] = {'jar': path.name, 'sha256': contract.sha256_file(path), 'problems': problems,
                                    'informational': negative}
        print(f'  Diegesis {library.version} ({path.name}): ' + ('OK' if not problems else f'{len(problems)} problem(s)')
              + (' (negative fixture: informational, the loader refuses it anyway)' if negative else ''))
        for p in problems:
            print(f'    {p}')
        failed |= bool(problems) and not negative
    if args.json:
        args.json.parent.mkdir(parents=True, exist_ok=True)
        args.json.write_text(json.dumps({
            'jar': args.jar.name, 'jarSha256': contract.sha256_file(args.jar), 'floor': floor.version,
            'references': sorted(f'{k[0]} {k[1]}.{k[2]}{k[3]}{" static" if k[4] else ""}' for k in use.members),
            'callers': sorted(callers), 'functionalInterfaces': sorted(f'{k[0]}.{k[1]}{k[2]}' for k in use.sams),
            'implementors': use.implementors, 'isolation': isolation, 'results': results}, indent=2) + '\n')
    return 1 if failed else 0


if __name__ == '__main__':
    sys.exit(main())
