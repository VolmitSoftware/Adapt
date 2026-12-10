"""Golem window item interactions on the chest surface (a client without the Adapt mod, pack declined): the server's
golem window as a plain chest menu whose sockets the bridge reads by name. Each case puts the item on the cursor from the
hotbar and clicks the socket, and reads the golem's own state from `proof golem <p> snapshot` (runes, masterwork,
homeChest). The control is the same click with an empty cursor, or the same crook click on the chest before arming."""
from __future__ import annotations

import re
import time
from typing import Callable

from proof_cases import CaseContext
from proof_ui_cases_g2 import (cargo_snapshot, demo, entity_pos, golem_events, hot, hotbar, look_entity, menu_named, press_slot, proof, start)
from proof_ui_checks import Check, close, console, learn, look_at, plain, position, screen, shot, summary, use, wait_container

GOLEM: str = '@e[type=minecraft:iron_golem,limit=1,sort=nearest]'
RUNE: str = 'rune/ember/1'
IRON_GOLEM_HEIGHT: float = 2.7


def golem_setup(ctx: CaseContext, check: Check, *extra: str) -> None:
    """A bound iron Gatherer golem three blocks east, staying put; the crook in hotbar slot 2."""
    start(ctx, 'adapt set skill golemancy 30 player={actor}')
    learn(ctx, 'adapt:golem/animus_binding', 5)
    learn(ctx, 'adapt:golem/runic_augments', 3)
    learn(ctx, 'adapt:golem/masterwork', 3)
    try:
        proof(ctx, 'golem', 'clear')
    except RuntimeError:
        pass
    bound: dict = proof(ctx, 'golem', 'bind', 'minecraft:iron_golem', 'gatherer', '3', '0')
    check.see('golem', {key: bound.get(key) for key in ('id', 'body', 'core', 'mode')})
    proof(ctx, 'golem', 'mode', 'stay')
    demo(ctx, f'give {ctx.actor} 1 crook 1', *extra)
    time.sleep(0.5)


def golem_state(ctx: CaseContext, check: Check, label: str) -> dict:
    found: dict = cargo_snapshot(ctx)
    state: dict = {key: found.get(key) for key in ('runes', 'masterwork', 'homeChest', 'cores')}
    check.see(label, state)
    if 'error' in found or not found:
        return {'error': found.get('error', 'no golem in the snapshot')}
    check.expect('runes' in found, 'the fixture snapshot has no runes/masterwork/homeChest fields (fixture jar predates them)')
    return state


def client_entities(ctx: CaseContext) -> list[dict]:
    """The living entities the client itself tracks within 6 blocks, from its own two-tick entity trace."""
    try:
        ctx.session.op('trace-entities', ticks=2, radius=6)
        time.sleep(0.5)
        trace: list[dict] = ctx.session.state().get('player', {}).get('entityTrace') or []
    except RuntimeError as failure:
        return [{'error': str(failure)[:200]}]
    return [{key: entry.get(key) for key in ('t', 'id', 'x', 'y', 'z', 'health')} for entry in trace if not entry.get('arrow')][-6:]


def entity_target(ctx: CaseContext, aimed: dict, limit: float = 5.0) -> tuple[dict, int]:
    """Waits up to limit for the client's crosshair to land on an entity after a look. Returns the last target and the
    wait in ms."""
    began: float = time.monotonic()
    while aimed.get('type') != 'ENTITY' and time.monotonic() - began < limit:
        time.sleep(0.25)
        aimed = ctx.session.state().get('player', {}).get('target', {}) or {}
    return aimed, int((time.monotonic() - began) * 1000)


def golem_scale(ctx: CaseContext) -> float:
    """The bound golem's scale attribute (a bound iron golem is drawn at bodyScaleIron, 0.36 by default)."""
    found: list[str] = re.findall(r'-?\d+(?:\.\d+)?', ctx.rcon.lenient(f'attribute {GOLEM} minecraft:scale get'))
    return float(found[-1]) if found else 1.0


def open_window(ctx: CaseContext, check: Check) -> dict | None:
    """Right-click the golem with the crook (no sneak) from two blocks, aimed at the middle of its scaled body: its golem
    window. A miss retries from a block and a half."""
    close(ctx)
    hotbar(ctx, 2)
    found: dict | None = None
    scale: float = golem_scale(ctx)
    check.see('golemScale', scale)
    for attempt, reach in enumerate((2.0, 1.5)):
        at: tuple[float, float, float] | None = entity_pos(ctx, GOLEM)
        if at is not None:
            console(ctx, f'tp {{actor}} {at[0] - reach:.2f} {at[1]:.2f} {at[2]:.2f}')
            time.sleep(0.8)
        aimed: dict = look_entity(ctx, GOLEM, IRON_GOLEM_HEIGHT * scale / 2, strict=False)
        aimed, waited = entity_target(ctx, aimed)
        player: dict = ctx.session.state().get('player', {})
        golem_events(ctx, 'on')
        use(ctx)
        found = wait_container(ctx, 6.0)
        server: dict = golem_events(ctx, 'read')
        golem_events(ctx, 'off')
        check.see(f'open{attempt}', {'golemPos': at, 'aimFrom': {key: player.get(key) for key in ('x', 'y', 'z', 'yaw', 'pitch')},
                                    'target': aimed, 'targetWaitMs': waited, 'useTrace': server.get('events', server.get('error'))})
        if found is not None:
            break
    if check.expect(found is not None, 'the crook opened no golem window on the golem'):
        check.see('window', summary(found))
    else:
        check.see('clientEntities', client_entities(ctx))
    return found


def socket(found: dict, pattern: str) -> dict | None:
    named: list[dict] = menu_named(found, pattern)
    return named[0] if named else None


def cursor_into(ctx: CaseContext, check: Check, found: dict, hotbar_index: int, pattern: str, label: str) -> dict:
    """Picks the stack in hotbar_index up onto the cursor, then clicks the socket named pattern."""
    target: dict | None = socket(found, pattern)
    if not check.expect(target is not None, f'{label}: no {pattern!r} socket in the golem window'):
        return found
    found = press_slot(ctx, hot(found, hotbar_index))
    check.see(label + '.cursor', (found.get('cursor') or {}).get('item') if isinstance(found.get('cursor'), dict) else found.get('cursor'))
    found = press_slot(ctx, int(target['index']))
    check.see(label + '.after', summary(found))
    return found


def empty_click(ctx: CaseContext, check: Check, found: dict, pattern: str, label: str) -> dict:
    target: dict | None = socket(found, pattern)
    if not check.expect(target is not None, f'{label}: no {pattern!r} socket in the golem window'):
        return found
    return press_slot(ctx, int(target['index']))


def rune_slot(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, 'chest')
    golem_setup(ctx, check, f'give {ctx.actor} 3 {RUNE} 1')
    found: dict | None = open_window(ctx, check)
    if found is None:
        return check.result()
    found = empty_click(ctx, check, found, r'^Empty Rune Slot$', 'emptyCursor')
    without: dict = golem_state(ctx, check, 'withoutRune')
    found = cursor_into(ctx, check, screen(ctx) or found, 3, r'^Empty Rune Slot$', 'rune')
    picture: str = shot(ctx, 'golem-rune-slot')
    close(ctx)
    time.sleep(0.6)
    held: dict = golem_state(ctx, check, 'withRune')
    check.expect('ember/1' in (held.get('runes') or []), f'the golem holds no ember/1 rune after the socket click: {held.get("runes")}')
    check.control('an empty cursor clicked on the same rune socket', held, without, 'golem runes, masterwork, home chest and cores')
    return check.result(screenshot=picture)


def heart_slot(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, 'chest')
    golem_setup(ctx, check, f'give {ctx.actor} 4 masterwork_heart 1')
    found: dict | None = open_window(ctx, check)
    if found is None:
        return check.result()
    found = empty_click(ctx, check, found, r'^Masterwork Slot$', 'emptyCursor')
    without: dict = golem_state(ctx, check, 'withoutHeart')
    check.expect(without.get('masterwork') is False, f'the golem is masterworked before the heart: {without}')
    found = cursor_into(ctx, check, screen(ctx) or found, 4, r'^Masterwork Slot$', 'heart')
    time.sleep(0.8)
    reopened: dict = screen(ctx)
    check.see('socketAfter', [plain(slot.get('name')) for slot in menu_named(reopened, r'Masterwork')] if reopened else None)
    picture: str = shot(ctx, 'golem-heart-slot')
    close(ctx)
    time.sleep(0.6)
    held: dict = golem_state(ctx, check, 'withHeart')
    check.expect(held.get('masterwork') is True, f'the golem is not masterworked after the heart went in: {held}')
    check.control('an empty cursor clicked on the same Masterwork Slot', held, without, 'golem runes, masterwork, home chest and cores')
    return check.result(screenshot=picture)


def crook_block(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, 'chest')
    golem_setup(ctx, check)
    x, y, z = position(ctx)
    chest: tuple[int, int, int] = (x - 2, y, z)
    console(ctx, f'setblock {chest[0]} {chest[1]} {chest[2]} minecraft:chest')
    aim: tuple[float, float, float] = (chest[0] + 0.5, chest[1] + 0.5, chest[2] + 0.5)

    def crook_on_chest(label: str) -> None:
        close(ctx)
        hotbar(ctx, 2)
        check.see(label + '.aim', look_at(ctx, aim))
        use(ctx)
        time.sleep(0.8)
        shown: dict = screen(ctx)
        check.see(label + '.screen', {'class': shown.get('class'), 'title': plain(shown.get('title'))} if shown else None)
        close(ctx)

    crook_on_chest('unarmed')
    without: dict = golem_state(ctx, check, 'unarmed')
    check.expect(without.get('homeChest') is None, f'the golem has a home chest before arming: {without}')
    found: dict | None = open_window(ctx, check)
    if found is None:
        return check.result()
    link: dict | None = socket(found, r'Link Home Chest|No home chest linked')
    if not check.expect(link is not None, 'no Link Home Chest button in the golem window'):
        return check.result()
    press_slot(ctx, int(link['index']))
    time.sleep(0.5)
    crook_on_chest('armed')
    picture: str = shot(ctx, 'golem-crook-block')
    held: dict = golem_state(ctx, check, 'armed')
    wanted: str = f'{chest[0]} {chest[1]} {chest[2]}'
    check.expect(held.get('homeChest') == wanted, f'home chest {held.get("homeChest")!r}, wanted {wanted!r}')
    check.control('the same crook click on the chest before arming Link Home Chest', held, without, 'golem runes, masterwork, home chest and cores')
    return check.result(screenshot=picture)


CASES: dict[str, Callable[[CaseContext, dict], dict]] = {
    'golemancy:rune/<swiftness|might|ember|tide|order|entropy|bulwark>/<1-3>#rune_slot': rune_slot,
    'golemancy:masterwork_heart#mh_slot': heart_slot,
    'golemancy:crook#crook_block': crook_block,
}
