import test from 'node:test'
import assert from 'node:assert/strict'
import { Vector, sceneBot, vec } from './click-scenes.mjs'
import { createDriver } from './ledger-beats.mjs'
import { vanillaClicks } from './vanilla-clicks.mjs'

const STEP = 0.15 * Math.PI / 180

/**
 * A bot over a stone whose crosshair hit follows its look, turning in mineflayer's 0.15 degree mouse steps. Every use
 * stroke must aim at the clicked face's centre: a stroke that aims at the last hit drifts a step at a time.
 */
test('repeated use strokes on one block keep aiming at the face centre', async () => {
    const scene = { main: 'brush', off: null, sneak: false, position: [100.5, -60, 100.5], yaw: 0, pitch: 17.22,
        block: { name: 'suspicious_sand', position: [100, -60, 102], face: 'UP', intersect: [100.5, -59, 102.5] } }
    const { bot } = sceneBot(scene)
    const eye = () => bot.entity.position.offset(0, bot.entity.eyeHeight, 0)
    const topHit = () => {
        const e = eye()
        const d = { x: -Math.sin(bot.entity.yaw) * Math.cos(bot.entity.pitch), y: Math.sin(bot.entity.pitch), z: -Math.cos(bot.entity.yaw) * Math.cos(bot.entity.pitch) }
        const t = (-59 - e.y) / d.y
        return new Vector(e.x + d.x * t, -59, e.z + d.z * t)
    }
    const block = () => ({ name: 'suspicious_sand', position: vec([100, -60, 102]), face: 1, intersect: topHit(), shapes: [[0, 0, 0, 1, 1, 1]] })
    bot.world.raycast = () => block()
    bot.blockAtCursor = () => block()
    const targets = []
    bot.lookAt = async point => {
        targets.push(point)
        const e = eye()
        const delta = point.minus(e)
        const yaw = Math.atan2(-delta.x, -delta.z)
        const pitch = Math.atan2(delta.y, Math.hypot(delta.x, delta.z))
        bot.entity.yaw += Math.round((yaw - bot.entity.yaw) / STEP) * STEP
        bot.entity.pitch += Math.round((pitch - bot.entity.pitch) / STEP) * STEP
    }
    vanillaClicks(bot)
    const driver = createDriver(bot)
    const aims = []
    try {
        for (let stroke = 0; stroke < 12; stroke++) {
            await driver.click('use')
            aims.push(topHit())
        }
    } finally { driver.detach() }
    // each stroke turns toward the top face's centre, never toward where the last stroke's quantized look landed
    assert.equal(targets.length, 12)
    for (const point of targets) assert.deepEqual([point.x, point.y, point.z], [100.5, -59, 102.5], `stroke aimed at ${point.x} ${point.y} ${point.z}`)
})
