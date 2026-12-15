"""Builds the demo footage clip manifest from the sheets, the gameplay cases, the upgrade lists and the pair ability
names in the language files.

    python3.14 bukkit/src/test/demo/footage_manifest.py --out build/demo/manifest
    python3.14 bukkit/src/test/demo/ledger.py sync --manifest build/demo/manifest/manifest.jsonl
"""
import argparse
import json
import re
import sys
import tomllib
from dataclasses import dataclass
from pathlib import Path

POPULATIONS: tuple[str, ...] = ('ui', 'base', 'upgrade', 'ability')
SLOT_KEYS: tuple[str, ...] = ('first', 'second', 'third')
SLUG_DROP: re.Pattern[str] = re.compile(r"[^a-z0-9]+")
PAIR_LANG: str = 'en_US.toml'
UI_FLOWS: tuple[tuple[str, str], ...] = (
    ('skills-tour', 'Skills page tour: groups, tiles, then the skill page XP guide popover'),
    ('skill-page', 'Skill page: grid, level track, pagination'),
    ('learn', 'Learn flow: spending popover, hold to confirm, level up'),
    ('unlearn-refund', 'Unlearn and refund'),
    ('recipes-tools', 'Recipes and tools sections: tool shelf'),
    ('mutate', 'Mutate flow: partner pick, draft, spread, seal, veil, banner'),
    ('mutated-skill-page', 'Mutated skill page: kept tiles, upgrades, the five recipes'),
    ('learn-upgrade', 'Learning an upgrade'),
    ('unmutate', 'Unmutate'),
    ('preferences', 'Preference panel'),
    ('hud-xp-tracker-toast', 'HUD XP line, skill tracker and level toast'),
    ('hud-ability-resources', 'HUD ability widget cooldown and resources widget'),
    ('hud-editor', 'HUD editor: move, resize, snap'),
    ('insight-hud', 'Insight HUD'),
    ('native-panel', 'One native panel (NativePanelScreen)'),
)
CASE_KEY: re.Pattern[str] = re.compile(r"(?:\[\s*'|\.set\('|\{\s*name:\s*')(adapt:[a-z_]+/[a-z0-9_/]+)'", re.M)
CASE_EXPECT: re.Pattern[str] = re.compile(
    r"context\.expect\((?:[^()]|\([^()]*\))*?,\s*'((?:[^'\\]|\\.)*)'\s*\)", re.S)
CASE_ASSERTIONS: re.Pattern[str] = re.compile(r"assertions:\s*\[([^\]]*)\]")
CASE_STRING: re.Pattern[str] = re.compile(r"'((?:[^'\\]|\\.)*)'")
CASE_FIELD: re.Pattern[str] = re.compile(r"\b(attribute|effect|sound|particle|ingredient|stage):\s*'([^']*)'")

Row = dict[str, object]


class InputError(Exception):
    """A required input is missing or malformed."""


@dataclass(frozen=True)
class Case:
    assertion: str
    source: str


def read_json(path: Path) -> object:
    try:
        return json.loads(path.read_text(encoding='utf-8'))
    except FileNotFoundError as error:
        raise InputError('missing input: ' + str(path)) from error
    except json.JSONDecodeError as error:
        raise InputError('malformed JSON in ' + str(path) + ': ' + str(error)) from error


def make_row(identifier: str, population: str, skills: list[str], adaptations: list[str], recipe: str | None,
             functions: list[str], variant: str, scenario: dict[str, str] | None, set_name: str | None, camera: str,
             seconds: float, assertion: str | None, source: str | None, status: str, reason: str | None,
             r2_keys: list[str]) -> Row:
    return {'id': identifier, 'population': population, 'skills': skills, 'adaptations': adaptations, 'recipe': recipe,
            'function_keys': functions, 'variant': variant, 'scenario': scenario, 'set': set_name, 'camera': camera,
            'expected_seconds': seconds, 'assertion': assertion, 'assertion_source': source, 'status': status,
            'reason': reason, 'r2_keys': r2_keys, 'docs': None}


def row_order(row: Row) -> tuple[int, str]:
    return POPULATIONS.index(str(row['population'])), str(row['id'])


def load_cases(gameplay: Path, root: Path) -> dict[str, Case]:
    cases: dict[str, Case] = {}
    for file in sorted(gameplay.glob('adaptation-*actions.mjs')):
        text: str = file.read_text(encoding='utf-8')
        matches: list[re.Match[str]] = list(CASE_KEY.finditer(text))
        try:
            source: str = file.relative_to(root).as_posix()
        except ValueError:
            source = file.as_posix()
        for index, match in enumerate(matches):
            end: int = matches[index + 1].start() if index + 1 < len(matches) else len(text)
            column_zero: re.Match[str] | None = re.compile(r'\n\S').search(text, match.end())
            if column_zero is not None:
                end = min(end, column_zero.start())
            cases.setdefault(match.group(1), Case(case_assertion(text[match.start():end]), source))
    return cases


def case_assertion(block: str) -> str:
    listed: re.Match[str] | None = CASE_ASSERTIONS.search(block)
    texts: list[str] = [text for text in CASE_STRING.findall(listed.group(1))] if listed else []
    if not texts:
        texts = CASE_EXPECT.findall(block)
    if not texts:
        fields: list[tuple[str, str]] = CASE_FIELD.findall(block)
        texts = [', '.join(key + ' ' + value for key, value in fields)] if fields else ['gameplay behaviour case']
    return '; '.join(text.replace("\\'", "'") for text in texts)


def load_sheets(sheets: Path) -> dict[str, tuple[str, dict[str, object]]]:
    entries: dict[str, tuple[str, dict[str, object]]] = {}
    if not sheets.is_dir():
        raise InputError('missing input: ' + str(sheets))
    for file in sorted(sheets.glob('*.json')):
        data: object = read_json(file)
        if not isinstance(data, dict):
            raise InputError('sheet is not an object: ' + str(file))
        for key, value in data.items():
            if key.startswith('adapt:') and isinstance(value, dict):
                entries[key] = (file.stem, value)
    return entries


def seconds_for(entry: dict[str, object] | None) -> float:
    if entry is None or not isinstance(entry.get('maxTicks'), (int, float)):
        return 12.0
    return float(min(20.0, max(8.0, round(float(entry['maxTicks']) / 20.0, 1))))  # type: ignore[arg-type]


def clip_slug(identifier: str) -> str:
    return identifier.rsplit('/', 1)[-1]


def build_base_rows(matrix: Path, sheets: dict[str, tuple[str, dict[str, object]]], cases: dict[str, Case]) -> list[Row]:
    data: object = read_json(matrix)
    if not isinstance(data, dict) or not isinstance(data.get('adaptations'), list):
        raise InputError('matrix has no adaptations list: ' + str(matrix))
    rows: list[Row] = []
    for item in data['adaptations']:
        name: str = str(item['name'])
        skill: str = str(item['skill'])
        sheet: tuple[str, dict[str, object]] | None = sheets.get(name)
        entry: dict[str, object] | None = sheet[1] if sheet and not sheet[1].get('skip') else None
        case: Case | None = cases.get(name)
        scenario: dict[str, str] | None = {'sheet': sheet[0], 'entry': name} if entry is not None and sheet else None
        status: str = 'pending' if scenario or case else 'untested'
        reason: str | None = None if status == 'pending' else 'no sheet scenario and no gameplay case'
        slug: str = clip_slug(name)
        prefix: str = 'adapt-assets/demos/' + skill + '/' + slug + '.{commit}-'
        set_value: object = entry.get('set') if entry else None
        rows.append(make_row('base:' + name, 'base', [skill], [name], None, [], 'single', scenario,
                             str(set_value) if set_value else None, 'pov+observer', seconds_for(entry),
                             case.assertion if case else None, case.source if case else None, status, reason,
                             [prefix + 'pov.webm', prefix + 'observer.webm']))
    return rows


def build_upgrade_rows(upgrades: Path) -> list[Row]:
    if not upgrades.is_dir():
        raise InputError('missing input: ' + str(upgrades))
    rows: list[Row] = []
    for file in sorted(upgrades.glob('*.json')):
        data: object = read_json(file)
        if not isinstance(data, dict) or not isinstance(data.get('upgrades'), list):
            raise InputError('upgrade file has no upgrades list: ' + str(file))
        skill: str = str(data.get('skill', file.stem))
        for item in data['upgrades']:
            name: str = str(item['name'])
            prefix: str = 'adapt-assets/demos/' + skill + '/upgrade-' + clip_slug(name) + '.{commit}-'
            rows.append(make_row('upgrade:' + name, 'upgrade', [skill], [name], None, [], 'single', None, None,
                                 'pov+observer', 12.0, None, None, 'untested',
                                 'no sheet scenario and no gameplay case', [prefix + 'pov.webm', prefix + 'observer.webm']))
    return rows


def ability_id(lead: str, partner: str, slot: int) -> str:
    return 'adapt:mutated/' + lead + '/adapt/' + partner + '/' + SLOT_KEYS[slot - 1]


def name_slug(name: str) -> str:
    return SLUG_DROP.sub('-', name.lower().replace("'", '')).strip('-')


def build_ability_rows(pairs: Path) -> list[Row]:
    """One first-person row per pair ability, read from the pair language files (`<lead>/en_US.toml`, section
    `mutated.signature.<lead>.<partner>.<slot>`). The scenario is `scenarios/abilities/<lead>.json`, key `<partner>-<n>`."""
    if not pairs.is_dir():
        raise InputError('missing input: ' + str(pairs))
    rows: list[Row] = []
    # The original first-slot names still live in the shared locale, alongside the skill descriptions.
    files = sorted(pairs.glob('*/' + PAIR_LANG))
    shared = pairs.parent / PAIR_LANG
    if shared.is_file():
        files.insert(0, shared)
    seen: set[tuple[str, str, int]] = set()
    for file in files:
        try:
            data: dict = tomllib.loads(file.read_text(encoding='utf-8'))
        except tomllib.TOMLDecodeError as error:
            raise InputError('malformed TOML in ' + str(file) + ': ' + str(error)) from error
        for lead, partners in data.get('mutated', {}).get('signature', {}).items():
            for partner, slots in partners.items():
                for key, body in slots.items():
                    if key not in SLOT_KEYS or not isinstance(body, dict) or 'name' not in body:
                        continue
                    slot: int = SLOT_KEYS.index(key) + 1
                    identity = lead, partner, slot
                    if identity in seen:
                        raise InputError('duplicate mutation name in ' + str(file) + ': ' + ability_id(*identity))
                    seen.add(identity)
                    name: str = str(body['name'])
                    row: Row = make_row('ability:' + lead + '-' + partner + ':' + str(slot), 'ability', [lead, partner],
                                        [ability_id(lead, partner, slot)], None, [], 'single',
                                        {'file': lead, 'entry': partner + '-' + str(slot)}, None, 'pov', 10.0,
                                        str(body.get('description') or ''), file.parent.name + '/' + PAIR_LANG, 'untested',
                                        'no scenario written yet',
                                        ['adapt-assets/demos/mutations/' + lead + '-' + partner + '/' + str(slot) + '-' + name_slug(name)
                                         + '.{commit}-pov.webm'])
                    row['name'] = name
                    rows.append(row)
    return rows


def build_ui_rows() -> list[Row]:
    return [make_row('ui:' + flow, 'ui', [], [], None, [], 'single', None, None, 'pov', 20.0,
                     'needs-scenario: ' + description, None, 'pending', 'needs-scenario',
                     ['adapt-assets/demos/ui/' + flow + '.{commit}-pov.webm'])
            for flow, description in UI_FLOWS]


def dump(rows: list[Row]) -> bytes:
    return ''.join(json.dumps(row, ensure_ascii=False) + '\n' for row in rows).encode('utf-8')


def parse_arguments(argv: list[str]) -> argparse.Namespace:
    here: Path = Path(__file__).resolve().parent
    root: Path = here.parents[3]
    parser: argparse.ArgumentParser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('--out', type=Path, required=True, help='folder for manifest.jsonl')
    parser.add_argument('--root', type=Path, default=root)
    parser.add_argument('--matrix', type=Path, default=here.parent / 'gameplay' / 'adaptation-matrix.json')
    parser.add_argument('--sheets', type=Path, default=here / 'sheets')
    parser.add_argument('--upgrades', type=Path, default=here.parent / 'gameplay' / 'upgrades')
    parser.add_argument('--gameplay', type=Path, default=here.parent / 'gameplay')
    parser.add_argument('--pairs', type=Path, default=root / 'content' / 'src' / 'main' / 'resources' / 'adapt' / 'lang' / 'pairs',
                        help='pair ability language files')
    return parser.parse_args(argv)


def main(argv: list[str]) -> int:
    arguments: argparse.Namespace = parse_arguments(argv)
    try:
        sheets: dict[str, tuple[str, dict[str, object]]] = load_sheets(arguments.sheets)
        cases: dict[str, Case] = load_cases(arguments.gameplay, arguments.root)
        base: list[Row] = build_base_rows(arguments.matrix, sheets, cases)
        rows: list[Row] = sorted(build_ui_rows() + base + build_upgrade_rows(arguments.upgrades) + build_ability_rows(arguments.pairs),
                                 key=row_order)
    except InputError as error:
        print('footage_manifest: ' + str(error), file=sys.stderr)
        return 2
    arguments.out.mkdir(parents=True, exist_ok=True)
    (arguments.out / 'manifest.jsonl').write_bytes(dump(rows))
    for population in POPULATIONS:
        print(population + ': ' + str(sum(1 for row in rows if row['population'] == population)))
    print('base without a gameplay assertion: ' + str(sum(1 for row in base if row['assertion'] is None)))
    return 0


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))
