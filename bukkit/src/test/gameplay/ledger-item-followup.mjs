import {
    at, blockAtPosition, Blocked, check, closeWindow, concreteItem, createEnv, disposeEnv, equipOffhand, evidenceOf, fill,
    giveTarget, giveVanilla, op, probe, ProofFailure, record, recordControl, rightClickBlock, rightClickEntity, selectItemInHotbar,
    serverTicks, setBlock, snapshot, summon, ticks, untilBlock, untilEntity, withSneak,
} from './ledger-item-actions.mjs'
import { loadReference, prep } from './ledger-item-bespoke.mjs'
import { learnGolemancyNames, qaSetup } from './ledger-item-families.mjs'
import { learnTop } from './ledger-item-pairs.mjs'
import { OBTAINERS } from './ledger-item-extra.mjs'
import { caseFiles as previousFiles, kinds, prove as proveItem } from './ledger-item-controlled.mjs'
import { randomBytes } from 'node:crypto'
import { fixtureJson } from './fixture-json.mjs'

export { kinds }
export const caseFiles = entry => [...previousFiles(entry), 'bukkit/src/test/gameplay/ledger-item-controlled.mjs']

const ELEVATOR = 'adapt:architect/elevator'

async function rideElevator(env) {
    const upper = env.entry.id.endsWith('#el_sneak')
    const height = 5
    const base = () => at(env, 3, 0, 0)
    const upperCell = () => at(env, 3, height, 0)
    await prep(env, {
        learn: false, amount: 2, skills: ['architect'],
        setup: async () => {
            await learnTop(env, ELEVATOR)
            await rightClickBlock(env, at(env, 3, -1, 0), { face: { x: 0, y: 1, z: 0 } })
            await untilBlock(env, base(), 'note_block')
            await fill(env, [-1, 5, -3], [7, 8, 3], 'minecraft:air')
            await fill(env, [-1, height - 1, -1], [2, height - 1, 1], 'minecraft:stone')
            const support = await setBlock(env, 3, height - 1, 0, 'minecraft:stone')
            const scaffold = at(env, 1, height - 1, 0)
            await untilBlock(env, support, 'stone')
            await untilBlock(env, scaffold, 'stone')
            await op(env, `/tp ${env.name} ${scaffold.x + 0.5} ${scaffold.y + 1} ${scaffold.z + 0.5}`, /Teleported/)
            await env.context.waitUntil(() => Math.abs(env.bot.entity.position.y - scaffold.y - 1) < 0.05, { label: 'actor reaches the upper platform', timeoutMs: 5000 })
            await rightClickBlock(env, support, { face: { x: 0, y: 1, z: 0 } })
            await untilBlock(env, upperCell(), 'note_block')
            await setBlock(env, 3, height - 1, 0, 'minecraft:air')
            await untilBlock(env, support, 'air')
            check(env, (await snapshot(env)).inventory === 0, 'both elevator items were placed')
        },
    })
    const originY = env.origin.y + (upper ? height : 0) + 1
    const destinationY = env.origin.y + (upper ? 0 : height) + 1
    const runInput = async () => {
        await op(env, `/tp ${env.name} ${env.origin.x + 3.5} ${originY} ${env.origin.z + 0.5}`, /Teleported/)
        await serverTicks(env, 10)
        const before = (await probe(env)).location
        check(env, Math.abs(before.y - originY) < 0.1, 'the actor is standing on the departure elevator', { before, originY })
        if (upper) await withSneak(env, true, () => ticks(env, 6))
        else {
            env.bot.setControlState('jump', true)
            await ticks(env, 4)
            env.bot.setControlState('jump', false)
        }
        await serverTicks(env, 25)
        return (await probe(env)).location
    }
    const { level } = await qaSetup(env, 'learn', ELEVATOR, 0)
    check(env, level === 0, 'the control leaves both elevator blocks in place and unlearns Elevator')
    const unlearned = await runInput()
    check(env, Math.abs(unlearned.y - originY) < 0.1, 'the control ends on the departure elevator', { unlearned, originY })
    await learnTop(env, ELEVATOR)
    const learned = await runInput()
    check(env, Math.abs(learned.y - destinationY) < 0.1, 'the learned actor arrives on the other elevator', { learned, destinationY })
    recordControl(env, { measure: 'final player Y after the same elevator input', positive: learned.y, negative: unlearned.y })
}

async function nodePanel(env) {
    const support = () => at(env, 2, -1, 1)
    const hitbox = () => {
        const target = at(env, 2, 0, 1)
        return Object.values(env.bot.entities).find(entity => entity.name === 'interaction'
            && Math.hypot(entity.position.x - target.x - 0.5, entity.position.z - target.z - 0.5) < 0.8
            && Math.abs(entity.position.y - target.y) < 1.5)
    }
    await prep(env, {
        learn: false, amount: 2,
        setup: async () => {
            await learnGolemancyNames(env, ['animus_binding', 'node_weaving'], 3)
            await op(env, `/xp set ${env.name} 30 levels`, /Set .* experience|Set experience/)
            await untilBlock(env, support(), 'stone')
            await learnGolemancyNames(env, ['guardian_core'], 3)
            const placed = await qaSetup(env, 'golem', 'node', 'guard', 2, -1, 1)
            check(env, placed.verdict === 'READY' && placed.node, 'the node service registered an actual Guard Node', placed)
            env.bot.setQuickBarSlot(8)
            await ticks(env, 4)
            await selectItemInHotbar(env, 0)
        },
    })
    const open = async () => {
        const metadata = env.bot.registry.entitiesByName.interaction.metadataKeys
        const dimensions = () => {
            const entity = hitbox()
            return entity && { entity, width: entity.metadata[metadata.indexOf('width')], height: entity.metadata[metadata.indexOf('height')] }
        }
        await env.context.waitUntil(() => {
            const box = dimensions()
            return box?.width > 0 && box?.height > 0
        }, { label: 'node interaction entity reports its hitbox size', timeoutMs: 5000 })
        const { entity, width, height } = dimensions()
        const original = { width: entity.width, height: entity.height }
        Object.assign(entity, { width, height })
        try {
            await rightClickEntity(env, entity)
        } finally {
            Object.assign(entity, original)
        }
        await serverTicks(env, 6)
        const window = env.bot.currentWindow
        const title = window ? String(window.title) : null
        await closeWindow(env)
        return { opened: Boolean(window), title }
    }
    const noCrook = await open()
    check(env, !noCrook.opened, 'the held node does not open the node panel', noCrook)
    const given = await qaSetup(env, 'give', 'golemancy:crook', 1)
    const material = given.slots.find(slot => slot.custom)?.material.replace(/^minecraft:/, '')
    await env.context.waitUntil(() => env.bot.inventory.items().some(item => item.name === material), { label: 'the crook arrives', timeoutMs: 5000 })
    await env.bot.equip(env.bot.inventory.items().find(item => item.name === material), 'hand')
    await serverTicks(env, 3)
    const crook = await open()
    check(env, crook.opened, 'the crook opens the placed node panel', crook)
    recordControl(env, { measure: 'node inventory opened by the same click', positive: crook.opened,
        negative: noCrook.opened, positiveDetail: crook, negativeDetail: noCrook })
}

async function boundGolem(env, features) {
    await learnGolemancyNames(env, ['animus_binding', ...features], 5)
    await op(env, `/xp set ${env.name} 30 levels`, /Set .* experience|Set experience/)
    const bound = await qaSetup(env, 'golem', 'bind', 'minecraft:snow_golem', 'blank', 2, 0)
    check(env, bound.body === 'frost' && bound.id, 'the fixture registered an owned Frost Golem', bound)
    return bound
}

async function selectCrook(env) {
    const given = await qaSetup(env, 'give', 'golemancy:crook', 1)
    const material = given.slots.find(slot => slot.custom)?.material.replace(/^minecraft:/, '')
    await env.context.waitUntil(() => env.bot.inventory.items().some(item => item.name === material),
        { label: 'the crook arrives', timeoutMs: 5000 })
    await env.bot.equip(env.bot.inventory.items().find(item => item.name === material), 'hand')
    await ticks(env, 4)
}

async function adoptGolemStack(env, key) {
    const found = (await probe(env)).inventory.find(item => item.custom && item.id.includes(key))
    check(env, Boolean(found), 'the owner holds the measured Golemancy item', { key })
    env.item.material = found.material.replace(/^minecraft:/, '')
    env.item.probeId = found.id
    env.item.isCustom = true
    await selectItemInHotbar(env, 0)
}

async function dormantPlacement(env) {
    await fill(env, [-1, -1, -3], [6, -1, 3], 'minecraft:stone')
    await fill(env, [-1, 0, -3], [6, 4, 3], 'minecraft:air')
    const bound = await boundGolem(env, ['stasis'])
    await selectCrook(env)
    await env.context.waitUntil(() => Object.values(env.bot.entities).some(entity => entity.name === 'snow_golem'),
        { label: 'the owned Frost Golem is visible', timeoutMs: 5000 })
    const golem = Object.values(env.bot.entities).find(entity => entity.name === 'snow_golem')
    await withSneak(env, true, () => rightClickEntity(env, golem))
    await serverTicks(env, 60)
    await adoptGolemStack(env, 'dormant_golem')
    const { level } = await qaSetup(env, 'learn', 'adapt:golem/stasis', 0)
    check(env, level === 0, 'Stasis is unlearned for the ordinary placement')
    const placement = async () => {
        const ground = at(env, 3, -1, 2)
        await rightClickBlock(env, ground, { face: { x: 0, y: 1, z: 0 } })
        await serverTicks(env, 12)
        const roster = await qaSetup(env, 'golem', 'snapshot')
        return { block: blockAtPosition(env, at(env, 3, 0, 2))?.name,
            packed: (await snapshot(env)).inventory, awake: roster.golems.some(golem => golem.id === bound.id) }
    }
    const unlearned = await placement()
    check(env, unlearned.block === 'air' && unlearned.packed === 1 && !unlearned.awake,
        'without Stasis the placement leaves the cell empty and the same golem packed', unlearned)
    await learnTop(env, 'adapt:golem/stasis')
    const learned = await placement()
    check(env, learned.block === 'air' && learned.packed === 0 && learned.awake,
        'the learned gesture awakens the same golem and spends its stack', learned)
    recordControl(env, { measure: 'the same packed golem remains after the ordinary placement',
        positive: unlearned.packed, negative: learned.packed, positiveDetail: unlearned, negativeDetail: learned })
}

async function nonBlockPlacement(env) {
    const core = env.entry.item === 'golemancy:shattered_core'
    let sourceGolem
    if (core) {
        await fill(env, [-1, -1, -3], [6, -1, 3], 'minecraft:stone')
        await fill(env, [-1, 0, -3], [6, 4, 3], 'minecraft:air')
        sourceGolem = await boundGolem(env, ['mending'])
        await op(env, `/execute at ${env.name} run kill @e[type=minecraft:snow_golem,tag=mwproof,distance=..4,limit=1]`, /Killed/)
        await serverTicks(env, 16)
        const drop = Object.values(env.bot.entities).find(entity => entity.name === 'item' && entity.position.distanceTo(env.bot.entity.position) < 5)
        check(env, Boolean(drop), 'the dying Golemancy golem drops an item')
        await op(env, `/tp ${env.name} ${drop.position.x} ${drop.position.y} ${drop.position.z}`, /Teleported/)
        await serverTicks(env, 40)
        await adoptGolemStack(env, 'shattered_core')
        await op(env, `/tp ${env.name} ${env.origin.x + 0.5} ${env.origin.y} ${env.origin.z + 0.5}`, /Teleported/)
    } else await prep(env, { learn: false, amount: 4 })
    check(env, !env.bot.registry.blocksByName[env.item.material], 'the actual held item has a non-block base', { material: env.item.material })
    const attempt = async z => {
        const start = env.spawned.length
        const before = (await snapshot(env)).inventory
        await rightClickBlock(env, at(env, 2, -1, z), { face: { x: 0, y: 1, z: 0 } })
        await serverTicks(env, 5)
        return { block: blockAtPosition(env, at(env, 2, 0, z))?.name, before, after: (await snapshot(env)).inventory,
            projectiles: env.spawned.slice(start).filter(entity => entity.type === 'snowball').length }
    }
    const holding = hand => event => event.kind === 'interact' && event.hand === hand
        && event.item?.toLowerCase() === env.item.material
    const main = await ordinaryTrace(env, 'block click with item in the main hand', () => attempt(-2), holding('HAND'))
    await equipOffhand(env)
    env.bot.setQuickBarSlot(8)
    await ticks(env, 4)
    check(env, !env.bot.heldItem && env.bot.inventory.slots[45]?.name === env.item.material,
        'the second gesture uses the same item in the off hand')
    const off = await ordinaryTrace(env, 'block click with item in the off hand', () => attempt(2), holding('OFF_HAND'))
    check(env, main.block === 'air' && off.block === 'air', 'neither hand left a block in the target cell', { main, off })
    await giveVanilla(env, 'cobblestone', 1)
    await env.bot.equip(env.bot.inventory.items().find(stack => stack.name === 'cobblestone'), 'hand')
    await ticks(env, 4)
    const plain = await ordinaryTrace(env, 'plain cobblestone block placement', () => attempt(0))
    check(env, plain.block === 'cobblestone', 'a placeable control placed a block with the same gesture', plain)
    record(env, 'ordinary main-hand, off-hand and placeable control readbacks', { main, off, plain })
    if (core) await rebuildWithCore(env, sourceGolem.id)
    else {
        await selectItemInHotbar(env, 0)
        await throwBoundSnowball(env)
    }
    throw new Blocked('the supported ordinary use and separate placement control ran; the non-block base supplied no BlockPlaceEvent cancellation witness')
}

async function inputTrace(context, player, action) {
    const token = `ie${randomBytes(5).toString('hex')}`
    return fixtureJson(context, `/adaptqa proof golem ${player} events ${action} ${token}`, `PROOF ${token}`)
}

async function ordinaryTrace(env, label, action, expectedEvent) {
    await inputTrace(env.context, env.name, 'on')
    try {
        const result = await action()
        const trace = await inputTrace(env.context, env.name, 'read')
        record(env, label, { events: trace.events, result })
        check(env, trace.watching && trace.events.some(expectedEvent || (event => event.kind === 'interact')),
            'the server observed the expected kind of real input', { label })
        return result
    } finally {
        await inputTrace(env.context, env.name, 'off')
    }
}

async function throwBoundSnowball(env) {
    const web = 'adapt:ranged/webshot'
    await qaSetup(env, 'skill', 'ranged', 30)
    const { level } = await qaSetup(env, 'learn', web, 0)
    check(env, level === 0, 'Web Bomb is unlearned for the first actual throw')
    await fill(env, [3, 0, -1], [3, 2, 1], 'minecraft:stone')
    const target = at(env, 3, 1, 0)
    await untilBlock(env, target, 'stone')
    const count = () => {
        let webs = 0
        for (let x = 1; x <= 5; x++) {
            for (let y = 0; y <= 3; y++) {
                for (let z = -2; z <= 2; z++) {
                    if (blockAtPosition(env, at(env, x, y, z))?.name === 'cobweb') webs++
                }
            }
        }
        return webs
    }
    const throwAtWall = async () => {
        const before = (await snapshot(env)).inventory
        const spawnStart = env.spawned.length
        await withSneak(env, true, () => rightClickBlock(env, target, { face: { x: -1, y: 0, z: 0 } }))
        await serverTicks(env, 8)
        return { webs: count(), spent: before - (await snapshot(env)).inventory,
            snowballs: env.spawned.slice(spawnStart).filter(event => event.type === 'snowball').length }
    }
    check(env, count() === 0, 'the impact site starts without cobwebs')
    const plain = await ordinaryTrace(env, 'bound snowball use with Web Bomb unlearned', throwAtWall)
    check(env, plain.spent === 1 && plain.snowballs === 1 && plain.webs === 0,
        'the unlearned use launches and spends one snowball without placing webs', plain)
    await learnTop(env, web)
    const learned = await ordinaryTrace(env, 'bound snowball use with Web Bomb learned', throwAtWall)
    check(env, learned.spent === 1 && learned.snowballs === 1 && learned.webs > 0,
        'the learned throw spends one snowball and produces webs after impact', learned)
    record(env, 'supported-use comparison', { measure: 'cobweb blocks after the same snowball throw',
        learned: learned.webs, unlearned: plain.webs, learnedDetail: learned, unlearnedDetail: plain })
}

async function rebuildWithCore(env, sourceId) {
    const mending = 'adapt:golem/mending'
    await summon(env, 'minecraft:snow_golem', 2, 0, 1, '{NoAI:1b}')
    const body = await untilEntity(env, entity => entity.name === 'snow_golem', 'the unbound Frost Golem is visible')
    const rebuild = async () => {
        await withSneak(env, true, () => rightClickEntity(env, body))
        await serverTicks(env, 10)
        const roster = await qaSetup(env, 'golem', 'snapshot')
        return { cores: (await snapshot(env)).inventory, restored: roster.golems.some(golem => golem.id === sourceId) }
    }
    const entityClick = event => event.kind.startsWith('interact') && event.entity === 'SNOW_GOLEM' && event.sneaking
    await learnTop(env, mending)
    const offhand = await ordinaryTrace(env, 'off-hand sneak use with Mending learned', rebuild,
        event => entityClick(event) && event.hand === 'OFF_HAND')
    check(env, offhand.cores === 1 && !offhand.restored, 'off-hand use retains the core without rebuilding', offhand)
    await selectItemInHotbar(env, 0)
    const { level } = await qaSetup(env, 'learn', mending, 0)
    check(env, level === 0, 'Mending is unlearned for the matched main-hand gesture')
    const mainHandClick = event => entityClick(event) && event.hand === 'HAND'
    const plain = await ordinaryTrace(env, 'main-hand sneak use with Mending unlearned', rebuild, mainHandClick)
    check(env, plain.cores === 1 && !plain.restored, 'the level-zero attempt keeps the core and does not rebuild', plain)
    await learnTop(env, mending)
    const learned = await ordinaryTrace(env, 'main-hand sneak use with Mending learned', rebuild, mainHandClick)
    check(env, learned.cores === 0 && learned.restored, 'Mending consumes the core and restores the same Golemancy ID', learned)
    record(env, 'supported-use comparison', { measure: 'original Golemancy ID restored by using the core',
        learned: learned.restored, unlearned: plain.restored, learnedDetail: learned, unlearnedDetail: plain })
}

const followups = new Map([
    ['adapt:architect/elevator#el_jump', rideElevator],
    ['adapt:architect/elevator#el_sneak', rideElevator],
    ['golemancy:node/<guard|collection|deposit|harvest|lumber|breaker|pasture|input|filter|fishing>#node_open', nodePanel],
    ['golemancy:dormant_golem (frost|copper|iron|bone)#dg_unhandled', dormantPlacement],
    ['adapt:bound_snowball#guard_place', nonBlockPlacement],
    ['golemancy:shattered_core#guard_place', nonBlockPlacement],
])

async function traceRicochet(entry, ctx) {
    const bot = ctx.actor.bot
    const qa = ctx.qa
    let forced
    let watching = false
    const observed = []
    const note = row => {
        if (watching && observed.length < 128) observed.push({ clock: Date.now(), ...row })
    }
    const spawned = entity => {
        if (entity.name === 'arrow' || entity.name === 'zombie') {
            note({ kind: 'spawn', type: entity.name, id: entity.id, at: entity.position.toString() })
        }
    }
    const hurt = entity => {
        if (entity.name === 'zombie') note({ kind: 'hurt', id: entity.id, at: entity.position.toString() })
    }
    const velocity = packet => {
        if (bot.entities[packet.entityId]?.name === 'arrow' && packet.velocity) {
            const { x, y, z } = packet.velocity
            note({ kind: 'velocity', id: packet.entityId, x, y, z })
        }
    }
    const context = Object.create(ctx.context)
    context.command = async (command, ...args) => {
        if (!/^\/kill @e\[tag=adaptproof_[a-z0-9]+,type=minecraft:zombie\]$/.test(command)) {
            return ctx.context.command(command, ...args)
        }
        const previous = Object.values(bot.entities).filter(entity => entity.name === 'zombie'
            && entity.position.distanceTo(bot.entity.position) < 12).map(entity => entity.id)
        const result = await ctx.context.command(command, ...args)
        await ctx.context.waitUntil(() => previous.every(id => !bot.entities[id]), {
            label: 'the prior zombies have despawned before the next lock attempt', timeoutMs: 5000,
        })
        note({ kind: 'previous-targets-removed', ids: previous })
        return result
    }
    const scope = {
        ...qa,
        async learn(player, id, level) {
            const reply = await qa.learn(player, id, level)
            if (id === 'adapt:ranged/upgrade/trueflight' && reply?.level > 0 && !watching) {
                const x = Math.floor(bot.entity.position.x)
                const z = Math.floor(bot.entity.position.z)
                forced = `${x - 4} ${z - 8} ${x + 40} ${z + 8}`
                await ctx.context.command(`/execute at ${player} run forceload add ${forced}`, /marked|force loading|marked for force loading/i)
                const trace = await inputTrace(ctx.context, player, 'on')
                watching = trace?.ok === true
                note({ kind: 'learn', id, level: reply.level })
            }
            return reply
        },
    }
    bot.on('entitySpawn', spawned)
    bot.on('entityHurt', hurt)
    bot._client.on('entity_velocity', velocity)
    try {
        const mismatches = []
        let result
        for (let attempt = 0; attempt < 3; attempt++) {
            result = await proveItem(entry, { ...ctx, context, qa: scope })
            const reason = result.evidence.reason ?? ''
            if (result.status !== 'fail' || watching || !/no matching one-arrow impact|damage equals a plain vanilla arrow/.test(reason)) break
            mismatches.push(result.evidence.steps.filter(step => step.launch || step.ok === false))
        }
        const input = watching ? await inputTrace(ctx.context, bot.username, 'read') : null
        return { ...result, evidence: { ...result.evidence, learnedRicochetTrace: { forced, input, observed, mismatches } } }
    } finally {
        bot.off('entitySpawn', spawned)
        bot.off('entityHurt', hurt)
        bot._client.off('entity_velocity', velocity)
        if (watching) await inputTrace(ctx.context, bot.username, 'off')
        if (forced) await ctx.context.command(`/execute at ${bot.username} run forceload remove ${forced}`, /unmarked|force loading|marked for force loading/i)
    }
}

export async function prove(entry, ctx) {
    if (entry.id === 'adapt:ranged/tool/ricochet_arrow#rc_vanilla_flight') return traceRicochet(entry, ctx)
    const run = followups.get(entry.id)
    if (!run) return proveItem(entry, ctx)
    const meta = loadReference(ctx.project).items.find(item => item.id === entry.item)
    const resolved = { ...concreteItem(entry.item), ...giveTarget(entry.item, meta?.obtain) }
    const env = await createEnv(ctx, entry, resolved)
    env.obtain = OBTAINERS[env.item.id]
    try {
        await run(env)
        return { status: 'pass', evidence: { ...evidenceOf(env), control: env.control } }
    } catch (error) {
        if (error instanceof Blocked) return { status: 'blocked', evidence: { ...evidenceOf(env), reason: error.message } }
        if (error instanceof ProofFailure) return { status: 'fail', evidence: { ...error.evidence, reason: error.message } }
        throw error
    } finally {
        await disposeEnv(env)
    }
}
