"""Modded lane of the live-instance proof harness: exploit ledger ids that only exist on a mod loader, or that need a
modified client or a hard server kill, proven on a Fabric server with a hidden modded client.

    python3 bukkit/src/test/client/ui/proof_modded_lane.py [--ids <file|a,b,c>] [--only-failed] [--force] [--run-id R] [--plan]

Without --ids the lane takes every id it owns: exploit ids (ledger-cases-exploit.mjs MODDED_LANE, or ledger harness
modded), absence ids whose ledger-absence-cases.json row has lane modded (proof_modded_absence.py) and item-interaction
ids of items that exist only where declared content does (proof_modded_items.py: Mixed Splash). Any exploit id is
accepted; one without a case here is recorded blocked. An id already passed with an unchanged code hash
is skipped (every build/proof/results/*.json merged, latest finishedAt wins) unless --force; --only-failed keeps ids
whose merged status is fail or blocked. Results go to build/proof/results/<runId>-modded.json after every id, per-id
reports to build/proof/reports/<runId>/<id>.json.

Fabric server and client run the same Minecraft version (ViaBackwards is Bukkit only): 26.1.2, the newest version the
hidden client bridge targets, for exploit ids and the reference read of absence ids, then one server per gated version
of the absence ids (1.21.1, 1.20.1), one after another and never two at once. The server is adapt-proof-mod-<epoch>-
<pid>, holds one proof slot, and is deleted with the client on exit, failure, SIGINT and SIGTERM; nothing whose name
lacks that prefix is touched. One client at a time (uiclient's machine lock), hidden, unfocused, muted.
"""
from __future__ import annotations

import os
import shutil
import sys

if sys.version_info < (3, 10):
    newer: str | None = next((found for found in map(shutil.which, ('python3.14', 'python3.13', 'python3.12', 'python3.11', 'python3.10')) if found), None)
    if newer is None:
        raise SystemExit('proof_modded_lane.py needs Python 3.10 or newer')
    os.execv(newer, [newer, *sys.argv])

import argparse
import datetime
import json
import signal
import time
from pathlib import Path

HERE: Path = Path(__file__).resolve().parent
if str(HERE) not in sys.path:
    sys.path.insert(0, str(HERE))

import proof_lane  # noqa: E402
from proof_lane import ProofSlot, code_hashes, merge_results, read_ids, report_name, results_dir, write_atomic  # noqa: E402

PROJECT: Path = proof_lane.PROJECT
PREFIX: str = 'adapt-proof-mod-'
MINECRAFT: str = '26.1.2'
SHARD: str = 'modded'
LOADER: str = 'fabric'


def owned(entry: dict) -> bool:
    import proof_modded_absence
    import proof_modded_exploits
    import proof_modded_items
    if proof_modded_absence.owned(entry) or proof_modded_items.owned(entry):
        return True
    return entry.get('kind') == 'exploit' and (finding(entry) in proof_modded_exploits.LANE or entry.get('harness') == 'modded')


def claimable(entry: dict) -> bool:
    """Ids this lane can record: any exploit id, absence ids of a modded row and item ids of modded-only items."""
    import proof_modded_absence
    import proof_modded_items
    return entry.get('kind') == 'exploit' or proof_modded_absence.owned(entry) or proof_modded_items.owned(entry)


def finding(entry: dict) -> str:
    return str(entry.get('id', '')).removeprefix('exploit:')


def select(ids: list[str], ledger: dict[str, dict], merged: dict[str, dict], hashes: dict[str, str], only_failed: bool,
           force: bool, current: dict | None = None, required: dict[str, dict] | None = None,
           laned: dict[str, dict[str, dict]] | None = None) -> tuple[list[str], list[dict]]:
    """The ledger-plan.mjs skip rule: pass with an unchanged hash is skipped, --only-failed keeps fail and blocked, anything
    this lane cannot record (claimable) is refused."""
    run: list[str] = []
    skipped: list[dict] = []
    for identifier in dict.fromkeys(ids):
        result: dict = proof_lane.lane_result(identifier, merged, current, required, laned)
        if identifier not in ledger:
            skipped.append({'id': identifier, 'reason': 'not in ledger'})
        elif not claimable(ledger[identifier]):
            skipped.append({'id': identifier, 'reason': 'not a modded lane id (kind ' + str(ledger[identifier].get('kind')) + ')'})
        elif only_failed and result.get('status') not in ('fail', 'blocked') and not (result.get('status') == 'pass' and not proof_lane.controlled(result)):
            skipped.append({'id': identifier, 'reason': 'only-failed: ' + str(result.get('status', 'never run'))})
        elif not force and result.get('status') == 'pass' and proof_lane.controlled(result) and result.get('code_hash') and result.get('code_hash') == hashes.get(identifier):
            skipped.append({'id': identifier, 'reason': 'pass, code unchanged'})
        else:
            run.append(identifier)
    return run, skipped


class Recorder(proof_lane.Recorder):
    """proof_lane's recorder writing <runId>-modded.json."""

    def __init__(self, run_id: str, ledger: dict[str, dict], hashes: dict[str, str], hash_source: str) -> None:
        super().__init__(run_id, ledger, hashes, hash_source)
        self.file = results_dir() / (run_id + '-' + SHARD + '.json')
        self.document = {'runId': run_id, 'shard': SHARD, 'results': {}}
        self.lane = SHARD

    def platform_of(self, identifier: str) -> str:
        return LOADER


def interrupt(signum: int, frame: object) -> None:
    raise KeyboardInterrupt('signal ' + str(signum))


def jars(minecraft: str = MINECRAFT, fixture_needed: bool = True) -> tuple[Path, Path | None]:
    """The Adapt Fabric mod and, when the session runs exploit cases, the Fabric gameplay fixture, as built; the lane never
    builds."""
    import uiclient
    mod: Path = uiclient.adapt_mod_jar(uiclient.Target('fabric', minecraft))
    if not fixture_needed:
        return mod, None
    fixture: Path = PROJECT / 'adapters/fabric/build' / minecraft / 'gameplay/AdaptGameplayFixture.jar'
    if not fixture.is_file():
        raise SystemExit('Missing ' + str(fixture) + '; build once: lockf -k <gradle-proof.lock> ./gradlew -p adapters/fabric '
                         f'-PminecraftVersion={minecraft} assemble gameplayFixtureJar -x test')
    return mod, fixture


def plan_sessions(ids: list[str], ledger: dict[str, dict], rows: dict[str, dict]) -> list[dict]:
    """One session per Minecraft version, in run order: the 26.1.2 session first (exploit ids and every absence row's
    reference read), then each gated version newest first. Each: {minecraft, exploits, items, references, gated}."""
    import proof_modded_absence as absence
    import proof_modded_items
    sessions: dict[str, dict] = {}

    def at(version: str) -> dict:
        return sessions.setdefault(version, {'minecraft': version, 'exploits': [], 'items': [], 'references': [], 'gated': []})

    for identifier in ids:
        row: dict | None = absence.row_of(identifier, rows)
        if row is None and proof_modded_items.owned(ledger.get(identifier) or {}):
            at(MINECRAFT)['items'].append(identifier)
            continue
        if row is None:
            at(MINECRAFT)['exploits'].append(identifier)
            continue
        at(row['reference'])['references'].append(identifier)
        for version in absence.versions_of(row):
            at(version)['gated'].append(identifier)

    def order(version: str) -> tuple[int, list[int]]:
        return (0 if version == MINECRAFT else 1, [-int(part) for part in version.split('.') if part.isdigit()])

    return [sessions[version] for version in sorted(sessions, key=order)]


def session(run_name: str, work: dict, ledger: dict[str, dict], rows: dict[str, dict], recorder: Recorder,
            references: dict[str, dict]) -> None:
    import proof_bridge as pb
    import proof_modded_absence as absence
    import proof_modded_exploits as cases
    import proof_modded_items as items
    import uiclient
    minecraft: str = work['minecraft']
    exploits: list[str] = work['exploits']
    mod, fixture = jars(minecraft, fixture_needed=bool(exploits))
    target = uiclient.Target('fabric', minecraft)
    setup = cases.prepare_server if exploits else None
    with uiclient.launch(target, client_adapt=mod, server_adapt=mod, server_mods=[fixture] if fixture else [], prefix=PREFIX,
                         run_name=run_name, options=pb.client_options(minecraft), server_setup=setup) as live:
        live.wait_connected()
        time.sleep(3)
        live.rcon('list')
        with uiclient.machine_lock('multiplexor', 600):
            server: Path = Path(uiclient.Multiplexor('fabric', live.output).run('instance', 'path', PREFIX + run_name).splitlines()[-1])
        for identifier in sorted(exploits, key=lambda name: cases.ORDER.index(finding(ledger[name])) if finding(ledger[name]) in cases.ORDER else -1):
            started: float = time.monotonic()
            context = cases.Context(live, uiclient.PLAYER, recorder.report_dir(identifier), server, PREFIX + run_name)
            result: dict = cases.run(context, ledger[identifier])
            recorder.record(identifier, result, started, context.log)
        for identifier in sorted(work.get('items', []), key=lambda name: list(items.CASES).index(items.interaction(ledger[name])) if items.interaction(ledger[name]) in items.CASES else -1):
            started = time.monotonic()
            context = cases.Context(live, uiclient.PLAYER, recorder.report_dir(identifier), server, PREFIX + run_name)
            cases.setup(context)
            result = items.run(context, ledger[identifier])
            recorder.record(identifier, result, started, context.log)
        if work['references']:
            reader = absence.Reader(live, uiclient.PLAYER, server)
            read: dict[str, dict] = absence.read_all(reader, {identifier: rows[identifier] for identifier in work['references']})
            references.update(read)
            print(f'Modded lane: reference read on {minecraft} for {len(read)} absence ids', flush=True)
        if work['gated']:
            reader = absence.Reader(live, uiclient.PLAYER, server)
            started = time.monotonic()
            read = absence.read_all(reader, {identifier: rows[identifier] for identifier in work['gated']})
            for identifier in work['gated']:
                result = absence.verdict(rows[identifier], minecraft, read[identifier], references.get(identifier))
                result['evidence']['surface'] = f'hidden {minecraft} Fabric client with Adapt on an Adapt Fabric {minecraft} server'
                result['evidence']['commands'] = reader.history[-40:]
                recorder.record(identifier, result, started, [])
                started = time.monotonic()


def main() -> int:
    signal.signal(signal.SIGTERM, interrupt)
    signal.signal(signal.SIGINT, interrupt)
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('--ids', default='', help='ids file (lines or JSON list) or comma-separated ids')
    parser.add_argument('--run-id', default='')
    parser.add_argument('--only-failed', action='store_true')
    parser.add_argument('--force', action='store_true', help='run ids even when they passed with an unchanged hash')
    parser.add_argument('--plan', action='store_true', help='print what would run and exit without a server')
    args = parser.parse_args()
    import proof_modded_absence as absence
    import proof_modded_exploits as cases
    ledger: dict[str, dict] = {entry['id']: entry for entry in json.loads(proof_lane.ledger_path().read_text())}
    rows: dict[str, dict] = absence.table()
    requested: list[str] = read_ids(args.ids) if args.ids else [identifier for identifier, entry in ledger.items() if owned(entry)]
    unknown: list[str] = [identifier for identifier in requested if identifier not in ledger]
    if unknown:
        raise SystemExit('Not in ledger: ' + ', '.join(unknown[:10]))
    hashes, hash_source = code_hashes(requested, ledger)
    run, skipped = select(requested, ledger, merge_results(results_dir()), hashes, args.only_failed, args.force,
                          {'platform': LOADER, 'lane': SHARD}, proof_lane.multi_lanes(requested), proof_lane.lane_results(results_dir()))
    run_id: str = args.run_id or datetime.datetime.now(datetime.timezone.utc).strftime('%Y-%m-%dT%H-%M-%S-%fZ')
    problems: dict[str, list[str]] = {identifier: absence.row_problems(absence.row_of(identifier, rows)) for identifier in run
                                      if absence.is_absence(ledger[identifier])}
    import proof_modded_items as items
    live: list[str] = [identifier for identifier in run if identifier in problems and not problems[identifier]
                       or identifier not in problems and (cases.live(ledger[identifier]) or items.live(ledger[identifier]))]
    offline: list[str] = [identifier for identifier in run if identifier not in live]
    print(f'Modded lane {run_id}: {len(requested)} requested, {len(live)} live, {len(offline)} blocked without a server, '
          f'{len(skipped)} skipped; hashes from {hash_source}', flush=True)
    for item in skipped:
        print('  skip ' + item['id'] + ': ' + item['reason'], flush=True)
    if args.plan:
        for identifier in live:
            print('  live ' + identifier, flush=True)
        for identifier in offline:
            reason: str = 'absence row: ' + '; '.join(problems[identifier]) if identifier in problems else cases.blocked_reason(ledger[identifier])
            print('  blocked ' + identifier + ': ' + reason, flush=True)
        for work in plan_sessions(live, ledger, rows):
            print(f'  session {work["minecraft"]}: {len(work["exploits"])} exploit, {len(work["items"])} item, {len(work["references"])} reference, '
                  f'{len(work["gated"])} gated', flush=True)
        return 0
    recorder = Recorder(run_id, ledger, hashes, hash_source)
    for identifier in offline:
        if identifier in problems:
            recorder.record(identifier, {'status': 'fail', 'evidence': {'reason': 'absence row: ' + '; '.join(problems[identifier])}}, time.monotonic(), [])
        else:
            recorder.record(identifier, cases.run(None, ledger[identifier]), time.monotonic(), [])
    failed_session: bool = False
    if live:
        slot = ProofSlot()
        references: dict[str, dict] = {}
        try:
            slot.acquire()
            for work in plan_sessions(live, ledger, rows):
                run_name: str = f'{int(time.time())}-{os.getpid()}-{work["minecraft"].replace(".", "")}'
                try:
                    jars(work['minecraft'], fixture_needed=bool(work['exploits']))
                    session(run_name, work, ledger, rows, recorder, references)
                except KeyboardInterrupt:
                    raise
                except Exception as failure:  # noqa: BLE001 - a broken session leaves its ids unreported
                    failed_session = True
                    print(f'[HARNESS] modded session {work["minecraft"]} failed: {type(failure).__name__}: {str(failure)[:1500]}', flush=True)
                finally:
                    sweep(PREFIX + run_name)
        finally:
            slot.release()
    reached: dict = recorder.document['results']
    missing: list[str] = [identifier for identifier in run if identifier not in reached]
    counts: dict[str, int] = {status: sum(1 for result in reached.values() if result['status'] == status) for status in ('pass', 'fail', 'blocked')}
    print(f'Modded lane {run_id}: pass {counts["pass"]}, fail {counts["fail"]}, blocked {counts["blocked"]}, missing {len(missing)}; '
          f'results {recorder.file}', flush=True)
    return 1 if failed_session or missing or counts['fail'] else 0


def sweep(server: str) -> None:
    """Deletes this run's server if teardown left it (exact name, lane prefix only)."""
    import subprocess
    import uiclient
    if not server.startswith(PREFIX):
        return
    mux = uiclient.Multiplexor('fabric', Path(os.environ.get('TMPDIR', '/tmp')))
    try:
        if server not in [name.split()[0] for name in mux.instances() if name.strip()]:
            return
        with uiclient.machine_lock('multiplexor', 600):
            try:
                mux.run('runtime', 'stop', server, '--graceful', timeout=180)
            except (RuntimeError, subprocess.SubprocessError):
                pass
            mux.run('instance', 'delete', server)
        print('Deleted leftover lane server ' + server, flush=True)
    except (RuntimeError, OSError, subprocess.SubprocessError) as failure:
        print('[HARNESS] could not sweep ' + server + ': ' + str(failure)[:300], flush=True)


if __name__ == '__main__':
    sys.exit(main())
