import hashlib
import subprocess
from pathlib import Path

import encode
import media_verify

DEMO_FOLDER: Path = Path(__file__).resolve().parent
LABEL_PROGRAM: Path = DEMO_FOLDER / 'LabelPng.java'
MARKER_SECONDS: float = 2.0
HALF_WIDTH: int = 960
HALF_HEIGHT: int = 540
LABEL_INSET: int = 16
FPS: int = 30
CRF_STEP: int = 3
CRF_LIMIT: int = 63


def label_png(text: str, cache: Path) -> Path:
    cache.mkdir(parents=True, exist_ok=True)
    target: Path = cache / (hashlib.sha256(text.encode()).hexdigest()[:16] + '.png')
    if target.is_file():
        return target
    partial: Path = target.with_suffix('.part.png')
    result: subprocess.CompletedProcess = subprocess.run(['java', str(LABEL_PROGRAM), text, str(partial)], capture_output=True, text=True, check=False)
    if result.returncode != 0 or not partial.is_file():
        raise RuntimeError('label render failed for ' + repr(text) + ': ' + result.stderr[-500:])
    partial.replace(target)
    return target


def aligned_length(duration: float, marker: float) -> float:
    return duration - marker + MARKER_SECONDS


def half_chain(source: str, target: str, marker: float, length: float, total: float) -> str:
    steps: list[str] = ['fps=' + str(FPS)]
    if marker >= MARKER_SECONDS:
        steps += ['trim=start=' + format(marker - MARKER_SECONDS, '.6f'), 'setpts=PTS-STARTPTS']
    else:
        steps.append('tpad=start_mode=clone:start_duration=' + format(MARKER_SECONDS - marker, '.6f'))
    if total > length:
        steps.append('tpad=stop_mode=clone:stop_duration=' + format(total - length, '.6f'))
    steps += ['scale=' + str(HALF_WIDTH) + ':' + str(HALF_HEIGHT) + ':flags=lanczos', 'setsar=1']
    return '[' + source + ']' + ','.join(steps) + '[' + target + ']'


def pair_command(left: Path, right: Path, left_marker: float, right_marker: float, left_label: Path, right_label: Path, total: float,
                 lengths: tuple[float, float], target: Path, crf: int) -> list[str]:
    graph: str = ';'.join([
        half_chain('0:v', 'a', left_marker, lengths[0], total),
        half_chain('1:v', 'b', right_marker, lengths[1], total),
        '[a][b]hstack=inputs=2[row]',
        '[row][2:v]overlay=' + str(LABEL_INSET) + ':' + str(LABEL_INSET) + '[one]',
        '[one][3:v]overlay=' + str(HALF_WIDTH + LABEL_INSET) + ':' + str(LABEL_INSET) + ',format=yuv420p[out]',
    ])
    return [str(media_verify.FFMPEG), '-y', '-i', str(left), '-i', str(right), '-i', str(left_label), '-i', str(right_label),
            '-filter_complex', graph, '-map', '[out]', '-t', format(total, '.6f'), '-r', str(FPS),
            '-c:v', 'libvpx-vp9', '-crf', str(crf), '-b:v', '0', '-row-mt', '1', '-deadline', 'good', '-cpu-used', '2', '-an', str(target)]


def compose_pair(left: Path, right: Path, left_marker: float, right_marker: float, labels: tuple[str, str], target: Path, *, crf: int = 32,
                 label_cache: Path | None = None) -> Path:
    cache: Path = label_cache if label_cache is not None else target.parent / '.labels'
    left_label: Path = label_png(labels[0], cache)
    right_label: Path = label_png(labels[1], cache)
    lengths: tuple[float, float] = (aligned_length(media_verify.probe(left)[0], left_marker), aligned_length(media_verify.probe(right)[0], right_marker))
    total: float = max(lengths)
    target.parent.mkdir(parents=True, exist_ok=True)
    for attempt in range(crf, CRF_LIMIT + 1, CRF_STEP):
        encode.run(pair_command(left, right, left_marker, right_marker, left_label, right_label, total, lengths, target, attempt))
        if target.stat().st_size <= encode.MAX_CLIP_BYTES:
            return target
    raise RuntimeError(target.name + ' did not fit ' + str(encode.MAX_CLIP_BYTES) + ' bytes')
