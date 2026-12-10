import { createHash } from 'node:crypto'
import { existsSync, mkdirSync, readFileSync, readdirSync, writeFileSync } from 'node:fs'
import { join, resolve } from 'node:path'
import { fileURLToPath, pathToFileURL } from 'node:url'
import { isDeepStrictEqual } from 'node:util'
import { absenceTable, isAbsence, isModdedRow } from './ledger-absence.mjs'
import { handlerText, jsonRow, memberText, mutationPair, normalizeSkill, sources as entrySources } from './ledger-sources.mjs'

export const PROJECT = resolve(fileURLToPath(new URL('../../../..', import.meta.url)))

export const ledgerPath = project => process.env.ADAPT_PROOF_LEDGER || join(project, 'build/proof/ledger.json')
export const itemsPath = project => process.env.ADAPT_PROOF_ITEMS || join(project, 'build/proof/items.json')
export const resultsDir = project => join(project, 'build/proof/results')
export const reportsDir = (project, runId) => join(project, 'build/proof/reports', runId)

/** Ledger entries as a Map id -> entry, in ledger order. */
export function loadLedger(project = PROJECT) {
  return new Map(JSON.parse(readFileSync(ledgerPath(project), 'utf8')).map(entry => [entry.id, entry]))
}

export function loadItems(project = PROJECT) {
  const file = itemsPath(project)
  return existsSync(file) ? JSON.parse(readFileSync(file, 'utf8')) : { items: [] }
}

/** sha256 over "path\0" + bytes per repo-relative piece in sorted order; "file#key" hashes that key's JSON row, "file@key" that key's handler text; missing contributes "<missing>". */
export function hashFiles(project, files, cache = new Map()) {
  const hash = createHash('sha256')
  for (const file of [...new Set(files)].sort()) {
    if (!cache.has(file)) {
      const at = file.indexOf('#')
      const handler = at < 0 ? file.indexOf('@') : -1
      const member = at < 0 && handler < 0 ? file.indexOf('!') : -1
      const cut = [at, handler, member].find(index => index >= 0)
      const absolute = join(project, cut === undefined ? file : file.slice(0, cut))
      let bytes
      try { bytes = readFileSync(absolute) } catch { bytes = null }
      if (bytes !== null && member >= 0) {
        const names = file.slice(member + 1).split(',').filter(Boolean)
        bytes = Buffer.from(memberText(bytes.toString('utf8'), names))
      }
      if (bytes !== null && handler >= 0) {
        const text = handlerText(bytes.toString('utf8'), file.slice(handler + 1))
        bytes = text === null ? null : Buffer.from(text)
      }
      if (bytes !== null && at >= 0) {
        let row
        try { row = jsonRow(JSON.parse(bytes.toString('utf8')), file.slice(at + 1)) } catch { row = undefined }
        bytes = row === undefined ? null : Buffer.from(JSON.stringify(row))
      }
      cache.set(file, bytes)
    }
    const bytes = cache.get(file)
    hash.update(`${file}\0`)
    hash.update(bytes ?? '<missing>')
  }
  return hash.digest('hex')
}

/** Code hash of one entry: { hash, files }. opts: { project, items, ledger, sources?, cache? }. */
export async function codeHashDetail(entry, opts = {}) {
  const project = opts.project ?? PROJECT
  const resolved = await (opts.sources ?? entrySources)(entry, { project, items: opts.items, ledger: opts.ledger })
  const files = [...new Set([...resolved.production, ...resolved.cases])].sort()
  const key = files.join('\n')
  const memo = opts.memo
  if (memo?.has(key)) return { hash: memo.get(key), files }
  const hash = hashFiles(project, files, opts.cache)
  memo?.set(key, hash)
  return { hash, files }
}

export async function codeHash(entry, opts = {}) {
  return (await codeHashDetail(entry, opts)).hash
}

/** Current hash of every id: Map id -> hash. File reads and identical file sets are computed once. */
export async function hashAll(ids, ledger, { project = PROJECT, items = loadItems(project) } = {}) {
  const cache = new Map()
  const memo = new Map()
  const hashes = new Map()
  for (const id of ids) {
    const entry = ledger.get(id)
    if (entry) hashes.set(id, await codeHash(entry, { project, items, ledger, cache, memo }))
  }
  return hashes
}

const finishedTime = result => {
  const value = typeof result?.finishedAt === 'number' ? result.finishedAt : Date.parse(result?.finishedAt ?? '')
  return Number.isFinite(value) ? value : -Infinity
}

/** Shards written by the real-client lanes (proof_lane.py, proof_modded_lane.py); the bot lanes number theirs. */
const CLIENT_SHARDS = new Set(['client', 'modded'])

/**
 * Merges every <dir>/*.json results file (tmp files and unreadable files ignored): Map id -> latest result by finishedAt.
 * A bot-lane result that is not a pass never replaces an id whose latest client-lane result is a strict pass.
 */
export function loadResults(dir, lanes = null) {
  const merged = new Map()
  const client = new Map()
  if (!existsSync(dir)) return merged
  for (const name of readdirSync(dir).filter(file => file.endsWith('.json')).sort()) {
    let parsed
    try { parsed = JSON.parse(readFileSync(join(dir, name), 'utf8')) } catch { continue }
    const clientLane = CLIENT_SHARDS.has(String(parsed?.shard))
    for (const [id, result] of Object.entries(parsed?.results ?? {})) {
      const current = merged.get(id)
      const entry = { ...result, id, file: join(dir, name) }
      if (lanes) {
        const laned = { ...entry, lane: resultLane(result, parsed?.shard), platform: result.platform ?? null }
        const key = laneKey(laned)
        if (!lanes.has(id)) lanes.set(id, new Map())
        const seen = lanes.get(id).get(key)
        if (!seen || finishedTime(result) >= finishedTime(seen)) lanes.get(id).set(key, laned)
      }
      if (!current || finishedTime(result) >= finishedTime(current)) merged.set(id, entry)
      const shown = client.get(id)
      if (clientLane && (!shown || finishedTime(result) >= finishedTime(shown))) client.set(id, entry)
    }
  }
  for (const [id, shown] of client) {
    const latest = merged.get(id)
    if (latest !== shown && latest.status !== 'pass' && shown.status === 'pass' && controlProblem(shown.evidence?.control) === null) {
      merged.set(id, shown)
    }
  }
  return merged
}

export const BOT_LANE = 'bot'
export const CLIENT_LANE = 'client'
export const MODDED_LANE = 'modded'

/** The lane of a result: its recorded lane, else the one its shard names (client and modded lane files, numbered bot shards). */
export const resultLane = (result, shard) => result?.lane ?? (CLIENT_SHARDS.has(String(shard)) ? String(shard) : BOT_LANE)

/** Key of a platform and lane; a result recorded before platforms were kept has platform "?". */
export const laneKey = ({ platform, lane }) => `${platform ?? '?'}/${lane}`

const HARNESS_LANES = { 'real-client': CLIENT_LANE, modded: MODDED_LANE }
const harnessLane = entry => HARNESS_LANES[entry?.harness] ?? BOT_LANE
const moddedAbsence = entry => isAbsence(entry) && isModdedRow(absenceTable()[entry.id])

/**
 * The one place that says which ids need more than one platform or lane. Each rule maps an entry to the
 * {lane, platform} pairs it must pass on (platform null: any), or null when it does not apply.
 * The ledger's platforms field covers the race ids (a race id with no field would need Paper and Folia); the others are not recorded in the ledger.
 */
export const MULTI_PLATFORM_RULES = Object.freeze([
  { rule: 'ledger-platforms', lanes: entry => Array.isArray(entry.platforms) && entry.platforms.length > 1
    ? entry.platforms.map(platform => ({ lane: harnessLane(entry), platform })) : null },
  { rule: 'bp_supply_line', lanes: entry => String(entry.id).endsWith('#bp_supply_line')
    ? ['paper', 'spigot'].map(platform => ({ lane: BOT_LANE, platform })) : null },
  { rule: 'modded-and-bukkit-absence', lanes: entry => entry.harness === 'modded'
    && ((isAbsence(entry) && !moddedAbsence(entry)) || /#(guard_villager_trade|gl_trade)$/.test(String(entry.id)))
    ? [{ lane: MODDED_LANE, platform: null }, { lane: BOT_LANE, platform: 'paper' }] : null },
])

/** { rule, lanes } for an entry needed on more than one platform or lane, else null. */
export function multiPlatform(entry) {
  for (const { rule, lanes } of MULTI_PLATFORM_RULES) {
    const required = entry ? lanes(entry) : null
    if (required && required.length > 1) return { rule, lanes: required }
  }
  return null
}

/**
 * Whether a result stands for the platform/lane `current` of a multi-platform id: same lane and platform. A result that
 * recorded no platform stands only where the id needs exactly one platform on that lane.
 */
export function standsFor(result, required, current) {
  if (result.lane !== current.lane) return false
  if (result.platform) return result.platform === (current.platform ?? result.platform)
  return required.filter(item => item.lane === result.lane).length === 1
}

export const NO_CONTROL_REASON = 'no differing negative control (pass refused)'
export const SETUP_FAILED_REASON = 'control invalid: setup failed'
export const NO_DIFFERENCE_REASON = 'control invalid: no measured difference'

export const ABSENT = 'absent'

const unobserved = value => value === null || value === undefined || value instanceof Error
  || (typeof value === 'object' && !Array.isArray(value) && Object.hasOwn(value, 'error'))

/** A snapshot that proves an absent metric was really absent: it succeeded, is complete, and holds every field the case's setup required. */
const provesAbsence = snapshot => typeof snapshot === 'object' && snapshot !== null && snapshot.ok === true && snapshot.complete === true
  && Array.isArray(snapshot.required) && Array.isArray(snapshot.fields) && snapshot.required.every(field => snapshot.fields.includes(field))

/** A side whose value was read from absence (the value 'absent', or the side listed in control.absent) needs control.snapshots[side] to prove it. */
const observedSide = (control, side) => {
  if (unobserved(control[side])) return false
  const inferred = control[side] === ABSENT || (Array.isArray(control.absent) && control.absent.includes(side))
  return !inferred || provesAbsence(control.snapshots?.[side])
}

/**
 * Why a negative control cannot back a pass, or null when it can: it ran, its setup completed, it names one measure, both
 * sides observed a value of that measure (an absent value only with a complete snapshot), and the two values differ.
 */
export function controlProblem(control) {
  if (typeof control !== 'object' || control === null || control.ran !== true) return NO_CONTROL_REASON
  if (control.setupOk !== true) return SETUP_FAILED_REASON
  if (typeof control.measure !== 'string' || !control.measure || !observedSide(control, 'positive') || !observedSide(control, 'negative')) return NO_DIFFERENCE_REASON
  if (control.differs !== true || isDeepStrictEqual(control.positive, control.negative)) return NO_DIFFERENCE_REASON
  return null
}

const controlled = result => controlProblem(result?.evidence?.control) === null

/**
 * Skip rule: a pass with a valid control (controlProblem) and an unchanged hash is skipped; --only-failed keeps fail/blocked
 * and passes without a valid control; --ids narrows the candidates. With `current` ({platform, lane}) and `lanes` (loadResults'
 * per-lane map), an id needed on more than one platform or lane (multiPlatform) is skipped only by a pass that ran there.
 */
export function select({ ledger, results = new Map(), hashes = new Map(), ids, onlyFailed = false, current = null, lanes = new Map() }) {
  const known = ledger instanceof Map ? ledger : new Map(ledger.map(entry => [entry.id, entry]))
  const candidates = ids?.length ? [...new Set(ids)] : [...known.keys()]
  const run = []
  const skipped = []
  for (const id of candidates) {
    const entry = known.get(id)
    if (current?.lane === BOT_LANE && moddedAbsence(entry)) {
      skipped.push({ id, reason: 'absence case belongs to the modded lane' })
      continue
    }
    let result = results.get(id)
    const multi = current && entry ? multiPlatform(entry) : null
    if (multi) {
      const here = [...(lanes.get(id) ?? new Map()).values()].filter(item => standsFor(item, multi.lanes, current))
      result = here.reduce((latest, item) => !latest || finishedTime(item) >= finishedTime(latest) ? item : latest, undefined)
    }
    if (!known.has(id)) skipped.push({ id, reason: 'not in ledger' })
    else if (onlyFailed && result?.status !== 'fail' && result?.status !== 'blocked' && !(result?.status === 'pass' && !controlled(result))) skipped.push({ id, reason: `only-failed: ${result?.status ?? 'never run'}` })
    else if (result?.status === 'pass' && controlled(result) && result.code_hash && result.code_hash === hashes.get(id)) skipped.push({ id, reason: 'pass, code unchanged' })
    else run.push(id)
  }
  return { run, skipped }
}

/** Shard key: one skill's ids share a shard; mutation lines go with their lead skill; skill-less ids by item or ui name. */
export function shardKey(entry) {
  if (entry.kind === 'mutation') return `skill:${normalizeSkill(mutationPair(entry.id).lead)}`
  if (entry.kind === 'ui') return `ui:${entry.id.replace(/^ui:/, '')}`
  if (entry.kind === 'item-interaction' && !entry.skill) return `item:${entry.item ?? entry.id.replace(/#.*$/, '')}`
  if (entry.skill) return `skill:${normalizeSkill(entry.skill.split('+')[0])}`
  return `id:${entry.id}`
}

/** Relative cost per entry: a mutation ability drives a full mutated line, items need a give and an interaction. */
export const WEIGHTS = { 'mutation-ability': 4, mutation: 3, 'mutation-upgrade': 3, 'item-interaction': 2, default: 1 }

export function weight(entry) {
  if (entry.kind === 'mutation' && entry.id.includes('/signature/')) return WEIGHTS['mutation-ability']
  return WEIGHTS[entry.kind] ?? WEIGHTS.default
}

/** Greedy key partition: heaviest key first onto the lightest shard; ids keep their input order within a shard. */
export function partition(ids, shardCount, ledger) {
  const known = ledger instanceof Map ? ledger : new Map(ledger.map(entry => [entry.id, entry]))
  const groups = new Map()
  for (const id of ids) {
    const entry = known.get(id)
    if (!entry) throw new Error(`Unknown ledger id: ${id}`)
    const key = shardKey(entry)
    if (!groups.has(key)) groups.set(key, { key, weight: 0, ids: new Set() })
    const group = groups.get(key)
    group.weight += weight(entry)
    group.ids.add(id)
  }
  const shards = Array.from({ length: shardCount }, (_, index) => ({ shard: index + 1, ids: [], keys: [], weight: 0, members: new Set() }))
  const ordered = [...groups.values()].sort((left, right) => right.weight - left.weight || left.key.localeCompare(right.key))
  for (const group of ordered) {
    const target = shards.reduce((best, shard) => shard.weight < best.weight ? shard : best)
    target.keys.push(group.key)
    target.weight += group.weight
    for (const id of group.ids) target.members.add(id)
  }
  const order = [...new Set(ids)]
  return shards.map(({ members, ...shard }) => ({ ...shard, ids: order.filter(id => members.has(id)) }))
}

function readIdsFile(file) {
  const text = readFileSync(file, 'utf8').trim()
  if (text.startsWith('[')) return JSON.parse(text).map(item => typeof item === 'string' ? item : item.id)
  return text.split('\n').map(line => line.trim()).filter(line => line && !line.startsWith('#'))
}

function parseArgs(args) {
  const options = { positional: [] }
  for (let index = 0; index < args.length; index++) {
    const arg = args[index]
    if (arg === '--only-failed') options.onlyFailed = true
    else if (arg.startsWith('--')) options[arg.slice(2).replace(/-([a-z])/g, (_, letter) => letter.toUpperCase())] = args[++index]
    else options.positional.push(arg)
  }
  return options
}

async function planCommand(options) {
  const [runDir] = options.positional
  if (!runDir || !options.ledgerIds) throw new Error('plan <runDir> --ledger-ids <file> --shards N [--only-failed] [--ids a,b] [--ids-file f] [--run-id id] [--platform paper|folia|spigot]')
  const shardCount = Number(options.shards ?? 1)
  if (!Number.isInteger(shardCount) || shardCount < 1) throw new Error(`Invalid --shards: ${options.shards}`)
  const ledger = loadLedger()
  const universe = options.ledgerIds === 'all' ? [...ledger.keys()] : readIdsFile(options.ledgerIds)
  const narrowed = [...(options.ids ? options.ids.split(',').filter(Boolean) : []), ...(options.idsFile ? readIdsFile(options.idsFile) : [])]
  const candidates = narrowed.length ? narrowed : universe
  const unknown = candidates.filter(id => !ledger.has(id))
  if (unknown.length) throw new Error(`Not in ledger (${unknown.length}): ${unknown.slice(0, 10).join(', ')}`)
  const hashes = await hashAll(candidates, ledger)
  const lanes = new Map()
  const results = loadResults(resultsDir(PROJECT), lanes)
  const current = options.platform ? { platform: options.platform, lane: BOT_LANE } : null
  const { run, skipped } = select({ ledger, results, hashes, ids: candidates, onlyFailed: options.onlyFailed, current, lanes })
  const shards = partition(run, shardCount, ledger)
  const runId = options.runId ?? new Date().toISOString().replace(/[:.]/g, '-')
  mkdirSync(runDir, { recursive: true })
  for (const shard of shards) writeFileSync(join(runDir, `shard-${shard.shard}.ids`), shard.ids.map(id => `${id}\n`).join(''))
  writeFileSync(join(runDir, 'plan.json'), JSON.stringify({ runId, shards, skipped }, null, 2))
  console.log(`Plan ${runId}: ${candidates.length} candidates, ${run.length} to run, ${skipped.length} skipped`)
  for (const shard of shards) console.log(`  shard ${shard.shard}: ${shard.ids.length} ids, weight ${shard.weight}, keys ${shard.keys.join(',') || '-'}`)
}

function tally(results) {
  const counts = { pass: 0, fail: 0, blocked: 0 }
  for (const result of results) counts[result.status] = (counts[result.status] ?? 0) + 1
  return counts
}

function mergeCommand() {
  const ledger = loadLedger()
  const results = loadResults(resultsDir(PROJECT))
  const counts = tally([...results.values()].filter(result => ledger.has(result.id)))
  const neverRun = [...ledger.keys()].filter(id => !results.has(id)).length
  console.log(`Merged ${results.size} results: pass ${counts.pass}, fail ${counts.fail}, blocked ${counts.blocked}; never run ${neverRun} of ${ledger.size}`)
}

function summaryCommand(options) {
  const [runDir] = options.positional
  const plan = JSON.parse(readFileSync(join(runDir, 'plan.json'), 'utf8'))
  let failed = false
  const overall = { pass: 0, fail: 0, blocked: 0, missing: 0 }
  const failures = []
  for (const shard of plan.shards.filter(item => item.ids.length)) {
    const file = join(resultsDir(PROJECT), `${plan.runId}-shard-${shard.shard}.json`)
    let results = {}
    try { results = JSON.parse(readFileSync(file, 'utf8')).results ?? {} } catch { results = {} }
    const counts = tally(shard.ids.map(id => results[id]).filter(Boolean))
    counts.missing = shard.ids.filter(id => !results[id]).length
    for (const key of Object.keys(overall)) overall[key] += counts[key] ?? 0
    console.log(`Shard ${shard.shard}: pass ${counts.pass}, fail ${counts.fail}, blocked ${counts.blocked}, missing ${counts.missing} of ${shard.ids.length}`)
    for (const id of shard.ids) {
      if (results[id]?.status === 'fail') failures.push(`  fail ${id} ${results[id].report ?? ''}`)
      else if (!results[id]) failures.push(`  missing ${id} (shard ${shard.shard} did not reach it)`)
    }
  }
  if (overall.fail || overall.missing) failed = true
  console.log(`Run ${plan.runId}: pass ${overall.pass}, fail ${overall.fail}, blocked ${overall.blocked}, missing ${overall.missing}, skipped ${plan.skipped.length}`)
  for (const line of failures) console.log(line)
  return failed ? 1 : 0
}

async function hashCommand(options) {
  const [id] = options.positional
  const ledger = loadLedger()
  const entry = ledger.get(id)
  if (!entry) throw new Error(`Not in ledger: ${id}`)
  const { hash, files } = await codeHashDetail(entry, { project: PROJECT, items: loadItems(), ledger })
  console.log(hash)
  for (const file of files) console.log(`  ${file}${existsSync(join(PROJECT, file)) ? '' : ' <missing>'}`)
}

/** The multi-platform ids among the given ones (all with no ids): { id: { rule, lanes } }, for the client lanes' own select. */
async function lanesCommand(options) {
  const ledger = loadLedger()
  const ids = options.positional.length ? options.positional : [...ledger.keys()]
  const found = {}
  for (const id of ids) {
    const multi = multiPlatform(ledger.get(id))
    if (multi) found[id] = multi
  }
  console.log(JSON.stringify(found))
}

/** Ids of an ids file that have no result in one shard results file, in file order. */
export function remainingIds(ids, results) {
  return ids.filter(id => !results?.[id])
}

function remainingCommand(options) {
  const [idsFile, resultsFile] = options.positional
  const ids = readFileSync(idsFile, 'utf8').split('\n').map(line => line.trim()).filter(Boolean)
  let results = {}
  try { results = JSON.parse(readFileSync(resultsFile, 'utf8')).results ?? {} } catch { results = {} }
  for (const id of remainingIds(ids, results)) console.log(id)
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const [command, ...args] = process.argv.slice(2)
  const options = parseArgs(args)
  try {
    if (command === 'plan') await planCommand(options)
    else if (command === 'merge') mergeCommand()
    else if (command === 'summary') process.exitCode = summaryCommand(options)
    else if (command === 'hash') await hashCommand(options)
    else if (command === 'remaining') remainingCommand(options)
    else if (command === 'lanes') await lanesCommand(options)
    else throw new Error('Usage: node ledger-plan.mjs plan|merge|summary|hash|remaining|lanes ...')
  } catch (error) {
    console.error(error.message)
    process.exitCode = 2
  }
}
