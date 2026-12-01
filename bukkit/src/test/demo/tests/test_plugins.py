import dataclasses
import json
import os
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

ROOT: Path = Path(__file__).resolve().parents[5]
sys.path.insert(0, str(ROOT / 'bukkit' / 'src' / 'test' / 'demo'))
import choreography
import studio


def entry(identifier: str, plugins: tuple[str, ...] = (), skip: str = '') -> choreography.Entry:
    return choreography.Entry(id=identifier, set='discovery-pasture', level=5, pre=[],
                              beats=[{'verb': 'wait', 'ticks': 20}], expect_sound=None,
                              expect_particle=None, expect_visual='Hovering inspection details',
                              max_ticks=100, camera=None, plugins=plugins, skip=skip)


def setUpModule() -> None:
    patcher = mock.patch.dict(os.environ, {studio.footage_client.SOURCE_ENV: 'Source'})
    patcher.start()
    unittest.addModuleCleanup(patcher.stop)


class SheetPluginsTest(unittest.TestCase):
    def test_sheet_loads_plugin_list_and_defaults_to_none(self) -> None:
        with tempfile.TemporaryDirectory() as folder:
            root: Path = Path(folder)
            sheets: Path = root / 'bukkit/src/test/demo/sheets'
            sheets.mkdir(parents=True)
            (sheets / 'discovery.json').write_text(json.dumps({
                'discovery-insight': {'plugins': ['Gloss']}, 'discovery-field-notes': {}
            }))
            loaded: choreography.Sheet = choreography.load_skill(root, 'discovery')
        self.assertEqual(loaded.entries['discovery-insight'].plugins, ('Gloss',))
        self.assertEqual(loaded.entries['discovery-field-notes'].plugins, ())

    def test_validation_accepts_gloss_and_rejects_unknown_plugins(self) -> None:
        good: choreography.Entry = entry('discovery-insight', ('Gloss',))
        self.assertEqual(choreography.validate({good.id: good}, {good.id}), [])
        bad: choreography.Entry = dataclasses.replace(good, plugins=('Gloss', 'Other'))
        self.assertIn('discovery-insight: unsupported plugin Other', choreography.validate({bad.id: bad}, {bad.id}))


class StudioPluginsTest(unittest.TestCase):
    def test_start_sets_dependencies_before_preparing_jars(self) -> None:
        with tempfile.TemporaryDirectory() as folder:
            session: studio.Studio = studio.Studio(Path(folder), True)
            def prepared() -> list[Path]:
                self.assertEqual(session.required_plugins, ('Gloss',))
                raise RuntimeError('preparation reached')
            with mock.patch.object(session, 'prepare_jars', side_effect=prepared):
                with self.assertRaisesRegex(RuntimeError, 'preparation reached'):
                    session.start('discovery', plugins=('Gloss',))

    def prepare(self, session: studio.Studio, root: Path) -> list[Path]:
        bridge: Path = root / 'bridge.jar'
        bridge.write_bytes(b'bridge')
        mod: Path = root / 'Adapt v1.jar'
        mod.write_bytes(b'mod')
        with mock.patch.object(studio, 'build_lock'), mock.patch.object(studio, 'ROOT', root), mock.patch.object(studio.clientqa, 'CHECKOUT', root), \
                mock.patch.object(studio, 'adapt_mod', return_value=mod), mock.patch.object(studio.clientqa, 'ensure_mods', return_value=[]), \
                mock.patch.object(studio, 'built_jars', return_value=[bridge]), \
                mock.patch.object(session, 'build'):
            return session.prepare_jars()

    def test_missing_gloss_fails_preparation_with_build_instruction(self) -> None:
        with tempfile.TemporaryDirectory() as folder:
            root: Path = Path(folder) / 'Adapt'
            root.mkdir()
            session: studio.Studio = studio.Studio(root / 'output', True)
            session.required_plugins = ('Gloss',)
            with self.assertRaisesRegex(RuntimeError, 'Gloss.*shadowJar'):
                self.prepare(session, root)

    def test_newest_nonempty_gloss_build_is_snapshotted(self) -> None:
        with tempfile.TemporaryDirectory() as folder:
            root: Path = Path(folder) / 'Adapt'
            root.mkdir()
            libs: Path = root.parent / 'Gloss/build/libs'
            libs.mkdir(parents=True)
            old: Path = libs / 'Gloss v3.2.4 [CraftBukkit] 26.1.2-26.3.jar'
            current: Path = libs / 'Gloss v3.2.5 [CraftBukkit] 26.1.2-26.3.jar'
            empty: Path = libs / 'Gloss v3.2.6 [CraftBukkit] 26.1.2-26.3.jar'
            api: Path = libs / 'Gloss-3.2.6-api.jar'
            old.write_bytes(b'old')
            current.write_bytes(b'current')
            empty.write_bytes(b'')
            api.write_bytes(b'api')
            os.utime(old, (10, 10))
            os.utime(current, (20, 20))
            os.utime(empty, (30, 30))
            os.utime(api, (40, 40))
            session: studio.Studio = studio.Studio(root / 'output', True)
            session.required_plugins = ('Gloss',)
            self.prepare(session, root)
            current.write_bytes(b'changed after preparation')
            self.assertEqual((session.jars / 'Gloss.jar').read_bytes(), b'current')


if __name__ == '__main__':
    unittest.main()
