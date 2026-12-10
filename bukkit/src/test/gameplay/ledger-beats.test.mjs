import assert from 'node:assert/strict'
import { EventEmitter } from 'node:events'
import { existsSync, mkdtempSync, readdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import test from 'node:test'
import { fileURLToPath } from 'node:url'
import {
  CHAT_COMMAND_LIMIT, DEMO_SCENARIOS, MISSING, PROBE_OPS, VERB_ACTIONS, capture, ensureStage, clientPathSupported, createDriver, createOperator,
  conditionBody, conditionName, derivedScenarioRef, fillNames, functionBody, longConditionAsserts, runCondition, functionName, holds, longAssertCommands, longCommands, lookAngles, lookupScenario,
  installLongCommands, writeLongCommandPack,
  marchBlock, measure, parseScenarioRef, plateReach, pythonRegex, realClientReasons, runSteps, runTemplate, scenarioWorld, setActorPose, toBotLook, walk, withLearnLevel,
} from './ledger-beats.mjs'

const PROJECT = fileURLToPath(new URL('../../../..', import.meta.url))
const GROUPS = ['abilities', 'upgrades']

function corpus() {
  const scenarios = []
  for (const group of GROUPS) {
    const folder = join(PROJECT, DEMO_SCENARIOS, group)
    for (const file of readdirSync(folder).filter(name => name.endsWith('.json'))) {
      for (const [key, scenario] of Object.entries(JSON.parse(readFileSync(join(folder, file), 'utf8')))) {
        scenarios.push({ ref: `${group}/${file.slice(0, -5)}#${key}`, scenario })
      }
    }
  }
  return scenarios
}

const CORPUS = corpus()
const steps = scenario => [...(scenario.prelude ?? []), ...(scenario.beats ?? [])]

test('the corpus is the 1,732 ability, upgrade and overcharge scenarios', () => {
  assert.equal(CORPUS.length, 1732)
})

test('fillNames substitutes every actor and opponent placeholder', () => {
  assert.equal(fillNames('tp {actor} {opponent}; give {actor} x', 'Ann', 'Bob'), 'tp Ann Bob; give Ann x')
  assert.equal(fillNames('kill @e[type=zombie]', 'Ann', 'Bob'), 'kill @e[type=zombie]')
  assert.equal(fillNames('adaptqa demo learn {actor} adapt:x 3', 'Ann'), 'adaptqa demo learn Ann adapt:x 3')
})

test('every verb in the corpus has a translation', () => {
  const used = new Set(CORPUS.flatMap(item => steps(item.scenario).map(beat => beat.verb)))
  const missing = [...used].filter(verb => !(verb in VERB_ACTIONS))
  assert.deepEqual(missing, [])
  for (const verb of ['wait', 'command', 'click', 'lookAt', 'look', 'mark', 'window', 'press', 'slot', 'keys', 'hit', 'tap', 'waitFor', 'anvilName', 'chatVisibility']) {
    assert.equal(VERB_ACTIONS[verb].lane, 'mineflayer', verb)
  }
  for (const verb of ['waitUi', 'point', 'screenKey', 'mouse']) assert.equal(VERB_ACTIONS[verb].lane, 'real-client', verb)
})

test('every op and probe in the corpus is known, and every regex compiles in JS', () => {
  for (const { ref, scenario } of CORPUS) {
    for (const assertion of scenario.assert) {
      const op = assertion.op ?? (assertion.probe === 'command' ? 'match' : '')
      assert.ok(PROBE_OPS.includes(op), `${ref} op ${op}`)
      assert.ok(['command', 'fired', 'snapshot', 'client', 'ui'].includes(assertion.probe), `${ref} probe ${assertion.probe}`)
      if (op === 'match') assert.doesNotThrow(() => pythonRegex(assertion.value ?? ''), `${ref} regex ${assertion.value}`)
    }
  }
})

test('holds evaluates every op like assertions.holds', () => {
  const cases = [
    [{ probe: 'snapshot', op: 'delta>=', value: 1 }, 2, 3, true], [{ probe: 'snapshot', op: 'delta>=', value: 2 }, 2, 3, false],
    [{ probe: 'snapshot', op: 'delta>', value: 0 }, 1, 1, false], [{ probe: 'snapshot', op: 'delta>', value: 0 }, 1, 1.5, true],
    [{ probe: 'snapshot', op: 'delta<=', value: -2 }, 10, 7, true], [{ probe: 'snapshot', op: 'delta<', value: 0 }, 5, 5, false],
    [{ probe: 'snapshot', op: 'delta>=', value: 1 }, MISSING, 1, true],
    [{ probe: 'snapshot', op: 'after==', value: 4 }, 0, 4, true], [{ probe: 'snapshot', op: 'after==', value: 'x' }, 0, 'x', true],
    [{ probe: 'snapshot', op: 'after>=', value: 3 }, 0, 2, false], [{ probe: 'snapshot', op: 'after<=', value: 3 }, 9, 2, true],
    [{ probe: 'snapshot', op: 'after!=', value: 3 }, 0, 3, false], [{ probe: 'snapshot', op: 'after==', value: true }, 0, true, true],
    [{ probe: 'snapshot', op: 'after>=', value: 1 }, 0, MISSING, false],
    [{ probe: 'fired', op: 'changed' }, 0, 1765000000000, true], [{ probe: 'fired', op: 'changed' }, 7, 7, false],
    [{ probe: 'command', value: 'Found ([0-9]|1[0-5]) matching' }, '', 'Found 12 matching item(s) on player', true],
    [{ probe: 'command', op: 'match', value: 'Test passed' }, '', 'Test failed', false],
    [{ probe: 'command', op: 'match', value: 'data: ([0-9]|[1-8][0-9])\\.\\d+f$' }, '', 'Zombie has the following entity data: 12.5f', true],
    [{ probe: 'client', path: ['glowSeen'], op: 'exists' }, 0, 3, true], [{ probe: 'client', path: ['x'], op: 'exists' }, 0, MISSING, false],
    [{ probe: 'ui', widget: 'unlearn' }, false, true, true],
  ]
  for (const [assertion, before, after, expected] of cases) {
    assert.equal(holds(assertion, before, after).ok, expected, JSON.stringify([assertion, before, after]))
  }
  assert.equal(holds({ probe: 'snapshot', op: 'delta>=', value: 1 }, 'a', 2).ok, false)
})

test('walk follows keys and list indexes and reports missing values', () => {
  const document = { stats: { 'agility.slides': 2 }, slots: [{ item: 'minecraft:stone' }] }
  assert.equal(walk(document, ['stats', 'agility.slides']), 2)
  assert.equal(walk(document, ['slots', 0, 'item']), 'minecraft:stone')
  assert.equal(walk(document, ['slots', -1, 'item']), 'minecraft:stone')
  assert.equal(walk(document, ['slots', 3]), MISSING)
  assert.equal(walk(document, ['stats', 'none']), MISSING)
})

test('measure gives the comparable quantity and its direction', () => {
  assert.deepEqual(measure({ probe: 'snapshot', op: 'delta>=', value: 1 }, 2, 5), { value: 3, direction: 1 })
  assert.deepEqual(measure({ probe: 'snapshot', op: 'delta<', value: 0 }, 20, 12), { value: -8, direction: -1 })
  assert.deepEqual(measure({ probe: 'snapshot', op: 'after>=', value: 1 }, 0, 4), { value: 4, direction: 1 })
  assert.deepEqual(measure({ probe: 'command', value: 'has ([1-9]\\d{3,}) \\[' }, '', 'Ann has 1500 [rdd]'), { value: 1500, direction: 0 })
  assert.equal(measure({ probe: 'command', value: 'Test passed' }, '', 'Test passed'), null)
  assert.equal(measure({ probe: 'fired', op: 'changed' }, 1, 2), null)
})

test('scenario references parse, derive and resolve for every ability and upgrade entry in the ledger', () => {
  assert.deepEqual(parseScenarioRef('demo:abilities/agility#architect-1'), { group: 'abilities', file: 'agility', key: 'architect-1' })
  assert.deepEqual(parseScenarioRef('demo:upgrades/agility#adapt:agility/upgrade/slipstream'), { group: 'upgrades', file: 'agility', key: 'adapt:agility/upgrade/slipstream' })
  assert.equal(parseScenarioRef(null), null)
  assert.deepEqual(derivedScenarioRef({ id: 'adapt:mutated/chronos/adapt/pickaxe/signature/second' }), { group: 'abilities', file: 'chronos', key: 'pickaxe-2' })
  assert.deepEqual(derivedScenarioRef({ id: 'adapt:swords/upgrade/witherblade' }), { group: 'upgrades', file: 'swords', key: 'adapt:swords/upgrade/witherblade' })
  assert.deepEqual(derivedScenarioRef({ id: 'adapt:swords/upgrade/witherblade#overcharge' }), { group: 'upgrades', file: 'swords', key: 'adapt:swords/upgrade/witherblade#overcharge' })
  const named = lookupScenario(PROJECT, { id: 'adapt:mutated/agility/adapt/architect/signature/first', existing_scenario: 'demo:abilities/agility#architect-1' })
  assert.equal(named.path, 'bukkit/src/test/demo/scenarios/abilities/agility.json')
  assert.ok(named.scenario.grants.some(grant => grant.includes('adapt:mutated/agility/adapt/architect/first')))
  const derived = lookupScenario(PROJECT, { id: 'adapt:mutated/chronos/adapt/pickaxe/signature/second', existing_scenario: null })
  assert.ok(derived.scenario.grants.some(grant => grant.includes('adapt:mutated/chronos/adapt/pickaxe/second')))
  const missing = lookupScenario(PROJECT, { id: 'adapt:mutated/architect/adapt/nowhere/signature/first', existing_scenario: null })
  assert.equal(missing.missing, true)
})

test('every scenario a mutation ledger entry names exists and learns that entry', () => {
  const ledger = JSON.parse(readFileSync(join(PROJECT, 'build/proof/ledger.json'), 'utf8'))
  for (const entry of ledger.filter(item => item.kind === 'mutation' && item.id.includes('/signature/') && item.existing_scenario)) {
    const found = lookupScenario(PROJECT, entry)
    assert.ok(!found.missing, entry.id)
    assert.ok(found.scenario.grants.some(grant => grant.startsWith(`adaptqa demo learn {actor} ${entry.id.replace('/signature/', '/')} `)), entry.id)
  }
})

test('real-client detection names the native screens and keeps bot-readable probes', () => {
  assert.deepEqual(realClientReasons({ beats: [{ verb: 'click', key: 'use' }, { verb: 'window', action: 'shift', slot: 29 }], assert: [{ probe: 'fired', adaptation: 'a', op: 'changed', text: 't' }] }), [])
  assert.equal(realClientReasons({ beats: [{ verb: 'waitUi', screen: 'panel' }], assert: [] }).length, 1)
  assert.equal(realClientReasons({ beats: [{ verb: 'window', action: 'recipe', name: 'Bread' }], assert: [] }).length, 1)
  assert.equal(realClientReasons({ beats: [{ verb: 'window', action: 'recipe', name: 'Iron Pickaxe' }], assert: [] }).length, 0)
  assert.equal(realClientReasons({ beats: [], assert: [{ probe: 'ui', path: ['hud'], text: 'x' }] }).length, 1)
  assert.equal(realClientReasons({ beats: [], assert: [{ probe: 'client', path: ['container', 'controls'], text: 'x' }] }).length, 1)
  assert.equal(realClientReasons({ beats: [], assert: [{ probe: 'client', path: ['container', 'slots', 0, 'item'], text: 'x' }] }).length, 0)
  assert.ok(clientPathSupported(['glowSeen']) && clientPathSupported(['chatSeen']) && !clientPathSupported(['hud', 'x']))
  const blocked = CORPUS.filter(item => realClientReasons(item.scenario).length).map(item => item.ref).sort()
  // the golemancy node clicks and the sneaking entity clicks name an input the bot cannot send (proof_mutation_inputs.py)
  const clientInputs = ['architect-2', 'brewing-3', 'crafting-1', 'discovery-2', 'excavation-1', 'hunter-2', 'nether-2', 'pickaxe-1', 'pickaxe-2', 'pickaxe-3', 'rift-1']
    .map(key => `abilities/golemancy#${key}`)
  assert.deepEqual(blocked, [...clientInputs, 'abilities/rift#taming-2', 'upgrades/crafting#adapt:crafting/upgrade/field_workshop',
    'upgrades/discovery#adapt:discovery/upgrade/omniscience', 'upgrades/golemancy#adapt:golemancy/upgrade/runeforged'])
})

test('long commands go through macro functions; no assert command is too long', () => {
  const template = 'execute at {actor} run summon minecraft:zombie ~ ~ ~ ' + '{'.padEnd(250, 'x') + '}'
  assert.ok(longCommands({ pre: [template, 'say hi'] }).length === 1)
  assert.equal(functionBody(template).startsWith('$execute at $(actor) run summon'), true)
  assert.equal(functionBody('kill @e[type=minecraft:zombie]'), 'kill @e[type=minecraft:zombie]\n')
  assert.match(functionName(template), /^c[0-9a-f]{20}$/)
  assert.deepEqual(CORPUS.filter(item => longAssertCommands(item.scenario).length).map(item => item.ref), [])
  assert.deepEqual(CORPUS.filter(item => longConditionAsserts(item.scenario).length).map(item => item.ref), ['abilities/herbalism#excavation-1'])
  const condition = 'execute at {actor} if entity @e[type=minecraft:item,distance=..12]'
  assert.equal(conditionBody(condition), `$execute store success storage adaptproof:probe ${conditionName(condition)} byte 1 at $(actor) if entity @e[type=minecraft:item,distance=..12]\n`)
  for (const { scenario } of CORPUS) for (const text of longCommands(scenario)) assert.ok(text.length + 1 > CHAT_COMMAND_LIMIT - 32)
})

test('runTemplate sends short commands directly and long ones as a function call', async () => {
  const sent = []
  const operator = { run: async text => { sent.push(text); return '' } }
  await runTemplate(operator, 'give {actor} stone', { actor: 'Ann', opponent: 'Bob' })
  const long = 'execute at {actor} run say ' + 'y'.repeat(260)
  await runTemplate(operator, long, { actor: 'Ann', opponent: 'Bob' })
  assert.equal(sent[0], 'give Ann stone')
  assert.equal(sent[1], `/function adaptproof:${functionName(long)} {actor:"Ann",opponent:"Bob"}`)
})

test('a long condition assert is read back as Test passed or Test failed', async () => {
  const sent = []
  let stored = '1b'
  const operator = { run: async text => { sent.push(text); return text.startsWith('/data get') ? `Storage adaptproof:probe has the following contents: ${stored}` : '' } }
  const condition = 'execute at {actor} if entity @e[distance=..12]'
  assert.equal(await runCondition(operator, condition, { actor: 'Ann', opponent: '' }), 'Test passed')
  stored = '0b'
  assert.equal(await runCondition(operator, condition, { actor: 'Ann', opponent: '' }), 'Test failed')
  assert.equal(sent[0], `/function adaptproof:${conditionName(condition)} {actor:"Ann",opponent:"Ann"}`)
})

test('look angles follow beats.look_angles and convert to mineflayer radians', () => {
  const south = lookAngles({ x: 0, y: 0, z: 0 }, { x: 0, y: 0, z: 5 })
  assert.ok(Math.abs(south.yaw) < 1e-9 && Math.abs(south.pitch) < 1e-9)
  const west = lookAngles({ x: 0, y: 0, z: 0 }, { x: -5, y: 0, z: 0 })
  assert.ok(Math.abs(west.yaw - 90) < 1e-9)
  const down = lookAngles({ x: 0, y: 5, z: 0 }, { x: 0, y: 0, z: 5 })
  assert.ok(Math.abs(down.pitch - 45) < 1e-9)
  const north = toBotLook(180, 0)
  assert.ok(Math.abs(north.yaw) < 1e-9 && Math.abs(north.pitch) < 1e-9)
  const southBot = toBotLook(0, 30)
  assert.ok(Math.abs(southBot.yaw - Math.PI) < 1e-9 && Math.abs(southBot.pitch + Math.PI / 6) < 1e-9)
})

test('withLearnLevel drops or relevels exactly the learn grant of one id', () => {
  const scenario = { level: 3, claim: false, grants: ['adaptqa demo mutate {actor} a b', 'adaptqa demo learn {actor} adapt:mutated/a/adapt/b/first 3', 'adaptqa demo learn {actor} adapt:a/upgrade/x 3', 'adaptqa demo trace {actor} adapt:mutated/a/adapt/b/first'] }
  const control = withLearnLevel(scenario, 'adapt:mutated/a/adapt/b/first', 0)
  assert.equal(control.touched, 1)
  assert.deepEqual(control.scenario.grants, [scenario.grants[0], scenario.grants[2], scenario.grants[3]])
  const low = withLearnLevel({ level: 5, grants: ['adaptqa demo learn {actor} adapt:a/upgrade/x 5'] }, 'adapt:a/upgrade/x', 1)
  assert.deepEqual(low.scenario.grants, ['adaptqa demo learn {actor} adapt:a/upgrade/x 1'])
  assert.equal(low.scenario.level, 1)
  assert.equal(scenarioWorld({}), 'minecraft:overworld')
  assert.equal(scenarioWorld({ world: 'minecraft:the_nether' }), 'minecraft:the_nether')
})

function fakeBot(name = 'Ann') {
  const bot = new EventEmitter()
  const calls = []
  const position = { x: 0.5, y: 64, z: 0.5, distanceTo: () => 1 }
  const entity = { id: 7, position, metadata: [0x40] }
  Object.assign(bot, {
    username: name, calls, entity: { position }, entities: { 7: entity }, heldItem: { name: 'bow' }, usingHeldItem: false, inventory: { id: 0, slots: new Array(46).fill(null) },
    currentWindow: null, registry: { sounds: {} },
    _client: { write: (packet, body) => calls.push(['write', packet, body]) },
    look: async (yaw, pitch) => calls.push(['look', yaw, pitch]),
    setControlState: (key, value) => calls.push(['control', key, value]),
    getControlState: () => false,
    clearControlStates: () => calls.push(['clear']),
    entityAtCursor: () => (bot.target === 'entity' ? entity : null),
    blockAtCursor: () => null,
    swingArm: () => calls.push(['swing']),
    attack: (target, swing) => calls.push(['attack', target.id, swing]),
    activateEntity: async target => calls.push(['activateEntity', target.id]),
    activateItem: () => { bot.usingHeldItem = true; calls.push(['activateItem']) },
    deactivateItem: () => { bot.usingHeldItem = false; calls.push(['deactivateItem']) },
    setQuickBarSlot: index => calls.push(['slot', index]),
    clickWindow: async (slot, button, mode) => calls.push(['clickWindow', slot, button, mode]),
    closeWindow: () => calls.push(['closeWindow']),
    setSettings: settings => calls.push(['settings', settings]),
    chat: text => calls.push(['chat', text]),
    waitForTicks: async () => { bot.emit('physicsTick') },
  })
  return bot
}

test('a mounted actor keeps ticking though mineflayer stops physicsTick in a vehicle', async () => {
  const bot = fakeBot()
  const driver = createDriver(bot)
  bot.vehicle = { id: 9 }
  bot.emit('mount')
  await new Promise(resolve => setTimeout(resolve, 180))
  const ridden = driver.state.tick
  assert.ok(ridden >= 2, `expected ticks while mounted, got ${ridden}`)
  bot.vehicle = null
  bot.emit('dismount')
  await new Promise(resolve => setTimeout(resolve, 120))
  assert.ok(driver.state.tick <= ridden + 1, 'the wall-clock tick stops once the actor dismounts')
  bot.emit('end')
})

test('a detached driver leaves no mount listener or ride clock on the bot it drove', async () => {
  const bot = fakeBot()
  const listeners = ['mount', 'dismount', 'end'].map(name => bot.listenerCount(name))
  for (let run = 0; run < 3; run++) createDriver(bot).detach()
  assert.deepEqual(['mount', 'dismount', 'end'].map(name => bot.listenerCount(name)), listeners)
  const driver = createDriver(bot)
  bot.vehicle = { id: 9 }
  bot.emit('mount')
  await new Promise(resolve => setTimeout(resolve, 260))
  driver.detach()
  const ridden = driver.state.tick
  assert.ok(ridden >= 2 && ridden <= 7, `one wall clock ticks about every 50 ms, got ${ridden} ticks in 260 ms`)
  await new Promise(resolve => setTimeout(resolve, 120))
  assert.equal(driver.state.tick, ridden, 'detach stops the ride clock')
  bot.vehicle = null
})

test('a vehicle mineflayer never cleared adds no ticks while mineflayer itself ticks', async () => {
  const bot = fakeBot()
  const driver = createDriver(bot)
  bot.vehicle = { id: 9 }
  bot.emit('mount')
  let native = 0
  const physics = setInterval(() => { native++; bot.emit('physicsTick') }, 50)
  await new Promise(resolve => setTimeout(resolve, 400))
  clearInterval(physics)
  driver.detach()
  bot.vehicle = null
  assert.ok(driver.state.tick <= native + 2, `${driver.state.tick} ticks against ${native} from mineflayer`)
})

test('runSteps turns each mineflayer verb into its bot action', async () => {
  const bot = fakeBot()
  const driver = createDriver(bot)
  const sent = []
  const operator = { run: async text => { sent.push(text); return '' } }
  let waited = 0
  const wait = async ticks => { for (let index = 0; index < ticks; index++) { waited++; bot.emit('physicsTick') } }
  const marks = {}
  const run = { drivers: { actor: driver, opponent: null }, operator, names: { actor: 'Ann', opponent: 'Bob' }, origin: { x: 0, y: 64, z: 0 }, wait, marks }
  bot.target = 'entity'
  await runSteps([
    { verb: 'wait', ticks: 3 },
    { verb: 'command', text: 'effect give {actor} speed' },
    { verb: 'hit', amount: 4 },
    { verb: 'look', yaw: 180, pitch: 0 },
    { verb: 'lookAt', offset: [0.5, 1.62, 5.5] },
    { verb: 'slot', index: 2 },
    { verb: 'mark', name: 'trigger' },
    { verb: 'click', key: 'attack' },
    { verb: 'click', key: 'swapHands' },
    { verb: 'keys', hold: ['forward', 'sprint'], ticks: 2 },
    { verb: 'press', hold: ['sneak'], ticks: 1 },
    { verb: 'tap', key: 'jump' },
    { verb: 'window', action: 'shift', slot: 29 },
    { verb: 'window', action: 'list' },
    { verb: 'chatVisibility', value: 'hidden' },
    { verb: 'anvilName', text: 'Edge' },
  ], run)
  assert.deepEqual(sent, ['effect give Ann speed', '/adaptqa demo hit Ann 4'])
  const kinds = bot.calls.map(call => call[0] === 'write' ? `write:${call[1]}` : call[0])
  for (const expected of ['look', 'slot', 'attack', 'write:block_dig', 'control', 'clear', 'clickWindow', 'settings', 'write:name_item']) {
    assert.ok(kinds.includes(expected), `${expected} in ${kinds}`)
  }
  assert.deepEqual(bot.calls.find(call => call[0] === 'clickWindow'), ['clickWindow', 29, 0, 1])
  assert.deepEqual(bot.calls.find(call => call[0] === 'attack'), ['attack', 7, true])
  assert.equal(bot.calls.find(call => call[0] === 'write' && call[1] === 'block_dig')[2].status, 6)
  assert.deepEqual(bot.calls.find(call => call[0] === 'settings')[1], { chat: 'disabled' })
  assert.equal(marks.trigger, 3)
  assert.ok(waited >= 3)
  bot.target = null
  await runSteps([{ verb: 'click', key: 'use' }], run)
  assert.ok(bot.calls.some(call => call[0] === 'activateItem') && bot.calls.some(call => call[0] === 'deactivateItem'))
  await assert.rejects(runSteps([{ verb: 'waitUi', screen: 'x' }], run), /real client/)
  driver.detach()
})

test('press leases keys until the lease expires', async () => {
  const bot = fakeBot()
  const driver = createDriver(bot)
  await driver.keys({ forward: true }, 2)
  bot.emit('physicsTick')
  assert.ok(!bot.calls.some(call => call[0] === 'clear'))
  bot.emit('physicsTick')
  assert.ok(bot.calls.some(call => call[0] === 'clear'))
  driver.detach()
})

test('the movement trace records marked ticks, actor velocity and corrections until detach', async () => {
  const bot = fakeBot()
  bot._client = new EventEmitter()
  bot.entity.id = 1
  bot.entity.position.toArray = () => [0.5, 64, 2]
  bot.entity.velocity = { toArray: () => [0, 0.42, 0] }
  bot.entity.isCollidedHorizontally = true
  const marks = {}
  const driver = createDriver(bot, 'takeoff', marks)
  await driver.keys({ sprint: true, forward: true }, 4)
  bot.emit('physicsTick')
  assert.deepEqual(driver.state.trace, [])

  marks.takeoff = 1
  bot.emit('physicsTick')
  const packet = { x: 0, y: 0.42, z: 0.66 }
  bot._client.emit('entity_velocity', { entityId: 7, velocity: packet })
  bot._client.emit('entity_velocity', { entityId: 1, velocity: packet })
  bot.emit('forcedMove')
  assert.deepEqual(driver.state.trace.map(row => row.action), ['physics tick', 'velocity packet', 'server correction'])
  assert.deepEqual(driver.state.trace[0].at, [0.5, 64, 2])
  assert.deepEqual(driver.state.trace[0].controls, ['sprint', 'forward'])
  assert.equal(driver.state.trace[0].horizontalCollision, true)
  assert.deepEqual(driver.state.trace[1].packet, packet)
  driver.detach()
  assert.equal(bot._client.listenerCount('entity_velocity'), 0)
  assert.equal(bot.listenerCount('forcedMove'), 0)
})

test('the driver records sounds, glows and chat for waitFor and client probes', async () => {
  const bot = fakeBot()
  const driver = createDriver(bot)
  bot.emit('soundEffectHeard', 'minecraft:block.brewing_stand.brew')
  bot.emit('messagestr', 'N 120\'', 'system')
  bot.emit('messagestr', 'actionbar', 'game_info')
  bot.emit('physicsTick')
  const reads = await capture([{ probe: 'client', path: ['glowSeen'] }, { probe: 'client', path: ['chatSeen'] }], { driver, operator: null, actorName: 'Ann', label: 'x' })
  assert.equal(reads[0], 1)
  assert.deepEqual(reads[1], ['N 120\''])
  assert.ok(driver.state.events.some(event => event.kind === 'sound' && event.name === 'block.brewing_stand.brew'))
  const run = { drivers: { actor: driver }, operator: null, names: {}, origin: {}, wait: async () => bot.emit('physicsTick'), marks: {} }
  await runSteps([{ verb: 'waitFor', sound: 'minecraft:block.brewing_stand.brew', timeout: 2 }], run).catch(() => {})
  bot.emit('soundEffectHeard', 'block.brewing_stand.brew')
  await runSteps([{ verb: 'waitFor', sound: 'minecraft:block.brewing_stand.brew', timeout: 2 }], run)
  await assert.rejects(runSteps([{ verb: 'waitFor', particle: 'minecraft:flame', timeout: 2 }], run), /timed out/)
  driver.detach()
})

test('the operator collects every reply line up to the sentinel', async () => {
  const bot = new EventEmitter()
  bot.chat = text => {
    if (text === '/adaptqa demo studio-actor') queueMicrotask(() => bot.emit('messagestr', 'ADAPT_QA DEMO STUDIO_ACTOR none', 'system'))
    else queueMicrotask(() => { bot.emit('messagestr', 'line one', 'system'); bot.emit('messagestr', 'Test passed', 'system') })
  }
  const operator = createOperator({ bot })
  assert.equal(await operator.run('execute if entity {actor}'), 'line one\nTest passed')
  assert.equal(operator.transcript.length, 1)
})

test('marchBlock finds the block under a downward look and the face it entered', () => {
  class Vec {
    constructor(x, y, z) { Object.assign(this, { x, y, z }) }
    offset(x, y, z) { return new Vec(this.x + x, this.y + y, this.z + z) }
    floored() { return new Vec(Math.floor(this.x), Math.floor(this.y), Math.floor(this.z)) }
    equals(other) { return this.x === other.x && this.y === other.y && this.z === other.z }
  }
  const ground = new Set(['0,63,-2', '0,63,-1', '0,63,0'])
  const bot = { entity: { position: new Vec(0.5, 64, 0.5), yaw: 0, pitch: -Math.PI / 4 },
    blockAt: cell => ({ name: ground.has(`${cell.x},${cell.y},${cell.z}`) ? 'grass_block' : 'air', position: cell }) }
  const block = marchBlock(bot)
  assert.equal(block.name, 'grass_block')
  assert.equal(block.face, 1)
  assert.deepEqual([block.position.x, block.position.y, block.position.z], [0, 63, -2])
  bot.entity.pitch = 0
  assert.equal(marchBlock(bot), null)
})

test('the long-command pack written before boot spares every case a data pack reload', async () => {
  const server = mkdtempSync(join(tmpdir(), 'adapt-proof-pack-'))
  try {
    writeFileSync(join(server, 'server.properties'), 'level-name=world\n')
    assert.ok(writeLongCommandPack(server, PROJECT) > 0)
    const item = CORPUS.find(entry => longCommands(entry.scenario).length)
    const long = longCommands(item.scenario)
    assert.ok(existsSync(join(server, 'world', 'datapacks', 'adapt-proof-long', 'data', 'adaptproof', 'function', `${functionName(long[0])}.mcfunction`)))
    const sent = []
    const operator = { run: async text => { sent.push(text); return text.startsWith('/datapack list') ? 'adapt-proof-long' : '' } }
    await installLongCommands({ report: { server: { directory: server } } }, operator, long, [])
    assert.deepEqual(sent.filter(text => text.includes('reload')), [])
    sent.length = 0
    await installLongCommands({ report: { server: { directory: server } } }, operator, ['say ' + 'y'.repeat(300)], [])
    assert.deepEqual(sent.filter(text => text.includes('reload')), ['/minecraft:reload'])
  } finally {
    rmSync(server, { recursive: true, force: true })
  }
})

test('plateReach keeps 96 and 320 for starts near the plate and widens to a far actor start', () => {
  const origin = { x: 3072, y: 70, z: 3072 }
  const setReply = (x, z) => `ADAPT_QA DEMO SET demo {"actor":{"x":${x},"y":71.0,"z":${z},"yaw":0.0,"pitch":2.0},"camera":{"x":0,"y":0,"z":0,"yaw":0.0,"pitch":0.0},"cleared":0,"refunds":0}`
  assert.deepEqual(setActorPose(setReply(3072.5, 3070.5)), { x: 3072.5, y: 71, z: 3070.5, yaw: 0, pitch: 2 })
  assert.equal(setActorPose('ADAPT_QA ERROR no plate'), null)
  assert.equal(setActorPose('ADAPT_QA DEMO SET demo {broken'), null)
  const plain = { pre: [] }
  const spread = { pre: ['/spreadplayers ~ ~ 0 200 false {actor}'] }
  assert.equal(plateReach(plain, setReply(3072.5, 3070.5), origin), 96)
  assert.equal(plateReach(plain, setReply(3072, 3072 + 64), origin), 96)
  assert.equal(plateReach(plain, 'no reply', origin), 96)
  assert.equal(plateReach(spread, setReply(3072.5, 3070.5), origin), 320)
  assert.equal(plateReach({}, setReply(3072, 3072 + 300), origin), 332)
  assert.equal(plateReach(spread, setReply(3072, 3072 + 400), origin), 432)
})

function stageOperator({ plates }) {
  const sent = []
  const run = async text => {
    sent.push(text)
    if (text.startsWith('/adaptqa demo world ')) return `ADAPT_QA DEMO WORLD ${text.split(' ')[3]}`
    if (text.startsWith('/adaptqa demo locate')) return `ADAPT_QA DEMO LOCATE -576 -1152 minecraft:nether_wastes`
    if (text.startsWith('/adaptqa demo plate')) return plates.shift() ?? 'ADAPT_QA ERROR plate failed'
    return ''
  }
  return { sent, operator: { run } }
}

test('ensureStage locates the nether site again when its plate fails, a bounded number of times', async () => {
  const context = { sleep: async () => {} }
  const { sent, operator } = stageOperator({ plates: ['ADAPT_QA ERROR plate failed', 'ADAPT_QA DEMO PLATE -576 33 -1152'] })
  assert.deepEqual(await ensureStage(context, operator, 'minecraft:the_nether'), { x: -576, y: 33, z: -1152 })
  assert.equal(sent.filter(text => text.startsWith('/adaptqa demo locate')).length, 2)
  assert.equal(sent.filter(text => text.startsWith('/adaptqa demo plate')).length, 2)

  const failing = stageOperator({ plates: [] })
  await assert.rejects(ensureStage({ sleep: async () => {} }, failing.operator, 'minecraft:the_nether'), /Plate in minecraft:the_nether at -576 -1152 failed: ADAPT_QA ERROR plate failed/)
  assert.equal(failing.sent.filter(text => text.startsWith('/adaptqa demo locate')).length, 3)
})

test('ensureStage plates the overworld once and does not search or retry it', async () => {
  const { sent, operator } = stageOperator({ plates: ['ADAPT_QA ERROR plate failed'] })
  await assert.rejects(ensureStage({ sleep: async () => {} }, operator, 'minecraft:overworld', { plate: '100,200' }), /Plate in minecraft:overworld at 100 200 failed/)
  assert.equal(sent.filter(text => text.startsWith('/adaptqa demo locate')).length, 0)
  assert.deepEqual(sent.filter(text => text.startsWith('/adaptqa demo plate')), ['/adaptqa demo plate 100 200'])
})
