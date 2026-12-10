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
const arrowCount = env => env.bot.inventory.items().filter(item => item.name === 'arrow').reduce((total, item) => total + item.count, 0)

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

/** One shot at a mob standing still: health taken, the caged or bounced effect and the arrows spent. */
async function mobShot(env, kind) {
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
    await drawAt(env, target)
    await ticks(env, 30)
    const healthAfter = numberOf(await readEntity(env, target, 'Health'))
    const damage = 20 - healthAfter
    const effects = dataValue(await readEntity(env, target, 'active_effects'))
    const lifted = numberOf(await readEntity(env, target, 'Pos[1]')) - startY
    const caged = /levitation|slowness/i.test(effects) || (Number.isFinite(lifted) && lifted > 0.4)
    const neighborDamage = kind === 'ricochet' ? 20 - numberOf(await readEntity(env, neighbor, 'Health')) : 0
    return { damage, caged, bounced: neighborDamage > 0, neighborDamage, spent: before - arrowCount(env), effects: effects.slice(0, 80) }
}

/** One shot at a stone wall: whether the stuck arrow can be picked up like a normal one (pickup 1). */
async function wallShot(env) {
    const wall = await setBlock(env, ...WALL, 'minecraft:stone')
    // Aimed high: the short draw drops the arrow about half to one block over this distance.
    await drawAt(env, wall, { height: 1.2 })
    await ticks(env, 25)
    const reply = await op(env, `/data get entity @e[type=minecraft:arrow,x=${wall.x + 0.5},y=${wall.y + 0.5},z=${wall.z + 0.5},distance=..3,limit=1,sort=nearest] pickup`, /entity data|No entity|Found no|Expected|Invalid/i)
    await op(env, `/kill @e[type=minecraft:arrow,distance=..40]`, /Killed|No entity|No entities/).catch(() => {})
    return { pickup: dataValue(reply) }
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
        await giveVanilla(env, 'arrow', 4)
        await env.bot.equip(env.bot.inventory.items().find(item => item.name === 'bow'), 'hand')
    })
    const vanilla = { ...(await mobShot(env, kind)), ...(await wallShot(env)) }
    record(env, 'vanilla arrow baseline', vanilla)
    await op(env, `/clear ${env.name} minecraft:arrow`, /Removed|No items/i).catch(() => {})
    await giveItem(env, 4)
    await env.bot.equip(env.bot.inventory.items().find(item => item.name === 'bow'), 'hand')
    const plain = { ...(await mobShot(env, kind)), ...(await wallShot(env)) }
    record(env, `unlearned ${kind} arrow`, plain)
    check(env, plain.damage === vanilla.damage && plain.damage > 0, 'damage equals a plain vanilla arrow at the same draw', { plain: plain.damage, vanilla: vanilla.damage })
    check(env, plain.pickup === vanilla.pickup && plain.pickup === '1b', 'the arrow can be picked up like a normal arrow', { plain: plain.pickup, vanilla: vanilla.pickup })
    check(env, !plain.caged && !plain.bounced, kind === 'snare' ? 'no cage formed' : 'no bounce happened', { caged: plain.caged, bounced: plain.bounced })
    check(env, plain.spent === 1 && vanilla.spent === 1, 'exactly one arrow consumed', { plain: plain.spent, vanilla: vanilla.spent })
    await learnOwner(env)
    const learned = await mobShot(env, kind)
    record(env, `learned ${kind} arrow`, learned)
    const tuple = shot => ({ damage: shot.damage, pickup: shot.pickup ?? null, effect: kind === 'snare' ? shot.caged : shot.bounced, consumed: shot.spent })
    const effectKey = kind === 'snare' ? 'caged' : 'bounced'
    recordControl(env, {
        measure: 'damage, pickup, cage or bounce, consumed tuple',
        positive: tuple({ ...learned, pickup: plain.pickup }), negative: tuple(plain), setupOk: learned[effectKey] === true,
        vanilla: tuple(vanilla),
    })
    check(env, learned[effectKey] === true, 'the same arrow from a player with the upgrade forms the cage or bounces, so the measurement can tell the two apart', { learned })
}

export const RANGED_CASES = {
    'sa_fire': env => fireCase(env, 'snare'),
    'rc_fire': env => fireCase(env, 'ricochet'),
    'sa_vanilla_flight': env => flightCase(env, 'snare'),
    'rc_vanilla_flight': env => flightCase(env, 'ricochet'),
}
