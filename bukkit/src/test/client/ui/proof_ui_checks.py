"""ui:check:<id> cases of the real-client lane: the manual UI checks of ui-live-checks.json, each opened on its surface and
asserted on what the client shows. chest is a client without the Adapt mod that declined the server pack, pack the same
client with the pack loaded (both see the server's own container menus), native the client with the Adapt mod (native
screens with a UiProbe tree). Every case returns proof_cases.outcome(...): pass needs an observed assertion."""
from __future__ import annotations

import json
import re
import time
from typing import Callable

import proof_bridge as pb
from proof_cases import CaseContext, blocked, control, outcome, tree_summary

PLAYER_SLOTS: int = 36


class Check:
    """What a case observed: named facts and failed expectations; the verdict is pass when nothing failed."""

    def __init__(self, ctx: CaseContext, surface: str) -> None:
        self.ctx: CaseContext = ctx
        self.surface: str = surface
        self.facts: dict[str, object] = {}
        self.failures: list[str] = []
        self.controlled: dict | None = None

    def control(self, without: str, positive: object, negative: object, measure: str = '', setup_ok: bool = True) -> bool:
        """The same measure taken without the feature (`without` says what was taken away) and with it, in this session;
        a pass needs both observed (never None) and different. setup_ok=False when removing the feature did not
        complete. Returns whether they differ."""
        self.controlled = control(without, positive, negative, measure, setup_ok)
        return self.expect(self.controlled['differs'], 'the control without ' + without + ' looks the same as the case')

    def see(self, name: str, value: object) -> object:
        self.facts[name] = value
        return value

    def expect(self, ok: bool, text: str) -> bool:
        if not ok:
            self.failures.append(text)
        return ok

    def result(self, **extra: object) -> dict:
        evidence: dict = {'surface': self.surface, 'facts': self.facts, **extra, 'commands': self.ctx.rcon.history[-40:]}
        if self.controlled is not None:
            evidence['control'] = self.controlled
        elif not self.failures:
            self.failures.append('no control was measured')
        if self.failures:
            return outcome('fail', error='; '.join(self.failures)[:1500], **evidence)
        return outcome('pass', **evidence)


# Server side ----------------------------------------------------------------------------------------------------------

def console(ctx: CaseContext, *commands: str) -> list[str]:
    return [ctx.rcon.lenient(command.replace('{actor}', ctx.actor)) for command in commands]


def ordinary(ctx: CaseContext) -> None:
    """The fixture acts only on a non-operator studio player."""
    ctx.rcon.lenient('deop ' + ctx.actor)


def operator(ctx: CaseContext) -> None:
    ctx.rcon.lenient('op ' + ctx.actor)


def learn(ctx: CaseContext, adaptation: str, level: int = 1) -> dict:
    ordinary(ctx)
    reply: dict | None = pb.proof(ctx.rcon, 'learn', ctx.actor, adaptation, str(level))
    if reply is None or reply.get('ok') is False:
        raise RuntimeError('proof learn ' + adaptation + ' refused: ' + json.dumps(reply)[:400])
    return reply


def give(ctx: CaseContext, name: str, amount: int = 1) -> dict:
    ordinary(ctx)
    reply: dict | None = pb.proof(ctx.rcon, 'give', ctx.actor, name, str(amount))
    if reply is None or reply.get('ok') is False:
        raise RuntimeError('proof give ' + name + ' refused: ' + json.dumps(reply)[:400])
    return reply


def position(ctx: CaseContext) -> tuple[int, int, int]:
    player: dict = ctx.session.state().get('player', {})
    return int(float(player.get('x', 0)) // 1), int(float(player.get('y', 0)) // 1), int(float(player.get('z', 0)) // 1)


def fresh(ctx: CaseContext, *commands: str) -> None:
    """Arena set, empty inventory, hotbar slot 1, looking level to the south, then the case's console setup."""
    close(ctx)
    ordinary(ctx)
    ctx.stage.set('arena')
    console(ctx, 'clear {actor}', 'adapt unmutate all player={actor}', *commands)
    ctx.session.op('key', name='1', mods=[], action='tap')
    look(ctx, 0.0, 0.0)


# Client side ----------------------------------------------------------------------------------------------------------

def look(ctx: CaseContext, yaw: float, pitch: float) -> None:
    ctx.session.op('look', style='instant', yaw=yaw, pitch=pitch)
    time.sleep(0.4)


def look_at(ctx: CaseContext, point: tuple[float, float, float]) -> dict:
    pb.look_at(ctx.adapter, point)
    time.sleep(0.4)
    return ctx.session.state().get('player', {}).get('target', {})


def chat(ctx: CaseContext, command: str) -> None:
    ctx.session.op('command', command=command.lstrip('/'))
    time.sleep(0.8)


def use(ctx: CaseContext) -> None:
    ctx.session.op('press-action', action='use')
    time.sleep(0.6)


def attack(ctx: CaseContext) -> None:
    ctx.session.op('press-action', action='attack')
    time.sleep(0.6)


def sneak(ctx: CaseContext, down: bool) -> None:
    ctx.session.op('hold', action='sneak', down=down, ticks=0)
    time.sleep(0.3)


def state(ctx: CaseContext) -> dict:
    return ctx.session.state()


def screen(ctx: CaseContext) -> dict:
    return ctx.session.state().get('screen') or {}


def wait_container(ctx: CaseContext, timeout: float = 8.0) -> dict | None:
    """The open container screen once it shows, else None."""
    try:
        ctx.session.op('wait-screen', timeout=timeout + 4, **{'class': 'AbstractContainerScreen', 'timeoutMs': int(timeout * 1000), 'none': False})
    except RuntimeError:
        return None
    time.sleep(0.5)
    return screen(ctx)


def wait_screen(ctx: CaseContext, predicate: Callable[[dict], bool], timeout: float = 8.0) -> dict | None:
    deadline: float = time.monotonic() + timeout
    while time.monotonic() < deadline:
        found: dict = screen(ctx)
        if found and predicate(found):
            return found
        time.sleep(0.25)
    return None


def wait_ui(ctx: CaseContext, predicate: Callable[[dict], bool], timeout: float = 8.0) -> dict | None:
    """The native UiProbe tree once the predicate holds, else None."""
    deadline: float = time.monotonic() + timeout
    while time.monotonic() < deadline:
        tree: dict = pb.ui_tree(ctx.adapter)
        if tree and predicate(tree):
            return tree
        time.sleep(0.25)
    return None


def no_screen(ctx: CaseContext, check: Check, step: str, settle: float = 0.6) -> bool:
    """Guard for a step that is not meant to open anything: after settle seconds no screen may be open, since every later
    key and click would land in that window and fail somewhere unrelated."""
    time.sleep(settle)
    shown: dict = screen(ctx)
    if not shown:
        return True
    check.see('openAfter:' + step, {'class': shown.get('class'), 'title': title(shown), 'size': menu_size(shown)})
    return check.expect(False, f'a {shown.get("class")} screen {title(shown)!r} is open after {step}, which opens nothing')


def close(ctx: CaseContext) -> None:
    for _ in range(3):
        if ctx.session.state().get('screen') is None:
            return
        ctx.session.op('key', name='escape', mods=[], action='tap')
        time.sleep(0.5)


def menu_size(found: dict) -> int:
    return max(0, len(found.get('slots', [])) - PLAYER_SLOTS)


def menu_slots(found: dict) -> list[dict]:
    size: int = menu_size(found)
    return [entry for entry in found.get('slots', []) if int(entry.get('index', -1)) < size]


def slot(found: dict, index: int) -> dict:
    return next((entry for entry in found.get('slots', []) if int(entry.get('index', -1)) == index), {})


def named(found: dict, pattern: str) -> dict | None:
    """The first menu slot whose display name matches the pattern (case-insensitive)."""
    expression: re.Pattern[str] = re.compile(pattern, re.IGNORECASE)
    return next((entry for entry in menu_slots(found) if entry.get('item') and expression.search(plain(entry.get('name')))), None)


def plain(text: object) -> str:
    return re.sub(r'§.', '', str(text or ''))


def click(ctx: CaseContext, entry: dict, button: str = 'left', mods: list[str] | None = None) -> dict:
    ctx.session.op('click', x=entry['x'], y=entry['y'], button=button, mods=mods or [], count=1)
    time.sleep(0.8)
    return screen(ctx)


def title(found: dict) -> str:
    return plain(found.get('title'))


def summary(found: dict) -> dict:
    return {'class': found.get('class'), 'title': title(found), 'size': menu_size(found),
            'slots': [{'index': entry.get('index'), 'item': entry.get('item'), 'name': plain(entry.get('name')), 'count': entry.get('count')}
                      for entry in menu_slots(found) if entry.get('item')][:60]}


def actionbar(ctx: CaseContext) -> list[str]:
    return [plain(notice.get('text', '')) for notice in ctx.session.state().get('events', {}).get('actionbar', [])][-10:]


def shot(ctx: CaseContext, name: str) -> str:
    path = ctx.report_dir / (name + '.png')
    try:
        ctx.session.op('screenshot', timeout=60, path=str(path))
    except RuntimeError:
        return ''
    return str(path)


def ui(ctx: CaseContext) -> dict:
    return pb.ui_tree(ctx.adapter)


def widget(tree: dict, identifier: str) -> dict | None:
    return pb.find(tree, identifier)


def widgets(tree: dict, pattern: str) -> list[dict]:
    expression: re.Pattern[str] = re.compile(pattern)
    return [found for found in pb.widgets(tree) if expression.search(str(found.get('id', '')))]


# Dispatch -------------------------------------------------------------------------------------------------------------

CASES: dict[str, Callable[[CaseContext, dict], dict]] = {}


def case(*names: str) -> Callable[[Callable[[CaseContext, dict], dict]], Callable[[CaseContext, dict], dict]]:
    def register(function: Callable[[CaseContext, dict], dict]) -> Callable[[CaseContext, dict], dict]:
        for name in names:
            CASES[name] = function
        return function
    return register


def run(ctx: CaseContext, entry: dict) -> dict:
    name: str = entry['id'].split(':', 2)[2]
    function: Callable[[CaseContext, dict], dict] | None = CASES.get(name)
    if function is None:
        return blocked('no client case for ' + entry['id'] + ' yet')
    try:
        return function(ctx, entry)
    finally:
        close(ctx)
        try:
            sneak(ctx, False)
            ctx.session.op('release')
        except (RuntimeError, OSError):
            pass


CASE_MODULES: tuple[str, ...] = ('proof_ui_cases_g1', 'proof_ui_cases_g2', 'proof_ui_cases_g3',
                                'proof_ui_cases_g4', 'proof_ui_cases_g5', 'proof_ui_cases_locale')


def load_cases() -> None:
    """Imports every case module present; each registers its cases on CASES."""
    import importlib
    import importlib.util
    for module in CASE_MODULES:
        if importlib.util.find_spec(module) is not None:
            importlib.import_module(module)


load_cases()
