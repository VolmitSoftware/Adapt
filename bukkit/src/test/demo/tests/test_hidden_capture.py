import sys
import unittest
from pathlib import Path
from unittest.mock import Mock

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import hidden_capture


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
        take = hidden_capture.HiddenTake(self.client, console, (500, 56, 500))
        pose = dict(x=502, y=60.62, z=499, yaw=90, pitch=8)
        take.place_observer('Viewer', pose)
        console.command.assert_called_with('execute at Diver run tp Viewer 502 59.0 499 90 8')
        with self.assertRaises(ValueError):
            take.place_observer('Diver', pose)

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

    def test_keys_share_one_lease(self):
        self.client.command('keys', leaseTicks=6, forward=True, sprint=True, shift=False)
        self.client.send.assert_called_once_with('keys', keys=dict(forward=True, sprint=True, sneak=False), ticks=6)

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
