"""Unit tests of the modded proof lane's pure parts: reply parsing, aiming, the skip rule, id ownership, blocked ids,
the results file name and the lane datapack.

    python3.14 -m unittest bukkit/src/test/client/ui/test_proof_modded_lane.py
"""
from __future__ import annotations

import json
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

HERE: Path = Path(__file__).resolve().parent
if str(HERE) not in sys.path:
    sys.path.insert(0, str(HERE))

import proof_lane  # noqa: E402
import proof_modded_exploits as cases  # noqa: E402
import proof_modded_lane as lane  # noqa: E402


class ParsingTest(unittest.TestCase):
    def test_parse_count_should_read_passed_failed_and_other_replies(self) -> None:
        self.assertEqual(cases.parse_count('Test passed, count: 3'), 3)
        self.assertEqual(cases.parse_count('Test passed'), 1)
        self.assertEqual(cases.parse_count('Test failed'), 0)
        self.assertIsNone(cases.parse_count('Unknown or incomplete command'))

    def test_parse_filled_should_read_counts_and_the_empty_reply(self) -> None:
        self.assertEqual(cases.parse_filled('Successfully filled 9 block(s)'), 9)
        self.assertEqual(cases.parse_filled('No blocks were filled'), 0)
        self.assertIsNone(cases.parse_filled('That position is not loaded'))

    def test_parse_position_should_read_entity_pos(self) -> None:
        reply: str = 'CuhAdaptQa has the following entity data: [216.53d, -60.0d, 0.5d]'
        self.assertEqual(cases.parse_position(reply), (216.53, -60.0, 0.5))
        self.assertIsNone(cases.parse_position('No entity was found'))

    def test_parse_score_should_read_fake_player_scores(self) -> None:
        self.assertEqual(cases.parse_score('#swapped has 1 [adaptproof]'), 1)
        self.assertIsNone(cases.parse_score("Can't get value of #swapped"))


class ItemCountTest(unittest.TestCase):
    def test_items_on_ground_should_sum_stack_sizes_not_entities(self) -> None:
        session = mock.Mock()
        session.rcon.side_effect = lambda command: '#items has 6 [adaptproof]' if command.startswith('scoreboard players get') else ''
        context = cases.Context(session, 'CuhAdaptQa', Path('.'), Path('.'), 'adapt-proof-mod-x')
        self.assertEqual(cases.items_on_ground(context, 'dirt', (400.5, -60.0, 0.5)), 6)
        sent: list[str] = [entry['command'] for entry in context.history]
        self.assertTrue(any('store result score @s adaptproof run data get entity @s Item.count' in line for line in sent))


class GeometryTest(unittest.TestCase):
    def test_look_angles_should_face_east_and_down(self) -> None:
        yaw, pitch = cases.look_angles((0.0, 1.62, 0.0), (5.0, 0.0, 0.0))
        self.assertAlmostEqual(yaw, -90.0, places=2)
        self.assertGreater(pitch, 0.0)

    def test_look_angles_should_face_south_level(self) -> None:
        self.assertEqual(cases.look_angles((0.0, 0.0, 0.0), (0.0, 0.0, 4.0)), (0.0, 0.0))

    def test_flat_should_ignore_height(self) -> None:
        self.assertEqual(cases.flat((0.0, 10.0, 0.0), (3.0, -50.0, 4.0)), 5.0)


class MaskTest(unittest.TestCase):
    def test_renegotiation_bit_should_never_touch_the_modded_tier_bits(self) -> None:
        self.assertEqual(cases.renegotiation_bit(1073741743), cases.TOASTS)
        self.assertEqual(cases.renegotiation_bit((1 << 29) | cases.JUMPS), cases.JUMPS)
        self.assertEqual(cases.renegotiation_bit(1 << 29), 0)


class SelectionTest(unittest.TestCase):
    ledger: dict[str, dict] = {
        'exploit:ST-1': {'id': 'exploit:ST-1', 'kind': 'exploit', 'harness': 'real-client'},
        'exploit:ST-2': {'id': 'exploit:ST-2', 'kind': 'exploit', 'harness': 'modded'},
        'exploit:XK-4': {'id': 'exploit:XK-4', 'kind': 'exploit', 'harness': 'mineflayer'},
        'ui:a': {'id': 'ui:a', 'kind': 'ui', 'harness': 'real-client'},
    }

    def test_select_should_skip_passed_ids_with_an_unchanged_hash(self) -> None:
        control: dict = {'control': {'ran': True, 'setupOk': True, 'measure': 'opens', 'positive': True, 'negative': False, 'differs': True}}
        merged: dict = {'exploit:ST-1': {'status': 'pass', 'code_hash': 'h1', 'evidence': control},
                        'exploit:ST-2': {'status': 'pass', 'code_hash': 'old', 'evidence': control},
                        'exploit:XK-4': {'status': 'pass', 'code_hash': 'h4'}}
        run, skipped = lane.select(['exploit:ST-1', 'exploit:ST-2', 'exploit:XK-4'], self.ledger, merged,
                                   {'exploit:ST-1': 'h1', 'exploit:ST-2': 'h2', 'exploit:XK-4': 'h4'}, False, False)
        self.assertEqual(run, ['exploit:ST-2', 'exploit:XK-4'])
        self.assertEqual(skipped[0]['reason'], 'pass, code unchanged')

    def test_select_should_rerun_passed_ids_when_forced(self) -> None:
        merged: dict = {'exploit:ST-1': {'status': 'pass', 'code_hash': 'h1'}}
        run, _ = lane.select(['exploit:ST-1'], self.ledger, merged, {'exploit:ST-1': 'h1'}, False, True)
        self.assertEqual(run, ['exploit:ST-1'])

    def test_select_should_keep_only_failed_and_blocked_with_only_failed(self) -> None:
        merged: dict = {'exploit:ST-1': {'status': 'fail'}, 'exploit:ST-2': {'status': 'pass', 'code_hash': 'x', 'evidence': {'control': {'ran': True, 'setupOk': True, 'measure': 'opens', 'positive': True, 'negative': False, 'differs': True}}},
                        'exploit:XK-4': {'status': 'blocked'}}
        run, _ = lane.select(['exploit:ST-1', 'exploit:ST-2', 'exploit:XK-4'], self.ledger, merged, {}, True, False)
        self.assertEqual(run, ['exploit:ST-1', 'exploit:XK-4'])
        merged['exploit:ST-2'] = {'status': 'pass', 'code_hash': 'x'}
        run, _ = lane.select(['exploit:ST-1', 'exploit:ST-2', 'exploit:XK-4'], self.ledger, merged, {}, True, False)
        self.assertEqual(run, ['exploit:ST-1', 'exploit:ST-2', 'exploit:XK-4'])

    def test_select_should_refuse_non_exploit_and_unknown_ids(self) -> None:
        run, skipped = lane.select(['ui:a', 'exploit:NOPE'], self.ledger, {}, {}, False, False)
        self.assertEqual(run, [])
        self.assertIn('not a modded lane id', skipped[0]['reason'])
        self.assertEqual(skipped[1]['reason'], 'not in ledger')

    def test_owned_should_take_lane_ids_and_any_modded_harness_exploit(self) -> None:
        self.assertTrue(lane.owned(self.ledger['exploit:ST-1']))
        self.assertTrue(lane.owned({'id': 'exploit:SKILL-NEW', 'kind': 'exploit', 'harness': 'modded'}))
        self.assertFalse(lane.owned(self.ledger['exploit:XK-4']))
        self.assertFalse(lane.owned(self.ledger['ui:a']))

    def test_client_lane_should_leave_exploit_ids_to_this_lane(self) -> None:
        self.assertFalse(proof_lane.lane_entry(self.ledger['exploit:ST-1']))
        self.assertTrue(proof_lane.lane_entry(self.ledger['ui:a']))


class RoutingTest(unittest.TestCase):
    def test_run_should_block_ids_without_a_live_case(self) -> None:
        result: dict = cases.run(None, {'id': 'exploit:P6-1', 'kind': 'exploit'})
        self.assertEqual(result['status'], 'blocked')
        other: dict = cases.run(None, {'id': 'exploit:SKILL-NEW', 'kind': 'exploit'})
        self.assertIn('no modded case for SKILL-NEW', other['evidence']['reason'])

    def test_every_lane_id_should_have_a_case_in_run_order(self) -> None:
        self.assertEqual(set(cases.ORDER), set(cases.CASES))
        self.assertEqual(cases.ORDER[-1], 'P6-2', 'the server kill must come last')
        for finding in ('1b-01', '1b-02', 'B-MOD-STAGED-DROPS', 'ST-1', 'ST-2', 'ST-3', 'XK-10', 'P6-1', 'P6-2'):
            self.assertTrue(cases.live({'id': 'exploit:' + finding}), finding)

    def test_run_should_turn_a_harness_error_into_a_fail_with_evidence(self) -> None:
        context = mock.Mock(history=[{'command': 'x'}])
        context.session.state.return_value = {'screen': None}
        with mock.patch.dict(cases.CASES, {'ST-3': mock.Mock(side_effect=RuntimeError('bridge down'))}):
            result: dict = cases.run(context, {'id': 'exploit:ST-3'})
        self.assertEqual(result['status'], 'fail')
        self.assertIn('bridge down', result['evidence']['error'])
        context.op.assert_called_with('release')

    def test_run_should_close_a_screen_left_open_before_the_case(self) -> None:
        screens: list[dict | None] = [{'class': 'MinecraftUiScreen'}, None]
        context = mock.Mock(history=[])
        context.session.state.side_effect = lambda: {'screen': screens[0] if context.op.call_count == 0 else screens[1]}
        seen: list[object] = []
        with mock.patch.dict(cases.CASES, {'ST-3': lambda ctx, entry: seen.append(ctx.session.state()['screen']) or cases.outcome('pass')}):
            result: dict = cases.run(context, {'id': 'exploit:ST-3'})
        self.assertEqual(result['status'], 'pass')
        self.assertEqual(seen, [None])
        self.assertEqual(context.op.call_args_list[0], mock.call('close-screen'))


class ControlTest(unittest.TestCase):
    def test_paired_should_compare_the_legitimate_and_exploit_measures(self) -> None:
        control: dict = cases.paired('paysRiftXp', True, False, True, 'summoned', 'placed')
        self.assertIsNone(proof_lane.control_problem(control))
        self.assertEqual((control['measure'], control['positivePath'], control['negativePath']), ('paysRiftXp', 'summoned', 'placed'))
        self.assertEqual(proof_lane.control_problem(cases.paired('blinked', True, True, True, 'a', 'b')), proof_lane.NO_DIFFERENCE_REASON)
        failed_setup: dict = cases.paired('sandPaid', 3, 0, False, 'a', 'b')
        self.assertFalse(failed_setup['differs'])
        self.assertEqual(proof_lane.control_problem(failed_setup), proof_lane.SETUP_FAILED_REASON)

    def test_every_live_case_should_build_a_paired_control(self) -> None:
        import inspect
        for name, case in cases.CASES.items():
            self.assertIn('paired(', inspect.getsource(case), name)

    def test_use_saved_should_save_the_player_file_before_the_use(self) -> None:
        calls: list[str] = []
        held: list[int] = [1]
        context = mock.Mock()
        context.player.return_value = {'inventory': [{'slot': 2, 'item': 'minecraft:egg', 'count': 1}]}
        context.rcon.side_effect = lambda command: calls.append('rcon ' + command) or 'Saved the game'

        def op(operation: str, /, **values: object) -> dict:
            calls.append('op ' + operation)
            if values.get('action') == 'use':
                held[0] = 0
            return {}
        context.op.side_effect = op
        with mock.patch.object(cases, 'dat_time', return_value=5.0), mock.patch.object(cases.time, 'sleep'):
            use: dict = cases.use_saved(context, lambda: held[0], lambda: 'given', lambda entry: 'egg' in entry['item'])
        self.assertLess(calls.index('rcon save-all flush'), calls.index('op press-action'))
        self.assertEqual((use['countBefore'], use['consumed'], use['datBeforeUse']), (1, True, 5.0))
        context.op.assert_any_call('key', name='3', mods=[], action='tap')


class OutputTest(unittest.TestCase):
    def test_recorder_should_write_the_modded_results_file(self) -> None:
        with tempfile.TemporaryDirectory() as folder, mock.patch.object(lane, 'results_dir', return_value=Path(folder)), \
                mock.patch.object(proof_lane, 'PROJECT', Path(folder)):
            entry: dict = {'id': 'exploit:ST-3', 'kind': 'exploit'}
            recorder = lane.Recorder('run1', {'exploit:ST-3': entry}, {'exploit:ST-3': 'hash'}, 'test')
            control: dict = {'ran': True, 'setupOk': True, 'measure': 'catalogResent', 'positive': True, 'negative': False, 'differs': True}
            recorder.record('exploit:ST-3', {'status': 'pass', 'evidence': {'catalogs': 1, 'control': control, 'commands': ['big']}}, 0.0, [])
            written: dict = json.loads((Path(folder) / 'run1-modded.json').read_text())
        result: dict = written['results']['exploit:ST-3']
        self.assertEqual(written['shard'], 'modded')
        self.assertEqual((result['id'], result['status'], result['code_hash']), ('exploit:ST-3', 'pass', 'hash'))
        self.assertIn('finishedAt', result)
        self.assertEqual(result['evidence'], {'catalogs': 1, 'control': control})

    def test_recorder_should_refuse_a_pass_without_a_differing_control(self) -> None:
        with tempfile.TemporaryDirectory() as folder, mock.patch.object(lane, 'results_dir', return_value=Path(folder)), \
                mock.patch.object(proof_lane, 'PROJECT', Path(folder)):
            entry: dict = {'id': 'exploit:ST-3', 'kind': 'exploit'}
            recorder = lane.Recorder('run1', {'exploit:ST-3': entry}, {'exploit:ST-3': 'hash'}, 'test')
            recorder.record('exploit:ST-3', {'status': 'pass', 'evidence': {'catalogs': 0}}, 0.0, [])
            written: dict = json.loads((Path(folder) / 'run1-modded.json').read_text())
        result: dict = written['results']['exploit:ST-3']
        self.assertEqual(result['status'], 'fail')
        self.assertEqual(result['evidence']['reason'], proof_lane.NO_CONTROL_REASON)

    def test_saved_knowledge_should_read_the_sqlite_profile(self) -> None:
        import sqlite3
        import uiclient
        with tempfile.TemporaryDirectory() as folder:
            database: Path = Path(folder) / 'config/adapt/adapt.db'
            database.parent.mkdir(parents=True)
            with sqlite3.connect(database) as connection:
                connection.execute('CREATE TABLE ADAPT_DATA (UUID CHAR(36) NOT NULL UNIQUE, DATA TEXT NOT NULL)')
                connection.execute('INSERT INTO ADAPT_DATA VALUES (?, ?)', (uiclient.offline_uuid('CuhAdaptQa'),
                                                                          json.dumps({'skillLines': {'adapt:rift': {'knowledge': 12}}})))
            context = cases.Context(mock.Mock(), 'CuhAdaptQa', Path(folder), Path(folder), 'adapt-proof-mod-x')
            self.assertEqual(cases.saved_knowledge(context), 12)
            self.assertEqual(cases.saved_knowledge(cases.Context(mock.Mock(), 'Other', Path(folder), Path(folder), 'x')), 0)

    def test_prepare_server_should_enable_the_swap_datapack(self) -> None:
        with tempfile.TemporaryDirectory() as folder, mock.patch.object(cases, 'pack_meta', return_value='{"pack":{}}'):
            server: Path = Path(folder)
            (server / 'server.properties').write_text('level-name=world\ninitial-enabled-packs=vanilla\n')
            cases.prepare_server(server)
            properties: str = (server / 'server.properties').read_text()
            tick: str = (server / 'world/datapacks/adaptproof/data/adaptproof/function/tick.mcfunction').read_text()
            tags: dict = json.loads((server / 'world/datapacks/adaptproof/data/minecraft/tags/function/tick.json').read_text())
        self.assertIn('initial-enabled-packs=vanilla,file/adaptproof', properties)
        self.assertEqual(properties.count('initial-enabled-packs='), 1)
        self.assertIn('inGround:1b', tick)
        self.assertEqual(tags, {'values': ['adaptproof:tick']})


if __name__ == '__main__':
    unittest.main()
