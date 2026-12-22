import hashlib
import json
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import film_library


class FilmLibraryTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name)
        (self.root / 'demo.mp4').write_bytes(b'clip')
        self.clip = dict(file='demo.mp4', category='Adaptations', gameplay_id='base:demo', fps=60, frames=75, width=1920,
                         height=1080, passed=True, assertions=['PASS a check'], name='</script>Example',
                         sha256=hashlib.sha256(b'clip').hexdigest())

    def test_index_escapes_closing_tags_and_preserves_the_manifest(self):
        film_library.publish(self.root, [self.clip], {'base:demo': dict(name='Demo')}, set(), set())
        self.assertNotIn('</script>Example', (self.root / 'index.html').read_text())
        self.assertEqual(json.loads((self.root / 'clips.json').read_text()), [self.clip])
        self.assertIn('passed', (self.root / 'coverage.tsv').read_text())

    def test_only_links_to_available_films(self):
        (self.root / 'in-motion.mp4').write_bytes(b'highlights')
        (self.root / 'three-views.mp4').write_bytes(b'comparison')
        film_library.publish(self.root, [self.clip], {'base:demo': dict(name='Demo')}, set(), set())
        page = (self.root / 'index.html').read_text()
        self.assertIn('href="in-motion.mp4"', page)
        self.assertIn('href="three-views.mp4"', page)
        self.assertNotIn('href="masteries.mp4"', page)

    def test_gallery_links_the_directory_and_encodes_local_filenames(self):
        (self.root / 'Stealth comparison.mp4').write_bytes(b'comparison')
        (self.root / 'Mutation videos.xlsx').write_bytes(b'index')
        film_library.publish(self.root, [self.clip], {'base:demo': dict(name='Demo')}, set(), set())
        page = (self.root / 'index.html').read_text()
        self.assertIn('href="https://docs.volmitsoftware.com/adapt/mutation-abilities"', page)
        self.assertIn('href="Stealth%20comparison.mp4"', page)
        self.assertIn('href="Mutation%20videos.xlsx"', page)
        self.assertNotIn('Chronos%20repayments.mp4', page)
        self.assertNotIn('Stealth%20highlights.mp4', page)

    def test_damaged_or_unverified_evidence_cannot_replace_the_index(self):
        for change in [dict(passed=False), dict(sha256='stale'), dict(file='../demo.mp4'), dict(assertions=[]),
                       dict(assertions=['FAIL missing']), dict(frames=0), dict(width=0), dict(height=None)]:
            with self.subTest(change=change), self.assertRaises(ValueError):
                film_library.validate(self.root, [dict(self.clip, **change)], set())
        with self.assertRaises(ValueError):
            film_library.validate(self.root, [self.clip, self.clip], set())
        with self.assertRaises(ValueError):
            film_library.validate(self.root, [self.clip], {self.clip['sha256']})
