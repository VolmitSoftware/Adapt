import io
import json
import os
import shutil
import subprocess
import sys
import tempfile
import threading
import unittest
from pathlib import Path
from typing import Callable
from unittest import mock

ROOT = Path(__file__).resolve().parents[5]
sys.path.insert(0, str(ROOT / 'bukkit' / 'src' / 'test' / 'demo'))
import studio

ACTOR_REPLY: str = 'ADAPT_QA DEMO STUDIO_ACTOR Magic_Psycho'
CONNECTED_STATE: dict[str, object] = {'connected': True, 'player': 'Magic_Psycho', 'hiddenRenderer': True, 'windowVisible': False, 'windowFocused': False,
                                      'mouseGrabbed': False, 'cursorMode': 212993, 'renderWidth': 1920, 'renderHeight': 1080}


def write_tree(root: Path, files: dict[str, str]) -> None:
    for relative, content in files.items():
        path: Path = root / relative
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content)


class LaneNamingTest(unittest.TestCase):
    def test_every_lane_is_a_numbered_footage_copy(self) -> None:
        self.assertEqual([studio.footage_client.lane_name(lane) for lane in (1, 2, 12)], ['AdaptFootage-1', 'AdaptFootage-2', 'AdaptFootage-12'])

    def test_studio_uses_the_lane_instance(self) -> None:
        demo = studio.Studio(Path('/tmp/unused'), skip_build=True, lane=3)
        self.assertEqual(demo.instance, studio.footage_client.INSTANCES / 'AdaptFootage-3')
        self.assertEqual(demo.game, demo.instance / 'minecraft')
        self.assertEqual(demo.client_name, 'AdaptFootage-3')
        self.assertTrue(demo.server_name.startswith('adapt-footage-3-'))

    def test_studio_defaults_to_lane_one_and_deletes_its_copy_on_stop(self) -> None:
        demo = studio.Studio(Path('/tmp/unused'), skip_build=True)
        self.assertEqual(demo.instance, studio.footage_client.INSTANCES / 'AdaptFootage-1')
        self.assertFalse(demo.keep_client)

    def test_lane_locks_are_per_lane(self) -> None:
        with mock.patch.object(studio, 'LOCKS', Path('/locks')):
            self.assertEqual(studio.lane_lock(2), Path('/locks/lane-2.lock'))
            self.assertNotEqual(studio.lane_lock(1), studio.lane_lock(2))


class LaneLaunchTest(unittest.TestCase):
    def setUp(self) -> None:
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root: Path = Path(self.tmp.name)
        for patcher in (mock.patch('sys.stdout', new_callable=io.StringIO), mock.patch.object(studio, 'LOCKS', self.root / 'locks'),
                        mock.patch.object(studio.footage_client, 'INSTANCES', self.root / 'instances'),
                        mock.patch.dict(os.environ, {studio.footage_client.SOURCE_ENV: 'Source'}),
                        mock.patch.object(studio.clientqa, 'client_processes', return_value=[]),
                        mock.patch.object(studio.clientqa, 'free_port', return_value=51234)):
            patcher.start()
            self.addCleanup(patcher.stop)
        self.launch = mock.patch.object(studio, 'launch_prism').start()
        self.create = mock.patch.object(studio.footage_client, 'create').start()
        self.watchdog = mock.patch.object(studio.footage_client, 'Watchdog').start()
        self.addCleanup(mock.patch.stopall)
        self.bridge = mock.MagicMock()
        self.bridge.state.return_value = dict(CONNECTED_STATE)
        mock.patch.object(studio, 'DemoBridge', return_value=self.bridge).start()

    def studio_for(self, lane: int) -> studio.Studio:
        demo = studio.Studio(self.root / 'out', skip_build=True, lane=lane)
        demo.output.mkdir(exist_ok=True)
        demo.server = self.root / 'server'
        demo.server.mkdir(exist_ok=True)
        (demo.server / 'server.properties').write_text('server-port=52000\n')
        demo.rcon = mock.MagicMock()
        demo.rcon.command.return_value = ACTOR_REPLY
        return demo

    def test_a_new_lane_copies_the_source_prepares_it_and_launches_by_folder_name(self) -> None:
        demo: studio.Studio = self.studio_for(2)
        mods: list[Path] = [Path('/mods/flashback.jar')]
        demo.launch_client(mods)
        command: list[str] = self.launch.call_args.args[0]
        self.create.assert_called_once_with(2, studio.footage_client.Setup(51234, demo.token, demo.output, mods, demo.jars / studio.BRIDGE_JAR,
                                                                           demo.jars / studio.ADAPT_MOD))
        self.assertEqual(command[command.index('--launch') + 1:], ['AdaptFootage-2', '--server', '127.0.0.1:52000'])
        self.assertNotIn('--offline', command)
        self.assertEqual(self.launch.call_args.args[1:], ('AdaptFootage-2', demo.token, studio.PRISM_LOG))
        self.assertIn('[PRISM] copied Source to ' + str(demo.instance), sys.stdout.getvalue())
        self.assertTrue(demo.launched_client)
        self.assertEqual(demo.bridge_port, 51234)

    def test_the_actor_is_the_player_the_client_reports_and_the_fixture_confirms(self) -> None:
        demo: studio.Studio = self.studio_for(1)
        demo.launch_client([])
        self.assertEqual(demo.actor, 'Magic_Psycho')
        demo.rcon.command.assert_called_once_with('adaptqa demo studio-actor')

    def test_a_client_that_joined_under_a_qa_name_fails_the_launch(self) -> None:
        demo: studio.Studio = self.studio_for(1)
        self.bridge.state.return_value = {**CONNECTED_STATE, 'player': 'AQAClient'}
        with self.assertRaisesRegex(RuntimeError, 'must join with the account of the lane copy'):
            demo.launch_client([])
        self.assertTrue(demo.launched_client)

    def test_the_watchdog_guards_the_launch(self) -> None:
        demo: studio.Studio = self.studio_for(1)
        demo.launch_client([])
        self.watchdog.assert_called_once_with(demo.instance)
        self.watchdog.return_value.start.assert_called_once_with()
        self.assertIs(demo.watchdog, self.watchdog.return_value)

    def test_actor_window_is_fitted_to_1080p_after_the_client_connects(self) -> None:
        demo: studio.Studio = self.studio_for(1)
        demo.launch_client([])
        calls: list[mock._Call] = demo.bridge.mock_calls
        self.assertIn(mock.call.command('fit-window', width=1920, height=1080), calls)
        self.assertLess(calls.index(mock.call.state()), calls.index(mock.call.command('fit-window', width=1920, height=1080)))

    def test_client_connect_time_starts_the_skin_clock(self) -> None:
        demo: studio.Studio = self.studio_for(1)
        with mock.patch.object(studio.time, 'monotonic', return_value=4321.0):
            demo.launch_client([])
        self.assertEqual(demo.connected_at, 4321.0)


class MuxLockTest(unittest.TestCase):
    def setUp(self) -> None:
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.held: bool = False
        self.calls: list[tuple[str, bool]] = []
        self.locked: list[int] = []
        for patcher in (mock.patch.object(studio, 'LOCKS', Path(self.tmp.name) / 'locks'), mock.patch.object(studio.fcntl, 'flock', side_effect=self.flock),
                        mock.patch.object(studio.footage_client, 'INSTANCES', Path(self.tmp.name) / 'instances')):
            patcher.start()
            self.addCleanup(patcher.stop)

    def flock(self, descriptor: int, operation: int) -> None:
        self.assertNotEqual(operation & studio.fcntl.LOCK_NB, studio.fcntl.LOCK_NB)
        if operation == studio.fcntl.LOCK_EX:
            self.assertFalse(self.held)
            self.held = True
            self.locked.append(os.fstat(descriptor).st_ino)
        elif operation == studio.fcntl.LOCK_UN:
            self.held = False

    def lock_inode(self) -> int:
        return (Path(self.tmp.name) / 'locks' / 'mux.lock').stat().st_ino

    def mux(self, *arguments: str, timeout: int = 180) -> str:
        self.calls.append((' '.join(arguments[:2]), self.held))
        return str(Path(self.tmp.name) / 'server') if arguments[:2] == ('instance', 'path') else ''

    def test_single_call_holds_the_mux_lock(self) -> None:
        with mock.patch.object(studio.clientqa, 'mux', side_effect=self.mux):
            studio.mux('instance', 'list')
        self.assertEqual(self.calls, [('instance list', True)])
        self.assertEqual(self.locked, [self.lock_inode()])
        self.assertFalse(self.held)

    def test_lock_is_released_when_the_call_fails(self) -> None:
        with mock.patch.object(studio.clientqa, 'mux', side_effect=RuntimeError('Multiplexor instance list failed')):
            with self.assertRaises(RuntimeError):
                studio.mux('instance', 'list')
        self.assertFalse(self.held)

    def test_every_studio_multiplexor_call_holds_the_lock(self) -> None:
        server = Path(self.tmp.name) / 'server'
        (server / 'plugins' / 'Adapt' / 'skills' / 'adapt').mkdir(parents=True)
        (server / 'plugins' / 'Adapt' / 'adapt.toml').write_text('rewardSpawnedMobKills = false\nactionbarNotifyXp = true\nactionbarNotifyLevel = true\nactionbarNotifyMasterLevel = true\n\n[xpIntegrity]\nreplaceDenyTtlMillis = 900000\nbonemealTtlMillis = 600000\n')
        (server / 'plugins' / 'Adapt' / 'skills' / 'adapt' / 'discovery.toml').write_text('enabled = true\n')
        (server / 'server.properties').write_text('server-port=52000\n')
        demo = studio.Studio(Path(self.tmp.name) / 'out', skip_build=True, lane=2)
        demo.output.mkdir()
        with mock.patch.object(studio.clientqa, 'mux', side_effect=self.mux), mock.patch.object(studio.clientqa, 'free_port', return_value=50001), \
                mock.patch.object(studio.clientqa, 'configure_server'), mock.patch.object(studio.clientqa, 'wait_server'), \
                mock.patch.object(studio.shutil, 'copy2'), mock.patch.object(studio, 'iris_jar'), mock.patch.object(studio, 'iris_pack'), \
                mock.patch.object(studio, 'install_pack'), mock.patch.object(studio, 'DemoRcon'), mock.patch.object(studio, 'via_jars', return_value=[]), \
                mock.patch('sys.stdout', new_callable=io.StringIO):
            demo.start_server('agility')
            errors = demo.stop()
        self.assertEqual(errors, [])
        self.assertEqual([name for name, _ in self.calls], ['server create', 'instance port', 'gameplay prepare', 'instance path', 'runtime start',
                                                           'runtime status', 'runtime stop', 'runtime status', 'runtime start', 'runtime stop',
                                                           'instance delete'])
        self.assertTrue(all(held for _, held in self.calls))
        self.assertEqual(set(self.locked), {self.lock_inode()})


BUILT_JARS: dict[str, str] = {'build/client-qa/adapt-client-qa.jar': 'bridge', 'build/gameplay/plugins/Adapt.jar': 'adapt',
                               'build/gameplay/plugins/AdaptGameplayFixture.jar': 'fixture', 'adapters/fabric/build/26.2/libs/Adapt v1.jar': 'mod'}
RUN_JARS: dict[str, str] = {'Adapt.jar': 'adapt', 'AdaptGameplayFixture.jar': 'fixture', 'AdaptMod.jar': 'mod', 'adapt-client-qa.jar': 'bridge'}
BUILD_STEPS: list[str] = ['gradle', 'gradle', 'mods', 'bridge', 'copy adapt-client-qa.jar', 'copy Adapt.jar', 'copy AdaptGameplayFixture.jar', 'copy Adapt v1.jar']
SKIP_BUILD_STEPS: list[str] = BUILD_STEPS[2:]


def contents(folder: Path) -> dict[str, str]:
    return {path.name: path.read_text() for path in sorted(folder.iterdir())}


class BuildLockTest(unittest.TestCase):
    def setUp(self) -> None:
        self.tmp: tempfile.TemporaryDirectory = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root: Path = Path(self.tmp.name)
        self.guard: threading.Lock = threading.Lock()
        self.locks: dict[int, threading.Lock] = {}
        self.holders: dict[int, str] = {}
        self.requests: list[str] = []
        self.second_request: threading.Event = threading.Event()
        self.first_inside: threading.Event = threading.Event()
        self.pause_first: bool = False
        self.steps: list[tuple[str, str, list[str]]] = []
        self.real_copy: Callable[[Path, Path], object] = shutil.copy2
        self.mods: list[Path] = [self.root / 'build' / 'client-qa' / 'mods' / 'flashback.jar']
        write_tree(self.root, BUILT_JARS)
        for patcher in (mock.patch.object(studio, 'ROOT', self.root), mock.patch.object(studio, 'LOCKS', self.root / 'locks'),
                        mock.patch.object(studio.fcntl, 'flock', side_effect=self.flock),
                        mock.patch.object(studio.subprocess, 'run', side_effect=self.process),
                        mock.patch.object(studio.clientqa, 'ensure_mods', side_effect=self.ensure_mods),
                        mock.patch.object(studio.shutil, 'copy2', side_effect=self.copy)):
            patcher.start()
            self.addCleanup(patcher.stop)

    def flock(self, descriptor: int, operation: int) -> None:
        inode: int = os.fstat(descriptor).st_ino
        with self.guard:
            lock: threading.Lock = self.locks.setdefault(inode, threading.Lock())
        if operation == studio.fcntl.LOCK_EX:
            self.requests.append(threading.current_thread().name)
            if len(self.requests) == 2:
                self.second_request.set()
            lock.acquire()
            self.holders[inode] = threading.current_thread().name
        elif operation == studio.fcntl.LOCK_UN:
            del self.holders[inode]
            lock.release()

    def held(self) -> list[str]:
        name: str = threading.current_thread().name
        return sorted(path.name for path in (self.root / 'locks').iterdir() if self.holders.get(path.stat().st_ino) == name)

    def step(self, label: str) -> None:
        self.steps.append((threading.current_thread().name, label, self.held()))
        if self.pause_first and not self.first_inside.is_set():
            self.first_inside.set()
            self.second_request.wait(5)

    def process(self, command: list[str], **values: object) -> subprocess.CompletedProcess:
        self.step('gradle' if command[0] == 'lockf' else 'bridge')
        return subprocess.CompletedProcess(command, 0)

    def ensure_mods(self, root: Path) -> list[Path]:
        self.step('mods')
        return self.mods

    def copy(self, source: Path, target: Path) -> object:
        self.step('copy ' + Path(source).name)
        return self.real_copy(source, target)

    def studio_for(self, lane: int, skip_build: bool) -> studio.Studio:
        demo: studio.Studio = studio.Studio(self.root / ('out-' + str(lane)), skip_build=skip_build, lane=lane)
        demo.output.mkdir()
        return demo

    def test_every_build_step_holds_the_build_lock_and_never_the_mux_lock(self) -> None:
        demo: studio.Studio = self.studio_for(1, False)
        mods: list[Path] = demo.prepare_jars()
        self.assertEqual(mods, self.mods)
        self.assertEqual([label for _, label, _ in self.steps], BUILD_STEPS)
        self.assertEqual([held for _, _, held in self.steps], [['build.lock']] * len(BUILD_STEPS))
        self.assertEqual(self.holders, {})
        self.assertEqual(contents(demo.output / 'jars'), RUN_JARS)

    def test_skip_build_still_rebuilds_the_bridge_and_copies_the_jars(self) -> None:
        demo: studio.Studio = self.studio_for(2, True)
        demo.prepare_jars()
        self.assertEqual([label for _, label, _ in self.steps], SKIP_BUILD_STEPS)
        self.assertEqual([held for _, _, held in self.steps], [['build.lock']] * len(SKIP_BUILD_STEPS))
        self.assertEqual(contents(demo.output / 'jars'), RUN_JARS)

    def test_two_build_phases_never_overlap(self) -> None:
        self.pause_first = True
        first: studio.Studio = self.studio_for(1, False)
        second: studio.Studio = self.studio_for(2, True)
        threads: list[threading.Thread] = [threading.Thread(target=first.prepare_jars, name='lane-1'),
                                           threading.Thread(target=second.prepare_jars, name='lane-2')]
        threads[0].start()
        entered: bool = self.first_inside.wait(5)
        threads[1].start()
        for thread in threads:
            thread.join(10)
        alive: list[str] = [thread.name for thread in threads if thread.is_alive()]
        self.assertTrue(entered)
        self.assertEqual(alive, [])
        self.assertEqual(self.requests, ['lane-1', 'lane-2'])
        self.assertEqual([(name, label) for name, label, _ in self.steps],
                         [('lane-1', label) for label in BUILD_STEPS] + [('lane-2', label) for label in SKIP_BUILD_STEPS])
        self.assertTrue(all(held == ['build.lock'] for _, _, held in self.steps))
        self.assertEqual(contents(second.output / 'jars'), RUN_JARS)


class RunJarsTest(unittest.TestCase):
    def setUp(self) -> None:
        self.tmp: tempfile.TemporaryDirectory = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root: Path = Path(self.tmp.name)
        write_tree(self.root, BUILT_JARS)
        write_tree(self.root, {'iris/Iris-4.0.jar': 'iris', 'server/server.properties': 'server-port=52000\n',
                               'server/plugins/Adapt/adapt.toml': 'rewardSpawnedMobKills = false\nactionbarNotifyXp = true\nactionbarNotifyLevel = true\nactionbarNotifyMasterLevel = true\n\n[xpIntegrity]\nreplaceDenyTtlMillis = 900000\nbonemealTtlMillis = 600000\n',
                               'server/plugins/Adapt/skills/adapt/discovery.toml': 'enabled = true\n', 'via/ViaVersion.jar': 'via',
                               'via/ViaBackwards.jar': 'backwards'})
        self.bridge: mock.MagicMock = mock.MagicMock()
        self.bridge.state.return_value = dict(CONNECTED_STATE)
        self.rcon: mock.MagicMock = mock.MagicMock()
        self.rcon.command.return_value = ACTOR_REPLY
        for patcher in (mock.patch.object(studio, 'ROOT', self.root), mock.patch.object(studio, 'LOCKS', self.root / 'locks'),
                        mock.patch.object(studio.footage_client, 'INSTANCES', self.root / 'instances'),
                        mock.patch.dict(os.environ, {studio.footage_client.SOURCE_ENV: 'Source'}),
                        mock.patch.object(studio, 'VIA_FOLDER', self.root / 'via'),
                        mock.patch('sys.stdout', new_callable=io.StringIO),
                        mock.patch.object(studio.subprocess, 'run', return_value=subprocess.CompletedProcess([], 0)),
                        mock.patch.object(studio.clientqa, 'ensure_mods', return_value=[]),
                        mock.patch.object(studio.clientqa, 'mux', side_effect=self.mux),
                        mock.patch.object(studio.clientqa, 'free_port', side_effect=[52100, 52101]),
                        mock.patch.object(studio.clientqa, 'wait_server'), mock.patch.object(studio.clientqa, 'client_processes', return_value=[]),
                        mock.patch.object(studio, 'iris_jar', return_value=self.root / 'iris' / 'Iris-4.0.jar'),
                        mock.patch.object(studio, 'iris_pack'), mock.patch.object(studio, 'install_pack'), mock.patch.object(studio, 'DemoRcon', return_value=self.rcon),
                        mock.patch.object(studio, 'DemoBridge', return_value=self.bridge), mock.patch.object(studio, 'launch_prism'),
                        mock.patch.object(studio.footage_client, 'Watchdog')):
            patcher.start()
            self.addCleanup(patcher.stop)

    def mux(self, *arguments: str, timeout: int = 180) -> str:
        return str(self.root / 'server') if arguments[:2] == ('instance', 'path') else ''

    def test_server_and_client_take_the_copies_made_under_the_build_lock(self) -> None:
        demo: studio.Studio = studio.Studio(self.root / 'out', skip_build=True, lane=1)
        demo.output.mkdir()
        demo.prepare_jars()
        write_tree(self.root, {path: text + ' rebuilt by another lane' for path, text in BUILT_JARS.items()})
        demo.start_server('agility')
        def copy(lane: int, setup: studio.footage_client.Setup) -> Path:
            write_tree(demo.instance, {'instance.cfg': '[General]\nname=x\n', 'minecraft/mods/sodium.jar': 'user mod'})
            studio.footage_client.configure(demo.instance, setup)
            return demo.instance

        with mock.patch.object(studio.footage_client, 'create', side_effect=copy):
            demo.launch_client([])
        plugins: Path = self.root / 'server' / 'plugins'
        installed: dict[str, str] = {'Adapt.jar': (plugins / 'Adapt.jar').read_text(),
                                     'AdaptGameplayFixture.jar': (plugins / 'AdaptGameplayFixture.jar').read_text(),
                                     'AdaptMod.jar': (demo.game / 'mods' / 'Adapt.jar').read_text(),
                                     'adapt-client-qa.jar': (demo.game / 'mods' / 'AdaptClientQa.jar').read_text()}
        self.assertEqual(installed, RUN_JARS)
        self.assertEqual(sorted(path.name for path in plugins.glob('Via*.jar')), ['ViaBackwards.jar', 'ViaVersion.jar'])
        self.assertEqual(demo.actor, 'Magic_Psycho')
        self.assertEqual((demo.game / 'mods' / 'sodium.jar').read_text(), 'user mod')


class LaneClaimTest(unittest.TestCase):
    def test_second_claim_on_the_same_file_is_refused(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / 'locks' / 'lane-2.lock'
            with studio.claim(path, 'Lane 2'):
                with self.assertRaisesRegex(studio.LaneBusy, 'Lane 2 is in use by another demo run'):
                    studio.claim(path, 'Lane 2')
            with studio.claim(path, 'Lane 2'):
                pass

    def test_claims_on_different_lanes_do_not_conflict(self) -> None:
        with tempfile.TemporaryDirectory() as tmp, mock.patch.object(studio, 'LOCKS', Path(tmp)):
            with studio.claim(studio.lane_lock(1), 'Lane 1'), studio.claim(studio.lane_lock(2), 'Lane 2'):
                pass


class PortReservationTest(unittest.TestCase):
    def setUp(self) -> None:
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.locks = Path(self.tmp.name) / 'locks'
        self.held: bool = False
        for patcher in (mock.patch.object(studio, 'LOCKS', self.locks), mock.patch.object(studio.fcntl, 'flock', side_effect=self.flock),
                        mock.patch.object(studio.footage_client, 'INSTANCES', Path(self.tmp.name) / 'instances')):
            patcher.start()
            self.addCleanup(patcher.stop)

    def flock(self, descriptor: int, operation: int) -> None:
        self.held = operation == studio.fcntl.LOCK_EX

    def ledger(self) -> dict[str, int]:
        return json.loads((self.locks / 'ports.json').read_text())

    def test_two_lanes_never_receive_the_same_port(self) -> None:
        offered: list[int] = [50000, 50000, 50001]
        with mock.patch.object(studio.clientqa, 'free_port', side_effect=lambda: offered.pop(0)), mock.patch.object(studio.os, 'kill'):
            with mock.patch.object(studio.os, 'getpid', return_value=111):
                first = studio.reserve_port()
            with mock.patch.object(studio.os, 'getpid', return_value=222):
                second = studio.reserve_port()
        self.assertEqual((first, second), (50000, 50001))
        self.assertEqual(self.ledger(), {'50000': 111, '50001': 222})

    def test_free_port_is_probed_inside_the_lock(self) -> None:
        probes: list[bool] = []

        def probe() -> int:
            probes.append(self.held)
            return 50010

        with mock.patch.object(studio.clientqa, 'free_port', side_effect=probe):
            studio.reserve_port()
        self.assertEqual(probes, [True])
        self.assertFalse(self.held)

    def test_reservations_of_ended_runs_are_dropped(self) -> None:
        self.locks.mkdir(parents=True)
        (self.locks / 'ports.json').write_text(json.dumps({'50000': 999999}))
        with mock.patch.object(studio.clientqa, 'free_port', return_value=50000), mock.patch.object(studio.os, 'kill', side_effect=ProcessLookupError):
            port = studio.reserve_port()
        self.assertEqual(port, 50000)
        self.assertEqual(self.ledger(), {'50000': studio.os.getpid()})

    def test_unreadable_ledger_starts_empty(self) -> None:
        self.locks.mkdir(parents=True)
        (self.locks / 'ports.json').write_text('{"50000": ')
        with mock.patch.object(studio.clientqa, 'free_port', return_value=50000):
            self.assertEqual(studio.reserve_port(), 50000)

    def test_exhausted_probes_fail(self) -> None:
        self.locks.mkdir(parents=True)
        (self.locks / 'ports.json').write_text(json.dumps({'50000': 111}))
        with mock.patch.object(studio.clientqa, 'free_port', return_value=50000), mock.patch.object(studio.os, 'kill'):
            with self.assertRaisesRegex(RuntimeError, 'No free port outside the 1 reserved lane ports after 64 attempts'):
                studio.reserve_port()

    def test_release_drops_only_this_run_ports(self) -> None:
        self.locks.mkdir(parents=True)
        (self.locks / 'ports.json').write_text(json.dumps({'50000': studio.os.getpid(), '50001': 111, '50002': studio.os.getpid()}))
        studio.release_ports([50000, 50001])
        self.assertEqual(self.ledger(), {'50001': 111, '50002': studio.os.getpid()})

    def test_studio_releases_its_ports_on_stop(self) -> None:
        demo = studio.Studio(Path(self.tmp.name) / 'out', skip_build=True, lane=2)
        with mock.patch.object(studio.clientqa, 'free_port', side_effect=[50003, 50004]):
            demo.claim_port()
            demo.claim_port()
        self.assertEqual(sorted(self.ledger()), ['50003', '50004'])
        self.assertEqual(demo.stop(), [])
        self.assertEqual(self.ledger(), {})
        self.assertEqual(demo.ports, [])


PS_LISTING: str = ('  4101 /java -Djava.library.path=/prism/instances/AdaptFootage-1/natives -cp x org.prismlauncher.EntryPoint\n'
                   '  4202 /java -Djava.library.path=/prism/instances/AdaptFootage-2/natives -cp x org.prismlauncher.EntryPoint\n'
                   '  4303 /java -Djava.library.path=/prism/instances/AdaptFootage-12/natives -cp x org.prismlauncher.EntryPoint\n'
                   '  4404 /bin/zsh /prism/instances/AdaptFootage-1/notes.sh\n')


class LaneProcessTest(unittest.TestCase):
    def processes(self, folder: str) -> list[int]:
        listing = mock.MagicMock(stdout=PS_LISTING)
        with mock.patch.object(studio.clientqa.subprocess, 'run', return_value=listing):
            return studio.clientqa.client_processes(Path('/prism/instances') / folder)

    def test_each_lane_finds_only_its_own_client(self) -> None:
        self.assertEqual(self.processes('AdaptFootage-1'), [4101])
        self.assertEqual(self.processes('AdaptFootage-2'), [4202])
        self.assertEqual(self.processes('AdaptFootage-12'), [4303])
        self.assertEqual(self.processes('AdaptFootage-3'), [])


if __name__ == '__main__':
    unittest.main()
