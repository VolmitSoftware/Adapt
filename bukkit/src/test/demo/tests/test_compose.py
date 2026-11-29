import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[5]
sys.path.insert(0, str(ROOT / 'bukkit' / 'src' / 'test' / 'demo'))
sys.path.insert(0, str(Path(__file__).resolve().parent))
import compose
import contact_sheet
import media_fixtures
import media_verify


def dimensions(clip: Path) -> tuple[int, int]:
    result: subprocess.CompletedProcess = subprocess.run(
        [str(media_verify.FFPROBE), '-v', 'error', '-select_streams', 'v:0', '-show_entries', 'stream=width,height', '-of', 'json', str(clip)],
        capture_output=True, text=True, check=True)
    stream: dict = json.loads(result.stdout)['streams'][0]
    return stream['width'], stream['height']


class ComposeTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls.scratch: tempfile.TemporaryDirectory = tempfile.TemporaryDirectory()
        cls.folder: Path = Path(cls.scratch.name)
        cls.short: Path = media_fixtures.motion_clip(cls.folder / 'short.mp4', 3.0)
        cls.long: Path = media_fixtures.make_clip(cls.folder / 'long.mp4', media_fixtures.MOTION.replace('T*3', 'T*7'), 4.0)
        cls.cache: Path = cls.folder / 'labels'

    @classmethod
    def tearDownClass(cls) -> None:
        cls.scratch.cleanup()

    def test_the_pair_is_1920_by_540_and_as_long_as_the_longer_aligned_half(self) -> None:
        target: Path = compose.compose_pair(self.short, self.long, 1.0, 3.0, ('Left', 'Right'), self.folder / 'pair.webm', label_cache=self.cache)
        self.assertEqual(dimensions(target), (1920, 540))
        expected: float = max(compose.aligned_length(3.0, 1.0), compose.aligned_length(4.0, 3.0))
        self.assertAlmostEqual(media_verify.probe(target)[0], expected, delta=0.15)

    def test_markers_sit_at_two_seconds_in_both_halves(self) -> None:
        self.assertAlmostEqual(compose.aligned_length(3.0, 1.0), 4.0)
        self.assertAlmostEqual(compose.aligned_length(4.0, 3.0), 3.0)
        command: list[str] = compose.pair_command(self.short, self.long, 1.0, 3.0, Path('a.png'), Path('b.png'), 4.0, (4.0, 3.0), Path('o.webm'), 32)
        graph: str = command[command.index('-filter_complex') + 1]
        self.assertIn('tpad=start_mode=clone:start_duration=1.000000', graph)
        self.assertIn('trim=start=1.000000', graph)
        self.assertIn('tpad=stop_mode=clone:stop_duration=1.000000', graph)

    def test_labels_are_cached_by_text(self) -> None:
        first: Path = compose.label_png('Swords + Chronos', self.cache)
        stamp: int = first.stat().st_mtime_ns
        self.assertEqual(compose.label_png('Swords + Chronos', self.cache), first)
        self.assertEqual(first.stat().st_mtime_ns, stamp)
        self.assertNotEqual(compose.label_png('Chronos + Swords', self.cache), first)


class ContactSheetTest(unittest.TestCase):
    def test_sheet_is_three_by_two_and_review_frames_are_full_size(self) -> None:
        with tempfile.TemporaryDirectory() as scratch:
            folder: Path = Path(scratch)
            clip: Path = media_fixtures.motion_clip(folder / 'c.mp4', 4.0)
            sheet: Path = contact_sheet.contact_sheet(clip, 1.5, folder / 'out' / 'sheet.png')
            self.assertEqual(dimensions(sheet), (1920, 720))
            frames: list[Path] = contact_sheet.review_frames(clip, 3, folder / 'review')
            self.assertEqual([dimensions(frame) for frame in frames], [(320, 180)] * 3)

    def test_times_without_a_marker_are_evenly_spaced(self) -> None:
        times: list[float] = contact_sheet.sheet_times(10.0, None)
        self.assertEqual(len(times), 6)
        self.assertAlmostEqual(times[1], 2.0)


if __name__ == '__main__':
    unittest.main()
