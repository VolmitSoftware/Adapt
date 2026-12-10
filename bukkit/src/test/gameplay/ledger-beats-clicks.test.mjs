import test from 'node:test'
import assert from 'node:assert/strict'
import { asServerSees, recordings, sceneBot } from './click-scenes.mjs'
import { createDriver } from './ledger-beats.mjs'
import { vanillaClicks } from './vanilla-clicks.mjs'

/** Every way a scenario presses use: a click, a held key let go, and a held key ended by the lease release. */
const ENTRY_POINTS = {
    click: driver => driver.click('use'),
    'key down and up': async driver => { await driver.keys({ use: true }, 5); await driver.keys({ use: false }, 0) },
    'key down, then release': async driver => { await driver.keys({ use: true }, 5); driver.release() },
}

const shape = packets => packets.map(packet => `${packet.p}${packet.hand ? ` ${packet.hand}` : ''}`)

for (const { case: name, scene, packets } of recordings.cases) {
    for (const [entry, press] of Object.entries(ENTRY_POINTS)) {
        test(`a beats right click (${entry}) sends each packet the client sent once: ${name}`, async () => {
            const { bot, writes } = sceneBot(scene)
            vanillaClicks(bot)
            const driver = createDriver(bot)
            try { await press(driver) } finally { driver.detach() }
            const sent = asServerSees(writes)
            assert.deepEqual(shape(sent), shape(packets))
            const uses = sent.filter(packet => packet.seq !== undefined).map(packet => packet.seq)
            assert.equal(new Set(uses).size, uses.length, 'no prediction sequence twice')
        })
    }
}
