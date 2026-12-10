"""Unit tests of the modded lane's absence ids: the case table rows, the verdict and its paired control, the session plan.

    python3.14 -m unittest bukkit/src/test/client/ui/test_proof_modded_absence.py
"""
from __future__ import annotations

import sys
import unittest
from pathlib import Path

HERE: Path = Path(__file__).resolve().parent
if str(HERE) not in sys.path:
    sys.path.insert(0, str(HERE))

import proof_lane  # noqa: E402
import proof_modded_absence as absence  # noqa: E402
import proof_modded_lane as lane  # noqa: E402

ROW: dict = {'kind': 'adaptation', 'skill': 'golemancy', 'target': 'adapt:golem/sorter_core', 'control': 'adapt:golem/gatherer_core',
             'gate': 'copper golems arrive in Minecraft 1.21.9', 'versions': ['1.20.1'], 'lane': 'modded', 'reference': '26.1.2',
             'surfaces': ['skillMenu', 'learn', 'guide'], 'guide': {'target': ['sort'], 'control': ['gather']}}
EVERYWHERE: dict = {'skillMenu': True, 'learn': True, 'guide': True}
NOWHERE: dict = {'skillMenu': False, 'learn': False, 'guide': False}


def read(target: dict, control: dict, incomplete: list[str] | None = None) -> dict:
    return {'target': target, 'control': control, 'incomplete': incomplete or []}


class TableTest(unittest.TestCase):
    def test_every_modded_row_should_be_runnable(self) -> None:
        rows: dict[str, dict] = absence.table()
        modded: list[str] = [identifier for identifier in rows if absence.row_of(identifier, rows)]
        self.assertEqual(len(modded), 6)
        for identifier in modded:
            self.assertEqual(absence.row_problems(rows[identifier]), [], identifier)
            self.assertEqual(identifier.rsplit('@', 1)[1], rows[identifier]['versions'][0], identifier)

    def test_row_problems_should_refuse_a_listed_surface_without_its_names(self) -> None:
        self.assertIn('surface give needs give.target and give.control', absence.row_problems({**ROW, 'surfaces': ['give']}))
        self.assertIn('the reference version is a gated version', absence.row_problems({**ROW, 'reference': '1.20.1'}))
        self.assertIn('surface learn does not read a mastery', absence.row_problems({**ROW, 'kind': 'mastery', 'surfaces': ['learn']}))

    def test_owned_should_take_only_absence_ids_of_a_modded_row(self) -> None:
        rows: dict[str, dict] = {'absent:a@1.20.1': ROW, 'absent:b@26.3': {**ROW, 'lane': None}}
        self.assertTrue(absence.owned({'id': 'absent:a@1.20.1'}, rows))
        self.assertFalse(absence.owned({'id': 'absent:b@26.3'}, rows))
        self.assertFalse(absence.owned({'id': 'exploit:ST-1'}, rows))


class VerdictTest(unittest.TestCase):
    def test_verdict_should_pass_when_the_target_is_gone_and_seen_on_the_reference(self) -> None:
        result: dict = absence.verdict(ROW, '1.20.1', read(NOWHERE, EVERYWHERE), read(EVERYWHERE, EVERYWHERE))
        self.assertEqual(result['status'], 'pass')
        self.assertIsNone(proof_lane.control_problem(result['evidence']['control']))

    def test_verdict_should_fail_when_the_target_is_offered_on_the_gated_version(self) -> None:
        result: dict = absence.verdict(ROW, '1.20.1', read({**NOWHERE, 'guide': True}, EVERYWHERE), read(EVERYWHERE, EVERYWHERE))
        self.assertEqual(result['status'], 'fail')
        self.assertIn('offered on guide', result['evidence']['reason'])

    def test_verdict_should_refuse_a_probe_that_never_saw_the_target(self) -> None:
        result: dict = absence.verdict(ROW, '1.20.1', read(NOWHERE, EVERYWHERE), read({**EVERYWHERE, 'learn': False}, EVERYWHERE))
        self.assertEqual(result['status'], 'fail')
        self.assertFalse(result['evidence']['control']['setupOk'])
        self.assertEqual(absence.verdict(ROW, '1.20.1', read(NOWHERE, EVERYWHERE), None)['status'], 'fail')

    def test_verdict_should_refuse_a_missing_control_or_an_incomplete_read(self) -> None:
        self.assertIn('control adapt:golem/gatherer_core not offered on skillMenu',
                      absence.verdict(ROW, '1.20.1', read(NOWHERE, {**EVERYWHERE, 'skillMenu': False}), read(EVERYWHERE, EVERYWHERE))['evidence']['reason'])
        self.assertIn('incomplete', absence.verdict(ROW, '1.20.1', read({}, {}, ['skillMenu', 'learn', 'guide']), read(EVERYWHERE, EVERYWHERE))['evidence']['reason'])

    def test_evaluate_should_list_surfaces_whose_read_did_not_complete(self) -> None:
        snapshots: dict = {'skillMenu': {'complete': True, 'target': False, 'control': True}, 'learn': {'complete': False}}
        evaluation: dict = absence.evaluate(ROW, snapshots)
        self.assertEqual(evaluation['incomplete'], ['learn', 'guide'])
        self.assertEqual(evaluation['control'], {'skillMenu': True})


class ReadingTest(unittest.TestCase):
    def test_offered_should_read_native_card_ids_per_kind(self) -> None:
        self.assertTrue(absence.offered('skillMenu', ROW, 'control', {'adaptation:adapt:golem/gatherer_core'}))
        self.assertTrue(absence.offered('masterworkMenu', ROW, 'target', {'masterwork:when_learned:adapt:golem/sorter_core'}))
        mastery: dict = {**ROW, 'kind': 'mastery', 'target': 'adapt:golemancy/logistics'}
        self.assertFalse(absence.offered('masterworkMenu', mastery, 'target', {'masterwork:mastery:adapt:golemancy/logistics'}))
        self.assertTrue(absence.offered('masterworkMenu', mastery, 'target', {'masterwork:mastery:mastery:adapt:golemancy/logistics'}))
        self.assertTrue(absence.offered('guide', ROW, 'target', {'guide:page:sort'}))

    def test_printed_nodes_should_read_the_last_permission_list(self) -> None:
        text: str = 'Permissions: \nadapt.use.adapt.old\n[info] Permissions: \nadapt.use.adapt.golem.frost_frame\n'
        self.assertEqual(absence.printed_nodes(text), {'adapt.use.adapt.golem.frost_frame'})
        self.assertIsNone(absence.printed_nodes('nothing'))
        self.assertEqual(absence.permission_node('adapt:golem/copper_frame'), 'adapt.use.adapt.golem.copper_frame')


class PlanTest(unittest.TestCase):
    def test_plan_should_run_the_reference_first_then_gated_versions_newest_first(self) -> None:
        rows: dict[str, dict] = {'absent:a@1.20.1': ROW, 'absent:a@1.21.1': {**ROW, 'versions': ['1.21.1']}}
        sessions: list[dict] = lane.plan_sessions(['absent:a@1.20.1', 'absent:a@1.21.1', 'exploit:ST-1'], {}, rows)
        self.assertEqual([work['minecraft'] for work in sessions], ['26.1.2', '1.21.1', '1.20.1'])
        self.assertEqual(sessions[0]['exploits'], ['exploit:ST-1'])
        self.assertEqual(sessions[0]['references'], ['absent:a@1.20.1', 'absent:a@1.21.1'])
        self.assertEqual(sessions[2]['gated'], ['absent:a@1.20.1'])

    def test_owned_should_take_modded_absence_rows(self) -> None:
        rows: dict[str, dict] = absence.table()
        identifier: str = next(identifier for identifier in rows if absence.row_of(identifier, rows))
        self.assertTrue(lane.owned({'id': identifier, 'kind': 'mastery'}))
        self.assertTrue(lane.claimable({'id': identifier, 'kind': 'mastery'}))
        self.assertFalse(lane.claimable({'id': 'ui:a', 'kind': 'ui'}))


if __name__ == '__main__':
    unittest.main()
