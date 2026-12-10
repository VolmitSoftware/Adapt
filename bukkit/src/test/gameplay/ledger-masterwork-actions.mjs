import { readFileSync } from 'node:fs'
import { fixtureJson } from './fixture-json.mjs'
import { doubleJump } from './client-input.mjs'
import { synchronizePlayerInput } from './player-input.mjs'
import { ringSpots } from './ledger-item-actions.mjs'
import { BLOCK_REACH, ENTITY_REACH, aim, eyePosition, faceCentre, pick } from './vanilla-clicks.mjs'

export const PROOF_TAG = 'mwproof'
/** Tag of the creatures a row aims at, kept apart from staged golems so a target probe finds the creature. */
export const TARGET_TAG = 'mwtarget'

const ANY_REPLY = /./

/** Vanilla's failure replies, which any command can answer with. */
const COMMAND_ERROR = /^(Unknown or incomplete command|Incorrect argument|Invalid |Expected |No entity was found|No player was found|Found no elements|Only one |That position is not loaded)|<--\[HERE\]/

/** Vanilla's success replies by command verb; an `execute` with no `run` answers with its test result. */
const VERB_REPLY = {
    'execute': /^Test (passed|failed)/,
    fill: /^(Successfully filled|No blocks were filled)/,
    clone: /^(Successfully cloned|No blocks were cloned)/,
    setblock: /^(Changed the block|Could not set the block)/,
    data: /has the following (entity|block|storage) data|^Modified |^Nothing changed/,
    summon: /^Summoned new /,
    kill: /^Killed /,
    tp: /^Teleported /,
    teleport: /^Teleported /,
    clear: /^(Removed \d+ item|Found \d+ matching item|No items were found)/,
    give: /^Gave /,
    item: /^(Replaced a slot|Replaced \d+ slots|No targets accepted)/,
    effect: /^(Applied effect|Removed (every )?effect|Unable to apply|Target has no effects)/,
    xp: /^(Gave|Set|Removed) /,
    experience: /^(Gave|Set|Removed) /,
    attribute: /^(Changed base value|Added modifier|Removed modifier|Value of|Base value of)/,
    damage: /^Applied \S+ damage/,
    weather: /^Set the weather/,
    gamerule: /^Gamerule /,
    ride: / (started|stopped) riding /,
    adaptqa: /^ADAPT_QA /,
    scoreboard: /^(Created new objective|An objective already exists|Reset |Set |Can't get value)| has -?\d+ \[/,
}

/**
 * The reply pattern of an operator command: the verb that finally runs (past any `execute ... run`) picks it, and every
 * command may also fail with a vanilla error. A broadcast or another player's chat matches neither.
 */
export function replyPattern(command) {
    const verb = finalVerb(command)
    const own = VERB_REPLY[verb]
    return own ? new RegExp(`${own.source}|${COMMAND_ERROR.source}`) : COMMAND_ERROR
}

/** The verb that finally runs past any `execute ... run`; 'execute' when the command is a bare `execute if|unless` test. */
export function finalVerb(command) {
    let text = String(command).trim().replace(/^\//, '')
    while (/^execute\s/.test(text)) {
        const at = text.indexOf(' run ')
        if (at < 0) return 'execute'
        text = text.slice(at + 5).trim()
    }
    return text.split(/\s+/)[0].replace(/^minecraft:/, '')
}

let opSequence = 0

/**
 * Runs an operator command and returns its own reply lines. With an `expected` pattern it waits for that reply; without
 * one it sends a marker after the command and keeps the lines before the marker that match the command's reply pattern.
 * Either way a broadcast that lands while the command runs is dropped, never read as the reply.
 */
export async function op(context, command, expected = ANY_REPLY, timeoutMs = 5000) {
    // `/./` takes any line, a broadcast included, so it asks for the command's own reply pattern instead.
    const own = !(expected instanceof RegExp && expected.source === ANY_REPLY.source)
    const pattern = own ? expected : replyPattern(command)
    const marker = `MWOP ${process.pid.toString(36)}${(++opSequence).toString(36)}`
    const lines = []
    let failure = null
    const listener = message => lines.push(String(message))
    context.bot.on('messagestr', listener)
    try {
        if (own) {
            await context.command(command, expected, timeoutMs)
        } else {
            await context.command(command)
            await context.command(`/tellraw @s "${marker}"`, marker, timeoutMs)
        }
    } catch (error) {
        failure = `command failed: ${error?.message ?? error}`
    } finally {
        context.bot.off('messagestr', listener)
    }
    const end = lines.indexOf(marker)
    const replies = (end < 0 ? lines : lines.slice(0, end)).filter(line => {
        pattern.lastIndex = 0
        return pattern.test(line)
    })
    if (failure) replies.push(failure)
    return replies.join('\n')
}

let skillxSequence = 0

/** `/adaptqa proof skillx <player> <action> ...args`: the fixture's config, block and count helpers. */
export async function skillx(run, action, ...args) {
    const token = `mx${process.pid.toString(36)}${(++skillxSequence).toString(36)}`
    const command = ['/adaptqa proof skillx', run.player, action, ...args.map(String), token].join(' ')
    const record = { verb: 'skillx', args: [action, ...args] }
    try {
        record.reply = await fixtureJson(run.ctx.context, command, `PROOF ${token}`, 20000)
    } catch (error) {
        record.error = String(error?.message ?? error)
    }
    run.commands?.push(record)
    return record
}

/** The number a vanilla query answered with: an entity count, a data value, or 1/0 for a passed or failed test. */
export function parseWorldNumber(text) {
    // Vanilla 26.x prints "Test passed. Count: N"; older versions "Test passed, count: N".
    const count = /count: (-?\d+)/i.exec(text)
    if (count) return Number(count[1])
    const data = /(?:entity|block|storage) data: (-?\d+(?:\.\d+)?)[bsLfd]?/.exec(text)
    if (data) return Number(data[1])
    const filled = /(?:filled|cloned) (\d+) block/.exec(text)
    if (filled) return Number(filled[1])
    const found = /Found (\d+) matching item/.exec(text)
    if (found) return Number(found[1])
    if (/Test passed/.test(text)) return 1
    if (/Test failed|No entity was found|Found no elements|No blocks were filled|No items were found/.test(text)) return 0
    return null
}

/** A UUID string in NBT int-array form, `[I;a,b,c,d]`, as an entity Owner field takes it. */
export function uuidInts(uuid) {
    const hex = String(uuid ?? '').replace(/-/g, '')
    if (hex.length !== 32) return '[I;0,0,0,0]'
    const ints = [0, 8, 16, 24].map(at => Number.parseInt(hex.slice(at, at + 8), 16) | 0)
    return `[I;${ints.join(',')}]`
}

/** Runs `command` at the actor; `modifiers` are execute subcommands placed before its `run` (each ending in a space). */
export async function atActor(run, command, modifiers = '') {
    const text = command.replace(/\{tag\}/g, PROOF_TAG).replace(/\{player\}/g, run.player).replace(/\{opponent\}/g, run.opponent)
        .replace(/\{uuid\}/g, String(run.ctx?.actor?.bot?.player?.uuid ?? ''))
        .replace(/\{uuidInts\}/g, () => uuidInts(run.ctx?.actor?.bot?.player?.uuid))
    const line = `/execute at ${run.player} ${modifiers}run ${text}`
    // The server kicks a client whose chat command passes 256 characters, which ends the whole shard.
    if (line.length > CHAT_COMMAND_LIMIT) throw new Error(`command is ${line.length} characters, over ${CHAT_COMMAND_LIMIT}: ${text.slice(0, 80)}`)
    return op(run.ctx.context, line, /./)
}

const CHAT_COMMAND_LIMIT = 256

/**
 * Stands where the crosshair rests on the target within reach: aims from the actor's spot, then from free spots around the
 * point (the actor is teleported there), each checked with the client's own pick. False when none holds; the click that follows then reports why.
 */
async function standOnTarget(run, point, matches, reach, target) {
    const bot = run.ctx.actor.bot
    const holds = async () => {
        await aim(bot, point)
        const eye = eyePosition(bot)
        return Math.hypot(point.x - eye.x, point.y - eye.y, point.z - eye.z) <= reach - 0.05 && matches(pick(bot))
    }
    if (await holds()) return true
    for (const spot of ringSpots(bot, point, reach, target)) {
        await atActor(run, `tp {player} ${spot.x + 0.5} ${spot.y} ${spot.z + 0.5}`)
        for (let t = 0; t < 20 && Math.hypot(bot.entity.position.x - spot.x - 0.5, bot.entity.position.z - spot.z - 0.5) > 0.1; t++) await bot.waitForTicks(1)
        await bot.waitForTicks(2)
        if (await holds()) return true
    }
    return false
}

/** Right-clicks the block's `face` (default the top) from a spot where the crosshair is on it. */
async function clickBlock(run, block, face = null) {
    const bot = run.ctx.actor.bot
    if (typeof bot.world?.raycast !== 'function') return face ? bot.activateBlock(block, face) : bot.activateBlock(block)
    const side = face ?? { x: 0, y: 1, z: 0 }
    const cursor = block.shapes?.length === 0 ? { x: 0.5, y: 0.5, z: 0.5 } : faceCentre(block, side)
    const point = block.position.offset(cursor.x, cursor.y, cursor.z)
    const same = hit => hit.type === 'block' && hit.block.position.x === block.position.x && hit.block.position.y === block.position.y && hit.block.position.z === block.position.z
    await standOnTarget(run, point, same, BLOCK_REACH, { block })
    return bot.activateBlock(block, side, cursor)
}

/** Right-clicks the entity from a spot where the crosshair is on it. */
async function clickEntity(run, entity) {
    const bot = run.ctx.actor.bot
    if (typeof bot.world?.raycast !== 'function') return bot.activateEntity(entity)
    const point = entity.position.offset(0, (entity.height ?? 1.8) / 2, 0)
    await standOnTarget(run, point, hit => hit.type === 'entity' && hit.entity.id === entity.id, ENTITY_REACH, { entity })
    return bot.activateEntity(entity)
}

export async function worldMetrics(run, world = {}) {
    const values = {}
    const lines = {}
    for (const [name, command] of Object.entries(world)) {
        if (COUNT_VERBS.has(finalVerb(command))) {
            const { reply, score } = await countQuery(run, command)
            lines[name] = [reply, score].filter(Boolean).join('\n')
            values[name] = countValue(reply, score)
        } else {
            lines[name] = await atActor(run, command)
            values[name] = parseWorldNumber(lines[name])
        }
    }
    return { values, lines }
}

/** Queries whose result is a count of what they matched. */
const COUNT_VERBS = new Set(['execute', 'fill', 'clone', 'clear'])
export const COUNT_OBJECTIVE = 'mwcount'
const objectiveReady = new WeakSet()

/** The score a `scoreboard players get` reply names, or null when none is set. */
export function parseScore(text) {
    const match = / has (-?\d+) \[/.exec(String(text ?? ''))
    return match ? Number(match[1]) : null
}

/**
 * A count query's reply text and the score its own `execute store result` wrote. Inside `execute ... run`, 26.x sends
 * nothing for a query that matched nothing, so the zero is read back as a stored score; the score is reset first, so a
 * query that never ran leaves it unset.
 */
async function countQuery(run, command) {
    const context = run.ctx.context
    const holder = `#mwc_${run.player}`
    if (!objectiveReady.has(context)) {
        await op(context, `/scoreboard objectives add ${COUNT_OBJECTIVE} dummy`)
        objectiveReady.add(context)
    }
    await op(context, `/scoreboard players reset ${holder} ${COUNT_OBJECTIVE}`)
    const reply = await atActor(run, command, `store result score ${holder} ${COUNT_OBJECTIVE} `)
    const score = await op(context, `/scoreboard players get ${holder} ${COUNT_OBJECTIVE}`)
    return { reply, score }
}

/**
 * A count from the query's own reply, else from its stored score. Silence alone is never a zero: with no reply and no
 * score (the query never ran, or the read was lost) the count is null, unobserved.
 */
export function countValue(reply, score) {
    return parseWorldNumber(reply) ?? parseScore(score)
}

export async function clearTagged(run) {
    // A killed mob lies dying for 20 ticks; sunk first, it can't be clicked or hit in place of the next sample's mob.
    for (const tag of [PROOF_TAG, TARGET_TAG]) {
        await op(run.ctx.context, `/execute as @e[tag=${tag}] at @s run tp @s ~ -400 ~`, /./)
        await op(run.ctx.context, `/kill @e[tag=${tag}]`, /./)
    }
}

let catalog
/** Max level of an adaptation from the fixture catalog; 1 when the catalog cannot be read. */
export async function maxLevelOf(run, id) {
    if (typeof run.ctx.maxLevelOf === 'function') return run.ctx.maxLevelOf(id)
    try {
        catalog ??= await fixtureJson(run.ctx.context, '/adaptqa catalog mwc', 'CATALOG mwc', 10000)
        for (const skill of catalog.skills ?? []) {
            const found = (skill.adaptations ?? []).find(item => item.name === id)
            if (found) return found.maxLevel ?? 1
        }
    } catch {
        catalog = undefined
    }
    return 1
}

async function face(run) {
    await run.qa('face', run.player, run.opponent, 2)
    await run.ctx.actor.bot.waitForTicks(4)
}

async function hold(run, item) {
    if (!item) return null
    await run.qa('give', run.player, item, 1)
    const bot = run.ctx.actor.bot
    const name = item.replace(/^minecraft:/, '')
    // A copy the previous sample left in the client's inventory view is not the one just given: let the server's update land first.
    await bot.waitForTicks(6)
    for (let i = 0; i < 20 && !bot.inventory.items().some(slot => slot.name === name); i++) await bot.waitForTicks(1)
    const found = bot.inventory.items().find(slot => slot.name === name)
    if (found) await bot.equip(found, 'hand')
    return found?.name ?? null
}

/** Players and mobs the bot sees within `radius`, other than itself: what a duel check counts against. */
function nearby(bot, radius) {
    const self = bot.entity
    return Object.values(bot.entities)
        .filter(entity => entity !== self && (entity.type === 'player' || entity.type === 'hostile' || entity.type === 'mob')
            && entity.position.distanceTo(self.position) <= radius)
        .map(entity => entity.username ?? entity.name)
}

function seen(from, to) {
    return from.bot.entities[to.bot.entity.id] ?? null
}

/** The living entity of type `name` nearest the actor that is still alive, for hits aimed at a staged creature. */
function victimOf(actor, name) {
    return actor.bot.nearestEntity(entity => entity.name === name && entity.isValid !== false) ?? null
}

/**
 * Melee hits on the opponent, or with `victim` on the nearest creature of that entity type (the actor does not move).
 * `before` runs commands at the actor once it stands in place, so creatures can be summoned relative to it.
 * `aimHeight` is how far above the victim's feet the hit aims (default 1).
 */
async function meleeHits(run, step) {
    const { actor, opponent } = run.ctx
    const weapon = await hold(run, step.weapon)
    if (!step.victim) await face(run)
    for (const text of step.before ?? []) await atActor(run, text)
    await actor.bot.waitForTicks(step.chargeTicks ?? 14)
    const hits = []
    for (let i = 0; i < (step.count ?? 1); i++) {
        const target = step.victim ? victimOf(actor, step.victim) : seen(actor, opponent)
        if (!target) return { error: step.victim ? `no ${step.victim} near the actor` : 'opponent not visible to the actor', weapon, hits }
        if (step.crit) {
            actor.bot.setControlState('jump', true)
            await actor.bot.waitForTicks(2)
            actor.bot.setControlState('jump', false)
            await actor.bot.waitForTicks(step.critTicks ?? 5)
        }
        if (step.targetSprints && !step.victim) {
            // A hit clears the target's sprint server-side; the opponent re-sends it so every hit lands on a fleeing target.
            opponent.bot.setControlState('sprint', false)
            await opponent.bot.waitForTicks(1)
            opponent.bot.setControlState('sprint', true)
            await opponent.bot.waitForTicks(2)
        }
        if (step.sprint) {
            actor.bot.setControlState('sprint', true)
            actor.bot.setControlState('forward', true)
            await actor.bot.waitForTicks(4)
        }
        if (step.sneak) {
            actor.bot.setControlState('sneak', true)
            await actor.bot.waitForTicks(step.sneakTicks ?? 3)
        }
        await actor.bot.lookAt(target.position.offset(0, step.aimHeight ?? 1, 0), true)
        if (step.stab) {
            // A spear's jab: the STAB player action, which hits whatever the spear reaches along the look.
            await actor.bot.waitForTicks(3)
            actor.bot._client.write('block_dig', { status: 7, location: { x: 0, y: 0, z: 0 }, face: 0, sequence: 0 })
        } else {
            actor.bot.attack(target)
        }
        // `step.sneakHoldTicks` keeps sneak held that long after the strike, for effects that read the sneak after the damage event.
        if (step.sneak) await actor.bot.waitForTicks(step.sneakHoldTicks ?? 2)
        actor.bot.clearControlStates()
        hits.push(actor.bot.entity.position.distanceTo(target.position))
        const last = i + 1 >= (step.count ?? 1)
        await actor.bot.waitForTicks(last ? step.settleTicks ?? 3 : step.intervalTicks ?? 14)
        if (!last && !step.victim) await face(run)
    }
    if (step.targetSprints) opponent.bot.clearControlStates()
    return { weapon, hits, victim: step.victim ?? null }
}

/** Durability the held item has lost, as the client last saw it. */
function wear(bot) {
    return Number(bot.heldItem?.durabilityUsed ?? 0)
}

/**
 * Faces the opponent from `distance`, turns away from it, runs `before` at the actor, then swings at the air ahead:
 * a left click that hits no block and no entity.
 */
async function swing(run, step) {
    const bot = run.ctx.actor.bot
    const weapon = await hold(run, step.weapon ?? 'minecraft:iron_sword')
    await run.qa('face', run.player, run.opponent, step.distance ?? 6)
    await bot.waitForTicks(4)
    await bot.look(bot.entity.yaw + Math.PI, step.pitch ?? 0, true)
    for (const text of step.before ?? []) await atActor(run, text)
    await bot.waitForTicks(step.chargeTicks ?? 6)
    const wornBefore = wear(bot)
    bot.swingArm('right')
    await bot.waitForTicks(step.settleTicks ?? 10)
    return { weapon, worn: wear(bot) - wornBefore }
}

async function takeHit(run, step) {
    const { actor, opponent } = run.ctx
    await face(run)
    if (step.sneak) actor.bot.setControlState('sneak', true)
    try {
        await actor.bot.waitForTicks(5)
        const stance = step.traceShove ? (await run.qa('probe', run.player)).reply : null
        const from = actor.bot.entity.position.clone()
        const opponentStart = step.traceShove ? opponent.bot.entity.position.clone() : null
        const velocities = step.traceShove ? velocityLog(opponent.bot) : null
        let observation
        const hits = []
        try {
            for (let i = 0; i < (step.count ?? 1); i++) {
                const target = seen(opponent, actor)
                if (!target) return { error: 'actor not visible to the opponent', hits }
                await opponent.bot.lookAt(target.position.offset(0, 1, 0), true)
                opponent.bot.attack(target)
                hits.push(opponent.bot.entity.position.distanceTo(target.position))
                await actor.bot.waitForTicks(step.intervalTicks ?? 12)
            }
            const to = actor.bot.entity.position
            const shove = opponentStart ? {
                opponentTravel: opponent.bot.entity.position.distanceTo(opponentStart),
                attacker: opponent.bot.entity.id,
                knockbackResistance: stance?.attributes?.['minecraft:knockback_resistance'] ?? null,
                defenderHealthBefore: stance?.health ?? null,
                defenderHealthAfter: (await run.qa('probe', run.player)).reply?.health ?? null
            } : {}
            observation = { sneak: Boolean(step.sneak), hits, knocked: Math.hypot(to.x - from.x, to.z - from.z), ...shove }
        } finally {
            const trace = velocities?.stop()
            if (trace && observation) observation.attackerVelocities = trace.velocities
        }
        return observation
    } finally {
        if (step.sneak) actor.bot.setControlState('sneak', false)
    }
}

/** The actor swings its sword, then the opponent's punch lands {@code delayTicks} later. */
/** Calls `onName` with each sound name `bot` hears, named or by registry id; returns the unsubscribe function. */
function hearSounds(bot, onName) {
    const named = name => onName(String(name ?? ''))
    const byId = id => onName(String(bot.registry?.sounds?.[id]?.name ?? id))
    bot.on('soundEffectHeard', named)
    bot.on('hardcodedSoundEffectHeard', byId)
    return () => {
        bot.removeListener('soundEffectHeard', named)
        bot.removeListener('hardcodedSoundEffectHeard', byId)
    }
}

/**
 * The opponent strikes the actor just after the actor swings. Two bots tick on their own clocks, so with
 * `step.attempts` the exchange repeats until the actor hears the parry's anvil chord, and the riposte is struck only
 * after a heard parry: control and test both riposte exactly once.
 */
async function parry(run, step) {
    const attempts = step.attempts ?? 1
    let result = null
    for (let attempt = 1; attempt <= attempts; attempt++) {
        result = { ...(await parryOnce(run, step, attempts > 1)), attempt }
        if (result.error || attempts === 1 || result.parried) return result
        await run.ctx.actor.bot.waitForTicks(step.retryTicks ?? 45)
    }
    return result
}

async function parryOnce(run, step, gated) {
    const { actor, opponent } = run.ctx
    const sword = await hold(run, step.weapon ?? 'minecraft:iron_sword')
    await face(run)
    const target = seen(opponent, actor)
    if (!target) return { error: 'actor not visible to the opponent', sword }
    await opponent.bot.lookAt(target.position.offset(0, 1, 0), true)
    await opponent.bot.waitForTicks(20)
    let parried = false
    const stop = hearSounds(actor.bot, name => {
        if (name.includes('anvil')) parried = true
    })
    try {
        actor.bot.swingArm('right')
        await opponent.bot.waitForTicks(step.delayTicks ?? 2)
        opponent.bot.attack(target)
        await actor.bot.waitForTicks(2)
    } finally {
        stop()
    }
    if (step.riposte && (parried || !gated)) {
        const victim = seen(actor, opponent)
        if (!victim) return { error: 'opponent not visible to the actor', sword }
        await actor.bot.lookAt(victim.position.offset(0, 1, 0), true)
        actor.bot.attack(victim)
    }
    await actor.bot.waitForTicks(step.riposte ? 3 : 6)
    return { sword, delayTicks: step.delayTicks ?? 2, riposte: !!step.riposte, parried, nearby: nearby(actor.bot, 7) }
}

async function sprintRun(run, step) {
    const bot = run.ctx.actor.bot
    bot.setControlState('sprint', true)
    bot.setControlState('forward', true)
    if (step.jump) bot.setControlState('jump', true)
    await bot.waitForTicks(step.ticks ?? 40)
    if (step.walkTicks) {
        // Drop the sprint but keep walking: the server sees a stopped sprint followed by plain moves.
        bot.setControlState('jump', false)
        bot.setControlState('sprint', false)
        await bot.waitForTicks(step.walkTicks)
    }
    if (step.sneakTicks) {
        // Sneak while still running forward, the Slipstream Slide input, and hold it `step.sneakTicks`.
        bot.setControlState('sneak', true)
        await bot.waitForTicks(step.sneakTicks)
    }
    bot.clearControlStates()
    return { ticks: step.ticks ?? 40, walkTicks: step.walkTicks ?? 0, sneakTicks: step.sneakTicks ?? 0 }
}

/**
 * Listens for the server's velocity packets to the actor. `stop()` returns `{ impulses, velocities }`: how many
 * packets had a speed of at least `min`, and each packet's [x, y, z] as the client read it.
 */
function velocityLog(bot, min = 0.3) {
    const velocities = []
    const listen = packet => {
        if (packet.entityId !== bot.entity?.id) return
        const v = packet.velocity ?? { x: packet.velocityX, y: packet.velocityY, z: packet.velocityZ }
        const scale = packet.velocity ? 1 : 1 / 8000
        velocities.push([v.x * scale, v.y * scale, v.z * scale].map(n => Number(Number(n).toFixed(3))))
    }
    bot._client.on('entity_velocity', listen)
    return {
        stop() {
            bot._client.removeListener('entity_velocity', listen)
            return { impulses: velocities.filter(v => Math.hypot(...v) >= min).length, velocities }
        },
    }
}

/**
 * Sprint, jump, then left-click the air: the Air Dash input. With `step.dashes` above 1 it clicks again every
 * `step.dashGapTicks` while still airborne, and `travel` is the horizontal distance from take-off to landing.
 */
async function airDash(run, step = {}) {
    const bot = run.ctx.actor.bot
    const dashes = step.dashes ?? 1
    bot.setControlState('sprint', true)
    bot.setControlState('forward', true)
    await bot.waitForTicks(10)
    const from = bot.entity.position.clone()
    const trace = []
    const track = () => trace.push(`${Math.hypot(bot.entity.position.x - from.x, bot.entity.position.z - from.z).toFixed(2)}${bot.entity.onGround ? 'g' : ''}`)
    if (step.trace) bot.on('physicsTick', track)
    const velocity = step.impulses ? velocityLog(bot, step.impulseMin) : null
    bot.setControlState('jump', true)
    if (step.airborne) {
        for (let i = 0; i < 20 && bot.entity.onGround; i++) await bot.waitForTicks(1)
        await bot.waitForTicks(step.airborne)
    } else {
        await bot.waitForTicks(3)
    }
    bot.swingArm('right')
    for (const text of step.afterSwing ?? []) trace.push(JSON.stringify(await atActor(run, text)))
    if (dashes > 1) bot.setControlState('jump', false)
    for (let i = 1; i < dashes; i++) {
        await bot.waitForTicks(step.dashGapTicks ?? 6)
        bot.swingArm('right')
    }
    await bot.waitForTicks(2)
    bot.clearControlStates()
    if (dashes === 1 && !step.settleTicks) return { dashed: true }
    for (let i = 0; i < (step.settleTicks ?? 40) && !bot.entity.onGround; i++) await bot.waitForTicks(1)
    bot.removeListener('physicsTick', track)
    const to = bot.entity.position
    const result = { dashed: true, dashes, travel: Math.hypot(to.x - from.x, to.z - from.z), ...velocity?.stop() }
    return step.trace ? { ...result, trace: trace.join(' ') } : result
}

/**
 * Wall Jump climbing: faces the wall `step.wall` blocks ahead, jumps, then latches (sneak) and kicks (release)
 * `step.kicks` times without landing. `peak` is the highest the feet rose above the take-off.
 */
async function wallKicks(run, step) {
    const bot = run.ctx.actor.bot
    const start = bot.entity.position.clone()
    await bot.lookAt(start.offset(0, 1.6, 2), true)
    for (const text of step.before ?? []) await atActor(run, text)
    await bot.waitForTicks(5)
    let peak = 0
    const trace = []
    const track = () => {
        peak = Math.max(peak, bot.entity.position.y - start.y)
        if (step.trace) trace.push(`${(bot.entity.position.y - start.y).toFixed(2)}${bot.getControlState('sneak') ? 's' : ''}`)
    }
    bot.on('move', track)
    const velocity = step.impulses ? velocityLog(bot, step.impulseMin) : null
    try {
        bot.setControlState('jump', true)
        await bot.waitForTicks(4)
        bot.setControlState('jump', false)
        for (let i = 0; i < (step.kicks ?? 3); i++) {
            bot.setControlState('sneak', true)
            await bot.waitForTicks(step.latchTicks ?? 6)
            if (i === 0) for (const text of step.whileLatched ?? []) trace.push(JSON.stringify(await atActor(run, text)))
            bot.setControlState('sneak', false)
            await bot.waitForTicks(step.kickTicks ?? 5)
        }
        for (let i = 0; i < 60 && !bot.entity.onGround; i++) await bot.waitForTicks(1)
    } finally {
        bot.removeListener('move', track)
        bot.clearControlStates()
    }
    const result = { kicks: step.kicks ?? 3, peak, ...velocity?.stop() }
    return step.trace ? { ...result, trace: trace.join(' ') } : result
}

async function useItem(run, step) {
    const bot = run.ctx.actor.bot
    const item = await hold(run, step.item)
    if (step.pitch !== undefined) await bot.look(bot.entity.yaw, step.pitch, true)
    if (step.sneak) bot.setControlState('sneak', true)
    // A right-click into the air needs no block in reach along the look: `step.pitch` (radians, up is positive) aims.
    if (step.pitch != null) await bot.look(bot.entity.yaw, step.pitch, true)
    await bot.waitForTicks(3)
    bot.activateItem(step.offhand === true)
    await bot.waitForTicks(step.holdTicks ?? 5)
    bot.deactivateItem()
    if (step.sneak) bot.setControlState('sneak', false)
    // `step.expectEffect`: the actor's probe must list this effect within `effectTicks` (default 40); else a harness error.
    if (step.expectEffect) {
        const wanted = effectKey(step.expectEffect)
        let applied = false
        for (let waited = 0; waited <= (step.effectTicks ?? 40) && !applied; waited += 2) {
            const effects = (await run.qa('probe', run.player)).reply?.effects ?? []
            applied = effects.some(effect => effectKey(effect.id) === wanted)
            if (!applied) await bot.waitForTicks(2)
        }
        if (!applied) return { error: `${step.expectEffect} never showed in the actor's effects`, item }
    }
    return { item }
}

/** Faces the opponent from `step.distance` blocks, sprints a few ticks, then left-clicks the air. */
async function lunge(run, step) {
    const bot = run.ctx.actor.bot
    const weapon = await hold(run, step.weapon ?? 'minecraft:iron_sword')
    await run.qa('face', run.player, run.opponent, step.distance ?? 5)
    await bot.waitForTicks(14)
    const from = bot.entity.position.clone()
    bot.setControlState('sprint', true)
    bot.setControlState('forward', true)
    await bot.waitForTicks(step.sprintTicks ?? 4)
    bot.swingArm('right')
    await bot.waitForTicks(step.carryTicks ?? 4)
    bot.clearControlStates()
    await bot.waitForTicks(step.settleTicks ?? 8)
    const to = bot.entity.position
    return { weapon, distance: step.distance ?? 5, moved: Math.hypot(to.x - from.x, to.z - from.z) }
}

/** Right-clicks the nearest block of `step.block` (or the one at `step.at`) with `step.item` in hand, sneaking when asked. */
async function useBlock(run, step) {
    const bot = run.ctx.actor.bot
    const item = step.item ? await hold(run, step.item) : null
    const type = bot.registry.blocksByName[String(step.block).replace(/^minecraft:/, '')]
    // `step.at` names the block by its offset from the actor's feet instead of the nearest of its type.
    const block = step.at
        ? bot.blockAt(bot.entity.position.floored().offset(step.at[0], step.at[1], step.at[2]))
        : (type ? bot.findBlock({ matching: type.id, maxDistance: 5 }) : null)
    if (!block || (step.at && type && block.type !== type.id)) return { error: `no ${step.block} within reach`, item }
    // `step.aim: 'top'` looks at the centre of the block's top face first, so the click lands where the crosshair is, and holds still `step.stillTicks` before sneaking.
    if (step.aim === 'top') {
        await bot.lookAt(block.position.offset(0.5, 1, 0.5), true)
        await bot.waitForTicks(step.stillTicks ?? 4)
    }
    if (step.sneak) bot.setControlState('sneak', true)
    await bot.waitForTicks(3)
    const above = block.position.offset(0, 1, 0)
    const aboveBefore = bot.blockAt(above)?.name
    const face = step.face ? { x: step.face[0], y: step.face[1], z: step.face[2] } : null
    await clickBlock(run, block, face)
    await bot.waitForTicks(step.holdTicks ?? 5)
    if (step.sneak) bot.setControlState('sneak', false)
    // `step.expectChange`: the click must place something on the block's top face; a click that changed nothing is a harness error.
    if (step.expectChange && bot.blockAt(above)?.name === aboveBefore) {
        return { error: `the click on ${block.name} at ${block.position.toArray()} changed nothing above it (${aboveBefore})`, item, block: block.position.toArray() }
    }
    return { item, block: block.position.toArray() }
}

/** Breaks the block at `step.at`, an offset from the actor's feet, with `step.item` in hand. */
async function digBlock(run, step) {
    const bot = run.ctx.actor.bot
    const item = step.item ? await hold(run, step.item) : null
    const at = () => bot.blockAt(bot.entity.position.floored().offset(step.at[0], step.at[1], step.at[2]))
    // A block the setup just placed can reach the client a few ticks after the command returns.
    // `step.expect` names that block: wait for the client to show it rather than any non-air block.
    const expected = step.expect ? String(step.expect).replace(/^minecraft:/, '') : null
    const matches = block => block && block.name !== 'air' && (!expected || block.name === expected)
    const wrongBlock = block => ({
        error: block && block.name !== 'air'
            ? `expected ${expected} at ${step.at}, found ${block.name}`
            : `nothing to break at ${step.at}`,
        item,
    })
    let block = at()
    for (let t = 0; t < (step.waitTicks ?? 20) && !matches(block); t++) {
        await bot.waitForTicks(1)
        block = at()
    }
    if (!matches(block)) return wrongBlock(block)
    // `step.sneak` holds sneak through the dig; `step.face` ([dx, dy, dz]) aims at that face's centre instead of the block's.
    if (step.sneak) bot.setControlState('sneak', true)
    let worn
    try {
        await bot.waitForTicks(3)
        if (expected) {
            block = bot.blockAt(block.position)
            if (!matches(block)) return wrongBlock(block)
        }
        worn = wear(bot)
        await bot.dig(block, true, step.face ? new block.position.constructor(...step.face) : 'auto')
    } finally {
        if (step.sneak) bot.setControlState('sneak', false)
    }
    await bot.waitForTicks(step.settleTicks ?? 10)
    // wear: durability the held tool lost over the dig, one point per extra block a sweep breaks with it.
    return { item, block: block.position.toArray(), name: block.name, pitch: bot.entity.pitch, wear: wear(bot) - worn }
}

/**
 * Holds gunpowder, looks `step.pitch` radians below level along +x and sneaks: the Smoke Pellet input. Reports how far
 * from the actor the farthest other player-shaped entity (a decoy) stands, as the opponent sees them.
 */
async function pellet(run, step) {
    const { actor, opponent } = run.ctx
    const item = await hold(run, step.item ?? 'minecraft:gunpowder')
    const spawned = watchDecoys(run)
    try {
        actor.bot.setControlState('sneak', false)
        await actor.bot.look(-Math.PI / 2, -(step.pitch ?? 0.26), true)
        await actor.bot.waitForTicks(3)
        actor.bot.setControlState('sneak', true)
        await actor.bot.waitForTicks(step.holdTicks ?? 6)
        actor.bot.setControlState('sneak', false)
        await actor.bot.waitForTicks(step.settleTicks ?? 10)
    } finally {
        spawned.stop()
    }
    const self = opponent.bot.entities[actor.bot.entity.id]?.position ?? actor.bot.entity.position
    const decoys = spawned.standing().map(entity => entity.position.distanceTo(self))
    return { item, decoys: decoys.length, decoyFar: decoys.length ? Math.max(...decoys) : 0 }
}

/**
 * Records the player-shaped entities (Shadow Decoys) the opponent sees spawn from now on; `standing()` gives those still
 * present, so decoys left by earlier samples or other players never count.
 */
function watchDecoys(run) {
    const { actor, opponent } = run.ctx
    const ids = new Set()
    const observe = entity => { if (entity.type === 'player' && entity.id !== actor.bot.entity.id && entity.id !== opponent.bot.entity.id) ids.add(entity.id) }
    opponent.bot.on('entitySpawn', observe)
    return {
        stop: () => opponent.bot.off('entitySpawn', observe),
        size: () => ids.size,
        standing: () => [...ids].map(id => opponent.bot.entities[id]).filter(entity => entity && entity.isValid !== false),
    }
}

/** Taps sneak `step.count` times, `step.gapTicks` apart (the Shadow Decoy input), then counts the decoys standing. */
async function decoyTaps(run, step) {
    const bot = run.ctx.actor.bot
    const tap = async () => {
        bot.setControlState('sneak', true)
        await bot.waitForTicks(3)
        bot.setControlState('sneak', false)
    }
    const spawned = watchDecoys(run)
    let standing = 0
    let doubleSpawned = null
    try {
        for (let i = 0; i < (step.count ?? 2); i++) {
            if (i > 0) {
                await bot.look(bot.entity.yaw, 0, true)
                bot.setControlState('forward', true)
                await bot.waitForTicks(step.walkTicks ?? 8)
                bot.setControlState('forward', false)
                await bot.waitForTicks(Math.max(0, (step.gapTicks ?? 20) - (step.walkTicks ?? 8)))
            }
            await tap()
            await bot.waitForTicks(8)
        }
        await bot.waitForTicks(step.settleTicks ?? 4)
        standing = spawned.standing().length
        // `step.double` then taps twice within Decoy Swap's window: that swaps and must cast no new decoy.
        if (step.double) {
            const before = spawned.size()
            await tap()
            await bot.waitForTicks(2)
            await tap()
            await bot.waitForTicks(step.settleTicks ?? 4)
            doubleSpawned = spawned.size() - before
        }
    } finally {
        spawned.stop()
    }
    return { decoys: standing, spawned: spawned.size(), doubleSpawned }
}

/** Whether the actor carries `effect` right now, read from a fixture probe: 1 or 0. */
async function hasEffect(run, effect) {
    const reply = (await run.qa('probe', run.player)).reply ?? {}
    return (reply.effects ?? []).some(entry => entry.id === effect) ? 1 : 0
}

/**
 * Holds sneak for `step.meldTicks`, strikes the nearest `step.victim` still sneaking, holds `step.afterTicks` more and
 * reads `step.effect` (invisibility) before the strike and at the end, both while sneak is still held.
 */
async function meld(run, step) {
    const bot = run.ctx.actor.bot
    const effect = step.effect ?? 'minecraft:invisibility'
    bot.setControlState('sneak', true)
    try {
        // Waits up to `step.meldTicks` for the effect to form before striking.
        let before = 0
        for (let t = 0; t < (step.meldTicks ?? 70) && !before; t += 5) {
            await bot.waitForTicks(5)
            if (t >= 40) before = await hasEffect(run, effect)
        }
        const target = victimOf(run.ctx.actor, step.victim ?? 'zombie')
        if (!target) return { error: `no ${step.victim ?? 'zombie'} near the actor`, before }
        await bot.lookAt(target.position.offset(0, 1, 0), true)
        bot.attack(target)
        // `step.reform` times, in wall-clock ms from the strike, how long the effect takes to come back once the strike
        // has removed it (up to afterTicks). A strike that never removes it reports `gone: 0` and an hour.
        if (step.reform) {
            const struck = Date.now()
            let gone = 0
            for (let t = 0; t < (step.afterTicks ?? 40); t += 2) {
                const on = await hasEffect(run, effect)
                if (!on) gone = 1
                else if (gone) return { before, after: 1, gone, reformMs: Date.now() - struck }
                await bot.waitForTicks(2)
            }
            return { before, after: 0, gone, reformMs: 3600000 }
        }
        await bot.waitForTicks(step.afterTicks ?? 40)
        return { before, after: await hasEffect(run, effect) }
    } finally {
        bot.setControlState('sneak', false)
    }
}

/** Jumps, sneaks in mid-air and lands still sneaking, with `step.item` in hand: the Ground Smash input. */
async function sneakJump(run, step) {
    const bot = run.ctx.actor.bot
    const item = step.item ? await hold(run, step.item) : null
    bot.setControlState('sneak', false)
    try {
        await bot.waitForTicks(3)
        bot.setControlState('jump', true)
        await bot.waitForTicks(2)
        bot.setControlState('jump', false)
        for (let t = 0; t < 10 && bot.entity.onGround; t++) await bot.waitForTicks(1)
        // Ground Smash arms on a sneak press made in mid-air and fires on landing while still sneaking.
        await bot.waitForTicks(1)
        bot.setControlState('sneak', true)
        for (let t = 0; t < 30 && !bot.entity.onGround; t++) await bot.waitForTicks(1)
        await bot.waitForTicks(step.settleTicks ?? 6)
    } finally {
        bot.setControlState('sneak', false)
    }
    return { item }
}

/**
 * Faces the opponent from `step.distance` blocks; the opponent turns its back and raises the shield in its off hand
 * (`step.shield`), then the actor swings at it from beyond reach: the Throwing Axe input.
 */
async function throwAt(run, step) {
    const { actor, opponent } = run.ctx
    const weapon = await hold(run, step.weapon ?? 'minecraft:iron_axe')
    await run.qa('face', run.player, run.opponent, step.distance ?? 6)
    await actor.bot.waitForTicks(6)
    let raised = false
    if (step.shield) {
        const yaw = opponent.bot.entity.yaw
        const facing = opponent.bot.entities[actor.bot.entity.id]
        if (facing) await opponent.bot.lookAt(facing.position.offset(0, 1, 0), true)
        opponent.bot.activateItem(true)
        // The server's living-entity flags (metadata 8, bit 1) tell the actor's client when the shield is really in use.
        for (let i = 0; i < 40 && !raised; i++) {
            await actor.bot.waitForTicks(1)
            raised = ((seen(actor, opponent)?.metadata?.[8] ?? 0) & 1) === 1
        }
        await opponent.bot.waitForTicks(6)
        await opponent.bot.look((facing ? opponent.bot.entity.yaw : yaw) + Math.PI, 0, true)
        await opponent.bot.waitForTicks(4)
    }
    // `step.attempts` throws again (axe back in hand) while the opponent has taken no damage, as a missed throw shows.
    // disabled is the longest item cooldown the server sent the opponent from the throws on: a split shield shows its lock.
    const health = opponent.bot.health
    let throws = 0
    let disabled = 0
    const onCooldown = packet => { disabled = Math.max(disabled, Number(packet?.cooldownTicks ?? 0)) }
    opponent.bot._client.on('set_cooldown', onCooldown)
    try {
        for (let i = 0; i < (step.attempts ?? 1) && opponent.bot.health >= health; i++) {
            if (i > 0) await hold(run, step.weapon ?? 'minecraft:iron_axe')
            const target = seen(actor, opponent)
            if (!target) return { error: 'opponent not visible to the actor', weapon }
            await actor.bot.lookAt(target.position.offset(0, 1.2, 0), true)
            actor.bot.swingArm('right')
            throws++
            await actor.bot.waitForTicks(step.flightTicks ?? 20)
        }
    } finally {
        opponent.bot._client.removeListener('set_cooldown', onCooldown)
        if (step.shield) opponent.bot.deactivateItem()
    }
    return { weapon, shield: !!step.shield, raised, throws, disabled }
}

/**
 * Rift Blink by double jump, `step.count` times, aiming along +x then alternating; counts the jumps that teleported
 * the actor more than `step.minDistance` blocks.
 */
async function blinks(run, step) {
    const bot = run.ctx.actor.bot
    const moved = []
    let blinked = 0
    // The server reads the double jump from player_input packets, which plain mineflayer does not send.
    const stopInput = synchronizePlayerInput(bot)
    try {
    for (let i = 0; i < (step.count ?? 1); i++) {
        const dir = (step.alternate ?? true) && i % 2 === 1 ? -1 : 1
        for (let t = 0; t < 20 && !bot.entity.onGround; t++) await bot.waitForTicks(1)
        await bot.lookAt(bot.entity.position.offset(dir * 15, 1.62, 0), true)
        const from = bot.entity.position.clone()
        await doubleJump(bot)
        await bot.waitForTicks(step.landTicks ?? 15)
        const to = bot.entity.position
        const distance = Math.hypot(to.x - from.x, to.z - from.z)
        moved.push(distance)
        if (distance > (step.minDistance ?? 4)) blinked++
        await bot.waitForTicks(step.gapTicks ?? 6)
    }
    } finally {
        stopInput()
    }
    return { blinks: blinked, moved }
}

/** The speed of the arrow nearest the actor, from its Motion, or null when no arrow answered. bowShot cleared every other arrow. */
async function arrowSpeed(run) {
    const text = String(await atActor(run, 'data get entity @e[type=minecraft:arrow,limit=1,sort=nearest,distance=..48] Motion') ?? '')
    const values = (/data: \[([^\]]*)\]/.exec(text)?.[1] ?? '').split(',').map(part => parseFloat(part)).filter(Number.isFinite)
    return values.length === 3 ? Math.hypot(...values) : null
}

/**
 * Draws a bow for `holdTicks` and looses: at the nearest `victim` creature, else straight ahead after turning away from
 * the opponent. `before` runs at the actor once it faces its line, so creatures can be summoned with ^ coordinates.
 * `jump` looses mid-air, `sneak` looses sneaking; `speed` reads the fresh arrow's speed one tick after release.
 * `turn` swings the aim that many degrees of yaw off the victim `turnTicks` before the release, so only a lock taken
 * while drawn can still bring the arrow onto it. `hear` counts the sounds whose name holds it from the draw to the
 * end of the settle, as `heard`.
 */
async function bowShot(run, step) {
    const bot = run.ctx.actor.bot
    await run.qa('give', run.player, 'minecraft:arrow', 16)
    const bow = await hold(run, 'minecraft:bow')
    await run.qa('face', run.player, run.opponent, step.distance ?? 6)
    await bot.waitForTicks(4)
    // The line runs from the opponent through the actor and on: `{ahead:N}` in `before` is the spot N blocks along it,
    // worked out here because the server may not have the actor's new rotation yet when ^ coordinates resolve.
    const other = seen(run.ctx.actor, run.ctx.opponent)
    const away = other ? bot.entity.position.minus(other.position) : null
    const length = away ? Math.hypot(away.x, away.z) : 0
    const dx = length > 0.01 ? away.x / length : 0
    const dz = length > 0.01 ? away.z / length : 1
    await bot.look(Math.atan2(-dx, -dz), step.pitch ?? 0, true)
    const ahead = text => text.replace(/\{ahead:(\d+(?:\.\d+)?)\}/g, (match, n) => `~${(dx * Number(n)).toFixed(2)} ~ ~${(dz * Number(n)).toFixed(2)}`)
    for (const text of ['kill @e[type=minecraft:arrow,distance=..64]', ...(step.before ?? [])]) await atActor(run, ahead(text))
    await bot.waitForTicks(step.settleBefore ?? 6)
    const victim = step.victim ? victimOf(run.ctx.actor, step.victim) : null
    if (step.victim && !victim) return { error: `no ${step.victim} near the actor`, bow }
    if (victim) await bot.lookAt(victim.position.offset(0, (victim.height || 1.6) * (step.aimHeight ?? 0.6), 0), true)
    const beforeStats = step.stats ? await snapshotStats(run, step.stats) : null
    if (step.sneak) bot.setControlState('sneak', true)
    let speed = null
    let arrows = 0
    let airborne = null
    let heard = 0
    const onSpawn = entity => { if (entity.name === 'arrow') arrows++ }
    bot.on('entitySpawn', onSpawn)
    const stopHearing = step.hear ? hearSounds(bot, name => { if (name.includes(step.hear)) heard++ }) : () => {}
    try {
        bot.activateItem()
        const drawTicks = step.holdTicks ?? 25
        await bot.waitForTicks(step.jump ? Math.max(1, drawTicks - 4) : drawTicks)
        if (step.lift) {
            // Lifted into open air while still drawn: the shot looses mid-air and the actor falls `lift` blocks after.
            await atActor(run, `tp {player} ~ ~${step.lift} ~`)
            await bot.waitForTicks(step.liftTicks ?? 3)
            airborne = !bot.entity.onGround
            if (victim) await bot.lookAt(victim.position.offset(0, (victim.height || 1.6) * (step.aimHeight ?? 0.6), 0), true)
        }
        if (step.jump) {
            bot.setControlState('jump', true)
            await bot.waitForTicks(4)
            // Re-aim from the top of the jump, or the shot sails over the creature's head.
            if (victim && step.reaim !== false) await bot.lookAt(victim.position.offset(0, (victim.height || 1.6) * (step.aimHeight ?? 0.6), 0), true)
            airborne = !bot.entity.onGround
        }
        if (step.turn) {
            await bot.look(bot.entity.yaw + (step.turn * Math.PI) / 180, bot.entity.pitch, true)
            await bot.waitForTicks(step.turnTicks ?? 3)
        }
        bot.deactivateItem()
        if (step.speed) {
            await bot.waitForTicks(1)
            speed = await arrowSpeed(run)
        }
    } finally {
        bot.deactivateItem()
        bot.clearControlStates()
    }
    await bot.waitForTicks(step.settleTicks ?? 20)
    bot.off('entitySpawn', onSpawn)
    stopHearing()
    // `step.requireArrow` makes a shot that spawned no arrow a harness error instead of a quiet no-effect sample.
    if (step.requireArrow && arrows === 0) return { error: 'no arrow was fired', bow, victim: step.victim ?? null, arrows }
    const stats = step.stats ? statDelta(beforeStats, await snapshotStats(run, step.stats)) : null
    return { bow, victim: step.victim ?? null, speed, arrows, airborne, ...(step.hear ? { heard } : {}),
        ...(stats ? { stats } : {}) }
}

/** Waits `step.ticks`, then counts the entities named `step.name` the actor's client sees within `step.radius`. */
async function countEntities(run, step) {
    const bot = run.ctx.actor.bot
    await bot.waitForTicks(step.ticks ?? 1)
    const names = [].concat(step.name)
    const count = Object.values(bot.entities).filter(entity => entity !== bot.entity && names.includes(entity.name)
        && entity.position.distanceTo(bot.entity.position) <= (step.radius ?? 32)).length
    return { count, names }
}

/** Waits `step.ticks`, then counts the blocks named `step.name` in the actor's client world within `step.radius`. */
async function countBlocks(run, step) {
    const bot = run.ctx.actor.bot
    await bot.waitForTicks(step.ticks ?? 1)
    const ids = [].concat(step.name).map(name => bot.registry.blocksByName[String(name).replace(/^minecraft:/, '')]?.id)
        .filter(id => id != null)
    const count = ids.length ? bot.findBlocks({ matching: ids, maxDistance: step.radius ?? 16, count: 4096 }).length : 0
    return { count, names: [].concat(step.name) }
}

/**
 * Rewind then press once more: sneak and swap hands until the rewind mark sounds (its cooldown outlives a reset), walk
 * `walkTicks` forward, swap to rewind back to the mark, then swap again inside `windowTicks`. `fromMark` is where the
 * actor ends, measured from the mark: back at the walked-to spot when Backstep took the last press.
 */
async function rewindBack(run, step) {
    const bot = run.ctx.actor.bot
    const swap = () => bot._client.write('block_dig', { status: 6, location: { x: 0, y: 0, z: 0 }, face: 0, sequence: 0 })
    let marked = false
    const stop = hearSounds(bot, name => {
        if (name.includes('amethyst_cluster.place')) marked = true
    })
    bot.setControlState('sneak', true)
    try {
        await bot.waitForTicks(3)
        swap()
        await bot.waitForTicks(4)
        for (let waited = 0; !marked && waited < (step.markTicks ?? 1000); waited += 20) {
            await bot.waitForTicks(20)
            swap()
            await bot.waitForTicks(4)
        }
    } finally {
        stop()
    }
    if (!marked) {
        bot.clearControlStates()
        return { error: 'rewind mark never set' }
    }
    const mark = bot.entity.position.clone()
    bot.setControlState('sneak', false)
    await bot.look(bot.entity.yaw, 0, true)
    bot.setControlState('forward', true)
    await bot.waitForTicks(step.walkTicks ?? 30)
    bot.setControlState('forward', false)
    await bot.waitForTicks(4)
    const walked = bot.entity.position.distanceTo(mark)
    bot.setControlState('sneak', true)
    await bot.waitForTicks(2)
    swap()
    await bot.waitForTicks(step.windowTicks ?? 10)
    const rewound = bot.entity.position.distanceTo(mark)
    swap()
    await bot.waitForTicks(10)
    bot.clearControlStates()
    return { walked, rewound, fromMark: bot.entity.position.distanceTo(mark) }
}

/** Starts a fresh sneak, runs `step.commands` at the actor the same tick, holds the sneak `holdTicks`, then stands. */
async function sneakCommand(run, step) {
    const bot = run.ctx.actor.bot
    bot.setControlState('sneak', false)
    await bot.waitForTicks(3)
    bot.setControlState('sneak', true)
    const lines = []
    try {
        for (const text of [].concat(step.commands ?? [])) lines.push(await atActor(run, text))
        await bot.waitForTicks(step.holdTicks ?? 10)
    } finally {
        bot.setControlState('sneak', false)
    }
    return { lines }
}

/**
 * Runs `step.commands` at the actor, waits `delayTicks`, then raises the item in the off hand (`offhand: false` for the
 * main hand) for `holdTicks`: a parry timed against something the commands set in motion. `sneak` holds sneak from
 * before the raise until it is lowered. `facing` is an [x, y, z] offset from the actor to look at once the item is up.
 */
async function raiseAfter(run, step) {
    const bot = run.ctx.actor.bot
    // A mounted client runs no physics ticks, so `realTime` counts 50 ms per tick instead.
    const wait = ticks => step.realTime ? new Promise(done => setTimeout(done, ticks * 50)) : bot.waitForTicks(ticks)
    const lines = []
    if (step.punch) await face(run)
    for (const text of [].concat(step.commands ?? [])) lines.push(await atActor(run, text))
    if (step.delayTicks) await wait(step.delayTicks)
    if (step.sneak) {
        bot.setControlState('sneak', true)
        await wait(2)
    }
    bot.activateItem(step.offhand ?? true)
    // The client keeps the yaw it had before a `tp ... facing`, and raising the item sends that one: look again at `facing`.
    if (step.facing) await bot.lookAt(bot.entity.position.offset(...step.facing), true)
    try {
        // `then` runs once the item has been up `thenTicks` (a shield blocks only after its raise delay).
        if (step.then) {
            await wait(step.thenTicks ?? 8)
            for (const text of [].concat(step.then)) lines.push(await atActor(run, text))
        }
        // `punch`: the opponent hits the actor once the item has been up `thenTicks`.
        if (step.punch) {
            const { actor, opponent } = run.ctx
            if (!step.then) await wait(step.thenTicks ?? 8)
            const target = seen(opponent, actor)
            if (target) {
                await opponent.bot.lookAt(target.position.offset(0, 1, 0), true)
                opponent.bot.attack(target)
            } else lines.push('actor not visible to the opponent')
        }
        await wait(step.holdTicks ?? 10)
    } finally {
        bot.deactivateItem()
        if (step.sneak) bot.setControlState('sneak', false)
    }
    return { lines }
}

/** Waits `ticks`; `moved` is how far the actor's client drifted horizontally meanwhile (knockback, pushes). */
async function idle(run, step) {
    const bot = run.ctx.actor.bot
    const from = bot.entity.position.clone()
    let moved = 0
    // `jump` holds the jump key throughout: in water that swims, so the server sees the actor move.
    if (step.jump) bot.setControlState('jump', true)
    try {
        for (let tick = 0; tick < (step.ticks ?? 20); tick++) {
            await bot.waitForTicks(1)
            const at = bot.entity.position
            moved = Math.max(moved, Math.hypot(at.x - from.x, at.z - from.z))
        }
    } finally {
        if (step.jump) bot.setControlState('jump', false)
    }
    return { ticks: step.ticks ?? 20, moved }
}

let durabilitySequence = 0

/** `/adaptqa proof durability <player> <action> ...args`: the fixture's item, death-save and entity helpers. */
export async function durability(run, action, ...args) {
    const token = `md${process.pid.toString(36)}${(++durabilitySequence).toString(36)}`
    const command = ['/adaptqa proof durability', run.player, action, ...args.map(String), token].join(' ')
    const record = { verb: 'durability', args: [action, ...args] }
    try {
        record.reply = await fixtureJson(run.ctx.context, command, `PROOF ${token}`, 20000)
    } catch (error) {
        record.error = String(error?.message ?? error)
    }
    run.commands?.push(record)
    return record
}

// Death-save deadlines are persisted player data that neither qa reset nor proof cooldowns clears.
export const DEATH_SAVE_SLOTS = ['chronos_hourglass_guard', 'tragoul_last_rites', 'rift_void_skin']

/** Fills the held Time in a Bottle to `seconds`, or reads it when `seconds` is null; null on no reply. */
async function bottleSeconds(run, seconds) {
    const record = await durability(run, 'bottle', ...(seconds == null ? [] : [seconds]))
    const value = record.reply?.seconds
    return typeof value === 'number' ? value : null
}

/**
 * Holds a Time in a Bottle storing `step.seconds`, right-clicks the air at `step.pitch` (radians, up by default, so no
 * block is in reach), waits `step.settleTicks`, then reads the bottle. spent: stored seconds the click took.
 */
async function timeBottle(run, step) {
    const bot = run.ctx.actor.bot
    const before = await bottleSeconds(run, step.seconds ?? 60)
    await bot.waitForTicks(4)
    await bot.look(bot.entity.yaw, step.pitch ?? 1.3, true)
    await bot.waitForTicks(3)
    bot.activateItem(false)
    await bot.waitForTicks(step.holdTicks ?? 3)
    bot.deactivateItem()
    await bot.waitForTicks(step.settleTicks ?? 20)
    const after = await bottleSeconds(run)
    return { seconds: after, spent: before != null && after != null ? before - after : null }
}

async function command(run, step) {
    const lines = []
    for (const text of [].concat(step.commands ?? step.command ?? [])) lines.push(await atActor(run, text))
    return { lines }
}

export const ACTIONS = { timeBottle, raiseAfter, sneakCommand, rewindBack, meleeHits, takeHit, parry, sprintRun, airDash, wallKicks, useItem, useBlock, digBlock, lunge, swing, blinks, pellet, meld, decoyTaps, sneakJump, throwAt, bowShot, countEntities, countBlocks, idle, command }

// ---- Additive actions: each is new and leaves every action above unchanged. ----

const SNAPSHOT_REPLY = 'ADAPT_QA DEMO SNAPSHOT '
let snapshotSequence = 0

/**
 * The actor's Adapt stats named in `keys` ({ alias: 'skill.stat-name' }) from the demo gameplay snapshot, which the
 * fixture writes to a file and names in its reply; a stat never recorded reads 0, an unreadable snapshot null.
 */
export async function snapshotStats(run, keys) {
    const reply = await op(run.ctx.context, `/adaptqa demo snapshot ${run.player} mw-stats-${++snapshotSequence}`, /ADAPT_QA DEMO SNAPSHOT/)
    const at = reply.indexOf(SNAPSHOT_REPLY)
    let stats = null
    if (at >= 0) {
        try {
            stats = JSON.parse(readFileSync(reply.slice(at + SNAPSHOT_REPLY.length).trim().split('\n')[0], 'utf8')).stats ?? {}
        } catch {
            stats = null
        }
    }
    return Object.fromEntries(Object.entries(keys).map(([alias, key]) => [alias, stats ? Number(stats[key] ?? 0) : null]))
}

/** `after` minus `before` per alias; null where either side was unreadable. */
export function statDelta(before, after) {
    return Object.fromEntries(Object.keys(after).map(alias => [alias,
        before[alias] == null || after[alias] == null ? null : after[alias] - before[alias]]))
}

/**
 * Air Dash, wall kick, Air Dash in one airtime: sprints `runTicks` at the wall `step.wall` blocks ahead, jumps, dashes,
 * latches (sneak) for `latchTicks` and kicks (release), waits `kickTicks`, then dashes again. dashes and kicks are the
 * server's agility.air-dash.dashes and agility.wall-jump.air-jumps counts over the chain.
 */
async function dashKickDash(run, step = {}) {
    const bot = run.ctx.actor.bot
    const keys = { dashes: 'agility.air-dash.dashes', kicks: 'agility.wall-jump.air-jumps' }
    await bot.lookAt(bot.entity.position.offset(0, 1.6, step.wall ?? 3), true)
    await bot.waitForTicks(5)
    const before = await snapshotStats(run, keys)
    try {
        bot.setControlState('sprint', true)
        bot.setControlState('forward', true)
        await bot.waitForTicks(step.runTicks ?? 4)
        bot.setControlState('jump', true)
        await bot.waitForTicks(3)
        bot.setControlState('jump', false)
        bot.swingArm('right')
        await bot.waitForTicks(step.dashTicks ?? 4)
        bot.setControlState('forward', false)
        bot.setControlState('sneak', true)
        await bot.waitForTicks(step.latchTicks ?? 6)
        bot.setControlState('sneak', false)
        await bot.waitForTicks(step.kickTicks ?? 6)
        bot.swingArm('right')
        for (let i = 0; i < 60 && !bot.entity.onGround; i++) await bot.waitForTicks(1)
    } finally {
        bot.clearControlStates()
    }
    await bot.waitForTicks(step.settleTicks ?? 4)
    return statDelta(before, await snapshotStats(run, keys))
}

ACTIONS.dashKickDash = dashKickDash

/**
 * Two bare-hand hits on the opponent farther apart than a short combo window, with the opponent's punch on the actor
 * between them (unless `refresh` is false): the opening hit, `gapTicks`, the punch, `restTicks`, the closing hit.
 * opening and closing are the opponent's health lost to each hit, so a combo the punch kept alive shows as a heavier
 * closing hit.
 */
async function comboGap(run, step = {}) {
    const { actor, opponent } = run.ctx
    await face(run)
    await actor.bot.waitForTicks(step.chargeTicks ?? 14)
    // A swing that dealt nothing (out of reach, or the cooldown not charged) is swung again after a short pause, so the gaps still decide the combo.
    const strike = async () => {
        let damage = 0
        for (let attempt = 0; attempt < 3 && damage <= 0; attempt++) {
            const target = seen(actor, opponent)
            if (!target) return null
            await actor.bot.lookAt(target.position.offset(0, 1, 0), true)
            const before = opponent.bot.health
            actor.bot.attack(target)
            await actor.bot.waitForTicks(step.settleTicks ?? 3)
            damage = before - opponent.bot.health
            if (damage <= 0) await actor.bot.waitForTicks(2)
        }
        return damage
    }
    const opening = await strike()
    if (opening == null) return { error: 'opponent not visible to the actor' }
    await actor.bot.waitForTicks(step.gapTicks ?? 14)
    let refreshed = false
    if (step.refresh !== false) {
        const target = seen(opponent, actor)
        if (!target) return { error: 'actor not visible to the opponent', opening }
        const health = actor.bot.health
        for (let attempt = 0; attempt < 2 && (attempt === 0 || actor.bot.health >= health); attempt++) {
            await opponent.bot.lookAt(target.position.offset(0, 1, 0), true)
            opponent.bot.attack(target)
            await actor.bot.waitForTicks(3)
        }
        refreshed = true
    }
    await actor.bot.waitForTicks(step.restTicks ?? 12)
    const closing = await strike()
    if (closing == null) return { error: 'opponent not visible to the actor', opening, refreshed }
    return { opening, closing, refreshed }
}

ACTIONS.comboGap = comboGap

/**
 * Starts breaking the block at `step.at` (an offset from the actor's feet) and gives up `tapTicks` later: one start-dig
 * and one abort packet, never the finish a full dig sends. broken is 1 when the block is gone `settleTicks` after, which
 * only an instant break does.
 */
async function tapBlock(run, step) {
    const bot = run.ctx.actor.bot
    const item = step.item ? await hold(run, step.item) : null
    const at = () => bot.blockAt(bot.entity.position.floored().offset(step.at[0], step.at[1], step.at[2]))
    const expected = step.expect ? String(step.expect).replace(/^minecraft:/, '') : null
    const placed = () => at() && (expected ? at().name === expected : at().name !== 'air')
    for (let t = 0; t < (step.waitTicks ?? 20) && !placed(); t++) await bot.waitForTicks(1)
    const block = at()
    if (!block || block.name === 'air') return { error: `nothing to break at ${step.at}`, item }
    const location = { x: block.position.x, y: block.position.y, z: block.position.z }
    await bot.lookAt(block.position.offset(0.5, 0.5, 0.5), true)
    // `step.sneak` holds sneak from before the start-dig until after the abort.
    if (step.sneak) bot.setControlState('sneak', true)
    try {
        await bot.waitForTicks(3)
        bot._client.write('block_dig', { status: 0, location, face: step.face ?? 1, sequence: 0 })
        await bot.waitForTicks(step.tapTicks ?? 2)
        bot._client.write('block_dig', { status: 1, location, face: step.face ?? 1, sequence: 0 })
    } finally {
        if (step.sneak) bot.setControlState('sneak', false)
    }
    await bot.waitForTicks(step.settleTicks ?? 6)
    const now = bot.blockAt(block.position)
    return { item, name: block.name, broken: now && now.name !== block.name ? 1 : 0 }
}

ACTIONS.tapBlock = tapBlock

/**
 * The opponent punches the actor once (unless `hit` is false), then the actor sneaks without moving for `holdTicks`.
 * Returns the change in the Adapt stats named in `step.stats` ({ alias: 'skill.stat' }) over the sneak; by default
 * gained, the absorption Meditation granted.
 */
async function stillAfterHit(run, step = {}) {
    const { actor, opponent } = run.ctx
    const keys = step.stats ?? { gained: 'unarmed.meditation.absorption-gained' }
    await face(run)
    let hit = false
    if (step.hit !== false) {
        const target = seen(opponent, actor)
        if (!target) return { error: 'actor not visible to the opponent' }
        await opponent.bot.lookAt(target.position.offset(0, 1, 0), true)
        opponent.bot.attack(target)
        hit = true
        await actor.bot.waitForTicks(step.landTicks ?? 10)
    }
    const before = await snapshotStats(run, keys)
    actor.bot.setControlState('sneak', true)
    try {
        await actor.bot.waitForTicks(step.holdTicks ?? 100)
    } finally {
        actor.bot.setControlState('sneak', false)
    }
    return { hit, ...statDelta(before, await snapshotStats(run, keys)) }
}

ACTIONS.stillAfterHit = stillAfterHit

/**
 * The opponent raises a shield (put in its off hand) facing the actor, and the actor lands a sprinting bare-hand punch.
 * shieldLock is the longest item cooldown, in ticks, the server sent the opponent over the punch and `settleTicks`
 * after: a shield knocked down shows its lock there; 0 when none came.
 */
async function punchShield(run, step = {}) {
    const { actor, opponent } = run.ctx
    await op(run.ctx.context, `/item replace entity ${run.opponent} weapon.offhand with minecraft:shield`)
    await face(run)
    let shieldLock = 0
    const onCooldown = packet => { shieldLock = Math.max(shieldLock, Number(packet?.cooldownTicks ?? 0)) }
    opponent.bot._client.on('set_cooldown', onCooldown)
    try {
        const seenActor = seen(opponent, actor)
        if (!seenActor) return { error: 'actor not visible to the opponent' }
        await opponent.bot.lookAt(seenActor.position.offset(0, 1.6, 0), true)
        opponent.bot.activateItem(true)
        await opponent.bot.waitForTicks(step.raiseTicks ?? 8)
        const target = seen(actor, opponent)
        if (!target) return { error: 'opponent not visible to the actor' }
        actor.bot.setControlState('sprint', true)
        actor.bot.setControlState('forward', true)
        await actor.bot.waitForTicks(step.sprintTicks ?? 3)
        await actor.bot.lookAt(target.position.offset(0, 1, 0), true)
        actor.bot.attack(target)
        actor.bot.clearControlStates()
        await actor.bot.waitForTicks(step.settleTicks ?? 6)
        return { shieldLock }
    } finally {
        opponent.bot._client.removeListener('set_cooldown', onCooldown)
        opponent.bot.deactivateItem()
        actor.bot.clearControlStates()
        await op(run.ctx.context, `/item replace entity ${run.opponent} weapon.offhand with minecraft:air`)
    }
}

ACTIONS.punchShield = punchShield

/**
 * After `waitTicks`, the fixture's view of the mobs tagged `step.tag` (default the target tag) within `radius` of the
 * actor: how many there are, have an attack target, target the actor, target any player, and hold a grudge.
 */
async function mobAggro(run, step = {}) {
    await run.ctx.actor.bot.waitForTicks(step.waitTicks ?? 1)
    const record = await skillx(run, 'aggro', step.tag ?? TARGET_TAG, step.radius ?? 16)
    const reply = record.reply
    if (!reply?.ok) return { error: record.error ?? `aggro refused: ${JSON.stringify(reply)}` }
    return { mobs: reply.mobs, targeting: reply.targeting, onActor: reply.onActor, onPlayer: reply.onPlayer, angry: reply.angry }
}

/** The actor's exhaustion, saturation and food as the server holds them, after `waitTicks`. */
async function exhaustion(run, step = {}) {
    await run.ctx.actor.bot.waitForTicks(step.waitTicks ?? 1)
    const record = await skillx(run, 'exhaustion')
    const reply = record.reply
    if (!reply?.ok) return { error: record.error ?? `exhaustion refused: ${JSON.stringify(reply)}` }
    return { exhaustion: reply.exhaustion, saturation: reply.saturation, food: reply.food }
}

ACTIONS.mobAggro = mobAggro
ACTIONS.exhaustion = exhaustion

// ---- Per-viewer client probes: what the actor's client is sent that the opponent's is not. ----

const DISPLAY_TYPES = new Set(['block_display', 'item_display', 'text_display'])
const NOT_A_MOB = /^(item|experience_orb|arrow|spectral_arrow|trident|area_effect_cloud|marker|block_display|item_display|text_display|interaction|lightning_bolt|falling_block|fishing_bobber|snowball|egg|ender_pearl|potion|splash_potion|lingering_potion|experience_bottle|wind_charge|firework_rocket|eye_of_ender)$/
const SHARED_FLAGS = 0
const FLAG_INVISIBLE = 0x20
const FLAG_GLOWING = 0x40

function inRange(bot, entity, radius) {
    return entity !== bot.entity && entity?.position && entity.position.distanceTo(bot.entity.position) <= radius
}

function flagsOf(entity) {
    const flags = entity?.metadata?.[SHARED_FLAGS]
    return typeof flags === 'number' ? flags : 0
}

/** A block display's block name: its last metadata value that is a block state id, or null when none resolves. */
function displayBlock(bot, entity) {
    if (entity.name !== 'block_display') return null
    const values = Object.entries(entity.metadata ?? {}).filter(([, value]) => Number.isInteger(value))
        .sort((a, b) => Number(a[0]) - Number(b[0]))
    for (let i = values.length - 1; i >= 0; i--) {
        const name = bot.registry?.blocksByStateId?.[values[i][1]]?.name
        if (name) return name
    }
    return null
}

/**
 * The display entities (the private block, line and box marks Adapt sends one viewer) the actor's client holds within
 * `radius`: marks are those the opponent's client was not also sent, shared those it was. glowing counts the marks with
 * the glow flag, cells their distinct block positions, matching the marks whose block matches `step.block` (a regex).
 */
function markView(run, step) {
    const bot = run.ctx.actor.bot
    const other = run.ctx.opponent?.bot
    const radius = step.radius ?? 32
    const pattern = step.block ? new RegExp(step.block) : null
    const displays = Object.values(bot.entities ?? {}).filter(entity => DISPLAY_TYPES.has(entity.name) && inRange(bot, entity, radius))
    const marks = displays.filter(entity => !other?.entities?.[entity.id])
    const names = marks.map(entity => displayBlock(bot, entity))
    const cells = new Set(marks.map(entity => ['x', 'y', 'z'].map(axis => Math.floor(entity.position[axis])).join(',')))
    return {
        marks: marks.length,
        shared: displays.length - marks.length,
        glowing: marks.filter(entity => flagsOf(entity) & FLAG_GLOWING).length,
        cells: cells.size,
        matching: pattern ? names.filter(name => name && pattern.test(name)).length : null,
        blocks: [...new Set(names.filter(Boolean))].sort(),
    }
}

/**
 * The mobs and players within `radius` the actor's client draws with the glow flag (named `step.mob` when given):
 * glowing; private, those the opponent's client does not also see glowing; invisible, the glowing ones also flagged
 * invisible.
 */
function glowView(run, step) {
    const bot = run.ctx.actor.bot
    const other = run.ctx.opponent?.bot
    const radius = step.radius ?? 32
    const names = step.mob ? [].concat(step.mob).map(name => String(name).replace(/^minecraft:/, '')) : null
    const lit = Object.values(bot.entities ?? {}).filter(entity => inRange(bot, entity, radius) && !NOT_A_MOB.test(entity.name ?? '')
        && (!names || names.includes(entity.name)) && (flagsOf(entity) & FLAG_GLOWING))
    return {
        glowing: lit.length,
        private: lit.filter(entity => !(flagsOf(other?.entities?.[entity.id]) & FLAG_GLOWING)).length,
        invisible: lit.filter(entity => flagsOf(entity) & FLAG_INVISIBLE).length,
    }
}

function deathSenseTrace(run) {
    const actor = run.ctx.actor.bot
    const opponent = run.ctx.opponent.bot
    const ticks = []
    const events = []
    const targets = new Set()
    const detach = []
    const view = (bot, id) => {
        const target = bot.entities?.[id]
        return target ? { flags: flagsOf(target), distance: bot.entity.position.distanceTo(target.position) } : null
    }
    const tick = () => {
        for (const bot of [actor, opponent]) {
            for (const target of Object.values(bot.entities ?? {})) {
                if (target.name === 'husk' && inRange(bot, target, 8)) targets.add(target.id)
            }
        }
        ticks.push({ tick: ticks.length, targets: [...targets].map(id => ({ id, owner: view(actor, id), witness: view(opponent, id) })) })
    }
    for (const [viewer, bot] of [['owner', actor], ['witness', opponent]]) {
        const hurt = entity => {
            if (entity?.name === 'husk') events.push({ tick: ticks.length, viewer, event: 'hurt', id: entity.id })
        }
        bot.on('entityHurt', hurt)
        detach.push(() => bot.off('entityHurt', hurt))
    }
    actor.on('physicsTick', tick)
    return {
        stop() {
            actor.off('physicsTick', tick)
            for (const remove of detach) remove()
            return { ticks, events }
        }
    }
}

/** Wait for both clients to track the same new husk before dealing the enrolling hit. */
async function deathSenseTarget(run, step) {
    const actor = run.ctx.actor.bot
    const witness = run.ctx.opponent.bot
    const existing = new Set(Object.keys(actor.entities))
    const effect = step.invisible ? ',active_effects:[{id:"minecraft:invisibility",duration:1200,show_particles:0b}]' : ''
    const spawn = await atActor(run, `summon minecraft:husk ~3 ~ ~ {NoAI:1b,Health:4f,Tags:["mwproof"]${effect}}`)
    let target
    for (let tick = 0; tick < 40 && !target; tick++) {
        await actor.waitForTicks(1)
        target = Object.values(actor.entities).find(entity => entity.name === 'husk' && !existing.has(String(entity.id))
            && witness.entities?.[entity.id]?.name === 'husk'
            && Boolean(flagsOf(entity) & FLAG_INVISIBLE) === Boolean(step.invisible)
            && Boolean(flagsOf(witness.entities[entity.id]) & FLAG_INVISIBLE) === Boolean(step.invisible))
    }
    if (!target) return { error: 'both clients did not track the staged husk with the required visibility', spawn }
    const selector = '@e[type=minecraft:husk,tag=mwproof,limit=1,sort=nearest]'
    const damage = await atActor(run, `damage ${selector} 1`)
    const health = await atActor(run, `data get entity ${selector} Health`)
    return { id: target.id, spawn, damage, health, invisible: step.invisible === true,
        ...(!/3\.0f/.test(String(health)) ? { error: 'enrolling hit did not leave the intended 3 HP target' } : {}) }
}

ACTIONS.deathSenseTarget = deathSenseTarget

/**
 * Samples `view` every tick and keeps the reading where `key` peaked. With `watch: 'start'` it starts sampling on the
 * actor's physics ticks and returns at once, so the steps after it run under watch; the next call without it samples
 * `ticks` more (default 20), stops the watch and returns the peak over both.
 */
async function peakView(run, step, slot, view, key) {
    const bot = run.ctx.actor.bot
    const watches = run.viewWatches ??= {}
    const better = (best, now) => !best || now[key] > best[key] ? now : best
    if (step.watch === 'start') {
        watches[slot]?.stop()
        const watch = { best: view(run, step), ticks: 0 }
        const trace = step.traceDeathSense ? deathSenseTrace(run) : null
        const tick = () => { watch.best = better(watch.best, view(run, step)); watch.ticks++ }
        bot.on('physicsTick', tick)
        watch.stop = () => {
            bot.removeListener('physicsTick', tick)
            return trace?.stop()
        }
        watches[slot] = watch
        return { watching: slot }
    }
    const watch = watches[slot]
    let best = watch?.best ?? null
    let trace
    try {
        best = better(best, view(run, step))
        for (let t = 0; t < (step.ticks ?? 20); t++) {
            await bot.waitForTicks(1)
            best = better(best, view(run, step))
        }
    } finally {
        trace = watch?.stop()
        delete watches[slot]
    }
    return { ...best, watchedTicks: (watch?.ticks ?? 0) + (step.ticks ?? 20), ...(trace ? { trace } : {}) }
}

const viewerMarks = (run, step = {}) => peakView(run, step, 'marks', markView, step.block ? 'matching' : 'marks')
const viewerGlow = (run, step = {}) => peakView(run, step, 'glow', glowView, 'private')

ACTIONS.viewerMarks = viewerMarks
ACTIONS.viewerGlow = viewerGlow

/**
 * Action-bar lines the actor's client shows. With `watch: 'start'` it starts recording and returns at once, so the steps
 * after it run under watch; the next call records `ticks` more (default 20), stops and returns every line seen and
 * `matching`, how many of them match `step.match` (a regex source).
 */
async function actionBars(run, step = {}) {
    const bot = run.ctx.actor.bot
    if (step.watch === 'start') {
        run.barWatch?.stop()
        const watch = { lines: [] }
        const onBar = message => watch.lines.push(String(message))
        bot.on('actionBar', onBar)
        watch.stop = () => bot.removeListener('actionBar', onBar)
        run.barWatch = watch
        return { watching: 'actionBars' }
    }
    const watch = run.barWatch
    try {
        await bot.waitForTicks(step.ticks ?? 20)
    } finally {
        watch?.stop()
        delete run.barWatch
    }
    const lines = watch?.lines ?? []
    const pattern = step.match ? new RegExp(step.match) : null
    return { bars: lines.slice(-8), count: lines.length, matching: pattern ? lines.filter(line => pattern.test(line)).length : null }
}

ACTIONS.actionBars = actionBars

/**
 * Gives the actor `amount` of `id` (an Adapt item such as golemancy:crook included) and returns the inventory stack that
 * grew, found by count rather than by name: an Adapt item's base material says nothing about which item it is.
 */
async function receive(run, id, amount = 1) {
    const bot = run.ctx.actor.bot
    const had = new Map(bot.inventory.items().map(item => [item.slot, item.count]))
    await run.qa('give', run.player, id, amount)
    for (let t = 0; t < 20; t++) {
        await bot.waitForTicks(1)
        const grown = bot.inventory.items().find(item => item.count > (had.get(item.slot) ?? 0))
        if (grown) return grown
    }
    return null
}

/**
 * Animus Binding: sets the actor to `levels` experience levels, puts a `core` (default a Blank Animus Core) in its hand
 * and sneak-right-clicks the nearest `mob` (default a snow golem), then polls the fixture's golem list until the actor
 * owns one more golem or `maxTicks` pass. bindTicks is the client ticks from the click to that poll (null when it never
 * bound), spent the experience levels the binding took.
 */
async function animusBind(run, step = {}) {
    const bot = run.ctx.actor.bot
    const owned = async () => {
        try {
            const reply = await run.ctx.qa.golem(run.player, 'snapshot')
            return Array.isArray(reply?.golems) ? reply.golems.length : null
        } catch {
            return null
        }
    }
    await op(run.ctx.context, `/xp set ${run.player} ${step.levels ?? 5} levels`)
    const core = await receive(run, step.core ?? 'golemancy:blank_core')
    if (!core) return { error: 'the core never reached the inventory' }
    await bot.equip(core, 'hand')
    const name = String(step.mob ?? 'snow_golem').replace(/^minecraft:/, '')
    const golem = bot.nearestEntity(entity => entity.name === name)
    if (!golem) return { error: `no ${name} near the actor` }
    const before = await owned()
    if (before == null) return { error: 'golem snapshot unreadable' }
    await bot.waitForTicks(4)
    const levels = bot.experience?.level ?? null
    let ticks = 0
    const count = () => { ticks++ }
    bot.on('physicsTick', count)
    let bindTicks = null
    try {
        bot.setControlState('sneak', true)
        await bot.waitForTicks(4)
        await bot.lookAt(golem.position.offset(0, golem.height ? golem.height / 2 : 1, 0), true)
        ticks = 0
        bot._client.write('use_entity', { target: golem.id, hand: 0, location: { x: 0, y: 0, z: 0 }, sneaking: true })
        bot.setControlState('sneak', false)
        while (ticks < (step.maxTicks ?? 160)) {
            await bot.waitForTicks(step.pollTicks ?? 2)
            if ((await owned() ?? before) > before) { bindTicks = ticks; break }
        }
    } finally {
        bot.removeListener('physicsTick', count)
        bot.setControlState('sneak', false)
    }
    await bot.waitForTicks(step.settleTicks ?? 4)
    const after = bot.experience?.level ?? null
    return { bound: bindTicks == null ? 0 : 1, bindTicks, spent: levels == null || after == null ? null : levels - after }
}

ACTIONS.animusBind = animusBind

// ---- Per-viewer player probe: player-type entities a client was sent that are no real player (packet decoys). ----

/**
 * The player entities within `radius` the `step.viewer` client (default the opponent) holds that are neither bot: a
 * packet NPC such as Second Self's decoy, which the server never spawns, only sends. Peaks over `ticks` like viewerMarks.
 */
function playerView(run, step) {
    const viewer = run.ctx[step.viewer ?? 'opponent']?.bot
    if (!viewer) return { fakes: null }
    const radius = step.radius ?? 32
    const real = new Set([run.ctx.actor?.bot, run.ctx.opponent?.bot].flatMap(bot => [bot?.username, bot?.entity?.uuid]).filter(Boolean))
    const fakes = Object.values(viewer.entities ?? {}).filter(entity => entity.type === 'player' && inRange(viewer, entity, radius)
        && !real.has(entity.username) && !real.has(entity.uuid))
    return { fakes: fakes.length, invisible: fakes.filter(entity => flagsOf(entity) & FLAG_INVISIBLE).length }
}

/** viewerPlayers samples on the viewer's ticks: peakView reads the clock from ctx.actor, so the viewer stands in for it. */
function viewerPlayers(run, step = {}) {
    const bot = run.ctx[step.viewer ?? 'opponent']?.bot
    if (!bot) return { fakes: null }
    const onViewer = { ...run, ctx: { ...run.ctx, actor: { ...run.ctx.actor, bot } }, viewWatches: run.viewWatches ??= {} }
    return peakView(onViewer, step, 'players', (ignored, sampled) => playerView(run, sampled), 'fakes')
}

ACTIONS.viewerPlayers = viewerPlayers

// ---- Station windows: a brewing stand, crafting table or grindstone at an offset from the actor's feet. ----

/** Opens the station block `blockName` at `at` (an offset from the actor's feet); its window, or an error. */
async function openStation(run, at, blockName) {
    const bot = run.ctx.actor.bot
    const spot = () => bot.blockAt(bot.entity.position.floored().offset(at[0], at[1], at[2]))
    // A station the setup just placed can reach the client a few ticks after the command returns.
    for (let t = 0; t < 20 && spot()?.name !== blockName; t++) await bot.waitForTicks(1)
    if (spot()?.name !== blockName) return { error: `no ${blockName} at ${at}` }
    await clickBlock(run, spot())
    for (let t = 0; t < 40 && !bot.currentWindow; t++) await bot.waitForTicks(1)
    return bot.currentWindow ? { window: bot.currentWindow } : { error: `${blockName} opened no window` }
}

/** Moves the first stack named `name` in the player part of `window` into `slot`; false when none is there. */
async function moveInto(run, window, name, slot) {
    const bot = run.ctx.actor.bot
    const find = () => window.slots.findIndex((item, index) => index >= window.inventoryStart && item?.name === name)
    for (let t = 0; t < 20 && find() < 0; t++) await bot.waitForTicks(1)
    const source = find()
    if (source < 0) return false
    await bot.clickWindow(source, 0, 0)
    await bot.clickWindow(slot, 0, 0)
    for (let t = 0; t < 20 && window.slots[slot]?.name !== name; t++) await bot.waitForTicks(1)
    return window.slots[slot]?.name === name
}

/** Puts `count` of the first stack named `name` in the player part of `window` into `slot`, one right-click each; false when it did not arrive. */
async function moveSome(run, window, name, slot, count) {
    const bot = run.ctx.actor.bot
    const find = () => window.slots.findIndex((item, index) => index >= window.inventoryStart && item?.name === name)
    for (let t = 0; t < 20 && find() < 0; t++) await bot.waitForTicks(1)
    const source = find()
    if (source < 0) return false
    await bot.clickWindow(source, 0, 0)
    for (let i = 0; i < count; i++) await bot.clickWindow(slot, 1, 0)
    await bot.clickWindow(source, 0, 0)
    for (let t = 0; t < 20 && (window.slots[slot]?.count ?? 0) < count; t++) await bot.waitForTicks(1)
    return window.slots[slot]?.name === name && window.slots[slot].count >= count
}

/** The effects a potion item carries as the client decodes them: name (registry name), duration and amplifier. */
function potionEffects(bot, item) {
    const data = item?.componentMap?.get?.('potion_contents')?.data
    return (data?.customEffects ?? []).map(effect => ({
        name: bot.registry.effects?.[effect.id]?.name ?? null,
        duration: effect.details?.duration ?? null,
        amplifier: effect.details?.amplifier ?? null,
    }))
}

const effectKey = name => String(name ?? '').replace(/^minecraft:/, '').replace(/_/g, '').toLowerCase()

/**
 * Brews at the stand at `step.at`: `step.inputs` ([item, slot] pairs, bottle in 0, fuel in 4, ingredient in 3 last)
 * go in from the inventory, then it waits up to `timeoutTicks` for the bottle in slot 0 to carry `step.effect`.
 * duration and amplifier are that effect's on the brewed bottle, so a strong recipe's length can be read directly.
 */
async function brewStand(run, step) {
    const bot = run.ctx.actor.bot
    const opened = await openStation(run, step.at ?? [2, 0, 0], 'brewing_stand')
    if (opened.error) return { error: opened.error }
    const window = opened.window
    try {
        for (const [name, slot] of step.inputs ?? []) {
            if (!(await moveInto(run, window, String(name).replace(/^minecraft:/, ''), slot))) return { error: `no ${name} for slot ${slot}` }
        }
        const wanted = effectKey(step.effect)
        const brewed = () => potionEffects(bot, window.slots[0]).find(effect => effectKey(effect.name) === wanted) ?? null
        for (let t = 0; t < (step.timeoutTicks ?? 600) && !brewed(); t += 5) await bot.waitForTicks(5)
        const effect = brewed()
        return { effect: effect?.name ?? null, duration: effect?.duration ?? null, amplifier: effect?.amplifier ?? null,
            effects: potionEffects(bot, window.slots[0]) }
    } finally {
        if (bot.currentWindow === window) bot.closeWindow(window)
    }
}

ACTIONS.brewStand = brewStand

/**
 * Shift-crafts at the crafting table at `step.at` with the inventory full: `step.grid` ([item, slot 1-9] pairs) goes
 * into the grid, `step.fill` (a give command's item) then tops the inventory up so the result has no room, and the
 * result slot is shift-clicked. gridLeft is what the grid still holds afterwards: nothing once the craft went through.
 * `step.give` ([id, amount] pairs, Adapt items included) is given through the proof fixture first, in that order.
 * A grid entry with a third number puts only that many of the item into its slot, so one stack can fill several slots.
 */
async function shiftCraft(run, step) {
    const bot = run.ctx.actor.bot
    for (const [id, amount] of step.give ?? []) await run.qa('give', run.player, id, amount ?? 1)
    const opened = await openStation(run, step.at ?? [2, 0, 0], 'crafting_table')
    if (opened.error) return { error: opened.error }
    const window = opened.window
    const gridCount = () => window.slots.slice(1, 10).reduce((sum, item) => sum + (item?.count ?? 0), 0)
    try {
        for (const [name, slot, count] of step.grid ?? []) {
            const placed = count == null ? await moveInto(run, window, String(name).replace(/^minecraft:/, ''), slot)
                : await moveSome(run, window, String(name).replace(/^minecraft:/, ''), slot, count)
            if (!placed) return { error: `no ${name} for grid slot ${slot}` }
        }
        if (step.fill) await atActor(run, `give {player} ${step.fill} ${step.fillCount ?? 2304}`)
        await bot.waitForTicks(step.fillTicks ?? 6)
        const offered = window.slots[0]?.name ?? null
        const before = gridCount()
        await bot.clickWindow(0, 0, 1)
        await bot.waitForTicks(step.settleTicks ?? 10)
        return { offered, gridBefore: before, gridLeft: gridCount() }
    } finally {
        if (bot.currentWindow === window) bot.closeWindow(window)
    }
}

ACTIONS.shiftCraft = shiftCraft

/** Enchantment levels in a `data get` reply of stored enchantments, in either the flat or the `levels` form. */
export function enchantLevels(reply) {
    return [...String(reply ?? '').matchAll(/"?(?:minecraft:)?[a-z_]+"?\s*:\s*(\d+)/g)]
        .filter(match => !/levels/.test(match[0])).map(match => Number(match[1]))
}

/**
 * Grinds `step.count` copies of `step.item` at the grindstone at `step.at`, one at a time: in the top slot, the result
 * shift-clicked out. After each grind the recovered book's stored enchantments are read from the server and the book
 * is cleared, so books lists each grind's highest recovered level (null when no book came back).
 */
async function grindItems(run, step) {
    const bot = run.ctx.actor.bot
    const item = String(step.item).replace(/^minecraft:/, '')
    const books = []
    for (let i = 0; i < (step.count ?? 1); i++) {
        const opened = await openStation(run, step.at ?? [2, 0, 0], 'grindstone')
        if (opened.error) return { error: opened.error, books }
        const window = opened.window
        try {
            if (!(await moveInto(run, window, item, 0))) return { error: `no ${item} to grind`, books }
            for (let t = 0; t < 20 && !window.slots[2]; t++) await bot.waitForTicks(1)
            if (!window.slots[2]) return { error: 'the grindstone offered no result', books }
            await bot.clickWindow(2, 0, 1)
            await bot.waitForTicks(step.settleTicks ?? 6)
        } finally {
            if (bot.currentWindow === window) bot.closeWindow(window)
        }
        await bot.waitForTicks(4)
        const reply = await atActor(run, 'data get entity {player} Inventory[{id:"minecraft:enchanted_book"}].components."minecraft:stored_enchantments"')
        const levels = /has the following entity data/.test(reply) ? enchantLevels(reply.slice(reply.indexOf('data:'))) : []
        books.push(levels.length ? Math.max(...levels) : null)
        await atActor(run, 'clear {player} minecraft:enchanted_book')
        await bot.waitForTicks(step.gapTicks ?? 4)
    }
    const found = books.filter(level => level != null)
    return { books, recovered: found.length, minLevel: found.length ? Math.min(...found) : null,
        maxLevel: found.length ? Math.max(...found) : null }
}

ACTIONS.grindItems = grindItems

/**
 * Backstep on a server that traces a rewind: walk `walkTicks` so the trail has a way back, sneak-swap once, and the
 * trace carries the actor back along it. A second press after `gapTicks` steps back to where the trace began when
 * Backstep is owned. `fromDeparture` is where the actor ends, measured from that departure point.
 */
async function traceStepBack(run, step) {
    const bot = run.ctx.actor.bot
    const swap = () => bot._client.write('block_dig', { status: 6, location: { x: 0, y: 0, z: 0 }, face: 0, sequence: 0 })
    const start = bot.entity.position.clone()
    await bot.look(bot.entity.yaw, 0, true)
    bot.setControlState('forward', true)
    await bot.waitForTicks(step.walkTicks ?? 30)
    bot.setControlState('forward', false)
    await bot.waitForTicks(4)
    const departure = bot.entity.position.clone()
    const walked = departure.distanceTo(start)
    try {
        bot.setControlState('sneak', true)
        await bot.waitForTicks(3)
        swap()
        await bot.waitForTicks(step.traceTicks ?? 40)
        const traced = bot.entity.position.distanceTo(departure)
        if (traced < walked / 2) return { error: 'the first press did not trace back', walked, traced }
        await bot.waitForTicks(step.gapTicks ?? 4)
        swap()
        await bot.waitForTicks(step.settleTicks ?? 10)
        return { walked, traced, fromDeparture: bot.entity.position.distanceTo(departure) }
    } finally {
        bot.clearControlStates()
    }
}

ACTIONS.traceStepBack = traceStepBack

const SENSED_LINE = /([A-Z][\w' ]*?) (N|NE|E|SE|S|SW|W|NW) (\d+)m/

/**
 * Sixth Sense after a visit: wait up to `findTicks` for the HUD to name a structure, locate the nearest
 * `step.structure`, stand inside it at `visitY` for `visitTicks` (after `visitCommands`) so Trailblazer logs its type, come back, and count
 * for `afterTicks` the HUD lines that name it again. `sensedAgain` is 1 when Sixth Sense still points at it.
 */
async function senseAfterVisit(run, step) {
    const bot = run.ctx.actor.bot
    const bars = []
    const onBar = message => bars.push(message.toString())
    bot.on('actionBar', onBar)
    try {
        let found = null
        for (let waited = 0; !found && waited < (step.findTicks ?? 400); waited += 20) {
            await bot.waitForTicks(20)
            found = bars.map(line => SENSED_LINE.exec(line)).find(match => match)
        }
        if (!found) return { error: 'Sixth Sense named no structure', bars: [...new Set(bars)] }
        const name = found[1].trim()
        const home = bot.entity.position.clone()
        const reply = await op(run.ctx.context, `/execute at ${run.player} run locate structure ${step.structure}`,
            /^The nearest |^Could not find/, 30000)
        const at = /\[(-?\d+), [^,]+, (-?\d+)\]/.exec(String(reply))
        if (!at) return { error: `could not locate ${step.structure}`, name, reply }
        const [x, y, z] = [Number(at[1]) + 8, step.visitY ?? -30, Number(at[2]) + 8]
        await atActor(run, 'effect give {player} minecraft:resistance 60 4 true')
        await atActor(run, `fill ${x - 1} ${y} ${z - 1} ${x + 1} ${y + 2} ${z + 1} minecraft:air`)
        await atActor(run, `tp {player} ${x} ${y} ${z}`)
        // visitCommands run at the actor inside the pocket, e.g. a container in its line of sight.
        for (const command of step.visitCommands ?? []) await atActor(run, command)
        await bot.waitForTicks(step.visitTicks ?? 80)
        await atActor(run, `tp {player} ${home.x.toFixed(3)} ${home.y.toFixed(3)} ${home.z.toFixed(3)}`)
        await atActor(run, 'effect clear {player} minecraft:resistance')
        bars.length = 0
        await bot.waitForTicks(step.afterTicks ?? 300)
        const again = [...new Set(bars.filter(line => SENSED_LINE.exec(line)?.[1].trim() === name))]
        return { name, distance: Number(found[3]), visited: [x, y, z], sensedAgain: again.length ? 1 : 0, again }
    } finally {
        bot.off('actionBar', onBar)
    }
}

ACTIONS.senseAfterVisit = senseAfterVisit

/** The name and lore of a menu item as plain text, colour codes dropped. */
export function itemText(item) {
    const strings = []
    const walk = value => {
        if (value == null) return
        if (typeof value === 'string') {
            if (/^[[{"]/.test(value.trim())) {
                try { return walk(JSON.parse(value)) } catch { /* plain text that starts with a bracket */ }
            }
            strings.push(value)
        } else if (Array.isArray(value)) value.forEach(walk)
        else if (typeof value === 'object') Object.values(value).forEach(walk)
    }
    walk(item?.customName)
    walk(item?.customLore)
    return strings.join(' ').replace(/§./g, '')
}

/** Waits up to `ticks` for an open window holding a slot whose text matches every pattern in `match`. */
async function menuSlot(bot, match, ticks = 40) {
    for (let waited = 0; waited <= ticks; waited += 2) {
        const window = bot.currentWindow
        const slots = window?.slots?.slice(0, window.inventoryStart ?? window.slots.length) ?? []
        const slot = slots.findIndex(item => item && match.every(pattern => new RegExp(pattern).test(itemText(item))))
        if (slot >= 0) return { window, slot }
        await bot.waitForTicks(2)
    }
    return null
}

/**
 * Sets a Mastery's picks through its own menu: opens `/adapt gui target=<skill>`, clicks down `step.path` (each entry
 * a list of patterns the clicked item's name and lore must all match), then clicks each name in `step.picks` that is
 * not already `step.chosen`. A path entry that never shows stops before any click, so an unbought Mastery is never
 * bought from its card.
 */
async function masteryPicks(run, step) {
    const bot = run.ctx.actor.bot
    await op(run.ctx.context, `/adapt gui target=${step.skill} player=${run.player} force=true`)
    const picked = []
    try {
        for (const [depth, match] of (step.path ?? []).entries()) {
            const found = await menuSlot(bot, [].concat(match), step.waitTicks ?? 40)
            if (!found) return { opened: false, stoppedAt: depth, picked }
            await bot.clickWindow(found.slot, 0, 0)
            await bot.waitForTicks(step.settleTicks ?? 6)
        }
        for (const name of step.picks ?? []) {
            const found = await menuSlot(bot, [name], step.waitTicks ?? 40)
            if (!found) continue
            if (step.chosen && new RegExp(step.chosen).test(itemText(found.window.slots[found.slot]))) {
                picked.push(name)
                continue
            }
            await bot.clickWindow(found.slot, 0, 0)
            await bot.waitForTicks(step.settleTicks ?? 6)
            const after = await menuSlot(bot, [name], 4)
            if (!step.chosen || (after && new RegExp(step.chosen).test(itemText(after.window.slots[after.slot])))) picked.push(name)
        }
        return { opened: true, picked, count: picked.length }
    } finally {
        if (bot.currentWindow) bot.closeWindow(bot.currentWindow)
    }
}

ACTIONS.masteryPicks = masteryPicks

let channelSequence = 0

/**
 * `/adaptqa proof channel <player> arm|read`: a server-side watch of the actor's Rift Gate channel. `arm` before the
 * gate step; `read` replies { channelTicks, during, arrival }, where during holds each effect seen while the channel
 * ran and arrival the effects on the first tick after it ended, both by effect id with ticks left.
 */
async function channelWatch(run, step = {}) {
    const mode = step.mode ?? 'read'
    const token = `mc${process.pid.toString(36)}${(++channelSequence).toString(36)}`
    const record = { verb: 'channel', args: [mode] }
    try {
        record.reply = await fixtureJson(run.ctx.context, `/adaptqa proof channel ${run.player} ${mode} ${token}`, `PROOF ${token}`, 20000)
    } catch (error) {
        record.error = String(error?.message ?? error)
    }
    run.commands?.push(record)
    const reply = record.reply ?? {}
    return {
        // channelTicks stays null until the channel has ended, so no comparison can pass on a watch that missed it.
        ok: !record.error && reply.armed === true, armed: reply.armed ?? null, channelTicks: reply.ended ? reply.channelTicks ?? null : null,
        seenTicks: reply.channelTicks ?? null, ended: reply.ended ?? null, during: reply.during ?? {}, arrival: reply.arrival ?? {}, error: record.error ?? null,
    }
}

ACTIONS.channelWatch = channelWatch

// ---- Structure ranges: a search range pinned between a plain and a masterworked reach of a real structure. ----

/**
 * Stages `step.stage` (the spot the measured hook pulses from), points the `step.preference` ([adaptation, id, value])
 * at a structure kind, locates the nearest `step.structure` from the actor there, and sets `step.owner`'s `step.field`
 * to `step.ratio` (default 1/1.2) of its horizontal distance. A plain search then stops short of it while a 1.5x
 * masterworked one reaches it. The pin is a skillx config, undone by the row's restore.
 */
async function structureRange(run, step) {
    const context = run.ctx.context
    if (step.stage) await op(context, `/adaptqa stage ${step.stage}`, new RegExp(`^ADAPT_QA STAGE ${step.stage}$`), 60000)
    if (step.preference) await op(context, `/adaptqa preferences ${run.player} set ${step.preference.join(' ')}`, /^ADAPT_QA PREFERENCES set/, 10000)
    const reply = await op(context, `/execute at ${run.player} run locate structure ${step.structure}`, /^The nearest |^Could not find/, 30000)
    const away = /\((\d+) blocks? away\)/.exec(String(reply))
    if (!away) return { error: `could not locate ${step.structure}`, reply }
    const distance = Number(away[1])
    const value = Math.round(distance * (step.ratio ?? 1 / 1.2))
    const record = await skillx(run, 'config', step.owner, step.field, value)
    return { distance, value, error: record.error ?? null }
}

ACTIONS.structureRange = structureRange

// ---- Golemancy by hand: the Crook, the golem and roster menus, nodes, runes and signals, as a player uses them. ----

const CROOK = 'golemancy:crook'

/** Items named `name` the actor holds in all. */
function countNamed(bot, name) {
    return bot.inventory.items().filter(item => item.name === name).reduce((sum, item) => sum + item.count, 0)
}

/** The block `at` (an offset from the actor's feet), waiting up to 20 ticks for one that is not air. */
async function solidAt(bot, at) {
    const spot = () => bot.blockAt(bot.entity.position.floored().offset(at[0], at[1], at[2]))
    for (let t = 0; t < 20 && (!spot() || spot().name === 'air'); t++) await bot.waitForTicks(1)
    const block = spot()
    return block && block.name !== 'air' ? block : null
}

/** A fresh Crook in the actor's `hand` ('hand' or 'off-hand'); false when none arrived. */
async function crookIn(run, hand = 'hand') {
    const crook = await receive(run, CROOK)
    if (!crook) return false
    await run.ctx.actor.bot.equip(crook, hand)
    return true
}

/** Waits up to `ticks` for a window to open; the window, or null. */
async function windowOpened(bot, ticks = 40) {
    for (let t = 0; t < ticks && !bot.currentWindow; t++) await bot.waitForTicks(1)
    return bot.currentWindow ?? null
}

/** Measures the input slots of two touching furnaces after an inventory shift-click. */
async function furnaceSplit(run) {
    const bot = run.ctx.actor.bot
    const primary = bot.entity.position.floored().offset(0, 0, 2)
    const neighbor = primary.offset(1, 0, 0)
    const coordinates = point => point.toArray().join(' ')
    try {
        for (const point of [primary, neighbor]) await atActor(run, `setblock ${coordinates(point)} minecraft:furnace`)
        await atActor(run, 'item replace entity {player} hotbar.0 with minecraft:raw_iron 16')
        await bot.waitForTicks(5)
        const block = bot.blockAt(primary)
        if (block?.name !== 'furnace') return { verify: { ok: false, message: 'opened furnace did not reach the client' } }
        await clickBlock(run, block)
        const window = await windowOpened(bot)
        const source = window?.slots.findIndex((item, index) => index >= window.inventoryStart && item?.name === 'raw_iron' && item.count === 16)
        if (!(source >= 0)) return { verify: { ok: false, message: 'furnace window lacks the staged 16 raw iron' } }
        await bot.clickWindow(source, 0, 1)
        await bot.waitForTicks(8)
        const readings = []
        for (const point of [primary, neighbor]) readings.push(String(await atActor(run, `data get block ${coordinates(point)} Items`)))
        const [opened, adjacent] = readings.map(line => Number(line.match(/count:\s*(\d+)/)?.[1] ?? 0))
        return { opened, neighbor: adjacent, readings, verify: { ok: opened + adjacent === 16, message: 'furnace inputs must conserve all 16 raw iron' } }
    } finally {
        if (bot.currentWindow) bot.closeWindow(bot.currentWindow)
        for (const point of [primary, neighbor]) await atActor(run, `setblock ${coordinates(point)} air`)
    }
}

ACTIONS.furnaceSplit = furnaceSplit

/** Right-clicks the nearest `step.mob` (default a snow golem) with a Crook in hand: its golem menu, or an error. */
async function openGolemMenu(run, step) {
    const bot = run.ctx.actor.bot
    if (bot.currentWindow) bot.closeWindow(bot.currentWindow)
    if (!(await crookIn(run))) return { error: 'the crook never reached the inventory' }
    const name = String(step.mob ?? 'snow_golem').replace(/^minecraft:/, '')
    const golem = bot.nearestEntity(entity => entity.name === name)
    if (!golem) return { error: `no ${name} near the actor` }
    await clickEntity(run, golem)
    const window = await windowOpened(bot, step.openTicks ?? 40)
    return window ? { window } : { error: `the ${name} menu never opened` }
}

/** Sneak-right-clicks the air (looking straight up) with a Crook in hand: the Golem Roster, or an error. */
async function openRoster(run, step) {
    const bot = run.ctx.actor.bot
    if (bot.currentWindow) bot.closeWindow(bot.currentWindow)
    if (!(await crookIn(run))) return { error: 'the crook never reached the inventory' }
    bot.setControlState('sneak', true)
    try {
        await bot.waitForTicks(step.sneakTicks ?? 4)
        await bot.look(bot.entity.yaw, Math.PI / 2, true)
        bot.activateItem()
        await bot.waitForTicks(2)
        bot.deactivateItem()
    } finally {
        bot.setControlState('sneak', false)
    }
    const window = await windowOpened(bot, step.openTicks ?? 40)
    return window ? { window } : { error: 'the roster never opened' }
}

/**
 * Anchors the node item `step.node` (a give id, default a Fishing Node) on the `step.face` side ([dx, dy, dz], default
 * the top) of the block at `step.at`, with the sneak-right-click Node Weaving takes. placed is 1 when the node item was
 * used up.
 */
async function placeNode(run, step) {
    const bot = run.ctx.actor.bot
    const node = await receive(run, step.node ?? 'golemancy:node/fishing')
    if (!node) return { error: 'the node never reached the inventory' }
    await bot.equip(node, 'hand')
    const block = await solidAt(bot, step.at)
    if (!block) return { error: `no block to anchor the node at ${step.at}`, node: node.name }
    const [fx, fy, fz] = step.face ?? [0, 1, 0]
    const before = countNamed(bot, node.name)
    bot.setControlState('sneak', true)
    try {
        await bot.waitForTicks(step.sneakTicks ?? 4)
        await bot.lookAt(block.position.offset(0.5 + fx * 0.5, 0.5 + fy * 0.5, 0.5 + fz * 0.5), true)
        await clickBlock(run, block, block.position.clone().set(fx, fy, fz))
        await bot.waitForTicks(step.settleTicks ?? 10)
    } finally {
        bot.setControlState('sneak', false)
    }
    return { node: node.name, placed: countNamed(bot, node.name) < before ? 1 : 0 }
}

ACTIONS.placeNode = placeNode

/**
 * Adds `step.item` to the whitelist filter of the node anchored on the `step.face` side (default the top) of the block at
 * `step.at`: a right-click on the node's hitbox with that item in the main hand and a Crook in the off hand.
 */
async function nodeFilter(run, step) {
    const bot = run.ctx.actor.bot
    if (!(await crookIn(run, 'off-hand'))) return { error: 'the crook never reached the inventory' }
    const item = await hold(run, step.item)
    if (!item) return { error: `no ${step.item} to hold` }
    const [fx, fy, fz] = step.face ?? [0, 1, 0]
    const face = bot.entity.position.floored().offset(step.at[0] + 0.5 + fx * 0.5, step.at[1] + 0.5 + fy * 0.5, step.at[2] + 0.5 + fz * 0.5)
    const hitbox = bot.nearestEntity(entity => entity.name === 'interaction' && entity.position.distanceTo(face) <= (step.reach ?? 1.5))
    if (!hitbox) return { error: 'no node hitbox near the anchor', item }
    const fields = bot.registry.entitiesByName.interaction?.metadataKeys ?? []
    const width = hitbox.metadata?.[fields.indexOf('width')]
    const height = hitbox.metadata?.[fields.indexOf('height')]
    if (!(width > 0 && height > 0)) return { error: 'the server did not supply the node hitbox dimensions', item }
    const original = { width: hitbox.width, height: hitbox.height }
    Object.assign(hitbox, { width, height })
    try {
        await bot.activateEntityAt(hitbox, hitbox.position.offset(0, height * 0.75, 0))
    } finally {
        Object.assign(hitbox, original)
    }
    await bot.waitForTicks(step.settleTicks ?? 6)
    return { item, filtered: 1 }
}

ACTIONS.nodeFilter = nodeFilter

/**
 * Opens the golem menu of the nearest `step.mob` with the Crook. Each `step.read` entry ({ field: regex source }) reads the
 * first capture of the first slot text it matches as a number (null when none does); each `step.clicks` entry (patterns
 * one slot's name and lore must all match) is then left-clicked in order. With `step.link` the menu closes and the Crook
 * right-clicks the block at that offset, which links it as the home chest once the menu's Link Home Chest was clicked.
 */
async function golemGui(run, step = {}) {
    const bot = run.ctx.actor.bot
    const opened = await openGolemMenu(run, step)
    if (opened.error) return { error: opened.error }
    const result = { opened: 1, clicked: [] }
    try {
        for (const [field, pattern] of Object.entries(step.read ?? {})) {
            const found = await menuSlot(bot, [pattern], step.waitTicks ?? 40)
            const match = found ? new RegExp(pattern).exec(itemText(found.window.slots[found.slot])) : null
            result[field] = match ? Number(match[1]) : null
        }
        for (const entry of step.clicks ?? []) {
            const patterns = [].concat(entry)
            const found = await menuSlot(bot, patterns, step.waitTicks ?? 40)
            if (!found) return { ...result, error: `no menu slot matching ${patterns.join(' + ')}` }
            await bot.clickWindow(found.slot, 0, 0)
            result.clicked.push(patterns.join(' + '))
            await bot.waitForTicks(step.settleTicks ?? 6)
        }
    } finally {
        if (bot.currentWindow) bot.closeWindow(bot.currentWindow)
    }
    if (!step.link) return result
    const block = await solidAt(bot, step.link)
    if (!block) return { ...result, error: `nothing to link at ${step.link}` }
    await clickBlock(run, block)
    await bot.waitForTicks(step.settleTicks ?? 6)
    // A link the server refused lets the chest open instead.
    if (bot.currentWindow) bot.closeWindow(bot.currentWindow)
    return { ...result, linked: block.name }
}

ACTIONS.golemGui = golemGui

/**
 * Bone Lattice: gives `step.rune` (default a tier 1 Tide Rune), opens the roster with the Crook, clicks Bone Lattice and
 * puts the rune on an empty lattice slot. kept is how many of the rune the actor still holds once the menus close: a
 * lattice that refused it hands it back.
 */
async function latticeRune(run, step = {}) {
    const bot = run.ctx.actor.bot
    const rune = await receive(run, step.rune ?? 'golemancy:rune/tide/1')
    if (!rune) return { error: 'the rune never reached the inventory' }
    const offered = countNamed(bot, rune.name)
    const roster = await openRoster(run, step)
    if (roster.error) return { error: roster.error, offered, kept: offered }
    try {
        const button = await menuSlot(bot, ['Bone Lattice'], step.waitTicks ?? 40)
        if (!button) return { error: 'the roster shows no Bone Lattice', offered, kept: countNamed(bot, rune.name) }
        await bot.clickWindow(button.slot, 0, 0)
        const empty = await menuSlot(bot, ['Empty Lattice Slot'], step.waitTicks ?? 40)
        if (!empty) return { error: 'the Bone Lattice shows no empty slot', offered, kept: countNamed(bot, rune.name) }
        const window = empty.window
        const source = window.slots.findIndex((item, index) => index >= window.inventoryStart && item?.name === rune.name)
        if (source < 0) return { error: 'the rune is not in the lattice window', offered, kept: countNamed(bot, rune.name) }
        await bot.clickWindow(source, 0, 0)
        await bot.clickWindow(empty.slot, 0, 0)
        await bot.waitForTicks(step.settleTicks ?? 10)
    } finally {
        if (bot.currentWindow) bot.closeWindow(bot.currentWindow)
    }
    await bot.waitForTicks(step.settleTicks ?? 10)
    const kept = countNamed(bot, rune.name)
    return { offered, kept, slotted: kept < offered ? 1 : 0 }
}

ACTIONS.latticeRune = latticeRune

/**
 * Pocket Roster: opens the roster with the Crook and right-clicks the first entry whose text matches `step.match`
 * (default the recall line). recallShown is 1 when an entry offered the recall.
 */
async function rosterRecall(run, step = {}) {
    const bot = run.ctx.actor.bot
    const roster = await openRoster(run, step)
    if (roster.error) return { error: roster.error }
    let recallShown = 0
    try {
        const entry = await menuSlot(bot, [step.match ?? 'Right-click to recall'], step.waitTicks ?? 40)
        if (entry) {
            recallShown = 1
            await bot.clickWindow(entry.slot, 1, 0)
        }
    } finally {
        if (bot.currentWindow) bot.closeWindow(bot.currentWindow)
    }
    await bot.waitForTicks(step.settleTicks ?? 20)
    return { opened: 1, recallShown }
}

ACTIONS.rosterRecall = rosterRecall

/**
 * Crook signals: sets the actor's golems to `step.golemMode` when given, runs `step.before` at the actor, then
 * left-clicks the air (looking straight up) `count` times, `gapTicks` apart, sneaking when `step.sneak` (which cycles the
 * signal instead of sending it).
 */
async function crookSignal(run, step = {}) {
    const bot = run.ctx.actor.bot
    if (!(await crookIn(run))) return { error: 'the crook never reached the inventory' }
    if (step.golemMode) {
        const record = await run.qa('golem', run.player, 'mode', step.golemMode)
        if (!record?.reply?.ok) return { error: `golem mode ${step.golemMode} refused: ${record?.error ?? JSON.stringify(record?.reply ?? null)}` }
    }
    for (const text of step.before ?? []) await atActor(run, text)
    await bot.waitForTicks(step.beforeTicks ?? 10)
    await bot.look(bot.entity.yaw, Math.PI / 2, true)
    const count = step.count ?? 1
    if (step.sneak) bot.setControlState('sneak', true)
    try {
        if (step.sneak) await bot.waitForTicks(step.sneakTicks ?? 4)
        for (let i = 0; i < count; i++) {
            bot.swingArm('right')
            await bot.waitForTicks(i + 1 < count ? step.gapTicks ?? 30 : step.settleTicks ?? 10)
        }
    } finally {
        if (step.sneak) bot.setControlState('sneak', false)
    }
    return { signals: count, sneak: Boolean(step.sneak) }
}

ACTIONS.crookSignal = crookSignal

/**
 * Gives each rune in `step.runes` (give ids), opens the golem menu of the nearest `step.mob` with the Crook and
 * shift-clicks the runes in from the inventory one at a time, which slots each into the next open rune slot. slotted is
 * how many of them left the inventory.
 */
async function golemRunes(run, step) {
    const bot = run.ctx.actor.bot
    const names = new Set()
    for (const id of step.runes ?? []) {
        const rune = await receive(run, id)
        if (!rune) return { error: `${id} never reached the inventory` }
        names.add(rune.name)
    }
    const held = () => bot.inventory.items().filter(item => names.has(item.name)).reduce((sum, item) => sum + item.count, 0)
    const given = held()
    const opened = await openGolemMenu(run, step)
    if (opened.error) return { error: opened.error, given, kept: given }
    try {
        for (let i = 0; i < (step.runes ?? []).length; i++) {
            const window = bot.currentWindow ?? opened.window
            const source = window.slots.findIndex((item, index) => index >= window.inventoryStart && names.has(item?.name))
            if (source < 0) break
            await bot.clickWindow(source, 0, 1)
            await bot.waitForTicks(step.settleTicks ?? 6)
        }
    } finally {
        if (bot.currentWindow) bot.closeWindow(bot.currentWindow)
    }
    await bot.waitForTicks(4)
    const kept = held()
    return { given, kept, slotted: given - kept }
}

ACTIONS.golemRunes = golemRunes

/**
 * Reads the fixture's golem snapshot every `pollTicks` for `ticks` and keeps the peak of `step.field` (default carried)
 * summed over the actor's golems: work that a golem delivers between two snapshots still shows while it carries it.
 */
async function golemPeak(run, step = {}) {
    const bot = run.ctx.actor.bot
    const field = step.field ?? 'carried'
    const pollTicks = step.pollTicks ?? 5
    let peak = null
    let polls = 0
    for (let waited = 0; waited < (step.ticks ?? 300); waited += pollTicks) {
        await bot.waitForTicks(pollTicks)
        let golems = null
        try {
            golems = (await run.ctx.qa.golem(run.player, 'snapshot'))?.golems
        } catch {
            golems = null
        }
        if (!Array.isArray(golems)) continue
        polls++
        const total = golems.reduce((sum, golem) => sum + Number(golem?.[field] ?? 0), 0)
        peak = peak == null ? total : Math.max(peak, total)
    }
    return polls ? { field, peak, polls } : { error: 'golem snapshot unreadable', field, peak: null, polls }
}

ACTIONS.golemPeak = golemPeak

/** Holds sneak `sneakTicks` before `body` runs and releases it after, whatever `body` throws. */
async function sneaking(bot, sneakTicks, body) {
    bot.setControlState('sneak', true)
    try {
        await bot.waitForTicks(sneakTicks)
        return await body()
    } finally {
        bot.setControlState('sneak', false)
    }
}

/**
 * Sneaks, looks `step.pitch` radians up (no block in reach) and left-clicks the air once. opened is 1 when a window
 * opened within `settleTicks`; the window is closed again.
 */
async function sneakPunch(run, step = {}) {
    const bot = run.ctx.actor.bot
    const window = await sneaking(bot, step.sneakTicks ?? 4, async () => {
        await bot.look(bot.entity.yaw, step.pitch ?? 1.4, true)
        await bot.waitForTicks(2)
        bot.swingArm('right')
        for (let t = 0; t < (step.settleTicks ?? 10) && !bot.currentWindow; t++) await bot.waitForTicks(1)
        return bot.currentWindow ?? null
    })
    if (window) bot.closeWindow(window)
    return { opened: window ? 1 : 0, window: window?.type ?? null }
}

ACTIONS.sneakPunch = sneakPunch

/**
 * Right-clicks the block at `step.at` (an offset from the actor's feet) with an empty hand, not sneaking: the Backpacks
 * masterwork opens the carried backpack on that click. opened is 1 when a window opened within `settleTicks`; the
 * window is closed again.
 */
async function openHand(run, step = {}) {
    const bot = run.ctx.actor.bot
    const [x, y, z] = step.at ?? [0, -1, 0]
    const block = bot.blockAt(bot.entity.position.floored().offset(x, y, z))
    if (!block) return { error: 'no block to click', opened: 0, window: null }
    bot.setControlState('sneak', false)
    await bot.lookAt(block.position.offset(0.5, 1, 0.5), true)
    await bot.waitForTicks(3)
    await bot.activateBlock(block)
    for (let t = 0; t < (step.settleTicks ?? 10) && !bot.currentWindow; t++) await bot.waitForTicks(1)
    const window = bot.currentWindow ?? null
    const type = window?.type ?? null
    if (window) bot.closeWindow(window)
    return { opened: window ? 1 : 0, window: type }
}

ACTIONS.openHand = openHand

/** Selects hotbar slot `step.slot` (0-8) without giving anything, so an item the setup placed there stays the held one. */
async function holdSlot(run, step = {}) {
    const bot = run.ctx.actor.bot
    bot.setQuickBarSlot(step.slot ?? 0)
    await bot.waitForTicks(step.settleTicks ?? 4)
    return { slot: step.slot ?? 0, held: bot.heldItem?.name ?? null }
}

ACTIONS.holdSlot = holdSlot

/** Sneaks, looks `step.pitch` radians up and presses swap hands once (the F key), then waits `settleTicks`. */
async function sneakSwap(run, step = {}) {
    const bot = run.ctx.actor.bot
    await sneaking(bot, step.sneakTicks ?? 4, async () => {
        await bot.look(bot.entity.yaw, step.pitch ?? 1.4, true)
        await bot.waitForTicks(2)
        bot._client.write('block_dig', { status: 6, location: { x: 0, y: 0, z: 0 }, face: 0, sequence: 0 })
        await bot.waitForTicks(step.settleTicks ?? 6)
    })
    return { swapped: 1 }
}

ACTIONS.sneakSwap = sneakSwap

/** Sneaks and drops the whole held stack (Ctrl+Q); dropped is the item name that left the hand, null with an empty hand. */
async function sneakDrop(run, step = {}) {
    const bot = run.ctx.actor.bot
    const held = bot.heldItem ?? null
    if (!held) return { error: 'nothing in hand to drop', dropped: null }
    await sneaking(bot, step.sneakTicks ?? 4, async () => {
        bot._client.write('block_dig', { status: 3, location: { x: 0, y: 0, z: 0 }, face: 0, sequence: 0 })
        await bot.waitForTicks(step.settleTicks ?? 10)
    })
    return { dropped: held.name, count: held.count }
}

ACTIONS.sneakDrop = sneakDrop

/** Right-clicks the nearest `step.victim` (an entity name) with the main hand, then waits `settleTicks`. */
async function useEntity(run, step) {
    const bot = run.ctx.actor.bot
    const target = victimOf(run.ctx.actor, step.victim)
    if (!target) return { error: `no ${step.victim} near the actor` }
    await clickEntity(run, target)
    await bot.waitForTicks(step.settleTicks ?? 10)
    if (bot.currentWindow) bot.closeWindow(bot.currentWindow)
    return { victim: step.victim, distance: bot.entity.position.distanceTo(target.position) }
}

ACTIONS.useEntity = useEntity

/**
 * Holds sneak `holdTicks`, then reads `step.attribute` off the server probe while still sneaking: a value the server
 * gives only for the sneak, which a probe after the steps would miss.
 */
async function sneakAttribute(run, step) {
    const bot = run.ctx.actor.bot
    const value = await sneaking(bot, step.holdTicks ?? 20, async () => {
        const reply = (await run.qa('probe', run.player))?.reply ?? null
        return reply?.attributes?.[step.attribute] ?? null
    })
    return typeof value === 'number' ? { attribute: step.attribute, value } : { error: `${step.attribute} not read while sneaking`, value: null }
}

ACTIONS.sneakAttribute = sneakAttribute

const swapHands = bot => bot._client.write('block_dig', { status: 6, location: { x: 0, y: 0, z: 0 }, face: 0, sequence: 0 })

function at(bot, offset) {
    return bot.entity.position.floored().offset(offset[0], offset[1], offset[2])
}

async function equipNew(bot, before, waitTicks = 20) {
    for (let i = 0; i < waitTicks; i++) {
        const found = bot.inventory.items().find(item => !before.has(item.slot))
        if (found) {
            await bot.equip(found, 'hand')
            return found.name
        }
        await bot.waitForTicks(1)
    }
    return null
}

/**
 * Master Plan: a CUBE-mode chalk wand marks a one-block-wide strip from `from` to `to` (offsets from the actor's feet,
 * same y), then sneak-right-clicks the air with `block` in the off hand. `marker` is the block whose north face is clicked
 * for the second point (the point lands one block north of it). `far` picks the masterwork far click instead of a reach click.
 * `placed` counts `block` blocks along the strip afterwards.
 */
async function masterPlan(run, step) {
    const bot = run.ctx.actor.bot
    const before = new Set(bot.inventory.items().map(item => item.slot))
    await run.qa('give', run.player, step.wand ?? 'adapt:architect/chalk/wand', 1)
    const wand = await equipNew(bot, before)
    if (!wand) return { error: 'chalk wand never arrived', placed: 0 }
    // A sneaking swap steps the mode back once: LINE wraps to CUBE.
    bot.setControlState('sneak', true)
    await bot.waitForTicks(3)
    swapHands(bot)
    await bot.waitForTicks(3)
    bot.setControlState('sneak', false)
    await bot.waitForTicks(3)

    const start = at(bot, [step.from[0], step.from[1] - 1, step.from[2]])
    await bot.lookAt(start.offset(0.5, 1, 0.5), true)
    bot._client.write('block_dig', { status: 0, location: start, face: 1, sequence: 0 })
    await bot.waitForTicks(2)
    bot._client.write('block_dig', { status: 1, location: start, face: 1, sequence: 1 })
    await bot.waitForTicks(4)

    const marker = at(bot, step.marker)
    if (step.far) {
        await bot.lookAt(marker.offset(0.5, 0.5, 0), true)
        await bot.waitForTicks(2)
        bot.activateItem()
        bot.deactivateItem()
    } else {
        const block = bot.blockAt(marker)
        if (!block || block.name === 'air') return { error: `no marker at ${step.marker}`, placed: 0 }
        await clickBlock(run, block, new block.position.constructor(0, 0, -1))
    }
    await bot.waitForTicks(6)

    bot.setControlState('sneak', true)
    await bot.waitForTicks(3)
    await bot.look(bot.entity.yaw, Math.PI / 3, true)
    bot.activateItem()
    bot.deactivateItem()
    await bot.waitForTicks(4)
    bot.setControlState('sneak', false)
    await bot.waitForTicks(step.settleTicks ?? 30)

    const name = String(step.block ?? 'minecraft:oak_planks').replace(/^minecraft:/, '')
    const [x, y] = step.from
    const z0 = Math.min(step.from[2], step.to[2])
    const z1 = Math.max(step.from[2], step.to[2])
    let placed = 0
    for (let z = z0; z <= z1; z++) if (bot.blockAt(at(bot, [x, y, z]))?.name === name) placed++
    return { wand, spots: z1 - z0 + 1, placed }
}

/**
 * Workshop: opens the crafting table at `table`, then sends a recipe book click for `recipe`. The display id comes from
 * the recipe_book_add packet a take-then-give of that recipe makes the server send. `pulled` counts `item` in the open
 * window (grid plus inventory) after the click.
 */
async function workshopClick(run, step) {
    const bot = run.ctx.actor.bot
    const added = []
    const listen = packet => { for (const entry of packet.entries ?? []) added.push(entry.recipe?.displayId) }
    bot._client.on('recipe_book_add', listen)
    try {
        await atActor(run, `recipe take {player} ${step.recipe}`)
        await atActor(run, `recipe give {player} ${step.recipe}`)
        for (let i = 0; i < 20 && !added.length; i++) await bot.waitForTicks(1)
    } finally {
        bot._client.removeListener('recipe_book_add', listen)
    }
    const displayId = added.at(-1)
    if (displayId == null) return { error: `no recipe_book_add for ${step.recipe}`, pulled: 0 }
    // The setup's setblock may not have reached the client yet, or a stale air update from the previous sample's cleanup landed after it: place the table again and wait for it.
    for (let attempt = 0; attempt < 3 && bot.blockAt(at(bot, step.table))?.name !== 'crafting_table'; attempt++) {
        await atActor(run, `setblock ~${step.table[0]} ~${step.table[1]} ~${step.table[2]} minecraft:crafting_table`)
        await bot.waitForTicks(6)
    }
    const block = bot.blockAt(at(bot, step.table))
    if (!block || block.name !== 'crafting_table') return { error: `no crafting table at ${step.table}`, pulled: 0 }
    const name = String(step.item).replace(/^minecraft:/, '')
    const count = window => window.slots.reduce((sum, slot, index) => sum + (index > 0 && slot?.name === name ? slot.count : 0), 0)
    const window = await bot.openBlock(block)
    let pulled = 0
    let before = 0
    try {
        await bot.waitForTicks(4)
        before = count(window)
        bot._client.write('craft_recipe_request', { windowId: window.id, recipeId: displayId, makeAll: Boolean(step.makeAll) })
        await bot.waitForTicks(step.settleTicks ?? 10)
        pulled = count(window) - before
    } finally {
        bot.closeWindow(window)
    }
    await bot.waitForTicks(4)
    return { displayId, before, pulled }
}

/**
 * Steady Anvil: combines `left` and `right` in the anvil at `anvil` and takes the result. `cost` is the level cost the
 * anvil window shows (property 0), `spent` the levels actually taken.
 */
async function anvilCombine(run, step) {
    const bot = run.ctx.actor.bot
    const block = bot.blockAt(at(bot, step.anvil))
    if (!block || !block.name.includes('anvil')) return { error: `no anvil at ${step.anvil}` }
    let cost = null
    const listen = packet => { if (packet.property === 0) cost = packet.value }
    bot._client.on('craft_progress_bar', listen)
    const levelBefore = bot.experience.level
    const window = await bot.openBlock(block)
    let taken = false
    try {
        const place = async (name, slot) => {
            const index = window.slots.findIndex((item, i) => i >= window.inventoryStart && item?.name === name)
            if (index < 0) throw new Error(`no ${name} in inventory`)
            await bot.moveSlotItem(index, slot)
        }
        await place(step.left ?? 'iron_sword', 0)
        await place(step.right ?? 'enchanted_book', 1)
        for (let i = 0; i < 40 && !window.slots[2]; i++) await bot.waitForTicks(1)
        await bot.waitForTicks(4)
        if (window.slots[2]) {
            await bot.clickWindow(2, 0, 1)
            taken = true
        }
        await bot.waitForTicks(6)
    } finally {
        bot._client.removeListener('craft_progress_bar', listen)
        bot.closeWindow(window)
    }
    await bot.waitForTicks(4)
    return { cost, taken, levelBefore, levelAfter: bot.experience.level, spent: levelBefore - bot.experience.level }
}

ACTIONS.masterPlan = masterPlan
ACTIONS.workshopClick = workshopClick
ACTIONS.anvilCombine = anvilCombine

const STAGED_SENSED = /([A-Z][\w' ]*?) (N|NE|E|SE|S|SW|W|NW) (\d+)m/

// Underground structure ids and the Y a visit pocket is cut at; every other sensed type is visited at the surface.
const UNDERGROUND_Y = { 'minecraft:trial_chambers': -30, 'minecraft:ancient_city': -45, 'minecraft:stronghold': 30, 'minecraft:mineshaft': 30 }

/**
 * Sixth Sense, then a visit, then Sixth Sense again, in a world that has structures. The arena is an EmptyGenerator
 * world with generateStructures(false), so Sixth Sense never names anything there. `step.stage` (default
 * discovery-qa-sixth) moves the actor to the generated exploration world first. The structure visited is the one
 * Sixth Sense named, located by the id its name comes from (DiscoverySixthSense.structureName), so Trailblazer logs
 * that exact key and Long Road's skip can apply to it. Returns sensedAgain 1 when the same name shows after the visit.
 * Run entryCommands at the destination before moving the actor there so an on-entry effect sees the staged blocks.
 */
async function senseAfterStagedVisit(run, step) {
    const context = run.ctx.context
    const bot = run.ctx.actor.bot
    const stage = step.stage ?? 'discovery-qa-sixth'
    await op(context, `/adaptqa stage ${stage}`, new RegExp(`^ADAPT_QA STAGE ${stage}$`), 60000)
    const bars = []
    const onBar = message => bars.push(message.toString())
    bot.on('actionBar', onBar)
    try {
        let found = null
        for (let waited = 0; !found && waited < (step.findTicks ?? 600); waited += 20) {
            await bot.waitForTicks(20)
            found = bars.map(line => STAGED_SENSED.exec(line)).find(match => match)
        }
        if (!found) return { error: 'Sixth Sense named no structure', stage, bars: [...new Set(bars)].slice(-12) }
        const name = found[1].trim()
        const structure = step.structure ?? `minecraft:${name.toLowerCase().replace(/ /g, '_')}`
        const home = bot.entity.position.clone()
        const reply = await op(context, `/execute at ${run.player} run locate structure ${structure}`,
            /^The nearest |^Could not find/, 30000)
        const at = /\[(-?\d+), [^,]+, (-?\d+)\]/.exec(String(reply))
        if (!at) return { error: `could not locate ${structure}`, name, reply: String(reply) }
        const x = Number(at[1]) + 8
        const z = Number(at[2]) + 8
        const y = step.visitY ?? UNDERGROUND_Y[structure]
        await atActor(run, 'effect give {player} minecraft:resistance 60 4 true')
        if (y != null) await atActor(run, `fill ${x - 1} ${y} ${z - 1} ${x + 1} ${y + 2} ${z + 1} minecraft:air`)
        const entry = y == null ? `positioned ${x} 0 ${z} positioned over world_surface ` : `positioned ${x} ${y} ${z} `
        for (const command of step.entryCommands ?? []) await atActor(run, command, entry)
        if (y == null) {
            await atActor(run, `execute positioned ${x} 0 ${z} positioned over world_surface run tp {player} ~ ~ ~`)
        } else {
            await atActor(run, `tp {player} ${x} ${y} ${z}`)
        }
        for (const command of step.visitCommands ?? []) await atActor(run, command)
        // Trailblazer scans every 1.2 s and logs a new biome before a structure, so a visit spans several scans.
        await bot.waitForTicks(step.visitTicks ?? 100)
        const visited = bot.entity.position.clone()
        await atActor(run, `tp {player} ${home.x.toFixed(3)} ${home.y.toFixed(3)} ${home.z.toFixed(3)}`)
        await atActor(run, 'effect clear {player} minecraft:resistance')
        bars.length = 0
        await bot.waitForTicks(step.afterTicks ?? 300)
        const again = [...new Set(bars.filter(line => STAGED_SENSED.exec(line)?.[1].trim() === name))]
        return {
            name, structure, distance: Number(found[3]),
            visited: [visited.x, visited.y, visited.z].map(v => Math.round(v)),
            sensedAgain: again.length ? 1 : 0, again,
        }
    } finally {
        bot.off('actionBar', onBar)
    }
}

/** The menu's slot texts, for a trace when a pattern never matched. */
function windowTexts(bot) {
    const window = bot.currentWindow
    if (!window) return { open: false }
    const slots = window.slots?.slice(0, window.inventoryStart ?? window.slots.length) ?? []
    return { open: true, title: String(window.title ?? ''), texts: slots.map(itemText).filter(text => text.trim()) }
}

async function slotMatching(bot, patterns, ticks) {
    for (let waited = 0; waited <= ticks; waited += 2) {
        const window = bot.currentWindow
        const slots = window?.slots?.slice(0, window.inventoryStart ?? window.slots.length) ?? []
        const slot = slots.findIndex(item => item && patterns.every(pattern => new RegExp(pattern).test(itemText(item))))
        if (slot >= 0) return { window, slot }
        await bot.waitForTicks(2)
    }
    return null
}

/**
 * masteryPicks with unanchored patterns and a trace. itemText joins every string of a JSON name, so a styled name can
 * read "gold ⚜ Masterworked" or " Scholar", and skill names carry their symbol ("⚛ Discovery"): patterns anchored with
 * ^ never match. On a miss the reply names the depth and every slot text the bot saw, so the next run shows whether the
 * window opened at all.
 */
async function masteryPicksTraced(run, step) {
    const bot = run.ctx.actor.bot
    await op(run.ctx.context, `/adapt gui target=${step.skill} player=${run.player} force=true`, /./, 10000)
    const picked = []
    try {
        for (const [depth, match] of (step.path ?? []).entries()) {
            const found = await slotMatching(bot, [].concat(match), step.waitTicks ?? 40)
            if (!found) return { opened: false, stoppedAt: depth, picked, seen: windowTexts(bot) }
            await bot.clickWindow(found.slot, 0, 0)
            await bot.waitForTicks(step.settleTicks ?? 6)
        }
        for (const name of step.picks ?? []) {
            const found = await slotMatching(bot, [name], step.waitTicks ?? 40)
            if (!found) continue
            if (step.chosen && new RegExp(step.chosen).test(itemText(found.window.slots[found.slot]))) {
                picked.push(name)
                continue
            }
            await bot.clickWindow(found.slot, 0, 0)
            await bot.waitForTicks(step.settleTicks ?? 6)
            const after = await slotMatching(bot, [name], 4)
            if (!step.chosen || (after && new RegExp(step.chosen).test(itemText(after.window.slots[after.slot])))) picked.push(name)
        }
        return { opened: true, picked, count: picked.length, seen: picked.length ? undefined : windowTexts(bot) }
    } finally {
        if (bot.currentWindow) bot.closeWindow(bot.currentWindow)
    }
}

ACTIONS.senseAfterStagedVisit = senseAfterStagedVisit
ACTIONS.masteryPicksTraced = masteryPicksTraced

/**
 * bowShot with the server's view of the shooter read just before release: `serverOnGround` and `serverSneaking`
 * from /adaptqa probe, `heldMs` wall time from the use packet to the release packet, and `probeTicks` the client ticks
 * the probe cost (the release comes that much later than in bowShot). Same step fields as bowShot.
 */
async function bowShotProbed(run, step) {
    const bot = run.ctx.actor.bot
    await run.qa('give', run.player, 'minecraft:arrow', 16)
    const bow = await hold(run, 'minecraft:bow')
    await run.qa('face', run.player, run.opponent, step.distance ?? 6)
    await bot.waitForTicks(4)
    const other = seen(run.ctx.actor, run.ctx.opponent)
    const away = other ? bot.entity.position.minus(other.position) : null
    const length = away ? Math.hypot(away.x, away.z) : 0
    const dx = length > 0.01 ? away.x / length : 0
    const dz = length > 0.01 ? away.z / length : 1
    await bot.look(Math.atan2(-dx, -dz), step.pitch ?? 0, true)
    const ahead = text => text.replace(/\{ahead:(\d+(?:\.\d+)?)\}/g, (match, n) => `~${(dx * Number(n)).toFixed(2)} ~ ~${(dz * Number(n)).toFixed(2)}`)
    for (const text of ['kill @e[type=minecraft:arrow,distance=..64]', ...(step.before ?? [])]) await atActor(run, ahead(text))
    await bot.waitForTicks(step.settleBefore ?? 6)
    const victim = step.victim ? victimOf(run.ctx.actor, step.victim) : null
    if (step.victim && !victim) return { error: `no ${step.victim} near the actor`, bow }
    const aim = () => bot.lookAt(victim.position.offset(0, (victim.height || 1.6) * (step.aimHeight ?? 0.6), 0), true)
    if (victim) await aim()
    if (step.sneak) bot.setControlState('sneak', true)
    let arrows = 0
    let airborne = null
    let server = null
    let probeTicks = 0
    let heldMs = null
    const onSpawn = entity => { if (entity.name === 'arrow') arrows++ }
    bot.on('entitySpawn', onSpawn)
    try {
        bot.activateItem()
        const drawnAt = Date.now()
        const drawTicks = step.holdTicks ?? 25
        await bot.waitForTicks(step.jump ? Math.max(1, drawTicks - 4) : drawTicks)
        if (step.jump) {
            bot.setControlState('jump', true)
            await bot.waitForTicks(step.jumpTicks ?? 3)
            if (victim && step.reaim !== false) await aim()
        }
        const tickBefore = bot.time?.age ?? null
        const probe = await run.qa('probe', run.player)
        probeTicks = tickBefore == null || bot.time?.age == null ? null : Number(bot.time.age - tickBefore)
        server = { onGround: probe.reply?.onGround ?? null, sneaking: probe.reply?.sneaking ?? null }
        airborne = !bot.entity.onGround
        heldMs = Date.now() - drawnAt
        bot.deactivateItem()
    } finally {
        bot.deactivateItem()
        bot.clearControlStates()
    }
    await bot.waitForTicks(step.settleTicks ?? 20)
    bot.off('entitySpawn', onSpawn)
    return { bow, victim: step.victim ?? null, arrows, airborne, serverOnGround: server?.onGround ?? null, serverSneaking: server?.sneaking ?? null, heldMs, probeTicks }
}

ACTIONS.bowShotProbed = bowShotProbed

/**
 * Reads the Seaborne weather the fixture reports for the actor (the target probe's actorWeather) at this point of the
 * steps: whether the actor is wet, calling a squall, standing in one, or rained on. `step.target` names the probed
 * creature (default mwproof); it only anchors the probe.
 */
async function squallState(run, step) {
    const record = await run.qa('target', run.player, step.target ?? 'mwproof')
    const weather = record?.reply?.actorWeather ?? null
    if (!weather || weather.error) return { error: weather?.error ?? 'no actorWeather in the target probe' }
    return { isWet: weather.isWet === true, squalling: weather.squalling === true, inSquall: weather.inSquall === true, rainingOn: weather.rainingOn === true }
}

ACTIONS.squallState = squallState

const OMNI_TOOLS = ['minecraft:wooden_pickaxe', 'minecraft:wooden_shovel', 'minecraft:wooden_axe', 'minecraft:wooden_hoe', 'minecraft:shears']

/**
 * Omni-Tool binding: gives the actor `step.tools` (default five tool kinds), then for each tool after the first picks it
 * onto the cursor and shift-clicks it onto the first tool's slot, the click Omni-Tool merges on. A refused merge leaves
 * the tool on the cursor, so it goes back to its slot. `stacks` counts the given tool kinds still separate in the
 * inventory afterwards: 1 when every merge bound, more for each refused one. `merged` counts merges the server took.
 */
async function omniMerge(run, step = {}) {
    const bot = run.ctx.actor.bot
    const tools = step.tools ?? OMNI_TOOLS
    const slots = []
    for (const id of tools) {
        const given = await receive(run, id)
        if (!given) return { error: `${id} never arrived`, merged: 0, stacks: null }
        slots.push(given.slot)
    }
    const names = new Set(tools.map(id => id.replace(/^minecraft:/, '')))
    const base = slots[0]
    let merged = 0
    for (const slot of slots.slice(1)) {
        await bot.clickWindow(slot, 0, 0)
        await bot.waitForTicks(step.clickTicks ?? 4)
        await bot.clickWindow(base, 0, 1)
        await bot.waitForTicks(step.clickTicks ?? 4)
        if (bot.inventory.selectedItem) {
            await bot.clickWindow(slot, 0, 0)
            await bot.waitForTicks(step.clickTicks ?? 4)
        } else {
            merged++
        }
    }
    await bot.waitForTicks(step.settleTicks ?? 10)
    const stacks = bot.inventory.items().filter(item => names.has(item.name)).length
    return { merged, stacks }
}

ACTIONS.omniMerge = omniMerge

/**
 * Picks the inventory item named `step.pick` onto the cursor and left-clicks it onto the item named `step.onto`, the
 * swap-with-cursor click books are applied with. A click the server refused leaves the item on the cursor, so it goes
 * back to its slot. `applied` is 1 when the cursor came back empty.
 */
async function cursorOnto(run, step) {
    const bot = run.ctx.actor.bot
    const named = name => bot.inventory.items().find(item => item.name === String(name).replace(/^minecraft:/, ''))
    for (let t = 0; t < 20 && !(named(step.pick) && named(step.onto)); t++) await bot.waitForTicks(1)
    const pick = named(step.pick)
    const onto = named(step.onto)
    if (!pick || !onto) return { error: `no ${pick ? step.onto : step.pick} in the inventory`, applied: 0 }
    await bot.clickWindow(pick.slot, 0, 0)
    await bot.waitForTicks(step.clickTicks ?? 4)
    await bot.clickWindow(onto.slot, 0, 0)
    await bot.waitForTicks(step.settleTicks ?? 6)
    if (!bot.inventory.selectedItem) return { applied: 1 }
    await bot.clickWindow(pick.slot, 0, 0)
    await bot.waitForTicks(step.clickTicks ?? 4)
    return { applied: 0 }
}

ACTIONS.cursorOnto = cursorOnto

/**
 * Infusion Transfer: opens the anvil at `step.anvil` (an offset from the actor's feet), puts the inventory items named
 * `step.base` and `step.source` in its two input slots, right-clicks the base slot with an empty cursor, then closes the
 * anvil so both items come back. `levelsSpent` is the experience levels the click took.
 */
async function anvilInfuse(run, step) {
    const bot = run.ctx.actor.bot
    const block = bot.blockAt(bot.entity.position.floored().offset(step.anvil[0], step.anvil[1], step.anvil[2]))
    if (!block || !block.name.includes('anvil')) return { error: `no anvil at ${step.anvil}` }
    const levelBefore = bot.experience.level
    const window = await bot.openBlock(block)
    try {
        for (const [name, slot] of [[step.base, 0], [step.source, 1]]) {
            const wanted = String(name).replace(/^minecraft:/, '')
            const index = window.slots.findIndex((item, i) => i >= window.inventoryStart && item?.name === wanted)
            if (index < 0) return { error: `no ${wanted} in the inventory` }
            await bot.moveSlotItem(index, slot)
        }
        await bot.waitForTicks(step.placeTicks ?? 4)
        await bot.clickWindow(0, 1, 0)
        await bot.waitForTicks(step.settleTicks ?? 6)
    } finally {
        bot.closeWindow(window)
    }
    await bot.waitForTicks(4)
    return { levelBefore, levelAfter: bot.experience.level, levelsSpent: levelBefore - bot.experience.level }
}

ACTIONS.anvilInfuse = anvilInfuse

/**
 * Opens the enchanting table at `step.table` (an offset from the actor's feet), puts the inventory item named
 * `step.item` in its item slot and reads the three offers' level costs from the window properties the server sends.
 * `top` is the highest cost offered, null when no offer arrived.
 */
async function enchantOffers(run, step) {
    const bot = run.ctx.actor.bot
    const block = bot.blockAt(bot.entity.position.floored().offset(step.table[0], step.table[1], step.table[2]))
    if (!block || block.name !== 'enchanting_table') return { error: `no enchanting table at ${step.table}`, top: null }
    const costs = [0, 0, 0]
    const listen = packet => { if (packet.property >= 0 && packet.property <= 2) costs[packet.property] = packet.value }
    bot._client.on('craft_progress_bar', listen)
    const window = await bot.openBlock(block)
    try {
        const wanted = String(step.item ?? 'minecraft:iron_sword').replace(/^minecraft:/, '')
        const index = window.slots.findIndex((item, i) => i >= window.inventoryStart && item?.name === wanted)
        if (index < 0) return { error: `no ${wanted} in the inventory`, top: null }
        await bot.moveSlotItem(index, 0)
        await bot.waitForTicks(step.settleTicks ?? 10)
    } finally {
        bot._client.removeListener('craft_progress_bar', listen)
        bot.closeWindow(window)
    }
    await bot.waitForTicks(4)
    const top = Math.max(...costs)
    return { costs, top: top > 0 ? top : null }
}

ACTIONS.enchantOffers = enchantOffers

/**
 * Chat and action-bar lines the actor's client shows. With `watch: 'start'` it starts recording and returns at once; the
 * next call records `ticks` more (default 20), stops, and returns the last lines and `matching`, how many match
 * `step.match` (a regex source).
 */
async function messages(run, step = {}) {
    const bot = run.ctx.actor.bot
    if (step.watch === 'start') {
        run.messageWatch?.stop()
        const watch = { lines: [] }
        const onLine = message => watch.lines.push(String(message))
        bot.on('messagestr', onLine)
        bot.on('actionBar', onLine)
        watch.stop = () => {
            bot.removeListener('messagestr', onLine)
            bot.removeListener('actionBar', onLine)
        }
        run.messageWatch = watch
        return { watching: 'messages' }
    }
    const watch = run.messageWatch
    try {
        await bot.waitForTicks(step.ticks ?? 20)
    } finally {
        watch?.stop()
        delete run.messageWatch
    }
    const lines = watch?.lines ?? []
    const pattern = step.match ? new RegExp(step.match) : null
    return { lines: lines.slice(-8), count: lines.length, matching: pattern ? lines.filter(line => pattern.test(line)).length : null }
}

ACTIONS.messages = messages

/**
 * Item cooldowns the server sends the actor. With `watch: 'start'` it starts recording set_cooldown packets and returns
 * at once; the next call waits `ticks` (default 20), stops, and reports those for `step.item` (by cooldown group or item
 * id): `sent` how many, `cleared` how many set the cooldown to 0 ticks.
 */
async function cooldownWatch(run, step = {}) {
    const bot = run.ctx.actor.bot
    if (step.watch === 'start') {
        run.cooldownWatch?.stop()
        const watch = { packets: [] }
        const onCooldown = packet => watch.packets.push(packet)
        bot._client.on('set_cooldown', onCooldown)
        watch.stop = () => bot._client.removeListener('set_cooldown', onCooldown)
        run.cooldownWatch = watch
        return { watching: 'cooldowns' }
    }
    const watch = run.cooldownWatch
    try {
        await bot.waitForTicks(step.ticks ?? 20)
    } finally {
        watch?.stop()
        delete run.cooldownWatch
    }
    const name = String(step.item ?? '').replace(/^minecraft:/, '')
    const itemId = bot.registry?.itemsByName?.[name]?.id
    const matches = packet => String(packet?.cooldownGroup ?? '').replace(/^minecraft:/, '') === name
        || (itemId != null && Number(packet?.itemID ?? packet?.itemId) === itemId)
    const packets = (watch?.packets ?? []).filter(matches)
    return { sent: packets.length, cleared: packets.filter(packet => Number(packet?.cooldownTicks ?? 0) === 0).length }
}

ACTIONS.cooldownWatch = cooldownWatch
