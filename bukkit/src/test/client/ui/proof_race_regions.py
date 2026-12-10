"""Race checks that run their world and inventory edits through /adaptqa proof race on the region that owns them, for
Folia, whose console has no vanilla setblock, item, clear or entity commands; and the backpack /stop checks, which use
those edits on both servers.

On Folia (proof_lane.py --server folia) the Rift Access remote view checks fill and remove their chest through the
fixture on the chest's region, and the /clear backpack check removes the backpack on the player's own thread inside
the click (what that /clear does). Paper keeps the vanilla commands of proof_race.py for those ids. Every other race id
runs proof_race.py unchanged on either server.
"""
from __future__ import annotations

import json
import time
from typing import Callable

import proof_race as pr
from proof_cases import CaseContext, blocked, outcome
from proof_race import ARENA, ITEM, RaceFailure, count, fresh, learn_top, need, open_remote, rift_outcome, stop_and_restart, take_and_put
from proof_ui_cases_g2 import hot, hotbar, press_slot
from proof_ui_checks import Check, close, look, look_at, sneak, wait_container

STOP_PUT: int = 64


def place_chest(ctx: CaseContext, chest: tuple[int, int, int]) -> None:
    """A fresh chest of 64 diamonds at `chest` (on its region), the player's diamonds and cobblestone gone and 16
    cobblestone in hotbar slot 5."""
    need(ctx, 'race', 'chest', *chest, ITEM, 64)
    need(ctx, 'race', 'strip', 'minecraft:cobblestone', ITEM)
    need(ctx, 'race', 'slot', 4, 'minecraft:cobblestone', 16)


def rift_setup(ctx: CaseContext) -> tuple[int, int, int]:
    """proof_race.rift_setup with the chest and hotbar set through the fixture."""
    x, y, z = ARENA
    chest: tuple[int, int, int] = (x, y, z - 10)
    need(ctx, 'learn', 'adapt:rift/access', 1)
    need(ctx, 'place', x + 0.5, y, z - 7.5)
    time.sleep(0.6)
    place_chest(ctx, chest)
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


def rift_view(ctx: CaseContext, entry: dict, cause: str) -> dict:
    """proof_race.rift_view on Folia: the same control and case, the silent removal through /adaptqa proof race remove
    (air with no event, as /setblock) on the chest's region."""
    check: Check = Check(ctx, pr.SURFACE)
    fresh(ctx)
    chest: tuple[int, int, int] = rift_setup(ctx)
    found: dict | None = open_remote(ctx)
    if not check.expect(bool(found), 'the bound Portkey opened no remote chest view'):
        return check.result()
    check.see('controlClicks', take_and_put(ctx, found))
    close(ctx)
    time.sleep(1.0)
    intact: dict = rift_outcome(ctx)
    check.see('intact', intact)
    place_chest(ctx, chest)
    time.sleep(0.5)
    found = open_remote(ctx)
    if not check.expect(bool(found), 'the bound Portkey did not open the refilled chest'):
        return check.result()
    if cause == 'setblock':
        check.see('removal', need(ctx, 'race', 'remove', *chest))
    else:
        removal: dict = need(ctx, 'race', 'rift', cause, *chest)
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


def stop_backpack(ctx: CaseContext, entry: dict, mode: str) -> dict:
    """An empty backpack of `mode` opened from the hand, the 64 diamonds of hotbar slot 2 shift-clicked into its
    window, the server stopped with /stop while the window is open and started again: the backpack holds what was put
    in and the diamond count is unchanged. Control: the count taken before anything went in (all loose, none packed)."""
    check: Check = Check(ctx, pr.SURFACE)
    fresh(ctx)
    learn_top(ctx, 'adapt:crafting/backpacks')
    need(ctx, 'race', 'strip')
    check.see('backpack', need(ctx, 'race', 'backpack', mode))
    need(ctx, 'race', 'slot', 1, ITEM, STOP_PUT)
    before: dict = count(ctx)
    hotbar(ctx, 1)
    look(ctx, 0.0, 60.0)
    ctx.session.op('press-action', action='use')
    found: dict | None = wait_container(ctx, 6.0)
    if not found:
        raise RaceFailure('the ' + mode + ' backpack opened no window')
    press_slot(ctx, hot(found, 1), mods=['shift'])
    time.sleep(1.0)
    put_count: dict = count(ctx)
    loose_before: int = before['player'] - before['packed']
    put: int = loose_before - (put_count['player'] - put_count['packed'])
    check.see('before', before)
    check.see('afterPut', put_count)
    if put <= 0:
        raise RaceFailure('shift-clicking the diamonds put nothing into the ' + mode + ' backpack: ' + json.dumps(put_count))
    check.see('restart', stop_and_restart(ctx))
    close(ctx)
    time.sleep(1.0)
    after: dict = count(ctx)
    check.see('after', after)
    loose_after: int = after['player'] - after['packed']
    check.expect(after['packed'] == put, f'the {mode} backpack holds {after["packed"]} after the restart (put in: {put})')
    check.expect(loose_after == loose_before - put, f'{loose_after} diamonds loose after the restart (expected {loose_before - put})')
    check.expect(after['total'] == before['total'], f'{before["total"]} diamonds before, {after["total"]} after the restart')
    check.control('the put and the restart (the count before anything went in)', {'loose': loose_before, 'packed': before['packed']},
                  {'loose': loose_after, 'packed': after['packed']}, measure='diamonds loose and packed in the backpack')
    return check.result()


FOLIA_CASES: dict[str, Callable[[CaseContext, dict], dict]] = {
    'race:rift-view-wither': lambda ctx, entry: rift_view(ctx, entry, 'wither'),
    'race:rift-view-burn': lambda ctx, entry: rift_view(ctx, entry, 'burn'),
    'race:rift-view-setblock': lambda ctx, entry: rift_view(ctx, entry, 'setblock'),
    'race:backpack-click-clear': lambda ctx, entry: pr.backpack_click(ctx, entry, 'wipe'),
}

CASES: dict[str, Callable[[CaseContext, dict], dict]] = {
    'race:stop-backpack-slots-open': lambda ctx, entry: stop_backpack(ctx, entry, 'slots'),
    'race:stop-backpack-bundle-open': lambda ctx, entry: stop_backpack(ctx, entry, 'bundle'),
}


def case_ids() -> set[str]:
    """Every race id with a case in proof_race.py or here."""
    return set(pr.CASES) | set(CASES)


def run(ctx: CaseContext, entry: dict, server: str) -> dict:
    """The race case for `entry` on `server`: a case of this module where it has one, else proof_race.run."""
    function: Callable[[CaseContext, dict], dict] | None = CASES.get(entry['id'])
    if function is None and server == 'folia':
        function = FOLIA_CASES.get(entry['id'])
    if function is None:
        return pr.run(ctx, entry) if entry['id'] in pr.CASES else blocked('no race case for ' + entry['id'])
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
