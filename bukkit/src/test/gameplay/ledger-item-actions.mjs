import { isDeepStrictEqual } from 'node:util'
import { holdWindowsUntilFilled, resynchronizeInventory, traceWindowPackets } from './client-reset.mjs'
import { botReplaced } from './ledger-isolation.mjs'
import { BLOCK_REACH, ENTITY_REACH, aim, blockerOnLine, clickLog, eyePosition, faceCentre, pick, standingSpot } from './vanilla-clicks.mjs'

// ---------------------------------------------------------------------------------------------------------------------
// Pure helpers (unit tested in ledger-cases-items.test.mjs)
// ---------------------------------------------------------------------------------------------------------------------

const FURNACE = { inputs: [0, 1], results: [2], inventoryStart: 3 }

/** Window type (mineflayer name without namespace) -> container slot layout. Player inventory starts at inventoryStart. */
export const CONTAINER_SLOTS = Object.freeze({
    furnace: FURNACE,
    blast_furnace: FURNACE,
    smoker: FURNACE,
    brewing_stand: { inputs: [0, 1, 2, 3, 4], results: [], inventoryStart: 5 },
    enchantment: { inputs: [0, 1], results: [], inventoryStart: 2 },
    anvil: { inputs: [0, 1], results: [2], inventoryStart: 3 },
    grindstone: { inputs: [0, 1], results: [2], inventoryStart: 3 },
    smithing: { inputs: [0, 1, 2], results: [3], inventoryStart: 4 },
    stonecutter: { inputs: [0], results: [1], inventoryStart: 2 },
    loom: { inputs: [0, 1, 2], results: [3], inventoryStart: 4 },
    cartography_table: { inputs: [0, 1], results: [2], inventoryStart: 3 },
    crafting: { inputs: [1, 2, 3, 4, 5, 6, 7, 8, 9], results: [0], inventoryStart: 10 },
    crafter: { inputs: [0, 1, 2, 3, 4, 5, 6, 7, 8], results: [45], inventoryStart: 9 },
    merchant: { inputs: [0, 1], results: [2], inventoryStart: 3 },
    hopper: { inputs: [0, 1, 2, 3, 4], results: [], inventoryStart: 5 },
    generic_9x3: { inputs: Array.from({ length: 27 }, (_, index) => index), results: [], inventoryStart: 27 },
    generic_3x3: { inputs: [0, 1, 2, 3, 4, 5, 6, 7, 8], results: [], inventoryStart: 9 },
})

const WINDOW_ALIASES = { crafter_3x3: 'crafter', cartography: 'cartography_table', dispenser: 'generic_3x3', dropper: 'generic_3x3', chest: 'generic_9x3' }

export function windowKind(type) {
    const bare = String(type ?? '').replace(/^minecraft:/, '')
    return WINDOW_ALIASES[bare] ?? bare
}

export function slotMap(type) {
    const map = CONTAINER_SLOTS[windowKind(type)]
    if (!map) throw new Error(`No slot map for window type ${type}`)
    return map
}

/** Every slot of a window a stack can be moved into: container slots plus nothing from the player inventory. */
export function containerSlots(type) {
    const map = slotMap(type)
    return [...map.inputs, ...map.results].sort((a, b) => a - b)
}

/** Interaction part of a ledger id: items may carry '#slots' style suffixes, the interaction is always the last segment. */
export function interactionOf(id) {
    return id.slice(id.lastIndexOf('#') + 1)
}

/** Ledger item patterns ("golemancy:core/<a|b>", "whetstone[/x|y]", "x (frost|copper)", "a|b|c") -> one concrete give target. */
export function concreteItem(pattern) {
    let id = String(pattern)
    let variant
    const backpack = id.match(/^(adapt:backpack)#(slots|bundle)$/)
    if (backpack) return { id: 'adapt:crafting/backpack', variant: backpack[2], family: 'backpack' }
    const dormant = id.match(/^(.+?) \(([^)]+)\)$/)
    if (dormant) { id = dormant[1]; variant = dormant[2].split('|')[0] }
    id = id.replace(/\[[^\]]*\]$/, '')
    id = id.replace(/<([^>]+)>/g, (_, group) => (/^\d+-\d+$/.test(group) ? group.split('-')[0] : group.split('|')[0]))
    const legacy = id.match(/^(adapt:chalk\/)([^|]+)\|/)
    if (legacy) id = legacy[1] + legacy[2]
    id = id.replace(/\|.*$/, '')
    return { id, variant, family: null }
}

const UNGIVABLE = new Set(['golemancy:dormant_golem', 'golemancy:shattered_core', 'adapt:mixed_splash', 'adapt:chalk/straightedge', 'adapt:crafting/tool/prefab_crate'])

/**
 * Where a ledger item comes from: the /adapt give catalog name (null when no give path exists) and the give variant.
 * The catalog name is the `/adapt give` token in the item's obtain text; golemancy ids give as themselves.
 */
export function giveTarget(pattern, obtain = '') {
    const concrete = concreteItem(pattern)
    if (concrete.family === 'backpack') return { give: 'crafting/backpack', variant: null, mode: concrete.variant }
    if (UNGIVABLE.has(concrete.id)) return { give: null, variant: null }
    if (concrete.id.startsWith('golemancy:')) return { give: concrete.id, variant: null }
    if (concrete.id === 'adapt:architect/elevator') return { give: 'architect/elevator', variant: null }
    const match = String(obtain).match(/adapt give ([A-Za-z0-9_/]+)/)
    if (!match) return { give: null, variant: null }
    let give = match[1]
    if (/experience_orb\/$|knowledge_orb\/$/.test(give)) give += 'pickaxe'
    const variant = /whetstone/.test(concrete.id) ? 'keen' : null
    return { give, variant }
}

const NBT_TYPES = new Set(['compound', 'string', 'list', 'int', 'long', 'short', 'byte', 'float', 'double', 'intArray', 'longArray', 'byteArray', 'end'])

export function leafStrings(value, out = []) {
    if (typeof value === 'string') { if (!NBT_TYPES.has(value)) out.push(value) }
    else if (Array.isArray(value)) value.forEach(entry => leafStrings(entry, out))
    else if (value && typeof value === 'object') {
        for (const [key, entry] of Object.entries(value)) {
            if (typeof key === 'string' && /[a-z]/i.test(key) && key !== 'type' && key !== 'value') out.push(key)
            leafStrings(entry, out)
        }
    }
    return out
}

function customData(item) {
    if (!item) return null
    const components = item.components ?? item.nbt?.value?.components?.value
    if (Array.isArray(components)) return components.find(component => component.type === 'custom_data')?.data ?? null
    if (components && typeof components === 'object') return components.custom_data ?? components['minecraft:custom_data'] ?? null
    return null
}

function keysOf(value) {
    if (!value || typeof value !== 'object') return []
    const inner = value.value && typeof value.value === 'object' && !Array.isArray(value.value) ? value.value : value
    return Object.keys(inner).filter(key => key !== 'type').sort()
}

/** Identity of a mineflayer item: base material plus the custom_data keys, which survive state changes of the same item. */
export function botItemSig(item) {
    if (!item) return null
    return `${item.name}|${JSON.stringify(keysOf(customData(item)))}`
}

/** Full state of a mineflayer item (custom_data content); changes whenever the item rewrites its own data. */
export function botItemState(item) {
    if (!item) return null
    return `${item.name}|${JSON.stringify(customData(item))}`
}

/**
 * An item spec describes the custom item under test: material (base item), custom (Adapt id from the probe) and sig/markers
 * (mineflayer-side identity learned right after the give).
 */
export function itemSpec(partial = {}) {
    return { material: null, probeId: null, isCustom: true, name: null, sig: null, markers: [], ...partial }
}

export function matchesProbe(spec, entry) {
    if (!entry || !spec.probeId) return false
    return entry.id === spec.probeId && Boolean(entry.custom) === spec.isCustom && (spec.isCustom || (entry.name ?? null) === (spec.name ?? null))
}

export function matchesBot(spec, item) {
    if (!item || item.name !== spec.material) return false
    return spec.sig === null || spec.sig === undefined ? true : botItemSig(item) === spec.sig
}

export function countProbe(spec, probe) {
    const inventory = (probe?.inventory ?? []).filter(entry => matchesProbe(spec, entry)).reduce((sum, entry) => sum + (entry.count ?? 0), 0)
    const cursor = matchesProbe(spec, probe?.cursor) ? (probe.cursor.count ?? 0) : 0
    return { inventory, cursor }
}

export function countWindowContainer(spec, window) {
    if (!window?.slots) return 0
    const stop = window.inventoryStart ?? 0
    let sum = 0
    for (let index = 0; index < stop; index++) if (matchesBot(spec, window.slots[index])) sum += window.slots[index].count
    return sum
}

/** prismarine-chat cuts a chat message at this many characters; a reply that long lost its tail. */
export const CHAT_MESSAGE_LIMIT = 4096

/**
 * Entries of an SNBT item list as printed by /data get ... Items: [{Slot: 0b, id: "minecraft:x", count: 2, ...}]. A reply cut at
 * the chat cap throws instead of counting only the entries before the cut.
 */
export function parseSnbtItems(text) {
    const entries = []
    const source = String(text ?? '')
    const cut = source.split('\n').find(line => line.length >= CHAT_MESSAGE_LIMIT)
    if (cut !== undefined) throw new Error(`item data reply cut at the ${CHAT_MESSAGE_LIMIT}-character chat cap: ${cut.slice(0, 80)}`)
    const starts = /\{\s*(?:Slot:|id:)/g
    let match
    while ((match = starts.exec(source))) {
        let depth = 0
        let quote = null
        let end = -1
        for (let index = match.index; index < source.length; index++) {
            const char = source[index]
            if (quote) {
                if (char === '\\') index++
                else if (char === quote) quote = null
            } else if (char === '"' || char === "'") quote = char
            else if (char === '{') depth++
            else if (char === '}' && --depth === 0) { end = index; break }
        }
        if (end < 0) throw new Error(`item data reply ends inside an entry: ${source.slice(match.index, match.index + 80)}`)
        const raw = source.slice(match.index, end + 1)
        const slot = raw.match(/Slot:\s*(-?\d+)b/)
        const id = raw.match(/\bid:\s*"([^"]+)"/)
        const count = raw.match(/\b(?:count|Count):\s*(\d+)/)
        if (id) entries.push({ slot: slot ? Number(slot[1]) : null, id: id[1], count: count ? Number(count[1]) : 1, raw })
        starts.lastIndex = end + 1
    }
    return entries
}

export function snbtMatches(spec, entry) {
    if (entry.id.replace(/^minecraft:/, '') !== spec.material) return false
    return (spec.markers ?? []).every(marker => entry.raw.includes(marker))
}

export function countSnbt(spec, text) {
    return parseSnbtItems(text).filter(entry => snbtMatches(spec, entry)).reduce((sum, entry) => sum + entry.count, 0)
}

export function countByMaterial(material, text) {
    return parseSnbtItems(text).filter(entry => entry.id.replace(/^minecraft:/, '') === material).reduce((sum, entry) => sum + entry.count, 0)
}

export const LOCATIONS = ['inventory', 'cursor', 'window', 'containers', 'ground']

/** A location tally {inventory,cursor,window,containers:{label:n},ground} -> total of the custom item everywhere. */
export function tallyTotal(tally) {
    const containers = Object.values(tally.containers ?? {}).reduce((sum, count) => sum + count, 0)
    return (tally.inventory ?? 0) + (tally.cursor ?? 0) + (tally.window ?? 0) + (tally.ground ?? 0) + containers
}

/**
 * Conservation arithmetic. expectedDelta is the designed change in the grand total (0 for a guard that must deny, -1 for one
 * consumed use). forbidden lists locations that must stay empty (for example the inside of a furnace the item must never enter).
 */
export function conservation(before, after, { expectedDelta = 0, forbidden = [] } = {}) {
    const beforeTotal = tallyTotal(before)
    const afterTotal = tallyTotal(after)
    const expectedTotal = beforeTotal + expectedDelta
    const violations = []
    let forbiddenHeld = 0
    if (afterTotal !== expectedTotal) violations.push(`total ${afterTotal} != expected ${expectedTotal} (${afterTotal > expectedTotal ? 'duplicated' : 'lost'} ${Math.abs(afterTotal - expectedTotal)})`)
    for (const location of forbidden) {
        const held = location === 'containers' ? tallyTotal({ containers: after.containers }) : location.startsWith('containers.') ? (after.containers?.[location.slice(11)] ?? 0) : (after[location] ?? 0)
        if (held > 0) violations.push(`${held} in forbidden location ${location}`)
        forbiddenHeld += held
    }
    return { ok: violations.length === 0, beforeTotal, afterTotal, expectedTotal, forbiddenHeld, violations }
}

export function parseExecuteCount(text) {
    const match = String(text ?? '').match(/\bcount:\s*(\d+)/i)
    if (match) return Number(match[1])
    if (/Test passed/i.test(text)) return 1
    return 0
}

/** Find vanilla recipes (mineflayer registry shape) that consume a material; returns [{result, grid, shaped}]. */
export function recipesUsing(registry, material) {
    const id = registry.itemsByName?.[material]?.id
    if (id === undefined) return []
    const found = []
    for (const [resultId, recipes] of Object.entries(registry.recipes ?? {})) {
        for (const recipe of recipes) {
            const grid = recipe.inShape ? recipe.inShape.flat() : recipe.ingredients ?? []
            if (!grid.some(cell => (cell && typeof cell === 'object' ? cell.id : cell) === id)) continue
            found.push({ result: registry.items?.[resultId]?.name ?? String(resultId), shaped: Boolean(recipe.inShape), recipe, resultCount: recipe.result?.count ?? 1 })
        }
    }
    return found
}

// ---------------------------------------------------------------------------------------------------------------------
// Environment
// ---------------------------------------------------------------------------------------------------------------------

export class Blocked extends Error {}
export class ProofFailure extends Error {
    constructor(message, evidence, { setup = false, label = message } = {}) { super(message); this.evidence = evidence; this.setup = setup; this.label = label }
}

/**
 * Runs the preparation of a case. Checks that fail inside it are setup failures, and when the outermost preparation ends the
 * control hook (unlearn or learn the owner, depending on the control kind) runs, so a control reaches the same assertion.
 */
export async function setupPhase(env, body) {
    env.setupDepth = (env.setupDepth ?? 0) + 1
    try {
        return await body()
    } finally {
        env.setupDepth -= 1
    }
}

export async function finishSetup(env) {
    if ((env.setupDepth ?? 0) > 0) return
    env.setupDone = true
    if (env.onSetupEnd) await env.onSetupEnd(env)
}

const sleep = ms => new Promise(resolve => setTimeout(resolve, ms))

/** The qa client takes the ordinary player name; every call funnels through here so the signature lives in one place. */
export async function qaCall(env, method, ...args) {
    const fn = env.qa?.[method]
    if (typeof fn !== 'function') throw new Error(`ledger-qa client has no ${method}()`)
    return fn.call(env.qa, env.name, ...args)
}

export async function createEnv(ctx, entry, resolved) {
    const bot = ctx.actor.bot
    const env = {
        ctx, entry, bot, context: ctx.context, qa: ctx.qa, name: bot.username,
        opponent: ctx.opponent ?? null,
        item: itemSpec({ id: resolved.id, variant: resolved.variant, family: resolved.family, give: resolved.give, giveVariant: resolved.giveVariant, mode: resolved.mode }),
        steps: [], notes: {}, spawned: [], messages: [], actionBar: [],
        tag: `adaptproof_${Date.now().toString(36)}`,
        origin: null, arena: [],
    }
    env.onSpawn = entity => {
        const origin = env.bot.entity?.position
        if (origin && entity.position && entity.position.distanceTo(origin) > 40) return
        env.spawned.push({ at: Date.now(), type: entity.name ?? entity.type, id: entity.id, position: entity.position?.toString?.() })
    }
    env.onMessage = message => { env.messages.push(String(message)) }
    env.onActionBar = message => { env.actionBar.push(String(message)) }
    attach(env)
    const origin = bot.entity.position
    env.origin = { x: Math.floor(origin.x), y: Math.floor(origin.y), z: Math.floor(origin.z) }
    return env
}

function attach(env) {
    env.releaseWindows = holdWindowsUntilFilled(env.bot)
    env.trace = traceWindowPackets(env.bot, 96)
    env.bot.on('entitySpawn', env.onSpawn)
    env.bot.on('messagestr', env.onMessage)
    env.bot.on('actionBar', env.onActionBar)
}

function detach(env) {
    env.bot.off('entitySpawn', env.onSpawn)
    env.bot.off('messagestr', env.onMessage)
    env.bot.off('actionBar', env.onActionBar)
    env.trace?.stop()
    env.releaseWindows?.()
}

/**
 * Planned logout and relogin through the scenario's own reconnect (the actor context's reconnectAfter returns the replacement
 * context). The shared actor object keeps pointing at the live bot so later cases still find it.
 */
export async function relog(env) {
    const actor = env.ctx.actor
    if (typeof actor.reconnectAfter !== 'function') block(env, 'actor context has no reconnectAfter')
    const old = env.bot
    detach(env)
    const replacement = await actor.reconnectAfter(() => old.quit('proof relog'), { timeoutMs: 30000 })
    actor.bot = replacement.bot
    // Isolation marks and restores taken for the old bot follow it to the new client.
    botReplaced(old, replacement.bot)
    // The old context's reconnect is bound to the bot that just quit; the next relog must go through the replacement's.
    actor.reconnectAfter = replacement.reconnectAfter
    env.bot = replacement.bot
    env.ctx.actor = actor
    attach(env)
    await env.context.waitUntil(() => env.bot.entity && env.bot.inventory, { label: 'relogged actor ready', timeoutMs: 15000 })
    await ticks(env, 30)
}

export async function disposeEnv(env) {
    detach(env)
    try { if (env.bot.currentWindow) env.bot.closeWindow(env.bot.currentWindow) } catch { /* window already gone */ }
    try { await clearArena(env) } catch { /* server may be shutting down */ }
}

/** Record a step with its numbers; every assertion goes through check so a failure carries the whole trail. */
export function record(env, label, data = {}) {
    env.steps.push({ label, ...data })
}
const observed = value => value !== undefined && value !== null && !(value instanceof Error)

/**
 * The negative control in the contract shape: one named measure read on the positive run and on the control run. differs holds only
 * when the control run's setup completed, both values were observed, and they are not deep-equal.
 */
export function controlOf({ measure, positive, negative, setupOk = true, differs: _claimed, ...detail }) {
    const valid = setupOk === true && observed(positive) && observed(negative)
    return { ran: true, setupOk: setupOk === true, measure, positive, negative, differs: valid && !isDeepStrictEqual(positive, negative), ...detail }
}

/** Records the negative control that ran inside this case (see controlOf). */
export function recordControl(env, control) {
    env.control = controlOf(control)
    record(env, 'negative control', env.control)
    return env.control
}

/** The value an asserted step measured: total change and forbidden-location count for a conservation step, otherwise whether it held. */
export function stepValue(step) {
    if (step.before && step.after) return { totalDelta: tallyTotal(step.after) - tallyTotal(step.before), forbiddenHeld: step.forbiddenHeld ?? 0 }
    return { holds: step.ok === true }
}

/**
 * Control of a rerun of the whole case body (vanilla stand-in, unlearned or learned twin). The measure is the asserted step where
 * the twin failed, or the real run's last asserted step when the twin failed nowhere; both values come from that same step of each
 * run. setupOk here only says the twin reached an assertion the real run also passed; the caller ands it with the twin's own setup
 * phase (a check failing inside setupPhase is a setup failure). A twin that threw before any assertion or was blocked has setupOk
 * false. twinIsPositive (learned twin of an absence case) makes the rerun the positive side.
 */
export function twinControl(mainSteps, twinSteps, { blocked = null, error = null, twinIsPositive = false } = {}) {
    const asserted = steps => steps.filter(step => 'ok' in step)
    const main = asserted(mainSteps)
    const twin = asserted(twinSteps)
    const last = main.at(-1)
    const failedAt = twin.find(step => step.ok === false)
    const target = failedAt ?? (error || blocked ? null : twin.findLast(step => step.label === last?.label))
    const mainStep = target ? main.findLast(step => step.label === target.label) : undefined
    const setupOk = !blocked && Boolean(target) && Boolean(mainStep)
    const mainValue = mainStep ? stepValue(mainStep) : null
    const twinValue = target ? stepValue(target) : null
    return controlOf({ measure: target?.label ?? last?.label ?? null, positive: twinIsPositive ? twinValue : mainValue,
        negative: twinIsPositive ? mainValue : twinValue, setupOk, ...(blocked ? { blocked } : {}), ...(error && !failedAt ? { setupError: error } : {}) })
}

export function check(env, condition, label, data = {}) {
    record(env, label, { ...data, ok: Boolean(condition) })
    if (!condition) throw new ProofFailure(label, evidenceOf(env), { setup: (env.setupDepth ?? 0) > 0, label })
}

export function evidenceOf(env) {
    return {
        item: { ...env.item },
        steps: env.steps,
        spawned: env.spawned.slice(-24),
        actionBar: env.actionBar.slice(-8),
        windowTrace: env.trace?.entries?.slice(-32) ?? [],
        serverErrors: env.ctx.errorsSince?.() ?? [],
    }
}

export function block(env, reason) {
    throw new Blocked(reason)
}

// ---------------------------------------------------------------------------------------------------------------------
// Commands and arena
// ---------------------------------------------------------------------------------------------------------------------

export function at(env, dx, dy, dz) {
    return { x: env.origin.x + dx, y: env.origin.y + dy, z: env.origin.z + dz }
}

const key = position => `${position.x} ${position.y} ${position.z}`

/** Run an op command and return every chat line the operator saw while it ran. */
export async function op(env, command, expected = /./, timeoutMs = 5000) {
    const lines = []
    const listener = message => lines.push(String(message))
    env.context.bot.on('messagestr', listener)
    try {
        await env.context.command(command, expected, timeoutMs)
    } finally {
        env.context.bot.off('messagestr', listener)
    }
    return lines.join('\n')
}

export async function execAtActor(env, run, expected = /./) {
    return op(env, `/execute at ${env.name} run ${run}`, expected)
}

export async function setBlock(env, dx, dy, dz, state) {
    const position = at(env, dx, dy, dz)
    // Setting the block already there sends no chat reply.
    await op(env, `/execute at ${env.name} run setblock ${key(position)} ${state}`, /Changed the block|Could not set|setblock/, 1500).catch(error => {
        if (!/Timed out waiting for messagestr/.test(error.message)) throw error
    })
    env.arena.push(position)
    return position
}

export async function fill(env, from, to, state) {
    // A fill that changes nothing sends no chat reply; the timeout then means the area already matched.
    await op(env, `/execute at ${env.name} run fill ${key(at(env, ...from))} ${key(at(env, ...to))} ${state}`, /Successfully filled|No blocks|Could not|fill/, 1500).catch(error => {
        if (!/Timed out waiting for messagestr/.test(error.message)) throw error
    })
}

export async function summon(env, type, dx, dy, dz, nbt = '') {
    const position = at(env, dx, dy, dz)
    const tagged = nbt ? nbt.replace(/^\{/, `{Tags:["${env.tag}"],`) : `{Tags:["${env.tag}"]}`
    const command = `/summon ${type.replace(/^minecraft:/, '')} ${position.x + 0.5} ${position.y} ${position.z + 0.5} ${tagged}`
    if (command.length > 250) throw new Error(`summon command is ${command.length} characters, over the 256 chat limit`)
    const reply = await op(env, command, /Summoned|Unable|summon|Could not/i)
    if (!/Summoned/i.test(reply)) throw new Error(`summon refused: ${reply}`)
    return position
}

export async function killTagged(env) {
    await op(env, `/kill @e[tag=${env.tag}]`, /Killed|No entity|No entities/)
}

/** Flat stone platform under the actor and clear air around it so blocks and entities of one case never leak into the next. */
export async function buildArena(env) {
    await fill(env, [-1, -1, -6], [9, -1, 6], 'minecraft:stone')
    await fill(env, [-1, 0, -6], [9, 4, 6], 'minecraft:air')
    await op(env, `/kill @e[type=minecraft:item,distance=..20]`, /Killed|No entity|No entities/).catch(() => {})
}

export async function clearArena(env) {
    await killTagged(env)
    await fill(env, [-1, 0, -6], [9, 4, 6], 'minecraft:air')
    await op(env, `/kill @e[type=minecraft:item,distance=..20]`, /Killed|No entity|No entities/).catch(() => {})
}

export async function untilBlock(env, position, name, timeoutMs = 5000) {
    await env.context.waitUntil(() => {
        const found = env.bot.blockAt(env.bot.entity.position.clone().set(position.x, position.y, position.z))
        return found && (name instanceof RegExp ? name.test(found.name) : found.name === name)
    }, { label: `block ${name} at ${key(position)} visible to the client`, timeoutMs })
    return env.bot.blockAt(env.bot.entity.position.clone().set(position.x, position.y, position.z))
}

export function blockAtPosition(env, position) {
    return env.bot.blockAt(env.bot.entity.position.clone().set(position.x, position.y, position.z))
}

export async function dataGetBlock(env, position, path = '') {
    return op(env, `/data get block ${key(position)} ${path}`.trim(), /has the following|Found no elements|doesn't contain|isn't a block entity|not a block entity/)
}

export async function dataGetEntity(env, selector, path = '') {
    return op(env, `/data get entity ${selector} ${path}`.trim(), /has the following|Found no elements|No entity|doesn't contain/)
}

/**
 * The item list at `path` of a block container, read one entry per command: a whole list of Adapt items runs past the chat cap
 * (each is about 1,300 characters of SNBT), and one entry stays under it. The entries come back as one text for parseSnbtItems.
 */
export async function dataGetBlockItems(env, position, path = 'Items') {
    const counted = await op(env, `/execute if data block ${key(position)} ${path}[]`, /Test passed|Test failed/)
    const entries = []
    for (let index = 0; index < parseExecuteCount(counted); index++) {
        entries.push(await op(env, `/data get block ${key(position)} ${path}[${index}]`, /has the following|Found no elements/))
    }
    return entries.join('\n')
}

export async function entityCount(env, selector) {
    const text = await op(env, `/execute if entity ${selector}`, /Test passed|Test failed/)
    return parseExecuteCount(text)
}

// ---------------------------------------------------------------------------------------------------------------------
// Item handling and snapshots
// ---------------------------------------------------------------------------------------------------------------------

export async function probe(env, player = env.name) {
    return env.qa.probe(player)
}

/** Backpack mode as stored on the item (custom_data JSON or lore). */
export function backpackMode(item) {
    const text = JSON.stringify(item?.components ?? item?.nbt ?? '')
    const found = text.match(/"?mode"?\W{1,6}(SLOTS|BUNDLE)/i)
    return found ? found[1].toUpperCase() : null
}

/** Give the custom item and learn its probe id, material and mineflayer identity from the stack that actually arrived. */
export async function giveItem(env, amount = 1, variant = env.item.variant) {
    if (!env.item.give) {
        if (!env.obtain) block(env, `no /adapt give path produces ${env.item.id}`)
        return env.obtain(env, amount)
    }
    const extra = env.item.giveVariant ? env.item.giveVariant : variant && env.item.family !== 'backpack' && !env.item.give.endsWith(`/${variant}`) ? variant : null
    const reply = await qaCall(env, 'give', env.item.give, amount, ...(extra ? [extra] : []))
    env.notes.giveReply = reply
    if (!reply?.ok) throw new Error(`give ${env.item.give} refused: ${JSON.stringify(reply)}`)
    const slot = (reply.slots ?? []).find(entry => entry.custom) ?? (reply.slots ?? [])[0]
    if (!slot && env.item.probeId && reply.given > 0) {
        record(env, `give ${env.item.give} x${amount} merged into an existing stack`, { given: reply.given })
        await ticks(env, 6)
        return null
    }
    if (!slot) throw new Error(`give ${env.item.give} x${amount} changed no slot; reply ${JSON.stringify(reply)}`)
    env.item.probeId = slot.id
    env.item.isCustom = Boolean(slot.custom)
    env.item.material = String(slot.material).replace(/^minecraft:/, '')
    env.item.name = slot.name ?? null
    await env.context.waitUntil(() => env.bot.inventory.items().some(item => item.name === env.item.material), { label: `client sees ${env.item.material}`, timeoutMs: 5000 })
    const candidates = env.bot.inventory.items().filter(item => item.name === env.item.material)
    const held = candidates.find(item => customData(item)) ?? candidates[0]
    env.item.sig = botItemSig(held)
    const data = customData(held)
    env.item.markers = data ? leafStrings(data).filter(text => text.length > 2 && !/[{}"]/.test(text)).slice(0, 3) : []
    record(env, `give ${env.item.give} x${amount}`, { probeId: env.item.probeId, material: env.item.material, markers: env.item.markers, slots: reply.slots?.length })
    if (env.item.family === 'backpack' && env.item.mode && backpackMode(held) && backpackMode(held) !== env.item.mode.toUpperCase()) await cycleBackpackMode(env)
    return slot
}

/** Crafting a lone empty backpack toggles SLOTS and BUNDLE; every given backpack not yet in the wanted mode is toggled. */
export async function cycleBackpackMode(env) {
    // The toggle recipe works only for a player with Backpacks; an unlearned case forgets it again afterwards.
    const skill = await qaCall(env, 'skill', 'crafting', 30)
    check(env, skill?.ok === true, 'setup: qa skill crafting 30 is accepted', { reply: skill })
    const learned = await qaCall(env, 'learn', 'adapt:crafting/backpacks', 3)
    check(env, learned?.ok === true, 'setup: qa learn adapt:crafting/backpacks 3 is accepted', { reply: learned })
    const wanted = env.item.mode.toUpperCase()
    const unconverted = item => item?.name === env.item.material && backpackMode(item) !== null && backpackMode(item) !== wanted
    const table = await setBlock(env, 2, 0, -2, 'minecraft:crafting_table')
    const window = await openBlockWindow(env, table, /crafting/)
    const pending = () => {
        for (let slot = window.inventoryStart; slot < window.inventoryEnd; slot++) if (unconverted(window.slots[slot])) return slot
        return -1
    }
    let toggled = 0
    // Each toggle converts one backpack, so the bound only guards against a craft that leaves the backpack unchanged.
    for (let from = pending(); from >= 0 && toggled < window.inventoryEnd - window.inventoryStart; from = pending()) {
        const hotbarIndex = from - (window.inventoryEnd - 9)
        const placed = hotbarIndex >= 0 ? await numberKey(env, 1, hotbarIndex) : await click(env, from, 0, 0).then(() => click(env, 1, 0, 0))
        await ticks(env, 10)
        check(env, Boolean(window.slots[0]), 'crafting the lone backpack offers the other mode', { placed, from, grid: window.slots.slice(1, 10).map(item => item ? `${item.name}x${item.count}` : null), result: window.slots[0]?.name ?? null })
        await shiftClick(env, 0)
        await ticks(env, 6)
        toggled++
    }
    await closeWindow(env)
    const backpacks = env.bot.inventory.items().filter(item => item.name === env.item.material && backpackMode(item) !== null)
    const converted = backpacks.find(item => backpackMode(item) === wanted)
    env.item.sig = botItemSig(converted ?? backpacks[0])
    check(env, Boolean(converted) && !backpacks.some(unconverted), `backpack is now in ${env.item.mode} mode`, { mode: backpackMode(converted ?? backpacks[0]), toggled, modes: backpacks.map(backpackMode) })
    if (env.notes.keepUnlearned) await qaCall(env, 'learn', 'adapt:crafting/backpacks', 0)
}

/** Vanilla item with data components, for example splash_potion[potion_contents={potion:"minecraft:strength"}]. */
export async function giveRaw(env, spec, amount = 1) {
    await op(env, `/give ${env.name} minecraft:${spec} ${amount}`, /Gave /)
    await ticks(env, 4)
}

export async function giveVanilla(env, material, amount = 1) {
    await op(env, `/give ${env.name} minecraft:${material} ${amount}`, /Gave /)
    await env.context.waitUntil(() => env.bot.inventory.items().some(item => item.name === material), { label: `client sees ${material}`, timeoutMs: 5000 })
}

export function botItems(env) {
    const off = env.bot.inventory.slots[45]
    const found = env.bot.inventory.items().filter(item => matchesBot(env.item, item))
    return off && matchesBot(env.item, off) && !found.includes(off) ? [...found, off] : found
}

export function countBotInventory(env) {
    return botItems(env).reduce((sum, item) => sum + item.count, 0)
}

export function countGround(env, radius = 12) {
    let sum = 0
    for (const entity of Object.values(env.bot.entities)) {
        if (entity.name !== 'item' && entity.displayName !== 'Item') continue
        if (entity.position.distanceTo(env.bot.entity.position) > radius) continue
        const stack = entity.getDroppedItem?.()
        if (matchesBot(env.item, stack)) sum += stack.count
    }
    return sum
}

/**
 * Item counts per location: player inventory and cursor (server probe), the open container window, the dropped item entities
 * nearby, and any block containers listed by label.
 */
export async function snapshot(env, { blocks = {} } = {}) {
    const state = await probe(env)
    const { inventory, cursor } = countProbe(env.item, state)
    const tally = { inventory, cursor, window: 0, ground: countGround(env), containers: {} }
    if (env.bot.currentWindow) tally.window = countWindowContainer(env.item, env.bot.currentWindow)
    for (const [label, position] of Object.entries(blocks)) {
        tally.containers[label] = countSnbt(env.item, await dataGetBlockItems(env, position))
    }
    tally.probe = { openWindow: state.openWindow, food: state.food, health: state.health, effects: state.effects, cooldowns: state.cooldowns, skills: state.skills, adaptations: state.adaptations }
    return tally
}

export function checkConserved(env, label, before, after, options = {}) {
    const result = conservation(before, after, options)
    record(env, label, { before: strip(before), after: strip(after), expected: result.expectedTotal, forbiddenHeld: result.forbiddenHeld, violations: result.violations, ok: result.ok })
    if (!result.ok) throw new ProofFailure(`${label}: ${result.violations.join('; ')}`, evidenceOf(env), { setup: (env.setupDepth ?? 0) > 0, label })
    return result
}

function strip(tally) {
    const { probe: _ignored, ...rest } = tally
    return rest
}

// ---------------------------------------------------------------------------------------------------------------------
// Mineflayer actions
// ---------------------------------------------------------------------------------------------------------------------

export const ticks = (env, count) => env.bot.waitForTicks(count)

/**
 * Waits for `count` server ticks to pass (client ticks run on a wall-clock timer and outpace a loaded server). A window result
 * the server computed from earlier clicks is broadcast at the end of its tick, so it has been sent once a later tick is reported.
 */
export async function serverTicks(env, count = 2) {
    const start = (await probe(env)).tick
    await env.context.waitUntil(async () => (await probe(env)).tick >= start + count, { label: `${count} server ticks pass`, timeoutMs: 15000 })
    await ticks(env, 2)
}

export async function selectItemInHotbar(env, hotbarIndex = 0) {
    const bot = env.bot
    const slot = 36 + hotbarIndex
    if (!matchesBot(env.item, bot.inventory.slots[slot])) {
        const source = botItems(env)[0]
        if (!source) throw new Error('item not in inventory to select')
        // A bundle-based item (backpacks) carried onto an occupied slot is a bundle insert the server refuses, so with no
        // window open the move is a number-key swap, which never meets the bundle rules.
        if (bot.currentWindow) await bot.moveSlotItem(source.slot, slot)
        else await click(env, source.slot, hotbarIndex, 2)
        await env.context.waitUntil(() => matchesBot(env.item, bot.inventory.slots[slot]), { label: `item in hotbar slot ${hotbarIndex}`, timeoutMs: 5000 })
    }
    bot.setQuickBarSlot(hotbarIndex)
    await ticks(env, 3)
}

export async function equipOffhand(env) {
    if (matchesBot(env.item, env.bot.inventory.slots[45])) return
    const item = botItems(env)[0]
    if (!item) throw new Error('item not in inventory for off hand')
    await env.bot.equip(item, 'off-hand')
    await ticks(env, 3)
}

export async function sneak(env, on) {
    env.bot.setControlState('sneak', on)
    // mineflayer aims from the eye height the server last reported (crouching lowers it); a look computed before the crouch
    // lands aims from the standing eye, and the server's own ray from the crouched eye passes under the block.
    await env.context.waitUntil(() => Boolean(env.bot.entity.crouching) === on, { label: on ? 'server reports the crouch' : 'server reports standing', timeoutMs: 5000 })
    await ticks(env, 3)
}

export async function withSneak(env, on, action) {
    if (!on) return action()
    await sneak(env, true)
    try { return await action() } finally { await sneak(env, false) }
}

export async function rightClickAir(env, { offhand = false, hold = 3 } = {}) {
    env.bot.activateItem(offhand)
    await ticks(env, hold)
    env.bot.deactivateItem()
    await ticks(env, 2)
}

/**
 * Steps the bot, as a player would, to a free spot on its own floor two blocks from the point when the point is past the
 * client's reach less half a block or something (another block, a mob, the other bot) stands on the line to it, so the
 * click that follows reaches the target (vanilla-clicks.mjs throws on one that cannot). `target` is { block } or
 * { entity }. A point in reach with a clear line leaves the bot where it is.
 */
export async function standWithinReach(env, point, reach = BLOCK_REACH, target = {}) {
    const bot = env.bot
    const eye = bot.entity.position.offset(0, bot.entity.eyeHeight ?? 1.62, 0)
    const distance = Math.hypot(point.x - eye.x, point.y - eye.y, point.z - eye.z)
    const blocker = blockerOnLine(bot, eye, point, target)
    if (distance <= reach - 0.5 && !blocker) return
    const spot = standingSpot(bot, point, 2, reach, target)
    // the click log keeps the step, so a report shows where the bot started from and why it moved
    clickLog.push({ at: new Date().toISOString(), bot: bot.username ?? null, call: 'standWithinReach', sent: true, distance: Math.round(distance * 100) / 100,
        reach, blocker, point: [point.x, point.y, point.z].map(value => Math.round(value * 100) / 100), spot: spot ? [spot.x, spot.y, spot.z] : null })
    if (!spot) throw new Error(`harness: no free spot with a clear line within ${reach} blocks of ${point.x.toFixed(2)} ${point.y.toFixed(2)} ${point.z.toFixed(2)}`)
    await op(env, `/tp ${env.name} ${spot.x + 0.5} ${spot.y} ${spot.z + 0.5}`, /Teleported/)
    await env.context.waitUntil(() => Math.hypot(bot.entity.position.x - spot.x - 0.5, bot.entity.position.z - spot.z - 0.5) < 0.05
        && Math.abs(bot.entity.position.y - spot.y) < 0.05, { label: 'the bot stands within reach', timeoutMs: 5000 })
    await ticks(env, 2)
}

const CLICK_FACES = [{ x: 0, y: 1, z: 0 }, { x: 0, y: 0, z: -1 }, { x: 0, y: 0, z: 1 }, { x: 1, y: 0, z: 0 }, { x: -1, y: 0, z: 0 }, { x: 0, y: -1, z: 0 }]
const CLEAR_CELL = /^(air|cave_air|void_air|water|lava|light|structure_void|bubble_column|fire|soul_fire|moving_piston)$/

/** Cells on the bot's own floor around the point, nearest to the bot first, whose feet and head are free, whose floor holds and whose eye is in reach. */
export function ringSpots(bot, point, reach, target) {
    const feetY = Math.floor(bot.entity.position.y + 1e-6)
    const Vector = bot.entity.position.constructor
    const free = (x, y, z) => { const block = bot.blockAt(new Vector(x, y, z)); return block !== null && block.boundingBox === 'empty' }
    const solid = (x, y, z) => { const block = bot.blockAt(new Vector(x, y, z)); return block !== null && block.boundingBox === 'block' }
    const seen = new Set()
    const spots = []
    for (const keep of [1.2, 1.7, 2.2, 2.8, 3.4]) {
        for (let step = 0; step < 16; step++) {
            const angle = Math.PI / 8 * step
            const x = Math.floor(point.x + Math.cos(angle) * keep)
            const z = Math.floor(point.z + Math.sin(angle) * keep)
            const id = `${x},${z}`
            if (seen.has(id)) continue
            seen.add(id)
            const eye = { x: x + 0.5, y: feetY + 1.62, z: z + 0.5 }
            const distance = Math.hypot(point.x - eye.x, point.y - eye.y, point.z - eye.z)
            if (distance > reach - 0.4 || distance < 0.9) continue
            if (!free(x, feetY, z) || !free(x, feetY + 1, z) || !solid(x, feetY - 1, z)) continue
            if (blockerOnLine(bot, eye, point, target)) continue
            spots.push({ x, y: feetY, z })
        }
    }
    const here = bot.entity.position
    return spots.sort((a, b) => Math.hypot(a.x + 0.5 - here.x, a.z + 0.5 - here.z) - Math.hypot(b.x + 0.5 - here.x, b.z + 0.5 - here.z)).slice(0, 8)
}

async function moveTo(env, spot) {
    const bot = env.bot
    await op(env, `/tp ${env.name} ${spot.x + 0.5} ${spot.y} ${spot.z + 0.5}`, /Teleported/)
    await env.context.waitUntil(() => Math.hypot(bot.entity.position.x - spot.x - 0.5, bot.entity.position.z - spot.z - 0.5) < 0.05
        && Math.abs(bot.entity.position.y - spot.y) < 0.05, { label: 'the bot stands within reach', timeoutMs: 5000 })
    await ticks(env, 2)
}

/** Aims at the point and asks the client's own pick whether the crosshair is on the target within reach: the check the click itself makes. */
async function crosshairOn(env, point, matches, reach) {
    const bot = env.bot
    await aim(bot, point)
    const eye = eyePosition(bot)
    if (Math.hypot(point.x - eye.x, point.y - eye.y, point.z - eye.z) > reach - 0.05) return false
    return matches(pick(bot))
}

/**
 * Finds where to stand and where to aim so the crosshair rests on the target: for each candidate aim point in order, the
 * bot's spot first, then free spots around it, verified with the client's pick before any click is sent. Null when none holds.
 */
async function planClick(env, points, matches, reach, target) {
    for (const entry of points) {
        if (await crosshairOn(env, entry.point, matches, reach)) return entry
        for (const spot of ringSpots(env.bot, entry.point, reach, target)) {
            await moveTo(env, spot)
            if (await crosshairOn(env, entry.point, matches, reach)) return entry
        }
    }
    return null
}

/** Where to stand and which face to click so the crosshair is on the block: { face, cursor } after the bot has moved there. With no face the top is tried first, then the others that are open. */
async function planBlockClick(env, target, face = null) {
    const bot = env.bot
    const open = candidate => {
        const next = bot.blockAt(target.position.offset(candidate.x, candidate.y, candidate.z))
        return !next || CLEAR_CELL.test(next.name) || next.shapes?.length === 0 ? 0 : 1
    }
    const faces = face ? [face] : [...CLICK_FACES].sort((a, b) => open(a) - open(b))
    // a block with no collision shape (snow layer, flower, crop) is hit where the ray enters its cell, so its face centre on the cell edge is aimed past
    const points = faces.map(candidate => {
        const cursor = target.shapes?.length === 0 ? { x: 0.5, y: 0.5, z: 0.5 } : faceCentre(target, candidate)
        return { face: candidate, cursor, point: target.position.offset(cursor.x, cursor.y, cursor.z) }
    })
    const matches = pickTarget => pickTarget.type === 'block' && pickTarget.block.position.x === target.position.x
        && pickTarget.block.position.y === target.position.y && pickTarget.block.position.z === target.position.z
    const plan = await planClick(env, points, matches, BLOCK_REACH, { block: target })
    if (plan) return plan
    await standWithinReach(env, points[0].point, BLOCK_REACH, { block: target })
    return points[0]
}

/** A right click on the block's face as the vanilla client sends it: main hand, then off hand (vanilla-clicks.mjs). */
export async function rightClickBlock(env, position, { face = null } = {}) {
    // a block the setup just placed reaches the client a few ticks after the command returns
    await env.context.waitUntil(() => { const found = blockAtPosition(env, position); return found && !/^(air|cave_air|void_air)$/.test(found.name) },
        { label: `block at ${key(position)} visible to the client`, timeoutMs: 5000 }).catch(() => {})
    const target = blockAtPosition(env, position)
    if (!target) throw new Error(`no block at ${key(position)}`)
    const chosen = await planBlockClick(env, target, face)
    const result = await env.bot.activateBlock(target, chosen.face, chosen.cursor)
    await ticks(env, 3)
    return result
}

/** A right click on the entity as the vanilla client sends it: main hand, then off hand (vanilla-clicks.mjs). */
export async function rightClickEntity(env, entity) {
    const height = entity.height ?? 1.8
    const points = [{ point: entity.position.offset(0, height / 2, 0) }]
    const matches = pickTarget => pickTarget.type === 'entity' && pickTarget.entity.id === entity.id
    const plan = await planClick(env, points, matches, ENTITY_REACH, { entity })
    if (!plan) await standWithinReach(env, points[0].point, ENTITY_REACH, { entity })
    const result = await env.bot.activateEntity(entity)
    await ticks(env, 3)
    return result
}

export async function leftClickAir(env) {
    env.bot.swingArm('right')
    await ticks(env, 3)
}

/**
 * A left click on the block as the vanilla client sends a mouse click of two ticks (vanilla-digging.mjs): the press
 * starts the dig and swings, the held key swings again, and the release aborts the dig.
 */
export async function leftClickBlock(env, position) {
    const target = blockAtPosition(env, position)
    await env.bot.lookAt(target.position.offset(0.5, 0.5, 0.5), true)
    // The look goes out with the next movement packet; a dig started before it reaches the server is traced along the
    // old look, and CraftBukkit posts a miss as LEFT_CLICK_AIR (which unbinds a Portkey the dig start just bound).
    await ticks(env, 2)
    env.bot.vanillaDigger.press()
    await ticks(env, 2)
    env.bot.vanillaDigger.release()
    await ticks(env, 3)
}

export async function swapHands(env) {
    env.bot._client.write('block_dig', { status: 6, location: { x: 0, y: 0, z: 0 }, face: 0, sequence: 0 })
    await ticks(env, 3)
}

/** Drop the held stack: ctrl = whole stack (ctrl-Q), otherwise one item (Q). */
export async function dropHeld(env, { ctrl = false } = {}) {
    env.bot._client.write('block_dig', { status: ctrl ? 3 : 4, location: { x: 0, y: 0, z: 0 }, face: 0, sequence: 0 })
    await ticks(env, 4)
}

export function nearestEntity(env, predicate, radius = 12) {
    return Object.values(env.bot.entities)
        .filter(entity => entity !== env.bot.entity && entity.position.distanceTo(env.bot.entity.position) <= radius && predicate(entity))
        .sort((a, b) => a.position.distanceTo(env.bot.entity.position) - b.position.distanceTo(env.bot.entity.position))[0]
}

export async function untilEntity(env, predicate, label, timeoutMs = 5000) {
    await env.context.waitUntil(() => Boolean(nearestEntity(env, predicate)), { label, timeoutMs })
    return nearestEntity(env, predicate)
}

// ---- windows ----

export async function openBlockWindow(env, position, typePattern, { sneakOpen = false } = {}) {
    const found = await untilBlock(env, position, /^(?!air$|cave_air$|void_air$)/)
    const bare = [0, 1, 2, 3, 4, 5, 6, 7, 8].find(index => !env.bot.inventory.slots[36 + index])
    if (bare !== undefined) env.bot.setQuickBarSlot(bare)
    await ticks(env, 3)
    await withSneak(env, sneakOpen, async () => {
        const chosen = await planBlockClick(env, found)
        return env.bot.activateBlock(found, chosen.face, chosen.cursor)
    })
    await env.context.waitUntil(() => env.bot.currentWindow && typePattern.test(String(env.bot.currentWindow.type)), { label: `window ${typePattern} opens`, timeoutMs: 5000 })
    await ticks(env, 3)
    return env.bot.currentWindow
}

export async function openEntityWindow(env, entity, typePattern) {
    await standWithinReach(env, entity.position.offset(0, (entity.height ?? 1) / 2, 0), ENTITY_REACH, { entity })
    await env.bot.lookAt(entity.position.offset(0, (entity.height ?? 1) / 2, 0), true)
    await env.bot.activateEntity(entity)
    await env.context.waitUntil(() => env.bot.currentWindow && typePattern.test(String(env.bot.currentWindow.type)), { label: `window ${typePattern} opens from entity`, timeoutMs: 5000 })
    await ticks(env, 3)
    return env.bot.currentWindow
}

export async function closeWindow(env) {
    if (env.bot.currentWindow) env.bot.closeWindow(env.bot.currentWindow)
    await ticks(env, 4)
}

export function inventoryRange(window) {
    return { start: window.inventoryStart, end: window.inventoryEnd }
}

/** Window slot (in the player-inventory part of the open window) currently holding the item. */
export function windowSlotOfItem(env, window = env.bot.currentWindow) {
    for (let slot = window.inventoryStart; slot < window.inventoryEnd; slot++) if (matchesBot(env.item, window.slots[slot])) return slot
    return -1
}

export function hotbarSlot(env, window = env.bot.currentWindow, index = 0) {
    return window.inventoryEnd - 9 + index
}

async function raced(promise, ms = 3000) {
    let timer
    try {
        return await Promise.race([promise, new Promise(resolve => { timer = setTimeout(() => resolve('timeout'), ms) })])
    } finally {
        clearTimeout(timer)
    }
}

/** A click the server may cancel never gets a confirmation back; cap the wait and let the server correction land. */
export async function click(env, slot, button = 0, mode = 0) {
    const outcome = await raced(env.bot.clickWindow(slot, button, mode).catch(error => ({ error: String(error?.message ?? error) })))
    await ticks(env, 3)
    return outcome === 'timeout' ? { timedOut: true } : outcome
}

/** Pick the item up on the cursor and drop it into a target slot (one at a time with button 1). */
export async function moveToSlot(env, from, to, button = 0) {
    await click(env, from, 0, 0)
    await click(env, to, button, 0)
    if (env.bot.inventory.cursorItem ?? env.bot.currentWindow?.selectedItem) await click(env, from, 0, 0)
}

export const shiftClick = (env, slot) => click(env, slot, 0, 1)
export const numberKey = (env, slot, hotbarIndex) => click(env, slot, hotbarIndex, 2)
export const offhandSwap = (env, slot) => click(env, slot, 40, 2)
export const dropKey = (env, slot, ctrl = false) => click(env, slot, ctrl ? 1 : 0, 4)

/** Pick the item onto the cursor, then drag across the given slots with the left-button spread (mode 5). */
export async function dragAcross(env, from, slots, button = 0) {
    await click(env, from, 0, 0)
    const start = button === 0 ? 0 : 4
    await click(env, -999, start, 5)
    for (const slot of slots) await click(env, slot, start + 1, 5)
    await click(env, -999, start + 2, 5)
    if (env.bot.currentWindow?.selectedItem) await click(env, from, 0, 0)
}

/** Every deposit gesture of the owner's list, applied to the target slots; returns what each gesture tried. */
export async function depositGestures(env, targets, { skip = [] } = {}) {
    const window = env.bot.currentWindow
    const tried = []
    for (const target of targets) {
        if (!skip.includes('click')) {
            const from = windowSlotOfItem(env, window)
            if (from >= 0) { await moveToSlot(env, from, target); tried.push({ gesture: 'click', target }) }
        }
        if (!skip.includes('shift')) {
            const from = windowSlotOfItem(env, window)
            if (from >= 0) { await shiftClick(env, from); tried.push({ gesture: 'shift', from }) }
        }
        if (!skip.includes('number')) {
            const hot = hotbarSlot(env, window, 0)
            if (matchesBot(env.item, window.slots[hot])) { await numberKey(env, target, 0); tried.push({ gesture: 'number', target }) }
        }
        if (!skip.includes('offhand')) {
            if (windowSlotOfItem(env, window) >= 0) { await offhandSwap(env, target); tried.push({ gesture: 'offhand', target }) }
        }
        if (!skip.includes('drag')) {
            const from = windowSlotOfItem(env, window)
            if (from >= 0) { await dragAcross(env, from, [target]); tried.push({ gesture: 'drag', target }) }
        }
    }
    return tried
}

export async function settle(env) {
    await closeWindow(env)
    await resynchronizeInventory(env.context, env.bot).catch(() => {})
}

/** Vanilla trade: returns the failure instead of throwing, a refused trade is the expected outcome for guarded items. */
export async function tryTrade(env, villager, index) {
    const window = await env.bot.openVillager(villager)
    try {
        await env.bot.trade(villager, index, 1)
        return { traded: true }
    } catch (error) {
        return { traded: false, error: String(error?.message ?? error) }
    } finally {
        try { window.close() } catch { /* already closed */ }
    }
}

export async function waitTicks(env, count) {
    await ticks(env, count)
}

export { sleep }

/** Player uuid as the int-array NBT form entity owner fields take. */
export function uuidInts(uuid) {
    const hex = String(uuid ?? '00000000-0000-0000-0000-000000000000').replace(/-/g, '')
    const ints = [0, 8, 16, 24].map(offset => Number(BigInt.asIntN(32, BigInt(`0x${hex.slice(offset, offset + 8)}`))))
    return `[I;${ints.join(',')}]`
}
