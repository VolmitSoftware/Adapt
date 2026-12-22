import contextlib
import hashlib
import io
import json
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
sys.path.insert(0, str(Path(__file__).resolve().parent))
import sites
from recorder import world
from test_sites import site, world_json

OVERWORLD_REGION: str = 'world/dimensions/minecraft/overworld/region'
NETHER_REGION: str = 'world/dimensions/minecraft/the_nether/region'
END_REGION: str = 'world/dimensions/minecraft/the_end/region'
FOLDERS: list[dict] = [{'path': 'world', 'dimension': sites.OVERWORLD},
                       {'path': 'world/dimensions/minecraft/the_nether', 'dimension': sites.NETHER}]
# What Paper 26.4 reports from World#getWorldFolder: the dimension folders, not the level folder.
PAPER_FOLDERS: list[dict] = [{'path': 'world/dimensions/minecraft/overworld', 'dimension': sites.OVERWORLD},
                             {'path': 'world/dimensions/minecraft/the_nether', 'dimension': sites.NETHER}]


def fake_cp(arguments: list[str], **ignored: object) -> subprocess.CompletedProcess[str]:
    """subprocess.run stand-in for `cp -cR source target`: copies with shutil and reports success."""
    assert arguments[:2] == ['cp', '-cR'], arguments
    source, target = Path(arguments[2]), Path(arguments[3])
    if source.is_dir():
        shutil.copytree(source, target)
    else:
        shutil.copy2(source, target)
    return subprocess.CompletedProcess(arguments, 0, '', '')


def touch(root: Path, relative: str, data: bytes = b'x') -> Path:
    path: Path = root / relative
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data)
    return path


class TempTest(unittest.TestCase):
    def setUp(self) -> None:
        self.temp: tempfile.TemporaryDirectory = tempfile.TemporaryDirectory()
        self.root: Path = Path(self.temp.name)

    def tearDown(self) -> None:
        self.temp.cleanup()


class KeptChunksTest(TempTest):
    def catalog(self, anchor: list[int], keep: list[dict] | None = None) -> sites.Catalog:
        folder: Path = self.root / 'sites'
        folder.mkdir()
        body: dict = site('meadow', sites.OVERWORLD, anchor, [], [])
        nether: dict = site('wastes', sites.NETHER, [0, 40, 0], [], [])
        (folder / 'world.json').write_text(json.dumps(dict(world_json(['meadow', 'wastes']), keep=keep or [])))
        (folder / 'meadow.json').write_text(json.dumps(body))
        (folder / 'wastes.json').write_text(json.dumps(nether))
        return sites.read(folder)[0]

    def test_kept_chunks_cover_sweep_plus_fourteen(self) -> None:
        # Box x -16..16, z -24..12, margin 12, sweep grows 32: x -60..60, z -68..56 around (0, 0).
        rects: dict[str, list[world.Rect]] = world.kept_chunks(self.catalog([0, 70, 0]), ['meadow'])
        self.assertEqual(rects, {sites.OVERWORLD: [(-4 - 14, -5 - 14, 3 + 14, 3 + 14)]})

    def test_kept_regions_from_rects(self) -> None:
        regions: dict[str, set[tuple[int, int]]] = world.kept_regions({sites.OVERWORLD: [(-18, -19, 17, 17)]})
        self.assertEqual(regions[sites.OVERWORLD], {(-1, -1), (-1, 0), (0, -1), (0, 0)})

    def test_kept_chunks_include_keep_entries(self) -> None:
        keep: list[dict] = [{'world': sites.OVERWORLD, 'at': [1000, 0, 1000], 'radiusChunks': 2, 'why': 'city'}]
        rects: dict[str, list[world.Rect]] = world.kept_chunks(self.catalog([0, 70, 0], keep), [])
        self.assertEqual(rects, {sites.OVERWORLD: [(60, 60, 64, 64)]})

    def test_kept_chunks_only_for_built_sites(self) -> None:
        self.assertEqual(world.kept_chunks(self.catalog([0, 70, 0]), ['wastes']).keys(), {sites.NETHER})


class TrimTest(TempTest):
    def test_region_dimension_vanilla_layout(self) -> None:
        self.assertEqual(world.region_dimension(Path(OVERWORLD_REGION, 'r.0.0.mca'), FOLDERS), sites.OVERWORLD)
        self.assertEqual(world.region_dimension(Path(NETHER_REGION, 'r.0.0.mca'), FOLDERS), sites.NETHER)
        self.assertEqual(world.region_dimension(Path(END_REGION, 'r.0.0.mca'), FOLDERS), 'minecraft:the_end')

    def test_region_dimension_legacy_layout(self) -> None:
        folders: list[dict] = [{'path': 'world', 'dimension': sites.OVERWORLD}, {'path': 'world_nether', 'dimension': sites.NETHER}]
        self.assertEqual(world.region_dimension(Path('world/region/r.1.1.mca'), folders), sites.OVERWORLD)
        self.assertEqual(world.region_dimension(Path('world_nether/DIM-1/region/r.1.1.mca'), folders), sites.NETHER)
        self.assertIsNone(world.region_dimension(Path('other/region/r.1.1.mca'), folders))

    def test_trim_keeps_only_kept_regions(self) -> None:
        kept: list[Path] = [touch(self.root, f'{OVERWORLD_REGION}/r.0.0.mca'),
                            touch(self.root, 'world/dimensions/minecraft/overworld/entities/r.0.0.mca'),
                            touch(self.root, 'world/dimensions/minecraft/overworld/poi/r.0.0.mca'),
                            touch(self.root, f'{NETHER_REGION}/r.-1.0.mca'),
                            touch(self.root, 'world/dimensions/minecraft/overworld/data/r.9.9.mca')]
        dropped: list[Path] = [touch(self.root, f'{OVERWORLD_REGION}/r.5.5.mca'),
                               touch(self.root, f'{NETHER_REGION}/r.0.0.mca'),
                               touch(self.root, f'{END_REGION}/r.0.0.mca')]
        removed: list[Path] = world.trim(self.root, FOLDERS, {sites.OVERWORLD: {(0, 0)}, sites.NETHER: {(-1, 0)}})
        self.assertEqual(sorted(removed), sorted(path.relative_to(self.root) for path in dropped))
        self.assertTrue(all(path.exists() for path in kept))
        self.assertFalse(any(path.exists() for path in dropped))
        self.assertEqual(world.present_regions(self.root, FOLDERS), {sites.NETHER: [[-1, 0]], sites.OVERWORLD: [[0, 0]]})

    def test_top_folders_drop_nested(self) -> None:
        self.assertEqual(world.top_folders(FOLDERS), ['world'])
        legacy: list[dict] = [{'path': 'world_nether', 'dimension': sites.NETHER}, {'path': 'world', 'dimension': sites.OVERWORLD}]
        self.assertEqual(world.top_folders(legacy), ['world', 'world_nether'])

    def test_top_folders_add_level_folder_for_paper_dimension_folders(self) -> None:
        self.assertEqual(world.top_folders(PAPER_FOLDERS), ['world/dimensions/minecraft/overworld', 'world/dimensions/minecraft/the_nether'])
        self.assertEqual(world.top_folders(PAPER_FOLDERS, 'world'), ['world'])

    def test_region_dimension_paper_dimension_folders(self) -> None:
        self.assertEqual(world.region_dimension(Path(OVERWORLD_REGION, 'r.0.0.mca'), PAPER_FOLDERS), sites.OVERWORLD)
        self.assertEqual(world.region_dimension(Path(NETHER_REGION, 'r.0.0.mca'), PAPER_FOLDERS), sites.NETHER)
        self.assertIsNone(world.region_dimension(Path(END_REGION, 'r.0.0.mca'), PAPER_FOLDERS))


class CopyTest(TempTest):
    def test_apfs_clone_runs_cp_clone(self) -> None:
        touch(self.root, 'a/b.txt')
        with mock.patch.object(world.subprocess, 'run', side_effect=fake_cp) as run:
            world.apfs_clone(self.root / 'a', self.root / 'out' / 'a')
        self.assertEqual(run.call_args.args[0], ['cp', '-cR', str(self.root / 'a'), str(self.root / 'out' / 'a')])
        self.assertTrue((self.root / 'out' / 'a' / 'b.txt').is_file())

    def test_apfs_clone_failure_raises_without_fallback(self) -> None:
        touch(self.root, 'a/b.txt')
        failed: subprocess.CompletedProcess[str] = subprocess.CompletedProcess([], 1, '', 'cp: clonefile failed')
        with mock.patch.object(world.subprocess, 'run', return_value=failed):
            with self.assertRaisesRegex(RuntimeError, 'APFS volume'):
                world.apfs_clone(self.root / 'a', self.root / 'out' / 'a')
        self.assertFalse((self.root / 'out' / 'a').exists())

    def test_copy_level_skips_lock_and_player_data(self) -> None:
        server: Path = self.root / 'server'
        touch(server, 'world/level.dat')
        touch(server, 'world/session.lock')
        touch(server, 'world/players/data/x.dat')
        touch(server, 'world/playerdata/x.dat')
        touch(server, f'{OVERWORLD_REGION}/r.0.0.mca')
        touch(server, f'{NETHER_REGION}/r.0.0.mca')
        with mock.patch.object(world.subprocess, 'run', side_effect=fake_cp) as run:
            world.copy_level(server, FOLDERS, 'world', self.root / 'level')
        self.assertEqual(run.call_count, 1)
        self.assertEqual(sorted(world.file_digests(self.root / 'level')),
                         ['world/dimensions/minecraft/overworld/region/r.0.0.mca',
                          'world/dimensions/minecraft/the_nether/region/r.0.0.mca', 'world/level.dat'])

    def test_copy_level_requires_listed_folders(self) -> None:
        with self.assertRaisesRegex(FileNotFoundError, 'world'):
            world.copy_level(self.root, FOLDERS, 'world', self.root / 'level')


class TemplateTest(TempTest):
    def template(self) -> Path:
        template: Path = self.root / 'template'
        touch(template, 'level/world/level.dat', b'level')
        touch(template, f'level/{OVERWORLD_REGION}/r.0.0.mca', b'region')
        manifest: dict = {'format': 1, 'mc': '26.4', 'seed': 7, 'levelName': 'world', 'folders': FOLDERS,
                          'files': world.file_digests(template / 'level'), 'built': '2026-12-16T00:00:00Z'}
        (template / 'manifest.json').write_text(json.dumps(manifest))
        return template

    def test_manifest_sha256_matches_contract_formula(self) -> None:
        manifest: dict = {'b': 1, 'a': {'z': [1, 2], 'y': 'é'}}
        expected: str = hashlib.sha256('{"a":{"y":"\\u00e9","z":[1,2]},"b":1}'.encode('utf-8')).hexdigest()
        self.assertEqual(world.manifest_sha256(manifest), expected)

    def test_verify_clean_template(self) -> None:
        self.assertEqual(world.verify(self.template()), [])

    def test_verify_reports_changed_missing_and_extra(self) -> None:
        template: Path = self.template()
        (template / 'level/world/level.dat').write_bytes(b'tampered')
        (template / f'level/{OVERWORLD_REGION}/r.0.0.mca').unlink()
        touch(template, 'level/world/extra.dat')
        problems: list[str] = world.verify(template)
        self.assertEqual(len(problems), 3, problems)
        self.assertTrue(problems[0].startswith('missing world/dimensions'))
        self.assertEqual(problems[1], 'extra world/extra.dat')
        self.assertTrue(problems[2].startswith('changed world/level.dat'))

    def test_verify_requires_manifest(self) -> None:
        with self.assertRaisesRegex(FileNotFoundError, 'run world build'):
            world.verify(self.root)

    def test_clone_replaces_server_level_and_copies_manifest(self) -> None:
        template: Path = self.template()
        server: Path = self.root / 'server'
        touch(server, 'world/stale.dat')
        touch(server, 'world/dimensions/minecraft/the_nether/stale.dat')
        with mock.patch.object(world.subprocess, 'run', side_effect=fake_cp) as run:
            manifest: dict = world.clone(template, server)
        self.assertEqual([call.args[0][:2] for call in run.call_args_list], [['cp', '-cR']])
        self.assertFalse((server / 'world/stale.dat').exists())
        self.assertEqual((server / 'world/level.dat').read_bytes(), b'level')
        self.assertEqual(json.loads((server / world.TEMPLATE_COPY).read_text()), manifest)

    def test_clone_refuses_other_manifest(self) -> None:
        with self.assertRaisesRegex(ValueError, 'does not match world.json'):
            world.clone(self.template(), self.root / 'server', expected_sha256='0' * 64)

    def test_level_source_kinds(self) -> None:
        template: Path = self.template()
        self.assertEqual(world.level_source(template)[0], 'template')
        self.assertEqual(world.level_source(template / 'level' / 'world'), ('level', None, template / 'level' / 'world'))
        self.assertEqual(world.level_source(template / 'level'), ('level', None, template / 'level' / 'world'))
        with self.assertRaises(FileNotFoundError):
            world.level_source(self.root / 'nothing')


class YamlTest(TempTest):
    def test_set_yaml_key_edits_adds_and_creates(self) -> None:
        path: Path = self.root / 'bukkit.yml'
        path.write_text('settings:\n  allow-end: true\n  warn-on-overload: true\nspawn-limits:\n  monsters: 70\n')
        world.set_yaml_key(path, 'settings', 'allow-end', 'false')
        self.assertEqual(path.read_text(), 'settings:\n  allow-end: false\n  warn-on-overload: true\nspawn-limits:\n  monsters: 70\n')
        world.set_yaml_key(path, 'spawn-limits', 'animals', '10')
        self.assertIn('spawn-limits:\n  animals: 10\n  monsters: 70\n', path.read_text())
        fresh: Path = self.root / 'config' / 'paper-global.yml'
        world.set_yaml_key(fresh, 'misc', 'enable-nether', 'true')
        self.assertEqual(fresh.read_text(), 'misc:\n  enable-nether: true\n')


class FakeStage:
    """The parts of stages.Stage the build uses, answering RCON from a script."""

    def __init__(self, server: Path, replies: dict[str, list[str]]):
        self.name: str = 'adapt-demo-site-wb'
        self.server: Path = server
        self.build: dict = {'levelName': 'world'}
        self.replies: dict[str, list[str]] = replies
        self.sent: list[str] = []
        self.destroyed: bool = False
        self.console: mock.Mock = mock.Mock()

    def rcon(self, text: str) -> str:
        self.sent.append(text)
        queue: list[str] | None = self.replies.get(text)
        if not queue:
            return ''
        return queue.pop(0) if len(queue) > 1 else queue[0]

    def destroy(self) -> list[str]:
        self.destroyed = True
        return []


class SiteBuildTest(TempTest):
    def test_site_build_polls_until_built(self) -> None:
        stage: FakeStage = FakeStage(self.root, {'adaptqa demo site-build quarry': [
            '§aADAPT_QA DEMO SITE_BUILD quarry PENDING generating 12/400',
            'ADAPT_QA DEMO SITE_BUILD quarry PENDING dressing',
            'ADAPT_QA DEMO SITE_BUILD quarry BUILT {"anchor":[1,2,3],"digest":"ab","checks":{}}']})
        naps: list[float] = []
        with contextlib.redirect_stdout(io.StringIO()):
            body: dict = world.site_build(stage, 'quarry', sleep=naps.append)
        self.assertEqual(body['anchor'], [1, 2, 3])
        self.assertEqual(naps, [2.0, 2.0])

    def test_site_build_failed_raises_with_checks(self) -> None:
        stage: FakeStage = FakeStage(self.root, {'adaptqa demo site-build quarry': [
            'ADAPT_QA DEMO SITE_BUILD quarry FAILED {"checks":{"S4":"leaves at 9,3,-4"}}']})
        with self.assertRaisesRegex(RuntimeError, 'quarry FAILED.*leaves at 9,3,-4'):
            world.site_build(stage, 'quarry', sleep=lambda seconds: None)

    def test_site_build_error_reply_raises(self) -> None:
        stage: FakeStage = FakeStage(self.root, {'adaptqa demo site-build quarry': [
            'ADAPT_QA ERROR site-build runs only on a world-build server']})
        with self.assertRaisesRegex(RuntimeError, 'world-build server'):
            world.site_build(stage, 'quarry', sleep=lambda seconds: None)

    def test_site_build_times_out(self) -> None:
        stage: FakeStage = FakeStage(self.root, {'adaptqa demo site-build quarry': ['ADAPT_QA DEMO SITE_BUILD quarry PENDING x']})
        with contextlib.redirect_stdout(io.StringIO()), self.assertRaisesRegex(TimeoutError, 'still PENDING'):
            world.site_build(stage, 'quarry', timeout=0.0, sleep=lambda seconds: None)


class BuildTest(TempTest):
    def setUp(self) -> None:
        super().setUp()
        self.sites_dir: Path = self.root / 'sites'
        self.sites_dir.mkdir()
        files: dict[str, dict] = {'meadow': site('meadow', sites.OVERWORLD, [0, 70, 0], [], []),
                                  'far': site('far', sites.OVERWORLD, [5000, 70, 0], [], []),
                                  'wastes': site('wastes', sites.NETHER, [0, 40, 0], [], [])}
        (self.sites_dir / 'world.json').write_text(json.dumps(world_json(list(files))))
        for name, body in files.items():
            (self.sites_dir / f'{name}.json').write_text(json.dumps(body))
        self.server: Path = self.root / 'server'
        touch(self.server, 'world/level.dat')
        touch(self.server, 'world/session.lock')
        touch(self.server, 'world/players/data/x.dat')
        touch(self.server, 'world/data/minecraft/scoreboard.dat')
        touch(self.server, f'{OVERWORLD_REGION}/r.0.0.mca')
        touch(self.server, f'{OVERWORLD_REGION}/r.40.40.mca')
        touch(self.server, f'{NETHER_REGION}/r.-1.-1.mca')
        touch(self.server, f'{END_REGION}/r.0.0.mca')
        self.out: Path = self.root / 'template'
        worlds: dict = {'paper': 'paper-test', 'dataVersion': 4554, 'sitesSha256': sites.sites_sha256(self.sites_dir), 'newChunks': 0,
                        'worlds': [{'key': sites.OVERWORLD, 'environment': 'NORMAL', 'folder': 'world/dimensions/minecraft/overworld', 'seed': 7,
                                    'generator': 'normal'},
                                   {'key': sites.NETHER, 'environment': 'NETHER', 'folder': 'world/dimensions/minecraft/the_nether',
                                    'seed': 7, 'generator': 'normal'}]}
        self.replies: dict[str, list[str]] = {
            'adaptqa demo worlds': ['ADAPT_QA DEMO WORLDS ' + json.dumps(worlds)],
            'adaptqa demo site-build meadow': ['ADAPT_QA DEMO SITE_BUILD meadow PENDING start',
                                               'ADAPT_QA DEMO SITE_BUILD meadow BUILT {"anchor":[0,70,0],"dressed":true,"digest":"'
                                               + 'a' * 64 + '","removedEntities":3,"backdrop":0,"checks":{}}'],
            'adaptqa demo site-build wastes': ['ADAPT_QA DEMO SITE_BUILD wastes BUILT {"anchor":[0,40,0],"dressed":false,"digest":"'
                                               + 'b' * 64 + '","checks":{}}']}
        self.stage: FakeStage = FakeStage(self.server, self.replies)
        self.stopped: list[str] = []

    def run_build(self, only: list[str], update: bool = True) -> tuple[Path, str]:
        opened: list[tuple] = []

        def open_server(tag: str, raw: Path, jars: world.Plugins, **options: object) -> FakeStage:
            opened.append((tag, raw, options))
            return self.stage

        with mock.patch.object(world.subprocess, 'run', side_effect=fake_cp), \
                mock.patch.object(world.time, 'sleep'), contextlib.redirect_stdout(io.StringIO()) as printed:
            try:
                return world.build(jars=world.Plugins(Path('adapt.jar'), Path('fixture.jar')), raw=self.root / 'raw', out=self.out,
                                   sites_dir=self.sites_dir, only=only, update=update, open_server=open_server,
                                   stop_server=lambda stage, level: self.stopped.append(level))
            finally:
                self.printed: str = printed.getvalue()
                self.opened: list[tuple] = opened

    def test_build_writes_trimmed_template_and_manifest(self) -> None:
        out, digest = self.run_build(['meadow', 'wastes'])
        self.assertEqual(self.opened[0][2], {'world_build': True, 'skins': False, 'seed': 7})
        self.assertTrue(self.stage.destroyed)
        self.assertEqual(self.stopped, ['world'])
        sent: list[str] = self.stage.sent
        self.assertLess(sent.index('execute in minecraft:the_nether run forceload remove all'), sent.index('save-all flush'))
        manifest: dict = json.loads((out / 'manifest.json').read_text())
        self.assertEqual(world.manifest_sha256(manifest), digest)
        self.assertEqual(manifest['sites'], {'meadow': {'world': sites.OVERWORLD, 'anchor': [0, 70, 0], 'digest': 'a' * 64},
                                             'wastes': {'world': sites.NETHER, 'anchor': [0, 40, 0], 'digest': 'b' * 64}})
        self.assertEqual(manifest['regions'], {sites.NETHER: [[-1, -1]], sites.OVERWORLD: [[0, 0]]})
        self.assertEqual(sorted(manifest['files']), ['world/data/minecraft/scoreboard.dat',
                                                     'world/dimensions/minecraft/overworld/region/r.0.0.mca',
                                                     'world/dimensions/minecraft/the_nether/region/r.-1.-1.mca',
                                                     'world/level.dat'])
        self.assertEqual(manifest['folders'][0]['path'], 'world/dimensions/minecraft/overworld')
        self.assertEqual(manifest['levelName'], 'world')
        self.assertEqual(world.verify(out), [])
        self.assertFalse((out / '.building').exists())
        self.assertIn(f'TEMPLATE {out} {digest}', self.printed)
        updated: dict = json.loads((self.sites_dir / 'world.json').read_text())
        self.assertEqual((updated['template'], updated['manifestSha256'], updated['paper']), ('template', digest, 'paper-test'))

    def test_build_without_update_leaves_world_json(self) -> None:
        before: bytes = (self.sites_dir / 'world.json').read_bytes()
        self.run_build(['meadow'], update=False)
        self.assertEqual((self.sites_dir / 'world.json').read_bytes(), before)

    def test_build_failure_destroys_stage_and_writes_nothing(self) -> None:
        self.replies['adaptqa demo site-build wastes'] = ['ADAPT_QA DEMO SITE_BUILD wastes FAILED {"checks":{"S2":"lava"}}']
        with self.assertRaisesRegex(RuntimeError, 'wastes FAILED'):
            self.run_build(['meadow', 'wastes'])
        self.assertTrue(self.stage.destroyed)
        self.assertFalse((self.out / 'manifest.json').exists())
        self.assertFalse((self.out / '.building').exists())
        self.assertEqual(self.stopped, [])

    def test_build_refuses_stale_fixture(self) -> None:
        (self.sites_dir / 'meadow.json').write_text((self.sites_dir / 'meadow.json').read_text() + ' ')
        with self.assertRaisesRegex(RuntimeError, 'fixture jar is stale'):
            self.run_build(['meadow'])
        self.assertTrue(self.stage.destroyed)

    def test_build_refuses_anchor_mismatch(self) -> None:
        self.replies['adaptqa demo site-build meadow'] = ['ADAPT_QA DEMO SITE_BUILD meadow BUILT {"anchor":[1,70,0],"digest":"c"}']
        with self.assertRaisesRegex(RuntimeError, 'built at \\[1, 70, 0\\]'):
            self.run_build(['meadow'])

    def test_build_rejects_unknown_site(self) -> None:
        with self.assertRaisesRegex(ValueError, 'unknown sites: moon'):
            self.run_build(['moon'])
        self.assertEqual(self.opened, [])


class OpenStageTest(TempTest):
    def test_open_stage_rejects_bad_tag(self) -> None:
        with self.assertRaisesRegex(ValueError, 'Tag'):
            world.open_stage('Bad-Tag', self.root, world.Plugins(Path('a'), Path('f')))

    def test_open_stage_drops_only_the_reservation_when_create_fails(self) -> None:
        touch(self.root, 'raw/world/level.dat')
        registry: dict = {'stages': {}, 'lanes': {}}

        @contextlib.contextmanager
        def fake_registry():
            yield registry

        with mock.patch.object(world.stages, 'registry', fake_registry), \
                mock.patch.object(world.stages, 'listed_instances', return_value=[]), \
                mock.patch.object(world.stages, 'mux', side_effect=RuntimeError('create failed')), \
                mock.patch.object(world.ui, 'machine_lock', lambda name, wait: contextlib.nullcontext()), \
                mock.patch.object(world.stages, 'destroy_registered', return_value=[]) as destroyed:
            with self.assertRaisesRegex(RuntimeError, 'create failed'):
                world.open_stage('sv', self.root / 'raw', world.Plugins(Path('a'), Path('f')), skins=False, seed=7)
        destroyed.assert_not_called()
        self.assertEqual(registry['stages'], {})

    def test_open_stage_refuses_foreign_instance(self) -> None:
        touch(self.root, 'raw/world/level.dat')
        registry: dict = {'stages': {}, 'lanes': {}}

        @contextlib.contextmanager
        def fake_registry():
            yield registry

        with mock.patch.object(world.stages, 'registry', fake_registry), \
                mock.patch.object(world.stages, 'listed_instances', return_value=['adapt-demo-site-sv']), \
                mock.patch.object(world.ui, 'machine_lock', lambda name, wait: contextlib.nullcontext()), \
                mock.patch.object(world.stages, 'mux') as mux:
            with self.assertRaisesRegex(FileExistsError, 'left alone'):
                world.open_stage('sv', self.root / 'raw', world.Plugins(Path('a'), Path('f')), skins=False, seed=7)
        self.assertEqual([call for call in mux.call_args_list if call.args[:1] != ('instance',) or call.args[1] != 'path'], [])
        self.assertEqual(registry['stages'], {})


if __name__ == '__main__':
    unittest.main()
