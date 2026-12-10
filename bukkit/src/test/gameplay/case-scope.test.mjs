import test from 'node:test'
import assert from 'node:assert/strict'
import { caseGuard, caseScope, guardContext } from './case-scope.mjs'

/** The Multiplexor scenario context's sleep, waitUntil and command, which watch only the run's signal. */
function scenarioContext(sent) {
    const run = new AbortController()
    const sleep = (milliseconds, current = run.signal) => {
        current.throwIfAborted()
        return new Promise((resolve, reject) => {
            const cancel = () => { clearTimeout(timer); reject(current.reason) }
            const timer = setTimeout(() => { current.removeEventListener('abort', cancel); resolve() }, milliseconds)
            current.addEventListener('abort', cancel, { once: true })
        })
    }
    return {
        signal: run.signal,
        sleep,
        async waitUntil(predicate, { signal = run.signal, intervalMs = 5 } = {}) {
            for (;;) { signal.throwIfAborted(); if (await predicate()) return true; await sleep(intervalMs, signal) }
        },
        async command(text) { run.signal.throwIfAborted(); sent.push({ text, at: performance.now() }) },
    }
}

test('a timed-out case sends nothing after its abort, while the next case keeps going', async () => {
    const sent = []
    const context = guardContext(scenarioContext(sent))
    const first = new AbortController()
    // the leftover: a locate loop polling every few milliseconds, like ledger-beats locateSite
    const leftover = caseScope.run({ id: 'first', signal: first.signal }, async () => {
        for (;;) { await context.command('/adaptqa demo locate'); await context.sleep(5) }
    }).catch(error => error)
    await new Promise(resolve => setTimeout(resolve, 30))
    first.abort(new Error('case timed out'))
    const abortedAt = performance.now()
    const second = new AbortController()
    const next = caseScope.run({ id: 'second', signal: second.signal }, async () => {
        for (let round = 0; round < 6; round++) { await context.command('/adaptqa demo set'); await context.sleep(5) }
        await context.waitUntil(() => true)
    })
    await next
    const stopped = await leftover
    assert.match(String(stopped?.message), /case timed out/, 'the leftover loop ends with its case')
    assert.equal(sent.filter(entry => entry.text.includes('locate') && entry.at > abortedAt).length, 0, 'no locate after the abort')
    assert.equal(sent.filter(entry => entry.text.includes('set')).length, 6, 'the next case is untouched')
})

test('work outside any case and a second guard leave the context as it was', async () => {
    const sent = []
    const context = guardContext(scenarioContext(sent))
    assert.equal(guardContext(context), context)
    await context.command('/say outside')
    await context.sleep(1)
    assert.deepEqual(sent.map(entry => entry.text), ['/say outside'])
})

test('a leaked operator loop sends no chat and no packets after its case aborts', async () => {
    const chats = []
    const packets = []
    const bot = { chat: text => { chats.push(text); bot._client.write('chat_command', { command: text }) }, _client: { write: (name, body) => packets.push({ name, body }) } }
    caseGuard(bot)
    const first = new AbortController()
    // ledger-beats operator.run: bot.chat for the command and its sentinel, a raw timer between polls
    const leftover = caseScope.run({ id: 'first', signal: first.signal }, async () => {
        for (;;) {
            bot.chat('/adaptqa demo locate 1536 64')
            await new Promise(resolve => setTimeout(resolve, 5))
        }
    }).catch(error => error)
    const timer = caseScope.run({ id: 'first', signal: first.signal }, () => setInterval(() => bot._client.write('arm_animation', { hand: 0 }), 3))
    await new Promise(resolve => setTimeout(resolve, 25))
    first.abort(new Error('case timed out'))
    const counted = { chats: chats.length, packets: packets.length }
    const second = new AbortController()
    await caseScope.run({ id: 'second', signal: second.signal }, async () => { bot.chat('/adaptqa demo set arena') })
    await new Promise(resolve => setTimeout(resolve, 30))
    clearInterval(timer)
    assert.match(String((await leftover)?.message), /case timed out/)
    assert.deepEqual(chats.slice(counted.chats), ['/adaptqa demo set arena'], 'only the live case chats after the abort')
    assert.deepEqual(packets.slice(counted.packets).map(packet => packet.body.command ?? packet.name), ['/adaptqa demo set arena'], 'the dead case\'s timer writes nothing')
})
