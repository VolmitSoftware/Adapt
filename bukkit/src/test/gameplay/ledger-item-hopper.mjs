import {
    blockAtPosition, botItemSig, buildArena, check, countByMaterial, countSnbt, dataGetBlock, dataGetEntity, entityCount, giveItem, matchesProbe,
    nearestEntity, op, probe, qaCall, record, recordControl, setBlock, summon, ticks, untilBlock, untilEntity, withSneak,
} from './ledger-item-actions.mjs'
import { qaSetup, learnGolemancyNames } from './ledger-item-families.mjs'
import { learnTop } from './ledger-item-pairs.mjs'

/**
 * Hopper, dropper and dispenser cases. Each runs the guarded Adapt stack (negative) beside a plain vanilla stack of the same
 * material (positive) in the same session; stacks are loaded into the blocks with /item so only the block transfer is measured.
 */

const posKey = position => `${position.x} ${position.y} ${position.z}`
const FURNACES = ['furnace', 'blast_furnace', 'smoker']
const WAIT_TICKS = 40

const HOSTILES = ['#minecraft:undead', 'minecraft:creeper', 'minecraft:spider', 'minecraft:cave_spider', 'minecraft:witch', 'minecraft:enderman', 'minecraft:slime']
const GOLEM_ADAPTATIONS =['animus_binding', 'node_weaving', 'frost_frame', 'copper_frame', 'iron_frame', 'bone_frame', 'runic_augments', 'masterwork', 'mending', 'guardian_core', 'gatherer_core', 'stasis']

async function holdById(env, prefix) {
    const entry = (await probe(env)).inventory.find(item => item.id === prefix || item.id.startsWith(`${prefix}/`))
    check(env, Boolean(entry) && entry.slot < 9, `${prefix} is in the hotbar`, { entry: entry ?? null })
    env.bot.setQuickBarSlot(entry.slot)
    await ticks(env, 4)
}

async function sneakUse(env, entity, wait) {
    await withSneak(env, true, async () => {
        await env.bot.lookAt(entity.position.offset(0, 0.9, 0), true)
        env.bot._client.write('use_entity', { target: entity.id, hand: 0, location: { x: 0, y: 0, z: 0 }, sneaking: true })
        await ticks(env, wait)
    })
}

/** Blank core handed to a fresh snow golem by its owner: the golem is bound to the actor. */
async function bindGolem(env) {
    await learnGolemancyNames(env, GOLEM_ADAPTATIONS, 3)
    // The binding ritual charges experience levels (golemancy.bind.levels); a fresh actor has none.
    await op(env, `/xp set ${env.name} 30 levels`, /Set .* experience|Set experience/)
    await qaSetup(env, 'give', 'golemancy:blank_core', 1)
    await holdById(env, 'golemancy:blank_core')
    // The ritual aborts once golem and owner are over 4 blocks apart (GolemAnimusBinding OWNER_REACH). A snow golem walks toward
    // any hostile in range before the ritual freezes it, so clear hostiles first, summon it 2 blocks out and bind at once.
    for (const type of HOSTILES) {
        await op(env, `/execute at ${env.name} run kill @e[type=${type},tag=!${env.tag},distance=..64]`, /Killed|No entity|No entities/, 400).catch(() => {})
    }
    await summon(env, 'minecraft:snow_golem', 2, 0, 0, '{}')
    const golem = await untilEntity(env, entity => entity.name === 'snow_golem', 'snow golem visible')
    await sneakUse(env, golem, 90)
    return golem
}

/** Adopts the probe entry as the item under test. */
async function adopt(env, entry) {
    env.item.probeId = entry.id
    env.item.isCustom = Boolean(entry.custom)
    env.item.material = String(entry.material).replace(/^minecraft:/, '')
    env.item.name = entry.name ?? null
    await env.context.waitUntil(() => env.bot.inventory.items().some(item => item.name === env.item.material), { label: `client sees ${env.item.material}`, timeoutMs: 5000 })
    env.item.sig = botItemSig(env.bot.inventory.items().find(item => item.name === env.item.material))
    record(env, `obtained ${entry.id}`, { material: env.item.material })
    await op(env, `/tp ${env.name} ${env.origin.x + 0.5} ${env.origin.y} ${env.origin.z + 0.5}`, /Teleported/)
    return entry
}

/** Obtain paths for items the shared obtainers cannot produce: crook-packed or shattered bound golems, legacy chalk. */
const LOCAL_OBTAIN = {
    async 'golemancy:dormant_golem'(env) {
        const golem = await bindGolem(env)
        await qaSetup(env, 'give', 'golemancy:crook', 1)
        await holdById(env, 'golemancy:crook')
        await sneakUse(env, golem, 20)
        const entry = (await probe(env)).inventory.find(item => /dormant_golem/.test(item.id))
        check(env, Boolean(entry), 'the crook packed the bound golem into a Dormant Golem')
        return adopt(env, entry)
    },
    async 'golemancy:shattered_core'(env) {
        await bindGolem(env)
        // A bound golem leaves a Shattered Core only from Golem Mending's shatterLevel (4); bindGolem learns everything at 3.
        await learnTop(env, 'adapt:golem/mending')
        await op(env, `/kill @e[tag=${env.tag},type=minecraft:snow_golem]`, /Killed|No entity/)
        await ticks(env, 20)
        const drop = nearestEntity(env, entity => entity.name === 'item', 16)
        check(env, Boolean(drop), 'a dying bound golem drops a Shattered Core')
        await op(env, `/tp ${env.name} ${drop.position.x} ${drop.position.y} ${drop.position.z}`, /Teleported/)
        await ticks(env, 40)
        const entry = (await probe(env)).inventory.find(item => /shattered_core/.test(item.id))
        check(env, Boolean(entry), 'the owner picked the Shattered Core up')
        return adopt(env, entry)
    },
    /** No longer craftable: the registered legacy definition still exists, so the fixture gives that stack as an old save holds it. */
    async 'adapt:chalk/straightedge'(env) {
        const reply = await qaCall(env, 'give', 'adapt:chalk/straightedge', 1).catch(error => ({ ok: false, error: String(error?.message ?? error) }))
        record(env, 'give registered legacy adapt:chalk/straightedge', { reply })
        if (!reply?.ok) {
            await op(env, `/give ${env.name} minecraft:stick[custom_data={PublicBukkitValues:{"adapt:architect_chalk_tool":"straightedge"}}] 1`, /Gave /)
            await ticks(env, 4)
        }
        const entry = (await probe(env)).inventory.find(item => item.custom && /straightedge|chalk/.test(item.id))
        check(env, Boolean(entry), 'a legacy straightedge stack is in the inventory and probes as a custom item', { inventory: (await probe(env)).inventory })
        return adopt(env, entry)
    },
}

/** Arena and one custom stack; returns its probe entry (inventory slot and count). */
async function prepare(env) {
    if (LOCAL_OBTAIN[env.item.id]) env.obtain = LOCAL_OBTAIN[env.item.id]
    await buildArena(env)
    try {
        await giveItem(env, 1)
    } catch (error) {
        const state = await probe(env).catch(() => null)
        record(env, 'obtain failed: inventory and adaptations at failure', { inventory: state?.inventory ?? null, adaptations: state?.adaptations ?? null, giveReply: env.notes.giveReply ?? null })
        throw error
    }
    return customEntry(env)
}

async function customEntry(env) {
    const entry = (await probe(env)).inventory.find(item => matchesProbe(env.item, item))
    check(env, Boolean(entry) && entry.slot >= 0 && entry.slot <= 35, 'custom stack sits in a player storage slot', { entry: entry ?? null })
    return entry
}

async function replace(env, command) {
    const reply = await op(env, command, /Replaced|Could not|No (?:entity|items)|isn't|not a|cannot|Unknown|Incorrect/i)
    if (!/Replaced/i.test(reply)) throw new Error(`${command} refused: ${reply}`)
    return reply
}

/** Moves the player's custom stack into one container slot of a block. */
async function loadCustom(env, position, slot, entry) {
    await replace(env, `/item replace block ${posKey(position)} container.${slot} from entity ${env.name} container.${entry.slot}`)
    await replace(env, `/item replace entity ${env.name} container.${entry.slot} with minecraft:air`)
}

/** Moves the custom stack from one block slot to another block slot. */
async function relocate(env, from, fromSlot, to, toSlot) {
    await replace(env, `/item replace block ${posKey(to)} container.${toSlot} from block ${posKey(from)} container.${fromSlot}`)
    await replace(env, `/item replace block ${posKey(from)} container.${fromSlot} with minecraft:air`)
}

async function loadPlain(env, position, slot, count) {
    await replace(env, `/item replace block ${posKey(position)} container.${slot} with minecraft:${env.item.material} ${count}`)
}

/** Custom and plain counts of the item's material held by a block, read from its block data. */
async function held(env, position, path = 'Items') {
    const text = await dataGetBlock(env, position, path)
    const custom = countSnbt(env.item, text)
    const all = countByMaterial(env.item.material, text)
    return { custom, all, text: text.slice(0, 400) }
}

async function place(env, dx, dy, dz, state) {
    const position = await setBlock(env, dx, dy, dz, state)
    await untilBlock(env, position, state.replace(/^minecraft:/, '').split('[')[0])
    return position
}

async function pulse(env, dx, dz, times = 1) {
    for (let index = 0; index < times; index++) {
        await setBlock(env, dx, 0, dz, 'minecraft:redstone_block')
        await ticks(env, 6)
        await setBlock(env, dx, 0, dz, 'minecraft:air')
        await ticks(env, 6)
    }
}

/** A step shaped for the shared failure summary: tallies under containers. */
function measured(env, label, before, after, data = {}) {
    record(env, label, { before: { containers: before }, after: { containers: after }, ...data })
}

function control(env, { measure, positive, negative }) {
    return recordControl(env, { measure: `${measure}: items moved`, positive: positive.moved, negative: negative.moved, positiveDetail: positive, negativeDetail: negative })
}

/** Top hopper into furnace, blast furnace and smoker: the custom stack stays in the hopper, a plain stack enters the input slot. */
export async function hopperIntoFurnace(env) {
    const entry = await prepare(env)
    const count = entry.count
    const rows = []
    let carrier = null
    for (const [index, kind] of FURNACES.entries()) {
        const z = -4 + index * 4
        const negTarget = await place(env, 2, 0, z, `minecraft:${kind}`)
        const negHopper = await place(env, 2, 1, z, 'minecraft:hopper[facing=down]')
        const posTarget = await place(env, 6, 0, z, `minecraft:${kind}`)
        const posHopper = await place(env, 6, 1, z, 'minecraft:hopper[facing=down]')
        if (carrier) await relocate(env, carrier, 0, negHopper, 0)
        else await loadCustom(env, negHopper, 0, entry)
        await loadPlain(env, posHopper, 0, count)
        const negBefore = await held(env, negHopper)
        check(env, negBefore.custom > 0, `${kind}: custom stack loaded into the hopper`, { hopper: negBefore })
        await ticks(env, WAIT_TICKS)
        const negHopperAfter = await held(env, negHopper)
        const negTargetAfter = await held(env, negTarget)
        const posHopperAfter = await held(env, posHopper)
        const posTargetAfter = await held(env, posTarget)
        measured(env, `${kind}: guarded stack under the hopper`, { hopper: negBefore.custom, target: 0 }, { hopper: negHopperAfter.custom, target: negTargetAfter.all })
        rows.push({ kind, negative: negTargetAfter.all, positive: posTargetAfter.all })
        check(env, negTargetAfter.all === 0, `${kind}: the hopper moved no ${env.item.id} into the ${kind}`, { target: negTargetAfter, hopper: negHopperAfter })
        check(env, negHopperAfter.custom === negBefore.custom, `${kind}: the custom stack is unchanged in the hopper`, { before: negBefore.custom, after: negHopperAfter.custom })
        record(env, `${kind}: plain ${env.item.material} under the hopper`, { loaded: count, target: posTargetAfter.all, hopper: posHopperAfter.all })
        carrier = negHopper
    }
    const negative = rows.reduce((sum, row) => sum + row.negative, 0)
    const positive = rows.reduce((sum, row) => sum + row.positive, 0)
    control(env, {
        measure: `items of ${env.item.material} moved by a top hopper into furnace, blast furnace and smoker within ${WAIT_TICKS} ticks`,
        positive: { item: `plain minecraft:${env.item.material}`, moved: positive, rows: rows.map(row => ({ kind: row.kind, moved: row.positive })) },
        negative: { item: env.item.id, moved: negative, rows: rows.map(row => ({ kind: row.kind, moved: row.negative })) },
    })
}

/** Hopper and dropper into a decorated pot (takes any single stack): the custom stack never enters, a plain one does. */
export async function hopperIntoTakesItemBlock(env) {
    const entry = await prepare(env)
    const count = entry.count
    const lanes = {}
    for (const [side, z] of [['negative', -3], ['positive', 3]]) {
        lanes[side] = {
            hopper: await place(env, 5, 0, z, 'minecraft:hopper[facing=east]'),
            hopperPot: await place(env, 6, 0, z, 'minecraft:decorated_pot'),
            dropper: await place(env, 2, 0, z, 'minecraft:dropper[facing=east]'),
            dropperPot: await place(env, 3, 0, z, 'minecraft:decorated_pot'),
            z,
        }
    }
    const neg = lanes.negative
    const pos = lanes.positive
    await loadCustom(env, neg.hopper, 0, entry)
    await loadPlain(env, pos.hopper, 0, count)
    const hopperBefore = await held(env, neg.hopper)
    check(env, hopperBefore.custom > 0, 'custom stack loaded into the hopper', { hopper: hopperBefore })
    await ticks(env, WAIT_TICKS)
    const result = { negative: {}, positive: {} }
    const negHopperAfter = await held(env, neg.hopper)
    const negHopperPot = await held(env, neg.hopperPot, 'item')
    result.negative.hopper = negHopperPot.all
    result.positive.hopper = (await held(env, pos.hopperPot, 'item')).all
    measured(env, 'hopper into decorated pot: guarded stack', { hopper: hopperBefore.custom, target: 0 }, { hopper: negHopperAfter.custom, target: negHopperPot.all })
    check(env, negHopperPot.all === 0, `hopper into decorated pot: the pot never holds ${env.item.id}`, { pot: negHopperPot, hopper: negHopperAfter })
    check(env, negHopperAfter.custom === hopperBefore.custom, 'hopper into decorated pot: the custom stack is unchanged in the hopper', { before: hopperBefore.custom, after: negHopperAfter.custom })
    record(env, `hopper into decorated pot: plain ${env.item.material}`, { loaded: count, pot: result.positive.hopper })

    await relocate(env, neg.hopper, 0, neg.dropper, 4)
    await loadPlain(env, pos.dropper, 4, count)
    const dropperBefore = await held(env, neg.dropper)
    await pulse(env, 1, neg.z, 2)
    await pulse(env, 1, pos.z, 2)
    await ticks(env, 10)
    const negDropperAfter = await held(env, neg.dropper)
    const negDropperPot = await held(env, neg.dropperPot, 'item')
    result.negative.dropper = negDropperPot.all
    result.positive.dropper = (await held(env, pos.dropperPot, 'item')).all
    measured(env, 'dropper into decorated pot: guarded stack', { dropper: dropperBefore.custom, target: 0 }, { dropper: negDropperAfter.custom, target: negDropperPot.all })
    check(env, negDropperPot.all === 0, `dropper into decorated pot: the pot never holds ${env.item.id}`, { pot: negDropperPot, dropper: negDropperAfter })
    check(env, negDropperAfter.custom === dropperBefore.custom, 'dropper into decorated pot: the custom stack is unchanged in the dropper', { before: dropperBefore.custom, after: negDropperAfter.custom })
    record(env, `dropper into decorated pot: plain ${env.item.material}`, { loaded: count, pot: result.positive.dropper })

    control(env, {
        measure: `items of ${env.item.material} a hopper and a powered dropper moved into a decorated pot`,
        positive: { item: `plain minecraft:${env.item.material}`, moved: result.positive.hopper + result.positive.dropper, ...result.positive },
        negative: { item: env.item.id, moved: result.negative.hopper + result.negative.dropper, ...result.negative },
    })
}

/** Powered dispenser: the custom stack never leaves or acts, a plain stack of the same material does. */
export async function dispenser(env) {
    const entry = await prepare(env)
    const lanes = {}
    for (const [side, z] of [['negative', -3], ['positive', 3]]) {
        const position = await place(env, 2, 0, z, 'minecraft:dispenser[facing=east]')
        lanes[side] = { position, front: { x: position.x + 1, y: position.y, z: position.z }, z }
    }
    await loadCustom(env, lanes.negative.position, 4, entry)
    await loadPlain(env, lanes.positive.position, 4, entry.count)
    // Only the dispenser's front cell: a stray entity within a few blocks (the other lane's, a drifting item) is not its output.
    const nearFront = lane => `@e[type=!minecraft:player,x=${lane.front.x},y=${lane.front.y},z=${lane.front.z},dx=0,dy=0,dz=0]`
    const state = async lane => ({
        items: await dataGetBlock(env, lane.position, 'Items'),
        entities: await entityCount(env, nearFront(lane)),
        front: blockAtPosition(env, lane.front)?.name ?? 'unloaded',
    })
    const before = { negative: await state(lanes.negative), positive: await state(lanes.positive) }
    check(env, countSnbt(env.item, before.negative.items) > 0, 'custom stack loaded into the dispenser', { items: before.negative.items.slice(0, 300) })
    await pulse(env, 1, lanes.negative.z, 3)
    await pulse(env, 1, lanes.positive.z, 3)
    await ticks(env, 10)
    const after = { negative: await state(lanes.negative), positive: await state(lanes.positive) }
    const acted = side => {
        const contents = before[side].items !== after[side].items
        const entities = after[side].entities - before[side].entities
        const front = before[side].front !== after[side].front
        return { contents, entities, front, moved: (contents ? 1 : 0) + Math.max(0, entities) + (front ? 1 : 0) }
    }
    const negative = acted('negative')
    const positive = acted('positive')
    measured(env, 'dispenser: guarded stack after three pulses',
        { dispenser: countSnbt(env.item, before.negative.items), entities: before.negative.entities },
        { dispenser: countSnbt(env.item, after.negative.items), entities: after.negative.entities }, { front: after.negative.front })
    check(env, !negative.contents, 'dispenser: the custom stack is unchanged after three pulses', { before: before.negative.items.slice(0, 300), after: after.negative.items.slice(0, 300) })
    check(env, negative.entities <= 0, 'dispenser: nothing was fired or dropped in front', { before: before.negative.entities, after: after.negative.entities })
    check(env, !negative.front, 'dispenser: the block in front is unchanged', { before: before.negative.front, after: after.negative.front })
    record(env, `dispenser: plain ${env.item.material} after three pulses`, { ...positive, before: before.positive.items.slice(0, 200), after: after.positive.items.slice(0, 200) })
    control(env, {
        measure: 'dispenser effects after three pulses: contents changed, entities spawned in front, block in front changed',
        positive: { item: `plain minecraft:${env.item.material}`, ...positive },
        negative: { item: env.item.id, ...negative },
    })
}

/** A hopper under a dropped owner-bound golem item never picks it up; a plain stack of the same material is picked up. */
export async function hopperPickup(env) {
    const entry = await prepare(env)
    const negTag = `${env.tag}_neg`
    const posTag = `${env.tag}_pos`
    const negHopper = await place(env, 2, 0, -3, 'minecraft:hopper[facing=down]')
    const posHopper = await place(env, 2, 0, 3, 'minecraft:hopper[facing=down]')
    await op(env, `/execute at ${env.name} run summon minecraft:item ~6 ~0.2 ~ {Item:{id:"minecraft:stone",count:1},PickupDelay:32767,Tags:["${env.tag}","${negTag}"]}`, /Summoned|Unable/)
    await replace(env, `/item replace entity @e[tag=${negTag},limit=1] contents from entity ${env.name} container.${entry.slot}`)
    await replace(env, `/item replace entity ${env.name} container.${entry.slot} with minecraft:air`)
    const dropped = await dataGetEntity(env, `@e[tag=${negTag},limit=1]`, 'Item')
    check(env, countSnbt(env.item, dropped) > 0, 'the dropped item entity carries the custom stack', { item: dropped.slice(0, 300) })
    await op(env, `/tp @e[tag=${negTag},limit=1] ${negHopper.x + 0.5} ${negHopper.y + 1.1} ${negHopper.z + 0.5}`, /Teleported/)
    await op(env, `/summon minecraft:item ${posHopper.x + 0.5} ${posHopper.y + 1.1} ${posHopper.z + 0.5} {Item:{id:"minecraft:${env.item.material}",count:${entry.count}},PickupDelay:32767,Tags:["${env.tag}","${posTag}"]}`, /Summoned|Unable/)
    await ticks(env, WAIT_TICKS)
    const negAfter = await held(env, negHopper)
    const posAfter = await held(env, posHopper)
    const stillThere = await entityCount(env, `@e[tag=${negTag}]`)
    const stillItem = stillThere ? countSnbt(env.item, await dataGetEntity(env, `@e[tag=${negTag},limit=1]`, 'Item')) : 0
    measured(env, 'hopper under the dropped custom item', { hopper: 0, ground: entry.count }, { hopper: negAfter.all, ground: stillItem })
    check(env, negAfter.all === 0, `the hopper did not pick up ${env.item.id}`, { hopper: negAfter })
    check(env, stillItem === entry.count, 'the custom item is still on the ground, unchanged', { entity: stillThere, count: stillItem, expected: entry.count })
    record(env, `hopper under plain ${env.item.material}`, { hopper: posAfter.all, loaded: entry.count })
    control(env, {
        measure: `items of ${env.item.material} a hopper picked up from the ground within ${WAIT_TICKS} ticks`,
        positive: { item: `plain minecraft:${env.item.material}`, moved: posAfter.all },
        negative: { item: env.item.id, moved: negAfter.all },
    })
}

/** Interaction id -> case for the hopper, dropper and dispenser ids. */
export const HOPPER_CASES = Object.freeze({
    guard_hopper_into_furnace: hopperIntoFurnace,
    guard_hopper_into_takes_item_block: hopperIntoTakesItemBlock,
    guard_dispenser: dispenser,
    dg_hopper: hopperPickup,
    shc_hopper: hopperPickup,
})
