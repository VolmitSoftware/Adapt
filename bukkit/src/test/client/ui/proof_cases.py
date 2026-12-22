"""Proof cases of the real-client lane: what each ledger id drives on the hidden client and what it asserts.

Every case returns {'status': 'pass'|'fail'|'blocked', 'evidence': {...}}. pass needs an observed assertion; blocked
carries evidence['reason'] and is only used when this lane cannot execute the case (a bridge operation the hidden
client lacks, a choreography nobody has written, content absent on this build). Harness faults raise.
"""
from __future__ import annotations

import dataclasses
import json
import re
import time
import traceback
from dataclasses import dataclass, field
from pathlib import Path
from typing import Callable

import proof_bridge as pb
from proof_bridge import DemoAdapter, Stage, StudioRcon, Unsupported

HERE: Path = Path(__file__).resolve().parent
DEMO: Path = HERE.parents[1] / 'demo'
SCENARIOS: Path = DEMO / 'scenarios'
OPPONENT: str = 'AQAOpponent'
MASTERWORK_SKILL: str = 'swords'
MASTERWORK_IDS: frozenset[str] = frozenset({'ui:masterwork-offer', 'ui:masterwork-bonuses-page',
                                            'ui:mastery-card-buy', 'ui:capstone-buy', 'ui:unmasterwork'})
PACK_IDS: frozenset[str] = frozenset({'ui:server-pack-menus'})
CHECK: str = 'ui:check:'
MODDED_IDS: frozenset[str] = frozenset({'adapt:architect/gravity_shift', 'adapt:architect/gravity_shift/masterwork', 'architect.high-steel#gravity-shift-member',
                                        'adapt:backpack#slots#bp_worn_layer', 'adapt:backpack#bundle#bp_worn_layer',
                                        'adapt:brewing/tool/bandolier#band_cycle_keybind'})
PAIRED_SCENARIOS: dict[str, str] = {'adapt:bound_ender_pearl#portkey_pairs': 'demo:abilities/rift#seaborne-2'}
# Upgrade scenarios whose beats drive native screens (waitUi, point, mouse, screenKey, ui probes): the bot lane blocks them.
NATIVE_UPGRADES: frozenset[str] = frozenset({'adapt:crafting/upgrade/field_workshop', 'adapt:discovery/upgrade/omniscience'})
# Upgrade scenarios run twice: once with the id's learn grant dropped (the control), once as written; a pass needs the
# written take to pass and the control take to fail an effect assertion.
CONTROLLED_SCENARIOS: frozenset[str] = NATIVE_UPGRADES | {'adapt:golemancy/upgrade/runeforged'}
# Golem window sockets, driven on the chest surface (proof_golem_window.py).
GOLEM_WINDOW: frozenset[str] = frozenset({'golemancy:rune/<swiftness|might|ember|tide|order|entropy|bulwark>/<1-3>#rune_slot',
                                          'golemancy:masterwork_heart#mh_slot', 'golemancy:crook#crook_block'})
PACK_SCENARIOS: tuple[str, ...] = ('server-health', 'join-accepted', 'pack-viewer-mode', 'skills', 'skill-pages', 'page-turn',
                                   'learn-unlearn', 'mutate', 'mutated-page')
GIVE_HINT: re.Pattern[str] = re.compile(r'/adapt give ([A-Za-z0-9_/<>\-]+)')
BUY: str = r'masterwork:mastery:mastery:.+:action'
ACTION: str = ':action'
CAPSTONE: str = r'masterwork:capstone:capstone'
WIDGET_FIELDS: tuple[str, ...] = ('id', 'kind', 'label', 'enabled', 'state')
STUDIO_GUI: tuple[int, int] = (640, 360)
WINDOW_FIELDS: tuple[str, ...] = ('width', 'height', 'guiScale', 'guiScaleOption', 'scaledWidth', 'scaledHeight')
IRIS_WIDGETS: dict[str, str] = {'kept:adapt:axe/iris_feller': 'kept:adapt:axe/drop_to_inventory'}


@dataclass
class CaseContext:
    session: object
    adapter: DemoAdapter
    rcon: StudioRcon
    stage: Stage
    actor: str
    report_dir: Path
    items: list[dict]
    log: Callable[[str], None]
    notes: list[str] = field(default_factory=list)


def outcome(status: str, /, **evidence: object) -> dict:
    return {'status': status, 'evidence': evidence}


def control(without: str, positive: object, negative: object, measure: str = '', setup_ok: bool = True) -> dict:
    """evidence.control in the recorder's shape (proof_lane.control_problem): the same measure taken in the same session
    with the feature away (`without` says what was taken away) and with it; differs is computed from the two observed
    values, never asserted. measure names what was compared (default: the fields of a dict value); setup_ok is False
    when the step that removed the feature did not complete."""
    shown_positive: object = plain(positive)
    shown_negative: object = plain(negative)
    if not measure:
        fields: object = shown_positive if isinstance(shown_positive, dict) else shown_negative
        measure = ', '.join(sorted(map(str, fields))) if isinstance(fields, dict) and fields else 'observed value'
    return {'ran': True, 'setupOk': setup_ok is True, 'measure': measure, 'without': without, 'positive': shown_positive,
            'negative': shown_negative,
            'differs': json.dumps(shown_positive, sort_keys=True, default=str) != json.dumps(shown_negative, sort_keys=True, default=str)}


def blocked(reason: str, **evidence: object) -> dict:
    return outcome('blocked', reason=reason, **evidence)


def surface(entry: dict) -> str:
    """Which client a case needs: 'pack' (client without the Adapt mod, server pack accepted), 'native' (modded
    client on Paper), 'modded' (modded client on a Fabric server: engine features Paper leaves out), or 'none' when the
    lane reports it blocked without a client. A ui:check id names its surface: chest is a client without the Adapt mod
    that declines the server pack."""
    if entry['id'].startswith(CHECK):
        return str(entry.get('surface') or 'native')
    if entry['id'] in PACK_IDS:
        return 'pack'
    if entry['id'] in GOLEM_WINDOW:
        return 'chest'
    if entry['id'] in MODDED_IDS:
        return 'modded'
    return 'none' if blocked_reason(entry) else 'native'


def blocked_reason(entry: dict) -> str:
    """Why this lane cannot run the entry at all, or an empty string."""
    scenario: str = entry.get('existing_scenario') or ''
    if entry['id'].startswith(CHECK):
        return ''
    if scenario.startswith(('demo:ui/', 'demo:abilities/')) or entry['id'] in MASTERWORK_IDS or entry['id'] in PACK_IDS \
            or (entry['id'] in (NATIVE_UPGRADES | CONTROLLED_SCENARIOS) and scenario.startswith('demo:upgrades/')):
        return ''
    if entry['kind'] == 'item-interaction':
        import proof_items
        if entry['id'].endswith(('#guard_click_into_furnace', '#guard_item_frame_armor_stand_allay')) or entry['id'] in proof_items.CASES \
                or entry['id'] in PAIRED_SCENARIOS or entry['id'] in MODDED_IDS or entry['id'] in GOLEM_WINDOW:
            return ''
        return 'no client choreography for ' + entry['id'].split('#', 1)[-1] + ' yet; it needs a bespoke beat sequence'
    if entry['id'] in MODDED_IDS:
        return ''
    if entry['kind'] == 'adaptation':
        return 'no client choreography for ' + entry['id'] + ' (arrow-key gravity turn) yet'
    return 'no client scenario for ' + entry['id']


def run_case(ctx: CaseContext, entry: dict) -> dict:
    reason: str = blocked_reason(entry)
    if reason:
        return blocked(reason)
    scenario: str = entry.get('existing_scenario') or ''
    try:
        if entry['id'].startswith(CHECK):
            import proof_ui_checks
            return proof_ui_checks.run(ctx, entry)
        import proof_mutation_inputs
        if entry['id'] in proof_mutation_inputs.CASES:
            return proof_mutation_inputs.run(ctx, entry)
        if entry['id'] in CONTROLLED_SCENARIOS:
            return controlled_scenario(ctx, entry, scenario)
        if entry['id'] in GOLEM_WINDOW:
            import proof_golem_window
            return proof_golem_window.CASES[entry['id']](ctx, entry)
        if scenario.startswith(('demo:ui/', 'demo:abilities/')) or entry['id'] in NATIVE_UPGRADES:
            return demo_scenario(ctx, entry, scenario)
        if entry['id'] in MASTERWORK_IDS:
            return masterwork(ctx, entry)
        if entry['id'].endswith('#guard_click_into_furnace'):
            return furnace_guard(ctx, entry)
        if entry['id'].endswith('#guard_item_frame_armor_stand_allay'):
            return entity_guard(ctx, entry)
        if entry['id'] in PAIRED_SCENARIOS:
            return demo_scenario(ctx, entry, PAIRED_SCENARIOS[entry['id']])
        import proof_items
        if entry['id'] in proof_items.CASES:
            result: dict = proof_items.CASES[entry['id']](ctx, entry)
            result['evidence'].setdefault('commands', ctx.rcon.history[-40:])
            result['evidence'].setdefault('ops', ctx.adapter.log[-40:])
            result['evidence'].setdefault('events', ctx.session.state().get('events', {}))
            return result
    except Unsupported as missing:
        return blocked(str(missing), commands=ctx.rcon.history[-30:], ops=ctx.adapter.log[-40:])
    except (AssertionError, RuntimeError, TimeoutError) as failure:
        return outcome('fail', error=f'{type(failure).__name__}: {failure}'[:2000], ui=tree_summary(safe_tree(ctx)),
                       commands=ctx.rcon.history[-30:], ops=ctx.adapter.log[-40:])
    except Exception as fault:  # noqa: BLE001 - a lane bug fails this id with its stack and the session goes on
        return outcome('fail', error='lane fault: ' + ''.join(traceback.format_exception(fault))[-3000:], commands=ctx.rcon.history[-30:])
    finally:
        reset_client(ctx)
    return blocked('no case for ' + entry['id'])


def client_screen(ctx: CaseContext) -> dict | None:
    """The client's own open screen (class, title, slot count, the named menu slots), which the UI tree leaves out for
    vanilla screens."""
    try:
        shown: dict | None = ctx.session.state().get('screen')
    except RuntimeError as failure:
        return {'error': str(failure)}
    if not shown:
        return None
    slots: list[dict] = shown.get('slots') or []
    menu: int = max(0, len(slots) - 36)
    named: list[list[object]] = [[entry.get('index'), entry.get('item'), re.sub(r'§.', '', str(entry.get('name') or ''))[:40]]
                                 for entry in slots if entry.get('item') and int(entry.get('index', -1)) < menu]
    return {'class': shown.get('class'), 'title': plain(shown.get('title')), 'slots': len(slots), 'named': named[:60]}


def server_errors(ctx: CaseContext, limit: int = 20) -> list[str]:
    """The last WARN/ERROR lines and exception heads of the session's server log."""
    log: Path | None = getattr(ctx.rcon, 'server_log', None)
    if log is None or not log.is_file():
        return []
    lines: list[str] = log.read_text(errors='replace').splitlines()[-4000:]
    return [line[-300:] for line in lines if re.search(r'WARN\]|ERROR\]|Exception|Caused by', line)][-limit:]


def reset_client(ctx: CaseContext) -> None:
    for _ in range(3):
        try:
            ctx.adapter.command('release')
            if ctx.session.state().get('screen') is None:
                return
            ctx.session.op('key', name='escape', mods=[], action='tap')
            time.sleep(0.4)
        except (RuntimeError, OSError):
            return
    try:
        ctx.session.op('close-screen')
    except (RuntimeError, OSError):
        pass


def safe_tree(ctx: CaseContext) -> dict:
    try:
        return pb.ui_tree(ctx.adapter)
    except (RuntimeError, OSError):
        return {}


def tree_summary(tree: dict, limit: int = 160) -> dict:
    return {'screen': tree.get('screen'), 'title': tree.get('title'), 'state': tree.get('state'), 'hovered': tree.get('hovered'),
            'widgets': [{key: widget.get(key) for key in WIDGET_FIELDS if key in widget} for widget in pb.widgets(tree)[:limit]]}


def plain(value: object) -> object:
    """A JSON-safe copy of an assertion value (the demo module's missing marker becomes the string 'MISSING')."""
    try:
        json.dumps(value)
        return value
    except TypeError:
        return 'MISSING'


# Demo scenarios ------------------------------------------------------------------------------------------------------

def scenario_body(spec: str) -> tuple[str, dict | None]:
    """The demo scenario a ledger entry names: demo:ui/<name>, demo:upgrades/<skill>#<upgrade id> or
    demo:abilities/<lead>#<partner>-<slot>."""
    if spec.startswith('demo:ui/'):
        name: str = spec.split('/', 1)[1]
        path: Path = SCENARIOS / 'ui' / (name + '.json')
        return 'ui-' + name, json.loads(path.read_text()) if path.is_file() else None
    if spec.startswith('demo:upgrades/'):
        skill, upgrade = spec.split('/', 1)[1].split('#', 1)
        path = SCENARIOS / 'upgrades' / (skill + '.json')
        written: object = json.loads(path.read_text()).get(upgrade) if path.is_file() else None
        return upgrade, written if isinstance(written, dict) else None
    lead, key = spec.split('/', 1)[1].split('#', 1)
    path = SCENARIOS / 'abilities' / (lead + '.json')
    body: object = json.loads(path.read_text()).get(key) if path.is_file() else None
    return lead + '#' + key, body if isinstance(body, dict) else None


def without_iris(body: dict) -> dict:
    """The scenario with beats aimed at Iris-only widgets moved to a stand-in: the demo studio runs Iris, the lane server
    does not, so SkillAxes never registers Iris Feller there."""
    def swap(beat: object) -> object:
        if isinstance(beat, dict) and beat.get('widget') in IRIS_WIDGETS:
            return dict(beat, widget=IRIS_WIDGETS[beat['widget']])
        return beat
    return dict(body, beats=[swap(beat) for beat in body.get('beats', [])])


class TakeStudio:
    """The parts of a take record_phase.prepare_take reads: the lane builds every set on the reserved flat site."""

    def __init__(self, ctx: CaseContext) -> None:
        self.rcon: StudioRcon = ctx.rcon
        self.actor: str = ctx.actor
        self.opponent: str = OPPONENT
        self.opponent_bridge: object = None
        self.site: str = pb.FLAT_SITE
        self.key: str | None = None
        self.night_time: int | None = None
        self.origin: tuple[float, float, float] | None = None
        self.world: str | None = None


def scenario_entry(identifier: str, body: dict) -> object:
    """The entry as the recorder builds it, with the client capture on."""
    import choreography
    built: choreography.Entry = choreography.build_entry(identifier, body, lambda: choreography.adaptation_skills(DEMO.parents[3]))
    return dataclasses.replace(built, pov_capture=True)


def prepare(ctx: CaseContext, built: object) -> None:
    """record_phase.prepare_take on the flat site; the set's origin becomes the stage origin the beats resolve against."""
    import record_phase
    studio: TakeStudio = TakeStudio(ctx)
    record_phase.prepare_take(studio, built, '')
    assert studio.origin is not None
    ctx.stage.origin = studio.origin


def drop_learn(target: str) -> Callable[[dict], dict]:
    def strip(body: dict) -> dict:
        return dict(body, grants=[grant for grant in body.get('grants', [])
                                  if not (' learn ' in f' {grant} ' and target in grant.split())])
    return strip


def controlled_scenario(ctx: CaseContext, entry: dict, spec: str) -> dict:
    """The scenario with the id's learn grant dropped, then as written. Pass: the written take passes, the control take fails
    an effect assertion (any probe but the cooldown stamp), and the probes read after the beats differ between the takes.
    A beat the control take cannot finish (the upgrade's screen never opens) still reads its probes (beatError)."""
    target: str = entry['id']
    _, body = scenario_body(spec)
    grants: list[str] = list((body or {}).get('grants', []))
    dropped: list[str] = [grant for grant in grants if grant not in drop_learn(target)({'grants': grants})['grants']]
    without: dict = demo_scenario(ctx, entry, spec, drop_learn(target), control_take=True)
    reset_client(ctx)
    written: dict = demo_scenario(ctx, entry, spec)
    if without['status'] == 'blocked' or written['status'] == 'blocked':
        return written if written['status'] == 'blocked' else without
    control_checks: list[dict] = without['evidence'].get('checks') or []
    written_checks: list[dict] = written['evidence'].get('checks') or []
    effect_failed: list[str] = [str(item['verdict']) for item in control_checks if item.get('probe') != 'fired' and str(item.get('verdict', '')).startswith('FAIL')]
    measured: dict = control(target + ' not learned (its learn grant dropped from the same scenario)',
                             [item.get('after') for item in written_checks], [item.get('after') for item in control_checks],
                             'the scenario probes read after the beats', setup_ok=len(dropped) == 1)
    evidence: dict = {'control': measured, 'dropped': dropped, 'written': written['evidence'], 'withoutTake': without['evidence'],
                      'controlEffectFailures': effect_failed}
    problems: list[str] = []
    if len(dropped) != 1:
        problems.append(f'expected one learn grant for {target}, dropped {dropped}')
    if written['status'] != 'pass':
        problems.append('the written take failed: ' + '; '.join(str(item.get('verdict')) for item in written_checks if str(item.get('verdict', '')).startswith('FAIL'))[:900]
                        + str(written['evidence'].get('error', ''))[:400])
    if not control_checks:
        problems.append('the control take without ' + target + ' read no probes: ' + str(without['evidence'].get('error', ''))[:400])
    elif not effect_failed:
        problems.append('the control take without ' + target + ' still passed every effect assertion, so the effect is not shown to come from it')
    if problems:
        return outcome('fail', error='; '.join(problems), **{key: value for key, value in evidence.items()})
    return outcome('pass', **evidence)


def demo_scenario(ctx: CaseContext, entry: dict, spec: str, edit: Callable[[dict], dict] | None = None, control_take: bool = False) -> dict:
    import choreography
    identifier, body = scenario_body(spec)
    if body is None:
        return blocked('scenario ' + spec + ' does not exist')
    if edit is not None:
        body = edit(body)
    if body.get('draft'):
        return blocked('scenario ' + spec + ' is a draft')
    adaptation: str = entry['id'] if entry['kind'] == 'mutation' else identifier
    built = scenario_entry(adaptation, dict(without_iris(body), claim=False))
    if built.opponent:
        return blocked('scenario ' + spec + ' needs the opponent client; this lane runs one client at a time')
    world: str = str(body.get('world', choreography.OVERWORLD))
    if 'nether' in world or 'end' in world.split(':')[-1]:
        return blocked('scenario ' + spec + ' needs the ' + world + ' world; the lane stage is the flat overworld site')
    prepare(ctx, built)
    restore: int = studio_gui(ctx)
    try:
        return scenario_take(ctx, spec, built, control_take)
    finally:
        ctx.session.op('gui-scale', scale=restore)


def studio_gui(ctx: CaseContext) -> int:
    """Scales the GUI to the studio's 640x360 GUI units, where the scenarios' fixed x/y points were placed (a Retina
    framebuffer at the lane's GUI scale 2 is 1280x720). Returns the GUI scale option to restore."""
    window: dict = ctx.adapter.raw().get('window') or {}
    previous: int = int(window.get('guiScaleOption') or 0)
    scale: int = max(1, round(int(window.get('width') or STUDIO_GUI[0]) / STUDIO_GUI[0]))
    ctx.session.op('gui-scale', scale=scale)
    ctx.session.wait(lambda state: (int(state['window'].get('scaledWidth', 0)), int(state['window'].get('scaledHeight', 0))) == STUDIO_GUI,
                     'the studio GUI size ' + str(STUDIO_GUI), 10)
    return previous


def scenario_take(ctx: CaseContext, spec: str, built: object, control_take: bool = False) -> dict:
    import assertions
    import beats
    import record_phase
    wait: Callable[[int], None] = pb.wait_ticks_factory(ctx.adapter)
    context = beats.BeatContext(bridge=ctx.adapter, rcon=ctx.rcon, actor=ctx.actor, origin=ctx.stage.origin, wait_ticks=wait,
                                events_since=lambda tick: [], opponent=OPPONENT, opponent_bridge=None)
    if ctx.session.state().get('screen') is not None:
        ctx.session.op('close-screen')
    wait(record_phase.PRE_SETTLE_TICKS)
    ctx.adapter.command('look', yaw=record_phase.NUDGE_YAW, pitch=record_phase.NUDGE_PITCH)
    wait(record_phase.NUDGE_TICKS)
    beats.run_steps(built.prelude, context)
    before: list[object] = assertions.capture(built.assertions, ctx.rcon, ctx.adapter, ctx.actor, 'proof-before')
    ctx.adapter.command('clear-events')
    wait(record_phase.SETTLE_TICKS)
    beat_error: dict = {}
    try:
        beats.run_beats(built, context)
    except Unsupported:
        raise
    except RuntimeError as failure:
        beat_error = {'beatError': ('beat timed out: ' if isinstance(failure, beats.BeatTimeout) else 'beat failed: ') + str(failure),
                      'ui': tree_summary(safe_tree(ctx)), 'held': ctx.rcon.lenient(f'data get entity {ctx.actor} SelectedItem')[-600:],
                      'clientScreen': client_screen(ctx), 'serverErrors': server_errors(ctx)}
        if not control_take:
            return outcome('fail', error=beat_error.pop('beatError'), commands=ctx.rcon.history[-30:], ops=ctx.adapter.log[-40:], **beat_error)
        reset_client(ctx)
    finally:
        ctx.adapter.command('release')
    wait(record_phase.SETTLE_TICKS)
    after: list[object] = assertions.capture(built.assertions, ctx.rcon, ctx.adapter, ctx.actor, 'proof-after')
    verdict = assertions.judge(built.assertions, before, after)
    tree: dict = safe_tree(ctx)
    checks: list[dict] = [{'text': item['text'], 'probe': item['probe'], 'path': item.get('path'), 'widget': item.get('widget'),
                           'op': item.get('op'), 'expected': item.get('value'), 'before': plain(start), 'after': plain(end), 'verdict': line}
                          for item, start, end, line in zip(built.assertions, before, after, verdict.lines)]
    window: dict = ctx.adapter.raw().get('window') or {}
    measured: dict = control('the scenario beats (the same probes read before them)', [plain(value) for value in after],
                             [plain(value) for value in before])
    return outcome('pass' if verdict.ok and not beat_error else 'fail', control=measured, scenario=spec, surface='native', set=built.set, checks=checks,
                   ui=tree_summary(tree), window={key: window.get(key) for key in WINDOW_FIELDS}, hud=tree.get('hud'), commands=ctx.rcon.history[-40:],
                   ops=ctx.adapter.log[-60:], **{key: value for key, value in beat_error.items() if key != 'ui'})


# Masterwork ---------------------------------------------------------------------------------------------------------

def knowledge(ctx: CaseContext, label: str) -> object:
    """The actor's knowledge per skill line from /adaptqa proof probe, else the fixture snapshot's knowledge subtree."""
    try:
        probe: dict | None = pb.proof_probe(ctx.rcon, ctx.actor)
        if probe is not None:
            return {skill: line.get('knowledge') for skill, line in probe.get('skills', {}).items()}
        return pb.snapshot(ctx.rcon, ctx.actor, label).get('knowledge')
    except (RuntimeError, OSError, ValueError, IndexError) as failure:
        return {'unreadable': str(failure)[:200]}


def skill_line(ctx: CaseContext) -> dict | None:
    """The masterwork skill's line from /adaptqa proof probe, or None without the console proof command."""
    probe: dict | None = pb.proof_probe(ctx.rcon, ctx.actor)
    return None if probe is None else probe.get('skills', {}).get(MASTERWORK_SKILL, {})


def leaves(value: object, prefix: str = '') -> dict[str, float]:
    found: dict[str, float] = {}
    if isinstance(value, dict):
        for key, child in value.items():
            found.update(leaves(child, prefix + '/' + str(key)))
    elif isinstance(value, list):
        for index, child in enumerate(value):
            found.update(leaves(child, prefix + '/' + str(index)))
    elif isinstance(value, (int, float)) and not isinstance(value, bool):
        found[prefix] = float(value)
    return found


def changes(before: object, after: object) -> dict[str, float]:
    start: dict[str, float] = leaves(before)
    end: dict[str, float] = leaves(after)
    return {key: end.get(key, 0.0) - start.get(key, 0.0) for key in sorted(set(start) | set(end)) if end.get(key, 0.0) != start.get(key, 0.0)}


def masterwork_stage(ctx: CaseContext, debug: bool) -> None:
    ctx.stage.set('arena')
    actor: str = ctx.actor
    ctx.rcon.lenient('adapt unmasterwork all player=' + actor)
    for command in ('adapt unmutate all player=' + actor, 'adapt clear knowledge player=' + actor,
                    f'adapt set skill {MASTERWORK_SKILL} 0 player={actor}', f'adapt set skill {MASTERWORK_SKILL} 100 player={actor}',
                    f'adapt add knowledge {MASTERWORK_SKILL} 400 player={actor}',
                    f'adapt debug mode enabled={"true" if debug else "false"} player={actor}', 'adaptqa demo sync ' + actor):
        ctx.rcon.command(command)
    time.sleep(1.0)


def open_page(ctx: CaseContext, screen: str) -> dict:
    """Skills page by its key binding, then the skill page, then (screen == 'adapt-masterwork') its Masterwork page."""
    ctx.adapter.command('keybind', name='key.adapt.open_skills')
    tree: dict = pb.wait_tree(ctx.adapter, lambda found: found.get('screen') == 'adapt-skills', 'the skills page (Shift+/)')
    tile: dict | None = pb.find(tree, 'skill:adapt:' + MASTERWORK_SKILL)
    if tile is None:
        raise AssertionError('no skill:adapt:' + MASTERWORK_SKILL + ' tile on the skills page')
    pb.press(ctx.adapter, tile)
    tree = pb.wait_tree(ctx.adapter, lambda found: found.get('screen') == 'adapt-skill' and pb.find(found, 'action:masterwork') is not None,
                        'the ' + MASTERWORK_SKILL + ' page with its Masterwork control')
    if screen == 'adapt-skill':
        return tree
    pb.press(ctx.adapter, pb.find(tree, 'action:masterwork'))
    return pb.wait_tree(ctx.adapter, lambda found: found.get('screen') == 'adapt-masterwork' and pb.find(found, 'masterwork:foot') is not None,
                        'the Masterwork page')


def do_masterwork(ctx: CaseContext) -> dict:
    tree: dict = open_page(ctx, 'adapt-masterwork')
    button: dict | None = pb.find(tree, 'action:masterwork')
    if button is None or not button.get('enabled', True):
        raise AssertionError('Masterwork is not offered at level 100: ' + json.dumps(button))
    offered: dict = dict(button)
    status: dict | None = pb.find(tree, 'masterwork:status')
    pb.press(ctx.adapter, button)
    armed: dict = pb.wait_tree(ctx.adapter, lambda found: (pb.find(found, 'action:masterwork') or {}).get('label') != offered.get('label'),
                               'the armed Confirm label')
    pb.press(ctx.adapter, pb.find(armed, 'action:masterwork'))
    done: dict = pb.wait_tree(ctx.adapter, lambda found: (pb.find(found, 'masterwork:status') or {}).get('label') == 'Masterworked',
                              'the Masterworked status', 15)
    return {'offered': offered, 'armed': pb.find(armed, 'action:masterwork'), 'done': done,
            'statusBefore': status.get('label') if status else None}


def masterwork(ctx: CaseContext, entry: dict) -> dict:
    """Runs the masterwork flow, then drops the masterwork so later cases that mutate swords are not refused."""
    try:
        return masterwork_flow(ctx, entry)
    finally:
        ctx.rcon.lenient('adapt unmasterwork all player=' + ctx.actor)


def masterwork_flow(ctx: CaseContext, entry: dict) -> dict:
    identifier: str = entry['id']
    masterwork_stage(ctx, debug=identifier == 'ui:unmasterwork')
    if identifier == 'ui:masterwork-bonuses-page':
        return bonuses_page(ctx)
    start: object = knowledge(ctx, 'mw-start')
    line_before: dict | None = skill_line(ctx)
    ctx.adapter.command('clear-events')
    flow: dict = do_masterwork(ctx)
    events: dict = ctx.session.state().get('events', {})
    after_masterwork: object = knowledge(ctx, 'mw-done')
    line: dict | None = skill_line(ctx)
    evidence: dict = {'skill': MASTERWORK_SKILL, 'surface': 'native', 'offer': flow['offered'], 'confirm': flow['armed'],
                      'statusWidget': pb.find(flow['done'], 'masterwork:status'), 'knowledgeChange': changes(start, after_masterwork),
                      'notices': {'toasts': events.get('toasts', [])[-6:], 'actionbar': events.get('actionbar', [])[-6:]},
                      'serverProbe': line if line is not None else 'proof probe not offered to the console'}
    if line is not None and not line.get('masterworked'):
        return outcome('fail', error='the page shows Masterworked but the server probe does not', **evidence)
    if identifier == 'ui:masterwork-offer':
        evidence['note'] = 'titles and sounds are not recorded by the hidden bridge; toasts and action bar lines are'
        status: dict = pb.find(flow['done'], 'masterwork:status') or {}
        evidence['control'] = control('the masterwork (the same page and server probe before Confirm)',
                                      {'status': status.get('label'), 'masterworked': (line or {}).get('masterworked')},
                                      {'status': flow['statusBefore'], 'masterworked': (line_before or {}).get('masterworked')})
        return outcome('pass', ui=tree_summary(flow['done'], 80), **evidence)
    if identifier == 'ui:mastery-card-buy':
        return mastery_buy(ctx, flow['done'], evidence)
    if identifier == 'ui:capstone-buy':
        return capstone_buy(ctx, flow['done'], evidence)
    return unmasterwork(ctx, flow['done'], start, evidence)


def bonuses_page(ctx: CaseContext) -> dict:
    skill_page: dict = open_page(ctx, 'adapt-skill')
    on_skill_page: list[str] = [str(widget['id']) for widget in pb.widgets(skill_page) if widget.get('kind') == 'masterwork-entry'
                                and str(widget['id']).startswith(('masterwork:levels:', 'masterwork:when_learned:'))]
    cards: set[str] = {str(widget['id']).split(':', 1)[1] for widget in pb.widgets(skill_page) if str(widget.get('id', '')).startswith('adaptation:')}
    pb.press(ctx.adapter, pb.find(skill_page, 'action:masterwork'))
    page: dict = pb.wait_tree(ctx.adapter, lambda found: found.get('screen') == 'adapt-masterwork' and pb.find(found, 'masterwork:foot') is not None,
                              'the Masterwork page')
    shown: list[dict] = [widget for tree in leaf_trees(ctx, page) for widget in pb.widgets(tree)]
    sections: list[str] = list(dict.fromkeys(str(widget['id']) for widget in shown if str(widget.get('id', '')).startswith('masterwork:section:')))
    rows: dict[str, dict] = {str(widget['id']): widget for widget in shown if widget.get('kind') == 'masterwork-entry'}
    bonus_rows: list[dict] = [row for key, row in rows.items() if key.startswith(('masterwork:levels:', 'masterwork:when_learned:'))]
    named: list[str] = [str(row['id']).split(':', 2)[2] for row in bonus_rows]
    unknown: list[str] = [name for name in named if name not in cards]
    empty: list[str] = [str(row['id']) for row in bonus_rows if not (row.get('label') or row.get('state'))]
    evidence: dict = {'skill': MASTERWORK_SKILL, 'surface': 'native', 'sections': sections, 'skillPageAdaptations': sorted(cards),
                      'bonusRows': [{key: row.get(key) for key in WIDGET_FIELDS} for row in bonus_rows]}
    if not bonus_rows:
        return outcome('fail', error='the Masterwork page lists no adaptation bonus rows', ui=tree_summary(page), **evidence)
    if unknown or empty:
        return outcome('fail', error='bonus rows that name no adaptation of the skill or carry no value', unknown=unknown, empty=empty, **evidence)
    evidence['control'] = control('the Masterwork page (the same bonus-row query on the skill page that opens it)',
                                  sorted(str(row['id']) for row in bonus_rows), sorted(on_skill_page))
    return outcome('pass', **evidence)


def mastery_buy(ctx: CaseContext, page: dict, evidence: dict) -> dict:
    page, button = leaf_find(ctx, BUY)
    if button is None:
        return outcome('fail', error='no Mastery card offers Buy after the masterwork', ui=tree_summary(page), leaves=list(LEAVES_SEEN), **evidence)
    card: str = str(button['id'])[:-len(ACTION)]
    before_state: dict | None = pb.find(page, card + ':state')
    spent_before: object = knowledge(ctx, 'mastery-before')
    pb.press(ctx.adapter, button)
    after: dict = pb.wait_tree(ctx.adapter, lambda found: pb.find(found, card + ACTION) is None, 'the bought card without Buy', 15)
    pb.press(ctx.adapter, pb.find(after, card) or button)
    time.sleep(1.0)
    spent_after: object = knowledge(ctx, 'mastery-after')
    delta: dict[str, float] = changes(spent_before, spent_after)
    state_after: dict | None = pb.find(after, card + ':state')
    evidence.update(card=card, stateBefore=before_state, stateAfter=state_after, knowledgeChange=delta,
                    note='the pack chest Mastery menu half is not driven by this lane',
                    control=control('the purchase (the same card before Buy)',
                                    {'state': (state_after or {}).get('label'), 'buy': pb.find(after, card + ACTION) is not None},
                                    {'state': (before_state or {}).get('label'), 'buy': pb.find(page, card + ACTION) is not None}))
    spent: list[float] = [value for value in delta.values() if value < 0]
    if spent and spent != [-20.0]:
        return outcome('fail', error='knowledge was not spent exactly once (20)', **evidence)
    return outcome('blocked', reason='native buy passed; the pack session records the final result after the chest Mastery half',
                   nativeBuy='pass', **evidence)


LEAVES_SEEN: list[dict] = []


def leaf_trees(ctx: CaseContext, tree: dict) -> list[dict]:
    """Every leaf of the Masterwork page from the one shown: it draws one sheet pair per leaf, so later sections sit on later leaves."""
    trees: list[dict] = [tree]
    for _ in range(int(tree.get('state', {}).get('leaves') or 1) + 1):
        button: dict | None = pb.find(trees[-1], 'leaf:next')
        if button is None or not button.get('enabled', True):
            break
        leaf: str = str(trees[-1].get('state', {}).get('leaf', ''))
        pb.press(ctx.adapter, button)
        trees.append(pb.wait_tree(ctx.adapter, lambda moved, was=leaf: str(moved.get('state', {}).get('leaf', '')) != was, 'the next Masterwork leaf', 5))
    return trees


def leaf_find(ctx: CaseContext, pattern: str) -> tuple[dict, dict | None]:
    """The Masterwork page shows one sheet per leaf: page forward, then back, until a widget matches the pattern."""
    tree: dict = pb.ui_tree(ctx.adapter)
    LEAVES_SEEN.clear()
    for step in ('leaf:next', 'leaf:previous'):
        for _ in range(12):
            LEAVES_SEEN.append({'leaf': tree.get('state', {}).get('leaf'),
                                'ids': [str(w.get('id')) for w in pb.widgets(tree) if str(w.get('id', '')).startswith('masterwork:m')
                                        or str(w.get('id', '')).startswith('masterwork:c')][:12]})
            found: dict | None = pb.find(tree, pattern=pattern)
            if found is not None:
                return tree, found
            button: dict | None = pb.find(tree, step)
            if button is None or not button.get('enabled', True):
                break
            leaf: str = str(tree.get('state', {}).get('leaf', ''))
            pb.press(ctx.adapter, button)
            tree = pb.wait_tree(ctx.adapter, lambda moved, was=leaf: str(moved.get('state', {}).get('leaf', '')) != was, 'the next Masterwork leaf', 5)
    return tree, pb.find(tree, pattern=pattern)


def capstone_buy(ctx: CaseContext, page: dict, evidence: dict) -> dict:
    page, capstone = leaf_find(ctx, CAPSTONE)
    if capstone is None:
        return outcome('fail', error='no capstone card on the Masterwork page', ui=tree_summary(page), leaves=list(LEAVES_SEEN), **evidence)
    card: str = str(capstone['id'])
    locked: dict | None = pb.find(page, card + ':state')
    if pb.find(page, card + ACTION) is not None:
        return outcome('fail', error='the capstone offers Buy before every Mastery is owned', locked=locked, **evidence)
    bought: list[str] = []
    for _ in range(8):
        tree, button = leaf_find(ctx, BUY)
        if button is None:
            break
        pb.press(ctx.adapter, button)
        bought.append(str(button['id']))
        pb.wait_tree(ctx.adapter, lambda found, name=str(button['id']): pb.find(found, name) is None, 'Mastery bought', 15)
    before: object = knowledge(ctx, 'capstone-before')
    leaf_find(ctx, re.escape(card) + ACTION)
    tree = pb.wait_tree(ctx.adapter, lambda found: pb.find(found, card + ACTION) is not None, 'the capstone Buy once every Mastery is owned', 15)
    pb.press(ctx.adapter, pb.find(tree, card + ACTION))
    final: dict = pb.wait_tree(ctx.adapter, lambda found: pb.find(found, card + ACTION) is None, 'the bought capstone', 15)
    delta: dict[str, float] = changes(before, knowledge(ctx, 'capstone-after'))
    owned: dict | None = pb.find(final, card + ':state')
    evidence.update(card=card, lockedState=locked, masteriesBought=bought, ownedState=owned, knowledgeChange=delta,
                    control=control('every Mastery owned (the same capstone card before the Masteries were bought)',
                                    {'state': (owned or {}).get('label'), 'buy': pb.find(final, card + ACTION) is not None},
                                    {'state': (locked or {}).get('label'), 'buy': pb.find(page, card + ACTION) is not None}))
    spent: list[float] = [value for value in delta.values() if value < 0]
    if spent and spent != [-30.0]:
        return outcome('fail', error='the capstone did not cost 30 knowledge once', **evidence)
    return outcome('pass', **evidence)


def unmasterwork(ctx: CaseContext, page: dict, start: object, evidence: dict) -> dict:
    page, button = leaf_find(ctx, BUY)
    if button is not None:
        pb.press(ctx.adapter, button)
        pb.wait_tree(ctx.adapter, lambda found: pb.find(found, str(button['id'])) is None, 'Mastery bought', 15)
    undo: dict = pb.wait_tree(ctx.adapter, lambda found: pb.find(found, 'action:unmasterwork') is not None, 'the debug Unmasterwork control')
    pb.press(ctx.adapter, pb.find(undo, 'action:unmasterwork'))
    armed: dict = pb.ui_tree(ctx.adapter)
    pb.press(ctx.adapter, pb.find(armed, 'action:unmasterwork') or pb.find(undo, 'action:unmasterwork'))
    final: dict = pb.wait_tree(ctx.adapter, lambda found: (pb.find(found, 'masterwork:status') or {}).get('label') != 'Masterworked'
                               and pb.find(found, 'action:masterwork') is not None, 'the page back before the masterwork', 15)
    refund: dict[str, float] = changes(start, knowledge(ctx, 'unmasterwork-after'))
    owned: list[str] = [str(widget['id']) for widget in pb.widgets(final) if str(widget.get('id', '')).endswith(':state')
                        and str(widget.get('label', '')).lower().startswith('owned')]
    evidence.update(masteryBought=button and button['id'], undo=pb.find(undo, 'action:unmasterwork'), after=pb.find(final, 'action:masterwork'),
                    knowledgeVersusStart=refund, stillOwned=owned,
                    control=control('the Unmasterwork (the same page before the undo)',
                                    {'status': (pb.find(final, 'masterwork:status') or {}).get('label'), 'offer': pb.find(final, 'action:masterwork') is not None},
                                    {'status': (pb.find(undo, 'masterwork:status') or {}).get('label'), 'offer': pb.find(undo, 'action:masterwork') is not None}))
    if refund or owned:
        return outcome('fail', error='unmasterwork left knowledge or Masteries different from before the masterwork', **evidence)
    return outcome('pass', **evidence)


# Item guards ---------------------------------------------------------------------------------------------------------

def give_id(item: dict | None, entry: dict) -> str:
    """The /adapt give id of the entry's item, from the items.json obtain line."""
    if item is None:
        return ''
    match: re.Match[str] | None = GIVE_HINT.search(str(item.get('obtain', '')))
    return match.group(1).replace('<skill>', MASTERWORK_SKILL) if match else ''


def item_names(item: dict | None, entry: dict) -> list[str]:
    """Give names to try for a ledger item id: the obtain line's /adapt give id, then the id itself with its first
    variant (adapt:chalk/straightedge|polyline -> adapt:chalk/straightedge, golemancy:core/<guardian|...> ->
    golemancy:core/guardian, golemancy:rune/<might|...>/<1-3> -> golemancy:rune/might/1, adapt:swords/tool/whetstone[/serrated|...]
    -> adapt:swords/tool/whetstone/serrated, golemancy:dormant_golem (frost|...) -> golemancy:dormant_golem/frost)."""
    names: list[str] = [name for name in (give_id(item, entry),) if name]
    raw: str = str(entry.get('item', '')).split('#', 1)[0]
    raw = re.sub(r'\s*\(([^|)]+)[^)]*\)$', r'/\1', raw)
    raw = re.sub(r'\[/?([^|\]]+)[^\]]*\]$', r'/\1', raw)
    raw = re.sub(r'<(\d+)-\d+>', r'\1', raw)
    raw = re.sub(r'<([^|>]+)[^>]*>', r'\1', raw)
    raw = raw.split('|', 1)[0]
    if raw and raw not in names:
        names.append(raw)
    return names


def item_of(ctx: CaseContext, entry: dict) -> dict | None:
    return next((item for item in ctx.items if item.get('id') == entry.get('item')), None)


def hotbar(ctx: CaseContext) -> dict | None:
    inventory: list[dict] = ctx.session.state().get('player', {}).get('inventory', [])
    return next((slot for slot in inventory if slot.get('slot') == 0 and slot.get('item') not in (None, 'minecraft:air')), None)


def give(ctx: CaseContext, entry: dict) -> tuple[dict | None, str]:
    """Clears the actor and gives the entry's item into hotbar slot 0; returns (the slot as the client sees it, how)."""
    ctx.stage.set('arena')
    ctx.rcon.command('clear ' + ctx.actor)
    names: list[str] = item_names(item_of(ctx, entry), entry)
    if not names:
        return None, 'no give form for ' + str(entry.get('item'))
    how: str = ''
    for name in names:
        try:
            reply: dict | None = pb.proof(ctx.rcon, 'give', ctx.actor, name, '1')
        except RuntimeError as refused:
            how += 'proof give ' + name + ': ' + str(refused)[:160] + '; '
            continue
        if reply is None:
            answer: str = ctx.rcon.lenient(f'adapt give {name} amount=1 player={ctx.actor}')
            how += 'adapt give ' + name + ' -> ' + answer.strip()[:160] + '; '
        else:
            how += 'proof give ' + name + ' -> ' + json.dumps(reply.get('slots'))[:200] + '; '
        break
    ctx.session.op('key', name='1', mods=[], action='tap')
    deadline: float = time.monotonic() + 4
    while time.monotonic() < deadline:
        found: dict | None = hotbar(ctx)
        if found is not None:
            return found, how
        time.sleep(0.2)
    return None, how


def selected(ctx: CaseContext) -> str:
    return ctx.rcon.lenient(f'data get entity {ctx.actor} Inventory[{{Slot:0b}}]').strip()


def position(ctx: CaseContext) -> tuple[int, int, int]:
    place: dict = ctx.adapter.state()['position']
    return int(place['x'] // 1), int(place['y'] // 1), int(place['z'] // 1)


def entity_guard(ctx: CaseContext, entry: dict) -> dict:
    slot, how = give(ctx, entry)
    if slot is None:
        return blocked('could not give ' + str(entry.get('item')) + ' to the actor (' + how + ')')
    x, y, z = position(ctx)
    ctx.adapter.command('look', yaw=0.0, pitch=0.0)
    targets: list[dict] = []
    failures: list[str] = []
    for kind in ('item_frame', 'armor_stand', 'allay'):
        if 'Found no elements' in selected(ctx):
            again, how_again = give(ctx, entry)
            if again is None:
                return blocked('could not give ' + str(entry.get('item')) + ' again before the ' + kind + ' (' + how_again + ')')
        result: dict = interact_entity(ctx, kind, (x, y, z), control=False)
        control: dict = interact_entity(ctx, kind, (x, y, z), control=True)
        result['control'] = control
        targets.append(result)
        if not result['aimed']:
            failures.append(kind + ': the crosshair did not reach the ' + kind)
        elif 'Found no elements' in result['handBefore']:
            failures.append(kind + ': the item was not in hand when the ' + kind + ' was clicked')
        elif result['taken']:
            failures.append(kind + ': the ' + kind + ' took the item')
        elif not control['taken']:
            failures.append(kind + ': the vanilla control item was not taken either, so the click proves nothing')
    vanilla_taken: list[str] = [target['kind'] for target in targets if target['control']['taken']]
    guarded_taken: list[str] = [target['kind'] for target in targets if target['taken']]
    evidence: dict = {'item': entry.get('item'), 'given': slot, 'give': how, 'surface': 'native', 'targets': targets,
                      'control': {'ran': True, 'setupOk': len(targets) == 3 and all(target['aimed'] and target['control']['aimed'] for target in targets),
                                  'measure': 'entities that took the held item', 'positive': vanilla_taken, 'negative': guarded_taken,
                                  'differs': vanilla_taken != guarded_taken, 'positivePath': 'vanilla item', 'negativePath': 'guarded custom item'}}
    return outcome('fail' if failures else 'pass', **({'error': '; '.join(failures)} if failures else {}), **evidence)


CONTROL_ITEMS: dict[str, str] = {'item_frame': 'minecraft:stick', 'armor_stand': 'minecraft:leather_helmet', 'allay': 'minecraft:stick'}
HELD_PATH: dict[str, str] = {'item_frame': 'Item', 'armor_stand': 'equipment', 'allay': 'equipment.mainhand'}


def interact_entity(ctx: CaseContext, kind: str, base: tuple[int, int, int], control: bool) -> dict:
    x, y, z = base
    tag: str = 'proofguard'
    ctx.rcon.lenient(f'kill @e[tag={tag}]')
    if control:
        ctx.rcon.lenient(f'item replace entity {ctx.actor} hotbar.1 with {CONTROL_ITEMS[kind]}')
        ctx.session.op('key', name='2', mods=[], action='tap')
    else:
        ctx.session.op('key', name='1', mods=[], action='tap')
    if kind == 'item_frame':
        ctx.rcon.command(f'setblock {x} {y + 1} {z + 3} minecraft:stone')
        ctx.rcon.command(f'summon minecraft:item_frame {x} {y + 1} {z + 2} {{Facing:2b,Tags:["{tag}"]}}')
        aim: tuple[float, float, float] = (x + 0.5, y + 1.5, z + 2.95)
    elif kind == 'armor_stand':
        ctx.rcon.command(f'summon minecraft:armor_stand {x + 0.5} {y} {z + 2.5} {{NoGravity:1b,Tags:["{tag}"]}}')
        aim = (x + 0.5, y + 1.2, z + 2.5)
    else:
        ctx.rcon.command(f'summon minecraft:allay {x + 0.5} {y + 1} {z + 2.5} {{NoAI:1b,NoGravity:1b,PersistenceRequired:1b,Tags:["{tag}"]}}')
        aim = (x + 0.5, y + 1.3, z + 2.5)
    time.sleep(0.6)
    pb.look_at(ctx.adapter, aim)
    time.sleep(0.4)
    target: dict = ctx.session.state().get('player', {}).get('target', {})
    hand_before: str = ctx.rcon.lenient(f'data get entity {ctx.actor} SelectedItem').strip()
    held_before: str = ctx.rcon.lenient(f'data get entity @e[tag={tag},limit=1] {HELD_PATH[kind]}').strip()
    ctx.session.op('press-action', action='use')
    time.sleep(1.0)
    hand_after: str = ctx.rcon.lenient(f'data get entity {ctx.actor} SelectedItem').strip()
    held_after: str = ctx.rcon.lenient(f'data get entity @e[tag={tag},limit=1] {HELD_PATH[kind]}').strip()
    ctx.rcon.lenient(f'kill @e[tag={tag}]')
    ctx.rcon.lenient(f'kill @e[type=minecraft:item,distance=..8]')
    if kind == 'item_frame':
        ctx.rcon.lenient(f'setblock {x} {y + 1} {z + 3} minecraft:air')
    return {'kind': kind, 'control': control, 'aimed': str(target.get('entity', '')).endswith(kind), 'target': target,
            'handBefore': hand_before[-300:], 'handAfter': hand_after[-300:], 'heldBefore': held_before[-300:], 'heldAfter': held_after[-300:],
            'taken': held_after != held_before and 'Found no elements' not in held_after,
            'handEmptied': hand_after != hand_before and 'Found no elements' in hand_after}


def furnace_guard(ctx: CaseContext, entry: dict) -> dict:
    slot, how = give(ctx, entry)
    if slot is None:
        return blocked('could not give ' + str(entry.get('item')) + ' to the actor (' + how + ')')
    x, y, z = position(ctx)
    block: tuple[int, int, int] = (x, y, z + 2)
    attempts: dict = furnace_attempts(ctx, block, control=False)
    ctx.rcon.lenient(f'item replace entity {ctx.actor} hotbar.0 with minecraft:stick')
    control: dict = furnace_attempts(ctx, block, control=True)
    vanilla_in: list[str] = [name for name, step in control['steps'].items() if name in ('click', 'numberKey') and step['furnaceHasItem']]
    guarded_in: list[str] = [name for name, step in attempts['steps'].items() if step['furnaceHasItem']]
    evidence: dict = {'item': entry.get('item'), 'given': slot, 'give': how, 'surface': 'native', 'furnace': block,
                      'guarded': attempts, 'vanilla': control,
                      'control': {'ran': True, 'setupOk': bool(control['steps']) and control['opened'] and attempts['opened'],
                                  'measure': 'gestures that put the held item into the furnace', 'positive': vanilla_in, 'negative': guarded_in,
                                  'differs': vanilla_in != guarded_in, 'positivePath': 'vanilla stick', 'negativePath': 'guarded custom item'}}
    failures: list[str] = [name + ': the furnace took the item' for name, step in attempts['steps'].items() if step['furnaceHasItem']]
    failures += [name + ': the hotbar item changed' for name, step in attempts['steps'].items() if step['hotbar'] != attempts['hotbarBefore']]
    if not attempts['opened']:
        failures.append('the furnace screen did not open')
    if not any(step['furnaceHasItem'] for name, step in control['steps'].items() if name in ('click', 'numberKey')):
        failures.append('the vanilla stick control never entered the furnace, so the clicks prove nothing')
    return outcome('fail' if failures else 'pass', **({'error': '; '.join(failures)} if failures else {}), **evidence)


def furnace_attempts(ctx: CaseContext, block: tuple[int, int, int], control: bool) -> dict:
    bx, by, bz = block
    steps: dict[str, dict] = {}
    hotbar_before: str = selected(ctx)
    opened: bool = False
    for name in ('click', 'shiftClick', 'numberKey'):
        ctx.rcon.command(f'setblock {bx} {by} {bz} minecraft:air')
        ctx.rcon.command(f'setblock {bx} {by} {bz} minecraft:furnace[facing=north]')
        pb.look_at(ctx.adapter, (bx + 0.5, by + 0.5, bz + 0.5))
        ctx.session.op('key', name='9', mods=[], action='tap')
        ctx.rcon.lenient(f'item replace entity {ctx.actor} hotbar.8 with minecraft:air')
        time.sleep(0.3)
        ctx.session.op('press-action', action='use')
        try:
            screen: dict = ctx.session.op('wait-screen', timeout=12, **{'class': 'AbstractContainerScreen', 'timeoutMs': 8000, 'none': False})['screen']
        except RuntimeError:
            steps[name] = {'opened': False, 'furnaceHasItem': False, 'hotbar': selected(ctx)}
            continue
        opened = opened or 'urnace' in str(screen.get('class', '')) + str(screen.get('title', ''))
        slots: dict[int, dict] = {int(entry['index']): entry for entry in screen.get('slots', [])}
        own: dict = slots.get(30, {})
        target: dict = slots.get(0, {})
        if name == 'click':
            ctx.session.op('click', x=own['x'], y=own['y'], button='left', mods=[], count=1)
            ctx.session.op('click', x=target['x'], y=target['y'], button='left', mods=[], count=1)
            time.sleep(0.3)
            ctx.session.op('click', x=own['x'], y=own['y'], button='left', mods=[], count=1)
        elif name == 'shiftClick':
            ctx.session.op('click', x=own['x'], y=own['y'], button='left', mods=['shift'], count=1)
        else:
            ctx.session.op('mouse-move', ticks=0, x=target['x'], y=target['y'])
            time.sleep(0.2)
            ctx.session.op('key', name='1', mods=[], action='tap')
        time.sleep(0.8)
        items: str = ctx.rcon.lenient(f'data get block {bx} {by} {bz} Items').strip()
        ctx.session.op('key', name='escape', mods=[], action='tap')
        time.sleep(0.5)
        has_item: bool = 'Found no elements' not in items and not items.rstrip().endswith('[]')
        steps[name] = {'opened': True, 'furnaceItems': items[-300:], 'furnaceHasItem': has_item, 'hotbar': selected(ctx)}
        if has_item and control:
            ctx.rcon.lenient(f'item replace entity {ctx.actor} hotbar.0 with minecraft:stick')
    ctx.rcon.command(f'setblock {bx} {by} {bz} minecraft:air')
    ctx.rcon.lenient('kill @e[type=minecraft:item,distance=..8]')
    return {'opened': opened, 'hotbarBefore': hotbar_before, 'steps': steps}


# Server resource pack ------------------------------------------------------------------------------------------------

def pack_menus(session: object, output: Path, features: object, loaded: bool, server: Path | None) -> dict:
    import pack_scenarios
    context = pack_scenarios.Context(session, output, 'pack', features, pack_loaded=loaded, server=server)
    results: dict[str, dict] = pack_scenarios.run(context, PACK_SCENARIOS, ['2'], lambda scale: None)
    failed: dict[str, dict] = {name: result for name, result in results.items() if result['status'] == 'fail'}
    skipped: dict[str, dict] = {name: result for name, result in results.items() if result['status'] == 'skip'
                                and 'permanent in this server config' not in str(result.get('reason'))}
    steps: list[dict] = [{key: step.get(key) for key in ('scenario', 'step', 'status', 'detail')} for step in context.steps if step['status'] != 'shot']
    evidence: dict = {'surface': 'server resource pack (client without the Adapt mod)', 'packLoaded': loaded, 'scenarios': results,
                      'steps': steps[-120:], 'control': pack_control(context)}
    if failed:
        return outcome('fail', error='pack scenarios failed: ' + ', '.join(failed), **evidence)
    if skipped:
        return outcome('blocked', reason='pack scenarios skipped: ' + '; '.join(name + ': ' + str(result.get('reason')) for name, result in skipped.items()),
                       **evidence)
    return outcome('pass', **evidence)


def pack_control(context: object) -> dict:
    """The pack's look (title font runs, slot item models) on the Adapt skills menu, and the same probe on the player's
    own inventory, a vanilla screen the server pack does not dress, both in this session."""
    import pack_scenarios as ps
    try:
        menu: dict = ps.open_menu(context, 'adapt gui target=main', 'control-skills')
    except Exception as failure:  # noqa: BLE001 - pack_scenarios.Failed and bridge errors alike leave the control unrun
        return {'ran': False, 'differs': False, 'error': str(failure)[:300]}
    positive: dict = {'fonts': ps.fonts(menu), 'models': ps.models(menu)}
    ps.close(context)
    context.session.key('e')
    time.sleep(1.0)
    inventory: dict = ps.screen(context) or {}
    negative: dict = {'fonts': ps.fonts(inventory), 'models': ps.models(inventory)}
    ps.close(context)
    measured: dict = control('the Adapt menu (the same look probe on the vanilla inventory screen)', positive, negative)
    measured['ran'] = bool(inventory)
    return measured


MASTERY_ROWS: tuple[int, ...] = (9, 18, 27, 36, 45)
PACK_NEXT: int = 87
SWORDS_MASTERIES: tuple[str, ...] = ('Venomed Edge', 'Bladedance', 'Single Combat')


def mastery_card(entry: dict) -> bool:
    """A Swords Mastery card icon: column 0 of a body row, named after one of the skill's Masteries."""
    return entry['index'] in MASTERY_ROWS and any(name in str(entry.get('name', '')) for name in SWORDS_MASTERIES)


def pack_mastery_buy(session: object, output: Path, features: object, loaded: bool, server: Path | None, actor: str) -> dict:
    """The server-pack half of ui:mastery-card-buy: masterwork Swords by command, open its pack skill page with /adapt gui, take the
    Masterwork control, then click the first Mastery card on offer; the card must turn owned and 20 knowledge go."""
    import pack_scenarios as ps
    context = ps.Context(session, output, 'pack', features, pack_loaded=loaded, server=server)
    context.current = 'mastery-card-buy'
    rcon = pb.StudioRcon(session)
    if server is not None:
        rcon.server_log = server / 'logs' / 'latest.log'
    for command in (f'adapt unmasterwork all player={actor}', f'adapt unmutate all player={actor}', f'adapt clear knowledge player={actor}',
                    f'adapt set skill {MASTERWORK_SKILL} 0 player={actor}', f'adapt set skill {MASTERWORK_SKILL} 100 player={actor}',
                    f'adapt add knowledge {MASTERWORK_SKILL} 400 player={actor}', f'adapt debug mode enabled=false player={actor}',
                    f'adapt masterwork skill={MASTERWORK_SKILL} player={actor}', f'op {actor}'):
        rcon.lenient(command)
    time.sleep(1.0)

    def spent() -> object:
        # The fixture probes only an ordinary (non-operator) player; the pack menus need the operator back afterwards.
        rcon.lenient(f'deop {actor}')
        try:
            probe: dict | None = pb.proof_probe(rcon, actor)
        except RuntimeError as refused:
            return {'unreadable': str(refused)[:200]}
        finally:
            rcon.lenient(f'op {actor}')
        return None if probe is None else {skill: line.get('knowledge') for skill, line in probe.get('skills', {}).items()}

    page: dict = ps.open_menu(context, f'adapt gui target={MASTERWORK_SKILL}', 'skill')
    masterwork_slot: dict | None = ps.layout_control(page, 'skill', 'mutate')
    if masterwork_slot is None:
        return outcome('fail', error='the pack skill page has no Masterwork control on its mutate slots', page=ps.summary(page), commands=rcon.history)
    menu: dict = ps.click(context, masterwork_slot)
    cards: list[dict] = [entry for entry in ps.menu_slots(menu) if mastery_card(entry)]
    pages: int = 0
    while not cards and pages < 8:
        forward: dict | None = next((entry for entry in ps.slots(menu) if entry['index'] == PACK_NEXT), None)
        if forward is None:
            break
        menu = ps.click(context, forward)
        pages += 1
        cards = [entry for entry in ps.menu_slots(menu) if mastery_card(entry)]
    if not cards:
        return outcome('fail', error='the pack Masterwork menu shows no Mastery card in its body rows', menu=ps.summary(menu), commands=rcon.history)
    before: object = spent()
    card: dict = cards[0]
    asked: bool = ps.click_confirmed(context, card)
    time.sleep(1.0)
    after_menu: dict = ps.screen(context) or {}
    after_card: dict = next((entry for entry in after_menu.get('slots', []) if entry['index'] == card['index']), {})
    after_knowledge: object = spent()
    delta: dict[str, float] = changes(before, after_knowledge)
    ps.close(context)
    evidence: dict = {'surface': 'server resource pack (client without the Adapt mod)', 'packLoaded': loaded, 'menuTitle': menu.get('title'),
                      'masterwork': 'by /adapt masterwork (the native half drives the Masterwork click)', 'pagesTurned': pages,
                      'card': {key: card.get(key) for key in ('index', 'name', 'item', 'model')},
                      'cardAfter': {key: after_card.get(key) for key in ('index', 'name', 'item', 'model')}, 'confirmAsked': asked,
                      'knowledgeBefore': before, 'knowledgeChange': delta, 'commands': rcon.history[-20:],
                      'control': control('the pack Mastery click (the same card and knowledge before it)',
                                         {'card': [after_card.get('name'), after_card.get('model')], 'knowledge': after_knowledge},
                                         {'card': [card.get('name'), card.get('model')], 'knowledge': before})}
    spent_values: list[float] = [value for value in delta.values() if value < 0]
    if isinstance(before, dict) and 'unreadable' not in before:
        if spent_values != [-20.0]:
            return outcome('fail', error='the pack Mastery click did not spend 20 knowledge once', **evidence)
    elif (after_card.get('name'), after_card.get('model')) == (card.get('name'), card.get('model')):
        return outcome('fail', error='the pack Mastery card did not change after the click and knowledge could not be read', **evidence)
    return outcome('pass', **evidence)
