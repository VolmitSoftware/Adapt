"""Effect assertions for footage takes: probes read before the recording starts and after it stops, then compared.

An assertion is a sheet or scenario object: {"probe": ..., "op": ..., "value": ..., "text": "<what it proves>"} with
probe `snapshot` (the gameplay fixture's snapshot of the actor; `path` is a list of keys), `fired` (the cooldown stamp
of the mutated adaptation `adaptation`), `client` (the bridge state; `path`), `ui` (the Adapt UI probe; `path`, or
`widget`/`widgetPrefix` for presence) or `command` (the RCON reply of `command`; op `match` with a regular expression).
"""
import json
import math
import re
from dataclasses import dataclass
from pathlib import Path
from typing import Protocol

SNAPSHOT_REPLY: str = 'ADAPT_QA DEMO SNAPSHOT '
FIRED_REPLY: re.Pattern[str] = re.compile(r'ADAPT_QA DEMO FIRED \S+ (\d+)')
PROBES: frozenset[str] = frozenset({'snapshot', 'fired', 'client', 'ui', 'command'})
OPS: frozenset[str] = frozenset({'delta>=', 'delta<=', 'delta>', 'delta<', 'after==', 'after>=', 'after<=', 'after!=', 'changed', 'exists', 'match'})
MISSING: object = object()


class Bridge(Protocol):
    def state(self) -> dict: ...

    def command(self, operation: str, **values: object) -> dict: ...


class Rcon(Protocol):
    def command(self, text: str) -> str: ...


@dataclass(frozen=True)
class Verdict:
    ok: bool
    lines: tuple[str, ...]


def default_op(probe: str) -> str:
    return 'exists' if probe == 'ui' else 'match' if probe == 'command' else ''


def problems(assertion: dict) -> list[str]:
    found: list[str] = []
    probe: str = str(assertion.get('probe'))
    op: str = str(assertion.get('op', default_op(probe)))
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
    if probe == 'command' and not isinstance(assertion.get('command'), str):
        found.append('command needs a command')
    if op.startswith(('delta', 'after')) and not isinstance(assertion.get('value'), (int, float, str, bool)):
        found.append(op + ' needs a value')
    return found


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
                targets.add(mark['entityId'])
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
        if probe == 'snapshot':
            if self.snapshot is None:
                reply: str = self.rcon.command('adaptqa demo snapshot ' + self.actor + ' ' + self.label)
                if SNAPSHOT_REPLY not in reply:
                    raise RuntimeError('Unexpected snapshot reply: ' + reply.strip())
                self.snapshot = json.loads(Path(reply.split(SNAPSHOT_REPLY, 1)[1].strip()).read_text(encoding='utf-8'))
            return walk(self.snapshot, list(assertion['path']))
        if probe == 'fired':
            match: re.Match[str] | None = FIRED_REPLY.search(self.rcon.command('adaptqa demo fired ' + self.actor + ' ' + str(assertion['adaptation'])))
            if match is None:
                raise RuntimeError('Unexpected fired reply for ' + str(assertion['adaptation']))
            return int(match.group(1))
        if 'moddedOutlines' in assertion and getattr(self.bridge, 'modded', False) is True:
            # clear-events starts the observation window after this baseline.
            if self.label == 'before' and assertion['moddedOutlines'].get('duringTake'):
                return 0
            if self.client is None:
                self.client = self.bridge.state()
            return outline_count(self.client, assertion['moddedOutlines'])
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
        command = str(assertion['command']).replace('{actor}', self.actor)
        if '{opponent}' in command and not self.opponent:
            raise ValueError('An opponent probe needs the second player')
        return self.rcon.command(command.replace('{opponent}', self.opponent))


def capture(assertions: tuple[dict, ...], rcon: Rcon, bridge: Bridge, actor: str, label: str, opponent: str = '') -> list[object]:
    probe: Probe = Probe(rcon, bridge, actor, label, opponent)
    return [probe.read(assertion) for assertion in assertions]


def number(value: object) -> float | None:
    if isinstance(value, bool):
        return float(value)
    if isinstance(value, (int, float)):
        return float(value)
    return None


def holds(assertion: dict, before: object, after: object) -> tuple[bool, str]:
    probe: str = str(assertion['probe'])
    op: str = str(assertion.get('op', default_op(probe)))
    expected: object = assertion.get('value')
    if 'moddedOutlines' in assertion and type(after) is int:
        minimum = assertion['moddedOutlines'].get('count', 1)
        return after >= minimum, f'{after} visible client outlines (minimum {minimum})'
    if op == 'exists':
        present: bool = after is True if probe == 'ui' and 'path' not in assertion else after is not MISSING
        return present, 'present' if present else 'absent'
    if op == 'match':
        found: bool = re.search(str(expected if expected is not None else assertion.get('pattern', '')), str(after)) is not None
        return found, 'matched' if found else 'no match in ' + str(after).strip()[:200]
    if op == 'changed':
        return before != after, str(before) + ' -> ' + str(after)
    if after is MISSING:
        return False, 'value missing after the take'
    if op.startswith('after'):
        left: float | None = number(after)
        right: float | None = number(expected)
        if left is None or right is None:
            same: bool = after == expected
            return (same if op == 'after==' else not same if op == 'after!=' else False), 'after ' + str(after)
        outcome: bool = {'after==': left == right, 'after>=': left >= right, 'after<=': left <= right, 'after!=': left != right}[op]
        return outcome, 'after ' + format(left, 'g')
    start: float | None = number(0 if before is MISSING else before)
    end: float | None = number(after)
    limit: float | None = number(expected)
    if start is None or end is None or limit is None:
        return False, 'not numeric: ' + str(before) + ' -> ' + str(after)
    delta: float = end - start
    outcome = {'delta>=': delta >= limit, 'delta<=': delta <= limit, 'delta>': delta > limit, 'delta<': delta < limit}[op]
    return outcome, 'delta ' + format(delta, 'g') + ' (' + format(start, 'g') + ' -> ' + format(end, 'g') + ')'


def judge(assertions: tuple[dict, ...], before: list[object], after: list[object]) -> Verdict:
    if not assertions:
        return Verdict(ok=False, lines=('no assertion: a take without one cannot pass',))
    lines: list[str] = []
    ok: bool = True
    for assertion, start, end in zip(assertions, before, after):
        passed, detail = holds(assertion, start, end)
        ok = ok and passed
        lines.append(('PASS ' if passed else 'FAIL ') + str(assertion['text']) + ': ' + detail)
    return Verdict(ok=ok, lines=tuple(lines))
