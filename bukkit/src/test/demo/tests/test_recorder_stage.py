import hashlib
import contextlib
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
import sites
import skin_fixtures
from recorder import stage as stages
from recorder import world

FOREIGN: str = 'purpur-26.4'


class FakeMultiplexor:
    """start.sh stand-in: keeps instance folders under a temp root and records every call."""

    def __init__(self, root: Path):
        self.root: Path = root
        self.instances: dict[str, Path] = {}
        self.calls: list[list[str]] = []
        self.fail: str = ''
        (root / 'start.sh').write_text('')
        foreign: Path = root / 'plugin-consumers' / FOREIGN
        foreign.mkdir(parents=True)
        (foreign / '.server-source').write_text('isolated=true\n')
        self.instances[FOREIGN] = foreign

    def __call__(self, command: list[str], **_: object) -> subprocess.CompletedProcess:
        arguments: list[str] = command[3:]
        self.calls.append(arguments)
        out: str = ''
        if arguments[:2] == self.fail.split()[:2]:
            return subprocess.CompletedProcess(command, 1, '', 'boom')
        if arguments[:2] == ['server', 'create']:
            folder: Path = self.root / 'instances' / arguments[2]
            folder.mkdir(parents=True)
            (folder / '.server-source').write_text('isolated=true\n')
            (folder / 'server.properties').write_text('server-ip=127.0.0.1\nview-distance=10\n')
            self.instances[arguments[2]] = folder
        elif arguments[:2] == ['instance', 'list']:
            out = '\n'.join(name + (' (active)' if name == FOREIGN else '') for name in self.instances)
        elif arguments[:2] == ['instance', 'path']:
            out = 'Instance path:\n' + str(self.instances[arguments[2]])
        elif arguments[:2] == ['instance', 'delete']:
            shutil.rmtree(self.instances.pop(arguments[2]))
        return subprocess.CompletedProcess(command, 0, out, '')

    def touched(self, name: str) -> list[list[str]]:
        return [call for call in self.calls if name in call]


def fake_seed(server: Path) -> None:
    config: Path = server / 'plugins' / 'Adapt' / 'adapt.toml'
    config.parent.mkdir(parents=True, exist_ok=True)
    config.write_text('autoUpdateCheck = false\n')


class StageTestCase(unittest.TestCase):
    def setUp(self) -> None:
        self.temp: Path = Path(tempfile.mkdtemp()).resolve()
        self.addCleanup(shutil.rmtree, self.temp, True)
        (self.temp / 'mux').mkdir()
        self.mux: FakeMultiplexor = FakeMultiplexor(self.temp / 'mux')
        (self.temp / 'Adapt.jar').write_bytes(b'adapt')
        (self.temp / 'Fixture.jar').write_bytes(b'fixture')
        self.commands: list[str] = []
        self.replies: dict[str, str] = {}
        ports = iter([40001, 40002, 40002, 40003])
        patches = [
            mock.patch.object(stages, 'STATE', self.temp / 'demo'),
            mock.patch.object(stages, 'LANES', self.temp / 'demo' / 'lanes'),
            mock.patch.dict(os.environ, {'ADAPT_DEMO_MULTIPLEXOR': str(self.temp / 'mux'),
                                         'ADAPT_DEMO_SERVER_JAR': str(self.temp / 'Adapt.jar'),
                                         'ADAPT_DEMO_FIXTURE_JAR': str(self.temp / 'Fixture.jar')}),
            mock.patch.object(stages.subprocess, 'run', self.mux),
            mock.patch.object(stages.ui, 'machine_lock', lambda *_: contextlib.nullcontext()),
            mock.patch.object(stages.ui, 'free_port', lambda: next(ports)),
            mock.patch.object(stages.ui, 'wait_server'),
            mock.patch.object(stages.ui, 'wait_ticking'),
            mock.patch.object(stages.offline_adapt, 'seed', fake_seed),
            mock.patch.object(stages.Console, 'command', lambda _, text: self.console(text)),
            mock.patch.object(stages.ui, 'client_pids', return_value=[]),
        ]
        for patch in patches:
            patch.start()
            self.addCleanup(patch.stop)
        for name in skin_fixtures.TEXTURES:
            skin_fixtures.write(self.temp / 'demo' / 'skin', name)
        self.template: Path = self.temp / 'template'
        (self.template / 'level' / 'world').mkdir(parents=True)
        (self.template / 'level' / 'world' / 'level.dat').write_bytes(b'level')
        manifest: dict = {'format': 1, 'mc': '26.4', 'seed': 7, 'levelName': 'world', 'folders': [], 'files': {}, 'built': '2026-12-17T00:00:00Z'}
        (self.template / 'manifest.json').write_text(json.dumps(manifest))
        self.world_json: dict = {'mc': '26.4', 'seed': 7, 'manifestSha256': world.manifest_sha256(manifest)}
        self.replies['minecraft:list'] = 'There are 0 of a max of 20 players online:'
        self.replies['adaptqa demo worlds'] = 'ADAPT_QA DEMO WORLDS ' + json.dumps({'sitesSha256': 'site-files'})
        for patch in (mock.patch.object(world, 'default_template', return_value=self.template),
                      mock.patch.object(sites, 'read_world', side_effect=lambda folder: self.world_json),
                      mock.patch.object(sites, 'sites_sha256', return_value='site-files'),
                      mock.patch.object(world, 'apfs_clone', side_effect=lambda source, target: shutil.copytree(source, target))):
            patch.start()
            self.addCleanup(patch.stop)

    def console(self, text: str) -> str:
        self.commands.append(text)
        return self.replies.get(text, '')

    def registry(self) -> dict:
        return json.loads((self.temp / 'demo' / 'stages.json').read_text())


class StageCreateTest(StageTestCase):
    def test_create_clones_the_site_template_onto_an_isolated_registered_server(self) -> None:
        stage: stages.Stage = stages.Stage.create('alpha')
        self.assertEqual(stage.name, 'adapt-demo-alpha-paper-26-4')
        self.assertEqual((stage.port, stage.rcon_port, stage.pack_port), (40001, 40002, 40003))
        properties: dict[str, str] = stages.ui.server_properties(stage.server / 'server.properties')
        self.assertEqual((properties['online-mode'], properties['enable-rcon'], properties['rcon.port']), ('false', 'true', '40002'))
        self.assertEqual((properties['level-type'], properties['level-seed'], properties['level-name']), ('minecraft:normal', '7', 'world'))
        self.assertNotIn('generator-settings', properties)
        self.assertEqual((stage.server / 'world' / 'level.dat').read_bytes(), b'level')
        self.assertEqual(stage.build['template'], {'name': 'template', 'manifestSha256': self.world_json['manifestSha256']})
        self.assertEqual(json.loads((stage.server / 'ops.json').read_text()), [])
        self.assertEqual((stage.server / 'plugins' / 'Adapt.jar').read_bytes(), b'adapt')
        self.assertEqual((stage.server / 'plugins' / 'Fixture.jar').read_bytes(), b'fixture')
        self.assertIn(['server', 'create', stage.name, '--type', 'paper', '--mc', '26.4', '--isolated'], self.mux.calls)
        entry: dict = self.registry()['stages'][stage.name]
        self.assertEqual((entry['state'], entry['port'], entry['rconPort'], entry['owner']), ('running', 40001, 40002, os.getpid()))
        self.assertEqual(stage.build['sha256']['adapt'], hashlib.sha256(b'adapt').hexdigest())
        self.assertIsNone(stage.site)

    def test_create_sets_the_filming_rules_in_both_site_worlds_and_hides_the_xp_lines(self) -> None:
        stage: stages.Stage = stages.Stage.create('alpha')
        for name in stages.SITE_WORLDS:
            self.assertIn(f'execute in {name} run gamerule natural_health_regeneration false', self.commands)
            self.assertIn(f'execute in {name} run gamerule locator_bar false', self.commands)
        config: str = (stage.server / 'plugins' / 'Adapt' / 'adapt.toml').read_text()
        top: str = config.split('[', 1)[0]
        for line in ('advancementUnlockToasts = false', 'rewardSpawnedMobKills = true', 'autoUpdateCheck = false', 'actionbarNotifyXp = false',
                     'actionbarNotifyLevel = false', 'actionbarNotifyMasterLevel = false'):
            self.assertIn(line, top)
        self.assertIn('port = 40003', config)
        # XP lands on the action that earned it, so a filmed level-up follows its cause (requirement J).
        self.assertIn('pooledPayoutEnabled = false', config.split('[xpIntegrity]', 1)[1].split('\n[', 1)[0])

    def test_a_fixture_built_from_other_site_files_is_refused_and_torn_down(self) -> None:
        self.replies['adaptqa demo worlds'] = 'ADAPT_QA DEMO WORLDS {"sitesSha256":"stale"}'
        with self.assertRaisesRegex(RuntimeError, 'rebuild the fixture jar'):
            stages.Stage.create('stale')
        self.assertNotIn('adapt-demo-stale-paper-26-4', self.mux.instances)
        self.assertEqual(self.registry()['stages'], {})

    def test_a_template_that_is_not_the_one_world_json_names_is_refused(self) -> None:
        self.world_json['manifestSha256'] = '0' * 64
        with self.assertRaisesRegex(ValueError, 'does not match world.json'):
            stages.Stage.create('other')
        self.assertEqual(self.registry()['stages'], {})

    def test_hud_switches_the_xp_lines_through_the_config_only_when_it_changes(self) -> None:
        stage: stages.Stage = stages.Stage.create('alpha')
        config: Path = stage.server / 'plugins' / 'Adapt' / 'adapt.toml'
        stage.hud(False)
        self.assertNotIn('adapt config reload', self.commands)
        stage.hud(True)
        self.assertIn('actionbarNotifyXp = true', config.read_text())
        self.assertEqual(self.commands.count('adapt config reload'), 1)
        stage.hud(True)
        self.assertEqual(self.commands.count('adapt config reload'), 1)
        stage.hud(False)
        self.assertIn('actionbarNotifyMasterLevel = false', config.read_text())
        self.assertEqual(self.commands.count('adapt config reload'), 2)

    def test_both_studio_skins_are_staged_before_the_first_boot(self) -> None:
        staged: list[list[str]] = []
        original = self.mux.__call__

        def watch(command: list[str], **values: object) -> subprocess.CompletedProcess:
            if command[3:5] == ['runtime', 'start']:
                folder: Path = self.mux.instances['adapt-demo-skins-paper-26-4'] / 'plugins' / 'AdaptGameplayFixture' / 'studio-skins'
                staged.append(sorted(path.name for path in folder.iterdir()))
            return original(command, **values)

        with mock.patch.object(stages.subprocess, 'run', watch):
            stages.Stage.create('skins')
        self.assertEqual(staged, [['Magic_Psycho.json', 'Psycho_Magic.json']])
        self.assertEqual(stages.skin_hash('Psycho_Magic'), skin_fixtures.TEXTURES['Psycho_Magic'])

    def test_a_missing_or_misnamed_skin_stops_the_stage(self) -> None:
        (self.temp / 'demo' / 'skin' / 'Psycho_Magic.json').unlink()
        with self.assertRaisesRegex(FileNotFoundError, 'No signed skin for Psycho_Magic'):
            stages.Stage.create('noskin')
        skin_fixtures.write(self.temp / 'demo' / 'skin', 'Psycho_Magic', named='Steve')
        with self.assertRaisesRegex(ValueError, "names 'Steve', not Psycho_Magic"):
            stages.Stage.create('wrongskin')
        self.assertEqual(self.mux.calls, [])

    def test_failed_start_deletes_the_instance_and_the_record(self) -> None:
        self.mux.fail = 'runtime start'
        with self.assertRaises(RuntimeError):
            stages.Stage.create('beta')
        self.assertNotIn('adapt-demo-beta-paper-26-4', self.mux.instances)
        self.assertEqual(self.registry()['stages'], {})

    def test_an_instance_with_our_name_that_is_not_an_isolated_recorder_instance_is_not_deleted(self) -> None:
        name: str = 'adapt-demo-gamma-paper-26-4'
        self.mux.instances[name] = self.temp / 'mux' / 'elsewhere'
        with self.assertRaises(FileExistsError):
            stages.Stage.create('gamma')
        self.assertEqual([call for call in self.mux.touched(name) if call[:2] not in (['instance', 'list'], ['instance', 'path'])], [])
        self.assertEqual(self.registry()['stages'], {})

    def test_a_name_collision_does_not_replace_an_existing_isolated_instance(self) -> None:
        name = 'adapt-demo-gamma-paper-26-4'
        self.mux(['start.sh', '--consumer', 'plugin', 'server', 'create', name])
        self.mux.calls.clear()
        with self.assertRaisesRegex(FileExistsError, 'left alone'):
            stages.Stage.create('gamma')
        self.assertEqual(self.mux.touched(name), [])
        self.assertIn(name, self.mux.instances)
        self.assertEqual(self.registry()['stages'], {})

    def test_a_dead_owner_is_not_a_license_to_take_over_a_stage(self) -> None:
        name = 'adapt-demo-gamma-paper-26-4'
        with stages.registry() as data:
            data['stages'][name] = {'state': 'starting', 'owner': 999}
        with mock.patch.object(stages.jobs, 'alive', return_value=False), self.assertRaisesRegex(FileExistsError, '999'):
            stages.Stage.create('gamma')
        self.assertEqual(self.registry()['stages'][name], {'state': 'starting', 'owner': 999})
        self.assertEqual(self.mux.touched(name), [])

    def test_a_stage_a_live_run_owns_is_refused_and_left_alone(self) -> None:
        name: str = 'adapt-demo-gamma-paper-26-4'
        with stages.registry() as data:
            data['stages'][name] = {'state': 'starting', 'owner': 777}
        with mock.patch.object(stages.jobs, 'alive', side_effect=lambda pid: pid == 777), self.assertRaisesRegex(FileExistsError, '777'):
            stages.Stage.create('gamma')
        self.assertEqual(self.registry()['stages'][name], {'state': 'starting', 'owner': 777})
        self.assertEqual(self.mux.touched(name), [])

    def test_rejects_a_bad_tag(self) -> None:
        with self.assertRaises(ValueError):
            stages.Stage.create('Bad Tag')
        self.assertEqual(self.mux.calls, [])

    def test_rcon_raises_on_a_failed_command(self) -> None:
        stage: stages.Stage = stages.Stage.create('delta')
        self.replies['nope'] = 'Unknown or incomplete command, see below for error'
        with self.assertRaises(RuntimeError):
            stage.rcon('nope')

    def test_default_multiplexor_is_beside_the_checkout(self) -> None:
        with mock.patch.dict(os.environ, {'ADAPT_DEMO_MULTIPLEXOR': ''}):
            self.assertEqual(stages.multiplexor(), (stages.ROOT.parent / 'ServerMultiplexor').resolve())


class StageTeardownTest(StageTestCase):
    def test_destroy_removes_only_its_own_instance(self) -> None:
        stage: stages.Stage = stages.Stage.create('alpha')
        self.assertEqual(stage.destroy(), [])
        self.assertNotIn(stage.name, self.mux.instances)
        self.assertIn(FOREIGN, self.mux.instances)
        self.assertTrue(all(call[:2] == ['instance', 'list'] for call in self.mux.calls if FOREIGN in ' '.join(call)))
        self.assertEqual(self.mux.touched(FOREIGN), [])
        self.assertEqual(self.registry()['stages'], {})
        self.assertIn('stop', self.commands)
        self.assertIn(['runtime', 'list'], self.mux.calls)
        self.assertFalse(any(call[:2] == ['runtime', 'stop'] for call in self.mux.calls))

    def test_teardown_waits_for_the_last_player_to_leave(self) -> None:
        stage = stages.Stage.create('alpha')
        self.replies['minecraft:list'] = 'There are 1 of a max of 20 players online: visitor'
        with mock.patch.object(stages.time, 'sleep', side_effect=lambda _: self.replies.update({'minecraft:list': '0/20 players online'})):
            self.assertEqual(stage.destroy(), [])
        self.assertEqual(self.commands[-3:], ['minecraft:list', 'minecraft:list', 'stop'])

    def test_teardown_keeps_a_server_with_an_unreadable_player_count(self) -> None:
        stage = stages.Stage.create('alpha')
        self.replies['minecraft:list'] = 'no response'
        self.assertTrue(stage.destroy())
        self.assertNotIn('stop', self.commands)
        self.assertIn(stage.name, self.mux.instances)

    def test_waits_for_exit_after_the_world_is_released(self) -> None:
        name = 'adapt-demo-alpha-paper-26-4'
        with mock.patch.object(stages, 'mux', side_effect=[name, name, '']) as mux, mock.patch.object(stages.time, 'sleep'):
            stages.wait_stopped(name)
        self.assertEqual(mux.call_count, 3)

    def test_does_not_delete_a_stage_still_writing_after_stop(self) -> None:
        stage = stages.Stage.create('alpha')
        with mock.patch.object(stages, 'wait_stopped', side_effect=TimeoutError('still running')):
            self.assertTrue(stage.destroy())
        self.assertIn(stage.name, self.registry()['stages'])
        self.assertNotIn(['instance', 'delete', stage.name], self.mux.calls)

    def test_unregistered_names_are_left_alone(self) -> None:
        self.assertTrue(stages.destroy_registered(FOREIGN))
        self.assertEqual(self.mux.calls, [])
        with self.assertRaises(PermissionError):
            stages.owned_instance(FOREIGN)

    def test_registered_name_pointing_outside_the_multiplexor_is_refused(self) -> None:
        name: str = 'adapt-demo-zeta-paper-26-4'
        outside: Path = self.temp / 'outside' / name
        outside.mkdir(parents=True)
        (outside / '.server-source').write_text('isolated=true\n')
        self.mux.instances[name] = outside
        with stages.registry() as data:
            data['stages'][name] = {'state': 'running'}
        errors: list[str] = stages.destroy_registered(name)
        self.assertTrue(errors)
        self.assertTrue(outside.exists())
        self.assertNotIn(['instance', 'delete', name], self.mux.calls)
        self.assertIn(name, self.registry()['stages'])

    def test_clean_removes_registered_stages_and_lanes_only(self) -> None:
        stage: stages.Stage = stages.Stage.create('alpha')
        lane_dir: Path = self.temp / 'demo' / 'lanes' / 'one'
        (lane_dir / 'game').mkdir(parents=True)
        (lane_dir / 'client.log').write_text('log')
        stray: Path = self.temp / 'demo' / 'lanes' / 'stray'
        stray.mkdir()
        with stages.registry() as data:
            data['lanes']['one'] = {'stage': stage.name, 'dir': str(lane_dir)}
        self.assertEqual(stages.clean(), [])
        self.assertFalse(lane_dir.exists())
        self.assertTrue(stray.exists())
        self.assertIn(FOREIGN, self.mux.instances)
        self.assertEqual(self.registry(), {'stages': {}, 'lanes': {}})
        self.assertTrue(list((self.temp / 'demo' / 'logs').glob('one-*.log')))

    def test_clean_leaves_a_stage_that_a_live_run_registered_after_clean_read_the_registry(self) -> None:
        stage: stages.Stage = stages.Stage.create('alpha')
        late: str = 'adapt-demo-late-paper-26-4'
        with stages.registry() as data:
            data['stages'][late] = {'state': 'creating', 'owner': 999}
        original = self.mux.__call__

        def interleave(command: list[str], **values: object) -> subprocess.CompletedProcess:
            # While clean tears down the first stage, the dead run's row is cleared and a new run registers the name.
            if command[3:5] == ['runtime', 'list']:
                with stages.registry() as data:
                    data['stages'][late] = {'state': 'starting', 'owner': 777}
            return original(command, **values)

        with mock.patch.object(stages.subprocess, 'run', interleave), \
                mock.patch.object(stages.jobs, 'alive', side_effect=lambda pid: pid == 777):
            errors: list[str] = stages.clean()
        self.assertEqual(self.registry()['stages'], {late: {'state': 'starting', 'owner': 777}})
        self.assertTrue(any(late in error and '777' in error for error in errors), errors)

    def test_two_cleans_do_not_both_take_down_one_abandoned_stage(self) -> None:
        name: str = 'adapt-demo-dead-paper-26-4'
        self.mux(['start.sh', '--consumer', 'plugin', 'server', 'create', name])
        with stages.registry() as data:
            data['stages'][name] = {'state': 'running', 'owner': 999}
        original = self.mux.__call__
        seen: list[list[str]] = []
        first: int = os.getpid()

        def second_clean(command: list[str], **values: object) -> subprocess.CompletedProcess:
            if command[3:5] == ['runtime', 'list'] and not seen:
                seen.append(command)
                # Another lane's clean runs now, as another process.
                with mock.patch.object(stages.os, 'getpid', return_value=555):
                    seen.append(stages.clean())
            return original(command, **values)

        with mock.patch.object(stages.subprocess, 'run', second_clean), \
                mock.patch.object(stages.jobs, 'alive', side_effect=lambda pid: pid in (777, first)):
            self.assertEqual(stages.clean(), [])
        self.assertTrue(all('still running' in error for error in seen[1]), seen[1])
        self.assertEqual(self.mux.calls.count(['instance', 'delete', name]), 1)
        self.assertEqual(self.registry()['stages'], {})


    def test_clean_leaves_stages_and_lanes_of_a_live_run_alone(self) -> None:
        stage: stages.Stage = stages.Stage.create('alpha')
        lane_dir: Path = self.temp / 'demo' / 'lanes' / 'one'
        (lane_dir / 'game').mkdir(parents=True)
        with stages.registry() as data:
            data['stages'][stage.name]['owner'] = 777
            data['lanes']['one'] = {'stage': stage.name, 'dir': str(lane_dir), 'owner': 777}
            data['lanes']['two'] = {'stage': 'gone', 'dir': str(self.temp / 'demo' / 'lanes' / 'two'), 'owner': 777}
        with mock.patch.object(stages.jobs, 'alive', side_effect=lambda pid: pid == 777):
            errors: list[str] = stages.clean()
        self.assertEqual(len(errors), 2)
        self.assertTrue(all('still running' in error for error in errors), errors)
        self.assertTrue(lane_dir.exists())
        self.assertIn(stage.name, self.mux.instances)
        self.assertEqual(set(self.registry()['lanes']), {'one', 'two'})


class ReapLaneTest(StageTestCase):
    def test_kills_only_processes_started_with_the_lane_game_folder(self) -> None:
        folder: Path = self.temp / 'demo' / 'lanes' / 'two'
        (folder / 'game').mkdir(parents=True)
        alive: list[list[int]] = [[501], []]
        with mock.patch.object(stages.ui, 'client_pids', side_effect=lambda game: alive[0] if alive else []) as pids, \
                mock.patch.object(stages.os, 'kill', side_effect=lambda *_: alive.pop(0)) as kill:
            self.assertEqual(stages.reap_lane('two', {'dir': str(folder)}), [])
        self.assertTrue(all(call.args == (folder / 'game',) for call in pids.call_args_list))
        kill.assert_called_once_with(501, signal.SIGTERM)
        self.assertFalse(folder.exists())

    def test_refuses_a_folder_outside_the_lane_root(self) -> None:
        prism: Path = self.temp / 'PrismLauncher' / 'instances' / 'two'
        prism.mkdir(parents=True)
        with mock.patch.object(stages.os, 'kill') as kill:
            self.assertTrue(stages.reap_lane('two', {'dir': str(prism)}))
        kill.assert_not_called()
        self.assertTrue(prism.exists())


if __name__ == '__main__':
    unittest.main()


class MultiplexorBusyTest(unittest.TestCase):
    def test_mux_busy_network_command_retries_until_it_runs(self) -> None:
        busy: subprocess.CompletedProcess = subprocess.CompletedProcess([], 1, '', '[ERROR] Bad state: Another network command is running. Retry after it finishes.')
        done: subprocess.CompletedProcess = subprocess.CompletedProcess([], 0, 'deleted\n', '')
        with tempfile.TemporaryDirectory() as state, mock.patch.object(stages, 'STATE', Path(state)), \
                mock.patch.object(stages.subprocess, 'run', side_effect=[busy, busy, done]) as run, \
                mock.patch.object(stages.time, 'sleep') as sleep:
            self.assertEqual('deleted', stages.mux('instance', 'delete', 'adapt-demo-x0-paper-26-4'))
        self.assertEqual(3, run.call_count)
        self.assertEqual(2, sleep.call_count)

    def test_mux_other_failure_raises_at_once(self) -> None:
        broken: subprocess.CompletedProcess = subprocess.CompletedProcess([], 1, '', '[ERROR] no such instance')
        with tempfile.TemporaryDirectory() as state, mock.patch.object(stages, 'STATE', Path(state)), \
                mock.patch.object(stages.subprocess, 'run', return_value=broken) as run, mock.patch.object(stages.time, 'sleep'):
            with self.assertRaises(RuntimeError):
                stages.mux('instance', 'delete', 'adapt-demo-x0-paper-26-4')
        self.assertEqual(1, run.call_count)
