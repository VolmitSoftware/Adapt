import json
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

ROOT: Path = Path(__file__).resolve().parents[5]
sys.path.insert(0, str(ROOT / 'bukkit' / 'src' / 'test' / 'demo'))
import assertions


def holds(assertion: dict, before: object, after: object) -> bool:
    return assertions.holds({'text': 'proof', **assertion}, before, after)[0]


class ProblemsTest(unittest.TestCase):
    def test_a_complete_assertion_has_no_problems(self) -> None:
        self.assertEqual(assertions.problems({'probe': 'snapshot', 'path': ['stats', 'a'], 'op': 'delta>=', 'value': 1}), [])
        self.assertEqual(assertions.problems({'probe': 'fired', 'adaptation': 'adapt:agility/air_dash', 'op': 'changed'}), [])
        self.assertEqual(assertions.problems({'probe': 'ui', 'widget': 'adapt.hud'}), [])
        self.assertEqual(assertions.problems({'probe': 'command', 'command': 'adaptqa x {actor}', 'value': 'ok'}), [])

    def test_unknown_probe_and_op_are_named(self) -> None:
        found: list[str] = assertions.problems({'probe': 'psychic', 'op': 'vibes'})
        self.assertIn('unknown probe psychic', found)
        self.assertIn('unknown op vibes', found)

    def test_missing_operands_are_named(self) -> None:
        self.assertIn('snapshot needs a path list', assertions.problems({'probe': 'snapshot', 'op': 'changed'}))
        self.assertIn('client needs a path list', assertions.problems({'probe': 'client', 'op': 'changed', 'path': 'player'}))
        self.assertIn('fired needs an adaptation id', assertions.problems({'probe': 'fired', 'op': 'changed'}))
        self.assertIn('command needs a command', assertions.problems({'probe': 'command'}))
        self.assertIn('delta>= needs a value', assertions.problems({'probe': 'snapshot', 'path': ['a'], 'op': 'delta>='}))
        self.assertIn('after== needs a value', assertions.problems({'probe': 'client', 'path': ['a'], 'op': 'after==', 'value': None}))


class WalkTest(unittest.TestCase):
    def test_keys_and_indexes_are_followed(self) -> None:
        document: dict = {'stats': {'dashes': 3}, 'items': [{'id': 'a'}, {'id': 'b'}]}
        self.assertEqual(assertions.walk(document, ['stats', 'dashes']), 3)
        self.assertEqual(assertions.walk(document, ['items', 1, 'id']), 'b')
        self.assertEqual(assertions.walk(document, ['items', -1, 'id']), 'b')

    def test_an_absent_step_is_missing_rather_than_none(self) -> None:
        document: dict = {'stats': {'dashes': None}, 'items': []}
        self.assertIsNone(assertions.walk(document, ['stats', 'dashes']))
        for path in (['nope'], ['stats', 'nope'], ['items', 0], ['stats', 'dashes', 'deeper'], ['items', 'x']):
            with self.subTest(path=path):
                self.assertIs(assertions.walk(document, path), assertions.MISSING)


class HoldsTest(unittest.TestCase):
    def test_delta_operators_compare_the_change(self) -> None:
        self.assertTrue(holds({'probe': 'snapshot', 'op': 'delta>=', 'value': 2}, 1, 3))
        self.assertFalse(holds({'probe': 'snapshot', 'op': 'delta>=', 'value': 3}, 1, 3))
        self.assertTrue(holds({'probe': 'snapshot', 'op': 'delta>', 'value': 1}, 1, 3))
        self.assertFalse(holds({'probe': 'snapshot', 'op': 'delta>', 'value': 2}, 1, 3))
        self.assertTrue(holds({'probe': 'snapshot', 'op': 'delta<=', 'value': -2}, 5, 3))
        self.assertTrue(holds({'probe': 'snapshot', 'op': 'delta<', 'value': 0}, 5, 3))
        self.assertFalse(holds({'probe': 'snapshot', 'op': 'delta<', 'value': 0}, 3, 3))

    def test_a_value_that_did_not_exist_before_counts_from_zero(self) -> None:
        self.assertTrue(holds({'probe': 'snapshot', 'op': 'delta>=', 'value': 1}, assertions.MISSING, 1))

    def test_delta_detail_shows_the_change(self) -> None:
        self.assertEqual(assertions.holds({'probe': 'snapshot', 'op': 'delta>=', 'value': 1}, 2, 5), (True, 'delta 3 (2 -> 5)'))

    def test_after_operators_compare_the_final_value(self) -> None:
        self.assertTrue(holds({'probe': 'client', 'op': 'after==', 'value': 4}, 0, 4))
        self.assertFalse(holds({'probe': 'client', 'op': 'after==', 'value': 4}, 4, 5))
        self.assertTrue(holds({'probe': 'client', 'op': 'after>=', 'value': 4}, 0, 4.5))
        self.assertTrue(holds({'probe': 'client', 'op': 'after<=', 'value': 4}, 0, 4))
        self.assertTrue(holds({'probe': 'client', 'op': 'after!=', 'value': 4}, 0, 5))

    def test_after_operators_compare_strings_only_for_equality(self) -> None:
        self.assertTrue(holds({'probe': 'client', 'op': 'after==', 'value': 'ON'}, 'OFF', 'ON'))
        self.assertTrue(holds({'probe': 'client', 'op': 'after!=', 'value': 'ON'}, 'ON', 'OFF'))
        self.assertFalse(holds({'probe': 'client', 'op': 'after>=', 'value': 'A'}, 'A', 'B'))

    def test_changed_compares_before_and_after(self) -> None:
        self.assertTrue(holds({'probe': 'fired', 'op': 'changed'}, 100, 160))
        self.assertFalse(holds({'probe': 'fired', 'op': 'changed'}, 100, 100))
        self.assertTrue(holds({'probe': 'snapshot', 'op': 'changed'}, assertions.MISSING, 'x'))

    def test_exists_holds_only_for_a_present_widget(self) -> None:
        self.assertTrue(holds({'probe': 'ui', 'widget': 'w'}, False, True))
        self.assertFalse(holds({'probe': 'ui', 'widget': 'w'}, False, False))

    def test_exists_holds_for_any_probe_whose_path_resolves(self) -> None:
        for probe in ('snapshot', 'client', 'ui'):
            with self.subTest(probe=probe):
                self.assertTrue(holds({'probe': probe, 'op': 'exists', 'path': ['a']}, assertions.MISSING, False))
                self.assertTrue(holds({'probe': probe, 'op': 'exists', 'path': ['a']}, assertions.MISSING, 0))
                self.assertFalse(holds({'probe': probe, 'op': 'exists', 'path': ['a']}, assertions.MISSING, assertions.MISSING))

    def test_default_ops_agree_between_problems_and_holds(self) -> None:
        self.assertEqual(assertions.default_op('ui'), 'exists')
        self.assertEqual(assertions.default_op('command'), 'match')
        self.assertEqual(assertions.problems({'probe': 'ui', 'widget': 'w'}), [])
        self.assertEqual(assertions.problems({'probe': 'command', 'command': 'x'}), [])
        self.assertEqual(assertions.problems({'probe': 'client', 'path': ['a']}), ['unknown op '])

    def test_a_ui_assertion_needs_a_path_or_widget(self) -> None:
        self.assertEqual(assertions.problems({'probe': 'ui'}), ['ui needs a path list, widget or widgetPrefix'])

    def test_match_searches_the_reply_with_a_regular_expression(self) -> None:
        self.assertTrue(holds({'probe': 'command', 'value': r'level \d+'}, '', 'Set Steve to level 5'))
        self.assertTrue(holds({'probe': 'command', 'op': 'match', 'pattern': 'level 5'}, '', 'Set Steve to level 5'))
        passed, detail = assertions.holds({'probe': 'command', 'value': 'level 9'}, '', 'Set Steve to level 5\n')
        self.assertFalse(passed)
        self.assertEqual(detail, 'no match in Set Steve to level 5')

    def test_a_value_missing_after_the_take_fails_every_comparison(self) -> None:
        for op in ('delta>=', 'delta<=', 'delta>', 'delta<', 'after==', 'after>=', 'after<=', 'after!='):
            with self.subTest(op=op):
                passed, detail = assertions.holds({'probe': 'snapshot', 'op': op, 'value': 0}, 1, assertions.MISSING)
                self.assertFalse(passed)
                self.assertEqual(detail, 'value missing after the take')

    def test_non_numeric_deltas_fail(self) -> None:
        passed, detail = assertions.holds({'probe': 'snapshot', 'op': 'delta>=', 'value': 1}, 'a', 'b')
        self.assertFalse(passed)
        self.assertEqual(detail, 'not numeric: a -> b')

    def test_booleans_count_as_zero_and_one(self) -> None:
        self.assertTrue(holds({'probe': 'client', 'op': 'delta>=', 'value': 1}, False, True))


class JudgeTest(unittest.TestCase):
    def test_without_assertions_a_take_cannot_pass(self) -> None:
        verdict: assertions.Verdict = assertions.judge((), [], [])
        self.assertFalse(verdict.ok)
        self.assertEqual(verdict.lines, ('no assertion: a take without one cannot pass',))

    def test_every_assertion_must_hold(self) -> None:
        pair: tuple[dict, ...] = ({'probe': 'snapshot', 'op': 'delta>=', 'value': 1, 'text': 'dash fires'},
                                  {'probe': 'client', 'op': 'after==', 'value': 'ON', 'text': 'toggle on'})
        passing: assertions.Verdict = assertions.judge(pair, [0, 'OFF'], [1, 'ON'])
        failing: assertions.Verdict = assertions.judge(pair, [0, 'OFF'], [0, 'ON'])
        self.assertTrue(passing.ok)
        self.assertEqual(passing.lines, ('PASS dash fires: delta 1 (0 -> 1)', 'PASS toggle on: after ON'))
        self.assertFalse(failing.ok)
        self.assertEqual(failing.lines[0], 'FAIL dash fires: delta 0 (0 -> 0)')
        self.assertTrue(failing.lines[1].startswith('PASS toggle on'))


class FakeRcon:
    def __init__(self, replies: dict[str, str]) -> None:
        self.replies: dict[str, str] = replies
        self.commands: list[str] = []

    def command(self, text: str) -> str:
        self.commands.append(text)
        return self.replies[text]


class CaptureTest(unittest.TestCase):
    def test_one_snapshot_serves_every_snapshot_assertion(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            snapshot: Path = Path(tmp) / 'snap.json'
            snapshot.write_text(json.dumps({'stats': {'a': 2, 'b': 5}}))
            rcon: FakeRcon = FakeRcon({'adaptqa demo snapshot Magic_Psycho before': 'ADAPT_QA DEMO SNAPSHOT ' + str(snapshot) + '\n'})
            found: list[object] = assertions.capture(({'probe': 'snapshot', 'path': ['stats', 'a']}, {'probe': 'snapshot', 'path': ['stats', 'b']},
                                                      {'probe': 'snapshot', 'path': ['stats', 'c']}), rcon, mock.MagicMock(), 'Magic_Psycho', 'before')
        self.assertEqual(found[:2], [2, 5])
        self.assertIs(found[2], assertions.MISSING)
        self.assertEqual(len(rcon.commands), 1)

    def test_an_unexpected_snapshot_reply_fails_the_capture(self) -> None:
        rcon: FakeRcon = FakeRcon({'adaptqa demo snapshot Steve after': 'Unknown command'})
        with self.assertRaisesRegex(RuntimeError, 'Unexpected snapshot reply: Unknown command'):
            assertions.capture(({'probe': 'snapshot', 'path': ['a']},), rcon, mock.MagicMock(), 'Steve', 'after')

    def test_fired_reads_the_cooldown_stamp(self) -> None:
        rcon: FakeRcon = FakeRcon({'adaptqa demo fired Steve adapt:agility/air_dash': 'ADAPT_QA DEMO FIRED adapt:agility/air_dash 1234'})
        found: list[object] = assertions.capture(({'probe': 'fired', 'adaptation': 'adapt:agility/air_dash'},), rcon, mock.MagicMock(), 'Steve', 'before')
        self.assertEqual(found, [1234])

    def test_an_unexpected_fired_reply_fails_the_capture(self) -> None:
        rcon: FakeRcon = FakeRcon({'adaptqa demo fired Steve x': 'nope'})
        with self.assertRaisesRegex(RuntimeError, 'Unexpected fired reply for x'):
            assertions.capture(({'probe': 'fired', 'adaptation': 'x'},), rcon, mock.MagicMock(), 'Steve', 'before')

    def test_client_state_is_read_once_through_the_bridge(self) -> None:
        bridge: mock.MagicMock = mock.MagicMock()
        bridge.state.return_value = {'player': 'Steve', 'ticks': 40}
        found: list[object] = assertions.capture(({'probe': 'client', 'path': ['ticks']}, {'probe': 'client', 'path': ['player']}, {'probe': 'client', 'path': ['x']}),
                                                 FakeRcon({}), bridge, 'Steve', 'before')
        self.assertEqual(found[:2], [40, 'Steve'])
        self.assertIs(found[2], assertions.MISSING)
        bridge.state.assert_called_once_with()

    def test_ui_probe_reports_widget_presence_and_paths(self) -> None:
        bridge: mock.MagicMock = mock.MagicMock()
        bridge.command.return_value = {'ui': {'screen': 'adapt', 'widgets': [{'id': 'adapt.skill.agility'}, {'id': 'adapt.hud'}]}}
        found: list[object] = assertions.capture(({'probe': 'ui', 'widget': 'adapt.hud'}, {'probe': 'ui', 'widgetPrefix': 'adapt.skill.'},
                                                  {'probe': 'ui', 'widget': 'adapt.none'}, {'probe': 'ui', 'path': ['screen']}), FakeRcon({}), bridge, 'Steve', 'after')
        self.assertEqual(found, [True, True, False, 'adapt'])
        bridge.command.assert_called_once_with('ui')

    def test_a_ui_probe_without_a_tree_finds_nothing(self) -> None:
        bridge: mock.MagicMock = mock.MagicMock()
        bridge.command.return_value = {'ui': None}
        self.assertEqual(assertions.capture(({'probe': 'ui', 'widget': 'w'},), FakeRcon({}), bridge, 'Steve', 'after'), [False])

    def test_a_command_probe_checks_the_named_opponent(self) -> None:
        command = 'execute at {actor} run data get entity {opponent} Health'
        probes = ({'probe': 'command', 'command': command},)
        rcon = mock.MagicMock()
        assertions.capture(probes, rcon, mock.MagicMock(), 'Steve', 'after', 'Alex')
        rcon.command.assert_called_once_with('execute at Steve run data get entity Alex Health')
        with self.assertRaises(ValueError):
            assertions.capture(probes, rcon, mock.MagicMock(), 'Steve', 'after')

    def test_a_command_probe_substitutes_the_actor_and_returns_the_reply(self) -> None:
        rcon: FakeRcon = FakeRcon({'adapt level Steve agility': 'level 5'})
        self.assertEqual(assertions.capture(({'probe': 'command', 'command': 'adapt level {actor} agility'},), rcon, mock.MagicMock(), 'Steve', 'before'), ['level 5'])


class OutlineTest(unittest.TestCase):
    def test_only_the_requested_visible_block_is_counted(self):
        mark = dict(channel='adapt:mutated/pickaxe/adapt/discovery/signature/first', kind='BOX',
                    throughWalls=True, alpha=0.18, durationTicks=480, bounds=[7, -37, 16, 8, -36, 17])
        state = dict(player=dict(x=10.5, y=-37.8, z=20.5), marks=dict(available=True, drawing=[
            mark, mark, dict(mark, channel='adapt:pickaxe/quarry_sense'), dict(mark, throughWalls=False),
            dict(mark, bounds=[8, -37, 16, 9, -36, 17])]))
        rule = dict(channel='adapt:mutated/pickaxe/adapt/discovery/first', offset=[-3, 1, -4])
        self.assertEqual(assertions.outline_count(state, rule), 1)
        self.assertEqual(assertions.outline_count(state, dict(rule, minTicks=481)), 0)
        state['marks'].update(drawing=[], seen=[mark])
        self.assertEqual(assertions.outline_count(state, rule), 0)

    def test_the_take_baseline_precedes_arming_the_recorder(self):
        bridge = mock.MagicMock(modded=True)
        check = dict(probe='command', moddedOutlines=dict(channel='lava', duringTake=True))
        self.assertEqual(assertions.capture((check,), mock.Mock(), bridge, 'Alex', 'before'), [0])
        bridge.state.assert_not_called()

    def test_recorded_crossing_requires_its_own_line_spanning_both_banks(self):
        line = dict(channel='lava', key='crossing', kind='LINE', throughWalls=True, alpha=1,
                    bounds=[0, 3, 0, 6, 3, 0])
        state = dict(player={}, marks=dict(available=True, armed=True, drawing=[], seen=[
            line, line, dict(line, key='other', bounds=[0, 3, 0, 8, 3, 0]),
            dict(line, bounds=[0, 3, 0, 5, 3, 0])]))
        rule = dict(channel='lava', duringTake=True, lineKey='crossing', minLength=6)
        self.assertEqual(assertions.outline_count(state, rule), 1)
        self.assertEqual(assertions.outline_count(state, dict(rule, minLength=7)), 0)
        state['marks']['armed'] = False
        with self.assertRaisesRegex(RuntimeError, 'not armed'):
            assertions.outline_count(state, rule)

    def test_local_bearings_require_visible_distinct_named_lines(self):
        line = dict(channel='bearing', key='A', kind='LINE', throughWalls=False, alpha=1,
                    bounds=[0, 0, 0, 3, 0, 0], color='gold')
        state = dict(player={}, marks=dict(available=True, drawing=[
            line, line, dict(line, key='B', bounds=[0, 0, 0, 0, 0, 3]),
            dict(line, key='', bounds=[0, 0, 0, 0, 0, -3])]))
        rule = dict(channel='bearing', linePrefix='', minLength=2, colors=['gold'], throughWalls=False)
        self.assertEqual(assertions.outline_count(state, rule), 2)
        self.assertEqual(assertions.outline_count(state, dict(rule, linePrefix='A')), 1)
        self.assertEqual(assertions.outline_count(state, dict(rule, colors=['green'])), 0)
        self.assertEqual(assertions.outline_count(state, dict(rule, throughWalls=True)), 0)

    def test_a_second_chest_does_not_substitute_for_ore(self):
        chest = dict(channel='ember', kind='BOX', throughWalls=True, alpha=1,
                     bounds=[1, 1, 1, 2, 2, 2], color='gold')
        second = dict(chest, bounds=[2, 1, 1, 3, 2, 2])
        state = dict(player={}, marks=dict(available=True, drawing=[chest, second]))
        rule = dict(channel='ember', colors=['gold', 'rust'])
        self.assertEqual(assertions.outline_count(state, rule), 0)
        second['color'] = 'rust'
        self.assertEqual(assertions.outline_count(state, rule), 2)

    def test_a_plain_client_still_checks_the_display(self):
        probe = dict(probe='command', command='execute if entity @e[tag=adapt_viewer_display]',
                     value='Test passed', moddedOutlines=dict(channel='test', count=4))
        rcon = mock.MagicMock()
        rcon.command.return_value = 'Test passed'
        result = assertions.capture((probe,), rcon, mock.Mock(modded=False), 'Steve', 'after')
        self.assertTrue(assertions.holds(probe, None, result[0])[0])
        self.assertFalse(assertions.holds(probe, None, 3)[0])
        self.assertTrue(assertions.holds(probe, None, 4)[0])


    def test_entity_outline_requires_a_live_mark_from_the_matching_skill(self):
        mark = dict(channel='blocking-guarded-instinct', kind='ENTITY', throughWalls=True,
                    entityId=17, durationTicks=200, alpha=1)
        rule = dict(channel=mark['channel'], entity=True)
        state = dict(player={}, marks=dict(available=True, drawing=[
            mark, mark, dict(mark, entityId=18, alpha=0), dict(mark, entityId=19, channel='another'),
            dict(mark, entityId=-1), dict(mark, entityId=20, throughWalls=False)]))
        self.assertEqual(assertions.outline_count(state, rule), 1)
        state['marks'].update(drawing=[], seen=[mark])
        self.assertEqual(assertions.outline_count(state, rule), 0)


if __name__ == '__main__':
    unittest.main()
