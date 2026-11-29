import tempfile
from pathlib import Path

import encode
import media_verify

FRAME_WIDTH: int = 640
COLUMNS: int = 3
ROWS: int = 2
EDGE_GUARD: float = 0.05


def sheet_times(duration: float, marker: float | None) -> list[float]:
    if marker is None:
        raw: list[float] = [duration * index / (COLUMNS * ROWS - 1) for index in range(COLUMNS * ROWS)]
    else:
        raw = [0.0, marker, marker + 1.0, duration / 2, duration - 1.0, duration]
    return [min(max(value, 0.0), max(duration - EDGE_GUARD, 0.0)) for value in raw]


def grab(clip: Path, seconds: float, target: Path, scale: str | None) -> None:
    command: list[str] = [str(media_verify.FFMPEG), '-y', '-v', 'error', '-ss', format(seconds, '.3f'), '-i', str(clip), '-frames:v', '1']
    if scale is not None:
        command += ['-vf', scale]
    command.append(str(target))
    encode.run(command)
    if not target.is_file():
        raise RuntimeError('no frame at ' + format(seconds, '.2f') + ' s in ' + clip.name)


def contact_sheet(clip: Path, marker: float | None, target: Path) -> Path:
    duration: float = media_verify.probe(clip)[0]
    target.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=target.parent) as scratch:
        folder: Path = Path(scratch)
        for index, seconds in enumerate(sheet_times(duration, marker)):
            grab(clip, seconds, folder / ('f' + str(index) + '.png'), 'scale=' + str(FRAME_WIDTH) + ':-2')
        encode.run([str(media_verify.FFMPEG), '-y', '-v', 'error', '-framerate', '1', '-i', str(folder / 'f%d.png'), '-vf',
                    'tile=' + str(COLUMNS) + 'x' + str(ROWS), '-frames:v', '1', str(target)])
    return target


def review_frames(clip: Path, count: int, folder: Path) -> list[Path]:
    duration: float = media_verify.probe(clip)[0]
    folder.mkdir(parents=True, exist_ok=True)
    frames: list[Path] = []
    for index in range(count):
        seconds: float = min((index + 0.5) * duration / count, max(duration - EDGE_GUARD, 0.0))
        frame: Path = folder / ('frame-' + format(index, '02d') + '.png')
        grab(clip, seconds, frame, None)
        frames.append(frame)
    return frames
