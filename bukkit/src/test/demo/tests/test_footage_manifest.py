import json
import sys
import tempfile
import unittest
from pathlib import Path

ROOT: Path = Path(__file__).resolve().parents[5]
sys.path.insert(0, str(ROOT / 'bukkit' / 'src' / 'test' / 'demo'))
import footage_manifest

Row = dict[str, object]


class FootageManifestTest(unittest.TestCase):
    def setUp(self) -> None:
        self.temporary: tempfile.TemporaryDirectory[str] = tempfile.TemporaryDirectory()
        self.addCleanup(self.temporary.cleanup)
        self.root: Path = Path(self.temporary.name)

    def test_base_and_upgrade_ids_and_r2_keys(self) -> None:
        matrix: Path = self.root / 'matrix.json'
        matrix.write_text(json.dumps({'adaptations': [{'skill': 'agility', 'name': 'adapt:agility/air_dash'},
                                                      {'skill': 'agility', 'name': 'adapt:agility/kip_up'}]}),
                          encoding='utf-8')
        sheets: dict[str, tuple[str, dict[str, object]]] = {
            'adapt:agility/air_dash': ('agility', {'set': 'runway', 'maxTicks': 300}),
            'adapt:agility/kip_up': ('agility', {'set': 'runway', 'maxTicks': 100, 'skip': 'visual'})}
        cases: dict[str, footage_manifest.Case] = {
            'adapt:agility/air_dash': footage_manifest.Case('dash travels farther', 'bukkit/src/test/gameplay/a.mjs')}
        rows: list[Row] = footage_manifest.build_base_rows(matrix, sheets, cases)
        dash: Row = rows[0]
        self.assertEqual('base:adapt:agility/air_dash', dash['id'])
        self.assertEqual({'sheet': 'agility', 'entry': 'adapt:agility/air_dash'}, dash['scenario'])
        self.assertEqual(15.0, dash['expected_seconds'])
        self.assertEqual('runway', dash['set'])
        self.assertEqual(['adapt-assets/demos/agility/air_dash.{commit}-pov.webm',
                          'adapt-assets/demos/agility/air_dash.{commit}-observer.webm'], dash['r2_keys'])
        kip: Row = rows[1]
        self.assertIsNone(kip['scenario'])
        self.assertEqual('untested', kip['status'])
        upgrades: Path = self.root / 'upgrades'
        upgrades.mkdir()
        (upgrades / 'agility.json').write_text(json.dumps(
            {'skill': 'agility', 'upgrades': [{'name': 'adapt:agility/upgrade/slipstream'}]}), encoding='utf-8')
        upgrade: Row = footage_manifest.build_upgrade_rows(upgrades)[0]
        self.assertEqual('upgrade:adapt:agility/upgrade/slipstream', upgrade['id'])
        self.assertEqual('adapt-assets/demos/agility/upgrade-slipstream.{commit}-pov.webm', upgrade['r2_keys'][0])  # type: ignore[index]

    def test_ui_rows_cover_the_fifteen_flows(self) -> None:
        rows: list[Row] = footage_manifest.build_ui_rows()
        self.assertEqual(15, len(rows))
        self.assertEqual('ui:mutate', rows[5]['id'])
        self.assertEqual(['adapt-assets/demos/ui/mutate.{commit}-pov.webm'], rows[5]['r2_keys'])

    def write_pairs(self) -> Path:
        pairs: Path = self.root / 'pairs'
        (pairs / 'axes').mkdir(parents=True)
        (pairs / 'axes' / 'en_US.toml').write_text(
            '[mutated.signature.axes.crafting.first]\nname = "Salvage Sunder"\ndescription = "Knocks armor off."\n\n'
            '[mutated.signature.axes.hunter.second]\nname = "Hunter\'s Rebound Slam"\ndescription = "Slams."\n\n'
            '[mutated.signature.axes.hunter.extra]\nname = "Not a slot"\n', encoding='utf-8')
        return pairs

    def test_ability_rows_come_from_the_pair_names(self) -> None:
        rows: list[Row] = footage_manifest.build_ability_rows(self.write_pairs())
        self.assertEqual(['ability:axes-crafting:1', 'ability:axes-hunter:2'], [row['id'] for row in rows])
        self.assertEqual(['adapt:mutated/axes/adapt/crafting/first'], rows[0]['adaptations'])
        self.assertEqual({'file': 'axes', 'entry': 'crafting-1'}, rows[0]['scenario'])
        self.assertEqual('Knocks armor off.', rows[0]['assertion'])
        self.assertEqual(['adapt-assets/demos/mutations/axes-hunter/2-hunters-rebound-slam.{commit}-pov.webm'], rows[1]['r2_keys'])
        self.assertEqual('untested', rows[0]['status'])

    def test_every_pair_ability_in_the_checkout_has_a_scenario_entry(self) -> None:
        rows: list[Row] = footage_manifest.build_ability_rows(ROOT / 'content' / 'src' / 'main' / 'resources' / 'adapt' / 'lang' / 'pairs')
        scenarios: Path = ROOT / 'bukkit' / 'src' / 'test' / 'demo' / 'scenarios' / 'abilities'
        entries: set[tuple[str, str]] = {(file.stem, key) for file in scenarios.glob('*.json') for key in json.loads(file.read_text())}
        mapped = {(row['scenario']['file'], row['scenario']['entry']) for row in rows}  # type: ignore[index]
        self.assertEqual(len(mapped), len(rows))
        self.assertEqual(entries, mapped)
        self.assertIn(('chronos', 'swords-1'), mapped)

    def test_output_is_byte_identical_and_missing_input_exits_two(self) -> None:
        matrix: Path = self.root / 'matrix.json'
        matrix.write_text(json.dumps({'adaptations': [{'skill': 'agility', 'name': 'adapt:agility/air_dash'}]}),
                          encoding='utf-8')
        for name in ('sheets', 'upgrades', 'gameplay'):
            (self.root / name).mkdir()
        pairs: Path = self.write_pairs()
        outputs: list[Path] = [self.root / 'one', self.root / 'two']
        for output in outputs:
            code: int = footage_manifest.main(['--out', str(output), '--matrix', str(matrix), '--sheets', str(self.root / 'sheets'),
                                               '--upgrades', str(self.root / 'upgrades'), '--gameplay', str(self.root / 'gameplay'),
                                               '--pairs', str(pairs), '--root', str(self.root)])
            self.assertEqual(0, code)
        self.assertEqual((outputs[0] / 'manifest.jsonl').read_bytes(), (outputs[1] / 'manifest.jsonl').read_bytes())
        self.assertEqual(2, footage_manifest.main(['--pairs', str(self.root / 'absent'), '--out', str(self.root / 'three')]))


if __name__ == '__main__':
    unittest.main()
