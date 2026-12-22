"""Library assembly from take receipts: per-clip mp4 and json, clips.json, coverage.tsv, index.html, the mutation
workbook, the R2 upload plan and the docs URL map.

    python3.14 -m recorder.publish [--out DIR] [--receipts DIR ...] [--queue FILE] [--catalog FILE] [--webm DIR]

The default output is build/demo/library. ~/Movies/Adapt/26.4 is written only when passed as --out. Nothing is uploaded
unless --upload is given.
"""
from __future__ import annotations

import argparse
import csv
import hashlib
import io
import json
import re
import shutil
import subprocess
import sys
import tomllib
import zipfile
from dataclasses import dataclass, field
from pathlib import Path
from xml.sax.saxutils import escape, quoteattr

import film_library
from clip_coverage import read_catalog, verified_gameplay
from footage_manifest import name_slug
from recorder import encode, jobs
from recorder.stage import ACTOR_NAME, OPPONENT_NAME

DEMO: Path = Path(__file__).resolve().parents[1]
ROOT: Path = DEMO.parents[3]
DEFAULT_OUT: Path = ROOT / 'build' / 'demo' / 'library'
DEFAULT_RECEIPTS: Path = ROOT / 'build' / 'demo' / 'takes'
DEFAULT_CATALOG: Path = ROOT / 'build' / 'demo' / 'manifest' / 'manifest.jsonl'
DEFAULT_WEBM: Path = ROOT / 'build' / 'demo' / 'webm'
DEFAULT_LANG: Path = ROOT / 'content' / 'src' / 'main' / 'resources' / 'adapt' / 'lang' / 'en_US.toml'
MOVIES: Path = Path.home() / 'Movies' / 'Adapt' / '26.4'

BUCKET: str = 'r2:volmit-docs-media'
HOST: str = 'https://media.volmitsoftware.com/'
GUIDE: str = 'https://docs.volmitsoftware.com/en/adapt/mutation-abilities/'
PREFIX: str = 'adapt-assets/demos/'
UPLOAD_HEADERS: tuple[str, ...] = ('Content-Type: video/webm', 'Cache-Control: public, max-age=86400')
PLAN: str = 'upload-plan.tsv'
DOCS_MAP: str = 'docs-media.json'
WORKBOOK: str = 'Mutation videos.xlsx'


@dataclass(frozen=True)
class View:
    suffix: str
    label: str
    client: str


@dataclass(frozen=True)
class Population:
    category: str
    folder: str
    kinds: dict[str, str]


VIEWS: dict[str, View] = {
    'modded': View('', 'Modded', 'Adapt client'),
    'plain': View('plain', 'Plain', 'Plain Minecraft'),
    'pack': View('pack', 'Resource pack', 'Resource pack only'),
    'metal': View('metal', 'Modded · Metal', 'Adapt client with Metal Ultra'),
}
CAMERAS: dict[str, tuple[str, str]] = {'actor': ('', 'First person'), 'observer': ('observer', 'Third person')}
# Keyed by gameplay id prefix. `kinds` maps the recording camera to the R2 key suffix the docs use for it.
POPULATIONS: dict[str, Population] = {
    'ability': Population('Mutations', 'mutations', {'actor': 'pov', 'observer': 'ingame'}),
    'base': Population('Adaptations', 'adaptations', {'actor': 'pov', 'observer': 'observer'}),
    'upgrade': Population('Upgrades', 'upgrades', {'actor': 'pov', 'observer': 'observer'}),
    'ceremony': Population('Ceremonies', 'progression', {'actor': 'ingame', 'observer': 'ingame'}),
    'mastery': Population('Masteries', 'masteries', {'actor': 'ingame', 'observer': 'ingame'}),
}
# `#tag` on a sheet entry key.
ALTERNATES: dict[str, str] = {'overcharge': 'Overcharge', 'manual': 'Manual mark', 'owner': 'Owner view'}
# Entries of isolated/*.json share their id with a sheet entry, so the file decides the variant.
ISOLATED: dict[tuple[str, str], tuple[str, str]] = {
    ('isolated/agility.json', 'adapt:agility/upgrade/skyrunner'): ('jump', 'Second jump'),
    ('isolated/architect.json', 'adapt:architect/chalk_line'): ('build', 'Five blocks from one spot'),
    ('isolated/chronos-bottle.json', 'adapt:chronos/instant_recall'): ('full', '15 seconds'),
    ('isolated/chronos-bottle.json', 'adapt:chronos/stasis_field'): ('extended', 'Four extra seconds'),
    ('isolated/chronos-bottle.json', 'adapt:chronos/time_bomb'): ('extended', 'Four extra seconds'),
    ('isolated/chronos-return.json', 'adapt:chronos/temporal_echo'): ('return', 'Offensive rewind'),
    ('isolated/chronos.json', 'adapt:chronos/temporal_echo'): ('melee', 'Melee shade'),
    ('isolated/chronos.json', 'adapt:chronos/upgrade/frozen_moment'): ('side', 'Side view'),
    ('isolated/chronos.json', 'adapt:chronos/stasis_field'): ('side', 'Side view'),
    ('isolated/discovery.json', 'adapt:discovery/insight'): ('side', 'Side view'),
    ('isolated/kinetics.json', 'adapt:kinetics/breachwright'): ('side', 'Side view'),
    ('isolated/kinetics.json', 'adapt:kinetics/charge_lance'): ('side', 'Side view'),
    ('isolated/kinetics.json', 'adapt:kinetics/quake_guard'): ('side', 'Side view'),
}
CEREMONY_EVENTS: dict[str, str] = {'level_up': 'Level 15', 'masterwork': 'Masterwork'}
SKILL_NAMES: dict[str, str] = {'tragoul': 'Trag’Oul'}


@dataclass
class Options:
    receipts: list[Path] = field(default_factory=lambda: [DEFAULT_RECEIPTS])
    queue: Path = jobs.QUEUE
    catalog: Path = DEFAULT_CATALOG
    lang: Path = DEFAULT_LANG
    out: Path = DEFAULT_OUT
    webm: Path = DEFAULT_WEBM
    rejected: Path | None = None
    encode_webm: bool = False


@dataclass
class Take:
    receipt: dict
    path: Path
    job: jobs.Job
    mtime: int


@dataclass
class Clip:
    file: str
    entry: dict
    take: Take
    variant: str
    kind: str


@dataclass
class Library:
    clips: list[dict]
    plan: list[dict]
    docs: dict[str, list[dict]]
    stale_webm: list[str]
    unreadable: list[str]


def digest(path: Path, algorithm: str = 'sha256') -> str:
    with path.open('rb') as reader:
        return hashlib.file_digest(reader, algorithm).hexdigest()


def skill_name(skill: str) -> str:
    return SKILL_NAMES.get(skill, skill.replace('_', ' ').title())


def r2_key(gameplay_id: str, kind: str, sha256: str, *, name: str = '', skill: str = '', variant: str = '') -> str:
    """The bucket key of a docs WebM. `sha256` is the WebM's digest; `variant` is the stem suffix (`plain`, `return-pack`).

    Mutations: demos/mutations/<lead>-<partner>/<slot>-<name slug>[-variant].<sha12>-<pov|ingame|observer>.webm
    Adaptations: demos/<skill>/<adaptation>[-variant].<sha12>-<pov|observer>.webm
    Upgrades: demos/<skill>/upgrade-<upgrade>[-variant].<sha12>-<pov|observer>.webm
    Masterworks: demos/masterworks/<skill>.<sha12>-ingame.webm
    """
    if not re.fullmatch(r'[0-9a-f]{64}', sha256):
        raise ValueError('not a sha256: ' + sha256)
    if variant and not re.fullmatch(r'[a-z0-9_]+(-[a-z0-9_]+)*', variant):
        raise ValueError('bad variant ' + variant)
    population, _, rest = gameplay_id.partition(':')
    extra: str = '-' + variant if variant else ''
    tail: str = f'.{sha256[:12]}-{kind}.webm'
    if population == 'ability':
        match = re.fullmatch(r'([a-z]+)-([a-z]+):([1-3])', rest)
        if not match or kind not in ('pov', 'ingame', 'observer') or not name:
            raise ValueError(f'no mutation key for {gameplay_id} {kind} name={name!r}')
        lead, partner, slot = match.groups()
        return f'{PREFIX}mutations/{lead}-{partner}/{slot}-{name_slug(name)}{extra}{tail}'
    if population in ('base', 'upgrade') and kind in ('pov', 'observer'):
        match = re.fullmatch(r'adapt:([a-z_]+)/upgrade/([a-z0-9_]+)' if population == 'upgrade' else r'adapt:([a-z_]+)/([a-z0-9_]+)', rest)
        if match:
            segment, slug = match.groups()
            folder: str = segment if population == 'upgrade' else skill
            if not folder:
                raise ValueError('adaptation keys need the skill folder: ' + gameplay_id)
            return f'{PREFIX}{folder}/{"upgrade-" if population == "upgrade" else ""}{slug}{extra}{tail}'
    if population == 'ceremony' and kind == 'ingame' and not variant:
        match = re.fullmatch(r'([a-z_]+):masterwork', rest)
        if match:
            return f'{PREFIX}masterworks/{match.group(1)}{tail}'
    raise ValueError(f'no R2 key scheme for {gameplay_id} as {kind}')


def load_jobs(queue: Path) -> dict[str, jobs.Job]:
    return {row['job']['id']: jobs.Job.from_dict(row['job']) for row in jobs.Queue(queue).read()}


def check_identity(path: Path, receipt: dict, job: jobs.Job) -> None:
    """Every published take shows the studio actor, and an opponent take the studio opponent, each in a staged skin."""
    if receipt.get('actor') != ACTOR_NAME or not receipt.get('skin'):
        raise ValueError(f'{path}: the actor is {receipt.get("actor")!r} with skin {receipt.get("skin")!r}, not {ACTOR_NAME} in its own skin')
    if 'opponent' in job.needs and (receipt.get('opponent') != OPPONENT_NAME or not receipt.get('opponentSkin')):
        raise ValueError(f'{path}: the opponent is {receipt.get("opponent")!r} with skin {receipt.get("opponentSkin")!r}, '
                         f'not {OPPONENT_NAME} in its own skin')


def load_takes(roots: list[Path], queued: dict[str, jobs.Job]) -> tuple[list[Take], list[str]]:
    takes: list[Take] = []
    unreadable: list[str] = []
    for root in roots:
        for path in sorted(root.rglob('*.json')):
            try:
                receipt: object = json.loads(path.read_text(encoding='utf-8'))
            except (json.JSONDecodeError, UnicodeDecodeError):
                unreadable.append(str(path))
                continue
            if not isinstance(receipt, dict) or not {'gameplay_id', 'clip', 'attempt'} <= receipt.keys():
                continue
            job: jobs.Job | None = queued.get(str(receipt.get('id')))
            if job is None:
                raise ValueError(f'{path}: take {receipt.get("id")} is not a job in the queue')
            for name in ('gameplay_id', 'camera', 'view'):
                if receipt.get(name) != getattr(job, name):
                    raise ValueError(f'{path}: {name} {receipt.get(name)!r} differs from job {job.id} ({getattr(job, name)!r})')
            if receipt.get('passed') is True:
                check_identity(path, receipt, job)
            takes.append(Take(receipt, path, job, path.stat().st_mtime_ns))
    return takes, unreadable


def alternate(job: jobs.Job) -> tuple[str, str]:
    if job.population == 'isolated':
        declared: tuple[str, str] | None = ISOLATED.get((job.source, job.entry_key))
        if declared is None:
            raise ValueError(f'{job.source} {job.entry_key} has no row in the ISOLATED variant table')
        return declared
    _, mark, tag = job.entry_key.partition('#')
    if not mark:
        return '', ''
    if tag not in ALTERNATES:
        raise ValueError(f'{job.entry_key}: alternate {tag} has no row in the ALTERNATES variant table')
    return tag, ALTERNATES[tag]


def passing(take: Take) -> bool:
    receipt: dict = take.receipt
    if receipt.get('passed') is not True:
        return False
    if take.job.gameplay_id.partition(':')[0] in ('ability', 'base', 'upgrade'):
        return verified_gameplay(receipt)
    return True


def base_title(gameplay_id: str, catalog: dict[str, dict], lang: dict) -> str:
    population, _, rest = gameplay_id.partition(':')
    if population == 'ability':
        return str(catalog[gameplay_id]['name'])
    if population == 'base':
        segment, slug = rest.removeprefix('adapt:').split('/', 1)
        return str(lang[segment][slug]['name'])
    skill, _, slug = rest.removeprefix('adapt:').split('/', 2)
    return str(lang['upgrade'][skill][slug]['name'])


def describe(take: Take, catalog: dict[str, dict], lang: dict) -> tuple[str, dict, str]:
    """Library path, clips.json entry and R2 stem variant of one take."""
    job: jobs.Job = take.job
    receipt: dict = take.receipt
    population_key, _, rest = job.gameplay_id.partition(':')
    population: Population | None = POPULATIONS.get(population_key)
    if population is None:
        raise ValueError(f'{take.path}: no library population for {job.gameplay_id}')
    if job.view not in VIEWS or job.camera not in CAMERAS:
        raise ValueError(f'{take.path}: undeclared view {job.view} or camera {job.camera}')
    clip: dict = receipt['clip']
    if not (int(clip.get('width', 0)) > 0 and int(clip.get('height', 0)) > 0):
        raise ValueError(f'{take.path}: the receipt has no resolution')
    if not (clip.get('fps', 0) > 0 and clip.get('frames', 0) > 0):
        raise ValueError(f'{take.path}: the receipt has no frame rate or frame count')
    view: View = VIEWS[job.view]
    camera_suffix, camera_label = CAMERAS[job.camera]
    tag, tag_label = alternate(job)
    skill: str = job.skill
    entry: dict = {key: value for key, value in receipt.items() if key != 'clip'}
    entry.update(fps=clip['fps'], frames=clip['frames'], width=clip['width'], height=clip['height'], sha256=clip['sha256'],
                 bytes=clip['bytes'], dropped=clip.get('dropped', 0), view=view.label, camera=job.camera, skill=skill,
                 category=population.category)
    variant: str = '-'.join(part for part in (tag, view.suffix) if part)
    if population_key in ('ceremony', 'mastery'):
        key: str = rest.split(':', 1)[1]
        if population_key == 'ceremony':
            if key not in CEREMONY_EVENTS:
                raise ValueError(f'{take.path}: unknown ceremony event {key}')
            folder: str = population.folder + '/' + (view.suffix + '/' if view.suffix else '')
            file: str = f'{folder}{skill}-{key}.mp4'
            entry.update(event=key, name=skill_name(skill) + ' · ' + CEREMONY_EVENTS[key], details='Ceremony replay')
        else:
            file = f'{population.folder}/{skill}/{key}{"-" + variant if variant else ""}.mp4'
            entry.update(name=skill_name(key), details='Ceremony replay')
        entry.pop('gameplay_id', None)
        entry['ceremony_id'] = job.gameplay_id
        return file, entry, variant
    if job.gameplay_id not in catalog:
        raise ValueError(f'{take.path}: {job.gameplay_id} is not in the catalog')
    if population_key == 'ability':
        partner, slot = rest.split(':')[0].split('-', 1)[1], rest.split(':')[1]
        stem: str = f'{partner}-{slot}'
    else:
        stem = rest.rsplit('/', 1)[1]
    suffix: str = '-'.join(part for part in (tag, view.suffix, camera_suffix) if part)
    file = f'{population.folder}/{skill}/{stem}{"-" + suffix if suffix else ""}.mp4'
    title: str = base_title(job.gameplay_id, catalog, lang)
    labels: list[str] = [title]
    if population_key == 'ability':
        labels.append(skill_name(skill) + ' + ' + skill_name(partner))
        entry['description'] = catalog[job.gameplay_id].get('assertion') or ''
    else:
        entry['ability_name'] = title
    labels += [label for label in (tag_label, view.label if view.suffix else '', camera_label if camera_suffix else '') if label]
    entry.update(name=' · '.join(labels), details='Gameplay checks passed')
    return file, entry, variant


def select(takes: list[Take], rejected: set[str]) -> dict[str, Take]:
    """The newest passing receipt per job; a later attempt breaks a tie."""
    chosen: dict[str, Take] = {}
    for take in takes:
        if not passing(take) or take.receipt['clip'].get('sha256') in rejected:
            continue
        current: Take | None = chosen.get(take.job.id)
        if current is None or (take.mtime, take.receipt['attempt']) > (current.mtime, current.receipt['attempt']):
            chosen[take.job.id] = take
    return chosen


def source_of(take: Take) -> Path:
    path: Path = Path(take.receipt['clip']['path'])
    return path if path.is_absolute() else take.path.parent / path


def place(take: Take, target: Path) -> None:
    source: Path = source_of(take)
    clip: dict = take.receipt['clip']
    if not source.is_file() or source.stat().st_size != clip['bytes'] or digest(source) != clip['sha256']:
        raise ValueError(f'{take.path}: {source} does not match its receipt')
    target.parent.mkdir(parents=True, exist_ok=True)
    if target.is_file() and target.stat().st_size == clip['bytes'] and digest(target) == clip['sha256']:
        return
    partial: Path = target.with_name(target.name + '.partial')
    shutil.copyfile(source, partial)
    partial.replace(target)


def write_text(path: Path, text: str) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    if path.is_file() and path.read_text(encoding='utf-8') == text:
        return
    partial: Path = path.with_name(path.name + '.partial')
    partial.write_text(text, encoding='utf-8')
    partial.replace(path)


def sidecar_source(webm: Path) -> object:
    try:
        return json.loads(webm.with_suffix('.webm.json').read_text(encoding='utf-8')).get('source')
    except (FileNotFoundError, json.JSONDecodeError, AttributeError):
        return None


def encode_webms(clips: list[Clip], out: Path, webm_root: Path) -> None:
    """Encodes the docs WebM of every library mp4 whose WebM is missing or was made from another mp4, with its sidecar."""
    for clip in clips:
        webm: Path = (webm_root / clip.file).with_suffix('.webm')
        if webm.is_file() and sidecar_source(webm) == clip.entry['sha256']:
            continue
        fields: dict = encode.webm(out / clip.file, webm)
        write_text(webm.with_suffix('.webm.json'), json.dumps(fields, indent=2, sort_keys=True) + '\n')


def keyed(clips: list[Clip], webm_root: Path, catalog: dict[str, dict]) -> tuple[list[dict], dict[str, list[dict]], list[str]]:
    """Upload plan rows and docs URL map for every clip whose WebM was encoded from the current mp4."""
    plan: list[dict] = []
    docs: dict[str, list[dict]] = {}
    stale: list[str] = []
    for clip in clips:
        webm: Path = (webm_root / clip.file).with_suffix('.webm')
        if not webm.is_file():
            continue
        if sidecar_source(webm) != clip.entry['sha256']:
            stale.append(clip.file)
            continue
        gameplay_id: str = clip.take.job.gameplay_id
        sha256: str = digest(webm)
        try:
            key: str = r2_key(gameplay_id, clip.kind, sha256, name=str(catalog.get(gameplay_id, {}).get('name') or ''),
                              skill=clip.take.job.skill, variant=clip.variant)
        except ValueError:
            continue
        plan.append({'path': str(webm), 'key': key, 'bytes': webm.stat().st_size, 'sha256': sha256})
        if gameplay_id in catalog:
            docs.setdefault(gameplay_id, []).append({'camera': clip.take.job.camera, 'kind': clip.kind, 'view': clip.take.job.view,
                                                     'variant': clip.variant, 'file': clip.file, 'url': HOST + key})
    return plan, docs, stale


def build(options: Options) -> Library:
    catalog: dict[str, dict] = read_catalog(options.catalog)
    lang: dict = tomllib.loads(options.lang.read_text(encoding='utf-8'))
    rejected: set[str] = set(json.loads(options.rejected.read_text())) if options.rejected else set()
    takes, unreadable = load_takes(options.receipts, load_jobs(options.queue))
    takes = [take for take in takes if take.job.population != 'ui']
    attempts: set[str] = {take.job.gameplay_id for take in takes if take.job.gameplay_id in catalog}
    out: Path = options.out
    clips: list[Clip] = []
    seen: dict[str, str] = {}
    for job_id, take in sorted(select(takes, rejected).items()):
        file, entry, variant = describe(take, catalog, lang)
        if file in seen:
            raise ValueError(f'jobs {seen[file]} and {job_id} both publish {file}')
        seen[file] = job_id
        entry['file'] = file
        population: Population = POPULATIONS[take.job.gameplay_id.partition(':')[0]]
        clips.append(Clip(file, entry, take, variant, population.kinds[take.job.camera]))
    clips.sort(key=lambda clip: clip.file)
    for clip in clips:
        target: Path = out / clip.file
        place(clip.take, target)
        write_text(target.with_suffix('.json'), json.dumps(clip.take.receipt, indent=2, sort_keys=True) + '\n')
    entries: list[dict] = [clip.entry for clip in clips]
    progression: list[dict] = [dict(entry, file=entry['file'].removeprefix('progression/'))
                               for entry in entries if entry['category'] == 'Ceremonies']
    if progression:
        write_text(out / 'progression' / 'clips.json', json.dumps(progression, indent=2) + '\n')
    if options.encode_webm:
        encode_webms(clips, out, options.webm)
    plan, docs, stale = keyed(clips, options.webm, catalog)
    write_text(out / PLAN, plan_text(plan))
    write_text(out / DOCS_MAP, json.dumps(docs, indent=2, sort_keys=True) + '\n')
    workbook_bytes: bytes = workbook([clip for clip in clips if clip.entry['category'] == 'Mutations'], catalog,
                                     {row['path']: row['key'] for row in plan}, options.webm)
    target_book: Path = out / WORKBOOK
    if not target_book.is_file() or target_book.read_bytes() != workbook_bytes:
        partial: Path = target_book.with_name(target_book.name + '.partial')
        partial.write_bytes(workbook_bytes)
        partial.replace(target_book)
    film_library.publish(out, entries, catalog, attempts, rejected)
    return Library(entries, plan, docs, stale, unreadable)


def plan_text(plan: list[dict]) -> str:
    lines: list[str] = ['path\tkey\tbytes\tsha256']
    lines += [f"{row['path']}\t{row['key']}\t{row['bytes']}\t{row['sha256']}" for row in plan]
    return '\n'.join(lines) + '\n'


def column(index: int) -> str:
    return 'ABCDEFGHIJKLMNOPQRSTUVWXYZ'[index]


def workbook(clips: list[Clip], catalog: dict[str, dict], keys: dict[str, str], webm_root: Path) -> bytes:
    """One sheet listing every mutation clip with links to its guide heading and its public WebM."""
    headers: list[str] = ['Lead skill', 'Partner', 'Slot', 'Ability', 'Camera', 'Client', 'Seconds', 'Video', 'Recording']
    widths: list[int] = [16, 16, 7, 30, 14, 30, 10, 10, 47]
    rows: list[str] = []
    links: list[tuple[str, str, str | None, str]] = []

    def text(ref: str, value: str, style: int = 0) -> str:
        return f'<c r="{ref}" s="{style}" t="inlineStr"><is><t xml:space="preserve">{escape(value)}</t></is></c>'

    def number(ref: str, value: float) -> str:
        return f'<c r="{ref}"><v>{value:g}</v></c>'

    rows.append('<row r="1">' + ''.join(text(f'{column(i)}1', header, 1) for i, header in enumerate(headers)) + '</row>')
    for index, clip in enumerate(clips, 2):
        job: jobs.Job = clip.take.job
        lead, rest = job.gameplay_id.removeprefix('ability:').split('-', 1)
        partner, slot = rest.split(':')
        name: str = str(catalog[job.gameplay_id]['name'])
        entry: dict = clip.entry
        webm: str = str((webm_root / clip.file).with_suffix('.webm'))
        cells: list[str] = [text(f'A{index}', skill_name(lead)), text(f'B{index}', skill_name(partner)), number(f'C{index}', int(slot)),
                            text(f'D{index}', name, 2), text(f'E{index}', CAMERAS[job.camera][1]),
                            text(f'F{index}', VIEWS[job.view].client), number(f'G{index}', round(entry['frames'] / entry['fps'], 2))]
        links.append((f'D{index}', GUIDE + lead, name_slug(name), 'Read the guide for ' + name))
        if webm in keys:
            cells.append(text(f'H{index}', 'Watch', 2))
            links.append((f'H{index}', HOST + keys[webm], None, 'Play ' + name))
        cells.append(text(f'I{index}', clip.file))
        rows.append(f'<row r="{index}">' + ''.join(cells) + '</row>')
    last: int = len(clips) + 1
    relations: str = ''.join(f'<Relationship Id="rId{i}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/hyperlink" '
                             f'Target={quoteattr(target)} TargetMode="External"/>' for i, (_, target, _, _) in enumerate(links, 1))
    hyperlinks: str = ''.join(f'<hyperlink ref="{ref}" r:id="rId{i}"' + (f' location={quoteattr(location)}' if location else '')
                              + f' tooltip={quoteattr(tip)}/>' for i, (ref, _, location, tip) in enumerate(links, 1))
    sheet: str = ('<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
                  '<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" '
                  'xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">'
                  '<sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/>'
                  '</sheetView></sheetViews><cols>'
                  + ''.join(f'<col min="{i}" max="{i}" width="{w}" customWidth="1"/>' for i, w in enumerate(widths, 1))
                  + '</cols><sheetData>' + ''.join(rows) + '</sheetData>'
                  + f'<autoFilter ref="A1:I{last}"/>'
                  + (f'<hyperlinks>{hyperlinks}</hyperlinks>' if links else '') + '</worksheet>')
    parts: dict[str, str] = {
        '[Content_Types].xml': '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">'
        '<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>'
        '<Default Extension="xml" ContentType="application/xml"/>'
        '<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>'
        '<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>'
        '<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>'
        '</Types>',
        '_rels/.rels': '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
        '<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>'
        '</Relationships>',
        'xl/workbook.xml': '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" '
        'xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">'
        '<sheets><sheet name="Mutation videos" sheetId="1" r:id="rId1"/></sheets>'
        '<definedNames><definedName name="_xlnm._FilterDatabase" localSheetId="0" hidden="1">'
        f"'Mutation videos'!$A$1:$I${last}</definedName></definedNames></workbook>",
        'xl/_rels/workbook.xml.rels': '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
        '<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>'
        '<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>'
        '</Relationships>',
        'xl/styles.xml': '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">'
        '<fonts count="3"><font><sz val="11"/><name val="Calibri"/></font><font><b/><sz val="11"/><name val="Calibri"/></font>'
        '<font><u/><sz val="11"/><color rgb="FF91304A"/><name val="Calibri"/></font></fonts>'
        '<fills count="2"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill></fills>'
        '<borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>'
        '<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>'
        '<cellXfs count="3"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>'
        '<xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"/>'
        '<xf numFmtId="0" fontId="2" fillId="0" borderId="0" xfId="0" applyFont="1"/></cellXfs>'
        '<cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>',
        'xl/worksheets/sheet1.xml': sheet,
        'xl/worksheets/_rels/sheet1.xml.rels': '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">' + relations + '</Relationships>',
    }
    buffer: io.BytesIO = io.BytesIO()
    with zipfile.ZipFile(buffer, 'w', zipfile.ZIP_DEFLATED) as book:
        for name, body in parts.items():
            book.writestr(zipfile.ZipInfo(name, date_time=(2026, 1, 1, 0, 0, 0)), body.encode('utf-8'), zipfile.ZIP_DEFLATED)
    return buffer.getvalue()


def upload_command(local: Path, key: str) -> list[str]:
    """`rclone copyto` of one WebM to its key. `--immutable` refuses to replace an object that differs."""
    if not key.startswith(PREFIX) or not key.endswith('.webm'):
        raise ValueError(f'refusing to upload {local} to {key}: docs media goes under {PREFIX}')
    command: list[str] = ['rclone', 'copyto', str(local), BUCKET + '/' + key, '--immutable', '--checksum']
    for header in UPLOAD_HEADERS:
        command += ['--header-upload', header]
    return command


def upload(plan: Path, *, upload: bool = False) -> list[str]:
    """Uploads every row of an upload plan. Refuses unless `upload` is True (the `--upload` flag)."""
    if upload is not True:
        raise PermissionError('upload refused: pass --upload to send the plan to R2')
    with plan.open(newline='', encoding='utf-8') as stream:
        rows: list[dict] = list(csv.DictReader(stream, delimiter='\t'))
    for row in rows:
        local: Path = Path(row['path'])
        if local.stat().st_size != int(row['bytes']) or digest(local) != row['sha256']:
            raise ValueError(f'{local} changed since the plan was written')
    sent: list[str] = []
    for row in rows:
        subprocess.run(upload_command(Path(row['path']), row['key']), check=True)
        sent.append(row['key'])
    return sent


def parse(argv: list[str]) -> argparse.Namespace:
    parser: argparse.ArgumentParser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('--out', type=Path, default=DEFAULT_OUT, help='library folder (default build/demo/library)')
    parser.add_argument('--receipts', type=Path, action='append', help='folder searched for take receipts; repeatable')
    parser.add_argument('--queue', type=Path, default=jobs.QUEUE)
    parser.add_argument('--catalog', type=Path, default=DEFAULT_CATALOG, help='footage_manifest.py manifest.jsonl')
    parser.add_argument('--lang', type=Path, default=DEFAULT_LANG)
    parser.add_argument('--webm', type=Path, default=DEFAULT_WEBM, help='docs WebMs mirroring the library layout')
    parser.add_argument('--rejected', type=Path, help='JSON object or list of clip sha256 values that must not publish')
    parser.add_argument('--encode-webm', action='store_true', help='encode missing or stale docs WebMs before keying them')
    parser.add_argument('--upload', action='store_true', help='send the upload plan to R2 after assembling')
    return parser.parse_args(argv)


def main(argv: list[str]) -> int:
    args: argparse.Namespace = parse(argv)
    options: Options = Options(receipts=args.receipts or [DEFAULT_RECEIPTS], queue=args.queue, catalog=args.catalog, lang=args.lang,
                               out=args.out.expanduser().resolve(), webm=args.webm, rejected=args.rejected,
                               encode_webm=args.encode_webm)
    library: Library = build(options)
    print(f'{len(library.clips)} clips in {options.out}; {len(library.plan)} WebMs keyed; {len(library.stale_webm)} stale WebMs')
    for path in library.unreadable:
        print('unreadable receipt ' + path)
    if args.upload:
        print(f'uploaded {len(upload(options.out / PLAN, upload=True))} objects')
    return 0


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))
