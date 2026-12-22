"""Ceremony and Mastery takes: the registered skills and Mastery ids and the commands a ceremony take runs.

The entries in scenarios/ceremonies/*.json and scenarios/masteries/*.json are written by hand. A level-up entry stages
the skill a little XP under the rank (`levelUp`) so the actor's own action crosses it on camera; a Masterwork entry
confirms the real Masterwork in the skills menu; a Mastery entry opens with the unlock gesture replayed by
`adaptqa demo flourish` when its `flourish` field says why, then uses the Mastery once on a real target.
"""
from __future__ import annotations

import re

FLOURISH_REPLY: re.Pattern[str] = re.compile(r'^ADAPT_QA FLOURISH adapt:(\S+) (\S+)$')

SKILLS: tuple[str, ...] = ('agility', 'architect', 'axes', 'blocking', 'brewing', 'chronos', 'crafting', 'discovery', 'enchanting',
                           'excavation', 'golemancy', 'herbalism', 'hunter', 'kinetics', 'nether', 'pickaxe', 'ranged', 'rift', 'seaborne',
                           'stealth', 'swords', 'taming', 'tragoul', 'unarmed')

# Registered Mastery ids, the argument `flourish ... mastery` and `proof mastery` take. Pickaxe registers them as pickaxes/.
MASTERY_GROUPS: dict[str, tuple[str, ...]] = {
    'agility': ('agility/freerunner', 'agility/long_stride', 'agility/momentum_line'),
    'architect': ('architect/high_steel', 'architect/site_stores'),
    'axes': ('axes/armor_breaker', 'axes/hurler', 'axes/ironbark', 'axes/woodsman'),
    'blocking': ('blocking/armorer', 'blocking/shield_line', 'blocking/shieldsmith', 'blocking/turnabout'),
    'brewing': ('brewing/poisoners_rack', 'brewing/tonic_rack'),
    'chronos': ('chronos/backstep', 'chronos/borrowed_hours', 'chronos/still_point'),
    'crafting': ('crafting/field_kit', 'crafting/production_line'),
    'discovery': ('discovery/field_guide', 'discovery/long_road', 'discovery/scholar', 'discovery/survivor'),
    'enchanting': ('enchanting/grinders_art', 'enchanting/soulwright'),
    'excavation': ('excavation/dowser', 'excavation/earthshaper', 'excavation/gravediggers_lot', 'excavation/groundbreaker'),
    'golemancy': ('golemancy/wardens',),
    'herbalism': ('herbalism/field_hand', 'herbalism/foragers_table', 'herbalism/tended_ground'),
    'hunter': ('hunter/cornered', 'hunter/stalker', 'hunter/trophy_hunter'),
    'kinetics': ('kinetics/charger', 'kinetics/pikeman', 'kinetics/skyfall'),
    'nether': ('nether/fireproof', 'nether/witherbound'),
    'pickaxe': ('pickaxes/borer', 'pickaxes/ore_reader', 'pickaxes/veinbreaker'),
    'ranged': ('ranged/hobbling_shots', 'ranged/long_draw', 'ranged/skirmisher', 'ranged/trickshot'),
    'rift': ('rift/blinkstrider', 'rift/last_door'),
    'seaborne': ('seaborne/deepdiver', 'seaborne/stormlord', 'seaborne/tideguard'),
    'stealth': ('stealth/knife_work', 'stealth/nightcloak', 'stealth/second_self'),
    'swords': ('swords/bladedance', 'swords/single_combat', 'swords/venomed_edge'),
    'taming': ('taming/oathbound', 'taming/pack_strength', 'taming/whistle_call'),
    'tragoul': ('tragoul/blood_reserve', 'tragoul/bonecaller', 'tragoul/charnel', 'tragoul/hexed_hide'),
    'unarmed': ('unarmed/heavy_hands', 'unarmed/rushdown', 'unarmed/wrestler'),
}


def flourish(skill: str, group: str) -> str:
    """The fixture command that replays a Mastery's unlock gesture on the actor."""
    if group not in MASTERY_GROUPS.get(skill, ()):
        raise ValueError(f'{group} is not a Mastery of {skill}')
    return f'adaptqa demo flourish {{actor}} {skill} mastery {group}'


def flourish_ok(reply: str, skill: str, event: str) -> bool:
    found: re.Match[str] | None = FLOURISH_REPLY.match(reply.strip())
    return found is not None and found.group(1) == skill and found.group(2) == event


def mastery_grant(group: str) -> str:
    return f'adaptqa proof mastery {{actor}} {group} grant ms'


def mastery_reset(group: str) -> str:
    return f'adaptqa proof mastery {{actor}} {group} reset rs'


def control_grants(body: dict) -> list[str]:
    """The grants of a Mastery entry for its control take: everything but the Mastery itself. The reset line stays, so a
    Mastery left over from an earlier take is gone too."""
    grants: list[str] = [str(grant) for grant in body.get('grants', [])]
    granted: list[str] = [grant for grant in grants if re.match(r'^adaptqa proof mastery \{actor\} \S+ grant ', grant)]
    if len(granted) != 1:
        raise ValueError('A Mastery entry grants exactly one Mastery, found ' + str(len(granted)))
    return [grant for grant in grants if grant != granted[0]]
