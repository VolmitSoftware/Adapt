"""Drive the studio scenarios through an already connected hidden 26.4 test client.

The file transport uses one private directory per client. It never starts a listener.
"""
from __future__ import annotations

import json
import math
import random
import re
import shutil
import time
from collections.abc import Callable
from contextlib import ExitStack
from pathlib import Path

import assertions
import beats
import evidence
import choreography
import manifest
import record_phase


KEYBIND_DEFAULTS: dict[str, tuple[str, tuple[str, ...]]] = {'key.adapt.open_skills': ('slash', ('shift',))}


def wait_for_clear_hud(bridge: beats.BridgeClient, wait: record_phase.TickWaiter) -> None:
    """Wait off camera for setup awards to finish animating, including awards still in the queue."""
    for attempt in range(61):
        model: dict = beats.hud_model(beats.ui_tree(bridge))
        if not model.get('toasts') and not model.get('toastsQueued'):
            return
        if attempt < 60:
            wait.fresh(4)
    raise beats.BeatTimeout('Setup notifications still on the HUD after 12 seconds')


class HiddenClient:
    keybinds: dict[str, tuple[str, tuple[str, ...]]] = KEYBIND_DEFAULTS

    def __init__(self, mailbox: Path, *, modded: bool = True):
        self.modded = modded
        self.mailbox = mailbox.resolve()
        self.last_tick: int | None = None
        self.last_reply: float = 0

    def send(self, operation: str, **fields: object) -> dict:
        command = self.mailbox / 'command.json'
        result = self.mailbox / 'result.json'
        if command.exists() or result.exists():
            raise RuntimeError('Another command or unread reply is already present')
        pending = command.with_suffix('.tmp')
        pending.write_text(json.dumps(dict(op=operation, **fields)))
        pending.replace(command)
        deadline = time.monotonic() + 35
        while not result.is_file():
            if time.monotonic() >= deadline:
                raise TimeoutError(operation)
            time.sleep(0.003)
        response = json.loads(result.read_text())
        result.unlink()
        if 'error' in response:
            raise RuntimeError(response['error'])
        self.last_tick = response.get('ticks')
        self.last_reply = time.monotonic()
        return response

    def beat_clock(self) -> int:
        """Use the tick from a just-completed command for diagnostics, never to poll for a future event."""
        if self.last_tick is not None and time.monotonic() - self.last_reply < 0.015:
            return self.last_tick
        return int(self.state()['ticks'])

    def state(self) -> dict:
        state = self.send('state').copy()
        window = state['window']
        if any(window[k] for k in ('visible', 'focused', 'cursorDisabled')) or state['audio']['loudestCategory'] != 0:
            raise RuntimeError('Hidden or silent client contract violated')
        player = state['player']
        if not player['connected']:
            raise RuntimeError('Test client disconnected')
        state['events'] = state['events'].get('effects', [])
        state['position'] = player
        state['cursor'] = dict(x=window['cursorX'], y=window['cursorY'])
        screen = state['screen']
        if screen and 'slots' in screen:
            slots = [dict(slot, screenX=slot['x'], screenY=slot['y']) for slot in screen['slots']]
            controls = []
            if screen.get('class', '').endswith('.EnchantmentScreen'):
                controls = [dict(index=i, screenX=screen['left'] + 114, screenY=screen['top'] + 23 + 19 * i)
                            for i in range(3)]
            elif screen.get('class', '').endswith('.StonecutterScreen') and any(
                    slot['index'] == 0 and slot.get('item') == 'minecraft:stone' for slot in slots):
                # The first stone recipe starts at (52, 14) in the 26.4 panel.
                controls = [dict(index=0, screenX=screen['left'] + 60, screenY=screen['top'] + 23)]
            state['container'] = dict(screen, slots=slots, id=screen['containerId'], controls=controls)
        return state

    def command(self, operation: str, **values: object) -> dict:
        if operation == 'ui':
            state = self.state()
            tree = state.get('uiTree') or {}
            screen = state.get('screen') or {}
            # A skinned container publishes its bounds through ScreenInfo, outside KitScreen's probe.
            if screen.get('class') == 'art.arcane.adapt.client.skin.SkinScreen' and screen.get('skin'):
                hidden = set(screen['skin'].get('hidden', []))
                widgets = [dict(id='slot-' + str(slot['index']), label=slot.get('name', ''),
                                x=slot['x'] - 8, y=slot['y'] - 8, w=16, h=16)
                           for slot in screen['slots'] if slot['index'] not in hidden]
                tree = dict(tree, screen='panel', title=screen['title'], widgets=widgets)
            return {'ui': tree}
        if operation == 'mouse':
            button = ('left', 'right', 'middle')[int(values['button'])]
            action = values['action']
            return self.send('click' if action == 'click' else 'mouse-' + action,
                             button=button, **self.state()['cursor'])
        if operation == 'chat':
            return self.send('command', command=values['command'])
        if operation == 'keybind':
            # The bridge presses keys, not bindings; send the binding's default key (AdaptKey).
            default = self.keybinds.get(str(values['name']))
            if default is None:
                raise ValueError('Binding ' + str(values['name']) + ' has no default key to press')
            return self.send('key', name=default[0], mods=list(default[1]))
        if operation == 'keys':
            ticks = int(values.pop('leaseTicks'))
            extra = {name: values.pop(name) for name in ('human', 'stopNear') if name in values}
            for action, key in (('swapHands', 'f'), ('inventory', 'e'), ('drop', 'q')):
                if values.pop(action, False):
                    self.send('key', name=key)
            if 'shift' in values:
                values['sneak'] = values.pop('shift')
            return self.send('keys', keys=values, ticks=ticks, **extra)
        if operation == 'click':
            key = values['key']
            if key in ('use', 'attack'):
                return self.send('press-action', action=key)
            return self.send('key', name={'swapHands': 'f', 'inventory': 'e', 'drop': 'q'}[key])
        if operation == 'slot':
            return self.send('key', name=str(int(values['index']) + 1))
        if operation == 'cursor':
            if 'ticks' in values:
                return self.send('mouse-move', x=values['x'], y=values['y'], ticks=int(values['ticks']))
            return self.send('mouse-move', x=values['x'], y=values['y'])
        if operation == 'screen-key':
            return self.send('key', name=values['key'], action=values.get('action', 'tap'), mods=list(values.get('mods', [])))
        if operation == 'anvil-name':
            screen = self.state().get('screen') or {}
            if not screen.get('class', '').endswith('.AnvilScreen'):
                raise RuntimeError('Renaming requires an open anvil')
            self.send('key', name='a', mods=['control'])
            return self.send('type', text=values['text'])
        if operation == 'window':
            action = values['action']
            if action == 'list':
                return self.state()
            if action == 'close':
                return self.send('key', name='escape')
            if action == 'drop':
                return self.send('key', name='q')
            if action in ('click', 'shift', 'button'):
                state = self.state()
                if state.get('container', {}).get('id') != values['containerId']:
                    raise RuntimeError('Container changed while moving to a slot')
                return self.send('click', **state['cursor'], button='right' if values.get('button') else 'left',
                                 mods=['shift'] if action == 'shift' else [])
            raise ValueError('Unsupported window action ' + str(action))
        return self.send(operation, **values)


def observation_value(check: dict, events: list[dict], marks: dict[str, int]) -> int | float | str:
    """Read a transient event on the client clock, counting distinct entities and block positions."""
    for boundary in ('since', 'until', 'at'):
        if boundary in check and check[boundary] not in marks:
            raise ValueError('Missing observation mark ' + check[boundary])
    first = marks[check['since']] if 'since' in check else 0
    last = min((marks[check[key]] for key in ('at', 'until') if key in check), default=float('inf'))
    observed = [e for e in events if first <= e['tick'] <= last]
    path = check['path']
    if path == ['glowSeen']:
        return max((e['value'] for e in observed if e['type'] == 'lit'), default=0)
    if path == ['chatSeen']:
        return ','.join(e['name'] for e in observed if e['type'] == 'chat')
    _, kind, name = path
    if kind == 'actionbar':
        # The scenario's underscores stand for spaces. Keep punctuation, word order and complete words.
        def words(text: str) -> str:
            return re.sub(r'\s+', ' ', re.sub(r'§[0-9a-fk-orx]', '', text, flags=re.IGNORECASE).replace('_', ' ')).casefold()
        if not words(name).strip():
            raise ValueError('An action bar observation requires visible text')
        expected = re.compile(r'(?<!\w)' + re.escape(words(name)) + (r'(?!\w)' if words(name)[-1].isalnum() else ''))
        return sum(1 for e in observed if e['type'] == kind and expected.search(words(e['name'])))
    if kind == 'body':
        return len({e['value'] for e in observed if e['type'] == 'body' and e['name'] == name})
    if kind == 'flag' and name == 'glow':
        return len({e['value'] for e in observed if e['type'] == 'glow'
                    and ('who' not in check or e['name'] == check['who'])})
    if kind == 'velocity' and name == 'mob':
        # The braced shot scenario measures the launch vector of the arrow.
        return max((e['value'] for e in observed if e['type'] == 'velocity' and e['name'] == 'arrow'), default=0)
    if kind not in ('spawn', 'block', 'sound', 'particle'):
        raise ValueError('Unknown client observation ' + str(path))
    identifier = name if ':' in name else 'minecraft:' + name
    hits = [e for e in observed if e['type'] == kind and e['name'] == identifier]
    if kind == 'particle':
        return len({e['tick'] for e in hits})
    return len(hits) if kind == 'sound' else len({e['value'] for e in hits})


CAPTURE_FPS = 60
CAPTURE_WIDTH = 1920
CAPTURE_HEIGHT = 1080
CAPTURE_FILE = 'take.mp4'
# Each client's mouse sensitivity, seeded per take: one count turns 0.05 to 0.12 deg (0.15 at the game's default 0.5), so
# slow drift and pursuit do not step in visible 0.15 deg stairs.
SENSITIVITY = (0.25, 0.45)
# Teleport acknowledgement can precede the first entity render by several ticks.
# Let the spectator load the surroundings before releasing the walk-ins.
OBSERVER_SETTLE_TICKS = 24
# The observer has landed once its eye is this near the teleport pose; it gives up after OBSERVER_LAND_TICKS.
OBSERVER_LAND_BLOCKS = 0.05
OBSERVER_LAND_TICKS = 40
ACTOR_HEIGHT = 1.8
# The first action comes a seeded 0.2 to 0.3 s into the clip, so no two clips open on the same rhythm. The round trips
# between the capture's first tick and the first beat add 4 to 8 ticks on a loaded host, and the first input must land
# by tick 15 (realism.FIRST_INPUT).
LEAD_IN_TICKS = (4, 6)
# The clip ends a seeded 0.65 to 1.1 s after the `settled` mark: the camera's capture stops on that tick itself
# (`record-until`), so the stop round trips never add a still tail.
TAIL_AFTER_SETTLED = (13, 22)
# Ticks between the end of one in-frame sample and the start of the next. A sample costs several ticks of round trips on
# a loaded host, so spacing from its start would sample without pause and stall every beat after the result.
SERIES_TICKS = 8
# Things a resting hand drifts its gaze to: the hand and the HUD are view offsets (yaw, pitch) below and right of centre.
INTEREST_VIEW = {'hand': (6.0, 12.0), 'hud': (0.0, 9.0)}
DEFAULT_INTEREST = ('subject',)
# The observer is a second person filming: a front three-quarter view (the camera 30 to 45 degrees off straight ahead
# of the actor, looking back at them) at a distance where the actor stands 30 to 45 percent of the frame height (the
# seeded share stays inside that), standing eye height, further out until the actor, the subject and `camera.fit` round
# it sit inside the frame margins. A subject further off than FAR_SUBJECT (an arrow's target) is shot over the
# shoulder instead, 140 to 160 degrees round, so the line from the actor to it runs into the frame.
DEFAULT_FOV = 70.0
FRAME_ASPECT = CAPTURE_WIDTH / CAPTURE_HEIGHT
ACTOR_SHARE = (0.33, 0.42)
FRONT_ANGLE = (30.0, 45.0)
REAR_ANGLE = (140.0, 160.0)
FAR_SUBJECT = 4.5
FRAME_MARGIN = 0.08
FIT_STEP = 0.25
# The lens stands 4 to 6 blocks from the actor (lead notes, 2026-12-17): further off the actor is a small figure.
FIT_NEAR = 4.0
FIT_REACH = 6.0
OPERATOR_EYE = (1.5, 1.85)
# Once the actor is this near the planned stand, the operator steps in or back to keep the planned distance.
DOLLY_FROM = 3.0
# Candidate spots tried in order until one sees the actor and the subject: the planned bearing, its mirror, both turned
# further round, then the first two further out and higher.
SIGHT_BEARINGS = (0.0, None, 15.0, -15.0)
SIGHT_FURTHER = 1.3
SIGHT_HIGHER = 1.0
# A camera whose line to the actor a walk-in crosses on its way in (closer than this, in blocks) is the last resort.
SIGHT_PATH_CLEAR = 1.0
# The last blocks of a walk-in's path, where it meets the actor, do not count as crossing.
SIGHT_PATH_SPARE = 1.0
# Nor may a walk-in pass this near the lens itself: one walking by from behind the camera fills the foreground.
SIGHT_LENS_CLEAR = 3.0
# A person filming does not stand with a block right in front of the lens: no solid block (dressing, a tree trunk, a
# rise in the ground) may stand within this many blocks of the lens inside the view, above the ground at its feet.
# Grass and flowers have no collision shape and do not count. The bridge counts a hit within half a block of a probe
# point as reaching it, so probes go out that much further.
FOREGROUND_CLEAR = 2.0
FOREGROUND_ALLOWANCE = 0.5
FOREGROUND_COLUMNS = (0.1, 0.3, 0.5, 0.7, 0.9)
FOREGROUND_ROWS = (0.1, 0.37, 0.63, 0.9)
# Score lost by a spot whose probes are all blocked; a spot losing any is never taken while another candidate is left.
FOREGROUND_WEIGHT = 2.0
WALK_IN_TAG = 'adaptqa_walkin'
ENTITY_LIST = re.compile(r'ADAPT_QA DEMO ENTITY count=\d+ (\[.*\])', re.DOTALL)
SIGHT_SETTLE_TICKS = 2
# The observer bridge films (deadzone, lagged pursuit, catch-up with a framing miss, reframe) every rendered frame; the
# operator only hands it the anchors. `lag` is how many ticks the person's read of the action trails it.
OPERATOR_LAG = (9, 14)
# The small miss of the camera's opening aim (deg).
OPERATOR_FRAMING_ERROR = (0.5, 2.0)
# A walk-in subject not yet in the world is looked up again this often; the camera frames the actor meanwhile.
SUBJECT_RETRY_TICKS = 5
# A melee subject further than this from the actor is still walking in: the operator frames the spot at sword reach.
MELEE_FRAME_BLOCKS = 4.0
FOLLOW_DEADBAND = 1.5
# Blocks a glide still covers per block-per-tick of speed: 0.91 / (1 - 0.91).
FOLLOW_GLIDE = 10.0
# Short pulses: a 6-tick lease built enough speed to coast 3 blocks past the spot and the camera swung back and forth.
FOLLOW_PULSE_TICKS = 2
FOLLOW_STEP_TICKS = 5


def forward(yaw: float) -> tuple[float, float]:
    """The horizontal unit vector a Minecraft yaw faces."""
    return -math.sin(math.radians(yaw)), math.cos(math.radians(yaw))


def midpoint(actor: tuple[float, float, float], subject: tuple[float, float, float]) -> tuple[float, float, float]:
    return (actor[0] + subject[0]) / 2, (actor[1] + beats.ENTITY_CENTRE + subject[1]) / 2, (actor[2] + subject[2]) / 2


def view_axes(yaw: float, pitch: float) -> tuple[tuple[float, float, float], ...]:
    """Forward, right and up unit vectors of a Minecraft view."""
    y, p = math.radians(yaw), math.radians(pitch)
    ahead = (-math.sin(y) * math.cos(p), -math.sin(p), math.cos(y) * math.cos(p))
    right = (-math.cos(y), 0.0, -math.sin(y))
    up = (-math.sin(y) * math.sin(p), math.cos(p), math.cos(y) * math.sin(p))
    return ahead, right, up


def screen_point(eye: tuple[float, float, float], yaw: float, pitch: float, point: tuple[float, float, float], fov: float) -> tuple[float, float] | None:
    """Where `point` lands in the frame (u, v in 0..1) from a pinhole camera, or None behind it."""
    ahead, right, up = view_axes(yaw, pitch)
    offset = tuple(point[i] - eye[i] for i in range(3))
    depth = sum(offset[i] * ahead[i] for i in range(3))
    if depth <= 0.05:
        return None
    half_v = math.tan(math.radians(fov) / 2.0)
    side = sum(offset[i] * right[i] for i in range(3)) / depth
    rise = sum(offset[i] * up[i] for i in range(3)) / depth
    return 0.5 + side / (2.0 * half_v * FRAME_ASPECT), 0.5 - rise / (2.0 * half_v)


def foreground_probes(eye: tuple[float, float, float], yaw: float, pitch: float, fov: float) -> list[tuple[float, float, float]]:
    """Points spread over the frame, each FOREGROUND_CLEAR plus the bridge allowance out from the lens along its ray, a ray
    that reaches the feet of a person standing at the lens first stopping there. The bridge reports a probe hidden when a
    solid block stands between it and the lens: in the near foreground and above the ground the operator stands on."""
    ahead, right, up = view_axes(yaw, pitch)
    half_v: float = math.tan(math.radians(fov) / 2.0)
    feet: float = eye[1] - manifest.PLAYER_EYE_HEIGHT
    reach: float = FOREGROUND_CLEAR + FOREGROUND_ALLOWANCE
    probes: list[tuple[float, float, float]] = []
    for v in FOREGROUND_ROWS:
        for u in FOREGROUND_COLUMNS:
            side: float = (u - 0.5) * 2.0 * half_v * FRAME_ASPECT
            rise: float = (0.5 - v) * 2.0 * half_v
            ray: tuple[float, ...] = tuple(ahead[i] + side * right[i] + rise * up[i] for i in range(3))
            norm: float = math.sqrt(sum(part * part for part in ray))
            unit: tuple[float, ...] = tuple(part / norm for part in ray)
            length: float = reach if unit[1] >= 0 else min(reach, (feet - eye[1]) / unit[1])
            probes.append((eye[0] + unit[0] * length, eye[1] + unit[1] * length, eye[2] + unit[2] * length))
    return probes


def radius_points(subject: tuple[float, float, float], fit: float, yaw: float, pitch: float) -> list[tuple[float, float, float]]:
    """The subject plus and minus `fit` along the camera's right and up axes."""
    if fit <= 0:
        return []
    _, right, up = view_axes(yaw, pitch)
    return [tuple(subject[i] + sign * fit * axis[i] for i in range(3)) for axis in (right, up) for sign in (-1.0, 1.0)]


def fit_points(stand: tuple[float, float, float], subject: tuple[float, float, float], fit: float,
               yaw: float, pitch: float) -> list[tuple[float, float, float]]:
    """What must stay in frame: the actor's feet and head, the subject and its `fit` radius."""
    return [stand, (stand[0], stand[1] + ACTOR_HEIGHT, stand[2]), subject] + radius_points(subject, fit, yaw, pitch)


def operator_pose(stand: tuple[float, float, float], facing: float, subject: tuple[float, float, float], rng: random.Random, fit: float = 0.0,
                  angle: float | None = None, fov: float = DEFAULT_FOV) -> dict:
    """Where a person filming stands for the trigger: `angle` degrees round from straight ahead of the actor at `stand`
    facing `facing` (seeded front three-quarter when None, over the shoulder for a far subject), far enough that the
    actor fills a seeded 33 to 42 percent of the frame height and that the actor, the subject and `fit` blocks round the
    subject stay inside the frame margins, always FIT_NEAR to FIT_REACH blocks off; eye height of a standing person;
    aimed at the midpoint of actor and subject."""
    half = math.tan(math.radians(fov) / 2.0)
    share = rng.uniform(*ACTOR_SHARE)
    side = rng.choice((-1.0, 1.0))
    far = math.hypot(subject[0] - stand[0], subject[2] - stand[2]) > FAR_SUBJECT
    bearing = rng.uniform(*(REAR_ANGLE if far else FRONT_ANGLE)) * side if angle is None else angle
    rise = rng.uniform(*OPERATOR_EYE) + min(2.0, 0.25 * fit)
    centre = midpoint(stand, subject)
    distance = min(FIT_REACH, max(FIT_NEAR, ACTOR_HEIGHT / (share * 2.0 * half)))
    dx, dz = forward(facing + bearing)
    while True:
        eye = (stand[0] + dx * distance, stand[1] + rise, stand[2] + dz * distance)
        yaw, pitch = beats.look_angles(eye, centre)
        spots = [screen_point(eye, yaw, pitch, point, fov) for point in fit_points(stand, subject, fit, yaw, pitch)]
        inside = all(spot is not None and FRAME_MARGIN <= spot[0] <= 1.0 - FRAME_MARGIN and FRAME_MARGIN <= spot[1] <= 1.0 - FRAME_MARGIN
                     for spot in spots)
        if inside or distance >= FIT_REACH:
            break
        distance += FIT_STEP
    return dict(x=eye[0], y=eye[1], z=eye[2], yaw=yaw, pitch=pitch, bearing=bearing, distance=distance, share=share)


def sight_candidates(stand: tuple[float, float, float], facing: float, subject: tuple[float, float, float], rng: random.Random, fit: float,
                     angle: float | None, fov: float) -> list[dict]:
    """The planned spot and the fallbacks the sightline check walks through, all from the one seeded plan."""
    planned = operator_pose(stand, facing, subject, random.Random(rng.getrandbits(63)), fit, angle, fov)
    poses = []
    for turn in SIGHT_BEARINGS:
        # The turns are away from straight ahead (positive) and toward it (negative), on the side the plan is on.
        bearing = -planned['bearing'] if turn is None else planned['bearing'] + turn * math.copysign(1.0, planned['bearing'])
        # Turned round past the over-the-shoulder range, the lens would film the back of the actor's head.
        limit: float = max(REAR_ANGLE[1], abs(planned['bearing']))
        bearing = max(-limit, min(limit, bearing))
        poses.append(dict(planned, **placed(stand, subject, facing, bearing, planned['distance'], planned['y'] - stand[1])))
    for pose in poses[:2]:
        poses.append(dict(pose, **placed(stand, subject, facing, pose['bearing'], min(FIT_REACH, pose['distance'] * SIGHT_FURTHER),
                                         pose['y'] - stand[1] + SIGHT_HIGHER)))
    if fit > 0:
        # A front view can put the subject several blocks closer to the lens than the actor. Try the back
        # quarters at the same filming distance before sacrificing any of the requested area.
        for bearing in (112.0, -112.0, 136.0, -136.0):
            poses.append(dict(planned, **placed(stand, subject, facing, bearing, FIT_REACH, planned['y'] - stand[1])))

        def frame_margin(pose: dict) -> float:
            eye = (pose['x'], pose['y'], pose['z'])
            points = fit_points(stand, subject, fit, pose['yaw'], pose['pitch'])
            margin = 0.5
            for point in points:
                spot = screen_point(eye, pose['yaw'], pose['pitch'], point, fov)
                if spot is None:
                    return -1.0
                u, v = spot
                margin = min(margin, u, 1 - u, v, 1 - v)
            # Preserve the requested angle when more than one angle leaves room for hand movement.
            return min(margin, FRAME_MARGIN + 0.04)

        poses.sort(key=frame_margin, reverse=True)
    return poses


def placed(stand: tuple[float, float, float], subject: tuple[float, float, float], facing: float, bearing: float, distance: float, rise: float) -> dict:
    dx, dz = forward(facing + bearing)
    eye = (stand[0] + dx * distance, stand[1] + rise, stand[2] + dz * distance)
    yaw, pitch = beats.look_angles(eye, midpoint(stand, subject))
    return dict(x=eye[0], y=eye[1], z=eye[2], yaw=yaw, pitch=pitch, bearing=bearing, distance=distance)


def composed_shots(poses: list[dict], stand: tuple[float, float, float], subject: tuple[float, float, float],
                   facing: float, fov: float, radius: float, height: float) -> list[dict]:
    """Choose the closest clear composition that fits the action and keeps its subject legible.

    The same point can be nearer or farther from the lens than the player. A distance measured
    from the player alone misses the requested radius on near shots and loses small subjects on
    far shots. Compare projections from several bearings before moving the observer in the world.
    """
    if radius <= 0.0 or not poses:
        return poses
    half = math.tan(math.radians(fov) / 2.0)
    preferred = poses[0]
    bearing = float(preferred['bearing'])
    half_height = height / 2.0
    x, y, z = subject
    bottom, top = (x, y - half_height, z), (x, y + half_height, z)
    feet, head = stand, (stand[0], stand[1] + ACTOR_HEIGHT, stand[2])

    def rank(pose: dict) -> tuple[float, ...]:
        eye = pose['x'], pose['y'], pose['z']
        forward_axis, side, up = view_axes(pose['yaw'], pose['pitch'])

        def project(point: tuple[float, float, float]) -> tuple[float, float, float]:
            a, b, c = point[0] - eye[0], point[1] - eye[1], point[2] - eye[2]
            depth = a * forward_axis[0] + b * forward_axis[1] + c * forward_axis[2]
            if depth <= 0.05:
                return -10.0, -10.0, 0.05
            scale = 0.5 / (depth * half)
            return (0.5 + scale * (a * side[0] + b * side[1] + c * side[2]) / FRAME_ASPECT,
                    0.5 - scale * (a * up[0] + b * up[1] + c * up[2]), depth)

        u, v, depth = project(subject)
        span = abs(project(bottom)[1] - project(top)[1])
        actor_low, actor_high = project(feet), project(head)
        actor_span = abs(actor_low[1] - actor_high[1])
        actor_margin = min(min(a, 1 - a, b, 1 - b) for a, b, _ in (actor_low, actor_high))
        extent = radius / (2 * half * depth)
        margin = min(min(u, 1.0 - u) - extent / FRAME_ASPECT, min(v, 1.0 - v) - extent)
        readable = min(u, 1.0 - u, v, 1.0 - v)
        # Reserve a small margin for hand motion. An infeasible composition stays a
        # failure in the independent in-game check and must be re-staged.
        miss = (max(0.0, 0.035 - margin) + max(0.0, 0.04 - actor_margin)
                + max(0.0, 0.205 - readable) + 2 * max(0.0, 0.097 - span) + max(0.0, span - 0.59))
        room = (2 * max(0.0, 0.082 - margin) + max(0.0, 0.095 - actor_margin)
                + 2 * max(0.0, 0.121 - span) + max(0.0, span - 0.50))
        offset = abs(beats.wrap_degrees(pose['bearing'] - bearing))
        # Avoid placing the player's body directly over another subject.
        overlap = max(0.0, 0.065 - abs(actor_low[0] - u)) if beats.horizontal(stand, subject) > 1.5 else 0.0
        preference = (abs(actor_span - 0.335) * 0.65 + abs(span - min(0.31, height * 0.165)) * 0.4
                      + 0.0004 * offset + 2.0 * overlap)
        return miss, room, preference

    reach = beats.horizontal(stand, subject)
    # Only widen beyond the usual standing distance for a requested area of effect.
    furthest = min(30.0, max(FIT_REACH, radius / (half * 0.82) + reach + 0.75))
    first_side = math.copysign(1.0, bearing)
    rise = preferred['y'] - stand[1]
    options: list[dict] = list(poses)
    bearings = [bearing, *(first_side * value for value in (35.0, 55.0, 72.0, 90.0, 108.0, 125.0, 145.0, 158.0))]
    for angle in dict.fromkeys(bearings):
        # Sample in depth round the desired subject size, where a small change matters.
        offset = math.cos(math.radians(angle)) * reach
        near = min(furthest, max(FIT_NEAR, radius / (half * 0.96) - reach))
        distances = {near, FIT_NEAR, FIT_REACH}
        for centre_depth in (radius / (half * 0.90), radius / (half * 0.82), height / (2 * half * 0.14)):
            across = max(0.0, reach * reach - offset * offset)
            base = math.sqrt(max(0.0, centre_depth * centre_depth - across)) + offset
            for shift in (-0.5, -0.25, 0.0, 0.25, 0.5, 1.0):
                distances.add(max(FIT_NEAR, min(furthest, base + shift)))
        for distance in sorted(distances):
            options.append(dict(preferred, **placed(stand, subject, facing, angle, distance, rise)))
    # Adjacent steps on the same line tend to share the same obstruction. Try the
    # opposite shoulder before another step along that line.
    result: list[dict] = []
    for pose in sorted(options, key=rank):
        if any(abs(beats.wrap_degrees(pose['bearing'] - p['bearing'])) < 13
               and abs(pose['distance'] - p['distance']) < 1.25 for p in result):
            continue
        result.append(pose)
        if pose['bearing'] != 0.0:
            mirror = placed(stand, subject, facing, -pose['bearing'], pose['distance'], pose['y'] - stand[1])
            result.append(dict(pose, **mirror))
        if len(result) >= len(poses):
            break
    return result


def trigger_stand(entry: choreography.Entry, origin: tuple[float, float, float], here: tuple[float, float, float], yaw: float,
                  subject: tuple[float, float, float] | None) -> tuple[tuple[float, float, float], float]:
    """Where the actor will stand and face at the trigger, read from the beats before the `trigger` mark: approaches
    move the stand, turns change the facing, and a point subject more than a block away is what the actor faces."""
    stand = here
    facing = yaw
    for beat in entry.beats:
        verb = beat.get('verb')
        if verb == 'mark' and beat.get('name') == beats.TRIGGER_MARK:
            break
        if beat.get('actor') == choreography.OPPONENT:
            continue
        if verb == 'approach' and 'to' in beat:
            goal = beats.origin_point(origin, beat['to'])
            stop = float(beat.get('stop', beats.APPROACH_STOP))
            span = beats.horizontal(stand, goal)
            if span > stop:
                share = (span - stop) / span
                facing = beats.heading_to(stand, goal)
                stand = (stand[0] + (goal[0] - stand[0]) * share, stand[1], stand[2] + (goal[2] - stand[2]) * share)
            if isinstance(beat.get('face'), list):
                facing = beats.heading_to(stand, beats.origin_point(origin, beat['face']))
        elif verb == 'lookAt' and beats.horizontal(stand, beats.origin_point(origin, beat['offset'])) > 0.5:
            facing = beats.heading_to(stand, beats.origin_point(origin, beat['offset']))
        elif verb == 'look':
            facing = float(beat['yaw'])
    if subject is not None and beats.horizontal(stand, subject) > 1.0:
        facing = beats.heading_to(stand, subject)
    return stand, facing


def segment_gap(a: tuple[float, float], b: tuple[float, float], c: tuple[float, float], d: tuple[float, float]) -> float:
    """The least horizontal distance between segment a-b and segment c-d."""
    def side(p: tuple[float, float], q: tuple[float, float], r: tuple[float, float]) -> float:
        return (q[0] - p[0]) * (r[1] - p[1]) - (q[1] - p[1]) * (r[0] - p[0])

    def to_segment(p: tuple[float, float], q: tuple[float, float], r: tuple[float, float]) -> float:
        span = (r[0] - q[0]) ** 2 + (r[1] - q[1]) ** 2
        share = 0.0 if span == 0 else max(0.0, min(1.0, ((p[0] - q[0]) * (r[0] - q[0]) + (p[1] - q[1]) * (r[1] - q[1])) / span))
        return math.hypot(p[0] - q[0] - share * (r[0] - q[0]), p[1] - q[1] - share * (r[1] - q[1]))

    if side(a, b, c) * side(a, b, d) < 0 and side(c, d, a) * side(c, d, b) < 0:
        return 0.0
    return min(to_segment(a, c, d), to_segment(b, c, d), to_segment(c, a, b), to_segment(d, a, b))


def path_crosses_sight(eye: tuple[float, float, float], body: tuple[float, float, float],
                       path: tuple[tuple[float, float, float], tuple[float, float, float]]) -> bool:
    """Whether a mob walking `path` passes between the lens and the actor's body or close by the lens, its own last
    stretch beside the actor left out (the fight is in front of the actor, not in front of the lens)."""
    start, end = path
    span = math.hypot(end[0] - start[0], end[2] - start[2])
    if span <= SIGHT_PATH_SPARE:
        return False
    share = (span - SIGHT_PATH_SPARE) / span
    stop = (start[0] + (end[0] - start[0]) * share, start[2] + (end[2] - start[2]) * share)
    lens = (eye[0], eye[2])
    return segment_gap(lens, (body[0], body[2]), (start[0], start[2]), stop) < SIGHT_PATH_CLEAR \
        or segment_gap(lens, lens, (start[0], start[2]), stop) < SIGHT_LENS_CLEAR


def walk_in_subject(entry: choreography.Entry) -> bool:
    """Whether the entry's subject is a mob that walks in after setup."""
    target = (entry.subject or {}).get('target')
    if not isinstance(target, str) or not target.startswith(choreography.TAG_PREFIX):
        return False
    tag = target[len(choreography.TAG_PREFIX):]
    return any(command.split()[3:4] == [tag] for command in record_phase.walk_in_commands(entry))


def melee_offset(facing: float) -> tuple[float, float]:
    """The horizontal offset of a melee opponent at the middle of the spar range, straight ahead of `facing`."""
    dx, dz = forward(facing)
    reach = sum(beats.SPAR_RANGE) / 2.0
    return dx * reach, dz * reach


def measured_fov(camera: HiddenClient) -> float:
    """The camera's vertical fov, read back from a projection of a point one block above the view axis ten blocks out."""
    state = camera.state()
    eye = beats.eye_of(state)
    ahead, _, up = view_axes(float(state['position']['yaw']), float(state['position']['pitch']))
    point = [eye[i] + 10.0 * ahead[i] + up[i] for i in range(3)]
    v = float(camera.send('project', points=[point])['screen'][0][1])
    if not 0.05 < v < 0.49:
        return DEFAULT_FOV
    return math.degrees(2.0 * math.atan(1.0 / (10.0 * (1.0 - 2.0 * v))))


def follow_keys(delta: tuple[float, float, float], yaw: float,
                velocity: tuple[float, float, float] = (0.0, 0.0, 0.0)) -> dict[str, bool]:
    """Spectator fly keys that close `delta` (observer to its spot) along the observer's facing. Horizontal flight keeps
    0.91 of its speed a tick after the keys lift, so each axis aims at where the current glide would end: a camera already
    gliding far enough gets no key, one about to overshoot gets the opposite key and brakes."""
    facing = math.radians(yaw)

    def local(vector: tuple[float, float, float]) -> tuple[float, float]:
        return (-vector[0] * math.sin(facing) + vector[2] * math.cos(facing),
                vector[0] * math.cos(facing) + vector[2] * math.sin(facing))

    ahead, left = local(delta)
    speed_ahead, speed_left = local(velocity)
    keys = {}
    for amount, positive, negative in ((ahead - FOLLOW_GLIDE * speed_ahead, 'forward', 'back'),
                                       (left - FOLLOW_GLIDE * speed_left, 'left', 'right'), (delta[1], 'jump', 'sneak')):
        if abs(amount) > FOLLOW_DEADBAND:
            keys[positive if amount > 0 else negative] = True
    return keys


class Operator:
    """The person filming. The observer bridge keeps the midpoint of actor and subject (or a projectile in flight) framed
    every rendered frame, the way a hand-held operator does; this hands it the anchors, re-sends them when the subject
    walks in, a projectile takes the frame or the payoff calm starts and ends, and flies a follow or pan camera after
    the actor. A tripod only holds (the bridge's idle hand)."""

    def __init__(self, take: HiddenTake, mode: str, subject: dict | None, offset: tuple[float, float, float], rng: random.Random,
                 stand: tuple[float, float, float] | None = None, reach: float = 0.0, melee: tuple[float, float] | None = None):
        self.take = take
        # The horizontal offset from the actor where a sparred mob will stand, framed while the mob walks in.
        self.melee = melee
        self.mode = mode
        # A pan operator steps in or back to stay `reach` blocks from the actor once it is near `stand`.
        self.stand = stand
        self.reach = reach
        self.subject = subject
        self.offset = offset
        self.rng = rng
        self.lag: int = rng.randint(*OPERATOR_LAG)
        self.active = False
        self.begin = 0
        self.until = 0
        self.last_fly = -FOLLOW_STEP_TICKS
        self.flown: tuple[int, tuple[float, float, float]] | None = None
        self.filming = False
        self.anchor: dict = {}
        self.anchored = False
        self.tried = 0
        self.calmed = False
        self.moves: list[str] = []
        # Whether a tick lies in the payoff window, where camera moves are held to the payoff speed like the actor's turns.
        self.calm: Callable[[int], bool] = lambda tick: False

    def start(self, tick: int, ticks: int, hold: int = 0) -> None:
        """Moves from `hold` ticks after `tick` (the lead-in: the clip opens on the hand alone) until `ticks` after it."""
        self.active = self.mode != 'tripod'
        self.begin = tick + hold
        self.until = tick + ticks

    def hand(self) -> None:
        """A handheld camera is never still: the bridge's camera hand wanders round the aim, also on a tripod."""
        self.take.observer.send('drift', on=True, camera=True)

    def follow(self, uuid: str, ticks: int) -> None:
        """Frames the projectile `uuid` for `ticks` instead of the actor and subject, then goes back to them."""
        if self.filming:
            self.film(int(self.take.bridge.state()['ticks']), 'focus', focus=uuid, focusTicks=ticks)

    def framed(self, tick: int) -> tuple[float, float, float]:
        """The point the bridge frames, read here once for the camera's opening aim."""
        actor = beats.position_of(self.take.bridge.state())
        centre = (actor[0], actor[1] + beats.ENTITY_CENTRE, actor[2])
        if self.subject is None or self.subject.get('target') == 'actor':
            return centre
        try:
            subject = self.take.subject_aim(self.subject)
        except beats.TargetGone:
            return centre
        if self.melee is not None and beats.horizontal(actor, subject) > MELEE_FRAME_BLOCKS:
            return actor[0] + self.melee[0], centre[1], actor[2] + self.melee[1]
        return midpoint(actor, subject)

    def anchors(self) -> dict:
        """The actor's uuid, the subject's uuid or point once it is in the world, and the melee walk-in offset."""
        anchor: dict = dict(actor=self.take.bridge.state()['player']['uuid'])
        if self.melee is not None:
            anchor.update(melee=list(self.melee), meleeBlocks=MELEE_FRAME_BLOCKS)
        self.anchored = self.subject is None or self.subject.get('target') == 'actor'
        if not self.anchored:
            try:
                anchor.update(self.take.subject_anchor(self.subject))
                self.anchored = True
            except beats.TargetGone:
                pass
        return anchor

    def film(self, tick: int, move: str, **extra: object) -> None:
        fields: dict = dict(ticks=self.until - tick, lag=self.lag, **self.anchor, **extra)
        if self.calmed:
            fields['maxSpeed'] = beats.PAYOFF_MAX_SPEED
        self.take.observer.send('film', **fields)
        self.moves.append(move)

    def step(self, tick: int) -> None:
        if not self.active or tick < self.begin or tick >= self.until:
            return
        if self.mode in ('follow', 'pan') and tick - self.last_fly >= FOLLOW_STEP_TICKS:
            self.last_fly = tick
            self.fly(tick)
        calmed: bool = self.calm(tick)
        if not self.filming:
            self.filming = True
            self.calmed = calmed
            self.anchor = self.anchors()
            self.tried = tick
            self.film(tick, 'film')
            return
        if not self.anchored and tick - self.tried >= SUBJECT_RETRY_TICKS:
            self.tried = tick
            self.anchor = self.anchors()
            if self.anchored:
                self.film(tick, 'subject')
                return
        if calmed != self.calmed:
            self.calmed = calmed
            self.film(tick, 'calm')

    def spot(self, actor: tuple[float, float, float], here: tuple[float, float, float]) -> tuple[float, float, float] | None:
        """Where the camera should stand: the follow offset from the actor, or for a pan the planned distance from the
        actor along the line it already films on, once the actor has come near its stand."""
        if self.mode == 'follow':
            return tuple(a + o for a, o in zip(actor, self.offset))
        if self.stand is None or self.reach <= 0 or beats.horizontal(actor, self.stand) > DOLLY_FROM:
            return None
        span = beats.horizontal(actor, here)
        if span < 0.1:
            return None
        share = self.reach / span
        return actor[0] + (here[0] - actor[0]) * share, actor[1] + self.offset[1], actor[2] + (here[2] - actor[2]) * share

    def fly(self, tick: int) -> None:
        actor = beats.position_of(self.take.bridge.state())
        state = self.take.observer.state()
        here = beats.position_of(state)
        velocity = (0.0, 0.0, 0.0)
        if self.flown is not None and tick > self.flown[0]:
            elapsed = tick - self.flown[0]
            velocity = tuple((now - then) / elapsed for now, then in zip(here, self.flown[1]))
        self.flown = (tick, here)
        spot = self.spot(actor, here)
        if spot is None:
            return
        keys = follow_keys((spot[0] - here[0], spot[1] - here[1], spot[2] - here[2]), float(state['position']['yaw']), velocity)
        if keys:
            self.take.observer.command('keys', **keys, leaseTicks=FOLLOW_PULSE_TICKS, human=False)

    def stop(self) -> None:
        if self.active:
            self.active = False
            self.take.observer.send('film', ticks=0)
            self.take.observer.command('release')


class ClockMap:
    """The camera's tick counter as a function of the actor's. The two clocks drift apart while the camera captures
    (its ticks follow its frame rendering), so the offset is sampled at the start, at each mark and before the end, and
    read between samples by straight lines; outside them the nearest sample holds."""

    def __init__(self, tick: int, offset: int):
        self.samples: list[tuple[int, int]] = [(tick, offset)]

    def sample(self, tick: int, offset: int) -> None:
        self.samples = sorted([row for row in self.samples if row[0] != tick] + [(tick, offset)])

    def offset(self, tick: int) -> int:
        rows: list[tuple[int, int]] = self.samples
        if tick <= rows[0][0]:
            return rows[0][1]
        for (early, before), (late, after) in zip(rows, rows[1:]):
            if tick <= late:
                return round(before + (after - before) * (tick - early) / (late - early))
        return rows[-1][1]

    def camera(self, tick: int) -> int:
        return tick + self.offset(tick)


def server_time(rcon: beats.RconClient) -> int:
    """The server's game time in ticks."""
    found = re.search(r'(\d+)', rcon.command('time query gametime'))
    if found is None:
        raise RuntimeError('time query gametime gave no number')
    return int(found.group(1))


def capture_pace(start: tuple[int, int], end: tuple[int, int]) -> float | None:
    """Camera ticks per server tick between two (server time, camera tick) samples. A capture-bound camera ticks only as
    fast as it renders its frames; below 1 the world, which the server runs in real time, plays too fast in the clip."""
    served: int = end[0] - start[0]
    return None if served <= 0 else round((end[1] - start[1]) / served, 3)


def clock_offset(actor: HiddenClient, camera: HiddenClient) -> int:
    """The camera's tick counter minus the actor's, with the actor read on both sides of the camera read so the round
    trip does not bias it."""
    early = actor.state()['ticks']
    seen = camera.state()['ticks']
    late = actor.state()['ticks']
    return seen - round((early + late) / 2)


def record_spar_spacing(projections: dict, strike: tuple[str, int, float] | None) -> None:
    """Measure reach to the sparring partner at the click. The camera can be following a different mob."""
    frame = projections.get(beats.TRIGGER_MARK)
    if strike is None or not isinstance(frame, dict):
        return
    target, tick, distance = strike
    projections[beats.TRIGGER_MARK] = dict(frame, subjectSpacing=frame.get('spacing'), spacing=round(distance, 3),
                                          sparTarget=target, sparTick=tick)


def measured_frames(samples: list[list], first: int, ticks: int, marks: dict[str, int]) -> dict:
    """Use only the exact frames shown to the viewer, on this camera's clock."""
    frames: dict[int, dict] = {}
    for tick, frame in samples:
        relative = int(tick) - first
        if 0 <= relative < ticks:
            if relative in frames:
                raise RuntimeError('Duplicate framing sample for tick ' + str(relative))
            frames[relative] = frame
    if not frames:
        raise RuntimeError('Missing camera measurements for this capture')
    # A missing tick must stay missing. The gate rejects a blind spot during the result.
    points: dict = {name: frames.get(marks[name], {}) for name in ('trigger', 'result', 'settled') if name in marks}
    points['end'] = frames.get(ticks - 1, {})
    points['series'] = [[t, frames.get(t, {})] for t in range(max(0, marks.get('result', ticks)), ticks)]
    return points


def closing_tick(marks: dict[str, int], now: int, rng: random.Random, opened: int | None = None) -> int:
    """The last filmed tick on the actor's clock: a seeded 0.65 to 1.1 s past the `settled` mark, the plain closing
    settle after `now` when the entry marks no settle, and never before `now`."""
    if beats.SETTLED_MARK not in marks:
        return now + record_phase.CLOSING_TICKS
    settled = marks[beats.SETTLED_MARK]
    low, high = TAIL_AFTER_SETTLED
    if opened is not None and beats.TRIGGER_MARK in marks:
        # Keep a little extra breathing room for a quick action and a shorter finish for a long one.
        high = max(low, min(high, marks[beats.TRIGGER_MARK] + 68 - settled))
        low = min(high, max(low, opened + 102 - settled))
        # A long action already had room to read. End shortly after the player finishes looking.
        high = min(high, max(low, 16))
    return max(now, settled + rng.randint(low, high))


def heard(entry: choreography.Entry, events: list[dict]) -> dict:
    """Whether the take's events carry the entry's `expect` cue: `{"sound": name, "heard": bool}` and the same for the
    particle, only for the cues the entry names."""
    found: dict = {}
    for kind, name in (('sound', entry.expect_sound), ('particle', entry.expect_particle)):
        if name:
            found[kind] = {'name': name, 'heard': any(evidence.named(event, kind, name) for event in events)}
    return found


class HiddenTake:
    def __init__(self, bridge: HiddenClient, rcon: beats.RconClient, site: str, opponent: HiddenClient | None = None,
                 observer: HiddenClient | None = None, ffmpeg: str | None = None, *, key: str | None = None,
                 night_time: int | None = None):
        """`site` is the stage site every take builds its set on, `key` the entry key a spread viewpoint is hashed by and
        `night_time` the site's night. The origin and world come from each take's `demo set` reply."""
        self.bridge = bridge
        self.rcon = rcon
        self.site: str = site
        self.key: str | None = key
        self.night_time: int | None = night_time
        self.origin: tuple[float, float, float] | None = None
        self.world: str | None = None
        self.actor = bridge.state()['player']['name']
        self.observer = observer
        self.opponent_bridge = opponent
        self.opponent = opponent.state()['player']['name'] if opponent else ''
        self.ffmpeg = ffmpeg or shutil.which('ffmpeg') or 'ffmpeg'
        self.last_seen: dict[str, tuple[float, float, float]] = {}

    def place_observer(self, observer: str, pose: dict) -> None:
        if observer in (self.actor, self.opponent):
            raise ValueError('Spectator must be a separate client')
        self.rcon.command('gamemode spectator ' + observer)
        # Console coordinates otherwise send a Nether spectator back to the Overworld.
        self.rcon.command(f"execute at {self.actor} run tp {observer} "
                          f"{pose['x']} {pose['y'] - manifest.PLAYER_EYE_HEIGHT} {pose['z']} {pose['yaw']} {pose['pitch']}")

    def actor_uuid(self) -> str:
        return beats.uuid_from_reply(self.rcon.command('data get entity ' + self.actor + ' UUID'))

    def subject_position(self, subject: dict) -> tuple[float, float, float]:
        if 'point' in subject:
            return beats.origin_point(self.origin, subject['point'])
        target = str(subject['target'])
        if target == 'actor':
            return beats.position_of(self.bridge.state())
        if target == choreography.OPPONENT:
            if self.opponent_bridge is None:
                raise RuntimeError('The subject is the opponent, but no opponent client is running')
            return beats.position_of(self.opponent_bridge.state())
        # A mob the actor kills is still framed where it fell: the result is its death.
        try:
            seen: tuple[float, float, float] = beats.entity_position(target, beats.BeatContext(
                self.bridge, self.rcon, self.actor, self.origin, lambda ticks: None, lambda tick: [], self.opponent))
        except beats.TargetGone:
            if target in self.last_seen:
                return self.last_seen[target]
            raise
        self.last_seen[target] = seen
        return seen

    def subject_anchor(self, subject: dict) -> dict:
        """The subject as the observer bridge frames it: `{'point': xyz}`, or `{'subject': uuid}` for an entity. Raises
        TargetGone while a walk-in is not in the world yet."""
        if 'point' in subject:
            return dict(point=list(beats.origin_point(self.origin, subject['point'])))
        target: str = str(subject['target'])
        if target == choreography.OPPONENT:
            if self.opponent_bridge is None:
                raise RuntimeError('The subject is the opponent, but no opponent client is running')
            return dict(subject=self.opponent_bridge.state()['player']['uuid'])
        return dict(subject=beats.resolve_uuid(target, beats.BeatContext(self.bridge, self.rcon, self.actor, self.origin,
                                                                         lambda ticks: None, lambda tick: [], self.opponent)))

    def subject_aim(self, subject: dict) -> tuple[float, float, float]:
        """The point the framing check projects: an entity subject (player or tagged mob) is judged at mid-body, a point
        where it is. A mob's feet leave the frame long before its body does when the camera faces it at sword reach."""
        x, y, z = self.subject_position(subject)
        if 'target' in subject:
            return x, y + beats.ENTITY_CENTRE, z
        return x, y, z

    def framing_spec(self, camera: HiddenClient, subject: dict | None, actor: str, fit: float) -> dict | None:
        """Resolve an actual target on the stage before recording. Late arrivals use live projections."""
        if not subject:
            return None
        if subject.get('target') == 'actor':
            spec = dict(subject=actor)
        else:
            try:
                spec = self.subject_anchor(subject)
            except beats.TargetGone:
                return None
        if camera is not self.bridge:
            spec.update(actor=actor, radius=fit)
        return spec

    def project(self, camera: HiddenClient, subject: dict | None, fit: float = 0.0, *, clock: ClockMap | None = None) -> dict:
        """Project one view at the time of the observed take."""
        return self.sample_views(camera, subject, fit, clock=clock)[0]

    def sample_views(self, camera: HiddenClient, subject: dict | None, fit: float, *, clock: ClockMap | None = None,
                     pov: dict | None = None) -> tuple[dict, dict, int | None, int | None]:
        """Measure a shared performance once, with separate projections and timestamps for both cameras.

        The actor pose immediately before the observer projection and the player projection reply just after
        it bracket the observer clock. One moving target cannot walk to a new position between the views.
        """
        if subject is None and camera is self.bridge:
            return {}, {}, None, None

        def position(spec: dict | None) -> tuple[float, float, float] | None:
            if not spec or spec.get('target') == 'actor':
                return None
            try:
                return self.subject_position(spec)
            except beats.TargetGone:
                # A target never seen by the camera still fails its framing checks.
                return None

        focus = position(subject)
        player_focus = focus if pov == subject else position(pov)
        spectator = camera is not self.bridge
        orientation: dict | None = camera.state()['position'] if fit > 0 and spectator else None
        state: dict = self.bridge.state()
        actor = beats.position_of(state)
        early: int | None = state.get('ticks')
        view, seen = self._projection(camera, subject, fit, actor, focus, orientation or state['position'])
        if spectator and seen is None and clock is not None:
            seen = int(camera.state()['ticks'])
        player_view: dict = {}
        late: int | None = None
        if pov is not None:
            player_view, late = self._projection(self.bridge, pov, fit, actor, player_focus, state['position'])
        if spectator and (clock is not None or pov is not None) and late is None:
            late = int(self.bridge.state()['ticks'])
        if not spectator:
            return view, player_view, seen, seen
        middle = round((early + late) / 2) if early is not None and late is not None else None
        if clock is not None:
            if middle is None or seen is None:
                raise RuntimeError('Projection did not include a camera clock sample')
            clock.sample(middle, seen - middle)
        return view, player_view, middle, late

    def _projection(self, camera: HiddenClient, subject: dict | None, fit: float,
                    actor: tuple[float, float, float], focus: tuple[float, float, float] | None,
                    view: dict) -> tuple[dict, int | None]:
        """Project actual subject centre, span, stated radius and observer actor box in a single client request."""
        names: list[tuple[str, int]] = []
        points: list[list[float]] = []

        def add(name: str, rows: list[tuple[float, float, float]]) -> None:
            names.append((name, len(rows)))
            points.extend([list(row) for row in rows])

        frame: dict = {}
        if subject is not None and subject.get('target') == 'actor':
            focus = actor
        if subject is not None and focus is not None:
            x, y, z = focus
            aim = (x, y + beats.ENTITY_CENTRE, z) if 'target' in subject else focus
            add('subject', [aim])
            if 'target' in subject:
                tall = ACTOR_HEIGHT if subject['target'] in ('actor', choreography.OPPONENT) else 2.0 * beats.ENTITY_CENTRE
                add('span', [(x, y, z), (x, y + tall, z)])
                if subject['target'] != 'actor':
                    frame['spacing'] = round(beats.horizontal(actor, aim), 3)
            else:
                add('span', [(aim[0], aim[1] - 0.5, aim[2]), (aim[0], aim[1] + 0.5, aim[2])])
            if fit > 0:
                add('fit', radius_points(aim, fit, float(view['yaw']), float(view['pitch'])))
        if camera is not self.bridge:
            x, y, z = actor
            add('actor', [(x, y, z), (x, y + ACTOR_HEIGHT, z)])
        if not points:
            return frame, None
        reply = camera.send('project', points=points)
        screen = reply['screen']
        index = 0
        for name, count in names:
            rows = screen[index:index + count]
            frame[name] = rows[0] if name == 'subject' else rows
            index += count
        if len(screen) != index:
            raise RuntimeError('Incomplete projection from recording client')
        return frame, reply.get('ticks')

    def interest(self, entry: choreography.Entry) -> dict:
        """The bridge `interest` fields for the entry's points of interest: world points, entity uuids and view offsets.
        A target that is not in the world yet (a walk-in still to come) is left out."""
        points: list[list[float]] = []
        entities: list[str] = []
        view: list[list[float]] = []
        context = beats.BeatContext(self.bridge, self.rcon, self.actor, self.origin, lambda ticks: None, lambda tick: [], self.opponent)
        for item in entry.interest or DEFAULT_INTEREST:
            if isinstance(item, str) and item in INTEREST_VIEW:
                view.append(list(INTEREST_VIEW[item]))
                continue
            spec = entry.subject if item == 'subject' else item
            if not isinstance(spec, dict):
                continue
            if 'point' in spec:
                points.append(list(beats.origin_point(self.origin, spec['point'])))
            elif spec['target'] != 'actor':
                try:
                    entities.append(beats.resolve_uuid(str(spec['target']), context))
                except beats.TargetGone:
                    continue
        found: dict = dict(points=points, entities=entities, view=view)
        if entry.subject is not None and entry.subject.get('target') != 'actor':
            try:
                anchor: dict = self.subject_anchor(entry.subject)
                found['focus'] = {'point': anchor['point']} if 'point' in anchor else {'entity': anchor['subject']}
            except beats.TargetGone:
                pass
        return found

    def frame_observer(self, entry: choreography.Entry, stage_camera: dict, rng: random.Random) -> tuple[Operator, dict]:
        """Places the spectator for the entry's camera mode and returns the operator that moves it during the take, with
        where it stood and why."""
        state = self.bridge.state()
        actor = beats.position_of(state)
        mode = entry.camera_mode
        camera = entry.camera if entry.camera is not None else stage_camera
        if entry.subject is None and mode == 'pan':
            raise ValueError(entry.id + ': a pan camera needs a subject')
        observer = self.observer.state()['player']['name']
        if mode == 'pan' and 'panFrom' in camera:
            # Stand beside the route before the runner leaves. A moving
            # spectator cannot catch up with a dash or a sudden drop.
            eye = beats.origin_point(actor, camera['panFrom'])
            pose = dict(x=eye[0], y=eye[1], z=eye[2])
            plan = dict(pose=pose, tries=0)
        elif mode == 'tripod' or (mode == 'follow' and camera.get('follow') is True and 'x' in camera):
            pose = record_phase.placed_camera(entry.camera, self.origin) if entry.camera and 'x' in entry.camera else dict(stage_camera)
            if pose.pop('follow', False):
                pose.update(x=actor[0] + pose['x'], y=actor[1] + pose['y'], z=actor[2] + pose['z'])
            self.place_observer(observer, pose)
            plan = dict(pose=pose, tries=0)
        else:
            plan = self.place_operator(entry, observer, actor, beats.current_aim(state)[0], rng)
            pose = plan['pose']
        stand = tuple(plan['stand']) if 'stand' in plan else None
        base = stand or actor
        offset = (pose['x'] - base[0], pose['y'] - manifest.PLAYER_EYE_HEIGHT - base[1], pose['z'] - base[2])
        reach = beats.horizontal(base, (pose['x'], pose['y'], pose['z'])) if stand is not None else 0.0
        melee = melee_offset(float(plan['facing'])) if 'facing' in plan and (beats.spars_before_trigger(entry.beats) or walk_in_subject(entry)) else None
        rig = Operator(self, mode, entry.subject, offset, rng, stand, reach, melee)
        if mode == 'pan' and 'panFrom' in camera:
            # The operator is anticipating a crossing, with the client still
            # providing eased tracking and the usual speed limit at the payoff.
            rig.lag = rng.randint(3, 5)
        if mode != 'tripod':
            # The plan frames the trigger; the clip opens on what the operator frames now, with its own small miss, so the
            # first operator move is not a whip pan from the planned view to the actor.
            eye = (pose['x'], pose['y'], pose['z'])
            yaw, pitch = beats.look_angles(eye, rig.framed(int(state['ticks'])))
            miss = rng.uniform(*OPERATOR_FRAMING_ERROR)
            direction = rng.uniform(0.0, 2.0 * math.pi)
            pose = dict(pose, yaw=yaw + miss * math.cos(direction), pitch=beats.clamp_pitch(pitch + miss * math.sin(direction)))
            plan = dict(plan, pose=pose)
            self.place_observer(observer, pose)
        return rig, plan

    def observer_landed(self, pose: dict) -> int:
        """Waits until the observer's eye is at `pose` (a teleport reaches the client a few ticks late on a loaded host),
        then holds OBSERVER_SETTLE_TICKS. Returns the ticks it waited for the landing."""
        start: int = int(self.observer.state()['ticks'])
        while True:
            state: dict = self.observer.state()
            eye: tuple[float, float, float] = beats.eye_of(state)
            waited: int = int(state['ticks']) - start
            if math.dist(eye, (pose['x'], pose['y'], pose['z'])) <= OBSERVER_LAND_BLOCKS or waited >= OBSERVER_LAND_TICKS:
                break
            record_phase.time.sleep(0.03)
        record_phase.wait_ticks_factory(self.observer)(OBSERVER_SETTLE_TICKS)
        return waited

    def place_operator(self, entry: choreography.Entry, observer: str, actor: tuple[float, float, float], yaw: float,
                       rng: random.Random) -> dict:
        """Stands the camera where the trigger reads from the front three-quarter, trying the fallbacks until the actor's
        head and body and the subject are visible from an eye that is not inside a block."""
        # A sparred mob or a walk-in subject is still held where it spawned, out of view; where it stands now says nothing
        # about where the fight happens.
        spars = beats.spars_before_trigger(entry.beats) or walk_in_subject(entry)
        subject = self.subject_aim(entry.subject) if entry.subject is not None and not spars else None
        stand, facing = trigger_stand(entry, self.origin, actor, yaw, subject)
        framed = subject if subject is not None and entry.subject.get('target') != 'actor' else (stand[0], stand[1] + beats.ENTITY_CENTRE, stand[2])
        if spars:
            # The fight happens at sword reach in front of the actor.
            ahead = melee_offset(facing)
            framed = (stand[0] + ahead[0], stand[1] + beats.ENTITY_CENTRE, stand[2] + ahead[1])
        camera = entry.camera or {}
        angle = float(camera['angle']) if 'angle' in camera else None
        fov = measured_fov(self.observer)
        radius = float(camera.get('fit', 0.0))
        candidates = sight_candidates(stand, facing, framed, rng, radius, angle, fov)
        subject_height = ACTOR_HEIGHT if entry.subject and 'target' in entry.subject else 1.0
        candidates = composed_shots(candidates, stand, framed, facing, fov, radius, subject_height)
        settle = record_phase.wait_ticks_factory(self.observer)
        checks = [[stand[0], stand[1] + ACTOR_HEIGHT - 0.2, stand[2]], [stand[0], stand[1] + beats.ENTITY_CENTRE, stand[2]], list(framed)]
        # Walk-ins stand held where they spawned; each walks from there to the fight in front of the actor.
        body = (stand[0], stand[1] + beats.ENTITY_CENTRE, stand[2])
        paths = [(start, framed if spars else body) for start in self.walk_in_starts()]
        best: tuple[float, dict] | None = None
        for tries, pose in enumerate(candidates, start=1):
            crossed = any(path_crosses_sight((pose['x'], pose['y'], pose['z']), body, path) for path in paths)
            if crossed and tries < len(candidates) and best is not None:
                continue
            self.place_observer(observer, pose)
            settle(SIGHT_SETTLE_TICKS)
            buried = 'Test failed' in self.rcon.command(
                f"execute at {self.actor} if block {math.floor(pose['x'])} {math.floor(pose['y'])} {math.floor(pose['z'])} #minecraft:air")
            probes: list[tuple[float, float, float]] = foreground_probes((pose['x'], pose['y'], pose['z']), pose['yaw'], pose['pitch'], fov)
            screen: list[list] = self.observer.send('project', points=checks + [list(probe) for probe in probes])['screen']
            seen = sum(1 for point in screen[:len(checks)] if point[3] and 0.0 <= point[0] <= 1.0 and 0.0 <= point[1] <= 1.0)
            foreground: int = sum(1 for point in screen[len(checks):] if not point[3])
            score = -1.0 if buried else seen - (0.5 if crossed else 0.0) - FOREGROUND_WEIGHT * foreground / len(probes)
            if best is None or score > best[0]:
                best = (score, dict(pose=pose, tries=tries, fov=round(fov, 2), stand=list(stand), facing=round(facing, 2), seen=seen, buried=buried,
                                    crossed=crossed, foreground=foreground))
            if score == len(checks):
                return best[1]
        assert best is not None
        self.place_observer(observer, best[1]['pose'])
        return best[1]

    def walk_in_starts(self) -> list[tuple[float, float, float]]:
        """Where the take's walk-ins stand now (held until the capture opens), in world coordinates."""
        reply = self.rcon.command('adaptqa demo entity @e[tag=' + WALK_IN_TAG + '] pos')
        found = ENTITY_LIST.search(reply or '')
        if found is None:
            return []
        starts = []
        for entity in json.loads(found.group(1)):
            pos = entity.get('pos')
            if isinstance(pos, list) and len(pos) == 3:
                starts.append((self.origin[0] + float(pos[0]), self.origin[1] + float(pos[1]), self.origin[2] + float(pos[2])))
        return starts

    def record(self, entry: choreography.Entry, skill: str, folder: Path, attempt: int = 1, take_id: str | None = None,
               control: bool = False, *, simultaneous: tuple[choreography.Entry, Path] | None = None) -> dict:
        """Capture real inputs and keep failed assertions with their take for diagnosis. `take_id` keys the human seed
        (the recorder's job id); it defaults to the entry id. A `control` take plays without the ability, so a wait for
        what the ability causes ends as a non-event (listed under `absent`) instead of failing the take.

        Marks, trails and the clip share one clock: ticks from capture tick 0 on the recording client."""
        with ExitStack() as prelude:
            return self._capture(entry, skill, folder, attempt, take_id, control, simultaneous, prelude)

    def _capture(self, entry: choreography.Entry, skill: str, folder: Path, attempt: int, take_id: str | None,
                 control: bool, simultaneous: tuple[choreography.Entry, Path] | None, prelude: ExitStack) -> dict:
        if simultaneous is not None:
            if control or self.observer is None:
                raise ValueError('A combined recording requires an observer and a filmed take')
            actor_entry, actor_folder = simultaneous
            if actor_folder == folder or actor_folder.exists():
                raise FileExistsError(actor_folder)
            if actor_entry.id != entry.id or actor_entry.assertions != entry.assertions or actor_entry.beats != entry.beats:
                raise ValueError('The two cameras must show the same scene')
        if not entry.assertions:
            raise ValueError('No gameplay assertion for ' + entry.id)
        if folder.exists():
            raise FileExistsError(folder)
        self.last_seen = {}
        stage = record_phase.prepare_take(self, entry, skill)
        seed = beats.human_seed(take_id or entry.id, attempt)
        clients = [client for client in (self.bridge, self.opponent_bridge, self.observer) if client is not None]
        feel = random.Random(str(seed) + ':sensitivity')
        for client in clients:
            client.send('human-seed', seed=seed, sensitivity=round(feel.uniform(*SENSITIVITY), 3))
        # A control take exists for its readings and is never filmed: no capture, pose trail, framing or projection.
        filmed: bool = not control
        camera = (self.observer or self.bridge) if filmed else self.bridge
        fit = float((entry.camera or {}).get('fit', 0.0)) if isinstance(entry.camera, dict) else 0.0
        rig: Operator | None = None
        projections: dict = {}
        series: list[tuple[int, dict]] = []
        sampled: list[int] = []
        actor_projections: dict = {}
        actor_series: list[tuple[int, dict]] = []

        pov = actor_entry.subject if simultaneous is not None else None
        native_frames = False
        samples: dict[HiddenClient, list[list]] = {}

        def project_mark(name: str, sample_clock: ClockMap | None = None) -> None:
            view, player_view, _, _ = self.sample_views(camera, entry.subject, fit, clock=sample_clock, pov=pov)
            projections[name] = view
            if simultaneous is not None:
                actor_projections[name] = player_view

        def on_tick(tick: int) -> None:
            if rig is not None:
                rig.step(tick)
            # Use the sample clocks, not the earlier tick at which the operator began to move.
            if filmed and not native_frames and beats.RESULT_MARK in context.marks and (not sampled or tick - sampled[-1] >= SERIES_TICKS):
                sample_clock = clock if camera is not self.bridge else None
                view, player_view, middle, late = self.sample_views(camera, entry.subject, fit, clock=sample_clock, pov=pov)
                series.append((middle if middle is not None else tick, view))
                if simultaneous is not None:
                    actor_series.append((late if late is not None else tick, player_view))
                sampled.append(late if late is not None else int(self.bridge.state()['ticks']))

        wait = record_phase.wait_ticks_factory(self.bridge, on_tick=on_tick)
        reader = assertions.MarkReader(entry.assertions, self.rcon, self.bridge, self.actor, self.opponent)

        interests: dict = {}

        def on_mark(name: str) -> None:
            reader.read(name)
            # A block can be gone by the time the player examines the drops. Stop the idle
            # hand from pulling the closing look back to its former position mid-cut.
            # Keep following a moving subject through the reaction. Once the
            # player settles, preserve hand drift and the final composition.
            # A fresh automatic re-aim here would straddle the cut.
            focus = interests.get('focus', {})
            if ((name == beats.RESULT_MARK and 'point' in focus)
                    or (name == beats.SETTLED_MARK and 'entity' in focus)):
                self.bridge.send('interest', **{k: v for k, v in interests.items() if k != 'focus'})
            if filmed and name in (beats.TRIGGER_MARK, beats.RESULT_MARK, beats.SETTLED_MARK):
                if not native_frames:
                    project_mark(name, clock if camera is not self.bridge else None)
                elif camera is not self.bridge:
                    early = int(self.bridge.state()['ticks'])
                    stamp = int(camera.state()['ticks'])
                    middle = round((early + int(self.bridge.state()['ticks'])) / 2)
                    clock.sample(middle, stamp - middle)
            elif camera is not self.bridge:
                clock.sample(int(context.marks[name]), clock_offset(self.bridge, camera))

        def on_focus(uuid: str, ticks: int) -> None:
            if rig is not None:
                rig.follow(uuid, ticks)

        context = beats.BeatContext(self.bridge, self.rcon, self.actor, self.origin, wait,
                                    record_phase.events_since_factory(self.bridge), self.opponent, self.opponent_bridge,
                                    seed=seed, on_mark=on_mark, control=control, on_focus=on_focus,
                                    clock=getattr(self.bridge, 'beat_clock', lambda: int(self.bridge.state()['ticks'])))
        def focus_point() -> tuple[float, float, float] | None:
            subject = pov if simultaneous is not None else entry.subject
            if not subject or subject.get('target') == 'actor':
                return None
            try:
                return self.subject_aim(subject)
            except beats.TargetGone:
                return None

        if entry.subject is not None:
            context.focus_point = focus_point
        wait(record_phase.pre_settle(entry))
        if filmed and (camera is self.bridge or simultaneous is not None) and self.bridge.modded:
            wait_for_clear_hud(self.bridge, wait)
        self.bridge.command('look', yaw=record_phase.NUDGE_YAW, pitch=record_phase.NUDGE_PITCH, style='instant')
        wait(record_phase.NUDGE_TICKS)
        # The client restores the original chat option on take-stop. It needs that scope even if
        # the option changes before the camera opens or the take only checks server-side outcomes.
        observations: list[dict] = []
        early_evidence = any(step['verb'] == 'chatVisibility' for step in entry.prelude)
        if early_evidence:
            self.bridge.send('take-start')
            prelude.callback(lambda: observations.extend(self.bridge.send('take-stop')['observations']))
        beats.run_steps(entry.prelude, context)
        context.timeline.clear()
        interests = self.interest(actor_entry if simultaneous is not None else entry)
        # An authored opening pause lets the player take in the scene. The idle hand can
        # otherwise start following the subject while the camera is still being set up.
        hold_open = bool(entry.beats and entry.beats[0]['verb'] == 'idle' and 'focus' in interests)
        if hold_open:
            self.bridge.send('interest')
        else:
            self.bridge.send('interest', **interests)
        placed: Operator | None = None
        framing: dict = {}
        if self.observer and filmed:
            placed, framing = self.frame_observer(entry, stage.get('camera', {}), random.Random(str(seed) + ':observer'))
            placed.hand()
            framing['landing'] = self.observer_landed(framing['pose'])
        if record_phase.has_walkins(entry):
            record_phase.let_walk_ins_go(entry, context, wait)
        timing = random.Random(str(seed) + ':timing')
        lead_in = timing.randint(*LEAD_IN_TICKS)
        before = assertions.capture(entry.assertions, self.rcon, self.bridge, self.actor, 'before', self.opponent)
        self.bridge.send('clear-events')
        initial = self.bridge.state()
        start = initial['ticks']
        # Marks are read on the actor's clock; the camera's clock is mapped from it.
        clock: ClockMap = ClockMap(start, 0 if camera is self.bridge else clock_offset(self.bridge, camera))
        budget = beats.tick_budget(entry.beats, self.origin, beats.position_of(self.bridge.state()))
        limit = max(entry.max_ticks, budget) + 2 * record_phase.SETTLE_TICKS
        tracked = {i: check for i, check in enumerate(entry.assertions)
                   if check['probe'] == 'client' and check['path'][0] in ('seen', 'glowSeen', 'chatSeen')
                   and not (self.bridge.modded and 'moddedOutlines' in check)}
        witnesses = []
        trails = {}
        rendered: dict[object, list[list[float]]] = {}
        folder.mkdir(parents=True)
        output = folder.resolve() / CAPTURE_FILE
        trailed = ([camera] if camera is self.bridge else [camera, self.bridge]) if filmed else []
        specs: dict[HiddenClient, dict | None] = {}
        if filmed:
            actor_id = initial['player']['uuid']
            specs[camera] = self.framing_spec(camera, entry.subject, actor_id, fit)
            if simultaneous is not None:
                specs[self.bridge] = self.framing_spec(self.bridge, pov, actor_id, 0.0)
        requested = bool(specs) and all(specs.values())
        confirmed: set[HiddenClient] = set()
        for client in trailed:
            fields = {'framing': specs[client]} if requested and client in specs else {}
            reply = client.send('pose-trail', action='start', **fields)
            if reply.get('framing') is True:
                confirmed.add(client)
        native_frames = requested and confirmed == set(specs)
        cameras = {camera: output} if filmed else {}
        if simultaneous is not None:
            actor_folder.mkdir(parents=True)
            cameras[self.bridge] = actor_folder.resolve() / CAPTURE_FILE
        paced: dict[HiddenClient, tuple[int, int]] = {}
        paces: dict[HiddenClient, float | None] = {}
        captures: dict[HiddenClient, dict] = {}
        stops = ExitStack()

        def stop(client: HiddenClient) -> None:
            captures[client] = client.send('record-stop')

        try:
            if filmed:
                server_start = server_time(self.rcon)
                for client in cameras:
                    paced[client] = (server_start, int(client.state()['ticks']))
                for client, path in cameras.items():
                    client.send('record-start', path=str(path), ffmpeg=str(self.ffmpeg), fps=CAPTURE_FPS,
                                width=CAPTURE_WIDTH, height=CAPTURE_HEIGHT, ticks=limit)
                    stops.callback(stop, client)
            opened = self.bridge.state()['ticks']
            context.opened = opened
            context.wait_until = wait.until
            with ExitStack() as cleanup:
                if placed is not None:
                    rig = placed
                    rig.calm = context.calm
                    rig.start(start, limit, lead_in)
                    cleanup.callback(placed.stop)
                if early_evidence:
                    cleanup.callback(prelude.close)
                elif tracked or any(step['verb'] == 'chatVisibility' for step in entry.beats):
                    self.bridge.send('take-start')
                    cleanup.callback(lambda: observations.extend(self.bridge.send('take-stop')['observations']))
                if self.opponent_bridge and any(c['path'][:2] == ['seen', 'spawn'] for c in tracked.values()):
                    self.opponent_bridge.send('take-start')
                    cleanup.callback(lambda: witnesses.extend(self.opponent_bridge.send('take-stop')['observations']))
                # The lead-in counts from the capture's first tick, not from the waits before it.
                wait.until(opened + lead_in)
                if hold_open:
                    self.bridge.send('interest', **interests)
                beats.run_beats(entry, context)
                record_phase.release_keys(self)
                now: int = int(self.bridge.state()['ticks'])
                if camera is not self.bridge:
                    clock.sample(now, clock_offset(self.bridge, camera))
                if filmed:
                    server_end = server_time(self.rcon)
                    for client in cameras:
                        paces[client] = capture_pace(paced[client], (server_end, int(client.state()['ticks'])))
                end = closing_tick(context.marks, now, timing, opened)
                if filmed:
                    camera.send('record-until', tick=clock.camera(end))
                    if simultaneous is not None:
                        self.bridge.send('record-until', tick=end)
                # The control take waits out the same tail, so its `after` readings come as late as an attempt's.
                wait.until(end)
                if filmed and not native_frames:
                    project_mark('end')
        finally:
            try:
                record_phase.release_keys(self)
            finally:
                try:
                    stops.close()
                finally:
                    for client in trailed:
                        stopped_trail: dict = client.send('pose-trail', action='stop')
                        trails[client] = stopped_trail['trail']
                        rendered[client] = stopped_trail['frames']
                        if native_frames and client in specs:
                            samples[client] = stopped_trail.get('projections', [])
        # Read after the capture stops, so the probe round trips do not add still frames to the clip's tail.
        before = assertions.combine(before, reader.baselines)
        after = assertions.combine(
            assertions.capture(entry.assertions, self.rcon, self.bridge, self.actor, 'after', self.opponent), reader.values)
        if early_evidence:
            observations = [event for event in observations if event['tick'] >= opened]
        for i, check in tracked.items():
            value = observation_value(check, observations, context.marks)
            if self.opponent_bridge and check['path'][:2] == ['seen', 'spawn']:
                # Different client clocks. Require the same spawned entity to reach both.
                ids = {e['value'] for e in witnesses if e['type'] == 'spawn'}
                value = observation_value(check, [e for e in observations if e['value'] in ids], context.marks)
            after[i] = value
        camera.state()
        verdict = assertions.judge(entry.assertions, before, after)
        events = self.bridge.state().get('events', [])

        def report_for(camera: HiddenClient, folder: Path, clock: ClockMap, projections: dict, series: list[tuple[int, dict]]) -> dict:
            stopped = captures.get(camera)
            pace = paces.get(camera)
            if stopped is not None:
                first = stopped['firstTick']
                if first < 0:
                    raise RuntimeError(entry.id + ': the recording captured no client tick')
                ticks: int = int(stopped['ticks'])
            else:
                # Counted as a capture opened on `opened` and stopped on `end` would count them.
                first = int(opened)
                ticks = end - first + 1
            last = first + ticks
            truncated = ticks >= limit
            report = dict(id=entry.id, attempt=attempt, seed=seed, perspective='spectator' if camera is not self.bridge else 'actor',
                          camera=entry.camera_mode if camera is not self.bridge else 'actor', ticks=ticks, limit=limit,
                          passed=verdict.ok and not truncated, assertions=verdict.records(), truncated=truncated,
                          marks={name: clock.camera(tick) - first for name, tick in context.marks.items()},
                          expect=heard(entry, events), absent=list(context.absent), leadIn=lead_in,
                          beatTimes=[[verb, clock.camera(began) - first, clock.camera(ended) - first] for verb, began, ended in context.timeline],
                          turnTimes=[[degrees, style, planned, None if sent is None else clock.camera(int(sent)) - first,
                                      clock.camera(done) - first, reads] for degrees, style, planned, sent, done, reads in context.turns],
                          site={'site': stage['site'], 'viewpoint': stage['viewpoint'], 'by': stage['by'], 'origin': stage['origin'],
                                'time': entry.time, 'weather': entry.weather})
            if stopped is None:
                report['control'] = True
            else:
                report.update(path=stopped['path'], frames=stopped['frames'], dropped=stopped['dropped'], repeats=stopped['repeats'],
                              fps=stopped['fps'], width=stopped['width'], height=stopped['height'], pace=pace,
                              # The pose trail runs on past the capture's last tick (the stop round trips); keep the filmed ticks.
                              trail=[row for row in trails[camera] if first <= row[0] < last],
                              frameTrail=[[row[0] - first, *row[1:]] for row in rendered[camera] if first <= row[0] < last],
                              projections=dict(projections, series=[[clock.camera(tick) - first, frame] for tick, frame in series]))
                if native_frames:
                    report['projections'] = measured_frames(samples[camera], first, ticks, report['marks'])
                    report['projectionSource'] = 'rendered'
                record_spar_spacing(report['projections'], context.spar_trigger)
            if framing and camera is not self.bridge:
                report['framing'] = dict(framing, moves=list(placed.moves) if placed is not None else [])
            if 'levelUp' in stage:
                report['levelUp'] = stage['levelUp']
            if entry.flourish is not None:
                report['flourish'] = entry.flourish
            if filmed and camera is not self.bridge:
                report['actorTrail'] = [row for row in trails[self.bridge] if first <= clock.camera(row[0]) < last]
            report['takeId'] = take_id or entry.id
            (folder / 'receipt.json').write_text(json.dumps(report, indent=2))
            # Raw readings for judging the control take; the records above are trimmed for display.
            report['readings'] = (before, after)
            return report

        report = report_for(camera, folder, clock, projections, series)
        if simultaneous is not None:
            report['actorReport'] = report_for(self.bridge, actor_folder, ClockMap(start, 0), actor_projections, actor_series)
        return report
