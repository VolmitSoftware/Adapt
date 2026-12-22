import dataclasses
import hashlib
import json
import sys
import tempfile
import unittest
from dataclasses import dataclass, field
from pathlib import Path
from unittest import mock

ROOT = Path(__file__).resolve().parents[5]
sys.path.insert(0, str(ROOT / 'bukkit' / 'src' / 'test' / 'demo'))
sys.path.insert(0, str(Path(__file__).resolve().parent))
import beats
import skin_fixtures
from recorder import jobs, take

ABILITY = jobs.Job('abilities-agility-architect-1', 'ability', 'agility', 'architect-1', 'actor', 'modded', (),
                   'scenarios/abilities/agility.json', 'ability:agility-architect:1', 'road', None)
OBSERVED = jobs.Job('base-axes-side-observer', 'base', 'axes', 'adapt:axe/side', 'observer', 'modded', ('observer',),
                    'sheets/axes.json', 'base:adapt:axe/side', 'forest', None)
LEARN = 'adaptqa demo learn {actor} adapt:mutated/agility/adapt/architect/first 3'
BODY = {'set': 'runway', 'grants': ['adapt set skill agility 30 player={actor}', LEARN,
                                    'adaptqa demo learn {actor} adapt:mutated/agility/adapt/architect/first2 3'],
        'assert': [{'probe': 'command', 'text': 'bridge built', 'command': 'x', 'op': 'became', 'value': '1', 'control': True},
                   {'probe': 'command', 'text': 'fired at trigger', 'command': 'y', 'op': 'became', 'value': '1', 'at': 'trigger'}],
        'beats': [{'verb': 'mark', 'name': 'trigger'}], 'control': {'expect': 'absent'}}


@dataclass
class Verdict:
    ok: bool
    lines: tuple = ()
    reasons: list = field(default_factory=list)
    results: tuple = ()


def lane_state(player: str, *seen: str) -> dict:
    own: dict = skin_fixtures.player(player) if player in skin_fixtures.TEXTURES else {'connected': True, 'name': player, 'skinLoaded': False, 'bobView': True}
    return {'player': own, 'players': skin_fixtures.rows(*seen)}


class Lane:
    def __init__(self, name: str, state: dict):
        self.build = {'jars': {'mod': '/jars/' + name + '.jar'}, 'sha256': {'mod': name + '-sha'}}
        self.client = mock.Mock(name=name)
        self.client.send.side_effect = lambda operation, **fields: state if operation == 'state' else {}
        self.pictures: list[tuple[float, bool]] = []

    def picture(self, gamma: float, hud: bool) -> None:
        self.pictures.append((gamma, hud))


class FakeTake:
    """Stands in for hidden_capture.HiddenTake and plays back scripted reports the way its record() shapes them."""

    def __init__(self, reports: list[dict]):
        self.reports = reports
        self.calls: list[tuple] = []

    def record(self, entry, skill, folder, attempt=1, take_id=None, control=False):
        self.calls.append((entry, skill, folder, attempt))
        folder.mkdir(parents=True)
        scripted = self.reports.pop(0)
        if isinstance(scripted, Exception):
            raise scripted
        if control:
            # A control take is not filmed: no clip, no pace, no trails.
            unfilmed: dict = {key: value for key, value in scripted.items() if key not in ('pace', 'trail', 'frameTrail')}
            return dict(unfilmed, control=True, seed=beats.human_seed(take_id or entry.id, attempt), attempt=attempt, ticks=200)
        clip = folder / 'take.mp4'
        clip.write_bytes(b'clip' + folder.name.encode())
        return dict(scripted, path=str(clip), seed=beats.human_seed(take_id or entry.id, attempt), attempt=attempt,
                    frames=600, ticks=200, dropped=0, repeats=[], fps=60, width=1920, height=1080)


def report(passed: bool = True, truncated: bool = False) -> dict:
    return {'id': 'x', 'passed': passed, 'truncated': truncated,
            'assertions': [{'line': ('PASS ' if passed else 'FAIL ') + 'bridge built: 0 -> 1', 'ok': passed, 'op': 'became',
                            'before': '0', 'after': '1', 'control': True},
                           {'line': 'PASS fired at trigger', 'ok': True, 'op': 'became', 'before': '0', 'after': None, 'at': 'trigger'}],
            'readings': (['0', take.assertions.MISSING], [' 1 ' + 'x' * 300, take.assertions.UNREAD]),
            'marks': {'trigger': 12}, 'trail': [[0, 0, 0, 0, 0, 0, True, False, False]], 'frameTrail': []}


class TakeTest(unittest.TestCase):
    def setUp(self) -> None:
        self.folder = tempfile.TemporaryDirectory()
        self.out = Path(self.folder.name)
        skin_fixtures.install(self, self.out / 'skins')
        self.lanes = take.Lanes(Lane('actor', lane_state('Magic_Psycho', 'Magic_Psycho')), Lane('observer', lane_state('AQAWatch', 'Magic_Psycho')))
        self.stage = mock.Mock()
        self.realism_failures: list[list[str]] = []
        self.clip_failures: list[list[str]] = []
        self.control = Verdict(True, ('PASS control: bridge built absent',))
        self.judged: list[tuple] = []
        self.verified: list[tuple] = []
        self.trail_ticks: list[dict] = []
        self.controlled: list[tuple] = []

        def judge(metrics, entry, population='', actor=None):
            self.judged.append((metrics, entry, population))
            return self.realism_failures.pop(0) if self.realism_failures else []

        def verify(path, ticks, marks, capture, static=False, screens=None, walking=None, menu=None, cursor=None, calm=True, frames=None,
                   observer=False):
            self.verified.append((path, ticks, marks, capture, static))
            self.trail_ticks.append({'screens': screens, 'walking': walking, 'menu': menu, 'cursor': cursor, 'calm': calm, 'frames': frames,
                                     'observer': observer})
            return Verdict(True, reasons=self.clip_failures.pop(0) if self.clip_failures else [])

        def control_verdict(checks, before, after):
            self.controlled.append((checks, before, after))
            return self.control

        self.patches = [
            mock.patch.object(take.realism, 'view_metrics', side_effect=lambda trail, marks, projections=None: {'peak_speed': 9.0}),
            mock.patch.object(take.realism, 'judge', side_effect=judge),
            mock.patch.object(take.media_verify, 'verify', side_effect=verify),
            mock.patch.object(take.assertions, 'control_verdict', side_effect=control_verdict),
            mock.patch.object(take.encode, 'final', side_effect=lambda source, target: target.write_bytes(source.read_bytes())),
            mock.patch.object(take, 'provenance', return_value={'commit': 'abc', 'dirty': False, 'sha256': {}}),
            mock.patch.object(take.jobs, 'body', side_effect=lambda job: json.loads(json.dumps(BODY))),
        ]
        for patch in self.patches:
            patch.start()

    def tearDown(self) -> None:
        for patch in reversed(self.patches):
            patch.stop()
        self.folder.cleanup()

    def run_take(self, job: jobs.Job, reports: list[dict], single_pass: bool = False) -> tuple[dict, FakeTake]:
        fake = FakeTake(reports)
        with mock.patch.object(take.hidden_capture, 'HiddenTake', return_value=fake) as built, \
                mock.patch.object(take, 'host_settle') as settled:
            result = take.record(job, self.lanes, self.stage, self.out, single_pass=single_pass)
        self.built = built
        self.settled = settled
        return result, fake

    def test_the_control_take_needs_no_clip_and_its_missing_pace_is_not_a_slow_take(self) -> None:
        result, fake = self.run_take(ABILITY, [dict(report(), pace=0.5), report()])
        self.assertEqual((result['passed'], result['attempt'], result['control']), (True, 1, ['PASS control: bridge built absent']))
        self.assertEqual([call[2].name for call in fake.calls], ['control', 'attempt-1'])
        self.assertEqual([Path(path).parent.name for path, *_ in self.verified], ['attempt-1'])
        self.assertEqual(list((self.out / ABILITY.id / 'control').iterdir()), [])

    def test_first_attempt_passes_after_the_control_and_writes_the_receipt(self) -> None:
        result, fake = self.run_take(ABILITY, [report(), report()])
        self.assertEqual((result['passed'], result['attempt'], result['seed']), (True, 1, beats.human_seed(ABILITY.id, 1)))
        self.assertEqual(result['control'], ['PASS control: bridge built absent'])
        control_entry, _, control_folder, control_attempt = fake.calls[0]
        self.assertEqual((control_folder.name, control_attempt), ('control', 0))
        self.assertNotIn(LEARN, control_entry.grants)
        self.assertEqual(len(control_entry.grants), 2)
        self.assertIn(LEARN, fake.calls[1][0].grants)
        self.assertEqual(fake.calls[1][3], 1)
        final = self.out / ABILITY.id / (ABILITY.id + '.mp4')
        self.assertEqual(result['clip']['sha256'], hashlib.sha256(final.read_bytes()).hexdigest())
        self.assertEqual(result['clip']['bytes'], final.stat().st_size)
        self.assertEqual((result['clip']['fps'], result['clip']['frames'], result['clip']['dropped']), (60, 600, 0))
        self.assertEqual(json.loads((self.out / ABILITY.id / 'receipt.json').read_text()), result)
        for key in ('id', 'gameplay_id', 'attempt', 'seed', 'passed', 'assertions', 'control', 'marks', 'realism', 'clip', 'build', 'view', 'camera'):
            self.assertIn(key, result)
        self.assertEqual(result['realism'], {'peak_speed': 9.0})
        # The motion evidence travels with the job receipt, so a reviewer or a recheck reads it without the attempt folder.
        self.assertEqual((result['trail'], result['frameTrail']), ([[0, 0, 0, 0, 0, 0, True, False, False]], []))

    def test_control_is_judged_on_the_raw_readings(self) -> None:
        self.run_take(ABILITY, [report(), report()])
        checks, before, after = self.controlled[0]
        self.assertEqual(len(checks), 2)
        self.assertEqual(before[0], '0')
        self.assertIs(before[1], take.assertions.MISSING)
        self.assertEqual(after[0], ' 1 ' + 'x' * 300)
        self.assertIs(after[1], take.assertions.UNREAD)

    def test_gates_get_the_raw_entry_population_and_capture(self) -> None:
        self.run_take(ABILITY, [report(), report()])
        metrics, entry, population = self.judged[0]
        self.assertEqual((entry['control'], population), ({'expect': 'absent'}, 'ability'))
        path, ticks, marks, capture, static = self.verified[0]
        self.assertEqual((path.name, ticks, marks, static), ('take.mp4', 200, {'trigger': 12}, False))
        self.assertEqual(capture, {'path': str(path), 'frames': 600, 'ticks': 200, 'dropped': 0, 'repeats': [], 'fps': 60, 'width': 1920, 'height': 1080})

    def test_the_clip_gate_gets_the_per_frame_trail(self) -> None:
        rows: list[list[float]] = [[0, 0.0, 10.0, 5.0, 0.0, 0.0], [0, 1 / 3, 10.2, 5.0, 0.0, 0.0]]
        self.run_take(ABILITY, [report(), dict(report(), frameTrail=rows)])
        self.assertEqual(self.trail_ticks[-1]['frames'], rows)

    def test_the_clip_gate_gets_walking_menu_and_pointer_ticks_from_the_trail(self) -> None:
        trail: list[list[object]] = [[50, 0.0, 0.0, 0.0, 0.0, 0.0, True, False, False, '', 0.0, 0.0],
                                     [51, 0.2, 0.0, 0.0, 0.1, 0.0, True, False, False, '', 0.0, 0.0],
                                     [52, 0.4, 0.0, 0.0, 3.0, 0.0, True, False, False, '', 0.0, 0.0],
                                     [53, 0.4, 0.0, 0.0, 3.0, 0.0, True, False, True, 'menu', 0.0, 0.0],
                                     [54, 0.4, 0.0, 0.0, 3.0, 0.0, True, False, True, 'menu', 5.0, 1.0]]
        self.run_take(ABILITY, [report(), dict(report(), trail=trail)])
        self.assertEqual(self.trail_ticks[0], {'screens': [3], 'walking': [1], 'menu': [3, 4], 'cursor': [4], 'calm': True, 'frames': [], 'observer': False})

    def test_a_beat_that_says_calm_false_lifts_the_payoff_turn_rule(self) -> None:
        body: dict = dict(json.loads(json.dumps(BODY)), beats=[{'verb': 'mark', 'name': 'trigger'}, {'verb': 'look', 'yaw': 90, 'pitch': 0, 'calm': False}])
        with mock.patch.object(take.jobs, 'body', return_value=body):
            self.run_take(ABILITY, [report(), report()])
        self.assertFalse(self.trail_ticks[0]['calm'])

    def test_a_control_that_reads_no_value_proves_nothing(self) -> None:
        missing = take.assertions.Result('bridge built', True, 'became', take.assertions.MISSING, take.assertions.MISSING,
                                         'absent without the ability: value missing after the take', control=True)
        self.control = Verdict(True, (missing.line,), results=(missing,))
        result, fake = self.run_take(ABILITY, [report()])
        self.assertFalse(result['passed'])
        self.assertEqual(result['failures'], ['control: bridge built read no value in the control take, so it cannot show the effect absent'])
        self.assertEqual(len(fake.calls), 1)

    def test_a_control_that_reads_a_real_value_passes(self) -> None:
        read = take.assertions.Result('bridge built', True, 'became', '0', '0', 'absent without the ability: did not hold', control=True)
        self.control = Verdict(True, (read.line,), results=(read,))
        result, _ = self.run_take(ABILITY, [report(), report()])
        self.assertTrue(result['passed'])

    def test_stage_rcon_names_the_server_log(self) -> None:
        self.stage.server = Path('/srv/stage')
        self.assertEqual(take.StageRcon(self.stage).server_log, Path('/srv/stage/logs/latest.log'))

    def test_failed_control_stops_before_any_recorded_attempt(self) -> None:
        self.control = Verdict(False, ('FAIL control: bridge built still holds',))
        result, fake = self.run_take(ABILITY, [report()])
        self.assertEqual((result['passed'], result['attempt'], result['seed']), (False, 0, beats.human_seed(ABILITY.id, 0)))
        self.assertEqual(len(fake.calls), 1)
        self.assertFalse((self.out / ABILITY.id / (ABILITY.id + '.mp4')).exists())

    def test_realism_and_clip_failures_are_retakes(self) -> None:
        self.realism_failures = [['frozen view for 52 ticks']]
        # Attempt one already failed realism. The first actual decode is attempt two.
        self.clip_failures = [['still frames for 2.1 s']]
        result, fake = self.run_take(ABILITY, [report(), report(), report(), report()])
        self.assertEqual((result['passed'], result['attempt'], result['seed']), (True, 3, beats.human_seed(ABILITY.id, 3)))
        self.assertEqual([(call[2].name, call[3]) for call in fake.calls], [('control', 0), ('attempt-1', 1), ('attempt-2', 2), ('attempt-3', 3)])

    def test_shared_performance_checks_each_angle_independently(self) -> None:
        from dataclasses import replace
        observer = replace(ABILITY, id=ABILITY.id + '-observer', camera='observer', needs=('observer',))
        fake = FakeTake([report(), report(), dict(report(), perspective='spectator', pace=0.65)])

        def play(entry, skill, folder, **options):
            paired = options.pop('simultaneous', None)
            if not paired:
                return fake.record(entry, skill, folder, **options)
            actor = fake.record(paired[0], skill, paired[1], **options)
            return dict(fake.record(entry, skill, folder, **options), actorReport=actor)

        with mock.patch.object(take.hidden_capture, 'HiddenTake') as ctor:
            ctor.return_value.record.side_effect = play
            watch, pov = take.record_pair(observer, ABILITY, self.lanes, self.stage, self.out)
            self.assertEqual(ctor.return_value.record.call_count, 2)
        self.assertEqual(len(self.controlled), 1)
        self.assertEqual(len(self.verified), 2)
        self.assertTrue(pov['passed'])
        self.assertFalse(watch['passed'])
        self.assertEqual(watch['seed'], pov['seed'])
        self.assertEqual(watch['takeId'], ABILITY.id)
        self.assertTrue(Path(pov['clip']['path']).is_file())
        self.assertNotEqual(watch['clip']['path'], pov['clip']['path'])

    def test_a_failed_shared_control_prevents_both_captures(self) -> None:
        from dataclasses import replace
        observer = replace(ABILITY, id=ABILITY.id + '-observer', camera='observer', needs=('observer',))
        self.control = Verdict(False)
        with mock.patch.object(take.hidden_capture, 'HiddenTake', return_value=FakeTake([report()])):
            results = take.record_pair(observer, ABILITY, self.lanes, self.stage, self.out)
        self.assertTrue(all(not row['passed'] and row['attempt'] == 0 for row in results))
        self.assertFalse(self.verified)

    def test_single_pass_defers_decode_only_after_a_rejection_and_retains_the_file(self) -> None:
        self.realism_failures = [['actor out of frame']]
        result, fake = self.run_take(ABILITY, [report(), dict(report(), pace=0.67)], single_pass=True)
        self.assertFalse(result['passed'])
        self.assertTrue(result['realism']['mediaDeferred'])
        self.assertIn('realism: actor out of frame', result['failures'])
        self.assertTrue(any(why.startswith(take.PACE_FAILURE) for why in result['failures']))
        self.assertTrue(Path(result['clip']['path']).is_file())
        self.assertEqual(len(fake.calls), 2)
        self.assertEqual(len(self.controlled), 1)
        self.assertFalse(self.verified)

    def test_single_pass_media_can_still_reject_an_otherwise_valid_take(self) -> None:
        self.clip_failures = [['corrupt frame']]
        result, _ = self.run_take(ABILITY, [report(), report()], single_pass=True)
        self.assertEqual(len(self.verified), 1)
        self.assertFalse(result['passed'])
        self.assertIn('clip: corrupt frame', result['failures'])
        self.assertNotIn('mediaDeferred', result['realism'])

    def test_single_pass_preserves_control_and_checks_and_defers_load_retakes(self) -> None:
        self.clip_failures = [['dropped 40 of 600 frames, over 5%']]
        result, fake = self.run_take(ABILITY, [report(), dict(report(), pace=0.72)], single_pass=True)
        self.assertFalse(result['passed'])
        self.assertEqual([call[2].name for call in fake.calls], ['control', 'attempt-1'])
        self.assertEqual(result['clip']['pace'], 0.72)
        self.assertTrue(any('dropped' in failure for failure in result['failures']))
        self.assertTrue(any('72%' in failure for failure in result['failures']))
        self.assertEqual(len(self.verified), 1)
        self.settled.assert_not_called()
        with self.assertRaises(FileExistsError):
            self.run_take(ABILITY, [], single_pass=True)

    def test_dropped_frames_alone_retake_without_spending_an_attempt(self) -> None:
        self.clip_failures = [['dropped 40 of 600 frames, over 5%'], ['dropped 40 of 600 frames, over 5%']]
        result, fake = self.run_take(ABILITY, [report(), report(), report(), report()])
        self.assertEqual((result['passed'], result['attempt']), (True, 1))
        self.assertEqual([call[2].name for call in fake.calls], ['control', 'attempt-1', 'attempt-1-r1', 'attempt-1-r2'])

    def test_dropped_frames_beyond_the_load_retakes_count_as_attempts(self) -> None:
        dropped: list[str] = ['dropped 40 of 600 frames, over 5%']
        self.clip_failures = [dropped, dropped, dropped, dropped]
        result, fake = self.run_take(ABILITY, [report()] * 6)
        self.assertEqual((result['passed'], result['attempt']), (True, 3))
        self.assertEqual([call[2].name for call in fake.calls], ['control', 'attempt-1', 'attempt-1-r1', 'attempt-1-r2', 'attempt-2', 'attempt-3'])

    def test_a_capture_that_ran_slower_than_the_world_is_a_load_retake_whatever_else_failed(self) -> None:
        # A capture-bound client ticking at 70% of the server plays the world 1.4 times too fast, which also breaks the
        # timing gates: the retake is free, like dropped frames.
        self.realism_failures = [['result held 16 ticks before settled (min 20)']]
        result, fake = self.run_take(ABILITY, [report(), dict(report(), pace=0.7), report()])
        self.assertEqual((result['passed'], result['attempt']), (True, 1))
        self.assertEqual([call[2].name for call in fake.calls], ['control', 'attempt-1', 'attempt-1-r1'])

    def test_a_load_retake_waits_for_the_host_first(self) -> None:
        self.run_take(ABILITY, [report(), dict(report(), pace=0.7), report()])
        self.assertEqual(self.settled.call_count, 1)

    def test_host_settle_pauses_briefly(self) -> None:
        with mock.patch.object(take.time, 'sleep') as slept:
            take.host_settle()
        slept.assert_called_once_with(take.HOST_PAUSE_SECONDS)

    def test_the_pace_failure_names_the_share_of_real_time(self) -> None:
        self.assertEqual(take.pace_failures({'pace': 0.7}), ['clip: capture ran at 70% of real time (min 90%): the world plays too fast; host load'])
        self.assertEqual(take.pace_failures({'pace': 0.97}), [])
        self.assertEqual(take.pace_failures({}), [])

    def test_unheard_expectation_fails_the_attempt(self) -> None:
        unheard: dict = dict(report(), expect={'sound': {'name': 'minecraft:entity.breeze.shoot', 'heard': False}})
        heard: dict = dict(report(), expect={'sound': {'name': 'minecraft:entity.breeze.shoot', 'heard': True}})
        result, _ = self.run_take(ABILITY, [report(), unheard, heard])
        self.assertEqual((result['passed'], result['attempt']), (True, 2))

    def test_one_heard_cue_of_sound_or_particle_is_enough(self) -> None:
        cues: dict = {'sound': {'name': 'minecraft:item.shovel.flatten', 'heard': True}, 'particle': {'name': 'composter', 'heard': False}}
        self.assertEqual(take.expect_failures({'expect': cues}), [])
        cues['sound']['heard'] = False
        self.assertEqual(take.expect_failures({'expect': cues}),
                         ['expect: sound minecraft:item.shovel.flatten or particle composter was not heard in the take'])

    def test_screen_ticks_count_open_close_and_page_changes(self) -> None:
        trail: list[list[object]] = [[10 + tick, 0, 0, 0, 0, 0, True, False, tick >= 3, 'a' if tick < 6 else 'b', 0, 0] for tick in range(9)]
        self.assertEqual(take.screen_ticks(trail), [3, 6])

    def test_cursor_ticks_count_pointer_moves_only_on_an_open_screen(self) -> None:
        trail: list[list[object]] = [[tick, 0, 0, 0, 0, 0, True, False, tick >= 2, 'a', tick * 2.0, 0.0] for tick in range(5)]
        self.assertEqual(take.cursor_ticks(trail), [2, 3, 4])
        self.assertEqual(take.cursor_ticks([row[:9] for row in trail]), [])

    def test_only_already_rejected_intermediate_attempts_skip_the_video_decode(self) -> None:
        result, _ = self.run_take(ABILITY, [report(), report(False), report()])
        self.assertTrue(result['passed'])
        self.assertEqual(result['attempt'], 2)
        self.assertEqual(len(self.verified), 1)
        self.assertIn('attempt-2', str(self.verified[0][0]))

    def test_three_failed_attempts_give_a_failed_receipt_of_the_last_attempt(self) -> None:
        result, fake = self.run_take(ABILITY, [report(), report(False), report(False), report(truncated=True)])
        self.assertEqual((result['passed'], result['attempt']), (False, 3))
        self.assertEqual(result['failures'], ['truncated: the take hit its tick cap'])
        self.assertEqual(result['clip']['path'], str(self.out / ABILITY.id / 'attempt-3' / 'take.mp4'))
        self.assertEqual(len(fake.calls), 4)

    def test_a_beat_timeout_is_a_failed_attempt_and_a_retake(self) -> None:
        result, fake = self.run_take(ABILITY, [report(), beats.BeatTimeout('approach did not reach'), report()])
        self.assertEqual((result['passed'], result['attempt']), (True, 2))
        self.assertEqual([(call[2].name, call[3]) for call in fake.calls], [('control', 0), ('attempt-1', 1), ('attempt-2', 2)])

    def test_three_beat_timeouts_give_a_failed_receipt_naming_the_beat(self) -> None:
        timeout = beats.BeatTimeout('waitFor minecraft:entity.player.hurt timed out after 60 ticks')
        result, _ = self.run_take(ABILITY, [report(), timeout, timeout, timeout])
        self.assertEqual((result['passed'], result['attempt']), (False, 3))
        self.assertEqual(result['failures'], ['beats: waitFor minecraft:entity.player.hurt timed out after 60 ticks'])

    def test_a_beat_timeout_in_the_control_take_fails_the_job_without_raising(self) -> None:
        result, fake = self.run_take(ABILITY, [beats.BeatTimeout('turning did not finish within its animation budget')])
        self.assertEqual((result['passed'], result['attempt']), (False, 0))
        self.assertEqual(result['failures'], ['control beats: turning did not finish within its animation budget'])
        self.assertEqual(len(fake.calls), 1)

    def test_a_beat_fault_names_where_in_the_beat_code_it_was_raised(self) -> None:
        ctx: beats.BeatContext = beats.BeatContext(bridge=mock.MagicMock(), rcon=mock.MagicMock(command=mock.MagicMock(return_value='')),
                                                   actor='Magic_Psycho', origin=(0.0, 0.0, 0.0), wait_ticks=mock.MagicMock(),
                                                   events_since=lambda tick: [])
        gone: beats.TargetGone | None = None
        try:
            beats.entity_position('tag:z', ctx)
        except beats.TargetGone as error:
            gone = error
        self.assertIsNotNone(gone)
        self.assertRegex(take.raised_at(gone), r'^ \(at beats\.py:\d+\)$')
        self.assertEqual(take.raised_at(beats.BeatTimeout('never raised')), '')

    def test_a_refused_setup_command_fails_the_job_without_raising(self) -> None:
        refused = take.record_phase.SetupFailed('swords-1 setup failed for adaptqa demo walkin a 0 0 -3 minecraft:zombie: ADAPT_QA ERROR No standable spot')
        result, fake = self.run_take(ABILITY, [refused])
        self.assertEqual((result['passed'], result['attempt']), (False, 0))
        self.assertEqual(result['failures'], ['setup: ' + str(refused)])
        self.assertEqual(len(fake.calls), 1)
        self.assertEqual(json.loads((self.out / ABILITY.id / 'receipt.json').read_text()), result)

    def test_failed_assertions_name_the_failing_lines(self) -> None:
        result, _ = self.run_take(ABILITY, [report(), report(False), report(False), report(False)])
        self.assertEqual(result['failures'], ['assertions: FAIL bridge built: 0 -> 1'])

    def test_observer_job_passes_the_observer_client(self) -> None:
        body = dict(BODY, control={'skip': 'base claim cannot be separated'}, static=True)
        with mock.patch.object(take.jobs, 'body', return_value=body):
            result, fake = self.run_take(OBSERVED, [dict(report(), perspective='spectator')])
        self.assertEqual(self.built.call_args.kwargs['observer'], self.lanes.observer.client)
        self.assertTrue(self.trail_ticks[0]['observer'])
        self.assertIsNone(self.built.call_args.kwargs['opponent'])
        self.assertEqual(self.built.call_args.args[2], 'forest')
        self.assertEqual((self.built.call_args.kwargs['key'], self.built.call_args.kwargs['night_time']), ('sheets/axes.json#adapt:axe/side', 18000))
        self.assertEqual(result['control'], ['SKIP base claim cannot be separated'])
        self.assertFalse(self.verified[0][4])
        self.assertEqual(len(fake.calls), 1)

    def test_static_exempts_only_ceremony_clips(self) -> None:
        ceremony = jobs.Job('ceremony-agility-level-up', 'ceremony', 'agility', 'level_up', 'actor', 'modded', (),
                            'scenarios/ceremonies/agility.json', 'ceremony:agility:level_up', 'meadow-flower', None)
        played = dict(report(), path=str(self.out / 'take.mp4'), frames=600, ticks=200, dropped=0, repeats=[], fps=60, width=1920, height=1080)
        take.judge_attempt(ceremony, {'static': True}, played)
        take.judge_attempt(ABILITY, {'static': True}, played)
        self.assertEqual([call[4] for call in self.verified], [True, False])

    def test_opponent_lane_is_handed_over_for_parking_on_takes_without_it(self) -> None:
        opponent = Lane('opponent', lane_state('Psycho_Magic', 'Magic_Psycho', 'Psycho_Magic'))
        self.lanes = take.Lanes(Lane('actor', lane_state('Magic_Psycho', 'Magic_Psycho', 'Psycho_Magic')), None, opponent)
        result, _ = self.run_take(ABILITY, [report(), report()])
        self.assertIs(self.built.call_args.kwargs['opponent'], opponent.client)
        self.assertNotIn('opponent', result)

    def test_control_body_requires_a_learn_grant_for_scenario_entries(self) -> None:
        with self.assertRaises(ValueError):
            take.control_body(ABILITY, {'grants': ['adapt set skill agility 30 player={actor}']})
        self.assertFalse(take.control_body(OBSERVED, {'grants': []})['claim'])

    def test_missing_lane_is_an_error(self) -> None:
        with self.assertRaises(ValueError):
            take.hidden_take(OBSERVED, take.Lanes(Lane('actor', {})), self.stage)

    def test_receipt_names_the_actor_and_its_skin_and_carries_clip_resolution(self) -> None:
        result, _ = self.run_take(ABILITY, [report(), report()])
        self.assertEqual((result['actor'], result['skin']), ('Magic_Psycho', skin_fixtures.TEXTURES['Magic_Psycho']))
        self.assertNotIn('opponent', result)
        self.assertEqual((result['clip']['width'], result['clip']['height']), (1920, 1080))
        self.assertEqual(result['assertions'], ['PASS bridge built: 0 -> 1', 'PASS fired at trigger'])

    def test_wrong_actor_name_fails_before_recording(self) -> None:
        self.lanes = take.Lanes(Lane('actor', lane_state('Steve', 'Magic_Psycho')), self.lanes.observer)
        with self.assertRaisesRegex(take.IdentityError, 'the actor lane is'):
            self.run_take(ABILITY, [])

    def test_default_skin_fails_before_recording(self) -> None:
        state = lane_state('Magic_Psycho', 'Magic_Psycho')
        state['player'] = skin_fixtures.player('Magic_Psycho', texture='0000default')
        self.lanes = take.Lanes(Lane('actor', state), self.lanes.observer)
        with self.assertRaisesRegex(take.IdentityError, 'not Magic_Psycho in'):
            self.run_take(ABILITY, [])

    def test_observer_that_does_not_see_the_actor_skin_fails_before_recording(self) -> None:
        self.lanes = take.Lanes(self.lanes.actor, Lane('observer', lane_state('AQAWatch')))
        with self.assertRaisesRegex(take.IdentityError, 'the observer lane does not see Magic_Psycho'):
            self.run_take(OBSERVED, [])

    def test_opponent_take_checks_the_opponent_and_records_it(self) -> None:
        job = jobs.Job('base-axes-duel', 'base', 'axes', 'adapt:axe/duel', 'actor', 'modded', ('opponent',), 'sheets/axes.json',
                       'base:adapt:axe/duel', 'forest', None)
        actor = Lane('actor', lane_state('Magic_Psycho', 'Magic_Psycho', 'Psycho_Magic'))
        opponent = Lane('opponent', lane_state('Psycho_Magic', 'Magic_Psycho', 'Psycho_Magic'))
        self.lanes = take.Lanes(actor, None, opponent)
        with mock.patch.object(take.jobs, 'body', return_value=dict(json.loads(json.dumps(BODY)), control={'skip': 'duel'})):
            result, _ = self.run_take(job, [report()])
        self.assertEqual((result['opponent'], result['opponentSkin']), ('Psycho_Magic', skin_fixtures.TEXTURES['Psycho_Magic']))
        blind = Lane('actor', lane_state('Magic_Psycho', 'Magic_Psycho'))
        self.lanes = take.Lanes(blind, None, opponent)
        with mock.patch.object(take.jobs, 'body', return_value=dict(json.loads(json.dumps(BODY)), control={'skip': 'duel'})), \
                self.assertRaisesRegex(take.IdentityError, 'the actor lane does not see Psycho_Magic'):
            self.run_take(job, [])

    def test_mastery_control_drops_only_the_mastery_grant(self) -> None:
        job = jobs.Job('mastery-axes-hurler-actor', 'mastery', 'axes', 'hurler', 'actor', 'modded', (), 'scenarios/masteries/axes.json',
                       'mastery:axes:hurler', 'forest', None)
        body = {'grants': ['adaptqa proof mastery {actor} hurler reset rs', 'adaptqa proof mastery {actor} hurler grant ms']}
        self.assertEqual(take.control_body(job, body)['grants'], ['adaptqa proof mastery {actor} hurler reset rs'])

    def test_rerun_replaces_the_previous_job_folder(self) -> None:
        stale = self.out / ABILITY.id / 'attempt-1'
        stale.mkdir(parents=True)
        result, _ = self.run_take(ABILITY, [report(), report()])
        self.assertTrue(result['passed'])

    def test_stage_rcon_forwards_commands(self) -> None:
        self.stage.rcon.return_value = 'ok'
        self.assertEqual(take.StageRcon(self.stage).command('time set noon'), 'ok')
        self.stage.rcon.assert_called_once_with('time set noon')


class PictureTest(unittest.TestCase):
    def setUp(self) -> None:
        self.lanes = take.Lanes(Lane('actor', {}), Lane('observer', {}))
        self.stage = mock.Mock()

    def test_a_day_take_off_its_subject_hides_the_hud_at_the_day_gamma(self) -> None:
        shown = take.picture(OBSERVED, {'set': 'arena'}, self.lanes, self.stage)
        self.assertEqual(shown, {'gamma': take.GAMMA_DAY, 'hud': False})
        self.stage.hud.assert_called_once_with(False)
        self.assertEqual((self.lanes.actor.pictures, self.lanes.observer.pictures), ([(take.GAMMA_DAY, False)], [(take.GAMMA_DAY, False)]))

    def test_night_and_nether_takes_get_full_gamma(self) -> None:
        self.assertEqual(take.picture(OBSERVED, {'time': 'night'}, self.lanes, self.stage)['gamma'], take.GAMMA_DARK)
        nether = dataclasses.replace(OBSERVED, site='nether-wastes')
        self.assertEqual(take.picture(nether, {}, self.lanes, self.stage)['gamma'], take.GAMMA_DARK)

    def test_the_hud_stays_on_when_the_clip_is_about_it(self) -> None:
        ui = dataclasses.replace(ABILITY, population='ui')
        self.assertTrue(take.hud_subject(ui, {}))
        self.assertFalse(take.hud_subject(ABILITY, {'interest': ['subject', 'hud']}))
        self.assertTrue(take.hud_subject(ABILITY, {'adaptHud': True}))
        self.assertTrue(take.hud_subject(ABILITY, {'levelUp': {'skill': 'adapt:agility', 'level': 5, 'short': 4}}))
        self.assertFalse(take.hud_subject(ABILITY, {'interest': ['subject']}))

    def test_the_receipt_carries_the_site_and_picture(self) -> None:
        place = {'site': 'forest', 'viewpoint': 'home', 'by': 'skill', 'origin': {'world': 'minecraft:overworld', 'x': 1, 'y': 2, 'z': 3},
                 'time': 'day', 'weather': 'clear'}
        made = take.receipt(OBSERVED, 1, 7, True, [], [], dict(report(), site=place), {}, {}, {}, {}, {'gamma': 0.5, 'hud': False})
        self.assertEqual(made['site'], dict(place, gamma=0.5, hud=False))
        bare = take.receipt(OBSERVED, 0, 7, False, ['x'], [], None, {}, {}, {}, {}, {'gamma': 0.5, 'hud': False})
        self.assertEqual(bare['site'], {'site': 'forest', 'viewpoint': None, 'gamma': 0.5, 'hud': False})


class ProvenanceTest(unittest.TestCase):
    def test_provenance_names_the_jars_the_stage_and_lanes_installed_and_reads_git(self) -> None:
        stage = mock.Mock(build={'jars': {'adapt': '/jars/adapt.jar'}, 'sha256': {'adapt': 'adapt-sha'}})
        lanes = take.Lanes(Lane('actor', {}), Lane('observer', {}))
        result = take.provenance(stage, lanes)
        self.assertEqual(result['jars'], {'adapt': '/jars/adapt.jar', 'mod': '/jars/actor.jar', 'observer mod': '/jars/observer.jar'})
        self.assertEqual(result['sha256'], {'adapt': 'adapt-sha', 'mod': 'actor-sha', 'observer mod': 'observer-sha'})
        self.assertRegex(result['commit'], '^[0-9a-f]{40}$')
        self.assertIsInstance(result['dirty'], bool)



class ScreenTicksTest(unittest.TestCase):
    def test_screen_ticks_marks_each_open_and_close(self) -> None:
        trail: list[list[object]] = [[100 + n, 0, 0, 0, 0, 0, True, False, n in (3, 4)] for n in range(7)]
        self.assertEqual(take.screen_ticks(trail), [3, 5])

if __name__ == '__main__':
    unittest.main()
