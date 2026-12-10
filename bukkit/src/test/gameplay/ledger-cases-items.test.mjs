import test from 'node:test'
import assert from 'node:assert/strict'
import { existsSync, readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { FAMILIES, STAND_INS, caseFiles, kinds, routeOf } from './ledger-cases-items.mjs'
import {
    CONTAINER_SLOTS, concreteItem, conservation, containerSlots, countProbe, countSnbt, interactionOf, itemSpec, matchesBot,
    parseExecuteCount, parseSnbtItems, recipesUsing, slotMap, tallyTotal, windowKind, botItemSig, botItemState, giveTarget, recordControl, controlOf, stepValue, twinControl,
} from './ledger-item-actions.mjs'
import { ownerIds } from './ledger-item-bespoke.mjs'
import { OBTAINERS, pairOfItem } from './ledger-item-extra.mjs'
import { uuidInts } from './ledger-item-actions.mjs'
import { recipeCells, holdsItem } from './ledger-item-families.mjs'

const ledgerPath = fileURLToPath(new URL('../../../../build/proof/ledger.json', import.meta.url))
const itemsPath = fileURLToPath(new URL('../../../../build/proof/items.json', import.meta.url))
const ledger = existsSync(ledgerPath) ? JSON.parse(readFileSync(ledgerPath, 'utf8')).filter(entry => entry.kind === 'item-interaction') : []

test('module declares its kind and case files', () => {
    assert.deepEqual(kinds, ['item-interaction'])
    assert.ok(caseFiles({}).every(file => file.startsWith('bukkit/src/test/gameplay/')))
    assert.ok(caseFiles({}).includes('bukkit/src/test/gameplay/ledger-item-actions.mjs'))
})

test('every item-interaction ledger id maps to a family, a bespoke case, a real-client note or a stated blocker', { skip: ledger.length === 0 }, () => {
    const unmapped = ledger.filter(entry => !routeOf(interactionOf(entry.id))).map(entry => entry.id)
    assert.deepEqual(unmapped, [])
})

test('every family function is registered once and all guard ids of the ledger use a real function', () => {
    for (const [name, run] of Object.entries(FAMILIES)) assert.equal(typeof run, 'function', name)
    assert.equal(routeOf('guard_anvil').kind, 'family')
    assert.equal(routeOf('bp_worn_layer').kind, 'blocked')
    assert.equal(routeOf('not_an_id'), null)
})

test('interactionOf takes the last segment of ids with variant suffixes', () => {
    assert.equal(interactionOf('adapt:backpack#slots#bp_open_main'), 'bp_open_main')
    assert.equal(interactionOf('adapt:experience_orb#orb_right_click'), 'orb_right_click')
})

test('concreteItem resolves ledger patterns to one give target', () => {
    assert.deepEqual(concreteItem('adapt:backpack#bundle'), { id: 'adapt:crafting/backpack', variant: 'bundle', family: 'backpack' })
    assert.equal(concreteItem('golemancy:core/<guardian|gatherer>').id, 'golemancy:core/guardian')
    assert.equal(concreteItem('golemancy:rune/<swiftness|might>/<1-3>').id, 'golemancy:rune/swiftness/1')
    assert.deepEqual({ ...concreteItem('golemancy:dormant_golem (frost|copper|iron|bone)') }, { id: 'golemancy:dormant_golem', variant: 'frost', family: null })
    assert.equal(concreteItem('adapt:swords/tool/whetstone[/serrated|weighted|keen]').id, 'adapt:swords/tool/whetstone')
    assert.equal(concreteItem('adapt:chalk/straightedge|polyline|compass|arc_bow').id, 'adapt:chalk/straightedge')
    assert.equal(concreteItem('adapt:mutated/rift/adapt/tragoul/banked_bone_globe|banked_blood_globe').id, 'adapt:mutated/rift/adapt/tragoul/banked_bone_globe')
})

test('every ledger item resolves to a concrete id without pattern characters', { skip: ledger.length === 0 }, () => {
    for (const entry of ledger) assert.doesNotMatch(concreteItem(entry.item).id, /[<>|\[\]()# ]/, entry.item)
})

test('slot maps cover every container window the families open', () => {
    for (const type of ['furnace', 'blast_furnace', 'smoker', 'brewing_stand', 'enchantment', 'anvil', 'grindstone', 'smithing', 'stonecutter', 'loom', 'cartography_table', 'crafting', 'crafter', 'merchant', 'hopper']) {
        assert.ok(slotMap(`minecraft:${type}`).inventoryStart > 0, type)
    }
    assert.equal(windowKind('minecraft:crafter_3x3'), 'crafter')
    assert.deepEqual(slotMap('minecraft:furnace'), { inputs: [0, 1], results: [2], inventoryStart: 3 })
    assert.deepEqual(containerSlots('minecraft:anvil'), [0, 1, 2])
    assert.equal(CONTAINER_SLOTS.crafting.results[0], 0)
    assert.throws(() => slotMap('minecraft:nope'))
})

test('conservation arithmetic flags gains, losses and forbidden locations', () => {
    const before = { inventory: 3, cursor: 0, window: 0, ground: 0, containers: {} }
    assert.equal(tallyTotal({ inventory: 1, cursor: 1, window: 1, ground: 1, containers: { a: 2, b: 3 } }), 9)
    assert.ok(conservation(before, { ...before, inventory: 2, cursor: 1 }).ok)
    assert.ok(conservation(before, { ...before, inventory: 2 }, { expectedDelta: -1 }).ok)
    const lost = conservation(before, { ...before, inventory: 2 })
    assert.equal(lost.ok, false)
    assert.match(lost.violations[0], /lost 1/)
    const duplicated = conservation(before, { ...before, ground: 1 })
    assert.match(duplicated.violations[0], /duplicated 1/)
    const inside = conservation(before, { ...before, inventory: 2, containers: { furnace: 1 } }, { forbidden: ['containers.furnace'] })
    assert.equal(inside.ok, false)
    assert.match(inside.violations.join(), /forbidden location containers.furnace/)
})

test('probe counting matches the Adapt id of custom stacks and name plus material of plain ones', () => {
    const probe = { inventory: [
        { slot: 0, id: 'adapt:a', custom: true, material: 'minecraft:snowball', count: 2 },
        { slot: 1, id: 'minecraft:snowball', custom: false, material: 'minecraft:snowball', count: 9 },
        { slot: 2, id: 'adapt:b', custom: true, material: 'minecraft:snowball', count: 4 },
        { slot: 3, id: 'minecraft:white_wool', custom: false, material: 'minecraft:white_wool', count: 5, name: 'Elevator' },
    ], cursor: { id: 'adapt:a', custom: true, material: 'minecraft:snowball', count: 1 } }
    assert.deepEqual(countProbe(itemSpec({ probeId: 'adapt:a', isCustom: true }), probe), { inventory: 2, cursor: 1 })
    assert.deepEqual(countProbe(itemSpec({ probeId: 'minecraft:snowball', isCustom: false }), probe), { inventory: 9, cursor: 0 })
    assert.deepEqual(countProbe(itemSpec({ probeId: 'minecraft:white_wool', isCustom: false, name: 'Elevator' }), probe), { inventory: 5, cursor: 0 })
    assert.deepEqual(countProbe(itemSpec({ probeId: 'minecraft:white_wool', isCustom: false, name: 'Other' }), probe), { inventory: 0, cursor: 0 })
})

test('give targets come from the obtain text, golemancy ids and explicit overrides', () => {
    assert.deepEqual(giveTarget('adapt:backpack#bundle', ''), { give: 'crafting/backpack', variant: null, mode: 'bundle' })
    assert.equal(giveTarget('adapt:experience_orb', 'Command: x; /adapt give engine/experience_orb/<skill> (GiveCatalog)').give, 'engine/experience_orb/pickaxe')
    assert.deepEqual(giveTarget('adapt:swords/tool/whetstone[/serrated|weighted|keen]', '... /adapt give swords/tool/whetstone[/serrated]'), { give: 'swords/tool/whetstone', variant: 'keen' })
    assert.equal(giveTarget('adapt:mutated/rift/adapt/tragoul/banked_bone_globe|banked_blood_globe', '/adapt give mutated/rift/adapt/tragoul/banked_bone_globe|x').give, 'mutated/rift/adapt/tragoul/banked_bone_globe')
    assert.equal(giveTarget('golemancy:core/<guardian|gatherer>', '').give, 'golemancy:core/guardian')
    assert.equal(giveTarget('golemancy:dormant_golem (frost|copper)', '').give, null)
    assert.equal(giveTarget('adapt:architect/elevator', 'no give').give, 'architect/elevator')
    assert.equal(giveTarget('adapt:chalk/straightedge|polyline', 'No longer craftable').give, null)
})

test('every ledger item has a give path or an obtainer', { skip: ledger.length === 0 }, () => {
    const items = JSON.parse(readFileSync(itemsPath, 'utf8')).items
    const missing = []
    for (const item of items) {
        const target = giveTarget(item.id, item.obtain)
        if (!target.give && !OBTAINERS[concreteItem(item.id).id]) missing.push(item.id)
    }
    // The retired chalk wands have no player path; the fixture obtainer gives one as an old save holds it.
    assert.deepEqual(missing, [])
})

test('mutation tool ids name their pair and uuids become int arrays', () => {
    assert.deepEqual(pairOfItem('adapt:mutated/crafting/adapt/pickaxe/chisel'), { lead: 'crafting', partner: 'pickaxe' })
    assert.equal(pairOfItem('adapt:chalk/wand'), null)
    assert.equal(uuidInts('00000001-0000-0002-8000-000000000003'), '[I;1,2,-2147483648,3]')
})

test('bot item identity survives state changes, state does not', () => {
    const first = { name: 'snowball', components: [{ type: 'custom_data', data: { value: { id: { value: 'orb' }, charge: { value: 1 } } } }] }
    const second = { name: 'snowball', components: [{ type: 'custom_data', data: { value: { id: { value: 'orb' }, charge: { value: 7 } } } }] }
    assert.equal(botItemSig(first), botItemSig(second))
    assert.notEqual(botItemState(first), botItemState(second))
})

const furnaceData = 'Items: [{Slot: 0b, id: "minecraft:snowball", count: 3, components: {"minecraft:custom_data": {"adapt:item": "orb"}}}, {Slot: 1b, id: "minecraft:snowball", count: 5}, {Slot: 2b, id: "minecraft:coal", count: 8}]'

test('SNBT item lists parse into slot, id, count and raw text', () => {
    const items = parseSnbtItems(furnaceData)
    assert.deepEqual(items.map(entry => [entry.slot, entry.id, entry.count]), [[0, 'minecraft:snowball', 3], [1, 'minecraft:snowball', 5], [2, 'minecraft:coal', 8]])
    assert.deepEqual(parseSnbtItems('Found no elements matching Items'), [])
})

test('SNBT counting separates the custom stack from a vanilla stack of the same material', () => {
    const spec = itemSpec({ material: 'snowball', markers: ['adapt:item'] })
    assert.equal(countSnbt(spec, furnaceData), 3)
    assert.equal(countSnbt(itemSpec({ material: 'snowball' }), furnaceData), 8)
    assert.equal(holdsItem(spec, furnaceData), true)
    assert.equal(holdsItem(spec, 'Items: []'), false)
})

test('execute counts and bot item identity', () => {
    assert.equal(parseExecuteCount('Test passed, count: 4'), 4)
    assert.equal(parseExecuteCount('Test passed. Count: 6'), 6)
    assert.equal(parseExecuteCount('Test failed'), 0)
    const item = { name: 'snowball', count: 1, components: [{ type: 'custom_data', data: { id: 'x' } }] }
    const spec = itemSpec({ material: 'snowball', sig: botItemSig(item) })
    assert.equal(matchesBot(spec, item), true)
    assert.equal(matchesBot(spec, { name: 'snowball', count: 1, components: [] }), false)
})

test('registry recipe search and grid cells', () => {
    const registry = {
        itemsByName: { snowball: { id: 1 }, snow_block: { id: 2 } },
        items: { 1: { name: 'snowball' }, 2: { name: 'snow_block' } },
        recipes: { 2: [{ inShape: [[1, 1], [1, 1]], result: { id: 2, count: 1 } }] },
    }
    const found = recipesUsing(registry, 'snowball')
    assert.equal(found.length, 1)
    assert.equal(found[0].result, 'snow_block')
    assert.deepEqual(recipeCells(registry, found[0]), ['snowball', 'snowball', null, 'snowball', 'snowball', null, null, null, null])
    assert.deepEqual(recipesUsing(registry, 'nothing'), [])
})

test('owner adaptation resolution reads interaction sources and upgrade names', () => {
    const matrix = { adaptations: [{ class: 'CraftingBackpacks', name: 'adapt:crafting/backpacks' }] }
    const upgrades = [{ class: 'ApexPredator', name: 'adapt:hunter/upgrade/apex_predator' }]
    const backpack = { id: 'adapt:backpack#slots', obtain: 'Crafting > Backpacks (lvl 1)', interactions: [{ id: 'bp_open_main', source: 'content/x/CraftingBackpacks.java:on(PlayerInteractEvent)' }] }
    assert.deepEqual(ownerIds(backpack, 'bp_open_main', matrix, upgrades), ['adapt:crafting/backpacks'])
    const compass = { id: 'c', obtain: 'Upgrade Apex Predator (Hunter) lvl1: shapeless', interactions: [{ id: 'tc_right', source: 'content/x/TrackersCompass.java:use' }] }
    assert.deepEqual(ownerIds(compass, 'tc_right', matrix, upgrades), ['adapt:hunter/upgrade/apex_predator'])
    assert.deepEqual(ownerIds(null, 'x', matrix, upgrades), [])
})

test('recordControl computes differs from one measure observed on both runs, never from a claimed flag', () => {
    const env = { steps: [] }
    const control = recordControl(env, { measure: 'crafting grid result', positive: 'leather_horse_armor', negative: 'none' })
    assert.deepEqual(control, { ran: true, setupOk: true, measure: 'crafting grid result', positive: 'leather_horse_armor', negative: 'none', differs: true })
    assert.equal(env.control, control)
    assert.equal(env.steps.at(-1).label, 'negative control')
    assert.equal(recordControl({ steps: [] }, { measure: 'm', positive: 1, negative: 1, differs: true }).differs, false)
    for (const missing of [null, undefined, new Error('probe failed')]) {
        assert.equal(controlOf({ measure: 'm', positive: 2, negative: missing }).differs, false)
        assert.equal(controlOf({ measure: 'm', positive: missing, negative: 0 }).differs, false)
    }
    const failedSetup = controlOf({ measure: 'm', positive: 2, negative: 0, setupOk: false })
    assert.equal(failedSetup.setupOk, false)
    assert.equal(failedSetup.differs, false)
})

test('twinControl reads the same step of both runs and rejects a twin that never reached an assertion of the real run', () => {
    const count = (before, after, extra = {}) => ({ before: { inventory: before }, after: { inventory: after }, ...extra })
    const real = [{ label: 'item ready', ok: true }, { label: 'click into furnace', ok: true, ...count(1, 1) }, { label: 'hotbar unchanged', ok: true }]
    const vanillaMoved = [{ label: 'item ready', ok: true }, { label: 'click into furnace', ok: false, forbiddenHeld: 1, ...count(1, 1) }]
    const moved = twinControl(real, vanillaMoved)
    assert.deepEqual([moved.setupOk, moved.differs, moved.measure], [true, true, 'click into furnace'])
    assert.deepEqual([moved.positive, moved.negative], [{ totalDelta: 0, forbiddenHeld: 0 }, { totalDelta: 0, forbiddenHeld: 1 }])
    assert.deepEqual(stepValue({ label: 'x', ok: true }), { holds: true })

    const unknownStep = twinControl(real, [{ label: 'learned owner ready', ok: false }])
    assert.deepEqual([unknownStep.setupOk, unknownStep.differs], [false, false])
    const threw = twinControl(real, [{ label: 'item ready', ok: true }], { error: 'item not in inventory to select' })
    assert.deepEqual([threw.setupOk, threw.differs, threw.setupError], [false, false, 'item not in inventory to select'])
    const blocked = twinControl(real, [], { blocked: 'no recipe' })
    assert.deepEqual([blocked.setupOk, blocked.differs], [false, false])
    const same = twinControl(real, real)
    assert.deepEqual([same.setupOk, same.differs, same.measure], [true, false, 'hotbar unchanged'])
    const finalFails = twinControl(real, [...real.slice(0, 2), { label: 'hotbar unchanged', ok: false }])
    assert.deepEqual([finalFails.setupOk, finalFails.differs], [true, true])

    const absence = [{ label: 'a player without Backpacks opens nothing', ok: true }]
    const learned = twinControl(absence, [{ label: 'a player without Backpacks opens nothing', ok: false }], { twinIsPositive: true })
    assert.deepEqual([learned.positive, learned.negative, learned.differs], [{ holds: false }, { holds: true }, true])
})

test('a passing item case forwards the control its case recorded; only cases with a learned/unlearned pair record one, every other pass gets a generated control', () => {
    const read = name => readFileSync(fileURLToPath(new URL(name, import.meta.url)), 'utf8')
    assert.match(read('./ledger-cases-items.mjs'), /if \(env\.control\) return \{ status: 'pass', evidence: \{ \.\.\.evidence, control: env\.control \} \}/)
    const callers = []
    for (const file of ['./ledger-item-bespoke.mjs', './ledger-item-extra.mjs', './ledger-item-families.mjs']) {
        let current = null
        for (const line of read(file).split('\n')) {
            const name = line.match(/^ {4}async '?([a-z_]+)'?\(env\)/)?.[1] ?? line.match(/^(?:export )?async function ([A-Za-z_]+)\(/)?.[1]
            if (name) current = name
            if (/recordControl\(env/.test(line)) callers.push(current)
        }
    }
    // gl_release pairs the teleport with the same grapple left alone: the release on teleport works for anyone.
    // The open-window backpack guards need Backpacks to open the window at all, so an unlearned twin never reaches them: each
    // pairs the gesture with the same gesture on the closed backpack (drop, swap) or without the held-slot change (scroll).
    // The slots-mode drag pairs with the same drag in bundle mode, where it is cancelled.
    // Break and explosion handlers of placed anchors, shrines and scarecrow posts work whoever holds the owner, so each pairs
    // the placed block with a plain block of the same material broken (or blasted) the same way.
    // Golem gestures work for anyone holding the item, so each pairs it with the same gesture holding a plain stack (crook clicks,
    // reveal, dormant placement, node panel) or with the one gesture that does act (a crook sneak-attack removes a node).
    assert.deepEqual(callers.sort(), ['bomb_launch', 'bp_craft', 'bp_drop_open', 'bp_hotbar_scroll', 'bp_slots_mode_drag', 'bp_swap_open', 'crook_entity',
        'crook_sneak_air', 'dg_place', 'gl_release', 'gl_reveal', 'node_break', 'node_open', 'ra_break', 'sc_break', 'ts_break', 'ts_explode'])
})

test('every guard family with a gesture has a vanilla stand-in for its negative control', () => {
    for (const name of Object.keys(STAND_INS)) assert.ok(FAMILIES[name], `${name} is a family`)
    for (const name of Object.keys(FAMILIES)) {
        if (name === 'tool_underlevel' || name === 'tool_crafter') continue
        assert.ok(STAND_INS[name], `${name} has a stand-in item`)
    }
})

test('anvil, backpack death and backpack logout route to the lifecycle cases', async () => {
    const lifecycle = await import('./ledger-item-lifecycle.mjs')
    assert.equal(routeOf('guard_anvil').run, lifecycle.guardAnvil)
    assert.equal(routeOf('bp_death').run, lifecycle.bpDeath)
    assert.equal(routeOf('bp_logout').run, lifecycle.bpLogout)
    assert.ok(caseFiles({}).includes('bukkit/src/test/gameplay/ledger-item-lifecycle.mjs'))
})

test('enchantmentsOf reads only the enchantments component, so an item that ships enchanted compares equal to itself', async () => {
    const { enchantmentsOf } = await import('./ledger-item-families.mjs')
    const glint = { name: 'snowball', components: [{ type: 'enchantments', data: { levels: { 1: 1 } } }, { type: 'custom_data', data: { enchantments_note: 1 } }] }
    const plain = { name: 'iron_sword', components: [{ type: 'custom_data', data: { enchantments: 'text only' } }] }
    assert.equal(enchantmentsOf(null), '')
    assert.equal(enchantmentsOf(plain), '')
    assert.notEqual(enchantmentsOf(glint), '')
    assert.equal(enchantmentsOf(glint), enchantmentsOf({ ...glint }))
})

test('solidSpawns ignores effect entities, players and entities first seen outside the arena', async () => {
    const { solidSpawns } = await import('./ledger-item-families.mjs')
    const env = { origin: { x: 10, y: 64, z: 10 }, spawned: [
        { type: 'block_display', position: '(10.5, 64, 10.5)' },
        { type: 'player', position: '(11, 64, 11)' },
        { type: 'arrow', position: '(30.2, 65.6, 10)' },
        { type: 'snowball', position: '(10.5, 65.5, 10.5)' },
        { type: 'item', position: '(14.5, 64, 10.5)' },
    ] }
    assert.deepEqual(solidSpawns(env, 0).map(entry => entry.type), ['snowball', 'item'])
})

test('right-click spend rows name real item-interaction ids and are read only for the item itself', async () => {
    const cases = JSON.parse(readFileSync(fileURLToPath(new URL('./ledger-item-cases.json', import.meta.url)), 'utf8'))
    for (const [id, use] of Object.entries(cases.rightClickSpends ?? {})) {
        assert.match(id, /^adapt:[^#]+#guard_(consume|place|insert_block)$/)
        assert.ok(typeof use === 'string' && use.length > 0)
        if (ledger.length) assert.ok(ledger.some(entry => entry.id === id), `${id} is in the ledger`)
    }
})
