"""Static realism lint for demo scenario entries (CONTRACT.md section 4).

Works on the raw entry dict, so it needs no parsed Entry. Tick figures are estimates from the beat list: turns
last the bridge's mean Fitts plan (`ticks` is a minimum), `approach` walks at vanilla walking speed and lookAt angles come from
the set's actor start pose. After a free movement key the actor position is unknown and lookAt angles are not judged.
"""
import argparse
import functools
import json
import math
import re
import sys
import time
from dataclasses import asdict, dataclass, field
from pathlib import Path

import beats as beat_runner
import choreography
import hidden_capture
import realism
import record_phase
import site_lint
import sites

DEMO: Path = Path(__file__).resolve().parent
SETS: Path = DEMO.parent / 'gameplay' / 'fixture' / 'java' / 'art' / 'arcane' / 'adapt' / 'gameplay' / 'demo' / 'sets'
POPULATIONS: tuple[str, ...] = ('base', 'ability', 'upgrade', 'ui', 'isolated', 'ceremony', 'mastery')
# Scenarios name players only through {actor} and {opponent}; the recorder fixes who those are (CONTRACT section 9).
PLAYER_LITERALS: tuple[str, ...] = ('AQAOpponent', 'Magic_Psycho', 'Psycho_Magic')
RULES: tuple[str, ...] = tuple('L' + str(number) for number in range(1, 26))

EYE: float = 1.62
DEFAULT_POSE: tuple[float, float, float, float, float] = (0.5, 0.0, 0.5, 180.0, 0.0)
WALK_PER_TICK: float = 4.317 / 20
SPRINT_PER_TICK: float = 5.612 / 20
MOVE_KEYS: frozenset[str] = frozenset({'forward', 'back', 'left', 'right'})

MIN_VIEW_MOVES: int = 2
STEEP_PITCH: float = 35.0
PITCH_RELIEF: float = 15.0
LEADING_WAIT: int = 10
PRELUDE_WAIT: int = 30
LONG_WAIT: int = 50
AFTER_TRIGGER: int = 70
# Live takes run longer than the beat list says: every bridge or console op costs about 1.5 ticks (fitted on the pilot
# receipts). The camera stops capturing on the planned tick: a seeded 13 to 22 ticks after settled, or the closing
# settle after the last beat without one, never before the last beat ends.
OP_LATENCY: float = 1.5
LEAD_IN: float = sum(hidden_capture.LEAD_IN_TICKS) / 2
SETTLED_TAIL: float = sum(hidden_capture.TAIL_AFTER_SETTLED) / 2
IDLE_SHARE: float = 0.55
PAIR_REPEATS: int = 2
FORWARD_HOLD: int = 20
# A run-up that ends in a turn (the vault, the jump onto a ledge) reads as one move, so it may hold forward longer.
FORWARD_HOLD_INTO_TURN: int = 30
FIRST_INPUT: int = 15
UI_POINT_TICKS: int = 4
# The old 3 s run at 18 ticks a click, counted in clicks now that cursor travel varies.
UI_CLICK_RUN: int = 3
# CursorMotion averages 7 to 13 ticks between inventory slots 64 to 180 GUI units apart.
# This is the expected filmed duration. Keep the larger timeout in beats.window_budget.
UI_REACH_TICKS: int = 11
UI_CLICK_TICKS: int = UI_REACH_TICKS + beat_runner.WINDOW_CLICK_TICKS + 3
UI_HOVER_TICKS: int = UI_REACH_TICKS + 12
GLANCE_HOLD: int = 8
APPROACH_STOP: float = 1.5
APPROACH_REACH: float = beat_runner.APPROACH_REACH
# A melee swing on a walk-in needs the mob in reach first; an entity aim offset this high is above its head.
MOB_AIM_OFFSET: float = 0.6
UNKNOWN_TURN: float = 30.0
VIEW_EPSILON: float = 0.5
# A lookAt this far below the eye and this close is steep wherever free movement left the actor.
STEEP_DROP: float = 1.5
STEEP_REACH: float = 2.0

# After the result the actor only looks: no walk and no second action (L19).
AFTER_RESULT_VERBS: frozenset[str] = frozenset({'look', 'lookAt', 'glance', 'watch', 'track', 'idle', 'wait', 'waitFor', 'waitUi', 'mark', 'point'})
WAITS: frozenset[str] = frozenset({'wait', 'idle'})
NOT_INPUT: frozenset[str] = frozenset({'wait', 'idle', 'waitFor', 'waitUi', 'command', 'mark', 'hit', 'chatVisibility'})
WORLD_COMMANDS: frozenset[str] = frozenset({'tp', 'teleport', 'summon', 'fill', 'setblock', 'clone', 'give', 'item', 'effect', 'kill'})
QA_WORLD_VERBS: frozenset[str] = frozenset({'learn', 'mutate', 'hit'})
ASSERT_WRITERS: frozenset[str] = frozenset({'fill', 'clone', 'setblock', 'kill', 'tp', 'teleport', 'give', 'item', 'effect', 'summon', 'tag'})
RIG_VERBS: frozenset[str] = frozenset({'luck', 'config', 'tick', 'preference', 'bite', 'barter', 'brew-stamp'})
OUTCOME_OPS: frozenset[str] = frozenset({'became', 'changed', 'delta>=', 'delta<=', 'delta>', 'delta<'})
TARGET_SUBJECTS: re.Pattern[str] = re.compile(r'(actor|opponent|tag:\S+)')
UI_SLOT_ACTIONS: frozenset[str] = frozenset({'click', 'drop', 'hover'})
UI_RUN_BREAKERS: frozenset[str] = frozenset({'shift', 'recipe'})
UI_RUN_GAPS: frozenset[str] = frozenset({'wait', 'idle', 'waitUi', 'mark'})


@dataclass(frozen=True)
class Problem:
    rule: str
    message: str
    severity: str = 'error'


@dataclass(frozen=True)
class CorpusEntry:
    population: str
    skill: str
    id: str
    entry: dict
    source: str
    key: str
    sheet_world: str | None


@dataclass
class Aim:
    yaw: float
    pitch: float
    known: bool
    steep: bool = False


@dataclass
class Beat:
    index: int
    verb: str
    start: int
    end: int
    actor: bool
    view_moves: int = 0
    active: list[tuple[int, int]] = field(default_factory=list)


@dataclass
class Timeline:
    beats: list[Beat]
    total: int
    marks: dict[str, int]
    aims: list[Aim]
    problems: list[Problem]


def wrap(angle: float) -> float:
    return (angle + 180.0) % 360.0 - 180.0


def turn_angle(start: Aim, end: Aim) -> float:
    return math.hypot(wrap(end.yaw - start.yaw), end.pitch - start.pitch)


def auto_turn_ticks(angle: float) -> int:
    return beat_runner.planned_turn_ticks(angle)


def look_angles(eye: tuple[float, float, float], target: tuple[float, float, float]) -> tuple[float, float]:
    dx: float = target[0] - eye[0]
    dy: float = target[1] - eye[1]
    dz: float = target[2] - eye[2]
    return math.degrees(math.atan2(-dx, dz)), math.degrees(-math.atan2(dy, math.hypot(dx, dz)))


def int_field(beat: dict, name: str, default: int) -> int:
    value: object = beat.get(name, default)
    return int(value) if isinstance(value, (int, float)) and not isinstance(value, bool) else default


def point(value: object) -> tuple[float, float, float] | None:
    if isinstance(value, list) and len(value) == 3 and all(isinstance(v, (int, float)) and not isinstance(v, bool) for v in value):
        return float(value[0]), float(value[1]), float(value[2])
    return None


def reason(entry: dict, name: str) -> bool:
    value: object = entry.get(name)
    return isinstance(value, str) and value.strip() != ''


def command_words(text: str) -> list[str]:
    """Words of the command that actually runs, past any `execute ... run` prefix, with the verb's namespace dropped."""
    stripped: str = text.strip().lstrip('/')
    if stripped.startswith('execute ') and ' run ' in stripped:
        stripped = stripped.rsplit(' run ', 1)[1]
    words: list[str] = stripped.split()
    if words:
        words[0] = words[0].removeprefix('minecraft:')
    return words


def world_changing(text: str) -> bool:
    words: list[str] = command_words(text)
    if not words:
        return False
    if words[0] in WORLD_COMMANDS:
        return True
    if words[0] == 'adapt' and len(words) > 1 and words[1] == 'set':
        return True
    return words[0] == 'adaptqa' and len(words) > 2 and words[1] == 'demo' and words[2] in QA_WORLD_VERBS


def rig_verb(text: str) -> str | None:
    words: list[str] = command_words(text)
    if len(words) > 2 and words[0] == 'adaptqa' and words[1] == 'demo' and words[2] in RIG_VERBS:
        return words[2]
    return None


def split_args(text: str) -> list[str]:
    args: list[str] = []
    depth: int = 0
    current: str = ''
    for char in text:
        if char in '([{':
            depth += 1
        elif char in ')]}':
            if depth == 0:
                args.append(current.strip())
                return args
            depth -= 1
        if char == ',' and depth == 0:
            args.append(current.strip())
            current = ''
            continue
        current += char
    args.append(current.strip())
    return args


def pose_numbers(text: str) -> tuple[float, ...] | None:
    try:
        return tuple(float(part.strip().rstrip('fdFD')) for part in text.split(','))
    except ValueError:
        return None


@functools.cache
def set_poses() -> dict[str, tuple[float, ...]]:
    """Actor start pose per demo set name, read from the fixture's set sources."""
    sources: list[str] = [path.read_text(encoding='utf-8') for path in sorted(SETS.glob('*.java'))] if SETS.is_dir() else []
    constants: dict[str, tuple[float, ...]] = {}
    for source in sources:
        for match in re.finditer(r'(\w+)\s*=\s*new DemoSet\.Pose\(([^)]*)\)', source):
            parsed: tuple[float, ...] | None = pose_numbers(match.group(2))
            if parsed and len(parsed) == 5:
                constants[match.group(1)] = parsed

    def resolve(text: str) -> tuple[float, ...] | None:
        literal: re.Match[str] | None = re.match(r'new DemoSet\.Pose\(([^)]*)\)', text)
        return pose_numbers(literal.group(1)) if literal else constants.get(text.strip())

    poses: dict[str, tuple[float, ...]] = {}
    for source in sources:
        for match in re.finditer(r'new SimpleSet\(', source):
            args: list[str] = split_args(source[match.end():])
            if len(args) >= 2 and args[0].startswith('"'):
                pose: tuple[float, ...] | None = resolve(args[1])
                if pose and len(pose) == 5:
                    poses[args[0].strip('"')] = pose
        for match in re.finditer(r'class \w+ implements DemoSet\b', source):
            body: str = source[match.end():match.end() + 6000]
            name: re.Match[str] | None = re.search(r'name\(\)\s*\{\s*return "([^"]+)"', body)
            start: re.Match[str] | None = re.search(r'actorStart\(\)\s*\{\s*return ([^;]+);', body)
            if name and start:
                pose = resolve(start.group(1))
                if pose and len(pose) == 5:
                    poses.setdefault(name.group(1), pose)
    return poses


def start_pose(entry: dict) -> tuple[float, ...]:
    """The actor start, origin-relative: the entry's `start`, else the set's builder pose."""
    start: object = entry.get('start')
    if isinstance(start, list) and len(start) == 5:
        return tuple(float(value) for value in start)
    return set_poses().get(str(entry.get('set', '')), DEFAULT_POSE)


class Walker:
    """Steps through prelude and beats, tracking estimated time, aim and actor position."""

    def __init__(self, entry: dict) -> None:
        pose: tuple[float, ...] = start_pose(entry)
        self.position: tuple[float, float, float] = (pose[0], pose[1], pose[2])
        self.position_known: bool = True
        self.aim: Aim = Aim(pose[3], pose[4], True)
        self.aims: list[Aim] = [self.aim]
        self.problems: list[Problem] = []

    def eye(self) -> tuple[float, float, float]:
        return self.position[0], self.position[1] + EYE, self.position[2]

    def aim_at(self, target: tuple[float, float, float]) -> Aim:
        eye: tuple[float, float, float] = self.eye()
        yaw, pitch = look_angles(eye, target)
        steep: bool = target[1] - eye[1] <= -STEEP_DROP and math.hypot(target[0] - eye[0], target[2] - eye[2]) <= STEEP_REACH
        return Aim(yaw, pitch, self.position_known and self.aim.known, steep)

    def beat_aim(self, beat: dict, key: str) -> Aim | None:
        target: tuple[float, float, float] | None = point(beat.get(key))
        if target is not None:
            return self.aim_at(target)
        if isinstance(beat.get('yaw'), (int, float)) and isinstance(beat.get('pitch'), (int, float)):
            return Aim(float(beat['yaw']), float(beat['pitch']), True)
        return None

    def lose_aim(self) -> None:
        """A pursuit turns the view to wherever its target is."""
        self.aim = Aim(self.aim.yaw, self.aim.pitch, False)
        self.aims.append(self.aim)

    def move_to(self, aim: Aim) -> float:
        angle: float = turn_angle(self.aim, aim) if self.aim.known and aim.known else UNKNOWN_TURN
        self.aim = aim
        self.aims.append(aim)
        return angle

    def turn(self, phase: str, index: int, beat: dict, aim: Aim) -> tuple[int, int]:
        """Applies a look or lookAt; returns (ticks, view moves)."""
        known: bool = self.aim.known and aim.known
        angle: float = self.move_to(aim)
        instant: bool = beat.get('style') == 'instant' or ('ticks' in beat and int_field(beat, 'ticks', 0) <= 0)
        if phase == 'prelude':
            return 0, 0
        if instant:
            self.problems.append(Problem('L1', f'beat {index} {beat["verb"]} turns instantly inside beats'))
            return 0, 1
        # The bridge plans the turn's speed itself and caps its peak; `ticks` only makes it longer.
        ticks: int = max(int_field(beat, 'ticks', 0), auto_turn_ticks(angle))
        return ticks, 1 if not known or angle > VIEW_EPSILON else 0

    def approach(self, beat: dict) -> int:
        goal: tuple[float, float, float] | None = point(beat.get('to'))
        if goal is None:
            if 'target' not in beat:
                return 0
            # A moving target: the walk length is unknown, so budget a typical walk-in distance and lose the position.
            ticks: int = auto_turn_ticks(UNKNOWN_TURN) + math.ceil(beat_runner.UNKNOWN_APPROACH_BLOCKS / 2 / WALK_PER_TICK)
            self.position_known = False
            self.lose_aim()
            return ticks
        stop: float = float(beat.get('stop', APPROACH_STOP))
        dx: float = goal[0] - self.position[0]
        dz: float = goal[2] - self.position[2]
        distance: float = math.hypot(dx, dz)
        walk: float = max(0.0, distance - stop)
        heading: Aim = Aim(math.degrees(math.atan2(-dx, dz)) if distance > 0 else self.aim.yaw, 0.0, self.aim.known)
        ticks: int = auto_turn_ticks(self.move_to(heading))
        ticks += math.ceil(walk / (SPRINT_PER_TICK if beat.get('sprint') else WALK_PER_TICK))
        if distance > 0:
            share: float = walk / distance
            self.position = (self.position[0] + dx * share, goal[1], self.position[2] + dz * share)
        if beat.get('carry') is True or beat.get('face') is False:
            return ticks
        face: tuple[float, float, float] | None = point(beat.get('face')) or goal
        ticks += auto_turn_ticks(self.move_to(self.aim_at(face)))
        return ticks


def held_keys(beat: dict) -> list[str]:
    if beat.get('verb') == 'tap':
        return [str(beat.get('key'))]
    if beat.get('verb') in ('keys', 'press'):
        return [str(key) for key in beat.get('hold', [])]
    return []


def walk(entry: dict) -> Timeline:
    walker: Walker = Walker(entry)
    for index, beat in enumerate(entry.get('prelude', [])):
        if not isinstance(beat, dict) or beat.get('actor') == 'opponent':
            continue
        if beat.get('verb') == 'look':
            aim: Aim | None = walker.beat_aim(beat, '')
            if aim:
                walker.turn('prelude', index, beat, aim)
        elif beat.get('verb') == 'lookAt':
            target: tuple[float, float, float] | None = point(beat.get('offset'))
            if target:
                walker.turn('prelude', index, beat, walker.aim_at(target))
    beats: list[Beat] = []
    marks: dict[str, int] = {}
    tick: int = 0
    pointer: tuple[str, int] | None = None
    for index, raw in enumerate(entry.get('beats', [])):
        if not isinstance(raw, dict):
            continue
        verb: str = str(raw.get('verb', ''))
        actor: bool = raw.get('actor') != 'opponent'
        if verb not in WAITS and verb not in ('mark', 'window') or not actor:
            pointer = None
        beat: Beat = Beat(index, verb, tick, tick, actor)
        duration: int = 0
        if verb in ('look', 'lookAt') and actor:
            aim = walker.beat_aim(raw, 'offset' if verb == 'lookAt' else '')
            if aim:
                duration, beat.view_moves = walker.turn('beats', index, raw, aim)
                beat.active.append((tick, tick + duration))
        elif verb in ('look', 'lookAt'):
            duration = int_field(raw, 'ticks', 0)
        elif verb == 'glance':
            previous: Aim = walker.aim
            aim = walker.beat_aim(raw, 'at')
            angle: float = walker.move_to(aim) if aim else UNKNOWN_TURN
            walker.move_to(previous)
            if raw.get('style') == 'instant':
                walker.problems.append(Problem('L1', f'beat {index} glance turns instantly inside beats'))
            turn_ticks: int = auto_turn_ticks(angle)
            duration = 2 * turn_ticks + int_field(raw, 'hold', GLANCE_HOLD)
            beat.active += [(tick, tick + turn_ticks), (tick + duration - turn_ticks, tick + duration)]
            beat.view_moves = 2
        elif verb == 'watch':
            duration = int_field(raw, 'ticks', 0)
            aim = walker.beat_aim(raw, 'at')
            if aim:
                known: bool = walker.aim.known and aim.known
                angle = walker.move_to(aim)
                # beats.watch: one bridge-planned turn, then the hold.
                duration += auto_turn_ticks(angle)
                # The hold after the turn drifts, which reads as a person looking, not as idling.
                beat.active.append((tick, tick + duration))
                beat.view_moves = 1 if not known or angle > VIEW_EPSILON else 0
            else:
                walker.lose_aim()
                beat.active.append((tick, tick + duration))
                beat.view_moves = 1
        elif verb == 'track':
            pursuit: int = int_field(raw, 'ticks', 0)
            # `wait: false` runs the pursuit under the beats that follow, so it adds no time of its own.
            duration = 0 if raw.get('wait') is False else pursuit
            walker.lose_aim()
            beat.active.append((tick, tick + pursuit))
            beat.view_moves = 1 if pursuit > 0 else 0
        elif verb == 'approach':
            duration = walker.approach(raw)
            beat.active.append((tick, tick + duration))
            beat.view_moves = 1
        elif verb == 'spar':
            # beats.spar: a pursuit turn onto the mob, then one swing per cooldown; the `trigger` swing sets the mark.
            swings: int = max(1, int_field(raw, 'swings', 1))
            reach: int = auto_turn_ticks(UNKNOWN_TURN)
            pace: float = sum(beat_runner.spar_gap(raw)) / 2
            duration = reach + math.ceil(pace * (swings - 1)) + 1
            trigger_swing: int = int_field(raw, 'trigger', swings)
            if 1 <= trigger_swing <= swings:
                marks.setdefault(beat_runner.TRIGGER_MARK, tick + reach + math.ceil(pace * (trigger_swing - 1)))
            walker.position_known = False
            walker.lose_aim()
            beat.active.append((tick, tick + duration))
            beat.view_moves = 1
        elif verb in ('keys', 'press', 'tap'):
            hold: list[str] = held_keys(raw)
            lease: int = int_field(raw, 'ticks', 2)
            duration = 0 if verb == 'press' else lease
            beat.end = tick + lease
            if hold:
                beat.active.append((tick, tick + lease))
            else:
                beat.verb = 'wait'
            if actor and MOVE_KEYS & set(hold):
                walker.position_known = False
        elif verb in WAITS:
            duration = int_field(raw, 'ticks', 0)
        elif verb == 'waitFor':
            duration = min(int_field(raw, 'timeout', 100), 20)
        elif verb == 'waitUi':
            duration = 5
        elif verb == 'click':
            duration = 2
            beat.active.append((tick, tick + duration))
        elif verb == 'window':
            action: str = str(raw.get('action', ''))
            if action == 'hover':
                duration = UI_HOVER_TICKS
            elif action == 'recipe':
                duration = 20
            elif action in choreography.WINDOW_SLOT_ACTIONS or action == 'button':
                duration = UI_CLICK_TICKS + max(0, int_field(raw, 'pause', 1) - 1)
            else:
                # List and close are single bridge commands and never move the pointer.
                duration = 1
            control: str = 'index' if action == 'button' else 'slot'
            destination = (control, int_field(raw, control, -1)) if control in raw and actor else None
            if destination is not None and pointer == destination:
                # Moving from a hover to a click on the same slot is a short re-aim.
                duration -= UI_REACH_TICKS - beat_runner.CURSOR_TICKS[0]
            if action != 'list':
                pointer = destination
            beat.active.append((tick, tick + duration))
        elif verb == 'point':
            duration = int_field(raw, 'ticks', 8)
            beat.active.append((tick, tick + duration))
        elif verb in ('hold', 'drag'):
            duration = int_field(raw, 'ticks', 10)
            beat.active.append((tick, tick + duration))
        elif verb in ('slot', 'mouse', 'screenKey', 'keybind', 'chat', 'anvilName', 'scroll'):
            duration = 1
            beat.active.append((tick, tick + duration))
        elif verb == 'mark':
            marks.setdefault(str(raw.get('name', 'marker')), tick)
        tick += duration
        beat.end = max(beat.end, tick)
        beats.append(beat)
    return Timeline(beats, tick, marks, walker.aims, walker.problems)


def subject_problems(entry: dict) -> list[Problem]:
    if 'povSubject' in entry:
        if choreography.shot_of(entry) != 'both':
            return [Problem('L10', 'povSubject requires both camera views')]
        errors = choreography.pov_subject_problems(entry['povSubject'], entry.get('opponent') is True)
        if errors:
            return [Problem('L10', reason) for reason in errors]
    subject: object = entry.get('subject')
    if subject is None:
        return [Problem('L10', 'no subject: set {"point": [x,y,z]} or {"target": "tag:<tag>" / "actor" / "opponent"}')]
    if isinstance(subject, dict) and point(subject.get('point')) is not None and len(subject) == 1:
        return []
    if isinstance(subject, dict) and isinstance(subject.get('target'), str) and TARGET_SUBJECTS.fullmatch(subject['target']) and len(subject) == 1:
        return []
    return [Problem('L10', 'subject is malformed: ' + json.dumps(subject)[:80])]


def outcome(assertion: dict) -> bool:
    if str(assertion.get('op', '')) not in OUTCOME_OPS or assertion.get('probe') == 'fired':
        return False
    path: object = assertion.get('path')
    return not (assertion.get('probe') == 'snapshot' and isinstance(path, list) and path[:1] == ['stats'])


def assertion_problems(entry: dict, population: str) -> list[Problem]:
    found: list[Problem] = []
    assertions: list[dict] = [item for item in entry.get('assert', []) if isinstance(item, dict)]
    if not any(outcome(item) for item in assertions):
        found.append(Problem('L11', 'no outcome assertion with became, changed or a delta op (fired and stats counters do not count)'))
    if population in ('ability', 'upgrade'):
        control: object = entry.get('control')
        if not isinstance(control, dict):
            found.append(Problem('L11', 'no control: set {"expect": "absent"} or {"skip": "<reason>"}'))
        elif control.get('expect') == 'absent' and len(control) == 1:
            if not any(item.get('control') is True for item in assertions):
                found.append(Problem('L11', 'control expects absent but no assertion is flagged "control": true'))
        elif not (isinstance(control.get('skip'), str) and control['skip'].strip() and len(control) == 1):
            found.append(Problem('L11', 'control is malformed: ' + json.dumps(control)[:80]))
    return found


def read_only_problems(entry: dict) -> list[Problem]:
    found: list[Problem] = []
    for index, assertion in enumerate(entry.get('assert', [])):
        if isinstance(assertion, dict) and assertion.get('probe') == 'command':
            words: list[str] = command_words(str(assertion.get('command', '')))
            if words and words[0] in ASSERT_WRITERS:
                found.append(Problem('L13', f'assertion {index} command writes ({words[0]}); use a fixture probe'))
    rigs: set[str] = {verb for text in list(entry.get('pre', [])) + list(entry.get('grants', [])) if (verb := rig_verb(str(text)))}
    if rigs and not reason(entry, 'rig'):
        found.append(Problem('L13', 'rigged with ' + ', '.join(sorted(rigs)) + ' but no "rig" reason'))
    text: str = json.dumps(entry)
    for name in PLAYER_LITERALS:
        if name in text:
            found.append(Problem('L13', f'names the player {name} literally; use {{actor}} or {{opponent}}'))
    return found


def ui_problems(entry: dict, timeline: Timeline) -> list[Problem]:
    found: list[Problem] = []
    raw: list[dict] = [beat for beat in entry.get('beats', []) if isinstance(beat, dict)]
    for beat, step in zip(raw, timeline.beats):
        if step.verb == 'point' and 'ticks' in beat and int_field(beat, 'ticks', 0) < UI_POINT_TICKS:
            found.append(Problem('L14', f'beat {step.index} point moves in {beat["ticks"]} ticks; leave ticks out or use {UI_POINT_TICKS}+'))
    run_index: int | None = None
    clicks: int = 0
    broken: bool = False

    def close() -> None:
        if run_index is not None and clicks > UI_CLICK_RUN and not broken:
            found.append(Problem('L14', f'{clicks} slot clicks from beat {run_index} without shift or recipe (max {UI_CLICK_RUN})'))

    for beat, step in zip(raw, timeline.beats):
        action: object = beat.get('action')
        if step.verb == 'window' and action in UI_SLOT_ACTIONS | UI_RUN_BREAKERS:
            if run_index is None:
                run_index, clicks, broken = step.index, 0, False
            clicks += 1
            broken = broken or action in UI_RUN_BREAKERS
        elif step.verb not in UI_RUN_GAPS:
            close()
            run_index = None
    close()
    return found


def pacing_problems(entry: dict, timeline: Timeline) -> list[Problem]:
    found: list[Problem] = []
    long_severity: str = 'review' if reason(entry, 'longWait') else 'error'
    leading: int = 0
    for step in timeline.beats:
        if step.verb in WAITS:
            leading += step.end - step.start
        elif step.verb not in ('command', 'mark'):
            break
    if leading > LEADING_WAIT:
        found.append(Problem('L4', f'beats open with {leading} ticks of waiting (max {LEADING_WAIT})'))
    prelude_wait: int = sum(int_field(beat, 'ticks', 0) for beat in entry.get('prelude', []) if isinstance(beat, dict) and beat.get('verb') in WAITS)
    if prelude_wait > PRELUDE_WAIT:
        found.append(Problem('L4', f'prelude waits {prelude_wait} ticks (max {PRELUDE_WAIT})'))
    for step in timeline.beats:
        if step.verb in WAITS and step.end - step.start > LONG_WAIT:
            found.append(Problem('L5', f'beat {step.index} {step.verb} lasts {step.end - step.start} ticks (max {LONG_WAIT})', long_severity))
    trigger: int | None = timeline.marks.get('trigger')
    tail: int = 0 if trigger is None else clip_end(timeline) - timed(timeline, trigger)
    if trigger is not None and tail > AFTER_TRIGGER:
        found.append(Problem('L5', f'take runs about {tail} ticks after the trigger mark, closing settle and op latency included (max {AFTER_TRIGGER})',
                             long_severity))
    if timeline.total > 0:
        covered: set[int] = set()
        for step in timeline.beats:
            if step.actor:
                for start, end in step.active:
                    covered.update(range(start, min(end, timeline.total)))
        idle: float = (timeline.total - len(covered)) / timeline.total
        if idle > IDLE_SHARE:
            found.append(Problem('L6', f'idle for {idle:.0%} of {timeline.total} ticks (max {IDLE_SHARE:.0%})'))
    first_input: int | None = next((step.start for step in timeline.beats if step.actor and step.verb not in NOT_INPUT), None)
    if first_input is None or first_input > FIRST_INPUT:
        found.append(Problem('L12', 'no input in the beats' if first_input is None else f'first input at tick {first_input} (max {FIRST_INPUT})'))
    return found


def repeat_problems(entry: dict) -> list[Problem]:
    sequence: list[str] = [json.dumps({key: value for key, value in beat.items() if key != 'name'}, sort_keys=True)
                           for beat in entry.get('beats', []) if isinstance(beat, dict) and beat.get('verb') != 'mark']
    for start in range(len(sequence) - 1):
        repeats: int = 1
        while start + 2 * repeats + 1 < len(sequence) and sequence[start + 2 * repeats] == sequence[start] and sequence[start + 2 * repeats + 1] == sequence[start + 1]:
            repeats += 1
        if repeats > PAIR_REPEATS:
            verbs: str = json.loads(sequence[start])['verb'] + '+' + json.loads(sequence[start + 1])['verb']
            return [Problem('L7', f'beat pair {verbs} repeats {repeats} times with identical ticks')]
    return []


def forward_problems(entry: dict, timeline: Timeline) -> list[Problem]:
    """Back-to-back actor beats that hold forward count as one hold."""
    found: list[Problem] = []
    raw: list[dict] = [beat for beat in entry.get('beats', []) if isinstance(beat, dict)]
    spans: list[list[Beat]] = []
    previous: bool = False
    for beat, step in zip(raw, timeline.beats):
        forward: bool = step.actor and 'forward' in held_keys(beat)
        if forward and previous:
            spans[-1].append(step)
        elif forward:
            spans.append([step])
        previous = forward
    for span in spans:
        start: int = span[0].start
        end: int = max(step.end for step in span)
        members: set[int] = {step.index for step in span}
        following: Beat | None = next((other for other in timeline.beats if other.actor and other.index > max(members)
                                       and other.verb not in ('mark', 'command')), None)
        limit: int = FORWARD_HOLD_INTO_TURN if following is not None and following.view_moves else FORWARD_HOLD
        if end - start <= limit:
            continue
        turned: bool = any(other.actor and other.view_moves and other.index not in members and start < other.start < end for other in timeline.beats)
        if not turned:
            found.append(Problem('L8', f'beat {span[0].index} holds forward {end - start} ticks with no look change; use approach or turn inside it'))
    return found


def view_problems(entry: dict, timeline: Timeline) -> list[Problem]:
    found: list[Problem] = []
    moves: int = sum(step.view_moves for step in timeline.beats if step.actor)
    if moves < MIN_VIEW_MOVES:
        found.append(Problem('L2', f'view moves {moves} time(s) while recording (min {MIN_VIEW_MOVES})'))
    if not reason(entry, 'downward'):
        aims: list[Aim] = timeline.aims
        for index, aim in enumerate(aims):
            steep: bool = aim.steep if not aim.known else abs(aim.pitch) >= STEEP_PITCH
            if steep and not any(not later.known or abs(later.pitch - aim.pitch) >= PITCH_RELIEF for later in aims[index + 1:]):
                found.append(Problem('L3', f'pitch {aim.pitch:.0f} is held with no later change of {PITCH_RELIEF:.0f}+ deg (or set "downward")'))
                break
    return found


def command_problems(entry: dict) -> list[Problem]:
    found: list[Problem] = []
    for index, beat in enumerate(entry.get('beats', [])):
        if not isinstance(beat, dict):
            continue
        text: str = str(beat.get('text', ''))
        if beat.get('verb') == 'command' and world_changing(text) or beat.get('verb') == 'chat' and text.startswith('/') and world_changing(text):
            found.append(Problem('L9', f'beat {index} runs a world-changing command on camera: {text[:60]}'))
        elif beat.get('verb') == 'hit' and not (reason(entry, 'hitReason') or reason(beat, 'hitReason')):
            found.append(Problem('L9', f'beat {index} hit has no "hitReason"'))
    return found


def mob_problems(entry: dict) -> list[Problem]:
    """L15 (review): a swing at a walk-in that no wait put in reach, and an entity aim above the mob's head."""
    found: list[Problem] = []
    raw: list[dict] = [beat for beat in entry.get('beats', []) if isinstance(beat, dict)]
    walkins: bool = any('demo walkin' in str(beat.get('text', '')) for beat in raw) or any('demo walkin' in str(text) for text in entry.get('pre', []))
    ready: bool = False
    for index, beat in enumerate(raw):
        verb: str = str(beat.get('verb', ''))
        if verb == 'waitFor' and ('near' in beat or 'crosshair' in beat):
            ready = True
        elif verb in ('approach', 'spar') and 'target' in beat:
            ready = True
        elif walkins and verb == 'click' and beat.get('button', 'left') == 'left' and not ready and beat.get('actor') != 'opponent':
            found.append(Problem('L15', f'beat {index} swings at a walk-in with no waitFor near or crosshair before it', 'review'))
            ready = True
        offset: object = beat.get('offset')
        if verb in ('track', 'watch') and str(beat.get('target', '')).startswith('tag:') and isinstance(offset, list) and len(offset) == 3 \
                and isinstance(offset[1], (int, float)) and offset[1] > MOB_AIM_OFFSET:
            found.append(Problem('L15', f'beat {index} {verb} aims {offset[1]:g} above the mob centre (max {MOB_AIM_OFFSET:g})', 'review'))
    return found


def ops_after(timeline: Timeline, tick: int) -> int:
    return math.ceil(OP_LATENCY * sum(1 for step in timeline.beats if step.start >= tick and step.verb != 'mark'))


def timed(timeline: Timeline, tick: int) -> int:
    """A beat-list tick on the filmed clock: the ops before it each cost their latency too."""
    return tick + math.ceil(OP_LATENCY * sum(1 for step in timeline.beats if step.start < tick and step.verb != 'mark'))


def settled_tail(timeline: Timeline) -> int:
    """Filmed ticks after settled: the recorder's seeded tail, or the beats still to run when they outlast it."""
    settled: int = timeline.marks[beat_runner.SETTLED_MARK]
    still: int = timeline.total - settled + ops_after(timeline, settled)
    return math.ceil(max(SETTLED_TAIL, still))


def clip_end(timeline: Timeline) -> int:
    """Estimated last filmed tick after the first beat."""
    settled: int | None = timeline.marks.get(beat_runner.SETTLED_MARK)
    if settled is None:
        return timed(timeline, timeline.total) + ops_after(timeline, timeline.total) + record_phase.CLOSING_TICKS
    return timed(timeline, settled) + settled_tail(timeline)


def clip_ticks(timeline: Timeline) -> int:
    """Estimated filmed length: the seeded lead-in, the beats with their op latency and the tail."""
    return math.ceil(LEAD_IN + clip_end(timeline))


def payoff_problems(entry: dict, population: str, timeline: Timeline) -> list[Problem]:
    """L16 marks and hold, L18 length and tail."""
    found: list[Problem] = []
    trigger: int | None = timeline.marks.get(beat_runner.TRIGGER_MARK)
    result: int | None = timeline.marks.get(beat_runner.RESULT_MARK)
    settled: int | None = timeline.marks.get(beat_runner.SETTLED_MARK)
    length: int = clip_ticks(timeline)
    low, high = realism.LENGTH
    if not low <= length <= high:
        found.append(Problem('L18', f'take runs about {length} ticks (want {low} to {high}, or a "length" reason)',
                             'review' if reason(entry, 'length') else 'error'))
    if result is None or settled is None:
        return found + [Problem('L16', 'no mark named ' + ' or '.join(name for name, at in (('result', result), ('settled', settled)) if at is None))]
    if population != 'ui' and trigger is not None and result < trigger:
        found.append(Problem('L16', f'result mark at tick {result} comes before the trigger at {trigger}'))
    if settled - result < realism.RESULT_HOLD:
        found.append(Problem('L16', f'result holds {settled - result} ticks before settled (min {realism.RESULT_HOLD})'))
    elif settled - result > realism.RESULT_HOLD_MAX and not reason(entry, 'longWait'):
        # A review, not an error: the generated ceremonies still hold their bursts longer; the realism gate fails the take.
        found.append(Problem('L16', f'result holds {settled - result} ticks before settled (max {realism.RESULT_HOLD_MAX}; the take fails realism)',
                             'review'))
    tail: int = settled_tail(timeline)
    low, high = realism.SETTLED_TAIL
    if not low <= tail <= high:
        found.append(Problem('L18', f'take runs about {tail} ticks after settled, beats after settled included (want {low} to {high})'))
    return found


def field_problems(entry: dict) -> list[Problem]:
    """L17: the camera and level-up fields as choreography reads them."""
    texts: list[str] = []
    camera: object = entry.get('camera')
    if camera is not None:
        texts += choreography.camera_problems(camera) if isinstance(camera, dict) else ['camera must be an object']
    if 'levelUp' in entry:
        texts += choreography.level_up_problems(entry['levelUp'])
    return [Problem('L17', text) for text in texts]


def sequence_problems(entry: dict, timeline: Timeline) -> list[Problem]:
    """L19 nothing but looking after the result; L20 nothing the player did not do between cause and result."""
    found: list[Problem] = []
    trigger: int | None = timeline.marks.get(beat_runner.TRIGGER_MARK)
    result: int | None = timeline.marks.get(beat_runner.RESULT_MARK)
    raw: list[dict] = [beat for beat in entry.get('beats', []) if isinstance(beat, dict)]
    after_result: bool = False
    between: bool = False
    for beat, step in zip(raw, timeline.beats):
        verb: str = str(beat.get('verb', ''))
        if verb == 'mark':
            between = between or beat.get('name') == beat_runner.TRIGGER_MARK
            if beat.get('name') == beat_runner.RESULT_MARK:
                after_result, between = True, False
            continue
        swings: int = max(1, int_field(beat, 'swings', 1))
        if verb == 'spar' and trigger is not None and step.start <= trigger and 1 <= int_field(beat, 'trigger', swings) <= swings:
            between = True
        # Closing the menu the result showed in is how a person ends a take, not a second action.
        closes: bool = verb == 'screenKey' and beat.get('key') == 'escape'
        if after_result and step.actor and not closes and (verb not in AFTER_RESULT_VERBS or held_keys(beat)):
            found.append(Problem('L19', f'beat {step.index} {verb} after the result: only looking may follow it'))
        elif between and result is not None and (verb in ('command', 'hit') or not step.actor and verb not in WAITS):
            who: str = 'the opponent' if not step.actor else 'a console command'
            found.append(Problem('L20', f'beat {step.index} {verb} by {who} between the trigger and the result'))
    return found


def value_read(assertion: dict) -> bool:
    """Whether an assertion reads a value that can show the outcome absent: not a fired count, a stats counter, a ui
    widget or a presence check."""
    if assertion.get('probe') in ('fired', 'ui') or str(assertion.get('op', '')) in ('exists', ''):
        return False
    path: object = assertion.get('path')
    return not (assertion.get('probe') == 'snapshot' and isinstance(path, list) and path[:1] == ['stats'])


def control_problems(entry: dict) -> list[Problem]:
    """L21: a control must read a value that can show the outcome absent, not a counter, a fired probe or a presence."""
    return [Problem('L21', f'control assertion {index} reads no outcome value ({assertion.get("probe")} {assertion.get("op", "default op")})')
            for index, assertion in enumerate(entry.get('assert', []))
            if isinstance(assertion, dict) and assertion.get('control') is True and not value_read(assertion)]


def lint(entry: dict, population: str, key: str, *, skill: str, sheet_world: str | None = None,
         source: str | None = None) -> list[Problem]:
    """Realism, evidence and site problems of one raw entry. `key` is the entry id, `skill` the skill whose open sets the
    entry may use (sites.skill_for), `sheet_world` the file's top-level world and `source` the scenario file relative
    to the demo folder; source and key give the entry key a spread set is hashed by."""
    if not isinstance(entry, dict) or reason(entry, 'skip'):
        return []
    timeline: Timeline = walk(entry)
    found: list[Problem] = read_only_problems(entry)
    found += [Problem(rule, message, severity) for rule, message, severity in site_lint.problems(
        entry, population, skill=skill, sheet_world=sheet_world, entry_key=f'{source}#{key}' if source else None,
        start=start_pose(entry))]
    if 'static' in entry and population != 'ceremony':
        found.append(Problem('L6', '"static" lifts the clip stillness rules and is only for ceremony entries'))
    found += payoff_problems(entry, population, timeline)
    found += field_problems(entry)
    if population == 'ui':
        return sorted(found + ui_problems(entry, timeline), key=lambda problem: RULES.index(problem.rule))
    found += timeline.problems
    found += view_problems(entry, timeline)
    found += pacing_problems(entry, timeline)
    found += repeat_problems(entry)
    found += forward_problems(entry, timeline)
    found += command_problems(entry)
    found += subject_problems(entry)
    if 'trigger' not in timeline.marks:
        found.append(Problem('L10', 'no mark named trigger in the beats'))
    found += assertion_problems(entry, population)
    found += mob_problems(entry)
    found += sequence_problems(entry, timeline)
    found += control_problems(entry)
    return sorted(found, key=lambda problem: RULES.index(problem.rule))


ID_FORMS: dict[str, str] = {'base': '{key}', 'upgrade': '{key}', 'ability': 'ability:{stem}/{key}', 'ui': 'ui:{stem}',
                            'isolated': 'isolated:{stem}/{key}', 'ceremony': 'ceremony:{stem}:{key}',
                            'mastery': 'mastery:{stem}:{key}'}


def corpus(demo: Path = DEMO) -> list[CorpusEntry]:
    """Every entry the recorder reads (sites.corpus), with the skill and sheet world the site rules need."""
    return [CorpusEntry(item.population, item.skill, ID_FORMS[item.population].format(stem=Path(item.source).stem, key=item.key),
                        item.body, item.source, item.key, item.sheet_world)
            for item in sites.corpus(demo)]


def lint_item(item: CorpusEntry) -> list[Problem]:
    return lint(item.entry, item.population, item.key, skill=item.skill, sheet_world=item.sheet_world, source=item.source)


def selected(item: CorpusEntry, population: str | None, skill: str | None) -> bool:
    if population and item.population != population:
        return False
    if not skill:
        return True
    if item.skill == skill:
        return True
    return item.population == 'ability' and item.id.rsplit('/', 1)[-1].rsplit('-', 1)[0] == skill


def main(argv: list[str]) -> int:
    parser: argparse.ArgumentParser = argparse.ArgumentParser(description='Lint demo scenario entries for take realism.')
    parser.add_argument('--population', choices=POPULATIONS)
    parser.add_argument('--skill', help='sheet or scenario file stem; for abilities also the mutated skill in the key')
    parser.add_argument('--json', action='store_true')
    options: argparse.Namespace = parser.parse_args(argv)
    began: float = time.monotonic()
    results: list[tuple[CorpusEntry, list[Problem]]] = [(item, lint_item(item))
                                                         for item in corpus() if selected(item, options.population, options.skill)]
    totals: dict[str, dict[str, int]] = {rule: {'error': 0, 'review': 0, 'entries': 0} for rule in RULES}
    for _, problems in results:
        for problem in problems:
            totals[problem.rule][problem.severity] += 1
        for rule in {problem.rule for problem in problems}:
            totals[rule]['entries'] += 1
    failing: int = sum(1 for _, problems in results if any(problem.severity == 'error' for problem in problems))
    if options.json:
        print(json.dumps({'entries': [{'id': item.id, 'population': item.population, 'skill': item.skill, 'source': item.source,
                                       'problems': [asdict(problem) for problem in problems]} for item, problems in results if problems],
                          'totals': totals, 'linted': len(results), 'failing': failing}))
    else:
        for item, problems in results:
            for problem in problems:
                print(f'{item.id}\t{problem.rule}\t{problem.severity}\t{problem.message}')
        print(f'\n{len(results)} entries, {failing} with errors, {time.monotonic() - began:.1f}s')
        for rule, counts in totals.items():
            if counts['entries']:
                print(f'{rule}\t{counts["entries"]} entries\t{counts["error"]} errors\t{counts["review"]} reviews')
    return 1 if failing else 0


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))
