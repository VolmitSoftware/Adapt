"""Builds the demo footage clip manifest and the mutation slot index from the code-derived inputs."""
import argparse
import json
import re
import sys
from dataclasses import dataclass
from pathlib import Path

POPULATIONS: tuple[str, ...] = ('ui', 'base', 'upgrade', 'mutation-pair', 'mutation-single')
RECIPES: tuple[str, ...] = ('graft', 'echo', 'barter', 'attunement', 'convergence')
PLAN_TOTALS: dict[str, int] = {'ui': 15, 'base': 333, 'upgrade': 72, 'mutation-pair': 1075, 'mutation-single': 30}
PLAN_PAIR_FAMILIES: dict[str, int] = {'graft-echo': 276, 'barter': 276, 'attunement': 276, 'convergence': 247}
UI_FLOWS: tuple[tuple[str, str], ...] = (
    ('skills-tour', 'Skills page tour: groups, tiles, XP guide popover'),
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
class Slot:
    lead: str
    partner: str
    recipe: str
    adaptation: str
    function: str
    lead_name: str
    partner_name: str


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


def load_slots(path: Path) -> list[Slot]:
    if not path.is_file():
        raise InputError('missing input: ' + str(path))
    slots: list[Slot] = []
    for number, line in enumerate(path.read_text(encoding='utf-8').splitlines(), start=1):
        if not line.strip():
            continue
        try:
            data: dict[str, object] = json.loads(line)
            lead: str = str(data['lead'])
            partner: str = str(data['partner'])
            slots.append(Slot(lead, partner, str(data['recipe']), str(data['adaptation']), str(data['function']),
                              str(data.get('leadName') or lead.title()), str(data.get('partnerName') or partner.title())))
        except (json.JSONDecodeError, KeyError) as error:
            raise InputError('malformed slot row ' + str(number) + ' in ' + str(path) + ': ' + repr(error)) from error
    return slots


def family_of(recipe: str, functions: tuple[str, ...]) -> str:
    if recipe in ('graft', 'echo'):
        return 'signature' if any(function.startswith('sig:') for function in functions) else 'graft-echo'
    return recipe


def build_mutation_rows(slots: list[Slot]) -> tuple[list[Row], list[Row]]:
    by_key: dict[tuple[str, str, str], Slot] = {(slot.lead, slot.partner, slot.recipe): slot for slot in slots}
    skills: list[str] = sorted({slot.lead for slot in slots})
    names: dict[str, str] = {}
    for slot in slots:
        names[slot.lead] = slot.lead_name
        names[slot.partner] = slot.partner_name
    rows: dict[str, Row] = {}
    seen: set[frozenset[str]] = set()
    for index, a in enumerate(skills):
        for b in skills[index + 1:]:
            for recipe in RECIPES:
                forward: Slot = by_key[(a, b, recipe)]
                backward: Slot = by_key[(b, a, recipe)]
                adaptations: list[str] = [forward.adaptation, backward.adaptation]
                if forward.function == backward.function:
                    row: Row = mutation_row('single:' + a + '-' + b + ':' + recipe, 'mutation-single', [a, b], adaptations,
                                            recipe, [forward.function], 'single',
                                            'adapt-assets/demos/mutations/' + a + '-' + b + '/' + recipe + '.{commit}-pov.webm')
                    rows[str(row['id'])] = row
                    continue
                pair_functions: frozenset[str] = frozenset((forward.function, backward.function))
                if pair_functions in seen:
                    continue
                seen.add(pair_functions)
                family: str = family_of(recipe, (forward.function, backward.function))
                identifier: str = 'pair:' + a + '-' + b + ':' + family
                if identifier in rows:
                    raise InputError('duplicate clip id ' + identifier)
                row = mutation_row(identifier, 'mutation-pair', [a, b], adaptations, family,
                                   [forward.function, backward.function], 'pair',
                                   'adapt-assets/demos/mutations/' + a + '-' + b + '/' + family + '.{commit}-pair.webm')
                row['labels'] = [names[a] + ' + ' + names[b], names[b] + ' + ' + names[a]]
                rows[identifier] = row
    ordered: list[Row] = sorted(rows.values(), key=row_order)
    clip_of: dict[str, tuple[str, str]] = {}
    for row in ordered:
        keys: list[str] = list(row['function_keys'])  # type: ignore[call-overload]
        for position, function in enumerate(keys):
            half: str = 'single' if row['variant'] == 'single' else ('a-b' if position == 0 else 'b-a')
            clip_of.setdefault(function, (str(row['id']), half))
    index_rows: list[Row] = []
    for slot in sorted(slots, key=lambda held: (held.lead, held.partner, RECIPES.index(held.recipe))):
        if slot.function not in clip_of:
            raise InputError('slot without a clip: ' + slot.adaptation)
        clip_id: str
        half: str
        clip_id, half = clip_of[slot.function]
        index_rows.append({'lead': slot.lead, 'partner': slot.partner, 'recipe': slot.recipe,
                           'adaptation': slot.adaptation, 'clip_id': clip_id, 'half': half})
    return ordered, index_rows


def mutation_row(identifier: str, population: str, skills: list[str], adaptations: list[str], recipe: str,
                 functions: list[str], variant: str, r2_key: str) -> Row:
    return make_row(identifier, population, skills, adaptations, recipe, functions, variant, None, None, 'pov', 10.0,
                    None, None, 'pending', None, [r2_key])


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


def build_ui_rows() -> list[Row]:
    return [make_row('ui:' + flow, 'ui', [], [], None, [], 'single', None, None, 'pov', 20.0,
                     'needs-scenario: ' + description, None, 'pending', 'needs-scenario',
                     ['adapt-assets/demos/ui/' + flow + '.{commit}-pov.webm'])
            for flow, description in UI_FLOWS]


def dump(rows: list[Row]) -> bytes:
    return ''.join(json.dumps(row, ensure_ascii=False) + '\n' for row in rows).encode('utf-8')


def parse_arguments(argv: list[str]) -> argparse.Namespace:
    here: Path = Path(__file__).resolve().parent
    parser: argparse.ArgumentParser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--slots', type=Path, required=True)
    parser.add_argument('--out', type=Path, required=True)
    parser.add_argument('--root', type=Path, default=here.parents[3])
    parser.add_argument('--matrix', type=Path, default=here.parent / 'gameplay' / 'adaptation-matrix.json')
    parser.add_argument('--sheets', type=Path, default=here / 'sheets')
    parser.add_argument('--upgrades', type=Path, default=here.parent / 'gameplay' / 'upgrades')
    parser.add_argument('--gameplay', type=Path, default=here.parent / 'gameplay')
    return parser.parse_args(argv)


def main(argv: list[str]) -> int:
    arguments: argparse.Namespace = parse_arguments(argv)
    try:
        slots: list[Slot] = load_slots(arguments.slots)
        sheets: dict[str, tuple[str, dict[str, object]]] = load_sheets(arguments.sheets)
        cases: dict[str, Case] = load_cases(arguments.gameplay, arguments.root)
        base: list[Row] = build_base_rows(arguments.matrix, sheets, cases)
        mutation_rows: list[Row]
        slot_rows: list[Row]
        mutation_rows, slot_rows = build_mutation_rows(slots)
        rows: list[Row] = sorted(build_ui_rows() + base + build_upgrade_rows(arguments.upgrades) + mutation_rows,
                                 key=row_order)
    except InputError as error:
        print('footage_manifest: ' + str(error), file=sys.stderr)
        return 2
    arguments.out.mkdir(parents=True, exist_ok=True)
    (arguments.out / 'manifest.jsonl').write_bytes(dump(rows))
    (arguments.out / 'slots.jsonl').write_bytes(dump(slot_rows))
    report(rows, slot_rows, [row['id'] for row in base if row['assertion'] is None])
    return 0


def report(rows: list[Row], slot_rows: list[Row], uncased: list[object]) -> None:
    counts: dict[str, int] = {population: sum(1 for row in rows if row['population'] == population)
                              for population in POPULATIONS}
    for population in POPULATIONS:
        print(population + ': ' + str(counts[population]) + ' (plan ' + str(PLAN_TOTALS[population]) + ')')
        if counts[population] != PLAN_TOTALS[population]:
            print('warning: ' + population + ' differs from the plan snapshot', file=sys.stderr)
    families: dict[str, int] = {}
    for row in rows:
        if row['population'] == 'mutation-pair':
            families[str(row['recipe'])] = families.get(str(row['recipe']), 0) + 1
    print('pair families: ' + ', '.join(family + '=' + str(families[family]) for family in sorted(families))
          + ' (plan ' + str(PLAN_PAIR_FAMILIES) + ')')
    print('total clips: ' + str(len(rows)) + ', slots: ' + str(len(slot_rows)))
    print('base without a gameplay assertion: ' + str(len(uncased)))


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))
