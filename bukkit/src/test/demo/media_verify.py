import json
import subprocess
from dataclasses import dataclass, field
from pathlib import Path

import clip_check

FFMPEG: Path = Path('/opt/homebrew/bin/ffmpeg')
FFPROBE: Path = Path('/opt/homebrew/bin/ffprobe')
LUMA_SAMPLES: int = 8
LUMA_FLOOR: float = 6.0
MOTION_FPS: int = 4
MOTION_FLOOR: float = 0.05
MIDDLE_FRACTION: float = 0.8
GRAY_WIDTH: int = 160
GRAY_HEIGHT: int = 90
GRAY_BYTES: int = GRAY_WIDTH * GRAY_HEIGHT
DEFAULT_TOLERANCE: tuple[float, float] = (0.2, 3.5)


@dataclass(frozen=True)
class Verdict:
    ok: bool
    reasons: list[str] = field(default_factory=list)
    duration: float = 0.0
    fps: float = 0.0
    mean_luma: list[float] = field(default_factory=list)
    motion: float = 0.0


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


def gray_frames(clip: Path, rate: str) -> list[bytes]:
    result: subprocess.CompletedProcess = subprocess.run(
        [str(FFMPEG), '-v', 'error', '-i', str(clip), '-vf', 'fps=' + rate + ',scale=' + str(GRAY_WIDTH) + ':' + str(GRAY_HEIGHT) + ':flags=area,format=gray',
         '-f', 'rawvideo', '-pix_fmt', 'gray', '-'],
        capture_output=True, check=False)
    if result.returncode != 0:
        raise RuntimeError('ffmpeg could not decode ' + clip.name + ': ' + result.stderr.decode(errors='replace')[-500:])
    raw: bytes = result.stdout
    return [raw[index * GRAY_BYTES:(index + 1) * GRAY_BYTES] for index in range(len(raw) // GRAY_BYTES)]


def mean_luma(frame: bytes) -> float:
    return sum(frame) / len(frame)


def sampled_luma(clip: Path, duration: float) -> list[float]:
    frames: list[bytes] = gray_frames(clip, format(LUMA_SAMPLES / duration, '.6f'))
    if not frames:
        return []
    picks: list[int] = sorted({min(len(frames) - 1, int((index + 0.5) * len(frames) / LUMA_SAMPLES)) for index in range(LUMA_SAMPLES)})
    return [mean_luma(frames[index]) for index in picks]


def difference(first: bytes, second: bytes) -> float:
    return sum(abs(a - b) for a, b in zip(first, second)) / len(first)


def motion_score(clip: Path) -> float:
    frames: list[bytes] = gray_frames(clip, str(MOTION_FPS))
    margin: int = int(len(frames) * (1 - MIDDLE_FRACTION) / 2)
    window: list[bytes] = frames[margin:len(frames) - margin]
    if len(window) < 2:
        window = frames
    if len(window) < 2:
        return 0.0
    return sum(difference(a, b) for a, b in zip(window, window[1:])) / (len(window) - 1)


def verify(clip: Path, expected_seconds: float, *, tolerance: tuple[float, float] = DEFAULT_TOLERANCE, luma_floor: float = LUMA_FLOOR,
           motion_floor: float = MOTION_FLOOR, min_fps: float | None = None) -> Verdict:
    duration, fps = probe(clip)
    reasons: list[str] = []
    low: float = expected_seconds * tolerance[0]
    high: float = expected_seconds * tolerance[1]
    if not low <= duration <= high:
        reasons.append('duration ' + format(duration, '.2f') + ' s outside ' + format(low, '.2f') + ' to ' + format(high, '.2f') + ' s')
    luma: list[float] = sampled_luma(clip, duration)
    dark: list[float] = [value for value in luma if value < luma_floor]
    if not luma or len(dark) * 2 > len(luma):
        reasons.append('black: ' + str(len(dark)) + ' of ' + str(len(luma)) + ' sampled frames below mean luma ' + format(luma_floor, 'g'))
    motion: float = motion_score(clip)
    if motion < motion_floor:
        reasons.append('frozen: motion score ' + format(motion, '.2f') + ' below ' + format(motion_floor, 'g'))
    if min_fps is not None and fps < min_fps:
        reasons.append('frame rate ' + format(fps, '.1f') + ' below ' + format(min_fps, 'g'))
    green: list[tuple[float, float]] = clip_check.corrupt_frames(FFMPEG, clip)
    if green:
        reasons.append(clip_check.message(clip.name, green))
    return Verdict(not reasons, reasons, duration, fps, luma, motion)
