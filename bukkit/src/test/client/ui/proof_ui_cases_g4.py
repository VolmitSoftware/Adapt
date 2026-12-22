"""ui:check cases of group g4: refusal and readout lines on the pack and native HUD, the pack page notice, the Mutate
lead pick on every surface, the Scholar picker, Masteries offered on a server without spears and the Ranged capstone.
A pack viewer's HUD is one composed action bar line (PackHudPort): the pack's glyph runs around the text. The native
HUD reports its model in the UiProbe tree under 'hud'."""
from __future__ import annotations

import json
import re
import time
from pathlib import Path

import proof_bridge as pb
from proof_cases import CaseContext, leaf_find, leaf_trees
from proof_ui_checks import (Check, attack, case, chat, close, console, learn, look, look_at, menu_slots, named, operator,
                             ordinary, plain, position, screen, shot, sneak, summary, title, ui, wait_container, wait_ui,
                             widget, widgets)

ROOT: Path = Path(__file__).resolve().parents[5]
LANG: Path = ROOT / 'content/src/main/resources/adapt/lang/en_US.toml'
LAYOUT: Path = ROOT / 'core/src/main/resources/art/arcane/adapt/pack/layout/layout.json'
GLYPHS: re.Pattern[str] = re.compile('[-]')
RESET: tuple[str, ...] = ('adapt unmasterwork all player={actor}', 'adapt unmutate all player={actor}', 'adapt clear knowledge player={actor}',
                          'adapt set skill skill=all level=0 player={actor}', 'adapt debug mode enabled=false player={actor}')
PICKS: tuple[str, ...] = ('Agility', 'Architect', 'Axes', 'Blocking', 'Brewing')
SIXTH: str = 'Chronos'
CARRIERS: tuple[str, ...] = ('impale_pin', 'charge_lance')


# Shared ---------------------------------------------------------------------------------------------------------------

def surface_of(entry: dict) -> str:
    return str(entry.get('surface') or entry['id'].rsplit('-', 1)[1])


def start(ctx: CaseContext, *commands: str) -> None:
    """Arena, empty inventory, survival with food kept, Adapt progress reset, hotbar slot 1, looking level south."""
    close(ctx)
    ordinary(ctx)
    ctx.stage.set('arena')
    console(ctx, 'clear {actor}', 'difficulty peaceful', 'gamemode survival {actor}', 'effect clear {actor}', *RESET, *commands)
    ctx.session.op('key', name='1', mods=[], action='tap')
    look(ctx, 0.0, 0.0)


def hotbar(ctx: CaseContext, number: int) -> None:
    ctx.session.op('key', name=str(number), mods=[], action='tap')
    time.sleep(0.3)


def proof(ctx: CaseContext, subcommand: str, *arguments: str) -> dict:
    ordinary(ctx)
    reply: dict | None = pb.proof(ctx.rcon, subcommand, ctx.actor, *arguments)
    if reply is None:
        raise RuntimeError('proof ' + subcommand + ' gave no reply')
    return reply


def sync(ctx: CaseContext) -> None:
    ordinary(ctx)
    console(ctx, 'adaptqa demo sync {actor}')
    time.sleep(1.0)


def probe(ctx: CaseContext) -> dict:
    ordinary(ctx)
    return pb.proof_probe(ctx.rcon, ctx.actor) or {}


def clear_events(ctx: CaseContext) -> None:
    ctx.session.clear_events()


def bar_events(ctx: CaseContext) -> list[dict]:
    return list(ctx.session.state().get('events', {}).get('actionbar', []))


def bar_texts(ctx: CaseContext) -> list[str]:
    return [str(event.get('text', '')) for event in bar_events(ctx)]


def hud_model(ctx: CaseContext) -> dict:
    hud: object = ui(ctx).get('hud')
    if not isinstance(hud, dict):
        return {}
    model: object = hud.get('model')
    return model if isinstance(model, dict) else hud


def wait_bar(ctx: CaseContext, needle: str, timeout: float = 5.0) -> list[str]:
    deadline: float = time.monotonic() + timeout
    while time.monotonic() < deadline:
        found: list[str] = [text for text in bar_texts(ctx) if needle in text]
        if found:
            return found
        time.sleep(0.2)
    return []


def wait_hud(ctx: CaseContext, key: str, needle: str, timeout: float = 5.0) -> list[dict]:
    deadline: float = time.monotonic() + timeout
    while time.monotonic() < deadline:
        found: list[dict] = [entry for entry in hud_model(ctx).get(key, []) if needle in json.dumps(entry, ensure_ascii=False)]
        if found:
            return found
        time.sleep(0.2)
    return []


def gaps(events: list[dict], needle: str) -> list[int]:
    """Milliseconds between consecutive action bar events from the first that shows needle."""
    times: list[int] = [int(event.get('time', 0)) for event in events]
    first: int = next((index for index, event in enumerate(events) if needle in str(event.get('text', ''))), len(events))
    shown: list[int] = times[first:]
    return [after - before for before, after in zip(shown, shown[1:])]


def open_menu(ctx: CaseContext, command: str, label: str, check: Check) -> dict | None:
    found: dict | None = None
    for _ in range(2):
        close(ctx)
        operator(ctx)
        chat(ctx, command)
        found = wait_container(ctx, 10.0)
        if found is not None:
            break
        check.see('retry:' + label, {'screen': screen(ctx).get('class'), 'title': title(screen(ctx))})
    check.expect(found is not None, f'{label}: /{command} opened no menu')
    return found


def find_paged(ctx: CaseContext, found: dict, pattern: str, pages: int = 6) -> tuple[dict, dict | None]:
    """The menu slot named pattern, turning the menu's pages forward (chest footer column 5, pack slot 87)."""
    for _ in range(pages):
        hit: dict | None = named(found, pattern)
        if hit is not None:
            return found, hit
        turn: dict | None = next_page(found)
        if turn is None:
            return found, None
        before: str = json.dumps(summary(found)['slots'])
        found = click(ctx, turn)
        if json.dumps(summary(found)['slots']) == before:
            return found, None
    return found, named(found, pattern)


def next_page(found: dict) -> dict | None:
    rows: int = len(menu_slots(found)) // 9
    chest: int = (rows - 1) * 9 + 5
    for index in (chest, 87):
        entry: dict | None = next((slot for slot in found.get('slots', []) if int(slot.get('index', -1)) == index and slot.get('item')), None)
        if entry is not None and (index == 87 or re.search(r'next|>>|→', plain(entry.get('name')), re.IGNORECASE)):
            return entry
    return None


def click(ctx: CaseContext, entry: dict, button: str = 'left', mods: list[str] | None = None) -> dict:
    ctx.session.op('click', x=entry['x'], y=entry['y'], button=button, mods=mods or [], count=1)
    time.sleep(1.0)
    return screen(ctx)


def needs(texts: list[str]) -> list[str]:
    return sorted({plain(GLYPHS.sub('', text)).strip() for text in texts if 'Needs' in text})


def has_glyphs(text: str) -> bool:
    return bool(GLYPHS.search(text))


def layout_slots(name: str) -> set[int]:
    found: set[int] = set()
    for references in json.loads(LAYOUT.read_text())['screens'][name]['slots'].values():
        for reference in references:
            area, number = reference.split(':')
            found.add(int(number) + (54 if area == 'lower' else 0))
    return found


def adaptation_names(skill: str) -> list[str]:
    names: list[str] = []
    section: str = ''
    for line in LANG.read_text().splitlines():
        header: re.Match[str] | None = re.match(r'\[([^\]]+)\]', line)
        if header:
            section = header.group(1)
            continue
        value: re.Match[str] | None = re.match(r'name\s*=\s*"(.*)"', line)
        if value and section.startswith(skill + '.') and section.count('.') == 1:
            names.append(value.group(1))
    return names


# Native pages ---------------------------------------------------------------------------------------------------------

def press(ctx: CaseContext, found: dict) -> None:
    pb.press(ctx.adapter, found)


def open_skills(ctx: CaseContext) -> dict | None:
    close(ctx)
    ctx.adapter.command('keybind', name='key.adapt.open_skills')
    return wait_ui(ctx, lambda tree: tree.get('screen') == 'adapt-skills', 10.0)


def open_masterwork(ctx: CaseContext, skill: str) -> dict | None:
    skills: dict | None = open_skills(ctx)
    tile: dict | None = None if skills is None else widget(skills, 'skill:adapt:' + skill)
    if tile is None:
        return None
    press(ctx, tile)
    page: dict | None = wait_ui(ctx, lambda tree: tree.get('screen') == 'adapt-skill' and widget(tree, 'action:masterwork') is not None, 10.0)
    if page is None:
        return None
    press(ctx, widget(page, 'action:masterwork'))
    return wait_ui(ctx, lambda tree: tree.get('screen') == 'adapt-masterwork' and widget(tree, 'masterwork:foot') is not None, 10.0)


def card_button(ctx: CaseContext, card: str) -> tuple[dict, dict | None]:
    """The card's button, whichever id suffix this build gives it (':action' or ':buy')."""
    return leaf_find(ctx, re.escape(card) + ':(action|buy)')


def first_leaf(ctx: CaseContext, tree: dict) -> dict:
    """The client reopens a page on the leaf it was last turned to; turn back to the first."""
    for _ in range(int(tree.get('state', {}).get('leaves') or 1) + 1):
        button: dict | None = pb.find(tree, 'leaf:previous')
        if button is None or not button.get('enabled', True):
            break
        leaf: str = str(tree.get('state', {}).get('leaf', ''))
        pb.press(ctx.adapter, button)
        tree = pb.wait_tree(ctx.adapter, lambda moved, was=leaf: str(moved.get('state', {}).get('leaf', '')) != was, 'the previous Masterwork leaf', 5)
    return tree


def all_ids(ctx: CaseContext, tree: dict) -> list[str]:
    return sorted({str(found.get('id')) for page in leaf_trees(ctx, first_leaf(ctx, tree)) for found in pb.widgets(page)})


def brief(found: dict | None) -> dict | None:
    return None if found is None else {key: found.get(key) for key in ('id', 'kind', 'label', 'enabled', 'state')}


# HUD refusal ----------------------------------------------------------------------------------------------------------

def recall_setup(ctx: CaseContext, learned: bool = True) -> None:
    start(ctx, 'effect give {actor} minecraft:saturation 600 10 true', 'kill @e[type=minecraft:wolf]',
          'adapt set adaptation adaptation=adapt:tame/beast_recall level=0 force=true player={actor}',
          'item replace entity {actor} hotbar.0 with minecraft:lead', 'item replace entity {actor} hotbar.1 with minecraft:iron_shovel')
    if learned:
        learn(ctx, 'adapt:tame/beast_recall', 1)
    sync(ctx)


def recall_refusals(ctx: CaseContext, native: bool) -> list[str]:
    """The "No pet to recall" lines one sneak + lead right-click shows: native HUD notices, else action bar lines."""
    clear_events(ctx)
    recall_gesture(ctx)
    if native:
        return [str(notice.get('text')) for notice in wait_hud(ctx, 'notices', 'No pet to recall', 3.0)]
    time.sleep(1.5)
    return [plain(GLYPHS.sub('', text)).strip() for text in bar_texts(ctx) if 'No pet to recall' in text]


def recall_gesture(ctx: CaseContext) -> None:
    hotbar(ctx, 1)
    look(ctx, 0.0, -90.0)
    sneak(ctx, True)
    ctx.session.op('press-action', action='use')
    time.sleep(0.15)
    ctx.session.op('press-action', action='use')
    time.sleep(0.4)
    sneak(ctx, False)


@case('hud-refusal-pack')
def hud_refusal_pack(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, 'pack')
    recall_setup(ctx, learned=False)
    without: list[str] = recall_refusals(ctx, False)
    recall_setup(ctx)
    check.control('Beast Recall not learned', recall_refusals(ctx, False)[:1], without[:1])
    time.sleep(2.8)
    clear_events(ctx)
    recall_gesture(ctx)
    time.sleep(3.2)
    events: list[dict] = bar_events(ctx)
    shown: list[str] = [str(event.get('text', '')) for event in events if 'No pet to recall' in str(event.get('text', ''))]
    check.see('events', [{'time': event.get('time'), 'text': event.get('text')} for event in events][-12:])
    check.expect(bool(shown), 'no action bar event carried "No pet to recall"')
    check.expect(all(has_glyphs(text) for text in shown), 'the refusal reached the action bar as bare text, not the composed pack HUD line')
    first: int = next((index for index, event in enumerate(events) if 'No pet to recall' in str(event.get('text', ''))), len(events))
    shown_at: int = int(events[first].get('time', 0)) if first < len(events) else 0
    check.expect(not any(str(event.get('text', '')).strip() == '' and int(event.get('time', 0)) - shown_at < 2400 for event in events[first:]),
                 'a blank action bar line cleared the refusal before its 2.5 s')
    spacing: list[int] = gaps(events, 'No pet to recall')
    check.see('gapsMs', spacing)
    check.expect(all(gap <= 1700 for gap in spacing), f'the HUD line paused longer than the 1.5 s keep-alive: {spacing}')
    picture: str = shot(ctx, 'hud-refusal-pack')
    # The refusal while the corner shows an xp line.
    clear_events(ctx)
    recall_gesture(ctx)
    hotbar(ctx, 2)
    look(ctx, 0.0, 90.0)
    ctx.session.hold('attack', True, 12)
    time.sleep(1.0)
    texts: list[str] = bar_texts(ctx)
    check.see('xpCase', texts[-8:])
    together: list[str] = [text for text in texts if 'No pet to recall' in text and re.search(r'Lv\s*\d+|\d+\s*/\s*\d+|\+\d', text)]
    check.expect(bool(together), 'no HUD line carried the refusal next to the xp line')
    return check.result(screenshot=picture)


@case('hud-refusal-native')
def hud_refusal_native(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, 'native')
    recall_setup(ctx, learned=False)
    without: list[str] = recall_refusals(ctx, True)
    recall_setup(ctx)
    learn(ctx, 'adapt:nether/lava_walker', 1)
    sync(ctx)
    time.sleep(2.8)
    clear_events(ctx)
    recall_gesture(ctx)
    notices: list[dict] = wait_hud(ctx, 'notices', 'No pet to recall')
    check.see('plain.notices', notices)
    check.expect(bool(notices), 'the native HUD model has no notice "No pet to recall"')
    check.control('Beast Recall not learned', [str(notice.get('text')) for notice in notices][:1], without[:1])
    check.expect(not any('No pet to recall' in text for text in bar_texts(ctx)), 'the refusal also went to the vanilla action bar')
    # A recall that lands starts a 21 s cooldown glyph; Lava Walker refuses while it runs.
    raw: str = ctx.rcon.lenient(f'data get entity {ctx.actor} UUID')
    numbers: list[str] = re.findall(r'-?\d+', raw.split(':', 1)[-1])[-4:]
    x, y, z = position(ctx)
    console(ctx, f'summon minecraft:wolf {x + 0.5} {y} {z + 6.5} {{Owner:[I;{",".join(numbers)}],Sitting:0b,Tags:["qa_pet"]}}')
    time.sleep(1.0)
    recall_gesture(ctx)
    statuses: list[dict] = wait_hud(ctx, 'statuses', 'COOLDOWN', 6.0)
    check.see('glyph.statuses', statuses)
    check.expect(bool(statuses), 'a landed Beast Recall showed no COOLDOWN glyph')
    console(ctx, 'kill @e[tag=qa_pet]', 'effect clear {actor}', 'difficulty easy', 'effect give {actor} minecraft:fire_resistance 60 0 true',
            'effect give {actor} minecraft:hunger 8 255 true')
    deadline: float = time.monotonic() + 10.0
    food: object = None
    while time.monotonic() < deadline:
        food = probe(ctx).get('food')
        if food == 0:
            break
        time.sleep(0.5)
    check.see('food', food)
    x, y, z = position(ctx)
    console(ctx, f'fill {x - 1} {y - 1} {z + 1} {x + 1} {y - 1} {z + 4} minecraft:lava')
    clear_events(ctx)
    look(ctx, 0.0, 0.0)
    ctx.session.hold('forward', True, 15)
    hungry: list[dict] = wait_hud(ctx, 'notices', 'Too hungry', 6.0)
    model: dict = hud_model(ctx)
    check.see('glyph.notices', hungry)
    check.see('glyph.model', {key: model.get(key) for key in ('notices', 'statuses')})
    check.expect(bool(hungry), 'no native notice "Too hungry for lava" while on lava without food')
    check.expect(any(status.get('glyph') == 'COOLDOWN' for status in model.get('statuses', [])),
                 'the cooldown glyph was gone when the refusal showed')
    check.expect(not any('Too hungry' in text for text in bar_texts(ctx)), 'the lava refusal also went to the vanilla action bar')
    picture: str = shot(ctx, 'hud-refusal-native')
    console(ctx, 'difficulty peaceful', 'effect clear {actor}')
    return check.result(screenshot=picture)


# Scout's Hatchet ------------------------------------------------------------------------------------------------------

@case('hud-scouts-hatchet-readout')
def scouts_hatchet(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, surface_of(entry))
    start(ctx, 'effect give {actor} minecraft:saturation 600 10 true', 'adapt set skill skill=axes level=60 player={actor}',
          'adapt set skill skill=discovery level=60 player={actor}', 'item replace entity {actor} hotbar.0 with minecraft:iron_axe',
          'difficulty easy', 'kill @e[tag=qa_scout]')
    check.see('mutate', proof(ctx, 'mutate', 'axes', 'discovery'))
    check.see('worldsplitter', learn(ctx, 'adapt:axes/upgrade/worldsplitter', 1).get('level'))
    sync(ctx)
    x, y, z = position(ctx)
    health: str = 'attributes:[{id:"minecraft:max_health",base:200d}],Health:200f'
    console(ctx, f'summon minecraft:husk {x + 0.5} {y} {z + 8.5} {{NoAI:1b,PersistenceRequired:1b,Silent:1b,Tags:["qa_scout"],{health}}}',
            f'summon minecraft:cow {x - 5.5} {y} {z + 6.5} {{NoAI:1b,PersistenceRequired:1b,Silent:1b,Tags:["qa_scout","qa_cow"],{health}}}')
    time.sleep(1.0)
    clear_events(ctx)
    hotbar(ctx, 1)
    look_at(ctx, (x + 0.5, y + 1.2, z + 8.5))
    attack(ctx)
    without: list[str] = readout_subjects(wait_bar(ctx, 'Husk |', 4.0))
    check.see('signature', learn(ctx, 'adapt:mutated/axes/adapt/discovery/second', 1).get('level'))
    sync(ctx)
    console(ctx, 'item replace entity {actor} hotbar.0 with minecraft:iron_axe')
    time.sleep(2.0)
    clear_events(ctx)
    hotbar(ctx, 1)
    check.see('aimHusk', look_at(ctx, (x + 0.5, y + 1.2, z + 8.5)))
    attack(ctx)
    first: list[str] = wait_bar(ctx, 'Husk', 4.0)
    check.control("Scout's Hatchet not learned (Worldsplitter throw only)", readout_subjects(first), without)
    check.see('husk', first[-3:])
    check.expect(bool(first), 'no readout line for the husk after the axe hit it')
    check.expect(any('❤' in text and 'armor' in text and re.search(r'\b8 S\b', plain(text)) for text in first),
                 'husk readout lacks health, armor or "8 S"')
    if check.surface == 'pack':
        check.expect(all(has_glyphs(text) for text in first), 'the readout reached the action bar as bare text, not the pack HUD line')
    console(ctx, 'execute as @e[type=minecraft:husk,tag=qa_scout] at @s run tp @s ~ ~ ~4')
    moved: list[str] = wait_bar(ctx, '12 S', 3.0)
    check.see('moved', moved[-2:])
    check.expect(bool(moved), 'the readout did not follow the husk to 12 blocks')
    time.sleep(1.5)
    console(ctx, 'item replace entity {actor} hotbar.0 with minecraft:iron_axe')
    look_at(ctx, (x - 5.5, y + 0.8, z + 6.5))
    clear_events(ctx)
    attack(ctx)
    cow: list[str] = wait_bar(ctx, 'Cow', 4.0)
    time.sleep(2.0)
    later: list[str] = [plain(text) for text in bar_texts(ctx)]
    check.see('cow', cow[-2:])
    check.see('afterCow', later[-10:])
    check.expect(bool(cow), 'no readout line for the cow after the second hit')
    check.expect(any('Cow' in text and 'armor' not in text for text in cow), 'cow readout shows an armor segment with no armor')
    check.see('alternating', any('Husk' in text for text in later) and any('Cow' in text for text in later))
    picture: str = shot(ctx, 'scouts-hatchet-' + check.surface)
    console(ctx, 'kill @e[tag=qa_scout]', 'difficulty peaceful')
    return check.result(screenshot=picture)


def readout_subjects(texts: list[str]) -> list[str]:
    """The creature each Scout's Hatchet readout line names, once each."""
    return sorted({plain(GLYPHS.sub('', text)).split('|', 1)[0].strip() for text in texts if '|' in text})


# Pack page notice -----------------------------------------------------------------------------------------------------

@case('hud-pack-screen-notice')
def pack_screen_notice(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, 'pack')
    start(ctx, 'adapt set skill skill=herbalism level=40 player={actor}')
    time.sleep(1.0)
    console(ctx, 'adapt clear knowledge player={actor}')
    sync(ctx)
    check.see('knowledge', probe(ctx).get('skills', {}).get('herbalism', {}).get('knowledge'))
    found: dict | None = open_menu(ctx, 'adapt gui target=herbalism', 'herbalism', check)
    if found is None:
        return check.result()
    check.see('page', summary(found))
    page_title: str = title(found)
    names: list[str] = adaptation_names('herbalism')
    controls: set[int] = layout_slots('skill')
    cells: list[dict] = [slot for slot in menu_slots(found) if slot.get('item') and int(slot['index']) not in controls
                         and any(plain(slot.get('name')).strip().startswith(name) for name in names)]
    check.see('cells', [plain(cell.get('name')) for cell in cells][:8])
    check.expect(bool(cells), 'no adaptation cell found on the pack Herbalism page')
    distinct: list[dict] = list({plain(cell.get('name')): cell for cell in reversed(cells)}.values())[::-1]
    clear_events(ctx)
    notices: list[str] = []
    for cell in distinct[:3]:
        after: dict = click(ctx, cell, 'left', ['shift'])
        check.see('after:' + plain(cell.get('name')), title(after)[:120])
        check.expect(title(after) == page_title, f'shift-click on {plain(cell.get("name"))} changed the page')
    time.sleep(0.6)
    notices = [text for text in bar_texts(ctx) if 'Needs' in text]
    check.see('notices', notices[-6:])
    check.expect(any(re.search(r'Needs \d+ more (Knowledge|Power)', plain(text)) for text in notices), 'no "Needs N more" notice')
    check.expect(all(has_glyphs(text) for text in notices), 'the notice reached the action bar as bare text, not the pack HUD line')
    positive: list[str] = needs(notices)
    console(ctx, 'adapt add knowledge herbalism 400 player={actor}')
    sync(ctx)
    again: dict | None = open_menu(ctx, 'adapt gui target=herbalism', 'herbalism-control', check)
    negative: list[str] = []
    if again is not None:
        clear_events(ctx)
        for cell in distinct[:3]:
            target: dict | None = named(screen(ctx), '^' + re.escape(plain(cell.get('name')).strip()))
            if target is not None:
                click(ctx, target, 'left', ['shift'])
        time.sleep(0.6)
        negative = needs(bar_texts(ctx))
    check.control('Knowledge to afford the adaptations', positive, negative)
    picture: str = shot(ctx, 'pack-screen-notice')
    return check.result(screenshot=picture)


# Mutate leads ---------------------------------------------------------------------------------------------------------

def leads_setup(ctx: CaseContext) -> None:
    start(ctx, 'adapt set skill skill=chronos level=60 player={actor}', 'adapt set skill skill=hunter level=60 player={actor}')
    sync(ctx)


def is_screen(name: str) -> object:
    return lambda tree: tree.get('screen') == name


@case('F-mutate-leads-native')
def mutate_leads_native(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, 'native')
    leads_setup(ctx)
    close(ctx)
    chat(ctx, '/adapt mutate')
    tree: dict | None = wait_ui(ctx, is_screen('adapt-mutate-leads'), 10.0)
    if not check.expect(tree is not None, '/adapt mutate opened no adapt-mutate-leads page: ' + str(ui(ctx).get('screen'))):
        return check.result()
    rows: list[dict] = widgets(tree, r'^lead:')
    check.see('title', tree.get('title'))
    check.see('state', tree.get('state'))
    check.see('rows', [brief(row) for row in rows])
    check.see('crumb', brief(widget(tree, 'crumb')))
    check.expect(tree.get('title') == 'Mutate', f'title {tree.get("title")!r}, wanted Mutate')
    chronos: dict | None = widget(tree, 'lead:adapt:chronos')
    check.expect(chronos is not None and chronos.get('label') == 'Chronos', 'no lead:adapt:chronos row labelled Chronos')
    check.expect(widget(tree, 'lead:adapt:hunter') is not None, 'no lead:adapt:hunter row')
    check.expect(chronos is not None and chronos.get('state', {}).get('level') == 'Level 60', 'Chronos row does not read Level 60')
    picture: str = shot(ctx, 'mutate-leads-native')
    if chronos is not None:
        press(ctx, chronos)
        spread: dict | None = wait_ui(ctx, is_screen('adapt-mutate'), 8.0)
        check.see('spread', None if spread is None else {'parent': brief(widget(spread, 'parent:lead')),
                                                         'candidates': [found.get('id') for found in widgets(spread, r'^candidates:')][:10]})
        check.expect(spread is not None and 'Chronos' in str((widget(spread, 'parent:lead') or {}).get('label')),
                     'clicking the Chronos line did not open its spread')
        check.expect(spread is not None and bool(widgets(spread, r'^candidates:')), 'the spread shows no partner grid')
    close(ctx)
    chat(ctx, '/adapt mutate')
    tree = wait_ui(ctx, is_screen('adapt-mutate-leads'), 8.0)
    focused: object = None
    if tree is not None:
        for _ in range(12):
            ctx.session.op('key', name='tab', mods=[], action='tap')
            time.sleep(0.25)
            focused = ui(ctx).get('focused')
            if str(focused).startswith('lead:'):
                break
        check.see('tabFocus', focused)
        check.expect(str(focused).startswith('lead:'), 'Tab never focused a lead line')
        ctx.session.op('key', name='enter', mods=[], action='tap')
        check.expect(wait_ui(ctx, is_screen('adapt-mutate'), 6.0) is not None, 'Enter on a focused lead line did not open the spread')
    close(ctx)
    chat(ctx, '/adapt mutate')
    if wait_ui(ctx, is_screen('adapt-mutate-leads'), 8.0) is not None:
        ctx.session.op('key', name='escape', mods=[], action='tap')
        back: dict | None = wait_ui(ctx, is_screen('adapt-skills'), 6.0)
        check.see('escape', ui(ctx).get('screen'))
        check.expect(back is not None, 'Escape on the lead page did not return to the Skills page')
    close(ctx)
    console(ctx, 'adapt set skill skill=all level=0 player={actor}')
    sync(ctx)
    chat(ctx, '/adapt mutate')
    empty: dict | None = wait_ui(ctx, is_screen('adapt-mutate-leads'), 8.0)
    check.see('empty', None if empty is None else {'state': empty.get('state'), 'label': brief(widget(empty, 'leads:empty'))})
    check.expect(empty is not None and (widget(empty, 'leads:empty') or {}).get('label') == 'No skill can lead a mutation yet',
                 'with no eligible skill the page does not read "No skill can lead a mutation yet"')
    check.control('no skill at level 15 or more', sorted(str(row.get('id')) for row in rows),
                  [] if empty is None else sorted(str(row.get('id')) for row in widgets(empty, r'^lead:')))
    return check.result(screenshot=picture)


@case('F-skills-mutate-mark')
def skills_mutate_mark(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, 'native')
    leads_setup(ctx)
    tree: dict | None = open_skills(ctx)
    if not check.expect(tree is not None, 'the Open skills key opened no adapt-skills page'):
        return check.result()
    mark: dict | None = widget(tree, 'action:mutate-leads')
    check.see('header', [brief(widget(tree, name)) for name in ('action:book', 'action:dark-mode', 'action:mutate-leads')])
    check.expect(mark is not None and mark.get('label') == 'Mutate', 'no Mutate mark labelled Mutate in the Skills header')
    check.expect(widget(tree, 'action:book') is not None and widget(tree, 'action:dark-mode') is not None, 'book or moon mark missing')
    picture: str = ''
    if mark is not None:
        ctx.adapter.command('cursor', x=float(mark['x']) + float(mark['w']) / 2, y=float(mark['y']) + float(mark['h']) / 2)
        time.sleep(0.8)
        hovered: dict = ui(ctx)
        check.see('hovered', hovered.get('hovered'))
        check.expect(hovered.get('hovered') == 'action:mutate-leads', 'the pointer over the mark did not hover it')
        picture = shot(ctx, 'skills-mutate-mark-hover')
        press(ctx, mark)
        check.expect(wait_ui(ctx, is_screen('adapt-mutate-leads'), 6.0) is not None, 'clicking the Mutate mark did not open the lead page')
        tree = open_skills(ctx)
        focused: object = None
        for _ in range(16):
            ctx.session.op('key', name='tab', mods=[], action='tap')
            time.sleep(0.25)
            focused = ui(ctx).get('focused')
            if focused == 'action:mutate-leads':
                break
        check.see('tabFocus', focused)
        if check.expect(focused == 'action:mutate-leads', 'Tab never focused the Mutate mark'):
            ctx.session.op('key', name='enter', mods=[], action='tap')
            check.expect(wait_ui(ctx, is_screen('adapt-mutate-leads'), 6.0) is not None, 'Enter on the Mutate mark did not open the lead page')
    close(ctx)
    console(ctx, 'adapt set skill skill=all level=0 player={actor}')
    sync(ctx)
    tree = open_skills(ctx)
    check.see('absent', None if tree is None else brief(widget(tree, 'action:mutate-leads')))
    check.control('no skill at level 15 or more', mark is not None and mark.get('label') == 'Mutate',
                  None if tree is None else widget(tree, 'action:mutate-leads') is not None, 'the Mutate mark shows in the Skills header')
    check.expect(tree is not None and widget(tree, 'action:mutate-leads') is None, 'the Mutate mark shows with no skill able to lead')
    check.expect(tree is not None and widget(tree, 'action:book') is not None, 'book mark missing on the no-lead Skills page')
    return check.result(screenshot=picture)


@case('F-mutate-leads-chest', 'F-mutate-leads-pack')
def mutate_leads_menu(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, surface_of(entry))
    start(ctx)
    sync(ctx)
    close(ctx)
    operator(ctx)
    chat(ctx, 'adapt mutate')
    bare: dict | None = wait_container(ctx, 6.0)
    without: list[str] = [] if bare is None else lead_names(bare)
    check.see('withoutLeads', None if bare is None else summary(bare))
    leads_setup(ctx)
    found: dict | None = open_menu(ctx, 'adapt mutate', 'mutate', check)
    if found is None:
        return check.result()
    check.see('leads', summary(found))
    check.control('no skill at level 15 or more', lead_names(found), without)
    shown: str = title(found)
    if check.surface == 'chest':
        check.expect(shown == 'Mutate', f'title {shown!r}, wanted Mutate')
        check.expect(named(found, r'^Pick a skill$') is not None, 'no "Pick a skill" header')
    else:
        check.expect(has_glyphs(str(found.get('title'))), 'the pack lead picker title carries no pack glyph runs')
    chronos: dict | None = named(found, r'(^|\s)Chronos$')
    check.expect(chronos is not None and named(found, r'(^|\s)Hunter$') is not None, 'no Chronos and Hunter lead tiles')
    picture: str = shot(ctx, 'mutate-leads-' + check.surface)
    if chronos is not None:
        before: str = json.dumps(summary(found)['slots'])
        after: dict = click(ctx, chronos)
        check.see('picked', summary(after))
        check.expect(bool(after) and json.dumps(summary(after)['slots']) != before, 'picking Chronos opened nothing new')
        if check.surface == 'chest':
            check.expect(named(after, r'^Lead: \S*\s?Chronos$') is not None, 'the partner menu has no "Lead: Chronos" header')
            check.expect(named(after, r'(^|\s)Hunter$') is not None, 'Hunter is not among the partners')
        else:
            check.expect('Pick a partner' in str(after.get('title')) and 'Chronos' in str(after.get('title')),
                         'the pack partner picker does not read "Pick a partner" under the Chronos crumb')
    return check.result(screenshot=picture)


def lead_names(found: dict) -> list[str]:
    return sorted({plain(slot.get('name')).split(' ', 1)[-1] for slot in menu_slots(found)
                   if re.search(r'(^|\s)(Chronos|Hunter)$', plain(slot.get('name')))})


# Scholar --------------------------------------------------------------------------------------------------------------

def scholar_setup(ctx: CaseContext) -> None:
    start(ctx, 'adapt set skill skill=all level=30 player={actor}', 'adapt set skill skill=discovery level=100 player={actor}',
          'adapt add knowledge discovery 400 player={actor}', 'adapt masterwork skill=discovery player={actor}')
    learn(ctx, 'adapt:discovery/unity', 1)
    console(ctx, 'adapt set skill skill=agility level=1 player={actor}')
    sync(ctx)


def unity_feed(ctx: CaseContext, check: Check, label: str = 'unityGains') -> dict[str, float]:
    """XP Unity gave each skill from ten orbs; returns the gains of the Scholar picks."""
    close(ctx)
    before: dict = probe(ctx).get('skills', {})
    x, y, z = position(ctx)
    console(ctx, *[f'summon minecraft:experience_orb {x + 0.5} {y + 0.5} {z + 0.5} {{Value:3}}' for _ in range(10)])
    time.sleep(3.0)
    after: dict = probe(ctx).get('skills', {})
    gained: dict = {skill: round(float(after.get(skill, {}).get('xp', 0)) + float(after.get(skill, {}).get('pooledXp', 0))
                                 - float(line.get('xp', 0)) - float(line.get('pooledXp', 0)), 2)
                    for skill, line in before.items()}
    gained = {skill: value for skill, value in gained.items() if value}
    check.see(label, gained)
    picked: list[str] = [name.lower() for name in PICKS]
    if label == 'unityGains':
        check.expect(any(skill not in picked and skill != 'discovery' for skill in gained), 'Unity fed no unpicked skill from the orbs')
    return {skill: value for skill, value in gained.items() if skill in picked}


def masterwork_menu(ctx: CaseContext, check: Check, skill: str) -> dict | None:
    """The chest or pack Masterwork page of skill, from its skill page."""
    found: dict | None = open_menu(ctx, f'adapt gui target={skill}', skill, check)
    if found is None:
        return None
    control: dict | None = named(found, r'Masterwork')
    if control is None and check.surface == 'pack':
        index: int = 5
        control = next((slot for slot in found.get('slots', []) if int(slot.get('index', -1)) == index and slot.get('item')), None)
    check.see('skillPage', summary(found))
    if not check.expect(control is not None, f'no Masterwork control on the {skill} page'):
        return None
    page: dict = click(ctx, control)
    check.see('masterworkTitle', title(page))
    return page


def scholar_open(ctx: CaseContext, check: Check, buy: bool = False) -> dict:
    page: dict | None = masterwork_menu(ctx, check, 'discovery')
    if page is None:
        return {}
    page, row = find_paged(ctx, page, r'^Scholar$')
    if not check.expect(row is not None, 'no Scholar row on the Discovery Masterwork page'):
        return {}
    if buy:
        page, row = find_paged(ctx, click(ctx, row), r'^Scholar$')
        masteries: list[str] = probe(ctx).get('skills', {}).get('discovery', {}).get('masteries', [])
        check.see('bought', masteries)
        check.expect('adapt:discovery/scholar' in masteries, 'buying Scholar did not persist the Mastery')
        if not check.expect(row is not None, 'bought Scholar no longer appears on the Masterwork page'):
            return {}
    operator(ctx)
    picker: dict = click(ctx, row)
    check.expect('Scholar' in title(picker), f'clicked Scholar but opened {title(picker)!r}')
    return picker


def scholar_slot(found: dict, name: str) -> dict | None:
    return named(found, rf'(^|\s){re.escape(name)}$')


def scholar_chest_state(check: Check, found: dict, picked: tuple[str, ...], step: str) -> None:
    header: dict | None = named(found, r'^Scholar(?:\s+\d+/\d+)?$')
    count: str = f'{len(picked)}/5'
    header_text: str = plain((header or {}).get('name')) + ' ' + title(found)
    tiles: list[dict] = [item for item in menu_slots(found) if item.get('item') and int(item['index']) >= 9]
    chosen: set[str] = {plain(item.get('name')).split(' ', 1)[-1] for item in tiles if item.get('glint') is True}
    check.see(step, {'header': header, 'title': title(found), 'chosen': sorted(chosen)})
    check.expect((header or {}).get('item') == 'minecraft:enchanted_book', f'{step}: no Scholar book header')
    check.expect(re.search(rf'(?<!\d){re.escape(count)}(?!\d)', header_text) is not None,
                 f'{step}: count should be {count} in the header, got {header_text!r}')
    check.expect(chosen == set(picked), f'{step}: selected by glint {sorted(chosen)}, wanted {list(picked)}')
    for name in picked:
        item: dict = scholar_slot(found, name) or {}
        check.expect('Skipped' in [plain(line) for line in item.get('lore', [])], f'{step}: {name} lacks the Skipped tooltip')
    sixth: dict = scholar_slot(found, SIXTH) or {}
    sixth_lore: list[str] = [plain(line) for line in sixth.get('lore', [])]
    check.expect(bool(sixth) and ('Full' in sixth_lore) == (len(picked) == 5),
                 f'{step}: {SIXTH} has incorrect Full state in {sixth_lore!r}')


def scholar_pick(ctx: CaseContext, check: Check, found: dict, name: str) -> dict:
    tile: dict | None = scholar_slot(found, name)
    return click(ctx, tile) if check.expect(tile is not None, f'no {name} tile') else found


def scholar_feed_after_removal(ctx: CaseContext, check: Check) -> None:
    fed: dict[str, float] = unity_feed(ctx, check, 'unityGainsAfterUnpick')
    check.expect(fed.get('agility', 0) > 0 and set(fed) == {'agility'},
                 f'Unity must feed the unpicked Agility only among the original picks, got {fed}')


@case('scholar-picker-chest', 'scholar-picker-pack')
def scholar_menu(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, surface_of(entry))
    scholar_setup(ctx)
    without: dict[str, float] = unity_feed(ctx, check, 'unityGainsNoPicks')
    check.expect(without.get('agility', 0) > 0, 'control did not feed the still-eligible Agility skill')
    picker: dict = scholar_open(ctx, check, buy=True)
    if not picker:
        return check.result()
    scholar_chest_state(check, picker, (), 'empty')
    tiles: list[dict] = [slot for slot in menu_slots(picker) if slot.get('item') and int(slot['index']) >= 9]
    check.expect(len(tiles) >= 20, f'{len(tiles)} skill tiles, wanted one per skill')
    picture: str = shot(ctx, 'scholar-picker-' + check.surface)
    for index, name in enumerate(PICKS, 1):
        picker = scholar_pick(ctx, check, picker, name)
        scholar_chest_state(check, picker, PICKS[:index], 'pick ' + str(index))
    clear_events(ctx)
    picker = scholar_pick(ctx, check, picker, SIXTH)
    scholar_chest_state(check, picker, PICKS, 'sixth refused')
    texts: list[str] = [plain(text) for text in bar_texts(ctx)]
    refusals: list[str] = [text for text in texts if text.strip() and not re.search(r'Knowledge|Power|Lv \d|Level \d', text)]
    check.see('sixthActionbar', texts)
    check.expect(not refusals, f'the refused sixth pick sent an action bar line: {refusals}')
    fed: dict[str, float] = unity_feed(ctx, check)
    check.expect(not fed, f'Unity fed a picked skill: {fed}')
    check.control('no Scholar picks (Unity feeds every skill)', fed, without, 'Unity XP gained by selected skills')
    picker = scholar_open(ctx, check)
    scholar_chest_state(check, picker, PICKS, 'full after reopen')
    picker = scholar_pick(ctx, check, picker, PICKS[0])
    scholar_chest_state(check, picker, PICKS[1:], 'unpicked')
    close(ctx)
    scholar_chest_state(check, scholar_open(ctx, check), PICKS[1:], 'unpick persisted')
    scholar_feed_after_removal(ctx, check)
    return check.result(screenshot=picture)


@case('scholar-picker-native')
def scholar_native(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, 'native')
    scholar_setup(ctx)
    without: dict[str, float] = unity_feed(ctx, check, 'unityGainsNoPicks')
    check.expect(without.get('agility', 0) > 0, 'control did not feed the still-eligible Agility skill')
    page: dict | None = open_masterwork(ctx, 'discovery')
    if not check.expect(page is not None, 'no Discovery Masterwork page'):
        return check.result()
    card: str = 'masterwork:mastery:mastery:adapt:discovery/scholar'
    page, button = card_button(ctx, card)
    check.see('unbought', brief(button))
    check.expect(button is not None and button.get('label') == 'Buy', 'the unbought Scholar card offers no Buy')
    if button is None:
        return check.result()
    press(ctx, button)
    menu: dict | None = wait_ui(ctx, lambda tree: (widget(tree, str(button['id'])) or {}).get('label') == 'Choose skills', 10.0)
    if menu is None:
        _, again = card_button(ctx, card)
        check.see('bought', brief(again))
        check.expect(False, 'the bought Scholar card does not read Choose skills')
        return check.result()
    press(ctx, widget(menu, str(button['id'])))
    panel: dict | None = wait_ui(ctx, lambda tree: tree.get('screen') == 'panel' and 'Scholar' in str(tree.get('title')), 10.0)
    if not check.expect(panel is not None, 'Choose skills opened no Scholar panel: ' + str(ui(ctx).get('screen'))):
        return check.result()
    tiles: list[dict] = widgets(panel, r'^slot-\d+$')
    check.see('panel', tree_brief(panel))
    head: dict | None = next((tile for tile in tiles if tile.get('state', {}).get('role') == 'HEADER'), None)
    check.see('header', brief(head))
    check.expect((head or {}).get('state', {}).get('value') == '0/5', 'the panel header does not count 0/5')
    picture: str = shot(ctx, 'scholar-picker-native')
    for name in PICKS:
        tile: dict | None = next((found for found in widgets(ui(ctx), r'^slot-\d+$') if labelled(found, name)), None)
        if check.expect(tile is not None, f'no {name} tile in the panel'):
            press(ctx, tile)
            time.sleep(0.4)
    current: dict = ui(ctx)
    on: list[str] = [skill_label(found) for found in widgets(current, r'^slot-\d+$') if found.get('state', {}).get('switch') == 'ON']
    check.see('on', on)
    check.expect(sorted(on) == sorted(PICKS), f'switched on {on}, wanted {list(PICKS)}')
    check.expect(all(found.get('state', {}).get('value') == 'Skipped' for found in widgets(current, r'^slot-\d+$')
                     if skill_label(found) in PICKS), 'a picked tile does not read Skipped')
    check.expect(any(found.get('state', {}).get('value') == '5/5' for found in widgets(current, r'^slot-\d+$')), 'the header does not count 5/5')
    sixth: dict | None = next((found for found in widgets(current, r'^slot-\d+$') if labelled(found, SIXTH)), None)
    check.expect(sixth is not None and sixth.get('state', {}).get('value') == 'Full', 'an unpicked tile does not read Full at the cap')
    clear_events(ctx)
    if sixth is not None:
        press(ctx, sixth)
        time.sleep(0.6)
        after: dict = ui(ctx)
        refused: dict | None = widget(after, str(sixth['id']))
        check.see('sixth', brief(refused))
        check.expect((refused or {}).get('state', {}).get('switch') != 'ON', 'the sixth pick switched on')
        check.expect(not after.get('state', {}).get('message'), 'the refused pick raised a snackbar')
        events: dict = ctx.session.state().get('events', {})
        check.expect(not events.get('actionbar') and not events.get('toasts'), 'the refused pick sent an action bar line or toast')
    fed: dict[str, float] = unity_feed(ctx, check)
    check.expect(not fed, f'Unity fed a picked skill: {fed}')
    check.control('no Scholar picks (Unity feeds every skill)', fed, without, 'Unity XP gained by selected skills')
    reopened: dict = scholar_reopen_native(ctx, check)
    scholar_native_state(check, reopened, PICKS, 'full after reopen')
    first: dict | None = next((tile for tile in widgets(reopened, r'^slot-\d+$') if labelled(tile, PICKS[0])), None)
    if check.expect(first is not None, f'no {PICKS[0]} tile to unpick'):
        press(ctx, first)
        after: dict = wait_ui(ctx, lambda tree: any(
            tile.get('state', {}).get('value') == '4/5' for tile in widgets(tree, r'^slot-\d+$')), 8.0) or {}
        scholar_native_state(check, after, PICKS[1:], 'unpicked')
    close(ctx)
    scholar_native_state(check, scholar_reopen_native(ctx, check), PICKS[1:], 'unpick persisted')
    scholar_feed_after_removal(ctx, check)
    return check.result(screenshot=picture)


def scholar_reopen_native(ctx: CaseContext, check: Check) -> dict:
    page: dict | None = open_masterwork(ctx, 'discovery')
    if not check.expect(page is not None, 'could not reopen Discovery Masterwork'):
        return {}
    _, button = card_button(ctx, 'masterwork:mastery:mastery:adapt:discovery/scholar')
    if not check.expect(button is not None and button.get('label') == 'Choose skills', 'no bought Scholar picker to reopen'):
        return {}
    press(ctx, button)
    return wait_ui(ctx, lambda tree: tree.get('screen') == 'panel' and tree.get('title') == 'Scholar', 8.0) or {}


def scholar_native_state(check: Check, tree: dict, picked: tuple[str, ...], step: str) -> None:
    tiles: list[dict] = widgets(tree, r'^slot-\d+$')
    values: dict[str, dict] = {skill_label(tile): tile.get('state', {}) for tile in tiles}
    chosen: set[str] = {name for name, state in values.items() if state.get('switch') == 'ON'}
    count: str = f'{len(picked)}/5'
    shown: object = next((state.get('value') for state in values.values() if state.get('role') == 'HEADER'), None)
    check.see(step, {'count': shown, 'chosen': sorted(chosen)})
    check.expect(shown == count, f'{step}: header count {shown!r}, wanted {count}')
    check.expect(chosen == set(picked), f'{step}: selected {sorted(chosen)}, wanted {list(picked)}')
    check.expect(all(values.get(name, {}).get('value') == 'Skipped' for name in picked), f'{step}: a selected tile lacks Skipped')
    sixth: dict = values.get(SIXTH, {})
    check.expect(bool(sixth) and (sixth.get('value') == 'Full') == (len(picked) == 5), f'{step}: incorrect Full state for {SIXTH}')


def skill_label(found: dict) -> str:
    """A Scholar tile's skill name without its skill glyph."""
    return str(found.get('label', '')).split(' ', 1)[-1]


def labelled(found: dict, name: str) -> bool:
    return skill_label(found) == name


def tree_brief(tree: dict) -> dict:
    return {'screen': tree.get('screen'), 'title': tree.get('title'), 'state': tree.get('state'),
            'widgets': [brief(found) for found in pb.widgets(tree)][:60]}


# Masteries without spears ---------------------------------------------------------------------------------------------

def carrier_files(ctx: CaseContext) -> list[Path]:
    server: Path = ctx.rcon.server_log.parent.parent
    return [server / 'plugins/Adapt/adaptations/adapt/kinetics' / (name + '.toml') for name in CARRIERS]


def disable_carriers(ctx: CaseContext, check: Check) -> dict[Path, str]:
    saved: dict[Path, str] = {}
    for path in carrier_files(ctx):
        if not check.expect(path.is_file(), f'no config file {path}'):
            check.see('adaptationsFolder', sorted(str(found) for found in path.parent.glob('*'))[:40] if path.parent.is_dir() else str(path.parent))
            continue
        text: str = path.read_text()
        saved[path] = text
        changed: str = re.sub(r'(?m)^enabled\s*=\s*true\s*$', 'enabled = false', text)
        if changed == text:
            changed = 'enabled = false\n' + text
        path.write_text(changed)
    log: Path = ctx.rcon.server_log
    offset: int = log.stat().st_size if log.is_file() else 0
    check.see('reload', console(ctx, 'adapt config reload'))
    time.sleep(3.0)
    with log.open('rb') as handle:
        handle.seek(offset)
        lines: list[str] = handle.read().decode('utf-8', errors='replace').splitlines()
    check.see('reloadLog', [line[-220:] for line in lines if re.search(r'(?i)reload|hotload|impale|charge_lance|config', line)][-12:])
    check.see('editedFiles', {path.name: path.read_text()[:160] for path in saved})
    broken: list[str] = [line for line in lines if 'not attached to a running Adapt engine' in line]
    check.expect(not broken, f'/adapt config reload of the disabled carriers failed: {len(broken)} "not attached to a running Adapt engine" errors')
    close(ctx)
    time.sleep(2.0)
    return saved


def restore_carriers(ctx: CaseContext, saved: dict[Path, str]) -> None:
    for path, text in saved.items():
        path.write_text(text)
    console(ctx, 'adapt config reload')
    time.sleep(1.0)


def kinetics_setup(ctx: CaseContext) -> None:
    start(ctx, 'adapt set skill skill=kinetics level=100 player={actor}', 'adapt add knowledge kinetics 400 player={actor}',
          'adapt masterwork skill=kinetics player={actor}')
    sync(ctx)


def kinetics_line(ctx: CaseContext) -> dict:
    line: dict = probe(ctx).get('skills', {}).get('kinetics', {})
    return {key: line.get(key) for key in ('knowledge', 'masteries', 'capstone', 'masterworked')}


@case('H-mastery-offered-chest', 'H-mastery-offered-pack')
def mastery_offered_menu(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, surface_of(entry))
    kinetics_setup(ctx)
    with_carriers: list[str] | None = menu_masteries(ctx, check)
    check.see('withCarriers', with_carriers)
    saved: dict[Path, str] = disable_carriers(ctx, check)
    try:
        sync(ctx)
        check.see('before', kinetics_line(ctx))
        names: list[str] | None = menu_masteries(ctx, check)
        if names is None:
            return check.result()
        check.see('names', names)
        check.control('spear carriers enabled (config unchanged)', names, with_carriers)
        check.expect(any(re.search(r'(^|\s)Skyfall$', name) for name in names), 'Skyfall is not offered')
        check.expect(not any(re.search(r'Pikeman|Charger', name) for name in names), 'Pikeman or Charger is offered without its carrier')
        picture: str = shot(ctx, 'mastery-offered-' + check.surface)
        page = masterwork_menu(ctx, check, 'kinetics')
        if page is None:
            return check.result(screenshot=picture)
        page, skyfall = find_paged(ctx, page, r'(^|\s)Skyfall$')
        if skyfall is not None:
            click(ctx, skyfall)
        check.see('afterSkyfall', kinetics_line(ctx))
        page = masterwork_menu(ctx, check, 'kinetics')
        if page is not None:
            page, cap = find_paged_item(ctx, page, 'minecraft:beacon', headed=check.surface != 'pack')
            check.see('capstoneEntry', cap and {'name': plain(cap.get('name')), 'index': cap.get('index')})
            if cap is not None:
                click(ctx, cap)
        line: dict = kinetics_line(ctx)
        check.see('after', line)
        check.expect('adapt:kinetics/skyfall' in json.dumps(line.get('masteries')), 'Skyfall was not bought')
        check.expect(line.get('capstone') is True, 'the capstone was not bought with only Skyfall owned')
        return check.result(screenshot=picture)
    finally:
        restore_carriers(ctx, saved)


MASTERY_NAMES: re.Pattern[str] = re.compile(r'(^|\s)(Skyfall|Pikeman|Charger)$')


def menu_masteries(ctx: CaseContext, check: Check) -> list[str] | None:
    """The Kinetics Masteries the chest or pack Masterwork page offers, over all its pages."""
    page: dict | None = masterwork_menu(ctx, check, 'kinetics')
    if page is None:
        return None
    names: set[str] = set()
    current: dict = page
    for _ in range(6):
        names |= {MASTERY_NAMES.search(plain(slot.get('name'))).group(2) for slot in menu_slots(current)
                  if slot.get('item') and MASTERY_NAMES.search(plain(slot.get('name')))}
        turn: dict | None = next_page(current)
        if turn is None:
            break
        before: str = json.dumps(summary(current)['slots'])
        current = click(ctx, turn)
        if json.dumps(summary(current)['slots']) == before:
            break
    close(ctx)
    return sorted(names)


def native_masteries(ctx: CaseContext) -> list[str] | None:
    """The Kinetics Mastery card ids the native Masterwork page shows, over all its leaves."""
    page: dict | None = open_masterwork(ctx, 'kinetics')
    if page is None:
        return None
    ids: list[str] = all_ids(ctx, page)
    close(ctx)
    return [name for name in ids if name.startswith('masterwork:mastery:mastery:adapt:kinetics/') and name.count(':') == 4]


def find_paged_item(ctx: CaseContext, found: dict, item: str, pages: int = 6, headed: bool = True) -> tuple[dict, dict | None]:
    """The capstone entry: with headed (the chest page) an item slot outside column 0, which holds the section heading;
    the pack page draws its headings as text and puts each entry's icon in column 0."""
    for _ in range(pages):
        hit: dict | None = next((slot for slot in menu_slots(found)
                                 if slot.get('item') == item and (not headed or int(slot['index']) % 9 != 0)), None)
        if hit is not None:
            return found, hit
        turn: dict | None = next_page(found)
        if turn is None:
            return found, None
        found = click(ctx, turn)
    return found, None


@case('H-mastery-offered-native')
def mastery_offered_native(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, 'native')
    kinetics_setup(ctx)
    with_carriers: list[str] | None = native_masteries(ctx)
    check.see('withCarriers', with_carriers)
    saved: dict[Path, str] = disable_carriers(ctx, check)
    try:
        ordinary(ctx)
        sync(ctx)
        cards: list[str] | None = native_masteries(ctx)
        page: dict | None = open_masterwork(ctx, 'kinetics')
        if not check.expect(page is not None and cards is not None, 'no Kinetics Masterwork page'):
            return check.result()
        ids: list[str] = all_ids(ctx, page)
        check.see('cards', cards)
        check.control('spear carriers enabled (config unchanged)', cards, with_carriers)
        check.expect('masterwork:mastery:mastery:adapt:kinetics/skyfall' in ids, 'no Skyfall card')
        check.expect(not any('pikeman' in name or 'charger' in name for name in ids), 'a Pikeman or Charger card is shown')
        picture: str = shot(ctx, 'mastery-offered-native')
        _, buy = card_button(ctx, 'masterwork:mastery:mastery:adapt:kinetics/skyfall')
        check.see('skyfallButton', brief(buy))
        if check.expect(buy is not None, 'Skyfall offers no Buy'):
            press(ctx, buy)
            wait_ui(ctx, lambda tree: widget(tree, str(buy['id'])) is None, 10.0)
        _, cap = card_button(ctx, 'masterwork:capstone:capstone')
        check.see('capstoneButton', brief(cap))
        if check.expect(cap is not None, 'the capstone offers no Buy with only Skyfall owned'):
            press(ctx, cap)
            wait_ui(ctx, lambda tree: widget(tree, str(cap['id'])) is None, 10.0)
        line: dict = kinetics_line(ctx)
        check.see('after', line)
        check.expect('adapt:kinetics/skyfall' in json.dumps(line.get('masteries')) and line.get('capstone') is True,
                     'Skyfall and the capstone are not both owned')
        return check.result(screenshot=picture)
    finally:
        restore_carriers(ctx, saved)


# Ranged capstone ------------------------------------------------------------------------------------------------------

CALLED_SHOT: str = 'Called Shot: hold a full draw for only 0.75s to Focus.'


def draw_pierce(ctx: CaseContext, check: Check, ticks: int) -> int | None:
    """The PierceLevel of the arrow a held draw of ticks loosed, read in flight; None when no arrow was found."""
    close(ctx)
    console(ctx, 'kill @e[type=minecraft:arrow]')
    hotbar(ctx, 1)
    # Shot steeply up into open sky and read about 6 ticks after release: vanilla zeroes PierceLevel once an arrow sticks.
    look(ctx, 0.0, -80.0)
    ctx.session.hold('use', True, ticks)
    time.sleep(ticks / 20 + 0.3)
    raw: str = ctx.rcon.lenient(f'execute at {ctx.actor} run data get entity @e[type=minecraft:arrow,sort=nearest,limit=1] PierceLevel')
    check.see(f'arrow{ticks}:{len(check.facts)}', raw.strip()[:200])
    match: re.Match[str] | None = re.search(r'data:\s*(-?\d+)', raw)
    return int(match.group(1)) if match else None


@case('H-ranged-capstone')
def ranged_capstone(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, surface_of(entry))
    start(ctx, 'effect give {actor} minecraft:saturation 600 10 true', 'adapt set skill skill=ranged level=100 player={actor}',
          'adapt add knowledge ranged 400 player={actor}', 'adapt masterwork skill=ranged player={actor}',
          'item replace entity {actor} hotbar.0 with minecraft:bow', 'item replace entity {actor} hotbar.1 with minecraft:arrow 64')
    sync(ctx)
    x, y, z = position(ctx)
    console(ctx, f'fill {x - 3} {y + 2} {z - 3} {x + 3} {y + 60} {z + 3} minecraft:air')
    without: int | None = check.see('pierceBefore45', draw_pierce(ctx, check, 45))
    control: int | None = check.see('pierceBefore70', draw_pierce(ctx, check, 70))
    check.expect(control == 2, f'a 3.5 s draw before the capstone gave PierceLevel {control}; the Focus pierce cannot be read')
    page: dict | None = masterwork_menu(ctx, check, 'ranged')
    if page is None:
        return check.result()
    bought: list[str] = []
    for name in ('Long Draw', 'Trickshot', 'Hobbling Shots', 'Skirmisher'):
        page = masterwork_menu(ctx, check, 'ranged') or {}
        page, row = find_paged(ctx, page, rf'(^|\s){name}$')
        if check.expect(row is not None, f'no {name} row'):
            click(ctx, row)
            bought.append(name)
    page = masterwork_menu(ctx, check, 'ranged') or {}
    page, cap = find_paged_item(ctx, page, 'minecraft:beacon')
    picture: str = ''
    if check.expect(cap is not None, 'no capstone entry on the Ranged Masterwork page'):
        check.see('capstoneEntry', {'name': plain(cap.get('name')), 'index': cap.get('index')})
        ctx.session.op('mouse-move', ticks=0, x=cap['x'], y=cap['y'])
        time.sleep(0.8)
        picture = shot(ctx, 'ranged-capstone-tooltip')
        click(ctx, cap)
    close(ctx)
    line: dict = probe(ctx).get('skills', {}).get('ranged', {})
    check.see('ranged', {key: line.get(key) for key in ('knowledge', 'masteries', 'capstone')})
    check.expect(line.get('capstone') is True, 'the capstone was not bought through the menu')
    reply: dict = proof(ctx, 'capstone', 'ranged', 'grant')
    check.see('capstoneText', reply.get('text'))
    check.expect(plain(reply.get('text')) == CALLED_SHOT, f'capstone text {reply.get("text")!r}, wanted {CALLED_SHOT!r}')
    after: int | None = draw_pierce(ctx, check, 45)
    check.see('pierceAfter45', after)
    check.control('Called Shot capstone not bought', after, without)
    check.expect(after == 2, f'a 2.25 s draw with the capstone gave PierceLevel {after}, not the Focus pierce 2')
    return check.result(screenshot=picture, unrecorded='the Focus chime is a sound; the Focused arrow pierce stands for it')


# Masterwork perk ------------------------------------------------------------------------------------------------------

PERK_SKILL: str = 'swords'
PERK_HEAD: str = 'Parry:'


def perk_setup(ctx: CaseContext) -> None:
    start(ctx, f'adapt set skill skill={PERK_SKILL} level=100 player={{actor}}')
    sync(ctx)


def perk_masterwork(ctx: CaseContext, check: Check) -> None:
    close(ctx)
    check.see('masterwork', console(ctx, f'adapt masterwork skill={PERK_SKILL} player={{actor}}'))
    sync(ctx)
    held: object = check.see('masterworked', probe(ctx).get('skills', {}).get(PERK_SKILL, {}).get('masterworked'))
    check.expect(held is True, f'{PERK_SKILL} is not masterworked after /adapt masterwork')


def perk_lines(lines: list[str]) -> list[str]:
    return [plain(line).strip() for line in lines if PERK_HEAD in plain(line)]


def offer(slot: dict) -> bool:
    """The Masterwork offer (chest READY or blocked button, pack AVAILABLE button), which previews the perk it would give."""
    return plain(slot.get('name')).strip() == 'Masterwork'


def menu_perk(ctx: CaseContext, check: Check, label: str) -> list[str] | None:
    """The perk lines the chest or pack skill page holds outside the Masterwork offer; None when no page was read."""
    found: dict | None = open_menu(ctx, f'adapt gui target={PERK_SKILL}', label, check)
    if found is None:
        return None
    slots: list[dict] = [slot for slot in menu_slots(found) if slot.get('item')]
    check.see(label + 'Page', {'title': title(found), 'slots': [{'index': slot.get('index'), 'name': plain(slot.get('name')),
                                                               'lore': [plain(line) for line in slot.get('lore', [])][:4]}
                                                              for slot in slots if slot.get('lore')][:20]})
    check.see(label + 'Offer', [perk_lines(slot.get('lore', [])) for slot in slots if offer(slot)])
    if not check.expect(any('lore' in slot for slot in slots), f'{label}: no slot lore came over the bridge'):
        return None
    held: list[str] = [line for slot in slots if not offer(slot) for line in perk_lines(slot.get('lore', []))]
    close(ctx)
    return sorted(set(held))


@case('masterwork-perk-shown-chest', 'masterwork-perk-shown-pack')
def masterwork_perk_menu(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, surface_of(entry))
    perk_setup(ctx)
    try:
        before: list[str] | None = menu_perk(ctx, check, 'before')
        check.see('before', before)
        check.expect(before == [], f'the perk shows outside the Masterwork offer before masterworking: {before}')
        perk_masterwork(ctx, check)
        found: dict | None = open_menu(ctx, f'adapt gui target={PERK_SKILL}', 'after', check)
        picture: str = shot(ctx, 'masterwork-perk-' + check.surface) if found is not None else ''
        if found is not None:
            check.see('afterTitle', title(found))
            check.expect(not any(offer(slot) for slot in menu_slots(found) if slot.get('item')), 'the Masterwork offer still shows once masterworked')
            if check.surface == 'chest':
                check.expect(named(found, r'Masterworked$') is not None, 'no Masterworked mark on the chest skill page')
            else:
                check.expect('Masterworked' in title(found), 'the pack skill page does not draw Masterworked')
        after: list[str] | None = menu_perk(ctx, check, 'after')
        check.see('after', after)
        check.expect(bool(after) and all('{' not in line for line in after or []), f'the masterworked page holds no filled perk line: {after}')
        check.control(f'{PERK_SKILL} at max level, not masterworked', after, before, 'perk lines held outside the Masterwork offer')
        return check.result(screenshot=picture)
    finally:
        console(ctx, 'adapt unmasterwork all player={actor}')


def native_perk(ctx: CaseContext, check: Check, label: str, done: bool) -> list[str] | None:
    """The perk labels the native skill page's Masterwork control shows; None when the page was not read."""
    skills: dict | None = open_skills(ctx)
    tile: dict | None = None if skills is None else widget(skills, f'skill:adapt:{PERK_SKILL}')
    if not check.expect(tile is not None, f'{label}: no {PERK_SKILL} tile on the native Skills screen'):
        return None
    press(ctx, tile)
    page: dict | None = wait_ui(ctx, lambda tree: tree.get('screen') == 'adapt-skill' and widget(tree, 'action:masterwork') is not None
                                and (not done or widget(tree, 'masterwork:perk') is not None), 10.0)
    if page is None:
        page = ui(ctx)
        if not check.expect(widget(page, 'action:masterwork') is not None, f'{label}: no Masterwork control on the native {PERK_SKILL} page'):
            check.see(label + 'Page', tree_brief(page))
            return None
    check.see(label + 'Control', [brief(found) for found in widgets(page, r'^(action:masterwork|masterwork:)')])
    shown: list[str] = sorted(str(found.get('label', '')) for found in widgets(page, r'^masterwork:perk$'))
    close(ctx)
    return shown


@case('masterwork-perk-shown-native')
def masterwork_perk_native(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, 'native')
    perk_setup(ctx)
    try:
        before: list[str] | None = native_perk(ctx, check, 'before', False)
        check.see('before', before)
        check.expect(before == [], f'the native page shows the perk before masterworking: {before}')
        perk_masterwork(ctx, check)
        after: list[str] | None = native_perk(ctx, check, 'after', True)
        check.see('after', after)
        check.expect(bool(after) and all(PERK_HEAD in line and '{' not in line for line in after or []),
                     f'the masterworked native page shows no filled {PERK_HEAD} perk: {after}')
        picture: str = ''
        skills: dict | None = open_skills(ctx)
        tile: dict | None = None if skills is None else widget(skills, f'skill:adapt:{PERK_SKILL}')
        if tile is not None:
            press(ctx, tile)
            if wait_ui(ctx, lambda tree: widget(tree, 'masterwork:perk') is not None, 8.0) is not None:
                picture = shot(ctx, 'masterwork-perk-native')
        check.control(f'{PERK_SKILL} at max level, not masterworked', after, before, 'perk labels the Masterwork control shows')
        return check.result(screenshot=picture)
    finally:
        console(ctx, 'adapt unmasterwork all player={actor}')
