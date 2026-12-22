"""Bespoke real-client cases for item interactions that need their own gesture sequence: the backpack in both storage
modes, the chalk wand, the redstone remote, the bandolier and the prospector's charge. Each case grants what the item
needs through /adaptqa proof, drives the hidden client with real input, and asserts on the server's item data."""
from __future__ import annotations

import json
import re
import time
from pathlib import Path

import proof_bridge as pb
from proof_cases import CaseContext, blocked, control, outcome, position

DATA: str = 'components."minecraft:custom_data".PublicBukkitValues'
BACKPACK: str = 'crafting/backpack'
BACKPACKS: str = 'adapt:crafting/backpacks'
PLAYER_SLOTS: int = 36


# Shared -------------------------------------------------------------------------------------------------------------

def learn(ctx: CaseContext, adaptation: str, level: int = 1) -> dict:
    reply: dict | None = pb.proof(ctx.rcon, 'learn', ctx.actor, adaptation, str(level))
    if reply is None:
        raise RuntimeError('the fixture has no console proof learn')
    return reply


UPGRADES: Path = Path(__file__).resolve().parents[2] / 'gameplay' / 'upgrades'


UPGRADE_PARTNER: dict[str, str] = {'brewing': 'herbalism', 'pickaxe': 'excavation'}


def learn_upgrade(ctx: CaseContext, upgrade: str, level: int = 1) -> list[dict]:
    """An upgrade is holdable only on a mutated skill (SkillUpgrades.holdable) and runs on the adaptations it fuses:
    learn those at level 5 while the skill is plain, mutate it with a partner, then learn the upgrade."""
    fuses: list[str] = []
    for document in sorted(UPGRADES.glob('*.json')):
        for entry in json.loads(document.read_text()).get('upgrades', []):
            if entry.get('name') == upgrade:
                fuses = list(entry.get('fuses', []))
    line: str = upgrade.split(':', 1)[1].split('/', 1)[0]
    partner: str = UPGRADE_PARTNER[line]
    ctx.rcon.lenient(f'adapt unmutate all player={ctx.actor}')
    ctx.rcon.command(f'adapt set skill {line} 100 player={ctx.actor}')
    ctx.rcon.command(f'adapt set skill {partner} 100 player={ctx.actor}')
    replies: list[dict] = [learn(ctx, fused, 5) for fused in fuses]
    ctx.rcon.command(f'adaptqa demo mutate {ctx.actor} {line} {partner}')
    replies.append(learn(ctx, upgrade, level))
    failed: list[dict] = [reply for reply in replies if reply.get('ok') is False]
    if failed:
        raise RuntimeError('proof learn refused: ' + json.dumps(failed)[:600])
    return replies


def proof_give(ctx: CaseContext, name: str, amount: int = 1) -> dict:
    reply: dict | None = pb.proof(ctx.rcon, 'give', ctx.actor, name, str(amount))
    if reply is None:
        raise RuntimeError('the fixture has no console proof give')
    return reply


def fresh(ctx: CaseContext) -> None:
    """Arena set, empty inventory, hotbar slot 1 selected, looking level to the south."""
    ctx.stage.set('arena')
    ctx.rcon.command('clear ' + ctx.actor)
    ctx.session.op('key', name='1', mods=[], action='tap')
    ctx.adapter.command('look', yaw=0.0, pitch=0.0)
    time.sleep(0.4)


def entity_data(ctx: CaseContext, path: str) -> str:
    return ctx.rcon.lenient(f'data get entity {ctx.actor} {path}').strip()


def item_data(ctx: CaseContext, slot: str) -> str:
    """The PublicBukkitValues of an inventory entry ('SelectedItem' or 'Inventory[{Slot:0b}]'), as SNBT text."""
    return entity_data(ctx, f'{slot}.{DATA}')


def json_field(snbt: str, key: str) -> str | None:
    """A field of a JSON string stored under a PDC key, read from the escaped SNBT text."""
    match: re.Match[str] | None = re.search(r'\\?"' + re.escape(key) + r'\\?"\s*:\s*(\\?"[^"\\]*\\?"|[-\w.]+|\[[^\]]*\])', snbt)
    return match.group(1).replace('\\"', '"') if match else None


def wait_screen(ctx: CaseContext, timeout: float = 8.0) -> dict:
    return ctx.session.op('wait-screen', timeout=timeout + 4, **{'class': 'AbstractContainerScreen', 'timeoutMs': int(timeout * 1000),
                                                                  'none': False})['screen']


def screen(ctx: CaseContext) -> dict:
    return ctx.session.state().get('screen') or {}


def slot_at(found: dict, index: int) -> dict:
    return next((entry for entry in found.get('slots', []) if int(entry.get('index', -1)) == index), {})


def menu_size(found: dict) -> int:
    return max(0, len(found.get('slots', [])) - PLAYER_SLOTS)


def menu_items(found: dict) -> list[str]:
    size: int = menu_size(found)
    return [str(entry.get('item')) for entry in found.get('slots', []) if int(entry.get('index', -1)) < size and entry.get('item')]


def close(ctx: CaseContext) -> None:
    if ctx.session.state().get('screen') is not None:
        ctx.session.op('key', name='escape', mods=[], action='tap')
        time.sleep(0.6)


def look_block(ctx: CaseContext, block: tuple[int, int, int], face: tuple[float, float, float] = (0.5, 0.5, 0.0)) -> dict:
    x, y, z = block
    pb.look_at(ctx.adapter, (x + face[0], y + face[1], z + face[2]))
    time.sleep(0.4)
    return ctx.session.state().get('player', {}).get('target', {})


def actionbar(ctx: CaseContext) -> list[str]:
    return [str(notice.get('text', '')) for notice in ctx.session.state().get('events', {}).get('actionbar', [])][-8:]


def sneaking(ctx: CaseContext, down: bool) -> None:
    ctx.session.op('hold', action='sneak', down=down, ticks=0)
    time.sleep(0.3)


# Backpack -----------------------------------------------------------------------------------------------------------

def backpack(ctx: CaseContext, mode: str) -> tuple[str, dict]:
    """A backpack of the mode in hotbar slot 1, the crafting adaptation learned. A given backpack takes the server's
    default mode (SLOTS); a Bundle one is crafted at a table with the storage preference set to BUNDLE."""
    fresh(ctx)
    learned: dict = learn(ctx, BACKPACKS, 1)
    if mode == 'SLOTS':
        given: dict = proof_give(ctx, BACKPACK)
        return mode_of(ctx), {'learned': learned.get('command'), 'given': given.get('slots')}
    ctx.rcon.command(f'adaptqa demo preference {ctx.actor} {BACKPACKS} storage BUNDLE')
    return craft_backpack(ctx)


def mode_of(ctx: CaseContext, slot: str = 'Inventory[{Slot:0b}]') -> str:
    return str(json_field(item_data(ctx, slot), 'mode') or '').strip('"')


def craft_backpack(ctx: CaseContext) -> tuple[str, dict]:
    x, y, z = position(ctx)
    table: tuple[int, int, int] = (x, y, z + 2)
    ctx.rcon.command(f'setblock {table[0]} {table[1]} {table[2]} minecraft:crafting_table')
    ctx.rcon.command(f'item replace entity {ctx.actor} inventory.0 with minecraft:leather 8')
    ctx.rcon.command(f'item replace entity {ctx.actor} inventory.1 with minecraft:chest 1')
    look_block(ctx, table, (0.5, 0.5, 0.05))
    ctx.session.op('press-action', action='use')
    found: dict = wait_screen(ctx)
    size: int = menu_size(found)
    leather: dict = slot_at(found, size)
    chest: dict = slot_at(found, size + 1)
    ctx.session.op('click', x=leather['x'], y=leather['y'], button='left', mods=[], count=1)
    time.sleep(0.2)
    for grid in (1, 2, 3, 4, 6, 7, 8, 9):
        target: dict = slot_at(found, grid)
        ctx.session.op('click', x=target['x'], y=target['y'], button='right', mods=[], count=1)
        time.sleep(0.15)
    ctx.session.op('click', x=chest['x'], y=chest['y'], button='left', mods=[], count=1)
    time.sleep(0.2)
    centre: dict = slot_at(found, 5)
    ctx.session.op('click', x=centre['x'], y=centre['y'], button='left', mods=[], count=1)
    time.sleep(0.8)
    result: dict = slot_at(screen(ctx), 0)
    if not result.get('item'):
        close(ctx)
        raise AssertionError('the crafting table shows no backpack for 8 leather around a chest: ' + json.dumps(screen(ctx).get('slots', [])[:10]))
    ctx.session.op('click', x=result['x'], y=result['y'], button='left', mods=['shift'], count=1)
    time.sleep(0.8)
    close(ctx)
    ctx.rcon.command(f'setblock {table[0]} {table[1]} {table[2]} minecraft:air')
    ctx.rcon.lenient(f'clear {ctx.actor} minecraft:leather')
    ctx.rcon.lenient(f'clear {ctx.actor} minecraft:chest')
    for slot in range(36):
        path: str = f'Inventory[{{Slot:{slot}b}}]'
        if 'adapt' in item_data(ctx, path) and json_field(item_data(ctx, path), 'mode'):
            if slot != 0:
                ctx.rcon.command(f'item replace entity {ctx.actor} hotbar.0 from entity {ctx.actor} {slot_name(slot)}')
                ctx.rcon.command(f'item replace entity {ctx.actor} {slot_name(slot)} with minecraft:air')
            break
    ctx.session.op('key', name='1', mods=[], action='tap')
    time.sleep(0.4)
    return mode_of(ctx), {'crafted': result.get('name')}


def slot_name(slot: int) -> str:
    return f'hotbar.{slot}' if slot < 9 else f'inventory.{slot - 9}'


def open_backpack(ctx: CaseContext) -> dict:
    ctx.adapter.command('look', yaw=0.0, pitch=-30.0)
    time.sleep(0.3)
    ctx.session.op('press-action', action='use')
    found: dict = wait_screen(ctx)
    time.sleep(0.5)
    return screen(ctx) or found


def backpack_deposit(ctx: CaseContext, entry: dict, mode: str) -> dict:
    """Click, shift-click, number key and offhand swap each move one stack into the open backpack; a second backpack is
    refused; the stacks are still there after closing and opening it again."""
    found_mode, setup = backpack(ctx, mode)
    if found_mode != mode:
        return outcome('fail', error=f'the backpack is in mode {found_mode or "?"}, not {mode}', setup=setup)
    for command in ('inventory.0 with minecraft:dirt 16', 'hotbar.2 with minecraft:cobblestone 16', 'hotbar.3 with minecraft:oak_planks 16',
                    'weapon.offhand with minecraft:oak_log 4'):
        ctx.rcon.command(f'item replace entity {ctx.actor} {command}')
    proof_give(ctx, BACKPACK)
    ctx.adapter.command('clear-events')
    found: dict = open_backpack(ctx)
    size: int = menu_size(found)
    steps: dict[str, list[str]] = {}
    dirt: dict = slot_at(found, size)
    first: dict = slot_at(found, 0)
    ctx.session.op('click', x=dirt['x'], y=dirt['y'], button='left', mods=[], count=1)
    time.sleep(0.2)
    ctx.session.op('click', x=first['x'], y=first['y'], button='left', mods=[], count=1)
    time.sleep(0.6)
    steps['click'] = menu_items(screen(ctx))
    cobble: dict = slot_at(found, size + 27 + 2)
    ctx.session.op('click', x=cobble['x'], y=cobble['y'], button='left', mods=['shift'], count=1)
    time.sleep(0.6)
    steps['shiftClick'] = menu_items(screen(ctx))
    ctx.session.op('mouse-move', ticks=0, x=slot_at(found, 2)['x'], y=slot_at(found, 2)['y'])
    time.sleep(0.2)
    ctx.session.op('key', name='4', mods=[], action='tap')
    time.sleep(0.6)
    steps['numberKey'] = menu_items(screen(ctx))
    ctx.session.op('mouse-move', ticks=0, x=slot_at(found, 3)['x'], y=slot_at(found, 3)['y'])
    time.sleep(0.2)
    ctx.session.op('key', name='f', mods=[], action='tap')
    time.sleep(0.6)
    steps['offhandSwap'] = menu_items(screen(ctx))
    spare: dict = next((entry for entry in screen(ctx).get('slots', []) if int(entry['index']) >= size
                        and int(entry['index']) != size + 27 and 'backpack' in str(entry.get('name', '')).lower()), {})
    if spare:
        ctx.session.op('click', x=spare['x'], y=spare['y'], button='left', mods=['shift'], count=1)
        time.sleep(0.6)
    steps['nestedBackpack'] = menu_items(screen(ctx))
    refused: list[str] = actionbar(ctx)
    close(ctx)
    time.sleep(0.6)
    reopened: list[str] = menu_items(open_backpack(ctx))
    close(ctx)
    expected: dict[str, str] = {'click': 'minecraft:dirt', 'shiftClick': 'minecraft:cobblestone', 'numberKey': 'minecraft:oak_planks',
                                'offhandSwap': 'minecraft:oak_log'}
    failures: list[str] = [name + ': ' + item + ' did not enter the backpack' for name, item in expected.items() if item not in steps[name]]
    failures += [item + ' was not kept after reopening' for item in expected.values() if item not in reopened]
    kept: dict[str, str] = {'numberKey': entity_data(ctx, 'Inventory[{Slot:3b}].id'), 'offhandSwap': entity_data(ctx, 'equipment.offhand.id')}
    if not spare:
        failures.append('no second backpack in the inventory to try nesting')
    elif len(steps['nestedBackpack']) != len(steps['offhandSwap']):
        failures.append('a backpack went into the backpack')
    evidence: dict = {'mode': found_mode, 'setup': setup, 'window': {'class': found.get('class'), 'title': found.get('title'), 'size': size},
                      'steps': steps, 'reopened': reopened, 'actionbar': refused, 'keptWithPlayer': kept,
                      'surface': 'native',
                      'control': control('the deposits (the same window read when it first opened)', reopened, menu_items(found),
                                         'items in the backpack window')}
    return outcome('fail' if failures else 'pass', **({'error': '; '.join(failures)} if failures else {}), **evidence)


def backpack_guard(ctx: CaseContext, entry: dict, mode: str) -> dict:
    """With the backpack open, clicking, shift-clicking, number-keying and offhand-swapping the backpack itself are
    all refused: it stays in hotbar slot 1 and never enters its own window."""
    found_mode, setup = backpack(ctx, mode)
    if found_mode != mode:
        return outcome('fail', error=f'the backpack is in mode {found_mode or "?"}, not {mode}', setup=setup)
    found: dict = open_backpack(ctx)
    identity: str | None = json_field(item_data(ctx, 'Inventory[{Slot:0b}]'), 'id')
    size: int = menu_size(found)
    own: dict = slot_at(found, size + 27)
    attempts: dict[str, dict] = {}

    def check(name: str) -> None:
        time.sleep(0.6)
        current: dict = screen(ctx)
        attempts[name] = {'open': current.get('class') is not None, 'inWindow': [item for item in menu_items(current)],
                          'hotbar': json_field(item_data(ctx, 'Inventory[{Slot:0b}]'), 'id'),
                          'cursor': str((ctx.session.state().get('player', {}) or {}).get('cursor', ''))[:120]}

    ctx.session.op('click', x=own['x'], y=own['y'], button='left', mods=[], count=1)
    check('click')
    if screen(ctx).get('class') is None:
        found = open_backpack(ctx)
    ctx.session.op('click', x=own['x'], y=own['y'], button='left', mods=['shift'], count=1)
    check('shiftClick')
    if screen(ctx).get('class') is None:
        found = open_backpack(ctx)
    ctx.session.op('mouse-move', ticks=0, x=slot_at(found, 0)['x'], y=slot_at(found, 0)['y'])
    time.sleep(0.2)
    ctx.session.op('key', name='1', mods=[], action='tap')
    check('numberKey')
    if screen(ctx).get('class') is None:
        found = open_backpack(ctx)
    ctx.session.op('mouse-move', ticks=0, x=own['x'], y=own['y'])
    time.sleep(0.2)
    ctx.session.op('key', name='f', mods=[], action='tap')
    check('offhandSwap')
    if screen(ctx).get('class') is None:
        found = open_backpack(ctx)
    ctx.rcon.command(f'item replace entity {ctx.actor} hotbar.1 with minecraft:dirt 16')
    time.sleep(0.4)
    plain: dict = slot_at(screen(ctx), size + 27 + 1)
    ctx.session.op('click', x=plain['x'], y=plain['y'], button='left', mods=['shift'], count=1)
    time.sleep(0.6)
    plain_moved: list[str] = menu_items(screen(ctx))
    close(ctx)
    time.sleep(0.5)
    after: str | None = json_field(item_data(ctx, 'Inventory[{Slot:0b}]'), 'id')
    offhand: str = entity_data(ctx, 'equipment.offhand')
    failures: list[str] = [name + ': the backpack left hotbar slot 1' for name, step in attempts.items() if step['hotbar'] != identity]
    failures += [name + ': the backpack shows inside its own window' for name, step in attempts.items()
                 if any('leather' in item or 'bundle' in item for item in step['inWindow'])]
    if after != identity:
        failures.append('the backpack is not in hotbar slot 1 after closing')
    if 'Found no elements' not in offhand and 'adapt' in offhand:
        failures.append('the backpack ended up in the off hand')
    evidence: dict = {'mode': found_mode, 'setup': setup, 'backpackId': identity, 'attempts': attempts, 'offhand': offhand[-200:],
                      'window': {'class': found.get('class'), 'size': size}, 'surface': 'native',
                      'control': control('the guard (a plain dirt stack shift-clicked the same way, which the guard does not cover)',
                                         attempts['shiftClick']['inWindow'], plain_moved, 'items in the backpack window after a shift-click')}
    return outcome('fail' if failures else 'pass', **({'error': '; '.join(failures)} if failures else {}), **evidence)


# Chalk wand, redstone remote, bandolier, prospector's charge ----------------------------------------------------------

CHALK_KEYS: tuple[str, ...] = ('adapt:architect_chalk_world', 'adapt:architect_chalk_points', 'adapt:architect_chalk_plane')


def chalk_clear(ctx: CaseContext, entry: dict) -> dict:
    """Left-click a block starts a chalk plan on the wand; sneak plus a click into the air clears it."""
    fresh(ctx)
    learn(ctx, 'adapt:architect/chalk_line', 1)
    proof_give(ctx, 'architect/chalk/wand')
    x, y, z = position(ctx)
    block: tuple[int, int, int] = (x, y, z + 2)
    ctx.rcon.command(f'setblock {block[0]} {block[1]} {block[2]} minecraft:stone')
    ctx.adapter.command('clear-events')
    target: dict = look_block(ctx, block, (0.5, 0.5, 0.0))
    ctx.session.op('press-action', action='attack')
    time.sleep(0.8)
    planned: str = item_data(ctx, 'SelectedItem')
    started: list[str] = actionbar(ctx)
    ctx.adapter.command('look', yaw=0.0, pitch=-70.0)
    sneaking(ctx, True)
    ctx.session.op('press-action', action='attack')
    time.sleep(0.8)
    sneaking(ctx, False)
    cleared: str = item_data(ctx, 'SelectedItem')
    held: str = entity_data(ctx, 'SelectedItem.id')
    evidence: dict = {'target': target, 'planned': planned[-400:], 'cleared': cleared[-400:], 'held': held, 'actionbar': actionbar(ctx),
                      'startActionbar': started, 'surface': 'native',
                      'control': control('the sneak click into the air (the same wand read before it)',
                                         [key for key in CHALK_KEYS if key in cleared], [key for key in CHALK_KEYS if key in planned],
                                         'chalk plan keys on the wand')}
    failures: list[str] = []
    if not any(key in planned for key in CHALK_KEYS):
        failures.append('the left-click on the block stored no chalk plan on the wand')
    if any(key in cleared for key in CHALK_KEYS):
        failures.append('sneak plus a click into the air left the plan on the wand')
    if 'Found no elements' in held:
        failures.append('the wand left the hand')
    return outcome('fail' if failures else 'pass', **({'error': '; '.join(failures)} if failures else {}), **evidence)


REMOTE_KEY: str = 'adapt:1798296241'


def remote_link(ctx: CaseContext, entry: dict) -> dict:
    """Sneak plus a left-click on a lever links the Redstone Remote to it; a right-click afterwards pulses it."""
    fresh(ctx)
    learn(ctx, 'adapt:architect/wireless_redstone', 1)
    proof_give(ctx, 'architect/bound_redstone_torch')
    x, y, z = position(ctx)
    lever: tuple[int, int, int] = (x, y, z + 3)
    ctx.rcon.command(f'setblock {lever[0]} {lever[1] - 1} {lever[2]} minecraft:stone')
    ctx.rcon.command(f'setblock {lever[0]} {lever[1]} {lever[2]} minecraft:lever[face=floor,facing=north]')
    before: str = item_data(ctx, 'SelectedItem')
    target: dict = look_block(ctx, lever, (0.5, 0.15, 0.5))
    sneaking(ctx, True)
    ctx.session.op('press-action', action='attack')
    time.sleep(1.0)
    sneaking(ctx, False)
    time.sleep(0.5)
    linked: str = item_data(ctx, 'SelectedItem')
    lever_before: str = ctx.rcon.lenient(f'execute if block {lever[0]} {lever[1]} {lever[2]} minecraft:lever[powered=true]').strip()
    ctx.adapter.command('look', yaw=0.0, pitch=-70.0)
    time.sleep(0.3)
    ctx.session.op('press-action', action='use')
    time.sleep(0.6)
    lever_after: str = ctx.rcon.lenient(f'execute if block {lever[0]} {lever[1]} {lever[2]} minecraft:lever[powered=true]').strip()
    present: str = ctx.rcon.lenient(f'execute if block {lever[0]} {lever[1]} {lever[2]} minecraft:lever').strip()
    location: str | None = json_field(linked, 'location')
    evidence: dict = {'target': target, 'before': before[-300:], 'linked': linked[-400:], 'location': location,
                      'leverPoweredBefore': lever_before, 'leverPoweredAfterRightClick': lever_after, 'leverStill': present,
                      'actionbar': actionbar(ctx), 'surface': 'native',
                      'control': control('the sneak left-click on the lever (the same remote read before it)', linked[-400:],
                                         before[-400:], "the remote's link data")}
    if REMOTE_KEY not in linked or location in (None, 'null'):
        return outcome('fail', error='sneak plus a left-click on the lever stored no link on the remote', **evidence)
    if 'passed' not in present.lower():
        return outcome('fail', error='the sneak left-click broke the lever instead of linking it', **evidence)
    return outcome('pass', **evidence)


BANDOLIER_KEY: str = 'adapt:brewing/tool/bandolier'


def bandolier_active(ctx: CaseContext) -> str | None:
    return json_field(item_data(ctx, 'SelectedItem'), 'active')


def bandolier_scroll(ctx: CaseContext, sneak: bool) -> dict:
    """One scroll notch with the bandolier in hotbar slot 1, sneaking or not: the bandolier's active potion and the
    selected hotbar slot after it. Hotbar slot 1 is selected again afterwards."""
    if sneak:
        sneaking(ctx, True)
    ctx.session.op('scroll', amount=-1.0)
    time.sleep(0.8)
    if sneak:
        sneaking(ctx, False)
    seen: dict = {'active': json_field(item_data(ctx, 'Inventory[{Slot:0b}]'), 'active'),
                  'slot': entity_data(ctx, 'SelectedItemSlot').rsplit(':', 1)[-1].strip()}
    ctx.session.op('key', name='1', mods=[], action='tap')
    time.sleep(0.4)
    return seen


def bandolier_cycle(ctx: CaseContext, entry: dict) -> dict:
    """Two potions loaded by right-click; sneak plus the scroll wheel moves the active potion while the bandolier stays
    selected. The control is the same scroll without sneaking: the hotbar moves and the active potion does not.
    The swap-hands key is a bandolier gesture only where bindings reach the server (BindingRoute.keyed needs a
    BindingPort, which only the mod adapters provide), so on this Bukkit lane it stays the vanilla swap."""
    fresh(ctx)
    learn_upgrade(ctx, 'adapt:brewing/upgrade/master_distiller')
    proof_give(ctx, 'brewing/tool/bandolier')
    ctx.rcon.command(f'item replace entity {ctx.actor} weapon.offhand with minecraft:potion[minecraft:potion_contents={{potion:"minecraft:swiftness"}}]')
    ctx.rcon.command(f'item replace entity {ctx.actor} inventory.0 with minecraft:potion[minecraft:potion_contents={{potion:"minecraft:strength"}}]')
    ctx.adapter.command('look', yaw=0.0, pitch=-60.0)
    time.sleep(0.3)
    for _ in range(2):
        ctx.session.op('press-action', action='use')
        time.sleep(0.8)
    loaded: str = item_data(ctx, 'SelectedItem')
    start: str | None = bandolier_active(ctx)
    plain: dict = bandolier_scroll(ctx, False)
    sneaked: dict = bandolier_scroll(ctx, True)
    held: str = entity_data(ctx, 'SelectedItem.id')
    evidence: dict = {'loaded': loaded[-400:], 'activeStart': start, 'plainScroll': plain, 'sneakScroll': sneaked, 'held': held,
                      'surface': 'native',
                      'control': control('sneaking (the same scroll notch, standing)', sneaked, plain, 'active, slot')}
    failures: list[str] = []
    if BANDOLIER_KEY not in loaded or start is None:
        failures.append('the bandolier loaded no potion')
    if sneaked.get('active') in (None, start):
        failures.append('sneak plus scroll did not cycle the active potion')
    if sneaked.get('slot') != '0':
        failures.append('the sneak scroll moved the selected hotbar slot')
    if 'minecraft:leather' not in held:
        failures.append('the bandolier left the main hand')
    return outcome('fail' if failures else 'pass', **({'error': '; '.join(failures)} if failures else {}), **evidence)


def charge_count(ctx: CaseContext) -> int:
    text: str = entity_data(ctx, 'Inventory[{Slot:0b}].count')
    match: re.Match[str] | None = re.search(r'(\d+)\s*$', text)
    return int(match.group(1)) if match and 'Found no elements' not in text else 0


def face_air(ctx: CaseContext, centre: tuple[int, int, int]) -> list[str]:
    """The 3x3 face around centre that is air, as 'dx,dy' offsets."""
    cx, cy, cz = centre
    found: list[str] = []
    for dx in (-1, 0, 1):
        for dy in (-1, 0, 1):
            reply: str = ctx.rcon.lenient(f'execute if block {cx + dx} {cy + dy} {cz} minecraft:air').strip()
            if 'passed' in reply.lower():
                found.append(f'{dx},{dy}')
    return found


def prospector_charge(ctx: CaseContext, entry: dict) -> dict:
    """Right-click stone with a charge (pickaxe on the hotbar) sets it; switching to the pickaxe before the 3 s fuse lets
    it detonate and break the stone around the target."""
    fresh(ctx)
    learn_upgrade(ctx, 'adapt:pickaxe/upgrade/earthshaker')
    proof_give(ctx, 'pickaxe/tool/prospectors_charge', 2)
    ctx.rcon.command(f'item replace entity {ctx.actor} hotbar.1 with minecraft:iron_pickaxe')
    x, y, z = position(ctx)
    centre: tuple[int, int, int] = (x, y + 1, z + 4)
    cx, cy, cz = centre
    ctx.rcon.command(f'fill {cx - 1} {cy - 1} {cz} {cx + 1} {cy + 1} {cz + 2} minecraft:stone')
    ctx.adapter.command('clear-events')
    before: int = charge_count(ctx)
    target: dict = look_block(ctx, centre, (0.5, 0.5, 0.0))
    ctx.session.op('press-action', action='use')
    time.sleep(0.5)
    after_use: int = charge_count(ctx)
    unfused: list[str] = face_air(ctx, centre)
    ctx.session.op('key', name='2', mods=[], action='tap')
    time.sleep(4.5)
    broken: list[str] = face_air(ctx, centre)
    durability: str = entity_data(ctx, 'Inventory[{Slot:1b}].components."minecraft:damage"')
    ctx.rcon.lenient(f'fill {cx - 3} {cy - 3} {cz - 2} {cx + 3} {cy + 3} {cz + 4} minecraft:air')
    ctx.rcon.lenient('kill @e[type=minecraft:item,distance=..16]')
    evidence: dict = {'target': target, 'chargesBefore': before, 'chargesAfterUse': after_use, 'brokenFaceBlocks': broken,
                      'pickaxeDamage': durability[-120:], 'actionbar': actionbar(ctx), 'surface': 'native',
                      'control': control('the fuse (the same face read right after the charge was set)', broken, unfused,
                                         'air blocks on the charged face')}
    failures: list[str] = []
    if after_use != before - 1:
        failures.append(f'the right-click did not set one charge ({before} -> {after_use})')
    if '0,0' not in broken:
        failures.append('the stone at the charge did not break after the fuse')
    return outcome('fail' if failures else 'pass', **({'error': '; '.join(failures)} if failures else {}), **evidence)


CASES: dict[str, object] = {
    'adapt:backpack#slots#bp_slots_mode_click': lambda ctx, entry: backpack_deposit(ctx, entry, 'SLOTS'),
    'adapt:backpack#bundle#bp_slots_mode_click': lambda ctx, entry: backpack_deposit(ctx, entry, 'BUNDLE'),
    'adapt:backpack#slots#bp_backing_guard': lambda ctx, entry: backpack_guard(ctx, entry, 'SLOTS'),
    'adapt:backpack#bundle#bp_backing_guard': lambda ctx, entry: backpack_guard(ctx, entry, 'BUNDLE'),
    'adapt:chalk/wand#chalk_sneak_air': chalk_clear,
    'adapt:bound_redstone_torch#remote_sneak_left_block': remote_link,
    'adapt:brewing/tool/bandolier#band_cycle': bandolier_cycle,
    'adapt:pickaxe/tool/prospectors_charge#pc_right_block': prospector_charge,
}
