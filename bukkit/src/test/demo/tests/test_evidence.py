import sys
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[5]
sys.path.insert(0, str(ROOT / 'bukkit' / 'src' / 'test' / 'demo'))
import evidence

OUTCOME: tuple[dict, ...] = ({'probe': 'command', 'command': 'execute if block ~ ~ ~ minecraft:air', 'op': 'became', 'value': 'passed', 'text': 'block broke'},)
FIRED_ONLY: tuple[dict, ...] = ({'probe': 'fired', 'adaptation': 'adapt:agility/air_dash', 'op': 'changed', 'text': 'dash fired'},)
STATS_ONLY: tuple[dict, ...] = ({'probe': 'snapshot', 'path': ['stats', 'hits'], 'op': 'delta>=', 'value': 1, 'text': 'hit counted'},)


def sound(tick: int, name: str) -> dict:
    return {'type': 'sound', 'tick': tick, 'name': name, 'channelPlaying': True}


def particle(tick: int, name: str, rendered: bool) -> dict:
    return {'type': 'particle', 'tick': tick, 'name': name, 'rendered': rendered}


def check(events: list[dict], sound_name: str | None, particle_name: str | None, visual: str | None = None,
          checks: tuple[dict, ...] = OUTCOME) -> evidence.EvidenceResult:
    return evidence.check(events, 40, 100, sound_name, particle_name, visual, checks)


class EvidenceTest(unittest.TestCase):
    def test_passes_when_both_inside_window(self) -> None:
        self.assertTrue(check([sound(50, 'minecraft:a'), particle(60, 'cloud', True)], 'minecraft:a', 'cloud').ok)

    def test_evidence_ignores_events_outside_window(self) -> None:
        result = check([sound(10, 'minecraft:a'), particle(150, 'cloud', True)], 'minecraft:a', 'cloud')
        self.assertFalse(result.ok)
        self.assertFalse(result.sound_found)
        self.assertFalse(result.particle_found)

    def test_evidence_requires_rendered_particle(self) -> None:
        self.assertFalse(check([sound(50, 'minecraft:a'), particle(60, 'cloud', False)], 'minecraft:a', 'cloud').particle_found)

    def test_bare_expectations_match_namespaced_client_events(self) -> None:
        result = check([sound(50, 'minecraft:item.armor.equip_leather'), particle(60, 'minecraft:cloud', True)], 'item.armor.equip_leather', 'cloud')
        self.assertTrue(result.sound_found)
        self.assertTrue(result.particle_found)

    def test_other_namespace_does_not_match_bare_expectation(self) -> None:
        self.assertFalse(check([particle(60, 'custom:cloud', True)], None, 'cloud').particle_found)

    def test_near_miss_particle_names_do_not_match(self) -> None:
        self.assertFalse(check([particle(60, 'minecraft:cloud_x', True)], None, 'cloud').particle_found)
        self.assertFalse(check([particle(60, 'minecraft:soul_fire_flame', True)], None, 'flame').particle_found)

    def test_none_expectation_is_not_required(self) -> None:
        self.assertTrue(check([], None, None).ok)

    def test_detail_prints_na_for_missing_expectation(self) -> None:
        self.assertEqual(check([], None, 'cloud').detail, 'sound=n/a particle=False')
        self.assertEqual(check([sound(50, 'minecraft:a')], 'minecraft:a', None).detail, 'sound=True particle=n/a')
        self.assertEqual(check([], None, None).detail, 'sound=n/a particle=n/a')

    def test_visual_with_an_outcome_assertion_passes_without_events(self) -> None:
        result: evidence.EvidenceResult = check([], None, None, 'The actor lunges forward.')
        self.assertTrue(result.ok)
        self.assertEqual(result.detail, 'visual-only: The actor lunges forward.')

    def test_visual_alone_no_longer_passes(self) -> None:
        for checks in ((), FIRED_ONLY, STATS_ONLY):
            with self.subTest(checks=checks):
                result: evidence.EvidenceResult = check([sound(50, 'minecraft:a')], None, None, 'Blocks fall.', checks)
                self.assertFalse(result.ok)
                self.assertFalse(result.outcome_found)
                self.assertEqual(result.detail, 'visual-only: Blocks fall. no outcome assertion')

    def test_sound_and_particle_still_need_an_outcome_assertion(self) -> None:
        result: evidence.EvidenceResult = check([sound(50, 'minecraft:a'), particle(60, 'cloud', True)], 'minecraft:a', 'cloud', checks=FIRED_ONLY)
        self.assertFalse(result.ok)
        self.assertTrue(result.sound_found)
        self.assertTrue(result.particle_found)
        self.assertEqual(result.detail, 'sound=True particle=True no outcome assertion')

    def test_visual_does_not_replace_a_sound_or_particle_expectation(self) -> None:
        result: evidence.EvidenceResult = check([], 'minecraft:a', None, 'Blocks fall.')
        self.assertFalse(result.ok)
        self.assertEqual(result.detail, 'sound=False particle=n/a')
        result = check([], None, 'cloud', 'Blocks fall.')
        self.assertFalse(result.ok)
        self.assertEqual(result.detail, 'sound=n/a particle=False')

    def test_empty_visual_keeps_the_plain_detail(self) -> None:
        self.assertEqual(check([], None, None, '').detail, 'sound=n/a particle=n/a')


if __name__ == '__main__':
    unittest.main()
