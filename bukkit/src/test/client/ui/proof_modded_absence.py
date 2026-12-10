"""Absence ids of the modded lane (proof_modded_lane.py): content a Minecraft version leaves out on the Fabric server is
offered nowhere there. A row of ledger-absence-cases.json with lane "modded" names the gated subject, a control of the
same kind, the versions it is gated on and the reference version where it exists. The lane reads every surface once
on a reference server and once per gated version, and an id passes when the subject is offered on no surface of the
gated version while the control is offered on all of them there and the subject on all of them on the reference.

Surfaces: skillMenu (the skill page's adaptation tiles, scrolled to the end), masterworkMenu (every leaf of the
Masterwork page), guide (every leaf of the skill guide's index), learn (/adapt set adaptation: an unknown id is
refused as unknown), give (/adapt give), recipe (vanilla /recipe give, an unknown recipe is refused) and permissions
(/adapt debug adaptation-permissions in the server log)."""
from __future__ import annotations

import json
import re
import time
from dataclasses import dataclass, field
from pathlib import Path
from typing import Callable

ROOT: Path = Path(__file__).resolve().parents[5]
TABLE: Path = ROOT / 'bukkit/src/test/gameplay/ledger-absence-cases.json'
PREFIX: str = 'absent:'
LANE: str = 'modded'
SURFACES: dict[str, tuple[str, ...]] = {
    'skillMenu': ('adaptation',),
    'masterworkMenu': ('adaptation', 'mastery'),
    'guide': ('adaptation',),
    'learn': ('adaptation',),
    'give': ('adaptation',),
    'recipe': ('adaptation',),
    'permissions': ('adaptation',),
}
LISTED: dict[str, str] = {'give': 'give', 'recipe': 'recipes', 'guide': 'guide'}
UNKNOWN_ADAPTATION: re.Pattern[str] = re.compile(r'Unknown adaptation')
UNKNOWN_GIVE: re.Pattern[str] = re.compile(r'is not an Adapt item id or category')
GIVEN: re.Pattern[str] = re.compile(r'Gave \d+')
UNKNOWN_RECIPE: re.Pattern[str] = re.compile(r'Unknown recipe')
RECIPE_KNOWN: re.Pattern[str] = re.compile(r'Unlocked \d+ recipe|No new recipes|Could not unlock|unlocked', re.IGNORECASE)
MAX_LEAVES: int = 16


def table() -> dict[str, dict]:
    return json.loads(TABLE.read_text())


def is_absence(entry: dict) -> bool:
    return str(entry.get('id', '')).startswith(PREFIX)


def row_of(identifier: str, rows: dict[str, dict] | None = None) -> dict | None:
    row: dict | None = (rows if rows is not None else table()).get(identifier)
    return row if isinstance(row, dict) and row.get('lane') == LANE else None


def owned(entry: dict, rows: dict[str, dict] | None = None) -> bool:
    return is_absence(entry) and row_of(str(entry['id']), rows) is not None


def row_problems(row: dict | None) -> list[str]:
    """Why a modded row cannot run, empty when it can."""
    if not isinstance(row, dict):
        return ['no modded row']
    problems: list[str] = []
    if row.get('kind') not in ('adaptation', 'mastery'):
        problems.append(f'unknown kind {row.get("kind")}')
    for key in ('target', 'control', 'skill', 'reference'):
        if not isinstance(row.get(key), str) or not row.get(key):
            problems.append('no ' + key)
    if row.get('target') == row.get('control'):
        problems.append('control equals target')
    if not row.get('versions'):
        problems.append('no versions')
    if row.get('reference') in (row.get('versions') or []):
        problems.append('the reference version is a gated version')
    for surface in row.get('surfaces') or []:
        if surface not in SURFACES:
            problems.append('unknown surface ' + surface)
        elif row.get('kind') not in SURFACES[surface]:
            problems.append(f'surface {surface} does not read a {row.get("kind")}')
        elif surface in LISTED:
            listed: object = row.get(LISTED[surface])
            if not (isinstance(listed, dict) and listed.get('target') and listed.get('control')):
                problems.append(f'surface {surface} needs {LISTED[surface]}.target and {LISTED[surface]}.control')
    if not row.get('surfaces'):
        problems.append('no surfaces')
    return problems


def versions_of(row: dict) -> list[str]:
    return [str(version) for version in row.get('versions') or []]


def bare(identifier: str) -> str:
    return identifier.split(':', 1)[1] if ':' in identifier else identifier


def permission_node(identifier: str) -> str:
    namespace, rest = identifier.split(':', 1) if ':' in identifier else ('adapt', identifier)
    return 'adapt.use.' + namespace + '.' + rest.replace('/', '.')


def printed_nodes(text: str) -> set[str] | None:
    at: int = text.rfind('Permissions:')
    if at < 0:
        return None
    return set(re.findall(r'adapt\.use\.[A-Za-z0-9_.\-]+', text[at:]))


def card_ids(surface: str, kind: str, identifier: str) -> tuple[str, ...]:
    """The UiProbe widget ids a native page lists a subject under."""
    if surface == 'skillMenu':
        return ('adaptation:' + identifier,)
    if surface == 'masterworkMenu':
        return ('masterwork:mastery:mastery:' + identifier,) if kind == 'mastery' else \
            ('masterwork:mastery:' + identifier, 'masterwork:when_learned:' + identifier)
    return ()


def offered(surface: str, row: dict, side: str, seen: set[str]) -> bool:
    """Whether a page read (the set of widget ids) lists the row's subject on that side."""
    if surface == 'guide':
        return any('guide:page:' + page in seen for page in row['guide'][side])
    return any(name in seen for name in card_ids(surface, row['kind'], row[side]))


def evaluate(row: dict, snapshots: dict[str, dict]) -> dict:
    """{target: {surface: bool}, control: {surface: bool}, incomplete: [surface]} from one server's snapshots."""
    target: dict[str, bool] = {}
    control: dict[str, bool] = {}
    incomplete: list[str] = []
    for surface in row['surfaces']:
        snapshot: dict | None = snapshots.get(surface)
        if not (isinstance(snapshot, dict) and snapshot.get('complete') is True):
            incomplete.append(surface)
            continue
        target[surface] = bool(snapshot.get('target'))
        control[surface] = bool(snapshot.get('control'))
    return {'target': target, 'control': control, 'incomplete': incomplete}


def verdict(row: dict, version: str, gated: dict, reference: dict | None) -> dict:
    """The outcome of one gated version: pass when the target is offered on no surface there, the control on every one
    there, and the target on every one on the reference server. The control pairs the reference target with the gated
    target, so a probe that never sees the subject cannot stand in for absence."""
    surfaces: list[str] = list(row['surfaces'])
    evidence: dict = {'version': version, 'reference': row['reference'], 'gate': row['gate'], 'surfaces': surfaces,
                      'gated': gated, 'referenceRead': reference}
    setup_problems: list[str] = []
    if reference is None:
        setup_problems.append('no reference read on ' + row['reference'])
    else:
        if reference['incomplete']:
            setup_problems.append('reference read incomplete: ' + ', '.join(reference['incomplete']))
        missing_reference: list[str] = [surface for surface in surfaces if reference['target'].get(surface) is not True]
        if missing_reference and not reference['incomplete']:
            setup_problems.append(f'{row["target"]} not offered on {", ".join(missing_reference)} on {row["reference"]}: the probe cannot see it')
    if gated['incomplete']:
        setup_problems.append('surface read incomplete on ' + version + ': ' + ', '.join(gated['incomplete']))
    missing_control: list[str] = [surface for surface in surfaces if gated['control'].get(surface) is not True]
    if missing_control and not gated['incomplete']:
        setup_problems.append(f'control {row["control"]} not offered on {", ".join(missing_control)} on {version}')
    setup_ok: bool = not setup_problems
    positive: dict | None = None if reference is None else {'target on ' + row['reference']: reference['target'], 'control on ' + version: gated['control']}
    negative: dict = {'target on ' + version: gated['target'], 'control on ' + version: gated['control']}
    evidence['control'] = {'ran': True, 'setupOk': setup_ok, 'measure': 'offered on ' + '+'.join(surfaces),
                           'positive': positive, 'negative': negative,
                           'differs': setup_ok and positive is not None and json.dumps(positive, sort_keys=True) != json.dumps(negative, sort_keys=True),
                           'positivePath': f'{row["target"]} on Minecraft {row["reference"]} (exists) and {row["control"]} on {version}',
                           'negativePath': f'{row["target"]} on Minecraft {version} (gated: {row["gate"]})'}
    if setup_problems:
        return {'status': 'fail', 'evidence': {**evidence, 'reason': '; '.join(setup_problems)}}
    shown: list[str] = [surface for surface in surfaces if gated['target'].get(surface) is not False]
    if shown:
        return {'status': 'fail', 'evidence': {**evidence, 'reason': f'{row["target"]} is offered on {", ".join(shown)} on Minecraft {version} although {row["gate"]}'}}
    return {'status': 'pass', 'evidence': evidence}


# Live reads ----------------------------------------------------------------------------------------------------------

@dataclass
class Reader:
    """One server's surface reads through RCON, the server log and the hidden client's UiProbe tree."""
    session: object
    actor: str
    server: Path
    history: list[dict] = field(default_factory=list)
    cache: dict[str, object] = field(default_factory=dict)

    def rcon(self, command: str) -> str:
        reply: str = self.session.rcon(command)
        self.history.append({'command': command, 'reply': reply.strip()[:300]})
        return reply

    def tree(self) -> dict:
        found: object = self.session.state().get('uiTree')
        return found if isinstance(found, dict) else {}

    def wait_tree(self, predicate: Callable[[dict], bool], timeout: float = 10.0) -> dict | None:
        deadline: float = time.monotonic() + timeout
        while time.monotonic() < deadline:
            tree: dict = self.tree()
            if tree and predicate(tree):
                return tree
            time.sleep(0.25)
        return None

    def press(self, widget: dict) -> None:
        self.session.op('click', x=float(widget['x']) + float(widget['w']) / 2, y=float(widget['y']) + float(widget['h']) / 2,
                        button='left', mods=[], count=1)
        time.sleep(0.8)

    def close(self) -> None:
        for _ in range(4):
            if self.session.state().get('screen') is None:
                return
            self.session.op('key', name='escape', mods=[], action='tap')
            time.sleep(0.5)

    def open_skill(self, skill: str) -> dict | None:
        self.close()
        self.rcon(f'adapt gui target={skill} player={self.actor} force=true')
        return self.wait_tree(lambda tree: tree.get('screen') == 'adapt-skill' and find(tree, 'guide:open') is not None)

    def leaves(self, tree: dict) -> tuple[set[str], int, bool]:
        """Widget ids of every leaf from the shown one on: (ids, leaves read, complete)."""
        seen: set[str] = set(ids(tree))
        read: int = 1
        for _ in range(MAX_LEAVES):
            button: dict | None = find(tree, 'leaf:next')
            if button is None or not button.get('enabled', True):
                return seen, read, True
            leaf: str = str(tree.get('state', {}).get('leaf', ''))
            self.press(button)
            moved: dict | None = self.wait_tree(lambda found, was=leaf: str(found.get('state', {}).get('leaf', '')) != was, 5.0)
            if moved is None:
                return seen, read, False
            tree = moved
            seen |= set(ids(tree))
            read += 1
        return seen, read, False

    def skill_tiles(self, skill: str) -> dict:
        tree: dict | None = self.open_skill(skill)
        if tree is None:
            return {'complete': False, 'reason': 'the skill page did not open'}
        seen: set[str] = set(ids(tree))
        scroll: dict | None = find(tree, 'adaptations.scroll')
        for _ in range(12):
            if scroll is None:
                break
            self.session.op('scroll', x=float(scroll['x']) + float(scroll['w']) / 2, y=float(scroll['y']) + float(scroll['h']) / 2, dx=0.0, dy=-5.0)
            time.sleep(0.6)
            now: dict = self.tree()
            scroll = find(now, 'adaptations.scroll')
            fresh: set[str] = set(ids(now)) - seen
            seen |= fresh
            state: dict = (scroll or {}).get('state') or {}
            if not fresh and str(state.get('scroll')) == str(state.get('maxScroll')):
                return {'complete': True, 'ids': seen}
        state = (scroll or {}).get('state') or {}
        done: bool = scroll is None or str(state.get('scroll')) == str(state.get('maxScroll'))
        return {'complete': done, 'ids': seen, **({} if done else {'reason': 'the adaptation list did not reach its end'})}

    def guide_pages(self, skill: str) -> dict:
        tree: dict | None = self.open_skill(skill)
        button: dict | None = None if tree is None else find(tree, 'guide:open')
        if button is None:
            return {'complete': False, 'reason': 'no guide button on the skill page'}
        self.press(button)
        guide: dict | None = self.wait_tree(lambda found: found.get('screen') == 'adapt-guide')
        if guide is None:
            return {'complete': False, 'reason': 'the guide did not open'}
        seen, read, complete = self.leaves(guide)
        return {'complete': complete, 'ids': seen, 'leaves': read}

    def masterwork_cards(self, skill: str) -> dict:
        tree: dict | None = self.open_skill(skill)
        if tree is None:
            return {'complete': False, 'reason': 'the skill page did not open'}
        button: dict | None = find(tree, 'action:masterwork')
        if button is None:
            return {'complete': False, 'reason': 'no Masterwork button on the skill page'}
        self.press(button)
        page: dict | None = self.wait_tree(lambda found: found.get('screen') == 'adapt-masterwork' and find(found, 'masterwork:foot') is not None)
        if page is None:
            return {'complete': False, 'reason': 'the Masterwork page did not open'}
        seen, read, complete = self.leaves(page)
        return {'complete': complete, 'ids': seen, 'leaves': read, 'state': page.get('state', {}).get('state')}

    def learnable(self, identifier: str) -> dict:
        reply: str = self.rcon(f'adapt set adaptation {bare(identifier)} 1 force=true player={self.actor}')
        self.rcon(f'adapt set adaptation {bare(identifier)} 0 force=true player={self.actor}')
        if not reply.strip():
            return {'observed': False, 'reply': reply}
        return {'observed': True, 'registered': not UNKNOWN_ADAPTATION.search(reply), 'reply': reply.strip()[:200]}

    def givable(self, give: str) -> dict:
        reply: str = self.rcon(f'adapt give {give} amount=1 player={self.actor}')
        if UNKNOWN_GIVE.search(reply):
            return {'observed': True, 'givable': False, 'reply': reply.strip()[:200]}
        if GIVEN.search(reply):
            return {'observed': True, 'givable': True, 'reply': reply.strip()[:200]}
        return {'observed': False, 'reply': reply.strip()[:200]}

    def recipe_known(self, recipe: str) -> dict:
        reply: str = self.rcon(f'recipe give {self.actor} {recipe}')
        if UNKNOWN_RECIPE.search(reply):
            return {'observed': True, 'known': False, 'reply': reply.strip()[:200]}
        if RECIPE_KNOWN.search(reply):
            return {'observed': True, 'known': True, 'reply': reply.strip()[:200]}
        return {'observed': False, 'reply': reply.strip()[:200]}

    def permissions(self) -> dict:
        if 'permissions' in self.cache:
            return self.cache['permissions']  # type: ignore[return-value]
        log: Path = self.server / 'logs' / 'latest.log'
        try:
            offset: int = log.stat().st_size
        except OSError as failure:
            return {'complete': False, 'reason': 'no server log: ' + str(failure)}
        self.rcon('adapt debug adaptation-permissions')
        nodes: set[str] | None = None
        deadline: float = time.monotonic() + 8.0
        while time.monotonic() < deadline:
            time.sleep(0.4)
            with log.open('rb') as handle:
                handle.seek(offset)
                nodes = printed_nodes(handle.read().decode('utf-8', 'replace'))
            if nodes:
                break
        result: dict = {'complete': bool(nodes), 'nodes': nodes or set()} if nodes else {'complete': False, 'reason': 'no permission list in the server log'}
        self.cache['permissions'] = result
        return result

    def prepare(self, skill: str) -> list[str]:
        """Golemancy at level 100 with knowledge, masterworked, so every page and card of the skill can show."""
        return [self.rcon(command).strip()[:200] for command in (
            f'adapt set skill {skill} 100 player={self.actor}', f'adapt add knowledge {skill} 400 player={self.actor}',
            f'adapt masterwork skill={skill} player={self.actor}')]

    def read(self, row: dict) -> dict[str, dict]:
        """Every surface of the row, both subjects, on this server."""
        snapshots: dict[str, dict] = {}
        key: str = row['skill']
        for surface in row['surfaces']:
            if surface in ('skillMenu', 'masterworkMenu', 'guide'):
                cache_key: str = surface + ':' + key
                if cache_key not in self.cache:
                    self.cache[cache_key] = {'skillMenu': self.skill_tiles, 'masterworkMenu': self.masterwork_cards, 'guide': self.guide_pages}[surface](key)
                page: dict = self.cache[cache_key]  # type: ignore[assignment]
                seen: set[str] = page.get('ids') or set()
                snapshots[surface] = {'complete': page.get('complete') is True, 'target': offered(surface, row, 'target', seen),
                                      'control': offered(surface, row, 'control', seen), 'seen': len(seen),
                                      **({'reason': page['reason']} if page.get('reason') else {})}
            elif surface == 'learn':
                target, control = self.learnable(row['target']), self.learnable(row['control'])
                snapshots[surface] = {'complete': target['observed'] and control['observed'], 'target': target.get('registered'),
                                      'control': control.get('registered'), 'detail': {'target': target, 'control': control}}
            elif surface == 'give':
                reads: dict[str, list[dict]] = {side: [self.givable(give) for give in row['give'][side]] for side in ('target', 'control')}
                self.rcon(f'clear {self.actor}')
                snapshots[surface] = {'complete': all(read['observed'] for side in reads.values() for read in side),
                                      'target': any(read.get('givable') for read in reads['target']),
                                      'control': all(read.get('givable') for read in reads['control']), 'detail': reads}
            elif surface == 'recipe':
                reads = {side: [self.recipe_known(recipe) for recipe in row['recipes'][side]] for side in ('target', 'control')}
                snapshots[surface] = {'complete': all(read['observed'] for side in reads.values() for read in side),
                                      'target': any(read.get('known') for read in reads['target']),
                                      'control': all(read.get('known') for read in reads['control']), 'detail': reads}
            elif surface == 'permissions':
                printed: dict = self.permissions()
                nodes: set[str] = printed.get('nodes') or set()
                snapshots[surface] = {'complete': printed.get('complete') is True, 'target': permission_node(row['target']) in nodes,
                                      'control': permission_node(row['control']) in nodes, 'count': len(nodes),
                                      **({'reason': printed['reason']} if printed.get('reason') else {})}
        self.close()
        return snapshots


def ids(tree: dict) -> list[str]:
    return [str(widget.get('id')) for widget in tree.get('widgets', []) if isinstance(widget, dict)]


def find(tree: dict, identifier: str) -> dict | None:
    return next((widget for widget in tree.get('widgets', []) if isinstance(widget, dict) and widget.get('id') == identifier), None)


def read_all(reader: Reader, rows: dict[str, dict]) -> dict[str, dict]:
    """Every row's evaluation on this server, keyed by id; a read that raised is recorded as an incomplete read."""
    prepared: set[str] = set()
    out: dict[str, dict] = {}
    for identifier, row in rows.items():
        if row['skill'] not in prepared:
            reader.prepare(row['skill'])
            prepared.add(row['skill'])
        try:
            snapshots: dict[str, dict] = reader.read(row)
        except (AssertionError, RuntimeError, TimeoutError, OSError, KeyError, ValueError) as failure:
            snapshots = {surface: {'complete': False, 'reason': f'{type(failure).__name__}: {failure}'[:300]} for surface in row['surfaces']}
        out[identifier] = {**evaluate(row, snapshots), 'snapshots': {surface: {key: value for key, value in snapshot.items() if key != 'detail'}
                                                                    for surface, snapshot in snapshots.items()},
                           'details': {surface: snapshot.get('detail') for surface, snapshot in snapshots.items() if snapshot.get('detail')}}
    return out
