import assert from 'node:assert/strict'
import { test } from 'node:test'
import { createQa, playerName, TRANSCRIPT_LIMIT } from './ledger-qa.mjs'

function fakeContext(respond) {
  const listeners = new Set()
  const sent = []
  const bot = {
    on: (event, listener) => { if (event === 'messagestr') listeners.add(listener) },
    off: (event, listener) => { if (event === 'messagestr') listeners.delete(listener) },
    chat: command => {
      sent.push(command)
      const token = command.split(' ').at(-1)
      setImmediate(() => { for (const line of respond(command, token)) for (const listener of [...listeners]) listener(line) })
    },
  }
  const waitUntil = async (condition, { timeoutMs = 1000 } = {}) => {
    const deadline = Date.now() + timeoutMs
    while (Date.now() < deadline) {
      if (await condition()) return
      await new Promise(resolve => setImmediate(resolve))
    }
    throw new Error('timeout')
  }
  return { bot, waitUntil, sent }
}

const echo = (command, token) => [`ADAPT_QA PROOF ${token} 0 1 ${JSON.stringify({ ok: true, echo: command })}`]

test('formats every subcommand with the player first and the token last', async () => {
  const context = fakeContext(echo)
  const qa = createQa(context)
  const actor = { bot: { username: 'AQAp1234' } }
  await qa.reset(actor)
  await qa.skill(actor, 'swords', 30)
  await qa.knowledge('AQAp1234', 'swords', 100)
  await qa.power(actor, 5)
  await qa.learn(actor, 'adapt:sword/machete', 2)
  await qa.masterwork(actor, 'swords', true)
  await qa.masterwork(actor, 'swords', 'off')
  await qa.perk(actor, 'swords', 'adapt:swords/masterwork_perk')
  await qa.perk(actor, 'swords', null)
  await qa.mastery(actor, 'swords.venomed-edge', 'buy')
  await qa.capstone(actor, 'swords', 'grant')
  await qa.mutate(actor, 'swords', 'agility')
  await qa.unmutate(actor)
  await qa.give(actor, 'swords/tool/whetstone', 1)
  await qa.give(actor, 'swords/tool/whetstone', 2, 'keen')
  await qa.debug(actor, false)
  await qa.cooldowns(actor)
  await qa.probe(actor)
  await qa.fired(actor, 'adapt:sword/machete')
  await qa.face(actor, { bot: { username: 'AQAo1234' } }, 2.5)
  await qa.place('AQAp1234', 0.5, 100, -3)
  await qa.give(actor, 'minecraft:iron_sword', 1)
  await qa.target(actor, 'mwproof')
  await qa.golem(actor, 'bind', 'snow_golem', 'blank', 2, 0)
  await qa.golem(actor, 'node', 'harvest', 3, -1, 0)
  await qa.golem(actor, 'cargo', 'minecraft:wheat', 8)
  await qa.golem(actor, 'health', 0.2)
  await qa.golem(actor, 'mode', 'work')
  await qa.golem(actor, 'snapshot')
  await qa.golem(actor, 'clear')
  const bare = context.sent.map(command => command.replace(/ p[0-9a-f]{6}[0-9a-z]+$/, ''))
  assert.deepEqual(bare, [
    '/adaptqa proof reset AQAp1234',
    '/adaptqa proof skill AQAp1234 swords 30',
    '/adaptqa proof knowledge AQAp1234 swords 100',
    '/adaptqa proof power AQAp1234 5',
    '/adaptqa proof learn AQAp1234 adapt:sword/machete 2',
    '/adaptqa proof masterwork AQAp1234 swords on',
    '/adaptqa proof masterwork AQAp1234 swords off',
    '/adaptqa proof perk AQAp1234 swords adapt:swords/masterwork_perk',
    '/adaptqa proof perk AQAp1234 swords none',
    '/adaptqa proof mastery AQAp1234 swords.venomed-edge buy',
    '/adaptqa proof capstone AQAp1234 swords grant',
    '/adaptqa proof mutate AQAp1234 swords agility',
    '/adaptqa proof unmutate AQAp1234 all',
    '/adaptqa proof give AQAp1234 swords/tool/whetstone 1',
    '/adaptqa proof give AQAp1234 swords/tool/whetstone 2 keen',
    '/adaptqa proof debug AQAp1234 off',
    '/adaptqa proof cooldowns AQAp1234',
    '/adaptqa proof probe AQAp1234',
    '/adaptqa proof fired AQAp1234 adapt:sword/machete',
    '/adaptqa proof face AQAp1234 AQAo1234 2.5',
    '/adaptqa proof place AQAp1234 0.5 100 -3',
    '/adaptqa proof give AQAp1234 minecraft:iron_sword 1',
    '/adaptqa proof target AQAp1234 mwproof',
    '/adaptqa proof golem AQAp1234 bind snow_golem blank 2 0',
    '/adaptqa proof golem AQAp1234 node harvest 3 -1 0',
    '/adaptqa proof golem AQAp1234 cargo minecraft:wheat 8',
    '/adaptqa proof golem AQAp1234 health 0.2',
    '/adaptqa proof golem AQAp1234 mode work',
    '/adaptqa proof golem AQAp1234 snapshot',
    '/adaptqa proof golem AQAp1234 clear',
  ])
})

test('every call gets a fresh token and the reply is matched to it', async () => {
  const context = fakeContext((command, token) => [
    `ADAPT_QA PROOF ${token}x 0 1 {"ok":false}`,
    `ADAPT_QA PROOF ${token} 1 2 ,"token":"${token}"}`,
    `ADAPT_QA PROOF ${token} 0 2 {"ok":true`,
  ])
  const qa = createQa(context)
  const first = await qa.probe('AQAp1234')
  const second = await qa.probe('AQAp1234')
  assert.equal(first.ok, true)
  assert.notEqual(first.token, second.token)
  assert.equal(new Set(context.sent.map(command => command.split(' ').at(-1))).size, 2)
})

test('tokens differ between two clients on one context', async () => {
  const context = fakeContext(echo)
  await createQa(context).probe('AQAp1234')
  await createQa(context).probe('AQAp1234')
  const [a, b] = context.sent.map(command => command.split(' ').at(-1))
  assert.notEqual(a, b)
})

test('errors reject and are recorded in the transcript', async () => {
  const context = fakeContext(() => ['ADAPT_QA ERROR proof skill p1: Unknown skill nope'])
  const qa = createQa(context)
  await assert.rejects(qa.skill('AQAp1234', 'nope', 1), /Unknown skill nope/)
  assert.equal(qa.transcript.length, 1)
  assert.match(qa.transcript[0].error, /Unknown skill/)
  assert.ok(Number.isFinite(qa.transcript[0].ms))
})

test('transcript keeps replies, marks cases and stays bounded', async () => {
  const qa = createQa(fakeContext(echo))
  await qa.probe('AQAp1234')
  const mark = qa.mark()
  await qa.debug('AQAp1234', true)
  assert.equal(qa.since(mark).length, 1)
  assert.match(qa.since(mark)[0].command, /debug AQAp1234 on/)
  assert.equal(qa.since(mark)[0].reply.ok, true)
  for (let index = 0; index < TRANSCRIPT_LIMIT + 3; index++) await qa.cooldowns('AQAp1234')
  assert.equal(qa.transcript.length, TRANSCRIPT_LIMIT)
  assert.equal(qa.dropped, 5)
})

test('bad arguments throw before anything is sent', () => {
  const context = fakeContext(echo)
  const qa = createQa(context)
  assert.throws(() => qa.skill('AQAp1234', 'swords', 1.5), /whole number/)
  assert.throws(() => qa.masterwork('AQAp1234', 'swords', 'yes'), /on or off/)
  assert.throws(() => qa.mastery('AQAp1234', 'swords.venomed-edge', 'sell'), /buy, grant or reset/)
  assert.throws(() => qa.give('AQAp1234', 'two words', 1), /one word/)
  assert.throws(() => qa.probe({ bot: {} }), /player name/)
  assert.throws(() => playerName('has space'), /player name/)
  assert.throws(() => qa.place('AQAp1234', 0, Number.NaN, 0), /finite number/)
  assert.throws(() => qa.golem('AQAp1234', 'summon'), /Golem action must be/)
  assert.throws(() => qa.golem('AQAp1234', 'bind', 'snow_golem'), /takes 4 arguments/)
  assert.throws(() => qa.target('AQAp1234', 'two words'), /one word/)
  assert.equal(context.sent.length, 0)
})
