"""Batch recorder for the 26.4 gameplay library.

    python3.14 -m recorder run --lanes 8 --observers 2 --opponents 1 [--tag rec] [--populations base,ability] [--skills agility] [--ids ...]
    python3.14 -m recorder status
    python3.14 -m recorder publish [--upload]
    python3.14 -m recorder clean
"""
from __future__ import annotations

import argparse
import multiprocessing
import os
import re
import shutil
import signal
import sys
from collections import Counter
from pathlib import Path

from . import jobs
from .runner import EXIT_SIGNALS, stage_main

OUT: Path = jobs.ROOT / 'build' / 'demo' / 'takes'
# Group names are the run tag plus an index; each names its stage and prefixes its lane names, which allow 13 characters.
RUN_TAG: re.Pattern[str] = re.compile(r'[a-z][a-z0-9]{0,3}')
LANE_SUFFIX: int = len('observer')
LANE_NAME: int = 13


def csv(text: str) -> tuple[str, ...]:
    return tuple(part.strip() for part in text.split(',') if part.strip())


def parse(argv: list[str]) -> argparse.Namespace:
    parser = argparse.ArgumentParser(prog='recorder', description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('--queue', type=Path, default=jobs.QUEUE)
    parser.add_argument('--out', type=Path, default=OUT)
    commands = parser.add_subparsers(dest='command', required=True)
    run = commands.add_parser('run')
    run.add_argument('--lanes', type=int, required=True, help='lane groups, one actor client each')
    run.add_argument('--observers', type=int, default=0, help='groups that also get an observer client')
    run.add_argument('--observer-views', type=csv, default=('modded',), help='observer views, assigned in turn')
    run.add_argument('--opponents', type=int, default=0, help='groups that also get an opponent client')
    run.add_argument('--populations', type=csv, default=jobs.POPULATIONS)
    run.add_argument('--skills', type=csv, default=())
    ids = run.add_mutually_exclusive_group()
    ids.add_argument('--ids', nargs='*', default=())
    ids.add_argument('--view-file', type=Path, help='exact view IDs, one per line')
    run.add_argument('--single-pass', action='store_true', help='keep controls and all checks, defer retakes to another round')
    run.add_argument('--drain-file', type=Path, help='when present, finish the current take and exit')
    run.add_argument('--tag', default='rec', help='names this run\'s stages and lanes; give parallel runs different tags')
    run.add_argument('--retry-failed', action='store_true', help='return failed jobs of the selection to pending first')
    commands.add_parser('status')
    publish = commands.add_parser('publish')
    publish.add_argument('--upload', action='store_true')
    commands.add_parser('clean')
    arguments = parser.parse_args(argv)
    if arguments.command == 'run':
        for view in arguments.observer_views:
            if view not in jobs.VIEWS:
                parser.error('unknown view ' + view)
        for population in arguments.populations:
            if population not in jobs.POPULATIONS:
                parser.error('unknown population ' + population)
        if not 0 < arguments.lanes or not 0 <= arguments.observers <= arguments.lanes or not 0 <= arguments.opponents <= arguments.lanes:
            parser.error('need 1 <= lanes and 0 <= observers, opponents <= lanes')
        if not RUN_TAG.fullmatch(arguments.tag) or len(arguments.tag) + len(str(arguments.lanes - 1)) + LANE_SUFFIX > LANE_NAME:
            parser.error(f'--tag {arguments.tag!r} must be a lowercase letter and up to 3 letters or digits, short enough for the lane names')
    return arguments


def plan(lanes: int, observers: int, views: tuple[str, ...], opponents: int, tag: str = 'rec') -> list[jobs.LaneGroup]:
    """Observer groups come first and opponent groups last, so small runs still mix both."""
    return [jobs.LaneGroup(name=f'{tag}{index}', observer=views[index % len(views)] if index < observers else None,
                           opponent=index >= lanes - opponents) for index in range(lanes)]


def run(arguments: argparse.Namespace) -> int:
    built, refused = jobs.build(populations=arguments.populations)
    selected: list[jobs.Job] = jobs.select(built, arguments.skills, tuple(arguments.ids))
    if arguments.view_file is not None:
        requested = arguments.view_file.read_text(encoding='utf-8').splitlines()
        unique = set(requested)
        selected = [job for job in selected if job.id in unique]
        if not requested or len(requested) != len(unique) or len(selected) != len(unique):
            raise ValueError('Expected a nonempty file of unique, recordable view IDs')
    for line in refused:
        print('not queued: ' + line, flush=True)
    queue = jobs.Queue(arguments.queue)
    added: int = queue.sync(selected)
    recovered: list[str] = queue.recover(arguments.out if arguments.single_pass else None)
    if arguments.retry_failed:
        queue.reset(('failed',), tuple(job.id for job in selected))
    groups: list[jobs.LaneGroup] = plan(arguments.lanes, arguments.observers, arguments.observer_views, arguments.opponents,
                                        arguments.tag)
    wanted: set[str] = {job.id for job in selected}
    pending: list[jobs.Job] = [jobs.Job.from_dict(row['job']) for row in queue.rows() if row['status'] == 'pending' and row['job']['id'] in wanted]
    orphans: list[jobs.Job] = [job for job in pending if not any(group.accepts(job) for group in groups)]
    print(f'{len(selected)} selected, {added} new, {len(recovered)} recovered, {len(pending)} pending, '
          f'{len(orphans)} need clients this run lacks', flush=True)
    if orphans:
        print('  first: ' + ', '.join(f'{job.id} ({job.camera} {job.view} {"+".join(job.needs)})' for job in orphans[:5]), flush=True)
    arguments.out.mkdir(parents=True, exist_ok=True)
    context = multiprocessing.get_context('spawn')
    processes = [context.Process(target=stage_main, args=(group.name, group, arguments.queue, arguments.out,
                                                                         frozenset(wanted), arguments.single_pass,
                                                                         arguments.drain_file), name=group.name)
                 for group in groups]
    for process in processes:
        process.start()

    def forward(signum: int, frame: object) -> None:
        for process in processes:
            if process.pid is not None and process.is_alive():
                os.kill(process.pid, signum)

    for number in EXIT_SIGNALS:
        signal.signal(number, forward)
    for process in processes:
        process.join()
    return status(arguments) if all(process.exitcode == 0 for process in processes) else 1


def status(arguments: argparse.Namespace) -> int:
    rows: list[dict] = jobs.Queue(arguments.queue).rows()
    totals: Counter = Counter(row['status'] for row in rows)
    print('  '.join(f'{name} {totals[name]}' for name in jobs.STATUSES) + f'  total {len(rows)}')
    for population in jobs.POPULATIONS:
        counts: Counter = Counter(row['status'] for row in rows if row['job']['population'] == population)
        if counts:
            print(f'{population:9} ' + '  '.join(f'{name} {counts[name]}' for name in jobs.STATUSES))
    for row in rows:
        if row['status'] == 'claimed':
            print(f"claimed {row['job']['id']} by {row['lane']} pid {row['pid']}")
    return 0


def publish(arguments: argparse.Namespace) -> int:
    """Assembles the library from this run's receipts and encodes the docs WebMs; uploads only with --upload."""
    from . import publish as library
    return library.main(['--receipts', str(arguments.out), '--queue', str(arguments.queue), '--encode-webm']
                        + (['--upload'] if arguments.upload else []))


def clean(arguments: argparse.Namespace) -> int:
    """Removes leftover stages, requeues claims of dead runs, and drops attempt scratch of finished jobs."""
    from . import stage as stages
    errors: list[str] = stages.clean()
    recovered: list[str] = jobs.Queue(arguments.queue).recover()
    scratch: int = 0
    for row in jobs.Queue(arguments.queue).rows():
        folder: Path = arguments.out / row['job']['id']
        if row['status'] in ('passed', 'failed') and folder.is_dir():
            for part in folder.iterdir():
                if part.is_dir() and (part.name == 'control' or part.name.startswith('attempt-')) \
                        and not (row['status'] == 'failed' and part.name == f"attempt-{(row['result'] or {}).get('attempt')}"):
                    shutil.rmtree(part)
                    scratch += 1
    for error in errors:
        print('stage cleanup: ' + error)
    print(f'{len(recovered)} claims requeued, {scratch} scratch folders deleted')
    return 1 if errors else 0


def main(argv: list[str]) -> int:
    arguments = parse(argv)
    return {'run': run, 'status': status, 'publish': publish, 'clean': clean}[arguments.command](arguments)


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))
