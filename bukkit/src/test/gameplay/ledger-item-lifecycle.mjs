import {
    backpackMode, block, botItemSig, botItems, buildArena, check, checkConserved, closeWindow, countGround, countProbe, countSnbt, dataGetBlock, giveItem, giveVanilla, matchesBot, moveToSlot,
    op, openBlockWindow, probe, record, recordControl, relog, rightClickAir, selectItemInHotbar, setBlock, settle,
    shiftClick, snapshot, ticks, untilBlock, windowSlotOfItem,
} from './ledger-item-actions.mjs'
import { qaSetup } from './ledger-item-families.mjs'

// Item lifecycle cases: anvil rename/repair/combine, backpack death and backpack logout. Each pass carries a same-session control.

// ---- shared -----------------------------------------------------------------------------------------------------------

/** Gives the item in the ledger's backpack mode, toggling with a pick-up-and-place grid move when the give arrives in the other mode. */
async function giveInMode(env) {
    const wanted = env.item.family === 'backpack' ? env.item.mode ?? env.item.variant : null
    if (!wanted) return giveItem(env, 1)
    env.item.mode = null
    await qaSetup(env, 'skill', 'crafting', 30)
    await qaSetup(env, 'learn', 'adapt:crafting/backpacks', 3)
    await giveItem(env, 1)
    const given = botItems(env)[0]
    if (backpackMode(given) !== wanted.toUpperCase()) {
        const table = await setBlock(env, 2, 0, -2, 'minecraft:crafting_table')
        const window = await openBlockWindow(env, table, /crafting/)
        await moveToSlot(env, windowSlotOfItem(env, window), 1)
        await ticks(env, 8)
        check(env, Boolean(window.slots[0]), `a lone backpack in the grid offers ${wanted} mode`, { grid: window.slots.slice(1, 10).map(item => item?.name ?? null), result: window.slots[0]?.name ?? null })
        await shiftClick(env, 0)
        await ticks(env, 6)
        await closeWindow(env)
        const toggled = env.bot.inventory.items().find(item => item.name === env.item.material)
        env.item.sig = botItemSig(toggled)
        check(env, backpackMode(toggled) === wanted.toUpperCase(), `backpack is in ${wanted} mode`, { mode: backpackMode(toggled) })
    }
    env.item.mode = wanted
}

async function openBackpack(env) {
    await selectItemInHotbar(env, 0)
    // Facing the sky: a mode toggle leaves the bot facing the crafting table, and an air click traced onto it stays the table's.
    await env.bot.look(env.bot.entity.yaw, Math.PI / 2, true)
    await ticks(env, 2)
    await rightClickAir(env, { hold: 2 })
    const opened = await env.context.waitUntil(() => env.bot.currentWindow, { label: 'backpack window opens', timeoutMs: 5000 }).then(() => true, () => false)
    if (!opened) {
        const state = await probe(env)
        const held = env.bot.heldItem
        check(env, false, 'backpack window opens on right-click air', {
            held: held ? { name: held.name, mode: backpackMode(held), matches: matchesBot(env.item, held) } : null,
            quickBar: env.bot.quickBarSlot, openWindow: state.openWindow, cooldowns: state.cooldowns, inventory: state.inventory,
            power: state.power, adaptations: state.adaptations, sneaking: Boolean(env.bot.entity.crouching),
        })
    }
    await ticks(env, 4)
    return env.bot.currentWindow
}

/** Stone loose in the inventory, on the cursor, and shown inside the open backpack window. */
async function stoneCount(env) {
    const state = await probe(env)
    const isStone = entry => String(entry?.id).replace(/^minecraft:/, '') === 'stone' && !entry.custom
    const loose = state.inventory.filter(isStone).reduce((total, entry) => total + entry.count, 0)
    const cursor = isStone(state.cursor) ? state.cursor.count : 0
    const window = env.bot.currentWindow
    let inside = 0
    if (window) for (let slot = 0; slot < window.inventoryStart; slot++) if (window.slots[slot]?.name === 'stone') inside += window.slots[slot].count
    return { loose, cursor, inside, total: loose + cursor + inside, openWindow: state.openWindow ?? null }
}

async function depositStone(env, window) {
    const from = window.slots.findIndex((item, slot) => slot >= window.inventoryStart && item?.name === 'stone')
    check(env, from >= 0, 'stone visible in the backpack window inventory half', { slots: window.slots.map(item => item?.name ?? null).filter(Boolean) })
    await shiftClick(env, from)
    await ticks(env, 4)
}

async function backpackLifecycleReady(env) {
    await buildArena(env)
    await giveInMode(env)
    await giveVanilla(env, 'stone', 16)
    await selectItemInHotbar(env, 0)
}

// ---- anvil ------------------------------------------------------------------------------------------------------------

async function setAnvilName(env, name) {
    env.bot._client.write('name_item', { name })
    await ticks(env, 5)
}

/**
 * The custom item gets no anvil result alone renamed, nor as either input beside a vanilla twin. Control: the plain vanilla twin of
 * the same material, renamed alone in the same anvil, gets a result.
 */
export async function guardAnvil(env) {
    await buildArena(env)
    await giveInMode(env)
    await selectItemInHotbar(env, 0)
    await giveVanilla(env, env.item.material, 1)
    await env.context.waitUntil(() => env.bot.inventory.items().some(item => item.name === env.item.material && !matchesBot(env.item, item)), { label: `plain ${env.item.material} arrives`, timeoutMs: 5000 })
    await op(env, `/xp set ${env.name} 30 levels`, /Set .* experience|Set experience/)
    const anvil = await setBlock(env, 2, 0, 0, 'minecraft:anvil')
    const window = await openBlockWindow(env, anvil, /anvil/)
    const before = await snapshot(env)
    const plainSlot = () => window.slots.findIndex((item, slot) => slot >= window.inventoryStart && item?.name === env.item.material && !matchesBot(env.item, item))
    const clearInputs = async () => { for (const slot of [0, 1]) if (window.slots[slot]) await shiftClick(env, slot) }
    const resultOf = () => window.slots[2] ? `${window.slots[2].name}x${window.slots[2].count}` : null

    await moveToSlot(env, plainSlot(), 0)
    await setAnvilName(env, 'proof name')
    await ticks(env, 8)
    const plainRename = resultOf()
    record(env, `anvil plain ${env.item.material} renamed alone`, { result: plainRename, cost: window.levelCost })
    await clearInputs()

    const layouts = [
        ['custom alone, renamed', [[() => windowSlotOfItem(env, window), 0]], 'proof name'],
        ['custom in first input with a vanilla twin in the second', [[() => windowSlotOfItem(env, window), 0], [plainSlot, 1]], null],
        ['vanilla in first input with the custom item in the second', [[plainSlot, 0], [() => windowSlotOfItem(env, window), 1]], null],
    ]
    const results = {}
    for (const [label, moves, rename] of layouts) {
        for (const [from, to] of moves) {
            const slot = from()
            if (slot >= 0) await moveToSlot(env, slot, to)
        }
        if (rename) await setAnvilName(env, rename)
        await ticks(env, 8)
        results[label] = resultOf()
        record(env, `anvil ${label}`, { inputs: [0, 1].map(slot => window.slots[slot]?.name ?? null), result: results[label], cost: window.levelCost })
        await clearInputs()
    }
    const customRename = results['custom alone, renamed']
    recordControl(env, {
        measure: 'anvil rename result offered',
        positive: plainRename === null ? 'none' : 'offered', negative: customRename === null ? 'none' : 'offered',
        positiveDetail: { item: `minecraft:${env.item.material} (plain)`, renameResult: plainRename },
        negativeDetail: { item: env.item.id, renameResult: customRename },
    })
    check(env, plainRename !== null, 'the plain vanilla twin gets an anvil rename result', { result: plainRename })
    for (const [label, result] of Object.entries(results)) check(env, result === null, `anvil ${label}: no result offered`, { result })
    await settle(env)
    const after = await snapshot(env)
    checkConserved(env, 'anvil attempts keep the item', before, after)
    await twoViewerDupe(env)
}

// ---- two viewers --------------------------------------------------------------------------------------------------------

/** Copies of the item across both players (inventory and cursor), the chest and the ground nearby. */
async function copies(env, other, chest) {
    const mine = countProbe(env.item, await probe(env))
    const theirs = countProbe(env.item, await probe(env, other.username))
    const inChest = countSnbt(env.item, await dataGetBlock(env, chest, 'Items'))
    const ground = countGround(env)
    return { actor: mine.inventory + mine.cursor, other: theirs.inventory + theirs.cursor, chest: inChest, ground, total: mine.inventory + mine.cursor + theirs.inventory + theirs.cursor + inChest + ground }
}

/** The actor shift-clicks one copy into the chest; then the given viewers all shift-click chest slot 0 at the same moment. */
async function takeRound(env, other, chest, { viewers }) {
    const window = await openBlockWindow(env, chest, /generic_9x3|chest/)
    const source = windowSlotOfItem(env, window)
    check(env, source >= 0, `${viewers} viewer round: the item is in the actor's half of the chest window`, { slots: window.slots.map(item => item?.name ?? null).filter(Boolean) })
    await shiftClick(env, source)
    await ticks(env, 10)
    const stored = countSnbt(env.item, await dataGetBlock(env, chest, 'Items'))
    check(env, stored > 0, `${viewers} viewer round: the actor stored the item in the chest`, { stored })
    if (viewers === 2) {
        const target = other.blockAt(other.entity.position.clone().set(chest.x, chest.y, chest.z))
        await other.lookAt(target.position.offset(0.5, 0.5, 0.5), true)
        await other.activateBlock(target)
        await env.context.waitUntil(() => other.currentWindow, { label: 'second viewer window opens', timeoutMs: 5000 })
        await ticks(env, 6)
    }
    const before = await copies(env, other, chest)
    await Promise.all([
        env.bot.clickWindow(0, 0, 1).catch(() => {}),
        ...(viewers === 2 ? [other.clickWindow(0, 0, 1).catch(() => {})] : []),
    ])
    await ticks(env, 10)
    await closeWindow(env)
    if (other.currentWindow) other.closeWindow(other.currentWindow)
    await ticks(env, 10)
    const after = await copies(env, other, chest)
    record(env, `${viewers} viewer${viewers === 2 ? 's' : ''} took chest slot 0`, { before, after })
    return { viewers, before: before.total, after: after.total, where: after }
}

/**
 * Two players with the same chest open take the same stored copy at once; the item must still exist exactly once. Control: the
 * same take by one viewer, measured in the same session. Recorded as a step so the case keeps its own negative control.
 */
async function twoViewerDupe(env) {
    const other = env.opponent?.bot
    if (!other) block(env, 'the run has no opponent actor for the two-viewer check')
    await settle(env)
    if (botItems(env).length === 0) await giveInMode(env)
    const chest = await setBlock(env, 3, 0, 2, 'minecraft:chest')
    await untilBlock(env, chest, 'chest')
    await op(env, `/tp ${other.username} ${env.origin.x + 3.5} ${env.origin.y} ${env.origin.z + 4.5}`, /Teleported/)
    await ticks(env, 10)
    const one = await takeRound(env, other, chest, { viewers: 1 })
    if (one.where.other > 0) await op(env, `/clear ${other.username}`, /Removed|No items/)
    if (one.where.chest > 0 || botItems(env).length === 0) await giveInMode(env)
    const two = await takeRound(env, other, chest, { viewers: 2 })
    const control = { ran: true, positive: { viewers: 1, before: one.before, after: one.after }, negative: { viewers: 2, before: two.before, after: two.after } }
    control.differs = control.positive.after - control.positive.before !== control.negative.after - control.negative.before
    env.notes.twoViewerControl = control
    record(env, 'two-viewer control (copies before and after, one viewer versus two)', control)
    check(env, one.after === one.before, 'one viewer taking the stored copy keeps the copy count', one)
    check(env, two.after === two.before, 'two viewers taking the same stored copy at once keep the copy count (no dupe, no loss)', two)
    await op(env, `/clear ${other.username}`, /Removed|No items/)
}

// ---- backpack death ---------------------------------------------------------------------------------------------------

/** Dies with the backpack window open (stone deposited or not), walks onto the drops, reopens the recovered backpack. */
async function deathRound(env, { deposit }) {
    const window = await openBackpack(env)
    if (deposit) await depositStone(env, window)
    const atDeath = await stoneCount(env)
    await op(env, `/kill ${env.name}`, /Killed|Applied/)
    await env.context.waitUntil(() => env.bot.isAlive === false || (env.bot.health ?? 20) <= 0, { label: 'actor dies', timeoutMs: 5000 }).catch(() => {})
    await env.context.waitUntil(() => env.bot.isAlive && env.bot.entity, { label: 'actor respawns', timeoutMs: 15000 })
    await ticks(env, 20)
    // Death drops scatter: walk onto each drop and end on the backpack's own (its pickup delay runs out there), not just the nearest.
    const drops = () => Object.values(env.bot.entities).filter(entity => entity.name === 'item' && entity.position.distanceTo(env.bot.entity.position) <= 64)
    const packDrop = drops().find(entity => matchesBot(env.item, entity.getDroppedItem?.()))
    const afterDeath = await stoneCount(env)
    record(env, `died with the window open (${deposit ? 'stone deposited' : 'stone loose'})`, { atDeath, afterDeath, dropSeen: drops().length, backpackDropSeen: Boolean(packDrop) })
    for (const drop of [...drops().filter(entity => entity !== packDrop), packDrop].filter(Boolean)) {
        await op(env, `/tp ${env.name} ${drop.position.x} ${drop.position.y} ${drop.position.z}`, /Teleported/)
        await ticks(env, 10)
    }
    await ticks(env, 40)
    check(env, botItems(env).length === 1, 'the backpack is recovered from the death drops', { carried: botItems(env).length })
    await openBackpack(env)
    const recovered = await stoneCount(env)
    await closeWindow(env)
    record(env, `recovered backpack (${deposit ? 'stone deposited' : 'stone loose'})`, { recovered })
    return { storedAtDeath: atDeath.inside, recoveredInside: recovered.inside, stoneTotal: recovered.total }
}

/**
 * Contents put in through the open window are inside the stack that drops on death. Control: the same death with the stone left
 * loose; the recovered backpack then holds none.
 */
export async function bpDeath(env) {
    await backpackLifecycleReady(env)
    await op(env, '/gamerule keepInventory false', /./)
    const negative = await deathRound(env, { deposit: false })
    const positive = await deathRound(env, { deposit: true })
    recordControl(env, { measure: 'stone inside the backpack recovered after death', positive: positive.recoveredInside, negative: negative.recoveredInside,
        positiveDetail: positive, negativeDetail: negative })
    check(env, positive.storedAtDeath > 0, 'stone stored before death', positive)
    check(env, positive.recoveredInside === positive.storedAtDeath, 'contents were persisted into the stack before the drop', positive)
    check(env, negative.stoneTotal === 16 && positive.stoneTotal === 16, 'no stone lost or duplicated across both deaths', { negative, positive })
}

// ---- backpack logout --------------------------------------------------------------------------------------------------

async function logoutRound(env, { deposit }) {
    const window = await openBackpack(env)
    if (deposit) await depositStone(env, window)
    const atQuit = await stoneCount(env)
    await relog(env)
    const rejoined = await stoneCount(env)
    await openBackpack(env)
    const reopened = await stoneCount(env)
    await closeWindow(env)
    record(env, `quit with the window open (${deposit ? 'stone deposited' : 'stone loose'})`, { atQuit, rejoined, reopened })
    return { storedAtQuit: atQuit.inside, windowAfterRejoin: rejoined.openWindow, reopenedInside: reopened.inside, stoneTotal: reopened.total }
}

/**
 * Quitting with the window open closes it and keeps what went in. Control: the same quit with the stone left loose; the backpack
 * then holds none after the rejoin.
 */
export async function bpLogout(env) {
    await backpackLifecycleReady(env)
    const negative = await logoutRound(env, { deposit: false })
    const positive = await logoutRound(env, { deposit: true })
    recordControl(env, { measure: 'stone inside the backpack reopened after the rejoin', positive: positive.reopenedInside, negative: negative.reopenedInside,
        positiveDetail: positive, negativeDetail: negative })
    check(env, positive.storedAtQuit > 0, 'stone stored before the quit', positive)
    check(env, positive.windowAfterRejoin === null, 'no backpack window is open after the rejoin', positive)
    check(env, positive.reopenedInside === positive.storedAtQuit, 'contents survived the relog', positive)
    check(env, negative.stoneTotal === 16 && positive.stoneTotal === 16, 'no stone lost or duplicated across both relogs', { negative, positive })
}
