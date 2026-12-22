"""Final library mp4 and docs WebM from a 60 fps capture."""
from __future__ import annotations

import hashlib
import json
import os
import subprocess
from pathlib import Path

FFMPEG: str = 'ffmpeg'
FFPROBE: str = 'ffprobe'
FPS: int = 60
FINAL_CRF: int = 18
WEBM_LADDER: tuple[int, ...] = (27, 30, 33, 36, 39)
WEBM_LIMIT: int = 25_000_000


def digest(path: Path, algorithm: str = 'sha256') -> str:
    with path.open('rb') as reader:
        return hashlib.file_digest(reader, algorithm).hexdigest()


def final_command(source: Path, target: Path) -> list[str]:
    return [FFMPEG, '-nostdin', '-nostats', '-v', 'error', '-xerror', '-y', '-i', str(source),
            '-map', '0:v:0', '-map_metadata', '-1', '-map_chapters', '-1', '-an', '-sn', '-dn',
            '-c:v', 'libx264', '-crf', str(FINAL_CRF), '-preset', 'slow', '-pix_fmt', 'yuv420p',
            '-r', str(FPS), '-fps_mode', 'cfr', '-movflags', '+faststart', str(target)]


def remux_command(source: Path, target: Path) -> list[str]:
    """Keep the native H.264 packets and move the MP4 index before the picture data."""
    return [FFMPEG, '-nostdin', '-nostats', '-v', 'error', '-xerror', '-y', '-i', str(source),
            '-map', '0:v:0', '-map_metadata', '-1', '-map_chapters', '-1', '-an', '-sn', '-dn',
            '-c:v', 'copy', '-movflags', '+faststart', str(target)]


def webm_command(source: Path, target: Path, crf: int, fps: int) -> list[str]:
    return [FFMPEG, '-nostdin', '-nostats', '-v', 'error', '-xerror', '-y', '-i', str(source),
            '-map', '0:v:0', '-map_metadata', '-1', '-map_chapters', '-1', '-an', '-sn', '-dn',
            '-c:v', 'libvpx-vp9', '-b:v', '0', '-crf', str(crf), '-row-mt', '1', '-deadline', 'good', '-cpu-used', '4',
            '-pix_fmt', 'yuv420p', '-g', str(fps * 4), '-fps_mode', 'passthrough',
            '-fflags', '+bitexact', '-flags:v', '+bitexact', str(target)]


def probe(path: Path) -> dict:
    """Codec, size, frame rate, counted frames and duration of the first video stream."""
    raw: dict = json.loads(subprocess.check_output(
        [FFPROBE, '-v', 'error', '-count_frames', '-select_streams', 'v:0', '-show_entries',
         'stream=codec_name,r_frame_rate,width,height,nb_read_frames,pix_fmt:format=duration',
         '-print_format', 'json', str(path)]))
    stream: dict = raw['streams'][0]
    numerator, denominator = stream['r_frame_rate'].split('/')
    return {'codec': stream['codec_name'], 'width': int(stream['width']), 'height': int(stream['height']),
            'pix_fmt': stream['pix_fmt'], 'rate': stream['r_frame_rate'], 'fps': int(numerator) / int(denominator),
            'frames': int(stream['nb_read_frames']), 'duration': float(raw['format']['duration'])}


def faststart(path: Path) -> bool:
    """True when the moov atom precedes mdat, so the file plays before it has fully downloaded."""
    with path.open('rb') as reader:
        while header := reader.read(8):
            if len(header) < 8:
                return False
            size: int = int.from_bytes(header[:4], 'big')
            kind: bytes = header[4:]
            if kind in (b'moov', b'mdat'):
                return kind == b'moov'
            if size == 1:
                size = int.from_bytes(reader.read(8), 'big') - 8
            if size < 8:
                return False
            reader.seek(size - 8, 1)
    return False


def final(source: Path, target: Path) -> dict:
    """Encodes the library mp4 and checks it keeps every captured frame at 60 fps."""
    expected: dict = probe(source)
    target.parent.mkdir(parents=True, exist_ok=True)
    partial: Path = target.with_name(target.stem + '.partial.mp4')
    native: bool = (os.environ.get('ADAPT_DEMO_NATIVE_MP4') == '1' and expected['codec'] == 'h264'
                    and expected['rate'] == f'{FPS}/1' and expected['pix_fmt'] == 'yuv420p')
    subprocess.run((remux_command if native else final_command)(source, partial), check=True)
    result: dict = probe(partial)
    problems: list[str] = []
    if result['codec'] != 'h264' or result['rate'] != f'{FPS}/1':
        problems.append(f"{result['codec']} at {result['rate']}")
    if (result['width'], result['height'], result['pix_fmt']) != (expected['width'], expected['height'], 'yuv420p'):
        problems.append('dimensions or pixel format changed')
    if result['frames'] != expected['frames']:
        problems.append(f"{result['frames']} frames, capture has {expected['frames']}")
    if not faststart(partial):
        problems.append('moov atom after mdat')
    if problems:
        partial.unlink()
        raise ValueError(f'{source}: ' + ', '.join(problems))
    partial.replace(target)
    return dict(result, sha256=digest(target), bytes=target.stat().st_size)


def webm(source: Path, target: Path, limit: int = WEBM_LIMIT) -> dict:
    """VP9 for the docs at the lowest CRF of the ladder that fits under `limit` bytes. Returns the sidecar fields."""
    expected: dict = probe(source)
    target.parent.mkdir(parents=True, exist_ok=True)
    partial: Path = target.with_name(target.stem + '.partial.webm')
    fps: int = round(expected['fps'])
    for crf in WEBM_LADDER:
        subprocess.run(webm_command(source, partial, crf, fps), check=True)
        if 0 < partial.stat().st_size <= limit:
            break
    else:
        partial.unlink()
        raise ValueError(f'{source}: no CRF in {WEBM_LADDER} fits under {limit} bytes')
    result: dict = probe(partial)
    if result['codec'] != 'vp9' or result['rate'] != expected['rate'] or result['frames'] != expected['frames'] \
            or (result['width'], result['height']) != (expected['width'], expected['height']):
        partial.unlink()
        raise ValueError(f'{source}: WebM does not match the source: {result}')
    partial.replace(target)
    return {'source': digest(source), 'sha256': digest(target), 'md5': digest(target, 'md5'), 'size': target.stat().st_size,
            'crf': crf, 'frames': result['frames'], 'fps': result['fps']}
