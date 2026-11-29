import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[5]
sys.path.insert(0, str(ROOT / 'bukkit' / 'src' / 'test' / 'demo'))
sys.path.insert(0, str(Path(__file__).resolve().parent))
import media_fixtures
import media_verify


class VerifyTest(unittest.TestCase):
    def setUp(self) -> None:
        self.scratch: tempfile.TemporaryDirectory = tempfile.TemporaryDirectory()
        self.folder: Path = Path(self.scratch.name)

    def tearDown(self) -> None:
        self.scratch.cleanup()

    def test_a_moving_lit_clip_passes(self) -> None:
        verdict: media_verify.Verdict = media_verify.verify(media_fixtures.motion_clip(self.folder / 'm.mp4'), 3.0, min_fps=27)
        self.assertTrue(verdict.ok, verdict.reasons)
        self.assertEqual(len(verdict.mean_luma), 8)
        self.assertGreater(verdict.motion, media_verify.MOTION_FLOOR)

    def test_a_black_clip_is_rejected(self) -> None:
        verdict: media_verify.Verdict = media_verify.verify(media_fixtures.black_clip(self.folder / 'b.mp4'), 3.0)
        self.assertFalse(verdict.ok)
        self.assertTrue(any(reason.startswith('black') for reason in verdict.reasons))
        self.assertLess(min(verdict.mean_luma), media_verify.LUMA_FLOOR)

    def test_a_frozen_clip_is_rejected(self) -> None:
        verdict: media_verify.Verdict = media_verify.verify(media_fixtures.frozen_clip(self.folder / 'f.mp4'), 3.0)
        self.assertFalse(verdict.ok)
        self.assertTrue(any(reason.startswith('frozen') for reason in verdict.reasons))
        self.assertLess(verdict.motion, media_verify.MOTION_FLOOR)

    def test_duration_outside_the_range_is_rejected(self) -> None:
        clip: Path = media_fixtures.motion_clip(self.folder / 'm.mp4')
        self.assertTrue(any(reason.startswith('duration') for reason in media_verify.verify(clip, 20.0).reasons))
        self.assertTrue(any(reason.startswith('duration') for reason in media_verify.verify(clip, 0.5).reasons))
        self.assertTrue(media_verify.verify(clip, 2.0, tolerance=(0.5, 2.0)).ok)

    def test_a_low_frame_rate_is_rejected_when_required(self) -> None:
        clip: Path = media_fixtures.motion_clip(self.folder / 'm.mp4')
        self.assertTrue(any(reason.startswith('frame rate') for reason in media_verify.verify(clip, 3.0, min_fps=60).reasons))
        self.assertTrue(media_verify.verify(clip, 3.0).ok)


if __name__ == '__main__':
    unittest.main()
