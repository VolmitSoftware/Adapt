import sys
import unittest
from pathlib import Path
from unittest import mock

ROOT = Path(__file__).resolve().parents[5]
sys.path.insert(0, str(ROOT / 'bukkit' / 'src' / 'test' / 'demo'))
import beats
import choreography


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


class RunBeatsTest(unittest.TestCase):
    def make_ctx(self) -> beats.BeatContext:
        bridge = mock.MagicMock()
        bridge.state.return_value = {'position': {'x': 0.5, 'y': 64.0, 'z': 0.5}, 'ticks': 100, 'events': []}
        rcon = mock.MagicMock()
        return beats.BeatContext(bridge=bridge, rcon=rcon, actor='Magic_Psycho', origin=(0.0, 64.0, 0.0),
                                 wait_ticks=mock.MagicMock(), events_since=lambda tick: [])

    def test_smooth_look_runs_as_one_native_animation(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        beats.run_beats(entry_with([{'verb': 'look', 'yaw': -179, 'pitch': 30, 'ticks': 6}]), ctx)
        ctx.bridge.command.assert_called_once_with('look', yaw=-179.0, pitch=30.0, ticks=6)
        ctx.wait_ticks.assert_called_once_with(6)

    def test_unfinished_turn_prevents_attack(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        ctx.bridge.state.return_value['turning'] = True
        with self.assertRaises(beats.BeatTimeout):
            beats.run_beats(entry_with([{'verb': 'look', 'yaw': 90, 'pitch': 0, 'ticks': 5},
                                       {'verb': 'click', 'key': 'attack'}]), ctx)
        self.assertEqual(ctx.bridge.command.call_count, 1)
        self.assertEqual(ctx.wait_ticks.call_args_list, [mock.call(5)] + [mock.call(1)] * 4)

    def test_smooth_target_aim_finishes_on_target_before_attack(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        ctx.bridge.state.return_value.update(yaw=90.0, pitch=20.0)
        beats.run_beats(entry_with([{'verb': 'lookAt', 'offset': [0.5, 1.62, -10.5], 'ticks': 5},
                                   {'verb': 'click', 'key': 'attack'}]), ctx)
        calls: list = ctx.bridge.command.call_args_list
        self.assertEqual(len(calls), 2)
        self.assertAlmostEqual(calls[-2].kwargs['yaw'], -180.0)
        self.assertAlmostEqual(calls[-2].kwargs['pitch'], 0.0)
        self.assertEqual(calls[-1], mock.call('click', key='attack'))
        ctx.wait_ticks.assert_called_once_with(5)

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
        beats.run_beats(entry_with([{'verb': 'lookAt', 'offset': [0.5, 1.62, -10.5]}]), ctx)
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
        self.assertEqual(cursor_calls, [mock.call('cursor', x=190.0, y=110.0, containerId=7, ticks=6)])
        self.assertEqual(calls[-1], mock.call('window', action='click', slot=38, button=1, containerId=7))
        self.assertEqual(ctx.wait_ticks.call_args_list, [mock.call(6), mock.call(1), mock.call(2)])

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
        ctx.bridge.command.assert_called_once_with('cursor', x=28.0, y=20.0, containerId=8, ticks=2)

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
        self.assertEqual(ctx.opponent_bridge.command.call_args_list, [mock.call('look', yaw=0.0, pitch=5.0), mock.call('keys', forward=True, leaseTicks=6),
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
        beats.run_beats(entry_with([{'verb': 'lookAt', 'offset': [0.5, 1.62, 0.5], 'actor': 'opponent'}]), ctx)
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

    def run(self, ctx: beats.BeatContext, *steps: dict) -> None:
        beats.run_steps(list(steps), ctx)

    def commands(self, ctx: beats.BeatContext) -> list[mock._Call]:
        return [call for call in ctx.bridge.command.call_args_list if call.args[0] != 'ui']

    def test_mark_stores_the_client_tick_under_its_name(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        self.run(ctx, {'verb': 'mark', 'name': 'peak'}, {'verb': 'mark'})
        self.assertEqual(ctx.marks, {'peak': 240, 'marker': 240})

    def test_keybind_chat_and_scroll_forward_to_the_bridge(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        self.run(ctx, {'verb': 'keybind', 'name': 'key.adapt.open'}, {'verb': 'chat', 'text': '/adapt'}, {'verb': 'scroll', 'amount': -2})
        self.assertEqual(self.commands(ctx), [mock.call('keybind', name='key.adapt.open'), mock.call('chat', command='/adapt'), mock.call('scroll', amount=-2.0)])

    def test_mouse_defaults_to_a_left_click_and_takes_an_action_and_button(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        self.run(ctx, {'verb': 'mouse'}, {'verb': 'mouse', 'action': 'down', 'button': 1})
        self.assertEqual(self.commands(ctx), [mock.call('mouse', action='click', button=0), mock.call('mouse', action='down', button=1)])

    def test_hold_presses_the_button_waits_and_releases_it(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        self.run(ctx, {'verb': 'hold', 'ticks': 30, 'button': 1})
        self.assertEqual(self.commands(ctx), [mock.call('mouse', action='down', button=1), mock.call('mouse', action='up', button=1)])
        ctx.wait_ticks.assert_called_once_with(30)

    def test_screen_key_defaults_to_a_tap(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        self.run(ctx, {'verb': 'screenKey', 'key': 'escape'}, {'verb': 'screenKey', 'key': 'e', 'action': 'down'})
        self.assertEqual(self.commands(ctx), [mock.call('screen-key', key='escape', action='tap'), mock.call('screen-key', key='e', action='down')])

    def test_point_eases_the_cursor_to_the_centre_of_a_widget(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        self.run(ctx, {'verb': 'point', 'widget': 'adapt.skill.agility', 'ticks': 10})
        self.assertEqual(self.commands(ctx), [mock.call('cursor', x=30.0, y=25.0, ticks=10)])
        ctx.wait_ticks.assert_called_once_with(11)

    def test_point_finds_a_widget_by_prefix_or_label(self) -> None:
        for beat, expected in (({'widgetPrefix': 'adapt.skill.'}, (30.0, 25.0)), ({'label': 'Close'}, (105.0, 5.0))):
            with self.subTest(beat=beat):
                ctx: beats.BeatContext = self.make_ctx()
                self.run(ctx, {'verb': 'point', **beat})
                self.assertEqual(self.commands(ctx), [mock.call('cursor', x=expected[0], y=expected[1], ticks=8)])

    def test_point_accepts_explicit_gui_coordinates_without_reading_the_ui(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        self.run(ctx, {'verb': 'point', 'x': 12, 'y': 34, 'ticks': 4})
        self.assertEqual(ctx.bridge.command.call_args_list, [mock.call('cursor', x=12.0, y=34.0, ticks=4)])

    def test_point_at_a_missing_widget_fails_and_names_it(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        with self.assertRaisesRegex(RuntimeError, "No widget matches {'widget': 'adapt.nope'}"):
            self.run(ctx, {'verb': 'point', 'widget': 'adapt.nope'})
        self.assertEqual(self.commands(ctx), [])

    def test_drag_points_presses_eases_to_the_target_and_releases(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        self.run(ctx, {'verb': 'drag', 'from': {'widget': 'adapt.skill.agility'}, 'to': {'label': 'Close'}, 'ticks': 20, 'button': 1})
        self.assertEqual(self.commands(ctx), [mock.call('cursor', x=30.0, y=25.0, ticks=8), mock.call('mouse', action='down', button=1),
                                               mock.call('cursor', x=105.0, y=5.0, ticks=20), mock.call('mouse', action='up', button=1)])
        self.assertEqual(ctx.wait_ticks.call_args_list, [mock.call(9), mock.call(21)])

    def test_drag_accepts_coordinates_and_an_offset_from_the_start(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        self.run(ctx, {'verb': 'drag', 'from': {'x': 50, 'y': 60}, 'toOffset': [-10, 15]})
        self.assertEqual(self.commands(ctx), [mock.call('cursor', x=50.0, y=60.0, ticks=8), mock.call('mouse', action='down', button=0),
                                               mock.call('cursor', x=40.0, y=75.0, ticks=12), mock.call('mouse', action='up', button=0)])
        self.assertEqual(ctx.bridge.command.call_args_list.count(mock.call('ui')), 0)

    def test_drag_from_a_missing_widget_presses_nothing(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        with self.assertRaisesRegex(RuntimeError, "No widget matches {'widget': 'adapt.nope'}"):
            self.run(ctx, {'verb': 'drag', 'from': {'widget': 'adapt.nope'}, 'to': {'x': 1, 'y': 1}})
        self.assertEqual(self.commands(ctx), [])

    def test_wait_ui_returns_at_once_when_the_screen_and_widget_are_there(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        self.run(ctx, {'verb': 'waitUi', 'screen': 'adapt.main', 'widget': 'adapt.close'})
        ctx.wait_ticks.assert_not_called()

    def test_wait_ui_polls_until_the_screen_appears(self) -> None:
        ctx: beats.BeatContext = self.make_ctx([{'screen': None}, {'screen': None}, self.TREE])
        self.run(ctx, {'verb': 'waitUi', 'screen': 'adapt.main'})
        self.assertEqual(ctx.wait_ticks.call_args_list, [mock.call(1)] * 2)

    def test_wait_ui_without_a_ui_probe_treats_the_screen_as_closed(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        ctx.bridge.command.side_effect = lambda operation, **values: {'ui': None}
        with self.assertRaises(beats.BeatTimeout):
            self.run(ctx, {'verb': 'waitUi', 'screen': 'adapt.main', 'timeout': 3})

    def test_wait_ui_times_out_and_names_what_it_wanted(self) -> None:
        ctx: beats.BeatContext = self.make_ctx()
        with self.assertRaisesRegex(beats.BeatTimeout, r"UI did not show \{'widget': 'adapt.nope'\} within 5 ticks"):
            self.run(ctx, {'verb': 'waitUi', 'widget': 'adapt.nope', 'timeout': 5})
        self.assertEqual(ctx.wait_ticks.call_count, 5)

    def test_an_unknown_verb_is_rejected_at_run_time(self) -> None:
        with self.assertRaisesRegex(ValueError, 'Unknown beat verb teleport'):
            self.run(self.make_ctx(), {'verb': 'teleport'})

    def test_every_new_verb_is_known_to_the_validator(self) -> None:
        for verb in ('mark', 'keybind', 'chat', 'point', 'mouse', 'hold', 'screenKey', 'scroll', 'waitUi'):
            with self.subTest(verb=verb):
                self.assertNotIn('has unknown verb ' + verb, choreography.beat_problems({'verb': verb}))


if __name__ == '__main__':
    unittest.main()
