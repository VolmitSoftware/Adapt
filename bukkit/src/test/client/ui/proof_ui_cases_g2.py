"""ui:check cases of group g2: Saddlebag Pets, Remote Cargo, the Boutilier backpack, the Artisan's Ledger, the Rift
Anchor menu, the Tracker's Compass kinds menu and the Beastmaster's Whistle menu. Storage windows (bag, cargo, backpack)
and the skinned ledger open as vanilla containers on every surface; native draws them with SkinScreen, which publishes
no probe tree. The anchor, compass and whistle menus are MenuSheet lists: chest and pack see the server chest (pack as
a PackPanelPage), native sees a NativePanelScreen whose probe kind is 'panel'."""
from __future__ import annotations

import json
import re
import time
from pathlib import Path

import proof_bridge as pb
import proof_items
from proof_cases import CaseContext, blocked, tree_summary
from proof_ui_checks import (Check, attack, case, close, console, give, learn, look, look_at, menu_size, no_screen, ordinary, plain,
                             position, screen, shot, slot, sneak, summary, title, ui, use, wait_container, wait_screen,
                             wait_ui, widget, widgets)

PET_TAG: str = 'adapt_ui_pet'
KIND_TAG: str = 'adapt_ui_kind'
CHEST_SLOTS: int = 54
# PackPanelPage foot controls (layout.json panel*): lower:27/29/33 when the page takes the player slots, else top:45/47/51.
PACK_FOOT: dict[str, tuple[int, int]] = {'back': (CHEST_SLOTS + 27, 45), 'previous': (CHEST_SLOTS + 29, 47), 'next': (CHEST_SLOTS + 33, 51)}
KINDS: tuple[str, ...] = ('allay', 'armadillo', 'axolotl', 'bat', 'bee', 'camel', 'cat', 'chicken', 'cod', 'cow', 'dolphin', 'donkey',
                          'fox', 'frog', 'glow_squid', 'goat', 'horse', 'iron_golem', 'llama', 'mooshroom', 'mule', 'ocelot', 'panda',
                          'parrot', 'pig', 'polar_bear', 'pufferfish', 'rabbit', 'salmon', 'sheep', 'sniffer', 'snow_golem', 'squid',
                          'strider', 'tadpole', 'tropical_fish', 'turtle', 'villager')
DEFECTS: Path = Path('/private/tmp/claude-501/-Users-creepshow-Developer-RemoteGit-VolmitSoftware/d1b81840-7979-4ea3-9c5a-0e852f3c363d/scratchpad/proof/uichecks/g2-defects.json')


# Shared ---------------------------------------------------------------------------------------------------------------

def surface_of(entry: dict) -> str:
    return str(entry.get('surface') or entry['id'].rsplit('-', 1)[1])


def start(ctx: CaseContext, *commands: str) -> None:
    close(ctx)
    ordinary(ctx)
    ctx.stage.set('arena')
    console(ctx, 'clear {actor}', 'adapt unmutate all player={actor}', 'gamemode survival {actor}', f'kill @e[tag={PET_TAG}]',
            f'kill @e[tag={KIND_TAG}]', 'effect give {actor} minecraft:saturation 600 10 true', *commands)
    hotbar(ctx, 1)
    look(ctx, 0.0, 0.0)


def hotbar(ctx: CaseContext, number: int) -> None:
    ctx.session.op('key', name=str(number), mods=[], action='tap')
    time.sleep(0.3)


def demo(ctx: CaseContext, *commands: str) -> list[str]:
    ordinary(ctx)
    return console(ctx, *['adaptqa demo ' + command for command in commands])


def mutate(ctx: CaseContext, lead: str, partner: str) -> None:
    ordinary(ctx)
    ctx.rcon.command(f'adapt set skill {lead} 100 player={ctx.actor}')
    ctx.rcon.command(f'adapt set skill {partner} 100 player={ctx.actor}')
    ctx.rcon.command(f'adaptqa demo mutate {ctx.actor} {lead} {partner}')


def proof(ctx: CaseContext, subcommand: str, *arguments: str) -> dict:
    ordinary(ctx)
    reply: dict | None = pb.proof(ctx.rcon, subcommand, ctx.actor, *arguments)
    if reply is None or reply.get('ok') is False:
        raise RuntimeError('proof ' + subcommand + ' refused: ' + str(reply)[:400])
    return reply


def is_class(found: dict, simple: str) -> bool:
    return str(found.get('class', '')).endswith(simple)


def titled(text: str) -> object:
    return lambda found: text in title(found)


def hot(found: dict, index: int) -> int:
    return menu_size(found) + 27 + index


def inv(found: dict, index: int) -> int:
    return menu_size(found) + index


def press_slot(ctx: CaseContext, index: int, button: str = 'left', mods: list[str] | None = None) -> dict:
    found: dict = screen(ctx)
    entry: dict = slot(found, index)
    if not entry:
        return found
    ctx.session.op('click', x=entry['x'], y=entry['y'], button=button, mods=mods or [], count=1)
    time.sleep(0.9)
    return screen(ctx)


def hover_slot(ctx: CaseContext, index: int) -> dict:
    entry: dict = slot(screen(ctx), index)
    if entry:
        ctx.session.op('mouse-move', ticks=0, x=entry['x'], y=entry['y'])
        time.sleep(0.5)
    return screen(ctx)


def item_at(found: dict, index: int) -> str:
    return str(slot(found, index).get('item') or '')


def name_at(found: dict, index: int) -> str:
    return plain(slot(found, index).get('name'))


def menu_named(found: dict, pattern: str) -> list[dict]:
    expression: re.Pattern[str] = re.compile(pattern, re.IGNORECASE)
    size: int = menu_size(found)
    return [entry for entry in found.get('slots', []) if int(entry.get('index', -1)) < size and entry.get('item')
            and expression.search(plain(entry.get('name')))]


def expect_window(check: Check, found: dict | None, text: str, simple: str, label: str) -> bool:
    """Chest and native show the bare title; pack shows it inside the kit's glyph runs."""
    if not check.expect(bool(found), label + ': no container screen opened'):
        return False
    shown: str = title(found)
    check.see(label + '.title', shown)
    check.see(label + '.class', found.get('class'))
    if simple:
        check.expect(is_class(found, simple), f'{label}: screen is {found.get("class")}, wanted {simple}')
    if check.surface == 'pack':
        check.expect(text in shown, f'{label}: pack title {shown!r} lacks {text!r}')
        check.expect(len(shown) > len(text), f'{label}: pack title {shown!r} carries no kit glyph runs')
    else:
        check.expect(shown == text, f'{label}: title {shown!r}, wanted {text!r}')
    return True


def entity_pos(ctx: CaseContext, selector: str) -> tuple[float, float, float] | None:
    reply: str = ctx.rcon.lenient(f'data get entity {selector} Pos')
    numbers: list[str] = re.findall(r'(-?\d+(?:\.\d+)?)d', reply)
    return (float(numbers[0]), float(numbers[1]), float(numbers[2])) if len(numbers) >= 3 else None


def look_entity(ctx: CaseContext, selector: str, height: float = 0.4, strict: bool = True) -> dict:
    """Aims at the entity and waits up to 5 s for the crosshair to land on it. A target that is not an ENTITY then is a setup
    error (the case would click air), raised unless strict is off."""
    at: tuple[float, float, float] | None = entity_pos(ctx, selector)
    aimed: dict = look_at(ctx, (at[0], at[1] + height, at[2])) if at is not None else {}
    began: float = time.monotonic()
    while aimed.get('type') != 'ENTITY' and at is not None and time.monotonic() - began < 5.0:
        time.sleep(0.25)
        aimed = ctx.session.state().get('player', {}).get('target', {}) or {}
    if strict and aimed.get('type') != 'ENTITY':
        raise RuntimeError(f'setup error: aiming at {selector} at {at} left the crosshair on {aimed.get("type", "MISS")}, not an ENTITY')
    return aimed


def seat_pet(ctx: CaseContext, selector: str) -> None:
    """Sits the pet and puts it two blocks in front of the player. A sneak click stands a seated wolf up and it walks off
    before the next aim, so each aim at a pet starts from here."""
    console(ctx, f'data merge entity {selector} {{Sitting:1b}}')
    console(ctx, f'execute as {{actor}} at @s rotated ~ 0 run tp {selector} ^ ^ ^2')
    time.sleep(0.3)


def entity_data(ctx: CaseContext, selector: str, path: str) -> str:
    return ctx.rcon.lenient(f'data get entity {selector} {path}').strip()


def block_items(ctx: CaseContext, block: tuple[int, int, int]) -> str:
    x, y, z = block
    return ctx.rcon.lenient(f'data get block {x} {y} {z} Items').strip()


def own_pets(ctx: CaseContext) -> None:
    console(ctx, f'execute at {{actor}} as @e[tag={PET_TAG},distance=..40] run data modify entity @s Owner set from entity {{actor}} UUID')


def defect(identifier: str, area: str, text: str, repro: str, evidence: str, suspected: str) -> None:
    """Appends one product defect to the group's defects file (replacing an earlier entry for the same id and summary)."""
    found: list[dict] = json.loads(DEFECTS.read_text()) if DEFECTS.is_file() else []
    found = [entry for entry in found if not (entry.get('id') == identifier and entry.get('summary') == text)]
    found.append({'id': identifier, 'area': area, 'summary': text, 'repro': repro, 'evidence': evidence, 'suspected_file': suspected})
    DEFECTS.parent.mkdir(parents=True, exist_ok=True)
    DEFECTS.write_text(json.dumps(found, indent=1))


# Native panels --------------------------------------------------------------------------------------------------------

def panel(ctx: CaseContext, text: str, timeout: float = 8.0) -> dict | None:
    return wait_ui(ctx, lambda tree: tree.get('screen') == 'panel' and text in plain(tree.get('title')), timeout)


def press(ctx: CaseContext, found: dict | None, button: int = 0) -> dict:
    if found is None:
        return ui(ctx)
    x: float = float(found['x']) + float(found['w']) / 2
    y: float = float(found['y']) + float(found['h']) / 2
    ctx.adapter.command('cursor', x=x, y=y)
    time.sleep(0.15)
    ctx.adapter.command('mouse', action='click', button=button)
    time.sleep(0.9)
    return ui(ctx)


def label_of(found: dict | None) -> str:
    return plain((found or {}).get('label'))


def entry_at(tree: dict, index: int) -> dict | None:
    """The native row for menu slot {@code index}: an entry, or a row for settings."""
    return widget(tree, f'entry:{index}') or widget(tree, f'row:{index}')


def entry_labels(tree: dict) -> list[str]:
    return [label_of(item) for item in widgets(tree, r'^entry:')]


def leaf_of(tree: dict) -> tuple[int, int]:
    return int(state_of(tree, 'leaf') or 0), int(state_of(tree, 'leaves') or 1)


def first_leaf(ctx: CaseContext, tree: dict) -> dict:
    for _ in range(12):
        if leaf_of(tree)[0] == 0:
            break
        tree = press(ctx, widget(tree, 'leaf:previous'))
    return tree


def read_book(ctx: CaseContext, tree: dict) -> tuple[dict, list[str]]:
    """Every entry label of the menu page the book shows: the tree holds only the open leaf, so this turns back to
    the first leaf and reads forward to the last, where it stays."""
    tree = first_leaf(ctx, tree)
    labels: list[str] = entry_labels(tree)
    for _ in range(12):
        leaf, leaves = leaf_of(tree)
        if leaf >= leaves - 1:
            break
        tree = press(ctx, widget(tree, 'leaf:next'))
        labels += entry_labels(tree)
    return tree, labels


def turn_server_page(ctx: CaseContext, tree: dict, direction: int) -> dict:
    """Turns the native book until the server sends the next (1) or previous (-1) menu page: the arrows turn the
    book's own leaves first and click the menu's Next or Previous past the last or first leaf."""
    view: tuple[str, str] = (state_of(tree, 'sessionId'), state_of(tree, 'revision'))
    arrow: str = 'leaf:next' if direction > 0 else 'leaf:previous'
    for _ in range(12):
        tree = press(ctx, widget(tree, arrow))
        if tree.get('screen') != 'panel' or (state_of(tree, 'sessionId'), state_of(tree, 'revision')) != view:
            return tree
    return tree


def state_of(tree: dict, key: str) -> str:
    return str((tree.get('state') or {}).get(key, ''))


# Pack panel pages -----------------------------------------------------------------------------------------------------

def pack_foot(found: dict, role: str) -> dict:
    lower, top = PACK_FOOT[role]
    for index in (lower, top):
        entry: dict = slot(found, index)
        if entry and entry.get('item'):
            return entry
    return {}


def pack_click_foot(ctx: CaseContext, role: str) -> dict:
    entry: dict = pack_foot(screen(ctx), role)
    if not entry:
        return screen(ctx)
    ctx.session.op('click', x=entry['x'], y=entry['y'], button='left', mods=[], count=1)
    time.sleep(1.0)
    return screen(ctx)


def all_named(found: dict, pattern: str) -> list[dict]:
    """Every slot (menu or page-over-player rows) whose name matches; pack pages may lay rows over the player slots."""
    expression: re.Pattern[str] = re.compile(pattern, re.IGNORECASE)
    return [entry for entry in found.get('slots', []) if entry.get('item') and expression.search(plain(entry.get('name')))]


def observe(ctx: CaseContext, timeout: float = 4.0) -> dict:
    """What the last gesture opened: the container screen's title and class and the native panel's title, or None
    for each when nothing opened within `timeout` seconds. Cases and their controls read it the same way."""
    deadline: float = time.monotonic() + timeout
    found: dict = {}
    tree: dict = {}
    while time.monotonic() < deadline:
        found = screen(ctx) or {}
        tree = ui(ctx) or {}
        if found or tree.get('screen') == 'panel':
            break
        time.sleep(0.2)
    return {'title': plain(title(found)) if found else None, 'class': found.get('class') if found else None,
            'panel': plain(tree.get('title')) if tree.get('screen') == 'panel' else None}


def plain_item(ctx: CaseContext, item: str, gesture: object) -> dict:
    """Control: the same gesture with a plain vanilla `item` in hotbar slot 1 in place of the Adapt tool."""
    close(ctx)
    console(ctx, f'item replace entity {{actor}} hotbar.0 with {item} 1')
    hotbar(ctx, 1)
    gesture()
    seen: dict = observe(ctx)
    close(ctx)
    console(ctx, 'item replace entity {actor} hotbar.0 with minecraft:air')
    return seen


# Saddlebag Pets -------------------------------------------------------------------------------------------------------

@case('saddlebag-chest', 'saddlebag-pack', 'saddlebag-native')
def saddlebag(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, surface_of(entry))
    start(ctx, 'item replace entity {actor} hotbar.2 with minecraft:diamond 3',
          'item replace entity {actor} hotbar.3 with minecraft:cobblestone 16')
    mutate(ctx, 'taming', 'crafting')
    demo(ctx, f'learn {ctx.actor} adapt:taming/upgrade/one_mind 3', f'learn {ctx.actor} adapt:crafting/upgrade/field_workshop 3',
         f'learn {ctx.actor} adapt:mutated/taming/adapt/crafting/first 3')
    check.see('given', give(ctx, 'crafting/backpack').get('slots'))
    console(ctx, f'execute at {{actor}} run summon minecraft:wolf ~2 ~ ~ {{Tags:["{PET_TAG}"],Sitting:1b}}')
    own_pets(ctx)
    time.sleep(0.6)
    pet: str = f'@e[tag={PET_TAG},limit=1]'
    # Control: the same sneak + use on the same wolf before a backpack is strapped to it.
    hotbar(ctx, 9)
    seat_pet(ctx, pet)
    look_entity(ctx, pet)
    sneak(ctx, True)
    use(ctx)
    sneak(ctx, False)
    unstrapped: dict = observe(ctx)
    close(ctx)
    hotbar(ctx, 1)
    seat_pet(ctx, pet)
    check.see('strapTarget', look_entity(ctx, pet))
    use(ctx)
    time.sleep(0.6)
    slots: str = entity_data(ctx, pet, 'BukkitValues."adapt:taming_saddlebag_slots"')
    check.see('saddlebagSlots', slots)
    check.expect(slots.rstrip().endswith('27'), 'strapping the empty backpack did not give the wolf a 27-slot saddlebag')
    held: str = ctx.rcon.lenient(f'data get entity {ctx.actor} SelectedItem')
    check.expect('Found no elements' in held or 'No ' in held or 'bundle' not in held, 'the backpack stayed in the hand after strapping')
    expected_class: str = 'SkinScreen' if check.surface == 'native' else 'ContainerScreen'
    found: dict | None = None
    for _ in range(2):
        seat_pet(ctx, pet)
        look_entity(ctx, pet)
        sneak(ctx, True)
        use(ctx)
        sneak(ctx, False)
        found = wait_screen(ctx, titled('Saddlebag'), 6.0)
        if found:
            break
    check.control('a saddlebag strapped to the wolf', observe(ctx), unstrapped)
    picture: str = ''
    if expect_window(check, found, 'Saddlebag', expected_class, 'bag'):
        check.expect(menu_size(found) == 27, f'saddlebag window has {menu_size(found)} slots, wanted 27')
        check.see('bag.open', summary(found))
        found = press_slot(ctx, hot(found, 2), mods=['shift'])
        found = press_slot(ctx, hot(found, 3), mods=['shift'])
        cobble: list[dict] = [item for item in found.get('slots', []) if int(item.get('index', -1)) < 27 and item.get('item') == 'minecraft:cobblestone']
        if check.expect(bool(cobble), 'shift-clicked cobblestone did not enter the bag'):
            found = press_slot(ctx, int(cobble[0]['index']), mods=['shift'])
        check.see('bag.moved', summary(found))
        check.expect(any(item.get('item') == 'minecraft:diamond' for item in found.get('slots', []) if int(item.get('index', -1)) < 27),
                     'shift-clicked diamonds did not enter the bag')
        picture = shot(ctx, 'saddlebag-' + check.surface)
    close(ctx)
    time.sleep(0.6)
    stored: str = entity_data(ctx, pet, 'BukkitValues."adapt:taming_saddlebag"')
    check.see('stored', stored[-200:])
    check.expect('[B;' in stored, 'the bag contents were not stowed on the wolf after closing')
    diamonds: str = ctx.rcon.lenient(f'clear {ctx.actor} minecraft:diamond 0')
    cobbles: str = ctx.rcon.lenient(f'clear {ctx.actor} minecraft:cobblestone 0')
    check.see('playerDiamonds', diamonds)
    check.see('playerCobblestone', cobbles)
    check.expect('No items were found' in diamonds, 'diamonds are still in the player inventory')
    check.expect('16' in cobbles, 'cobblestone taken back out did not return to the player')
    seat_pet(ctx, pet)
    look_entity(ctx, pet)
    sneak(ctx, True)
    use(ctx)
    sneak(ctx, False)
    again: dict | None = wait_screen(ctx, titled('Saddlebag'), 6.0)
    if check.expect(bool(again), 'the saddlebag did not reopen'):
        check.see('bag.reopened', summary(again))
        check.expect(any(item.get('item') == 'minecraft:diamond' for item in again.get('slots', []) if int(item.get('index', -1)) < 27),
                     'diamonds did not persist in the bag across close and reopen')
    return check.result(screenshot=picture)


# Remote Cargo ---------------------------------------------------------------------------------------------------------

def cargo_snapshot(ctx: CaseContext) -> dict:
    try:
        reply: dict = proof(ctx, 'golem', 'snapshot')
    except RuntimeError as failure:
        return {'error': str(failure)}
    golems: list = reply.get('golems') or []
    return golems[0] if golems else {}


def golem_events(ctx: CaseContext, action: str) -> dict:
    """The fixture's per-player event trace (proof golem <p> events on|read|off); the error when this fixture build lacks it."""
    try:
        return proof(ctx, 'golem', 'events', action)
    except RuntimeError as failure:
        return {'error': str(failure)}


def gesture_point(ctx: CaseContext, step: str) -> dict:
    """The server game time and the client's open screen right after one sub-step of a gesture."""
    raw: str = ctx.rcon.lenient('time query gametime')
    match: re.Match[str] | None = re.search(r'(\d+)\s*$', raw.strip())
    shown: dict = screen(ctx)
    return {'step': step, 'gametime': int(match.group(1)) if match else raw.strip()[:80],
            'screen': {'class': shown.get('class'), 'title': title(shown)} if shown else None}


def traced_bind(ctx: CaseContext, check: Check) -> None:
    """Sneak + use on the golem, with the server tick of each entity interact, item use, sneak and window event the gesture
    caused, and the client's screen after each sub-step."""
    armed: dict = golem_events(ctx, 'on')
    points: list[dict] = [gesture_point(ctx, 'before')]
    sneak(ctx, True)
    points.append(gesture_point(ctx, 'sneak'))
    use(ctx)
    points.append(gesture_point(ctx, 'use'))
    sneak(ctx, False)
    points.append(gesture_point(ctx, 'release'))
    time.sleep(0.6)
    points.append(gesture_point(ctx, 'settled'))
    server: dict = golem_events(ctx, 'read') if 'error' not in armed else armed
    golem_events(ctx, 'off')
    check.see('bindTrace', {'client': points, 'server': server.get('events', server.get('error')), 'armedAt': armed.get('tick')})


def fill_by_gathering(ctx: CaseContext, check: Check, golem: tuple[float, float, float], stacks: int) -> int:
    """Real deposit path: a Gatherer golem in work mode picks up thrown unstackable swords around its home, one cargo
    stack each. Returns the stacks it carries (a sword never stacks, so the item count is the stack count)."""
    gx, gy, gz = golem
    for index in range(stacks):
        dx: float = (index % 5) - 2
        dz: float = (index // 5) % 5 - 2
        console(ctx, f'summon minecraft:item {gx + dx * 0.6:.2f} {gy + 0.3:.2f} {gz + dz * 0.6:.2f} '
                     f'{{Item:{{id:"minecraft:wooden_sword",count:1}},Tags:["adapt_ui_loot"],PickupDelay:0}}')
    console(ctx, 'execute as @e[tag=adapt_ui_loot] run data modify entity @s Thrower set from entity {actor} UUID',
            'execute as @e[tag=adapt_ui_loot] run data modify entity @s Owner set from entity {actor} UUID')
    carried: int = 0
    deadline: float = time.monotonic() + 40.0
    while time.monotonic() < deadline:
        time.sleep(2.0)
        found: dict = cargo_snapshot(ctx)
        carried = int(found.get('carried') or 0)
        if carried >= stacks:
            break
    check.see('gathered', {'carried': carried, 'snapshot': cargo_snapshot(ctx)})
    console(ctx, 'kill @e[tag=adapt_ui_loot]')
    return carried


@case('cargo-chest', 'cargo-pack', 'cargo-native')
def remote_cargo(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, surface_of(entry))
    start(ctx, 'item replace entity {actor} hotbar.2 with minecraft:cobblestone 16')
    # The golem line is learnable before the mutation turns Golemancy into the Rift pair.
    console(ctx, 'adapt set skill golemancy 30 player={actor}')
    learn(ctx, 'adapt:golem/animus_binding', 1)
    learn(ctx, 'adapt:golem/node_weaving', 1)
    learn(ctx, 'adapt:golem/gatherer_core', 3)
    mutate(ctx, 'rift', 'golemancy')
    demo(ctx, f'learn {ctx.actor} adapt:golemancy/upgrade/forgemaster 3')
    learn(ctx, 'adapt:mutated/rift/adapt/golemancy/third', 3)
    try:
        proof(ctx, 'golem', 'clear')
    except RuntimeError:
        pass
    bound: dict = proof(ctx, 'golem', 'bind', 'minecraft:iron_golem', 'gatherer', '3', '0')
    check.see('golem', {key: bound.get(key) for key in ('id', 'body', 'core', 'mode', 'location')})
    proof(ctx, 'golem', 'mode', 'stay')
    proof(ctx, 'give', 'adapt:rift/bound_ender_pearl', '1')
    golem_sel: str = '@e[type=minecraft:iron_golem,limit=1,sort=nearest]'
    hotbar(ctx, 1)
    check.see('bindTarget', look_entity(ctx, golem_sel, 1.2, strict=False))
    traced_bind(ctx, check)
    no_screen(ctx, check, 'the Portkey bind (sneak + use on the golem)')
    # The whole SelectedItem reply is cut off inside its lore; read the item's own data, where the binding lives.
    portkey: str = ctx.rcon.lenient(f'data get entity {ctx.actor} SelectedItem.components."minecraft:custom_data".PublicBukkitValues')
    check.see('portkey', portkey[-300:])
    check.expect('rift_portkey_golem' in portkey, 'sneak + use on the golem did not bind the Portkey')
    # Paging needs 55+ stacks: try the console first (does a second cargo call append?), then the real gather path.
    proof(ctx, 'golem', 'cargo', 'minecraft:cobblestone', '1')
    proof(ctx, 'golem', 'cargo', 'minecraft:dirt', '1')
    appended: dict = cargo_snapshot(ctx)
    check.see('cargoTwice', appended.get('cargo'))
    stacks: int = 56
    carried: int = 0
    if len(appended.get('cargo') or {}) < 2:
        proof(ctx, 'golem', 'mode', 'work')
        at: tuple[float, float, float] | None = entity_pos(ctx, golem_sel)
        x, y, z = position(ctx)
        console(ctx, f'fill {x - 1} {y - 1} {z - 15} {x + 1} {y - 1} {z - 13} minecraft:stone', f'tp {{actor}} {x}.5 {y} {z - 14}.5 0 0')
        time.sleep(1.0)
        if at is not None:
            # A stale single stack would count as one more; start the gather from an emptied cargo.
            proof(ctx, 'golem', 'cargo', 'minecraft:wooden_sword', '1')
            carried = fill_by_gathering(ctx, check, at, stacks - 1)
        proof(ctx, 'golem', 'mode', 'stay')
    paged: bool = carried >= 55
    check.see('paged', paged)
    if not paged:
        proof(ctx, 'golem', 'cargo', 'minecraft:cobblestone', '64')
    no_screen(ctx, check, 'filling the cargo', settle=0.0)
    hotbar(ctx, 1)
    look(ctx, 0.0, -30.0)
    time.sleep(0.2)
    use(ctx)
    expected_class: str = 'SkinScreen' if check.surface == 'native' else ('ContainerScreen' if paged else 'DispenserScreen')
    found: dict | None = wait_screen(ctx, titled('Golem Cargo'), 8.0)
    with_golem: dict = observe(ctx)
    picture: str = ''
    if expect_window(check, found, 'Golem Cargo (take only)', expected_class, 'cargo'):
        check.see('cargo.open', summary(found))
        if paged:
            check.expect(menu_size(found) == 54, f'paged cargo window has {menu_size(found)} slots, wanted 54')
            check.expect(re.search(r'Page 1 of 2', name_at(found, 49)) is not None, f'slot 49 is {name_at(found, 49)!r}, wanted Page 1 of 2')
            check.expect(item_at(found, 53) == 'minecraft:arrow' and 'Next page' in name_at(found, 53), 'no Next page arrow in slot 53')
            check.expect(item_at(found, 45) == 'minecraft:gray_stained_glass_pane', 'slot 45 is not a pane on page 1')
            picture = shot(ctx, 'cargo-page1-' + check.surface)
            found = press_slot(ctx, 0, mods=['shift'])
            found = press_slot(ctx, 47)
            check.expect(item_at(found, 47) == 'minecraft:gray_stained_glass_pane', 'a nav pane left its slot when clicked')
            found = press_slot(ctx, 53)
            check.see('cargo.page2', summary(found))
            check.expect('Page 2 of 2' in name_at(found, 49), 'Next page did not turn to page 2')
            check.expect(item_at(found, 45) == 'minecraft:arrow' and 'Previous page' in name_at(found, 45), 'no Previous page arrow on page 2')
            check.expect(item_at(found, 53) != 'minecraft:arrow', 'a Next page arrow still shows on the last page')
            shot(ctx, 'cargo-page2-' + check.surface)
            found = press_slot(ctx, 0, mods=['shift'])
            found = press_slot(ctx, 45)
            on_page1: int = sum(1 for item in found.get('slots', []) if int(item.get('index', -1)) < 45 and item.get('item') == 'minecraft:wooden_sword')
            check.see('page1Swords', on_page1)
            check.expect(on_page1 == 44, f'page 1 shows {on_page1} swords after taking one, wanted 44')
            found = press_slot(ctx, hot(found, 2))
            found = press_slot(ctx, 44)
            check.expect(item_at(found, 44) == 'minecraft:cobblestone', 'cobblestone was not placed in an empty cargo cell')
            found = press_slot(ctx, 53)
            found = press_slot(ctx, 45)
            check.expect(item_at(found, 44) != 'minecraft:cobblestone', 'the cobblestone put in stayed in the cargo after a page flip')
        else:
            check.expect(item_at(found, 0) == 'minecraft:cobblestone', 'cargo slot 0 does not hold the golem cobblestone')
            picture = shot(ctx, 'cargo-' + check.surface)
            found = press_slot(ctx, 0, mods=['shift'])
            found = press_slot(ctx, hot(found, 2))
            found = press_slot(ctx, 4)
            check.see('cargo.after', summary(found))
    close(ctx)
    time.sleep(1.0)
    after: dict = cargo_snapshot(ctx)
    check.see('cargoAfterClose', {key: after.get(key) for key in ('carried', 'cargo')})
    returned: str = ctx.rcon.lenient(f'clear {ctx.actor} minecraft:cobblestone 0')
    check.see('playerCobblestone', returned)
    # Control: the same Portkey use once the golem it is bound to is gone.
    proof(ctx, 'golem', 'clear')
    time.sleep(0.5)
    hotbar(ctx, 1)
    look(ctx, 0.0, -30.0)
    time.sleep(0.2)
    use(ctx)
    check.control('the golem the Portkey is bound to', with_golem, observe(ctx))
    close(ctx)
    if paged:
        check.expect(int(after.get('carried') or 0) == carried - 2, f'golem carries {after.get("carried")} after taking 2 of {carried}')
        swords: str = ctx.rcon.lenient(f'clear {ctx.actor} minecraft:wooden_sword 0')
        check.see('playerSwords', swords)
        check.expect(re.search(r'\b2\b', swords) is not None, 'the two taken swords are not in the player inventory')
        check.expect('16' in returned, 'the cobblestone put into the cargo did not come back to the player')
        panes: str = ctx.rcon.lenient(f'clear {ctx.actor} minecraft:gray_stained_glass_pane 0')
        check.see('playerPanes', panes)
        check.expect(re.search(r'\b[1-9]\d*\b', panes) is None, 'a nav pane ended up in the player inventory')
        return check.result(screenshot=picture)
    check.expect(int(after.get('carried') or 0) == 0, f'golem still carries {after.get("carried")} after the stack was taken')
    check.expect('80' in returned, 'taken cobblestone plus the stack put in (64 + 16) are not with the player')
    if check.failures:
        return check.result(screenshot=picture)
    return blocked('Paging needs 55+ cargo stacks. `adaptqa proof golem <p> cargo` replaces the cargo with one stack '
                   '(ProofGolems.cargo -> setCarriedEncoded(List.of(one)), seen: ' + json.dumps(appended.get('cargo')) + '), and a Gatherer '
                   'golem fed ' + str(stacks - 1) + ' thrown swords carried ' + str(carried) + '. Paging needs a fixture that sets N cargo '
                   'stacks (e.g. proof golem cargo <item> <count> <stacks>). The one-page window passed: ' + json.dumps(check.facts.get('cargo.after'))[:300],
                   surface=check.surface, facts=check.facts, screenshot=picture, commands=ctx.rcon.history[-40:])


# Backpack -------------------------------------------------------------------------------------------------------------

@case('backpack-chest', 'backpack-pack', 'backpack-native')
def backpack(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, surface_of(entry))
    pictures: list[str] = []
    ordinary(ctx)
    proof_items.fresh(ctx)
    look(ctx, 0.0, -30.0)
    without: dict = plain_item(ctx, 'minecraft:bundle', lambda: use(ctx))
    with_pack: dict | None = None
    for mode, total in (('SLOTS', 9), ('BUNDLE', 576)):
        close(ctx)
        ordinary(ctx)
        console(ctx, 'adapt unmutate all player={actor}')
        found_mode, setup = proof_items.backpack(ctx, mode)
        check.see(mode + '.setup', {'mode': found_mode, **setup})
        if not check.expect(found_mode == mode, f'{mode}: backpack is in mode {found_mode or "?"}'):
            continue
        console(ctx, 'item replace entity {actor} inventory.0 with minecraft:dirt 16')
        found: dict = proof_items.open_backpack(ctx)
        with_pack = with_pack or observe(ctx)
        if not check.expect(bool(found), f'{mode}: no backpack window opened'):
            continue
        shown: str = title(found)
        check.see(mode + '.open', summary(found))
        if check.surface == 'native':
            check.expect(is_class(found, 'SkinScreen'), f'{mode}: native class {found.get("class")}, wanted SkinScreen')
            check.expect(shown == 'Backpack', f'{mode}: native title {shown!r}, wanted Backpack')
        elif check.surface == 'pack':
            check.expect('Backpack' in shown and f'0/{total}' in shown, f'{mode}: pack title {shown!r} lacks Backpack and 0/{total}')
        else:
            check.expect(shown == f'Backpack 0/{total}', f'{mode}: title {shown!r}, wanted Backpack 0/{total}')
        found = press_slot(ctx, inv(found, 0))
        found = press_slot(ctx, 0, button='right')
        time.sleep(0.8)
        found = screen(ctx)
        shown = title(found)
        used: str = str(proof_items.json_field(proof_items.item_data(ctx, 'Inventory[{Slot:0b}]'), 'used'))
        check.see(mode + '.afterDrop', {'title': shown, 'used': used, 'slot0': slot(found, 0).get('item')})
        check.expect(bool(found), f'{mode}: the window closed when an item went in')
        check.expect(used.strip('"') == '1', f'{mode}: backpack used is {used}, wanted 1')
        if check.surface != 'native':
            check.expect(f'1/{total}' in shown, f'{mode}: title {shown!r} did not update to 1/{total}')
        pictures.append(shot(ctx, f'backpack-{mode.lower()}-{check.surface}'))
        # The client does not report the cursor stack; closing drops it back into the inventory, where it is counted.
        close(ctx)
        time.sleep(0.6)
        held: str = ctx.rcon.lenient(f'clear {ctx.actor} minecraft:dirt 0')
        check.see(mode + '.cursorReturned', held)
        check.expect(re.search(r'\b15\b', held) is not None, f'{mode}: the cursor did not keep 15 dirt after dropping one ({held})')
        found = proof_items.open_backpack(ctx)
        if not check.expect(bool(found), f'{mode}: the backpack did not reopen'):
            continue
        moved: list[dict] = [item for item in found.get('slots', []) if int(item.get('index', -1)) < menu_size(found) and item.get('item') == 'minecraft:dirt']
        if moved:
            found = press_slot(ctx, int(moved[0]['index']), mods=['shift'])
        time.sleep(0.6)
        found = screen(ctx)
        used = str(proof_items.json_field(proof_items.item_data(ctx, 'Inventory[{Slot:0b}]'), 'used'))
        check.see(mode + '.afterTake', {'title': title(found), 'used': used})
        check.expect(used.strip('"') == '0', f'{mode}: backpack used is {used} after taking the dirt back, wanted 0')
        if check.surface != 'native':
            check.expect(f'0/{total}' in title(found), f'{mode}: title {title(found)!r} did not return to 0/{total}')
        close(ctx)
        time.sleep(0.6)
        back: str = ctx.rcon.lenient(f'clear {ctx.actor} minecraft:dirt 0')
        check.see(mode + '.dirtAfterTake', back)
        check.expect(re.search(r'\b16\b', back) is not None, f'{mode}: the player does not hold all 16 dirt again ({back})')
    check.control('the backpack (a plain bundle used the same way)', with_pack, without)
    return check.result(screenshots=pictures)


# Artisan's Ledger -----------------------------------------------------------------------------------------------------

def ledger_readout(check: Check, found: dict, count: int, step: str) -> None:
    expected: str = f'{count} page{"s" if count != 1 else ""} filled'
    if check.surface == 'native':
        skin: dict = found.get('skin') or {}
        check.see(step + '.skin', skin)
        check.expect(expected in [plain(text) for text in skin.get('texts', [])],
                     f'{step}: native skin did not paint {expected!r}: {skin or found.get("skinProbeError")}')
    elif check.surface == 'pack':
        check.expect(expected in title(found), f'{step}: pack title lacks {expected!r}')
        check.expect(item_at(found, 13) != 'minecraft:writable_book', f'{step}: pack shows a book over the count')
    else:
        check.expect(item_at(found, 13) == 'minecraft:writable_book' and name_at(found, 13) == expected,
                     f'{step}: chest header is {name_at(found, 13)!r}, expected {expected!r}')


@case('ledger-chest', 'ledger-pack-native', 'ledger-native')
def ledger(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, surface_of(entry))
    start(ctx, 'item replace entity {actor} inventory.0 with minecraft:crafting_table 1')
    mutate(ctx, 'crafting', 'blocking')
    demo(ctx, f'learn {ctx.actor} adapt:crafting/upgrade/field_workshop 1')
    look(ctx, 0.0, -30.0)
    without: dict = plain_item(ctx, 'minecraft:writable_book', lambda: use(ctx))
    give(ctx, 'crafting/tool/artisans_ledger')
    hotbar(ctx, 1)
    look(ctx, 0.0, -30.0)
    use(ctx)
    found: dict | None = wait_screen(ctx, titled("Artisan's Ledger"), 6.0)
    check.control("the Artisan's Ledger (a plain book and quill used the same way)", observe(ctx), without)
    native: bool = check.surface == 'native'
    renderer: str = 'SkinScreen' if native else 'ContainerScreen'
    if not expect_window(check, found, "Artisan's Ledger", renderer, 'ledger'):
        return check.result()
    check.see('ledger.open', summary(found))
    check.expect(menu_size(found) == 18, f'ledger window has {menu_size(found)} slots, wanted 18')
    check.expect(all(name_at(found, index) == 'Empty Page' for index in range(4)), 'pages 0-3 are not Empty Page')
    ledger_readout(check, found, 0, 'opened')
    if check.surface != 'chest':
        hover: dict = hover_slot(ctx, 13)
        check.see('ledger.hover13', hover.get('hoveredSlot'))
        if native:
            check.expect(hover.get('hoveredSlot') != 13, 'native readout still exposes the book slot to the pointer')
        before: str = item_at(found, 13)
        found = press_slot(ctx, 13)
        check.expect(is_class(found, renderer) and item_at(found, 13) == before, 'clicking the count changed the slot or closed the ledger')
    picture: str = shot(ctx, 'ledger-' + check.surface)
    found = press_slot(ctx, inv(found, 0))
    found = press_slot(ctx, 0)
    found = press_slot(ctx, inv(found, 0))
    check.see('ledger.stored', summary(found))
    check.expect(item_at(found, 0) == 'minecraft:crafting_table', 'the crafting table was not stored on page 1')
    ledger_readout(check, found, 1, 'stored')
    close(ctx)
    use(ctx)
    found = wait_screen(ctx, titled("Artisan's Ledger"), 6.0) or {}
    check.expect(is_class(found, renderer) and item_at(found, 0) == 'minecraft:crafting_table',
                 'the stored station was missing after reopening')
    ledger_readout(check, found, 1, 'reopened')
    press_slot(ctx, 0)
    station: dict | None = wait_screen(ctx, lambda shown: is_class(shown, 'CraftingScreen'), 6.0)
    check.see('ledger.station', {'class': (station or {}).get('class'), 'title': title(station or {})})
    check.expect(station is not None and 'Portable' in title(station), 'the recorded page did not open the portable crafting table')
    close(ctx)
    use(ctx)
    found = wait_screen(ctx, titled("Artisan's Ledger"), 6.0) or {}
    found = press_slot(ctx, 0, button='right')
    check.see('ledger.cleared', summary(found))
    check.expect(name_at(found, 0) == 'Empty Page', 'right-click did not clear page 1')
    ledger_readout(check, found, 0, 'cleared')
    close(ctx)
    use(ctx)
    found = wait_screen(ctx, titled("Artisan's Ledger"), 6.0) or {}
    check.expect(is_class(found, renderer) and name_at(found, 0) == 'Empty Page', 'cleared page did not persist after reopen')
    ledger_readout(check, found, 0, 'reopened empty')
    return check.result(screenshot=picture)


# Rift Anchor menu -----------------------------------------------------------------------------------------------------

def place_anchors(ctx: CaseContext, check: Check, x: int, y: int, z: int, count: int) -> None:
    for index in range(count):
        give(ctx, 'rift/tool/anchor')
        hotbar(ctx, 1)
        look_at(ctx, (x - 6 + index + 0.5, y + 0.001, z + 3 + 0.5))
        use(ctx)
        time.sleep(0.5)
    check.see('anchorActionbar', ctx.session.state().get('events', {}).get('actionbar', [])[-2:])
    placed: list[str] = [ctx.rcon.lenient(f'execute if block {x - 6 + index} {y} {z + 3} minecraft:lodestone').strip() for index in range(count)]
    check.see('lodestones', sum(1 for reply in placed if 'passed' in reply.lower()))


def open_anchor(ctx: CaseContext, x: int, y: int, z: int) -> None:
    hotbar(ctx, 9)
    look_at(ctx, (x - 6 + 0.5, y + 0.5, z + 3.0))
    use(ctx)


@case('rift-anchor-menu-chest', 'rift-anchor-menu-pack', 'rift-anchor-menu-native')
def rift_anchor_menu(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, surface_of(entry))
    start(ctx, 'attribute {actor} minecraft:block_interaction_range base set 9',
          'item replace entity {actor} inventory.20 with minecraft:ender_pearl 16')
    mutate(ctx, 'rift', 'discovery')
    demo(ctx, f'learn {ctx.actor} adapt:rift/upgrade/pocket_realm 5', f'learn {ctx.actor} adapt:discovery/upgrade/omniscience 5',
         f'learn {ctx.actor} adapt:mutated/rift/adapt/discovery/first 3',
         f'config {ctx.actor} adapt:rift/upgrade/pocket_realm anchorsBase 16')
    x, y, z = position(ctx)
    try:
        # Control: the same right-click on a plain lodestone standing where Anchor 1 goes.
        console(ctx, f'setblock {x - 6} {y} {z + 3} minecraft:lodestone')
        open_anchor(ctx, x, y, z)
        without: dict = observe(ctx)
        close(ctx)
        console(ctx, f'setblock {x - 6} {y} {z + 3} minecraft:air')
        place_anchors(ctx, check, x, y, z, 12)
        here_chest: tuple[int, int, int] = (x - 7, y, z + 3)
        target_chest: tuple[int, int, int] = (x - 5, y, z + 4)
        console(ctx, f'setblock {here_chest[0]} {here_chest[1]} {here_chest[2]} minecraft:chest',
                f'item replace block {here_chest[0]} {here_chest[1]} {here_chest[2]} container.0 with minecraft:cobblestone 32',
                f'setblock {target_chest[0]} {target_chest[1]} {target_chest[2]} minecraft:chest')
        open_anchor(ctx, x, y, z)
        check.control('a Rift Anchor (a plain lodestone in its place)', observe(ctx), without)
        close(ctx)
        time.sleep(0.5)
        if check.surface == 'native':
            return anchors_native(ctx, check, x, y, z, here_chest, target_chest)
        return anchors_chest(ctx, check, x, y, z, here_chest, target_chest)
    finally:
        demo(ctx, 'restore')


ANCHOR_NOTE: str = ('Remove needs a waystone, made from the Explorer\'s Atlas on a structure the player discovered; the flat plate has '
                    'no structure, so the Remove leg is not driven here')


def anchors_chest(ctx: CaseContext, check: Check, x: int, y: int, z: int, here_chest: tuple[int, int, int],
                  target_chest: tuple[int, int, int]) -> dict:
    open_anchor(ctx, x, y, z)
    found: dict | None = wait_screen(ctx, titled('Rift Anchors'), 6.0)
    pack: bool = check.surface == 'pack'
    picture: str = ''
    if not expect_window(check, found, 'Rift Anchors', 'ContainerScreen', 'anchors'):
        return check.result()
    check.see('anchors.page1', summary(found))
    if pack:
        check.expect(bool(all_named(found, r'^Anchor 2$')), 'pack page has no Anchor 2 row')
        sends: list[dict] = all_named(found, r'Send Items Here')
        check.expect(bool(sends), 'pack page has no Send Items Here row')
        nxt: dict = pack_foot(found, 'next')
        check.see('pack.next', nxt)
        picture = shot(ctx, 'anchors-page1-pack')
        found = pack_click_foot(ctx, 'next')
        check.see('anchors.next', summary(found))
        check.expect(bool(found) and 'Rift Anchors' in title(found), 'the pack page closed on next')
        check.expect(bool(all_named(found, r'^Anchor 1[12]$')) or bool(pack_foot(found, 'previous')), 'next did not reach later anchors')
        found = pack_click_foot(ctx, 'previous')
        check.expect(bool(all_named(found, r'^Anchor 2$')), 'previous did not return to the first anchors')
        # The pack page lays anchors out in two columns; Anchor 2's Send is the hopper row right under its lodestone.
        heads: list[dict] = [item for item in all_named(found, r'^Anchor 2$') if item.get('item') == 'minecraft:lodestone']
        send: dict = slot(found, int(heads[0]['index']) + 9) if heads else {}
        check.see('pack.send', send)
        if check.expect(send.get('item') == 'minecraft:hopper' and name_at(found, int(send.get('index', -1))) == 'Send Items Here',
                        'no Send Items Here row under Anchor 2'):
            ctx.session.op('click', x=send['x'], y=send['y'], button='left', mods=[], count=1)
            time.sleep(1.5)
    else:
        check.expect(menu_size(found) == 54, f'anchor menu has {menu_size(found)} slots, wanted 54')
        check.expect(name_at(found, 0) == 'Anchor 1' and item_at(found, 0) == 'minecraft:lodestone', 'slot 0 is not Anchor 1')
        check.expect(item_at(found, 1) != 'minecraft:hopper', 'the anchor you stand at offers Send Items Here')
        check.expect(name_at(found, 6) == 'Anchor 2' and name_at(found, 7) == 'Send Items Here', 'Anchor 2 and its Send are not at slots 6-7')
        check.expect(name_at(found, 42) == 'Anchor 10' and name_at(found, 43) == 'Send Items Here', 'Anchor 10 is not at slot 42')
        check.expect(name_at(found, 49) == 'Page 1/2' and name_at(found, 50) == 'Next', f'nav row is {name_at(found, 48)!r} {name_at(found, 49)!r} {name_at(found, 50)!r}')
        picture = shot(ctx, 'anchors-page1-chest')
        found = press_slot(ctx, 50)
        check.see('anchors.page2', summary(found))
        check.expect(bool(found) and title(found) == 'Rift Anchors', 'the menu closed on Next')
        check.expect(name_at(found, 49) == 'Page 2/2' and name_at(found, 48) == 'Previous', 'Next did not show page 2 with Previous')
        check.expect(name_at(found, 0) == 'Anchor 11' and name_at(found, 6) == 'Anchor 12', 'page 2 does not list Anchor 11 and 12')
        found = press_slot(ctx, 48)
        check.expect(name_at(found, 49) == 'Page 1/2', 'Previous did not return to page 1')
        found = press_slot(ctx, 7)
        time.sleep(1.0)
    check.expect(not screen(ctx), 'Send Items Here did not close the menu')
    time.sleep(2.0)
    here_items: str = block_items(ctx, here_chest)
    there_items: str = block_items(ctx, target_chest)
    check.see('send', {'here': here_items[-200:], 'there': there_items[-200:], 'actionbar': ctx.session.state().get('events', {}).get('actionbar', [])[-3:]})
    check.expect('cobblestone' not in here_items, 'Send left the cobblestone beside Anchor 1')
    check.expect('cobblestone' in there_items, 'the sent cobblestone is not in the chest beside Anchor 2')
    open_anchor(ctx, x, y, z)
    found = wait_screen(ctx, titled('Rift Anchors'), 6.0)
    if check.expect(bool(found), 'the menu did not reopen'):
        if pack:
            rows: list[dict] = all_named(found, r'^Anchor 2$')
            if rows:
                ctx.session.op('click', x=rows[0]['x'], y=rows[0]['y'], button='right', mods=[], count=1)
                time.sleep(1.2)
        else:
            press_slot(ctx, 6, button='right')
            time.sleep(0.4)
        opened: dict | None = wait_screen(ctx, lambda shown: 'Rift Anchors' not in title(shown), 5.0)
        check.see('openContainer', None if not opened else summary(opened))
        check.expect(bool(opened) and any(item.get('item') == 'minecraft:cobblestone' for item in opened.get('slots', [])
                                          if int(item.get('index', -1)) < menu_size(opened)),
                     'right-click on Anchor 2 did not open its chest with the sent cobblestone')
    close(ctx)
    open_anchor(ctx, x, y, z)
    found = wait_screen(ctx, titled('Rift Anchors'), 6.0)
    if check.expect(bool(found), 'the menu did not reopen for travel'):
        if pack:
            rows = all_named(found, r'^Anchor 2$')
            if rows:
                ctx.session.op('click', x=rows[0]['x'], y=rows[0]['y'], button='left', mods=[], count=1)
                time.sleep(0.8)
        else:
            press_slot(ctx, 6)
        travelled: bool = False
        deadline: float = time.monotonic() + 8.0
        while not travelled and time.monotonic() < deadline:
            time.sleep(0.5)
            px, py, pz = position(ctx)
            travelled = abs(px - (x - 5)) <= 2 and abs(pz - (z + 3)) <= 2
        check.see('travelledTo', position(ctx))
        check.expect(travelled, 'left-click on Anchor 2 did not travel there')
    return check.result(screenshot=picture, unreachable=ANCHOR_NOTE)


def anchors_native(ctx: CaseContext, check: Check, x: int, y: int, z: int, here_chest: tuple[int, int, int],
                   target_chest: tuple[int, int, int]) -> dict:
    open_anchor(ctx, x, y, z)
    tree: dict | None = panel(ctx, 'Rift Anchors')
    if not check.expect(tree is not None, 'no native Rift Anchors panel opened'):
        check.see('screen', screen(ctx))
        return check.result()
    check.see('panel.page1', tree_summary(tree, 80))
    check.expect('Anchor 1' in label_of(entry_at(tree, 0)) and (entry_at(tree, 0) or {}).get('state', {}).get('value') == 'Here',
                 'entry:0 is not Anchor 1 (Here)')
    check.expect(widget(tree, 'entry:1') is None, 'the anchor you stand at offers Send Items Here')
    check.expect('Anchor 2' in label_of(entry_at(tree, 6)), 'no entry:6 for Anchor 2')
    check.expect('Send Items Here' in label_of(entry_at(tree, 7)), 'no entry:7 Send Items Here for Anchor 2')
    check.expect(widget(tree, 'leaf:next') is not None, 'no leaf:next arrow')
    session: str = state_of(tree, 'sessionId')
    picture: str = shot(ctx, 'anchors-page1-native')
    tree, first = read_book(ctx, tree)
    check.see('book.page1', first)
    anchors: list[str] = [label for label in first if label.startswith('Anchor ')]
    check.expect(anchors == [f'Anchor {number}' for number in range(1, 11)], f'the first menu page lists {anchors}, wanted Anchor 1-10')
    tree = turn_server_page(ctx, tree, 1)
    tree, later = read_book(ctx, tree)
    check.see('book.page2', later)
    check.expect([label for label in later if label.startswith('Anchor ')] == ['Anchor 11', 'Anchor 12']
                 and state_of(tree, 'sessionId') == session, f'the arrows did not reach Anchor 11 and 12 in the same session ({later})')
    tree = turn_server_page(ctx, first_leaf(ctx, tree), -1)
    tree, back = read_book(ctx, tree)
    check.expect(back == first, 'leaf:previous did not return to Anchor 1-10')
    tree = first_leaf(ctx, tree)
    press(ctx, entry_at(tree, 7))
    time.sleep(2.0)
    check.expect(ui(ctx).get('screen') != 'panel', 'Send did not close the panel')
    here_items: str = block_items(ctx, here_chest)
    there_items: str = block_items(ctx, target_chest)
    check.see('send', {'here': here_items[-200:], 'there': there_items[-200:]})
    check.expect('cobblestone' not in here_items and 'cobblestone' in there_items, 'Send did not move the cobblestone to Anchor 2')
    open_anchor(ctx, x, y, z)
    tree = panel(ctx, 'Rift Anchors')
    if check.expect(tree is not None, 'the panel did not reopen for the chest'):
        press(ctx, entry_at(tree, 6), button=1)
        opened: dict | None = wait_screen(ctx, lambda shown: 'Rift Anchors' not in title(shown), 5.0)
        check.see('openContainer', None if not opened else summary(opened))
        check.expect(bool(opened) and any(item.get('item') == 'minecraft:cobblestone' for item in opened.get('slots', [])
                                          if int(item.get('index', -1)) < menu_size(opened)),
                     'right-click on Anchor 2 did not open its chest with the sent cobblestone')
        close(ctx)
    open_anchor(ctx, x, y, z)
    tree = panel(ctx, 'Rift Anchors')
    if check.expect(tree is not None, 'the panel did not reopen for travel'):
        press(ctx, entry_at(tree, 6))
        travelled: bool = False
        deadline: float = time.monotonic() + 8.0
        while not travelled and time.monotonic() < deadline:
            time.sleep(0.5)
            px, py, pz = position(ctx)
            travelled = abs(px - (x - 5)) <= 2 and abs(pz - (z + 3)) <= 2
        check.see('travelledTo', position(ctx))
        check.expect(travelled, 'entry:6 (Anchor 2) did not travel there')
    return check.result(screenshot=picture, unreachable=ANCHOR_NOTE)


# Tracker's Compass ----------------------------------------------------------------------------------------------------

def adapt_toml(ctx: CaseContext) -> Path | None:
    log: Path | None = ctx.rcon.server_log
    if log is None:
        return None
    found: list[Path] = sorted((log.parent.parent / 'plugins').glob('*/adapt.toml'))
    return found[0] if found else None


def spawned_kills(ctx: CaseContext, value: str) -> str:
    config: Path | None = adapt_toml(ctx)
    if config is None:
        return 'no adapt.toml'
    text: str = config.read_text(encoding='utf-8')
    changed, count = re.subn(r'^rewardSpawnedMobKills\s*=.*$', 'rewardSpawnedMobKills = ' + value, text, count=1, flags=re.MULTILINE)
    if count != 1:
        return 'rewardSpawnedMobKills missing'
    config.write_text(changed, encoding='utf-8')
    time.sleep(1.5)
    return ctx.rcon.lenient('adapt config reload')[:200]


@case('trackers-compass-kinds-chest', 'trackers-compass-kinds-pack', 'trackers-compass-kinds-native')
def trackers_compass(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, surface_of(entry))
    start(ctx)
    check.see('rewardSpawned', spawned_kills(ctx, 'true'))
    try:
        mutate(ctx, 'hunter', 'blocking')
        demo(ctx, f'learn {ctx.actor} adapt:hunter/upgrade/apex_predator 3',
             f'config {ctx.actor} adapt:hunter/upgrade/apex_predator maxKilledKinds 40')
        look(ctx, 0.0, -30.0)
        without: dict = plain_item(ctx, 'minecraft:compass', lambda: (sneak(ctx, True), use(ctx), sneak(ctx, False)))
        give(ctx, 'hunter/tool/trackers_compass')
        for kind in KINDS:
            console(ctx, f'execute at {{actor}} run summon minecraft:{kind} ~ ~ ~4 {{Tags:["{KIND_TAG}"],NoAI:1b}}',
                    f'damage @e[tag={KIND_TAG},limit=1] 1000 minecraft:player_attack by {{actor}}', f'kill @e[tag={KIND_TAG}]')
        console(ctx, 'kill @e[type=minecraft:item,distance=..16]')
        data: str = proof_items.item_data(ctx, 'Inventory[{Slot:0b}]')
        killed: int = len(re.findall(r'minecraft:[a-z_]+', (proof_items.json_field(data, 'killed') or '')))
        check.see('killedKinds', killed)
        check.expect(killed >= 37, f'the compass recorded {killed} killed kinds, wanted 38')
        hotbar(ctx, 1)
        look(ctx, 0.0, -30.0)
        sneak(ctx, True)
        use(ctx)
        sneak(ctx, False)
        check.control("the Tracker's Compass (a plain compass used the same way)", observe(ctx), without)
        if check.surface == 'native':
            return compass_native(ctx, check)
        return compass_chest(ctx, check)
    finally:
        demo(ctx, 'restore')
        check.see('rewardSpawnedRestored', spawned_kills(ctx, 'false'))


def tracked(ctx: CaseContext) -> str:
    return str(proof_items.json_field(proof_items.item_data(ctx, 'Inventory[{Slot:0b}]'), 'kinds'))


def compass_chest(ctx: CaseContext, check: Check) -> dict:
    found: dict | None = wait_screen(ctx, titled('Tracked Kinds'), 6.0)
    if not expect_window(check, found, 'Tracked Kinds', 'ContainerScreen', 'kinds'):
        return check.result()
    check.see('kinds.page1', summary(found))
    picture: str = shot(ctx, 'compass-page1-' + check.surface)
    if check.surface == 'pack':
        check.expect(bool(all_named(found, r'^Villager$')), 'pack page has no Villager row')
        found = pack_click_foot(ctx, 'next')
        check.see('kinds.next', summary(found))
        check.expect(bool(found) and 'Tracked Kinds' in title(found), 'next closed the pack page')
        found = pack_click_foot(ctx, 'previous')
        check.expect(bool(all_named(found, r'^Villager$')), 'previous did not return to the first kinds')
        found = pack_click_foot(ctx, 'back')
        check.expect(not screen(ctx), 'back did not close the pack page')
    else:
        check.expect(menu_size(found) == 45, f'kinds menu has {menu_size(found)} slots, wanted 45')
        check.expect(name_at(found, 0) == 'Villager', f'slot 0 is {name_at(found, 0)!r}, wanted the last kill Villager')
        check.expect(item_at(found, 36) == 'minecraft:barrier' and name_at(found, 36) == 'Close', 'slot 36 is not the Close barrier')
        check.expect(name_at(found, 40) == 'Page 1/2' and name_at(found, 41) == 'Next' and not item_at(found, 39),
                     f'footer is {name_at(found, 39)!r} {name_at(found, 40)!r} {name_at(found, 41)!r}')
        found = press_slot(ctx, 41)
        check.see('kinds.page2', summary(found))
        check.expect(bool(found) and name_at(found, 40) == 'Page 2/2' and name_at(found, 39) == 'Previous', 'Next did not turn to page 2 in place')
        check.expect(bool(item_at(found, 0)) and bool(item_at(found, 1)) and not item_at(found, 2), 'page 2 does not hold the two oldest kinds')
        found = press_slot(ctx, 39)
        check.expect(name_at(found, 40) == 'Page 1/2', 'Previous did not return to page 1')
        press_slot(ctx, 36)
        check.expect(not screen(ctx), 'Close did not close the menu')
    hotbar(ctx, 1)
    sneak(ctx, True)
    use(ctx)
    sneak(ctx, False)
    found = wait_screen(ctx, titled('Tracked Kinds'), 6.0)
    if check.expect(bool(found), 'the kinds menu did not reopen'):
        target: list[dict] = all_named(found, r'^Villager$')
        if target:
            ctx.session.op('click', x=target[0]['x'], y=target[0]['y'], button='left', mods=[], count=1)
            time.sleep(1.0)
        check.expect(not screen(ctx), 'picking a kind did not close the menu')
        kinds: str = tracked(ctx)
        check.see('tracked', kinds)
        check.expect('villager' in kinds, 'picking Villager did not track it')
    return check.result(screenshot=picture)


def compass_native(ctx: CaseContext, check: Check) -> dict:
    tree: dict | None = panel(ctx, 'Tracked Kinds')
    if not check.expect(tree is not None, 'no native Tracked Kinds panel'):
        check.see('screen', screen(ctx))
        return check.result()
    check.see('panel.page1', tree_summary(tree, 60))
    check.expect(widget(tree, 'back') is not None, 'no back control')
    check.expect('Villager' in label_of(entry_at(tree, 0)), 'entry:0 is not Villager')
    session: str = state_of(tree, 'sessionId')
    picture: str = shot(ctx, 'compass-native')
    tree, first = read_book(ctx, tree)
    check.see('book.page1', first)
    check.expect(len(first) == 36, f'the first menu page lists {len(first)} kinds, wanted 36')
    tree = turn_server_page(ctx, tree, 1)
    tree, later = read_book(ctx, tree)
    check.see('book.page2', later)
    check.expect(bool(later) and not set(later) & set(first) and state_of(tree, 'sessionId') == session,
                 'the arrows did not reach the second kinds page in the same session')
    tree = turn_server_page(ctx, first_leaf(ctx, tree), -1)
    tree, back = read_book(ctx, tree)
    check.expect(back == first, 'leaf:previous did not return to the first kinds page')
    press(ctx, widget(tree, 'back'))
    check.expect(ui(ctx).get('screen') != 'panel', 'back did not close the panel')
    hotbar(ctx, 1)
    sneak(ctx, True)
    use(ctx)
    sneak(ctx, False)
    tree = panel(ctx, 'Tracked Kinds')
    if check.expect(tree is not None, 'the panel did not reopen'):
        press(ctx, entry_at(tree, 0))
        check.expect(ui(ctx).get('screen') != 'panel', 'picking entry:0 did not close the panel')
        kinds: str = tracked(ctx)
        check.see('tracked', kinds)
        check.expect('villager' in kinds, 'picking entry:0 did not track Villager')
    return check.result(screenshot=picture)


# Beastmaster's Whistle ------------------------------------------------------------------------------------------------

def pet_role(ctx: CaseContext, name: str) -> str:
    return entity_data(ctx, f'@e[tag={PET_TAG},name="{name}",limit=1]', 'BukkitValues."adapt:taming_pet_role"')


def fetch_flag(ctx: CaseContext) -> str:
    return ctx.rcon.lenient(f'data get entity {ctx.actor} BukkitValues."adapt:taming_whistle_fetch"').strip()


@case('beastmaster-whistle-chest', 'beastmaster-whistle-pack', 'beastmaster-whistle-native')
def whistle(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, surface_of(entry))
    start(ctx)
    mutate(ctx, 'taming', 'chronos')
    demo(ctx, f'learn {ctx.actor} adapt:taming/upgrade/one_mind 3')
    for number in range(1, 38):
        dx: int = (number % 7) - 3
        dz: int = (number // 7) - 3
        console(ctx, f'execute at {{actor}} run summon minecraft:wolf ~{dx * 1.5:.1f} ~ ~{dz * 1.5 + 8:.1f} '
                     f'{{Tags:["{PET_TAG}"],Sitting:1b,NoAI:1b,CustomName:"Pet {number:02d}"}}')
    own_pets(ctx)
    time.sleep(0.6)
    look(ctx, 180.0, -30.0)
    without: dict = plain_item(ctx, 'minecraft:goat_horn', lambda: attack(ctx))
    give(ctx, 'taming/tool/whistle')
    hotbar(ctx, 1)
    look(ctx, 180.0, -30.0)
    attack(ctx)
    check.control("the Beastmaster's Whistle (a plain goat horn swung the same way)", observe(ctx), without)
    if check.surface == 'native':
        return whistle_native(ctx, check)
    found: dict | None = wait_screen(ctx, titled("Beastmaster's Whistle"), 6.0)
    if not expect_window(check, found, "Beastmaster's Whistle", 'ContainerScreen', 'whistle'):
        return check.result()
    check.see('whistle.page1', summary(found))
    picture: str = shot(ctx, 'whistle-page1-' + check.surface)
    if check.surface == 'pack':
        toggle: list[dict] = all_named(found, r'^Fetch: On$')
        check.expect(bool(toggle), 'pack page has no Fetch: On switch')
        check.expect(bool(all_named(found, r'^Pet 01$')), 'pack page has no Pet 01 row')
        if toggle:
            ctx.session.op('click', x=toggle[0]['x'], y=toggle[0]['y'], button='left', mods=[], count=1)
            time.sleep(1.0)
        found = screen(ctx)
        check.expect(bool(found) and bool(all_named(found, r'^Fetch: Off$')), 'the fetch switch did not redraw to Off in place')
        pets: list[dict] = all_named(found, r'^Pet 01$')
        if pets:
            ctx.session.op('click', x=pets[0]['x'], y=pets[0]['y'], button='left', mods=[], count=1)
            time.sleep(1.0)
        check.expect(bool(screen(ctx)), 'ordering a pet closed the page')
        found = pack_click_foot(ctx, 'next')
        check.see('whistle.next', summary(found))
        found = pack_click_foot(ctx, 'previous')
        pack_click_foot(ctx, 'back')
        check.expect(not screen(ctx), 'back did not close the pack page')
    else:
        check.expect(menu_size(found) == 54, f'whistle menu has {menu_size(found)} slots, wanted 54')
        check.expect(item_at(found, 3) == 'minecraft:lime_dye' and name_at(found, 3) == 'Fetch: On', 'slot 3 is not Fetch: On')
        check.expect(name_at(found, 9) == 'Pet 01' and name_at(found, 44) == 'Pet 36', 'pets 01-36 are not in slots 9-44 by name')
        check.expect(item_at(found, 45) == 'minecraft:barrier' and name_at(found, 45) == 'Close', 'slot 45 is not Close')
        check.expect(name_at(found, 49) == 'Page 1/2' and name_at(found, 50) == 'Next', 'footer page/next missing')
        pointer: dict = slot(found, 3)
        found = press_slot(ctx, 3)
        check.see('whistle.toggled', {'slot3': slot(found, 3), 'pointer': pointer})
        check.expect(bool(found) and name_at(found, 3) == 'Fetch: Off', 'the fetch toggle did not redraw to Fetch: Off in place')
        if not check.expect(item_at(found, 3) == 'minecraft:gray_dye', f'Fetch: Off still shows {item_at(found, 3)}, wanted gray_dye'):
            defect('beastmaster-whistle-chest', 'taming/whistle',
                   "Beastmaster's Whistle fetch toggle keeps the lime dye when it reads Fetch: Off",
                   'Learn One Mind, open the whistle menu on a client without the pack, click Fetch: On in slot 3',
                   'slot 3 after the click: ' + json.dumps(slot(found, 3)),
                   'core/src/main/java/art/arcane/adapt/util/common/misc/CustomModel.java (cache keyed by path only, '
                   'ignores the fallback; OneMind.java passes lime_dye and gray_dye under the same gui/taming/whistle/fetch path)')
        found = press_slot(ctx, 9)
        check.expect(bool(found), 'ordering a pet closed the menu')
        found = press_slot(ctx, 50)
        check.see('whistle.page2', summary(found))
        check.expect(name_at(found, 49) == 'Page 2/2' and name_at(found, 9) == 'Pet 37', 'Next did not show Pet 37 on page 2')
        found = press_slot(ctx, 48)
        check.expect(name_at(found, 49) == 'Page 1/2', 'Previous did not return to page 1')
        press_slot(ctx, 45)
        check.expect(not screen(ctx), 'Close did not close the menu')
    flag: str = fetch_flag(ctx)
    role: str = pet_role(ctx, 'Pet 01')
    check.see('fetchFlag', flag)
    check.see('pet01Role', role)
    check.expect(re.search(r':\s*0b?\s*$', flag) is not None or 'false' in flag.lower(), 'the player fetch flag is not off')
    check.expect('GUARD_OWNER' in role, f'Pet 01 role is {role!r}, wanted GUARD_OWNER')
    return check.result(screenshot=picture)


def whistle_native(ctx: CaseContext, check: Check) -> dict:
    tree: dict | None = panel(ctx, "Beastmaster's Whistle")
    if not check.expect(tree is not None, "no native Beastmaster's Whistle panel"):
        check.see('screen', screen(ctx))
        return check.result()
    check.see('panel.page1', tree_summary(tree, 80))
    switch: dict | None = widget(tree, 'setting:3')
    check.expect(switch is not None and (switch.get('state') or {}).get('value') == 'ON', 'no setting:3 fetch switch showing ON')
    check.expect('Fetch: On' in label_of(widget(tree, 'row:3')), 'row:3 is not Fetch: On')
    check.expect(widget(tree, 'section:Pets') is not None, 'no Pets section heading')
    check.expect('Pet 01' in label_of(entry_at(tree, 9)), 'entry:9 is not Pet 01')
    check.expect(widget(tree, 'back') is not None and widget(tree, 'leaf:next') is not None, 'back or leaf:next missing')
    session: str = state_of(tree, 'sessionId')
    picture: str = shot(ctx, 'whistle-native')
    tree = press(ctx, switch)
    tree = wait_ui(ctx, lambda shown: ((widget(shown, 'setting:3') or {}).get('state') or {}).get('value') == 'OFF', 4.0) or ui(ctx)
    check.see('switchAfter', {'switch': widget(tree, 'setting:3'), 'row': label_of(widget(tree, 'row:3'))})
    check.expect(tree.get('screen') == 'panel' and state_of(tree, 'sessionId') == session, 'the fetch switch reopened the panel')
    check.expect('Fetch: Off' in label_of(widget(tree, 'row:3')), 'the fetch switch did not redraw to Fetch: Off')
    tree = press(ctx, entry_at(tree, 9))
    check.expect(tree.get('screen') == 'panel' and state_of(tree, 'sessionId') == session, 'ordering a pet reopened the panel')
    tree, first = read_book(ctx, tree)
    check.see('book.page1', first)
    check.expect(first == [f'Pet {number:02d}' for number in range(1, 37)], f'the first menu page lists {len(first)} pets, wanted Pet 01-36')
    tree = turn_server_page(ctx, tree, 1)
    tree, later = read_book(ctx, tree)
    check.see('book.page2', later)
    check.expect(later == ['Pet 37'] and state_of(tree, 'sessionId') == session, f'the arrows did not reach Pet 37 alone ({later})')
    tree = turn_server_page(ctx, first_leaf(ctx, tree), -1)
    tree, back = read_book(ctx, tree)
    check.expect(back == first, 'leaf:previous did not return to Pets 01-36')
    press(ctx, widget(tree, 'back'))
    check.expect(ui(ctx).get('screen') != 'panel', 'back did not close the panel')
    flag: str = fetch_flag(ctx)
    role: str = pet_role(ctx, 'Pet 01')
    check.see('fetchFlag', flag)
    check.see('pet01Role', role)
    check.expect(re.search(r':\s*0b?\s*$', flag) is not None or 'false' in flag.lower(), 'the player fetch flag is not off')
    check.expect('GUARD_OWNER' in role, f'Pet 01 role is {role!r}, wanted GUARD_OWNER')
    return check.result(screenshot=picture)
