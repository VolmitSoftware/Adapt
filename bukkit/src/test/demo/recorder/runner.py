"""The per-stage worker of a recording run. It lives outside __main__ because multiprocessing's spawn start method cannot
pickle a target defined in a package's __main__ module."""
from __future__ import annotations

import signal
import time
from dataclasses import replace
from pathlib import Path

from . import jobs

EXIT_SIGNALS: tuple[signal.Signals, ...] = (signal.SIGTERM, signal.SIGHUP)
# Set by the first exit signal. The SystemExit it raises can be replaced by an error from a `finally` that talks to a
# client mid-reply, which the loop would take for a crash; the loop checks this flag so it stops all the same.
STOPPING: list[bool] = [False]


def line(job: jobs.Job, result: dict, seconds: float) -> str:
    verdict: str = 'PASS' if result['passed'] else 'FAIL'
    tail: str = '' if result['passed'] else '  ' + '; '.join(result.get('failures', []))
    return f"{verdict} {job.id}  attempt {result['attempt']}  {seconds:.0f}s{tail}"


def launch(stage: object, group: jobs.LaneGroup) -> object:
    from . import lane, take
    actor = lane.Lane.launch(stage, group.name + 'actor', 'actor', group.actor)
    observer = lane.Lane.launch(stage, group.name + 'observer', 'observer', group.observer) if group.observer else None
    opponent = lane.Lane.launch(stage, group.name + 'opponent', 'opponent', 'modded') if group.opponent else None
    return take.Lanes(actor, observer, opponent)


def close(lanes: object | None) -> list[str]:
    errors: list[str] = []
    if lanes is None:
        return errors
    for client in (lanes.actor, lanes.observer, lanes.opponent):
        if client is not None:
            errors += client.close()
    return errors


def prepare_clients(lanes, stage, group: jobs.LaneGroup, job: jobs.Job, queue: jobs.Queue,
                    only: frozenset[str] | None, errors: list[str]):
    """Keep the actor between takes. Avoid rendering idle extra clients once their last shot is done."""
    from . import lane
    if lanes is None:
        return launch(stage, replace(group, observer=group.observer if job.camera == 'observer' else None,
                                     opponent='opponent' in job.needs))
    remaining: set[str] | None = None
    for role in ('observer', 'opponent'):
        current = getattr(lanes, role)
        if role in job.needs:
            if current is None:
                view = group.observer if role == 'observer' else 'modded'
                setattr(lanes, role, lane.Lane.launch(stage, group.name + role, role, view))
        elif current is not None:
            if remaining is None:
                remaining = {need for row in queue.rows() if row['status'] == 'pending'
                             and (only is None or row['job']['id'] in only)
                             and group.accepts(jobs.Job.from_dict(row['job'])) for need in row['job']['needs']}
            if role not in remaining:
                errors.extend(current.close())
                setattr(lanes, role, None)
    return lanes


def group_loop(group: jobs.LaneGroup, stage: object, queue: jobs.Queue, out: Path, only: frozenset[str] | None = None,
               single_pass: bool = False, drain_file: Path | None = None) -> tuple[list[str], bool]:
    """Claims and records until nothing this group can record is left, preferring jobs on the stage's current site. A
    crash, a lane identity fault included, requeues the job and relaunches the clients. A site the fixture cannot restore
    returns the job untried and ends the loop with `dirty`, so the caller rebuilds the stage. Returns the errors of lane
    teardowns that left something behind, and `dirty`."""
    import record_phase
    from . import take
    lanes = None
    errors: list[str] = []
    try:
        while not STOPPING[0] and not (drain_file and drain_file.exists()):
            views = queue.claim_views(group, only, stage.site, paired=single_pass)
            if not views:
                break
            job = views[0]

            def release() -> None:
                for view in views:
                    queue.release(view)
            started: float = time.monotonic()
            try:
                lanes = prepare_clients(lanes, stage, group, job, queue, only, errors)
            except Exception as error:
                release()
                print(f'STOP {group.name}  lanes failed to launch: {type(error).__name__}: {error}', flush=True)
                raise
            try:
                if len(views) == 2:
                    results = take.record_pair(job, views[1], lanes, stage, out)
                elif single_pass:
                    results = (take.record(job, lanes, stage, out, single_pass=True),)
                else:
                    results = (take.record(job, lanes, stage, out),)
            except record_phase.SiteDirty as error:
                release()
                print(f'DIRTY {job.id}  {error}; rebuilding the stage', flush=True)
                return errors, True
            except Exception as error:
                if STOPPING[0]:
                    release()
                    raise SystemExit(1) from error
                fault = f'{type(error).__name__}: {error}'
                if single_pass:
                    status = 'failed'
                    for view in views:
                        queue.finish(view, {'passed': False, 'attempt': 0, 'seed': None, 'failures': [fault]})
                else:
                    status = queue.requeue(job, fault)
                print(f'CRASH {job.id}  {type(error).__name__}: {error}  ({status})', flush=True)
                errors += close(lanes)
                lanes = None
                continue
            stage.site = job.site
            for view, result in zip(views, results, strict=True):
                queue.finish(view, result)
                print(line(view, result, time.monotonic() - started), flush=True)
    finally:
        errors += close(lanes)
    return errors, False


def exit_on_signal(signum: int, frame: object) -> None:
    """Turns SIGTERM and SIGHUP into SystemExit so teardown runs; a second signal cannot interrupt that teardown."""
    STOPPING[0] = True
    for number in EXIT_SIGNALS:
        signal.signal(number, signal.SIG_IGN)
    raise SystemExit(128 + signum)


def stage_main(tag: str, group: jobs.LaneGroup, queue_path: Path, out: Path, only: frozenset[str] | None = None,
               single_pass: bool = False, drain_file: Path | None = None) -> None:
    """One process and one stage per group: the studio actor and opponent names are fixed, so a stage holds one of each.
    Exits non-zero when teardown leaves a server, client or folder behind."""
    from . import stage as stages
    STOPPING[0] = False
    for number in EXIT_SIGNALS:
        signal.signal(number, exit_on_signal)
    queue = jobs.Queue(queue_path)
    leftovers: list[str] = []
    dirty: bool = True
    while dirty and not leftovers and not (drain_file and drain_file.exists()):
        stage = stages.Stage.create(tag)
        try:
            errors, dirty = group_loop(group, stage, queue, out, only, single_pass, drain_file)
            leftovers += errors
        finally:
            leftovers += stage.destroy()
    for error in leftovers:
        print(f'TEARDOWN {tag}  {error}; run python3.14 -m recorder clean', flush=True)
    if leftovers:
        raise SystemExit(1)
