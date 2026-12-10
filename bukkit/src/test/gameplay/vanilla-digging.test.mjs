import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { createDigger, destroyProgress, enchantLevel } from './vanilla-digging.mjs'

const recorded = JSON.parse(readFileSync(new URL('./ledger-item-dig-recordings.json', import.meta.url), 'utf8'))
const FACES = ['down', 'up', 'north', 'south', 'west', 'east']
const ACTIONS = ['START_DESTROY_BLOCK', 'ABORT_DESTROY_BLOCK', 'STOP_DESTROY_BLOCK']
const { registry } = recorded

/** A bot holding the recorded item, under the recorded effects, aiming at the recorded block until it breaks. */
function digScene(scene) {
    const writes = []
    let sequence = scene.firstSequence - 1
    const block = { name: scene.block.name, position: { x: scene.block.position[0], y: scene.block.position[1], z: scene.block.position[2] } }
    const bot = {
        _client: { write: (name, body) => writes.push({ name, body }) },
        _nextSequence: () => ++sequence,
        heldItem: scene.held,
        entity: { onGround: true, effects: Object.fromEntries(scene.effects.map(effect => [registry.effects[effect.name].id, { id: registry.effects[effect.name].id, amplifier: effect.amplifier }])) },
        registry: { blocksByName: registry.blocks, materials: registry.materials, effectsByName: registry.effects },
        inventory: { slots: [] },
    }
    const digger = createDigger(bot, () => (block.name === 'air' ? null : { block, face: scene.block.face }))
    digger.state.delay = scene.destroyDelay
    digger.on(event => { if (event === 'broken') block.name = 'air' })
    return { bot, writes, digger }
}

/** Bot writes in the form the server recorded them. */
const asRecorded = writes => writes.map(({ name, body }) => name === 'arm_animation'
    ? { p: 'Punch' }
    : { p: 'PlayerAction', action: ACTIONS[body.status], pos: [body.location.x, body.location.y, body.location.z], direction: FACES[body.face], sequence: body.sequence })

for (const { case: name, scene, inputs, ticks } of recorded.cases) {
    test(`a dig sends what the vanilla client sent, tick for tick: ${name}`, () => {
        const { writes, digger } = digScene(scene)
        const sent = []
        for (let tick = 0; tick < ticks.length + 5; tick++) {
            for (const input of inputs.filter(entry => entry.tick === tick)) {
                if (input.click) digger.state.clicks++
                if (input.hold !== undefined) digger.hold(input.hold)
            }
            const before = writes.length
            digger.tick()
            sent.push(asRecorded(writes.slice(before)))
        }
        assert.deepEqual(sent.slice(0, ticks.length), ticks)
        assert.deepEqual(sent.slice(ticks.length).flat(), [], 'nothing after the client went quiet')
    })
}

test('a press lands the click and the held key on one tick: progress starts with the START', () => {
    const scene = recorded.cases.find(entry => entry.case === 'dig-dirt-hand').scene
    const { writes, digger } = digScene(scene)
    digger.press()
    const perTick = []
    for (let tick = 0; tick < 20; tick++) {
        const before = writes.length
        digger.tick()
        perTick.push(asRecorded(writes.slice(before)).map(packet => packet.action ?? packet.p))
    }
    assert.deepEqual(perTick[0], ['START_DESTROY_BLOCK', 'Punch', 'Punch'])
    // dirt by hand adds 1/15 a tick from the START tick on, so the fifteenth tick (index 14) breaks it
    assert.deepEqual(perTick[14], ['STOP_DESTROY_BLOCK', 'Punch'])
    assert.ok(perTick.slice(1, 14).every(packets => packets.length === 1 && packets[0] === 'Punch'))
})

test('the per-tick break progress follows the client float formula', () => {
    const at = (name, held, effects = [], onGround = true) => destroyProgress({
        heldItem: held, entity: { onGround, effects: Object.fromEntries(effects.map(([effect, amplifier]) => [registry.effects[effect].id, { id: registry.effects[effect].id, amplifier }])) },
        registry: { blocksByName: registry.blocks, materials: registry.materials, effectsByName: registry.effects }, inventory: { slots: [] },
    }, { name })
    const iron = { name: 'iron_pickaxe', type: registry.items.iron_pickaxe }
    assert.equal(at('dirt', null), Math.fround(Math.fround(1 / 0.5) / 30))
    assert.equal(at('stone', null), Math.fround(Math.fround(1 / 1.5) / 100))
    assert.equal(at('stone', iron), Math.fround(Math.fround(6 / 1.5) / 30))
    assert.equal(at('stone', iron, [['Haste', 1]]), Math.fround(Math.fround(Math.fround(6 * Math.fround(1.4)) / 1.5) / 30))
    assert.equal(at('stone', iron, [], false), Math.fround(Math.fround(Math.fround(6 / 5) / 1.5) / 30))
    assert.equal(at('stone', { ...iron, enchants: [{ name: 'efficiency', lvl: 5 }] }), Math.fround(Math.fround(32 / 1.5) / 30))
    const underwater = (helmet) => destroyProgress({
        heldItem: iron, entity: { onGround: true, effects: {} }, _getBlockAtEyeLevel: () => ({ name: 'water' }),
        registry: { blocksByName: registry.blocks, materials: registry.materials, effectsByName: registry.effects }, inventory: { slots: { 5: helmet } },
    }, { name: 'stone' })
    assert.equal(underwater(null), Math.fround(Math.fround(Math.fround(6 * Math.fround(0.2)) / 1.5) / 30))
    assert.equal(underwater({ enchants: [{ name: 'aqua_affinity', lvl: 1 }] }), at('stone', iron))
    assert.equal(at('stone', iron, [['MiningFatigue', 0]]), Math.fround(Math.fround(Math.fround(6 * Math.fround(0.3)) / 1.5) / 30))
})

test('efficiency reads from the raw 26.x enchantments component through the registry', () => {
    const bot = { registry: { enchantments: { 21: { name: 'efficiency' } } } }
    assert.equal(enchantLevel(bot, { enchants: { enchantments: [{ id: 21, level: 5 }] } }, 'efficiency'), 5)
    assert.equal(enchantLevel(bot, { enchants: [{ name: 'efficiency', lvl: 3 }] }, 'efficiency'), 3)
    assert.equal(enchantLevel(bot, { get enchants() { throw new Error('unknown version') } }, 'efficiency'), 0)
})

test('a dig that replaces a pending one settles the old promise with "Digging aborted" and keeps the same packets', async () => {
    const { EventEmitter } = await import('node:events')
    const { installDigging } = await import('./vanilla-digging.mjs')
    const scene = recorded.cases.find(entry => entry.case === 'dig-dirt-hand').scene
    const run = async replace => {
        const writes = []
        let sequence = 0
        const at = (x, y, z) => ({ x, y, z, offset: (dx, dy, dz) => at(x + dx, y + dy, z + dz) })
        const first = { name: 'dirt', position: at(92, -59, 102) }
        const second = { name: 'dirt', position: at(92, -59, 102) }
        const bot = Object.assign(new EventEmitter(), {
            _client: { write: (name, body) => writes.push({ name, body }) }, _nextSequence: () => ++sequence,
            heldItem: null, entity: { onGround: true, effects: {} }, inventory: { slots: [] },
            registry: { blocksByName: registry.blocks, materials: registry.materials, effectsByName: registry.effects },
        })
        installDigging(bot, () => ({ block: first, face: scene.block.face }))
        const outcome = []
        const one = bot.dig(first, 'ignore').then(() => outcome.push('first resolved'), error => outcome.push(`first: ${error.message}`))
        bot.emit('physicsTick')
        let two = null
        if (replace) two = bot.dig(second, 'ignore').then(() => outcome.push('second resolved'), error => outcome.push(`second: ${error.message}`))
        for (let tick = 0; tick < 20; tick++) bot.emit('physicsTick')
        await Promise.race([Promise.all([one, two]), new Promise(resolve => setTimeout(resolve, 50))])
        return { outcome, packets: writes.map(({ name, body }) => `${name}:${body.status ?? body.hand}`) }
    }
    const replaced = await run(true)
    assert.deepEqual(replaced.outcome, ['first: Digging aborted', 'second resolved'])
    // the wire is what it was before the fix: a release and a new press in one tick, so one more click swing
    const { writes, digger } = digScene(scene)
    digger.press(); digger.tick()
    digger.release(); digger.press()
    for (let tick = 0; tick < 20; tick++) digger.tick()
    assert.deepEqual(replaced.packets, writes.map(({ name, body }) => `${name}:${body.status ?? body.hand}`))
})
