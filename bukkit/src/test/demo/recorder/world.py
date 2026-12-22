"""Natural-stage template world (CONTRACT-STAGE 10.2): build it from the raw generated world, verify it, clone it.

    python3.14 -m recorder.world build [--sites quarry,shore] [--fixture JAR] [--out DIR] [--no-update]
    python3.14 -m recorder.world verify [TEMPLATE]
    python3.14 -m recorder.world clone TEMPLATE SERVER
    python3.14 -m recorder.world audit [TEMPLATE] [--sites quarry,shore] [--fixture JAR]

`build` starts a private server (adapt-demo-site-<tag>) on an APFS clone of the raw world with the world-build marker,
runs `demo site-build` for every requested site, saves, stops gracefully, copies the level folders, trims region files
to the kept chunks and writes manifest.json. The server is destroyed on success, failure and SIGTERM.
"""
from __future__ import annotations

import argparse
import contextlib
import datetime
import fcntl
import hashlib
import json
import math
import os
import re
import secrets
import shutil
import signal
import subprocess
import sys
import time
from collections.abc import Callable, Iterator
from dataclasses import dataclass
from pathlib import Path

from . import stage as stages
from .stage import ui

DEMO: Path = Path(__file__).resolve().parents[1]
if str(DEMO) not in sys.path:
    sys.path.insert(0, str(DEMO))
import sites as site_catalog

TEMPLATES: Path = stages.ROOT / 'build' / 'demo' / 'world'
PREFIX: str = stages.PREFIX + 'site-'
TAG: re.Pattern[str] = re.compile(r'[a-z][a-z0-9]{0,11}')
LEVEL: str = 'level'
MANIFEST: str = 'manifest.json'
FIXTURE_DATA: Path = Path('plugins') / stages.FIXTURE_DATA
MARKER: Path = FIXTURE_DATA / 'world-build'
TEMPLATE_COPY: Path = FIXTURE_DATA / 'template.json'
SKIP_FILES: frozenset[str] = frozenset({'session.lock'})
# 10.2 step 4 names playerdata, stats and advancements; the 26.4 level keeps all three under players/.
SKIP_DIRS: frozenset[str] = frozenset({'playerdata', 'stats', 'advancements', 'players'})
REGION_DIRS: frozenset[str] = frozenset({'region', 'entities', 'poi'})
REGION_FILE: re.Pattern[str] = re.compile(r'r\.(-?\d+)\.(-?\d+)\.mca')
KEEP_CHUNKS: int = 14
POLL_SECONDS: float = 2.0
SITE_BUILD_TIMEOUT: float = 1800.0
UNLOCK_TIMEOUT: float = 180.0
COLOUR: re.Pattern[str] = re.compile('§.')
ERROR: re.Pattern[str] = re.compile(r'^ADAPT_QA ERROR (?P<message>.+)$', re.M)
SITE_BUILD: re.Pattern[str] = re.compile(r'^ADAPT_QA DEMO SITE_BUILD (?P<id>[a-z0-9-]+) (?P<state>PENDING|UNPINNED|FAILED|BUILT)'
                                         r'(?: (?P<body>.*))?$', re.M)
WORLDS_REPLY: re.Pattern[str] = re.compile(r'^ADAPT_QA DEMO WORLDS (?P<json>\{.*\})$', re.M)
AUDIT_REPLY: re.Pattern[str] = re.compile(r'^ADAPT_QA DEMO SITE_AUDIT (?P<id>[a-z0-9-]+) (?P<state>PENDING|DONE)(?: (?P<body>.*))?$', re.M)


def log(message: str) -> None:
    print(time.strftime('%H:%M:%S ') + message, flush=True)


def plain(reply: str) -> str:
    return COLOUR.sub('', reply).strip()


def sha256_file(path: Path) -> str:
    with path.open('rb') as reader:
        return hashlib.file_digest(reader, 'sha256').hexdigest()


def manifest_sha256(manifest: dict) -> str:
    return hashlib.sha256(json.dumps(manifest, sort_keys=True, separators=(',', ':')).encode('utf-8')).hexdigest()


def apfs_clone(source: Path, target: Path) -> None:
    """`cp -cR`: a clonefile copy that shares blocks until written. No plain-copy fallback (10.2)."""
    target.parent.mkdir(parents=True, exist_ok=True)
    result: subprocess.CompletedProcess[str] = subprocess.run(['cp', '-cR', str(source), str(target)], capture_output=True,
                                                              text=True, check=False)
    if result.returncode != 0:
        raise RuntimeError(f'cp -cR {source} {target} failed ({result.returncode}): {(result.stdout + result.stderr).strip()[-800:]}'
                           ' ; the template and the server must share an APFS volume')


def remove(path: Path) -> None:
    if path.is_dir() and not path.is_symlink():
        shutil.rmtree(path)
    elif path.exists() or path.is_symlink():
        path.unlink()


# Kept chunks and trim -------------------------------------------------------------------------------------------------

Rect = tuple[int, int, int, int]


def chunk_rect(x1: int, z1: int, x2: int, z2: int, grow: int) -> Rect:
    """Chunks intersecting the block rectangle, grown by `grow` chunks (Chebyshev)."""
    return (math.floor(x1 / 16) - grow, math.floor(z1 / 16) - grow, math.floor(x2 / 16) + grow, math.floor(z2 / 16) + grow)


def kept_chunks(catalog: site_catalog.Catalog, built: list[str]) -> dict[str, list[Rect]]:
    """Per dimension, chunk rectangles the template keeps: Chebyshev 14 around every chunk that intersects a built site's
    sweep volume S, and `radiusChunks` around each `keep` entry."""
    rects: dict[str, list[Rect]] = {}
    for site_id in built:
        site: site_catalog.Site = catalog.sites[site_id]
        x1, _, z1, x2, _, z2 = site.absolute(site.sweep())
        rects.setdefault(site.world, []).append(chunk_rect(x1, z1, x2, z2, KEEP_CHUNKS))
    for keep in catalog.world.get('keep') or []:
        x, _, z = keep['at']
        rects.setdefault(keep['world'], []).append(chunk_rect(x, z, x, z, int(keep['radiusChunks'])))
    return rects


def kept_regions(chunks: dict[str, list[Rect]]) -> dict[str, set[tuple[int, int]]]:
    regions: dict[str, set[tuple[int, int]]] = {}
    for dimension, rects in chunks.items():
        found: set[tuple[int, int]] = regions.setdefault(dimension, set())
        for cx1, cz1, cx2, cz2 in rects:
            for rx in range(cx1 // 32, cx2 // 32 + 1):
                for rz in range(cz1 // 32, cz2 // 32 + 1):
                    found.add((rx, rz))
    return regions


def region_dimension(relative: Path, folders: list[dict]) -> str | None:
    """The dimension of a region, entities or poi file: the deepest listed folder holding it. In the vanilla
    `dimensions/<namespace>/<path>/` layout a dimension folder that is not itself listed (the End on a stage with the End
    off) names its own, unlisted, dimension, so its files are never kept by the overworld folder above it."""
    best: dict | None = None
    for folder in folders:
        path: Path = Path(folder['path'])
        if relative.is_relative_to(path) and (best is None or len(path.parts) > len(Path(best['path']).parts)):
            best = folder
    if best is None:
        return None
    inner: tuple[str, ...] = relative.relative_to(best['path']).parts
    if len(inner) >= 4 and inner[0] == 'dimensions':
        return f'{inner[1]}:{"/".join(inner[2:-2])}'
    return str(best['dimension'])


def trim(level: Path, folders: list[dict], keep: dict[str, set[tuple[int, int]]]) -> list[Path]:
    """Deletes every r.X.Z.mca under a region, entities or poi directory whose region holds no kept chunk. Returns the
    deleted paths, relative to `level`."""
    removed: list[Path] = []
    for path in sorted(level.rglob('r.*.mca')):
        match: re.Match[str] | None = REGION_FILE.fullmatch(path.name)
        if match is None or path.parent.name not in REGION_DIRS:
            continue
        relative: Path = path.relative_to(level)
        dimension: str | None = region_dimension(relative, folders)
        if dimension is not None and (int(match.group(1)), int(match.group(2))) in keep.get(dimension, set()):
            continue
        path.unlink()
        removed.append(relative)
    return removed


def present_regions(level: Path, folders: list[dict]) -> dict[str, list[list[int]]]:
    found: dict[str, set[tuple[int, int]]] = {}
    for path in level.rglob('r.*.mca'):
        match: re.Match[str] | None = REGION_FILE.fullmatch(path.name)
        if match is None or path.parent.name != 'region':
            continue
        dimension: str | None = region_dimension(path.relative_to(level), folders)
        if dimension is not None:
            found.setdefault(dimension, set()).add((int(match.group(1)), int(match.group(2))))
    return {dimension: [list(pair) for pair in sorted(pairs)] for dimension, pairs in sorted(found.items())}


def file_digests(level: Path) -> dict[str, str]:
    return {path.relative_to(level).as_posix(): sha256_file(path) for path in sorted(level.rglob('*')) if path.is_file()}


def top_folders(folders: list[dict], level_name: str | None = None) -> list[str]:
    """Listed folder paths, plus the level folder when given, that are not nested inside another of them. Paper 26.4
    lists the dimension folders (world/dimensions/minecraft/overworld), so the level folder itself, which holds level.dat,
    must be named to be copied."""
    named: set[Path] = {Path(folder['path']) for folder in folders} | ({Path(level_name)} if level_name else set())
    paths: list[Path] = sorted(named, key=lambda path: len(path.parts))
    tops: list[Path] = []
    for path in paths:
        if not any(path.is_relative_to(top) for top in tops):
            tops.append(path)
    return sorted(path.as_posix() for path in tops)


def copy_level(server: Path, folders: list[dict], level_name: str, level: Path) -> None:
    """Clones the level folder and every listed folder outside it into level/<path>, then drops the lock and player data
    (10.2 step 4)."""
    for path in top_folders(folders, level_name):
        source: Path = server / path
        if not source.is_dir():
            raise FileNotFoundError(f'demo worlds lists {path}, which the server did not write')
        apfs_clone(source, level / path)
    for path in sorted(level.rglob('*'), key=lambda item: -len(item.parts)):
        if (path.is_file() and path.name in SKIP_FILES) or (path.is_dir() and path.name in SKIP_DIRS):
            remove(path)


# Verify and clone -----------------------------------------------------------------------------------------------------

def read_manifest(template: Path) -> dict:
    path: Path = template / MANIFEST
    if not path.is_file():
        raise FileNotFoundError(f'{path} is missing; run world build')
    manifest: object = json.loads(path.read_text(encoding='utf-8'))
    if not isinstance(manifest, dict) or manifest.get('format') != 1:
        raise ValueError(f'{path} is not a format 1 template manifest')
    return manifest


def verify(template: Path) -> list[str]:
    """Re-hashes every file under level/ against manifest.files; returns one line per mismatch, missing or extra file."""
    manifest: dict = read_manifest(template)
    expected: dict[str, str] = manifest.get('files', {})
    actual: dict[str, str] = file_digests(template / LEVEL) if (template / LEVEL).is_dir() else {}
    problems: list[str] = []
    for name in sorted(set(expected) | set(actual)):
        if name not in actual:
            problems.append(f'missing {name}')
        elif name not in expected:
            problems.append(f'extra {name}')
        elif actual[name] != expected[name]:
            problems.append(f'changed {name} expected={expected[name]} actual={actual[name]}')
    return problems


def clone(template: Path, server: Path, expected_sha256: str | None = None) -> dict:
    """Stage clone, steps 2 and 3 of 10.2: replaces the server's level folders with APFS clones of the template's and
    copies the manifest to plugins/AdaptGameplayFixture/template.json. Returns the manifest."""
    manifest: dict = read_manifest(template)
    if expected_sha256 is not None and manifest_sha256(manifest) != expected_sha256:
        raise ValueError('template does not match world.json')
    for path in [*(folder['path'] for folder in manifest['folders']), manifest['levelName']]:
        remove(server / path)
    for path in top_folders(manifest['folders'], manifest['levelName']):
        apfs_clone(template / LEVEL / path, server / path)
    (server / FIXTURE_DATA).mkdir(parents=True, exist_ok=True)
    shutil.copy2(template / MANIFEST, server / TEMPLATE_COPY)
    return manifest


def level_source(world: Path) -> tuple[str, Path | None, Path | None]:
    """What a world folder is: ('template', template, None), ('level', None, level folder) for a folder holding level.dat,
    or ('level', None, <child>) for a raw folder whose single child holds level.dat (build/demo/world/<t>/raw)."""
    if (world / MANIFEST).is_file() and (world / LEVEL).is_dir():
        return 'template', world, None
    if (world / 'level.dat').is_file():
        return 'level', None, world
    children: list[Path] = [child for child in sorted(world.iterdir()) if (child / 'level.dat').is_file()] if world.is_dir() else []
    if len(children) == 1:
        return 'level', None, children[0]
    raise FileNotFoundError(f'{world} is neither a template (manifest.json + level/) nor a level folder with level.dat')


# Private server -------------------------------------------------------------------------------------------------------

@dataclass(frozen=True)
class Plugins:
    adapt: Path
    fixture: Path


def plugins(fixture: Path | None = None, adapt: Path | None = None) -> Plugins:
    found_fixture: Path = fixture or stages.fixture_jar()
    found_adapt: Path = adapt or stages.server_jar()
    for jar in (found_fixture, found_adapt):
        if not jar.is_file():
            raise FileNotFoundError(f'{jar} is missing')
    return Plugins(found_adapt.resolve(), found_fixture.resolve())


def set_yaml_key(path: Path, section: str, key: str, value: str) -> None:
    """Sets `section.key` in a simple two-level YAML file, adding the section or key when absent."""
    lines: list[str] = path.read_text(encoding='utf-8').splitlines() if path.is_file() else []
    start: int | None = next((index for index, line in enumerate(lines) if line.rstrip() == f'{section}:'), None)
    if start is None:
        lines += [f'{section}:', f'  {key}: {value}']
    else:
        end: int = next((index for index in range(start + 1, len(lines)) if lines[index] and not lines[index].startswith((' ', '#'))),
                        len(lines))
        pattern: re.Pattern[str] = re.compile(rf'^(\s+){re.escape(key)}:.*$')
        hit: int | None = next((index for index in range(start + 1, end) if pattern.match(lines[index])), None)
        if hit is None:
            lines.insert(start + 1, f'  {key}: {value}')
        else:
            lines[hit] = pattern.sub(lambda match: f'{match.group(1)}{key}: {value}', lines[hit])
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text('\n'.join(lines) + '\n', encoding='utf-8')


def configure(stage: stages.Stage, password: str, jars: Plugins, *, seed: int, level_name: str, skins: bool,
              extra_properties: dict[str, str] | None = None) -> None:
    """Stage.configure for a natural world: the same plugins, RCON, pack port and Adapt filming settings, a normal level
    type with the Nether on and the End off (10.2 Stage clone, steps 4 and 5)."""
    target: ui.Target = ui.Target('fabric', stages.CLIENT_MC, stage.platform, stage.mc)
    stage.build = stages.installed({'adapt': jars.adapt, 'fixture': jars.fixture})
    ui.configure_server(stage.server, target, jars.adapt, stage.port, [jars.fixture], ui.Rcon(stage.rcon_port, password))
    properties_file: Path = stage.server / 'server.properties'
    properties: dict[str, str] = ui.server_properties(properties_file)
    if properties.get('server-ip') != '127.0.0.1':
        raise RuntimeError(f'{stage.name} does not bind to loopback: server-ip={properties.get("server-ip")!r}')
    properties.pop('generator-settings', None)
    properties.update({'level-type': 'minecraft:normal', 'level-seed': str(seed), 'level-name': level_name,
                       'generate-structures': 'true', 'view-distance': str(stages.VIEW_DISTANCE), 'simulation-distance': '8',
                       'spawn-protection': '0', 'allow-nether': 'true'})
    properties.update(extra_properties or {})
    properties_file.write_text(''.join(f'{key}={value}\n' for key, value in properties.items()))
    set_yaml_key(stage.server / 'bukkit.yml', 'settings', 'allow-end', 'false')
    set_yaml_key(stage.server / 'config' / 'paper-global.yml', 'misc', 'enable-nether', 'true')
    (stage.server / 'ops.json').write_text('[]')
    if skins:
        stages.stage_skins(stage.server)
    stages.offline_adapt.seed(stage.server)
    config: Path = stage.server / 'plugins' / 'Adapt' / 'adapt.toml'
    config.write_text(stages.ADAPT_TOP_LEVEL + config.read_text() + stages.ADAPT_TABLES
                      + f'\n[pack]\nbind = "127.0.0.1"\nport = {stage.pack_port}\npublicUrl = "http://127.0.0.1:{stage.pack_port}"\n')


def open_stage(tag: str, world: Path, jars: Plugins, *, world_build: bool = False, skins: bool = True,
               seed: int | None = None, extra_properties: dict[str, str] | None = None, name: str | None = None,
               expected_sha256: str | None = None) -> stages.Stage:
    """A registered, running private server named `name` (default adapt-demo-site-<tag>) on a clone of `world` (a
    template, checked against `expected_sha256` when given, or a level folder). Destroyed again if anything fails before
    it is returned."""
    if not TAG.fullmatch(tag):
        raise ValueError(f'Tag {tag!r} must be a lowercase letter then up to 11 lowercase letters or digits')
    kind, template, level = level_source(world.resolve())
    manifest: dict | None = read_manifest(template) if template is not None else None
    level_name: str = str(manifest['levelName']) if manifest is not None else 'world'
    world_seed: int = int(seed if seed is not None else manifest['seed'] if manifest is not None else
                          site_catalog.read_world(site_catalog.SITES)['seed'])
    if skins:
        for player in stages.STUDIO_PLAYERS:
            stages.skin_hash(player)
    name = name or PREFIX + tag
    if not name.startswith(stages.PREFIX):
        raise ValueError(f'{name} is not a recorder instance name')
    # A matching name, even with an expired owner PID, does not establish ownership.
    with stages.registry() as data:
        if name in data['stages']:
            raise FileExistsError(f'{name} already registered (pid {data["stages"][name].get("owner")}); left alone')
        data['stages'][name] = {'tag': tag, 'platform': 'paper', 'mc': stages.CLIENT_MC, 'state': 'creating',
                                'created': time.time(), 'owner': os.getpid(), 'world': str(world)}
    stage: stages.Stage | None = None
    created = False
    try:
        with ui.machine_lock('multiplexor', 600):
            if name in stages.listed_instances():
                raise FileExistsError(f'{name} already exists in Multiplexor and was left alone')
            stages.mux('server', 'create', name, '--type', 'paper', '--mc', stages.CLIENT_MC, '--isolated')
            created = True
            stages.mux('gameplay', 'prepare', name)
            server: Path = stages.owned_instance(name)
        if (server / 'plugins' / 'Adapt.jar').exists():
            raise RuntimeError(f'{name} came with a plugins/Adapt.jar it should not have')
        ports: set[int] = set()
        while len(ports) < 3:
            ports.add(ui.free_port())
        port, rcon_port, pack_port = sorted(ports)
        password: str = secrets.token_hex(24)
        stage = stages.Stage(tag, name, 'paper', stages.CLIENT_MC, server, port, rcon_port, pack_port,
                             stages.Console(rcon_port, password))
        configure(stage, password, jars, seed=world_seed, level_name=level_name, skins=skins, extra_properties=extra_properties)
        if template is not None:
            clone(template, server, expected_sha256)
            stage.build['template'] = {'name': template.name, 'manifestSha256': manifest_sha256(manifest or {})}
        else:
            assert level is not None
            remove(server / level_name)
            apfs_clone(level, server / level_name)
            remove(server / level_name / 'session.lock')
            stage.build['level'] = str(level)
        stage.build['levelName'] = level_name
        if world_build:
            (server / MARKER).parent.mkdir(parents=True, exist_ok=True)
            (server / MARKER).write_text('template build\n')
        with stages.registry() as data:
            data['stages'][name].update({'state': 'starting', 'server': str(server), 'port': port, 'rconPort': rcon_port,
                                         'packPort': pack_port})
        stages.mux('runtime', 'start', name, '--no-console')
        ui.wait_server(server)
        ui.wait_ticking(stage.console.rcon)
        with stages.registry() as data:
            data['stages'][name]['state'] = 'running'
        log(f'{name} up on port {port} ({kind} {world})')
        return stage
    except BaseException:
        if stage is not None:
            stage.destroy()
        elif created:
            stages.destroy_registered(name)
        else:
            stages.drop_if_ours("stages", name)
        raise


def command(stage: stages.Stage, text: str) -> str:
    """One console command; `ADAPT_QA ERROR` replies raise."""
    reply: str = plain(stage.rcon(text))
    error: re.Match[str] | None = ERROR.search(reply)
    if error is not None:
        raise RuntimeError(f'{text}: {error.group("message")}')
    return reply


def worlds(stage: stages.Stage) -> dict:
    reply: str = command(stage, 'adaptqa demo worlds')
    match: re.Match[str] | None = WORLDS_REPLY.search(reply)
    if match is None:
        raise RuntimeError(f'demo worlds: unexpected reply {reply[:300]!r}')
    return json.loads(match.group('json'))


def wait_unlocked(lock: Path, timeout: float = UNLOCK_TIMEOUT) -> None:
    """Returns once no process holds the level's session.lock (or it is gone), so the copy reads a closed world."""
    deadline: float = time.monotonic() + timeout
    while lock.is_file():
        with lock.open('r+b') as handle:
            try:
                fcntl.lockf(handle.fileno(), fcntl.LOCK_EX | fcntl.LOCK_NB)
                fcntl.lockf(handle.fileno(), fcntl.LOCK_UN)
                return
            except OSError:
                pass
        if time.monotonic() > deadline:
            raise TimeoutError(f'{lock} is still held {timeout:.0f}s after the stop')
        time.sleep(0.5)


def stop(stage: stages.Stage, level_name: str) -> None:
    """Graceful stop, then waits for the level lock to be released."""
    try:
        stage.console.command('stop')
    except ConnectionError:
        pass
    finally:
        stage.console.close()
    wait_unlocked(stage.server / level_name / 'session.lock')
    stages.wait_stopped(stage.name)


# Build ----------------------------------------------------------------------------------------------------------------

def site_build(stage: stages.Stage, site_id: str, timeout: float = SITE_BUILD_TIMEOUT,
               sleep: Callable[[float], None] = time.sleep) -> dict:
    """Polls `demo site-build <id>` every 2 s until BUILT and returns the BUILT body. UNPINNED and FAILED raise with the
    reply."""
    deadline: float = time.monotonic() + timeout
    last: str = ''
    while True:
        reply: str = command(stage, f'adaptqa demo site-build {site_id}')
        match: re.Match[str] | None = SITE_BUILD.search(reply)
        if match is None or match.group('id') != site_id:
            raise RuntimeError(f'site-build {site_id}: unexpected reply {reply[:500]!r}')
        state: str = match.group('state')
        body: str = match.group('body') or ''
        if state == 'BUILT':
            return json.loads(body)
        if state in ('UNPINNED', 'FAILED'):
            raise RuntimeError(f'site-build {site_id} {state}: {body}')
        if body != last:
            log(f'site-build {site_id} {body}')
            last = body
        if time.monotonic() > deadline:
            raise TimeoutError(f'site-build {site_id} still PENDING after {timeout:.0f}s: {body}')
        sleep(POLL_SECONDS)


def site_audit(stage: stages.Stage, site_id: str, timeout: float = SITE_BUILD_TIMEOUT,
               sleep: Callable[[float], None] = time.sleep) -> list[str]:
    """`demo site-audit <id>` polled until DONE, then every page: a SUMMARY line, then the AUDIT (failure) and MEASURE
    lines in check order."""
    deadline: float = time.monotonic() + timeout
    while True:
        reply: str = command(stage, f'adaptqa demo site-audit {site_id}')
        match: re.Match[str] | None = AUDIT_REPLY.search(reply)
        if match is None or match.group('id') != site_id:
            raise RuntimeError(f'site-audit {site_id}: unexpected reply {reply[:300]!r}')
        if match.group('state') == 'DONE':
            break
        if time.monotonic() > deadline:
            raise TimeoutError(f'site-audit {site_id} still {match.group("body")} after {timeout:.0f}s')
        sleep(POLL_SECONDS / 4)
    summary: dict = json.loads(match.group('body'))
    lines: list[str] = [f'SUMMARY {site_id} ' + json.dumps(summary, separators=(',', ':'))]
    for page in range(int(summary['pages'])):
        text: str = command(stage, f'adaptqa demo site-audit {site_id} page {page}')
        lines += [line.strip() for line in text.splitlines()[1:] if line.strip()]
    return lines


def audit(*, jars: Plugins, template: Path, sites_dir: Path, only: list[str] | None = None, tag: str = 'au') -> list[str]:
    """Runs the camera audit of every requested site on a private server cloned from the template; returns every line."""
    catalog, _ = site_catalog.read(sites_dir)
    requested: list[str] = only or list(catalog.world['sites'])
    stage: stages.Stage = open_stage(tag, template, jars, skins=False)
    lines: list[str] = []
    try:
        for site_id in requested:
            found: list[str] = site_audit(stage, site_id)
            lines += found
            log(found[0])
    finally:
        leftovers: list[str] = stage.destroy()
        if leftovers:
            log('teardown left: ' + '; '.join(leftovers))
    return lines


def update_world_json(folder: Path, fields: dict) -> None:
    path: Path = folder / 'world.json'
    data: dict = json.loads(path.read_text(encoding='utf-8'))
    data.update(fields)
    path.write_text(json.dumps(data, indent=2) + '\n', encoding='utf-8')


def utc_now() -> str:
    return datetime.datetime.now(datetime.UTC).strftime('%Y-%m-%dT%H:%M:%SZ')


def build(*, jars: Plugins, raw: Path, out: Path, sites_dir: Path, only: list[str] | None = None, tag: str = 'wb',
          update: bool = True, open_server: Callable[..., stages.Stage] = open_stage,
          stop_server: Callable[[stages.Stage, str], None] = stop, timeout: float = SITE_BUILD_TIMEOUT) -> tuple[Path, str]:
    """Builds the template at `out` (manifest.json + level/) and returns (out, manifestSha256)."""
    catalog, invalid = site_catalog.read(sites_dir)
    for text in invalid:
        log(f'site files: {text}')
    requested: list[str] = only or list(catalog.world['sites'])
    unknown: list[str] = [site_id for site_id in requested if site_id not in catalog.sites]
    if unknown:
        raise ValueError(f'unknown sites: {", ".join(unknown)}')
    seed: int = int(catalog.world['seed'])
    started: float = time.monotonic()
    staging: Path = out / '.building'
    stage: stages.Stage = open_server(tag, raw, jars, world_build=True, skins=False, seed=seed)
    try:
        info: dict = worlds(stage)
        if info.get('sitesSha256') != site_catalog.sites_sha256(sites_dir):
            raise RuntimeError('fixture jar is stale; rebuild AdaptGameplayFixture (its sitesSha256 differs from '
                               f'{sites_dir})')
        overworld: dict = next(world for world in info['worlds'] if world['key'] == site_catalog.OVERWORLD)
        if int(overworld['seed']) != seed:
            raise RuntimeError(f'world seed {overworld["seed"]} differs from world.json seed {seed}')
        if not any(world['key'] == site_catalog.NETHER for world in info['worlds']):
            raise RuntimeError('demo worlds does not list minecraft:the_nether; the Nether is off')
        built: dict[str, dict] = {}
        for site_id in requested:
            began: float = time.monotonic()
            body: dict = site_build(stage, site_id, timeout)
            anchor: list[int] = list(body['anchor'])
            if anchor != list(catalog.sites[site_id].anchor or []):
                raise RuntimeError(f'site-build {site_id} built at {anchor}, the site file says {catalog.sites[site_id].anchor}')
            built[site_id] = {'world': catalog.sites[site_id].world, 'anchor': anchor, 'digest': body['digest']}
            log(f'BUILT {site_id} {body["digest"][:12]} removed={body.get("removedEntities")} backdrop={body.get("backdrop")} '
                f'dressed={body.get("dressed")} {time.monotonic() - began:.0f}s')
        info = worlds(stage)
        folders: list[dict] = [{'path': world['folder'], 'dimension': world['key']} for world in info['worlds']]
        for world in info['worlds']:
            command(stage, f'execute in {world["key"]} run forceload remove all')
        command(stage, 'save-all flush')
        level_name: str = str(stage.build['levelName'])
        stop_server(stage, level_name)
        remove(staging)
        copy_level(stage.server, folders, level_name, staging / LEVEL)
    except BaseException:
        remove(staging)
        raise
    finally:
        leftovers: list[str] = stage.destroy()
        if leftovers:
            log('teardown left: ' + '; '.join(leftovers))
    if not stage.destroyed:
        raise RuntimeError(f'{stage.name} was not destroyed: ' + '; '.join(leftovers))
    try:
        return publish(staging, out, catalog, built, info, folders, seed, level_name, sites_dir if update else None, started)
    except BaseException:
        remove(staging)
        raise


def publish(staging: Path, out: Path, catalog: site_catalog.Catalog, built: dict[str, dict], info: dict, folders: list[dict],
            seed: int, level_name: str, sites_dir: Path | None, started: float) -> tuple[Path, str]:
    """Trims the staged level, writes the manifest, swaps it into `out` and, with `sites_dir`, updates world.json."""
    keep: dict[str, set[tuple[int, int]]] = kept_regions(kept_chunks(catalog, list(built)))
    removed: list[Path] = trim(staging / LEVEL, folders, keep)
    log(f'trim removed {len(removed)} region files')
    manifest: dict = {'format': 1, 'mc': stages.CLIENT_MC, 'paper': info['paper'], 'dataVersion': info['dataVersion'],
                      'seed': seed, 'levelName': level_name, 'folders': folders,
                      'regions': present_regions(staging / LEVEL, folders), 'sites': built,
                      'sitesSha256': info['sitesSha256'], 'files': file_digests(staging / LEVEL), 'built': utc_now()}
    (staging / MANIFEST).write_text(json.dumps(manifest, indent=2, sort_keys=True) + '\n', encoding='utf-8')
    digest: str = manifest_sha256(manifest)
    remove(out / LEVEL)
    remove(out / MANIFEST)
    (staging / LEVEL).rename(out / LEVEL)
    (staging / MANIFEST).rename(out / MANIFEST)
    remove(staging)
    if sites_dir is not None:
        update_world_json(sites_dir, {'seed': seed, 'paper': info['paper'], 'template': out.name, 'manifestSha256': digest})
    print(f'TEMPLATE {out} {digest}', flush=True)
    log(f'build took {time.monotonic() - started:.0f}s for {len(built)} sites')
    return out, digest


# Command line ---------------------------------------------------------------------------------------------------------

def exit_on_signal(signum: int, frame: object) -> None:
    for number in (signal.SIGTERM, signal.SIGHUP):
        signal.signal(number, signal.SIG_IGN)
    raise SystemExit(128 + signum)


def default_template(sites_dir: Path) -> Path:
    world: dict = site_catalog.read_world(sites_dir)
    return TEMPLATES / f'{world["mc"]}-{world["seed"]}'


def parse(argv: list[str]) -> argparse.Namespace:
    parser = argparse.ArgumentParser(prog='recorder.world', description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    commands = parser.add_subparsers(dest='command', required=True)
    build_parser = commands.add_parser('build', help='build the template from the raw world')
    build_parser.add_argument('--sites', type=lambda text: [part for part in text.split(',') if part], default=None,
                              help='comma-separated site ids (default: every site, world.json order)')
    build_parser.add_argument('--sites-dir', type=Path, default=site_catalog.SITES)
    build_parser.add_argument('--fixture', type=Path, default=None, help='fixture jar (default ADAPT_DEMO_FIXTURE_JAR)')
    build_parser.add_argument('--adapt', type=Path, default=None, help='Adapt plugin jar (default ADAPT_DEMO_SERVER_JAR)')
    build_parser.add_argument('--raw', type=Path, default=None, help='raw level (default <template>/raw)')
    build_parser.add_argument('--out', type=Path, default=None, help='template folder (default build/demo/world/<mc>-<seed>)')
    build_parser.add_argument('--tag', default='wb', help='server name adapt-demo-site-<tag>')
    build_parser.add_argument('--no-update', action='store_true', help='leave world.json unchanged')
    build_parser.add_argument('--timeout', type=float, default=SITE_BUILD_TIMEOUT, help='seconds per site-build')
    verify_parser = commands.add_parser('verify', help='re-hash a template against its manifest')
    verify_parser.add_argument('template', type=Path, nargs='?', default=None)
    verify_parser.add_argument('--sites-dir', type=Path, default=site_catalog.SITES)
    clone_parser = commands.add_parser('clone', help='clone a template into a server folder')
    clone_parser.add_argument('template', type=Path)
    clone_parser.add_argument('server', type=Path)
    audit_parser = commands.add_parser('audit', help='camera audit (demo site-audit) of every site on a template clone')
    audit_parser.add_argument('template', type=Path, nargs='?', default=None)
    audit_parser.add_argument('--sites', type=lambda text: [part for part in text.split(',') if part], default=None)
    audit_parser.add_argument('--sites-dir', type=Path, default=site_catalog.SITES)
    audit_parser.add_argument('--fixture', type=Path, default=None, help='fixture jar (default ADAPT_DEMO_FIXTURE_JAR)')
    audit_parser.add_argument('--adapt', type=Path, default=None, help='Adapt plugin jar (default ADAPT_DEMO_SERVER_JAR)')
    audit_parser.add_argument('--tag', default='au', help='server name adapt-demo-site-<tag>')
    return parser.parse_args(argv)


def main(argv: list[str]) -> int:
    arguments: argparse.Namespace = parse(argv)
    if arguments.command == 'verify':
        template: Path = arguments.template or default_template(arguments.sites_dir)
        problems: list[str] = verify(template)
        for text in problems:
            print(text)
        print(f'{template}: {"OK" if not problems else f"{len(problems)} mismatches"} '
              f'manifestSha256={manifest_sha256(read_manifest(template))}')
        return 1 if problems else 0
    if arguments.command == 'clone':
        manifest: dict = clone(arguments.template, arguments.server)
        print(f'CLONED {arguments.template} -> {arguments.server} {manifest_sha256(manifest)}')
        return 0
    for number in (signal.SIGTERM, signal.SIGHUP):
        signal.signal(number, exit_on_signal)
    if arguments.command == 'audit':
        lines: list[str] = audit(jars=plugins(arguments.fixture, arguments.adapt),
                                 template=(arguments.template or default_template(arguments.sites_dir)).resolve(),
                                 sites_dir=arguments.sites_dir.resolve(), only=arguments.sites, tag=arguments.tag)
        for text in lines:
            print(text, flush=True)
        failures: int = sum(1 for text in lines if text.startswith('AUDIT '))
        print(f'AUDITED {sum(1 for text in lines if text.startswith("SUMMARY "))} sites, {failures} failures', flush=True)
        return 1 if failures else 0
    out: Path = (arguments.out or default_template(arguments.sites_dir)).resolve()
    raw: Path = (arguments.raw or default_template(arguments.sites_dir) / 'raw').resolve()
    build(jars=plugins(arguments.fixture, arguments.adapt), raw=raw, out=out, sites_dir=arguments.sites_dir.resolve(),
          only=arguments.sites, tag=arguments.tag, update=not arguments.no_update, timeout=arguments.timeout)
    return 0


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))
