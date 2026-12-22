"""Site rules of the scenario lint, L22 to L25 (scenarios GUIDE section 2; command model of CONTRACT-STAGE 10.9).

L22  fills, placements and clones in `pre`, `grants` and the prelude stay inside the site box and do not dig into the
     terrain outside the pads.
L23  the entry resolves to a site, and its `site`, `view`, `time`, `weather` and `shot` fit that site; time and weather
     come from the fields, never from commands.
L24  assertion selectors carry a tag or a short distance and never reach the backdrop animals.
L25  no absolute coordinates: every coordinate is `~` or `^` from an entity.

Positions are origin-relative (the set's viewpoint), cells anchor-relative (viewpoint `at` plus the origin offset).
"""
from __future__ import annotations

import functools
import math
import re
from collections.abc import Iterator
from dataclasses import dataclass, field

import sites

Finding = tuple[str, str, str]
Triple = tuple[float, float, float]

COORDINATE: re.Pattern[str] = re.compile(r'^([~^])(-?\d*\.?\d*)$|^(-?\d+\.?\d*)$')
TIME_COMMAND: re.Pattern[str] = re.compile(r'\btime (set|add)\b')
WEATHER_COMMAND: re.Pattern[str] = re.compile(r'(^|\s|run\s)weather (clear|rain|thunder)\b')
SELECTOR: re.Pattern[str] = re.compile(r'@[en](\[[^\]]*\])?')
BACKDROP_TAG: str = 'adapt_backdrop'
SELECTOR_REACH: float = 16.0
SOFT_FILTERS: frozenset[str] = frozenset({'air', 'water', 'lava', 'fire', 'short_grass', 'snow'})
TERRAIN_DEPTH: int = 4
SCAN_CELLS: int = 50_000
VOID_Y: float = -64.0
ACTOR: str = '{actor}'
OPPONENT: str = '{opponent}'
OPPONENT_OFFSET: Triple = (0.0, 0.0, 3.0)
EXECUTE_ONE: frozenset[str] = frozenset({'anchored', 'align', 'in', 'on', 'summon'})
TELEPORTS: frozenset[str] = frozenset({'tp', 'teleport'})
PLACERS: frozenset[str] = frozenset({'fill', 'setblock', 'clone'})


@functools.cache
def catalog() -> sites.Catalog:
    return sites.load()


def tokens(text: str) -> list[str]:
    """Words of a command, keeping selector brackets, NBT braces and quoted strings whole."""
    found: list[str] = []
    current: str = ''
    depth: int = 0
    quote: str = ''
    for char in text.strip().lstrip('/'):
        if quote:
            current += char
            if char == quote:
                quote = ''
            continue
        if char in '"\'':
            quote = char
        elif char in '[{(':
            depth += 1
        elif char in ']})':
            depth = max(0, depth - 1)
        if char.isspace() and depth == 0:
            if current:
                found.append(current)
            current = ''
            continue
        current += char
    if current:
        found.append(current)
    return found


def is_coordinate(token: str) -> bool:
    return COORDINATE.match(token) is not None


def relative(token: str) -> bool:
    return token[:1] in ('~', '^')


def offset(token: str) -> float:
    number: str = token[1:] if relative(token) else token
    return float(number) if number not in ('', '-', '.') else 0.0


@dataclass
class Place:
    """Where a command runs: `entity` when an entity gave the position, `point` when it is known origin-relative."""
    entity: bool = False
    point: Triple | None = None
    yaw: float = 0.0
    pitch: float = 0.0


@dataclass
class Tracker:
    """The tracked positions of the actor and the opponent (origin-relative, None once unknown)."""
    actor: Triple | None
    yaw: float
    pitch: float
    opponent: Triple | None = None
    lost: set[str] = field(default_factory=set)

    def of(self, target: str, executor: str | None) -> tuple[Triple | None, float, float] | None:
        name: str = executor if target == '@s' and executor else target
        if name == ACTOR:
            return self.actor, self.yaw, self.pitch
        if name == OPPONENT:
            return self.opponent, 180.0, 0.0
        return None


def local(place: Place, left: float, up: float, forward: float) -> Triple:
    """`^left ^up ^forward` from the place's rotation (vanilla local coordinates)."""
    yaw: float = math.radians(place.yaw)
    pitch: float = math.radians(place.pitch)
    fx, fy, fz = -math.sin(yaw) * math.cos(pitch), -math.sin(pitch), math.cos(yaw) * math.cos(pitch)
    ux, uy, uz = -math.sin(yaw) * -math.sin(pitch), math.cos(pitch), math.cos(yaw) * -math.sin(pitch)
    lx, ly, lz = uy * fz - uz * fy, uz * fx - ux * fz, ux * fy - uy * fx
    assert place.point is not None
    x, y, z = place.point
    return (x + lx * left + ux * up + fx * forward, y + ly * left + uy * up + fy * forward, z + lz * left + uz * up + fz * forward)


def resolve(place: Place, triple: list[str]) -> Triple | None:
    """A coordinate triple, origin-relative, when the place is known and the triple relative."""
    if place.point is None or not all(relative(token) for token in triple):
        return None
    if all(token.startswith('^') for token in triple):
        return local(place, offset(triple[0]), offset(triple[1]), offset(triple[2]))
    if any(token.startswith('^') for token in triple):
        return None
    x, y, z = place.point
    return x + offset(triple[0]), y + offset(triple[1]), z + offset(triple[2])


@dataclass(frozen=True)
class Command:
    field: str
    index: int
    text: str


def command_model(entry: dict) -> Iterator[Command]:
    for name in ('pre', 'grants'):
        for index, text in enumerate(entry.get(name) or []):
            if isinstance(text, str):
                yield Command(name, index, text)
    for name in ('prelude', 'beats'):
        for index, beat in enumerate(entry.get(name) or []):
            if isinstance(beat, dict) and beat.get('verb') == 'command' and isinstance(beat.get('text'), str):
                yield Command(name, index, beat['text'])
    for index, check in enumerate(entry.get('assert') or []):
        if isinstance(check, dict) and isinstance(check.get('command'), str):
            yield Command('assert', index, check['command'])


@dataclass
class Parsed:
    verb: str
    args: list[str]
    place: Place
    executor: str | None
    triples: list[list[str]]
    pairs: list[list[str]]


def condition_width(words: list[str], at: int) -> int:
    """Words an `if`/`unless` condition takes after its keyword, and the coordinate triples it holds."""
    kind: str = words[at] if at < len(words) else ''
    return {'block': 5, 'blocks': 11, 'entity': 2, 'predicate': 2, 'biome': 5, 'loaded': 4, 'dimension': 2,
            'function': 2, 'score': 6 if at + 3 < len(words) and words[at + 3] == 'matches' else 6}.get(kind, 2)


def parse(text: str, tracker: Tracker) -> Parsed:
    """Splits the execute prefix off a command and works out where it runs."""
    words: list[str] = tokens(text)
    place: Place = Place()
    executor: str | None = None
    triples: list[list[str]] = []
    index: int = 0
    if words and words[0] == 'execute':
        index = 1
        while index < len(words) and words[index] != 'run':
            word: str = words[index]
            if word == 'as' and index + 1 < len(words):
                executor = words[index + 1] if words[index + 1] != '@s' else executor
                index += 2
            elif word == 'at' and index + 1 < len(words):
                place = at(words[index + 1], executor, tracker)
                index += 2
            elif word == 'positioned' and index + 1 < len(words) and words[index + 1] == 'as':
                found: Place = at(words[index + 2] if index + 2 < len(words) else '', executor, tracker)
                place = Place(found.entity, found.point, place.yaw, place.pitch)
                index += 3
            elif word == 'positioned' and index + 2 < len(words) and words[index + 1] == 'over':
                place = Place(place.entity, None, place.yaw, place.pitch)
                index += 3
            elif word == 'positioned' and index + 3 < len(words):
                triple: list[str] = words[index + 1:index + 4]
                triples.append(triple)
                place = Place(place.entity and all(relative(token) for token in triple), resolve(place, triple), place.yaw, place.pitch)
                index += 4
            elif word == 'rotated' and index + 1 < len(words) and words[index + 1] == 'as':
                found = at(words[index + 2] if index + 2 < len(words) else '', executor, tracker)
                place = Place(place.entity, place.point, found.yaw, found.pitch)
                index += 3
            elif word == 'rotated' and index + 2 < len(words):
                place = Place(place.entity, place.point, offset(words[index + 1]), offset(words[index + 2]))
                index += 3
            elif word == 'facing':
                index += 4 if index + 1 < len(words) and words[index + 1] == 'entity' else 4
            elif word in ('if', 'unless') and index + 1 < len(words):
                width: int = condition_width(words, index + 1)
                if words[index + 1] == 'block':
                    triples.append(words[index + 2:index + 5])
                elif words[index + 1] == 'blocks':
                    triples += [words[index + 2:index + 5], words[index + 5:index + 8], words[index + 8:index + 11]]
                index += 1 + width
            elif word in EXECUTE_ONE:
                index += 2
            else:
                index += 1
        index += 1
    rest: list[str] = words[index:]
    verb: str = rest[0].removeprefix('minecraft:') if rest else ''
    args: list[str] = rest[1:]
    own, pairs = coordinates(verb, args)
    return Parsed(verb, args, place, executor, triples + own, pairs)


def at(target: str, executor: str | None, tracker: Tracker) -> Place:
    known: tuple[Triple | None, float, float] | None = tracker.of(target, executor)
    if known is None:
        return Place(entity=target.startswith('@') or target in (ACTOR, OPPONENT))
    point, yaw, pitch = known
    return Place(True, point, yaw, pitch)


def first_triple(args: list[str], start: int) -> list[list[str]]:
    for index in range(start, len(args) - 2):
        if all(is_coordinate(token) for token in args[index:index + 3]):
            return [args[index:index + 3]]
    return []


def coordinates(verb: str, args: list[str]) -> tuple[list[list[str]], list[list[str]]]:
    """Coordinate triples and pairs of one command's arguments (CONTRACT-STAGE 10.9 table)."""
    if verb == 'fill':
        return [args[0:3], args[3:6]], []
    if verb == 'setblock':
        return [args[0:3]], []
    if verb == 'clone':
        return [args[0:3], args[3:6], args[6:9]], []
    if verb in TELEPORTS:
        if args and is_coordinate(args[0]):
            return [args[0:3]], []
        return ([args[1:4]] if len(args) >= 4 and is_coordinate(args[1]) else []), []
    if verb == 'summon':
        return ([args[1:4]] if len(args) >= 4 and is_coordinate(args[1]) else []), []
    if verb == 'particle':
        return first_triple(args, 1), []
    if verb == 'playsound':
        return ([args[3:6]] if len(args) >= 6 else []), []
    if verb == 'spreadplayers':
        return [], [args[0:2]]
    if verb == 'forceload' and args[:1] in (['add'], ['remove']):
        return [], [pair for pair in (args[1:3], args[3:5]) if len(pair) == 2 and all(is_coordinate(token) for token in pair)]
    if verb in ('data', 'item', 'loot'):
        found: list[list[str]] = []
        for index, word in enumerate(args):
            if word in ('block', 'insert', 'mine') and index + 3 < len(args) + 1 and all(is_coordinate(token) for token in args[index + 1:index + 4]):
                found.append(args[index + 1:index + 4])
        return found, []
    return [], []


def void(triple: list[str]) -> bool:
    """`tp <target> ~ -200 ~`: a drop below the world floor removes the target wherever the site is."""
    return len(triple) == 3 and relative(triple[0]) and relative(triple[2]) and not relative(triple[1]) \
        and is_coordinate(triple[1]) and offset(triple[1]) < VOID_Y


def ran_at_entity(parsed: Parsed) -> bool:
    return parsed.place.entity


def problems(entry: dict, population: str, *, skill: str, sheet_world: str | None, entry_key: str | None,
             start: tuple[float, ...]) -> list[Finding]:
    """(rule, message, severity) for every site problem of one raw entry."""
    found: list[Finding] = []
    known: sites.Catalog = catalog()
    site_id, resolution = sites.problems(entry, skill, known, sheet_world)
    found += [('L23', text, 'error') for text in resolution]
    found += field_problems(entry, population, known, site_id)
    found += selector_problems(entry)
    tracker: Tracker = Tracker((float(start[0]), float(start[1]), float(start[2])), float(start[3]), float(start[4]))
    tracker.opponent = (tracker.actor[0] + OPPONENT_OFFSET[0], tracker.actor[1] + OPPONENT_OFFSET[1], tracker.actor[2] + OPPONENT_OFFSET[2])
    site: sites.Site | None = known.sites.get(site_id) if site_id else None
    viewpoint: sites.Viewpoint | None = None
    if site is not None:
        try:
            viewpoint = viewpoint_of(entry, site, known, entry_key)
        except ValueError:
            viewpoint = None
    for command in command_model(entry):
        parsed: Parsed = parse(command.text, tracker)
        found += coordinate_problems(command, parsed)
        if site is not None and viewpoint is not None and command.field in ('pre', 'grants', 'prelude') and parsed.verb in PLACERS:
            found += box_problems(command, parsed, site, viewpoint)
        follow(parsed, tracker)
    return found


def viewpoint_of(entry: dict, site: sites.Site, known: sites.Catalog, entry_key: str | None) -> sites.Viewpoint:
    view: object = entry.get('view')
    if isinstance(view, str):
        return site.viewpoint(view)
    set_name: str = str(entry.get('set') or '')
    return site.assignment(set_name, entry_key, set_name in known.open_sets)[0]


def field_problems(entry: dict, population: str, known: sites.Catalog, site_id: str | None) -> list[Finding]:
    """L23 for the site fields and for time and weather set by commands."""
    found: list[Finding] = []
    for command in command_model(entry):
        if command.field == 'assert':
            continue
        if TIME_COMMAND.search(command.text):
            found.append(('L23', f'{command.field} {command.index} sets the time by command; use the "time" field', 'error'))
        if WEATHER_COMMAND.search(command.text):
            found.append(('L23', f'{command.field} {command.index} sets the weather by command; use the "weather" field', 'error'))
    shot: object = entry.get('shot')
    if population == 'ui' and shot not in (None, 'pov'):
        found.append(('L23', 'a ui entry records first person only; shot must be pov', 'error'))
    if site_id is None:
        return found
    night: dict | None = known.sites[site_id].night
    if entry.get('time') == 'night' and night is not None and not night.get('lights'):
        found.append(('L23', f'time night on {site_id}, which has no lights; prefer a lit site', 'review'))
    return found


def selector_problems(entry: dict) -> list[Finding]:
    """L24: assertion selectors must not reach the backdrop animals."""
    found: list[Finding] = []
    for index, check in enumerate(entry.get('assert') or []):
        if not isinstance(check, dict):
            continue
        for value in check.values():
            if not isinstance(value, str):
                continue
            for match in SELECTOR.finditer(value):
                if not bounded(match.group(1) or ''):
                    found.append(('L24', f'assertion {index} selector {match.group(0)} could match backdrop animals', 'error'))
    if re.search(r'tag=' + BACKDROP_TAG + r'\b', str(entry)):
        found.append(('L24', f'the entry names the {BACKDROP_TAG} tag', 'error'))
    return found


def bounded(arguments: str) -> bool:
    for part in arguments.strip('[]').split(','):
        key, _, value = part.strip().partition('=')
        if key == 'tag' and value and not value.startswith('!') and value != BACKDROP_TAG:
            return True
        if key == 'distance' and '..' in value:
            top: str = value.split('..', 1)[1]
            if top and float(top) <= SELECTOR_REACH:
                return True
        if key == 'type' and value and not value.startswith('!') and value.removeprefix('minecraft:').upper() not in sites.BACKDROP_TYPES:
            return True
    return False


def coordinate_problems(command: Command, parsed: Parsed) -> list[Finding]:
    """L25: coordinates are `~`/`^` from an entity."""
    if command.field == 'assert' and parsed.verb not in ('execute', 'data', 'fill', 'setblock', 'clone', 'tp', 'teleport'):
        if not parsed.triples:
            return []
    label: str = f'{command.field} {command.index} {parsed.verb or "execute"}'
    numbers: list[list[str]] = [group for group in parsed.triples + parsed.pairs if group]
    if parsed.verb in TELEPORTS:
        numbers = [group for group in numbers if not void(group)]
    if any(not relative(token) for group in numbers for token in group if is_coordinate(token)):
        return [('L25', f'{label} uses absolute coordinates', 'error')]
    if numbers and not ran_at_entity(parsed):
        return [('L25', f'{label} is relative to the console', 'error')]
    if parsed.verb == 'summon' and len(parsed.args) < 4 and not ran_at_entity(parsed):
        return [('L25', f'{label} summons at the console', 'error')]
    return []


def follow(parsed: Parsed, tracker: Tracker) -> None:
    """Moves the tracked actor or opponent after a teleport."""
    if parsed.verb not in TELEPORTS or not parsed.args:
        return
    target: str = parsed.args[0] if not is_coordinate(parsed.args[0]) else '@s'
    name: str = parsed.executor if target == '@s' and parsed.executor else target
    if name not in (ACTOR, OPPONENT):
        return
    triple: list[str] = parsed.args[1:4] if target != '@s' or not is_coordinate(parsed.args[0]) else parsed.args[0:3]
    point: Triple | None = resolve(parsed.place, triple) if len(triple) == 3 and all(is_coordinate(token) for token in triple) else None
    if name == ACTOR:
        tracker.actor = point
        if point is not None and len(parsed.args) >= 6 and parsed.args[4:6] and all(is_coordinate(token) for token in parsed.args[4:6]):
            tracker.yaw = offset(parsed.args[4]) + (tracker.yaw if relative(parsed.args[4]) else 0.0)
            tracker.pitch = offset(parsed.args[5]) + (tracker.pitch if relative(parsed.args[5]) else 0.0)
    else:
        tracker.opponent = point


def cuboid(parsed: Parsed) -> tuple[int, int, int, int, int, int] | None:
    """The destination cells of a fill, setblock or clone, origin-relative and floored, when they are known."""
    if parsed.verb == 'setblock':
        corners: list[Triple | None] = [resolve(parsed.place, parsed.args[0:3])]
    elif parsed.verb == 'fill':
        corners = [resolve(parsed.place, parsed.args[0:3]), resolve(parsed.place, parsed.args[3:6])]
    else:
        source: list[Triple | None] = [resolve(parsed.place, parsed.args[0:3]), resolve(parsed.place, parsed.args[3:6])]
        low: Triple | None = resolve(parsed.place, parsed.args[6:9])
        if any(point is None for point in source) or low is None:
            return None
        a, b = source[0], source[1]
        assert a is not None and b is not None
        size: Triple = (abs(math.floor(b[0]) - math.floor(a[0])), abs(math.floor(b[1]) - math.floor(a[1])), abs(math.floor(b[2]) - math.floor(a[2])))
        corners = [low, (low[0] + size[0], low[1] + size[1], low[2] + size[2])]
    if any(point is None for point in corners):
        return None
    cells: list[tuple[int, int, int]] = [(math.floor(p[0]), math.floor(p[1]), math.floor(p[2])) for p in corners if p is not None]
    xs, ys, zs = [c[0] for c in cells], [c[1] for c in cells], [c[2] for c in cells]
    return min(xs), min(ys), min(zs), max(xs), max(ys), max(zs)


def soft(parsed: Parsed) -> bool:
    """`fill ... keep` or `fill ... replace <air|water|lava|fire|short_grass|snow>` only fills the open cells."""
    if parsed.verb != 'fill':
        return False
    tail: list[str] = parsed.args[7:]
    if tail[:1] == ['keep']:
        return True
    return tail[:1] == ['replace'] and len(tail) > 1 and tail[1].removeprefix('minecraft:').split('[', 1)[0] in SOFT_FILTERS


def box_problems(command: Command, parsed: Parsed, site: sites.Site, viewpoint: sites.Viewpoint) -> list[Finding]:
    """L22: the destination stays in the site box and does not rewrite the ground outside the pads."""
    cells: tuple[int, int, int, int, int, int] | None = cuboid(parsed)
    if cells is None:
        return []
    ax, ay, az = viewpoint.at
    x1, y1, z1, x2, y2, z2 = cells[0] + ax, cells[1] + ay, cells[2] + az, cells[3] + ax, cells[4] + ay, cells[5] + az
    bx1, by1, bz1, bx2, by2, bz2 = site.box
    label: str = f'{command.field} {command.index} {parsed.verb}'
    for x, y, z in ((x1, y1, z1), (x2, y2, z2)):
        if not (bx1 <= x <= bx2 and by1 <= y <= by2 and bz1 <= z <= bz2):
            return [('L22', f'{label} reaches ({x},{y},{z}) outside site {site.id} box', 'error')]
    if soft(parsed) or y1 >= ay:
        return []
    if (x2 - x1 + 1) * (z2 - z1 + 1) > SCAN_CELLS:
        return [('L22', f'{label} rewrites terrain at ({x1},{y1},{z1}) outside the pads', 'error')]
    for x in range(x1, x2 + 1):
        for z in range(z1, z2 + 1):
            pad: sites.Pad | None = next((pad for pad in site.pads if pad.holds(x, z)), None)
            floor: int = pad.y - TERRAIN_DEPTH if pad is not None else ay
            if y1 < floor:
                return [('L22', f'{label} rewrites terrain at ({x},{y1},{z}) outside the pads', 'error')]
    return []
