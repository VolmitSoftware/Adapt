import { test } from 'node:test'
import assert from 'node:assert/strict'
import { appendFileSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { NO_CONTROL_REASON, NO_DIFFERENCE_REASON, SETUP_FAILED_REASON } from './ledger-plan.mjs'
import { enforceControl, enforceScenarioControl, runLedger } from './ledger-run.mjs'
import { KIND_MODULES } from './ledger-sources.mjs'

const gameplay = 'bukkit/src/test/gameplay'

test('scenario control requires the matched positive damage reading', () => {
  const scenario = { assert: [{ probe: 'fired' }], proofAssert: [
    { text: 'a damaging fall', controlMatch: '"fallDamage":[1-9]\\d*' },
  ] }
  const outcome = damage => ({ status: 'pass', evidence: { controlRun: {
    asserts: [{ after: '0' }, { after: `{"fallDamage":${damage}}` }],
  } } })
  assert.equal(enforceScenarioControl(outcome(16), scenario).status, 'pass')
  assert.match(enforceScenarioControl(outcome(0), scenario).evidence.reason, /control did not establish: a damaging fall/)
  assert.equal(enforceScenarioControl({ status: 'pass' }, scenario).status, 'fail')
})

function project() {
  const root = mkdtempSync(join(tmpdir(), 'ledger-run-'))
  const write = (path, content) => {
    mkdirSync(join(root, path, '..'), { recursive: true })
    writeFileSync(join(root, path), content)
  }
  write('build/proof/ledger.json', JSON.stringify([
    { id: 'adapt:a/ok', kind: 'adaptation', skill: 'a' },
    { id: 'adapt:a/bad', kind: 'adaptation', skill: 'a' },
    { id: 'adapt:a/hang', kind: 'adaptation', skill: 'a' },
    { id: 'adapt:a/bare', kind: 'adaptation', skill: 'a' },
    { id: 'adapt:a/same', kind: 'adaptation', skill: 'a' },
    { id: 'adapt:orb#use', kind: 'item-interaction', skill: null, item: 'adapt:orb' },
    { id: 'adapt:mutated/a/adapt/b', kind: 'mutation', skill: 'a+b' },
    { id: 'a.capstone', kind: 'capstone', skill: 'a' },
    { id: 'ui:learn', kind: 'ui', skill: null },
    { id: 'odd', kind: 'mystery', skill: null },
  ]))
  write('server/logs/latest.log', 'boot\n')
  write(`${gameplay}/ledger-cases-adaptation.mjs`, `
export const kinds = ['adaptation']
export function caseFiles() { return [] }
export async function prove(entry, ctx) {
  globalThis.ledgerRunEvents?.push('prove ' + entry.id)
  ctx.log('proving ' + entry.id)
  if (entry.id.endsWith('ok')) return { status: 'pass', evidence: { observed: 1, control: { ran: true, setupOk: true, measure: 'distance', differs: true, positive: 1, negative: 0 } } }
  if (entry.id.endsWith('bare')) return { status: 'pass', evidence: { observed: 1 } }
  if (entry.id.endsWith('same')) return { status: 'pass', evidence: { observed: 1, control: { ran: true, setupOk: true, measure: 'distance', differs: false, positive: 1, negative: 1 } } }
  if (entry.id.endsWith('bad')) return { status: 'fail', evidence: { reason: 'expected 2, observed 1' } }
  return new Promise(() => {})
}`)
  write(KIND_MODULES['item-interaction'], `
import { appendFileSync } from 'node:fs'
export const kinds = ['item-interaction']
export function caseFiles() { return [] }
export async function prove(entry, ctx) {
  appendFileSync(${JSON.stringify(join(root, 'server/logs/latest.log'))}, '[12:00:00] [Server thread/ERROR]: boom\\n')
  throw new Error('fixture refused')
}`)
  write(`${gameplay}/ledger-cases-masterwork.mjs`, `
export const kinds = ['capstone']
export function caseFiles() { return [] }
export async function setup() { throw new Error('arena missing') }
export async function prove() { return { status: 'pass', evidence: {} } }`)
  write(`${gameplay}/ids`, readFileSync(join(root, 'build/proof/ledger.json'), 'utf8').match(/"id":"[^"]+"/g).map(match => match.slice(6, -1)).join('\n'))
  return root
}

function context(root) {
  return {
    options: { command: join(root, gameplay, 'ids') },
    expect(condition, message) { if (!condition) throw new Error(message) },
    report: { server: { directory: join(root, 'server') } },
    signal: new AbortController().signal,
    bot: { username: 'G1Admin1' },
    connectActor: async name => ({ bot: { username: name } }),
  }
}

test('ledger-run records every id, never stops on a failure and skips passes on rerun', async () => {
  const root = project()
  const previous = { ...process.env }
  delete process.env.ADAPT_PROOF_LEDGER
  delete process.env.ADAPT_PROOF_ITEMS
  process.env.ADAPT_PROOF_RUN_ID = 'unit'
  process.env.ADAPT_PROOF_SHARD = '2'
  process.env.ADAPT_PROOF_PLATFORM = 'folia'
  const resets = []
  const qaFactory = () => ({ reset: async player => { resets.push(player.bot.username) } })
  const isolationFactory = () => null
  try {
    await assert.rejects(runLedger(context(root), { project: root, qaFactory, isolationFactory, caseTimeoutMs: 200 }), /6 ledger ids failed/)
    const shard = JSON.parse(readFileSync(join(root, 'build/proof/results/unit-shard-2.json'), 'utf8'))
    const status = Object.fromEntries(Object.entries(shard.results).map(([id, result]) => [id, result.status]))
    assert.deepEqual(status, {
      'adapt:a/ok': 'pass', 'adapt:a/bad': 'fail', 'adapt:a/hang': 'fail', 'adapt:a/bare': 'fail', 'adapt:a/same': 'fail', 'adapt:orb#use': 'fail',
      'adapt:mutated/a/adapt/b': 'blocked', 'a.capstone': 'fail', 'ui:learn': 'blocked', odd: 'blocked',
    })
    assert.equal(shard.results['adapt:a/ok'].platform, 'folia')
    assert.equal(shard.results['adapt:a/ok'].lane, 'bot')
    assert.equal(shard.results['adapt:a/hang'].evidence.reason, 'timeout')
    assert.equal(shard.results['adapt:a/bare'].evidence.reason, NO_CONTROL_REASON)
    assert.equal(shard.results['adapt:a/same'].evidence.reason, NO_DIFFERENCE_REASON)
    assert.equal(shard.results['adapt:a/same'].evidence.control.negative, 1)
    assert.match(shard.results['adapt:orb#use'].evidence.error.stack, /fixture refused/)
    assert.deepEqual(shard.results['adapt:orb#use'].evidence.serverErrors, ['[12:00:00] [Server thread/ERROR]: boom'])
    assert.match(shard.results['a.capstone'].evidence.error.message, /arena missing/)
    assert.match(shard.results['adapt:mutated/a/adapt/b'].evidence.reason, /does not exist/)
    assert.match(shard.results.odd.evidence.reason, /unknown ledger kind/)
    assert.match(shard.results['adapt:a/ok'].code_hash, /^[0-9a-f]{64}$/)
    const report = JSON.parse(readFileSync(shard.results['adapt:a/ok'].report, 'utf8'))
    assert.equal(report.status, 'pass')
    assert.match(report.log[0], /proving adapt:a\/ok/)
    assert.equal(resets.length, 2 * 6)

    appendFileSync(join(root, 'server/logs/latest.log'), 'later\n')
    resets.length = 0
    await assert.rejects(runLedger(context(root), { project: root, qaFactory, isolationFactory, caseTimeoutMs: 200 }), /6 ledger ids failed/)
    assert.equal(resets.length, 2 * 5)
  } finally {
    process.env = previous
    rmSync(root, { recursive: true })
  }
})

test('ledger-run returns the bots, resets them and cleans the arena before each case, and marks the module home after it', async () => {
  const root = project()
  const previous = { ...process.env }
  process.env.ADAPT_PROOF_RUN_ID = 'homes'
  process.env.ADAPT_PROOF_SHARD = '1'
  writeFileSync(join(root, gameplay, 'ids'), 'adapt:a/ok\nadapt:a/bad\nadapt:a/same\nadapt:a/bare\n')
  const events = []
  globalThis.ledgerRunEvents = events
  const qaFactory = () => ({ reset: async player => { events.push(`reset ${player.bot.username}`) } })
  let cleans = 0
  const isolationFactory = ctx => ({
    mark: async bots => {
      events.push(`mark ${bots.map(bot => bot.username).join(',')}`)
      return new Map(bots.map(bot => [bot.username, { world: 'world' }]))
    },
    restore: async (homes, { operator, actor, opponent }) => {
      events.push(`restore operator=${operator.username} actor=${actor.username} opponent=${opponent.username}`)
      if (events.filter(event => event.startsWith('restore')).length === 3) {
        const error = new Error('AQAp did not arrive')
        error.name = 'IsolationFault'
        throw error
      }
      return [{ player: operator.username, world: 'world' }]
    },
    clean: async () => {
      events.push('clean')
      if (++cleans === 3) {
        const error = new Error('arena not clean around w 0 100 0: 1 blocks off, 0 chunks unloaded, 0 entities')
        error.name = 'IsolationFault'
        error.reason = 'harness: arena not clean'
        error.found = { blocks: [{ block: 'water', expected: 'air', x: 5, y: 121, z: 0 }], entities: [] }
        throw error
      }
      return { world: 'w', blocks: 'clean', entities: 0 }
    },
  })
  try {
    await assert.rejects(runLedger(context(root), { project: root, qaFactory, isolationFactory, caseTimeoutMs: 200 }), /3 ledger ids failed/)
    const names = events[0].slice('mark '.length)
    assert.match(names, /^G1Admin1,AQAp[0-9a-f]{8},AQAq[0-9a-f]{8}$/)
    const shown = events.map(event => event.replace(/AQAp[0-9a-f]{8}/g, 'actor').replace(/AQAq[0-9a-f]{8}/g, 'opponent'))
    const restore = 'restore operator=G1Admin1 actor=actor opponent=opponent'
    assert.deepEqual(shown, [
      'mark G1Admin1,actor,opponent',
      restore, 'reset actor', 'reset opponent', 'clean', 'prove adapt:a/ok', 'mark G1Admin1,actor,opponent',
      restore, 'reset actor', 'reset opponent', 'clean', 'prove adapt:a/bad',
      restore,
      restore, 'reset actor', 'reset opponent', 'clean',
    ])
    const shard = JSON.parse(readFileSync(join(root, 'build/proof/results/homes-shard-1.json'), 'utf8'))
    assert.equal(shard.results['adapt:a/ok'].status, 'pass')
    assert.equal(shard.results['adapt:a/bad'].evidence.reason, 'expected 2, observed 1')
    assert.equal(shard.results['adapt:a/same'].evidence.reason, 'harness fault (isolation)')
    assert.match(shard.results['adapt:a/same'].evidence.error.message, /did not arrive/)
    assert.equal(shard.results['adapt:a/bare'].evidence.reason, 'harness: arena not clean')
    assert.deepEqual(shard.results['adapt:a/bare'].evidence.found.blocks, [{ block: 'water', expected: 'air', x: 5, y: 121, z: 0 }])
    const report = JSON.parse(readFileSync(shard.results['adapt:a/ok'].report, 'utf8'))
    assert.match(report.log[0], /home \{"player":"G1Admin1","world":"world"\}/)
    assert.match(report.log[1], /clean \{"world":"w","blocks":"clean","entities":0\}/)
    assert.match(report.log.at(-1), /proving adapt:a\/ok/)
  } finally {
    delete globalThis.ledgerRunEvents
    process.env = previous
    rmSync(root, { recursive: true })
  }
})


test('ledger-run marks a module home right after its setup, so its first case starts on the spot the setup chose', async () => {
  const root = project()
  const previous = { ...process.env }
  process.env.ADAPT_PROOF_RUN_ID = 'adopt'
  process.env.ADAPT_PROOF_SHARD = '1'
  writeFileSync(join(root, gameplay, 'ledger-cases-masterwork.mjs'), `
export const kinds = ['capstone']
export function caseFiles() { return [] }
export async function setup() { globalThis.ledgerRunEvents.push('setup') }
export async function prove() { return { status: 'pass', evidence: { control: { ran: true, setupOk: true, measure: 'x', differs: true, positive: 1, negative: 0 } } } }`)
  writeFileSync(join(root, gameplay, 'ids'), 'a.capstone\n')
  const events = []
  globalThis.ledgerRunEvents = events
  let marks = 0
  const isolationFactory = () => ({
    mark: async bots => { marks++; events.push(`mark ${marks}`); return new Map(bots.map(bot => [bot.username, { world: marks === 1 ? 'world' : 'arena' }])) },
    restore: async homes => { events.push(`restore ${homes.get('G1Admin1').world}`); return [] },
    clean: async () => ({ skipped: 'test' }),
  })
  try {
    await runLedger(context(root), { project: root, qaFactory: () => ({ reset: async () => {} }), isolationFactory, caseTimeoutMs: 200 })
    assert.deepEqual(events, ['mark 1', 'setup', 'mark 2', 'restore arena', 'mark 3'])
  } finally {
    delete globalThis.ledgerRunEvents
    process.env = previous
    rmSync(root, { recursive: true })
  }
})

test('enforceControl refuses a pass unless the control ran, set up, and measured a real difference', () => {
  const control = { ran: true, setupOk: true, measure: 'speed', positive: 0.2, negative: 0.1, differs: true }
  assert.deepEqual(enforceControl({ status: 'pass', evidence: { control } }), { status: 'pass', evidence: { control } })
  const refused = (value, reason) => {
    const outcome = enforceControl({ status: 'pass', evidence: { observed: 3, ...(value === undefined ? {} : { control: value }) } })
    assert.equal(outcome.status, 'fail')
    assert.equal(outcome.evidence.reason, reason, JSON.stringify(value))
    assert.equal(outcome.evidence.observed, 3)
  }
  for (const bad of [undefined, null, {}, { ...control, ran: false }, { ...control, ran: 'true' }]) refused(bad, NO_CONTROL_REASON)
  for (const bad of [{ ...control, setupOk: false }, { ...control, setupOk: undefined }]) refused(bad, SETUP_FAILED_REASON)
  for (const bad of [{ ...control, measure: '' }, { ...control, measure: undefined }, { ...control, negative: null }, { ...control, positive: undefined },
    { ...control, negative: { error: 'timed out' } }, { ...control, positive: new Error('x') }, { ...control, differs: false },
    { ...control, negative: 0.2 }, { ...control, positive: { a: [1] }, negative: { a: [1] } }]) refused(bad, NO_DIFFERENCE_REASON)
  assert.equal(enforceControl({ status: 'pass' }).evidence.reason, NO_CONTROL_REASON)
  const complete = { ok: true, complete: true, required: ['effects', 'health'], fields: ['effects', 'health', 'tick'] }
  const absent = { ...control, measure: 'weakness amplifier', positive: 1, negative: 'absent', snapshots: { negative: complete } }
  assert.equal(enforceControl({ status: 'pass', evidence: { control: absent } }).status, 'pass')
  const inferredZero = { ...control, measure: 'fires', positive: 3, negative: 0, absent: ['negative'], snapshots: { negative: complete } }
  assert.equal(enforceControl({ status: 'pass', evidence: { control: inferredZero } }).status, 'pass')
  for (const snapshot of [undefined, null, { ...complete, ok: false }, { ...complete, complete: false }, { ...complete, error: 'probe timed out', ok: undefined },
    { ...complete, fields: ['effects'] }, { ...complete, required: undefined }, { ...complete, fields: undefined }]) {
    refused({ ...absent, snapshots: { negative: snapshot } }, NO_DIFFERENCE_REASON)
    refused({ ...inferredZero, snapshots: { negative: snapshot } }, NO_DIFFERENCE_REASON)
  }
  refused({ ...absent, snapshots: { positive: complete } }, NO_DIFFERENCE_REASON)
  assert.equal(enforceControl({ status: 'pass', evidence: { control: { ...control, positive: false, negative: true } } }).status, 'pass')
  const blocked = { status: 'blocked', evidence: { reason: 'needs client' } }
  assert.equal(enforceControl(blocked), blocked)
  const failed = { status: 'fail', evidence: { reason: 'x' } }
  assert.equal(enforceControl(failed), failed)
})
