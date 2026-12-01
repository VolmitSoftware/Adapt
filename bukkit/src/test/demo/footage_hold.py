"""Holds a footage stage open for scenario authoring: the lane's burner server and client stay up until the stop file
appears or the time runs out, and `footage_ctl.py` drives them meanwhile.

    python3.14 bukkit/src/test/demo/footage_hold.py --lane 2 --minutes 30
"""
import argparse
import json
import sys
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import choreography
from studio import ROOT, LaneBusy, Studio, claim, lane_lock

SESSION: str = 'session.json'
STOP: str = 'stop'


def folder(lane: int) -> Path:
    return ROOT / 'build' / 'demo' / 'hold' / ('lane-' + str(lane))


def main() -> int:
    parser: argparse.ArgumentParser = argparse.ArgumentParser(description='Hold a footage stage open for scenario authoring.')
    parser.add_argument('--lane', type=int, default=2)
    parser.add_argument('--minutes', type=float, default=30.0)
    parser.add_argument('--skip-build', action='store_true')
    parser.add_argument('--skill', default='footage', help='stage skill: discovery keeps the Discovery skill switched on')
    parser.add_argument('--world', default=choreography.OVERWORLD, choices=choreography.WORLDS, help='world the stage plays on')
    args: argparse.Namespace = parser.parse_args()
    output: Path = folder(args.lane)
    output.mkdir(parents=True, exist_ok=True)
    (output / STOP).unlink(missing_ok=True)
    try:
        with claim(lane_lock(args.lane), 'Lane ' + str(args.lane)):
            studio: Studio = Studio(output, args.skip_build, args.lane)
            try:
                studio.start(args.skill, world=args.world)
                session: dict = {'bridgePort': studio.bridge_port, 'token': studio.token, 'server': str(studio.server), 'actor': studio.actor,
                                 'origin': list(studio.origin)}
                (output / SESSION).write_text(json.dumps(session, indent=1))
                print('[HOLD] ' + str(output / SESSION), flush=True)
                deadline: float = time.monotonic() + args.minutes * 60.0
                while time.monotonic() < deadline and not (output / STOP).exists():
                    time.sleep(1.0)
            finally:
                (output / SESSION).unlink(missing_ok=True)
                for error in studio.stop():
                    print('[CLEANUP] ' + error, file=sys.stderr, flush=True)
    except LaneBusy as busy:
        print(str(busy))
        return 2
    return 0


if __name__ == '__main__':
    sys.exit(main())
