import os
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

ROOT = Path(__file__).resolve().parents[5]
sys.path.insert(0, str(ROOT / 'bukkit' / 'src' / 'test' / 'demo'))
import finals
import ledger

KEY: str = 'adapt-assets/demos/sword/slash.abc1234-pov.webm'


class FinalsTest(unittest.TestCase):
    def setUp(self) -> None:
        self.scratch: tempfile.TemporaryDirectory = tempfile.TemporaryDirectory()
        self.folder: Path = Path(self.scratch.name)
        self.patch = mock.patch.dict(os.environ, {finals.FINALS_ENV: str(self.folder / 'finals'), finals.BUCKET_ENV: 'media:clips',
                                                  finals.PUBLIC_ENV: 'https://media.example.com'})
        self.patch.start()
        self.clip: Path = self.folder / 'clip.webm'
        self.clip.write_bytes(b'clip-one')

    def tearDown(self) -> None:
        self.patch.stop()
        self.scratch.cleanup()

    def ready_row(self) -> dict:
        info: dict = finals.store(self.clip, KEY)
        return {'id': 'a', 'status': 'ready', 'finals': [info]}

    def test_store_copies_to_the_key_and_reports_hash_and_size(self) -> None:
        info: dict = finals.store(self.clip, KEY)
        self.assertEqual(Path(info['path']), self.folder / 'finals' / KEY)
        self.assertEqual(info['bytes'], 8)
        self.assertEqual(len(info['sha256']), 64)
        self.assertFalse(list((self.folder / 'finals').rglob('*.part')))
        self.assertEqual(finals.du(), 8)

    def test_store_is_idempotent_for_identical_content(self) -> None:
        self.assertEqual(finals.store(self.clip, KEY), finals.store(self.clip, KEY))

    def test_store_refuses_a_different_file_at_the_same_key(self) -> None:
        finals.store(self.clip, KEY)
        other: Path = self.folder / 'other.webm'
        other.write_bytes(b'clip-two')
        with self.assertRaises(FileExistsError):
            finals.store(other, KEY)
        self.assertEqual((self.folder / 'finals' / KEY).read_bytes(), b'clip-one')

    def test_upload_is_blocked_without_the_named_remote(self) -> None:
        row: dict = self.ready_row()
        with mock.patch.object(finals, 'has_remote', return_value=False), mock.patch.object(subprocess, 'run') as run:
            report: finals.UploadReport = finals.upload([row], dry_run=False)
        self.assertEqual(report.blocked, 'blocked: rclone has no remote media')
        self.assertEqual((report.commands, report.uploaded), ([], []))
        run.assert_not_called()

    def test_upload_is_blocked_without_an_explicit_destination(self) -> None:
        row: dict = self.ready_row()
        for unset in (finals.BUCKET_ENV, finals.PUBLIC_ENV):
            with mock.patch.dict(os.environ, {unset: ''}), mock.patch.object(finals, 'has_remote', return_value=True), \
                    mock.patch.object(subprocess, 'run') as run:
                report: finals.UploadReport = finals.upload([row], dry_run=False)
            self.assertEqual(report.blocked, 'blocked: set ' + finals.BUCKET_ENV + ' and ' + finals.PUBLIC_ENV)
            run.assert_not_called()
        with mock.patch.dict(os.environ, {finals.BUCKET_ENV: ''}), self.assertRaises(ValueError):
            finals.upload_command(Path(row['finals'][0]['path']), KEY)

    def test_has_remote_reads_the_remote_list(self) -> None:
        listing: subprocess.CompletedProcess = subprocess.CompletedProcess([], 0, stdout='gdrive:\nmedia:\n')
        with mock.patch.object(finals.shutil, 'which', return_value='/usr/bin/rclone'), mock.patch.object(subprocess, 'run', return_value=listing):
            self.assertTrue(finals.has_remote('media:'))
        with mock.patch.object(finals.shutil, 'which', return_value='/usr/bin/rclone'), mock.patch.object(subprocess, 'run', return_value=subprocess.CompletedProcess([], 0, stdout='gdrive:\n')):
            self.assertFalse(finals.has_remote('media:'))

    def test_dry_run_lists_the_exact_commands_and_changes_nothing(self) -> None:
        row: dict = self.ready_row()
        with mock.patch.object(finals, 'has_remote', return_value=True), mock.patch.object(subprocess, 'run') as run:
            report: finals.UploadReport = finals.upload([row], dry_run=True)
        run.assert_not_called()
        self.assertEqual(report.commands[0], ['rclone', 'copy', row['finals'][0]['path'], 'media:clips/' + KEY.rsplit('/', 1)[0],
                                              '--immutable', '--header-upload', 'Content-Type: video/webm', '--header-upload', 'Cache-Control: public, max-age=86400'])
        self.assertEqual(report.uploaded, [])

    def test_upload_verifies_then_marks_uploaded_and_prune_deletes_only_verified(self) -> None:
        row: dict = self.ready_row()
        book: ledger.Ledger = ledger.Ledger(self.folder / 'ledger.jsonl')
        book.sync([row])
        listing: str = '[{"Size": 8, "Hashes": {}}]'
        with mock.patch.object(finals, 'has_remote', return_value=True), mock.patch.object(finals, 'serves_video', return_value=True), \
                mock.patch.object(subprocess, 'run') as run:
            run.side_effect = [subprocess.CompletedProcess([], 0, stdout='', stderr=''), subprocess.CompletedProcess([], 0, stdout=listing, stderr='')]
            report: finals.UploadReport = finals.upload([row], dry_run=False, store_ledger=book)
        self.assertEqual(report.uploaded, [KEY])
        uploaded: dict = book.get('a')
        self.assertEqual((uploaded['status'], uploaded['upload_verified'], uploaded['urls']), ('uploaded', True, ['https://media.example.com/' + KEY]))
        with self.assertRaises(ValueError):
            finals.prune_uploaded([row])
        self.assertTrue(Path(row['finals'][0]['path']).is_file())
        self.assertEqual(finals.prune_uploaded([uploaded]), [Path(row['finals'][0]['path'])])
        self.assertFalse(Path(row['finals'][0]['path']).exists())

    def test_a_size_mismatch_is_not_marked_uploaded(self) -> None:
        row: dict = self.ready_row()
        with mock.patch.object(finals, 'has_remote', return_value=True), mock.patch.object(subprocess, 'run') as run:
            run.side_effect = [subprocess.CompletedProcess([], 0, stdout='', stderr=''), subprocess.CompletedProcess([], 0, stdout='[{"Size": 3}]', stderr='')]
            self.assertEqual(finals.upload([row], dry_run=False).uploaded, [])

    def test_rows_stay_ready_when_the_public_url_does_not_serve_a_video(self) -> None:
        row: dict = self.ready_row()
        book: ledger.Ledger = ledger.Ledger(self.folder / 'ledger.jsonl')
        book.sync([row])
        with mock.patch.object(finals, 'has_remote', return_value=True), mock.patch.object(finals, 'serves_video', return_value=False), \
                mock.patch.object(subprocess, 'run') as run:
            run.side_effect = [subprocess.CompletedProcess([], 0, stdout='', stderr=''), subprocess.CompletedProcess([], 0, stdout='[{"Size": 8, "Hashes": {}}]', stderr='')]
            report: finals.UploadReport = finals.upload([row], dry_run=False, store_ledger=book)
        self.assertTrue(str(report.blocked).startswith('blocked: https://media.example.com/'))
        self.assertEqual(book.get('a')['status'], 'ready')

    def test_a_key_outside_the_adapt_folder_is_refused(self) -> None:
        with self.assertRaises(ValueError):
            finals.upload_command(Path('/x/slash.webm'), 'gloss-assets/slash.webm')


if __name__ == '__main__':
    unittest.main()
