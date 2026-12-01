import base64
import contextlib
import fcntl
import hashlib
import json
import os
import re
import secrets
import shutil
import subprocess
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path
from typing import Iterator, TextIO

ROOT: Path = Path(__file__).resolve().parents[4]
sys.path.insert(0, str(ROOT / 'bukkit' / 'src' / 'test' / 'client'))
import choreography
import footage_client
import run as clientqa

CLIENT_VERSION: str = '26.2'
SERVER_VERSION: str = '26.3'
IRIS_WORLD: str = 'adapt_demo'
WORLD_PENDING: str = 'ADAPT_QA DEMO WORLD PENDING'
LOCATE_PENDING: str = 'ADAPT_QA DEMO LOCATE PENDING'
IRIS_PACK: str = 'overworld'
IRIS_PACK_SOURCE: Path = clientqa.CHECKOUT.parent.parent / 'IrisDimensions' / IRIS_PACK
IRIS_PACK_ENV: str = 'ADAPT_DEMO_IRIS_PACK'
SEED: int = 78264193
LOCATE_GRIDS: dict[str, tuple[int, int]] = {choreography.OVERWORLD: (6144, 256), choreography.NETHER: (1536, 64)}
LOCATE_TIMEOUT: float = 600.0
SITE_CACHE: str = 'site-cache.json'
MODELS_FILE: str = 'models.toml'
MODELS_CACHE_PREFIX: str = 'models-cache-'
WARM_SKILLS: tuple[str, ...] = ('golemancy',)
TABLE_HEADER: re.Pattern[str] = re.compile(r'^\[([^\]\n]+)\]', re.MULTILINE)
TPS_MINIMUM: float = 19.0
TPS_TIMEOUT: float = 180.0
TPS_LINE: re.Pattern[str] = re.compile(r'TPS from last ([^:]*):(.*)')
TPS_VALUE: re.Pattern[str] = re.compile(r'\d+(?:[.,]\d+)?')
COLOR_CODES: re.Pattern[str] = re.compile(r'\u00a7[0-9a-fk-orx]|\x1b\[[0-9;]*m', re.IGNORECASE)
OPPONENT: str = 'AQAOpponent'
LOCKS: Path = ROOT / 'build' / 'demo'
VIA_FOLDER: Path = LOCKS / 'via'
VIA_PLUGINS: tuple[str, ...] = ('ViaVersion.jar', 'ViaBackwards.jar')
IRIS_LIBRARIES: Path = LOCKS / 'iris-libraries'
STUDIO_ACTOR_REPLY: str = 'ADAPT_QA DEMO STUDIO_ACTOR '
FOOTAGE_MARKER: str = '.adapt-footage'
PORT_ATTEMPTS: int = 64
BRIDGE_JAR: str = 'adapt-client-qa.jar'
ADAPT_JAR: str = 'Adapt.jar'
FIXTURE_JAR: str = 'AdaptGameplayFixture.jar'
ADAPT_MOD: str = 'AdaptMod.jar'
GRADLE_LOCK_ENV: str = 'ADAPT_DEMO_GRADLE_LOCK'
NOTIFY_KEYS: tuple[str, ...] = ('actionbarNotifyXp', 'actionbarNotifyLevel', 'actionbarNotifyMasterLevel')
SPAWNED_MOB_KEYS: tuple[str, ...] = ('rewardSpawnedMobKills',)
PROVENANCE_TABLE: str = 'xpIntegrity'
PROVENANCE_WINDOWS: tuple[str, ...] = ('replaceDenyTtlMillis', 'bonemealTtlMillis')
PROVENANCE_WINDOW_MILLIS: str = '1000'
DISCOVERY_SKILL: str = 'discovery'
SKILL_SWITCH: str = 'enabled'
TOML_TABLE: re.Pattern[str] = re.compile(r'^\[', re.MULTILINE)
RCON_TIMEOUT: float = 180.0
WORLD_TIMEOUT: float = 600.0
CLIENT_TIMEOUT: float = 360.0
SKIN_TIMEOUT: float = 30.0
SKIN_POLL: float = 0.5
SKIN_FOLDER: str = 'skin'
SKIN_STAGE: str = 'studio-skin.json'
SKIN_REPLY: str = 'ADAPT_QA DEMO SKIN '
FIXTURE_DATA: str = 'AdaptGameplayFixture'
WINDOW_FIT_TIMEOUT: float = 5.0
WINDOW_FIT_POLL: float = 0.05
CURSOR_NORMAL: int = 212993
RUNTIME_EXIT_TIMEOUT: float = 120.0
RUNTIME_POLL: float = 1.0
START_RETRY_SECONDS: float = 5.0
WARM_UP_SET: str = 'arena'
WARM_UP_TICKS: int = 400
PRISM_LOG: Path = clientqa.PRISM / 'logs' / 'PrismLauncher-0.log'
LAUNCH_WATCH: float = 15.0
RESCAN_WAIT: float = 180.0
IRIS_LIBS: Path = clientqa.CHECKOUT.parent / 'Iris' / 'build' / 'libs'
IRIS_LIBS_ENV: str = 'ADAPT_DEMO_IRIS_LIBS'
IRIS_DENIALS: tuple[str, ...] = ('denied', 'locked', 'cannot', 'restart', 'could not find', 'already exists', 'exception raised')




class BridgeTimeout(RuntimeError):
    pass


class LaneBusy(RuntimeError):
    pass


class DemoRcon(clientqa.Rcon):
    def __init__(self, server: Path, timeout: float = RCON_TIMEOUT) -> None:
        super().__init__(server)
        self.connection.settimeout(timeout)

    def command(self, text: str) -> str:
        response: str = super().command(text)
        if 'ADAPT_QA ERROR' in response:
            raise RuntimeError(text + ': ' + response.split('ADAPT_QA ERROR', 1)[1].strip())
        return response


class DemoBridge(clientqa.Bridge):
    def request(self, operation: dict | None = None, *, timeout: float = 10.0) -> dict:
        try:
            return super().request(operation, timeout=timeout)
        except urllib.error.HTTPError as failure:
            raise bridge_failure(failure, 'state' if operation is None else str(operation.get('op'))) from failure

    def export_status(self) -> dict:
        request: urllib.request.Request = urllib.request.Request(self.url + '/export-status', headers={'X-Adapt-QA-Token': self.token})
        try:
            with urllib.request.urlopen(request, timeout=10) as response:
                return json.load(response)
        except urllib.error.HTTPError as failure:
            raise bridge_failure(failure, 'export-status') from failure


def bridge_failure(failure: urllib.error.HTTPError, label: str) -> RuntimeError:
    body: str = failure.read().decode('utf-8', errors='replace')
    if failure.code == 504:
        return BridgeTimeout(label + ' timed out: ' + body)
    return RuntimeError(label + ' rejected with HTTP ' + str(failure.code) + ': ' + body)


def iris_jar(libs: Path | None = None) -> Path:
    folder: Path = libs if libs is not None else Path(os.environ.get(IRIS_LIBS_ENV) or IRIS_LIBS)
    candidates: list[Path] = [path for path in folder.glob('Iris*.jar')
                              if not path.name.endswith(('-sources.jar', '-javadoc.jar', '-api.jar'))]
    if not candidates:
        raise RuntimeError('No Iris jar under ' + str(folder) + '; set ' + IRIS_LIBS_ENV + ' to its folder')
    return max(candidates, key=lambda path: path.stat().st_mtime)


def iris_pack() -> Path:
    pack: Path = Path(os.environ.get(IRIS_PACK_ENV) or IRIS_PACK_SOURCE)
    if not (pack / 'dimensions' / (IRIS_PACK + '.json')).is_file():
        raise RuntimeError('Iris ' + IRIS_PACK + ' pack missing at ' + str(pack) + '; set ' + IRIS_PACK_ENV + ' to its folder')
    return pack


def install_pack(source: Path, packs: Path) -> Path:
    target: Path = packs / IRIS_PACK
    shutil.copytree(source, target, ignore=shutil.ignore_patterns('.git', '.iris'), dirs_exist_ok=True)
    return target


def models_cache(jar: Path) -> Path | None:
    if not jar.is_file():
        return None
    with jar.open('rb') as handle:
        digest: str = hashlib.file_digest(handle, 'sha256').hexdigest()
    return LOCKS / (MODELS_CACHE_PREFIX + digest[:12] + '.toml')


def restore_models(adapt: Path, cache: Path) -> bool:
    if not cache.is_file():
        return False
    adapt.mkdir(parents=True, exist_ok=True)
    shutil.copy2(cache, adapt / MODELS_FILE)
    return True


def model_tables(text: str) -> set[str]:
    return set(TABLE_HEADER.findall(text))


def keep_models(adapt: Path, cache: Path, restored: bool) -> bool:
    source: Path = adapt / MODELS_FILE
    if not source.is_file() or source.stat().st_size == 0:
        return False
    if not restored and cache.is_file() and not model_tables(cache.read_text(encoding='utf-8')) <= model_tables(source.read_text(encoding='utf-8')):
        return False
    cache.parent.mkdir(parents=True, exist_ok=True)
    partial: Path = cache.with_name(cache.name + '.' + str(os.getpid()) + '.part')
    try:
        shutil.copy2(source, partial)
        os.replace(partial, cache)
    finally:
        partial.unlink(missing_ok=True)
    prune_models(cache)
    return True


def prune_models(kept: Path) -> None:
    for stale in kept.parent.glob(MODELS_CACHE_PREFIX + '*.toml'):
        if stale != kept:
            stale.unlink(missing_ok=True)


def warm_command(skill: str) -> str | None:
    return 'adaptqa demo warm' if skill in WARM_SKILLS else None


def switch_off(config: Path, keys: tuple[str, ...], value: str = 'false') -> None:
    text: str = config.read_text(encoding='utf-8')
    table: re.Match[str] | None = TOML_TABLE.search(text)
    split: int = len(text) if table is None else table.start()
    head: str = text[:split]
    for key in keys:
        head, count = re.subn(r'^' + re.escape(key) + r'\s*=.*$', key + ' = ' + value, head, count=1, flags=re.MULTILINE)
        if count != 1:
            raise RuntimeError(key + ' missing from ' + str(config))
    config.write_text(head + text[split:], encoding='utf-8')


def set_in_table(config: Path, table: str, keys: tuple[str, ...], value: str) -> None:
    """Sets keys inside one [table] of a TOML file. Stages shorten the replace-deny and bone meal windows so a retake on
    the same spot is not refused as farmed."""
    text: str = config.read_text(encoding='utf-8')
    header: re.Match[str] | None = re.search(r'^\[' + re.escape(table) + r'\]\s*$', text, re.MULTILINE)
    if header is None:
        raise RuntimeError('[' + table + '] missing from ' + str(config))
    following: re.Match[str] | None = TOML_TABLE.search(text, header.end())
    end: int = len(text) if following is None else following.start()
    body: str = text[header.end():end]
    for key in keys:
        body, count = re.subn(r'^' + re.escape(key) + r'\s*=.*$', key + ' = ' + value, body, count=1, flags=re.MULTILINE)
        if count != 1:
            raise RuntimeError(key + ' missing from [' + table + '] in ' + str(config))
    config.write_text(text[:header.end()] + body + text[end:], encoding='utf-8')


def seed_iris_libraries(target: Path, source: Path = IRIS_LIBRARIES) -> None:
    """Copies a cached Iris library tree into a burner before its first boot, so Iris starts without its download
    repositories (one of them no longer resolves)."""
    if source.is_dir():
        shutil.copytree(source, target, dirs_exist_ok=True)


def parse_plate(reply: str) -> tuple[float, float, float]:
    marker: str = 'ADAPT_QA DEMO PLATE '
    if marker not in reply:
        raise RuntimeError('Unexpected plate reply: ' + reply)
    parts: list[str] = reply.split(marker, 1)[1].split()
    return float(parts[0]), float(parts[1]), float(parts[2])


def parse_locate(reply: str) -> tuple[int, int, str]:
    marker: str = 'ADAPT_QA DEMO LOCATE '
    if marker not in reply:
        raise RuntimeError('Unexpected locate reply: ' + reply)
    parts: list[str] = reply.split(marker, 1)[1].split()
    if len(parts) < 3:
        raise RuntimeError('Incomplete locate reply: ' + reply)
    return int(parts[0]), int(parts[1]), parts[2]


def await_world(rcon: DemoRcon, name: str, timeout: float, poll: float = 2.0) -> None:
    deadline: float = time.monotonic() + timeout
    while True:
        reply: str = rcon.command('adaptqa demo world ' + name)
        if WORLD_PENDING not in reply:
            return
        if time.monotonic() >= deadline:
            raise RuntimeError('Iris world ' + name + ' did not load within ' + str(timeout) + ' s: ' + reply.strip())
        time.sleep(poll)


def await_locate(rcon: DemoRcon, radius: int, step: int, timeout: float, poll: float = 1.0) -> tuple[int, int, str]:
    command: str = 'adaptqa demo locate ' + str(radius) + ' ' + str(step)
    deadline: float = time.monotonic() + timeout
    while True:
        reply: str = rcon.command(command)
        if LOCATE_PENDING not in reply:
            return parse_locate(reply)
        if time.monotonic() >= deadline:
            raise RuntimeError('Plate search did not finish within ' + str(timeout) + ' s: ' + reply.strip())
        time.sleep(poll)


def pack_version(pack: Path) -> str | None:
    data: object = json.loads((pack / 'dimensions' / (IRIS_PACK + '.json')).read_text(encoding='utf-8'))
    version: object = data.get('version') if isinstance(data, dict) else None
    return None if version is None else str(version)


def site_key(world: str, seed: int, version: str) -> str:
    return world + ':' + str(seed) + ':' + version


def read_sites(cache: Path) -> dict[str, object]:
    try:
        data: object = json.loads(cache.read_text(encoding='utf-8'))
    except (OSError, ValueError):
        return {}
    return data if isinstance(data, dict) else {}


def cached_site(cache: Path, key: str) -> tuple[int, int, str] | None:
    entry: object = read_sites(cache).get(key)
    if not isinstance(entry, dict):
        return None
    x: object = entry.get('x')
    z: object = entry.get('z')
    biome: object = entry.get('biome')
    if type(x) is not int or type(z) is not int or not isinstance(biome, str) or not biome:
        return None
    return x, z, biome


def store_site(cache: Path, key: str, site: tuple[int, int, str]) -> None:
    cache.parent.mkdir(parents=True, exist_ok=True)
    with mux_lock():
        sites: dict[str, object] = read_sites(cache)
        sites[key] = {'x': site[0], 'z': site[1], 'biome': site[2]}
        staging: Path = cache.with_name(cache.name + '.tmp')
        staging.write_text(json.dumps(sites, indent=2, sort_keys=True) + '\n', encoding='utf-8')
        staging.replace(cache)


def set_property(properties: Path, key: str, value: str) -> None:
    lines: list[str] = [line for line in properties.read_text(encoding='utf-8').splitlines() if line.split('=', 1)[0] != key]
    properties.write_text('\n'.join(lines + [key + '=' + value]) + '\n', encoding='utf-8')


def seed_server(properties: Path, seed: int) -> None:
    set_property(properties, 'level-seed', str(seed))


def parse_tps(reply: str) -> float | None:
    line: re.Match[str] | None = TPS_LINE.search(COLOR_CODES.sub('', reply))
    if line is None:
        return None
    labels: list[str] = [label.strip() for label in line.group(1).split(',')]
    values: list[str] = TPS_VALUE.findall(line.group(2))
    column: int = labels.index('1m') if '1m' in labels else 0
    return float(values[column].replace(',', '.')) if column < len(values) else None


def await_tps(rcon: DemoRcon, minimum: float, timeout: float, poll: float = 2.0) -> float | None:
    deadline: float = time.monotonic() + timeout
    while True:
        tps: float | None = parse_tps(rcon.command('tps'))
        if tps is None or tps >= minimum or time.monotonic() >= deadline:
            return tps
        time.sleep(poll)


def log_since(log: Path, offset: int) -> str:
    if not log.is_file():
        return ''
    with log.open('rb') as handle:
        size: int = handle.seek(0, os.SEEK_END)
        handle.seek(offset if offset <= size else 0)
        return handle.read().decode('utf-8', errors='replace')


def launch_prism(command: list[str], instance: str, accepted: str, log: Path, watch: float = LAUNCH_WATCH, poll: float = 0.25) -> subprocess.Popen:
    offset: int = log.stat().st_size if log.is_file() else 0
    process: subprocess.Popen = subprocess.Popen(command, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, start_new_session=True)
    rejection: str = '"' + instance + '" resolves to nothing'
    deadline: float = time.monotonic() + watch
    while time.monotonic() < deadline:
        text: str = log_since(log, offset)
        if rejection in text:
            await_rescan(log, offset, instance, poll)
            print('[PRISM] running launcher rejected ' + instance + ' before rescanning; launching again', flush=True)
            return subprocess.Popen(command, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, start_new_session=True)
        if accepted in text:
            return process
        time.sleep(poll)
    return process


def await_rescan(log: Path, offset: int, instance: str, poll: float) -> None:
    found: str = 'Found instance ID "' + instance + '"'
    deadline: float = time.monotonic() + RESCAN_WAIT
    while found not in log_since(log, offset) and time.monotonic() < deadline:
        time.sleep(poll)


def gradle_command(*tasks: str, wrapper: str = './gradlew') -> list[str]:
    """A Gradle call under the shared Gradle lock, offline and without a daemon, plus ADAPT_DEMO_GRADLE_ARGS."""
    lock: Path = Path(os.environ.get(GRADLE_LOCK_ENV) or LOCKS / 'gradle.lock')
    lock.parent.mkdir(parents=True, exist_ok=True)
    return ['lockf', '-k', str(lock), wrapper, '--no-daemon', '--offline', *tasks, *clientqa.gradle_arguments()]


def adapt_mod() -> Path:
    """The Adapt Fabric mod for the footage client's Minecraft version."""
    jars: list[Path] = sorted((ROOT / 'adapters' / 'fabric' / 'build' / CLIENT_VERSION / 'libs').glob('Adapt v*.jar'), key=lambda path: path.stat().st_mtime)
    if not jars:
        raise RuntimeError('No Adapt Fabric ' + CLIENT_VERSION + ' jar; build adapters/fabric with -PminecraftVersion=' + CLIENT_VERSION)
    return jars[-1]


def via_jars(folder: Path | None = None) -> list[Path]:
    """ViaVersion and ViaBackwards, so the 26.2 footage client can join the 26.3 server."""
    folder = folder or VIA_FOLDER
    jars: list[Path] = [folder / name for name in VIA_PLUGINS]
    missing: list[str] = [jar.name for jar in jars if not jar.is_file()]
    if missing:
        raise RuntimeError('Missing ' + ', '.join(missing) + ' in ' + str(folder) + '; copy a local ViaVersion and ViaBackwards build there')
    return jars


def authenticate(server: Path) -> None:
    """Online mode, so the server checks the footage account and every viewer sees its real name and skin; the marker file
    tells the gameplay fixture that this loopback stage is online on purpose."""
    set_property(server / 'server.properties', 'online-mode', 'true')
    (server / FOOTAGE_MARKER).write_text('footage stage\n', encoding='utf-8')


def go_offline(server: Path) -> None:
    """Offline mode for an opponent stage, so AQAOpponent can join; the fixture accepts an offline loopback stage
    without the footage marker, and the actor's skin comes from the staged skin file instead of the session."""
    set_property(server / 'server.properties', 'online-mode', 'false')
    (server / FOOTAGE_MARKER).unlink(missing_ok=True)


def skin_cache() -> Path:
    return LOCKS / SKIN_FOLDER


def cached_skin(actor: str) -> Path:
    """The actor's signed skin an online stage exported: the actor's file once the actor is known, else the only file."""
    folder: Path = skin_cache()
    hint: str = '; run one online footage batch first so the studio can export it'
    if actor:
        path: Path = folder / (actor + '.json')
        if not path.is_file():
            raise RuntimeError('No cached skin for ' + actor + ' at ' + str(path) + hint)
        return path
    found: list[Path] = sorted(folder.glob('*.json')) if folder.is_dir() else []
    if not found:
        raise RuntimeError('No cached skin in ' + str(folder) + hint)
    if len(found) > 1:
        raise RuntimeError('Several cached skins in ' + str(folder) + ' (' + ', '.join(path.stem for path in found)
                           + '); keep only the footage account\'s')
    return found[0]


def texture_hash(url: str) -> str:
    return url.rstrip('/').rsplit('/', 1)[-1]


def skin_hash(skin: Path) -> str:
    """The texture hash of a cached skin: the last path segment of the SKIN url inside its signed textures value."""
    try:
        document: object = json.loads(skin.read_text(encoding='utf-8'))
        properties: object = document.get('properties') if isinstance(document, dict) else None
        for entry in properties if isinstance(properties, list) else []:
            if isinstance(entry, dict) and entry.get('name') == 'textures' and isinstance(entry.get('value'), str):
                payload: dict = json.loads(base64.b64decode(entry['value'], validate=True))
                return texture_hash(str(payload['textures']['SKIN']['url']))
    except (ValueError, KeyError, TypeError, AttributeError):
        raise RuntimeError('The cached skin ' + str(skin) + ' is unreadable; export it again from an online stage') from None
    raise RuntimeError('The cached skin ' + str(skin) + ' has no textures property')


def build_environment() -> dict[str, str]:
    environment: dict[str, str] = dict(os.environ)
    environment.pop('GIT_CONFIG_COUNT', None)
    return environment


def lane_lock(lane: int) -> Path:
    return LOCKS / ('lane-' + str(lane) + '.lock')


def claim(path: Path, label: str) -> TextIO:
    path.parent.mkdir(parents=True, exist_ok=True)
    handle: TextIO = path.open('a')
    try:
        fcntl.flock(handle.fileno(), fcntl.LOCK_EX | fcntl.LOCK_NB)
    except BlockingIOError:
        handle.close()
        raise LaneBusy(label + ' is in use by another demo run') from None
    return handle


@contextlib.contextmanager
def file_lock(name: str) -> Iterator[None]:
    LOCKS.mkdir(parents=True, exist_ok=True)
    with (LOCKS / name).open('a') as handle:
        fcntl.flock(handle.fileno(), fcntl.LOCK_EX)
        try:
            yield
        finally:
            fcntl.flock(handle.fileno(), fcntl.LOCK_UN)


def mux_lock() -> contextlib.AbstractContextManager[None]:
    return file_lock('mux.lock')


def build_lock() -> contextlib.AbstractContextManager[None]:
    return file_lock('build.lock')


def built_jars() -> list[Path]:
    plugins: Path = ROOT / 'build' / 'gameplay' / 'plugins'
    return [ROOT / 'build' / 'client-qa' / BRIDGE_JAR, plugins / ADAPT_JAR, plugins / FIXTURE_JAR]


def mux(*arguments: str) -> str:
    with mux_lock():
        return clientqa.mux(*arguments)


def runtime_state(reply: str) -> tuple[bool, int | None]:
    fields: dict[str, str] = {}
    for line in reply.splitlines():
        label, separator, value = line.partition(':')
        if separator:
            fields[label.strip()] = value.strip()
    pid: str = fields.get('server pid', '')
    return fields.get('mode', 'stopped') != 'stopped', int(pid) if pid.isdigit() else None


def await_runtime_exit(name: str, pid: int | None, timeout: float, poll: float = RUNTIME_POLL) -> None:
    deadline: float = time.monotonic() + timeout
    while True:
        running: bool = runtime_state(mux('runtime', 'status', name))[0]
        if not running and (pid is None or not process_alive(pid)):
            return
        if time.monotonic() >= deadline:
            raise RuntimeError('Server ' + name + ' was still running ' + format(timeout, 'g') + ' s after runtime stop'
                               + ('' if pid is None else ' (pid ' + str(pid) + ')'))
        time.sleep(poll)


def reserve_port() -> int:
    with mux_lock():
        ledger: dict[str, int] = {port: pid for port, pid in read_ports().items() if process_alive(pid)}
        for _ in range(PORT_ATTEMPTS):
            port: int = clientqa.free_port()
            if str(port) not in ledger:
                ledger[str(port)] = os.getpid()
                write_ports(ledger)
                return port
    raise RuntimeError('No free port outside the ' + str(len(ledger)) + ' reserved lane ports after ' + str(PORT_ATTEMPTS) + ' attempts')


def release_ports(ports: list[int]) -> None:
    with mux_lock():
        ledger: dict[str, int] = read_ports()
        for port in ports:
            if ledger.get(str(port)) == os.getpid():
                del ledger[str(port)]
        write_ports(ledger)


def read_ports() -> dict[str, int]:
    try:
        data: object = json.loads((LOCKS / 'ports.json').read_text())
        return {str(port): int(pid) for port, pid in dict(data).items()}
    except (OSError, TypeError, ValueError):
        return {}


def write_ports(ledger: dict[str, int]) -> None:
    staging: Path = LOCKS / 'ports.json.tmp'
    staging.write_text(json.dumps(ledger, indent=2, sort_keys=True) + '\n')
    staging.replace(LOCKS / 'ports.json')


def await_connected(bridge: DemoBridge, label: str, timeout: float = CLIENT_TIMEOUT) -> None:
    deadline: float = time.monotonic() + timeout
    while time.monotonic() < deadline:
        try:
            if bridge.state().get('connected'):
                print('[READY] Minecraft 26.2 client ' + label, flush=True)
                return
        except (OSError, BridgeTimeout):
            pass
        time.sleep(0.5)
    raise RuntimeError(label + ' did not connect within ' + format(timeout, 'g') + ' s')


def await_bridge(bridge: DemoBridge, label: str, timeout: float = CLIENT_TIMEOUT) -> None:
    deadline: float = time.monotonic() + timeout
    while time.monotonic() < deadline:
        try:
            bridge.state()
            print('[READY] Minecraft 26.2 replay client ' + label, flush=True)
            return
        except (OSError, BridgeTimeout):
            pass
        time.sleep(0.5)
    raise RuntimeError(label + ' bridge did not respond within ' + format(timeout, 'g') + ' s')


def await_skin(bridge: DemoBridge, deadline: float, poll: float = SKIN_POLL) -> bool:
    while True:
        try:
            if bridge.state().get('skinLoaded'):
                return True
        except (OSError, BridgeTimeout):
            pass
        if time.monotonic() >= deadline:
            return False
        time.sleep(poll)


def await_player_skin(bridge: DemoBridge, expected: str, deadline: float, poll: float = SKIN_POLL) -> bool:
    """Waits until the account skin has loaded and the client's own player wears the texture `expected`."""
    while True:
        try:
            state: dict = bridge.state()
            url: object = state.get('playerSkinUrl')
            if state.get('skinLoaded') and isinstance(url, str) and texture_hash(url) == expected:
                return True
        except (OSError, BridgeTimeout):
            pass
        if time.monotonic() >= deadline:
            return False
        time.sleep(poll)


def quit_client(port: int, token: str, instance: Path, label: str) -> list[str]:
    try:
        return clientqa.shutdown_client(clientqa.Bridge(port, token), instance)
    except Exception as failure:
        return [label + ' shutdown: ' + repr(failure)]


def process_alive(pid: int) -> bool:
    try:
        os.kill(pid, 0)
    except ProcessLookupError:
        return False
    except PermissionError:
        return True
    return True


class Studio:
    def __init__(self, output: Path, skip_build: bool, lane: int = 1, keep_client: bool = False) -> None:
        suffix: str = str(int(time.time())) + '-' + secrets.token_hex(3)
        self.output: Path = output
        self.jars: Path = output / 'jars'
        self.skip_build: bool = skip_build
        self.lane: int = lane
        self.keep_client: bool = keep_client
        self.suffix: str = suffix
        self.server_name: str = 'adapt-footage-' + str(lane) + '-' + suffix
        self.instance: Path = footage_client.INSTANCES / footage_client.lane_name(lane)
        self.client_name: str = self.instance.name
        self.ports: list[int] = []
        self.game: Path = self.instance / 'minecraft'
        self.server: Path | None = None
        self.token: str = secrets.token_hex(24)
        self.bridge_port: int = 0
        self.rcon: DemoRcon | None = None
        self.bridge: DemoBridge | None = None
        self.watchdog: footage_client.Watchdog | None = None
        self.connected_at: float = 0.0
        self.origin: tuple[float, float, float] = (0.0, 0.0, 0.0)
        self.biome: str = ''
        self.actor: str = ''
        self.opponent: str = OPPONENT
        self.opponent_bridge: DemoBridge | None = None
        self.opponent_instance: Path = footage_client.INSTANCES / footage_client.opponent_name(lane)
        self.opponent_token: str = secrets.token_hex(24)
        self.opponent_port: int = 0
        self.launched_opponent: bool = False
        self.offline: bool = False
        self.skin: Path | None = None
        self.created_server: bool = False
        self.launched_client: bool = False
        self.required_plugins: tuple[str, ...] = ()
        self.models_restored: bool = False

    def start(self, skill: str, opponent: bool = False, world: str = choreography.OVERWORLD, plugins: tuple[str, ...] = ()) -> None:
        if any(plugin != 'Gloss' for plugin in plugins):
            raise ValueError('The demo studio supports only Gloss as a required plugin')
        footage_client.source_instance()
        self.required_plugins = plugins
        self.offline = opponent
        self.skin = cached_skin(self.actor) if opponent else None
        self.output.mkdir(parents=True, exist_ok=True)
        mods: list[Path] = self.prepare_jars()
        self.start_server(skill)
        self.prepare_world(world)
        self.warm_items(skill)
        self.launch_client(mods)
        if opponent:
            self.verify_skin()
            self.launch_opponent(mods)
            self.warm_up()
            return
        self.warm_up()
        self.await_skin()
        self.export_skin()

    def prepare_jars(self) -> list[Path]:
        with build_lock():
            if not self.skip_build:
                self.build(gradle_command('prepareGameplay'), ROOT, 'build.log')
            if not self.skip_build:
                self.build(gradle_command('-p', '.', '--project-cache-dir', 'build/gradle-cache/' + CLIENT_VERSION, '-PminecraftVersion=' + CLIENT_VERSION,
                                          'shadowJar', wrapper='../../gradlew'), ROOT / 'adapters' / 'fabric',
                           'mod-build.log')
            mods: list[Path] = clientqa.ensure_mods(ROOT)
            self.build(['bash', str(ROOT / 'bukkit' / 'src' / 'test' / 'client' / 'build.sh')], ROOT, 'client-build.log')
            self.jars.mkdir(parents=True, exist_ok=True)
            for jar in built_jars():
                shutil.copy2(jar, self.jars / jar.name)
            shutil.copy2(adapt_mod(), self.jars / ADAPT_MOD)
            self.stage_gloss()
        return mods

    def stage_gloss(self) -> None:
        if 'Gloss' not in self.required_plugins:
            return
        candidates: list[Path] = [path for path in (clientqa.CHECKOUT.parent / 'Gloss' / 'build' / 'libs').glob('Gloss v*.jar')
                                  if path.is_file() and path.stat().st_size > 0]
        if not candidates:
            raise RuntimeError('Gloss is required for this sheet; run ./gradlew shadowJar in ../Gloss before recording')
        self.jars.mkdir(parents=True, exist_ok=True)
        shutil.copy2(max(candidates, key=lambda path: path.stat().st_mtime_ns), self.jars / 'Gloss.jar')

    def build(self, command: list[str], folder: Path, log_name: str) -> None:
        with (self.output / log_name).open('w') as log:
            subprocess.run(command, cwd=folder, env=build_environment(), stdout=log, stderr=subprocess.STDOUT, check=True)

    def start_server(self, skill: str) -> None:
        mux('server', 'create', self.server_name, '--type', 'paper', '--mc', SERVER_VERSION, '--isolated')
        self.created_server = True
        mux('instance', 'port', self.server_name, str(self.claim_port()))
        mux('gameplay', 'prepare', self.server_name)
        self.server = Path(mux('instance', 'path', self.server_name))
        clientqa.configure_server(self.server, self.jars / ADAPT_JAR)
        seed_server(self.server / 'server.properties', SEED)
        if self.offline:
            go_offline(self.server)
            self.stage_skin()
        else:
            authenticate(self.server)
        plugins: Path = self.server / 'plugins'
        for jar in via_jars():
            shutil.copy2(jar, plugins / jar.name)
        for plugin in self.required_plugins:
            shutil.copy2(self.jars / (plugin + '.jar'), plugins / (plugin + '.jar'))
        shutil.copy2(self.jars / FIXTURE_JAR, plugins / FIXTURE_JAR)
        shutil.copy2(iris_jar(), plugins / 'Iris.jar')
        seed_iris_libraries(plugins / 'Iris' / 'cache' / 'libraries')
        install_pack(iris_pack(), plugins / 'Iris' / 'packs')
        mux('runtime', 'start', self.server_name, '--no-console')
        clientqa.wait_server(self.server)
        self.restart_server(skill)
        self.rcon = DemoRcon(self.server)
        print('[READY] Isolated Paper ' + SERVER_VERSION + ' server ' + self.server_name, flush=True)

    def stage_skin(self) -> None:
        target: Path = self.server / 'plugins' / FIXTURE_DATA / SKIN_STAGE
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(self.skin, target)

    def restart_server(self, skill: str) -> None:
        pid: int | None = runtime_state(mux('runtime', 'status', self.server_name))[1]
        mux('runtime', 'stop', self.server_name, '--graceful')
        await_runtime_exit(self.server_name, pid, RUNTIME_EXIT_TIMEOUT)
        latest: Path = self.server / 'logs' / 'latest.log'
        if latest.is_file():
            install_log: Path = self.log_path('server-install')
            install_log.parent.mkdir(parents=True, exist_ok=True)
            shutil.move(str(latest), str(install_log))
        adapt: Path = self.server / 'plugins' / 'Adapt'
        cache: Path | None = models_cache(self.jars / ADAPT_JAR)
        self.models_restored = cache is not None and restore_models(adapt, cache)
        switch_off(adapt / 'adapt.toml', NOTIFY_KEYS)
        switch_off(adapt / 'adapt.toml', SPAWNED_MOB_KEYS, 'true')
        set_in_table(adapt / 'adapt.toml', PROVENANCE_TABLE, PROVENANCE_WINDOWS, PROVENANCE_WINDOW_MILLIS)
        if skill != DISCOVERY_SKILL and 'Gloss' not in self.required_plugins:
            switch_off(adapt / 'skills' / 'adapt' / (DISCOVERY_SKILL + '.toml'), (SKILL_SWITCH,))
        self.start_runtime()
        clientqa.wait_server(self.server)

    def start_runtime(self) -> None:
        try:
            mux('runtime', 'start', self.server_name, '--no-console')
        except RuntimeError as failure:
            print('[RESTART] ' + str(failure) + '; starting again in ' + format(START_RETRY_SECONDS, 'g') + ' s', flush=True)
            time.sleep(START_RETRY_SECONDS)
            mux('runtime', 'start', self.server_name, '--no-console')

    def warm_items(self, skill: str) -> None:
        command: str | None = warm_command(skill)
        if command is not None:
            self.rcon.command(command)

    def prepare_world(self, world: str) -> None:
        if world == choreography.OVERWORLD:
            self.create_iris_world()
        await_world(self.rcon, world, WORLD_TIMEOUT)
        located: tuple[int, int, str] = self.plate_site(world)
        self.origin = parse_plate(self.rcon.command('adaptqa demo plate ' + str(located[0]) + ' ' + str(located[1])))
        self.biome = located[2]
        print('[READY] World ' + world + ' plated at ' + self.plate_label(), flush=True)

    def create_iris_world(self) -> None:
        reply: str = self.rcon.command('iris create name=' + IRIS_WORLD + ' type=' + IRIS_PACK + ' seed=' + str(SEED))
        print('[IRIS] ' + (reply.strip() or 'create accepted'), flush=True)
        if any(denial in reply.lower() for denial in IRIS_DENIALS):
            raise RuntimeError('Iris refused world creation: ' + reply.strip())

    def plate_site(self, world: str) -> tuple[int, int, str]:
        version: str | None = pack_version(iris_pack()) if world == choreography.OVERWORLD else SERVER_VERSION
        key: str | None = None if version is None else site_key(world, SEED, version)
        cache: Path = LOCKS / SITE_CACHE
        cached: tuple[int, int, str] | None = None if key is None else cached_site(cache, key)
        if cached is not None:
            print('[LOCATE] ' + ' '.join(str(value) for value in cached) + ' from ' + str(cache), flush=True)
            return cached
        started: float = time.monotonic()
        grid: tuple[int, int] = LOCATE_GRIDS[world]
        located: tuple[int, int, str] = await_locate(self.rcon, grid[0], grid[1], LOCATE_TIMEOUT)
        print('[LOCATE] ' + ' '.join(str(value) for value in located) + ' in ' + format(time.monotonic() - started, '.1f') + ' s', flush=True)
        if key is not None:
            store_site(cache, key, located)
        return located

    def plate_label(self) -> str:
        if not self.biome:
            return ''
        return ' '.join(format(value, 'g') for value in self.origin) + ' in ' + self.biome

    def launch_client(self, mods: list[Path]) -> None:
        if clientqa.client_processes(self.instance):
            raise RuntimeError(self.client_name + ' is already running; close it before recording')
        self.bridge_port = self.claim_port()
        self.bridge = DemoBridge(self.bridge_port, self.token)
        footage_client.create(self.lane, footage_client.Setup(self.bridge_port, self.token, self.output, mods, self.jars / BRIDGE_JAR, self.jars / ADAPT_MOD))
        print('[PRISM] copied ' + footage_client.source_instance().name + ' to ' + str(self.instance), flush=True)
        self.launched_client = True
        self.watchdog = footage_client.Watchdog(self.instance)
        self.watchdog.start()
        command: list[str] = footage_client.launch_command(self.instance, '127.0.0.1:' + self.server_port())
        with file_lock('prism-start.lock'):
            launch_prism(command, self.instance.name, self.token, PRISM_LOG)
            await_bridge(self.bridge, self.client_name)
        await_connected(self.bridge, self.client_name)
        self.actor = self.studio_actor()
        self.connected_at = time.monotonic()
        self.fit_window(self.bridge)

    def launch_opponent(self, mods: list[Path]) -> None:
        """Starts the opponent copy offline as AQAOpponent on the same stage, under the lane's watchdog, and parks it."""
        if clientqa.client_processes(self.opponent_instance):
            raise RuntimeError(self.opponent_instance.name + ' is already running; close it before recording')
        self.opponent_port = self.claim_port()
        bridge: DemoBridge = DemoBridge(self.opponent_port, self.opponent_token)
        footage_client.create(self.lane, footage_client.Setup(self.opponent_port, self.opponent_token, self.output / 'opponent', mods,
                                                              self.jars / BRIDGE_JAR, self.jars / ADAPT_MOD), opponent=True)
        print('[PRISM] copied ' + footage_client.source_instance().name + ' to ' + str(self.opponent_instance), flush=True)
        self.launched_opponent = True
        self.watchdog.watch(self.opponent_instance)
        command: list[str] = footage_client.launch_command(self.opponent_instance, '127.0.0.1:' + self.server_port(), self.opponent)
        launch_prism(command, self.opponent_instance.name, self.opponent_token, PRISM_LOG)
        await_connected(bridge, self.opponent_instance.name)
        self.join_opponent(bridge)

    def join_opponent(self, bridge: DemoBridge) -> None:
        player: str = str(bridge.state().get('player') or '')
        if player != self.opponent:
            raise RuntimeError('The opponent client joined as ' + repr(player) + '; it must join offline as ' + self.opponent)
        self.fit_window(bridge)
        self.rcon.command('adaptqa demo park ' + self.opponent)
        self.opponent_bridge = bridge
        print('[OPPONENT] ' + player, flush=True)

    def reconnect_opponent(self) -> None:
        bridge: DemoBridge = DemoBridge(self.opponent_port, self.opponent_token)
        bridge.command('connect', address='127.0.0.1:' + self.server_port())
        await_connected(bridge, self.opponent_instance.name)
        self.join_opponent(bridge)

    def verify_skin(self) -> None:
        """Refuses the stage unless the actor is the owner of the staged skin and the client's own player wears it."""
        owner: str = self.skin.stem
        if self.actor != owner:
            raise RuntimeError('The staged skin belongs to ' + owner + ', but the footage client joined as ' + self.actor + '; not recording')
        if not await_player_skin(self.bridge, skin_hash(self.skin), self.connected_at + SKIN_TIMEOUT):
            raise RuntimeError(self.actor + ' does not wear the staged skin ' + format(SKIN_TIMEOUT, 'g')
                               + ' s after joining; not recording with another skin')
        print('[SKIN] ' + self.actor + ' wears the staged skin', flush=True)

    def export_skin(self) -> None:
        """Caches the actor's signed skin from this online stage for later offline opponent stages."""
        target: Path = skin_cache() / (self.actor + '.json')
        partial: Path = target.with_name(target.name + '.' + str(os.getpid()) + '.part')
        try:
            reply: str = self.rcon.command('adaptqa demo skin-export ' + self.actor + ' ' + self.actor)
            if SKIN_REPLY not in reply:
                raise RuntimeError('unexpected reply')
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(Path(reply.split(SKIN_REPLY, 1)[1].strip()), partial)
            os.replace(partial, target)
        except (RuntimeError, OSError) as failure:
            print('[SKIN] warning: could not cache the skin of ' + self.actor + ': ' + str(failure), flush=True)
            return
        finally:
            partial.unlink(missing_ok=True)
        print('[SKIN] cached the signed skin of ' + self.actor + ' at ' + str(target), flush=True)

    def check_focus(self) -> None:
        """Raises when the lane held the desktop focus for more than a second; the caller stops the lane."""
        if self.watchdog is not None and (self.watchdog.violation or self.watchdog.killed):
            raise RuntimeError('Focus: ' + (self.watchdog.violation or 'a client became a foreground app and was killed'))

    def reconnect(self) -> None:
        """Joins the client to the current stage again, after a replay export or a restage left it at the title screen."""
        self.bridge.command('connect', address='127.0.0.1:' + self.server_port())
        await_connected(self.bridge, self.client_name)
        self.connected_at = time.monotonic()
        self.actor = self.studio_actor()
        self.fit_window(self.bridge)

    def close_screens(self) -> None:
        """Closes any open screen before the client disconnects (replay export, restage, quit), so no native panel is
        open when the connection drops."""
        if self.bridge is not None:
            self.bridge.command('dismiss')

    def restage(self, skill: str, world: str = choreography.OVERWORLD, plugins: tuple[str, ...] = (), opponent: bool = False) -> None:
        """Replaces the burner server for the next batch and rejoins with the same clients, so Prism never starts again.
        A lane keeps the stage kind it started with: online, or offline with the opponent."""
        if any(plugin != 'Gloss' for plugin in plugins):
            raise ValueError('The demo studio supports only Gloss as a required plugin')
        if opponent != self.offline:
            raise ValueError('This lane started ' + ('an offline opponent stage' if self.offline else 'an online stage') + ' and keeps it')
        self.close_screens()
        if self.rcon is not None:
            self.rcon.close()
            self.rcon = None
        for error in self.remove_server():
            print('[RESTAGE] ' + error, flush=True)
        self.suffix = str(int(time.time())) + '-' + secrets.token_hex(3)
        self.server_name = 'adapt-footage-' + str(self.lane) + '-' + self.suffix
        self.required_plugins = plugins
        self.stage_gloss()
        self.start_server(skill)
        self.prepare_world(world)
        self.warm_items(skill)
        self.reconnect()
        if opponent:
            self.verify_skin()
            self.reconnect_opponent()
        self.warm_up()

    def studio_actor(self) -> str:
        player: str = str(self.bridge.state().get('player') or '')
        if not player or player.startswith('AQA'):
            raise RuntimeError('The footage client joined as ' + repr(player) + '; it must join with the account of the lane copy')
        claimed: str = self.rcon.command('adaptqa demo studio-actor').split(STUDIO_ACTOR_REPLY, 1)[-1].strip().split('\n', 1)[0].strip()
        if claimed != player:
            raise RuntimeError('The fixture took ' + repr(claimed) + ' as the studio actor, but the client joined as ' + repr(player))
        print('[ACTOR] ' + player, flush=True)
        return player

    def fit_window(self, bridge: DemoBridge) -> None:
        bridge.command('fit-window', width=clientqa.WINDOW_WIDTH, height=clientqa.WINDOW_HEIGHT)
        deadline: float = time.monotonic() + WINDOW_FIT_TIMEOUT
        width: object = None
        height: object = None
        while True:
            remaining: float = deadline - time.monotonic()
            if remaining <= 0:
                raise RuntimeError('Hidden framebuffer stayed ' + str(width) + 'x' + str(height) + '; expected '
                                   + str(clientqa.WINDOW_WIDTH) + 'x' + str(clientqa.WINDOW_HEIGHT))
            state: dict = bridge.state(timeout=remaining)
            for field, expected in (('hiddenRenderer', True), ('windowVisible', False), ('windowFocused', False), ('mouseGrabbed', False)):
                if state.get(field) is not expected:
                    raise RuntimeError('Hidden client state requires ' + field + '=' + str(expected) + '; received ' + str(state.get(field)))
            if state.get('cursorMode') != CURSOR_NORMAL:
                raise RuntimeError('Hidden client cursorMode must be ' + str(CURSOR_NORMAL) + '; received ' + str(state.get('cursorMode')))
            width = state.get('renderWidth')
            height = state.get('renderHeight')
            if width == clientqa.WINDOW_WIDTH and height == clientqa.WINDOW_HEIGHT:
                return
            time.sleep(min(WINDOW_FIT_POLL, remaining))

    def warm_up(self) -> None:
        self.rcon.command('adaptqa demo set ' + WARM_UP_SET)
        self.rcon.command('adaptqa demo actor ' + self.actor)
        target: int = int(self.bridge.state()['ticks']) + WARM_UP_TICKS
        while int(self.bridge.state()['ticks']) < target:
            time.sleep(0.25)
        print('[READY] Plate chunks loaded after a ' + str(WARM_UP_TICKS) + '-tick warm-up', flush=True)

    def await_skin(self) -> None:
        loaded: bool = await_skin(self.bridge, self.connected_at + SKIN_TIMEOUT)
        waited: str = format(time.monotonic() - self.connected_at, '.1f') + ' s after the client connected'
        if loaded:
            print('[SKIN] loaded ' + waited, flush=True)
        else:
            print('[SKIN] default ' + waited + ': the session lookup did not answer, so the actor wears a default skin', flush=True)

    def await_tps(self) -> None:
        started: float = time.monotonic()
        tps: float | None = await_tps(self.rcon, TPS_MINIMUM, TPS_TIMEOUT)
        waited: str = format(time.monotonic() - started, '.1f') + ' s'
        if tps is None:
            print('[TPS] warning: no 1-minute TPS in the tps reply; recording without waiting', flush=True)
        elif tps < TPS_MINIMUM:
            print('[TPS] warning: 1-minute TPS ' + format(tps, 'g') + ' is below ' + format(TPS_MINIMUM, 'g') + ' after ' + waited + '; recording anyway',
                  flush=True)
        else:
            print('[TPS] 1-minute TPS ' + format(tps, 'g') + ' after ' + waited, flush=True)

    def claim_port(self) -> int:
        port: int = reserve_port()
        self.ports.append(port)
        return port

    def log_path(self, kind: str) -> Path:
        return self.output / 'logs' / (self.suffix + '-' + kind + '.log')

    def server_port(self) -> str:
        for line in (self.server / 'server.properties').read_text().splitlines():
            if line.startswith('server-port='):
                return line.split('=', 1)[1]
        raise RuntimeError('server-port missing from ' + str(self.server / 'server.properties'))

    def stop(self) -> list[str]:
        errors: list[str] = []
        if self.rcon is not None:
            self.rcon.close()
            self.rcon = None
        if self.launched_client:
            try:
                self.close_screens()
            except (RuntimeError, OSError):
                pass
            errors.extend(quit_client(self.bridge_port, self.token, self.instance, 'Client'))
        if self.launched_opponent:
            errors.extend('Opponent: ' + error for error in quit_client(self.opponent_port, self.opponent_token, self.opponent_instance, 'Client'))
            self.opponent_bridge = None
        if self.watchdog is not None:
            self.watchdog.stop()
            print('[FOCUS] gave the front back ' + str(self.watchdog.restored) + ' times, longest ' + format(self.watchdog.longest, '.2f') + ' s; killed ' + str(len(self.watchdog.killed)) + ' foreground clients',
                  flush=True)
            self.watchdog = None
        if self.created_server:
            errors.extend(self.remove_server())
        if self.launched_client:
            self.launched_client = False
            errors.extend(self.collect_client_log(self.game, 'client'))
        if self.launched_opponent:
            self.launched_opponent = False
            errors.extend(self.collect_client_log(self.opponent_instance / 'minecraft', 'opponent'))
        for instance, label in ((self.instance, 'Client'), (self.opponent_instance, 'Opponent')):
            if instance.exists() and not self.keep_client and not footage_client.keep_copies():
                try:
                    footage_client.delete(instance)
                except (OSError, RuntimeError) as failure:
                    errors.append(label + ' copy cleanup: ' + repr(failure))
        errors.extend(self.release_ports())
        return errors

    def remove_server(self) -> list[str]:
        self.created_server = False
        errors: list[str] = []
        try:
            mux('runtime', 'stop', self.server_name, '--graceful')
        except (RuntimeError, subprocess.TimeoutExpired) as failure:
            errors.append('Graceful stop failed, forcing: ' + repr(failure))
            try:
                mux('runtime', 'stop', self.server_name, '--force')
            except (RuntimeError, subprocess.TimeoutExpired) as forced:
                return errors + ['Server cleanup: ' + repr(forced)] + self.remember_models()
        if self.server is not None and (self.server / 'logs' / 'latest.log').is_file():
            self.log_path('server').parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(self.server / 'logs' / 'latest.log', self.log_path('server'))
        errors.extend(self.remember_models())
        try:
            mux('instance', 'delete', self.server_name)
        except Exception as failure:
            errors.append('Server cleanup: ' + repr(failure))
        return errors

    def remember_models(self) -> list[str]:
        cache: Path | None = models_cache(self.jars / ADAPT_JAR)
        if self.server is None or cache is None:
            return []
        try:
            keep_models(self.server / 'plugins' / 'Adapt', cache, self.models_restored)
        except OSError as failure:
            return ['Models cache: ' + repr(failure)]
        return []

    def release_ports(self) -> list[str]:
        if not self.ports:
            return []
        ports: list[int] = self.ports
        self.ports = []
        try:
            release_ports(ports)
        except OSError as failure:
            return ['Port release: ' + repr(failure)]
        return []

    def collect_client_log(self, game: Path, kind: str) -> list[str]:
        try:
            if (game / 'logs' / 'latest.log').is_file():
                self.log_path(kind).parent.mkdir(parents=True, exist_ok=True)
                shutil.copy2(game / 'logs' / 'latest.log', self.log_path(kind))
            for crash in [*(game / 'crash-reports').glob('*.txt'), *game.glob('hs_err_pid*.log'), *game.parent.glob('hs_err_pid*.log')]:
                self.log_path(kind).parent.mkdir(parents=True, exist_ok=True)
                shutil.copy2(crash, self.log_path(kind).with_name(self.suffix + '-' + kind + '-' + crash.name))
        except OSError as failure:
            return [kind.capitalize() + ' log: ' + repr(failure)]
        return []
