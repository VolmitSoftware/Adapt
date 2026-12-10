// Cases moved off the blocked list; see ledger-item-unblock-call.mjs for the fixture verb. Do not import ledger-item-extra.mjs.
import {
    at, buildArena, check, click, finishSetup, giveVanilla, leftClickAir, op, probe, qaCall, record, recordControl,
    rightClickBlock, setBlock, setupPhase, summon, swapHands, ticks, untilEntity, withSneak,
} from './ledger-item-actions.mjs'
import { qaSetup, learnGolemancyNames } from './ledger-item-families.mjs'
import { lookUp } from './ledger-item-bespoke.mjs'
import { fixtureJson } from './fixture-json.mjs'

const GOLEM_ADAPTATIONS = ['animus_binding', 'node_weaving', 'frost_frame', 'copper_frame', 'iron_frame', 'bone_frame', 'runic_augments', 'masterwork', 'mending', 'guardian_core', 'gatherer_core', 'stasis', 'overseer']
const RUNIC_AUGMENTS = 'adapt:golem/runic_augments'
const MENDING = 'adapt:golem/mending'
const OVERSEER = 'adapt:golem/overseer'
const UNMAKER = 'adapt:crafting/upgrade/unmaker'
const CHARNEL = 'adapt:mutated/crafting/adapt/tragoul/third'

let snapshotSequence = 0

/** The actor's loaded bound golems as ProofGolems reports them (id, mode, location...). */
async function golems(env) {
    const token = `ugs${process.pid.toString(36)}${(++snapshotSequence).toString(36)}`
    const reply = await fixtureJson(env.context, `/adaptqa proof golem ${env.name} snapshot ${token}`, `PROOF ${token}`, 20000)
    return reply.golems ?? []
}

/** Learns an adaptation at its top level (the fixture reports maxLevel on the first learn). */
async function learnTop(env, id) {
    const first = await qaCall(env, 'learn', id, 1)
    const top = Number(first?.maxLevel ?? 1)
    const reply = first?.ok === true && top > 1 ? await qaCall(env, 'learn', id, top) : first
    check(env, reply?.ok === true && Number(reply.level) > 0, `${id} is learned`, { reply })
    return reply
}

/** Every Golemancy adaptation at 3 (some refuse until their parents are in; the owners a case needs are learned and checked after). */
async function learnGolemancy(env, owners = []) {
    await qaSetup(env, 'skill', 'golemancy', 30)
    await learnGolemancyNames(env, GOLEM_ADAPTATIONS, 3)
    for (const owner of owners) await learnTop(env, owner)
    // Binding and infusions charge experience levels.
    await op(env, `/xp set ${env.name} 60 levels`, /Set .* experience|Set experience/)
}

const countOf = (state, pattern) => (state.inventory ?? []).filter(entry => pattern.test(entry.id)).reduce((sum, entry) => sum + (entry.count ?? 0), 0)

/** Puts the first inventory stack matching `pattern` in the main hand (moving it into the hotbar first when needed). */
async function hold(env, pattern, hotbarIndex = 0) {
    let entry = (await probe(env)).inventory.find(item => pattern.test(item.id))
    check(env, Boolean(entry), `a ${pattern} stack is in the inventory`, { inventory: (await probe(env)).inventory.map(item => item.id) })
    if (entry.slot >= 9) {
        await click(env, entry.slot, hotbarIndex, 2)
        await ticks(env, 4)
        entry = (await probe(env)).inventory.find(item => pattern.test(item.id))
    }
    env.bot.setQuickBarSlot(entry.slot)
    await ticks(env, 4)
    return entry
}

/** An empty main hand: the first free hotbar slot. */
async function emptyHand(env) {
    const free = [0, 1, 2, 3, 4, 5, 6, 7, 8].find(index => !env.bot.inventory.slots[36 + index])
    check(env, free !== undefined, 'a free hotbar slot for an empty hand')
    env.bot.setQuickBarSlot(free)
    await ticks(env, 4)
}

async function sneakUse(env, entity, wait = 10) {
    await withSneak(env, true, async () => {
        await env.bot.lookAt(entity.position.offset(0, 0.9, 0), true)
        env.bot._client.write('use_entity', { target: entity.id, hand: 0, location: { x: 0, y: 0, z: 0 }, sneaking: true })
        await ticks(env, wait)
    })
}

/** Blank core handed to a fresh snow golem by its owner: the golem is bound to the actor. */
async function bindGolem(env, owners = []) {
    await learnGolemancy(env, owners)
    await qaSetup(env, 'give', 'golemancy:blank_core', 1)
    await summon(env, 'minecraft:snow_golem', 3, 0, 0, '{}')
    const golem = await untilEntity(env, entity => entity.name === 'snow_golem', 'snow golem visible')
    await hold(env, /^golemancy:blank_core(\/|$)/)
    await sneakUse(env, golem, 90)
    const bound = await golems(env)
    check(env, bound.length === 1, 'the binding ritual bound the snow golem to the actor', { golems: bound })
    return golem
}

/**
 * A golem that dies this session: bind a snow golem, stand at it and kill it; the owner-bound Shattered Core it drops lands at
 * the owner's feet and is picked up.
 */
async function shatter(env) {
    const golem = await bindGolem(env, [MENDING])
    await op(env, `/tp ${env.name} ${golem.position.x} ${golem.position.y} ${golem.position.z}`, /Teleported/)
    await ticks(env, 6)
    await op(env, `/kill @e[tag=${env.tag},type=minecraft:snow_golem]`, /Killed|No entity/)
    const core = /^golemancy:shattered_core(\/|$)/
    await env.context.waitUntil(async () => countOf(await probe(env), core) > 0, { label: 'the owner picks the Shattered Core up', timeoutMs: 8000 }).catch(() => {})
    const held = countOf(await probe(env), core)
    check(env, held === 1, 'the bound golem died and its owner holds its Shattered Core', { held, inventory: (await probe(env)).inventory.map(item => item.id) })
    await op(env, `/tp ${env.name} ${env.origin.x + 0.5} ${env.origin.y} ${env.origin.z + 0.5}`, /Teleported/)
    await ticks(env, 6)
}

// ---- Animus Plinth ----------------------------------------------------------------------------------------------------

const PEDESTALS = [[0, -2], [2, 0], [0, 2], [-2, 0]]

/**
 * Builds an Animus Plinth in the arena the way a player lays it: a lodestone with a chiseled copper pedestal two blocks out
 * on each side. Returns the center and pedestal positions.
 */
async function buildPlinth(env) {
    const PLINTH = env.notes.plinth
    const center = await setBlock(env, PLINTH.x, 0, PLINTH.z, 'minecraft:lodestone')
    const pedestals = []
    for (const [dx, dz] of PEDESTALS) pedestals.push(await setBlock(env, PLINTH.x + dx, 0, PLINTH.z + dz, 'minecraft:chiseled_copper'))
    return { center, pedestals }
}

/** Loads one held item onto a plinth block: sneak + right-click with it in the main hand. True when one left the hand. */
async function loadOnto(env, position, pattern) {
    await hold(env, pattern)
    const before = countOf(await probe(env), pattern)
    await withSneak(env, true, () => rightClickBlock(env, position))
    await ticks(env, 6)
    const after = countOf(await probe(env), pattern)
    record(env, `loaded ${pattern} onto the plinth`, { before, after, at: position })
    return after === before - 1
}

/**
 * The tier 1 Swiftness rune recipe on the plinth: a blank rune on the lodestone, sugar, sugar, feather, feather on the
 * pedestals (InfusionRecipe defaults). Every item goes on with the owner's sneak + right-click.
 */
async function loadSwiftness(env, plinth) {
    // A plinth slot keeps what an earlier run left on it; an empty-hand sneak + right-click hands it back first.
    await emptyHand(env)
    for (const position of [plinth.center, ...plinth.pedestals]) {
        await withSneak(env, true, () => rightClickBlock(env, position))
        await ticks(env, 4)
    }
    await op(env, `/clear ${env.name} minecraft:sugar`, /Removed|No items/).catch(() => {})
    await op(env, `/clear ${env.name} minecraft:feather`, /Removed|No items/).catch(() => {})
    await giveVanilla(env, 'sugar', 2)
    await giveVanilla(env, 'feather', 2)
    const loads = [await loadOnto(env, plinth.center, /^golemancy:blank_rune(\/|$)/)]
    const pedestalItems = [/^minecraft:sugar$/, /^minecraft:sugar$/, /^minecraft:feather$/, /^minecraft:feather$/]
    for (let index = 0; index < 4; index++) loads.push(await loadOnto(env, plinth.pedestals[index], pedestalItems[index]))
    check(env, loads.every(Boolean), 'the blank rune and the four pedestal items are loaded on the plinth', { loads })
}

/** Stands the actor on the lodestone, so the result the infusion pops above it lands in the inventory. */
async function standOnPlinth(env) {
    const center = at(env, env.notes.plinth.x, 0, env.notes.plinth.z)
    await op(env, `/tp ${env.name} ${center.x + 0.5} ${center.y + 1} ${center.z + 0.5}`, /Teleported/)
    await ticks(env, 10)
}

/** Right-click the lodestone under the actor with whatever the main hand holds, not sneaking. */
async function useLodestone(env) {
    await rightClickBlock(env, at(env, env.notes.plinth.x, 0, env.notes.plinth.z))
    await ticks(env, 4)
}

/** Back to the spot the case started from, so the next case's arena lands where this one's was cleared. */
async function returnHome(env) {
    await op(env, `/tp ${env.name} ${env.origin.x + 0.5} ${env.origin.y} ${env.origin.z + 0.5}`, /Teleported/).catch(() => {})
    await ticks(env, 4)
}

const SWIFTNESS_RUNE = /^golemancy:rune\/swiftness\/1$/

/** Waits out the tier 1 infusion (100 ticks) with margin; returns the Swiftness runes the actor then holds. */
async function infusionResult(env) {
    await env.context.waitUntil(async () => countOf(await probe(env), SWIFTNESS_RUNE) > 0, { label: 'the Swiftness rune reaches the inventory', timeoutMs: 15000 }).catch(() => {})
    return countOf(await probe(env), SWIFTNESS_RUNE)
}

/** Each plinth case lays its own plinth spot in the arena, so slots one case loaded never sit under another's. */
async function plinthSetup(env, spot) {
    env.notes.plinth = spot
    await buildArena(env)
    await learnGolemancy(env, [RUNIC_AUGMENTS])
    const plinth = await buildPlinth(env)
    await qaSetup(env, 'give', 'golemancy:blank_rune', 1)
    await qaSetup(env, 'give', 'golemancy:crook', 1)
    // Within reach of every pedestal.
    await standOnPlinth(env)
    return plinth
}

// ---- Compactor (a mutation that fires on sneak + swap hands) ----------------------------------------------------------

async function charnelSetup(env) {
    for (const skill of ['crafting', 'tragoul']) {
        await qaSetup(env, 'skill', skill, 30)
        await qaSetup(env, 'knowledge', skill, 500)
    }
    await qaSetup(env, 'power', 40)
    const mutated = await qaSetup(env, 'mutate', 'crafting', 'tragoul')
    record(env, 'crafting leads trag\'oul', { mutated })
    await learnTop(env, CHARNEL)
    // Once Crafting is mutated the Compactor is fused into Unmaker, which lends it its level (Charnel requires the Compactor).
    await learnTop(env, UNMAKER)
    return setBlock(env, 2, 0, 0, 'minecraft:crafting_table')
}

/** Sneak + swap hands aimed at the crafting table with the current main hand; the bones the gesture pressed. */
async function pressGesture(env, table) {
    await op(env, `/clear ${env.name} minecraft:bone`, /Removed|No items/).catch(() => {})
    await op(env, `/clear ${env.name} minecraft:bone_block`, /Removed|No items/).catch(() => {})
    await giveVanilla(env, 'bone', 6)
    await qaSetup(env, 'cooldowns')
    const before = countOf(await probe(env), /^minecraft:bone$/)
    await env.bot.lookAt(env.bot.entity.position.clone().set(table.x + 0.5, table.y + 0.5, table.z + 0.5), true)
    await ticks(env, 3)
    await withSneak(env, true, async () => {
        await swapHands(env)
        await ticks(env, 10)
    })
    const after = countOf(await probe(env), /^minecraft:bone$/)
    return before - after
}

export const CASES = Object.freeze({
    /** Blank Rune on the lodestone, the recipe on the pedestals, the crook starts it: the rune becomes Swiftness I. */
    async 'rune_infuse'(env) {
        try {
            await setupPhase(env, async () => {
                const plinth = await plinthSetup(env, { x: 4, z: 3 })
                await loadSwiftness(env, plinth)
                env.notes.owners = [RUNIC_AUGMENTS]
                await hold(env, /^golemancy:crook(\/|$)/)
            })
            await finishSetup(env)
            const before = countOf(await probe(env), SWIFTNESS_RUNE)
            await useLodestone(env)
            const after = await infusionResult(env)
            check(env, before === 0 && after === 1, 'the infusion turns the loaded blank rune into a tier 1 Swiftness rune', { before, after })
        } finally {
            await returnHome(env)
        }
    },

    /** The crook used on the lodestone of a loaded plinth starts the infusion; the same use with a bare hand starts nothing. */
    async 'crook_plinth'(env) {
        try {
            await setupPhase(env, async () => {
                const plinth = await plinthSetup(env, { x: 4, z: -3 })
                await loadSwiftness(env, plinth)
            })
            await finishSetup(env)
            await emptyHand(env)
            await useLodestone(env)
            await ticks(env, 160)
            const bare = countOf(await probe(env), SWIFTNESS_RUNE)
            record(env, 'bare-hand use at the lodestone, after the full infusion time', { runes: bare })
            await hold(env, /^golemancy:crook(\/|$)/)
            await useLodestone(env)
            const crook = await infusionResult(env)
            recordControl(env, { measure: 'Swiftness runes after a use at the loaded lodestone', positive: crook, negative: bare, kind: 'in-case bare hand' })
            check(env, bare === 0 && crook === 1, 'the crook starts the infusion, a bare-hand use does not', { bare, crook })
        } finally {
            await returnHome(env)
        }
    },

    /** A golem that died this session drops its Shattered Core; sneak + right-click a fresh snow golem with it rebuilds the golem. */
    async 'shc_rebuild'(env) {
        let body
        await setupPhase(env, async () => {
            await buildArena(env)
            await shatter(env)
            env.notes.owners = [MENDING]
            const left = await golems(env)
            check(env, left.length === 0, 'no bound golem is loaded once the old one shattered', { golems: left })
            await summon(env, 'minecraft:snow_golem', 2, 0, 0, '{}')
            body = await untilEntity(env, entity => entity.name === 'snow_golem', 'fresh snow golem body visible')
            await hold(env, /^golemancy:shattered_core(\/|$)/)
        })
        await finishSetup(env)
        const cores = countOf(await probe(env), /^golemancy:shattered_core(\/|$)/)
        await sneakUse(env, body, 20)
        const after = countOf(await probe(env), /^golemancy:shattered_core(\/|$)/)
        const bound = await golems(env)
        check(env, cores === 1 && after === 0 && bound.length === 1, 'the Shattered Core is spent and the fresh body is the bound golem again', { cores, after, golems: bound })
    },

    /** Crook left-click in the air: sneaking cycles the Overseer signal, standing sends it, and the bound golem takes its mode. */
    async 'crook_left_air'(env) {
        let start
        await setupPhase(env, async () => {
            await buildArena(env)
            await bindGolem(env, [OVERSEER])
            await qaSetup(env, 'give', 'golemancy:crook', 1)
            env.notes.owners = [OVERSEER]
            await hold(env, /^golemancy:crook(\/|$)/)
            await ticks(env, 30)
            start = (await golems(env))[0]?.mode ?? null
        })
        await finishSetup(env)
        await lookUp(env)
        // FOLLOW is the stored signal of a fresh owner; one cycle reaches HOLD (stay), two reach HOME.
        const cycles = start === 'stay' ? 2 : 1
        const expected = cycles === 2 ? 'home' : 'stay'
        for (let index = 0; index < cycles; index++) {
            await withSneak(env, true, () => leftClickAir(env))
            await ticks(env, 6)
        }
        await leftClickAir(env)
        await ticks(env, 20)
        const mode = (await golems(env))[0]?.mode ?? null
        check(env, mode === expected && mode !== start, 'the cycled signal, sent with the crook, sets the bound golem\'s mode', { start, cycles, expected, mode })
    },

    /**
     * The crook claims sneak and swap hands (GolemItems ITEM.claimsGestures): Charnel Compactor, a mutation on sneak + swap at
     * a crafting table, presses bones with a bare hand and must not while the crook is held.
     */
    async 'gl_gestures'(env) {
        let table
        await setupPhase(env, async () => {
            await buildArena(env)
            table = await charnelSetup(env)
            await qaSetup(env, 'give', 'golemancy:crook', 1)
        })
        await finishSetup(env)
        await hold(env, /^golemancy:crook(\/|$)/)
        const crook = await pressGesture(env, table)
        await emptyHand(env)
        const bare = await pressGesture(env, table)
        recordControl(env, { measure: 'bones Charnel Compactor pressed on one sneak + swap at the table', positive: bare, negative: crook, kind: 'in-case bare hand' })
        check(env, bare > 0, 'with a bare hand the sneak + swap fires Charnel Compactor', { bare })
        check(env, crook === 0, 'with the crook held the sneak + swap is claimed: Charnel Compactor presses nothing', { crook, bare })
    },
})
