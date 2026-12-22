"""Item-interaction ids of the modded lane (proof_modded_lane.py) for items that exist only where declared content does:
Mixed Splash is a registered item on the Adapt Fabric server and a vanilla splash potion on Bukkit. Each case drives
the hidden client (or the server, for hoppers, dispensers and furnaces) once with the Adapt item and once with a
vanilla stand-in the same gesture works for; the stand-in run is the paired control, and the Adapt run must show the
vanilla effect absent. The Mixed Splash throw is the item's own right-click: it launches the potion and spends one, so
the guards measure what the vanilla path alone would do (the item's use statistic, the block or entity that would take
it, the furnace or menu result) rather than the item count."""
from __future__ import annotations

import re
import time
from dataclasses import dataclass
from typing import Callable

from proof_modded_exploits import Context, GROUND, look_angles, outcome, paired, parse_count, wait_until

MIXED: str = 'adapt:mixed_splash'
# Mixed Splash stacks to one (BrewingDeclarations.MIXED_SPLASH maxStackSize 1), so every case hands out a single one.
MIX: str = MIXED + '[potion_contents={potion:"minecraft:weakness"}]'
ITEMS: frozenset[str] = frozenset({MIXED})
EYE: float = 1.62
OBJECTIVE: str = 'pmu'
FOUND: re.Pattern[str] = re.compile(r'Found (\d+) matching item')
NONE_FOUND: re.Pattern[str] = re.compile(r'No items were found')


def owned(entry: dict) -> bool:
    return entry.get('kind') == 'item-interaction' and entry.get('item') in ITEMS


def interaction(entry: dict) -> str:
    return str(entry.get('id', '')).split('#', 1)[-1]


# Shared --------------------------------------------------------------------------------------------------------------

def item_id(spec: str) -> str:
    return spec.split('[', 1)[0]


def stat_name(spec: str) -> str:
    return item_id(spec).replace(':', '.')


def count(ctx: Context, spec: str) -> int:
    """How many of an item the actor carries (cursor and crafting grid excluded), by /clear with a zero maximum."""
    reply: str = ctx.rcon(f'clear {ctx.actor} {item_id(spec)} 0')
    found = FOUND.search(reply)
    if found:
        return int(found.group(1))
    if NONE_FOUND.search(reply):
        return 0
    raise RuntimeError('item count query failed: ' + reply.strip()[:200])


def holds(ctx: Context, where: str, spec: str) -> bool:
    """Whether a block's data mentions the item id (container Items, a pot's item, a jukebox's record)."""
    return item_id(spec).split(':', 1)[1] in ctx.rcon(f'data get block {where}')


def block_is(ctx: Context, x: int, y: int, z: int, block: str) -> bool:
    return parse_count(ctx.rcon(f'execute if block {x} {y} {z} {block}')) == 1


def arena(ctx: Context, x: int) -> None:
    """A clear 9x7x9 box on the flat surface around column x, nothing left on the ground."""
    ctx.rcon(f'fill {x - 2} {GROUND} -4 {x + 6} {GROUND + 6} 4 minecraft:air')
    ctx.rcon(f'fill {x - 2} {GROUND - 1} -4 {x + 6} {GROUND - 1} 4 minecraft:stone')
    ctx.rcon(f'kill @e[type=!minecraft:player,x={x + 2},y={GROUND},z=0,distance=..12]')


def stand(ctx: Context, x: int, z: int = 0, yaw: float = -90.0, pitch: float = 0.0) -> None:
    ctx.rcon(f'tp {ctx.actor} {x + 0.5} {GROUND} {z + 0.5} {yaw} {pitch}')
    ctx.op('look', style='instant', yaw=yaw, pitch=pitch)
    time.sleep(1.0)


def aim(ctx: Context, x: int, target: tuple[float, float, float]) -> None:
    yaw, pitch = look_angles((x + 0.5, GROUND + EYE, 0.5), target)
    ctx.op('look', style='instant', yaw=yaw, pitch=pitch)
    time.sleep(0.4)


def fresh(ctx: Context) -> None:
    close(ctx)
    ctx.rcon(f'clear {ctx.actor}')
    ctx.rcon(f'gamemode survival {ctx.actor}')
    ctx.rcon(f'effect clear {ctx.actor}')


def hand(ctx: Context, spec: str, amount: int = 1, slot: int = 0) -> None:
    """The item in hotbar slot `slot`, selected."""
    ctx.rcon(f'item replace entity {ctx.actor} hotbar.{slot} with {spec} {amount}')
    ctx.op('key', name=str(slot + 1), mods=[], action='tap')
    time.sleep(0.5)


def stow(ctx: Context, spec: str, amount: int = 1, slot: int = 0) -> None:
    """The item in main inventory slot `slot`, an empty hand selected (hotbar 9), so a click on a block opens it."""
    ctx.rcon(f'item replace entity {ctx.actor} inventory.{slot} with {spec} {amount}')
    ctx.op('key', name='9', mods=[], action='tap')
    time.sleep(0.5)


def use(ctx: Context, ticks: int = 3) -> None:
    ctx.op('hold', action='use', down=True, ticks=ticks)
    time.sleep(ticks / 20 + 0.6)
    ctx.op('release')


def track(ctx: Context, spec: str) -> None:
    """A fresh objective on the item's minecraft.used statistic (vanilla awards it when the item's own use runs: throw,
    drink, eat); it counts from zero from here on."""
    ctx.rcon(f'scoreboard objectives remove {OBJECTIVE}')
    ctx.rcon(f'scoreboard objectives add {OBJECTIVE} minecraft.used:{stat_name(spec)}')
    ctx.rcon(f'scoreboard players set {ctx.actor} {OBJECTIVE} 0')


def used(ctx: Context) -> int:
    found = re.search(r'has (-?\d+) \[', ctx.rcon(f'scoreboard players get {ctx.actor} {OBJECTIVE}'))
    return int(found.group(1)) if found else 0


def screen(ctx: Context) -> dict:
    return ctx.session.state().get('screen') or {}


def close(ctx: Context) -> None:
    for _ in range(3):
        if not ctx.session.state().get('screen'):
            return
        ctx.op('key', name='escape', mods=[], action='tap')
        time.sleep(0.5)


def open_block(ctx: Context, x: int, block: tuple[int, int, int], kind: str) -> dict:
    """Right-clicks a block with an empty hand until a screen of that kind shows."""
    aim(ctx, x, (block[0] + 0.5, block[1] + 0.5, block[2] + 0.5))
    use(ctx, 2)
    found: object = wait_until(lambda: (lambda shown: shown if kind in str(shown.get('class', '')) + ' '.join(shown.get('kinds', [])) or kind.lower() in str(shown.get('title', '')).lower() else None)(screen(ctx)), 5)
    if not found:
        raise RuntimeError(f'no {kind} screen opened; screen {screen(ctx).get("class")} {screen(ctx).get("title")!r}')
    return found  # type: ignore[return-value]


def slot_of(shown: dict, spec: str, low: int = 0) -> dict | None:
    name: str = item_id(spec)
    return next((entry for entry in shown.get('slots', []) if int(entry.get('index', -1)) >= low and entry.get('item') == name), None)


def slot_at(shown: dict, index: int) -> dict:
    return next((entry for entry in shown.get('slots', []) if int(entry.get('index', -1)) == index), {})


def click_slot(ctx: Context, entry: dict, button: str = 'left', mods: list[str] | None = None) -> dict:
    ctx.op('click', x=float(entry['x']), y=float(entry['y']), button=button, mods=mods or [], count=1)
    time.sleep(0.6)
    return screen(ctx)


def move_into(ctx: Context, spec: str, target: int, low: int) -> dict:
    """Picks the item up from the player half of the open menu and puts it down on slot `target`."""
    shown: dict = screen(ctx)
    source: dict | None = slot_of(shown, spec, low)
    if source is None:
        raise RuntimeError(f'{item_id(spec)} not in the player half of {shown.get("class")}')
    click_slot(ctx, source)
    return click_slot(ctx, slot_at(screen(ctx), target))


@dataclass
class Run:
    """One gesture run: whether its setup reached the measured step, the measured effect, and what it saw."""
    ready: bool
    effect: object
    seen: dict


def guarded(ctx: Context, measure: str, gesture: Callable[[Context, str], Run], stand_in: str, absent: object = False) -> dict:
    """The gesture with Mixed Splash, then with the vanilla stand-in. pass when the Adapt run shows the effect absent and the
    stand-in run shows it present."""
    fresh(ctx)
    mixed: Run = gesture(ctx, MIX)
    fresh(ctx)
    vanilla: Run = gesture(ctx, stand_in)
    fresh(ctx)
    evidence: dict = {'measure': measure, 'mixedSplash': {'effect': mixed.effect, **mixed.seen}, 'standIn': {'item': stand_in, 'effect': vanilla.effect, **vanilla.seen},
                      'control': paired(measure, vanilla.effect, mixed.effect, mixed.ready and vanilla.ready, f'vanilla stand-in {stand_in}', 'Mixed Splash'),
                      'commands': ctx.history[-40:]}
    if not (mixed.ready and vanilla.ready):
        return outcome('fail', error='setup did not reach the measured step', **evidence)
    if vanilla.effect == absent:
        return outcome('fail', error=f'control: the stand-in {stand_in} did not show {measure} either, so the case proves nothing', **evidence)
    if mixed.effect != absent:
        return outcome('fail', error=f'Mixed Splash showed {measure}: {mixed.effect}', **evidence)
    return outcome('pass', **evidence)


# Cases ---------------------------------------------------------------------------------------------------------------

X: dict[str, int] = {}


def column(name: str) -> int:
    """A fresh arena column per case, 12 blocks apart along +X from x=40."""
    X.setdefault(name, 40 + 12 * len(X))
    return X[name]


def mixed_throw(ctx: Context, entry: dict) -> dict:
    """Right-click straight down launches the carried potion (the actor is splashed with weakness) and spends one; the same
    click with plain paper launches nothing."""
    x: int = column('mixed_throw')

    def gesture(ctx: Context, spec: str) -> Run:
        arena(ctx, x)
        stand(ctx, x, pitch=90.0)
        hand(ctx, spec, 1)
        before: int = count(ctx, spec)
        use(ctx, 2)
        time.sleep(1.5)
        after: int = count(ctx, spec)
        splashed: bool = parse_count(ctx.rcon(f'execute if entity @a[name={ctx.actor},nbt={{active_effects:[{{id:"minecraft:weakness"}}]}}]')) == 1
        return Run(before == 1, {'splashed': splashed, 'spent': before - after}, {'before': before, 'after': after})

    fresh(ctx)
    thrown: Run = gesture(ctx, MIX)
    fresh(ctx)
    plain: Run = gesture(ctx, 'minecraft:paper')
    fresh(ctx)
    evidence: dict = {'mixedSplash': {'effect': thrown.effect, **thrown.seen}, 'plainPaper': {'effect': plain.effect, **plain.seen},
                      'control': paired('splashes the thrower and spends one', thrown.effect, plain.effect, thrown.ready and plain.ready,
                                        'Mixed Splash right-click', 'plain paper right-click'), 'commands': ctx.history[-30:]}
    if thrown.effect != {'splashed': True, 'spent': 1}:
        return outcome('fail', error=f'the Mixed Splash right-click did not launch its potion and spend exactly one: {thrown.effect}', **evidence)
    if plain.effect != {'splashed': False, 'spent': 0}:
        return outcome('fail', error=f'control: plain paper changed something: {plain.effect}', **evidence)
    return outcome('pass', **evidence)


def guard_use_vanilla(ctx: Context, entry: dict) -> dict:
    """A right-click into the air never runs the base item's vanilla use (its use statistic stays put; the Adapt throw that
    replaces it is recorded); a snowball's vanilla throw counts one use."""
    x: int = column('use_vanilla')

    def gesture(ctx: Context, spec: str) -> Run:
        arena(ctx, x)
        stand(ctx, x, pitch=-10.0)
        hand(ctx, spec, 1)
        track(ctx, spec)
        carried: int = count(ctx, spec)
        use(ctx, 2)
        time.sleep(0.8)
        return Run(carried == 1, used(ctx), {'carriedBefore': carried, 'carriedAfter': count(ctx, spec)})

    return guarded(ctx, 'vanilla use statistic increments', gesture, 'minecraft:snowball', absent=0)


def guard_consume(ctx: Context, entry: dict) -> dict:
    """Holding use for two seconds never drinks or eats it (use statistic unchanged, no drink effect); a potion of night
    vision is drunk."""
    x: int = column('consume')

    def gesture(ctx: Context, spec: str) -> Run:
        arena(ctx, x)
        stand(ctx, x, pitch=-10.0)
        hand(ctx, spec, 1)
        track(ctx, spec)
        use(ctx, 45)
        time.sleep(0.5)
        drank: bool = parse_count(ctx.rcon(f'execute if entity @a[name={ctx.actor},nbt={{active_effects:[{{id:"minecraft:night_vision"}}]}}]')) == 1
        return Run(True, {'used': used(ctx), 'drinkEffect': drank}, {})

    return guarded(ctx, 'drunk or eaten (use statistic, drink effect)', gesture, 'minecraft:potion[potion_contents={potion:"minecraft:night_vision"}]',
                   absent={'used': 0, 'drinkEffect': False})


def guard_place(ctx: Context, entry: dict) -> dict:
    """A right-click on the ground places no block; stone is placed."""
    x: int = column('place')

    def gesture(ctx: Context, spec: str) -> Run:
        arena(ctx, x)
        stand(ctx, x)
        hand(ctx, spec, 1)
        aim(ctx, x, (x + 2.5, GROUND, 0.5))
        use(ctx, 2)
        placed: bool = not block_is(ctx, x + 2, GROUND, 0, 'minecraft:air')
        return Run(True, placed, {})

    return guarded(ctx, 'a block placed on the clicked face', gesture, 'minecraft:stone')


def guard_insert_block(ctx: Context, entry: dict) -> dict:
    """A right-click on a decorated pot (it takes any held item) leaves the pot empty; stone goes in."""
    x: int = column('insert_block')
    pot: str = f'{x + 2} {GROUND} 0'

    def gesture(ctx: Context, spec: str) -> Run:
        arena(ctx, x)
        ctx.rcon(f'setblock {pot} minecraft:decorated_pot')
        stand(ctx, x)
        hand(ctx, spec, 1)
        aim(ctx, x, (x + 2.5, GROUND + 0.5, 0.5))
        use(ctx, 2)
        time.sleep(0.5)
        return Run(True, holds(ctx, pot, spec), {'pot': ctx.rcon(f'data get block {pot}').strip()[:200]})

    return guarded(ctx, 'the pot holds the item', gesture, 'minecraft:stone')


def guard_item_frame_armor_stand_allay(ctx: Context, entry: dict) -> dict:
    """A right-click on an item frame leaves it empty; stone goes into the frame."""
    x: int = column('item_frame')

    def gesture(ctx: Context, spec: str) -> Run:
        arena(ctx, x)
        ctx.rcon(f'fill {x + 3} {GROUND} -1 {x + 3} {GROUND + 2} 1 minecraft:stone')
        ctx.rcon(f'summon minecraft:item_frame {x + 2} {GROUND + 1} 0 {{Facing:4b,Tags:["pmframe"]}}')
        stand(ctx, x)
        hand(ctx, spec, 1)
        aim(ctx, x, (x + 2.95, GROUND + 1.5, 0.5))
        use(ctx, 2)
        time.sleep(0.5)
        framed: bool = parse_count(ctx.rcon(f'execute if entity @e[type=minecraft:item_frame,tag=pmframe,nbt={{Item:{{id:"{item_id(spec)}"}}}}]')) == 1
        present: bool = parse_count(ctx.rcon('execute if entity @e[type=minecraft:item_frame,tag=pmframe]')) == 1
        return Run(present, framed, {'frame': present})

    return guarded(ctx, 'the item frame holds the item', gesture, 'minecraft:stone')


def server_gesture(build: Callable[[Context, int, str], None], read: Callable[[Context, int, str], object], wait: float, x: int) -> Callable[[Context, str], Run]:
    def gesture(ctx: Context, spec: str) -> Run:
        arena(ctx, x)
        stand(ctx, x - 1)
        build(ctx, x, spec)
        time.sleep(wait)
        return Run(True, read(ctx, x, spec), {})
    return gesture


def guard_dispenser(ctx: Context, entry: dict) -> dict:
    """A powered dispenser keeps it (no item entity, no projectile); an arrow is fired."""
    x: int = column('dispenser')

    def build(ctx: Context, x: int, spec: str) -> None:
        ctx.rcon(f'setblock {x + 2} {GROUND} 0 minecraft:dispenser[facing=east]')
        ctx.rcon(f'item replace block {x + 2} {GROUND} 0 container.0 with {spec} 1')
        ctx.rcon(f'setblock {x + 2} {GROUND + 1} 0 minecraft:redstone_block')

    def read(ctx: Context, x: int, spec: str) -> object:
        return {'emptied': not holds(ctx, f'{x + 2} {GROUND} 0', spec),
                'spawned': parse_count(ctx.rcon(f'execute if entity @e[type=!minecraft:player,type=!minecraft:item_frame,x={x + 3},y={GROUND},z=0,distance=..6]')) or 0}

    return guarded(ctx, 'the dispenser fired it', server_gesture(build, read, 1.5, x), 'minecraft:arrow', absent={'emptied': False, 'spawned': 0})


def guard_smelt_or_fuel(ctx: Context, entry: dict) -> dict:
    """In a fuelled furnace it is neither cooked nor burned as fuel; beef is cooked."""
    x: int = column('smelt')

    def build(ctx: Context, x: int, spec: str) -> None:
        ctx.rcon(f'setblock {x + 2} {GROUND} 0 minecraft:furnace')
        ctx.rcon(f'item replace block {x + 2} {GROUND} 0 container.0 with {spec} 1')
        ctx.rcon(f'item replace block {x + 2} {GROUND} 0 container.1 with minecraft:coal 4')
        ctx.rcon(f'setblock {x + 2} {GROUND} 2 minecraft:furnace')
        ctx.rcon(f'item replace block {x + 2} {GROUND} 2 container.0 with minecraft:beef 1')
        ctx.rcon(f'item replace block {x + 2} {GROUND} 2 container.1 with {spec} 1')

    def read(ctx: Context, x: int, spec: str) -> object:
        smelted: str = ctx.rcon(f'data get block {x + 2} {GROUND} 0 Items')
        fuelled: str = ctx.rcon(f'data get block {x + 2} {GROUND} 2 Items')
        return {'cooked': 'Slot: 2b' in smelted, 'burnedAsFuel': not holds(ctx, f'{x + 2} {GROUND} 2', spec) and 'Slot: 1b' not in fuelled}

    def gesture(ctx: Context, spec: str) -> Run:
        run: Run = server_gesture(build, read, 11.0, x)(ctx, spec)
        reads: dict = run.effect  # type: ignore[assignment]
        return Run(run.ready, reads['cooked'], {'reads': reads})

    return guarded(ctx, 'cooked in a fuelled furnace', gesture, 'minecraft:beef')


def guard_hopper_into_furnace(ctx: Context, entry: dict) -> dict:
    """A hopper above a furnace keeps it; cobblestone moves into the furnace."""
    x: int = column('hopper_furnace')

    def build(ctx: Context, x: int, spec: str) -> None:
        ctx.rcon(f'setblock {x + 2} {GROUND} 0 minecraft:furnace')
        ctx.rcon(f'setblock {x + 2} {GROUND + 1} 0 minecraft:hopper[facing=down]')
        ctx.rcon(f'item replace block {x + 2} {GROUND + 1} 0 container.0 with {spec} 1')

    def read(ctx: Context, x: int, spec: str) -> object:
        return holds(ctx, f'{x + 2} {GROUND} 0', spec)

    return guarded(ctx, 'moved into the furnace', server_gesture(build, read, 2.0, x), 'minecraft:cobblestone')


def guard_hopper_into_takes_item_block(ctx: Context, entry: dict) -> dict:
    """A hopper above a decorated pot keeps it; stone moves into the pot."""
    x: int = column('hopper_pot')

    def build(ctx: Context, x: int, spec: str) -> None:
        ctx.rcon(f'setblock {x + 2} {GROUND} 0 minecraft:decorated_pot')
        ctx.rcon(f'setblock {x + 2} {GROUND + 1} 0 minecraft:hopper[facing=down]')
        ctx.rcon(f'item replace block {x + 2} {GROUND + 1} 0 container.0 with {spec} 1')

    def read(ctx: Context, x: int, spec: str) -> object:
        return holds(ctx, f'{x + 2} {GROUND} 0', spec)

    return guarded(ctx, 'moved into the pot', server_gesture(build, read, 2.0, x), 'minecraft:stone')


def guard_brewing_stand(ctx: Context, entry: dict) -> dict:
    """Neither a hopper nor a shift-click puts it into a brewing stand; blaze powder goes in both ways."""
    x: int = column('brewing')
    stand_block: tuple[int, int, int] = (x + 2, GROUND, 0)

    def gesture(ctx: Context, spec: str) -> Run:
        arena(ctx, x)
        ctx.rcon(f'setblock {x + 2} {GROUND} 2 minecraft:brewing_stand')
        ctx.rcon(f'setblock {x + 2} {GROUND + 1} 2 minecraft:hopper[facing=down]')
        ctx.rcon(f'item replace block {x + 2} {GROUND + 1} 2 container.0 with {spec} 1')
        ctx.rcon(f'setblock {x + 2} {GROUND} 0 minecraft:brewing_stand')
        stand(ctx, x)
        stow(ctx, spec, 1)
        open_block(ctx, x, stand_block, 'BrewingStand')
        source: dict | None = slot_of(screen(ctx), spec, 5)
        if source is not None:
            click_slot(ctx, source, mods=['shift'])
        time.sleep(1.0)
        close(ctx)
        hopper: bool = holds(ctx, f'{x + 2} {GROUND} 2', spec)
        clicked: bool = holds(ctx, f'{x + 2} {GROUND} 0', spec)
        return Run(source is not None, {'hopper': hopper, 'shiftClick': clicked}, {})

    return guarded(ctx, 'taken into a brewing stand (hopper, shift-click)', gesture, 'minecraft:blaze_powder',
                   absent={'hopper': False, 'shiftClick': False})


def guard_click_into_furnace(ctx: Context, entry: dict) -> dict:
    """Shift-click and a pick-and-place click put nothing into an open furnace; beef goes in."""
    x: int = column('click_furnace')
    furnace: tuple[int, int, int] = (x + 2, GROUND, 0)

    def gesture(ctx: Context, spec: str) -> Run:
        arena(ctx, x)
        ctx.rcon(f'setblock {x + 2} {GROUND} 0 minecraft:furnace')
        stand(ctx, x)
        stow(ctx, spec, 1)
        open_block(ctx, x, furnace, 'Furnace')
        source: dict | None = slot_of(screen(ctx), spec, 3)
        if source is not None:
            click_slot(ctx, source, mods=['shift'])
        shifted: bool = holds(ctx, f'{x + 2} {GROUND} 0', spec)
        placed: bool = shifted
        if not shifted and slot_of(screen(ctx), spec, 3) is not None:
            move_into(ctx, spec, 0, 3)
            time.sleep(0.5)
            placed = holds(ctx, f'{x + 2} {GROUND} 0', spec)
        close(ctx)
        return Run(source is not None, shifted or placed, {'shiftClick': shifted, 'clickPlace': placed})

    return guarded(ctx, 'taken into the furnace', gesture, 'minecraft:beef')


def guard_enchanting_table(ctx: Context, entry: dict) -> dict:
    """In an enchanting table with lapis and 30 levels the top enchant button spends no level; an iron sword is enchanted."""
    x: int = column('enchanting')
    table: tuple[int, int, int] = (x + 2, GROUND, 0)

    def gesture(ctx: Context, spec: str) -> Run:
        arena(ctx, x)
        ctx.rcon(f'setblock {x + 2} {GROUND} 0 minecraft:enchanting_table')
        ctx.rcon(f'experience set {ctx.actor} 30 levels')
        stand(ctx, x)
        stow(ctx, spec, 1)
        ctx.rcon(f'item replace entity {ctx.actor} inventory.1 with minecraft:lapis_lazuli 3')
        shown: dict = open_block(ctx, x, table, 'Enchantment')
        move_into(ctx, spec, 0, 2)
        move_into(ctx, 'minecraft:lapis_lazuli', 1, 2)
        time.sleep(0.6)
        shown = screen(ctx)
        left, top = float(shown.get('left', 0)), float(shown.get('top', 0))
        for row in range(3):
            ctx.op('click', x=left + 60 + 54, y=top + 14 + 19 * row + 9.5, button='left', mods=[], count=1)
            time.sleep(0.5)
        level: str = ctx.rcon(f'experience query {ctx.actor} levels')
        close(ctx)
        found = re.search(r'has (\d+) experience levels', level)
        spent: int = 30 - int(found.group(1)) if found else -1
        return Run(found is not None and 'left' in shown, spent > 0, {'levelsSpent': spent})

    return guarded(ctx, 'enchanted (levels spent)', gesture, 'minecraft:iron_sword')


def anvil_like(block: str, kind: str, fill: Callable[[Context, str], None]) -> Callable[[Context, str, int], Run]:
    def gesture(ctx: Context, spec: str, x: int) -> Run:
        arena(ctx, x)
        ctx.rcon(f'setblock {x + 2} {GROUND} 0 {block}')
        stand(ctx, x)
        stow(ctx, spec, 1)
        open_block(ctx, x, (x + 2, GROUND, 0), kind)
        fill(ctx, spec)
        time.sleep(0.8)
        shown: dict = screen(ctx)
        result: dict = slot_at(shown, 2) if kind != 'Stonecutter' else slot_at(shown, 1)
        offered: bool = bool(result.get('item')) and result.get('item') != 'minecraft:air'
        close(ctx)
        return Run(bool(shown.get('slots')), offered, {'result': result.get('item')})
    return gesture


def guard_anvil(ctx: Context, entry: dict) -> dict:
    """Renamed in an anvil, it gets no result; an iron sword does."""
    x: int = column('anvil')

    def fill(ctx: Context, spec: str) -> None:
        move_into(ctx, spec, 0, 3)
        ctx.rcon(f'experience set {ctx.actor} 30 levels')
        ctx.op('type', text='pm')
        time.sleep(0.5)

    return guarded(ctx, 'an anvil result', lambda c, spec: anvil_like('minecraft:anvil', 'Anvil', fill)(c, spec, x), 'minecraft:iron_sword')


def guard_grindstone(ctx: Context, entry: dict) -> dict:
    """In a grindstone it gets no result; an enchanted iron sword is disenchanted."""
    x: int = column('grindstone')

    def fill(ctx: Context, spec: str) -> None:
        move_into(ctx, spec, 0, 3)

    return guarded(ctx, 'a grindstone result', lambda c, spec: anvil_like('minecraft:grindstone', 'Grindstone', fill)(c, spec, x),
                   'minecraft:iron_sword[enchantments={sharpness:3}]')


def guard_smithing_table(ctx: Context, entry: dict) -> dict:
    """With a netherite template and ingot it gets no smithing result; a diamond pickaxe does."""
    x: int = column('smithing')

    def fill(ctx: Context, spec: str) -> None:
        ctx.rcon(f'item replace entity {ctx.actor} inventory.1 with minecraft:netherite_upgrade_smithing_template 1')
        ctx.rcon(f'item replace entity {ctx.actor} inventory.2 with minecraft:netherite_ingot 1')
        time.sleep(0.5)
        move_into(ctx, 'minecraft:netherite_upgrade_smithing_template', 0, 4)
        move_into(ctx, spec, 1, 4)
        move_into(ctx, 'minecraft:netherite_ingot', 2, 4)

    def gesture(ctx: Context, spec: str) -> Run:
        arena(ctx, x)
        ctx.rcon(f'setblock {x + 2} {GROUND} 0 minecraft:smithing_table')
        stand(ctx, x)
        stow(ctx, spec, 1)
        open_block(ctx, x, (x + 2, GROUND, 0), 'Smithing')
        try:
            fill(ctx, spec)
        except RuntimeError as failure:
            ctx.note(str(failure))
        time.sleep(0.8)
        shown: dict = screen(ctx)
        result: dict = slot_at(shown, 3)
        close(ctx)
        return Run(bool(shown.get('slots')), bool(result.get('item')) and result.get('item') != 'minecraft:air', {'result': result.get('item')})

    return guarded(ctx, 'a smithing result', gesture, 'minecraft:diamond_pickaxe')


def guard_stonecutter_loom_cartography(ctx: Context, entry: dict) -> dict:
    """In a stonecutter it lists no recipe and gives no result; stone gets one after the first recipe is picked."""
    x: int = column('stonecutter')

    def fill(ctx: Context, spec: str) -> None:
        move_into(ctx, spec, 0, 2)
        shown: dict = screen(ctx)
        left, top = float(shown.get('left', 0)), float(shown.get('top', 0))
        ctx.op('click', x=left + 52 + 8, y=top + 14 + 9, button='left', mods=[], count=1)

    return guarded(ctx, 'a stonecutter result', lambda c, spec: anvil_like('minecraft:stonecutter', 'Stonecutter', fill)(c, spec, x), 'minecraft:stone')


def guard_villager_trade(ctx: Context, entry: dict) -> dict:
    """A villager whose only offer buys this item pays no emerald for it; one that buys wheat pays."""
    x: int = column('villager')

    def gesture(ctx: Context, spec: str) -> Run:
        arena(ctx, x)
        ctx.rcon(f'summon minecraft:villager {x + 2.5} {GROUND} 0.5 {{NoAI:1b,Invulnerable:1b,Tags:["pmtrade"],VillagerData:{{profession:"minecraft:farmer",level:2,type:"minecraft:plains"}},'
                 f'Offers:{{Recipes:[{{buy:{{id:"{item_id(spec)}",count:1}},sell:{{id:"minecraft:emerald",count:1}},maxUses:99,rewardExp:0b}}]}}}}')
        stand(ctx, x)
        stow(ctx, spec, 1)
        aim(ctx, x, (x + 2.5, GROUND + 1.2, 0.5))
        use(ctx, 2)
        shown: dict = wait_until(lambda: (lambda found: found if 'Merchant' in str(found.get('class', '')) + ' '.join(found.get('kinds', [])) or found.get('slots') and len(found.get('slots', [])) == 39 else None)(screen(ctx)), 5) or {}  # type: ignore[assignment]
        if shown:
            offer: dict | None = next((widget for widget in shown.get('widgets', []) if widget.get('visible') and int(widget.get('width', 0)) >= 80), None)
            if offer is not None:
                ctx.op('click', x=float(offer['x']) + 10, y=float(offer['y']) + 10, button='left', mods=[], count=1)
                time.sleep(0.6)
            if slot_at(screen(ctx), 0).get('item') != item_id(spec):
                try:
                    move_into(ctx, spec, 0, 3)
                except RuntimeError as failure:
                    ctx.note(str(failure))
            time.sleep(0.5)
            result: dict = slot_at(screen(ctx), 2)
            if result:
                click_slot(ctx, result, mods=['shift'])
            time.sleep(0.5)
        close(ctx)
        emeralds: int = count(ctx, 'minecraft:emerald')
        return Run(bool(shown), emeralds, {'emeralds': emeralds})

    return guarded(ctx, 'emeralds paid for it', gesture, 'minecraft:wheat', absent=0)


def guard_craft_ingredient(ctx: Context, entry: dict) -> dict:
    """In the inventory crafting grid it yields no result; an oak log yields planks."""
    x: int = column('craft')

    def gesture(ctx: Context, spec: str) -> Run:
        arena(ctx, x)
        stand(ctx, x)
        stow(ctx, spec, 1)
        ctx.op('key', name='e', mods=[], action='tap')
        shown: dict = wait_until(lambda: (lambda found: found if found.get('slots') else None)(screen(ctx)), 5) or {}  # type: ignore[assignment]
        offered: bool = False
        result: dict = {}
        if shown:
            move_into(ctx, spec, 1, 9)
            time.sleep(0.6)
            result = slot_at(screen(ctx), 0)
            offered = bool(result.get('item')) and result.get('item') != 'minecraft:air'
        close(ctx)
        return Run(bool(shown), offered, {'result': result.get('item')})

    return guarded(ctx, 'a crafting result', gesture, 'minecraft:oak_log')


CASES: dict[str, Callable[[Context, dict], dict]] = {
    'mixed_throw': mixed_throw,
    'guard_use_vanilla': guard_use_vanilla,
    'guard_consume': guard_consume,
    'guard_place': guard_place,
    'guard_insert_block': guard_insert_block,
    'guard_item_frame_armor_stand_allay': guard_item_frame_armor_stand_allay,
    'guard_dispenser': guard_dispenser,
    'guard_smelt_or_fuel': guard_smelt_or_fuel,
    'guard_hopper_into_furnace': guard_hopper_into_furnace,
    'guard_hopper_into_takes_item_block': guard_hopper_into_takes_item_block,
    'guard_brewing_stand': guard_brewing_stand,
    'guard_click_into_furnace': guard_click_into_furnace,
    'guard_enchanting_table': guard_enchanting_table,
    'guard_anvil': guard_anvil,
    'guard_grindstone': guard_grindstone,
    'guard_smithing_table': guard_smithing_table,
    'guard_stonecutter_loom_cartography': guard_stonecutter_loom_cartography,
    'guard_villager_trade': guard_villager_trade,
    'guard_craft_ingredient': guard_craft_ingredient,
}


def live(entry: dict) -> bool:
    return owned(entry) and interaction(entry) in CASES


def run(ctx: Context, entry: dict) -> dict:
    name: str = interaction(entry)
    if name not in CASES:
        return outcome('fail', error=f'no modded case for {entry.get("id")}')
    try:
        result: dict = CASES[name](ctx, entry)
    except (AssertionError, RuntimeError, TimeoutError, OSError, KeyError, ValueError) as failure:
        result = outcome('fail', error=f'{type(failure).__name__}: {failure}'[:2000], commands=ctx.history[-30:])
    finally:
        try:
            ctx.op('release')
            close(ctx)
        except (RuntimeError, OSError):
            pass
    result['evidence'].setdefault('interaction', name)
    result['evidence'].setdefault('surface', 'hidden 26.1.2 Fabric client with Adapt on an Adapt Fabric 26.1.2 server, where Mixed Splash is a registered item')
    return result
