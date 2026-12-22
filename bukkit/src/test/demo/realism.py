"""Take realism and readability gate (CONTRACT.md section 5) from the bridge `pose-trail` rows and `project` replies.

Trail rows are `[tick, x, y, z, yaw, pitch, onGround, sprinting, screenOpen, screenId, cursorX, cursorY, health, hurtTime]`
on the recording client's tick counter, starting at capture tick 0. Marks are ticks from that first row, the same clock media_verify reads.
`projections` maps `trigger`, `result`, `settled` and `end` to a frame `{"subject": row, "span": [bottom, top],
"fit": [rows], "actor": [feet, head], "spacing": blocks}` (every field but `subject` optional), where a row is
`[u, v, depth, visible]`, plus `series`: `[tick, frame]` rows from `result` to the end of the clip.
"""
import math

TICK_RATE: int = 20
# A view held with zero mouse counts turns less than this in a tick.
FROZEN_DEG: float = 0.01
INPUT_TURN_DEG: float = 0.5
INPUT_MOVE_BLOCKS: float = 0.03
PEAK_WINDOW: int = 3
# Version 2 turns of 120 deg peak near 25 deg a tick (Fitts timing, peak at 30 to 45 percent); these are sanity bounds.
PEAK_SPEED: float = 30.0
MAX_STEP: float = 36.0
# A tick where the body moves further than this is a teleport (a set's spawn, a rewind): its view change is not a turn.
TELEPORT_BLOCKS: float = 1.0
# Holds last 0.25 to 0.8 s; no view stays still longer than 0.9 s.
FROZEN_RUN: int = 18
# A deliberate move: a turn faster than an idle flick (deg per tick), a step, a swing or a screen. Reviewers read a
# figure that only twitches as standing still: no more than 1.5 s of it between the first input and the trigger, and
# no more than 1.2 s of it from the result to the end of the clip.
ACTION_TURN_DEG: float = 1.0
LEAD_IDLE: int = 30
TAIL_IDLE: int = 24
FIRST_INPUT: int = 15
TRIGGER_AFTER_INPUT: int = 50
# The cause comes inside the first 3 s of the clip, walking included: a 5 to 10 s loop has 1 to 2 s of setup.
TRIGGER_BY: int = 60
APPROACH_TICKS_PER_BLOCK: int = 8
AFTER_TRIGGER: int = 70
FRAME_LOW: float = 0.2
FRAME_HIGH: float = 0.8
# Between `result` and `settled` the subject stays inside the middle 80 percent of the frame.
HOLD_LOW: float = 0.1
HOLD_HIGH: float = 0.9
RESULT_HOLD: int = 20
# Past 1.5 s of result hold the clip is dead air (the round-1 reviewers' most common note); the tail adds 0.6 to 1.2 s.
RESULT_HOLD_MAX: int = 30
SETTLED_TAIL: tuple[int, int] = (12, 24)
LENGTH: tuple[int, int] = (100, 200)
# The subject at the cause and the result: at least a tenth of the frame height, never more than 60 percent.
SUBJECT_LOW: float = 0.10
SUBJECT_HIGH: float = 0.60
ACTOR_LOW: float = 0.30
ACTOR_HIGH: float = 0.45
FIT_MARGIN: float = 0.03
MELEE_SPACING: tuple[float, float] = (2.0, 3.5)
CURSOR_MOTION: float = 0.5
# A pointer on an open screen dwells 120 to 350 ms before a click; held longer than this it reads as a frozen screen.
POINTER_STILL: int = 12
# A hit on the actor before `settled` (hurt tilt, a heart lost, an XP line) reads as a jump cut unless the entry says why.
HURT_COLUMN: int = 13
FRAMES: tuple[str, ...] = ('trigger', 'result', 'settled', 'end')
SIZED: tuple[str, ...] = ('trigger', 'result', 'settled')


def wrap(angle: float) -> float:
    return (angle + 180.0) % 360.0 - 180.0


def view_step(before: list[object], after: list[object]) -> float:
    """The view change over a tick; zero across a teleport, which sets the view with the position."""
    if move_step(before, after) > TELEPORT_BLOCKS:
        return 0.0
    return math.hypot(wrap(float(after[4]) - float(before[4])), float(after[5]) - float(before[5]))


def hurt_ticks(rows: list[list[object]], start: int) -> list[int]:
    """Ticks (from `start`) where the actor took a hit: hurtTime jumps up."""
    return [int(after[0]) - start for before, after in zip(rows, rows[1:])
            if len(after) > HURT_COLUMN and len(before) > HURT_COLUMN and int(after[HURT_COLUMN]) > int(before[HURT_COLUMN])]


def printed(value: float, places: int) -> float:
    """A figure at the precision its reason prints, so a value shown at the limit is at the limit."""
    return round(value, places)


def move_step(before: list[object], after: list[object]) -> float:
    return math.hypot(float(after[1]) - float(before[1]), float(after[3]) - float(before[3]))


def frame_point(row: object) -> dict | None:
    if isinstance(row, (list, tuple)) and len(row) == 4:
        return {'u': float(row[0]), 'v': float(row[1]), 'depth': float(row[2]), 'visible': bool(row[3])}
    return None


def point_pair(value: object) -> tuple[dict | None, dict | None]:
    return (frame_point(value[0]), frame_point(value[1])) if isinstance(value, (list, tuple)) and len(value) == 2 else (None, None)


def seen(point: dict | None) -> bool:
    return point is not None and point['visible'] and point['depth'] > 0


def inside(point: dict, low: float, high: float) -> bool:
    return low <= point['u'] <= high and low <= point['v'] <= high


def pointer_still(rows: list[list[object]]) -> int:
    """Longest run of ticks with a screen open and the drawn pointer not moving."""
    longest: int = 0
    run: int = 0
    for before, after in zip(rows, rows[1:]):
        if len(after) > 11 and len(before) > 11 and bool(after[8]) and bool(before[8]) \
                and math.hypot(float(after[10]) - float(before[10]), float(after[11]) - float(before[11])) < CURSOR_MOTION:
            run += 1
            longest = max(longest, run)
        else:
            run = 0
    return longest


def frame_figures(name: str, reply: dict) -> dict:
    subject: dict | None = frame_point(reply.get('subject'))
    bottom, top = point_pair(reply.get('span'))
    feet, head = point_pair(reply.get('actor'))
    fit: object = reply.get('fit')
    rows: list[dict | None] = [frame_point(row) for row in fit] if isinstance(fit, list) else []
    spacing: object = reply.get('spacing')
    return {
        'subject_' + name: subject,
        'subject_height_' + name: round(abs(bottom['v'] - top['v']), 4) if bottom and top else None,
        'actor_height_' + name: round(abs(feet['v'] - head['v']), 4) if feet and head else None,
        'actor_seen_' + name: (seen(feet) and seen(head)) if feet and head else None,
        # The radius is about the frame, not line of sight: a point below a subject near the ground sits inside the dirt.
        'fit_' + name: all(row is not None and row['depth'] > 0 and inside(row, FIT_MARGIN, 1.0 - FIT_MARGIN) for row in rows) if rows else None,
        'spacing_' + name: float(spacing) if isinstance(spacing, (int, float)) and not isinstance(spacing, bool) else None,
    }


def hold_figures(series: object, result: int | None, settled: int | None) -> dict:
    """Series rows from `result` to `settled` and the ticks among them where the subject left the middle 80 percent."""
    rows: list[tuple[int, dict | None]] = []
    if isinstance(series, list) and result is not None and settled is not None:
        for row in series:
            if isinstance(row, (list, tuple)) and len(row) == 2 and isinstance(row[1], dict) and result <= int(row[0]) <= settled:
                rows.append((int(row[0]), frame_point(row[1].get('subject'))))
    return {'hold_rows': len(rows), 'hold_lost': [tick for tick, point in rows if not (seen(point) and inside(point, HOLD_LOW, HOLD_HIGH))]}


def view_metrics(trail: list[list[object]], marks: dict[str, int], fps: int = TICK_RATE, projections: dict | None = None) -> dict:
    """Per-tick view figures; `fps` is the trail's sample rate and must be a multiple of 20."""
    if fps < TICK_RATE or fps % TICK_RATE:
        raise ValueError('trail sample rate must be a multiple of 20, got ' + str(fps))
    rows: list[list[object]] = trail[::fps // TICK_RATE]
    if len(rows) < 2:
        raise ValueError('pose trail has fewer than two ticks')
    start: int = int(rows[0][0])
    steps: list[float] = [view_step(rows[index - 1], rows[index]) for index in range(1, len(rows))]
    windows: list[float] = [sum(steps[index:index + PEAK_WINDOW]) / PEAK_WINDOW for index in range(max(1, len(steps) - PEAK_WINDOW + 1))]
    run: int = 0
    longest: int = 0
    screen_ticks: int = 0
    screen_before_trigger: int = 0
    trigger: int | None = int(marks['trigger']) if 'trigger' in marks else None
    first_input: int | None = None
    acted: list[bool] = [False]
    for index, step in enumerate(steps, 1):
        before, after = rows[index - 1], rows[index]
        moved: float = move_step(before, after)
        acted.append(step > ACTION_TURN_DEG or moved > INPUT_MOVE_BLOCKS or bool(after[7]) or bool(before[8]) or bool(after[8]))
        if first_input is None and (step > INPUT_TURN_DEG or moved > INPUT_MOVE_BLOCKS or bool(after[7]) or bool(before[8]) != bool(after[8])):
            first_input = int(after[0]) - start
        if bool(before[8]) or bool(after[8]):
            screen_ticks += 1
            if trigger is not None and int(after[0]) - start <= trigger:
                screen_before_trigger += 1
            run = 0
            continue
        run = run + 1 if step <= FROZEN_DEG else 0
        longest = max(longest, run)
    end: int = int(rows[-1][0]) - start
    travel: float = sum(move_step(rows[index - 1], rows[index]) for index in range(1, len(rows))
                        if trigger is None or int(rows[index][0]) - start <= trigger)
    result: int | None = int(marks['result']) if 'result' in marks else None
    settled: int | None = int(marks['settled']) if 'settled' in marks else None
    metrics: dict = {
        'ticks': end,
        'peak_speed': round(max(windows), 3),
        'max_step': round(max(steps), 3),
        'longest_frozen': longest,
        'screen_ticks': screen_ticks,
        'screen_before_trigger': screen_before_trigger,
        'first_input': first_input,
        'trigger': trigger,
        'result': result,
        'settled': settled,
        'after_trigger': None if trigger is None else end - trigger,
        'after_settled': None if settled is None else end - settled,
        'travel_before_trigger': round(travel, 3),
        'idle_lead': None if trigger is None or first_input is None else idle_run(acted, first_input, trigger),
        'idle_tail': None if result is None else idle_run(acted, result, end),
        'pointer_still': pointer_still(rows),
        'hurt': hurt_ticks(rows, start),
        'marks': {name: int(tick) for name, tick in marks.items()},
    }
    for name in FRAMES:
        metrics.update(frame_figures(name, (projections or {}).get(name) or {}))
    metrics.update(hold_figures((projections or {}).get('series'), result, settled))
    metrics['subject_peak'] = peak_figures((projections or {}).get('series'), trigger, settled)
    return metrics


def idle_run(acted: list[bool], start: int, end: int) -> int:
    """The longest run of ticks without a deliberate move from tick `start` to `end` (ticks from the trail start)."""
    longest: int = 0
    run: int = 0
    for tick in range(max(0, start + 1), min(len(acted) - 1, end) + 1):
        run = 0 if acted[tick] else run + 1
        longest = max(longest, run)
    return longest


def liveliness_reasons(metrics: dict, entry: dict, who: str = '') -> list[str]:
    """Dead air: the filmed figure standing with only idle twitches before the trigger or after the result."""
    reasons: list[str] = []
    lead: int | None = metrics.get('idle_lead')
    if lead is not None and lead > LEAD_IDLE:
        reasons.append(f'{who}no deliberate move for {lead} ticks before the trigger (max {LEAD_IDLE})')
    tail: int | None = metrics.get('idle_tail')
    if tail is not None and tail > TAIL_IDLE and not reason_given(entry, 'longWait'):
        reasons.append(f'{who}no deliberate move for {tail} ticks after the result (max {TAIL_IDLE}): react to it, or end the take')
    return reasons


def peak_figures(series: object, trigger: int | None, settled: int | None) -> list[float] | None:
    """The largest subject height in the series rows from `trigger` to `settled`, as `[tick, height]`."""
    peak: list[float] | None = None
    if not isinstance(series, list) or trigger is None:
        return None
    for row in series:
        if not (isinstance(row, (list, tuple)) and len(row) == 2 and isinstance(row[1], dict)):
            continue
        tick: int = int(row[0])
        if tick < trigger or (settled is not None and tick > settled):
            continue
        bottom, top = point_pair(row[1].get('span'))
        if bottom and top and (peak is None or abs(bottom['v'] - top['v']) > peak[1]):
            peak = [tick, round(abs(bottom['v'] - top['v']), 4)]
    return peak


def motion_reasons(metrics: dict) -> list[str]:
    """The turn-speed limits, which hold for the filmed actor's own view on an observer take as well as for the camera."""
    reasons: list[str] = []
    if metrics['peak_speed'] > PEAK_SPEED:
        reasons.append(f'peak view speed {metrics["peak_speed"]:.1f} deg/tick (max {PEAK_SPEED:g})')
    if metrics['max_step'] > MAX_STEP:
        reasons.append(f'single-tick view change {metrics["max_step"]:.1f} deg (max {MAX_STEP:g})')
    return reasons


def actor_reasons(metrics: dict, entry: dict) -> list[str]:
    """On an observer take, the actor trail's turn speeds, first input and hits: the filmed player must still move like a
    person and not be hit before the take settles."""
    reasons: list[str] = motion_reasons(metrics)
    first_input: int | None = metrics['first_input']
    if first_input is None or first_input > FIRST_INPUT:
        reasons.append('no actor input in the take' if first_input is None else f'actor first input at tick {first_input} (max {FIRST_INPUT})')
    return reasons + hurt_reasons(metrics, entry) + liveliness_reasons(metrics, entry, 'actor makes ')


def hurt_reasons(metrics: dict, entry: dict) -> list[str]:
    settled: int | None = metrics['settled']
    hits: list[int] = [tick for tick in metrics['hurt'] if settled is None or tick <= settled]
    if not hits or reason_given(entry, 'hurt'):
        return []
    return [f'actor hurt at tick {hits[0]} ({len(hits)} hit{"s" if len(hits) > 1 else ""} before settled): '
            'the hurt tilt reads as a jump cut (strike first, or give a "hurt" reason)']


def melee_trigger(entry: dict) -> bool:
    """Whether the actor's own melee swing is the trigger: a spar or an attack click before the trigger mark."""
    for beat in entry.get('beats', []):
        if not isinstance(beat, dict) or beat.get('actor') == 'opponent':
            continue
        if beat.get('verb') == 'mark' and beat.get('name') == 'trigger':
            return False
        if beat.get('verb') == 'spar' or (beat.get('verb') == 'click' and beat.get('key') == 'attack'):
            return True
    return False


def reason_given(entry: dict, name: str) -> bool:
    value: object = entry.get(name)
    return isinstance(value, str) and value.strip() != ''


def camera_fit(entry: dict) -> float | None:
    camera: object = entry.get('camera')
    fit: object = camera.get('fit') if isinstance(camera, dict) else None
    return float(fit) if isinstance(fit, (int, float)) and not isinstance(fit, bool) else None


def timing_reasons(metrics: dict, entry: dict, ui: bool, actor: dict | None) -> list[str]:
    reasons: list[str] = []
    first_input: int | None = metrics['first_input']
    # On an observer take the camera only follows; actor_reasons holds the actor trail to the first-input rule.
    if actor is None and (first_input is None or first_input > FIRST_INPUT):
        reasons.append('no input in the take' if first_input is None else f'first input at tick {first_input} (max {FIRST_INPUT})')
    trigger: int | None = metrics['trigger']
    if trigger is None:
        if not ui:
            reasons.append('no trigger mark')
    else:
        timing: dict = actor or metrics
        # Walking up to the thing is the point of a take, however the beats drive it (approach, a run-up, a swim): the
        # measured travel before the trigger buys its time.
        limit: float = TRIGGER_AFTER_INPUT + APPROACH_TICKS_PER_BLOCK * timing['travel_before_trigger']
        acted: int | None = timing['first_input']
        # Ticks in a menu are the trigger's own clicks (a menu confirm is the cause), not dead time before it.
        waited: int = 0 if acted is None else trigger - acted - int(timing.get('screen_before_trigger', 0))
        if acted is not None and waited > limit:
            reasons.append(f'trigger mark {waited} ticks after the first input, menu time aside (max {limit:.0f})')
        # The same menu time aside: an anvil or a crafting grid worked before the trigger is the cause being set up on
        # screen, not a pre-roll.
        if not ui and trigger - int(timing.get('screen_before_trigger', 0)) > TRIGGER_BY:
            reasons.append(f'trigger at tick {trigger} (max {TRIGGER_BY}): the setup before the cause is too long')
        if metrics['after_trigger'] > AFTER_TRIGGER and not reason_given(entry, 'longWait'):
            reasons.append(f'{metrics["after_trigger"]} ticks after the trigger mark (max {AFTER_TRIGGER})')
    result: int | None = metrics['result']
    settled: int | None = metrics['settled']
    if result is None or settled is None:
        reasons.append('no ' + ' or '.join(name for name, tick in (('result', result), ('settled', settled)) if tick is None) + ' mark')
    else:
        if trigger is not None and result < trigger:
            reasons.append(f'result mark at tick {result} before the trigger at {trigger}')
        if settled - result < RESULT_HOLD:
            reasons.append(f'result held {settled - result} ticks before settled (min {RESULT_HOLD})')
        elif settled - result > RESULT_HOLD_MAX and not reason_given(entry, 'longWait'):
            reasons.append(f'result held {settled - result} ticks before settled (max {RESULT_HOLD_MAX}): end the take, or give a "longWait" reason')
        low, high = SETTLED_TAIL
        if not low <= metrics['after_settled'] <= high:
            reasons.append(f'clip ends {metrics["after_settled"]} ticks after settled (want {low} to {high})')
    low, high = LENGTH
    if not low <= metrics['ticks'] <= high and not reason_given(entry, 'length'):
        reasons.append(f'take is {metrics["ticks"] / TICK_RATE:.2f} s long (want {low / TICK_RATE:g} to {high / TICK_RATE:g} s, or a "length" reason)')
    if metrics['pointer_still'] > POINTER_STILL:
        reasons.append(f'pointer held still on an open screen for {metrics["pointer_still"]} ticks (max {POINTER_STILL})')
    return reasons


def framing_reasons(metrics: dict, entry: dict, first_person: bool = False) -> list[str]:
    reasons: list[str] = []
    if 'subject' not in entry:
        reasons.append('entry has no subject to frame')
    elif first_person and (entry.get('subject') or {}).get('target') == 'actor':
        # The first person camera sits in the actor's head: its feet project far below the frame, which used to read as
        # a dozen framing faults. One reason names the real fault.
        return ['subject is the actor in a first person take: give the point the viewer watches, or shoot it observer']
    for frame in FRAMES:
        subject: dict | None = metrics['subject_' + frame]
        if subject is None:
            reasons.append(f'no subject projection at {frame}')
        elif not subject['visible']:
            reasons.append(f'subject not visible at {frame}')
        elif not inside(subject, FRAME_LOW, FRAME_HIGH):
            reasons.append(f'subject outside the middle 60 percent at {frame} (u {subject["u"]:.2f}, v {subject["v"]:.2f})')
    for frame in SIZED:
        height: float | None = metrics['subject_height_' + frame]
        if height is None:
            if frame == 'result':
                reasons.append('no subject span at result')
        elif frame == 'result' and printed(height, 2) < SUBJECT_LOW:
            reasons.append(f'subject {height:.0%} of the frame height at result (min {SUBJECT_LOW:.0%})')
        elif printed(height, 2) > SUBJECT_HIGH:
            reasons.append(f'subject fills {height:.0%} of the frame height at {frame} (max {SUBJECT_HIGH:.0%})')
    peak: list[float] | None = metrics['subject_peak']
    if peak is not None and printed(peak[1], 2) > SUBJECT_HIGH:
        reasons.append(f'subject fills {peak[1]:.0%} of the frame height at tick {peak[0]:.0f} (max {SUBJECT_HIGH:.0%})')
    if metrics['result'] is not None and metrics['settled'] is not None:
        if metrics['hold_rows'] == 0:
            reasons.append('no projection series from result to settled')
        elif metrics['hold_lost']:
            reasons.append(f'subject leaves the frame between result and settled at tick {metrics["hold_lost"][0]}')
    spacing: float | None = metrics['spacing_trigger']
    low, high = MELEE_SPACING
    if spacing is not None and melee_trigger(entry) and not low <= printed(spacing, 1) <= high:
        reasons.append(f'mob {spacing:.1f} blocks away at the melee trigger (want {low:g} to {high:g})')
    return reasons


def observer_reasons(metrics: dict, entry: dict) -> list[str]:
    reasons: list[str] = []
    fit: float | None = camera_fit(entry)
    for frame in ('trigger', 'result'):
        height: float | None = metrics['actor_height_' + frame]
        if metrics['actor_seen_' + frame] is False:
            reasons.append(f'observer actor hidden or behind the camera at {frame}')
        elif fit is not None:
            if metrics['fit_' + frame] is None:
                reasons.append(f'no camera.fit projection at {frame}')
            elif not metrics['fit_' + frame]:
                reasons.append(f'the {fit:g} block radius around the subject is not all in frame at {frame}')
        elif height is not None and not ACTOR_LOW <= printed(height, 2) <= ACTOR_HIGH:
            reasons.append(f'observer actor height {height:.0%} of the frame at {frame} (want {ACTOR_LOW:.0%} to {ACTOR_HIGH:.0%})')
    return reasons


def judge(metrics: dict, entry: dict, population: str = '', actor: dict | None = None) -> list[str]:
    """Reasons the take fails the realism gate; empty when it passes. `actor` is the filmed actor's trail metrics on an
    observer take, whose input and travel time the trigger, since the camera only turns."""
    ui: bool = population == 'ui'
    reasons: list[str] = motion_reasons(metrics)
    if not ui and metrics['longest_frozen'] > FROZEN_RUN:
        reasons.append(f'frozen run of {metrics["longest_frozen"]} ticks (max {FROZEN_RUN})')
    reasons += timing_reasons(metrics, entry, ui, actor)
    if actor is None:
        reasons += hurt_reasons(metrics, entry)
        if not ui:
            reasons += liveliness_reasons(metrics, entry)
    # An observer take projects the actor (or brings the actor's trail); a first person take has neither, and its
    # camera.fit belongs to the observer camera of the same entry.
    observer: bool = actor is not None or any(metrics['actor_seen_' + frame] is not None for frame in ('trigger', 'result'))
    if not ui:
        reasons += framing_reasons(metrics, entry, not observer)
    if observer:
        reasons += observer_reasons(metrics, entry)
    return reasons
