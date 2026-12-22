import dataclasses
import io
import json
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

ROOT = Path(__file__).resolve().parents[5]
sys.path.insert(0, str(ROOT / 'bukkit' / 'src' / 'test' / 'demo'))
sys.path.insert(0, str(ROOT / 'bukkit' / 'src' / 'test' / 'client'))
import choreography
import record_phase


CLAIM_OK: str = '\u00a77[\u00a74Adapt\u00a77] \u00a7x\u00a70\u00a70\u00a7f\u00a7f\u00a70\u00a70Set Magic_Psycho agility-wall-jump to level 5.'
# A client-clock probe changes on every read, so this outcome assertion passes in any FakeStudio take.
OUTCOME: tuple[dict, ...] = ({'probe': 'client', 'path': ['ticks'], 'op': 'changed', 'text': 'the client clock moves'},)
CLAIM_ERROR: str = '\u00a77[\u00a74Adapt\u00a77] \u00a7x\u00a7f\u00a7f\u00a70\u00a70\u00a70\u00a70'


def probe_reply(refunds: int, golems: int) -> str:
    golem: str = ' | golem COPPER WORK cores=[GATHERER] at=-1279.4,56.0,5116.9 dormant=false' * golems
    return 'ADAPT_QA DEMO PROBE refunds=' + str(refunds) + ' golems=' + str(golems) + golem + ' | levels golem-animus-binding=5 golem-copper-frame=1'


class FakeStudio:
    """The studio prepare_take reads: a console that answers like the fixture and a bridge that is never asked."""

    def __init__(self) -> None:
        self.rcon: mock.MagicMock = mock.MagicMock()
        self.rcon.command.side_effect = self.reply
        self.bridge: mock.MagicMock = mock.MagicMock()
        self.origin: tuple[float, float, float] | None = None
        self.world: str | None = None
        self.site: str = 'meadow'
        self.key: str | None = None
        self.night_time: int | None = None
        self.actor: str = 'Magic_Psycho'
        self.opponent: str = 'AQAOpponent'
        self.opponent_bridge: mock.MagicMock | None = None
        self.cleared: int = 0
        self.refunds: int = 0
        self.nearest: str = 'none'

    def reply(self, text: str) -> str:
        if text.startswith('adaptqa proof reset'):
            return 'ADAPT_QA PROOF ' + text.split()[-1] + ' 0 1 {"ok":true}'
        if text.startswith('adapt set adaptation'):
            return CLAIM_OK
        if text.startswith('adaptqa demo near'):
            return 'ADAPT_QA DEMO NEAR nearest=' + self.nearest
        if text.startswith('adaptqa demo set'):
            return ('ADAPT_QA DEMO SET wall {"site":"meadow","viewpoint":"home","by":"skill",'
                    '"origin":{"world":"minecraft:overworld","x":100.0,"y":64.0,"z":-20.0},"actor":{"x":0.5,"y":64.0,"z":0.5,"yaw":-90.0,"pitch":0.0},'
                    '"camera":{"x":-2.5,"y":66.6,"z":-6.5,"yaw":-30.0,"pitch":14.0},"cleared":' + str(self.cleared) + ',"refunds":' + str(self.refunds) + '}')
        return 'ADAPT_QA DEMO OK'


def untokened(text: str) -> str:
    return text.rsplit(' ', 1)[0] if text.startswith('adaptqa proof ') else text


def reset_index(sent: list[str], player: str) -> int:
    return next(index for index, text in enumerate(sent) if text.startswith('adaptqa proof reset ' + player + ' '))


def prepare(studio: FakeStudio, entry: choreography.Entry, skill: str) -> dict:
    return record_phase.prepare_take(studio, entry, skill)


class RecordPhaseTest(unittest.TestCase):
    def setUp(self) -> None:
        for patcher in (mock.patch.object(record_phase.time, 'sleep'), mock.patch('sys.stdout', new_callable=io.StringIO)):
            patcher.start()
            self.addCleanup(patcher.stop)

    def entry(self) -> choreography.Entry:
        return choreography.Entry(id='agility-wall-jump', set='wall', level=5, assertions=OUTCOME, pre=[], beats=[{'verb': 'wait', 'ticks': 2}],
                                  expect_sound='minecraft:block.ladder.step', expect_particle='block', max_ticks=100, camera=None)

    def test_adaptations_are_cleared_before_claim(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            studio = FakeStudio()
            prepare(studio, self.entry(), 'agility')
        sent = [call.args[0] for call in studio.rcon.command.call_args_list]
        clear = reset_index(sent, 'Magic_Psycho')
        claim = sent.index('adapt set adaptation agility:agility-wall-jump 5 force=true player=Magic_Psycho')
        self.assertLess(clear, claim)

    def test_prerequisites_are_claimed_after_the_clear_and_before_the_entry(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            studio = FakeStudio()
            entry = choreography.Entry(id='golem-frost-frame', set='taming-field', level=5, assertions=OUTCOME, pre=['say ready'], beats=[{'verb': 'wait', 'ticks': 2}],
                                       expect_sound='minecraft:block.ladder.step', expect_particle=None, max_ticks=100, camera=None,
                                       prerequisites=(choreography.Prerequisite(skill='golemancy', name='golem-animus-binding', level=5),))
            prepare(studio, entry, 'golemancy')
        sent = [call.args[0] for call in studio.rcon.command.call_args_list]
        clear = reset_index(sent, 'Magic_Psycho')
        prerequisite = sent.index('adapt set adaptation golemancy:golem-animus-binding 5 force=true player=Magic_Psycho')
        claim = sent.index('adapt set adaptation golemancy:golem-frost-frame 5 force=true player=Magic_Psycho')
        self.assertLess(clear, prerequisite)
        self.assertLess(prerequisite, claim)
        self.assertLess(claim, sent.index('say ready'))

    def prepare_with_replies(self, answer: str | None, name: str = 'golem-runic-augments') -> None:
        with tempfile.TemporaryDirectory() as tmp:
            studio = FakeStudio()
            reply = studio.reply
            studio.rcon.command.side_effect = lambda text: answer if answer is not None and name in text and text.startswith('adapt set adaptation') else reply(text)
            entry = choreography.Entry(id='golem-bone-frame', set='taming-field', level=3, assertions=OUTCOME, pre=[], beats=[{'verb': 'wait', 'ticks': 2}],
                                       expect_sound=None, expect_particle=None, max_ticks=100, camera=None,
                                       prerequisites=(choreography.Prerequisite(skill='golemancy', name=name, level=5),))
            record_phase.prepare_take(studio, entry, 'golemancy')

    def test_an_accepted_claim_prepares_the_take(self) -> None:
        self.prepare_with_replies(None)

    def test_refused_fixture_grant_stops_before_recording(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            studio = FakeStudio()
            command = 'adaptqa demo learn {actor} adapt:kinetics/breachwright 5'

            def reply(text):
                if text.startswith('adaptqa demo learn'):
                    return 'ADAPT_QA ERROR Learning adapt:kinetics/breachwright refused: SKILL_LINE_UNAVAILABLE'
                return studio.reply(text)

            studio.rcon.command.side_effect = reply
            entry = choreography.Entry(id='enchanting-1', set='arena', level=3, assertions=OUTCOME, pre=['say ready'], beats=[],
                                         expect_sound=None, expect_particle=None, max_ticks=100, camera=None, grants=(command,))
            with self.assertRaisesRegex(RuntimeError, 'enchanting-1.*Magic_Psycho.*SKILL_LINE_UNAVAILABLE'):
                record_phase.prepare_take(studio, entry, 'kinetics')
            self.assertNotIn(mock.call('say ready'), studio.rcon.command.call_args_list)

    def test_only_a_single_incoming_melee_opponent_gets_a_closer_start(self):
        entry = choreography.Entry(id='guard', set='arena', level=3,
                                   pre=['adaptqa demo walkin z 0 0 9 minecraft:zombie'],
                                   beats=[dict(verb='look', yaw=0, pitch=9),
                                          dict(verb='waitFor', near=dict(target='tag:z', within=6), timeout=60),
                                          dict(verb='spar', target='tag:z', swings=1)],
                                   expect_sound=None, expect_particle=None, max_ticks=160, camera=None)
        self.assertEqual(record_phase.walk_in_reach(entry), {'z': 3.5})
        self.assertEqual(entry.beats[1]['near']['within'], 6)
        ranged = dataclasses.replace(entry, pre=[entry.pre[0].replace('zombie', 'skeleton')])
        self.assertEqual(record_phase.walk_in_reach(ranged), {'z': 6})
        pair = dataclasses.replace(entry, pre=entry.pre + [entry.pre[0].replace(' z ', ' other ')])
        self.assertEqual(record_phase.walk_in_reach(pair), {'z': 6, 'other': 9})

    def test_refused_fixture_pre_command_stops_before_recording(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            studio = FakeStudio()

            def reply(text):
                if text.startswith('adaptqa demo walkin'):
                    return 'ADAPT_QA ERROR No standable spot out of every camera\'s view within 12 blocks of -4.0 0.0 -17.0'
                return studio.reply(text)

            studio.rcon.command.side_effect = reply
            entry = choreography.Entry(id='swords-1', set='runway', level=3, assertions=OUTCOME,
                                       pre=['adaptqa demo walkin bz -4 0 -17 minecraft:zombie', 'say ready'], beats=[],
                                       expect_sound=None, expect_particle=None, max_ticks=100, camera=None)
            with self.assertRaisesRegex(RuntimeError, 'swords-1 setup failed for adaptqa demo walkin.*No standable spot'):
                record_phase.prepare_take(studio, entry, 'swords')
            self.assertNotIn(mock.call('say ready'), studio.rcon.command.call_args_list)

    def test_a_claim_that_is_already_at_its_level_counts_as_accepted(self) -> None:
        self.prepare_with_replies('\u00a77[\u00a74Adapt\u00a77] \u00a7x\u00a70\u00a70\u00a7f\u00a7f\u00a70\u00a70No change: golem-runic-augments is already at level 5.')

    def test_a_refused_prerequisite_claim_fails_the_take_preparation(self) -> None:
        with self.assertRaisesRegex(RuntimeError, r'claim of golem-runic-augments at level 5 was refused: \[Adapt\] Magic_Psycho needs Animus Binding Lv 2'):
            self.prepare_with_replies(CLAIM_ERROR + 'Magic_Psycho needs Animus Binding Lv 2 before learning golem-runic-augments.')

    def test_any_other_refusal_fails_the_take_preparation_with_the_server_reply(self) -> None:
        with self.assertRaisesRegex(RuntimeError, r'was refused: \[Adapt\] The golemancy skill line is unavailable for Magic_Psycho\.'):
            self.prepare_with_replies(CLAIM_ERROR + 'The golemancy skill line is unavailable for Magic_Psycho.')

    def test_a_refusal_in_another_language_still_fails_the_take_preparation(self) -> None:
        with self.assertRaisesRegex(RuntimeError, r'was refused: \[Adapt\] Magic_Psycho braucht Animus Binding Stufe 2'):
            self.prepare_with_replies(CLAIM_ERROR + 'Magic_Psycho braucht Animus Binding Stufe 2, bevor golem-runic-augments gelernt wird.')

    def test_a_reply_without_any_color_fails_the_take_preparation(self) -> None:
        with self.assertRaisesRegex(RuntimeError, 'was refused: ADAPT_QA DEMO OK'):
            self.prepare_with_replies('ADAPT_QA DEMO OK')

    def cleared_take(self, cleared: int, refunds: int, probes: list[str], clock: list[float] | None = None) -> list[str]:
        with tempfile.TemporaryDirectory() as tmp:
            studio = FakeStudio()
            studio.cleared = cleared
            studio.refunds = refunds
            log: list[str] = []
            pending: list[str] = list(probes)

            def sent(text: str) -> str:
                log.append('rcon:' + text)
                if text.startswith('adaptqa demo probe'):
                    return pending.pop(0) if len(pending) > 1 else pending[0]
                return studio.reply(text)

            studio.rcon.command.side_effect = sent
            ticks: list[float] = clock if clock is not None else [0.0]

            def monotonic() -> float:
                ticks[0] += 1.0
                return ticks[0]

            with mock.patch.object(record_phase.time, 'monotonic', side_effect=monotonic):
                prepare(studio, self.entry(), 'agility')
        return log

    def test_cleared_golem_state_is_polled_until_the_refunds_arrive_before_the_actor_is_reset(self) -> None:
        log = self.cleared_take(3, 2, [probe_reply(0, 0), probe_reply(1, 0), probe_reply(2, 0)])
        probes: list[int] = [index for index, line in enumerate(log) if line.startswith('rcon:adaptqa demo probe')]
        self.assertEqual(len(probes), 3)
        self.assertLess(log.index('rcon:adaptqa demo set wall meadow'), probes[0])
        self.assertLess(probes[-1], log.index('rcon:adaptqa demo actor Magic_Psycho'))

    def test_cleared_golem_state_waits_for_loaded_golems_to_leave_the_registry(self) -> None:
        log = self.cleared_take(1, 0, [probe_reply(0, 1), probe_reply(0, 0)])
        self.assertEqual(sum(line.startswith('rcon:adaptqa demo probe') for line in log), 2)

    def test_the_probe_reply_shape_matches_the_fixture_format(self) -> None:
        reply: str = 'ADAPT_QA DEMO PROBE refunds=2 golems=1 | golem COPPER WORK cores=[GATHERER] at=-1279.4,56.0,5116.9 dormant=false | levels golem-animus-binding=5'
        counts = record_phase.PROBE_COUNTS.search(reply)
        self.assertEqual((int(counts.group(1)), int(counts.group(2))), (2, 1))
        self.assertEqual(probe_reply(2, 1)[:len('ADAPT_QA DEMO PROBE refunds=2 golems=1 | golem COPPER WORK')], reply[:len('ADAPT_QA DEMO PROBE refunds=2 golems=1 | golem COPPER WORK')])

    def test_a_set_that_cleared_nothing_does_not_probe(self) -> None:
        log = self.cleared_take(0, 0, [probe_reply(0, 0)])
        self.assertFalse(any(line.startswith('rcon:adaptqa demo probe') for line in log))

    def test_the_settle_poll_gives_up_after_its_timeout_and_the_take_goes_on(self) -> None:
        log = self.cleared_take(2, 2, [probe_reply(0, 0)])
        probes: int = sum(line.startswith('rcon:adaptqa demo probe') for line in log)
        self.assertGreaterEqual(probes, int(record_phase.CLEAR_TIMEOUT_SECONDS))
        self.assertIn('rcon:adaptqa demo actor Magic_Psycho', log)

    def test_keyboard_interrupt_aborts_the_batch(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            studio = FakeStudio()
            studio.rcon.command.side_effect = KeyboardInterrupt
            with self.assertRaises(KeyboardInterrupt):
                prepare(studio, self.entry(), 'agility')

    def test_set_reply_keeps_the_follow_flag(self) -> None:
        reply: str = ('ADAPT_QA DEMO SET runway {"actor":{"x":0.5,"y":64.0,"z":0.5,"yaw":180.0,"pitch":0.0},'
                      '"camera":{"x":3.0,"y":1.2,"z":4.5,"yaw":-33.7,"pitch":12.5,"follow":true}}')
        camera: dict = record_phase.parse_set_reply(reply)['camera']
        self.assertIs(camera['follow'], True)
        self.assertEqual(camera['z'], 4.5)

class SiteTakeTest(unittest.TestCase):
    def entry(self, **changes: object) -> choreography.Entry:
        base: choreography.Entry = choreography.Entry(id='adapt:agility/wall_jump', set='wall', level=5, assertions=OUTCOME, pre=[], beats=[],
                                                      expect_sound=None, expect_particle=None, max_ticks=100, camera=None)
        return dataclasses.replace(base, **changes)

    def sent(self, studio: FakeStudio) -> list[str]:
        return [call.args[0] for call in studio.rcon.command.call_args_list]

    def test_the_set_names_the_site_its_viewpoint_and_the_entry_key(self) -> None:
        studio: FakeStudio = FakeStudio()
        studio.key = 'sheets/agility.json#adapt:agility/wall_jump'
        prepare(studio, self.entry(view='ledge'), 'agility')
        self.assertIn('adaptqa demo set wall meadow view=ledge key=sheets/agility.json#adapt:agility/wall_jump', self.sent(studio))

    def test_the_origin_and_world_come_from_the_set_reply(self) -> None:
        studio: FakeStudio = FakeStudio()
        prepare(studio, self.entry(start=(1.0, 0.0, 2.0, 90.0, 0.0)), 'agility')
        self.assertEqual((studio.origin, studio.world), ((100.0, 64.0, -20.0), 'minecraft:overworld'))
        self.assertIn('execute in minecraft:overworld run tp Magic_Psycho 101.0 64 -18.0 90 0', self.sent(studio))

    def test_city_site_uses_verified_actor_block_for_the_placed_table(self) -> None:
        studio = FakeStudio()
        command = 'adaptqa demo ruin-interior {actor}'
        reply = ('ADAPT_QA DEMO RUIN_INTERIOR world=minecraft:overworld uuid=abc seed=123 '
                 'structure=minecraft:ancient_city found=-758,-31,383 bounds=box '
                 'actor=-753,-22,383 grindstoneChunk=-48,23 grindstoneReference=true')
        studio.rcon.command.side_effect = lambda text: reply if 'ruin-interior' in text else studio.reply(text)
        info = record_phase.prepare_take(studio, self.entry(pre=[command]), 'enchanting')
        self.assertEqual(studio.origin, (-753, -22, 383))
        self.assertEqual(tuple(info['origin'][key] for key in ('x', 'y', 'z')), studio.origin)
        for reply in (reply.replace('Reference=true', 'Reference=false'), 'ADAPT_QA DEMO RUIN_INTERIOR status=unbound'):
            with self.assertRaises(record_phase.SetupFailed):
                record_phase.prepare_take(studio, self.entry(pre=[command]), 'enchanting')

    def test_village_route_moves_the_world_anchor_for_both_cameras(self) -> None:
        studio = FakeStudio()
        command = 'adaptqa demo village-approach {actor}'
        reply = 'ADAPT_QA DEMO VILLAGE_APPROACH structure=minecraft:village_plains origin=1869,67,2589'
        studio.rcon.command.side_effect = lambda text: reply if 'village-approach' in text else studio.reply(text)
        info = record_phase.prepare_take(studio, self.entry(pre=[command]), 'discovery')
        self.assertEqual(studio.origin, (1869, 67, 2589))
        self.assertEqual(info['origin']['z'], 2589)
        studio.rcon.command.side_effect = studio.reply
        with self.assertRaises(record_phase.SetupFailed):
            record_phase.prepare_take(studio, self.entry(pre=[command]), 'discovery')

    def test_own_preference_follows_claim_and_is_absent_on_the_unlearned_control(self) -> None:
        pref = 'adaptqa demo preference {actor} adapt:agility/wall_jump enabled ON'
        for learned in (True, False):
            studio = FakeStudio()
            record_phase.prepare_take(studio, self.entry(grants=[pref], claim=learned), 'agility')
            calls = self.sent(studio)
            actual = pref.replace('{actor}', studio.actor)
            self.assertEqual(actual in calls, learned)
            if learned:
                self.assertLess(next(i for i, c in enumerate(calls) if c.startswith('adapt set adaptation')), calls.index(actual))

    def test_a_day_take_in_clear_weather_sends_no_time_or_weather(self) -> None:
        studio: FakeStudio = FakeStudio()
        prepare(studio, self.entry(), 'agility')
        self.assertFalse([text for text in self.sent(studio) if ' time set ' in text or ' weather ' in text])

    def test_night_and_weather_follow_the_set_in_the_site_world(self) -> None:
        studio: FakeStudio = FakeStudio()
        studio.night_time = 18000
        prepare(studio, self.entry(time='night', weather='rain'), 'agility')
        sent: list[str] = self.sent(studio)
        at: int = sent.index('adaptqa demo set wall meadow')
        self.assertEqual(sent[at + 1:at + 3], ['execute in minecraft:overworld run time set 18000', 'execute in minecraft:overworld run weather rain'])

    def test_a_night_take_on_a_site_without_night_is_refused(self) -> None:
        with self.assertRaisesRegex(ValueError, 'night take on a site without night'):
            prepare(FakeStudio(), self.entry(time='night'), 'agility')

    def test_a_dirty_site_raises_site_dirty_for_a_new_stage(self) -> None:
        studio: FakeStudio = FakeStudio()
        reply = studio.reply
        studio.rcon.command.side_effect = lambda text: ('ADAPT_QA ERROR site dirty meadow: 3 blocks differ' if text.startswith('adaptqa demo set') else reply(text))
        with self.assertRaisesRegex(record_phase.SiteDirty, 'site dirty meadow'):
            prepare(studio, self.entry(), 'agility')

    def test_a_showcase_clip_claims_its_prerequisites_but_no_adaptation_of_its_own(self) -> None:
        studio: FakeStudio = FakeStudio()
        prepare(studio, self.entry(prerequisites=(choreography.Prerequisite(skill='golemancy', name='golem-animus-binding', level=5),),
                                   showcase=choreography.Showcase(title='Plinth ritual', heading='Animus Plinth')), 'golemancy')
        claims: list[str] = [text for text in self.sent(studio) if text.startswith('adapt set adaptation')]
        self.assertEqual(claims, ['adapt set adaptation golemancy:golem-animus-binding 5 force=true player=Magic_Psycho'])

    def test_an_entry_that_does_not_claim_sends_no_claim_for_itself(self) -> None:
        studio: FakeStudio = FakeStudio()
        prepare(studio, self.entry(claim=False, prerequisites=(choreography.Prerequisite(skill='agility', name='adapt:agility/kip_up', level=3),)), 'agility')
        claims: list[str] = [text for text in self.sent(studio) if text.startswith('adapt set adaptation')]
        self.assertEqual(claims, ['adapt set adaptation adapt:agility/kip_up 3 force=true player=Magic_Psycho'])


class FakeOpponent:
    def __init__(self, log: list[str]) -> None:
        self.log: list[str] = log
        self.bridge: mock.MagicMock = mock.MagicMock()
        self.bridge.state.return_value = {'ticks': 5000, 'position': {'x': 0.5, 'y': 64.0, 'z': 3.5}}
        self.bridge.command.side_effect = self.command

    def command(self, operation: str, **values: object) -> dict:
        self.log.append('opponent:' + operation)
        return self.bridge.state()


class OpponentTakeTest(unittest.TestCase):
    def setUp(self) -> None:
        for patcher in (mock.patch.object(record_phase.time, 'sleep'), mock.patch('sys.stdout', new_callable=io.StringIO)):
            patcher.start()
            self.addCleanup(patcher.stop)

    def entry(self, opponent: bool) -> choreography.Entry:
        beats: list[dict] = [{'verb': 'press', 'hold': ['forward'], 'ticks': 6, 'actor': 'opponent'}, {'verb': 'click', 'key': 'attack', 'actor': 'opponent'},
                             {'verb': 'keys', 'hold': ['jump'], 'ticks': 5}] if opponent else [{'verb': 'wait', 'ticks': 2}]
        return choreography.Entry(id='agility-kip-up', set='arena', level=4, assertions=OUTCOME, pre=['give {opponent} minecraft:stick 1'] if opponent else [], beats=beats,
                                  expect_sound='minecraft:block.ladder.step', expect_particle=None, max_ticks=100, camera=None, opponent=opponent,
                                  prelude=[{'verb': 'lookAt', 'offset': [0.5, 1.2, 0.5], 'actor': 'opponent'}] if opponent else [])

    def prepare(self, entry: choreography.Entry, opponent_running: bool) -> tuple[str | None, list[str], list[str]]:
        log: list[str] = []
        with tempfile.TemporaryDirectory() as tmp:
            studio = FakeStudio()
            if opponent_running:
                studio.opponent_bridge = FakeOpponent(log).bridge
            failure: str | None = None
            try:
                prepare(studio, entry, 'agility')
            except RuntimeError as error:
                failure = str(error)
        return failure, [untokened(call.args[0]) for call in studio.rcon.command.call_args_list], log

    def test_opponent_entry_places_equips_and_syncs_the_opponent(self) -> None:
        failure, sent, _ = self.prepare(self.entry(True), opponent_running=True)
        self.assertIsNone(failure)
        self.assertEqual(sent, ['adaptqa proof reset Magic_Psycho', 'adaptqa proof reset AQAOpponent', 'adaptqa demo set arena meadow', 'adaptqa demo actor Magic_Psycho',
                                'adaptqa demo actor AQAOpponent opponent', 'adaptqa demo sparring', 'adaptqa demo reset-probes Magic_Psycho',
                                'adaptqa demo reset-probes AQAOpponent',
                                'adapt set adaptation agility:agility-kip-up 4 force=true player=Magic_Psycho', 'give AQAOpponent minecraft:stick 1',
                                'adaptqa demo sync Magic_Psycho', 'adaptqa demo sync AQAOpponent'])

    def test_entry_without_opponent_parks_the_running_opponent(self) -> None:
        failure, sent, log = self.prepare(self.entry(False), opponent_running=True)
        self.assertIsNone(failure)
        self.assertEqual(sent[:5], ['adaptqa proof reset Magic_Psycho', 'adaptqa demo set arena meadow', 'adaptqa demo actor Magic_Psycho', 'adaptqa demo park AQAOpponent',
                                    'adaptqa demo sparring'])
        self.assertNotIn('adaptqa demo sync AQAOpponent', sent)
        self.assertEqual(log, [])

    def test_entry_without_opponent_leaves_an_absent_opponent_alone(self) -> None:
        failure, sent, _ = self.prepare(self.entry(False), opponent_running=False)
        self.assertIsNone(failure)
        self.assertFalse([command for command in sent if 'AQAOpponent' in command])

    def test_opponent_entry_without_the_opponent_client_fails_before_the_set(self) -> None:
        failure, sent, _ = self.prepare(self.entry(True), opponent_running=False)
        self.assertEqual(failure, 'agility-kip-up needs the opponent client, but it is not running')
        self.assertEqual(sent, [])


class RecordPhaseRedesignTest(unittest.TestCase):
    def setUp(self) -> None:
        for patcher in (mock.patch.object(record_phase.time, 'sleep'), mock.patch('sys.stdout', new_callable=io.StringIO)):
            patcher.start()
            self.addCleanup(patcher.stop)

    def entry(self, **changes: object) -> choreography.Entry:
        base: choreography.Entry = choreography.Entry(id='adapt:agility/wall_jump', set='wall', level=5, assertions=OUTCOME, pre=[], beats=[{'verb': 'wait', 'ticks': 2}],
                                                      expect_sound='minecraft:block.ladder.step', expect_particle='block', max_ticks=100, camera=None)
        return dataclasses.replace(base, **changes)

    def record(self, entry: choreography.Entry, answers: dict[str, str] | None = None) -> FakeStudio:
        with tempfile.TemporaryDirectory() as tmp:
            studio: FakeStudio = FakeStudio()
            reply = studio.reply
            studio.rcon.command.side_effect = lambda text: next((answer for prefix, answer in (answers or {}).items() if text.startswith(prefix)), None) or reply(text)
            prepare(studio, entry, 'agility')
        return studio

    def sent(self, studio: FakeStudio) -> list[str]:
        return [call.args[0] for call in studio.rcon.command.call_args_list]

    def test_a_namespaced_id_is_claimed_as_it_is(self) -> None:
        rcon: mock.MagicMock = mock.MagicMock(**{'command.return_value': CLAIM_OK})
        record_phase.claim(rcon, 'Magic_Psycho', 'agility', 'adapt:agility/wall_jump', 5)
        rcon.command.assert_called_once_with('adapt set adaptation adapt:agility/wall_jump 5 force=true player=Magic_Psycho')

    def test_a_plain_name_is_prefixed_with_its_skill(self) -> None:
        rcon: mock.MagicMock = mock.MagicMock(**{'command.return_value': CLAIM_OK})
        record_phase.claim(rcon, 'Magic_Psycho', 'agility', 'wall-jump', 5)
        rcon.command.assert_called_once_with('adapt set adaptation agility:wall-jump 5 force=true player=Magic_Psycho')

    def test_the_set_reply_without_the_success_colour_is_accepted(self) -> None:
        for reply in ('Set Steve adapt:agility/wall_jump to level 5.', '\u00a77[Adapt] \u00a7aSet Steve adapt:agility/wall_jump to level 12'):
            with self.subTest(reply=reply):
                record_phase.claim(mock.MagicMock(**{'command.return_value': reply}), 'Steve', 'agility', 'adapt:agility/wall_jump', 5)

    def test_a_reply_that_is_neither_accepted_form_is_refused(self) -> None:
        with self.assertRaisesRegex(RuntimeError, 'claim of adapt:agility/wall_jump at level 5 was refused: Unknown adaptation'):
            record_phase.claim(mock.MagicMock(**{'command.return_value': 'Unknown adaptation'}), 'Steve', 'agility', 'adapt:agility/wall_jump', 5)

    def test_grants_run_after_the_clear_and_before_prerequisites_and_the_claim(self) -> None:
        entry: choreography.Entry = self.entry(grants=('give {actor} stick 1', 'xp add {actor} 5 levels'), pre=['say ready'],
                                               prerequisites=(choreography.Prerequisite(skill='agility', name='adapt:agility/kip_up', level=3),))
        studio = self.record(entry)
        sent: list[str] = self.sent(studio)
        clear: int = reset_index(sent, 'Magic_Psycho')
        first: int = sent.index('give Magic_Psycho stick 1')
        second: int = sent.index('xp add Magic_Psycho 5 levels')
        prerequisite: int = sent.index('adapt set adaptation adapt:agility/kip_up 3 force=true player=Magic_Psycho')
        claim: int = sent.index('adapt set adaptation adapt:agility/wall_jump 5 force=true player=Magic_Psycho')
        self.assertEqual([clear < first, first < second, second < prerequisite, prerequisite < claim, claim < sent.index('say ready')], [True] * 5)

class PreSettleTest(unittest.TestCase):
    def test_a_masterwork_grant_waits_out_its_reveal(self) -> None:
        plain: choreography.Entry = choreography.Entry(id='x', set='arena', level=1, pre=[], beats=[], expect_sound=None, expect_particle=None,
                                                       max_ticks=40, camera=None)
        granted: choreography.Entry = dataclasses.replace(plain, grants=('adaptqa proof masterwork {actor} axes on mw',))
        self.assertEqual(record_phase.pre_settle(plain), record_phase.PRE_SETTLE_TICKS)
        self.assertEqual(record_phase.pre_settle(granted), record_phase.MASTERWORK_SETTLE_TICKS)



class StartPoseTest(unittest.TestCase):
    def test_start_pose_places_the_actor_relative_to_the_site_origin_in_its_world(self) -> None:
        self.assertEqual(record_phase.start_pose((500.0, -38.0, 500.0), 'minecraft:the_nether', 'Magic_Psycho', (2.5, 0.0, -4.0, 90.0, 10.0)),
                         'execute in minecraft:the_nether run tp Magic_Psycho 502.5 -38 496.0 90 10')

    def test_integer_site_offsets_do_not_shift_the_brewing_stand_setup(self) -> None:
        command = record_phase.start_pose((1282, 68, 2212), 'minecraft:overworld', 'Magic_Psycho', (0.5, 0, 3, 172, 12))
        self.assertEqual(command, 'execute in minecraft:overworld run tp Magic_Psycho 1282.5 68 2215.0 172 12')
        self.assertEqual(float(command.split()[-3]) - 3.5, 2211.5)

    def test_entry_start_and_settle_are_checked(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root: Path = Path(tmp)
            folder: Path = root / 'bukkit' / 'src' / 'test' / 'demo' / 'sheets'
            folder.mkdir(parents=True)
            (folder / 'x.json').write_text(json.dumps({'x-one': {
                'set': 'arena', 'expect': {'visual': 'moves'}, 'beats': [{'verb': 'wait', 'ticks': 5}], 'start': [0, 0, 1], 'settle': 900}}))
            problems: list[str] = choreography.entry_field_problems(choreography.load_skill(root, 'x').entries['x-one'])
            self.assertTrue(any('settle' in problem for problem in problems), problems)
            self.assertTrue(any('start' in problem for problem in problems), problems)



if __name__ == '__main__':
    unittest.main()


class ProofConsole:
    """Answers `adaptqa proof` like the fixture: a skill line that `adapt add xp` tops up, and a reset."""

    def __init__(self, held: float = 0.0, late: Path | None = None) -> None:
        self.held: float = held
        self.sent: list[str] = []
        self.late: Path | None = late
        self.stage: mock.MagicMock = mock.MagicMock()
        self.stage.server = late

    def answer(self, token: str, value: dict) -> str:
        line: str = 'ADAPT_QA PROOF ' + token + ' 0 1 ' + json.dumps(value)
        if self.late is None:
            return line
        log: Path = self.late / 'logs' / 'latest.log'
        log.parent.mkdir(parents=True, exist_ok=True)
        with log.open('a') as handle:
            handle.write('[12:00:00 INFO]: ' + line + '\n')
        return ''

    def command(self, text: str) -> str:
        self.sent.append(text)
        words: list[str] = text.split()
        if text.startswith('adaptqa proof skill'):
            self.held = {4: 1000.0, 5: 1600.0}[int(words[5])]
            return self.answer(words[-1], {'xp': self.held})
        if text.startswith('adaptqa proof probe'):
            return self.answer(words[-1], {'skills': {'agility': {'xp': self.held, 'pooledXp': 0.0}}})
        if text.startswith('adaptqa proof reset'):
            return self.answer(words[-1], {'ok': True})
        if text.startswith('adapt add xp'):
            self.held += float(words[4])
            return 'ok'
        return ''


class ProofStagingTest(unittest.TestCase):
    def test_stage_level_holds_the_skill_just_under_the_rank_with_an_administrative_award(self) -> None:
        console: ProofConsole = ProofConsole()
        result: dict = record_phase.stage_level(console, 'Magic_Psycho', {'skill': 'adapt:agility', 'level': 5, 'short': 12.0})
        self.assertEqual(result, {'skill': 'adapt:agility', 'level': 5, 'threshold': 1600.0, 'xp': 1588.0})
        self.assertIn('adapt add xp adapt:agility 588.0000 player=Magic_Psycho', console.sent)

    def test_stage_level_refuses_a_line_that_did_not_take_the_award(self) -> None:
        console: ProofConsole = ProofConsole()
        original = console.command
        console.command = lambda text: 'ok' if text.startswith('adapt add xp') else original(text)
        with self.assertRaisesRegex(RuntimeError, 'holds 1000 xp, not just under the 1600 of level 5'):
            record_phase.stage_level(console, 'Magic_Psycho', {'skill': 'adapt:agility', 'level': 5, 'short': 12.0})

    def test_a_proof_reply_that_comes_after_the_rcon_answer_is_read_from_the_server_log(self) -> None:
        with tempfile.TemporaryDirectory() as tmp, mock.patch.object(record_phase.time, 'sleep'):
            console: ProofConsole = ProofConsole(late=Path(tmp))
            self.assertEqual(record_phase.reset_player(console, 'Magic_Psycho'), {'ok': True})

    def test_a_reset_that_does_not_finish_fails_the_take(self) -> None:
        console: mock.MagicMock = mock.MagicMock()
        console.command.side_effect = lambda text: 'ADAPT_QA PROOF ' + text.split()[-1] + ' 0 1 {"ok":false,"failed":"golems"}'
        with self.assertRaisesRegex(RuntimeError, 'reset of Magic_Psycho did not finish.*golems'):
            record_phase.reset_player(console, 'Magic_Psycho')

    def test_a_refused_proof_command_names_the_fixture_error(self) -> None:
        console: mock.MagicMock = mock.MagicMock()
        console.command.side_effect = lambda text: 'ADAPT_QA ERROR proof reset ' + text.split()[-1] + ': no such player'
        with self.assertRaisesRegex(RuntimeError, 'adaptqa proof reset Magic_Psycho: no such player'):
            record_phase.reset_player(console, 'Magic_Psycho')

    def test_a_level_up_entry_is_staged_after_its_pre_commands(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            studio: FakeStudio = FakeStudio()
            console: ProofConsole = ProofConsole()
            fallback = studio.reply
            studio.rcon.command.side_effect = lambda text: console.command(text) if text.startswith(('adaptqa proof', 'adapt add xp')) else fallback(text)
            entry: choreography.Entry = choreography.Entry(id='agility-wall-jump', set='wall', level=5, assertions=OUTCOME, pre=['say ready'], beats=[],
                                                           expect_sound=None, expect_particle=None, max_ticks=100, camera=None,
                                                           level_up={'skill': 'adapt:agility', 'level': 5, 'short': 4.0})
            info: dict = record_phase.prepare_take(studio, entry, 'agility')
        sent: list[str] = [call.args[0] for call in studio.rcon.command.call_args_list]
        self.assertLess(sent.index('say ready'), next(index for index, text in enumerate(sent) if text.startswith('adaptqa proof skill')))
        self.assertEqual(info['levelUp']['xp'], 1596.0)
