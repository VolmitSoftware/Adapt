"""Unit tests of the real-client mutation input cases: the row marker, the control grants, the gesture check, the control
evidence and how the lane takes the ids.

    python3.14 -m unittest bukkit/src/test/client/ui/test_proof_mutation_inputs.py
"""
from __future__ import annotations

import sys
import unittest
from pathlib import Path

HERE: Path = Path(__file__).resolve().parent
for folder in (HERE, HERE.parent, HERE.parents[1] / 'demo'):
    sys.path.insert(0, str(folder))

import proof_cases  # noqa: E402
import proof_lane  # noqa: E402
import proof_mutation_inputs as pmi  # noqa: E402

PICKAXE: str = 'adapt:mutated/golemancy/adapt/pickaxe/signature/first'
TAMING: str = 'adapt:mutated/rift/adapt/taming/signature/second'


def check(text: str, probe: str, ok: bool, after: object) -> dict:
    return {'text': text, 'probe': probe, 'after': after, 'verdict': ('PASS ' if ok else 'FAIL ') + text}


class Rows(unittest.TestCase):
    def test_every_case_row_should_mark_one_input_click_and_hold_one_learn_grant(self) -> None:
        for identifier, spec in pmi.CASES.items():
            lead: str = identifier.split('/')[1]
            partner, slot = identifier.split('/')[3], identifier.split('/')[5]
            key: str = partner + '-' + str(('first', 'second', 'third').index(slot) + 1)
            _, body = proof_cases.scenario_body('demo:abilities/' + lead + '#' + key)
            self.assertIsNotNone(body, identifier)
            self.assertEqual(len(pmi.marked(body, spec.name)), 1, identifier)
            self.assertEqual(pmi.without_learn(body, pmi.learn_id(identifier))[1], 1, identifier)

    def test_without_learn_should_drop_only_the_ability_grant(self) -> None:
        body: dict = {'grants': ['adaptqa demo learn {actor} adapt:golemancy/upgrade/forgemaster 3',
                                 'adaptqa demo learn {actor} adapt:mutated/golemancy/adapt/pickaxe/first 3',
                                 'adaptqa demo trace {actor} adapt:mutated/golemancy/adapt/pickaxe/first']}
        dropped, count = pmi.without_learn(body, pmi.learn_id(PICKAXE))
        self.assertEqual(count, 1)
        self.assertEqual(dropped['grants'], [body['grants'][0], body['grants'][2]])

    def test_marked_should_find_only_click_beats_naming_the_input(self) -> None:
        body: dict = {'prelude': [{'verb': 'click', 'key': 'use'}], 'beats': [{'verb': 'wait'}, {'verb': 'click', 'key': 'use', 'input': 'sneakUse'}]}
        self.assertEqual(pmi.marked(body, 'sneakUse'), [('beats', 1)])
        self.assertEqual(pmi.marked(body, 'interaction'), [])


class Gesture(unittest.TestCase):
    def test_gesture_problem_should_name_a_missed_target_or_a_missing_sneak(self) -> None:
        node: pmi.Input = pmi.CASES[PICKAXE]
        wolf: pmi.Input = pmi.CASES[TAMING]
        self.assertEqual(pmi.gesture_problem(node, {'target': pmi.INTERACTION, 'sneaking': False}), '')
        self.assertIn('block.minecraft.stone', pmi.gesture_problem(node, {'target': 'block.minecraft.stone', 'sneaking': False}))
        self.assertEqual(pmi.gesture_problem(wolf, {'target': 'entity.minecraft.wolf', 'sneaking': True}), '')
        self.assertIn('not held', pmi.gesture_problem(wolf, {'target': 'entity.minecraft.wolf', 'sneaking': False}))
        self.assertIn('never reached', pmi.gesture_problem(wolf, None))

    def test_gesture_should_read_the_crosshair_entity_and_held_keys(self) -> None:
        class Adapter:
            def raw(self) -> dict:
                return {'player': {'target': {'type': 'ENTITY', 'entity': 'entity.minecraft.wolf'}, 'held': ['sneak']}}

        seen: dict = pmi.gesture(proof_cases.CaseContext(None, Adapter(), None, None, 'p', Path('.'), [], lambda line: None))  # type: ignore[arg-type]
        self.assertEqual((seen['target'], seen['sneaking']), ('entity.minecraft.wolf', True))


class Control(unittest.TestCase):
    def test_measured_should_compare_the_effect_assert_between_the_runs(self) -> None:
        learned: dict = {'checks': [check('fired', 'fired', True, 1), check('ingots home', 'command', True, 'contents: 1b')], 'gestureProblem': ''}
        without: dict = {'checks': [check('fired', 'fired', False, 0), check('ingots home', 'command', False, 'contents: 0b')], 'gestureProblem': ''}
        measured: dict = pmi.measured(learned, without)
        self.assertIsNone(proof_lane.control_problem(measured))
        self.assertEqual((measured['measure'], measured['positive'], measured['negative']), ('ingots home', 'contents: 1b', 'contents: 0b'))

    def test_measured_should_mark_the_setup_failed_when_a_run_missed_the_input(self) -> None:
        learned: dict = {'checks': [check('ingots home', 'command', True, 'contents: 1b')], 'gestureProblem': ''}
        without: dict = {'checks': [check('ingots home', 'command', False, 'contents: 0b')], 'gestureProblem': 'the crosshair was on stone'}
        self.assertEqual(proof_lane.control_problem(pmi.measured(learned, without)), proof_lane.SETUP_FAILED_REASON)

    def test_measured_should_refuse_a_control_that_reads_the_same(self) -> None:
        same: dict = {'checks': [check('ingots home', 'command', True, 'contents: 1b')], 'gestureProblem': ''}
        self.assertEqual(proof_lane.control_problem(pmi.measured(same, same)), proof_lane.NO_DIFFERENCE_REASON)


class ClientMarks(unittest.TestCase):
    """golemancy#pickaxe-2 reads the ore boxes the native client draws (bridge state marks, MarkProbe.java)."""

    SURVEY: str = 'adapt:mutated/golemancy/adapt/pickaxe/second'

    class Bridge:
        def __init__(self, raw: dict) -> None:
            self.raw: dict = raw

        def state(self) -> dict:
            import proof_bridge
            return proof_bridge.demo_state(self.raw)

        def command(self, operation: str, **values: object) -> dict:
            raise AssertionError('no bridge op expected, got ' + operation)

    def mark_asserts(self) -> tuple[dict, ...]:
        _, body = proof_cases.scenario_body('demo:abilities/golemancy#pickaxe-2')
        found: tuple[dict, ...] = tuple(item for item in body['assert'] if item['probe'] == 'client' and item['path'][0] == 'marks')
        self.assertEqual(len(found), 1)
        return found

    def run_take(self, seen: list[str]) -> dict:
        import assertions
        asserts: tuple[dict, ...] = self.mark_asserts()
        before: list[object] = assertions.capture(asserts, None, self.Bridge({'marks': {'seenSummary': []}}), 'actor', 'before')
        after: list[object] = assertions.capture(asserts, None, self.Bridge({'marks': {'seenSummary': seen}}), 'actor', 'after')
        verdict = assertions.judge(asserts, before, after)
        return {'ok': verdict.ok, 'gestureProblem': '',
                'checks': [{'text': item['text'], 'probe': item['probe'], 'after': end, 'verdict': line}
                           for item, end, line in zip(asserts, after, verdict.lines)]}

    def test_row_should_not_poll_server_block_displays(self) -> None:
        _, body = proof_cases.scenario_body('demo:abilities/golemancy#pickaxe-2')
        self.assertFalse([beat for beat in body['beats'] if 'block_display' in str(beat.get('text', ''))])

    def test_survey_boxes_should_pass_and_the_bare_breaker_control_should_not(self) -> None:
        learned: dict = self.run_take([self.SURVEY + ' BOX #5ae6eb'])
        without: dict = self.run_take([])
        self.assertTrue(learned['ok'])
        self.assertFalse(without['ok'])
        self.assertIsNone(proof_lane.control_problem(pmi.measured(learned, without)))

    def test_other_channels_marks_should_not_count(self) -> None:
        self.assertFalse(self.run_take(['adapt:pickaxe/quarry_sense BOX #5ae6eb'])['ok'])

    def test_a_bridge_without_the_probe_should_fail_the_assert(self) -> None:
        import assertions
        asserts: tuple[dict, ...] = self.mark_asserts()
        after: list[object] = assertions.capture(asserts, None, self.Bridge({}), 'actor', 'after')
        self.assertFalse(assertions.judge(asserts, after, after).ok)


class Lane(unittest.TestCase):
    def test_lane_entry_should_take_the_case_ids_whatever_the_ledger_harness(self) -> None:
        self.assertTrue(proof_lane.lane_entry({'id': PICKAXE, 'kind': 'mutation', 'harness': 'both'}))
        self.assertFalse(proof_lane.lane_entry({'id': 'adapt:mutated/golemancy/adapt/axes/signature/third', 'kind': 'mutation', 'harness': 'both'}))

    def test_case_ids_should_run_on_the_native_surface(self) -> None:
        entry: dict = {'id': TAMING, 'kind': 'mutation', 'harness': 'both', 'existing_scenario': 'demo:abilities/rift#taming-2'}
        self.assertEqual(proof_cases.surface(entry), 'native')


if __name__ == '__main__':
    unittest.main()
