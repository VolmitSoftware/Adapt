"""Checks for the typed measurements used by the mutation takes."""
import json
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import assertions


class MeasurementTests(unittest.TestCase):
    items = dict(probe='items', items=['minecraft:coal', 'minecraft:charcoal'], op='delta>=', value=3,
                 text='three pieces of fuel', control=True, at='result')
    blocks = dict(probe='blocks', box=[1, 3, -2, -2, 4, 1], block='minecraft:wheat[age=7]', op='delta>=',
                  value=4, text='four mature crops', control=True)
    motion = dict(probe='entity', path=['pos', 2], tag='wolf', op='delta<', value=-3, at='result',
                  text='the wolf moves forward', control=True, since='launch')

    def test_numeric_protection_is_separate_from_equipped_items(self) -> None:
        self.assertTrue(assertions.entity_path(['absorption']))
        self.assertTrue(assertions.entity_path(['armorValue']))
        self.assertFalse(assertions.entity_path(['armor']))
        self.assertFalse(assertions.entity_path(['absorption', 0]))

    def test_items_include_split_stacks_and_only_the_requested_inventory(self) -> None:
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / 'test.json'
            path.write_text(json.dumps({'carried': {'minecraft:coal': 4, 'minecraft:charcoal': 2, 'minecraft:stick': 1},
                                        'enderChest': {'minecraft:charcoal': 7}, 'food': 18}))
            rcon = mock.Mock()
            rcon.command.return_value = assertions.SNAPSHOT_REPLY + str(path)
            checks = (self.items, dict(self.items, storage='enderChest'), dict(probe='snapshot', path=['food']),
                      dict(self.items, items=['minecraft:copper_ingot']))
            self.assertEqual([6, 7, 18, 0], assertions.capture(checks, rcon, mock.Mock(), 'Alex', 'before'))
            rcon.command.assert_called_once_with('adaptqa demo snapshot Alex before')

    def test_missing_or_malformed_inventory_is_not_empty(self) -> None:
        for snapshot in ({}, {'carried': []}, {'carried': {'minecraft:coal': -3}}, {'carried': {'x': True}}):
            with self.assertRaises(RuntimeError):
                assertions.item_reading(snapshot, 'carried', self.items['items'])

    def test_counts_require_real_baselines_and_endpoints_in_both_takes(self) -> None:
        for check in (self.blocks, self.items):
            self.assertFalse(assertions.problems(check))
            self.assertTrue(assertions.judge((check,), [2], [6]).ok)
            self.assertTrue(assertions.control_verdict((check,), [2], [3]).ok)
            self.assertFalse(assertions.control_verdict((check,), [2], [6]).ok)
            for left, right in ((assertions.UNREAD, 5), (1, assertions.MISSING), (False, True)):
                for verdict in (assertions.judge, assertions.control_verdict):
                    self.assertFalse(verdict((check,), [left], [right]).ok)

    def test_block_counts_require_the_requested_predicate_and_volume(self) -> None:
        rcon = mock.Mock()
        probe = assertions.Probe(rcon, mock.Mock(), 'Alex', 'before')
        rcon.command.return_value = 'ADAPT_QA DEMO COUNT_BLOCKS count=4 volume=32 predicate=minecraft:wheat[age=7]'
        self.assertEqual(probe.read(self.blocks), 4)
        rcon.command.assert_called_once_with('adaptqa demo count-blocks Alex 1 3 -2 -2 4 1 minecraft:wheat[age=7]')
        for reply in ('', 'count=4 volume=32 predicate=minecraft:wheat', 'count=4 volume=31 predicate=minecraft:wheat[age=7]',
                      'count=33 volume=32 predicate=minecraft:wheat[age=7]'):
            rcon.command.return_value = 'ADAPT_QA DEMO COUNT_BLOCKS ' + reply
            with self.assertRaises(RuntimeError):
                probe.read(self.blocks)

    def test_two_positions_must_belong_to_the_same_entity(self) -> None:
        self.assertFalse(assertions.problems(self.motion))
        rcon = mock.Mock()
        reader = assertions.MarkReader((self.motion,), rcon, mock.Mock(), 'Alex')
        rcon.command.side_effect = ['ADAPT_QA DEMO ENTITY count=1 ' + json.dumps([dict(uuid='a', pos=[1, 2, z])])
                                    for z in (0.5, -3.1)]
        reader.read('launch')
        reader.read('result')
        self.assertTrue(assertions.judge((self.motion,), reader.baselines, reader.values).ok)
        self.assertFalse(assertions.control_verdict((self.motion,), reader.baselines, reader.values).ok)
        for bad in (dict(uuid='b', value=-5), dict(uuid='a', value=float('nan')), None):
            for verdict in (assertions.judge, assertions.control_verdict):
                self.assertFalse(verdict((self.motion,), reader.baselines, [bad]).ok)

    def test_duration_zero_only_means_confirmed_absence(self) -> None:
        rcon = mock.Mock()
        for data, expected in (({}, 0), ({'minecraft:weakness': {'duration': 50}}, 50),
                               (None, None), ({'minecraft:weakness': {}}, None)):
            rcon.command.return_value = 'ADAPT_QA DEMO ENTITY count=1 ' + json.dumps([dict(uuid='a', effects=data)])
            args = (rcon, 'wolf', ['effects', 'minecraft:weakness', 'duration'])
            if expected is None:
                with self.assertRaises(RuntimeError):
                    assertions.entity_reading(*args)
            else:
                self.assertEqual(assertions.entity_reading(*args)['value'], expected)

    def test_effect_amplifier_distinguishes_absence_from_level_one(self) -> None:
        rcon = mock.Mock()
        for data, expected in (({}, -1), ({'minecraft:slowness': {'amplifier': 0}}, 0),
                               ({'minecraft:slowness': {'amplifier': 10}}, 10), (None, None),
                               ({'minecraft:slowness': {'duration': 20}}, None)):
            rcon.command.return_value = 'ADAPT_QA DEMO ENTITY count=1 ' + json.dumps([dict(uuid='a', effects=data)])
            args = (rcon, 'spar', ['effects', 'minecraft:slowness', 'amplifier'])
            with self.subTest(data=data):
                if expected is None:
                    with self.assertRaises(RuntimeError):
                        assertions.entity_reading(*args)
                else:
                    self.assertEqual(assertions.entity_reading(*args)['value'], expected)

    def test_armor_durability_and_combat_fields_require_a_real_number(self) -> None:
        rcon = mock.Mock()
        fields = dict(uuid='a', armor=[dict(damage=83), None, None, None],
                      movementSpeed=0.25, lastRitesMillis=74000, mainhandCount=0,
                      hourglassDeadline=1800000000000, blood=2.25, flowStacks=3, remainingAir=64,
                      timeDebt=3.75, comboStacks=4, food=12, saturation=3.5, apexStacks=2, frenzyBonus=0.42, stoneStacks=3, bloodTrails=1)
        rcon.command.return_value = 'ADAPT_QA DEMO ENTITY count=1 ' + json.dumps([fields])
        for path, value in ((['armor', 0, 'damage'], 83), (['movementSpeed'], 0.25),
                            (['lastRitesMillis'], 74000), (['mainhandCount'], 0),
                            (['hourglassDeadline'], 1800000000000), (['blood'], 2.25),
                            (['flowStacks'], 3), (['remainingAir'], 64), (['timeDebt'], 3.75),
                            (['comboStacks'], 4), (['food'], 12), (['saturation'], 3.5),
                            (['apexStacks'], 2), (['frenzyBonus'], 0.42), (['stoneStacks'], 3), (['bloodTrails'], 1)):
            self.assertEqual(assertions.entity_reading(rcon, 'defender', path)['value'], value)
        with self.assertRaises(RuntimeError):
            assertions.entity_reading(rcon, 'defender', ['armor', 1, 'damage'])
        for path in (['armor', 0], ['armor', -1, 'count'], ['armor', False, 'damage'], ['armor', 4, 'damage']):
            self.assertFalse(assertions.entity_path(path))

    def test_ambiguous_or_invalid_measurements_are_rejected_before_use(self) -> None:
        for check in (dict(self.items, items=[]), dict(self.items, items=['minecraft:coal'] * 2),
                      dict(self.items, storage='barrel'), dict(self.items, op='changed'), dict(self.blocks, box=[1] * 5),
                      dict(self.blocks, block='minecraft:wheat run setblock'), dict(self.blocks, box=[False] * 6),
                      dict(self.motion, path=['pos', 3]), dict(self.motion, tag='wolf,limit=1'),
                      dict(self.motion, path=['pos', True]), dict(self.motion, path=['health', 0]),
                      dict(self.motion, path=['effects', 'minecraft:speed', 'source']),
                      dict(self.motion, path=['effects', 'speed']), dict(self.motion, value=float('nan'))):
            with self.subTest(check=check):
                self.assertTrue(assertions.problems(check))
