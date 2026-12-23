import dataclasses
import json
import math
import random
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock
from unittest.mock import Mock

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import beats
import choreography
import manifest
import hidden_capture
import record_phase


class StrikeSpacingTest(unittest.TestCase):
    def test_secondary_victim_stays_in_frame_and_first_victim_sets_reach(self) -> None:
        original = dict(spacing=7.7, subject={'u': .45, 'v': .5}, fit=[1, 2])
        projections = dict(trigger=original, result=original)
        hidden_capture.record_spar_spacing(projections, ('tag:lanceA', 114, 2.61))
        self.assertEqual(projections['trigger'], dict(original, spacing=2.61, subjectSpacing=7.7,
                                                      sparTarget='tag:lanceA', sparTick=114))
        self.assertIs(projections['result'], original)
        self.assertEqual(original['spacing'], 7.7)

    def test_preserves_missing_frames_and_unrelated_clicks(self) -> None:
        views = dict(result={})
        hidden_capture.record_spar_spacing(views, ('tag:first', 31, 4.5))
        self.assertNotIn('trigger', views)
        views['trigger'] = dict(spacing=6.7)
        hidden_capture.record_spar_spacing(views, None)
        self.assertEqual(views['trigger'], dict(spacing=6.7))
        hidden_capture.record_spar_spacing(views, ('tag:first', 31, 4.5))
        self.assertEqual(views['trigger']['spacing'], 4.5)


class SetupNotificationTest(unittest.TestCase):
    def test_waits_for_shown_and_queued_awards_to_finish(self) -> None:
        bridge = Mock()
        wait = Mock()
        bridge.command.side_effect = [
            {'ui': {'hud': {'model': model}}} for model in
            [{'toastsQueued': 1}, {'toasts': [{'kind': 'LEVEL_UP', 'leaving': True}]}, {}]]
        hidden_capture.wait_for_clear_hud(bridge, wait)
        self.assertEqual([mock.call(4), mock.call(4)], wait.fresh.call_args_list)

    def test_clear_hud_does_not_delay_an_input(self) -> None:
        wait = Mock()
        hidden_capture.wait_for_clear_hud(Mock(command=Mock(return_value={'ui': {}})), wait)
        wait.fresh.assert_not_called()

    def test_stuck_notification_stops_the_attempt(self) -> None:
        bridge = Mock(command=Mock(return_value={'ui': {'hud': {'model': {'toastsQueued': 2}}}}))
        with self.assertRaisesRegex(beats.BeatTimeout, 'notifications'):
            hidden_capture.wait_for_clear_hud(bridge, Mock())


class HiddenClientTest(unittest.TestCase):
    def setUp(self):
        self.client = hidden_capture.HiddenClient(Path('.'))
        self.reply = dict(window=dict(visible=False, focused=False, cursorDisabled=False, cursorX=16, cursorY=30),
                          audio=dict(loudestCategory=0), player=dict(connected=True),
                          events=dict(effects=[dict(tick=1, type='sound', name='minecraft:test')]),
                          screen=dict(containerId=5, slots=[dict(x=16, y=30, index=3)]))
        self.client.send = Mock(return_value=self.reply)

    def test_spectator_uses_actor_dimension_and_fixed_eye_height(self):
        self.reply['player']['name'] = 'Diver'
        console = Mock()
        take = hidden_capture.HiddenTake(self.client, console, 'arena')
        pose = dict(x=502, y=60.62, z=499, yaw=90, pitch=8)
        take.place_observer('Viewer', pose)
        console.command.assert_called_with('execute at Diver run tp Viewer 502 59.0 499 90 8')
        with self.assertRaises(ValueError):
            take.place_observer('Diver', pose)

    def test_subject_killed_after_it_was_seen_keeps_its_last_position(self):
        self.reply['player']['name'] = 'Diver'
        console = Mock()
        take = hidden_capture.HiddenTake(self.client, console, 'arena')
        take.origin = (0.0, 0.0, 0.0)
        console.command = Mock(return_value='Zombie has the following entity data: [1.5d, 64.0d, -2.5d]')
        self.assertEqual((1.5, 64.0, -2.5), take.subject_position({'target': 'tag:z'}))
        console.command = Mock(return_value='')
        self.assertEqual((1.5, 64.0, -2.5), take.subject_position({'target': 'tag:z'}))
        with self.assertRaises(hidden_capture.beats.TargetGone):
            take.subject_position({'target': 'tag:other'})

    def test_running_subject_is_sampled_once_for_all_projected_points(self) -> None:
        self.reply['player']['name'] = 'Diver'
        take = hidden_capture.HiddenTake(self.client, Mock(), 'arena')
        take.bridge = Mock(state=Mock(return_value={'position': dict(x=0.5, y=64.0, z=0.5)}))
        take.subject_position = Mock(side_effect=[(3.0, 64.0, 0.5), (4.0, 64.0, 0.5)])
        take.bridge.send.return_value = {'screen': [1, 2, 3]}
        result: dict = take.project(take.bridge, {'target': 'opponent'})
        self.assertEqual(result['spacing'], 2.5)
        self.assertEqual([point[0] for point in take.bridge.send.call_args.kwargs['points']], [3.0, 3.0, 3.0])
        take.subject_position.assert_called_once()

    def test_two_cameras_project_the_same_running_target_with_separate_clock_samples(self):
        self.reply['player']['name'] = 'Diver'
        take = hidden_capture.HiddenTake(self.client, Mock(), 'arena')
        pose = dict(x=0.5, y=64.0, z=0.5, yaw=20.0, pitch=5.0)
        take.bridge = Mock(state=Mock(return_value=dict(position=pose, ticks=42)))
        take.subject_position = Mock(return_value=(3.0, 64.0, 0.5))
        viewer = Mock(state=Mock(return_value=dict(position=dict(pose, yaw=90.0))))
        def reply(tick, points):
            return dict(ticks=tick, screen=[[0.45, 0.6, 3, True]] * len(points))
        viewer.send.side_effect = lambda op, points: reply(214, points)
        take.bridge.send.side_effect = lambda op, points: reply(44, points)
        clock = hidden_capture.ClockMap(10, 170)
        view, player, mid, late = take.sample_views(viewer, {'target': 'tag:runner'}, 2,
                                                   clock=clock, pov={'target': 'tag:runner'})
        self.assertEqual((mid, late, clock.camera(mid)), (43, 44, 214))
        self.assertEqual(view['spacing'], player['spacing'])
        self.assertEqual(len(view['actor']), 2)
        self.assertEqual(len(view['fit']), len(player['fit']))
        self.assertNotIn('actor', player)
        self.assertEqual(viewer.send.call_args.kwargs['points'][:3], take.bridge.send.call_args.kwargs['points'][:3])
        self.assertNotEqual(viewer.send.call_args.kwargs['points'][3:7], take.bridge.send.call_args.kwargs['points'][3:7])
        take.subject_position.assert_called_once()
        take.bridge.state.assert_called_once()
        viewer.state.assert_called_once()
        viewer.send.assert_called_once()
        take.bridge.send.assert_called_once()

    def test_partial_projection_never_satisfies_a_camera_check(self):
        self.reply['player']['name'] = 'Diver'
        take = hidden_capture.HiddenTake(self.client, Mock(), 'arena')
        take.origin = (0.0, 0.0, 0.0)
        take.bridge = Mock(state=Mock(return_value={'position': dict(x=0.5, y=64.0, z=0.5)}))
        take.bridge.send.return_value = {'screen': [[0.5, 0.5, 1.5, True]]}
        with self.assertRaisesRegex(RuntimeError, 'Incomplete projection'):
            take.project(take.bridge, {'point': [0, 1, 3]})

    def test_a_subject_never_seen_alive_projects_no_subject(self):
        self.reply['player']['name'] = 'Diver'
        console = Mock(command=Mock(return_value=''))
        take = hidden_capture.HiddenTake(self.client, console, 'arena')
        take.origin = (0.0, 0.0, 0.0)
        take.bridge = Mock(state=Mock(return_value={'position': dict(x=0.5, y=64.0, z=0.5)}))
        self.assertNotIn('subject', take.project(take.bridge, {'target': 'tag:z'}))

    def test_ui_read_uses_the_rendered_client_tree(self):
        tree = {'hud': {'model': {'notices': [{'text': 'Chests §f2'}]}}}
        self.reply['uiTree'] = tree
        self.assertEqual(self.client.command('ui'), {'ui': tree})
        self.client.send.assert_called_once_with('state')

    def test_skinned_panel_targets_the_visible_slot_centre_and_preserves_hud(self):
        self.reply['uiTree'] = {'screen': None, 'hud': {'model': 'unchanged'}}
        screen = self.reply['screen']
        screen.update({'class': 'art.arcane.adapt.client.skin.SkinScreen', 'title': 'Frost Golem',
                       'skin': {'hidden': [3]}})
        screen['slots'].append(dict(index=8, x=339, y=99, name='Link Home Chest'))
        tree = self.client.command('ui')['ui']
        self.assertEqual('panel', tree['screen'])
        self.assertEqual('unchanged', tree['hud']['model'])
        self.assertEqual(['slot-8'], [w['id'] for w in tree['widgets']])
        self.assertEqual((339, 99), hidden_capture.beats.target_position({'widget': 'slot-8'}, self.client))
        screen['class'] = 'net.minecraft.client.gui.screens.inventory.ContainerScreen'
        self.assertIsNone(self.client.command('ui')['ui']['screen'])

    def test_single_press_keys_do_not_become_movement_actions(self) -> None:
        for action, key in (('inventory', 'e'), ('drop', 'q'), ('swapHands', 'f')):
            with self.subTest(action=action):
                self.client.send.reset_mock()
                self.client.command('keys', **{action: True, 'forward': True}, leaseTicks=3)
                self.assertEqual(self.client.send.call_args_list, [
                    mock.call('key', name=key), mock.call('keys', keys={'forward': True}, ticks=3)])

    def test_keys_share_one_lease(self):
        self.client.command('keys', leaseTicks=6, forward=True, sprint=True, shift=False)
        self.client.send.assert_called_once_with('keys', keys=dict(forward=True, sprint=True, sneak=False), ticks=6)

    def test_walk_stop_goes_beside_the_keys(self):
        near = {'point': [1.0, 64.0, -6.0], 'within': 0.5}
        self.client.command('keys', leaseTicks=40, forward=True, stopNear=near)
        self.client.send.assert_called_once_with('keys', keys=dict(forward=True), ticks=40, stopNear=near)

    def test_exact_keys_pass_the_human_flag_beside_the_keys(self):
        self.client.command('keys', leaseTicks=4, back=True, human=False)
        self.client.send.assert_called_once_with('keys', keys=dict(back=True), ticks=4, human=False)

    def test_keybind_presses_the_default_key_of_the_binding(self):
        self.client.command('keybind', name='key.adapt.open_skills')
        self.client.send.assert_called_once_with('key', name='slash', mods=['shift'])
        with self.assertRaisesRegex(ValueError, 'no default key'):
            self.client.command('keybind', name='key.adapt.toggle_hud')

    def test_cursor_moves_forward_their_travel_ticks(self):
        self.client.command('cursor', x=10.0, y=20.0, containerId=5, ticks=7)
        self.client.send.assert_called_once_with('mouse-move', x=10.0, y=20.0, ticks=7)
        self.client.send.reset_mock()
        self.client.command('cursor', x=1.0, y=2.0)
        self.client.send.assert_called_once_with('mouse-move', x=1.0, y=2.0)

    def test_shift_click_uses_the_bridge_modifier_list(self):
        self.client.command('window', action='shift', containerId=5)
        self.client.send.assert_called_with('click', button='left', x=16, y=30, mods=['shift'])

    def test_stonecutter_targets_the_first_stone_recipe_after_loading_input(self):
        screen = self.reply['screen']
        screen.update({'class': 'net.minecraft.client.gui.screens.inventory.StonecutterScreen',
                       'left': 83, 'top': 39})
        self.assertEqual(self.client.state()['container']['controls'], [])
        screen['slots'].append(dict(index=0, x=90, y=65, item='minecraft:stone', count=16))
        self.assertEqual(self.client.state()['container']['controls'], [dict(index=0, screenX=143, screenY=62)])

    def test_clicking_an_enchanting_offer_uses_the_current_screen_origin(self):
        self.reply['screen'].update({'class': 'net.minecraft.client.gui.screens.inventory.EnchantmentScreen',
                                     'left': 72, 'top': 46})
        controls = self.client.state()['container']['controls']
        self.assertEqual(controls[2], dict(index=2, screenX=186, screenY=107))
        self.client.command('window', action='button', index=2, containerId=5)
        self.client.send.assert_called_with('click', button='left', x=16, y=30, mods=[])

    def test_anvil_typing_stays_in_the_anvil(self):
        with self.assertRaises(RuntimeError):
            self.client.command('anvil-name', text='Heirloom')
        self.reply['screen']['class'] = 'net.minecraft.client.gui.screens.inventory.AnvilScreen'
        self.client.command('anvil-name', text='Heirloom')
        self.client.send.assert_called_with('type', text='Heirloom')

    def test_window_changed_before_click(self):
        with self.assertRaisesRegex(RuntimeError, 'Container changed'):
            self.client.command('window', action='click', containerId=6)
        self.client.send.assert_called_once_with('state')

    def test_slot_centres_and_event_clock(self):
        state = self.client.state()
        self.assertEqual(state['container']['id'], 5)
        self.assertEqual(state['container']['slots'][0]['screenX'], 16)
        self.assertEqual(state['events'][0]['tick'], 1)

    def test_refuses_unsafe_state(self):
        for key in ('visible', 'focused', 'cursorDisabled'):
            self.reply['window'][key] = True
            with self.assertRaises(RuntimeError):
                self.client.state()
            self.reply['window'][key] = False
        self.reply['audio']['loudestCategory'] = 0.2
        with self.assertRaises(RuntimeError):
            self.client.state()


class OperatorPoseTest(unittest.TestCase):
    def test_wide_action_has_room_and_an_actor_visible_at_the_result(self):
        stand = (0.5, 64.0, 0.5)
        subject = (0.5, 65.0, 0.5)
        for radius in (4.5, 5.2, 6.0, 7.0):
            poses = hidden_capture.sight_candidates(stand, 180.0, subject, random.Random(9), radius, 70.0, 70.0)
            plan = hidden_capture.composed_shots(poses, stand, subject, 180.0, 70.0, radius, 1.8)
            pose = plan[0]
            eye = (pose['x'], pose['y'], pose['z'])
            self.assertLess(pose['distance'], 14.0)
            for point in hidden_capture.fit_points(stand, subject, radius, pose['yaw'], pose['pitch']):
                u, v = hidden_capture.screen_point(eye, pose['yaw'], pose['pitch'], point, 70.0)
                self.assertTrue(0.03 <= u <= 0.97 and 0.03 <= v <= 0.97)
            feet = hidden_capture.screen_point(eye, pose['yaw'], pose['pitch'], stand, 70.0)
            head = hidden_capture.screen_point(eye, pose['yaw'], pose['pitch'], (0.5, 65.8, 0.5), 70.0)
            self.assertGreater(abs(feet[1] - head[1]), 0.10)
            self.assertAlmostEqual(plan[1]['bearing'], -pose['bearing'])

    def test_a_single_block_is_kept_large_enough_when_the_subject_has_room(self):
        stand = (0.0, 64.0, 0.0)
        for side in (-1.0, 1.0):
            subject = (0.0, 64.7, side * 2.0)
            facing = 0.0 if side > 0 else 180.0
            poses = hidden_capture.sight_candidates(stand, facing, subject, random.Random(7), 3.0, 45.0, 70.0)
            plan = hidden_capture.composed_shots(poses, stand, subject, facing, 70.0, 3.0, 1.0)
            self.assertEqual(plan, hidden_capture.composed_shots(poses, stand, subject, facing, 70.0, 3.0, 1.0))
            pose = plan[0]
            eye = pose['x'], pose['y'], pose['z']
            low, high = [hidden_capture.screen_point(eye, pose['yaw'], pose['pitch'], (0.0, y, subject[2]), 70.0)
                         for y in (64.2, 65.2)]
            self.assertGreater(abs(low[1] - high[1]), 0.10)
            self.assertTrue(all(4.0 <= item['distance'] <= 30.0 for item in plan))

    def test_an_ordinary_camera_keeps_the_authored_position_and_backup_order(self):
        stand, target = (0.0, 64.0, 0.0), (1.0, 65.0, 1.0)
        poses = hidden_capture.sight_candidates(stand, 0.0, target, random.Random(1), 0.0, None, 70.0)
        self.assertEqual(poses, hidden_capture.composed_shots(poses, stand, target, 0.0, 70.0, 0.0, 1.8))

    def test_a_tree_between_actor_and_camera_gets_a_clear_three_quarter_angle(self):
        stand = (0.0, 64.0, 0.0)
        subject = (0.0, 66.0, -2.5)
        pose = hidden_capture.sight_candidates(stand, 180.0, subject, random.Random(7), 3.0, 0.0, 70.0)[0]
        self.assertLessEqual(pose['distance'], 6.0)
        self.assertGreater(abs(pose['bearing']), 90)
        for spot in hidden_capture.fit_points(stand, subject, 3.0, pose['yaw'], pose['pitch']):
            u, v = hidden_capture.screen_point((pose['x'], pose['y'], pose['z']), pose['yaw'], pose['pitch'], spot, 70.0)
            self.assertTrue(0.08 <= u <= 0.92 and 0.08 <= v <= 0.92)

    def test_the_camera_stands_front_three_quarter_at_eye_height_with_the_actor_a_third_of_the_frame_high(self):
        rng = random.Random(4)
        half = math.tan(math.radians(hidden_capture.DEFAULT_FOV) / 2)
        for _ in range(300):
            stand = (rng.uniform(-50, 50), rng.uniform(50, 90), rng.uniform(-50, 50))
            facing = rng.uniform(-180, 180)
            ahead = hidden_capture.forward(facing)
            reach = rng.uniform(0.5, 2.5)
            subject = (stand[0] + ahead[0] * reach, stand[1] + rng.uniform(0, 1.5), stand[2] + ahead[1] * reach)
            pose = hidden_capture.operator_pose(stand, facing, subject, random.Random(rng.getrandbits(63)))
            bearing = beats.wrap_degrees(beats.heading_to(stand, (pose['x'], 0, pose['z'])) - facing)
            self.assertTrue(30.0 - 1e-6 <= abs(bearing) <= 45.0 + 1e-6, bearing)
            self.assertTrue(1.5 - 1e-9 <= pose['y'] - stand[1] <= 1.85 + 1e-9)
            share = hidden_capture.ACTOR_HEIGHT / (2 * pose['distance'] * half)
            self.assertTrue(0.30 <= share <= 0.45, share)
            self.assertEqual((pose['yaw'], pose['pitch']), beats.look_angles((pose['x'], pose['y'], pose['z']), hidden_capture.midpoint(stand, subject)))

    def test_an_entry_angle_is_the_bearing_round_from_straight_ahead_of_the_actor(self):
        pose = hidden_capture.operator_pose((0.5, 64.0, 0.5), 0.0, (0.5, 64.0, 2.5), random.Random(3), angle=180.0)
        self.assertLess(pose['z'], 0.5)
        self.assertAlmostEqual(pose['x'], 0.5)
        side = hidden_capture.operator_pose((0.5, 64.0, 0.5), 0.0, (0.5, 64.0, 2.5), random.Random(3), angle=90.0)
        self.assertAlmostEqual(side['z'], 0.5)

    def test_a_fit_radius_backs_the_camera_off_until_it_frames(self):
        near = hidden_capture.operator_pose((0.0, 64.0, 0.0), 0.0, (0.0, 64.0, 2.0), random.Random(8))
        far = hidden_capture.operator_pose((0.0, 64.0, 0.0), 0.0, (0.0, 64.0, 2.0), random.Random(8), fit=1.5)
        self.assertGreater(far['distance'], near['distance'])
        self.assertLessEqual(far['distance'], hidden_capture.FIT_REACH)
        eye = (far['x'], far['y'], far['z'])
        for point in hidden_capture.fit_points((0.0, 64.0, 0.0), (0.0, 64.0, 2.0), 1.5, far['yaw'], far['pitch']):
            u, v = hidden_capture.screen_point(eye, far['yaw'], far['pitch'], point, hidden_capture.DEFAULT_FOV)
            self.assertTrue(hidden_capture.FRAME_MARGIN - 1e-9 <= u <= 1 - hidden_capture.FRAME_MARGIN + 1e-9, u)
            self.assertTrue(hidden_capture.FRAME_MARGIN - 1e-9 <= v <= 1 - hidden_capture.FRAME_MARGIN + 1e-9, v)

    def test_the_lens_stays_four_to_six_blocks_off_whatever_the_fit(self):
        for fit in (0.0, 6.0, 12.0):
            pose = hidden_capture.operator_pose((0.0, 64.0, 0.0), 0.0, (0.0, 64.0, 2.0), random.Random(8), fit=fit)
            self.assertTrue(hidden_capture.FIT_NEAR <= pose['distance'] <= hidden_capture.FIT_REACH, pose['distance'])

    def test_a_walk_in_crossing_the_lens_line_is_caught_and_its_last_block_is_not(self):
        eye, body = (5.0, 65.6, 0.0), (0.0, 65.0, 0.0)
        self.assertTrue(hidden_capture.path_crosses_sight(eye, body, ((2.5, 64.0, 6.0), (0.0, 65.0, -2.6))))
        self.assertFalse(hidden_capture.path_crosses_sight(eye, body, ((0.0, 64.0, -10.0), (0.0, 65.0, -2.6))))
        self.assertFalse(hidden_capture.path_crosses_sight(eye, body, ((-4.0, 64.0, 3.0), (-1.0, 65.0, 0.0))))
        self.assertTrue(hidden_capture.path_crosses_sight(eye, body, ((8.0, 64.0, 2.0), (0.0, 65.0, -2.6))))

    def test_a_far_subject_is_shot_over_the_shoulder_with_both_in_frame(self):
        stand, subject = (0.5, 64.0, 0.5), (0.5, 65.0, -12.5)
        pose = hidden_capture.operator_pose(stand, 180.0, subject, random.Random(6))
        self.assertTrue(140.0 - 1e-6 <= abs(pose['bearing']) <= 160.0 + 1e-6)
        eye = (pose['x'], pose['y'], pose['z'])
        for point in hidden_capture.fit_points(stand, subject, 0.0, pose['yaw'], pose['pitch']):
            u, v = hidden_capture.screen_point(eye, pose['yaw'], pose['pitch'], point, hidden_capture.DEFAULT_FOV)
            self.assertTrue(0.08 - 1e-9 <= u <= 0.92 + 1e-9 and 0.08 - 1e-9 <= v <= 0.92 + 1e-9, (u, v))

    def test_the_pinhole_matches_the_view_axes(self):
        eye = (0.0, 65.62, 0.0)
        self.assertEqual(hidden_capture.screen_point(eye, 0.0, 0.0, (0.0, 65.62, 5.0), 70.0), (0.5, 0.5))
        self.assertIsNone(hidden_capture.screen_point(eye, 0.0, 0.0, (0.0, 65.62, -5.0), 70.0))
        u, v = hidden_capture.screen_point(eye, 0.0, 0.0, (0.0, 65.62 + 5.0 * math.tan(math.radians(35)), 5.0), 70.0)
        self.assertAlmostEqual(v, 0.0)

    def test_the_same_seed_places_the_camera_in_the_same_spot(self):
        poses = [hidden_capture.operator_pose((1, 64, 1), 90.0, (0, 64, 0), random.Random('5:observer')) for _ in range(2)]
        self.assertEqual(poses[0], poses[1])

    def test_sightline_fallbacks_mirror_turn_round_then_back_off_and_rise(self):
        stand, subject = (0.0, 64.0, 0.0), (0.0, 64.0, 2.0)
        poses = hidden_capture.sight_candidates(stand, 0.0, subject, random.Random(2), 0.0, None, hidden_capture.DEFAULT_FOV)
        first = poses[0]['bearing']
        self.assertEqual([round(pose['bearing'], 6) for pose in poses[:4]],
                         [round(first, 6), round(-first, 6), round(first + math.copysign(15, first), 6), round(first - math.copysign(15, first), 6)])
        self.assertAlmostEqual(poses[4]['distance'], poses[0]['distance'] * hidden_capture.SIGHT_FURTHER)
        self.assertAlmostEqual(poses[4]['y'], poses[0]['y'] + hidden_capture.SIGHT_HIGHER)
        self.assertEqual(len(poses), 6)

    def test_foreground_probes_cover_the_frame_near_the_lens_and_stop_at_the_operators_feet(self):
        eye = (0.5, 65.62, 0.5)
        for pitch in (0.0, 20.0, 45.0):
            probes = hidden_capture.foreground_probes(eye, 30.0, pitch, hidden_capture.DEFAULT_FOV)
            self.assertGreaterEqual(len(probes), 12)
            for probe in probes:
                self.assertLessEqual(math.dist(eye, probe), hidden_capture.FOREGROUND_CLEAR + hidden_capture.FOREGROUND_ALLOWANCE + 1e-9)
                self.assertGreaterEqual(probe[1], eye[1] - manifest.PLAYER_EYE_HEIGHT - 1e-9)
                u, v = hidden_capture.screen_point(eye, 30.0, pitch, probe, hidden_capture.DEFAULT_FOV)
                self.assertTrue(0.0 <= u <= 1.0 and 0.0 <= v <= 1.0, (u, v))
            spread = [hidden_capture.screen_point(eye, 30.0, pitch, probe, hidden_capture.DEFAULT_FOV) for probe in probes]
            self.assertLess(min(u for u, _ in spread), 0.25)
            self.assertGreater(max(u for u, _ in spread), 0.75)
            self.assertGreater(max(v for _, v in spread), 0.75)

    def test_turned_fallbacks_never_put_the_lens_right_behind_the_actor(self):
        for seed in range(20):
            poses = hidden_capture.sight_candidates((0.5, 64.0, 0.5), 180.0, (0.5, 65.0, -12.5), random.Random(seed), 0.0, None,
                                                    hidden_capture.DEFAULT_FOV)
            self.assertTrue(all(abs(pose['bearing']) <= hidden_capture.REAR_ANGLE[1] + 1e-9 for pose in poses),
                            [pose['bearing'] for pose in poses])

    def test_the_trigger_stand_follows_the_approach_and_faces_the_subject(self):
        entry = choreography.Entry(id='x', set='arena', level=1, pre=[], beats=[{'verb': 'approach', 'to': [0, 0, 10], 'stop': 1.0},
                                   {'verb': 'mark', 'name': 'trigger'}, {'verb': 'approach', 'to': [0, 0, 30]}],
                                   expect_sound=None, expect_particle=None, max_ticks=40, camera=None)
        stand, facing = hidden_capture.trigger_stand(entry, (0.0, 64.0, 0.0), (0.0, 64.0, 0.0), 90.0, (5.0, 64.0, 9.0))
        self.assertAlmostEqual(stand[2], 9.0)
        self.assertAlmostEqual(facing, beats.heading_to(stand, (5.0, 64.0, 9.0)))

    def test_the_fov_is_read_back_from_a_projection(self):
        camera = Mock()
        camera.state.return_value = {'position': {'x': 0.0, 'y': 64.0, 'z': 0.0, 'yaw': 0.0, 'pitch': 0.0}}
        v = 0.5 - 0.5 / (10 * math.tan(math.radians(80) / 2))
        camera.send.return_value = {'screen': [[0.5, v, 10.0, True]]}
        self.assertAlmostEqual(hidden_capture.measured_fov(camera), 80.0, places=6)
        camera.send.return_value = {'screen': [[0.5, 0.5, 10.0, True]]}
        self.assertEqual(hidden_capture.measured_fov(camera), hidden_capture.DEFAULT_FOV)


class ClosingTest(unittest.TestCase):
    def test_capture_uses_a_longer_finish_only_when_the_action_is_quick(self):
        for seed in range(50):
            fast = hidden_capture.closing_tick({'trigger': 147, 'settled': 181}, 184, random.Random(seed), 100)
            self.assertTrue(202 <= fast <= 203)
            slow = hidden_capture.closing_tick({'trigger': 147, 'settled': 200}, 203, random.Random(seed), 100)
            self.assertTrue(213 <= slow <= 215)

    def test_closing_tick_lands_a_seeded_tail_after_settled(self):
        tails = set()
        for seed in range(40):
            end = hidden_capture.closing_tick({'settled': 100}, 90, random.Random(seed))
            self.assertTrue(100 + hidden_capture.TAIL_AFTER_SETTLED[0] <= end <= 100 + hidden_capture.TAIL_AFTER_SETTLED[1], end)
            tails.add(end)
        self.assertGreater(len(tails), 4)
        self.assertEqual(hidden_capture.closing_tick({'trigger': 5}, 104, random.Random(1)), 104 + record_phase.CLOSING_TICKS)
        self.assertEqual(hidden_capture.closing_tick({'settled': 10}, 104, random.Random(1)), 104)
        self.assertFalse(hasattr(hidden_capture, 'STOP_LAG_TICKS'))


class FollowKeysTest(unittest.TestCase):
    def test_keys_close_the_gap_along_the_observer_facing_and_ignore_the_deadband(self):
        self.assertEqual(hidden_capture.follow_keys((0.0, 0.0, 4.0), 0.0), {'forward': True})
        self.assertEqual(hidden_capture.follow_keys((4.0, -3.0, 0.0), 0.0), {'left': True, 'sneak': True})
        self.assertEqual(hidden_capture.follow_keys((0.0, 2.0, -4.0), 0.0), {'back': True, 'jump': True})
        self.assertEqual(hidden_capture.follow_keys((1.0, 1.0, -1.0), 0.0), {})

    def test_keys_let_a_glide_carry_the_camera_and_brake_before_it_overshoots(self):
        self.assertEqual(hidden_capture.follow_keys((0.0, 0.0, 4.0), 0.0, (0.0, 0.0, 0.35)), {})
        self.assertEqual(hidden_capture.follow_keys((0.0, 0.0, 2.0), 0.0, (0.0, 0.0, 0.5)), {'back': True})
        self.assertEqual(hidden_capture.follow_keys((0.0, 0.0, 6.0), 0.0, (0.0, 0.0, 0.1)), {'forward': True})


class SubjectAimTest(unittest.TestCase):
    def test_entity_subjects_are_judged_at_mid_body_and_points_where_they_are(self):
        take = object.__new__(hidden_capture.HiddenTake)
        take.subject_position = Mock(return_value=(1.0, 2.0, 3.0))
        self.assertEqual(take.subject_aim({'target': 'tag:echo_target'}), (1.0, 2.0 + beats.ENTITY_CENTRE, 3.0))
        self.assertEqual(take.subject_aim({'target': 'actor'}), (1.0, 2.0 + beats.ENTITY_CENTRE, 3.0))
        self.assertEqual(take.subject_aim({'point': [0, 0, 0]}), (1.0, 2.0, 3.0))


class FakeHidden(hidden_capture.HiddenClient):
    """A hidden client whose transport answers like the 26.4 bridge: one tick per state read."""

    def __init__(self, name: str, log: list, x: float = 0.5, z: float = 0.5, yaw: float = 0.0):
        super().__init__(Path('.'))
        self.name, self.log = name, log
        self.x, self.z, self.yaw, self.pitch = x, z, yaw, 0.0
        self.feet = 64.0
        self.tick = 1000
        self.recording_ticks = 0
        self.until: int | None = None

    def send(self, operation: str, **fields: object) -> dict:
        if operation == 'state':
            self.tick += 1
            return dict(window=dict(visible=False, focused=False, cursorDisabled=False, cursorX=0, cursorY=0), audio=dict(loudestCategory=0),
                        player=dict(connected=True, name=self.name, uuid='uuid-' + self.name, x=self.x, y=self.feet, z=self.z, yaw=self.yaw, pitch=self.pitch),
                        events=dict(effects=[]), screen=None, ticks=self.tick, aim=dict(yaw=self.yaw, pitch=self.pitch))
        self.log.append((self.name, operation, fields))
        if operation == 'take-stop':
            return dict(observations=[])
        if operation == 'look':
            self.yaw, self.pitch = float(fields['yaw']), float(fields['pitch'])
        if operation == 'track' and 'point' in fields:
            self.yaw, self.pitch = beats.look_angles((self.x, self.feet + 1.62, self.z), tuple(fields['point']))
        if operation == 'record-start':
            self.recording_ticks = self.tick
            self.until = None
        if operation == 'record-until':
            self.until = int(fields['tick'])
            return dict(ticks=self.until - self.recording_ticks)
        if operation == 'record-stop':
            ticks = (self.tick if self.until is None else min(self.tick, self.until)) - self.recording_ticks
            return dict(frames=3 * ticks, ticks=ticks, firstTick=self.recording_ticks + 1, dropped=1, repeats=[7], fps=60, width=1920,
                        height=1080, path='/tmp/take.mp4')
        if operation == 'project':
            return dict(screen=[[0.5, 0.5, 4.0, True] for _ in fields['points']])
        if operation == 'pose-trail' and fields['action'] == 'stop':
            return dict(trail=[[self.recording_ticks + 1, self.x, 64.0, self.z, self.yaw, self.pitch, True, False, False]],
                        frames=[[self.recording_ticks, 2 / 3, self.yaw, self.pitch, 0.0, 0.0], [self.recording_ticks + 1, 0.0, self.yaw, self.pitch, 0.0, 0.0]])
        return {}


class FakeConsole:
    def __init__(self, log: list):
        self.log = log
        self.fired = 0
        self.clients: dict[str, FakeHidden] = {}
        self.gametime = 0

    def command(self, text: str) -> str:
        self.log.append(('rcon', text, {}))
        words = text.split()
        if text.startswith('execute at ') and words[4:5] == ['tp'] and words[5] in self.clients:
            # The tp is relative to nothing here: the fake world has the actor's feet at y 64 and console coordinates are absolute.
            client = self.clients[words[5]]
            client.x, client.z, client.yaw, client.pitch = float(words[6]), float(words[8]), float(words[9]), float(words[10])
            client.feet = float(words[7])
        if text.startswith('adaptqa proof reset '):
            return 'ADAPT_QA PROOF ' + text.split()[-1] + ' 0 1 {"ok":true}'
        if text.startswith('adaptqa demo set '):
            return 'ADAPT_QA DEMO SET arena {"site":"meadow","viewpoint":"home","by":"skill","origin":{"world":"minecraft:overworld","x":0.0,"y":64.0,"z":0.0},"camera":{"x":3.0,"y":66.0,"z":3.0,"yaw":10.0,"pitch":5.0}}'
        if text.startswith('adapt set adaptation'):
            return 'Set Diver adapt:test/x to level 1'
        if text.startswith('adaptqa demo fired-count'):
            self.fired += 2
            return 'ADAPT_QA DEMO FIRED_COUNT adapt:test/x count=' + str(self.fired) + ' last=none'
        if ' UUID' in text:
            return '[I; 0, 0, 0, 7]'
        if text == 'time query gametime':
            self.gametime += 40
            return 'The time is ' + str(self.gametime)
        return 'ADAPT_QA DEMO OK'


class RenderedFramingTest(unittest.TestCase):
    def test_samples_belong_to_the_captured_interval_and_camera(self):
        rows = [[t, dict(subject=[0.4, 0.5, t, True])] for t in range(25, 38)]
        marks = dict(trigger=2, result=3, settled=5)
        actual = hidden_capture.measured_frames(rows, 28, 7, marks)
        self.assertEqual(actual['trigger']['subject'][2], 30)
        self.assertEqual(actual['result']['subject'][2], 31)
        self.assertEqual(actual['settled']['subject'][2], 33)
        self.assertEqual(actual['end']['subject'][2], 34)
        self.assertEqual([i for i, _ in actual['series']], [3, 4, 5, 6])

    def test_missing_and_duplicate_samples_cannot_turn_into_an_acceptance(self):
        rows = [[4, dict(subject=[0.4, 0.5, 4, True])], [6, {}]]
        actual = hidden_capture.measured_frames(rows, 4, 3, dict(result=0, settled=2))
        self.assertEqual(actual['series'][1], [1, {}])
        import realism
        self.assertEqual(realism.hold_figures(actual['series'], 0, 2)['hold_lost'], [1, 2])
        with self.assertRaises(RuntimeError):
            hidden_capture.measured_frames(rows * 2, 4, 3, {})
        with self.assertRaises(RuntimeError):
            hidden_capture.measured_frames(rows, 10, 2, {})


class HiddenTakeTest(unittest.TestCase):
    CHECKS = ({'probe': 'fired', 'adaptation': 'adapt:test/x', 'op': 'delta>=', 'value': 2, 'at': 'trigger', 'text': 'fires at the trigger'},
              {'probe': 'client', 'path': ['ticks'], 'op': 'changed', 'text': 'time passes'})

    def setUp(self):
        patcher = mock.patch.object(record_phase.time, 'sleep')
        patcher.start()
        self.addCleanup(patcher.stop)
        self.log = []
        self.actor = FakeHidden('Diver', self.log)
        self.console = FakeConsole(self.log)

    def viewer(self) -> 'FakeHidden':
        client = FakeHidden('Viewer', self.log)
        self.console.clients['Viewer'] = client
        return client

    def entry(self, **changes) -> choreography.Entry:
        base = choreography.Entry(id='adapt:test/x', set='arena', level=1, pre=[], beats=[{'verb': 'mark', 'name': 'trigger'}, {'verb': 'wait', 'ticks': 3}],
                                  expect_sound=None, expect_particle=None, max_ticks=40, camera=None, assertions=self.CHECKS,
                                  subject={'point': [0, 0, 4]})
        return dataclasses.replace(base, **changes)

    def record(self, take: hidden_capture.HiddenTake, entry: choreography.Entry, attempt: int = 2) -> tuple[dict, Path]:
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        folder = Path(tmp.name) / 'take'
        return take.record(entry, 'test', folder, attempt), folder

    def ops(self, name: str) -> list[str]:
        return [entry[1] for entry in self.log if entry[0] == name]

    def test_chat_visibility_covers_the_prelude_and_restores_even_without_a_client_assertion(self):
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena')
        entry = self.entry(prelude=[{'verb': 'chatVisibility', 'value': 'hidden'}])
        self.record(take, entry)
        ops = self.ops('Diver')
        self.assertEqual(ops.count('take-start'), 1)
        self.assertEqual(ops.count('take-stop'), 1)
        self.assertLess(ops.index('take-start'), ops.index('chat-visibility'))
        self.assertLess(ops.index('chat-visibility'), ops.index('record-start'))
        self.assertLess(ops.index('record-until'), ops.index('take-stop'))

    def test_failed_prelude_restores_the_hidden_client_chat_setting(self):
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena')
        entry = self.entry(prelude=[{'verb': 'chatVisibility', 'value': 'full'}, {'verb': 'invalid'}])
        with self.assertRaisesRegex(ValueError, 'Unknown beat'):
            self.record(take, entry)
        ops = self.ops('Diver')
        self.assertEqual(ops.count('take-stop'), 1)
        self.assertNotIn('record-start', ops)

    def test_actor_take_seeds_snaps_the_nudge_trails_and_captures_at_sixty_fps(self):
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena', ffmpeg='/opt/ffmpeg')
        report, folder = self.record(take, self.entry())
        sent = [(op, fields) for name, op, fields in self.log if name == 'Diver']
        self.assertEqual(sent[0][0], 'human-seed')
        self.assertEqual(sent[0][1]['seed'], beats.human_seed('adapt:test/x', 2))
        # A seeded low mouse sensitivity: one count is 0.05 to 0.12 deg, so a slow drift is not a 0.15 deg tick staircase.
        self.assertTrue(hidden_capture.SENSITIVITY[0] <= sent[0][1]['sensitivity'] <= hidden_capture.SENSITIVITY[1])
        self.assertEqual(sent[1], ('look', {'yaw': record_phase.NUDGE_YAW, 'pitch': record_phase.NUDGE_PITCH, 'style': 'instant'}))
        operations = self.ops('Diver')
        self.assertLess(operations.index('pose-trail'), operations.index('record-start'))
        self.assertLess(operations.index('record-stop'), len(operations) - 1 - operations[::-1].index('pose-trail'))
        started = next(fields for name, op, fields in self.log if op == 'record-start')
        self.assertEqual(started, dict(path=str(folder.resolve() / 'take.mp4'), ffmpeg='/opt/ffmpeg', fps=60, width=1920, height=1080,
                                       ticks=report['limit']))
        self.assertEqual((report['fps'], report['frames'], report['dropped'], report['repeats']), (60, 3 * report['ticks'], 1, [7]))
        self.assertEqual([row[:2] for row in report['frameTrail']], [[0, 0.0]])
        self.assertEqual(report['seed'], beats.human_seed('adapt:test/x', 2))
        self.assertEqual(len(report['trail'][0]), 9)
        self.assertNotIn('actorTrail', report)
        self.assertEqual(json.loads((folder / 'receipt.json').read_text())['id'], 'adapt:test/x')

    def walking_zombie(self, start: float, step: float) -> list[float]:
        """Answers position reads of tag z with a mob `start` blocks north of the actor, `step` nearer at each read once
        it is let go. Returns the distances read."""
        console_command = self.console.command
        state: dict[str, object] = {'distance': start, 'going': False}
        read: list[float] = []

        def command(text: str) -> str:
            if text == 'adaptqa demo walkin-go':
                state['going'] = True
            if 'data get entity @e[tag=z,' in text and text.endswith(' Pos'):
                self.console.log.append(('rcon', text, {}))
                if state['going']:
                    state['distance'] = max(0.0, float(state['distance']) - step)
                read.append(float(state['distance']))
                return f'Zombie has the following entity data: [{self.actor.x}d, 64.0d, {self.actor.z - float(state["distance"])}d]'
            return console_command(text)
        self.console.command = command
        return read

    def test_walk_in_after_crafting_is_released_once_before_capture(self):
        self.walking_zombie(2.0, 0.5)
        spawn = 'adaptqa demo walkin z 0 0 -3 minecraft:zombie'
        entry = self.entry(prelude=[{'verb': 'command', 'text': spawn}], subject={'target': 'tag:z'})
        self.assertTrue(hidden_capture.walk_in_subject(entry))
        self.assertEqual(record_phase.walk_in_reach(entry), {'z': 3.0})
        self.record(hidden_capture.HiddenTake(self.actor, self.console, 'arena'), entry)
        order = [op for _, op, _ in self.log if op in ('record-start', 'adaptqa demo walkin-go', spawn)]
        self.assertEqual(order, [spawn, 'adaptqa demo walkin-go', 'record-start'])

    def test_walk_in_reach_uses_both_setup_phases_and_excludes_on_camera_commands(self):
        entry = self.entry(pre=['adaptqa demo walkin early 0 0 -3 minecraft:zombie'],
                           prelude=[{'verb': 'command', 'text': 'adaptqa demo walkin late 0 0 -8 minecraft:husk'}],
                           beats=[{'verb': 'waitFor', 'near': {'target': 'tag:late', 'within': 4}, 'timeout': 50},
                                  {'verb': 'command', 'text': 'adaptqa demo walkin filmed 0 0 -10 minecraft:husk'}])
        self.assertEqual(record_phase.walk_in_reach(entry), {'early': 3.0, 'late': 4.0})

    def test_walk_ins_are_let_go_before_the_capture_opens(self):
        self.walking_zombie(2.0, 0.5)
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena')
        self.record(take, self.entry(pre=['adaptqa demo walkin z 0 0 -3 minecraft:zombie']))
        order = [op if name != 'rcon' else op.split(' ', 1)[0] + ' ' + op.split()[2] for name, op, _ in self.log
                 if op in ('record-start', 'adaptqa demo walkin-go', 'adaptqa demo walkin z 0 0 -3 minecraft:zombie')]
        self.assertEqual(order, ['adaptqa walkin', 'adaptqa walkin-go', 'record-start'])

    def test_a_far_walk_in_walks_off_camera_until_it_is_a_few_blocks_short_of_where_the_beats_wait_for_it(self):
        read: list[float] = self.walking_zombie(20.0, 0.25)
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena')
        beats_list: list[dict] = [{'verb': 'waitFor', 'near': {'target': 'tag:z', 'within': 4}, 'timeout': 60},
                                  {'verb': 'mark', 'name': 'trigger'}, {'verb': 'wait', 'ticks': 3}]
        self.record(take, self.entry(pre=['adaptqa demo walkin z 0 0 -3 minecraft:zombie'], beats=beats_list))
        opened: int = next(index for index, entry in enumerate(self.log) if entry[1] == 'record-start')
        before: list[float] = read[:sum(1 for entry in self.log[:opened] if entry[1].endswith(' Pos'))]
        self.assertLessEqual(before[-1], 4 + record_phase.WALK_IN_SHOWN_BLOCKS)
        self.assertGreater(before[-1], 4 + record_phase.WALK_IN_SHOWN_BLOCKS - 0.5)

    def test_a_walk_in_that_stops_walking_does_not_hold_the_take(self):
        read: list[float] = self.walking_zombie(20.0, 0.0)
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena')
        self.record(take, self.entry(pre=['adaptqa demo walkin z 0 0 -3 minecraft:zombie']))
        self.assertLessEqual(len(read), record_phase.WALK_IN_STALL_TICKS + 2)

    def test_marks_count_from_capture_tick_zero_and_the_gate_gets_both_projections(self):
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena')
        report, _ = self.record(take, self.entry())
        first = self.actor.recording_ticks + 1
        self.assertGreaterEqual(report['marks']['trigger'], 0)
        self.assertTrue(all(row[0] >= first for row in report['trail']))
        self.assertEqual(set(report['projections']), {'trigger', 'end', 'series'})
        self.assertEqual(report['projections']['series'], [])
        self.assertEqual(report['projections']['trigger'], {'subject': [0.5, 0.5, 4.0, True], 'span': [[0.5, 0.5, 4.0, True]] * 2})
        projected = [fields['points'] for name, op, fields in self.log if op == 'project']
        self.assertEqual(projected[0], [[0.0, 64.0, 4.0], [0.0, 63.5, 4.0], [0.0, 64.5, 4.0]])

    def test_the_first_input_comes_after_a_seeded_lead_in_inside_fifteen_ticks(self):
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena')
        report, _ = self.record(take, self.entry())
        self.assertTrue(3 <= report['leadIn'] <= 13)
        self.assertGreaterEqual(report['marks']['trigger'], report['leadIn'])
        self.assertLess(report['marks']['trigger'], 15)
        leads = {self.record(hidden_capture.HiddenTake(self.actor, self.console, 'arena'), self.entry(), attempt)[0]['leadIn'] for attempt in range(1, 9)}
        self.assertGreater(len(leads), 2)

    def test_a_settled_mark_closes_the_clip_a_seeded_beat_later_and_the_result_is_sampled_in_frame(self):
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena')
        beats_with_marks = [{'verb': 'mark', 'name': 'trigger'}, {'verb': 'wait', 'ticks': 3}, {'verb': 'mark', 'name': 'result'},
                            {'verb': 'wait', 'ticks': 20}, {'verb': 'mark', 'name': 'settled'}]
        report, _ = self.record(take, self.entry(beats=beats_with_marks))
        # The capture itself ends on the planned tick, however long the stop round trip takes.
        tail = report['ticks'] - report['marks']['settled']
        self.assertTrue(hidden_capture.TAIL_AFTER_SETTLED[0] <= tail <= hidden_capture.TAIL_AFTER_SETTLED[1] + 1, tail)
        interests = [fields for name, op, fields in self.log if op == 'interest']
        self.assertIn('point', interests[0]['focus'])
        self.assertEqual(interests[1], {key: value for key, value in interests[0].items() if key != 'focus'})
        self.assertIn('record-until', self.ops('Diver'))
        self.assertTrue({'trigger', 'result', 'settled', 'end'} <= set(report['projections']))
        series = report['projections']['series']
        self.assertGreaterEqual(len(series), 2)
        # Each read costs a tick here, so the spacing runs from the end of a sample: more than SERIES_TICKS start to start.
        self.assertTrue(all(later[0] - earlier[0] > hidden_capture.SERIES_TICKS for earlier, later in zip(series, series[1:])))
        self.assertGreaterEqual(series[0][0], report['marks']['result'])

    def test_entity_focus_released_only_after_the_reaction(self):
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena')
        steps = [dict(verb='mark', name='trigger'), dict(verb='wait', ticks=3),
                 dict(verb='mark', name='result'), dict(verb='wait', ticks=20),
                 dict(verb='mark', name='settled')]
        with mock.patch.object(beats, 'entity_position', return_value=(0.5, 64., 3.5)):
            self.record(take, self.entry(subject={'target':'tag:mob'}, beats=steps))
        sent = [fields for name, op, fields in self.log if op == 'interest']
        self.assertEqual(len(sent), 2)
        self.assertIn('entity', sent[0]['focus'])
        self.assertEqual(sent[1], {k:v for k,v in sent[0].items() if k != 'focus'})
        actions = [op for name, op, fields in self.log if op == 'interest' or
                   (op == 'drift' and fields.get('calm') == beats.PAYOFF_WINDOW_TICKS)]
        self.assertEqual(actions, ['interest', 'drift', 'interest'])

    def test_trails_end_with_the_capture(self):
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena')
        beats_with_marks = [{'verb': 'mark', 'name': 'trigger'}, {'verb': 'wait', 'ticks': 3}, {'verb': 'mark', 'name': 'result'},
                            {'verb': 'wait', 'ticks': 20}, {'verb': 'mark', 'name': 'settled'}]
        original = self.actor.send

        def trailing(operation, **fields):
            reply = original(operation, **fields)
            if operation == 'pose-trail' and fields['action'] == 'stop':
                start = self.actor.recording_ticks + 1
                reply = dict(trail=[[tick, 0.5, 64.0, 0.5, 0.0, 0.0, True, False, False] for tick in range(start, self.actor.tick + 1)],
                             frames=[[tick, 0.0, 0.0, 0.0, 0.0, 0.0] for tick in range(self.actor.recording_ticks, self.actor.tick + 1)])
            return reply

        self.actor.send = trailing
        report, _ = self.record(take, self.entry(beats=beats_with_marks))
        first = self.actor.recording_ticks + 1
        self.assertEqual(report['trail'][-1][0], first + report['ticks'] - 1)
        self.assertEqual(report['frameTrail'][-1][0], report['ticks'] - 1)

    def test_an_opening_pause_prevents_a_focus_turn_across_the_first_frame(self):
        entry = self.entry(beats=[{'verb': 'idle', 'ticks': 3}, *self.entry().beats])
        self.record(hidden_capture.HiddenTake(self.actor, self.console, 'arena'), entry)
        sent = [(op, fields) for name, op, fields in self.log if name == 'Diver' and op in ('interest', 'record-start')]
        self.assertEqual([op for op, _ in sent], ['interest', 'record-start', 'interest'])
        self.assertEqual(sent[0][1], {})
        self.assertEqual(sent[2][1]['focus'], {'point': [0.0, 64.0, 4.0]})

    def test_an_opening_pause_uses_the_same_focus_sequence_in_the_control(self):
        entry = self.entry(beats=[{'verb': 'idle', 'ticks': 3}, *self.entry().beats])
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena')
        with tempfile.TemporaryDirectory() as folder:
            take.record(entry, 'test', Path(folder) / 'control', attempt=0, control=True)
        sent = [fields for name, op, fields in self.log if name == 'Diver' and op == 'interest']
        self.assertEqual(sent[0], {})
        self.assertEqual(sent[1]['focus'], {'point': [0.0, 64.0, 4.0]})
        self.assertNotIn('record-start', self.ops('Diver'))

    def test_the_actor_gets_its_points_of_interest_before_the_capture(self):
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena')
        self.record(take, self.entry(interest=('subject', 'hand', {'target': 'tag:mob'})))
        sent = [fields for name, op, fields in self.log if name == 'Diver' and op == 'interest']
        # The subject is also the focus the resting view keeps re-aiming onto when it drifts off.
        self.assertEqual(sent, [{'points': [[0.0, 64.0, 4.0]], 'entities': ['00000000-0000-0000-0000-000000000007'], 'view': [list(hidden_capture.INTEREST_VIEW['hand'])],
                                 'focus': {'point': [0.0, 64.0, 4.0]}}])
        operations = self.ops('Diver')
        self.assertLess(operations.index('interest'), operations.index('record-start'))

    def test_after_readings_come_once_the_capture_has_stopped(self):
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena')
        probe = {'probe': 'command', 'command': 'list', 'op': 'match', 'pattern': 'OK', 'text': 'the console answers'}
        self.record(take, self.entry(assertions=self.CHECKS + (probe,)))
        stopped = next(index for index, entry in enumerate(self.log) if entry[1] == 'record-stop')
        reads = [index for index, entry in enumerate(self.log) if entry[0] == 'rcon' and entry[1] == 'list']
        self.assertEqual(len(reads), 2)
        self.assertGreater(reads[1], stopped)

    def test_the_clip_closes_a_short_settle_after_the_last_beat(self):
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena')
        report, _ = self.record(take, self.entry())
        self.assertEqual(record_phase.CLOSING_TICKS, 8)
        self.assertLessEqual(report['ticks'] - report['marks']['trigger'], 3 + record_phase.CLOSING_TICKS + 6)
        self.assertNotIn('settled', report['marks'])

    def test_take_id_keys_the_seed(self):
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena')
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        report = take.record(self.entry(), 'test', Path(tmp.name) / 'take', 1, take_id='ability:test:x:actor')
        self.assertEqual(report['seed'], beats.human_seed('ability:test:x:actor', 1))

    def test_observer_marks_move_onto_the_camera_clock_and_the_actor_box_is_projected(self):
        viewer = self.viewer()
        viewer.tick = 5000
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena', observer=viewer)
        report, _ = self.record(take, self.entry())
        # The fake clocks only advance on their own reads; without the offset the mark would sit near -4000.
        self.assertLess(abs(report['marks']['trigger']), 100)
        self.assertEqual(len(report['projections']['end']['actor']), 2)
        self.assertNotIn('project', self.ops('Diver'))

    def test_client_measurements_use_separate_camera_subjects_without_stalling_action(self):
        viewer = self.viewer()
        viewer.tick = 5000
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena', observer=viewer)
        pov = self.entry(subject={'point': [2, 1, 0]})
        def with_trail(client, u):
            original = client.send
            def send(op, **values):
                reply = original(op, **values)
                if op == 'pose-trail':
                    if values['action'] == 'start':
                        reply['framing'] = 'framing' in values
                    else:
                        reply['projections'] = [[t, dict(subject=[u, 0.4, 3.0, True])]
                                                for t in range(client.recording_ticks, client.tick + 1)]
                return reply
            return send

        self.actor.send = with_trail(self.actor, 0.45)
        viewer.send = with_trail(viewer, 0.55)
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            report = take.record(self.entry(), 'test', root / 'watch', simultaneous=(pov, root / 'actor'), take_id='same')
        self.assertEqual(report['projectionSource'], 'rendered')
        self.assertEqual(report['actorReport']['projections']['end']['subject'][0], 0.45)
        self.assertEqual(report['projections']['end']['subject'][0], 0.55)
        self.assertNotIn('project', self.ops('Diver'))
        specs = {player: fields['framing'] for player, op, fields in self.log if op == 'pose-trail' and 'framing' in fields}
        self.assertEqual(specs['Diver'], {'point': [2.0, 65.0, 0.0]})
        self.assertEqual(specs['Viewer']['point'], [0.0, 64.0, 4.0])
        self.assertEqual(specs['Viewer']['actor'], 'uuid-Diver')

    def test_projection_for_late_subject_uses_the_live_measurement_path(self):
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena')
        take.subject_anchor = Mock(side_effect=beats.TargetGone('tag:wolf is not in the world'))
        self.assertIsNone(take.framing_spec(self.actor, {'target': 'tag:wolf'}, 'diver', 2.0))
        self.assertEqual(take.framing_spec(self.viewer(), {'target': 'actor'}, 'diver', 2.0),
                         dict(actor='diver', subject='diver', radius=2.0))

    def test_combined_capture_uses_two_clocks_and_one_performance(self):
        viewer = self.viewer()
        viewer.tick = 5000
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena', observer=viewer)
        pov = self.entry(subject={'point': [2, 1, 0]})
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            report = take.record(self.entry(), 'test', root / 'watch', simultaneous=(pov, root / 'actor'), take_id='same')
            actor = report['actorReport']
            for client, folder, angle in [('Diver', 'actor', actor), ('Viewer', 'watch', report)]:
                self.assertTrue((root / folder / 'receipt.json').exists())
                self.assertEqual(self.ops(client).count('record-start'), 1)
                self.assertEqual(self.ops(client).count('record-stop'), 1)
                self.assertLess(abs(angle['marks']['trigger']), 100)
                self.assertEqual(angle['frameTrail'][0][0], 0)
                self.assertEqual(angle['takeId'], 'same')
            self.assertEqual(len({fields['path'] for _, op, fields in self.log if op == 'record-start'}), 2)
            self.assertEqual(actor['perspective'], 'actor')
            self.assertEqual(report['perspective'], 'spectator')
            self.assertEqual(actor['seed'], report['seed'])
            self.assertNotIn('actor', actor['projections']['trigger'])
            self.assertIn('actor', report['projections']['trigger'])
            self.assertNotIn('actorTrail', actor)
            self.assertEqual(actor['assertions'], report['assertions'])

    def test_failed_second_encoder_closes_the_first(self):
        viewer = self.viewer()
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena', observer=viewer)
        send = self.actor.send

        def fail_start(op, **values):
            if op == 'record-start':
                raise RuntimeError('encoder failed')
            return send(op, **values)

        with tempfile.TemporaryDirectory() as tmp, mock.patch.object(self.actor, 'send', side_effect=fail_start):
            with self.assertRaisesRegex(RuntimeError, 'encoder failed'):
                take.record(self.entry(), 'test', Path(tmp) / 'watch', simultaneous=(self.entry(), Path(tmp) / 'actor'))
        self.assertIn('record-stop', self.ops('Viewer'))
        self.assertEqual(self.ops('Diver')[-1], 'pose-trail')

    def test_clock_offset_takes_the_actor_tick_around_the_camera_read(self):
        actor = mock.Mock()
        actor.state.side_effect = [{'ticks': 100}, {'ticks': 102}]
        camera = mock.Mock()
        camera.state.return_value = {'ticks': 5001}
        self.assertEqual(hidden_capture.clock_offset(actor, camera), 4900)

    def test_clock_map_follows_a_camera_clock_that_drifts_during_the_take(self):
        clock = hidden_capture.ClockMap(100, 4900)
        clock.sample(200, 4880)
        clock.sample(300, 4850)
        self.assertEqual([clock.camera(tick) for tick in (50, 100, 150, 250, 300, 400)], [4950, 5000, 5040, 5115, 5150, 5250])

    def test_the_capture_end_uses_the_camera_clock_measured_late(self):
        viewer = self.viewer()
        original = viewer.send
        behind: list[int] = [0]

        def lagging(operation, **fields):
            # Once the capture runs, the camera's clock reads 50 ticks behind where the start offset puts it.
            reply = original(operation, **fields)
            if operation == 'record-start':
                behind[0] = 50
            if operation == 'state':
                reply = dict(reply, ticks=reply['ticks'] - behind[0])
            return reply

        viewer.send = lagging
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena', observer=viewer)
        self.record(take, self.entry(beats=[{'verb': 'mark', 'name': 'trigger'}, {'verb': 'wait', 'ticks': 30}]))
        until = [fields['tick'] for name, op, fields in self.log if name == 'Viewer' and op == 'record-until'][-1]
        self.assertLessEqual(until, viewer.tick - 50 + max(hidden_capture.TAIL_AFTER_SETTLED) + 5)

    def test_capture_pace_is_camera_ticks_per_server_tick(self):
        self.assertEqual(hidden_capture.capture_pace((5000, 100), (5120, 160)), 0.5)
        self.assertIsNone(hidden_capture.capture_pace((5000, 100), (5000, 160)))

    def test_the_report_carries_the_capture_pace(self):
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena')
        report, _ = self.record(take, self.entry())
        self.assertGreater(report['pace'], 0.0)
        self.assertEqual(sum(1 for name, text, *_ in self.log if name == 'rcon' and text == 'time query gametime'), 2)

    def test_report_carries_the_raw_readings_outside_the_receipt_file(self):
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena')
        report, folder = self.record(take, self.entry())
        before, after = report['readings']
        self.assertEqual((len(before), len(after)), (2, 2))
        self.assertEqual(before[0], 2)
        self.assertNotIn('readings', json.loads((folder / 'receipt.json').read_text()))

    def test_prepare_resets_the_probes_and_a_mark_assertion_is_read_at_its_mark(self):
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena')
        report, _ = self.record(take, self.entry())
        sent = [text for name, text in ((entry[0], entry[1]) for entry in self.log) if name == 'rcon']
        self.assertIn('adaptqa demo reset-probes Diver', sent)
        self.assertEqual(sum(1 for text in sent if text.startswith('adaptqa demo fired-count')), 2)
        self.assertTrue(report['passed'], report['assertions'])
        self.assertEqual(report['assertions'][0]['at'], 'trigger')
        self.assertEqual(report['assertions'][0]['line'], 'PASS fires at the trigger: delta 2 (2 -> 4)')

    def test_the_frame_cap_covers_an_approach_longer_than_max_ticks(self):
        entry = self.entry(beats=[{'verb': 'approach', 'to': [0.5, 0, 30.5]}], max_ticks=40)
        expected = beats.tick_budget(entry.beats, (0.0, 64.0, 0.0), (0.5, 64.0, 0.5)) + 2 * record_phase.SETTLE_TICKS
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena')
        with self.assertRaises(beats.BeatTimeout):
            self.record(take, entry)
        started = next(fields for name, op, fields in self.log if op == 'record-start')
        self.assertEqual(started['ticks'], expected)
        self.assertGreater(expected, entry.max_ticks + 2 * record_phase.SETTLE_TICKS + beats.approach_budget(30.0) - 1)
        self.assertIn('record-stop', self.ops('Diver'))

    def test_a_take_that_reaches_the_cap_is_truncated_and_fails(self):
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena')
        self.actor.send = self.wrap_stop(self.actor.send, 10 ** 6)
        report, _ = self.record(take, self.entry())
        self.assertEqual((report['truncated'], report['passed']), (True, False))

    def wrap_stop(self, send, ticks):
        def wrapped(operation, **fields):
            reply = send(operation, **fields)
            return dict(reply, ticks=ticks) if operation == 'record-stop' else reply
        return wrapped

    def test_operator_stands_front_three_quarter_of_the_actor_and_records(self):
        viewer = self.viewer()
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena', observer=viewer)
        report, _ = self.record(take, self.entry())
        seeds = [(name, fields['seed']) for name, op, fields in self.log if op == 'human-seed']
        sensitivities = {fields['sensitivity'] for name, op, fields in self.log if op == 'human-seed'}
        self.assertEqual(len(sensitivities), 2)
        self.assertEqual(seeds, [('Diver', beats.human_seed('adapt:test/x', 2)), ('Viewer', beats.human_seed('adapt:test/x', 2))])
        teleport = next(text for name, text, *_ in self.log if name == 'rcon' and text.startswith('execute at Diver run tp Viewer'))
        x, feet, z = (float(value) for value in teleport.split()[6:9])
        # The actor stands at 0.5 0.5 and faces the subject at 0 4: the camera is 30 to 45 degrees round from that line.
        bearing = beats.wrap_degrees(beats.heading_to((0.5, 64.0, 0.5), (x, 0, z)) - beats.heading_to((0.5, 64.0, 0.5), (0.0, 64.0, 4.0)))
        self.assertTrue(30.0 - 1e-6 <= abs(bearing) <= 45.0 + 1e-6, bearing)
        self.assertTrue(64.0 + 1.5 - 1.62 - 1e-6 <= feet <= 64.0 + 1.85 - 1.62 + 1e-6)
        self.assertEqual(report['framing']['tries'], 1)
        self.assertIn('record-start', self.ops('Viewer'))
        self.assertNotIn('record-start', self.ops('Diver'))
        self.assertEqual((report['perspective'], report['camera']), ('spectator', 'pan'))
        self.assertIn('actorTrail', report)

    def test_a_blind_then_a_buried_spot_fall_back_to_the_next_candidate(self):
        viewer = self.viewer()
        original = viewer.send
        command = self.console.command

        def teleports():
            return sum(1 for name, text, *_ in self.log if name == 'rcon' and text.startswith('execute at Diver run tp Viewer'))

        def send(operation, **fields):
            if operation == 'project' and len(fields['points']) > 1 and teleports() == 1:
                return dict(screen=[[0.5, 0.5, 4.0, False] for _ in fields['points']])
            return original(operation, **fields)

        viewer.send = send
        self.console.command = lambda text: 'Test failed' if ' if block ' in text and teleports() == 2 else command(text)
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena', observer=viewer)
        report, _ = self.record(take, self.entry())
        self.assertEqual((report['framing']['tries'], report['framing']['buried'], report['framing']['seen']), (3, False, 3))
        # Three candidates, then the opening aim from the chosen one.
        self.assertEqual(teleports(), 4)

    def test_the_operator_hands_the_framing_to_the_bridge_once_and_stops_it_at_the_end(self):
        viewer = self.viewer()
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena', observer=viewer)
        report, _ = self.record(take, self.entry(beats=[{'verb': 'mark', 'name': 'trigger'}, {'verb': 'wait', 'ticks': 40}]))
        films = [fields for name, op, fields in self.log if name == 'Viewer' and op == 'film']
        self.assertEqual(films[0]['actor'], 'uuid-Diver')
        self.assertGreater(films[0]['ticks'], 40)
        self.assertTrue(hidden_capture.OPERATOR_LAG[0] <= films[0]['lag'] <= hidden_capture.OPERATOR_LAG[1])
        self.assertEqual(films[-1], {'ticks': 0})
        # Only the trigger's payoff calm re-sends it, with the payoff speed cap.
        self.assertEqual(report['framing']['moves'], ['film', 'calm'])
        self.assertEqual(films[1]['maxSpeed'], beats.PAYOFF_MAX_SPEED)
        self.assertFalse([fields for name, op, fields in self.log if name == 'Viewer' and op in ('track', 'look') and 'point' in fields])

    @staticmethod
    def operator_take(subject_anchor: Mock | None = None) -> object:
        take = object.__new__(hidden_capture.HiddenTake)
        take.bridge = Mock()
        take.bridge.state.return_value = {'position': {'x': 0.0, 'y': 64.0, 'z': 10.0}, 'ticks': 0, 'player': {'uuid': 'actor-uuid'}}
        take.observer = Mock()
        take.observer.state.return_value = {'position': {'x': 0.0, 'y': 64.0, 'z': 0.0, 'yaw': 90.0, 'pitch': 0.0}}
        take.subject_anchor = subject_anchor or Mock(return_value={})
        return take

    def test_the_operator_holds_still_through_the_lead_in(self):
        take = self.operator_take()
        rig = hidden_capture.Operator(take, 'pan', None, (0.0, 0.0, 0.0), random.Random(1))
        rig.start(100, 200, 9)
        for tick in range(100, 109):
            rig.step(tick)
        take.observer.send.assert_not_called()
        rig.step(110)
        self.assertEqual(rig.moves, ['film'])
        self.assertEqual(take.observer.send.call_args.kwargs['ticks'], 190)

    def test_a_walk_in_subject_joins_the_framing_once_it_is_in_the_world(self):
        anchor = Mock(side_effect=[beats.TargetGone('tag:mob is not in the world'), {'subject': 'mob-uuid'}])
        take = self.operator_take(anchor)
        rig = hidden_capture.Operator(take, 'pan', {'target': 'tag:mob'}, (0.0, 0.0, 0.0), random.Random(1), melee=(0.0, 2.75))
        rig.start(0, 200)
        rig.step(0)
        first = take.observer.send.call_args.kwargs
        self.assertNotIn('subject', first)
        self.assertEqual((first['melee'], first['meleeBlocks']), ([0.0, 2.75], hidden_capture.MELEE_FRAME_BLOCKS))
        for tick in range(1, 1 + hidden_capture.SUBJECT_RETRY_TICKS):
            rig.step(tick)
        again = take.observer.send.call_args.kwargs
        self.assertEqual((again['subject'], again['actor'], again['ticks']), ('mob-uuid', 'actor-uuid', 200 - hidden_capture.SUBJECT_RETRY_TICKS))
        self.assertEqual(rig.moves, ['film', 'subject'])

    def test_operator_camera_hand_wanders_from_its_start(self):
        viewer = self.viewer()
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena', observer=viewer)
        self.record(take, self.entry())
        drifts = [fields for name, op, fields in self.log if name == 'Viewer' and op == 'drift']
        self.assertIn({'on': True, 'camera': True}, drifts)
        operations = self.ops('Viewer')
        self.assertLess(operations.index('drift'), operations.index('record-start'))

    def test_operator_frames_actor_when_subject_is_gone(self):
        take = object.__new__(hidden_capture.HiddenTake)
        take.bridge = Mock()
        take.bridge.state.return_value = {'position': {'x': 0.0, 'y': 64.0, 'z': 0.0}, 'ticks': 100}
        take.subject_aim = Mock(side_effect=beats.TargetGone('tag:mob is not in the world'))
        rig = hidden_capture.Operator(take, 'pan', {'target': 'tag:mob'}, (0.0, 0.0, 0.0), random.Random(1))
        self.assertEqual(rig.framed(100), (0.0, 64.0 + beats.ENTITY_CENTRE, 0.0))

    def test_operator_frames_the_melee_spot_until_the_mob_closes(self):
        take = object.__new__(hidden_capture.HiddenTake)
        take.bridge = Mock()
        take.bridge.state.return_value = {'position': {'x': 0.0, 'y': 64.0, 'z': 0.0}, 'ticks': 100}
        take.subject_aim = Mock(return_value=(0.0, 65.0, 14.0))
        rig = hidden_capture.Operator(take, 'pan', {'target': 'tag:mob'}, (0.0, 0.0, 0.0), random.Random(1), melee=(0.0, 2.75))
        self.assertEqual(rig.framed(100), (0.0, 64.0 + beats.ENTITY_CENTRE, 2.75))
        take.subject_aim.return_value = (0.0, 65.0, 2.5)
        self.assertEqual(rig.framed(101), (0.0, 64.5 + beats.ENTITY_CENTRE / 2.0, 1.25))

    def test_spar_placement_works_before_the_mob_walks_in(self):
        viewer = self.viewer()
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena', observer=viewer)
        entry = self.entry(subject={'target': 'tag:mob'}, beats=[{'verb': 'spar', 'target': 'tag:mob'}, {'verb': 'mark', 'name': 'trigger'}])
        with mock.patch.object(beats, 'entity_position', side_effect=beats.TargetGone('tag:mob is not in the world')):
            plan = take.place_operator(entry, 'Viewer', (0.5, 64.0, 0.5), 0.0, random.Random(3))
        self.assertLessEqual(abs(plan['pose']['bearing']), 45.0)

    def test_observer_opens_on_what_it_frames_now(self):
        viewer = self.viewer()
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena', observer=viewer)
        # The actor walks 8 blocks before the trigger: the plan films the stand, but the clip opens on the actor.
        entry = self.entry(beats=[{'verb': 'approach', 'to': [0, 0, 12], 'stop': 1.0}, {'verb': 'mark', 'name': 'trigger'}],
                           subject={'point': [0, 0, 13]})
        with mock.patch.object(beats, 'run_beats'):
            self.record(take, entry)
        last = [text for name, text, *_ in self.log if name == 'rcon' and text.startswith('execute at Diver run tp Viewer')][-1]
        words = last.split()
        eye = (float(words[6]), float(words[7]) + manifest.PLAYER_EYE_HEIGHT, float(words[8]))
        want = beats.look_angles(eye, hidden_capture.midpoint((0.5, 64.0, 0.5), (0.0, 64.0, 13.0)))
        self.assertLessEqual(beats.turn_angle((float(words[9]), float(words[10])), want), hidden_capture.OPERATOR_FRAMING_ERROR[1] + 1e-6)

    def test_capture_waits_for_the_observer_to_land(self):
        viewer = self.viewer()
        original = viewer.send
        lagging: list[int] = [0]

        def send(operation, **fields):
            reply = original(operation, **fields)
            if operation == 'state' and lagging[0] > 0:
                lagging[0] -= 1
                reply = dict(reply, player=dict(reply['player'], x=reply['player']['x'] + 3.0))
            return reply

        command = self.console.command

        def console(text):
            reply = command(text)
            if text.startswith('execute at Diver run tp Viewer'):
                lagging[0] = 6
            return reply

        viewer.send = send
        self.console.command = console
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena', observer=viewer)
        self.record(take, self.entry())
        self.assertEqual(lagging[0], 0)

    def control(self, take: hidden_capture.HiddenTake, entry: choreography.Entry) -> tuple[dict, Path]:
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        folder = Path(tmp.name) / 'control'
        return take.record(entry, 'test', folder, attempt=0, take_id='job', control=True), folder

    def test_a_control_take_plays_the_beats_and_reads_the_assertions_without_capturing(self):
        viewer = self.viewer()
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena', observer=viewer, ffmpeg='/opt/ffmpeg')
        report, folder = self.control(take, self.entry())
        operations = {op for name, op, _ in self.log if name in ('Diver', 'Viewer')}
        for capture in ('record-start', 'record-until', 'record-stop', 'pose-trail', 'project'):
            self.assertNotIn(capture, operations)
        self.assertFalse([text for name, text, *_ in self.log if name == 'rcon' and text.startswith('execute at Diver run tp Viewer')])
        before, after = report['readings']
        self.assertEqual((len(before), len(after)), (len(self.CHECKS), len(self.CHECKS)))
        self.assertGreaterEqual(report['marks']['trigger'], report['leadIn'])
        self.assertGreater(report['ticks'], report['marks']['trigger'])
        self.assertEqual(report['seed'], beats.human_seed('job', 0))
        self.assertTrue(report['control'])
        for clip in ('path', 'frames', 'pace', 'trail', 'frameTrail', 'projections', 'framing', 'fps'):
            self.assertNotIn(clip, report)
        written = json.loads((folder / 'receipt.json').read_text())
        self.assertNotIn('pace', written)
        self.assertEqual(sorted(path.name for path in folder.iterdir()), ['receipt.json'])

    def test_a_control_take_waits_out_the_same_lead_in_and_closing_tail_as_an_attempt(self):
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena')
        entry = self.entry()
        report, _ = self.control(take, entry)
        played = hidden_capture.HiddenTake(FakeHidden('Diver', []), FakeConsole([]), 'arena').record(
            entry, 'test', Path(tempfile.mkdtemp()) / 'attempt', attempt=0, take_id='job')
        # The fake clock moves one tick per state read and an attempt reads more (projection samples, pace), so the
        # closing tick is compared within those reads.
        self.assertEqual((report['leadIn'], report['marks']), (played['leadIn'], played['marks']))
        self.assertLessEqual(abs(report['ticks'] - played['ticks']), 2)

    def blocks(self, viewer: 'FakeHidden', solid: set[tuple[int, int, int]]) -> None:
        """Gives the viewer's `project` the bridge's visibility rule against `solid` cells: a point is hidden when the line
        from the eye meets a solid cell, other than the point's own, more than half a block before the point."""
        original = viewer.send

        def send(operation, **fields):
            reply = original(operation, **fields)
            if operation != 'project' or len(fields['points']) < 2:
                return reply
            eye = (viewer.x, viewer.feet + manifest.PLAYER_EYE_HEIGHT, viewer.z)
            rows = []
            for point in fields['points']:
                length = math.dist(eye, point)
                own = tuple(math.floor(value) for value in point)
                hit = False
                for step in range(1, int(length / 0.05)):
                    share = step * 0.05 / length
                    cell = tuple(math.floor(eye[i] + (point[i] - eye[i]) * share) for i in range(3))
                    if cell in solid and cell != own and step * 0.05 < length - 0.5:
                        hit = True
                        break
                rows.append([0.5, 0.5, length, not hit])
            return dict(reply, screen=rows)

        viewer.send = send

    def test_the_operator_will_not_film_past_dressing_right_in_front_of_the_lens(self):
        viewer = self.viewer()
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena', observer=viewer)
        take.origin = (0.0, 64.0, 0.0)
        entry = self.entry()
        planned = take.place_operator(entry, 'Viewer', (0.5, 64.0, 0.5), 0.0, random.Random(3))['pose']
        # A pumpkin and a hay bale on the ground a block and a half in front of the planned lens, in its view.
        ahead = hidden_capture.forward(planned['yaw'])
        x, z = math.floor(planned['x'] + 1.5 * ahead[0]), math.floor(planned['z'] + 1.5 * ahead[1])
        self.blocks(viewer, {(x, 64, z), (x, 65, z), (x + 1, 64, z), (x - 1, 64, z)})
        plan = take.place_operator(entry, 'Viewer', (0.5, 64.0, 0.5), 0.0, random.Random(3))
        self.assertGreater(plan['tries'], 1)
        self.assertEqual(plan['foreground'], 0)
        self.assertNotAlmostEqual(plan['pose']['x'], planned['x'])

    def test_a_clear_planned_spot_keeps_its_first_try(self):
        viewer = self.viewer()
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena', observer=viewer)
        take.origin = (0.0, 64.0, 0.0)
        self.blocks(viewer, {(40, 64, 40)})
        plan = take.place_operator(self.entry(), 'Viewer', (0.5, 64.0, 0.5), 0.0, random.Random(3))
        self.assertEqual((plan['tries'], plan['foreground']), (1, 0))

    def test_a_melee_take_is_framed_at_sword_reach_in_front_of_the_actor(self):
        viewer = self.viewer()
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena', observer=viewer)
        entry = self.entry(subject={'target': 'tag:mob'}, beats=[{'verb': 'mark', 'name': 'trigger'}, {'verb': 'wait', 'ticks': 2}])
        with mock.patch.object(beats, 'entity_position', return_value=(0.5, 64.0, 12.5)):
            plain = take.place_operator(entry, 'Viewer', (0.5, 64.0, 0.5), 0.0, random.Random(3))
            spar = take.place_operator(dataclasses.replace(entry, beats=[{'verb': 'spar', 'target': 'tag:mob'}, {'verb': 'mark', 'name': 'trigger'}]),
                                       'Viewer', (0.5, 64.0, 0.5), 0.0, random.Random(3))
        self.assertGreaterEqual(abs(plain['pose']['bearing']), 140.0)
        self.assertLessEqual(abs(spar['pose']['bearing']), 45.0)
        self.assertLess(math.hypot(spar['pose']['x'] - 0.5, spar['pose']['z'] - 0.5), 6.0)

    def test_operator_moves_in_the_payoff_window_are_held_to_the_payoff_speed(self):
        take = self.operator_take()
        rig = hidden_capture.Operator(take, 'pan', None, (0.0, 0.0, 0.0), random.Random(1))
        rig.calm = lambda tick: 10 <= tick < 20
        rig.start(0, 200)
        rig.step(0)
        self.assertNotIn('maxSpeed', take.observer.send.call_args.kwargs)
        rig.step(10)
        self.assertEqual(take.observer.send.call_args.kwargs['maxSpeed'], beats.PAYOFF_MAX_SPEED)
        rig.step(11)
        self.assertEqual(take.observer.send.call_count, 2)
        rig.step(20)
        self.assertNotIn('maxSpeed', take.observer.send.call_args.kwargs)
        self.assertEqual(take.observer.send.call_args.kwargs['ticks'], 180)

    def test_a_projectile_takes_the_frame_while_it_flies(self):
        take = self.operator_take()
        rig = hidden_capture.Operator(take, 'pan', None, (0.0, 0.0, 0.0), random.Random(1))
        rig.start(0, 200)
        rig.step(0)
        take.bridge.state.return_value = dict(take.bridge.state.return_value, ticks=30)
        rig.follow('arrow-uuid', 10)
        sent = take.observer.send.call_args
        self.assertEqual(sent.args, ('film',))
        self.assertEqual((sent.kwargs['focus'], sent.kwargs['focusTicks'], sent.kwargs['ticks']), ('arrow-uuid', 10, 170))
        self.assertEqual(rig.moves, ['film', 'focus'])

    def test_follow_observer_frames_the_actor_and_flies_after_it(self):
        viewer = self.viewer()
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena', observer=viewer)
        original = self.actor.send

        def walking(operation, **fields):
            if operation == 'state':
                self.actor.z += 0.5
            return original(operation, **fields)

        self.actor.send = walking
        report, _ = self.record(take, self.entry(camera={'mode': 'follow'}, camera_mode='follow', beats=[{'verb': 'wait', 'ticks': 30}]))
        self.assertEqual(report['framing']['moves'][0], 'film')
        flown = [fields['keys'] for name, op, fields in self.log if name == 'Viewer' and op == 'keys']
        self.assertTrue(flown)
        self.assertTrue(all(fields['human'] is False for name, op, fields in self.log if name == 'Viewer' and op == 'keys'))

    def test_roadside_pan_tracks_without_chasing_the_runner(self):
        viewer = self.viewer()
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena', observer=viewer)
        start = beats.position_of(self.actor.state())
        camera = dict(mode='pan', panFrom=[7, 3, -14], fit=4)
        entry = self.entry(camera=camera, camera_mode='pan', subject={'target':'actor'})
        rig, plan = take.frame_observer(entry, {}, random.Random(9))
        eye = beats.origin_point(start, camera['panFrom'])
        self.assertEqual(tuple(plan['pose'][k] for k in ('x','y','z')), eye)
        self.assertIsNone(rig.spot((start[0], start[1], start[2]-20), eye))
        centre = (start[0], start[1]+beats.ENTITY_CENTRE, start[2])
        aim = (plan['pose']['yaw'],plan['pose']['pitch'])
        self.assertLessEqual(beats.turn_angle(aim, beats.look_angles(eye, centre)),2.01)
        self.assertTrue(3 <= rig.lag <= 5)
        self.assertEqual(rig.mode,'pan')

    def test_pan_rejects_ambiguous_or_incomplete_positions(self):
        camera = dict(mode='pan', panFrom=[7,3,-14], fit=4)
        self.assertFalse(choreography.camera_problems(camera))
        for bad in [dict(panFrom=[7,3]),dict(panFrom=['7',3,-14]),dict(mode='follow'),dict(angle=7),dict(x=1)]:
            self.assertTrue(choreography.camera_problems(dict(camera,**bad)))

    def test_tripod_observer_keeps_the_entry_camera_still(self):
        viewer = self.viewer()
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena', observer=viewer)
        camera = {'x': 2, 'y': 2.62, 'z': -1, 'yaw': 90, 'pitch': 8}
        self.record(take, self.entry(camera=camera, camera_mode='tripod'))
        self.assertIn(('rcon', 'execute at Diver run tp Viewer 2.0 65.0 -1.0 90.0 8.0', {}), self.log)
        self.assertNotIn('track', self.ops('Viewer'))

    def test_pan_without_a_subject_is_refused_before_recording(self):
        viewer = self.viewer()
        take = hidden_capture.HiddenTake(self.actor, self.console, 'arena', observer=viewer)
        with self.assertRaisesRegex(ValueError, 'a pan camera needs a subject'):
            self.record(take, self.entry(subject=None))
        self.assertNotIn('record-start', self.ops('Viewer'))


class ObservationTest(unittest.TestCase):
    def test_count_unique_objects_within_marked_interval(self):
        events = [dict(tick=t, type='spawn', name='minecraft:arrow', value=v)
                  for t, v in [(2, 5), (4, 7), (4, 7), (6, 9), (9, 11)]]
        events.append(dict(tick=5, type='spawn', name='minecraft:skeleton', value=8))
        check = dict(path=['seen', 'spawn', 'arrow'], since='start', until='end')
        self.assertEqual(hidden_capture.observation_value(check, events, dict(start=4, end=6)), 2)
        with self.assertRaises(ValueError):
            hidden_capture.observation_value(check, events, dict(start=4))

    def test_glowing_objects_are_counted_together(self):
        events = [dict(tick=t, type='lit', name='count', value=v) for t, v in [(1, 1), (2, 2), (3, 2)]]
        self.assertEqual(hidden_capture.observation_value(dict(path=['glowSeen']), events, {}), 2)

    def test_glowing_display_cannot_stand_in_for_an_animal(self):
        events = [dict(tick=3, type='glow', name='other', value=5)]
        check = dict(path=['seen', 'flag', 'glow'], who='mob')
        self.assertEqual(hidden_capture.observation_value(check, events, {}), 0)

    def test_different_blocks_survive_updates_to_the_same_location(self):
        events = [dict(tick=2, type='block', name='minecraft:wheat', value=n) for n in [10, 10, 11, 12]]
        self.assertEqual(hidden_capture.observation_value(dict(path=['seen', 'block', 'wheat']), events, {}), 3)


class TransientObservationTest(unittest.TestCase):
    def test_action_bar_is_visible_at_the_requested_mark(self):
        events = [dict(tick=3, type='actionbar', name='Sharpness VI ascended', value=1),
                  dict(tick=4, type='chat', name='Sharpness', value=1),
                  dict(tick=5, type='actionbar', name='§aSharpness VI ascended', value=1),
                  dict(tick=6, type='actionbar', name='Sharpnesses', value=1),
                  dict(tick=7, type='actionbar', name='Sharpness VII', value=1)]
        check = dict(path=['seen', 'actionbar', 'Sharpness'], since='trigger', at='result')
        self.assertEqual(hidden_capture.observation_value(check, events, dict(trigger=4, result=6)), 1)
        with self.assertRaises(ValueError):
            hidden_capture.observation_value(check, events, dict(trigger=4))
        self.assertEqual(hidden_capture.observation_value(check, events, dict(trigger=6, result=6)), 0)
        with self.assertRaises(ValueError):
            hidden_capture.observation_value(dict(path=['seen', 'actionbar', '']), events, {})

    def test_action_bar_phrase_keeps_the_target_and_word_order(self):
        events = [dict(tick=4, type='actionbar', name=name, value=1) for name in
                  ('Zombie: Protection IV', 'Zombie Protection', 'Protection: Zombie', 'Zombie: Projectile Protection')]
        check = dict(path=['seen', 'actionbar', 'zombie:_protection'])
        self.assertEqual(hidden_capture.observation_value(check, events, {}), 1)

    def test_particle_counts_distinct_visible_ticks_for_the_requested_type(self):
        events = [dict(tick=t, type='particle', name='minecraft:enchant', value=1) for t in (2, 4, 4, 6, 7)]
        events += [dict(tick=5, type='particle', name='minecraft:flame', value=1),
                   dict(tick=5, type='sound', name='minecraft:enchant', value=1)]
        for name in ('enchant', 'minecraft:enchant'):
            check = dict(path=['seen', 'particle', name], since='start', until='stop')
            self.assertEqual(hidden_capture.observation_value(check, events, dict(start=4, stop=6)), 2)


class WalkInSubjectTest(unittest.TestCase):
    def test_a_subject_its_pre_walks_in_is_a_walk_in(self):
        entry = mock.MagicMock(subject={'target': 'tag:bashA'}, pre=['adaptqa demo walkin bashA 0.2 0 -2.8 minecraft:zombie'])
        self.assertTrue(hidden_capture.walk_in_subject(entry))
        entry = mock.MagicMock(subject={'target': 'tag:bashA'}, pre=['summon minecraft:zombie ~ ~ ~ {Tags:["bashA"]}'])
        self.assertFalse(hidden_capture.walk_in_subject(entry))
        entry = mock.MagicMock(subject={'point': [0, 1, 0]}, pre=['adaptqa demo walkin bashA 0 0 0 minecraft:zombie'])
        self.assertFalse(hidden_capture.walk_in_subject(entry))
