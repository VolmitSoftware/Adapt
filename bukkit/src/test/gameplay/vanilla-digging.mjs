/**
 * Left clicks and digging as the vanilla 26.1 client sends them (Minecraft.startAttack and continueAttack,
 * MultiPlayerGameMode start/continue/stopDestroyBlock): every tick the held attack key continues the dig and swings,
 * the break progress adds the same float per tick the server validates, STOP goes out on the tick it reaches 1, and five
 * idle ticks follow a break. The recorded client sequences it reproduces are in ledger-item-dig-recordings.json.
 */

const f = Math.fround
const START = 0
const ABORT = 1
const STOP = 2
const DIRECTION = { '0,-1,0': 0, '0,1,0': 1, '0,0,-1': 2, '0,0,1': 3, '-1,0,0': 4, '1,0,0': 5 }
const FATIGUE = [0.3, 0.09, 0.0027, 0.00081]
export const DESTROY_DELAY = 5

function effectAmplifier(bot, name) {
    const id = bot.registry?.effectsByName?.[name]?.id
    const effects = bot.entity?.effects ?? {}
    const found = Object.values(effects).find(effect => effect && (effect.id === id || effect.name === name))
    return found ? found.amplifier ?? 0 : -1
}

/**
 * An enchantment's level on an item. prismarine-item's enchants is a list on older versions and the raw 26.x
 * enchantments component ({ enchantments | levels: [{ id, level }] }) on newer ones, where the id needs the registry.
 */
export function enchantLevel(bot, item, name) {
    if (!item) return 0
    let raw
    try { raw = item.enchants } catch { raw = undefined }
    const list = Array.isArray(raw) ? raw : Array.isArray(raw?.enchantments) ? raw.enchantments : Array.isArray(raw?.levels) ? raw.levels : []
    const found = list.find(entry => String(entry.name ?? bot.registry?.enchantments?.[entry.id]?.name ?? '').replace(/^minecraft:/, '') === name)
    return found ? found.lvl ?? found.level ?? 0 : 0
}

/**
 * The break progress one tick adds (BlockState.getDestroyProgress), in the client's float arithmetic: tool speed, then
 * efficiency when the tool is fast on the block, haste, mining fatigue, water without aqua affinity, off the ground.
 */
export function destroyProgress(bot, block, item = bot.heldItem) {
    const data = bot.registry?.blocksByName?.[block.name] ?? block
    const hardness = data.hardness ?? block.hardness
    if (hardness === undefined || hardness === null || hardness < 0) return 0
    if (hardness === 0) return 1
    const material = data.material ?? block.material
    const tools = bot.registry?.materials?.[material]
    const toolSpeed = item && tools ? tools[item.type] : undefined
    let speed = f(toolSpeed ?? 1)
    if (speed > 1) {
        const efficiency = enchantLevel(bot, item, 'efficiency')
        if (efficiency > 0) speed = f(speed + f(efficiency * efficiency + 1))
    }
    const haste = Math.max(effectAmplifier(bot, 'Haste'), effectAmplifier(bot, 'ConduitPower'))
    if (haste >= 0) speed = f(speed * f(1 + f((haste + 1) * f(0.2))))
    const fatigue = effectAmplifier(bot, 'MiningFatigue')
    if (fatigue >= 0) speed = f(speed * f(FATIGUE[Math.min(fatigue, 3)]))
    const helmet = bot.inventory?.slots?.[5] ?? null
    if (/^(water|bubble_column)$/.test(bot._getBlockAtEyeLevel?.()?.name ?? '') && enchantLevel(bot, helmet, 'aqua_affinity') === 0) speed = f(speed * f(0.2))
    if (bot.entity?.onGround === false) speed = f(speed / 5)
    const harvest = data.harvestTools ?? block.harvestTools
    const correct = !harvest || Boolean(item && harvest[item.type])
    return f(f(speed / f(hardness)) / (correct ? 30 : 100))
}

const samePos = (a, b) => Boolean(a && b) && a.x === b.x && a.y === b.y && a.z === b.z

/**
 * One client's attack-key state machine. Each tick: queued clicks run startAttack, then the held key runs
 * continueAttack. `pick` names the block under the crosshair ({ block, face } or null).
 */
export function createDigger(bot, pick) {
    const state = { destroying: false, pos: null, face: 1, item: null, progress: f(0), delay: 0, down: false, clicks: 0, block: null }
    const listeners = new Set()
    const write = (name, body) => bot._client.write(name, body)
    const swing = () => write('arm_animation', { hand: 0 })
    const action = (status, pos, face, sequence) => write('block_dig', { status, location: pos, face, sequence })
    const heldName = () => bot.heldItem?.name ?? null
    const sameTarget = pos => samePos(pos, state.pos) && heldName() === state.item
    const emit = (event, detail) => { for (const listener of listeners) listener(event, detail) }

    function startDestroy(target) {
        const { block, face } = target
        if (state.destroying && sameTarget(block.position)) return true
        if (state.destroying) action(ABORT, state.pos, state.face, 0)
        const progress = destroyProgress(bot, block)
        action(START, block.position, face, bot._nextSequence())
        emit('start', block)
        if (progress >= 1) {
            emit('broken', block)
            return true
        }
        Object.assign(state, { destroying: true, pos: block.position, face, item: heldName(), progress: f(0), block })
        return true
    }
    function continueDestroy(target) {
        if (state.delay > 0) { state.delay--; return true }
        const { block, face } = target
        if (!sameTarget(block.position)) return startDestroy(target)
        if (block.name === 'air') { state.destroying = false; return false }
        state.progress = f(state.progress + destroyProgress(bot, block))
        if (state.progress >= 1) {
            state.destroying = false
            action(STOP, block.position, face, bot._nextSequence())
            Object.assign(state, { progress: f(0), delay: DESTROY_DELAY })
            emit('broken', block)
        }
        return true
    }
    function stopDestroy() {
        if (!state.destroying) return
        action(ABORT, state.pos, 0, 0)
        state.destroying = false
        state.progress = f(0)
        emit('aborted', state.block)
    }
    function startAttack() {
        const target = pick()
        if (target?.block && target.block.name !== 'air') startDestroy(target)
        swing()
    }
    function continueAttack(down) {
        const target = down ? pick() : null
        if (down && target?.block) {
            if (target.block.name !== 'air' && continueDestroy(target)) swing()
        } else stopDestroy()
    }
    function tick() {
        while (state.clicks > 0) { state.clicks--; startAttack() }
        continueAttack(state.down)
    }
    return {
        state, tick,
        /** A press of the attack key: the click and the key going down land on the same tick. */
        press() { state.clicks++; state.down = true },
        release() { state.down = false },
        /** A click with no hold: the attack runs and the key is already up when continueAttack reads it. */
        tap() { state.clicks++; state.down = false },
        hold(down) { state.down = down },
        on(listener) { listeners.add(listener); return () => listeners.delete(listener) },
    }
}

const faceOf = direction => DIRECTION[`${direction.x},${direction.y},${direction.z}`]

/** Mineflayer plugin part: bot.dig, bot.stopDigging and bot.leftClick go through one client digger ticked by physics. */
export function installDigging(bot, pick) {
    const digger = createDigger(bot, pick)
    bot.vanillaDigger = digger
    let current = null
    bot.on('physicsTick', () => {
        digger.tick()
        // a release while no block is being broken (the idle ticks after a break) aborts nothing on the wire
        if (current && !digger.state.down && !digger.state.destroying) {
            const done = current
            current = null
            bot.targetDigBlock = null
            done.reject(new Error('Digging aborted'))
        }
    })
    digger.on((event, block) => {
        if (!current || !samePos(block?.position, current.block.position)) return
        if (event === 'broken') {
            const done = current
            current = null
            bot.targetDigBlock = null
            bot._updateBlockState?.(block.position, 0)
            digger.release()
            bot.emit('diggingCompleted', block)
            done.resolve()
        } else if (event === 'aborted') {
            const done = current
            current = null
            bot.targetDigBlock = null
            bot.emit('diggingAborted', block)
            done.reject(new Error('Digging aborted'))
        }
    })
    bot.dig = async (block, forceLook = true, digFace = null) => {
        if (!block) throw new Error('dig was called with an undefined or null block')
        if (forceLook !== 'ignore') {
            // a named face aims at its middle; 'auto' and 'raycast' aim at the block centre, whose ray meets the visible face
            const face = digFace && typeof digFace === 'object' ? digFace : { x: 0, y: 0, z: 0 }
            const point = block.position.offset(0.5 + face.x * 0.5, 0.5 + face.y * 0.5, 0.5 + face.z * 0.5)
            const before = [bot.entity.yaw, bot.entity.pitch]
            await bot.lookAt(point, forceLook)
            if (before[0] !== bot.entity.yaw || before[1] !== bot.entity.pitch) await bot.waitForTicks(1)
        }
        if (current) {
            // a new dig replaces the pending one, as mineflayer's does: its caller hears "Digging aborted" and goes on
            const replaced = current
            current = null
            bot.stopDigging()
            bot.emit('diggingAborted', replaced.block)
            replaced.reject(new Error('Digging aborted'))
        }
        return new Promise((resolve, reject) => {
            current = { block, resolve, reject }
            bot.targetDigBlock = block
            bot.targetDigFace = digFace && typeof digFace === 'object' ? faceOf(digFace) : 1
            digger.press()
        })
    }
    bot.stopDigging = () => {
        digger.release()
    }
    bot.leftClick = () => digger.tap()
    return digger
}
