import test from 'node:test'
import assert from 'node:assert/strict'
import { CHAT_MESSAGE_LIMIT, dataGetBlockItems, parseSnbtItems } from './ledger-item-actions.mjs'

const entry = (slot, filler) => `{Slot: ${slot}b, id: "minecraft:snowball", count: 1, components: {"minecraft:custom_data": {PublicBukkitValues: {"adapt:orb": "${filler}"}}}}`
const listReply = entries => `10, 71, -30 has the following block data: [${entries.join(', ')}]`

test('an item list reply cut at the chat cap throws instead of dropping the cut entry', () => {
    const whole = listReply([0, 1, 2, 3].map(slot => entry(slot, 'x'.repeat(1200))))
    assert.ok(whole.length > CHAT_MESSAGE_LIMIT)
    assert.throws(() => parseSnbtItems(whole.slice(0, CHAT_MESSAGE_LIMIT)), /chat cap/)
})

test('an item list reply that ends inside an entry throws', () => {
    const whole = listReply([entry(0, 'a'), entry(1, 'b')])
    assert.throws(() => parseSnbtItems(whole.slice(0, whole.length - 6)), /ends inside an entry/)
})

test('a crafter of four long Adapt items reads back all four, one entry per command', async () => {
    const items = [0, 1, 2, 3].map(slot => entry(slot, 'y'.repeat(1200)))
    const commands = []
    const env = {
        context: {
            bot: { on: (_event, listener) => { env.listener = listener }, off: () => { env.listener = null } },
            async command(command) {
                commands.push(command)
                const index = command.match(/Items\[(\d+)\]$/)
                if (/^\/execute if data/.test(command)) env.listener(`Test passed, count: ${items.length}`)
                else if (index) env.listener(`10, 71, -30 has the following block data: ${items[Number(index[1])]}`)
            },
        },
    }
    const text = await dataGetBlockItems(env, { x: 10, y: 71, z: -30 })
    assert.ok(text.split('\n').every(line => line.length < CHAT_MESSAGE_LIMIT))
    assert.deepEqual(parseSnbtItems(text).map(found => found.slot), [0, 1, 2, 3])
    assert.equal(parseSnbtItems(text).reduce((sum, found) => sum + found.count, 0), 4)
    assert.deepEqual(commands, ['/execute if data block 10 71 -30 Items[]', ...[0, 1, 2, 3].map(index => `/data get block 10 71 -30 Items[${index}]`)])
})

test('an empty container reads as no entries', async () => {
    const env = {
        context: {
            bot: { on: (_event, listener) => { env.listener = listener }, off: () => {} },
            async command() { env.listener('Test failed') },
        },
    }
    assert.deepEqual(parseSnbtItems(await dataGetBlockItems(env, { x: 0, y: 0, z: 0 })), [])
})
