import assert from 'node:assert/strict'
import { EventEmitter } from 'node:events'
import { mkdtempSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import test from 'node:test'
import { sceneBot, vec as scenePoint } from './click-scenes.mjs'
import { vanillaClicks } from './vanilla-clicks.mjs'
import { ACTIONS, clearTagged, countValue, finalVerb, op, parseScore, parseWorldNumber, replyPattern, snapshotStats, statDelta, worldMetrics } from './ledger-masterwork-actions.mjs'

const dir = mkdtempSync(join(tmpdir(), 'mw-actions-'))

/** A Vec3 stand-in with the offset() the actions call. */
function vec(x, y, z) {
    return { x, y, z, offset: (dx, dy, dz) => vec(x + dx, y + dy, z + dz), clone: () => vec(x, y, z) }
}

/** A mineflayer bot stand-in: records control states and swings, and lands after `airTicks` ticks off the ground. */
function fakeBot({ airTicks = 10 } = {}) {
    const bot = new EventEmitter()
    bot.log = []
    bot.controls = {}
    bot.tick = 0
    bot.entity = { position: vec(0, 64, 0), onGround: true, yaw: 0, pitch: 0 }
    let airborneAt = null
    bot.setControlState = (name, on) => {
        bot.controls[name] = on
        bot.log.push(`${name}:${on ? 1 : 0}`)
        if (name === 'jump' && on) { airborneAt = bot.tick; bot.entity.onGround = false }
    }
    bot.clearControlStates = () => { bot.controls = {}; bot.log.push('clear') }
    bot.swingArm = () => bot.log.push(`swing@${bot.entity.onGround ? 'ground' : 'air'}`)
    bot.lookAt = async () => {}
    bot.look = async () => {}
    bot.waitForTicks = async ticks => {
        bot.tick += ticks
        if (airborneAt != null && bot.tick - airborneAt >= airTicks) { bot.entity.onGround = true; airborneAt = null }
    }
    return bot
}

/** An operator context whose /adaptqa demo snapshot writes `stats()` to a file and replies with its path. */
let snapshots = 0
function fakeContext(stats) {
    const bot = new EventEmitter()
    return {
        bot,
        commands: [],
        async command(command) {
            this.commands.push(command)
            if (command.startsWith('/adaptqa demo snapshot')) {
                const file = join(dir, `snap-${++snapshots}.json`)
                const value = stats()
                if (value !== undefined) writeFileSync(file, JSON.stringify({ stats: value }))
                bot.emit('messagestr', `ADAPT_QA DEMO SNAPSHOT ${file}`)
            }
            return 'ok'
        },
    }
}

test('snapshotStats reads named stats from the snapshot file, 0 when never recorded, null when unreadable', async () => {
    const run = { player: 'AQAp1', ctx: { context: fakeContext(() => ({ 'agility.air-dash.dashes': 3 })) } }
    assert.deepEqual(await snapshotStats(run, { dashes: 'agility.air-dash.dashes', kicks: 'agility.wall-jump.air-jumps' }), { dashes: 3, kicks: 0 })
    const broken = { player: 'AQAp1', ctx: { context: fakeContext(() => undefined) } }
    assert.deepEqual(await snapshotStats(broken, { dashes: 'agility.air-dash.dashes' }), { dashes: null })
    assert.deepEqual(statDelta({ a: 1, b: null }, { a: 4, b: 2 }), { a: 3, b: null })
})

test('dashKickDash dashes, latches, kicks and dashes again in one airtime and reports the stat deltas', async () => {
    let reads = 0
    const context = fakeContext(() => (++reads === 1 ? { 'agility.air-dash.dashes': 5 } : { 'agility.air-dash.dashes': 7, 'agility.wall-jump.air-jumps': 1 }))
    const bot = fakeBot({ airTicks: 30 })
    const result = await ACTIONS.dashKickDash({ player: 'AQAp1', ctx: { context, actor: { bot } } }, {})
    assert.deepEqual(result, { dashes: 2, kicks: 1 })
    const swings = bot.log.filter(entry => entry.startsWith('swing'))
    assert.deepEqual(swings, ['swing@air', 'swing@air'])
    const order = bot.log.filter(entry => /^(swing|sneak)/.test(entry))
    assert.deepEqual(order, ['swing@air', 'sneak:1', 'sneak:0', 'swing@air'])
    assert.equal(context.commands.filter(command => command.startsWith('/adaptqa demo snapshot AQAp1')).length, 2)
})

/** Actor and opponent bots that see each other; the opponent's health drops by `damage(n)` on the actor's n-th hit. */
function duel(damage) {
    const actor = fakeBot()
    const opponent = fakeBot()
    actor.entity.id = 1
    opponent.entity.id = 2
    actor.entities = { 2: opponent.entity }
    opponent.entities = { 1: actor.entity }
    opponent.health = 20
    const order = []
    let hits = 0
    actor.attack = () => { order.push(`actor@${actor.tick}`); opponent.health -= damage(++hits) }
    opponent.attack = () => order.push(`opponent@${actor.tick}`)
    const qa = async () => {}
    return { run: { player: 'AQAp1', opponent: 'AQAp2', qa, ctx: { actor: { bot: actor }, opponent: { bot: opponent } } }, order }
}

test('comboGap lands the opening hit, the opponent punch inside the window, then the closing hit, and reports each hit', async () => {
    const { run, order } = duel(n => (n === 1 ? 1 : 2.5))
    const result = await ACTIONS.comboGap(run, { gapTicks: 14, restTicks: 12 })
    assert.deepEqual(result, { opening: 1, closing: 2.5, refreshed: true })
    assert.deepEqual(order.map(entry => entry.split('@')[0]), ['actor', 'opponent', 'actor'])
    const [opening, punch, closing] = order.map(entry => Number(entry.split('@')[1]))
    assert.ok(punch - opening < 20 && closing - opening > 20, `punch ${punch - opening} and closing ${closing - opening} ticks after the opening hit`)

    const quiet = duel(() => 1)
    assert.deepEqual(await ACTIONS.comboGap(quiet.run, { refresh: false }), { opening: 1, closing: 1, refreshed: false })
    assert.deepEqual(quiet.order.map(entry => entry.split('@')[0]), ['actor', 'actor'])
})

/** A bot standing in a one-block world: `block` sits at (0, 64, 2) until a start-dig packet `breaks` it. */
function digger(block, breaks) {
    const bot = fakeBot()
    let current = block
    const position = vec(0, 64, 2)
    position.toArray = () => [position.x, position.y, position.z]
    bot.entity.position.floored = () => vec(0, 64, 0)
    bot.packets = []
    bot.blockAt = where => (where.x === 0 && where.y === 64 && where.z === 2 ? { name: current, position } : { name: 'air', position: where })
    bot._client = { write: (name, data) => { bot.packets.push(`${name}:${data.status}`); if (data.status === 0 && breaks) current = 'air' } }
    bot.dig = async target => bot._client.write('block_dig', { status: 0, location: target.position })
    return bot
}

test('digBlock leaves a different solid block untouched when the wait expires', async () => {
    const bot = digger('cobblestone', true)
    const result = await ACTIONS.digBlock({ ctx: { actor: { bot } } }, { at: [0, 0, 2], expect: 'minecraft:oak_planks', waitTicks: 2 })
    assert.deepEqual(bot.packets, [])
    assert.equal(bot.blockAt(vec(0, 64, 2)).name, 'cobblestone')
    assert.deepEqual(result, { error: 'expected oak_planks at 0,0,2, found cobblestone', item: null })
})

test('digBlock breaks the matching block when it arrives on the final wait tick', async () => {
    const bot = digger('oak_planks', true)
    const blockAt = bot.blockAt
    bot.blockAt = where => {
        const block = blockAt(where)
        return bot.tick < 2 && block.name === 'oak_planks' ? { ...block, name: 'cobblestone' } : block
    }
    const result = await ACTIONS.digBlock({ ctx: { actor: { bot } } }, { at: [0, 0, 2], expect: 'minecraft:oak_planks', waitTicks: 2 })
    assert.deepEqual(bot.packets, ['block_dig:0'])
    assert.equal(bot.blockAt(vec(0, 64, 2)).name, 'air')
    assert.deepEqual(result, { item: null, block: [0, 64, 2], name: 'oak_planks', pitch: 0, wear: 0 })
})

test('digBlock leaves a block that changes type while settling untouched', async () => {
    const bot = digger('cobblestone', true)
    const blockAt = bot.blockAt
    bot.blockAt = where => {
        const block = blockAt(where)
        return bot.tick === 0 && block.name === 'cobblestone' ? { ...block, name: 'oak_planks' } : block
    }
    const result = await ACTIONS.digBlock({ ctx: { actor: { bot } } }, { at: [0, 0, 2], expect: 'minecraft:oak_planks', sneak: true })
    assert.deepEqual(bot.packets, [])
    assert.equal(bot.blockAt(vec(0, 64, 2)).name, 'cobblestone')
    assert.equal(bot.controls.sneak, false)
    assert.deepEqual(result, { error: 'expected oak_planks at 0,0,2, found cobblestone', item: null })
})

test('tapBlock sends one start and one abort, never a finish, and reports whether the block broke at once', async () => {
    const instant = digger('dirt', true)
    assert.deepEqual(await ACTIONS.tapBlock({ ctx: { actor: { bot: instant } } }, { at: [0, 0, 2] }), { item: null, name: 'dirt', broken: 1 })
    assert.deepEqual(instant.packets, ['block_dig:0', 'block_dig:1'])
    const slow = digger('dirt', false)
    assert.deepEqual(await ACTIONS.tapBlock({ ctx: { actor: { bot: slow } } }, { at: [0, 0, 2] }), { item: null, name: 'dirt', broken: 0 })
    const empty = digger('air', false)
    assert.match((await ACTIONS.tapBlock({ ctx: { actor: { bot: empty } } }, { at: [0, 0, 2], waitTicks: 2 })).error, /nothing to break/)
})

test('stillAfterHit takes one punch, then sneaks still and reports the stat gained over the sneak', async () => {
    let reads = 0
    const context = fakeContext(() => (++reads === 1 ? { 'unarmed.meditation.absorption-gained': 2 } : { 'unarmed.meditation.absorption-gained': 5 }))
    const { run, order } = duel(() => 0)
    run.ctx.context = context
    const actor = run.ctx.actor.bot
    const sneaks = []
    const set = actor.setControlState
    actor.setControlState = (name, on) => { if (name === 'sneak') sneaks.push(`${on ? 1 : 0}@${actor.tick}`); set(name, on) }
    assert.deepEqual(await ACTIONS.stillAfterHit(run, { holdTicks: 80 }), { hit: true, gained: 3 })
    assert.deepEqual(order.map(entry => entry.split('@')[0]), ['opponent'])
    const [down, up] = sneaks.map(entry => Number(entry.split('@')[1]))
    assert.equal(up - down, 80)
    assert.ok(down > Number(order[0].split('@')[1]), 'the sneak starts after the punch')
    reads = 0
    const calm = duel(() => 0)
    calm.run.ctx.context = context
    assert.deepEqual(await ACTIONS.stillAfterHit(calm.run, { hit: false, holdTicks: 20 }), { hit: false, gained: 3 })
    assert.deepEqual(calm.order, [])
})

test('punchShield raises the opponent shield before the sprint punch, reads the cooldown sent, and takes the shield back', async () => {
    const { run, order } = duel(() => 0)
    const context = fakeContext(() => ({}))
    run.ctx.context = context
    const actor = run.ctx.actor.bot
    const opponent = run.ctx.opponent.bot
    opponent._client = new EventEmitter()
    opponent.activateItem = offhand => order.push(`raise:${offhand}@${actor.tick}`)
    opponent.deactivateItem = () => order.push(`lower@${actor.tick}`)
    const attack = actor.attack
    actor.attack = target => { attack(target); order.push(`sprinting:${Boolean(actor.controls.sprint)}`); opponent._client.emit('set_cooldown', { cooldownGroup: 'minecraft:shield', cooldownTicks: 40 }) }
    assert.deepEqual(await ACTIONS.punchShield(run, {}), { shieldLock: 40 })
    assert.deepEqual(order.map(entry => entry.split('@')[0]), ['raise:true', 'actor', 'sprinting:true', 'lower'])
    assert.equal(opponent._client.listenerCount('set_cooldown'), 0)
    assert.deepEqual(context.commands.filter(command => !command.startsWith('/tellraw @s "MWOP ')), [
        '/item replace entity AQAp2 weapon.offhand with minecraft:shield',
        '/item replace entity AQAp2 weapon.offhand with minecraft:air'])
})

/** An operator context answering `/adaptqa proof skillx` the way the fixture does: one JSON chunk under its token. */
function skillxContext(reply) {
    const bot = new EventEmitter()
    const sent = []
    bot.chat = command => {
        sent.push(command)
        const token = command.split(' ').at(-1)
        const body = typeof reply === 'function' ? reply(command) : reply
        queueMicrotask(() => bot.emit('messagestr', `ADAPT_QA PROOF ${token} 0 1 ${JSON.stringify(body)}`))
    }
    const waitUntil = async (check, { timeoutMs = 1000 } = {}) => {
        const end = Date.now() + timeoutMs
        while (!(await check())) {
            if (Date.now() > end) throw new Error('timed out')
            await new Promise(resolve => setTimeout(resolve, 5))
        }
    }
    return { bot, sent, waitUntil }
}

test('mobAggro asks the fixture about the tagged mobs and reports the target counts', async () => {
    const context = skillxContext({ ok: true, mobs: 2, targeting: 1, onActor: 1, onPlayer: 1, angry: 0, each: [] })
    const run = { player: 'AQAp1', commands: [], ctx: { context, actor: { bot: fakeBot() } } }
    assert.deepEqual(await ACTIONS.mobAggro(run, { radius: 12 }), { mobs: 2, targeting: 1, onActor: 1, onPlayer: 1, angry: 0 })
    assert.match(context.sent[0], /^\/adaptqa proof skillx AQAp1 aggro mwtarget 12 \S+$/)
    const refused = { player: 'AQAp1', commands: [], ctx: { context: skillxContext({ ok: false }), actor: { bot: fakeBot() } } }
    assert.match((await ACTIONS.mobAggro(refused, {})).error, /aggro refused/)
})

test('exhaustion reads the server exhaustion, saturation and food from the fixture', async () => {
    const context = skillxContext({ ok: true, exhaustion: 1.5, saturation: 3, food: 18 })
    const run = { player: 'AQAp1', commands: [], ctx: { context, actor: { bot: fakeBot() } } }
    assert.deepEqual(await ACTIONS.exhaustion(run, {}), { exhaustion: 1.5, saturation: 3, food: 18 })
    assert.match(context.sent[0], /^\/adaptqa proof skillx AQAp1 exhaustion \S+$/)
})

/** A position with the distanceTo() the client probes call. */
function at(x, y, z) {
    return { ...vec(x, y, z), distanceTo: other => Math.hypot(other.x - x, other.y - y, other.z - z) }
}

/** Two fake bots sharing server entity ids, each holding its own copy of the entities its client was sent. */
function viewers() {
    const actor = fakeBot()
    const opponent = fakeBot()
    actor.entity.position = at(0, 64, 0)
    opponent.entity.position = at(0, 64, 0)
    actor.entities = {}
    opponent.entities = {}
    actor.registry = { blocksByStateId: { 5: { name: 'diamond_ore' }, 9: { name: 'chest' } } }
    const send = (bot, id, name, position, metadata = {}) => { bot.entities[id] = { id, name, position, metadata } }
    return { run: { ctx: { actor: { bot: actor }, opponent: { bot: opponent } } }, actor, opponent, send }
}

test('viewerMarks counts the displays only the actor was sent, their glow, cells and blocks, at their peak', async () => {
    const { run, actor, opponent, send } = viewers()
    send(actor, 1, 'block_display', at(3.2, 60, 1), { 0: 0x40, 8: 3, 23: 5 })
    send(actor, 2, 'block_display', at(3.9, 60.5, 1.5), { 0: 0, 23: 5 })
    send(actor, 3, 'block_display', at(-2, 61, 0), { 0: 0x40, 23: 9 })
    send(actor, 4, 'zombie', at(1, 64, 0), { 0: 0x40 })
    send(actor, 5, 'block_display', at(80, 64, 0), { 23: 5 })
    for (const id of [3]) opponent.entities[id] = { ...actor.entities[id] }
    const waits = actor.waitForTicks
    actor.waitForTicks = async ticks => { await waits(ticks); if (actor.tick === 3) delete actor.entities[2] }
    assert.deepEqual(await ACTIONS.viewerMarks(run, { ticks: 5 }),
        { marks: 2, shared: 1, glowing: 1, cells: 1, matching: null, blocks: ['diamond_ore'], watchedTicks: 5 })
    assert.equal((await ACTIONS.viewerMarks(run, { ticks: 1, block: 'ore$' })).matching, 1)
    assert.equal((await ACTIONS.viewerMarks(run, { ticks: 1, block: 'chest' })).matching, 0)
})

test('viewerMarks with watch start samples on physics ticks through the steps after it and stops on the read', async () => {
    const { run, actor, send } = viewers()
    assert.deepEqual(await ACTIONS.viewerMarks(run, { watch: 'start' }), { watching: 'marks' })
    send(actor, 7, 'block_display', at(1, 63, 1), { 0: 0x40 })
    actor.emit('physicsTick')
    delete actor.entities[7]
    actor.emit('physicsTick')
    const read = await ACTIONS.viewerMarks(run, { ticks: 2 })
    assert.equal(read.marks, 1)
    assert.equal(read.watchedTicks, 4)
    assert.equal(actor.listenerCount('physicsTick'), 0)
    assert.deepEqual(run.viewWatches, {})
})

test('viewerGlow counts glowing mobs the actor sees, those private to it and the invisible ones', async () => {
    const { run, actor, opponent, send } = viewers()
    send(actor, 1, 'zombie', at(2, 64, 0), { 0: 0x40 | 0x20 })
    send(actor, 2, 'husk', at(3, 64, 0), { 0: 0x40 })
    send(actor, 3, 'cow', at(4, 64, 0), { 0: 0 })
    send(actor, 4, 'block_display', at(1, 64, 0), { 0: 0x40 })
    send(opponent, 2, 'husk', at(3, 64, 0), { 0: 0x40 })
    send(opponent, 1, 'zombie', at(2, 64, 0), { 0: 0x20 })
    assert.deepEqual(await ACTIONS.viewerGlow(run, { ticks: 2 }), { glowing: 2, private: 1, invisible: 1, watchedTicks: 2 })
    assert.deepEqual(await ACTIONS.viewerGlow(run, { ticks: 1, mob: 'minecraft:zombie' }), { glowing: 1, private: 1, invisible: 1, watchedTicks: 1 })
    run.ctx.opponent = undefined
    assert.equal((await ACTIONS.viewerGlow(run, { ticks: 1 })).private, 2)
})

test('animusBind sets the levels, equips the given core, sneak-clicks the golem and times the binding and its tithe', async () => {
    const bot = fakeBot()
    const waits = bot.waitForTicks
    bot.waitForTicks = async ticks => { for (let i = 0; i < ticks; i++) { await waits(1); bot.emit('physicsTick') } }
    bot.experience = { level: 0 }
    const inventory = [{ slot: 36, name: 'stick', count: 1 }]
    bot.inventory = { items: () => inventory }
    let held = null
    bot.equip = async item => { held = item }
    bot.nearestEntity = match => [{ id: 41, name: 'snow_golem', height: 1.9, position: at(2, 64, 0) }].find(match) ?? null
    const sent = []
    let clickedAt = null
    let golems = 0
    bot._client = { write: (name, packet) => { sent.push([name, packet.target, packet.sneaking, Boolean(bot.controls.sneak)]); clickedAt = bot.tick } }
    bot.on('physicsTick', () => { if (clickedAt != null && bot.tick - clickedAt === 20) { golems = 1; bot.experience.level = 4 } })
    const context = fakeContext(() => ({}))
    context.command = async function (command) { this.commands.push(command); if (command.startsWith('/xp set')) bot.experience.level = 5; queueMicrotask(() => context.bot.emit('messagestr', 'Set')) ; return 'ok' }
    const given = []
    const run = {
        player: 'AQAp1', commands: [],
        qa: async (verb, ...args) => { given.push([verb, ...args]); inventory.push({ slot: 36 + inventory.length, name: 'heart_of_the_sea', count: 1 }) },
        ctx: { context, actor: { bot }, qa: { golem: async (player, action) => (action === 'snapshot' ? { ok: true, golems: Array(golems).fill({}) } : null) } },
    }
    const result = await ACTIONS.animusBind(run, { levels: 5 })
    assert.equal(context.commands[0], '/xp set AQAp1 5 levels')
    assert.deepEqual(given, [['give', 'AQAp1', 'golemancy:blank_core', 1]])
    assert.equal(held.slot, 37)
    assert.deepEqual(sent, [['use_entity', 41, true, true]])
    assert.equal(result.bound, 1)
    assert.ok(result.bindTicks >= 20 && result.bindTicks <= 22, `bindTicks ${result.bindTicks}`)
    assert.equal(result.spent, 1)
    assert.equal(bot.listenerCount('physicsTick'), 1)
    golems = 0
    clickedAt = null
    const never = await ACTIONS.animusBind(run, { maxTicks: 10 })
    assert.deepEqual([never.bound, never.bindTicks, never.spent], [0, null, 0])
})

test('viewerPlayers counts the player entities the opponent client holds that are neither bot, at their peak', async () => {
    const { run, actor, opponent, send } = viewers()
    actor.username = 'AQAp1'
    opponent.username = 'AQAp2'
    actor.entity.uuid = 'u-actor'
    send(opponent, 1, 'player', at(1, 64, 0))
    Object.assign(opponent.entities[1], { type: 'player', username: 'AQAp1', uuid: 'u-actor' })
    send(opponent, 2, 'zombie', at(2, 64, 0))
    const waits = opponent.waitForTicks
    opponent.waitForTicks = async ticks => {
        await waits(ticks)
        if (opponent.tick === 1) { send(opponent, 3, 'player', at(3, 64, 0), { 0: 0x20 }); Object.assign(opponent.entities[3], { type: 'player', uuid: 'u-decoy' }) }
        if (opponent.tick === 2) delete opponent.entities[3]
    }
    assert.deepEqual(await ACTIONS.viewerPlayers(run, { ticks: 3 }), { fakes: 1, invisible: 1, watchedTicks: 3 })
    assert.equal(actor.tick, 0)
    assert.equal((await ACTIONS.viewerPlayers(run, { ticks: 1, viewer: 'actor' })).fakes, 0)
    run.ctx.opponent = undefined
    assert.deepEqual(await ACTIONS.viewerPlayers(run, { ticks: 1 }), { fakes: null })
})

// ---- Station windows ----

/** A bot whose station at `name` opens a window: inventory from slot `start`, clicks pick up and drop whole stacks. */
function stationBot({ name, start, inventory, onTick = () => {} }) {
    const bot = fakeBot()
    bot.registry = { effects: { 2: { name: 'Haste' } } }
    bot.blockAt = () => ({ name })
    bot.entity.position = { ...bot.entity.position, floored: () => vec(0, 64, 0) }
    const window = { inventoryStart: start, slots: [], selectedItem: null, clicks: [] }
    inventory.forEach((item, index) => { window.slots[start + index] = item })
    bot.activateBlock = async () => { bot.currentWindow = window }
    bot.clickWindow = async (slot, button, mode) => {
        window.clicks.push([slot, mode])
        if (mode !== 0) return
        if (window.selectedItem) { window.slots[slot] = window.selectedItem; window.selectedItem = null } else { window.selectedItem = window.slots[slot]; window.slots[slot] = null }
    }
    bot.closeWindow = () => { bot.currentWindow = null; window.closed = true }
    const wait = bot.waitForTicks
    bot.waitForTicks = async ticks => { await wait(ticks); onTick(bot, window) }
    return { bot, window }
}

const potion = (effects = []) => ({ name: 'potion', componentMap: new Map([['potion_contents', { data: { customEffects: effects } }]]) })

test('brewStand fills bottle, fuel and ingredient in order and reads the brewed effect off slot 0', async () => {
    const { bot, window } = stationBot({
        name: 'brewing_stand', start: 5, inventory: [potion(), { name: 'blaze_powder' }, { name: 'amethyst_block' }],
        onTick: (b, w) => { if (b.tick > 40 && w.slots[3]) w.slots[0] = potion([{ id: 2, details: { duration: 9600, amplifier: 1 } }]) },
    })
    const result = await ACTIONS.brewStand({ ctx: { actor: { bot } } },
        { at: [2, 0, 0], inputs: [['minecraft:potion', 0], ['blaze_powder', 4], ['amethyst_block', 3]], effect: 'minecraft:haste' })
    assert.deepEqual([result.effect, result.duration, result.amplifier], ['Haste', 9600, 1])
    assert.deepEqual(window.clicks.map(([slot]) => slot), [5, 0, 6, 4, 7, 3])
    assert.equal(window.closed, true)
    const missing = stationBot({ name: 'brewing_stand', start: 5, inventory: [potion()] })
    assert.match((await ACTIONS.brewStand({ ctx: { actor: { bot: missing.bot } } }, { inputs: [['potion', 0], ['blaze_powder', 4]], effect: 'haste' })).error, /no blaze_powder/)
    const elsewhere = stationBot({ name: 'stone', start: 5, inventory: [] })
    assert.match((await ACTIONS.brewStand({ ctx: { actor: { bot: elsewhere.bot } } }, { effect: 'haste' })).error, /no brewing_stand/)
})

/** An operator whose server answers each command after the given broadcasts, and echoes tellraw markers in order. */
function chattyOperator(replies, broadcasts = []) {
    const bot = new EventEmitter()
    const sent = []
    const context = {
        bot,
        async command(text, expected) {
            sent.push(text)
            const marker = /^\/tellraw @s "(.*)"$/.exec(text)
            const lines = marker ? [marker[1]] : [...broadcasts, ...(replies[text] ?? [])]
            let matched = null
            for (const line of lines) {
                bot.emit('messagestr', line)
                if (matched == null && expected && (expected instanceof RegExp ? expected.test(line) : line.includes(expected))) matched = line
            }
            if (expected !== undefined && matched == null) throw new Error(`Timed out waiting for messagestr after 5000ms`)
            return matched
        },
    }
    return { context, sent }
}

test('op returns the command\'s own reply, never a broadcast that arrived first', async () => {
    const command = '/execute at AQAp run execute if entity @e[type=minecraft:item,distance=..10]'
    const { context, sent } = chattyOperator({ [command]: ['Test passed. Count: 3'] },
        ['AQApdd masterworked ⛏ Pickaxe ⚜', '⚛ Discovery +12XP', 'AQAq has made the advancement [Stone Age]'])
    const reply = await op(context, command, /./)
    assert.equal(reply, 'Test passed. Count: 3')
    assert.equal(parseWorldNumber(reply), 3)
    assert.match(sent.at(-1), /^\/tellraw @s "MWOP /)
})

test('op with no reply from its command reads nothing rather than a broadcast', async () => {
    const { context } = chattyOperator({}, ['⚛ Discovery +5XP   AQAp masterworked ⬧ Architect ⚜', 'Test passed'])
    // A broadcast that happens to read like a reply still fails the fill's own pattern.
    assert.equal(await op(context, '/execute at AQAp run fill ~ ~ ~ ~1 ~ ~1 minecraft:air replace minecraft:stone'), '')
})

test('op with an expected pattern keeps only the lines that match it', async () => {
    const command = '/adaptqa demo snapshot AQAp mw-stats-1'
    const { context } = chattyOperator({ [command]: ['ADAPT_QA DEMO SNAPSHOT /tmp/x.json'] }, ['AQAp masterworked » Unarmed ⚜'])
    assert.equal(await op(context, command, /ADAPT_QA DEMO SNAPSHOT/), 'ADAPT_QA DEMO SNAPSHOT /tmp/x.json')
})

test('worldMetrics reads the real count past a broadcast', async () => {
    const items = 'execute if entity @e[type=minecraft:item,distance=..12]'
    const { context } = scoringServer({ [items]: { result: 7, reply: ['AQApdd masterworked ⛏ Pickaxe ⚜', 'Test passed. Count: 7'] } })
    const world = await worldMetrics(scoringRun(context), { items })
    assert.deepEqual(world.values, { items: 7 })
})

test('replyPattern follows execute ... run to the verb that answers', () => {
    assert.ok(replyPattern('/execute at AQAp run fill ~ ~ ~ ~ ~ ~ air').test('Successfully filled 9 block(s)'))
    assert.ok(replyPattern('execute if block ~ ~-1 ~ minecraft:farmland').test('Test failed'))
    assert.ok(replyPattern('/execute at AQAp run kill @e[tag=x]').test('No entity was found'))
    assert.ok(!replyPattern('/execute at AQAp run fill ~ ~ ~ ~ ~ ~ air').test('Test passed'))
    assert.ok(!replyPattern('/execute at AQAp run kill @e[tag=x]').test('AQAp masterworked ⛏ Pickaxe ⚜'))
    assert.ok(!replyPattern('/frobnicate').test('Discovery +5XP'))
})

test('shiftCraft fills the grid, tops the inventory up, shift-clicks the result and reports what the grid kept', async () => {
    const commands = []
    const context = { bot: new EventEmitter(), async command(text) { commands.push(text); return 'ok' } }
    const { bot, window } = stationBot({
        name: 'crafting_table', start: 10, inventory: [{ name: 'oak_log', count: 1 }],
        onTick: (b, w) => { if (w.slots[1]) w.slots[0] = { name: 'oak_planks', count: 4 } },
    })
    const clicks = bot.clickWindow
    bot.clickWindow = async (slot, button, mode) => {
        await clicks(slot, button, mode)
        if (slot === 0 && mode === 1) { window.slots[1] = null; window.slots[0] = null }
    }
    const given = []
    const run = { player: 'AQAp1', opponent: 'AQAq1', ctx: { context, actor: { bot } }, qa: async (...args) => given.push(args) }
    const result = await ACTIONS.shiftCraft(run, { give: [['crafting/backpack', 1]], grid: [['minecraft:oak_log', 1]], fill: 'minecraft:cobblestone' })
    assert.deepEqual(given, [['give', 'AQAp1', 'crafting/backpack', 1]])
    assert.deepEqual(result, { offered: 'oak_planks', gridBefore: 1, gridLeft: 0 })
    assert.deepEqual(window.clicks, [[10, 0], [1, 0], [0, 1]])
    assert.deepEqual(commands.filter(text => text.startsWith('/execute')), ['/execute at AQAp1 run give AQAp1 minecraft:cobblestone 2304'])
    assert.equal(window.closed, true)
})

test('enchantLevels reads stored enchantment levels in the flat and the levels form', async () => {
    const { enchantLevels } = await import('./ledger-masterwork-actions.mjs')
    assert.deepEqual(enchantLevels('{"minecraft:unbreaking": 3, "minecraft:sharpness": 1}'), [3, 1])
    assert.deepEqual(enchantLevels('{levels: {"minecraft:looting": 2}}'), [2])
    assert.deepEqual(enchantLevels(''), [])
})

test('grindItems grinds each copy, reads and clears its recovered book, and reports the lowest and highest level', async () => {
    const levels = [3, null, 1]
    let grind = 0
    const context = {
        bot: new EventEmitter(),
        commands: [],
        async command(text) {
            this.commands.push(text)
            if (text.includes('data get entity')) {
                const level = levels[grind - 1]
                this.bot.emit('messagestr', level == null ? 'Found no elements matching Inventory'
                    : `AQAp1 has the following entity data: {"minecraft:unbreaking": ${level}}`)
            }
            const marker = /tellraw @s "(MWOP [^"]+)"/.exec(text)
            if (marker) this.bot.emit('messagestr', marker[1])
            return 'ok'
        },
    }
    const { bot, window } = stationBot({ name: 'grindstone', start: 3, inventory: [{ name: 'iron_sword' }, { name: 'iron_sword' }, { name: 'iron_sword' }],
        onTick: (b, w) => { if (w.slots[0] && !w.slots[2]) w.slots[2] = { name: 'iron_sword' } } })
    const clicks = bot.clickWindow
    bot.clickWindow = async (slot, button, mode) => {
        await clicks(slot, button, mode)
        if (slot === 2 && mode === 1) { window.slots[0] = null; window.slots[2] = null; grind++ }
    }
    const result = await ACTIONS.grindItems({ player: 'AQAp1', opponent: 'AQAq1', ctx: { context, actor: { bot } } }, { item: 'minecraft:iron_sword', count: 3 })
    assert.deepEqual(result, { books: [3, null, 1], recovered: 2, minLevel: 1, maxLevel: 3 })
    assert.equal(context.commands.filter(text => text.includes('clear AQAp1 minecraft:enchanted_book')).length, 3)
})

// ---- Traced rewind ----

/** A bot that walks one block a tick on forward; a swap traces it home, and with `backstep` the next swap returns. */
function traceBot({ backstep, traces = true }) {
    const bot = fakeBot()
    const at = x => ({ ...vec(x, 64, 0), distanceTo: other => Math.abs(x - other.x), clone: () => at(x) })
    bot.entity.position = at(0)
    let departure = null
    bot._client = {
        write: (name, packet) => {
            if (name !== 'block_dig' || packet.status !== 6) return
            if (departure == null) {
                departure = bot.entity.position.x
                if (traces) bot.entity.position = at(0)
            } else if (backstep) bot.entity.position = at(departure)
        },
    }
    const wait = bot.waitForTicks
    bot.waitForTicks = async ticks => {
        await wait(ticks)
        if (bot.controls.forward) bot.entity.position = at(bot.entity.position.x + ticks)
    }
    return bot
}

test('traceStepBack ends back at the departure when the second press steps back, and at the trace end without', async () => {
    const owned = await ACTIONS.traceStepBack({ ctx: { actor: { bot: traceBot({ backstep: true }) } } }, { walkTicks: 30 })
    assert.deepEqual(owned, { walked: 30, traced: 30, fromDeparture: 0 })
    const plain = await ACTIONS.traceStepBack({ ctx: { actor: { bot: traceBot({ backstep: false }) } } }, { walkTicks: 30 })
    assert.equal(plain.fromDeparture, 30)
    const still = await ACTIONS.traceStepBack({ ctx: { actor: { bot: traceBot({ backstep: true, traces: false }) } } }, { walkTicks: 30 })
    assert.equal(still.error, 'the first press did not trace back')
})

// ---- Sixth Sense after a visit ----

/** A bot whose HUD names Trial Chambers; once it has stood inside them, `skips` stops the name coming back. */
function senseRun({ skips }) {
    const bot = fakeBot()
    bot.entity.position = { ...vec(0, 100, 0), clone: () => vec(0, 100, 0) }
    let visited = false
    const wait = bot.waitForTicks
    bot.waitForTicks = async ticks => {
        await wait(ticks)
        if (!visited || !skips) bot.emit('actionBar', { toString: () => '⌂ Trial Chambers W 112m  Level 8' })
    }
    const context = {
        bot: new EventEmitter(),
        commands: [],
        async command(text) {
            this.commands.push(text)
            if (text.includes('locate structure')) this.bot.emit('messagestr', 'The nearest minecraft:trial_chambers is at [-112, ~, 16] (113 blocks away)')
            if (text.includes('tp AQAp1 -104 -30 24')) visited = true
            const marker = /tellraw @s "(MWOP [^"]+)"/.exec(text)
            if (marker) this.bot.emit('messagestr', marker[1])
            return 'ok'
        },
    }
    return { run: { player: 'AQAp1', opponent: 'AQAq1', ctx: { context, actor: { bot } } }, context }
}

test('senseAfterVisit stands in the located structure, comes back, and reports whether Sixth Sense names it again', async () => {
    const plain = senseRun({ skips: false })
    const kept = await ACTIONS.senseAfterVisit(plain.run, { structure: 'minecraft:trial_chambers' })
    assert.equal(kept.name, 'Trial Chambers')
    assert.deepEqual(kept.visited, [-104, -30, 24])
    assert.equal(kept.sensedAgain, 1)
    assert.ok(plain.context.commands.some(text => text.includes('fill -105 -30 23 -103 -28 25 minecraft:air')))
    assert.ok(plain.context.commands.some(text => text.includes('tp AQAp1 0.000 100.000 0.000')))
    const skipped = await ACTIONS.senseAfterVisit(senseRun({ skips: true }).run, { structure: 'minecraft:trial_chambers' })
    assert.equal(skipped.sensedAgain, 0)
    const quiet = fakeBot()
    const none = await ACTIONS.senseAfterVisit({ player: 'AQAp1', ctx: { context: senseRun({}).context, actor: { bot: quiet } } }, { findTicks: 40 })
    assert.equal(none.error, 'Sixth Sense named no structure')
})

// ---- Mastery menus ----

const menuItem = (name, lore = []) => ({ customName: JSON.stringify({ text: name }), customLore: lore.map(line => JSON.stringify({ text: line })) })

/** A bot in front of a skill page whose Masterworked card leads to Scholar; `owned` gives Scholar its picker. */
function menuRun({ owned }) {
    const bot = fakeBot()
    const pickerSlots = ['Agility', 'Architect', 'Axes'].map(name => menuItem(name, ['Skip']))
    const pages = {
        skill: { inventoryStart: 3, slots: [null, menuItem('§6⚜ Masterworked'), null] },
        bonuses: { inventoryStart: 2, slots: [menuItem('Scholar', owned ? ['Choose skills'] : ['Buy']), null] },
        picker: { inventoryStart: 3, slots: pickerSlots },
    }
    const bought = []
    bot.clickWindow = async slot => {
        const window = bot.currentWindow
        if (window === pages.skill && slot === 1) bot.currentWindow = pages.bonuses
        else if (window === pages.bonuses && slot === 0) {
            if (owned) bot.currentWindow = pages.picker
            else bought.push('scholar')
        } else if (window === pages.picker) pickerSlots[slot] = menuItem(itemName(pickerSlots[slot]), ['Skipped'])
    }
    const itemName = item => JSON.parse(item.customName).text
    bot.closeWindow = () => { bot.currentWindow = null }
    const context = {
        bot: new EventEmitter(),
        commands: [],
        async command(text) {
            this.commands.push(text)
            if (text.startsWith('/adapt gui')) bot.currentWindow = pages.skill
            const marker = /tellraw @s "(MWOP [^"]+)"/.exec(text)
            if (marker) this.bot.emit('messagestr', marker[1])
            return 'ok'
        },
    }
    return { run: { player: 'AQAp1', ctx: { context, actor: { bot } } }, context, bought, pickerSlots }
}

const scholarStep = { skill: 'discovery', path: [['Masterworked'], ['Scholar', 'Choose skills']], picks: ['Agility', 'Axes', 'Rift'], chosen: 'Skipped', waitTicks: 4 }

test('itemText reads a menu item name and lore as plain text', async () => {
    const { itemText } = await import('./ledger-masterwork-actions.mjs')
    assert.equal(itemText(menuItem('§6⚜ Masterworked', ['§7Choose skills'])), '⚜ Masterworked Choose skills')
    assert.equal(itemText({ customName: { text: '', extra: [{ text: 'Scholar' }] } }), ' Scholar')
    assert.equal(itemText(null), '')
})

test('masteryPicks walks to an owned Mastery picker and picks each listed skill it finds', async () => {
    const owned = menuRun({ owned: true })
    const result = await ACTIONS.masteryPicks(owned.run, scholarStep)
    assert.deepEqual(result, { opened: true, picked: ['Agility', 'Axes'], count: 2 })
    assert.ok(owned.context.commands.includes('/adapt gui target=discovery player=AQAp1 force=true'))
    assert.equal(owned.run.ctx.actor.bot.currentWindow, null)
})

test('masteryPicks stops at an unbought Mastery card without clicking it', async () => {
    const plain = menuRun({ owned: false })
    const result = await ACTIONS.masteryPicks(plain.run, scholarStep)
    assert.deepEqual(result, { opened: false, stoppedAt: 1, picked: [] })
    assert.deepEqual(plain.bought, [])
})

/**
 * A server with one scoreboard: each query in `queries` answers with its `reply` lines (none when it matched nothing) and
 * stores `result` when it ran; a query with no entry never ran. Markers echo in order.
 */
function scoringServer(queries) {
    const bot = new EventEmitter()
    const scores = new Map()
    const sent = []
    const say = line => bot.emit('messagestr', line)
    const context = {
        bot,
        async command(text, expected) {
            sent.push(text)
            const marker = /^\/tellraw @s "(.*)"$/.exec(text)
            let match
            if (marker) say(marker[1])
            else if (/^\/scoreboard objectives add /.test(text)) say('Created new objective [mwcount]')
            else if ((match = /^\/scoreboard players reset (\S+) (\S+)$/.exec(text))) { scores.delete(match[1]); say(`Reset ${match[2]} for ${match[1]}`) }
            else if ((match = /^\/scoreboard players get (\S+) (\S+)$/.exec(text))) {
                say(scores.has(match[1]) ? `${match[1]} has ${scores.get(match[1])} [${match[2]}]` : `Can't get value of ${match[2]} for ${match[1]}; none is set`)
            } else if ((match = /^\/execute at \S+ store result score (\S+) \S+ run (.*)$/.exec(text))) {
                const query = queries[match[2]]
                if (query) { scores.set(match[1], query.result); for (const line of query.reply ?? []) say(line) }
            }
            if (expected !== undefined) return 'ok'
        },
    }
    return { context, sent }
}

const scoringRun = context => ({ player: 'AQAp', opponent: 'AQAq', ctx: { context, actor: { bot: { player: { uuid: '' } } } } })

test('a count query that matches nothing reads 0 from its stored score, not from silence', async () => {
    const leaves = 'fill ~-7 ~ ~-7 ~7 ~4 ~7 minecraft:air replace minecraft:oak_leaves'
    const curse = 'execute if items entity AQAp armor.head *[enchantments~[{enchantments:"minecraft:binding_curse"}]]'
    const held = 'clear AQAp minecraft:spawner 0'
    const { context } = scoringServer({ [leaves]: { result: 0 }, [curse]: { result: 0 }, [held]: { result: 0 } })
    const world = await worldMetrics(scoringRun(context), { leaves, curse, held })
    assert.deepEqual(world.values, { leaves: 0, curse: 0, held: 0 })
    assert.match(world.lines.leaves, /#mwc_AQAp has 0 \[mwcount\]/)
})

test('a count query with a reply reads the reply, and one that never ran stays null', async () => {
    const items = 'execute if entity @e[type=minecraft:item,distance=..12]'
    const babies = 'execute as @e[tag=mwbaby] if predicate {condition:"minecraft:entity_properties"}'
    const { context, sent } = scoringServer({ [items]: { result: 3, reply: ['AQApdd masterworked ⛏ Pickaxe ⚜', 'Test passed. Count: 3'] } })
    const world = await worldMetrics(scoringRun(context), { items, babies })
    assert.deepEqual(world.values, { items: 3, babies: null })
    // The score is reset before each query, so the first query's 3 never reads as the second's count.
    assert.equal(sent.filter(text => /players reset/.test(text)).length, 2)
    assert.equal(sent.filter(text => /objectives add/.test(text)).length, 1)
})

test('a non-count query keeps its reply parse and no score', async () => {
    const { context, sent } = scoringServer({})
    const world = await worldMetrics(scoringRun(context), { motion: 'data get entity @e[type=minecraft:arrow,limit=1] Motion' })
    assert.deepEqual(world.values, { motion: null })
    assert.equal(sent.some(text => /scoreboard/.test(text)), false)
})

test('countValue takes the reply count first and the stored score only as a number it names', () => {
    assert.equal(countValue('Successfully filled 12 block(s)', '#mwc_AQAp has 12 [mwcount]'), 12)
    assert.equal(countValue('', '#mwc_AQAp has 0 [mwcount]'), 0)
    assert.equal(countValue('', "Can't get value of mwcount for #mwc_AQAp; none is set"), null)
    assert.equal(countValue('', ''), null)
    assert.equal(countValue('Incorrect argument for command', "Can't get value of mwcount for #mwc_AQAp; none is set"), null)
    assert.equal(parseScore('#mwc_AQAp has -2 [mwcount]'), -2)
    assert.equal(parseWorldNumber('Found 2 matching item(s) on player AQAp'), 2)
    assert.equal(parseWorldNumber('No items were found on player AQAp'), 0)
    assert.equal(finalVerb('/execute at AQAp store result score #h mwcount run execute as @e run fill ~ ~ ~ ~ ~ ~ air'), 'fill')
    assert.equal(finalVerb('execute as @e[tag=x] at @s if entity @e[tag=y]'), 'execute')
})

// ---- Structure ranges ----

/** An operator that stages, sets preferences, locates `distance` blocks off and answers skillx config. */
function rangeRun(distance) {
    const context = {
        bot: new EventEmitter(),
        commands: [],
        async command(text) {
            this.commands.push(text)
            if (text.startsWith('/adaptqa stage ')) this.bot.emit('messagestr', `ADAPT_QA STAGE ${text.split(' ')[2]}`)
            if (text.startsWith('/adaptqa preferences ')) this.bot.emit('messagestr', 'ADAPT_QA PREFERENCES set 0 1 {}')
            if (text.includes('locate structure')) {
                this.bot.emit('messagestr', distance == null ? 'Could not find a structure of type "minecraft:stronghold" nearby'
                    : `The nearest minecraft:stronghold is at [${distance}, ~, 0] (${distance} blocks away)`)
            }
            const token = /skillx \S+ config .* (mx\w+)$/.exec(text)
            if (token) this.bot.emit('messagestr', `ADAPT_QA PROOF ${token[1]} 0 1 {"ok":true}`)
            const marker = /tellraw @s "(MWOP [^"]+)"/.exec(text)
            if (marker) this.bot.emit('messagestr', marker[1])
            return 'ok'
        },
        async waitUntil(check) { for (let i = 0; i < 50; i++) { if (await check()) return; await new Promise(r => setImmediate(r)) } throw new Error('timeout') },
    }
    context.bot.chat = text => context.command(text)
    return { run: { player: 'AQAp1', opponent: 'AQAq1', commands: [], ctx: { context, actor: { bot: fakeBot() } } }, context }
}

const strongholdStep = { stage: 'discovery-qa-cartographer', preference: ['adapt:discovery/cartographer_pulse', 'structures', 'STRONGHOLD'],
    structure: 'minecraft:stronghold', owner: 'adapt:discovery/cartographer_pulse', field: 'searchRangeBase' }

test('structureRange stages, points the preference, locates the structure and pins the range below its distance', async () => {
    const { run, context } = rangeRun(1200)
    const result = await ACTIONS.structureRange(run, strongholdStep)
    assert.deepEqual([result.distance, result.value, result.error], [1200, 1000, null])
    const order = ['/adaptqa stage discovery-qa-cartographer', '/adaptqa preferences AQAp1 set adapt:discovery/cartographer_pulse structures STRONGHOLD',
        'locate structure minecraft:stronghold', 'skillx AQAp1 config adapt:discovery/cartographer_pulse searchRangeBase 1000']
    const at = order.map(part => context.commands.findIndex(text => text.includes(part)))
    assert.ok(at.every((index, i) => index >= 0 && (i === 0 || index > at[i - 1])), JSON.stringify(context.commands))
})

test('structureRange sets nothing when the structure cannot be located', async () => {
    const { run, context } = rangeRun(null)
    const result = await ACTIONS.structureRange(run, strongholdStep)
    assert.equal(result.distance, undefined)
    assert.match(result.error, /could not locate minecraft:stronghold/)
    assert.ok(!context.commands.some(text => text.includes('skillx')))
})

// ---- Golemancy by hand ----

/** Base materials the fake server gives each Adapt item as; vanilla ids give their own name. */
const BASES = {
    'golemancy:crook': 'iron_hoe',
    'golemancy:node/fishing': 'brick',
    'golemancy:rune/tide/1': 'angler_pottery_sherd',
    'golemancy:rune/bulwark/1': 'shelter_pottery_sherd',
}

/** A spot whose clone().set() makes the direction vector mineflayer's activateBlock takes. */
function spot(x, y, z) {
    return { ...at(x, y, z), clone: () => ({ set: (dx, dy, dz) => vec(dx, dy, dz) }) }
}

/**
 * A bot standing at (0, 64, 0) among `entities`, with an inventory the run's give fills (stacking by name) and hooks for
 * the clicks a menu answers: onEntity(entity), onItem(), onBlock(block, direction), onClick(slot, button, mode).
 */
function golemancyWorld({ entities = [], blocks = {}, hooks = {} } = {}) {
    const bot = fakeBot()
    bot.entity.position = { ...at(0, 64, 0), floored: () => vec(0, 64, 0) }
    const items = []
    bot.inventory = { items: () => items.filter(item => item.count > 0) }
    bot.hands = {}
    bot.equip = async (item, hand) => { bot.hands[hand] = item.name }
    bot.nearestEntity = match => entities.find(match) ?? null
    bot.blockAt = where => blocks[`${where.x},${where.y},${where.z}`] ?? { name: 'air', position: spot(where.x, where.y, where.z) }
    bot.used = []
    bot.activateEntity = async entity => { bot.used.push(entity.id); hooks.onEntity?.(entity) }
    bot.activateItem = () => { bot.used.push(`item:${bot.controls.sneak ? 'sneak' : 'stand'}`); hooks.onItem?.() }
    bot.deactivateItem = () => {}
    bot.activateBlock = async (block, direction) => { bot.used.push(`block:${block.name}`); hooks.onBlock?.(block, direction) }
    bot.clicks = []
    bot.clickWindow = async (slot, button, mode) => { bot.clicks.push([slot, button, mode]); hooks.onClick?.(slot, button, mode) }
    bot.closeWindow = () => { bot.currentWindow = null; bot.used.push('close') }
    const given = []
    const golemCalls = []
    const run = {
        player: 'AQAp1', opponent: 'AQAp2', commands: [],
        qa: async (verb, ...args) => {
            if (verb === 'give') {
                given.push(args[1])
                const name = BASES[args[1]] ?? String(args[1]).replace(/^minecraft:/, '')
                const stack = items.find(item => item.name === name && item.count > 0)
                if (stack) stack.count += args[2] ?? 1
                else items.push({ slot: 36 + items.length, name, count: args[2] ?? 1 })
                return { reply: { ok: true } }
            }
            if (verb === 'golem') {
                golemCalls.push(args.slice(1))
                return { reply: hooks.golem ? hooks.golem(...args.slice(1)) : { ok: true } }
            }
            return { reply: null }
        },
        ctx: { actor: { bot } },
    }
    return { bot, run, items, given, golemCalls }
}

const block = (name, x, y, z) => ({ [`${x},${y},${z}`]: { name, position: spot(x, y, z) } })

test('placeNode sneak-clicks the given face of the anchor block with the node and reports it used up', async () => {
    let direction = null
    const world = golemancyWorld({
        blocks: block('stone', 3, 64, 0),
        hooks: { onBlock: (target, face) => { direction = [face.x, face.y, face.z, Boolean(world.bot.controls.sneak)]; world.items[0].count-- } },
    })
    const result = await ACTIONS.placeNode(world.run, { node: 'golemancy:node/fishing', at: [3, 0, 0], face: [1, 0, 0] })
    assert.deepEqual(result, { node: 'brick', placed: 1 })
    assert.deepEqual(world.given, ['golemancy:node/fishing'])
    assert.equal(world.bot.hands.hand, 'brick')
    assert.deepEqual(direction, [1, 0, 0, true])
    assert.equal(world.bot.controls.sneak, false)

    const refused = golemancyWorld({ blocks: block('stone', 3, 64, 0) })
    assert.deepEqual(await ACTIONS.placeNode(refused.run, { at: [3, 0, 0], face: [1, 0, 0] }), { node: 'brick', placed: 0 })
    const nowhere = golemancyWorld()
    assert.match((await ACTIONS.placeNode(nowhere.run, { at: [3, 0, 0] })).error, /no block to anchor the node/)
    assert.deepEqual(nowhere.bot.used, [])
})

test('nodeFilter right-clicks the node hitbox with the item in hand and the crook in the off hand', async () => {
    const hitbox = { id: 9, name: 'interaction', width: 0, height: 0, metadata: [0.6, 0.4], position: at(5.5, 64, 0.5) }
    const far = { id: 10, name: 'interaction', position: at(12.5, 64, 0.5) }
    const world = golemancyWorld({ entities: [far, hitbox] })
    world.bot.registry = { entitiesByName: { interaction: { metadataKeys: ['width', 'height'] } } }
    world.bot.activateEntityAt = (entity, point) => {
        assert.equal(entity.width, 0.6)
        assert.equal(entity.height, 0.4)
        assert.ok(Math.abs(point.y - 64.3) < 1e-9)
        return world.bot.activateEntity(entity)
    }
    const result = await ACTIONS.nodeFilter(world.run, { at: [5, -1, 0], item: 'minecraft:obsidian' })
    assert.deepEqual(result, { item: 'obsidian', filtered: 1 })
    assert.deepEqual(world.bot.hands, { 'off-hand': 'iron_hoe', hand: 'obsidian' })
    assert.deepEqual(world.bot.used, [9])
    assert.equal(hitbox.width, 0)
    assert.equal(hitbox.height, 0)
    const bare = golemancyWorld({ entities: [far] })
    assert.deepEqual(await ACTIONS.nodeFilter(bare.run, { at: [5, -1, 0], item: 'minecraft:obsidian' }), { error: 'no node hitbox near the anchor', item: 'obsidian' })
    assert.deepEqual(bare.bot.used, [])
})

const golemMenu = () => ({
    inventoryStart: 5,
    slots: [menuItem('§eCombat: On', ['§7Click to stop this golem from fighting']), menuItem('§6Colossus Form: Off', ['§7Click to toggle full size']),
        menuItem('§6Masterwork Slot', ['§7Pick up a Masterwork Heart and click here (1/2 masterworks)']), menuItem('§aLink Home Chest'),
        menuItem('§cRelease')],
})

test('golemGui reads the menu, clicks the labelled slots in order and links the chest with the crook', async () => {
    const golem = { id: 7, name: 'iron_golem', height: 2.7, position: at(2, 64, 0) }
    const world = golemancyWorld({ entities: [golem], blocks: block('chest', -2, 64, 2), hooks: { onEntity: () => { world.bot.currentWindow = golemMenu() } } })
    const result = await ACTIONS.golemGui(world.run, {
        mob: 'minecraft:iron_golem', read: { maxMasterworks: '(\\d+) masterworks' }, clicks: [['Combat: On'], ['Colossus Form: Off']], link: [-2, 0, 2],
    })
    assert.deepEqual(result, { opened: 1, clicked: ['Combat: On', 'Colossus Form: Off'], maxMasterworks: 2, linked: 'chest' })
    assert.deepEqual(world.bot.clicks, [[0, 0, 0], [1, 0, 0]])
    assert.deepEqual(world.bot.used, [7, 'close', 'block:chest'])
    assert.equal(world.bot.hands.hand, 'iron_hoe')

    const missing = golemancyWorld({ entities: [golem], hooks: { onEntity: () => { missing.bot.currentWindow = golemMenu() } } })
    const unread = await ACTIONS.golemGui(missing.run, { mob: 'iron_golem', read: { stacks: '(\\d+) stacks' }, clicks: [['Pack']], waitTicks: 4 })
    assert.deepEqual(unread, { opened: 1, clicked: [], stacks: null, error: 'no menu slot matching Pack' })
    assert.equal(missing.bot.currentWindow, null)
    const closed = golemancyWorld({ entities: [golem] })
    assert.deepEqual(await ACTIONS.golemGui(closed.run, { mob: 'iron_golem', openTicks: 4 }), { error: 'the iron_golem menu never opened' })
    assert.deepEqual(await ACTIONS.golemGui(golemancyWorld().run, {}), { error: 'no snow_golem near the actor' })
})

/** A roster (opened by a sneaking right-click on the air) whose Bone Lattice takes the rune unless `refuses`. */
function latticeWorld({ refuses = false, lattice = true } = {}) {
    const world = golemancyWorld({
        hooks: {
            onItem: () => {
                if (!world.bot.controls.sneak) return
                world.bot.currentWindow = { inventoryStart: 2, slots: [menuItem('Snow Golem (Companion)'), lattice ? menuItem('§eBone Lattice', ['Click to set your servants\' runes']) : null] }
            },
            onClick: slot => {
                const window = world.bot.currentWindow
                if (window.slots[1] && itemName(window.slots[1]) === '§eBone Lattice' && slot === 1) {
                    const rune = world.items.find(item => item.name === 'angler_pottery_sherd')
                    world.bot.currentWindow = { inventoryStart: 3, slots: [menuItem('Empty Lattice Slot', ['Pick up a rune (Swiftness, Might) and click here']), menuItem('Locked Lattice Slot'), null, rune] }
                } else if (slot === 3) world.cursor = window.slots[3]
                else if (slot === 0 && world.cursor && !refuses) world.cursor.count--
            },
        },
    })
    return world
}

const itemName = item => JSON.parse(item.customName).text

test('latticeRune opens the roster, the Bone Lattice, and puts the rune on an empty slot', async () => {
    const taken = latticeWorld()
    assert.deepEqual(await ACTIONS.latticeRune(taken.run, { rune: 'golemancy:rune/tide/1' }), { offered: 1, kept: 0, slotted: 1 })
    assert.deepEqual(taken.bot.clicks, [[1, 0, 0], [3, 0, 0], [0, 0, 0]])
    assert.ok(taken.bot.used.includes('item:sneak'), 'the roster opens from a sneaking right-click')
    assert.equal(taken.bot.currentWindow, null)
    assert.deepEqual(await ACTIONS.latticeRune(latticeWorld({ refuses: true }).run, {}), { offered: 1, kept: 1, slotted: 0 })
    const locked = await ACTIONS.latticeRune(latticeWorld({ lattice: false }).run, { waitTicks: 4 })
    assert.deepEqual(locked, { error: 'the roster shows no Bone Lattice', offered: 1, kept: 1 })
    const shut = golemancyWorld()
    assert.deepEqual(await ACTIONS.latticeRune(shut.run, { openTicks: 4 }), { error: 'the roster never opened', offered: 1, kept: 1 })
})

test('rosterRecall right-clicks the entry that offers the recall and reports whether one did', async () => {
    const entry = lore => ({ inventoryStart: 1, slots: [menuItem('Snow Golem (Companion)', lore)] })
    const offered = golemancyWorld({ hooks: { onItem: () => { offered.bot.currentWindow = entry(['State: Active', 'Left-click to locate', 'Right-click to recall it into your inventory']) } } })
    assert.deepEqual(await ACTIONS.rosterRecall(offered.run, {}), { opened: 1, recallShown: 1 })
    assert.deepEqual(offered.bot.clicks, [[0, 1, 0]])
    const hidden = golemancyWorld({ hooks: { onItem: () => { hidden.bot.currentWindow = entry(['State: Active', 'Left-click to locate']) } } })
    assert.deepEqual(await ACTIONS.rosterRecall(hidden.run, { waitTicks: 4 }), { opened: 1, recallShown: 0 })
    assert.deepEqual(hidden.bot.clicks, [])
    assert.deepEqual(await ACTIONS.rosterRecall(golemancyWorld().run, { openTicks: 4 }), { error: 'the roster never opened' })
})

/** An operator that echoes the MWOP markers op() waits on and keeps every command. */
function echoContext() {
    return {
        bot: new EventEmitter(),
        commands: [],
        async command(text) {
            this.commands.push(text)
            const marker = /tellraw @s "(MWOP [^"]+)"/.exec(text)
            if (marker) this.bot.emit('messagestr', marker[1])
            return 'ok'
        },
    }
}

test('crookSignal sets the golem mode, runs the setup, then left-clicks the air the given times apart', async () => {
    const world = golemancyWorld()
    world.run.ctx.context = echoContext()
    const swings = []
    world.bot.swingArm = () => swings.push(world.bot.tick)
    const result = await ACTIONS.crookSignal(world.run, { golemMode: 'stay', before: ['tp @e[tag={tag},limit=1] ~40 ~ ~'], count: 2, gapTicks: 30 })
    assert.deepEqual(result, { signals: 2, sneak: false })
    assert.deepEqual(world.golemCalls, [['mode', 'stay']])
    assert.ok(world.run.ctx.context.commands.includes('/execute at AQAp1 run tp @e[tag=mwproof,limit=1] ~40 ~ ~'))
    assert.equal(swings.length, 2)
    assert.equal(swings[1] - swings[0], 30)
    assert.equal(world.bot.hands.hand, 'iron_hoe')

    const refused = golemancyWorld({ hooks: { golem: () => ({ ok: false, changed: 0 }) } })
    refused.bot.swingArm = () => assert.fail('no signal after a refused mode')
    assert.match((await ACTIONS.crookSignal(refused.run, { golemMode: 'stay' })).error, /golem mode stay refused/)
})

test('golemRunes shift-clicks each rune from the inventory into the golem menu and counts those that left', async () => {
    const golem = { id: 3, name: 'iron_golem', height: 2.7, position: at(3, 64, 0) }
    const world = golemancyWorld({
        entities: [golem],
        hooks: {
            onEntity: () => {
                const runes = world.items.find(item => item.name === 'shelter_pottery_sherd')
                world.bot.currentWindow = { inventoryStart: 2, slots: [menuItem('Empty Rune Slot'), menuItem('Empty Rune Slot'), runes] }
            },
            onClick: (slot, button, mode) => {
                const window = world.bot.currentWindow
                if (mode === 1 && window.slots[slot]) { window.slots[slot].count--; if (!window.slots[slot].count) window.slots[slot] = null }
            },
        },
    })
    const runes = ['golemancy:rune/bulwark/1', 'golemancy:rune/bulwark/1']
    assert.deepEqual(await ACTIONS.golemRunes(world.run, { mob: 'iron_golem', runes }), { given: 2, kept: 0, slotted: 2 })
    assert.deepEqual(world.bot.clicks, [[2, 0, 1], [2, 0, 1]])
    assert.equal(world.bot.currentWindow, null)
    const shut = golemancyWorld({ entities: [golem] })
    assert.deepEqual(await ACTIONS.golemRunes(shut.run, { mob: 'iron_golem', runes, openTicks: 4 }), { error: 'the iron_golem menu never opened', given: 2, kept: 2 })
})

test('golemPeak keeps the highest carried total the golem snapshots showed, and errors when none could be read', async () => {
    const world = golemancyWorld()
    const carried = [0, 0, 2, 0]
    let poll = 0
    world.run.ctx.qa = { golem: async (player, action) => (action === 'snapshot' ? { ok: true, golems: [{ carried: carried[poll++] ?? 0 }] } : null) }
    assert.deepEqual(await ACTIONS.golemPeak(world.run, { ticks: 20, pollTicks: 5 }), { field: 'carried', peak: 2, polls: 4 })
    assert.equal(world.bot.tick, 20)
    world.run.ctx.qa = { golem: async () => { throw new Error('no golemancy') } }
    assert.deepEqual(await ACTIONS.golemPeak(world.run, { ticks: 10 }), { error: 'golem snapshot unreadable', field: 'carried', peak: null, polls: 0 })
})

test('tapBlock with sneak holds sneak around the start and abort and lets go after', async () => {
    const bot = digger('oak_log', false)
    const order = []
    const write = bot._client.write
    bot._client.write = (name, data) => { order.push(`dig:${data.status}:${bot.controls.sneak ? 1 : 0}`); write(name, data) }
    assert.deepEqual(await ACTIONS.tapBlock({ ctx: { actor: { bot } } }, { at: [0, 0, 2], sneak: true }), { item: null, name: 'oak_log', broken: 0 })
    assert.deepEqual(order, ['dig:0:1', 'dig:1:1'])
    assert.equal(bot.controls.sneak, false)
})

test('sneakPunch swings while sneaking and reports the window that opened, closing it again', async () => {
    const bot = fakeBot()
    const closed = []
    bot.closeWindow = window => { closed.push(window.type); bot.currentWindow = null }
    bot.swingArm = () => { bot.log.push(`swing:${bot.controls.sneak ? 1 : 0}`); bot.currentWindow = { type: 'minecraft:stonecutter' } }
    assert.deepEqual(await ACTIONS.sneakPunch({ ctx: { actor: { bot } } }, {}), { opened: 1, window: 'minecraft:stonecutter' })
    assert.deepEqual(closed, ['minecraft:stonecutter'])
    assert.ok(bot.log.includes('swing:1'))
    assert.equal(bot.controls.sneak, false)

    const shut = fakeBot()
    shut.swingArm = () => {}
    assert.deepEqual(await ACTIONS.sneakPunch({ ctx: { actor: { bot: shut } } }, { settleTicks: 3 }), { opened: 0, window: null })
})

test('sneakSwap sends one swap-hands packet while sneaking', async () => {
    const bot = fakeBot()
    const packets = []
    bot._client = { write: (name, data) => packets.push(`${name}:${data.status}:${bot.controls.sneak ? 1 : 0}`) }
    assert.deepEqual(await ACTIONS.sneakSwap({ ctx: { actor: { bot } } }, {}), { swapped: 1 })
    assert.deepEqual(packets, ['block_dig:6:1'])
    assert.equal(bot.controls.sneak, false)
})

test('sneakDrop drops the held stack while sneaking and errors with an empty hand', async () => {
    const bot = fakeBot()
    const packets = []
    bot._client = { write: (name, data) => packets.push(`${name}:${data.status}:${bot.controls.sneak ? 1 : 0}`) }
    bot.heldItem = { name: 'enchanted_book', count: 1 }
    assert.deepEqual(await ACTIONS.sneakDrop({ ctx: { actor: { bot } } }, {}), { dropped: 'enchanted_book', count: 1 })
    assert.deepEqual(packets, ['block_dig:3:1'])
    const empty = fakeBot()
    empty.heldItem = null
    assert.match((await ACTIONS.sneakDrop({ ctx: { actor: { bot: empty } } }, {})).error, /nothing in hand/)
})

test('useEntity right-clicks the nearest named entity and errors when none is near', async () => {
    const bot = fakeBot()
    const used = []
    const villager = { name: 'villager', isValid: true, position: vec(2, 64, 0) }
    bot.entity.position.distanceTo = to => Math.hypot(to.x, to.z)
    bot.nearestEntity = match => (match(villager) ? villager : null)
    bot.activateEntity = async entity => used.push(entity.name)
    assert.deepEqual(await ACTIONS.useEntity({ ctx: { actor: { bot } } }, { victim: 'villager' }), { victim: 'villager', distance: 2 })
    assert.deepEqual(used, ['villager'])
    assert.match((await ACTIONS.useEntity({ ctx: { actor: { bot } } }, { victim: 'cow' })).error, /no cow/)
})

test('sneakAttribute reads the attribute from the probe taken while sneak is held', async () => {
    const bot = fakeBot()
    const qa = async verb => ({ reply: { attributes: { 'minecraft:sneaking_speed': bot.controls.sneak ? 0.45 : 0.3 } }, verb })
    const run = { player: 'AQAp1', qa, ctx: { actor: { bot } } }
    assert.deepEqual(await ACTIONS.sneakAttribute(run, { attribute: 'minecraft:sneaking_speed' }), { attribute: 'minecraft:sneaking_speed', value: 0.45 })
    assert.equal(bot.controls.sneak, false)
    const missing = await ACTIONS.sneakAttribute(run, { attribute: 'minecraft:missing' })
    assert.equal(missing.value, null)
    assert.match(missing.error, /not read/)
})

test('omniMerge shift-clicks each held tool onto the first, puts refused ones back and counts the stacks left', async () => {
    const run = (capacity) => {
        const slots = {}
        const clicks = []
        let next = 36
        let cursor = null
        let bound = 1
        const inventory = {
            get selectedItem() { return cursor },
            items: () => Object.entries(slots).filter(([, item]) => item).map(([slot, item]) => ({ ...item, slot: Number(slot), count: 1 })),
        }
        const bot = {
            inventory,
            waitForTicks: async () => {},
            clickWindow: async (slot, button, mode) => {
                clicks.push([slot, mode])
                if (mode === 0) {
                    const held = slots[slot] ?? null
                    slots[slot] = cursor
                    cursor = held
                } else if (cursor && bound < capacity) {
                    bound++
                    cursor = null
                }
            },
        }
        const given = []
        return {
            clicks, given,
            run: { player: 'mw', ctx: { actor: { bot } }, qa: async (verb, player, id) => { given.push(id); slots[next++] = { name: id.replace(/^minecraft:/, '') } } },
        }
    }
    const roomy = run(5)
    assert.deepEqual(await ACTIONS.omniMerge(roomy.run), { merged: 4, stacks: 1 })
    assert.equal(roomy.given.length, 5)
    assert.deepEqual(roomy.clicks.slice(0, 2), [[37, 0], [36, 1]])
    const tight = run(3)
    assert.deepEqual(await ACTIONS.omniMerge(tight.run), { merged: 2, stacks: 3 })
    assert.deepEqual(tight.clicks.slice(-3), [[40, 0], [36, 1], [40, 0]])
})

test('cursorOnto clicks the picked item onto the other and puts it back when the server refuses', async () => {
    const world = (accept) => {
        const slots = { 9: { name: 'enchanted_book' }, 36: { name: 'iron_sword' } }
        const clicks = []
        let cursor = null
        const bot = {
            inventory: {
                get selectedItem() { return cursor },
                items: () => Object.entries(slots).filter(([, item]) => item).map(([slot, item]) => ({ ...item, slot: Number(slot), count: 1 })),
            },
            waitForTicks: async () => {},
            clickWindow: async (slot) => {
                clicks.push(slot)
                if (cursor && slots[slot]?.name === 'iron_sword') {
                    if (accept) cursor = null
                    return
                }
                const held = slots[slot] ?? null
                slots[slot] = cursor
                cursor = held
            },
        }
        return { clicks, slots, run: { ctx: { actor: { bot } } } }
    }
    const taken = world(true)
    assert.deepEqual(await ACTIONS.cursorOnto(taken.run, { pick: 'minecraft:enchanted_book', onto: 'iron_sword' }), { applied: 1 })
    assert.deepEqual(taken.clicks, [9, 36])
    const refused = world(false)
    assert.deepEqual(await ACTIONS.cursorOnto(refused.run, { pick: 'enchanted_book', onto: 'iron_sword' }), { applied: 0 })
    assert.deepEqual(refused.clicks, [9, 36, 9])
    assert.equal(refused.slots[9].name, 'enchanted_book')
    assert.match((await ACTIONS.cursorOnto(world(true).run, { pick: 'stick', onto: 'iron_sword' })).error, /no stick/)
})

test('anvilInfuse fills both anvil inputs, right-clicks the base with an empty cursor and reports the levels spent', async () => {
    const make = (blockName) => {
        const moves = []
        const clicks = []
        let closed = false
        const window = { inventoryStart: 3, slots: [null, null, null, { name: 'iron_sword' }, { name: 'golden_sword' }] }
        const bot = {
            experience: { level: 30 },
            entity: { position: { floored: () => ({ offset: (x, y, z) => ({ x, y, z }) }) } },
            blockAt: () => ({ name: blockName }),
            openBlock: async () => window,
            moveSlotItem: async (from, to) => moves.push([from, to]),
            clickWindow: async (slot, button, mode) => { clicks.push([slot, button, mode]); bot.experience.level -= 6 },
            closeWindow: () => { closed = true },
            waitForTicks: async () => {},
        }
        return { moves, clicks, closed: () => closed, run: { ctx: { actor: { bot } } } }
    }
    const anvil = make('anvil')
    assert.deepEqual(await ACTIONS.anvilInfuse(anvil.run, { anvil: [1, 0, 0], base: 'minecraft:iron_sword', source: 'golden_sword' }), { levelBefore: 30, levelAfter: 24, levelsSpent: 6 })
    assert.deepEqual(anvil.moves, [[3, 0], [4, 1]])
    assert.deepEqual(anvil.clicks, [[0, 1, 0]])
    assert.equal(anvil.closed(), true)
    assert.match((await ACTIONS.anvilInfuse(make('stone').run, { anvil: [1, 0, 0], base: 'iron_sword', source: 'golden_sword' })).error, /no anvil/)
    const missing = make('anvil')
    assert.match((await ACTIONS.anvilInfuse(missing.run, { anvil: [1, 0, 0], base: 'iron_sword', source: 'stick' })).error, /no stick/)
    assert.equal(missing.closed(), true)
})

test('enchantOffers puts the item on the table and reads the three offer costs from the window properties', async () => {
    const make = (blockName, properties) => {
        const client = new EventEmitter()
        let closed = false
        const window = { inventoryStart: 2, slots: [null, null, { name: 'iron_sword' }] }
        const bot = {
            _client: client,
            entity: { position: { floored: () => ({ offset: (x, y, z) => ({ x, y, z }) }) } },
            blockAt: () => ({ name: blockName }),
            openBlock: async () => window,
            moveSlotItem: async () => { for (const [property, value] of properties) client.emit('craft_progress_bar', { windowId: 1, property, value }) },
            closeWindow: () => { closed = true },
            waitForTicks: async () => {},
        }
        return { closed: () => closed, client, run: { ctx: { actor: { bot } } } }
    }
    const table = make('enchanting_table', [[0, 5], [1, 17], [2, 30], [4, 9]])
    assert.deepEqual(await ACTIONS.enchantOffers(table.run, { table: [2, 0, 0] }), { costs: [5, 17, 30], top: 30 })
    assert.equal(table.closed(), true)
    assert.equal(table.client.listenerCount('craft_progress_bar'), 0)
    assert.deepEqual(await ACTIONS.enchantOffers(make('enchanting_table', []).run, { table: [2, 0, 0] }), { costs: [0, 0, 0], top: null })
    assert.match((await ACTIONS.enchantOffers(make('stone', []).run, { table: [2, 0, 0] })).error, /no enchanting table/)
})

test('messages records chat and action-bar lines between its two calls and counts those matching', async () => {
    const bot = new EventEmitter()
    bot.waitForTicks = async () => {
        bot.emit('messagestr', 'Compass pulse: 120, -40')
        bot.emit('actionBar', 'Compass pulse: no structure found within 500 blocks.')
    }
    const run = { ctx: { actor: { bot } } }
    bot.emit('messagestr', 'before the watch')
    assert.deepEqual(await ACTIONS.messages(run, { watch: 'start' }), { watching: 'messages' })
    const read = await ACTIONS.messages(run, { match: 'Compass pulse: -?\\d+, -?\\d+', ticks: 5 })
    assert.deepEqual(read, { lines: ['Compass pulse: 120, -40', 'Compass pulse: no structure found within 500 blocks.'], count: 2, matching: 1 })
    assert.equal(bot.listenerCount('messagestr') + bot.listenerCount('actionBar'), 0)
})

test('cooldownWatch counts the cooldowns sent for one item between its calls and those set to zero', async () => {
    const client = new EventEmitter()
    const bot = {
        _client: client,
        registry: { itemsByName: { heart_of_the_sea: { id: 900 } } },
        waitForTicks: async () => {
            client.emit('set_cooldown', { cooldownGroup: 'minecraft:heart_of_the_sea', cooldownTicks: 0 })
            client.emit('set_cooldown', { itemID: 900, cooldownTicks: 400 })
            client.emit('set_cooldown', { cooldownGroup: 'minecraft:shield', cooldownTicks: 0 })
        },
    }
    const run = { ctx: { actor: { bot } } }
    assert.deepEqual(await ACTIONS.cooldownWatch(run, { watch: 'start' }), { watching: 'cooldowns' })
    assert.deepEqual(await ACTIONS.cooldownWatch(run, { item: 'minecraft:heart_of_the_sea', ticks: 5 }), { sent: 2, cleared: 1 })
    assert.equal(client.listenerCount('set_cooldown'), 0)
})

test('sprintRun with sneakTicks presses sneak while sprint and forward are still held', async () => {
    const states = {}
    const seen = []
    const bot = {
        setControlState: (name, on) => { states[name] = on; if (name === 'sneak' && on) seen.push({ ...states }) },
        clearControlStates: () => { for (const key of Object.keys(states)) states[key] = false },
        waitForTicks: async () => {},
    }
    const result = await ACTIONS.sprintRun({ ctx: { actor: { bot } } }, { ticks: 10, sneakTicks: 4 })
    assert.deepEqual(seen, [{ sprint: true, forward: true, sneak: true }])
    assert.equal(states.sneak, false)
    assert.deepEqual(result, { ticks: 10, walkTicks: 0, sneakTicks: 4 })
})

test('bowShot with turn swings the yaw off the victim while still drawn and looses after turnTicks, and counts heard sounds', async () => {
    const bot = fakeBot()
    bot.entity.position.minus = other => vec(bot.entity.position.x - other.x, 0, bot.entity.position.z - other.z)
    bot.entity.id = 1
    const opponent = fakeBot()
    opponent.entity.position = vec(0, 64, -6)
    bot.entities = { 2: opponent.entity }
    const inventory = [{ slot: 36, name: 'bow', count: 1 }]
    bot.inventory = { items: () => inventory }
    bot.equip = async () => {}
    bot.nearestEntity = match => [{ name: 'husk', height: 1.95, position: vec(0, 64, 10) }].find(match) ?? null
    bot.look = async (yaw, pitch) => { bot.entity.yaw = yaw; bot.entity.pitch = pitch; bot.log.push(`look:${Math.round((yaw * 180) / Math.PI)}@${bot.tick}`) }
    bot.activateItem = () => {
        bot.log.push(`draw@${bot.tick}`)
        bot.emit('soundEffectHeard', 'block.note_block.chime')
        bot.emit('soundEffectHeard', 'entity.arrow.shoot')
    }
    bot.deactivateItem = () => bot.log.push(`loose@${bot.tick}`)
    const context = fakeContext(() => ({}))
    const run = { player: 'AQAp1', commands: [], qa: async () => ({}), ctx: { context, actor: { bot }, opponent: { bot: opponent } } }
    const result = await ACTIONS.bowShot(run, { victim: 'husk', holdTicks: 20, turn: 40, turnTicks: 3, hear: 'note_block.chime' })
    assert.equal(result.heard, 1)
    assert.equal(bot.listenerCount('soundEffectHeard'), 0)
    const events = bot.log.filter(entry => /^(draw|look|loose)/.test(entry))
    const drawAt = events.findIndex(entry => entry.startsWith('draw'))
    const aimed = events.slice(0, drawAt).filter(entry => entry.startsWith('look')).at(-1)
    const [turned] = events.slice(drawAt).filter(entry => entry.startsWith('look'))
    const firstLoose = events.find(entry => entry.startsWith('loose'))
    const yaw = entry => Number(/^look:(-?\d+)@/.exec(entry)[1])
    const tick = entry => Number(entry.split('@')[1])
    assert.equal(yaw(turned) - yaw(aimed), 40)
    assert.equal(tick(firstLoose) - tick(turned), 3)
    assert.ok(events.indexOf(turned) < events.indexOf(firstLoose))
})

test('raiseAfter with sneak crouches before the raise and stands only after the item is lowered', async () => {
    const log = []
    const bot = {
        setControlState: (name, on) => log.push(`${name}:${on ? 1 : 0}`),
        activateItem: offhand => log.push(`raise:${offhand ? 'off' : 'main'}`),
        deactivateItem: () => log.push('lower'),
        waitForTicks: async ticks => log.push(`wait:${ticks}`),
    }
    await ACTIONS.raiseAfter({ ctx: { actor: { bot } } }, { sneak: true, holdTicks: 12 })
    assert.deepEqual(log, ['sneak:1', 'wait:2', 'raise:off', 'wait:12', 'lower', 'sneak:0'])
    log.length = 0
    await ACTIONS.raiseAfter({ ctx: { actor: { bot } } }, { holdTicks: 4 })
    assert.deepEqual(log, ['raise:off', 'wait:4', 'lower'])
})

test('clearTagged sinks tagged mobs out of reach before killing them so no dying body stays on the spot', async () => {
    const context = fakeContext(() => ({}))
    await clearTagged({ ctx: { context } })
    assert.deepEqual(context.commands.filter(command => !command.startsWith('/tellraw @s "MWOP ')), [
        '/execute as @e[tag=mwproof] at @s run tp @s ~ -400 ~',
        '/kill @e[tag=mwproof]',
        '/execute as @e[tag=mwtarget] at @s run tp @s ~ -400 ~',
        '/kill @e[tag=mwtarget]'])
})

/** A bot for the hold/click actions: it holds `item`, sees `blocks` by name and changes the block above after a click when `places` is set. */
function clickBot({ places }) {
    const bot = fakeBot()
    let placed = false
    bot.entity.position.floored = () => vec(0, 64, 0)
    bot.registry = { blocksByName: { stone: { id: 1 } } }
    bot.inventory = { items: () => [{ name: 'stone', count: 1 }] }
    bot.equip = async () => {}
    bot.blockAt = at => (at.y === 64 ? { name: 'stone', type: 1, position: { ...vec(at.x, at.y, at.z), toArray: () => [at.x, at.y, at.z] } } : { name: placed ? 'stone' : 'air' })
    bot.activateBlock = async () => { placed = places }
    return bot
}

test('useBlock with expectChange errors when the click placed nothing above the block and passes when it did', async () => {
    const step = { block: 'stone', at: [0, 0, 0], item: 'minecraft:stone', expectChange: true }
    for (const places of [false, true]) {
        const bot = clickBot({ places })
        const run = { qa: async () => ({}), player: 'P', ctx: { actor: { bot } } }
        const result = await ACTIONS.useBlock(run, step)
        assert.equal(Boolean(result.error), !places)
    }
})

test('useBlock keeps the top face by default and can click an exposed side below a cover', async () => {
    const { bot, writes } = sceneBot({ position: [0.5, 64, 0.5], yaw: 0, pitch: 0 })
    const aimAt = bot.lookAt.bind(bot)
    let aim
    let covered = false
    bot.lookAt = async position => { aim = position; await aimAt(position) }
    bot.registry.blocksByName.stone.id = 1
    bot.blockAt = position => position.y === 64 && position.z === 0 && [2, 5].includes(position.x)
        ? { name: 'stone', type: 1, position: Object.assign(position, { toArray: () => [position.x, position.y, position.z] }),
            boundingBox: 'block', shapes: [[0, 0, 0, 1, 1, 1]] }
        : null
    bot.world.raycast = (eye, direction, range) => {
        if (!aim || aim.distanceTo(eye) > range) return null
        if (aim.y === 65 && covered) {
            return { name: 'cover', position: scenePoint([2, 65, 0]), face: 4, intersect: scenePoint([2, 65.2, 0.5]) }
        }
        return { name: 'stone', position: scenePoint([Math.floor(aim.x), 64, 0]), face: aim.y === 65 ? 1 : 4, intersect: aim }
    }
    vanillaClicks(bot)
    const run = { ctx: { actor: { bot } } }
    const step = { block: 'stone', at: [2, 0, 0] }
    const placedFaces = () => writes.filter(packet => packet.name === 'block_place').map(packet => packet.body.direction)
    await ACTIONS.useBlock(run, step)
    assert.ok(placedFaces().length > 0 && placedFaces().every(face => face === 1))
    writes.length = 0
    covered = true
    await assert.rejects(ACTIONS.useBlock(run, step), /crosshair ray meets cover/)
    assert.deepEqual(writes, [])
    await ACTIONS.useBlock(run, { ...step, face: [-1, 0, 0] })
    assert.ok(placedFaces().length > 0 && placedFaces().every(face => face === 4))
    writes.length = 0
    await assert.rejects(ACTIONS.useBlock(run, { ...step, at: [5, 0, 0], face: [-1, 0, 0] }), /out of reach/)
    assert.deepEqual(writes, [])
})

test('useItem with expectEffect polls the probe and errors when the effect never shows', async () => {
    const effects = []
    const bot = fakeBot()
    bot.inventory = { items: () => [{ name: 'splash_potion', count: 1 }] }
    bot.equip = async () => {}
    bot.activateItem = () => {}
    bot.deactivateItem = () => {}
    const run = { qa: async verb => (verb === 'probe' ? { reply: { effects } } : {}), player: 'P', ctx: { actor: { bot } } }
    const step = { item: 'minecraft:splash_potion', holdTicks: 1, expectEffect: 'minecraft:blindness', effectTicks: 6 }
    assert.match((await ACTIONS.useItem(run, step)).error, /blindness never showed/)
    effects.push({ id: 'minecraft:blindness', amplifier: 0, duration: 100 })
    assert.equal((await ACTIONS.useItem(run, step)).error, undefined)
})

test('bowShot measures only the optional stats between the draw and completed hit', async () => {
    const bot = fakeBot()
    bot.entities = {}
    const opponent = fakeBot()
    bot.inventory = { items: () => [{ name: 'bow', slot: 36 }] }
    bot.equip = async () => {}
    let hits = 4
    let draws = 0
    const samples = []
    const context = fakeContext(() => {
        samples.push({ hits, draws, listeners: bot.listenerCount('entitySpawn') })
        bot.emit('entitySpawn', { name: 'arrow' })
        return { 'ranged.heartseeker.hits': hits }
    })
    bot.activateItem = () => { draws++; bot.emit('entitySpawn', { name: 'arrow' }) }
    bot.deactivateItem = () => { hits = 5 }
    const run = { player: 'AQAp1', qa: async () => {}, ctx: { context, actor: { bot }, opponent: { bot: opponent } } }
    const result = await ACTIONS.bowShot(run, { stats: { hits: 'ranged.heartseeker.hits' }, requireArrow: true })
    assert.deepEqual(samples, [{ hits: 4, draws: 0, listeners: 0 }, { hits: 5, draws: 1, listeners: 0 }])
    assert.equal(result.arrows, 1)
    assert.deepEqual(result.stats, { hits: 1 })
    const ordinary = await ACTIONS.bowShot(run, { requireArrow: true })
    assert.equal(ordinary.arrows, 1)
    assert.equal(Object.hasOwn(ordinary, 'stats'), false)
    assert.equal(samples.length, 2)
})
