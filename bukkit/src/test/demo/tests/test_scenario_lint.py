import math
import subprocess
import sys
import unittest
from pathlib import Path

ROOT: Path = Path(__file__).resolve().parents[5]
DEMO: Path = ROOT / 'bukkit' / 'src' / 'test' / 'demo'
sys.path.insert(0, str(DEMO))
import scenario_lint

SUBJECT: list[float] = [0.5, 1.0, -3.5]


def clean() -> dict:
    return {
        'set': 'arena',
        'start': [0.5, 0, 0.5, 180, 0],
        'level': 3,
        'subject': {'point': SUBJECT},
        'control': {'expect': 'absent'},
        'grants': ['adaptqa demo learn {actor} adapt:test 3'],
        'prelude': [{'verb': 'look', 'yaw': 180, 'pitch': 10, 'style': 'instant'}],
        'beats': [
            {'verb': 'idle', 'ticks': 6},
            {'verb': 'approach', 'to': [0.5, 0, -3.5], 'stop': 1.5, 'face': SUBJECT},
            {'verb': 'lookAt', 'offset': [1.5, 0.5, -3.5]},
            {'verb': 'press', 'hold': ['use'], 'ticks': 12},
            {'verb': 'click', 'key': 'attack'},
            {'verb': 'mark', 'name': 'trigger'},
            {'verb': 'watch', 'at': SUBJECT, 'ticks': 4},
            {'verb': 'mark', 'name': 'result'},
            {'verb': 'idle', 'ticks': 20},
            {'verb': 'mark', 'name': 'settled'},
        ],
        'assert': [{'probe': 'command', 'command': 'adaptqa demo count-blocks {actor} 0 0 -4 1 1 -3 minecraft:air',
                    'op': 'became', 'value': 'Found 2', 'control': True, 'text': 'the block breaks'}],
    }


def clean_ui() -> dict:
    return {
        'set': 'arena',
        'beats': [
            {'verb': 'keybind', 'name': 'key.adapt.open'},
            {'verb': 'point', 'x': 100, 'y': 100},
            {'verb': 'mouse', 'action': 'click'},
            {'verb': 'window', 'action': 'click', 'slot': 1},
            {'verb': 'window', 'action': 'click', 'slot': 2},
            {'verb': 'mark', 'name': 'result'},
            {'verb': 'point', 'x': 140, 'y': 96},
            {'verb': 'point', 'x': 132, 'y': 104, 'ticks': 14},
            {'verb': 'mark', 'name': 'settled'},
        ],
        'assert': [{'probe': 'ui', 'path': ['screen'], 'op': 'became', 'value': 'skills', 'text': 'the page opens'}],
    }


def lint(entry: dict, population: str = 'ability', key: str = 'test:entry') -> list:
    return scenario_lint.lint(entry, population, key, skill='' if population == 'ui' else 'axes', source='tests/entry.json')


def rules(entry: dict, population: str = 'ability', severity: str = 'error') -> set[str]:
    return {problem.rule for problem in lint(entry, population) if problem.severity == severity}


def with_beats(beats: list[dict], **fields: object) -> dict:
    entry: dict = clean()
    entry['beats'] = beats
    entry.update(fields)
    return entry


class CleanEntryTest(unittest.TestCase):
    def test_clean_ability_entry_has_no_problems(self) -> None:
        self.assertEqual([], lint(clean()))

    def test_clean_ui_entry_has_no_problems(self) -> None:
        self.assertEqual([], lint(clean_ui(), 'ui', 'ui:test'))

    def test_skipped_entry_is_not_linted(self) -> None:
        self.assertEqual([], lint({'skip': 'needs a modded adapter'}, 'base', 'x'))


class L1Test(unittest.TestCase):
    def test_instant_look_in_beats_fails(self) -> None:
        entry: dict = clean()
        entry['beats'].insert(3, {'verb': 'look', 'yaw': 90, 'pitch': 0, 'style': 'instant'})
        self.assertIn('L1', rules(entry))

    def test_zero_tick_look_in_beats_fails(self) -> None:
        entry: dict = clean()
        entry['beats'].insert(3, {'verb': 'look', 'yaw': 90, 'pitch': 0, 'ticks': 0})
        self.assertIn('L1', rules(entry))

    def test_timed_turn_is_a_minimum_and_never_too_fast(self) -> None:
        entry: dict = clean()
        entry['beats'].insert(3, {'verb': 'look', 'yaw': 0, 'pitch': 0, 'ticks': 2})
        self.assertNotIn('L1', rules(entry))

    def test_large_bridge_planned_turn_passes(self) -> None:
        entry: dict = clean()
        entry['beats'].insert(3, {'verb': 'look', 'yaw': 20, 'pitch': 0})
        self.assertNotIn('L1', rules(entry))


class TurnEstimateTest(unittest.TestCase):
    def test_turn_estimate_grows_with_amplitude_and_shrinks_with_target_size(self) -> None:
        small: int = scenario_lint.beat_runner.planned_turn_ticks(5.0, 4.0)
        medium: int = scenario_lint.beat_runner.planned_turn_ticks(70.0, 4.0)
        large: int = scenario_lint.beat_runner.planned_turn_ticks(170.0, 4.0)
        self.assertTrue(3 <= small <= 6, small)
        self.assertLess(small, medium)
        self.assertLess(medium, large)
        self.assertLessEqual(large, scenario_lint.beat_runner.WORST_TURN_TICKS)
        self.assertGreater(scenario_lint.beat_runner.planned_turn_ticks(70.0, 1.0), medium)

    def test_look_at_costs_one_planned_turn_with_no_corrective_follow_up(self) -> None:
        look: dict = with_beats([{'verb': 'look', 'yaw': 120, 'pitch': 0}])
        look_at: dict = with_beats([{'verb': 'lookAt', 'offset': [-2.098, 1.62, -1.0]}])
        self.assertEqual(scenario_lint.walk(look).total, scenario_lint.walk(look_at).total)

    def test_slow_timed_turn_and_prelude_instant_pass(self) -> None:
        entry: dict = clean()
        entry['beats'].insert(3, {'verb': 'look', 'yaw': 150, 'pitch': 10, 'ticks': 8})
        self.assertNotIn('L1', rules(entry))


class WindowEstimateTest(unittest.TestCase):
    def test_hover_reduces_only_the_next_reach_to_the_same_slot(self) -> None:
        def time_to_click(slot: int, between: list[dict]) -> int:
            steps = [{'verb': 'window', 'action': 'hover', 'slot': 0}, *between,
                     {'verb': 'window', 'action': 'click', 'slot': slot}]
            last = scenario_lint.walk(with_beats(steps)).beats[-1]
            return last.end - last.start

        self.assertLess(time_to_click(0, [{'verb': 'idle', 'ticks': 4}]), time_to_click(1, []))
        self.assertEqual(time_to_click(0, [{'verb': 'window', 'action': 'close'}]), time_to_click(1, []))

    def test_list_and_close_do_not_include_pointer_travel(self) -> None:
        steps = [{'verb': 'window', 'action': action} for action in ('list', 'close')]
        self.assertEqual(2, scenario_lint.walk(with_beats(steps)).total)

    def test_clicks_pay_for_cursor_and_bridge_and_hovers_pay_for_reading(self) -> None:
        for action in ('click', 'drop', 'shift', 'button'):
            beat = {'verb': 'window', 'action': action, 'slot': 1, 'pause': 4}
            duration = scenario_lint.walk(with_beats([beat])).total
            self.assertEqual(scenario_lint.UI_CLICK_TICKS + 3, duration)
            self.assertLess(duration, scenario_lint.beat_runner.window_budget(beat))
        hover = {'verb': 'window', 'action': 'hover', 'slot': 1}
        self.assertEqual(scenario_lint.UI_REACH_TICKS + 12, scenario_lint.walk(with_beats([hover])).total)


class L2Test(unittest.TestCase):
    def test_static_view_fails(self) -> None:
        entry: dict = with_beats([{'verb': 'click', 'key': 'use'}, {'verb': 'mark', 'name': 'trigger'}, {'verb': 'press', 'hold': ['use'], 'ticks': 10}, {'verb': 'tap', 'key': 'attack', 'ticks': 10}])
        self.assertIn('L2', rules(entry))

    def test_glance_counts_as_two_moves(self) -> None:
        entry: dict = with_beats([{'verb': 'glance', 'yaw': 150, 'pitch': 5}, {'verb': 'click', 'key': 'use'}, {'verb': 'mark', 'name': 'trigger'}])
        self.assertNotIn('L2', rules(entry))


class L3Test(unittest.TestCase):
    def steep(self) -> dict:
        entry: dict = clean()
        entry['prelude'] = [{'verb': 'look', 'yaw': 180, 'pitch': 60, 'style': 'instant'}]
        entry['beats'] = [{'verb': 'click', 'key': 'use'}, {'verb': 'look', 'yaw': 170, 'pitch': 58}, {'verb': 'mark', 'name': 'trigger'}, {'verb': 'look', 'yaw': 175, 'pitch': 62}]
        return entry

    def test_held_steep_pitch_fails(self) -> None:
        self.assertIn('L3', rules(self.steep()))

    def test_steep_pitch_followed_by_a_raise_passes(self) -> None:
        entry: dict = self.steep()
        entry['beats'].append({'verb': 'look', 'yaw': 175, 'pitch': 20})
        self.assertNotIn('L3', rules(entry))

    def test_downward_reason_exempts(self) -> None:
        entry: dict = self.steep()
        entry['downward'] = 'tilling the soil underfoot'
        self.assertNotIn('L3', rules(entry))

    def test_pursuit_after_a_steep_aim_is_relief(self) -> None:
        entry: dict = self.steep()
        entry['beats'].append({'verb': 'watch', 'target': 'tag:mob', 'ticks': 30})
        self.assertNotIn('L3', rules(entry))

    def test_steep_look_at_after_free_movement_is_judged(self) -> None:
        entry: dict = with_beats([{'verb': 'keys', 'hold': ['forward'], 'ticks': 10}, {'verb': 'lookAt', 'offset': [0.5, -1, -0.5]},
                                  {'verb': 'click', 'key': 'use'}, {'verb': 'mark', 'name': 'trigger'}, {'verb': 'idle', 'ticks': 20}])
        self.assertIn('L3', rules(entry))


class L4Test(unittest.TestCase):
    def test_long_leading_wait_fails(self) -> None:
        entry: dict = clean()
        entry['beats'][0] = {'verb': 'wait', 'ticks': 11}
        self.assertIn('L4', rules(entry))

    def test_long_prelude_wait_fails(self) -> None:
        entry: dict = clean()
        entry['prelude'].append({'verb': 'wait', 'ticks': 31})
        self.assertIn('L4', rules(entry))

    def test_short_waits_pass(self) -> None:
        entry: dict = clean()
        entry['beats'][0] = {'verb': 'wait', 'ticks': 10}
        entry['prelude'].append({'verb': 'wait', 'ticks': 30})
        self.assertNotIn('L4', rules(entry))


class L5Test(unittest.TestCase):
    def test_long_single_wait_fails(self) -> None:
        entry: dict = clean()
        entry['beats'].insert(4, {'verb': 'wait', 'ticks': 51})
        self.assertIn('L5', rules(entry))

    def test_long_tail_after_trigger_fails(self) -> None:
        entry: dict = clean()
        entry['beats'] += [{'verb': 'glance', 'yaw': 150, 'pitch': 0}, {'verb': 'track', 'target': 'opponent', 'ticks': 30}]
        self.assertIn('L5', rules(entry))

    def test_tail_counts_the_closing_settle_and_the_watch_turn(self) -> None:
        entry: dict = clean()
        entry['beats'][-2] = {'verb': 'watch', 'at': SUBJECT, 'ticks': 45}
        entry['beats'].append({'verb': 'idle', 'ticks': 10})
        self.assertIn('L5', rules(entry))

    def test_long_wait_reason_turns_it_into_review(self) -> None:
        entry: dict = clean()
        entry['beats'].insert(4, {'verb': 'wait', 'ticks': 51})
        entry['longWait'] = 'the crop needs time to grow'
        self.assertNotIn('L5', rules(entry))
        self.assertIn('L5', rules(entry, severity='review'))


class L6Test(unittest.TestCase):
    def test_mostly_idle_take_fails(self) -> None:
        entry: dict = clean()
        entry['beats'][-2] = {'verb': 'idle', 'ticks': 45}
        entry['beats'][4:4] = [{'verb': 'idle', 'ticks': 40}, {'verb': 'idle', 'ticks': 40}]
        self.assertIn('L6', rules(entry))

    def test_a_watch_hold_drifts_and_is_not_idle(self) -> None:
        entry: dict = clean()
        entry['beats'][-2] = {'verb': 'watch', 'at': SUBJECT, 'ticks': 45}
        entry['beats'].insert(4, {'verb': 'idle', 'ticks': 20})
        self.assertNotIn('L6', rules(entry))

    def test_empty_key_holds_are_idle_and_not_input(self) -> None:
        entry: dict = with_beats([{'verb': 'keys', 'hold': [], 'ticks': 1}, {'verb': 'keys', 'hold': [], 'ticks': 45},
                                  {'verb': 'lookAt', 'offset': [1.5, 0.5, -3.5]}, {'verb': 'click', 'key': 'use'},
                                  {'verb': 'mark', 'name': 'trigger'}, {'verb': 'keys', 'hold': [], 'ticks': 40},
                                  {'verb': 'look', 'yaw': 150, 'pitch': 0}])
        found: set[str] = rules(entry)
        self.assertIn('L6', found)
        self.assertIn('L12', found)

    def test_static_outside_ceremonies_fails(self) -> None:
        for population in ('ability', 'base', 'ui'):
            entry: dict = clean_ui() if population == 'ui' else clean()
            entry['static'] = True
            self.assertIn('L6', rules(entry, population), population)
        entry = clean()
        entry['static'] = True
        self.assertNotIn('L6', rules(entry, 'ceremony'))


class L7Test(unittest.TestCase):
    def test_metronomic_pair_fails(self) -> None:
        entry: dict = clean()
        entry['beats'][4:5] = [{'verb': 'click', 'key': 'attack'}, {'verb': 'wait', 'ticks': 4}] * 3
        self.assertIn('L7', rules(entry))

    def test_twice_repeated_or_varied_pair_passes(self) -> None:
        entry: dict = clean()
        entry['beats'][4:5] = [{'verb': 'click', 'key': 'attack'}, {'verb': 'wait', 'ticks': 4},
                               {'verb': 'click', 'key': 'attack'}, {'verb': 'wait', 'ticks': 4},
                               {'verb': 'click', 'key': 'attack'}, {'verb': 'wait', 'ticks': 6}]
        self.assertNotIn('L7', rules(entry))


class L8Test(unittest.TestCase):
    def test_long_blocking_forward_hold_fails(self) -> None:
        entry: dict = clean()
        entry['beats'].insert(1, {'verb': 'keys', 'hold': ['forward'], 'ticks': 34})
        self.assertIn('L8', rules(entry))

    def test_a_run_up_into_a_turn_may_hold_forward_longer(self) -> None:
        entry: dict = clean()
        entry['beats'].insert(1, {'verb': 'keys', 'hold': ['forward'], 'ticks': 26})
        self.assertNotIn('L8', rules(entry))
        entry['beats'].insert(2, {'verb': 'wait', 'ticks': 2})
        self.assertIn('L8', rules(entry))

    def test_forward_press_with_a_look_inside_passes(self) -> None:
        entry: dict = clean()
        entry['beats'][1:2] = [{'verb': 'press', 'hold': ['forward'], 'ticks': 24}, {'verb': 'look', 'yaw': 170, 'pitch': 8}, {'verb': 'wait', 'ticks': 14}]
        self.assertNotIn('L8', rules(entry))

    def test_long_forward_tap_fails(self) -> None:
        entry: dict = clean()
        entry['beats'].insert(1, {'verb': 'tap', 'key': 'forward', 'ticks': 60})
        self.assertIn('L8', rules(entry))

    def test_back_to_back_forward_holds_merge(self) -> None:
        entry: dict = clean()
        entry['beats'][1:1] = [{'verb': 'keys', 'hold': ['forward'], 'ticks': 20}, {'verb': 'keys', 'hold': ['forward', 'jump'], 'ticks': 20},
                               {'verb': 'keys', 'hold': ['forward'], 'ticks': 20}]
        self.assertIn('L8', rules(entry))


class L9Test(unittest.TestCase):
    def test_summon_command_in_beats_fails(self) -> None:
        entry: dict = clean()
        entry['beats'].insert(2, {'verb': 'command', 'text': 'execute at {actor} run summon minecraft:zombie ~ ~ ~-3'})
        self.assertIn('L9', rules(entry))

    def test_adapt_set_and_learn_fail(self) -> None:
        for text in ('adapt set skill agility 30 player={actor}', 'adaptqa demo learn {actor} x 1'):
            entry: dict = clean()
            entry['beats'].insert(2, {'verb': 'command', 'text': text})
            self.assertIn('L9', rules(entry), text)

    def test_hit_needs_reason(self) -> None:
        entry: dict = clean()
        entry['beats'].insert(5, {'verb': 'hit', 'amount': 4})
        self.assertIn('L9', rules(entry))
        entry['hitReason'] = 'no mob can deal exactly this damage'
        self.assertNotIn('L9', rules(entry))

    def test_scoreboard_and_walkin_pass(self) -> None:
        entry: dict = clean()
        entry['beats'][2:2] = [{'verb': 'command', 'text': 'scoreboard players set #a adaptdemo 1'},
                               {'verb': 'command', 'text': 'adaptqa demo walkin foe 0 0 -8 minecraft:zombie'}]
        self.assertNotIn('L9', rules(entry))

    def test_namespaced_and_chat_commands_fail(self) -> None:
        for beat in ({'verb': 'command', 'text': 'minecraft:summon zombie ~ ~ ~'}, {'verb': 'chat', 'text': '/tp @s 0 64 0'}):
            entry: dict = clean()
            entry['beats'].insert(2, beat)
            self.assertIn('L9', rules(entry), beat)

    def test_plain_chat_passes(self) -> None:
        entry: dict = clean()
        entry['beats'].insert(2, {'verb': 'chat', 'text': 'tp me please'})
        self.assertNotIn('L9', rules(entry))


class L10Test(unittest.TestCase):
    def test_first_person_frame_must_be_observable(self) -> None:
        entry = dict(clean(), shot='both', camera={'mode': 'pan'}, subject={'target': 'actor'})
        for subject in ({'target': 'actor'}, {'target': 'opponent'}, {'point': [1]}):
            self.assertIn('L10', rules(dict(entry, povSubject=subject)))
        self.assertNotIn('L10', rules(dict(entry, povSubject={'point': SUBJECT})))
        self.assertIn('L10', rules(dict(entry, shot='observer', povSubject={'point': SUBJECT})))

    def test_missing_subject_fails(self) -> None:
        entry: dict = clean()
        del entry['subject']
        self.assertIn('L10', rules(entry))

    def test_malformed_subject_fails(self) -> None:
        for subject in ({'point': [1, 2]}, {'target': 'zombie'}, 'actor'):
            entry: dict = clean()
            entry['subject'] = subject
            self.assertIn('L10', rules(entry), subject)

    def test_target_subjects_pass(self) -> None:
        for target in ('tag:foe', 'actor', 'opponent'):
            entry: dict = clean()
            entry['subject'] = {'target': target}
            self.assertNotIn('L10', rules(entry), target)

    def test_missing_trigger_mark_fails(self) -> None:
        entry: dict = clean()
        entry['beats'] = [beat for beat in entry['beats'] if beat['verb'] != 'mark']
        self.assertIn('L10', rules(entry))

    def test_ui_entry_needs_neither(self) -> None:
        self.assertNotIn('L10', rules(clean_ui(), 'ui'))


class L11Test(unittest.TestCase):
    def test_after_only_match_fails(self) -> None:
        entry: dict = clean()
        entry['assert'][0]['op'] = 'match'
        self.assertIn('L11', rules(entry))

    def test_fired_and_stats_counters_are_not_outcomes(self) -> None:
        entry: dict = clean()
        entry['assert'] = [{'probe': 'fired', 'adaptation': 'x', 'op': 'changed', 'control': True, 'text': 'fired'},
                           {'probe': 'snapshot', 'path': ['stats', 'hits'], 'op': 'delta>=', 'value': 1, 'text': 'counted'}]
        self.assertIn('L11', rules(entry))

    def test_delta_outcome_passes(self) -> None:
        entry: dict = clean()
        entry['assert'] = [{'probe': 'snapshot', 'path': ['location', 'z'], 'op': 'delta<=', 'value': -4, 'control': True, 'text': 'moved'}]
        self.assertNotIn('L11', rules(entry))

    def test_ability_without_control_fails(self) -> None:
        entry: dict = clean()
        del entry['control']
        self.assertIn('L11', rules(entry))
        self.assertNotIn('L11', rules(entry, 'base'))

    def test_absent_control_needs_a_flagged_assertion(self) -> None:
        entry: dict = clean()
        del entry['assert'][0]['control']
        self.assertIn('L11', rules(entry, 'upgrade'))

    def test_control_skip_with_reason_passes(self) -> None:
        entry: dict = clean()
        entry['control'] = {'skip': 'the vanilla mechanic produces the same block'}
        del entry['assert'][0]['control']
        self.assertNotIn('L11', rules(entry))


class L12Test(unittest.TestCase):
    def test_late_first_input_fails(self) -> None:
        entry: dict = clean()
        entry['beats'][0:1] = [{'verb': 'idle', 'ticks': 8}, {'verb': 'command', 'text': 'scoreboard players set #a d 1'}, {'verb': 'waitFor', 'sound': 'x', 'timeout': 40}]
        self.assertIn('L12', rules(entry))

    def test_early_first_input_passes(self) -> None:
        self.assertNotIn('L12', rules(clean()))


class L13Test(unittest.TestCase):
    def test_writing_assertion_command_fails(self) -> None:
        for command in ('fill ~ ~ ~ ~1 ~1 ~1 air replace stone', 'execute as {actor} run tag @s add seen', 'kill @e[type=item]'):
            entry: dict = clean()
            entry['assert'].append({'probe': 'command', 'command': command, 'op': 'match', 'value': 'x', 'text': 'x'})
            self.assertIn('L13', rules(entry), command)

    def test_namespaced_writing_assertion_command_fails(self) -> None:
        entry: dict = clean()
        entry['assert'].append({'probe': 'command', 'command': 'minecraft:kill @e[tag=x]', 'op': 'match', 'value': 'x', 'text': 'x'})
        self.assertIn('L13', rules(entry))

    def test_read_only_assertion_command_passes(self) -> None:
        entry: dict = clean()
        entry['assert'].append({'probe': 'command', 'command': 'execute if block ~ ~ ~ minecraft:stone', 'op': 'match', 'value': 'passed', 'text': 'x'})
        self.assertNotIn('L13', rules(entry))

    def test_rig_needs_reason(self) -> None:
        entry: dict = clean()
        entry['grants'].append('adaptqa demo luck {actor} 1.0')
        self.assertIn('L13', rules(entry))
        entry['rig'] = 'the drop chance is 2 percent at this level'
        self.assertNotIn('L13', rules(entry))

    def test_rig_in_pre_counts(self) -> None:
        entry: dict = clean()
        entry['pre'] = ['adaptqa demo config {actor} adapt:x radiusBase 4']
        self.assertIn('L13', rules(entry))


    def test_literal_player_names_fail_in_every_population(self) -> None:
        for name in ('AQAOpponent', 'Magic_Psycho', 'Psycho_Magic'):
            entry: dict = clean()
            entry['pre'] = ['effect give ' + name + ' minecraft:speed 5']
            self.assertIn('L13', rules(entry), name)
            ui: dict = clean_ui()
            ui['beats'].append({'verb': 'command', 'text': 'msg ' + name + ' hi'})
            self.assertIn('L13', rules(ui, 'ui'), name)

    def test_placeholders_pass(self) -> None:
        entry: dict = clean()
        entry['pre'] = ['effect give {actor} minecraft:speed 5', 'effect give {opponent} minecraft:speed 5']
        self.assertNotIn('L13', rules(entry))


class L14Test(unittest.TestCase):
    def test_instant_point_fails(self) -> None:
        entry: dict = clean_ui()
        entry['beats'][1]['ticks'] = 1
        self.assertIn('L14', rules(entry, 'ui'))

    def test_long_click_run_fails(self) -> None:
        entry: dict = clean_ui()
        entry['beats'] += [{'verb': 'window', 'action': 'click', 'slot': slot} for slot in range(3, 14)]
        self.assertIn('L14', rules(entry, 'ui'))

    def test_long_run_with_shift_passes(self) -> None:
        entry: dict = clean_ui()
        entry['beats'] += [{'verb': 'window', 'action': 'click', 'slot': slot} for slot in range(3, 14)]
        entry['beats'].append({'verb': 'window', 'action': 'shift', 'slot': 20})
        self.assertNotIn('L14', rules(entry, 'ui'))

    def test_six_slot_clicks_run_past_three_seconds(self) -> None:
        entry: dict = clean_ui()
        entry['beats'] += [{'verb': 'window', 'action': 'click', 'slot': slot} for slot in range(3, 7)]
        self.assertIn('L14', rules(entry, 'ui'))

    def test_not_applied_outside_ui(self) -> None:
        entry: dict = clean()
        entry['beats'].insert(1, {'verb': 'point', 'x': 1, 'y': 1, 'ticks': 1})
        self.assertNotIn('L14', rules(entry))


class CommandLineTest(unittest.TestCase):
    def test_json_run_over_one_skill_reports_totals(self) -> None:
        result: subprocess.CompletedProcess = subprocess.run(
            [sys.executable, str(DEMO / 'scenario_lint.py'), '--population', 'ui', '--json'],
            check=False, capture_output=True, text=True, timeout=60)
        self.assertIn('"totals"', result.stdout)
        self.assertIn(result.returncode, (0, 1))


class CorpusTest(unittest.TestCase):
    def test_corpus_has_no_error_problems(self) -> None:
        entries: list[scenario_lint.CorpusEntry] = scenario_lint.corpus()
        self.assertGreater(len(entries), 2000)
        failing: dict[str, int] = {}
        examples: list[str] = []
        for item in entries:
            for problem in scenario_lint.lint_item(item):
                if problem.severity == 'error':
                    failing[problem.rule] = failing.get(problem.rule, 0) + 1
                    if len(examples) < 10:
                        examples.append(item.id + ' ' + problem.rule + ' ' + problem.message)
        self.assertEqual({}, failing, '\n'.join(examples))



class PilotLintTest(unittest.TestCase):
    def test_the_tail_counts_op_latency_and_the_settled_tail(self) -> None:
        entry: dict = clean()
        entry['beats'][-2] = {'verb': 'idle', 'ticks': 40}
        timeline: scenario_lint.Timeline = scenario_lint.walk(entry)
        plain: int = timeline.marks['settled'] - timeline.marks['trigger']
        self.assertLessEqual(plain, scenario_lint.AFTER_TRIGGER)
        estimate: int = scenario_lint.clip_end(timeline) - scenario_lint.timed(timeline, timeline.marks['trigger'])
        self.assertGreaterEqual(estimate, plain + scenario_lint.SETTLED_TAIL)
        self.assertIn('L5', rules(entry))

    def test_a_swing_at_a_walk_in_wants_a_reach_wait(self) -> None:
        entry: dict = clean()
        entry['pre'] = ['adaptqa demo walkin raider 0.5 0 -12 minecraft:zombie']
        self.assertIn('L15', rules(entry, severity='review'))
        entry['beats'].insert(4, {'verb': 'waitFor', 'near': {'target': 'tag:raider', 'within': 3.0}})
        self.assertNotIn('L15', rules(entry, severity='review'))

    def test_a_track_above_the_mob_head_is_flagged(self) -> None:
        entry: dict = clean()
        entry['beats'].append({'verb': 'track', 'target': 'tag:raider', 'ticks': 10, 'offset': [0, 1.2, 0]})
        self.assertIn('L15', rules(entry, severity='review'))

    def test_the_start_pose_replaces_the_set_pose(self) -> None:
        entry: dict = clean()
        entry['start'] = [4.5, 0, 2.5, 90, 0]
        self.assertEqual(scenario_lint.Walker(entry).position, (4.5, 0.0, 2.5))

    def test_a_target_approach_and_a_free_track_are_timed(self) -> None:
        entry: dict = with_beats([{'verb': 'approach', 'target': 'tag:raider'}, {'verb': 'track', 'target': 'tag:raider', 'ticks': 30, 'wait': False},
                                  {'verb': 'click', 'key': 'attack'}, {'verb': 'mark', 'name': 'trigger'}])
        timeline: scenario_lint.Timeline = scenario_lint.walk(entry)
        self.assertGreater(timeline.beats[0].end, 20)
        self.assertEqual(timeline.beats[1].end, timeline.beats[1].start)
        self.assertEqual(timeline.beats[2].start, timeline.beats[1].start)


def payoff(entry: dict, after_trigger: list[dict] | None = None, after_result: list[dict] | None = None,
           after_settled: list[dict] | None = None) -> dict:
    """The clean entry with beats spliced in after its trigger, result or settled mark."""
    beats: list[dict] = entry['beats']
    for name, extra in (('settled', after_settled), ('result', after_result), ('trigger', after_trigger)):
        if extra:
            index: int = next(i for i, beat in enumerate(beats) if beat.get('name') == name) + 1
            beats[index:index] = extra
    return entry


class L16Test(unittest.TestCase):
    def test_result_held_past_thirty_ticks_fails_without_a_long_wait(self) -> None:
        entry: dict = payoff(clean(), after_result=[{'verb': 'idle', 'ticks': 40}])
        self.assertIn('L16', rules(entry, severity='review'))
        entry['longWait'] = 'the bleed ticks on screen'
        self.assertNotIn('L16', rules(entry, severity='review'))

    def test_missing_result_mark_fails(self) -> None:
        entry: dict = clean()
        entry['beats'] = [beat for beat in entry['beats'] if beat.get('name') != 'result']
        self.assertIn('L16', rules(entry))

    def test_missing_settled_mark_fails(self) -> None:
        entry: dict = clean()
        entry['beats'] = [beat for beat in entry['beats'] if beat.get('name') != 'settled']
        self.assertIn('L16', rules(entry))

    def test_short_result_hold_fails(self) -> None:
        entry: dict = clean()
        entry['beats'][-2]['ticks'] = 10
        self.assertIn('L16', rules(entry))

    def test_result_before_trigger_fails(self) -> None:
        entry: dict = clean()
        result: dict = next(beat for beat in entry['beats'] if beat.get('name') == 'result')
        entry['beats'].remove(result)
        entry['beats'].insert(0, result)
        self.assertIn('L16', rules(entry))

    def test_ui_entry_needs_the_marks_too(self) -> None:
        entry: dict = clean_ui()
        entry['beats'] = [beat for beat in entry['beats'] if beat.get('verb') != 'mark']
        self.assertIn('L16', rules(entry, 'ui'))


class L17Test(unittest.TestCase):
    def test_fit_must_be_a_radius_in_blocks(self) -> None:
        for fit in ('wide', 0, 20, True):
            entry: dict = clean()
            entry['camera'] = {'fit': fit}
            self.assertIn('L17', rules(entry), fit)

    def test_fit_angle_and_mode_pass(self) -> None:
        entry: dict = clean()
        entry['camera'] = {'mode': 'pan', 'fit': 3, 'angle': 160}
        self.assertNotIn('L17', rules(entry))

    def test_bad_angle_and_a_camera_that_is_not_an_object_fail(self) -> None:
        for camera in ({'angle': 400}, 'pan'):
            entry: dict = clean()
            entry['camera'] = camera
            self.assertIn('L17', rules(entry), camera)

    def test_level_up_shape(self) -> None:
        entry: dict = clean()
        entry['levelUp'] = {'skill': 'axes', 'level': 4, 'short': 12}
        self.assertNotIn('L17', rules(entry))
        entry['levelUp'] = {'skill': 'axes', 'level': 'four'}
        self.assertIn('L17', rules(entry))


class L18Test(unittest.TestCase):
    def test_clip_under_five_seconds_fails(self) -> None:
        entry: dict = clean()
        entry['beats'] = [beat for beat in entry['beats'] if beat.get('verb') not in ('idle', 'approach')]
        self.assertIn('L18', rules(entry))

    def test_clip_over_ten_seconds_fails_and_a_reason_lowers_it(self) -> None:
        entry: dict = clean()
        entry['beats'][1:1] = [{'verb': 'glance', 'yaw': 120, 'pitch': 5, 'hold': 20}, {'verb': 'look', 'yaw': 200, 'pitch': 15, 'ticks': 20},
                               {'verb': 'look', 'yaw': 150, 'pitch': 10, 'ticks': 20},
                               {'verb': 'look', 'yaw': 190, 'pitch': 12, 'ticks': 24}]
        self.assertIn('L18', rules(entry))
        entry['length'] = 'the vein takes four seconds to break'
        self.assertNotIn('L18', rules(entry))
        self.assertIn('L18', rules(entry, severity='review'))

    def test_long_tail_after_settled_fails(self) -> None:
        self.assertIn('L18', rules(payoff(clean(), after_settled=[{'verb': 'watch', 'at': SUBJECT, 'ticks': 30}])))

    def test_estimates_follow_the_recorder_lead_in_and_settled_tail(self) -> None:
        entry: dict = clean()
        timeline: scenario_lint.Timeline = scenario_lint.walk(entry)
        tail: float = sum(scenario_lint.hidden_capture.TAIL_AFTER_SETTLED) / 2
        lead: float = sum(scenario_lint.hidden_capture.LEAD_IN_TICKS) / 2
        self.assertEqual(scenario_lint.settled_tail(timeline), math.ceil(tail))
        self.assertGreaterEqual(scenario_lint.clip_ticks(timeline), timeline.total + lead + tail)

    def test_settled_may_be_followed_by_a_short_look(self) -> None:
        self.assertNotIn('L18', rules(payoff(clean(), after_settled=[{'verb': 'idle', 'ticks': 2}])))


class L19Test(unittest.TestCase):
    def test_closing_a_menu_after_the_result_passes(self) -> None:
        self.assertNotIn('L19', rules(payoff(clean(), after_result=[{'verb': 'screenKey', 'key': 'escape'}])))
        self.assertIn('L19', rules(payoff(clean(), after_result=[{'verb': 'screenKey', 'key': 'e'}])))

    def test_opponent_beats_after_the_result_are_not_the_actor_acting(self) -> None:
        self.assertNotIn('L19', rules(payoff(clean(), after_result=[{'verb': 'click', 'key': 'use', 'actor': 'opponent'}])))

    def test_walk_after_the_result_fails(self) -> None:
        for beat in ({'verb': 'keys', 'hold': ['forward'], 'ticks': 10}, {'verb': 'approach', 'to': [0.5, 0, -6.5]},
                     {'verb': 'tap', 'key': 'left', 'ticks': 4}):
            self.assertIn('L19', rules(payoff(clean(), after_result=[beat])), beat)

    def test_second_action_after_the_result_fails(self) -> None:
        for beat in ({'verb': 'click', 'key': 'use'}, {'verb': 'command', 'text': 'say hi'}, {'verb': 'press', 'hold': ['use'], 'ticks': 6},
                     {'verb': 'spar', 'target': 'tag:raider'}, {'verb': 'chat', 'text': 'gg'}):
            self.assertIn('L19', rules(payoff(clean(), after_result=[beat])), beat)

    def test_watching_after_the_result_passes(self) -> None:
        entry: dict = payoff(clean(), after_result=[{'verb': 'glance', 'yaw': 175, 'pitch': 10, 'hold': 2}])
        self.assertNotIn('L19', rules(entry))


class L20Test(unittest.TestCase):
    def test_command_between_cause_and_result_fails(self) -> None:
        self.assertIn('L20', rules(payoff(clean(), after_trigger=[{'verb': 'command', 'text': 'time set night'}])))

    def test_opponent_beat_between_cause_and_result_fails(self) -> None:
        self.assertIn('L20', rules(payoff(clean(), after_trigger=[{'verb': 'click', 'key': 'attack', 'actor': 'opponent'}])))

    def test_actor_watch_between_cause_and_result_passes(self) -> None:
        self.assertNotIn('L20', rules(clean()))

    def test_command_after_a_spar_that_sets_no_trigger_passes(self) -> None:
        entry: dict = with_beats([
            {'verb': 'look', 'yaw': 174, 'pitch': 10, 'ticks': 4},
            {'verb': 'spar', 'target': 'tag:raider', 'swings': 1, 'trigger': 0},
            {'verb': 'command', 'text': 'data merge entity @e[tag=raider,limit=1] {NoAI:0b}'},
            {'verb': 'spar', 'target': 'tag:raider', 'swings': 2},
            {'verb': 'mark', 'name': 'result'},
            {'verb': 'watch', 'target': 'tag:raider', 'ticks': 24},
            {'verb': 'mark', 'name': 'settled'},
        ])
        self.assertNotIn('L20', rules(entry))


class L21Test(unittest.TestCase):
    def control(self, assertion: dict) -> dict:
        entry: dict = clean()
        entry['assert'].append(dict(assertion, control=True, text='control read'))
        return entry

    def test_presence_and_counter_controls_fail(self) -> None:
        for assertion in ({'probe': 'fired', 'adaptation': 'adapt:test', 'op': 'delta>=', 'value': 1},
                          {'probe': 'snapshot', 'path': ['stats', 'adapt:test'], 'op': 'delta>=', 'value': 1},
                          {'probe': 'ui', 'widget': 'adapt:skill'},
                          {'probe': 'client', 'path': ['effects'], 'op': 'exists'}):
            self.assertIn('L21', rules(self.control(assertion)), assertion)

    def test_value_control_passes(self) -> None:
        self.assertNotIn('L21', rules(clean()))

    def test_steady_and_after_reads_of_a_real_value_pass(self) -> None:
        for assertion in ({'probe': 'command', 'command': 'execute if block 0 0 0 minecraft:air', 'op': 'steady', 'pattern': 'Test passed'},
                          {'probe': 'snapshot', 'path': ['absorption'], 'op': 'after<=', 'value': 1}):
            self.assertNotIn('L21', rules(self.control(assertion)), assertion)


class SparTest(unittest.TestCase):
    def spar(self) -> dict:
        entry: dict = clean()
        entry['pre'] = ['adaptqa demo walkin raider 0.5 0 -12 minecraft:zombie']
        entry['subject'] = {'target': 'tag:raider'}
        entry['beats'] = [{'verb': 'idle', 'ticks': 4}, {'verb': 'spar', 'target': 'tag:raider', 'swings': 3},
                          {'verb': 'watch', 'target': 'tag:raider', 'ticks': 4}, {'verb': 'mark', 'name': 'result'},
                          {'verb': 'watch', 'target': 'tag:raider', 'ticks': 22}, {'verb': 'mark', 'name': 'settled'}]
        return entry

    def test_spar_sets_the_trigger_and_counts_as_input_and_view(self) -> None:
        entry: dict = self.spar()
        timeline: scenario_lint.Timeline = scenario_lint.walk(entry)
        self.assertIn('trigger', timeline.marks)
        self.assertGreater(timeline.marks['trigger'], timeline.beats[1].start)
        self.assertLessEqual(timeline.marks['trigger'], timeline.beats[1].end)
        self.assertEqual(set(), rules(entry) & {'L2', 'L6', 'L10', 'L12', 'L15'})
        self.assertNotIn('L15', rules(entry, severity='review'))

    def test_spar_with_no_trigger_swing_sets_no_mark(self) -> None:
        entry: dict = self.spar()
        entry['beats'][1]['trigger'] = 0
        self.assertNotIn('trigger', scenario_lint.walk(entry).marks)

    def test_projectile_target_is_a_pursuit(self) -> None:
        entry: dict = clean()
        entry['beats'][-2] = {'verb': 'watch', 'target': 'projectile', 'ticks': 20}
        self.assertEqual([], lint(entry))


if __name__ == '__main__':
    unittest.main()
