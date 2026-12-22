import hashlib
import math
import random
import sys
import unittest
from collections.abc import Callable
from pathlib import Path
from unittest import mock

ROOT = Path(__file__).resolve().parents[5]
sys.path.insert(0, str(ROOT / 'bukkit' / 'src' / 'test' / 'demo'))
import beats
import choreography


class WaitForToastTest(unittest.TestCase):
    def test_waits_for_the_requested_live_toast(self) -> None:
        bridge = mock.Mock()
        wait = mock.Mock()
        bridge.command.side_effect = [
            {'ui': {'hud': {'model': {'toasts': [toast]}}}} for toast in
            [{'kind': 'UNLOCK'}, {'kind': 'LEVEL_UP', 'leaving': True}, {'kind': 'LEVEL_UP'}]]
        beat: dict = {'verb': 'waitUi', 'toast': 'LEVEL_UP', 'timeout': 3}
        self.assertEqual([], choreography.ui_beat_problems('waitUi', beat))
        beats.wait_ui(beat, bridge, wait)
        self.assertEqual(2, wait.call_count)

    def test_missing_toast_times_out(self) -> None:
        bridge = mock.Mock(command=mock.Mock(return_value={'ui': {}}))
        with self.assertRaises(beats.BeatTimeout):
            beats.wait_ui({'verb': 'waitUi', 'toast': 'LEVEL_UP', 'timeout': 2}, bridge, mock.Mock())


class LookAnglesTest(unittest.TestCase):
    def test_target_due_north_gives_yaw_180_pitch_0(self) -> None:
        yaw, pitch = beats.look_angles((0.5, 65.62, 0.5), (0.5, 65.62, -10.5))
        self.assertAlmostEqual(abs(yaw), 180.0, places=3)
        self.assertAlmostEqual(pitch, 0.0, places=3)

    def test_target_due_east_gives_yaw_minus_90(self) -> None:
        yaw, _ = beats.look_angles((0.0, 0.0, 0.0), (10.0, 0.0, 0.0))
        self.assertAlmostEqual(yaw, -90.0, places=3)

    def test_target_below_gives_positive_pitch(self) -> None:
        _, pitch = beats.look_angles((0.0, 10.0, 0.0), (0.0, 0.0, 10.0))
        self.assertAlmostEqual(pitch, 45.0, places=3)


def entry_with(steps: list[dict]) -> choreography.Entry:
    return choreography.Entry(id='x', set='arena', level=5, pre=[], beats=steps,
                              expect_sound=None, expect_particle=None, max_ticks=200, camera=None)


def aim_follows_looks(bridge: mock.MagicMock) -> None:
    """The real bridge publishes the logical aim of the last look in state.aim, and plans every pointer move (11 ticks here)."""
    def command(operation: str, **values: object) -> dict:
        if operation == 'look':
            bridge.state.return_value['aim'] = {'yaw': values['yaw'], 'pitch': values['pitch']}
        if operation == 'cursor':
            return {'moveTicks': 11}
        return {}
    bridge.command.side_effect = command


class RunBeatsTest(unittest.TestCase):
    def make_ctx(self) -> beats.BeatContext:
        bridge = mock.MagicMock()
        bridge.state.return_value = {'position': {'x': 0.5, 'y': 64.0, 'z': 0.5}, 'ticks': 100, 'events': []}
        aim_follows_looks(bridge)
        rcon = mock.MagicMock()
        return beats.BeatContext(bridge=bridge, rcon=rcon, actor='Magic_Psycho', origin=(0.0, 64.0, 0.0),
                                 wait_ticks=mock.MagicMock(), events_since=lambda tick: [])

    def test_combo_turn_leaves_time_for_the_next_hit(self):
        hit = dict(verb='click', key='attack')
        turn = dict(verb='look', style='pursuit', ticks=6, yaw=181, pitch=14)
        steps = [hit, turn, dict(verb='mark', name='wound'), hit, dict(turn, ticks=15), hit]
        planned = beats.recover_between_blows(steps)
        self.assertEqual(planned[1], dict(turn, recovery=10))
        self.assertEqual(planned[4], dict(turn, ticks=15, recovery=15))
        self.assertNotIn('recovery', turn)
        ctx = self.make_ctx()
        ctx.wait_until = mock.Mock()
        beats.run_beat(planned[1], ctx)
        ctx.wait_until.assert_called_with(110)

    def test_combo_does_not_retime_other_actions_or_an_opponent(self):
        hit = dict(verb='click', key='attack')
        turn = dict(verb='look', style='pursuit', ticks=6, yaw=181, pitch=14)
        for steps in ([hit, turn, dict(verb='slot', index=0)], [hit, dict(turn, actor='opponent'), hit],
                      [hit, dict(turn, style='saccade'), hit], [hit, turn, dict(verb='click', key='use')]):
            self.assertEqual(beats.recover_between_blows(steps), steps)

    def ledge_example(self):
        entry = entry_with([dict(verb='look', yaw=180, pitch=12),
                            dict(verb='waitFor', near=dict(target='tag:foe', within=4), timeout=60),
                            dict(verb='press', hold=['forward'], ticks=6),
                            dict(verb='waitFor', state='airborne', timeout=8),
                            dict(verb='lookAt', offset=[0.5, 0.9, -2.3]),
                            dict(verb='waitFor', crosshair='entity', timeout=8),
                            dict(verb='mark', name='trigger'), dict(verb='click', key='attack')])
        entry.pre.extend(['item replace entity {actor} weapon.mainhand with minecraft:mace',
                          'adaptqa demo walkin foe 0.5 0 -8.5 minecraft:husk'])
        from dataclasses import replace
        return replace(entry, set='kinetics-smash')

    def test_ledge_wait_uses_ground_distance_only_before_the_step(self):
        entry = self.ledge_example()
        plan = beats.ledge_strike(entry, entry.beats)
        ctx = self.make_ctx()
        ctx.bridge.state.return_value['position']['y'] = 69.0
        with mock.patch.object(beats, 'entity_position', return_value=(0.5, 64.0, -3.5)) as enemy:
            self.assertTrue(beats.condition_met(plan[1], ctx.bridge, ctx, 100, None, None))
            self.assertFalse(beats.condition_met(entry.beats[1], ctx.bridge, ctx, 100, None, None))
            enemy.return_value = (0.5, 64.0, -8.5)
            self.assertFalse(beats.condition_met(plan[1], ctx.bridge, ctx, 100, None, None))
        self.assertEqual(plan[2:4], entry.beats[2:4])

    def test_falling_mace_tracks_inside_the_body_before_airborne_hit(self):
        entry = self.ledge_example()
        plan = beats.ledge_strike(entry, entry.beats)
        self.assertEqual(plan[4]['offset'], [0.0, -0.24, 0.18])
        self.assertEqual(plan[4]['target'], plan[1]['near']['target'])
        self.assertTrue(plan[5]['airborneHit'])
        self.assertEqual(plan[5]['crosshair'], 'entity')

    def test_ledge_starts_while_the_husk_is_still_in_front(self):
        entry = self.ledge_example()
        plan = beats.ledge_strike(entry, entry.beats)
        ctx = self.make_ctx()
        ctx.bridge.state.return_value['position'].update(x=.5, y=69., z=.5)
        with mock.patch.object(beats, 'entity_position', return_value=(.5, 64., -6.1)) as enemy:
            self.assertFalse(beats.condition_met(plan[1], ctx.bridge, ctx, 100, None, None))
            enemy.return_value = (.5, 64., -5.8)
            self.assertTrue(beats.condition_met(plan[1], ctx.bridge, ctx, 100, None, None))
        self.assertEqual(plan[2:4], entry.beats[2:4])
        self.assertTrue(plan[5]['airborneHit'])
        self.assertEqual(plan[6], dict(verb='click', key='attack'))

    def test_smash_waits_for_the_walk_in_to_enter_the_authored_sphere(self):
        entry = self.ledge_example()
        entry.beats[1]['near']['within'] = 7.22
        plan = beats.ledge_strike(entry, entry.beats)
        ctx = self.make_ctx()
        ctx.bridge.state.return_value['position'].update(x=.5, y=69., z=.5)
        with mock.patch.object(beats, 'entity_position', return_value=(.5, 64., -4.8)) as enemy:
            self.assertFalse(beats.condition_met(plan[1], ctx.bridge, ctx, 100, None, None))
            enemy.return_value = (.5, 64., -4.6)
            self.assertTrue(beats.condition_met(plan[1], ctx.bridge, ctx, 100, None, None))
        self.assertEqual(plan[2:4], entry.beats[2:4])
        self.assertTrue(plan[5]['airborneHit'])
        self.assertEqual(plan[5]['crosshair'], 'entity')
        self.assertEqual(plan[6], dict(verb='click', key='attack'))

    def test_ledge_requires_airborne_crosshair_in_both_takes(self):
        entry = self.ledge_example()
        plan = beats.ledge_strike(entry, entry.beats)
        self.assertEqual(plan[-2:], entry.beats[-2:][::-1])
        self.assertFalse(plan[4]['wait'])
        ctx = self.make_ctx()
        position = ctx.bridge.state.return_value['position']
        for ctx.control in (False, True):
            for ground, hit in ((True, 'ENTITY'), (False, 'BLOCK')):
                position.update(onGround=ground, target=dict(type=hit))
                with self.assertRaises(beats.BeatTimeout):
                    beats.run_beat(plan[5], ctx)
            position.update(onGround=False, target=dict(type='ENTITY'))
            beats.run_beat(plan[5], ctx)
        ctx.bridge.command.assert_not_called()

    def test_ledge_keeps_later_trigger_and_ignores_unrelated_scenes(self):
        entry = self.ledge_example()
        original = entry.beats
        steps = [*original[:6], original[7], dict(verb='slot', index=1), original[6]]
        self.assertEqual(beats.ledge_strike(entry, steps)[6:], steps[6:])
        self.assertIs(beats.ledge_strike(entry_with(steps), steps), steps)
        entry.pre.clear()
        self.assertIs(beats.ledge_strike(entry, original), original)

    def test_hatch_drop_swing_is_airborne_and_precedes_trigger_sampling(self) -> None:
        original = [dict(verb='look', yaw=180, pitch=81, ticks=10), dict(verb='click', key='use'),
                    dict(verb='look', yaw=180, pitch=56, ticks=8), dict(verb='waitFor', crosshair='entity', timeout=10),
                    dict(verb='mark', name='trigger'), dict(verb='click', key='attack')]
        entry = entry_with(original)
        self.assertEqual(beats.hatch_drop(entry), original)
        entry.pre.extend(['item replace entity {actor} weapon.mainhand with minecraft:mace',
                          'setblock ~ ~8 ~ minecraft:spruce_trapdoor'])
        plan = beats.hatch_drop(entry)
        self.assertEqual(plan[-2:], original[-2:][::-1])
        self.assertEqual(original[3]['timeout'], 10)
        ctx = self.make_ctx()
        beats.run_beat(plan[2], ctx)
        ctx.wait_ticks.assert_not_called()
        ctx.bridge.command.assert_called_with('look', yaw=180, pitch=56, style='pursuit', size=12.0, ticks=8,
                                              maxSpeed=beats.PAYOFF_MAX_SPEED)
        state = ctx.bridge.state.return_value
        state['position'].update(target=dict(type='ENTITY'), onGround=True)
        with self.assertRaises(beats.BeatTimeout):
            beats.run_beat(plan[3], ctx)
        ctx.control = True
        with self.assertRaises(beats.BeatTimeout):
            beats.run_beat(plan[3], ctx)
        state['position']['onGround'] = False
        beats.run_beat(plan[3], ctx)

    def test_shield_anticipates_contact_and_still_requires_the_close_approach(self) -> None:
        start = dict(verb='look', yaw=173, pitch=11, ticks=10)
        face = dict(verb='look', yaw=180, pitch=7, ticks=9)
        near = dict(verb='waitFor', near=dict(target='tag:raider', within=2.7), timeout=65)
        trigger = dict(verb='mark', name='trigger')
        shield = dict(verb='press', hold=['use'], ticks=42)
        result = dict(verb='mark', name='result')
        steps = [start, face, near, trigger, shield, result]
        prepared = beats.face_raider(steps)
        self.assertEqual(prepared[1]['hold'], ['back'])
        self.assertGreater(prepared[2]['near']['within'], 2.7)
        self.assertEqual(prepared[3:], [trigger, shield, near, result])
        self.assertEqual(near['near']['within'], 2.7)
        reactive = steps[:4] + [face, result]
        self.assertEqual(beats.face_raider(reactive)[2:], reactive[2:])
        steps[2] = dict(near, near=dict(target='tag:other', within=2.7))
        self.assertEqual(beats.face_raider(steps), steps)

    def test_melee_approach_keeps_the_nearest_limit_and_the_authored_swings(self) -> None:
        scan = dict(verb='look', yaw=180, pitch=7)
        walk = dict(verb='approach', target='tag:foe', stop=2.9)
        wait = dict(verb='waitFor', near=dict(target='tag:foe', within=3.5), timeout=30)
        attack = dict(verb='spar', target='tag:foe', range=[2.2, 3.2], swings=3, trigger=2, gap=[13, 17], timeout=80)
        result = dict(verb='mark', name='result')
        for approach in ([walk, wait], [wait, walk]):
            combined = beats.moving_attack([scan, *approach, attack, result])
            self.assertEqual(combined, [scan, dict(attack, range=[2.2, 2.9], nearLimit=3.5, timeout=110), result])
        self.assertEqual(attack['range'], [2.2, 3.2])
        for middle in ([dict(walk, target='tag:other'), wait], [dict(walk, sprint=True), wait],
                       [dict(verb='waitFor', sound='noise', timeout=30)], [wait, dict(verb='glance', target='tag:other')]):
            original = [scan, *middle, attack, result]
            self.assertEqual(beats.moving_attack(original), original)

    def test_held_glance_reserves_the_wrist_correction_without_shortening_the_input(self) -> None:
        held = dict(verb='press', ticks=32, hold=['attack'])
        look = dict(verb='look', yaw=196, pitch=5, ticks=17)
        steps = [dict(verb='mark', name='trigger'), held, look, dict(verb='idle', ticks=6),
                 dict(verb='mark', name='result')]
        self.assertEqual(beats.held_glance(steps), [*steps[:2], dict(look, ticks=9, style='pursuit'), *steps[3:]])
        self.assertEqual(look['ticks'], 17)
        for index, replacement in [(1, dict(held, hold=['use'])), (1, dict(held, actor='opponent')),
                                   (2, dict(look, aimError=0.2)), (3, dict(verb='click', key='use'))]:
            protected = [*steps]
            protected[index] = replacement
            self.assertEqual(beats.held_glance(protected), protected)

    def test_survey_protects_bow_draw_and_aim_times(self) -> None:
        scan = dict(verb='look', yaw=171, pitch=10, ticks=12)
        draw = dict(verb='press', ticks=26, hold=['use'])
        aim = dict(verb='lookAt', offset=[0.5, 1, -4], ticks=22)
        trigger = dict(verb='mark', name='trigger')
        steps = [scan, draw, aim, trigger]
        self.assertEqual(beats.survey_before_use(steps), [dict(scan, style='pursuit', ticks=9, scan=True), draw, aim, trigger])
        for input_step in (dict(draw, actor='opponent'), dict(draw, hold=['jump']), dict(verb='click', key='attack')):
            original = [scan, input_step, aim, trigger]
            self.assertEqual(beats.survey_before_use(original), original)

    def test_opening_scan_preserves_interaction_and_authored_motion(self) -> None:
        steps = [dict(verb='look', yaw=176, pitch=8, ticks=12), dict(verb='idle', ticks=6),
                 dict(verb='lookAt', offset=[0.5, 1, -4], ticks=12), dict(verb='mark', name='trigger')]
        paced = beats.paced_opening(steps)
        self.assertEqual(paced[0], dict(steps[0], style='pursuit', ticks=9, scan=True))
        self.assertEqual(paced[1:], steps[1:])
        self.assertEqual(steps[0]['ticks'], 12)
        for index, edit in [(0, dict(style='saccade')), (1, dict(verb='waitFor')),
                            (2, dict(actor='opponent')), (3, dict(name='result'))]:
            custom = steps.copy()
            custom[index] = dict(custom[index], **edit)
            self.assertEqual(beats.paced_opening(custom), custom)

    def test_final_block_inspection_preserves_destination_and_interactive_aim(self) -> None:
        start = dict(verb='mark', name='result')
        end = dict(verb='mark', name='settled')
        aim = dict(verb='lookAt', offset=[1.8, 0.4, -3.2], aimError=0.5)
        steps = [start, dict(verb='idle', ticks=4), aim, end]
        view = beats.paced_reaction(steps)[2]
        self.assertEqual(view, dict(aim, style='pursuit', ticks=7, inspectBlock=True))
        active = steps[:-1] + [dict(verb='click', key='use'), end]
        self.assertEqual(beats.paced_reaction(active), active)
        self.assertNotIn('style', aim)

    def test_reaction_uses_elapsed_time_without_skipping_the_aim(self) -> None:
        ctx = self.make_ctx()
        targets: list[int] = []
        ctx.wait_until = targets.append
        ctx.opened = 41
        steps = [{'verb': 'mark', 'name': 'result'}, {'verb': 'idle', 'ticks': 11},
                 {'verb': 'look', 'yaw': 7, 'pitch': 3}, {'verb': 'idle', 'ticks': 10},
                 {'verb': 'mark', 'name': 'settled'}]
        beats.run_beats(entry_with(steps), ctx)
        self.assertEqual(targets[0], 106)
        self.assertTrue(123 <= targets[1] <= 125)
        self.assertEqual(sum(call.args[0] == 'look' for call in ctx.bridge.command.call_args_list), 1)
        self.assertEqual(steps[1], {'verb': 'idle', 'ticks': 11})

    def test_follow_through_preserves_aim_and_full_contact_waits(self) -> None:
        aim = dict(verb='lookAt', offset=[2, 1, 3], ticks=14, aimError=1.0)
        turn = dict(verb='look', yaw=179, pitch=22, ticks=12)
        steps = [dict(verb='look', scan=True), dict(verb='idle', ticks=5), aim, dict(verb='mark', name='trigger'),
                 dict(verb='click', key='attack'), dict(verb='idle', ticks=4), turn, dict(verb='idle', ticks=9),
                 dict(verb='mark', name='result')]
        self.assertEqual(beats.follow_through(steps),
                         [*steps[:2], dict(aim, ticks=9), *steps[3:6], dict(turn, style='pursuit', ticks=7), *steps[7:]])
        self.assertEqual((aim['ticks'], turn['ticks']), (14, 12))
        for extra in ({'actor': 'opponent'}, {'aimError': 1}, {'style': 'pursuit'}):
            changed = [*steps[:6], dict(turn, **extra), *steps[7:]]
            self.assertEqual(beats.follow_through(changed)[6:], changed[6:])
        for end in ([], [dict(verb='click', key='use')], [dict(verb='mark', name='other')]):
            self.assertEqual(beats.follow_through(steps[:-1]+end)[6], turn)

    def test_inspection_follows_a_quick_effect_during_the_second_half_of_the_hold(self) -> None:
        ctx = self.make_ctx()
        ctx.focus_point = mock.Mock(return_value=None)
        ctx.opened = 100
        beat = dict(ticks=5, reactionStart=True, nextLook=dict(finalGlance=True))
        for start, interval in [(151, (17, 18)), (168, (15, 16))]:
            ctx.marks.update(trigger=start-13, result=start)
            self.assertIn(beats.reaction_delay(beat, ctx), interval)

    def test_main_hand_bows_follow_the_same_timing_as_hotbar_bows(self):
        aim = dict(verb='lookAt', offset=[1, 2, -6], ticks=20, aimError=0.5)
        steps = [dict(verb='look', scan=True), dict(verb='press', hold=['use'], ticks=26),
                 aim, dict(verb='mark', name='trigger'), dict(verb='idle', ticks=8)]
        bow = 'item replace entity {actor} weapon.mainhand with minecraft:bow'
        adjusted = beats.drawn_aim(steps, [bow])
        self.assertEqual(adjusted, beats.drawn_aim(steps, [bow.replace('weapon.mainhand', 'hotbar.0')]))
        self.assertEqual(adjusted[2], dict(aim, style='pursuit', ticks=7))
        self.assertEqual(beats.drawn_aim(steps, [bow.replace('mainhand', 'offhand')]), steps)
        self.assertEqual(beats.drawn_aim(steps, [bow.replace('bow','crossbow')]), steps)

    def test_use_continues_through_a_glance_until_the_last_tick(self):
        pre = ['item replace entity {actor} hotbar.0 with minecraft:potion[minecraft:potion_contents={}]']
        steps = [dict(verb='look', scan=True), dict(verb='press', hold=['use'], ticks=34),
                 dict(verb='look', yaw=2, pitch=4, ticks=28), dict(verb='mark', name='trigger')]
        paced = beats.active_aim(steps, pre)
        self.assertEqual(paced[2], dict(steps[2], style='pursuit', ticks=7))
        self.assertEqual(paced[-1], steps[-1])
        ctx = self.make_ctx()
        ctx.bridge.command.side_effect = None
        ctx.bridge.command.return_value = dict(ticks=40)
        targets = []
        ctx.wait_until = targets.append
        beats.run_beat(paced[1], ctx)
        ctx.bridge.command.assert_called_once_with('keys', use=True, leaseTicks=34)
        beats.run_beat(paced[3], ctx)
        self.assertEqual(targets, [57, 74])
        with self.assertRaises(beats.BeatTimeout):
            beats.run_beat(paced[3], ctx)
        for wrong in ['splash_potion','lingering_potion','shield']:
            self.assertEqual(beats.active_aim(steps, [pre[0].replace(':potion[', ':'+wrong+'[')]), steps)
        other = [steps[0], dict(steps[1], hold=['use','sneak']), *steps[2:]]
        self.assertEqual(beats.active_aim(other, pre), other)

    def test_recovery_preserves_each_weapon_gap_and_all_three_strikes(self):
        look = dict(verb='look', yaw=180, pitch=10, ticks=12)
        hit = dict(verb='click', key='attack')
        original = [look, hit, dict(look, pitch=15), hit, look, dict(verb='mark', name='trigger'), hit]
        steps = beats.active_aim(original, [])
        self.assertEqual([steps[k]['recovery'] for k in (2, 4)], [12, 12])
        self.assertEqual([s for s in steps if s['verb'] != 'look'], [hit, hit, original[5], hit])
        ctx = self.make_ctx()
        ctx.bridge.state.return_value['ticks'] = 123
        targets = []
        ctx.wait_until = targets.append
        beats.run_beat(steps[2], ctx)
        self.assertEqual(targets[-1], 135)
        custom = [*original[:3], dict(hit, actor='opponent'), *original[4:]]
        self.assertEqual(beats.active_aim(custom, []), custom)

    def test_pursuit_keeps_actual_marks_and_never_shortens_an_input_or_a_wait(self):
        aim = dict(verb='look', yaw=207, pitch=13, ticks=13)
        steps = [dict(verb='mark', name='trigger'),dict(verb='click', key='attack'),
                 dict(verb='idle', ticks=3),dict(verb='mark', name='shared'),aim,
                 dict(verb='idle', ticks=4),dict(verb='mark', name='result')]
        self.assertEqual(beats.pursue_effect(steps), [*steps[:4], dict(aim, style='pursuit', ticks=7), *steps[5:]])
        for action in [dict(verb='press',hold=['use'],ticks=38),dict(verb='waitFor',sound='cue',timeout=30)]:
            other = [steps[0],action,*steps[2:]]
            self.assertEqual(beats.pursue_effect(other), other)
        fish = [aim,dict(verb='click', key='use'),aim,
                dict(verb='waitFor', sound='minecraft:entity.fishing_bobber.splash', timeout=180)]
        cast = beats.active_aim(fish, [])
        self.assertEqual(cast[1::2], fish[1::2])
        self.assertEqual([s['pitch'] for s in cast[::2]], [13,13])

    def test_block_look_leaves_room_for_the_wrist_correction(self):
        ctx = self.make_ctx()
        ctx.focus_point = mock.Mock()
        turn = dict(verb='lookAt', inspectBlock=True, offset=[0.5,1,-2.5])
        state = ctx.bridge.state.return_value
        yaw, pitch = beats.look_angles(beats.eye_of(state), beats.origin_point(ctx.origin, turn['offset']))
        for degrees, limits in [(5, (12, 13)), (15, (4, 7)), (25, (3, 4))]:
            state['aim'] = dict(yaw=yaw+degrees,pitch=pitch)
            delay = beats.reaction_delay(dict(ticks=9,nextLook=turn),ctx)
            self.assertTrue(limits[0] <= delay <= limits[1],delay)

    def test_inventory_inspection_waits_for_the_item_and_does_not_turn_inside_the_menu(self):
        ctx = self.make_ctx()
        ctx.marks['result'] = 51
        targets = []
        ctx.wait_until = targets.append
        ctx.bridge.state.return_value['screen'] = {'id':'inventory'}
        beats.run_beat(dict(verb='look', inspectHand=True,yaw=0,pitch=0),ctx)
        self.assertEqual(targets,[65])
        ctx.bridge.command.assert_not_called()

    def test_draw_and_aim_share_the_release_clock_without_changing_the_shot(self) -> None:
        pre = ['item replace entity {actor} hotbar.0 with minecraft:bow']
        steps = [dict(verb='look', scan=True), dict(verb='press', hold=['use'], ticks=26),
                 dict(verb='look', yaw=175, pitch=2, ticks=20), dict(verb='idle', ticks=6),
                 dict(verb='mark', name='trigger'), dict(verb='idle', ticks=8)]
        draw = beats.drawn_aim(steps, pre)
        self.assertEqual(draw[2], dict(steps[2], ticks=7, style='pursuit'))
        self.assertEqual(draw[4:], steps[4:])
        ctx = self.make_ctx()
        ctx.bridge.command.side_effect = None
        ctx.bridge.command.return_value = {'ticks': 172}
        deadlines = []
        ctx.wait_until = deadlines.append
        beats.run_beat(draw[1], ctx)
        ctx.bridge.command.assert_called_once_with('keys', use=True, leaseTicks=26)
        beats.run_beat(draw[3], ctx)
        self.assertEqual(deadlines, [179, 198])
        self.assertIsNone(ctx.bow_release)
        self.assertEqual(beats.drawn_aim(steps, ['item replace entity {actor} hotbar.0 with minecraft:bread']), steps)
        for index, extra in [(1, {'ticks': 14}), (1, {'hold': ['sneak', 'use']}), (2, {'actor': 'opponent'}),
                             (3, {'drift': 0.5}), (4, {'name': 'other'})]:
            changed = [*steps]
            changed[index] = dict(steps[index], **extra)
            self.assertEqual(beats.drawn_aim(changed, pre), changed)

    def test_slow_effect_leaves_a_full_second_for_the_reaction(self) -> None:
        ctx = self.make_ctx()
        ctx.focus_point = mock.Mock(return_value=None)
        ctx.opened = 0
        ctx.marks.update(trigger=46, result=79)
        targets = []
        ctx.wait_until = targets.append
        beats.reaction_pause(dict(ticks=10, reactionStart=True, nextLook=dict(finalGlance=True)), ctx)
        beats.reaction_pause(dict(reactionEnd=True), ctx)
        self.assertIn(targets[0], (88, 89))
        self.assertEqual(targets[1], 100)

    def test_short_look_can_wait_for_the_subject_to_settle(self) -> None:
        for verb, delay in [('look', 13), ('track', 6), ('lookAt', 6)]:
            with self.subTest(verb=verb):
                steps = [{'verb': 'mark', 'name': 'result'}, {'verb': 'idle', 'ticks': 13},
                         {'verb': verb}, {'verb': 'idle', 'ticks': 2}, {'verb': 'mark', 'name': 'settled'}]
                ctx = self.make_ctx()
                ctx.marks['result'] = 100
                targets: list[int] = []
                ctx.wait_until = targets.append
                beats.reaction_pause(beats.paced_reaction(steps)[1], ctx)
                self.assertEqual(targets, [100 + delay])

    def test_glance_and_pursuit_use_the_actual_view_at_the_result(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        ctx.bridge.state.return_value['aim'] = {'yaw': -179.0, 'pitch': 17.0}
        short: dict = {'verb': 'look', 'yaw': 174.0, 'pitch': 16.0}
        far: dict = {'verb': 'look', 'yaw': 142.0, 'pitch': 16.0}
        self.assertEqual(beats.reaction_delay({'ticks': 13, 'nextLook': short}, ctx), 13)
        self.assertEqual(beats.reaction_delay({'ticks': 13, 'nextLook': far}, ctx), 3)
        self.assertEqual(beats.reaction_delay({'ticks': 4, 'nextLook': short}, ctx), 4)

    def test_reaction_to_a_block_uses_its_world_position(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        ctx.bridge.state.return_value['aim'] = {'yaw': 178.0, 'pitch': 12.0}
        move: dict = {'verb': 'lookAt', 'offset': [0.5, 1.0, -2.5]}
        self.assertEqual(beats.reaction_delay({'ticks': 11, 'nextLook': move}, ctx), 11)
        move['offset'] = [3.0, 1.0, 0.5]
        self.assertEqual(beats.reaction_delay({'ticks': 11, 'nextLook': move}, ctx), 3)

    def test_a_turn_waits_from_the_client_acceptance_and_still_checks_for_motion(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        targets: list[int] = []
        ctx.wait_until = targets.append
        ctx.bridge.command.side_effect = lambda operation, **fields: {'ticks': 101, 'turnTicks': 8}
        ctx.bridge.state.side_effect = [{'turning': True}, {'turning': False}]
        beats.turn(ctx.bridge, 17, 2, ctx, ticks=11, state={'ticks': 100})
        self.assertEqual(targets, [112])
        ctx.wait_ticks.fresh.assert_called_once_with(1)
        self.assertEqual(ctx.bridge.state.call_count, 2)

    def test_an_opponent_turn_never_schedules_on_the_actors_clock(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        ctx.wait_until = mock.Mock()
        other: mock.MagicMock = mock.MagicMock()
        other.command.return_value = {'ticks': 700, 'turnTicks': 9}
        other.state.return_value = {'turning': False}
        beats.turn(other, 22, 5, ctx, state={'ticks': 698})
        ctx.wait_until.assert_not_called()
        ctx.wait_ticks.assert_called_once_with(9)

    def test_final_inspection_keeps_a_moving_result_in_the_direction_of_travel(self) -> None:
        for seed in range(50):
            for sign in (1, -1):
                start = (sign * 177.0, 3.0)
                centre = (-sign * 164.0, 2.0)
                view = beats.inspect_result(start, (sign * 150.0, 1.0), centre, seed)
                self.assertLess(beats.turn_angle(view, centre), beats.turn_angle(start, centre))
                self.assertLessEqual(beats.turn_angle(start, view), 12.0)
                self.assertEqual(view, beats.inspect_result(start, (sign * 150.0, 1.0), centre, seed))

    def test_held_subject_gets_a_small_inspection_and_the_pitch_stays_legal(self) -> None:
        for pitch in (0.0, 89.0, -89.0):
            aim = (180.0, pitch)
            for seed in range(80):
                view = beats.inspect_result(aim, aim, aim, seed)
                self.assertTrue(6.0 < beats.turn_angle(aim, view) < 8.0)
                self.assertTrue(-90.0 <= view[1] <= 90.0)

    def test_crouch_reaches_the_server_before_using_the_item(self) -> None:
        for verb in ('press', 'keys'):
            for key in ('attack', 'use', 'swapHands'):
                with self.subTest(verb=verb, key=key):
                    ctx = self.make_ctx()
                    events = []
                    ctx.bridge.command.side_effect = lambda name, **kw: events.append((name, kw))
                    ctx.wait_ticks = lambda n: events.append(('wait', n))
                    steps = [{'verb': verb, 'hold': [key, 'sneak'], 'ticks': 6}]
                    beats.run_beats(entry_with(steps), ctx)
                    self.assertIn(events[1][1], (3, 4))
                    self.assertEqual(events[:3], [('keys', dict(sneak=True, leaseTicks=8 + events[1][1])),
                                                  ('wait', events[1][1]), ('keys', {key: True, 'leaseTicks': 6})])
                    self.assertEqual(events[3:], [('wait', 6), ('release', {})] if verb == 'keys' else [])
                    self.assertEqual(steps[0]['hold'], [key, 'sneak'])

    def test_sneaking_while_moving_keeps_one_shared_lease(self) -> None:
        ctx = self.make_ctx()
        beats.run_beats(entry_with([{'verb': 'press', 'hold': ['sneak', 'forward'], 'ticks': 8}]), ctx)
        ctx.bridge.command.assert_called_once_with('keys', sneak=True, forward=True, leaseTicks=8)

    def test_landing_glance_starts_where_the_hand_actually_landed(self) -> None:
        ctx = self.make_ctx()
        ctx.marks['result'] = 75
        ctx.focus_point = mock.Mock(return_value=None)
        state = ctx.bridge.state.return_value
        state['position'].update(yaw=-182, pitch=13)
        state['aim'] = dict(yaw=177, pitch=2)
        beats.beat_turn(ctx.bridge, 198, 20, dict(finalGlance=True), 4.0, ctx)
        look = next(call.kwargs for call in ctx.bridge.command.call_args_list if call.args[0] == 'look')
        self.assertAlmostEqual(beats.turn_angle((-182, 13), (look['yaw'], look['pitch'])), 7.1, delta=0.31)
        self.assertEqual(state['position']['pitch'], 13)

    def test_final_inventory_close_checks_the_item_without_aiming_through_an_open_menu(self) -> None:
        steps = [dict(verb='mark', name='result'), dict(verb='idle', ticks=10),
                 dict(verb='screenKey', key='escape'), dict(verb='idle', ticks=9), dict(verb='mark', name='settled')]
        prepared = beats.paced_reaction(steps)
        self.assertEqual(prepared[2], steps[2])
        self.assertTrue(prepared[3]['inspectHand'])
        self.assertEqual(len(steps), 5)
        ctx = self.make_ctx()
        state = ctx.bridge.state.return_value
        state['position'].update(yaw=177, pitch=22)
        state['screen'] = {'id': 'inventory'}
        beats.run_beat(prepared[3], ctx)
        ctx.bridge.command.assert_not_called()
        state['screen'] = None
        beats.run_beat(prepared[3], ctx)
        view = ctx.bridge.command.call_args.kwargs
        self.assertTrue(180 <= view['yaw'] <= 182 and 28 <= view['pitch'] <= 30)
        self.assertEqual(view['style'], 'pursuit')

    def test_reaction_scans_the_effect_only_after_the_play_is_complete(self) -> None:
        ctx = self.make_ctx()
        ctx.focus_point = mock.Mock(return_value=None)
        ctx.opened = 40
        ctx.wait_until = mock.Mock()
        ctx.bridge.state.return_value['aim'] = dict(yaw=178.0, pitch=3.0)
        steps = [{'verb': 'mark', 'name': 'result'}, {'verb': 'idle', 'ticks': 4},
                 {'verb': 'look', 'yaw': 176.0, 'pitch': 5.0, 'ticks': 15}, {'verb': 'idle', 'ticks': 6},
                 {'verb': 'mark', 'name': 'settled'}]
        beats.run_beats(entry_with(steps), ctx)
        ctx.focus_point.assert_called_once()
        self.assertIn(ctx.wait_until.call_args_list[0].args[0], (113, 114))
        look = next(call for call in ctx.bridge.command.call_args_list if call.args[0] == 'look')
        self.assertEqual(look.kwargs['style'], 'pursuit')
        self.assertIn(look.kwargs['ticks'], (4, 5, 6))
        self.assertGreaterEqual(look.kwargs['size'], 7.0)

    def test_final_glance_after_chasing_stays_near_the_result_and_takes_the_short_way(self) -> None:
        start = (171.0, 5.0)
        target = (-130.0, 30.0)
        glance = beats.glance_destination(start, target, 42)
        self.assertEqual(beats.glance_destination(start, target, 42), glance)
        self.assertTrue(11.5 <= beats.turn_angle(start, glance) <= 14.5)
        self.assertGreater(glance[0], start[0])
        self.assertAlmostEqual((glance[1] - 5.0) / (glance[0] - 171.0), 25.0 / 59.0)
        self.assertEqual(beats.glance_destination(start, (-179.0, 5.0), 42), (-179.0, 5.0))

    def test_short_final_pursuit_shares_pause_without_changing_aim_or_speed(self):
        ctx = self.make_ctx()
        ctx.opened = 100
        ctx.marks.update(trigger=140, result=155)
        ctx.bridge.state.return_value['aim'] = {'yaw': 175, 'pitch': 10}
        look = dict(verb='look', yaw=188, pitch=10, ticks=7, style='pursuit')
        def planned(motion):
            return beats.paced_reaction([dict(verb='mark', name='result'), dict(verb='idle', ticks=6),
                                         *motion, dict(verb='idle', ticks=7), dict(verb='mark', name='settled')])
        steps = planned([look])
        self.assertEqual(steps[2], look)
        self.assertEqual(beats.reaction_delay(steps[1], ctx), 13)
        ctx.marks.update(trigger=120)
        self.assertEqual(beats.reaction_delay(steps[1], ctx), 8)
        for motion in ([dict(look, actor='opponent')], [dict(look, ticks=15)], [dict(look, aimError=1)],
                       [look, dict(verb='press')], [look, look]):
            self.assertFalse(any(step.get('closingSweep') for step in planned(motion)))

    def test_only_a_final_unaimed_look_can_be_shortened(self) -> None:
        start = [{'verb': 'mark', 'name': 'result'}, {'verb': 'idle', 'ticks': 7}]
        end = [{'verb': 'idle', 'ticks': 6}, {'verb': 'mark', 'name': 'settled'}]
        look = {'verb': 'look', 'yaw': 50.0, 'pitch': 20.0, 'ticks': 10}
        steps = beats.paced_reaction(start + [look] + end)
        self.assertTrue(steps[2]['finalGlance'])
        self.assertNotIn('finalGlance', look)
        for motion in ([dict(look, actor='opponent')], [dict(look, style='pursuit')], [look, {'verb': 'press'}],
                       [{'verb': 'lookAt', 'offset': [1, 1, 1]}], [look, look]):
            self.assertFalse(any(step.get('finalGlance') for step in beats.paced_reaction(start + motion + end)))

    def test_reaction_leaves_gameplay_and_custom_timing_alone(self) -> None:
        for action in ('waitFor', 'click', 'window', 'command', 'spar'):
            steps = [{'verb': 'mark', 'name': 'result'}, {'verb': 'idle', 'ticks': 10},
                     {'verb': action}, {'verb': 'mark', 'name': 'settled'}]
            self.assertEqual(beats.paced_reaction(steps), steps)
        ctx = self.make_ctx()
        ctx.wait_until = mock.Mock()
        entry = entry_with([{'verb': 'mark', 'name': 'result'}, {'verb': 'wait', 'ticks': 50},
                            {'verb': 'mark', 'name': 'settled'}])
        from dataclasses import replace
        beats.run_beats(replace(entry, long_wait='The last stage blooms after two seconds.'), ctx)
        ctx.wait_until.assert_not_called()
        ctx.wait_ticks.catch_up.assert_called_once_with(50)

    def test_a_walk_followed_by_an_aim_only_faces_once(self) -> None:
        steps = [{'verb': 'approach', 'to': [0, 0, 1]}, {'verb': 'lookAt', 'offset': [0, 1, 1]}]
        with mock.patch.object(beats, 'approach') as walk, mock.patch.object(beats, 'look_at') as aim:
            beats.run_beats(entry_with(steps), self.make_ctx())
        self.assertIs(walk.call_args.args[0]['face'], False)
        aim.assert_called_once()
        self.assertNotIn('face', steps[0])

    def test_bow_release_during_aim_counts_once_in_its_own_draw(self) -> None:
        press = dict(verb='press', hold=['use'], ticks=24)
        aim = dict(verb='look', yaw=180, pitch=7, ticks=21)
        wait = dict(verb='waitFor', sound='minecraft:entity.arrow.shoot', timeout=1)
        for tick, valid in ((94, True), (80, False)):
            ctx = self.make_ctx()
            ctx.clock = iter([70, 71, 97, 97, 101]).__next__
            event = dict(type='sound', name=wait['sound'], tick=tick)
            ctx.events_since = lambda start: [event] if start <= tick else []
            if valid:
                beats.run_steps([press, aim, wait], ctx)
                with self.assertRaises(beats.BeatTimeout):
                    beats.wait_for(wait, ctx)
            else:
                with self.assertRaises(beats.BeatTimeout):
                    beats.run_steps([press, aim, wait], ctx)

    def test_sound_during_click_counts_once_and_never_before_the_click(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        ctx.clock = iter([95, 99, 100, 101]).__next__
        event: dict = {'type': 'sound', 'tick': 96, 'name': 'minecraft:block.grindstone.use'}
        ctx.events_since = lambda tick: [event] if tick <= event['tick'] else []
        cue: dict = {'verb': 'waitFor', 'sound': event['name'], 'timeout': 1}
        beats.run_steps([{'verb': 'click', 'key': 'use'}, cue], ctx)
        ctx.wait_ticks.assert_not_called()
        with self.assertRaises(beats.BeatTimeout):
            beats.wait_for(cue, ctx)
        ctx.clock = iter([97, 100]).__next__
        with self.assertRaises(beats.BeatTimeout):
            beats.run_steps([{'verb': 'click', 'key': 'use'}, cue], ctx)

    def test_look_sends_its_minimum_and_target_size_and_waits_for_the_turn(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        ctx.bridge.state.return_value['aim'] = {'yaw': -170.0, 'pitch': 25.0}
        beats.run_beats(entry_with([{'verb': 'look', 'yaw': -179, 'pitch': 30, 'ticks': 6}]), ctx)
        ctx.bridge.command.assert_called_once_with('look', yaw=-179.0, pitch=30.0, style='saccade', size=beats.DEFAULT_TARGET_SIZE, ticks=6)
        ctx.wait_ticks.assert_called_once_with(6)

    def test_look_without_ticks_waits_the_length_the_bridge_planned(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        ctx.bridge.state.return_value['aim'] = {'yaw': 0.0, 'pitch': 0.0}
        ctx.bridge.command.side_effect = lambda operation, **values: {'turnTicks': 13}
        beats.run_beats(entry_with([{'verb': 'look', 'yaw': 40, 'pitch': 0, 'style': 'pursuit'}]), ctx)
        ctx.bridge.command.assert_called_once_with('look', yaw=40.0, pitch=0.0, style='pursuit', size=beats.DEFAULT_TARGET_SIZE)
        ctx.wait_ticks.assert_called_once_with(13)

    def test_a_large_turn_right_before_the_trigger_becomes_a_slow_pursuit(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        ctx.bridge.state.return_value['aim'] = {'yaw': 0.0, 'pitch': 0.0}
        beats.run_steps([{'verb': 'look', 'yaw': 180, 'pitch': 0, 'ticks': 4}, {'verb': 'mark', 'name': 'trigger'}], ctx)
        values: dict = ctx.bridge.command.call_args_list[0].kwargs
        self.assertEqual((values['ticks'], values['style'], values['maxSpeed']), (4, 'pursuit', beats.PAYOFF_MAX_SPEED))

    def test_a_turn_the_ability_causes_keeps_its_own_speed_near_the_payoff(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        ctx.bridge.state.return_value['aim'] = {'yaw': 0.0, 'pitch': 0.0}
        beats.run_steps([{'verb': 'look', 'yaw': 180, 'pitch': 0, 'ticks': 4, 'calm': False}, {'verb': 'mark', 'name': 'trigger'}], ctx)
        values: dict = ctx.bridge.command.call_args_list[0].kwargs
        self.assertEqual((values['ticks'], values['style']), (4, 'saccade'))
        self.assertNotIn('maxSpeed', values)

    def test_a_turn_far_from_the_payoff_is_left_to_the_bridge(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        ctx.bridge.state.return_value['aim'] = {'yaw': 0.0, 'pitch': 0.0}
        beats.run_steps([{'verb': 'look', 'yaw': 180, 'pitch': 0}, {'verb': 'wait', 'ticks': 3}, {'verb': 'look', 'yaw': 0, 'pitch': 0, 'style': 'instant'},
                         {'verb': 'mark', 'name': 'trigger'}], ctx)
        self.assertNotIn('maxSpeed', ctx.bridge.command.call_args_list[0].kwargs)

    def test_turns_after_the_trigger_stay_slow_until_the_result_settles(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        ctx.bridge.state.return_value['aim'] = {'yaw': 0.0, 'pitch': 0.0}
        ctx.marks['trigger'] = 100
        ctx.bridge.state.return_value['ticks'] = 160
        self.assertTrue(ctx.calm(160))
        ctx.marks['settled'] = 150
        self.assertFalse(ctx.calm(160))
        self.assertTrue(ctx.calm(105))

    def test_the_payoff_marks_calm_the_idle_model_and_settled_ends_it(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        beats.run_steps([{'verb': 'mark', 'name': 'trigger'}, {'verb': 'mark', 'name': 'result'}, {'verb': 'mark', 'name': 'settled'},
                         {'verb': 'mark', 'name': 'other'}], ctx)
        self.assertEqual(ctx.bridge.command.call_args_list, [mock.call('drift', on=True, calm=beats.PAYOFF_CALM_TICKS)] * 2
                         + [mock.call('drift', on=True, calm=beats.PAYOFF_WINDOW_TICKS)])

    def test_a_track_inside_the_payoff_is_capped_at_the_payoff_speed(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        ctx.bridge.state.return_value['tracking'] = False
        ctx.marks['trigger'] = 100
        beats.run_steps([{'verb': 'track', 'point': [0, 0, 0], 'ticks': 5}, {'verb': 'track', 'point': [0, 0, 0], 'ticks': 5, 'calm': False}], ctx)
        tracks: list = [call.kwargs for call in ctx.bridge.command.call_args_list if call.args == ('track',)]
        self.assertEqual([values.get('maxSpeed') for values in tracks], [beats.PAYOFF_MAX_SPEED, None])

    def test_the_turn_takes_the_short_way_round(self) -> None:
        self.assertAlmostEqual(beats.turn_angle((170.0, 0.0), (-170.0, 0.0)), 20.0)

    def test_instant_look_sets_the_view_without_waiting(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        beats.run_steps([{'verb': 'look', 'yaw': 10, 'pitch': 5, 'style': 'instant'}], ctx)
        ctx.bridge.command.assert_called_once_with('look', yaw=10.0, pitch=5.0, style='instant')
        ctx.wait_ticks.assert_not_called()

    def test_unfinished_turn_prevents_attack(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        ctx.bridge.state.return_value.update(turning=True, aim={'yaw': 85.0, 'pitch': 0.0})
        with self.assertRaisesRegex(beats.BeatTimeout, 'turning did not finish'):
            beats.run_beats(entry_with([{'verb': 'look', 'yaw': 90, 'pitch': 0, 'ticks': 5},
                                       {'verb': 'click', 'key': 'attack'}]), ctx)
        self.assertEqual(ctx.bridge.command.call_count, 1)
        self.assertEqual(ctx.wait_ticks.call_args_list, [mock.call(5)])
        self.assertEqual(ctx.wait_ticks.fresh.call_args_list, [mock.call(1)] * (beats.settle_ticks(5, 'saccade') + beats.MOTION_LATE_TICKS))

    def test_turn_returns_as_soon_as_the_bridge_reports_it_settled(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        states: list[dict] = [{'aim': {'yaw': 85.0, 'pitch': 0.0}}, {'turning': True}, {'turning': True}, {'turning': False}]
        ctx.bridge.state.side_effect = lambda: states.pop(0)
        beats.run_steps([{'verb': 'look', 'yaw': 90, 'pitch': 0, 'ticks': 5}], ctx)
        self.assertEqual(ctx.wait_ticks.call_args_list, [mock.call(5)])
        self.assertEqual(ctx.wait_ticks.fresh.call_args_list, [mock.call(1), mock.call(1)])

    def test_only_the_hold_right_after_a_mark_catches_up(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        beats.run_steps([{'verb': 'idle', 'ticks': 4}, {'verb': 'mark', 'name': 'result'}, {'verb': 'idle', 'ticks': 8},
                         {'verb': 'idle', 'ticks': 5}], ctx)
        self.assertEqual(ctx.wait_ticks.call_args_list, [mock.call(4), mock.call(5)])
        self.assertEqual(ctx.wait_ticks.catch_up.call_args_list, [mock.call(8)])

    def test_a_clock_gives_one_timeline_row_per_beat(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        ticks: list[int] = [10, 14, 21]
        ctx.clock = lambda: ticks.pop(0)
        beats.run_steps([{'verb': 'click', 'key': 'attack'}, {'verb': 'mark', 'name': 'trigger'}], ctx)
        self.assertEqual(ctx.timeline, [['click', 10, 14], ['mark', 14, 21]])

    def test_look_at_with_an_aim_error_rests_inside_the_cone_and_leaves_the_landing_to_the_bridge(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        beats.run_beats(entry_with([{'verb': 'lookAt', 'offset': [0.5, 1.62, -10.5], 'ticks': 5, 'aimError': 1.5},
                                   {'verb': 'click', 'key': 'attack'}]), ctx)
        calls: list = ctx.bridge.command.call_args_list
        self.assertEqual([call.args[0] for call in calls], ['look', 'click'])
        self.assertEqual(beats.turn_angle((calls[0].kwargs['yaw'], calls[0].kwargs['pitch']), (-180.0, 0.0)), 0.0)
        self.assertEqual(calls[0].kwargs['aimError'], 1.5)
        self.assertAlmostEqual(calls[0].kwargs['size'], round(beats.angular_size(beats.BLOCK_WIDTH, 11.0), 2))

    def test_look_at_without_an_aim_error_aims_at_the_point(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        beats.run_steps([{'verb': 'lookAt', 'offset': [0.5, 1.62, -10.5]}], ctx)
        self.assertEqual(ctx.bridge.command.call_count, 1)
        self.assertAlmostEqual(abs(ctx.bridge.command.call_args.kwargs['yaw']), 180.0)

    def test_turn_duration_rejects_invalid_values(self) -> None:
        for ticks in (0, -1, 1.5, True, 201):
            self.assertTrue(choreography.beat_problems({'verb': 'look', 'yaw': 0, 'pitch': 0, 'ticks': ticks}))
        self.assertEqual(choreography.beat_problems({'verb': 'lookAt', 'offset': [0, 0, 0], 'ticks': 6}), [])

    def test_keys_beat_holds_then_releases(self) -> None:
        ctx = self.make_ctx()
        beats.run_beats(entry_with([{'verb': 'keys', 'hold': ['forward', 'sprint'], 'ticks': 12}]), ctx)
        ctx.bridge.command.assert_any_call('keys', forward=True, sprint=True, leaseTicks=12)
        ctx.bridge.command.assert_any_call('release')

    def test_press_beat_does_not_wait_or_release(self) -> None:
        ctx = self.make_ctx()
        beats.run_beats(entry_with([{'verb': 'press', 'hold': ['forward', 'sprint'], 'off': ['jump'], 'ticks': 40}]), ctx)
        ctx.bridge.command.assert_called_once_with('keys', forward=True, sprint=True, jump=False, leaseTicks=40)
        ctx.wait_ticks.assert_not_called()

    def test_swap_hands_and_drop_reach_the_bridge_by_name(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        beats.run_beats(entry_with([{'verb': 'click', 'key': 'swapHands'}, {'verb': 'tap', 'key': 'drop'},
                                    {'verb': 'press', 'hold': ['swapHands'], 'off': ['drop'], 'ticks': 3}]), ctx)
        self.assertEqual(ctx.bridge.command.mock_calls, [mock.call('click', key='swapHands'), mock.call('keys', drop=True, leaseTicks=2),
                                                         mock.call('release'), mock.call('keys', swapHands=True, drop=False, leaseTicks=3)])

    def test_command_beat_substitutes_actor(self) -> None:
        ctx = self.make_ctx()
        beats.run_beats(entry_with([{'verb': 'command', 'text': 'effect give {actor} speed 5'}]), ctx)
        ctx.rcon.command.assert_called_once_with('effect give Magic_Psycho speed 5')

    def test_wait_for_times_out(self) -> None:
        ctx = self.make_ctx()
        with self.assertRaises(beats.BeatTimeout):
            beats.run_beats(entry_with([{'verb': 'waitFor', 'sound': 'minecraft:x', 'timeout': 3}]), ctx)

    def test_wait_for_waits_exactly_timeout_ticks(self) -> None:
        ctx = self.make_ctx()
        with self.assertRaises(beats.BeatTimeout):
            beats.run_beats(entry_with([{'verb': 'waitFor', 'particle': 'cloud', 'timeout': 3}]), ctx)
        self.assertEqual(ctx.wait_ticks.call_count, 3)

    def test_wait_for_returns_on_matching_event(self) -> None:
        ctx = self.make_ctx()
        ctx.events_since = lambda tick: [{'type': 'sound', 'tick': tick, 'name': 'minecraft:x'}]
        beats.run_beats(entry_with([{'verb': 'waitFor', 'sound': 'minecraft:x', 'timeout': 3}]), ctx)
        ctx.wait_ticks.assert_not_called()

    def test_wait_for_uses_the_active_brew_renderer(self) -> None:
        beat = {'verb': 'waitFor', 'sound': 'minecraft:plain', 'moddedSound': 'minecraft:mod', 'timeout': 1}
        for modded, sound in ((False, 'minecraft:plain'), (True, 'minecraft:mod')):
            ctx = self.make_ctx()
            ctx.bridge.modded = modded
            ctx.events_since = lambda tick: [{'type': 'sound', 'tick': tick, 'name': sound}]
            beats.run_beats(entry_with([beat]), ctx)
            ctx.bridge.modded = not modded
            with self.assertRaises(beats.BeatTimeout):
                beats.run_beats(entry_with([beat]), ctx)

    def test_wait_for_bare_particle_matches_namespaced_event(self) -> None:
        ctx = self.make_ctx()
        ctx.events_since = lambda tick: [{'type': 'particle', 'tick': tick, 'name': 'minecraft:cloud'}]
        beats.run_beats(entry_with([{'verb': 'waitFor', 'particle': 'cloud', 'timeout': 3}]), ctx)
        ctx.wait_ticks.assert_not_called()


    def test_look_at_aims_from_player_eye_height(self) -> None:
        ctx = self.make_ctx()
        beats.run_beats(entry_with([{'verb': 'lookAt', 'offset': [0.5, 1.62, -10.5], 'aimError': 0}]), ctx)
        name, values = ctx.bridge.command.call_args.args[0], ctx.bridge.command.call_args.kwargs
        self.assertEqual(name, 'look')
        self.assertAlmostEqual(values['pitch'], 0.0, places=6)
        self.assertEqual(beats.manifest.PLAYER_EYE_HEIGHT, 1.62)

    def test_wait_for_other_particle_times_out(self) -> None:
        ctx = self.make_ctx()
        ctx.events_since = lambda tick: [{'type': 'particle', 'tick': tick, 'name': 'minecraft:flame'}]
        with self.assertRaises(beats.BeatTimeout):
            beats.run_beats(entry_with([{'verb': 'waitFor', 'particle': 'cloud', 'timeout': 3}]), ctx)
        self.assertEqual(ctx.wait_ticks.call_count, 3)


    def test_slot_beat_selects_the_hotbar_index(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        beats.run_beats(entry_with([{'verb': 'slot', 'index': 3}]), ctx)
        ctx.bridge.command.assert_called_once_with('slot', index=3)

    def test_inventory_cursor_moves_before_click_and_settles(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        ctx.bridge.state.return_value.update(cursor={'x': 10.0, 'y': 20.0},
            container={'id': 7, 'slots': [{'index': 38, 'screenX': 190.0, 'screenY': 110.0}]})
        beats.run_beats(entry_with([{'verb': 'window', 'action': 'click', 'slot': 38, 'button': 1}]), ctx)
        calls: list = ctx.bridge.command.call_args_list
        cursor_calls: list = [call for call in calls if call.args == ('cursor',)]
        self.assertEqual(cursor_calls, [mock.call('cursor', x=190.0, y=110.0, containerId=7)])
        self.assertEqual(calls[-1], mock.call('window', action='click', slot=38, button=1, containerId=7))
        self.assertEqual(ctx.wait_ticks.call_args_list, [mock.call(11), mock.call(1), mock.call(2)])

    def test_window_waits_for_a_server_inventory_on_both_takes(self) -> None:
        for control in (True, False):
            ctx = self.make_ctx()
            ctx.control = control
            ready = dict(ctx.bridge.state.return_value, cursor={'x': 10.0, 'y': 20.0},
                         container={'id': 4, 'slots': [{'index': 34, 'screenX': 160.0, 'screenY': 120.0}]})
            ctx.bridge.state.side_effect = [{}, {}, ready, ready, ready]
            beats.run_beat({'verb': 'window', 'action': 'shift', 'slot': 34}, ctx)
            self.assertEqual(ctx.wait_ticks.call_args_list[:2], [mock.call(1), mock.call(1)])
            ctx.bridge.command.assert_called_with('window', action='shift', slot=34, containerId=4)

    def test_missing_inventory_is_a_failed_take_and_never_a_click(self) -> None:
        ctx = self.make_ctx()
        with self.assertRaisesRegex(beats.BeatTimeout, 'Inventory did not open'):
            beats.run_beat({'verb': 'window', 'action': 'shift', 'slot': 34}, ctx)
        ctx.bridge.command.assert_not_called()
        self.assertEqual(ctx.wait_ticks.call_count, 10)

    def test_inventory_click_pause_holds_the_settled_cursor_before_pressing(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        ctx.bridge.state.return_value.update(cursor={'x': 10.0, 'y': 20.0},
            container={'id': 7, 'slots': [{'index': 38, 'screenX': 190.0, 'screenY': 110.0}]})
        beats.run_beats(entry_with([{'verb': 'window', 'action': 'shift', 'slot': 38, 'pause': 5}]), ctx)
        self.assertEqual(ctx.wait_ticks.call_args_list, [mock.call(11), mock.call(5), mock.call(2)])
        self.assertEqual(ctx.bridge.command.call_args_list[-1], mock.call('window', action='shift', slot=38, containerId=7))

    def test_a_point_with_ticks_asks_for_that_minimum_and_waits_the_longer_of_it_and_the_plan(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        beats.run_steps([{'verb': 'point', 'x': 10, 'y': 10, 'ticks': 16}, {'verb': 'point', 'x': 40, 'y': 10}], ctx)
        self.assertEqual(ctx.bridge.command.call_args_list, [mock.call('cursor', x=10.0, y=10.0, ticks=16), mock.call('cursor', x=40.0, y=10.0)])
        self.assertEqual(ctx.wait_ticks.call_args_list, [mock.call(16), mock.call(11)])

    def test_inventory_short_moves_take_less_time_and_keep_action(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        ctx.bridge.state.return_value.update(cursor={'x': 10.0, 'y': 20.0},
            container={'id': 8, 'slots': [{'index': 0, 'screenX': 28.0, 'screenY': 20.0}]})
        for action in ('shift', 'drop'):
            ctx.bridge.command.reset_mock()
            ctx.wait_ticks.reset_mock()
            beats.run_beats(entry_with([{'verb': 'window', 'action': action, 'slot': 0}]), ctx)
            self.assertEqual(ctx.bridge.command.call_count, 2)
            ctx.bridge.command.assert_called_with('window', action=action, slot=0, containerId=8)

    def test_unfinished_cursor_prevents_inventory_click(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        ctx.bridge.state.return_value.update(cursor={'x': 10.0, 'y': 20.0}, cursorMoving=True,
            container={'id': 8, 'slots': [{'index': 0, 'screenX': 28.0, 'screenY': 20.0}]})
        with self.assertRaises(beats.BeatTimeout):
            beats.run_beats(entry_with([{'verb': 'window', 'action': 'click', 'slot': 0}]), ctx)
        ctx.bridge.command.assert_called_once_with('cursor', x=28.0, y=20.0, containerId=8)

    def test_inventory_missing_slot_fails_before_moving_or_clicking(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        ctx.bridge.state.return_value.update(cursor={'x': 0, 'y': 0}, container={'id': 7, 'slots': []})
        with self.assertRaises(RuntimeError):
            beats.run_beats(entry_with([{'verb': 'window', 'action': 'click', 'slot': 38}]), ctx)
        ctx.bridge.command.assert_not_called()

    def test_inventory_hover_moves_without_clicking_and_holds_tooltip(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        ctx.bridge.state.return_value.update(cursor={'x': 10.0, 'y': 20.0},
            container={'id': 8, 'slots': [{'index': 0, 'screenX': 28.0, 'screenY': 20.0}]})
        beats.run_beats(entry_with([{'verb': 'window', 'action': 'hover', 'slot': 0}]), ctx)
        self.assertEqual(ctx.bridge.command.call_count, 1)
        self.assertTrue(all(call.args == ('cursor',) for call in ctx.bridge.command.call_args_list))
        ctx.wait_ticks.assert_called_with(12)

    def test_menu_button_uses_visible_control_position(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        ctx.bridge.state.return_value.update(cursor={'x': 10.0, 'y': 20.0},
            container={'id': 9, 'slots': [], 'controls': [{'index': 1, 'screenX': 28.0, 'screenY': 20.0}]})
        beats.run_beats(entry_with([{'verb': 'window', 'action': 'button', 'index': 1}]), ctx)
        self.assertEqual(ctx.bridge.command.call_count, 2)
        ctx.bridge.command.assert_called_with('window', action='button', index=1, containerId=9)

    def recipe_ctx(self) -> beats.BeatContext:
        ctx: beats.BeatContext = self.make_ctx()
        names: list[str] = ['recipeBook.toggle', 'recipeBook.all', 'recipeBook.filter', 'recipeBook.search', 'Guardian Core']
        ctx.bridge.state.return_value.update(cursor={'x': 10, 'y': 20}, container={
            'id': 9, 'recipeBookVisible': False, 'recipeBookFiltering': True,
            'slots': [{'index': 0, 'name': 'Guardian Core', 'count': 1}],
            'controls': [{'index': index, 'name': name, 'screenX': 28, 'screenY': 20} for index, name in enumerate(names)],
        })
        return ctx

    def test_recipe_book_search_uses_visible_controls_and_waits_for_the_named_result(self) -> None:
        ctx: beats.BeatContext = self.recipe_ctx()
        beats.run_beats(entry_with([{'verb': 'window', 'action': 'recipe', 'name': 'Guardian Core'}]), ctx)
        actions: list = [call for call in ctx.bridge.command.call_args_list if call.args != ('cursor',)]
        self.assertEqual(actions, [mock.call('window', action='button', index=index, containerId=9) for index in range(4)]
                         + [mock.call('recipe-search', text='Guardian Core', containerId=9),
                            mock.call('window', action='button', index=4, containerId=9)])

    def test_recipe_book_preserves_an_open_book_and_all_recipes_filter(self) -> None:
        ctx: beats.BeatContext = self.recipe_ctx()
        ctx.bridge.state.return_value['container'].update(recipeBookVisible=True, recipeBookFiltering=False)
        beats.run_beats(entry_with([{'verb': 'window', 'action': 'recipe', 'name': 'Guardian Core'}]), ctx)
        clicks: list[int] = [call.kwargs['index'] for call in ctx.bridge.command.call_args_list if call.args == ('window',)]
        self.assertEqual(clicks, [1, 3, 4])

    def test_recipe_book_missing_named_recipe_fails_before_crafting(self) -> None:
        ctx: beats.BeatContext = self.recipe_ctx()
        ctx.bridge.state.return_value['container']['controls'].pop()
        with self.assertRaisesRegex(RuntimeError, 'Expected one visible container control named Guardian Core, found 0'):
            beats.run_beats(entry_with([{'verb': 'window', 'action': 'recipe', 'name': 'Guardian Core'}]), ctx)
        ctx.bridge.command.assert_called_with('recipe-search', text='Guardian Core', containerId=9)

    def test_recipe_book_ghost_output_does_not_count_as_a_crafted_result(self) -> None:
        ctx: beats.BeatContext = self.recipe_ctx()
        ctx.bridge.state.return_value['container']['slots'][0]['count'] = 0
        with self.assertRaisesRegex(beats.BeatTimeout, 'Recipe book did not place craftable ingredients'):
            beats.run_beats(entry_with([{'verb': 'window', 'action': 'recipe', 'name': 'Guardian Core'}]), ctx)
        self.assertEqual(ctx.wait_ticks.call_args_list[-20:], [mock.call(2)] * 20)

    def test_grid_recipe_splits_stacks_and_returns_excess(self) -> None:
        slots = [dict(index=38, item='minecraft:iron_ingot', count=4),
                 dict(index=39, item='minecraft:stick', count=1),
                 dict(index=42, item='minecraft:stick', count=1)]
        self.assertEqual(beats.grid_clicks('Iron Pickaxe', slots),
                         [(38, 0), (1, 1), (2, 1), (3, 1), (38, 0), (39, 0), (5, 1), (42, 0), (8, 1)])
        with self.assertRaisesRegex(RuntimeError, 'Missing stick'):
            beats.grid_clicks('Iron Pickaxe', slots[:-1])
        with self.assertRaisesRegex(RuntimeError, 'empty crafting grid'):
            beats.grid_clicks('Iron Pickaxe', slots + [dict(index=5, count=1)])

    def test_crafting_scenes_place_real_ingredients_in_grid(self) -> None:
        items = dict(i='iron_ingot', d='diamond', s='stick', g='gold_ingot', a='apple',
                     t='string', h='tripwire_hook', p='paper', r='poppy', y='dandelion', b='bone_meal')
        for name, grid in [('Iron Axe', 'ii.is..s.'), ('Iron Chestplate', 'i.iiiiiii'),
                           ('Diamond Chestplate', 'd.ddddddd'), ('Golden Apple', 'ggggagggg'),
                           ('Crossbow', 'sistht.s.'), ('Green Poultice', 'pr.yb....')]:
            with self.subTest(recipe=name):
                stock = {index: code for index, code in enumerate(sorted(set(grid) - {'.'}), 10)}
                slots = [dict(index=index, item='minecraft:' + items[code], count=grid.count(code))
                         for index, code in stock.items()]
                placed = ['.'] * 9
                for index, button in beats.grid_clicks(name, slots):
                    if button == 0:
                        held = stock[index]
                    else:
                        self.assertEqual(placed[index - 1], '.')
                        placed[index - 1] = held
                self.assertEqual(''.join(placed), grid)
                with self.assertRaisesRegex(RuntimeError, 'Missing'):
                    beats.grid_clicks(name, slots[:-1])

    def test_recipe_book_requires_a_supported_open_container(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        with self.assertRaisesRegex(RuntimeError, 'Recipe selection requires a crafting screen'):
            beats.run_beats(entry_with([{'verb': 'window', 'action': 'recipe', 'name': 'Guardian Core'}]), ctx)
        ctx.bridge.command.assert_not_called()

    def test_inventory_list_and_close_do_not_move_cursor(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        beats.run_beats(entry_with([{'verb': 'window', 'action': 'list'}, {'verb': 'window', 'action': 'close'}]), ctx)
        self.assertEqual(ctx.bridge.command.call_args_list, [mock.call('window', action='list'), mock.call('window', action='close')])
        ctx.wait_ticks.assert_not_called()

    def test_anvil_name_beat_sends_the_text(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        beats.run_beats(entry_with([{'verb': 'anvilName', 'text': 'Blade of Dawn'}]), ctx)
        ctx.bridge.command.assert_called_once_with('anvil-name', text='Blade of Dawn')


class OpponentBeatsTest(unittest.TestCase):
    def make_ctx(self, opponent_running: bool = True) -> beats.BeatContext:
        bridge: mock.MagicMock = mock.MagicMock()
        bridge.state.return_value = {'position': {'x': 0.5, 'y': 64.0, 'z': 0.5}, 'ticks': 100, 'events': []}
        opponent: mock.MagicMock = mock.MagicMock()
        opponent.state.return_value = {'position': {'x': 0.5, 'y': 64.0, 'z': 3.5}, 'ticks': 900, 'events': []}
        return beats.BeatContext(bridge=bridge, rcon=mock.MagicMock(), actor='Magic_Psycho', origin=(0.0, 64.0, 0.0), wait_ticks=mock.MagicMock(),
                                 events_since=lambda tick: [], opponent='AQAOpponent', opponent_bridge=opponent if opponent_running else None)

    def test_opponent_beats_drive_only_the_opponent_client(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        beats.run_beats(entry_with([{'verb': 'look', 'yaw': 0, 'pitch': 5, 'actor': 'opponent'},
                                    {'verb': 'press', 'hold': ['forward'], 'ticks': 6, 'actor': 'opponent'},
                                    {'verb': 'click', 'key': 'attack', 'actor': 'opponent'}, {'verb': 'slot', 'index': 2, 'actor': 'opponent'},
                                    {'verb': 'window', 'action': 'close', 'actor': 'opponent'},
                                    {'verb': 'anvilName', 'text': 'Dawn', 'actor': 'opponent'}]), ctx)
        self.assertEqual(ctx.opponent_bridge.command.call_args_list, [mock.call('look', yaw=0.0, pitch=5.0, style='saccade', size=beats.DEFAULT_TARGET_SIZE),
                                                                      mock.call('keys', forward=True, leaseTicks=6),
                                                                      mock.call('click', key='attack'), mock.call('slot', index=2),
                                                                      mock.call('window', action='close'), mock.call('anvil-name', text='Dawn')])
        ctx.bridge.command.assert_not_called()

    def test_opponent_key_holds_wait_on_the_recording_clock(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        beats.run_beats(entry_with([{'verb': 'keys', 'hold': ['forward'], 'ticks': 8, 'actor': 'opponent'},
                                    {'verb': 'tap', 'key': 'jump', 'actor': 'opponent'}]), ctx)
        self.assertEqual(ctx.opponent_bridge.command.call_args_list, [mock.call('keys', forward=True, leaseTicks=8), mock.call('release'),
                                                                      mock.call('keys', jump=True, leaseTicks=2), mock.call('release')])
        self.assertEqual(ctx.wait_ticks.call_args_list, [mock.call(8), mock.call(2)])
        ctx.bridge.command.assert_not_called()

    def test_opponent_look_at_aims_from_the_opponent_eye(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        beats.run_beats(entry_with([{'verb': 'lookAt', 'offset': [0.5, 1.62, 0.5], 'actor': 'opponent', 'aimError': 0}]), ctx)
        values: dict = ctx.opponent_bridge.command.call_args.kwargs
        self.assertAlmostEqual(abs(values['yaw']), 180.0, places=3)
        self.assertAlmostEqual(values['pitch'], 0.0, places=6)
        ctx.bridge.state.assert_not_called()

    def test_actor_beats_stay_on_the_actor_client(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        beats.run_beats(entry_with([{'verb': 'keys', 'hold': ['jump'], 'ticks': 5}, {'verb': 'click', 'key': 'use'}]), ctx)
        self.assertEqual(ctx.bridge.command.call_args_list, [mock.call('keys', jump=True, leaseTicks=5), mock.call('release'), mock.call('click', key='use')])
        ctx.opponent_bridge.command.assert_not_called()

    def test_command_beat_substitutes_actor_and_opponent(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        beats.run_beats(entry_with([{'verb': 'command', 'text': 'tp {opponent} {actor}'}]), ctx)
        ctx.rcon.command.assert_called_once_with('tp AQAOpponent Magic_Psycho')

    def test_opponent_beat_without_the_opponent_client_fails(self) -> None:
        ctx: beats.BeatContext = self.make_ctx(opponent_running=False)
        with self.assertRaisesRegex(RuntimeError, 'click beat targets the opponent, but no opponent client is running'):
            beats.run_beats(entry_with([{'verb': 'click', 'key': 'attack', 'actor': 'opponent'}]), ctx)
        ctx.bridge.command.assert_not_called()


class UiVerbsTest(unittest.TestCase):
    TREE: dict = {'screen': 'adapt.main', 'widgets': [{'id': 'adapt.skill.agility', 'x': 10, 'y': 20, 'w': 40, 'h': 10, 'label': 'Agility'},
                                                       {'id': 'adapt.close', 'x': 100, 'y': 0, 'w': 10, 'h': 10, 'label': 'Close'}]}

    def make_ctx(self, trees: list[dict] | None = None) -> beats.BeatContext:
        bridge: mock.MagicMock = mock.MagicMock()
        bridge.state.return_value = {'ticks': 240}
        pending: list[dict] = list(trees if trees is not None else [self.TREE])
        bridge.command.side_effect = lambda operation, **values: {'ui': pending.pop(0) if len(pending) > 1 else pending[0]} if operation == 'ui' else {}
        return beats.BeatContext(bridge=bridge, rcon=mock.MagicMock(), actor='Magic_Psycho', origin=(0.0, 64.0, 0.0), wait_ticks=mock.MagicMock(),
                                 events_since=lambda tick: [])

    def play(self, ctx: beats.BeatContext, *steps: dict) -> None:
        beats.run_steps(list(steps), ctx)

    def commands(self, ctx: beats.BeatContext) -> list[mock._Call]:
        return [call for call in ctx.bridge.command.call_args_list if call.args[0] != 'ui']

    def test_mark_stores_the_client_tick_under_its_name(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        self.play(ctx, {'verb': 'mark', 'name': 'peak'}, {'verb': 'mark'})
        self.assertEqual(ctx.marks, {'peak': 240, 'marker': 240})

    def test_mark_hands_its_name_to_the_mark_hook_after_storing_the_tick(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        seen: list[tuple[str, dict]] = []
        ctx.on_mark = lambda name: seen.append((name, dict(ctx.marks)))
        self.play(ctx, {'verb': 'mark', 'name': 'trigger'})
        self.assertEqual(seen, [('trigger', {'trigger': 240})])

    def test_keybind_chat_and_scroll_forward_to_the_bridge(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        self.play(ctx, {'verb': 'keybind', 'name': 'key.adapt.open'}, {'verb': 'chat', 'text': '/adapt'}, {'verb': 'scroll', 'amount': -2})
        self.assertEqual(self.commands(ctx), [mock.call('keybind', name='key.adapt.open'), mock.call('chat', command='/adapt'), mock.call('scroll', amount=-2.0)])

    def test_mouse_defaults_to_a_left_click_and_takes_an_action_and_button(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        self.play(ctx, {'verb': 'mouse'}, {'verb': 'mouse', 'action': 'down', 'button': 1})
        self.assertEqual(self.commands(ctx), [mock.call('mouse', action='click', button=0), mock.call('mouse', action='down', button=1)])

    def test_hold_presses_the_button_waits_and_releases_it(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        self.play(ctx, {'verb': 'hold', 'ticks': 30, 'button': 1})
        self.assertEqual(self.commands(ctx), [mock.call('mouse', action='down', button=1), mock.call('mouse', action='up', button=1)])
        ctx.wait_ticks.fresh.assert_called_once_with(30)

    def test_hold_releases_the_button_on_a_recording_timeout(self) -> None:
        ctx = self.make_ctx()
        ctx.wait_ticks.fresh.side_effect = beats.BeatTimeout('late')
        with self.assertRaises(beats.BeatTimeout):
            self.play(ctx, {'verb': 'hold', 'ticks': 31})
        self.assertEqual(self.commands(ctx), [mock.call('mouse', action='down', button=0),
                                              mock.call('mouse', action='up', button=0)])

    def test_screen_key_defaults_to_a_tap(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        self.play(ctx, {'verb': 'screenKey', 'key': 'escape'}, {'verb': 'screenKey', 'key': 'e', 'action': 'down'})
        self.assertEqual(self.commands(ctx), [mock.call('screen-key', key='escape', action='tap'), mock.call('screen-key', key='e', action='down')])

    def test_point_eases_the_cursor_to_the_centre_of_a_widget(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        self.play(ctx, {'verb': 'point', 'widget': 'adapt.skill.agility', 'ticks': 10})
        self.assertEqual(self.commands(ctx), [mock.call('cursor', x=30.0, y=25.0, ticks=10)])
        ctx.wait_ticks.assert_called_once_with(10)

    def test_point_waits_until_the_cursor_stops(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        moving: list[bool] = [True, True, False]
        ctx.bridge.state.side_effect = lambda: {'ticks': 240, 'cursorMoving': moving.pop(0)}
        self.play(ctx, {'verb': 'point', 'x': 12, 'y': 34, 'ticks': 4})
        self.assertEqual(ctx.wait_ticks.call_args_list, [mock.call(4)])
        self.assertEqual(ctx.wait_ticks.fresh.call_args_list, [mock.call(1), mock.call(1)])

    def test_point_finds_a_widget_by_prefix_or_label(self) -> None:
        for beat, expected in (({'widgetPrefix': 'adapt.skill.'}, (30.0, 25.0)), ({'label': 'Close'}, (105.0, 5.0))):
            with self.subTest(beat=beat):
                ctx: beats.BeatContext = self.make_ctx()
                self.play(ctx, {'verb': 'point', **beat})
                self.assertEqual(self.commands(ctx), [mock.call('cursor', x=expected[0], y=expected[1])])

    def test_point_accepts_explicit_gui_coordinates_without_reading_the_ui(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        self.play(ctx, {'verb': 'point', 'x': 12, 'y': 34, 'ticks': 4})
        self.assertEqual(ctx.bridge.command.call_args_list, [mock.call('cursor', x=12.0, y=34.0, ticks=4)])

    def test_grid_targets_use_live_container_centres(self) -> None:
        ctx = self.make_ctx()
        ctx.bridge.state.return_value.update(container={'slots': [
            dict(index=2, screenX=109, screenY=48), dict(index=5, screenX=109, screenY=66)]})
        self.play(ctx, {'verb': 'drag', 'from': {'containerSlot': 2}, 'to': {'containerSlot': 5}, 'ticks': 8, 'button': 1})
        self.assertEqual(self.commands(ctx), [mock.call('cursor', x=109., y=48.),
                                               mock.call('mouse', action='down', button=1),
                                               mock.call('cursor', x=109., y=66., ticks=8),
                                               mock.call('mouse', action='up', button=1)])

    def test_bad_slot_target_never_presses_the_mouse(self) -> None:
        ctx = self.make_ctx()
        with self.assertRaises(beats.BeatTimeout):
            self.play(ctx, {'verb': 'point', 'containerSlot': 5})
        ctx.bridge.state.return_value.update(container={'slots': []})
        with self.assertRaisesRegex(RuntimeError, 'No visible container slot 5'):
            self.play(ctx, {'verb': 'point', 'containerSlot': 5})
        self.assertEqual(self.commands(ctx), [])

    def test_slot_and_widget_targets_are_unambiguous(self) -> None:
        self.assertEqual(beats.choreography.target_problems({'containerSlot': 0}), [])
        for invalid in [-1, False, 1.1]:
            self.assertTrue(beats.choreography.target_problems({'containerSlot': invalid}))
        self.assertTrue(beats.choreography.target_problems({'containerSlot': 1, 'x': 30, 'y': 40}))

    def test_point_at_a_missing_widget_fails_and_names_it(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        with self.assertRaisesRegex(RuntimeError, "No widget matches {'widget': 'adapt.nope'}"):
            self.play(ctx, {'verb': 'point', 'widget': 'adapt.nope'})
        self.assertEqual(self.commands(ctx), [])

    def test_drag_points_presses_eases_to_the_target_and_releases(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        self.play(ctx, {'verb': 'drag', 'from': {'widget': 'adapt.skill.agility'}, 'to': {'label': 'Close'}, 'ticks': 20, 'button': 1})
        self.assertEqual(self.commands(ctx), [mock.call('cursor', x=30.0, y=25.0), mock.call('mouse', action='down', button=1),
                                               mock.call('cursor', x=105.0, y=5.0, ticks=20), mock.call('mouse', action='up', button=1)])
        self.assertEqual(ctx.wait_ticks.call_args_list, [mock.call(0), mock.call(20)])

    def test_drag_accepts_coordinates_and_an_offset_from_the_start(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        self.play(ctx, {'verb': 'drag', 'from': {'x': 50, 'y': 60}, 'toOffset': [-10, 15]})
        self.assertEqual(self.commands(ctx), [mock.call('cursor', x=50.0, y=60.0), mock.call('mouse', action='down', button=0),
                                               mock.call('cursor', x=40.0, y=75.0, ticks=12), mock.call('mouse', action='up', button=0)])
        self.assertEqual(ctx.bridge.command.call_args_list.count(mock.call('ui')), 0)

    def test_drag_from_a_missing_widget_presses_nothing(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        with self.assertRaisesRegex(RuntimeError, "No widget matches {'widget': 'adapt.nope'}"):
            self.play(ctx, {'verb': 'drag', 'from': {'widget': 'adapt.nope'}, 'to': {'x': 1, 'y': 1}})
        self.assertEqual(self.commands(ctx), [])

    def test_wait_ui_returns_at_once_when_the_screen_and_widget_are_there(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        self.play(ctx, {'verb': 'waitUi', 'screen': 'adapt.main', 'widget': 'adapt.close'})
        ctx.wait_ticks.assert_not_called()

    def test_wait_ui_polls_until_the_screen_appears(self) -> None:
        ctx: beats.BeatContext = self.make_ctx([{'screen': None}, {'screen': None}, self.TREE])
        self.play(ctx, {'verb': 'waitUi', 'screen': 'adapt.main'})
        self.assertEqual(ctx.wait_ticks.call_args_list, [mock.call(1)] * 2)

    def test_wait_ui_without_a_ui_probe_treats_the_screen_as_closed(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        ctx.bridge.command.side_effect = lambda operation, **values: {'ui': None}
        with self.assertRaises(beats.BeatTimeout):
            self.play(ctx, {'verb': 'waitUi', 'screen': 'adapt.main', 'timeout': 3})

    def test_wait_ui_times_out_and_names_what_it_wanted(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        with self.assertRaisesRegex(beats.BeatTimeout, r"UI did not show \{'widget': 'adapt.nope', 'timeout': 5\} within 5 ticks"):
            self.play(ctx, {'verb': 'waitUi', 'widget': 'adapt.nope', 'timeout': 5})
        self.assertEqual(ctx.wait_ticks.call_count, 5)

    def test_an_unknown_verb_is_rejected_at_run_time(self) -> None:
        with self.assertRaisesRegex(ValueError, 'Unknown beat verb teleport'):
            self.play(self.make_ctx(), {'verb': 'teleport'})

    def test_every_new_verb_is_known_to_the_validator(self) -> None:
        for verb in ('mark', 'keybind', 'chat', 'point', 'mouse', 'hold', 'screenKey', 'scroll', 'waitUi', 'approach', 'glance', 'track', 'idle', 'watch'):
            with self.subTest(verb=verb):
                self.assertNotIn('has unknown verb ' + verb, choreography.beat_problems({'verb': verb}))



FRICTION: float = 0.546


def planned_ticks(angle: float, size: float, minimum: int) -> int:
    """A Fitts-law plan like the v2 bridge's: longer for larger turns onto smaller targets, never under the minimum."""
    return max(minimum, math.ceil(4 + 3 * math.log2(1 + angle / max(size, 0.1))))


class SimBridge:
    """A walking player for approach tests: forward heads for 0.215 blocks a tick, sprint 0.28, strafe 0.1, with vanilla
    ground friction keeping 0.546 of the velocity each tick. `lag` ticks pass on every state read, like the mailbox. A
    look replies with its planned `turnTicks`; with `turns` the view eases there over that many ticks and reports
    `turning`, otherwise it jumps. A track of a point eases the view toward it, a `lag`-tick time constant, until its
    lease ends."""

    def __init__(self, x: float = 0.5, z: float = 0.5, yaw: float = 0.0, moves: bool = True, lag: int = 0, turns: bool = False) -> None:
        self.x, self.z, self.yaw, self.pitch = x, z, yaw, 0.0
        self.turns = turns
        self.turn: tuple[float, float, int] | None = None
        self.follow: tuple[tuple[float, float, float], int, int] | None = None
        self.vx, self.vz = 0.0, 0.0
        self.tick = 0
        self.held: dict[str, int] = {}
        self.moves = moves
        self.lag = lag
        self.calls: list[tuple[str, dict]] = []
        self.plans: list[int] = []

    def state(self) -> dict:
        self.wait(self.lag)
        aim: tuple[float, float] = (self.turn[0], self.turn[1]) if self.turn else (self.yaw, self.pitch)
        return {'ticks': self.tick, 'position': {'x': self.x, 'y': 64.0, 'z': self.z, 'yaw': self.yaw, 'pitch': self.pitch},
                'aim': {'yaw': aim[0], 'pitch': aim[1]}, 'turning': self.turn is not None}

    def command(self, operation: str, **values: object) -> dict:
        self.calls.append((operation, values))
        if operation == 'look':
            self.follow = None
            if values.get('style') == 'instant':
                self.turn = None
                self.yaw, self.pitch = float(values['yaw']), float(values['pitch'])
                return {}
            angle: float = beats.turn_angle((self.yaw, self.pitch), (float(values['yaw']), float(values['pitch'])))
            plan: int = planned_ticks(angle, float(values.get('size', beats.DEFAULT_TARGET_SIZE)), int(values.get('ticks', 0) or 0))
            self.plans.append(plan)
            if self.turns:
                self.turn = (float(values['yaw']), float(values['pitch']), plan)
            else:
                self.turn = None
                self.yaw, self.pitch = float(values['yaw']), float(values['pitch'])
            return {'turnTicks': plan}
        if operation == 'track':
            ticks: int = int(values.get('ticks', 0) or 0)
            self.follow = (tuple(values['point']), self.tick + ticks, max(1, int(values.get('lag', 1) or 1))) if 'point' in values and ticks > 0 else None
        elif operation == 'keys':
            lease: int = int(values.pop('leaseTicks'))
            self.held.update({name: self.tick + lease for name, down in values.items() if down})
            for name in [name for name, down in values.items() if down is False]:
                self.held.pop(name, None)
        elif operation == 'release':
            self.held.clear()
        return {}

    def wait(self, ticks: int) -> None:
        for _ in range(ticks):
            self.tick += 1
            self.held = {name: until for name, until in self.held.items() if until > self.tick}
            if self.turn is not None:
                yaw, pitch, left = self.turn
                self.yaw += beats.wrap_degrees(yaw - self.yaw) / left
                self.pitch += (pitch - self.pitch) / left
                self.turn = (yaw, pitch, left - 1) if left > 1 else None
            elif self.follow is not None:
                point, until, lag = self.follow
                yaw, pitch = beats.look_angles((self.x, 64.0 + 1.62, self.z), point)
                self.yaw += beats.wrap_degrees(yaw - self.yaw) / lag
                self.pitch += (pitch - self.pitch) / lag
                if self.tick >= until:
                    self.follow = None
            if not self.moves:
                continue
            facing: float = math.radians(self.yaw)
            speed: float = (0.28 if 'sprint' in self.held else 0.215) if 'forward' in self.held else -0.215 if 'back' in self.held else 0.0
            side: float = 0.1 if 'left' in self.held else -0.1 if 'right' in self.held else 0.0
            self.vx = self.vx * FRICTION + (-math.sin(facing) * speed + math.cos(facing) * side) * (1 - FRICTION)
            self.vz = self.vz * FRICTION + (math.cos(facing) * speed + math.sin(facing) * side) * (1 - FRICTION)
            self.x += self.vx
            self.z += self.vz


def sim_ctx(bridge: SimBridge, seed: int = 7) -> beats.BeatContext:
    return beats.BeatContext(bridge=bridge, rcon=mock.MagicMock(), actor='Magic_Psycho', origin=(0.0, 64.0, 0.0), wait_ticks=bridge.wait,
                             events_since=lambda tick: [], seed=seed)


class WaitMotionTest(unittest.TestCase):
    def test_a_motion_still_running_after_a_late_schedule_gets_the_late_allowance(self) -> None:
        bridge: mock.MagicMock = mock.MagicMock()
        polls: list[bool] = [True] * (3 + beats.MOTION_LATE_TICKS) + [False]
        bridge.state.side_effect = lambda: {'cursorMoving': polls.pop(0)}
        waiter: mock.MagicMock = mock.MagicMock()
        self.assertEqual(beats.wait_motion(bridge, 'cursorMoving', 10, 3, waiter), 4 + beats.MOTION_LATE_TICKS)

    def test_a_motion_that_never_ends_still_times_out(self) -> None:
        bridge: mock.MagicMock = mock.MagicMock()
        bridge.state.return_value = {'turning': True}
        with self.assertRaisesRegex(beats.BeatTimeout, 'turning did not finish'):
            beats.wait_motion(bridge, 'turning', 10, 3, mock.MagicMock())


class HumanSeedTest(unittest.TestCase):
    def test_seed_is_the_first_eight_sha256_bytes_of_id_and_attempt_as_a_signed_long(self) -> None:
        digest: bytes = hashlib.sha256(b'adapt:agility/wall_jump#2').digest()
        self.assertEqual(beats.human_seed('adapt:agility/wall_jump', 2), int.from_bytes(digest[:8], 'big', signed=True))

    def test_seed_is_deterministic_per_take_and_attempt_and_fits_a_java_long(self) -> None:
        rng: random.Random = random.Random(11)
        for _ in range(200):
            identifier: str = ''.join(rng.choice('abcdefghij:/_-') for _ in range(rng.randint(1, 30)))
            attempt: int = rng.randint(1, 3)
            seed: int = beats.human_seed(identifier, attempt)
            self.assertEqual(seed, beats.human_seed(identifier, attempt))
            self.assertNotEqual(seed, beats.human_seed(identifier, attempt + 1))
            self.assertTrue(-2 ** 63 <= seed < 2 ** 63)

    def test_the_same_seed_replays_the_same_beat_commands(self) -> None:
        steps: list[dict] = [{'verb': 'lookAt', 'offset': [3, 1, -6]}, {'verb': 'approach', 'to': [4, 0, -8]}, {'verb': 'lookAt', 'offset': [-2, 2, 1]}]

        def calls(seed: int) -> list[tuple[str, dict]]:
            bridge: SimBridge = SimBridge()
            beats.run_steps(steps, sim_ctx(bridge, seed))
            return bridge.calls

        self.assertEqual(calls(beats.human_seed('x', 1)), calls(beats.human_seed('x', 1)))
        self.assertNotEqual(calls(beats.human_seed('x', 1)), calls(beats.human_seed('x', 2)))


class TurnProfileTest(unittest.TestCase):
    def test_the_turn_budget_covers_the_longest_plan_a_slowed_payoff_turn_and_the_requested_minimum(self) -> None:
        for requested in (None, 1, 40, 150):
            budget: int = beats.turn_budget(requested)
            self.assertGreaterEqual(budget, beats.WORST_TURN_TICKS + beats.TURN_SETTLE_TICKS)
            self.assertGreaterEqual(budget, math.ceil(beats.MIN_JERK_PEAK * math.hypot(180, 180) / (beats.PAYOFF_MAX_SPEED / 20)))
            self.assertGreaterEqual(budget, requested or 0)
        self.assertEqual(beats.turn_budget(10, 'instant'), 0)

    def test_payoff_turns_never_run_faster_than_the_payoff_speed(self) -> None:
        rng: random.Random = random.Random(3)
        for _ in range(300):
            start: float = rng.uniform(-180, 180)
            bridge: SimBridge = SimBridge(yaw=start, turns=True)
            target: list[float] = [rng.uniform(-12, 12), rng.uniform(-3, 4), rng.uniform(-12, 12)]
            beats.run_steps([{'verb': 'lookAt', 'offset': target}, {'verb': 'mark', 'name': 'trigger'}], sim_ctx(bridge, rng.getrandbits(63)))
            look: dict = next(values for operation, values in bridge.calls if operation == 'look')
            angle: float = beats.turn_angle((start, 0.0), (look['yaw'], look['pitch']))
            if angle > beats.PAYOFF_TURN_DEGREES:
                self.assertEqual((look['style'], look['maxSpeed']), ('pursuit', beats.PAYOFF_MAX_SPEED))
            else:
                self.assertNotIn('maxSpeed', look)

    def test_an_aim_error_is_left_to_the_bridge_and_never_applied_twice(self) -> None:
        rng: random.Random = random.Random(5)
        for _ in range(100):
            cone: float = rng.uniform(0.2, 6.0)
            offset: list[float] = [rng.uniform(-12, 12), rng.uniform(-3, 4), rng.uniform(-12, 12)]
            bridge: SimBridge = SimBridge(yaw=rng.uniform(-180, 180))
            beats.run_steps([{'verb': 'lookAt', 'offset': offset, 'aimError': cone}], sim_ctx(bridge, rng.getrandbits(63)))
            target: tuple[float, float] = beats.look_angles((0.5, 64.0 + 1.62, 0.5), (offset[0], 64.0 + offset[1], offset[2]))
            (only,) = [values for operation, values in bridge.calls if operation == 'look']
            self.assertAlmostEqual(beats.turn_angle((only['yaw'], only['pitch']), target), 0.0, places=9)
            self.assertEqual(only['aimError'], cone)


class StopNearBridge(SimBridge):
    """A walker whose bridge lets go of the walking keys on the tick the coast would carry it within `stopNear`."""

    def __init__(self, **values: object) -> None:
        super().__init__(**values)
        self.near: dict | None = None
        self.arrived: int = -1

    def command(self, operation: str, **values: object) -> dict:
        if operation == 'keys' and 'stopNear' in values:
            self.near = dict(values.pop('stopNear'))
            self.arrived = -1
            self.calls.append(('stopNear', dict(self.near)))
        if operation == 'release':
            self.near = None
        return super().command(operation, **values)

    def wait(self, ticks: int) -> None:
        for _ in range(ticks):
            if self.near is not None and 'point' in self.near:
                goal: list[float] = self.near['point']
                coast: float = math.hypot(self.vx, self.vz) * beats.APPROACH_COAST_TICKS
                if math.hypot(goal[0] - self.x, goal[2] - self.z) - coast <= float(self.near['within']):
                    for name in ('forward', 'sprint', 'back', 'left', 'right'):
                        self.held.pop(name, None)
                    self.near = None
                    self.arrived = self.tick
            super().wait(1)

    def state(self) -> dict:
        state: dict = super().state()
        state['walk'] = {'active': self.near is not None, 'arrived': self.arrived}
        return state


class ApproachTest(unittest.TestCase):
    def test_approach_bridge_stops_the_walk_on_the_tick_with_slow_reads(self) -> None:
        rng: random.Random = random.Random(21)
        for _ in range(60):
            bridge: StopNearBridge = StopNearBridge(yaw=rng.uniform(-180, 180), lag=rng.randint(3, 6))
            distance: float = rng.uniform(3.0, 12.0)
            heading: float = rng.uniform(0, 2 * math.pi)
            goal: list[float] = [0.5 + math.cos(heading) * distance, 0.0, 0.5 + math.sin(heading) * distance]
            beats.run_steps([{'verb': 'approach', 'to': goal, 'stop': 0.6}], sim_ctx(bridge, rng.getrandbits(63)))
            near: dict = next(values for operation, values in bridge.calls if operation == 'stopNear')
            self.assertEqual((near['point'][0], near['point'][2], near['within']), (goal[0], goal[2], 0.6))
            bridge.wait(20)
            self.assertLessEqual(math.hypot(bridge.x - goal[0], bridge.z - goal[2]), 0.6 + 0.05)

    def test_carried_approach_has_no_bridge_stop(self) -> None:
        bridge: StopNearBridge = StopNearBridge()
        beats.run_steps([{'verb': 'approach', 'to': [0.5, 0, 8.5], 'carry': True}], sim_ctx(bridge))
        self.assertNotIn('stopNear', [operation for operation, _ in bridge.calls])

    def test_a_slow_mark_after_a_carried_sprint_keeps_the_actor_sprinting(self) -> None:
        bridge: StopNearBridge = StopNearBridge()
        ctx: beats.BeatContext = sim_ctx(bridge)
        ctx.on_mark = lambda name: bridge.wait(12)
        beats.run_steps([{'verb': 'approach', 'to': [0.5, 0, 8.5], 'sprint': True, 'carry': True},
                         {'verb': 'mark', 'name': 'trigger'}], ctx)
        self.assertIn('forward', bridge.held)
        self.assertIn('sprint', bridge.held)
        bridge.wait(beats.APPROACH_CARRY_TICKS + 1)
        self.assertNotIn('forward', bridge.held)

    def test_a_mark_after_a_stopped_approach_sends_no_walking_keys(self) -> None:
        bridge: StopNearBridge = StopNearBridge()
        ctx: beats.BeatContext = sim_ctx(bridge)
        beats.run_steps([{'verb': 'approach', 'to': [0.5, 0, 8.5], 'sprint': True, 'carry': True},
                         {'verb': 'idle', 'ticks': 10}], ctx)
        sent: int = len(bridge.calls)
        beats.run_steps([{'verb': 'mark', 'name': 'trigger'}], ctx)
        self.assertNotIn('keys', [operation for operation, _ in bridge.calls[sent:]])

    def test_approach_ignores_an_arrival_left_from_an_earlier_walk(self) -> None:
        for carry in (True, False):
            bridge: StopNearBridge = StopNearBridge()
            bridge.arrived = 0
            bridge.wait(5)
            beats.run_steps([{'verb': 'approach', 'to': [0.5, 0, 8.5], 'stop': 0.5, 'carry': carry}], sim_ctx(bridge))
            self.assertLessEqual(math.hypot(bridge.x - 0.5, bridge.z - 8.5), 1.5, 'carry' if carry else 'stop')

    def test_approach_arrives_within_stop_inside_its_tick_bound(self) -> None:
        rng: random.Random = random.Random(9)
        for _ in range(150):
            bridge: SimBridge = SimBridge(yaw=rng.uniform(-180, 180))
            distance: float = rng.uniform(2.0, 20.0)
            heading: float = rng.uniform(0, 2 * math.pi)
            goal: list[float] = [0.5 + math.cos(heading) * distance, 0.0, 0.5 + math.sin(heading) * distance]
            stop: float = rng.choice([1.0, 1.5, 2.5])
            beat: dict = {'verb': 'approach', 'to': goal, 'stop': stop, 'sprint': rng.random() < 0.5}
            beats.run_steps([beat], sim_ctx(bridge, rng.getrandbits(63)))
            self.assertLessEqual(math.hypot(bridge.x - goal[0], bridge.z - goal[2]), stop)
            self.assertLessEqual(bridge.tick, beats.tick_budget([beat], (0.0, 64.0, 0.0), (0.5, 64.0, 0.5)))
            self.assertEqual(bridge.held, {})
            strafes: int = sum(1 for operation, values in bridge.calls if operation == 'keys' and ({'left', 'right'} & set(values)))
            self.assertLessEqual(strafes, 1)

    def test_approach_with_a_tight_stop_and_slow_state_reads_settles_inside_the_stop(self) -> None:
        rng: random.Random = random.Random(13)
        for _ in range(150):
            # A 0.4 stop is an 0.8 window, which a read interval of up to two lagged ticks plus the loop tick cannot step over.
            bridge: SimBridge = SimBridge(yaw=rng.uniform(-180, 180), lag=rng.randint(1, 2))
            distance: float = rng.uniform(2.0, 12.0)
            heading: float = rng.uniform(0, 2 * math.pi)
            goal: list[float] = [0.5 + math.cos(heading) * distance, 0.0, 0.5 + math.sin(heading) * distance]
            beats.run_steps([{'verb': 'approach', 'to': goal, 'stop': 0.4}], sim_ctx(bridge, rng.getrandbits(63)))
            bridge.wait(20)
            self.assertLessEqual(math.hypot(bridge.x - goal[0], bridge.z - goal[2]), 0.4)

    def test_approach_walks_a_curve_and_ends_facing_the_face_point(self) -> None:
        bridge: SimBridge = SimBridge()
        beats.run_steps([{'verb': 'approach', 'to': [0.5, 0, 12.5], 'face': [6.5, 1.62, 12.5]}], sim_ctx(bridge))
        points: list[list[float]] = [values['point'] for operation, values in bridge.calls if operation == 'track' and 'point' in values]
        self.assertGreater(len(points), 5)
        self.assertGreater(max(abs(point[0] - 0.5) for point in points), 0.1)
        yaw, _ = beats.look_angles((bridge.x, 64.0 + 1.62, bridge.z), (6.5, 64.0 + 1.62, 12.5))
        # The face turn is aimed while the walker still coasts a fraction of a block.
        self.assertLess(abs(beats.wrap_degrees(bridge.yaw - yaw)), 3.0)

    def test_a_short_tight_approach_arrives_although_turns_take_their_ticks(self) -> None:
        rng: random.Random = random.Random(19)
        for _ in range(120):
            bridge: SimBridge = SimBridge(x=1.5, z=3.9, yaw=rng.uniform(150, 210), lag=rng.randint(0, 1), turns=True)
            goal: list[float] = [0.5 + rng.uniform(-0.6, 0.6), 0.0, 1.4 - rng.uniform(0.0, 3.0)]
            beats.run_steps([{'verb': 'approach', 'to': goal, 'stop': 0.5}], sim_ctx(bridge, rng.getrandbits(63)))
            bridge.wait(20)
            self.assertLessEqual(math.hypot(bridge.x - goal[0], bridge.z - goal[2]), 0.5)

    def test_an_approach_that_overshoots_stops_near_the_goal_instead_of_walking_on(self) -> None:
        rng: random.Random = random.Random(23)
        for _ in range(200):
            bridge: SimBridge = SimBridge(yaw=rng.uniform(-20, 20), lag=rng.randint(1, 6), turns=True)
            goal: list[float] = [0.5 + rng.uniform(-1.2, 1.2), 0.0, 0.5 + rng.uniform(1.5, 4.0)]
            beats.run_steps([{'verb': 'approach', 'to': goal, 'stop': 0.3}], sim_ctx(bridge, rng.getrandbits(63)))
            bridge.wait(20)
            self.assertLessEqual(math.hypot(bridge.x - goal[0], bridge.z - goal[2]), 0.3 + beats.APPROACH_STRAFE_RANGE)

    def test_a_walker_carried_past_the_goal_lets_go_instead_of_walking_on(self) -> None:
        class Stubborn(SimBridge):
            def command(self, operation: str, **values: object) -> dict:
                return {} if operation == 'look' else super().command(operation, **values)

        bridge: Stubborn = Stubborn(yaw=0.0)
        goal: list[float] = [1.5, 0.0, 3.0]
        beats.run_steps([{'verb': 'approach', 'to': goal, 'stop': 0.3}], sim_ctx(bridge))
        bridge.wait(20)
        self.assertLessEqual(math.hypot(bridge.x - goal[0], bridge.z - goal[2]), 0.3 + beats.APPROACH_STRAFE_RANGE)

    def test_the_walking_view_pursues_a_point_ahead_with_a_lag_and_never_stares_at_the_feet(self) -> None:
        rng: random.Random = random.Random(17)
        for _ in range(60):
            bridge: SimBridge = SimBridge(yaw=rng.uniform(-180, 180))
            distance: float = rng.uniform(3.0, 14.0)
            goal: list[float] = [0.5 + rng.uniform(-3, 3), 0.0, 0.5 + distance]
            original = bridge.command
            eyes: list[tuple[float, float, float]] = []

            def command(operation: str, **values: object) -> dict:
                if operation == 'track' and 'point' in values:
                    eyes.append((bridge.x, 64.0 + 1.62, bridge.z))
                return original(operation, **values)

            bridge.command = command
            beats.run_steps([{'verb': 'approach', 'to': goal, 'stop': 0.5}], sim_ctx(bridge, rng.getrandbits(63)))
            tracks: list[dict] = [values for operation, values in bridge.calls if operation == 'track' and 'point' in values]
            self.assertTrue(tracks)
            # Only the opening turn and the face turn are looks; the steering between them is pursuit.
            self.assertLessEqual(sum(1 for operation, _ in bridge.calls if operation == 'look'), 2)
            for eye, values in zip(eyes, tracks):
                self.assertIn(values['lag'], set(range(beats.APPROACH_STEER_LAG[0], beats.APPROACH_STEER_LAG[1] + 1)) | {beats.APPROACH_NEAR_LAG})
                self.assertEqual(values['ticks'], beats.APPROACH_STEER_LEASE)
                self.assertLessEqual(beats.look_angles(eye, tuple(values['point']))[1], beats.APPROACH_MAX_PITCH + 1e-6)

    def test_near_the_goal_the_walking_view_keeps_looking_ahead_not_down_at_the_feet(self) -> None:
        # The bridge pursues the point for a lease of ticks while the body walks on; a point at the feet turns into a stare
        # at the ground (60 deg live), so the view keeps a point ahead along the heading at walking pitch.
        rng: random.Random = random.Random(5)
        for _ in range(40):
            here: tuple[float, float, float] = (0.0, 64.0, 0.0)
            eye: tuple[float, float, float] = (0.0, 65.62, 0.0)
            goal: tuple[float, float, float] = (rng.uniform(-0.4, 0.4), 64.0, -rng.uniform(0.2, 2.0))
            steer: beats.Steering = beats.Steering(rng, goal, goal, False)
            point: tuple[float, float, float] = steer.point(eye, here, False)
            self.assertGreaterEqual(beats.horizontal(here, point), steer.ahead - 1e-6)
            self.assertLessEqual(beats.look_angles(eye, point)[1], steer.horizon + 1e-6)
            heading: float = math.atan2(goal[2] - here[2], goal[0] - here[0])
            self.assertAlmostEqual(math.atan2(point[2] - here[2], point[0] - here[0]), heading, places=6)

    def test_a_walker_coasting_past_the_goal_keeps_looking_ahead_not_back(self) -> None:
        # Sprinting north onto a goal and drifting half a block past it turned the view round to face south (agility
        # wind_up, 2026-12-17): in the last steps the view keeps the heading it had.
        rng: random.Random = random.Random(3)
        goal: tuple[float, float, float] = (0.5, 64.0, -10.0)
        steer: beats.Steering = beats.Steering(rng, goal, goal, False)
        steer.point((0.5, 65.62, -6.0), (0.5, 64.0, -6.0), False)
        past: tuple[float, float, float] = (0.7, 64.0, -10.4)
        point: tuple[float, float, float] = steer.point((past[0], 65.62, past[2]), past, True)
        self.assertLess(point[2], past[2] - 1.0)

    def test_approach_starts_walking_while_the_opening_turn_settles(self) -> None:
        bridge: SimBridge = SimBridge(yaw=60.0)
        ticks: list[int] = []
        original = bridge.command

        def command(operation: str, **values: object) -> dict:
            ticks.append(bridge.tick)
            return original(operation, **values)

        bridge.command = command
        beats.run_steps([{'verb': 'approach', 'to': [0.5, 0, 10.5]}], sim_ctx(bridge))
        operations: list[str] = [operation for operation, _ in bridge.calls]
        walked: int = ticks[operations.index('keys')]
        self.assertLessEqual(walked - ticks[operations.index('look')], max(1, bridge.plans[0] // 2))
        self.assertGreater(bridge.plans[0] // 2, 1)

    def test_an_actor_that_cannot_walk_fails_the_take_after_the_budget_and_lets_go(self) -> None:
        bridge: SimBridge = SimBridge(moves=False)
        with self.assertRaisesRegex(beats.BeatTimeout, 'approach did not reach'):
            beats.run_steps([{'verb': 'approach', 'to': [0.5, 0, 10.5]}], sim_ctx(bridge))
        self.assertEqual(bridge.tick, beats.approach_budget(10.0))
        self.assertEqual(bridge.calls[-2:], [('release', {}), ('track', {'ticks': 0})])
        hops: list[dict] = [values for operation, values in bridge.calls if operation == 'keys' and values.get('jump') is True]
        self.assertGreater(len(hops), 1)

    def test_a_tight_approach_to_a_ground_point_ends_at_walking_pitch_not_at_the_feet(self) -> None:
        # Facing the ground point the walker stands on is a stare at its own boots (84 deg live, 50 ticks of turn on a
        # site take); without `face` the walk ends looking on along its heading at walking pitch.
        for seed in range(12):
            bridge: SimBridge = SimBridge()
            beats.run_steps([{'verb': 'approach', 'to': [0.5, 0, 6.5], 'stop': 0.3}], sim_ctx(bridge, seed))
            looks: list[dict] = [values for operation, values in bridge.calls if operation == 'look']
            self.assertLessEqual(float(looks[-1]['pitch']), beats.APPROACH_PITCH[1] + 1e-6)
            self.assertLess(abs(beats.wrap_degrees(float(looks[-1]['yaw']))), 30.0)

    def test_a_walker_at_rest_just_past_a_tight_stop_has_arrived(self) -> None:
        # A carried sprint coasts 1.7 blocks past a 1.4 block stop and stands there (agility wind_up on the road): the next
        # approach ends instead of running out its budget.
        bridge: SimBridge = SimBridge(z=0.5, moves=False)
        beats.run_steps([{'verb': 'approach', 'to': [0.5, 0, 2.2], 'stop': 1.4, 'face': False}], sim_ctx(bridge))
        self.assertLess(bridge.tick, beats.approach_budget(1.7))

    def test_an_actor_already_there_only_turns_to_face(self) -> None:
        bridge: SimBridge = SimBridge()
        beats.run_steps([{'verb': 'approach', 'to': [1.0, 0, 1.0]}], sim_ctx(bridge))
        self.assertEqual({operation for operation, _ in bridge.calls}, {'look'})


class GazeVerbsTest(unittest.TestCase):
    def test_glance_turns_holds_and_returns_near_the_previous_aim(self) -> None:
        misses: set[float] = set()
        for seed in range(12):
            bridge: SimBridge = SimBridge(yaw=30.0)
            beats.run_steps([{'verb': 'glance', 'yaw': -40, 'pitch': 10, 'hold': 12}], sim_ctx(bridge, seed))
            looks: list[dict] = [values for operation, values in bridge.calls if operation == 'look']
            self.assertEqual((looks[0]['yaw'], looks[0]['pitch']), (-40.0, 10.0))
            miss: float = beats.turn_angle((looks[1]['yaw'], looks[1]['pitch']), (30.0, 0.0))
            self.assertTrue(beats.GLANCE_RETURN_MISS[0] - 1e-9 <= miss <= beats.GLANCE_RETURN_MISS[1] + 1e-9, miss)
            misses.add(round(miss, 3))
            self.assertGreaterEqual(bridge.tick, 12 + bridge.plans[0] + bridge.plans[1])
        self.assertGreater(len(misses), 6)

    def test_track_resolves_a_tagged_entity_to_its_uuid_over_rcon(self) -> None:
        bridge: SimBridge = SimBridge()
        ctx: beats.BeatContext = sim_ctx(bridge)
        ctx.rcon.command.return_value = 'Zombie has the following entity data: [I; 1, -2, 3, 4]'
        beats.run_steps([{'verb': 'track', 'target': 'tag:demo_mob', 'ticks': 30, 'lag': 3}], ctx)
        ctx.rcon.command.assert_called_once_with('execute at Magic_Psycho run data get entity @e[tag=demo_mob,limit=1,sort=nearest] UUID')
        self.assertEqual(bridge.calls, [('track', {'ticks': 30, 'entity': '00000001-ffff-fffe-0000-000300000004', 'lag': 3})])
        self.assertEqual(bridge.tick, 30)

    def test_track_of_the_opponent_and_of_a_origin_point(self) -> None:
        bridge: SimBridge = SimBridge()
        ctx: beats.BeatContext = sim_ctx(bridge)
        ctx.opponent = 'AQAOpponent'
        ctx.rcon.command.return_value = '[I; 0, 0, 0, 1]'
        beats.run_steps([{'verb': 'track', 'target': 'opponent', 'ticks': 5}, {'verb': 'track', 'point': [1, 2, 3], 'ticks': 5}], ctx)
        ctx.rcon.command.assert_called_once_with('execute at Magic_Psycho run data get entity AQAOpponent UUID')
        self.assertEqual(bridge.calls[1], ('track', {'ticks': 5, 'point': [1.0, 66.0, 3.0]}))

    def test_an_unfinished_track_fails(self) -> None:
        bridge: mock.MagicMock = mock.MagicMock()
        bridge.state.return_value = {'ticks': 0, 'tracking': True}
        ctx: beats.BeatContext = beats.BeatContext(bridge=bridge, rcon=mock.MagicMock(), actor='A', origin=(0.0, 0.0, 0.0), wait_ticks=mock.MagicMock(),
                                                   events_since=lambda tick: [])
        with self.assertRaisesRegex(beats.BeatTimeout, 'tracking'):
            beats.run_steps([{'verb': 'track', 'point': [0, 0, 0], 'ticks': 5}], ctx)

    def test_idle_turns_drift_on_and_waits(self) -> None:
        bridge: SimBridge = SimBridge()
        beats.run_steps([{'verb': 'idle', 'ticks': 9}], sim_ctx(bridge))
        self.assertEqual((bridge.calls, bridge.tick), ([('drift', {'on': True})], 9))

    def test_watch_a_point_settles_on_it_and_holds_with_drift(self) -> None:
        bridge: SimBridge = SimBridge()
        beats.run_steps([{'verb': 'watch', 'at': [0.5, 1.62, 8.5], 'ticks': 30}], sim_ctx(bridge))
        self.assertEqual([operation for operation, _ in bridge.calls], ['look', 'drift'])
        self.assertAlmostEqual(bridge.yaw, 0.0, places=6)
        self.assertGreaterEqual(bridge.tick, 30 + bridge.plans[0])

    def test_watch_with_an_aim_error_rests_off_the_point(self) -> None:
        bridge: SimBridge = SimBridge()
        beats.run_steps([{'verb': 'watch', 'at': [0.5, 1.62, 8.5], 'ticks': 20, 'aimError': 2}], sim_ctx(bridge))
        self.assertEqual([operation for operation, _ in bridge.calls], ['look', 'drift'])
        self.assertEqual(bridge.calls[0][1]['aimError'], 2.0)

    def test_watch_a_target_pursues_it_for_its_ticks(self) -> None:
        bridge: SimBridge = SimBridge()
        ctx: beats.BeatContext = sim_ctx(bridge)
        ctx.rcon.command.return_value = '[I; 0, 0, 0, 2]'
        beats.run_steps([{'verb': 'watch', 'target': 'tag:result', 'ticks': 25}], ctx)
        self.assertEqual(bridge.calls, [('track', {'ticks': 25, 'entity': '00000000-0000-0000-0000-000000000002'})])

    def test_a_reply_without_a_uuid_fails_by_name(self) -> None:
        with self.assertRaisesRegex(RuntimeError, 'No entity UUID'):
            beats.uuid_from_reply('No entity was found')


class TickBudgetTest(unittest.TestCase):
    def test_budget_counts_turns_approaches_cursor_travel_and_waits(self) -> None:
        origin: tuple[float, float, float] = (0.0, 64.0, 0.0)
        steps: list[dict] = [{'verb': 'look', 'yaw': 10, 'pitch': 0, 'style': 'instant'}, {'verb': 'approach', 'to': [0, 0, 10]},
                             {'verb': 'wait', 'ticks': 7}, {'verb': 'window', 'action': 'click', 'slot': 3}]
        expected: int = beats.approach_budget(10.0) + 2 * beats.turn_budget() + 7 + beats.window_budget({'action': 'click'})
        self.assertEqual(beats.tick_budget(steps, origin, (0.0, 64.0, 0.0)), expected)
        self.assertGreater(beats.window_budget({'action': 'click'}), beats.CURSOR_TICKS[1])

    def test_a_second_approach_is_measured_from_where_the_first_ended(self) -> None:
        steps: list[dict] = [{'verb': 'approach', 'to': [0, 0, 10]}, {'verb': 'approach', 'to': [0, 0, 12]}]
        one: int = beats.tick_budget(steps[:1], (0.0, 0.0, 0.0), (0.0, 0.0, 0.0))
        self.assertEqual(beats.tick_budget(steps, (0.0, 0.0, 0.0), (0.0, 0.0, 0.0)) - one, beats.tick_budget(steps[1:], (0.0, 0.0, 0.0), (0.0, 0.0, 10.0)))

    def test_look_at_budget_is_one_planned_turn_with_or_without_an_aim_error(self) -> None:
        for beat in ({'verb': 'lookAt', 'offset': [0, 0, 1], 'aimError': 2}, {'verb': 'lookAt', 'offset': [0, 0, 1]}):
            self.assertEqual(beats.tick_budget([beat], (0.0, 0.0, 0.0), (0.0, 0.0, 0.0)), beats.turn_budget())

    def test_spar_and_a_projectile_track_budget_their_timeout_and_the_wait_for_the_arrow(self) -> None:
        self.assertEqual(beats.tick_budget([{'verb': 'spar', 'target': 'tag:mob', 'timeout': 90}], (0.0, 0.0, 0.0), (0.0, 0.0, 0.0)), beats.turn_budget() + 91)
        plain: int = beats.tick_budget([{'verb': 'track', 'target': 'tag:mob', 'ticks': 20}], (0.0, 0.0, 0.0), (0.0, 0.0, 0.0))
        arrow: int = beats.tick_budget([{'verb': 'track', 'target': 'projectile', 'ticks': 20}], (0.0, 0.0, 0.0), (0.0, 0.0, 0.0))
        self.assertEqual(arrow - plain, beats.PROJECTILE_WAIT_TICKS)


class PilotVocabularyTest(unittest.TestCase):
    """Moving-target approaches, carried walks, condition waits and the control replay added after the pilot run."""

    def pos_rcon(self, where: Callable[[], tuple[float, float, float]]) -> mock.MagicMock:
        rcon: mock.MagicMock = mock.MagicMock()
        rcon.command.side_effect = lambda text: ('[I; 0, 0, 0, 5]' if text.endswith(' UUID')
                                                 else 'has the following entity data: [%sd, %sd, %sd]' % where())
        return rcon

    def test_carried_approach_keeps_walking_into_the_next_beat_without_a_stop_or_face_turn(self) -> None:
        bridge: SimBridge = SimBridge()
        beats.run_steps([{'verb': 'approach', 'to': [0.5, 0, 8.5], 'carry': True}], sim_ctx(bridge))
        operations: list[str] = [operation for operation, _ in bridge.calls]
        self.assertNotIn('release', operations)
        self.assertEqual(bridge.calls[-1], ('keys', {'forward': True}))
        self.assertGreater(bridge.held.get('forward', 0), bridge.tick)

    def test_target_approach_follows_the_entity_and_stops_at_reach(self) -> None:
        bridge: SimBridge = SimBridge()
        mob: list[float] = [0.5, 64.0, 12.5]

        def where() -> tuple[float, float, float]:
            mob[0] += 0.05
            return mob[0], mob[1], mob[2]

        ctx: beats.BeatContext = sim_ctx(bridge)
        ctx.rcon = self.pos_rcon(where)
        beats.run_steps([{'verb': 'approach', 'target': 'tag:walkin'}], ctx)
        self.assertLessEqual(math.hypot(mob[0] - bridge.x, mob[2] - bridge.z), beats.APPROACH_REACH + 0.6)
        self.assertGreater(ctx.rcon.command.call_count, 2)

    def test_wait_for_near_returns_once_the_target_is_within_reach(self) -> None:
        bridge: SimBridge = SimBridge(moves=False)
        mob: list[float] = [0.5, 64.0, 8.5]

        def where() -> tuple[float, float, float]:
            mob[2] -= 0.5
            return mob[0], mob[1], mob[2]

        ctx: beats.BeatContext = sim_ctx(bridge)
        ctx.rcon = self.pos_rcon(where)
        beats.run_steps([{'verb': 'waitFor', 'near': {'target': 'tag:walkin', 'within': 2.0}, 'timeout': 40}], ctx)
        self.assertLessEqual(mob[2] - 0.5, 2.0)
        self.assertLess(bridge.tick, 40)

    def test_wait_for_crosshair_and_state_read_the_bridge_position(self) -> None:
        for beat, ready in (({'verb': 'waitFor', 'crosshair': 'entity'}, {'target': {'type': 'ENTITY'}}),
                            ({'verb': 'waitFor', 'state': 'inWater'}, {'inWater': True}),
                            ({'verb': 'waitFor', 'state': 'airborne'}, {'onGround': False})):
            with self.subTest(beat=beat):
                reads: list[dict] = [{'target': {'type': 'MISS'}, 'onGround': True}] * 3 + [ready]
                bridge: mock.MagicMock = mock.MagicMock()
                bridge.state.side_effect = lambda: {'ticks': 0, 'position': reads.pop(0) if len(reads) > 1 else reads[0]}
                waits: mock.MagicMock = mock.MagicMock()
                ctx: beats.BeatContext = beats.BeatContext(bridge=bridge, rcon=mock.MagicMock(), actor='Magic_Psycho', origin=(0.0, 64.0, 0.0),
                                                           wait_ticks=waits, events_since=lambda tick: [])
                beats.run_steps([beat], ctx)
                self.assertEqual(waits.call_count, 2)

    def test_bash_waits_for_descent_and_live_target(self) -> None:
        for control in (True, False):
            with self.subTest(control=control):
                bridge = mock.MagicMock()
                samples = [(64, True, 'ENTITY'), (64.6, False, 'ENTITY'), (65.2, False, 'ENTITY'),
                           (65.14, False, 'ENTITY'), (65, False, 'MISS'), (64.82, False, 'ENTITY')]
                def state():
                    y, ground, target = samples.pop(0)
                    return dict(ticks=0, position=dict(y=y, onGround=ground, target=dict(type=target)))
                bridge.state.side_effect = state
                ctx = beats.BeatContext(bridge=bridge, rcon=mock.Mock(), actor='Magic_Psycho', origin=(0, 64, 0),
                                        wait_ticks=mock.Mock(), events_since=lambda tick: [], control=control)
                beats.wait_for(dict(crosshair='entity', descending=True, timeout=6), ctx)
                self.assertEqual(4, ctx.wait_ticks.call_count)
                bridge.command.assert_not_called()

    def test_bash_never_accepts_a_landing_or_next_ascent_in_either_take(self) -> None:
        for control in (True, False):
            with self.subTest(control=control):
                bridge = mock.MagicMock()
                bridge.state.side_effect = [dict(ticks=t, position=dict(y=y, onGround=y == 64, target=dict(type='ENTITY')))
                                            for t, y in enumerate([64, 65.1, 64, 64.2, 64.6])]
                ctx = beats.BeatContext(bridge=bridge, rcon=mock.Mock(), actor='Magic_Psycho', origin=(0, 64, 0),
                                        wait_ticks=mock.Mock(), events_since=lambda tick: [], control=control)
                with self.assertRaisesRegex(beats.BeatTimeout, 'while descending'):
                    beats.wait_for(dict(crosshair='entity', descending=True, timeout=3), ctx)
                self.assertEqual([], ctx.absent)

    def test_descent_requires_boolean_and_entity_crosshair(self) -> None:
        for invalid in [dict(state='airborne', descending=True), dict(crosshair='entity', descending='yes')]:
            self.assertTrue(choreography.wait_for_problems(invalid, False))
        self.assertEqual([], choreography.wait_for_problems(dict(crosshair='entity', descending=True), False))

    def test_control_take_records_a_missing_outcome_instead_of_failing(self) -> None:
        bridge: mock.MagicMock = mock.MagicMock()
        bridge.state.return_value = {'ticks': 0, 'screen': None, 'position': {'onGround': True}}
        bridge.command.side_effect = lambda operation, **values: {'ui': {'screen': None}} if operation == 'ui' else {}
        ctx: beats.BeatContext = beats.BeatContext(bridge=bridge, rcon=mock.MagicMock(), actor='Magic_Psycho', origin=(0.0, 64.0, 0.0),
                                                   wait_ticks=mock.MagicMock(), events_since=lambda tick: [], control=True)
        beats.run_steps([{'verb': 'waitFor', 'sound': 'minecraft:entity.breeze.shoot', 'timeout': 5},
                         {'verb': 'waitUi', 'screen': 'adapt.main', 'timeout': 3},
                         {'verb': 'point', 'x': 10, 'y': 10}, {'verb': 'screenKey', 'key': 'escape'}], ctx)
        self.assertEqual(len(ctx.absent), 4)
        self.assertFalse([call for call in bridge.command.call_args_list if call.args[0] in ('cursor', 'screen-key')])

    def test_a_real_take_still_fails_on_a_missing_outcome(self) -> None:
        bridge: mock.MagicMock = mock.MagicMock()
        bridge.state.return_value = {'ticks': 0}
        ctx: beats.BeatContext = beats.BeatContext(bridge=bridge, rcon=mock.MagicMock(), actor='Magic_Psycho', origin=(0.0, 64.0, 0.0),
                                                   wait_ticks=mock.MagicMock(), events_since=lambda tick: [])
        with self.assertRaises(beats.BeatTimeout):
            beats.run_steps([{'verb': 'waitFor', 'state': 'swimming', 'timeout': 5}], ctx)

    def test_a_gone_target_fails_the_attempt_but_not_the_control(self) -> None:
        for control in (False, True):
            with self.subTest(control=control):
                bridge: mock.MagicMock = mock.MagicMock()
                bridge.state.return_value = {'ticks': 0}
                rcon: mock.MagicMock = mock.MagicMock()
                rcon.command.return_value = ''
                ctx: beats.BeatContext = beats.BeatContext(bridge=bridge, rcon=rcon, actor='Magic_Psycho', origin=(0.0, 64.0, 0.0),
                                                           wait_ticks=mock.MagicMock(), events_since=lambda tick: [], control=control)
                steps: list[dict] = [{'verb': 'track', 'target': 'tag:flint', 'ticks': 10}, {'verb': 'watch', 'target': 'tag:flint', 'ticks': 20}]
                if control:
                    beats.run_steps(steps, ctx)
                    self.assertEqual(len(ctx.absent), 2)
                else:
                    with self.assertRaises(beats.TargetGone):
                        beats.run_steps(steps, ctx)

    def test_beat_drift_sets_the_amplitude_for_the_hold(self) -> None:
        bridge: mock.MagicMock = mock.MagicMock()
        bridge.state.return_value = {'ticks': 0}
        ctx: beats.BeatContext = beats.BeatContext(bridge=bridge, rcon=mock.MagicMock(), actor='Magic_Psycho', origin=(0.0, 64.0, 0.0),
                                                   wait_ticks=mock.MagicMock(), events_since=lambda tick: [])
        beats.run_steps([{'verb': 'idle', 'ticks': 20, 'drift': 2.5}], ctx)
        self.assertIn(mock.call('drift', on=True, amplitude=2.5), bridge.command.call_args_list)


class Sparring(SimBridge):
    """A walker facing a mob that strolls along +x; the crosshair is on it whenever it is within 3.5 blocks."""

    def __init__(self, mob: list[float], **values: object) -> None:
        super().__init__(**values)
        self.mob = mob
        self.chase: tuple[int, int] | None = None

    def command(self, operation: str, **values: object) -> dict:
        if operation == 'track' and 'entity' in values:
            self.chase = (self.tick + int(values['ticks']), int(values.get('lag', 1)))
        return super().command(operation, **values)

    def wait(self, ticks: int) -> None:
        for _ in range(ticks):
            self.mob[0] += 0.04
            if self.chase is not None and self.tick < self.chase[0]:
                self.follow = ((self.mob[0], self.mob[1] + beats.ENTITY_CENTRE, self.mob[2]), self.chase[0], self.chase[1])
            super().wait(1)

    def state(self) -> dict:
        state: dict = super().state()
        near: bool = math.hypot(self.mob[0] - self.x, self.mob[2] - self.z) <= 3.5
        state['position']['target'] = {'type': 'ENTITY' if near else 'MISS'}
        return state


class SparTest(unittest.TestCase):
    def opening(self, *steps: dict, mob='zombie') -> choreography.Entry:
        entry = entry_with([dict(verb='look', yaw=0, pitch=9), *steps])
        entry.pre.append(f'adaptqa demo walkin mob 0 0 9 minecraft:{mob}')
        return entry

    def near(self):
        return dict(verb='waitFor', near=dict(target='tag:mob', within=6), timeout=31)

    def test_crouched_opening_keeps_the_lease_and_first_real_swing(self):
        press = dict(verb='press', hold=['sneak'], ticks=90)
        entry = self.opening(self.near(), dict(verb='spar', target='tag:mob', swings=1, timeout=50))
        entry.beats.insert(0, press)
        steps = beats.meet_walker(entry, entry.beats)
        self.assertEqual(steps[0], press)
        self.assertTrue(steps[2]['pursuing'])
        self.assertEqual((steps[2]['nearLimit'], steps[2]['timeout']), (6, 81))
        bridge = Sparring([0.5, 64.0, 3.1])
        ctx = self.ctx(bridge)
        beats.run_steps(steps, ctx)
        self.assertEqual(sum(op == 'click' for op, _ in bridge.calls), 1)
        self.assertIn('trigger', ctx.marks)
        self.assertEqual(sum(op == 'look' for op, _ in bridge.calls), 1)

    def test_pursuit_still_turns_to_a_mob_behind_the_player(self):
        bridge = Sparring([0.5, 64.0, -2.5], yaw=0.0)
        beats.run_steps([dict(verb='spar', target='tag:mob', pursuing=True)], self.ctx(bridge))
        operations = [op for op, _ in bridge.calls]
        self.assertLess(operations.index('look'), operations.index('track'))

    def test_hit_still_requires_the_sound_and_respects_the_absent_control(self):
        entry = self.opening(dict(verb='approach', target='tag:mob', stop=2.2), self.near(),
                             dict(verb='waitFor', sound='minecraft:entity.player.hurt', timeout=2),
                             dict(verb='mark', name='trigger'), dict(verb='idle', ticks=6))
        steps = beats.meet_walker(entry, entry.beats)
        self.assertEqual([s['verb'] for s in steps], ['look','track','waitFor','waitFor','mark','idle'])
        self.assertEqual(steps[2], self.near())
        bridge = Sparring([0.5, 64.0, 3.0])
        ctx = self.ctx(bridge)
        with self.assertRaises(beats.BeatTimeout):
            beats.wait_for(steps[3], ctx)
        ctx.control = True
        beats.wait_for(steps[3], ctx)
        self.assertTrue(ctx.absent)
        self.assertFalse(any(op == 'keys' for op, _ in bridge.calls))
        ctx.control = False
        ctx.events_since = lambda tick: [dict(type='sound', name=steps[3]['sound'], tick=tick)]
        beats.wait_for(steps[3], ctx)
        self.assertTrue(bridge.calls[-1][1]['back'])

    def test_shield_wait_and_press_survive_and_ranged_enemies_keep_the_original_walk(self):
        press = dict(verb='press', hold=['use'], ticks=90)
        cue = dict(verb='waitFor', sound='minecraft:item.shield.block', timeout=70)
        entry = self.opening(self.near(), press, dict(verb='track', target='tag:mob', ticks=60, wait=False),
                             cue, dict(verb='mark', name='trigger'), dict(verb='idle', ticks=6))
        steps = beats.meet_walker(entry, entry.beats)
        self.assertEqual(steps[2:5], [self.near(), press, dict(cue, recoil=True)])
        entry.pre[0] = entry.pre[0].replace('zombie','skeleton')
        self.assertEqual(beats.meet_walker(entry, entry.beats), entry.beats)

    def test_other_targets_and_two_walkers_keep_their_approach(self):
        entry = self.opening(self.near(), dict(verb='spar', target='tag:other', swings=1))
        self.assertEqual(beats.meet_walker(entry, entry.beats), entry.beats)
        entry.beats[-1]['target'] = 'tag:mob'
        entry.pre.append(entry.pre[0].replace(' mob ', ' other '))
        self.assertEqual(beats.meet_walker(entry, entry.beats), beats.moving_attack(entry.beats))



    def test_follow_up_tracks_knockback_without_lunging_or_predicting_a_climb(self):
        class Recoil(Sparring):
            hit = None
            def command(self, operation, **values):
                if operation == 'click' and self.hit is None:
                    self.hit = self.tick
                if self.hit is not None and self.tick - self.hit < 7:
                    if operation == 'look' or (operation == 'keys' and values.get('forward')):
                        raise AssertionError('chased the knockback')
                return super().command(operation, **values)
            def state(self):
                state = super().state()
                if self.hit is not None and self.tick - self.hit < 7:
                    age = self.tick - self.hit
                    state['tracked'] = dict(x=self.mob[0], y=64 + .24 * min(age, 7 - age), z=self.z + 3.6, alive=True)
                    state['position']['target'] = dict(type='MISS')
                return state
        bridge = Recoil([.5,64.,3.1])
        beats.run_steps([dict(verb='spar',target='tag:mob',swings=2,gap=[13,16])],self.ctx(bridge))
        self.assertEqual(sum(op == 'click' for op, _ in bridge.calls),2)
        self.assertGreaterEqual(bridge.tick - bridge.hit,13)

    def test_melee_reacquisition_keeps_the_aim_at_current_body_height(self):
        bridge = Sparring([.5,64.,3.1])
        state = bridge.state()
        state.update(ticks=41, tracked=dict(x=1.6,y=64.39,z=3.1,alive=True))
        state['position'].update(yaw=110,pitch=0)
        memo = {'last':(40,(1.6,64.,3.1))}
        beats.correct_aim(bridge,state,self.ctx(bridge),memo,melee=True)
        op, args = bridge.calls[-1]
        self.assertEqual(op,'look')
        self.assertLess(abs(args['pitch']),15)

    def test_spar_reads_the_mob_from_the_client_not_the_console(self) -> None:
        class Tracked(Sparring):
            def state(self) -> dict:
                state: dict = super().state()
                if self.chase is not None:
                    state['tracked'] = {'x': self.mob[0], 'y': self.mob[1], 'z': self.mob[2], 'alive': True,
                                        'distance': math.hypot(self.mob[0] - self.x, self.mob[2] - self.z)}
                return state

        bridge: Tracked = Tracked([0.5, 64.0, 7.5])
        ctx: beats.BeatContext = self.ctx(bridge)
        beats.run_steps([{'verb': 'spar', 'target': 'tag:mob', 'swings': 2}], ctx)
        reads: list[str] = [call.args[0] for call in ctx.rcon.command.call_args_list if call.args[0].endswith(' Pos')]
        self.assertLessEqual(len(reads), 1)
        self.assertEqual([operation for operation, _ in bridge.calls].count('click'), 2)

    def test_spar_fails_when_the_tracked_mob_dies(self) -> None:
        class Dying(Sparring):
            def state(self) -> dict:
                state: dict = super().state()
                if self.chase is not None:
                    state['tracked'] = {'x': self.mob[0], 'y': self.mob[1], 'z': self.mob[2], 'alive': False, 'distance': 9.0}
                return state

        with self.assertRaises(beats.TargetGone):
            beats.run_steps([{'verb': 'spar', 'target': 'tag:mob', 'swings': 1}], self.ctx(Dying([0.5, 64.0, 7.5])))

    def ctx(self, bridge: Sparring) -> beats.BeatContext:
        ctx: beats.BeatContext = sim_ctx(bridge)
        ctx.rcon.command.side_effect = lambda text: ('[I; 0, 0, 0, 9]' if text.endswith(' UUID')
                                                     else 'has the following entity data: [%sd, %sd, %sd]' % tuple(bridge.mob))
        return ctx

    def test_spar_keeps_its_range_from_a_moving_mob_and_swings_only_in_reach_after_the_cooldown(self) -> None:
        bridge: Sparring = Sparring([0.5, 64.0, 7.5])
        swings: list[tuple[int, float]] = []
        original = bridge.command

        def command(operation: str, **values: object) -> dict:
            if operation == 'click':
                swings.append((bridge.tick, math.hypot(bridge.mob[0] - bridge.x, bridge.mob[2] - bridge.z)))
            return original(operation, **values)

        bridge.command = command
        ctx: beats.BeatContext = self.ctx(bridge)
        beats.run_steps([{'verb': 'spar', 'target': 'tag:mob', 'swings': 3}], ctx)
        self.assertEqual(len(swings), 3)
        self.assertTrue(all(distance <= beats.SPAR_REACH for _, distance in swings), swings)
        gaps: list[int] = [later - earlier for (earlier, _), (later, _) in zip(swings, swings[1:])]
        self.assertTrue(all(gap >= beats.SPAR_SWING_TICKS[0] for gap in gaps), gaps)
        self.assertGreaterEqual(ctx.marks['trigger'], swings[-1][0])
        tracks: list[dict] = [values for operation, values in bridge.calls if operation == 'track']
        self.assertEqual(tracks[0], {'entity': '00000000-0000-0000-0000-000000000009', 'ticks': beats.SPAR_TIMEOUT, 'lag': beats.SPAR_LAG})
        self.assertEqual(tracks[-1]['ticks'], beats.SPAR_FOLLOW_TICKS)

    def test_spar_gap_sets_the_ticks_between_swings(self) -> None:
        bridge: Sparring = Sparring([0.5, 64.0, 3.0])
        swings: list[int] = []
        original = bridge.command

        def command(operation: str, **values: object) -> dict:
            if operation == 'click':
                swings.append(bridge.tick)
            return original(operation, **values)

        bridge.command = command
        beats.run_steps([{'verb': 'spar', 'target': 'tag:mob', 'swings': 4, 'gap': [7, 9]}], self.ctx(bridge))
        gaps: list[int] = [later - earlier for earlier, later in zip(swings, swings[1:])]
        self.assertEqual(len(swings), 4)
        self.assertTrue(all(7 <= gap <= 10 for gap in gaps), gaps)
        self.assertNotIn('forward', bridge.held)

    def test_spar_waits_for_a_mob_that_walks_in_instead_of_walking_at_it(self) -> None:
        class Approaching(Sparring):
            def wait(self, ticks: int) -> None:
                for _ in range(ticks):
                    self.mob[2] -= 0.12 if self.mob[2] - self.z > 2.6 else 0.0
                    SimBridge.wait(self, 1)

        bridge: Approaching = Approaching([0.5, 64.0, 9.5])
        beats.run_steps([{'verb': 'spar', 'target': 'tag:mob', 'swings': 1}], self.ctx(bridge))
        forward: list[dict] = [values for operation, values in bridge.calls if operation == 'keys' and values.get('forward') is True]
        self.assertLessEqual(len(forward), 1)
        self.assertLess(abs(bridge.z - 0.5), 0.3)

    def test_a_spar_before_the_trigger_is_seen_by_the_camera_planner(self) -> None:
        self.assertTrue(beats.spars_before_trigger([{'verb': 'idle', 'ticks': 3}, {'verb': 'spar', 'target': 'tag:m'}, {'verb': 'mark', 'name': 'trigger'}]))
        self.assertFalse(beats.spars_before_trigger([{'verb': 'mark', 'name': 'trigger'}, {'verb': 'spar', 'target': 'tag:m'}]))
        self.assertFalse(beats.spars_before_trigger([{'verb': 'spar', 'target': 'tag:m', 'actor': 'opponent'}]))

    def test_spar_opens_with_a_calm_turn_onto_a_mob_behind_the_actor(self) -> None:
        bridge: Sparring = Sparring([0.5, 64.0, -2.5], yaw=0.0)
        beats.run_steps([{'verb': 'spar', 'target': 'tag:mob', 'swings': 1}], self.ctx(bridge))
        first: dict = next(values for operation, values in bridge.calls if operation == 'look')
        self.assertEqual((first['style'], first['maxSpeed']), ('pursuit', beats.PAYOFF_MAX_SPEED))
        self.assertLess([operation for operation, _ in bridge.calls].index('look'), [operation for operation, _ in bridge.calls].index('track'))

    def test_a_charging_opponent_gets_braking_room_inside_reach(self) -> None:
        self.assertEqual(beats.spar_step(2.65, 2.2, 3.1, 0.18), 'back')
        self.assertEqual(beats.spar_step(2.65, 2.2, 3.1, 0.0), '')
        self.assertEqual(beats.spar_step(3.2, 2.2, 3.1, 0.55), '')
        self.assertEqual(beats.spar_step(3.2, 2.2, 3.1, -0.05), 'forward')

    def test_approach_checks_vertical_distance_before_a_swing(self) -> None:
        bridge = Sparring([0.5, 70.0, 3.0])
        with self.assertRaises(beats.BeatTimeout):
            beats.run_steps([dict(verb='spar', target='tag:mob', swings=1, nearLimit=3.5, timeout=15)], self.ctx(bridge))
        self.assertFalse(any(operation == 'click' for operation, _ in bridge.calls))

    def test_backstep_recovers_space_before_the_first_swing(self) -> None:
        bridge = Sparring([0.5, 64.0, 1.3])
        attacks = []
        original = bridge.command

        def command(operation: str, **values: object) -> dict:
            if operation == 'click':
                attacks.append(math.hypot(bridge.mob[0] - bridge.x, bridge.mob[2] - bridge.z))
            return original(operation, **values)

        bridge.command = command
        beats.run_steps([dict(verb='spar', target='tag:mob', swings=1, range=[2.2, 3.0])], self.ctx(bridge))
        self.assertEqual(len(attacks), 1)
        self.assertTrue(2.2 <= attacks[0] <= 3.0, attacks)

    def test_spar_steps_back_from_a_mob_that_crowds_it(self) -> None:
        bridge: Sparring = Sparring([0.5, 64.0, 1.3])
        beats.run_steps([{'verb': 'spar', 'target': 'tag:mob', 'swings': 1}], self.ctx(bridge))
        self.assertIn('back', [name for operation, values in bridge.calls if operation == 'keys' for name, down in values.items() if down is True])

    def test_spar_marks_the_named_swing_and_fails_when_the_mob_stays_out_of_reach(self) -> None:
        bridge: Sparring = Sparring([0.5, 64.0, 7.5], moves=False)
        with self.assertRaisesRegex(beats.BeatTimeout, 'spar swung 0 of 2 times at tag:mob within 30 ticks'):
            beats.run_steps([{'verb': 'spar', 'target': 'tag:mob', 'swings': 2, 'timeout': 30}], self.ctx(bridge))
        self.assertEqual(bridge.held, {})
        bridge = Sparring([0.5, 64.0, 3.0])
        ctx: beats.BeatContext = self.ctx(bridge)
        beats.run_steps([{'verb': 'spar', 'target': 'tag:mob', 'swings': 2, 'trigger': 1}], ctx)
        first: int = next(index for index, (operation, _) in enumerate(bridge.calls) if operation == 'click')
        self.assertIn('trigger', ctx.marks)
        self.assertLess(ctx.marks['trigger'], bridge.tick)
        target, tick, distance = ctx.spar_trigger
        self.assertEqual(target, 'tag:mob')
        self.assertLessEqual(tick, ctx.marks['trigger'])
        self.assertTrue(2 <= distance <= 3.5)
        self.assertEqual([operation for operation, _ in bridge.calls].count('click'), 2)
        self.assertGreater(first, 0)


class ProjectileTest(unittest.TestCase):
    def test_a_projectile_track_waits_for_the_arrow_and_tells_the_camera(self) -> None:
        bridge: SimBridge = SimBridge()
        ctx: beats.BeatContext = sim_ctx(bridge)
        replies: list[str] = ['', '', '[I; 0, 0, 0, 5]']
        ctx.rcon.command.side_effect = lambda text: replies.pop(0)
        focus: list[tuple[str, int]] = []
        ctx.on_focus = lambda uuid, ticks: focus.append((uuid, ticks))
        beats.run_steps([{'verb': 'track', 'target': 'projectile', 'ticks': 20}], ctx)
        self.assertIn(beats.PROJECTILE_SELECTOR, ctx.rcon.command.call_args.args[0])
        self.assertEqual(focus, [('00000000-0000-0000-0000-000000000005', 20)])
        self.assertEqual(bridge.calls, [('track', {'ticks': 20, 'entity': '00000000-0000-0000-0000-000000000005'})])
        self.assertEqual(bridge.tick, 2 + 20)

    def test_an_arrow_that_never_flies_is_a_gone_target(self) -> None:
        ctx: beats.BeatContext = sim_ctx(SimBridge())
        ctx.rcon.command.return_value = ''
        with self.assertRaisesRegex(beats.TargetGone, 'projectile is not in the world'):
            beats.run_steps([{'verb': 'watch', 'target': 'projectile', 'ticks': 20}], ctx)
        self.assertEqual(ctx.rcon.command.call_count, beats.PROJECTILE_WAIT_TICKS + 1)


class PayoffTest(unittest.TestCase):
    def test_the_last_view_move_before_each_cause_or_result_leads_the_payoff(self) -> None:
        steps: list[dict] = [{'verb': 'look', 'yaw': 0, 'pitch': 0}, {'verb': 'approach', 'to': [0, 0, 3]}, {'verb': 'wait', 'ticks': 2},
                             {'verb': 'mark', 'name': 'trigger'}, {'verb': 'glance', 'yaw': 10, 'pitch': 0}, {'verb': 'mark', 'name': 'result'},
                             {'verb': 'mark', 'name': 'settled'}, {'verb': 'watch', 'at': [0, 0, 0], 'ticks': 5}]
        self.assertEqual(beats.leading_payoff(steps), {1, 4})


if __name__ == '__main__':
    unittest.main()


class CrosshairAimTest(unittest.TestCase):
    """A runner crosses in front of the actor; the crosshair is on it only when the view points within its width."""

    class Runner(SimBridge):
        def __init__(self) -> None:
            super().__init__(yaw=180.0, turns=True)
            self.runner: list[float] = [-4.0, 64.0, -1.5]

        def wait(self, ticks: int) -> None:
            for _ in range(ticks):
                self.runner[0] += 0.28
                super().wait(1)

        def state(self) -> dict:
            state: dict = super().state()
            eye: tuple[float, float, float] = (self.x, 64.0 + 1.62, self.z)
            body: tuple[float, float, float] = (self.runner[0], self.runner[1] + beats.ENTITY_CENTRE, self.runner[2])
            yaw, pitch = beats.look_angles(eye, body)
            off: float = beats.turn_angle((self.yaw, self.pitch), (yaw, pitch))
            close: bool = math.dist(eye, body) <= 3.0 and off <= beats.angular_size(beats.ENTITY_WIDTH, math.dist(eye, body)) / 2.0
            state['position']['target'] = {'type': 'ENTITY' if close else 'MISS'}
            state['tracked'] = {'x': self.runner[0], 'y': self.runner[1], 'z': self.runner[2], 'alive': True}
            return state

    def test_wait_for_crosshair_re_aims_ahead_of_a_tracked_runner(self) -> None:
        bridge: CrosshairAimTest.Runner = CrosshairAimTest.Runner()
        ctx: beats.BeatContext = sim_ctx(bridge)
        beats.run_steps([{'verb': 'waitFor', 'crosshair': 'entity', 'timeout': 30}], ctx)
        self.assertIn('look', [operation for operation, _ in bridge.calls])

    def test_wait_for_crosshair_without_a_track_sends_no_look(self) -> None:
        bridge: mock.MagicMock = mock.MagicMock()
        reads: list[dict] = [{'target': {'type': 'MISS'}}] * 3 + [{'target': {'type': 'ENTITY'}}]
        bridge.state.side_effect = lambda: {'ticks': 0, 'position': reads.pop(0) if len(reads) > 1 else reads[0]}
        ctx: beats.BeatContext = beats.BeatContext(bridge=bridge, rcon=mock.MagicMock(), actor='Magic_Psycho', origin=(0.0, 64.0, 0.0),
                                                   wait_ticks=mock.MagicMock(), events_since=lambda tick: [])
        beats.run_steps([{'verb': 'waitFor', 'crosshair': 'entity'}], ctx)
        bridge.command.assert_not_called()
