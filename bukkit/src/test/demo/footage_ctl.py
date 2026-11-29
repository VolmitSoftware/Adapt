"""Drives a held footage stage: bridge operations, RCON commands and UI probe dumps.

    python3.14 bukkit/src/test/demo/footage_ctl.py --lane 2 rcon 'adaptqa demo set arena'
    python3.14 bukkit/src/test/demo/footage_ctl.py --lane 2 op chat '{"command": "adapt"}'
    python3.14 bukkit/src/test/demo/footage_ctl.py --lane 2 ui
    python3.14 bukkit/src/test/demo/footage_ctl.py --lane 2 stop
"""
import argparse
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import footage_hold
from studio import DemoBridge, DemoRcon


def main() -> int:
    parser: argparse.ArgumentParser = argparse.ArgumentParser(description='Drive a held footage stage.')
    parser.add_argument('--lane', type=int, default=2)
    parser.add_argument('action', choices=('rcon', 'op', 'ui', 'state', 'stop'))
    parser.add_argument('args', nargs='*')
    args: argparse.Namespace = parser.parse_args()
    folder: Path = footage_hold.folder(args.lane)
    if args.action == 'stop':
        (folder / footage_hold.STOP).write_text('stop\n')
        return 0
    session: dict = json.loads((folder / footage_hold.SESSION).read_text())
    bridge: DemoBridge = DemoBridge(int(session['bridgePort']), str(session['token']))
    if args.action == 'rcon':
        rcon: DemoRcon = DemoRcon(Path(session['server']))
        try:
            print(rcon.command(' '.join(args.args).replace('{actor}', str(session['actor']))))
        finally:
            rcon.close()
    elif args.action == 'op':
        values: dict = json.loads(args.args[1]) if len(args.args) > 1 else {}
        result: dict = bridge.command(args.args[0], **values)
        print(json.dumps({key: result.get(key) for key in ('ok', 'screen', 'ticks', 'cursor', 'container') if key in result}))
    elif args.action == 'ui':
        print(json.dumps(bridge.command('ui').get('ui'), indent=1))
    else:
        state: dict = bridge.state()
        print(json.dumps({key: value for key, value in state.items() if key != 'events'}, indent=1)[:6000])
    return 0


if __name__ == '__main__':
    sys.exit(main())
