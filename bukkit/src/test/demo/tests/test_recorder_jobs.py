import importlib
import io
import json
import multiprocessing
import sys
import tempfile
import unittest
from collections import Counter
from contextlib import redirect_stdout
from pathlib import Path
from unittest import mock

ROOT = Path(__file__).resolve().parents[5]
DEMO = ROOT / 'bukkit' / 'src' / 'test' / 'demo'
sys.path.insert(0, str(DEMO))
import clip_coverage
from recorder import jobs


def write(path: Path, data: object) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data))


def corpus(base: Path) -> Path:
    write(base / 'sheets' / 'axes.json', {
        'world': 'minecraft:overworld',
        'adapt:axe/chop': {'set': 'arena', 'level': 1, 'assert': []},
        'adapt:axe/skipped': {'skip': 'no scene'},
        'adapt:axe/gloss': {'set': 'arena', 'plugins': ['Gloss']},
        'adapt:axe/side': {'set': 'arena', 'camera': {'mode': 'pan'}, 'views': ['modded', 'plain']},
        'adapt:axe/lost': {'set': 'nowhere'},
    })
    write(base / 'scenarios' / 'upgrades' / 'architect.json', {
        'adapt:architect/upgrade/skyhook': {'set': 'arena'},
        'adapt:architect/upgrade/skyhook#overcharge': {'set': 'arena'},
    })
    write(base / 'scenarios' / 'abilities' / 'agility.json', {
        'architect-1': {'set': 'arena', 'opponent': True},
        'architect-2': {'draft': 'unfinished'},
    })
    write(base / 'scenarios' / 'ui' / 'learn.json', {'set': 'arena'})
    write(base / 'isolated' / 'chronos-bottle.json', {'adapt:chronos/time_bomb': {'set': 'arena', 'camera': {'x': 1}, 'shot': 'observer'}})
    write(base / 'isolated' / 'discovery.json', {'adapt:discovery/insight': {'set': 'arena'}})
    write(base / 'scenarios' / 'masteries' / 'axes.json', {'wardens': {'set': 'arena', 'camera': {'mode': 'tripod'}, 'views': ['pack'], 'view': 'home'}})
    return base


def claim_many(path: str, name: str, results) -> None:
    queue = jobs.Queue(Path(path))
    while (job := queue.claim(jobs.LaneGroup(name))) is not None:
        results.put(job.id)


class BuildTest(unittest.TestCase):
    def setUp(self) -> None:
        self.folder = tempfile.TemporaryDirectory()
        self.demo = corpus(Path(self.folder.name))

    def tearDown(self) -> None:
        self.folder.cleanup()

    def test_build_covers_every_population_and_skips_unrecordable_entries(self) -> None:
        built = {job.id: job for job in jobs.build(self.demo)[0]}
        self.assertEqual(sorted(built), sorted([
            'base-axes-chop', 'base-axes-side', 'base-axes-side-observer', 'base-axes-side-observer-plain',
            'upgrades-architect-skyhook', 'upgrades-architect-skyhook-overcharge',
            'abilities-agility-architect-1', 'ui-learn',
            'isolated-chronos-bottle-time_bomb', 'isolated-discovery-insight',
            'mastery-axes-wardens', 'mastery-axes-wardens-observer-pack']))

    def test_an_entry_no_site_hosts_is_refused_with_its_reason(self) -> None:
        self.assertEqual(jobs.build(self.demo)[1], ['sheets/axes.json adapt:axe/lost: no site hosts set nowhere'])

    def test_jobs_carry_the_resolved_site_viewpoint_and_entry_key(self) -> None:
        built = {job.id: job for job in jobs.build(self.demo)[0]}
        self.assertEqual((built['base-axes-chop'].site, built['base-axes-chop'].viewpoint), ('forest', None))
        self.assertEqual(built['abilities-agility-architect-1'].site, 'meadow-flower')
        self.assertEqual(built['ui-learn'].site, 'meadow-plains')
        self.assertEqual(built['mastery-axes-wardens-observer-pack'].viewpoint, 'home')
        self.assertEqual(built['base-axes-chop'].key, 'sheets/axes.json#adapt:axe/chop')

    def test_shot_picks_the_takes(self) -> None:
        demo: Path = self.demo
        write(demo / 'sheets' / 'axes.json', {'adapt:axe/pov': {'set': 'arena', 'camera': {'mode': 'pan'}, 'shot': 'pov'},
                                              'adapt:axe/watch': {'set': 'arena', 'camera': {'mode': 'pan'}, 'shot': 'observer'},
                                              'adapt:axe/bare': {'set': 'arena', 'shot': 'observer'}})
        built, refused = jobs.build(demo, ('base',))
        self.assertEqual(sorted(job.id for job in built), ['base-axes-pov', 'base-axes-watch-observer'])
        self.assertEqual(refused, ['sheets/axes.json adapt:axe/bare: shot observer needs a camera'])

    def test_each_view_frames_its_own_subject(self) -> None:
        pov = {'target': 'tag:chaser'}
        observer = {'target': 'actor'}
        write(self.demo / 'sheets/axes.json', {'adapt:axe/side': {
            'set': 'arena', 'shot': 'both', 'camera': {'mode': 'pan'}, 'subject': observer, 'povSubject': pov}})
        (actor_job, observer_job), refused = jobs.build(self.demo, ('base',))
        self.assertEqual(refused, [])
        for job, subject in ((actor_job, pov), (observer_job, observer)):
            raw = jobs.body(job, self.demo)
            self.assertEqual(raw['subject'], subject)
            self.assertEqual(jobs.entry(job, raw).subject, subject)

    def test_invalid_first_person_subjects_are_refused_before_recording(self) -> None:
        for subject in (None, {'target': 'actor'}, {'target': 'opponent'}, {'point': [0, 2]}):
            with self.subTest(subject=subject):
                write(self.demo / 'sheets/axes.json', {'adapt:axe/side': {
                    'set': 'arena', 'camera': {'mode': 'pan'}, 'povSubject': subject}})
                built, refused = jobs.build(self.demo, ('base',))
                self.assertEqual(built, [])
                self.assertIn('povSubject', refused[0])

    def test_build_sets_camera_view_needs_and_gameplay_ids(self) -> None:
        built = {job.id: job for job in jobs.build(self.demo)[0]}
        self.assertEqual(built['base-axes-side-observer-plain'],
                         jobs.Job('base-axes-side-observer-plain', 'base', 'axes', 'adapt:axe/side', 'observer', 'plain',
                                  ('observer',), 'sheets/axes.json', 'base:adapt:axe/side', 'forest', None))
        self.assertEqual(built['abilities-agility-architect-1'].needs, ('opponent',))
        self.assertEqual(built['abilities-agility-architect-1'].gameplay_id, 'ability:agility-architect:1')
        self.assertEqual(built['upgrades-architect-skyhook-overcharge'].gameplay_id, 'upgrade:adapt:architect/upgrade/skyhook')
        self.assertEqual(built['ui-learn'].camera, 'actor')
        self.assertEqual(built['ui-learn'].gameplay_id, 'ui:learn')
        isolated = built['isolated-chronos-bottle-time_bomb']
        self.assertEqual((isolated.camera, isolated.skill, isolated.gameplay_id), ('observer', 'chronos', 'base:adapt:chronos/time_bomb'))
        self.assertEqual(built['isolated-discovery-insight'].camera, 'actor')
        self.assertEqual(built['mastery-axes-wardens'].gameplay_id, 'mastery:axes:wardens')

    def test_missing_ceremony_folder_is_allowed_but_missing_sheets_is_not(self) -> None:
        self.assertNotIn('ceremony', {job.population for job in jobs.build(self.demo)[0]})
        with self.assertRaises(FileNotFoundError):
            jobs.build(self.demo / 'nowhere', ('base',))

    def test_select_filters_by_skill_and_id(self) -> None:
        built = jobs.build(self.demo)[0]
        self.assertEqual({job.skill for job in jobs.select(built, skills=('axes',))}, {'axes'})
        self.assertEqual([job.id for job in jobs.select(built, ids=('ui:learn',))], ['ui-learn'])

    def test_body_entry_and_learned_adaptation(self) -> None:
        built = {job.id: job for job in jobs.build(self.demo)[0]}
        self.assertEqual(jobs.body(built['ui-learn'], self.demo)['set'], 'arena')
        ability = built['abilities-agility-architect-1']
        self.assertEqual(jobs.learned(ability), 'adapt:mutated/agility/adapt/architect/first')
        self.assertFalse(jobs.entry(ability, {'opponent': True}).claim)
        self.assertTrue(jobs.entry(built['base-axes-chop'], {'level': 1}).claim)
        self.assertEqual(jobs.learned(built['upgrades-architect-skyhook-overcharge']), 'adapt:architect/upgrade/skyhook')


class CorpusTest(unittest.TestCase):
    def test_real_corpus_builds_unique_ids_that_match_the_catalog_scheme(self) -> None:
        built = jobs.build()[0]
        counts = Counter(job.population for job in built)
        for population in ('base', 'upgrade', 'ability', 'ui', 'isolated'):
            self.assertGreater(counts[population], 0, population)
        self.assertEqual(counts['ui'], len(list((DEMO / 'scenarios' / 'ui').glob('*.json'))))
        for job in built:
            if job.population in ('base', 'upgrade', 'ability') and '#' not in job.entry_key:
                stem = job.id.removesuffix('-observer') if job.camera == 'observer' and job.view == 'modded' else job.id
                if job.view == 'modded':
                    self.assertEqual(clip_coverage.gameplay_id(stem), job.gameplay_id, job.id)


class QueueTest(unittest.TestCase):
    def setUp(self) -> None:
        self.folder = tempfile.TemporaryDirectory()
        self.demo = corpus(Path(self.folder.name) / 'demo')
        self.queue = jobs.Queue(Path(self.folder.name) / 'queue.jsonl')
        self.jobs = jobs.build(self.demo)[0]
        self.queue.sync(self.jobs)

    def tearDown(self) -> None:
        self.folder.cleanup()

    def test_sync_is_idempotent_and_keeps_finished_rows(self) -> None:
        job = self.queue.claim(jobs.LaneGroup('a'))
        self.queue.finish(job, {'passed': True, 'attempt': 1, 'seed': 5})
        self.assertEqual(self.queue.sync(self.jobs), 0)
        statuses = {row['job']['id']: row['status'] for row in self.queue.rows()}
        self.assertEqual(statuses[job.id], 'passed')
        self.assertEqual(len(statuses), len(self.jobs))

    def test_claim_matches_capabilities(self) -> None:
        plain = jobs.LaneGroup('plain-only')
        claimed = []
        while (job := self.queue.claim(plain)) is not None:
            claimed.append(job)
        self.assertTrue(all(job.camera == 'actor' and not job.needs for job in claimed))
        observed = self.queue.claim(jobs.LaneGroup('obs', observer='modded'))
        self.assertEqual((observed.camera, observed.view), ('observer', 'modded'))
        self.assertEqual(self.queue.claim(jobs.LaneGroup('opp', opponent=True)).needs, ('opponent',))
        self.assertEqual(self.queue.claim(jobs.LaneGroup('pack', observer='pack')).view, 'pack')

    def test_claim_keeps_to_the_run_selection(self) -> None:
        last = [job for job in self.jobs if job.camera == 'actor' and not job.needs][-1]
        self.assertEqual(self.queue.claim(jobs.LaneGroup('a'), frozenset({last.id})), last)
        self.assertIsNone(self.queue.claim(jobs.LaneGroup('a'), frozenset({last.id})))

    def test_claim_prefers_jobs_on_the_stage_site(self) -> None:
        self.assertEqual(self.queue.claim(jobs.LaneGroup('a'), site='meadow-plains').site, 'meadow-plains')
        self.assertEqual(self.queue.claim(jobs.LaneGroup('a'), site='forest').site, 'forest')

    def test_group_with_extra_clients_takes_jobs_that_need_them_first(self) -> None:
        first = self.queue.claim(jobs.LaneGroup('full', observer='modded', opponent=True))
        self.assertTrue(first.needs)

    def test_finish_records_failure_reason(self) -> None:
        job = self.queue.claim(jobs.LaneGroup('a'))
        self.queue.finish(job, {'passed': False, 'attempt': 3, 'seed': 1, 'failures': ['realism: frozen view']})
        row = next(row for row in self.queue.rows() if row['job']['id'] == job.id)
        self.assertEqual((row['status'], row['reason'], row['result']['attempt']), ('failed', 'realism: frozen view', 3))

    def test_requeue_fails_the_job_after_max_tries(self) -> None:
        group = jobs.LaneGroup('a')
        job = self.queue.claim(group)
        for _ in range(jobs.MAX_TRIES - 1):
            self.assertEqual(self.queue.requeue(job, 'client crashed'), 'pending')
            self.assertEqual(self.queue.claim(group), job)
        self.assertEqual(self.queue.requeue(job, 'client crashed'), 'failed')

    def test_recover_requeues_claims_of_dead_processes_only(self) -> None:
        mine = self.queue.claim(jobs.LaneGroup('a'))
        dead = self.queue.claim(jobs.LaneGroup('b'))
        with self.queue.locked() as rows:
            jobs.Queue.find(rows, dead)['pid'] = 2 ** 22 + 12345
        self.assertEqual(self.queue.recover(), [dead.id])
        statuses = {row['job']['id']: row['status'] for row in self.queue.rows()}
        self.assertEqual((statuses[mine.id], statuses[dead.id]), ('claimed', 'pending'))

    def test_reset_returns_failed_jobs_to_pending(self) -> None:
        job = self.queue.claim(jobs.LaneGroup('a'))
        self.queue.finish(job, {'passed': False, 'attempt': 3, 'seed': 1, 'failures': ['x']})
        self.assertEqual(self.queue.reset(('failed',)), 1)
        self.assertEqual(self.queue.claim(jobs.LaneGroup('a')), job)

    def test_two_views_of_one_scene_are_reserved_together(self) -> None:
        ids = frozenset(('base-axes-side', 'base-axes-side-observer', 'base-axes-side-observer-plain'))
        lane = jobs.LaneGroup('both', observer='modded')
        claimed = self.queue.claim_views(lane, ids)
        self.assertEqual([j.id for j in claimed], ['base-axes-side-observer', 'base-axes-side'])
        self.assertEqual(self.queue.claim_views(lane, ids), ())
        self.assertEqual(self.queue.claim(jobs.LaneGroup('other', observer='plain'), ids).id, 'base-axes-side-observer-plain')

    def test_a_selection_of_one_angle_cannot_take_the_other(self) -> None:
        lane = jobs.LaneGroup('both', observer='modded')
        for camera in ('base-axes-side', 'base-axes-side-observer'):
            self.assertEqual([j.id for j in self.queue.claim_views(lane, frozenset([camera]))], [camera])

    def test_parallel_processes_never_claim_the_same_job(self) -> None:
        context = multiprocessing.get_context('spawn')
        results = context.Queue()
        workers = [context.Process(target=claim_many, args=(str(self.queue.path), 'w' + str(i), results)) for i in range(4)]
        for worker in workers:
            worker.start()
        for worker in workers:
            worker.join(60)
        claimed = []
        while not results.empty():
            claimed.append(results.get())
        expected = [job.id for job in self.jobs if jobs.LaneGroup('w').accepts(job)]
        self.assertEqual(sorted(claimed), sorted(expected))


class RunnerTest(unittest.TestCase):
    def setUp(self) -> None:
        self.folder = tempfile.TemporaryDirectory()
        self.demo = corpus(Path(self.folder.name) / 'demo')
        self.queue = jobs.Queue(Path(self.folder.name) / 'queue.jsonl')
        self.queue.sync([job for job in jobs.build(self.demo)[0] if not job.needs])
        self.main = importlib.import_module('recorder.__main__')
        self.runner = importlib.import_module('recorder.runner')

    def tearDown(self) -> None:
        self.folder.cleanup()

    def test_plan_puts_observers_first_and_opponents_last(self) -> None:
        groups = self.main.plan(4, 2, ('modded', 'plain'), 1)
        self.assertEqual([(group.observer, group.opponent) for group in groups],
                         [('modded', False), ('plain', False), (None, False), (None, True)])

    def test_plan_names_groups_after_the_run_tag_so_parallel_runs_do_not_collide(self) -> None:
        self.assertEqual([group.name for group in self.main.plan(2, 0, ('modded',), 0, 'p3')], ['p30', 'p31'])
        self.assertEqual([group.name for group in self.main.plan(1, 0, ('modded',), 0)], ['rec0'])

    def test_the_stage_worker_pickles_by_reference_for_spawned_processes(self) -> None:
        import pickle
        self.assertEqual(pickle.loads(pickle.dumps(self.main.stage_main)), self.runner.stage_main)
        self.assertEqual(self.main.stage_main.__module__, 'recorder.runner')

    def test_parse_rejects_a_tag_that_would_overflow_lane_names(self) -> None:
        self.assertEqual(self.main.parse(['run', '--lanes', '1', '--tag', 'p7']).tag, 'p7')
        for tag in ('pilot', 'P1', '1p', 'a-b'):
            with self.assertRaises(SystemExit), mock.patch('sys.stderr'):
                self.main.parse(['run', '--lanes', '1', '--tag', tag])
        with self.assertRaises(SystemExit), mock.patch('sys.stderr'):
            self.main.parse(['run', '--lanes', '11', '--tag', 'abcd'])

    def test_publish_assembles_from_the_run_receipts_and_encodes_webms(self) -> None:
        arguments = self.main.parse(['--out', '/tmp/takes', '--queue', '/tmp/q.jsonl', 'publish'])
        with mock.patch('recorder.publish.main', return_value=0) as built:
            self.assertEqual(self.main.publish(arguments), 0)
        built.assert_called_once_with(['--receipts', '/tmp/takes', '--queue', '/tmp/q.jsonl', '--encode-webm'])

    def test_parse_rejects_unknown_views_and_bad_counts(self) -> None:
        with self.assertRaises(SystemExit), mock.patch('sys.stderr'):
            self.main.parse(['run', '--lanes', '2', '--observer-views', 'shiny'])
        with self.assertRaises(SystemExit), mock.patch('sys.stderr'):
            self.main.parse(['run', '--lanes', '1', '--observers', '2'])
        with self.assertRaises(SystemExit), mock.patch('sys.stderr'):
            self.main.parse(['run', '--lanes', '2', '--per-stage', '2'])
        arguments = self.main.parse(['run', '--lanes', '2', '--populations', 'base,ui', '--ids', 'ui-learn'])
        self.assertEqual((arguments.populations, arguments.ids), (('base', 'ui'), ['ui-learn']))

    def test_draining_keeps_unstarted_views_pending(self) -> None:
        stop = Path(self.folder.name) / 'drain'
        stop.touch()
        with mock.patch.object(self.runner, 'launch') as launch:
            self.runner.group_loop(jobs.LaneGroup('g00'), mock.Mock(), self.queue, stop.parent, drain_file=stop)
        launch.assert_not_called()
        self.assertTrue(all(row['status'] == 'pending' for row in self.queue.rows()))

    def test_single_pass_pairs_two_selected_views_and_finishes_each_once(self) -> None:
        ids = frozenset(('base-axes-side', 'base-axes-side-observer'))
        self.queue.sync([job for job in jobs.build(self.demo)[0] if job.id in ids])
        results = ({'passed': False, 'attempt': 1, 'seed': 1, 'failures': ['projection']},
                   {'passed': True, 'attempt': 1, 'seed': 1})
        with mock.patch.object(self.runner, 'launch', return_value=self.lanes()), \
                mock.patch('recorder.take.record_pair', return_value=results) as record, redirect_stdout(io.StringIO()):
            self.runner.group_loop(jobs.LaneGroup('g00', observer='modded'), mock.Mock(), self.queue,
                                   Path(self.folder.name), ids, single_pass=True)
        self.assertEqual(record.call_count, 1)
        self.assertEqual({r['job']['id']: r['status'] for r in self.queue.rows() if r['job']['id'] in ids},
                         {'base-axes-side-observer': 'failed', 'base-axes-side': 'passed'})

    def test_single_pass_does_not_repeat_crashed_capture(self) -> None:
        key = self.queue.rows()[0]['job']['id']
        with mock.patch.object(self.runner, 'launch', return_value=self.lanes()), \
                mock.patch('recorder.take.record', side_effect=TimeoutError('capture fault')) as record, redirect_stdout(io.StringIO()):
            self.runner.group_loop(jobs.LaneGroup('g00'), mock.Mock(), self.queue, Path(self.folder.name),
                                   frozenset([key]), single_pass=True)
        self.assertEqual(record.call_count, 1)
        self.assertEqual(self.queue.rows()[0]['status'], 'failed')

    def test_group_loop_records_every_job_prints_one_line_each_and_requeues_crashes(self) -> None:
        crashed = []

        def record(job, lanes, stage, out):
            if job.id == 'ui-learn' and not crashed:
                crashed.append(job.id)
                raise TimeoutError('state')
            return {'passed': job.id != 'base-axes-chop', 'attempt': 1, 'seed': 7, 'failures': ['realism: frozen view']}

        lanes = [self.lanes(), self.lanes()]
        output = io.StringIO()
        with mock.patch.object(self.runner, 'launch', side_effect=lanes) as launch, \
                mock.patch('recorder.take.record', side_effect=record), redirect_stdout(output):
            self.runner.group_loop(jobs.LaneGroup('g00'), mock.Mock(), self.queue, Path(self.folder.name))
        statuses = {row['job']['id']: row['status'] for row in self.queue.rows()}
        self.assertEqual(statuses['base-axes-chop'], 'failed')
        self.assertEqual(statuses['ui-learn'], 'passed')
        self.assertEqual({status for job, status in statuses.items() if job != 'base-axes-chop'}, {'passed'})
        self.assertEqual(launch.call_count, 2)
        lanes[0].actor.close.assert_called_once()
        printed = output.getvalue().splitlines()
        self.assertEqual(len(printed), len(statuses) + 1)
        self.assertTrue(any(text.startswith('CRASH ui-learn') for text in printed))
        self.assertTrue(any(text.startswith('FAIL base-axes-chop  attempt 1') and 'frozen view' in text for text in printed))

    def lanes(self, *errors: str) -> mock.Mock:
        group = mock.Mock()
        group.actor.close.return_value = list(errors)
        group.observer = None
        group.opponent = None
        return group

    def test_identity_failure_requeues_the_job_and_relaunches_the_lanes(self) -> None:
        from recorder import take
        failed = []

        def record(job, lanes, stage, out):
            if not failed:
                failed.append(job.id)
                raise take.IdentityError('the observer lane does not see Magic_Psycho in its staged skin')
            return {'passed': True, 'attempt': 1, 'seed': 7, 'failures': []}

        with mock.patch.object(self.runner, 'launch', side_effect=[self.lanes(), self.lanes()]) as launch, \
                mock.patch('recorder.take.record', side_effect=record), redirect_stdout(io.StringIO()):
            self.runner.group_loop(jobs.LaneGroup('g00'), mock.Mock(), self.queue, Path(self.folder.name))
        rows = {row['job']['id']: row for row in self.queue.rows()}
        self.assertEqual((rows[failed[0]]['status'], rows[failed[0]]['tries']), ('passed', 1))
        self.assertEqual(launch.call_count, 2)

    def test_an_error_after_the_exit_signal_stops_the_loop_instead_of_counting_a_crash(self) -> None:
        # The SystemExit of the signal can be replaced by an error from a `finally` that talks to a client mid-reply.
        def record(job, lanes, stage, out):
            self.runner.STOPPING[0] = True
            raise RuntimeError('Another command or unread reply is already present')

        lanes = self.lanes()
        try:
            with mock.patch.object(self.runner, 'launch', side_effect=[lanes]) as launch, \
                    mock.patch('recorder.take.record', side_effect=record), redirect_stdout(io.StringIO()), \
                    self.assertRaises(SystemExit):
                self.runner.group_loop(jobs.LaneGroup('g00'), mock.Mock(), self.queue, Path(self.folder.name))
        finally:
            self.runner.STOPPING[0] = False
        self.assertEqual(launch.call_count, 1)
        lanes.actor.close.assert_called_once()
        rows = self.queue.rows()
        self.assertEqual({row['status'] for row in rows}, {'pending'})
        self.assertEqual({row['tries'] for row in rows}, {0})

    def test_group_loop_returns_lane_teardown_errors(self) -> None:
        with mock.patch.object(self.runner, 'launch', side_effect=[self.lanes('Lane g00actor client still alive')]), \
                mock.patch('recorder.take.record', return_value={'passed': True, 'attempt': 1, 'seed': 7, 'failures': []}), \
                redirect_stdout(io.StringIO()):
            errors, dirty = self.runner.group_loop(jobs.LaneGroup('g00'), mock.Mock(), self.queue, Path(self.folder.name))
        self.assertEqual((errors, dirty), (['Lane g00actor client still alive'], False))

    def test_a_dirty_site_releases_the_job_untried_and_ends_the_loop(self) -> None:
        import record_phase
        with mock.patch.object(self.runner, 'launch', side_effect=[self.lanes()]), \
                mock.patch('recorder.take.record', side_effect=record_phase.SiteDirty('site dirty forest: 2 blocks differ')), \
                redirect_stdout(io.StringIO()) as output:
            errors, dirty = self.runner.group_loop(jobs.LaneGroup('g00'), mock.Mock(), self.queue, Path(self.folder.name))
        self.assertEqual((errors, dirty), ([], True))
        self.assertEqual({(row['status'], row['tries']) for row in self.queue.rows()}, {('pending', 0)})
        self.assertIn('DIRTY ', output.getvalue())

    def test_a_dirty_site_rebuilds_the_stage_and_carries_on(self) -> None:
        from recorder import stage as stages
        first, second = mock.Mock(), mock.Mock()
        first.destroy.return_value = []
        second.destroy.return_value = []
        with mock.patch.object(stages.Stage, 'create', side_effect=[first, second]) as create, \
                mock.patch.object(self.runner, 'group_loop', side_effect=[([], True), ([], False)]), \
                mock.patch.object(self.runner.signal, 'signal'), redirect_stdout(io.StringIO()):
            self.runner.stage_main('rec0', jobs.LaneGroup('g00'), self.queue.path, Path(self.folder.name))
        self.assertEqual(create.call_count, 2)
        first.destroy.assert_called_once()
        second.destroy.assert_called_once()

    def test_the_stage_remembers_the_site_of_its_last_take(self) -> None:
        stage = mock.Mock()
        stage.site = None
        with mock.patch.object(self.runner, 'launch', side_effect=[self.lanes()]), \
                mock.patch('recorder.take.record', return_value={'passed': True, 'attempt': 1, 'seed': 7, 'failures': []}), \
                redirect_stdout(io.StringIO()):
            self.runner.group_loop(jobs.LaneGroup('g00'), stage, self.queue, Path(self.folder.name))
        self.assertIn(stage.site, {row['job']['site'] for row in self.queue.rows()})

    def test_stage_teardown_errors_are_printed_and_fail_the_stage_process(self) -> None:
        from recorder import stage as stages
        built = mock.Mock()
        built.destroy.return_value = ['adapt-demo-rec0-paper-26-4: instance delete failed']
        output = io.StringIO()
        with mock.patch.object(stages.Stage, 'create', return_value=built), \
                mock.patch.object(self.runner, 'group_loop', return_value=(['Lane g00actor client still alive'], False)), \
                mock.patch.object(self.runner.signal, 'signal'), redirect_stdout(output), self.assertRaises(SystemExit) as stopped:
            self.runner.stage_main('rec0', jobs.LaneGroup('g00'), self.queue.path, Path(self.folder.name))
        self.assertNotEqual(stopped.exception.code, 0)
        self.assertIn('instance delete failed', output.getvalue())
        self.assertIn('client still alive', output.getvalue())

    def test_sigterm_unwinds_through_stage_destroy(self) -> None:
        import os
        import signal
        from recorder import stage as stages
        for name in ('SIGTERM', 'SIGHUP'):
            self.addCleanup(signal.signal, getattr(signal, name), signal.getsignal(getattr(signal, name)))
        self.addCleanup(self.runner.STOPPING.__setitem__, 0, False)
        built = mock.Mock()
        built.destroy.return_value = []
        with mock.patch.object(stages.Stage, 'create', return_value=built), \
                mock.patch.object(self.runner, 'group_loop', side_effect=lambda *a: os.kill(os.getpid(), signal.SIGTERM)), \
                redirect_stdout(io.StringIO()), self.assertRaises(SystemExit):
            self.runner.stage_main('rec0', jobs.LaneGroup('g00'), self.queue.path, Path(self.folder.name))
        built.destroy.assert_called_once()

    def test_launch_failure_releases_the_job_without_counting_a_try(self) -> None:
        with mock.patch.object(self.runner, 'launch', side_effect=FileExistsError('lane folder exists')), redirect_stdout(io.StringIO()):
            with self.assertRaises(FileExistsError):
                self.runner.group_loop(jobs.LaneGroup('g00'), mock.Mock(), self.queue, Path(self.folder.name))
        self.assertEqual({(row['status'], row['tries']) for row in self.queue.rows()}, {('pending', 0)})

    def test_extra_clients_only_run_for_the_jobs_that_need_them(self) -> None:
        from dataclasses import replace
        from recorder import lane
        solo = jobs.Job.from_dict(self.queue.rows()[0]['job'])
        duel = replace(solo, id='duel', camera='observer', needs=('observer', 'opponent'))
        self.queue.sync([duel])
        group = jobs.LaneGroup('g03', observer='modded', opponent=True)
        errors: list[str] = []
        actor, observer, opponent = [mock.Mock() for _ in range(3)]
        observer.close.return_value = []
        opponent.close.return_value = []
        with mock.patch.object(lane.Lane, 'launch', side_effect=[actor, observer, opponent]) as launch:
            clients = self.runner.prepare_clients(None, 'stage', group, solo, self.queue, None, errors)
            self.assertEqual(launch.call_count, 1)
            self.runner.prepare_clients(clients, 'stage', group, duel, self.queue, None, errors)
            self.assertIs(clients.observer, observer)
            self.assertIs(clients.opponent, opponent)
            self.runner.prepare_clients(clients, 'stage', group, solo, self.queue, None, errors)
            observer.close.assert_not_called()
            opponent.close.assert_not_called()
            self.runner.prepare_clients(clients, 'stage', group, solo, self.queue, frozenset({solo.id}), errors)
            observer.close.assert_called_once()
            opponent.close.assert_called_once()
            actor.close.assert_not_called()
            self.assertIsNone(clients.observer)
            self.assertIsNone(clients.opponent)
            self.assertEqual(errors, [])

    def test_launch_names_lanes_the_way_lane_accepts_them(self) -> None:
        from recorder import lane
        with mock.patch.object(lane.Lane, 'launch', side_effect=lambda stage, name, role, view: (name, role, view)):
            lanes = self.runner.launch('stage', jobs.LaneGroup('g03', observer='plain', opponent=True))
        self.assertEqual((lanes.actor, lanes.observer, lanes.opponent),
                         (('g03actor', 'actor', 'modded'), ('g03observer', 'observer', 'plain'), ('g03opponent', 'opponent', 'modded')))
        for name in (lanes.actor[0], lanes.observer[0], lanes.opponent[0]):
            self.assertRegex(name, lane.NAME.pattern)

    def test_status_prints_counts(self) -> None:
        output = io.StringIO()
        with redirect_stdout(output):
            self.main.status(self.main.parse(['--queue', str(self.queue.path), 'status']))
        self.assertIn('pending ' + str(len(self.queue.rows())), output.getvalue())


if __name__ == '__main__':
    unittest.main()
