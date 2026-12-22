import math
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[5]
sys.path.insert(0, str(ROOT / 'bukkit' / 'src' / 'test' / 'demo'))
sys.path.insert(0, str(Path(__file__).resolve().parent))
import media_fixtures
import motion_fixtures
import motion_metrics

SEEDS: range = range(120)


def lock_bound(events: int) -> float:
    return 1 / 3 + 3 * math.sqrt((1 / 3) * (2 / 3) / events)


class MeasureTest(unittest.TestCase):
    def setUp(self) -> None:
        self.scratch: tempfile.TemporaryDirectory = tempfile.TemporaryDirectory()
        self.folder: Path = Path(self.scratch.name)

    def tearDown(self) -> None:
        self.scratch.cleanup()

    def test_combined_decode_preserves_the_independent_filter_results(self) -> None:
        source: Path = media_fixtures.screen_open_pan(self.folder / 'combined.mp4', 60)
        self.assertEqual(motion_metrics.readings(source),
                         (motion_metrics.decode(source), motion_metrics.view_velocity(source), motion_metrics.pixel_still(source)))

    def test_a_smooth_pan_has_no_snap_or_screen_change(self) -> None:
        metrics: dict = motion_metrics.measure(media_fixtures.smooth_pan(self.folder / 'p.mp4'))
        self.assertEqual((metrics['fps'], metrics['frames']), (60.0, 120))
        self.assertEqual(metrics['snaps'], [])
        self.assertEqual(metrics['screen_changes'], [])
        self.assertEqual(metrics['hitches'], [])

    def test_a_one_frame_jump_is_a_snap_at_that_frame(self) -> None:
        metrics: dict = motion_metrics.measure(media_fixtures.jump_pan(self.folder / 'j.mp4', 60))
        self.assertEqual(metrics['snaps'], [60])
        self.assertEqual(metrics['screen_changes'], [])

    def test_the_snap_detector_holds_at_twenty_fps(self) -> None:
        self.assertEqual(motion_metrics.measure(media_fixtures.jump_pan(self.folder / 'j.mp4', 20, fps=20))['snaps'], [20])
        self.assertEqual(motion_metrics.measure(media_fixtures.smooth_pan(self.folder / 's.mp4', fps=20))['snaps'], [])

    def test_a_persistent_whole_frame_dim_is_a_screen_change_not_a_snap(self) -> None:
        metrics: dict = motion_metrics.measure(media_fixtures.screen_open_pan(self.folder / 'o.mp4', 60))
        self.assertEqual(metrics['snaps'], [])
        self.assertEqual(metrics['screen_changes'], [60])

    def test_a_frozen_clip_is_still_for_its_whole_length(self) -> None:
        metrics: dict = motion_metrics.measure(media_fixtures.frozen(self.folder / 'f.mp4'))
        self.assertAlmostEqual(metrics['longest_still_s'], 2.5, delta=0.05)
        self.assertEqual(metrics['longest_still_at_s'], 0.0)

    def test_a_pan_that_repeats_a_frame_shows_hitches_there(self) -> None:
        clip: Path = motion_fixtures.textured_pan(self.folder / 'd.mp4', '3*(N-floor(N/5))')
        self.assertEqual(motion_metrics.measure(clip)['hitches'][:3], [5, 10, 15])

    def test_luma_is_sampled_at_eight_points(self) -> None:
        metrics: dict = motion_metrics.measure(media_fixtures.black(self.folder / 'b.mp4'))
        self.assertEqual(len(metrics['luma']), 8)
        self.assertLess(max(metrics['luma']), 20)


class ViewVelocityTest(unittest.TestCase):
    def setUp(self) -> None:
        self.scratch: tempfile.TemporaryDirectory = tempfile.TemporaryDirectory()
        self.folder: Path = Path(self.scratch.name)

    def tearDown(self) -> None:
        self.scratch.cleanup()

    def test_a_steady_pan_reads_as_its_speed_in_1080p_pixels(self) -> None:
        # The fixture is 480 px wide, so one of its pixels is 4 of a 1080p frame; the picture moves right.
        velocity: list[tuple[float, float]] = motion_metrics.view_velocity(motion_fixtures.textured_pan(self.folder / 'p.mp4', '2.5*N'))
        self.assertEqual(len(velocity), 120)
        for x, y in velocity[1:]:
            self.assertAlmostEqual(x, 10.0, delta=0.6)
            self.assertAlmostEqual(y, 0.0, delta=0.6)

    def test_a_speed_that_changes_every_frame_is_followed_frame_by_frame(self) -> None:
        velocity: list[tuple[float, float]] = motion_metrics.view_velocity(motion_fixtures.textured_pan(self.folder / 'a.mp4', '0.05*N*N'))
        for frame in range(2, 110):
            self.assertAlmostEqual(velocity[frame][0], 4 * 0.05 * (2 * frame - 1), delta=0.8)

    def test_profile_shift_finds_a_fractional_shift(self) -> None:
        before: list[float] = [math.sin(index / 5.0) + 0.5 * math.sin(index / 13.0) for index in range(200)]
        after: list[float] = [math.sin((index - 3.4) / 5.0) + 0.5 * math.sin((index - 3.4) / 13.0) for index in range(200)]
        self.assertAlmostEqual(motion_metrics.profile_shift(before, after, 10), 3.4, delta=0.15)

    def test_pixel_still_marks_repeated_frames_only(self) -> None:
        moving: list[bool] = motion_metrics.pixel_still(motion_fixtures.textured_pan(self.folder / 'm.mp4', '2*N'))
        repeated: list[bool] = motion_metrics.pixel_still(motion_fixtures.textured_pan(self.folder / 'r.mp4', '2*(N-floor(N/4))'))
        self.assertEqual(len(moving), 120)
        self.assertFalse(any(moving))
        self.assertEqual([index for index, flag in enumerate(repeated) if flag][:3], [4, 8, 12])

    def test_hardware_decode_reads_the_same_frames_as_software(self) -> None:
        clip: Path = media_fixtures.smooth_pan(self.folder / 'h.mp4')
        hardware: tuple = (motion_metrics.decode(clip), motion_metrics.profiles(clip, motion_metrics.COLUMNS, 1), motion_metrics.pixel_still(clip))
        self.assertIn('videotoolbox', motion_metrics.HWACCEL)
        kept: tuple[str, ...] = motion_metrics.HWACCEL
        motion_metrics.HWACCEL = ()
        try:
            software: tuple = (motion_metrics.decode(clip), motion_metrics.profiles(clip, motion_metrics.COLUMNS, 1), motion_metrics.pixel_still(clip))
        finally:
            motion_metrics.HWACCEL = kept
        self.assertEqual(hardware, software)


class FiguresTest(unittest.TestCase):
    def figures(self, velocity: list[tuple[float, float]], **ticks: list[int]) -> dict:
        return motion_metrics.figures(velocity, [False] * len(velocity), 60.0, **ticks)

    def test_human_motion_changes_velocity_on_any_frame(self) -> None:
        for seed in SEEDS:
            found: dict = self.figures(motion_fixtures.human_view(seed))
            self.assertGreater(found['lock_events'], 20, seed)
            self.assertLessEqual(found['lock_share'], lock_bound(found['lock_events']), seed)

    def test_per_tick_rotation_changes_velocity_only_on_the_first_frame_of_a_tick(self) -> None:
        for seed in SEEDS:
            found: dict = self.figures(motion_fixtures.tick_view(seed))
            self.assertGreater(found['lock_share'], lock_bound(found['lock_events']), seed)

    def test_walking_ticks_are_left_out_of_the_tick_lock(self) -> None:
        velocity: list[tuple[float, float]] = motion_fixtures.tick_view(3)
        self.assertEqual(self.figures(velocity, walking=list(range(0, 200)))['lock_events'], 0)

    def test_human_turns_take_longer_the_larger_they_are(self) -> None:
        slopes: list[float] = []
        for seed in SEEDS:
            found: dict = self.figures(motion_fixtures.human_view(seed))
            if found['fitts_spread_bits'] >= 1.5 and len(found['turns']) >= 4:
                slopes.append(found['fitts_slope_ms'])
        self.assertGreater(len(slopes), 60)
        self.assertGreater(sorted(slopes)[len(slopes) // 50], 15.0)

    def test_one_template_for_every_turn_has_no_slope(self) -> None:
        velocity: list[tuple[float, float]] = [(0.0, 0.0)] * 20
        for amplitude in (4.0, 30.0, 8.0, 60.0, 15.0):
            speed: float = amplitude * motion_metrics.PX_PER_DEG / 12
            velocity += [(speed, 0.0)] * 12 + [(0.0, 0.0)] * 20
        found: dict = self.figures(velocity)
        self.assertEqual(len(found['turns']), 5)
        self.assertAlmostEqual(found['fitts_slope_ms'], 0.0, delta=1.0)
        self.assertGreater(found['fitts_spread_bits'], 2.5)

    def test_human_holds_stay_under_nine_tenths_of_a_second(self) -> None:
        for seed in SEEDS:
            self.assertLessEqual(self.figures(motion_fixtures.human_view(seed))['longest_still_s'], 0.9, seed)

    def test_a_held_view_is_still_until_a_one_count_correction(self) -> None:
        count: float = 0.15 * motion_metrics.PX_PER_DEG
        velocity: list[tuple[float, float]] = [(0.0, 0.0)] * 60 + [(count, 0.0)] + [(0.0, 0.0)] * 30 + [(5.0, 0.0)] * 30
        found: dict = self.figures(velocity)
        self.assertAlmostEqual(found['longest_still_s'], 1.0, delta=0.1)
        self.assertEqual(found['longest_still_at_s'], 0.0)

    def test_human_view_is_never_quiet_past_nine_tenths_of_a_second(self) -> None:
        for seed in SEEDS:
            self.assertLessEqual(self.figures(motion_fixtures.human_view(seed))['longest_quiet_s'], motion_metrics.QUIET_LIMIT_S, seed)

    def test_sparse_one_count_steps_are_a_quiet_view(self) -> None:
        count: float = 0.15 * motion_metrics.PX_PER_DEG
        velocity: list[tuple[float, float]] = [(0.0, 0.0)]
        for _ in range(4):
            velocity += [(0.0, 0.0)] * 41 + [(count, 0.0)]
        found: dict = self.figures(velocity)
        self.assertLess(found['longest_still_s'], 0.9)
        self.assertGreater(found['longest_quiet_s'], 2.5)

    def test_quiet_reads_the_frame_trail_view(self) -> None:
        velocity: list[tuple[float, float]] = [(6.0, 0.0)] * 120
        view: list[tuple[float, float]] = [(0.0, 0.0)] * 120
        self.assertGreater(motion_metrics.figures(velocity, [False] * 120, 60.0, view=view)['longest_quiet_s'], 1.9)

    def test_a_slow_creep_counts_as_still(self) -> None:
        self.assertGreater(self.figures([(0.0, 0.0)] + [(0.12, 0.0)] * 120)['longest_still_s'], 1.9)

    def test_menu_frames_are_still_only_when_no_pixel_changed(self) -> None:
        velocity: list[tuple[float, float]] = [(5.0, 0.0)] * 120
        pixels: list[bool] = [False] * 60 + [True] * 60
        found: dict = motion_metrics.figures(velocity, pixels, 60.0, menu=list(range(21, 41)))
        self.assertAlmostEqual(found['longest_still_s'], 1.0, delta=0.05)

    def test_a_flat_speed_pan_is_a_constant_run(self) -> None:
        velocity: list[tuple[float, float]] = [(0.0, 0.0)] * 10 + [(-4.0, 0.0)] * 30 + [(0.0, 0.0)] * 10
        self.assertEqual(self.figures(velocity)['constant_runs'], [[round(10 / 60, 3), 0.5, round(4.0 / motion_metrics.PX_PER_DEG, 3)]])
        for seed in SEEDS:
            self.assertEqual(self.figures(motion_fixtures.human_view(seed))['constant_runs'], [], seed)

    def test_a_repeated_frame_inside_a_turn_is_a_hitch_and_a_held_view_is_not(self) -> None:
        velocity: list[tuple[float, float]] = [(0.0, 0.0)] * 10 + [(8.0, 0.0)] * 5 + [(0.0, 0.0)] + [(16.0, 0.0)] + [(8.0, 0.0)] * 5 + [(0.0, 0.0)] * 10
        pixels: list[bool] = [index < 10 or index == 15 or index > 21 for index in range(len(velocity))]
        self.assertEqual(motion_metrics.figures(velocity, pixels, 60.0)['hitches'], [15])

    def test_a_still_frame_is_a_hitch_exactly_where_the_frame_trail_moved(self) -> None:
        velocity: list[tuple[float, float]] = [(0.0, 0.0)] * 30
        pixels: list[bool] = [index in (4, 12, 13) for index in range(30)]
        moved: list[bool] = [index in (12, 20) for index in range(30)]
        self.assertEqual(motion_metrics.figures(velocity, pixels, 60.0, moved=moved)['hitches'], [12])

    def test_a_still_frame_while_a_menu_opens_is_not_a_hitch(self) -> None:
        # The menu's blurred background holds the picture for a frame although the trail turned under it.
        velocity: list[tuple[float, float]] = [(0.0, 0.0)] * 30
        pixels: list[bool] = [index in (12, 21) for index in range(30)]
        moved: list[bool] = [index in (12, 21) for index in range(30)]
        self.assertEqual(motion_metrics.figures(velocity, pixels, 60.0, menu=[7], moved=moved)['hitches'], [12])

    def test_trail_figures_read_the_opening_hold_the_closing_move_and_repeated_views(self) -> None:
        rows: list[list[float]] = []
        for frame in range(60):
            tick, part = divmod(frame, 3)
            yaw: float = 10.0 + 0.02 * (frame % 2) if frame < 9 else 10.0 + 0.07 * ((frame - 7) // 2)
            if frame >= 48:
                yaw += 0.5 * (frame - 47)
            rows.append([tick, part / 3, yaw, 5.0, 0.0, 0.0])
        found: dict = motion_metrics.trail_figures(rows, 60, 3)
        self.assertAlmostEqual(found['opening_still_s'], 9 / 60, places=3)
        self.assertGreater(found['closing_travel_deg'], 4.0)
        self.assertGreater(found['view_repeat_share'], 0.3)

    def test_a_clip_without_a_frame_trail_has_no_trail_figures(self) -> None:
        self.assertEqual(motion_metrics.trail_figures([], 60, 3), {'opening_still_s': None, 'closing_travel_deg': None, 'view_repeat_share': None})

    def test_turns_come_from_the_frame_trail_when_the_picture_changes_without_a_turn(self) -> None:
        # A vein of blocks vanishing streams image motion; the trail shows the view held, so there is no turn.
        velocity: list[tuple[float, float]] = [(0.0, 0.0)] * 10 + [(60.0, 0.0)] * 12 + [(0.0, 0.0)] * 10
        view: list[tuple[float, float]] = [(0.0, 0.0)] * len(velocity)
        self.assertEqual(motion_metrics.figures(velocity, [False] * len(velocity), 60.0, view=view)['turns'], [])
        self.assertEqual(len(motion_metrics.figures(velocity, [False] * len(velocity), 60.0)['turns']), 1)

    def test_frame_velocity_turns_trail_degrees_into_picture_pixels(self) -> None:
        rows: list[list[float]] = [[0, 0.0, 10.0, 5.0, 0.0, 0.0], [0, 1 / 3, 11.0, 5.0, 0.0, 0.0], [0, 2 / 3, 11.0, 4.0, 0.0, 0.0]]
        found: list[tuple[float, float]] = motion_metrics.frame_velocity(rows, 4, 3)
        self.assertEqual(found[0], (0.0, 0.0))
        self.assertAlmostEqual(abs(found[1][0]), motion_metrics.PX_PER_DEG)
        self.assertAlmostEqual(abs(found[2][1]), motion_metrics.PX_PER_DEG)
        self.assertEqual(found[3], (0.0, 0.0))

    def test_frame_velocity_wraps_yaw_across_the_seam(self) -> None:
        rows: list[list[float]] = [[0, 0.0, 179.5, 0.0, 0.0, 0.0], [0, 1 / 3, -179.5, 0.0, 0.0, 0.0]]
        self.assertAlmostEqual(abs(motion_metrics.frame_velocity(rows, 2, 3)[1][0]), motion_metrics.PX_PER_DEG)

    def test_frame_moves_map_trail_rows_onto_captured_frames(self) -> None:
        rows: list[list[float]] = [[0, 0.0, 10.0, 5.0, 0.0, 0.0], [0, 1 / 3, 10.0, 5.0, 0.0, 0.0], [0, 2 / 3, 10.5, 5.0, 0.0, 0.0],
                                   [1, 0.0, 10.5, 5.0, 0.0, 0.0], [1, 1 / 3, 10.5, 5.0, 40.0, 0.0], [1, 2 / 3, 10.5, 5.0, 40.0, 0.0]]
        self.assertEqual(motion_metrics.frame_moves(rows, 6, 3), [False, False, True, False, True, False])

    def test_a_frame_with_no_trail_row_is_not_judged(self) -> None:
        rows: list[list[float]] = [[0, 0.0, 10.0, 5.0, 0.0, 0.0], [0, 2 / 3, 30.0, 5.0, 0.0, 0.0]]
        self.assertEqual(motion_metrics.frame_moves(rows, 3, 3), [False, False, False])

    def test_an_isolated_spike_is_profile_noise_not_a_turn(self) -> None:
        velocity: list[tuple[float, float]] = [(0.0, 0.0)] * 30 + [(-120.0, 2.0)] + [(0.0, 0.0)] * 30
        self.assertEqual(motion_metrics.despike(velocity)[30], (0.0, 0.0))
        self.assertEqual(self.figures(velocity)['turns'], [])

    def test_a_staircase_survives_the_spike_filter(self) -> None:
        velocity: list[tuple[float, float]] = [(0.0, 0.0)] * 3 + [(20.0, 0.0)] * 3 + [(60.0, 0.0)] * 3 + [(20.0, 0.0)] * 3 + [(0.0, 0.0)] * 3
        self.assertEqual(motion_metrics.despike(velocity), velocity)

    def test_turns_cut_by_either_end_of_the_clip_are_left_out(self) -> None:
        velocity: list[tuple[float, float]] = [(0.0, 0.0)] + [(10.0, 0.0)] * 10 + [(0.0, 0.0)] * 10 + [(10.0, 0.0)] * 10 + [(0.0, 0.0)] * 10 \
            + [(10.0, 0.0)] * 10
        self.assertEqual([turn[0] for turn in self.figures(velocity)['turns']], [round(21 / 60, 3)])

    def test_turns_report_start_length_amplitude_and_peak(self) -> None:
        velocity: list[tuple[float, float]] = [(0.0, 0.0)] * 10 + [(motion_metrics.PX_PER_DEG, 0.0)] * 6 + [(0.0, 0.0)] * 10
        self.assertEqual(self.figures(velocity)['turns'], [[round(10 / 60, 3), 0.1, 6.0, 1.0]])

    def test_pointer_ticks_with_repeated_frames_are_a_hopping_pointer(self) -> None:
        velocity: list[tuple[float, float]] = [(0.0, 0.0)] * 60
        pixels: list[bool] = [index % 3 != 1 for index in range(60)]
        found: dict = motion_metrics.figures(velocity, pixels, 60.0, menu=list(range(0, 21)), cursor=list(range(5, 15)))
        self.assertEqual(found['pointer_frames'], 30)
        self.assertAlmostEqual(found['pointer_held_share'], 2 / 3, delta=0.01)

    def test_tick_frames_maps_a_tick_to_the_frames_that_show_it(self) -> None:
        self.assertEqual(motion_metrics.tick_frames([2], 3, 100), {4, 5, 6})
        self.assertEqual(motion_metrics.tick_frames([2], 3, 100, 1), set(range(1, 10)))


class SnapCandidatesTest(unittest.TestCase):
    def test_a_spike_in_a_busy_scene_is_ignored(self) -> None:
        step: list[float] = [1.0] * 20 + [40.0] + [1.0] * 20
        self.assertEqual(motion_metrics.snap_candidates(step, [1.0] * 41, 20.0), [21])
        self.assertEqual(motion_metrics.snap_candidates(step, [4.0] * 41, 20.0), [])

    def test_a_spike_that_does_not_settle_is_not_a_snap(self) -> None:
        step: list[float] = [1.0] * 20 + [40.0, 30.0, 25.0] + [1.0] * 20
        self.assertEqual(motion_metrics.snap_candidates(step, [1.0] * 43, 20.0), [])

    def test_a_rising_motion_is_not_a_snap(self) -> None:
        step: list[float] = [1.0] * 20 + [15.0, 25.0, 40.0] + [1.0] * 20
        self.assertEqual(motion_metrics.snap_candidates(step, [1.0] * 43, 20.0), [])

    def test_the_settle_window_is_a_tenth_of_a_second(self) -> None:
        step: list[float] = [0.3] * 60 + [40.0] + [30.0] * 5 + [0.3] * 60
        self.assertEqual(motion_metrics.snap_candidates(step, [0.9] * len(step), 60.0), [61])
        self.assertEqual(motion_metrics.snap_candidates(step, [0.9] * len(step), 20.0), [])


if __name__ == '__main__':
    unittest.main()
