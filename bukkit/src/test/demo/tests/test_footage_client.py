import json
import os
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

ROOT: Path = Path(__file__).resolve().parents[5]
sys.path.insert(0, str(ROOT / 'bukkit' / 'src' / 'test' / 'client'))
sys.path.insert(0, str(ROOT / 'bukkit' / 'src' / 'test' / 'demo'))
import footage_client

SOURCE_CONFIG: str = ('[General]\nConfigVersion=1.3\nInstanceType=OneSix\nJvmArgs=-Xss4m\nMaxMemAlloc=2048\nManagedPack=true\nManagedPackID=abc\n'
                      'ManagedPackName=Pack\nManagedPackType=modrinth\nManagedPackVersionID=v1\nManagedPackVersionName=1.0\nlastLaunchTime=5\n'
                      'lastTimePlayed=6\ntotalTimePlayed=7\nname=Source\nuuid=00000000000040008000000000000001\n\n[UI]\nmods_Page\\Columns="AAAA"\n')
SOURCE_FILES: dict[str, str] = {
    'instance.cfg': SOURCE_CONFIG,
    'mmc-pack.json': '{"formatVersion": 1}',
    'minecraft/options.txt': 'renderDistance:12\nmaxFps:260\nsoundCategory_master:1.0\n',
    'minecraft/config/saves/keep.txt': 'nested names are not skipped',
    'minecraft/mods/sodium-fabric-0.9.2.jar': 'user mod',
    'minecraft/mods/dynamic-fps-3.0.jar': 'disabled',
    'minecraft/mods/Ixeris-1.2.jar': 'disabled by case-insensitive prefix',
    'minecraft/mods/CrashAssistant-fabric-1.0.jar': 'disabled',
    'minecraft/mods/controlify-2.0.jar': 'disabled',
    'minecraft/mods/controlify-extra-readme.txt': 'only jars are touched',
    'minecraft/shaderpacks/Complementary.zip': 'user shaders',
    'minecraft/saves/world/level.dat': 'save',
    'minecraft/logs/latest.log': 'log',
    'minecraft/screenshots/shot.png': 'png',
    'minecraft/crash-reports/crash.txt': 'crash',
    'minecraft/flashback/replays/take.zip': 'replay',
    'minecraft/downloads/pack.zip': 'download',
    'minecraft/command_history.txt': 'history',
    'minecraft/debug-profile.json': '{}',
    'minecraft/realms_persistence.json': '{}',
}
COPIED: list[str] = ['instance.cfg', 'minecraft/config/saves/keep.txt', 'minecraft/mods/controlify-extra-readme.txt', 'minecraft/mods/sodium-fabric-0.9.2.jar',
                     'minecraft/options.txt', 'minecraft/shaderpacks/Complementary.zip', 'mmc-pack.json']

CONFIGURED: list[str] = ['minecraft/config/flashback/flashback.json', 'minecraft/mods/Adapt.jar', 'minecraft/mods/AdaptClientQa.jar']


def write_tree(root: Path, files: dict[str, str]) -> None:
    for relative, content in files.items():
        path: Path = root / relative
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content)


def tree(root: Path) -> list[str]:
    return sorted(path.relative_to(root).as_posix() for path in root.rglob('*') if path.is_file())


class FootageClientTest(unittest.TestCase):
    def setUp(self) -> None:
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.root: Path = Path(folder.name)
        self.instances: Path = self.root / 'instances'
        self.instances.mkdir()
        patcher = mock.patch.object(footage_client, 'INSTANCES', self.instances)
        patcher.start()
        self.addCleanup(patcher.stop)
        self.source: Path = self.instances / 'Source'
        write_tree(self.source, SOURCE_FILES)
        bridge: Path = self.root / 'bridge.jar'
        mod: Path = self.root / 'adapt-mod.jar'
        bridge.write_text('bridge')
        mod.write_text('mod')
        self.setup: footage_client.Setup = footage_client.Setup(51234, 'token', self.root / 'out', [], bridge, mod)

    def create(self, lane: int, source: Path | None = None) -> Path:
        return footage_client.create(lane, self.setup, source or self.source)


class CopySkipsTest(FootageClientTest):
    def test_run_output_of_the_game_folder_is_skipped(self) -> None:
        names: list[str] = ['saves', 'logs', 'screenshots', 'crash-reports', 'flashback', 'downloads', 'command_history.txt', 'debug-profile.json',
                            'realms_persistence.json', 'mods', 'options.txt']
        skipped: set[str] = footage_client.copy_skips(self.source, str(self.source / 'minecraft'), names)
        self.assertEqual(skipped, set(names) - {'mods', 'options.txt'})

    def test_the_same_names_elsewhere_are_kept(self) -> None:
        self.assertEqual(footage_client.copy_skips(self.source, str(self.source), ['minecraft', 'saves', 'instance.cfg']), set())
        self.assertEqual(footage_client.copy_skips(self.source, str(self.source / 'minecraft' / 'config'), ['saves', 'logs']), set())


class CreateTest(FootageClientTest):
    def test_the_copy_skips_run_output_and_disabled_mods(self) -> None:
        target: Path = self.create(2)
        self.assertEqual(target, self.instances / 'AdaptFootage-2')
        self.assertEqual(tree(target), sorted(COPIED + CONFIGURED))

    def test_the_source_instance_is_only_read(self) -> None:
        self.create(2)
        self.assertEqual(tree(self.source), sorted(SOURCE_FILES))
        self.assertEqual((self.source / 'instance.cfg').read_text(), SOURCE_CONFIG)

    def test_the_instance_config_is_retitled_and_loses_the_source_identity(self) -> None:
        config: str = (self.create(3) / 'instance.cfg').read_text()
        self.assertIn('name=Adapt Footage 3\n', config)
        for dropped in ('uuid=', 'ManagedPack', 'lastLaunchTime', 'lastTimePlayed', 'totalTimePlayed'):
            self.assertNotIn(dropped, config)
        for kept in ('ConfigVersion=1.3\n', 'InstanceType=OneSix\n', '[UI]\nmods_Page\\Columns="AAAA"\n'):
            self.assertIn(kept, config)

    def test_the_console_stays_hidden_and_memory_is_set(self) -> None:
        config: str = (self.create(1) / 'instance.cfg').read_text()
        for line in ('OverrideConsole=true', 'ShowConsole=false', 'ShowConsoleOnError=false', 'AutoCloseConsole=true', 'OverrideMemory=true',
                     'MinMemAlloc=1024', 'MaxMemAlloc=3072'):
            self.assertEqual(config.splitlines().count(line), 1, line)
        self.assertNotIn('MaxMemAlloc=2048', config)

    def test_a_leftover_copy_is_replaced(self) -> None:
        existing: Path = self.instances / 'AdaptFootage-2'
        write_tree(existing, {'instance.cfg': '[General]\nname=Edited\n', 'minecraft/mods/extra.jar': 'lane mod'})
        with mock.patch.object(footage_client.clientqa, 'client_processes', return_value=[]):
            target: Path = self.create(2)
        self.assertEqual(target, existing)
        self.assertNotIn('minecraft/mods/extra.jar', tree(target))
        self.assertIn('name=Adapt Footage 2\n', (target / 'instance.cfg').read_text())

    def test_a_leftover_copy_with_a_running_client_is_kept(self) -> None:
        existing: Path = self.instances / 'AdaptFootage-2'
        write_tree(existing, {'instance.cfg': '[General]\nname=Edited\n'})
        clock: list[float] = [0.0]
        with mock.patch.object(footage_client.clientqa, 'client_processes', return_value=[4242]), \
                mock.patch.object(footage_client.time, 'monotonic', side_effect=lambda: clock[0]), \
                mock.patch.object(footage_client.time, 'sleep', side_effect=lambda seconds: clock.__setitem__(0, clock[0] + seconds)):
            with self.assertRaisesRegex(RuntimeError, 'still running'):
                self.create(2)
        self.assertEqual((existing / 'instance.cfg').read_text(), '[General]\nname=Edited\n')

    def test_the_copy_is_configured_before_it_appears_in_the_instances_folder(self) -> None:
        target: Path = self.instances / 'AdaptFootage-2'
        seen: list[tuple[bool, str, bool, bool]] = []
        rename: object = Path.rename

        def watching(staged: Path, destination: Path) -> Path:
            config: str = (staged / 'instance.cfg').read_text()
            mods: Path = staged / 'minecraft' / 'mods'
            seen.append((destination.exists(), config, (mods / 'AdaptClientQa.jar').is_file(), (mods / footage_client.ADAPT_MOD).is_file()))
            return rename(staged, destination)

        with mock.patch.object(Path, 'rename', autospec=True, side_effect=watching):
            self.create(2)
        self.assertEqual(len(seen), 1)
        existed, config, bridge, mod = seen[0]
        self.assertFalse(existed)
        self.assertIn('JvmArgs=-Dadapt.qa.hidden=true -Dadapt.qa.port=51234 -Dadapt.qa.token=token', config)
        self.assertTrue(bridge)
        self.assertTrue(mod)
        self.assertTrue(target.is_dir())

    def test_a_missing_source_fails_without_creating_the_lane(self) -> None:
        for broken in ('instance.cfg', 'minecraft'):
            with self.subTest(missing=broken):
                source: Path = self.root / ('broken-' + broken)
                write_tree(source, {name: text for name, text in SOURCE_FILES.items() if not name.startswith(broken)})
                with self.assertRaisesRegex(RuntimeError, 'The source instance .* is missing'):
                    self.create(4, source)
                self.assertFalse((self.instances / 'AdaptFootage-4').exists())

    def test_a_stale_staging_copy_is_replaced_and_leaves_nothing_behind(self) -> None:
        write_tree(self.root / '.AdaptFootage-2.copy', {'instance.cfg': '[General]\n', 'half.jar': 'partial'})
        self.create(2)
        self.assertEqual(tree(self.instances / 'AdaptFootage-2'), sorted(COPIED + CONFIGURED))
        self.assertFalse((self.root / '.AdaptFootage-2.copy').exists())

    def test_symlinks_in_the_source_are_copied_as_links(self) -> None:
        (self.source / 'minecraft' / 'shared').symlink_to(self.root, target_is_directory=True)
        target: Path = self.create(2)
        self.assertTrue((target / 'minecraft' / 'shared').is_symlink())


class OptionsTest(FootageClientTest):
    def test_existing_keys_are_replaced_and_missing_keys_appended(self) -> None:
        options: Path = self.root / 'options.txt'
        options.write_text('renderDistance:12\nmaxFps:260\nlang:en_us\n')
        footage_client.set_options(options, {'maxFps': '60', 'autoJump': 'false'})
        self.assertEqual(options.read_text(), 'renderDistance:12\nmaxFps:60\nlang:en_us\nautoJump:false\n')

    def test_a_missing_file_is_created(self) -> None:
        options: Path = self.root / 'fresh' / 'options.txt'
        options.parent.mkdir()
        footage_client.set_options(options, {'enableVsync': 'false'})
        self.assertEqual(options.read_text(), 'enableVsync:false\n')

    def test_the_footage_options_mute_every_sound_category_and_free_the_window(self) -> None:
        for category in footage_client.SOUND_CATEGORIES:
            self.assertEqual(footage_client.OPTIONS['soundCategory_' + category], '0.0')
        self.assertEqual(footage_client.OPTIONS['pauseOnLostFocus'], 'false')
        self.assertEqual(footage_client.OPTIONS['enableVsync'], 'false')
        self.assertEqual(footage_client.OPTIONS['fullscreen'], 'false')


class RewriteConfigTest(FootageClientTest):
    def test_dropped_keys_go_and_values_are_written_inside_general(self) -> None:
        config: Path = self.root / 'instance.cfg'
        config.write_text(SOURCE_CONFIG)
        footage_client.rewrite_config(config, 'Adapt Footage 9', {'ShowConsole': 'false'})
        text: str = config.read_text()
        self.assertTrue(text.startswith('[General]\n'))
        self.assertLess(text.index('ShowConsole=false'), text.index('[UI]'))
        self.assertIn('name=Adapt Footage 9\n', text)
        self.assertNotIn('uuid=', text)
        self.assertNotIn('ManagedPackName', text)


class OwnedTest(FootageClientTest):
    def test_numbered_footage_copies_are_owned(self) -> None:
        for name in ('AdaptFootage-1', 'AdaptFootage-12'):
            self.assertTrue(footage_client.owned(self.instances / name), name)

    def test_the_source_and_look_alikes_are_not_owned(self) -> None:
        for name in ('Source', 'AdaptFootage-0', 'AdaptFootage-01', 'AdaptFootage-', 'AdaptFootage-1x', 'AdaptFootage', 'XAdaptFootage-1',
                     'AdaptDemoStudio'):
            self.assertFalse(footage_client.owned(self.instances / name), name)

    def test_a_footage_name_in_another_folder_is_not_owned(self) -> None:
        self.assertFalse(footage_client.owned(self.root / 'elsewhere' / 'AdaptFootage-1'))
        self.assertFalse(footage_client.owned(self.instances / 'nested' / 'AdaptFootage-1'))

    def test_copies_lists_only_owned_folders_in_order(self) -> None:
        for name in ('AdaptFootage-2', 'AdaptFootage-1', 'AdaptFootage-x', 'Other'):
            (self.instances / name).mkdir()
        self.assertEqual([path.name for path in footage_client.copies()], ['AdaptFootage-1', 'AdaptFootage-2'])


class DeleteTest(FootageClientTest):
    def test_a_stopped_copy_is_deleted(self) -> None:
        target: Path = self.create(1)
        with mock.patch.object(footage_client.clientqa, 'client_processes', return_value=[]):
            footage_client.delete(target)
        self.assertFalse(target.exists())
        self.assertEqual(tree(self.source), sorted(SOURCE_FILES))

    def test_the_source_instance_is_never_deleted(self) -> None:
        with mock.patch.object(footage_client.clientqa, 'client_processes', return_value=[]) as processes:
            with self.assertRaisesRegex(RuntimeError, 'Refusing to delete an instance the footage lanes do not own'):
                footage_client.delete(self.source)
        processes.assert_not_called()
        self.assertEqual(tree(self.source), sorted(SOURCE_FILES))

    def test_a_copy_outside_the_instances_folder_is_never_deleted(self) -> None:
        stray: Path = self.root / 'AdaptFootage-1'
        write_tree(stray, {'instance.cfg': '[General]\n'})
        with self.assertRaisesRegex(RuntimeError, 'Refusing to delete'):
            footage_client.delete(stray)
        self.assertTrue(stray.exists())

    def test_a_running_client_blocks_the_delete_after_the_timeout(self) -> None:
        target: Path = self.create(1)
        clock: list[float] = [0.0]
        with mock.patch.object(footage_client.clientqa, 'client_processes', return_value=[4242]), \
                mock.patch.object(footage_client.time, 'monotonic', side_effect=lambda: clock[0]), \
                mock.patch.object(footage_client.time, 'sleep', side_effect=lambda seconds: clock.__setitem__(0, clock[0] + seconds)):
            with self.assertRaisesRegex(RuntimeError, 'AdaptFootage-1 is still running; not deleting it'):
                footage_client.delete(target, timeout=2.0)
        self.assertTrue(target.exists())

    def test_the_delete_waits_for_the_client_to_exit(self) -> None:
        target: Path = self.create(1)
        with mock.patch.object(footage_client.clientqa, 'client_processes', side_effect=[[4242], [4242], []]), mock.patch.object(footage_client.time, 'sleep'):
            footage_client.delete(target)
        self.assertFalse(target.exists())


class ConfigureTest(FootageClientTest):
    def test_the_studio_files_are_written_into_the_copy(self) -> None:
        target: Path = self.create(2)
        config: str = (target / 'instance.cfg').read_text()
        game: Path = target / 'minecraft'
        self.assertIn('OverrideJavaArgs=true\n', config)
        self.assertIn('JvmArgs=-Dadapt.qa.hidden=true -Dadapt.qa.port=51234 -Dadapt.qa.token=token -Dadapt.qa.output="' + str(self.root / 'out') + '"\n', config)
        self.assertIn('MinecraftWinWidth=1920\n', config)
        self.assertEqual((game / 'mods' / 'AdaptClientQa.jar').read_text(), 'bridge')
        self.assertEqual((game / 'mods' / footage_client.ADAPT_MOD).read_text(), 'mod')
        self.assertEqual((game / 'mods' / 'sodium-fabric-0.9.2.jar').read_text(), 'user mod')
        options: list[str] = (game / 'options.txt').read_text().splitlines()
        self.assertIn('maxFps:60', options)
        self.assertIn('renderDistance:12', options)
        self.assertNotIn('maxFps:260', options)
        self.assertTrue(json.loads((game / 'config' / 'flashback' / 'flashback.json').read_text())['recording']['recordHotbar'])

    def test_the_source_instance_is_never_configured(self) -> None:
        self.create(2)
        self.assertEqual((self.source / 'instance.cfg').read_text(), SOURCE_CONFIG)
        self.assertNotIn('minecraft/mods/AdaptClientQa.jar', tree(self.source))


class LaunchCommandTest(FootageClientTest):
    def test_the_launch_is_hidden_unfocused_and_uses_the_default_account(self) -> None:
        command: list[str] = footage_client.launch_command(self.instances / 'AdaptFootage-2', '127.0.0.1:25565')
        self.assertEqual(command[:7], ['open', '-g', '-j', '-n', '-a', str(footage_client.PRISM_APP), '--args'])
        self.assertEqual(command[7:], ['--launch', 'AdaptFootage-2', '--server', '127.0.0.1:25565'])
        self.assertNotIn('--offline', command)

    def test_a_replay_launch_has_no_server(self) -> None:
        command: list[str] = footage_client.launch_command(self.instances / 'AdaptFootage-2', None)
        self.assertEqual(command[7:], ['--launch', 'AdaptFootage-2'])


class DescribeTest(FootageClientTest):
    def test_the_listing_names_mods_and_size(self) -> None:
        target: Path = self.create(1)
        description: dict[str, object] = footage_client.describe(target)
        self.assertEqual(description['instance'], 'AdaptFootage-1')
        self.assertEqual(description['mods'], ['Adapt.jar', 'AdaptClientQa.jar', 'sodium-fabric-0.9.2.jar'])
        self.assertGreater(int(description['bytes']), 0)


if __name__ == '__main__':
    unittest.main()


class KeepCopiesTest(unittest.TestCase):
    def test_a_kept_copy_is_reconfigured_in_place_not_recreated(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            instances = Path(tmp) / 'instances'
            target = instances / footage_client.lane_name(7)
            (target / 'minecraft').mkdir(parents=True)
            (target / 'marker').write_text('kept')
            with mock.patch.object(footage_client, 'INSTANCES', instances), \
                    mock.patch.object(footage_client, 'owned', return_value=True), \
                    mock.patch.object(footage_client, 'configure') as configure, \
                    mock.patch.dict(os.environ, {footage_client.KEEP_COPIES_ENV: '1'}):
                self.assertEqual(target, footage_client.create(7, mock.sentinel.setup))
            self.assertEqual('kept', (target / 'marker').read_text())
            configure.assert_called_once_with(target, mock.sentinel.setup)
