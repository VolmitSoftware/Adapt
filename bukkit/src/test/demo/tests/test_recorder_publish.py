import csv
import hashlib
import json
import os
import re
import sys
import tempfile
import unittest
import zipfile
from unittest import mock
from pathlib import Path
from xml.etree import ElementTree

DEMO = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(DEMO))
from recorder import publish

ADAPT = DEMO.parents[3]
R2_LISTING = ADAPT / 'build' / 'realism' / 'scripts' / 'r2.tsv'
SHEET = '{http://schemas.openxmlformats.org/spreadsheetml/2006/main}'

# Rows copied from the R2 listing, prefixed with the bucket folder the docs link to.
R2_ROWS: tuple[tuple[str, str, str, dict[str, str]], ...] = (
    ('demos/mutations/agility-architect/1-running-bridge.e861c58d973e-ingame.webm',
     'ability:agility-architect:1', 'ingame', {'name': 'Running Bridge'}),
    ('demos/mutations/stealth-excavation/2-mound-decoy-metal.9381d2b34ad8-ingame.webm',
     'ability:stealth-excavation:2', 'ingame', {'name': 'Mound Decoy', 'variant': 'metal'}),
    ('demos/mutations/discovery-nether/1-ember-eye-plain.20b28a226c9b-pov.webm',
     'ability:discovery-nether:1', 'pov', {'name': 'Ember Eye', 'variant': 'plain'}),
    ('demos/mutations/stealth-seaborne/3-bait-decoy.8cf04bc21aea-observer.webm',
     'ability:stealth-seaborne:3', 'observer', {'name': 'Bait Decoy'}),
    ('demos/mutations/unarmed-taming/2-tossed-to-the-pack.01d83bec00b4-pov.webm',
     'ability:unarmed-taming:2', 'pov', {'name': 'Tossed to the Pack'}),
    ('demos/stealth/assassinate.1f8d857a568e-observer.webm', 'base:adapt:stealth/assassinate', 'observer', {'skill': 'stealth'}),
    ('demos/stealth/assassinate.6b436040ca54-pov.webm', 'base:adapt:stealth/assassinate', 'pov', {'skill': 'stealth'}),
    ('demos/stealth/upgrade-death_mark.33b74a58277b-pov.webm', 'upgrade:adapt:stealth/upgrade/death_mark', 'pov', {}),
    ('demos/stealth/upgrade-umbral_form.0d4356ed0e03-observer.webm', 'upgrade:adapt:stealth/upgrade/umbral_form', 'observer', {}),
    ('demos/masterworks/agility.fa7286ef8c45-ingame.webm', 'ceremony:agility:masterwork', 'ingame', {}),
)


def sha(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def full(sha12: str) -> str:
    return sha12 + '0' * 52


class R2KeyTest(unittest.TestCase):
    def test_reproduces_the_keys_the_docs_link_to(self):
        for row, gameplay_id, kind, extra in R2_ROWS:
            sha12: str = re.search(r'\.([0-9a-f]{12})-', row).group(1)
            with self.subTest(row=row):
                self.assertEqual(publish.r2_key(gameplay_id, kind, full(sha12), **extra), 'adapt-assets/' + row)

    def test_base_folder_is_the_skill_not_the_content_segment(self):
        key: str = publish.r2_key('base:adapt:sword/blade_flow', 'observer', full('3cfc1f8aaaaa'), skill='swords')
        self.assertEqual(key, 'adapt-assets/demos/swords/blade_flow.3cfc1f8aaaaa-observer.webm')

    def test_rejects_kinds_and_ids_without_a_scheme(self):
        for gameplay_id, kind, extra in [('base:adapt:stealth/assassinate', 'ingame', {'skill': 'stealth'}),
                                         ('ability:agility-architect:1', 'pov', {}),
                                         ('ceremony:agility:level_up', 'ingame', {}),
                                         ('mastery:agility:freerunner', 'ingame', {}),
                                         ('ability:agility-architect:1', 'side', {'name': 'Running Bridge'})]:
            with self.subTest(gameplay_id=gameplay_id, kind=kind), self.assertRaises(ValueError):
                publish.r2_key(gameplay_id, kind, full('e861c58d973e'), **extra)

    @unittest.skipUnless(R2_LISTING.is_file(), 'needs the R2 listing in build/realism/scripts')
    def test_every_sha12_mutation_object_on_r2_round_trips(self):
        import footage_manifest
        names: dict[str, str] = {str(row['id']): str(row['name']) for row in footage_manifest.build_ability_rows(
            ADAPT / 'content' / 'src' / 'main' / 'resources' / 'adapt' / 'lang' / 'pairs')}
        pattern = re.compile(r'demos/mutations/([a-z]+)-([a-z]+)/([1-3])-([a-z0-9-]+)\.([0-9a-f]{12})-(pov|ingame|observer)\.webm')
        checked: int = 0
        for line in R2_LISTING.read_text().splitlines():
            match = pattern.fullmatch(line.split('\t')[0])
            if not match:
                continue
            lead, partner, slot, stem, sha12, kind = match.groups()
            gameplay_id: str = f'ability:{lead}-{partner}:{slot}'
            slug: str = footage_manifest.name_slug(names[gameplay_id])
            # A clip uploaded before the ability was renamed keeps the old name in its key until it is recorded again,
            # and an old name can extend the new one (Heartwood Stance became Heartwood).
            variants: tuple[str, ...] = ('plain', 'pack', 'metal')
            if stem == slug or (stem.startswith(slug + '-') and stem[len(slug) + 1:] in variants):
                name, variant = names[gameplay_id], stem[len(slug) + 1:]
            else:
                base, _, tail = stem.rpartition('-')
                name, variant = (base, tail) if tail in variants else (stem, '')
            self.assertIn(variant, ('',) + variants)
            self.assertEqual(publish.r2_key(gameplay_id, kind, full(sha12), name=name, variant=variant),
                             'adapt-assets/' + line.split('\t')[0])
            checked += 1
        self.assertGreaterEqual(checked, 1800)

    @unittest.skipUnless(R2_LISTING.is_file(), 'needs the R2 listing in build/realism/scripts')
    def test_every_sha12_adaptation_upgrade_and_masterwork_object_on_r2_round_trips(self):
        pattern = re.compile(r'demos/([a-z]+)/(upgrade-)?([a-z0-9_]+)\.([0-9a-f]{12})-(pov|observer|ingame)\.webm')
        checked: int = 0
        for line in R2_LISTING.read_text().splitlines():
            key: str = line.split('\t')[0]
            match = pattern.fullmatch(key)
            if not match or match.group(1) == 'mutations':
                continue
            folder, upgrade, slug, sha12, kind = match.groups()
            if folder == 'masterworks':
                gameplay_id, extra = f'ceremony:{slug}:masterwork', {}
            elif upgrade:
                gameplay_id, extra = f'upgrade:adapt:{folder}/upgrade/{slug}', {}
            else:
                gameplay_id, extra = f'base:adapt:{folder}/{slug}', {'skill': folder}
            self.assertEqual(publish.r2_key(gameplay_id, kind, full(sha12), **extra), 'adapt-assets/' + key)
            checked += 1
        self.assertEqual(checked, 34 + 24)


class Fixture:
    """A receipts folder, a job queue, a catalog and a language file shaped like the recorder's outputs."""

    FOLDERS: dict[str, str] = {'base': 'sheets', 'upgrade': 'scenarios/upgrades', 'ability': 'scenarios/abilities',
                               'ceremony': 'scenarios/ceremonies', 'mastery': 'scenarios/masteries'}

    def __init__(self, root: Path):
        self.root = root
        self.receipts = root / 'takes'
        self.out = root / 'library'
        self.webm = root / 'webm'
        self.queue = root / 'queue.jsonl'
        self.catalog = root / 'manifest.jsonl'
        self.lang = root / 'en_US.toml'
        rows = [
            {'id': 'ability:agility-architect:1', 'population': 'ability', 'skills': ['agility', 'architect'],
             'adaptations': ['adapt:mutated/agility/adapt/architect/first'], 'name': 'Running Bridge',
             'assertion': 'Glass path under each step.'},
            {'id': 'base:adapt:sword/blade_flow', 'population': 'base', 'skills': ['swords'],
             'adaptations': ['adapt:sword/blade_flow'], 'assertion': None},
            {'id': 'upgrade:adapt:architect/upgrade/skyhook', 'population': 'upgrade', 'skills': ['architect'],
             'adaptations': ['adapt:architect/upgrade/skyhook'], 'assertion': None},
            {'id': 'base:adapt:stealth/vision', 'population': 'base', 'skills': ['stealth'],
             'adaptations': ['adapt:stealth/vision'], 'assertion': None},
            {'id': 'base:adapt:chronos/temporal_echo', 'population': 'base', 'skills': ['chronos'],
             'adaptations': ['adapt:chronos/temporal_echo'], 'assertion': None},
            {'id': 'ui:learn', 'population': 'ui', 'skills': [], 'adaptations': []},
        ]
        self.catalog.write_text(''.join(json.dumps(row) + '\n' for row in rows))
        self.lang.write_text('[sword.blade_flow]\nname = "Blade Flow"\n[stealth.vision]\nname = "Vision"\n'
                             '[chronos.temporal_echo]\nname = "Temporal Echo"\n[upgrade.architect.skyhook]\nname = "Skyhook"\n')
        self.jobs: dict[str, dict] = {}
        self.count = 0

    @staticmethod
    def skill_of(gameplay_id: str) -> str:
        population, _, rest = gameplay_id.partition(':')
        if population == 'ability':
            return rest.split('-', 1)[0]
        if population in ('ceremony', 'mastery'):
            return rest.split(':', 1)[0]
        segment: str = rest.removeprefix('adapt:').split('/', 1)[0]
        return {'sword': 'swords'}.get(segment, segment)

    def take(self, gameplay_id: str, entry_key: str, *, camera: str = 'actor', view: str = 'modded', source: str | None = None,
             passed: bool = True, fps: int = 60, width: int = 1920, height: int = 1080, frames: int = 300, attempt: int = 1,
             mtime: int | None = None, assertions: list[str] | None = None, queued: bool = True, needs: tuple[str, ...] = (),
             identity: dict | None = None) -> dict:
        self.count += 1
        population: str = 'isolated' if source and source.startswith('isolated/') else gameplay_id.partition(':')[0]
        skill: str = self.skill_of(gameplay_id)
        source = source or self.FOLDERS[population] + '/' + skill + '.json'
        job_id: str = f'{population}-{source}-{entry_key}-{camera}-{view}'
        if queued:
            self.jobs[job_id] = {'id': job_id, 'population': population, 'skill': skill, 'entry_key': entry_key,
                                 'camera': camera, 'view': view, 'needs': (['observer'] if camera == 'observer' else []) + list(needs),
                                 'source': source, 'gameplay_id': gameplay_id, 'site': 'forest', 'viewpoint': None}
            self.queue.write_text(''.join(json.dumps({'job': job, 'status': 'passed'}) + '\n' for job in self.jobs.values()))
        folder: Path = self.receipts / f'take{self.count}'
        folder.mkdir(parents=True)
        data: bytes = f'clip {self.count}'.encode()
        (folder / 'take.mp4').write_bytes(data)
        receipt: dict = {
            'id': job_id, 'gameplay_id': gameplay_id, 'attempt': attempt, 'seed': 7, 'passed': passed,
            'assertions': ['PASS the effect landed: delta 1 (0 -> 1)'] if assertions is None else assertions,
            'control': ['FAIL as expected without the grant'], 'marks': {'trigger': 40}, 'realism': {'peak': 9.1},
            'clip': {'fps': fps, 'frames': frames, 'dropped': 0, 'sha256': sha(data), 'bytes': len(data),
                     'width': width, 'height': height, 'path': 'take.mp4'},
            'build': {'commit': 'abc', 'dirty': False, 'jars': {}}, 'view': view, 'camera': camera,
            **({'actor': 'Magic_Psycho', 'skin': 'a1b2c3'} if identity is None else identity)}
        path: Path = folder / 'receipt.json'
        path.write_text(json.dumps(receipt))
        if mtime is not None:
            os.utime(path, (mtime, mtime))
        return receipt

    def webm_for(self, file: str, receipt: dict, data: bytes = b'webm') -> Path:
        path: Path = (self.webm / file).with_suffix('.webm')
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(data)
        path.with_suffix('.webm.json').write_text(json.dumps({'source': receipt['clip']['sha256']}))
        return path

    def build(self, **extra) -> publish.Library:
        return publish.build(publish.Options(receipts=[self.receipts], queue=self.queue, catalog=self.catalog, lang=self.lang,
                                             out=self.out, webm=self.webm, **extra))


class LibraryTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.fx = Fixture(Path(directory.name))

    def clips(self) -> list[dict]:
        return json.loads((self.fx.out / 'clips.json').read_text())

    def test_default_output_is_the_build_folder_not_the_movies_library(self):
        self.assertEqual(publish.DEFAULT_OUT, ADAPT / 'build' / 'demo' / 'library')
        self.assertNotEqual(publish.parse(['--receipts', str(self.fx.receipts)]).out, publish.MOVIES)

    def test_writes_the_library_outputs_with_receipt_fps_and_resolution(self):
        self.fx.take('ability:agility-architect:1', 'architect-1', fps=60, width=1920, height=1080, frames=360)
        self.fx.take('base:adapt:sword/blade_flow', 'adapt:sword/blade_flow', fps=30, width=1280, height=720)
        self.fx.build()
        for name in ('clips.json', 'coverage.tsv', 'index.html', 'Mutation videos.xlsx', 'upload-plan.tsv', 'docs-media.json'):
            self.assertTrue((self.fx.out / name).is_file(), name)
        clips = {clip['file']: clip for clip in self.clips()}
        mutation = clips['mutations/agility/architect-1.mp4']
        self.assertEqual((mutation['fps'], mutation['width'], mutation['height'], mutation['frames']), (60, 1920, 1080, 360))
        self.assertEqual(mutation['name'], 'Running Bridge · Agility + Architect')
        self.assertEqual(mutation['description'], 'Glass path under each step.')
        self.assertEqual(mutation['category'], 'Mutations')
        base = clips['adaptations/swords/blade_flow.mp4']
        self.assertEqual((base['fps'], base['width'], base['height']), (30, 1280, 720))
        self.assertEqual((base['name'], base['ability_name'], base['skill']), ('Blade Flow', 'Blade Flow', 'swords'))
        sidecar = json.loads((self.fx.out / 'adaptations/swords/blade_flow.json').read_text())
        self.assertEqual(sidecar['clip']['fps'], 30)
        self.assertEqual((self.fx.out / 'adaptations/swords/blade_flow.mp4').read_bytes(), b'clip 2')
        with (self.fx.out / 'coverage.tsv').open() as stream:
            rows = {row['id']: row for row in csv.DictReader(stream, delimiter='\t')}
        self.assertEqual(rows['base:adapt:sword/blade_flow']['recording'], 'passed')
        self.assertEqual(rows['upgrade:adapt:architect/upgrade/skyhook']['recording'], 'pending')

    def test_newest_passing_receipt_wins_per_key(self):
        old = self.fx.take('base:adapt:stealth/vision', 'adapt:stealth/vision', mtime=1_000)
        new = self.fx.take('base:adapt:stealth/vision', 'adapt:stealth/vision', mtime=2_000)
        self.fx.take('base:adapt:stealth/vision', 'adapt:stealth/vision', passed=False, mtime=3_000)
        self.fx.take('base:adapt:stealth/vision', 'adapt:stealth/vision', assertions=['FAIL nothing changed'], mtime=4_000)
        self.fx.build()
        clip, = self.clips()
        self.assertEqual(clip['sha256'], new['clip']['sha256'])
        self.assertNotEqual(clip['sha256'], old['clip']['sha256'])

    def test_rejected_hashes_never_publish(self):
        old = self.fx.take('base:adapt:stealth/vision', 'adapt:stealth/vision', mtime=1_000)
        new = self.fx.take('base:adapt:stealth/vision', 'adapt:stealth/vision', mtime=2_000)
        rejected = self.fx.root / 'rejected.json'
        rejected.write_text(json.dumps({new['clip']['sha256']: 'camera clipped the subject'}))
        self.fx.build(rejected=rejected)
        clip, = self.clips()
        self.assertEqual(clip['sha256'], old['clip']['sha256'])

    def test_failed_ids_read_needs_review(self):
        self.fx.take('base:adapt:stealth/vision', 'adapt:stealth/vision', passed=False)
        self.fx.build()
        with (self.fx.out / 'coverage.tsv').open() as stream:
            rows = {row['id']: row['recording'] for row in csv.DictReader(stream, delimiter='\t')}
        self.assertEqual(rows['base:adapt:stealth/vision'], 'needs review')

    def test_variant_table_keeps_cameras_views_and_alternates_apart(self):
        self.fx.take('base:adapt:stealth/vision', 'adapt:stealth/vision')
        self.fx.take('base:adapt:stealth/vision', 'adapt:stealth/vision', camera='observer')
        self.fx.take('base:adapt:stealth/vision', 'adapt:stealth/vision', view='plain')
        self.fx.take('base:adapt:stealth/vision', 'adapt:stealth/vision', camera='observer', view='metal')
        self.fx.take('upgrade:adapt:architect/upgrade/skyhook', 'adapt:architect/upgrade/skyhook#overcharge')
        self.fx.take('base:adapt:chronos/temporal_echo', 'adapt:chronos/temporal_echo', camera='observer',
                     source='isolated/chronos-return.json')
        self.fx.take('base:adapt:chronos/temporal_echo', 'adapt:chronos/temporal_echo', camera='observer',
                     source='isolated/chronos.json')
        self.fx.build()
        clips = {clip['file']: clip for clip in self.clips()}
        self.assertEqual(sorted(clips), ['adaptations/chronos/temporal_echo-melee-observer.mp4',
                                         'adaptations/chronos/temporal_echo-return-observer.mp4',
                                         'adaptations/stealth/vision-metal-observer.mp4', 'adaptations/stealth/vision-observer.mp4',
                                         'adaptations/stealth/vision-plain.mp4', 'adaptations/stealth/vision.mp4',
                                         'upgrades/architect/skyhook-overcharge.mp4'])
        self.assertEqual(clips['adaptations/stealth/vision-observer.mp4']['name'], 'Vision · Third person')
        self.assertEqual(clips['adaptations/stealth/vision-plain.mp4']['view'], 'Plain')
        self.assertEqual(clips['adaptations/stealth/vision-metal-observer.mp4']['name'], 'Vision · Modded · Metal · Third person')
        self.assertEqual(clips['upgrades/architect/skyhook-overcharge.mp4']['name'], 'Skyhook · Overcharge')
        self.assertEqual(clips['adaptations/chronos/temporal_echo-return-observer.mp4']['name'],
                         'Temporal Echo · Offensive rewind · Third person')
        self.assertEqual({clip['gameplay_id'] for clip in clips.values()},
                         {'base:adapt:stealth/vision', 'upgrade:adapt:architect/upgrade/skyhook', 'base:adapt:chronos/temporal_echo'})

    def test_undeclared_alternate_is_refused(self):
        self.fx.take('base:adapt:stealth/vision', 'adapt:stealth/vision#sideways')
        with self.assertRaisesRegex(ValueError, 'sideways'):
            self.fx.build()

    def test_undeclared_isolated_entry_is_refused(self):
        self.fx.take('base:adapt:stealth/vision', 'adapt:stealth/vision', camera='observer', source='isolated/stealth.json')
        with self.assertRaisesRegex(ValueError, 'isolated/stealth.json'):
            self.fx.build()

    def test_receipt_for_a_job_the_queue_does_not_hold_is_refused(self):
        self.fx.take('base:adapt:stealth/vision', 'adapt:stealth/vision', queued=False)
        with self.assertRaisesRegex(ValueError, 'queue'):
            self.fx.build()

    def test_receipt_that_does_not_match_its_clip_is_refused(self):
        receipt = self.fx.take('base:adapt:stealth/vision', 'adapt:stealth/vision')
        (self.fx.receipts / 'take1' / 'take.mp4').write_bytes(b'edited')
        with self.assertRaisesRegex(ValueError, 'does not match'):
            self.fx.build()
        self.assertTrue(receipt)

    def test_receipt_without_resolution_is_refused(self):
        self.fx.take('base:adapt:stealth/vision', 'adapt:stealth/vision', width=0)
        with self.assertRaisesRegex(ValueError, 'resolution'):
            self.fx.build()

    def test_passing_receipt_with_another_actor_is_refused(self):
        self.fx.take('base:adapt:stealth/vision', 'adapt:stealth/vision', identity={'actor': 'Steve', 'skin': 'a1b2c3'})
        with self.assertRaisesRegex(ValueError, "the actor is 'Steve'"):
            self.fx.build()

    def test_passing_receipt_without_a_skin_is_refused(self):
        self.fx.take('base:adapt:stealth/vision', 'adapt:stealth/vision', identity={'actor': 'Magic_Psycho', 'skin': ''})
        with self.assertRaisesRegex(ValueError, 'not Magic_Psycho in its own skin'):
            self.fx.build()

    def test_opponent_take_needs_the_studio_opponent(self):
        self.fx.take('base:adapt:stealth/vision', 'adapt:stealth/vision', needs=('opponent',),
                     identity={'actor': 'Magic_Psycho', 'skin': 'a1', 'opponent': 'AQAOpponent', 'opponentSkin': 'd4'})
        with self.assertRaisesRegex(ValueError, "the opponent is 'AQAOpponent'"):
            self.fx.build()

    def test_failed_receipt_without_identity_is_skipped_not_refused(self):
        self.fx.take('base:adapt:stealth/vision', 'adapt:stealth/vision', passed=False, identity={'actor': None, 'skin': None})
        self.fx.build()

    def test_upload_plan_and_docs_mapping_cover_clips_with_a_current_webm(self):
        ability = self.fx.take('ability:agility-architect:1', 'architect-1')
        base = self.fx.take('base:adapt:sword/blade_flow', 'adapt:sword/blade_flow', camera='observer')
        stale = self.fx.take('base:adapt:stealth/vision', 'adapt:stealth/vision')
        webm = self.fx.webm_for('mutations/agility/architect-1.mp4', ability, b'vp9 one')
        self.fx.webm_for('adaptations/swords/blade_flow-observer.mp4', base, b'vp9 two')
        self.fx.webm_for('adaptations/stealth/vision.mp4', dict(stale, clip=dict(stale['clip'], sha256='0' * 64)))
        library = self.fx.build()
        with (self.fx.out / 'upload-plan.tsv').open() as stream:
            plan = list(csv.DictReader(stream, delimiter='\t'))
        self.assertEqual(set(plan[0]), {'path', 'key', 'bytes', 'sha256'})
        by_key = {row['key']: row for row in plan}
        mutation_key = f'adapt-assets/demos/mutations/agility-architect/1-running-bridge.{sha(b"vp9 one")[:12]}-pov.webm'
        self.assertEqual(sorted(by_key), sorted([mutation_key,
                                                 f'adapt-assets/demos/swords/blade_flow.{sha(b"vp9 two")[:12]}-observer.webm']))
        self.assertEqual(by_key[mutation_key], {'path': str(webm), 'key': mutation_key, 'bytes': '7', 'sha256': sha(b'vp9 one')})
        self.assertEqual(library.stale_webm, ['adaptations/stealth/vision.mp4'])
        docs = json.loads((self.fx.out / 'docs-media.json').read_text())
        self.assertEqual(docs['ability:agility-architect:1'],
                         [{'camera': 'actor', 'kind': 'pov', 'view': 'modded', 'variant': '', 'file': 'mutations/agility/architect-1.mp4',
                           'url': publish.HOST + mutation_key}])
        self.assertNotIn('base:adapt:stealth/vision', docs)

    def test_encode_webm_makes_missing_and_stale_webms_with_sidecars_and_skips_current_ones(self):
        ability = self.fx.take('ability:agility-architect:1', 'architect-1')
        self.fx.take('base:adapt:stealth/vision', 'adapt:stealth/vision')
        self.fx.webm_for('mutations/agility/architect-1.mp4', ability, b'vp9 one')
        encoded: list[str] = []

        def webm(source: Path, target: Path) -> dict:
            encoded.append(target.name)
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(b'vp9 new')
            return {'source': sha(source.read_bytes()), 'sha256': sha(b'vp9 new')}

        with mock.patch.object(publish.encode, 'webm', side_effect=webm):
            library = self.fx.build(encode_webm=True)
        self.assertEqual(encoded, ['vision.webm'])
        self.assertEqual(len(library.plan), 2)
        self.assertEqual(library.stale_webm, [])

    def test_workbook_lists_mutations_with_guide_and_video_links(self):
        receipt = self.fx.take('ability:agility-architect:1', 'architect-1', fps=60, frames=330)
        self.fx.take('base:adapt:stealth/vision', 'adapt:stealth/vision')
        self.fx.webm_for('mutations/agility/architect-1.mp4', receipt, b'vp9')
        self.fx.build()
        with zipfile.ZipFile(self.fx.out / 'Mutation videos.xlsx') as book:
            self.assertIsNone(book.testzip())
            sheet = ElementTree.fromstring(book.read('xl/worksheets/sheet1.xml'))
            rels = ElementTree.fromstring(book.read('xl/worksheets/_rels/sheet1.xml.rels'))
            for part in ('[Content_Types].xml', 'xl/workbook.xml', 'xl/_rels/workbook.xml.rels', 'xl/styles.xml', '_rels/.rels'):
                ElementTree.fromstring(book.read(part))
        rows = [[''.join(t.text or '' for t in cell.iter(SHEET + 't')) or (cell.findtext(SHEET + 'v') or '')
                 for cell in row.iter(SHEET + 'c')] for row in sheet.iter(SHEET + 'row')]
        self.assertEqual(rows[0], ['Lead skill', 'Partner', 'Slot', 'Ability', 'Camera', 'Client', 'Seconds', 'Video', 'Recording'])
        self.assertEqual(rows[1], ['Agility', 'Architect', '1', 'Running Bridge', 'First person', 'Adapt client', '5.5', 'Watch',
                                   'mutations/agility/architect-1.mp4'])
        self.assertEqual(len(rows), 2)
        targets = sorted(rel.get('Target') for rel in rels)
        self.assertEqual(targets, sorted([publish.GUIDE + 'agility',
                                          publish.HOST + f'adapt-assets/demos/mutations/agility-architect/1-running-bridge.{sha(b"vp9")[:12]}-pov.webm']))
        locations = {link.get('ref'): link.get('location') for link in sheet.iter(SHEET + 'hyperlink')}
        self.assertEqual(locations, {'D2': 'running-bridge', 'H2': None})

    def test_rebuild_is_stable(self):
        self.fx.take('base:adapt:stealth/vision', 'adapt:stealth/vision')
        self.fx.build()
        first = {name: (self.fx.out / name).read_bytes() for name in ('clips.json', 'coverage.tsv', 'Mutation videos.xlsx')}
        self.fx.build()
        self.assertEqual(first, {name: (self.fx.out / name).read_bytes() for name in first})

    def test_ceremonies_and_masteries_join_the_library_without_coverage_rows(self):
        self.fx.take('ceremony:agility:masterwork', 'masterwork', camera='observer')
        self.fx.take('ceremony:agility:level_up', 'level_up', camera='observer', view='plain')
        self.fx.take('mastery:agility:freerunner', 'freerunner', camera='observer')
        self.fx.build()
        clips = {clip['file']: clip for clip in self.clips()}
        self.assertEqual(clips['progression/agility-masterwork.mp4']['name'], 'Agility · Masterwork')
        self.assertEqual(clips['progression/plain/agility-level_up.mp4']['name'], 'Agility · Level 15')
        self.assertEqual(clips['masteries/agility/freerunner.mp4']['name'], 'Freerunner')
        self.assertTrue(all('gameplay_id' not in clip for clip in clips.values()))
        progression = json.loads((self.fx.out / 'progression' / 'clips.json').read_text())
        self.assertEqual(sorted(clip['file'] for clip in progression), ['agility-masterwork.mp4', 'plain/agility-level_up.mp4'])


class UploadTest(unittest.TestCase):
    def test_upload_refuses_without_the_explicit_flag(self):
        with tempfile.TemporaryDirectory() as folder:
            plan = Path(folder) / 'upload-plan.tsv'
            plan.write_text('path\tkey\tbytes\tsha256\n')
            with self.assertRaises(PermissionError):
                publish.upload(plan)
            with self.assertRaises(PermissionError):
                publish.upload(plan, upload=False)

    def test_upload_command_never_replaces_an_object(self):
        command = publish.upload_command(Path('/tmp/a.webm'), 'adapt-assets/demos/stealth/vision.0123456789ab-pov.webm')
        self.assertEqual(command[:4], ['rclone', 'copyto', '/tmp/a.webm',
                                       publish.BUCKET + '/adapt-assets/demos/stealth/vision.0123456789ab-pov.webm'])
        self.assertIn('--immutable', command)
        self.assertIn('Content-Type: video/webm', command)
        with self.assertRaises(ValueError):
            publish.upload_command(Path('/tmp/a.webm'), 'other/vision.webm')


if __name__ == '__main__':
    unittest.main()
