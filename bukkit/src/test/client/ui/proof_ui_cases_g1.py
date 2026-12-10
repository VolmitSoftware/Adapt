"""ui:check cases of group g1: portable stations, Long Arm Study, Rift Ender Chest, Rift Access remote containers and
Pocket Stand. Every window here is a vanilla container screen the server opens under an Adapt title; chest sees the
bare title. Pack uses the kit's glyph runs. Native uses a skinned storage grid or a kit header over the vanilla station."""
from __future__ import annotations

import re
import time

import proof_bridge as pb
from proof_cases import CaseContext
from proof_ui_checks import (Check, attack, case, close, console, learn, look, look_at, menu_size, ordinary, plain,
                             position, screen, shot, slot, sneak, summary, title, use, wait_container, wait_screen)

STATIONS: tuple[tuple[str, str, str], ...] = (
    ('anvil', 'Portable Anvil', 'AnvilScreen'),
    ('crafting_table', 'Portable Crafting Table', 'CraftingScreen'),
    ('grindstone', 'Portable Grindstone', 'GrindstoneScreen'),
    ('stonecutter', 'Portable Stonecutter', 'StonecutterScreen'),
    ('cartography_table', 'Portable Cartography Table', 'CartographyTableScreen'),
    ('loom', 'Portable Loom', 'LoomScreen'),
)
DAMAGED_SWORD: str = 'minecraft:iron_sword[minecraft:damage=100]'


# Shared ---------------------------------------------------------------------------------------------------------------

def surface_of(entry: dict) -> str:
    return entry['id'].rsplit('-', 1)[1]


def start(ctx: CaseContext, *commands: str) -> None:
    """Arena, empty inventory, survival with food kept full, hotbar slot 1, looking level to the south."""
    close(ctx)
    ordinary(ctx)
    ctx.stage.set('arena')
    console(ctx, 'clear {actor}', 'adapt unmutate all player={actor}', 'gamemode survival {actor}',
            'effect give {actor} minecraft:saturation 600 10 true', *commands)
    ctx.session.op('key', name='1', mods=[], action='tap')
    look(ctx, 0.0, 0.0)


def hotbar(ctx: CaseContext, number: int) -> None:
    ctx.session.op('key', name=str(number), mods=[], action='tap')
    time.sleep(0.3)


def proof(ctx: CaseContext, subcommand: str, *arguments: str) -> dict:
    ordinary(ctx)
    reply: dict | None = pb.proof(ctx.rcon, subcommand, ctx.actor, *arguments)
    if reply is None or reply.get('ok') is False:
        raise RuntimeError('proof ' + subcommand + ' refused: ' + str(reply)[:400])
    return reply


def cooldowns(ctx: CaseContext) -> None:
    ordinary(ctx)
    pb.proof(ctx.rcon, 'cooldowns', ctx.actor)


def mutate(ctx: CaseContext, lead: str, partner: str) -> None:
    ordinary(ctx)
    ctx.rcon.command(f'adapt set skill {lead} 100 player={ctx.actor}')
    ctx.rcon.command(f'adapt set skill {partner} 100 player={ctx.actor}')
    ctx.rcon.command(f'adaptqa demo mutate {ctx.actor} {lead} {partner}')


def hot(found: dict, index: int) -> int:
    """The screen slot of hotbar slot {index} (0-based) in an open container."""
    return menu_size(found) + 27 + index


def inv(found: dict, index: int) -> int:
    """The screen slot of main inventory slot {index} (0-based, inventory.N) in an open container."""
    return menu_size(found) + index


def move(ctx: CaseContext, source: int, target: int) -> dict:
    """Picks the stack in screen slot source up and drops it into target, as two left clicks."""
    found: dict = screen(ctx)
    ctx.session.op('click', x=slot(found, source)['x'], y=slot(found, source)['y'], button='left', mods=[], count=1)
    time.sleep(0.5)
    ctx.session.op('click', x=slot(found, target)['x'], y=slot(found, target)['y'], button='left', mods=[], count=1)
    time.sleep(0.8)
    return screen(ctx)


def shift_click(ctx: CaseContext, index: int) -> dict:
    found: dict = screen(ctx)
    ctx.session.op('click', x=slot(found, index)['x'], y=slot(found, index)['y'], button='left', mods=['shift'], count=1)
    time.sleep(0.8)
    return screen(ctx)


def item_at(found: dict, index: int) -> str:
    return str(slot(found, index).get('item') or '')


def inventory_count(found: dict, item: str, name: str | None = None) -> int:
    return sum(int(entry.get('count', 0)) for entry in found.get('slots', [])
               if int(entry.get('index', -1)) >= menu_size(found) and entry.get('item') == item
               and (name is None or plain(entry.get('name')) == name))


def item_component(ctx: CaseContext, item: str, component: str) -> str:
    path: str = f'Inventory[{{id:"minecraft:{item}"}}].components."minecraft:{component}"'
    return ctx.rcon.lenient(f'data get entity {ctx.actor} {path}')


def take_result(ctx: CaseContext, check: Check, found: dict, index: int, label: str, item: str | None = None,
                name: str | None = None) -> dict:
    output: dict = slot(found, index)
    actual: str = str(output.get('item') or '')
    count: int = int(output.get('count', 0))
    if not check.expect(bool(actual) and count > 0 and (item is None or item == actual),
                        f'{label}: expected a result in slot {index}, found {output}'):
        return found
    before: int = inventory_count(found, actual, name)
    after: dict = shift_click(ctx, index)
    received: int = inventory_count(after, actual, name) - before
    check.see(label + '.taken', {'result': actual, 'offered': count, 'inventoryDelta': received})
    check.expect(received >= count, f'{label}: output did not transfer to the player, received {received} of {count}')
    return after


def click_vanilla_button(ctx: CaseContext, found: dict, x: int, y: int) -> dict:
    """Clicks a control in the 26.1.2 container texture using its observed origin."""
    ctx.session.op('click', x=int(found['left']) + x, y=int(found['top']) + y, button='left', mods=[], count=1)
    time.sleep(0.8)
    return screen(ctx)


def rename(ctx: CaseContext, text: str) -> dict:
    """Clears the anvil name field (it holds the item's name once an item is in) and types text."""
    for _ in range(16):
        ctx.session.op('key', name='backspace', mods=[], action='tap')
    ctx.session.op('type', text=text)
    time.sleep(1.0)
    return screen(ctx)


def is_class(found: dict, simple: str) -> bool:
    return str(found.get('class', '')).endswith('.' + simple)


def expect_window(check: Check, found: dict | None, text: str, simple: str, label: str) -> bool:
    """The window is open as the vanilla screen with the Adapt title the surface should show."""
    if not check.expect(found is not None, label + ': no container screen opened'):
        return False
    shown: str = title(found)
    check.see(label + '.title', shown)
    check.see(label + '.class', found.get('class'))
    check.expect(is_class(found, simple), f'{label}: screen is {found.get("class")}, wanted {simple}')
    if check.surface == 'pack':
        check.expect(text in shown, f'{label}: pack title {shown!r} lacks {text!r}')
        check.expect(len(shown) > len(text), f'{label}: pack title {shown!r} carries no kit glyph runs')
    else:
        check.expect(shown == text, f'{label}: title {shown!r}, wanted {text!r}')
    return True


def check_native_header(ctx: CaseContext, check: Check, label: str, icon: str, far: bool = False,
                        brewing: bool = False) -> None:
    if check.surface != 'native':
        return
    shown: dict = wait_screen(ctx, lambda found: bool(found.get('adaptHeader')), 3) or {}
    header: dict = shown.get('adaptHeader') or {}
    check.see(label + '.nativeHeader', header or {'probeError': shown.get('headerProbeError')})
    check.expect(header.get('icon') == 'minecraft:' + icon and bool(header.get('kit')),
                 f'{label}: native header lacks the station icon or kit: {header}')
    if far:
        check.expect(float(header.get('distance', 0)) > 5, f'{label}: native header lacks the remote distance')
    if brewing:
        check.expect(0 < int(header.get('brewTicks', 0)) < 400 and int(header.get('fuel', 0)) > 0,
                     f'{label}: native header has no active brew timer or fuel')


def titled(text: str) -> object:
    return lambda found: text in title(found)


def block_data(ctx: CaseContext, block: tuple[int, int, int], path: str = '') -> str:
    x, y, z = block
    return ctx.rcon.lenient(f'data get block {x} {y} {z} {path}'.strip()).strip()


def number(snbt: str, key: str) -> int | None:
    match: re.Match[str] | None = re.search(re.escape(key) + r'\s*:\s*(-?\d+)', snbt)
    return int(match.group(1)) if match else None


MEASURE: str = 'the open screen (class and title) after the open gesture'


def window(found: dict | None) -> dict:
    """The measured value: which screen is open and its title; both None when the client shows no screen."""
    return {'screen': None if not found else str(found.get('class', '')).rsplit('.', 1)[-1],
            'title': None if not found else title(found)}


def observe(ctx: CaseContext, gesture: object, timeout: float = 3.0) -> dict:
    """The window the gesture opens within the timeout (window()); the window is closed again."""
    gesture(ctx)
    found: dict | None = wait_screen(ctx, lambda shown: True, timeout)
    close(ctx)
    return window(found)


def controlled(check: Check, without: str, positive: dict, negative: dict) -> bool:
    """check.control plus the measure and setup state the lane recorder requires; setup is complete here because every
    setup step raises on refusal before the control is measured."""
    differs: bool = check.control(without, positive, negative)
    check.controlled.update({'measure': MEASURE, 'setupOk': True})
    return differs


def floor(ctx: CaseContext, x: int, y: int, z: int) -> None:
    console(ctx, f'fill {x - 1} {y - 1} {z - 1} {x + 1} {y - 1} {z + 1} minecraft:stone')


# Portable stations ----------------------------------------------------------------------------------------------------

@case('A-portable-station-chest', 'A-portable-station-pack', 'A-portable-station-native')
def portable_stations(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, surface_of(entry))
    start(ctx, 'xp add {actor} 30 levels',
          *[f'item replace entity {{actor}} hotbar.{index} with minecraft:{item}' for index, (item, _, _) in enumerate(STATIONS)],
          f'item replace entity {{actor}} inventory.0 with {DAMAGED_SWORD}',
          'item replace entity {actor} inventory.1 with minecraft:iron_ingot 2',
          'item replace entity {actor} inventory.2 with minecraft:oak_log 1',
          f'item replace entity {{actor}} inventory.3 with {DAMAGED_SWORD}',
          f'item replace entity {{actor}} inventory.4 with {DAMAGED_SWORD}',
          'item replace entity {actor} inventory.5 with minecraft:stone 4',
          'item replace entity {actor} hotbar.8 with minecraft:map 1',
          'item replace entity {actor} inventory.7 with minecraft:paper 1',
          'item replace entity {actor} inventory.8 with minecraft:white_banner 1',
          'item replace entity {actor} inventory.9 with minecraft:red_dye 1')
    look(ctx, 0.0, -60.0)
    learn(ctx, 'adapt:crafting/stations', 0)
    negative: dict = observe(ctx, use)
    hotbar(ctx, 9)
    use(ctx)
    map_id: str = item_component(ctx, 'filled_map', 'map_id')
    check.see('cartography.inputMapId', map_id)
    check.expect('following entity data:' in map_id, 'using the empty map created no initialized filled map')
    learn(ctx, 'adapt:crafting/stations', 1)
    positive: dict = window(None)
    picture: str = ''
    for index, (item, text, simple) in enumerate(STATIONS):
        close(ctx)
        hotbar(ctx, index + 1)
        use(ctx)
        found: dict | None = wait_screen(ctx, titled(text), 6.0) or wait_container(ctx, 2.0)
        if not expect_window(check, found, text, simple, item):
            continue
        check.see(item + '.window', summary(found))
        check_native_header(ctx, check, item, item)
        if item == 'anvil':
            positive = window(found)
            found = move(ctx, inv(found, 0), 0)
            found = move(ctx, inv(found, 1), 1)
            found = rename(ctx, 'QA Blade')
            result: dict = slot(found, 2)
            check.see('anvil.result', result)
            check.expect(result.get('item') == 'minecraft:iron_sword' and plain(result.get('name')) == 'QA Blade',
                         'anvil: repair + rename gave no iron_sword named QA Blade in the result slot')
            picture = shot(ctx, 'portable-anvil-' + check.surface)
            take_result(ctx, check, found, 2, 'anvil', 'minecraft:iron_sword', 'QA Blade')
        elif item == 'crafting_table':
            found = move(ctx, inv(found, 2), 1)
            check.see('crafting.result', slot(found, 0))
            check.expect(item_at(found, 0) == 'minecraft:oak_planks' and int(slot(found, 0).get('count') or 0) == 4,
                         'crafting: one oak log in the grid did not show 4 oak planks')
            take_result(ctx, check, found, 0, 'crafting', 'minecraft:oak_planks')
        elif item == 'grindstone':
            found = move(ctx, inv(found, 3), 0)
            found = move(ctx, inv(found, 4), 1)
            check.see('grindstone.result', slot(found, 2))
            check.expect(item_at(found, 2) == 'minecraft:iron_sword', 'grindstone: two damaged swords gave no result')
            take_result(ctx, check, found, 2, 'grindstone', 'minecraft:iron_sword')
        elif item == 'stonecutter':
            found = move(ctx, inv(found, 5), 0)
            check.expect(item_at(found, 0) == 'minecraft:stone' and not item_at(found, 1), 'stonecutter inputs or unselected result are wrong')
            # First recipe hitbox in StonecutterScreen.mouseClicked is (52,14), 16 by 18.
            found = click_vanilla_button(ctx, found, 60, 23)
            check.expect(item_at(found, 1) not in ('', 'minecraft:stone'), 'stonecutter selection did not present a cut stone recipe')
            take_result(ctx, check, found, 1, 'stonecutter')
        elif item == 'cartography_table':
            found = move(ctx, hot(found, 8), 0)
            found = move(ctx, inv(found, 7), 1)
            check.expect(item_at(found, 0) == 'minecraft:filled_map' and item_at(found, 1) == 'minecraft:paper',
                         'cartography table did not accept the filled map and paper')
            take_result(ctx, check, found, 2, 'cartography', 'minecraft:filled_map')
            scaled_map: str = item_component(ctx, 'filled_map', 'map_id')
            check.see('cartography.outputMapId', scaled_map)
            check.expect('following entity data:' in scaled_map and map_id != scaled_map,
                         'cartography output did not carry a new scale map ID')
        elif item == 'loom':
            found = move(ctx, inv(found, 8), 0)
            found = move(ctx, inv(found, 9), 1)
            check.expect(item_at(found, 0) == 'minecraft:white_banner' and item_at(found, 1) == 'minecraft:red_dye'
                         and not item_at(found, 3), 'loom inputs or unselected result are wrong')
            # First pattern hitbox in LoomScreen.mouseClicked is (60,13), 14 by 14.
            found = click_vanilla_button(ctx, found, 67, 20)
            take_result(ctx, check, found, 3, 'loom', 'minecraft:white_banner')
            pattern: str = item_component(ctx, 'white_banner', 'banner_patterns')
            check.see('loom.bannerPattern', pattern)
            check.expect('red' in pattern and 'pattern' in pattern, 'the transferred banner has no red pattern')
    close(ctx)
    cooldowns(ctx)
    hotbar(ctx, 1)
    use(ctx)
    again: dict | None = wait_screen(ctx, titled('Portable Anvil'), 6.0)
    check.expect(again is not None, 'anvil did not reopen after close and cooldown clear')
    check.see('reopened', None if again is None else title(again))
    controlled(check, 'Portable Tables not learned (same right-click with an anvil)', positive, negative)
    return check.result(screenshot=picture)


# Long Arm Study -------------------------------------------------------------------------------------------------------

@case('A-long-arm-table-chest', 'A-long-arm-table-pack', 'A-long-arm-table-native')
def long_arm(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, surface_of(entry))
    start(ctx)
    x, y, z = position(ctx)
    anvil: tuple[int, int, int] = (x, y, z + 7)
    table: tuple[int, int, int] = (x + 3, y, z + 7)
    console(ctx, f'setblock {anvil[0]} {anvil[1]} {anvil[2]} minecraft:anvil',
            f'setblock {table[0]} {table[1]} {table[2]} minecraft:enchanting_table', 'xp add {actor} 30 levels',
            'item replace entity {actor} hotbar.0 with minecraft:wooden_spear',
            f'item replace entity {{actor}} hotbar.1 with {DAMAGED_SWORD}',
            'item replace entity {actor} hotbar.2 with minecraft:iron_ingot 2',
            'item replace entity {actor} hotbar.3 with minecraft:lapis_lazuli 3',
            'item replace entity {actor} hotbar.4 with minecraft:iron_sword')
    hotbar(ctx, 1)
    look_at(ctx, (anvil[0] + 0.5, anvil[1] + 0.5, anvil[2] + 0.5))
    negative: dict = observe(ctx, use)
    positive: dict = window(None)
    for fused in ('adapt:kinetics/charge_lance', 'adapt:kinetics/phalanx_reach', 'adapt:kinetics/impale_pin'):
        learn(ctx, fused, 5)
    mutate(ctx, 'kinetics', 'enchanting')
    learn(ctx, 'adapt:kinetics/upgrade/lancer', 3)
    learn(ctx, 'adapt:mutated/kinetics/adapt/enchanting/second', 3)
    hotbar(ctx, 1)
    check.see('anvilTarget', look_at(ctx, (anvil[0] + 0.5, anvil[1] + 0.5, anvil[2] + 0.5)))
    use(ctx)
    found: dict | None = wait_screen(ctx, titled('Long Arm Study'), 6.0) or wait_container(ctx, 2.0)
    picture: str = ''
    if expect_window(check, found, 'Long Arm Study', 'AnvilScreen', 'anvil'):
        check_native_header(ctx, check, 'anvil', 'enchanting_table', far=True)
        positive = window(found)
        found = move(ctx, hot(found, 1), 0)
        found = move(ctx, hot(found, 2), 1)
        found = rename(ctx, 'Far Blade')
        check.see('anvil.result', slot(found, 2))
        check.expect(item_at(found, 2) == 'minecraft:iron_sword' and plain(slot(found, 2).get('name')) == 'Far Blade',
                     'anvil at range: no iron_sword named Far Blade in the result slot')
        picture = shot(ctx, 'long-arm-anvil-' + check.surface)
        take_result(ctx, check, found, 2, 'long-arm anvil', 'minecraft:iron_sword', 'Far Blade')
    close(ctx)
    cooldowns(ctx)
    check.see('tableTarget', look_at(ctx, (table[0] + 0.5, table[1] + 0.5, table[2] + 0.5)))
    use(ctx)
    found = wait_screen(ctx, lambda shown: is_class(shown, 'EnchantmentScreen'), 6.0)
    if expect_window(check, found, 'Long Arm Study', 'EnchantmentScreen', 'table'):
        check_native_header(ctx, check, 'table', 'enchanting_table', far=True)
        found = move(ctx, hot(found, 4), 0)
        found = move(ctx, hot(found, 3), 1)
        check.see('table.window', summary(found))
        check.expect(item_at(found, 0) == 'minecraft:iron_sword' and item_at(found, 1) == 'minecraft:lapis_lazuli',
                     'enchanting table at range did not take the sword and lapis')
        shot(ctx, 'long-arm-table-' + check.surface)
        # First offer is inside EnchantmentScreen.mouseClicked's (60,14) 108-by-19 hitbox.
        found = click_vanilla_button(ctx, found, 81, 23)
        check.expect(int(slot(found, 1).get('count') or 0) < 3, 'the first enchanting offer did not consume lapis')
        after = shift_click(ctx, 0)
        check.expect(inventory_count(after, 'minecraft:iron_sword') >= 2,
                     'the enchanted sword was not transferred alongside the prior anvil result')
        enchantments: str = item_component(ctx, 'iron_sword', 'enchantments')
        check.see('table.transferredEnchantments', enchantments)
        check.expect('following entity data:' in enchantments and 'minecraft:' in enchantments,
                     'no transferred sword has the enchantment component')
    check.see('position', position(ctx))
    controlled(check, 'Long Arm Study not held (no kinetics+enchanting mutation; same spear use at the far anvil)', positive, negative)
    return check.result(screenshot=picture)


# Rift Ender Chest -----------------------------------------------------------------------------------------------------

@case('A-rift-ender-chest-chest', 'A-rift-ender-chest-pack', 'A-rift-ender-chest-native')
def rift_ender_chest(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, surface_of(entry))
    start(ctx, *[f'item replace entity {{actor}} enderchest.{index} with minecraft:air' for index in range(27)],
          'item replace entity {actor} hotbar.0 with minecraft:ender_chest',
          'item replace entity {actor} hotbar.1 with minecraft:diamond 5',
          'item replace entity {actor} hotbar.2 with minecraft:cobblestone 64')
    look(ctx, 0.0, -60.0)
    learn(ctx, 'adapt:rift/enderchest', 0)
    negative: dict = observe(ctx, attack)
    learn(ctx, 'adapt:rift/enderchest', 1)
    attack(ctx)
    found: dict | None = wait_screen(ctx, titled('Rift Ender Chest'), 6.0) or wait_container(ctx, 2.0)
    picture: str = ''
    positive: dict = window(found)
    native: bool = check.surface == 'native'
    if expect_window(check, found, 'Rift Ender Chest', 'SkinScreen' if native else 'ContainerScreen', 'ender'):
        if native:
            layout: dict = found.get('skin') or {}
            check.see('ender.nativeSkin', {'id': layout.get('id'), 'kit': layout.get('kit')})
            check.expect(layout.get('id') == 'rift:ender_chest' and layout.get('kit') == 'rift',
                         'native Ender Chest does not report the Rift storage skin')
        check.expect(menu_size(found) == 27, f'ender chest has {menu_size(found)} slots, wanted 27')
        found = move(ctx, hot(found, 1), 0)
        found = shift_click(ctx, hot(found, 2))
        check.see('moved', summary(found))
        picture = shot(ctx, 'rift-ender-' + check.surface)
    close(ctx)
    cooldowns(ctx)
    hotbar(ctx, 1)
    attack(ctx)
    again: dict | None = wait_screen(ctx, titled('Rift Ender Chest'), 6.0)
    if check.expect(again is not None, 'ender chest did not reopen'):
        check.see('reopened', summary(again))
        check.expect(item_at(again, 0) == 'minecraft:diamond', 'diamonds did not persist in slot 0')
        check.expect(any(entry.get('item') == 'minecraft:cobblestone' for entry in again.get('slots', [])
                         if int(entry.get('index', -1)) < 27), 'shift-clicked cobblestone did not persist')
    for item in ('diamond', 'cobblestone'):
        held: str = ctx.rcon.lenient(f'execute if data entity {ctx.actor} EnderItems[{{id:"minecraft:{item}"}}]').strip()
        check.see('enderItems.' + item, held)
        check.expect('passed' in held.lower(), f'EnderItems lacks the moved {item}')
    controlled(check, 'Rift Ender Chest not learned (same left-click with an ender chest)', positive, negative)
    return check.result(screenshot=picture)


# Rift Access remote containers ----------------------------------------------------------------------------------------

# ItemKinds.STORAGE uses the same shape for every dyed shulker and separate shapes/providers for the rows below.
RIFT_STORAGE: tuple[tuple[str, str, int], ...] = (
    ('chest', 'ContainerScreen', 27), ('double_chest', 'ContainerScreen', 54),
    ('trapped_chest', 'ContainerScreen', 27), ('double_trapped_chest', 'ContainerScreen', 54),
    ('barrel', 'ContainerScreen', 27), ('shulker_box', 'ShulkerBoxScreen', 27), ('blue_shulker_box', 'ShulkerBoxScreen', 27),
    ('dispenser', 'DispenserScreen', 9), ('dropper', 'DispenserScreen', 9), ('hopper', 'HopperScreen', 5),
)
RIFT_SMELTERS: tuple[tuple[str, str, str, str], ...] = (
    ('furnace', 'FurnaceScreen', 'raw_iron', 'iron_ingot'),
    ('blast_furnace', 'BlastFurnaceScreen', 'raw_iron', 'iron_ingot'),
    ('smoker', 'SmokerScreen', 'potato', 'baked_potato'),
)


def rift_place(ctx: CaseContext, block: tuple[int, int, int], shape: str) -> list[tuple[int, int, int]]:
    x, y, z = block
    if shape.startswith('double_'):
        base: str = shape.removeprefix('double_')
        console(ctx, f'setblock {x} {y} {z} minecraft:{base}[facing=north,type=left]',
                f'setblock {x + 1} {y} {z} minecraft:{base}[facing=north,type=right]')
        return [block, (x + 1, y, z)]
    console(ctx, f'setblock {x} {y} {z} minecraft:{shape}')
    return [block]


def rift_bound(ctx: CaseContext, check: Check, block: tuple[int, int, int], shape: str) -> None:
    x, y, z = block
    console(ctx, f'clear {{actor}}', f'tp {{actor}} {x + 0.5} {y} {z - 2.5} 0 0')
    time.sleep(0.5)
    proof(ctx, 'give', 'adapt:rift/bound_ender_pearl', '1')
    hotbar(ctx, 1)
    target: dict = look_at(ctx, (x + 0.5, y + 0.5, z + 0.5))
    check.see(shape + '.bindTarget', target)
    check.expect(str(target.get('type', '')).upper() == 'BLOCK', f'{shape}: bind did not aim at a block')
    sneak(ctx, True)
    try:
        attack(ctx)
    finally:
        sneak(ctx, False)
    away: tuple[int, int, int] = (x, y, z - 22)
    floor(ctx, *away)
    console(ctx, f'tp {{actor}} {away[0] + 0.5} {away[1]} {away[2] + 0.5} 180 0')
    time.sleep(0.9)
    look(ctx, 180.0, -50.0)
    cooldowns(ctx)


def rift_storage_contents(ctx: CaseContext, blocks: list[tuple[int, int, int]]) -> str:
    return ' '.join(block_data(ctx, block, 'Items') for block in blocks)


@case('A-rift-remote-containers-chest', 'A-rift-remote-containers-pack', 'A-rift-remote-containers-native')
def rift_remote(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, surface_of(entry))
    start(ctx)
    x, y, z = position(ctx)
    picture: str = ''
    positive: dict = {}
    negative: dict = {}
    shapes: list[tuple] = [*RIFT_STORAGE, *RIFT_SMELTERS]
    for index, (shape, expected_class, size_or_ingredient, *cooked) in enumerate(shapes):
        target: tuple[int, int, int] = (x + (index % 4) * 4, y, z + 3 + (index // 4) * 5)
        floor(ctx, target[0], target[1], target[2] - 3)
        blocks = rift_place(ctx, target, shape)
        learn(ctx, 'adapt:rift/access', 1)
        rift_bound(ctx, check, target, shape)
        learn(ctx, 'adapt:rift/access', 0)
        negative[shape] = observe(ctx, use, 2.5)
        check.expect(negative[shape] == window(None), f'{shape}: an unlearned player opened a remote container')
        learn(ctx, 'adapt:rift/access', 1)
        if cooked:
            console(ctx, f'item replace entity {{actor}} hotbar.4 with minecraft:{size_or_ingredient} 1',
                    'item replace entity {actor} hotbar.5 with minecraft:coal 1')
        else:
            console(ctx, 'item replace entity {actor} hotbar.4 with minecraft:cobblestone 1')
        cooldowns(ctx)
        use(ctx)
        found: dict | None = wait_screen(ctx, titled('Rift Access'), 8.0) or wait_container(ctx, 2.0)
        positive[shape] = window(found)
        skin: bool = check.surface == 'native' and not cooked
        if not expect_window(check, found, 'Rift Access', 'SkinScreen' if skin else expected_class, shape):
            close(ctx)
            continue
        if skin:
            layout: dict = found.get('skin') or {}
            check.see(shape + '.nativeSkin', {'id': layout.get('id'), 'kit': layout.get('kit')})
            check.expect(layout.get('id') == 'rift:remote' and layout.get('kit') == 'rift',
                         f'{shape}: the native window does not report the Rift storage skin')
        elif cooked:
            check_native_header(ctx, check, shape, shape, far=True)
        size: int = 3 if cooked else int(size_or_ingredient)
        check.expect(menu_size(found) == size, f'{shape}: menu has {menu_size(found)} slots, wanted {size}')
        if shape == 'chest':
            picture = shot(ctx, 'rift-access-chest-' + check.surface)
        found = move(ctx, hot(found, 4), 0)
        if cooked:
            found = move(ctx, hot(found, 5), 1)
            result_item: str = 'minecraft:' + cooked[0]
            done: dict | None = wait_screen(ctx, lambda state: item_at(state, 2) == result_item, 22.0)
            check.expect(done is not None, f'{shape}: remote operation produced no {result_item}')
            if done is not None:
                take_result(ctx, check, done, 2, shape, result_item)
            if shape == 'furnace':
                vx, vy, vz = target
                console(ctx, f'summon minecraft:tnt {vx}.5 {vy} {vz}.5 {{fuse:0}}')
                deadline: float = time.monotonic() + 6
                while screen(ctx) and time.monotonic() < deadline:
                    time.sleep(0.2)
                check.expect(not screen(ctx), 'remote furnace view stayed open after removal')
            close(ctx)
        else:
            close(ctx)
            contents: str = rift_storage_contents(ctx, blocks)
            check.see(shape + '.stored', contents)
            check.expect('cobblestone' in contents, f'{shape}: inserted stack did not reach the backing container')
            cooldowns(ctx)
            use(ctx)
            reopened: dict | None = wait_screen(ctx, titled('Rift Access'), 6.0)
            if check.expect(reopened is not None and item_at(reopened, 0) == 'minecraft:cobblestone',
                            f'{shape}: backing stack is missing on reopen'):
                take_result(ctx, check, reopened, 0, shape, 'minecraft:cobblestone')
            close(ctx)
            check.expect('cobblestone' not in rift_storage_contents(ctx, blocks), f'{shape}: taken item remains in backing storage')
    check.control('Rift Access unlearned (use the same bound pearl from outside vanilla reach)',
                  positive, negative, 'observed remote window class and title for each storage shape')
    return check.result(screenshot=picture)


# Pocket Stand ---------------------------------------------------------------------------------------------------------

@case('A-pocket-stand-chest', 'A-pocket-stand-pack', 'A-pocket-stand-native')
def pocket_stand(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, surface_of(entry))
    start(ctx)
    x, y, z = position(ctx)
    stand: tuple[int, int, int] = (x, y, z + 2)
    console(ctx, f'setblock {stand[0]} {stand[1]} {stand[2]} minecraft:brewing_stand',
            'item replace entity {actor} hotbar.0 with minecraft:potion[minecraft:potion_contents={potion:"minecraft:awkward"}] 1',
            'item replace entity {actor} hotbar.1 with minecraft:blaze_powder 2',
            'item replace entity {actor} hotbar.2 with minecraft:sugar 1',
            'item replace entity {actor} hotbar.4 with minecraft:brewing_stand 1')
    hotbar(ctx, 5)
    look(ctx, 0.0, -45.0)
    negative: dict = observe(ctx, use)
    mutate(ctx, 'brewing', 'crafting')
    learn(ctx, 'adapt:mutated/brewing/adapt/crafting/third', 3)
    hotbar(ctx, 9)
    for _ in range(2):
        look_at(ctx, (stand[0] + 0.5, stand[1] + 0.5, stand[2] + 0.5))
        use(ctx)
        opened: dict | None = wait_screen(ctx, lambda shown: is_class(shown, 'BrewingStandScreen'), 5.0)
        check.see('nearOpen', None if opened is None else title(opened))
        close(ctx)
    away: tuple[int, int, int] = (x, y, z - 20)
    floor(ctx, *away)
    console(ctx, f'tp {{actor}} {away[0]}.5 {away[1]} {away[2]}.5 180 0')
    time.sleep(1.0)
    hotbar(ctx, 5)
    look(ctx, 180.0, -45.0)
    use(ctx)
    found: dict | None = wait_screen(ctx, titled('Pocket Stand'), 6.0) or wait_container(ctx, 2.0)
    picture: str = ''
    positive: dict = window(found)
    if expect_window(check, found, 'Pocket Stand', 'BrewingStandScreen', 'stand'):
        found = move(ctx, hot(found, 0), 0)
        found = move(ctx, hot(found, 1), 4)
        found = move(ctx, hot(found, 2), 3)
        time.sleep(2.0)
        brew: int | None = number(block_data(ctx, stand, 'BrewTime'), 'data')
        fuel: int | None = number(block_data(ctx, stand, 'Fuel'), 'data')
        check.see('stand', {'BrewTime': brew, 'Fuel': fuel})
        check.see('window', summary(screen(ctx)))
        check.expect(brew is not None and 0 < brew < 400, f'remote stand is not brewing (BrewTime {brew})')
        check.expect(fuel is not None and fuel > 0, f'remote stand took no blaze fuel (Fuel {fuel})')
        check_native_header(ctx, check, 'stand', 'brewing_stand', far=True, brewing=True)
        picture = shot(ctx, 'pocket-stand-' + check.surface)
        # The ordinary 400-tick brew must finish before its output is taken through the remote screen.
        deadline: float = time.monotonic() + 25
        output: str = ''
        while time.monotonic() < deadline:
            output = block_data(ctx, stand, 'Items[{Slot:0b}].components."minecraft:potion_contents".potion')
            if 'minecraft:swiftness' in output:
                break
            time.sleep(0.5)
        check.see('stand.output', output)
        if check.expect('minecraft:swiftness' in output, 'the Pocket Stand produced no swiftness potion'):
            take_result(ctx, check, screen(ctx), 0, 'Pocket Stand', 'minecraft:potion')
            received: str = item_component(ctx, 'potion', 'potion_contents')
            check.see('stand.transferredPotion', received)
            check.expect('minecraft:swiftness' in received, 'the swiftness potion did not reach the player')
    else:
        check.see('notices', ctx.session.state().get('events', {}).get('actionbar', [])[-5:])
    controlled(check, 'Pocket Stand not held (no brewing+crafting mutation; same right-click air with a brewing stand)', positive, negative)
    return check.result(screenshot=picture)

