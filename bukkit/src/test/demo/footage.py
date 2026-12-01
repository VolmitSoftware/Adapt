"""Records ledger rows on one footage lane, end to end: stage, takes with assertions, observer export, encode, verify,
final storage under the bucket key layout, review frames and the ledger update.

    python3.14 bukkit/src/test/demo/footage.py --lane 1 --ids base:adapt:agility/air_dash,ui:mutate [--review <dir>] [--opponent]

Rows that need the opponent client record only with --opponent, on an offline stage with the actor's cached skin; the
other rows record only without it.

A row is skipped when its status is ready, uploaded or accepted at the current build commit. Every row ends as ready
(final stored, not uploaded), failed or untested, with the reason in the ledger.
"""
import argparse
import dataclasses
import json
import os
import shutil
import subprocess
import sys
import time
from dataclasses import dataclass
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import choreography
import contact_sheet
import encode
import export_phase
import finals
import ledger
import manifest
import media_verify
import record_phase
from studio import ROOT, CLIENT_VERSION, DISCOVERY_SKILL, SERVER_VERSION, LaneBusy, Studio, claim, lane_lock

SCENARIOS: Path = Path(__file__).resolve().parent / 'scenarios'
DONE: frozenset[str] = frozenset({'ready', 'uploaded', 'accepted'})
RETAKES: int = 3
MIN_CAPTURE_FPS: float = 25.0
MARKER: str = 'trigger'
REVIEW_FRAMES: int = 3
OPPONENT_REASON: str = 'needs the opponent stage'
ONLINE_REASON: str = 'needs the online stage'


@dataclass(frozen=True)
class Shot:
    row: str
    half: str
    skill: str
    entry: choreography.Entry
    observer: bool
    world: str = ''


def build_commit() -> str:
    return subprocess.run(['git', 'rev-parse', '--short=7', 'HEAD'], cwd=ROOT, capture_output=True, text=True, check=True).stdout.strip()


def tree_dirty() -> bool:
    return bool(subprocess.run(['git', 'status', '--porcelain', '--untracked-files=no'], cwd=ROOT, capture_output=True, text=True, check=True).stdout.strip())


def scenario_entry(identifier: str, body: dict) -> choreography.Entry:
    entry: choreography.Entry = choreography.build_entry(identifier, body, lambda: choreography.adaptation_skills(ROOT))
    return dataclasses.replace(entry, pov_capture=True)


TRY_DRAFTS_ENV: str = 'ADAPT_DEMO_TRY_DRAFTS'
READ_TRIES: int = 5


def scenario_file(path: Path) -> dict:
    """A scenario file's entries; a file saved while lanes run can be read half-written, so the read is retried."""
    for attempt in range(READ_TRIES):
        if not path.is_file():
            return {}
        try:
            return json.loads(path.read_text())
        except json.JSONDecodeError:
            time.sleep(0.5 * (attempt + 1))
    raise ValueError(str(path) + ' stays unreadable')


def ability_body(row: dict) -> dict | None:
    """The scenario of an ability row, `scenarios/abilities/<lead>.json` keyed `<partner>-<slot>`; None when unwritten
    or a draft. ADAPT_DEMO_TRY_DRAFTS lets footage_try run drafts as they stand; never set it on a recording lane."""
    scenario: dict = row.get('scenario') or {}
    path: Path = SCENARIOS / 'abilities' / (str(scenario.get('file')) + '.json')
    found: object = scenario_file(path).get(scenario.get('entry'))
    if not isinstance(found, dict):
        return None
    return found if not found.get('draft') or os.environ.get(TRY_DRAFTS_ENV) else None


def ability_problems(identifier: str, body: dict) -> list[str]:
    """What is malformed in an ability scenario, checked before any stage starts."""
    try:
        entry: choreography.Entry = scenario_entry(identifier, dict(body, claim=False))
    except (ValueError, KeyError, TypeError) as failure:
        return [str(failure)]
    problems: list[str] = choreography.validate({identifier: entry}, {identifier})
    problems.extend(choreography.world_problems(str(body.get('world', choreography.OVERWORLD))))
    if not any(beat.get('verb') == 'mark' and beat.get('name') == MARKER for beat in entry.beats):
        problems.append(identifier + ': no ' + MARKER + ' mark in beats')
    return problems


def shots_for(row: dict) -> list[Shot]:
    """The takes a ledger row needs, from its sheet entry or its scenario file; empty when none exists yet."""
    population: str = row['population']
    if population == 'base':
        scenario: dict | None = row.get('scenario')
        if not scenario:
            return []
        sheet: choreography.Sheet = choreography.load_skill(ROOT, scenario['sheet'])
        entry: choreography.Entry = sheet.entries[scenario['entry']]
        if entry.skip:
            return []
        return [Shot(row['id'], 'pov', scenario['sheet'], dataclasses.replace(entry, pov_capture=True), True)]
    if population == 'upgrade':
        upgrade: str = row['id'].split(':', 1)[1]
        path: Path = SCENARIOS / 'upgrades' / (upgrade.split(':', 1)[1].split('/')[0] + '.json')
        found: object = json.loads(path.read_text()).get(upgrade) if path.is_file() else None
        if not isinstance(found, dict):
            return []
        return [Shot(row['id'], 'pov', '', scenario_entry(upgrade, dict(found, claim=False)), True)]
    if population == 'ability':
        found: dict | None = ability_body(row)
        if found is None or ability_problems(row['adaptations'][0], found):
            return []
        return [Shot(row['id'], 'pov', '', scenario_entry(row['adaptations'][0], dict(found, claim=False)), False,
                     str(found.get('world', choreography.OVERWORLD)))]
    if population == 'ui':
        path = SCENARIOS / 'ui' / (row['id'].split(':', 1)[1] + '.json')
        if not path.is_file():
            return []
        return [Shot(row['id'], 'pov', '', scenario_entry('ui-' + row['id'].split(':', 1)[1], dict(json.loads(path.read_text()), claim=False)), False)]
    return []


def missing_reason(row: dict) -> str:
    if row['population'] == 'ability':
        found: dict | None = ability_body(row)
        if found is not None:
            return 'scenario problems: ' + '; '.join(ability_problems(row['adaptations'][0], found))[:400]
    return 'no scenario written yet'


def take_key(shot: Shot) -> str:
    return shot.entry.id


def r2_key(template: str, commit: str) -> str:
    return template.replace('{commit}', commit)


def live_file(output: Path, take: manifest.Take) -> Path:
    return manifest.live_pov_path(output, take.id)


OBSERVER_MOTION_FLOOR: float = 0.01


def check(clip: Path, expected: float, *, live_fps: float | None = None, motion_floor: float = media_verify.MOTION_FLOOR) -> media_verify.Verdict:
    verdict: media_verify.Verdict = media_verify.verify(clip, expected, motion_floor=motion_floor)
    if live_fps is not None and live_fps < MIN_CAPTURE_FPS:
        return dataclasses.replace(verdict, ok=False, reasons=verdict.reasons + ['capture ' + format(live_fps, '.1f') + ' fps below ' + format(MIN_CAPTURE_FPS, 'g')])
    return verdict


def review(clip: Path, folder: Path | None, name: str, marker: float | None) -> None:
    if folder is None:
        return
    folder.mkdir(parents=True, exist_ok=True)
    shutil.copy2(clip, folder / (name + clip.suffix))
    contact_sheet.contact_sheet(clip, marker, folder / (name + '-sheet.png'))
    for index, frame in enumerate(contact_sheet.review_frames(clip, REVIEW_FRAMES, folder / (name + '-frames')), start=1):
        frame.rename(folder / (name + '-frame' + str(index) + '.png'))
    shutil.rmtree(folder / (name + '-frames'), ignore_errors=True)


def slug(row_id: str) -> str:
    return row_id.replace(':', '_').replace('/', '_')


def discard(stored: list[dict], reason: str) -> dict:
    """Removes the finals this attempt stored before a later angle failed; they were never uploaded."""
    for final in stored:
        Path(final['path']).unlink(missing_ok=True)
    return {'status': 'failed', 'reason': reason}


def drop_raw(own: list[manifest.Take], output: Path, work: Path) -> None:
    """Deletes the raw captures, observer exports and replays of a row once it is finished either way."""
    for take in own:
        live_file(output, take).unlink(missing_ok=True)
        live_file(output, take).with_name(live_file(output, take).name + '.log').unlink(missing_ok=True)
        (output / 'intermediate' / (manifest.file_stem(take.id) + '-observer.mp4')).unlink(missing_ok=True)
        if take.replay:
            Path(take.replay).unlink(missing_ok=True)
    shutil.rmtree(work, ignore_errors=True)


def finish_row(row: dict, takes: dict[str, manifest.Take], shots: list[Shot], output: Path, commit: str, ffmpeg: Path, ffprobe: Path,
               review_folder: Path | None) -> dict:
    """Encodes, verifies and stores the finals of one row; returns the ledger fields."""
    own: list[manifest.Take] = [takes[take_key(shot)] for shot in shots if take_key(shot) in takes]
    if len(own) != len(shots) or any(take.status != 'recorded' for take in own):
        reasons: list[str] = [take.id + ': ' + take.evidence_detail for take in own if take.status != 'recorded']
        return {'status': 'failed', 'reason': '; '.join(reasons) or 'take missing'}
    work: Path = output / 'final-work'
    work.mkdir(parents=True, exist_ok=True)
    if row.get('status') not in ('uploaded', 'accepted'):
        for template in row['r2_keys']:
            (finals.finals_root() / r2_key(template, commit)).unlink(missing_ok=True)
    stored: list[dict] = []
    expected: float = float(row.get('expected_seconds') or 12.0)
    take: manifest.Take = own[0]
    angles: list[str] = ['pov', 'observer'] if shots[0].observer else ['pov']
    for angle, template in zip(angles, row['r2_keys']):
        target: Path = work / (slug(row['id']) + '-' + angle + '.webm')
        source: Path = live_file(output, take) if angle == 'pov' else output / 'intermediate' / (manifest.file_stem(take.id) + '-observer.mp4')
        encode.encode_within(ffmpeg, source, target, False, export_phase.LIVE_TRIM_SECONDS if angle == 'pov' else 0.0)
        verdict: media_verify.Verdict = check(target, expected, live_fps=take.capture_fps if angle == 'pov' else None,
                                              motion_floor=media_verify.MOTION_FLOOR if angle == 'pov' else OBSERVER_MOTION_FLOOR)
        if not verdict.ok:
            return discard(stored, angle + ' clip: ' + '; '.join(verdict.reasons))
        stored.append(finals.store(target, r2_key(template, commit)))
        review(target, review_folder, slug(row['id']) + '-' + angle, None)
    drop_raw(own, output, work)
    return {'status': 'ready', 'reason': None, 'finals': stored,
            'assertion_result': {take.id: take.assertion_lines for take in own}}


@dataclass(frozen=True)
class Stage:
    """What a burner server must offer a batch: the batch skill (Discovery stays on only for its own batch), the world
    and the extra plugins (Gloss for Insight)."""
    skill: str
    world: str
    plugins: tuple[str, ...]


class FocusViolation(RuntimeError):
    pass


def needs_discovery(entry: choreography.Entry) -> bool:
    """Whether a scenario grants a Discovery skill or adaptation, which only a Discovery stage has switched on."""
    return any(('claim-skill ' + DISCOVERY_SKILL + ' ') in grant or ('adapt:' + DISCOVERY_SKILL + '/') in grant for grant in entry.grants)


def stage_for(shots: list[Shot]) -> Stage:
    worlds: set[str] = {shot.world or (choreography.load_skill(ROOT, shot.skill).world if shot.skill else choreography.OVERWORLD) for shot in shots}
    if len(worlds) != 1:
        raise ValueError('One batch plays on one world; these rows need ' + ', '.join(sorted(worlds)))
    skills: set[str] = {shot.skill for shot in shots if shot.skill}
    if not skills and all(shot.entry.id.startswith('adapt:' + DISCOVERY_SKILL + '/') or needs_discovery(shot.entry) for shot in shots):
        skills = {DISCOVERY_SKILL}
    plugins: tuple[str, ...] = tuple(sorted({plugin for shot in shots for plugin in shot.entry.plugins}))
    return Stage(skills.pop() if len(skills) == 1 else 'footage', worlds.pop(), plugins)


def opponent_rows(rows: list[dict]) -> set[str]:
    """The ids of the base rows whose sheet entry, and the claimable ability rows whose scenario, needs the opponent
    client; each sheet is read once."""
    sheets: dict[str, choreography.Sheet] = {}
    found: set[str] = set()
    for row in rows:
        scenario: dict | None = row.get('scenario')
        if row.get('population') == 'ability':
            body: dict | None = ability_body(row) if row.get('status') in ('pending', 'failed') else None
            if body is not None and body.get('opponent') is True:
                found.add(row['id'])
            continue
        if row.get('population') != 'base' or not scenario:
            continue
        if scenario['sheet'] not in sheets:
            sheets[scenario['sheet']] = choreography.load_skill(ROOT, scenario['sheet'])
        entry: choreography.Entry | None = sheets[scenario['sheet']].entries.get(scenario['entry'])
        if entry is not None and entry.opponent:
            found.add(row['id'])
    return found


def runnable_rows(book: ledger.Ledger, rows: list[dict], opponent: bool = False) -> tuple[list[dict], dict[str, list[Shot]]]:
    """The rows that have a scenario with assertions and fit this stage: opponent rows on an opponent stage, the rest
    on an online stage. Rows without a scenario or assertion are marked untested, rows of the other stage pending."""
    plan: dict[str, list[Shot]] = {row['id']: shots_for(row) for row in rows}
    runnable: list[dict] = []
    for row in rows:
        shots: list[Shot] = plan[row['id']]
        if not shots:
            book.update(row['id'], status='untested', reason=missing_reason(row))
        elif not all(shot.entry.assertions for shot in shots):
            book.update(row['id'], status='untested', reason='scenario has no assertion')
        elif any(shot.entry.opponent for shot in shots) != opponent:
            book.update(row['id'], status='pending', reason=ONLINE_REASON if opponent else OPPONENT_REASON)
        else:
            runnable.append(row)
    return runnable, plan


def record_rows(studio: Studio, book: ledger.Ledger, rows: list[dict], plan: dict[str, list[Shot]], output: Path, review_folder: Path | None) -> list[str]:
    """Records, exports, encodes and stores a batch on a staged lane; returns the ids that failed. The client is left
    connected to the stage. Raises FocusViolation when a lane window took the desktop focus."""
    commit: str = build_commit()
    dirty: bool = tree_dirty()
    ffmpeg: Path = Path(shutil.which('ffmpeg') or 'ffmpeg')
    ffprobe: Path = Path(shutil.which('ffprobe') or 'ffprobe')
    shots: list[Shot] = [shot for row in rows for shot in plan[row['id']]]
    takes: dict[str, manifest.Take] = {}
    timings: dict[str, float] = {}
    studio.await_tps()
    for row in rows:
        book.update(row['id'], status='recording', build_commit=commit, mc_client=CLIENT_VERSION, mc_server=SERVER_VERSION)
    for shot in shots:
        begun: float = time.monotonic()
        take: manifest.Take = record_phase.shoot(studio, shot.entry, shot.skill, RETAKES, output, ffmpeg)
        takes[take_key(shot)] = take
        timings[take_key(shot)] = time.monotonic() - begun
        print(record_phase.LABELS[take.status] + shot.row + ' ' + shot.half + ' ' + take.evidence_detail + ' (takes=' + str(take.takes) + ')', flush=True)
        studio.check_focus()
    exported: bool = False
    studio.close_screens()
    for shot in shots:
        take = takes[take_key(shot)]
        if shot.observer and take.status == 'recorded':
            begun = time.monotonic()
            exported = True
            try:
                export_phase.export_one(studio, take, 'observer', output / 'intermediate' / (manifest.file_stem(take.id) + '-observer.mp4'), False)
            except (RuntimeError, OSError) as failure:
                takes[take_key(shot)] = dataclasses.replace(take, status='failed', evidence_detail='observer export: ' + str(failure))
                export_phase.close_replay(studio.bridge)
            timings[take_key(shot) + ' observer'] = time.monotonic() - begun
            studio.check_focus()
    if exported:
        studio.reconnect()
    failed: list[str] = []
    for row in rows:
        begun = time.monotonic()
        try:
            fields: dict = finish_row(row, takes, plan[row['id']], output, commit, ffmpeg, ffprobe, review_folder)
            if fields.get('status') != 'ready':
                drop_raw([takes[take_key(shot)] for shot in plan[row['id']] if take_key(shot) in takes], output, output / 'final-work')
        except (RuntimeError, OSError, ValueError) as failure:
            fields = {'status': 'failed', 'reason': 'finish: ' + str(failure)}
        own: list[str] = [take_key(shot) for shot in plan[row['id']]]
        kept: dict[str, float] = {key: round(value, 1) for key, value in timings.items() if key.split(' observer')[0] in own}
        kept['finish'] = round(time.monotonic() - begun, 1)
        book.update(row['id'], attempts=int(row.get('attempts') or 0) + 1, timings=kept, dirty_tree=dirty, lane=None, **fields)
        print(('[READY] ' if fields['status'] == 'ready' else '[FAILED] ') + row['id'] + ('' if fields['status'] == 'ready' else ' ' + str(fields['reason'])),
              flush=True)
        if fields['status'] != 'ready':
            failed.append(row['id'])
    return failed


def run(args: argparse.Namespace) -> int:
    book: ledger.Ledger = ledger.Ledger(Path(args.ledger))
    rows: dict[str, dict] = book.rows()
    commit: str = build_commit()
    selected: list[dict] = []
    for identifier in [item for item in args.ids.split(',') if item]:
        row: dict | None = rows.get(identifier)
        if row is None:
            print('unknown row ' + identifier, file=sys.stderr)
            return 2
        if row.get('status') in DONE and row.get('build_commit') == commit:
            print('[SKIP] ' + identifier + ' is ' + str(row['status']) + ' at ' + commit, flush=True)
            continue
        selected.append(row)
    runnable, plan = runnable_rows(book, selected, args.opponent)
    if not runnable:
        return 0
    stage: Stage = stage_for([shot for row in runnable for shot in plan[row['id']]])
    output: Path = (ROOT / 'build' / 'demo' / 'footage' / ('lane-' + str(args.lane))).resolve()
    output.mkdir(parents=True, exist_ok=True)
    studio: Studio = Studio(output, args.skip_build, args.lane)
    failed: list[str] = []
    try:
        studio.start(stage.skill, opponent=args.opponent, world=stage.world, plugins=stage.plugins)
        failed = record_rows(studio, book, runnable, plan, output, Path(args.review).expanduser() if args.review else None)
    finally:
        cleanup: list[str] = studio.stop()
        for error in cleanup:
            print('[CLEANUP] ' + error, file=sys.stderr, flush=True)
    print('finals: ' + str(finals.finals_root()) + ' (' + format(finals.du() / 1e6, '.1f') + ' MB)')
    print('failed: ' + (', '.join(failed) if failed else 'none'))
    return 1 if failed or cleanup else 0


def main() -> int:
    parser: argparse.ArgumentParser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('--lane', type=int, default=1)
    parser.add_argument('--ids', required=True, help='comma list of ledger row ids')
    parser.add_argument('--ledger', default=str(ledger.default_ledger()), help='default: $' + ledger.LEDGER_ENV + ' or build/demo/ledger/manifest.jsonl')
    parser.add_argument('--review', default='')
    parser.add_argument('--skip-build', action='store_true')
    parser.add_argument('--opponent', action='store_true', help='record only the rows that need the opponent client, on an offline stage')
    args: argparse.Namespace = parser.parse_args()
    try:
        with claim(lane_lock(args.lane), 'Lane ' + str(args.lane)):
            return run(args)
    except LaneBusy as busy:
        print(str(busy))
        return 2


if __name__ == '__main__':
    sys.exit(main())
