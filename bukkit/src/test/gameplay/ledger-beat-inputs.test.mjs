import assert from 'node:assert/strict'
import test from 'node:test'
import { fileURLToPath } from 'node:url'
import { BEAT_INPUTS, playInput } from './ledger-beat-inputs.mjs'
import { judge, lookupScenario, realClientReasons, runSteps } from './ledger-beats.mjs'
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

test('the mounted jump sends both input edges and restores the bot even if Paper misses the press', async () => {
  const beat = { verb: 'press', hold: ['jump'], ticks: 4, input: 'mountedJump' }
  assert.deepEqual(realClientReasons({ beats: [beat] }), [])
  for (const acknowledged of [true, false]) {
    const driver = fakeDriver()
    const { bot } = driver
    let jump = false
    bot.username = 'Ann'
    bot.supportFeature = () => true
    bot.getControlState = key => key === 'jump' && jump
    bot.setControlState = (key, value) => { if (key === 'jump') jump = value }
    const setControlState = bot.setControlState
    const write = bot._client.write
    const waits = []
    const run = {
      drivers: { actor: driver },
      wait: async ticks => waits.push(ticks),
      operator: {
        async run(command) {
          assert.equal(command, '/adaptqa demo mounted-jump Ann')
          assert.deepEqual(driver.writes.map(([name, packet]) => [name, packet.inputs.jump]), [['player_input', true]])
          return `ADAPT_QA DEMO MOUNTED_JUMP ${acknowledged}`
        },
      },
    }
    if (acknowledged) await runSteps([beat], run)
    else await assert.rejects(runSteps([beat], run), /Paper did not see the mounted jump/)
    assert.deepEqual(waits, acknowledged ? [1, 3] : [1])
    assert.deepEqual(driver.writes.map(([name, packet]) => [name, packet.inputs.jump]), [['player_input', true], ['player_input', false]])
    assert.equal(bot.getControlState('jump'), false)
    assert.equal(bot.setControlState, setControlState)
    assert.equal(bot._client.write, write)
  }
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

test('Leap Frog hashes its synchronized input and the Paper readback', async () => {
  const sources = await caseSources({ id: 'adapt:mutated/agility/adapt/taming/signature/third', kind: 'mutation' }, { project: PROJECT })
  assert.ok(sources.some(file => file.endsWith('/ledger-beats.mjs@runSteps')), sources.join(', '))
  assert.ok(sources.some(file => file.endsWith('/player-input.mjs')), sources.join(', '))
  assert.ok(sources.some(file => file.endsWith('/AdaptGameplayFixture.java!demo,mountedJump')), sources.join(', '))
})

test('Bearing Dash requires a verified air click in either take and retains the carry threshold', async () => {
  const entry = { id: 'adapt:mutated/agility/adapt/discovery/signature/first', kind: 'mutation' }
  const { scenario } = lookupScenario(PROJECT, entry)
  const sample = scenario.beats.find(beat => beat.text?.endsWith(' sample'))
  const carryAssert = scenario.assert.find(assertion => assertion.value?.includes('carryCentiblocks'))
  const reply = (ready, carry) => `ADAPT_QA DEMO BEARING_DASH ${JSON.stringify({ ready, carryCentiblocks: carry })}`
  const run = {
    drivers: { actor: fakeDriver() },
    names: { actor: 'Ann' },
    operator: { run: async () => reply(false, 1200) },
  }
  await assert.rejects(runSteps([sample], run), /"ready":false/)
  run.operator.run = async () => reply(true, 869)
  await runSteps([sample], run)
  for (const [carry, ok] of [[869, false], [1149, false], [1150, true], [1300, true]]) {
    assert.equal(judge([carryAssert], [''], [reply(true, carry)])[0].ok, ok)
  }
  assert.ok((await caseSources(entry, { project: PROJECT })).some(file => file.endsWith('/BearingDashProof.java')))
})
