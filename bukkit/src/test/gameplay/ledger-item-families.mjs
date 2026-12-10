import {
    at, block, blockAtPosition, buildArena, check, checkConserved, click, closeWindow, countBotInventory, countByMaterial, countGround, countProbe,
    dataGetBlock, dataGetBlockItems, dataGetEntity, depositGestures, dropHeld, equipOffhand, giveItem, giveVanilla, matchesBot, moveToSlot, op,
    openBlockWindow, openEntityWindow, probe, recipesUsing, record, parseSnbtItems as parseItems, rightClickAir, rightClickBlock, rightClickEntity, selectItemInHotbar, setBlock,
    serverTicks, settle, setupPhase, finishSetup, shiftClick, slotMap, snapshot, summon, ticks, untilBlock, untilEntity, windowSlotOfItem, countSnbt, qaCall,
    ProofFailure, evidenceOf,
} from './ledger-item-actions.mjs'
import { pick } from './vanilla-clicks.mjs'
import cases from './ledger-item-cases.json' with { type: 'json' }

/** Spawns that are effects or markers rather than items, mobs or projectiles. */
const FX_TYPES = /display|marker|interaction|particle|area_effect|lightning/
/** Every family gesture happens inside the arena; an entity first seen farther out was tracked in, not made by the gesture. */
const SPAWN_RADIUS = 8
const spawnedNear = (env, entry) => {
    const found = String(entry.position ?? '').match(/(-?[\d.e-]+),\s*(-?[\d.e-]+),\s*(-?[\d.e-]+)/)
    if (!found || !env.origin) return true
    const [x, y, z] = found.slice(1).map(Number)
    return Math.hypot(x - env.origin.x, y - env.origin.y, z - env.origin.z) <= SPAWN_RADIUS
}
export const solidSpawns = (env, from) => env.spawned.slice(from)
    .filter(entry => !FX_TYPES.test(String(entry.type)) && entry.type !== 'player' && spawnedNear(env, entry))

const posKey = position => `${position.x} ${position.y} ${position.z}`

/**
 * Natural hostiles and their arrows near the arena. A skeleton that kills the actor mid-case closes the window, drops the inventory
 * and refills food, which reads as a lost item or a meal. #undead covers the skeletons, zombies and phantoms.
 */
const STRAYS = ['#minecraft:arrows', '#minecraft:undead', 'minecraft:creeper', 'minecraft:spider', 'minecraft:cave_spider', 'minecraft:witch', 'minecraft:enderman', 'minecraft:slime']
// `execute ... run kill` sends no reply when nothing matches, so a miss waits out the whole timeout; a kill replies within a tick.
const STRAY_KILL_TIMEOUT_MS = 400

/**
 * A setup call to the qa fixture. A refused reply (or one of the `allow` refusals missing) fails the case as a setup failure,
 * so no case runs on a player the fixture did not prepare. Pass `{ allow: ['REASON'] }` last for a refusal that still leaves
 * the wanted state, such as NOT_MUTATED from an unmutate with nothing mutated.
 */
export async function qaSetup(env, method, ...args) {
    const last = args.at(-1)
    const allow = last && typeof last === 'object' && Array.isArray(last.allow) ? args.pop().allow : []
    const reply = await qaCall(env, method, ...args)
    if (reply?.ok === true || allow.includes(reply?.refused)) return reply
    const label = `setup: qa ${method} ${args.join(' ')} is accepted`
    record(env, label, { reply, ok: false })
    throw new ProofFailure(label, evidenceOf(env), { setup: true, label })
}

/**
 * Sets every adaptation id to `level` through qa learn, passing again over the refused ones while a pass makes progress (a child
 * is refused until its parent is in; a parent cannot be unlearned under a child). Any id still refused fails setup.
 */
export async function learnEvery(env, ids, level) {
    let pending = [...ids]
    for (let progressed = true; pending.length > 0 && progressed;) {
        const refused = []
        for (const id of pending) if ((await qaCall(env, 'learn', id, level))?.ok !== true) refused.push(id)
        progressed = refused.length < pending.length
        pending = refused
    }
    if (pending.length > 0) await qaSetup(env, 'learn', pending[0], level)
}

/** Learns Golemancy adaptations by name at one level; Bone Frame also needs Skeletal Servant, a Trag'oul adaptation. */
export async function learnGolemancyNames(env, names, level) {
    if (names.includes('bone_frame')) await qaSetup(env, 'skill', 'tragoul', 30)
    // Masterwork needs Animus Binding at 5 and Runic Augments at 3; every other Golemancy requirement is Animus Binding at 1 or 2, Node Weaving 1 or Copper Frame 1.
    const deep = names.includes('masterwork')
    if (deep) await qaSetup(env, 'learn', 'adapt:golem/animus_binding', 5)
    const ids = names.filter(name => !(deep && name === 'animus_binding')).map(name => `adapt:golem/${name}`)
    await learnEvery(env, names.includes('bone_frame') ? ['adapt:tragoul/skeletal_servant', ...ids] : ids, level)
}

/**
 * Empty inventory, arena, no hostiles nearby, item selected in hotbar slot 0. A vanilla stand-in control runs without a reset, so
 * the clear keeps the real run's leftovers out of it.
 */
export async function prepare(env, { amount = 1, offhand = false, setup = null } = {}) {
    await setupPhase(env, async () => {
        await op(env, `/clear ${env.name}`, /Removed|No items/i)
        await buildArena(env)
        for (const type of STRAYS) {
            await op(env, `/execute at ${env.name} run kill @e[type=${type},tag=!${env.tag},distance=..64]`, /Killed|No entity|No entities/, STRAY_KILL_TIMEOUT_MS).catch(() => {})
        }
        await giveItem(env, amount)
        await selectItemInHotbar(env, 0)
        if (offhand) await equipOffhand(env)
        if (setup) await setup()
    })
    await finishSetup(env)
}

/** Dispenser family also covers the two-viewer way. */
/** Holds the custom item anywhere in a block's or entity's printed data. */
export function holdsItem(spec, text) {
    const raw = String(text ?? '')
    if (!raw.includes(spec.material)) return false
    return (spec.markers ?? []).every(marker => raw.includes(marker))
}

async function levels(env, amount) {
    await op(env, `/xp set ${env.name} ${amount} levels`, /Set .* experience|Set experience/)
}

// ---------------------------------------------------------------------------------------------------------------------
// Furnace family
// ---------------------------------------------------------------------------------------------------------------------

const FURNACES = ['furnace', 'blast_furnace', 'smoker']

async function preloadSlot(env, position, slot, material, count) {
    await op(env, `/item replace block ${posKey(position)} container.${slot} with minecraft:${material} ${count}`, /Replaced|Could not/)
}

/** Click, shift-click, number-key, off-hand swap and drag the item toward each furnace input; none may leave it inside. */
async function furnaceWindowCase(env, kind, targets, preload) {
    const position = await setBlock(env, 2, 0, 0, `minecraft:${kind}[facing=west]`)
    await untilBlock(env, position, kind)
    for (const [slot, material, count] of preload) await preloadSlot(env, position, slot, material, count)
    const window = await openBlockWindow(env, position, new RegExp(kind))
    const before = await snapshot(env, { blocks: { [kind]: position } })
    const tried = await depositGestures(env, targets)
    await ticks(env, 50)
    const inside = slotMap(window.type).inputs.concat(slotMap(window.type).results).map(slot => window.slots[slot]).filter(item => matchesBot(env.item, item)).reduce((sum, item) => sum + item.count, 0)
    const after = await snapshot(env, { blocks: { [kind]: position } })
    // The label stays the same for the item and its stand-in: the negative control pairs the two runs by label.
    check(env, inside === 0, `${kind}: the item sits in no furnace slot after the deposit gestures`, { item: env.item.id, inside, tried })
    checkConserved(env, `${kind}: custom item count conserved`, before, after, { forbidden: ['window', `containers.${kind}`] })
    const resultStack = window.slots[2]
    check(env, !resultStack || matchesBot(env.item, resultStack) === false, `${kind}: no cooked or burned product in the result slot`, { result: resultStack?.name ?? null })
    await settle(env)
    return { kind, tried: tried.length }
}

export async function guardClickIntoFurnace(env) {
    await prepare(env, { amount: 3 })
    for (const kind of FURNACES) await furnaceWindowCase(env, kind, [0, 1], [])
}

export async function guardSmeltOrFuel(env) {
    await prepare(env, { amount: 3 })
    for (const kind of FURNACES) {
        await furnaceWindowCase(env, kind, [0], [[1, 'coal', 8]])
        await furnaceWindowCase(env, kind, [1], [[0, 'beef', 8]])
    }
}

async function feedChest(env, chestPosition) {
    const window = await openBlockWindow(env, chestPosition, /generic_9x3|chest/)
    const from = windowSlotOfItem(env, window)
    check(env, from >= 0, 'item present in the player inventory to feed the source chest')
    await shiftClick(env, from)
    await ticks(env, 3)
    await closeWindow(env)
}

/** chest -> hopper -> target. The hopper may keep the item; the target must never receive it. */
async function hopperChain(env, { label, targetPosition, hopperPosition, chestPosition, targetBlock }) {
    if (countProbe(env.item, await probe(env)).inventory === 0) await giveItem(env, 3)
    await selectItemInHotbar(env, 0)
    const before = await snapshot(env, { blocks: {} })
    await feedChest(env, chestPosition)
    await ticks(env, 90)
    const blocks = { chest: chestPosition, hopper: hopperPosition, target: targetPosition }
    const after = await snapshot(env, { blocks })
    const targetData = await dataGetBlock(env, targetPosition)
    check(env, !holdsItem(env.item, targetData) || targetBlock === 'noEntity', `${label}: target ${targetBlock} data never lists the item`, { targetData: targetData.slice(0, 300) })
    checkConserved(env, `${label}: item count conserved across chest, hopper and target`, before, after, { forbidden: ['containers.target'] })
}

export async function guardHopperIntoFurnace(env) {
    await prepare(env, { amount: 3 })
    let z = -4
    for (const kind of FURNACES) {
        const target = await setBlock(env, 2, 0, z, `minecraft:${kind}`)
        const hopper = await setBlock(env, 2, 1, z, 'minecraft:hopper[facing=down]')
        const chest = await setBlock(env, 2, 2, z, 'minecraft:chest')
        await untilBlock(env, chest, 'chest')
        await hopperChain(env, { label: `top hopper into ${kind}`, targetPosition: target, hopperPosition: hopper, chestPosition: chest, targetBlock: kind })
        z += 2
        if (env.bot.currentWindow) await closeWindow(env)
    }
    const side = await setBlock(env, 2, 0, 3, 'minecraft:furnace')
    const sideHopper = await setBlock(env, 3, 0, 3, 'minecraft:hopper[facing=west]')
    const sideChest = await setBlock(env, 3, 1, 3, 'minecraft:chest')
    await untilBlock(env, sideChest, 'chest')
    await hopperChain(env, { label: 'side hopper into furnace fuel slot', targetPosition: side, hopperPosition: sideHopper, chestPosition: sideChest, targetBlock: 'furnace' })
}

const TAKES_ITEM = [
    ['jukebox', 'minecraft:jukebox'],
    ['lectern', 'minecraft:lectern[facing=north]'],
    ['composter', 'minecraft:composter'],
    ['chiseled_bookshelf', 'minecraft:chiseled_bookshelf[facing=west]'],
    ['decorated_pot', 'minecraft:decorated_pot'],
    ['campfire', 'minecraft:campfire'],
]

const stateOf = (env, position) => {
    const found = blockAtPosition(env, position)
    return found ? `${found.name}${JSON.stringify(found.getProperties?.() ?? {})}` : 'unloaded'
}

export async function guardHopperIntoTakesItemBlock(env) {
    await prepare(env, { amount: 4 })
    let z = -5
    for (const [name, state] of TAKES_ITEM) {
        const target = await setBlock(env, 3, 0, z, state)
        const hopper = await setBlock(env, 2, 0, z, 'minecraft:hopper[facing=east]')
        const chest = await setBlock(env, 2, 1, z, 'minecraft:chest')
        await untilBlock(env, chest, 'chest')
        const stateBefore = stateOf(env, target)
        const before = await snapshot(env)
        await feedChest(env, chest)
        await ticks(env, 90)
        const data = await dataGetBlock(env, target)
        check(env, !holdsItem(env.item, data), `hopper into ${name}: target data never lists the item`, { data: data.slice(0, 300) })
        check(env, stateOf(env, target) === stateBefore, `hopper into ${name}: block state unchanged`, { before: stateBefore, after: stateOf(env, target) })
        const after = await snapshot(env, { blocks: { chest, hopper, target } })
        checkConserved(env, `hopper into ${name}: count conserved`, before, after, { forbidden: ['containers.target'] })
        z += 2
    }
}

export async function guardInsertBlock(env) {
    const targets = [...TAKES_ITEM, ['flower_pot', 'minecraft:flower_pot'], ['cauldron', 'minecraft:cauldron']]
    // An item with its own right-click use is thrown or redeemed wherever the block passes the click through (an empty jukebox with a non-disc, a lectern without a book).
    const ownUse = rightClickSpend(env, 1) !== 0
    await prepare(env, { amount: ownUse ? targets.length + 1 : 1 })
    // One row inside the cleared arena (z -6..6): a target past its edge sits on lane terrain, where outside water can flow onto it.
    let z = -4
    for (const [name, state] of targets) {
        const position = await setBlock(env, 3, 0, z, state)
        await untilBlock(env, position, state.replace(/^minecraft:/, '').split('[')[0])
        const stateBefore = stateOf(env, position)
        const dataBefore = await dataGetBlock(env, position)
        // A stack thrown by the previous click lies on the ground and is picked back up mid-check: clear it first.
        await op(env, `/kill @e[type=minecraft:item,distance=..20]`, /Killed|No entity|No entities/).catch(() => {})
        const before = await snapshot(env)
        await selectItemInHotbar(env, 0)
        await rightClickBlock(env, position, { face: { x: -1, y: 0, z: 0 } })
        await ticks(env, 6)
        const dataAfter = await dataGetBlock(env, position)
        const after = await snapshot(env)
        check(env, !holdsItem(env.item, dataAfter), `right-click ${name}: block never stores the item`, { dataAfter: dataAfter.slice(0, 300) })
        check(env, stateOf(env, position) === stateBefore && dataAfter === dataBefore, `right-click ${name}: block unchanged`, { stateBefore, stateAfter: stateOf(env, position) })
        if (ownUse) {
            const spent = after.inventory - before.inventory
            check(env, spent === 0 || spent === -1, `right-click ${name}: at most the item's own use spends one, the block takes nothing`, { before: before.inventory, after: after.inventory })
            checkConserved(env, `right-click ${name}: only the item's own use spends`, before, after, { expectedDelta: spent })
            check(env, countBotInventory(env) === after.inventory, `right-click ${name}: client sees the same stack`, { client: countBotInventory(env), server: after.inventory })
        } else {
            checkConserved(env, `right-click ${name}: item stays in hand`, before, after)
            check(env, countBotInventory(env) === before.inventory, `right-click ${name}: client sees the same stack`, { client: countBotInventory(env), server: before.inventory })
        }
        z += 1
    }
}

const FRAME_TARGETS = [
    ['item_frame', 'minecraft:item_frame', '{Facing:4b}', 'Item'],
    ['glow_item_frame', 'minecraft:glow_item_frame', '{Facing:4b}', 'Item'],
    ['armor_stand', 'minecraft:armor_stand', '{}', 'HandItems'],
    ['allay', 'minecraft:allay', '{NoAI:1b}', 'HandItems'],
]

export async function guardItemFrameArmorStandAllay(env) {
    await prepare(env, { amount: 2 })
    await setBlock(env, 5, 1, 0, 'minecraft:stone')
    for (const [name, type, nbt, path] of FRAME_TARGETS) {
        await summon(env, type, name.includes('frame') ? 4 : 3, 1, 0, nbt)
        const entity = await untilEntity(env, found => found.name === name, `${name} visible to the client`)
        const before = await snapshot(env)
        for (const offhand of [false, true]) {
            if (offhand) await equipOffhand(env)
            await rightClickEntity(env, entity, { offhand })
        }
        await ticks(env, 6)
        const data = await dataGetEntity(env, `@e[tag=${env.tag},type=${type},limit=1]`)
        check(env, !holdsItem(env.item, data), `${name}: entity data never holds the item`, { data: data.slice(0, 400), path })
        const after = await snapshot(env)
        checkConserved(env, `${name}: count conserved`, before, after)
        await selectItemInHotbar(env, 0)
    }
}

export async function guardPlace(env) {
    await prepare(env, { amount: 4 })
    const target = at(env, 3, -1, 0)
    const ground = blockAtPosition(env, target)
    const spot = at(env, 3, 0, 0)
    const placeable = Boolean(env.bot.registry.blocksByName[env.item.material])
    record(env, 'base material placement capability', { material: env.item.material, vanillaBlock: placeable, note: placeable ? 'vanilla would place this item; the guard must stop it' : 'not a vanilla block: the assertions below prove the use placed nothing and the item is conserved, not that a guard stopped a placement' })
    const before = await snapshot(env)
    const spawned = env.spawned.length
    for (const offhand of [false, true]) {
        if (offhand) await equipOffhand(env)
        await env.bot.lookAt(ground.position.offset(0.5, 1, 0.5), true)
        if (offhand) env.bot._client.write('block_place', { hand: 1, location: ground.position, direction: 1, cursorX: 0.5, cursorY: 1, cursorZ: 0.5, insideBlock: false, sequence: 0, worldBorderHit: false })
        else await env.bot.placeBlock(ground, { x: 0, y: 1, z: 0 }).catch(() => {})
        await ticks(env, 6)
    }
    const found = blockAtPosition(env, spot)
    check(env, found.name === 'air', 'nothing placed above the target', { found: found.name, placeable })
    check(env, blockAtPosition(env, at(env, 3, -1, 0)).name === ground.name, 'the target block is unchanged', { target: ground.name })
    check(env, solidSpawns(env, spawned).every(entry => entry.type === 'item'), 'the use created no entity (display effects ignored)', { spawned: solidSpawns(env, spawned) })
    const after = await snapshot(env)
    checkConserved(env, 'placement attempts keep every item', before, after, { expectedDelta: rightClickSpend(env, 2) })
}

export async function guardConsume(env) {
    await prepare(env, { amount: 3 })
    const base = env.bot.registry.itemsByName[env.item.material]
    record(env, 'base material consumability', { material: env.item.material, edibleOrDrinkable: Boolean(base && (env.bot.registry.foodsByName?.[env.item.material] || /potion|milk|honey|stew|soup/.test(env.item.material))), note: 'for a non-consumable base the assertions prove the use consumed nothing and changed no food or effect' })
    // A full stomach would stop vanilla food too, so the actor is hungry before every attempt.
    await op(env, `/effect give ${env.name} minecraft:hunger 20 255 true`, /Applied|effect/i)
    for (let wait = 0; wait < 40 && (await probe(env)).food >= 14; wait++) await ticks(env, 10)
    await op(env, `/effect clear ${env.name} minecraft:hunger`, /Removed|effect/i).catch(() => {})
    const before = await snapshot(env)
    record(env, 'actor hunger before the attempts', { food: before.probe.food, health: before.probe.health })
    const gestures = [false, true]
    for (const offhand of gestures) {
        if (offhand) await equipOffhand(env)
        env.bot.activateItem(offhand)
        await ticks(env, 45)
        env.bot.deactivateItem()
        await ticks(env, 3)
    }
    const after = await snapshot(env)
    // Data keys are not before/after: the control reads a step with both keys as an item count.
    check(env, after.probe.food === before.probe.food, 'food unchanged by eating or drinking',
        { foodBefore: before.probe.food, foodAfter: after.probe.food, healthBefore: before.probe.health, healthAfter: after.probe.health })
    check(env, JSON.stringify(after.probe.effects) === JSON.stringify(before.probe.effects), 'no potion effect applied', { effectsBefore: before.probe.effects, effectsAfter: after.probe.effects })
    checkConserved(env, 'consume attempts keep every item', before, after, { expectedDelta: rightClickSpend(env, gestures.length) })
}

/**
 * Items whose plain right-click is their own documented use, which spends one item per click (an orb redeemed, a snare thrown).
 * The base material is neither edible nor placeable, so each hold-to-eat or place gesture is exactly one such use.
 */
function rightClickSpend(env, gestures) {
    const use = env.item.id === env.entry?.item ? cases.rightClickSpends?.[env.entry.id] : null
    if (!use) return 0
    record(env, 'each gesture is the item\'s own right-click use and spends exactly one', { use, gestures, expectedDelta: -gestures })
    return -gestures
}

export async function guardDispenser(env) {
    await prepare(env, { amount: 3 })
    const dispenser = await setBlock(env, 2, 0, 0, 'minecraft:dispenser[facing=east]')
    const window = await openBlockWindow(env, dispenser, /generic_3x3|dispenser/)
    const from = windowSlotOfItem(env, window)
    await shiftClick(env, from)
    await closeWindow(env)
    const loaded = await snapshot(env, { blocks: { dispenser } })
    check(env, loaded.containers.dispenser > 0, 'dispenser accepts the item through the window (loading is not guarded)', { loaded: loaded.containers })
    const spawnedBefore = env.spawned.length
    for (let pulse = 0; pulse < 3; pulse++) {
        await setBlock(env, 2, 1, 0, 'minecraft:redstone_block')
        await ticks(env, 8)
        await setBlock(env, 2, 1, 0, 'minecraft:air')
        await ticks(env, 8)
    }
    const after = await snapshot(env, { blocks: { dispenser } })
    check(env, solidSpawns(env, spawnedBefore).length === 0, 'dispenser spawned no projectile or item entity', { spawned: solidSpawns(env, spawnedBefore) })
    checkConserved(env, 'dispenser keeps every item', loaded, after)
    check(env, after.containers.dispenser === loaded.containers.dispenser, 'dispenser still holds the same count', { before: loaded.containers.dispenser, after: after.containers.dispenser })
    await op(env, `/setblock ${posKey(dispenser)} minecraft:air`, /Changed/)
    await twoViewers(env)
}

export async function guardBrewingStand(env) {
    await prepare(env, { amount: 3 })
    const stand = await setBlock(env, 2, 0, 0, 'minecraft:brewing_stand')
    const window = await openBlockWindow(env, stand, /brewing/)
    const before = await snapshot(env, { blocks: { stand } })
    const tried = await depositGestures(env, [0, 1, 2, 3, 4])
    await ticks(env, 30)
    const inside = slotMap(window.type).inputs.map(slot => window.slots[slot]).filter(item => matchesBot(env.item, item)).reduce((sum, item) => sum + item.count, 0)
    check(env, inside === 0, 'no custom item in any brewing slot after click, shift, number, swap and drag', { inside, tried })
    await settle(env)
    const after = await snapshot(env, { blocks: { stand } })
    checkConserved(env, 'brewing window gestures keep every item', before, after, { forbidden: ['containers.stand'] })
    const hopper = await setBlock(env, 2, 1, 0, 'minecraft:hopper[facing=down]')
    const chest = await setBlock(env, 2, 2, 0, 'minecraft:chest')
    await untilBlock(env, chest, 'chest')
    await hopperChain(env, { label: 'hopper into brewing stand', targetPosition: stand, hopperPosition: hopper, chestPosition: chest, targetBlock: 'brewing_stand' })
}

/** The enchantments component of a mineflayer item as text ('' when it has none). */
export function enchantmentsOf(item) {
    if (!item) return ''
    const components = item.components ?? item.nbt?.value?.components?.value
    if (Array.isArray(components)) {
        const found = components.filter(component => /^(minecraft:)?enchantments$/.test(String(component.type)))
        return found.length ? JSON.stringify(found) : ''
    }
    if (components && typeof components === 'object') {
        const found = components.enchantments ?? components['minecraft:enchantments']
        return found ? JSON.stringify(found) : ''
    }
    const legacy = item.nbt?.value?.Enchantments ?? item.nbt?.value?.enchantments
    return legacy ? JSON.stringify(legacy) : ''
}

export async function guardEnchantingTable(env) {
    await prepare(env, { amount: 1 })
    await giveVanilla(env, 'lapis_lazuli', 3)
    await levels(env, 30)
    const table = await setBlock(env, 2, 0, 0, 'minecraft:enchanting_table')
    const window = await openBlockWindow(env, table, /enchant/)
    const before = await snapshot(env)
    const lapis = window.slots.findIndex((item, slot) => slot >= window.inventoryStart && item?.name === 'lapis_lazuli')
    const source = windowSlotOfItem(env, window)
    // Some custom items ship with enchantments of their own (glint); only enchantments the table adds count.
    const enchantsBefore = enchantmentsOf(window.slots[source])
    await moveToSlot(env, source, 0)
    if (lapis >= 0) await moveToSlot(env, lapis, 1)
    await ticks(env, 10)
    const offers = (window.enchantments ?? []).map(offer => offer.level)
    check(env, offers.every(level => level <= 0), 'enchanting table offers no enchantment for the item', { offers })
    for (const choice of [0, 1, 2]) env.bot._client.write('enchant_item', { windowId: window.id, enchantment: choice })
    await ticks(env, 8)
    const placed = window.slots[0]
    const enchantsAfter = placed ? enchantmentsOf(placed) : enchantsBefore
    check(env, enchantsAfter === enchantsBefore, 'item carries no enchantment after every enchant button', { slot0: placed?.name ?? null, enchantsBefore, enchantsAfter })
    await settle(env)
    const after = await snapshot(env)
    checkConserved(env, 'enchanting attempts keep the item', before, after)
}

export async function guardGrindstone(env) {
    await prepare(env, { amount: 2 })
    await giveVanilla(env, env.item.material, 1)
    const stone = await setBlock(env, 2, 0, 0, 'minecraft:grindstone[face=floor]')
    const window = await openBlockWindow(env, stone, /grindstone/)
    const before = await snapshot(env)
    const custom = windowSlotOfItem(env, window)
    await moveToSlot(env, custom, 0)
    const plain = window.slots.findIndex((item, slot) => slot >= window.inventoryStart && item?.name === env.item.material && !matchesBot(env.item, item))
    if (plain >= 0) await moveToSlot(env, plain, 1)
    await ticks(env, 8)
    check(env, !window.slots[2], 'grindstone offers no merged or disenchanted result', { result: window.slots[2]?.name ?? null })
    if (window.slots[2]) await shiftClick(env, 2)
    await settle(env)
    const after = await snapshot(env)
    checkConserved(env, 'grindstone attempts keep the item', before, after)
}

export async function guardSmithingTable(env) {
    await prepare(env, { amount: 1 })
    await giveVanilla(env, 'netherite_upgrade_smithing_template', 1)
    await giveVanilla(env, 'diamond_sword', 1)
    await giveVanilla(env, 'netherite_ingot', 1)
    const table = await setBlock(env, 2, 0, 0, 'minecraft:smithing_table')
    const window = await openBlockWindow(env, table, /smithing/)
    const before = await snapshot(env)
    // Slots are looked up again each round: a shift-click back out of the table lands in the first free slot, not where it came from.
    const named = name => window.slots.findIndex((item, slot) => slot >= window.inventoryStart && item?.name === name && !matchesBot(env.item, item))
    const vanilla = ['netherite_upgrade_smithing_template', 'diamond_sword', 'netherite_ingot']
    for (let slot = 0; slot < 3; slot++) {
        for (let other = 0; other < 3; other++) {
            const from = other === slot ? -1 : named(vanilla[other])
            if (from >= 0) await moveToSlot(env, from, other)
        }
        const custom = windowSlotOfItem(env, window)
        if (custom >= 0) await moveToSlot(env, custom, slot)
        await serverTicks(env)
        check(env, !window.slots[3], `smithing table with the item in input ${slot}: no result`, { result: window.slots[3]?.name ?? null, inputs: [0, 1, 2].map(each => window.slots[each]?.name ?? null) })
        for (let each = 0; each < 3; each++) if (window.slots[each]) await shiftClick(env, each)
    }
    await settle(env)
    const after = await snapshot(env)
    checkConserved(env, 'smithing attempts keep the item', before, after)
}

export async function guardStonecutterLoomCartography(env) {
    await prepare(env, { amount: 1 })
    const stations = [['stonecutter', /stonecutter/, [0]], ['loom', /loom/, [0, 1, 2]], ['cartography_table', /cartography/, [0, 1]]]
    let z = -4
    for (const [name, pattern, inputs] of stations) {
        const station = await setBlock(env, 2, 0, z, `minecraft:${name}`)
        const window = await openBlockWindow(env, station, pattern)
        const before = await snapshot(env)
        for (const input of inputs) {
            await moveToSlot(env, windowSlotOfItem(env, window), input)
            for (let choice = 0; choice < 3; choice++) env.bot._client.write('enchant_item', { windowId: window.id, enchantment: choice })
            await ticks(env, 6)
            const result = slotMap(window.type).results[0]
            if (window.slots[result]) await shiftClick(env, result)
            await ticks(env, 4)
            const stillInInput = window.slots[input]
            check(env, !stillInInput || matchesBot(env.item, stillInInput), `${name} input ${input}: result click did not consume the custom item`, { input: stillInInput?.name ?? null })
            if (window.slots[input]) await shiftClick(env, input)
        }
        await settle(env)
        const after = await snapshot(env)
        checkConserved(env, `${name} attempts keep the item`, before, after)
        z += 3
    }
}

export async function guardVillagerTrade(env) {
    await prepare(env, { amount: 2 })
    const material = env.item.material
    const offers = `{NoAI:1b,VillagerData:{profession:"librarian",level:5},Offers:{Recipes:[{buy:{id:"${material}",count:1},sell:{id:"emerald",count:1},maxUses:99}]}}`
    await summon(env, 'minecraft:villager', 3, 0, 0, offers)
    const villager = await untilEntity(env, entity => entity.name === 'villager', 'villager visible to the client')
    const before = await snapshot(env)
    const outcome = await sellToVillager(env, villager)
    await settle(env)
    const emeralds = env.bot.inventory.count(env.bot.registry.itemsByName.emerald.id)
    check(env, emeralds === 0, 'the villager paid no emerald for the custom item', { outcome, emeralds })
    const after = await snapshot(env)
    checkConserved(env, 'trade attempt keeps the item', before, after)
}

/**
 * Opens the villager with an empty hand (a held tool or orb takes the entity click for itself), selects offer 0, puts the item in
 * the first input and shift-clicks the result. Window slots: 0 and 1 inputs, 2 result. Returns what the window showed.
 */
async function sellToVillager(env, villager) {
    const bare = [0, 1, 2, 3, 4, 5, 6, 7, 8].find(index => !env.bot.inventory.slots[36 + index])
    if (bare === undefined) throw new Error('no empty hotbar slot to open the villager with an empty hand')
    env.bot.setQuickBarSlot(bare)
    await ticks(env, 3)
    const window = await openEntityWindow(env, villager, /merchant|villager/)
    env.bot._client.write('select_trade', { slot: 0 })
    await ticks(env, 6)
    if (!matchesBot(env.item, window.slots[0])) {
        const from = windowSlotOfItem(env, window)
        if (from >= 0) await moveToSlot(env, from, 0)
        await ticks(env, 6)
    }
    const input = window.slots[0]?.name ?? null
    const offered = window.slots[2]?.name ?? null
    if (window.slots[2]) await shiftClick(env, 2)
    await ticks(env, 6)
    return { input, offered }
}

// ---------------------------------------------------------------------------------------------------------------------
// Crafting
// ---------------------------------------------------------------------------------------------------------------------

/** Cells (0-8) of a 3x3 grid with the material name or null, for a registry recipe. */
export function recipeCells(registry, found) {
    const cells = Array(9).fill(null)
    const nameOf = cell => registry.items[typeof cell === 'object' ? cell.id : cell]?.name ?? null
    if (found.shaped) {
        const rows = found.recipe.inShape
        rows.forEach((row, y) => row.forEach((cell, x) => { if (cell != null && cell !== -1) cells[y * 3 + x] = nameOf(cell) }))
    } else {
        let index = 0
        for (const cell of found.recipe.ingredients ?? []) cells[index++] = nameOf(cell)
    }
    return cells
}

export async function placeCells(env, window, cells, offset) {
    const needed = {}
    for (const cell of cells) if (cell) needed[cell] = (needed[cell] ?? 0) + 1
    // The window is open, so the given stacks show up in its inventory half, not in bot.inventory.
    for (const [name, count] of Object.entries(needed)) {
        if (name === env.item.material) continue
        await op(env, `/give ${env.name} minecraft:${name} ${count}`, /Gave /)
        await env.context.waitUntil(() => window.slots.some((item, slot) => slot >= window.inventoryStart && item?.name === name && !matchesBot(env.item, item)),
            { label: `${name} visible in the open window`, timeoutMs: 5000 })
    }
    await ticks(env, 4)
    for (let index = 0; index < cells.length; index++) {
        const name = cells[index]
        if (!name) continue
        const source = name === env.item.material ? windowSlotOfItem(env, window) : window.slots.findIndex((item, slot) => slot >= window.inventoryStart && item?.name === name && !matchesBot(env.item, item))
        if (source < 0) continue
        await click(env, source, 0, 0)
        await click(env, index + offset, 1, 0)
        if (window.selectedItem) await click(env, source, 0, 0)
    }
}

/** {@code setup} runs inside the setup phase, after the items are given: a bandolier case loads its bandoliers there. */
export async function guardCraftIngredient(env, { setup = null } = {}) {
    await prepare(env, { amount: 6, setup })
    const recipes = recipesUsing(env.bot.registry, env.item.material)
    const first = recipes.find(entry => !entry.shaped) ?? recipes[0]
    record(env, 'vanilla recipes that consume the base material', { material: env.item.material, found: recipes.length, using: first?.result ?? null })
    const cells = first ? recipeCells(env.bot.registry, first) : [env.item.material, null, null, null, null, null, null, null, null]
    const table = await setBlock(env, 2, 0, 0, 'minecraft:crafting_table')
    const window = await openBlockWindow(env, table, /crafting/)
    // Strays of the same item that land near the arena after the prepare clear (a rift eye run saw four) count as ground in
    // the baseline and read as lost once something else picks them up; clear them before counting.
    await op(env, `/kill @e[type=minecraft:item,distance=..20]`, /Killed|No entity|No entities/).catch(() => {})
    await ticks(env, 2)
    const before = await snapshot(env)
    await placeCells(env, window, cells, 1)
    await ticks(env, 8)
    const result = window.slots[0]
    check(env, !result, 'crafting grid with the custom item as an ingredient shows no result', { result: result?.name ?? null, cells, recipe: first?.result ?? 'none (single-cell fallback)' })
    await settle(env)
    const after = await snapshot(env)
    checkConserved(env, 'grid attempts keep the item', before, after)
    const crafter = await setBlock(env, 4, 0, 0, 'minecraft:crafter')
    const crafterWindow = await openBlockWindow(env, crafter, /crafter/)
    await placeCells(env, crafterWindow, cells, 0)
    await closeWindow(env)
    const spawnedBefore = env.spawned.length
    await setBlock(env, 4, 1, 0, 'minecraft:redstone_block')
    await ticks(env, 30)
    const crafterAfter = await snapshot(env, { blocks: { crafter } })
    check(env, solidSpawns(env, spawnedBefore).length === 0, 'powered crafter produced no item entity', { spawned: solidSpawns(env, spawnedBefore) })
    checkConserved(env, 'crafter keeps the item (still inside or back in inventory)', before, crafterAfter)
    return crafterAfter
}

export async function toolCrafter(env) {
    const recipe = cases.toolRecipes[env.item.id]
    if (!recipe) block(env, `no tool recipe listed for ${env.item.id}`)
    await buildArena(env)
    const crafter = await setBlock(env, 2, 0, 0, 'minecraft:crafter')
    await untilBlock(env, crafter, 'crafter')
    const cells = recipe.cells ? [...recipe.cells] : Array.from({ length: 9 }, (_, index) => recipe.ingredients?.[index] ?? null)
    for (const [index, name] of cells.entries()) if (name) await op(env, `/item replace block ${posKey(crafter)} container.${index} with minecraft:${name} 1`, /Replaced|Could not/)
    const customs = []
    for (const give of recipe.custom ?? []) {
        const reply = await qaSetup(env, 'give', give, 1)
        customs.push({ give, entry: (reply.slots ?? []).find(slot => slot.custom) })
    }
    if (customs.length) {
        const window = await openBlockWindow(env, crafter, /crafter/)
        let target = cells.findIndex(name => !name)
        for (const custom of customs) {
            const material = String(custom.entry.material).replace(/^minecraft:/, '')
            const from = window.slots.findIndex((item, slot) => slot >= window.inventoryStart && item?.name === material)
            await moveToSlot(env, from, target)
            target = cells.findIndex((name, index) => !name && index > target)
        }
        await closeWindow(env)
    }
    const customTotal = async () => {
        const state = await probe(env)
        const text = await dataGetBlockItems(env, crafter)
        return customs.map(custom => {
            const held = state.inventory.filter(entry => entry.id === custom.entry.id).reduce((sum, entry) => sum + entry.count, 0)
            return { id: custom.entry.id, carried: held, crafter: countByMaterial(String(custom.entry.material).replace(/^minecraft:/, ''), text) }
        })
    }
    const before = { text: await dataGetBlockItems(env, crafter), custom: await customTotal() }
    const spawnedBefore = env.spawned.length
    await setBlock(env, 2, 1, 0, 'minecraft:redstone_block')
    await ticks(env, 40)
    const after = { text: await dataGetBlockItems(env, crafter), custom: await customTotal() }
    const produced = env.spawned.slice(spawnedBefore).filter(entry => entry.type === 'item')
    const counts = text => Object.fromEntries([...new Set(parseItems(text).map(entry => entry.id))].map(id => [id, parseItems(text).filter(entry => entry.id === id).reduce((sum, entry) => sum + entry.count, 0)]))
    record(env, 'powered crafter keeps its ingredients', {
        layout: cells, shapeKnown: recipe.shapeKnown !== false,
        before: { crafter: counts(before.text), custom: before.custom }, after: { crafter: counts(after.text), custom: after.custom },
    })
    check(env, produced.length === 0, 'powered crafter dropped no crafted tool', { produced })
    check(env, JSON.stringify(counts(after.text)) === JSON.stringify(counts(before.text)), 'every ingredient is still in the crafter', { before: counts(before.text), after: counts(after.text) })
    check(env, JSON.stringify(after.custom) === JSON.stringify(before.custom), 'custom ingredients are neither spent nor duplicated', { before: before.custom, after: after.custom })
    check(env, recipe.shapeKnown !== false, 'the recipe layout comes from production recipe code, not a guess', { layout: cells })
}

// ---------------------------------------------------------------------------------------------------------------------
// Use families
// ---------------------------------------------------------------------------------------------------------------------

async function usesWithoutEffect(env, { offhand = false, expectBar = false }) {
    await prepare(env, { amount: 3, offhand })
    // The HUD keeps re-sending a notice for 2.5 s; let one left by the previous case expire before counting bars.
    if (expectBar) await ticks(env, 60)
    const before = await snapshot(env)
    const bars = env.actionBar.length
    const spawned = env.spawned.length
    const ground = at(env, 3, -1, 0)
    if (expectBar && env.twin === 'vanilla' && ['adapt:herbalism/tool/scarecrow', 'adapt:rift/tool/anchor'].includes(env.entry.item)) {
        const eyeHeight = env.bot.entity.eyeHeight ?? 1.62
        await env.bot.lookAt(env.bot.entity.position.offset(6, eyeHeight, 0), true)
        await ticks(env, 2)
        const target = pick(env.bot)
        if (target.type !== 'miss') throw new Error(`vanilla control air aim hit ${target.block?.name ?? target.entity?.name ?? target.type}`)
    }
    await rightClickAir(env, { offhand })
    await rightClickBlock(env, ground, { offhand })
    await ticks(env, 8)
    const after = await snapshot(env)
    const extra = solidSpawns(env, spawned).filter(entry => entry.type !== 'item')
    check(env, extra.length === 0, 'right-click spawned no projectile or effect entity', { extra })
    check(env, JSON.stringify(after.probe.cooldowns) === JSON.stringify(before.probe.cooldowns), 'no cooldown stamped (use() was not called)', { before: before.probe.cooldowns, after: after.probe.cooldowns })
    check(env, blockAtPosition(env, at(env, 3, 0, 0)).name === 'air', 'no block placed above the click target')
    checkConserved(env, 'right-clicks keep every item', before, after)
    if (expectBar) check(env, env.actionBar.slice(bars).some(text => /requires/i.test(text)), "action bar says 'requires <adaptation>'", { bars: env.actionBar.slice(bars) })
}

export const toolOffhand = env => usesWithoutEffect(env, { offhand: true })
export const toolUnderlevel = env => usesWithoutEffect(env, { expectBar: true })
export const guardUseVanilla = async env => { await usesWithoutEffect(env, {}); await crossCuttingDrops(env) }

// Cross-cutting ways owned by no single ledger id: drop and pickup, ctrl-Q, stacking, other-player pickup, two viewers.
export async function crossCuttingDrops(env) {
    await prepare(env, { amount: 4 })
    const before = await snapshot(env)
    await dropHeld(env)
    await ticks(env, 10)
    const dropped = await snapshot(env)
    checkConserved(env, 'Q drop splits one onto the ground', before, dropped)
    check(env, dropped.ground === 1 || dropped.ground === before.inventory, 'one item entity on the ground', { ground: dropped.ground })
    await dropHeld(env, { ctrl: true })
    await ticks(env, 10)
    const all = await snapshot(env)
    checkConserved(env, 'ctrl-Q drop keeps the whole count', before, all)
    const stranger = env.opponent?.bot?.username
    if (stranger) {
        // The stranger stands on the dropped stack: the pickup radius is one block, and the drop lands a block or two ahead of the dropper.
        const lying = Object.values(env.bot.entities).find(entity => (entity.name === 'item' || entity.displayName === 'Item') && matchesBot(env.item, entity.getDroppedItem?.()))
        const spot = lying?.position ?? { x: env.origin.x + 0.5, y: env.origin.y, z: env.origin.z + 0.5 }
        await op(env, `/tp ${stranger} ${spot.x} ${spot.y} ${spot.z}`, /Teleported/)
        const tally = async () => {
            const theirs = countProbe(env.item, await probe(env, stranger))
            const mine = countProbe(env.item, await probe(env))
            return { theirs, mine, total: theirs.inventory + theirs.cursor + mine.inventory + mine.cursor + countGround(env) }
        }
        await ticks(env, 50)
        let held = await tally()
        for (let wait = 0; wait < 8 && held.total !== before.inventory; wait++) {
            await ticks(env, 20)
            held = await tally()
        }
        const { theirs, mine } = held
        record(env, 'another player picks the drop up', { theirs, mine, expected: before.inventory })
        check(env, held.total === before.inventory, 'drop counted once across both players and the ground', { theirs, mine })
        return
    }
    await op(env, `/tp ${env.name} ${env.origin.x + 0.5} ${env.origin.y} ${env.origin.z + 0.5}`, /Teleported/)
    await ticks(env, 40)
    const picked = await snapshot(env)
    checkConserved(env, 'pickup returns every item once', before, picked)
}

/** Second bot opens the same chest at the same moment; both take slot 0. The item must end up exactly once somewhere. */
export async function twoViewers(env) {
    const other = env.opponent?.bot
    if (!other) block(env, 'the run has no opponent actor')
    const chest = await setBlock(env, 3, 0, 0, 'minecraft:chest')
    await untilBlock(env, chest, 'chest')
    await op(env, `/tp ${other.username} ${env.origin.x + 3.5} ${env.origin.y} ${env.origin.z + 2.5}`, /Teleported/)
    await ticks(env, 10)
    if (countBotInventory(env) === 0) await giveItem(env, 1)
    const window = await openBlockWindow(env, chest, /generic_9x3|chest/)
    const source = windowSlotOfItem(env, window)
    check(env, source >= 0, 'the item is visible in the viewer inventory half of the chest window', { slots: window.slots.map(item => item?.name ?? null).filter(Boolean) })
    const outcome = await shiftClick(env, source)
    await ticks(env, 10)
    record(env, 'shift-click into the chest', { source, outcome, chestSlots: window.slots.slice(0, 27).map(item => item?.name ?? null).filter(Boolean) })
    const stored = (await snapshot(env, { blocks: { chest } })).containers.chest
    check(env, stored > 0, 'the viewer stored the item in the chest', { stored, markers: env.item.markers, raw: (await dataGetBlock(env, chest, 'Items')).slice(0, 700) })
    const target = other.blockAt(other.entity.position.clone().set(chest.x, chest.y, chest.z))
    await other.lookAt(target.position.offset(0.5, 0.5, 0.5), true)
    await other.activateBlock(target)
    await env.context.waitUntil(() => other.currentWindow, { label: 'second viewer window opens', timeoutMs: 5000 })
    await ticks(env, 6)
    const total = async () => {
        const [a, b] = [await probe(env), await probe(env, other.username)]
        return countProbe(env.item, a).inventory + countProbe(env.item, a).cursor + countProbe(env.item, b).inventory + countProbe(env.item, b).cursor
    }
    const held = stored + await total()
    await Promise.all([
        env.bot.clickWindow(0, 0, 1).catch(() => {}),
        other.clickWindow(0, 0, 1).catch(() => {}),
    ])
    await ticks(env, 10)
    await closeWindow(env)
    if (other.currentWindow) other.closeWindow(other.currentWindow)
    await ticks(env, 10)
    const inChest = countSnbt(env.item, await dataGetBlock(env, chest, 'Items'))
    const carried = await total()
    record(env, 'two viewers took slot 0 at once', { stored, before: held, chest: inChest, carried, ground: countGround(env), before_total: held, after_total: inChest + carried + countGround(env) })
    check(env, inChest + carried + countGround(env) === held, 'the item exists exactly once after both viewers shift-clicked it', { chest: inChest, carried, ground: countGround(env), expected: held })
}
