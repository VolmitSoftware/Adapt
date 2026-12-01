"""Final clips: stored locally under their bucket keys, then uploaded with rclone and checked over the public URL.

Uploads need two settings and have no defaults: ADAPT_DEMO_BUCKET, the rclone destination (`<remote>:<bucket>/`), and
ADAPT_DEMO_PUBLIC_BASE, the URL that serves that bucket (`https://<host>/`).
"""
import hashlib
import json
import os
import shutil
import subprocess
import urllib.error
import urllib.request
from dataclasses import dataclass, field
from pathlib import Path

import ledger

FINALS_ENV: str = 'ADAPT_DEMO_FINALS'
BUCKET_ENV: str = 'ADAPT_DEMO_BUCKET'
PUBLIC_ENV: str = 'ADAPT_DEMO_PUBLIC_BASE'
PREFIX: str = 'adapt-assets/'
UPLOAD_HEADERS: tuple[str, ...] = ('Content-Type: video/webm', 'Cache-Control: public, max-age=86400')
CHUNK: int = 1 << 20


@dataclass
class UploadReport:
    blocked: str | None = None
    commands: list[list[str]] = field(default_factory=list)
    uploaded: list[str] = field(default_factory=list)


def finals_root() -> Path:
    """ADAPT_DEMO_FINALS, else build/demo/finals in this checkout."""
    configured: str = os.environ.get(FINALS_ENV, '')
    return Path(configured).expanduser() if configured else Path(__file__).resolve().parents[4] / 'build' / 'demo' / 'finals'


def bucket() -> str:
    """The rclone destination of the finals, or an empty string when none is set."""
    configured: str = os.environ.get(BUCKET_ENV, '').strip()
    if not configured:
        return ''
    return configured if configured.endswith('/') else configured + '/'


def public_base() -> str:
    """The public URL of the bucket, or an empty string when none is set."""
    configured: str = os.environ.get(PUBLIC_ENV, '').strip()
    if not configured:
        return ''
    return configured if configured.endswith('/') else configured + '/'


def destination_problem() -> str | None:
    """Why an upload cannot run: a missing setting, rclone, or the remote the bucket names."""
    if not bucket() or not public_base():
        return 'blocked: set ' + BUCKET_ENV + ' and ' + PUBLIC_ENV
    if ':' not in bucket():
        return 'blocked: ' + BUCKET_ENV + ' must name an rclone remote, <remote>:<bucket>/'
    if not has_remote(bucket().split(':', 1)[0] + ':'):
        return 'blocked: rclone has no remote ' + bucket().split(':', 1)[0]
    return None


def digest(path: Path, algorithm: str) -> str:
    hasher = hashlib.new(algorithm)
    with path.open('rb') as handle:
        for chunk in iter(lambda: handle.read(CHUNK), b''):
            hasher.update(chunk)
    return hasher.hexdigest()


def store(clip: Path, r2_key: str) -> dict:
    destination: Path = finals_root() / r2_key
    sha256: str = digest(clip, 'sha256')
    if destination.exists():
        if digest(destination, 'sha256') != sha256:
            raise FileExistsError('a different file already holds ' + r2_key + '; keys are never replaced')
    else:
        destination.parent.mkdir(parents=True, exist_ok=True)
        partial: Path = destination.with_name(destination.name + '.part')
        shutil.copyfile(clip, partial)
        partial.replace(destination)
    return {'path': str(destination), 'r2_key': r2_key, 'sha256': sha256, 'bytes': destination.stat().st_size}


def du() -> int:
    root: Path = finals_root()
    if not root.is_dir():
        return 0
    return sum(path.stat().st_size for path in root.rglob('*') if path.is_file())


def has_remote(remote: str) -> bool:
    if shutil.which('rclone') is None:
        return False
    result: subprocess.CompletedProcess = subprocess.run(['rclone', 'listremotes'], capture_output=True, text=True, check=False)
    return remote in result.stdout.split()


def upload_command(local: Path, key: str) -> list[str]:
    """An `rclone copy` of one final into the folder of its key; `--immutable` refuses to replace an existing object
    that differs, so an old clip is never overwritten."""
    if not key.startswith(PREFIX) or local.name != key.rsplit('/', 1)[-1]:
        raise ValueError('refusing to upload ' + str(local) + ' to ' + key + ': finals go under ' + PREFIX + ' with their own name')
    if not bucket():
        raise ValueError('refusing to upload ' + str(local) + ': ' + BUCKET_ENV + ' is not set')
    command: list[str] = ['rclone', 'copy', str(local), bucket() + key.rsplit('/', 1)[0], '--immutable']
    for header in UPLOAD_HEADERS:
        command += ['--header-upload', header]
    return command


def public_url(key: str) -> str:
    return public_base() + key


def serves_video(key: str) -> bool:
    """Whether the public media host serves the key with a video content type."""
    request: urllib.request.Request = urllib.request.Request(public_url(key), headers={'Range': 'bytes=0-1023', 'User-Agent': 'adapt-demo-footage'})
    try:
        with urllib.request.urlopen(request, timeout=30) as response:
            return response.status in (200, 206) and str(response.headers.get('Content-Type', '')).startswith('video/')
    except (urllib.error.URLError, TimeoutError):
        return False


def verify_command(key: str) -> list[str]:
    return ['rclone', 'lsjson', '--hash', bucket() + key]


def remote_matches(key: str, local: Path) -> bool:
    result: subprocess.CompletedProcess = subprocess.run(verify_command(key), capture_output=True, text=True, check=False)
    if result.returncode != 0:
        return False
    entries: list[dict] = json.loads(result.stdout)
    if len(entries) != 1 or entries[0].get('Size') != local.stat().st_size:
        return False
    remote_md5: str | None = entries[0].get('Hashes', {}).get('md5')
    return remote_md5 is None or remote_md5 == digest(local, 'md5')


def row_finals(row: dict) -> list[tuple[Path, str]]:
    """The (local file, R2 key) of every final a ledger row holds."""
    return [(Path(final['path']), str(final['r2_key'])) for final in row.get('finals') or []]


def upload(rows: list[dict], *, dry_run: bool, store_ledger: ledger.Ledger | None = None) -> UploadReport:
    """Uploads every final of each ready row, checks size and hash remotely, fetches one uploaded key over the public
    URL, and only then marks the verified rows uploaded with their URLs."""
    report: UploadReport = UploadReport()
    problem: str | None = destination_problem()
    if problem is not None:
        report.blocked = problem
        return report
    verified_rows: list[dict] = []
    for row in rows:
        if row.get('status') != 'ready':
            continue
        verified: bool = bool(row_finals(row))
        for local, key in row_finals(row):
            report.commands += [upload_command(local, key), verify_command(key)]
            if dry_run:
                verified = False
                continue
            copied: subprocess.CompletedProcess = subprocess.run(upload_command(local, key), capture_output=True, text=True, check=False)
            if copied.returncode != 0 or not remote_matches(key, local):
                verified = False
                continue
            report.uploaded.append(key)
        if verified:
            verified_rows.append(row)
    if not report.uploaded:
        return report
    if not serves_video(report.uploaded[0]):
        report.blocked = 'blocked: ' + public_url(report.uploaded[0]) + ' does not serve a video'
        return report
    if store_ledger is not None:
        for row in verified_rows:
            store_ledger.update(row['id'], status='uploaded', upload_verified=True, urls=[public_url(key) for _, key in row_finals(row)])
    return report


def prune_uploaded(rows: list[dict]) -> list[Path]:
    unverified: list[str] = [row['id'] for row in rows if row.get('status') != 'uploaded' or not row.get('upload_verified')]
    if unverified:
        raise ValueError('refusing to delete finals without a verified upload: ' + ', '.join(unverified))
    removed: list[Path] = []
    for row in rows:
        for local, _ in row_finals(row):
            if local.is_file():
                local.unlink()
                removed.append(local)
    return removed
