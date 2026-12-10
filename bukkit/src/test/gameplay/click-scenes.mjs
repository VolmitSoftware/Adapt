// Test support: bots that stand in a recorded client scene (ledger-item-click-recordings.json) and the bot's writes
// in the form the server recorded them.
import { EventEmitter } from 'node:events'
import { readFileSync } from 'node:fs'

export const recordings = JSON.parse(readFileSync(new URL('./ledger-item-click-recordings.json', import.meta.url), 'utf8'))
export const FACES = ['DOWN', 'UP', 'NORTH', 'SOUTH', 'WEST', 'EAST']
export const HANDS = ['MAIN_HAND', 'OFF_HAND']
export const round = (value, places) => Number(value.toFixed(places))

export class Vector {
    constructor(x, y, z) { Object.assign(this, { x, y, z }) }
    offset(dx, dy, dz) { return new Vector(this.x + dx, this.y + dy, this.z + dz) }
    plus(other) { return this.offset(other.x, other.y, other.z) }
    minus(other) { return this.offset(-other.x, -other.y, -other.z) }
    floored() { return new Vector(Math.floor(this.x), Math.floor(this.y), Math.floor(this.z)) }
    equals(other) { return this.x === other.x && this.y === other.y && this.z === other.z }
    distanceTo(other) { return Math.hypot(this.x - other.x, this.y - other.y, this.z - other.z) }
}
export const vec = ([x, y, z]) => new Vector(x, y, z)

/**
 * A bot standing where the recorded client stood, holding what it held, with the recorded block and entity in view.
 * It ticks when waited on, turns when told to look, and has mineflayer's cursor lookups over the scene.
 */
export function sceneBot(scene) {
    const writes = []
    let sequence = 0
    const eyeHeight = scene.sneak ? 1.27 : 1.62
    const blockHit = () => {
        const block = scene.block
        return block ? { name: block.name, position: vec(block.position), face: FACES.indexOf(block.face), intersect: vec(block.intersect) } : null
    }
    const bot = Object.assign(new EventEmitter(), {
        username: 'Scene',
        _client: { write: (name, body) => writes.push({ name, body }) },
        _nextSequence: () => ++sequence,
        entity: { position: vec(scene.position), yaw: Math.PI - scene.yaw * Math.PI / 180, pitch: -scene.pitch * Math.PI / 180, eyeHeight, crouching: scene.sneak },
        getControlState: control => control === 'sneak' && scene.sneak,
        setControlState: () => {},
        clearControlStates: () => {},
        supportFeature: () => true,
        heldItem: scene.main ? { name: scene.main } : null,
        inventory: { slots: { 45: scene.off ? { name: scene.off } : null }, items: () => [] },
        registry: { blocksByName: { stone: {}, chest: {}, dirt: {} } },
        game: { gameMode: 'survival' },
        food: 20,
        entities: {},
        world: {
            raycast: (eye, direction, range) => {
                const hit = blockHit()
                return hit && hit.intersect.distanceTo(eye) <= range ? hit : null
            },
        },
        blockAt: () => null,
        blockAtCursor: range => bot.world.raycast(bot.entity.position.offset(0, eyeHeight, 0), null, range),
        /** mineflayer's: an entity whose position is within reach and whose box the look ray meets. */
        entityAtCursor: range => Object.values(bot.entities).find(entity => entity.position.distanceTo(bot.entity.position) <= range) ?? null,
        swingArm: hand => writes.push({ name: 'arm_animation', body: { hand: hand === 'left' ? 1 : 0 } }),
        lookAt: async point => {
            const eye = bot.entity.position.offset(0, eyeHeight, 0)
            const delta = point.minus(eye)
            bot.entity.yaw = Math.atan2(-delta.x, -delta.z)
            bot.entity.pitch = Math.atan2(delta.y, Math.hypot(delta.x, delta.z))
        },
        waitForTicks: async ticks => { for (let tick = 0; tick < (ticks ?? 1); tick++) bot.emit('physicsTick') },
        activateItem: offHand => { bot.usingHeldItem = true; writes.push({ name: 'use_item', body: { hand: offHand ? 1 : 0, sequence: ++sequence, rotation: { x: 0, y: 0 } } }) },
        deactivateItem: () => { bot.usingHeldItem = false; writes.push({ name: 'block_dig', body: { status: 5 } }) },
        usingHeldItem: false,
    })
    if (scene.entity) bot.entities[scene.entity.id] = { ...scene.entity, position: vec(scene.entity.position) }
    return { bot, writes }
}

/** Bot writes in the form the server recorded them after translation to 26.3 (an off-hand swing does not survive it). */
export function asServerSees(writes) {
    return writes.flatMap(({ name, body }) => {
        if (name === 'arm_animation') return body.hand === 0 ? [{ p: 'Punch' }] : []
        if (name === 'block_place') {
            const { location: at } = body
            return [{ p: 'UseItemOn', hand: HANDS[body.hand], pos: [at.x, at.y, at.z], face: FACES[body.direction],
                loc: [round(at.x + body.cursorX, 4), round(at.y + body.cursorY, 4), round(at.z + body.cursorZ, 4)], inside: false, worldBorderHit: false, seq: body.sequence }]
        }
        if (name === 'use_item') return [{ p: 'UseItem', hand: HANDS[body.hand], seq: body.sequence, rot: [round(body.rotation.x, 2), round(body.rotation.y, 2)] }]
        if (name === 'use_entity') {
            const { location: at } = body
            return [{ p: 'Interact', hand: HANDS[body.hand], entity: body.target, loc: [round(at.x, 4), round(at.y, 4), round(at.z, 4)], sneak: body.sneaking }]
        }
        return [{ p: name }]
    })
}
