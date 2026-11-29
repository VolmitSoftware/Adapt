"""Tries ledger rows on a held stage exactly like a take, without recording, and prints each assertion's verdict.

    python3.14 bukkit/src/test/demo/footage_try.py --lane 5 --ids upgrade:adapt:axes/upgrade/timberfall [--mark]

Every scenario is tried live once before it is queued for recording. `--mark` stores the result on the ledger row as
`trial` (`passed` or `failed: <first failing line>`), so a lane can tell tried rows from blind ones.
"""
import argparse
import dataclasses
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import assertions
import beats
import composer
import footage
import footage_hold
import ledger
import record_phase
from studio import DemoBridge, DemoRcon


class HeldStudio:
    """The parts of a studio a take needs, pointed at a held lane."""

    def __init__(self, lane: int) -> None:
        session: dict = json.loads((footage_hold.folder(lane) / footage_hold.SESSION).read_text())
        self.bridge: DemoBridge = DemoBridge(int(session['bridgePort']), str(session['token']))
        self.rcon: DemoRcon = DemoRcon(Path(session['server']))
        self.actor: str = str(session['actor'])
        self.origin: tuple[float, float, float] = (float(session['origin'][0]), float(session['origin'][1]), float(session['origin'][2]))
        self.opponent: str = 'AQAOpponent'
        self.opponent_bridge: DemoBridge | None = None
        self.game: Path = Path('/nonexistent')


def try_shot(studio: HeldStudio, shot: footage.Shot) -> assertions.Verdict:
    entry = shot.entry
    record_phase.prepare_take(studio, entry, shot.skill)
    wait_ticks = record_phase.wait_ticks_factory(studio.bridge)
    context: beats.BeatContext = beats.BeatContext(bridge=studio.bridge, rcon=studio.rcon, actor=studio.actor, origin=studio.origin,
                                                   wait_ticks=wait_ticks, events_since=record_phase.events_since_factory(studio.bridge),
                                                   opponent=studio.opponent, opponent_bridge=None)
    wait_ticks(record_phase.PRE_SETTLE_TICKS)
    studio.bridge.command('look', yaw=record_phase.NUDGE_YAW, pitch=record_phase.NUDGE_PITCH)
    wait_ticks(record_phase.NUDGE_TICKS)
    beats.run_steps(entry.prelude, context)
    before: list[object] = assertions.capture(entry.assertions, studio.rcon, studio.bridge, studio.actor, 'before')
    studio.bridge.command('clear-events')
    start_tick: int = int(studio.bridge.state()['ticks'])
    wait_ticks(record_phase.SETTLE_TICKS)
    bounded: beats.BeatContext = dataclasses.replace(context, wait_ticks=record_phase.wait_ticks_factory(studio.bridge, start_tick, entry.max_ticks))
    try:
        beats.run_beats(entry, bounded)
    finally:
        record_phase.release_keys(studio)
    wait_ticks(record_phase.SETTLE_TICKS)
    if 'trigger' not in context.marks and shot.half in ('a-b', 'b-a'):
        return assertions.Verdict(ok=False, lines=('FAIL no trigger mark in the beats',))
    return assertions.judge(entry.assertions, before, assertions.capture(entry.assertions, studio.rcon, studio.bridge, studio.actor, 'after'))


def main() -> int:
    parser: argparse.ArgumentParser = argparse.ArgumentParser(description='Try ledger rows on a held stage without recording.')
    parser.add_argument('--lane', type=int, default=5)
    parser.add_argument('--ids', required=True)
    parser.add_argument('--ledger', default=str(footage.LEDGER))
    parser.add_argument('--mark', action='store_true')
    args: argparse.Namespace = parser.parse_args()
    book: ledger.Ledger = ledger.Ledger(Path(args.ledger))
    studio: HeldStudio = HeldStudio(args.lane)
    failed: int = 0
    try:
        for identifier in [item for item in args.ids.split(',') if item]:
            row: dict | None = book.get(identifier)
            shots: list[footage.Shot] = footage.shots_for(row) if row else []
            if not shots:
                print('[NONE] ' + identifier + ': no scenario', flush=True)
                failed += 1
                continue
            lines: list[str] = []
            ok: bool = True
            for shot in shots:
                try:
                    verdict: assertions.Verdict = try_shot(studio, shot)
                except (RuntimeError, OSError, AssertionError, ValueError) as failure:
                    verdict = assertions.Verdict(ok=False, lines=('FAIL ' + str(failure)[:300],))
                ok = ok and verdict.ok
                lines.extend(shot.half + ' ' + line for line in verdict.lines)
            for line in lines:
                print('  ' + line, flush=True)
            print(('[PASS] ' if ok else '[FAIL] ') + identifier, flush=True)
            failed += 0 if ok else 1
            if args.mark:
                book.update(identifier, trial='passed' if ok else 'failed: ' + next((line for line in lines if ' FAIL ' in ' ' + line), '')[:200])
                if ok and row['population'].startswith('mutation'):
                    composer.mark_tried(list(row['adaptations']))
    finally:
        studio.rcon.close()
    return 1 if failed else 0


if __name__ == '__main__':
    sys.exit(main())
