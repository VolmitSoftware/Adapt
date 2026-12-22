"""Hidden, muted 26.4 Fabric client on a stage, driven through the bridge mailbox.

A lane is ready only after the bridge reports its window hidden, unfocused, without a grabbed cursor and with every sound
category silent. The OS watchdog (uiclient.Watchdog) kills the client the moment a window shows or takes focus, and
every bridge reply is checked again, so a violation mid-take kills the lane instead of recording on."""
from __future__ import annotations

import json
import os
import re
import shutil
import signal
import sys
import time
from contextlib import suppress
from dataclasses import dataclass, field
from pathlib import Path
from subprocess import Popen

from . import stage as stages
from .stage import Stage, ui

DEMO: Path = Path(__file__).resolve().parents[1]
if str(DEMO) not in sys.path:
    sys.path.insert(0, str(DEMO))
import hidden_capture
import proof_bridge

ROLES: tuple[str, ...] = ('actor', 'observer', 'opponent')
VIEWS: tuple[str, ...] = ('modded', 'plain', 'pack', 'metal')
NAME: re.Pattern[str] = re.compile(r'[a-z][a-z0-9]{0,12}')
TARGET: ui.Target = ui.Target('fabric', stages.CLIENT_MC, 'paper')
WIDTH: int = 1920
HEIGHT: int = 1080
# guiScale 3 at 1920x1080 keeps the 640x360 GUI space the 1280x720 scenarios were written against.
# maxFps 30: a stage runs up to three hidden clients and only the one that films needs frames; the capture lifts its
# limit while it records (FrameGrab). At 120 the two idle clients drew frames nobody kept and took CPU from the filming
# one, whose capture then fell behind the server (site proof run, 2026-12-17).
OPTIONS: tuple[str, ...] = ('bobView:true', f'renderDistance:{stages.VIEW_DISTANCE}', 'simulationDistance:8', 'maxFps:30',
                            'enableVsync:false', 'tutorialStep:none', 'musicToast:"never"', 'notificationDisplayTime:0.5',
                            'chatOpacity:0.0', 'resourcePacks:[]', 'incompatibleResourcePacks:[]', 'startedCleanly:true',
                            'allowServerListing:false', 'sprintWindow:0', 'toggleSprint:false')
# sprintWindow 0: spar and approach release and re-press forward within the client's default 7-tick double-tap window,
# which starts a sprint the beat never asked for, and a sprinting hit adds a level of knockback. Beats that mean to sprint
# hold the sprint key.
GUI_SCALE: int = 3
# The modded client's HUD layout (adapters client-common HudLayoutStore), read again within a second of a change.
HUD_FILE: Path = Path('config') / 'adapt-hud.json'
HUD_SCHEMA: int = 4
HUD_WIDGETS: tuple[str, ...] = ('skills', 'resources', 'abilities', 'notices', 'toasts')
HUD_PROFILE: str = 'recording'
AUDIO_ENV: dict[str, str] = {'ALSOFT_DRIVERS': 'null', 'SDL_AUDIODRIVER': 'dummy'}
METAL_INSTANCE: Path = ui.launcher.PRISM / 'instances' / 'Fabulously Optimized 16.0.0-alpha.2 for 26.4 METAL' / 'minecraft'
READY_TIMEOUT: float = 300.0
# The OS watchdog polls every 250 ms; this long without a new sample means it is failing or gone.
WATCHDOG_STALL: float = 5.0
WATCHDOG_RESAMPLE: float = 10.0


def stall_limit() -> float:
    """WATCHDOG_STALL, stretched by how far the one-minute load average is over the core count."""
    return WATCHDOG_STALL * max(1.0, os.getloadavg()[0] / (os.cpu_count() or 1))
ACTOR_NAME: str = stages.ACTOR_NAME
OPPONENT_NAME: str = stages.OPPONENT_NAME


def quiet_agent() -> Path:
    value: str = os.environ.get('ADAPT_DEMO_QUIET_AGENT', '')
    if not value:
        raise FileNotFoundError('ADAPT_DEMO_QUIET_AGENT is not set. Point it at quiet-agent.jar, built by Wormholes '
                                'src/test/client/build.sh into Wormholes/build/client-automator/quiet-agent.jar.')
    agent: Path = Path(value).expanduser().resolve()
    if not agent.is_file():
        raise FileNotFoundError(f'ADAPT_DEMO_QUIET_AGENT={value} is not a file; rebuild it with Wormholes src/test/client/build.sh.')
    return agent


def client_jar() -> Path:
    return stages.configured_jar('ADAPT_DEMO_CLIENT_JAR') or stages.newest(
        stages.ROOT / 'adapters' / 'fabric' / 'build' / stages.CLIENT_MC / 'libs',
        f'Adapt v* [[]Fabric] {stages.CLIENT_MC}+*.jar', 'ADAPT_DEMO_CLIENT_JAR')


def bridge_jar() -> Path | None:
    """A prebuilt bridge (ADAPT_DEMO_BRIDGE_JAR, with its bridge.json in the same folder), or None to build from source."""
    jar: Path | None = stages.configured_jar('ADAPT_DEMO_BRIDGE_JAR')
    if jar is not None and not (jar.parent / 'bridge.json').is_file():
        raise FileNotFoundError(f'ADAPT_DEMO_BRIDGE_JAR={jar} has no bridge.json beside it')
    return jar


def metal_instance() -> Path:
    return Path(os.environ.get('ADAPT_DEMO_METAL_INSTANCE') or METAL_INSTANCE).expanduser()


def player_name(name: str, role: str) -> str:
    """The account a lane logs in as: the fixed studio actor or opponent, or an AQA name for an observer, which is never filmed."""
    if role == 'actor':
        return ACTOR_NAME
    if role == 'opponent':
        return OPPONENT_NAME
    return 'AQA' + name[0].upper() + name[1:]


def wears(row: dict | None, name: str, texture: str) -> bool:
    """Whether a player-list row or the client's own player state is `name` drawn with the texture hash `texture`."""
    url: object = (row or {}).get('skinUrl')
    return (row or {}).get('name') == name and isinstance(url, str) and url.rstrip('/').endswith('/' + texture)


def sees(state: dict, name: str) -> bool:
    """Whether this client's player list shows the studio account `name` in its own skin."""
    texture: str = stages.skin_hash(name)
    return any(wears(row, name, texture) for row in state.get('players', []))


def widget_center(widget: dict) -> tuple[float, float]:
    return widget['x'] + widget.get('width', 70) / 2, widget['y'] + widget.get('height', 12) / 2


class LaneClient(hidden_capture.HiddenClient):
    """HiddenClient that refuses to talk to a dead or exposed client and checks every reply for the hidden contract."""

    def __init__(self, mailbox: Path, lane: Lane, *, modded: bool):
        super().__init__(mailbox, modded=modded)
        self.lane: Lane = lane
        if modded:
            self.keybinds = proof_bridge.KEYBINDS

    def send(self, operation: str, **fields: object) -> dict:
        self.lane.guard()
        response: dict = super().send(operation, **fields)
        self.lane.inspect(response)
        return response


@dataclass
class Lane:
    name: str
    role: str
    view: str
    player: str
    stage: Stage
    folder: Path
    process: Popen
    watchdog: ui.Watchdog
    build: dict
    client: LaneClient = field(init=False)
    ready: bool = False
    closed: bool = False
    watch_samples: int = 0
    watch_seen: float = field(default_factory=time.monotonic)

    def __post_init__(self) -> None:
        self.client = LaneClient(self.folder / 'mail', self, modded=self.view in ('modded', 'metal'))

    @property
    def game(self) -> Path:
        return self.folder / 'game'

    @classmethod
    def launch(cls, stage: Stage, name: str, role: str, view: str = 'modded') -> Lane:
        if not NAME.fullmatch(name):
            raise ValueError(f'Lane name {name!r} must be a lowercase letter then up to 12 lowercase letters or digits')
        if role not in ROLES:
            raise ValueError(f'Lane role {role!r} is not one of {", ".join(ROLES)}')
        if view not in VIEWS:
            raise ValueError(f'Lane view {view!r} is not one of {", ".join(VIEWS)}')
        folder: Path = stages.LANES / name
        player: str = player_name(name, role)
        with stages.registry() as data:
            if name in data['lanes'] or folder.exists():
                raise FileExistsError(f'Lane {name} is already registered or its folder exists; run clean first')
            if role != 'observer' and any(info.get('stage') == stage.name and info.get('role') == role for info in data['lanes'].values()):
                raise FileExistsError(f'{stage.name} already has its {role} lane; a stage has one {player}')
            data['lanes'][name] = {'stage': stage.name, 'role': role, 'view': view, 'player': player, 'dir': str(folder),
                                   'state': 'launching', 'created': time.time(), 'owner': os.getpid()}
        lane: Lane | None = None
        try:
            agent: Path = quiet_agent()
            process, watchdog, build = start_client(stage, folder, player, view, agent)
            with stages.registry() as data:
                data['lanes'][name]['pid'] = process.pid
            lane = cls(name, role, view, player, stage, folder, process, watchdog, build)
            lane.wait_ready()
            return lane
        except BaseException:
            if lane is not None:
                lane.close()
            else:
                with stages.registry() as data:
                    entry: dict = data['lanes'][name]
                if not stages.reap_lane(name, entry):
                    with stages.registry() as data:
                        data['lanes'].pop(name, None)
            raise

    def guard(self) -> None:
        """Fails closed: a violation, a dead client, or an OS watchdog that died or stopped sampling all stop the lane."""
        self.watchdog.check()
        if self.process.poll() is not None:
            raise RuntimeError(f'Lane {self.name} client exited with {self.process.returncode}')
        thread = self.watchdog.thread
        if thread is None or not thread.is_alive():
            raise RuntimeError(f'Lane {self.name} window watchdog is not running')
        now: float = time.monotonic()
        if self.watchdog.samples != self.watch_samples:
            self.watch_samples, self.watch_seen = self.watchdog.samples, now
        elif now - self.watch_seen > stall_limit():
            # The sampler thread starves on a loaded host; a sample taken here settles whether the window is still hidden.
            if not self.watchdog.sample(WATCHDOG_RESAMPLE):
                raise RuntimeError(f'Lane {self.name} window watchdog took no sample for {now - self.watch_seen:.1f}s')
            self.watchdog.check()
            self.watch_samples, self.watch_seen = self.watchdog.samples, time.monotonic()

    def inspect(self, response: dict) -> None:
        window: dict | None = response.get('window')
        if window is None:
            return
        exposed: list[str] = [key for key in ('visible', 'focused', 'cursorDisabled') if window.get(key)]
        loudest: object = response.get('audio', {}).get('loudestCategory')
        if exposed or loudest != 0:
            report: dict = {'exposed': exposed, 'loudestCategory': loudest}
            self.kill(report)
            raise RuntimeError(f'Lane {self.name} broke the hidden and silent contract and was killed: {json.dumps(report)}')

    def kill(self, report: dict) -> None:
        for pid in sorted({self.process.pid, *ui.client_pids(self.game)}):
            with suppress(ProcessLookupError):
                os.kill(pid, signal.SIGKILL)
        (self.folder / 'violation.json').write_text(json.dumps(report, indent=2))

    def wait_ready(self, timeout: float = READY_TIMEOUT) -> None:
        deadline: float = time.monotonic() + timeout
        log: Path = self.folder / 'client.log'
        while not (log.is_file() and ' advancements' in log.read_text(errors='ignore')):
            self.guard()
            if time.monotonic() > deadline:
                raise TimeoutError(f'Lane {self.name} did not finish joining {self.stage.name}')
            time.sleep(0.5)
        answered: bool = False
        settled: int = 0
        while settled < 2:
            if time.monotonic() > deadline:
                raise TimeoutError(f'Lane {self.name} did not settle after joining')
            state: dict = self.client.send('state')
            screen: dict | None = state.get('screen')
            if ui.is_pack_prompt(screen):
                label: str = 'Yes' if self.view == 'pack' else 'No'
                button: dict = next(widget for widget in screen['widgets'] if widget.get('message') == label)
                x, y = widget_center(button)
                self.client.send('click', x=x, y=y, button='left')
                answered = True
                settled = 0
            elif self.settled(state, answered):
                settled += 1
            else:
                settled = 0
            time.sleep(1.0)
        if self.watchdog.samples <= 0:
            raise RuntimeError(f'Lane {self.name} window watchdog has not sampled the client yet')
        (self.folder / 'ready').write_text('hidden and muted')
        with stages.registry() as data:
            data['lanes'][self.name]['state'] = 'ready'
        self.ready = True

    def settled(self, state: dict, answered: bool) -> bool:
        player: dict = state.get('player', {})
        # A player's view bobs as they walk; options.txt sets it, and a client that dropped it films a gliding camera.
        if not player.get('connected') or state.get('screen') or state.get('overlay') or player.get('bobView') is not True:
            return False
        if self.role == 'observer':
            if not sees(state, ACTOR_NAME):
                return False
        elif not (player.get('skinLoaded') is True and wears(player, self.player, stages.skin_hash(self.player))):
            return False
        server_pack: bool = any(ui.is_server_pack(pack) for pack in state.get('resourcePacks', []))
        if self.view == 'pack':
            return server_pack
        if self.view == 'plain':
            return answered and not server_pack
        return True

    def picture(self, gamma: float, hud: bool) -> None:
        """Brightness through the bridge and, on a modded client, Adapt's HUD widgets through its own layout file: the
        defaults when the HUD is the clip's subject, every widget hidden otherwise. The pre-take settle outlasts the
        client's one-second layout check."""
        state: dict = self.client.send('gamma', value=gamma)
        if state.get('player', {}).get('gamma') != gamma:
            raise RuntimeError(f'Lane {self.name} kept gamma {state.get("player", {}).get("gamma")!r}, not {gamma}')
        if self.view not in ('modded', 'metal'):
            return
        # The editor writes its working layout on removal. Close it before restoring the next take's layout.
        if state.get('screen'):
            self.client.send('close-screen')
        layout: Path = self.game / HUD_FILE
        if hud:
            layout.unlink(missing_ok=True)
            return
        widgets: list[dict] = [{'id': name, 'kind': name, 'visible': False} for name in HUD_WIDGETS]
        profile: dict = {'schema': HUD_SCHEMA, 'name': HUD_PROFILE, 'widgets': widgets}
        layout.parent.mkdir(parents=True, exist_ok=True)
        pending: Path = layout.with_suffix('.tmp')
        pending.write_text(json.dumps({'schema': HUD_SCHEMA, 'active': HUD_PROFILE, 'profiles': [profile]}, indent=2))
        pending.replace(layout)

    def close(self) -> list[str]:
        """Quits the client, kills what is left of it and deletes the lane folder. Touches nothing else."""
        if self.closed:
            return []
        self.watchdog.stop()
        mailbox: Path = self.folder / 'mail'
        if self.process.poll() is None and not (mailbox / 'command.json').exists():
            with suppress(OSError):
                pending: Path = mailbox / 'request.tmp'
                pending.write_text(json.dumps({'op': 'quit'}))
                pending.replace(mailbox / 'command.json')
        with suppress(Exception):
            self.process.wait(timeout=40)
        if self.process.poll() is None:
            self.process.kill()
            with suppress(Exception):
                self.process.wait(timeout=10)
        with stages.registry() as data:
            entry: dict = data['lanes'].get(self.name, {'dir': str(self.folder)})
        errors: list[str] = stages.reap_lane(self.name, entry)
        if not errors:
            with stages.registry() as data:
                data['lanes'].pop(self.name, None)
            self.closed = True
        return errors


def start_client(stage: Stage, folder: Path, player: str, view: str, agent: Path) -> tuple[Popen, ui.Watchdog, dict]:
    folder.mkdir(parents=True, mode=0o700)
    (folder / 'mail').mkdir(mode=0o700)
    game: Path = folder / 'game'
    ui.ensure_watcher()
    audit: dict = ui.audit(TARGET, bridge_jar())
    if not audit['ok']:
        raise RuntimeError('Hidden audit failed; refusing to launch: ' + json.dumps(audit)[:1500])
    mod: Path | None = None if view in ('plain', 'pack') else client_jar()
    extra: list[Path] = []
    metal: Path = metal_instance()
    if view == 'metal':
        renderers: list[Path] = sorted((metal / 'mods').glob('metal-*.jar'))
        if len(renderers) != 1:
            raise FileNotFoundError(f'Expected one metal-*.jar in {metal / "mods"}, found {len(renderers)}; set ADAPT_DEMO_METAL_INSTANCE')
        if ui.audit_classpath(renderers)['unhandled']:
            raise RuntimeError(f'{renderers[0].name} calls window functions the bridge does not neutralise')
        extra = renderers
    bindings: list[str] = proof_bridge.client_options(stages.CLIENT_MC) if mod is not None else []
    if mod is not None and not bindings:
        raise RuntimeError('Missing game data version for the recording key bindings')
    ui.prepare_game(TARGET, game, mod, Path(audit['bridge']), extra, ui.options_text(GUI_SCALE, [*OPTIONS, *bindings]))
    if view == 'metal':
        (game / 'config').mkdir(exist_ok=True)
        shutil.copy2(metal / 'config' / 'mcopt.properties', game / 'config' / 'mcopt.properties')
    jvm: list[str] = ['-javaagent:' + str(agent), '-Dadapt.ui.hidden=true', '-Dadapt.ui.mailbox=' + str(folder / 'mail'),
                      '-Djava.awt.headless=true', '-Dapple.awt.UIElement=true', '--enable-native-access=ALL-UNNAMED']
    game_args: list[str] = ['--width', str(WIDTH), '--height', str(HEIGHT), '--quickPlayMultiplayer', f'127.0.0.1:{stage.port}']
    plan: ui.launcher.LaunchPlan = ui.launcher.plan(ui.components(TARGET), ui.build_bridge.jdk(TARGET.java) / 'bin' / 'java',
                                                    game, player, ui.offline_uuid(player), ui.build_bridge.OUTPUT / 'meta',
                                                    jvm, game_args)
    runtime: dict = ui.audit_classpath(plan.classpath)
    if runtime['unhandled']:
        raise RuntimeError('Loader jars call window functions the bridge does not neutralise: ' + json.dumps(runtime['unhandled'])[:1500])
    if '-Dadapt.ui.hidden=true' not in plan.jvm_args or '-javaagent:' + str(agent) not in plan.jvm_args:
        raise RuntimeError('Launch plan lost the hidden flag or the quiet agent')
    # launcher.start passes os.environ to the JVM, so the audio drivers are silenced here.
    os.environ.update(AUDIO_ENV)
    process: Popen = ui.launcher.start(plan, game, folder / 'client.log')
    watchdog: ui.Watchdog = ui.Watchdog(game, folder)
    watchdog.start(process.pid)
    jars: dict[str, Path | None] = {'mod': mod, 'bridge': Path(audit['bridge'])}
    jars.update({'renderer': renderer for renderer in extra})
    return process, watchdog, stages.installed(jars)
