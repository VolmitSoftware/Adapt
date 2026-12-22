import hashlib
import json
import os
import shutil
import signal
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
sys.path.insert(0, str(Path(__file__).resolve().parent))
import hidden_capture
import skin_fixtures
from recorder import lane as lanes
from recorder import stage as stages

HIDDEN: dict = {'visible': False, 'focused': False, 'cursorDisabled': False, 'cursorX': 0, 'cursorY': 0}


def state(**changes: object) -> dict:
    reply: dict = {'window': dict(HIDDEN), 'audio': {'loudestCategory': 0}, 'player': skin_fixtures.player('Magic_Psycho'),
                   'players': skin_fixtures.rows('Magic_Psycho'), 'screen': None, 'overlay': None, 'resourcePacks': ['vanilla'],
                   'events': {}}
    reply.update(changes)
    return reply


PROMPT: dict = {'class': 'net.minecraft.client.gui.screens.PackConfirmScreen', 'title': 'This server recommends',
                'widgets': [{'message': 'Yes', 'x': 100, 'y': 200, 'width': 150, 'height': 20},
                            {'message': 'No', 'x': 300, 'y': 200, 'width': 150, 'height': 20}]}


class FakeProcess:
    def __init__(self, pid: int):
        self.pid: int = pid
        self.returncode: int | None = None

    def poll(self) -> int | None:
        return self.returncode

    def wait(self, timeout: float | None = None) -> int:
        if self.returncode is None:
            raise subprocess.TimeoutExpired('java', timeout or 0)
        return self.returncode

    def kill(self) -> None:
        self.returncode = -9


class FakeWatchdog:
    """A live watchdog takes a new sample between any two reads unless `frozen`."""
    frozen_at_start: bool = False

    def __init__(self, *_: object):
        self.violation: dict | None = None
        self.started: int = 0
        self.stopped: bool = False
        self.count: int = 0
        self.frozen: bool = False
        self.answers: bool = False
        self.resamples: int = 0
        self.thread: mock.Mock | None = None

    def sample(self, timeout: float | None = None) -> bool:
        self.resamples += 1
        if self.answers:
            self.count += 1
        return self.answers

    @property
    def samples(self) -> int:
        if not self.frozen:
            self.count += 1
        return self.count

    def start(self, pid: int) -> None:
        self.started = pid
        self.frozen = FakeWatchdog.frozen_at_start
        self.thread = mock.Mock(is_alive=mock.Mock(return_value=True))

    def stop(self) -> None:
        self.stopped = True

    def check(self) -> None:
        if self.violation:
            raise RuntimeError('Hidden-window violation, client killed')


class LaneTestCase(unittest.TestCase):
    def setUp(self) -> None:
        self.temp: Path = Path(tempfile.mkdtemp()).resolve()
        self.addCleanup(shutil.rmtree, self.temp, True)
        for name in ('bridge.jar', 'Adapt-fabric.jar', 'quiet-agent.jar'):
            (self.temp / name).write_bytes(name.encode())
        self.metal: Path = self.temp / 'Prism' / 'METAL' / 'minecraft'
        (self.metal / 'mods').mkdir(parents=True)
        (self.metal / 'config').mkdir()
        (self.metal / 'mods' / 'metal-2.0.3-alpha+mc26.4.jar').write_bytes(b'metal')
        (self.metal / 'config' / 'mcopt.properties').write_text('renderer=metal\n')
        self.replies: list[dict] = []
        self.sent: list[tuple[str, dict]] = []
        self.plans: list[dict] = []
        self.process: FakeProcess = FakeProcess(4242)
        self.killed: list[tuple[int, int]] = []
        self.pids: list[int] = []
        patches = [
            mock.patch.object(stages, 'STATE', self.temp / 'demo'),
            mock.patch.object(stages, 'LANES', self.temp / 'demo' / 'lanes'),
            mock.patch.dict(os.environ, {'ADAPT_DEMO_QUIET_AGENT': str(self.temp / 'quiet-agent.jar'),
                                         'ADAPT_DEMO_CLIENT_JAR': str(self.temp / 'Adapt-fabric.jar'),
                                         'ADAPT_DEMO_METAL_INSTANCE': str(self.metal)}),
            mock.patch.object(lanes.ui, 'ensure_watcher'),
            mock.patch.object(lanes.ui, 'audit', return_value={'ok': True, 'bridge': str(self.temp / 'bridge.jar')}),
            mock.patch.object(lanes.ui, 'audit_classpath', return_value={'unhandled': []}),
            mock.patch.object(lanes.ui, 'components', return_value=[]),
            mock.patch.object(lanes.ui.build_bridge, 'jdk', return_value=self.temp / 'jdk'),
            mock.patch.object(lanes.ui.launcher, 'plan', lambda *a: self.plan(*a)),
            mock.patch.object(lanes.ui.launcher, 'start', lambda *a: self.start(*a)),
            mock.patch.object(lanes.ui, 'Watchdog', FakeWatchdog),
            mock.patch.object(lanes.ui, 'client_pids', lambda game: list(self.pids)),
            mock.patch.object(lanes.os, 'kill', self.kill),
            mock.patch.object(lanes.time, 'sleep'),
            mock.patch.object(hidden_capture.HiddenClient, 'send', lambda _, operation, **fields: self.send(operation, **fields)),
        ]
        for patch in patches:
            patch.start()
            self.addCleanup(patch.stop)
        for name in skin_fixtures.TEXTURES:
            skin_fixtures.write(self.temp / 'demo' / 'skin', name)
        self.stage: stages.Stage = stages.Stage('t', 'adapt-demo-t-paper-26-4', 'paper', '26.4', self.temp / 'server',
                                                25599, 25600, 25601, mock.Mock())

    def plan(self, components: list, java: Path, game: Path, player: str, uuid: str, cache: Path, jvm: list[str],
             game_args: list[str]) -> lanes.ui.launcher.LaunchPlan:
        self.plans.append({'game': game, 'player': player, 'jvm': jvm, 'args': game_args})
        return lanes.ui.launcher.LaunchPlan(java, jvm, 'Main', game_args, [])

    def start(self, plan: object, game: Path, log: Path) -> FakeProcess:
        self.environment: dict[str, str] = dict(os.environ)
        log.write_text('[Render thread/INFO]: Loaded 1500 advancements\n')
        return self.process

    def kill(self, pid: int, sig: int) -> None:
        self.killed.append((pid, sig))
        self.process.returncode = -9
        self.pids = [other for other in self.pids if other != pid]

    def send(self, operation: str, **fields: object) -> dict:
        self.sent.append((operation, fields))
        if operation != 'state':
            return {}
        return self.replies.pop(0) if len(self.replies) > 1 else self.replies[0]

    def registry(self) -> dict:
        return json.loads((self.temp / 'demo' / 'stages.json').read_text())


class QuietAgentTest(LaneTestCase):
    def test_missing_variable_names_the_variable_and_the_build(self) -> None:
        with mock.patch.dict(os.environ, {'ADAPT_DEMO_QUIET_AGENT': ''}):
            with self.assertRaisesRegex(FileNotFoundError, 'ADAPT_DEMO_QUIET_AGENT.*Wormholes'):
                lanes.quiet_agent()

    def test_missing_file_is_an_error(self) -> None:
        with mock.patch.dict(os.environ, {'ADAPT_DEMO_QUIET_AGENT': str(self.temp / 'gone.jar')}):
            with self.assertRaises(FileNotFoundError):
                lanes.quiet_agent()

    def test_launch_without_agent_starts_nothing_and_leaves_no_record(self) -> None:
        with mock.patch.dict(os.environ, {'ADAPT_DEMO_QUIET_AGENT': ''}), self.assertRaises(FileNotFoundError):
            lanes.Lane.launch(self.stage, 'one', 'actor')
        self.assertEqual(self.plans, [])
        self.assertEqual(self.registry()['lanes'], {})


class LaunchTest(LaneTestCase):
    def test_modded_lane_launches_hidden_muted_and_registered(self) -> None:
        self.replies = [state()]
        lane: lanes.Lane = lanes.Lane.launch(self.stage, 'one', 'actor')
        self.assertTrue(lane.ready)
        self.assertIsInstance(lane.client, hidden_capture.HiddenClient)
        self.assertTrue(lane.client.modded)
        plan: dict = self.plans[0]
        self.assertEqual(plan['player'], 'Magic_Psycho')
        self.assertIn('-javaagent:' + str(self.temp / 'quiet-agent.jar'), plan['jvm'])
        self.assertIn('-Dadapt.ui.hidden=true', plan['jvm'])
        self.assertIn('-Dadapt.ui.mailbox=' + str(lane.folder / 'mail'), plan['jvm'])
        self.assertEqual(plan['args'], ['--width', '1920', '--height', '1080', '--quickPlayMultiplayer', '127.0.0.1:25599'])
        options: list[str] = (lane.game / 'options.txt').read_text().splitlines()
        for line in ('bobView:true', 'renderDistance:12', 'enableVsync:false', 'tutorialStep:none', 'musicToast:"never"'):
            self.assertIn(line, options)
        sounds: list[str] = [line for line in options if line.startswith('soundCategory_')]
        self.assertEqual(len(sounds), len(lanes.ui.SOUND_CATEGORIES))
        self.assertTrue(all(line.endswith(':0.0') for line in sounds))
        self.assertEqual(sorted(path.name for path in (lane.game / 'mods').iterdir()), ['Adapt.jar', 'AdaptUiBridge.jar'])
        self.assertEqual((self.environment['ALSOFT_DRIVERS'], self.environment['SDL_AUDIODRIVER']), ('null', 'dummy'))
        self.assertEqual(lane.watchdog.started, 4242)
        entry: dict = self.registry()['lanes']['one']
        self.assertEqual((entry['state'], entry['pid'], entry['stage'], entry['view']), ('ready', 4242, self.stage.name, 'modded'))
        self.assertEqual((lane.folder / 'ready').read_text(), 'hidden and muted')
        self.assertEqual(lane.build['jars'], {'mod': str(self.temp / 'Adapt-fabric.jar'), 'bridge': str(self.temp / 'bridge.jar')})
        self.assertEqual(lane.build['sha256']['mod'], hashlib.sha256(b'Adapt-fabric.jar').hexdigest())

    def test_a_lane_never_sprints_from_a_double_tapped_forward(self) -> None:
        self.replies = [state()]
        lane: lanes.Lane = lanes.Lane.launch(self.stage, 'one', 'actor')
        options: list[str] = (lane.game / 'options.txt').read_text().splitlines()
        self.assertIn('sprintWindow:0', options)
        self.assertIn('toggleSprint:false', options)

    def test_lane_is_not_ready_before_the_window_watchdog_has_sampled(self) -> None:
        self.replies = [state()]
        with mock.patch.object(FakeWatchdog, 'frozen_at_start', True), self.assertRaisesRegex(RuntimeError, 'watchdog'):
            lanes.Lane.launch(self.stage, 'one', 'actor')

    def test_rejects_bad_name_role_and_view(self) -> None:
        for arguments in (('Bad', 'actor'), ('one', 'director'), ('one', 'actor', 'shader')):
            with self.assertRaises(ValueError):
                lanes.Lane.launch(self.stage, *arguments)
        self.assertEqual(self.plans, [])

    def test_plain_declines_the_server_pack_without_the_mod(self) -> None:
        self.replies = [state(screen=PROMPT), state()]
        lane: lanes.Lane = lanes.Lane.launch(self.stage, 'bark', 'observer', 'plain')
        self.assertIn(('click', {'x': 375.0, 'y': 210.0, 'button': 'left'}), self.sent)
        self.assertEqual([path.name for path in (lane.game / 'mods').iterdir()], ['AdaptUiBridge.jar'])
        self.assertFalse(lane.client.modded)

    def test_plain_is_not_ready_before_the_prompt_is_answered(self) -> None:
        self.replies = [state(), state(), state(), state(screen=PROMPT), state()]
        lanes.Lane.launch(self.stage, 'bark', 'observer', 'plain')
        states: int = sum(1 for operation, _ in self.sent if operation == 'state')
        self.assertGreaterEqual(states, 6)

    def test_pack_accepts_and_waits_for_the_server_pack(self) -> None:
        self.replies = [state(screen=PROMPT), state(overlay='LoadingOverlay'), state(resourcePacks=['vanilla', 'server/adapt'])]
        lane: lanes.Lane = lanes.Lane.launch(self.stage, 'inlay', 'observer', 'pack')
        self.assertIn(('click', {'x': 175.0, 'y': 210.0, 'button': 'left'}), self.sent)
        self.assertTrue(lane.ready)

    def test_metal_copies_the_renderer_and_never_writes_to_prism(self) -> None:
        before: dict[str, float] = {str(path): path.stat().st_mtime for path in self.metal.rglob('*')}
        self.replies = [state()]
        lane: lanes.Lane = lanes.Lane.launch(self.stage, 'metal', 'observer', 'metal')
        self.assertEqual(sorted(path.name for path in (lane.game / 'mods').iterdir()),
                         ['Adapt.jar', 'AdaptUiBridge.jar', 'metal-2.0.3-alpha+mc26.4.jar'])
        self.assertEqual((lane.game / 'config' / 'mcopt.properties').read_text(), 'renderer=metal\n')
        lane.close()
        self.assertEqual({str(path): path.stat().st_mtime for path in self.metal.rglob('*')}, before)


class IdentityTest(LaneTestCase):
    def never_ready(self, role: str, reply: dict) -> None:
        self.replies = [reply]
        clock = iter(range(0, 10 ** 6, 50))
        with mock.patch.object(lanes.time, 'monotonic', lambda: next(clock)), self.assertRaisesRegex(TimeoutError, 'did not settle'):
            lanes.Lane.launch(self.stage, 'one', role)
        self.assertEqual(self.registry()['lanes'], {})

    def test_roles_log_in_as_the_studio_accounts_and_observers_keep_aqa_names(self) -> None:
        self.assertEqual(lanes.player_name('one', 'actor'), 'Magic_Psycho')
        self.assertEqual(lanes.player_name('two', 'opponent'), 'Psycho_Magic')
        self.assertEqual(lanes.player_name('eye', 'observer'), 'AQAEye')

    def test_launch_takes_no_actor_name(self) -> None:
        with self.assertRaises(TypeError):
            lanes.Lane.launch(self.stage, 'one', 'actor', player='Steve')

    def test_a_stage_has_one_actor_and_one_opponent(self) -> None:
        self.replies = [state()]
        lanes.Lane.launch(self.stage, 'one', 'actor')
        with self.assertRaisesRegex(FileExistsError, 'already has its actor lane'):
            lanes.Lane.launch(self.stage, 'two', 'actor')
        self.replies = [state(player=skin_fixtures.player('Psycho_Magic'))]
        lanes.Lane.launch(self.stage, 'three', 'opponent')
        with self.assertRaisesRegex(FileExistsError, 'already has its opponent lane'):
            lanes.Lane.launch(self.stage, 'four', 'opponent')

    def test_actor_without_its_skin_is_never_ready(self) -> None:
        self.never_ready('actor', state(player=skin_fixtures.player('Magic_Psycho', loaded=False)))

    def test_actor_in_another_skin_is_never_ready(self) -> None:
        self.never_ready('actor', state(player=skin_fixtures.player('Magic_Psycho', texture='0000default')))

    def test_client_without_view_bobbing_is_never_ready(self) -> None:
        self.never_ready('actor', state(player=skin_fixtures.player('Magic_Psycho', bob=False)))

    def test_opponent_lane_checks_its_own_name_and_skin(self) -> None:
        self.never_ready('opponent', state())

    def test_observer_is_ready_only_once_it_sees_the_actor_skin(self) -> None:
        self.never_ready('observer', state(player={'connected': True, 'name': 'AQAOne'}, players=[]))
        self.replies = [state(player={'connected': True, 'name': 'AQAEye', 'bobView': True})]
        self.process = FakeProcess(4243)
        self.assertTrue(lanes.Lane.launch(self.stage, 'eye', 'observer').ready)


class PictureTest(unittest.TestCase):
    def lane(self, folder: Path, view: str, gamma_reply: float) -> lanes.Lane:
        lane: lanes.Lane = lanes.Lane('one', 'actor', view, 'Magic_Psycho', mock.Mock(), folder, mock.Mock(), mock.Mock(), {})
        lane.client = mock.Mock()
        lane.client.send.return_value = {'player': {'gamma': gamma_reply}}
        return lane

    def test_a_take_off_the_hud_hides_every_adapt_widget_and_sets_gamma(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            lane: lanes.Lane = self.lane(Path(tmp), 'modded', 0.5)
            lane.picture(0.5, False)
            lane.client.send.assert_called_once_with('gamma', value=0.5)
            layout: dict = json.loads((lane.game / lanes.HUD_FILE).read_text())
        self.assertEqual(layout['active'], lanes.HUD_PROFILE)
        self.assertEqual({widget['id']: widget['visible'] for widget in layout['profiles'][0]['widgets']},
                         {name: False for name in lanes.HUD_WIDGETS})

    def test_a_take_about_the_hud_restores_the_default_layout(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            lane: lanes.Lane = self.lane(Path(tmp), 'modded', 1.0)
            lane.picture(1.0, False)
            lane.picture(1.0, True)
            self.assertFalse((lane.game / lanes.HUD_FILE).exists())

    def test_a_retake_closes_the_editor_before_resetting_the_layout_it_saves(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            lane = self.lane(Path(tmp), 'modded', 0.5)
            layout = lane.game / lanes.HUD_FILE
            def answer(operation: str, **kwargs: object) -> dict:
                if operation == 'close-screen':
                    layout.parent.mkdir(parents=True, exist_ok=True)
                    layout.write_text('previously dragged layout')
                return {'player': {'gamma': 0.5}, 'screen': {'class': 'Editor'}}
            lane.client.send.side_effect = answer
            lane.picture(0.5, True)
            lane.client.send.assert_called_with('close-screen')
            self.assertFalse(layout.exists())

    def test_a_plain_client_has_no_adapt_hud_file(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            lane: lanes.Lane = self.lane(Path(tmp), 'plain', 0.5)
            lane.picture(0.5, False)
            self.assertFalse((lane.game / lanes.HUD_FILE).exists())

    def test_a_client_that_kept_its_gamma_stops_the_take(self) -> None:
        with tempfile.TemporaryDirectory() as tmp, self.assertRaisesRegex(RuntimeError, 'kept gamma 0.5, not 1.0'):
            self.lane(Path(tmp), 'modded', 0.5).picture(1.0, False)


class HiddenGateTest(LaneTestCase):
    def assert_refused(self, reply: dict) -> None:
        self.replies = [reply]
        with self.assertRaisesRegex(RuntimeError, 'hidden and silent'):
            lanes.Lane.launch(self.stage, 'one', 'actor')
        self.assertIn((4242, signal.SIGKILL), self.killed)
        self.assertEqual(self.registry()['lanes'], {})
        self.assertFalse((self.temp / 'demo' / 'lanes' / 'one').exists())

    def test_visible_window_is_never_ready(self) -> None:
        self.assert_refused(state(window=dict(HIDDEN, visible=True)))

    def test_focused_window_is_never_ready(self) -> None:
        self.assert_refused(state(window=dict(HIDDEN, focused=True)))

    def test_grabbed_cursor_is_never_ready(self) -> None:
        self.assert_refused(state(window=dict(HIDDEN, cursorDisabled=True)))

    def test_audible_client_is_never_ready(self) -> None:
        self.assert_refused(state(audio={'loudestCategory': 0.4}))

    def test_exposure_mid_take_kills_the_lane(self) -> None:
        self.replies = [state()]
        lane: lanes.Lane = lanes.Lane.launch(self.stage, 'one', 'actor')
        self.replies = [state(window=dict(HIDDEN, focused=True))]
        with self.assertRaises(RuntimeError):
            lane.client.send('state')
        self.assertEqual(self.killed, [(4242, signal.SIGKILL)])
        with self.assertRaisesRegex(RuntimeError, 'exited'):
            lane.client.send('state')

    def test_watchdog_violation_blocks_every_command(self) -> None:
        self.replies = [state()]
        lane: lanes.Lane = lanes.Lane.launch(self.stage, 'one', 'actor')
        lane.watchdog.violation = {'visible': True}
        sent: int = len(self.sent)
        with self.assertRaisesRegex(RuntimeError, 'violation'):
            lane.client.send('look', yaw=0, pitch=0)
        self.assertEqual(len(self.sent), sent)


class WatchdogHealthTest(LaneTestCase):
    def test_a_dead_watchdog_thread_blocks_every_command(self) -> None:
        self.replies = [state()]
        lane: lanes.Lane = lanes.Lane.launch(self.stage, 'one', 'actor')
        lane.watchdog.thread.is_alive.return_value = False
        with self.assertRaisesRegex(RuntimeError, 'watchdog'):
            lane.client.send('state')

    def test_a_watchdog_that_stopped_sampling_blocks_every_command(self) -> None:
        self.replies = [state()]
        lane: lanes.Lane = lanes.Lane.launch(self.stage, 'one', 'actor')
        lane.watchdog.frozen = True
        lane.client.send('state')
        lane.watch_seen -= lanes.WATCHDOG_STALL + 1
        with mock.patch.object(lanes.os, 'getloadavg', return_value=(1.0, 1.0, 1.0)), self.assertRaisesRegex(RuntimeError, 'watchdog'):
            lane.client.send('state')
        self.assertEqual(lane.watchdog.resamples, 1)
        lane.watchdog.frozen = False
        lane.client.send('state')

    def test_a_starved_sampler_is_resampled_before_the_lane_stops(self) -> None:
        self.replies = [state(), state()]
        lane: lanes.Lane = lanes.Lane.launch(self.stage, 'one', 'actor')
        lane.watchdog.frozen = True
        lane.watchdog.answers = True
        lane.client.send('state')
        lane.watch_seen -= lanes.WATCHDOG_STALL + 1
        with mock.patch.object(lanes.os, 'getloadavg', return_value=(1.0, 1.0, 1.0)):
            lane.client.send('state')
        self.assertEqual(lane.watchdog.resamples, 1)

    def test_a_resample_that_finds_a_shown_window_still_stops_the_lane(self) -> None:
        self.replies = [state()]
        lane: lanes.Lane = lanes.Lane.launch(self.stage, 'one', 'actor')
        lane.watchdog.frozen = True
        lane.watchdog.answers = True
        lane.client.send('state')
        lane.watch_seen -= lanes.WATCHDOG_STALL + 1
        lane.watchdog.violation = {'visible': True}
        with mock.patch.object(lanes.os, 'getloadavg', return_value=(1.0, 1.0, 1.0)), self.assertRaisesRegex(RuntimeError, 'violation'):
            lane.client.send('state')

    def test_the_stall_limit_stretches_with_host_load(self) -> None:
        with mock.patch.object(lanes.os, 'getloadavg', return_value=(40.0, 0.0, 0.0)), mock.patch.object(lanes.os, 'cpu_count', return_value=10):
            self.assertEqual(lanes.stall_limit(), lanes.WATCHDOG_STALL * 4)
        with mock.patch.object(lanes.os, 'getloadavg', return_value=(2.0, 0.0, 0.0)), mock.patch.object(lanes.os, 'cpu_count', return_value=10):
            self.assertEqual(lanes.stall_limit(), lanes.WATCHDOG_STALL)


class WatchdogTest(unittest.TestCase):
    def test_os_watchdog_kills_a_visible_or_focused_client(self) -> None:
        for report in ({'visible': True, 'frontmostOwned': False}, {'visible': False, 'frontmostOwned': True}):
            with tempfile.TemporaryDirectory() as temp, \
                    mock.patch.object(lanes.ui, 'client_pids', return_value=[4243]), \
                    mock.patch.object(lanes.ui.subprocess, 'run',
                                      return_value=subprocess.CompletedProcess([], 0, json.dumps(report), '')), \
                    mock.patch.object(lanes.ui.os, 'kill') as kill:
                watchdog = lanes.ui.Watchdog(Path(temp) / 'game', Path(temp))
                watchdog.pid = 4242
                watchdog.running = True
                watchdog.loop()
                self.assertEqual(sorted(call.args for call in kill.call_args_list),
                                 [(4242, signal.SIGKILL), (4243, signal.SIGKILL)])
                with self.assertRaises(RuntimeError):
                    watchdog.check()


    def test_watchdog_lists_processes_once_per_refresh_not_every_sample(self) -> None:
        report: dict = {'visible': False, 'frontmostOwned': False}
        clock: list[float] = [100.0]
        with tempfile.TemporaryDirectory() as temp, \
                mock.patch.object(lanes.ui, 'client_pids', return_value=[4243]) as listed, \
                mock.patch.object(lanes.ui.subprocess, 'run', return_value=subprocess.CompletedProcess([], 0, json.dumps(report), '')) as watched, \
                mock.patch.object(lanes.ui.time, 'monotonic', side_effect=lambda: clock[0]):
            watchdog = lanes.ui.Watchdog(Path(temp) / 'game', Path(temp))
            watchdog.pid = 4242
            for _ in range(8):
                self.assertTrue(watchdog.sample())
                clock[0] += 0.25
            clock[0] += lanes.ui.Watchdog.PID_REFRESH
            watchdog.sample()
        self.assertEqual(listed.call_count, 2)
        self.assertEqual(watched.call_count, 9)
        self.assertEqual(watched.call_args.args[0][1:], ['4242', '4243'])


class CloseTest(LaneTestCase):
    def test_close_quits_reaps_its_own_jvm_and_forgets_the_lane(self) -> None:
        self.replies = [state()]
        lane: lanes.Lane = lanes.Lane.launch(self.stage, 'one', 'actor')
        self.pids = [4242]
        with mock.patch.object(stages.ui, 'client_pids', lambda game: list(self.pids) if game == lane.game else [9999]), \
                mock.patch.object(stages.os, 'kill', self.kill):
            self.assertEqual(lane.close(), [])
        self.assertTrue(lane.watchdog.stopped)
        self.assertNotIn(9999, [pid for pid, _ in self.killed])
        self.assertFalse(lane.folder.exists())
        self.assertEqual(self.registry()['lanes'], {})
        self.assertTrue(lane.closed)

    def test_close_writes_the_quit_command(self) -> None:
        self.replies = [state()]
        lane: lanes.Lane = lanes.Lane.launch(self.stage, 'one', 'actor')
        written: list[str] = []
        with mock.patch.object(stages, 'reap_lane', lambda name, entry: written.append(
                (lane.folder / 'mail' / 'command.json').read_text()) or []):
            lane.close()
        self.assertEqual([json.loads(text) for text in written], [{'op': 'quit'}])


if __name__ == '__main__':
    unittest.main()
