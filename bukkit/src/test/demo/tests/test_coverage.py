import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[5]
sys.path.insert(0, str(ROOT / 'bukkit' / 'src' / 'test' / 'demo'))
import coverage
import ledger


class CoverageTest(unittest.TestCase):
    def test_the_page_lists_every_id_status_counts_and_links(self) -> None:
        with tempfile.TemporaryDirectory() as scratch:
            folder: Path = Path(scratch)
            book: ledger.Ledger = ledger.Ledger(folder / 'ledger.jsonl')
            book.sync([{'id': 'sword-slash', 'population': 'base', 'adaptation': 'Slash'}, {'id': 'axe-chop', 'population': 'base', 'adaptation': 'Chop'},
                       {'id': 'sword-chronos', 'population': 'ability', 'adaptation': 'Pair'}, {'id': 'bow-shot', 'population': 'base', 'adaptation': 'Shot'}])
            book.update('sword-slash', status='uploaded', assertion_result='ok', build_commit='abc1234', mc_client='26.1', mc_server='26.3',
                        finals=[{'path': str(folder / 'finals' / 'slash.webm'), 'r2_key': 'adapt-assets/demos/sword/slash.abc1234-pov.webm'}],
                        urls=['https://media.example.com/adapt-assets/demos/sword/slash.abc1234-pov.webm'])
            book.update('axe-chop', status='ready', finals=[{'path': str(folder / 'finals' / 'chop.webm'), 'r2_key': 'adapt-assets/demos/axe/chop.abc1234-pov.webm'}])
            book.update('sword-chronos', status='failed')
            out: Path = coverage.write(folder / 'ledger.jsonl', folder / 'site' / 'coverage.html')
            page: str = out.read_text()
            for id in ('sword-slash', 'axe-chop', 'sword-chronos', 'bow-shot'):
                self.assertIn(id, page)
            self.assertIn('pending 1', page)
            self.assertIn('ready 1 | failed 1 | uploaded 1'.replace('ready 1 | failed 1', 'failed 1 | ready 1'), page)
            self.assertIn('https://media.example.com/adapt-assets/demos/sword/slash.abc1234-pov.webm', page)
            self.assertIn('href="../finals/chop.webm"', page)
            self.assertIn('<td>untested</td>', page)
            self.assertIn('prefers-color-scheme:dark', page)

    def test_the_cli_writes_the_page(self) -> None:
        with tempfile.TemporaryDirectory() as scratch:
            folder: Path = Path(scratch)
            ledger.Ledger(folder / 'l.jsonl').sync([{'id': 'x1', 'population': 'ui'}])
            result: subprocess.CompletedProcess = subprocess.run(
                [sys.executable, str(ROOT / 'bukkit' / 'src' / 'test' / 'demo' / 'coverage.py'), '--ledger', str(folder / 'l.jsonl'), '--out', str(folder / 'c.html')],
                capture_output=True, text=True, check=False)
            self.assertEqual(result.returncode, 0, result.stderr)
            self.assertIn('x1', (folder / 'c.html').read_text())


if __name__ == '__main__':
    unittest.main()
