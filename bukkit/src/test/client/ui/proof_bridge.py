"""The demo beat protocol on top of the hidden-client bridge, the studio stage, and console helpers for the proof lane.

The demo beats (bukkit/src/test/demo/beats.py) and assertions talk to the footage client's bridge. The proof lane runs
the hidden 26.1.2 client from uiclient.py instead, so DemoAdapter translates every demo operation into uiclient bridge
operations and reshapes /state into the fields the beats and `client` assertions read. An operation the hidden bridge
cannot perform raises Unsupported, and the case reports blocked with that reason.
"""
from __future__ import annotations

import json
import math
import re
import time
from dataclasses import dataclass, field
from pathlib import Path
from typing import Callable, Protocol

ERROR_MARKERS: tuple[str, ...] = ('ADAPT_QA ERROR', 'Unknown or incomplete command', 'Incorrect argument', 'No player was found',
                                  'Unknown adaptation', 'Unknown skill')
# Keys held through the bridge's gameplay actions; the rest of the demo key names are tapped as their default key.
HOLD_ACTIONS: frozenset[str] = frozenset({'forward', 'back', 'left', 'right', 'jump', 'sneak', 'sprint', 'attack', 'use'})
TAP_KEYS: dict[str, str] = {'swapHands': 'f', 'drop': 'q', 'inventory': 'e'}
MOUSE_BUTTONS: dict[int, str] = {0: 'left', 1: 'right', 2: 'middle'}
# Adapt key bindings: the default chord, or the key options.txt binds for a binding without a default.
KEYBINDS: dict[str, tuple[str, tuple[str, ...]]] = {
    'key.adapt.open_skills': ('slash', ('shift',)),
    'key.adapt.open_hud_editor': ('f6', ()),
    'key.adapt.toggle_hud': ('f7', ()),
}
KEY_OPTIONS: list[str] = ['key_key.adapt.open_hud_editor:key.keyboard.f6', 'key_key.adapt.toggle_hud:key.keyboard.f7']


def client_options(minecraft: str) -> list[str]:
    """options.txt lines binding the Adapt keys without a default. Key lines need the client's data version on a
    version: line, or the options data fixer reads them as LWJGL 2 key codes and discards the whole file."""
    import zipfile
    import launcher
    jar: Path = launcher.LIBRARIES / 'com/mojang/minecraft' / minecraft / f'minecraft-{minecraft}-client.jar'
    try:
        with zipfile.ZipFile(jar) as archive:
            version: int = int(json.loads(archive.read('version.json'))['world_version'])
    except (OSError, KeyError, ValueError, zipfile.BadZipFile):
        return []
    return ['version:' + str(version), *KEY_OPTIONS]
EYE_HEIGHT: float = 1.62


class Unsupported(RuntimeError):
    """A demo operation the hidden-client bridge has no equivalent for."""


class Session(Protocol):
    def state(self) -> dict: ...

    def op(self, operation_name: str, /, timeout: float = 30, **values: object) -> dict: ...

    def rcon(self, text: str) -> str: ...


def console_error(reply: str) -> str:
    """The error a console reply carries, or an empty string."""
    for marker in ERROR_MARKERS:
        if marker in reply:
            return reply.strip()[:500]
    return ''


class StudioRcon:
    """The server console as the demo modules expect it: command(text) -> reply, raising on a fixture or parser error."""

    def __init__(self, session: Session) -> None:
        self.session: Session = session
        self.history: list[dict] = []
        self.server_log: Path | None = None

    def command(self, text: str) -> str:
        reply: str = self.session.rcon(text)
        self.history.append({'command': text, 'reply': reply[:600]})
        error: str = console_error(reply)
        if error:
            raise RuntimeError(text + ': ' + error)
        return reply

    def lenient(self, text: str) -> str:
        """Runs a command whose failure is an answer, not a fault (a data get on a missing path, a probe that may not exist)."""
        reply: str = self.session.rcon(text)
        self.history.append({'command': text, 'reply': reply[:600]})
        return reply


def demo_state(raw: dict) -> dict:
    """The hidden bridge's /state in the shape the demo beats and `client` assertions read."""
    screen: dict | None = raw.get('screen')
    window: dict = raw.get('window') or {}
    player: dict = raw.get('player') or {}
    container: dict | None = None
    if screen is not None and 'slots' in screen:
        container = {'id': 0, 'title': screen.get('title', ''),
                     'slots': [{'index': slot['index'], 'name': slot.get('name', ''), 'item': slot.get('item'), 'count': slot.get('count', 0),
                                'screenX': slot['x'], 'screenY': slot['y']} for slot in screen['slots']]}
        if 'EnchantmentScreen' in str(screen.get('class', '')) and 'left' in screen:
            container['controls'] = [{'index': index, 'screenX': point[0], 'screenY': point[1]}
                                     for index, point in enumerate(container_button(screen, row) for row in range(3))]
    return {'ticks': int(raw.get('ticks', 0)),
            'position': {'x': float(player.get('x', 0.0)), 'y': float(player.get('y', 0.0)), 'z': float(player.get('z', 0.0))},
            'screenTitle': screen.get('title') if screen else None,
            'screenClass': screen.get('class') if screen else None,
            'container': container,
            'cursor': {'x': float(window.get('cursorX', 0.0)), 'y': float(window.get('cursorY', 0.0))},
            'turning': False, 'cursorMoving': False, 'events': [],
            'player': player, 'window': window, 'uiTree': raw.get('uiTree'), 'marks': raw.get('marks')}


class DemoAdapter:
    """beats.BridgeClient over a uiclient Session."""

    def __init__(self, session: Session) -> None:
        self.session: Session = session
        self.cursor: tuple[float, float] = (1.0, 1.0)
        self.log: list[dict] = []

    def state(self) -> dict:
        return demo_state(self.session.state())

    def raw(self) -> dict:
        return self.session.state()

    def command(self, operation: str, **values: object) -> dict:
        self.log.append({'op': operation, **{key: value for key, value in values.items() if key != 'containerId'}})
        handler: Callable[[dict], dict] | None = getattr(self, 'op_' + operation.replace('-', '_'), None)
        if handler is None:
            raise Unsupported('the hidden client bridge has no ' + operation + ' operation')
        return handler(values)

    def op_ui(self, values: dict) -> dict:
        tree: object = self.session.state().get('uiTree')
        return {'ui': tree if isinstance(tree, dict) else {'screen': None}}

    def op_look(self, values: dict) -> dict:
        return self.session.op('look', style='instant', yaw=float(values['yaw']), pitch=float(values['pitch']))

    def op_keybind(self, values: dict) -> dict:
        name: str = str(values['name'])
        if name not in KEYBINDS:
            raise Unsupported('no key is known for binding ' + name)
        key, mods = KEYBINDS[name]
        return self.session.op('key', name=key, mods=list(mods), action='tap')

    def op_chat(self, values: dict) -> dict:
        text: str = str(values.get('command', values.get('text', '')))
        return self.session.op('command', command=text)

    def op_cursor(self, values: dict) -> dict:
        self.cursor = (float(values['x']), float(values['y']))
        return self.session.op('mouse-move', ticks=0, x=self.cursor[0], y=self.cursor[1])

    def op_mouse(self, values: dict) -> dict:
        button: str = MOUSE_BUTTONS[int(values.get('button', 0))]
        action: str = str(values.get('action', 'click'))
        x, y = self.cursor
        if action == 'click':
            return self.session.op('click', x=x, y=y, button=button, mods=[], count=1)
        if action in ('down', 'up'):
            return self.session.op('mouse-' + action, x=x, y=y, button=button)
        raise Unsupported('mouse action ' + action)

    def op_screen_key(self, values: dict) -> dict:
        return self.session.op('key', name=str(values['key']), mods=[], action=str(values.get('action', 'tap')))

    def op_scroll(self, values: dict) -> dict:
        x, y = self.cursor
        return self.session.scroll(x, y, float(values['amount']))

    def op_keys(self, values: dict) -> dict:
        lease: int = int(values.get('leaseTicks', 100))
        result: dict = {}
        for name, down in values.items():
            if name == 'leaseTicks':
                continue
            if name in HOLD_ACTIONS:
                result = self.session.op('hold', action=name, down=bool(down), ticks=lease if down else 0)
            elif name in TAP_KEYS:
                if down:
                    result = self.session.op('key', name=TAP_KEYS[name], mods=[], action='tap')
            else:
                raise Unsupported('key ' + name)
        return result

    def op_release(self, values: dict) -> dict:
        return self.session.op('release')

    def op_click(self, values: dict) -> dict:
        key: str = str(values['key'])
        if key in ('attack', 'use'):
            return self.session.op('press-action', action=key)
        if key in TAP_KEYS:
            return self.session.op('key', name=TAP_KEYS[key], mods=[], action='tap')
        raise Unsupported('click key ' + key)

    def op_slot(self, values: dict) -> dict:
        return self.session.op('key', name=str(int(values['index']) + 1), mods=[], action='tap')

    def op_clear_events(self, values: dict) -> dict:
        return self.session.op('clear-events')

    def op_window(self, values: dict) -> dict:
        action: str = str(values['action'])
        screen: dict = self.raw().get('screen') or {}
        if action == 'list':
            return {'ok': True, 'screen': screen}
        if action == 'close':
            return self.session.op('key', name='escape', mods=[], action='tap')
        if action == 'drop':
            return self.session.op('key', name='q', mods=[], action='tap')
        if action == 'button':
            x, y = container_button(screen, int(values['index']))
            self.cursor = (x, y)
            return self.session.op('click', x=x, y=y, button='left', mods=[], count=1)
        x, y = slot_point(screen, int(values['slot'])) if 'slot' in values else self.cursor
        self.cursor = (x, y)
        if action == 'hover':
            return self.session.op('mouse-move', ticks=0, x=x, y=y)
        if action in ('click', 'shift'):
            button: str = 'right' if int(values.get('button', 0)) == 1 else 'left'
            return self.session.op('click', x=x, y=y, button=button, mods=['shift'] if action == 'shift' else [], count=1)
        raise Unsupported('window ' + action + ' (no bridge gesture for it)')


def slot_point(screen: dict, index: int) -> tuple[float, float]:
    """The centre of a container slot as the bridge reports it (left/top plus the slot offset plus 8)."""
    for slot in screen.get('slots', []):
        if int(slot.get('index', -1)) == index:
            return float(slot['x']), float(slot['y'])
    raise RuntimeError('no slot ' + str(index) + ' on ' + str(screen.get('class')))


ENCHANT_BUTTON: tuple[int, int, int, int] = (60, 14, 108, 19)


def container_button(screen: dict, index: int) -> tuple[float, float]:
    """The centre of a container screen's menu button, from the vanilla layout of that screen. The click goes through
    the screen's own mouseClicked, which sends the container button packet exactly as a player's click does."""
    name: str = str(screen.get('class', ''))
    if 'EnchantmentScreen' not in name or 'left' not in screen:
        raise Unsupported('window button on ' + name + ' (only the enchanting table layout is known)')
    x, y, width, height = ENCHANT_BUTTON
    return float(screen['left']) + x + width / 2, float(screen['top']) + y + height * index + height / 2


def wait_ticks_factory(adapter: DemoAdapter) -> Callable[[int], None]:
    def wait_ticks(count: int) -> None:
        target: int = int(adapter.raw()['ticks']) + count
        deadline: float = time.monotonic() + max(5.0, count / 10.0)
        while int(adapter.raw()['ticks']) < target:
            if time.monotonic() > deadline:
                raise TimeoutError('client ticks stalled waiting ' + str(count) + ' ticks')
            time.sleep(0.03)
    return wait_ticks


FLAT_SITE: str = 'flat'
SITE_REPLY: str = 'ADAPT_QA DEMO SITE '
SET_REPLY: str = 'ADAPT_QA DEMO SET '


def demo_reply(reply: str, marker: str) -> dict:
    if marker not in reply:
        raise RuntimeError('unexpected demo reply: ' + reply[:300])
    body: str = reply.split(marker, 1)[1]
    return json.loads(body[body.index('{'):])


def origin_of(info: dict) -> tuple[float, float, float]:
    origin: dict = info['origin']
    return float(origin['x']), float(origin['y']), float(origin['z'])


@dataclass
class Stage:
    """The reserved flat site on the lane server: sets are rebuilt per case by the fixture's demo commands."""
    rcon: StudioRcon
    actor: str
    origin: tuple[float, float, float] = (0.0, 0.0, 0.0)
    notes: list[str] = field(default_factory=list)

    def build(self) -> None:
        self.origin = origin_of(demo_reply(self.rcon.command('adaptqa demo site ' + FLAT_SITE), SITE_REPLY))

    def set(self, name: str) -> dict:
        info: dict = demo_reply(self.rcon.command(f'adaptqa demo set {name} {FLAT_SITE}'), SET_REPLY)
        self.origin = origin_of(info)
        self.rcon.command('adaptqa demo actor ' + self.actor)
        return info


def snapshot(rcon: StudioRcon, actor: str, label: str) -> dict:
    """The fixture's studio snapshot of the actor (learned levels, knowledge and the per-skill probes)."""
    reply: str = rcon.command('adaptqa demo snapshot ' + actor + ' ' + label)
    return json.loads(Path(reply.split('ADAPT_QA DEMO SNAPSHOT ', 1)[1].strip()).read_text(encoding='utf-8'))


PROOF_CHUNK: re.Pattern[str] = re.compile(r'ADAPT_QA PROOF (\S+) (\d+) (\d+) (.*)')
PROOF_ERROR: re.Pattern[str] = re.compile(r'ADAPT_QA ERROR proof \S+ (\S+): (.*)')
TOKENS: list[int] = [0]


def proof_reply(text: str, token: str) -> tuple[dict | None, str]:
    """The JSON a chunked `ADAPT_QA PROOF <token>` reply carries, or (None, error) once the fixture refused it."""
    parts: dict[int, str] = {}
    total: int = 0
    for line in text.splitlines():
        error: re.Match[str] | None = PROOF_ERROR.search(line)
        if error and error.group(1) == token:
            return None, error.group(2).strip()
        match: re.Match[str] | None = PROOF_CHUNK.search(line)
        if match and match.group(1) == token:
            parts[int(match.group(2))] = match.group(4).rstrip()
            total = int(match.group(3))
    if not total or len(parts) != total:
        return None, ''
    try:
        return json.loads(''.join(parts[index] for index in range(total))), ''
    except json.JSONDecodeError as failure:
        return None, 'unreadable reply: ' + str(failure)


def proof(rcon: StudioRcon, subcommand: str, actor: str, *arguments: str, timeout: float = 15.0) -> dict | None:
    """`/adaptqa proof <subcommand> <actor> ... <token>` from the console. The fixture replies on its own thread, so a
    reply that missed the RCON response is read from the server log (StudioRcon.server_log). None when the fixture has
    no console proof command (an older fixture jar)."""
    TOKENS[0] += 1
    token: str = f'ui{int(time.time())}x{TOKENS[0]}'
    log: Path | None = rcon.server_log
    offset: int = log.stat().st_size if log is not None and log.is_file() else 0
    reply: str = rcon.lenient(' '.join(('adaptqa proof', subcommand, actor, *arguments, token)))
    if 'operator player required' in reply or 'invalid fixture command' in reply:
        return None
    if 'ADAPT_QA ERROR' in reply and 'ADAPT_QA PROOF' not in reply:
        raise RuntimeError('adaptqa proof ' + subcommand + ': ' + reply.strip()[:300])
    value, error = proof_reply(reply, token)
    deadline: float = time.monotonic() + timeout
    while value is None and not error and log is not None and time.monotonic() < deadline:
        time.sleep(0.25)
        with log.open('rb') as handle:
            handle.seek(offset)
            value, error = proof_reply(handle.read().decode('utf-8', errors='replace'), token)
    if error:
        raise RuntimeError('adaptqa proof ' + subcommand + ': ' + error)
    if value is None:
        raise RuntimeError('adaptqa proof ' + subcommand + ' gave no reply within ' + format(timeout, 'g') + ' s')
    return value


def proof_probe(rcon: StudioRcon, actor: str) -> dict | None:
    return proof(rcon, 'probe', actor)


def ui_tree(adapter: DemoAdapter) -> dict:
    tree: object = adapter.op_ui({})['ui']
    return tree if isinstance(tree, dict) else {}


def widgets(tree: dict) -> list[dict]:
    return [widget for widget in tree.get('widgets', []) if isinstance(widget, dict)]


def find(tree: dict, identifier: str = '', prefix: str = '', pattern: str = '') -> dict | None:
    for widget in widgets(tree):
        name: str = str(widget.get('id', ''))
        if (identifier and name == identifier) or (prefix and name.startswith(prefix)) or (pattern and re.fullmatch(pattern, name)):
            return widget
    return None


def wait_tree(adapter: DemoAdapter, predicate: Callable[[dict], bool], label: str, timeout: float = 10.0) -> dict:
    deadline: float = time.monotonic() + timeout
    tree: dict = {}
    while time.monotonic() < deadline:
        tree = ui_tree(adapter)
        if predicate(tree):
            return tree
        time.sleep(0.15)
    raise AssertionError('UI did not show ' + label + '; screen ' + str(tree.get('screen')) + ', widgets '
                         + ', '.join(str(widget.get('id')) for widget in widgets(tree))[:900])


def press(adapter: DemoAdapter, widget: dict) -> None:
    x: float = float(widget['x']) + float(widget['w']) / 2
    y: float = float(widget['y']) + float(widget['h']) / 2
    adapter.command('cursor', x=x, y=y)
    time.sleep(0.15)
    adapter.command('mouse', action='click', button=0)
    time.sleep(0.4)


def look_at(adapter: DemoAdapter, target: tuple[float, float, float]) -> tuple[float, float]:
    position: dict = adapter.state()['position']
    dx: float = target[0] - position['x']
    dy: float = target[1] - (position['y'] + EYE_HEIGHT)
    dz: float = target[2] - position['z']
    yaw: float = math.degrees(math.atan2(-dx, dz))
    pitch: float = math.degrees(-math.atan2(dy, math.hypot(dx, dz)))
    adapter.command('look', yaw=yaw, pitch=pitch)
    return yaw, pitch
