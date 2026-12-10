"""Real-client cases that need a modded (Fabric) server: Paper leaves out the engine features they ride on
(GRAVITY_FRAMES for Gravity Shift, the LayerPort for the worn backpack layer, the BindingPort behind the bandolier's
key bindings), so the lane runs them against the Adapt
Fabric server with the same hidden client. No gameplay fixture exists there; only /adapt admin commands and vanilla
commands are used, and the client bridge supplies position and the Adapt layers the server sent."""
from __future__ import annotations

import base64
from binascii import Error as Base64Error
import json
import math
import re
import time
from dataclasses import dataclass
from pathlib import Path
from types import SimpleNamespace

from proof_cases import outcome

GRAVITY: str = 'architect/gravity_shift'
PLATFORM_Y: int = 120


@dataclass
class ModdedContext:
    session: object
    actor: str
    report_dir: Path
    history: list[dict]

    def rcon(self, command: str) -> str:
        reply: str = self.session.rcon(command)
        self.history.append({'command': command, 'reply': reply.strip()[:300]})
        return reply

    def player(self) -> dict:
        return self.session.state().get('player', {}) or {}


def platform(ctx: ModdedContext) -> tuple[float, float, float]:
    """A 9x9 stone floor high in the air with nothing around it, the actor standing in its middle."""
    ctx.rcon(f'fill -4 {PLATFORM_Y} -4 4 {PLATFORM_Y} 4 minecraft:stone')
    ctx.rcon(f'fill -6 {PLATFORM_Y + 1} -6 6 {PLATFORM_Y + 8} 6 minecraft:air')
    ctx.rcon(f'tp {ctx.actor} 0.5 {PLATFORM_Y + 1} 0.5 0 0')
    ctx.rcon(f'effect clear {ctx.actor}')
    time.sleep(1.5)
    place: dict = ctx.player()
    return float(place.get('x', 0)), float(place.get('y', 0)), float(place.get('z', 0))


def drift(ctx: ModdedContext, seconds: float) -> list[dict]:
    samples: list[dict] = []
    deadline: float = time.monotonic() + seconds
    while time.monotonic() < deadline:
        place: dict = ctx.player()
        samples.append({key: round(float(place.get(key, 0)), 3) for key in ('x', 'y', 'z')})
        time.sleep(0.25)
    return samples


def turn(ctx: ModdedContext, key: str) -> None:
    """The default Gravity Shift chord: Shift held, arrow key tapped."""
    ctx.session.op('key', name=key, mods=['shift'], action='tap')


def horizontal(samples: list[dict], start: tuple[float, float, float]) -> float:
    return max((math.hypot(sample['x'] - start[0], sample['z'] - start[2]) for sample in samples), default=0.0)


def gravity_shift(ctx: ModdedContext, entry: dict) -> dict:
    """Shift+Left before learning moves nothing; after learning Gravity Shift III the same chord turns the player's
    gravity sideways, so they fall off the platform horizontally with no movement key held."""
    ctx.rcon(f'adapt set adaptation {GRAVITY} 0 force=true player={ctx.actor}')
    ctx.rcon(f'adapt set skill architect 100 player={ctx.actor}')
    start: tuple[float, float, float] = platform(ctx)
    turn(ctx, 'left')
    control: list[dict] = drift(ctx, 3.0)
    learned: str = ctx.rcon(f'adapt set adaptation {GRAVITY} 3 force=true player={ctx.actor}')
    time.sleep(1.0)
    start = platform(ctx)
    ctx.session.op('clear-events')
    turn(ctx, 'left')
    shifted: list[dict] = drift(ctx, 3.0)
    events: dict = ctx.session.state().get('events', {})
    ctx.rcon(f'adapt set adaptation {GRAVITY} 0 force=true player={ctx.actor}')
    platform(ctx)
    evidence: dict = {'binding': 'Shift+Left (adapt:architect/gravity_left)', 'learn': learned.strip()[:300], 'start': start,
                      'controlMaxHorizontal': round(horizontal(control, start), 3), 'shiftedMaxHorizontal': round(horizontal(shifted, start), 3),
                      'shiftedSamples': shifted[::2], 'controlSamples': control[::3], 'actionbar': events.get('actionbar', [])[-6:],
                      'surface': 'modded client on the Adapt Fabric server', 'commands': ctx.history[-20:],
                      'control': {'ran': True, 'setupOk': bool(control) and bool(shifted) and 'error' not in learned.lower(), 'measure': 'movedSideways',
                                  'positive': horizontal(shifted, start) >= 1.5, 'negative': horizontal(control, start) >= 1.5,
                                  'differs': bool(control) and bool(shifted) and (horizontal(shifted, start) >= 1.5) != (horizontal(control, start) >= 1.5),
                                  'positiveLevel': 3, 'negativeLevel': 0}}
    if horizontal(control, start) > 0.5:
        return outcome('fail', error='the player moved sideways without Gravity Shift learned, so the check proves nothing', **evidence)
    if horizontal(shifted, start) < 1.5:
        return outcome('fail', error='Shift+Left with Gravity Shift III did not turn the player\'s gravity sideways', **evidence)
    return outcome('pass', **evidence)


def layers(ctx: ModdedContext) -> list[dict]:
    return list(ctx.player().get('layers', []) or [])


def inventory_slot(ctx: ModdedContext, index: int) -> dict:
    found: dict = ctx.session.state().get('screen') or {}
    return next((entry for entry in found.get('slots', []) if int(entry.get('index', -1)) == index), {})


def toggle_to_bundle(ctx: ModdedContext) -> dict:
    """An empty backpack crafted alone in the inventory grid switches storage mode (Slots -> Bundle)."""
    ctx.session.op('key', name='e', mods=[], action='tap')
    ctx.session.op('wait-screen', timeout=12, **{'class': 'AbstractContainerScreen', 'timeoutMs': 8000, 'none': False})
    time.sleep(0.5)
    held: dict = inventory_slot(ctx, 36)
    grid: dict = inventory_slot(ctx, 1)
    ctx.session.op('click', x=held['x'], y=held['y'], button='left', mods=[], count=1)
    time.sleep(0.2)
    ctx.session.op('click', x=grid['x'], y=grid['y'], button='left', mods=[], count=1)
    time.sleep(0.8)
    result: dict = inventory_slot(ctx, 0)
    if result.get('item'):
        ctx.session.op('click', x=result['x'], y=result['y'], button='left', mods=['shift'], count=1)
        time.sleep(0.6)
    ctx.session.op('key', name='escape', mods=[], action='tap')
    time.sleep(0.6)
    return {'toggleResult': {key: result.get(key) for key in ('item', 'name')}}


def worn_layer(ctx: ModdedContext, entry: dict, mode: str) -> dict:
    """A backpack in the hotbar makes the server send the worn backpack layer for the player (refreshed about every
    18 s); the client's LayerClient then holds a backpack layer for the local player. Emptying the hotbar drops it."""
    ctx.rcon(f'clear {ctx.actor}')
    ctx.rcon(f'adapt set skill crafting 100 player={ctx.actor}')
    learned: str = ctx.rcon(f'adapt set adaptation crafting/backpacks 1 force=true player={ctx.actor}')
    platform(ctx)
    # A backpack held by the previous case leaves its layer on the client until the next refresh (about 18 s).
    before: list[dict] = layers(ctx)
    cleared_by: float = time.monotonic() + 25
    while any('backpack' in json.dumps(layer) for layer in before) and time.monotonic() < cleared_by:
        time.sleep(0.5)
        before = layers(ctx)
    if any('backpack' in json.dumps(layer) for layer in before):
        return outcome('fail', error='the backpack layer stayed on the client 25 s after the hotbar was emptied', layersBefore=before,
                       commands=ctx.history[-20:])
    given: str = ctx.rcon(f'adapt give crafting/backpack amount=1 player={ctx.actor}')
    ctx.session.op('key', name='1', mods=[], action='tap')
    time.sleep(1.0)
    setup: dict = {'learn': learned.strip()[:200], 'give': given.strip()[:200]}
    if mode == 'BUNDLE':
        setup.update(toggle_to_bundle(ctx))
    seen: list[dict] = []
    deadline: float = time.monotonic() + 25
    while time.monotonic() < deadline:
        seen = layers(ctx)
        if any('backpack' in json.dumps(layer) for layer in seen):
            break
        time.sleep(0.5)
    hotbar: list[dict] = [slot for slot in ctx.player().get('inventory', []) if 0 <= int(slot.get('slot', -1)) < 9]
    worn_before: bool = any('backpack' in json.dumps(layer) for layer in before)
    worn_after: bool = any('backpack' in json.dumps(layer) for layer in seen)
    evidence: dict = {'mode': mode, 'setup': setup, 'layersBefore': before, 'layersWithBackpack': seen, 'hotbar': hotbar,
                      'surface': 'modded client on the Adapt Fabric server', 'commands': ctx.history[-20:],
                      'control': {'ran': True, 'setupOk': any('backpack' in json.dumps(slot) for slot in hotbar), 'measure': 'backpackLayer',
                                  'positive': worn_after, 'negative': worn_before, 'differs': worn_after != worn_before,
                                  'positivePath': 'backpack held in the hotbar', 'negativePath': 'before the backpack was given'}}
    if mode == 'BUNDLE' and not setup.get('toggleResult', {}).get('item'):
        return outcome('fail', error='crafting the lone empty backpack offered no Bundle-mode result', **evidence)
    if not any('backpack' in json.dumps(layer) for layer in seen):
        return outcome('fail', error='no backpack layer reached the client within 25 s of holding a backpack in the hotbar', **evidence)
    ctx.rcon(f'clear {ctx.actor}')
    return outcome('pass', **evidence)


MOVED: float = 1.5
HIGH_STEEL: str = 'adapt:architect/high_steel'
HIGH_STEEL_CARD: str = 'masterwork:mastery:mastery:' + HIGH_STEEL
GRAVITY_MEMBER: str = 'masterwork:mastery:adapt:' + GRAVITY
FOUNDATION: str = 'architect/foundation'


def reset_architect(ctx: ModdedContext) -> None:
    ctx.rcon(f'adapt unmasterwork all player={ctx.actor}')
    for path in (GRAVITY, FOUNDATION):
        ctx.rcon(f'adapt set adaptation {path} 0 force=true player={ctx.actor}')
    ctx.rcon(f'adapt set skill architect 100 player={ctx.actor}')


def masterworked(reply: str) -> bool:
    return 'masterworked' in reply.lower()


def second_shift(ctx: ModdedContext) -> dict:
    """Shift+Left, then Shift+Right back to world gravity, which starts the 3 s cooldown on an unmasterworked Gravity
    Shift; back on the platform inside that window, Shift+Left again. Reports how far each shift carried the player."""
    start: tuple[float, float, float] = platform(ctx)
    turn(ctx, 'left')
    first: list[dict] = drift(ctx, 0.75)
    returned_at: float = time.monotonic()
    turn(ctx, 'right')
    time.sleep(0.25)
    again: tuple[float, float, float] = platform(ctx)
    pressed_after: float = time.monotonic() - returned_at
    turn(ctx, 'left')
    second: list[dict] = drift(ctx, 2.0)
    platform(ctx)
    return {'first': round(horizontal(first, start), 3), 'second': round(horizontal(second, again), 3),
            'secondPressedAfterSeconds': round(pressed_after, 2), 'secondSamples': second[::2]}


def gravity_shift_masterwork(ctx: ModdedContext, entry: dict) -> dict:
    """Masterworked, Gravity Shift sets no cooldown when the player returns to world gravity: a second shift right after
    the return turns the player again, where the unmasterworked one is refused until its 3 s cooldown ends."""
    reset_architect(ctx)
    learned: str = ctx.rcon(f'adapt set adaptation {GRAVITY} 3 force=true player={ctx.actor}')
    plain: dict = second_shift(ctx)
    work: str = ctx.rcon(f'adapt masterwork skill=architect player={ctx.actor}')
    time.sleep(1.0)
    mastered: dict = second_shift(ctx)
    reset_architect(ctx)
    platform(ctx)
    setup_ok: bool = masterworked(work) and 'error' not in learned.lower() and plain['first'] >= MOVED and mastered['first'] >= MOVED \
        and plain['secondPressedAfterSeconds'] < 3.0
    evidence: dict = {'learn': learned.strip()[:300], 'masterwork': work.strip()[:300], 'unmasterworked': plain, 'masterworked': mastered,
                      'surface': 'modded client on the Adapt Fabric server', 'commands': ctx.history[-30:],
                      'control': {'ran': True, 'setupOk': setup_ok, 'measure': 'secondShiftMovedSideways',
                                  'positive': mastered['second'] >= MOVED, 'negative': plain['second'] >= MOVED,
                                  'differs': setup_ok and (mastered['second'] >= MOVED) != (plain['second'] >= MOVED),
                                  'positivePath': 'masterworked Architect', 'negativePath': 'Architect not masterworked'}}
    if not setup_ok:
        return outcome('fail', error='setup did not hold: both first shifts must move the player sideways, the masterwork must apply and the '
                                     'second press must land inside the 3 s cooldown', **evidence)
    if plain['second'] >= MOVED:
        return outcome('fail', error='the unmasterworked second shift was not refused inside the cooldown, so the check proves nothing', **evidence)
    if mastered['second'] < MOVED:
        return outcome('fail', error='masterworked, the second shift right after returning was refused', **evidence)
    return outcome('pass', **evidence)


def power_used(adapter: object) -> int | None:
    """Power used, from the skills page power chip ('used/max'); the client counts a bought Mastery's members once."""
    import proof_bridge as pb
    adapter.command('keybind', name='key.adapt.open_skills')
    tree: dict = pb.wait_tree(adapter, lambda found: found.get('screen') == 'adapt-skills' and pb.find(found, 'stat:power') is not None,
                              'the skills page power chip')
    chip: dict = pb.find(tree, 'stat:power') or {}
    match = re.search(r'(\d+)\s*/\s*(\d+)', str((chip.get('state') or {}).get('value', '')))
    adapter.session.op('key', name='escape', mods=[], action='tap')
    time.sleep(0.6)
    return int(match.group(1)) if match else None


def close_pages(adapter: object) -> None:
    """Escape on the Masterwork page goes back to the skill page and then the skills list; tap it until no page is open,
    so the open-skills key that follows opens the skills list."""
    import proof_bridge as pb
    for _ in range(4):
        if not pb.ui_tree(adapter).get('screen'):
            return
        adapter.session.op('key', name='escape', mods=[], action='tap')
        time.sleep(0.6)


def architect_masterwork_page(adapter: object) -> dict:
    import proof_bridge as pb
    adapter.command('keybind', name='key.adapt.open_skills')
    tree: dict = pb.wait_tree(adapter, lambda found: found.get('screen') == 'adapt-skills', 'the skills page')
    tile: dict | None = pb.find(tree, 'skill:adapt:architect')
    if tile is None:
        raise AssertionError('no skill:adapt:architect tile on the skills page')
    pb.press(adapter, tile)
    tree = pb.wait_tree(adapter, lambda found: found.get('screen') == 'adapt-skill' and pb.find(found, 'action:masterwork') is not None,
                        'the Architect page with its Masterwork control')
    pb.press(adapter, pb.find(tree, 'action:masterwork'))
    return pb.wait_tree(adapter, lambda found: found.get('screen') == 'adapt-masterwork' and pb.find(found, 'masterwork:foot') is not None,
                        'the Architect Masterwork page')


def high_steel_gravity_member(ctx: ModdedContext, entry: dict) -> dict:
    """On the Fabric server Gravity Shift is registered, so the High Steel card lists it as a member, and buying High
    Steel puts learned Gravity Shift and Foundation in one shared power slot: power used drops by one."""
    import proof_bridge as pb
    import proof_cases
    adapter = pb.DemoAdapter(ctx.session)
    reset_architect(ctx)
    ctx.rcon(f'adapt add knowledge architect 400 player={ctx.actor}')
    learned: list[str] = [ctx.rcon(f'adapt set adaptation {path} 1 force=true player={ctx.actor}').strip()[:200] for path in (FOUNDATION, GRAVITY)]
    work: str = ctx.rcon(f'adapt masterwork skill=architect player={ctx.actor}')
    time.sleep(1.0)
    before: int | None = power_used(adapter)
    page: dict = architect_masterwork_page(adapter)
    page, member = proof_cases.leaf_find(SimpleNamespace(adapter=adapter), re.escape(GRAVITY_MEMBER))
    card: dict | None = pb.find(page, HIGH_STEEL_CARD)
    buy: dict | None = pb.find(page, HIGH_STEEL_CARD + ':action')
    bought: bool = False
    if buy is not None:
        pb.press(adapter, buy)
        pb.wait_tree(adapter, lambda found: pb.find(found, HIGH_STEEL_CARD + ':action') is None, 'the bought High Steel card without Buy', 15)
        bought = True
    close_pages(adapter)
    after: int | None = power_used(adapter)
    reset_architect(ctx)
    setup_ok: bool = masterworked(work) and before is not None and after is not None and bought and card is not None
    evidence: dict = {'learn': learned, 'masterwork': work.strip()[:300], 'card': card and {key: card.get(key) for key in ('id', 'label', 'state')},
                      'gravityMember': member and {key: member.get(key) for key in ('id', 'label', 'state')}, 'bought': bought,
                      'powerUsedBefore': before, 'powerUsedAfter': after, 'surface': 'modded client on the Adapt Fabric server',
                      'commands': ctx.history[-30:],
                      'control': {'ran': True, 'setupOk': setup_ok, 'measure': 'powerUsed', 'positive': after, 'negative': before,
                                  'differs': setup_ok and after != before,
                                  'positivePath': 'High Steel bought, Foundation and Gravity Shift learned',
                                  'negativePath': 'the same learned members before High Steel was bought'}}
    if member is None:
        return outcome('fail', error='the High Steel card lists no Gravity Shift member on the Fabric server', **evidence)
    if not setup_ok:
        return outcome('fail', error='setup did not hold: masterwork, the High Steel card, its Buy and both power reads must succeed', **evidence)
    if before - after != 1:
        return outcome('fail', error=f'buying High Steel moved power used {before} -> {after}; its two learned members must share one slot', **evidence)
    return outcome('pass', **evidence)


DISTILLER: str = 'brewing/upgrade/master_distiller'
DISTILLER_FUSES: tuple[str, ...] = ('brewing/lingering', 'brewing/super_heated')
BANDOLIER_POTIONS: tuple[str, ...] = ('swiftness', 'strength', 'leaping')


def bandolier_step(active: int | None, count: int, step: int) -> int | None:
    """The active index one cycle step from `active` (AlchemistsBandolier.cycle wraps with floorMod)."""
    return None if active is None or count <= 0 else (active + step) % count


def bandolier_held(ctx: ModdedContext) -> dict:
    main = ctx.rcon(f'data get entity {ctx.actor} SelectedItem')
    offhand = ctx.rcon(f'data get entity {ctx.actor} equipment.offhand')
    in_main = 'adapt:brewing/tool/bandolier' in main
    in_offhand = 'adapt:brewing/tool/bandolier' in offhand
    stored = (main if in_main else offhand if in_offhand else '').replace(r'\\u003d', '=')
    active = re.search(r'\\?"active\\?"\s*:\s*(-?\d+)', stored)
    encoded = re.search(r'\\?"potions\\?"\s*:\s*\\?"([A-Za-z0-9+/=]*)\\?"', stored)
    potions = None
    if encoded is not None:
        try:
            decoded = base64.b64decode(encoded[1], validate=True).decode('utf-8')
            if not decoded or (decoded.startswith('{items:[') and decoded.endswith(']}')):
                potions = re.findall(r'\bpotion:\s*"(?:minecraft:)?([a-z_]+)"', decoded)
        except (Base64Error, UnicodeError):
            pass
    return {'active': int(active[1]) if active else None, 'mainBandolier': in_main, 'offhandBandolier': in_offhand,
            'mainEmpty': 'found no elements' in main.lower(), 'offhandEmpty': 'found no elements' in offhand.lower(),
            'storedPotions': potions}


def swap_tap(ctx: ModdedContext, sneak: bool) -> dict:
    if sneak:
        ctx.session.op('hold', action='sneak', down=True, ticks=0)
        time.sleep(0.3)
    ctx.session.op('key', name='f', mods=[], action='tap')
    time.sleep(0.8)
    if sneak:
        ctx.session.op('hold', action='sneak', down=False, ticks=0)
        time.sleep(0.3)
    return bandolier_held(ctx)


def learn_distiller(ctx: ModdedContext) -> list[str]:
    """Master Distiller is held only on a mutated Brewing: its fused adaptations at level 5 on the plain skill, Brewing
    mutated with Herbalism by the player's own /adapt mutate, then the upgrade."""
    ctx.rcon(f'adapt unmutate all player={ctx.actor}')
    replies: list[str] = [ctx.rcon(f'adapt set skill {skill} 100 player={ctx.actor}').strip()[:200] for skill in ('brewing', 'herbalism')]
    # The mutation spends knowledge from both lines; a set level grants none, so without this the mutate is refused and
    # the upgrade learn after it reads "No change".
    replies += [ctx.rcon(f'adapt add knowledge {skill} 500 player={ctx.actor}').strip()[:200] for skill in ('brewing', 'herbalism')]
    replies += [ctx.rcon(f'adapt set adaptation {fused} 5 force=true player={ctx.actor}').strip()[:200] for fused in DISTILLER_FUSES]
    ctx.rcon(f'op {ctx.actor}')
    try:
        ctx.session.op('command', command='adapt mutate lead=brewing partner=herbalism')
        time.sleep(1.5)
        ctx.session.op('key', name='escape', mods=[], action='tap')
    finally:
        ctx.rcon(f'deop {ctx.actor}')
    replies.append(ctx.rcon(f'adapt set adaptation {DISTILLER} 1 force=true player={ctx.actor}').strip()[:200])
    return replies


def bandolier_keybind(ctx: ModdedContext, entry: dict) -> dict:
    """On a keyed modded client the bandolier pick/back bindings follow the swap-hands key: a tap moves the active potion
    one forward, a sneaking tap one back, and the hand swap is cancelled so the bandolier stays in the main hand. The
    control is the same tap with Master Distiller unlearned: the bandolier is inert and the tap is the vanilla swap."""
    evidence = {'binding': 'physical swap-hands key, with sneak for reverse', 'loads': []}
    def fail(reason: str) -> dict:
        return outcome('fail', error=reason, commands=ctx.history[-50:], **evidence)

    ctx.rcon(f'clear {ctx.actor}')
    platform(ctx)
    try:
        learned = learn_distiller(ctx)
        evidence['learn'] = learned
        if 'master_distiller to level 1' not in learned[-1]:
            return fail('Master Distiller I was not granted after the Brewing–Herbalism mutation.')
        for _ in range(5):
            if ctx.session.state().get('screen') is None:
                break
            ctx.session.op('key', name='escape', mods=[], action='tap')
            time.sleep(0.4)
        evidence['give'] = ctx.rcon(f'adapt give brewing/tool/bandolier amount=1 player={ctx.actor}').strip()
        ctx.session.op('key', name='1', mods=[], action='tap')
        ctx.rcon(f'tp {ctx.actor} 0.5 {PLATFORM_Y + 1} 0.5 0 -60')
        time.sleep(0.6)
        state = ctx.session.state()
        if state.get('screen') is not None or (ctx.player().get('target') or {}).get('type') != 'MISS':
            return fail('The client is not in the world aiming at empty air.')
        for index, potion in enumerate(BANDOLIER_POTIONS):
            ctx.rcon(f'item replace entity {ctx.actor} weapon.offhand with minecraft:potion[minecraft:potion_contents={{potion:"minecraft:{potion}"}}]')
            used = ctx.session.op('press-action', action='use')
            time.sleep(0.8)
            loaded = bandolier_held(ctx)
            evidence['loads'].append({'potion': potion, **loaded})
            if (used.get('ok') is not True or not loaded['mainBandolier'] or not loaded['offhandEmpty']
                    or loaded['active'] != index or loaded['storedPotions'] != list(BANDOLIER_POTIONS[:index + 1])):
                return fail(f'The actual use did not load {potion} at index {index}.')
        picked = swap_tap(ctx, False)
        back = swap_tap(ctx, True)
        unlearned = ctx.rcon(f'adapt set adaptation {DISTILLER} 0 force=true player={ctx.actor}').strip()
        inert = swap_tap(ctx, False)
        evidence.update(picked=picked, back=back, unlearn=unlearned, inertTap=inert)
        count = len(BANDOLIER_POTIONS)
        for result, index in ((picked, bandolier_step(loaded['active'], count, 1)),
                              (back, bandolier_step(picked['active'], count, -1))):
            if (index is None or result['active'] != index or result['storedPotions'] != list(BANDOLIER_POTIONS)
                    or not result['mainBandolier'] or not result['offhandEmpty']):
                return fail('The learned key did not select the expected potion and retain the Bandolier in the main hand.')
        if ('master_distiller to level 0' not in unlearned or not inert['offhandBandolier'] or not inert['mainEmpty']
                or inert['active'] != back['active'] or inert['storedPotions'] != list(BANDOLIER_POTIONS)):
            return fail('The level-zero key did not swap the same Bandolier into the off hand without cycling.')
        fields = ('active', 'mainBandolier', 'offhandBandolier')
        return outcome('pass', **evidence, control={'ran': True, 'setupOk': True, 'differs': True,
                       'measure': 'stored potion index and both hands after the same swap-hands key',
                       'positive': {field: picked[field] for field in fields},
                       'negative': {field: inert[field] for field in fields}})
    finally:
        ctx.rcon(f'clear {ctx.actor}')
        ctx.rcon(f'adapt unmutate all player={ctx.actor}')


CASES: dict[str, object] = {
    'adapt:architect/gravity_shift': gravity_shift,
    'adapt:architect/gravity_shift/masterwork': gravity_shift_masterwork,
    'architect.high-steel#gravity-shift-member': high_steel_gravity_member,
    'adapt:backpack#slots#bp_worn_layer': lambda ctx, entry: worn_layer(ctx, entry, 'SLOTS'),
    'adapt:backpack#bundle#bp_worn_layer': lambda ctx, entry: worn_layer(ctx, entry, 'BUNDLE'),
    'adapt:brewing/tool/bandolier#band_cycle_keybind': bandolier_keybind,
}
