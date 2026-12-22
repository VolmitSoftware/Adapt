"""Recording jobs built from the scenario corpus, and the shared JSONL queue that lane groups claim them from."""
from __future__ import annotations

import fcntl
import functools
import json
import os
import time
from collections.abc import Iterator
from contextlib import contextmanager
from dataclasses import asdict, dataclass
from pathlib import Path

import choreography
import footage_manifest
import sites

DEMO: Path = Path(__file__).resolve().parents[1]
ROOT: Path = DEMO.parents[3]
QUEUE: Path = ROOT / 'build' / 'demo' / 'queue.jsonl'
POPULATIONS: tuple[str, ...] = ('base', 'upgrade', 'ability', 'ui', 'isolated', 'ceremony', 'mastery')
VIEWS: tuple[str, ...] = ('modded', 'plain', 'pack', 'metal')
CAMERAS: tuple[str, ...] = ('actor', 'observer')
NEEDS: tuple[str, ...] = ('observer', 'opponent')
STATUSES: tuple[str, ...] = ('pending', 'claimed', 'passed', 'failed')
MAX_TRIES: int = 3
SKILL_OF_SEGMENT: dict[str, str] = {'axe': 'axes', 'sword': 'swords', 'tame': 'taming', 'golem': 'golemancy'}
SOURCES: dict[str, str] = {'base': 'sheets', 'upgrade': 'scenarios/upgrades', 'ability': 'scenarios/abilities',
                           'ui': 'scenarios/ui', 'isolated': 'isolated', 'ceremony': 'scenarios/ceremonies',
                           'mastery': 'scenarios/masteries'}
TYPE_NAMES: dict[str, str] = {'base': 'base', 'upgrade': 'upgrades', 'ability': 'abilities', 'ui': 'ui',
                              'isolated': 'isolated', 'ceremony': 'ceremony', 'mastery': 'mastery'}


@dataclass(frozen=True)
class Job:
    id: str
    population: str
    skill: str
    entry_key: str
    camera: str
    view: str
    needs: tuple[str, ...]
    source: str
    gameplay_id: str
    site: str
    viewpoint: str | None

    @staticmethod
    def from_dict(raw: dict) -> Job:
        return Job(**dict(raw, needs=tuple(raw['needs'])))

    @property
    def key(self) -> str:
        """The entry key `demo set ... key=` hashes a spread viewpoint by: source path, '#', entry key."""
        return f'{self.source}#{self.entry_key}'


@dataclass(frozen=True)
class LaneGroup:
    """What one lane group can record: the actor's view, an optional observer view, and an opponent."""
    name: str
    actor: str = 'modded'
    observer: str | None = None
    opponent: bool = False

    def accepts(self, job: Job) -> bool:
        if 'opponent' in job.needs and not self.opponent:
            return False
        if job.camera == 'observer':
            return self.observer == job.view
        return self.actor == job.view


def skill_of(adaptation: str) -> str:
    segment: str = adaptation.removeprefix('adapt:').split('/', 1)[0]
    return SKILL_OF_SEGMENT.get(segment, segment)


def gameplay_id(population: str, skill: str, key: str) -> str:
    if population == 'base':
        return 'base:' + key
    if population == 'upgrade':
        return 'upgrade:' + key.partition('#')[0]
    if population == 'ability':
        partner, slot = key.rsplit('-', 1)
        return f'ability:{skill}-{partner}:{slot}'
    if population == 'ui':
        return 'ui:' + key
    if population == 'isolated':
        bare: str = key.partition('#')[0]
        return ('upgrade:' if '/upgrade/' in bare else 'base:') + bare
    if population in ('ceremony', 'mastery'):
        return f'{population}:{skill}:{key}'
    raise ValueError('Unknown population ' + population)


def slug(population: str, key: str) -> str:
    if population in ('base', 'upgrade', 'isolated'):
        return key.rsplit('/', 1)[-1].replace('#', '-')
    return key


def recordable(body: dict) -> bool:
    return not body.get('skip') and not body.get('draft') and not body.get('plugins')


def entries_of(population: str, file: Path) -> Iterator[tuple[str, dict]]:
    data: object = json.loads(file.read_text(encoding='utf-8'))
    if not isinstance(data, dict):
        raise ValueError('Scenario file is not an object: ' + str(file))
    if population == 'ui':
        yield file.stem, data
        return
    for key, body in data.items():
        if population == 'base' and not key.startswith('adapt:'):
            continue
        if isinstance(body, dict):
            yield key, body


def jobs_for(population: str, file: Path, key: str, body: dict, demo: Path, sheet_world: str | None = None) -> list[Job]:
    """The takes an entry records, by its `shot` (GUIDE section 2): `pov` the actor take, `observer` one observer take
    per client view, `both` all of them. The site is resolved here so the queue can keep a stage on one site."""
    skill: str = skill_of(key) if population == 'isolated' else '' if population == 'ui' else file.stem
    type_name: str = TYPE_NAMES[population]
    stem: str = f'{type_name}-{file.stem}-{slug(population, key)}' if population == 'isolated' \
        else f'{type_name}-{skill}-{slug(population, key)}' if skill else f'{type_name}-{key}'
    identity: str = gameplay_id(population, skill, key)
    source: str = file.relative_to(demo).as_posix()
    site: str = sites.resolve(body, sites.skill_for(population, key, file.stem), catalog(), sheet_world)
    viewpoint: str | None = body.get('view') if isinstance(body.get('view'), str) else None
    opponent: tuple[str, ...] = ('opponent',) if body.get('opponent') is True else ()
    shot: str = choreography.shot_of(body)
    if 'povSubject' in body:
        problems: list[str] = choreography.pov_subject_problems(body['povSubject'], bool(opponent))
        if problems or shot != 'both':
            raise ValueError(', '.join(problems) if problems else 'povSubject requires both camera views')
    if population == 'ui' and shot != 'pov':
        raise ValueError('a ui entry records first person only')
    if shot != 'pov' and body.get('camera') is None:
        raise ValueError(f'shot {shot} needs a camera')
    views: list[str] = list(body.get('views', ['modded']))
    for view in views:
        if view not in VIEWS:
            raise ValueError(f'unknown view {view}')
    jobs: list[Job] = []
    if shot in ('pov', 'both'):
        jobs.append(Job(stem, population, skill, key, 'actor', 'modded', opponent, source, identity, site, viewpoint))
    if shot in ('observer', 'both'):
        for view in views:
            suffix: str = ('' if population == 'isolated' and shot == 'observer' else '-observer') + ('' if view == 'modded' else '-' + view)
            jobs.append(Job(stem + suffix, population, skill, key, 'observer', view, tuple(sorted(('observer',) + opponent)),
                            source, identity, site, viewpoint))
    return jobs


@functools.cache
def catalog() -> sites.Catalog:
    return sites.load()


def build(demo: Path = DEMO, populations: tuple[str, ...] = POPULATIONS) -> tuple[list[Job], list[str]]:
    """Every recordable entry's jobs, and one line for each entry that cannot be queued (no site hosts it, or its
    shot contradicts its fields)."""
    jobs: list[Job] = []
    refused: list[str] = []
    for population in populations:
        folder: Path = demo / SOURCES[population]
        if not folder.is_dir():
            if population in ('ceremony', 'mastery'):
                continue
            raise FileNotFoundError(folder)
        for file in sorted(folder.glob('*.json')):
            top: object = json.loads(file.read_text(encoding='utf-8'))
            sheet_world: str | None = top.get('world') if population != 'ui' and isinstance(top, dict) \
                and isinstance(top.get('world'), str) else None
            for key, body in entries_of(population, file):
                if recordable(body):
                    try:
                        jobs.extend(jobs_for(population, file, key, body, demo, sheet_world))
                    except ValueError as problem:
                        refused.append(f'{file.relative_to(demo).as_posix()} {key}: {problem}')
    seen: set[str] = set()
    for job in jobs:
        if job.id in seen:
            raise ValueError('Duplicate job id ' + job.id)
        seen.add(job.id)
    return jobs, refused


def select(jobs: list[Job], skills: tuple[str, ...] = (), ids: tuple[str, ...] = ()) -> list[Job]:
    return [job for job in jobs if (not skills or job.skill in skills) and (not ids or job.id in ids or job.gameplay_id in ids)]


def body(job: Job, demo: Path = DEMO) -> dict:
    data: dict = json.loads((demo / job.source).read_text(encoding='utf-8'))
    raw: dict = data if job.population == 'ui' else data[job.entry_key]
    # Both the bridge and the frame checks must follow the same subject for this camera.
    if job.camera == 'actor' and 'povSubject' in raw:
        return dict(raw, subject=raw['povSubject'])
    return raw


@functools.cache
def adaptation_skills() -> dict[str, str]:
    return choreography.adaptation_skills(ROOT)


def entry(job: Job, raw: dict) -> choreography.Entry:
    """Scenario files learn through their grants, so only sheet entries claim the adaptation."""
    fields: dict = raw if job.population == 'base' else dict(raw, claim=raw.get('claim', False))
    return choreography.build_entry(job.entry_key, fields, adaptation_skills)


def learned(job: Job) -> str:
    """The adaptation id the take exists to show, the one the control take leaves unlearned."""
    if job.population == 'ability':
        partner, slot = job.entry_key.rsplit('-', 1)
        return footage_manifest.ability_id(job.skill, partner, int(slot))
    if job.population in ('base', 'upgrade', 'isolated'):
        return job.entry_key.partition('#')[0]
    raise ValueError(job.id + ' has no learned adaptation')


def alive(pid: int) -> bool:
    if pid <= 0:
        return False
    try:
        os.kill(pid, 0)
    except ProcessLookupError:
        return False
    except PermissionError:
        return True
    return True


class Queue:
    def __init__(self, path: Path = QUEUE):
        self.path: Path = path

    @contextmanager
    def locked(self) -> Iterator[list[dict]]:
        """Yields every row under an exclusive lock and writes the rows back when the block exits cleanly."""
        self.path.parent.mkdir(parents=True, exist_ok=True)
        with self.path.with_suffix('.lock').open('a') as lock:
            fcntl.flock(lock, fcntl.LOCK_EX)
            try:
                rows: list[dict] = self.read()
                before: str = self.dump(rows)
                yield rows
                after: str = self.dump(rows)
                if after != before:
                    pending: Path = self.path.with_suffix('.tmp')
                    pending.write_text(after, encoding='utf-8')
                    pending.replace(self.path)
            finally:
                fcntl.flock(lock, fcntl.LOCK_UN)

    def read(self) -> list[dict]:
        if not self.path.is_file():
            return []
        return [json.loads(line) for line in self.path.read_text(encoding='utf-8').splitlines() if line]

    @staticmethod
    def dump(rows: list[dict]) -> str:
        return ''.join(json.dumps(row, sort_keys=True) + '\n' for row in rows)

    def rows(self) -> list[dict]:
        with self.locked() as rows:
            return [dict(row) for row in rows]

    def sync(self, jobs: list[Job]) -> int:
        """Adds jobs the queue does not hold yet and refreshes the definition of pending ones. Returns the count added."""
        with self.locked() as rows:
            known: dict[str, dict] = {row['job']['id']: row for row in rows}
            added: int = 0
            for job in jobs:
                row: dict | None = known.get(job.id)
                if row is None:
                    rows.append({'job': asdict(job), 'status': 'pending', 'tries': 0, 'lane': None, 'pid': None,
                                 'claimed': None, 'result': None, 'reason': None})
                    added += 1
                elif row['status'] == 'pending':
                    row['job'] = asdict(job)
            return added

    def claim(self, lane: LaneGroup, only: frozenset[str] | None = None, site: str | None = None) -> Job | None:
        """Claims the next pending job this lane group can record, preferring jobs on `site` (the stage's current site),
        then jobs only its extra clients can take. With `only`, jobs outside that id set stay pending for another run."""
        claimed = self.claim_views(lane, only, site, paired=False)
        return claimed[0] if claimed else None

    def claim_views(self, lane: LaneGroup, only: frozenset[str] | None = None, site: str | None = None,
                    *, paired: bool = True) -> tuple[Job, ...]:
        """Reserve both angles atomically when an observer can film the same action as its actor."""
        with self.locked() as rows:
            candidates: list[dict] = [row for row in rows if row['status'] == 'pending' and (only is None or row['job']['id'] in only)
                                      and lane.accepts(Job.from_dict(row['job']))]
            if not candidates:
                return ()
            candidates.sort(key=lambda row: (row['job']['site'] != site, not row['job']['needs'] and row['job']['view'] == 'modded'))
            row: dict = candidates[0]
            selected = [row]
            first = Job.from_dict(row['job'])
            if paired and lane.observer == lane.actor and first.view == lane.actor:
                for other in candidates[1:]:
                    if other['job']['camera'] == first.camera or other['job']['entry_key'] != first.entry_key:
                        continue
                    second = Job.from_dict(other['job'])
                    if first.key == second.key and first.gameplay_id == second.gameplay_id and first.site == second.site \
                            and first.viewpoint == second.viewpoint and ('opponent' in first.needs) == ('opponent' in second.needs):
                        selected.append(other)
                        selected.sort(key=lambda item: item['job']['camera'] != 'observer')
                        break
            claimed = time.time()
            for item in selected:
                item.update(status='claimed', lane=lane.name, pid=os.getpid(), claimed=claimed)
            return tuple(Job.from_dict(item['job']) for item in selected)

    def finish(self, job: Job, receipt: dict) -> None:
        with self.locked() as rows:
            row: dict = self.find(rows, job)
            row.update(status='passed' if receipt['passed'] else 'failed', pid=None,
                       result={'passed': receipt['passed'], 'attempt': receipt['attempt'], 'seed': receipt['seed']},
                       reason=None if receipt['passed'] else '; '.join(receipt.get('failures', [])) or 'failed')

    def requeue(self, job: Job, reason: str = '') -> str:
        """Returns a claimed job to pending after a crash, or fails it once it has crashed MAX_TRIES times."""
        with self.locked() as rows:
            row: dict = self.find(rows, job)
            row['tries'] += 1
            row.update(status='failed' if row['tries'] >= MAX_TRIES else 'pending', lane=None, pid=None, reason=reason or None)
            return row['status']

    def release(self, job: Job) -> None:
        """Returns a claimed job to pending without counting a try, for when the lane group failed before the take."""
        with self.locked() as rows:
            self.find(rows, job).update(status='pending', lane=None, pid=None)

    def reset(self, statuses: tuple[str, ...], ids: tuple[str, ...] = ()) -> int:
        with self.locked() as rows:
            count: int = 0
            for row in rows:
                if row['status'] in statuses and (not ids or row['job']['id'] in ids):
                    row.update(status='pending', tries=0, lane=None, pid=None, result=None, reason=None)
                    count += 1
            return count

    def recover(self, single_pass_out: Path | None = None) -> list[str]:
        """Requeue interrupted jobs. Preserve any attempted footage in a single-pass round."""
        with self.locked() as rows:
            stale: list[dict] = [row for row in rows if row['status'] == 'claimed' and not alive(int(row['pid'] or 0))]
            for row in stale:
                if single_pass_out is not None:
                    folder = single_pass_out / row['job']['id']
                    if folder.is_dir():
                        path = folder / 'receipt.json'
                        receipt = json.loads(path.read_text(encoding='utf-8')) if path.is_file() else {}
                        if receipt.get('id') == row['job']['id'] and receipt.get('passed'):
                            row.update(status='passed', pid=None, result={key: receipt[key] for key in ('passed', 'attempt', 'seed')})
                        else:
                            row.update(status='failed', pid=None, reason='Interrupted capture, retained for review')
                        continue
                row.update(status='pending', lane=None, pid=None)
            return [row['job']['id'] for row in stale]

    @staticmethod
    def find(rows: list[dict], job: Job) -> dict:
        for row in rows:
            if row['job']['id'] == job.id:
                return row
        raise KeyError('Job not in queue: ' + job.id)
