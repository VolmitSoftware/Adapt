"""Real-client cases for mutation abilities whose input the mineflayer bot cannot send.

- interaction: a right click on a golem node's Interaction hitbox. mineflayer sizes interaction entities 0x0 from
  minecraft-data and never reads their width/height metadata, so its ray passes through the 0.6 x 0.6 hitbox to the block
  behind it.
- sneakUse: a right click on a mob while sneaking. mineflayer's activateEntity writes use_entity with sneaking false, and
  the server applies that flag before PlayerInteractEntityEvent, so every isSneaking() gate sees a standing player.

The scenario row marks the click beat with "input": "<name>". The bot lane leaves a row with an input it cannot play to
this lane (ledger-beats.mjs realClientReasons); the real client ignores the field and clicks as usual. Each case plays the
row twice on the hidden client, the control first (the ability's learn grant dropped, as ledger-cases-mutation.mjs
does), reads the crosshair target and held keys right before the marked click in both runs, and compares the row's own
effect asserts between the two runs.
"""
from __future__ import annotations

import json
import re
from dataclasses import dataclass

import proof_bridge as pb
from proof_cases import CaseContext, TakeStudio, blocked, control, outcome, plain, safe_tree, scenario_body, studio_gui, tree_summary, without_iris

INTERACTION: str = 'entity.minecraft.interaction'


@dataclass(frozen=True)
class Input:
    name: str
    target: str
    sneaking: bool


def node(target: str = INTERACTION) -> Input:
    return Input('interaction', target, False)


def sneak_use(target: str) -> Input:
    return Input('sneakUse', target, True)


CASES: dict[str, Input] = {
    'adapt:mutated/golemancy/adapt/crafting/signature/first': node(),
    'adapt:mutated/golemancy/adapt/discovery/signature/second': node(),
    'adapt:mutated/golemancy/adapt/hunter/signature/second': node(),
    'adapt:mutated/golemancy/adapt/excavation/signature/first': node(),
    'adapt:mutated/golemancy/adapt/nether/signature/second': node(),
    'adapt:mutated/golemancy/adapt/pickaxe/signature/first': node(),
    'adapt:mutated/golemancy/adapt/pickaxe/signature/second': node(),
    'adapt:mutated/golemancy/adapt/pickaxe/signature/third': node(),
    'adapt:mutated/golemancy/adapt/rift/signature/first': node(),
    'adapt:mutated/golemancy/adapt/architect/signature/second': sneak_use('entity.minecraft.iron_golem'),
    'adapt:mutated/golemancy/adapt/brewing/signature/third': sneak_use('entity.minecraft.snow_golem'),
    'adapt:mutated/rift/adapt/taming/signature/second': sneak_use('entity.minecraft.wolf'),
}


def learn_id(identifier: str) -> str:
    """adapt:mutated/<lead>/adapt/<partner>/signature/<slot> learns as adapt:mutated/<lead>/adapt/<partner>/<slot>."""
    return identifier.replace('/signature/', '/')


def without_learn(body: dict, learned: str) -> tuple[dict, int]:
    """The row with the ability's learn grant dropped (ledger-beats.mjs withLearnLevel at level 0) and how many it dropped."""
    pattern: re.Pattern[str] = re.compile('^adaptqa demo learn \\{actor\\} ' + re.escape(learned) + ' \\d+$')
    grants: list[str] = [grant for grant in body.get('grants', []) if not pattern.match(grant)]
    return dict(body, grants=grants), len(body.get('grants', [])) - len(grants)


def marked(body: dict, name: str) -> list[tuple[str, int]]:
    """Every (section, index) of a click beat that names the input."""
    return [(section, index) for section in ('prelude', 'beats') for index, beat in enumerate(body.get(section, []))
            if isinstance(beat, dict) and beat.get('verb') == 'click' and beat.get('input') == name]


def gesture(ctx: CaseContext) -> dict:
    """What the client aims at and which keys it holds, read right before the marked click."""
    player: dict = ctx.adapter.raw().get('player') or {}
    target: dict = player.get('target') or {}
    held: list[str] = [str(key) for key in player.get('held') or []]
    return {'target': target.get('entity') or target.get('block') or target.get('type'), 'targetType': target.get('type'),
            'held': held, 'sneaking': 'sneak' in held}


def gesture_problem(spec: Input, seen: dict | None) -> str:
    if seen is None:
        return 'the marked ' + spec.name + ' click was never reached'
    if seen['target'] != spec.target:
        return 'the crosshair was on ' + str(seen['target']) + ', not ' + spec.target + ', at the marked ' + spec.name + ' click'
    if seen['sneaking'] != spec.sneaking:
        return 'sneak was ' + ('held' if seen['sneaking'] else 'not held') + ' at the marked ' + spec.name + ' click'
    return ''


def take(ctx: CaseContext, identifier: str, body: dict, spec: Input, where: tuple[str, int], label: str) -> dict:
    """One run of the row on the hidden client: the take of proof_cases.scenario_take with the gesture read before the
    marked click. Returns the asserts read before and after, the verdict and the gesture."""
    import assertions
    import beats
    import footage
    import record_phase
    built = footage.scenario_entry(identifier, dict(without_iris(body), claim=False))
    record_phase.prepare_take(TakeStudio(ctx), built, '')
    restore: int = studio_gui(ctx)
    seen: dict | None = None
    try:
        wait = pb.wait_ticks_factory(ctx.adapter)
        context = beats.BeatContext(bridge=ctx.adapter, rcon=ctx.rcon, actor=ctx.actor, origin=ctx.stage.origin, wait_ticks=wait,
                                    events_since=lambda tick: [], opponent='', opponent_bridge=None)
        if ctx.session.state().get('screen') is not None:
            ctx.session.op('close-screen')
        wait(record_phase.PRE_SETTLE_TICKS)
        ctx.adapter.command('look', yaw=record_phase.NUDGE_YAW, pitch=record_phase.NUDGE_PITCH)
        wait(record_phase.NUDGE_TICKS)
        section, index = where

        def steps(name: str, items: list[dict]) -> None:
            nonlocal seen
            if name != section:
                beats.run_steps(items, context)
                return
            beats.run_steps(items[:index], context)
            seen = gesture(ctx)
            beats.run_steps(items[index:], context)

        steps('prelude', built.prelude)
        before: list[object] = assertions.capture(built.assertions, ctx.rcon, ctx.adapter, ctx.actor, label + '-before')
        ctx.adapter.command('clear-events')
        wait(record_phase.SETTLE_TICKS)
        try:
            steps('beats', built.beats)
        finally:
            ctx.adapter.command('release')
        wait(record_phase.SETTLE_TICKS)
        after: list[object] = assertions.capture(built.assertions, ctx.rcon, ctx.adapter, ctx.actor, label + '-after')
    finally:
        ctx.session.op('gui-scale', scale=restore)
    verdict = assertions.judge(built.assertions, before, after)
    checks: list[dict] = [{'text': item['text'], 'probe': item['probe'], 'op': item.get('op'), 'expected': item.get('value'),
                           'before': plain(start), 'after': plain(end), 'verdict': line}
                          for item, start, end, line in zip(built.assertions, before, after, verdict.lines)]
    return {'ok': verdict.ok, 'checks': checks, 'gesture': seen, 'gestureProblem': gesture_problem(spec, seen)}


def effects(run: dict) -> list[dict]:
    return [check for check in run.get('checks', []) if check['probe'] != 'fired']


def measured(learned: dict, without: dict) -> dict:
    """evidence.control: the first effect assert that holds with the ability and reads differently without it, else the
    first effect assert (ledger-cases-mutation.mjs controlEvidence). setupOk: both runs reached the marked click with the
    crosshair on the expected target and the expected keys held."""
    pairs: list[tuple[dict, dict]] = list(zip(effects(learned), effects(without)))
    chosen: tuple[dict, dict] | None = next((pair for pair in pairs if pair[0]['verdict'].startswith('PASS ')
                                             and json.dumps(pair[0]['after'], sort_keys=True) != json.dumps(pair[1]['after'], sort_keys=True)),
                                            pairs[0] if pairs else None)
    setup_ok: bool = not learned.get('gestureProblem') and not without.get('gestureProblem')
    if chosen is None:
        return control('the ability (its learn grant dropped)', None, None, 'no effect assert', setup_ok)
    return control('the ability (its learn grant dropped)', chosen[0]['after'], chosen[1]['after'], chosen[0]['text'], setup_ok)


def run(ctx: CaseContext, entry: dict) -> dict:
    identifier: str = entry['id']
    spec: Input = CASES[identifier]
    spec_ref: str = entry.get('existing_scenario') or ''
    name, body = scenario_body(spec_ref)
    if body is None:
        return blocked('scenario ' + spec_ref + ' does not exist')
    if body.get('draft'):
        return blocked('scenario ' + spec_ref + ' is a draft')
    places: list[tuple[str, int]] = marked(body, spec.name)
    if len(places) != 1:
        return outcome('fail', error=f'scenario {spec_ref} marks {len(places)} click beats with input {spec.name}; the case needs exactly one')
    ability: str = learn_id(identifier)
    control_body, dropped = without_learn(body, ability)
    if dropped != 1:
        return outcome('fail', error=f'scenario {spec_ref} has {dropped} "adaptqa demo learn {{actor}} {ability} N" grants; the control drops exactly one')
    base: dict = {'scenario': spec_ref, 'take': name, 'input': spec.name, 'expectedTarget': spec.target, 'marked': list(places[0]),
                  'surface': 'native'}
    # the control runs first: an ability's scheduled effects outlive its run and would otherwise play on into the control
    try:
        without: dict = take(ctx, identifier, control_body, spec, places[0], 'proof-control')
    except (AssertionError, RuntimeError, TimeoutError) as failure:
        without = {'ok': False, 'checks': [], 'gesture': None, 'gestureProblem': 'control setup failed: ' + f'{type(failure).__name__}: {failure}'[:600]}
    finally:
        ctx.adapter.command('release')
    learned: dict = take(ctx, identifier, body, spec, places[0], 'proof-ability')
    evidence: dict = {**base, 'control': measured(learned, without), 'learned': learned, 'controlRun': without,
                      'ui': tree_summary(safe_tree(ctx)), 'commands': ctx.rcon.history[-40:], 'ops': ctx.adapter.log[-60:]}
    if learned['gestureProblem']:
        return outcome('fail', reason='learned run: ' + learned['gestureProblem'], **evidence)
    if not learned['ok']:
        failing: list[str] = [check['verdict'] for check in learned['checks'] if not check['verdict'].startswith('PASS ')]
        return outcome('fail', reason='with the ability: ' + '; '.join(failing), **evidence)
    if effects(without) and all(check['verdict'].startswith('PASS ') for check in effects(without)):
        return outcome('fail', reason='the control without the ability passes every effect assert too', **evidence)
    return outcome('pass', **evidence)
