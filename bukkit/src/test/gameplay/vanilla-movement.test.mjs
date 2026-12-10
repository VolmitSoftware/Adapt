import test from 'node:test'
import assert from 'node:assert/strict'
import { existsSync, readFileSync } from 'node:fs'
import { createRequire } from 'node:module'
import { DEFAULTS, attributeValue, movementAttributes, simulateWithAttributes } from './vanilla-movement.mjs'

// The engine the bots run (prismarine-physics through the Multiplexor's mineflayer), so the replay is the bot's own motion.
const HARNESS = process.env.ADAPT_QA_MINEFLAYER_ENTRY ?? '/Users/creepshow/Developer/RemoteGit/VolmitSoftware/ServerMultiplexor/MultiplexorApp/tool/mineflayer/src/cli.mjs'
const engine = existsSync(HARNESS) ? (() => {
    const require = createRequire(HARNESS)
    const { Physics, PlayerState } = require('prismarine-physics')
    const { Vec3 } = require('vec3')
    const registry = require('prismarine-registry')('26.1')
    const Block = require('prismarine-block')(registry)
    return { Physics, PlayerState, Vec3, registry, Block }
})() : null
const skip = engine ? false : `no mineflayer at ${HARNESS}`
const recorded = JSON.parse(readFileSync(new URL('./ledger-movement-recordings.json', import.meta.url), 'utf8'))

/** The probe's lanes: the jump pad (top at y -56), the floor (top at y -60), a one-block step from x 2, and water three deep. */
function world(kind) {
    const { Block, registry, Vec3 } = engine
    const state = name => registry.blocksByName[name].defaultState
    const pick = (x, y, z) => {
        if (kind === 'pad') return y <= -57 ? 'stone' : 'air'
        if (y <= -61) return 'stone'
        if (kind === 'step' && y === -60 && x >= 2) return 'stone'
        if (kind === 'water' && y >= -60 && y <= -58) return 'water'
        return 'air'
    }
    return {
        getBlock(position) {
            const at = new Vec3(Math.floor(position.x), Math.floor(position.y), Math.floor(position.z))
            const block = Block.fromStateId(state(pick(at.x, at.y, at.z)), 0)
            block.position = at
            return block
        },
    }
}

/** A bot standing at the start, facing +x, under the attributes; `inputs(tick)` gives that tick's controls. */
function run(kind, start, attributes, inputs, ticks, wrapped = true, wire = null) {
    const { Physics, PlayerState, Vec3 } = engine
    const terrain = world(kind)
    const physics = Physics(engine.registry, terrain)
    const simulate = physics.simulatePlayer.bind(physics)
    const entityAttributes = wire ?? Object.fromEntries(Object.entries(attributes).map(([name, value]) => [`minecraft:${name}`, { value, modifiers: [] }]))
    const bot = {
        version: '26.1', jumpTicks: 0, jumpQueued: false, fireworkRocketDuration: 0, inventory: { slots: [] },
        entity: { position: new Vec3(start[0], start[1], 0.5), velocity: new Vec3(0, 0, 0), onGround: true, isInWater: false, isInLava: false, isInWeb: false,
            isCollidedHorizontally: false, isCollidedVertically: false, elytraFlying: false, attributes: entityAttributes, yaw: -Math.PI / 2, pitch: 0, effects: {} },
    }
    const positions = []
    // standing still first, as the probe's players did: on the ground with the resting downward pull
    const idle = { forward: false, back: false, left: false, right: false, jump: false, sprint: false, sneak: false }
    for (let tick = 0; tick < 5; tick++) new PlayerState(bot, idle) && simulate(new PlayerState(bot, idle), terrain).apply(bot)
    for (let tick = 0; tick < ticks; tick++) {
        const control = { forward: false, back: false, left: false, right: false, jump: false, sprint: false, sneak: false, ...inputs(tick) }
        const state = new PlayerState(bot, control)
        const next = wrapped ? simulateWithAttributes(physics, simulate, state, terrain, movementAttributes(bot.entity)) : simulate(state, terrain)
        next.apply(bot)
        positions.push([bot.entity.position.x - start[0], bot.entity.position.y - start[1]])
    }
    return positions
}

const INPUTS = {
    jump: tick => ({ jump: tick === 0 }),
    walk: () => ({ forward: true }),
    sneak: () => ({ forward: true, sneak: true }),
}

/** Client samples up to where the key was let go or a wall stopped it (the steps stop growing), the jump whole. */
function heldStretch(kind, samples) {
    if (kind === 'jump') return samples
    let previous = 0
    for (let index = 1; index < samples.length; index++) {
        const step = samples[index][0] - samples[index - 1][0]
        if (step < previous - 1e-9) return samples.slice(0, index)
        previous = step
    }
    return samples
}

/** Every recorded sample is a simulated tick, in order (the server skips a tick now and then, never invents one). */
function assertSubsequence(simulated, samples, tolerance, label) {
    let at = 0
    for (const sample of samples) {
        if (sample[0] === 0 && sample[1] === 0) continue
        const near = index => Math.abs(simulated[index][0] - sample[0]) <= tolerance(index) && Math.abs(simulated[index][1] - sample[1]) <= tolerance(index)
        while (at < simulated.length && !near(at)) at++
        assert.ok(at < simulated.length, `${label}: client sample ${JSON.stringify(sample)} is no simulated tick after #${at}`)
        at++
    }
}

for (const entry of recorded.cases) {
    test(`a bot moves as the client did under the attribute: ${entry.case}`, { skip }, () => {
        const simulated = run(entry.world, entry.start, entry.attributes, INPUTS[entry.kind], 80)
        // jumps are exact; walking carries the engine's float rounding of the heading, which the bot already had with no
        // attribute at all (about 2e-7 a tick against the client), so a walk sample may be that much off per tick walked
        const tolerance = entry.kind === 'jump' ? () => 1e-9 : tick => 1e-9 + 3e-7 * (tick + 1)
        assertSubsequence(simulated, heldStretch(entry.kind, entry.client), tolerance, entry.case)
    })
}

test('with every attribute at its default the bot moves byte for byte as the bare engine', { skip }, () => {
    for (const [kind, inputs, terrain] of [['jump', INPUTS.jump, 'pad'], ['walk', INPUTS.walk, 'flat'], ['sneak', INPUTS.sneak, 'flat'], ['walk', INPUTS.walk, 'step'], ['walk', INPUTS.walk, 'water']]) {
        const start = kind === 'jump' ? [10.5, -56] : [-4.5, -60]
        const sprintJump = tick => ({ ...inputs(tick), sprint: true, jump: tick % 7 === 0 })
        for (const controls of [inputs, sprintJump]) {
            const explicit = Object.fromEntries(Object.entries(DEFAULTS))
            assert.deepEqual(run(terrain, start, {}, controls, 60), run(terrain, start, {}, controls, 60, false), `${kind} on ${terrain}, no attributes`)
            assert.deepEqual(run(terrain, start, explicit, controls, 60), run(terrain, start, {}, controls, 60, false), `${kind} on ${terrain}, defaults sent`)
        }
    }
})

test('a modified tick leaves the engine constants and the state inputs as they were', { skip }, () => {
    const { Physics, PlayerState, Vec3 } = engine
    const terrain = world('water')
    const physics = Physics(engine.registry, terrain)
    const before = { ...physics }
    const bot = { version: '26.1', jumpTicks: 0, jumpQueued: false, fireworkRocketDuration: 0, inventory: { slots: [] },
        entity: { position: new Vec3(0.5, -60, 0.5), velocity: new Vec3(0, 0, 0), onGround: true, isInWater: true, attributes: {}, yaw: 0, pitch: 0, effects: {} } }
    const state = new PlayerState(bot, { forward: true, jump: true })
    simulateWithAttributes(physics, physics.simulatePlayer.bind(physics), state, terrain, { ...DEFAULTS, gravity: 0.04, jump_strength: 0.6, step_height: 1.1, sneaking_speed: 0.6, water_movement_efficiency: 1 })
    assert.deepEqual({ ...physics }, before)
    assert.equal(state.jumpBoost, 0)
    assert.equal(state.depthStrider, 0)
})

test('attribute values apply their modifiers in the client order and read from any wire namespace', () => {
    assert.equal(attributeValue({ value: 0.1, modifiers: [{ operation: 0, amount: 0.1 }, { operation: 1, amount: 0.5 }, { operation: 2, amount: 1 }] }), (0.2 + 0.2 * 0.5) * 2)
    assert.deepEqual(movementAttributes({ attributes: { 'generic.gravity': { value: 0.04, modifiers: [] }, 'player.sneaking_speed': { value: 0.6, modifiers: [] } } }),
        { ...DEFAULTS, gravity: 0.04, sneaking_speed: 0.6 })
})

/**
 * Whether bots measured movement_speed before this plugin. Paper 26.3 sends the attribute as generic.movement_speed (the
 * 26.1 protocol's attribute key mapper, id 22); prismarine-physics looks it up as minecraft:movement_speed. Without the
 * plugin and its aliasing, a bot under movement_speed 0.2 walks at the default speed and misses the client's walk;
 * beats' guardAttributes (createDriver, so only the mutation lanes) aliased the name and those bots matched.
 */
test('before the plugin, movement_speed reached only bots behind beats guardAttributes', { skip }, async () => {
    const walk = recorded.cases.find(entry => entry.case === 'speed02')
    const samples = heldStretch('walk', walk.client)
    const tolerance = tick => 1e-9 + 3e-7 * (tick + 1)
    const onWire = { 'generic.movement_speed': { value: 0.2, modifiers: [] } }
    const bare = run('flat', walk.start, {}, INPUTS.walk, 80, false, { ...onWire })
    assert.throws(() => assertSubsequence(bare, samples, tolerance, 'bare engine'), /is no simulated tick/, 'the wire name alone is ignored: the bot walks at the default 0.1')
    const { guardAttributes } = await import('./ledger-beats.mjs')
    const handlers = {}
    const fake = { on: (event, handler) => { handlers[event] = handler } }
    guardAttributes(fake)
    const aliased = { entity: { attributes: { ...onWire } } }
    handlers.entityAttributes(aliased.entity)
    assertSubsequence(run('flat', walk.start, {}, INPUTS.walk, 80, false, aliased.entity.attributes), samples, tolerance, 'beats-aliased')
})
