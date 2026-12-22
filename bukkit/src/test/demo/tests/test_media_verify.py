import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[5]
sys.path.insert(0, str(ROOT / 'bukkit' / 'src' / 'test' / 'demo'))
sys.path.insert(0, str(Path(__file__).resolve().parent))
import media_fixtures
import media_verify
import motion_fixtures
import motion_metrics

SEEDS: range = range(200)


def clean(**changes: object) -> dict:
    metrics: dict = {'fps': 60.0, 'frames': 120, 'luma': [120.0] * 8, 'snaps': [], 'screen_changes': [], 'lock_events': 60, 'lock_share': 0.33,
                     'turns': [[0.4, 0.3, 20.0, 1.0]], 'fitts_slope_ms': None, 'fitts_spread_bits': 0.0, 'longest_still_s': 0.5,
                     'longest_still_at_s': 0.0, 'longest_quiet_s': 0.5, 'longest_quiet_at_s': 0.0, 'constant_runs': [], 'hitches': [], 'pointer_frames': 0, 'pointer_held_share': 0.0,
                     'opening_still_s': 0.05, 'closing_travel_deg': 1.0, 'view_repeat_share': 0.0}
    metrics.update(changes)
    return metrics


def capture(frames: int = 120, dropped: int = 0) -> dict:
    return {'frames': frames, 'ticks': frames // 3, 'dropped': dropped, 'fps': 60}


def starts(reasons: list[str], prefix: str) -> bool:
    return any(reason.startswith(prefix) for reason in reasons)


def mentions(reasons: list[str], text: str) -> bool:
    return any(text in reason for reason in reasons)


def synthetic(velocity: list[tuple[float, float]]) -> dict:
    found: dict = motion_metrics.figures(velocity, [False] * len(velocity), 60.0)
    return clean(frames=len(velocity), **found)


class JudgeTest(unittest.TestCase):
    def test_a_clean_clip_has_no_reasons(self) -> None:
        self.assertEqual(media_verify.judge(clean(), 40, {}, capture()), [])

    def test_below_sixty_fps_fails(self) -> None:
        self.assertTrue(starts(media_verify.judge(clean(fps=30.0, frames=60), 20, {}, capture(60)), 'frame rate'))

    def test_the_frame_count_must_be_three_per_tick(self) -> None:
        self.assertTrue(starts(media_verify.judge(clean(frames=119), 40, {}, capture()), 'frame count'))

    def test_any_dropped_frame_fails(self) -> None:
        self.assertTrue(starts(media_verify.judge(clean(frames=1200), 400, {}, capture(1200, 1)), 'dropped 1 of 1200'))

    def test_the_dropped_reason_names_the_repeated_frames(self) -> None:
        held: dict = dict(capture(120, 2), repeats=[5, 9])
        self.assertTrue(starts(media_verify.judge(clean(), 40, {}, held), 'dropped 2 of 120 frames (frames 5, 9 repeat the one before)'))

    def test_a_quiet_view_fails_unless_static(self) -> None:
        quiet: dict = clean(longest_quiet_s=1.1, longest_quiet_at_s=4.2)
        self.assertTrue(starts(media_verify.judge(quiet, 40, {}, capture()), 'view quiet for 1.10 s from 4.20 s'))
        self.assertEqual(media_verify.judge(quiet, 40, {}, capture(), static=True), [])
        self.assertEqual(media_verify.judge(clean(longest_quiet_s=0.9), 40, {}, capture()), [])

    def test_a_repeated_frame_while_the_view_moves_fails(self) -> None:
        self.assertTrue(mentions(media_verify.judge(clean(hitches=[17]), 40, {}, capture()), 'frame 17 repeats'))

    def test_tick_locked_velocity_fails_above_three_deviations(self) -> None:
        self.assertEqual(media_verify.judge(clean(lock_events=100, lock_share=0.47), 40, {}, capture()), [])
        self.assertTrue(mentions(media_verify.judge(clean(lock_events=100, lock_share=0.49), 40, {}, capture()), 'tick boundary'))
        self.assertEqual(media_verify.judge(clean(lock_events=9, lock_share=1.0), 40, {}, capture()), [])

    def test_turns_of_one_length_for_every_amplitude_fail(self) -> None:
        turns: list[list[float]] = [[1.0, 0.2, amplitude, 1.0] for amplitude in (4.0, 9.0, 30.0, 60.0)]
        self.assertTrue(mentions(media_verify.judge(clean(turns=turns, fitts_slope_ms=3.0, fitts_spread_bits=3.0), 40, {}, capture()), 'Fitts'))
        self.assertEqual(media_verify.judge(clean(turns=turns, fitts_slope_ms=40.0, fitts_spread_bits=3.0), 40, {}, capture()), [])
        self.assertEqual(media_verify.judge(clean(turns=turns, fitts_slope_ms=3.0, fitts_spread_bits=1.2), 40, {}, capture()), [])

    def test_a_view_still_past_nine_tenths_of_a_second_fails_unless_static(self) -> None:
        self.assertEqual(media_verify.judge(clean(longest_still_s=0.9), 40, {}, capture()), [])
        self.assertTrue(starts(media_verify.judge(clean(longest_still_s=0.95, longest_still_at_s=4.0), 40, {}, capture()), 'view still for 0.95 s from 4.00 s'))
        self.assertEqual(media_verify.judge(clean(longest_still_s=5.0), 40, {}, capture(), static=True), [])

    def test_a_constant_speed_pan_fails(self) -> None:
        self.assertTrue(starts(media_verify.judge(clean(constant_runs=[[1.0, 0.4, 0.3]]), 40, {}, capture()), 'constant-speed pan of 0.40 s at 18 deg/s'))

    def test_opening_on_a_turn_fails(self) -> None:
        self.assertTrue(starts(media_verify.judge(clean(turns=[[0.07, 0.2, 9.0, 1.0]]), 40, {}, capture()), 'opens with a turn at 0.07 s'))

    def test_a_fast_large_turn_beside_the_payoff_fails_unless_the_ability_moves_the_player(self) -> None:
        fast: dict = clean(turns=[[0.4, 0.3, 20.0, 1.0], [1.6, 0.3, 40.0, 3.0]])
        self.assertTrue(mentions(media_verify.judge(fast, 40, {'trigger': 40}, capture()), 'of trigger'))
        self.assertTrue(mentions(media_verify.judge(fast, 40, {'result': 30}, capture()), 'of result'))
        self.assertEqual(media_verify.judge(fast, 40, {'trigger': 40}, capture(), calm=False), [])
        self.assertEqual(media_verify.judge(fast, 40, {'trigger': 5}, capture()), [])
        slow: dict = clean(turns=[[0.4, 0.3, 20.0, 1.0], [1.6, 0.6, 40.0, 1.6]])
        self.assertEqual(media_verify.judge(slow, 40, {'trigger': 40}, capture()), [])

    def test_a_clip_that_opens_on_a_held_view_fails(self) -> None:
        self.assertTrue(starts(media_verify.judge(clean(opening_still_s=0.4), 40, {}, capture()), 'opens on a held view for 0.40 s'))
        self.assertEqual(media_verify.judge(clean(opening_still_s=None), 40, {}, capture()), [])
        self.assertEqual(media_verify.judge(clean(opening_still_s=0.4), 40, {}, capture(), static=True), [])

    def test_a_clip_that_ends_inside_a_fresh_move_fails(self) -> None:
        self.assertTrue(starts(media_verify.judge(clean(closing_travel_deg=6.0), 40, {}, capture()), 'ends 6.0 deg into a move'))

    def test_an_observer_view_that_steps_between_repeated_frames_fails(self) -> None:
        stepping: dict = clean(view_repeat_share=0.3)
        self.assertTrue(starts(media_verify.judge(stepping, 40, {}, capture(), observer=True), 'observer view repeats on 30% of frames'))
        self.assertEqual(media_verify.judge(stepping, 40, {}, capture()), [])

    def test_a_pointer_that_moves_per_tick_fails(self) -> None:
        self.assertTrue(starts(media_verify.judge(clean(pointer_frames=30, pointer_held_share=0.67), 40, {}, capture()), 'pointer holds still'))
        self.assertEqual(media_verify.judge(clean(pointer_frames=30, pointer_held_share=0.1), 40, {}, capture()), [])

    def test_a_snap_far_from_every_mark_fails(self) -> None:
        reasons: list[str] = media_verify.judge(clean(snaps=[90]), 40, {'trigger': 10}, capture())
        self.assertTrue(starts(reasons, 'snap'))
        self.assertIn('tick 30', reasons[0])

    def test_a_snap_within_ten_ticks_of_a_mark_passes(self) -> None:
        self.assertEqual(media_verify.judge(clean(snaps=[90]), 40, {'trigger': 20}, capture()), [])

    def test_screen_change_near_a_trail_screen_tick_passes(self) -> None:
        self.assertEqual(media_verify.judge(clean(screen_changes=[30]), 40, {}, capture(), screens=[11]), [])
        self.assertTrue(starts(media_verify.judge(clean(screen_changes=[30]), 40, {}, capture(), screens=[]), 'snap'))

    def test_snap_at_a_trail_screen_close_passes(self) -> None:
        self.assertEqual(media_verify.judge(clean(snaps=[90]), 40, {'trigger': 5}, capture(), screens=[31]), [])

    def test_mostly_dark_samples_are_black(self) -> None:
        self.assertTrue(starts(media_verify.judge(clean(luma=[2.0] * 5 + [100.0] * 3), 40, {}, capture()), 'black'))


class HumanMotionTest(unittest.TestCase):
    """The checks follow from the version 2 kinematics: motion built to them passes, the pilot's per-tick motion fails."""

    def test_human_motion_passes_every_motion_check(self) -> None:
        failed: list[tuple[int, list[str]]] = []
        for seed in SEEDS:
            reasons: list[str] = media_verify.motion_reasons(synthetic(motion_fixtures.human_view(seed)), {}, 60.0, static=False, calm=True)
            if reasons:
                failed.append((seed, reasons))
        self.assertLessEqual(len(failed), 2, failed)

    def test_per_tick_motion_fails_the_tick_lock(self) -> None:
        for seed in SEEDS:
            reasons: list[str] = media_verify.motion_reasons(synthetic(motion_fixtures.tick_view(seed)), {}, 60.0, static=False, calm=True)
            self.assertTrue(mentions(reasons, 'tick boundary'), seed)


class VerifyClipTest(unittest.TestCase):
    def setUp(self) -> None:
        self.scratch: tempfile.TemporaryDirectory = tempfile.TemporaryDirectory()
        self.folder: Path = Path(self.scratch.name)

    def tearDown(self) -> None:
        self.scratch.cleanup()

    def test_a_moving_sixty_fps_clip_passes(self) -> None:
        clip: Path = motion_fixtures.textured_pan(self.folder / 'p.mp4', '9*N/60+4*sin(N/7)+1.5*sin(N/2.3)')
        verdict: media_verify.Verdict = media_verify.verify(clip, 40, {}, capture())
        self.assertTrue(verdict.ok, verdict.reasons)
        self.assertEqual(verdict.metrics['frames'], 120)

    def test_a_one_frame_jump_away_from_marks_fails(self) -> None:
        clip: Path = media_fixtures.jump_pan(self.folder / 'j.mp4', 60)
        self.assertTrue(starts(media_verify.verify(clip, 40, {'trigger': 5}, capture()).reasons, 'snap'))

    def test_a_frozen_clip_fails(self) -> None:
        verdict: media_verify.Verdict = media_verify.verify(media_fixtures.frozen(self.folder / 'f.mp4'), 50, {}, capture(150))
        self.assertTrue(starts(verdict.reasons, 'view still for 2.50 s'), verdict.reasons)

    def test_a_flat_pan_fails(self) -> None:
        verdict: media_verify.Verdict = media_verify.verify(motion_fixtures.textured_pan(self.folder / 'c.mp4', '1.5*N'), 40, {}, capture())
        self.assertTrue(starts(verdict.reasons, 'constant-speed pan'), verdict.reasons)

    def test_a_repeated_frame_in_a_pan_fails(self) -> None:
        clip: Path = motion_fixtures.textured_pan(self.folder / 'd.mp4', '3*(N-eq(N,37))+4*sin((N-eq(N,37))/7)')
        self.assertTrue(mentions(media_verify.verify(clip, 40, {}, capture()).reasons, 'capture hitch'))

    def test_a_twenty_fps_clip_fails(self) -> None:
        verdict: media_verify.Verdict = media_verify.verify(media_fixtures.smooth_pan(self.folder / 's.mp4', fps=20), 40, {}, capture())
        self.assertTrue(starts(verdict.reasons, 'frame rate'))
        self.assertTrue(starts(verdict.reasons, 'frame count'))

    def test_a_black_clip_fails(self) -> None:
        self.assertTrue(starts(media_verify.verify(media_fixtures.black(self.folder / 'b.mp4'), 40, {}, capture()).reasons, 'black'))

    def test_green_corruption_fails(self) -> None:
        verdict: media_verify.Verdict = media_verify.verify(media_fixtures.green(self.folder / 'g.mp4'), 40, {}, capture())
        self.assertTrue(any('saturated green' in reason for reason in verdict.reasons), verdict.reasons)


if __name__ == '__main__':
    unittest.main()
