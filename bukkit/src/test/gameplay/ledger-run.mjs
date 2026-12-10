import { randomBytes } from 'node:crypto'
import { existsSync, readFileSync } from 'node:fs'
import { mkdir, rename, writeFile } from 'node:fs/promises'
import { loadavg } from 'node:os'
import { join } from 'node:path'
import { pathToFileURL } from 'node:url'
import { BOT_LANE, PROJECT, controlProblem, hashAll, loadItems, loadLedger, loadResults, reportsDir, resultsDir, select } from './ledger-plan.mjs'
import { KIND_MODULES, UI_LANE } from './ledger-sources.mjs'
import { UNSUPPORTED, createIsolation } from './ledger-isolation.mjs'
import { errorsSince, logPosition } from './runtime-log.mjs'
import { drainClicks } from './vanilla-clicks.mjs'
import { caseScope, guardContext } from './case-scope.mjs'
import { lookupScenario, proofAsserts, pythonRegex } from './ledger-beats.mjs'

const STATUSES = new Set(['pass', 'fail', 'blocked'])

export const reportName = id => id.replace(/[^A-Za-z0-9._-]/g, '_')

/** A pass stands only with a valid negative control (controlProblem); any other pass becomes a fail naming why. */
export function enforceControl(outcome) {
  if (outcome?.status !== 'pass') return outcome
  const problem = controlProblem(outcome.evidence?.control)
  if (problem === null) return outcome
  return { status: 'fail', evidence: { ...(outcome.evidence ?? {}), reason: problem, refusedPass: true } }
}

/** A scenario can require a positive observation in the control take. */
export function enforceScenarioControl(outcome, scenario) {
  if (outcome?.status !== 'pass' || !scenario) return outcome
  const invalid = proofAsserts(scenario).find((assertion, index) => assertion.controlMatch !== undefined
    && !pythonRegex(assertion.controlMatch).test(outcome.evidence?.controlRun?.asserts?.[index]?.after ?? ''))
  if (!invalid) return outcome
  return { status: 'fail', evidence: { ...outcome.evidence, reason: `control did not establish: ${invalid.text}` } }
}

const errorEvidence = error => ({ message: error?.message ?? String(error), name: error?.name, stack: error?.stack })

async function writeAtomic(file, value) {
  const temporary = `${file}.${process.pid}.tmp`
  await writeFile(temporary, JSON.stringify(value, null, 2))
  await rename(temporary, file)
}

/** Imports the case module of a kind once; resolves to { module } or { reason } so one broken kind never stops the others. */
function moduleLoader(project) {
  const loaded = new Map()
  return kind => {
    if (!(kind in KIND_MODULES)) return Promise.resolve({ reason: `unknown ledger kind: ${kind}` })
    const path = KIND_MODULES[kind]
    if (path === null) return Promise.resolve({ reason: `${kind} entries are proven by the real-client lane (${UI_LANE}), not by ledger-run` })
    if (!loaded.has(path)) {
      const absolute = join(project, path)
      loaded.set(path, existsSync(absolute)
        ? import(pathToFileURL(absolute).href).then(module => ({ module, path }), error => ({ reason: `case module ${path} failed to load: ${error.stack ?? error}` }))
        : Promise.resolve({ reason: `case module ${path} does not exist` }))
    }
    return loaded.get(path).then(result => {
      if (!result.module) return result
      if (typeof result.module.prove !== 'function') return { reason: `case module ${path} exports no prove()` }
      if (Array.isArray(result.module.kinds) && !result.module.kinds.includes(kind)) return { reason: `case module ${path} does not declare kind ${kind}` }
      return result
    })
  }
}

function withTimeout(promise, timeoutMs, abort) {
  let timer
  const timeout = new Promise((_, reject) => {
    timer = setTimeout(() => {
      const error = new Error(`Case timed out after ${timeoutMs} ms`)
      error.name = 'CaseTimeout'
      abort.abort(error)
      reject(error)
    }, timeoutMs)
  })
  return Promise.race([promise, timeout]).finally(() => clearTimeout(timer))
}

/**
 * Bots go back to the world of the case's module before every case: the spots marked after that module's first case
 * (any outcome but a timeout) and after each of its passes, or the spots the bots joined at before any case of it ran.
 * The actor stands on its spot (the fixture arena's centre there), the opponent waits off to the side (ledger-isolation
 * PARK), and `clean` clears the arena around the actor. A case that strands a bot elsewhere, dead, mounted or in a
 * window, or leaves blocks and entities behind, cannot carry that into the next case. Resolves to null when the server's
 * fixture lacks `/adaptqa home`.
 */
export async function createHomes(isolation, roles, warn) {
  if (!isolation) return null
  const bots = [roles.operator, roles.actor, roles.opponent].filter(Boolean)
  let joined
  try {
    joined = await isolation.mark(bots)
  } catch (error) {
    if (!UNSUPPORTED.test(error?.message ?? '')) throw error
    warn(`fixture has no /adaptqa home; cases start where the previous case left the bots (${error.message})`)
    return null
  }
  const byModule = new Map()
  return {
    joined,
    restore: path => isolation.restore(byModule.get(path) ?? joined, roles, joined),
    clean: () => isolation.clean(),
    /** A module whose setup placed the bots (the masterwork cases enter the fixture arena) keeps that as its home. */
    async adopt(path) {
      byModule.set(path, await isolation.mark(bots))
    },
    async settle(path, outcome) {
      if (byModule.has(path) ? outcome.status !== 'pass' : outcome.evidence?.reason === 'timeout') return
      try {
        byModule.set(path, await isolation.mark(bots))
      } catch (error) {
        warn(`could not mark the bots after a ${path} case: ${error?.message ?? error}`)
      }
    },
  }
}

export async function runLedger(context, { project = PROJECT, qaFactory, isolationFactory = createIsolation,
  caseTimeoutMs = Number(process.env.ADAPT_PROOF_CASE_TIMEOUT_MS || 120000) } = {}) {
  const idsFile = context.options?.command
  context.expect(idsFile && existsSync(idsFile), `Ledger ids file missing: ${idsFile}`)
  const runId = process.env.ADAPT_PROOF_RUN_ID || new Date().toISOString().replace(/[:.]/g, '-')
  const shard = process.env.ADAPT_PROOF_SHARD || '1'
  const ledger = loadLedger(project)
  const items = loadItems(project)
  const requested = readFileSync(idsFile, 'utf8').split('\n').map(line => line.trim()).filter(Boolean)
  const unknown = requested.filter(id => !ledger.has(id))
  context.expect(unknown.length === 0, `Ids not in the ledger: ${unknown.slice(0, 10).join(', ')}`, unknown)
  const hashes = await hashAll(requested, ledger, { project, items })
  const platform = process.env.ADAPT_PROOF_PLATFORM || null
  const lanes = new Map()
  const { run, skipped } = select({ ledger, results: loadResults(resultsDir(project), lanes), hashes, ids: requested,
    current: platform ? { platform, lane: BOT_LANE } : null, lanes })
  for (const { id, reason } of skipped) process.stderr.write(`[SKIP] ${id}: ${reason}\n`)

  const resultsFile = join(resultsDir(project), `${runId}-shard-${shard}.json`)
  const reportRoot = reportsDir(project, runId)
  await mkdir(resultsDir(project), { recursive: true })
  await mkdir(reportRoot, { recursive: true })
  let previous = {}
  try { previous = JSON.parse(readFileSync(resultsFile, 'utf8')).results ?? {} } catch { previous = {} }
  const shardResults = { runId, shard: Number(shard), results: previous }
  context.report.proof = { runId, shard, resultsFile, reportDirectory: reportRoot, requested: requested.length, run: run.length, skipped: skipped.length }
  process.stderr.write(`[INFO] Proof run ${runId} shard ${shard}: ${run.length} to run, ${skipped.length} skipped; results ${resultsFile}\n`)
  if (!run.length) return

  // a case's leftover polling (sleep, waitUntil, command) stops when the case is aborted, not when the run is (case-scope.mjs)
  guardContext(context)
  const qa = (qaFactory ?? (await import('./ledger-qa.mjs')).createQa)(context)
  const suffix = randomBytes(4).toString('hex')
  const actor = await context.connectActor(`AQAp${suffix}`)
  const opponent = await context.connectActor(`AQAq${suffix}`)
  const serverLog = join(context.report.server.directory, 'logs/latest.log')
  const base = { context, actor, opponent, qa, ledger, project }
  const homes = await createHomes(isolationFactory?.(context), { operator: context.bot, actor: actor.bot, opponent: opponent.bot },
    line => process.stderr.write(`[WARN] ${line}\n`))

  const load = moduleLoader(project)
  const prepared = new Map()
  async function prepare(kind) {
    const result = await load(kind)
    if (!result.module) return result
    if (!prepared.has(result.path)) {
      prepared.set(result.path, (async () => {
        if (typeof result.module.setup !== 'function') return result
        try {
          await result.module.setup({ ...base, log: line => process.stderr.write(`[SETUP] ${line}\n`) })
          if (homes) await homes.adopt(result.path)
          return result
        } catch (error) {
          return { ...result, setupError: error }
        }
      })())
    }
    return prepared.get(result.path)
  }

  const failed = []
  try {
    for (const id of run) {
      context.signal.throwIfAborted()
      const entry = ledger.get(id)
      const started = Date.now()
      const loadAtStart = loadavg()[0]
      const reportDir = join(reportRoot, reportName(id))
      const lines = []
      const log = line => { lines.push(`${new Date().toISOString()} ${line}`); process.stderr.write(`[LOG] ${id}: ${line}\n`) }
      let position
      try { position = await logPosition(serverLog) } catch { position = undefined }
      const serverErrorsSince = async () => position ? (await errorsSince(position)).errors : []
      drainClicks()
      let outcome
      const loaded = await prepare(entry.kind)
      if (!loaded.module) outcome = { status: 'blocked', evidence: { reason: loaded.reason } }
      else if (loaded.setupError) outcome = { status: 'fail', evidence: { reason: `setup of ${loaded.path} threw`, error: errorEvidence(loaded.setupError) } }
      else {
        const abort = new AbortController()
        let proving
        try {
          await mkdir(reportDir, { recursive: true })
          if (homes) for (const line of await homes.restore(loaded.path)) log(`home ${JSON.stringify(line)}`)
          await qa.reset(actor)
          await qa.reset(opponent)
          if (homes) log(`clean ${JSON.stringify(await homes.clean())}`)
          const ctx = { ...base, reportDir, log, errorsSince: serverErrorsSince, signal: AbortSignal.any([context.signal, abort.signal]) }
          proving = caseScope.run({ id, signal: ctx.signal }, () => Promise.resolve().then(() => loaded.module.prove(entry, ctx)))
          const moduleTimeout = typeof loaded.module.timeoutMs === 'function' ? Number(loaded.module.timeoutMs(entry)) : 0
          outcome = await withTimeout(proving, Math.max(caseTimeoutMs, Number.isFinite(moduleTimeout) ? moduleTimeout : 0), abort)
          if (!STATUSES.has(outcome?.status)) outcome = { status: 'fail', evidence: { reason: 'prove() returned no valid status', returned: outcome } }
          outcome = enforceControl(outcome)
          if (entry.kind === 'mutation' && outcome.status === 'pass' && outcome.evidence?.controlRun) {
            outcome = enforceScenarioControl(outcome, lookupScenario(project, entry).scenario)
          }
        } catch (error) {
          const reason = error?.reason ?? { CaseTimeout: 'timeout', IsolationFault: 'harness fault (isolation)' }[error?.name] ?? 'harness fault (prove threw)'
          outcome = { status: 'fail', evidence: { reason, error: errorEvidence(error), ...(error?.found ? { found: error.found } : {}) } }
          if (error?.name === 'CaseTimeout' && proving) {
            // A timed-out case keeps its bots busy until it sees the abort; let it unwind so it cannot act inside the next case.
            let settleTimer
            const settled = await Promise.race([proving.then(() => true, () => true),
              new Promise(resolve => { settleTimer = setTimeout(() => resolve(false), 30000) })])
            clearTimeout(settleTimer)
            outcome.evidence.unwound = settled
          }
        }
        if (homes && proving) await homes.settle(loaded.path, outcome)
      }
      let serverErrors
      try { serverErrors = await serverErrorsSince() } catch (error) { serverErrors = [`server log unreadable: ${error.message}`] }
      const finishedAt = new Date().toISOString()
      const duration = Date.now() - started
      const reportFile = join(reportRoot, `${reportName(id)}.json`)
      // every right click the case's bots attempted: target, whether it went out, the packets (vanilla-clicks.mjs); a case
      // that passed although one of its clicks was never sent proved nothing
      const clicks = drainClicks()
      const dropped = clicks.find(click => !click.sent)
      if (dropped && outcome.status === 'pass') {
        outcome = { status: 'fail', evidence: { ...(outcome.evidence ?? {}), reason: `harness: click not sent: ${dropped.intended} (${dropped.distance ?? '?'} blocks): ${dropped.reason}` } }
      }
      const evidence = { ...(outcome.evidence ?? {}), ...(outcome.status === 'fail' && serverErrors.length ? { serverErrors } : {}) }
      if (outcome.status !== 'pass' && !evidence.reason) evidence.reason = evidence.error?.message ?? 'case module gave no reason (fix the case)'
      await writeAtomic(reportFile, { id, kind: entry.kind, runId, shard: Number(shard), status: outcome.status, code_hash: hashes.get(id),
        platform, lane: BOT_LANE, duration, finishedAt, entry, evidence, serverErrors, clicks, log: lines })
      shardResults.results[id] = { id, status: outcome.status, platform, lane: BOT_LANE, evidence, code_hash: hashes.get(id), report: reportFile, duration, finishedAt, load: { start: loadAtStart, end: loadavg()[0] } }
      await writeAtomic(resultsFile, shardResults)
      if (outcome.status === 'fail') failed.push(id)
      const label = { pass: 'PASS', fail: 'FAIL', blocked: 'BLOCKED' }[outcome.status]
      const reason = outcome.status === 'pass' ? '' : `: ${evidence.reason ?? evidence.error?.message ?? 'see report'}`
      process.stderr.write(`[${label}] ${id}${reason} (${duration} ms)\n`)
    }
  } finally {
    for (const result of await Promise.all(prepared.values())) {
      if (result.module && !result.setupError && typeof result.module.teardown === 'function') {
        try { await result.module.teardown({ ...base, log: line => process.stderr.write(`[TEARDOWN] ${line}\n`) }) } catch (error) {
          process.stderr.write(`[WARN] teardown of ${result.path} failed: ${error.stack ?? error}\n`)
        }
      }
    }
  }
  context.expect(failed.length === 0, `${failed.length} ledger ids failed`, failed)
}

export default {
  name: 'ledger-run',
  description: 'Proves every ledger id named in the --command ids file and records per-id results under build/proof',
  run: context => runLedger(context),
}
