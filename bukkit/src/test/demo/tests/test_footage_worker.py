import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import footage_worker


class SplitByStageTest(unittest.TestCase):
    def test_keeps_the_first_rows_stage_and_hands_back_the_rest(self) -> None:
        rows: list[dict] = [{'id': 'a', 'world': 'overworld'}, {'id': 'b', 'world': 'nether'}, {'id': 'c', 'world': 'overworld'}]
        stage, kept, other = footage_worker.split_by_stage(rows, lambda row: row['world'], None)
        self.assertEqual(stage, 'overworld')
        self.assertEqual([row['id'] for row in kept], ['a', 'c'])
        self.assertEqual([row['id'] for row in other], ['b'])

    def test_prefers_the_stage_the_lane_already_runs(self) -> None:
        rows: list[dict] = [{'id': 'a', 'world': 'overworld'}, {'id': 'b', 'world': 'nether'}]
        stage, kept, other = footage_worker.split_by_stage(rows, lambda row: row['world'], 'nether')
        self.assertEqual(stage, 'nether')
        self.assertEqual([row['id'] for row in kept], ['b'])
        self.assertEqual([row['id'] for row in other], ['a'])


if __name__ == '__main__':
    unittest.main()
