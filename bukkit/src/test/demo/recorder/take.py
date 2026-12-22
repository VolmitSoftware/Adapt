"""One job to one receipt: control pass, then up to three recorded attempts, each judged by the assertions, the realism
gate and the clip gate. HiddenTake.record sends the per-attempt human seed."""
from __future__ import annotations

import json
import math
import re
import shutil
import subprocess
import time
import traceback
from collections.abc import Callable
from dataclasses import dataclass
from pathlib import Path

import assertions
import beats
import choreography
import hidden_capture
import media_verify
import realism
import record_phase
import sites

from . import encode, jobs

MAX_ATTEMPTS: int = 3
# A clip that fails only on frames the encoder dropped under machine load is retaken without spending one of the three
# attempts, at most this many times per job.
LOAD_RETAKES: int = 2
DROPPED_FAILURE: str = 'clip: dropped '
# A capture-bound client below this many ticks per server tick plays the world too fast (load 79 gave 0.45). Its timing
# failures follow from the pace, so such a take is a load retake whatever else failed.
PACE_MIN: float = 0.9
PACE_FAILURE: str = 'clip: capture ran at '
# A load retake first pauses HOST_PAUSE_SECONDS. The other teams' compile jobs run in background scheduling, so the load
# average stays at 40 to 55 while captures keep real time (pace 1.0, 2026-12-17): the load average says nothing here.
HOST_PAUSE_SECONDS: int = 20
# Vanilla brightness: the options default, and the maximum the night and Nether takes use (lead ruling 8).
GAMMA_DAY: float = 0.5
GAMMA_DARK: float = 1.0
Receipt = dict[str, object]


@dataclass
class Lanes:
    """The clients of one lane group."""
    actor: object
    observer: object | None = None
    opponent: object | None = None


class StageRcon:
    """Adapts `Stage.rcon(text)` to the `command(text)` client the beat runner expects."""

    def __init__(self, stage: object):
        self.stage = stage

    def command(self, text: str) -> str:
        return self.stage.rcon(text)

    @property
    def server_log(self) -> Path:
        return Path(self.stage.server) / 'logs' / 'latest.log'


def provenance(stage: object, lanes: Lanes) -> dict:
    """The git state now and the jars the stage and lanes installed when they were created, with the digests taken then."""
    commit: str = subprocess.check_output(['git', '-C', str(jobs.ROOT), 'rev-parse', 'HEAD'], text=True).strip()
    dirty: bool = bool(subprocess.check_output(['git', '-C', str(jobs.ROOT), 'status', '--porcelain', '--untracked-files=no'], text=True).strip())
    jars: dict[str, str | None] = dict(stage.build['jars'])
    digests: dict[str, str | None] = dict(stage.build['sha256'])
    for prefix, client in (('', lanes.actor), ('observer ', lanes.observer), ('opponent ', lanes.opponent)):
        if client is not None:
            jars.update({prefix + name: path for name, path in client.build['jars'].items()})
            digests.update({prefix + name: value for name, value in client.build['sha256'].items()})
    return {'commit': commit, 'dirty': dirty, 'jars': jars, 'sha256': digests, 'template': stage.build.get('template')}


def learn_grant(adaptation: str) -> re.Pattern[str]:
    return re.compile(r'^adaptqa demo learn \{actor\} ' + re.escape(adaptation) + r'(\s|$)')


def control_body(job: jobs.Job, raw: dict) -> dict:
    """The entry without the ability's own learn grant (a Mastery entry without its Mastery grant). Every other grant and
    the setup stay."""
    if job.population == 'mastery':
        from . import ceremony
        return dict(raw, grants=ceremony.control_grants(raw), claim=False)
    adaptation: str = jobs.learned(job)
    pattern: re.Pattern[str] = learn_grant(adaptation)
    grants: list[str] = [str(grant) for grant in raw.get('grants', [])]
    kept: list[str] = [grant for grant in grants if not pattern.match(grant)]
    if job.population != 'base' and len(kept) == len(grants):
        raise ValueError(f'{job.id}: no learn grant for {adaptation} to leave out of the control take')
    return dict(raw, grants=kept, claim=False)


def wants_control(raw: dict) -> bool:
    control: object = raw.get('control')
    return isinstance(control, dict) and control.get('expect') == 'absent'


def hidden_take(job: jobs.Job, lanes: Lanes, stage: object) -> hidden_capture.HiddenTake:
    if job.camera == 'observer' and lanes.observer is None:
        raise ValueError(job.id + ' needs an observer lane')
    if 'opponent' in job.needs and lanes.opponent is None:
        raise ValueError(job.id + ' needs an opponent lane')
    night: dict | None = jobs.catalog().sites[job.site].night
    # An opponent lane on a take that does not need it goes to HiddenTake too, so prepare_take parks it off camera.
    return hidden_capture.HiddenTake(lanes.actor.client, StageRcon(stage), job.site,
                                     opponent=lanes.opponent.client if lanes.opponent is not None else None,
                                     observer=lanes.observer.client if job.camera == 'observer' else None,
                                     key=job.key, night_time=int(night['time']) if night is not None else None)


def hud_subject(job: jobs.Job, raw: dict) -> bool:
    """Whether Adapt's HUD is what the clip shows: a menu or HUD entry, an entry with `"adaptHud": true`, or a level-up,
    whose skill line is the payoff (lead ruling 9). `interest: "hud"` only sends the eyes to the vanilla bars (hearts,
    hunger) and leaves Adapt's widgets off."""
    return job.population == 'ui' or raw.get('adaptHud') is True or isinstance(raw.get('levelUp'), dict)


def picture(job: jobs.Job, raw: dict, lanes: Lanes, stage: object) -> dict:
    """Per-take picture settings: full vanilla brightness on night and Nether takes, Adapt's XP lines and HUD widgets
    shown only when the clip is about them. Applied to every lane before the take is prepared."""
    site: sites.Site = jobs.catalog().sites[job.site]
    gamma: float = GAMMA_DARK if raw.get('time') == 'night' or site.nether else GAMMA_DAY
    hud: bool = hud_subject(job, raw)
    stage.hud(hud)
    for client in (lanes.actor, lanes.observer, lanes.opponent):
        if client is not None:
            client.picture(gamma, hud)
    return {'gamma': gamma, 'hud': hud}


class IdentityError(RuntimeError):
    """A filmed lane is not the studio account in its own skin. A lane fault, not a job fault: the group requeues the
    job and relaunches its lanes."""


def identity(job: jobs.Job, lanes: Lanes) -> dict:
    """The receipt's identity fields, after checking every filmed account is the studio account wearing its staged skin
    and that every other lane on the take draws it that way."""
    from . import lane, stage
    fields: dict = {'actor': lane.ACTOR_NAME, 'skin': stage.skin_hash(lane.ACTOR_NAME)}
    clients: list[tuple[str, object]] = [('actor', lanes.actor)]
    if job.camera == 'observer':
        clients.append(('observer', lanes.observer))
    if 'opponent' in job.needs:
        clients.append(('opponent', lanes.opponent))
        fields.update(opponent=lane.OPPONENT_NAME, opponentSkin=stage.skin_hash(lane.OPPONENT_NAME))
    states: dict[str, dict] = {role: client.client.send('state') for role, client in clients}
    filmed: dict[str, tuple[str, str]] = {'actor': (lane.ACTOR_NAME, fields['skin'])}
    if 'opponent' in fields:
        filmed['opponent'] = (lane.OPPONENT_NAME, fields['opponentSkin'])
    for role, (name, texture) in filmed.items():
        player: dict = states[role].get('player', {})
        if player.get('skinLoaded') is not True or not lane.wears(player, name, texture):
            raise IdentityError(f'the {role} lane is {player.get("name")!r} with skin {player.get("skinUrl")!r}, not {name} in {texture}')
    for role, state in states.items():
        for other, (name, _) in filmed.items():
            if other != role and not lane.sees(state, name):
                raise IdentityError(f'the {role} lane does not see {name} in its staged skin')
    return fields


def capture_of(report: dict) -> dict:
    """The bridge `record-stop` reply, as HiddenTake.record copies it into its report."""
    return {key: report[key] for key in ('path', 'frames', 'ticks', 'dropped', 'repeats', 'fps', 'width', 'height')}


def lines(records: list[dict]) -> list[str]:
    return [str(record['line']) for record in records]


def screen_ticks(trail: list[list[object]]) -> list[int]:
    """Ticks from the first trail row where the recording client's screen opened, closed or changed page (the screen id
    in column 9 changed)."""
    return [int(row[0]) - int(trail[0][0]) for before, row in zip(trail, trail[1:])
            if bool(before[8]) != bool(row[8]) or (len(row) > 9 and len(before) > 9 and before[9] != row[9])]


def cursor_ticks(trail: list[list[object]]) -> list[int]:
    """Ticks from the first trail row where the drawn pointer moved on an open screen (columns 10 and 11, GUI units)."""
    return [int(row[0]) - int(trail[0][0]) for before, row in zip(trail, trail[1:])
            if len(row) > 11 and len(before) > 11 and bool(row[8])
            and math.hypot(float(row[10]) - float(before[10]), float(row[11]) - float(before[11])) >= media_verify.CURSOR_MOTION]


def walking_ticks(trail: list[list[object]]) -> list[int]:
    """Ticks where the body moved the camera (walking, jumping, falling) while the view turned less than half a degree:
    position changes per tick, so those frames are left out of the tick-lock share."""
    found: list[int] = []
    for before, row in zip(trail, trail[1:]):
        moved: float = math.dist([float(value) for value in row[1:4]], [float(value) for value in before[1:4]])
        turned: float = math.hypot(realism.wrap(float(row[4]) - float(before[4])), float(row[5]) - float(before[5]))
        if moved > realism.INPUT_MOVE_BLOCKS and turned < realism.INPUT_TURN_DEG:
            found.append(int(row[0]) - int(trail[0][0]))
    return found


def menu_ticks(trail: list[list[object]]) -> list[int]:
    """Ticks from the first trail row with a screen open at either end."""
    return [int(row[0]) - int(trail[0][0]) for before, row in zip(trail, trail[1:]) if bool(before[8]) or bool(row[8])]


def calm(raw: dict) -> bool:
    """False when a beat says `"calm": false`: the ability itself turns the player, so the payoff turn rule is lifted."""
    return not any(isinstance(beat, dict) and beat.get('calm') is False for beat in raw.get('beats', []))


def expect_failures(report: dict) -> list[str]:
    """The entry's cue is a sound or a particle, as for waitFor: one of them heard is enough."""
    cues: dict = report.get('expect', {})
    if not cues or any(info['heard'] for info in cues.values()):
        return []
    return ['expect: ' + ' or '.join(f'{kind} {info["name"]}' for kind, info in cues.items()) + ' was not heard in the take']


def judge_attempt(job: jobs.Job, raw: dict, report: dict, *, defer_rejected: bool = False) -> tuple[list[str], dict]:
    actor: dict | None = realism.view_metrics(report['actorTrail'], report['marks']) if report.get('actorTrail') else None
    failures: list[str] = expect_failures(report)
    if report['truncated']:
        failures.append('truncated: the take hit its tick cap')
    elif not report['passed']:
        failures.append('assertions: ' + '; '.join(line for line in lines(report['assertions']) if not line.startswith('PASS ')))
    metrics: dict = realism.view_metrics(report['trail'], report['marks'], projections=report.get('projections'))
    failures.extend('realism: ' + reason for reason in realism.judge(metrics, raw, job.population, actor=actor))
    if actor is not None:
        metrics = dict(metrics, actor=actor)
        failures.extend('realism: ' + reason for reason in realism.actor_reasons(actor, raw))
    # A rejected take retains its original file, timing, projections and checks for the review pass.
    # Every candidate still goes through the complete media verification before it can be accepted.
    if failures and defer_rejected:
        metrics['mediaDeferred'] = True
        return failures + pace_failures(report), metrics
    static: bool = raw.get('static') is True and job.population == 'ceremony'
    trail: list[list[object]] = report['trail']
    verdict: media_verify.Verdict = media_verify.verify(Path(report['path']), report['ticks'], report['marks'], capture_of(report),
                                                        static=static, screens=screen_ticks(trail), walking=walking_ticks(trail),
                                                        menu=menu_ticks(trail), cursor=cursor_ticks(trail), calm=calm(raw),
                                                        frames=report['frameTrail'], observer=report.get('perspective') == 'spectator')
    failures.extend('clip: ' + reason for reason in verdict.reasons)
    failures.extend(pace_failures(report))
    return failures, metrics


def host_settle() -> None:
    """The short pause before a load retake."""
    time.sleep(HOST_PAUSE_SECONDS)


def pace_failures(report: dict) -> list[str]:
    pace: object = report.get('pace')
    if isinstance(pace, (int, float)) and pace < PACE_MIN:
        return [f'{PACE_FAILURE}{pace:.0%} of real time (min {PACE_MIN:.0%}): the world plays too fast; host load']
    return []


def clip_fields(report: dict, path: Path) -> dict:
    present: bool = path.is_file()
    return {'pace': report.get('pace'), 'fps': report['fps'], 'frames': report['frames'], 'ticks': report['ticks'], 'dropped': report['dropped'],
            'width': report['width'], 'height': report['height'],
            'path': str(path) if present else None, 'sha256': encode.digest(path) if present else None,
            'bytes': path.stat().st_size if present else None}


def receipt(job: jobs.Job, attempt: int, value: int, passed: bool, failures: list[str], control: list[str],
            report: dict | None, metrics: dict, clip: dict, who: dict, build: dict, shown: dict) -> Receipt:
    place: dict = dict(report['site']) if report and 'site' in report else {'site': job.site, 'viewpoint': job.viewpoint}
    return {'id': job.id, 'gameplay_id': job.gameplay_id, 'attempt': attempt, 'seed': value, 'passed': passed,
            'site': dict(place, **shown),
            'failures': failures, 'assertions': lines(report['assertions']) if report else [], 'control': control,
            'marks': dict(report['marks']) if report else {}, 'realism': metrics, 'clip': clip,
            'trail': report['trail'] if report else [], 'frameTrail': report['frameTrail'] if report else [],
            'actorTrail': report.get('actorTrail', []) if report else [],
            'projectionSource': report.get('projectionSource', 'live') if report else None,
            'projectionSamples': len(report.get('projections', {}).get('series', ())) if report else 0,
            'framing': report.get('framing', {}) if report else {},
            'beatTimes': report.get('beatTimes', []) if report else [],
            'turnTimes': report.get('turnTimes', []) if report else [],
            'build': build, 'view': job.view, 'camera': job.camera,
            'population': job.population, 'skill': job.skill, 'entry_key': job.entry_key, **who}


def write(folder: Path, result: Receipt) -> Receipt:
    pending: Path = folder / 'receipt.json.partial'
    pending.write_text(json.dumps(result, indent=2, sort_keys=True), encoding='utf-8')
    pending.replace(folder / 'receipt.json')
    return result


def unread_controls(verdict: assertions.Verdict) -> list[str]:
    """Control assertions that passed only because their probe found nothing: a missing value shows nothing absent."""
    return [result.text for result in verdict.results if result.control and result.after is assertions.MISSING]


def run_control(job: jobs.Job, raw: dict, take: hidden_capture.HiddenTake, folder: Path) -> tuple[list[str], list[str]]:
    """Plays the take without the learn grant as attempt 0. Passes, with no failures, when every assertion flagged
    `control` fails there on a value it really read."""
    entry: choreography.Entry = jobs.entry(job, control_body(job, raw))
    report: dict = take.record(entry, job.skill, folder / 'control', attempt=0, take_id=job.id, control=True)
    before, after = report['readings']
    verdict: assertions.Verdict = assertions.control_verdict(entry.assertions, before, after)
    lines: list[str] = list(verdict.lines) + ['ABSENT ' + line for line in report.get('absent', [])]
    if not verdict.ok:
        return ['control: the effect shows without the learn grant'], lines
    return [f'control: {text} read no value in the control take, so it cannot show the effect absent' for text in unread_controls(verdict)], lines


def record(job: jobs.Job, lanes: Lanes, stage: object, out: Path, *, single_pass: bool = False) -> Receipt:
    """Writes `out/<job id>/receipt.json` and, on a pass, `out/<job id>/<job id>.mp4`. Raises IdentityError, with no
    receipt, when a lane is not the studio account in its staged skin."""
    folder: Path = out / job.id
    if folder.exists():
        if single_pass and ((folder / 'receipt.json').exists() or any(folder.glob('attempt-*'))):
            raise FileExistsError(f'Previous attempt retained at {folder}')
        shutil.rmtree(folder)
    folder.mkdir(parents=True)
    raw: dict = jobs.body(job)
    entry: choreography.Entry = jobs.entry(job, raw)
    who: dict = identity(job, lanes)
    build: dict = provenance(stage, lanes)
    take: hidden_capture.HiddenTake = hidden_take(job, lanes, stage)
    shown: dict = picture(job, raw, lanes, stage)
    try:
        # The editor saves the new layout in the filming client's profile. Restore it before a retake.
        reset = (lambda: picture(job, raw, lanes, stage)) if job.id == 'ui-hud-editor' else None
        return attempts(job, raw, entry, take, folder, who, build, shown, reset, single_pass=single_pass)
    except record_phase.SetupFailed as error:
        return write(folder, receipt(job, 0, beats.human_seed(job.id, 0), False, ['setup: ' + str(error)], [], None, {}, {},
                                     who, build, shown))


DEMO: Path = Path(__file__).resolve().parent.parent
RAISED_FRAMES: int = 3


def raised_at(error: BaseException) -> str:
    """Where in the beat and capture code a take fault came from, innermost first: ' (at beats.py:723 <
    hidden_capture.py:950)', or '' when none of those frames raised it."""
    frames: list[str] = []
    for frame in reversed(traceback.extract_tb(error.__traceback__)):
        path: Path = Path(frame.filename).resolve()
        if path.parent == DEMO:
            frames.append(path.name + ':' + str(frame.lineno))
    return ' (at ' + ' < '.join(frames[:RAISED_FRAMES]) + ')' if frames else ''


def check_control(job: jobs.Job, raw: dict, take: hidden_capture.HiddenTake, folder: Path) -> tuple[list[str], list[str]]:
    control: list[str] = []
    refused: list[str] = []
    if wants_control(raw):
        try:
            refused, control = run_control(job, raw, take, folder)
        except beats.BeatTimeout as timeout:
            # A beat of the control take that ran out of time is a fault of the take, not of the lanes.
            refused, control = ['control beats: ' + str(timeout) + raised_at(timeout)], []
    elif isinstance(raw.get('control'), dict) and 'skip' in raw['control']:
        control = ['SKIP ' + str(raw['control']['skip'])]
    return refused, control


def record_pair(observer: jobs.Job, actor: jobs.Job, lanes: Lanes, stage: object, out: Path) -> tuple[Receipt, Receipt]:
    """One shared control and one performance. Evaluate each camera on its own timeline."""
    if observer.key != actor.key or observer.camera != 'observer' or actor.camera != 'actor' or observer.view != actor.view:
        raise ValueError('Mismatched recording views')
    folders = (out / observer.id, out / actor.id)
    for directory in folders:
        if (directory / 'receipt.json').exists() or any(directory.glob('attempt-*')):
            raise FileExistsError(f'Previous attempt retained at {directory}')
        directory.mkdir(parents=True, exist_ok=True)
    raw, pov = jobs.body(observer), jobs.body(actor)
    entry, actor_entry = jobs.entry(observer, raw), jobs.entry(actor, pov)
    who = identity(observer, lanes)
    build = provenance(stage, lanes)
    studio = hidden_take(observer, lanes, stage)
    shown = picture(observer, raw, lanes, stage)
    control: list[str] = []

    def failed(attempt: int, reasons: list[str]) -> tuple[Receipt, Receipt]:
        def failure(job: jobs.Job) -> Receipt:
            result = receipt(job, attempt, beats.human_seed(actor.id, attempt), False, reasons, control, None, {}, {}, who, build, shown)
            return write(out / job.id, dict(result, takeId=actor.id))
        return failure(observer), failure(actor)

    try:
        refused, control = check_control(actor, pov, studio, folders[1])
        if refused:
            return failed(0, refused)
        filmed = studio.record(entry, actor.skill, folders[0] / 'attempt-1', attempt=1, take_id=actor.id,
                               simultaneous=(actor_entry, folders[1] / 'attempt-1'))
    except record_phase.SetupFailed as error:
        return failed(0, ['setup: ' + str(error)])
    except beats.BeatTimeout as timeout:
        return failed(1, ['beats: ' + str(timeout) + raised_at(timeout)])

    def evaluate(job: jobs.Job, body: dict, report: dict) -> Receipt:
        path = Path(report['path'])
        metrics: dict = {}
        try:
            reasons, metrics = judge_attempt(job, body, report, defer_rejected=True)
            if not reasons:
                final = out / job.id / (job.id + '.mp4')
                encode.final(path, final)
                path = final
        except (OSError, ValueError, RuntimeError, subprocess.SubprocessError) as error:
            reasons = ['clip: ' + str(error)]
        result = receipt(job, 1, report['seed'], not reasons, reasons, control, report, metrics,
                         clip_fields(report, path), who, build, shown)
        return write(out / job.id, dict(result, takeId=actor.id))

    return evaluate(observer, raw, filmed), evaluate(actor, pov, filmed['actorReport'])


def attempts(job: jobs.Job, raw: dict, entry: choreography.Entry, take: hidden_capture.HiddenTake, folder: Path, who: dict,
             build: dict, shown: dict, reset: Callable[[], object] | None = None, *, single_pass: bool = False) -> Receipt:
    """The control pass, then up to MAX_ATTEMPTS recorded attempts and the load retakes."""
    refused, control = check_control(job, raw, take, folder)
    if refused:
        return write(folder, receipt(job, 0, beats.human_seed(job.id, 0), False, refused, control, None, {}, {}, who, build, shown))
    result: Receipt = {}
    attempt: int = 0
    retakes: int = 0
    again: int = 0
    limit = 1 if single_pass else MAX_ATTEMPTS
    while attempt < limit:
        if reset is not None and (attempt or retakes):
            reset()
        attempt += 1
        name: str = f'attempt-{attempt}' if again == 0 else f'attempt-{attempt}-r{again}'
        try:
            report: dict = take.record(entry, job.skill, folder / name, attempt=attempt, take_id=job.id)
        except beats.BeatTimeout as timeout:
            # A beat that ran out of time is a bad take, not a broken lane: retake without relaunching the clients.
            result = receipt(job, attempt, beats.human_seed(job.id, attempt), False, ['beats: ' + str(timeout) + raised_at(timeout)], control, None, {}, {},
                             who, build, shown)
            continue
        failures, metrics = judge_attempt(job, raw, report, defer_rejected=single_pass or attempt < limit)
        loaded: bool = all(failure.startswith(DROPPED_FAILURE) for failure in failures) or \
            any(failure.startswith(PACE_FAILURE) for failure in failures)
        if failures and not single_pass and retakes < LOAD_RETAKES and loaded:
            host_settle()
            retakes += 1
            again += 1
            attempt -= 1
            continue
        again = 0
        if not failures:
            final: Path = folder / (job.id + '.mp4')
            encode.final(Path(report['path']), final)
            return write(folder, receipt(job, attempt, report['seed'], True, [], control, report, metrics, clip_fields(report, final),
                                         who, build, shown))
        result = receipt(job, attempt, report['seed'], False, failures, control, report, metrics,
                         clip_fields(report, Path(report['path'])), who, build, shown)
    return write(folder, result)
