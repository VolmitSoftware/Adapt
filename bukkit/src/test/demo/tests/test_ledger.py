import json
import multiprocessing
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[5]
sys.path.insert(0, str(ROOT / 'bukkit' / 'src' / 'test' / 'demo'))
import ledger


def bump(path: str, count: int) -> None:
    book: ledger.Ledger = ledger.Ledger(Path(path))
    for _ in range(count):
        with book.locked():
            row: dict = book.rows()['a']
            book.append([{**row, 'attempts': row.get('attempts', 0) + 1}])


class LedgerTest(unittest.TestCase):
    def setUp(self) -> None:
        self.scratch: tempfile.TemporaryDirectory = tempfile.TemporaryDirectory()
        self.path: Path = Path(self.scratch.name) / 'ledger.jsonl'
        self.book: ledger.Ledger = ledger.Ledger(self.path)
        self.book.sync([{'id': 'a', 'population': 'base', 'lane_group': 'x', 'title': 'one'}, {'id': 'b', 'population': 'upgrade', 'lane_group': 'y', 'title': 'two'}])

    def tearDown(self) -> None:
        self.scratch.cleanup()

    def test_new_rows_start_pending(self) -> None:
        self.assertEqual(self.book.get('a')['status'], 'pending')
        self.assertIsNone(self.book.get('missing'))

    def test_the_last_line_for_an_id_wins(self) -> None:
        self.book.update('a', status='recording')
        self.book.update('a', status='passed', attempts=2)
        row: dict = self.book.rows()['a']
        self.assertEqual((row['status'], row['attempts']), ('passed', 2))
        self.assertEqual(len(self.path.read_text().splitlines()), 4)
        self.assertIn('updated', row)

    def test_update_rejects_unknown_ids_and_statuses(self) -> None:
        with self.assertRaises(KeyError):
            self.book.update('zzz', status='passed')
        with self.assertRaises(ValueError):
            self.book.update('a', status='done')

    def test_sync_keeps_state_and_replaces_generated_fields(self) -> None:
        self.book.update('a', status='passed', build_commit='abc1234', assertion_result='ok')
        self.book.sync([{'id': 'a', 'population': 'base', 'lane_group': 'z', 'title': 'renamed', 'status': 'pending'}, {'id': 'c', 'population': 'ui'}])
        row: dict = self.book.rows()['a']
        self.assertEqual((row['title'], row['lane_group'], row['status'], row['build_commit']), ('renamed', 'z', 'passed', 'abc1234'))
        self.assertEqual(set(self.book.rows()), {'a', 'b', 'c'})

    def test_sync_without_changes_appends_nothing(self) -> None:
        before: str = self.path.read_text()
        self.book.sync([{'id': 'a', 'population': 'base', 'lane_group': 'x', 'title': 'one'}])
        self.assertEqual(self.path.read_text(), before)

    def test_compaction_leaves_one_line_per_id(self) -> None:
        self.book.update('a', status='recording')
        self.book.update('a', status='failed', reason='black')
        self.book.compact()
        lines: list[str] = self.path.read_text().splitlines()
        self.assertEqual(sorted(json.loads(line)['id'] for line in lines), ['a', 'b'])
        self.assertEqual(self.book.get('a')['reason'], 'black')

    def test_next_pending_filters_by_population_and_lane_group(self) -> None:
        self.assertEqual(self.book.next_pending(None, None)['id'], 'a')
        self.assertEqual(self.book.next_pending('upgrade', None)['id'], 'b')
        self.assertIsNone(self.book.next_pending('upgrade', 'x'))
        self.book.update('a', status='passed')
        self.assertEqual(self.book.next_pending(None, None)['id'], 'b')

    def test_summary_counts_per_population_and_status(self) -> None:
        self.book.update('a', status='ready')
        self.assertEqual(self.book.summary(), {'base': {'ready': 1}, 'upgrade': {'pending': 1}})

    def test_the_lock_serializes_concurrent_writers(self) -> None:
        context = multiprocessing.get_context('spawn')
        workers: list = [context.Process(target=bump, args=(str(self.path), 15)) for _ in range(4)]
        for worker in workers:
            worker.start()
        for worker in workers:
            worker.join()
        self.assertEqual(self.book.get('a')['attempts'], 60)


if __name__ == '__main__':
    unittest.main()
