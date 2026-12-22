import subprocess
from pathlib import Path

FFMPEG: Path = Path('/opt/homebrew/bin/ffmpeg')
SIZE: str = '160x90'
STRIPES: str = "128+60*sin((X+{offset})/7)+30*sin(Y/5)"
SPEED: int = 8
LOSSLESS: list[str] = ['-c:v', 'libx264', '-preset', 'ultrafast', '-qp', '0']


def encode(target: Path, graph: str, seconds: float, codec: list[str]) -> Path:
    result: subprocess.CompletedProcess = subprocess.run(
        [str(FFMPEG), '-y', '-v', 'error', '-f', 'lavfi', '-i', graph, '-t', str(seconds)] + codec + [str(target)],
        capture_output=True, text=True, check=False)
    if result.returncode != 0:
        raise RuntimeError(result.stderr)
    return target


def make_clip(target: Path, luma: str, seconds: float, fps: int) -> Path:
    graph: str = 'nullsrc=size=' + SIZE + ':rate=' + str(fps) + ",format=yuv420p,geq=lum='" + luma + "':cb=128:cr=128"
    return encode(target, graph, seconds, LOSSLESS + ['-pix_fmt', 'yuv420p'])


def pan(offset: str, scale: str = '1') -> str:
    return '(' + STRIPES.replace('{offset}', offset) + ')*' + scale


def smooth_pan(target: Path, seconds: float = 2.0, fps: int = 60) -> Path:
    return make_clip(target, pan('N*' + str(SPEED) + '/' + str(fps)), seconds, fps)


def jump_pan(target: Path, frame: int, seconds: float = 2.0, fps: int = 60) -> Path:
    """A smooth pan whose view jumps 20 px in one frame."""
    return make_clip(target, pan('N*' + str(SPEED) + '/' + str(fps) + '+20*gte(N,' + str(frame) + ')'), seconds, fps)


def screen_open_pan(target: Path, frame: int, seconds: float = 2.0, fps: int = 60) -> Path:
    """A smooth pan that is dimmed to half brightness from `frame` on, as a menu opening does."""
    return make_clip(target, pan('N*' + str(SPEED) + '/' + str(fps), '(1-0.5*gte(N,' + str(frame) + '))'), seconds, fps)


def still_tail_pan(target: Path, moving: float, seconds: float, fps: int = 60) -> Path:
    """Pans for `moving` seconds, then holds the last frame."""
    stop: str = str(int(moving * fps))
    return make_clip(target, pan('min(N,' + stop + ')*' + str(SPEED) + '/' + str(fps)), seconds, fps)


def still_lead_pan(target: Path, still: float, seconds: float, fps: int = 60) -> Path:
    start: str = str(int(still * fps))
    return make_clip(target, pan('max(N-' + start + ',0)*' + str(SPEED) + '/' + str(fps)), seconds, fps)


def duplicated_pan(target: Path, every: int = 5, seconds: float = 2.0, fps: int = 60) -> Path:
    """A pan where every `every`th frame repeats the one before it."""
    return make_clip(target, pan('(N-floor(N/' + str(every) + '))*' + str(SPEED) + '/' + str(fps)), seconds, fps)


def frozen(target: Path, seconds: float = 2.5, fps: int = 60) -> Path:
    return make_clip(target, pan('0'), seconds, fps)


def black(target: Path, seconds: float = 2.0, fps: int = 60) -> Path:
    return make_clip(target, '0', seconds, fps)


def motion_clip(target: Path, seconds: float = 3.0) -> Path:
    """A 320x180 30 fps colour clip for tests that need a normal-looking picture rather than a gate case."""
    graph: str = "nullsrc=size=320x180:rate=30,geq=r='128+100*sin(X/20+T*3)':g='60':b='128+100*cos(Y/20+T*3)'"
    return encode(target, graph, seconds, ['-c:v', 'libx264', '-pix_fmt', 'yuv420p'])


def green(target: Path, seconds: float = 2.0, fps: int = 60) -> Path:
    """A smooth pan with a saturated green block over a fifth of the frame."""
    graph: str = ('nullsrc=size=' + SIZE + ':rate=' + str(fps) + ",format=rgb24,geq=r='if(lt(X,32),0,128+60*sin((X+N)/7))'"
                  ":g='if(lt(X,32),255,128+60*sin((X+N)/7))':b='if(lt(X,32),0,128+60*sin((X+N)/7))'")
    return encode(target, graph, seconds, ['-c:v', 'libx264rgb', '-preset', 'ultrafast', '-qp', '0'])
