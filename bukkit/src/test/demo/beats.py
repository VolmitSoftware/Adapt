import hashlib
import math
import random
import re
from dataclasses import dataclass, field
from typing import Callable, Protocol

import choreography
import evidence
import manifest


# The bridge plans every turn itself (duration from amplitude and target size, landing, reaction gap and corrections)
# and replies with its whole length as `turnTicks`; the beat waits that out and then this long for `turning` to clear.
TURN_SETTLE_TICKS: int = 4
# A motion wait runs on the beat schedule, so when the beats run late (record_phase.LATE_TICKS, up to 12 ticks) it ends
# that much before the motion does. The settle reads get the same allowance, or a turn or a pointer glide that is simply
# late fails as unfinished (site proof run, 2026-12-17, load 230: "cursorMoving did not finish").
MOTION_LATE_TICKS: int = 12
# The longest turn the bridge plans: a 180 degree turn in two movements plus two corrections.
WORST_TURN_TICKS: int = 40
# The bridge's look plan (Reach.LOOK): a primary of 100 + 62 log2(A/W + 1) ms, split in two legs above about 120 deg
# with the second starting near 82 percent of the first, landing within about 5 percent, then one correction onto a
# 1 deg fine width after a 2.8 tick reaction gap when the miss is visible. `planned_turn_ticks` is its mean length.
LOOK_FITTS_MS: tuple[float, float] = (100.0, 62.0)
LOOK_SPLIT_DEGREES: float = 120.0
LOOK_FIRST_LEG: float = 0.635
LOOK_LEG_OVERLAP: float = 0.825
LOOK_MISS: float = 0.05
LOOK_FINE_WIDTH: float = 1.0
LOOK_SETTLE_DEGREES: float = 0.35
LOOK_GAP_TICKS: float = 2.8
LOOK_CORRECTION_SLOWER: float = 1.125
# Angular size of what a turn aims at when the beat knows nothing better: a block a few blocks away.
DEFAULT_TARGET_SIZE: float = 3.0
BLOCK_WIDTH: float = 1.0
ENTITY_WIDTH: float = 0.6
# Near the cause and the result the eye stays on the subject: a turn larger than this is a pursuit whose peak the bridge
# holds to the payoff speed (5 deg/tick, under the clip gate's 120 deg/s payoff peak with room for the observer's own
# hand), and a track there is capped the same, unless the beat says `"calm": false` (the ability itself moves the
# player). The idle model is told to stay calm over the same window.
PAYOFF_TURN_DEGREES: float = 15.0
PAYOFF_MAX_SPEED: float = 100.0
PAYOFF_WINDOW_TICKS: int = 10
PAYOFF_CALM_TICKS: int = 40
# Peak over mean speed of a minimum-jerk stroke; with it, the longest calm turn (yaw and pitch across their whole range).
MIN_JERK_PEAK: float = 1.875
CALM_TURN_TICKS: int = math.ceil(MIN_JERK_PEAK * math.hypot(180.0, 180.0) / (PAYOFF_MAX_SPEED / 20.0))
TRIGGER_MARK: str = 'trigger'
RESULT_MARK: str = 'result'
SETTLED_MARK: str = 'settled'
# The shortest and longest pointer move the bridge plans: a Fitts reach of 85 + 78 log2(A/16 + 1) ms with its spread
# and up to two corrections, across a whole screen at most.
CURSOR_TICKS: tuple[int, int] = (4, 26)
CURSOR_SETTLE_TICKS: int = 3
# The bridge offsets each key onset and release by up to 2 ticks.
KEY_JITTER_TICKS: int = 2
TRACK_END_TICKS: int = 2
APPROACH_BASE_TICKS: int = 40
APPROACH_TICKS_PER_BLOCK: int = 8
APPROACH_STOP: float = 1.5
# While walking the view pursues a point a few blocks ahead on the path, re-aimed this often with a lease this long,
# with a seeded lag; the point wanders sideways a little so the yaw shows small steering corrections.
APPROACH_STEER_TICKS: int = 3
APPROACH_STEER_LEASE: int = 8
APPROACH_STEER_LAG: tuple[int, int] = (4, 7)
APPROACH_NEAR_LAG: int = 2
APPROACH_LOOKAHEAD: tuple[float, float] = (4.5, 6.5)
APPROACH_WANDER: float = 0.35
APPROACH_WANDER_TICKS: tuple[int, int] = (12, 26)
# Steering never looks further down than this, so the ground target stays in view without staring at the feet.
APPROACH_MAX_PITCH: float = 25.0
# Near the goal, a goal this far off the view means the walker went past it: stop there rather than turn back.
APPROACH_BEHIND_DEGREES: float = 100.0
APPROACH_STRAFE_RANGE: float = 2.0
APPROACH_STRAFE_OFFSET: float = 0.4
APPROACH_STRAFE_TICKS: int = 4
# Within this many blocks of a fixed goal the walking view keeps the heading it had instead of turning to the goal.
APPROACH_HEADING_HOLD: float = 1.5
# A walker slower than this (blocks a tick) over this many reads in a row has stopped.
APPROACH_STILL_SPEED: float = 0.01
APPROACH_STILL_READS: int = 3
# A stalled walker taps jump for this many ticks, at most once in APPROACH_HOP_GAP ticks.
APPROACH_HOP_TICKS: int = 3
APPROACH_HOP_GAP: int = 10
APPROACH_BOW: tuple[float, float] = (0.04, 0.10)
APPROACH_MAX_BOW: float = 1.5
APPROACH_PITCH: tuple[float, float] = (5.0, 12.0)
# Ground friction keeps 0.546 of a walker's velocity each tick, so letting go carries it 0.546 / 0.454 ticks of its speed further.
APPROACH_COAST_TICKS: float = 0.546 / 0.454
# The share of the opening turn toward the path that runs before the walking keys go down.
APPROACH_TURN_SHARE: tuple[float, float] = (0.3, 0.7)
# A carried approach keeps walking this long after arrival, so the next beat's own keys take over without a stop.
APPROACH_CARRY_TICKS: int = 6
# A mark right after a carried approach holds its keys this long while it reads, so the run goes on through it.
MARK_CARRY_TICKS: int = 30
# An approach to a moving entity re-reads where it is this often.
APPROACH_TARGET_READ_TICKS: int = 4
# Melee reach from the attacker's feet to the target's feet, with a little to spare.
APPROACH_REACH: float = 2.5
# Sparring keeps the mob inside this band of feet-to-feet distance, stepping in or back, and swings once it is within
# reach with the crosshair on it; swings are spaced like a player waiting out the attack cooldown.
SPAR_RANGE: tuple[float, float] = (2.0, 3.2)
SPAR_REACH: float = 3.1
SPAR_SWING_TICKS: tuple[int, int] = (13, 19)
SPAR_STEP_LEASE: int = 6
SPAR_LAG: int = 3
SPAR_TIMEOUT: int = 160
SPAR_FOLLOW_TICKS: int = 12
# A mob closing in faster than this (blocks a tick) is waited for rather than walked at.
SPAR_CLOSING: float = 0.03
# The newest projectile in flight near the actor: what a ranged take follows after the release.
PROJECTILE: str = 'projectile'
PROJECTILE_SELECTOR: str = '@e[type=#minecraft:impact_projectiles,nbt=!{inGround:1b},distance=..64,sort=nearest,limit=1]'
PROJECTILE_WAIT_TICKS: int = 4
# Height above an entity's feet that stands for its body: the framing check, a melee face turn and `near` all use it.
ENTITY_CENTRE: float = 1.0
# A strike waiting for the crosshair re-aims at where the tracked entity will come into reach, up to this many ticks on:
# the lagged pursuit alone trails a mob closing in or a runner passing at reach, so the crosshair never lands on it.
AIM_LOOKAHEAD_TICKS: int = 40
# Feet-to-feet distance at which the crosshair can rest on an entity (the 3 block interaction range, from the eye).
AIM_REACH: float = 2.6
# A re-aim comes once the crosshair is off by more than this share of the entity's angular width.
AIM_TOLERANCE: float = 0.35
# The capture tick cap assumes an approach to a moving entity covers at most this far.
UNKNOWN_APPROACH_BLOCKS: float = 16.0
GLANCE_HOLD: int = 8
# A glance comes back near where the eyes were, never onto the same pixel (deg).
GLANCE_RETURN_MISS: tuple[float, float] = (0.3, 1.2)
WINDOW_CLICK_TICKS: int = 8
UI_TIMEOUT: int = 100
WAIT_FOR_TIMEOUT: int = 100
# Verbs that act on an open screen. A control take whose ability never opened its screen skips them.
SCREEN_VERBS: frozenset[str] = frozenset({'window', 'point', 'drag', 'screenKey', 'mouse', 'hold', 'scroll', 'anvilName'})
STATE_CONDITIONS: frozenset[str] = frozenset({'inWater', 'swimming', 'onGround', 'airborne'})
UUID_REPLY: re.Pattern[str] = re.compile(r'\[I;\s*(-?\d+),\s*(-?\d+),\s*(-?\d+),\s*(-?\d+)\s*\]')
POS_REPLY: re.Pattern[str] = re.compile(r'\[\s*(-?[\d.Ee+-]+)d,\s*(-?[\d.Ee+-]+)d,\s*(-?[\d.Ee+-]+)d\s*\]')


class BeatTimeout(RuntimeError):
    pass


class TargetGone(BeatTimeout):
    """The entity a beat aims at is not in the world (it died, or never walked in): a failed attempt, not a broken lane."""


class BridgeClient(Protocol):
    def state(self) -> dict: ...

    def command(self, operation: str, **values: object) -> dict: ...


class RconClient(Protocol):
    def command(self, text: str) -> str: ...


@dataclass
class BeatContext:
    bridge: BridgeClient
    rcon: RconClient
    actor: str
    origin: tuple[float, float, float]
    wait_ticks: Callable[[int], None]
    events_since: Callable[[int], list[dict]]
    opponent: str = ''
    opponent_bridge: BridgeClient | None = None
    marks: dict[str, int] = field(default_factory=dict)
    seed: int = 0
    on_mark: Callable[[str], None] | None = None
    rng: random.Random | None = None
    # The control take replays the beats without the ability: what the ability would cause never comes, so a wait for it
    # ends at its timeout as a non-event and the beats that need the ability's screen are skipped.
    control: bool = False
    absent: list[str] = field(default_factory=list)
    # Told when a beat starts following a projectile, with its uuid and the ticks it is followed: the observer camera
    # follows it too.
    on_focus: Callable[[str, int], None] | None = None
    # True while the running beat is the last view move before the cause or the result.
    leading_payoff: bool = False
    # With `clock` (the actor's tick), one [verb, start tick, end tick] row per beat run: where a take's time went.
    clock: Callable[[], int] | None = None
    # True right after a mark: the next hold takes the mark's reads out of itself (TickWaiter.catch_up).
    behind: bool = False
    timeline: list[list[object]] = field(default_factory=list)
    # One [degrees, style, planned ticks, tick sent, tick the bridge reported it done, settle reads] row per turn.
    turns: list[list[object]] = field(default_factory=list)
    # The walking keys a carried approach left held, until a beat other than a mark runs.
    carry: dict[str, bool] | None = None
    cue_start: int | None = None
    # Position sample used by the attack decision, before the target recoils.
    spar_trigger: tuple[str, int, float] | None = None
    bow_release: int | None = None
    use_end: int | None = None
    # Current position of the actual result, where the camera has one to inspect.
    focus_point: Callable[[], tuple[float, float, float] | None] | None = None
    # Absolute timing for a filmed reaction, on the same client clock as the marks.
    opened: int | None = None
    wait_until: Callable[[int], None] | None = None

    def __post_init__(self) -> None:
        # dataclasses.replace passes the live generator on, so a bounded copy continues the same sequence.
        if self.rng is None:
            self.rng = random.Random(self.seed)

    @property
    def random(self) -> random.Random:
        assert self.rng is not None
        return self.rng

    def calm(self, tick: int) -> bool:
        """Whether a turn now is near the payoff: the last view move before the cause or the result, anything after the
        cause until the result settles, or within half a second after the cause or the result."""
        if self.leading_payoff:
            return True
        marks: list[int] = [self.marks[name] for name in (TRIGGER_MARK, RESULT_MARK) if name in self.marks]
        if not marks:
            return False
        if TRIGGER_MARK in self.marks and SETTLED_MARK not in self.marks:
            return True
        return tick - max(marks) <= PAYOFF_WINDOW_TICKS


def human_seed(take_id: str, attempt: int) -> int:
    """The first 8 bytes of sha256("<take id>#<attempt>") as a signed long."""
    return int.from_bytes(hashlib.sha256((take_id + '#' + str(attempt)).encode('utf-8')).digest()[:8], 'big', signed=True)


def look_angles(eye: tuple[float, float, float], target: tuple[float, float, float]) -> tuple[float, float]:
    dx: float = target[0] - eye[0]
    dy: float = target[1] - eye[1]
    dz: float = target[2] - eye[2]
    yaw: float = math.degrees(math.atan2(-dx, dz))
    pitch: float = math.degrees(-math.atan2(dy, math.hypot(dx, dz)))
    return yaw, pitch


def run_beats(entry: choreography.Entry, ctx: BeatContext) -> None:
    steps: list[dict] = ledge_strike(entry, hatch_drop(entry))
    steps = recover_between_blows(steps)
    # Let the aimed look finish the approach. Facing the path, stopping, then aiming again looks like hesitation.
    for index, (step, following) in enumerate(zip(steps, steps[1:])):
        if step['verb'] == 'approach' and following['verb'] in ('look', 'lookAt') and step.get('actor') == following.get('actor'):
            steps[index] = dict(step, face=False)
    if ctx.wait_until is not None and not entry.long_wait:
        if any(cmd.startswith('adaptqa demo walkin raider ') for cmd in entry.pre):
            steps = face_raider(steps)
        steps = meet_walker(entry, steps)
        steps = survey_before_use(steps)
        steps = paced_opening(steps)
        steps = held_glance(steps)
        steps = follow_through(steps)
        steps = drawn_aim(steps, entry.pre)
        steps = active_aim(steps, entry.pre)
        steps = pursue_effect(steps)
        steps = paced_reaction(steps)
    run_steps(steps, ctx)


def recover_between_blows(steps: list[dict]) -> list[dict]:
    """Let the wrist settle during a follow-up swing's recovery. Never rush the next hit."""
    result = steps.copy()
    for k, (action, move) in enumerate(zip(steps, steps[1:]), 1):
        if (action != dict(verb='click', key='attack') or move.get('verb') != 'look'
                or move.get('style') != 'pursuit' or 'actor' in move or 'recovery' in move):
            continue
        following = next((q for q in steps[k + 1:] if q['verb'] != 'mark'), None)
        if following == dict(verb='click', key='attack'):
            # The primary stroke is followed by a correction. Keep at least
            # the ten-tick hurt interval and any longer authored wind-up.
            result[k] = dict(move, recovery=max(10, move.get('ticks', 0)))
    return result


def ledge_strike(entry: choreography.Entry, steps: list[dict]) -> list[dict]:
    """Time a real mace swing during the short fall from a tower."""
    if entry.set not in ('kinetics-smash', 'kinetics-rebound') or len(steps) < 8:
        return steps
    if not any('weapon.mainhand with minecraft:mace' in line for line in entry.pre):
        return steps
    if any('actor' in step for step in steps[:8]):
        return steps
    look, wait, step, airborne, aim, reach, first, second = steps[:8]
    target = wait.get('near', {}).get('target')
    if (not target or wait['verb'] != 'waitFor' or airborne.get('state') != 'airborne'
            or reach['verb'] != 'waitFor' or not any(s.startswith('adaptqa demo walkin ' + target.removeprefix('tag:') + ' ') for s in entry.pre)):
        return steps
    high = entry.set == 'kinetics-rebound'
    if high:
        if (look.get('target') != target or step.get('to') != [0.5, 9.0, -0.9]
                or aim.get('target') != target or reach.get('near', {}).get('target') != target
                or first != dict(verb='click', key='attack')):
            return steps
    elif (look['verb'] != 'look' or step != dict(verb='press', hold=['forward'], ticks=6)
          or aim['verb'] not in ('lookAt', 'track') or aim.get('target', target) != target
          or reach.get('crosshair') != 'entity'):
        return steps
    # Follow from the lip. At five blocks above the mob, a four-block
    # spherical approach cue cannot fire. Measure the run-up on the ground.
    run = dict(verb='track', target=target, ticks=60, lag=2, wait=False)
    # During the six walking ticks and the fall the runner travels about
    # 1.7 blocks and an approaching adult husk another three. Start the
    # step while the target will still be in front of the player at reach.
    cue = dict(wait, groundApproach=7.4 if high else 6.4)
    # On the five-block ledge, use the authored spherical cue if it puts
    # the mob five to 6.4 blocks ahead. Tighter radii can put it under
    # the ledge and wider ones start the fall outside melee reach.
    if not high and math.hypot(5, 5) <= wait['near']['within'] <= math.hypot(5, 6.4):
        cue = wait
    stride = dict(verb='press', hold=['forward'], ticks=11) if high else step
    pursuit = dict(verb='track', target=target, ticks=21 if high else 16, lag=1, wait=False)
    # The lower platform's target is walking toward the player along +Z.
    # Lead the centre of its body slightly during the descent.
    if not high:
        pursuit['offset'] = [0.0, -0.24, 0.18]
    swing = dict(verb='waitFor', crosshair='entity', airborneHit=True, timeout=21 if high else 15)
    actions = steps[6:]
    if first == dict(verb='mark', name='trigger') and second == dict(verb='click', key='attack'):
        # The mark takes several ticks to sample. Start sampling as the hand swings.
        actions = [second, first, *steps[8:]]
    elif first != dict(verb='click', key='attack'):
        return steps
    return [run, cue, stride, airborne, pursuit, swing, *actions]


def hatch_drop(entry: choreography.Entry) -> list[dict]:
    """Watch for the enemy during the mace descent. Landing first is a missed attack."""
    steps = list(entry.beats)
    if len(steps) < 6 or steps[0].get('pitch') not in (80, 81) or steps[1] != dict(verb='click', key='use'):
        return steps
    preparation = [*entry.pre, *(q.get('text', '') for q in entry.prelude)]
    if not any('spruce_trapdoor' in line for line in preparation) or not any('minecraft:mace' in line for line in preparation):
        return steps
    k = 3 if steps[2]['verb'] == 'press' else 2
    aim, wait = steps[k:k + 2]
    if (aim['verb'] != 'look' or set(aim) - {'verb', 'pitch', 'yaw', 'ticks'} or not 50 <= aim['pitch'] <= 65
            or wait.get('crosshair') != 'entity' or wait['verb'] != 'waitFor' or 'actor' in wait):
        return steps
    # A 9 block fall takes about 16 ticks. The camera stroke runs concurrently
    # with the crosshair check, leaving the normal input latency for the swing.
    steps[k] = dict(aim, fallingAim=True)
    steps[k + 1] = dict(wait, airborneHit=True, timeout=max(wait['timeout'], 21))
    # Sample the trigger on the actual swing, as in spar(), so measuring the event
    # cannot hold up the player's hand until after landing.
    if steps[k + 2:k + 4] == [dict(verb='mark', name='trigger'), dict(verb='click', key='attack')]:
        steps[k + 2], steps[k + 3] = steps[k + 3], steps[k + 2]
    return steps


def face_raider(steps: list[dict]) -> list[dict]:
    """Follow a charging husk in one turn while giving ground. The actual attack is still required."""
    if len(steps) < 6:
        return steps
    scan, aim, near, trigger, response = steps[:5]
    if (scan['verb'] != 'look' or aim['verb'] != 'look'
            or any(set(step) - {'verb', 'yaw', 'pitch', 'ticks'} for step in (scan, aim))
            or abs(wrap_degrees(aim['yaw'] - scan['yaw'])) > 12.0
            or near['verb'] != 'waitFor' or near.get('near', {}).get('target') != 'tag:raider'
            or not 2.6 <= near['near']['within'] <= 2.8 or 'actor' in near
            or trigger != {'verb': 'mark', 'name': TRIGGER_MARK}):
        return steps
    shield = response.get('hold') == ['use'] and response['verb'] == 'press' and 'actor' not in response
    if not shield and (response['verb'] != 'look' or 'actor' in response):
        return steps
    turn = dict(aim, style='pursuit', ticks=12, scan=True)
    # A short retreat buys time for the enemy to close in full view.
    retreat = dict(verb='press', hold=['back'], ticks=13)
    if shield:
        # Raise the shield before contact, then keep waiting for the actual close approach.
        raise_at = dict(near, near=dict(near['near'], within=3.65))
        return [turn, retreat, raise_at, trigger, response, near, *steps[5:]]
    return [turn, retreat, *steps[2:]]


def meet_walker(entry: choreography.Entry, steps: list[dict]) -> list[dict]:
    """Start pursuing a single incoming melee opponent before it reaches the player."""
    fallback = moving_attack(steps)
    walkers = [cmd.split() for cmd in entry.pre if cmd.startswith('adaptqa demo walkin ')]
    if (len(walkers) != 1 or len(walkers[0]) < 8 or entry.long_wait
            or walkers[0][7] not in {'minecraft:zombie', 'minecraft:husk', 'minecraft:zombie_villager',
                                     'minecraft:wither_skeleton', 'minecraft:vindicator'}):
        return fallback
    target = choreography.TAG_PREFIX + walkers[0][3]
    start = int(bool(steps and steps[0].get('hold') == ['sneak'] and steps[0]['verb'] == 'press'
                     and set(steps[0]) == {'verb', 'hold', 'ticks'}))
    opening = steps[start:]
    if (len(opening) < 3 or opening[0]['verb'] != 'look' or set(opening[0]) != {'verb', 'yaw', 'pitch'}
            or 'actor' in opening[1]):
        return fallback
    attack = moving_attack(opening)
    if (attack[1]['verb'] == 'spar' and attack[1].get('nearLimit') is not None
            and attack[1]['target'] == target):
        return [*steps[:start], attack[0], dict(attack[1], pursuing=True), *attack[2:]]
    if start:
        return fallback

    # The enemy covers the last few blocks. A second approach here put the
    # camera inside its body and let the first blow land during the turn.
    cue = next((k for k, s in enumerate(opening[:5]) if s.get('sound') in
                ('minecraft:entity.player.hurt', 'minecraft:item.shield.block')), None)
    if (cue is None or cue < 2 or len(opening) <= cue + 2
            or opening[cue]['verb'] != 'waitFor' or 'actor' in opening[cue]
            or opening[cue + 1] != dict(verb='mark', name=TRIGGER_MARK)
            or opening[cue + 2]['verb'] not in ('idle', 'track')):
        return fallback
    near = shield = chase = None
    for step in opening[1:cue]:
        if 'actor' in step:
            return fallback
        if (step['verb'] == 'waitFor' and step.get('near', {}).get('target') == target
                and set(step) <= {'verb', 'near', 'timeout'} and near is None):
            near = step
        elif (step['verb'] == 'approach' and step.get('target') == target
              and set(step) == {'verb', 'target', 'stop'} and step['stop'] <= 2.5):
            continue
        elif (step['verb'] == 'track' and step.get('target') == target
              and step.get('wait') is False and chase is None):
            chase = step
        elif (step['verb'] == 'press' and step.get('hold') == ['use']
              and near is not None and shield is None):
            shield = step
        else:
            return fallback
    if near is None or (shield is not None) != (opening[cue]['sound'] == 'minecraft:item.shield.block'):
        return fallback
    if chase is None:
        chase = dict(verb='track', target=target, ticks=60, lag=3, wait=False)
    # Start tracking while the opponent closes. Keep both the actual distance
    # check and the hit or shield sound. Only a real impact starts the backstep.
    approach = [opening[0], dict(chase, ticks=max(60, chase['ticks'])), near]
    if shield is not None:
        approach.append(shield)
    return [*approach, dict(opening[cue], recoil=True), *opening[cue + 1:]]


def moving_attack(steps: list[dict]) -> list[dict]:
    """Track an approaching opponent during the walk to melee range, with the original strike conditions."""
    if len(steps) < 3 or steps[0]['verb'] != 'look' or 'actor' in steps[0]:
        return steps
    index = 3 if len(steps) >= 4 and steps[3]['verb'] == 'spar' else 2
    attack = steps[index]
    if attack['verb'] != 'spar' or 'actor' in attack or not attack['target'].startswith(choreography.TAG_PREFIX):
        return steps
    target = attack['target']
    low, high = attack.get('range', SPAR_RANGE)
    wait = None
    for step in steps[1:index]:
        if (step['verb'] == 'waitFor' and set(step) <= {'verb', 'near', 'timeout'}
                and step.get('near', {}).get('target') == target and 'timeout' in step and wait is None):
            wait = step
        elif (step['verb'] == 'approach' and set(step) == {'verb', 'target', 'stop'}
              and step['target'] == target):
            high = min(high, step['stop'])
        else:
            return steps
    if wait is None:
        return steps
    high = min(high, wait['near']['within'])
    if high - low < 0.4:
        return steps
    # The same target is tracked actively instead of idling until it is already
    # inside the requested radius. Do not spend any of the attack's swing budget
    # on the extra approach. Keep the original trigger, cooldown gaps and count.
    fight = dict(attack, range=[low, high], nearLimit=wait['near']['within'],
                 timeout=attack.get('timeout', SPAR_TIMEOUT) + wait['timeout'])
    return [steps[0], fight, *steps[index + 1:]]


def survey_before_use(steps: list[dict]) -> list[dict]:
    """Start drawing the bow or raising the item after one broad survey. Keep all timed inputs and precise aim."""
    if len(steps) < 4:
        return steps
    scan = steps[0]
    if (scan['verb'] != 'look' or set(scan) - {'verb', 'yaw', 'pitch', 'ticks'}
            or not 8 <= scan.get('ticks', 0) <= 16):
        return steps
    k = 1
    if steps[k]['verb'] == 'idle' and set(steps[k]) == {'verb', 'ticks'}:
        k += 1
    held = steps[k]
    if held['verb'] == 'press':
        if held.get('hold') not in (['use'], ['sneak']) or 'actor' in held:
            return steps
        k += 1
    if (steps[k]['verb'] not in ('look', 'lookAt') or 'actor' in steps[k] or 'style' in steps[k]
            or k + 1 >= len(steps) or steps[k + 1]['verb'] not in ('mark', 'idle', 'click', 'press')):
        return steps
    if k == 2 and steps[1]['verb'] == 'idle' and steps[3].get('name') == TRIGGER_MARK:
        return steps  # paced_opening handles the single scan and pause
    return [dict(scan, style='pursuit', ticks=round(scan['ticks'] * 0.75), scan=True), *steps[1:]]


def paced_opening(steps: list[dict]) -> list[dict]:
    """Let the player scan the scene before aiming. Keep the full correction onto the actual target."""
    if len(steps) < 4:
        return steps
    scan, pause, aim, cue = steps[:4]
    if (scan.get('verb') != 'look' or pause.get('verb') != 'idle' or aim.get('verb') not in ('look', 'lookAt')
            or cue.get('verb') != 'mark' or cue.get('name') != TRIGGER_MARK
            or set(scan) - {'verb', 'yaw', 'pitch', 'ticks'} or 'actor' in pause or 'actor' in aim
            or 'style' in aim or not 8 <= scan.get('ticks', 0) <= 16):
        return steps
    # The bridge treats ticks as the minimum primary stroke, then adds the wrist correction
    # and its reaction gap. A broad scan needs less of a primary stroke than a precise aim.
    scan = dict(scan, style='pursuit', ticks=round(scan['ticks'] * 0.75), scan=True)
    # A long pause between scanning and aiming reads as a second start.
    if set(pause) == {'verb', 'ticks'} and pause['ticks'] > 6:
        pause = dict(pause, ticks=5)
    return [scan, pause, aim, *steps[3:]]


def drawn_aim(steps: list[dict], pre) -> list[dict]:
    """Draw first, aim deliberately, and let the full bow draw finish on the input clock."""
    if len(steps) < 5 or not any(line.endswith((' hotbar.0 with minecraft:bow', ' weapon.mainhand with minecraft:bow')) for line in pre):
        return steps
    scan, draw, aim = steps[:3]
    if (not scan.get('scan') or draw.get('hold') != ['use'] or set(draw) != {'verb', 'ticks', 'hold'}
            or draw['verb'] != 'press' or not 22 <= draw['ticks'] <= 30
            or aim['verb'] not in ('look', 'lookAt') or not 14 <= aim.get('ticks', 0) <= 25
            or set(aim) - {'verb', 'offset', 'yaw', 'pitch', 'ticks', 'aimError'}):
        return steps
    mark = 4 if steps[3]['verb'] == 'idle' and set(steps[3]) == {'verb', 'ticks'} else 3
    if steps[mark] != dict(verb='mark', name=TRIGGER_MARK):
        return steps
    # Aim after the initial pull and use the remainder of the draw to steady the hand.
    # Keep the original release, aim point, tolerance and any checks after the trigger.
    return [scan, dict(draw, bowDraw=True), dict(aim, ticks=7, style='pursuit'),
            dict(verb='wait', bowRelease=True), *steps[mark:]]


def active_aim(steps: list[dict], pre) -> list[dict]:
    """Keep the real key hold or weapon cooldown while the player's eyes follow the action."""
    if len(steps) < 4:
        return steps
    trigger = dict(verb='mark', name=TRIGGER_MARK)
    strike = dict(verb='click', key='attack')
    def plain(turn):
        return turn['verb'] == 'look' and set(turn) == {'verb', 'yaw', 'pitch', 'ticks'}
    if (len(steps) >= 7 and steps[1] == steps[3] == steps[6] == strike and steps[5] == trigger
            and all(plain(steps[k]) for k in (0, 2, 4))
            and all(10 <= steps[k]['ticks'] <= 15 for k in (2, 4))):
        # Let the primary stroke and its small correction run *during* the
        # weapon recovery. The click still waits for both the aim and the gap.
        result = steps.copy()
        for k in (2, 4):
            result[k] = dict(steps[k], style='pursuit', ticks=6, recovery=steps[k]['ticks'])
        return result
    if (len(steps) >= 6 and steps[0].get('scan') and steps[1]['verb'] == 'idle'
            and steps[3] == strike and plain(steps[4]) and 10 <= steps[4]['ticks'] <= 16
            and steps[5] == trigger):
        return [*steps[:4], dict(steps[4], ticks=7, style='pursuit'), *steps[5:]]
    if (plain(steps[0]) and steps[1] == dict(verb='click', key='use') and plain(steps[2])
            and steps[3].get('sound') == 'minecraft:entity.fishing_bobber.splash'
            and steps[3]['verb'] == 'waitFor' and 'actor' not in steps[3]):
        return [dict(steps[0], style='pursuit', ticks=7), steps[1],
                dict(steps[2], style='pursuit', ticks=6), *steps[3:]]
    scan, hold, move = steps[:3]
    if (not scan.get('scan') or set(hold) != {'verb','hold','ticks'} or hold['verb'] != 'press'
            or hold['hold'] != ['use'] or not 32 <= hold['ticks'] <= 40 or not plain(move)
            or not 14 <= move['ticks'] <= 36):
        return steps
    item = re.compile(r' (?:hotbar[.]0|weapon[.]mainhand) with minecraft:(?:potion|cooked_beef|cooked_cod|golden_carrot)(?:\[| |$)')
    if not any(item.search(cmd) for cmd in pre):
        return steps
    mark = 4 if steps[3]['verb'] == 'idle' and set(steps[3]) == {'verb', 'ticks'} else 3
    if mark >= len(steps) or steps[mark] != trigger:
        return steps
    # Look up from the food or bottle midway through consuming it. Do not
    # switch slots, interrupt use, or sample the result before the full hold.
    return [scan, dict(hold, consuming=True), dict(move, style='pursuit', ticks=7),
            dict(verb='wait', consumed=True), *steps[mark:]]


def pursue_effect(steps: list[dict]) -> list[dict]:
    """Follow a single result between the input and the first result snapshot."""
    start = next((k for k,s in enumerate(steps) if s == dict(verb='mark', name=TRIGGER_MARK)), None)
    end = next((k for k,s in enumerate(steps) if s == dict(verb='mark', name=RESULT_MARK)), None)
    if start is None or end is None or start >= end:
        return steps
    moves = [k for k in range(start+1, end) if steps[k]['verb'] == 'look']
    if len(moves) != 1:
        return steps
    k = moves[0]
    move = steps[k]
    if set(move) != {'verb', 'yaw', 'pitch', 'ticks'} or not 11 <= move['ticks'] <= 18:
        return steps
    for s in steps[start+1:k]:
        if 'actor' in s or s['verb'] not in ('mark', 'idle', 'tap', 'press', 'click'):
            return steps
        if s['verb'] == 'press' and s.get('hold') not in (['forward'], ['right'], ['left'], ['back']):
            return steps
    if any(set(s) != {'verb', 'ticks'} or s['verb'] != 'idle' for s in steps[k+1:end]):
        return steps
    return [*steps[:k], dict(move, ticks=round(move['ticks'] * 0.55), style='pursuit'), *steps[k+1:]]


def follow_through(steps: list[dict]) -> list[dict]:
    """Allow for the wrist correction when looking from a survey to the target or following a completed click."""
    result = steps[:]
    if (len(steps) >= 3 and steps[2] == dict(verb='mark', name=TRIGGER_MARK)
            and all(s['verb'] == 'look' and set(s) == {'verb', 'ticks', 'yaw', 'pitch'}
                    and 10 <= s['ticks'] <= 20 for s in steps[:2])):
        result[:2] = [dict(s, style='pursuit', ticks=round(s['ticks'] * 0.62)) for s in steps[:2]]
    if len(steps) >= 4 and steps[0].get('scan') and steps[1]['verb'] == 'idle' and steps[3] == dict(verb='mark', name=TRIGGER_MARK):
        aim = steps[2]
        if (aim['verb'] in ('look', 'lookAt') and 10 <= aim.get('ticks', 0) <= 18
                and set(aim) <= {'verb', 'offset', 'yaw', 'pitch', 'ticks', 'aimError'}):
            # The bridge still aims at the exact authored position, at the original velocity limit.
            # A 12-tick primary with a second correction can occupy more than a second.
            result[2] = dict(aim, ticks=round(aim['ticks'] * 0.65))
    trigger = next((i for i, q in enumerate(steps) if q == dict(verb='mark', name=TRIGGER_MARK)), None)
    if trigger is None or trigger + 4 >= len(steps):
        return result
    click = steps[trigger + 1]
    if click not in (dict(verb='click', key='attack'), dict(verb='click', key='use')):
        return result
    k = trigger + 2
    if steps[k]['verb'] == 'idle':
        k += 1
    move = steps[k]
    if (move['verb'] != 'look' or set(move) != {'verb', 'ticks', 'yaw', 'pitch'}
            or not 8 <= move['ticks'] <= 22 or steps[k + 1]['verb'] != 'idle'):
        return result
    k_end = k + 2
    while k_end < len(steps) and steps[k_end]['verb'] == 'idle':
        k_end += 1
    if k_end < len(steps) and steps[k_end] == dict(verb='mark', name=RESULT_MARK):
        result[k] = dict(move, style='pursuit', ticks=round(move['ticks'] * 0.58))
    return result


def held_glance(steps: list[dict]) -> list[dict]:
    """Budget the primary stroke of a look made during a sustained action. Keep hand inputs intact."""
    trigger = next((i for i, q in enumerate(steps) if q == dict(verb='mark', name=TRIGGER_MARK)), None)
    if trigger is None or trigger + 4 >= len(steps):
        return steps
    key, move = steps[trigger + 1:trigger + 3]
    if (key['verb'] != 'press' or set(key) != {'verb', 'ticks', 'hold'}
            or key['hold'] not in (['attack'], ['sneak'], ['forward']) or key['ticks'] < 10
            or move['verb'] != 'look' or set(move) != {'verb', 'yaw', 'pitch', 'ticks'}
            or not 13 <= move['ticks'] <= 22):
        return steps
    after = trigger + 3
    while after < len(steps) and steps[after]['verb'] == 'idle':
        after += 1
    if after == trigger + 3 or after >= len(steps) or steps[after] != dict(verb='mark', name=RESULT_MARK):
        return steps
    # The bridge adds easing and secondary corrections after the primary.
    # A 32 degree swing with a 17 tick primary took 29 ticks at the median.
    # Keep the velocity cap, full destination, held input and all gameplay waits.
    adjusted = dict(move, style='pursuit', ticks=round(move['ticks'] * 0.53))
    return [*steps[:trigger + 2], adjusted, *steps[trigger + 3:]]


def paced_reaction(steps: list[dict]) -> list[dict]:
    """Give the final look and its pauses one shared interval. Never shorten an action or a gameplay wait."""
    result = next((i for i, step in enumerate(steps) if step.get('verb') == 'mark' and step.get('name') == RESULT_MARK), None)
    if result is None or steps[-1].get('verb') != 'mark' or steps[-1].get('name') != SETTLED_MARK:
        return steps
    reaction = steps[result + 1:-1]
    if not reaction or not all(step['verb'] in ('look', 'lookAt', 'track', 'point', 'idle', 'wait', 'watch', 'glance',
                                                'screenKey', 'press') for step in reaction):
        return steps
    # After closing the crafting grid, let the eye drop to the new item in hand.
    # Do this only on a terminal close, when no further input depends on the aim.
    if (len(reaction) == 3 and reaction[0]['verb'] == 'idle'
            and reaction[1] == {'verb': 'screenKey', 'key': 'escape'} and reaction[2]['verb'] == 'idle'):
        reaction.insert(2, {'verb': 'look', 'inspectHand': True, 'yaw': 0.0, 'pitch': 0.0})
    # A final inspection of a fixed block can be a single smooth look. Keep its
    # authored destination and any aim tolerance. Do not change looks that lead to an input.
    if (len(reaction) in (2, 3) and reaction[0]['verb'] in ('idle', 'wait')
            and reaction[1]['verb'] == 'lookAt' and set(reaction[1]) <= {'verb', 'offset', 'aimError'}
            and (len(reaction) == 2 or reaction[2]['verb'] in ('idle', 'wait'))):
        reaction[1] = dict(reaction[1], style='pursuit', ticks=7, inspectBlock=True)
    # The initial pause includes the time spent measuring the result. Count the final pause from the same instant.
    if len(reaction) > 1 and reaction[0]['verb'] in ('idle', 'wait') and reaction[1]['verb'] in VIEW_VERBS | {'point', 'track'}:
        # A final glance is relative to where the player ended up. A chase, jump or knockback can
        # leave the original yaw far behind them. Never retarget an interaction, a tracking shot,
        # a look at an explicit block or a turn followed by any further input.
        if (len(reaction) == 3 and reaction[2]['verb'] in ('idle', 'wait') and reaction[1]['verb'] == 'look'
                and set(reaction[1]) <= {'verb', 'yaw', 'pitch', 'ticks'}):
            reaction[1] = dict(reaction[1], finalGlance=True)
        # A single pursuit across the completed effect has no further input to line up.
        # Keep its authored endpoint and speed, but share the pause across the whole hold.
        if (len(reaction) == 3 and reaction[2]['verb'] == 'idle' and reaction[0]['verb'] == 'idle'
                and reaction[1].get('style') == 'pursuit' and reaction[1]['verb'] == 'look'
                and set(reaction[1]) == {'verb', 'yaw', 'pitch', 'style', 'ticks'}
                and 6 <= reaction[1]['ticks'] <= 10):
            reaction[0] = dict(reaction[0], closingSweep=True)
        # A short, authored look back can land near the end of the hold. Leave longer turns
        # and moving targets the rest of the interval, so tracking begins as soon as the result appears.
        late_look: bool = (len(reaction) <= 3 and reaction[1]['verb'] == 'look' and int(reaction[0]['ticks']) >= 12)
        reaction[0] = dict(reaction[0], reactionStart=True, lateLook=late_look, nextLook=reaction[1])
    if reaction[-1]['verb'] in ('idle', 'wait'):
        reaction[-1] = dict(reaction[-1], reactionEnd=True)
    else:
        reaction.append({'verb': 'wait', 'reactionEnd': True})
    return steps[:result + 1] + reaction + steps[-1:]


def reaction_delay(beat: dict, ctx: BeatContext) -> int:
    """Leave the viewer time to read the result before a glance. Start a longer pursuit sooner."""
    authored: int = int(beat['ticks'])
    default: int = min(authored, 14 if beat.get('lateLook') else 6)
    move: dict = beat.get('nextLook') or {}
    if move.get('inspectBlock') and ctx.focus_point is not None:
        state = ctx.bridge.state()
        goal = look_angles(eye_of(state), origin_point(ctx.origin, move['offset']))
        angle = turn_angle(current_aim(state), goal)
        # Measured 12–25 degree looks commonly need a second wrist
        # correction. The first stroke alone underestimates these by 8 ticks.
        primary = math.ceil(MIN_JERK_PEAK * angle * 20.0 / PAYOFF_MAX_SPEED)
        return max(3, min(13, 21 - primary - (9 if angle >= 10 else 0)))
    if move.get('finalGlance') and ctx.focus_point is not None:
        # This pause and the settle below share a single interval with the look. An explicit
        # interaction or a second view beat always follows its own authored timing.
        delay = random.Random(str(ctx.seed) + ':inspect').randint(13, 14)
        elapsed = ctx.marks.get(RESULT_MARK, 0) - ctx.marks.get(TRIGGER_MARK, 0)
        if TRIGGER_MARK in ctx.marks and elapsed >= 27:
            # A slow impact already gave the eye time to follow the moving subject.
            delay -= 4
        elif ctx.opened is not None and TRIGGER_MARK in ctx.marks:
            # In faster takes let the result register while the hand rests, then check
            # the subject during the second half of the hold so the ending stays alive.
            since_start = ctx.marks[RESULT_MARK] - ctx.opened
            delay += 4 if since_start < 59 else 2
        return delay
    if move.get('verb') not in ('look', 'lookAt') or move.get('actor') == choreography.OPPONENT:
        return default
    if move.get('verb') == 'look' and ('yaw' not in move or 'pitch' not in move):
        return default
    if move.get('verb') == 'lookAt' and 'offset' not in move:
        return default
    state: dict = ctx.bridge.state()
    if 'yaw' not in (state.get('aim') or state.get('position') or {}):
        return default
    if move['verb'] == 'lookAt':
        target: tuple[float, float] = look_angles(eye_of(state), origin_point(ctx.origin, move['offset']))
    else:
        target = float(move['yaw']), float(move['pitch'])
    angle: float = turn_angle(current_aim(state), target)
    if (beat.get('closingSweep') and ctx.opened is not None and not state.get('screen')
            and TRIGGER_MARK in ctx.marks and 5.0 <= angle <= 20.0):
        # Let the viewer register the result before following it. Leave room for a wrist
        # correction on a wider sweep and start sooner when the effect itself took longer.
        result = ctx.marks[RESULT_MARK]
        first = 22 if result - ctx.opened < 60 else 20
        if result - ctx.marks[TRIGGER_MARK] >= 27:
            first = 17
        return max(authored, first - int(move['ticks']) - (2 if angle > 12 else 0))
    if angle > PAYOFF_TURN_DEGREES:
        # The bridge caps the pursuit's peak velocity. Reserve room for its easing and final correction.
        pursuit: int = math.ceil(MIN_JERK_PEAK * angle * 20.0 / PAYOFF_MAX_SPEED)
        return min(authored, max(3, min(8, 16 - pursuit)))
    # Small looks land quickly. Keeping them until the second half avoids a long motionless finish.
    delay: int = 13 if angle < 10.0 else 10
    return min(authored, delay)


def reaction_pause(beat: dict, ctx: BeatContext) -> None:
    assert ctx.wait_until is not None
    start = ctx.marks[RESULT_MARK]
    if beat.get('reactionStart'):
        ctx.wait_until(start + reaction_delay(beat, ctx))
        return
    timing = random.Random(str(ctx.seed) + ':reaction')
    duration = timing.randint(22, 25)
    if ctx.opened is not None:
        duration = max(duration, min(27, ctx.opened + 82 - start))
        if TRIGGER_MARK in ctx.marks:
            # Reserve the quiet ending after a slow effect. Never interrupt the
            # intervening look or shorten a gameplay wait to hit this deadline.
            elapsed = start - ctx.marks[TRIGGER_MARK]
            minimum = max(21, min(27, ctx.opened + 82 - start))
            duration = max(minimum, min(duration, 52 - elapsed))
    ctx.wait_until(start + duration)


def set_drift(bridge: BridgeClient, beat: dict) -> None:
    """Drift on, at the beat's own `drift` amplitude in degrees when it names one."""
    if 'drift' in beat:
        bridge.command('drift', on=True, amplitude=float(beat['drift']))
    else:
        bridge.command('drift', on=True)


VIEW_VERBS: frozenset[str] = frozenset({'look', 'lookAt', 'glance', 'watch', 'approach'})


def leading_payoff(steps: list[dict]) -> set[int]:
    """Indexes of the last view move before each `trigger` or `result` mark."""
    leading: set[int] = set()
    last: int | None = None
    for index, beat in enumerate(steps):
        if beat.get('verb') in VIEW_VERBS:
            last = index
        elif beat.get('verb') == 'mark' and beat.get('name') in (TRIGGER_MARK, RESULT_MARK) and last is not None:
            leading.add(last)
            last = None
    return leading


def run_steps(steps: list[dict], ctx: BeatContext) -> None:
    leading: set[int] = leading_payoff(steps)
    # One clock read per beat: a beat starts where the one before it ended. Each read is a bridge round trip, which on a
    # loaded host cost a tick and stretched every take.
    began: int | None = ctx.clock() if ctx.clock is not None else None
    ctx.cue_start = None
    release: int | None = None
    for index, beat in enumerate(steps):
        # An immediate cue may arrive during the input reply or the mark's snapshot.
        # Only a directly following wait can consume it, once, on the actor's clock.
        verb: str = beat['verb']
        if verb in ('click', 'tap', 'keys', 'press') and beat.get('actor') != choreography.OPPONENT:
            ctx.cue_start = began
        elif verb not in ('mark', 'waitFor') and not (verb == 'track' and beat.get('wait') is False):
            ctx.cue_start = None
        # A held bow can release during a tracking movement. Listen from the expected
        # release, never from the start of the draw or a previous shot.
        if (verb == 'press' and beat.get('hold') == ['use'] and beat.get('ticks', 0) >= 20
                and beat.get('actor') != choreography.OPPONENT and began is not None):
            release = began + beat['ticks'] - 1
        elif verb == 'waitFor':
            if (release is not None and began is not None and 0 <= began - release <= 12
                    and beat.get('sound') == 'minecraft:entity.arrow.shoot'
                    and beat.get('actor') != choreography.OPPONENT):
                ctx.cue_start = release
            release = None
        elif verb not in ('look', 'lookAt', 'track', 'watch', 'mark') or 'actor' in beat:
            release = None
        ctx.leading_payoff = index in leading
        if beat['verb'] != 'mark':
            ctx.carry = None
        try:
            run_beat(beat, ctx)
            ctx.behind = beat['verb'] == 'mark'
            if ctx.clock is not None:
                ended: int = ctx.clock()
                ctx.timeline.append([str(beat['verb']), began, ended])
                began = ended
        except TargetGone as gone:
            # Without the ability the mob can die to plain hits or never be set on fire; the control take goes on.
            if not ctx.control:
                raise
            ctx.absent.append(beat['verb'] + ' skipped: ' + str(gone))
        finally:
            ctx.leading_payoff = False


def run_beat(beat: dict, ctx: BeatContext) -> None:
    verb: str = beat['verb']
    bridge: BridgeClient = client_for(beat, ctx)
    if verb == 'window' and beat['action'] in (*choreography.WINDOW_SLOT_ACTIONS, 'button'):
        # Opening a server container needs a round trip after the hand swing. Both takes must see it before clicking.
        for poll in range(11):
            if bridge.state().get('container') is not None:
                break
            if poll == 10:
                if ctx.control:
                    ctx.absent.append('window skipped: no screen open in the control take')
                    return
                raise BeatTimeout('Inventory did not open within 10 ticks')
            ctx.wait_ticks(1)
    elif ctx.control and verb in SCREEN_VERBS and not bridge.state().get('screen'):
        ctx.absent.append(verb + ' skipped: no screen open in the control take')
        return
    if beat.get('consuming'):
        reply = bridge.command('keys', use=True, leaseTicks=beat['ticks'])
        start = reply.get('ticks')
        if type(start) is not int:
            start = int(bridge.state()['ticks'])
        ctx.use_end = start + beat['ticks']
        ctx.wait_until(start + beat['ticks'] // 2)
        return
    if beat.get('consumed'):
        if ctx.use_end is None:
            raise BeatTimeout('No held item use to finish')
        ctx.wait_until(ctx.use_end)
        ctx.use_end = None
        return
    if beat.get('bowDraw'):
        reply = bridge.command('keys', use=True, leaseTicks=beat['ticks'])
        start = reply.get('ticks')
        if type(start) is not int:
            start = int(bridge.state()['ticks'])
        ctx.bow_release = start + beat['ticks']
        ctx.wait_until(start + max(4, beat['ticks'] - 19))
        return
    if beat.get('bowRelease'):
        if ctx.bow_release is None:
            raise BeatTimeout('No bow draw to release')
        ctx.wait_until(ctx.bow_release)
        ctx.bow_release = None
        return
    if beat.get('reactionStart') or beat.get('reactionEnd'):
        if 'drift' in beat:
            set_drift(bridge, beat)
        reaction_pause(beat, ctx)
    elif verb == 'look':
        recovery = int(bridge.state()['ticks']) + beat['recovery'] if 'recovery' in beat else None
        beat_turn(bridge, float(beat['yaw']), float(beat['pitch']), beat, DEFAULT_TARGET_SIZE, ctx)
        if recovery is not None:
            ctx.wait_until(recovery)
    elif verb == 'lookAt':
        look_at(beat, bridge, ctx)
    elif verb == 'approach':
        approach(beat, bridge, ctx)
    elif verb == 'spar':
        spar(beat, bridge, ctx)
    elif verb == 'glance':
        glance(beat, bridge, ctx)
    elif verb == 'track':
        track(beat, bridge, ctx, int(beat['ticks']), 'point')
    elif verb == 'idle':
        set_drift(bridge, beat)
        hold(ctx, int(beat['ticks']))
    elif verb == 'watch':
        watch(beat, bridge, ctx)
    elif verb in ('keys', 'press'):
        names: list[str] = list(beat['hold'])
        ticks: int = int(beat['ticks'])
        if 'sneak' in names and any(key in names for key in ('swapHands', 'attack', 'use')):
            # Shift is a modifier. Its seeded two-tick onset and the movement packet carrying
            # the new pose must arrive before the swing, use or hand swap.
            lead: int = random.Random(f'{ctx.seed}:crouch:{len(ctx.timeline)}').randint(3, 4)
            bridge.command('keys', sneak=True, leaseTicks=lead + ticks + 2)
            ctx.wait_ticks(lead)
            names.remove('sneak')
        if verb == 'keys':
            hold_keys(bridge, ctx.wait_ticks, names, ticks)
        else:
            press_keys(bridge, names, list(beat.get('off', [])), ticks)
    elif verb == 'tap':
        hold_keys(bridge, ctx.wait_ticks, [str(beat['key'])], int(beat.get('ticks', 2)))
    elif verb == 'click':
        bridge.command('click', key=beat['key'])
    elif verb == 'wait':
        if 'drift' in beat:
            set_drift(bridge, beat)
        hold(ctx, int(beat['ticks']))
    elif verb == 'waitFor':
        wait_for(beat, ctx)
    elif verb == 'command':
        ctx.rcon.command(fill_names(str(beat['text']), ctx.actor, ctx.opponent))
    elif verb == 'hit':
        ctx.rcon.command('adaptqa demo hit ' + ctx.actor + ' ' + str(beat['amount']))
    elif verb == 'slot':
        bridge.command('slot', index=int(beat['index']))
    elif verb == 'window':
        window(beat, bridge, ctx.wait_ticks)
    elif verb == 'anvilName':
        bridge.command('anvil-name', text=str(beat['text']))
    elif verb == 'mark':
        mark(str(beat.get('name', 'marker')), bridge, ctx)
    elif verb == 'keybind':
        bridge.command('keybind', name=str(beat['name']))
    elif verb == 'chat':
        bridge.command('chat', command=str(beat['text']))
    elif verb == 'chatVisibility':
        bridge.command('chat-visibility', value=str(beat['value']))
    elif verb == 'point':
        point(beat, bridge, ctx.wait_ticks)
    elif verb == 'mouse':
        bridge.command('mouse', action=str(beat.get('action', 'click')), button=int(beat.get('button', 0)))
    elif verb == 'hold':
        bridge.command('mouse', action='down', button=int(beat.get('button', 0)))
        try:
            # Holds start at the actual button press. A late menu response must not shorten one.
            wait: Callable[[int], None] = getattr(ctx.wait_ticks, 'fresh', ctx.wait_ticks)
            wait(int(beat['ticks']))
        finally:
            bridge.command('mouse', action='up', button=int(beat.get('button', 0)))
    elif verb == 'drag':
        drag(beat, bridge, ctx.wait_ticks)
    elif verb == 'screenKey':
        if beat.get('mods'):
            bridge.command('screen-key', key=str(beat['key']), action=str(beat.get('action', 'tap')), mods=list(beat['mods']))
        else:
            bridge.command('screen-key', key=str(beat['key']), action=str(beat.get('action', 'tap')))
    elif verb == 'scroll':
        bridge.command('scroll', amount=float(beat['amount']))
    elif verb == 'waitUi':
        try:
            wait_ui(beat, bridge, ctx.wait_ticks)
        except BeatTimeout as missing:
            if not ctx.control:
                raise
            ctx.absent.append(str(missing))
    else:
        raise ValueError('Unknown beat verb ' + verb)


def hold(ctx: BeatContext, ticks: int) -> None:
    """An `idle` or `wait`: right after a mark it catches up on the mark's reads when the waiter can."""
    catch_up: Callable[[int], None] | None = getattr(ctx.wait_ticks, 'catch_up', None)
    if ctx.behind and callable(catch_up):
        catch_up(ticks)
    else:
        ctx.wait_ticks(ticks)


def mark(name: str, bridge: BridgeClient, ctx: BeatContext) -> None:
    ctx.marks[name] = int(bridge.state()['ticks'])
    if name in (TRIGGER_MARK, RESULT_MARK):
        # Gaze shifts and flicks stay out of the payoff until it settles.
        ctx.bridge.command('drift', on=True, calm=PAYOFF_CALM_TICKS)
    elif name == SETTLED_MARK:
        ctx.bridge.command('drift', on=True, calm=PAYOFF_WINDOW_TICKS)
    if ctx.on_mark is not None:
        if ctx.carry is not None:
            bridge.command('keys', **ctx.carry, leaseTicks=MARK_CARRY_TICKS)
        ctx.on_mark(name)
        if ctx.carry is not None:
            bridge.command('keys', **ctx.carry, leaseTicks=APPROACH_CARRY_TICKS)


def client_for(beat: dict, ctx: BeatContext) -> BridgeClient:
    if beat.get('actor') != choreography.OPPONENT:
        return ctx.bridge
    if ctx.opponent_bridge is None:
        raise RuntimeError(str(beat.get('verb')) + ' beat targets the opponent, but no opponent client is running')
    return ctx.opponent_bridge


def fill_names(text: str, actor: str, opponent: str) -> str:
    return text.replace('{actor}', actor).replace(choreography.OPPONENT_NAME, opponent)


def origin_point(origin: tuple[float, float, float], offset: list[float]) -> tuple[float, float, float]:
    return origin[0] + float(offset[0]), origin[1] + float(offset[1]), origin[2] + float(offset[2])


def position_of(state: dict) -> tuple[float, float, float]:
    position: dict = state['position']
    return float(position['x']), float(position['y']), float(position['z'])


def eye_of(state: dict) -> tuple[float, float, float]:
    x, y, z = position_of(state)
    return x, y + manifest.PLAYER_EYE_HEIGHT, z


def current_aim(state: dict) -> tuple[float, float]:
    """The logical aim the bridge is turning toward, or the view itself when no turn has run."""
    aim: object = state.get('aim')
    source: dict = aim if isinstance(aim, dict) else state.get('position') or {}
    return float(source.get('yaw', 0.0)), float(source.get('pitch', 0.0))


def wrap_degrees(angle: float) -> float:
    return (angle + 180.0) % 360.0 - 180.0


def turn_angle(start: tuple[float, float], end: tuple[float, float]) -> float:
    return math.hypot(wrap_degrees(end[0] - start[0]), end[1] - start[1])


def settle_ticks(ticks: int, style: str) -> int:
    """Ticks a turn may still report `turning` after its planned length."""
    return 0 if style == 'instant' else TURN_SETTLE_TICKS


def turn_budget(ticks: int | None = None, style: str = 'saccade') -> int:
    """An upper bound on one turn: the bridge's longest plan, a turn slowed near the payoff, or the requested minimum."""
    if style == 'instant':
        return 0
    return max(WORST_TURN_TICKS, CALM_TURN_TICKS, ticks or 0) + TURN_SETTLE_TICKS


def fitts_ticks(angle: float, size: float) -> float:
    return (LOOK_FITTS_MS[0] + LOOK_FITTS_MS[1] * math.log2(angle / max(size, 0.1) + 1.0)) / 50.0


def planned_turn_ticks(angle: float, size: float = DEFAULT_TARGET_SIZE) -> int:
    """The mean length of the bridge's plan for a turn of `angle` degrees onto a target `size` degrees across."""
    if angle < 0.05:
        return 0
    if angle > LOOK_SPLIT_DEGREES:
        first: float = LOOK_FIRST_LEG * angle
        ticks: float = LOOK_LEG_OVERLAP * fitts_ticks(first, size) + fitts_ticks(angle - first, size)
    else:
        ticks = fitts_ticks(angle, size)
    miss: float = LOOK_MISS * angle
    if miss >= LOOK_SETTLE_DEGREES:
        ticks += LOOK_GAP_TICKS + LOOK_CORRECTION_SLOWER * fitts_ticks(miss, LOOK_FINE_WIDTH)
    return math.ceil(ticks)


def angular_size(width: float, distance: float) -> float:
    """Degrees that `width` blocks span at `distance` blocks: the Fitts target size of a turn."""
    return math.degrees(2.0 * math.atan2(width / 2.0, max(distance, 0.1)))


def clamp_pitch(pitch: float) -> float:
    return max(-90.0, min(90.0, pitch))


def turn(bridge: BridgeClient, yaw: float, pitch: float, ctx: BeatContext, ticks: int | None = None, style: str = 'saccade',
         size: float = DEFAULT_TARGET_SIZE, calm: bool = True, aim_error: float = 0.0, state: dict | None = None) -> None:
    """One bridge-planned turn, waited out. Near the payoff a large turn becomes a pursuit held to the payoff speed
    (requirement E); `ticks` is a minimum duration and `aim_error` a cone the bridge lands inside."""
    if style == 'instant':
        bridge.command('look', yaw=yaw, pitch=pitch, style='instant')
        return
    # A caller that just read the state passes it on: one round trip less before the turn starts.
    if state is None:
        state = bridge.state()
    angle: float = turn_angle(current_aim(state), (yaw, pitch))
    values: dict[str, object] = {'yaw': yaw, 'pitch': pitch, 'style': style, 'size': round(size, 2)}
    if calm and angle > PAYOFF_TURN_DEGREES and ctx.calm(int(state['ticks'])):
        values.update(style='pursuit', maxSpeed=PAYOFF_MAX_SPEED)
        style = 'pursuit'
    if ticks:
        values['ticks'] = ticks
    if aim_error > 0:
        values['aimError'] = aim_error
    reply: dict = bridge.command('look', **values)
    duration: int = int(reply.get('turnTicks', 0) or 0)
    # The turn starts when the client accepts it. Command latency and projection reads already
    # consume part of that interval. The other client has its own clock, so it uses relative waits.
    length: int = max(duration, ticks or 0)
    if bridge is ctx.bridge and ctx.wait_until is not None and isinstance(reply.get('ticks'), int):
        ctx.wait_until(reply['ticks'] + length)
        reads: int = await_settle(bridge, 'turning', settle_ticks(duration, style), ctx.wait_ticks)
    else:
        reads = wait_motion(bridge, 'turning', length, settle_ticks(duration, style), ctx.wait_ticks)
    if ctx.clock is not None:
        ctx.turns.append([round(angle, 1), style, duration, reply.get('ticks'), ctx.clock(), reads])


def glance_destination(aim: tuple[float, float], goal: tuple[float, float], seed: int) -> tuple[float, float]:
    """Keep the player's last look near the effect while following the authored direction."""
    distance = turn_angle(aim, goal)
    reach = random.Random(str(seed) + ':last-look').uniform(11.5, 14.5)
    if distance <= reach:
        return goal
    fraction = reach / distance
    return aim[0] + fraction * wrap_degrees(goal[0] - aim[0]), aim[1] + fraction * (goal[1] - aim[1])


def inspect_result(aim: tuple[float, float], goal: tuple[float, float], centre: tuple[float, float] | None,
                   seed: int) -> tuple[float, float]:
    """A small final eye movement toward the effect, or along the authored glance if it is close already."""
    rng = random.Random(str(seed) + ':inspection')
    # A moving target may have passed the original point. Follow the subject across the wrap.
    if centre is not None and turn_angle(aim, centre) > 6.0:
        goal = centre
    delta_yaw, delta_pitch = wrap_degrees(goal[0] - aim[0]), goal[1] - aim[1]
    size = math.hypot(delta_yaw, delta_pitch)
    if size < 1.5:
        # The view is already there. Look a little lower toward the held item or the base of the object.
        delta_yaw, delta_pitch = rng.uniform(-2.0, 3.0), 6.0 if aim[1] < 70.0 else -6.0
        size = math.hypot(delta_yaw, delta_pitch)
    distance = rng.uniform(6.8, 7.4)
    if centre is not None and turn_angle(aim, centre) > 12.0:
        distance = min(turn_angle(aim, centre), rng.uniform(9.0, 12.0))
    return aim[0] + delta_yaw * distance / size, clamp_pitch(aim[1] + delta_pitch * distance / size)


def beat_turn(bridge: BridgeClient, yaw: float, pitch: float, beat: dict, size: float, ctx: BeatContext,
              state: dict | None = None) -> None:
    """A scenario turn: its own style and minimum ticks, an `aimError` cone the bridge lands inside, and `calm: false`
    for a turn the ability itself causes."""
    style: str = str(beat.get('style', 'saccade'))
    ticks: int | None = int(beat['ticks']) if 'ticks' in beat else None
    if beat.get('fallingAim'):
        bridge.command('look', yaw=yaw, pitch=pitch, style='pursuit', size=12.0,
                       ticks=max(8, ticks or 0), maxSpeed=PAYOFF_MAX_SPEED)
        return
    if beat.get('scan'):
        # Scan a field of view without aiming at an individual pixel.
        size = max(12.0, size)
    if beat.get('inspectHand') and bridge is ctx.bridge:
        if ctx.wait_until is not None and RESULT_MARK in ctx.marks:
            # Give the menu time to close and let the item appear in hand.
            ctx.wait_until(ctx.marks[RESULT_MARK] + 14)
        state = bridge.state()
        if state.get('screen'):
            return
        pose = state.get('position') or {}
        if 'yaw' not in pose or 'pitch' not in pose:
            return
        state = dict(state, aim=pose)
        yaw, pitch = current_aim(state)
        hand = random.Random(str(ctx.seed) + ':hand')
        yaw += hand.uniform(3.0, 5.0)
        pitch = clamp_pitch(pitch + (1 if pitch < 75 else -1) * hand.uniform(6.0, 8.0))
        style, size, ticks = 'pursuit', 8.0, hand.randint(5, 7)
    if beat.get('finalGlance') and bridge is ctx.bridge and RESULT_MARK in ctx.marks:
        state = state if state is not None else bridge.state()
        if 'yaw' in (state.get('aim') or state.get('position') or {}):
            if ctx.focus_point is not None and not state.get('screen'):
                focus = ctx.focus_point()
                centre = look_angles(eye_of(state), focus) if focus is not None else None
                # During a run or jump the hand can already have followed the terrain away
                # from the previous look. Start the reaction at the rendered view in that case.
                pose = state.get('position') or {}
                if 'yaw' in pose and 'pitch' in pose and not state.get('turning'):
                    state = dict(state, aim=pose)
                yaw, pitch = inspect_result(current_aim(state), (yaw, pitch), centre, ctx.seed)
                # A free closing glance is a short pursuit. Leave room for the hand to settle
                # under its own correction model after the main stroke.
                style = 'pursuit'
                # The whole result is the target, not a tiny interaction point. A wider
                # target allows a natural short stroke without an extra aiming correction.
                size = max(size, 7.0)
                ticks = random.Random(str(ctx.seed) + ':inspection-time').randint(4, 6)
            else:
                yaw, pitch = glance_destination(current_aim(state), (yaw, pitch), ctx.seed)
    turn(bridge, yaw, pitch, ctx, ticks, style, size, beat.get('calm') is not False, float(beat.get('aimError', 0.0)), state)


def look_at(beat: dict, bridge: BridgeClient, ctx: BeatContext) -> None:
    state: dict = bridge.state()
    eye: tuple[float, float, float] = eye_of(state)
    point: tuple[float, float, float] = origin_point(ctx.origin, beat['offset'])
    yaw, pitch = look_angles(eye, point)
    beat_turn(bridge, yaw, pitch, beat, angular_size(BLOCK_WIDTH, math.dist(eye, point)), ctx, state)


def wait_motion(bridge: BridgeClient, field: str, ticks: int, settle: int, wait_ticks: Callable[[int], None]) -> int:
    """Waits the motion out, then up to `settle` more ticks for the bridge to report it finished; returns the state
    reads that took."""
    wait_ticks(ticks)
    return await_settle(bridge, field, settle, wait_ticks)


def await_settle(bridge: BridgeClient, field: str, settle: int, wait_ticks: Callable[[int], None]) -> int:
    # A wait on the beat schedule ends at once while the beats run late, which would spend the settle reads in no time:
    # each settle step waits a real tick when the waiter can.
    step: Callable[[int], None] = getattr(wait_ticks, 'fresh', wait_ticks)
    reads: int = settle + MOTION_LATE_TICKS
    for attempt in range(reads + 1):
        if not bridge.state().get(field, False):
            return attempt + 1
        if attempt < reads:
            step(1)
    raise BeatTimeout(field + ' did not finish within its animation budget')


def horizontal(a: tuple[float, float, float], b: tuple[float, float, float]) -> float:
    return math.hypot(b[0] - a[0], b[2] - a[2])


def approach_budget(distance: float) -> int:
    return APPROACH_BASE_TICKS + math.ceil(APPROACH_TICKS_PER_BLOCK * distance)


def bow_waypoint(start: tuple[float, float, float], goal: tuple[float, float, float], rng: random.Random) -> tuple[float, float, float]:
    """The midpoint pushed sideways by a seeded 4 to 10 percent of the distance, so the path curves."""
    distance: float = horizontal(start, goal)
    bow: float = min(APPROACH_MAX_BOW, distance * rng.uniform(*APPROACH_BOW)) * rng.choice((-1.0, 1.0))
    if distance == 0:
        return goal
    side_x: float = -(goal[2] - start[2]) / distance
    side_z: float = (goal[0] - start[0]) / distance
    return (start[0] + goal[0]) / 2 + side_x * bow, goal[1], (start[2] + goal[2]) / 2 + side_z * bow


def heading_to(here: tuple[float, float, float], target: tuple[float, float, float]) -> float:
    return math.degrees(math.atan2(-(target[0] - here[0]), target[2] - here[2]))


def approach_goal(beat: dict, ctx: BeatContext) -> tuple[float, float, float]:
    """Where the approach walks to now: an origin-relative point, or the feet of the moving entity named by `target`."""
    if 'target' in beat:
        return entity_position(str(beat['target']), ctx)
    return origin_point(ctx.origin, beat['to'])


def approach(beat: dict, bridge: BridgeClient, ctx: BeatContext) -> None:
    """Walks a curved path to within `stop` of `to` (or of the moving entity `target`), the view steering after a point
    ahead on the path, with at most one strafe correction, then faces `face`. `face: false` skips the final face turn;
    `carry: true` keeps walking and steering a few ticks past arrival so the next beat's keys (a jump, a dive, a swing)
    take over without a stop."""
    moving: bool = 'target' in beat
    goal: tuple[float, float, float] = approach_goal(beat, ctx)
    stop: float = float(beat.get('stop', APPROACH_REACH if moving else APPROACH_STOP))
    carry: bool = beat.get('carry') is True
    state: dict = bridge.state()
    start_tick: int = int(state['ticks'])
    here: tuple[float, float, float] = position_of(state)
    distance: float = horizontal(here, goal)
    budget: int = approach_budget(distance) + (APPROACH_BASE_TICKS if moving else 0)
    keys: dict[str, bool] = {'forward': True, 'sprint': True} if beat.get('sprint') is True else {'forward': True}
    if distance > stop:
        rng: random.Random = ctx.random
        # A moving target gets no bow: the walker heads for where it is and re-aims as it moves.
        waypoint: tuple[float, float, float] = goal if moving else bow_waypoint(here, goal, rng)
        steer: Steering = Steering(rng, waypoint, goal, moving)
        yaw, pitch = steer.aim(eye_of(state), here, False)
        # A person starts walking while the turn toward the path is still finishing.
        reply: dict = bridge.command('look', yaw=yaw, pitch=pitch, style='saccade', size=DEFAULT_TARGET_SIZE)
        ctx.wait_ticks(max(1, round(int(reply.get('turnTicks', 0) or 0) * rng.uniform(*APPROACH_TURN_SHARE))))
        if carry:
            bridge.command('keys', **keys, leaseTicks=budget)
        else:
            # The bridge lets go on the tick the coast would end within `stop`; the reads here run ticks behind.
            near: dict = {'entity': resolve_uuid(str(beat['target']), ctx)} if moving else {'point': list(goal)}
            bridge.command('keys', **keys, leaseTicks=budget, stopNear=dict(near, within=stop))
        arrived: bool = False
        try:
            goal = walk(bridge, ctx, steer, stop, start_tick + budget, beat if moving else None, bridge_stop=not carry)
            arrived = True
        finally:
            if not (carry and arrived):
                bridge.command('release')
                bridge.command('track', ticks=0)
        if carry:
            bridge.command('keys', **keys, leaseTicks=APPROACH_CARRY_TICKS)
            ctx.carry = keys
    if beat.get('face') is False or carry:
        return
    if 'face' in beat:
        face: tuple[float, float, float] = origin_point(ctx.origin, beat['face'])
        width: float = BLOCK_WIDTH
    elif moving:
        face = (goal[0], goal[1] + ENTITY_CENTRE, goal[2])
        width = ENTITY_WIDTH
    else:
        face = goal
        width = BLOCK_WIDTH
    arrived_state = bridge.state()
    eye: tuple[float, float, float] = eye_of(arrived_state)
    yaw, face_pitch = look_angles(eye, face)
    if 'face' not in beat and not moving:
        # The goal is the ground the walker stops on: facing it is a stare at the boots. Look on along the walk's
        # heading at walking pitch instead, unless the walk was too short to have one.
        if distance > stop:
            yaw = heading_to(here, goal)
        face_pitch = min(face_pitch, APPROACH_PITCH[1])
    turn(bridge, yaw, face_pitch, ctx, size=angular_size(width, math.dist(eye, face)), state=arrived_state)


class Steering:
    """Where the walking view looks: a point a seeded 4.5 to 6.5 blocks ahead on the path (along the heading to the goal
    once nearer), wandering sideways a little before that, never pitched below APPROACH_MAX_PITCH."""

    def __init__(self, rng: random.Random, waypoint: tuple[float, float, float], goal: tuple[float, float, float], moving: bool):
        self.rng = rng
        self.waypoint = waypoint
        self.goal = goal
        self.moving = moving
        self.ahead: float = rng.uniform(*APPROACH_LOOKAHEAD)
        self.horizon: float = rng.uniform(*APPROACH_PITCH)
        self.lag: int = rng.randint(*APPROACH_STEER_LAG)
        self.wander: float = rng.uniform(-APPROACH_WANDER, APPROACH_WANDER)
        self.wander_until: int = 0
        self.heading: tuple[float, float] | None = None

    def point(self, eye: tuple[float, float, float], here: tuple[float, float, float], passed: bool, tick: int = 0) -> tuple[float, float, float]:
        if tick >= self.wander_until:
            self.wander = self.rng.uniform(-APPROACH_WANDER, APPROACH_WANDER)
            self.wander_until = tick + self.rng.randint(*APPROACH_WANDER_TICKS)
        towards: tuple[float, float, float] = self.goal if passed else self.waypoint
        distance: float = horizontal(here, towards)
        settling: bool = distance <= self.ahead or passed
        if settling and self.moving:
            # Near a moving target the view settles on its body centre, without wander.
            target: tuple[float, float, float] = (towards[0], towards[1] + ENTITY_CENTRE, towards[2])
        elif settling:
            # Near a fixed goal the view keeps a point `ahead` along the heading at walking pitch: the bridge pursues it while
            # the body walks on, and a point at the goal's feet would pull the gaze down onto the ground as it passes. In the
            # last steps the heading to the goal swings with every sideways inch (behind the walker once it coasts past), so
            # the view keeps the heading it had there.
            if distance > APPROACH_HEADING_HOLD or self.heading is None:
                reach: float = max(distance, 1e-6)
                self.heading = ((towards[0] - here[0]) / reach, (towards[2] - here[2]) / reach)
            drop: float = math.tan(math.radians(self.horizon)) * self.ahead
            target = (here[0] + self.heading[0] * self.ahead, eye[1] - drop, here[2] + self.heading[1] * self.ahead)
        else:
            share: float = self.ahead / distance
            ground: tuple[float, float, float] = (here[0] + (towards[0] - here[0]) * share, here[1], here[2] + (towards[2] - here[2]) * share)
            drop: float = math.tan(math.radians(self.horizon)) * self.ahead
            target = (ground[0], eye[1] - drop, ground[2])
        span: float = horizontal(here, target)
        if span > 0 and not settling:
            side_x: float = -(target[2] - here[2]) / span
            side_z: float = (target[0] - here[0]) / span
            target = (target[0] + side_x * self.wander, target[1], target[2] + side_z * self.wander)
        steepest: float = eye[1] - math.tan(math.radians(APPROACH_MAX_PITCH)) * max(span, 0.1)
        return target[0], max(target[1], steepest), target[2]

    def aim(self, eye: tuple[float, float, float], here: tuple[float, float, float], passed: bool) -> tuple[float, float]:
        return look_angles(eye, self.point(eye, here, passed))


def walk(bridge: BridgeClient, ctx: BeatContext, steer: Steering, stop: float, deadline: int,
         moving: dict | None = None, bridge_stop: bool = True) -> tuple[float, float, float]:
    """Walks until within `stop` of the goal and returns the goal it reached; `moving` is the approach beat when the goal is
    an entity, whose position is read again every few ticks. `bridge_stop` is false when no `stopNear` went with the keys:
    the bridge's arrival tick then belongs to an earlier walk and is not read."""
    passed: bool = moving is not None
    strafed: bool = moving is not None
    goal: tuple[float, float, float] = steer.goal
    waypoint: tuple[float, float, float] = steer.waypoint
    last_steer: int = -APPROACH_STEER_TICKS
    last_read: int = -APPROACH_TARGET_READ_TICKS
    previous: tuple[int, tuple[float, float, float]] | None = None
    still: int = 0
    hopped: int = -APPROACH_HOP_GAP
    while True:
        state: dict = bridge.state()
        tick: int = int(state['ticks'])
        here: tuple[float, float, float] = position_of(state)
        if moving is not None and tick - last_read >= APPROACH_TARGET_READ_TICKS:
            goal = approach_goal(moving, ctx)
            steer.goal = goal
            steer.waypoint = goal
            last_read = tick
        remaining: float = horizontal(here, goal)
        if remaining <= stop or (bridge_stop and int((state.get('walk') or {}).get('arrived', -1)) >= 0):
            return goal
        # State reads take ticks, so a tight stop can be crossed between two reads: let go now when the coast from here ends
        # nearer the goal than the coast from the next read would.
        if previous is not None and tick > previous[0]:
            speed: float = horizontal(here, previous[1]) / (tick - previous[0])
            if remaining - speed * APPROACH_COAST_TICKS <= speed * (tick - previous[0]) / 2:
                return goal
            # A sprint that coasted past the goal and came to rest beside it has arrived: walking back reads as a fumble.
            still = still + 1 if speed < APPROACH_STILL_SPEED else 0
            if passed and still >= APPROACH_STILL_READS and remaining < stop + APPROACH_STRAFE_RANGE:
                return goal
            # Walking into a one-block step or a bush stalls the walker; a player hops it.
            if still >= APPROACH_STILL_READS and tick >= hopped + APPROACH_HOP_GAP:
                bridge.command('keys', jump=True, leaseTicks=APPROACH_HOP_TICKS)
                hopped = tick
                still = 0
        previous = (tick, here)
        if tick >= deadline:
            raise BeatTimeout('approach did not reach within ' + format(stop, 'g') + ' blocks of ' + str(list(goal)) + ' in its tick budget'
                              + ' (stopped ' + format(remaining, '.1f') + ' blocks off at ' + str([round(value, 1) for value in here]) + ')')
        passed = passed or horizontal(here, waypoint) < 1.0 or remaining < horizontal(waypoint, goal)
        if passed and remaining < stop + APPROACH_STRAFE_RANGE \
                and abs(wrap_degrees(heading_to(here, goal) - float(state['position']['yaw']))) > APPROACH_BEHIND_DEGREES:
            return goal
        if not state.get('turning') and tick - last_steer >= APPROACH_STEER_TICKS:
            point: tuple[float, float, float] = steer.point(eye_of(state), here, passed, tick)
            # The last steps are watched closely: the eyes settle on the spot to stop on.
            lag: int = steer.lag if remaining > stop + APPROACH_STRAFE_RANGE else APPROACH_NEAR_LAG
            bridge.command('track', point=[point[0], point[1], point[2]], ticks=APPROACH_STEER_LEASE, lag=lag)
            last_steer = tick
        if not strafed and passed and remaining < stop + APPROACH_STRAFE_RANGE:
            facing: float = math.radians(current_aim(state)[0])
            lateral: float = (goal[0] - here[0]) * math.cos(facing) + (goal[2] - here[2]) * math.sin(facing)
            if abs(lateral) > APPROACH_STRAFE_OFFSET:
                bridge.command('keys', **{'left' if lateral > 0 else 'right': True}, leaseTicks=APPROACH_STRAFE_TICKS)
                strafed = True
        ctx.wait_ticks(1)


def glance(beat: dict, bridge: BridgeClient, ctx: BeatContext) -> None:
    state: dict = bridge.state()
    previous: tuple[float, float] = current_aim(state)
    eye: tuple[float, float, float] = eye_of(state)
    size: float = DEFAULT_TARGET_SIZE
    if 'at' in beat:
        point: tuple[float, float, float] = origin_point(ctx.origin, beat['at'])
        yaw, pitch = look_angles(eye, point)
        size = angular_size(BLOCK_WIDTH, math.dist(eye, point))
    elif 'target' in beat:
        x, y, z = entity_position(str(beat['target']), ctx)
        yaw, pitch = look_angles(eye, (x, y + ENTITY_CENTRE, z))
        size = angular_size(ENTITY_WIDTH, math.dist(eye, (x, y + ENTITY_CENTRE, z)))
    else:
        yaw, pitch = float(beat['yaw']), float(beat['pitch'])
    calm: bool = beat.get('calm') is not False
    turn(bridge, yaw, pitch, ctx, size=size, calm=calm)
    ctx.wait_ticks(int(beat.get('hold', GLANCE_HOLD)))
    miss: float = ctx.random.uniform(*GLANCE_RETURN_MISS)
    direction: float = ctx.random.uniform(0.0, 2.0 * math.pi)
    turn(bridge, previous[0] + miss * math.cos(direction), clamp_pitch(previous[1] + miss * math.sin(direction)), ctx, calm=calm)


def uuid_from_reply(reply: str) -> str:
    found: re.Match[str] | None = UUID_REPLY.search(reply)
    if found is None:
        raise RuntimeError('No entity UUID in reply: ' + reply.strip()[:200])
    text: str = ''.join(format(int(part) & 0xFFFFFFFF, '08x') for part in found.groups())
    return text[:8] + '-' + text[8:12] + '-' + text[12:16] + '-' + text[16:20] + '-' + text[20:]


def entity_selector(target: str, ctx: BeatContext) -> str:
    if target == choreography.OPPONENT:
        if not ctx.opponent:
            raise RuntimeError('The opponent is not in this take')
        return ctx.opponent
    if target == 'actor':
        return ctx.actor
    if target == PROJECTILE:
        return PROJECTILE_SELECTOR
    return '@e[tag=' + target[len(choreography.TAG_PREFIX):] + ',limit=1,sort=nearest]'


def resolve_uuid(target: str, ctx: BeatContext) -> str:
    """The entity's uuid. A projectile is looked for over a few ticks, since the arrow leaves the bow a tick or two after
    the release."""
    projectile: bool = target == PROJECTILE
    tries: int = PROJECTILE_WAIT_TICKS if projectile else 0
    while True:
        reply: str = ctx.rcon.command('execute at ' + ctx.actor + ' run data get entity ' + entity_selector(target, ctx) + ' UUID')
        found: bool = UUID_REPLY.search(reply) is not None
        if found or (reply.strip() and not projectile):
            return uuid_from_reply(reply)
        if tries <= 0:
            raise TargetGone(target + ' is not in the world')
        tries -= 1
        ctx.wait_ticks(1)


def entity_position(target: str, ctx: BeatContext) -> tuple[float, float, float]:
    reply: str = ctx.rcon.command('execute at ' + ctx.actor + ' run data get entity ' + entity_selector(target, ctx) + ' Pos')
    if not reply.strip():
        raise TargetGone(target + ' is not in the world')
    found: re.Match[str] | None = POS_REPLY.search(reply)
    if found is None:
        raise RuntimeError('No entity position in reply: ' + reply.strip()[:200])
    return float(found.group(1)), float(found.group(2)), float(found.group(3))


def track(beat: dict, bridge: BridgeClient, ctx: BeatContext, ticks: int, point_field: str) -> None:
    values: dict[str, object] = {'ticks': ticks}
    if point_field in beat:
        values['point'] = list(origin_point(ctx.origin, beat[point_field]))
    else:
        values['entity'] = resolve_uuid(str(beat['target']), ctx)
        if beat['target'] == PROJECTILE and ctx.on_focus is not None:
            ctx.on_focus(str(values['entity']), ticks)
    for name in ('lag', 'offset'):
        if name in beat:
            values[name] = beat[name]
    if beat.get('calm') is not False and ctx.calm(int(bridge.state()['ticks'])):
        values['maxSpeed'] = PAYOFF_MAX_SPEED
    bridge.command('track', **values)
    # `wait: false` lets the beats that follow (a swing, a step) run while the pursuit goes on, as a player's would.
    if beat.get('wait') is False:
        return
    wait_motion(bridge, 'tracking', ticks, TRACK_END_TICKS, ctx.wait_ticks)


def watch(beat: dict, bridge: BridgeClient, ctx: BeatContext) -> None:
    """Holds on the result: a fixed point gets a settled turn and drift, a target gets pursuit."""
    ticks: int = int(beat['ticks'])
    if 'target' in beat:
        track(beat, bridge, ctx, ticks, 'at')
        return
    eye: tuple[float, float, float] = eye_of(bridge.state())
    point: tuple[float, float, float] = origin_point(ctx.origin, beat['at'])
    yaw, pitch = look_angles(eye, point)
    beat_turn(bridge, yaw, pitch, {key: beat[key] for key in ('aimError', 'calm') if key in beat}, angular_size(BLOCK_WIDTH, math.dist(eye, point)), ctx)
    set_drift(bridge, beat)
    ctx.wait_ticks(ticks)


def spar_step(distance: float, low: float, high: float, closing_speed: float) -> str:
    """Give the player time to brake and step back when the opponent is rushing them."""
    if closing_speed <= SPAR_CLOSING:
        return 'forward' if distance > high else 'back' if distance < low else ''
    # Allow for the client input and the first strides of acceleration. Let a
    # charging target enter striking distance before matching its pace.
    cushion = min(4.0 * closing_speed, max(0.0, min(high, SPAR_REACH) - low - 0.12))
    return 'back' if distance < low + cushion else ''


def spar(beat: dict, bridge: BridgeClient, ctx: BeatContext) -> None:
    """Fights a moving mob the way a player does: eyes on its body, stepping in when it is beyond `range` and back when it
    crowds inside it, swinging whenever it is within reach under the crosshair and the cooldown has passed, `swings`
    times. The swing numbered `trigger` (default the last, 0 for none) sets the trigger mark."""
    target: str = str(beat['target'])
    swings: int = int(beat.get('swings', 1))
    low, high = (float(value) for value in beat.get('range', SPAR_RANGE))
    reach: float = min(high, SPAR_REACH)
    trigger: int = int(beat.get('trigger', swings))
    timeout: int = int(beat.get('timeout', SPAR_TIMEOUT))
    gap: tuple[int, int] = spar_gap(beat)
    uuid: str = resolve_uuid(target, ctx)
    # Eyes onto the mob first, as a turn that leads the trigger: a mob behind the actor is not acquired at full speed.
    state = bridge.state()
    eye: tuple[float, float, float] = eye_of(state)
    mob_at: tuple[float, float, float] = entity_position(target, ctx)
    body: tuple[float, float, float] = (mob_at[0], mob_at[1] + ENTITY_CENTRE, mob_at[2])
    yaw, pitch = look_angles(eye, body)
    # At small angles the client can track the final correction while
    # the player starts footwork. Keep a complete turn for off-axis targets.
    pursuing = beat.get('pursuing') and turn_angle(current_aim(state), (yaw, pitch)) <= 15.0
    leading: bool = ctx.leading_payoff
    ctx.leading_payoff = leading or trigger > 0
    try:
        if not pursuing:
            turn(bridge, yaw, pitch, ctx, size=angular_size(ENTITY_WIDTH, math.dist(eye, body)))
    finally:
        ctx.leading_payoff = leading
    if pursuing:
        bridge.command('track', entity=uuid, ticks=timeout, lag=SPAR_LAG, maxSpeed=PAYOFF_MAX_SPEED)
    else:
        bridge.command('track', entity=uuid, ticks=timeout, lag=SPAR_LAG)
    start: int = int(bridge.state()['ticks'])
    swung: int = 0
    ready: int = start
    recover_until = start
    step: str = ''
    step_until: int = start
    seen: tuple[int, tuple[float, float, float]] | None = None
    near_limit = beat.get('nearLimit')
    arrived = near_limit is None
    aim: dict[str, object] = {}
    try:
        while swung < swings:
            state: dict = bridge.state()
            tick: int = int(state['ticks'])
            if tick - start > timeout:
                raise BeatTimeout('spar swung ' + str(swung) + ' of ' + str(swings) + ' times at ' + target + ' within ' + str(timeout) + ' ticks')
            here: tuple[float, float, float] = position_of(state)
            mob: tuple[float, float, float] = spar_mob(state, target, ctx)
            distance: float = horizontal(here, mob)
            # Only the mob's own motion toward the actor counts, not the actor's steps.
            closing_speed = 0.0
            if seen is not None and tick > seen[0] and distance > 0:
                toward: float = ((seen[1][0] - mob[0]) * (mob[0] - here[0]) + (seen[1][2] - mob[2]) * (mob[2] - here[2])) / distance
                closing_speed = toward / (tick - seen[0])
            seen = (tick, mob)
            # A mob that walks in is waited for; one that hangs back is stepped toward.
            wanted = spar_step(distance, low, high, closing_speed)
            # The first few ticks of knockback are not a retreat. Let the hit
            # finish before chasing, but keep giving ground to a closing mob.
            if tick < recover_until and wanted == 'forward':
                wanted = ''
            if pursuing and tick == start and wanted == 'forward':
                wanted = ''  # sample the closing speed before stepping toward a charge
            if wanted != step or (wanted and tick >= step_until - 1):
                if wanted:
                    bridge.command('keys', **{wanted: True, ('back' if wanted == 'forward' else 'forward'): False}, leaseTicks=SPAR_STEP_LEASE)
                elif step:
                    bridge.command('keys', forward=False, back=False, leaseTicks=1)
                step, step_until = wanted, tick + SPAR_STEP_LEASE
            aimed: bool = str((state.get('position', {}).get('target') or {}).get('type', '')).upper() == 'ENTITY'
            # The back step starts with the next movement packet. Wait for the
            # measured separation before swinging so a charging mob cannot fill the view.
            if not arrived and math.dist(here, mob) <= near_limit:
                arrived = True
            if arrived and tick >= ready and low <= distance <= reach and aimed:
                bridge.command('click', key='attack')
                swung += 1
                ready = tick + ctx.random.randint(*gap)
                recover_until = min(ready, tick + 7)
                aim.clear()
                if swung == trigger:
                    if bridge is ctx.bridge:
                        ctx.spar_trigger = (target, tick, distance)
                    mark(TRIGGER_MARK, bridge, ctx)
                continue
            # Leave pursuit on the actual body throughout recovery. Predicting
            # a linear continuation of the upward impulse points at the sky.
            if tick >= ready and not aimed and distance <= high + 1.0:
                correct_aim(bridge, state, ctx, aim, melee=True)
            ctx.wait_ticks(1)
    finally:
        if step:
            bridge.command('keys', forward=False, back=False, leaseTicks=1)
    # The eyes stay on the mob a little longer, so the next beat starts from a pursuit rather than a still view.
    bridge.command('track', entity=uuid, ticks=SPAR_FOLLOW_TICKS, lag=SPAR_LAG)


def correct_aim(bridge: BridgeClient, state: dict, ctx: BeatContext, memo: dict[str, object], *, melee: bool = False) -> None:
    """Re-aims the crosshair at the entity the bridge tracks, led by its motion, when the view is off its body. `memo`
    carries the last sighting and when the last re-aim lands between calls."""
    tracked: dict | None = state.get('tracked')
    if not tracked or not tracked.get('alive', True):
        return
    tick: int = int(state['ticks'])
    at: tuple[float, float, float] = (float(tracked['x']), float(tracked['y']), float(tracked['z']))
    last: object = memo.get('last')
    memo['last'] = (tick, at)
    # The first sighting only gives a position; the re-aim waits for a second one to know the motion.
    if not isinstance(last, tuple) or tick <= last[0] or tick < int(memo.get('next', -1)):
        return
    span: int = tick - last[0]
    velocity: tuple[float, float, float] = tuple((at[i] - last[1][i]) / span for i in range(3))
    eye: tuple[float, float, float] = eye_of(state)
    view: dict = state.get('position') or {}
    here: tuple[float, float] = (float(view.get('yaw', 0.0)), float(view.get('pitch', 0.0)))
    spot: tuple[float, float, float]
    # A crosshair already resting where the entity will pass within reach is left to wait for it.
    for ahead in range(0, AIM_LOOKAHEAD_TICKS + 1):
        spot = (at[0] + velocity[0] * ahead, at[1] + ENTITY_CENTRE + velocity[1] * ahead, at[2] + velocity[2] * ahead)
        if horizontal(position_of(state), spot) <= AIM_REACH and \
                turn_angle(here, look_angles(eye, spot)) <= angular_size(ENTITY_WIDTH, math.dist(eye, spot)) * AIM_TOLERANCE:
            return
    # Aim where the entity will first be within reach once the turn has landed (where it passes nearest when it never
    # comes into reach), so the crosshair waits there and the entity walks or runs into it.
    now_angle: float = turn_angle(here, look_angles(eye, (at[0], at[1] + ENTITY_CENTRE, at[2])))
    plan: int = planned_turn_ticks(now_angle, angular_size(ENTITY_WIDTH, max(0.5, math.dist(eye, at))))
    feet: tuple[float, float, float] = position_of(state)
    lead: float = float(plan)
    nearest: float = math.inf
    for ahead in range(plan, plan + AIM_LOOKAHEAD_TICKS + 1):
        spot = (at[0] + velocity[0] * ahead, at[1], at[2] + velocity[2] * ahead)
        gap: float = horizontal(feet, spot)
        if gap <= AIM_REACH:
            lead = float(ahead)
            break
        if gap < nearest:
            nearest, lead = gap, float(ahead)
    if melee:
        # A second swing tracks a nearby target, not a distant intercept.
        # Limit the correction to the measured lag of the tracking camera.
        lead = min(lead, SPAR_LAG)
        velocity = (velocity[0], 0.0, velocity[2])
    body: tuple[float, float, float] = (at[0] + velocity[0] * lead, at[1] + ENTITY_CENTRE + velocity[1] * lead, at[2] + velocity[2] * lead)
    yaw, pitch = look_angles(eye, body)
    size: float = angular_size(ENTITY_WIDTH, math.dist(eye, body))
    if turn_angle(here, (yaw, pitch)) <= size * AIM_TOLERANCE:
        return
    values: dict[str, object] = {'yaw': yaw, 'pitch': pitch, 'style': 'saccade', 'size': round(size, 2)}
    if ctx.calm(tick):
        values['maxSpeed'] = PAYOFF_MAX_SPEED
    reply: dict = bridge.command('look', **values)
    memo['next'] = tick + max(2, int(reply.get('turnTicks', 0) or 0))


def spar_gap(beat: dict) -> tuple[int, int]:
    """Ticks between two swings: the beat's `gap`, or a charged weapon's pace."""
    if 'gap' in beat:
        fewest, most = (int(value) for value in beat['gap'])
        return fewest, most
    return SPAR_SWING_TICKS


def spar_mob(state: dict, target: str, ctx: BeatContext) -> tuple[float, float, float]:
    """Where the sparred mob is this tick: the client's own copy of the tracked entity, so a swing is timed on fresh
    positions, or the console's when the client does not have it loaded."""
    tracked: dict | None = state.get('tracked')
    if tracked is None:
        return entity_position(target, ctx)
    if not tracked.get('alive', True):
        raise TargetGone(target + ' died before the spar ended')
    return float(tracked['x']), float(tracked['y']), float(tracked['z'])


def hold_keys(bridge: BridgeClient, wait_ticks: Callable[[int], None], names: list[str], ticks: int) -> None:
    bridge.command('keys', **{name: True for name in names}, leaseTicks=ticks)
    wait_ticks(ticks)
    bridge.command('release')


def press_keys(bridge: BridgeClient, hold: list[str], off: list[str], ticks: int) -> None:
    states: dict[str, bool] = {name: True for name in hold}
    states.update({name: False for name in off})
    bridge.command('keys', **states, leaseTicks=ticks)


def window(beat: dict, bridge: BridgeClient, wait_ticks: Callable[[int], None]) -> None:
    values: dict[str, int] = {name: int(beat[name]) for name in ('slot', 'button', 'index') if name in beat}
    action: str = str(beat['action'])
    if action == 'recipe':
        recipe(str(beat['name']), bridge, wait_ticks)
        return
    if action in choreography.WINDOW_SLOT_ACTIONS:
        values['containerId'] = move_to_slot(bridge, values['slot'], wait_ticks)
        if action == 'hover':
            wait_ticks(12)
            return
        # A hand settles on the slot before it presses; `pause` lengthens that beat past the one-tick default.
        wait_ticks(int(beat.get('pause', 1)))
    elif action == 'button':
        values['containerId'] = move_to_slot(bridge, values['index'], wait_ticks, 'controls')
        wait_ticks(1)
    bridge.command('window', action=action, **values)
    if action in choreography.WINDOW_SLOT_ACTIONS or action == 'button':
        wait_ticks(2)


# Hidden clients expose real container slots but no recipe-book controls.
GRID_RECIPES = {
    'Iron Pickaxe': {'iron_ingot': (1, 2, 3), 'stick': (5, 8)},
    'Iron Axe': {'iron_ingot': (1, 2, 4), 'stick': (5, 8)},
    'Iron Chestplate': {'iron_ingot': (1, 3, 4, 5, 6, 7, 8, 9)},
    'Diamond Chestplate': {'diamond': (1, 3, 4, 5, 6, 7, 8, 9)},
    'Golden Apple': {'gold_ingot': (1, 2, 3, 4, 6, 7, 8, 9), 'apple': (5,)},
    'Crossbow': {'stick': (1, 3, 8), 'iron_ingot': (2,), 'string': (4, 6), 'tripwire_hook': (5,)},
    'Green Poultice': {'paper': (1,), 'poppy': (2,), 'dandelion': (4,), 'bone_meal': (5,)},
    'Iron Helmet': {'iron_ingot': (1, 2, 3, 4, 6)},
    'Bow': {'stick': (2, 4, 8), 'string': (3, 6, 9)},
}


def grid_clicks(name: str, slots: list[dict]) -> list[tuple[int, int]]:
    """Plan all clicks before picking anything up. Preserve leftovers in their source slots."""
    if name not in GRID_RECIPES or any(slot.get('count') for slot in slots if slot['index'] < 10):
        raise RuntimeError('Expected a supported recipe and an empty crafting grid for ' + name)
    clicks = []
    for item, cells in GRID_RECIPES[name].items():
        pending = list(cells)
        for slot in slots:
            if not pending:
                break
            if slot.get('item') != 'minecraft:' + item or not slot.get('count'):
                continue
            count = min(len(pending), slot['count'])
            clicks.append((slot['index'], 0))
            for _ in range(count):
                clicks.append((pending.pop(0), 1))
            if slot['count'] > count:
                clicks.append((slot['index'], 0))
        if pending:
            raise RuntimeError('Missing ' + item + ' for ' + name)
    return clicks


def recipe(name: str, bridge: BridgeClient, wait_ticks: Callable[[int], None]) -> None:
    container: dict | None = bridge.state().get('container')
    if container is None:
        raise RuntimeError('Recipe selection requires a crafting screen')
    container_id = int(container['id'])
    if 'recipeBookVisible' in container:
        if not container['recipeBookVisible']:
            named_control('recipeBook.toggle', bridge, wait_ticks)
        named_control('recipeBook.all', bridge, wait_ticks)
        if bridge.state()['container']['recipeBookFiltering']:
            named_control('recipeBook.filter', bridge, wait_ticks)
        named_control('recipeBook.search', bridge, wait_ticks)
        bridge.command('recipe-search', text=name, containerId=container_id)
        wait_ticks(4)
        named_control(name, bridge, wait_ticks)
    elif container.get('class', '').endswith('.CraftingScreen'):
        for slot, button in grid_clicks(name, container['slots']):
            if (bridge.state().get('container') or {}).get('id') != container_id:
                raise RuntimeError('Container changed while placing recipe ' + name)
            window(dict(action='click', slot=slot, button=button), bridge, wait_ticks)
    else:
        raise RuntimeError('Recipe selection requires a crafting screen')
    for attempt in range(21):
        current: dict | None = bridge.state().get('container')
        if current is None or int(current['id']) != container_id:
            raise RuntimeError('Container changed while placing recipe ' + name)
        result: dict | None = next((slot for slot in current.get('slots', []) if slot['index'] == 0), None)
        if result is not None and result.get('name') == name and result.get('count', 0) > 0:
            return
        if attempt < 20:
            wait_ticks(2)
    raise BeatTimeout('Recipe book did not place craftable ingredients for ' + name)


def named_control(name: str, bridge: BridgeClient, wait_ticks: Callable[[int], None]) -> None:
    container: dict | None = bridge.state().get('container')
    controls: list[dict] = [] if container is None else [control for control in container.get('controls', []) if control.get('name') == name]
    if len(controls) != 1:
        raise RuntimeError('Expected one visible container control named ' + name + ', found ' + str(len(controls)))
    window({'action': 'button', 'index': int(controls[0]['index'])}, bridge, wait_ticks)


def move_to_slot(bridge: BridgeClient, index: int, wait_ticks: Callable[[int], None], targets: str = 'slots') -> int:
    state: dict = bridge.state()
    container: dict | None = state.get('container')
    if container is None:
        raise BeatTimeout('Inventory interaction requires an open container')
    slot: dict | None = next((slot for slot in container.get(targets, []) if slot['index'] == index), None)
    if slot is None:
        raise RuntimeError('Open container has no visible ' + targets + ' entry ' + str(index))
    cursor: dict = state['cursor']
    start_x: float = float(cursor['x'])
    start_y: float = float(cursor['y'])
    delta_x: float = float(slot['screenX']) - start_x
    delta_y: float = float(slot['screenY']) - start_y
    container_id: int = int(container['id'])
    glide(bridge, float(slot['screenX']), float(slot['screenY']), wait_ticks, containerId=container_id)
    return container_id


def glide(bridge: BridgeClient, x: float, y: float, wait_ticks: Callable[[int], None], ticks: int | None = None, **values: object) -> None:
    """A pointer move the bridge plans (Fitts reach, landing near the target), waited out from its `moveTicks`; `ticks`
    is a minimum."""
    if ticks is not None:
        values['ticks'] = ticks
    reply: dict = bridge.command('cursor', x=x, y=y, **values)
    planned: int = int(reply.get('moveTicks', 0) or 0)
    wait_motion(bridge, 'cursorMoving', max(planned, ticks or 0), CURSOR_SETTLE_TICKS, wait_ticks)


def wait_for(beat: dict, ctx: BeatContext) -> None:
    """Waits until a sound or particle lands, the actor is `near` an entity or point, the crosshair is on an entity, or
    the actor's `state` holds. In a control take a timeout is the absent outcome, not a failure."""
    bridge: BridgeClient = client_for(beat, ctx)
    start_tick: int = int(bridge.state()['ticks'])
    if ctx.cue_start is not None and bridge is ctx.bridge and ('sound' in beat or 'particle' in beat):
        start_tick = ctx.cue_start
    ctx.cue_start = None
    timeout: int = int(beat.get('timeout', WAIT_FOR_TIMEOUT))
    sound: str | None = beat.get('sound')
    if getattr(ctx.bridge, 'modded', False):
        sound = beat.get('moddedSound', sound)
    particle: str | None = beat.get('particle')
    waited: int = 0
    aim: dict[str, object] | None = {} if str(beat.get('crosshair', '')).lower() == 'entity' else None
    descending = beat.get('descending', False)
    airborne_hit = descending or beat.get('airborneHit', False)
    peak: float | None = None
    while True:
        if aim is None:
            if condition_met(beat, bridge, ctx, start_tick, sound, particle):
                if beat.get('recoil'):
                    press_keys(bridge, ['back'], [], ctx.random.randint(9, 12))
                return
        else:
            state: dict = bridge.state()
            position = state.get('position', {})
            airborne = position.get('onGround') is False
            eligible = not airborne_hit or airborne
            if descending:
                # Bulwark Bash needs more than 0.08 blocks of fall before the swing.
                y = position.get('y')
                if not airborne or y is None:
                    peak = None
                    eligible = False
                else:
                    peak = y if peak is None else max(peak, y)
                    eligible = y < peak - 0.08
            if eligible and str((position.get('target') or {}).get('type', '')).upper() == 'ENTITY':
                return
            if not airborne_hit:
                correct_aim(bridge, state, ctx, aim)
        if waited >= timeout:
            missing: str = 'waitFor ' + wanted(beat, sound, particle) + ' timed out after ' + str(timeout) + ' ticks'
            # The same falling strike has to be attempted in the unlearned control.
            if ctx.control and not airborne_hit:
                ctx.absent.append(missing)
                return
            raise BeatTimeout(missing)
        ctx.wait_ticks(1)
        waited += 1


def wanted(beat: dict, sound: str | None, particle: str | None) -> str:
    if 'near' in beat:
        near: dict = beat['near']
        return 'near ' + str(near.get('target', near.get('point'))) + ' within ' + format(float(near['within']), 'g')
    if 'crosshair' in beat:
        return 'crosshair on ' + str(beat['crosshair']) + (' while descending' if beat.get('descending') else '')
    if 'state' in beat:
        return 'state ' + str(beat['state'])
    return str(sound or particle)


def condition_met(beat: dict, bridge: BridgeClient, ctx: BeatContext, start_tick: int, sound: str | None, particle: str | None) -> bool:
    if 'near' in beat:
        near: dict = beat['near']
        here: tuple[float, float, float] = position_of(bridge.state())
        there: tuple[float, float, float] = origin_point(ctx.origin, near['point']) if 'point' in near else entity_position(str(near['target']), ctx)
        if 'groundApproach' in beat:
            return horizontal(here, there) <= beat['groundApproach']
        return math.dist(here, there) <= float(near['within'])
    if 'crosshair' in beat:
        target: dict = bridge.state().get('position', {}).get('target') or {}
        return str(target.get('type', '')).upper() == str(beat['crosshair']).upper()
    if 'state' in beat:
        player: dict = bridge.state().get('position', {})
        if beat['state'] == 'airborne':
            return player.get('onGround') is False
        return player.get(str(beat['state'])) is True
    return any(matches(event, sound, particle) for event in ctx.events_since(start_tick))


def matches(event: dict, sound: str | None, particle: str | None) -> bool:
    if sound is not None and evidence.named(event, 'sound', sound):
        return True
    return particle is not None and evidence.named(event, 'particle', particle)


def ui_tree(bridge: BridgeClient) -> dict:
    tree: object = bridge.command('ui').get('ui')
    return tree if isinstance(tree, dict) else {'screen': None}


def hud_model(tree: dict) -> dict:
    hud: object = tree.get('hud')
    model: object = hud.get('model') if isinstance(hud, dict) else None
    return model if isinstance(model, dict) else {}


def find_widget(tree: dict, beat: dict) -> dict | None:
    """The first visible widget whose id equals `widget`, or whose id starts with `widgetPrefix`, or whose label equals `label`."""
    for widget in tree.get('widgets', []):
        identifier: str = str(widget.get('id', ''))
        if ('widget' in beat and identifier == beat['widget']) or ('widgetPrefix' in beat and identifier.startswith(str(beat['widgetPrefix']))) \
                or ('label' in beat and widget.get('label') == beat['label']):
            return widget
    return None


def target_position(spec: dict, bridge: BridgeClient) -> tuple[float, float]:
    if 'containerSlot' in spec:
        container = bridge.state().get('container')
        if not container:
            raise BeatTimeout('Pointing at a slot requires an open container')
        for slot in container.get('slots', []):
            if slot['index'] == spec['containerSlot']:
                return float(slot['screenX']), float(slot['screenY'])
        raise RuntimeError('No visible container slot ' + str(spec['containerSlot']))
    if 'x' in spec:
        return float(spec['x']), float(spec['y'])
    widget: dict | None = find_widget(ui_tree(bridge), spec)
    if widget is None:
        raise RuntimeError('No widget matches ' + str({key: spec[key] for key in ('widget', 'widgetPrefix', 'label') if key in spec}))
    return float(widget['x']) + float(widget['w']) / 2, float(widget['y']) + float(widget['h']) / 2


def point(beat: dict, bridge: BridgeClient, wait_ticks: Callable[[int], None]) -> None:
    """Glides the drawn cursor to a widget's centre (or to `x`, `y` in GUI units) on the open screen; `ticks` is a
    minimum."""
    x, y = target_position(beat, bridge)
    glide(bridge, x, y, wait_ticks, int(beat['ticks']) if 'ticks' in beat else None)


def drag(beat: dict, bridge: BridgeClient, wait_ticks: Callable[[int], None]) -> None:
    """Points at `from`, holds `button`, eases the cursor to `to` (or `from` plus `toOffset`) over `ticks`, then releases."""
    ticks: int = int(beat.get('ticks', 12))
    button: int = int(beat.get('button', 0))
    start_x, start_y = target_position(beat['from'], bridge)
    if 'toOffset' in beat:
        end_x: float = start_x + float(beat['toOffset'][0])
        end_y: float = start_y + float(beat['toOffset'][1])
    else:
        end_x, end_y = target_position(beat['to'], bridge)
    # A preceding point beat may already have placed the pointer on the handle.
    cursor: dict = bridge.state().get('cursor', {})
    if not cursor or math.hypot(cursor['x'] - start_x, cursor['y'] - start_y) > 5.0:
        glide(bridge, start_x, start_y, wait_ticks)
    bridge.command('mouse', action='down', button=button)
    glide(bridge, end_x, end_y, wait_ticks, ticks)
    bridge.command('mouse', action='up', button=button)


def wait_ui(beat: dict, bridge: BridgeClient, wait_ticks: Callable[[int], None]) -> None:
    """Waits until the Adapt UI probe shows the named screen, or a widget matching the beat, for up to `timeout` ticks."""
    timeout: int = int(beat.get('timeout', 100))
    for _ in range(timeout):
        tree: dict = ui_tree(bridge)
        screen_ok: bool = 'screen' not in beat or tree.get('screen') == beat['screen']
        widget_ok: bool = not any(key in beat for key in ('widget', 'widgetPrefix', 'label')) or find_widget(tree, beat) is not None
        toasts: list = hud_model(tree).get('toasts') or []
        toast_ok: bool = 'toast' not in beat or any(t.get('kind') == beat['toast'] and not t.get('leaving') for t in toasts)
        if screen_ok and widget_ok and toast_ok:
            return
        wait_ticks(1)
    last = {key: tree[key] for key in ('screen', 'hovered', 'state') if key in tree} if timeout > 0 else {}
    raise BeatTimeout('UI did not show ' + str({key: value for key, value in beat.items() if key != 'verb'})
                      + ' within ' + str(timeout) + ' ticks. Last UI ' + str(last)[:300])


def window_budget(beat: dict) -> int:
    cursor: int = CURSOR_TICKS[1] + CURSOR_SETTLE_TICKS
    action: str = str(beat.get('action'))
    if action in ('click', 'shift', 'button', 'drop'):
        # The hidden bridge spends a tick on each of modifier down, move, press, release and modifier up.
        return cursor + int(beat.get('pause', 1)) + 2 + WINDOW_CLICK_TICKS
    if action == 'hover':
        return cursor + 12
    if action == 'recipe':
        cells: int = sum(len(slots) for slots in GRID_RECIPES.get(str(beat.get('name')), {}).values())
        # Each ingredient can need a pick-up, a drop per cell and a put-back; the recipe book needs five controls.
        return 3 * max(cells, 5) * window_budget({'action': 'click'}) + 4 + 2 * 20
    return 1


def spars_before_trigger(steps: list[dict]) -> bool:
    """Whether the actor fights a mob in melee before (or at) the trigger, so the fight happens at sword reach."""
    for beat in steps:
        if beat.get('verb') == 'spar' and beat.get('actor') != choreography.OPPONENT:
            return True
        if beat.get('verb') == 'mark' and beat.get('name') == TRIGGER_MARK:
            return False
    return False


def tick_budget(steps: list[dict], origin: tuple[float, float, float], start: tuple[float, float, float]) -> int:
    """An upper bound on the ticks `steps` can run, counting turns, approaches, cursor travel and timeouts."""
    total: int = 0
    here: tuple[float, float, float] = start
    for beat in steps:
        verb: str = str(beat.get('verb'))
        ticks: int = int(beat.get('ticks', 0)) if isinstance(beat.get('ticks'), int) else 0
        if verb in ('look', 'lookAt'):
            total += turn_budget(ticks or None, str(beat.get('style', 'saccade')))
        elif verb == 'spar':
            total += turn_budget() + int(beat.get('timeout', SPAR_TIMEOUT)) + 1
        elif verb == 'approach':
            if 'target' in beat:
                total += approach_budget(UNKNOWN_APPROACH_BLOCKS) + APPROACH_BASE_TICKS
            else:
                goal: tuple[float, float, float] = origin_point(origin, beat['to'])
                total += approach_budget(horizontal(here, goal))
                if beat.get('actor') != choreography.OPPONENT:
                    here = goal
            total += 2 * turn_budget()
        elif verb == 'glance':
            total += 2 * turn_budget() + int(beat.get('hold', GLANCE_HOLD))
        elif verb == 'track':
            total += ticks + TRACK_END_TICKS + 1 + (PROJECTILE_WAIT_TICKS if beat.get('target') == PROJECTILE else 0)
        elif verb == 'watch':
            total += turn_budget() + ticks + TRACK_END_TICKS + 1
        elif verb in ('keys', 'tap'):
            total += (ticks or 2) + KEY_JITTER_TICKS
        elif verb in ('wait', 'idle', 'hold'):
            total += ticks
        elif verb in ('waitFor', 'waitUi'):
            total += int(beat.get('timeout', UI_TIMEOUT)) + 1
        elif verb == 'window':
            total += window_budget(beat)
        elif verb == 'point':
            total += max(ticks, CURSOR_TICKS[1]) + CURSOR_SETTLE_TICKS
        elif verb == 'drag':
            total += CURSOR_TICKS[1] + max(ticks, CURSOR_TICKS[1]) + 2 * CURSOR_SETTLE_TICKS
        else:
            total += 1
    return total
