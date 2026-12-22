import itertools
import json
import math
import re
import time
from pathlib import Path
from typing import Callable, Protocol

import beats
import choreography

PRE_SETTLE_TICKS: int = 60
# A granted Masterwork plays its 84-tick reveal during preparation; the take starts after it ends.
MASTERWORK_SETTLE_TICKS: int = 100


def pre_settle(entry: choreography.Entry) -> int:
    """Ticks between preparation and the first frame: the base settle, or the Masterwork reveal's, plus the entry's own."""
    granted: bool = any(str(grant).startswith('adaptqa proof masterwork ') for grant in entry.grants)
    return (MASTERWORK_SETTLE_TICKS if granted else PRE_SETTLE_TICKS) + entry.settle


def walk_in_commands(entry: choreography.Entry) -> list[str]:
    """The fixture holds mobs created in either setup phase until capture is ready."""
    commands = (step['text'] for step in entry.prelude if step['verb'] == 'command')
    return [text for text in itertools.chain(entry.pre, commands) if text.startswith('adaptqa demo walkin ')]


def has_walkins(entry: choreography.Entry) -> bool:
    return bool(walk_in_commands(entry))


# The fixture spawns a walk-in out of every view and at least 6 blocks off, so its walk takes 2 to 10 s. Let go before
# the capture opens, it walks off camera until this far short of where the beats want it, and the clip shows the rest.
WALK_IN_SHOWN_BLOCKS: float = 3.0
WALK_IN_PRE_ROLL_MAX: int = 240
# A walk-in that came no nearer by WALK_IN_STALL_BLOCKS in this many ticks is not walking in (stuck, or no goal).
WALK_IN_STALL_TICKS: int = 30
WALK_IN_STALL_BLOCKS: float = 0.3


def walk_in_reach(entry: choreography.Entry) -> dict[str, float]:
    """Each walk-in's tag and how near the actor the beats want it: the `within` of the first `waitFor near` on it, else
    the distance from the start pose (or the origin) to the spot the entry asked for."""
    start: tuple[float, float] = (entry.start[0], entry.start[2]) if entry.start is not None else (0.0, 0.0)
    reach: dict[str, float] = {}
    for command in walk_in_commands(entry):
        words = command.split()
        if len(words) >= 7:
            reach[words[3]] = math.hypot(float(words[4]) - start[0], float(words[6]) - start[1])
    waited: set[str] = set()
    for beat in entry.beats:
        near: object = beat.get('near') if isinstance(beat, dict) and beat.get('verb') == 'waitFor' else None
        target: str = str(near.get('target', '')) if isinstance(near, dict) else ''
        tag: str = target.removeprefix(choreography.TAG_PREFIX)
        if target.startswith(choreography.TAG_PREFIX) and tag in reach and tag not in waited:
            reach[tag] = float(near['within'])
            waited.add(tag)
    # Start a direct encounter with room for the last three visible blocks.
    # A broad proximity condition (e.g. six blocks to equip a shield) should
    # not make a slow zombie spend the whole opening crossing empty ground.
    if len(reach) == 1 and any(s.get('recoil') or s.get('pursuing')
                               for s in beats.meet_walker(entry, list(entry.beats))):
        tag = next(iter(reach))
        reach[tag] = min(3.5, reach[tag])
    return reach


def let_walk_ins_go(entry: choreography.Entry, context: beats.BeatContext, wait: Callable[[int], None]) -> int:
    """Lets the held walk-ins go and waits, off camera, until each is WALK_IN_SHOWN_BLOCKS short of its reach, has stopped
    coming nearer, or is gone. Returns the ticks waited."""
    context.rcon.command('adaptqa demo walkin-go')
    reach: dict[str, float] = walk_in_reach(entry)
    best: dict[str, tuple[float, int]] = {}
    for tick in range(WALK_IN_PRE_ROLL_MAX):
        here: tuple[float, float, float] = beats.position_of(context.bridge.state())
        coming: bool = False
        for tag, wanted in reach.items():
            try:
                there: tuple[float, float, float] = beats.entity_position(choreography.TAG_PREFIX + tag, context)
            except beats.TargetGone:
                continue
            distance: float = math.dist(here, there)
            nearest, since = best.get(tag, (math.inf, tick))
            if distance < nearest - WALK_IN_STALL_BLOCKS:
                nearest, since = distance, tick
            best[tag] = (nearest, since)
            if distance > wanted + WALK_IN_SHOWN_BLOCKS and tick - since < WALK_IN_STALL_TICKS:
                coming = True
        if not coming:
            return tick
        wait(1)
    return WALK_IN_PRE_ROLL_MAX


def start_pose(origin: tuple[float, float, float], world: str, actor: str, start: tuple[float, ...]) -> str:
    """The teleport that puts the actor at the entry's origin-relative start pose, in the site's world."""
    x, y, z, yaw, pitch = start
    # A bare integer in a teleport centres X and Z on a block. The half-block shift also moves every relative setup.
    def horizontal(value: float) -> str:
        literal = format(value, '.8f').rstrip('0')
        return literal + '0' if literal.endswith('.') else literal

    return (f'execute in {world} run tp {actor} {horizontal(origin[0] + x)} {origin[1] + y:g} {horizontal(origin[2] + z)} '
            f'{yaw:g} {pitch:g}')


class SiteDirty(RuntimeError):
    """The fixture could not restore the site (`site dirty`, `site drift`): the stage is spent and must be rebuilt."""


class SetupFailed(RuntimeError):
    """A grant or `pre` command the fixture refused: a fault of the entry or the fixture, not of the clients, so the job
    fails with this reason and the lanes stay up."""


SITE_FAULT: re.Pattern[str] = re.compile(r'ADAPT_QA ERROR (?:\S+: )?(site (?:dirty|drift) .*)')


def set_command(entry: choreography.Entry, site: str, key: str | None) -> str:
    """`demo set <set> <site> [view=<viewpoint>] [key=<entry key>]` (GUIDE section 2)."""
    return ' '.join(['adaptqa demo set', entry.set, site] + ([f'view={entry.view}'] if entry.view else [])
                    + ([f'key={key}'] if key else []))


def world_state(entry: choreography.Entry, world: str, night_time: int | None) -> list[str]:
    """Time and weather from the entry's fields, after the set put the site's own day and clear sky back."""
    commands: list[str] = []
    if entry.time == 'night':
        if night_time is None:
            raise ValueError(entry.id + ' is a night take on a site without night')
        commands.append(f'execute in {world} run time set {night_time}')
    if entry.weather != 'clear':
        commands.append(f'execute in {world} run weather {entry.weather}')
    return commands


# The client sends its rotation only when it changed since its last packet, and a server teleport does not reset that,
# so a prelude aiming where the previous take ended never reaches the server. An odd angle first forces the update.
NUDGE_YAW: float = 13.7
NUDGE_PITCH: float = -11.3
NUDGE_TICKS: int = 3
SETTLE_TICKS: int = 20
# HiddenTake films this much after the last beat: the beats end on the watched result, so a long still tail is dead air.
CLOSING_TICKS: int = 8
CLEAR_POLL_SECONDS: float = 0.2
CLEAR_TIMEOUT_SECONDS: float = 5.0
PROBE_COUNTS: re.Pattern[str] = re.compile(r'refunds=(\d+) golems=(\d+)')
CLAIM_ACCEPTED: str = '\u00a7x\u00a70\u00a70\u00a7f\u00a7f\u00a70\u00a70'
CLAIM_SET: re.Pattern[str] = re.compile(r'Set \S+ \S+ to level \d+')
COLOR_CODES: re.Pattern[str] = re.compile('\u00a7x(?:\u00a7[0-9a-f]){6}|\u00a7.')


class RecordStudio(Protocol):
    rcon: beats.RconClient
    bridge: beats.BridgeClient
    origin: tuple[float, float, float] | None
    world: str | None
    site: str
    key: str | None
    night_time: int | None
    actor: str
    opponent: str
    opponent_bridge: beats.BridgeClient | None


# A wait that starts at most this many ticks after the previous one ended keeps the beat schedule: the round trips
# between the waits (two to six ticks on a loaded host, up to twelve at load 100 to 200 on the site proof run of
# 2026-12-17) come out of the next wait instead of stretching the take.
LATE_TICKS: int = 12
# A mark reads its assertions and the gate projections over RCON and the bridge: 7 to 13 ticks on a loaded host (site
# proof run, 2026-12-17), which stretched every result hold past the 30 tick gate. The hold right after a mark
# (`catch_up`) takes that time out of itself, up to this much; the wait before the mark can end that much earlier
# again, inside a walk or a turn.
MARK_LATE_TICKS: int = 30


class TickWaiter:
    """Waits on the client clock. Consecutive waits run on one absolute schedule, and `on_tick` sees each tick once."""

    def __init__(self, bridge: beats.BridgeClient, record_start: int | None, max_ticks: int,
                 on_tick: Callable[[int], None] | None) -> None:
        self.bridge: beats.BridgeClient = bridge
        self.record_start: int | None = record_start
        self.max_ticks: int = max_ticks
        self.on_tick: Callable[[int], None] | None = on_tick
        self.scheduled: int | None = None
        self.last_seen: int | None = None
        # Ticks the last `on_tick` sample cost, and the tick it was taken on.
        self.sample_cost: int = 0
        self.sampled_at: int | None = None

    def __call__(self, count: int) -> None:
        now: int = int(self.bridge.state()['ticks'])
        base: int = self.scheduled if self.scheduled is not None and now - self.scheduled <= LATE_TICKS else now
        self.until(base + count, now)

    def catch_up(self, count: int) -> None:
        """A hold right after a mark: the mark's reads come out of it, up to MARK_LATE_TICKS. Only for holds, never for a
        motion wait, which must last its real ticks."""
        now: int = int(self.bridge.state()['ticks'])
        base: int = self.scheduled if self.scheduled is not None and now - self.scheduled <= MARK_LATE_TICKS else now
        self.until(base + count, now)

    def fresh(self, count: int) -> None:
        """`count` real ticks from now, off the beat schedule: a settle step after a motion must see the clock move."""
        now: int = int(self.bridge.state()['ticks'])
        self.until(now + count, now)

    def sample_fits(self, target: int, current: int) -> bool:
        """A sample that would run past the end of the wait is skipped, unless the last one is two sample costs old, so a
        run of short holds still gets sampled now and then."""
        if current + self.sample_cost <= target or self.sampled_at is None:
            return True
        return current - self.sampled_at >= 2 * self.sample_cost

    def until(self, target: int, now: int | None = None) -> None:
        current: int = int(self.bridge.state()['ticks']) if now is None else now
        while True:
            if self.record_start is not None and current > self.record_start + self.max_ticks:
                raise beats.BeatTimeout('maxTicks ' + str(self.max_ticks) + ' exceeded')
            if current >= target:
                self.scheduled = target
                return
            # `on_tick` can cost several round trips (the gates' projection samples), so the clock is read again after it
            # before the end is checked.
            sampled: bool = self.on_tick is not None and current != self.last_seen and self.sample_fits(target, current)
            if sampled:
                self.last_seen = current
                self.on_tick(current)
                self.sampled_at = current
            else:
                time.sleep(0.03)
            before: int = current
            current = int(self.bridge.state()['ticks'])
            if sampled:
                self.sample_cost = current - before


def wait_ticks_factory(bridge: beats.BridgeClient, record_start: int | None = None, max_ticks: int = 0,
                       on_tick: Callable[[int], None] | None = None) -> TickWaiter:
    return TickWaiter(bridge, record_start, max_ticks, on_tick)


def events_since_factory(bridge: beats.BridgeClient) -> Callable[[int], list[dict]]:
    def events_since(tick: int) -> list[dict]:
        return [event for event in bridge.state().get('events', []) if int(event.get('tick', -1)) >= tick]
    return events_since


def parse_set_reply(reply: str) -> dict:
    fault: re.Match[str] | None = SITE_FAULT.search(reply)
    if fault is not None:
        raise SiteDirty(fault.group(1))
    marker: str = 'ADAPT_QA DEMO SET '
    if marker not in reply:
        raise RuntimeError('Unexpected set reply: ' + reply)
    body: str = reply.split(marker, 1)[1]
    return json.loads(body[body.index('{'):])


def placed_camera(camera: dict, origin: tuple[float, float, float]) -> dict:
    if camera.get('follow') is True:
        return {'x': float(camera['x']), 'y': float(camera['y']), 'z': float(camera['z']), 'yaw': float(camera['yaw']), 'pitch': float(camera['pitch']),
                'follow': True}
    return {'x': origin[0] + float(camera['x']), 'y': origin[1] + float(camera['y']), 'z': origin[2] + float(camera['z']),
            'yaw': float(camera['yaw']), 'pitch': float(camera['pitch'])}


def await_cleared(rcon: beats.RconClient, actor: str, refunds: int) -> None:
    deadline: float = time.monotonic() + CLEAR_TIMEOUT_SECONDS
    while True:
        counts: re.Match[str] | None = PROBE_COUNTS.search(rcon.command('adaptqa demo probe ' + actor))
        if counts is not None and int(counts.group(1)) >= refunds and int(counts.group(2)) == 0:
            return
        if time.monotonic() >= deadline:
            print('[CLEAR] warning: the cleared golem state had not settled after ' + format(CLEAR_TIMEOUT_SECONDS, 'g') + ' s; taking anyway', flush=True)
            return
        time.sleep(CLEAR_POLL_SECONDS)


def claim(rcon: beats.RconClient, actor: str, skill: str, name: str, level: int) -> None:
    target: str = name if ':' in name else skill + ':' + name
    reply: str = rcon.command('adapt set adaptation ' + target + ' ' + str(level) + ' force=true player=' + actor)
    if CLAIM_ACCEPTED not in reply and CLAIM_SET.search(COLOR_CODES.sub('', reply)) is None:
        raise RuntimeError('The claim of ' + name + ' at level ' + str(level) + ' was refused: ' + COLOR_CODES.sub('', reply).strip())


PROOF_CHUNK: re.Pattern[str] = re.compile(r'ADAPT_QA PROOF (\S+) (\d+) (\d+) (.*)')
PROOF_ERROR: re.Pattern[str] = re.compile(r'ADAPT_QA ERROR proof \S+ (\S+): (.*)')
PROOF_TIMEOUT_SECONDS: float = 20.0
PROOF_POLL_SECONDS: float = 0.25
PROOF_TOKENS: itertools.count = itertools.count(1)


def server_log(rcon: beats.RconClient) -> Path | None:
    """The stage's server log, where a fixture reply that missed its RCON response lands."""
    server: object = getattr(getattr(rcon, 'stage', None), 'server', None)
    return server / 'logs' / 'latest.log' if isinstance(server, Path) else None


def proof_reply(text: str, token: str) -> tuple[dict | None, str]:
    """The JSON a chunked `ADAPT_QA PROOF <token>` reply carries, or (None, error) once the fixture refused it."""
    parts: dict[int, str] = {}
    total: int = 0
    for line in text.splitlines():
        error: re.Match[str] | None = PROOF_ERROR.search(line)
        if error and error.group(1) == token:
            return None, error.group(2).strip()
        match: re.Match[str] | None = PROOF_CHUNK.search(line)
        if match and match.group(1) == token:
            parts[int(match.group(2))] = match.group(4).rstrip()
            total = int(match.group(3))
    if not total or len(parts) != total:
        return None, ''
    return json.loads(''.join(parts[index] for index in range(total))), ''


def proof(rcon: beats.RconClient, subcommand: str, player: str, *arguments: str) -> dict:
    """`adaptqa proof <subcommand> <player> ... <token>`, whose reply comes on the fixture's own thread: read from the
    RCON response or, when it came later, from the server log."""
    token: str = 'cam' + str(int(time.time())) + 'x' + str(next(PROOF_TOKENS))
    log: Path | None = server_log(rcon)
    offset: int = log.stat().st_size if log is not None and log.is_file() else 0
    value, error = proof_reply(rcon.command(' '.join(('adaptqa proof', subcommand, player, *arguments, token))), token)
    deadline: float = time.monotonic() + PROOF_TIMEOUT_SECONDS
    while value is None and not error and log is not None and time.monotonic() < deadline:
        time.sleep(PROOF_POLL_SECONDS)
        with log.open('rb') as handle:
            handle.seek(offset)
            value, error = proof_reply(handle.read().decode('utf-8', errors='replace'), token)
    if error:
        raise RuntimeError('adaptqa proof ' + subcommand + ' ' + player + ': ' + error)
    if value is None:
        raise RuntimeError('adaptqa proof ' + subcommand + ' ' + player + ' gave no reply within ' + format(PROOF_TIMEOUT_SECONDS, 'g') + ' s')
    return value


def reset_player(rcon: beats.RconClient, player: str) -> dict:
    """Undoes everything an earlier take on this stage left on the player (mutations, Masterworks, masteries, learned
    adaptations, cooldowns, rigged configs, golems, minions, pets, vanilla state, Adapt data), so no job leaks into the
    next: a Masterwork from one take refused a later take's mutation."""
    result: dict = proof(rcon, 'reset', player)
    if result.get('ok') is not True:
        raise RuntimeError('The reset of ' + player + ' did not finish: ' + json.dumps(result)[:300])
    return result


def stage_level(rcon: beats.RconClient, actor: str, level_up: dict) -> dict:
    """Puts the skill `short` XP under the rank the take reaches, so the on-camera action crosses it and the real
    level-up plays. The XP to the rank is read from the skill line at the rank and one below it, then topped up with an
    administrative award (no multipliers) and checked."""
    skill: str = str(level_up['skill'])
    level: int = int(level_up['level'])
    short: float = float(level_up['short'])
    threshold: float = float(proof(rcon, 'skill', actor, skill, str(level))['xp'])
    base: float = float(proof(rcon, 'skill', actor, skill, str(level - 1))['xp'])
    missing: float = threshold - base - short
    if missing > 0:
        rcon.command('adapt add xp ' + skill + ' ' + format(missing, '.4f') + ' player=' + actor)
    line: dict = proof(rcon, 'probe', actor)['skills'][skill.removeprefix('adapt:')]
    held: float = float(line['xp']) + float(line.get('pooledXp', 0.0))
    if not threshold - short - 1e-3 <= held < threshold:
        raise RuntimeError(f'{skill} holds {held:g} xp, not just under the {threshold:g} of level {level}')
    return {'skill': skill, 'level': level, 'threshold': threshold, 'xp': held}


def setup(rcon: beats.RconClient, entry: choreography.Entry, command: str) -> str:
    """Runs one grant or pre command; a fixture refusal stops the take before anything is filmed."""
    reply: str = COLOR_CODES.sub('', rcon.command(command)).strip()
    if reply.startswith('ADAPT_QA ERROR'):
        raise SetupFailed(f'{entry.id} setup failed for {command}: {reply}')
    return reply


def prepare_take(studio: RecordStudio, entry: choreography.Entry, skill: str) -> dict:
    rcon: beats.RconClient = studio.rcon
    actor: str = studio.actor
    if entry.opponent and studio.opponent_bridge is None:
        raise RuntimeError(entry.id + ' needs the opponent client, but it is not running')
    reset_player(rcon, actor)
    if entry.opponent:
        reset_player(rcon, studio.opponent)
    set_info: dict = parse_set_reply(rcon.command(set_command(entry, studio.site, studio.key)))
    origin: dict = set_info['origin']
    studio.origin = (float(origin['x']), float(origin['y']), float(origin['z']))
    studio.world = str(origin['world'])
    for command in world_state(entry, studio.world, studio.night_time):
        rcon.command(command)
    if int(set_info.get('cleared', 0)) > 0:
        await_cleared(rcon, studio.actor, int(set_info.get('refunds', 0)))
    rcon.command('adaptqa demo actor ' + actor)
    if entry.opponent:
        rcon.command('adaptqa demo actor ' + studio.opponent + ' opponent')
    elif studio.opponent_bridge is not None:
        rcon.command('adaptqa demo park ' + studio.opponent)
    rcon.command('adaptqa demo sparring')
    rcon.command('adaptqa demo reset-probes ' + actor)
    if entry.opponent:
        rcon.command('adaptqa demo reset-probes ' + studio.opponent)
    # A player can only configure an ability they have learned. A control leaves
    # that ability unlearned, while preferences on prerequisites still apply.
    own_preference = 'adaptqa demo preference {actor} ' + entry.id + ' '
    for command in entry.grants:
        if not command.startswith(own_preference):
            setup(rcon, entry, beats.fill_names(command, actor, studio.opponent))
    for prerequisite in entry.prerequisites:
        claim(rcon, actor, prerequisite.skill, prerequisite.name, prerequisite.level)
    if entry.showcase is None and entry.claim:
        claim(rcon, actor, skill, entry.id, entry.level)
    for command in entry.grants:
        if command.startswith(own_preference) and (entry.claim or any(
                grant.startswith('adaptqa demo learn {actor} ' + entry.id + ' ') for grant in entry.grants)):
            setup(rcon, entry, beats.fill_names(command, actor, studio.opponent))
    # The start pose comes before `pre`, so a walk-in planned there already knows where the actor stands.
    if entry.start is not None:
        setup(rcon, entry, start_pose(studio.origin, studio.world, actor, entry.start))
    for command in entry.pre:
        reply = setup(rcon, entry, beats.fill_names(command, actor, studio.opponent))
        if command == 'adaptqa demo village-approach {actor}':
            anchor = re.search(r'ADAPT_QA DEMO VILLAGE_APPROACH .* origin=(-?\d+),(-?\d+),(-?\d+)', reply)
        elif command == 'adaptqa demo ruin-interior {actor}':
            # The structure search teleports the player away from the initial set.
            # Offsets for the placed table use the actor block, not the structure centre.
            anchor = re.search(r'ADAPT_QA DEMO RUIN_INTERIOR .* structure=minecraft:ancient_city .*'
                               r' actor=(-?\d+),(-?\d+),(-?\d+) .*grindstoneReference=true\b', reply)
        else:
            continue
        if not anchor:
            raise SetupFailed('Missing site position for ' + command + ': ' + reply)
        studio.origin = tuple(map(float, anchor.groups()))
        origin.update(zip(('x', 'y', 'z'), studio.origin))
    if entry.level_up is not None:
        set_info['levelUp'] = stage_level(rcon, actor, entry.level_up)
    rcon.command('adaptqa demo sync ' + actor)
    if entry.opponent:
        rcon.command('adaptqa demo sync ' + studio.opponent)
    return set_info


def release_keys(studio: RecordStudio) -> None:
    studio.bridge.command('release')
    if studio.opponent_bridge is not None:
        studio.opponent_bridge.command('release')
