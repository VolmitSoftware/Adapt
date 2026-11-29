"""Builds mutation scenarios from per-skill block fragments, the way the engine builds mutated adaptations from blocks.

A slot's blocks come from the registry export (`:core:exportDemoMutations`, `core/build/demo-manifest/mutation-slots.jsonl`).
Each skill keeps one fragment file, `scenarios/fragments/<skill>.json`, with up to six fragments, one per block slot:

    trigger       {"set", "pre", "prelude", "beats" (with {"verb": "mark", "name": "trigger"} at the trigger), "target": "mob"|"block"|"none"}
    strike_fight  {"pre", "assert"}   proof the strike landed on the mob the trigger hit
    strike_work   {"pre", "assert"}   proof the strike worked on the block or place of the trigger
    boon          {"pre", "assert"}   proof the boon was granted to the player
    fuel          {"pre", "assert"}   what the fuel costs is put in place by pre; its assert proves it was paid
    state         {"pre", "prelude", "beats"}   brings the player into the state before the trigger or the boon check

Composition per recipe: Graft and Echo run the trigger skill's trigger with the strike skill's strike; Convergence enters
the partner's state, then runs the lead's trigger with both strikes; Barter puts the fuel in place, performs the pair's
gesture (marked as the trigger) and checks the boon and the fuel; Attunement enters the lead's state and checks the
partner's boon (Attunement has no cooldown, so its proof is the boon alone). Every recipe but Attunement also asserts
the adaptation's cooldown stamp changed. A slot a signature claims needs a hand scenario in
`scenarios/signatures/<Signature class>.json`, where `{adaptation}` stands for the slot's adaptation id (one file serves
both lead orders of a signature that is the same either leading).
"""
import functools
import json
from pathlib import Path

ROOT: Path = Path(__file__).resolve().parents[4]
SCENARIOS: Path = Path(__file__).resolve().parent / 'scenarios'
SLOTS: Path = ROOT / 'core' / 'build' / 'demo-manifest' / 'mutation-slots.jsonl'
LEVEL: int = 3
SKILL_LEVEL: int = 30
GESTURES: dict[str, list[dict]] = {
    'sneak_swap': [{'verb': 'press', 'hold': ['sneak'], 'ticks': 12}, {'verb': 'wait', 'ticks': 4}, {'verb': 'mark', 'name': 'trigger'},
                   {'verb': 'click', 'key': 'swapHands'}, {'verb': 'wait', 'ticks': 10}],
    'double_sneak': [{'verb': 'tap', 'key': 'sneak', 'ticks': 1}, {'verb': 'mark', 'name': 'trigger'},
                     {'verb': 'tap', 'key': 'sneak', 'ticks': 1}, {'verb': 'wait', 'ticks': 10}],
    'sneak_left_click': [{'verb': 'press', 'hold': ['sneak'], 'ticks': 12}, {'verb': 'wait', 'ticks': 4}, {'verb': 'mark', 'name': 'trigger'},
                         {'verb': 'click', 'key': 'attack'}, {'verb': 'wait', 'ticks': 10}],
    'sneak_scroll': [{'verb': 'press', 'hold': ['sneak'], 'ticks': 12}, {'verb': 'wait', 'ticks': 4}, {'verb': 'mark', 'name': 'trigger'},
                     {'verb': 'slot', 'index': 1}, {'verb': 'wait', 'ticks': 10}],
}
SETTLE: list[dict] = [{'verb': 'wait', 'ticks': 50}]


class Gap(ValueError):
    """Why a slot cannot be composed yet."""


@functools.cache
def slots() -> dict[str, dict]:
    if not SLOTS.is_file():
        raise Gap('run :core:exportDemoMutations first; ' + str(SLOTS) + ' is missing')
    return {row['adaptation']: row for row in map(json.loads, SLOTS.read_text().splitlines()) if row}


def fragments(skill: str) -> dict:
    path: Path = SCENARIOS / 'fragments' / (skill + '.json')
    return json.loads(path.read_text()) if path.is_file() else {}


def fragment(block: str) -> dict:
    """The fragment of a block id such as adapt:axes/block/strike_fight."""
    skill, slot = block.split(':', 1)[1].split('/block/')
    found: object = fragments(skill).get(slot)
    if not isinstance(found, dict):
        raise Gap('no ' + slot + ' fragment for ' + skill)
    if isinstance(found.get('gap'), str):
        raise Gap(skill + ' ' + slot + ': ' + found['gap'])
    return found


def blocks_of(slot: dict, kind: str) -> list[str]:
    return [block for block in slot['blocks'] if block.endswith('/block/' + kind) or (kind == 'strike' and '/block/strike_' in block)]


def strike_blocks(slot: dict, trigger: dict) -> list[str]:
    strikes: list[str] = blocks_of(slot, 'strike')
    form: str = slot['form']
    if form == 'either':
        form = 'fight' if trigger.get('target') == 'mob' else 'work'
    wanted: list[str] = [block for block in strikes if block.endswith('strike_' + form)]
    return wanted or strikes


def held(slot: dict) -> str:
    """The id a player learns and fires: a Signature is never held itself, it replaces the mutated adaptation whose id
    lacks the `signature/` segment."""
    return slot['adaptation'].replace('/signature/', '/')


def grants(slot: dict) -> list[str]:
    lead: str = slot['lead']
    partner: str = slot['partner']
    return ['adapt mutation-reset player={actor}', 'adaptqa demo cooldown-reset {actor}', 'adapt claim-skill ' + lead + ' ' + str(SKILL_LEVEL) + ' player={actor}',
            'adapt claim-skill ' + partner + ' ' + str(SKILL_LEVEL) + ' player={actor}', 'adaptqa demo mutate {actor} ' + lead + ' ' + partner,
            'adaptqa demo learn {actor} ' + held(slot) + ' ' + str(LEVEL)]


def fired(slot: dict) -> list[dict]:
    if slot['recipe'] == 'attunement':
        return []
    return [{'probe': 'fired', 'adaptation': held(slot), 'op': 'changed', 'text': 'the ' + slot['name'] + ' fires'}]


def body(set_name: str, slot: dict, parts: list[dict], beats: list[dict], asserts: list[dict]) -> dict:
    pre: list[str] = [command for part in parts for command in part.get('pre', [])]
    prelude: list[dict] = [beat for part in parts for beat in part.get('prelude', [])]
    return {'set': set_name, 'level': LEVEL, 'claim': False, 'grants': grants(slot), 'pre': pre, 'prelude': prelude,
            'beats': beats + SETTLE, 'expect': {'visual': slot['name']}, 'maxTicks': 600, 'assert': fired(slot) + asserts}


def compose_slot(slot: dict) -> dict:
    recipe: str = slot['recipe']
    if slot.get('signature'):
        path: Path = SCENARIOS / 'signatures' / (slot['signature'] + '.json')
        if not path.is_file():
            raise Gap('signature ' + slot['signature'] + ' needs a hand scenario')
        hand: dict = json.loads(path.read_text().replace('{adaptation}', held(slot)))
        return dict(hand, claim=False, grants=grants(slot))
    if recipe in ('graft', 'echo', 'convergence'):
        trigger: dict = fragment(blocks_of(slot, 'trigger')[0])
        strikes: list[dict] = [fragment(block) for block in strike_blocks(slot, trigger)]
        states: list[dict] = [fragment(block) for block in blocks_of(slot, 'state')]
        state_beats: list[dict] = [beat for state in states for beat in state.get('beats', [])]
        strike_beats: list[dict] = [beat for strike in strikes for beat in strike.get('beats', [])]
        return body(str(trigger.get('set', 'arena')), slot, states + [trigger] + strikes, state_beats + list(trigger['beats']) + strike_beats,
                    [item for strike in strikes for item in strike.get('assert', [])])
    if recipe == 'barter':
        gesture: str | None = slot.get('gesture')
        if not gesture:
            raise Gap('the pair reserves every gesture, so it has no Barter')
        fuels: list[dict] = [fragment(block) for block in blocks_of(slot, 'fuel')]
        boons: list[dict] = [fragment(block) for block in blocks_of(slot, 'boon')]
        set_name: str = str(next((part['set'] for part in fuels + boons if 'set' in part), 'arena'))
        return body(set_name, slot, fuels + boons, [{'verb': 'wait', 'ticks': 10}] + GESTURES[gesture],
                    [item for part in boons + fuels for item in part.get('assert', [])])
    if recipe == 'attunement':
        states = [fragment(block) for block in blocks_of(slot, 'state')]
        boons = [fragment(block) for block in blocks_of(slot, 'boon')]
        set_name = str(next((part['set'] for part in states + boons if 'set' in part), 'arena'))
        beats: list[dict] = [beat for state in states for beat in state.get('beats', [])]
        boon_asserts: list[dict] = [item for boon in boons for item in boon.get('assert', [])]
        if not boon_asserts:
            raise Gap('no probe shows the ' + ', '.join(block.split(':', 1)[1].split('/block/')[0] for block in blocks_of(slot, 'boon')) + ' boon')
        return body(set_name, slot, states + boons, beats + [{'verb': 'wait', 'ticks': 30}, {'verb': 'mark', 'name': 'trigger'}], boon_asserts)
    raise Gap('unknown recipe ' + recipe)


def compose(adaptation: str) -> dict:
    """The scenario body of one mutated adaptation; raises Gap with the reason when it cannot be built yet."""
    slot: dict | None = slots().get(adaptation)
    if slot is None:
        raise Gap('no slot ' + adaptation + ' in ' + str(SLOTS))
    return compose_slot(slot)


def gap(adaptation: str) -> str:
    try:
        compose(adaptation)
    except Gap as missing:
        return str(missing)
    return ''


TRIALS: Path = Path.home() / 'Desktop' / 'Adapt' / 'demo-videos' / 'ledger' / 'fragment-trials.json'


def parts(adaptation: str) -> list[str]:
    """The fragments (`skill/slot`) or signature (`sig:<Class>`) a mutated adaptation's scenario is built from."""
    slot: dict = slots()[adaptation]
    if slot.get('signature'):
        return ['sig:' + str(slot['signature'])]
    return [block.split(':', 1)[1].replace('/block/', '/') for block in slot['blocks']]


def tried() -> set[str]:
    return set(json.loads(TRIALS.read_text())) if TRIALS.is_file() else set()


def untried(adaptation: str) -> list[str]:
    """The parts of a mutated adaptation that have not passed a live trial yet."""
    done: set[str] = tried()
    return [part for part in parts(adaptation) if part not in done]


def mark_tried(adaptations: list[str]) -> None:
    """Records every part of these adaptations as tried live, after a trial of a row built from them passed."""
    done: set[str] = tried() | {part for adaptation in adaptations for part in parts(adaptation)}
    TRIALS.write_text(json.dumps(sorted(done), indent=1) + '\n')
