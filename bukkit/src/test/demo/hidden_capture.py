"""Drive the studio scenarios through an already connected hidden 26.4 test client.

The file transport uses one private directory per client. It never starts a listener.
"""
from __future__ import annotations

import json
from contextlib import ExitStack
import time
from pathlib import Path

import assertions
import beats
import choreography
import record_phase


class HiddenClient:
    def __init__(self, mailbox: Path, *, modded: bool = True):
        self.modded = modded
        self.mailbox = mailbox.resolve()

    def send(self, operation: str, **fields: object) -> dict:
        command = self.mailbox / 'command.json'
        result = self.mailbox / 'result.json'
        if command.exists() or result.exists():
            raise RuntimeError('Another command or unread reply is already present')
        pending = command.with_suffix('.tmp')
        pending.write_text(json.dumps(dict(op=operation, **fields)))
        pending.replace(command)
        deadline = time.monotonic() + 35
        while not result.is_file():
            if time.monotonic() >= deadline:
                raise TimeoutError(operation)
            time.sleep(0.01)
        response = json.loads(result.read_text())
        result.unlink()
        if 'error' in response:
            raise RuntimeError(response['error'])
        return response

    def state(self) -> dict:
        state = self.send('state').copy()
        window = state['window']
        if any(window[k] for k in ('visible', 'focused', 'cursorDisabled')) or state['audio']['loudestCategory'] != 0:
            raise RuntimeError('Hidden or silent client contract violated')
        player = state['player']
        if not player['connected']:
            raise RuntimeError('Test client disconnected')
        state['events'] = state['events'].get('effects', [])
        state['position'] = player
        state['cursor'] = dict(x=window['cursorX'], y=window['cursorY'])
        screen = state['screen']
        if screen and 'slots' in screen:
            slots = [dict(slot, screenX=slot['x'], screenY=slot['y']) for slot in screen['slots']]
            controls = []
            if screen.get('class', '').endswith('.EnchantmentScreen'):
                controls = [dict(index=i, screenX=screen['left'] + 114, screenY=screen['top'] + 23 + 19 * i)
                            for i in range(3)]
            elif screen.get('class', '').endswith('.StonecutterScreen') and any(
                    slot['index'] == 0 and slot.get('item') == 'minecraft:stone' for slot in slots):
                # The first stone recipe starts at (52, 14) in the 26.4 panel.
                controls = [dict(index=0, screenX=screen['left'] + 60, screenY=screen['top'] + 23)]
            state['container'] = dict(screen, slots=slots, id=screen['containerId'], controls=controls)
        return state

    def command(self, operation: str, **values: object) -> dict:
        if operation == 'ui':
            state = self.state()
            tree = state.get('uiTree') or {}
            screen = state.get('screen') or {}
            # A skinned container publishes its bounds through ScreenInfo, outside KitScreen's probe.
            if screen.get('class') == 'art.arcane.adapt.client.skin.SkinScreen' and screen.get('skin'):
                hidden = set(screen['skin'].get('hidden', []))
                widgets = [dict(id='slot-' + str(slot['index']), label=slot.get('name', ''),
                                x=slot['x'] - 8, y=slot['y'] - 8, w=16, h=16)
                           for slot in screen['slots'] if slot['index'] not in hidden]
                tree = dict(tree, screen='panel', title=screen['title'], widgets=widgets)
            return {'ui': tree}
        if operation == 'mouse':
            button = ('left', 'right', 'middle')[int(values['button'])]
            action = values['action']
            return self.send('click' if action == 'click' else 'mouse-' + action,
                             button=button, **self.state()['cursor'])
        if operation == 'chat':
            return self.send('command', command=values['command'])
        if operation == 'keys':
            ticks = int(values.pop('leaseTicks'))
            if values.pop('swapHands', False):
                self.send('key', name='f')
            if 'shift' in values:
                values['sneak'] = values.pop('shift')
            return self.send('keys', keys=values, ticks=ticks)
        if operation == 'click':
            key = values['key']
            if key in ('use', 'attack'):
                return self.send('press-action', action=key)
            return self.send('key', name={'swapHands': 'f', 'inventory': 'e', 'drop': 'q'}[key])
        if operation == 'slot':
            return self.send('key', name=str(int(values['index']) + 1))
        if operation == 'cursor':
            return self.send('mouse-move', x=values['x'], y=values['y'])
        if operation == 'screen-key':
            return self.send('key', name=values['key'], action=values.get('action', 'tap'))
        if operation == 'anvil-name':
            screen = self.state().get('screen') or {}
            if not screen.get('class', '').endswith('.AnvilScreen'):
                raise RuntimeError('Renaming requires an open anvil')
            self.send('key', name='a', mods=['control'])
            return self.send('type', text=values['text'])
        if operation == 'window':
            action = values['action']
            if action == 'list':
                return self.state()
            if action == 'close':
                return self.send('key', name='escape')
            if action == 'drop':
                return self.send('key', name='q')
            if action in ('click', 'shift', 'button'):
                state = self.state()
                if state.get('container', {}).get('id') != values['containerId']:
                    raise RuntimeError('Container changed while moving to a slot')
                return self.send('click', **state['cursor'], button='right' if values.get('button') else 'left',
                                 mods=['shift'] if action == 'shift' else [])
            raise ValueError('Unsupported window action ' + str(action))
        return self.send(operation, **values)


def observation_value(check: dict, events: list[dict], marks: dict[str, int]) -> int | float | str:
    """Read a transient event on the client clock, counting distinct entities and block positions."""
    for boundary in ('since', 'until'):
        if boundary in check and check[boundary] not in marks:
            raise ValueError('Missing observation mark ' + check[boundary])
    first = marks[check['since']] if 'since' in check else 0
    last = marks[check['until']] if 'until' in check else float('inf')
    observed = [e for e in events if first <= e['tick'] <= last]
    path = check['path']
    if path == ['glowSeen']:
        return max((e['value'] for e in observed if e['type'] == 'lit'), default=0)
    if path == ['chatSeen']:
        return ','.join(e['name'] for e in observed if e['type'] == 'chat')
    _, kind, name = path
    if kind == 'body':
        return len({e['value'] for e in observed if e['type'] == 'body' and e['name'] == name})
    if kind == 'flag' and name == 'glow':
        return len({e['value'] for e in observed if e['type'] == 'glow'
                    and ('who' not in check or e['name'] == check['who'])})
    if kind == 'velocity' and name == 'mob':
        # The braced shot scenario measures the launch vector of the arrow.
        return max((e['value'] for e in observed if e['type'] == 'velocity' and e['name'] == 'arrow'), default=0)
    if kind not in ('spawn', 'block', 'sound'):
        raise ValueError('Unknown client observation ' + str(path))
    identifier = name if ':' in name else 'minecraft:' + name
    hits = [e for e in observed if e['type'] == kind and e['name'] == identifier]
    return len(hits) if kind == 'sound' else len({e['value'] for e in hits})


class HiddenTake:
    def __init__(self, bridge: HiddenClient, rcon: beats.RconClient, origin: tuple[float, float, float],
                 opponent: HiddenClient | None = None, observer: HiddenClient | None = None):
        self.bridge = bridge
        self.rcon = rcon
        self.origin = origin
        self.actor = bridge.state()['player']['name']
        self.observer = observer
        self.opponent_bridge = opponent
        self.opponent = opponent.state()['player']['name'] if opponent else ''

    def place_observer(self, observer: str, pose: dict) -> None:
        if observer in (self.actor, self.opponent):
            raise ValueError('Spectator must be a separate client')
        if pose.get('follow'):
            raise ValueError('The spectator needs a fixed camera position')
        self.rcon.command('gamemode spectator ' + observer)
        # Console coordinates otherwise send a Nether spectator back to the Overworld.
        self.rcon.command(f"execute at {self.actor} run tp {observer} "
                          f"{pose['x']} {pose['y'] - 1.62} {pose['z']} {pose['yaw']} {pose['pitch']}")

    def record(self, entry: choreography.Entry, skill: str, folder: Path) -> dict:
        """Capture real inputs and keep failed assertions with their take for diagnosis."""
        if not entry.assertions:
            raise ValueError('No gameplay assertion for ' + entry.id)
        if folder.exists():
            raise FileExistsError(folder)
        # On 26.4 Bukkit setTime does not restore the day timeline after a midnight scene.
        # Apply the default before preparation so an explicit night scene still wins.
        self.rcon.command('execute in minecraft:overworld run time set noon')
        stage = record_phase.prepare_take(self, entry, skill)
        camera = self.observer or self.bridge
        if self.observer:
            observer = self.observer.state()['player']['name']
            pose = record_phase.placed_camera(entry.camera, self.origin) if entry.camera else stage['camera']
            self.place_observer(observer, pose)
        wait = record_phase.wait_ticks_factory(self.bridge)
        context = beats.BeatContext(self.bridge, self.rcon, self.actor, self.origin, wait,
                                    record_phase.events_since_factory(self.bridge), self.opponent, self.opponent_bridge)
        wait(record_phase.PRE_SETTLE_TICKS)
        self.bridge.command('look', yaw=record_phase.NUDGE_YAW, pitch=record_phase.NUDGE_PITCH)
        wait(record_phase.NUDGE_TICKS)
        beats.run_steps(entry.prelude, context)
        before = assertions.capture(entry.assertions, self.rcon, self.bridge, self.actor, 'before', self.opponent)
        self.bridge.send('clear-events')
        start = self.bridge.state()['ticks']
        # The hidden bridge performs modifier down, move, press, release and modifier up on separate ticks.
        ui_ticks = sum(8 for step in entry.beats if step.get('verb') == 'window'
                       and step.get('action') in ('click', 'shift', 'button'))
        # A recipe can require a separate cursor move and right-click for every ingredient.
        for step in entry.beats:
            if step.get('verb') == 'window' and step.get('action') == 'recipe':
                recipe = beats.GRID_RECIPES.get(step['name'], {})
                ui_ticks += sum(3 * len(cells) * 16 for cells in recipe.values())
        limit = entry.max_ticks + 2 * record_phase.SETTLE_TICKS + ui_ticks
        tracked = {i: check for i, check in enumerate(entry.assertions)
                   if check['probe'] == 'client' and check['path'][0] in ('seen', 'glowSeen', 'chatSeen')
                   and not (self.bridge.modded and 'moddedOutlines' in check)}
        observations = []
        witnesses = []
        camera.send('record-start', path=str(folder.resolve()), ticks=limit)
        try:
            with ExitStack() as cleanup:
                if tracked:
                    self.bridge.send('take-start')
                    cleanup.callback(lambda: observations.extend(self.bridge.send('take-stop')['observations']))
                    if self.opponent_bridge and any(c['path'][:2] == ['seen', 'spawn'] for c in tracked.values()):
                        self.opponent_bridge.send('take-start')
                        cleanup.callback(lambda: witnesses.extend(self.opponent_bridge.send('take-stop')['observations']))
                wait(record_phase.SETTLE_TICKS)
                beats.run_beats(entry, context)
                record_phase.release_keys(self)
                wait(record_phase.SETTLE_TICKS)
                after = assertions.capture(entry.assertions, self.rcon, self.bridge, self.actor, 'after', self.opponent)
            for i, check in tracked.items():
                value = observation_value(check, observations, context.marks)
                if self.opponent_bridge and check['path'][:2] == ['seen', 'spawn']:
                    # Different client clocks. Require the same spawned entity to reach both.
                    ids = {e['value'] for e in witnesses if e['type'] == 'spawn'}
                    value = observation_value(check, [e for e in observations if e['value'] in ids], context.marks)
                after[i] = value
        finally:
            try:
                record_phase.release_keys(self)
            finally:
                stopped = camera.send('record-stop')
        camera.state()
        verdict = assertions.judge(entry.assertions, before, after)
        report = dict(id=entry.id, perspective='spectator' if self.observer else 'actor',
                      frames=stopped['frames'], passed=verdict.ok and stopped['frames'] < limit,
                      assertions=verdict.lines, truncated=stopped['frames'] >= limit,
                      marks={name: tick - start for name, tick in context.marks.items()})
        (folder / 'receipt.json').write_text(json.dumps(report, indent=2))
        return report
