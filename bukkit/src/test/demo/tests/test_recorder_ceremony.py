import json
import re
import sys
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[5]
DEMO = ROOT / 'bukkit' / 'src' / 'test' / 'demo'
sys.path.insert(0, str(DEMO))
import scenario_lint
import sites
from recorder import ceremony, jobs

CEREMONIES: Path = DEMO / 'scenarios' / 'ceremonies'
MASTERIES: Path = DEMO / 'scenarios' / 'masteries'
ABILITIES: Path = ROOT / 'docs' / 'animation' / 'abilities.tsv'
# Bodyguards registers as golemancy/wardens (Bodyguards.ID).
SITE_RULES: tuple[str, ...] = ('L22', 'L23', 'L24', 'L25')
REGISTERED: dict[str, str] = {'bodyguards': 'wardens'}
def snake(name: str) -> str:
    return re.sub(r'(?<!^)(?=[A-Z])', '_', name).lower()


def tsv_rows(kind: str) -> list[tuple[str, str]]:
    rows: list[tuple[str, str]] = []
    for line in ABILITIES.read_text(encoding='utf-8').splitlines()[1:]:
        cells: list[str] = line.split('\t')
        if len(cells) > 3 and cells[1] == kind:
            rows.append((cells[0], cells[3]))
    return rows


def written_entries() -> list[tuple[str, str, dict]]:
    found: list[tuple[str, str, dict]] = []
    for folder in (CEREMONIES, MASTERIES):
        for file in sorted(folder.glob('*.json')):
            for key, body in json.loads(file.read_text(encoding='utf-8')).items():
                found.append((file.relative_to(DEMO).as_posix(), key, body))
    return found


def population(source: str) -> str:
    return 'ceremony' if source.startswith('scenarios/ceremonies/') else 'mastery'



class GroupTableTest(unittest.TestCase):
    def test_skills_should_match_the_ability_table(self) -> None:
        self.assertEqual(sorted({skill for skill, _ in tsv_rows('masterwork')}), list(ceremony.SKILLS))
        self.assertEqual(24, len(ceremony.SKILLS))

    def test_mastery_groups_should_match_the_ability_table(self) -> None:
        expected: dict[str, list[str]] = {}
        for skill, name in tsv_rows('mastery'):
            expected.setdefault(skill, []).append(REGISTERED.get(snake(name), snake(name)))
        actual: dict[str, list[str]] = {skill: sorted(group.split('/', 1)[1] for group in groups)
                                        for skill, groups in ceremony.MASTERY_GROUPS.items()}
        self.assertEqual({skill: sorted(names) for skill, names in expected.items()}, actual)
        self.assertEqual(70, sum(len(groups) for groups in ceremony.MASTERY_GROUPS.values()))

    def test_pickaxe_groups_should_keep_the_registered_prefix(self) -> None:
        self.assertIn('pickaxes/borer', ceremony.MASTERY_GROUPS['pickaxe'])


class FlourishTest(unittest.TestCase):
    def test_flourish_command_should_name_actor_skill_and_mastery(self) -> None:
        self.assertEqual('adaptqa demo flourish {actor} pickaxe mastery pickaxes/borer', ceremony.flourish('pickaxe', 'pickaxes/borer'))

    def test_flourish_reply_should_accept_only_the_named_skill_and_event(self) -> None:
        self.assertTrue(ceremony.flourish_ok('ADAPT_QA FLOURISH adapt:axes level_up', 'axes', 'level_up'))
        self.assertFalse(ceremony.flourish_ok('ADAPT_QA FLOURISH adapt:axes masterwork', 'axes', 'level_up'))
        self.assertFalse(ceremony.flourish_ok('ADAPT_QA ERROR java.util.NoSuchElementException', 'axes', 'level_up'))

    def test_flourish_should_refuse_a_mastery_of_another_skill(self) -> None:
        with self.assertRaises(ValueError):
            ceremony.flourish('axes', 'capstone')


class ScenarioFileTest(unittest.TestCase):
    def test_ceremony_files_should_cover_every_skill_with_a_level_up_and_a_masterwork(self) -> None:
        self.assertEqual(sorted(ceremony.SKILLS), sorted(file.stem for file in CEREMONIES.glob('*.json')))
        for skill in ceremony.SKILLS:
            data: dict = json.loads((CEREMONIES / (skill + '.json')).read_text(encoding='utf-8'))
            self.assertEqual(['level_up', 'masterwork'], sorted(data))

    def test_mastery_files_should_name_only_registered_masteries(self) -> None:
        for file in MASTERIES.glob('*.json'):
            registered: set[str] = {group.split('/', 1)[1] for group in ceremony.MASTERY_GROUPS[file.stem]}
            self.assertLessEqual(set(json.loads(file.read_text(encoding='utf-8'))), registered, file.stem)

    def test_masteries_replay_the_gesture_only_with_a_written_reason(self) -> None:
        for source, key, body in written_entries():
            if 'masteries' in source:
                replayed: bool = any(beat['verb'] == 'command' and 'flourish' in beat['text'] for beat in body['beats'])
                self.assertEqual(replayed, bool(body.get('flourish')), key)

    def test_mastery_control_should_drop_only_the_mastery_grant(self) -> None:
        for source, key, body in written_entries():
            if 'masteries' in source:
                group: str = next(group for group in ceremony.MASTERY_GROUPS[Path(source).stem] if group.endswith('/' + key))
                with self.subTest(entry=source + ' ' + key):
                    self.assertIn(ceremony.mastery_grant(group), body['grants'])
                    self.assertNotIn(ceremony.mastery_grant(group), ceremony.control_grants(body))
                    self.assertEqual(len(body['grants']) - 1, len(ceremony.control_grants(body)))

    def test_control_grants_should_refuse_an_entry_without_exactly_one_mastery(self) -> None:
        with self.assertRaises(ValueError):
            ceremony.control_grants({'grants': ['adapt unmutate all player={actor}']})


class JobTest(unittest.TestCase):
    def test_jobs_should_queue_every_written_entry(self) -> None:
        built: list[jobs.Job] = jobs.build(DEMO, ('ceremony', 'mastery'))[0]
        ids: set[str] = {job.id.removesuffix('-observer') for job in built}
        expected: set[str] = {population(source) + '-' + Path(source).stem + '-' + key for source, key, body in written_entries()
                              if jobs.recordable(body)}
        self.assertEqual(expected, ids)


class ScenarioLintTest(unittest.TestCase):
    def test_lint_should_find_no_realism_error_in_ceremony_or_mastery_entries(self) -> None:
        """Site findings (L22 to L25) belong to the scenario writers' site pass and are reported by check.py."""
        for source, key, body in written_entries():
            with self.subTest(entry=source + ' ' + key):
                skill: str = sites.skill_for(population(source), key, Path(source).stem)
                errors: list[str] = [problem.rule + ' ' + problem.message
                                     for problem in scenario_lint.lint(body, population(source), key, skill=skill, source=source)
                                     if problem.severity == 'error' and problem.rule not in SITE_RULES]
                self.assertEqual([], errors)


if __name__ == '__main__':
    unittest.main()
