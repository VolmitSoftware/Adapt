import { join } from 'node:path'
import {
  behaviorCases, behaviorSources, createAdaptationSession, loadAdaptationMatrix, runActivePhase, runControlPhase,
} from './all-adaptations.mjs'
import { commandAcrossWorlds, fixtureJson } from './fixture-json.mjs'
import { errorsSince, logPosition } from './runtime-log.mjs'
import { synchronizePlayerAttributes } from './player-attributes.mjs'

export const kinds = ['adaptation']

const GAMEPLAY_DIRECTORY = 'bukkit/src/test/gameplay'
const BASE_FILES = ['ledger-cases-adaptation.mjs', 'all-adaptations.mjs', 'adaptation-feedback-overrides.mjs', 'adaptation-matrix.json']

/**
 * Cases that mine or search until a random roll lands run for minutes on a loaded host: grave digger and treasure hunter
 * dig up to 324 blocks at 0.6 s each, the archaeologist waits out a structure search. The 120 s default cut them off
 * on runs that were still making progress.
 */
const ROLL_BUDGET_MS = new Map([
  ['adapt:excavation/grave_digger', 300_000],
  ['adapt:excavation/treasure_hunter', 300_000],
  ['adapt:discovery/archaeologist', 240_000],
])

/** Case budget for ledger-run; 0 keeps its default. */
export function timeoutMs(entry) {
  return ROLL_BUDGET_MS.get(entry.id) ?? 0
}

/** Repo-relative files whose content defines the case for one adaptation entry. */
export function caseFiles(entry) {
  const handler = behaviorSources.get(entry.id)
  return [...BASE_FILES, ...(handler ? [handler] : [])].map(file => `${GAMEPLAY_DIRECTORY}/${file}`)
}

/** Levels worth running for an adaptation: 1, a middle level strictly between 1 and max when one exists, and max. */
export function selectLevels(maxLevel) {
  if (!Number.isInteger(maxLevel) || maxLevel < 1) throw new Error(`Invalid max level ${maxLevel}`)
  if (maxLevel === 1) return { levels: [1], mid: null }
  if (maxLevel === 2) return { levels: [1, 2], mid: null }
  const mid = Math.ceil(maxLevel / 2)
  return { levels: [1, mid, maxLevel], mid }
}

function tolerance(a, b) {
  return 1e-9 * Math.max(1, Math.abs(a), Math.abs(b))
}

/**
 * Checks control < first learned level <= every later level, by level order. series is [{level, value}] with level 0 as the control.
 * Returns {ok, violations}.
 */
export function checkMonotonic(series) {
  const ordered = [...series].sort((a, b) => a.level - b.level)
  const violations = []
  for (const point of ordered) {
    if (!Number.isFinite(point.value)) violations.push(`level ${point.level} has no finite measurement (${point.value})`)
  }
  if (violations.length) return { ok: false, violations }
  for (let index = 1; index < ordered.length; index++) {
    const previous = ordered[index - 1]
    const current = ordered[index]
    const strict = index === 1
    const gap = current.value - previous.value
    if (strict ? gap <= tolerance(current.value, previous.value) : gap < -tolerance(current.value, previous.value)) {
      violations.push(`level ${current.level} (${current.value}) ${strict ? 'is not above' : 'is below'} level ${previous.level} (${previous.value})`)
    }
  }
  return { ok: violations.length === 0, violations }
}

const PREFERRED_FIELDS = ['damage', 'lost', 'distance', 'amount', 'gained', 'healed', 'heal', 'duration', 'count', 'total', 'delta', 'value']
const isNumber = value => typeof value === 'number' && Number.isFinite(value)

const NOISE_SEGMENT = /^(tick|serverTick|processId|x|y|z|yaw|pitch|at|id|entityId|sequence|time|timestamp|location|position|velocity|eyeHeight|speed|tps|fallDistance|chronos|exhaustionEvents|polls|lastPoll|stats)$/i
const SNAPSHOT_PAIRS = [['before', 'after'], ['after', 'later'], ['before', 'later']]

function numericLeaves(value, path = [], out = new Map(), depth = 0) {
  if (isNumber(value)) { out.set(path.join('.'), value); return out }
  if (!value || typeof value !== 'object' || Array.isArray(value) || depth > 7) return out
  for (const [key, child] of Object.entries(value)) {
    if (NOISE_SEGMENT.test(key)) continue
    numericLeaves(child, [...path, key], out, depth + 1)
  }
  return out
}

/**
 * Every scalar a verify() measurements pair {unlearned, active} offers, each as |active - unlearned|: two numbers, any numeric
 * leaf both sides share (time, position and id leaves excluded), and the change of a leaf between the before/after (or after/later)
 * snapshots, named with a leading "Δ". Ordered with damage-like names first, then paths naming damage or health, then the rest.
 */
export function measurementCandidates(measurements) {
  const unlearned = measurements?.unlearned
  const active = measurements?.active
  if (isNumber(unlearned) && isNumber(active)) return [{ field: '$', value: Math.abs(active - unlearned) }]
  if (!unlearned || !active || typeof unlearned !== 'object' || typeof active !== 'object') return []
  const unlearnedLeaves = numericLeaves(unlearned)
  const activeLeaves = numericLeaves(active)
  const list = []
  for (const [path, value] of activeLeaves) {
    if (unlearnedLeaves.has(path)) list.push({ field: path, value: Math.abs(value - unlearnedLeaves.get(path)) })
  }
  for (const [from, to] of SNAPSHOT_PAIRS) {
    for (const [path, value] of activeLeaves) {
      if (!path.startsWith(`${from}.`)) continue
      const rest = path.slice(from.length + 1)
      const key = `${to}.${rest}`
      if (activeLeaves.has(key) && unlearnedLeaves.has(path) && unlearnedLeaves.has(key)) {
        const field = `Δ${from}>${to}.${rest}`
        list.push({ field, value: Math.abs((activeLeaves.get(key) - value) - (unlearnedLeaves.get(key) - unlearnedLeaves.get(path))) })
      }
    }
  }
  const rank = candidate => {
    const index = PREFERRED_FIELDS.indexOf(candidate.field)
    if (index >= 0) return index
    if (/damage/i.test(candidate.field)) return PREFERRED_FIELDS.length
    if (/health/i.test(candidate.field)) return PREFERRED_FIELDS.length + 1
    return PREFERRED_FIELDS.length + 2
  }
  return list.sort((x, y) => rank(x) - rank(y) || (x.field < y.field ? -1 : x.field > y.field ? 1 : 0))
}

/**
 * Derives one scalar from a verify() measurements pair. Without `field` it takes the first candidate that actually differs
 * between unlearned and active (damage and similar names first), so a field that does not carry the effect is never chosen;
 * `field` pins the choice made at max level. Returns {value, field} or {reason}.
 */
export function measurementQuantity(measurements, field) {
  const list = measurementCandidates(measurements)
  if (!list.length) return { reason: 'measurements hold no numeric pair, shared numeric field or before/after snapshot change' }
  if (field) {
    const found = list.find(candidate => candidate.field === field)
    return found ? { value: found.value, field } : { reason: `field ${field} is absent from the measurements` }
  }
  const qualifying = list.filter(candidate => candidate.value > tolerance(candidate.value, 0))
  if (qualifying.length) return { value: qualifying[0].value, field: qualifying[0].field }
  return { reason: `no candidate field differs between unlearned and active (tried ${list.map(candidate => candidate.field).join(', ')})` }
}

/**
 * The measured size of an adaptation's effect for one run: the quantity that should grow with level.
 * Returns {value, kind, field} or null when the case exposes no scalar quantity (quantityReason says why).
 */
export function effectSize(testCase, { baseline, snapshot, unlearnedResult, activeResult, measurements, field } = {}) {
  if (typeof testCase.quantity === 'function') {
    const value = Number(testCase.quantity({ unlearned: unlearnedResult, active: activeResult, measurements }))
    return { value, kind: 'hook', field: null }
  }
  if (testCase.attribute && baseline && snapshot) {
    const delta = snapshot.attributes[testCase.attribute] - baseline.attributes[testCase.attribute]
    return { value: testCase.direction === 'decrease' ? -delta : delta, kind: 'attribute', field: testCase.attribute }
  }
  if (testCase.effect && snapshot) {
    const effect = snapshot.effects.find(candidate => candidate.type === testCase.effect)
    return { value: effect ? (effect.amplifier ?? 0) + 1 : 0, kind: 'effect', field: testCase.effect }
  }
  const derived = measurements ? measurementQuantity(measurements, field) : null
  return derived && 'value' in derived ? { value: derived.value, kind: 'measurement', field: derived.field } : null
}

/** Why effectSize found no scalar quantity for a run, or null when it did. */
export function quantityReason(testCase, measurements) {
  if (testCase.quantity || testCase.attribute || testCase.effect) return null
  if (!measurements) return 'no measurements returned'
  return measurementQuantity(measurements).reason ?? null
}

const RESULT_PAIRS = [['unlearned', 'active'], ['control', 'learned']]
// Pre-trigger snapshots, the learned set itself and accumulated xp differ between the runs without saying anything about the effect.
const STATE_SEGMENT = /^(before|initial|baseline|learned|xp|pooledXp|committedXp|knowledge|power)$/
const brief = value => {
  const text = JSON.stringify(value) ?? String(value)
  return text.length > 160 ? `${text.slice(0, 157)}...` : value
}
const parsedResult = value => {
  if (typeof value !== 'string') return value
  try {
    const parsed = JSON.parse(value)
    return parsed && typeof parsed === 'object' ? parsed : value
  } catch { return value }
}

/**
 * Leaves that differ between the unlearned control result and the learned result, ignoring time, position and id leaves.
 * JSON strings are compared parsed; arrays of different length report only their length. Returns at most `limit` entries.
 */
export function resultDifferences(negative, positive, limit = 8, path = [], out = [], depth = 0) {
  if (out.length >= limit) return out
  const control = parsedResult(negative)
  const learned = parsedResult(positive)
  const where = path.join('.') || '$'
  const objects = control && learned && typeof control === 'object' && typeof learned === 'object' && Array.isArray(control) === Array.isArray(learned)
  if (objects && depth <= 7) {
    if (Array.isArray(control) && control.length !== learned.length) {
      out.push({ path: `${where}.length`, negative: control.length, positive: learned.length })
      return out
    }
    for (const key of new Set([...Object.keys(control), ...Object.keys(learned)])) {
      if (NOISE_SEGMENT.test(key) || STATE_SEGMENT.test(key)) continue
      resultDifferences(control[key], learned[key], limit, [...path, key], out, depth + 1)
      if (out.length >= limit) break
    }
    return out
  }
  const same = Object.is(control, learned) || (isNumber(control) && isNumber(learned) && Math.abs(control - learned) <= tolerance(control, learned))
  if (!same) out.push({ path: where, negative: brief(control ?? null), positive: brief(learned ?? null) })
  return out
}

function measuredField(measurements, field) {
  if (field === '$') return { negative: measurements?.unlearned, positive: measurements?.active }
  const control = numericLeaves(measurements?.unlearned)
  const learned = numericLeaves(measurements?.active)
  const delta = /^Δ([^>]+)>([^.]+)\.(.+)$/.exec(field ?? '')
  if (!delta) return { negative: control.get(field) ?? null, positive: learned.get(field) ?? null }
  const [, from, to, rest] = delta
  const change = leaves => leaves.has(`${to}.${rest}`) && leaves.has(`${from}.${rest}`) ? leaves.get(`${to}.${rest}`) - leaves.get(`${from}.${rest}`) : null
  return { negative: change(control), positive: change(learned) }
}

/** A trigger result that reports its own failure instead of an observation. */
export const failedResult = value => {
  const parsed = parsedResult(value)
  return Boolean(parsed && typeof parsed === 'object' && !Array.isArray(parsed) && ('attemptFailed' in parsed || parsed.error !== undefined))
}
const observedValue = value => value !== null && value !== undefined && !failedResult(value)

/**
 * The negative control record of one max-level run: one measure read with the adaptation unlearned (negative) and learned
 * (positive). setupOk is true only when the control phase executed inside this case and its setup produced an observation;
 * differs compares the two observed values of the same measure, never the failure of either run.
 */
export function controlComparison(max) {
  const control = max?.control
  const observed = max?.observed ?? {}
  const ran = control?.executed === true
  const setupOk = ran && control?.setupOk === true && !failedResult(observed.result)
  const record = (measure, positive, negative, differs, basis) => {
    const present = observedValue(positive) && observedValue(negative)
    return { ran, setupOk, measure, positive: positive ?? null, negative: negative ?? null, differs: setupOk && present && differs, basis,
      positiveLevel: max?.level ?? null, negativeLevel: 0 }
  }
  if (['attribute', 'effect', 'hook'].includes(observed.kind)) {
    const negative = control?.quantity
    const positive = observed.quantity
    const differs = isNumber(negative) && isNumber(positive) && Math.abs(positive - negative) > tolerance(positive, negative)
    return record(`${observed.kind}${observed.field ? ` ${observed.field}` : ''}`, positive, negative, differs, `${observed.kind} quantity, learned vs unlearned`)
  }
  if (observed.kind === 'measurement') {
    const values = measuredField(observed.measurements, observed.field)
    const differs = isNumber(observed.quantity) && observed.quantity > tolerance(observed.quantity, 0) && resultDifferences(values.negative, values.positive).length > 0
    return record(`measurement ${observed.field}`, brief(values.positive ?? null), brief(values.negative ?? null), differs, `|learned - unlearned| = ${observed.quantity}`)
  }
  const measurements = observed.measurements
  const pair = RESULT_PAIRS.find(([a, b]) => measurements && typeof measurements === 'object' && a in measurements && b in measurements)
  const negativeResult = pair ? measurements[pair[0]] : control?.unlearnedResult
  const positiveResult = pair ? measurements[pair[1]] : observed.result
  const differences = observedValue(negativeResult) && observedValue(positiveResult) ? resultDifferences(negativeResult, positiveResult) : []
  return record(
    differences.length ? `result ${differences.map(difference => difference.path).join(', ')}` : 'result',
    observedValue(positiveResult) ? Object.fromEntries(differences.map(difference => [difference.path, difference.positive])) : null,
    observedValue(negativeResult) ? Object.fromEntries(differences.map(difference => [difference.path, difference.negative])) : null,
    differences.length > 0,
    differences.length ? 'result leaves that differ from the unlearned control' : 'no leaf of the learned result differs from the unlearned control')
}

const TRIALS = 3
const RETRY_ROUNDS = 2
const states = new Map()
const sessions = new Set()

async function ensureState(ctx) {
  const key = ctx.actor.bot
  let state = states.get(key)
  if (state) return state
  const { context, actor, opponent } = ctx
  const session = createAdaptationSession(context, actor, opponent)
  sessions.add(session)
  // platform-run.sh sets this when it installs Iris for adapt:axe/iris_feller; the case needs the world before setup, as in adaptation-smoke.
  const irisWorld = process.env.ADAPT_QA_IRIS_WORLD
  if (irisWorld) await commandAcrossWorlds(context, `/iris create ${irisWorld}`, /Successfully created your world/i, 180000)
  await commandAcrossWorlds(context, `/adaptqa setup ${actor.bot.username} ${opponent.bot.username}`, /^ADAPT_QA SETUP /, 60000)
  for (const player of [actor, opponent]) session.stopInputs.push(synchronizePlayerAttributes(player.bot))
  const catalog = await fixtureJson(context, '/adaptqa catalog c1', 'CATALOG c1')
  const live = new Map(catalog.skills.flatMap(skill => skill.adaptations.map(adaptation => [adaptation.name, adaptation])))
  const joinedTick = (await session.snapshot()).chronos.serverTick
  await context.waitUntil(async () => (await session.snapshot()).chronos.serverTick > joinedTick + 60,
    { label: 'actors are past the join invulnerability window', timeoutMs: 20000, intervalMs: 250 })
  state = { session, live }
  states.set(key, state)
  return state
}

/** Sets the fixture arena up once for these actors and stages both on it, for a module that proves its cases there. */
export async function enterArena(ctx) {
  await ensureState(ctx)
  await ctx.context.command('/adaptqa stage agility', /^ADAPT_QA STAGE agility$/, 60000)
}

/** Why an adaptation cannot be exercised on this server, or null. */
export async function blockedReason(id, state, testCase) {
  const { session, live } = state
  if (testCase.clientOnly) return testCase.clientOnly
  if (testCase.integration && session.absentIntegrations.has(testCase.integration)) return session.absentIntegrations.get(testCase.integration)
  const version = session.versionCatalog.get(id)
  if (version?.status === 'disabled') return `disabled on this Minecraft version: ${version.reason}`
  if (!live.has(id)) {
    const specification = (await loadAdaptationMatrix()).find(candidate => candidate.name === id)
    const availability = specification?.availability
    if (availability?.kind === 'plugin') return `needs the ${availability.plugin} plugin, not installed on this server`
    if (availability?.kind === 'feature') return `needs engine feature ${availability.feature}, which this server lacks`
    return 'adaptation is absent from the live catalog'
  }
  return null
}

async function logStartOf(context) {
  const directory = context.report?.server?.directory
  if (!directory) return undefined
  try { return await logPosition(join(directory, 'logs/latest.log')) } catch { return undefined }
}

function unavailable(id, label, level, reason) {
  return { id, label, level, applicable: false, reason, observed: null, control: null, feedback: null, verify: null, errors: [] }
}

/**
 * Runs the activation case of one adaptation once at `level` (0 runs only the unlearned control) and returns what happened.
 * Pass `unlearned` (the `control` of an earlier result for the same adaptation) to skip re-running the control, and `field` (an earlier `observed.field`) to measure the same quantity. `preserve` learns this adaptation without unlearning the others the caller set up; `keepLearned` leaves it learned afterwards so the caller can probe lingering state and must reset itself.
 * Never throws for case failures; they appear in verify, feedback and errors. Returns applicable false with a reason when the case cannot run here.
 */
export async function measureAdaptation(ctx, adaptationId, { level, label = `level ${level}`, unlearned, field, preserve = false, keepLearned = false } = {}) {
  const testCase = behaviorCases.get(adaptationId)
  if (!testCase) return unavailable(adaptationId, label, level, 'no activation case')
  const state = await ensureState(ctx)
  const { session } = state
  const blocked = await blockedReason(adaptationId, state, testCase)
  if (blocked) return unavailable(adaptationId, label, level, blocked)
  const specification = (await loadAdaptationMatrix()).find(candidate => candidate.name === adaptationId)
  const maxLevel = state.live.get(adaptationId).maxLevel
  if (!Number.isInteger(level) || level < 0 || level > maxLevel) throw new Error(`${adaptationId}: level ${level} outside 0..${maxLevel}`)
  if (level >= 1 && !preserve && state.lastLearned === adaptationId && typeof ctx.qa?.reset === 'function') await ctx.qa.reset(ctx.actor)
  state.lastLearned = level >= 1 ? adaptationId : state.lastLearned
  const logStart = await logStartOf(ctx.context)
  const current = {}
  session.windowTrace.entries.length = 0
  let control = unlearned
  if (!control) {
    await session.awaitReadiness(current)
    const checks = []
    const phase = await runControlPhase(session, adaptationId, testCase, { current, check: (ok, message) => { if (!ok) checks.push(message) } })
    control = {
      executed: true, setupOk: Boolean(phase.baseline && phase.unlearned) && !failedResult(phase.unlearnedResult), unlearnedResult: phase.unlearnedResult, unlearned: phase.unlearned, baseline: phase.baseline, checks,
      soundLeak: phase.soundLeak, particleLeak: phase.particleLeak, sounds: phase.sounds, particles: phase.particles,
      quantity: effectSize(testCase, { baseline: phase.baseline, snapshot: phase.unlearned, unlearnedResult: phase.unlearnedResult, activeResult: phase.unlearnedResult })?.value ?? null,
    }
  }
  if (level === 0) {
    const runtime = logStart ? await errorsSince(logStart) : { errors: [] }
    return {
      id: adaptationId, label, level, maxLevel, applicable: true, reason: null,
      observed: { level, quantity: control.quantity, kind: null, field: null, unmeasurableReason: null, result: control.unlearnedResult, measurements: null },
      control, feedback: { sounds: control.sounds ?? [], particles: control.particles ?? [], soundMatched: control.soundLeak, particleMatched: control.particleLeak, absentBy: null, errors: [] },
      verify: { ran: false, ok: control.checks.length === 0, message: control.checks.join('; ') || null, assertions: [], measurements: null },
      errors: runtime.errors,
    }
  }
  const phase = await runActivePhase(session, adaptationId, level, testCase, specification, control, { current, logStart, lenient: true, preserve, keepLearned })
  const measurements = phase.verification?.measurements ?? (testCase.verify ? { unlearned: control.unlearnedResult, active: phase.activeResult } : phase.result.measurements)
  const size = effectSize(testCase, { baseline: phase.baseline, snapshot: phase.active, unlearnedResult: control.unlearnedResult, activeResult: phase.activeResult, measurements, field })
  const checksFailed = phase.checks
  const verifyFailure = phase.verifyError ?? phase.pollTimedOut ?? null
  return {
    id: adaptationId, label, level, maxLevel, applicable: true, reason: null,
    observed: { level, quantity: size?.value ?? null, kind: size?.kind ?? null, field: size?.field ?? null, unmeasurableReason: size ? null : quantityReason(testCase, measurements), result: phase.activeResult, measurements },
    control,
    feedback: { ...phase.feedback, errors: phase.feedbackErrors },
    verify: {
      ran: Boolean(testCase.verify), ok: verifyFailure === null && checksFailed.length === 0,
      message: verifyFailure ?? (checksFailed.join('; ') || null),
      assertions: phase.result.behavior.assertions, measurements: phase.verification?.measurements ?? null,
    },
    errors: phase.result.runtime?.errors ?? [],
  }
}

function tail(ctx) {
  const transcript = typeof ctx.qa?.transcript === 'function' ? ctx.qa.transcript() : ctx.qa?.transcript
  return Array.isArray(transcript) ? transcript.slice(-20) : transcript ?? null
}

function summarize(run) {
  return {
    level: run.level, quantity: run.observed?.quantity ?? null, kind: run.observed?.kind ?? null, field: run.observed?.field ?? null, verifyOk: run.verify?.ok, verifyMessage: run.verify?.message,
    soundMatched: run.feedback?.soundMatched, particleMatched: run.feedback?.particleMatched, errors: run.errors, measurements: run.observed?.measurements,
  }
}

function maxLevelProblems(max, testCase) {
  const problems = []
  if (!max.verify.ok) problems.push(`verify at level ${max.level}: ${max.verify.message}`)
  if (max.control.checks.length) problems.push(`unlearned control: ${max.control.checks.join('; ')}`)
  if (!max.feedback.absentBy) {
    if (testCase.sound && max.feedback.soundMatched === false) problems.push('declared sound packet not received')
    if (testCase.particle && !max.feedback.particleAbsentBy && !testCase.particleOptional && max.feedback.particleMatched === false) problems.push('declared particle packet not received')
  }
  if (testCase.rig && max.feedback.rigMatched === false) problems.push('declared display rig not spawned near the actors')
  if (max.feedback.errors?.length) problems.push(...max.feedback.errors)
  if (max.errors.length) problems.push(`${max.errors.length} server errors`)
  return problems
}

/** Proves one adaptation: unlearned control, max level assertions, and level scaling where a quantity is measurable. */
export async function prove(entry, ctx) {
  const id = entry.id
  const testCase = behaviorCases.get(id)
  if (!testCase) return { status: 'fail', evidence: { reason: 'no activation case', id, handlerFile: null } }
  const runs = []
  let controlHandle
  try {
    const state = await ensureState(ctx)
    const blocked = await blockedReason(id, state, testCase)
    if (blocked) return { status: 'blocked', evidence: { reason: blocked, id } }
    const maxLevel = state.live.get(id).maxLevel
    const plan = selectLevels(maxLevel)
    const max = await measureAdaptation(ctx, id, { level: maxLevel, label: 'max' })
    runs.push(max)
    controlHandle = max.control
    const problems = maxLevelProblems(max, testCase)
    const scaling = { measurable: max.observed.quantity !== null && maxLevel > 1, kind: max.observed.kind, field: max.observed.field, unmeasurableReason: max.observed.quantity === null ? max.observed.unmeasurableReason : maxLevel === 1 ? 'max level is 1' : null, levels: plan.levels, values: { control: controlHandle.quantity, [maxLevel]: max.observed.quantity }, monotonic: null }
    if (scaling.measurable) {
      scaling.trials = {}
      scaling.explanations = {}
      const floor = controlHandle.quantity ?? 0
      for (const level of plan.levels.filter(candidate => candidate !== maxLevel)) {
        const trials = []
        let best
        for (let attempt = 0; attempt < TRIALS; attempt++) {
          const run = await measureAdaptation(ctx, id, { level, label: level === 1 ? 'L1' : 'mid', unlearned: controlHandle, field: max.observed.field })
          runs.push(run)
          trials.push(run.observed.quantity)
          if (run.errors.length) problems.push(`${run.errors.length} server errors at level ${level}`)
          if (!best || (run.observed.quantity ?? -Infinity) > (best.observed.quantity ?? -Infinity)) best = run
          if ((run.observed.quantity ?? -Infinity) > floor + tolerance(run.observed.quantity ?? 0, floor)) break
        }
        scaling.values[level] = best.observed.quantity
        scaling.trials[level] = trials
        if (best.observed.quantity === null || best.observed.quantity <= floor) scaling.explanations[level] = best.verify.message ?? best.observed.unmeasurableReason ?? `no change from the control after ${trials.length} trials`
      }
      const seriesOf = () => [{ level: 0, value: controlHandle.quantity ?? 0 }, ...plan.levels.map(level => ({ level, value: scaling.values[level] }))]
      scaling.monotonic = checkMonotonic(seriesOf())
      scaling.remeasured = []
      for (let round = 0; round < RETRY_ROUNDS && !scaling.monotonic.ok; round++) {
        const ordered = seriesOf()
        const violating = ordered.slice(1).find((point, index) => Number.isFinite(point.value) && Number.isFinite(ordered[index].value) && point.level !== 0 && point.value < ordered[index].value - tolerance(point.value, ordered[index].value))
        if (!violating) break
        const run = await measureAdaptation(ctx, id, { level: violating.level, label: `retry level ${violating.level}`, unlearned: controlHandle, field: max.observed.field })
        runs.push(run)
        scaling.remeasured.push({ level: violating.level, before: violating.value, after: run.observed.quantity })
        if (run.errors.length) problems.push(`${run.errors.length} server errors at level ${violating.level}`)
        if ((run.observed.quantity ?? -Infinity) > violating.value) scaling.values[violating.level] = run.observed.quantity
        scaling.monotonic = checkMonotonic(seriesOf())
      }
      if (!scaling.monotonic.ok) problems.push(`scaling: ${scaling.monotonic.violations.join('; ')}`)
    }
    const evidence = {
      id, maxLevel, control: { ...controlComparison(max), quantity: controlHandle.quantity, checks: controlHandle.checks, result: controlHandle.unlearnedResult },
      scaling, runs: runs.map(summarize), expected: scaling.measurable ? 'control < L1 <= mid <= max' : 'unlearned control absent, max level verify and declared feedback present, no server errors',
      handlerFile: behaviorSources.get(id),
    }
    if (!problems.length) return { status: 'pass', evidence: { ...evidence, assertions: max.verify.assertions, feedback: max.feedback } }
    return { status: 'fail', evidence: { ...evidence, reason: problems.join('; '), problems, packetsSeen: { sounds: max.feedback.sounds, particles: max.feedback.particles }, verifyMessage: max.verify.message, serverErrors: runs.flatMap(run => run.errors), qaTranscriptTail: tail(ctx) } }
  } catch (error) {
    ctx.context.signal?.throwIfAborted()
    return { status: 'fail', evidence: { id, reason: `case threw: ${error.message}`, stack: error.stack, runs: runs.map(summarize), serverErrors: runs.flatMap(run => run.errors), qaTranscriptTail: tail(ctx) } }
  }
}

/** Removes the packet observers and input synchronisers installed for the run and clears the fixture's adaptation state. */
export async function teardown(ctx) {
  const used = sessions.size > 0
  for (const session of sessions) session.dispose()
  sessions.clear()
  states.clear()
  if (used && ctx?.context && !ctx.context.signal?.aborted) {
    try { await ctx.context.command('/adaptqa cleanup', /^ADAPT_QA CLEANUP$/, 15000) } catch { /* fixture already gone */ }
  }
}
