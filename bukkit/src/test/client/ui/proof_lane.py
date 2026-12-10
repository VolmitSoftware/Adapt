"""Real-client lane of the live-instance proof harness: ledger ids of kind ui and every harness real-client entry, driven
on a hidden 26.1.2 client against a Paper 26.3 server of its own.

    python3 bukkit/src/test/client/ui/proof_lane.py --ids <file|a,b,c> [--ids-file <file>] [--run-id R] [--only-failed] [--force] [--server paper|folia]

Without --ids the lane takes every lane id of the ledger. An id already passed with an unchanged code hash is skipped
(every build/proof/results/*.json merged, latest finishedAt wins) unless --force; --only-failed keeps ids whose merged
status is fail or blocked. Results go to build/proof/results/<runId>-client.json after every id, per-id reports to
build/proof/reports/<runId>/<id>.json.

Surfaces: the modded client (native screens, key bindings, HUD, Masterwork page, item guards) runs on server
adapt-proof-ui-<epoch>-<pid>; ui:server-pack-menus runs a client without the Adapt mod that accepts the server pack, on
adapt-proof-ui-<epoch>-<pid>-pack; kind race ids (proof_race.py) run on adapt-proof-ui-<epoch>-<pid>-race, a Paper server or
with --server folia a Folia one, where only race ids run. Each server and client is deleted on exit, failure, SIGINT and SIGTERM; nothing whose
name lacks that prefix is touched. One client at a time (uiclient's machine lock), hidden, unfocused, muted.
"""
from __future__ import annotations

import os
import shutil
import sys

if sys.version_info < (3, 10):
    newer: str | None = next((found for found in map(shutil.which, ('python3.14', 'python3.13', 'python3.12', 'python3.11', 'python3.10')) if found), None)
    if newer is None:
        raise SystemExit('proof_lane.py needs Python 3.10 or newer')
    os.execv(newer, [newer, *sys.argv])

import argparse
import datetime
import hashlib
import json
import signal
import subprocess
import time
from pathlib import Path
from typing import Callable

HERE: Path = Path(__file__).resolve().parent
PROJECT: Path = HERE.parents[4]
for folder in (HERE, HERE.parent, HERE.parents[1] / 'demo'):
    if str(folder) not in sys.path:
        sys.path.insert(0, str(folder))

PREFIX: str = 'adapt-proof-ui-'
PLAN: Path = PROJECT / 'bukkit/src/test/gameplay/ledger-plan.mjs'
LANE_FILES: tuple[str, ...] = ('bukkit/src/test/client/ui/proof_lane.py', 'bukkit/src/test/client/ui/proof_cases.py',
                               'bukkit/src/test/client/ui/proof_bridge.py')
FIXTURE_JAR: Path = PROJECT / 'build/libs/AdaptGameplayFixture.jar'
SERVER_MC: str = '26.3'
CLIENT_MC: str = '26.1.2'


def ledger_path() -> Path:
    return Path(os.environ.get('ADAPT_PROOF_LEDGER') or PROJECT / 'build/proof/ledger.json')


def items_path() -> Path:
    return Path(os.environ.get('ADAPT_PROOF_ITEMS') or PROJECT / 'build/proof/items.json')


def results_dir() -> Path:
    return PROJECT / 'build/proof/results'


def report_name(identifier: str) -> str:
    return ''.join(character if character.isalnum() or character in '._-' else '_' for character in identifier)


def lane_entry(entry: dict) -> bool:
    """Exploit ids are proven by proof_modded_lane.py, whatever their harness. A mutation ability whose row needs an
    input the bot cannot send (proof_mutation_inputs.CASES) is a lane id whatever the ledger harness says."""
    import proof_cases
    import proof_mutation_inputs
    return entry.get('kind') != 'exploit' and (entry.get('kind') == 'ui' or entry.get('harness') == 'real-client'
                                               or entry.get('id') in proof_mutation_inputs.CASES or entry.get('id') in proof_cases.NATIVE_UPGRADES
                                               or entry.get('id') in proof_cases.CONTROLLED_SCENARIOS or entry.get('id') in proof_cases.GOLEM_WINDOW)


def finished_time(result: dict) -> float:
    value: object = result.get('finishedAt')
    if isinstance(value, (int, float)):
        return float(value) / 1000.0
    try:
        return datetime.datetime.fromisoformat(str(value).replace('Z', '+00:00')).timestamp()
    except ValueError:
        return float('-inf')


def merge_results(directory: Path) -> dict[str, dict]:
    """Every results file merged: id -> the result with the latest finishedAt (later files win ties, as ledger-plan.mjs)."""
    merged: dict[str, dict] = {}
    if not directory.is_dir():
        return merged
    for path in sorted(directory.glob('*.json')):
        try:
            parsed: object = json.loads(path.read_text())
        except (OSError, ValueError):
            continue
        for identifier, result in ((parsed or {}).get('results') or {}).items() if isinstance(parsed, dict) else []:
            current: dict | None = merged.get(identifier)
            if current is None or finished_time(result) >= finished_time(current):
                merged[identifier] = {**result, 'id': identifier, 'file': str(path)}
    return merged


def lane_results(directory: Path) -> dict[str, dict[str, dict]]:
    """Every result of every file by id and lane key ("<platform>/<lane>", platform "?" when unrecorded), latest finishedAt per key.
    A result without a lane takes the one its file's shard names (client, modded, else a bot shard)."""
    found: dict[str, dict[str, dict]] = {}
    if not directory.is_dir():
        return found
    for path in sorted(directory.glob('*.json')):
        try:
            parsed: object = json.loads(path.read_text())
        except (OSError, ValueError):
            continue
        if not isinstance(parsed, dict):
            continue
        shard: str = str(parsed.get('shard'))
        for identifier, result in (parsed.get('results') or {}).items():
            lane: str = result.get('lane') or (shard if shard in ('client', 'modded') else 'bot')
            key: str = f'{result.get("platform") or "?"}/{lane}'
            current: dict | None = found.setdefault(identifier, {}).get(key)
            if current is None or finished_time(result) >= finished_time(current):
                found[identifier][key] = {**result, 'id': identifier, 'lane': lane, 'platform': result.get('platform')}
    return found


def multi_lanes(ids: list[str]) -> dict[str, dict]:
    """The ids among `ids` needed on more than one platform or lane, as { id: { rule, lanes: [{lane, platform}] } }, from
    ledger-plan.mjs (the one place that defines them); empty without node."""
    if not (PLAN.is_file() and shutil.which('node')):
        return {}
    result = subprocess.run(['node', str(PLAN), 'lanes', *ids], capture_output=True, text=True, cwd=PROJECT, timeout=120)
    return json.loads(result.stdout.strip().splitlines()[-1]) if result.returncode == 0 and result.stdout.strip() else {}


def stands_for(result: dict, required: list[dict], current: dict) -> bool:
    """ledger-plan.mjs standsFor: a result stands for the current platform and lane; one with no platform only where the id needs a single platform on that lane."""
    if result.get('lane') != current['lane']:
        return False
    if result.get('platform'):
        return result['platform'] == (current.get('platform') or result['platform'])
    return sum(1 for item in required if item['lane'] == result['lane']) == 1


def lane_result(identifier: str, merged: dict[str, dict], current: dict | None, required: dict[str, dict] | None,
                laned: dict[str, dict[str, dict]] | None) -> dict:
    """The result select judges: the merged latest, or for an id needed on several platforms or lanes the latest one that ran on `current`."""
    if current is None or not required or identifier not in required:
        return merged.get(identifier) or {}
    here: list[dict] = [item for item in (laned or {}).get(identifier, {}).values() if stands_for(item, required[identifier]['lanes'], current)]
    return max(here, key=finished_time, default={})


def select(ids: list[str], ledger: dict[str, dict], merged: dict[str, dict], hashes: dict[str, str], only_failed: bool,
           force: bool, current: dict | None = None, required: dict[str, dict] | None = None,
           laned: dict[str, dict[str, dict]] | None = None) -> tuple[list[str], list[dict]]:
    run: list[str] = []
    skipped: list[dict] = []
    for identifier in dict.fromkeys(ids):
        result: dict = lane_result(identifier, merged, current, required, laned)
        if identifier not in ledger:
            skipped.append({'id': identifier, 'reason': 'not in ledger'})
        elif not lane_entry(ledger[identifier]):
            skipped.append({'id': identifier, 'reason': 'not a real-client lane id (kind ' + str(ledger[identifier].get('kind')) + ')'})
        elif only_failed and result.get('status') not in ('fail', 'blocked') and not (result.get('status') == 'pass' and not controlled(result)):
            skipped.append({'id': identifier, 'reason': 'only-failed: ' + str(result.get('status', 'never run'))})
        elif not force and result.get('status') == 'pass' and controlled(result) and result.get('code_hash') and result.get('code_hash') == hashes.get(identifier):
            skipped.append({'id': identifier, 'reason': 'pass, code unchanged'})
        else:
            run.append(identifier)
    return run, skipped


HASH_SCRIPT: str = '''
import { readFileSync } from 'node:fs'
const plan = await import(PLAN_URL)
const ids = JSON.parse(readFileSync(0, 'utf8'))
const hashes = await plan.hashAll(ids, plan.loadLedger(), { project: plan.PROJECT, items: plan.loadItems() })
console.log(JSON.stringify(Object.fromEntries(hashes)))
'''


def code_hashes(ids: list[str], ledger: dict[str, dict]) -> tuple[dict[str, str], str]:
    """Contract code hashes from ledger-plan.mjs (the same hashAll its `hash` command prints); without node or the
    module, a lane-local hash marked as such so it never matches a contract hash."""
    if PLAN.is_file() and shutil.which('node'):
        script: str = HASH_SCRIPT.replace('PLAN_URL', json.dumps(PLAN.as_uri()))
        result = subprocess.run(['node', '--input-type=module', '-e', script], input=json.dumps(ids),
                                capture_output=True, text=True, cwd=PROJECT, timeout=600)
        if result.returncode == 0 and result.stdout.strip():
            return json.loads(result.stdout.strip().splitlines()[-1]), 'ledger-plan.mjs'
    digest: hashlib._Hash = hashlib.sha256()
    for name in sorted(LANE_FILES):
        digest.update(name.encode() + b'\0' + (PROJECT / name).read_bytes())
    base: str = digest.hexdigest()
    return {identifier: hashlib.sha256((base + json.dumps(ledger.get(identifier), sort_keys=True)).encode()).hexdigest() for identifier in ids}, 'lane-fallback'


def write_atomic(path: Path, value: object) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    temporary: Path = path.with_name('.' + path.name + '.' + str(os.getpid()) + '.tmp')
    temporary.write_text(json.dumps(value, indent=1, default=str) + '\n')
    os.replace(temporary, path)


def read_ids(value: str) -> list[str]:
    path: Path = Path(value)
    if path.is_file():
        text: str = path.read_text().strip()
        if text.startswith('['):
            return [item if isinstance(item, str) else item['id'] for item in json.loads(text)]
        return [line.strip() for line in text.splitlines() if line.strip() and not line.strip().startswith('#')]
    return [part for part in value.split(',') if part]


class Recorder:
    """Writes the lane's results file after every id and one report per id."""

    def __init__(self, run_id: str, ledger: dict[str, dict], hashes: dict[str, str], hash_source: str) -> None:
        self.run_id: str = run_id
        self.ledger: dict[str, dict] = ledger
        self.hashes: dict[str, str] = hashes
        self.hash_source: str = hash_source
        self.file: Path = results_dir() / (run_id + '-client.json')
        self.reports: Path = PROJECT / 'build/proof/reports' / run_id
        self.document: dict = {'runId': run_id, 'shard': 'client', 'results': {}}
        self.lane: str = 'client'
        self.race_server: str = 'paper'

    def platform_of(self, identifier: str) -> str:
        """The server platform a client-lane id runs on: race ids on the race session's server, the rest on Paper."""
        import proof_race
        return self.race_server if proof_race.race_entry(self.ledger[identifier]) else 'paper'

    def report_dir(self, identifier: str) -> Path:
        folder: Path = self.reports / report_name(identifier)
        folder.mkdir(parents=True, exist_ok=True)
        return folder

    def record(self, identifier: str, result: dict, started: float, log: list[str],
               load5_started: float | None = None) -> dict:
        finished: str = datetime.datetime.now(datetime.timezone.utc).isoformat(timespec='milliseconds').replace('+00:00', 'Z')
        duration: int = int((time.monotonic() - started) * 1000)
        report: Path = self.reports / (report_name(identifier) + '.json')
        if load5_started is not None:
            load5: dict = {'start': load5_started, 'end': os.getloadavg()[1]}
            result = {**result, 'evidence': {**result.get('evidence', {}), 'load5': load5}}
            if result['status'] == 'pass' and max(load5.values()) > 40:
                result['status'] = 'fail'
                result['evidence']['reason'] = f'five-minute host load exceeded 40: {load5}'
        result = enforce_control(result)
        evidence: dict = result.get('evidence', {})
        write_atomic(report, {'id': identifier, 'kind': self.ledger[identifier].get('kind'), 'runId': self.run_id, 'shard': 'client',
                              'status': result['status'], 'platform': self.platform_of(identifier), 'lane': self.lane,
                              'code_hash': self.hashes.get(identifier), 'hashSource': self.hash_source,
                              'duration': duration, 'finishedAt': finished, 'entry': self.ledger[identifier], 'evidence': evidence, 'log': log})
        summary: dict = {'id': identifier, 'status': result['status'], 'platform': self.platform_of(identifier), 'lane': self.lane,
                         'evidence': brief(evidence), 'code_hash': self.hashes.get(identifier),
                         'report': str(report), 'duration': duration, 'finishedAt': finished}
        self.document['results'][identifier] = summary
        write_atomic(self.file, self.document)
        reason: str = '' if result['status'] == 'pass' else ': ' + str(evidence.get('reason') or evidence.get('error') or 'see report')[:240]
        print(f'[{result["status"].upper()}] {identifier}{reason} ({duration} ms)', flush=True)
        return summary


NO_CONTROL_REASON: str = 'no differing negative control (pass refused)'
SETUP_FAILED_REASON: str = 'control invalid: setup failed'
NO_DIFFERENCE_REASON: str = 'control invalid: no measured difference'


ABSENT: str = 'absent'


def unobserved(value: object) -> bool:
    return value is None or isinstance(value, BaseException) or (isinstance(value, dict) and 'error' in value)


def proves_absence(snapshot: object) -> bool:
    """A snapshot that proves an absent metric was really absent: it succeeded, is complete, and holds every field the
    case's setup required."""
    return isinstance(snapshot, dict) and snapshot.get('ok') is True and snapshot.get('complete') is True \
        and isinstance(snapshot.get('required'), list) and isinstance(snapshot.get('fields'), list) \
        and all(field in snapshot['fields'] for field in snapshot['required'])


def observed_side(control: dict, side: str) -> bool:
    """A side read from absence (the value 'absent', or listed in control['absent']) needs control['snapshots'][side] to prove it."""
    if unobserved(control.get(side)):
        return False
    absent: object = control.get('absent')
    inferred: bool = control.get(side) == ABSENT or (isinstance(absent, list) and side in absent)
    snapshots: object = control.get('snapshots')
    return not inferred or proves_absence(snapshots.get(side) if isinstance(snapshots, dict) else None)


def control_problem(control: object) -> str | None:
    """Why a negative control cannot back a pass, or None when it can: it ran, its setup completed, it names one measure,
    both sides observed a value of that measure, and the two values differ (differs is set and agrees with the values).
    Mirrors controlProblem in ledger-plan.mjs."""
    if not isinstance(control, dict) or control.get('ran') is not True:
        return NO_CONTROL_REASON
    if control.get('setupOk') is not True:
        return SETUP_FAILED_REASON
    measure: object = control.get('measure')
    if not isinstance(measure, str) or not measure or not observed_side(control, 'positive') or not observed_side(control, 'negative'):
        return NO_DIFFERENCE_REASON
    if control.get('differs') is not True or json.dumps(control['positive'], sort_keys=True, default=str) == json.dumps(control['negative'], sort_keys=True, default=str):
        return NO_DIFFERENCE_REASON
    return None


def controlled(result: dict) -> bool:
    """True when the result's evidence carries a valid negative control (control_problem)."""
    return control_problem((result.get('evidence') or {}).get('control')) is None


def enforce_control(result: dict) -> dict:
    """A pass stands only with a valid negative control; any other pass becomes a fail naming why."""
    if result.get('status') != 'pass':
        return result
    problem: str | None = control_problem((result.get('evidence') or {}).get('control'))
    if problem is None:
        return result
    evidence: dict = result.get('evidence') or {}
    return {**result, 'status': 'fail', 'evidence': {**evidence, 'reason': problem, 'refusedPass': True}}


def brief(evidence: dict) -> dict:
    """The results-file copy of the evidence: everything but the bulky UI dumps and command logs, which stay in the report."""
    return {key: value for key, value in evidence.items() if key not in ('ui', 'commands', 'ops', 'steps')}


def interrupt(signum: int, frame: object) -> None:
    raise KeyboardInterrupt('signal ' + str(signum))


def deop(server: Path) -> None:
    """The fixture's demo commands only act on an ordinary (non-operator) studio player."""
    (server / 'ops.json').write_text('[]\n')


def deployed_jars(server: Path, run_name: str) -> dict:
    import uiclient
    client: Path = uiclient.INSTANCES / (PREFIX + run_name) / 'mods'
    artifacts: dict = {}
    for role, path in (
        ('serverAdapt', server / 'plugins' / 'Adapt.jar'),
        ('serverFixture', server / 'plugins' / FIXTURE_JAR.name),
        ('clientAdapt', client / 'Adapt.jar'),
        ('clientBridge', client / 'AdaptUiBridge.jar'),
    ):
        if path.is_file():
            digest: str = hashlib.sha256(path.read_bytes()).hexdigest()
            artifacts[role] = {'bytes': path.stat().st_size, 'sha256': digest}
    return artifacts


def native_session(run_name: str, ids: list[str], ledger: dict[str, dict], recorder: Recorder, items: list[dict]) -> None:
    import proof_bridge as pb
    import proof_cases
    import uiclient
    target = uiclient.Target('fabric', CLIENT_MC, 'paper', SERVER_MC)
    with uiclient.launch(target, server_mods=[FIXTURE_JAR], prefix=PREFIX, run_name=run_name, options=pb.client_options(CLIENT_MC),
                         server_setup=deop) as session:
        session.wait_connected()
        time.sleep(3)
        rcon = pb.StudioRcon(session)
        with uiclient.machine_lock('multiplexor', 600):
            server: Path = Path(uiclient.Multiplexor('plugin', session.output).run('instance', 'path', PREFIX + run_name).splitlines()[-1])
        rcon.server_log = server / 'logs' / 'latest.log'
        actor: str = uiclient.PLAYER
        claimed: str = rcon.command('adaptqa demo studio-actor')
        if actor not in claimed:
            raise RuntimeError('the fixture did not claim ' + actor + ' as studio actor: ' + claimed)
        stage = pb.Stage(rcon, actor)
        stage.build()
        adapter = pb.DemoAdapter(session)
        artifacts: dict = deployed_jars(server, run_name)
        for identifier in ids:
            started: float = time.monotonic()
            load5: float = os.getloadavg()[1]
            log: list[str] = []
            rcon.history.clear()
            adapter.log.clear()
            context = proof_cases.CaseContext(session, adapter, rcon, stage, actor, recorder.report_dir(identifier), items, log.append)
            result: dict = proof_cases.run_case(context, ledger[identifier])
            result.setdefault('evidence', {}).update(clientSurface='native', deployedJars=artifacts)
            recorder.record(identifier, result, started, log, load5_started=load5)


def race_session(run_name: str, ids: list[str], ledger: dict[str, dict], recorder: Recorder, server: str) -> None:
    """The store race checks (proof_race.py, proof_race_regions.py): the modded client on a Paper or Folia 26.3 server of its own, without the
    demo stage, so a case may stop and restart the server."""
    import proof_bridge as pb
    import proof_cases
    import proof_race_regions
    import uiclient
    target = uiclient.Target('fabric', CLIENT_MC, server, SERVER_MC)
    with uiclient.launch(target, server_mods=[FIXTURE_JAR], prefix=PREFIX, run_name=run_name, options=pb.client_options(CLIENT_MC),
                         server_setup=deop) as session:
        session.wait_connected()
        time.sleep(3)
        rcon = pb.StudioRcon(session)
        with uiclient.machine_lock('multiplexor', 600):
            folder: Path = Path(uiclient.Multiplexor('plugin', session.output).run('instance', 'path', PREFIX + run_name).splitlines()[-1])
        rcon.server_log = folder / 'logs' / 'latest.log'
        artifacts: dict = deployed_jars(folder, run_name)
        for identifier in ids:
            started: float = time.monotonic()
            load5: float = os.getloadavg()[1]
            log: list[str] = []
            rcon.history.clear()
            context = proof_cases.CaseContext(session, pb.DemoAdapter(session), rcon, None, uiclient.PLAYER, recorder.report_dir(identifier),
                                              [], log.append, notes=[server])
            context.server_name = PREFIX + run_name
            context.server = folder
            result: dict = proof_race_regions.run(context, ledger[identifier], server)
            result['evidence'].update(server=server, clientSurface='native', deployedJars=artifacts)
            recorder.record(identifier, result, started, log, load5_started=load5)


def applied_packs(state: dict) -> list[str]:
    import uiclient
    if state.get('overlay') is not None:
        return []
    return sorted(name for name in state.get('resourcePacks', []) if uiclient.is_server_pack(name))


def pack_fonts(runs: list[dict]) -> list[str]:
    """Pack art includes private-use glyphs in the Adapt font, unlike an ordinary title with a skill symbol."""
    return sorted({str(run['font']) for run in runs if str(run.get('font', '')).startswith('adapt:')
                   and any(0xE000 <= ord(letter) <= 0xF8FF for letter in str(run.get('text', '')))})


class PackObservation:
    """Reads renderer witnesses from states already consumed by the case's existing client choreography."""

    def __init__(self, session: object) -> None:
        self.session = session
        self.start()

    def __getattr__(self, name: str) -> object:
        return getattr(self.session, name)

    def start(self) -> None:
        self.witnesses: dict = {}
        self.started_at_ms: float = time.time() * 1000

    def state(self) -> dict:
        state: dict = self.session.state()
        screen: dict = state.get('screen') or {}
        fonts: list[str] = pack_fonts(screen.get('titleRuns', []))
        if fonts:
            self.witnesses['menu'] = {'class': screen.get('class'), 'fonts': fonts, 'title': screen.get('title')}
        for event in state.get('events', {}).get('actionbar', []):
            if event.get('time', 0) < self.started_at_ms:
                continue
            fonts = pack_fonts(event.get('textRuns', []))
            if fonts:
                self.witnesses['hud'] = {'fonts': fonts, 'text': event.get('text'), 'tick': event.get('tick')}
        return state


def pack_verdict(identifier: str, result: dict, before: list[str], after: list[str], renderer: dict) -> dict:
    evidence: dict = {**result.get('evidence', {}), 'clientSurface': 'pack', 'packLoaded': bool(before and after),
                      'appliedPacks': {'before': before, 'after': after}, 'packRenderer': renderer}
    if result['status'] != 'pass':
        return {**result, 'evidence': evidence}
    required: str = 'hud' if identifier.startswith('ui:check:hud-') else 'menu'
    if not before or not after:
        return {'status': 'fail', 'evidence': {**evidence, 'reason': 'the server resource pack was not active before and after this case'}}
    if not renderer.get(required):
        return {'status': 'fail', 'evidence': {**evidence, 'reason': f'no Adapt pack {required} font was observed during this case'}}
    return {**result, 'evidence': evidence}


def pack_session(run_name: str, ids: list[str], ledger: dict[str, dict], recorder: Recorder, profile: str = 'pack',
                 items: list[dict] | None = None) -> None:
    """A client without the Adapt mod: profile 'pack' accepts the server pack, 'declined' (the chest surface) refuses it."""
    import acceptance
    import pack_scenarios
    import proof_bridge as pb
    import proof_cases
    import uiclient
    target = uiclient.Target('fabric', CLIENT_MC, 'paper', SERVER_MC)
    jar: Path = uiclient.adapt_plugin_jar(SERVER_MC)
    output: Path = recorder.report_dir(ids[0])
    (output / 'screenshots').mkdir(parents=True, exist_ok=True)
    with uiclient.launch(target, output=output / 'session', client_adapt=Path('none'), server_adapt=jar, server_mods=[FIXTURE_JAR],
                         prefix=PREFIX, run_name=run_name, server_setup=acceptance.adapt_setup()) as session:
        features = pack_scenarios.Features.of(jar)
        accepted: bool = acceptance.watch_join(session, profile, output, features.delivery)
        session.rcon('difficulty peaceful')
        with uiclient.machine_lock('multiplexor', 600):
            server: Path = Path(uiclient.Multiplexor('plugin', session.output).run('instance', 'path', PREFIX + run_name).splitlines()[-1])
        artifacts: dict = deployed_jars(server, run_name)
        observed = PackObservation(session)
        checks: list[str] = [identifier for identifier in ids if identifier.startswith(proof_cases.CHECK) or identifier in proof_cases.GOLEM_WINDOW]
        context: proof_cases.CaseContext | None = None
        if checks:
            rcon = pb.StudioRcon(observed)
            rcon.server_log = server / 'logs' / 'latest.log'
            stage = pb.Stage(rcon, uiclient.PLAYER)
            stage.build()
            context = proof_cases.CaseContext(observed, pb.DemoAdapter(observed), rcon, stage, uiclient.PLAYER, output, items or [],
                                              lambda line: None, notes=[profile])
        for identifier in ids:
            started: float = time.monotonic()
            load5: float = os.getloadavg()[1]
            before: list[str] = applied_packs(session.state())
            observed.start()
            is_check: bool = identifier in checks and context is not None
            if profile == 'pack' and not before:
                result = proof_cases.blocked('pack profile did not apply a server resource pack', packPromptAccepted=accepted)
            elif is_check:
                context.rcon.history.clear()
                context.adapter.log.clear()
                context.report_dir = recorder.report_dir(identifier)
                result = proof_cases.run_case(context, ledger[identifier])
            elif identifier == MASTERY_CARD:
                result = proof_cases.pack_mastery_buy(observed, recorder.report_dir(identifier), features, bool(before),
                                                      server, uiclient.PLAYER)
            else:
                result = proof_cases.pack_menus(observed, output, features, bool(before), server)
            result.setdefault('evidence', {})['deployedJars'] = artifacts
            if profile == 'pack':
                result = pack_verdict(identifier, result, before, applied_packs(session.state()), observed.witnesses)
            else:
                result['evidence']['clientSurface'] = 'chest'
            if identifier == MASTERY_CARD:
                result = combine_mastery(recorder, result)
            recorder.record(identifier, result, started, [], load5_started=load5)


MASTERY_CARD: str = 'ui:mastery-card-buy'


def combine_mastery(recorder: Recorder, pack: dict) -> dict:
    """ui:mastery-card-buy passes when the native buy (recorded first by the native session) and the pack half both do."""
    native: dict = {}
    summary: dict | None = recorder.document['results'].get(MASTERY_CARD)
    if summary is not None:
        try:
            native = json.loads(Path(summary['report']).read_text()).get('evidence', {})
        except (OSError, ValueError, KeyError):
            native = {}
    native_pass: bool = native.get('nativeBuy') == 'pass'
    evidence: dict = {'native': native, 'pack': pack['evidence'], 'nativeBuy': 'pass' if native_pass else 'not passed',
                      'packBuy': pack['status']}
    halves: list[dict] = [half for half in (native.get('control'), pack['evidence'].get('control')) if isinstance(half, dict)]
    if len(halves) == 2:
        evidence['control'] = {'ran': all(half.get('ran') is True for half in halves), 'setupOk': all(half.get('setupOk') is True for half in halves),
                               'measure': 'native: ' + str(halves[0].get('measure')) + '; pack: ' + str(halves[1].get('measure')),
                               'differs': all(half.get('differs') is True for half in halves),
                               'without': 'the purchase, on the native page and in the pack menu',
                               'positive': {'native': halves[0].get('positive'), 'pack': halves[1].get('positive')},
                               'negative': {'native': halves[0].get('negative'), 'pack': halves[1].get('negative')}}
    if pack['status'] == 'pass' and native_pass:
        return {'status': 'pass', 'evidence': evidence}
    reason: str = 'native half ' + ('passed' if native_pass else 'did not pass') + '; pack half ' + pack['status'] + \
        ('' if pack['status'] == 'pass' else ': ' + str(pack['evidence'].get('error', ''))[:300])
    return {'status': 'fail', 'evidence': {'error': reason, **evidence}}


def modded_session(run_name: str, ids: list[str], ledger: dict[str, dict], recorder: Recorder) -> None:
    """The same hidden Fabric client against the Adapt Fabric server, for engine features Paper leaves out."""
    import proof_bridge as pb
    import proof_modded
    import uiclient
    target = uiclient.Target('fabric', CLIENT_MC)
    with uiclient.launch(target, prefix=PREFIX, run_name=run_name, options=pb.client_options(CLIENT_MC)) as session:
        session.wait_connected()
        time.sleep(3)
        for identifier in ids:
            started: float = time.monotonic()
            context = proof_modded.ModdedContext(session, uiclient.PLAYER, recorder.report_dir(identifier), [])
            try:
                result: dict = proof_modded.CASES[identifier](context, ledger[identifier])
            except (AssertionError, RuntimeError, TimeoutError) as failure:
                result = {'status': 'fail', 'evidence': {'error': f'{type(failure).__name__}: {failure}'[:2000], 'commands': context.history[-20:]}}
            finally:
                try:
                    session.op('release')
                except (RuntimeError, OSError):
                    pass
            recorder.record(identifier, result, started, [])


BUILD_HINT: str = 'lockf -k <gradle-proof.lock> ./gradlew :bukkit:packedJar :bukkit:gameplayFixtureJar -x test'


def ensure_jars() -> None:
    """The lane never builds: a live run needs the server, fixture and client jars already in place."""
    import uiclient
    if not FIXTURE_JAR.is_file() or not list((PROJECT / 'build/libs').glob('Adapt v* [[]CraftBukkit] *.jar')):
        raise SystemExit('Missing build/libs jars; build them first: ' + BUILD_HINT)
    uiclient.adapt_mod_jar(uiclient.Target('fabric', CLIENT_MC))


class ProofSlot:
    """A machine-wide instance slot, the scheme of platform-run.sh acquire_proof_slot: mkdir <dir>/<1..max> with a pid
    file, a slot whose pid is dead is reclaimed, polled every few seconds, released on exit."""

    def __init__(self, folder: Path | None = None, limit: int | None = None, poll: float = 5.0) -> None:
        self.folder: Path = folder or Path(os.environ.get('ADAPT_PROOF_SLOTS') or Path(os.environ.get('TMPDIR', '/tmp')) / 'adapt-proof-slots')
        self.limit: int = limit or int(os.environ.get('ADAPT_PROOF_MAX_INSTANCES') or 12)
        self.poll: float = poll
        self.slot: Path | None = None

    @staticmethod
    def alive(pid: int) -> bool:
        try:
            os.kill(pid, 0)
        except ProcessLookupError:
            return False
        except PermissionError:
            return True
        return True

    def try_acquire(self) -> bool:
        self.folder.mkdir(parents=True, exist_ok=True)
        for index in range(1, self.limit + 1):
            candidate: Path = self.folder / str(index)
            try:
                candidate.mkdir()
            except FileExistsError:
                try:
                    owner: int = int((candidate / 'pid').read_text().strip())
                except (OSError, ValueError):
                    continue
                if not self.alive(owner):
                    shutil.rmtree(candidate, ignore_errors=True)
                continue
            (candidate / 'pid').write_text(str(os.getpid()))
            self.slot = candidate
            return True
        return False

    def acquire(self) -> 'ProofSlot':
        waited: float = 0.0
        while not self.try_acquire():
            time.sleep(self.poll)
            waited += self.poll
        print(f'Proof slot {self.slot.name} of {self.limit} after {waited:g} s', flush=True)
        return self

    def release(self) -> None:
        if self.slot is not None:
            try:
                owner: str = (self.slot / 'pid').read_text().strip()
            except OSError:
                owner = ''
            if owner == str(os.getpid()):
                shutil.rmtree(self.slot, ignore_errors=True)
            self.slot = None


CONSUMERS: tuple[str, ...] = ('plugin', 'fabric')


def leftover_servers(run_names: list[str]) -> list[str]:
    """Lane servers of this run still listed by the Multiplexor (exact names; nothing else is considered)."""
    import uiclient
    names: set[str] = {PREFIX + name for name in run_names}
    try:
        return [consumer + ' ' + name for consumer in CONSUMERS
                for name in uiclient.Multiplexor(consumer, Path(os.environ.get('TMPDIR', '/tmp'))).instances() if name.split()[0] in names]
    except (RuntimeError, OSError, subprocess.SubprocessError):
        return []


def sweep(run_names: list[str]) -> None:
    import uiclient
    for name in leftover_servers(run_names):
        consumer, server = name.split()[0], name.split()[1]
        if not server.startswith(PREFIX):
            continue
        mux = uiclient.Multiplexor(consumer, Path(os.environ.get('TMPDIR', '/tmp')))
        with uiclient.machine_lock('multiplexor', 600):
            try:
                mux.run('runtime', 'stop', server, '--graceful', timeout=180)
            except (RuntimeError, subprocess.SubprocessError):
                pass
            mux.run('instance', 'delete', server)
        print('Deleted leftover lane server ' + server, flush=True)


def main() -> int:
    signal.signal(signal.SIGTERM, interrupt)
    signal.signal(signal.SIGINT, interrupt)
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('--ids', default='', help='ids file (lines or JSON list) or comma-separated ids')
    parser.add_argument('--ids-file', default='')
    parser.add_argument('--run-id', default='')
    parser.add_argument('--only-failed', action='store_true')
    parser.add_argument('--force', action='store_true', help='run ids even when they passed with an unchanged hash')
    parser.add_argument('--plan', action='store_true', help='print what would run and exit without a client')
    parser.add_argument('--server', default='paper', choices=('paper', 'folia'), help='server of the race session (kind race ids); '
                        'with folia only race ids listing folia in platforms run')
    args = parser.parse_args()
    ledger: dict[str, dict] = {entry['id']: entry for entry in json.loads(ledger_path().read_text())}
    items_file: Path = items_path()
    items: list[dict] = json.loads(items_file.read_text()).get('items', []) if items_file.is_file() else []
    requested: list[str] = read_ids(args.ids) if args.ids else []
    requested += read_ids(args.ids_file) if args.ids_file else []
    if not requested:
        requested = [identifier for identifier, entry in ledger.items() if lane_entry(entry)]
    unknown: list[str] = [identifier for identifier in requested if identifier not in ledger]
    if unknown:
        raise SystemExit('Not in ledger: ' + ', '.join(unknown[:10]))
    hashes, hash_source = code_hashes(requested, ledger)
    run, skipped = select(requested, ledger, merge_results(results_dir()), hashes, args.only_failed, args.force,
                          {'platform': args.server, 'lane': 'client'}, multi_lanes(requested), lane_results(results_dir()))
    run_id: str = args.run_id or datetime.datetime.now(datetime.timezone.utc).strftime('%Y-%m-%dT%H-%M-%S-%fZ')
    import proof_cases
    import proof_race
    if args.server != 'paper':
        runs_here = lambda identifier: proof_race.race_entry(ledger[identifier]) and args.server in (ledger[identifier].get('platforms') or [])
        skipped += [{'id': identifier, 'reason': 'not a race id for ' + args.server} for identifier in run if not runs_here(identifier)]
        run = [identifier for identifier in run if runs_here(identifier)]
    groups: dict[str, list[str]] = {'none': [], 'native': [], 'pack': [], 'chest': [], 'modded': [], 'race': []}
    for identifier in run:
        groups[proof_race.SURFACE if proof_race.race_entry(ledger[identifier]) else proof_cases.surface(ledger[identifier])].append(identifier)
    if MASTERY_CARD in groups['native']:
        groups['pack'].append(MASTERY_CARD)
    print(f'Lane {run_id}: {len(requested)} requested, {len(run)} to run (native {len(groups["native"])}, pack {len(groups["pack"])}, '
          f'chest {len(groups["chest"])}, modded {len(groups["modded"])}, race {len(groups["race"])} on {args.server}, '
          f'blocked without a client {len(groups["none"])}), {len(skipped)} skipped; hashes from {hash_source}', flush=True)
    for item in skipped:
        print('  skip ' + item['id'] + ': ' + item['reason'], flush=True)
    if args.plan:
        for surface, members in groups.items():
            for identifier in members:
                print(f'  {surface} {identifier}', flush=True)
        return 0
    recorder = Recorder(run_id, ledger, hashes, hash_source)
    recorder.race_server = args.server
    for identifier in groups['none']:
        started: float = time.monotonic()
        recorder.record(identifier, proof_cases.run_case(None, ledger[identifier]), started, [])  # type: ignore[arg-type]
    epoch_pid: str = f'{int(time.time())}-{os.getpid()}'
    run_names: list[str] = [epoch_pid, epoch_pid + '-pack', epoch_pid + '-mod', epoch_pid + '-chest', epoch_pid + '-race']
    failed_session: bool = False
    try:
        if groups['native'] or groups['pack'] or groups['chest'] or groups['modded'] or groups['race']:
            ensure_jars()
        sessions: list[tuple[str, Callable[[], None]]] = []
        if groups['native']:
            sessions.append(('native', lambda: native_session(run_names[0], groups['native'], ledger, recorder, items)))
        if groups['pack']:
            sessions.append(('pack', lambda: pack_session(run_names[1], groups['pack'], ledger, recorder, 'pack', items)))
        if groups['chest']:
            sessions.append(('chest', lambda: pack_session(run_names[3], groups['chest'], ledger, recorder, 'declined', items)))
        if groups['modded']:
            sessions.append(('modded', lambda: modded_session(run_names[2], groups['modded'], ledger, recorder)))
        if groups['race']:
            sessions.append(('race', lambda: race_session(run_names[4], groups['race'], ledger, recorder, args.server)))
        for name, body in sessions:
            slot: ProofSlot = ProofSlot()
            try:
                slot.acquire()
                body()
            except KeyboardInterrupt:
                raise
            except Exception as failure:  # noqa: BLE001 - a broken session leaves its ids unreported, the next one still runs
                failed_session = True
                print(f'[HARNESS] {name} session failed: {type(failure).__name__}: {str(failure)[:1500]}', flush=True)
            finally:
                slot.release()
    finally:
        sweep(run_names)
    reached: dict = recorder.document['results']
    missing: list[str] = [identifier for identifier in run if identifier not in reached]
    counts: dict[str, int] = {status: sum(1 for result in reached.values() if result['status'] == status) for status in ('pass', 'fail', 'blocked')}
    print(f'Lane {run_id}: pass {counts["pass"]}, fail {counts["fail"]}, blocked {counts["blocked"]}, missing {len(missing)}; '
          f'results {recorder.file}', flush=True)
    return 1 if failed_session or missing or counts['fail'] else 0


if __name__ == '__main__':
    sys.exit(main())
