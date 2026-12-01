import argparse
import base64
import io
import os
import json
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

ROOT: Path = Path(__file__).resolve().parents[5]
sys.path.insert(0, str(ROOT / 'bukkit' / 'src' / 'test' / 'demo'))
import footage
import footage_client
import footage_worker
import ledger
import studio

ACTOR: str = 'Magic_Psycho'
TEXTURE: str = '0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef'
SIGNATURE: str = 'c2lnbmF0dXJlLW9mLXRoZS1hY3Rvcg=='
CONNECTED: dict[str, object] = {'connected': True, 'player': studio.OPPONENT, 'hiddenRenderer': True, 'windowVisible': False, 'windowFocused': False,
                                'mouseGrabbed': False, 'cursorMode': 212993, 'renderWidth': 1920, 'renderHeight': 1080}
FIXTURE: Path = ROOT / 'bukkit' / 'src' / 'test' / 'gameplay' / 'fixture' / 'java' / 'art' / 'arcane' / 'adapt' / 'gameplay'
BRIDGE: Path = ROOT / 'bukkit' / 'src' / 'test' / 'client' / 'java' / 'art' / 'arcane' / 'adapt' / 'clientqa' / 'ClientBridge.java'
KIP_UP: str = 'base:adapt:agility/kip_up'
WALL_JUMP: str = 'base:adapt:agility/wall_jump'


def textures_value(texture: str = TEXTURE) -> str:
    payload: dict[str, object] = {'profileName': ACTOR, 'textures': {'SKIN': {'url': 'http://textures.minecraft.net/texture/' + texture}}}
    return base64.b64encode(json.dumps(payload).encode()).decode()


def write_skin(path: Path, texture: str = TEXTURE) -> Path:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps({'name': path.stem, 'id': '00000000-0000-0000-0000-000000000001',
                                'properties': [{'name': 'textures', 'value': textures_value(texture), 'signature': SIGNATURE}]}))
    return path


class TempCase(unittest.TestCase):
    def setUp(self) -> None:
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.root: Path = Path(folder.name)
        for patcher in (mock.patch.object(studio, 'LOCKS', self.root / 'locks'), mock.patch.object(footage_client, 'INSTANCES', self.root / 'instances'),
                        mock.patch.dict(os.environ, {footage_client.SOURCE_ENV: 'Source'})):
            patcher.start()
            self.addCleanup(patcher.stop)
        stdout = mock.patch('sys.stdout', new_callable=io.StringIO)
        self.stdout: io.StringIO = stdout.start()
        self.addCleanup(stdout.stop)


class CachedSkinTest(TempCase):
    def test_the_actor_file_is_chosen_once_the_actor_is_known(self) -> None:
        write_skin(studio.skin_cache() / 'Someone.json')
        path: Path = write_skin(studio.skin_cache() / (ACTOR + '.json'))
        self.assertEqual(studio.cached_skin(ACTOR), path)

    def test_a_missing_actor_file_is_a_clear_error(self) -> None:
        write_skin(studio.skin_cache() / 'Someone.json')
        with self.assertRaisesRegex(RuntimeError, 'No cached skin for Magic_Psycho at .*Magic_Psycho.json; run one online footage batch first'):
            studio.cached_skin(ACTOR)

    def test_without_an_actor_the_only_cached_skin_is_used(self) -> None:
        path: Path = write_skin(studio.skin_cache() / (ACTOR + '.json'))
        self.assertEqual(studio.cached_skin(''), path)

    def test_without_an_actor_an_empty_or_missing_cache_fails(self) -> None:
        with self.assertRaisesRegex(RuntimeError, 'No cached skin in'):
            studio.cached_skin('')
        studio.skin_cache().mkdir(parents=True)
        with self.assertRaisesRegex(RuntimeError, 'No cached skin in'):
            studio.cached_skin('')

    def test_without_an_actor_several_cached_skins_are_refused(self) -> None:
        write_skin(studio.skin_cache() / 'Someone.json')
        write_skin(studio.skin_cache() / (ACTOR + '.json'))
        with self.assertRaisesRegex(RuntimeError, r'Several cached skins .*\(Magic_Psycho, Someone\)'):
            studio.cached_skin('')

    def test_the_cache_lives_in_the_demo_build_folder(self) -> None:
        self.assertEqual(studio.skin_cache(), self.root / 'locks' / 'skin')
        self.assertEqual(studio.LOCKS.relative_to(self.root), Path('locks'))


class SkinHashTest(TempCase):
    def test_the_hash_is_the_last_segment_of_the_signed_skin_url(self) -> None:
        self.assertEqual(studio.skin_hash(write_skin(self.root / 'skin.json')), TEXTURE)

    def test_https_and_trailing_slashes_give_the_same_hash(self) -> None:
        self.assertEqual(studio.texture_hash('https://textures.minecraft.net/texture/' + TEXTURE + '/'), TEXTURE)

    def test_a_skin_without_textures_is_refused_without_its_contents(self) -> None:
        path: Path = self.root / 'skin.json'
        path.write_text(json.dumps({'name': ACTOR, 'properties': [{'name': 'other', 'value': SIGNATURE}]}))
        with self.assertRaisesRegex(RuntimeError, 'has no textures property') as raised:
            studio.skin_hash(path)
        self.assertNotIn(SIGNATURE, str(raised.exception))

    def test_a_damaged_skin_is_refused_without_its_contents(self) -> None:
        path: Path = self.root / 'skin.json'
        for text in ('{not json', json.dumps({'properties': [{'name': 'textures', 'value': '%%' + SIGNATURE}]}),
                     json.dumps({'properties': [{'name': 'textures', 'value': base64.b64encode(b'{"textures": {}}').decode()}]})):
            with self.subTest(text=text):
                path.write_text(text)
                with self.assertRaisesRegex(RuntimeError, 'is unreadable; export it again') as raised:
                    studio.skin_hash(path)
                self.assertNotIn(SIGNATURE, str(raised.exception))
                self.assertIsNone(raised.exception.__cause__)


class OfflineStageTest(TempCase):
    def test_the_server_goes_offline_and_loses_the_footage_marker(self) -> None:
        server: Path = self.root / 'server'
        server.mkdir()
        (server / 'server.properties').write_text('online-mode=true\nserver-port=52000\n')
        (server / studio.FOOTAGE_MARKER).write_text('footage stage\n')
        studio.go_offline(server)
        self.assertEqual((server / 'server.properties').read_text(), 'server-port=52000\nonline-mode=false\n')
        self.assertFalse((server / studio.FOOTAGE_MARKER).exists())

    def test_an_offline_stage_has_the_skin_staged_before_its_first_boot(self) -> None:
        server: Path = self.root / 'server'
        (server / 'plugins' / 'Adapt' / 'skills' / 'adapt').mkdir(parents=True)
        (server / 'plugins' / 'Adapt' / 'adapt.toml').write_text('rewardSpawnedMobKills = false\nactionbarNotifyXp = true\nactionbarNotifyLevel = true\nactionbarNotifyMasterLevel = true\n\n[xpIntegrity]\nreplaceDenyTtlMillis = 900000\nbonemealTtlMillis = 600000\n')
        (server / 'plugins' / 'Adapt' / 'skills' / 'adapt' / 'discovery.toml').write_text('enabled = true\n')
        (server / 'server.properties').write_text('server-port=52000\n')
        staged: Path = server / 'plugins' / studio.FIXTURE_DATA / studio.SKIN_STAGE
        booted: list[tuple[str, bool, bool]] = []

        def mux(*arguments: str, timeout: int = 180) -> str:
            if arguments[:2] == ('runtime', 'start'):
                booted.append(((server / 'server.properties').read_text(), staged.is_file(), (server / studio.FOOTAGE_MARKER).exists()))
            return str(server) if arguments[:2] == ('instance', 'path') else ''

        demo = studio.Studio(self.root / 'out', skip_build=True)
        demo.offline = True
        demo.skin = write_skin(studio.skin_cache() / (ACTOR + '.json'))
        with mock.patch.object(studio.clientqa, 'mux', side_effect=mux), mock.patch.object(studio.clientqa, 'free_port', return_value=52001), \
                mock.patch.object(studio.clientqa, 'configure_server'), mock.patch.object(studio.clientqa, 'wait_server'), \
                mock.patch.object(studio, 'iris_jar', return_value=self.root / 'Iris.jar'), mock.patch.object(studio, 'iris_pack'), \
                mock.patch.object(studio, 'install_pack'), mock.patch.object(studio, 'DemoRcon'), mock.patch.object(studio, 'via_jars', return_value=[]):
            real_copy = studio.shutil.copy2

            def copy(source: Path, target: Path) -> object:
                return real_copy(source, target) if Path(target) == staged else None

            with mock.patch.object(studio.shutil, 'copy2', side_effect=copy):
                demo.start_server('agility')
        self.assertEqual(booted, [('server-port=52000\nlevel-seed=78264193\nonline-mode=false\n', True, False)] * 2)
        self.assertEqual(staged.read_text(), demo.skin.read_text())


class FakeStateBridge:
    def __init__(self, replies: list[dict]) -> None:
        self.replies: list[dict] = replies
        self.requests: int = 0

    def state(self) -> dict:
        reply: dict = self.replies[min(self.requests, len(self.replies) - 1)]
        self.requests += 1
        return reply


class VerifySkinTest(TempCase):
    def setUp(self) -> None:
        super().setUp()
        self.now: list[float] = [1000.0]
        for patcher in (mock.patch.object(studio.time, 'monotonic', side_effect=lambda: self.now[0]),
                        mock.patch.object(studio.time, 'sleep', side_effect=lambda seconds: self.now.__setitem__(0, self.now[0] + seconds))):
            patcher.start()
            self.addCleanup(patcher.stop)
        self.demo: studio.Studio = studio.Studio(self.root / 'out', skip_build=True)
        self.demo.actor = ACTOR
        self.demo.connected_at = 1000.0
        self.demo.skin = write_skin(studio.skin_cache() / (ACTOR + '.json'))

    def verify(self, replies: list[dict]) -> FakeStateBridge:
        bridge: FakeStateBridge = FakeStateBridge(replies)
        self.demo.bridge = bridge
        self.demo.verify_skin()
        return bridge

    def worn(self, texture: str = TEXTURE, loaded: bool = True) -> dict:
        return {'skinLoaded': loaded, 'playerSkinUrl': 'http://textures.minecraft.net/texture/' + texture}

    def test_the_staged_skin_on_the_actor_passes(self) -> None:
        bridge: FakeStateBridge = self.verify([{'skinLoaded': True, 'playerSkinUrl': None}, self.worn()])
        self.assertEqual(bridge.requests, 2)
        self.assertEqual(self.stdout.getvalue(), '[SKIN] Magic_Psycho wears the staged skin\n')

    def test_another_texture_refuses_the_stage(self) -> None:
        with self.assertRaisesRegex(RuntimeError, 'does not wear the staged skin 30 s after joining; not recording'):
            self.verify([self.worn('0' * 64)])
        self.assertEqual(self.now[0], 1030.0)

    def test_a_default_skin_refuses_the_stage(self) -> None:
        with self.assertRaisesRegex(RuntimeError, 'not recording with another skin'):
            self.verify([{'skinLoaded': True}])

    def test_an_account_skin_that_never_loaded_refuses_the_stage(self) -> None:
        with self.assertRaisesRegex(RuntimeError, 'does not wear the staged skin'):
            self.verify([self.worn(loaded=False)])

    def test_a_skin_of_another_account_refuses_the_stage_before_asking_the_client(self) -> None:
        self.demo.actor = 'Somebody_Else'
        with self.assertRaisesRegex(RuntimeError, 'belongs to Magic_Psycho, but the footage client joined as Somebody_Else'):
            self.verify([self.worn()])
        self.assertEqual(self.demo.bridge.requests, 0)

    def test_no_skin_data_is_printed(self) -> None:
        self.verify([self.worn()])
        for secret in (TEXTURE, SIGNATURE, textures_value()):
            self.assertNotIn(secret, self.stdout.getvalue())


class ExportSkinTest(TempCase):
    def setUp(self) -> None:
        super().setUp()
        self.exported: Path = write_skin(self.root / 'server' / 'plugins' / studio.FIXTURE_DATA / 'skins' / (ACTOR + '.json'))
        self.demo: studio.Studio = studio.Studio(self.root / 'out', skip_build=True)
        self.demo.actor = ACTOR
        self.demo.rcon = mock.MagicMock()

    def test_the_online_profile_is_exported_and_cached_under_the_actor(self) -> None:
        self.demo.rcon.command.return_value = studio.SKIN_REPLY + str(self.exported)
        self.demo.export_skin()
        self.demo.rcon.command.assert_called_once_with('adaptqa demo skin-export Magic_Psycho Magic_Psycho')
        cached: Path = studio.skin_cache() / (ACTOR + '.json')
        self.assertEqual(cached.read_text(), self.exported.read_text())
        self.assertEqual(sorted(path.name for path in cached.parent.iterdir()), [ACTOR + '.json'])
        self.assertEqual(studio.cached_skin(ACTOR), cached)
        self.assertNotIn(SIGNATURE, self.stdout.getvalue())
        self.assertIn('[SKIN] cached the signed skin of Magic_Psycho at ' + str(cached), self.stdout.getvalue())

    def test_a_refused_export_warns_and_leaves_the_cache_alone(self) -> None:
        self.demo.rcon.command.side_effect = RuntimeError('adaptqa demo skin-export: Magic_Psycho has no textures property')
        self.demo.export_skin()
        self.assertFalse(studio.skin_cache().exists())
        self.assertIn('[SKIN] warning: could not cache the skin of Magic_Psycho', self.stdout.getvalue())

    def test_an_unexpected_reply_warns(self) -> None:
        self.demo.rcon.command.return_value = 'Unknown command'
        self.demo.export_skin()
        self.assertFalse((studio.skin_cache() / (ACTOR + '.json')).exists())
        self.assertIn('unexpected reply', self.stdout.getvalue())


class OpponentLaunchTest(TempCase):
    def setUp(self) -> None:
        super().setUp()
        for patcher in (mock.patch.object(studio.clientqa, 'client_processes', return_value=[]), mock.patch.object(studio.clientqa, 'free_port', return_value=51300)):
            patcher.start()
            self.addCleanup(patcher.stop)
        self.launch: mock.MagicMock = mock.patch.object(studio, 'launch_prism').start()
        self.create: mock.MagicMock = mock.patch.object(studio.footage_client, 'create').start()
        self.addCleanup(mock.patch.stopall)
        self.bridge: mock.MagicMock = mock.MagicMock()
        self.bridge.state.return_value = dict(CONNECTED)
        self.bridges: mock.MagicMock = mock.patch.object(studio, 'DemoBridge', return_value=self.bridge).start()
        self.demo: studio.Studio = studio.Studio(self.root / 'out', skip_build=True, lane=2)
        self.demo.server = self.root / 'server'
        self.demo.server.mkdir()
        (self.demo.server / 'server.properties').write_text('server-port=52000\n')
        self.demo.rcon = mock.MagicMock()
        self.demo.watchdog = mock.MagicMock()

    def test_the_opponent_copy_launches_offline_on_its_own_bridge_and_is_parked(self) -> None:
        mods: list[Path] = [Path('/mods/flashback.jar')]
        self.demo.launch_opponent(mods)
        self.create.assert_called_once_with(2, footage_client.Setup(51300, self.demo.opponent_token, self.demo.output / 'opponent', mods,
                                                                    self.demo.jars / studio.BRIDGE_JAR, self.demo.jars / studio.ADAPT_MOD), opponent=True)
        self.bridges.assert_called_once_with(51300, self.demo.opponent_token)
        self.assertNotEqual(self.demo.opponent_token, self.demo.token)
        command: list[str] = self.launch.call_args.args[0]
        self.assertEqual(command[command.index('--launch') + 1:], ['AdaptFootage-2-opponent', '--server', '127.0.0.1:52000', '--offline', 'AQAOpponent'])
        self.assertEqual(self.launch.call_args.args[1:], ('AdaptFootage-2-opponent', self.demo.opponent_token, studio.PRISM_LOG))
        self.demo.watchdog.watch.assert_called_once_with(footage_client.INSTANCES / 'AdaptFootage-2-opponent')
        self.assertIn(mock.call.command('fit-window', width=1920, height=1080), self.bridge.mock_calls)
        self.demo.rcon.command.assert_called_once_with('adaptqa demo park AQAOpponent')
        self.assertIs(self.demo.opponent_bridge, self.bridge)
        self.assertTrue(self.demo.launched_opponent)
        self.assertEqual(self.demo.ports, [51300])

    def test_an_opponent_that_joined_under_another_name_is_refused(self) -> None:
        self.bridge.state.return_value = {**CONNECTED, 'player': ACTOR}
        with self.assertRaisesRegex(RuntimeError, "joined as 'Magic_Psycho'; it must join offline as AQAOpponent"):
            self.demo.launch_opponent([])
        self.assertIsNone(self.demo.opponent_bridge)
        self.assertTrue(self.demo.launched_opponent)

    def test_a_running_opponent_copy_blocks_the_launch(self) -> None:
        with mock.patch.object(studio.clientqa, 'client_processes', return_value=[4242]):
            with self.assertRaisesRegex(RuntimeError, 'AdaptFootage-2-opponent is already running'):
                self.demo.launch_opponent([])
        self.create.assert_not_called()

    def test_a_restaged_opponent_reconnects_with_its_own_bridge(self) -> None:
        self.demo.opponent_port = 51300
        self.demo.reconnect_opponent()
        self.bridges.assert_called_once_with(51300, self.demo.opponent_token)
        self.assertEqual(self.bridge.command.call_args_list[0], mock.call('connect', address='127.0.0.1:52000'))
        self.demo.rcon.command.assert_called_once_with('adaptqa demo park AQAOpponent')
        self.assertIs(self.demo.opponent_bridge, self.bridge)


class RestageTest(TempCase):
    def demo(self, offline: bool) -> tuple[studio.Studio, mock.MagicMock]:
        demo = studio.Studio(self.root / 'out', skip_build=True)
        demo.offline = offline
        steps: mock.MagicMock = mock.MagicMock()
        steps.remove_server.return_value = []
        for name in ('remove_server', 'stage_gloss', 'start_server', 'prepare_world', 'warm_items', 'reconnect', 'verify_skin', 'reconnect_opponent', 'warm_up'):
            setattr(demo, name, getattr(steps, name))
        return demo, steps

    def test_an_opponent_restage_checks_the_skin_and_rejoins_the_opponent(self) -> None:
        demo, steps = self.demo(True)
        demo.restage('axes', opponent=True)
        names: list[str] = [call[0] for call in steps.mock_calls]
        self.assertEqual(names, ['remove_server', 'stage_gloss', 'start_server', 'prepare_world', 'warm_items', 'reconnect', 'verify_skin',
                                 'reconnect_opponent', 'warm_up'])

    def test_an_online_restage_has_no_opponent(self) -> None:
        demo, steps = self.demo(False)
        demo.restage('axes')
        names: list[str] = [call[0] for call in steps.mock_calls]
        self.assertNotIn('verify_skin', names)
        self.assertNotIn('reconnect_opponent', names)

    def test_a_lane_keeps_its_stage_kind(self) -> None:
        for offline in (True, False):
            with self.subTest(offline=offline):
                demo, steps = self.demo(offline)
                with self.assertRaisesRegex(ValueError, 'keeps it'):
                    demo.restage('axes', opponent=not offline)
                steps.remove_server.assert_not_called()


class OpponentStopTest(TempCase):
    def test_stop_quits_the_opponent_keeps_its_log_and_deletes_its_copy(self) -> None:
        demo = studio.Studio(self.root / 'out', skip_build=True)
        for instance, text in ((demo.instance, 'actor\n'), (demo.opponent_instance, 'opponent\n')):
            (instance / 'minecraft' / 'logs').mkdir(parents=True)
            (instance / 'minecraft' / 'logs' / 'latest.log').write_text(text)
        demo.launched_client = True
        demo.launched_opponent = True
        demo.opponent_port = 51300
        demo.opponent_bridge = mock.MagicMock()
        with mock.patch.object(studio.clientqa, 'client_processes', return_value=[]), \
                mock.patch.object(studio.clientqa, 'shutdown_client', side_effect=[[], ['Client required termination after quit']]) as shutdown:
            errors: list[str] = demo.stop()
        self.assertEqual(errors, ['Opponent: Client required termination after quit'])
        self.assertEqual([call.args[1] for call in shutdown.call_args_list], [demo.instance, demo.opponent_instance])
        self.assertEqual(shutdown.call_args_list[1].args[0].token, demo.opponent_token)
        self.assertEqual((demo.output / 'logs' / (demo.suffix + '-opponent.log')).read_text(), 'opponent\n')
        self.assertFalse(demo.instance.exists())
        self.assertFalse(demo.opponent_instance.exists())
        self.assertIsNone(demo.opponent_bridge)
        self.assertFalse(demo.launched_opponent)


class OpponentCopyTest(TempCase):
    def test_the_opponent_copy_is_named_after_the_lane_and_owned(self) -> None:
        self.assertEqual(footage_client.opponent_name(3), 'AdaptFootage-3-opponent')
        self.assertTrue(footage_client.owned(footage_client.INSTANCES / 'AdaptFootage-3-opponent'))
        for name in ('AdaptFootage-opponent', 'AdaptFootage-3-opponentx', 'AdaptFootage-3-Opponent', 'AdaptFootage-0-opponent'):
            self.assertFalse(footage_client.owned(footage_client.INSTANCES / name), name)

    def test_the_opponent_copy_is_a_titled_copy_of_the_source(self) -> None:
        source: Path = footage_client.INSTANCES / 'Source'
        (source / 'minecraft' / 'mods').mkdir(parents=True)
        (source / 'instance.cfg').write_text('[General]\nname=Source\n')
        bridge: Path = self.root / 'bridge.jar'
        mod: Path = self.root / 'mod.jar'
        bridge.write_text('bridge')
        mod.write_text('mod')
        with mock.patch.object(footage_client.clientqa, 'install_mods'), mock.patch.object(footage_client.clientqa, 'write_flashback_config'):
            target: Path = footage_client.create(2, footage_client.Setup(51300, 'token', self.root / 'out', [], bridge, mod), source, opponent=True)
        self.assertEqual(target, footage_client.INSTANCES / 'AdaptFootage-2-opponent')
        self.assertIn('name=Adapt Footage 2 Opponent\n', (target / 'instance.cfg').read_text())
        self.assertIn('-Dadapt.qa.port=51300', (target / 'instance.cfg').read_text())
        self.assertFalse((footage_client.INSTANCES / 'AdaptFootage-2').exists())

    def test_only_the_opponent_copy_launches_offline_and_only_as_a_qa_name(self) -> None:
        opponent: Path = footage_client.INSTANCES / 'AdaptFootage-1-opponent'
        self.assertEqual(footage_client.launch_command(opponent, '127.0.0.1:1', 'AQAOpponent')[-2:], ['--offline', 'AQAOpponent'])
        with self.assertRaisesRegex(ValueError, 'Only the opponent copy launches offline'):
            footage_client.launch_command(footage_client.INSTANCES / 'AdaptFootage-1', '127.0.0.1:1', 'AQAOpponent')
        with self.assertRaisesRegex(ValueError, 'only under an AQA name'):
            footage_client.launch_command(opponent, '127.0.0.1:1', ACTOR)
        self.assertNotIn('--offline', footage_client.launch_command(opponent, '127.0.0.1:1'))

    def test_the_watchdog_kills_a_foreground_client_of_every_watched_copy(self) -> None:
        actor: Path = footage_client.INSTANCES / 'AdaptFootage-1'
        opponent: Path = footage_client.INSTANCES / 'AdaptFootage-1-opponent'
        killed: list[list[str]] = []
        with mock.patch.object(footage_client, 'front_bundle', return_value='com.example.Editor'):
            watchdog: footage_client.Watchdog = footage_client.Watchdog(actor, poll=0.0)
        watchdog.watch(opponent)
        foreground: dict[Path, list[int]] = {actor: [], opponent: [4242]}

        def run(command: list[str], **options: object) -> object:
            killed.append(command)
            watchdog.stopped.set()
            return mock.MagicMock()

        with mock.patch.object(footage_client, 'front_bundle', return_value='com.example.Editor'), \
                mock.patch.object(footage_client, 'foreground_pids', side_effect=lambda instance: foreground[instance]), \
                mock.patch.object(footage_client.subprocess, 'run', side_effect=run):
            watchdog.loop()
        self.assertEqual(killed, [['kill', '-9', '4242']])
        self.assertEqual(watchdog.killed, [4242])
        self.assertIn('[WATCHDOG] AdaptFootage-1-opponent became a foreground app (pid 4242); killed', self.stdout.getvalue())


def ledger_with(root: Path, rows: list[dict]) -> ledger.Ledger:
    book: ledger.Ledger = ledger.Ledger(root / 'manifest.jsonl')
    book.append(rows)
    return book


def base_row(identifier: str, status: str = 'pending', reason: str | None = None) -> dict:
    return {'id': identifier, 'population': 'base', 'status': status, 'reason': reason, 'attempts': 0,
            'scenario': {'sheet': 'agility', 'entry': identifier.split(':', 1)[1]}}


class RunnableRowsTest(TempCase):
    def test_the_sheet_names_the_opponent_rows(self) -> None:
        rows: list[dict] = [base_row(KIP_UP), base_row(WALL_JUMP), {'id': 'ui:mutate', 'population': 'ui'}]
        self.assertEqual(footage.opponent_rows(rows), {KIP_UP})

    def test_an_online_stage_parks_the_opponent_rows(self) -> None:
        book: ledger.Ledger = ledger_with(self.root, [base_row(KIP_UP), base_row(WALL_JUMP)])
        runnable, plan = footage.runnable_rows(book, list(book.rows().values()))
        self.assertEqual([row['id'] for row in runnable], [WALL_JUMP])
        self.assertEqual((book.get(KIP_UP)['status'], book.get(KIP_UP)['reason']), ('pending', footage.OPPONENT_REASON))
        self.assertEqual(set(plan), {KIP_UP, WALL_JUMP})

    def test_an_opponent_stage_takes_only_the_opponent_rows(self) -> None:
        book: ledger.Ledger = ledger_with(self.root, [base_row(KIP_UP, reason=footage.OPPONENT_REASON), base_row(WALL_JUMP)])
        runnable, plan = footage.runnable_rows(book, list(book.rows().values()), opponent=True)
        self.assertEqual([row['id'] for row in runnable], [KIP_UP])
        self.assertTrue(plan[KIP_UP][0].entry.opponent)
        self.assertEqual((book.get(WALL_JUMP)['status'], book.get(WALL_JUMP)['reason']), ('pending', footage.ONLINE_REASON))


class WorkerOpponentTest(TempCase):
    def test_an_online_lane_skips_parked_opponent_rows(self) -> None:
        self.assertFalse(footage_worker.eligible(base_row(KIP_UP, reason=footage.OPPONENT_REASON), {'base'}, set()))
        self.assertTrue(footage_worker.eligible(base_row(WALL_JUMP), {'base'}, set()))

    def test_an_opponent_lane_takes_only_opponent_rows_whatever_their_reason(self) -> None:
        opponents: set[str] = {KIP_UP}
        for reason in (None, footage.OPPONENT_REASON, 'take failed'):
            self.assertTrue(footage_worker.eligible(base_row(KIP_UP, reason=reason), {'base'}, set(), opponents), reason)
        self.assertFalse(footage_worker.eligible(base_row(WALL_JUMP), {'base'}, set(), opponents))
        self.assertFalse(footage_worker.eligible(dict(base_row(KIP_UP, status='failed'), attempts=2), {'base'}, set(), opponents))

    def test_claims_split_the_rows_between_the_two_kinds_of_lane(self) -> None:
        book: ledger.Ledger = ledger_with(self.root, [base_row(KIP_UP), base_row(WALL_JUMP)])
        self.assertEqual([row['id'] for row in footage_worker.claim_group(book, 5, {'base'}, set(), opponent=True)], [KIP_UP])
        self.assertEqual(book.get(KIP_UP)['status'], 'recording')
        self.assertEqual(book.get(WALL_JUMP)['status'], 'pending')

    def test_the_switch_reaches_the_runner_and_both_stage_calls(self) -> None:
        book: ledger.Ledger = ledger_with(self.root, [base_row(KIP_UP)])
        args: argparse.Namespace = argparse.Namespace(ledger=str(book.path), populations='base', groups='', review='', lane=5, skip_build=True,
                                                      max_groups=2, opponent=True)
        groups: list[list[dict]] = [[base_row(KIP_UP)], [base_row(KIP_UP)]]
        stage: footage.Stage = footage.Stage('agility', footage.choreography.OVERWORLD, ())
        with mock.patch.object(footage_worker, 'Studio') as lane, mock.patch.object(footage_worker, 'under_budget', return_value=True), \
                mock.patch.object(footage_worker, 'wait_for_load'), \
                mock.patch.object(footage_worker, 'claim_group', side_effect=groups) as claim, \
                mock.patch.object(footage_worker.footage, 'runnable_rows', side_effect=lambda book, rows, opponent: (rows, {row['id']: [] for row in rows})) as runnable, \
                mock.patch.object(footage_worker.footage, 'stage_for', return_value=stage), mock.patch.object(footage_worker.footage, 'record_rows'), \
                mock.patch.object(footage_worker, 'ROOT', self.root):
            lane.return_value.stop.return_value = []
            self.assertEqual(footage_worker.run(args), 0)
        self.assertEqual([call.args[-1] for call in claim.call_args_list], [True, True])
        self.assertEqual([call.args[-1] for call in runnable.call_args_list], [True, True])
        lane.return_value.start.assert_called_once_with('agility', opponent=True, world=footage.choreography.OVERWORLD, plugins=())
        lane.return_value.restage.assert_not_called()


class SourceAgreementTest(unittest.TestCase):
    def test_the_fixture_exports_and_stages_under_the_studio_names(self) -> None:
        fixture: str = (FIXTURE / 'AdaptGameplayFixture.java').read_text()
        skin: str = (FIXTURE / 'demo' / 'DemoSkin.java').read_text()
        self.assertIn('case "skin-export" -> DemoSkin.export(this, ordinaryPlayer(demoArgument(args, 2)), demoArgument(args, 3));', fixture)
        self.assertIn('DemoSkin.install(this);', fixture)
        self.assertIn('STAGE_FILE = "' + studio.SKIN_STAGE + '"', skin)
        self.assertIn('"' + studio.SKIN_REPLY + '"', skin)
        self.assertIn('AsyncPlayerPreLoginEvent', skin)

    def test_the_bridge_reports_the_local_player_skin_url(self) -> None:
        self.assertIn('result.addProperty("playerSkinUrl", player.getSkin().body() instanceof ClientAsset.DownloadedTexture downloaded', BRIDGE.read_text())

    def test_the_fixture_keeps_refusing_an_online_stage_without_the_marker(self) -> None:
        platform: str = (FIXTURE / 'BukkitFixturePlatform.java').read_text()
        self.assertIn('Bukkit.getOnlineMode() && !footage', platform)
        self.assertIn('FOOTAGE_MARKER = "' + studio.FOOTAGE_MARKER + '"', platform)


if __name__ == '__main__':
    unittest.main()


class DiscoveryUpgradeStageTest(unittest.TestCase):
    def test_discovery_upgrades_play_on_a_discovery_stage(self) -> None:
        row: dict = {'id': 'upgrade:adapt:discovery/upgrade/omniscience', 'population': 'upgrade', 'adaptations': ['adapt:discovery/upgrade/omniscience']}
        shots: list[footage.Shot] = footage.shots_for(row)
        self.assertEqual(footage.stage_for(shots).skill, 'discovery')

    def test_a_flow_that_grants_discovery_plays_on_a_discovery_stage(self) -> None:
        shots: list[footage.Shot] = footage.shots_for({'id': 'ui:insight-hud', 'population': 'ui', 'adaptations': []})
        self.assertEqual(footage.stage_for(shots).skill, 'discovery')
