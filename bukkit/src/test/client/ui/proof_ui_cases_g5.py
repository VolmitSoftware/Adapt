"""Real-client coverage of the Golemancy guide, player settings and golem submenus."""
from __future__ import annotations

import json
import re
import time
from pathlib import Path
from statistics import mean

from pack_scenarios import bmp_luma
from proof_cases import CaseContext
import proof_ui_cases_g1
import proof_ui_cases_g2
import proof_ui_cases_g3
import proof_ui_cases_g4
from proof_ui_checks import (Check, case, chat, click, close, console, give, learn, look_at, menu_slots, operator, plain,
                             position, screen, shot, title, use, wait_screen, wait_ui, widget, widgets)

SURFACES = ('chest', 'pack', 'native')
BASE_GUIDE = 'Build a golem'
BIND_GUIDE = 'Bind a golem'
BINDING = 'adapt:golem/animus_binding'


def choose(ctx: CaseContext, check: Check, found: dict, name: str, button: str = 'left') -> dict:
    item: dict | None = proof_ui_cases_g3.named(found, name)
    if not check.expect(item is not None, f'{title(found)} has no control matching {name!r}'):
        return found
    return click(ctx, item, button)


def open_guide(ctx: CaseContext, check: Check) -> dict:
    if check.surface == 'native':
        skills: dict = proof_ui_cases_g4.open_skills(ctx) or {}
        tile: dict | None = widget(skills, 'skill:adapt:golemancy')
        if not check.expect(tile is not None, 'native Skills has no Golemancy tile'):
            return {}
        proof_ui_cases_g2.press(ctx, tile)
        skill: dict = wait_ui(ctx, lambda tree: tree.get('screen') == 'adapt-skill' and widget(tree, 'guide:open'), 8) or {}
        if not check.expect(widget(skill, 'guide:open') is not None, 'native Golemancy has no guide button'):
            return {}
        proof_ui_cases_g2.press(ctx, widget(skill, 'guide:open'))
        return wait_ui(ctx, lambda tree: tree.get('screen') == 'adapt-guide' and not proof_ui_cases_g2.state_of(tree, 'page'), 8) or {}
    skill = proof_ui_cases_g4.open_menu(ctx, 'adapt gui target=golemancy', 'Golemancy', check) or {}
    choose(ctx, check, skill, r'^Guide$')
    return wait_screen(ctx, lambda found: 'Guide' in title(found) and proof_ui_cases_g3.named(found, '^' + BASE_GUIDE + '$'), 8) or {}


def native_leaf(ctx: CaseContext, found: dict, identifier: str) -> tuple[dict, dict | None]:
    while True:
        tile: dict | None = widget(found, identifier)
        leaf, leaves = proof_ui_cases_g2.leaf_of(found)
        next_leaf: dict | None = widget(found, 'leaf:next')
        if tile is not None or leaf + 1 >= leaves or next_leaf is None:
            return found, tile
        after: dict = proof_ui_cases_g2.press(ctx, next_leaf)
        if proof_ui_cases_g2.leaf_of(after)[0] <= leaf:
            return after, None
        found = after


def pack_control(found: dict, screen_name: str, control_name: str) -> dict:
    layout: dict = json.loads(proof_ui_cases_g4.LAYOUT.read_text())
    reference, = layout['screens'][screen_name]['slots'][control_name]
    area, number = reference.split(':')
    index = int(number)
    if area == 'lower':
        index += proof_ui_cases_g2.menu_size(found)
    return proof_ui_cases_g2.slot(found, index)


def guide_page(ctx: CaseContext, check: Check, guide: dict, page: str, heading: str, locked: bool) -> dict:
    if check.surface == 'native':
        guide, tile = native_leaf(ctx, guide, 'guide:page:' + page)
        if not check.expect(proof_ui_cases_g2.label_of(tile) == heading, f'native guide index lacks {heading!r}'):
            return {}
        check.expect(proof_ui_cases_g2.state_of(tile, 'locked') == str(locked).lower(), f'{heading}: index lock does not match player level')
        proof_ui_cases_g2.press(ctx, tile)
        opened: dict = wait_ui(ctx, lambda tree: tree.get('screen') == 'adapt-guide' and proof_ui_cases_g2.state_of(tree, 'page') == page, 8) or {}
        check.expect(proof_ui_cases_g2.state_of(opened, 'locked') == str(locked).lower(), f'{heading}: detail lock does not match player level')
        check.expect(proof_ui_cases_g2.label_of(widget(opened, 'guide:title')) == heading, f'native detail lacks {heading!r}')
        if page == 'build':
            check.expect(any('Build the body the vanilla way' in proof_ui_cases_g2.label_of(item)
                             for item in widgets(opened, r'^guide:line:')), 'native build page lacks the instructions')
            return {'page': proof_ui_cases_g2.state_of(opened, 'page'), 'locked': proof_ui_cases_g2.state_of(opened, 'locked')}
        opened, recipe = native_leaf(ctx, opened, 'guide-recipe:0:0')
        check.expect(bool(recipe) and 'Blank Animus Core' in proof_ui_cases_g2.label_of(recipe),
                     'native bind page lacks a Blank Animus Core recipe')
        check.expect(proof_ui_cases_g2.state_of(recipe or {}, 'locked') == str(locked).lower(), 'native recipe lock did not change with the gate')
        return {'page': proof_ui_cases_g2.state_of(opened, 'page'), 'locked': proof_ui_cases_g2.state_of(opened, 'locked'),
                'recipe': proof_ui_cases_g2.label_of(recipe), 'recipeLocked': proof_ui_cases_g2.state_of(recipe or {}, 'locked')}

    if not check.expect(bool(guide), 'guide index did not open'):
        return {}
    tile = proof_ui_cases_g3.named(guide, '^' + heading + '$')
    if not check.expect(tile is not None, f'guide index lacks {heading!r}'):
        return {}
    if locked:
        check.expect(any('Animus Binding' in plain(line) for line in tile.get('lore', [])),
                     'locked Bind page lacks Animus Binding requirement')
    opened = click(ctx, tile)
    if locked:
        check.expect('Guide' in title(opened) and proof_ui_cases_g3.named(opened, '^' + BASE_GUIDE + '$') is not None,
                     'locked Bind page left the guide index')
        return {'title': title(opened), 'recipe': False}
    back: dict | None = (pack_control(opened, 'guide', 'foot.back') if check.surface == 'pack'
                         else proof_ui_cases_g3.named(opened, '^Back$'))
    check.expect(heading in title(opened) and bool(back), f'guide did not show {heading!r} with a Back control')
    if check.surface == 'pack' and back:
        returned = click(ctx, back)
        check.expect(proof_ui_cases_g3.named(returned, '^' + BASE_GUIDE + '$') is not None,
                     'the pack Back control did not return to the guide index')
    if page == 'build':
        materials: list[dict] = [item for item in opened.get('slots', []) if item.get('item') == 'minecraft:snow_block']
        check.expect(any(item.get('count') == 2 for item in materials), 'build page lacks the two-snow-block ingredient')
        return {'title': title(opened), 'snowBlocks': [item.get('count') for item in materials]}
    parts: set[str] = {str(item.get('item')) for item in opened.get('slots', [])}
    check.expect({'minecraft:amethyst_shard', 'minecraft:redstone', 'minecraft:ender_pearl'} <= parts,
                 'bind page lacks Blank Animus Core recipe ingredients')
    core: bool = proof_ui_cases_g3.named(opened, '^Blank Animus Core$') is not None
    check.expect(core, 'bind page lacks Blank Animus Core output')
    return {'title': title(opened), 'recipe': core}


@case(*(f'golem-guide-{surface}' for surface in SURFACES))
def golem_guide(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, entry['surface'])
    proof_ui_cases_g4.start(ctx, 'adapt set skill golemancy 30 player={actor}')
    learn(ctx, BINDING, 0)
    index: dict = open_guide(ctx, check)
    check.see('build', guide_page(ctx, check, index, 'build', BASE_GUIDE, False))
    index = open_guide(ctx, check)
    without: dict = guide_page(ctx, check, index, 'bind', BIND_GUIDE, True)
    close(ctx)
    learn(ctx, BINDING, 1)
    index = open_guide(ctx, check)
    with_binding: dict = guide_page(ctx, check, index, 'bind', BIND_GUIDE, False)
    picture: str = shot(ctx, 'golem-guide-bind-' + check.surface)
    check.control('click the same Bind a golem entry without Animus Binding', with_binding, without,
                  'visible page and recipe access')
    return check.result(screenshot=picture)


def skills_menu(ctx: CaseContext, check: Check) -> dict:
    return proof_ui_cases_g4.open_menu(ctx, 'adapt gui target=main', 'Skills', check) or {}


def settings_menu(ctx: CaseContext, check: Check) -> dict:
    found: dict = choose(ctx, check, skills_menu(ctx, check), '^Settings$')
    check.expect('Settings' in title(found), 'Skills Settings did not open its form')
    return found


def setting_label(found: dict, name: str) -> str:
    item: dict = proof_ui_cases_g3.named(found, name) or {}
    return next((plain(line) for line in item.get('lore', [])
                 if re.fullmatch(r'(?:Current: )?(?:On|Off|Dark|Light)', plain(line), re.IGNORECASE)), '')


def native_paper(ctx: CaseContext, picture: str) -> float:
    window: dict = ctx.session.state()['window']
    width: int = int(window['width'])
    height: int = int(window['height'])
    return round(mean(bmp_luma(Path(picture), (width * 3 // 8, height // 3, width // 4, height // 3))), 1)


def pack_theme(ctx: CaseContext, check: Check) -> dict:
    skills_menu(ctx, check)
    initial: float = native_paper(ctx, shot(ctx, 'settings-initial-pack'))
    control = skills_menu(ctx, check)
    unchanged: float = native_paper(ctx, shot(ctx, 'settings-no-click-reopen-pack'))
    check.expect(abs(initial - unchanged) <= 4, 'reopening pack Skills changed the theme without a click')
    theme = pack_control(control, 'skills', 'theme')
    if not check.expect(bool(theme), 'pack Skills lacks its Dark mode control'):
        return check.result()
    click(ctx, theme)
    picture: str = shot(ctx, 'settings-changed-pack')
    changed: float = native_paper(ctx, picture)
    reopened = skills_menu(ctx, check)
    saved: float = native_paper(ctx, shot(ctx, 'settings-saved-pack'))
    check.expect(abs(changed - initial) >= 22 and abs(saved - changed) <= 4,
                 'pack paper did not visibly change and persist')
    check.see('paperLuma', {'initial': initial, 'control': unchanged, 'changed': changed, 'reopened': saved})
    theme = pack_control(reopened, 'skills', 'theme')
    if check.expect(bool(theme), 'reopened pack Skills lacks its Dark mode control'):
        click(ctx, theme)
        reset: float = native_paper(ctx, shot(ctx, 'settings-restored-pack'))
        check.expect(abs(reset - initial) <= 4, 'pack paper did not return to its original appearance')
    check.control('close and reopen pack Skills without clicking the theme action', saved, unchanged, 'same paper region luma')
    return check.result(screenshot=picture)


@case(*(f'player-settings-{surface}' for surface in SURFACES))
def player_settings(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, entry['surface'])
    proof_ui_cases_g4.start(ctx)
    if check.surface == 'native':
        before: dict = proof_ui_cases_g4.open_skills(ctx) or {}
        theme: dict | None = widget(before, 'action:dark-mode')
        if not check.expect(proof_ui_cases_g2.label_of(theme).lower() == 'dark mode', 'native Skills lacks its Dark mode action'):
            return check.result()
        initial: float = native_paper(ctx, shot(ctx, 'settings-light-control-native'))
        proof_ui_cases_g4.open_skills(ctx)
        unchanged: float = native_paper(ctx, shot(ctx, 'settings-no-click-reopen-native'))
        check.expect(abs(initial - unchanged) <= 4, 'native settings control changed paper without a click')
        proof_ui_cases_g2.press(ctx, widget(proof_ui_cases_g2.ui(ctx), 'action:dark-mode') or theme)
        time.sleep(0.8)
        picture: str = shot(ctx, 'settings-changed-native')
        changed: float = native_paper(ctx, picture)
        proof_ui_cases_g4.open_skills(ctx)
        saved: float = native_paper(ctx, shot(ctx, 'settings-saved-native'))
        check.expect(abs(changed - initial) >= 22 and abs(saved - changed) <= 4,
                     'native page paper did not visibly change and persist')
        check.see('paperLuma', {'initial': initial, 'control': unchanged, 'changed': changed, 'reopened': saved})
        proof_ui_cases_g2.press(ctx, widget(proof_ui_cases_g2.ui(ctx), 'action:dark-mode') or theme)
        time.sleep(0.8)
        reset: float = native_paper(ctx, shot(ctx, 'settings-restored-native'))
        check.expect(abs(reset - initial) <= 4, 'native paper did not return to its original appearance')
        check.control('close and reopen Skills without clicking the theme action', saved, unchanged, 'same paper region luma')
        return check.result(screenshot=picture)

    if check.surface == 'pack':
        return pack_theme(ctx, check)

    open_settings = settings_menu
    names: tuple[str, ...] = ('^Dark mode$', '^Aesthetic effects$') if check.surface == 'chest' else ('^Dark mode$',)
    initial_menu: dict = open_settings(ctx, check)
    initial: list[str] = [setting_label(initial_menu, name) for name in names]
    control: dict = open_settings(ctx, check)
    unchanged: list[str] = [setting_label(control, name) for name in names]
    check.expect(all(initial) and initial == unchanged, f'no-click control did not show the initial preferences: {initial}, {unchanged}')
    for name in names:
        control = choose(ctx, check, control, name)
    picture = shot(ctx, 'settings-changed-' + check.surface)
    reopened: dict = open_settings(ctx, check)
    saved: list[str] = [setting_label(reopened, name) for name in names]
    check.expect(all(new and old != new for old, new in zip(initial, saved)), f'settings did not persist: {initial}, {saved}')
    for name in names:
        reopened = choose(ctx, check, reopened, name)
    reset: dict = open_settings(ctx, check)
    check.expect([setting_label(reset, name) for name in names] == initial, 'preferences did not return to their original values')
    check.control('reopen the same settings without clicking a setting', saved, unchanged, 'rendered preference values')
    return check.result(screenshot=picture)


def open_roster(ctx: CaseContext, check: Check) -> dict:
    proof_ui_cases_g4.open_menu(ctx, 'adapt golem roster', 'Golem roster', check)
    return wait_screen(ctx, lambda found: 'Golem Roster' in title(found), 8) or {}


def rendered_window(check: Check, found: dict, label: str) -> None:
    actual: str = str(found.get('class', ''))
    if check.surface == 'native':
        check.expect(actual == 'art.arcane.adapt.client.skin.SkinScreen', f'{label}: wanted native SkinScreen, got {actual}')
    else:
        check.expect(actual.endswith('.ContainerScreen'), f'{label}: wanted container, got {actual}')
    check.see(label, {'class': actual, 'title': title(found)})


@case(*(f'golem-window-routes-{surface}' for surface in SURFACES))
def golem_window_routes(ctx: CaseContext, entry: dict) -> dict:
    import proof_golem_window

    check: Check = Check(ctx, entry['surface'])
    proof_golem_window.golem_setup(ctx, check)
    roster: dict = open_roster(ctx, check)
    rendered_window(check, roster, 'roster')
    check.expect(proof_ui_cases_g3.named(roster, r'^Iron Golem \(Gatherer\)$') is not None, 'roster lacks the bound Gatherer')
    record: dict = proof_ui_cases_g2.cargo_snapshot(ctx)
    bound: str = str(record.get('id') or '')
    check.expect(bool(bound) and record.get('mode') == 'stay', f'invalid starting golem: {record}')
    window: dict = proof_golem_window.open_window(ctx, check) or {}
    rendered_window(check, window, 'golemDetail')
    window = choose(ctx, check, window, r'^Mode: Stay$')
    moved: dict = proof_ui_cases_g2.cargo_snapshot(ctx)
    check.expect(moved.get('id') == bound and moved.get('mode') not in (None, 'stay'),
                 'clicking the golem mode did not persist its new value')
    check.see('mode', {'before': record.get('mode'), 'after': moved.get('mode')})
    channels: dict = choose(ctx, check, window, r'^Channels:')
    rendered_window(check, channels, 'channelPicker')
    check.expect('Choose Channels' in title(channels), 'golem channel picker did not open')
    channels = choose(ctx, check, channels, '^Red$')
    red: dict = proof_ui_cases_g3.named(channels, '^Red$') or {}
    check.expect('Selected' in [plain(line) for line in red.get('lore', [])],
                 'channel picker did not show Red selected')
    window = choose(ctx, check, channels, '^Back$')
    check.expect(proof_ui_cases_g3.named(window, r'^Channels:.*Red') is not None, 'return to detail did not show the selected channel')
    window = proof_golem_window.open_window(ctx, check) or {}
    check.expect(proof_ui_cases_g3.named(window, r'^Channels:.*Red') is not None, 'reopened golem did not retain Red')
    confirm: dict = choose(ctx, check, window, '^Release$')
    rendered_window(check, confirm, 'releaseConfirm')
    check.expect('Confirm' in title(confirm) and proof_ui_cases_g3.named(confirm, '^Release$') is not None,
                 'release prompt lacks the warning action')
    picture: str = shot(ctx, 'golem-release-confirm-' + check.surface)
    window = choose(ctx, check, confirm, '^Cancel$')
    cancel: list[str] = [str(entry.get('id')) for entry in proof_ui_cases_g2.proof(ctx, 'golem', 'snapshot').get('golems', [])]
    check.expect(bound in cancel and 'Iron Golem' in title(window), 'cancel changed roster or did not reopen detail')
    confirm = choose(ctx, check, window, '^Release$')
    choose(ctx, check, confirm, '^Confirm$')
    released: list[str] = [str(entry.get('id')) for entry in proof_ui_cases_g2.proof(ctx, 'golem', 'snapshot').get('golems', [])]
    roster = open_roster(ctx, check)
    check.expect(bound not in released and proof_ui_cases_g3.named(roster, '^You have no golems$') is not None,
                 'confirmed release did not remove the golem from the roster')
    check.control('cancel the same Release prompt', released, cancel, 'server bound golem UUIDs')
    return check.result(screenshot=picture)


def node_settings(found: dict) -> dict:
    names = {'priority': r'^Priority: ', 'redstone': r'^Redstone: ', 'filter': r'^(?:Whitelist|Blacklist)$',
             'area': r'^X Area: ', 'channel': r'^Channel: '}
    return {key: plain((proof_ui_cases_g3.named(found, pattern) or {}).get('name')) for key, pattern in names.items()}


def reopen_node(ctx: CaseContext) -> dict:
    close(ctx)
    use(ctx)
    return wait_screen(ctx, proof_ui_cases_g3.node_menu, 8) or {}


def collection_volume(ctx: CaseContext) -> int:
    nodes: list[dict] = proof_ui_cases_g2.proof(ctx, 'golem', 'snapshot').get('nodes', [])
    return next((int(node.get('storedVolume') or 0) for node in nodes if node.get('type') == 'collection'), 0)


@case(*(f'golem-node-settings-{surface}' for surface in SURFACES))
def golem_node_settings(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, entry['surface'])
    found: dict = proof_ui_cases_g3.open_node(ctx, check) or {}
    rendered_window(check, found, 'node')
    original: dict = node_settings(found)
    original_volume: int = collection_volume(ctx)
    check.expect(all(original.values()) and original_volume > 0, f'node controls are incomplete: {original}')
    choose(ctx, check, found, r'^Channel: ')
    found = wait_screen(ctx, lambda shown: 'Choose node channel' in title(shown), 6) or {}
    rendered_window(check, found, 'nodeChannelPicker')
    found = choose(ctx, check, found, '^Back$')
    control: dict = node_settings(found)
    check.expect(control == original and collection_volume(ctx) == original_volume,
                 'backing out of node channel picker changed node state')
    for name in (r'^Priority: ', r'^Redstone: ', r'^(?:Whitelist|Blacklist)$', r'^X Area: '):
        found = choose(ctx, check, found, name)
    found = choose(ctx, check, found, '^Channel: ')
    found = choose(ctx, check, found, '^Red$')
    saved: dict = node_settings(reopen_node(ctx))
    grown: int = collection_volume(ctx)
    picture: str = shot(ctx, 'node-settings-saved-' + check.surface)
    check.expect(all(changed and changed != original[key] for key, changed in saved.items()),
                 f'edited node values did not persist: {original} to {saved}')
    check.expect(saved['channel'] == 'Channel: Red' and grown > original_volume,
                 f'node channel or stored area did not change: {saved["channel"]}, {original_volume} to {grown}')
    check.control('back out of the same node channel picker before editing', {'values': saved, 'volume': grown},
                  {'values': control, 'volume': original_volume}, 'reopened node settings and stored work volume')
    return check.result(screenshot=picture)


def open_lattice(ctx: CaseContext, check: Check) -> dict:
    roster: dict = open_roster(ctx, check)
    found: dict = choose(ctx, check, roster, '^Bone Lattice$')
    check.expect('Bone Lattice' in title(found), 'roster did not open the Bone Lattice')
    return found


def lattice_state(found: dict) -> dict:
    options: list[dict] = menu_slots(found)
    return {'empty': sum(plain(item.get('name')) == 'Empty Lattice Slot' for item in options),
            'locked': sum(plain(item.get('name')) == 'Locked Lattice Slot' for item in options),
            'runes': [plain(item.get('name')) for item in options if plain(item.get('name')).endswith(' Rune')],
            'red': 'Selected' in [plain(line) for line in
                                  (proof_ui_cases_g3.named(found, '^Servant Channel: Red$') or {}).get('lore', [])]}


@case(*(f'golem-bone-lattice-{surface}' for surface in SURFACES))
def golem_bone_lattice(ctx: CaseContext, entry: dict) -> dict:
    import proof_golem_window

    check: Check = Check(ctx, entry['surface'])
    proof_golem_window.golem_setup(ctx, check, f'give {ctx.actor} 3 rune/ember/1 1')
    console(ctx, 'adapt set skill tragoul 30 player={actor}')
    learn(ctx, 'adapt:tragoul/skeletal_servant', 1)
    learn(ctx, 'adapt:golem/bone_frame', 2)
    found: dict = open_lattice(ctx, check)
    rendered_window(check, found, 'boneLattice')
    before: dict = lattice_state(found)
    check.expect(before == {'empty': 2, 'locked': 1, 'runes': [], 'red': False}, f'unexpected lattice setup: {before}')
    found = choose(ctx, check, found, '^Empty Lattice Slot$')
    without: dict = lattice_state(found)
    check.expect(without == before, 'empty cursor inserted something into the lattice')
    inventory_rune: dict | None = next((item for item in found.get('slots', [])
                                       if plain(item.get('name')) == 'Ember Rune'), None)
    if not check.expect(inventory_rune is not None, 'the player has no Ember Rune to seat'):
        return check.result()
    check.expect('Tier ◆◇◇' in [plain(line) for line in inventory_rune.get('lore', [])],
                 'the test inventory contains an Ember Rune of the wrong tier')
    found = click(ctx, inventory_rune)
    found = choose(ctx, check, found, '^Empty Lattice Slot$')
    found = choose(ctx, check, found, '^Servant Channel: Red$')
    found = choose(ctx, check, found, '^Back$')
    check.expect('Golem Roster' in title(found), 'lattice Back did not return to the roster')
    found = open_lattice(ctx, check)
    saved: dict = lattice_state(found)
    picture: str = shot(ctx, 'bone-lattice-saved-' + check.surface)
    check.expect(saved == {'empty': 1, 'locked': 1, 'runes': ['Ember Rune'], 'red': True},
                 f'inserted rune and selected channel did not persist: {saved}')
    seated: dict = proof_ui_cases_g3.named(found, '^Ember Rune$') or {}
    check.expect('Works at tier 1 on your servants' in [plain(line) for line in seated.get('lore', [])],
                 'the seated Ember Rune is not shown as active at tier 1')
    found = choose(ctx, check, found, '^Ember Rune$')
    recovered: dict = lattice_state(found)
    player_rune: bool = any(plain(item.get('name')) == 'Ember Rune' for item in
                            found.get('slots', [])[len(menu_slots(found)):])
    check.expect(recovered['empty'] == 2 and not recovered['runes'] and player_rune,
                 'taking the seated rune did not return it to player inventory')
    check.control('click the same empty lattice socket with no cursor item', saved, without,
                  'reopened socket contents and selected servant channel')
    return check.result(screenshot=picture)


def input_node(ctx: CaseContext, check: Check, at: dict) -> dict:
    close(ctx)
    proof_ui_cases_g2.hotbar(ctx, 1)
    found: dict = {}
    x, y, z = (int(at[axis]) for axis in ('x', 'y', 'z'))
    for height in (1.04, 1.1, 1.25):
        target: dict = look_at(ctx, (x + 0.5, y + height, z + 0.5))
        check.see(f'inputAim{height}', target)
        use(ctx)
        found = wait_screen(ctx, lambda shown: 'Input Node' in title(shown), 4) or {}
        if found:
            break
    return found


def sorter_count(ctx: CaseContext, check: Check, stock: tuple[int, int, int]) -> dict:
    count: str = ctx.rcon.lenient(f'clear {ctx.actor} minecraft:amethyst_shard 0')
    source: str = proof_ui_cases_g1.block_data(ctx, stock, 'Items[{Slot:0b}].count')
    received: re.Match[str] | None = re.search(r'Found (\d+) matching', count)
    remaining: re.Match[str] | None = re.search(r'data: (\d+)', source)
    check.expect(bool(received) or 'No items' in count, f'cannot read player amethyst count: {count}')
    check.expect(bool(remaining), f'cannot read stock slot count: {source}')
    return {'received': int(received[1]) if received else 0, 'stock': int(remaining[1]) if remaining else None}


@case(*(f'golem-sorter-fetch-{surface}' for surface in SURFACES))
def golem_sorter_fetch(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, entry['surface'])
    proof_ui_cases_g4.start(ctx, 'adapt set skill golemancy 30 player={actor}')
    learn(ctx, BINDING, 5)
    learn(ctx, 'adapt:golem/node_weaving', 5)
    learn(ctx, 'adapt:golem/copper_frame', 1)
    learn(ctx, 'adapt:golem/sorter_core', 5)
    proof_ui_cases_g2.proof(ctx, 'golem', 'clear')
    bound: dict = proof_ui_cases_g2.proof(ctx, 'golem', 'bind', 'minecraft:copper_golem', 'sorter', '3', '0')
    check.expect(bound.get('core') == 'sorter', f'fixture did not bind a Sorter: {bound}')
    proof_ui_cases_g2.proof(ctx, 'golem', 'mode', 'work')
    placed: dict = proof_ui_cases_g2.proof(ctx, 'golem', 'node', 'input', '2', '-1', '0').get('node') or {}
    x, y, z = position(ctx)
    stock: tuple[int, int, int] = (x + 4, y - 1, z)
    sx, sy, sz = stock
    console(ctx, f'setblock {sx} {sy} {sz} minecraft:barrel',
            f'item replace block {sx} {sy} {sz} container.0 with minecraft:amethyst_shard 16')
    give(ctx, 'adapt:golemancy/crook')
    proof_ui_cases_g2.hotbar(ctx, 2)
    time.sleep(0.4)
    found: dict = input_node(ctx, check, placed)
    found = choose(ctx, check, found, '^Fetch Items$')
    rendered_window(check, found, 'sorterFetch')
    check.expect('Fetch Items' in title(found), 'input node did not open Fetch Items')
    found = choose(ctx, check, found, '^Request 8 at a Time$')
    item: dict = proof_ui_cases_g3.named(found, '^Amethyst Shard$') or {}
    check.expect({'Available: 16', 'Click to request 8'} <= {plain(line) for line in item.get('lore', [])},
                 'sorter list did not show the stocked item and requested quantity')
    picture: str = shot(ctx, 'sorter-fetch-eight-' + check.surface)
    close(ctx)
    time.sleep(4)
    without: dict = sorter_count(ctx, check, stock)
    check.expect(without == {'received': 0, 'stock': 16}, f'stock changed without requesting it: {without}')
    found = input_node(ctx, check, placed)
    found = choose(ctx, check, found, '^Fetch Items$')
    found = choose(ctx, check, found, '^Request 8 at a Time$')
    choose(ctx, check, found, '^Amethyst Shard$')
    deadline: float = time.monotonic() + 35
    received: dict = sorter_count(ctx, check, stock)
    while received != {'received': 8, 'stock': 8} and time.monotonic() < deadline:
        time.sleep(1)
        received = sorter_count(ctx, check, stock)
    check.expect(received == {'received': 8, 'stock': 8}, f'Sorter did not deliver exactly eight from stock: {received}')
    check.control('close the same Fetch Items list after choosing eight without requesting a stock row',
                  received, without, 'player receipt and backing stock count')
    return check.result(screenshot=picture)


def open_keys(ctx: CaseContext, check: Check) -> dict:
    page: dict = proof_ui_cases_g4.open_skills(ctx) or {}
    book: dict | None = widget(page, 'action:book')
    if not check.expect(book is not None, 'native Skills lacks its Book options control'):
        return {}
    page = proof_ui_cases_g2.press(ctx, book)
    keys: dict | None = widget(page, 'option:keys')
    if not check.expect(keys is not None, 'Book options lacks the Keys page'):
        return {}
    proof_ui_cases_g2.press(ctx, keys)
    page = wait_ui(ctx, lambda tree: tree.get('screen') == 'adapt-keys', 8) or {}
    check.expect(page.get('screen') == 'adapt-keys', 'Book options did not open the native Keys page')
    return page


def press_editor_key(ctx: CaseContext, name: str, opens: bool) -> dict:
    close(ctx)
    ctx.session.op('key', name=name, mods=[], action='tap')
    if opens:
        found: dict = wait_screen(ctx, lambda shown: title(shown) == 'Edit HUD', 5) or screen(ctx)
    else:
        time.sleep(0.8)
        found = screen(ctx)
    return {'class': found.get('class'), 'title': title(found)}


@case('player-keys-native')
def player_keys(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, entry['surface'])
    proof_ui_cases_g4.start(ctx)
    key_name: str = 'adapt:open_hud_editor'
    key_button: str = 'keys:key:' + key_name
    reset_button: str = 'keys:reset:' + key_name
    page, binding = native_leaf(ctx, open_keys(ctx, check), key_button)
    label: str = proof_ui_cases_g2.label_of(binding)
    name: str = proof_ui_cases_g2.label_of(widget(page, 'keys:name:' + key_name))
    check.see('originalHudEditorKey', {'name': name, 'key': label})
    if not check.expect(name == 'Edit HUD' and label == 'F6', "the native Keys page did not show the fixture's F6 HUD editor binding"):
        return check.result()
    page = proof_ui_cases_g2.press(ctx, binding)
    check.expect(proof_ui_cases_g2.state_of(page, 'listening') == key_name, 'key row did not start listening')
    ctx.session.op('key', name='escape', mods=[], action='tap')
    page, binding = native_leaf(ctx, proof_ui_cases_g2.ui(ctx), key_button)
    check.expect(proof_ui_cases_g2.state_of(page, 'listening') == '' and proof_ui_cases_g2.label_of(binding) == label,
                 'Escape changed the bound key or left the row listening')
    without: dict = press_editor_key(ctx, 'f8', opens=False)
    check.expect(without['class'] is None, f'unbound F8 unexpectedly opened a screen: {without}')
    fixture: dict = press_editor_key(ctx, 'f6', opens=True)
    check.see('fixtureF6', fixture)
    check.expect(fixture['title'] == 'Edit HUD', 'the fixture F6 key did not open Edit HUD')
    _, binding = native_leaf(ctx, open_keys(ctx, check), key_button)
    if not check.expect(binding is not None, 'reopened Keys lacks the HUD editor binding'):
        return check.result()
    proof_ui_cases_g2.press(ctx, binding)
    ctx.session.op('key', name='f8', mods=[], action='tap')
    time.sleep(0.5)
    page, binding = native_leaf(ctx, proof_ui_cases_g2.ui(ctx), key_button)
    check.expect(proof_ui_cases_g2.label_of(binding).lower() == 'f8' and widget(page, reset_button) is not None,
                 'key assignment did not show F8 and Reset')
    picture: str = shot(ctx, 'keys-hud-editor-f8-native')
    with_binding: dict = press_editor_key(ctx, 'f8', opens=True)
    page, binding = native_leaf(ctx, open_keys(ctx, check), key_button)
    check.expect(with_binding['title'] == 'Edit HUD' and proof_ui_cases_g2.label_of(binding).lower() == 'f8',
                 'assigned F8 did not open Edit HUD or persist across reopening Keys')
    reset: dict | None = widget(page, reset_button)
    if check.expect(reset is not None, 'reopened Keys lacks Reset for F8'):
        proof_ui_cases_g2.press(ctx, reset)
        _, binding = native_leaf(ctx, open_keys(ctx, check), key_button)
        default_key: str = proof_ui_cases_g2.label_of(binding)
        check.see('resetKeyAfterReopen', default_key)
        check.expect(default_key == 'Not Bound', f'Reset did not persist the default unbound value: {default_key}')
    after_f8: dict = press_editor_key(ctx, 'f8', opens=False)
    after_f6: dict = press_editor_key(ctx, 'f6', opens=False)
    check.see('afterResetF8', after_f8)
    check.see('afterResetF6', after_f6)
    check.expect(after_f8 == without, 'F8 still opened a screen after Reset')
    check.expect(after_f6['class'] is None, 'the fixture F6 mapping still opened Edit HUD after Reset')
    check.control('press the same F8 after Escape cancels assigning the HUD editor key', with_binding, without,
                  'actual client screen class and title')
    _, binding = native_leaf(ctx, open_keys(ctx, check), key_button)
    if check.expect(binding is not None, 'could not restore the fixture F6 binding for later cases'):
        proof_ui_cases_g2.press(ctx, binding)
        ctx.session.op('key', name='f6', mods=[], action='tap')
        restored: dict = press_editor_key(ctx, 'f6', opens=True)
        check.expect(restored['title'] == 'Edit HUD', 'restored F6 did not open Edit HUD')
    return check.result(screenshot=picture)


def growable_options(ctx: CaseContext, check: Check) -> dict:
    command: str = 'adapt gui target=herbalism/growth_aura'
    if check.surface == 'native':
        close(ctx)
        operator(ctx)
        chat(ctx, command)
        return wait_ui(ctx, lambda tree: tree.get('screen') == 'adapt-adaptation', 8) or {}
    page: dict = proof_ui_cases_g4.open_menu(ctx, command, 'Growth Aura', check) or {}
    page = choose(ctx, check, page, '^Settings$')
    if check.surface == 'chest':
        page = choose(ctx, check, page, '^Growables$')
        check.expect('Growables' in title(page), 'Adaptation settings did not open the Growables group')
    return page


def find_growable(ctx: CaseContext, page: dict, surface: str, crop: str) -> tuple[dict, dict | None]:
    if surface == 'native':
        return native_leaf(ctx, page, 'pref:growable-' + crop.lower())
    for _ in range(8):
        found: dict | None = proof_ui_cases_g3.named(page, '^' + crop + '$')
        if found is not None:
            return page, found
        next_page: dict | None = proof_ui_cases_g4.next_page(page)
        if next_page is None:
            break
        page = click(ctx, next_page)
    return page, None


def growable_value(item: dict | None, surface: str) -> str:
    if not item:
        return ''
    if surface == 'native':
        return proof_ui_cases_g2.state_of(item, 'value').lower()
    return next((plain(line).removeprefix('Current: ').lower() for line in item.get('lore', [])
                 if re.fullmatch(r'(?:Current: )?(?:On|Off)', plain(line), re.IGNORECASE)), '')


@case(*(f'growables-preferences-{surface}' for surface in SURFACES))
def growables_preferences(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, entry['surface'])
    proof_ui_cases_g4.start(ctx, 'adapt set skill herbalism 30 player={actor}')
    learn(ctx, 'adapt:herbalism/growth_aura', 1)
    page: dict = growable_options(ctx, check)
    page, wheat = find_growable(ctx, page, check.surface, 'Wheat')
    if check.surface == 'native':
        header: dict | None = widget(page, 'pref-group:growables')
        check.expect(proof_ui_cases_g2.label_of(header) == 'Growables' and bool(proof_ui_cases_g2.state_of(header or {}, 'count')),
                     'native Growables group has no name or enabled count')
    initial: str = growable_value(wheat, check.surface)
    check.expect(initial in ('on', 'off'), f'Growables did not expose a Wheat setting: {initial!r}')
    _, wheat = find_growable(ctx, growable_options(ctx, check), check.surface, 'Wheat')
    without: str = growable_value(wheat, check.surface)
    check.expect(initial == without and wheat is not None, 'Wheat changed without a click or disappeared after reopening')
    if wheat is None:
        return check.result()
    if check.surface == 'native':
        proof_ui_cases_g2.press(ctx, wheat)
    else:
        click(ctx, wheat)
    _, wheat = find_growable(ctx, growable_options(ctx, check), check.surface, 'Wheat')
    saved: str = growable_value(wheat, check.surface)
    check.expect(saved in ('on', 'off') and saved != initial, f'Wheat did not persist its changed value: {initial}, {saved}')
    picture: str = shot(ctx, 'growables-wheat-saved-' + check.surface)
    if wheat is not None:
        if check.surface == 'native':
            proof_ui_cases_g2.press(ctx, wheat)
        else:
            click(ctx, wheat)
    _, reset = find_growable(ctx, growable_options(ctx, check), check.surface, 'Wheat')
    check.expect(growable_value(reset, check.surface) == initial, 'Wheat did not return to its original setting')
    check.control('reopen the same Growables setting without clicking Wheat', saved, without, 'persisted Wheat item preference')
    return check.result(screenshot=picture)



# With Iris absent, keep the eligible originals of each parent at their recipe floor.
# SkillAxes and SkillSwords declare the upgrade sources this leaf excludes.
BLADED_REAVER_KEPT = {
    'Axe Drop to Inventory': 1,
    'Bark Hide': 1,
    "Lucy's Log-Swapper": 1,
    'Shield Splitter': 1,
    'Crescent Guard': 1,
    'Dual Wield Stance': 1,
    'Hamstring': 1,
    'Heirloom Edge': 1,
    'Lunge Strike': 1,
    'Machete': 1,
    'Riposte Window': 1,
    'Whetstone Ritual': 1,
}


def kept_originals_on(found: dict, surface: str) -> dict:
    originals: dict = {}
    for item in found.get('slots', []):
        name: str = plain(item.get('name'))
        lore: list[str] = [plain(line) for line in item.get('lore', [])]
        state: str = next((line for line in lore if re.match(r'^Kept (at level |without learning Level )', line)), '')
        if not state:
            continue
        if surface == 'chest':
            name = re.sub(r' [IVXLCDM]+$', '', name)
        level: str = state.rsplit(' ', 1)[-1]
        originals[name] = 1 if level in ('1', 'I') else level
    return originals


def kept_shelf(ctx: CaseContext, found: dict, surface: str) -> tuple[dict, int]:
    originals: dict = {}
    pages: int = 0
    for _ in range(12):
        current: dict = kept_originals_on(found, surface)
        originals.update(current)
        pages += 1
        next_page: dict | None = proof_ui_cases_g4.next_page(found)
        if next_page is None:
            break
        shown: dict = click(ctx, next_page)
        if shown.get('slots') == found.get('slots'):
            break
        found = shown
    return originals, pages


@case('kept-originals-chest', 'kept-originals-pack')
def kept_originals(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, entry['surface'])
    proof_ui_cases_g4.start(ctx, 'adapt set skill axes 30 player={actor}', 'adapt set skill swords 30 player={actor}')
    plugins: str = ctx.rcon.lenient('plugins')
    check.see('plugins', plugins)
    names: str = plain(plugins)
    if not check.expect(re.search(r'\bAdapt\b', names) is not None and re.search(r'\bIris\b', names) is None,
                        'the isolated kept-originals case requires an Adapt server inventory without Iris'):
        return check.result()
    baseline: dict = proof_ui_cases_g4.open_menu(ctx, 'adapt gui target=axes', 'unmutated Axes', check) or {}
    without, control_pages = kept_shelf(ctx, baseline, check.surface)
    check.expect(not without and proof_ui_cases_g3.named(baseline, '^Kept without learning$') is None,
                 f'unmutated Axes listed kept originals: {without}')
    found: dict = proof_ui_cases_g4.open_menu(ctx, 'adapt mutate lead=axes partner=swords', 'Bladed Reaver', check) or {}
    check.expect('Bladed Reaver' in title(found), 'merged Axes and Swords did not open Bladed Reaver')
    if check.surface == 'chest':
        found = choose(ctx, check, found, '^Kept without learning$')
        check.expect('Kept without learning' in title(found), 'Bladed Reaver did not open its Kept originals list')
    originals, pages = kept_shelf(ctx, found, check.surface)
    check.see('pagesInspected', {'control': control_pages, 'mutation': pages})
    check.expect(originals == BLADED_REAVER_KEPT, f'Bladed Reaver kept rows or levels differ: {originals}')
    picture: str = shot(ctx, 'bladed-reaver-kept-' + check.surface)
    if 'Machete' not in kept_originals_on(screen(ctx), check.surface):
        for _ in range(pages):
            active: dict = screen(ctx)
            if 'Machete' in kept_originals_on(active, check.surface):
                break
            previous: dict | None = proof_ui_cases_g3.named(active, r'^(Previous|Previous page)$')
            if previous is None:
                break
            click(ctx, previous)
    detail: dict = choose(ctx, check, screen(ctx), r'^Machete(?:$| )')
    check.expect('Machete' in title(detail), 'the Machete row did not open the original adaptation')
    check.control('open the same Axes skill page before merging with Swords', originals, without,
                  'exact rendered kept original adaptation levels')
    return check.result(screenshot=picture)
