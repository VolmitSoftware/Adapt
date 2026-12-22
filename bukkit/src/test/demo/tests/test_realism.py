import math
import sys
import unittest
from pathlib import Path

ROOT: Path = Path(__file__).resolve().parents[5]
sys.path.insert(0, str(ROOT / 'bukkit' / 'src' / 'test' / 'demo'))
import realism

START: int = 1000
CENTER: list[object] = [0.5, 0.48, 6.0, True]
SPAN: list[list[object]] = [[0.5, 0.58, 6.0, True], [0.5, 0.38, 6.0, True]]
ENTRY: dict = {'subject': {'point': [0.5, 1.0, -4.5]}, 'beats': []}
MARKS: dict[str, int] = {'trigger': 60, 'result': 70, 'settled': 95}
TICKS: int = 120


def minimum_jerk(fraction: float) -> float:
    return 10 * fraction ** 3 - 15 * fraction ** 4 + 6 * fraction ** 5


def human_trail(ticks: int = TICKS, first_input: int = 5, lively: bool = True) -> list[list[object]]:
    """A restless view, a 40 deg turn and a 4 block walk; `lively` adds a 12 deg turn into the trigger, a 10 deg look
    after the result and a short step near the end."""
    rows: list[list[object]] = []
    z: float = 0.5
    for tick in range(ticks):
        yaw: float = 180.0 + 0.6 * math.sin(tick * 0.31)
        pitch: float = 8.0 + 0.4 * math.sin(tick * 0.23 + 1.0)
        if tick >= first_input:
            yaw += 40.0 * minimum_jerk(min(1.0, (tick - first_input) / 10))
        if first_input <= tick < first_input + 20:
            z -= 0.2
        if lively:
            yaw += 12.0 * minimum_jerk(min(1.0, max(0.0, (tick - 48) / 6))) - 10.0 * minimum_jerk(min(1.0, max(0.0, (tick - 85) / 6)))
            if 104 <= tick < 110:
                z -= 0.05
        rows.append([START + tick, 0.5, 64.0, z, yaw, pitch, True, False, False, '', 0.0, 0.0])
    return rows


def frame(subject: list[object] = CENTER, span: list[list[object]] | None = SPAN, **extra: object) -> dict:
    found: dict = {'subject': subject}
    if span is not None:
        found['span'] = span
    found.update(extra)
    return found


def projections(subject: list[object] = CENTER, span: list[list[object]] | None = SPAN, series_from: int = 70, end: int = TICKS - 1,
                **extra: object) -> dict:
    found: dict = {name: frame(subject, span, **extra) for name in realism.FRAMES}
    found['series'] = [[tick, frame(subject, span)] for tick in range(series_from, end + 1, 4)]
    return found


def judged(trail: list[list[object]] | None = None, marks: dict[str, int] | None = None, entry: dict = ENTRY,
           population: str = 'ability', frames: dict | None = None, fps: int = 20) -> list[str]:
    metrics: dict = realism.view_metrics(human_trail() if trail is None else trail, MARKS if marks is None else marks, fps,
                                         projections() if frames is None else frames)
    return realism.judge(metrics, entry, population)


def mentions(reasons: list[str], text: str) -> bool:
    return any(text in reason for reason in reasons)


class CleanTrailTest(unittest.TestCase):
    def test_human_like_trail_passes(self) -> None:
        self.assertEqual([], judged())

    def test_metrics_report_relative_ticks(self) -> None:
        metrics: dict = realism.view_metrics(human_trail(), MARKS, 20, projections())
        self.assertEqual((5, 60, 70, 95, 119, 24), (metrics['first_input'], metrics['trigger'], metrics['result'], metrics['settled'],
                                                    metrics['ticks'], metrics['after_settled']))
        self.assertLess(metrics['peak_speed'], 15)


class MotionTest(unittest.TestCase):
    def test_a_one_tick_snap_fails(self) -> None:
        trail: list[list[object]] = human_trail()
        for row in trail[50:]:
            row[4] += 60.0
        self.assertTrue(mentions(judged(trail), 'single-tick'))

    def test_a_sustained_turn_faster_than_a_flick_fails(self) -> None:
        trail: list[list[object]] = human_trail(lively=False)
        for offset, row in enumerate(trail[50:]):
            row[4] += 33.0 * min(offset, 5)
        reasons: list[str] = judged(trail)
        self.assertTrue(mentions(reasons, 'peak view speed'), reasons)
        self.assertFalse(mentions(reasons, 'single-tick'), reasons)

    def test_a_fast_version_2_flick_of_120_degrees_passes(self) -> None:
        trail: list[list[object]] = human_trail()
        for offset, row in enumerate(trail[30:]):
            row[4] += 120.0 * minimum_jerk(min(1.0, offset / 10))
        self.assertFalse(mentions(judged(trail), 'view'))

    def test_wraparound_is_not_a_snap(self) -> None:
        trail: list[list[object]] = human_trail()
        for row in trail:
            row[4] = (float(row[4]) + 180.0) % 360.0 - 180.0
        self.assertEqual([], judged(trail))

    def test_a_view_held_past_nine_tenths_of_a_second_fails(self) -> None:
        trail: list[list[object]] = human_trail()
        for row in trail[40:59]:
            row[4], row[5] = trail[40][4], trail[40][5]
        self.assertFalse(mentions(judged(trail), 'frozen run'))
        for row in trail[40:60]:
            row[4], row[5] = trail[40][4], trail[40][5]
        self.assertTrue(mentions(judged(trail), 'frozen run of 19'))

    def test_a_menu_take_is_exempt_from_the_frozen_run_and_open_screen_ticks_never_count(self) -> None:
        trail: list[list[object]] = human_trail()
        for index, row in enumerate(trail[40:70]):
            row[4], row[5], row[8], row[10] = trail[40][4], trail[40][5], True, float(index)
        self.assertEqual([], judged(trail))

    def test_actor_trail_is_held_to_turn_speed_and_first_input(self) -> None:
        self.assertEqual([], realism.actor_reasons(realism.view_metrics(human_trail(), MARKS), ENTRY))
        late: list[str] = realism.actor_reasons(realism.view_metrics(human_trail(first_input=30), MARKS), ENTRY)
        self.assertEqual(['actor first input at tick 30 (max 15)'], late)


class TimingTest(unittest.TestCase):
    def test_late_first_input_fails(self) -> None:
        self.assertTrue(mentions(judged(human_trail(first_input=20)), 'first input'))

    def test_late_trigger_fails_unless_walking_explains_it(self) -> None:
        standing: list[list[object]] = human_trail()
        for row in standing:
            row[3] = 0.5
        self.assertTrue(mentions(judged(standing), 'trigger mark'))
        self.assertFalse(mentions(judged(), 'trigger mark'))

    def test_menu_time_before_the_trigger_does_not_count_against_it(self) -> None:
        trail: list[list[object]] = human_trail()
        for row in trail:
            row[3] = 0.5
        for index, row in enumerate(trail[10:55]):
            row[8], row[10] = True, float(index)
        self.assertFalse(mentions(judged(trail), 'trigger mark'))

    def test_menu_time_before_the_trigger_does_not_make_a_long_pre_roll(self) -> None:
        trail: list[list[object]] = human_trail()
        for index, row in enumerate(trail[20:70]):
            row[8], row[10] = True, float(index)
        reasons: list[str] = judged(trail, marks={'trigger': 80, 'result': 86, 'settled': 110})
        self.assertFalse(mentions(reasons, 'trigger at tick'))

    def test_missing_trigger_fails(self) -> None:
        self.assertTrue(mentions(judged(marks={'result': 70, 'settled': 95}), 'no trigger mark'))

    def test_result_and_settled_marks_are_required(self) -> None:
        self.assertTrue(mentions(judged(marks={'trigger': 60}), 'no result or settled mark'))
        self.assertTrue(mentions(judged(marks={'trigger': 60, 'result': 70}, entry=ENTRY, population='ui'), 'no settled mark'))

    def test_the_result_holds_for_a_second_before_settled(self) -> None:
        self.assertTrue(mentions(judged(marks={'trigger': 60, 'result': 80, 'settled': 99}), 'result held 19 ticks'))

    def test_the_clip_ends_six_tenths_to_one_and_two_tenths_seconds_after_settled(self) -> None:
        self.assertTrue(mentions(judged(marks={'trigger': 60, 'result': 64, 'settled': 94}), 'ends 25 ticks after settled'))
        self.assertTrue(mentions(judged(marks={'trigger': 60, 'result': 78, 'settled': 108}), 'ends 11 ticks after settled'))
        self.assertEqual([], judged(marks={'trigger': 60, 'result': 77, 'settled': 107}))

    def test_a_trigger_past_three_seconds_is_a_long_pre_roll(self) -> None:
        reasons: list[str] = judged(marks={'trigger': 61, 'result': 70, 'settled': 95})
        self.assertTrue(mentions(reasons, 'trigger at tick 61 (max 60)'), reasons)
        self.assertFalse(mentions(judged(marks={'trigger': 60, 'result': 70, 'settled': 95}), 'trigger at tick'))

    def test_a_result_held_past_a_second_and_a_half_is_dead_air(self) -> None:
        self.assertTrue(mentions(judged(marks={'trigger': 50, 'result': 60, 'settled': 95}), 'result held 35 ticks before settled (max 30)'))
        self.assertFalse(mentions(judged(marks={'trigger': 50, 'result': 60, 'settled': 95}, entry=dict(ENTRY, longWait='the bleed runs')), 'result held'))

    def test_a_result_before_the_trigger_fails(self) -> None:
        self.assertTrue(mentions(judged(marks={'trigger': 72, 'result': 70, 'settled': 95}), 'before the trigger'))

    def test_length_is_five_to_ten_seconds_unless_the_entry_says_why(self) -> None:
        short: list[list[object]] = human_trail(90)
        marks: dict[str, int] = {'trigger': 40, 'result': 50, 'settled': 72}
        self.assertTrue(mentions(judged(short, marks, frames=projections(end=89)), 'take is 4.45 s long'))
        self.assertFalse(mentions(judged(short, marks, dict(ENTRY, length='one swing'), frames=projections(end=89)), 'long'))

    def test_a_pointer_parked_on_an_open_screen_fails(self) -> None:
        trail: list[list[object]] = human_trail()
        for row in trail[30:58]:
            row[8] = True
        self.assertTrue(mentions(judged(trail, population='ui'), 'pointer held still on an open screen for 27 ticks'))


class LivelinessTest(unittest.TestCase):
    def test_an_actor_standing_idle_after_the_result_is_a_dead_tail(self) -> None:
        reasons: list[str] = judged(human_trail(lively=False))
        self.assertTrue(mentions(reasons, 'no deliberate move for 49 ticks after the result (max 24)'), reasons)
        self.assertFalse(mentions(judged(human_trail(lively=False), entry=dict(ENTRY, longWait='the bleed runs')), 'after the result'))

    def test_idling_between_the_first_input_and_the_trigger_is_dead_air(self) -> None:
        reasons: list[str] = judged(human_trail(lively=False))
        self.assertTrue(mentions(reasons, 'no deliberate move for 36 ticks before the trigger (max 30)'), reasons)

    def test_idle_twitches_are_not_deliberate_moves(self) -> None:
        trail: list[list[object]] = human_trail(lively=False)
        for row in trail[80:]:
            row[4] = float(row[4]) + (0.8 if int(row[0]) % 9 == 0 else 0.0)
        self.assertTrue(mentions(judged(trail), 'after the result'))

    def test_an_observer_take_reads_the_actor_trail_for_liveliness(self) -> None:
        dead: list[str] = realism.actor_reasons(realism.view_metrics(human_trail(lively=False), MARKS), ENTRY)
        self.assertTrue(mentions(dead, 'actor makes no deliberate move for 49 ticks after the result'), dead)
        self.assertEqual([], realism.actor_reasons(realism.view_metrics(human_trail(), MARKS), ENTRY))


class FramingTest(unittest.TestCase):
    def test_subject_outside_middle_fails(self) -> None:
        self.assertTrue(mentions(judged(frames=projections([0.9, 0.5, 6.0, True])), 'outside the middle'))

    def test_first_person_take_of_the_actor_itself_names_one_fault(self) -> None:
        entry: dict = {'subject': {'target': 'actor'}, 'beats': []}
        reasons: list[str] = judged(entry=entry, frames=projections([0.5, 5.0, 1.0, True]))
        self.assertTrue(mentions(reasons, 'subject is the actor in a first person take'))
        self.assertFalse(mentions(reasons, 'outside the middle'))

    def test_hidden_subject_fails(self) -> None:
        self.assertTrue(mentions(judged(frames=projections([0.5, 0.5, 6.0, False])), 'not visible'))

    def test_each_mark_needs_its_projection(self) -> None:
        frames: dict = projections()
        del frames['settled']
        self.assertTrue(mentions(judged(frames=frames), 'no subject projection at settled'))

    def test_a_tiny_subject_at_the_result_fails(self) -> None:
        tiny: list[list[object]] = [[0.5, 0.52, 20.0, True], [0.5, 0.47, 20.0, True]]
        self.assertTrue(mentions(judged(frames=projections(span=tiny)), 'subject 5% of the frame height at result'))

    def test_the_result_needs_a_subject_span(self) -> None:
        self.assertTrue(mentions(judged(frames=projections(span=None)), 'no subject span at result'))

    def test_a_subject_that_fills_the_frame_fails(self) -> None:
        big: list[list[object]] = [[0.5, 0.95, 1.0, True], [0.5, 0.1, 1.0, True]]
        self.assertTrue(mentions(judged(frames=projections(span=big)), 'subject fills 85%'))

    def test_the_subject_must_stay_in_frame_from_result_to_settled(self) -> None:
        frames: dict = projections()
        frames['series'][2] = [frames['series'][2][0], frame([0.95, 0.5, 6.0, True])]
        self.assertTrue(mentions(judged(frames=frames), 'leaves the frame between result and settled at tick 78'))
        frames['series'] = []
        self.assertTrue(mentions(judged(frames=frames), 'no projection series'))

    def test_a_melee_mob_keeps_two_to_three_and_a_half_blocks(self) -> None:
        frames: dict = projections()
        frames['trigger']['spacing'] = 1.4
        self.assertTrue(mentions(judged(frames=frames, entry=MELEE), 'mob 1.4 blocks away'))
        frames['trigger']['spacing'] = 2.6
        self.assertEqual([], judged(frames=frames, entry=MELEE))

    def test_ui_takes_skip_the_subject(self) -> None:
        self.assertEqual([], judged(entry={'beats': []}, population='ui', frames={}))


class ObserverTest(unittest.TestCase):
    def test_the_actor_stands_thirty_to_forty_five_percent_of_the_frame(self) -> None:
        tiny: list[list[object]] = [[0.5, 0.56, 20.0, True], [0.5, 0.44, 20.0, True]]
        self.assertTrue(mentions(judged(frames=projections(actor=tiny)), 'observer actor height 12%'))
        good: list[list[object]] = [[0.5, 0.68, 8.0, True], [0.5, 0.30, 8.0, True]]
        self.assertEqual([], judged(frames=projections(actor=good)))

    def test_a_hidden_actor_fails(self) -> None:
        hidden: list[list[object]] = [[0.5, 0.70, -8.0, True], [0.5, 0.35, -8.0, True]]
        self.assertTrue(mentions(judged(frames=projections(actor=hidden)), 'hidden or behind the camera'))

    def test_camera_fit_replaces_the_actor_height_with_the_fit_radius(self) -> None:
        tiny: list[list[object]] = [[0.5, 0.55, 20.0, True], [0.5, 0.45, 20.0, True]]
        entry: dict = dict(ENTRY, camera={'mode': 'pan', 'fit': 4})
        inside: list[list[object]] = [[0.2, 0.5, 9.0, True], [0.8, 0.5, 9.0, True], [0.5, 0.2, 9.0, True], [0.5, 0.8, 9.0, True]]
        self.assertEqual([], judged(entry=entry, frames=projections(actor=tiny, fit=inside)))
        cut: list[list[object]] = inside[:3] + [[0.5, 0.99, 9.0, True]]
        self.assertTrue(mentions(judged(entry=entry, frames=projections(actor=tiny, fit=cut)), 'radius around the subject'))
        self.assertTrue(mentions(judged(entry=entry, frames=projections(actor=tiny)), 'no camera.fit projection'))

    def test_a_fit_point_buried_in_the_ground_is_still_in_frame(self) -> None:
        # The radius below a subject near the ground ends inside the dirt: it is occluded, not out of frame.
        tiny: list[list[object]] = [[0.5, 0.55, 20.0, True], [0.5, 0.45, 20.0, True]]
        entry: dict = dict(ENTRY, camera={'mode': 'pan', 'fit': 2})
        buried: list[list[object]] = [[0.2, 0.5, 9.0, True], [0.8, 0.5, 9.0, True], [0.5, 0.85, 9.0, False], [0.5, 0.2, 9.0, True]]
        self.assertEqual([], judged(entry=entry, frames=projections(actor=tiny, fit=buried)))
        behind: list[list[object]] = buried[:3] + [[0.5, 0.2, -9.0, False]]
        self.assertTrue(mentions(judged(entry=entry, frames=projections(actor=tiny, fit=behind)), 'radius around the subject'))

    def test_camera_fit_is_not_held_against_the_first_person_take(self) -> None:
        entry: dict = dict(ENTRY, camera={'mode': 'pan', 'fit': 4})
        self.assertEqual([], judged(entry=entry))

    def test_observer_trigger_timing_reads_the_actor_trail(self) -> None:
        camera: list[list[object]] = [[START + tick, 4.0, 65.0, 2.0, 150.0 + 0.6 * tick, 10.0, True, False, False] for tick in range(TICKS)]
        metrics: dict = realism.view_metrics(camera, {'trigger': 60, 'result': 70, 'settled': 95}, 20, projections())
        self.assertTrue(mentions(realism.judge(metrics, ENTRY, 'base'), 'trigger mark'))
        actor: dict = realism.view_metrics(human_trail(), MARKS)
        self.assertEqual([], realism.judge(metrics, ENTRY, 'base', actor=actor))


class SampleRateTest(unittest.TestCase):
    def test_sixty_fps_trail_is_read_per_tick(self) -> None:
        trail: list[list[object]] = [list(row) for row in human_trail() for _ in range(3)]
        self.assertEqual([], judged(trail, fps=60))

    def test_rate_must_be_a_multiple_of_twenty(self) -> None:
        with self.assertRaises(ValueError):
            realism.view_metrics(human_trail(), {}, 30)


if __name__ == '__main__':
    unittest.main()


def with_health(trail: list[list[object]], hits: tuple[int, ...] = ()) -> list[list[object]]:
    """Adds the health and hurtTime columns; each tick in `hits` is a hit (hurtTime 10, counting down, a heart lost)."""
    health: float = 20.0
    hurt: int = 0
    for index, row in enumerate(trail):
        if index in hits:
            health -= 2.0
            hurt = 10
        row.extend([health, hurt])
        hurt = max(0, hurt - 1)
    return trail


MELEE: dict = {'subject': {'target': 'tag:mob'}, 'beats': [{'verb': 'spar', 'target': 'tag:mob'}, {'verb': 'mark', 'name': 'trigger'}]}


class ReviewRoundOneTest(unittest.TestCase):
    def test_hurt_before_settled_fails_unless_the_entry_says_why(self) -> None:
        self.assertEqual([], judged(with_health(human_trail())))
        reasons: list[str] = judged(with_health(human_trail(), (40, 60)))
        self.assertTrue(mentions(reasons, 'actor hurt at tick 40 (2 hits before settled)'), reasons)
        self.assertEqual([], judged(with_health(human_trail(), (40,)), entry=dict(ENTRY, hurt='the mob lands a hit first')))
        self.assertEqual([], judged(with_health(human_trail(), (110,))))

    def test_hurt_on_observer_take_reads_the_actor_trail(self) -> None:
        metrics: dict = realism.view_metrics(human_trail(), MARKS, 20, projections())
        actor: dict = realism.view_metrics(with_health(human_trail(), (30,)), MARKS)
        self.assertTrue(mentions(realism.actor_reasons(actor, ENTRY), 'actor hurt at tick 30'))
        self.assertFalse(mentions(realism.judge(metrics, ENTRY, 'base', actor=actor), 'hurt'))

    def test_melee_spacing_applies_only_to_a_melee_trigger(self) -> None:
        frames: dict = projections()
        frames['trigger']['spacing'] = 5.0
        self.assertEqual([], judged(frames=frames))
        self.assertTrue(mentions(judged(frames=frames, entry=MELEE), 'mob 5.0 blocks away at the melee trigger'))
        clicked: dict = dict(MELEE, beats=[{'verb': 'click', 'key': 'attack'}, {'verb': 'mark', 'name': 'trigger'}])
        self.assertTrue(mentions(judged(frames=frames, entry=clicked), 'melee trigger'))

    def test_subject_filling_the_frame_after_the_trigger_fails(self) -> None:
        frames: dict = projections(series_from=60)
        big: list[list[object]] = [[0.5, 0.92, 1.0, True], [0.5, 0.1, 1.0, True]]
        frames['series'][1] = [frames['series'][1][0], frame(span=big)]
        self.assertTrue(mentions(judged(frames=frames), 'subject fills 82% of the frame height at tick 64'))

    def test_teleport_tick_is_not_a_view_snap(self) -> None:
        trail: list[list[object]] = human_trail()
        for row in trail[50:]:
            row[1] = float(row[1]) + 6.0
            row[4] = float(row[4]) + 70.0
        self.assertFalse(mentions(judged(trail), 'view'))

    def test_value_at_the_printed_limit_passes(self) -> None:
        edge: list[list[object]] = [[0.5, 0.548, 6.0, True], [0.5, 0.4504, 6.0, True]]
        self.assertFalse(mentions(judged(frames=projections(span=edge)), 'of the frame height at result'))
