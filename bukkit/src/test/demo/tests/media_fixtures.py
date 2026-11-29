import subprocess
from pathlib import Path

FFMPEG: Path = Path('/opt/homebrew/bin/ffmpeg')
BASE: str = 'nullsrc=size=320x180:rate=30'
MOTION: str = BASE + ",geq=r='128+100*sin(X/20+T*3)':g='60':b='128+100*cos(Y/20+T*3)'"
BLACK: str = BASE + ",geq=r='0':g='0':b='0'"
STILL: str = BASE + ",geq=r='90':g='80':b='200'"


def make_clip(target: Path, graph: str, seconds: float) -> Path:
    result: subprocess.CompletedProcess = subprocess.run(
        [str(FFMPEG), '-y', '-v', 'error', '-f', 'lavfi', '-i', graph, '-t', str(seconds), '-c:v', 'libx264', '-pix_fmt', 'yuv420p', str(target)],
        capture_output=True, text=True, check=False)
    if result.returncode != 0:
        raise RuntimeError(result.stderr)
    return target


def motion_clip(target: Path, seconds: float = 3.0) -> Path:
    return make_clip(target, MOTION, seconds)


def black_clip(target: Path, seconds: float = 3.0) -> Path:
    return make_clip(target, BLACK, seconds)


def frozen_clip(target: Path, seconds: float = 3.0) -> Path:
    return make_clip(target, STILL, seconds)
