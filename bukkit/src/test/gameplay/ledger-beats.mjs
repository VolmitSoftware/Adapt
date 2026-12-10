import { createHash } from 'node:crypto'
import { existsSync, mkdirSync, readdirSync, readFileSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'
import { createObserver, seenPathSupported, seenSummary, seenValue } from './ledger-observe.mjs'
import { BEAT_INPUTS, playInput } from './ledger-beat-inputs.mjs'
import { synchronizePlayerInput } from './player-input.mjs'
import { MountedBowSetupError, MOUNTED_BOW_INPUT, playMountedBow } from './ledger-mounted-bow.mjs'

/*
 * Runs demo footage scenarios (bukkit/src/test/demo/scenarios) with mineflayer bots instead of the real client: the same
 * setup order as record_phase.prepare_take, the same beat grammar as beats.py, the same probes and ops as assertions.py.
 * Beats and probes that only a native client screen can perform make the scenario real-client only.
 */

export const DEMO_SCENARIOS = 'bukkit/src/test/demo/scenarios'
export const OVERWORLD_KEY = 'minecraft:overworld'
export const DEMO_OVERWORLD = 'iris:adapt_demo'
export const NETHER = 'minecraft:the_nether'
export const PLAYER_EYE_HEIGHT = 1.62
export const PRE_SETTLE_TICKS = 20
export const NUDGE_YAW = 13.7
export const NUDGE_PITCH = -11.3
export const NUDGE_TICKS = 3
export const SETTLE_TICKS = 20
export const CHAT_COMMAND_LIMIT = 256
export const LONG_COMMAND_PACK = 'adapt-proof-long'
export const LONG_COMMAND_NAMESPACE = 'adaptproof'
const GLOW_RANGE = 64
const CHAT_SEEN_LIMIT = 32
const TRACE_LIMIT = 200
const ASSIST_REACH = 3
const ASSIST_CONE = Math.PI / 6
const LIVING_TYPES = new Set(['mob', 'hostile', 'animal', 'passive', 'water_creature', 'ambient', 'player'])
const SENTINEL_COMMAND = '/adaptqa demo studio-actor'
const SENTINEL_REPLY = 'ADAPT_QA DEMO STUDIO_ACTOR'
const SNAPSHOT_REPLY = 'ADAPT_QA DEMO SNAPSHOT '
const FIRED_REPLY = /ADAPT_QA DEMO FIRED \S+ (\d+)/
const MOVEMENT_KEYS = new Set(['forward', 'back', 'left', 'right', 'jump', 'sneak', 'sprint'])
const CLICK_DRIVEN_KEYS = new Set(['swapHands', 'drop', 'inventory'])

const NOT_PICKABLE = /^(item|experience_orb|arrow|spectral_arrow|trident|area_effect_cloud|marker|block_display|item_display|text_display|lightning_bolt|evoker_fangs|fishing_bobber|snowball|egg|ender_pearl|potion|splash_potion|lingering_potion|experience_bottle|wind_charge|breeze_wind_charge|llama_spit|shulker_bullet|firework_rocket|eye_of_ender)$/

/** Base values of the player attributes scenarios change, as a fresh player has them. */
const PLAYER_ATTRIBUTE_DEFAULTS = Object.freeze([
  ['max_health', 20], ['armor', 0], ['knockback_resistance', 0], ['explosion_knockback_resistance', 0], ['block_break_speed', 1],
  ['fall_damage_multiplier', 1], ['safe_fall_distance', 3], ['attack_speed', 4], ['block_interaction_range', 4.5],
  ['entity_interaction_range', 3], ['gravity', 0.08], ['scale', 1], ['movement_speed', 0.1], ['jump_strength', 0.42],
  ['step_height', 0.6], ['luck', 0],
])

export const MISSING = Symbol('missing')

export class BeatTimeout extends Error {
  constructor(message) {
    super(message)
    this.name = 'BeatTimeout'
  }
}

/**
 * Every beat verb of the demo grammar and what it becomes here. `mineflayer` verbs run on the bot; `real-client` verbs
 * need a native screen, so a scenario that uses one is handed to the real-client lane.
 */
export const VERB_ACTIONS = Object.freeze({
  wait: { lane: 'mineflayer', action: 'wait the tick count on the actor clock' },
  command: { lane: 'mineflayer', action: 'operator runs the filled command and waits for its reply' },
  click: { lane: 'mineflayer', action: 'attack: bot.attack on the entity at cursor (aim assist within 3 blocks and 30 degrees) or break an instant block, else swing; use: entity, block, item; swapHands/drop: player action; inventory: none' },
  lookAt: { lane: 'mineflayer', action: 'bot.look at plate origin + offset from the eye' },
  look: { lane: 'mineflayer', action: 'bot.look yaw/pitch (Minecraft degrees)' },
  mark: { lane: 'mineflayer', action: 'record the actor tick' },
  window: { lane: 'mineflayer', action: 'clickWindow (click 0, shift 1, drop 4), enchant_item for button, closeWindow; recipe is real-client' },
  press: { lane: 'mineflayer', action: 'set control states with a release lease' },
  keys: { lane: 'mineflayer', action: 'hold control states for the tick count, then release all' },
  slot: { lane: 'mineflayer', action: 'setQuickBarSlot' },
  hit: { lane: 'mineflayer', action: 'adaptqa demo hit <actor> <amount>' },
  tap: { lane: 'mineflayer', action: 'hold one key for the tick count (default 2)' },
  waitFor: { lane: 'mineflayer', action: 'wait for a heard sound or seen particle' },
  chat: { lane: 'mineflayer', action: 'actor runs the command' },
  chatVisibility: { lane: 'mineflayer', action: 'client settings chat full/system/hidden' },
  anvilName: { lane: 'mineflayer', action: 'name_item packet on the open anvil' },
  hold: { lane: 'real-client', action: 'mouse button on a native screen' },
  waitUi: { lane: 'real-client', action: 'Adapt UI probe of a native screen' },
  point: { lane: 'real-client', action: 'cursor on a native screen' },
  screenKey: { lane: 'real-client', action: 'key press on a native screen' },
  mouse: { lane: 'real-client', action: 'mouse button on a native screen' },
  drag: { lane: 'real-client', action: 'cursor drag on a native screen' },
  scroll: { lane: 'real-client', action: 'scroll on a native screen' },
  keybind: { lane: 'real-client', action: 'client key binding' },
})

export const PROBE_OPS = Object.freeze(['delta>=', 'delta<=', 'delta>', 'delta<', 'after==', 'after>=', 'after<=', 'after!=', 'changed', 'exists', 'match'])

/** Client probe paths a bot can answer: container slots of the open window, glows in sight, chat lines and seen packets. */
export function clientPathSupported(path) {
  if (!Array.isArray(path) || !path.length) return false
  if (path[0] === 'glowSeen' || path[0] === 'chatSeen') return path.length === 1
  if (path[0] === 'seen') return seenPathSupported(path)
  return path[0] === 'container' && path[1] === 'slots' && path.length <= 4 && (path.length < 4 || ['item', 'count', 'index'].includes(path[3]))
}

export const fillNames = (text, actor, opponent = '') => String(text).replaceAll('{actor}', actor).replaceAll('{opponent}', opponent)

export function scenarioWorld(scenario) {
  const world = scenario.world ?? DEMO_OVERWORLD
  return world === DEMO_OVERWORLD ? OVERWORLD_KEY : world
}

/** Why the scenario cannot run on mineflayer; empty when it can. */
export function realClientReasons(scenario) {
  const reasons = []
  const steps = [...(scenario.prelude ?? []), ...(scenario.beats ?? [])]
  steps.forEach((beat, index) => {
    const verb = beat.verb
    if (!(verb in VERB_ACTIONS)) reasons.push(`beat ${index}: unknown verb ${verb}`)
    else if (VERB_ACTIONS[verb].lane === 'real-client') reasons.push(`beat ${index}: ${verb} needs a native client screen`)
    else if (verb === 'window' && beat.action === 'recipe' && !RECIPE_GRIDS[beat.name]) reasons.push(`beat ${index}: window recipe ${beat.name} has no grid for the bot to lay`)
    else if (verb === 'window' && beat.action === 'button' && beat.index >= 1000) reasons.push(`beat ${index}: window button ${beat.index} is a client recipe book control`)
    else if (verb === 'click' && beat.input !== undefined && !(beat.input in BEAT_INPUTS)) reasons.push(`beat ${index}: click input ${beat.input} is unknown`)
    else if (verb === 'press' && beat.input !== undefined && beat.input !== 'mountedJump' && beat.input !== MOUNTED_BOW_INPUT) reasons.push(`beat ${index}: press input ${beat.input} is unknown`)
  })
  for (const assertion of proofAsserts(scenario)) {
    if (assertion.probe === 'ui') reasons.push(`assert "${assertion.text}": ui probe reads the native Adapt screen`)
    else if (assertion.probe === 'client' && !clientPathSupported(assertion.path)) reasons.push(`assert "${assertion.text}": client path ${JSON.stringify(assertion.path)} needs the native client`)
  }
  if (Array.isArray(scenario.plugins) && scenario.plugins.length) reasons.push(`needs plugins ${scenario.plugins.join(', ')}`)
  return reasons
}

/** Commands of a scenario that exceed a player chat command once {actor} is filled with a name of `nameLength`. */
export function longCommands(scenario, nameLength = 16) {
  const filler = 'x'.repeat(nameLength)
  const texts = [...(scenario.grants ?? []), ...(scenario.pre ?? []),
    ...[...(scenario.prelude ?? []), ...(scenario.beats ?? [])].filter(beat => beat.verb === 'command').map(beat => beat.text)]
  return texts.filter(text => fillNames(text, filler, filler).length + 1 > CHAT_COMMAND_LIMIT)
}

const tooLong = (text, nameLength) => fillNames(text, 'x'.repeat(nameLength), 'x'.repeat(nameLength)).length + 1 > CHAT_COMMAND_LIMIT

/** An `execute ... if|unless ...` condition without `run`: its pass/fail can be stored by a function and read back. */
export const storableCondition = command => /^execute /.test(command) && !/ run /.test(command)

/** Long assert commands a function can still judge (conditions); their replies come back as Test passed/failed. */
export function longConditionAsserts(scenario, nameLength = 16) {
  return (scenario.assert ?? []).filter(assertion => assertion.probe === 'command' && tooLong(assertion.command, nameLength)
    && storableCondition(assertion.command)).map(assertion => assertion.command)
}

/** Long assert commands whose reply text no function can return, so the case cannot judge them. */
export function longAssertCommands(scenario, nameLength = 16) {
  return (scenario.assert ?? []).filter(assertion => assertion.probe === 'command' && tooLong(assertion.command, nameLength)
    && !storableCondition(assertion.command)).map(assertion => assertion.command)
}

export const functionName = template => `c${createHash('sha1').update(template).digest('hex').slice(0, 20)}`

export const conditionName = template => functionName(`condition ${template}`)

/** The macro function body for a long command template: {actor}/{opponent} become $(actor)/$(opponent). */
export function functionBody(template) {
  const body = template.replaceAll('{actor}', '$(actor)').replaceAll('{opponent}', '$(opponent)')
  return (body.includes('$(') ? `$${body}` : body) + '\n'
}

/** A function that stores whether a long execute condition passes, under its name in storage adaptproof:probe. */
export function conditionBody(template) {
  return functionBody(`execute store success storage ${LONG_COMMAND_NAMESPACE}:probe ${conditionName(template)} byte 1 ${template.slice('execute '.length)}`)
}

/** Minecraft yaw/pitch (degrees) from an eye position to a target, as beats.look_angles. */
export function lookAngles(eye, target) {
  const dx = target.x - eye.x
  const dy = target.y - eye.y
  const dz = target.z - eye.z
  return { yaw: Math.atan2(-dx, dz) * 180 / Math.PI, pitch: -Math.atan2(dy, Math.hypot(dx, dz)) * 180 / Math.PI }
}

/** Mineflayer radians from Minecraft degrees (mineflayer conversions.fromNotchianYaw/Pitch). */
export function toBotLook(yaw, pitch) {
  const tau = Math.PI * 2
  const botYaw = (((Math.PI - yaw * Math.PI / 180) % tau) + tau) % tau
  const botPitch = ((((-pitch * Math.PI / 180) + Math.PI) % tau + tau) % tau) - Math.PI
  return { yaw: botYaw, pitch: botPitch }
}

export const resourceId = name => String(name ?? '').replace(/^minecraft:/, '')

export function walk(document, path) {
  let current = document
  for (const key of path) {
    if (current && typeof current === 'object' && !Array.isArray(current) && typeof key === 'string' && key in current) current = current[key]
    else if (Array.isArray(current) && Number.isInteger(key) && key >= -current.length && key < current.length) current = current[key < 0 ? current.length + key : key]
    else return MISSING
  }
  return current
}

const defaultOp = probe => probe === 'ui' ? 'exists' : probe === 'command' ? 'match' : ''

const number = value => typeof value === 'boolean' ? Number(value) : typeof value === 'number' && Number.isFinite(value) ? value : null

const show = value => value === MISSING ? 'missing' : typeof value === 'string' ? value : JSON.stringify(value)

/** Python re.search pattern to a JS RegExp (the corpus uses only the shared subset). */
export function pythonRegex(pattern) {
  return new RegExp(String(pattern).replace(/\(\?P<(\w+)>/g, '(?<$1>'), 'm')
}

/** assertions.holds: whether one assertion holds for its before/after reads, and the detail line. */
export function holds(assertion, before, after) {
  const probe = String(assertion.probe)
  const op = String(assertion.op ?? defaultOp(probe))
  const expected = assertion.value
  if (op === 'exists') {
    const present = probe === 'ui' && !('path' in assertion) ? after === true : after !== MISSING
    return { ok: present, detail: present ? 'present' : 'absent' }
  }
  if (op === 'match') {
    const pattern = expected ?? assertion.pattern ?? ''
    const found = pythonRegex(pattern).test(String(after === MISSING ? '' : after))
    return { ok: found, detail: found ? 'matched' : `no match in ${String(after === MISSING ? '' : after).trim().slice(0, 200)}` }
  }
  if (op === 'changed') return { ok: JSON.stringify(before) !== JSON.stringify(after), detail: `${show(before)} -> ${show(after)}` }
  if (after === MISSING) return { ok: false, detail: 'value missing after the take' }
  if (op.startsWith('after')) {
    const left = number(after)
    const right = number(expected)
    if (left === null || right === null) {
      const same = JSON.stringify(after) === JSON.stringify(expected)
      return { ok: op === 'after==' ? same : op === 'after!=' ? !same : false, detail: `after ${show(after)}` }
    }
    const outcome = { 'after==': left === right, 'after>=': left >= right, 'after<=': left <= right, 'after!=': left !== right }[op]
    return { ok: Boolean(outcome), detail: `after ${left}` }
  }
  const start = number(before === MISSING ? 0 : before)
  const end = number(after)
  const limit = number(expected)
  if (start === null || end === null || limit === null) return { ok: false, detail: `not numeric: ${show(before)} -> ${show(after)}` }
  const delta = end - start
  const outcome = { 'delta>=': delta >= limit, 'delta<=': delta <= limit, 'delta>': delta > limit, 'delta<': delta < limit }[op]
  if (outcome === undefined) return { ok: false, detail: `unknown op ${op}` }
  return { ok: outcome, detail: `delta ${delta} (${start} -> ${end})` }
}

/**
 * The measured quantity of an assertion for comparing runs, with the direction that means a stronger effect:
 * delta ops give the delta, after ops the after value, a match with a numeric capture group the captured number.
 * direction: 1 higher is stronger, -1 lower is stronger, 0 unknown.
 */
export function measure(assertion, before, after) {
  const op = String(assertion.op ?? defaultOp(String(assertion.probe)))
  if (op.startsWith('delta')) {
    const start = number(before === MISSING ? 0 : before)
    const end = number(after)
    return start === null || end === null ? null : { value: end - start, direction: op.includes('>') ? 1 : -1 }
  }
  if (op.startsWith('after') && op !== 'after==' && op !== 'after!=') {
    const value = number(after)
    return value === null ? null : { value, direction: op.includes('>') ? 1 : -1 }
  }
  if (op === 'match' && after !== MISSING) {
    const found = pythonRegex(assertion.value ?? assertion.pattern ?? '').exec(String(after))
    const captured = found?.slice(1).find(group => group !== undefined && Number.isFinite(Number(group)))
    return captured === undefined ? null : { value: Number(captured), direction: 0 }
  }
  return null
}

/** Grants/claim transform for a run: drop or relevel the learn grant of one id. */
export function withLearnLevel(scenario, id, level) {
  const pattern = new RegExp(`^adaptqa demo learn \\{actor\\} ${id.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')} \\d+$`)
  let touched = 0
  const grants = []
  for (const grant of scenario.grants ?? []) {
    if (!pattern.test(grant)) { grants.push(grant); continue }
    touched++
    if (level > 0) grants.push(`adaptqa demo learn {actor} ${id} ${level}`)
  }
  return { scenario: { ...scenario, grants, level: scenario.claim === false ? scenario.level : (level > 0 ? level : scenario.level) }, touched }
}

/** Parses an existing_scenario reference "demo:<group>/<file>#<key>". */
export function parseScenarioRef(reference) {
  const match = /^demo:(abilities|upgrades|ui)\/([a-z0-9_-]+)#(.+)$/.exec(reference ?? '')
  return match ? { group: match[1], file: match[2], key: match[3] } : null
}

/** The scenario reference for a mutation ledger id when the ledger names none: abilities/<lead>#<partner>-<n>, upgrades/<skill>#<id> (overcharge ids included). */
export function derivedScenarioRef(entry) {
  const ability = /^adapt:mutated\/([a-z_]+)\/adapt\/([a-z_]+)\/signature\/(first|second|third)$/.exec(entry.id)
  if (ability) return { group: 'abilities', file: ability[1], key: `${ability[2]}-${{ first: 1, second: 2, third: 3 }[ability[3]]}` }
  const upgrade = /^adapt:([a-z_]+)\/upgrade\/[a-z_]+(?:#overcharge)?$/.exec(entry.id)
  if (upgrade) return { group: 'upgrades', file: upgrade[1], key: entry.id }
  return null
}

export const scenarioPath = reference => `${DEMO_SCENARIOS}/${reference.group}/${reference.file}.json`

const fileCache = new Map()

/** Loads the scenario an entry names (or the derived one): { reference, path, scenario } or { reference, path, missing }. */
export function lookupScenario(project, entry) {
  const named = parseScenarioRef(entry.existing_scenario)
  const candidates = [named?.group === 'ui' ? null : named, derivedScenarioRef(entry)].filter(Boolean)
  for (const reference of candidates) {
    const path = scenarioPath(reference)
    const absolute = join(project, path)
    if (!fileCache.has(absolute)) fileCache.set(absolute, existsSync(absolute) ? JSON.parse(readFileSync(absolute, 'utf8')) : null)
    const scenario = fileCache.get(absolute)?.[reference.key]
    if (scenario) return { reference, path, scenario }
  }
  const fallback = candidates[0] ?? null
  return { reference: fallback, path: fallback ? scenarioPath(fallback) : null, missing: true }
}

export function clearScenarioCache() {
  fileCache.clear()
}

/** Serial command channel of the op operator bot; every reply is collected up to a sentinel command's reply. */
export function createOperator(context, transcript = []) {
  const bot = context.bot
  let chain = Promise.resolve()
  const send = (text, timeoutMs) => new Promise((resolve, reject) => {
    const lines = []
    let timer
    const listener = (message, position) => {
      if (position === 'game_info') return
      if (String(message).startsWith(SENTINEL_REPLY)) {
        cleanup()
        resolve(lines.join('\n'))
      } else {
        lines.push(String(message))
      }
    }
    const cleanup = () => {
      clearTimeout(timer)
      bot.off('messagestr', listener)
    }
    timer = setTimeout(() => {
      cleanup()
      reject(new Error(`No reply to ${text} within ${timeoutMs} ms; got ${JSON.stringify(lines).slice(0, 300)}`))
    }, timeoutMs)
    bot.on('messagestr', listener)
    bot.chat(text.startsWith('/') ? text : `/${text}`)
    bot.chat(SENTINEL_COMMAND)
  })
  const run = (text, { timeoutMs = 15000 } = {}) => {
    const job = chain.then(async () => {
      const reply = await send(text, timeoutMs)
      transcript.push({ command: text, reply })
      return reply
    })
    chain = job.catch(() => {})
    return job
  }
  return { run, transcript }
}

const longPacks = new WeakMap()

function levelName(serverDirectory) {
  try {
    const line = readFileSync(join(serverDirectory, 'server.properties'), 'utf8').split('\n').find(text => text.startsWith('level-name='))
    return line?.slice('level-name='.length).trim() || 'world'
  } catch {
    return 'world'
  }
}

/**
 * Writes every long command template into a data pack of macro functions and reloads data packs once, so a command
 * longer than a chat command runs as `function adaptproof:<hash> {actor:..,opponent:..}`. Idempotent per server.
 */
export async function installLongCommands(context, operator, templates, conditions = []) {
  const known = longPacks.get(context) ?? new Set()
  const files = [...templates.map(template => [functionName(template), functionBody(template)]),
    ...conditions.map(template => [conditionName(template), conditionBody(template)])]
  const fresh = files.filter(([name]) => !known.has(name))
  if (!fresh.length) return { installed: known.size, added: 0 }
  const directory = context.report?.server?.directory
  if (!directory) throw new Error('Long scenario commands need the managed server directory to install their data pack')
  const pack = join(directory, levelName(directory), 'datapacks', LONG_COMMAND_PACK)
  const functions = join(pack, 'data', LONG_COMMAND_NAMESPACE, 'function')
  mkdirSync(functions, { recursive: true })
  writeFileSync(join(pack, 'pack.mcmeta'), JSON.stringify({ pack: { description: 'Adapt proof long commands', min_format: 82, max_format: 1000 } }))
  const preinstalled = new Set(fresh.map(([name]) => join(functions, `${name}.mcfunction`)).filter(file => existsSync(file)))
  for (const [name, body] of fresh) {
    if (!preinstalled.has(join(functions, `${name}.mcfunction`))) writeFileSync(join(functions, `${name}.mcfunction`), body)
    known.add(name)
  }
  if (fresh.length && preinstalled.size === fresh.length) {
    longPacks.set(context, known)
    const enabled = await operator.run('/datapack list enabled')
    if (!enabled.includes(LONG_COMMAND_PACK)) await operator.run(`/datapack enable "file/${LONG_COMMAND_PACK}"`, { timeoutMs: 60000 })
    return { installed: known.size, added: 0 }
  }
  longPacks.set(context, known)
  await operator.run('/minecraft:reload', { timeoutMs: 60000 })
  const listed = await operator.run(`/datapack list enabled`)
  if (!listed.includes(LONG_COMMAND_PACK)) await operator.run(`/datapack enable "file/${LONG_COMMAND_PACK}"`, { timeoutMs: 60000 })
  return { installed: known.size, added: fresh.length }
}

/**
 * Writes the long-command functions of every demo scenario into the world's data pack before the server starts, so no
 * case has to reload data packs (a reload drops plugin recipes). `nameLength` over-counts bot names to cover them all.
 */
export function writeLongCommandPack(serverDirectory, projectRoot, nameLength = 32) {
  const pack = join(serverDirectory, levelName(serverDirectory), 'datapacks', LONG_COMMAND_PACK)
  const functions = join(pack, 'data', LONG_COMMAND_NAMESPACE, 'function')
  mkdirSync(functions, { recursive: true })
  writeFileSync(join(pack, 'pack.mcmeta'), JSON.stringify({ pack: { description: 'Adapt proof long commands', min_format: 82, max_format: 1000 } }))
  let written = 0
  for (const group of ['abilities', 'upgrades', 'ui']) {
    const folder = join(projectRoot, DEMO_SCENARIOS, group)
    if (!existsSync(folder)) continue
    for (const file of readdirSync(folder).filter(name => name.endsWith('.json'))) {
      const parsed = JSON.parse(readFileSync(join(folder, file), 'utf8'))
      for (const scenario of parsed.beats ? [parsed] : Object.values(parsed)) {
        if (!scenario || typeof scenario !== 'object') continue
        const files = [...longCommands(scenario, nameLength).map(template => [functionName(template), functionBody(template)]),
          ...longConditionAsserts(scenario, nameLength).map(template => [conditionName(template), conditionBody(template)])]
        for (const [name, body] of files) { writeFileSync(join(functions, `${name}.mcfunction`), body); written++ }
      }
    }
  }
  return written
}

const macroArgs = (template, names) => template.includes('{actor}') || template.includes('{opponent}')
  ? ` {actor:"${names.actor}",opponent:"${names.opponent || names.actor}"}` : ''

/** Reads a long execute condition through its function: the reply becomes Test passed or Test failed, as the chat command would. */
export async function runCondition(operator, template, names) {
  const name = conditionName(template)
  await operator.run(`/function ${LONG_COMMAND_NAMESPACE}:${name}${macroArgs(template, names)}`)
  const stored = await operator.run(`/data get storage ${LONG_COMMAND_NAMESPACE}:probe ${name}`)
  return /\b1b\b/.test(stored) ? 'Test passed' : 'Test failed'
}

/** Runs one scenario command for the actor/opponent: directly, or through its long-command function. */
export function runTemplate(operator, template, names) {
  const filled = fillNames(template, names.actor, names.opponent)
  if (filled.length + 1 <= CHAT_COMMAND_LIMIT) return operator.run(filled)
  return operator.run(`/function ${LONG_COMMAND_NAMESPACE}:${functionName(template)}${macroArgs(template, names)}`)
}

const stages = new WeakMap()
const PLATE_ATTEMPTS = 3

const overworldSite = plate => {
  const [x, z] = String(plate || '3072,3072').split(',').map(Number)
  return { x, z }
}

/** The plate site for a searched world: the cached one, or a fresh `demo locate` result, which is then cached. */
async function locateSite(context, operator, world, current) {
  let site = current.sites?.[world]
  // a cold nether search walks about 1800 candidate columns and can take a few minutes on a busy host
  const deadline = Date.now() + 300000
  while (!site) {
    const reply = await operator.run('/adaptqa demo locate 1536 64')
    const found = /ADAPT_QA DEMO LOCATE (-?\d+) (-?\d+) (\S+)/.exec(reply)
    if (found) site = { x: Number(found[1]), z: Number(found[2]) }
    else if (!reply.includes('PENDING') || Date.now() > deadline) throw new Error(`Plate search in ${world} failed: ${reply.trim()}`)
    else await context.sleep(1000)
  }
  current.sites = { ...current.sites, [world]: site }
  return site
}

/** Prepares the demo world and plate the scenario plays on (once per world per server); returns the plate origin. */
export async function ensureStage(context, operator, world, { plate = process.env.ADAPT_PROOF_PLATE } = {}) {
  const current = stages.get(context) ?? { world: null, origins: {} }
  stages.set(context, current)
  if (current.world === world && current.origins[world]) return current.origins[world]
  // the fixture leaves its plate the moment it changes world; a failed switch must not leave the old origin cached
  current.world = null
  const worldReply = await operator.run(`/adaptqa demo world ${world}`)
  if (!worldReply.includes(`ADAPT_QA DEMO WORLD ${world}`)) {
    const error = new Error(`World ${world} is not available: ${worldReply.trim()}`)
    error.blocked = true
    throw error
  }
  // demo world turns command feedback off for filming; the operator is a player, so assert commands need it back on.
  const feedback = await operator.run(`/execute in ${world} run gamerule minecraft:send_command_feedback true`)
  if (/Unknown|Incorrect/.test(feedback)) await operator.run(`/execute in ${world} run gamerule sendCommandFeedback true`)
  const located = world !== OVERWORLD_KEY
  let plated = null
  for (let attempt = 1; !plated; attempt++) {
    const site = located ? await locateSite(context, operator, world, current) : overworldSite(plate)
    const reply = await operator.run(`/adaptqa demo plate ${site.x} ${site.z}`, { timeoutMs: 60000 })
    plated = /ADAPT_QA DEMO PLATE (-?\d+(?:\.\d+)?) (-?\d+(?:\.\d+)?) (-?\d+(?:\.\d+)?)/.exec(reply)
    if (plated) break
    // a cached search site can go bad (a plate that failed there once); search again rather than fail every later take
    if (located) current.sites = { ...current.sites, [world]: undefined }
    if (!located || attempt >= PLATE_ATTEMPTS) throw new Error(`Plate in ${world} at ${site.x} ${site.z} failed: ${String(reply ?? '').trim()}`)
  }
  const origin = { x: Number(plated[1]), y: Number(plated[2]), z: Number(plated[3]) }
  current.world = world
  current.origins[world] = origin
  return origin
}

const UNTARGETED = /^(air|cave_air|void_air|water|lava|light|bubble_column)$/

/**
 * The block the crosshair rests on within `range`, walking the eye ray in 0.05 steps over whole cells, with `face`
 * (0 bottom, 1 top, 2 north, 3 south, 4 west, 5 east) and `intersect` set as mineflayer's blockAtCursor does. Used when
 * blockAtCursor finds nothing, which it does on versions whose block shapes minecraft-data lacks.
 */
export function marchBlock(bot, range = 4.5) {
  const self = bot.entity
  if (!self?.position || typeof bot.blockAt !== 'function') return null
  const eye = self.position.offset(0, PLAYER_EYE_HEIGHT, 0)
  const step = { x: -Math.sin(self.yaw) * Math.cos(self.pitch), y: Math.sin(self.pitch), z: -Math.cos(self.yaw) * Math.cos(self.pitch) }
  let previous = eye.floored()
  for (let distance = 0; distance <= range; distance += 0.05) {
    const point = eye.offset(step.x * distance, step.y * distance, step.z * distance)
    const cell = point.floored()
    if (cell.equals(previous)) continue
    const block = bot.blockAt(cell)
    if (block && !UNTARGETED.test(block.name)) {
      block.face = previous.y > cell.y ? 1 : previous.y < cell.y ? 0 : previous.z < cell.z ? 2 : previous.z > cell.z ? 3 : previous.x < cell.x ? 4 : 5
      block.intersect = point
      return block
    }
    previous = cell
  }
  return null
}

// prismarine-item hands back the raw enchantments component on 26.x (an object, not a list), which makes
// mineflayer's digTime throw "enchantments is not iterable" for any enchanted tool or helmet
export function itemEnchants(bot, item) {
  if (!item) return []
  let raw
  try { raw = item.enchants } catch { raw = undefined }
  if (Array.isArray(raw)) return raw
  const list = Array.isArray(raw?.enchantments) ? raw.enchantments : Array.isArray(raw?.levels) ? raw.levels : []
  return list.map(entry => ({ name: entry.name ?? bot.registry?.enchantments?.[entry.id]?.name ?? null, lvl: entry.lvl ?? entry.level ?? 0 }))
    .filter(entry => entry.name)
}

export function guardDigTime(bot) {
  if (typeof bot.digTime !== 'function' || bot.digTime.guarded) return
  const raw = bot.digTime
  const guarded = block => {
    try { return raw(block) } catch (error) {
      if (!/not iterable/.test(String(error?.message))) throw error
      const held = bot.heldItem
      const head = bot.inventory?.slots?.[bot.getEquipmentDestSlot?.('head')]
      return block.digTime(held ? held.type : null, bot.game?.gameMode === 'creative',
        ['water', 'flowing_water'].includes(bot._getBlockAtEyeLevel?.()?.name), !bot.entity.onGround,
        [...itemEnchants(bot, held), ...itemEnchants(bot, head)], bot.entity.effects)
    }
  }
  guarded.guarded = true
  bot.digTime = guarded
}

// From 1.21.9 the velocity packet carries an lpVec3 already in blocks per tick, but mineflayer still divides it by
// 8000 as if it were the old short, so every knockback and ability push the server sends lands as nothing
export function guardVelocity(bot) {
  const client = bot._client
  if (!client || client.adaptVelocityGuard || !bot.registry?.version?.['>=']?.('1.21.9')) return
  client.adaptVelocityGuard = true
  client.on('entity_velocity', packet => {
    const entity = bot.entities?.[packet.entityId]
    const velocity = packet.velocity
    if (!entity?.velocity || !velocity) return
    entity.velocity.x = velocity.x
    entity.velocity.y = velocity.y
    entity.velocity.z = velocity.z
  })
}

// 26.x names attributes generic.movement_speed and the like on the wire while prismarine-physics looks them up as
// minecraft:movement_speed, so the bot ignored every speed modifier the server sent (Speed, Wind Up, slowness)
export function guardAttributes(bot) {
  if (bot.adaptAttributeGuard || typeof bot.on !== 'function') return
  bot.adaptAttributeGuard = true
  bot.on('entityAttributes', entity => {
    for (const key of Object.keys(entity?.attributes ?? {})) {
      const legacy = /^(?:(?:generic|player)\.)?([a-z_]+)$/.exec(key)
      if (legacy) entity.attributes[`minecraft:${legacy[1]}`] = entity.attributes[key]
    }
  })
}

/** Gap without a physicsTick from mineflayer after which a ridden actor ticks on the wall clock. */
const RIDE_NATIVE_GAP_MS = 100

/** Input state of one bot: control states, held use/attack, the key lease, heard sounds, seen particles, glows and chat. */
export function createDriver(bot, movementTraceMark = null, marks = {}) {
  guardDigTime(bot)
  guardVelocity(bot)
  guardAttributes(bot)
  const state ={ tick: 0, leaseUntil: null, held: new Set(), glowSeen: 0, chatSeen: [], digging: false, trace: [] }
  const note = (action, target) => {
    const at = bot.entity?.position
    state.trace.push({ tick: state.tick, action, target, at: at ? [at.x, at.y, at.z].map(value => Math.round(value * 100) / 100) : null,
      yaw: bot.entity?.yaw, pitch: bot.entity?.pitch, held: bot.heldItem?.name ?? null, below: typeof at?.offset === 'function' ? bot.blockAt?.(at.offset(0, -0.5, 0))?.name ?? null : null })
    if (state.trace.length > TRACE_LIMIT) state.trace.shift()
  }
  const observer = createObserver(bot, () => state.tick)
  state.events = observer.events
  const traceMovement = (action, packet = null) => {
    if (movementTraceMark === null || marks[movementTraceMark] === undefined || !bot.entity?.position) return
    const entity = bot.entity
    state.trace.push({ tick: state.tick, action, at: entity.position.toArray(), velocity: entity.velocity?.toArray(),
      grounded: entity.onGround, horizontalCollision: entity.isCollidedHorizontally, verticalCollision: entity.isCollidedVertically,
      controls: [...state.held], ...(packet === null ? {} : { packet }) })
  }
  const onVelocity = packet => {
    if (packet.entityId === bot.entity?.id) traceMovement('velocity packet', packet.velocity)
  }
  const onForcedMove = () => traceMovement('server correction')
  if (movementTraceMark !== null) {
    bot._client.on('entity_velocity', onVelocity)
    bot.on('forcedMove', onForcedMove)
  }
  let nativeAt = 0
  let synthetic = false
  const onTick = () => {
    if (!synthetic) nativeAt = performance.now()
    state.tick++
    traceMovement('physics tick')
    if (state.leaseUntil !== null && state.tick >= state.leaseUntil) release()
    if (state.held.has('attack') && !state.digging) startDig()
    let glowing = 0
    for (const entity of Object.values(bot.entities ?? {})) {
      if (entity === bot.entity || !entity?.position || !bot.entity?.position) continue
      const flags = entity.metadata?.[0]
      if (typeof flags === 'number' && (flags & 0x40) && entity.position.distanceTo(bot.entity.position) <= GLOW_RANGE) glowing++
    }
    state.glowSeen = Math.max(state.glowSeen, glowing)
    observer.sample()
  }
  const onChat = (message, position) => {
    if (position === 'game_info') return
    state.chatSeen.push(String(message))
    while (state.chatSeen.length > CHAT_SEEN_LIMIT) state.chatSeen.shift()
  }
  bot.on('physicsTick', onTick)
  bot.on('messagestr', onChat)
  // mineflayer turns physics off on mount (physics.js), so physicsTick stops while the actor rides; tick on the wall
  // clock until the server dismounts it. mineflayer keeps bot.vehicle set when the server dismounts through the vehicle's
  // passenger list, so the wall clock also stands down while mineflayer's own physicsTick runs.
  let riding = null
  const stopRiding = () => { if (riding !== null) { clearInterval(riding); riding = null } }
  const rideTick = () => {
    if (!bot.vehicle) return stopRiding()
    if (performance.now() - nativeAt < RIDE_NATIVE_GAP_MS) return
    synthetic = true
    try { bot.emit('physicsTick') } finally { synthetic = false }
  }
  const onMount = () => { if (riding === null) riding = setInterval(rideTick, 50) }
  bot.on('mount', onMount)
  bot.on('dismount', stopRiding)
  bot.on('end', stopRiding)

  function startDig() {
    const block = cursorBlock()
    if (!block || block.name === 'air' || (typeof bot.canDigBlock === 'function' && !bot.canDigBlock(block))) return
    state.digging = true
    bot.dig(block, 'ignore').catch(() => {}).finally(() => { state.digging = false })
  }
  function playerAction(status) {
    bot._client.write('block_dig', { status, location: { x: 0, y: 0, z: 0 }, face: 0, sequence: 0 })
  }
  async function useEntity(entity) {
    await bot.activateEntity(entity)
  }
  /**
   * The living entity a real player would have hit after aiming with lookAt: the bot's ray can pass over a short mob
   * mid-jump where a player's crosshair still lands, so take the nearest living entity within reach and 30 degrees.
   */
  function aimAssist() {
    const self = bot.entity
    if (!self?.position) return null
    let best = null
    for (const entity of Object.values(bot.entities ?? {})) {
      if (entity === self || !entity?.position || !LIVING_TYPES.has(entity.type)) continue
      const dx = entity.position.x - self.position.x
      const dz = entity.position.z - self.position.z
      const reach = Math.hypot(dx, dz)
      if (reach > ASSIST_REACH) continue
      const facing = Math.atan2(-dx, -dz)
      const off = Math.abs(((facing - self.yaw + 3 * Math.PI) % (2 * Math.PI)) - Math.PI)
      if (off > ASSIST_CONE && reach > 0.5) continue
      if (!best || reach < best.reach) best = { entity, reach }
    }
    return best?.entity ?? null
  }
  /**
   * The entity a vanilla client's crosshair picks: the nearest pickable one the look ray meets before the block it
   * meets. Items, orbs, arrows, clouds and displays are not pickable, so a click passes through them (and the server
   * kicks a client that attacks an item, an orb or an arrow).
   */
  function entityAtCursor(maxDistance) {
    const first = bot.entityAtCursor?.(maxDistance) ?? null
    if (!first || !NOT_PICKABLE.test(first.name ?? '')) return first
    const self = bot.entity
    if (!self?.position) return null
    const eye = { x: self.position.x, y: self.position.y + (self.eyeHeight ?? PLAYER_EYE_HEIGHT), z: self.position.z }
    const dir = { x: -Math.sin(self.yaw) * Math.cos(self.pitch), y: Math.sin(self.pitch), z: -Math.cos(self.yaw) * Math.cos(self.pitch) }
    const block = bot.blockAtCursor?.(maxDistance)
    const hit = block?.intersect
    const reach = hit ? Math.hypot(hit.x - eye.x, hit.y - eye.y, hit.z - eye.z) : maxDistance
    let best = null
    let bestT = reach
    for (const entity of Object.values(bot.entities ?? {})) {
      if (entity === self || !entity?.position || entity.username === bot.username || NOT_PICKABLE.test(entity.name ?? '')) continue
      const w = (entity.width ?? 0.6) / 2
      const lo = [entity.position.x - w, entity.position.y, entity.position.z - w]
      const hi = [entity.position.x + w, entity.position.y + (entity.height ?? 1.8), entity.position.z + w]
      const o = [eye.x, eye.y, eye.z]
      const d = [dir.x, dir.y, dir.z]
      let near = 0
      let far = bestT
      for (let axis = 0; axis < 3 && near <= far; axis++) {
        if (Math.abs(d[axis]) < 1e-9) {
          if (o[axis] < lo[axis] || o[axis] > hi[axis]) near = Infinity
          continue
        }
        const a = (lo[axis] - o[axis]) / d[axis]
        const b = (hi[axis] - o[axis]) / d[axis]
        near = Math.max(near, Math.min(a, b))
        far = Math.min(far, Math.max(a, b))
      }
      if (near <= far && near < bestT) { best = entity; bestT = near }
    }
    return best
  }
  function cursorBlock() {
    const found = bot.blockAtCursor?.(4.5)
    return found && found.name !== 'air' ? found : marchBlock(bot)
  }
  function heldName() {
    return bot.heldItem?.name ?? ''
  }
  // spears reach a block further than the hand
  function reach() { return /spear/.test(heldName()) ? 4.5 : 3.5 }
  // activateEntity, activateBlock and activateItem send the whole vanilla click, off hand and item use included
  // (vanilla-clicks.mjs, loaded on every bot)
  async function useStart() {
    const entity = entityAtCursor(reach())
    note('use', entity ? `entity ${entity.name}` : cursorBlock()?.name ?? 'air')
    if (entity) {
      await useEntity(entity)
      return
    }
    const block = cursorBlock()
    if (block && block.name !== 'air') {
      const faces = [[0, -1, 0], [0, 1, 0], [0, 0, -1], [0, 0, 1], [-1, 0, 0], [1, 0, 0]]
      const Vector = block.position.constructor
      const face = faces[block.face] ?? [0, 1, 0]
      // the click aims at the face centre each stroke (vanilla-clicks.mjs): aiming at the last hit lets quantized looks creep
      await bot.activateBlock(block, new Vector(...face))
      return
    }
    bot.activateItem()
  }
  function useStop() {
    if (bot.usingHeldItem) bot.deactivateItem()
  }
  async function attackClick() {
    let entity = entityAtCursor(reach())
    const assisted = entity ? null : aimAssist()
    if (assisted) entity = assisted
    note(assisted ? 'attack (aim assist)' : 'attack', entity ? `entity ${entity.name} #${entity.id}` : cursorBlock()?.name ?? 'air')
    if (entity) {
      state.trace.at(-1).nearby = Object.values(bot.entities ?? {}).filter(other => other !== bot.entity && other?.position && other.position.distanceTo(entity.position) < 4)
        .map(other => `${other.name}#${other.id}@${[other.position.x, other.position.y, other.position.z].map(value => Math.round(value * 10) / 10).join(',')}`)
      // mineflayer picks the attack packet for the protocol (26.1 has its own; use_entity there only interacts)
      bot.attack(entity, true)
      return
    }
    const block = cursorBlock()
    if (block && block.name !== 'air' && typeof bot.digTime === 'function' && bot.digTime(block) === 0) {
      await bot.dig(block, 'ignore').catch(() => {})
      return
    }
    if (block && block.name !== 'air' && typeof bot.dig === 'function') {
      // a tap on a block is a dig start and abort, which is what fires the left-click interact on the server
      const digging = bot.dig(block, 'ignore').catch(() => {})
      await bot.waitForTicks(1)
      if (!state.held.has('attack')) bot.stopDigging()
      await digging
      return
    }
    bot.swingArm()
  }
  async function click(key) {
    if (key === 'attack') return attackClick()
    if (key === 'use') {
      await useStart()
      await bot.waitForTicks(1)
      return useStop()
    }
    if (key === 'swapHands') return playerAction(6)
    if (key === 'drop') return playerAction(4)
    if (key === 'inventory') return undefined
    throw new Error(`click key ${key} is not supported`)
  }
  async function setKey(name, value) {
    if (MOVEMENT_KEYS.has(name)) {
      bot.setControlState(name, value)
      if (value) state.held.add(name)
      else state.held.delete(name)
      return
    }
    if (name === 'use') {
      if (value && !state.held.has('use')) { state.held.add('use'); await useStart() } else if (!value && state.held.has('use')) { state.held.delete('use'); useStop() }
      return
    }
    if (name === 'attack') {
      if (value) { state.held.add('attack'); await attackClick() } else { state.held.delete('attack'); if (state.digging) bot.stopDigging() }
      return
    }
    if (CLICK_DRIVEN_KEYS.has(name)) {
      if (value) await click(name)
      return
    }
    throw new Error(`key ${name} is not supported`)
  }
  async function keys(states, leaseTicks) {
    for (const [name, value] of Object.entries(states)) await setKey(name, value)
    state.leaseUntil = state.tick + leaseTicks
  }
  function release() {
    state.leaseUntil = null
    bot.clearControlStates()
    if (state.held.has('use')) useStop()
    if (state.held.has('attack') && state.digging) bot.stopDigging()
    state.held.clear()
  }
  function startTake() {
    observer.clear()
    state.glowSeen = 0
    state.chatSeen.length = 0
  }
  function detach() {
    release()
    bot.off('physicsTick', onTick)
    if (movementTraceMark !== null) {
      bot._client.off('entity_velocity', onVelocity)
      bot.off('forcedMove', onForcedMove)
    }
    bot.off('messagestr', onChat)
    bot.off('mount', onMount)
    bot.off('dismount', stopRiding)
    bot.off('end', stopRiding)
    stopRiding()
    observer.detach()
  }
  return { bot, state, click, keys, release, startTake, detach, note }
}

/** What the real client's bridge state reports, as far as a bot can see it. */
export function clientState(driver) {
  const { bot, state } = driver
  const window = bot.currentWindow
  return {
    ticks: state.tick,
    glowSeen: state.glowSeen,
    chatSeen: [...state.chatSeen],
    container: window ? {
      id: window.id,
      slots: window.slots.map((item, index) => ({ index, item: item ? `minecraft:${item.name}` : 'minecraft:air', count: item?.count ?? 0 })),
    } : null,
  }
}

/**
 * What one phase's snapshot or client document held: its top-level sections and every assert path's parent that is present
 * (dotted). Recorded only for a document actually read, so ok is a fact; capture throws on a failed snapshot instead.
 */
function noteSource(sources, probe, document, path) {
  if (!sources) return
  const source = sources[probe] ??= { ok: true, sections: document && typeof document === 'object' ? Object.keys(document) : [], present: [] }
  const parent = (path ?? []).slice(0, -1)
  if (parent.length && walk(document, parent) !== MISSING && !source.present.includes(parent.join('.'))) source.present.push(parent.join('.'))
}

/** One reading of every assertion probe (assertions.Probe): snapshot and client state read once per phase. sources, when given, receives noteSource records. */
export async function capture(assertions, { operator, actorName, opponentName, driver, label, marks = null, sources = null }) {
  let snapshot
  let client
  const reads = []
  for (const assertion of assertions) {
    const probe = String(assertion.probe)
    if (probe === 'snapshot') {
      if (snapshot === undefined) {
        const reply = await operator.run(`/adaptqa demo snapshot ${actorName} ${label}`)
        if (!reply.includes(SNAPSHOT_REPLY)) throw new Error(`Unexpected snapshot reply: ${reply.trim()}`)
        snapshot = JSON.parse(readFileSync(reply.split(SNAPSHOT_REPLY)[1].trim().split('\n')[0], 'utf8'))
      }
      noteSource(sources, 'snapshot', snapshot, assertion.path)
      reads.push(walk(snapshot, assertion.path))
    } else if (probe === 'fired') {
      const found = FIRED_REPLY.exec(await operator.run(`/adaptqa demo fired ${actorName} ${assertion.adaptation}`))
      if (!found) throw new Error(`Unexpected fired reply for ${assertion.adaptation}`)
      reads.push(Number(found[1]))
    } else if (probe === 'client' && assertion.path?.[0] === 'seen') {
      reads.push(seenValue(driver.state.events, assertion.path, { since: markTick(marks, assertion.since), until: markTick(marks, assertion.until), who: assertion.who ?? null }))
    } else if (probe === 'client') {
      client ??= clientState(driver)
      noteSource(sources, 'client', client, assertion.path)
      reads.push(walk(client, assertion.path))
    } else if (probe === 'command') {
      const filled = fillNames(assertion.command, actorName, opponentName)
      reads.push(filled.length + 1 > CHAT_COMMAND_LIMIT && storableCondition(assertion.command)
        ? await runCondition(operator, assertion.command, { actor: actorName, opponent: opponentName })
        : await operator.run(filled))
    } else {
      throw new Error(`Probe ${probe} needs the real client`)
    }
  }
  return reads
}

function markTick(marks, name) {
  if (marks === null || name === undefined || name === null) return null
  if (!(name in marks)) throw new Error(`assert window names mark ${name}, which the beats never set`)
  return marks[name]
}

/** The asserts a mineflayer run judges: the demo asserts plus the scenario's proof-only client observations. */
export const proofAsserts = scenario => [...(scenario.assert ?? []), ...(scenario.proofAssert ?? [])]

export function judge(assertions, before, after) {
  return assertions.map((assertion, index) => {
    const verdict = holds(assertion, before[index], after[index])
    return { probe: assertion.probe, op: assertion.op ?? defaultOp(String(assertion.probe)), expected: assertion.value ?? null,
      path: assertion.path ?? assertion.command ?? assertion.adaptation ?? null, before: show(before[index]), after: show(after[index]),
      ok: verdict.ok, detail: verdict.detail, text: assertion.text, measured: measure(assertion, before[index], after[index]) }
  })
}

function tickClock(driver, signal) {
  let bound = null
  const wait = async count => {
    const target = driver.state.tick + count
    while (driver.state.tick < target) {
      signal?.throwIfAborted()
      if (bound && driver.state.tick > bound.start + bound.max) throw new BeatTimeout(`maxTicks ${bound.max} exceeded`)
      try {
        await driver.bot.waitForTicks(1)
      } catch (error) {
        if (!/Timeout waiting for/.test(String(error?.message))) throw error
        // mineflayer stops physicsTick while the actor is dead, mid-respawn or over an unloaded chunk
        const bot = driver.bot
        const at = bot.entity?.position
        const where = at ? [at.x, at.y, at.z].map(value => Math.round(value * 10) / 10).join(',') : 'none'
        const loaded = at && typeof bot.blockAt === 'function' ? bot.blockAt(at) != null : null
        driver.note?.('physics stalled', `alive ${bot.isAlive} at ${where} chunk ${loaded ? 'loaded' : 'unloaded'} health ${bot.health}`)
        throw new BeatTimeout(`client physics stalled for 5s (actor alive=${bot.isAlive}, health ${bot.health}, at ${where}, chunk ${loaded ? 'loaded' : 'unloaded'})`)
      }
    }
  }
  return { wait, bind: (start, max) => { bound = { start, max } }, unbind: () => { bound = null } }
}

async function look(bot, yaw, pitch) {
  const angles = toBotLook(yaw, pitch)
  await bot.look(angles.yaw, angles.pitch, true)
}

/**
 * Crafting-table grids (slots 1-9, row by row) of the recipes scenarios pick from the recipe book; the bot lays them by
 * hand, which crafts the same recipe.
 */
export const RECIPE_GRIDS = Object.freeze({
  Bow: ['', 'stick', 'string', 'stick', '', 'string', '', 'stick', 'string'],
  'Iron Pickaxe': ['iron_ingot', 'iron_ingot', 'iron_ingot', '', 'stick', '', '', 'stick', ''],
  'Iron Helmet': ['iron_ingot', 'iron_ingot', 'iron_ingot', 'iron_ingot', '', 'iron_ingot', '', '', ''],
})

/** Lays a recipe's grid from the inventory part of an open crafting table: pick a stack up, right-click one into each cell, put it back. */
async function layRecipe(beat, driver, wait) {
  const bot = driver.bot
  const window = bot.currentWindow
  const grid = RECIPE_GRIDS[beat.name]
  if (!window || !grid) throw new Error(`window recipe ${beat.name} needs an open crafting table and a known grid`)
  for (const name of new Set(grid.filter(Boolean))) {
    const source = window.slots.findIndex((item, slot) => slot >= window.inventoryStart && item?.name === name)
    if (source < 0) throw new Error(`window recipe ${beat.name}: no ${name} in the inventory`)
    await bot.clickWindow(source, 0, 0)
    await wait(1)
    for (const [index, cell] of grid.entries()) {
      if (cell === name) { await bot.clickWindow(index + 1, 1, 0); await wait(1) }
    }
    await bot.clickWindow(source, 0, 0)
    await wait(1)
  }
  await wait(2)
  driver.note?.('window recipe', `${beat.name}: result ${window.slots[0] ? `${window.slots[0].name}x${window.slots[0].count}` : 'empty'}`)
}

async function windowBeat(beat, driver, wait) {
  const bot = driver.bot
  const window = bot.currentWindow ?? bot.inventory
  const action = beat.action
  const describe = slot => { const item = window.slots?.[slot]; return item ? `${slot}=${item.name}x${item.count}` : `${slot}=empty` }
  if (action === 'list') {
    const filled = (window.slots ?? []).map((item, slot) => item ? describe(slot) : null).filter(Boolean)
    driver.note?.('window', `${window.type ?? window.id}: ${filled.join(' ') || 'empty'}`)
    return
  }
  if (action === 'hover') {
    await wait(12)
    driver.note?.('hover', describe(beat.slot))
    return
  }
  if (action === 'close') {
    if (bot.currentWindow) bot.closeWindow(bot.currentWindow)
    return
  }
  if (action === 'recipe') return layRecipe(beat, driver, wait)
  if (action === 'button') {
    if (!bot.currentWindow) throw new Error('window button needs an open container')
    bot._client.write('enchant_item', { windowId: bot.currentWindow.id, enchantment: beat.index })
    return wait(3)
  }
  const mode = { click: 0, shift: 1, drop: 4 }[action]
  if (mode === undefined) throw new Error(`window ${action} needs the real client`)
  if (!window.slots || beat.slot >= window.slots.length) throw new Error(`Open window ${window.type ?? window.id} has no slot ${beat.slot}`)
  await wait(1)
  await bot.clickWindow(beat.slot, beat.button ?? 0, mode)
  await wait(2)
  const cursor = window.selectedItem
  driver.note?.(`window ${action}`, `${describe(beat.slot)} cursor=${cursor ? `${cursor.name}x${cursor.count}` : 'empty'}`)
}

async function waitForEvent(beat, driver, wait) {
  const start = driver.state.tick
  const timeout = beat.timeout ?? 100
  const sound = beat.sound ? resourceId(beat.sound) : null
  const particle = beat.particle ? resourceId(beat.particle) : null
  const seen = () => driver.state.events.some(event => event.tick >= start
    && ((sound && event.kind === 'sound' && event.name === sound) || (particle && event.kind === 'particle' && event.name === particle)))
  let waited = 0
  while (!seen()) {
    if (waited >= timeout) throw new BeatTimeout(`waitFor ${sound ?? particle} timed out after ${timeout} ticks`)
    await wait(1)
    waited++
  }
}

async function mountedJump(bot, ticks, { operator, wait }) {
  const stop = synchronizePlayerInput(bot)
  try {
    bot.setControlState('jump', false)
    bot.setControlState('jump', true)
    await wait(1)
    const reply = await operator.run(`/adaptqa demo mounted-jump ${bot.username}`)
    if (!reply.includes('ADAPT_QA DEMO MOUNTED_JUMP true')) throw new Error(`Paper did not see the mounted jump: ${reply}`)
    await wait(ticks - 1)
  } finally {
    try {
      bot.setControlState('jump', false)
    } finally {
      stop()
    }
  }
}

/** Runs prelude or beats, one verb at a time, as beats.run_steps. */
export async function runSteps(steps, run) {
  const { drivers, operator, names, origin, wait, marks } = run
  for (const beat of steps) {
    const driver = beat.actor === 'opponent' ? drivers.opponent : drivers.actor
    if (!driver) throw new Error(`${beat.verb} beat targets the opponent, but no opponent bot is connected`)
    const bot = driver.bot
    switch (beat.verb) {
      case 'wait': await wait(beat.ticks); break
      case 'command': {
        const reply = await runTemplate(operator, beat.text, names)
        if (beat.match !== undefined && !pythonRegex(beat.match).test(reply)) {
          throw new Error(`Unexpected reply to ${beat.text}: ${reply}`)
        }
        break
      }
      case 'look': await look(bot, beat.yaw, beat.pitch); driver.note('look', null); if (beat.ticks) await wait(beat.ticks); break
      case 'lookAt': {
        const eye = { x: bot.entity.position.x, y: bot.entity.position.y + PLAYER_EYE_HEIGHT, z: bot.entity.position.z }
        const target = { x: origin.x + beat.offset[0], y: origin.y + beat.offset[1], z: origin.z + beat.offset[2] }
        const angles = lookAngles(eye, target)
        await look(bot, angles.yaw, angles.pitch)
        driver.note('lookAt', target)
        if (beat.ticks) await wait(beat.ticks)
        break
      }
      case 'keys':
        await driver.keys(Object.fromEntries(beat.hold.map(key => [key, true])), beat.ticks)
        await wait(beat.ticks)
        driver.release()
        break
      case 'press':
        if (beat.input === 'mountedJump') await mountedJump(bot, beat.ticks, run)
        else if (beat.input === MOUNTED_BOW_INPUT) await playMountedBow(driver, beat, run)
        else await driver.keys(Object.fromEntries([...beat.hold.map(key => [key, true]), ...(beat.off ?? []).map(key => [key, false])]), beat.ticks)
        break
      case 'tap':
        await driver.keys({ [beat.key]: true }, beat.ticks ?? 2)
        await wait(beat.ticks ?? 2)
        driver.release()
        break
      case 'click': await (beat.input === undefined ? driver.click(beat.key) : playInput(driver, beat)); break
      case 'slot': bot.setQuickBarSlot(beat.index); break
      case 'hit': await operator.run(`/adaptqa demo hit ${names.actor} ${beat.amount}`); break
      case 'mark': marks[beat.name ?? 'marker'] = driver.state.tick; break
      case 'window': await windowBeat(beat, driver, wait); break
      case 'waitFor': await waitForEvent(beat, drivers.actor, wait); break
      case 'chat': bot.chat(`/${String(beat.text).replace(/^\//, '')}`); break
      case 'chatVisibility': bot.setSettings({ chat: { full: 'enabled', system: 'commandsOnly', hidden: 'disabled' }[beat.value] }); break
      case 'anvilName': bot._client.write('name_item', { name: beat.text }); break
      default: throw new Error(`Beat ${beat.verb} needs the real client`)
    }
  }
}

/**
 * Plays one demo scenario on the mineflayer actor and judges its assertions, as footage_try.try_shot does.
 * options: { actor, opponent (connected players), label (snapshot label stem), claimId (the scenario key, claimed at
 *   `level` unless the scenario sets claim false, as record_phase.claim does) }.
 * Returns { status: 'pass'|'fail'|'blocked', reason?, asserts, marks, ticks, transcript }.
 */
/**
 * The operator with every entity-selector command run in the stage world from the actor's position: the operator bot
 * stays where it joined, and a bare `@e` searches only the dimension a command runs in and sorts and measures distance
 * from where it runs, so a nether stage found nothing and `sort=nearest` picked mobs near the operator.
 */
export function inWorld(operator, world, actorName) {
  const scoped = text => {
    const bare = text.startsWith('/') ? text.slice(1) : text
    if (!/@e\b/.test(bare) || /^execute (in|at|positioned) /.test(bare)) return text
    const wrapped = `/execute in ${world} positioned as ${actorName} run ${bare}`
    return wrapped.length + 1 <= CHAT_COMMAND_LIMIT ? wrapped : text
  }
  return { ...operator, run: (text, options) => operator.run(scoped(text), options) }
}

const PLATE_REACH = 96
const SPREAD_REACH = 320
const START_MARGIN = 32

/** The actor start a `demo set` reply names ({ x, y, z, yaw, pitch }), or null when the reply carries none. */
export function setActorPose(reply) {
  const found = /ADAPT_QA DEMO SET \S+ (\{.*\})/.exec(String(reply ?? ''))
  if (!found) return null
  try {
    const actor = JSON.parse(found[1])?.actor
    return Number.isFinite(actor?.x) && Number.isFinite(actor?.z) ? actor : null
  } catch { return null }
}

/**
 * How far from the plate origin the actor may stand once set up: 96 blocks, 320 when a pre spreads the actor out to a
 * structure, and never less than the set's own actor start plus a margin, since some sets start the actor at a structure
 * far past the plate.
 */
export function plateReach(scenario, setReply, origin) {
  const base = (scenario.pre ?? []).some(command => /spreadplayers/.test(command)) ? SPREAD_REACH : PLATE_REACH
  const pose = setActorPose(setReply)
  if (!pose) return base
  return Math.max(base, Math.hypot(pose.x - origin.x, pose.z - origin.z) + START_MARGIN)
}

export async function runScenario(ctx, scenario, { actor = ctx.actor, opponent = ctx.opponent, label = 'proof', claimId = null } = {}) {
  const transcript = []
  const operator = createOperator(ctx.context, transcript)
  const reasons = realClientReasons(scenario)
  if (reasons.length) return { status: 'blocked', reason: 'needs real client', reasons, asserts: [], marks: {}, ticks: 0, transcript }
  const longAsserts = longAssertCommands(scenario)
  if (longAsserts.length) return { status: 'blocked', reason: 'assert command longer than a chat command', commands: longAsserts, asserts: [], marks: {}, ticks: 0, transcript }
  const names = { actor: actor.bot.username, opponent: opponent?.bot?.username ?? '' }
  const marks = {}
  const drivers = { actor: createDriver(actor.bot, scenario.proofMovementTraceMark, marks), opponent: scenario.opponent && opponent ? createDriver(opponent.bot) : null }
  const clock = tickClock(drivers.actor, ctx.signal)
  let origin
  try {
    const long = longCommands(scenario)
    const conditions = longConditionAsserts(scenario)
    if (long.length || conditions.length) await installLongCommands(ctx.context, operator, long, conditions)
    const world = scenarioWorld(scenario)
    origin = await ensureStage(ctx.context, operator, world)
    const staged = inWorld(operator, world, names.actor)
    const setReply = await operator.run(`/adaptqa demo set ${scenario.set}`, { timeoutMs: 60000 })
    if (!setReply.includes('ADAPT_QA DEMO SET ')) throw new Error(`Set ${scenario.set} failed: ${setReply.trim()}`)
    await operator.run(`/adaptqa demo actor ${names.actor}`)
    if (scenario.opponent) await operator.run(`/adaptqa demo actor ${names.opponent} opponent`)
    else if (names.opponent) await operator.run(`/adaptqa demo park ${names.opponent}`)
    await operator.run('/adaptqa demo sparring')
    await operator.run(`/adapt clear adaptations player=${names.actor}`)
    // a pre's `attribute ... base set` outlives its take on the reused actor, so every take starts from player defaults
    for (const [attribute, value] of PLAYER_ATTRIBUTE_DEFAULTS) await operator.run(`/attribute ${names.actor} minecraft:${attribute} base set ${value}`)
    await operator.run(`/effect clear ${names.actor}`)
    for (const grant of scenario.grants ?? []) await runTemplate(operator, grant, names)
    if (scenario.claim !== false && scenario.level > 0 && claimId) {
      await operator.run(`/adapt set adaptation ${claimId} ${scenario.level} force=true player=${names.actor}`)
    }
    for (const command of scenario.pre ?? []) await runTemplate(staged, command, names)
    await operator.run(`/adaptqa demo sync ${names.actor}`)
    if (scenario.opponent) await operator.run(`/adaptqa demo sync ${names.opponent}`)
    const failures = transcript.filter(line => /ADAPT_QA ERROR|Unknown or incomplete command|Incorrect argument/.test(line.reply))
    if (failures.length) return { status: 'fail', reason: 'setup command refused', failures, asserts: [], marks, ticks: 0, transcript, origin }
    const reach = plateReach(scenario, setReply, origin)
    await ctx.context.waitUntil(() => actor.bot.entity?.position && Math.hypot(actor.bot.entity.position.x - origin.x, actor.bot.entity.position.z - origin.z) < reach,
      { label: 'actor on the plate', timeoutMs: 15000 })
    await actor.bot.waitForChunksToLoad?.()
    await clock.wait(PRE_SETTLE_TICKS)
    await look(actor.bot, NUDGE_YAW, NUDGE_PITCH)
    await clock.wait(NUDGE_TICKS)
    const run = { drivers, operator: staged, names, origin, wait: clock.wait, marks }
    await runSteps(scenario.prelude ?? [], run)
    const assertions = proofAsserts(scenario)
    const probeArgs = { operator: staged, actorName: names.actor, opponentName: names.opponent, driver: drivers.actor }
    const sources = { before: {}, after: {} }
    const before = await capture(assertions, { ...probeArgs, label: `${label}-before`, sources: sources.before })
    drivers.actor.startTake()
    const start = drivers.actor.state.tick
    await clock.wait(SETTLE_TICKS)
    let timeout = null
    clock.bind(start, scenario.maxTicks ?? 400)
    try {
      await runSteps(scenario.beats ?? [], run)
    } catch (error) {
      if (error instanceof MountedBowSetupError) {
        return { status: 'fail', reason: error.message, asserts: [], marks, ticks: drivers.actor.state.tick - start,
          transcript, origin, trace: drivers.actor.state.trace, seen: seenSummary(drivers.actor.state.events), sources }
      }
      if (error instanceof BeatTimeout) timeout = error.message
      else throw error
    } finally {
      clock.unbind()
      drivers.actor.release()
      drivers.opponent?.release()
    }
    await clock.wait(SETTLE_TICKS)
    const after = await capture(assertions, { ...probeArgs, marks, label: `${label}-after`, sources: sources.after })
    const asserts = judge(assertions, before, after)
    const ticks = drivers.actor.state.tick - start
    const trace = drivers.actor.state.trace
    const seen = seenSummary(drivers.actor.state.events)
    if (timeout) return { status: 'fail', reason: timeout, asserts, marks, ticks, transcript, origin, trace, seen, sources }
    return { status: asserts.length && asserts.every(item => item.ok) ? 'pass' : 'fail', reason: asserts.length ? undefined : 'no assertion', asserts, marks, ticks, transcript, origin, trace, seen, sources }
  } catch (error) {
    if (error.blocked) return { status: 'blocked', reason: error.message, asserts: [], marks, ticks: 0, transcript }
    throw error
  } finally {
    drivers.actor.detach()
    drivers.opponent?.detach()
    if (actor.bot.currentWindow) actor.bot.closeWindow(actor.bot.currentWindow)
    // demo trace, luck and config change shared ability configs (each reply names the old values); put them back
    if (transcript.some(line => CONFIG_CHANGE.test(line.reply ?? ''))) await operator.run('/adaptqa demo restore').catch(() => {})
  }
}

const CONFIG_CHANGE = /ADAPT_QA DEMO (?:TRACE|LUCK|CONFIG) /
