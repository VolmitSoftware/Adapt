"""Effect assertions for footage takes: probes read before the recording starts, at a mark or after it stops, then compared.

An assertion is a sheet or scenario object: {"probe": ..., "op": ..., "value": ..., "text": "<what it proves>"} with
probe `snapshot` (the gameplay fixture's snapshot of the actor; `path` is a list of keys), `fired` (how often the mutated
adaptation `adaptation` fired since `reset-probes`), `client` (the bridge state; `path`), `ui` (the Adapt UI probe; `path`,
or `widget`/`widgetPrefix` for presence) or `command` (the RCON reply of a read-only `command`).
`items` sums a named list of distinct item types in the actor's carried inventory or ender chest. `blocks` counts
matching blocks in a site-relative box. `entity` reads a numeric field, including potion duration or position.
For an `entity` or `health` delta, `tag` identifies one entity. Optional `since` names the earlier mark, for example after
a spear's impact. Both readings must name the same entity, including in the control.

Ops on the value a probe reads:
- `match` looks at the after reading only: the regex (command probes, or any probe with `pattern`) or value holds after
  the take. It cannot tell an effect from a state that already held, so outcome claims use `became`.
- `became`: does not hold before and holds after. `steady`: holds before and after.
- `changed`: before and after differ. `delta*`: numeric change. `after*`: the after value alone. `exists`: present after.

`at: "<mark name>"` reads the after value when that mark beat runs (`MarkReader`) instead of after the take.
`control: true` marks an assertion that must fail in the control take, which runs without the ability (`control_verdict`).
"""
import json
import math
import re
from dataclasses import dataclass
from pathlib import Path
from typing import Protocol

SNAPSHOT_REPLY: str = 'ADAPT_QA DEMO SNAPSHOT '
PROBES: frozenset[str] = frozenset({'snapshot', 'fired', 'client', 'ui', 'command', 'health', 'entity', 'items', 'blocks'})
# `execute at|as <entity>` runs the rest in a fork, and the server reports no failure from a fork over RCON.
FORKED_EXECUTE: re.Pattern[str] = re.compile(r'^execute\b.*\b(at|as|positioned as|facing entity|rotated as)\s+(\{actor\}|\{opponent\}|@)')
DELTA_OPS: frozenset[str] = frozenset({'delta>=', 'delta<=', 'delta>', 'delta<'})
AFTER_OPS: frozenset[str] = frozenset({'after==', 'after>=', 'after<=', 'after!='})
OPS: frozenset[str] = DELTA_OPS | AFTER_OPS | frozenset({'changed', 'exists', 'match', 'became', 'steady'})
OUTCOME_OPS: frozenset[str] = DELTA_OPS | frozenset({'changed', 'became'})
# Top-level commands that change the world whatever their arguments.
WRITER_VERBS: frozenset[str] = frozenset({'fill', 'clone', 'setblock', 'kill', 'tp', 'teleport', 'give', 'item', 'effect', 'summon',
                                          'enchant', 'damage', 'ride', 'spreadplayers', 'place', 'gamemode', 'weather', 'loot'})
# Subcommands that write, keyed by the top-level command.
WRITER_SUBCOMMANDS: dict[str, frozenset[str]] = {
    'tag': frozenset({'add', 'remove'}),
    'time': frozenset({'set', 'add'}),
    'data': frozenset({'merge', 'modify', 'remove'}),
    'xp': frozenset({'add', 'set'}),
    'experience': frozenset({'add', 'set'}),
    'scoreboard': frozenset({'set', 'add', 'remove', 'reset', 'operation', 'enable', 'modify'}),
}
MISSING: object = object()
UNREAD: object = object()


class Bridge(Protocol):
    def state(self) -> dict: ...

    def command(self, operation: str, **values: object) -> dict: ...


class Rcon(Protocol):
    def command(self, text: str) -> str: ...


@dataclass(frozen=True)
class Result:
    text: str
    ok: bool
    op: str
    before: object
    after: object
    detail: str
    at: str = ''
    control: bool = False

    @property
    def line(self) -> str:
        return ('PASS ' if self.ok else 'FAIL ') + self.text + ': ' + self.detail

    def record(self) -> dict:
        """The receipt form: the line plus the op and both readings, JSON-safe."""
        found: dict = {'line': self.line, 'ok': self.ok, 'op': self.op, 'before': plain(self.before), 'after': plain(self.after)}
        if self.at:
            found['at'] = self.at
        if self.control:
            found['control'] = True
        return found


@dataclass(frozen=True)
class Verdict:
    ok: bool
    lines: tuple[str, ...]
    results: tuple[Result, ...] = ()

    def records(self) -> list[dict]:
        return [result.record() for result in self.results]


def plain(value: object) -> object:
    if value is MISSING or value is UNREAD:
        return None
    if isinstance(value, str):
        return value.strip()[:200]
    try:
        json.dumps(value)
    except (TypeError, ValueError):
        return str(value)[:200]
    return value


def default_op(probe: str) -> str:
    return 'exists' if probe == 'ui' else 'match' if probe == 'command' else ''


def op_of(assertion: dict) -> str:
    return str(assertion.get('op', default_op(str(assertion.get('probe')))))


def widget_form(assertion: dict) -> bool:
    return assertion.get('probe') == 'ui' and 'path' not in assertion


def command_writes(command: str) -> str:
    """The world-changing verb a command runs, or '' for a read. Follows `execute ... run` and rejects `execute store`."""
    words: list[str] = command.strip().lstrip('/').split()
    while words and words[0].removeprefix('minecraft:') == 'execute':
        ends: int = words.index('run') if 'run' in words else len(words)
        if 'store' in words[:ends]:
            return 'execute store'
        words = words[ends + 1:]
    if not words:
        return ''
    verb: str = words[0].removeprefix('minecraft:')
    if verb in WRITER_VERBS:
        return verb
    if verb in WRITER_SUBCOMMANDS:
        written: set[str] = set(words[1:4]) & WRITER_SUBCOMMANDS[verb]
        return verb + ' ' + sorted(written)[0] if written else ''
    if verb == 'clear':
        return '' if len(words) >= 4 and words[3] == '0' else 'clear'
    if verb == 'attribute' and (('base' in words and 'set' in words) or ('modifier' in words and ({'add', 'remove'} & set(words)))):
        return 'attribute set'
    if verb == 'adapt' and len(words) > 1 and words[1] == 'set':
        return 'adapt set'
    if verb == 'adaptqa' and len(words) > 2 and words[1] == 'demo' and words[2] in ('learn', 'mutate', 'hit', 'walkin', 'reset-probes'):
        return 'adaptqa demo ' + words[2]
    return ''


HEALTH_TAG: re.Pattern[str] = re.compile(r'[a-zA-Z0-9_.+-]+')
ENTITY_REPLY: re.Pattern[str] = re.compile(r'ADAPT_QA DEMO ENTITY count=1 (\[.*\])', re.DOTALL)


MATERIAL: re.Pattern[str] = re.compile(r'minecraft:[a-z0-9_]+')
BLOCK_PREDICATE: re.Pattern[str] = re.compile(r'#?minecraft:[a-z0-9_]+(?:\[[a-z0-9_=,]+\])?')
BLOCK_REPLY: re.Pattern[str] = re.compile(r'ADAPT_QA DEMO COUNT_BLOCKS count=(\d+) volume=(\d+) predicate=(\S+)')
DELTA_PROBES: frozenset[str] = frozenset({'items', 'blocks', 'health', 'entity'})
ENTITY_PROBES: frozenset[str] = frozenset({'entity', 'health'})


def entity_path(path: object) -> bool:
    if not isinstance(path, list) or not path or not isinstance(path[0], str):
        return False
    if path[0] in ('pos', 'velocity'):
        return len(path) == 2 and type(path[1]) is int and path[1] in range(3)
    if path[0] == 'effects':
        return (len(path) == 3 and isinstance(path[1], str) and MATERIAL.fullmatch(path[1]) is not None
                and path[2] in ('duration', 'amplifier'))
    if path[0] == 'armor':
        return (len(path) == 3 and type(path[1]) is int and path[1] in range(4)
                and path[2] in ('count', 'damage'))
    if path[0] in ('mainhand', 'offhand'):
        return len(path) == 2 and path[1] in ('count', 'damage')
    return len(path) == 1 and path[0] in (
        'health', 'maxHealth', 'fire', 'shieldCooldown', 'absorption', 'armorValue',
        'lastRitesMillis', 'movementSpeed', 'mainhandCount', 'hourglassDeadline', 'blood', 'flowStacks', 'remainingAir',
        'timeDebt', 'comboStacks', 'food', 'saturation', 'apexStacks', 'frenzyBonus', 'stoneStacks', 'bloodTrails')


def entity_reading(rcon: Rcon, tag: str, path: list) -> dict:
    """Request only the measured field. A missing creature or field is never a numeric zero."""
    if not entity_path(path):
        raise ValueError('Expected a numeric entity field')
    if not HEALTH_TAG.fullmatch(tag):
        raise ValueError('Expected one entity tag')
    reply: str = rcon.command('adaptqa demo entity @e[tag=' + tag + '] ' + path[0])
    match: re.Match[str] | None = ENTITY_REPLY.search(reply)
    entities: list[dict] = json.loads(match[1]) if match else []
    if not isinstance(entities, list) or len(entities) != 1 or not isinstance(entities[0], dict):
        raise RuntimeError('Expected one tagged creature for ' + tag + ': ' + reply[:200])
    entity: dict = entities[0]
    value: object = walk(entity, path)
    if path[0] == 'effects' and isinstance(entity.get('effects'), dict) and path[1] not in entity['effects']:
        value = -1 if path[2] == 'amplifier' else 0
    if (not isinstance(entity.get('uuid'), str) or not entity['uuid']
            or type(value) not in (float, int) or not math.isfinite(value)):
        raise RuntimeError('Unreadable entity field ' + str(path) + ': ' + reply[:200])
    return {'uuid': entity['uuid'], 'health' if path == ['health'] else 'value': value}


def health_reading(rcon: Rcon, tag: str) -> dict:
    return entity_reading(rcon, tag, ['health'])


def block_reading(rcon: Rcon, actor: str, box: list[int], predicate: str) -> int:
    if not valid_box(box, predicate):
        raise ValueError('Expected a site-relative block box and predicate')
    command = 'adaptqa demo count-blocks ' + actor + ' ' + ' '.join(map(str, box)) + ' ' + predicate
    reply: str = rcon.command(command)
    found: re.Match[str] | None = BLOCK_REPLY.search(reply)
    volume: int = math.prod(abs(a - b) + 1 for a, b in zip(box[:3], box[3:]))
    if found is None or found[3] != predicate or int(found[2]) != volume or int(found[1]) > volume:
        raise RuntimeError('Unexpected block count: ' + reply[:200])
    return int(found[1])


def valid_box(box: object, predicate: object) -> bool:
    return (isinstance(box, list) and len(box) == 6 and all(type(x) is int and abs(x) <= 512 for x in box)
            and isinstance(predicate, str) and BLOCK_PREDICATE.fullmatch(predicate) is not None)


def item_list(items: object) -> bool:
    return (isinstance(items, list) and bool(items)
            and all(isinstance(name, str) and MATERIAL.fullmatch(name) for name in items)
            and len(set(items)) == len(items))


def item_reading(snapshot: dict, storage: str, items: list[str]) -> int:
    if storage not in ('carried', 'enderChest') or not item_list(items):
        raise ValueError('Expected a storage name and distinct vanilla item ids')
    counts = snapshot.get(storage)
    if not isinstance(counts, dict) or any(type(n) is not int or n < 0 for n in counts.values()):
        raise RuntimeError('Unreadable item totals for ' + storage)
    return sum(counts.get(item, 0) for item in items)


def problems(assertion: dict) -> list[str]:
    found: list[str] = []
    probe: str = str(assertion.get('probe'))
    op: str = op_of(assertion)
    if probe == 'items' and (assertion.get('storage', 'carried') not in ('carried', 'enderChest')
                             or not item_list(assertion.get('items'))):
        found.append('items needs distinct vanilla item ids and carried or enderChest storage')
    if probe == 'blocks' and not valid_box(assertion.get('box'), assertion.get('block')):
        found.append('blocks needs a box of six integers and a block predicate')
    if probe == 'entity' and not entity_path(assertion.get('path')):
        found.append('entity needs a numeric field path')
    if probe in ENTITY_PROBES:
        if not isinstance(assertion.get('tag'), str) or not HEALTH_TAG.fullmatch(assertion['tag']):
            found.append(probe + ' needs one entity tag')
    if probe in DELTA_PROBES:
        if op not in DELTA_OPS or type(assertion.get('value')) not in (float, int) or not math.isfinite(assertion['value']):
            found.append(probe + ' needs a numeric delta')
    if 'since' in assertion and (probe not in DELTA_PROBES or not isinstance(assertion['since'], str)
                                 or not assertion['since'].strip() or assertion['since'] == assertion.get('at')):
        found.append('since must name a distinct start mark for a numeric delta')
    if probe not in PROBES:
        found.append('unknown probe ' + probe)
    if op not in OPS:
        found.append('unknown op ' + op)
    if probe in ('snapshot', 'client') and not isinstance(assertion.get('path'), list):
        found.append(probe + ' needs a path list')
    if probe == 'ui' and not isinstance(assertion.get('path'), list) and not any(isinstance(assertion.get(key), str) for key in ('widget', 'widgetPrefix')):
        found.append('ui needs a path list, widget or widgetPrefix')
    if probe == 'fired' and not isinstance(assertion.get('adaptation'), str):
        found.append('fired needs an adaptation id')
    if probe == 'command':
        if not isinstance(assertion.get('command'), str):
            found.append('command needs a command')
        else:
            verb: str = command_writes(assertion['command'])
            if verb:
                found.append('command probe must be read-only, found ' + verb)
            if FORKED_EXECUTE.match(assertion['command']) and 'Test failed' in str(assertion.get('pattern', assertion.get('value', ''))):
                found.append('a failed test inside a forked execute replies with nothing, never "Test failed": '
                             'use "unless entity" and "Test passed"')
    if op.startswith(('delta', 'after')) and not isinstance(assertion.get('value'), (int, float, str, bool)):
        found.append(op + ' needs a value')
    if op in ('became', 'steady') and not widget_form(assertion) and not isinstance(assertion.get('value', assertion.get('pattern')), (int, float, str, bool)):
        found.append(op + ' needs a value or pattern')
    if 'at' in assertion and (not isinstance(assertion['at'], str) or not assertion['at'].strip()):
        found.append('at needs a mark name')
    if 'impactCauses' in assertion:
        causes = assertion['impactCauses']
        if (probe != 'command' or assertion.get('command') != 'adaptqa demo impact'
                or assertion.get('control') is not True or op != 'became'
                or not isinstance(causes, list) or not causes
                or not all(v in ('ENTITY_ATTACK', 'PROJECTILE') for v in causes)):
            found.append('impactCauses needs a controlled impact check and the expected attack types')
    if 'control' in assertion and not isinstance(assertion['control'], bool):
        found.append('control must be true or false')
    return found


def outcome(assertion: dict) -> bool:
    """An assertion that proves a change in the world, not that a handler ran or an internal counter moved."""
    if assertion.get('probe') == 'fired' or op_of(assertion) not in OUTCOME_OPS:
        return False
    path: object = assertion.get('path')
    return not (assertion.get('probe') == 'snapshot' and isinstance(path, list) and path[:1] == ['stats'])


def walk(document: object, path: list[object]) -> object:
    current: object = document
    for key in path:
        if isinstance(current, dict) and isinstance(key, str) and key in current:
            current = current[key]
        elif isinstance(current, list) and isinstance(key, int) and -len(current) <= key < len(current):
            current = current[key]
        else:
            return MISSING
    return current


def widget_present(tree: dict, assertion: dict) -> bool:
    for widget in tree.get('widgets', []) if isinstance(tree, dict) else []:
        identifier: str = str(widget.get('id', ''))
        if identifier == assertion.get('widget') or ('widgetPrefix' in assertion and identifier.startswith(str(assertion['widgetPrefix']))):
            return True
    return False


def outline_count(state: dict, rule: dict) -> int:
    """Count distinct client marks, live by default or observed during a recorded action."""
    marks = state.get('marks', {})
    if not marks.get('available') or marks.get('error'):
        raise RuntimeError('Client marks unavailable: ' + str(marks.get('error', 'missing probe')))
    anchor = state['player']
    position = [math.floor(anchor[key]) + delta for key, delta in zip('xyz', rule['offset'])] if 'offset' in rule else None
    channel = rule['channel']
    targets = set()
    observed = rule.get('duringTake', False)
    if observed and not marks.get('armed'):
        raise RuntimeError('The mark recorder was not armed for this take')
    colors = set()
    for mark in marks['seen' if observed else 'drawing']:
        bounds = mark.get('bounds', [])
        if (mark['channel'].replace('/signature/', '/') != channel
                or mark.get('throughWalls') != rule.get('throughWalls', True) or mark.get('alpha', 0) <= 0
                or mark.get('durationTicks', 0) < rule.get('minTicks', 0)):
            continue
        if rule.get('entity'):
            if mark.get('entityId', -1) >= 0:
                if rule.get('colors') and mark.get('color') not in rule['colors']:
                    continue
                targets.add(mark['entityId'])
                colors.add(mark.get('color'))
            continue
        if 'lineKey' in rule or 'linePrefix' in rule:
            key = mark.get('key', '')
            matches = key == rule['lineKey'] if 'lineKey' in rule else key and key.startswith(rule['linePrefix'])
            if (mark['kind'] == 'LINE' and matches and len(bounds) == 6
                    and math.dist(bounds[:3], bounds[3:]) >= rule.get('minLength', 0)):
                targets.add(tuple(bounds))
                colors.add(mark.get("color"))
            continue
        if mark['kind'] not in ('BOX', 'GHOST') or len(bounds) != 6:
            continue
        if position and any(abs(coord - actual) > 0.1 for coord, actual in zip(position, bounds)):
            continue
        targets.add(tuple(bounds))
        colors.add(mark.get('color'))
    if not colors.issuperset(rule.get('colors', [])):
        return 0
    return len(targets)


FIRED_COUNT: re.Pattern[str] = re.compile(r'ADAPT_QA DEMO FIRED_COUNT (\S+) count=(\d+) last=(\d+|none)')


def fired_count(reply: str, adaptation: str) -> int:
    """The count from the fixture's `ADAPT_QA DEMO FIRED_COUNT <id> count=<n> last=<tick|none>` reply (ProbeFormat.java)."""
    found: re.Match[str] | None = FIRED_COUNT.search(reply)
    if found is None:
        raise RuntimeError('Unexpected fired-count reply for ' + adaptation + ': ' + reply.strip()[:200])
    return int(found.group(2))


class Probe:
    """Reads every probe the assertions name once per phase, so one snapshot serves several assertions."""

    def __init__(self, rcon: Rcon, bridge: Bridge, actor: str, label: str, opponent: str = '') -> None:
        self.rcon: Rcon = rcon
        self.bridge: Bridge = bridge
        self.actor: str = actor
        self.opponent: str = opponent
        self.label: str = label
        self.snapshot: dict | None = None
        self.client: dict | None = None
        self.ui: dict | None = None

    def read(self, assertion: dict) -> object:
        probe: str = str(assertion['probe'])
        if probe == 'health':
            return health_reading(self.rcon, assertion['tag'])
        if probe == 'entity':
            return entity_reading(self.rcon, assertion['tag'], assertion['path'])
        if probe == 'blocks':
            return block_reading(self.rcon, self.actor, assertion['box'], assertion['block'])
        if probe in ('snapshot', 'items'):
            if self.snapshot is None:
                reply: str = self.rcon.command('adaptqa demo snapshot ' + self.actor + ' ' + self.label)
                if SNAPSHOT_REPLY not in reply:
                    raise RuntimeError('Unexpected snapshot reply: ' + reply.strip())
                self.snapshot = json.loads(Path(reply.split(SNAPSHOT_REPLY, 1)[1].strip()).read_text(encoding='utf-8'))
            if probe == 'items':
                return item_reading(self.snapshot, assertion.get('storage', 'carried'), assertion['items'])
            return walk(self.snapshot, list(assertion['path']))
        if probe == 'fired':
            adaptation: str = str(assertion['adaptation'])
            return fired_count(self.rcon.command('adaptqa demo fired-count ' + self.actor + ' ' + adaptation), adaptation)
        if 'moddedOutlines' in assertion and getattr(self.bridge, 'modded', False) is True:
            rule: dict = assertion['moddedOutlines']
            if self.label == 'before' and rule.get('duringTake'):
                # The seen log is armed after this point. Check what is already drawn for a change claim.
                if not outcome(assertion) and op_of(assertion) != 'steady':
                    return 0
                rule = dict(rule, duringTake=False)
            if self.client is None:
                self.client = self.bridge.state()
            return outline_count(self.client, rule)
        if probe == 'client':
            if self.client is None:
                self.client = self.bridge.state()
            return walk(self.client, list(assertion['path']))
        if probe == 'ui':
            if self.ui is None:
                tree: object = self.bridge.command('ui').get('ui')
                self.ui = tree if isinstance(tree, dict) else {}
            if 'path' in assertion:
                return walk(self.ui, list(assertion['path']))
            return widget_present(self.ui, assertion)
        command: str = str(assertion['command'])
        verb: str = command_writes(command)
        if verb:
            raise ValueError('A command probe must be read-only, found ' + verb + ' in ' + command)
        command = command.replace('{actor}', self.actor)
        if '{opponent}' in command and not self.opponent:
            raise ValueError('An opponent probe needs the second player')
        resolved = command.replace('{opponent}', self.opponent)
        reply = self.rcon.command(resolved)
        if resolved.startswith('attribute ') and ' get' in resolved:
            require_attribute_reply(resolved, reply)
        return reply


def require_attribute_reply(command: str, reply: str) -> None:
    """An absent modifier is a legitimate control reading. Missing entities and empty replies are not."""
    if re.fullmatch(r'attribute \S+ \S+ get(?: \S+)?', command):
        if re.fullmatch(r'The value of attribute .+ for entity .+ is .+', reply.strip()):
            try:
                if math.isfinite(float(reply.rsplit(' is ', 1)[-1])):
                    return
            except ValueError:
                pass
        raise RuntimeError('Unreadable attribute value: ' + reply[:200])
    modifier = re.fullmatch(r'attribute \S+ \S+ modifier value get (\S+)(?: \S+)?', command)
    if modifier:
        key = re.escape(modifier[1])
        if re.fullmatch(r'Attribute .+ for entity .+ has no modifier ' + key, reply.strip()):
            return
        if re.fullmatch(r'The value of modifier ' + key + r' on attribute .+ for entity .+ is .+', reply.strip()):
            try:
                if math.isfinite(float(reply.rsplit(' is ', 1)[-1])):
                    return
            except ValueError:
                pass
        raise RuntimeError('Unreadable attribute modifier: ' + reply[:200])


def capture(assertions: tuple[dict, ...], rcon: Rcon, bridge: Bridge, actor: str, label: str, opponent: str = '') -> list[object]:
    """Reads every assertion. After the take, an assertion with `at` stays UNREAD: its after value comes from MarkReader."""
    probe: Probe = Probe(rcon, bridge, actor, label, opponent)
    deferred = 'since' if label == 'before' else 'at' if label == 'after' else None
    return [UNREAD if deferred in assertion else probe.read(assertion) for assertion in assertions]


class MarkReader:
    """Reads the assertions tagged `at: <mark>` when that mark beat runs. `values` lines up with the checks, UNREAD elsewhere."""

    def __init__(self, checks: tuple[dict, ...], rcon: Rcon, bridge: Bridge, actor: str, opponent: str = '') -> None:
        self.checks: tuple[dict, ...] = checks
        self.rcon: Rcon = rcon
        self.bridge: Bridge = bridge
        self.actor: str = actor
        self.opponent: str = opponent
        self.values: list[object] = [UNREAD] * len(checks)
        self.baselines: list[object] = [UNREAD] * len(checks)

    def read(self, mark_name: str) -> None:
        if not any(mark_name in (check.get('at'), check.get('since')) for check in self.checks):
            return
        probe: Probe = Probe(self.rcon, self.bridge, self.actor, 'mark-' + re.sub(r'[^A-Za-z0-9_-]', '_', mark_name)[:59], self.opponent)
        for index, check in enumerate(self.checks):
            if check.get('since') == mark_name:
                if self.baselines[index] is not UNREAD:
                    raise ValueError('Duplicate baseline mark ' + mark_name)
                self.baselines[index] = probe.read(check)
            if check.get('at') == mark_name:
                if 'since' in check and self.baselines[index] is UNREAD:
                    raise ValueError('Missing earlier mark ' + check['since'])
                self.values[index] = probe.read(check)


def combine(after: list[object], marked: list[object]) -> list[object]:
    """The after readings with every mark reading in place of its UNREAD slot."""
    return [mark if mark is not UNREAD else end for end, mark in zip(after, marked)]


def number(value: object) -> float | None:
    if isinstance(value, bool):
        return float(value)
    if isinstance(value, (int, float)):
        return float(value)
    return None


def condition(assertion: dict, reading: object) -> bool:
    """Whether the reading satisfies the assertion's regex or value, the test that `match`, `became` and `steady` share."""
    if reading is MISSING or reading is UNREAD:
        return False
    if widget_form(assertion):
        return reading is True
    # A string value is a regex against anything but a number or flag; a list reading such as client marks is searched as text.
    typed: bool = isinstance(reading, (int, float, bool)) and assertion.get('probe') != 'command'
    pattern: object = assertion.get('pattern', None if typed else assertion.get('value'))
    if isinstance(pattern, str):
        return re.search(pattern, str(reading)) is not None
    expected: object = assertion.get('value')
    left: float | None = number(reading)
    right: float | None = number(expected)
    return left == right if left is not None and right is not None else reading == expected


def shown(value: object) -> str:
    if value is MISSING:
        return 'missing'
    if value is UNREAD:
        return 'unread'
    if isinstance(value, str):
        return value.strip()[:200] or "''"
    return format(value, 'g') if isinstance(value, float) else str(value)


def same_entity(assertion: dict, before: object, after: object) -> bool:
    key: str = 'health' if assertion['probe'] == 'health' or assertion.get('path') == ['health'] else 'value'
    return (isinstance(before, dict) and isinstance(after, dict) and bool(before.get('uuid'))
            and before['uuid'] == after.get('uuid') and key in before and key in after
            and all(type(v) in (int, float) and math.isfinite(v) for v in (before[key], after[key])))


def holds(assertion: dict, before: object, after: object) -> tuple[bool, str]:
    probe: str = str(assertion['probe'])
    op: str = op_of(assertion)
    expected: object = assertion.get('value')
    if after is UNREAD:
        return False, 'mark ' + str(assertion.get('at', '')) + ' was never read'
    if probe in ENTITY_PROBES:
        if not same_entity(assertion, before, after):
            return False, probe + ' needs two readings from the same entity'
        key: str = 'health' if probe == 'health' or assertion.get('path') == ['health'] else 'value'
        before, after = before[key], after[key]
    if probe in ('items', 'blocks') and (type(before) is not int or type(after) is not int):
        return False, probe + ' needs two counts'
    if 'moddedOutlines' in assertion and type(after) is int:
        minimum: int = assertion['moddedOutlines'].get('count', 1)
        if op in ('became', 'steady'):
            if type(before) is not int:
                return False, 'client outline comparison needs two counts'
            passed = after >= minimum and (before < minimum if op == 'became' else before >= minimum)
            return passed, f'{before} -> {after} visible client outlines (minimum {minimum})'
        if op == 'match':
            return after >= minimum, f'{after} visible client outlines (minimum {minimum})'
    if op == 'exists':
        present: bool = after is True if widget_form(assertion) else after is not MISSING
        return present, 'present' if present else 'absent'
    if op == 'match':
        found: bool = condition(assertion, after)
        return found, 'matched' if found else 'no match in ' + shown(after)
    if op in ('became', 'steady'):
        first: bool = condition(assertion, before)
        last: bool = condition(assertion, after)
        passed: bool = last and (not first if op == 'became' else first)
        return passed, ('held' if first else 'did not hold') + ' before, ' + ('held' if last else 'did not hold') + ' after (' + shown(before) + ' -> ' + shown(after) + ')'
    if op == 'changed':
        return before != after, shown(before) + ' -> ' + shown(after)
    if after is MISSING:
        return False, 'value missing after the take'
    if op.startswith('after'):
        left: float | None = number(after)
        right: float | None = number(expected)
        if left is None or right is None:
            same: bool = after == expected
            return (same if op == 'after==' else not same if op == 'after!=' else False), 'after ' + str(after)
        result: bool = {'after==': left == right, 'after>=': left >= right, 'after<=': left <= right, 'after!=': left != right}[op]
        return result, 'after ' + format(left, 'g')
    start: float | None = number(0 if before is MISSING else before)
    end: float | None = number(after)
    limit: float | None = number(expected)
    if start is None or end is None or limit is None:
        return False, 'not numeric: ' + str(before) + ' -> ' + str(after)
    delta: float = end - start
    result = {'delta>=': delta >= limit, 'delta<=': delta <= limit, 'delta>': delta > limit, 'delta<': delta < limit}[op]
    return result, 'delta ' + format(delta, 'g') + ' (' + format(start, 'g') + ' -> ' + format(end, 'g') + ')'


def result_of(assertion: dict, before: object, after: object, ok: bool, detail: str) -> Result:
    return Result(text=str(assertion['text']), ok=ok, op=op_of(assertion), before=before, after=after, detail=detail,
                  at=str(assertion.get('at', '')), control=assertion.get('control') is True)


def impact_observed(check: dict, start: object, end: object) -> bool:
    """A missed control swing, stale target, or later burn tick is not evidence of an ordinary hit."""
    if 'impactCauses' not in check:
        return True
    if (not isinstance(start, str) or not isinstance(end, str)
            or start.strip() != 'ADAPT_QA DEMO IMPACT hits=0 cause=NONE percent=0 original=0.0 modified=0.0 final=0.0'):
        return False
    event = re.fullmatch(r'ADAPT_QA DEMO IMPACT hits=([1-9][0-9]*) cause=([A-Z_]+) percent=[0-9]+ '
                         r'original=(\S+) modified=(\S+) final=(\S+)', end.strip())
    if event is None or event[2] not in check['impactCauses']:
        return False
    try:
        return all(math.isfinite(float(v)) and float(v) > 0 for v in event.groups()[2:])
    except ValueError:
        return False


def judge(assertions: tuple[dict, ...], before: list[object], after: list[object]) -> Verdict:
    """`after` holds the mark readings already (see `combine`); an assertion whose mark never ran fails."""
    if not assertions:
        return Verdict(ok=False, lines=('no assertion: a take without one cannot pass',))
    results: list[Result] = []
    for assertion, start, end in zip(assertions, before, after, strict=True):
        passed, detail = holds(assertion, start, end)
        if not impact_observed(assertion, start, end):
            passed, detail = False, 'no qualifying impact on a fresh target: ' + shown(end)
        results.append(result_of(assertion, start, end, passed, detail))
    return Verdict(ok=all(result.ok for result in results), lines=tuple(result.line for result in results), results=tuple(results))


def control_verdict(checks: tuple[dict, ...], before: list[object], after: list[object]) -> Verdict:
    """Judges the control take, run without the ability: it passes only when every `control: true` assertion fails there."""
    flagged: list[int] = [index for index, check in enumerate(checks) if check.get('control') is True]
    if not flagged:
        return Verdict(ok=False, lines=('no control assertion: a control take needs at least one',))
    if len(before) != len(checks) or len(after) != len(checks):
        raise ValueError('control readings do not line up with the checks')
    results: list[Result] = []
    for index in flagged:
        check: dict = checks[index]
        if after[index] is UNREAD:
            results.append(result_of(check, before[index], after[index], False, 'mark ' + str(check.get('at', '')) + ' was never read in the control take'))
            continue
        if check['probe'] in ('items', 'blocks') and (type(before[index]) is not int or type(after[index]) is not int):
            results.append(result_of(check, before[index], after[index], False, 'control needs both counts'))
            continue
        if check['probe'] in ENTITY_PROBES and not same_entity(check, before[index], after[index]):
            results.append(result_of(check, before[index], after[index], False, 'control needs ' + check['probe'] + ' from the same entity'))
            continue
        if not impact_observed(check, before[index], after[index]):
            results.append(result_of(check, before[index], after[index], False,
                                     'control needs a real impact on a fresh target: ' + shown(after[index])))
            continue
        if 'impactCauses' in check and ' percent=100 ' not in str(after[index]):
            results.append(result_of(check, before[index], after[index], False,
                                     'control impact was also modified: ' + shown(after[index])))
            continue
        held, detail = holds(check, before[index], after[index])
        results.append(result_of(check, before[index], after[index], not held,
                                 ('held without the ability: ' if held else 'absent without the ability: ') + detail))
    return Verdict(ok=all(result.ok for result in results), lines=tuple(result.line for result in results), results=tuple(results))
