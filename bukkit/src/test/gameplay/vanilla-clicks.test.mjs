import test from 'node:test'
import assert from 'node:assert/strict'
import { asServerSees, recordings, round, sceneBot, vec } from './click-scenes.mjs'
import { ClickNotSent, blockerOnLine, drainClicks, faceCentre, pick, predictUse, standingSpot, useOnCursor, vanillaClicks } from './vanilla-clicks.mjs'

/**
 * Sequence numbers compared by order only. The client aims at where it last drew the entity, which sits up to about
 * 1e-4 off the position the server sent, so interact points are compared to 1e-3.
 */
const comparable = packets => packets.map(({ seq, ...rest }) => ({
    ...rest, ...(rest.p === 'Interact' ? { loc: rest.loc.map(value => round(value, 3)) } : {}), ...(seq === undefined ? {} : { seq: 'n' }),
}))
const sequences = packets => packets.filter(packet => packet.seq !== undefined).map(packet => packet.seq)

for (const { case: name, scene, packets } of recordings.cases) {
    test(`a right click sends what the vanilla client sent: ${name}`, () => {
        const { bot, writes } = sceneBot(scene)
        useOnCursor(bot)
        const sent = asServerSees(writes)
        assert.deepEqual(comparable(sent), comparable(packets))
        const recorded = sequences(packets)
        assert.deepEqual(sequences(sent), recorded.map((_, index) => index + 1), 'one prediction sequence per use packet, in order')
    })
}

test('activateBlock turns first and writes the click a tick after the turn', async () => {
    const { bot, writes } = sceneBot(recordings.cases.find(entry => entry.case === 'e-stone-stone').scene)
    const order = []
    bot.lookAt = async () => { order.push('look'); bot.entity.pitch += 0.001 }
    bot.waitForTicks = async () => { order.push('tick') }
    vanillaClicks(bot)
    await bot.activateBlock({ position: vec([100, -60, 102]) }, { x: 0, y: 1, z: 0 })
    assert.deepEqual(order, ['look', 'tick'])
    assert.equal(writes[0].name, 'block_place')
})

test('releasing the use key sends nothing unless an item is being used', () => {
    const { bot } = sceneBot({ main: 'paper', off: null, sneak: false, position: [0, 0, 0], yaw: 0, pitch: -60 })
    let released = 0
    bot.deactivateItem = () => { released++ }
    vanillaClicks(bot)
    bot.activateItem()
    bot.deactivateItem()
    assert.equal(released, 0)
    bot.heldItem = { name: 'bow' }
    bot.game.gameMode = 'creative'
    bot.activateItem()
    bot.deactivateItem()
    assert.equal(released, 1)
})

test('a bow with no arrows passes the click on, as the client predicts', () => {
    const { bot } = sceneBot({ main: 'bow', off: null, sneak: false, position: [0, 0, 0], yaw: 0, pitch: 0 })
    assert.equal(predictUse(bot, bot.heldItem), 'pass')
    bot.inventory.items = () => [{ name: 'arrow' }]
    assert.equal(predictUse(bot, bot.heldItem), 'consume')
})

test('a click aims at the middle of the face on the block shape', () => {
    const chest = { shapes: [[0.0625, 0, 0.0625, 0.9375, 0.875, 0.9375]] }
    assert.deepEqual(faceCentre(chest, { x: 0, y: 1, z: 0 }), { x: 0.5, y: 0.875, z: 0.5 })
    assert.deepEqual(faceCentre({}, { x: 0, y: 0, z: -1 }), { x: 0.5, y: 0.5, z: 0 })
})

test('a plant with no collision shape is picked where mineflayer\'s raycast passes through it', () => {
    const { bot } = sceneBot({ main: 'bone_meal', off: null, sneak: false, position: [100.5, -60, 100.5], yaw: 0, pitch: 45 })
    bot.world.raycast = () => ({ name: 'grass_block', position: vec([100, -61, 102]), face: 1, intersect: vec([100.5, -60, 102.1]) })
    bot.blockAt = at => (at.x === 100 && at.y === -60 && at.z === 101 ? { name: 'oak_sapling', position: vec([100, -60, 101]), shapes: [] } : null)
    const target = pick(bot)
    assert.equal(target.block.name, 'oak_sapling')
    assert.equal(target.block.face, 1, 'entered from above')
})

/** A scene bot with the plugin, turning instantly, its click log drained. */
function pluginBot(scene) {
    const made = sceneBot(scene)
    made.bot.lookAt = async () => {}
    vanillaClicks(made.bot)
    drainClicks()
    return made
}

test('a block click past the client reach throws, sends nothing and logs why', async () => {
    const { bot, writes } = pluginBot({ main: 'paper', off: null, sneak: false, position: [100.5, -60, 100.5], yaw: 0, pitch: 0 })
    bot.world.raycast = () => null
    const far = { name: 'jukebox', position: vec([100, -60, 105]), shapes: [[0, 0, 0, 1, 1, 1]] }
    await assert.rejects(bot.activateBlock(far, { x: 0, y: 1, z: 0 }), error => error instanceof ClickNotSent && /click not sent: jukebox at 100,-60,105 \(5\.04 blocks from the eye\): out of reach/.test(error.message))
    assert.deepEqual(writes, [], 'no use_item fallback for a block the harness meant to click')
    const [entry] = drainClicks()
    assert.equal(entry.sent, false)
    assert.match(entry.reason, /out of reach/)
})

test('a block click whose ray meets another block first throws and names it', async () => {
    const { bot, writes } = pluginBot({ main: null, off: null, sneak: false, position: [100.5, -60, 100.5], yaw: 0, pitch: 0 })
    bot.world.raycast = () => ({ name: 'stone', position: vec([100, -59, 101]), face: 2, intersect: vec([100.5, -58.5, 101]) })
    await assert.rejects(bot.activateBlock({ name: 'anvil', position: vec([100, -59, 102]) }, { x: 0, y: 1, z: 0 }), /the crosshair ray meets stone at 100,-59,101 first/)
    assert.deepEqual(writes, [])
})

test('an entity click past the client reach throws; one in reach is logged with its packets', async () => {
    const scene = { main: 'paper', off: null, sneak: false, position: [100.5, -60, 100.5], yaw: 0, pitch: 20.777334,
        entity: { id: 9, name: 'villager', position: [100.5, -60, 104.5], width: 0.6, height: 1.95 } }
    const { bot, writes } = pluginBot(scene)
    await assert.rejects(bot.activateEntity(bot.entities[9]), /click not sent: villager #9 .*out of reach \(the client reaches 3\)/)
    assert.deepEqual(writes, [])
    bot.entities[9].position = vec([100.5, -60, 102.5])
    await bot.activateEntity(bot.entities[9])
    const log = drainClicks()
    assert.deepEqual(log.map(entry => entry.sent), [false, true])
    assert.deepEqual(log[1].packets.map(packet => packet.name), ['use_entity', 'arm_animation'])
})

test('an air click with empty hands and nothing in reach throws: the client sends nothing', () => {
    const { bot, writes } = pluginBot({ main: null, off: null, sneak: false, position: [100.5, -60, 100.5], yaw: 0, pitch: -60 })
    assert.throws(() => bot.activateItem(), /click not sent: the held item .*the client sends nothing/)
    assert.deepEqual(writes, [])
})

test('a standing spot is two blocks across from the point on free floor, toward the bot', () => {
    const { bot } = sceneBot({ main: null, off: null, sneak: false, position: [100.5, -60, 100.5], yaw: 0, pitch: 0 })
    bot.blockAt = at => ({ boundingBox: at.y === -61 ? 'block' : 'empty' })
    const spot = standingSpot(bot, { x: 100.5, y: -59, z: 106.5 }, 2)
    assert.deepEqual(spot, { x: 100, y: -60, z: 104 })
    bot.blockAt = () => ({ boundingBox: 'block' })
    assert.equal(standingSpot(bot, { x: 100.5, y: -59, z: 106.5 }, 2), null)
})

test('an empty jukebox passes a non-disc click on to the item use, as JukeboxBlock does', () => {
    const jukebox = (hasRecord, main) => {
        const { bot, writes } = sceneBot({ main, off: null, sneak: false, position: [100.5, -60, 100.5], yaw: 0, pitch: 17.22,
            block: { name: 'jukebox', position: [100, -60, 102], face: 'UP', intersect: [100.5, -59, 102.5] } })
        const raycast = bot.world.raycast
        bot.world.raycast = (...args) => ({ ...raycast(...args), getProperties: () => ({ has_record: hasRecord }) })
        useOnCursor(bot)
        return writes.map(({ name, body }) => `${name}:${body.hand}`)
    }
    assert.deepEqual(jukebox(false, 'snowball'), ['block_place:0', 'use_item:0', 'arm_animation:0'], 'the snowball is thrown')
    assert.deepEqual(jukebox(false, 'compass'), ['block_place:0', 'use_item:0', 'block_place:1'])
    assert.deepEqual(jukebox(false, 'music_disc_13'), ['block_place:0', 'arm_animation:0'])
    assert.deepEqual(jukebox(true, 'snowball'), ['block_place:0', 'arm_animation:0'])
})

test('a bot or mob on the line to the target is the blocker; a clear line has none', () => {
    const { bot } = sceneBot({ main: null, off: null, sneak: false, position: [100.5, -60, 100.5], yaw: 0, pitch: 0 })
    bot.world.raycast = () => null
    const target = { block: { name: 'stone', position: vec([100, -59, 104]) } }
    const eye = { x: 100.5, y: -58.38, z: 100.5 }
    const point = { x: 100.5, y: -58.5, z: 104 }
    assert.equal(blockerOnLine(bot, eye, point, target), null)
    bot.entities[67] = { id: 67, name: 'player', username: 'Other', position: vec([100.5, -60, 102.5]), width: 0.6, height: 1.8 }
    assert.equal(blockerOnLine(bot, eye, point, target), 'player #67')
    bot.blockAt = at => ({ boundingBox: at.y === -61 ? 'block' : 'empty' })
    const spot = standingSpot(bot, point, 2, 4.5, target)
    assert.ok(spot && blockerOnLine(bot, { x: spot.x + 0.5, y: spot.y + 1.62, z: spot.z + 0.5 }, point, target) === null, 'the spot sees past the bot')
})

/**
 * Recorded with the hidden 26.1.2 client on Paper 26.3 (proof-state/clicks/client-use1): one right click on the top of a
 * floor-level block two ahead, at full food, held item as named. Packet kinds per hand, as the server saw them.
 */
const USE_RECORDINGS = [
    { case: 'water bucket on stone', main: 'water_bucket', block: 'stone', packets: ['UseItemOn MAIN_HAND', 'UseItem MAIN_HAND', 'Punch'] },
    { case: 'lava bucket on stone', main: 'lava_bucket', block: 'stone', packets: ['UseItemOn MAIN_HAND', 'UseItem MAIN_HAND', 'Punch'] },
    { case: 'empty bucket at a water source', main: 'bucket', block: null, water: true, packets: ['UseItem MAIN_HAND', 'Punch'] },
    { case: 'golden apple at full food', main: 'golden_apple', block: 'stone', packets: ['UseItemOn MAIN_HAND', 'UseItem MAIN_HAND'] },
    { case: 'honey bottle at full food', main: 'honey_bottle', block: 'stone', packets: ['UseItemOn MAIN_HAND', 'UseItem MAIN_HAND'] },
    { case: 'can_always_eat food component at full food', main: { name: 'bread', components: [{ type: 'food', data: { nutrition: 1, saturation: 0.1, can_always_eat: true } }] },
        block: 'stone', packets: ['UseItemOn MAIN_HAND', 'UseItem MAIN_HAND'] },
    { case: 'bread at full food', main: 'bread', block: 'stone', packets: ['UseItemOn MAIN_HAND', 'UseItem MAIN_HAND', 'UseItemOn OFF_HAND'] },
]

for (const recording of USE_RECORDINGS) {
    test(`a held item's use goes out as the client sent it: ${recording.case}`, () => {
        const scene = { main: null, off: null, sneak: false, position: [113.5, -60, 100.5], yaw: 0, pitch: 17.22,
            ...(recording.block ? { block: { name: recording.block, position: [113, -60, 102], face: 'UP', intersect: [113.5, -59, 102.5003] } } : {}) }
        const { bot, writes } = sceneBot(scene)
        bot.heldItem = typeof recording.main === 'string' ? { name: recording.main } : recording.main
        if (recording.water) {
            bot.world.raycast = () => null
            bot.blockAt = at => (at.x === 113 && at.y === -60 && at.z === 102 ? { name: 'water', boundingBox: 'empty', getProperties: () => ({ level: 0 }) }
                : at.y < -60 ? { name: 'stone', boundingBox: 'block' } : { name: 'air', boundingBox: 'empty' })
        }
        useOnCursor(bot)
        assert.deepEqual(asServerSees(writes).map(packet => `${packet.p}${packet.hand ? ` ${packet.hand}` : ''}`), recording.packets)
    })
}

test('mineflayer placement aims first and names the block under the crosshair, or sends nothing', async () => {
    const scene = { main: 'stone', off: null, sneak: false, position: [100.5, -60, 100.5], yaw: 0, pitch: 17.22,
        block: { name: 'stone', position: [100, -60, 102], face: 'UP', intersect: [100.5, -59, 102.5003] } }
    const { bot, writes } = pluginBot(scene)
    const order = []
    bot.lookAt = async () => { order.push('look'); bot.entity.pitch -= 0.001 }
    bot.waitForTicks = async () => { order.push('tick') }
    const clientWrite = bot._client.write
    bot._client.write = (name, body) => { order.push(name); clientWrite(name, body) }
    await bot._genericPlace({ name: 'stone', position: vec([100, -60, 102]) }, { x: 0, y: 1, z: 0 }, { swingArm: 'right' })
    assert.deepEqual(order, ['look', 'tick', 'block_place', 'arm_animation'])
    assert.deepEqual(writes[0].body.location, vec([100, -60, 102]))
    await assert.rejects(bot._genericPlace({ name: 'dirt', position: vec([100, -60, 103]) }, { x: 0, y: 1, z: 0 }, {}), /click not sent: dirt at 100,-60,103/)
    assert.equal(writes.length, 2, 'nothing written for a block the crosshair is not on')
})
