import math
from dataclasses import dataclass, field
from typing import Callable, Protocol

import choreography
import evidence
import manifest


class BeatTimeout(RuntimeError):
    pass


class BridgeClient(Protocol):
    def state(self) -> dict: ...

    def command(self, operation: str, **values: object) -> dict: ...


class RconClient(Protocol):
    def command(self, text: str) -> str: ...


@dataclass
class BeatContext:
    bridge: BridgeClient
    rcon: RconClient
    actor: str
    origin: tuple[float, float, float]
    wait_ticks: Callable[[int], None]
    events_since: Callable[[int], list[dict]]
    opponent: str = ''
    opponent_bridge: BridgeClient | None = None
    marks: dict[str, int] = field(default_factory=dict)


def look_angles(eye: tuple[float, float, float], target: tuple[float, float, float]) -> tuple[float, float]:
    dx: float = target[0] - eye[0]
    dy: float = target[1] - eye[1]
    dz: float = target[2] - eye[2]
    yaw: float = math.degrees(math.atan2(-dx, dz))
    pitch: float = math.degrees(-math.atan2(dy, math.hypot(dx, dz)))
    return yaw, pitch


def run_beats(entry: choreography.Entry, ctx: BeatContext) -> None:
    run_steps(entry.beats, ctx)


def run_steps(steps: list[dict], ctx: BeatContext) -> None:
    for beat in steps:
        verb: str = beat['verb']
        bridge: BridgeClient = client_for(beat, ctx)
        if verb == 'look':
            turn(bridge, float(beat['yaw']), float(beat['pitch']), int(beat.get('ticks', 0)), ctx.wait_ticks)
        elif verb == 'lookAt':
            look_at(beat, bridge, ctx.origin, ctx.wait_ticks)
        elif verb == 'keys':
            hold_keys(bridge, ctx.wait_ticks, list(beat['hold']), int(beat['ticks']))
        elif verb == 'press':
            press_keys(bridge, list(beat['hold']), list(beat.get('off', [])), int(beat['ticks']))
        elif verb == 'tap':
            hold_keys(bridge, ctx.wait_ticks, [str(beat['key'])], int(beat.get('ticks', 2)))
        elif verb == 'click':
            bridge.command('click', key=beat['key'])
        elif verb == 'wait':
            ctx.wait_ticks(int(beat['ticks']))
        elif verb == 'waitFor':
            wait_for(beat, ctx)
        elif verb == 'command':
            ctx.rcon.command(fill_names(str(beat['text']), ctx.actor, ctx.opponent))
        elif verb == 'hit':
            ctx.rcon.command('adaptqa demo hit ' + ctx.actor + ' ' + str(beat['amount']))
        elif verb == 'slot':
            bridge.command('slot', index=int(beat['index']))
        elif verb == 'window':
            window(beat, bridge, ctx.wait_ticks)
        elif verb == 'anvilName':
            bridge.command('anvil-name', text=str(beat['text']))
        elif verb == 'mark':
            ctx.marks[str(beat.get('name', 'marker'))] = int(bridge.state()['ticks'])
        elif verb == 'keybind':
            bridge.command('keybind', name=str(beat['name']))
        elif verb == 'chat':
            bridge.command('chat', command=str(beat['text']))
        elif verb == 'chatVisibility':
            bridge.command('chat-visibility', value=str(beat['value']))
        elif verb == 'point':
            point(beat, bridge, ctx.wait_ticks)
        elif verb == 'mouse':
            bridge.command('mouse', action=str(beat.get('action', 'click')), button=int(beat.get('button', 0)))
        elif verb == 'hold':
            bridge.command('mouse', action='down', button=int(beat.get('button', 0)))
            ctx.wait_ticks(int(beat['ticks']))
            bridge.command('mouse', action='up', button=int(beat.get('button', 0)))
        elif verb == 'drag':
            drag(beat, bridge, ctx.wait_ticks)
        elif verb == 'screenKey':
            bridge.command('screen-key', key=str(beat['key']), action=str(beat.get('action', 'tap')))
        elif verb == 'scroll':
            bridge.command('scroll', amount=float(beat['amount']))
        elif verb == 'waitUi':
            wait_ui(beat, bridge, ctx.wait_ticks)
        else:
            raise ValueError('Unknown beat verb ' + verb)


def client_for(beat: dict, ctx: BeatContext) -> BridgeClient:
    if beat.get('actor') != choreography.OPPONENT:
        return ctx.bridge
    if ctx.opponent_bridge is None:
        raise RuntimeError(str(beat.get('verb')) + ' beat targets the opponent, but no opponent client is running')
    return ctx.opponent_bridge


def fill_names(text: str, actor: str, opponent: str) -> str:
    return text.replace('{actor}', actor).replace(choreography.OPPONENT_NAME, opponent)


def look_at(beat: dict, bridge: BridgeClient, origin: tuple[float, float, float], wait_ticks: Callable[[int], None]) -> None:
    position: dict = bridge.state()['position']
    eye: tuple[float, float, float] = (position['x'], position['y'] + manifest.PLAYER_EYE_HEIGHT, position['z'])
    offset: list[float] = beat['offset']
    target: tuple[float, float, float] = (origin[0] + offset[0], origin[1] + offset[1], origin[2] + offset[2])
    angles: tuple[float, float] = look_angles(eye, target)
    turn(bridge, angles[0], angles[1], int(beat.get('ticks', 0)), wait_ticks)


def turn(bridge: BridgeClient, yaw: float, pitch: float, ticks: int, wait_ticks: Callable[[int], None]) -> None:
    if ticks == 0:
        bridge.command('look', yaw=yaw, pitch=pitch)
        return
    bridge.command('look', yaw=yaw, pitch=pitch, ticks=ticks)
    wait_motion(bridge, 'turning', ticks, wait_ticks)


def wait_motion(bridge: BridgeClient, field: str, ticks: int, wait_ticks: Callable[[int], None]) -> None:
    wait_ticks(ticks)
    for attempt in range(5):
        if not bridge.state().get(field, False):
            return
        if attempt < 4:
            wait_ticks(1)
    raise BeatTimeout(field + ' did not finish within its animation budget')


def hold_keys(bridge: BridgeClient, wait_ticks: Callable[[int], None], names: list[str], ticks: int) -> None:
    bridge.command('keys', **{name: True for name in names}, leaseTicks=ticks)
    wait_ticks(ticks)
    bridge.command('release')


def press_keys(bridge: BridgeClient, hold: list[str], off: list[str], ticks: int) -> None:
    states: dict[str, bool] = {name: True for name in hold}
    states.update({name: False for name in off})
    bridge.command('keys', **states, leaseTicks=ticks)


def window(beat: dict, bridge: BridgeClient, wait_ticks: Callable[[int], None]) -> None:
    values: dict[str, int] = {name: int(beat[name]) for name in ('slot', 'button', 'index') if name in beat}
    action: str = str(beat['action'])
    if action == 'recipe':
        recipe(str(beat['name']), bridge, wait_ticks)
        return
    if action in choreography.WINDOW_SLOT_ACTIONS:
        values['containerId'] = move_to_slot(bridge, values['slot'], wait_ticks)
        if action == 'hover':
            wait_ticks(12)
            return
        wait_ticks(1)
    elif action == 'button':
        values['containerId'] = move_to_slot(bridge, values['index'], wait_ticks, 'controls')
        wait_ticks(1)
    bridge.command('window', action=action, **values)
    if action in choreography.WINDOW_SLOT_ACTIONS or action == 'button':
        wait_ticks(2)


# Hidden clients expose real container slots but no recipe-book controls.
GRID_RECIPES = {
    'Iron Pickaxe': {'iron_ingot': (1, 2, 3), 'stick': (5, 8)},
    'Iron Helmet': {'iron_ingot': (1, 2, 3, 4, 6)},
    'Bow': {'stick': (2, 4, 8), 'string': (3, 6, 9)},
}


def grid_clicks(name: str, slots: list[dict]) -> list[tuple[int, int]]:
    """Plan all clicks before picking anything up. Preserve leftovers in their source slots."""
    if name not in GRID_RECIPES or any(slot.get('count') for slot in slots if slot['index'] < 10):
        raise RuntimeError('Expected a supported recipe and an empty crafting grid for ' + name)
    clicks = []
    for item, cells in GRID_RECIPES[name].items():
        pending = list(cells)
        for slot in slots:
            if not pending:
                break
            if slot.get('item') != 'minecraft:' + item or not slot.get('count'):
                continue
            count = min(len(pending), slot['count'])
            clicks.append((slot['index'], 0))
            for _ in range(count):
                clicks.append((pending.pop(0), 1))
            if slot['count'] > count:
                clicks.append((slot['index'], 0))
        if pending:
            raise RuntimeError('Missing ' + item + ' for ' + name)
    return clicks


def recipe(name: str, bridge: BridgeClient, wait_ticks: Callable[[int], None]) -> None:
    container: dict | None = bridge.state().get('container')
    if container is None:
        raise RuntimeError('Recipe selection requires a crafting screen')
    container_id = int(container['id'])
    if 'recipeBookVisible' in container:
        if not container['recipeBookVisible']:
            named_control('recipeBook.toggle', bridge, wait_ticks)
        named_control('recipeBook.all', bridge, wait_ticks)
        if bridge.state()['container']['recipeBookFiltering']:
            named_control('recipeBook.filter', bridge, wait_ticks)
        named_control('recipeBook.search', bridge, wait_ticks)
        bridge.command('recipe-search', text=name, containerId=container_id)
        wait_ticks(4)
        named_control(name, bridge, wait_ticks)
    elif container.get('class', '').endswith('.CraftingScreen'):
        for slot, button in grid_clicks(name, container['slots']):
            if (bridge.state().get('container') or {}).get('id') != container_id:
                raise RuntimeError('Container changed while placing recipe ' + name)
            window(dict(action='click', slot=slot, button=button), bridge, wait_ticks)
    else:
        raise RuntimeError('Recipe selection requires a crafting screen')
    for attempt in range(21):
        current: dict | None = bridge.state().get('container')
        if current is None or int(current['id']) != container_id:
            raise RuntimeError('Container changed while placing recipe ' + name)
        result: dict | None = next((slot for slot in current.get('slots', []) if slot['index'] == 0), None)
        if result is not None and result.get('name') == name and result.get('count', 0) > 0:
            return
        if attempt < 20:
            wait_ticks(2)
    raise BeatTimeout('Recipe book did not place craftable ingredients for ' + name)


def named_control(name: str, bridge: BridgeClient, wait_ticks: Callable[[int], None]) -> None:
    container: dict | None = bridge.state().get('container')
    controls: list[dict] = [] if container is None else [control for control in container.get('controls', []) if control.get('name') == name]
    if len(controls) != 1:
        raise RuntimeError('Expected one visible container control named ' + name + ', found ' + str(len(controls)))
    window({'action': 'button', 'index': int(controls[0]['index'])}, bridge, wait_ticks)


def move_to_slot(bridge: BridgeClient, index: int, wait_ticks: Callable[[int], None], targets: str = 'slots') -> int:
    state: dict = bridge.state()
    container: dict | None = state.get('container')
    if container is None:
        raise RuntimeError('Inventory interaction requires an open container')
    slot: dict | None = next((slot for slot in container.get(targets, []) if slot['index'] == index), None)
    if slot is None:
        raise RuntimeError('Open container has no visible ' + targets + ' entry ' + str(index))
    cursor: dict = state['cursor']
    start_x: float = float(cursor['x'])
    start_y: float = float(cursor['y'])
    delta_x: float = float(slot['screenX']) - start_x
    delta_y: float = float(slot['screenY']) - start_y
    ticks: int = max(2, min(6, math.ceil(math.hypot(delta_x, delta_y) / 36.0)))
    container_id: int = int(container['id'])
    bridge.command('cursor', x=float(slot['screenX']), y=float(slot['screenY']), containerId=container_id, ticks=ticks)
    wait_motion(bridge, 'cursorMoving', ticks, wait_ticks)
    return container_id


def wait_for(beat: dict, ctx: BeatContext) -> None:
    start_tick: int = int(ctx.bridge.state()['ticks'])
    timeout: int = int(beat.get('timeout', 100))
    sound: str | None = beat.get('sound')
    if getattr(ctx.bridge, 'modded', False):
        sound = beat.get('moddedSound', sound)
    particle: str | None = beat.get('particle')
    waited: int = 0
    while not any(matches(event, sound, particle) for event in ctx.events_since(start_tick)):
        if waited >= timeout:
            raise BeatTimeout('waitFor ' + str(sound or particle) + ' timed out after ' + str(timeout) + ' ticks')
        ctx.wait_ticks(1)
        waited += 1


def matches(event: dict, sound: str | None, particle: str | None) -> bool:
    if sound is not None and evidence.named(event, 'sound', sound):
        return True
    return particle is not None and evidence.named(event, 'particle', particle)


def ui_tree(bridge: BridgeClient) -> dict:
    tree: object = bridge.command('ui').get('ui')
    return tree if isinstance(tree, dict) else {'screen': None}


def find_widget(tree: dict, beat: dict) -> dict | None:
    """The first visible widget whose id equals `widget`, or whose id starts with `widgetPrefix`, or whose label equals `label`."""
    for widget in tree.get('widgets', []):
        identifier: str = str(widget.get('id', ''))
        if ('widget' in beat and identifier == beat['widget']) or ('widgetPrefix' in beat and identifier.startswith(str(beat['widgetPrefix']))) \
                or ('label' in beat and widget.get('label') == beat['label']):
            return widget
    return None


def target_position(spec: dict, bridge: BridgeClient) -> tuple[float, float]:
    if 'x' in spec:
        return float(spec['x']), float(spec['y'])
    widget: dict | None = find_widget(ui_tree(bridge), spec)
    if widget is None:
        raise RuntimeError('No widget matches ' + str({key: spec[key] for key in ('widget', 'widgetPrefix', 'label') if key in spec}))
    return float(widget['x']) + float(widget['w']) / 2, float(widget['y']) + float(widget['h']) / 2


def point(beat: dict, bridge: BridgeClient, wait_ticks: Callable[[int], None]) -> None:
    """Eases the drawn cursor to a widget's centre (or to `x`, `y` in GUI units) on the open screen."""
    ticks: int = int(beat.get('ticks', 8))
    x, y = target_position(beat, bridge)
    bridge.command('cursor', x=x, y=y, ticks=ticks)
    wait_ticks(ticks + 1)


def drag(beat: dict, bridge: BridgeClient, wait_ticks: Callable[[int], None]) -> None:
    """Points at `from`, holds `button`, eases the cursor to `to` (or `from` plus `toOffset`) over `ticks`, then releases."""
    ticks: int = int(beat.get('ticks', 12))
    button: int = int(beat.get('button', 0))
    start_x, start_y = target_position(beat['from'], bridge)
    if 'toOffset' in beat:
        end_x: float = start_x + float(beat['toOffset'][0])
        end_y: float = start_y + float(beat['toOffset'][1])
    else:
        end_x, end_y = target_position(beat['to'], bridge)
    bridge.command('cursor', x=start_x, y=start_y, ticks=8)
    wait_ticks(9)
    bridge.command('mouse', action='down', button=button)
    bridge.command('cursor', x=end_x, y=end_y, ticks=ticks)
    wait_ticks(ticks + 1)
    bridge.command('mouse', action='up', button=button)


def wait_ui(beat: dict, bridge: BridgeClient, wait_ticks: Callable[[int], None]) -> None:
    """Waits until the Adapt UI probe shows the named screen, or a widget matching the beat, for up to `timeout` ticks."""
    timeout: int = int(beat.get('timeout', 100))
    for _ in range(timeout):
        tree: dict = ui_tree(bridge)
        screen_ok: bool = 'screen' not in beat or tree.get('screen') == beat['screen']
        widget_ok: bool = not any(key in beat for key in ('widget', 'widgetPrefix', 'label')) or find_widget(tree, beat) is not None
        if screen_ok and widget_ok:
            return
        wait_ticks(1)
    raise BeatTimeout('UI did not show ' + str({key: value for key, value in beat.items() if key != 'verb'}) + ' within ' + str(timeout) + ' ticks')
