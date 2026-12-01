import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[5]
sys.path.insert(0, str(ROOT / 'bukkit' / 'src' / 'test' / 'demo'))
sys.path.insert(0, str(Path(__file__).resolve().parent))
import contact_sheet
import media_fixtures
import media_verify


def dimensions(clip: Path) -> tuple[int, int]:
    result: subprocess.CompletedProcess = subprocess.run(
        [str(media_verify.FFPROBE), '-v', 'error', '-select_streams', 'v:0', '-show_entries', 'stream=width,height', '-of', 'json', str(clip)],
        capture_output=True, text=True, check=True)
    stream: dict = json.loads(result.stdout)['streams'][0]
    return stream['width'], stream['height']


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
