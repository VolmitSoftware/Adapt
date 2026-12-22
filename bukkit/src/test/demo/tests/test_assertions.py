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


class AttributeTest(unittest.TestCase):
    def test_scaled_result_does_not_scale_the_displayed_value(self):
        rcon = mock.Mock()
        probe = assertions.Probe(rcon, mock.Mock(), 'Alex', 'after')
        for scale in ('', ' 100'):
            check = dict(probe='command', command='attribute {actor} minecraft:attack_damage get' + scale)
            rcon.command.return_value = 'The value of attribute Attack Damage for entity Alex is 9.0'
            self.assertEqual(probe.read(check), rcon.command.return_value)
            for invalid in ('', 'No entity was found', 'The value of attribute Attack Damage for entity Alex is nan'):
                rcon.command.return_value = invalid
                with self.assertRaises(RuntimeError):
                    probe.read(check)

    def test_oil_needs_an_explicit_control_reading(self):
        key = 'adaptbuff:adapt/mutated/brewing/adapt/swords/signature/second_oil'
        cmd = 'attribute Alex minecraft:attack_damage modifier value get ' + key
        missing = 'Attribute Attack Damage for entity Alex has no modifier '
        present = 'The value of modifier ' + key + ' on attribute Attack Damage for entity Alex is 3.0'
        assertions.require_attribute_reply(cmd, missing + key)
        assertions.require_attribute_reply(cmd, present)
        for invalid in ('', missing + 'other', present.replace(key, 'other'), 'No entity was found'):
            with self.assertRaises(RuntimeError):
                assertions.require_attribute_reply(cmd, invalid)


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

    def test_a_forked_execute_cannot_wait_for_test_failed(self) -> None:
        forked: dict = {'probe': 'command', 'command': 'execute at {actor} if entity @e[tag=z,distance=..16]', 'op': 'became',
                        'pattern': 'Test failed'}
        self.assertIn('a failed test inside a forked execute replies with nothing, never "Test failed": '
                      'use "unless entity" and "Test passed"', assertions.problems(forked))
        self.assertEqual(assertions.problems(dict(forked, command='execute if entity @e[tag=z]')), [])
        self.assertEqual(assertions.problems(dict(forked, command='execute at {actor} unless entity @e[tag=z,distance=..16]',
                                                  pattern='Test passed')), [])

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

    def test_each_line_carries_its_op_and_both_readings(self) -> None:
        pair: tuple[dict, ...] = ({'probe': 'command', 'command': 'x', 'op': 'became', 'value': 'passed', 'text': 'log falls', 'at': 'trigger', 'control': True},
                                  {'probe': 'snapshot', 'path': ['a'], 'op': 'delta>=', 'value': 1, 'text': 'counter'})
        verdict: assertions.Verdict = assertions.judge(pair, ['Test failed\n', assertions.MISSING], ['Test passed\n', 2])
        self.assertEqual(verdict.records(), [
            {'line': 'PASS log falls: did not hold before, held after (Test failed -> Test passed)', 'ok': True, 'op': 'became',
             'before': 'Test failed', 'after': 'Test passed', 'at': 'trigger', 'control': True},
            {'line': 'PASS counter: delta 2 (0 -> 2)', 'ok': True, 'op': 'delta>=', 'before': None, 'after': 2}])
        self.assertEqual(verdict.lines, tuple(record['line'] for record in verdict.records()))
        json.dumps(verdict.records())

    def test_readings_must_line_up_with_the_checks(self) -> None:
        with self.assertRaises(ValueError):
            assertions.judge(({'probe': 'snapshot', 'path': ['a'], 'op': 'changed', 'text': 't'},), [1], [])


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

    def test_fired_reads_the_fire_count(self) -> None:
        rcon: FakeRcon = FakeRcon({'adaptqa demo fired-count Steve adapt:agility/air_dash': 'ADAPT_QA DEMO FIRED_COUNT adapt:agility/air_dash count=3 last=88'})
        found: list[object] = assertions.capture(({'probe': 'fired', 'adaptation': 'adapt:agility/air_dash'},), rcon, mock.MagicMock(), 'Steve', 'before')
        self.assertEqual(found, [3])

    def test_an_unexpected_fired_reply_fails_the_capture(self) -> None:
        rcon: FakeRcon = FakeRcon({'adaptqa demo fired-count Steve x': 'nope'})
        with self.assertRaisesRegex(RuntimeError, 'Unexpected fired-count reply for x: nope'):
            assertions.capture(({'probe': 'fired', 'adaptation': 'x'},), rcon, mock.MagicMock(), 'Steve', 'before')

    def test_a_world_changing_command_probe_is_never_sent(self) -> None:
        rcon: mock.MagicMock = mock.MagicMock()
        with self.assertRaisesRegex(ValueError, 'read-only, found fill'):
            assertions.capture(({'probe': 'command', 'command': 'execute at {actor} run fill ~ ~ ~ ~1 ~1 ~1 glass replace air'},), rcon, mock.MagicMock(), 'Steve', 'before')
        rcon.command.assert_not_called()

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

    def test_an_existing_entity_glow_cannot_be_counted_as_a_new_one(self) -> None:
        old = dict(channel='adapt:glow', kind='ENTITY', entityId=12, throughWalls=True, alpha=1, color='#ffaa00')
        other = dict(old, entityId=13, color='#ff5555')
        rule = dict(channel='adapt:glow', duringTake=True, colors=['#ffaa00'], entity=True)
        check = dict(probe='client', path=['seen', 'flag', 'glow'], op='delta>=', value=1, moddedOutlines=rule)
        bridge = mock.MagicMock(modded=True)
        bridge.state.return_value = dict(player={}, marks=dict(available=True, armed=False, drawing=[old, other]))
        start, = assertions.capture((check,), mock.Mock(), bridge, 'Alex', 'before')
        self.assertEqual(start, 1)
        bridge.state.return_value['marks'].update(armed=True, seen=[old, other, old])
        stop, = assertions.capture((check,), mock.Mock(), bridge, 'Alex', 'after')
        self.assertFalse(holds(check, start, stop))
        bridge.state.return_value['marks']['seen'].append(dict(other, color='#ffaa00'))
        stop, = assertions.capture((check,), mock.Mock(), bridge, 'Alex', 'after')
        self.assertTrue(holds(check, start, stop))

    def test_a_new_outline_requires_crossing_the_drawn_count(self) -> None:
        check = dict(probe='command', pattern='Test passed', moddedOutlines=dict(channel='scan', count=2))
        self.assertTrue(holds(dict(check, op='became'), 1, 2))
        self.assertFalse(holds(dict(check, op='became'), 2, 3))
        self.assertFalse(holds(dict(check, op='became'), assertions.UNREAD, 2))
        self.assertFalse(holds(dict(check, op='became'), 0, 1))
        self.assertTrue(holds(dict(check, op='steady'), 2, 3))
        self.assertFalse(holds(dict(check, op='steady'), 1, 3))
        self.assertTrue(holds(dict(check, op='became'), '', 'Test passed'))
        self.assertFalse(holds(dict(check, op='became'), 'Test passed', 'Test passed'))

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


PASSED: str = 'Test passed'
FAILED: str = 'Test failed'


class BecameSteadyTest(unittest.TestCase):
    def test_match_ignores_the_before_reading_and_became_does_not(self) -> None:
        check: dict = {'probe': 'command', 'command': 'execute if block ~ ~ ~ air', 'value': 'passed'}
        self.assertTrue(holds(check, PASSED, PASSED))
        self.assertFalse(holds({**check, 'op': 'became'}, PASSED, PASSED))
        self.assertTrue(holds({**check, 'op': 'became'}, FAILED, PASSED))
        self.assertFalse(holds({**check, 'op': 'became'}, FAILED, FAILED))
        self.assertFalse(holds({**check, 'op': 'became'}, PASSED, FAILED))

    def test_steady_needs_the_condition_before_and_after(self) -> None:
        check: dict = {'probe': 'command', 'command': 'execute if block ~ ~ ~ oak_log', 'op': 'steady', 'value': 'passed'}
        self.assertTrue(holds(check, PASSED, PASSED))
        self.assertFalse(holds(check, FAILED, PASSED))
        self.assertFalse(holds(check, PASSED, FAILED))

    def test_values_compare_by_equality_for_typed_probes(self) -> None:
        check: dict = {'probe': 'snapshot', 'path': ['onFire'], 'op': 'became', 'value': True}
        self.assertTrue(holds(check, False, True))
        self.assertTrue(holds(check, assertions.MISSING, True))
        self.assertFalse(holds(check, True, True))
        self.assertTrue(holds({'probe': 'client', 'path': ['level'], 'op': 'became', 'value': 3}, 2, 3.0))
        self.assertFalse(holds({'probe': 'client', 'path': ['level'], 'op': 'became', 'value': 3}, 2, 13))
        self.assertTrue(holds({'probe': 'client', 'path': ['screen'], 'op': 'steady', 'value': 'adapt'}, 'adapt', 'adapt'))

    def test_a_string_value_is_a_regex_over_a_list_reading(self) -> None:
        check: dict = {'probe': 'client', 'path': ['marks', 'seenSummary'], 'op': 'match', 'value': 'pickaxe/(signature/)?second (BOX|GHOST)'}
        self.assertTrue(holds(check, [], ['adapt:mutated/golemancy/adapt/pickaxe/second BOX #5ae6eb']))
        self.assertFalse(holds(check, [], ['adapt:pickaxe/quarry_sense BOX #5ae6eb']))

    def test_a_pattern_is_a_regex_for_any_probe(self) -> None:
        self.assertTrue(holds({'probe': 'snapshot', 'path': ['effects'], 'op': 'became', 'pattern': 'poison'}, '[]', '[minecraft:poison]'))

    def test_widget_presence_can_become(self) -> None:
        self.assertTrue(holds({'probe': 'ui', 'widget': 'w', 'op': 'became'}, False, True))
        self.assertFalse(holds({'probe': 'ui', 'widget': 'w', 'op': 'became'}, True, True))

    def test_the_detail_shows_both_readings(self) -> None:
        self.assertEqual(assertions.holds({'probe': 'command', 'op': 'became', 'value': 'passed'}, FAILED + '\n', PASSED),
                         (True, 'did not hold before, held after (Test failed -> Test passed)'))
        self.assertEqual(assertions.holds({'probe': 'command', 'op': 'steady', 'value': 'passed'}, PASSED, FAILED),
                         (False, 'held before, did not hold after (Test passed -> Test failed)'))

    def test_became_and_steady_need_a_value_or_pattern(self) -> None:
        self.assertIn('became needs a value or pattern', assertions.problems({'probe': 'snapshot', 'path': ['a'], 'op': 'became'}))
        self.assertIn('steady needs a value or pattern', assertions.problems({'probe': 'command', 'command': 'x', 'op': 'steady'}))
        self.assertEqual(assertions.problems({'probe': 'snapshot', 'path': ['a'], 'op': 'became', 'pattern': 'x'}), [])
        self.assertEqual(assertions.problems({'probe': 'ui', 'widget': 'w', 'op': 'became'}), [])


class ReadOnlyTest(unittest.TestCase):
    def test_world_changing_commands_are_rejected(self) -> None:
        for command, verb in (('fill ~ ~ ~ ~1 ~1 ~1 glass', 'fill'), ('execute at {actor} run clone ~ ~ ~ ~1 ~1 ~1 ~ ~5 ~', 'clone'),
                              ('/setblock ~ ~ ~ stone', 'setblock'), ('kill @e[type=zombie]', 'kill'), ('tp {actor} 0 0 0', 'tp'),
                              ('teleport {actor} 0 0 0', 'teleport'), ('give {actor} stone', 'give'), ('item replace entity {actor} weapon with stone', 'item'),
                              ('effect give {actor} speed', 'effect'), ('summon zombie', 'summon'), ('tag {actor} add x', 'tag add'),
                              ('execute as {actor} at @s run tag @s remove x', 'tag remove'), ('data modify storage adapt:demo x set value 1', 'data modify'),
                              ('scoreboard players set {actor} x 1', 'scoreboard set'), ('xp add {actor} 5', 'xp add'),
                              ('execute store result score {actor} x run data get entity {actor} Health', 'execute store'),
                              ('clear {actor} stone', 'clear'), ('adaptqa demo learn {actor} x', 'adaptqa demo learn'), ('adapt set {actor} x 1', 'adapt set'),
                              ('minecraft:kill @e[tag=x]', 'kill'), ('execute as {actor} run minecraft:tag @s add x', 'tag add')):
            with self.subTest(command=command):
                self.assertEqual(assertions.command_writes(command), verb)
                self.assertEqual(assertions.problems({'probe': 'command', 'command': command, 'value': 'x'}), ['command probe must be read-only, found ' + verb])

    def test_reads_are_allowed(self) -> None:
        for command in ('data get storage adapt:demo hopback', 'execute if data entity {opponent} active_effects[{id:"minecraft:poison"}]',
                        'scoreboard players get {actor} cth', 'clear {actor} minecraft:iron_nugget 0', 'experience query {actor} levels',
                        'execute at {actor} run attribute @e[limit=1] minecraft:max_health get', 'tag {actor} list',
                        'attribute {actor} minecraft:armor modifier value get adaptbuff:x', 'time query daytime',
                        'adaptqa demo count-blocks {actor} -2 0 -2 2 3 2 minecraft:stone', 'adaptqa demo entity @e[tag=x] health,fire',
                        'adaptqa demo fired-count {actor} adapt:x'):
            with self.subTest(command=command):
                self.assertEqual(assertions.command_writes(command), '')

    def test_at_and_control_are_validated(self) -> None:
        base: dict = {'probe': 'command', 'command': 'x', 'op': 'became', 'value': 'y'}
        self.assertEqual(assertions.problems({**base, 'at': 'trigger', 'control': True}), [])
        self.assertIn('at needs a mark name', assertions.problems({**base, 'at': ''}))
        self.assertIn('at needs a mark name', assertions.problems({**base, 'at': 3}))
        self.assertIn('control must be true or false', assertions.problems({**base, 'control': 'yes'}))


class OutcomeTest(unittest.TestCase):
    def test_only_world_changes_count_as_outcomes(self) -> None:
        self.assertTrue(assertions.outcome({'probe': 'command', 'command': 'x', 'op': 'became', 'value': 'y'}))
        self.assertTrue(assertions.outcome({'probe': 'snapshot', 'path': ['health'], 'op': 'delta<', 'value': 0}))
        self.assertTrue(assertions.outcome({'probe': 'client', 'path': ['pos'], 'op': 'changed'}))
        self.assertFalse(assertions.outcome({'probe': 'fired', 'adaptation': 'a', 'op': 'delta>=', 'value': 1}))
        self.assertFalse(assertions.outcome({'probe': 'snapshot', 'path': ['stats', 'hits'], 'op': 'delta>=', 'value': 1}))
        self.assertFalse(assertions.outcome({'probe': 'command', 'command': 'x', 'value': 'y'}))
        self.assertFalse(assertions.outcome({'probe': 'command', 'command': 'x', 'op': 'steady', 'value': 'y'}))


class HealthDeltaTest(unittest.TestCase):
    check = dict(probe='health', tag='rwHusk', op='delta<=', value=-2, since='impact', at='settled',
                 control=True, text='two delayed hits')

    @staticmethod
    def entity(uuid: str, health: float) -> str:
        return 'ADAPT_QA DEMO ENTITY count=1 ' + json.dumps([{'uuid': uuid, 'health': health}])

    def test_counts_only_damage_taken_after_impact(self) -> None:
        checks = (self.check,)
        rcon = mock.Mock()
        bridge = mock.Mock()
        reader = assertions.MarkReader(checks, rcon, bridge, 'Steve')
        before = assertions.capture(checks, rcon, bridge, 'Steve', 'before')
        after = assertions.capture(checks, rcon, bridge, 'Steve', 'after')
        rcon.command.assert_not_called()
        rcon.command.side_effect = [self.entity('one', 81.5), self.entity('one', 79.5)]
        reader.read('impact')
        reader.read('settled')
        self.assertEqual([mock.call('adaptqa demo entity @e[tag=rwHusk] health')] * 2, rcon.command.call_args_list)
        before = assertions.combine(before, reader.baselines)
        after = assertions.combine(after, reader.values)
        self.assertTrue(assertions.judge(checks, before, after).ok)
        self.assertFalse(assertions.control_verdict(checks, before, after).ok)
        self.assertTrue(assertions.control_verdict(checks, before, before).ok)
        self.assertFalse(assertions.judge(checks, before, before).ok)

    def test_cannot_compare_two_different_entities_or_a_missing_baseline(self) -> None:
        for first in (assertions.UNREAD, dict(uuid='other', health=100)):
            for verdict in (assertions.judge, assertions.control_verdict):
                self.assertFalse(verdict((self.check,), [first], [dict(uuid='mob', health=80)]).ok)

    def test_bad_replies_are_never_evidence_of_absence(self) -> None:
        rcon = mock.Mock()
        for reply in ('', 'ADAPT_QA DEMO ENTITY count=0 []', 'ADAPT_QA DEMO ENTITY count=2 [{},{}]',
                      'ADAPT_QA DEMO ENTITY count=1 [{}]', self.entity('a', float('nan'))):
            rcon.command.return_value = reply
            with self.assertRaises(RuntimeError):
                assertions.health_reading(rcon, 'rwHusk')

    def test_wrong_mark_order_and_duplicate_baselines_are_rejected(self) -> None:
        rcon = mock.Mock()
        rcon.command.return_value = self.entity('a', 100)
        reader = assertions.MarkReader((self.check,), rcon, mock.Mock(), 'Steve')
        with self.assertRaises(ValueError):
            reader.read('settled')
        reader.read('impact')
        with self.assertRaises(ValueError):
            reader.read('impact')

    def test_health_requires_a_single_tag_and_a_numeric_change(self) -> None:
        self.assertFalse(assertions.problems(self.check))
        for invalid in (dict(tag='x,limit=1'), dict(since='settled'), dict(since=''), dict(op='changed'),
                        dict(value=False), dict(tag=None), dict(value=float('inf'))):
            self.assertTrue(assertions.problems(dict(self.check, **invalid)))
        with self.assertRaises(ValueError):
            assertions.health_reading(mock.Mock(), 'x] health run setblock')


class MarkReaderTest(unittest.TestCase):
    CHECKS: tuple[dict, ...] = ({'probe': 'command', 'command': 'adaptqa demo entity {opponent} fire', 'op': 'became', 'pattern': 'fire [1-9]', 'at': 'trigger', 'text': 'set alight'},
                                {'probe': 'command', 'command': 'scoreboard players get {actor} x', 'op': 'changed', 'text': 'score moved'})

    def test_after_capture_leaves_mark_assertions_unread(self) -> None:
        rcon: mock.MagicMock = mock.MagicMock()
        rcon.command.return_value = 'reply'
        after: list[object] = assertions.capture(self.CHECKS, rcon, mock.MagicMock(), 'Steve', 'after', 'Alex')
        self.assertIs(after[0], assertions.UNREAD)
        self.assertEqual(after[1], 'reply')
        rcon.command.assert_called_once_with('scoreboard players get Steve x')

    def test_before_capture_reads_every_assertion(self) -> None:
        rcon: mock.MagicMock = mock.MagicMock()
        rcon.command.return_value = 'reply'
        self.assertEqual(assertions.capture(self.CHECKS, rcon, mock.MagicMock(), 'Steve', 'before', 'Alex'), ['reply', 'reply'])

    def test_the_mark_reading_replaces_the_after_reading(self) -> None:
        rcon: FakeRcon = FakeRcon({'adaptqa demo entity Alex fire': 'ADAPT_QA DEMO ENTITY fire 80'})
        reader: assertions.MarkReader = assertions.MarkReader(self.CHECKS, rcon, mock.MagicMock(), 'Steve', 'Alex')
        reader.read('approach')
        self.assertEqual(rcon.commands, [])
        reader.read('trigger')
        self.assertEqual(rcon.commands, ['adaptqa demo entity Alex fire'])
        self.assertEqual(reader.values[0], 'ADAPT_QA DEMO ENTITY fire 80')
        self.assertIs(reader.values[1], assertions.UNREAD)
        after: list[object] = assertions.combine([assertions.UNREAD, '2'], reader.values)
        verdict: assertions.Verdict = assertions.judge(self.CHECKS, ['ADAPT_QA DEMO ENTITY fire 0', '1'], after)
        self.assertTrue(verdict.ok)
        self.assertEqual(verdict.records()[0]['after'], 'ADAPT_QA DEMO ENTITY fire 80')

    def test_a_mark_that_never_ran_fails_its_assertion(self) -> None:
        verdict: assertions.Verdict = assertions.judge(self.CHECKS, ['fire 0', '1'], [assertions.UNREAD, '2'])
        self.assertFalse(verdict.ok)
        self.assertEqual(verdict.lines[0], 'FAIL set alight: mark trigger was never read')

    def test_a_snapshot_at_a_mark_uses_a_label_the_fixture_accepts(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            snapshot: Path = Path(tmp) / 'snap.json'
            snapshot.write_text(json.dumps({'health': 14}))
            rcon: FakeRcon = FakeRcon({'adaptqa demo snapshot Steve mark-hit_2': 'ADAPT_QA DEMO SNAPSHOT ' + str(snapshot)})
            reader: assertions.MarkReader = assertions.MarkReader(({'probe': 'snapshot', 'path': ['health'], 'op': 'delta<', 'value': 0, 'at': 'hit 2', 'text': 't'},),
                                                                  rcon, mock.MagicMock(), 'Steve')
            reader.read('hit 2')
        self.assertEqual(reader.values, [14])


class ImpactProofTest(unittest.TestCase):
    start = 'ADAPT_QA DEMO IMPACT hits=0 cause=NONE percent=0 original=0.0 modified=0.0 final=0.0'
    basic = 'ADAPT_QA DEMO IMPACT hits=1 cause=ENTITY_ATTACK percent=100 original=4.0 modified=4.0 final=3.9'
    marked = 'ADAPT_QA DEMO IMPACT hits=2 cause=ENTITY_ATTACK percent=175 original=4.0 modified=7.0 final=6.9'
    check = dict(probe='command',command='adaptqa demo impact',control=True,op='became',text='marked bite',
                 impactCauses=['ENTITY_ATTACK'],pattern='cause=ENTITY_ATTACK percent=175 ')

    def test_effect_requires_a_real_hit_in_both_takes(self):
        for end, effect in [(self.basic, False), (self.marked, True)]:
            self.assertEqual(assertions.judge((self.check,),[self.start],[end]).ok,effect)
            self.assertEqual(assertions.control_verdict((self.check,),[self.start],[end]).ok,not effect)

    def test_stale_missing_or_fire_damage_does_not_count_as_a_control(self):
        for end in [self.start, '', self.basic.replace('ENTITY_ATTACK','FIRE_TICK'),
                    self.basic.replace('3.9','nan'), self.basic.replace('3.9','0.0'),
                    self.basic.replace('3.9','?'), self.basic.replace('percent=100','percent=150'),
                    assertions.UNREAD]:
            self.assertFalse(assertions.control_verdict((self.check,),[self.start],[end]).ok,end)
        self.assertFalse(assertions.control_verdict((self.check,),[self.marked],[self.basic]).ok)
        self.assertFalse(assertions.judge((self.check,),[''],[self.marked]).ok)

    def test_only_a_real_projectile_can_be_the_unmarked_arrow(self):
        projectile = self.basic.replace('ENTITY_ATTACK','PROJECTILE')
        self.assertFalse(assertions.control_verdict((self.check,),[self.start],[projectile]).ok)
        shot = dict(self.check,impactCauses=['PROJECTILE','ENTITY_ATTACK'])
        self.assertTrue(assertions.control_verdict((shot,),[self.start],[projectile]).ok)
        self.assertFalse(assertions.problems(shot))
        for bad in [dict(impactCauses=[]),dict(impactCauses=['FIRE_TICK']),dict(control=False),dict(command='say hi')]:
            self.assertTrue(assertions.problems(dict(shot,**bad)))


class ControlTest(unittest.TestCase):
    CHECKS: tuple[dict, ...] = ({'probe': 'fired', 'adaptation': 'a', 'op': 'delta>=', 'value': 1, 'text': 'fired'},
                                {'probe': 'command', 'command': 'x', 'op': 'became', 'value': 'passed', 'control': True, 'text': 'block broke'},
                                {'probe': 'snapshot', 'path': ['health'], 'op': 'delta<', 'value': 0, 'control': True, 'text': 'took damage'})

    def test_the_control_passes_when_every_flagged_effect_is_absent(self) -> None:
        verdict: assertions.Verdict = assertions.control_verdict(self.CHECKS, [0, FAILED, 20], [5, FAILED, 20])
        self.assertTrue(verdict.ok)
        self.assertEqual(verdict.lines, ('PASS block broke: absent without the ability: did not hold before, did not hold after (Test failed -> Test failed)',
                                         'PASS took damage: absent without the ability: delta 0 (20 -> 20)'))
        self.assertTrue(all(record['control'] for record in verdict.records()))

    def test_one_effect_that_still_happens_fails_the_control(self) -> None:
        verdict: assertions.Verdict = assertions.control_verdict(self.CHECKS, [0, FAILED, 20], [0, FAILED, 14])
        self.assertFalse(verdict.ok)
        self.assertEqual(verdict.lines[1], 'FAIL took damage: held without the ability: delta -6 (20 -> 14)')

    def test_an_unread_mark_in_the_control_take_is_not_an_absence(self) -> None:
        checks: tuple[dict, ...] = ({**self.CHECKS[1], 'at': 'trigger'},)
        verdict: assertions.Verdict = assertions.control_verdict(checks, [FAILED], [assertions.UNREAD])
        self.assertFalse(verdict.ok)
        self.assertEqual(verdict.lines, ('FAIL block broke: mark trigger was never read in the control take',))

    def test_a_control_needs_a_flagged_assertion(self) -> None:
        verdict: assertions.Verdict = assertions.control_verdict(self.CHECKS[:1], [0], [0])
        self.assertFalse(verdict.ok)
        self.assertEqual(verdict.lines, ('no control assertion: a control take needs at least one',))


if __name__ == '__main__':
    unittest.main()
