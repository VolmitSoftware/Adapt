"""Static check of scenario entries without recording: entry shape (choreography), realism and site lint (scenario_lint).

Usage: python3.14 check.py <scenario file> <population> [entry key ...]

population is one of base, upgrade, ability, ui, isolated, ceremony, mastery. With no keys every entry of the file is
checked (a ui file is one entry). One line per problem: key, rule, severity, message; then "<key> ok" or
"<key> N errors". Exit 1 when any entry has an error.
"""
from __future__ import annotations

import functools
import json
import sys
from pathlib import Path

import choreography
import scenario_lint
import sites

DEMO: Path = Path(__file__).resolve().parent
ADAPT: Path = DEMO.parents[3]


def main(argv: list[str]) -> int:
    if len(argv) < 2 or argv[1] not in scenario_lint.POPULATIONS:
        print(__doc__)
        return 2
    path: Path = Path(argv[0]).resolve()
    population: str = argv[1]
    data: dict = json.loads(path.read_text(encoding='utf-8'))
    sheet_world: str | None = data.get('world') if population != 'ui' and isinstance(data.get('world'), str) else None
    source: str = path.relative_to(DEMO).as_posix() if path.is_relative_to(DEMO) else path.name
    if population == 'ui':
        bodies: dict[str, dict] = {path.stem: data}
    else:
        keys: list[str] = argv[2:] or [key for key, body in data.items() if isinstance(body, dict)]
        bodies = {key: data[key] for key in keys}
    skills = functools.cache(functools.partial(choreography.adaptation_skills, ADAPT))
    failing: int = 0
    for key, body in bodies.items():
        errors: int = 0
        entry: choreography.Entry = choreography.build_entry(key, body, skills)
        for text in choreography.validate({key: entry}, {key}):
            print(f'{key}\tSHAPE\terror\t{text}')
            errors += 1
        skill: str = sites.skill_for(population, key, path.stem)
        for problem in scenario_lint.lint(body, population, key, skill=skill, sheet_world=sheet_world, source=source):
            print(f'{key}\t{problem.rule}\t{problem.severity}\t{problem.message}')
            errors += problem.severity == 'error'
        print(f'{key}\t{"ok" if errors == 0 else str(errors) + " errors"}')
        failing += errors > 0
    return 1 if failing else 0


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))
