"""Isolated Multiplexor server for recording: Adapt plus AdaptGameplayFixture, RCON, offline mode, a pack port and a clone
of the natural site template (recorder.world). Every stage and lane is registered in build/demo/stages.json before it
exists, so a crashed run is still cleaned by clean(), and teardown never touches an instance, process or folder the
registry does not list."""
from __future__ import annotations

import base64
import contextlib
import fcntl
import hashlib
import json
import os
import re
import secrets
import shutil
import signal
import subprocess
import sys
import threading
import time
from collections.abc import Iterator
from dataclasses import dataclass, field
from pathlib import Path

ROOT: Path = Path(__file__).resolve().parents[5]
UI: Path = ROOT / 'bukkit' / 'src' / 'test' / 'client' / 'ui'
if str(UI) not in sys.path:
    sys.path.insert(0, str(UI))
import offline_adapt
import uiclient as ui

from . import jobs

STATE: Path = ROOT / 'build' / 'demo'
LANES: Path = STATE / 'lanes'
PREFIX: str = 'adapt-demo-'
CLIENT_MC: str = '26.4'
VIEW_DISTANCE: int = 12
CONSUMER: str = 'plugin'
TAG: re.Pattern[str] = re.compile(r'[a-z0-9]+(-[a-z0-9]+)*')
# Locator bar off (it draws on the observer HUD); natural regeneration off so health reads show the damage a take dealt;
# advancement chat off. Set in both site worlds; a take that needs regeneration turns it back on in its pre.
GAME_RULES: tuple[str, ...] = ('locator_bar false', 'natural_health_regeneration false', 'show_advancement_messages false')
SITE_WORLDS: tuple[str, ...] = ('minecraft:overworld', 'minecraft:the_nether')
# Adapt settings for filming: no unlock toast over the first frames, XP from the fixture's spawned mobs, the short
# replace and bone-meal windows the takes' quick re-runs need, and XP paid on the action instead of pooled for up to
# 30 s, so a filmed level-up follows the action that crossed the threshold. The action-bar XP and level lines start off;
# Stage.hud turns them on for the takes they are the subject of.
HUD_KEYS: tuple[str, ...] = ('actionbarNotifyXp', 'actionbarNotifyLevel', 'actionbarNotifyMasterLevel')
ADAPT_TOP_LEVEL: str = 'advancementUnlockToasts = false\nrewardSpawnedMobKills = true\n' + ''.join(f'{key} = false\n' for key in HUD_KEYS)
ADAPT_TABLES: str = '\n[xpIntegrity]\nreplaceDenyTtlMillis = 1000\nbonemealTtlMillis = 1000\npooledPayoutEnabled = false\n'
COMMAND_FAILURES: tuple[str, ...] = ('Unknown or incomplete command', 'Incorrect argument', 'Unknown command', 'An unexpected error')
# The two filmed accounts. Every recording shows them in their own signed skins (CONTRACT section 9).
ACTOR_NAME: str = 'Magic_Psycho'
OPPONENT_NAME: str = 'Psycho_Magic'
STUDIO_PLAYERS: tuple[str, ...] = (ACTOR_NAME, OPPONENT_NAME)
FIXTURE_DATA: str = 'AdaptGameplayFixture'
SKIN_STAGE: str = 'studio-skins'


def skin_folder() -> Path:
    return Path(os.environ.get('ADAPT_DEMO_SKIN') or STATE / 'skin').expanduser()


def skin_file(name: str) -> Path:
    """The cached signed skin of a studio account, checked to name that account."""
    path: Path = skin_folder() / f'{name}.json'
    if not path.is_file():
        raise FileNotFoundError(f'No signed skin for {name} at {path}; export it from an online stage (adaptqa demo skin-export)')
    try:
        named: object = json.loads(path.read_text(encoding='utf-8')).get('name')
    except (OSError, ValueError, AttributeError):
        raise ValueError(f'{path} is not a skin export') from None
    if named != name:
        raise ValueError(f'{path} names {named!r}, not {name}')
    return path


def skin_hash(name: str) -> str:
    """The texture hash of a studio account's skin: the last path segment of the SKIN url in its signed textures value."""
    path: Path = skin_file(name)
    for item in json.loads(path.read_text(encoding='utf-8')).get('properties', []):
        if isinstance(item, dict) and item.get('name') == 'textures':
            try:
                url: str = str(json.loads(base64.b64decode(item['value']))['textures']['SKIN']['url'])
            except (KeyError, TypeError, ValueError):
                raise ValueError(f'{path} has an unreadable textures value') from None
            return url.rstrip('/').rsplit('/', 1)[-1]
    raise ValueError(f'{path} has no textures property')


def stage_skins(server: Path) -> None:
    """Copies both studio skins into the fixture's data folder, where DemoSkin applies them at pre-login."""
    folder: Path = server / 'plugins' / FIXTURE_DATA / SKIN_STAGE
    folder.mkdir(parents=True, exist_ok=True)
    for name in STUDIO_PLAYERS:
        skin_hash(name)
        shutil.copy2(skin_file(name), folder / f'{name}.json')


def multiplexor() -> Path:
    return Path(os.environ.get('ADAPT_DEMO_MULTIPLEXOR') or ROOT.parent / 'ServerMultiplexor').resolve()


def newest(directory: Path, pattern: str, variable: str) -> Path:
    jars: list[Path] = sorted(directory.glob(pattern), key=lambda path: path.stat().st_mtime) if directory.is_dir() else []
    if not jars:
        raise FileNotFoundError(f'No {pattern} in {directory}; build it or set {variable}')
    return jars[-1]


def configured_jar(variable: str, default: Path | None = None) -> Path | None:
    value: str = os.environ.get(variable, '')
    if not value:
        return default
    path: Path = Path(value).expanduser()
    if not path.is_file():
        raise FileNotFoundError(f'{variable}={value} is not a file')
    return path


def server_jar() -> Path:
    return configured_jar('ADAPT_DEMO_SERVER_JAR') or newest(ROOT / 'build' / 'libs', 'Adapt v* [[]CraftBukkit] *26.4.jar',
                                                             'ADAPT_DEMO_SERVER_JAR')


def fixture_jar() -> Path:
    jar: Path | None = configured_jar('ADAPT_DEMO_FIXTURE_JAR', ROOT / 'build' / 'libs' / 'AdaptGameplayFixture.jar')
    assert jar is not None
    if not jar.is_file():
        raise FileNotFoundError(f'{jar} is missing; build AdaptGameplayFixture or set ADAPT_DEMO_FIXTURE_JAR')
    return jar


def installed(jars: dict[str, Path | None]) -> dict:
    """Paths and sha256 digests of jars at the moment they are installed, for the receipts of every take that runs on them."""
    digests: dict[str, str | None] = {}
    for name, path in jars.items():
        if path is None:
            digests[name] = None
            continue
        with path.open('rb') as reader:
            digests[name] = hashlib.file_digest(reader, 'sha256').hexdigest()
    return {'jars': {name: None if path is None else str(path) for name, path in jars.items()}, 'sha256': digests}


# The Multiplexor runs one network command at a time across every consumer and refuses the rest with this line.
MUX_BUSY: str = 'Another network command is running'
MUX_BUSY_TRIES: int = 30
MUX_BUSY_PAUSE: float = 2.0


def mux(*arguments: str, timeout: int = 1800) -> str:
    root: Path = multiplexor()
    STATE.mkdir(parents=True, exist_ok=True)
    for attempt in range(MUX_BUSY_TRIES):
        result: subprocess.CompletedProcess[str] = subprocess.run([str(root / 'start.sh'), '--consumer', CONSUMER, *arguments],
                                                                  cwd=root, capture_output=True, text=True, timeout=timeout, check=False)
        with (STATE / 'multiplexor.log').open('a') as handle:
            handle.write('$ ' + ' '.join(arguments) + '\n' + result.stdout + result.stderr + '\n')
        if result.returncode == 0 or MUX_BUSY not in result.stdout + result.stderr or attempt == MUX_BUSY_TRIES - 1:
            break
        time.sleep(MUX_BUSY_PAUSE)
    if result.returncode != 0:
        raise RuntimeError('Multiplexor ' + ' '.join(arguments) + ' failed: ' + (result.stdout + result.stderr).strip()[-1500:])
    return result.stdout.strip()


@contextlib.contextmanager
def registry() -> Iterator[dict]:
    """The stages.json record under an exclusive lock; changes to the yielded dict are saved on exit."""
    STATE.mkdir(parents=True, exist_ok=True)
    path: Path = STATE / 'stages.json'
    with (STATE / 'stages.lock').open('a') as lock:
        fcntl.flock(lock.fileno(), fcntl.LOCK_EX)
        try:
            data: dict = json.loads(path.read_text()) if path.is_file() else {}
            data.setdefault('stages', {})
            data.setdefault('lanes', {})
            yield data
            pending: Path = path.with_suffix('.tmp')
            pending.write_text(json.dumps(data, indent=2) + '\n')
            pending.replace(path)
        finally:
            fcntl.flock(lock.fileno(), fcntl.LOCK_UN)


def listed_instances() -> list[str]:
    return [line.split()[0] for line in mux('instance', 'list').splitlines() if line.strip()]


def owned_instance(name: str) -> Path:
    """The folder of a registered instance, after checking it is the isolated one this recorder named."""
    if not name.startswith(PREFIX):
        raise PermissionError(f'{name} is not a recorder instance')
    server: Path = Path(mux('instance', 'path', name).splitlines()[-1]).resolve()
    if not server.is_relative_to(multiplexor()) or server.name != name:
        raise PermissionError(f'{name} resolved to {server}, outside the Multiplexor or under another name')
    source: Path = server / '.server-source'
    if not source.is_file() or 'isolated=true' not in source.read_text():
        raise PermissionError(f'{name} is not an isolated instance')
    return server


def reap_lane(name: str, entry: dict) -> list[str]:
    """Kills the client JVMs started with this lane's game folder and deletes the lane folder."""
    errors: list[str] = []
    folder: Path = Path(entry['dir']).resolve()
    if not folder.is_relative_to(LANES.resolve()) or folder.name != name:
        return [f'Lane {name} folder {folder} is outside {LANES}; left alone']
    game: Path = folder / 'game'
    for sig in (signal.SIGTERM, signal.SIGKILL):
        pids: list[int] = ui.client_pids(game)
        if not pids:
            break
        for pid in pids:
            with contextlib.suppress(ProcessLookupError):
                os.kill(pid, sig)
        deadline: float = time.monotonic() + 10
        while ui.client_pids(game) and time.monotonic() < deadline:
            time.sleep(0.25)
    if ui.client_pids(game):
        errors.append(f'Lane {name} client still alive')
        return errors
    log: Path = folder / 'client.log'
    if log.is_file():
        (STATE / 'logs').mkdir(parents=True, exist_ok=True)
        shutil.copy2(log, STATE / 'logs' / f'{name}-{int(time.time())}.log')
    shutil.rmtree(folder, ignore_errors=True)
    if folder.exists():
        errors.append(f'Lane {name} folder still present')
    return errors


class Console:
    """RCON shared by every lane on a stage; satisfies beats.RconClient."""

    def __init__(self, port: int, password: str):
        self.rcon: ui.Rcon = ui.Rcon(port, password)
        self.lock: threading.Lock = threading.Lock()

    def command(self, text: str) -> str:
        with self.lock:
            return self.rcon.command(text)

    def close(self) -> None:
        with self.lock:
            self.rcon.close()


@dataclass
class Stage:
    tag: str
    name: str
    platform: str
    mc: str
    server: Path
    port: int
    rcon_port: int
    pack_port: int
    console: Console
    destroyed: bool = field(default=False)
    build: dict = field(default_factory=dict)
    site: str | None = None
    hud_shown: bool = False

    @classmethod
    def create(cls, tag: str) -> Stage:
        """A recording stage on a clone of the site template that world.json names. Refuses a fixture jar whose site
        files differ from the checked-out ones, since its sets would build somewhere the lint did not check."""
        import sites
        from . import world
        if not TAG.fullmatch(tag):
            raise ValueError(f'Stage tag {tag!r} must be lowercase letters, digits and single dashes')
        for player in STUDIO_PLAYERS:
            skin_hash(player)
        settings: dict = sites.read_world(sites.SITES)
        stage: Stage = world.open_stage(tag, world.default_template(sites.SITES), world.plugins(),
                                        name=f'{PREFIX}{tag}-paper-{CLIENT_MC.replace(".", "-")}',
                                        expected_sha256=str(settings['manifestSha256']))
        try:
            running: str = str(world.worlds(stage).get('sitesSha256'))
            if running != sites.sites_sha256():
                raise RuntimeError(f'{stage.name}: the fixture jar carries sitesSha256 {running}, the site files are '
                                   f'{sites.sites_sha256()}; rebuild the fixture jar')
            for name in SITE_WORLDS:
                for rule in GAME_RULES:
                    stage.rcon(f'execute in {name} run gamerule {rule}')
        except BaseException:
            stage.destroy()
            raise
        return stage

    def hud(self, shown: bool) -> None:
        """Adapt's action-bar XP and level lines, through adapt.toml and `adapt config reload`; only when they change."""
        if shown == self.hud_shown:
            return
        config: Path = self.server / 'plugins' / 'Adapt' / 'adapt.toml'
        text: str = config.read_text(encoding='utf-8')
        for key in HUD_KEYS:
            line: str = f'{key} = {"true" if shown else "false"}'
            text, count = re.subn(rf'^{key}\s*=.*$', line, text, count=1, flags=re.M)
            if count == 0:
                text = line + '\n' + text
        config.write_text(text, encoding='utf-8')
        self.rcon('adapt config reload')
        self.hud_shown = shown

    def rcon(self, text: str) -> str:
        reply: str = self.console.command(text)
        if any(failure in reply for failure in COMMAND_FAILURES):
            raise RuntimeError(f'{self.name}: {text!r} failed: {reply[:500]}')
        return reply

    def destroy(self) -> list[str]:
        """Closes this stage's registered lanes, stops and deletes the instance and drops it from the registry."""
        if self.destroyed:
            return []
        self.console.close()
        errors: list[str] = destroy_registered(self.name)
        self.destroyed = not errors
        return errors


def stop_console(name: str, server: Path) -> None:
    """Let the isolated server flush its world and plugins before Multiplexor removes it."""
    from . import world
    properties: Path = server / 'server.properties'
    config: dict[str, str] = ui.server_properties(properties) if properties.is_file() else {}
    password: str = config.get('rcon.password', '')
    if not password or not config.get('rcon.port', '').isdigit():
        # A disposable stage whose setup failed before RCON was configured.
        if name in mux('runtime', 'list').splitlines():
            mux('runtime', 'stop', name, timeout=180)
        return
    console = Console(int(config['rcon.port']), password)
    try:
        try:
            while True:
                reply = re.sub(r'§.', '', console.command('minecraft:list'))
                count = re.search(r'\b(\d+)\s+of a max of\s+\d+|\b(\d+)\s*/\s*\d+', reply)
                if count is None:
                    raise RuntimeError(f'{name}: could not verify that the studio is empty: {reply[:180]}')
                if int(count.group(1) or count.group(2)) == 0:
                    break
                time.sleep(2.0)
            console.command('stop')
        except (ConnectionError, OSError):
            # RCON may disconnect before the final reply or the stage may have stopped already.
            pass
    finally:
        console.close()
    world.wait_unlocked(server / config.get('level-name', 'world') / 'session.lock')
    wait_stopped(name)


def wait_stopped(name: str, timeout: float = 180.0) -> None:
    deadline = time.monotonic() + timeout
    while name in mux('runtime', 'list').splitlines():
        if time.monotonic() >= deadline:
            raise TimeoutError(f'{name} is still running after stop')
        time.sleep(1.0)


def remove_instance(name: str) -> list[str]:
    """Stops and deletes the Multiplexor instance `name` when it is listed and is an isolated recorder instance."""
    try:
        with ui.machine_lock('multiplexor', 600):
            if name in listed_instances():
                server: Path = owned_instance(name)
                stop_console(name, server)
                log: Path = server / 'logs' / 'latest.log'
                if log.is_file():
                    (STATE / 'logs').mkdir(parents=True, exist_ok=True)
                    shutil.copy2(log, STATE / 'logs' / f'{name}-{int(time.time())}.log')
                mux('instance', 'delete', name)
    except (RuntimeError, PermissionError, OSError, subprocess.TimeoutExpired) as failure:
        return [f'{name}: {failure}']
    return []


def take_over(entry: dict) -> int | None:
    """Claims a registry row for teardown, to be called inside the registry lock: unless a live run elsewhere owns it,
    the row is marked as being removed by this process, so a concurrent clean sees a live owner and leaves it alone.
    Returns the live owner's pid when there is one."""
    owner: int | None = running_elsewhere(entry)
    if owner is None:
        entry.update(owner=os.getpid(), state='removing')
    return owner


def drop_if_ours(section: str, name: str) -> None:
    with registry() as data:
        if data[section].get(name, {}).get('owner') == os.getpid():
            data[section].pop(name)


def destroy_registered(name: str) -> list[str]:
    """Tears down a registered stage, its lanes and its instance, provided its owning run is this one or has ended. The
    decision is taken on the current row inside the registry lock, never on an earlier read."""
    errors: list[str] = []
    lanes: dict[str, dict] = {}
    with registry() as data:
        entry: dict | None = data['stages'].get(name)
        if entry is None:
            return [f'{name} is not registered; left alone']
        if (owner := take_over(entry)) is not None:
            return [f'{name} is still running under recorder pid {owner}; left alone']
        for lane, info in data['lanes'].items():
            if info.get('stage') != name:
                continue
            if (lane_owner := take_over(info)) is not None:
                errors.append(f'Lane {lane} is still running under recorder pid {lane_owner}; left alone')
            else:
                lanes[lane] = dict(info)
    for lane, info in lanes.items():
        lane_errors: list[str] = reap_lane(lane, info)
        errors += lane_errors
        if not lane_errors:
            drop_if_ours('lanes', lane)
    errors += remove_instance(name)
    if not errors:
        drop_if_ours('stages', name)
    return errors


def running_elsewhere(entry: dict) -> int | None:
    """The pid of the live recorder process that owns a registry entry, when it is not this one."""
    owner: object = entry.get('owner')
    if isinstance(owner, int) and owner != os.getpid() and jobs.alive(owner):
        return owner
    return None


def clean() -> list[str]:
    """Removes every stage and lane the registry lists whose owning run has ended, and nothing else."""
    with registry() as data:
        names: list[str] = list(data['stages'])
        lane_names: list[str] = list(data['lanes'])
    errors: list[str] = []
    for name in names:
        errors += [error for error in destroy_registered(name) if not error.endswith('is not registered; left alone')]
    for lane in lane_names:
        with registry() as data:
            info: dict | None = data['lanes'].get(lane)
            if info is None or info.get('stage') in data['stages']:
                continue
            if (owner := take_over(info)) is not None:
                errors.append(f'Lane {lane} is still running under recorder pid {owner}; left alone')
                continue
            claimed: dict = dict(info)
        lane_errors: list[str] = reap_lane(lane, claimed)
        errors += lane_errors
        if not lane_errors:
            drop_if_ours('lanes', lane)
    return errors
