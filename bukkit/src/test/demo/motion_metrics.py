"""Motion measured from one clip (CONTRACT.md section 6).

Three readings come from ffmpeg. A 160x90 grayscale decode feeds the luma samples, the one-frame snap scan and the screen
change test. Column and row brightness profiles of the middle of the frame give the view's own velocity per frame: the
shift that best lines up each profile with the one before it, in 1080p pixels (`PX_PER_DEG` of them per degree of turn).
A 960x540 frame difference marks frames where no pixel changed (`pixel_still`): a menu pointer that holds, or a capture
that repeated a frame.

`figures` turns those series into the clip motion figures the gate judges; it takes ticks from the pose trail for the
frames where the player walks, a screen is open or the pointer moves.
"""
import json
import math
import statistics
import struct
import subprocess
import tempfile
from dataclasses import dataclass
from pathlib import Path

FFMPEG: Path = Path('/opt/homebrew/bin/ffmpeg')
FFPROBE: Path = Path('/opt/homebrew/bin/ffprobe')
# The media engine decodes the same frames as libavcodec for a fifth of the CPU time; ffmpeg falls back to software
# decoding when it cannot.
HWACCEL: tuple[str, ...] = ('-hwaccel', 'videotoolbox')
WIDTH: int = 160
HEIGHT: int = 90
PIXELS: int = WIDTH * HEIGHT
TICK_RATE: int = 20

SNAP_FLOOR: float = 10.0
SNAP_RATIO: float = 5.0
SNAP_BUSY: float = 3.0
SNAP_RISE: float = 0.5
SNAP_FALLBACK: float = 0.25
SNAP_FALLBACK_S: float = 0.1
SNAP_CONTEXT_S: float = 0.5

GRID: int = 4
SCREEN_SHIFT: float = 6.0
SCREEN_CELL_SHIFT: float = 2.0
SCREEN_CELLS: float = 0.85
SCREEN_PERSIST_S: float = 0.5
LUMA_SAMPLES: int = 8

# The view estimate reads the middle of the frame, clear of the hotbar, the hand and the edges: x 15 to 75 percent and
# y 8 to 70 percent, averaged into 288 columns and 168 rows (about 4 px of a 1080p frame each).
CROP: str = 'crop=iw*0.6:ih*0.62:iw*0.15:ih*0.08'
COLUMNS: int = 288
ROWS: int = 168
COLUMN_PX: float = 1920 * 0.6 / COLUMNS
ROW_PX: float = 1080 * 0.62 / ROWS
SEARCH_COLUMNS: int = 32
SEARCH_ROWS: int = 24
# Estimator pixels per degree of yaw at the recording FOV, fitted against the pose trail of the pilot clips.
PX_PER_DEG: float = 15.3
PIXEL_SIZE: str = '960:540'
# A frame counts as pixel-still when no pixel of the 960x540 picture changed by more than this many levels.
PIXEL_STEP: int = 40

# A turn starts above 2 px a frame and lasts while the view keeps above 1 px; smaller ones are drift or noise.
TURN_START_PX: float = 2.0
TURN_KEEP_PX: float = 1.0
TURN_MIN_DEG: float = 3.0
# Velocity changes count for the tick-lock share where the view moves faster than 3 px a frame and the change is larger
# than 8 percent of the speed or 0.7 px, the size of the estimator's noise.
LOCK_SPEED_PX: float = 3.0
LOCK_CHANGE: float = 0.08
LOCK_CHANGE_PX: float = 0.7
# The view is still at a frame when it moved less than 2 px (about one mouse count) over the 9 frames around it.
STILL_WINDOW: int = 9
STILL_PX: float = 2.0
# The view's own motion over a quarter second under 0.26 deg (one or two mouse counts) is quiet: a hand at rest makes
# micro-corrections of 0.3 deg and more after holds of 0.25 to 0.6 s (a turn's slow landing can add 0.3 s), so a quiet
# run past 0.9 s is a dead view, however many single counts it steps by.
QUIET_WINDOW: int = 15
QUIET_PX: float = 4.0
QUIET_LIMIT_S: float = 0.9
CONSTANT_SPEED_PX: float = 1.5
CONSTANT_CHANGE: float = 0.08
CONSTANT_CHANGE_PX: float = 0.5
HITCH_SPEED_PX: float = 2.0
# A frame-trail view or pointer change this large draws new pixels, so a still frame there is a capture repeat.
MOVED_DEG: float = 0.1
MOVED_CURSOR: float = 2.0
SPIKE_WINDOW: int = 5
SPIKE_PX: float = 15.0
# Frames next to a screen opening or closing carry the jump of the picture, not a turn.
SCREEN_PAD_FRAMES: int = 3
# From the frame trail: a view this far (deg, about one 1080p pixel) from the first frame shows as moved; the closing
# window (frames, 0.3 s at 60 fps).
SHOWN_DEG: float = 0.065
CLOSING_FRAMES: int = 18


@dataclass(frozen=True)
class Turn:
    start: int
    frames: int
    amplitude: float
    peak: float


def probe_fps(clip: Path) -> float:
    result: subprocess.CompletedProcess = subprocess.run(
        [str(FFPROBE), '-v', 'error', '-select_streams', 'v:0', '-show_entries', 'stream=avg_frame_rate', '-of', 'json', str(clip)],
        capture_output=True, text=True, check=False)
    if result.returncode != 0:
        raise RuntimeError('ffprobe failed for ' + clip.name + ': ' + result.stderr[-500:])
    numerator, _, denominator = json.loads(result.stdout)['streams'][0]['avg_frame_rate'].partition('/')
    return float(numerator) / float(denominator) if float(denominator or 0) else 0.0


def ffmpeg_raw(clip: Path, graph: str) -> bytes:
    result: subprocess.CompletedProcess = subprocess.run(
        [str(FFMPEG), '-v', 'error', *HWACCEL, '-i', str(clip), '-vf', graph, '-fps_mode', 'passthrough', '-f', 'rawvideo', '-'],
        capture_output=True, check=False)
    if result.returncode != 0:
        raise RuntimeError('ffmpeg could not decode ' + clip.name + ': ' + result.stderr.decode(errors='replace')[-500:])
    return result.stdout


LUMA_FILTER: str = f'scale={WIDTH}:{HEIGHT}:flags=area,format=gray'
STILL_FILTER: str = (f'scale={PIXEL_SIZE},format=gray,tblend=all_mode=difference,signalstats,'
                     'metadata=print:key=lavfi.signalstats.YMAX:file=-')


def profile_filter(columns: int, rows: int) -> str:
    return f'{CROP},scale={columns}:{rows}:flags=area,format=grayf32le'


def readings(clip: Path) -> tuple[list[bytes], list[tuple[float, float]], list[bool]]:
    """Run the four motion filters off the same decoded frame stream. Only the small reductions go to disk."""
    with tempfile.TemporaryDirectory(prefix='adapt-motion-') as folder:
        files: list[Path] = [Path(folder) / name for name in ('luma', 'columns', 'rows')]
        filters: list[str] = [LUMA_FILTER, profile_filter(COLUMNS, 1), profile_filter(1, ROWS)]
        command: list[str] = [str(FFMPEG), '-nostdin', '-v', 'error', '-xerror', *HWACCEL, '-i', str(clip)]
        for path, graph in zip(files, filters):
            command.extend(['-map', '0:v:0', '-vf', graph, '-fps_mode', 'passthrough', '-f', 'rawvideo', str(path)])
        command.extend(['-map', '0:v:0', '-vf', STILL_FILTER, '-f', 'null', '-'])
        result: subprocess.CompletedProcess = subprocess.run(command, capture_output=True, text=True, check=False)
        if result.returncode:
            raise RuntimeError('ffmpeg could not measure ' + clip.name + ': ' + result.stderr[-500:])
        raw: bytes = files[0].read_bytes()
        columns: list[tuple[float, ...]] = unpack_profiles(files[1].read_bytes(), COLUMNS)
        rows: list[tuple[float, ...]] = unpack_profiles(files[2].read_bytes(), ROWS)
    frames: list[bytes] = [raw[i:i + PIXELS] for i in range(0, len(raw), PIXELS)]
    pixels: list[bool] = still_from_peaks(result.stdout)
    if len(raw) % PIXELS or not len(frames) == len(columns) == len(rows) == len(pixels):
        raise RuntimeError('Incomplete motion readings for ' + clip.name)
    return frames, profile_velocity(columns, rows), pixels


def decode(clip: Path) -> list[bytes]:
    raw: bytes = ffmpeg_raw(clip, LUMA_FILTER)
    return [raw[index * PIXELS:(index + 1) * PIXELS] for index in range(len(raw) // PIXELS)]


def profiles(clip: Path, columns: int, rows: int) -> list[tuple[float, ...]]:
    return unpack_profiles(ffmpeg_raw(clip, profile_filter(columns, rows)), columns * rows)


def unpack_profiles(raw: bytes, size: int) -> list[tuple[float, ...]]:
    values: tuple[float, ...] = struct.unpack('<' + str(len(raw) // 4) + 'f', raw[:len(raw) // 4 * 4])
    return [values[index * size:(index + 1) * size] for index in range(len(values) // size)]


def profile_shift(before: tuple[float, ...] | list[float], after: tuple[float, ...] | list[float], search: int) -> float:
    """The shift s, in profile samples, for which after[i] best matches before[i - s]: positive when the picture moved
    toward higher indices. Mean-removed absolute difference over the overlap, refined to a fraction by a parabola."""
    count: int = len(before)
    first_mean: float = sum(before) / count
    second_mean: float = sum(after) / count
    first: list[float] = [value - first_mean for value in before]
    second: list[float] = [value - second_mean for value in after]
    costs: list[float] = []
    for shift in range(-search, search + 1):
        low: int = max(0, shift)
        high: int = min(count, count + shift)
        costs.append(sum(abs(second[index] - first[index - shift]) for index in range(low, high)) / (high - low))
    best: int = min(range(len(costs)), key=costs.__getitem__)
    fraction: float = 0.0
    if 0 < best < len(costs) - 1:
        curve: float = costs[best - 1] - 2 * costs[best] + costs[best + 1]
        fraction = 0.5 * (costs[best - 1] - costs[best + 1]) / curve if curve > 0 else 0.0
    return best - search + fraction


def view_velocity(clip: Path) -> list[tuple[float, float]]:
    """Per-frame view velocity (x, y) in 1080p pixels; frame 0 is (0, 0). A yaw turn to the right moves the picture left."""
    columns: list[tuple[float, ...]] = profiles(clip, COLUMNS, 1)
    rows: list[tuple[float, ...]] = profiles(clip, 1, ROWS)
    return profile_velocity(columns, rows)


def profile_velocity(columns: list[tuple[float, ...]], rows: list[tuple[float, ...]]) -> list[tuple[float, float]]:
    velocity: list[tuple[float, float]] = [(0.0, 0.0)]
    for index in range(1, min(len(columns), len(rows))):
        velocity.append((profile_shift(columns[index - 1], columns[index], SEARCH_COLUMNS) * COLUMN_PX,
                         profile_shift(rows[index - 1], rows[index], SEARCH_ROWS) * ROW_PX))
    return velocity


def pixel_still(clip: Path) -> list[bool]:
    """True at frame i when no pixel of the 960x540 picture changed by more than PIXEL_STEP since frame i - 1."""
    graph: str = STILL_FILTER
    result: subprocess.CompletedProcess = subprocess.run([str(FFMPEG), '-v', 'error', *HWACCEL, '-i', str(clip), '-vf', graph, '-f', 'null', '-'],
                                                         capture_output=True, text=True, check=False)
    if result.returncode != 0:
        raise RuntimeError('ffmpeg could not difference ' + clip.name + ': ' + result.stderr[-500:])
    return still_from_peaks(result.stdout)


def still_from_peaks(output: str) -> list[bool]:
    peaks: list[int] = [int(float(line.split('=', 1)[1])) for line in output.splitlines() if line.startswith('lavfi.signalstats.YMAX=')]
    # tblend emits one row per frame pair, the first comparing frames 0 and 1.
    return [False] + [peak <= PIXEL_STEP for peak in peaks]


def difference(first: bytes, second: bytes) -> float:
    return sum(abs(a - b) for a, b in zip(first, second)) / PIXELS


def cells(frame: bytes) -> list[float]:
    """Mean luma of each cell of a GRID x GRID split of the frame."""
    width: int = WIDTH // GRID
    height: int = HEIGHT // GRID
    means: list[float] = []
    for row in range(GRID):
        for column in range(GRID):
            total: int = 0
            for y in range(row * height, (row + 1) * height):
                start: int = y * WIDTH + column * width
                total += sum(frame[start:start + width])
            means.append(total / (width * height))
    return means


def frames_for(seconds: float, fps: float) -> int:
    return max(1, round(seconds * fps))


def local_median(values: list[float], index: int, half: int) -> float:
    window: list[float] = values[max(0, index - half):index] + values[index + 1:index + 1 + half]
    return statistics.median(window) if window else 0.0


def is_screen_change(grids: list[list[float]], frame: int, persist: int) -> bool:
    """True when every part of the picture moves the same way in brightness at `frame` and stays there."""
    before: list[float] = grids[frame - 1]
    after: list[list[float]] = grids[frame:frame + persist]
    if len(after) < persist:
        return False
    for grid in after:
        shifts: list[float] = [now - then for now, then in zip(grid, before)]
        mean: float = statistics.fmean(shifts)
        if abs(mean) < SCREEN_SHIFT:
            return False
        agreeing: int = sum(1 for shift in shifts if shift * mean > 0 and abs(shift) >= SCREEN_CELL_SHIFT)
        if agreeing < SCREEN_CELLS * len(shifts):
            return False
    return True


def snap_candidates(step: list[float], span: list[float], fps: float) -> list[int]:
    """Frame indices where the picture jumps in one frame out of a calm scene and settles again within 0.1 s."""
    context: int = frames_for(SNAP_CONTEXT_S, fps)
    fallback: int = frames_for(SNAP_FALLBACK_S, fps)
    found: list[int] = []
    for index, value in enumerate(step):
        if value < SNAP_FLOOR:
            continue
        median: float = local_median(step, index, context)
        busy: float = local_median(span, min(index, len(span) - 1), context) if span else 0.0
        if busy > SNAP_BUSY or value < SNAP_RATIO * max(median, 1.0):
            continue
        if index > 0 and step[index - 1] > SNAP_RISE * value:
            continue
        back: list[float] = step[index + 1:index + 1 + fallback]
        if back and min(back) <= max(2.5 * max(median, 1.0), SNAP_FALLBACK * value):
            found.append(index + 1)
    return found


def longest_run(flags: list[bool]) -> tuple[int, int]:
    """Length and start of the longest run of True."""
    longest: int = 0
    start: int = 0
    run: int = 0
    for index, flag in enumerate(flags):
        run = run + 1 if flag else 0
        if run > longest:
            longest, start = run, index - run + 1
    return longest, start


def speeds(velocity: list[tuple[float, float]]) -> list[float]:
    return [math.hypot(x, y) for x, y in velocity]


def despike(velocity: list[tuple[float, float]]) -> list[tuple[float, float]]:
    """Replaces frames whose velocity leaves the median of the five around it by more than SPIKE_PX and that median's
    own size: no hand gets to 100 px a frame and back between two frames, but block cracks and particles fool the
    profile match that way."""
    cleaned: list[tuple[float, float]] = list(velocity)
    half: int = SPIKE_WINDOW // 2
    for index in range(1, len(velocity)):
        window: list[tuple[float, float]] = velocity[max(1, index - half):index + half + 1]
        middle: tuple[float, float] = (statistics.median(value[0] for value in window), statistics.median(value[1] for value in window))
        if math.hypot(velocity[index][0] - middle[0], velocity[index][1] - middle[1]) > max(SPIKE_PX, math.hypot(*middle)):
            cleaned[index] = middle
    return cleaned


def tick_frames(ticks: list[int] | tuple[int, ...] | set[int], per_tick: int, count: int, pad: int = 0) -> set[int]:
    """Frames that show the motion of the given trail ticks: tick t is the change from row t - 1 to row t, which frames
    per_tick * (t - 1) + 1 to per_tick * t show."""
    frames: set[int] = set()
    for tick in ticks:
        for frame in range(per_tick * (int(tick) - 1) + 1 - pad * per_tick, per_tick * int(tick) + 1 + pad * per_tick):
            if 0 <= frame < count:
                frames.add(frame)
    return frames


def segment_turns(velocity: list[tuple[float, float]], skip: set[int]) -> list[Turn]:
    """Turns of at least TURN_MIN_DEG. A segment that touches a skipped frame (a screen) or either end of the clip, which
    cuts it short, is left out."""
    speed: list[float] = speeds(velocity)
    turns: list[Turn] = []
    index: int = 1
    while index < len(speed):
        if speed[index] <= TURN_START_PX:
            index += 1
            continue
        end: int = index
        while end + 1 < len(speed) and speed[end + 1] > TURN_KEEP_PX:
            end += 1
        frames: range = range(index, end + 1)
        if index > 1 and end < len(speed) - 1 and not any(frame in skip for frame in frames):
            amplitude: float = math.hypot(sum(velocity[frame][0] for frame in frames), sum(velocity[frame][1] for frame in frames)) / PX_PER_DEG
            if amplitude >= TURN_MIN_DEG:
                turns.append(Turn(index, len(frames), round(amplitude, 2), round(max(speed[frame] for frame in frames) / PX_PER_DEG, 3)))
        index = end + 1
    return turns


def tick_lock(velocity: list[tuple[float, float]], skip: set[int], per_tick: int) -> tuple[int, float]:
    """Velocity changes while the view moves, and the share of them that land on the first frame of a tick."""
    speed: list[float] = speeds(velocity)
    events: int = 0
    locked: int = 0
    for index in range(2, len(velocity)):
        if index in skip or index - 1 in skip:
            continue
        moving: float = max(speed[index], speed[index - 1])
        if moving <= LOCK_SPEED_PX:
            continue
        change: float = math.hypot(velocity[index][0] - velocity[index - 1][0], velocity[index][1] - velocity[index - 1][1])
        if change > max(LOCK_CHANGE * moving, LOCK_CHANGE_PX):
            events += 1
            locked += index % per_tick == 1 % per_tick
    return events, (locked / events if events else 0.0)


def fitts_bits(amplitude: float) -> float:
    """Index of difficulty of a turn of `amplitude` degrees at the contract's nominal 2 degree target."""
    return math.log2(1.0 + amplitude / 2.0)


def fitts_slope(turns: list[Turn], fps: float) -> tuple[float | None, float]:
    """Least-squares slope of turn duration (ms) on its Fitts index (bits), and the spread of the indices."""
    if len(turns) < 2:
        return None, 0.0
    bits: list[float] = [fitts_bits(turn.amplitude) for turn in turns]
    times: list[float] = [1000.0 * turn.frames / fps for turn in turns]
    mean_bits: float = statistics.fmean(bits)
    mean_time: float = statistics.fmean(times)
    spread: float = sum((value - mean_bits) ** 2 for value in bits)
    if spread == 0:
        return None, 0.0
    slope: float = sum((value - mean_bits) * (time - mean_time) for value, time in zip(bits, times)) / spread
    return round(slope, 1), round(max(bits) - min(bits), 2)


def still_flags(velocity: list[tuple[float, float]], pixels: list[bool], menu: set[int]) -> list[bool]:
    """A world frame is still when the view moved under STILL_PX over the frames around it; a menu frame when no pixel
    changed."""
    x: list[float] = [0.0]
    y: list[float] = [0.0]
    for vx, vy in velocity[1:]:
        x.append(x[-1] + vx)
        y.append(y[-1] + vy)
    half: int = STILL_WINDOW // 2
    count: int = len(velocity)
    flags: list[bool] = []
    for index in range(count):
        if index in menu:
            flags.append(index < len(pixels) and pixels[index])
            continue
        low: int = max(0, index - half)
        high: int = min(count - 1, index + half)
        flags.append(math.hypot(x[high] - x[low], y[high] - y[low]) < STILL_PX)
    return flags


def quiet_flags(velocity: list[tuple[float, float]], menu: set[int]) -> list[bool]:
    """Per frame, whether the view moved under QUIET_PX over the QUIET_WINDOW frames around it; menu frames are not
    judged (the pointer rule covers them)."""
    x: list[float] = [0.0]
    y: list[float] = [0.0]
    for vx, vy in velocity[1:]:
        x.append(x[-1] + vx)
        y.append(y[-1] + vy)
    half: int = QUIET_WINDOW // 2
    count: int = len(velocity)
    flags: list[bool] = []
    for index in range(count):
        low: int = max(0, index - half)
        high: int = min(count - 1, index + half)
        flags.append(index not in menu and math.hypot(x[high] - x[low], y[high] - y[low]) < QUIET_PX)
    return flags


def constant_runs(velocity: list[tuple[float, float]], skip: set[int], least: int) -> list[tuple[int, int, float]]:
    """Runs of at least `least` frames moving faster than CONSTANT_SPEED_PX at the run's first velocity, within
    CONSTANT_CHANGE of its speed or CONSTANT_CHANGE_PX: (start frame, frames, speed in deg per frame)."""
    speed: list[float] = speeds(velocity)
    runs: list[tuple[int, int, float]] = []
    index: int = 1
    while index < len(velocity):
        if speed[index] <= CONSTANT_SPEED_PX or index in skip:
            index += 1
            continue
        tolerance: float = max(CONSTANT_CHANGE * speed[index], CONSTANT_CHANGE_PX)
        end: int = index
        while end + 1 < len(velocity) and end + 1 not in skip and \
                math.hypot(velocity[end + 1][0] - velocity[index][0], velocity[end + 1][1] - velocity[index][1]) <= tolerance:
            end += 1
        if end - index + 1 >= least:
            runs.append((index, end - index + 1, round(speed[index] / PX_PER_DEG, 3)))
            index = end + 1
        else:
            index += 1
    return runs


def hitches(velocity: list[tuple[float, float]], pixels: list[bool], menu: set[int], moved: list[bool] | None = None) -> list[int]:
    """Frames that repeat the frame before although the view moved: the capture showed no new render. With the bridge's
    per-frame trail (`moved`) a still frame is a hitch exactly where the view or pointer moved; without it, where the
    picture moves on both sides."""
    if moved is not None:
        return [index for index in range(1, min(len(pixels), len(moved))) if pixels[index] and moved[index] and index not in menu]
    speed: list[float] = speeds(velocity)
    found: list[int] = []
    for index in range(1, min(len(pixels), len(velocity))):
        if not pixels[index] or index in menu:
            continue
        if index + 1 < len(speed) and min(speed[index - 1], speed[index + 1]) > HITCH_SPEED_PX:
            found.append(index)
    return found


def placed_rows(rows: list[list[float]], count: int, per_tick: int) -> dict[int, list[float]]:
    """Bridge frame-trail rows ([tick from capture 0, partial, yaw, pitch, cursorX, cursorY]) by captured frame index."""
    placed: dict[int, list[float]] = {}
    for row in rows:
        index: int = per_tick * int(row[0]) + round(float(row[1]) * per_tick)
        if 0 <= index < count:
            placed[index] = row
    return placed


def frame_moves(rows: list[list[float]], count: int, per_tick: int) -> list[bool]:
    """Per captured frame, whether the frame trail shows the view or pointer changed since the frame before. A frame
    without a row on both sides is not judged."""
    placed: dict[int, list[float]] = placed_rows(rows, count, per_tick)
    moved: list[bool] = [False] * count
    for index in range(1, count):
        now: list[float] | None = placed.get(index)
        last: list[float] | None = placed.get(index - 1)
        if now is None or last is None:
            continue
        turned: bool = abs(wrap_deg(float(now[2]) - float(last[2]))) > MOVED_DEG or abs(float(now[3]) - float(last[3])) > MOVED_DEG
        pointed: bool = abs(float(now[4]) - float(last[4])) > MOVED_CURSOR or abs(float(now[5]) - float(last[5])) > MOVED_CURSOR
        moved[index] = turned or pointed
    return moved


def frame_velocity(rows: list[list[float]], count: int, per_tick: int) -> list[tuple[float, float]]:
    """The view's own per-frame motion from the frame trail, in the picture's px (yaw right, pitch down), so turns are
    measured from the view and not from blocks breaking or mobs crossing the picture. Zero where a row is missing."""
    placed: dict[int, list[float]] = placed_rows(rows, count, per_tick)
    velocity: list[tuple[float, float]] = [(0.0, 0.0)] * count
    for index in range(1, count):
        now: list[float] | None = placed.get(index)
        last: list[float] | None = placed.get(index - 1)
        if now is not None and last is not None:
            velocity[index] = (wrap_deg(float(now[2]) - float(last[2])) * PX_PER_DEG, (float(now[3]) - float(last[3])) * PX_PER_DEG)
    return velocity


def trail_figures(rows: list[list[float]], count: int, per_tick: int) -> dict:
    """From the bridge frame trail: how long the clip opens on a view that does not change (`opening_still_s`), the
    view's travel in its last CLOSING_FRAMES (`closing_travel_deg`), and the share of frames whose view is exactly the
    one before (`view_repeat_share`). None each without a trail."""
    placed: dict[int, list[float]] = placed_rows(rows, count, per_tick) if rows else {}
    if not placed:
        return {'opening_still_s': None, 'closing_travel_deg': None, 'view_repeat_share': None}
    fps: float = float(per_tick * TICK_RATE)
    steps: dict[int, float] = {}
    pointed: dict[int, bool] = {}
    for index in range(1, count):
        now: list[float] | None = placed.get(index)
        last: list[float] | None = placed.get(index - 1)
        if now is not None and last is not None:
            steps[index] = math.hypot(wrap_deg(float(now[2]) - float(last[2])), float(now[3]) - float(last[3]))
            pointed[index] = abs(float(now[4]) - float(last[4])) > MOVED_CURSOR or abs(float(now[5]) - float(last[5])) > MOVED_CURSOR
    first: list[float] = placed[min(placed)]
    opening: int = next((index for index in sorted(placed) if pointed.get(index) or math.hypot(
        wrap_deg(float(placed[index][2]) - float(first[2])), float(placed[index][3]) - float(first[3])) > SHOWN_DEG), count)
    closing: float = sum(step for index, step in steps.items() if index >= count - CLOSING_FRAMES)
    repeats: int = sum(1 for step in steps.values() if step == 0.0)
    return {'opening_still_s': round(opening / fps, 3), 'closing_travel_deg': round(closing, 3),
            'view_repeat_share': round(repeats / len(steps), 3) if steps else None}


def wrap_deg(angle: float) -> float:
    return (angle + 180.0) % 360.0 - 180.0


def figures(velocity: list[tuple[float, float]], pixels: list[bool], fps: float, *, walking: list[int] | tuple[int, ...] = (),
            menu: list[int] | tuple[int, ...] = (), cursor: list[int] | tuple[int, ...] = (), constant_least: int = 15,
            moved: list[bool] | None = None, view: list[tuple[float, float]] | None = None) -> dict:
    """The clip motion figures. `walking`, `menu` and `cursor` are trail ticks (from capture tick 0) where the player's
    body moved the camera more than the view turned (walking, jumping, falling: physics that moves per tick), a screen
    was open, and the drawn pointer moved. `moved` and `view` are `frame_moves` and `frame_velocity` of the bridge
    frame trail; with `view`, turns are segmented from the view itself."""
    velocity = despike(velocity)
    count: int = len(velocity)
    per_tick: int = max(1, round(fps / TICK_RATE))
    shown: set[int] = tick_frames(menu, per_tick, count)
    screen: set[int] = tick_frames(menu, per_tick, count, 1) | {frame for frame in range(count) if any(abs(frame - other) <= SCREEN_PAD_FRAMES for other in shown)}
    walked: set[int] = tick_frames(walking, per_tick, count, 1)
    events, share = tick_lock(velocity, screen | walked, per_tick)
    turns: list[Turn] = segment_turns(view if view is not None else velocity, screen)
    slope, spread = fitts_slope(turns, fps)
    still: list[bool] = still_flags(velocity, pixels, shown)
    longest, start = longest_run(still)
    quiet, quiet_at = longest_run(quiet_flags(view if view is not None else velocity, shown))
    pointer: set[int] = tick_frames(cursor, per_tick, count) & shown
    held: int = sum(1 for frame in pointer if frame < len(pixels) and pixels[frame])
    return {
        'lock_events': events,
        'lock_share': round(share, 3),
        'turns': [[round(turn.start / fps, 3), round(turn.frames / fps, 3), turn.amplitude, turn.peak] for turn in turns],
        'fitts_slope_ms': slope,
        'fitts_spread_bits': spread,
        'longest_still_s': round(longest / fps, 3),
        'longest_still_at_s': round(start / fps, 3),
        'longest_quiet_s': round(quiet / fps, 3),
        'longest_quiet_at_s': round(quiet_at / fps, 3),
        'constant_runs': [[round(begin / fps, 3), round(frames / fps, 3), speed] for begin, frames, speed in
                          constant_runs(velocity, screen, constant_least)],
        'hitches': hitches(velocity, pixels, screen, moved),
        'pointer_frames': len(pointer),
        'pointer_held_share': round(held / len(pointer), 3) if pointer else 0.0,
    }


def measure(path: Path, *, walking: list[int] | tuple[int, ...] = (), menu: list[int] | tuple[int, ...] = (),
            cursor: list[int] | tuple[int, ...] = (), rendered: list[list[float]] | None = None) -> dict:
    """Picture figures (frame rate, luma, snaps, screen changes) plus the motion `figures`; see there for the tick lists.
    `rendered` is the bridge frame trail, ticks counted from capture tick 0."""
    clip: Path = Path(path)
    fps: float = probe_fps(clip)
    if fps <= 0:
        raise RuntimeError(clip.name + ' has no frame rate')
    frames, velocity, pixels = readings(clip)
    count: int = len(frames)
    luma: list[float] = [sum(frame) / PIXELS for frame in frames]
    picks: list[int] = sorted({min(count - 1, int((index + 0.5) * count / LUMA_SAMPLES)) for index in range(LUMA_SAMPLES)}) if count else []
    result: dict = {'fps': round(fps, 3), 'frames': count, 'duration_s': round(count / fps, 3), 'luma': [round(luma[index], 2) for index in picks],
                    'snaps': [], 'screen_changes': []}
    tick: int = max(1, round(fps / TICK_RATE))
    if count > tick + 1:
        step: list[float] = [difference(frames[index], frames[index + 1]) for index in range(count - 1)]
        span: list[float] = step if tick == 1 else [difference(frames[index], frames[index + tick]) for index in range(count - tick)]
        grids: list[list[float]] = [cells(frame) for frame in frames]
        persist: int = frames_for(SCREEN_PERSIST_S, fps)
        for frame in snap_candidates(step, span, fps):
            (result['screen_changes'] if is_screen_change(grids, frame, persist) else result['snaps']).append(frame)
    moved: list[bool] | None = frame_moves(rendered, count, tick) if rendered else None
    view: list[tuple[float, float]] | None = frame_velocity(rendered, count, tick) if rendered else None
    result.update(figures(velocity, pixels, fps, walking=walking, menu=menu, cursor=cursor, moved=moved, view=view))
    result.update(trail_figures(rendered or [], count, tick))
    return result
