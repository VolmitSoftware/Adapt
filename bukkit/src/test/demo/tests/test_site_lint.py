import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import site_lint

START: tuple[float, ...] = (0.5, 0.0, 0.5, 180.0, 0.0)


def rules(entry: dict, population: str = 'base', skill: str = 'axes', key: str = 'adapt:axe/x') -> list[tuple[str, str, str]]:
    return site_lint.problems(entry, population, skill=skill, sheet_world=None, entry_key=key, start=START)


def only(found: list[tuple[str, str, str]], rule: str) -> list[str]:
    return [message for name, message, severity in found if name == rule]


class CoordinateTest(unittest.TestCase):
    def test_actor_relative_commands_pass(self) -> None:
        entry: dict = {'set': 'arena', 'pre': ['execute at {actor} run setblock ~ ~ ~2 minecraft:oak_log',
                                               'execute as {actor} at @s run tp @s ~ ~ ~ 90 0']}
        self.assertEqual(only(rules(entry), 'L25'), [])

    def test_absolute_coordinates_are_refused(self) -> None:
        self.assertEqual(only(rules({'set': 'arena', 'pre': ['setblock 100 64 -20 minecraft:stone']}), 'L25'),
                         ['pre 0 setblock uses absolute coordinates'])

    def test_console_relative_coordinates_are_refused(self) -> None:
        self.assertEqual(only(rules({'set': 'arena', 'pre': ['setblock ~ ~ ~ minecraft:stone']}), 'L25'),
                         ['pre 0 setblock is relative to the console'])

    def test_a_drop_into_the_void_is_not_a_coordinate(self) -> None:
        self.assertEqual(only(rules({'set': 'arena', 'pre': ['execute as {actor} at @s run tp @s ~ -200 ~']}), 'L25'), [])


class FieldTest(unittest.TestCase):
    def test_time_and_weather_belong_in_fields(self) -> None:
        found: list[str] = only(rules({'set': 'arena', 'pre': ['time set midnight', 'weather rain']}), 'L23')
        self.assertIn('pre 0 sets the time by command; use the "time" field', found)
        self.assertIn('pre 1 sets the weather by command; use the "weather" field', found)

    def test_a_ui_entry_is_first_person_only(self) -> None:
        self.assertIn('a ui entry records first person only; shot must be pov',
                      only(rules({'set': 'arena', 'shot': 'both'}, population='ui', skill=''), 'L23'))

    def test_a_night_take_on_an_unlit_site_is_a_review(self) -> None:
        found: list[tuple[str, str, str]] = rules({'set': 'arena', 'time': 'night'})
        self.assertIn(('L23', 'time night on forest, which has no lights; prefer a lit site', 'review'), found)


class SelectorTest(unittest.TestCase):
    def test_an_open_selector_could_match_the_backdrop(self) -> None:
        entry: dict = {'set': 'arena', 'assert': [{'probe': 'command', 'command': 'execute if entity @e[type=!player]'}]}
        self.assertEqual(only(rules(entry), 'L24'), ['assertion 0 selector @e[type=!player] could match backdrop animals'])

    def test_tag_distance_and_non_backdrop_type_bound_a_selector(self) -> None:
        for selector in ('@e[tag=demo_target]', '@e[distance=..8]', '@e[type=minecraft:zombie]'):
            with self.subTest(selector=selector):
                entry: dict = {'set': 'arena', 'assert': [{'probe': 'command', 'command': 'execute if entity ' + selector}]}
                self.assertEqual(only(rules(entry), 'L24'), [])

    def test_naming_the_backdrop_tag_is_refused(self) -> None:
        entry: dict = {'set': 'arena', 'pre': ['kill @e[tag=adapt_backdrop]']}
        self.assertIn('the entry names the adapt_backdrop tag', only(rules(entry), 'L24'))


class BoxTest(unittest.TestCase):
    def test_a_fill_far_outside_the_site_box_is_refused(self) -> None:
        entry: dict = {'set': 'arena', 'pre': ['execute at {actor} run fill ~-300 ~ ~-300 ~-299 ~1 ~-299 minecraft:stone']}
        found: list[str] = only(rules(entry), 'L22')
        self.assertEqual(len(found), 1)
        self.assertIn('outside site forest box', found[0])

    def test_a_small_placement_beside_the_actor_passes(self) -> None:
        entry: dict = {'set': 'arena', 'pre': ['execute at {actor} run setblock ~1 ~ ~2 minecraft:oak_log']}
        self.assertEqual(only(rules(entry), 'L22'), [])


if __name__ == '__main__':
    unittest.main()
