import fcntl
import json
import os
from collections.abc import Iterator
from contextlib import contextmanager
from datetime import datetime, timezone
from pathlib import Path

STATUSES: tuple[str, ...] = ('pending', 'recording', 'recorded', 'passed', 'failed', 'blocked', 'untested', 'unsupported', 'ready', 'uploaded', 'accepted', 'retired')
STATE_FIELDS: tuple[str, ...] = ('status', 'reason', 'attempts', 'build_commit', 'mc_client', 'mc_server', 'takes', 'finals', 'assertion_result', 'timings', 'updated')


def now() -> str:
    return datetime.now(timezone.utc).isoformat(timespec='seconds')


class Ledger:
    def __init__(self, path: Path) -> None:
        self.path: Path = path
        self.lock_path: Path = path.with_name(path.name + '.lock')

    @contextmanager
    def locked(self) -> Iterator[None]:
        self.path.parent.mkdir(parents=True, exist_ok=True)
        with self.lock_path.open('a') as handle:
            fcntl.flock(handle, fcntl.LOCK_EX)
            try:
                yield
            finally:
                fcntl.flock(handle, fcntl.LOCK_UN)

    def rows(self) -> dict[str, dict]:
        found: dict[str, dict] = {}
        if not self.path.is_file():
            return found
        for line in self.path.read_text().splitlines():
            if line.strip():
                row: dict = json.loads(line)
                found[row['id']] = row
        return found

    def get(self, id: str) -> dict | None:
        return self.rows().get(id)

    def append(self, rows: list[dict]) -> None:
        if not rows:
            return
        with self.path.open('a') as handle:
            handle.write(''.join(json.dumps(row, sort_keys=True) + '\n' for row in rows))
            handle.flush()
            os.fsync(handle.fileno())

    def update(self, id: str, **fields: object) -> dict:
        with self.locked():
            current: dict | None = self.rows().get(id)
            if current is None:
                raise KeyError('unknown ledger id ' + id)
            if 'status' in fields and fields['status'] not in STATUSES:
                raise ValueError('unknown status ' + str(fields['status']))
            merged: dict = {**current, **fields, 'updated': now()}
            self.append([merged])
            return merged

    def sync(self, generated: list[dict]) -> None:
        with self.locked():
            existing: dict[str, dict] = self.rows()
            changes: list[dict] = []
            for row in generated:
                previous: dict | None = existing.get(row['id'])
                if previous is None:
                    merged: dict = {'status': 'pending', **row, 'updated': now()}
                else:
                    merged = {**previous, **row, **{key: previous[key] for key in STATE_FIELDS if key in previous}}
                if previous != merged:
                    changes.append(merged)
            self.append(changes)

    def compact(self) -> None:
        with self.locked():
            rows: dict[str, dict] = self.rows()
            partial: Path = self.path.with_name(self.path.name + '.part')
            with partial.open('w') as handle:
                handle.write(''.join(json.dumps(row, sort_keys=True) + '\n' for row in rows.values()))
                handle.flush()
                os.fsync(handle.fileno())
            partial.replace(self.path)

    def summary(self) -> dict[str, dict[str, int]]:
        counts: dict[str, dict[str, int]] = {}
        for row in self.rows().values():
            population: dict[str, int] = counts.setdefault(row.get('population', 'unknown'), {})
            population[row['status']] = population.get(row['status'], 0) + 1
        return counts


LEDGER_ENV: str = 'ADAPT_DEMO_LEDGER'


def default_ledger() -> Path:
    """The ledger file: ADAPT_DEMO_LEDGER, else build/demo/ledger/manifest.jsonl in this checkout."""
    configured: str = os.environ.get(LEDGER_ENV, '')
    return Path(configured).expanduser() if configured else Path(__file__).resolve().parents[4] / 'build' / 'demo' / 'ledger' / 'manifest.jsonl'


def main() -> int:
    import argparse
    parser: argparse.ArgumentParser = argparse.ArgumentParser(description='Sync, compact or summarise the footage ledger.')
    parser.add_argument('action', choices=('sync', 'compact', 'summary', 'requeue'))
    parser.add_argument('--manifest', default='', help='generated manifest.jsonl, for sync')
    parser.add_argument('--ledger', default=str(default_ledger()), help='default: $' + LEDGER_ENV + ' or build/demo/ledger/manifest.jsonl')
    parser.add_argument('--status', default='untested', help='requeue: rows in this status go back to pending')
    parser.add_argument('--population', default='', help='requeue: only this population')
    parser.add_argument('--reason', default='', help='requeue: only rows whose reason contains this text')
    parser.add_argument('--lead', default='', help='requeue: only rows whose first skill is this lead')
    args: argparse.Namespace = parser.parse_args()
    book: Ledger = Ledger(Path(args.ledger))
    if args.action == 'sync':
        generated: list[dict] = [json.loads(line) for line in Path(args.manifest).read_text().splitlines() if line.strip()]
        book.sync(generated)
        book.compact()
    elif args.action == 'compact':
        book.compact()
    elif args.action == 'requeue':
        with book.locked():
            requeued: list[dict] = [dict(row, status='pending', reason=None, attempts=0, updated=now()) for row in book.rows().values()
                                    if row.get('status') == args.status and (not args.population or row.get('population') == args.population)
                                    and args.reason in str(row.get('reason') or '') and (not args.lead or (row.get('skills') or [''])[0] == args.lead)]
            book.append(requeued)
        print('requeued ' + str(len(requeued)))
    print(json.dumps(book.summary(), indent=1, sort_keys=True))
    return 0


if __name__ == '__main__':
    raise SystemExit(main())
