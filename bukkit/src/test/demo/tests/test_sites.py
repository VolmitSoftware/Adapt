import copy
import hashlib
import io
import json
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import sites



def site(site_id: str, world: str, anchor: list[int] | None, sets: list[str], skills: list[str], **extra: object) -> dict:
    body: dict = {'id': site_id, 'world': world, 'anchor': anchor, 'biomes': ['minecraft:plains'],
                  'box': [-16, -4, -24, 16, 24, 12], 'margin': 12,
                  'pads': [{'rect': [-10, -20, 10, 8], 'y': 0, 'clear': 12, 'medium': 'air'}],
                  'viewpoints': [{'id': 'home', 'at': [0, 0, 0], 'hashed': True,
                                  'cameraBands': [{'rect': [4, -10, 16, 8], 'y': [1, 7]}]}],
                  'assign': {}, 'walls': [],
                  'views': {'north': {'min': 10, 'max': 190}, 'west': {'min': 10, 'max': 190}}, 'time': 6000,
                  'weathers': ['clear'] if world == sites.NETHER else ['clear', 'rain', 'thunder'],
                  'night': None if world == sites.NETHER else {'time': 18000, 'lights': False},
                  'pens': [], 'backdrop': [], 'features': [], 'sets': sets, 'skills': skills}
    body.update(extra)
    return body


def world_json(names: list[str]) -> dict:
    return {'format': 1, 'mc': '26.4', 'seed': 7, 'paper': None, 'template': None, 'manifestSha256': None,
            'defaultSite': 'meadow', 'netherSite': 'wastes', 'openSets': ['arena', 'sparring'], 'spawnSite': 'meadow',
            'sites': names, 'keep': []}


BASE: dict[str, dict] = {
    'meadow': site('meadow', sites.OVERWORLD, [0, 70, 0], ['taming-yard'], ['taming']),
    'quarry': site('quarry', sites.OVERWORLD, [400, 70, 0], ['pickaxe-vein'], ['pickaxe'], night=None, weathers=['clear']),
    'cave': site('cave', sites.OVERWORLD, [400, 70, 200], ['pickaxe-tunnel'], []),
    'wastes': site('wastes', sites.NETHER, [0, 40, 0], ['nether-skull'], ['nether']),
}


class Folder:
    """A temp site folder written from dicts; `catalog()` reads it fresh (load is cached per path)."""

    def __init__(self, files: dict[str, dict], world: dict | None = None):
        self.temp: tempfile.TemporaryDirectory = tempfile.TemporaryDirectory()
        self.path: Path = Path(self.temp.name)
        (self.path / 'world.json').write_text(json.dumps(world or world_json(list(files))))
        for name, body in files.items():
            (self.path / f'{name}.json').write_text(json.dumps(body))

    def catalog(self) -> sites.Catalog:
        return sites.read(self.path)[0]

    def problems(self) -> list[str]:
        return sites.read(self.path)[1]

    def close(self) -> None:
        self.temp.cleanup()


class ResolveTest(unittest.TestCase):
    def setUp(self) -> None:
        self.folder: Folder = Folder(BASE)
        self.catalog: sites.Catalog = self.folder.catalog()

    def tearDown(self) -> None:
        self.folder.close()

    def test_resolve_explicit_site_wins_over_set_host(self) -> None:
        self.assertEqual(sites.resolve({'set': 'arena', 'site': 'quarry'}, 'taming', self.catalog), 'quarry')

    def test_resolve_explicit_site_must_host_the_set(self) -> None:
        with self.assertRaisesRegex(sites.Unresolved, 'not hosted by site quarry'):
            sites.resolve({'set': 'taming-yard', 'site': 'quarry'}, 'taming', self.catalog)

    def test_resolve_explicit_unknown_site_raises(self) -> None:
        with self.assertRaisesRegex(sites.Unresolved, "'moon' is not a site"):
            sites.resolve({'set': 'arena', 'site': 'moon'}, '', self.catalog)

    def test_resolve_set_host_ignores_skill(self) -> None:
        self.assertEqual(sites.resolve({'set': 'pickaxe-tunnel'}, 'taming', self.catalog), 'cave')

    def test_resolve_open_set_maps_by_skill(self) -> None:
        self.assertEqual(sites.resolve({'set': 'arena'}, 'pickaxe', self.catalog), 'quarry')

    def test_resolve_open_set_without_mapping_goes_to_default(self) -> None:
        self.assertEqual(sites.resolve({'set': 'sparring'}, 'swords', self.catalog), 'meadow')

    def test_resolve_open_set_in_nether_goes_to_nether_site(self) -> None:
        entry: dict = {'set': 'arena', 'world': sites.NETHER}
        self.assertEqual(sites.resolve(entry, 'pickaxe', self.catalog), 'wastes')
        self.assertEqual(sites.resolve({'set': 'arena'}, 'pickaxe', self.catalog, sheet_world=sites.NETHER), 'wastes')

    def test_resolve_entry_world_overrides_sheet_world(self) -> None:
        entry: dict = {'set': 'arena', 'world': sites.OVERWORLD}
        self.assertEqual(sites.resolve(entry, 'pickaxe', self.catalog, sheet_world=sites.NETHER), 'quarry')

    def test_resolve_ui_takes_default_site(self) -> None:
        self.assertEqual(sites.resolve({'set': 'arena'}, '', self.catalog), 'meadow')
        self.assertEqual(sites.resolve({}, '', self.catalog), 'meadow')

    def test_resolve_unhosted_set_raises(self) -> None:
        with self.assertRaisesRegex(sites.Unresolved, 'no site hosts set ghost'):
            sites.resolve({'set': 'ghost'}, 'pickaxe', self.catalog)

    def test_resolve_missing_set_raises_outside_ui(self) -> None:
        with self.assertRaisesRegex(sites.Unresolved, 'no set'):
            sites.resolve({}, 'pickaxe', self.catalog)

    def test_problems_world_mismatch_on_hosted_set(self) -> None:
        site_id, found = sites.problems({'set': 'taming-yard', 'world': sites.NETHER}, 'taming', self.catalog)
        self.assertEqual(site_id, 'meadow')
        self.assertEqual(found, ['world minecraft:the_nether but set taming-yard resolves to meadow (minecraft:overworld)'])

    def test_problems_night_on_site_without_night(self) -> None:
        entry: dict = {'set': 'pickaxe-vein', 'time': 'night'}
        self.assertEqual(sites.problems(entry, 'pickaxe', self.catalog)[1], ['night but site quarry has no night'])

    def test_problems_read_the_fields_not_the_commands(self) -> None:
        self.assertEqual(sites.problems({'set': 'pickaxe-vein', 'pre': ['time set midnight', 'weather thunder']}, 'pickaxe', self.catalog)[1], [])

    def test_problems_rain_on_dry_site(self) -> None:
        entry: dict = {'set': 'pickaxe-vein', 'weather': 'thunder'}
        self.assertEqual(sites.problems(entry, 'pickaxe', self.catalog)[1],
                         ['weather thunder but site quarry weathers are clear'])
        self.assertEqual(sites.problems({'set': 'taming-yard', 'weather': 'rain'}, 'taming', self.catalog)[1], [])

    def test_problems_end_world_fails(self) -> None:
        site_id, found = sites.problems({'set': 'arena', 'world': sites.END}, 'taming', self.catalog)
        self.assertEqual(site_id, 'meadow')
        self.assertEqual(found, ['world minecraft:the_end has no site'])

    def test_problems_unresolved_has_no_site(self) -> None:
        self.assertEqual(sites.problems({'set': 'ghost'}, 'x', self.catalog), (None, ['no site hosts set ghost']))

    def test_skill_for_by_population(self) -> None:
        self.assertEqual(sites.skill_for('ability', 'nether-1', 'pickaxe'), 'pickaxe')
        self.assertEqual(sites.skill_for('base', 'adapt:axe/x', 'axes'), 'axes')
        self.assertEqual(sites.skill_for('isolated', 'adapt:sword/bloody_blade', 'misc'), 'swords')
        self.assertEqual(sites.skill_for('ui', 'learn', 'learn'), '')
        with self.assertRaises(ValueError):
            sites.skill_for('moon', 'k', 's')


class ValidateTest(unittest.TestCase):
    def check(self, files: dict[str, dict], expected: str, world: dict | None = None) -> None:
        folder: Folder = Folder(files, world)
        try:
            found: list[str] = folder.problems()
            self.assertTrue(any(expected in text for text in found), found)
            with self.assertRaisesRegex(ValueError, 'sites invalid'):
                sites.load(folder.path)
        finally:
            folder.close()

    def test_validate_clean_catalog_has_no_problems(self) -> None:
        folder: Folder = Folder(BASE)
        try:
            self.assertEqual(folder.problems(), [])
            self.assertEqual(sorted(sites.load(folder.path).sites), ['cave', 'meadow', 'quarry', 'wastes'])
        finally:
            folder.close()

    def test_validate_set_hosted_twice(self) -> None:
        files: dict[str, dict] = copy.deepcopy(BASE)
        files['cave']['sets'].append('pickaxe-vein')
        self.check(files, 'set pickaxe-vein is already hosted by quarry')

    def test_validate_open_set_listed(self) -> None:
        files: dict[str, dict] = copy.deepcopy(BASE)
        files['cave']['sets'].append('arena')
        self.check(files, 'open set arena')

    def test_validate_skill_listed_twice(self) -> None:
        files: dict[str, dict] = copy.deepcopy(BASE)
        files['cave']['skills'] = ['pickaxe']
        self.check(files, 'skill pickaxe is already listed by quarry')

    def test_validate_spacing_and_close_pair(self) -> None:
        files: dict[str, dict] = copy.deepcopy(BASE)
        files['quarry']['anchor'] = [100, 70, 0]
        self.check(files, 'meadow and quarry anchors are 100 apart, under 150')

    def test_validate_quarry_cave_may_sit_close(self) -> None:
        files: dict[str, dict] = copy.deepcopy(BASE)
        files['cave']['anchor'] = [400, 70, 100]
        found: list[str] = []
        folder: Folder = Folder(files)
        try:
            found = folder.problems()
        finally:
            folder.close()
        self.assertFalse(any('anchors' in text for text in found), found)
        self.assertTrue(any('quarry and cave sweep volumes intersect' in text for text in found), found)

    def test_validate_missing_and_unlisted_files(self) -> None:
        files: dict[str, dict] = copy.deepcopy(BASE)
        files['quarry']['anchor'] = [400, 70, 400]
        self.check(files, 'ghost: listed in world.json', world_json([*files, 'ghost']))
        self.check(files, 'cave.json is not listed', world_json(['meadow', 'quarry', 'wastes']))

    def test_validate_geometry(self) -> None:
        files: dict[str, dict] = copy.deepcopy(BASE)
        files['meadow']['box'] = [-16, -4, -66, 16, 24, 12]
        self.check(files, 'meadow: box reaches past 64')
        files = copy.deepcopy(BASE)
        files['meadow']['pads'].append({'rect': [-2, -2, 2, 2], 'y': 0, 'clear': 3, 'medium': 'air'})
        self.check(files, 'exactly one pad')
        files = copy.deepcopy(BASE)
        files['meadow']['margin'] = 20
        self.check(files, 'margin 20')

    def test_validate_nether_rules(self) -> None:
        files: dict[str, dict] = copy.deepcopy(BASE)
        files['wastes']['night'] = {'time': 18000, 'lights': False}
        self.check(files, 'Nether night must be null')
        self.check(copy.deepcopy(BASE), 'netherSite meadow is not a minecraft:the_nether site',
                   dict(world_json(list(BASE)), netherSite='meadow'))

    def test_validate_pens_and_backdrop(self) -> None:
        files: dict[str, dict] = copy.deepcopy(BASE)
        files['meadow']['pens'] = [{'id': 'p', 'rect': [30, -10, 40, 0], 'fence': 'minecraft:oak_fence'}]
        files['meadow']['backdrop'] = [{'type': 'SHEEP', 'at': [35.5, -5.5], 'pen': 'p'}]
        self.check(files, 'pen p is closer than 26')
        files['meadow']['pens'][0]['rect'] = [43, -10, 50, 0]
        files['meadow']['backdrop'] = [{'type': 'COW', 'at': [80, 0], 'pen': 'p'}]
        folder: Folder = Folder(files)
        try:
            found: list[str] = folder.problems()
        finally:
            folder.close()
        self.assertIn('meadow: backdrop type \'COW\' is not one of SHEEP, PIG, CHICKEN, HORSE, GOAT, RABBIT, LLAMA', found)
        self.assertTrue(any('outside pen p' in text for text in found), found)
        self.assertFalse(any('closer than' in text for text in found), found)


class ShaTest(unittest.TestCase):
    def test_sites_sha256_follows_contract_layout(self) -> None:
        folder: Folder = Folder(BASE)
        try:
            digest = hashlib.sha256((folder.path / 'world.json').read_bytes())
            for name in BASE:
                digest.update(name.encode() + b'\n' + (folder.path / f'{name}.json').read_bytes() + b'\n')
            self.assertEqual(sites.sites_sha256(folder.path), digest.hexdigest())
        finally:
            folder.close()


class ViewpointTest(unittest.TestCase):
    def viewpoints(self) -> dict[str, dict]:
        files: dict[str, dict] = copy.deepcopy(BASE)
        files['meadow']['pads'].append({'rect': [12, -20, 14, -10], 'y': 2, 'clear': 8, 'medium': 'air'})
        files['meadow']['viewpoints'] += [{'id': 'east', 'at': [13, 2, -15], 'hashed': True, 'cameraBands': []},
                                          {'id': 'pen', 'at': [-5, 0, -10], 'hashed': False, 'cameraBands': []}]
        files['meadow']['assign'] = {'taming-yard': 'pen'}
        return files

    def test_stable_index_matches_the_fixture(self) -> None:
        # The same values DemoSitesTest asserts for DemoSite.stableIndex.
        self.assertEqual([sites.stable_index(text, 4) for text in ('arena', 'sparring', 'taming-field', 'sheets/agility.json#x')],
                         [2, 2, 2, 0])
        self.assertEqual(sites.stable_index('anything', 1), 0)

    def test_assignment_prefers_the_site_file_then_entry_then_set(self) -> None:
        folder: Folder = Folder(self.viewpoints())
        try:
            self.assertEqual(folder.problems(), [])
            meadow: sites.Site = folder.catalog().sites['meadow']
        finally:
            folder.close()
        self.assertEqual(meadow.assignment('taming-yard', 'k', False), (meadow.viewpoint('pen'), 'site'))
        hashed: tuple[str, ...] = ('home', 'east')
        viewpoint, how = meadow.assignment('arena', 'sheets/agility.json#x', True)
        self.assertEqual((viewpoint.id, how), (hashed[sites.stable_index('sheets/agility.json#x', 2)], 'entry'))
        viewpoint, how = meadow.assignment('arena', None, True)
        self.assertEqual((viewpoint.id, how), (hashed[sites.stable_index('arena', 2)], 'set'))
        self.assertEqual(meadow.assignment('arena', 'k', False)[1], 'set')
        self.assertEqual(len(meadow.camera_bands), 1)

    def test_spread_sets_hash_by_entry_key(self) -> None:
        files: dict[str, dict] = self.viewpoints()
        files['meadow']['sets'] = ['taming-yard', 'hunter-duel']
        files['meadow']['spread'] = ['hunter-duel']
        folder: Folder = Folder(files)
        try:
            self.assertEqual(folder.problems(), [])
            meadow: sites.Site = folder.catalog().sites['meadow']
        finally:
            folder.close()
        hashed: tuple[str, ...] = ('home', 'east')
        viewpoint, how = meadow.assignment('hunter-duel', 'sheets/hunter.json#x', False)
        self.assertEqual((viewpoint.id, how), (hashed[sites.stable_index('sheets/hunter.json#x', 2)], 'entry'))
        self.assertEqual(meadow.assignment('hunter-duel', None, False)[1], 'set')
        self.assertEqual(meadow.assignment('taming-yard', 'k', False)[1], 'site')

    def test_spread_rules(self) -> None:
        files: dict[str, dict] = self.viewpoints()
        files['meadow']['spread'] = ['taming-yard', 'arena']
        folder: Folder = Folder(files)
        try:
            problems: str = '\n'.join(folder.problems())
        finally:
            folder.close()
        self.assertIn('spread taming-yard is also assigned to a viewpoint', problems)
        self.assertIn('meadow: spread arena is not hosted by the site', problems)

    def test_open_set_entries_spread_over_every_hashed_viewpoint(self) -> None:
        keys: list[str] = [f'abilities/x.json#entry-{index}' for index in range(200)]
        spread: set[int] = {sites.stable_index(key, 4) for key in keys}
        self.assertEqual(spread, {0, 1, 2, 3})

    def test_viewpoint_rules(self) -> None:
        files: dict[str, dict] = self.viewpoints()
        files['meadow']['viewpoints'][1]['at'] = [13, 0, -15]
        folder: Folder = Folder(files)
        try:
            found: list[str] = folder.problems()
        finally:
            folder.close()
        self.assertIn('meadow: viewpoint east at [13, 0, -15] does not stand on a pad at its y', found)
        files = self.viewpoints()
        files['meadow']['viewpoints'][0]['at'] = [1, 0, 0]
        files['meadow']['viewpoints'][1]['hashed'] = False
        files['meadow']['viewpoints'][0]['hashed'] = False
        files['meadow']['assign'] = {'taming-yard': 'moon', 'pickaxe-vein': 'home'}
        files['meadow']['viewpoints'][2]['cameraBands'] = [{'rect': [40, 0, 50, 4], 'y': [1, 3]}]
        folder = Folder(files)
        try:
            found = folder.problems()
        finally:
            folder.close()
        for expected in ('the first viewpoint must be at [0, 0, 0]', 'no viewpoint is hashed', 'names viewpoint moon',
                         'pickaxe-vein in assign or walls is neither hosted', 'viewpoint pen camera band 0 lies outside the snapshot'):
            self.assertTrue(any(expected in text for text in found), (expected, found))

    def test_report_lists_short_and_dark_sites(self) -> None:
        folder: Folder = Folder(BASE)
        try:
            catalog: sites.Catalog = folder.catalog()
        finally:
            folder.close()
        night: sites.CorpusEntry = sites.CorpusEntry('ability', 'abilities/taming.json', 'n', 'taming', None, True,
                                                     {'set': 'arena', 'time': 'night'})
        out: io.StringIO = io.StringIO()
        sites.report(catalog, [night], out=out)
        self.assertIn('SHORT meadow has 1 viewpoints, needs 2', out.getvalue())
        self.assertIn('DARK meadow hosts night entries without night.lights', out.getvalue())
        self.assertIn('meadow\thome\tability\tabilities/taming.json\tn\tarena\tok', out.getvalue())


class CorpusTest(unittest.TestCase):
    """The shipped site files against today's corpus: the CONTRACT-STAGE 10.5 table and the 10.9 L16 list."""

    def test_corpus_resolves_every_entry_or_names_why(self) -> None:
        """Writers are still editing the corpus, so this checks the shape of the report, not a snapshot of its counts."""
        catalog: sites.Catalog = sites.read(sites.SITES)[0]
        out: io.StringIO = io.StringIO()
        entries: list[sites.CorpusEntry] = list(sites.corpus())
        failing: int = sites.report(catalog, entries, failures_only=True, out=out)
        rows: list[list[str]] = [line.split('\t') for line in out.getvalue().splitlines()[1:failing + 1]]
        self.assertEqual(len(rows), failing)
        for row in rows:
            self.assertEqual(len(row), 7, row)
            self.assertNotEqual(row[6], 'ok', row)
        counts: dict[str, int] = {}
        for item in entries:
            site_id, ignored = sites.problems(item.body, item.skill, catalog, item.sheet_world)
            counts[site_id or '-'] = counts.get(site_id or '-', 0) + 1
        self.assertLess(counts.get('-', 0), len(entries) // 100)
        for site_id in ('meadow-flower', 'meadow-plains', 'meadow-birch', 'workshop', 'range', 'road', 'nether-wastes', 'quarry'):
            self.assertGreater(counts.get(site_id, 0), 0, site_id)


if __name__ == '__main__':
    unittest.main()
