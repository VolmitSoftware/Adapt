"""ui:check:skill-page-locales-pack: the pack skill page in Russian, Dutch, Finnish and Japanese, read from the client's own
screen (the title component and every control's tooltip). Adapt picks a page's language per player (/adapt language
self), not from the client's language setting, so that is what each locale sets. A label in a script the pack can move
off the title line (Latin, Cyrillic) is drawn whole in the title; one it cannot move (Japanese) is left out of the title
and carried by the tooltip of the control it labels; no label is cut short with '..' (the pre-fix "Masterwork..").
The control is a skill page without the Masterworked mark, read in the same language."""
from __future__ import annotations

import re
import shutil
import time
import tomllib
from pathlib import Path

from proof_cases import CaseContext
from proof_ui_cases_g4 import open_menu, probe, start, sync
from proof_ui_checks import Check, case, chat, close, console, menu_slots, plain, shot

ROOT: Path = Path(__file__).resolve().parents[5]
BUNDLES: Path = ROOT / 'src/main/resources'
LOCALES: tuple[str, ...] = ('ru_RU', 'nl_NL', 'fi_FI', 'ja-JP')
MARKED: str = 'swords'
UNMARKED: str = 'axes'
LEVEL: int = 100
CUT: str = '..'
KEYS: dict[str, tuple[str, ...]] = {'masterworked': ('gui', 'masterwork', 'masterworked'), 'masterwork': ('gui', 'masterwork', 'masterwork'),
                                    'mutate': ('gui', 'pack', 'mutate'), 'level': ('gui', 'pack', 'level')}
# Scripts TextScripts.movable refuses: Hebrew, CJK punctuation, kana and ideographs, Hangul, full-width forms.
FIXED: re.Pattern[str] = re.compile('[֐-׿　-鿿가-힯豈-﫿＀-￯]')
PRIVATE_USE: re.Pattern[str] = re.compile('[-]')
# A list entry the page cut short to its cell (TitleComposer.lines ends an overflowing entry in '..'): the text after
# the last page glyph before the dots.
CUT_NAME: re.Pattern[str] = re.compile('([^\ue000-\uf8ff.]{1,40})\\.\\.')


def labels(locale: str) -> dict[str, str]:
    """The page labels of the locale's bundle, the level filled in."""
    with (BUNDLES / (locale + '.toml')).open('rb') as handle:
        bundle: dict = tomllib.load(handle)
    found: dict[str, str] = {}
    for name, path in KEYS.items():
        node: object = bundle.get('adapt', {})
        for part in path:
            node = node.get(part) if isinstance(node, dict) else None
        if isinstance(node, str):
            found[name] = node.replace('{level}', str(LEVEL))
    return found


def letters(text: str) -> str:
    """Text without spaces and the private-use glyphs of page art and pen shifts (the title joins lines with those)."""
    return PRIVATE_USE.sub('', plain(text)).replace(' ', '')


def tooltips(slots: list[dict]) -> list[str]:
    return [plain(line) for entry in slots if entry.get('item') for line in [entry.get('name'), *(entry.get('lore') or [])] if line]


def judge(title: str, slots: list[dict], wanted: dict[str, str], required: tuple[str, ...]) -> dict:
    """Where each label shows (title, tooltip or missing) and what is wrong with it. A label not required is judged only
    when the page shows it somewhere."""
    drawn: str = letters(title)
    tips: list[str] = tooltips(slots)
    places: dict[str, str] = {}
    problems: list[str] = []
    for name, label in wanted.items():
        whole: str = letters(label)
        if any(whole[:end] + CUT in drawn for end in range(2, len(whole))):
            problems.append(f'{name} {label!r} is cut short in the title: {drawn[:160]!r}')
    for name, label in wanted.items():
        in_title: bool = bool(letters(label)) and letters(label) in drawn
        in_tip: bool = any(label in line for line in tips)
        places[name] = 'title' if in_title else 'tooltip' if in_tip else 'missing'
        if not in_title and not in_tip and name not in required:
            continue
        if FIXED.search(label) is None:
            if not in_title:
                problems.append(f'{name} {label!r} is not drawn whole in the title')
        elif in_title:
            problems.append(f'{name} {label!r} is drawn in the title, whose line its script cannot leave')
        elif not in_tip:
            problems.append(f'{name} {label!r} is in neither the title nor a tooltip')
    return {'places': places, 'problems': problems, 'cuts': CUT_NAME.findall(plain(title))}


def install(ctx: CaseContext, check: Check) -> None:
    """The locale bundles into the server's Adapt language folder (the lane server cannot fetch them)."""
    folder: Path = Path(ctx.rcon.server_log).parents[1] / 'plugins' / 'Adapt' / 'languages'
    folder.mkdir(parents=True, exist_ok=True)
    for locale in LOCALES:
        shutil.copyfile(BUNDLES / (locale + '.toml'), folder / (locale + '.toml'))
    check.see('installed', sorted(path.name for path in folder.glob('*.toml')))
    time.sleep(5.0)


def page(ctx: CaseContext, check: Check, skill: str, label: str) -> dict | None:
    found: dict | None = open_menu(ctx, f'adapt gui target={skill}', label, check)
    if found is not None:
        time.sleep(0.6)
    return found


def read_page(ctx: CaseContext, check: Check, locale: str, wanted: dict[str, str]) -> dict | None:
    """The masterworked page once it shows the locale (its level label): the player's own language first, the server
    default when the player's choice does not take."""
    for attempt, scope in enumerate(('self', 'self', 'server', 'server')):
        close(ctx)
        if scope == 'self':
            chat(ctx, f'adapt language self {locale}')
        else:
            console(ctx, f'adapt language server {locale}')
        time.sleep(3.0)
        found: dict | None = page(ctx, check, MARKED, f'{locale}.{MARKED}.{attempt}')
        if found is not None and judge(str(found.get('title', '')), menu_slots(found), {'level': wanted['level']}, ('level',))['places']['level'] != 'missing':
            check.see(f'{locale}.scope', scope)
            return found
    return None


def page_facts(found: dict, result: dict, wanted: dict[str, str]) -> dict:
    runs: list[dict] = [{'text': plain(run.get('text'))[:60], 'font': run.get('font'), 'color': run.get('color')}
                        for run in found.get('titleRuns') or [] if any(letters(label) and letters(label) in letters(run.get('text', '')) for label in wanted.values())]
    return {'title': letters(str(found.get('title', '')))[:300], 'labels': wanted, 'places': result['places'], 'problems': result['problems'],
            'cutNames': result['cuts'], 'labelRuns': runs[:8], 'tooltips': [line for line in tooltips(menu_slots(found)) if any(label in line for label in wanted.values())][:12]}


@case('skill-page-locales-pack')
def skill_page_locales(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, 'pack')
    start(ctx, f'adapt set skill skill={MARKED} level={LEVEL} player={{actor}}', f'adapt set skill skill={UNMARKED} level={LEVEL} player={{actor}}')
    marked_shown: dict[str, bool] = {}
    unmarked_shown: dict[str, bool] = {}
    picture: str = ''
    try:
        install(ctx, check)
        check.see('masterwork', console(ctx, f'adapt masterwork skill={MARKED} player={{actor}}'))
        sync(ctx)
        held: object = check.see('masterworked', probe(ctx).get('skills', {}).get(MARKED, {}).get('masterworked'))
        check.expect(held is True, f'{MARKED} is not masterworked after /adapt masterwork')
        for locale in LOCALES:
            wanted: dict[str, str] = labels(locale)
            if not check.expect(set(wanted) == set(KEYS), f'{locale}: the bundle lacks labels {sorted(set(KEYS) - set(wanted))}'):
                continue
            found: dict | None = read_page(ctx, check, locale, wanted)
            if not check.expect(found is not None, f'{locale}: the {MARKED} page never showed the {locale} level label {wanted["level"]!r}'):
                continue
            result: dict = judge(str(found.get('title', '')), menu_slots(found), wanted, ('masterworked', 'mutate', 'level'))
            check.see(f'{locale}.{MARKED}', page_facts(found, result, wanted))
            picture = shot(ctx, f'skill-page-{locale}') or picture
            for problem in result['problems']:
                check.expect(False, f'{locale} {MARKED}: {problem}')
            marked_shown[locale] = result['places']['masterworked'] != 'missing'
            other: dict | None = page(ctx, check, UNMARKED, f'{locale}.{UNMARKED}')
            if not check.expect(other is not None, f'{locale}: the {UNMARKED} page did not open'):
                continue
            plain_page: dict = judge(str(other.get('title', '')), menu_slots(other), wanted, ('level',))
            check.see(f'{locale}.{UNMARKED}', page_facts(other, plain_page, wanted))
            for problem in plain_page['problems']:
                check.expect(False, f'{locale} {UNMARKED}: {problem}')
            unmarked_shown[locale] = plain_page['places']['masterworked'] != 'missing'
            close(ctx)
        check.expect(all(marked_shown.values()), f'a masterworked {MARKED} page lacks the Masterworked label: {marked_shown}')
        check.expect(not any(unmarked_shown.values()), f'the {UNMARKED} page shows a Masterworked label: {unmarked_shown}')
        check.control(f'the Masterworked mark ({UNMARKED} at level {LEVEL}, not masterworked, same language)', marked_shown, unmarked_shown,
                      'Masterworked label shown on the skill page (title or tooltip), per locale', setup_ok=held is True and len(marked_shown) == len(LOCALES))
        return check.result(screenshot=picture)
    finally:
        close(ctx)
        chat(ctx, 'adapt language self reset')
        console(ctx, 'adapt language server en_US', 'adapt unmasterwork all player={actor}')
