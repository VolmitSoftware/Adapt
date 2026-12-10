"""Unit tests of the real-client proof lane's pure parts: result merging, the skip rule, case routing, the demo-to-bridge
operation translation and the console reply parsers.

    python3.14 -m unittest bukkit/src/test/client/ui/test_proof_lane.py
"""
from __future__ import annotations

import json
import os
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

HERE: Path = Path(__file__).resolve().parent
for folder in (HERE, HERE.parent, HERE.parents[1] / 'demo'):
    sys.path.insert(0, str(folder))

import proof_bridge as pb  # noqa: E402
import proof_cases  # noqa: E402
import proof_lane  # noqa: E402


class FakeSession:
    def __init__(self, state: dict | None = None, replies: dict[str, str] | None = None) -> None:
        self.ops: list[dict] = []
        self.current: dict = state or {}
        self.replies: dict[str, str] = replies or {}

    def state(self) -> dict:
        return self.current

    def op(self, operation_name: str, /, timeout: float = 30, **values: object) -> dict:
        self.ops.append({'op': operation_name, **values})
        return {'ok': True}

    def rcon(self, text: str) -> str:
        return next((reply for prefix, reply in self.replies.items() if text.startswith(prefix)), '')


def entry(identifier: str, kind: str = 'ui', harness: str = 'real-client', **extra: object) -> dict:
    return {'id': identifier, 'kind': kind, 'harness': harness, **extra}


class PackEvidenceTest(unittest.TestCase):
    def test_only_committed_server_resources_count_as_applied(self) -> None:
        self.assertEqual(proof_lane.applied_packs({'overlay': 'Loading', 'resourcePacks': ['server/1']}), [])
        self.assertEqual(proof_lane.applied_packs({'overlay': None, 'resourcePacks': ['vanilla', 'server/1']}), ['server/1'])

    def test_plain_skill_symbol_does_not_count_as_pack_art(self) -> None:
        self.assertEqual(proof_lane.pack_fonts([{'font': 'minecraft:default', 'text': '\ue123'}, {'font': 'adapt:hud', 'text': 'label'}]), [])

    def test_observation_records_pack_menu_and_current_hud_runs(self) -> None:
        session = FakeSession({'screen': {'class': 'ContainerScreen', 'title': '\ue123 Skills',
                                         'titleRuns': [{'font': 'adapt:pack', 'text': '\ue123'}]},
                               'events': {'actionbar': [
                                   {'time': 0, 'textRuns': [{'font': 'adapt:hud', 'text': '\ue120'}]},
                               ]}})
        observed = proof_lane.PackObservation(session)
        self.assertEqual(observed.state(), session.current)
        self.assertEqual(set(observed.witnesses), {'menu'})
        session.current['events']['actionbar'].append(
            {'time': observed.started_at_ms + 1, 'tick': 10, 'text': 'notice', 'textRuns': [{'font': 'adapt:hud', 'text': '\ue120'}]})
        observed.state()
        self.assertEqual(observed.witnesses['hud']['fonts'], ['adapt:hud'])
        observed.start()
        self.assertEqual(observed.witnesses, {})

    def test_loaded_pack_requires_the_renderer_for_the_case(self) -> None:
        result = {'status': 'pass', 'evidence': {'control': {'ran': True}}}
        menu = {'menu': {'fonts': ['adapt:pack']}}
        packs = ['server/1']
        self.assertEqual(proof_lane.pack_verdict('ui:check:ledger-pack-native', result, packs, packs, menu)['status'], 'pass')
        self.assertEqual(proof_lane.pack_verdict('ui:check:hud-refusal-pack', result, packs, packs, menu)['status'], 'fail')
        self.assertEqual(proof_lane.pack_verdict('ui:check:ledger-pack-native', result, packs, [], menu)['status'], 'fail')
        invalid = {'status': 'blocked', 'evidence': {'reason': 'no pack'}}
        self.assertEqual(proof_lane.pack_verdict('ui:x', invalid, [], [], {})['status'], 'blocked')


class MergeAndSelect(unittest.TestCase):
    def test_merge_results_should_keep_latest_finished_when_files_disagree(self) -> None:
        with tempfile.TemporaryDirectory() as folder:
            root: Path = Path(folder)
            (root / 'a-shard-1.json').write_text(json.dumps({'results': {'x': {'status': 'pass', 'finishedAt': '2026-12-06T01:00:00.000Z'}}}))
            (root / 'b-client.json').write_text(json.dumps({'results': {'x': {'status': 'fail', 'finishedAt': '2026-12-05T01:00:00.000Z'}}}))
            (root / 'c-broken.json').write_text('{not json')
            merged: dict = proof_lane.merge_results(root)
        self.assertEqual(merged['x']['status'], 'pass')

    def test_select_should_skip_pass_with_unchanged_hash_unless_forced(self) -> None:
        ledger: dict = {'ui:a': entry('ui:a'), 'ui:b': entry('ui:b')}
        control: dict = {'control': {'ran': True, 'setupOk': True, 'measure': 'opens', 'positive': True, 'negative': False, 'differs': True}}
        merged: dict = {'ui:a': {'status': 'pass', 'code_hash': 'h1', 'evidence': control}, 'ui:b': {'status': 'pass', 'code_hash': 'old', 'evidence': control}}
        hashes: dict = {'ui:a': 'h1', 'ui:b': 'h2'}
        run, skipped = proof_lane.select(['ui:a', 'ui:b'], ledger, merged, hashes, False, False)
        self.assertEqual(run, ['ui:b'])
        self.assertEqual(skipped[0]['id'], 'ui:a')
        forced, _ = proof_lane.select(['ui:a', 'ui:b'], ledger, merged, hashes, False, True)
        self.assertEqual(forced, ['ui:a', 'ui:b'])

    def test_select_should_rerun_an_unchanged_pass_without_a_differing_control(self) -> None:
        ledger: dict = {'ui:a': entry('ui:a'), 'ui:b': entry('ui:b')}
        merged: dict = {'ui:a': {'status': 'pass', 'code_hash': 'h1'},
                        'ui:b': {'status': 'pass', 'code_hash': 'h2', 'evidence': {'control': {**{'ran': True, 'setupOk': True, 'measure': 'opens', 'positive': True, 'negative': False, 'differs': True}, 'setupOk': False}}}}
        hashes: dict = {'ui:a': 'h1', 'ui:b': 'h2'}
        self.assertEqual(proof_lane.select(['ui:a', 'ui:b'], ledger, merged, hashes, False, False)[0], ['ui:a', 'ui:b'])
        self.assertEqual(proof_lane.select(['ui:a', 'ui:b'], ledger, merged, hashes, True, False)[0], ['ui:a', 'ui:b'])

    def test_select_should_keep_only_fail_and_blocked_when_only_failed(self) -> None:
        ledger: dict = {name: entry(name) for name in ('ui:a', 'ui:b', 'ui:c', 'ui:d')}
        merged: dict = {'ui:a': {'status': 'fail'}, 'ui:b': {'status': 'blocked'},
                        'ui:c': {'status': 'pass', 'code_hash': 'z', 'evidence': {'control': {'ran': True, 'setupOk': True, 'measure': 'opens', 'positive': True, 'negative': False, 'differs': True}}}}
        run, _ = proof_lane.select(list(ledger), ledger, merged, {}, True, False)
        self.assertEqual(run, ['ui:a', 'ui:b'])

    def test_select_should_credit_a_multi_platform_id_only_to_the_platform_it_ran_on(self) -> None:
        control: dict = {'ran': True, 'setupOk': True, 'measure': 'opens', 'positive': True, 'negative': False, 'differs': True}
        ledger: dict = {'race:a': entry('race:a', kind='race'), 'ui:a': entry('ui:a')}
        paper: dict = {'status': 'pass', 'code_hash': 'h', 'platform': 'paper', 'lane': 'client', 'evidence': {'control': control},
                       'finishedAt': '2026-12-06T01:00:00.000Z'}
        merged: dict = {'race:a': paper, 'ui:a': paper}
        laned: dict = {'race:a': {'paper/client': paper}, 'ui:a': {'paper/client': paper}}
        required: dict = {'race:a': {'rule': 'ledger-platforms', 'lanes': [{'lane': 'client', 'platform': 'paper'}, {'lane': 'client', 'platform': 'folia'}]}}
        hashes: dict = {'race:a': 'h', 'ui:a': 'h'}
        on_folia, _ = proof_lane.select(['race:a', 'ui:a'], ledger, merged, hashes, False, False, {'platform': 'folia', 'lane': 'client'}, required, laned)
        self.assertEqual(on_folia, ['race:a'])
        on_paper, _ = proof_lane.select(['race:a', 'ui:a'], ledger, merged, hashes, False, False, {'platform': 'paper', 'lane': 'client'}, required, laned)
        self.assertEqual(on_paper, [])

    def test_select_should_not_credit_a_result_without_a_platform_to_a_multi_platform_lane(self) -> None:
        control: dict = {'ran': True, 'setupOk': True, 'measure': 'opens', 'positive': True, 'negative': False, 'differs': True}
        unrecorded: dict = {'status': 'pass', 'code_hash': 'h', 'lane': 'client', 'platform': None, 'evidence': {'control': control}}
        required: dict = {'race:a': {'rule': 'ledger-platforms', 'lanes': [{'lane': 'client', 'platform': 'paper'}, {'lane': 'client', 'platform': 'folia'}]}}
        run, _ = proof_lane.select(['race:a'], {'race:a': entry('race:a', kind='race')}, {'race:a': unrecorded}, {'race:a': 'h'}, False, False,
                                   {'platform': 'paper', 'lane': 'client'}, required, {'race:a': {'?/client': unrecorded}})
        self.assertEqual(run, ['race:a'])

    def test_lane_results_should_keep_the_latest_result_per_platform_and_lane(self) -> None:
        with tempfile.TemporaryDirectory() as folder:
            root: Path = Path(folder)
            (root / 'a-client.json').write_text(json.dumps({'shard': 'client', 'results': {'x': {'status': 'pass', 'platform': 'paper', 'finishedAt': '2026-12-06T01:00:00.000Z'}}}))
            (root / 'b-client.json').write_text(json.dumps({'shard': 'client', 'results': {'x': {'status': 'fail', 'platform': 'folia', 'finishedAt': '2026-12-06T02:00:00.000Z'}}}))
            (root / 'c-shard-1.json').write_text(json.dumps({'shard': 1, 'results': {'x': {'status': 'pass', 'finishedAt': '2026-12-06T03:00:00.000Z'}}}))
            found: dict = proof_lane.lane_results(root)
        self.assertEqual(sorted(found['x']), ['?/bot', 'folia/client', 'paper/client'])
        self.assertEqual(found['x']['folia/client']['status'], 'fail')

    def test_select_should_refuse_ids_outside_the_lane(self) -> None:
        ledger: dict = {'adapt:x': entry('adapt:x', kind='perk', harness='mineflayer')}
        run, skipped = proof_lane.select(['adapt:x'], ledger, {}, {}, False, False)
        self.assertEqual(run, [])
        self.assertIn('not a real-client lane id', skipped[0]['reason'])

    def test_report_name_should_match_ledger_run_sanitizing(self) -> None:
        self.assertEqual(proof_lane.report_name('adapt:backpack#slots#bp_worn_layer'), 'adapt_backpack_slots_bp_worn_layer')

    def test_read_ids_should_accept_comma_lists_and_files(self) -> None:
        self.assertEqual(proof_lane.read_ids('ui:a,ui:b'), ['ui:a', 'ui:b'])
        with tempfile.NamedTemporaryFile('w', suffix='.ids', delete=False) as handle:
            handle.write('# comment\nui:a\n\nui:b\n')
        self.assertEqual(proof_lane.read_ids(handle.name), ['ui:a', 'ui:b'])
        Path(handle.name).unlink()

    def test_recorder_should_write_results_and_report_after_every_id(self) -> None:
        with tempfile.TemporaryDirectory() as folder:
            original: Path = proof_lane.PROJECT
            proof_lane.PROJECT = Path(folder)
            try:
                recorder = proof_lane.Recorder('r1', {'ui:a': entry('ui:a')}, {'ui:a': 'h'}, 'test')
                recorder.record('ui:a', {'status': 'blocked', 'evidence': {'reason': 'why', 'ui': {'big': True}}}, 0.0, [])
                document: dict = json.loads((Path(folder) / 'build/proof/results/r1-client.json').read_text())
                report: dict = json.loads(Path(document['results']['ui:a']['report']).read_text())
            finally:
                proof_lane.PROJECT = original
        self.assertEqual(document['results']['ui:a']['status'], 'blocked')
        self.assertNotIn('ui', document['results']['ui:a']['evidence'])
        self.assertEqual(report['evidence']['ui'], {'big': True})
        self.assertEqual(report['code_hash'], 'h')

    def test_enforce_control_should_refuse_a_pass_unless_the_control_set_up_and_measured_a_difference(self) -> None:
        valid: dict = {'ran': True, 'setupOk': True, 'measure': 'opens', 'positive': True, 'negative': False, 'differs': True}
        good: dict = {'status': 'pass', 'evidence': {'control': valid}}
        self.assertIs(proof_lane.enforce_control(good), good)
        cases: list[tuple[object, str]] = [
            (None, proof_lane.NO_CONTROL_REASON), ({}, proof_lane.NO_CONTROL_REASON), ({**valid, 'ran': 1}, proof_lane.NO_CONTROL_REASON), ('ran', proof_lane.NO_CONTROL_REASON),
            ({**valid, 'setupOk': False}, proof_lane.SETUP_FAILED_REASON), ({**valid, 'setupOk': None}, proof_lane.SETUP_FAILED_REASON),
            ({**valid, 'measure': ''}, proof_lane.NO_DIFFERENCE_REASON), ({**valid, 'negative': None}, proof_lane.NO_DIFFERENCE_REASON),
            ({**valid, 'positive': {'error': 'timeout'}}, proof_lane.NO_DIFFERENCE_REASON), ({**valid, 'differs': False}, proof_lane.NO_DIFFERENCE_REASON),
            ({**valid, 'negative': True}, proof_lane.NO_DIFFERENCE_REASON), ({**valid, 'positive': [1], 'negative': [1]}, proof_lane.NO_DIFFERENCE_REASON)]
        for control, reason in cases:
            evidence: dict = {'observed': 2} if control is None else {'observed': 2, 'control': control}
            refused: dict = proof_lane.enforce_control({'status': 'pass', 'evidence': evidence})
            self.assertEqual((refused['status'], refused['evidence']['reason'], refused['evidence']['observed']), ('fail', reason, 2), repr(control))
        self.assertEqual(proof_lane.enforce_control({'status': 'pass'})['status'], 'fail')
        complete: dict = {'ok': True, 'complete': True, 'required': ['effects'], 'fields': ['effects', 'tick']}
        absent: dict = {**valid, 'positive': 1, 'negative': 'absent', 'snapshots': {'negative': complete}}
        inferred: dict = {**valid, 'positive': 3, 'negative': 0, 'absent': ['negative'], 'snapshots': {'negative': complete}}
        self.assertIsNone(proof_lane.control_problem(absent))
        self.assertIsNone(proof_lane.control_problem(inferred))
        for snapshot in (None, {**complete, 'ok': False}, {**complete, 'complete': False}, {**complete, 'error': 'timeout', 'ok': None},
                         {**complete, 'fields': []}, {**complete, 'required': None}):
            self.assertEqual(proof_lane.control_problem({**absent, 'snapshots': {'negative': snapshot}}), proof_lane.NO_DIFFERENCE_REASON, repr(snapshot))
            self.assertEqual(proof_lane.control_problem({**inferred, 'snapshots': {'negative': snapshot}}), proof_lane.NO_DIFFERENCE_REASON, repr(snapshot))
        self.assertEqual(proof_lane.control_problem({**absent, 'snapshots': {'positive': complete}}), proof_lane.NO_DIFFERENCE_REASON)
        blocked: dict = {'status': 'blocked', 'evidence': {'reason': 'needs gloss'}}
        self.assertIs(proof_lane.enforce_control(blocked), blocked)

    def test_recorder_should_record_a_pass_without_control_as_fail(self) -> None:
        with tempfile.TemporaryDirectory() as folder:
            original: Path = proof_lane.PROJECT
            proof_lane.PROJECT = Path(folder)
            try:
                recorder = proof_lane.Recorder('r1', {'ui:a': entry('ui:a')}, {'ui:a': 'h'}, 'test')
                summary: dict = recorder.record('ui:a', {'status': 'pass', 'evidence': {'opened': True}}, 0.0, [])
                report: dict = json.loads(Path(summary['report']).read_text())
            finally:
                proof_lane.PROJECT = original
        self.assertEqual((summary['status'], report['status']), ('fail', 'fail'))
        self.assertEqual(report['evidence']['reason'], proof_lane.NO_CONTROL_REASON)


class Slots(unittest.TestCase):
    def test_proof_slot_should_take_a_free_slot_and_reclaim_a_dead_owner(self) -> None:
        with tempfile.TemporaryDirectory() as folder:
            root: Path = Path(folder)
            (root / '1').mkdir()
            (root / '1' / 'pid').write_text(str(os.getppid()))
            (root / '2').mkdir()
            (root / '2' / 'pid').write_text('999999')
            first = proof_lane.ProofSlot(root, limit=2, poll=0.01)
            self.assertFalse(first.try_acquire())
            self.assertFalse((root / '2').exists())
            self.assertTrue(first.try_acquire())
            self.assertEqual(first.slot, root / '2')
            self.assertEqual((root / '2' / 'pid').read_text(), str(os.getpid()))
            second = proof_lane.ProofSlot(root, limit=2, poll=0.01)
            self.assertFalse(second.try_acquire())
            first.release()
            self.assertFalse((root / '2').exists())
            self.assertTrue((root / '1').exists())


class NativeKeysTest(unittest.TestCase):
    def test_hud_key_cancel_assign_and_reset(self) -> None:
        import proof_ui_cases_g5 as keys
        import proof_ui_checks

        key_id = 'adapt:open_hud_editor'

        class KeysSession(FakeSession):
            binding = 'f6'
            listening = False

            def op(self, operation_name: str, /, timeout: float = 30, **values: object) -> dict:
                if operation_name == 'key':
                    pressed = values['name']
                    if self.listening:
                        self.listening = False
                        if pressed != 'escape':
                            self.binding = pressed
                    elif pressed == 'escape':
                        self.current.clear()
                    elif pressed == self.binding:
                        self.current['screen'] = {'class': 'MinecraftUiScreen', 'title': 'Edit HUD'}
                return super().op(operation_name, timeout, **values)

            def tree(self, _context: object) -> dict:
                widgets = [{'id': 'keys:name:' + key_id, 'label': 'Edit HUD'},
                           {'id': 'keys:key:' + key_id, 'label': self.binding.upper() if self.binding else 'Not Bound'}]
                if self.binding:
                    widgets.append({'id': 'keys:reset:' + key_id})
                return {'screen': 'adapt-keys', 'state': {'listening': key_id if self.listening else ''}, 'widgets': widgets}

        for reset_value in ('', 'f6'):
            with self.subTest(reset_value=reset_value):
                session = KeysSession()
                ctx = proof_cases.CaseContext(session, pb.DemoAdapter(session), pb.StudioRcon(session), None,
                                              'A', Path('.'), [], lambda _line: None)  # type: ignore[arg-type]

                def press(context: object, button: dict) -> dict:
                    if button['id'] == 'keys:reset:' + key_id:
                        session.binding = reset_value
                    else:
                        self.assertEqual(button['id'], 'keys:key:' + key_id)
                        session.listening = True
                    return session.tree(context)

                with (mock.patch.object(keys.proof_ui_cases_g4, 'start'),
                      mock.patch.object(keys, 'open_keys', lambda context, _check: session.tree(context)),
                      mock.patch.object(keys.proof_ui_cases_g2, 'ui', session.tree),
                      mock.patch.object(keys.proof_ui_cases_g2, 'press', press),
                      mock.patch.object(keys, 'shot', return_value='keys.png'),
                      mock.patch.object(keys.time, 'sleep')):
                    outcome = proof_ui_checks.run(ctx, entry('ui:check:player-keys-native', surface='native'))
                if reset_value:
                    self.assertEqual(outcome['status'], 'fail')
                    self.assertIn('Reset did not persist', outcome['evidence']['error'])
                else:
                    self.assertEqual(outcome['status'], 'pass', outcome['evidence'])
                    self.assertEqual(outcome['evidence']['control']['positive']['title'], 'Edit HUD')
                    self.assertIsNone(outcome['evidence']['control']['negative']['class'])
                    self.assertEqual(outcome['evidence']['facts']['resetKeyAfterReopen'], 'Not Bound')
                self.assertEqual(session.binding, 'f6')


class Routing(unittest.TestCase):
    def test_surface_should_route_demo_masterwork_pack_and_guards(self) -> None:
        self.assertEqual(proof_cases.surface(entry('ui:learn', existing_scenario='demo:ui/learn')), 'native')
        self.assertEqual(proof_cases.surface(entry('ui:capstone-buy', harness='both')), 'native')
        self.assertEqual(proof_cases.surface(entry('ui:server-pack-menus', harness='mineflayer')), 'pack')
        self.assertEqual(proof_cases.surface(entry('adapt:knowledge_orb#guard_click_into_furnace', kind='item-interaction')), 'native')
        self.assertEqual(proof_cases.surface(entry('adapt:chalk/wand#chalk_sneak_air', kind='item-interaction')), 'native')
        self.assertEqual(proof_cases.surface(entry('adapt:backpack#bundle#bp_worn_layer', kind='item-interaction')), 'modded')
        self.assertEqual(proof_cases.surface(entry('adapt:architect/gravity_shift', kind='adaptation')), 'modded')
        self.assertEqual(proof_cases.surface(entry('adapt:architect/gravity_shift/masterwork', kind='masterwork-bonus')), 'modded')
        self.assertEqual(proof_cases.surface(entry('architect.high-steel#gravity-shift-member', kind='mastery')), 'modded')
        self.assertEqual(proof_cases.surface(entry('adapt:other#unknown_gesture', kind='item-interaction')), 'none')
        self.assertEqual(proof_cases.surface(entry('ui:check:masterwork-perk-shown-pack', surface='pack')), 'pack')

    def test_surface_should_split_the_bandolier_cycle_by_platform(self) -> None:
        self.assertEqual(proof_cases.surface(entry('adapt:brewing/tool/bandolier#band_cycle', kind='item-interaction')), 'native')
        self.assertEqual(proof_cases.surface(entry('adapt:brewing/tool/bandolier#band_cycle_keybind', kind='item-interaction')), 'modded')

    def test_every_modded_id_should_have_a_modded_case(self) -> None:
        import proof_modded
        self.assertEqual(sorted(proof_cases.MODDED_IDS - proof_modded.CASES.keys()), [])

    def test_bandolier_step_should_wrap_both_ways(self) -> None:
        import proof_modded
        self.assertEqual(proof_modded.bandolier_step(2, 3, 1), 0)
        self.assertEqual(proof_modded.bandolier_step(0, 3, -1), 2)
        self.assertIsNone(proof_modded.bandolier_step(None, 3, 1))
        self.assertIsNone(proof_modded.bandolier_step(1, 0, 1))

    def test_surface_should_route_ui_checks_by_their_surface(self) -> None:
        for name in ('chest', 'pack', 'native'):
            self.assertEqual(proof_cases.surface(entry('ui:check:x-' + name, surface=name)), name)

    def test_control_should_compute_differs_from_the_observed_values(self) -> None:
        self.assertTrue(proof_cases.control('x', {'a': [1, 2]}, {'a': [1]})['differs'])
        same: dict = proof_cases.control('x', {'b': 1, 'a': None}, {'a': None, 'b': 1})
        self.assertFalse(same['differs'])
        self.assertTrue(same['ran'])

    def test_without_iris_should_move_iris_feller_beats_to_a_stand_in(self) -> None:
        body: dict = {'beats': [{'verb': 'point', 'widget': 'kept:adapt:axe/iris_feller'}, {'verb': 'wait', 'ticks': 3}]}
        moved: dict = proof_cases.without_iris(body)
        self.assertEqual(moved['beats'][0]['widget'], 'kept:adapt:axe/drop_to_inventory')
        self.assertEqual(moved['beats'][1], {'verb': 'wait', 'ticks': 3})

    def test_studio_gui_should_scale_a_retina_framebuffer_to_640_by_360(self) -> None:
        class Scaling(FakeSession):
            def op(self, operation_name: str, /, timeout: float = 30, **values: object) -> dict:
                if operation_name == 'gui-scale':
                    scale: int = int(values['scale'])
                    self.current['window'].update(guiScaleOption=scale, scaledWidth=2560 // scale, scaledHeight=1440 // scale)
                return super().op(operation_name, timeout, **values)

            def wait(self, predicate: object, label: str, timeout: float = 60) -> dict:
                assert predicate(self.current), label  # type: ignore[operator]
                return self.current

        session = Scaling({'window': {'width': 2560, 'height': 1440, 'guiScaleOption': 2, 'scaledWidth': 1280, 'scaledHeight': 720}})
        context = proof_cases.CaseContext(session, pb.DemoAdapter(session), None, None, 'A', Path('.'), [], lambda line: None)  # type: ignore[arg-type]
        self.assertEqual(proof_cases.studio_gui(context), 2)
        self.assertEqual(session.ops[-1], {'op': 'gui-scale', 'scale': 4})

    def test_give_id_should_read_the_obtain_line(self) -> None:
        item: dict = {'obtain': 'Command: /adapt orb xp; /adapt give engine/experience_orb/<skill> (GiveCatalog)'}
        self.assertEqual(proof_cases.give_id(item, {}), 'engine/experience_orb/swords')
        self.assertEqual(proof_cases.give_id({'obtain': 'Packing an owned golem'}, {}), '')

    def test_item_names_should_prefer_the_obtain_id_then_the_first_variant(self) -> None:
        self.assertEqual(proof_cases.item_names({'obtain': '/adapt give crafting/backpack; mode'}, {'item': 'adapt:backpack#slots'}),
                         ['crafting/backpack', 'adapt:backpack'])
        self.assertEqual(proof_cases.item_names(None, {'item': 'golemancy:core/<guardian|gatherer>'}), ['golemancy:core/guardian'])
        self.assertEqual(proof_cases.item_names(None, {'item': 'adapt:swords/tool/whetstone[/serrated|keen]'}),
                         ['adapt:swords/tool/whetstone/serrated'])
        self.assertEqual(proof_cases.item_names(None, {'item': 'golemancy:dormant_golem (frost|copper)'}), ['golemancy:dormant_golem/frost'])
        self.assertEqual(proof_cases.item_names(None, {'item': 'golemancy:rune/<swiftness|might>/<1-3>'}), ['golemancy:rune/swiftness/1'])
        self.assertEqual(proof_cases.item_names(None, {'item': 'adapt:chalk/straightedge|polyline'}), ['adapt:chalk/straightedge'])

    def test_changes_should_report_only_moved_numbers(self) -> None:
        self.assertEqual(proof_cases.changes({'swords': {'k': 50, 'x': 1}}, {'swords': {'k': 30, 'x': 1}}), {'/swords/k': -20.0})

    def test_scenario_body_should_resolve_ui_and_ability_specs(self) -> None:
        name, body = proof_cases.scenario_body('demo:ui/learn')
        self.assertEqual(name, 'ui-learn')
        self.assertIsNotNone(body)
        ability, found = proof_cases.scenario_body('demo:abilities/stealth#taming-2')
        self.assertEqual(ability, 'stealth#taming-2')
        self.assertIsNotNone(found)
        upgrade, written = proof_cases.scenario_body('demo:upgrades/discovery#adapt:discovery/upgrade/omniscience')
        self.assertEqual(upgrade, 'adapt:discovery/upgrade/omniscience')
        self.assertIsNotNone(written)

    def test_native_upgrades_should_be_lane_ids_on_the_native_surface(self) -> None:
        for identifier, spec in (('adapt:crafting/upgrade/field_workshop', 'demo:upgrades/crafting#adapt:crafting/upgrade/field_workshop'),
                                 ('adapt:discovery/upgrade/omniscience', 'demo:upgrades/discovery#adapt:discovery/upgrade/omniscience')):
            row: dict = entry(identifier, kind='mutation-upgrade', harness='both', existing_scenario=spec)
            self.assertTrue(proof_lane.lane_entry(row))
            self.assertEqual(proof_cases.surface(row), 'native')
        other: dict = entry('adapt:axes/upgrade/worldsplitter', kind='mutation-upgrade', harness='both',
                            existing_scenario='demo:upgrades/axes#adapt:axes/upgrade/worldsplitter')
        self.assertFalse(proof_lane.lane_entry(other))


class Adapter(unittest.TestCase):
    def test_keybind_should_press_the_default_chord(self) -> None:
        session = FakeSession()
        pb.DemoAdapter(session).command('keybind', name='key.adapt.open_skills')
        self.assertEqual(session.ops[-1], {'op': 'key', 'name': 'slash', 'mods': ['shift'], 'action': 'tap'})

    def test_mouse_click_should_land_where_the_cursor_was_pointed(self) -> None:
        session = FakeSession()
        adapter = pb.DemoAdapter(session)
        adapter.command('cursor', x=120.5, y=60.0, ticks=8)
        adapter.command('mouse', action='click', button=0)
        self.assertEqual(session.ops[-1], {'op': 'click', 'x': 120.5, 'y': 60.0, 'button': 'left', 'mods': [], 'count': 1})

    def test_keys_should_hold_actions_and_tap_the_rest(self) -> None:
        session = FakeSession()
        pb.DemoAdapter(session).command('keys', sneak=True, swapHands=True, leaseTicks=12)
        self.assertEqual(session.ops, [{'op': 'hold', 'action': 'sneak', 'down': True, 'ticks': 12},
                                       {'op': 'key', 'name': 'f', 'mods': [], 'action': 'tap'}])

    def test_window_shift_should_shift_click_the_named_slot(self) -> None:
        session = FakeSession({'screen': {'class': 'x.EnchantmentScreen', 'left': 100, 'top': 50,
                                          'slots': [{'index': 29, 'x': 116, 'y': 192}]}})
        pb.DemoAdapter(session).command('window', action='shift', slot=29)
        self.assertEqual(session.ops[-1], {'op': 'click', 'x': 116.0, 'y': 192.0, 'button': 'left', 'mods': ['shift'], 'count': 1})

    def test_window_button_should_click_the_enchanting_row(self) -> None:
        session = FakeSession({'screen': {'class': 'x.EnchantmentScreen', 'left': 100, 'top': 50, 'slots': []}})
        pb.DemoAdapter(session).command('window', action='button', index=1)
        self.assertEqual((session.ops[-1]['x'], session.ops[-1]['y']), (214.0, 92.5))

    def test_unknown_operations_should_raise_unsupported(self) -> None:
        adapter = pb.DemoAdapter(FakeSession())
        with self.assertRaises(pb.Unsupported):
            adapter.command('anvil-name', text='x')
        with self.assertRaises(pb.Unsupported):
            adapter.command('window', action='button', index=1)

    def test_demo_state_should_reshape_screen_slots_and_cursor(self) -> None:
        raw: dict = {'ticks': 7, 'screen': {'class': 'x.ContainerScreen', 'title': 'Golem Roster',
                                            'slots': [{'index': 0, 'x': 248, 'y': 131, 'name': 'Copper Golem (Gatherer)'}]},
                     'window': {'cursorX': 250.0, 'cursorY': 130.0}, 'player': {'x': 1, 'y': 2, 'z': 3}}
        shaped: dict = pb.demo_state(raw)
        self.assertEqual(shaped['screenTitle'], 'Golem Roster')
        self.assertEqual(shaped['container']['slots'][0]['screenX'], 248)
        self.assertEqual(shaped['cursor'], {'x': 250.0, 'y': 130.0})
        self.assertEqual(shaped['ticks'], 7)

    def test_proof_reply_should_join_chunks_and_surface_errors(self) -> None:
        chunks: str = 'ADAPT_QA PROOF t1 0 2 {"a":\nADAPT_QA PROOF t1 1 2 1}\nADAPT_QA PROOF t2 0 1 {}'
        self.assertEqual(pb.proof_reply(chunks, 't1'), ({'a': 1}, ''))
        self.assertEqual(pb.proof_reply('ADAPT_QA ERROR proof give t3: No give item x', 't3'), (None, 'No give item x'))
        self.assertEqual(pb.proof_reply('ADAPT_QA PROOF t4 0 2 {', 't4'), (None, ''))

    def test_proof_should_return_none_when_the_fixture_refuses_the_console(self) -> None:
        refused = pb.StudioRcon(FakeSession(replies={'adaptqa proof': 'ADAPT_QA ERROR operator player required'}))
        self.assertIsNone(pb.proof(refused, 'probe', 'p'))

    def test_studio_rcon_should_raise_on_fixture_errors(self) -> None:
        with self.assertRaises(RuntimeError):
            pb.StudioRcon(FakeSession(replies={'adaptqa': 'ADAPT_QA ERROR nope'})).command('adaptqa demo set arena')


class MasteryCombine(unittest.TestCase):
    def test_combined_control_should_back_a_pass_when_both_halves_do(self) -> None:
        half: dict = {'ran': True, 'setupOk': True, 'measure': 'state', 'differs': True, 'positive': {'s': 1}, 'negative': {'s': 0}}
        with tempfile.TemporaryDirectory() as folder:
            report: Path = Path(folder) / 'native.json'
            report.write_text(json.dumps({'evidence': {'nativeBuy': 'pass', 'control': half}}))
            recorder = type('R', (), {'document': {'results': {proof_lane.MASTERY_CARD: {'report': str(report)}}}})()
            combined: dict = proof_lane.combine_mastery(recorder, {'status': 'pass', 'evidence': {'control': half}})
        self.assertEqual(combined['status'], 'pass')
        self.assertIsNone(proof_lane.control_problem(combined['evidence']['control']))

    def test_combined_control_should_fail_setup_when_one_half_did(self) -> None:
        good: dict = {'ran': True, 'setupOk': True, 'measure': 'state', 'differs': True, 'positive': {'s': 1}, 'negative': {'s': 0}}
        with tempfile.TemporaryDirectory() as folder:
            report: Path = Path(folder) / 'native.json'
            report.write_text(json.dumps({'evidence': {'nativeBuy': 'pass', 'control': {**good, 'setupOk': False}}}))
            recorder = type('R', (), {'document': {'results': {proof_lane.MASTERY_CARD: {'report': str(report)}}}})()
            combined: dict = proof_lane.combine_mastery(recorder, {'status': 'pass', 'evidence': {'control': good}})
        self.assertEqual(proof_lane.control_problem(combined['evidence']['control']), proof_lane.SETUP_FAILED_REASON)


class ControlledScenarios(unittest.TestCase):
    UPGRADE: str = 'adapt:golemancy/upgrade/runeforged'
    SPEC: str = 'demo:upgrades/golemancy#adapt:golemancy/upgrade/runeforged'

    def take(self, status: str, verdicts: list[tuple[str, str, object]]) -> dict:
        return proof_cases.outcome(status, checks=[{'probe': probe, 'verdict': verdict, 'after': after} for probe, verdict, after in verdicts])

    def run_with(self, without: dict, written: dict) -> dict:
        from unittest import mock
        with mock.patch.object(proof_cases, 'demo_scenario', side_effect=[without, written]), mock.patch.object(proof_cases, 'reset_client'):
            return proof_cases.controlled_scenario(None, entry(self.UPGRADE, kind='mutation-upgrade', harness='both', existing_scenario=self.SPEC), self.SPEC)  # type: ignore[arg-type]

    def test_controlled_and_window_rows_should_be_lane_ids_with_their_surface(self) -> None:
        upgrade: dict = entry(self.UPGRADE, kind='mutation-upgrade', harness='both', existing_scenario=self.SPEC)
        self.assertTrue(proof_lane.lane_entry(upgrade))
        self.assertEqual(proof_cases.surface(upgrade), 'native')
        self.assertEqual(proof_cases.blocked_reason(upgrade), '')
        for identifier in proof_cases.GOLEM_WINDOW:
            window: dict = entry(identifier, kind='item-interaction', harness='mineflayer')
            self.assertTrue(proof_lane.lane_entry(window))
            self.assertEqual(proof_cases.surface(window), 'chest')

    def test_drop_learn_should_remove_only_the_target_learn_grant(self) -> None:
        _, body = proof_cases.scenario_body(self.SPEC)
        self.assertIsNotNone(body)
        kept: list[str] = proof_cases.drop_learn(self.UPGRADE)(body)['grants']
        self.assertEqual([grant for grant in body['grants'] if grant not in kept], ['adaptqa demo learn {actor} adapt:golemancy/upgrade/runeforged 3'])

    def test_controlled_scenario_should_pass_when_the_control_take_fails_an_effect(self) -> None:
        result: dict = self.run_with(self.take('fail', [('fired', 'FAIL stamp', 0), ('command', 'FAIL ingots', 'contents: 0b')]),
                                     self.take('pass', [('fired', 'PASS stamp', 1), ('command', 'PASS ingots', 'contents: 1b')]))
        self.assertEqual(result['status'], 'pass')
        self.assertIsNone(proof_lane.control_problem(result['evidence']['control']))

    def test_controlled_scenario_should_fail_when_only_the_cooldown_stamp_differs(self) -> None:
        result: dict = self.run_with(self.take('fail', [('fired', 'FAIL stamp', 0), ('command', 'PASS ingots', 'contents: 1b')]),
                                     self.take('pass', [('fired', 'PASS stamp', 1), ('command', 'PASS ingots', 'contents: 1b')]))
        self.assertEqual(result['status'], 'fail')
        self.assertIn('still passed every effect assertion', result['evidence']['error'])

    def take_with_failing_beat(self, control_take: bool) -> dict:
        from types import SimpleNamespace
        from unittest import mock
        import assertions
        import beats
        session = FakeSession(state={})
        adapter = SimpleNamespace(log=[], command=lambda *args, **values: {}, raw=lambda: {})
        rcon = SimpleNamespace(history=[], lenient=lambda text: 'CuhAdaptQa has the following entity data: {}', server_log=None)
        ctx = proof_cases.CaseContext(session, adapter, rcon, SimpleNamespace(origin=(0, 0, 0)), 'CuhAdaptQa', Path('.'), [], lambda line: None)  # type: ignore[arg-type]
        built = SimpleNamespace(prelude=[], assertions=[{'text': 'the rune sits in the golem', 'probe': 'command'}], set='taming-field')
        with mock.patch.object(beats, 'run_beats', side_effect=RuntimeError('Inventory interaction requires an open container')), \
                mock.patch.object(beats, 'run_steps'), mock.patch.object(pb, 'wait_ticks_factory', return_value=lambda ticks: None), \
                mock.patch.object(assertions, 'capture', side_effect=[['Test passed'], ['Test passed']]), \
                mock.patch.object(assertions, 'judge', return_value=SimpleNamespace(ok=False, lines=['FAIL the rune sits in the golem'])), \
                mock.patch.object(proof_cases, 'safe_tree', return_value={}):
            return proof_cases.scenario_take(ctx, self.SPEC, built, control_take)

    def test_scenario_take_should_read_the_probes_of_a_control_take_whose_beat_failed(self) -> None:
        result: dict = self.take_with_failing_beat(True)
        self.assertEqual(result['status'], 'fail')
        self.assertIn('Inventory interaction requires an open container', result['evidence']['beatError'])
        self.assertEqual([check['verdict'] for check in result['evidence']['checks']], ['FAIL the rune sits in the golem'])

    def test_scenario_take_should_fail_a_written_take_on_a_failed_beat_without_probes(self) -> None:
        result: dict = self.take_with_failing_beat(False)
        self.assertEqual(result['status'], 'fail')
        self.assertTrue(result['evidence']['error'].startswith('beat failed: Inventory interaction'))
        self.assertNotIn('checks', result['evidence'])


class GolemWindowSlots(unittest.TestCase):
    """The Runeforged take clicks the golem window by menu slot: rows of 9 from the top, positions -4..4 from the centre."""
    GUI: Path = HERE.parents[4] / 'content/src/main/java/art/arcane/adapt/content/golem/gui/GolemGui.java'

    def constants(self) -> dict[str, int]:
        import re
        found: dict[str, int] = {}
        for name, expression in re.findall(r'static final int (\w+) = ([-\w +]+);', self.GUI.read_text()):
            terms: list[str] = [term.strip() for term in expression.split('+')]
            found[name] = sum(int(term) if term.lstrip('-').isdigit() else found[term] for term in terms)
        return found

    def test_golem_scale_should_read_the_scale_attribute_and_default_to_one(self) -> None:
        from types import SimpleNamespace
        import proof_golem_window

        def ctx(reply: str) -> SimpleNamespace:
            return SimpleNamespace(rcon=SimpleNamespace(lenient=lambda command: reply))

        self.assertEqual(proof_golem_window.golem_scale(ctx('Attribute Scale for Iron Golem is 0.36')), 0.36)
        self.assertEqual(proof_golem_window.golem_scale(ctx('No entity was found')), 1.0)

    def test_runeforged_clicks_should_hit_the_hotbar_the_rune_row_and_the_second_core(self) -> None:
        gui: dict[str, int] = self.constants()
        _, body = proof_cases.scenario_body(ControlledScenarios.SPEC)
        clicks: list[int] = [int(beat['slot']) for beat in body['beats'] if beat.get('verb') == 'window' and beat.get('action') == 'click']
        menu: int = gui['ROWS'] * 9
        self.assertEqual(clicks[0], menu + 27 + 3, 'the Ember rune in hotbar slot 3')
        self.assertEqual(clicks[1] // 9, gui['RUNE_ROW'], 'a socket on the rune row')
        self.assertEqual(clicks[2], menu + 27 + 4, 'the Guardian core in hotbar slot 4')
        self.assertEqual(clicks[3], gui['CORE_ROW'] * 9 + gui['SECOND_CORE_SLOT'] + 4, 'the second core socket')


class SkillPageLocales(unittest.TestCase):
    PREFIX_TITLE: str = '2720/10SwordsLevel 100Masterwork..MutateTechniqueWounds'

    def setUp(self) -> None:
        import proof_ui_cases_locale
        self.locale = proof_ui_cases_locale

    def test_judge_should_flag_the_pre_fix_cut_title(self) -> None:
        result: dict = self.locale.judge(self.PREFIX_TITLE, [], {'masterworked': 'Masterworked', 'mutate': 'Mutate', 'level': 'Level 100'},
                                         ('masterworked', 'mutate', 'level'))
        self.assertEqual(result['places'], {'masterworked': 'missing', 'mutate': 'title', 'level': 'title'})
        self.assertTrue(any('cut' in problem for problem in result['problems']))
        self.assertTrue(any("masterworked 'Masterworked'" in problem for problem in result['problems']))

    def test_judge_should_leave_a_cut_adaptation_name_to_the_list_overflow(self) -> None:
        wanted: dict[str, str] = self.locale.labels('ru_RU')
        title: str = 'МечиУр. 100Шедевр созданМутацияОкно ответного..Поток клинков'
        result: dict = self.locale.judge(title, [], wanted, ('masterworked', 'mutate', 'level'))
        self.assertEqual(result['problems'], [])
        self.assertEqual(result['cuts'], ['Окно ответного'])

    def test_judge_should_accept_a_wrapped_cyrillic_label_across_pen_shifts(self) -> None:
        wanted: dict[str, str] = self.locale.labels('ru_RU')
        title: str = 'МечиУр. 100ШедеврсозданМутация'
        result: dict = self.locale.judge(title, [], wanted, ('masterworked', 'mutate', 'level'))
        self.assertEqual(result['problems'], [])
        self.assertEqual(result['places']['masterworked'], 'title')

    def test_judge_should_want_japanese_labels_in_a_tooltip_not_the_title(self) -> None:
        wanted: dict[str, str] = {'masterworked': 'マスターワーク済み'}
        carried: list[dict] = [{'item': 'minecraft:paper', 'name': '剣', 'lore': ['§6マスターワーク済み', 'Parry']}]
        self.assertEqual(self.locale.judge('剣', carried, wanted, ('masterworked',))['problems'], [])
        self.assertTrue(self.locale.judge('マスターワーク済み', carried, wanted, ('masterworked',))['problems'])
        self.assertTrue(self.locale.judge('剣', [], wanted, ('masterworked',))['problems'])

    def test_labels_should_read_every_page_label_of_each_locale_bundle(self) -> None:
        for name in self.locale.LOCALES:
            self.assertEqual(set(self.locale.labels(name)), set(self.locale.KEYS), name)
        self.assertEqual(self.locale.labels('ru_RU')['level'], 'Ур. 100')

    def test_the_check_should_run_on_the_pack_surface(self) -> None:
        import proof_ui_checks
        self.assertIn('skill-page-locales-pack', proof_ui_checks.CASES)
        self.assertEqual(proof_cases.surface(entry('ui:check:skill-page-locales-pack', surface='pack')), 'pack')


class OfflineAdapt(unittest.TestCase):
    def test_seed_should_copy_bundles_and_disable_update_check(self) -> None:
        import offline_adapt
        with tempfile.TemporaryDirectory() as base:
            bundles: Path = Path(base) / 'bundles'
            server: Path = Path(base) / 'server'
            bundles.mkdir()
            (server / 'plugins' / 'Adapt').mkdir(parents=True)
            (bundles / 'de_DE.toml').write_text('x = 1\n')
            (server / 'plugins' / 'Adapt' / 'adapt.toml').write_text('[pack]\nport = 5\n')
            offline_adapt.seed(server, bundles)
            offline_adapt.seed(server, bundles)
            self.assertEqual((server / 'plugins/Adapt/languages/de_DE.toml').read_text(), 'x = 1\n')
            self.assertEqual((server / 'plugins/Adapt/adapt.toml').read_text(), 'autoUpdateCheck = false\n[pack]\nport = 5\n')


class LookEntity(unittest.TestCase):
    def context(self, target: dict):
        import types
        session = types.SimpleNamespace(state=lambda: {'player': {'target': target}})
        rcon = types.SimpleNamespace(lenient=lambda command: '[1.0d, 64.0d, 2.0d]')
        return types.SimpleNamespace(session=session, rcon=rcon, adapter=None)

    def test_look_entity_should_raise_when_the_crosshair_misses(self) -> None:
        import proof_ui_cases_g2 as g2
        from unittest import mock
        with mock.patch.object(g2, 'look_at', return_value={'type': 'MISS'}), mock.patch.object(g2.time, 'sleep'), \
                mock.patch.object(g2.time, 'monotonic', side_effect=[0.0, 1.0, 6.0, 7.0]):
            with self.assertRaisesRegex(RuntimeError, 'setup error'):
                g2.look_entity(self.context({'type': 'MISS'}), '@e[limit=1]')

    def test_look_entity_should_return_the_entity_target(self) -> None:
        import proof_ui_cases_g2 as g2
        from unittest import mock
        with mock.patch.object(g2, 'look_at', return_value={'type': 'ENTITY', 'name': 'wolf'}):
            self.assertEqual(g2.look_entity(self.context({}), '@e[limit=1]')['type'], 'ENTITY')


if __name__ == '__main__':
    unittest.main()
