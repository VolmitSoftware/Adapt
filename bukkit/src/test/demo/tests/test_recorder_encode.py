import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

ROOT = Path(__file__).resolve().parents[5]
sys.path.insert(0, str(ROOT / 'bukkit' / 'src' / 'test' / 'demo'))
from recorder import encode


def capture(path: Path, seconds: float = 1.0, fps: int = 60) -> None:
    subprocess.run(['ffmpeg', '-nostdin', '-v', 'error', '-y', '-f', 'lavfi', '-i', f'testsrc2=size=320x180:rate={fps}',
                    '-f', 'lavfi', '-i', 'sine=frequency=440', '-t', str(seconds), '-c:v', 'libx264', '-preset', 'ultrafast',
                    '-c:a', 'aac', '-pix_fmt', 'yuv420p', str(path)], check=True)


class CommandTest(unittest.TestCase):
    def test_final_is_h264_crf18_60fps_faststart_without_audio(self) -> None:
        joined = ' '.join(encode.final_command(Path('/in.mp4'), Path('/out.mp4')))
        for part in ('-c:v libx264', '-crf 18', '-r 60', '-fps_mode cfr', '-movflags +faststart', '-an', '-pix_fmt yuv420p'):
            self.assertIn(part, joined)

    def test_webm_is_vp9_with_four_second_keyframes_at_source_rate(self) -> None:
        joined = ' '.join(encode.webm_command(Path('/in.mp4'), Path('/out.webm'), 30, 60))
        for part in ('-c:v libvpx-vp9', '-b:v 0', '-crf 30', '-g 240', '-an', '-fps_mode passthrough'):
            self.assertIn(part, joined)
        self.assertNotIn('-threads', joined)

    def test_webm_climbs_the_crf_ladder_until_it_fits(self) -> None:
        with tempfile.TemporaryDirectory() as folder:
            source = Path(folder) / 'in.mp4'
            source.write_bytes(b'x')
            target = Path(folder) / 'out.webm'
            used = []

            def run(command, check):
                used.append(int(command[command.index('-crf') + 1]))
                Path(command[-1]).write_bytes(b'v' * (100 if used[-1] >= 33 else 1000))

            info = {'codec': 'h264', 'rate': '60/1', 'fps': 60.0, 'frames': 60, 'width': 320, 'height': 180}
            with mock.patch.object(encode.subprocess, 'run', side_effect=run), \
                    mock.patch.object(encode, 'probe', side_effect=[info, dict(info, codec='vp9')]):
                sidecar = encode.webm(source, target, limit=500)
            self.assertEqual(used, [27, 30, 33])
            self.assertEqual((sidecar['crf'], sidecar['size']), (33, 100))

    def test_webm_fails_when_no_crf_fits(self) -> None:
        with tempfile.TemporaryDirectory() as folder:
            source = Path(folder) / 'in.mp4'
            source.write_bytes(b'x')
            info = {'codec': 'h264', 'rate': '60/1', 'fps': 60.0, 'frames': 60, 'width': 320, 'height': 180}
            with mock.patch.object(encode.subprocess, 'run', side_effect=lambda command, check: Path(command[-1]).write_bytes(b'v' * 10)), \
                    mock.patch.object(encode, 'probe', return_value=info):
                with self.assertRaises(ValueError):
                    encode.webm(source, Path(folder) / 'out.webm', limit=5)
            self.assertFalse((Path(folder) / 'out.partial.webm').exists())


class FfmpegTest(unittest.TestCase):
    def test_final_and_webm_keep_every_frame_at_60fps(self) -> None:
        with tempfile.TemporaryDirectory() as folder:
            source = Path(folder) / 'capture.mp4'
            capture(source)
            result = encode.final(source, Path(folder) / 'final.mp4')
            self.assertEqual((result['codec'], result['rate'], result['frames']), ('h264', '60/1', 60))
            self.assertTrue(encode.faststart(Path(folder) / 'final.mp4'))
            self.assertEqual(result['sha256'], encode.digest(Path(folder) / 'final.mp4'))
            audio = subprocess.check_output(['ffprobe', '-v', 'error', '-select_streams', 'a', '-show_entries', 'stream=index',
                                             '-of', 'csv=p=0', str(Path(folder) / 'final.mp4')])
            self.assertEqual(audio.strip(), b'')
            sidecar = encode.webm(Path(folder) / 'final.mp4', Path(folder) / 'docs.webm')
            self.assertEqual((sidecar['crf'], sidecar['frames'], sidecar['fps']), (27, 60, 60.0))
            self.assertEqual(sidecar['source'], result['sha256'])

    @mock.patch.dict('os.environ', {'ADAPT_DEMO_NATIVE_MP4': '1'})
    def test_native_master_preserves_video_packets_and_removes_audio(self) -> None:
        with tempfile.TemporaryDirectory() as folder:
            source = Path(folder) / 'capture.mp4'
            target = Path(folder) / 'master.mp4'
            capture(source, 0.5)
            result = encode.final(source, target)
            self.assertEqual(result['frames'], 30)
            self.assertTrue(encode.faststart(target))
            def packets(path: Path) -> bytes:
                return subprocess.check_output(['ffmpeg', '-v', 'error', '-i', str(path), '-map', '0:v:0',
                                                '-c:v', 'copy', '-f', 'hash', '-hash', 'sha256', '-'])
            self.assertEqual(packets(source), packets(target))
            streams = subprocess.check_output(['ffprobe', '-v', 'error', '-show_entries', 'stream=codec_type',
                                               '-of', 'csv=p=0', str(target)])
            self.assertEqual(streams.strip(), b'video')

    def test_faststart_rejects_moov_at_the_end(self) -> None:
        with tempfile.TemporaryDirectory() as folder:
            source = Path(folder) / 'capture.mp4'
            capture(source, 0.2)
            self.assertFalse(encode.faststart(source))


if __name__ == '__main__':
    unittest.main()
