"""Uploads ready finals to R2 continuously, several transfers at once, beside the recording lanes.

    python3.14 bukkit/src/test/demo/footage_upload.py [--transfers 4] [--every 60]

Each pass splits the ready rows over the transfers; `finals.upload` copies, checks size and hash, fetches one key over the
public URL and only then marks rows uploaded. Local finals are pruned only while the disk budget is exceeded. A `stop`
file beside the ledger ends the loop after the current pass.
"""
import argparse
import sys
import time
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import finals
import footage_worker
import ledger

STOP: Path = ledger.DEFAULT_LEDGER.parent / 'upload-stop'


def one_pass(book: ledger.Ledger, transfers: int) -> tuple[int, list[str]]:
    ready: list[dict] = sorted((row for row in book.rows().values() if row.get('status') == 'ready' and row.get('finals')), key=lambda row: row['id'])
    if not ready:
        return 0, []
    chunks: list[list[dict]] = [ready[index::transfers] for index in range(transfers)]
    with ThreadPoolExecutor(max_workers=transfers) as pool:
        reports: list[finals.UploadReport] = list(pool.map(lambda chunk: finals.upload(chunk, dry_run=False, store_ledger=book), chunks))
    return sum(len(report.uploaded) for report in reports), [report.blocked for report in reports if report.blocked]


def main() -> int:
    parser: argparse.ArgumentParser = argparse.ArgumentParser(description='Upload ready finals to R2 continuously.')
    parser.add_argument('--transfers', type=int, default=4)
    parser.add_argument('--every', type=float, default=60.0)
    parser.add_argument('--once', action='store_true')
    args: argparse.Namespace = parser.parse_args()
    book: ledger.Ledger = ledger.Ledger(ledger.DEFAULT_LEDGER)
    if not finals.has_remote():
        print('[UPLOAD] blocked: no r2 remote', flush=True)
        return 2
    while not STOP.exists():
        uploaded, blocked = one_pass(book, args.transfers)
        print('[UPLOAD] ' + str(uploaded) + ' finals uploaded and verified' + ''.join('; ' + reason for reason in blocked), flush=True)
        if not footage_worker.under_budget():
            removed: list[Path] = finals.prune_uploaded([row for row in book.rows().values() if row.get('status') == 'uploaded' and row.get('upload_verified')])
            print('[PRUNE] ' + str(len(removed)) + ' local finals removed after verified upload', flush=True)
        if args.once:
            break
        time.sleep(args.every)
    return 0


if __name__ == '__main__':
    sys.exit(main())
