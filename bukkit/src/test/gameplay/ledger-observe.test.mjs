import assert from 'node:assert/strict'
import { EventEmitter } from 'node:events'
import test from 'node:test'
import { capture, createDriver, realClientReasons } from './ledger-beats.mjs'
import { createObserver, seenPathSupported, seenValue } from './ledger-observe.mjs'

const near = { x: 0, y: 64, z: 0, distanceTo: () => 2 }

function rawBot() {
  const bot = new EventEmitter()
  const client = new EventEmitter()
  client.write = () => {}
  const self = { id: 1, type: 'player', position: near, metadata: [0] }
  const zombie = { id: 2, type: 'mob', name: 'zombie', position: near, metadata: [0x40 | 0x01, 0, 0, 0, 0, 0, 5] }
  Object.assign(bot, {
    _client: client, entity: self, entities: { 1: self, 2: zombie },
    registry: { soundsArray: [{ name: 'entity.player.attack.sweep' }], effects: { 3: { name: 'Slowness' } } },
  })
  return bot
}

test('seen paths name a known kind and a filter that kind accepts', () => {
  assert.ok(seenPathSupported(['seen', 'particle', 'minecraft:sweep_attack']))
  assert.ok(seenPathSupported(['seen', 'damage', 'mob']))
  assert.ok(seenPathSupported(['seen', 'flag', 'glow']))
  assert.ok(!seenPathSupported(['seen', 'flag', 'shiny']))
  assert.ok(!seenPathSupported(['seen', 'velocity', 'zombie']))
  assert.ok(!seenPathSupported(['seen', 'smell']))
  assert.ok(seenPathSupported(['seen', 'airtime', 'self']))
  assert.ok(!seenPathSupported(['seen', 'airtime', 'mob']))
  assert.deepEqual(realClientReasons({ beats: [], assert: [], proofAssert: [{ text: 'x', probe: 'client', path: ['seen', 'sound', 'a'] }] }), [])
  assert.equal(realClientReasons({ beats: [], proofAssert: [{ text: 'x', probe: 'client', path: ['seen', 'smell'] }] }).length, 1)
})

test('the observer records packets, spawns, block changes, flags and poses by tick and entity kind', () => {
  const bot = rawBot()
  let tick = 0
  const observer = createObserver(bot, () => tick)
  bot._client.emit('sound_effect', { sound: { soundId: 0 }, volume: 1, pitch: 1 })
  bot._client.emit('damage_event', { entityId: 2 })
  tick = 5
  bot._client.emit('damage_event', { entityId: 1 })
  bot._client.emit('entity_effect', { entityId: 2, effectId: 3 })
  bot._client.emit('entity_velocity', { entityId: 2, velocity: { x: 0, y: 0.8, z: 0.6 } })
  bot._client.emit('explosion', {})
  bot.emit('entitySpawn', { id: 9, type: 'mob', name: 'arrow' })
  bot.emit('blockUpdate', { name: 'stone' }, { name: 'air' })
  bot.emit('blockUpdate', { name: 'air' }, { name: 'air' })
  observer.sample()
  const events = observer.events
  assert.equal(seenValue(events, ['seen', 'sound', 'minecraft:entity.player.attack.sweep']), 1)
  assert.equal(seenValue(events, ['seen', 'damage', 'mob']), 1)
  assert.equal(seenValue(events, ['seen', 'damage', '*']), 2)
  assert.equal(seenValue(events, ['seen', 'damage', '*'], { since: 5 }), 1)
  assert.equal(seenValue(events, ['seen', 'damage', '*'], { until: 4 }), 1)
  assert.equal(seenValue(events, ['seen', 'effect', 'minecraft:slowness'], { who: 'mob' }), 1)
  assert.equal(seenValue(events, ['seen', 'effect', 'Slowness'], { who: 'mob' }), 1)
  assert.equal(seenValue(events, ['seen', 'effect', 'slowness'], { who: 'self' }), 0)
  assert.equal(seenValue(events, ['seen', 'velocity', 'mob']), 1)
  assert.equal(seenValue(events, ['seen', 'velocity', 'self']), 0)
  assert.equal(seenValue(events, ['seen', 'explosion']), 1)
  assert.equal(seenValue(events, ['seen', 'spawn', 'arrow']), 1)
  assert.equal(seenValue(events, ['seen', 'block', 'minecraft:air']), 1)
  assert.equal(seenValue(events, ['seen', 'flag', 'glow']), 1)
  assert.equal(seenValue(events, ['seen', 'flag', 'fire'], { who: 'self' }), 0)
  assert.equal(seenValue(events, ['seen', 'pose', 'crouching']), 1)
  bot.emit('actionBar', { toString: () => 'Rune Insight: Sharpness IV' })
  assert.equal(seenValue(observer.events, ['seen', 'actionbar', 'sharpness iv']), 1)
  assert.equal(seenValue(observer.events, ['seen', 'actionbar', 'Rune_Insight']), 1)
  assert.equal(seenValue(observer.events, ['seen', 'actionbar', 'protection']), 0)
  bot.entity.onGround = false
  observer.sample()
  observer.sample()
  bot.entity.onGround = true
  observer.sample()
  assert.equal(seenValue(observer.events, ['seen', 'airtime', 'self']), 2)
  observer.detach()
  bot._client.emit('explosion', {})
  assert.equal(seenValue(observer.events, ['seen', 'explosion']), 1)
})

test('capture reads seen paths over the take, limited to the named mark window', async () => {
  const bot = rawBot()
  Object.assign(bot, { waitForTicks: async () => bot.emit('physicsTick'), clearControlStates: () => {} })
  const driver = createDriver(bot)
  bot._client.emit('damage_event', { entityId: 2 })
  const assertions = [
    { probe: 'client', path: ['seen', 'damage', 'mob'], op: 'after>=', value: 1 },
    { probe: 'client', path: ['seen', 'damage', 'mob'], since: 'strike', op: 'after>=', value: 1 },
  ]
  assert.deepEqual(await capture(assertions, { driver, operator: null, actorName: 'Ann', label: 'x' }), [1, 1])
  bot.emit('physicsTick')
  bot.emit('physicsTick')
  bot._client.emit('damage_event', { entityId: 2 })
  assert.deepEqual(await capture(assertions, { driver, operator: null, actorName: 'Ann', label: 'x', marks: { strike: 2 } }), [2, 1])
  assert.deepEqual(await capture(assertions, { driver, operator: null, actorName: 'Ann', label: 'x', marks: { strike: 3 } }), [2, 0])
  await assert.rejects(capture(assertions, { driver, operator: null, actorName: 'Ann', label: 'x', marks: {} }), /never set/)
  driver.detach()
})
