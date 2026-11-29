import json
import sys
import tempfile
import unittest
from pathlib import Path

ROOT: Path = Path(__file__).resolve().parents[5]
sys.path.insert(0, str(ROOT / 'bukkit' / 'src' / 'test' / 'demo'))
import footage_manifest

Row = dict[str, object]


def slot_line(lead: str, partner: str, recipe: str, function: str) -> str:
    return json.dumps({'lead': lead, 'partner': partner, 'recipe': recipe,
                       'adaptation': 'adapt:mutated/' + lead + '/adapt/' + partner + '/' + recipe,
                       'function': function, 'leadName': lead.title(), 'partnerName': partner.title()})


def synthetic_slots(single_convergence: bool) -> list[str]:
    lines: list[str] = []
    for lead, partner in (('axes', 'swords'), ('swords', 'axes')):
        graft: str = 'strike:' + lead + '>' + partner
        echo_partner: str = 'strike:' + partner + '>' + lead
        lines.append(slot_line(lead, partner, 'graft', graft))
        lines.append(slot_line(lead, partner, 'echo', echo_partner))
        lines.append(slot_line(lead, partner, 'barter', 'barter:' + lead + partner))
        lines.append(slot_line(lead, partner, 'attunement', 'attune:' + lead + partner))
        lines.append(slot_line(lead, partner, 'convergence', 'sig:Shared' if single_convergence else 'conv:' + lead))
    return lines


class FootageManifestTest(unittest.TestCase):
    def setUp(self) -> None:
        self.temporary: tempfile.TemporaryDirectory[str] = tempfile.TemporaryDirectory()
        self.addCleanup(self.temporary.cleanup)
        self.root: Path = Path(self.temporary.name)

    def build(self, single_convergence: bool) -> tuple[list[Row], list[Row]]:
        path: Path = self.root / 'slots.jsonl'
        path.write_text('\n'.join(synthetic_slots(single_convergence)) + '\n', encoding='utf-8')
        return footage_manifest.build_mutation_rows(footage_manifest.load_slots(path))

    def test_graft_and_echo_collapse_into_one_pair(self) -> None:
        rows: list[Row]
        rows, _ = self.build(False)
        ids: list[str] = [str(row['id']) for row in rows]
        self.assertIn('pair:axes-swords:graft-echo', ids)
        self.assertEqual(1, sum(1 for identifier in ids if identifier.endswith(':graft-echo')))
        self.assertEqual(['pair:axes-swords:attunement', 'pair:axes-swords:barter', 'pair:axes-swords:convergence',
                          'pair:axes-swords:graft-echo'], ids)

    def test_functions_that_differ_by_lead_make_a_labelled_pair(self) -> None:
        rows: list[Row]
        rows, _ = self.build(False)
        barter: Row = next(row for row in rows if row['id'] == 'pair:axes-swords:barter')
        self.assertEqual('mutation-pair', barter['population'])
        self.assertEqual(['Axes + Swords', 'Swords + Axes'], barter['labels'])
        self.assertEqual(2, len(barter['function_keys']))  # type: ignore[arg-type]
        self.assertEqual(['adapt:mutated/axes/adapt/swords/barter', 'adapt:mutated/swords/adapt/axes/barter'],
                         barter['adaptations'])

    def test_a_signature_serving_both_orders_becomes_single(self) -> None:
        rows: list[Row]
        slots: list[Row]
        rows, slots = self.build(True)
        single: Row = next(row for row in rows if row['population'] == 'mutation-single')
        self.assertEqual('single:axes-swords:convergence', single['id'])
        self.assertEqual('convergence', single['recipe'])
        self.assertEqual(['adapt-assets/demos/mutations/axes-swords/convergence.{commit}-pov.webm'], single['r2_keys'])
        halves: list[object] = [slot['half'] for slot in slots if slot['recipe'] == 'convergence']
        self.assertEqual(['single', 'single'], halves)

    def test_every_slot_points_at_a_clip_with_its_half(self) -> None:
        rows: list[Row]
        slots: list[Row]
        rows, slots = self.build(False)
        self.assertEqual(10, len(slots))
        graft_echo: list[Row] = [slot for slot in slots if slot['clip_id'] == 'pair:axes-swords:graft-echo']
        self.assertEqual(4, len(graft_echo))
        by_adaptation: dict[object, object] = {slot['adaptation']: slot['half'] for slot in graft_echo}
        self.assertEqual(by_adaptation['adapt:mutated/axes/adapt/swords/graft'],
                         by_adaptation['adapt:mutated/swords/adapt/axes/echo'])
        self.assertNotEqual(by_adaptation['adapt:mutated/axes/adapt/swords/graft'],
                            by_adaptation['adapt:mutated/axes/adapt/swords/echo'])
        pair_r2: object = next(row for row in rows if row['id'] == 'pair:axes-swords:barter')['r2_keys']
        self.assertEqual(['adapt-assets/demos/mutations/axes-swords/barter.{commit}-pair.webm'], pair_r2)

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

    def test_output_is_byte_identical_and_missing_input_exits_two(self) -> None:
        slots: Path = self.root / 'slots.jsonl'
        slots.write_text('\n'.join(synthetic_slots(False)) + '\n', encoding='utf-8')
        matrix: Path = self.root / 'matrix.json'
        matrix.write_text(json.dumps({'adaptations': [{'skill': 'agility', 'name': 'adapt:agility/air_dash'}]}),
                          encoding='utf-8')
        for name in ('sheets', 'upgrades', 'gameplay'):
            (self.root / name).mkdir()
        outputs: list[Path] = [self.root / 'one', self.root / 'two']
        for output in outputs:
            code: int = footage_manifest.main(['--slots', str(slots), '--out', str(output), '--matrix', str(matrix),
                                               '--sheets', str(self.root / 'sheets'),
                                               '--upgrades', str(self.root / 'upgrades'),
                                               '--gameplay', str(self.root / 'gameplay'), '--root', str(self.root)])
            self.assertEqual(0, code)
        for name in ('manifest.jsonl', 'slots.jsonl'):
            self.assertEqual((outputs[0] / name).read_bytes(), (outputs[1] / name).read_bytes())
        self.assertEqual(2, footage_manifest.main(['--slots', str(self.root / 'absent.jsonl'),
                                                   '--out', str(self.root / 'three')]))


if __name__ == '__main__':
    unittest.main()
