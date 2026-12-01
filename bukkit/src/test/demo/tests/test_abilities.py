import json
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

ROOT = Path(__file__).resolve().parents[5]
sys.path.insert(0, str(ROOT / 'bukkit' / 'src' / 'test' / 'demo'))
import footage
import footage_worker

FINISHED: dict = {'set': 'sparring', 'level': 3, 'world': 'minecraft:the_nether', 'grants': ['adaptqa demo mutate {actor} axes crafting'],
                  'beats': [{'verb': 'wait', 'ticks': 10}, {'verb': 'mark', 'name': 'trigger'}, {'verb': 'click', 'key': 'attack'}],
                  'assert': [{'probe': 'fired', 'adaptation': 'adapt:mutated/axes/adapt/crafting/first', 'op': 'changed', 'text': 'it lands'}],
                  'expect': {'visual': 'Knocks armor off.'}, 'maxTicks': 200}


ROW: dict = {'id': 'ability:axes-crafting:1', 'population': 'ability', 'skills': ['axes', 'crafting'],
             'adaptations': ['adapt:mutated/axes/adapt/crafting/first'], 'scenario': {'file': 'axes', 'entry': 'crafting-1'}}


class AbilityWorkerTest(unittest.TestCase):
    def test_worker_groups_abilities_by_ordered_pair_and_filters_by_lead(self) -> None:
        pending: dict = dict(ROW, status='pending', trial='passed')
        self.assertEqual('ability:axes-crafting', footage_worker.group_key(ROW))
        self.assertFalse(footage_worker.eligible(dict(ROW, status='pending'), {'ability'}, set()))
        self.assertTrue(footage_worker.eligible(pending, {'ability'}, {'axes'}))
        self.assertTrue(footage_worker.eligible(pending, {'ability'}, {'axes-crafting'}))
        self.assertFalse(footage_worker.eligible(pending, {'ability'}, {'crafting'}))


class AbilityShotsTest(unittest.TestCase):
    def setUp(self) -> None:
        self.scratch: tempfile.TemporaryDirectory = tempfile.TemporaryDirectory()
        self.scenarios: Path = Path(self.scratch.name)
        (self.scenarios / 'abilities').mkdir()
        self.row: dict = dict(ROW)
        self.patch = mock.patch.object(footage, 'SCENARIOS', self.scenarios)
        self.patch.start()

    def tearDown(self) -> None:
        self.patch.stop()
        self.scratch.cleanup()

    def write(self, body: dict) -> None:
        (self.scenarios / 'abilities' / 'axes.json').write_text(json.dumps({'crafting-1': body}))

    def test_a_finished_scenario_gives_one_pov_shot_on_its_world(self) -> None:
        self.write(FINISHED)
        shots: list[footage.Shot] = footage.shots_for(self.row)
        self.assertEqual(1, len(shots))
        self.assertEqual('minecraft:the_nether', shots[0].world)
        self.assertFalse(shots[0].observer)
        self.assertFalse(shots[0].entry.claim)
        self.assertEqual(footage.Stage('footage', 'minecraft:the_nether', ()), footage.stage_for(shots))

    def test_a_draft_is_never_recorded(self) -> None:
        self.write(dict(FINISHED, draft='add an effect assert'))
        self.assertEqual([], footage.shots_for(self.row))
        self.assertEqual('no scenario written yet', footage.missing_reason(self.row))

    def test_an_opponent_scenario_marks_its_row_for_the_opponent_lane(self) -> None:
        self.write(dict(FINISHED, opponent=True))
        self.assertEqual({self.row['id']}, footage.opponent_rows([dict(self.row, status='pending')]))

    def test_a_draft_can_be_tried_only_when_asked(self) -> None:
        self.write(dict(FINISHED, draft='unresolved'))
        with mock.patch.dict(footage.os.environ, {footage.TRY_DRAFTS_ENV: '1'}):
            self.assertEqual(1, len(footage.shots_for(self.row)))

    def test_a_scenario_without_the_trigger_mark_is_refused_with_the_reason(self) -> None:
        self.write(dict(FINISHED, beats=[{'verb': 'click', 'key': 'attack'}]))
        self.assertEqual([], footage.shots_for(self.row))
        self.assertIn('no trigger mark', footage.missing_reason(self.row))


if __name__ == '__main__':
    unittest.main()
