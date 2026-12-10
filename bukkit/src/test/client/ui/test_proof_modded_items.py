"""Unit tests of the modded lane's item ids: ownership, a case per ledger interaction, the guarded verdict and its control.

    python3.14 -m unittest bukkit/src/test/client/ui/test_proof_modded_items.py
"""
from __future__ import annotations

import json
import sys
import unittest
from pathlib import Path
from unittest import mock

HERE: Path = Path(__file__).resolve().parent
if str(HERE) not in sys.path:
    sys.path.insert(0, str(HERE))

import proof_lane  # noqa: E402
import proof_modded_items as items  # noqa: E402
import proof_modded_lane as lane  # noqa: E402

ENTRY: dict = {'id': 'adapt:mixed_splash#guard_place', 'kind': 'item-interaction', 'item': 'adapt:mixed_splash'}


class OwnershipTest(unittest.TestCase):
    def test_owned_should_take_mixed_splash_item_ids_only(self) -> None:
        self.assertTrue(items.owned(ENTRY))
        self.assertTrue(lane.owned(ENTRY))
        self.assertTrue(lane.claimable(ENTRY))
        self.assertFalse(items.owned({**ENTRY, 'item': 'adapt:crafting/backpack'}))
        self.assertFalse(items.owned({**ENTRY, 'kind': 'exploit'}))

    def test_every_mixed_splash_interaction_should_have_a_case(self) -> None:
        catalog: Path = proof_lane.items_path()
        if not catalog.is_file():
            self.skipTest('no items.json')
        document: object = json.loads(catalog.read_text())
        listed: list[dict] = document['items'] if isinstance(document, dict) else document  # type: ignore[index]
        mixed: dict = next(item for item in listed if item['id'] == items.MIXED)
        self.assertEqual({interaction['id'] for interaction in mixed['interactions']}, set(items.CASES))

    def test_plan_should_put_item_ids_on_the_26_1_2_session(self) -> None:
        sessions: list[dict] = lane.plan_sessions([ENTRY['id']], {ENTRY['id']: ENTRY}, {})
        self.assertEqual([(work['minecraft'], work['items']) for work in sessions], [('26.1.2', [ENTRY['id']])])


class GuardedTest(unittest.TestCase):
    def guarded(self, mixed: items.Run, vanilla: items.Run) -> dict:
        runs: list[items.Run] = [mixed, vanilla]
        context: mock.Mock = mock.Mock(history=[])
        with mock.patch.object(items, 'fresh'):
            return items.guarded(context, 'measure', lambda ctx, spec: runs.pop(0), 'minecraft:stone')

    def test_guarded_should_pass_when_only_the_stand_in_shows_the_effect(self) -> None:
        result: dict = self.guarded(items.Run(True, False, {}), items.Run(True, True, {}))
        self.assertEqual(result['status'], 'pass')
        self.assertIsNone(proof_lane.control_problem(result['evidence']['control']))

    def test_guarded_should_fail_when_the_item_shows_the_effect(self) -> None:
        result: dict = self.guarded(items.Run(True, True, {}), items.Run(True, True, {}))
        self.assertEqual(result['status'], 'fail')
        self.assertIn('Mixed Splash showed', result['evidence']['error'])

    def test_guarded_should_fail_when_the_stand_in_shows_nothing_or_setup_broke(self) -> None:
        self.assertIn('control', self.guarded(items.Run(True, False, {}), items.Run(True, False, {}))['evidence']['error'])
        self.assertIn('setup', self.guarded(items.Run(False, False, {}), items.Run(True, True, {}))['evidence']['error'])

    def test_stat_name_should_dot_the_namespace(self) -> None:
        self.assertEqual(items.stat_name(items.MIX), 'adapt.mixed_splash')
        self.assertEqual(items.item_id('minecraft:iron_sword[enchantments={sharpness:3}]'), 'minecraft:iron_sword')


if __name__ == '__main__':
    unittest.main()
