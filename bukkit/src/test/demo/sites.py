"""Natural-stage site catalog (CONTRACT-STAGE 10.1) and the entry-to-site resolver (10.5).

`python sites.py report` prints how every corpus entry resolves and which entries fail the L23 site checks.
"""
from __future__ import annotations

import argparse
import functools
import hashlib
import json
import math
import re
import sys
from collections import Counter
from collections.abc import Iterator
from dataclasses import dataclass
from pathlib import Path

DEMO: Path = Path(__file__).resolve().parent
FIXTURE: Path = DEMO.parent / 'gameplay' / 'fixture'
SITES: Path = FIXTURE / 'resources' / 'demo-sites'
OVERWORLD: str = 'minecraft:overworld'
NETHER: str = 'minecraft:the_nether'
END: str = 'minecraft:the_end'
WORLDS: tuple[str, ...] = (OVERWORLD, NETHER)
SITE_ID: re.Pattern[str] = re.compile(r'[a-z0-9]+(?:-[a-z0-9]+)*')
RESERVED: str = 'flat'
WEATHERS: tuple[str, ...] = ('clear', 'rain', 'thunder')
MEDIUMS: tuple[str, ...] = ('air', 'water')
BACKDROP_TYPES: tuple[str, ...] = ('SHEEP', 'PIG', 'CHICKEN', 'HORSE', 'GOAT', 'RABBIT', 'LLAMA')
FEATURE_KINDS: tuple[str, ...] = ('structure', 'block')
PEN_GAP: int = 26
PEN_REACH: int = 44
OVERWORLD_SPACING: float = 150.0
NETHER_SPACING: float = 96.0
# The cave sits in the quarry's own hill (10.1).
CLOSE_PAIRS: dict[frozenset[str], float] = {frozenset(('quarry', 'cave')): 64.0}
NIGHT_RANGE: tuple[int, int] = (13000, 23000)
NAMED_POPULATIONS: tuple[str, ...] = ('base', 'upgrade', 'ability', 'ceremony', 'mastery')
# Sites every clip of which would otherwise share a few frames: they need at least BUSY_VIEWPOINTS viewpoints, as does any
# site hosting more than BUSY_ENTRIES entries; every other site at least QUIET_VIEWPOINTS.
BUSY_SITES: tuple[str, ...] = ('meadow-flower', 'meadow-plains', 'meadow-birch', 'workshop')
BUSY_ENTRIES: int = 150
BUSY_VIEWPOINTS: int = 4
QUIET_VIEWPOINTS: int = 2


class Unresolved(ValueError):
    """An entry that no site can host."""


@dataclass(frozen=True)
class Pad:
    rect: tuple[int, int, int, int]
    y: int
    clear: int
    medium: str

    def holds(self, x: int, z: int) -> bool:
        return self.rect[0] <= x <= self.rect[2] and self.rect[1] <= z <= self.rect[3]


@dataclass(frozen=True)
class Band:
    rect: tuple[int, int, int, int]
    y: tuple[int, int]


@dataclass(frozen=True)
class Viewpoint:
    """An actor start: sets built here resolve every set-relative coordinate against anchor + at (no rotation)."""
    id: str
    at: tuple[int, int, int]
    hashed: bool
    bands: tuple[Band, ...]


@dataclass(frozen=True)
class Site:
    id: str
    world: str
    anchor: tuple[int, int, int] | None
    biomes: tuple[str, ...]
    box: tuple[int, int, int, int, int, int]
    margin: int
    pads: tuple[Pad, ...]
    viewpoints: tuple[Viewpoint, ...]
    assign: dict[str, str]
    walls: tuple[str, ...]
    spread: tuple[str, ...]
    views: dict
    time: int
    weathers: tuple[str, ...]
    night: dict | None
    pens: tuple[dict, ...]
    backdrop: tuple[dict, ...]
    features: tuple[dict, ...]
    sets: tuple[str, ...]
    skills: tuple[str, ...]

    @property
    def nether(self) -> bool:
        return self.world == NETHER

    def snapshot(self) -> tuple[int, int, int, int, int, int]:
        """V, anchor-relative: the box grown by the margin in x and z and by 4 down and up."""
        x1, y1, z1, x2, y2, z2 = self.box
        m: int = self.margin
        return x1 - m, y1 - 4, z1 - m, x2 + m, y2 + 4, z2 + m

    def sweep(self) -> tuple[int, int, int, int, int, int]:
        """S, anchor-relative: V grown by 32 in x and z, 16 up and 8 down."""
        x1, y1, z1, x2, y2, z2 = self.snapshot()
        return x1 - 32, y1 - 8, z1 - 32, x2 + 32, y2 + 16, z2 + 32

    def absolute(self, volume: tuple[int, int, int, int, int, int]) -> tuple[int, int, int, int, int, int]:
        if self.anchor is None:
            raise ValueError(f'site unpinned {self.id}')
        ax, ay, az = self.anchor
        x1, y1, z1, x2, y2, z2 = volume
        return x1 + ax, y1 + ay, z1 + az, x2 + ax, y2 + ay, z2 + az

    def home(self) -> Pad:
        return next(pad for pad in self.pads if pad.holds(0, 0))

    @property
    def camera_bands(self) -> tuple[Band, ...]:
        """Every camera band of every viewpoint."""
        return tuple(band for viewpoint in self.viewpoints for band in viewpoint.bands)

    def viewpoint(self, viewpoint_id: str) -> Viewpoint:
        found: Viewpoint | None = next((viewpoint for viewpoint in self.viewpoints if viewpoint.id == viewpoint_id), None)
        if found is None:
            raise ValueError(f'viewpoint {viewpoint_id} is not a viewpoint of site {self.id}')
        return found

    def assignment(self, set_name: str, entry_key: str | None = None, open_set: bool = False) -> tuple[Viewpoint, str]:
        """The viewpoint a set is built at and how it was chosen (10.5): the file's assign ('site'), else for an open set
        or a set in the file's spread, with an entry key, the hash of the key ('entry'), else the hash of the set name
        ('set'), among hashed viewpoints."""
        if set_name in self.assign:
            return self.viewpoint(self.assign[set_name]), 'site'
        pool: list[Viewpoint] = [viewpoint for viewpoint in self.viewpoints if viewpoint.hashed]
        by_entry: bool = (open_set or set_name in self.spread) and bool(entry_key)
        return pool[stable_index(str(entry_key) if by_entry else set_name, len(pool))], 'entry' if by_entry else 'set'


@dataclass(frozen=True)
class Catalog:
    folder: Path
    world: dict
    sites: dict[str, Site]

    @property
    def default_site(self) -> str:
        return str(self.world['defaultSite'])

    @property
    def nether_site(self) -> str:
        return str(self.world['netherSite'])

    @property
    def spawn_site(self) -> str:
        return str(self.world['spawnSite'])

    @property
    def open_sets(self) -> tuple[str, ...]:
        return tuple(self.world['openSets'])

    def host_of(self, set_name: str) -> str | None:
        return next((site.id for site in self.sites.values() if set_name in site.sets), None)

    def skill_site(self, skill: str) -> str | None:
        return next((site.id for site in self.sites.values() if skill and skill in site.skills), None)


def stable_index(text: str, count: int) -> int:
    """First 8 bytes of sha256('viewpoint\\n' + text) as an unsigned big-endian number, modulo count (DemoSite.stableIndex)."""
    return int.from_bytes(hashlib.sha256(('viewpoint\n' + text).encode()).digest()[:8], 'big') % count


def ints(value: object, count: int) -> tuple[int, ...] | None:
    if isinstance(value, list) and len(value) == count and all(isinstance(item, int) and not isinstance(item, bool) for item in value):
        return tuple(value)
    return None


def ordered(rect: tuple[int, ...]) -> bool:
    return rect[0] <= rect[2] and rect[1] <= rect[3]


def gap(a: tuple[float, float, float, float], b: tuple[float, float, float, float]) -> float:
    """Horizontal Chebyshev distance between two [x1, z1, x2, z2] rectangles; 0 when they touch or overlap."""
    return max(0.0, a[0] - b[2], b[0] - a[2], a[1] - b[3], b[1] - a[3])


def intersects(a: tuple[int, ...], b: tuple[int, ...]) -> bool:
    return all(a[axis] <= b[axis + 3] and b[axis] <= a[axis + 3] for axis in range(3))


def parse_site(raw: dict, stem: str, problems: list[str]) -> Site | None:
    """One site file, with every schema problem appended to `problems`; None when the file cannot become a Site."""
    def problem(text: str) -> None:
        problems.append(f'{stem}: {text}')

    site_id: object = raw.get('id')
    if not isinstance(site_id, str) or not SITE_ID.fullmatch(site_id):
        problem(f'id {site_id!r} is not a site id')
        return None
    if site_id != stem:
        problem(f'id {site_id} differs from the file stem')
    if site_id == RESERVED:
        problem('flat is reserved for the code-defined site')
    world: object = raw.get('world')
    if world not in WORLDS:
        problem(f'world {world!r} is not one of {", ".join(WORLDS)}')
        return None
    anchor_raw: object = raw.get('anchor')
    anchor: tuple[int, ...] | None = None if anchor_raw is None else ints(anchor_raw, 3)
    if anchor_raw is not None and anchor is None:
        problem('anchor is not three integers')
    box: tuple[int, ...] | None = ints(raw.get('box'), 6)
    if box is None:
        problem('box is not six integers')
        return None
    x1, y1, z1, x2, y2, z2 = box
    if not (x1 <= 0 <= x2 and y1 <= 0 <= y2 and z1 <= 0 <= z2):
        problem('box does not contain (0, 0, 0)')
    if not all(-64 <= value <= 64 for value in (x1, x2, z1, z2)):
        problem('box reaches past 64 blocks horizontally')
    if not (-24 <= y1 <= 0 <= y2 <= 56):
        problem('box y must satisfy -24 <= y1 <= 0 <= y2 <= 56')
    margin: object = raw.get('margin')
    if not isinstance(margin, int) or not 8 <= margin <= 16:
        problem(f'margin {margin!r} is outside 8..16')
        margin = 12
    pads: list[Pad] = []
    for index, pad in enumerate(raw.get('pads') or []):
        rect: tuple[int, ...] | None = ints(pad.get('rect'), 4) if isinstance(pad, dict) else None
        if rect is None or not ordered(rect) or not isinstance(pad.get('y'), int) or not isinstance(pad.get('clear'), int):
            problem(f'pad {index} is malformed')
            continue
        if pad.get('medium') not in MEDIUMS:
            problem(f'pad {index} medium {pad.get("medium")!r} is not air or water')
        if pad['clear'] < 1:
            problem(f'pad {index} clear must be at least 1')
        if not (x1 <= rect[0] and rect[2] <= x2 and z1 <= rect[1] and rect[3] <= z2 and y1 <= pad['y'] - 1 and pad['y'] <= y2):
            problem(f'pad {index} lies outside the box')
        pads.append(Pad(rect, pad['y'], pad['clear'], str(pad.get('medium'))))
    if sum(1 for pad in pads if pad.holds(0, 0)) != 1:
        problem('exactly one pad must contain column (0, 0)')
    snapshot: tuple[int, int, int, int, int, int] = (x1 - int(margin), y1 - 4, z1 - int(margin), x2 + int(margin), y2 + 4, z2 + int(margin))
    viewpoints: list[Viewpoint] = []
    raw_viewpoints: object = raw.get('viewpoints')
    if not isinstance(raw_viewpoints, list) or not raw_viewpoints:
        problem('viewpoints must hold at least one viewpoint')
        raw_viewpoints = []
    for index, entry in enumerate(raw_viewpoints):
        at: tuple[int, ...] | None = ints(entry.get('at'), 3) if isinstance(entry, dict) else None
        viewpoint_id: object = entry.get('id') if isinstance(entry, dict) else None
        if at is None or not isinstance(viewpoint_id, str) or not SITE_ID.fullmatch(viewpoint_id) \
                or not isinstance(entry.get('hashed'), bool):
            problem(f'viewpoint {index} is malformed (id, at [x, y, z], hashed)')
            continue
        name: str = f'viewpoint {viewpoint_id}'
        if any(viewpoint.id == viewpoint_id for viewpoint in viewpoints):
            problem(f'{name} is listed twice')
        if not (x1 <= at[0] <= x2 and y1 <= at[1] <= y2 and z1 <= at[2] <= z2):
            problem(f'{name} at {list(at)} lies outside the box')
        # The home viewpoint is the anchor itself; cliff and shore start their sets above it, on the ledge or the dock.
        if index > 0 and not any(pad.holds(at[0], at[2]) and pad.y == at[1] for pad in pads):
            problem(f'{name} at {list(at)} does not stand on a pad at its y')
        bands: list[Band] = []
        for band_index, band in enumerate(entry.get('cameraBands') or []):
            rect = ints(band.get('rect'), 4) if isinstance(band, dict) else None
            heights: tuple[int, ...] | None = ints(band.get('y'), 2) if isinstance(band, dict) else None
            if rect is None or heights is None or not ordered(rect) or heights[0] > heights[1]:
                problem(f'{name} camera band {band_index} is malformed')
                continue
            if not (snapshot[0] <= rect[0] and rect[2] <= snapshot[3] and snapshot[2] <= rect[1] and rect[3] <= snapshot[5]
                    and snapshot[1] <= heights[0] and heights[1] <= snapshot[4]):
                problem(f'{name} camera band {band_index} lies outside the snapshot volume')
            bands.append(Band((rect[0], rect[1], rect[2], rect[3]), (heights[0], heights[1])))
        viewpoints.append(Viewpoint(viewpoint_id, (at[0], at[1], at[2]), bool(entry['hashed']), tuple(bands)))
    if viewpoints and viewpoints[0].at != (0, 0, 0):
        problem('the first viewpoint must be at [0, 0, 0]')
    if viewpoints and not any(viewpoint.hashed for viewpoint in viewpoints):
        problem('no viewpoint is hashed; at least one must take the sets the site file does not assign')
    assign: object = raw.get('assign')
    if not isinstance(assign, dict) or not all(isinstance(value, str) for value in assign.values()):
        problem('assign must map set names to viewpoint ids')
        assign = {}
    for set_name, viewpoint_id in assign.items():
        if not any(viewpoint.id == viewpoint_id for viewpoint in viewpoints):
            problem(f'assign {set_name} names viewpoint {viewpoint_id}, which does not exist')
    walls: object = raw.get('walls')
    if not isinstance(walls, list) or not all(isinstance(name, str) for name in walls):
        problem('walls must be a list of set names')
        walls = []
    spread: object = raw.get('spread', [])
    if not isinstance(spread, list) or not all(isinstance(name, str) for name in spread):
        problem('spread must be a list of set names')
        spread = []
    for set_name in spread:
        if isinstance(assign, dict) and set_name in assign:
            problem(f'spread {set_name} is also assigned to a viewpoint')
    views: object = raw.get('views')
    if not isinstance(views, dict) or any(not isinstance(views.get(side), dict) or not isinstance(views[side].get('min'), int)
                                          or not isinstance(views[side].get('max'), int) or views[side]['min'] > views[side]['max']
                                          for side in ('north', 'west')):
        problem('views needs north and west with min <= max')
        views = {}
    time_of_day: object = raw.get('time')
    if not isinstance(time_of_day, int) or not 0 <= time_of_day <= 23999:
        problem(f'time {time_of_day!r} is outside 0..23999')
        time_of_day = 6000
    weathers: object = raw.get('weathers')
    if not isinstance(weathers, list) or 'clear' not in weathers or any(weather not in WEATHERS for weather in weathers):
        problem('weathers must be a subset of clear, rain, thunder containing clear')
        weathers = ['clear']
    if world == NETHER and weathers != ['clear']:
        problem('Nether weathers must be ["clear"]')
    night: object = raw.get('night')
    if night is not None:
        if not isinstance(night, dict) or not isinstance(night.get('time'), int) or not isinstance(night.get('lights'), bool) \
                or not NIGHT_RANGE[0] <= night['time'] <= NIGHT_RANGE[1]:
            problem('night must be null or {"time": 13000..23000, "lights": bool}')
            night = None
        elif world == NETHER:
            problem('Nether night must be null')
    pens: list[dict] = [pen for pen in raw.get('pens') or [] if isinstance(pen, dict)]
    pen_rects: dict[str, tuple[int, ...]] = {}
    for pen in pens:
        rect = ints(pen.get('rect'), 4)
        if rect is None or not ordered(rect) or not isinstance(pen.get('id'), str) or not isinstance(pen.get('fence'), str):
            problem(f'pen {pen.get("id")!r} is malformed')
            continue
        pen_rects[pen['id']] = rect
        horizontal: tuple[int, int, int, int] = (x1, z1, x2, z2)
        if gap(rect, horizontal) < PEN_GAP:
            problem(f'pen {pen["id"]} is closer than {PEN_GAP} blocks to the box')
        if not (x1 - PEN_REACH <= rect[0] and rect[2] <= x2 + PEN_REACH and z1 - PEN_REACH <= rect[1] and rect[3] <= z2 + PEN_REACH):
            problem(f'pen {pen["id"]} lies outside the box grown by {PEN_REACH}')
    backdrop: list[dict] = [animal for animal in raw.get('backdrop') or [] if isinstance(animal, dict)]
    for animal in backdrop:
        at: object = animal.get('at')
        pen_rect: tuple[int, ...] | None = pen_rects.get(str(animal.get('pen')))
        if animal.get('type') not in BACKDROP_TYPES:
            problem(f'backdrop type {animal.get("type")!r} is not one of {", ".join(BACKDROP_TYPES)}')
        if pen_rect is None:
            problem(f'backdrop pen {animal.get("pen")!r} is not a pen of this site')
        elif not (isinstance(at, list) and len(at) == 2 and pen_rect[0] <= at[0] <= pen_rect[2] + 1 and pen_rect[1] <= at[1] <= pen_rect[3] + 1):
            problem(f'backdrop {animal.get("type")} at {at!r} is outside pen {animal.get("pen")}')
    features: list[dict] = [feature for feature in raw.get('features') or [] if isinstance(feature, dict)]
    for feature in features:
        at = feature.get('at')
        if feature.get('kind') not in FEATURE_KINDS or not isinstance(feature.get('id'), str) \
                or not (isinstance(at, list) and len(at) == 3):
            problem(f'feature {feature!r} is malformed')
    sets: object = raw.get('sets')
    skills: object = raw.get('skills')
    if not isinstance(sets, list) or not all(isinstance(name, str) for name in sets):
        problem('sets is not a list of names')
        sets = []
    if not isinstance(skills, list) or not all(isinstance(name, str) for name in skills):
        problem('skills is not a list of names')
        skills = []
    return Site(site_id, str(world), None if anchor is None else (anchor[0], anchor[1], anchor[2]),
                tuple(raw.get('biomes') or ()), (x1, y1, z1, x2, y2, z2), int(margin), tuple(pads), tuple(viewpoints), dict(assign),
                tuple(walls), tuple(spread), dict(views),
                int(time_of_day), tuple(weathers), night if isinstance(night, dict) else None, tuple(pens), tuple(backdrop),
                tuple(features), tuple(sets), tuple(skills))


def validate(world: dict, sites: dict[str, Site]) -> list[str]:
    """Cross-site rules of 10.1: named sites in the right world, single hosting, anchor spacing and sweep overlap."""
    problems: list[str] = []
    for field, wanted in (('defaultSite', OVERWORLD), ('spawnSite', OVERWORLD), ('netherSite', NETHER)):
        name: object = world.get(field)
        if name not in sites:
            problems.append(f'world.json: {field} {name!r} is not a site')
        elif sites[str(name)].world != wanted:
            problems.append(f'world.json: {field} {name} is not a {wanted} site')
    open_sets: list[str] = list(world.get('openSets') or [])
    hosts: dict[str, str] = {}
    skill_hosts: dict[str, str] = {}
    for site in sites.values():
        for name in site.sets:
            if name in open_sets:
                problems.append(f'{site.id}: open set {name} must not be listed in sets')
            if name in hosts:
                problems.append(f'{site.id}: set {name} is already hosted by {hosts[name]}')
            hosts.setdefault(name, site.id)
        for set_name in list(site.assign) + list(site.walls):
            if set_name not in site.sets and set_name not in open_sets:
                problems.append(f'{site.id}: {set_name} in assign or walls is neither hosted by the site nor an open set')
        for set_name in site.spread:
            if set_name not in site.sets:
                problems.append(f'{site.id}: spread {set_name} is not hosted by the site')
        for skill in site.skills:
            if skill in skill_hosts:
                problems.append(f'{site.id}: skill {skill} is already listed by {skill_hosts[skill]}')
            skill_hosts.setdefault(skill, site.id)
    for keep in world.get('keep') or []:
        if not isinstance(keep, dict) or keep.get('world') not in WORLDS or ints(keep.get('at'), 3) is None \
                or not isinstance(keep.get('radiusChunks'), int) or not 1 <= keep['radiusChunks'] <= 8:
            problems.append(f'world.json: keep entry {keep!r} is malformed')
    pinned: list[Site] = [site for site in sites.values() if site.anchor is not None]
    for index, first in enumerate(pinned):
        for second in pinned[index + 1:]:
            if first.world != second.world:
                continue
            assert first.anchor is not None and second.anchor is not None
            distance: float = math.hypot(first.anchor[0] - second.anchor[0], first.anchor[2] - second.anchor[2])
            least: float = CLOSE_PAIRS.get(frozenset((first.id, second.id)),
                                           NETHER_SPACING if first.nether else OVERWORLD_SPACING)
            if distance < least:
                problems.append(f'{first.id} and {second.id} anchors are {distance:.0f} apart, under {least:.0f}')
            if intersects(first.absolute(first.sweep()), second.absolute(second.sweep())):
                problems.append(f'{first.id} and {second.id} sweep volumes intersect')
    return problems


def read_world(folder: Path) -> dict:
    path: Path = folder / 'world.json'
    if not path.is_file():
        raise FileNotFoundError(f'{path} is missing')
    world: object = json.loads(path.read_text(encoding='utf-8'))
    if not isinstance(world, dict):
        raise ValueError(f'{path} is not an object')
    return world


@functools.cache
def load(folder: Path = SITES) -> Catalog:
    """Reads world.json and every site it lists from `folder`; raises ValueError listing every problem."""
    catalog, found = read(folder)
    if found:
        raise ValueError('sites invalid:\n  ' + '\n  '.join(found))
    return catalog


def read(folder: Path = SITES) -> tuple[Catalog, list[str]]:
    """The catalog of every site file that parses, with every validation problem; tools that must still run on an invalid
    catalog (the report, the template build) print the problems instead of stopping."""
    world: dict = read_world(folder)
    problems: list[str] = []
    if world.get('format') != 1:
        problems.append(f'world.json: format {world.get("format")!r} is not 1')
    names: object = world.get('sites')
    if not isinstance(names, list) or not all(isinstance(name, str) for name in names):
        raise ValueError(f'{folder / "world.json"}: sites is not a list of ids')
    files: set[str] = {path.stem for path in folder.glob('*.json')} - {'world'}
    for stem in sorted(files - set(names)):
        problems.append(f'{stem}.json is not listed in world.json sites')
    sites: dict[str, Site] = {}
    for name in names:
        path: Path = folder / f'{name}.json'
        if not path.is_file():
            problems.append(f'{name}: listed in world.json but {path.name} is missing')
            continue
        raw: object = json.loads(path.read_text(encoding='utf-8'))
        if not isinstance(raw, dict):
            problems.append(f'{name}: file is not an object')
            continue
        site: Site | None = parse_site(raw, name, problems)
        if site is not None:
            if site.id in sites:
                problems.append(f'{site.id}: listed twice in world.json')
            sites[site.id] = site
    problems += validate(world, sites)
    return Catalog(folder, world, sites), problems


def sites_sha256(folder: Path = SITES) -> str:
    """world.json bytes, then for each id in `sites` order: `<id>\\n`, the file bytes and `\\n` (10.1)."""
    digest = hashlib.sha256((folder / 'world.json').read_bytes())
    for name in read_world(folder)['sites']:
        digest.update(f'{name}\n'.encode())
        digest.update((folder / f'{name}.json').read_bytes())
        digest.update(b'\n')
    return digest.hexdigest()


def skill_of(adaptation: str) -> str:
    from recorder import jobs
    return jobs.skill_of(adaptation)


def skill_for(population: str, key: str, stem: str) -> str:
    """The skill whose open-set mapping an entry uses: the file stem, the adaptation's skill for isolated, '' for ui."""
    if population in NAMED_POPULATIONS:
        return stem
    if population == 'isolated':
        return skill_of(key)
    if population == 'ui':
        return ''
    raise ValueError(f'Unknown population {population}')


def effective_world(entry: dict, sheet_world: str | None) -> str | None:
    world: object = entry.get('world', sheet_world)
    return world if isinstance(world, str) else None


def resolve(entry: dict, skill: str, catalog: Catalog, sheet_world: str | None = None) -> str:
    """The site an entry records on: explicit `site`, then the set's host, then the open-set mapping (10.5).
    The only population with skill '' is ui, so an empty skill takes rule 3 like the ui population does."""
    set_name: str = str(entry.get('set') or '')
    explicit: object = entry.get('site')
    if explicit is not None:
        if explicit not in catalog.sites:
            raise Unresolved(f'site {explicit!r} is not a site')
        if set_name not in catalog.sites[str(explicit)].sets and set_name not in catalog.open_sets:
            raise Unresolved(f'set {set_name or "(none)"} is not hosted by site {explicit}')
        return str(explicit)
    if not set_name:
        if skill == '':
            return catalog.default_site
        raise Unresolved('entry has no set')
    host: str | None = catalog.host_of(set_name)
    if host is not None:
        return host
    if set_name in catalog.open_sets or skill == '':
        if effective_world(entry, sheet_world) == NETHER:
            return catalog.nether_site
        return catalog.skill_site(skill) or catalog.default_site
    raise Unresolved(f'no site hosts set {set_name}')


def problems(entry: dict, skill: str, catalog: Catalog, sheet_world: str | None = None) -> tuple[str | None, list[str]]:
    """The resolved site (None when unresolved) and every L23 failure of the site fields, without the rule prefix."""
    found: list[str] = []
    world: str | None = effective_world(entry, sheet_world)
    if world == END:
        found.append(f'world {END} has no site')
    try:
        site_id: str | None = resolve(entry, skill, catalog, sheet_world)
    except Unresolved as failure:
        return None, [str(failure)] + found
    site: Site = catalog.sites[site_id]
    if world is not None and world != END and world != site.world:
        found.append(f'world {world} but set {entry.get("set") or "(none)"} resolves to {site_id} ({site.world})')
    view: object = entry.get('view')
    if isinstance(view, str):
        if view not in {viewpoint.id for viewpoint in site.viewpoints}:
            found.append(f'view {view} is not a viewpoint of site {site_id} ({", ".join(v.id for v in site.viewpoints)})')
        assigned: str | None = site.assign.get(str(entry.get('set') or ''))
        if assigned is not None and assigned != view:
            found.append(f'view {view} contradicts site {site_id}, which builds set {entry.get("set")} at {assigned}')
    weather: object = entry.get('weather', 'clear')
    if isinstance(weather, str) and weather not in site.weathers:
        found.append(f'weather {weather} but site {site_id} weathers are {", ".join(site.weathers)}')
    if entry.get('time') == 'night' and site.night is None:
        found.append(f'night but site {site_id} has no night')
    return site_id, found


@dataclass(frozen=True)
class CorpusEntry:
    population: str
    source: str
    key: str
    skill: str
    sheet_world: str | None
    recordable: bool
    body: dict

    @property
    def entry_key(self) -> str:
        """The scenario entry key the recorder passes to `demo set ... key=`: source path, '#', entry key (no spaces)."""
        return f'{self.source}#{self.key}'


def viewpoint_for(item: CorpusEntry, site: Site, catalog: Catalog) -> tuple[Viewpoint, str]:
    """The viewpoint an entry's set is built at on its resolved site."""
    set_name: str = str(item.body.get('set') or '')
    return site.assignment(set_name, item.entry_key, set_name in catalog.open_sets)


def viewpoints_needed(site_id: str, entries: int) -> int:
    return BUSY_VIEWPOINTS if site_id in BUSY_SITES or entries > BUSY_ENTRIES else QUIET_VIEWPOINTS


def corpus(demo: Path = DEMO) -> Iterator[CorpusEntry]:
    """Every entry of the recorder population (jobs.entries_of over every population folder)."""
    from recorder import jobs
    for population in jobs.POPULATIONS:
        folder: Path = demo / jobs.SOURCES[population]
        if not folder.is_dir():
            continue
        for file in sorted(folder.glob('*.json')):
            top: object = json.loads(file.read_text(encoding='utf-8'))
            sheet_world: str | None = top.get('world') if isinstance(top, dict) and isinstance(top.get('world'), str) \
                and population != 'ui' else None
            for key, body in jobs.entries_of(population, file):
                yield CorpusEntry(population, file.relative_to(demo).as_posix(), key, skill_for(population, key, file.stem),
                                  sheet_world, jobs.recordable(body), body)


def report(catalog: Catalog, entries: list[CorpusEntry], *, failures_only: bool = False, out=sys.stdout) -> int:
    """Prints one tab-separated row per entry (site, viewpoint, population, source, key, set, problems), then entries per
    site and per viewpoint. A site with fewer viewpoints than its traffic needs is listed as `SHORT`, a site whose night
    entries find no placed light as `DARK`. Returns the number of failing entries."""
    counts: Counter[str] = Counter()
    by_viewpoint: Counter[tuple[str, str]] = Counter()
    night_sites: set[str] = set()
    failing: int = 0
    print('site\tviewpoint\tpopulation\tsource\tkey\tset\tproblems', file=out)
    for item in entries:
        site_id, found = problems(item.body, item.skill, catalog, item.sheet_world)
        counts[site_id or '(unresolved)'] += 1
        failing += bool(found)
        viewpoint_id: str = '-'
        if site_id is not None:
            viewpoint_id = viewpoint_for(item, catalog.sites[site_id], catalog)[0].id
            by_viewpoint[(site_id, viewpoint_id)] += 1
            if item.body.get('time') == 'night':
                night_sites.add(site_id)
        if found or not failures_only:
            flag: str = '' if item.recordable else ' [not recordable]'
            print(f'{site_id or "-"}\t{viewpoint_id}\t{item.population}\t{item.source}\t{item.key}\t{item.body.get("set") or "-"}\t'
                  f'{"; ".join(found) or "ok"}{flag}', file=out)
    print(f'\n{len(entries)} entries, {failing} failing', file=out)
    for site_id, count in sorted(counts.items(), key=lambda pair: (-pair[1], pair[0])):
        split: str = ' '.join(f'{viewpoint}={n}' for (owner, viewpoint), n in sorted(by_viewpoint.items()) if owner == site_id)
        print(f'{site_id}\t{count}\t{split}', file=out)
    for site_id, site in catalog.sites.items():
        needed: int = viewpoints_needed(site_id, counts.get(site_id, 0))
        if len(site.viewpoints) < needed:
            print(f'SHORT {site_id} has {len(site.viewpoints)} viewpoints, needs {needed}', file=out)
        if site_id in night_sites and (site.night is None or not site.night.get('lights')):
            print(f'DARK {site_id} hosts night entries without night.lights', file=out)
    return failing


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser(prog='sites.py', description=__doc__)
    commands_parser = parser.add_subparsers(dest='command', required=True)
    report_parser = commands_parser.add_parser('report', help='how every corpus entry resolves and which fail')
    report_parser.add_argument('--sites-dir', type=Path, default=SITES, help=f'site files (default {SITES})')
    report_parser.add_argument('--failures', action='store_true', help='print only failing entries')
    report_parser.add_argument('--recordable', action='store_true', help='only entries the recorder would queue')
    commands_parser.add_parser('sha', help='sitesSha256 of the site files').add_argument('--sites-dir', type=Path, default=SITES)
    arguments: argparse.Namespace = parser.parse_args(argv)
    folder: Path = arguments.sites_dir.resolve()
    if arguments.command == 'sha':
        print(sites_sha256(folder))
        return 0
    catalog, invalid = read(folder)
    for text in invalid:
        print(f'INVALID {text}')
    entries: list[CorpusEntry] = [item for item in corpus() if item.recordable or not arguments.recordable]
    failing: int = report(catalog, entries, failures_only=arguments.failures)
    return 1 if failing or invalid else 0


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))
