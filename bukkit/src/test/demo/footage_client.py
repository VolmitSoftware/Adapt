"""Lane clients for footage: throwaway copies of a Prism instance, launched on Prism's default account.

The source instance is named by ADAPT_DEMO_PRISM_INSTANCE and is only read. Each copy is named AdaptFootage-<lane>, gets the client bridge, Flashback and the
Adapt mod, loses the mods that fight a hidden window, is muted, and is deleted when its lane retires. An opponent stage
adds AdaptFootage-<lane>-opponent, the only copy that launches offline, as AQAOpponent.
"""
import functools
from dataclasses import dataclass
import json
import re
import os
import shutil
import subprocess
import threading
import time
from pathlib import Path

import run as clientqa

SOURCE_ENV: str = 'ADAPT_DEMO_PRISM_INSTANCE'
PREFIX: str = 'AdaptFootage-'
OPPONENT_SUFFIX: str = '-opponent'
OPPONENT_TITLE: str = ' Opponent'
QA_PREFIX: str = 'AQA'
TITLE: str = 'Adapt Footage '
INSTANCES: Path = clientqa.PRISM / 'instances'
COPY_SKIPS: frozenset[str] = frozenset({'minecraft/saves', 'minecraft/logs', 'minecraft/screenshots', 'minecraft/crash-reports',
                                        'minecraft/flashback', 'minecraft/downloads', 'minecraft/command_history.txt',
                                        'minecraft/debug-profile.json', 'minecraft/realms_persistence.json'})
DISABLED_MODS: tuple[str, ...] = ('dynamic-fps', 'ixeris', 'crashassistant', 'controlify')
DROPPED_KEYS: frozenset[str] = frozenset({'uuid', 'ManagedPack', 'ManagedPackID', 'ManagedPackName', 'ManagedPackType', 'ManagedPackVersionID',
                                          'ManagedPackVersionName', 'lastLaunchTime', 'lastTimePlayed', 'totalTimePlayed'})
CONSOLE_KEYS: dict[str, str] = {'OverrideConsole': 'true', 'ShowConsole': 'false', 'ShowConsoleOnError': 'false', 'AutoCloseConsole': 'true',
                                'OverrideMemory': 'true', 'MinMemAlloc': '1024', 'MaxMemAlloc': '3072', 'LowMemWarning': 'false'}
SOUND_CATEGORIES: tuple[str, ...] = ('master', 'music', 'record', 'weather', 'block', 'hostile', 'neutral', 'player', 'ambient', 'voice', 'ui')
OPTIONS: dict[str, str] = {'pauseOnLostFocus': 'false', 'enableVsync': 'false', 'maxFps': '60', 'inactivityFpsLimit': '"afk"', 'fullscreen': 'false',
                           'tutorialStep': 'none', 'skipMultiplayerWarning': 'true', 'onboardAccessibility': 'false', 'joinedFirstServer': 'true',
                           'autoJump': 'false', 'narrator': '0', 'realmsNotifications': 'false', 'chatVisibility': '2', 'hideServerAddress': 'true',
                           **{'soundCategory_' + category: '0.0' for category in SOUND_CATEGORIES}}
ADAPT_MOD: str = 'Adapt.jar'
PRISM_APP: Path = clientqa.LAUNCHER.parents[2]
FOREGROUND: str = 'type="Foreground"'


def source_instance() -> Path:
    """The Prism instance lane copies are made from, named by ADAPT_DEMO_PRISM_INSTANCE; there is no default."""
    name: str = os.environ.get(SOURCE_ENV, '').strip()
    if not name or '/' in name or name in ('.', '..'):
        raise RuntimeError('Set ' + SOURCE_ENV + ' to the Prism instance folder name the footage clients are copied from')
    return INSTANCES / name


def lane_name(lane: int) -> str:
    return PREFIX + str(lane)


def opponent_name(lane: int) -> str:
    return lane_name(lane) + OPPONENT_SUFFIX


def owned(instance: Path) -> bool:
    return (re.fullmatch(re.escape(PREFIX) + r'[1-9][0-9]*(?:' + re.escape(OPPONENT_SUFFIX) + ')?', instance.name) is not None
            and instance.parent == INSTANCES)


def copy_skips(base: Path, folder: str, names: list[str]) -> set[str]:
    prefix: str = Path(folder).relative_to(base).as_posix()
    return {name for name in names if (name if prefix == '.' else prefix + '/' + name) in COPY_SKIPS}


def rewrite_config(config: Path, title: str, values: dict[str, str]) -> None:
    lines: list[str] = [line for line in config.read_text(errors='replace').splitlines() if line.split('=', 1)[0].strip() not in DROPPED_KEYS]
    config.write_text('\n'.join(lines) + '\n')
    clientqa.set_instance_keys(config, {'name': title, **values})


def set_options(options: Path, values: dict[str, str]) -> None:
    pending: dict[str, str] = dict(values)
    lines: list[str] = []
    for line in options.read_text(errors='replace').splitlines() if options.is_file() else []:
        key: str = line.split(':', 1)[0]
        lines.append(key + ':' + pending.pop(key) if key in pending else line)
    lines.extend(key + ':' + value for key, value in pending.items())
    options.write_text('\n'.join(lines) + '\n')


@dataclass(frozen=True)
class Setup:
    """What the studio puts into a lane copy: the bridge port, token and output folder, and the mods it installs."""
    port: int
    token: str
    output: Path
    pinned: list[Path]
    bridge: Path
    adapt_mod: Path


KEEP_COPIES_ENV: str = 'ADAPT_DEMO_KEEP_COPIES'


def keep_copies() -> bool:
    """With ADAPT_DEMO_KEEP_COPIES set, lane copies outlive their runs and are reconfigured in place, so a running
    Prism that no longer notices new instance folders (a stalled fseventsd) can still launch them. Delete the copies
    by hand afterwards."""
    return bool(os.environ.get(KEEP_COPIES_ENV))


def create(lane: int, setup: Setup, source: Path | None = None, *, opponent: bool = False) -> Path:
    """Copies the source instance to the lane folder, or the lane's opponent folder, fully configured, so Prism never
    sees it unconfigured and never has to reload it; a leftover copy of a crashed run is replaced (reconfigured in place
    when copies are kept)."""
    target: Path = INSTANCES / (opponent_name(lane) if opponent else lane_name(lane))
    if target.exists() and keep_copies() and owned(target):
        configure(target, setup)
        return target
    if target.exists():
        delete(target)
    source = source or source_instance()
    if owned(source):
        raise RuntimeError('The source instance must not be a footage lane copy: ' + str(source))
    if not (source / 'instance.cfg').is_file() or not (source / 'minecraft').is_dir():
        raise RuntimeError('The source instance ' + str(source) + ' is missing')
    staging: Path = INSTANCES.parent / ('.' + target.name + '.copy')
    shutil.rmtree(staging, ignore_errors=True)
    shutil.copytree(source, staging, symlinks=True, ignore=functools.partial(copy_skips, source))
    for jar in (staging / 'minecraft' / 'mods').glob('*.jar'):
        if jar.name.lower().startswith(DISABLED_MODS):
            jar.unlink()
    rewrite_config(staging / 'instance.cfg', TITLE + str(lane) + (OPPONENT_TITLE if opponent else ''), CONSOLE_KEYS)
    configure(staging, setup)
    staging.rename(target)
    return target


def configure(instance: Path, setup: Setup) -> None:
    """Writes the files the studio owns into a copy: bridge settings, pinned mods, the Adapt mod, options. Prism's
    low memory warning stays off: it is a modal dialog a hidden launch never answers, so the launch stalls."""
    game: Path = instance / 'minecraft'
    clientqa.set_instance_keys(instance / 'instance.cfg', {'OverrideJavaArgs': 'true', 'LowMemWarning': 'false',
                                                            'JvmArgs': clientqa.jvm_arguments(setup.port, setup.token, setup.output), **clientqa.WINDOW_KEYS})
    mods: Path = game / 'mods'
    clientqa.install_mods(mods, setup.pinned)
    shutil.copy2(setup.bridge, mods / clientqa.BRIDGE_JAR)
    shutil.copy2(setup.adapt_mod, mods / ADAPT_MOD)
    clientqa.write_flashback_config(game)
    set_options(game / 'options.txt', OPTIONS)


def launch_command(instance: Path, server: str | None, offline: str | None = None) -> list[str]:
    """The Prism launch of a lane copy on Prism's default account. Only the opponent copy may launch offline, and only
    under an AQA name. `open -g -j` starts Prism hidden and in the background: run directly, Prism becomes the frontmost
    app and takes the desktop focus."""
    if offline is not None and (not instance.name.endswith(OPPONENT_SUFFIX) or not offline.startswith(QA_PREFIX)):
        raise ValueError('Only the opponent copy launches offline, and only under an ' + QA_PREFIX + ' name; refused ' + instance.name + ' as ' + offline)
    command: list[str] = ['open', '-g', '-j', '-n', '-a', str(PRISM_APP), '--args', '--launch', instance.name]
    if server is not None:
        command.extend(['--server', server])
    if offline is not None:
        command.extend(['--offline', offline])
    return command


def foreground_pids(instance: Path) -> list[int]:
    found: list[int] = []
    for pid in clientqa.client_processes(instance):
        asn: str = subprocess.run(['lsappinfo', 'find', 'pid=' + str(pid)], capture_output=True, text=True).stdout.strip()
        if asn and FOREGROUND in subprocess.run(['lsappinfo', 'info', '-app', asn], capture_output=True, text=True).stdout:
            found.append(pid)
    return found


BUNDLE_ID: re.Pattern[str] = re.compile(r'bundleID="([^"]+)"')
PRISM_BUNDLE: str = 'org.prismlauncher.PrismLauncher'
FOCUS_LIMIT: float = 1.0


def front_bundle() -> str:
    """The bundle id of the frontmost app, or an empty string."""
    asn: str = subprocess.run(['lsappinfo', 'front'], capture_output=True, text=True).stdout.strip()
    info: str = subprocess.run(['lsappinfo', 'info', '-only', 'bundleID', asn], capture_output=True, text=True).stdout if asn else ''
    match: re.Match[str] | None = BUNDLE_ID.search(info)
    return match.group(1) if match else ''


class Watchdog:
    """Keeps the desktop focus where it was while lane clients run. Prism activates itself when it starts, even under
    `open -g`, so whenever Prism is the frontmost app the app that was frontmost before it is activated again. A lane
    client that macOS lists as a foreground app is killed."""

    def __init__(self, instance: Path, poll: float = 0.1) -> None:
        self.instances: list[Path] = [instance]
        self.poll: float = poll
        self.stopped: threading.Event = threading.Event()
        self.killed: list[int] = []
        self.restored: int = 0
        self.previous: str = front_bundle()
        self.front_since: float | None = None
        self.longest: float = 0.0
        self.violation: str = ''
        self.thread: threading.Thread = threading.Thread(target=self.loop, daemon=True)

    def start(self) -> None:
        self.thread.start()

    def watch(self, instance: Path) -> None:
        self.instances.append(instance)

    def stop(self) -> None:
        self.stopped.set()
        self.thread.join(timeout=5.0)

    def loop(self) -> None:
        ticks: int = 0
        while not self.stopped.wait(self.poll):
            front: str = front_bundle()
            if front == PRISM_BUNDLE:
                now: float = time.monotonic()
                self.front_since = now if self.front_since is None else self.front_since
                self.longest = max(self.longest, now - self.front_since)
                if now - self.front_since > FOCUS_LIMIT and not self.violation:
                    self.violation = 'Prism held the front for ' + format(now - self.front_since, '.1f') + ' s'
                if self.previous:
                    subprocess.run(['open', '-b', self.previous], capture_output=True)
                    self.restored += 1
            else:
                self.front_since = None
                if front:
                    self.previous = front
            ticks += 1
            if ticks % 3 == 0:
                for instance in tuple(self.instances):
                    for pid in foreground_pids(instance):
                        subprocess.run(['kill', '-9', str(pid)], capture_output=True)
                        self.killed.append(pid)
                        print('[WATCHDOG] ' + instance.name + ' became a foreground app (pid ' + str(pid) + '); killed', flush=True)


def delete(instance: Path, timeout: float = 30.0) -> None:
    """Deletes a lane copy after its client has exited."""
    if not owned(instance):
        raise RuntimeError('Refusing to delete an instance the footage lanes do not own: ' + str(instance))
    deadline: float = time.monotonic() + timeout
    while clientqa.client_processes(instance):
        if time.monotonic() >= deadline:
            raise RuntimeError(instance.name + ' is still running; not deleting it')
        time.sleep(0.5)
    shutil.rmtree(instance)


def copies() -> list[Path]:
    return sorted(path for path in INSTANCES.glob(PREFIX + '*') if owned(path))


def describe(instance: Path) -> dict[str, object]:
    mods: list[str] = sorted(jar.name for jar in (instance / 'minecraft' / 'mods').glob('*.jar'))
    return {'instance': instance.name, 'mods': mods, 'bytes': sum(path.stat().st_size for path in instance.rglob('*') if path.is_file())}


if __name__ == '__main__':
    print(json.dumps([describe(path) for path in copies()], indent=1))
