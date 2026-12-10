import assert from 'node:assert/strict'
import test from 'node:test'
import { fileURLToPath } from 'node:url'
import { BEAT_INPUTS, playInput } from './ledger-beat-inputs.mjs'
import { realClientReasons, runSteps } from './ledger-beats.mjs'
import { BEAT_INPUT_FILE, caseSources } from './ledger-sources.mjs'

const PROJECT = fileURLToPath(new URL('../../../..', import.meta.url)).replace(/\/$/, '')

function fakeDriver(cursor = null) {
  const writes = []
  const notes = []
  const clicks = []
  const bot = { entityAtCursor: () => cursor, _client: { write: (name, data) => writes.push([name, data]) } }
  return { bot, writes, notes, clicks, note: (action, target) => notes.push([action, target]), click: async key => clicks.push(key) }
}

test('the stab input sends player action 7 and notes the entity under the cursor', async () => {
  const driver = fakeDriver({ name: 'cow', id: 12 })
  await playInput(driver, { verb: 'click', key: 'attack', input: 'stab' })
  assert.deepEqual(driver.writes, [['block_dig', { status: 7, location: { x: 0, y: 0, z: 0 }, face: 0, sequence: 0 }]])
  assert.deepEqual(driver.notes, [['stab', 'entity cow #12']])
  const empty = fakeDriver()
  await playInput(empty, { verb: 'click', key: 'attack', input: 'stab' })
  assert.deepEqual(empty.notes, [['stab', 'air']])
  await assert.rejects(playInput(empty, { verb: 'click', key: 'attack', input: 'kick' }), /not supported/)
})

test('runSteps plays a click input instead of the plain click, and only when the beat names one', async () => {
  const driver = fakeDriver()
  const run = { drivers: { actor: driver, opponent: null }, operator: null, names: { actor: 'Ann' }, origin: { x: 0, y: 0, z: 0 }, wait: async () => {}, marks: {} }
  await runSteps([{ verb: 'click', key: 'attack' }, { verb: 'click', key: 'attack', input: 'stab' }], run)
  assert.deepEqual(driver.clicks, ['attack'])
  assert.equal(driver.writes.length, 1)
  assert.equal(driver.writes[0][1].status, 7)
})

test('an unknown click input keeps the scenario off the bot lane; a known one does not', () => {
  assert.ok('stab' in BEAT_INPUTS)
  const fired = [{ probe: 'fired', adaptation: 'a', op: 'changed', text: 't' }]
  assert.deepEqual(realClientReasons({ beats: [{ verb: 'click', key: 'attack', input: 'stab' }], assert: fired }), [])
  assert.equal(realClientReasons({ beats: [{ verb: 'click', key: 'attack', input: 'kick' }], assert: fired }).length, 1)
})

test('only a row that names a click input hashes the input file', async () => {
  const stabbed = await caseSources({ id: 'adapt:mutated/kinetics/adapt/swords/signature/third', kind: 'mutation' }, { project: PROJECT })
  assert.ok(stabbed.includes(BEAT_INPUT_FILE), stabbed.join(', '))
  const plain = await caseSources({ id: 'adapt:mutated/kinetics/adapt/agility/signature/second', kind: 'mutation' }, { project: PROJECT })
  assert.ok(plain.length > 0)
  assert.ok(!plain.includes(BEAT_INPUT_FILE), plain.join(', '))
})

test('the Lancer upgrade jabs with a real spear stab, so its case hashes the input file', async () => {
  const sources = await caseSources({ id: 'adapt:kinetics/upgrade/lancer', kind: 'mutation-upgrade' }, { project: PROJECT })
  assert.ok(sources.includes(BEAT_INPUT_FILE), sources.join(', '))
})
