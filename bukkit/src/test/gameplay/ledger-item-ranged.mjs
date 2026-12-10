import {
    at, buildArena, check, giveItem, giveVanilla, op, probe, record, recordControl, setBlock, setupPhase, summon, ticks, untilEntity,
} from './ledger-item-actions.mjs'
import { qaSetup } from './ledger-item-families.mjs'
import { learnOwner, prep } from './ledger-item-bespoke.mjs'

// Server ticks of draw. Arrow damage is ceil(2 x impact speed), so it steps every ~3 ticks of draw; 9-11 ticks all give 3,
// which covers the tick or two a release can land late. A full draw is a crit with a random bonus.
const DRAW_TICKS = 9
const DRAW_ATTEMPTS = 3
const TARGET = [6, 0, 0]
const NEIGHBOR = [6, 0, 3]
const WALL = [6, 0, -4]

const dataValue = reply => String(reply).split('entity data:').pop().trim()
const numberOf = reply => Number.parseFloat(dataValue(reply).replace(/[a-z]$/i, ''))
const arrowCount = env => env.bot.inventory.slots.slice(9, 46)
    .reduce((total, item) => total + (item?.name === 'arrow' ? item.count : 0), 0)

const readEntity = (env, position, path) => op(env, `/data get entity @e[tag=${env.tag},type=minecraft:zombie,x=${position.x + 0.5},y=${position.y},z=${position.z + 0.5},distance=..8,limit=1,sort=nearest] ${path}`, /entity data|No entity|Found no|Expected|Invalid/i)

async function equipBow(env) {
    await giveVanilla(env, 'bow', 1)
    const bow = env.bot.inventory.items().find(item => item.name === 'bow')
    await env.bot.equip(bow, 'hand')
    await ticks(env, 3)
}

/** Draws the bow held in the main hand at a world point and releases once the server has counted the given ticks of draw. */
async function drawAt(env, point, { draw = DRAW_TICKS, height = 1.6 } = {}) {
    await env.bot.lookAt(env.bot.entity.position.clone().set(point.x + 0.5, point.y + height, point.z + 0.5), true)
    await ticks(env, 2)
    // A draw the server drops (an inventory resync mid-draw cancels it) spends no arrow; the release is then repeated.
    for (let attempt = 0; attempt < DRAW_ATTEMPTS; attempt++) {
        const arrows = arrowCount(env)
        env.bot.activateItem()
        const start = (await probe(env)).tick
        await env.context.waitUntil(async () => (await probe(env)).tick >= start + draw, { label: `${draw} server ticks of draw`, timeoutMs: 15000 })
        env.bot.deactivateItem()
        await ticks(env, 6)
        if (arrowCount(env) < arrows) return
        await ticks(env, 6)
    }
}

async function witnessedDraw(env, point, draw, height = 1.6) {
    await env.bot.lookAt(env.bot.entity.position.clone().set(point.x + 0.5, point.y + height, point.z + 0.5), true)
    await ticks(env, 3)
    const launches = []
    const observe = packet => {
        const entity = env.bot.entities[packet.entityId]
        const velocity = packet.velocity
        if (entity?.name === 'arrow' && velocity && entity.position.distanceTo(env.bot.entity.position) < 3) {
            launches.push({ speed: Math.hypot(velocity.x, velocity.y, velocity.z), id: entity.id })
        }
    }
    env.bot._client.on('spawn_entity', observe)
    try {
        const held = env.bot.heldItem
        const slot = env.bot.quickBarSlot
        env.bot.activateItem()
        const used = env.bot.usingHeldItem === true
        await ticks(env, draw)
        const clientClearedUse = used && !env.bot.usingHeldItem
        // Mineflayer clears usingHeldItem on any entity status packet. Release the accepted draw if the bow stayed selected.
        if (used && env.bot.quickBarSlot === slot && env.bot.heldItem?.type === held?.type
                && env.bot.heldItem?.count === held?.count) env.bot.usingHeldItem = true
        env.bot.deactivateItem()
        await ticks(env, 10)
        return { used, clientClearedUse, launches }
    } finally {
        env.bot._client.off('spawn_entity', observe)
    }
}

/** One shot at a mob standing still: health taken, the caged or bounced effect and the arrows spent. */
async function mobShot(env, kind, draw = null) {
    await op(env, `/kill @e[tag=${env.tag},type=minecraft:zombie]`, /Killed|No entity|No entities/).catch(() => {})
    await summon(env, 'minecraft:zombie', ...TARGET, '{NoAI:1b,Silent:1b}')
    const target = at(env, ...TARGET)
    if (kind === 'ricochet') await summon(env, 'minecraft:zombie', ...NEIGHBOR, '{NoAI:1b,Silent:1b}')
    // The arena is at noon: a zombie burning in the sun loses health with no arrow, which reads as damage or a bounce.
    await op(env, `/effect give @e[tag=${env.tag},type=minecraft:zombie] minecraft:fire_resistance infinite 0 true`, /Applied|Gave|effect/i)
    const neighbor = at(env, ...NEIGHBOR)
    await untilEntity(env, entity => entity.name === 'zombie', 'zombie visible')
    await ticks(env, 5)
    const startY = numberOf(await readEntity(env, target, 'Pos[1]'))
    const before = arrowCount(env)
    const launch = draw === null ? await drawAt(env, target) : await witnessedDraw(env, target, draw)
    await ticks(env, 30)
    const healthAfter = numberOf(await readEntity(env, target, 'Health'))
    const damage = 20 - healthAfter
    const effects = dataValue(await readEntity(env, target, 'active_effects'))
    const lifted = numberOf(await readEntity(env, target, 'Pos[1]')) - startY
    const caged = /levitation|slowness/i.test(effects) || (Number.isFinite(lifted) && lifted > 0.4)
    const neighborDamage = kind === 'ricochet' ? 20 - numberOf(await readEntity(env, neighbor, 'Health')) : 0
    return { damage, caged, bounced: neighborDamage > 0, neighborDamage, spent: before - arrowCount(env),
        effects: effects.slice(0, 80), ...(launch ? { launch } : {}) }
}

/** One shot at a stone wall: whether the stuck arrow can be picked up like a normal one (pickup 1). */
async function wallShot(env) {
    const wall = await setBlock(env, ...WALL, 'minecraft:stone')
    const launch = await witnessedDraw(env, wall, 15, 1.2)
    await ticks(env, 25)
    const reply = await op(env, `/data get entity @e[type=minecraft:arrow,x=${wall.x + 0.5},y=${wall.y + 0.5},z=${wall.z + 0.5},distance=..3,limit=1,sort=nearest] pickup`, /entity data|No entity|Found no|Expected|Invalid/i)
    await op(env, `/kill @e[type=minecraft:arrow,distance=..40]`, /Killed|No entity|No entities/).catch(() => {})
    return { pickup: dataValue(reply), wallLaunch: launch }
}

async function fireCase(env, kind) {
    await prep(env, { amount: 4, setup: () => equipBow(env) })
    const shot = await mobShot(env, kind)
    record(env, `${kind} arrow shot`, shot)
    check(env, shot.spent === 1, `one ${kind} arrow consumed by the shot`, { spent: shot.spent })
    check(env, kind === 'snare' ? shot.caged : shot.bounced, kind === 'snare' ? 'the target is caged (levitating or lifted)' : 'the arrow bounced onto the second target (it took damage)', { shot })
}

async function flightCase(env, kind) {
    env.notes.owners = []
    await setupPhase(env, async () => {
        await buildArena(env)
        await qaSetup(env, 'reset')
        await equipBow(env)
    })
    const ammo = async custom => {
        await op(env, `/clear ${env.name} minecraft:arrow`, /Removed|No items/i)
        if (custom) await giveItem(env, 5)
        else await giveVanilla(env, 'arrow', 5)
        const arrows = env.bot.inventory.items().find(item => item.name === 'arrow')
        check(env, arrows?.count === 5, 'the bow starts with a fresh arrow stack', { custom, count: arrows?.count })
        await env.bot.equip(env.bot.inventory.items().find(item => item.name === 'bow'), 'hand')
        await ticks(env, 8)
    }
    const effect = shot => kind === 'snare' ? shot.caged : shot.bounced
    const witnessHit = async (label, speedToMatch = null, learned = false) => {
        for (const duration of learned ? [14, 16, 18, 15] : [12, 12, 13, 11]) {
            const shot = await mobShot(env, kind, duration)
            record(env, label, { duration, ...shot })
            const speed = shot.launch.launches[0]?.speed
            if (shot.spent === 1 && shot.damage > 0 && shot.launch.used && shot.launch.launches.length === 1
                    && speed > 0 && speed < 2.5 && (speedToMatch === null || Math.abs(speedToMatch - speed) < 0.12)
                    && (!learned || effect(shot))) return shot
        }
        check(env, false, learned ? `${label}: no cage or bounce was measured after the learned shot`
            : `${label}: no matching one-arrow impact was measured`)
    }
    await ammo(false)
    const vanilla = await witnessHit('vanilla arrow impact')
    await ammo(true)
    const plain = await witnessHit('unlearned Adapt arrow impact', vanilla.launch.launches[0].speed)
    await ammo(false)
    Object.assign(vanilla, await wallShot(env))
    await ammo(true)
    Object.assign(plain, await wallShot(env))
    record(env, 'vanilla arrow baseline', vanilla)
    record(env, `unlearned ${kind} arrow`, plain)
    check(env, plain.damage === vanilla.damage && plain.damage > 0, 'damage equals a plain vanilla arrow at the same draw', { plain: plain.damage, vanilla: vanilla.damage })
    check(env, plain.wallLaunch.launches.length === 1 && vanilla.wallLaunch.launches.length === 1
        && plain.pickup === vanilla.pickup && plain.pickup === '1b',
        'the two newly embedded arrows both carry vanilla pickup mode', { plain: plain.pickup, vanilla: vanilla.pickup })
    check(env, !plain.caged && !plain.bounced, kind === 'snare' ? 'no cage formed' : 'no bounce happened', { caged: plain.caged, bounced: plain.bounced })
    check(env, plain.spent === 1 && vanilla.spent === 1, 'exactly one arrow consumed', { plain: plain.spent, vanilla: vanilla.spent })
    await learnOwner(env)
    await ammo(true)
    const learned = await witnessHit('learned Adapt arrow impact', null, true)
    record(env, `learned ${kind} arrow`, learned)
    recordControl(env, {
        measure: kind === 'snare' ? 'the target is caged after impact' : 'the second target took ricochet damage',
        positive: effect(learned), negative: effect(plain), positiveDetail: learned, negativeDetail: plain, vanilla,
    })
}

export const RANGED_CASES = {
    'sa_fire': env => fireCase(env, 'snare'),
    'rc_fire': env => fireCase(env, 'ricochet'),
    'sa_vanilla_flight': env => flightCase(env, 'snare'),
    'rc_vanilla_flight': env => flightCase(env, 'ricochet'),
}
