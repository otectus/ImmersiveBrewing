#!/usr/bin/env python3
"""Exports or verifies the Brewer's Notebook (Patchouli 1.20.1-85, i18n book) and its text in the five lang files.

  python3 tools/generate_book.py            # --check (default): compare exports, lang text and links; write nothing
  python3 tools/generate_book.py --write    # export the book JSON and write the book's keys into the lang files

Sources: tools/notebook/outline.py (structure and English), tools/notebook/<locale>.py (es_es, pt_br, ru_ru, zh_cn: every key
the English source has). The generator owns the lang keys starting with OWNED; all other keys stay hand-maintained.

--check also verifies: every Watch button names a lesson of client/guide/Lessons.java and every lesson has a name in every
locale; every workspace button names a NotebookScreen page; every $(l:...) link and every help topic in
client/guide/NotebookTopics.java names an existing entry; every spotlight and crafting page names a shipped item or recipe;
every $(k:...) names a key mapping the mod registers.

Writes:
  data/immersive_brewing/patchouli_books/brewers_notebook/book.json
  assets/immersive_brewing/patchouli_books/brewers_notebook/en_us/{categories,entries,templates}/...
  assets/immersive_brewing/lang/<locale>.json (the book's keys only)
"""
import argparse
import importlib
import json
import re
import sys
from collections import OrderedDict
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / 'tools' / 'notebook'))
import outline  # noqa: E402

RES = ROOT / 'src/main/resources'
DATA = RES / 'data/immersive_brewing/patchouli_books/brewers_notebook'
ASSETS = RES / 'assets/immersive_brewing/patchouli_books/brewers_notebook/en_us'
LANG = RES / 'assets/immersive_brewing/lang'
LOCALES = ['en_us', 'es_es', 'pt_br', 'ru_ru', 'zh_cn']
JAVA = ROOT / 'src/main/java/com/otectus/immersivebrewing'
NS = 'immersive_brewing'
OWNED = ('book.immersive_brewing.', 'lesson.immersive_brewing.', 'notebook.immersive_brewing.read.',
         'notebook.immersive_brewing.reference', 'immersive_brewing.ponder.')

TEMPLATES = {
    # card: (class, params)
    'keys_card': ('KeysCard', []),
    'quality_card': ('QualityCard', []),
    'server_card': ('ServerCard', ['topic']),
    'catalog_card': ('CatalogCard', []),
    'favorites_card': ('FavoritesCard', []),
    'journal_card': ('JournalCard', []),
    'pinned_card': ('PinnedCard', []),
    'compatibility_card': ('CompatibilityCard', []),
    'route_card': ('RouteCard', ['output']),
    'family_card': ('FamilyCard', ['family']),
    'reaction_card': ('ReactionCard', ['family']),
}


def dump(data):
    return (json.dumps(data, indent=2, ensure_ascii=False) + '\n').encode('utf-8')


def entry_key(path):
    return path.replace('/', '.')


def build():
    """Returns (files, english): the exported JSON files and every owned key with its English text."""
    files = OrderedDict()
    english = OrderedDict(outline.BOOK_TEXT)
    files[DATA / 'book.json'] = dump(outline.BOOK)
    for cat, (icon, sortnum, name, desc) in outline.CATEGORIES.items():
        nk, dk = 'book.immersive_brewing.category.' + cat, 'book.immersive_brewing.category.' + cat + '.description'
        english[nk], english[dk] = name, desc
        files[ASSETS / 'categories' / (cat + '.json')] = dump({'name': nk, 'description': dk, 'icon': icon, 'sortnum': sortnum})
    for path, (cat, icon, sortnum, title, pages) in outline.OUTLINE.items():
        tk = 'book.immersive_brewing.entry.' + entry_key(path)
        english[tk] = title
        out = []
        n = 0

        def text_key(text):
            nonlocal n
            key = 'book.immersive_brewing.%s.%d' % (entry_key(path), n)
            n += 1
            english[key] = text
            return key

        for page in pages:
            kind = page[0]
            if kind == 'text':
                out.append({'type': 'patchouli:text', 'text': text_key(page[1])})
            elif kind == 'spotlight':
                out.append({'type': 'patchouli:spotlight', 'item': page[1], 'text': text_key(page[2])})
            elif kind == 'crafting':
                out.append({'type': 'patchouli:crafting', 'recipe': page[1]})
            elif kind == 'card':
                entry = {'type': '%s:%s' % (NS, page[1])}
                entry.update(page[2])
                out.append(entry)
            elif kind == 'watch':
                out.append({'type': '%s:watch' % NS, 'lesson': page[1], 'entry': '%s:%s' % (NS, path), 'text': text_key(page[2])})
            elif kind == 'workspace':
                out.append({'type': '%s:workspace' % NS, 'page': page[1], 'text': text_key(page[2])})
        files[ASSETS / 'entries' / (path + '.json')] = dump({
            'name': tk, 'icon': icon, 'category': '%s:%s' % (NS, cat), 'sortnum': sortnum, 'pages': out})
    for template, (cls, params) in TEMPLATES.items():
        component = {'type': 'patchouli:custom', 'class': 'com.otectus.immersivebrewing.client.guide.' + cls, 'x': 0, 'y': 0}
        for p in params:
            component[p] = '#' + p
        files[ASSETS / 'templates' / (template + '.json')] = dump({'components': [component]})
    files[ASSETS / 'templates' / 'watch.json'] = dump({'components': [
        {'type': 'patchouli:custom', 'class': 'com.otectus.immersivebrewing.client.guide.WatchButton', 'x': 0, 'y': 0,
         'lesson': '#lesson', 'entry': '#entry'},
        {'type': 'patchouli:text', 'text': '#text', 'x': 0, 'y': 26, 'max_width': 116}]})
    files[ASSETS / 'templates' / 'workspace.json'] = dump({'components': [
        {'type': 'patchouli:custom', 'class': 'com.otectus.immersivebrewing.client.guide.WorkspaceButton', 'x': 0, 'y': 0,
         'workspace': '#page'},
        {'type': 'patchouli:text', 'text': '#text', 'x': 0, 'y': 26, 'max_width': 116}]})
    english.update(outline.CARD_TEXT)
    for fam, (name, how, over) in outline.FAMILY_TEXT.items():
        english['book.immersive_brewing.family.%s.name' % fam] = name
        english['book.immersive_brewing.family.%s.how' % fam] = how
        english['book.immersive_brewing.family.%s.over' % fam] = over
    for fam, (name, cue, treat, posture) in outline.REACTION_TEXT.items():
        english['book.immersive_brewing.reaction.%s.name' % fam] = name
        english['book.immersive_brewing.reaction.%s.cue' % fam] = cue
        english['book.immersive_brewing.reaction.%s.treat' % fam] = treat
        if posture:
            english['book.immersive_brewing.reaction.%s.posture' % fam] = posture
    for lesson, name in outline.LESSONS.items():
        english['lesson.immersive_brewing.' + lesson] = name
    for topic, (title, desc) in outline.PONDER_TOPICS.items():
        english['immersive_brewing.ponder.tag.%s' % topic] = title
        english['immersive_brewing.ponder.tag.%s.description' % topic] = desc
    for lesson, (title, captions) in outline.PONDER.items():
        english['immersive_brewing.ponder.%s.header' % lesson] = title
        english['immersive_brewing.ponder.tag.lesson/%s' % lesson] = title
        english['immersive_brewing.ponder.tag.lesson/%s.description' % lesson] = outline.CARD_TEXT['book.immersive_brewing.ponder.from_notebook']
        for n, text in enumerate(captions):
            english['immersive_brewing.ponder.shared.%s.%d' % (lesson, n)] = text
    return files, english


def page_count(pages):
    return sum(1 for p in pages if p[0] in ('text', 'spotlight', 'watch', 'workspace'))


def localized(module, problems):
    """A locale module's keys, derived exactly as build() derives the English ones (structure mismatches are reported)."""
    name = module.__name__
    out = dict(module.BOOK_TEXT)
    for cat in outline.CATEGORIES:
        if cat not in module.CATEGORIES:
            problems.append('%s: category %s missing' % (name, cat))
            continue
        cname, desc = module.CATEGORIES[cat]
        out['book.immersive_brewing.category.' + cat] = cname
        out['book.immersive_brewing.category.' + cat + '.description'] = desc
    for path, (_, _, _, _, pages) in outline.OUTLINE.items():
        key = entry_key(path)
        if path not in module.TITLES or path not in module.PAGES:
            problems.append('%s: entry %s missing' % (name, path))
            continue
        out['book.immersive_brewing.entry.' + key] = module.TITLES[path]
        texts = module.PAGES[path]
        if len(texts) != page_count(pages):
            problems.append('%s: entry %s has %d pages, English has %d' % (name, path, len(texts), page_count(pages)))
        for n, text in enumerate(texts):
            out['book.immersive_brewing.%s.%d' % (key, n)] = text
    out.update(module.CARD_TEXT)
    for fam, (fname, how, over) in module.FAMILY_TEXT.items():
        out['book.immersive_brewing.family.%s.name' % fam] = fname
        out['book.immersive_brewing.family.%s.how' % fam] = how
        out['book.immersive_brewing.family.%s.over' % fam] = over
    for fam, (rname, cue, treat, posture) in module.REACTION_TEXT.items():
        out['book.immersive_brewing.reaction.%s.name' % fam] = rname
        out['book.immersive_brewing.reaction.%s.cue' % fam] = cue
        out['book.immersive_brewing.reaction.%s.treat' % fam] = treat
        if posture:
            out['book.immersive_brewing.reaction.%s.posture' % fam] = posture
    for lesson, lname in module.LESSONS.items():
        out['lesson.immersive_brewing.' + lesson] = lname
    for topic, (title, desc) in module.PONDER_TOPICS.items():
        out['immersive_brewing.ponder.tag.%s' % topic] = title
        out['immersive_brewing.ponder.tag.%s.description' % topic] = desc
    for lesson, (title, captions) in module.PONDER.items():
        english = outline.PONDER.get(lesson, ('', []))[1]
        if len(captions) != len(english):
            problems.append('%s: lesson %s has %d captions, English has %d' % (name, lesson, len(captions), len(english)))
        out['immersive_brewing.ponder.%s.header' % lesson] = title
        out['immersive_brewing.ponder.tag.lesson/%s' % lesson] = title
        out['immersive_brewing.ponder.tag.lesson/%s.description' % lesson] = module.CARD_TEXT['book.immersive_brewing.ponder.from_notebook']
        for n, text in enumerate(captions):
            out['immersive_brewing.ponder.shared.%s.%d' % (lesson, n)] = text
    return out


def translations(english, problems):
    out = {'en_us': dict(english)}
    for locale in LOCALES[1:]:
        out[locale] = localized(importlib.import_module(locale), problems)
    return out


def placeholders(text):
    return sorted(re.findall(r'%(?:\d+\$)?[sd]', text))


def java_lessons():
    text = (JAVA / 'client/guide/Lessons.java').read_text(encoding='utf-8')
    return {m.group(1).lower() for m in re.finditer(r'^\s+([A-Z_]+)\("', text, re.M)}


def java_topics():
    path = JAVA / 'client/guide/NotebookTopics.java'
    if not path.exists():
        return set()
    return set(re.findall(r'"(\w+/\w+)"', path.read_text(encoding='utf-8')))


def key_mappings():
    names = set()
    for path in (JAVA / 'client').rglob('*.java'):
        text = path.read_text(encoding='utf-8')
        names.update('key.immersive_brewing.workshop.' + m for m in re.findall(r'key\("([a-z_]+)", GLFW', text))
        names.update(re.findall(r'"(key\.immersive_brewing\.[a-z_]+)"', text))
    return names


def check(files, english, langs):
    problems = []
    entries = set(outline.OUTLINE)
    for path, (_, _, _, _, pages) in outline.OUTLINE.items():
        for page in pages:
            if page[0] == 'watch' and page[1] not in outline.LESSONS:
                problems.append('%s: Watch names unknown lesson %s' % (path, page[1]))
            if page[0] == 'workspace' and page[1] not in outline.WORKSPACE_PAGES:
                problems.append('%s: workspace button names unknown page %s' % (path, page[1]))
            if page[0] == 'spotlight' and page[1].startswith(NS + ':'):
                item = page[1].split(':')[1]
                if not (RES / ('assets/%s/models/item/%s.json' % (NS, item))).exists():
                    problems.append('%s: spotlight item %s has no model' % (path, page[1]))
            if page[0] == 'crafting':
                rid = page[1].split(':')[1]
                if not (RES / ('data/%s/recipes/%s.json' % (NS, rid))).exists():
                    problems.append('%s: crafting page names missing recipe %s' % (path, page[1]))
            if page[0] == 'card' and page[1] not in TEMPLATES:
                problems.append('%s: unknown card %s' % (path, page[1]))
    if set(outline.PONDER) != set(outline.LESSONS):
        problems.append('PONDER captions %s do not match LESSONS' % sorted(set(outline.PONDER) ^ set(outline.LESSONS)))
    scenes = JAVA / 'client/compat/ponder/LessonScenes.java'
    if scenes.exists():
        text = scenes.read_text(encoding='utf-8')
        for lesson, (_, captions) in outline.PONDER.items():
            method = re.sub(r'_(\w)', lambda m: m.group(1).upper(), lesson)
            m = re.search(r'private static void %s\(SceneKit k\) \{(.*?)\n    \}' % method, text, re.S)
            if not m:
                problems.append('LessonScenes has no storyboard method %s' % method)
                continue
            used = [int(n) for n in re.findall(r'k\.(?:say|good|bad|note)\((\d+)', m.group(1))]
            # A loop that shows a range of captions says so: /* captions 0..8 */
            for a, b in re.findall(r'/\* captions (\d+)\.\.(\d+) \*/', m.group(1)):
                used += list(range(int(a), int(b) + 1))
            for n in used:
                if n >= len(captions):
                    problems.append('%s uses caption %d of %d' % (lesson, n, len(captions)))
            for n in range(len(captions)):
                if n not in used:
                    problems.append('%s never shows caption %d' % (lesson, n))
    java = java_lessons()
    if java != set(outline.LESSONS):
        problems.append('Lessons.java %s does not match the outline\'s lessons %s' % (sorted(java), sorted(outline.LESSONS)))
    for topic in sorted(java_topics() - entries):
        problems.append('NotebookTopics links to missing entry %s' % topic)
    mappings = key_mappings()
    for key, text in english.items():
        for link in re.findall(r'\$\(l:immersive_brewing:([a-z_/]+)\)', text):
            if link not in entries:
                problems.append('%s links to missing entry %s' % (key, link))
        for k in re.findall(r'\$\(k:([a-z_.]+)\)', text):
            if k not in mappings:
                problems.append('%s names unknown key mapping %s' % (key, k))
    for locale in LOCALES:
        table = langs[locale]
        for key, text in english.items():
            if key not in table:
                problems.append('%s: missing %s' % (locale, key))
            elif placeholders(table[key]) != placeholders(text):
                problems.append('%s: placeholders differ in %s' % (locale, key))
            elif locale != 'en_us' and len(re.findall(r'\$\(', table[key])) != len(re.findall(r'\$\(', text)):
                problems.append('%s: formatting codes differ in %s' % (locale, key))
        for key in table:
            if key not in english:
                problems.append('%s: key %s is not in the English source' % (locale, key))
    return problems


def merged_lang(locale, owned):
    """The lang file with the book's keys replaced: hand-maintained keys keep their order, the book's follow, sorted."""
    path = LANG / (locale + '.json')
    current = json.loads(path.read_text(encoding='utf-8'), object_pairs_hook=OrderedDict)
    out = OrderedDict((k, v) for k, v in current.items() if not k.startswith(OWNED))
    for k in sorted(owned):
        out[k] = owned[k]
    return dump(out)


def main():
    parser = argparse.ArgumentParser()
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument('--write', action='store_true')
    mode.add_argument('--check', action='store_true')
    args = parser.parse_args()
    files, english = build()
    structure = []
    langs = translations(english, structure)
    problems = structure + check(files, english, langs)
    if problems:
        print('notebook problems:')
        for p in problems[:200]:
            print('  ' + p)
        if len(problems) > 200:
            print('  ... and %d more' % (len(problems) - 200))
        return 1
    lang_files = {LANG / (locale + '.json'): merged_lang(locale, langs[locale]) for locale in LOCALES}
    if args.write:
        for path, data in list(files.items()) + list(lang_files.items()):
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
        for folder in (ASSETS / 'entries', ASSETS / 'categories', ASSETS / 'templates'):
            for path in folder.rglob('*.json'):
                if path not in files:
                    path.unlink()
        print('wrote %d notebook files and %d keys in %d locales' % (len(files), len(english), len(LOCALES)))
        return 0
    stale = []
    for path, data in list(files.items()) + list(lang_files.items()):
        if not path.exists() or path.read_bytes() != data:
            stale.append('stale: %s (run tools/generate_book.py --write)' % path.relative_to(ROOT))
    for folder in (ASSETS / 'entries', ASSETS / 'categories', ASSETS / 'templates'):
        for path in folder.rglob('*.json') if folder.exists() else []:
            if path not in files:
                stale.append('not generated: %s' % path.relative_to(ROOT))
    if stale:
        print('\n'.join(stale))
        return 1
    print('notebook up to date (%d files, %d keys in %d locales)' % (len(files), len(english), len(LOCALES)))
    return 0


if __name__ == '__main__':
    sys.exit(main())
