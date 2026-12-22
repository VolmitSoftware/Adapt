import json
import math
import subprocess
from dataclasses import dataclass, field
from pathlib import Path

import clip_check
import motion_metrics

FFMPEG: Path = motion_metrics.FFMPEG
FFPROBE: Path = motion_metrics.FFPROBE
MIN_FPS: float = 60.0
FRAMES_PER_TICK: int = 3
MARK_TICKS: int = 10
# A whole-frame shift counts as a screen opening only this close to a tick where the trail's screenOpen flips.
SCREEN_TICKS: int = 2
LUMA_FLOOR: float = 6.0
# GUI units a pointer has to travel in one tick for that tick to count as motion on an open screen.
CURSOR_MOTION: float = 0.5

# Version 2 motion (CONTRACT.md section 6). Per-frame input spreads velocity changes evenly over the three frames of a
# tick, so the share on the first frame is 1/3; more than three binomial deviations above it is tick-rate input.
LOCK_MIN_EVENTS: int = 10
LOCK_SIGMAS: float = 3.0
# Fitts timing grows about 50 ms per bit (150 to 250 ms small, 300 to 550 ms at 60 to 120 deg); a clip whose turns
# span 1.5 bits or more and grow less than 15 ms per bit uses one template.
FITTS_MIN_TURNS: int = 4
FITTS_MIN_SPREAD: float = 1.5
FITTS_MIN_SLOPE: float = 15.0
STILL_LIMIT_S: float = 0.9
CONSTANT_LIMIT_FRAMES: int = 15
FIRST_TURN_S: float = 0.15
# Within half a second of the cause or the result a turn of 15 deg or more must not peak above 2 deg a frame (120 deg/s,
# about twice the beat layer's payoff pursuit speed), unless the ability moves the player.
PAYOFF_MARKS: tuple[str, ...] = ('trigger', 'result')
PAYOFF_WINDOW_S: float = 0.5
PAYOFF_TURN_DEG: float = 15.0
PAYOFF_PEAK_DEG: float = 2.0
# A pointer that moves per frame leaves no repeated frame while it moves; a tick-rate pointer repeats two of three.
# Round 2 review: clips opened on 0.25 to 0.5 s of identical frames, ended inside a fresh move, and the observer's
# handheld noise stepped between identical frames. From the frame trail.
OPENING_STILL_S: float = 0.2
CLOSING_TRAVEL_DEG: float = 4.0
VIEW_REPEAT_SHARE: float = 0.05
POINTER_MIN_FRAMES: int = 9
POINTER_HELD_SHARE: float = 0.25


@dataclass(frozen=True)
class Verdict:
    ok: bool
    reasons: list[str] = field(default_factory=list)
    metrics: dict = field(default_factory=dict)


def probe(clip: Path) -> tuple[float, float]:
    result: subprocess.CompletedProcess = subprocess.run(
        [str(FFPROBE), '-v', 'error', '-select_streams', 'v:0', '-show_entries', 'stream=avg_frame_rate,nb_frames:format=duration', '-of', 'json', str(clip)],
        capture_output=True, text=True, check=False)
    if result.returncode != 0:
        raise RuntimeError('ffprobe failed for ' + clip.name + ': ' + result.stderr[-500:])
    data: dict = json.loads(result.stdout)
    duration: float = float(data['format']['duration'])
    stream: dict = data['streams'][0]
    numerator, _, denominator = stream['avg_frame_rate'].partition('/')
    fps: float = float(numerator) / float(denominator) if float(denominator or 0) else 0.0
    if fps <= 0 and stream.get('nb_frames', 'N/A').isdigit() and duration > 0:
        fps = int(stream['nb_frames']) / duration
    return duration, fps


def seconds(value: float) -> str:
    return format(value, '.2f') + ' s'


def lock_limit(events: int) -> float:
    return 1 / 3 + LOCK_SIGMAS * math.sqrt((1 / 3) * (2 / 3) / events)


def motion_reasons(metrics: dict, marks: dict[str, int], fps: float, *, static: bool, calm: bool, observer: bool = False) -> list[str]:
    """The version 2 motion checks on `motion_metrics.figures` output, plus the frame-trail checks when it has them."""
    reasons: list[str] = []
    opening: float | None = metrics.get('opening_still_s')
    if not static and opening is not None and opening > OPENING_STILL_S:
        reasons.append(f'opens on a held view for {seconds(opening)} (max {seconds(OPENING_STILL_S)})')
    closing: float | None = metrics.get('closing_travel_deg')
    if closing is not None and closing > CLOSING_TRAVEL_DEG:
        reasons.append(f'ends {closing:.1f} deg into a move in its last {seconds(motion_metrics.CLOSING_FRAMES / fps)} '
                       f'(max {CLOSING_TRAVEL_DEG:g}): it reads as cut off')
    repeated: float | None = metrics.get('view_repeat_share')
    if observer and repeated is not None and repeated > VIEW_REPEAT_SHARE:
        reasons.append(f'observer view repeats on {repeated:.0%} of frames (max {VIEW_REPEAT_SHARE:.0%}): the camera steps instead of drifting')
    events: int = int(metrics['lock_events'])
    if events >= LOCK_MIN_EVENTS and metrics['lock_share'] > lock_limit(events):
        reasons.append(f'{metrics["lock_share"]:.0%} of {events} velocity changes land on a tick boundary (max {lock_limit(events):.0%}): '
                       'the view moves per tick, not per frame')
    turns: list[list[float]] = metrics['turns']
    slope: float | None = metrics['fitts_slope_ms']
    if len(turns) >= FITTS_MIN_TURNS and metrics['fitts_spread_bits'] >= FITTS_MIN_SPREAD and slope is not None and slope < FITTS_MIN_SLOPE:
        reasons.append(f'turn time grows {slope:g} ms per Fitts bit over {len(turns)} turns (min {FITTS_MIN_SLOPE:g}): one template for every amplitude')
    if not static and metrics['longest_still_s'] > STILL_LIMIT_S:
        reasons.append(f'view still for {seconds(metrics["longest_still_s"])} from {seconds(metrics["longest_still_at_s"])} (max {seconds(STILL_LIMIT_S)})')
    if not static and metrics['longest_quiet_s'] > motion_metrics.QUIET_LIMIT_S:
        reasons.append(f'view quiet for {seconds(metrics["longest_quiet_s"])} from {seconds(metrics["longest_quiet_at_s"])} '
                       f'(under {motion_metrics.QUIET_PX / motion_metrics.PX_PER_DEG:.2f} deg per {motion_metrics.QUIET_WINDOW} frames; '
                       f'max {seconds(motion_metrics.QUIET_LIMIT_S)})')
    for start, length, speed in metrics['constant_runs'][:3]:
        reasons.append(f'constant-speed pan of {seconds(length)} at {speed * fps:.0f} deg/s from {seconds(start)}')
    if turns and turns[0][0] < FIRST_TURN_S:
        reasons.append(f'opens with a turn at {seconds(turns[0][0])} (first action no earlier than {seconds(FIRST_TURN_S)})')
    if calm:
        for name in PAYOFF_MARKS:
            if name not in marks:
                continue
            at: float = float(marks[name]) / motion_metrics.TICK_RATE
            for start, length, amplitude, peak in turns:
                if start <= at + PAYOFF_WINDOW_S and start + length >= at - PAYOFF_WINDOW_S and amplitude >= PAYOFF_TURN_DEG and peak > PAYOFF_PEAK_DEG:
                    reasons.append(f'{amplitude:.0f} deg turn at {seconds(start)} peaking at {peak * fps:.0f} deg/s within {seconds(PAYOFF_WINDOW_S)} of {name}')
    for frame in metrics['hitches'][:3]:
        reasons.append(f'frame {frame} repeats the one before while the view moves (capture hitch)')
    if metrics['pointer_frames'] >= POINTER_MIN_FRAMES and metrics['pointer_held_share'] > POINTER_HELD_SHARE:
        reasons.append(f'pointer holds still on {metrics["pointer_held_share"]:.0%} of the frames it moves in (max {POINTER_HELD_SHARE:.0%}): it moves per tick')
    return reasons


def judge(metrics: dict, ticks: int, marks: dict[str, int], capture: dict, *, static: bool = False,
          screens: list[int] | None = None, calm: bool = True, observer: bool = False) -> list[str]:
    """The section 6 clip rules applied to `motion_metrics.measure` output, the take's tick count, its marks (ticks from the
    recording start) and the bridge `record-stop` reply. `screens` are the ticks where the recording client's screen opened
    or closed; when given, a whole-frame shift elsewhere (a cut, not a screen) is judged as a snap. `calm: False` lifts the
    payoff turn rule for an ability that moves the player."""
    reasons: list[str] = []
    fps: float = float(metrics['fps'])
    frames: int = int(metrics['frames'])
    if fps < MIN_FPS:
        reasons.append('frame rate ' + format(fps, 'g') + ' below ' + format(MIN_FPS, 'g'))
    if frames != FRAMES_PER_TICK * ticks:
        reasons.append('frame count ' + str(frames) + ' is not ' + str(FRAMES_PER_TICK) + ' x ' + str(ticks) + ' ticks')
    captured: int = int(capture.get('frames') or frames)
    dropped: int = int(capture.get('dropped') or 0)
    if dropped:
        repeated: list[int] = [int(frame) for frame in capture.get('repeats') or []]
        named: str = ' (frames ' + ', '.join(str(frame) for frame in repeated[:8]) + ' repeat the one before)' if repeated else ''
        reasons.append('dropped ' + str(dropped) + ' of ' + str(captured) + ' frames' + named)
    reasons += motion_reasons(metrics, marks, fps if fps > 0 else MIN_FPS, static=static, calm=calm, observer=observer)
    frames_per_tick: float = fps / motion_metrics.TICK_RATE if fps > 0 else 1.0
    mark_ticks: list[float] = [float(value) for value in marks.values() if isinstance(value, (int, float))]
    candidates: list[int] = list(metrics['snaps'])
    if screens is not None:
        # A screen opening or closing on the trail excuses the jump it makes, whichever way the scan classed it.
        candidates = [frame for frame in candidates + list(metrics['screen_changes'])
                      if not any(abs(frame / frames_per_tick - tick) <= SCREEN_TICKS for tick in screens)]
    loose: list[int] = sorted(frame for frame in candidates if not any(abs(frame / frames_per_tick - mark) <= MARK_TICKS for mark in mark_ticks))
    if loose:
        reasons.append('snap at ' + ', '.join('frame ' + str(frame) + ' (tick ' + format(frame / frames_per_tick, '.0f') + ')' for frame in loose[:5])
                       + ', not within ' + str(MARK_TICKS) + ' ticks of a mark' + (' (' + str(len(loose)) + ' in all)' if len(loose) > 5 else ''))
    luma: list[float] = metrics['luma']
    dark: list[float] = [value for value in luma if value < LUMA_FLOOR]
    if not luma or len(dark) * 2 > len(luma):
        reasons.append('black: ' + str(len(dark)) + ' of ' + str(len(luma)) + ' sampled frames below mean luma ' + format(LUMA_FLOOR, 'g'))
    return reasons


def verify(clip: Path, ticks: int, marks: dict[str, int], capture: dict, *, static: bool = False, screens: list[int] | None = None,
           walking: list[int] | None = None, menu: list[int] | None = None, cursor: list[int] | None = None, calm: bool = True,
           frames: list[list[float]] | None = None, observer: bool = False) -> Verdict:
    """`walking`, `menu` and `cursor` are the trail ticks `motion_metrics.figures` takes; `frames` is the bridge frame trail."""
    metrics: dict = motion_metrics.measure(clip, walking=walking or (), menu=menu or (), cursor=cursor or (), rendered=frames)
    reasons: list[str] = judge(metrics, ticks, marks, capture, static=static, screens=screens, calm=calm, observer=observer)
    green: list[tuple[float, float]] = clip_check.corrupt_frames(FFMPEG, clip)
    if green:
        reasons.append(clip_check.message(clip.name, green))
    return Verdict(not reasons, reasons, metrics)
