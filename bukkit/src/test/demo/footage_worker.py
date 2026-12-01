"""Unattended footage lane: claims the next group of ledger rows, records it, and repeats until nothing is left.

    python3.14 bukkit/src/test/demo/footage_worker.py --lane 1 --populations base [--groups agility,axes] [--review <dir>] [--opponent]

One client copy and one Prism start serve the whole run; each group gets a fresh burner server (restage). A group is
the rows of one skill (base, upgrade), one ordered skill pair (ability) or one flow (ui). Claims live in the ledger
(status `recording`, `lane`, `lane_pid`), so a crashed lane's rows return to pending when any worker starts. A row
that failed once is tried once more in a later group; after the second failure it stays failed for review.

Without --opponent a lane skips the rows that need the opponent client; with it, the lane claims only those rows and
stages offline with the opponent client and the actor's cached skin.
"""
import argparse
from collections.abc import Callable
import os
import shutil
import signal
import sys
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import finals
import footage
import ledger
from studio import ROOT, LaneBusy, Studio, claim, lane_lock

BUDGET_BYTES: int = 25 * 1024 ** 3
LOAD_LIMIT: float = float(os.environ.get('ADAPT_DEMO_LOAD_LIMIT', '34'))
LOAD_WAIT: float = 60.0
MAX_ATTEMPTS: int = 2
CLAIMABLE: frozenset[str] = frozenset({'pending', 'failed'})
TRIED_FIRST: frozenset[str] = frozenset({'upgrade', 'ui', 'ability'})


def group_key(row: dict) -> str:
    population: str = row['population']
    if population in ('base', 'upgrade'):
        identifier: str = row['id'].split(':', 1)[1]
        scenario: dict | None = row.get('scenario')
        return population + ':' + (scenario['sheet'] if scenario else (row.get('skills') or [identifier.split(':')[-1].split('/')[0]])[0])
    if population == 'ability':
        return 'ability:' + '-'.join(row.get('skills') or [])
    return row['id']


def process_alive(pid: object) -> bool:
    if not isinstance(pid, int) or pid <= 0:
        return False
    try:
        os.kill(pid, 0)
    except ProcessLookupError:
        return False
    except PermissionError:
        return True
    return True


def release_orphans(book: ledger.Ledger) -> int:
    """Puts rows claimed by a lane process that no longer runs back to pending."""
    with book.locked():
        orphans: list[dict] = [dict(row, status='pending', lane=None, lane_pid=None, updated=ledger.now()) for row in book.rows().values()
                               if row.get('status') == 'recording' and not process_alive(row.get('lane_pid'))]
        book.append(orphans)
    return len(orphans)


def eligible(row: dict, populations: set[str], groups: set[str], opponents: set[str] | None = None) -> bool:
    """Whether a lane may claim the row; `opponents` holds the opponent row ids on an opponent lane and is None on an
    online lane."""
    if row.get('population') not in populations or row.get('status') not in CLAIMABLE:
        return False
    if row.get('status') == 'failed' and int(row.get('attempts') or 0) >= MAX_ATTEMPTS:
        return False
    if opponents is None and row.get('reason') == footage.OPPONENT_REASON:
        return False
    if opponents is not None and row['id'] not in opponents:
        return False
    if row.get('population') in TRIED_FIRST and row.get('trial') != 'passed':
        return False
    return not groups or group_key(row).split(':', 1)[1] in groups or (row.get('population') == 'ability' and (row.get('skills') or [''])[0] in groups)


def claim_group(book: ledger.Ledger, lane: int, populations: set[str], groups: set[str], opponent: bool = False) -> list[dict]:
    """Atomically claims every eligible row of the first group no other lane is working on."""
    with book.locked():
        rows: dict[str, dict] = book.rows()
        busy: set[str] = {group_key(row) for row in rows.values() if row.get('status') == 'recording'}
        opponents: set[str] | None = footage.opponent_rows(list(rows.values())) if opponent else None
        ordered: list[dict] = sorted((row for row in rows.values() if eligible(row, populations, groups, opponents)),
                                     key=lambda row: (group_key(row), row['id']))
        chosen: str = next((group_key(row) for row in ordered if group_key(row) not in busy), '')
        if not chosen:
            return []
        picked: list[dict] = [row for row in ordered if group_key(row) == chosen]
        claimed: list[dict] = [dict(row, status='recording', lane=lane, lane_pid=os.getpid(), updated=ledger.now())
                               for row in picked]
        book.append(claimed)
    return claimed


def split_by_stage(rows: list[dict], stage_of: Callable[[dict], object], current: object) -> tuple[object, list[dict], list[dict]]:
    """Rows of one claim that need different stages (an ability pair with one Nether row) are split: the lane keeps the
    rows for its current stage when any fit it, else those of the first row, and hands the rest back."""
    stages: dict[str, object] = {row['id']: stage_of(row) for row in rows}
    chosen: object = current if current in stages.values() else stages[rows[0]['id']]
    return chosen, [row for row in rows if stages[row['id']] == chosen], [row for row in rows if stages[row['id']] != chosen]


def under_budget() -> bool:
    used: int = finals.du() + sum(path.stat().st_size for path in (ROOT / 'build' / 'demo').rglob('*') if path.is_file())
    return used < BUDGET_BYTES


def wait_for_load(lane: int) -> None:
    """Lanes above 2 pause while the machine is busy with other work."""
    while lane > 2 and os.getloadavg()[0] > LOAD_LIMIT:
        print('[LOAD] lane ' + str(lane) + ' pauses: load ' + format(os.getloadavg()[0], '.1f'), flush=True)
        time.sleep(LOAD_WAIT)


def run(args: argparse.Namespace) -> int:
    book: ledger.Ledger = ledger.Ledger(Path(args.ledger))
    print('[RESUME] ' + str(release_orphans(book)) + ' orphaned rows back to pending', flush=True)
    populations: set[str] = set(args.populations.split(','))
    groups: set[str] = {group for group in args.groups.split(',') if group}
    review: Path | None = Path(args.review).expanduser() if args.review else None
    output: Path = (ROOT / 'build' / 'demo' / 'footage' / ('lane-' + str(args.lane))).resolve()
    output.mkdir(parents=True, exist_ok=True)
    studio: Studio = Studio(output, args.skip_build, args.lane)
    started: bool = False
    current: footage.Stage | None = None
    done: int = 0
    try:
        while args.max_groups <= 0 or done < args.max_groups:
            if not under_budget():
                print('[BUDGET] finals and build/demo passed 25 GiB; stopping the lane', flush=True)
                return 4
            wait_for_load(args.lane)
            claimed: list[dict] = claim_group(book, args.lane, populations, groups, args.opponent)
            if not claimed:
                print('[IDLE] nothing left to claim', flush=True)
                return 0
            print('[GROUP] lane ' + str(args.lane) + ' ' + group_key(claimed[0]) + ' ' + str(len(claimed)) + ' rows', flush=True)
            runnable, plan = footage.runnable_rows(book, claimed, args.opponent)
            for row in claimed:
                if row not in runnable and book.get(row['id']).get('status') == 'recording':
                    book.update(row['id'], status='pending', lane=None, lane_pid=None)
            if runnable:
                stage, runnable, other = split_by_stage(runnable, lambda row: footage.stage_for(plan[row['id']]), current)
                for row in other:
                    book.update(row['id'], status='pending', lane=None, lane_pid=None)
                if not started:
                    studio.start(stage.skill, opponent=args.opponent, world=stage.world, plugins=stage.plugins)
                    started = True
                elif stage != current:
                    studio.restage(stage.skill, stage.world, stage.plugins, opponent=args.opponent)
                current = stage
                footage.record_rows(studio, book, runnable, plan, output, review)
            done += 1
        return 0
    except RuntimeError as failure:
        if str(failure).startswith('Focus:'):
            print('[STOP] ' + str(failure), flush=True)
            return 3
        raise
    finally:
        print('[RESUME] ' + str(release_orphans_of(book, os.getpid())) + ' rows of this lane back to pending', flush=True)
        for error in studio.stop():
            print('[CLEANUP] ' + error, file=sys.stderr, flush=True)


def release_orphans_of(book: ledger.Ledger, pid: int) -> int:
    with book.locked():
        mine: list[dict] = [dict(row, status='pending', lane=None, lane_pid=None, updated=ledger.now()) for row in book.rows().values()
                            if row.get('status') == 'recording' and row.get('lane_pid') == pid]
        book.append(mine)
    return len(mine)


def stop_on_signal(number: int, frame: object) -> None:
    """SIGTERM ends the lane through its cleanup: rows back to pending, client copy and burner server deleted."""
    raise SystemExit(128 + number)


def main() -> int:
    parser: argparse.ArgumentParser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('--lane', type=int, default=1)
    parser.add_argument('--populations', default='base')
    parser.add_argument('--groups', default='', help='comma list of skills, skill pairs or ability leads to limit the lane to')
    parser.add_argument('--max-groups', type=int, default=0)
    parser.add_argument('--ledger', default=str(ledger.default_ledger()))
    parser.add_argument('--review', default='')
    parser.add_argument('--skip-build', action='store_true')
    parser.add_argument('--opponent', action='store_true', help='claim only the rows that need the opponent client and stage them offline')
    args: argparse.Namespace = parser.parse_args()
    signal.signal(signal.SIGTERM, stop_on_signal)
    if shutil.which('ffmpeg') is None:
        print('ffmpeg is required', file=sys.stderr)
        return 2
    try:
        with claim(lane_lock(args.lane), 'Lane ' + str(args.lane)):
            return run(args)
    except LaneBusy as busy:
        print(str(busy))
        return 2


if __name__ == '__main__':
    sys.exit(main())
