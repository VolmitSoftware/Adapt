"""Store race checks of the real-client lane (kind race): open/close races of Remote Cargo and Saddlebag Pets (stores
that lift their items into the window), Rift Access remote views whose chest goes away, slot backpacks that leave the
inventory in the tick of a click, and a server /stop with a store open. Each case counts one item across the player,
the cursor, the ground, nearby containers, golem cargo and saddlebags (/adaptqa proof race count) before and after
the race; the count may not change.

The race session runs on Paper 26.3 by default, or Folia 26.3 (proof_lane.py --server folia), where the far golem and
far pet sit in another region than the player. It uses no demo stage: each case resets the player, puts it on a fresh
floor at ARENA and sets up through /adaptqa proof.

Controls: for the stores, the measure is the store's backing (golem cargo or saddlebag) taken while the window
legitimately holds its items (lifted out: 0) and again after the race (all back): a store whose window never lifted
anything could not show a lost or doubled write. Rift views compare taking from an intact chest with taking after
the removal; backpacks compare a same-tick removal on a click that takes nothing with one on a click that takes the
stack.
"""
from __future__ import annotations

import json
import os
import signal
import subprocess
import time
from pathlib import Path
from typing import Callable

import proof_bridge as pb
from proof_cases import CaseContext, blocked, outcome
from proof_ui_cases_g2 import hot, hotbar, press_slot
from proof_ui_checks import Check, close, console, look, look_at, menu_size, screen, sneak, summary, title, ui, use, wait_container, wait_screen

KIND: str = 'race'
SURFACE: str = 'race'
ARENA: tuple[int, int, int] = (0, 170, 0)
FAR: int = 1024
ITEM: str = 'minecraft:diamond'
RADIUS: int = 40
CARGO_TITLE: str = 'Golem Cargo'
BAG_TITLE: str = 'Saddlebag'
RIFT_TITLE: str = 'Rift Access'
CARGO_ABILITY: str = 'adapt:mutated/rift/adapt/golemancy/third'
BAG_ABILITY: str = 'adapt:mutated/taming/adapt/crafting/first'


def race_entry(entry: dict) -> bool:
    return entry.get('kind') == KIND


class RaceFailure(AssertionError):
    """A setup step that did not complete: the case fails with what it saw."""


# Server side ----------------------------------------------------------------------------------------------------------

def proof(ctx: CaseContext, subcommand: str, *arguments: object) -> dict:
    ctx.rcon.lenient('deop ' + ctx.actor)
    reply: dict | None = pb.proof(ctx.rcon, subcommand, ctx.actor, *map(str, arguments))
    if reply is None:
        raise RaceFailure('the fixture has no /adaptqa proof ' + subcommand)
    return reply


def need(ctx: CaseContext, subcommand: str, *arguments: object) -> dict:
    reply: dict = proof(ctx, subcommand, *arguments)
    if reply.get('ok') is False:
        raise RaceFailure('proof ' + subcommand + ' ' + ' '.join(map(str, arguments)) + ' refused: ' + json.dumps(reply)[:400])
    return reply


def race(ctx: CaseContext, action: str, *arguments: object) -> dict:
    return proof(ctx, 'race', action, *arguments)


def count(ctx: CaseContext, item: str = ITEM) -> dict:
    """The race count, flattened to the numbers the cases compare."""
    reply: dict = need(ctx, 'race', 'count', item, RADIUS)
    return {'total': reply['total'], 'player': reply['player'], 'cargo': reply['cargo'], 'bag': reply['bag'],
            'ground': reply['ground']['total'], 'containers': reply['containers']['total'], 'containerPacked': reply['containers']['packed'],
            'packed': reply['inventory']['packed'], 'backpacks': reply['inventory']['backpacks'], 'window': reply['window']['total'],
            'windowType': reply['windowType']}


def learn_top(ctx: CaseContext, adaptation: str) -> dict:
    first: dict = need(ctx, 'learn', adaptation, 1)
    top: int = int(first.get('maxLevel') or 1)
    return need(ctx, 'learn', adaptation, top) if top > 1 else first


def mutate(ctx: CaseContext, lead: str, partner: str) -> None:
    for skill in (lead, partner):
        need(ctx, 'skill', skill, 30)
        need(ctx, 'knowledge', skill, 300)
    need(ctx, 'power', 40)
    need(ctx, 'mutate', lead, partner)


def fresh(ctx: CaseContext) -> None:
    """A reset player in survival on a clean floor at ARENA, empty hand, hotbar slot 1, looking south."""
    close(ctx)
    sneak(ctx, False)
    need(ctx, 'reset')
    x, y, z = ARENA
    console(ctx, f'forceload add {x - 16} {z - 16} {x + 16} {z + 16}',
            f'fill {x - 12} {y - 1} {z - 12} {x + 12} {y - 1} {z + 12} minecraft:stone',
            f'fill {x - 12} {y} {z - 12} {x + 12} {y + 4} {z + 12} minecraft:air')
    need(ctx, 'place', x + 0.5, y, z + 0.5)
    time.sleep(0.8)
    need(ctx, 'race', 'floor', 12)
    console(ctx, 'gamemode survival {actor}', 'effect give {actor} minecraft:saturation 600 10 true',
            'effect give {actor} minecraft:resistance 600 10 true')
    hotbar(ctx, 1)
    look(ctx, 0.0, 0.0)


def aim(ctx: CaseContext, store: str, height: float) -> dict:
    """Looks at the golem or race pet where the fixture reports it (no vanilla entity commands, which Folia lacks)."""
    if store == 'golem':
        golems: list[dict] = proof(ctx, 'golem', 'snapshot').get('golems') or []
        at: dict | None = golems[0].get('location') if golems else None
    else:
        pets: list[dict] = (need(ctx, 'race', 'count', ITEM, RADIUS).get('bags') or {}).get('pets') or []
        at = next((pet.get('location') for pet in pets if pet.get('valid') and pet.get('location')), None)
    if not at:
        raise RaceFailure('the fixture reports no ' + store + ' to look at')
    return look_at(ctx, (float(at['x']), float(at['y']) + height, float(at['z'])))


def far_check(check: Check, moved: dict) -> None:
    check.see('far', moved)
    if moved.get('ok') is False or int(moved.get('moved') or 0) < 1:
        raise RaceFailure('the store could not be moved far away: ' + json.dumps(moved)[:300])


# Remote Cargo ---------------------------------------------------------------------------------------------------------

def cargo_store(ctx: CaseContext, check: Check, amount: int = 64) -> None:
    """A Rift+Golemancy player with Remote Cargo, an iron golem three blocks south carrying `amount` diamonds, and a
    Portkey bound to it by a sneaking use, held in hotbar slot 1."""
    mutate(ctx, 'rift', 'golemancy')
    learn_top(ctx, 'adapt:golemancy/upgrade/forgemaster')
    need(ctx, 'learn', CARGO_ABILITY, 3)
    proof(ctx, 'golem', 'clear')
    bound: dict = need(ctx, 'golem', 'bind', 'iron_golem', 'blank', 0, 3)
    check.see('golem', {key: bound.get(key) for key in ('id', 'location')})
    need(ctx, 'golem', 'cargo', ITEM, amount)
    need(ctx, 'give', 'adapt:rift/bound_ender_pearl', 1)
    hotbar(ctx, 1)
    portkey: str = ''
    for _ in range(3):
        aim(ctx, 'golem', 1.2)
        sneak(ctx, True)
        use(ctx)
        sneak(ctx, False)
        portkey = json.dumps(need(ctx, 'race', 'held').get('keys'))
        if 'rift_portkey_golem' in portkey:
            break
    check.see('portkey', portkey)
    if 'rift_portkey_golem' not in portkey:
        raise RaceFailure('a sneaking use on the golem did not bind the Portkey')
    close(ctx)
    time.sleep(1.0)
    look(ctx, 180.0, -30.0)


def open_cargo(ctx: CaseContext) -> dict | None:
    hotbar(ctx, 1)
    look(ctx, 180.0, -30.0)
    use(ctx)
    return wait_screen(ctx, lambda found: CARGO_TITLE in title(found), 8.0)


def lifted(check: Check, before: dict, open_count: dict, backing: str) -> bool:
    """The window took every item out of the backing and shows it."""
    check.see('whileOpen', open_count)
    return check.expect(open_count[backing] == 0 and open_count['window'] == before[backing],
                        f'the open window did not lift the {backing}: {backing} {open_count[backing]}, window {open_count["window"]} '
                        f'(expected 0, {before[backing]})')


def conserved(check: Check, before: dict, after: dict, backing: str) -> None:
    check.see('before', before)
    check.see('after', after)
    check.expect(after['total'] == before['total'], f'{before["total"]} diamonds before the race, {after["total"]} after')
    check.expect(after[backing] == before[backing], f'the {backing} held {before[backing]} before and {after[backing]} after the race')


def store_control(check: Check, open_count: dict, after: dict, backing: str, race_name: str) -> None:
    check.control(race_name + ' (the store window open, items lifted out)', {backing: open_count[backing]}, {backing: after[backing]},
                  measure=backing + ' diamonds')


def cargo_double_use(ctx: CaseContext, entry: dict) -> dict:
    """Three uses of the bound Portkey: two from the client back to back, a third fired while the view is open. One
    window opens and the cargo comes back once. Afterwards two separate uses open two windows."""
    check: Check = Check(ctx, SURFACE)
    fresh(ctx)
    cargo_store(ctx, check)
    before: dict = count(ctx)
    need(ctx, 'race', 'watch')
    look(ctx, 180.0, -30.0)
    ctx.session.op('press-action', action='use')
    ctx.session.op('press-action', action='use')
    found: dict | None = wait_screen(ctx, lambda shown: CARGO_TITLE in title(shown), 8.0)
    if not check.expect(bool(found), 'the Portkey opened no cargo window'):
        return check.result()
    open_count: dict = count(ctx)
    lifted(check, before, open_count, 'cargo')
    check.see('useWhileOpen', race(ctx, 'use'))
    time.sleep(1.0)
    raced: dict = need(ctx, 'race', 'watched')
    close(ctx)
    time.sleep(1.5)
    after: dict = count(ctx)
    conserved(check, before, after, 'cargo')
    check.see('racedOpens', raced)
    check.expect(raced['opens'] == 1, f'three raced uses opened {raced["opens"]} windows (expected 1)')
    need(ctx, 'race', 'watch')
    for _ in range(2):
        if open_cargo(ctx) is not None:
            close(ctx)
            time.sleep(1.2)
    separate: dict = need(ctx, 'race', 'watched')
    check.see('separateOpens', separate)
    check.expect(count(ctx)['total'] == before['total'], 'the two separate uses changed the diamond count')
    check.control('the race (two uses each after the last window closed)', {'opens': separate['opens']}, {'opens': raced['opens']},
                  measure='windows opened by the uses')
    check.expect(separate['opens'] == 2, f'two separate uses opened {separate["opens"]} windows (expected 2)')
    return check.result()


def cargo_double_close(ctx: CaseContext, entry: dict) -> dict:
    """The cargo window's close fires three times (on its own, as a plain window replaces it, and again): the cargo
    goes back once."""
    check: Check = Check(ctx, SURFACE)
    fresh(ctx)
    cargo_store(ctx, check)
    before: dict = count(ctx)
    if not check.expect(open_cargo(ctx) is not None, 'the Portkey opened no cargo window'):
        return check.result()
    open_count: dict = count(ctx)
    lifted(check, before, open_count, 'cargo')
    check.see('doubleClose', need(ctx, 'race', 'doubleclose'))
    time.sleep(1.0)
    close(ctx)
    time.sleep(1.5)
    after: dict = count(ctx)
    conserved(check, before, after, 'cargo')
    store_control(check, open_count, after, 'cargo', 'the triple close')
    return check.result()


def cargo_far_golem(ctx: CaseContext, entry: dict) -> dict:
    """The bound golem moved 1024 blocks away (another region on Folia), then the cargo opened and closed from here:
    lift and stow run on the golem's side and the cargo comes back whole."""
    check: Check = Check(ctx, SURFACE)
    fresh(ctx)
    cargo_store(ctx, check)
    before: dict = count(ctx)
    far_check(check, need(ctx, 'race', 'far', 'golem', FAR))
    time.sleep(1.5)
    check.see('platform', race(ctx, 'platform'))
    if not check.expect(open_cargo(ctx) is not None, 'the Portkey opened no cargo window for the far golem'):
        return check.result()
    open_count: dict = count(ctx)
    lifted(check, before, open_count, 'cargo')
    close(ctx)
    time.sleep(2.0)
    after: dict = count(ctx)
    conserved(check, before, after, 'cargo')
    store_control(check, open_count, after, 'cargo', 'closing with the golem far away')
    return check.result()


# Saddlebag Pets -------------------------------------------------------------------------------------------------------

def bag_store(ctx: CaseContext, check: Check, amount: int = 64) -> None:
    """A Taming+Crafting player with Saddlebag Pets and a still, sitting, owned wolf two blocks south wearing a 27-slot
    saddlebag that holds `amount` diamonds."""
    learn_top(ctx, 'adapt:crafting/backpacks')
    learn_top(ctx, 'adapt:tame/fetch')
    mutate(ctx, 'taming', 'crafting')
    learn_top(ctx, BAG_ABILITY)
    pet: dict = need(ctx, 'race', 'pet', 'wolf', 0, 2, 27, ITEM, amount)
    check.see('pet', pet)


def open_bag(ctx: CaseContext, presses: int = 1) -> dict | None:
    hotbar(ctx, 9)
    for _ in range(2):
        aim(ctx, 'pet', 0.4)
        sneak(ctx, True)
        for _ in range(presses):
            ctx.session.op('press-action', action='use')
        time.sleep(0.6)
        sneak(ctx, False)
        found: dict | None = wait_screen(ctx, lambda shown: BAG_TITLE in title(shown), 5.0)
        if found:
            return found
    return None


def saddlebag_double_close(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, SURFACE)
    fresh(ctx)
    bag_store(ctx, check)
    before: dict = count(ctx)
    if not check.expect(open_bag(ctx) is not None, 'sneak-using the wolf opened no saddlebag'):
        return check.result()
    open_count: dict = count(ctx)
    lifted(check, before, open_count, 'bag')
    check.see('doubleClose', need(ctx, 'race', 'doubleclose'))
    time.sleep(1.0)
    close(ctx)
    time.sleep(1.5)
    after: dict = count(ctx)
    conserved(check, before, after, 'bag')
    store_control(check, open_count, after, 'bag', 'the triple close')
    return check.result()


def saddlebag_reclick(ctx: CaseContext, entry: dict) -> dict:
    """Two sneaking uses on the wolf back to back from the client, then a third fired while the bag is open: one
    window opens and stays, and the bag holds what it held. Afterwards two separate opens show two windows."""
    check: Check = Check(ctx, SURFACE)
    fresh(ctx)
    bag_store(ctx, check)
    before: dict = count(ctx)
    need(ctx, 'race', 'watch')
    if not check.expect(open_bag(ctx, presses=2) is not None, 'sneak-using the wolf opened no saddlebag'):
        return check.result()
    open_count: dict = count(ctx)
    lifted(check, before, open_count, 'bag')
    check.see('useWhileOpen', race(ctx, 'usepet'))
    time.sleep(1.0)
    raced: dict = need(ctx, 'race', 'watched')
    check.see('stillOpen', bool(screen(ctx)) and BAG_TITLE in title(screen(ctx)))
    close(ctx)
    time.sleep(1.5)
    after: dict = count(ctx)
    conserved(check, before, after, 'bag')
    check.see('racedOpens', raced)
    check.expect(raced['opens'] == 1, f'three raced clicks opened {raced["opens"]} windows (expected 1)')
    need(ctx, 'race', 'watch')
    for _ in range(2):
        if open_bag(ctx) is not None:
            close(ctx)
            time.sleep(1.2)
    separate: dict = need(ctx, 'race', 'watched')
    check.see('separateOpens', separate)
    check.expect(count(ctx)['total'] == before['total'], 'the two separate opens changed the diamond count')
    check.control('the race (two opens each after the last window closed)', {'opens': separate['opens']}, {'opens': raced['opens']},
                  measure='windows opened by the clicks')
    check.expect(separate['opens'] == 2, f'two separate opens showed {separate["opens"]} windows (expected 2)')
    return check.result()


def saddlebag_far_pet(ctx: CaseContext, entry: dict) -> dict:
    """The bag opened beside the wolf, the wolf moved 1024 blocks away (another region on Folia), then the bag closed:
    the write lands on the wolf's side and the bag holds what the window held."""
    check: Check = Check(ctx, SURFACE)
    fresh(ctx)
    bag_store(ctx, check)
    before: dict = count(ctx)
    if not check.expect(open_bag(ctx) is not None, 'sneak-using the wolf opened no saddlebag'):
        return check.result()
    open_count: dict = count(ctx)
    lifted(check, before, open_count, 'bag')
    far_check(check, need(ctx, 'race', 'far', 'pet', FAR))
    check.see('platform', race(ctx, 'platform'))
    time.sleep(1.0)
    close(ctx)
    time.sleep(2.0)
    after: dict = count(ctx)
    conserved(check, before, after, 'bag')
    store_control(check, open_count, after, 'bag', 'closing with the wolf far away')
    return check.result()


def saddlebag_pet_gone(ctx: CaseContext, entry: dict) -> dict:
    """The wolf killed while its bag is open: on close the bag's contents come to the owner, none lost or doubled."""
    check: Check = Check(ctx, SURFACE)
    fresh(ctx)
    bag_store(ctx, check)
    before: dict = count(ctx)
    if not check.expect(open_bag(ctx) is not None, 'sneak-using the wolf opened no saddlebag'):
        return check.result()
    open_count: dict = count(ctx)
    lifted(check, before, open_count, 'bag')
    check.see('kill', need(ctx, 'race', 'killpets'))
    time.sleep(1.0)
    close(ctx)
    time.sleep(2.0)
    after: dict = count(ctx)
    check.see('before', before)
    check.see('after', after)
    check.expect(after['total'] == before['total'], f'{before["total"]} diamonds before, {after["total"]} after the wolf died with its bag open')
    check.expect(after['player'] + after['ground'] == before['bag'], f'the owner got {after["player"]} and {after["ground"]} lie on the ground '
                 f'(expected {before["bag"]} in all)')
    check.control('the wolf dying (the bag window open, items lifted out)', {'player': open_count['player']}, {'player': after['player']},
                  measure='diamonds the player holds')
    return check.result()


# Native panel over an open store ---------------------------------------------------------------------------------------

def native_panel(ctx: CaseContext, entry: dict) -> dict:
    """The Adapt panel opens for the native client (/adapt gui for the player) while the cargo window is open: the server closes the cargo
    first, so the golem holds its cargo again while the panel shows, and the Portkey opens it again afterwards."""
    check: Check = Check(ctx, SURFACE)
    fresh(ctx)
    cargo_store(ctx, check)
    before: dict = count(ctx)
    if not check.expect(open_cargo(ctx) is not None, 'the Portkey opened no cargo window'):
        return check.result()
    open_count: dict = count(ctx)
    lifted(check, before, open_count, 'cargo')
    check.see('panelCommand', ctx.rcon.lenient(f'adapt gui target=main player={ctx.actor}'))
    shown: dict = {}
    deadline: float = time.monotonic() + 8.0
    while time.monotonic() < deadline:
        tree: dict = ui(ctx) or {}
        shown = {'screen': tree.get('screen'), 'title': tree.get('title'), 'container': title(screen(ctx)) if screen(ctx) else None}
        if tree.get('screen') and CARGO_TITLE not in str(shown['container'] or ''):
            break
        time.sleep(0.25)
    check.see('panel', shown)
    check.expect(bool(shown.get('screen')) and CARGO_TITLE not in str(shown.get('container') or ''), '/adapt gui showed no native panel over the cargo')
    time.sleep(1.0)
    under_panel: dict = count(ctx)
    check.see('underPanel', under_panel)
    check.expect(under_panel['cargo'] == before['cargo'], f'with the panel open the golem holds {under_panel["cargo"]} (expected {before["cargo"]}: '
                 'the cargo window should have closed and stowed)')
    close(ctx)
    time.sleep(1.0)
    again: dict | None = open_cargo(ctx)
    check.expect(again is not None, 'the Portkey did not open the cargo again after the panel')
    if again is not None:
        check.see('reopened', summary(again))
        close(ctx)
        time.sleep(1.5)
    after: dict = count(ctx)
    conserved(check, before, after, 'cargo')
    store_control(check, open_count, under_panel, 'cargo', 'the native panel opening over the store')
    return check.result()


# Rift Access remote views ---------------------------------------------------------------------------------------------

def rift_setup(ctx: CaseContext, check: Check) -> tuple[int, int, int]:
    """Rift Access learned, a chest of 64 diamonds bound to the Portkey in hotbar slot 1, the player 20 blocks away
    with 16 cobblestone in hotbar slot 5. Returns the chest."""
    x, y, z = ARENA
    chest: tuple[int, int, int] = (x, y, z - 10)
    need(ctx, 'learn', 'adapt:rift/access', 1)
    need(ctx, 'place', x + 0.5, y, z - 7.5)
    time.sleep(0.6)
    fill_chest(ctx, chest)
    need(ctx, 'give', 'adapt:rift/bound_ender_pearl', 1)
    hotbar(ctx, 1)
    look_at(ctx, (chest[0] + 0.5, chest[1] + 0.5, chest[2] + 0.5))
    sneak(ctx, True)
    ctx.session.op('press-action', action='attack')
    time.sleep(0.6)
    sneak(ctx, False)
    need(ctx, 'place', x + 0.5, y, z + 10.5)
    time.sleep(0.8)
    return chest


def fill_chest(ctx: CaseContext, chest: tuple[int, int, int]) -> None:
    cx, cy, cz = chest
    console(ctx, f'setblock {cx} {cy} {cz} minecraft:air',
            f'setblock {cx} {cy} {cz} minecraft:chest[facing=south]{{Items:[{{Slot:0b,id:"{ITEM}",count:64}}]}}',
            'clear {actor} minecraft:cobblestone', 'clear {actor} ' + ITEM, 'item replace entity {actor} hotbar.4 with minecraft:cobblestone 16')


def open_remote(ctx: CaseContext) -> dict | None:
    hotbar(ctx, 1)
    look(ctx, 180.0, -60.0)
    use(ctx)
    return wait_screen(ctx, lambda shown: RIFT_TITLE in title(shown), 8.0) or wait_container(ctx, 2.0)


def take_and_put(ctx: CaseContext, found: dict) -> dict:
    """Shift-clicks the chest's slot 0 to take the diamonds and moves the cobblestone into chest slot 1, on whatever
    window is still shown."""
    if not found or not screen(ctx):
        return {'clicked': False}
    found = press_slot(ctx, 0, mods=['shift'])
    if screen(ctx):
        found = press_slot(ctx, hot(found, 4))
        found = press_slot(ctx, 1)
    return {'clicked': True, 'screenAfter': title(screen(ctx)) if screen(ctx) else None}


def rift_outcome(ctx: CaseContext) -> dict:
    diamonds: dict = count(ctx)
    cobble: dict = count(ctx, 'minecraft:cobblestone')
    return {'diamondsTaken': diamonds['player'], 'cobblestoneKept': cobble['player'], 'diamondsOnGround': diamonds['ground']}


def rift_view(ctx: CaseContext, entry: dict, cause: str) -> dict:
    """Control: from the intact chest the remote view takes the diamonds and keeps the cobblestone put in. Case: the
    chest goes (a wither's block change, a burn, or a silent /setblock) while the view is open; the view closes, so
    nothing can be taken from it or lost into it."""
    check: Check = Check(ctx, SURFACE)
    fresh(ctx)
    chest: tuple[int, int, int] = rift_setup(ctx, check)
    found: dict | None = open_remote(ctx)
    if not check.expect(bool(found), 'the bound Portkey opened no remote chest view'):
        return check.result()
    check.see('controlClicks', take_and_put(ctx, found))
    close(ctx)
    time.sleep(1.0)
    intact: dict = rift_outcome(ctx)
    check.see('intact', intact)
    fill_chest(ctx, chest)
    time.sleep(0.5)
    found = open_remote(ctx)
    if not check.expect(bool(found), 'the bound Portkey did not open the refilled chest'):
        return check.result()
    cx, cy, cz = chest
    if cause == 'setblock':
        check.see('removal', ctx.rcon.lenient(f'setblock {cx} {cy} {cz} minecraft:air'))
    else:
        removal: dict = need(ctx, 'race', 'rift', cause, cx, cy, cz)
        check.see('removal', removal)
        before_removal: dict = removal.get('viewBeforeRemoval') or {}
        check.expect(before_removal.get('open') is False, f'the {cause} event left the remote view open until the chest itself went: '
                     + json.dumps(before_removal)[:200])
    check.see('raceClicks', take_and_put(ctx, found))
    close(ctx)
    time.sleep(1.0)
    removed: dict = rift_outcome(ctx)
    check.see('removed', removed)
    check.expect(removed['diamondsTaken'] == 0, f'{removed["diamondsTaken"]} diamonds were taken from the view after the chest went (expected 0)')
    check.expect(removed['cobblestoneKept'] == 16, f'the player kept {removed["cobblestoneKept"]} of 16 cobblestone (the rest went into a removed chest)')
    if cause == 'wither':
        check.expect(removed['diamondsOnGround'] == 64, f'the wither-broken chest dropped {removed["diamondsOnGround"]} diamonds (expected 64)')
    check.expect(intact['diamondsTaken'] == 64 and intact['cobblestoneKept'] == 0,
                 f'control: the intact chest gave {intact["diamondsTaken"]} diamonds and took {16 - intact["cobblestoneKept"]} cobblestone (expected 64, 16)')
    picked: tuple[str, ...] = ('diamondsTaken', 'cobblestoneKept')
    check.control('the chest removal (the same clicks on the intact chest)', {key: intact[key] for key in picked},
                  {key: removed[key] for key in picked}, measure='diamonds taken and cobblestone kept')
    return check.result()


def rift_wither(ctx: CaseContext, entry: dict) -> dict:
    return rift_view(ctx, entry, 'wither')


def rift_burn(ctx: CaseContext, entry: dict) -> dict:
    return rift_view(ctx, entry, 'burn')


def rift_setblock(ctx: CaseContext, entry: dict) -> dict:
    return rift_view(ctx, entry, 'setblock')


# Slot backpack removed in the click's tick ----------------------------------------------------------------------------

def backpack_round(ctx: CaseContext, check: Check, how: str, take: bool) -> dict:
    """A fresh slot backpack of 64 diamonds opened from the hand; the next click (on the diamonds when `take`, else
    on an empty cell) removes the backpack inside that click's event; then the window is closed."""
    console(ctx, 'clear {actor}')
    need(ctx, 'skillx', 'backpack', 'diamond', 64)
    hotbar(ctx, 1)
    look(ctx, 0.0, 60.0)
    use(ctx)
    found: dict | None = wait_container(ctx, 6.0)
    if not found:
        raise RaceFailure('the backpack opened no window')
    diamonds: list[dict] = [entry for entry in found.get('slots', []) if int(entry.get('index', -1)) < menu_size(found) and entry.get('item') == ITEM]
    empty: list[dict] = [entry for entry in found.get('slots', []) if int(entry.get('index', -1)) < menu_size(found) and not entry.get('item')]
    target: list[dict] = diamonds if take else empty
    if not target:
        raise RaceFailure('the backpack window has no ' + ('diamond' if take else 'empty') + ' cell: ' + json.dumps(summary(found))[:300])
    need(ctx, 'race', 'arm', how)
    press_slot(ctx, int(target[0]['index']))
    armed: dict = need(ctx, 'race', 'armed')
    close(ctx)
    time.sleep(1.5)
    result: dict = count(ctx)
    result['armed'] = armed
    if not armed.get('fired'):
        raise RaceFailure('the click never reached the armed removal: ' + json.dumps(armed))
    return result


def backpack_click(ctx: CaseContext, entry: dict, how: str) -> dict:
    """Control: the backpack removed in the tick of a click that takes nothing. Case: removed in the tick of the click
    that takes its 64 diamonds to the cursor. Moved into a chest, the backpack never also holds the taken stack;
    cleared, only the taken stack is left."""
    check: Check = Check(ctx, SURFACE)
    fresh(ctx)
    learn_top(ctx, 'adapt:crafting/backpacks')
    empty_click: dict = backpack_round(ctx, check, how, take=False)
    check.see('emptyClick', empty_click)
    need(ctx, 'race', 'floor', 12)
    taken: dict = backpack_round(ctx, check, how, take=True)
    check.see('takeClick', taken)
    if how == 'move':
        check.expect(taken['containerPacked'] == 0 and taken['player'] == 64 and taken['total'] == 64,
                     f'taking the stack while the backpack moved left {taken["player"]} with the player and {taken["containerPacked"]} in the moved '
                     f'backpack, {taken["total"]} in all (expected 64, 0, 64)')
        check.expect(empty_click['containerPacked'] == 64 and empty_click['total'] == 64,
                     f'control: the moved backpack holds {empty_click["containerPacked"]} of 64 after a click that took nothing')
        measure: tuple[str, ...] = ('player', 'containerPacked')
    else:
        check.expect(taken['player'] == 64 and taken['total'] == 64,
                     f'taking the stack while /clear removed the backpack left {taken["player"]} with the player, {taken["total"]} in all (expected 64, 64)')
        check.expect(empty_click['backpacks'] == 0 and empty_click['total'] <= 64,
                     f'control: /clear left {empty_click["backpacks"]} backpacks and {empty_click["total"]} diamonds after a click that took nothing')
        measure = ('player', 'packed')
    check.control('the taken stack (the same removal on a click that took nothing)', {key: empty_click[key] for key in measure},
                  {key: taken[key] for key in measure}, measure='diamonds with the player and in the removed backpack')
    return check.result()


def backpack_move(ctx: CaseContext, entry: dict) -> dict:
    return backpack_click(ctx, entry, 'move')


def backpack_clear(ctx: CaseContext, entry: dict) -> dict:
    return backpack_click(ctx, entry, 'clear')


# /stop with a store open ------------------------------------------------------------------------------------------------

def server_pid(ctx: CaseContext) -> int:
    import uiclient
    pid_file: Path = uiclient.MULTIPLEXOR / 'consumers' / 'plugin-consumers' / 'state' / 'runtime' / (ctx.server_name + '.server.pid')
    pid: int = int(pid_file.read_text().strip())
    command: str = subprocess.run(['ps', '-p', str(pid), '-o', 'args='], capture_output=True, text=True).stdout
    if 'java' not in command:
        raise RuntimeError(f'pid {pid} from {pid_file} is not the server java process: {command.strip()[:200]}')
    return pid


def wait_until(probe: Callable[[], object], timeout: float, interval: float = 0.25) -> object:
    deadline: float = time.monotonic() + timeout
    while time.monotonic() < deadline:
        value: object = probe()
        if value:
            return value
        time.sleep(interval)
    return None


def stop_and_restart(ctx: CaseContext) -> dict:
    """/stop on the lane's own server (its shutdown path, not a kill), start it again through the Multiplexor and
    reconnect the client; the modded lane's kill_and_restart with a graceful stop."""
    import uiclient
    if not ctx.server_name.startswith('adapt-proof-ui-'):
        raise RuntimeError('refusing to stop a server outside the lane prefix: ' + ctx.server_name)
    pid: int = server_pid(ctx)
    stopped_at: float = time.time()
    try:
        ctx.session.rcon('stop')
    except (RuntimeError, OSError):
        pass
    exited: object = wait_until(lambda: subprocess.run(['ps', '-p', str(pid)], capture_output=True).returncode != 0, 180)
    if not exited:
        os.kill(pid, signal.SIGKILL)
        raise RuntimeError('the server did not stop within 180 s of /stop; killed it')
    log: Path = ctx.server / 'logs' / 'latest.log'
    if log.is_file():
        log.rename(ctx.report_dir / f'server-before-stop-{int(stopped_at)}.log')
    environment: dict[str, str] = {**os.environ, 'JVM_ARGS': '-XX:+UseG1GC', 'HEAP_SIZE': '3G'}
    with uiclient.machine_lock('multiplexor', 600):
        subprocess.run([str(uiclient.MULTIPLEXOR / 'start.sh'), '--consumer', 'plugin', 'runtime', 'start', ctx.server_name, '--no-console'],
                       cwd=uiclient.MULTIPLEXOR, env=environment, check=True, capture_output=True, timeout=300)
    uiclient.wait_server(ctx.server)
    ctx.session.console.close()
    uiclient.wait_ticking(ctx.session.console)
    port: int = int(uiclient.server_properties(ctx.server / 'server.properties')['server-port'])
    ctx.session.server_port = port
    time.sleep(2)
    ctx.session.op('connect', address=f'127.0.0.1:{port}')
    ctx.session.wait_connected()
    time.sleep(3)
    return {'stoppedPid': pid, 'stopSeconds': round(time.time() - stopped_at, 1), 'restartedOnPort': port}


def stop_with_store(ctx: CaseContext, entry: dict, store: str) -> dict:
    """The store opened (items lifted into the window), the server stopped with /stop and started again: the store's
    backing holds what it held before it opened, and the count is unchanged."""
    check: Check = Check(ctx, SURFACE)
    fresh(ctx)
    backing: str = 'cargo' if store == 'cargo' else 'bag'
    if store == 'cargo':
        cargo_store(ctx, check)
    else:
        bag_store(ctx, check)
    before: dict = count(ctx)
    found: dict | None = open_cargo(ctx) if store == 'cargo' else open_bag(ctx)
    if not check.expect(bool(found), f'the {store} window did not open'):
        return check.result()
    open_count: dict = count(ctx)
    lifted(check, before, open_count, backing)
    check.see('restart', stop_and_restart(ctx))
    close(ctx)
    if store == 'cargo':
        golems: object = wait_until(lambda: (proof(ctx, 'golem', 'snapshot').get('golems') or None), 60, 1.0)
        check.see('golemsAfterRestart', golems)
    else:
        wait_until(lambda: any(pet.get('valid') for pet in (need(ctx, 'race', 'count', ITEM, RADIUS).get('bags') or {}).get('pets') or []), 60, 1.0)
    time.sleep(1.0)
    after: dict = count(ctx)
    conserved(check, before, after, backing)
    store_control(check, open_count, after, backing, '/stop and restart')
    return check.result()


def stop_cargo(ctx: CaseContext, entry: dict) -> dict:
    return stop_with_store(ctx, entry, 'cargo')


def stop_saddlebag(ctx: CaseContext, entry: dict) -> dict:
    return stop_with_store(ctx, entry, 'saddlebag')


# Dispatch -------------------------------------------------------------------------------------------------------------

CASES: dict[str, Callable[[CaseContext, dict], dict]] = {
    'race:cargo-double-use': cargo_double_use,
    'race:cargo-double-close': cargo_double_close,
    'race:cargo-far-golem': cargo_far_golem,
    'race:saddlebag-double-close': saddlebag_double_close,
    'race:saddlebag-reclick': saddlebag_reclick,
    'race:saddlebag-far-pet': saddlebag_far_pet,
    'race:saddlebag-pet-gone': saddlebag_pet_gone,
    'race:native-panel-over-store': native_panel,
    'race:rift-view-wither': rift_wither,
    'race:rift-view-burn': rift_burn,
    'race:rift-view-setblock': rift_setblock,
    'race:backpack-click-move': backpack_move,
    'race:backpack-click-clear': backpack_clear,
    'race:stop-cargo-open': stop_cargo,
    'race:stop-saddlebag-open': stop_saddlebag,
}


def run(ctx: CaseContext, entry: dict) -> dict:
    function: Callable[[CaseContext, dict], dict] | None = CASES.get(entry['id'])
    if function is None:
        return blocked('no race case for ' + entry['id'])
    try:
        result: dict = function(ctx, entry)
    except RaceFailure as failure:
        result = outcome('fail', error=str(failure)[:1500], commands=ctx.rcon.history[-40:])
    finally:
        close(ctx)
        try:
            sneak(ctx, False)
            ctx.session.op('release')
        except (RuntimeError, OSError):
            pass
    result['evidence'].setdefault('commands', ctx.rcon.history[-40:])
    return result
