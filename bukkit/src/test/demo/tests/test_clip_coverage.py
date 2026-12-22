import csv
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from clip_coverage import gameplay_id, verified_gameplay, write_coverage


class CoverageTest(unittest.TestCase):
    def test_order_and_slot_matter(self):
        self.assertEqual(gameplay_id('abilities-axes-stealth-2'), 'ability:axes-stealth:2')
        self.assertNotEqual(gameplay_id('abilities-axes-stealth-2'), gameplay_id('abilities-stealth-axes-2'))
        self.assertNotEqual(gameplay_id('abilities-axes-stealth-2'), gameplay_id('abilities-axes-stealth-1'))

    def test_alternates_do_not_inflate_coverage(self):
        self.assertEqual(gameplay_id('base-chronos-rewind-manual'), gameplay_id('base-chronos-rewind'))
        self.assertEqual(gameplay_id('upgrades-swords-witherblade#overcharge'), gameplay_id('upgrades-swords-witherblade'))

    def test_base_uses_legacy_content_id_while_upgrade_keeps_skill_id(self):
        self.assertEqual(gameplay_id('base-axes-chop'), 'base:adapt:axe/chop')
        self.assertEqual(gameplay_id('upgrades-axes-timberfall'), 'upgrade:adapt:axes/upgrade/timberfall')

    def test_alternate_views_share_the_display_name_and_one_row(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / 'coverage.tsv'
            key = gameplay_id('base-chronos-time_bottle')
            clip = dict(gameplay_id=key, ability_name='Time in a Bottle', passed=True, assertions=['PASS stored time'])
            views = [dict(clip, file=view + '.mp4') for view in ('spectator', 'actor')]
            write_coverage(path, {key: {'adaptations': ['adapt:chronos/time_bottle']}}, views, set())
            with path.open() as stream:
                row, = csv.DictReader(stream, delimiter='\t')
            self.assertEqual(row['name'], 'Time in a Bottle')
            self.assertEqual(row['videos'], 'actor.mp4 | spectator.mp4')

    def test_recorder_receipt_counts_without_a_truncated_flag(self):
        receipt = dict(gameplay_id='ability:agility-architect:1', passed=True, assertions=['PASS glass placed: matched'],
                       control=['FAIL glass placed: none'], clip=dict(fps=60, frames=360))
        self.assertTrue(verified_gameplay(receipt))
        self.assertFalse(verified_gameplay(dict(receipt, passed=False)))
        self.assertFalse(verified_gameplay(dict(receipt, gameplay_id='')))

    def test_excludes_failed_clips(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / 'coverage.tsv'
            catalog = {key: {'name': key} for key in ('done', 'retry', 'later')}
            clip = dict(gameplay_id='done', passed=True, assertions=['PASS take'], file='demo.mp4')
            clips = [clip, dict(clip, gameplay_id='retry', passed=False), dict(clip, gameplay_id='retry', assertions=[]),
                     dict(clip, gameplay_id='retry', assertions=['PASS trigger', 'FAIL result']),
                     dict(clip, gameplay_id='retry', assertions='PASS take')]
            write_coverage(path, catalog, clips, {'done', 'retry'})
            with path.open() as stream:
                rows = list(csv.DictReader(stream, delimiter='\t'))
            self.assertEqual([r['recording'] for r in rows], ['passed', 'pending', 'needs review'])
            self.assertEqual([r['videos'] for r in rows], ['demo.mp4', '', ''])
