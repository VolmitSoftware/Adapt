"""Routing and coverage of the race cases (proof_race.py) in the real-client lane."""
from __future__ import annotations

import re
import sys
import unittest
from pathlib import Path

HERE: Path = Path(__file__).resolve().parent
for folder in (HERE, HERE.parent, HERE.parents[1] / 'demo'):
    if str(folder) not in sys.path:
        sys.path.insert(0, str(folder))

import proof_lane  # noqa: E402
import proof_race  # noqa: E402
import proof_race_regions  # noqa: E402

SOURCES: Path = HERE.parents[1] / 'gameplay' / 'ledger-sources.mjs'


class RaceRoutingTest(unittest.TestCase):
    def test_race_entry_takes_kind_race_only(self) -> None:
        self.assertTrue(proof_race.race_entry({'id': 'race:cargo-double-use', 'kind': 'race', 'harness': 'real-client'}))
        self.assertFalse(proof_race.race_entry({'id': 'exploit:1b-03', 'kind': 'exploit', 'harness': 'mineflayer'}))

    def test_real_client_race_ids_are_lane_ids(self) -> None:
        self.assertTrue(proof_lane.lane_entry({'id': 'race:stop-cargo-open', 'kind': 'race', 'harness': 'real-client'}))

    def test_every_case_has_production_sources(self) -> None:
        listed: set[str] = set(re.findall(r"'(race:[a-z-]+)':", SOURCES.read_text()))
        self.assertEqual(proof_race_regions.case_ids(), listed)

    def test_folia_cases_replace_paper_cases_only(self) -> None:
        self.assertTrue(set(proof_race_regions.FOLIA_CASES) <= set(proof_race.CASES))
        self.assertFalse(set(proof_race_regions.CASES) & set(proof_race.CASES))


if __name__ == '__main__':
    unittest.main()
