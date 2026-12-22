import functools
import json
import math
import re
from dataclasses import dataclass, field
from pathlib import Path
from typing import Callable

import assertions

VERBS: frozenset[str] = frozenset({'look', 'lookAt', 'keys', 'press', 'tap', 'click', 'wait', 'waitFor', 'command', 'hit', 'slot', 'window',
                                   'anvilName', 'mark', 'keybind', 'chat', 'point', 'mouse', 'hold', 'drag', 'screenKey', 'scroll', 'waitUi', 'chatVisibility',
                                   'approach', 'glance', 'track', 'idle', 'watch', 'spar'})
KEYS: frozenset[str] = frozenset({'forward', 'back', 'left', 'right', 'jump', 'sneak', 'sprint', 'attack', 'use', 'swapHands', 'drop', 'inventory'})
CLICK_KEYS: tuple[str, ...] = ('attack', 'use', 'swapHands', 'drop', 'inventory')
MIN_LEASE_TICKS: int = 1
MAX_LEASE_TICKS: int = 200
HOTBAR_SLOTS: int = 9
WINDOW_ACTIONS: tuple[str, ...] = ('list', 'click', 'shift', 'drop', 'hover', 'button', 'recipe', 'close')
WINDOW_SLOT_ACTIONS: frozenset[str] = frozenset({'click', 'shift', 'drop', 'hover'})
WINDOW_BUTTONS: tuple[int, ...] = (0, 1)
MOUSE_ACTIONS: tuple[str, ...] = ('down', 'up', 'click')
WIDGET_KEYS: tuple[str, ...] = ('widget', 'widgetPrefix', 'label')
MAX_ANVIL_NAME: int = 50
OPPONENT: str = 'opponent'
OPPONENT_VERBS: frozenset[str] = frozenset({'look', 'lookAt', 'keys', 'press', 'tap', 'click', 'slot', 'window', 'anvilName', 'approach', 'glance', 'track'})
TURN_STYLES: tuple[str, ...] = ('saccade', 'pursuit', 'instant')
MAX_AIM_ERROR: float = 10.0
MAX_APPROACH_STOP: float = 8.0
GLANCE_HOLD_TICKS: tuple[int, int] = (1, 60)
WATCH_TICKS: tuple[int, int] = (4, 45)
DRIFT_VERBS: frozenset[str] = frozenset({'idle', 'wait', 'watch'})
MAX_DRIFT: float = 4.0
CROSSHAIR_TARGETS: tuple[str, ...] = ('entity', 'block')
WAIT_STATES: tuple[str, ...] = ('inWater', 'swimming', 'onGround', 'airborne')
SCREEN_MODS: frozenset[str] = frozenset({'shift', 'control', 'alt'})
MAX_SETTLE: int = 200
OUTCOME_OPS: frozenset[str] = frozenset({'became', 'changed', 'delta>=', 'delta<=', 'delta>', 'delta<'})
TAG_PREFIX: str = 'tag:'
CAMERA_MODES: tuple[str, ...] = ('tripod', 'pan', 'follow')
SUBJECT_TARGETS: tuple[str, ...] = ('actor', OPPONENT)
CONTROL_EXPECT: str = 'absent'
REASON_FIELDS: dict[str, str] = {'rig': 'rig', 'downward': 'downward', 'longWait': 'long_wait', 'hitReason': 'hit_reason', 'flourish': 'flourish',
                                 'hurt': 'hurt'}
# Site fields (scenarios GUIDE "Site fields"): which site and viewpoint a take uses, its light and weather, and which
# takes are recorded.
TIMES: tuple[str, ...] = ('day', 'night')
WEATHERS: tuple[str, ...] = ('clear', 'rain', 'thunder')
SHOTS: tuple[str, ...] = ('pov', 'observer', 'both')
PROJECTILE: str = 'projectile'
INTEREST_NAMES: tuple[str, ...] = ('subject', 'hand', 'hud')
MAX_FIT: float = 16.0
SPAR_SWINGS: tuple[int, int] = (1, 6)
# Ticks between two spar swings: no faster than a bare hand's 5-tick attack cooldown, no slower than a second and a half.
SPAR_GAP: tuple[int, int] = (5, 30)
CALM_VERBS: frozenset[str] = frozenset({'look', 'lookAt', 'glance', 'watch'})
MAX_LEVEL: int = 100
OPPONENT_NAME: str = '{opponent}'
OPPONENT_MISSING: str = 'the entry does not set "opponent": true'
WORLD_FIELD: str = 'world'
OVERWORLD: str = 'minecraft:overworld'
NETHER: str = 'minecraft:the_nether'
WORLDS: tuple[str, ...] = (OVERWORLD, NETHER)
SHOWCASE_FIELD: str = 'showcase'
ANGLES: tuple[str, ...] = ('pov', 'observer')
STILL_NAME: re.Pattern[str] = re.compile(r'[a-z0-9]+(?:-[a-z0-9]+)*')
ALLOW_REASONS: tuple[str, ...] = ('bind-ritual', 'frozen-gui', 'golem-errand', 'golem-contact')
ADAPTATION_HEADING_END: re.Pattern[str] = re.compile(r'\(`([^`]+)`\)$')


@dataclass(frozen=True)
class Prerequisite:
    skill: str
    name: str
    level: int


@dataclass(frozen=True)
class Showcase:
    title: str
    heading: str


@dataclass(frozen=True)
class Still:
    angle: str
    at: float
    name: str


@dataclass(frozen=True)
class AllowClose:
    start: float
    end: float
    reason: str


@dataclass(frozen=True)
class Entry:
    id: str
    set: str
    level: int
    pre: list[str]
    beats: list[dict]
    expect_sound: str | None
    expect_particle: str | None
    max_ticks: int
    camera: dict | None
    prelude: list[dict] = field(default_factory=list)
    skip: str = ''
    expect_visual: str | None = None
    opponent: bool = False
    plugins: tuple[str, ...] = ()
    prerequisites: tuple[Prerequisite, ...] = ()
    showcase: Showcase | None = None
    stills: tuple[Still, ...] = ()
    allow_close: tuple[AllowClose, ...] = ()
    assertions: tuple[dict, ...] = ()
    grants: tuple[str, ...] = ()
    claim: bool = True
    subject: dict | None = None
    pov_subject: dict | None = None
    camera_mode: str = 'pan'
    control: dict | None = None
    rig: str | None = None
    downward: str | None = None
    long_wait: str | None = None
    hit_reason: str | None = None
    # Why a ceremony replays the flourish instead of crossing the real threshold on camera.
    flourish: str | None = None
    # Why the actor is hit before `settled`.
    hurt: str | None = None
    # Explicit site and viewpoint; None takes the set's own site and its assigned viewpoint.
    site: str | None = None
    view: str | None = None
    time: str = 'day'
    weather: str = 'clear'
    # Which takes are recorded: the actor's first person, the observer's, or both. None is the default for the camera.
    shot: str | None = None
    # Extra ticks after preparation before the first frame, for a mob still walking onto its mark or a cue still fading.
    settle: int = 0
    # Origin-relative [x, y, z, yaw, pitch] the actor starts the take at; the stage and the lint both use it.
    start: tuple[float, ...] | None = None
    # Points of interest a resting hand's gaze shifts between: "subject", "hand", "hud", {"point": [x, y, z]} or
    # {"target": <target>}.
    interest: tuple[object, ...] = ()
    # {"skill": <skill>, "level": <rank reached on camera>, "short": <xp left before it>}: the take starts just under
    # the rank so the on-camera action earns the real level-up.
    level_up: dict | None = None


@dataclass(frozen=True)
class Sheet:
    world: str
    entries: dict[str, Entry]


def adaptation_skills(root: Path) -> dict[str, str]:
    data: dict = json.loads((root / 'bukkit' / 'src' / 'test' / 'gameplay' / 'adaptation-matrix.json').read_text())
    return {entry['name']: entry['skill'] for entry in data['adaptations']}


def prerequisite_bodies(identifier: str, body: dict) -> list[dict]:
    raw: object = body.get('prerequisites', [])
    if not isinstance(raw, list) or not all(isinstance(item, dict) and isinstance(item.get('name'), str) and integer(item.get('level'))
                                            for item in raw):
        raise ValueError(identifier + ': prerequisites must be a list of {"name": <adaptation id>, "level": <integer>} objects')
    return raw


def catalog_ids(root: Path) -> frozenset[str]:
    return frozenset(adaptation_skills(root))


def still_bodies(identifier: str, body: dict) -> list[dict]:
    raw: object = body.get('stills', [])
    if not isinstance(raw, list) or not all(isinstance(item, dict) and isinstance(item.get('angle'), str) and isinstance(item.get('name'), str)
                                            and isinstance(item.get('at'), (int, float)) and not isinstance(item.get('at'), bool) for item in raw):
        raise ValueError(identifier + ': stills must be a list of {"angle": <angle>, "at": <seconds>, "name": <name>} objects')
    return raw


def allow_close_bodies(identifier: str, body: dict) -> list[dict]:
    raw: object = body.get('allowClose', [])
    if not isinstance(raw, list) or not all(isinstance(item, dict) and number(item.get('from')) and number(item.get('to')) and isinstance(item.get('reason'), str)
                                            for item in raw):
        raise ValueError(identifier + ': allowClose must be a list of {"from": <seconds>, "to": <seconds>, "reason": <reason>} objects')
    return raw


def assertion_bodies(identifier: str, body: dict) -> list[dict]:
    raw: object = body.get('assert', [])
    if not isinstance(raw, list) or not all(isinstance(item, dict) and isinstance(item.get('text'), str) and isinstance(item.get('probe'), str)
                                            for item in raw):
        raise ValueError(identifier + ': assert must be a list of {"probe": <probe>, "text": <what it proves>, ...} objects')
    return raw


def number(value: object) -> bool:
    return isinstance(value, (int, float)) and not isinstance(value, bool)


def showcase_bodies(raw: object) -> list[dict]:
    if not isinstance(raw, list) or not all(isinstance(item, dict) and isinstance(item.get('id'), str) for item in raw):
        raise ValueError(SHOWCASE_FIELD + ' must be a list of objects that each have an "id" text')
    return raw


def build_entry(identifier: str, body: dict, skills: Callable[[], dict[str, str]], showcase: Showcase | None = None) -> Entry:
    required: list[dict] = prerequisite_bodies(identifier, body)
    prerequisites: tuple[Prerequisite, ...] = tuple(Prerequisite(skill=skills().get(item['name'], ''), name=item['name'], level=item['level'])
                                                    for item in required)
    expect: dict = body.get('expect', {})
    plugins: object = body.get('plugins', [])
    if not isinstance(plugins, list) or not all(isinstance(plugin, str) for plugin in plugins):
        raise ValueError(identifier + ': plugins must be a list of names')
    return Entry(
        id=identifier,
        set=body.get('set', ''),
        level=int(body.get('level', 0)),
        pre=list(body.get('pre', [])),
        beats=list(body.get('beats', [])),
        expect_sound=expect.get('sound'),
        expect_particle=expect.get('particle'),
        expect_visual=expect.get('visual'),
        max_ticks=int(body.get('maxTicks', 400)),
        camera=body.get('camera'),
        prelude=list(body.get('prelude', [])),
        skip=str(body.get('skip', '')),
        opponent=body.get('opponent') is True,
        plugins=tuple(plugins),
        prerequisites=prerequisites,
        showcase=showcase,
        stills=tuple(Still(angle=item['angle'], at=float(item['at']), name=item['name']) for item in still_bodies(identifier, body)),
        allow_close=tuple(AllowClose(start=float(item['from']), end=float(item['to']), reason=item['reason']) for item in allow_close_bodies(identifier, body)),
        assertions=tuple(assertion_bodies(identifier, body)),
        grants=tuple(str(command) for command in body.get('grants', [])),
        claim=body.get('claim') is not False,
        subject=body.get('subject'),
        pov_subject=body.get('povSubject'),
        camera_mode=camera_mode_of(body.get('camera')),
        control=body.get('control'),
        **{attribute: body[name] for name, attribute in REASON_FIELDS.items() if name in body},
        settle=body.get('settle', 0) if integer(body.get('settle', 0)) else -1,
        start=tuple(float(value) for value in body['start']) if pose(body.get('start')) else (() if 'start' in body else None),
        interest=tuple(body['interest']) if isinstance(body.get('interest'), list) else (('',) if 'interest' in body else ()),
        level_up=body.get('levelUp') if 'levelUp' in body else None,
        site=body.get('site'),
        view=body.get('view'),
        time=body.get('time', 'day'),
        weather=body.get('weather', 'clear'),
        shot=body.get('shot'),
    )


def shot_of(body: dict) -> str:
    """The takes an entry records: its `shot`, else both with a camera and the actor's first person without one."""
    shot: object = body.get('shot')
    if isinstance(shot, str):
        return shot
    return 'both' if body.get('camera') is not None else 'pov'


def camera_mode_of(camera: object) -> str:
    """An explicit mode wins. Without one a camera with a position is a tripod, a following set camera follows, and no camera pans."""
    if not isinstance(camera, dict):
        return 'pan'
    if 'mode' in camera:
        return str(camera['mode'])
    if camera.get('follow') is True:
        return 'follow'
    return 'tripod' if 'x' in camera else 'pan'


def load_skill(root: Path, skill: str) -> Sheet:
    path: Path = root / 'bukkit' / 'src' / 'test' / 'demo' / 'sheets' / (skill + '.json')
    raw: dict = json.loads(path.read_text())
    world: object = raw.pop(WORLD_FIELD, OVERWORLD)
    showcase: list[dict] = showcase_bodies(raw.pop(SHOWCASE_FIELD, []))
    skills: Callable[[], dict[str, str]] = functools.cache(functools.partial(adaptation_skills, root))
    entries: dict[str, Entry] = {identifier: build_entry(identifier, body, skills) for identifier, body in raw.items()}
    for item in showcase:
        identifier: str = item['id']
        if identifier in entries:
            raise ValueError(identifier + ': showcase id repeats another id of the sheet')
        body: dict = {key: value for key, value in item.items() if key not in ('id', 'title', 'heading')}
        entries[identifier] = build_entry(identifier, body, skills, Showcase(title=str(item.get('title', '')), heading=str(item.get('heading', ''))))
    return Sheet(world=world if isinstance(world, str) else json.dumps(world), entries=entries)


def validate(entries: dict[str, Entry], matrix_ids: set[str], catalog: frozenset[str] = frozenset()) -> list[str]:
    problems: list[str] = []
    adaptations: set[str] = {identifier for identifier, entry in entries.items() if entry.showcase is None}
    for missing in sorted(matrix_ids - adaptations):
        problems.append('missing choreography for ' + missing)
    for extra in sorted(adaptations - matrix_ids):
        problems.append('choreography for unknown adaptation ' + extra)
    for identifier, entry in entries.items():
        problems.extend(identifier + ': ' + problem for problem in showcase_problems(entry, matrix_ids | catalog, matrix_ids))
        problems.extend(identifier + ': ' + problem for problem in still_problems(entry))
        problems.extend(identifier + ': ' + problem for problem in allow_close_problems(entry))
        for plugin in entry.plugins:
            if plugin != 'Gloss':
                problems.append(identifier + ': unsupported plugin ' + plugin)
        problems.extend(identifier + ': ' + problem for problem in prerequisite_problems(entry))
        if entry.skip:
            if entry.beats:
                problems.append(identifier + ': skip cannot be combined with beats')
            continue
        if not entry.set:
            problems.append(identifier + ': set is required')
        problems.extend(identifier + ': ' + problem for problem in entry_field_problems(entry))
        problems.extend(identifier + ': ' + problem for problem in expect_problems(entry))
        if not entry.beats:
            problems.append(identifier + ': beats is empty')
        for index, command in enumerate(entry.pre):
            if OPPONENT_NAME in command and not entry.opponent:
                problems.append(identifier + ': pre ' + str(index) + ' names ' + OPPONENT_NAME + ', but ' + OPPONENT_MISSING)
        for index, beat in enumerate(entry.prelude):
            problems.extend(identifier + ': prelude ' + str(index) + ' ' + problem for problem in beat_problems(beat, entry.opponent, prelude=True))
        for index, beat in enumerate(entry.beats):
            problems.extend(identifier + ': beat ' + str(index) + ' ' + problem for problem in beat_problems(beat, entry.opponent))
        for index, assertion in enumerate(entry.assertions):
            problems.extend(identifier + ': assert ' + str(index) + ' ' + problem for problem in assertions.problems(assertion))
    return problems


def showcase_problems(entry: Entry, taken: frozenset[str] | set[str], adaptations: frozenset[str] | set[str] = frozenset()) -> list[str]:
    showcase: Showcase | None = entry.showcase
    if showcase is None:
        return []
    problems: list[str] = []
    if entry.id in taken:
        problems.append('showcase id is also an adaptation id')
    if not STILL_NAME.fullmatch(entry.id):
        problems.append('showcase id must be lowercase letters, digits and single hyphens')
    if not showcase.title.strip():
        problems.append('showcase title is required')
    if not showcase.heading:
        problems.append('showcase heading is required')
    elif showcase.heading != showcase.heading.strip() or showcase.heading.startswith('#') or '\n' in showcase.heading:
        problems.append('showcase heading must be the exact heading text without the leading hashes')
    elif (named := ADAPTATION_HEADING_END.search(showcase.heading)) is not None and named.group(1) not in adaptations:
        problems.append('showcase heading must not be an adaptation heading')
    return problems


def still_problems(entry: Entry) -> list[str]:
    problems: list[str] = []
    seen: set[str] = set()
    for still in entry.stills:
        if still.angle not in ANGLES:
            problems.append('still ' + still.name + ' angle must be ' + ' or '.join(ANGLES) + ', not ' + still.angle)
        if not math.isfinite(still.at) or still.at < 0:
            problems.append('still ' + still.name + ' at must be 0 or more seconds')
        if not STILL_NAME.fullmatch(still.name):
            problems.append('still name ' + still.name + ' must be lowercase letters, digits and single hyphens')
        if still.name in seen:
            problems.append('still name ' + still.name + ' is used twice')
        seen.add(still.name)
    return problems


def allow_close_problems(entry: Entry) -> list[str]:
    problems: list[str] = []
    for window in entry.allow_close:
        if window.reason not in ALLOW_REASONS:
            problems.append('allowClose reason ' + window.reason + ' must be ' + ' or '.join(ALLOW_REASONS))
        if not (math.isfinite(window.start) and math.isfinite(window.end)) or window.start < 0 or window.end <= window.start:
            problems.append('allowClose window ' + format(window.start, 'g') + ' to ' + format(window.end, 'g') + ' must run forward from 0 or more seconds')
    return problems


def prerequisite_problems(entry: Entry) -> list[str]:
    problems: list[str] = []
    for prerequisite in entry.prerequisites:
        if not prerequisite.skill:
            problems.append('prerequisite ' + prerequisite.name + ' is not a catalog adaptation')
        if prerequisite.name == entry.id:
            problems.append('prerequisite ' + prerequisite.name + ' is the entry itself')
        if prerequisite.level < 1:
            problems.append('prerequisite ' + prerequisite.name + ' level must be at least 1')
    return problems


def world_problems(world: str) -> list[str]:
    if world in WORLDS:
        return []
    return ['world must be ' + ', '.join(WORLDS[:-1]) + ' or ' + WORLDS[-1] + ', not ' + world]


def expect_problems(entry: Entry) -> list[str]:
    heard: bool = entry.expect_sound is not None or entry.expect_particle is not None
    visual: object = entry.expect_visual
    if visual is None:
        # An outcome assertion proves the effect by itself; expect then only names the cue the recorder checks it heard.
        proved: bool = any(str(item.get('op', '')) in OUTCOME_OPS for item in entry.assertions)
        return [] if heard or proved else ['expect.sound, expect.particle or expect.visual is required without an outcome assertion']
    if not isinstance(visual, str) or not visual.strip():
        return ['expect.visual must be a non-empty string']
    if heard:
        return ['expect.visual cannot be combined with expect.sound or expect.particle']
    return []


def pose(value: object) -> bool:
    return isinstance(value, list) and len(value) == 5 and all(number(item) for item in value) and -90 <= value[4] <= 90


def entry_field_problems(entry: Entry) -> list[str]:
    """Shape of the realism fields. Whether an entry needs them (subject, rig) is the scenario lint's call."""
    problems: list[str] = []
    if not 0 <= entry.settle <= MAX_SETTLE:
        problems.append('settle must be an integer from 0 to ' + str(MAX_SETTLE) + ' ticks')
    if entry.start == ():
        problems.append('start must be [x, y, z, yaw, pitch] with pitch from -90 to 90')
    if entry.subject is not None:
        problems.extend(subject_problems(entry.subject, entry.opponent))
    if entry.pov_subject is not None:
        problems.extend(pov_subject_problems(entry.pov_subject, entry.opponent))
    if entry.camera_mode not in CAMERA_MODES:
        problems.append('camera mode must be ' + ', '.join(CAMERA_MODES[:-1]) + ' or ' + CAMERA_MODES[-1] + ', not ' + entry.camera_mode)
    if isinstance(entry.camera, dict):
        problems.extend(camera_problems(entry.camera))
    problems.extend(interest_problems(entry.interest, entry.opponent))
    if entry.level_up is not None:
        problems.extend(level_up_problems(entry.level_up))
    if entry.control is not None:
        control: object = entry.control
        if not (isinstance(control, dict) and (control == {'expect': CONTROL_EXPECT} or (set(control) == {'skip'} and non_empty(control['skip'])))):
            problems.append('control must be {"expect": "' + CONTROL_EXPECT + '"} or {"skip": "<reason>"}')
    for name, attribute in REASON_FIELDS.items():
        value: object = getattr(entry, attribute)
        if value is not None and not non_empty(value):
            problems.append(name + ' must be a non-empty reason')
    return problems + site_field_problems(entry)


def site_field_problems(entry: Entry) -> list[str]:
    """Shape of the site fields; whether the site has that viewpoint, night or weather is the lint's call (L23)."""
    problems: list[str] = []
    for name, value in (('site', entry.site), ('view', entry.view)):
        if value is not None and not (isinstance(value, str) and STILL_NAME.fullmatch(value)):
            problems.append(name + ' must be a lowercase id')
    for name, value, allowed in (('time', entry.time, TIMES), ('weather', entry.weather, WEATHERS)):
        if value not in allowed:
            problems.append(name + ' must be ' + ', '.join(allowed[:-1]) + ' or ' + allowed[-1] + ', not ' + str(value))
    if entry.shot is not None and entry.shot not in SHOTS:
        problems.append('shot must be ' + ', '.join(SHOTS[:-1]) + ' or ' + SHOTS[-1] + ', not ' + str(entry.shot))
    return problems


def camera_problems(camera: dict) -> list[str]:
    problems: list[str] = []
    if 'panFrom' in camera:
        if (camera.get('mode') != 'pan' or not vector(camera['panFrom'])
                or any(k in camera for k in ('follow', 'x', 'y', 'z', 'angle'))):
            problems.append('panFrom needs a pan with one eye offset relative to the starting player')
    if 'fit' in camera and not (number(camera['fit']) and 0 < camera['fit'] <= MAX_FIT):
        problems.append('camera fit must be a radius in blocks above 0 and at most ' + format(MAX_FIT, 'g'))
    if 'angle' in camera and not (number(camera['angle']) and -180 <= camera['angle'] <= 180):
        problems.append('camera angle must be degrees from -180 to 180 round the actor, 0 facing them')
    return problems


def interest_problems(interest: tuple[object, ...], opponent: bool) -> list[str]:
    problems: list[str] = []
    for item in interest:
        if item in INTEREST_NAMES:
            continue
        if isinstance(item, dict) and set(item) == {'point'} and vector(item['point']):
            continue
        if isinstance(item, dict) and set(item) == {'target'}:
            problems.extend('interest ' + problem for problem in target_name_problems(item['target'], opponent, SUBJECT_TARGETS))
            continue
        problems.append('interest items must be ' + ', '.join(INTEREST_NAMES) + ', {"point": [x, y, z]} or {"target": <target>}')
    return problems


def level_up_problems(level_up: object) -> list[str]:
    if not (isinstance(level_up, dict) and set(level_up) == {'skill', 'level', 'short'} and non_empty(level_up['skill'])
            and integer(level_up['level']) and 1 <= level_up['level'] <= MAX_LEVEL and number(level_up['short']) and level_up['short'] > 0):
        return ['levelUp must be {"skill": <skill>, "level": <1 to ' + str(MAX_LEVEL) + '>, "short": <xp above 0>}']
    return []


def pov_subject_problems(subject: object, opponent: bool) -> list[str]:
    if subject == {'target': 'actor'}:
        return ['povSubject cannot be the actor in first person']
    return [problem.replace('subject', 'povSubject', 1) for problem in subject_problems(subject, opponent)]


def subject_problems(subject: object, opponent: bool) -> list[str]:
    if not isinstance(subject, dict) or len(subject) != 1 or not ({'point', 'target'} & set(subject)):
        return ['subject must be {"point": [x, y, z]} or {"target": "actor" / "opponent" / "tag:<tag>"}']
    if 'point' in subject:
        return [] if vector(subject['point']) else ['subject point must be [x, y, z]']
    return ['subject ' + problem for problem in target_name_problems(subject['target'], opponent, SUBJECT_TARGETS)]


def target_name_problems(target: object, opponent: bool, names: tuple[str, ...] = (OPPONENT,)) -> list[str]:
    if isinstance(target, str) and target.startswith(TAG_PREFIX) and non_empty(target[len(TAG_PREFIX):]):
        return []
    if target not in names:
        return ['target must be ' + ', '.join(names) + ' or ' + TAG_PREFIX + '<tag>, not ' + str(target)]
    return ['targets the opponent, but ' + OPPONENT_MISSING] if target == OPPONENT and not opponent else []


def vector(value: object) -> bool:
    return isinstance(value, list) and len(value) == 3 and all(number(item) for item in value)


def beat_problems(beat: dict, opponent: bool = False, prelude: bool = False) -> list[str]:
    problems: list[str] = []
    verb: str = str(beat.get('verb', ''))
    if verb not in VERBS:
        problems.append('has unknown verb ' + verb)
    if 'actor' in beat:
        problems.extend(role_problems(verb, beat['actor'], opponent))
    if verb == 'command' and OPPONENT_NAME in str(beat.get('text', '')) and not opponent:
        problems.append('names ' + OPPONENT_NAME + ', but ' + OPPONENT_MISSING)
    for key in beat.get('hold', []) if verb in ('keys', 'press') else []:
        if key not in KEYS:
            problems.append('holds unknown key ' + key)
    for key in beat.get('off', []):
        if key not in KEYS:
            problems.append('releases unknown key ' + key)
    if verb in ('keys', 'press') and not beat.get('hold'):
        problems.append(verb + ' needs a non-empty hold')
    if 'off' in beat and verb != 'press':
        problems.append('off is only allowed on press')
    if (verb in ('keys', 'press') or (verb == 'tap' and 'ticks' in beat)) and not lease_ticks(beat.get('ticks')):
        problems.append(verb + ' ticks must be an integer between ' + str(MIN_LEASE_TICKS) + ' and ' + str(MAX_LEASE_TICKS))
    if verb in ('look', 'lookAt'):
        problems.extend(turn_problems(verb, beat, prelude))
    problems.extend(motion_problems(verb, beat, opponent))
    if verb == 'tap' and str(beat.get('key', '')) not in KEYS:
        problems.append('taps unknown key ' + str(beat.get('key')))
    if verb == 'click' and str(beat.get('key', '')) not in CLICK_KEYS:
        problems.append('click key must be ' + ', '.join(CLICK_KEYS[:-1]) + ' or ' + CLICK_KEYS[-1] + ', not ' + str(beat.get('key')))
    if verb == 'waitFor' and 'timeout' in beat and not (integer(beat['timeout']) and beat['timeout'] >= 1):
        problems.append('waitFor timeout must be an integer of at least 1')
    if verb == 'slot' and not hotbar_index(beat.get('index')):
        problems.append('slot index must be an integer from 0 to ' + str(HOTBAR_SLOTS - 1))
    if verb == 'window':
        problems.extend(window_problems(beat))
    if verb == 'anvilName' and not anvil_name(beat.get('text')):
        problems.append('anvilName text must be a string of 1 to ' + str(MAX_ANVIL_NAME) + ' characters')
    problems.extend(ui_beat_problems(verb, beat))
    return problems


def turn_problems(verb: str, beat: dict, prelude: bool) -> list[str]:
    problems: list[str] = []
    if 'ticks' in beat and not (integer(beat['ticks']) and 1 <= beat['ticks'] <= 200):
        problems.append(verb + ' ticks must be an integer between 1 and 200')
    style: object = beat.get('style', 'saccade')
    if style not in TURN_STYLES:
        problems.append(verb + ' style must be ' + ', '.join(TURN_STYLES[:-1]) + ' or ' + TURN_STYLES[-1] + ', not ' + str(style))
    elif style == 'instant' and not prelude:
        problems.append(verb + ' style instant is only allowed in the prelude')
    if 'aimError' in beat and not (number(beat['aimError']) and 0 <= beat['aimError'] <= MAX_AIM_ERROR):
        problems.append(verb + ' aimError must be a number from 0 to ' + format(MAX_AIM_ERROR, 'g') + ' degrees')
    if verb == 'look' and not (number(beat.get('yaw')) and number(beat.get('pitch')) and -90 <= beat['pitch'] <= 90):
        problems.append('look needs a numeric yaw and a pitch from -90 to 90')
    if verb == 'lookAt' and not vector(beat.get('offset')):
        problems.append('lookAt offset must be [x, y, z]')
    return problems


def motion_problems(verb: str, beat: dict, opponent: bool) -> list[str]:
    problems: list[str] = []
    if verb == 'approach':
        if ('target' in beat) == ('to' in beat):
            problems.append('approach needs either to [x, y, z] or a moving target')
        elif 'target' in beat:
            # The opponent walks up to the actor; the actor never approaches itself.
            names: tuple[str, ...] = (OPPONENT, 'actor') if beat.get('actor') == OPPONENT else (OPPONENT,)
            problems.extend('approach ' + problem for problem in target_name_problems(beat['target'], opponent, names))
        elif not vector(beat.get('to')):
            problems.append('approach to must be [x, y, z]')
        if 'stop' in beat and not (number(beat['stop']) and 0 < beat['stop'] <= MAX_APPROACH_STOP):
            problems.append('approach stop must be a number above 0 and at most ' + format(MAX_APPROACH_STOP, 'g') + ' blocks')
        for flag in ('sprint', 'carry'):
            if flag in beat and not isinstance(beat[flag], bool):
                problems.append('approach ' + flag + ' must be true or false')
        if 'face' in beat and beat['face'] is not False and not vector(beat['face']):
            problems.append('approach face must be [x, y, z] or false')
    if 'calm' in beat and (verb not in CALM_VERBS or beat['calm'] is not False):
        problems.append('calm: false is the only calm value, and only on ' + ', '.join(sorted(CALM_VERBS)))
    if verb == 'spar':
        problems.extend('spar ' + problem for problem in target_name_problems(beat.get('target'), opponent))
        if 'swings' in beat and not (integer(beat['swings']) and SPAR_SWINGS[0] <= beat['swings'] <= SPAR_SWINGS[1]):
            problems.append('spar swings must be an integer from ' + str(SPAR_SWINGS[0]) + ' to ' + str(SPAR_SWINGS[1]))
        band: object = beat.get('range', [2.0, 3.2])
        if not (isinstance(band, list) and len(band) == 2 and all(number(value) for value in band) and 1.0 <= band[0] < band[1] <= 4.0):
            problems.append('spar range must be [near, far] blocks with 1 <= near < far <= 4')
        if 'trigger' in beat and not (integer(beat['trigger']) and 0 <= beat['trigger'] <= int(beat.get('swings', 1))):
            problems.append('spar trigger must be the number of a swing, or 0 for no trigger mark')
        gap: object = beat.get('gap')
        if 'gap' in beat and not (isinstance(gap, list) and len(gap) == 2 and all(integer(value) for value in gap) and SPAR_GAP[0] <= gap[0] <= gap[1] <= SPAR_GAP[1]):
            problems.append('spar gap must be [fewest, most] ticks between swings with ' + str(SPAR_GAP[0]) + ' <= fewest <= most <= ' + str(SPAR_GAP[1]))
        if 'timeout' in beat and not lease_ticks(beat['timeout']):
            problems.append('spar timeout must be an integer between ' + str(MIN_LEASE_TICKS) + ' and ' + str(MAX_LEASE_TICKS))
    if verb == 'glance':
        aimed: bool = number(beat.get('yaw')) and number(beat.get('pitch')) and -90 <= beat['pitch'] <= 90
        if sum((vector(beat.get('at')), aimed, 'target' in beat)) != 1:
            problems.append('glance needs one of at [x, y, z], a target, or a numeric yaw and pitch')
        if 'target' in beat:
            problems.extend('glance ' + problem for problem in target_name_problems(beat['target'], opponent))
        if 'hold' in beat and not (integer(beat['hold']) and GLANCE_HOLD_TICKS[0] <= beat['hold'] <= GLANCE_HOLD_TICKS[1]):
            problems.append('glance hold must be an integer from ' + str(GLANCE_HOLD_TICKS[0]) + ' to ' + str(GLANCE_HOLD_TICKS[1]))
    if verb == 'track':
        problems.extend('track ' + problem for problem in pursuit_target_problems(beat, opponent, 'point'))
        if not lease_ticks(beat.get('ticks')):
            problems.append('track ticks must be an integer between ' + str(MIN_LEASE_TICKS) + ' and ' + str(MAX_LEASE_TICKS))
        if 'lag' in beat and not (integer(beat['lag']) and 1 <= beat['lag'] <= 20):
            problems.append('track lag must be an integer from 1 to 20')
        if 'offset' in beat and not vector(beat['offset']):
            problems.append('track offset must be [x, y, z]')
        if 'wait' in beat and not isinstance(beat['wait'], bool):
            problems.append('track wait must be true or false')
    if verb == 'idle' and not lease_ticks(beat.get('ticks')):
        problems.append('idle ticks must be an integer between ' + str(MIN_LEASE_TICKS) + ' and ' + str(MAX_LEASE_TICKS))
    if verb == 'watch':
        problems.extend('watch ' + problem for problem in pursuit_target_problems(beat, opponent, 'at'))
        if not (integer(beat.get('ticks')) and WATCH_TICKS[0] <= beat['ticks'] <= WATCH_TICKS[1]):
            problems.append('watch ticks must be an integer from ' + str(WATCH_TICKS[0]) + ' to ' + str(WATCH_TICKS[1]))
    if 'drift' in beat:
        if verb not in DRIFT_VERBS:
            problems.append('drift is only allowed on ' + ', '.join(sorted(DRIFT_VERBS)))
        elif not (number(beat['drift']) and 0 < beat['drift'] <= MAX_DRIFT):
            problems.append('drift must be a number above 0 and at most ' + format(MAX_DRIFT, 'g') + ' degrees')
    if verb == 'waitFor':
        problems.extend(wait_for_problems(beat, opponent))
    return problems


def wait_for_problems(beat: dict, opponent: bool) -> list[str]:
    conditions: list[str] = [name for name in ('near', 'crosshair', 'state') if name in beat]
    heard: bool = beat.get('sound') is not None or beat.get('particle') is not None
    if len(conditions) + heard != 1:
        return ['waitFor needs exactly one of a sound or particle, near, crosshair or state']
    if 'descending' in beat and (type(beat['descending']) is not bool or beat.get('crosshair') != 'entity'):
        return ['waitFor descending must be a boolean with crosshair entity']
    if 'near' in beat:
        near: object = beat['near']
        if not (isinstance(near, dict) and number(near.get('within')) and near['within'] > 0 and ('point' in near) != ('target' in near)):
            return ['waitFor near must be {"target": <target>, "within": <blocks>} or {"point": [x, y, z], "within": <blocks>}']
        if 'point' in near:
            return [] if vector(near['point']) else ['waitFor near point must be [x, y, z]']
        return ['waitFor near ' + problem for problem in target_name_problems(near['target'], opponent)]
    if 'crosshair' in beat and beat['crosshair'] not in CROSSHAIR_TARGETS:
        return ['waitFor crosshair must be ' + ' or '.join(CROSSHAIR_TARGETS)]
    if 'state' in beat and beat['state'] not in WAIT_STATES:
        return ['waitFor state must be ' + ', '.join(WAIT_STATES[:-1]) + ' or ' + WAIT_STATES[-1]]
    return []


def pursuit_target_problems(beat: dict, opponent: bool, point_field: str) -> list[str]:
    if (point_field in beat) == ('target' in beat):
        return ['needs either target or ' + point_field]
    if point_field in beat:
        return [] if vector(beat[point_field]) else [point_field + ' must be [x, y, z]']
    if beat['target'] == PROJECTILE:
        return []
    return target_name_problems(beat['target'], opponent)


def ui_beat_problems(verb: str, beat: dict) -> list[str]:
    problems: list[str] = []
    if verb in ('mark', 'keybind') and not non_empty(beat.get('name')):
        problems.append(verb + ' needs a name')
    if verb == 'chatVisibility' and beat.get('value') not in ('full', 'system', 'hidden'):
        problems.append('chatVisibility needs value full, system or hidden')
    if verb == 'chat' and not non_empty(beat.get('text')):
        problems.append('chat needs text')
    if verb == 'point':
        problems.extend('point ' + problem for problem in target_problems(beat))
        problems.extend(ticks_problems('point', beat))
    if verb == 'mouse':
        if str(beat.get('action', 'click')) not in MOUSE_ACTIONS:
            problems.append('mouse action must be ' + ', '.join(MOUSE_ACTIONS[:-1]) + ' or ' + MOUSE_ACTIONS[-1])
        problems.extend(button_problems('mouse', beat))
    if verb == 'hold':
        if not lease_ticks(beat.get('ticks')):
            problems.append('hold ticks must be an integer between ' + str(MIN_LEASE_TICKS) + ' and ' + str(MAX_LEASE_TICKS))
        problems.extend(button_problems('hold', beat))
    if verb == 'screenKey' and not non_empty(beat.get('key')):
        problems.append('screenKey needs a key')
    if verb == 'screenKey' and 'mods' in beat and not (isinstance(beat['mods'], list) and set(beat['mods']) <= SCREEN_MODS):
        problems.append('screenKey mods must be a list of ' + ', '.join(sorted(SCREEN_MODS)))
    if verb == 'scroll' and not number(beat.get('amount')):
        problems.append('scroll amount must be a number')
    if verb == 'waitUi':
        closed: bool = beat.get('closed') is True
        if closed == ('screen' in beat or 'toast' in beat or any(key in beat for key in WIDGET_KEYS)):
            problems.append('waitUi needs a screen, widget, widgetPrefix, label or toast, or closed: true on its own')
        if 'toast' in beat and not non_empty(beat['toast']):
            problems.append('waitUi toast must name a kind')
        if 'closed' in beat and beat['closed'] is not True:
            problems.append('waitUi closed must be true')
        if 'timeout' in beat and not (integer(beat['timeout']) and beat['timeout'] >= 1):
            problems.append('waitUi timeout must be an integer of at least 1')
    if verb == 'drag':
        problems.extend(drag_problems(beat))
    return problems


def drag_problems(beat: dict) -> list[str]:
    problems: list[str] = []
    for end in ('from', 'to'):
        spec: object = beat.get(end)
        if end == 'to' and 'toOffset' in beat:
            if spec is not None:
                problems.append('drag takes either to or toOffset, not both')
            offset: object = beat['toOffset']
            if not (isinstance(offset, list) and len(offset) == 2 and all(number(item) for item in offset)):
                problems.append('drag toOffset must be [dx, dy]')
        elif not isinstance(spec, dict):
            problems.append('drag needs ' + end + (' or toOffset' if end == 'to' else '') + ' as an object')
        else:
            problems.extend('drag ' + end + ' ' + problem for problem in target_problems(spec))
    problems.extend(ticks_problems('drag', beat))
    problems.extend(button_problems('drag', beat))
    return problems


def target_problems(spec: dict) -> list[str]:
    if 'containerSlot' in spec:
        if not integer(spec['containerSlot']) or spec['containerSlot'] < 0:
            return ['needs a nonnegative container slot index']
        if any(key in spec for key in (*WIDGET_KEYS, 'x', 'y')):
            return ['cannot combine a container slot with coordinates or a widget']
        return []
    if 'x' in spec or 'y' in spec:
        return [] if number(spec.get('x')) and number(spec.get('y')) else ['needs numeric x and y']
    if any(non_empty(spec.get(key)) for key in WIDGET_KEYS):
        return []
    return ['needs x and y or one of widget, widgetPrefix, label']


def ticks_problems(verb: str, beat: dict) -> list[str]:
    if 'ticks' in beat and not lease_ticks(beat['ticks']):
        return [verb + ' ticks must be an integer between ' + str(MIN_LEASE_TICKS) + ' and ' + str(MAX_LEASE_TICKS)]
    return []


def button_problems(verb: str, beat: dict) -> list[str]:
    if 'button' in beat and not (integer(beat['button']) and beat['button'] in WINDOW_BUTTONS):
        return [verb + ' button must be 0 or 1']
    return []


def non_empty(value: object) -> bool:
    return isinstance(value, str) and bool(value.strip())


def role_problems(verb: str, role: object, opponent: bool) -> list[str]:
    if role != OPPONENT:
        return ['actor must be ' + OPPONENT + ', not ' + str(role)]
    if verb not in OPPONENT_VERBS:
        return [verb + ' cannot target the opponent']
    return [] if opponent else ['targets the opponent, but ' + OPPONENT_MISSING]


def window_problems(beat: dict) -> list[str]:
    action: object = beat.get('action')
    if not isinstance(action, str) or action not in WINDOW_ACTIONS:
        return ['window action must be ' + ', '.join(WINDOW_ACTIONS[:-1]) + ' or ' + WINDOW_ACTIONS[-1] + ', not ' + str(action)]
    if action == 'button':
        return [] if integer(beat.get('index')) and beat['index'] >= 0 else ['window button needs a control index of at least 0']
    if action == 'recipe':
        name: object = beat.get('name')
        return [] if isinstance(name, str) and 1 <= len(name.strip()) <= 50 else ['window recipe needs an item name of 1 to 50 characters']
    if action not in WINDOW_SLOT_ACTIONS:
        return ['window ' + action + ' takes no slot or button'] if 'slot' in beat or 'button' in beat else []
    problems: list[str] = []
    if not (integer(beat.get('slot')) and beat['slot'] >= 0):
        problems.append('window ' + action + ' needs a slot index of at least 0')
    if 'button' in beat and not (integer(beat['button']) and beat['button'] in WINDOW_BUTTONS):
        problems.append('window button must be 0 or 1')
    return problems


def integer(value: object) -> bool:
    return isinstance(value, int) and not isinstance(value, bool)


def lease_ticks(value: object) -> bool:
    return integer(value) and MIN_LEASE_TICKS <= value <= MAX_LEASE_TICKS


def hotbar_index(value: object) -> bool:
    return integer(value) and 0 <= value < HOTBAR_SLOTS


def anvil_name(value: object) -> bool:
    return isinstance(value, str) and 1 <= len(value) <= MAX_ANVIL_NAME
