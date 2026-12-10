import assert from 'node:assert/strict'
import { test } from 'node:test'
import { ARENA_SPOT, CLEAN_BOX, IsolationFault, botReplaced, cleanBlock, cleanFills, createIsolation, parkingFor } from './ledger-isolation.mjs'
import { createHomes } from './ledger-run.mjs'

const ARENA = { world: 'adapt_gameplay_1', x: 0.5, y: 100, z: 12.5, yaw: 0, pitch: 0, gamemode: 'spectator' }
const SPAWN = { world: 'world', x: 7.5, y: 142, z: -3.5, yaw: 90, pitch: 0, gamemode: 'survival' }

function bot(username, at = SPAWN) {
  return { username, entity: { position: { x: at.x, y: at.y, z: at.z } } }
}

/** A server that knows each bot's spot, moves a bot's client when `move` allows it, and records every command. */
function server(bots, { worlds = new Set(['world', 'adapt_gameplay_1']), move = () => true, reply = () => null } = {}) {
  const sent = []
  const where = new Map(bots.map(each => [each.username, { ...SPAWN, ...each.entity.position }]))
  const send = async (context, command, response) => {
    sent.push(command)
    const [, , action, name, ...rest] = command.split(' ')
    const token = rest.at(-1)
    assert.equal(response, `HOME ${token}`)
    const custom = reply(action, name)
    if (custom) return custom
    const target = bots.find(each => each.username === name)
    if (action === 'mark') {
      const spot = where.get(name)
      return { ok: true, location: { world: spot.world, x: spot.x, y: spot.y, z: spot.z, yaw: spot.yaw, pitch: spot.pitch }, gamemode: spot.gamemode }
    }
    const [world, x, y, z, yaw, pitch, gamemode] = rest
    if (!worlds.has(world)) return { ok: false, refused: 'WORLD_GONE', world }
    const from = where.get(name)
    const spot = { world, x: Number(x), y: Number(y), z: Number(z), yaw: Number(yaw), pitch: Number(pitch), gamemode }
    where.set(name, spot)
    if (move(name)) setImmediate(() => { target.entity.position = { x: spot.x, y: spot.y, z: spot.z } })
    return { ok: true, from: { world: from.world }, location: spot, gamemode, respawned: name === 'dead', dismounted: false }
  }
  return { send, sent, where }
}

const spots = entries => new Map(entries)

test('mark reads each bot world, position and gamemode through /adaptqa home mark', async () => {
  const operator = bot('G1Admin1')
  const fake = server([operator])
  fake.where.set('G1Admin1', ARENA)
  const isolation = createIsolation({}, { send: fake.send })
  const marked = await isolation.mark([operator])
  assert.deepEqual(marked.get('G1Admin1'), ARENA)
  assert.match(fake.sent[0], /^\/adaptqa home mark G1Admin1 h[0-9a-f]{6}1$/)
})

class Vec {
  constructor(x, y, z) { this.x = x; this.y = y; this.z = z }
}

const NAMES = ['air', 'stone', 'water', 'cobblestone']
const ID = Object.fromEntries(NAMES.map((name, index) => [name, index]))

/** A client world that answers like the fixture arena: stone floor within 20 blocks at y 99, air elsewhere, plus `extra`. */
function arenaWorld(extra = new Map(), { missing = () => false } = {}) {
  const at = (x, y, z) => extra.get(`${x},${y},${z}`) ?? (y === 99 && Math.abs(x) <= 20 && Math.abs(z) <= 20 ? 'stone' : 'air')
  return {
    extra,
    getColumnAt: pos => {
      const cx = Math.floor(pos.x / 16)
      const cz = Math.floor(pos.z / 16)
      if (missing(cx, cz)) return null
      return { getBlockStateId: local => ID[at(cx * 16 + local.x, local.y, cz * 16 + local.z)] }
    },
    getBlockStateId: pos => ID[at(Math.floor(pos.x), Math.floor(pos.y), Math.floor(pos.z))],
  }
}

function worldBot(username, at, world = arenaWorld()) {
  return {
    username, world, entities: {},
    registry: { blocksByStateId: Object.fromEntries(NAMES.map((name, index) => [index, { name }])) },
    entity: { position: new Vec(at.x, at.y, at.z) },
  }
}

/** The operator's chat: records each command, answers the sync markers, and reports `entities` for the stored count. */
function chat({ entities = () => 0, onLine = () => {} } = {}) {
  const lines = []
  const command = async (line, expected) => {
    lines.push(line)
    onLine(line)
    if (line.startsWith('/tellraw')) return line.slice('/tellraw @s "'.length, -1)
    if (line.startsWith('/scoreboard players get')) return `${line.split(' ')[3]} has ${entities()} [adaptiso]`
    return expected === undefined ? undefined : 'ok'
  }
  return { lines, command }
}

const ARENA_HOME = { world: 'adapt_gameplay_0123456789abcdef0123456789abcdef', x: 2.5, y: 100, z: 0.5, yaw: 90, pitch: 0, gamemode: 'survival' }

test('restore puts the operator home, the actor on the arena centre and the opponent on a pad off every build line', async () => {
  const world = arenaWorld()
  const operator = worldBot('G1Admin1', ARENA)
  const actor = worldBot('AQAp1', SPAWN, world)
  const opponent = worldBot('AQAq1', SPAWN, world)
  const fake = server([operator, actor, opponent], { worlds: new Set(['adapt_gameplay_1', ARENA_HOME.world]) })
  const talk = chat({ onLine: line => { if (line.endsWith('fill -17 99 -24 -15 99 -22 minecraft:stone')) world.extra.set('-16,99,-23', 'stone') } })
  const isolation = createIsolation({ command: talk.command }, { send: fake.send, pollMs: 1 })
  const homes = spots([['G1Admin1', ARENA], ['AQAp1', ARENA_HOME], ['AQAq1', { ...ARENA_HOME, x: 2.5 }]])
  const evidence = await isolation.restore(homes, { operator, actor, opponent })
  assert.deepEqual(fake.sent.map(command => command.split(' ').slice(0, -1).join(' ')), [
    '/adaptqa home return G1Admin1 adapt_gameplay_1 0.5 100 12.5 0 0 spectator',
    `/adaptqa home return AQAp1 ${ARENA_HOME.world} 0.5 100 0.5 -90 0 survival`,
    `/adaptqa home return AQAq1 ${ARENA_HOME.world} -15.5 100 -22.5 -45 0 survival`,
  ])
  assert.deepEqual(talk.lines.slice(0, 2), [
    '/execute at AQAp1 run fill -17 99 -24 -15 99 -22 minecraft:stone',
    '/execute at AQAp1 run fill -17 100 -24 -15 102 -22 minecraft:air',
  ])
  assert.deepEqual(evidence.map(line => [line.player, line.x, line.z]), [['G1Admin1', 0.5, 12.5], ['AQAp1', 0.5, 0.5], ['AQAq1', -15.5, -22.5]])
})

test('the pad fills are sent again while the server has not loaded the pad chunk', async () => {
  const world = arenaWorld()
  const actor = worldBot('AQAp1', SPAWN, world)
  const opponent = worldBot('AQAq1', SPAWN, world)
  const fake = server([actor, opponent], { worlds: new Set([ARENA_HOME.world]) })
  let stoneFills = 0
  const talk = chat({ onLine: line => { if (/fill .* minecraft:stone$/.test(line) && ++stoneFills === 2) world.extra.set('-16,99,-23', 'stone') } })
  const isolation = createIsolation({ command: talk.command }, { send: fake.send, pollMs: 1 })
  await isolation.restore(spots([['AQAp1', ARENA_HOME], ['AQAq1', ARENA_HOME]]), { actor, opponent })
  assert.equal(stoneFills, 2)
  assert.equal(fake.where.get('AQAq1').x, -15.5)
})

test('a pad whose chunk the actor client has not loaded reads as unloaded, not air', async () => {
  const world = arenaWorld(new Map(), { missing: (cx, cz) => cx === -1 && cz === -2 })
  const actor = worldBot('AQAp1', SPAWN, world)
  const opponent = worldBot('AQAq1', SPAWN, world)
  const fake = server([actor, opponent], { worlds: new Set([ARENA_HOME.world]) })
  const isolation = createIsolation({ command: chat().command }, { send: fake.send, pollMs: 1, padTimeoutMs: 20 })
  await assert.rejects(isolation.restore(spots([['AQAp1', ARENA_HOME], ['AQAq1', ARENA_HOME]]), { actor, opponent }),
    /floor unloaded, feet unloaded, head unloaded/)
})

test('the parked opponent stands outside the clean box, off the +x and +z lines and within tracking range', () => {
  const park = parkingFor({ world: 'w', ...ARENA_SPOT })
  const dx = Math.floor(park.x)
  const dz = Math.floor(park.z)
  const inBox = dx >= CLEAN_BOX.min.x && dx <= CLEAN_BOX.max.x && dz >= CLEAN_BOX.min.z && dz <= CLEAN_BOX.max.z
  assert.equal(inBox, false)
  assert.ok(Math.abs(dz) > 3 && Math.abs(dx) > 3)
  assert.ok(Math.hypot(park.x - ARENA_SPOT.x, park.z - ARENA_SPOT.z) < 32)
  assert.equal(park.y, ARENA_SPOT.y)
})

test('restore fails as an isolation fault when the opponent pad never shows', async () => {
  const world = arenaWorld()
  const actor = worldBot('AQAp1', SPAWN, world)
  const opponent = worldBot('AQAq1', SPAWN, world)
  const fake = server([actor, opponent], { worlds: new Set([ARENA_HOME.world]) })
  world.extra.set('-16,100,-23', 'cobblestone')
  const isolation = createIsolation({ command: chat().command }, { send: fake.send, pollMs: 1, padTimeoutMs: 20 })
  await assert.rejects(isolation.restore(spots([['AQAp1', ARENA_HOME], ['AQAq1', ARENA_HOME]]), { actor, opponent }),
    error => error instanceof IsolationFault && /parking pad .* -16 100 -23 after 1 fills: floor air, feet cobblestone/.test(error.message))
  assert.equal(fake.where.get('AQAq1').world, 'world')
})

test('outside the fixture arena the actor keeps its home and clean is skipped', async () => {
  const actor = worldBot('AQAp1', SPAWN)
  const fake = server([actor])
  const talk = chat()
  const isolation = createIsolation({ command: talk.command }, { send: fake.send, pollMs: 1 })
  await isolation.restore(spots([['AQAp1', { ...SPAWN, x: 20.5 }]]), { actor })
  assert.equal(actor.entity.position.x, 20.5)
  assert.deepEqual(await isolation.clean(), { skipped: 'world is not the fixture arena' })
  assert.deepEqual(talk.lines, [])
})

test('cleanFills cover the whole box once, each under the fill limit, with stone only on the fixture floor', () => {
  const fills = cleanFills({ x: 0, y: 100, z: 0 })
  const volume = ({ x, y, z }, to) => (to.x - x + 1) * (to.y - y + 1) * (to.z - z + 1)
  const { min, max } = CLEAN_BOX
  let total = 0
  for (const fill of fills) {
    const [x1, y1, z1, x2, y2, z2] = fill.split(' ').slice(1, 7).map(Number)
    const size = volume({ x: x1, y: y1, z: z1 }, { x: x2, y: y2, z: z2 })
    assert.ok(size <= 32768, `${fill} fills ${size} blocks`)
    total += size
    if (fill.endsWith('stone')) assert.deepEqual([x1, y1, z1, x2, y2, z2], [-20, 99, -20, 20, 99, 20])
  }
  assert.equal(total, volume(min, max))
  assert.equal(cleanBlock(20, -1, -20), 'stone')
  assert.equal(cleanBlock(21, -1, 0), 'air')
  assert.equal(cleanBlock(0, 0, 0), 'air')
})

test('clean clears the box around the actor, then verifies the blocks on the client and the entity count on the server', async () => {
  const world = arenaWorld(new Map([['5,121,0', 'water'], ['3,100,0', 'stone'], ['40,99,0', 'stone']]))
  const actor = worldBot('AQAp1', SPAWN, world)
  const fake = server([actor], { worlds: new Set([ARENA_HOME.world]) })
  let entities = 2
  const talk = chat({ entities: () => entities, onLine: line => { if (/kill /.test(line)) entities = 0; if (/ run fill /.test(line)) world.extra.clear() } })
  const isolation = createIsolation({ command: talk.command }, { send: fake.send, pollMs: 1 })
  await isolation.restore(spots([['AQAp1', ARENA_HOME]]), { actor })
  const result = await isolation.clean()
  assert.deepEqual(result, { world: ARENA_HOME.world, x: 0, y: 100, z: 0, blocks: 'clean', entities: 0 })
  const stray = '@e[type=!minecraft:player,x=-41,y=99,z=-21,dx=108,dy=86,dz=50]'
  assert.equal(talk.lines[0], `/execute at AQAp1 as ${stray} at @s run tp @s ~ -400 ~`)
  assert.equal(talk.lines[1], `/execute at AQAp1 run kill ${stray}`)
  assert.ok(talk.lines.some(line => line === '/execute at AQAp1 run fill -20 99 -20 20 99 20 minecraft:stone'))
  assert.ok(talk.lines.some(line => line === `/execute at AQAp1 store result score ${talk.lines.find(each => each.startsWith('/scoreboard players reset')).split(' ')[3]} adaptiso if entity ${stray}`))
})

test('clean fails the case as harness: arena not clean, listing the blocks and entities it found', async () => {
  const world = arenaWorld(new Map([['5,121,0', 'water'], ['3,100,0', 'stone']]))
  const actor = worldBot('AQAp1', SPAWN, world)
  actor.entities = { 7: { type: 'mob', name: 'iron_golem', position: new Vec(3.5, 100, 2.5) }, 8: { type: 'player', name: 'player', position: new Vec(1, 100, 1) } }
  const fake = server([actor], { worlds: new Set([ARENA_HOME.world]) })
  const isolation = createIsolation({ command: chat({ entities: () => 1 }).command }, { send: fake.send, pollMs: 1, cleanTimeoutMs: 20 })
  await isolation.restore(spots([['AQAp1', ARENA_HOME]]), { actor })
  await assert.rejects(isolation.clean(), error => {
    assert.equal(error.name, 'IsolationFault')
    assert.equal(error.reason, 'harness: arena not clean')
    assert.equal(error.found.dirtyBlocks, 2)
    assert.deepEqual(error.found.blocks.map(item => `${item.block}@${item.x},${item.y},${item.z}`).sort(), ['stone@3,100,0', 'water@5,121,0'])
    assert.deepEqual(error.found.entities, [{ entity: 'iron_golem', x: 3.5, y: 100, z: 2.5 }])
    assert.equal(error.found.entityCount, 1)
    return true
  })
})

test('clean treats a box chunk the client has not loaded as unverified', async () => {
  const actor = worldBot('AQAp1', SPAWN, arenaWorld(new Map(), { missing: cx => cx === 4 }))
  const fake = server([actor], { worlds: new Set([ARENA_HOME.world]) })
  const isolation = createIsolation({ command: chat().command }, { send: fake.send, pollMs: 1, cleanTimeoutMs: 20 })
  await isolation.restore(spots([['AQAp1', ARENA_HOME]]), { actor })
  await assert.rejects(isolation.clean(), error => error.reason === 'harness: arena not clean' && error.found.unloadedChunks.length === 4)
})

test('a home whose world is gone falls back to the join spot', async () => {
  const actor = bot('AQAp1', ARENA)
  const fake = server([actor], { worlds: new Set(['world']) })
  const isolation = createIsolation({}, { send: fake.send, pollMs: 1 })
  await isolation.restore(spots([['AQAp1', ARENA]]), { actor }, spots([['AQAp1', SPAWN]]))
  assert.equal(fake.sent.length, 2)
  assert.match(fake.sent[0], / return AQAp1 adapt_gameplay_1 /)
  assert.match(fake.sent[1], / return AQAp1 world 7.5 142 -3.5 /)
  assert.equal(fake.where.get('AQAp1').world, 'world')
})

test('restore waits on the client that replaced a relogged bot, not the one that quit', async () => {
  const quit = bot('AQAp1', ARENA)
  const live = bot('AQAp1', ARENA)
  botReplaced(quit, live)
  const fake = server([live])
  const isolation = createIsolation({}, { send: fake.send, arrivalTimeoutMs: 200, pollMs: 1 })
  const evidence = await isolation.restore(spots([['AQAp1', SPAWN]]), { actor: quit })
  assert.equal(evidence[0].player, 'AQAp1')
  assert.equal(live.entity.position.x, SPAWN.x)
  assert.equal(quit.entity.position.x, ARENA.x)
})

test('restore throws IsolationFault when a bot is refused, errors or never arrives', async () => {
  const actor = bot('AQAp1', ARENA)
  const home = spots([['AQAp1', SPAWN]])
  const refused = createIsolation({}, { send: server([actor], { reply: () => ({ ok: false, refused: 'TELEPORT_REFUSED' }) }).send })
  await assert.rejects(refused.restore(home, { actor }), error => error instanceof IsolationFault && /refused: TELEPORT_REFUSED/.test(error.message))
  const failing = createIsolation({}, { send: async () => { throw new Error('ADAPT_QA ERROR home return x: player left') } })
  await assert.rejects(failing.restore(home, { actor }), error => error.name === 'IsolationFault' && /player left/.test(error.message))
  const stuck = createIsolation({}, { send: server([actor], { move: () => false }).send, arrivalTimeoutMs: 20, pollMs: 1 })
  await assert.rejects(stuck.restore(home, { actor }), error => error.name === 'IsolationFault' && /did not arrive at world/.test(error.message))
  await assert.rejects(createIsolation({}).restore(new Map(), { actor }), /no home recorded for AQAp1/)
  await assert.rejects(createIsolation({}).clean(), /clean before any restore/)
})

test('restore stops when the run is aborted', async () => {
  const actor = bot('AQAp1', ARENA)
  const abort = new AbortController()
  abort.abort(new Error('run cancelled'))
  const isolation = createIsolation({ signal: abort.signal }, { send: server([actor], { move: () => false }).send, pollMs: 1 })
  await assert.rejects(isolation.restore(spots([['AQAp1', SPAWN]]), { actor }), /run cancelled/)
})

test('createHomes: join spots until a module ran, then the spots after its first case and after each pass', async () => {
  const calls = []
  let marks = 0
  const isolation = {
    mark: async () => { marks++; calls.push(`mark ${marks}`); return spots([['b', { world: `w${marks}` }]]) },
    restore: async (homes, bots, fallback) => { calls.push(`restore ${homes.get('b').world} fallback ${fallback.get('b').world}`); return [] },
  }
  const warnings = []
  const homes = await createHomes(isolation, { actor: 'b' }, line => warnings.push(line))
  await homes.restore('adaptation')
  await homes.settle('adaptation', { status: 'fail', evidence: { reason: 'expected 2' } })
  await homes.restore('adaptation')
  await homes.settle('adaptation', { status: 'fail', evidence: { reason: 'expected 2' } })
  await homes.restore('exploit')
  await homes.settle('exploit', { status: 'fail', evidence: { reason: 'timeout' } })
  await homes.restore('exploit')
  await homes.settle('exploit', { status: 'pass', evidence: {} })
  await homes.restore('adaptation')
  await homes.settle('adaptation', { status: 'pass', evidence: {} })
  await homes.restore('adaptation')
  await homes.restore('exploit')
  assert.deepEqual(calls, [
    'mark 1',
    'restore w1 fallback w1', 'mark 2',
    'restore w2 fallback w1',
    'restore w1 fallback w1',
    'restore w1 fallback w1', 'mark 3',
    'restore w2 fallback w1', 'mark 4',
    'restore w4 fallback w1',
    'restore w3 fallback w1',
  ])
  assert.deepEqual(warnings, [])
})

test('createHomes keeps the old home when marking after a case fails, and turns off on a fixture without /adaptqa home', async () => {
  let fail = false
  const isolation = {
    mark: async () => { if (fail) throw new Error('player left'); return spots([['b', { world: 'w' }]]) },
    restore: async () => [],
  }
  const warnings = []
  const homes = await createHomes(isolation, { actor: 'b' }, line => warnings.push(line))
  fail = true
  await homes.settle('exploit', { status: 'pass', evidence: {} })
  assert.match(warnings[0], /could not mark the bots after a exploit case: player left/)

  const old = { mark: async () => { throw new Error('ADAPT_QA ERROR invalid fixture command') } }
  assert.equal(await createHomes(old, { actor: 'b' }, line => warnings.push(line)), null)
  assert.match(warnings[1], /no \/adaptqa home/)
  assert.equal(await createHomes(null, { actor: 'b' }, line => warnings.push(line)), null)
  await assert.rejects(createHomes({ mark: async () => { throw new Error('timed out') } }, { actor: 'b' }, () => {}), /timed out/)
})

test('createHomes: a module that adopts its setup spot starts its first case there', async () => {
  let marks = 0
  const restored = []
  const isolation = {
    mark: async () => spots([['b', { world: ++marks === 1 ? 'world' : 'adapt_gameplay_arena' }]]),
    restore: async homes => { restored.push(homes.get('b').world); return [] },
  }
  const homes = await createHomes(isolation, { actor: 'b' }, () => {})
  await homes.adopt('masterwork')
  await homes.restore('masterwork')
  await homes.restore('exploit')
  assert.deepEqual(restored, ['adapt_gameplay_arena', 'world'])
})
