import { readFileSync, readdirSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'
import {
    at, blockAtPosition, botItemSig, botItemState, buildArena, leafStrings, check, checkConserved, click, closeWindow, countBotInventory, countGround,
    countProbe, dragAcross, fill, matchesProbe, dropHeld, equipOffhand, giveItem, giveVanilla, interactionOf, leftClickAir, leftClickBlock, matchesBot,
    moveToSlot, numberKey, offhandSwap, op, openBlockWindow, probe, qaCall, record, rightClickAir, rightClickBlock,
    rightClickEntity, selectItemInHotbar, setBlock, shiftClick, snapshot, summon, swapHands, ticks, untilBlock, untilEntity,
    windowSlotOfItem, withSneak, settle, giveRaw, recordControl, setupPhase, finishSetup, nearestEntity, uuidInts,
} from './ledger-item-actions.mjs'
import { guardConsume, guardCraftIngredient, guardPlace, placeCells, toolOffhand, twoViewers, qaSetup } from './ledger-item-families.mjs'
import cases from './ledger-item-cases.json' with { type: 'json' }

const here = dirname(fileURLToPath(import.meta.url))
const posKey = position => `${position.x} ${position.y} ${position.z}`

// ---------------------------------------------------------------------------------------------------------------------
// Owner adaptation resolution (pure given the three JSON inputs)
// ---------------------------------------------------------------------------------------------------------------------

const classOf = source => String(source ?? '').split(':')[0].split('/').pop().replace(/\.java$/, '')

/** Adaptation and upgrade ids whose level must be set for the item's designed effect to run. */
export function ownerIds(itemMeta, interaction, matrix, upgrades) {
    if (!itemMeta) return []
    const classes = new Set()
    const pool = interaction ? itemMeta.interactions.filter(entry => entry.id === interaction) : itemMeta.interactions
    for (const entry of (pool.length ? pool : itemMeta.interactions)) classes.add(classOf(entry.source))
    const ids = new Set()
    for (const cls of classes) {
        const adaptation = matrix.adaptations.find(entry => entry.class === cls)
        if (adaptation) ids.add(adaptation.name)
        const upgrade = upgrades.find(entry => entry.class === cls)
        if (upgrade) ids.add(upgrade.name)
    }
    const named = String(itemMeta.obtain ?? '').match(/(?:Upgrade|Signature) ([A-Za-z' ]+?) \(/)
    if (named) {
        const cls = named[1].replace(/[' ]/g, '')
        const upgrade = upgrades.find(entry => entry.class === cls)
        if (upgrade) ids.add(upgrade.name)
    }
    const plain = String(itemMeta.obtain ?? '').match(/^([A-Z][a-z]+) > ([A-Za-z' ]+?) lvl/)
    if (plain) {
        const cls = plain[1] + plain[2].replace(/[' ]/g, '')
        const adaptation = matrix.adaptations.find(entry => entry.class === cls || entry.class === `${plain[1]}${plain[2].replace(/[' ]/g, '')}s`)
        if (adaptation) ids.add(adaptation.name)
    }
    return [...ids]
}

let cache
export function loadReference(project) {
    if (cache) return cache
    const matrix = JSON.parse(readFileSync(join(here, 'adaptation-matrix.json'), 'utf8'))
    const upgrades = readdirSync(join(here, 'upgrades')).filter(name => name.endsWith('.json')).flatMap(name => JSON.parse(readFileSync(join(here, 'upgrades', name), 'utf8')).upgrades)
    const itemsPath = process.env.ADAPT_PROOF_ITEMS ?? join(project, 'build/proof/items.json')
    cache = { matrix, upgrades, items: JSON.parse(readFileSync(itemsPath, 'utf8')).items }
    return cache
}

export async function learnOwner(env, level = 5, interaction = interactionOf(env.entry.id)) {
    const reference = loadReference(env.ctx.project)
    const meta = reference.items.find(item => item.id === env.entry.item)
    const ids = ownerIds(meta, interaction, reference.matrix, reference.upgrades)
    env.notes.owners = ids
    const needed = Number(String(meta?.obtain ?? '').match(/lvl ?(\d)/)?.[1] ?? 1)
    const replies = []
    const upgradeIds = ids.filter(id => reference.upgrades.some(entry => entry.name === id))
    if (upgradeIds.length > 0) {
        // An upgrade is holdable only while its skill is mutated, and originals only while it is not.
        const lead = upgradeIds[0].split(':')[1].split('/')[0]
        const partner = lead === 'enchanting' ? 'swords' : 'enchanting'
        for (const skill of [lead, partner]) {
            await qaSetup(env, 'skill', skill, 30)
            await qaSetup(env, 'knowledge', skill, 500)
        }
        await qaSetup(env, 'power', 40)
        replies.push({ id: `mutation ${lead}+${partner}`, reply: await qaSetup(env, 'mutate', lead, partner) })
        for (const id of upgradeIds) replies.push({ id, reply: await qaSetup(env, 'learn', id, needed) })
    } else {
        for (const id of ids) replies.push({ id, reply: await qaSetup(env, 'learn', id, level) })
    }
    record(env, 'learned owner adaptations', { learned: replies.map(entry => ({ id: entry.id, ok: entry.reply?.ok, result: entry.reply?.result, level: entry.reply?.level, max: entry.reply?.maxLevel })) })
    return ids
}

// ---------------------------------------------------------------------------------------------------------------------
// Shared bespoke helpers
// ---------------------------------------------------------------------------------------------------------------------

export async function prep(env, { learn = true, amount = 1, variant, offhand = false, hotbar = 0, skills = [], setup = null } = {}) {
    await setupPhase(env, async () => {
        await buildArena(env)
        for (const skill of skills) await qaSetup(env, 'skill', skill, 30)
        if (learn) await learnOwner(env)
        await giveItem(env, amount, variant)
        await selectItemInHotbar(env, hotbar)
        if (offhand) await equipOffhand(env)
        if (setup) await setup()
    })
    await finishSetup(env)
}

export const heldSig = env => botItemState(env.bot.heldItem)
/**
 * Faces the open sky. A use or swing packet the server ray-traces onto a block in reach (the chest, lever or crafting table the
 * case clicked last) becomes a click on that block, never an air click.
 */
export async function lookUp(env) {
    await env.bot.look(env.bot.entity.yaw, Math.PI / 2, true)
    await ticks(env, 2)
}
/** A potion a dose can be drawn from: plain water or uncraftable bottles never load into a bandolier. */
const BREWED_POTION = 'potion[potion_contents={potion:"minecraft:swiftness"}]'
const loosePotions = env => env.bot.inventory.items().filter(item => item.name === 'potion').reduce((total, item) => total + item.count, 0)

/**
 * Loads a Swiftness dose into every given bandolier with the owner's right-click, so the craft guard sees loaded ones. The
 * vanilla stand-in run has no bandolier to load.
 */
async function loadBandoliers(env) {
    if (env.twin === 'vanilla') return
    await learnOwner(env, 5, 'band_right')
    const bandoliers = env.bot.inventory.items().filter(item => matchesBot(env.item, item))
    for (const bandolier of bandoliers) {
        await giveRaw(env, BREWED_POTION, 1)
        await env.bot.equip(bandolier, 'hand')
        await ticks(env, 4)
        await rightClickAir(env)
        await ticks(env, 6)
    }
    check(env, bandoliers.length > 0 && loosePotions(env) === 0, 'every bandolier loaded a potion before the craft', { bandoliers: bandoliers.length, loosePotions: loosePotions(env) })
    env.item.sig = botItemSig(env.bot.heldItem)
    await selectItemInHotbar(env, 0)
}
export const sum = (state, field) => Object.values(state.skills ?? {}).reduce((total, skill) => total + (skill[field] ?? 0), 0)

/** Run an action and report what changed: counts per location, held item identity, spawned entities, action bar, probe. */
export async function observe(env, action, { settleTicks = 6 } = {}) {
    const before = await snapshot(env)
    const probeBefore = await probe(env)
    const sigBefore = heldSig(env)
    const spawned = env.spawned.length
    const bars = env.actionBar.length
    await action()
    await ticks(env, settleTicks)
    const after = await snapshot(env)
    const probeAfter = await probe(env)
    return {
        before, after, probeBefore, probeAfter, sigBefore, sigAfter: heldSig(env),
        spawned: env.spawned.slice(spawned), bars: env.actionBar.slice(bars),
    }
}

export function consumed(env, result, amount, label) {
    checkConserved(env, label, result.before, result.after, { expectedDelta: -amount })
}

export function untouched(env, result, label) {
    checkConserved(env, label, result.before, result.after)
}

export const entitySpawned = (result, pattern) => result.spawned.some(entry => pattern.test(String(entry.type)))

/** Tools in the omni stack in the inventory (the shown one plus every stored part), or null when no omni stack is there. */
function omniTools(env) {
    const leaves = item => leafStrings(item?.components ?? item?.nbt ?? null)
    const stack = env.bot.inventory.items().find(item => leaves(item).includes('adapt:omnitool'))
    const raw = stack ? leaves(stack).find(text => text.startsWith('{"rawItems"')) : null
    try { return raw ? 1 + JSON.parse(raw).rawItems.length : null } catch { return null }
}

/** The tool an item shows: its item_model component when set, otherwise its material. */
function shownTool(item) {
    if (!item) return null
    const components = item.components ?? item.nbt?.value?.components?.value
    const model = Array.isArray(components) ? components.find(component => component.type === 'item_model')?.data : components?.item_model ?? components?.['minecraft:item_model']
    const id = model === undefined || model === null ? item.name : typeof model === 'string' ? model : String(model.value ?? model.id ?? JSON.stringify(model))
    return id.replace(/^minecraft:/, '')
}

export async function blockPlace(env, target, hand = 0, face = 1) {
    env.bot._client.write('block_place', { hand, location: target.position, direction: face, cursorX: 0.5, cursorY: 1, cursorZ: 0.5, insideBlock: false, sequence: 0, worldBorderHit: false })
    await ticks(env, 3)
}

export async function useOn(env, { hand = 'main', on = 'air', sneak = false, entity = null } = {}) {
    if (hand === 'off') await equipOffhand(env)
    else if (!matchesBot(env.item, env.bot.heldItem)) await selectItemInHotbar(env, 0)
    const offhand = hand === 'off'
    await withSneak(env, sneak, async () => {
        if (on === 'air') await rightClickAir(env, { offhand })
        else if (on === 'entity') await rightClickEntity(env, entity, { offhand })
        else {
            const target = blockAtPosition(env, at(env, 3, -1, 0))
            await env.bot.lookAt(target.position.offset(0.5, 1, 0.5), true)
            if (offhand) await blockPlace(env, target, 1)
            else await env.bot.activateBlock(target)
            await ticks(env, 3)
        }
    })
}

// ---------------------------------------------------------------------------------------------------------------------
// Backpacks
// ---------------------------------------------------------------------------------------------------------------------

async function backpackReady(env, { variant = env.item.variant, learn = true, amount = 1, hotbar = 0 } = {}) {
    await setupPhase(env, async () => {
        await buildArena(env)
        if (variant) env.item.mode = variant
        env.notes.keepUnlearned = !learn
        await qaSetup(env, 'skill', 'crafting', 30)
        if (learn) await qaSetup(env, 'learn', 'adapt:crafting/backpacks', 3)
        await giveItem(env, amount)
        await selectItemInHotbar(env, hotbar)
        // A mode toggle leaves the bot facing the crafting table; an air click must not trace onto it.
        await lookUp(env)
    })
    await finishSetup(env)
}

/** Opens the carried backpack by a right-click into the air with it in the main hand (a case may have selected another stack). */
async function openBackpack(env) {
    if (!matchesBot(env.item, env.bot.heldItem)) {
        const hotbar = [0, 1, 2, 3, 4, 5, 6, 7, 8].find(index => matchesBot(env.item, env.bot.inventory.slots[36 + index]))
        if (hotbar === undefined) await selectItemInHotbar(env, 0)
        else { env.bot.setQuickBarSlot(hotbar); await ticks(env, 3) }
    }
    await lookUp(env)
    await rightClickAir(env, { hold: 2 })
    const opened = await env.context.waitUntil(() => env.bot.currentWindow, { label: 'backpack window opens', timeoutMs: 5000 }).then(() => true, () => false)
    // An assertion, not a throw: the unlearned control of a backpack case fails here, and that is its measured difference.
    check(env, opened, 'backpack window opens on right-click air', { held: env.bot.heldItem?.name ?? null, quickBar: env.bot.quickBarSlot })
    await ticks(env, 4)
    return env.bot.currentWindow
}

/**
 * A left-button spread drag over `slots` with the stack picked from `from`. mineflayer's clickWindow cannot send mode 5
 * (prismarine-windows dragClick is unimplemented), so the start, add-slot and end packets go out raw; a stale stateId only makes
 * the server resend the window after each packet.
 */
async function rawDrag(env, from, slots) {
    const window = env.bot.currentWindow
    await click(env, from, 0, 0)
    const carried = window.selectedItem
    const toNotch = item => carried?.constructor?.toNotch ? carried.constructor.toNotch(item) : undefined
    const send = (slot, mouseButton) => env.bot._client.write('window_click', { windowId: window.id, stateId: -1, slot, mouseButton, mode: 5, changedSlots: [], cursorItem: toNotch(carried) })
    send(-999, 0)
    await ticks(env, 2)
    for (const slot of slots) { send(slot, 1); await ticks(env, 2) }
    send(-999, 2)
    await ticks(env, 6)
    record(env, 'raw spread drag sent', { from, slots, carried: carried ? `${carried.name}x${carried.count}` : null })
    if (window.selectedItem) await click(env, from, 0, 0)
}

async function opens(env, label, action) {
    const result = await observe(env, async () => { await action(); await ticks(env, 6) })
    return { result, opened: Boolean(env.bot.currentWindow), openWindow: result.probeAfter.openWindow }
}

async function stoneCount(env) {
    const state = await probe(env)
    const loose = state.inventory.filter(entry => String(entry.id).replace(/^minecraft:/, '') === 'stone' && !entry.custom).reduce((total, entry) => total + entry.count, 0)
    const cursor = state.cursor && String(state.cursor.id).replace(/^minecraft:/, '') === 'stone' ? state.cursor.count : 0
    const window = env.bot.currentWindow
    let inside = 0
    if (window) for (let slot = 0; slot < window.inventoryStart; slot++) if (window.slots[slot]?.name === 'stone') inside += window.slots[slot].count
    return { loose, cursor, inside, total: loose + cursor + inside }
}

export const BACKPACKS = {
    async bp_open_main(env) {
        await backpackReady(env)
        const { opened, openWindow } = await opens(env, 'air', () => rightClickAir(env, { hold: 2 }))
        check(env, opened && openWindow, 'right-click air opens the backpack window', { openWindow })
        await closeWindow(env)
        await ticks(env, 25)
        const onBlock = await opens(env, 'block', () => useOn(env, { on: 'block' }))
        check(env, onBlock.opened, 'right-click a block opens the backpack window as well', { openWindow: onBlock.openWindow })
        check(env, countBotInventory(env) === 1, 'the backpack stays in the inventory', { count: countBotInventory(env) })
        await closeWindow(env)
        await twoViewers(env)
    },
    async bp_sneak(env) {
        await backpackReady(env)
        const { opened } = await opens(env, 'sneak', () => useOn(env, { sneak: true }))
        check(env, !opened, 'sneak + right-click opens nothing')
        check(env, countBotInventory(env) === 1, 'backpack untouched')
    },
    async bp_unlearned(env) {
        await backpackReady(env, { learn: false })
        const { opened } = await opens(env, 'unlearned', () => useOn(env))
        check(env, !opened, 'a player without Backpacks opens nothing')
        check(env, countBotInventory(env) === 1, 'backpack untouched')
    },
    async bp_offhand(env) {
        await backpackReady(env)
        await equipOffhand(env)
        const { opened } = await opens(env, 'offhand', () => useOn(env, { hand: 'off' }))
        check(env, !opened, 'off-hand right-click is denied')
        check(env, countBotInventory(env) === 1, 'backpack untouched')
    },
    async bp_masterwork_empty_hand(env) {
        // The control unlearns Backpacks and turns the masterwork off again (unlearnOwners reads notes.masterworks).
        env.notes.masterworks = ['crafting']
        let reply
        await setupPhase(env, async () => {
            await backpackReady(env, { hotbar: 1 })
            reply = await qaSetup(env, 'masterwork', 'crafting', 'on')
            record(env, 'masterwork on', { reply })
            env.bot.setQuickBarSlot(5)
            await ticks(env, 4)
            check(env, !env.bot.heldItem, 'the selected hotbar slot is empty', { held: env.bot.heldItem?.name ?? null })
        })
        await finishSetup(env)
        try {
            // An empty hand sends no use packet into the air (the server fires nothing), so the click lands on a plain stone
            // block, which does nothing by itself and leaves the click to the masterwork.
            const { opened, openWindow } = await opens(env, 'empty hand', () => rightClickBlock(env, at(env, 3, -1, 0)))
            check(env, opened, 'empty-hand right-click opens the backpack carried on the hotbar', { reply, openWindow })
            await closeWindow(env)
        } finally {
            await qaCall(env, 'masterwork', 'crafting', 'off').catch(() => {})
        }
    },
    async bp_vanilla_bundling(env) {
        await backpackReady(env)
        await giveVanilla(env, 'apple', 5)
        await closeWindow(env)
        const window = env.bot.inventory
        const apple = window.slots.findIndex(item => item?.name === 'apple')
        const pack = window.slots.findIndex(item => item && matchesBot(env.item, item))
        const sigBefore = botItemState(window.slots[pack])
        await click(env, apple, 0, 0)
        await click(env, pack, 0, 0)
        const afterDrop = await probe(env)
        const apples = afterDrop.inventory.filter(entry => entry.id === 'minecraft:apple' || entry.id === 'apple').reduce((total, entry) => total + entry.count, 0) + (afterDrop.cursor?.id?.endsWith('apple') ? afterDrop.cursor.count : 0)
        check(env, apples === 5, 'apples all still in inventory or cursor, none bundled', { apples })
        check(env, botItemState(env.bot.inventory.slots[pack]) === sigBefore, 'backpack stack unchanged after a stack was clicked onto it')
        await click(env, apple, 0, 0)
        await click(env, pack, 1, 0)
        const finalState = await probe(env)
        check(env, countProbe(env.item, finalState).inventory === 1, 'one backpack left')
    },
    async bp_slots_mode_click(env) { return slotsDeposit(env, 'click') },
    async bp_slots_mode_drag(env) {
        await backpackReady(env, { variant: 'slots' })
        await giveVanilla(env, 'stone', 64)
        const window = await openBackpack(env)
        const before = await stoneCount(env)
        const from = window.slots.findIndex((item, slot) => slot >= window.inventoryStart && item?.name === 'stone')
        await rawDrag(env, from, [0, 1, 2, 3])
        const after = await stoneCount(env)
        check(env, after.inside > 0, 'slots mode accepts a drag across the window', { stoneBefore: before, stoneAfter: after })
        check(env, after.total === before.total, 'stone conserved by the drag', { stoneBefore: before, stoneAfter: after })
        await closeWindow(env)
        await ticks(env, 6)
        await openBackpack(env)
        check(env, (await stoneCount(env)).inside === after.inside, 'drag deposit persisted across close and reopen')
        await closeWindow(env)
        await ticks(env, 25)
        // The bundle half needs a lone empty backpack to toggle: the stocked one goes, its stone stays loose.
        await op(env, `/clear ${env.name} minecraft:bundle`, /Removed|No items/)
        await giveVanilla(env, 'stone', 64)
        env.item.mode = 'bundle'
        await giveItem(env, 1)
        await selectItemInHotbar(env, 0)
        const window2 = await openBackpack(env)
        const inside = await stoneCount(env)
        const start = window2.slots.findIndex((item, slot) => slot >= window2.inventoryStart && item?.name === 'stone')
        await rawDrag(env, start, [0, 1, 2])
        const bundled = await stoneCount(env)
        // Same spread drag, same session, in bundle mode, where the drag is cancelled: the window gains no stone.
        recordControl(env, { measure: 'stone a spread drag moved into the backpack window', positive: after.inside - before.inside, negative: bundled.inside - inside.inside,
            positiveDetail: { mode: 'slots', before, after }, negativeDetail: { mode: 'bundle', before: inside, after: bundled } })
        check(env, bundled.total === inside.total && bundled.inside === inside.inside, 'bundle mode drag moves nothing and loses nothing', { inside, bundled })
    },
    async bp_bundle_mode_click(env) {
        await backpackReady(env, { variant: 'bundle' })
        await giveVanilla(env, 'stone', 32)
        const window = await openBackpack(env)
        const start = await stoneCount(env)
        const from = window.slots.findIndex((item, slot) => slot >= window.inventoryStart && item?.name === 'stone')
        await shiftClick(env, from)
        const deposited = await stoneCount(env)
        check(env, deposited.loose < start.loose, 'shift-click deposits stone into the bundle by weight', { start, deposited })
        check(env, deposited.inside > 0, 'the window shows copies of the stored stacks', { deposited })
        await click(env, 0, 1, 0)
        const withdrawn = await stoneCount(env)
        record(env, 'empty-cursor right-click withdraws half', { before: deposited, after: withdrawn })
        await closeWindow(env)
        const closed = await stoneCount(env)
        check(env, closed.loose + closed.cursor < start.total, 'part of the stone stays stored after closing', { start, closed })
        await openBackpack(env)
        const reopened = await stoneCount(env)
        check(env, reopened.loose + reopened.inside === start.total, 'contents persisted: loose plus stored equals what was given', { start, reopened })
    },
    async bp_backing_guard(env) {
        await backpackReady(env)
        await giveVanilla(env, 'stone', 8)
        const window = await openBackpack(env)
        const slot = window.slots.findIndex((item, index) => index >= window.inventoryStart && item && matchesBot(env.item, item))
        const sig = botItemState(window.slots[slot])
        const before = await snapshot(env)
        await click(env, slot, 0, 0)
        await click(env, 0, 0, 0)
        await shiftClick(env, slot)
        await numberKey(env, slot, 1)
        await offhandSwap(env, slot)
        await dropHeld(env)
        const after = await snapshot(env)
        const found = env.bot.inventory.items().filter(item => matchesBot(env.item, item))
        check(env, found.length === 1 && found[0].count === 1 && botItemState(found[0]) === sig, 'the open backpack never moved off its slot', { count: found.length })
        checkConserved(env, 'backing-stack gestures keep the backpack', before, after)
    },
    async bp_drop_open(env) {
        await backpackReady(env)
        await openBackpack(env)
        await dropHeld(env)
        await dropHeld(env, { ctrl: true })
        await ticks(env, 8)
        const openGround = countGround(env)
        check(env, openGround === 0, 'nothing dropped on the ground', { ground: openGround })
        const state = await snapshot(env)
        check(env, state.inventory + state.cursor === 1, 'the backpack is still carried', { inventory: state.inventory, cursor: state.cursor })
        // Control: the same drop key with the window closed drops the backpack (the guard holds only while it is open).
        await closeWindow(env)
        await ticks(env, 6)
        await dropHeld(env)
        await ticks(env, 10)
        recordControl(env, { measure: 'backpacks on the ground after the drop key', positive: openGround, negative: countGround(env),
            positiveDetail: { window: 'open' }, negativeDetail: { window: 'closed' } })
    },
    async bp_swap_open(env) {
        await backpackReady(env)
        await openBackpack(env)
        await swapHands(env)
        const state = await probe(env)
        const offhand = state.inventory.find(entry => entry.slot === 40 && matchesBot2(env, entry))
        check(env, !offhand, 'swap hands did not move the open backpack to the off hand')
        check(env, countProbe(env.item, state).inventory === 1, 'backpack still present once')
        // Control: the same swap with the window closed moves the backpack to the off hand.
        await closeWindow(env)
        await ticks(env, 6)
        await swapHands(env)
        const closed = await probe(env)
        recordControl(env, { measure: 'backpack in the off hand after swap-hands', positive: Boolean(offhand),
            negative: Boolean(closed.inventory.find(entry => entry.slot === 40 && matchesBot2(env, entry))),
            positiveDetail: { window: 'open' }, negativeDetail: { window: 'closed' } })
    },
    async bp_hotbar_scroll(env) {
        await backpackReady(env)
        await openBackpack(env)
        env.bot.setQuickBarSlot(3)
        await ticks(env, 8)
        const scrolled = Boolean(env.bot.currentWindow)
        check(env, !scrolled, 'changing the held slot closes the window')
        // Control: the window reopened and left for the same ticks without a held-slot change stays open.
        await selectItemInHotbar(env, 0)
        await ticks(env, 6)
        await openBackpack(env)
        await ticks(env, 8)
        recordControl(env, { measure: 'backpack window still open eight ticks later', positive: scrolled, negative: Boolean(env.bot.currentWindow),
            positiveDetail: { heldSlotChanged: true }, negativeDetail: { heldSlotChanged: false } })
        await closeWindow(env)
    },
    async bp_craft(env) {
        await buildArena(env)
        await qaSetup(env, 'skill', 'crafting', 30)
        await giveVanilla(env, 'leather', 8)
        await giveVanilla(env, 'chest', 1)
        const table = await setBlock(env, 2, 0, 0, 'minecraft:crafting_table')
        const lay = async () => {
            const window = await openBlockWindow(env, table, /crafting/)
            const grid = ['leather', 'leather', 'leather', 'leather', 'chest', 'leather', 'leather', 'leather', 'leather']
            for (let index = 0; index < 9; index++) {
                const source = window.slots.findIndex((item, slot) => slot >= window.inventoryStart && item?.name === grid[index])
                await click(env, source, 0, 0)
                await click(env, index + 1, 1, 0)
                if (window.selectedItem) await click(env, source, 0, 0)
            }
            await ticks(env, 8)
            return window
        }
        const control = await lay()
        const unlearnedResult = control.slots[0]?.name ?? null
        check(env, !control.slots[0], 'without Backpacks the grid shows no result', { result: unlearnedResult })
        await closeWindow(env)
        await qaSetup(env, 'learn', 'adapt:crafting/backpacks', 3)
        const window = await lay()
        const learnedResult = window.slots[0]?.name ?? null
        check(env, Boolean(window.slots[0]), 'with Backpacks the grid shows a backpack result', { result: learnedResult })
        recordControl(env, { measure: 'crafting grid result (learned vs unlearned)', positive: learnedResult ?? 'none', negative: unlearnedResult ?? 'none' })
        await shiftClick(env, 0)
        await ticks(env, 6)
        const state = await probe(env)
        check(env, state.inventory.some(entry => entry.custom && /backpack/.test(entry.id)), 'a custom backpack is in the inventory', { ids: state.inventory.map(entry => entry.id) })
    },
    async bp_mode_cycle(env) {
        await backpackReady(env)
        await giveVanilla(env, 'stone', 4)
        const table = await setBlock(env, 2, 0, 0, 'minecraft:crafting_table')
        let window = await openBlockWindow(env, table, /crafting/)
        const sigBefore = botItemState(window.slots[windowSlotOfItem(env, window)])
        await moveToSlot(env, windowSlotOfItem(env, window), 1)
        await ticks(env, 8)
        const result = window.slots[0]
        check(env, Boolean(result), 'a lone empty backpack in the grid shows the other mode as a result')
        check(env, botItemState(result) !== sigBefore, 'the result differs from the input (mode toggled)', { before: sigBefore, after: botItemState(result) })
        await closeWindow(env)
        env.item.mode = 'slots'
        await giveItem(env, 1)
        await selectItemInHotbar(env, 0)
        const pack = await openBackpack(env)
        const from = pack.slots.findIndex((item, slot) => slot >= pack.inventoryStart && item?.name === 'stone')
        await shiftClick(env, from)
        await closeWindow(env)
        await ticks(env, 25)
        window = await openBlockWindow(env, table, /crafting/)
        await moveToSlot(env, windowSlotOfItem(env, window), 1)
        await ticks(env, 8)
        check(env, !window.slots[0], 'a non-empty backpack is refused as a mode-toggle ingredient', { result: window.slots[0]?.name ?? null })
    },
    async bp_as_ingredient(env) { return guardCraftIngredient(env) },
    async bp_supply_line(env) {
        await backpackReady(env, { variant: 'slots' })
        await qaSetup(env, 'learn', 'adapt:architect/supply_line', 3)
        await giveVanilla(env, 'cobblestone', 16)
        const window = await openBackpack(env)
        const from = window.slots.findIndex((item, slot) => slot >= window.inventoryStart && item?.name === 'cobblestone')
        await shiftClick(env, from)
        await closeWindow(env)
        const stored = await storedCobble(await openBackpack(env))
        await closeWindow(env)
        check(env, stored > 0, 'cobblestone is stored in the backpack', { stored })
        await giveVanilla(env, 'cobblestone', 1)
        await ticks(env, 25)
        const cobble = env.bot.inventory.items().find(item => item.name === 'cobblestone')
        await env.bot.equip(cobble, 'hand')
        const ground = blockAtPosition(env, at(env, 3, -1, 0))
        let placed = 0
        for (let dx = 0; dx < 3; dx++) {
            const base = blockAtPosition(env, at(env, 3 + dx, -1, 0))
            await env.bot.placeBlock(base, { x: 0, y: 1, z: 0 }).then(() => { placed++ }).catch(() => {})
            await ticks(env, 4)
        }
        check(env, placed === 3 && ground, 'three blocks were placed from a one-block stack', { placed })
        // A refill takes one whole matching stack out of the backpack (ArchitectSupplyLine.pullFromBackpack), not just the
        // blocks the hand ran short of: the backpack gives up what it stored and the cobblestone total is kept.
        const carried = (await probe(env)).inventory.filter(entry => String(entry.id).replace(/^minecraft:/, '') === 'cobblestone' && !entry.custom)
            .reduce((total, entry) => total + entry.count, 0)
        await openBackpack(env)
        const left = await storedCobble(env.bot.currentWindow)
        check(env, left < stored, 'Supply Line drew the missing blocks from the carried backpack', { stored, left, carried })
        check(env, left + carried === stored + 1 - placed, 'the refill kept every cobblestone (stored plus carried less the three placed)', { stored, left, carried, placed })
    },
}

async function storedCobble(window) {
    let total = 0
    for (let slot = 0; slot < window.inventoryStart; slot++) if (window.slots[slot]?.name === 'cobblestone') total += window.slots[slot].count
    return total
}

function matchesBot2(env, entry) {
    return matchesProbe(env.item, entry)
}

async function slotsDeposit(env) {
    await backpackReady(env, { variant: 'slots' })
    await giveVanilla(env, 'stone', 64)
    await giveVanilla(env, 'shulker_box', 1)
    const window = await openBackpack(env)
    const start = await stoneCount(env)
    const gestures = ['click', 'shift', 'number', 'offhand']
    for (const gesture of gestures) {
        const from = window.slots.findIndex((item, slot) => slot >= window.inventoryStart && item?.name === 'stone')
        if (from < 0) break
        if (gesture === 'click') await moveToSlot(env, from, 0)
        else if (gesture === 'shift') await shiftClick(env, from)
        else if (gesture === 'number') await numberKey(env, 5, Math.max(0, from - (window.inventoryEnd - 9)))
        else await offhandSwap(env, 6)
    }
    const after = await stoneCount(env)
    check(env, after.inside > 0, 'slots mode accepted stone by click, shift-click, number key or off-hand swap', { start, after })
    check(env, after.total === start.total, 'stone conserved across the four gestures', { start, after })
    const shulker = window.slots.findIndex((item, slot) => slot >= window.inventoryStart && item?.name === 'shulker_box')
    await shiftClick(env, shulker)
    const nested = [...Array(window.inventoryStart).keys()].some(slot => window.slots[slot]?.name === 'shulker_box')
    check(env, !nested, 'a nested container is refused (denyNestedContainers)')
    await closeWindow(env)
    await ticks(env, 6)
    await openBackpack(env)
    check(env, (await stoneCount(env)).inside === after.inside, 'deposit persisted across close and reopen')
}

// ---------------------------------------------------------------------------------------------------------------------
// Other handled interactions
// ---------------------------------------------------------------------------------------------------------------------

async function hopperPickup(env) {
    await prep(env, { learn: false, amount: 2 })
    await setBlock(env, 0, -1, 1, 'minecraft:hopper[facing=down]')
    const hopper = at(env, 0, -1, 1)
    await untilBlock(env, hopper, 'hopper')
    await op(env, `/tp ${env.name} ${hopper.x + 0.5} ${hopper.y + 3} ${hopper.z - 2.5}`, /Teleported/)
    await ticks(env, 10)
    const before = await snapshot(env)
    await env.bot.lookAt(env.bot.entity.position.offset(0, -1, 3), true)
    await dropHeld(env, { ctrl: true })
    await op(env, `/tp ${env.name} ${hopper.x + 0.5} ${hopper.y + 3} ${hopper.z - 4.5}`, /Teleported/)
    await ticks(env, 80)
    const after = await snapshot(env, { blocks: { hopper } })
    check(env, after.containers.hopper === 0, 'the hopper did not pick the item up', { hopper: after.containers.hopper })
    checkConserved(env, 'item still on the ground or in the inventory', before, after, { forbidden: ['containers.hopper'] })
}

// ---------------------------------------------------------------------------------------------------------------------
// Chronos time bottle and time bomb
// ---------------------------------------------------------------------------------------------------------------------

const TIME_BOTTLE = 'adapt:chronos/time_bottle'
const BOTTLE_DATA_KEY = 'adapt:1823321605'
const ALPHA = 'adapt:taming/upgrade/alpha'
const TIME_BOMB = 'adapt:chronos/time_bomb'

/** Seconds the held time bottle stores, read from its item data; NaN when the held item carries none. */
export const storedSeconds = env => Number(String(heldSig(env)).match(/storedSeconds[\\"]*:\s*([0-9.eE+-]+)/)?.[1] ?? NaN)

/** Applies an inline item modifier to the held stack. 26.3 keys the modifier by `type`; older servers reject that key and want `function`. */
async function modifyHeld(env, modifier, fields) {
    try {
        return await op(env, `/item modify entity ${env.name} weapon.mainhand {type:"${modifier}",${fields}}`, /Replaced|Modified|Applied/i, 2500)
    } catch {
        return op(env, `/item modify entity ${env.name} weapon.mainhand {function:"${modifier}",${fields}}`, /Replaced|Modified|Applied/i)
    }
}

/**
 * The bottle's interactions live in ChronosBottle, which names no adaptation, so the owner (Time in a Bottle) is learned here
 * and listed for the control to unlearn. `fill` stages stored seconds into the held bottle, as minutes of carrying would.
 */
export async function bottlePrep(env, { fill = 0, learn = true, setup = null } = {}) {
    await prep(env, {
        learn: false,
        setup: async () => {
            if (learn) {
                env.notes.owners = [TIME_BOTTLE]
                const reply = await qaSetup(env, 'learn', TIME_BOTTLE, 5)
                record(env, 'learned owner adaptations', { learned: [{ id: TIME_BOTTLE, ok: reply?.ok, result: reply?.result, level: reply?.level, max: reply?.maxLevel }] })
            }
            if (fill > 0) {
                const data = `{PublicBukkitValues:{"${BOTTLE_DATA_KEY}":'{"storedSeconds":${fill.toFixed(1)}}'}}`
                await modifyHeld(env, 'minecraft:set_custom_data', `tag:${data}`)
                for (let wait = 0; wait < 10 && !(storedSeconds(env) >= fill); wait++) await ticks(env, 2)
                check(env, storedSeconds(env) >= fill, 'the held bottle holds the staged time', { stored: storedSeconds(env) })
            }
            if (setup) await setup()
        },
    })
}

// ChronosTimeBomb keeps its 15 s cooldown in a map of its own: the fixture reset clears only the HUD record the probe
// reads, so a bomb thrown by the previous case still blocks the next throw while the probe shows no cooldown.
const BOMB_COOLDOWN_MS = 15000
const bombThrownAt = new Map()

/** Marks a right-click that may have thrown a Time Bomb for this player. */
export function noteBombThrow(env) {
    bombThrownAt.set(env.name, Date.now())
}

/** The Time Bomb cooldown lives in the adaptation, outlives the case that threw, and blocks the next throw until it runs out. */
export async function bombCooldownClear(env) {
    const thrownAt = bombThrownAt.get(env.name)
    const unseen = thrownAt === undefined ? 0 : thrownAt + BOMB_COOLDOWN_MS + 250 - Date.now()
    if (unseen > 0) await new Promise(resolve => setTimeout(resolve, unseen))
    const left = Number((await probe(env)).cooldowns?.[TIME_BOMB] ?? 0)
    if (left > 0) await ticks(env, left + 5)
    const after = Number((await probe(env)).cooldowns?.[TIME_BOMB] ?? 0)
    check(env, !(after > 0), 'no Time Bomb cooldown is running', { waitedTicks: left, remaining: after })
}

const metricOf = env => (env.entry.item === 'adapt:knowledge_orb' ? 'knowledge' : 'xp')

async function orbUses(env, label, { hand, on, entity }) {
    const result = await observe(env, () => useOn(env, { hand, on, entity }))
    const field = metricOf(env)
    consumed(env, result, 1, `${label}: exactly one orb consumed`)
    let latest = result.probeAfter
    for (let wait = 0; wait < 20 && sum(latest, field) <= sum(result.probeBefore, field); wait++) {
        await ticks(env, 5)
        latest = await probe(env)
    }
    check(env, sum(latest, field) > sum(result.probeBefore, field), `${label}: skill ${field} granted within 5 seconds`, { before: sum(result.probeBefore, field), after: sum(latest, field), skills: latest.skills })
    check(env, !entitySpawned(result, /snowball/), `${label}: vanilla snowball not thrown`)
}

const orbPrep = env => prep(env, { learn: false, amount: 6, variant: 'pickaxe' })

const HANDLED = {
    async portkey_offhand(env) { return toolOffhand(env) },
    async eye_offhand(env) { return toolOffhand(env) },
    async remote_place(env) { return guardPlace(env) },
    async dg_unhandled(env) { return guardPlace(env) },
    async bottle_drink(env) { return guardConsume(env) },
    async band_craft_loaded(env) { return guardCraftIngredient(env, { setup: () => loadBandoliers(env) }) },
    async remote_sneak_left_block(env) {
        await prep(env)
        const lever = await setBlock(env, 3, 0, 0, 'minecraft:lever[face=floor]')
        await untilBlock(env, lever, 'lever')
        const result = await observe(env, () => withSneak(env, true, () => leftClickBlock(env, lever)))
        check(env, result.sigAfter !== result.sigBefore, 'sneak + left-click a block links the torch to it', { before: result.sigBefore, after: result.sigAfter })
        untouched(env, result, 'torch kept')
    },
    async bottle_craft_check(env) {
        await prep(env, { amount: 1 })
        await giveVanilla(env, 'clock', 1)
        await giveVanilla(env, 'potion', 1)
        await giveVanilla(env, 'glass_bottle', 1)
        const table = await setBlock(env, 2, 0, 0, 'minecraft:crafting_table')
        const window = await openBlockWindow(env, table, /crafting/)
        const before = await snapshot(env)
        await placeCells(env, window, ['clock', 'potion', 'glass_bottle', null, null, null, null, null, null], 1)
        await ticks(env, 8)
        check(env, !window.slots[0], 'a non-Swiftness potion yields no time bottle', { result: window.slots[0]?.name ?? null })
        await settle(env)
        checkConserved(env, 'attempt keeps every item', before, await snapshot(env))
    },
    /** Positive twin of bottle_craft_check: the same grid with a Swiftness potion crafts a time bottle. */
    async bottle_craft_swiftness(env) {
        await prep(env, { amount: 1 })
        const table = await setBlock(env, 2, 0, 0, 'minecraft:crafting_table')
        const window = await openBlockWindow(env, table, /crafting/)
        await placeCells(env, window, ['clock', null, 'glass_bottle', null, null, null, null, null, null], 1)
        // The time bottle is a potion too: the swiftness bottle is the plain potion stack that is not the item under test.
        const plainPotion = (item, slot) => slot >= window.inventoryStart && item?.name === 'potion' && !matchesBot(env.item, item)
        await giveRaw(env, BREWED_POTION, 1)
        await env.context.waitUntil(() => window.slots.some(plainPotion), { label: 'swiftness potion visible in the open window', timeoutMs: 5000 })
        const potion = window.slots.findIndex(plainPotion)
        await click(env, potion, 0, 0)
        await click(env, 2, 1, 0)
        if (window.selectedItem) await click(env, potion, 0, 0)
        await ticks(env, 8)
        const bottles = async () => (await probe(env)).inventory.filter(entry => entry.id === env.item.probeId).reduce((sum, entry) => sum + entry.count, 0)
        const before = await bottles()
        await shiftClick(env, 0)
        await ticks(env, 6)
        await settle(env)
        const after = await bottles()
        check(env, after > before, 'a Swiftness potion crafts a time bottle', { before, after })
    },
    async dg_hopper(env) { return hopperPickup(env) },
    async shc_hopper(env) { return hopperPickup(env) },
    async orb_right_click(env) {
        await orbPrep(env)
        await orbUses(env, 'main hand air', { hand: 'main', on: 'air' })
        await orbUses(env, 'main hand block', { hand: 'main', on: 'block' })
        await orbUses(env, 'off hand air', { hand: 'off', on: 'air' })
        await orbUses(env, 'off hand block', { hand: 'off', on: 'block' })
    },
    async orb_right_click_entity(env) {
        await orbPrep(env)
        await summon(env, 'minecraft:cow', 3, 0, 0, '{NoAI:1b}')
        const cow = await untilEntity(env, entity => entity.name === 'cow', 'cow visible')
        await orbUses(env, 'entity', { hand: 'main', on: 'entity', entity: cow })
    },
    async orb_double_fire(env) {
        await orbPrep(env)
        const result = await observe(env, async () => { env.bot.activateItem(); env.bot.activateItem(); await ticks(env, 1); env.bot.deactivateItem() })
        consumed(env, result, 1, 'two use packets in one tick consume one orb')
    },
    async chalk_left(env) {
        await prep(env)
        const result = await observe(env, () => leftClickBlock(env, at(env, 3, -1, 0)))
        check(env, result.sigAfter !== result.sigBefore, 'left-click a block changes the wand (start point stored)', { sigBefore: result.sigBefore, sigAfter: result.sigAfter })
        untouched(env, result, 'wand kept')
    },
    async chalk_right(env) {
        await prep(env)
        await leftClickBlock(env, at(env, 3, -1, 0))
        const mid = heldSig(env)
        // The second point stays inside block reach (4.5 + 1); a click six blocks out never reaches the server.
        const result = await observe(env, () => rightClickBlock(env, at(env, 3, -1, 3)))
        check(env, result.sigAfter !== mid || sum(result.probeAfter, 'xp') > sum(result.probeBefore, 'xp'), 'right-click adds the next point (wand changes or guide XP granted)', { mid, after: result.sigAfter })
        untouched(env, result, 'wand kept')
    },
    async chalk_sneak_air(env) {
        await prep(env)
        await leftClickBlock(env, at(env, 3, -1, 0))
        const set = heldSig(env)
        const result = await observe(env, () => useOn(env, { sneak: true }))
        check(env, result.sigAfter !== set, 'sneak + air click clears the plan', { set, after: result.sigAfter })
        untouched(env, result, 'wand kept')
    },
    async chalk_level_gate(env) {
        // Without Chalk Line the LINE mode (level 1) is above the player's level: a block click stores no point on the wand.
        // The learned twin (LEARNED_TWINS) runs the same click and stores one.
        await prep(env, { learn: false })
        const result = await observe(env, () => leftClickBlock(env, at(env, 3, -1, 0)))
        check(env, result.sigAfter === result.sigBefore, 'a mode above the level stores no point on the wand', { sigBefore: result.sigBefore, sigAfter: result.sigAfter, bars: result.bars })
        untouched(env, result, 'wand kept')
    },
    async chalk_swap(env) {
        await prep(env)
        const result = await observe(env, () => swapHands(env))
        check(env, result.sigAfter !== result.sigBefore, 'swap-hands cycles the mode', { before: result.sigBefore, after: result.sigAfter })
        const off = (await probe(env)).inventory.find(entry => entry.slot === 40)
        check(env, !off, 'the swap itself was cancelled (nothing in the off hand)', { off })
        untouched(env, result, 'wand kept')
    },
    async 'chalk_legacy'(env) {
        // A pre-wand straightedge on Bukkit is a stick marked only with the retired tool key (ChalkWandItem LEGACY_TOOLS). The
        // vanilla twin (VANILLA_TWINS) gets a plain stick through giveItem and runs the same click.
        await setupPhase(env, async () => {
            // Without a clear the twin's stick lookup finds the wand the main run converted, so both read converted.
            await op(env, `/clear ${env.name}`, /Removed|No items/i)
            await buildArena(env)
            await learnOwner(env)
            if (env.twin === 'vanilla') await giveItem(env, 1)
            else {
                await giveRaw(env, 'stick[custom_data={PublicBukkitValues:{"adapt:architect_chalk_tool":"straightedge"}}]', 1)
                await env.context.waitUntil(() => env.bot.inventory.items().some(item => item.name === 'stick'), { label: 'client sees the legacy stick', timeoutMs: 5000 })
                Object.assign(env.item, { material: 'stick', sig: null })
            }
            const stick = env.bot.inventory.items().find(item => item.name === 'stick')
            if (stick.slot !== 36) await env.bot.moveSlotItem(stick.slot, 36)
            env.bot.setQuickBarSlot(0)
            await ticks(env, 4)
            record(env, 'held stick before the click', { state: heldSig(env) })
        })
        await finishSetup(env)
        await leftClickBlock(env, at(env, 3, -1, 0))
        await ticks(env, 6)
        const state = heldSig(env) ?? ''
        const converted = state.includes('architect_chalk_mode') && state.includes('"line"') && !state.includes('architect_chalk_tool')
        check(env, converted, 'a legacy straightedge became a LINE Chalk Wand in place (mode key set, legacy key gone)', { held: state })
    },
    async chalk_gestures(env) {
        await prep(env)
        const result = await observe(env, async () => { await withSneak(env, true, async () => ticks(env, 6)); await swapHands(env) })
        check(env, !(await probe(env)).inventory.some(entry => entry.slot === 40), 'swap-hand was claimed by the wand (no barter, no off-hand change)')
        untouched(env, result, 'wand kept')
    },
    async tape_click(env) {
        await prep(env, { setup: () => rightClickBlock(env, at(env, 3, -1, 0)) })
        // The second block stays inside block reach (4.5 + 1); a click six blocks out never reaches the server.
        const result = await observe(env, () => rightClickBlock(env, at(env, 3, -1, 3)))
        check(env, result.sigAfter !== result.sigBefore, 'the second click changes the tape item data (reading stored)', { sigBefore: result.sigBefore, sigAfter: result.sigAfter })
        untouched(env, result, 'tape kept')
    },
    async 'legacy_upgrade'(env) { return HANDLED.chalk_legacy(env) },
    async portkey_sneak_left_block(env) {
        await prep(env)
        const chest = await setBlock(env, 3, 0, 0, 'minecraft:chest')
        await untilBlock(env, chest, 'chest')
        const result = await observe(env, () => withSneak(env, true, () => leftClickBlock(env, chest)))
        check(env, result.sigAfter !== result.sigBefore, 'sneak + left-click on a container binds the pearl', { sigBefore: result.sigBefore, sigAfter: result.sigAfter })
        untouched(env, result, 'pearl kept')
    },
    async portkey_sneak_left_air(env) {
        let bound
        await prep(env, {
            setup: async () => {
                const chest = await setBlock(env, 3, 0, 0, 'minecraft:chest')
                await untilBlock(env, chest, 'chest')
                await withSneak(env, true, () => leftClickBlock(env, chest))
                bound = heldSig(env)
                check(env, bound?.includes('block'), 'the pearl is bound to the chest', { bound })
            },
        })
        // Still facing the chest, the swing would trace onto it (a bind, not an unbind): face the sky first.
        await lookUp(env)
        const result = await observe(env, () => withSneak(env, true, () => leftClickAir(env)))
        check(env, result.sigAfter !== bound, 'sneak + left-click air unbinds', { bound, sigAfter: result.sigAfter })
    },
    async portkey_right(env) {
        await prep(env, {
            setup: async () => {
                const chest = await setBlock(env, 3, 0, 0, 'minecraft:chest')
                await untilBlock(env, chest, 'chest')
                await withSneak(env, true, () => leftClickBlock(env, chest))
                check(env, heldSig(env)?.includes('block'), 'the pearl is bound to the chest', { bound: heldSig(env) })
            },
        })
        // Still facing the chest, the use would trace onto it and the chest click keeps it: face the sky first.
        await lookUp(env)
        const result = await observe(env, async () => { await rightClickAir(env, { hold: 2 }); await ticks(env, 6) })
        check(env, Boolean(env.bot.currentWindow), 'right-click opens the bound inventory remotely')
        check(env, !entitySpawned(result, /ender_pearl/), 'the pearl was not thrown')
        await closeWindow(env)
    },
    async eye_sneak_left(env) {
        await prep(env)
        const result = await observe(env, () => withSneak(env, true, () => leftClickBlock(env, at(env, 3, -1, 0))))
        check(env, result.sigAfter !== result.sigBefore, 'sneak + left-click a block binds the location', { sigBefore: result.sigBefore, sigAfter: result.sigAfter })
        // Still facing the block, the swing would trace onto it (a rebind): face the sky first.
        await lookUp(env)
        const unbound = await observe(env, () => withSneak(env, true, () => leftClickAir(env)))
        check(env, unbound.sigAfter !== result.sigAfter, 'sneak + left-click air unbinds', { bound: result.sigAfter, sigAfter: unbound.sigAfter })
    },
    async eye_right(env) {
        await prep(env, { amount: 2 })
        await qaSetup(env, 'skill', 'rift', 30)
        // Bound inside block reach (4.5 + 1); a block six blocks out is never clicked.
        const target = at(env, 3, -1, 0)
        await op(env, `/tp ${env.name} ${env.origin.x + 0.5} ${env.origin.y} ${env.origin.z + 0.5}`, /Teleported/)
        await withSneak(env, true, () => leftClickBlock(env, target))
        // Binding one eye of the stack of two leaves the unbound one in hand and delivers the bound one elsewhere: hold the bound one.
        const bound = env.bot.inventory.items().find(item => item.name === env.item.material && (botItemState(item) ?? '').includes('location'))
        record(env, 'bound eye after the bind', { bound: bound ? botItemState(bound) : null })
        if (bound) await env.bot.equip(bound, 'hand')
        await ticks(env, 4)
        const from = env.bot.entity.position.clone()
        await op(env, `/tp ${env.name} ${env.origin.x - 4.5} ${env.origin.y} ${env.origin.z + 0.5}`, /Teleported/)
        await lookUp(env)
        // The gate channels for RiftGate.CHANNEL_TICKS (85) before the teleport.
        const result = await observe(env, () => rightClickAir(env), { settleTicks: 110 })
        consumed(env, result, 1, 'the eye is consumed once')
        check(env, result.probeAfter.location.x > env.origin.x - 4, 'teleported toward the bound location', { before: result.probeBefore.location, after: result.probeAfter.location, from: from.toString() })
        check(env, !entitySpawned(result, /eye_of_ender/), 'vanilla eye throw cancelled')
    },
    async 'remote_right'(env) {
        let lever
        let bulb
        await prep(env, {
            setup: async () => {
                lever = await setBlock(env, 3, 0, 0, 'minecraft:lever[face=floor]')
                // The pulse holds the lever powered for 4 ticks only, which polling can miss. A copper bulb beside it
                // toggles lit on the rising edge and keeps it, so the pulse leaves a lasting mark.
                bulb = await setBlock(env, 3, 0, 1, 'minecraft:copper_bulb[lit=false,powered=false]')
                await untilBlock(env, lever, 'lever')
                await untilBlock(env, bulb, 'copper_bulb')
                await withSneak(env, true, () => leftClickBlock(env, lever))
            },
        })
        const before = blockAtPosition(env, lever).getProperties().powered
        const litBefore = blockAtPosition(env, bulb).getProperties().lit
        // Still facing the lever, the use would trace onto it and the lever keeps the click: face the sky first.
        await lookUp(env)
        await rightClickAir(env)
        let seen = before
        let lit = litBefore
        for (let wait = 0; wait < 15 && seen === before && lit === litBefore; wait++) {
            await ticks(env, 2)
            seen = blockAtPosition(env, lever).getProperties().powered
            lit = blockAtPosition(env, bulb).getProperties().lit
        }
        check(env, seen !== before || lit !== litBefore, 'right-click pulses the linked lever (powered state flipped, or the copper bulb beside it toggled)', { before, seen, litBefore, lit })
    },
    async webbomb_throw(env) {
        await prep(env, { amount: 2 })
        // The search below runs along +x: face Minecraft yaw -90 with a slight downward pitch so the bomb lands inside it.
        await env.bot.look(3 * Math.PI / 2, -0.1, true)
        await ticks(env, 2)
        const result = await observe(env, () => rightClickAir(env), { settleTicks: 60 })
        consumed(env, result, 1, 'one web bomb thrown')
        const found = []
        for (let dx = 0; dx <= 12; dx++) for (let dy = 0; dy <= 4; dy++) for (let dz = -4; dz <= 4; dz++) {
            if (blockAtPosition(env, at(env, dx, dy, dz))?.name === 'cobweb') found.push([dx, dy, dz])
        }
        check(env, found.length > 0, 'cobweb blocks were placed at the impact point', { webs: found.slice(0, 6), count: found.length })
    },
    async 'bottle_right_block'(env) {
        await bottlePrep(env, { fill: 60 })
        const furnace = await setBlock(env, 3, 0, 0, 'minecraft:furnace')
        await op(env, `/data merge block ${posKey(furnace)} {Items:[{Slot:0b,id:"minecraft:raw_iron",count:8},{Slot:1b,id:"minecraft:coal",count:8}],lit_time_remaining:400s,lit_total_time:400s,cooking_total_time:200s}`, /Modified|already/)
        const from = storedSeconds(env)
        const result = await observe(env, () => rightClickBlock(env, furnace))
        const to = storedSeconds(env)
        check(env, to < from, 'the bottle spent stored time (item data changed)', { storedFrom: from, storedTo: to })
        check(env, result.probeAfter.food === result.probeBefore.food, 'vanilla drink denied (no food change)')
    },
    async 'bottle_right_entity'(env) {
        await bottlePrep(env, { fill: 60 })
        await summon(env, 'minecraft:cow', 3, 0, 0, '{NoAI:1b,Age:-24000}')
        const cow = await untilEntity(env, entity => entity.name === 'cow', 'baby cow visible')
        const age = async () => Number((await op(env, `/data get entity @e[tag=${env.tag},limit=1] Age`, /has the following|doesn't contain/)).match(/entity data: (-?\d+)/)?.[1] ?? NaN)
        const ageFrom = await age()
        const from = storedSeconds(env)
        await rightClickEntity(env, cow)
        const ageTo = await age()
        const to = storedSeconds(env)
        // Natural ageing adds one per tick; one bottle use at level 5 adds up to 455.
        check(env, ageTo - ageFrom >= 100, 'the baby animal aged up', { ageFrom, ageTo })
        check(env, to < from, 'the bottle spent stored time on the animal', { storedFrom: from, storedTo: to })
    },
    async 'bottle_air_masterwork'(env) {
        env.notes.masterworks = ['chronos']
        await bottlePrep(env, {
            learn: false, fill: 60,
            setup: async () => {
                // Masterwork is refused (LEVEL_TOO_LOW) below the skill's masterwork level, so raise Chronos first.
                await qaSetup(env, 'skill', 'chronos', 30)
                const reply = await qaSetup(env, 'masterwork', 'chronos', 'on')
                const skill = (await probe(env)).skills?.chronos
                // A silent air click has three quiet exits (not masterworked, no stasis field, the field refusing): rule out the first here.
                check(env, skill?.masterworked === true, 'Chronos is masterworked', { reply, masterworked: skill?.masterworked ?? null })
            },
        })
        await summon(env, 'minecraft:zombie', 5, 0, 0, '{}')
        const zombie = await untilEntity(env, entity => entity.name === 'zombie', 'zombie visible')
        // Stop the Clock fires on a right-click with no block within 5; its freeze reaches 8 blocks.
        await env.bot.lookAt(zombie.position.offset(0, 1.6, 0), true)
        const from = storedSeconds(env)
        await rightClickAir(env)
        await ticks(env, 4)
        const to = storedSeconds(env)
        const start = zombie.position.clone()
        await ticks(env, 30)
        const moved = zombie.position.distanceTo(start)
        check(env, to < from && moved < 0.3, 'the clock stopped: the bottle spent stored time and the zombie stays frozen', { moved, storedFrom: from, storedTo: to })
    },
    async 'bomb_throw'(env) {
        await prep(env, { amount: 4, setup: () => bombCooldownClear(env) })
        const control = await observe(env, () => ticks(env, 1))
        const main = await observe(env, () => rightClickAir(env), { settleTicks: 20 })
        noteBombThrow(env)
        consumed(env, main, 1, 'main hand throw consumes one')
        check(env, main.spawned.some(entry => /snowball|splash|potion|area_effect|lingering/.test(entry.type)), 'a bolt entity launched', { spawned: main.spawned })
        check(env, Object.keys(main.probeAfter.cooldowns).length > Object.keys(control.probeAfter.cooldowns).length, 'cooldown started', { cooldowns: main.probeAfter.cooldowns })
        await bombCooldownClear(env)
        await selectItemInHotbar(env, 0)
        const off = await observe(env, async () => { await equipOffhand(env); await rightClickAir(env, { offhand: true }) }, { settleTicks: 20 })
        noteBombThrow(env)
        check(env, off.spawned.length > 0, 'off hand throw launches too', { spawned: off.spawned })
    },
    async snare_place(env) {
        await prep(env)
        const result = await observe(env, async () => { await withSneak(env, true, () => rightClickBlock(env, at(env, 3, -1, 0))); await rightClickBlock(env, at(env, 3, -1, 0)) })
        const placed = [...Array(5).keys()].some(dx => /tripwire|tripwire_hook/.test(blockAtPosition(env, at(env, 3 + dx, 0, 0))?.name ?? ''))
        check(env, placed || result.spawned.length > 0, 'a snare was placed above the clicked block', { spawned: result.spawned })
        check(env, countBotInventory(env) <= 1, 'snare item spent once (never duplicated)', { count: countBotInventory(env) })
    },
    async mixed_throw(env) {
        await prep(env, { learn: false, amount: 3 })
        const result = await observe(env, () => rightClickAir(env), { settleTicks: 10 })
        consumed(env, result, 1, 'one splash consumed')
        check(env, entitySpawned(result, /potion/), 'a splash potion entity launched', { spawned: result.spawned })
        const block = await observe(env, () => rightClickBlock(env, at(env, 3, -1, 0)), { settleTicks: 10 })
        consumed(env, block, 1, 'block click throws as well')
        await env.bot.look(env.bot.entity.yaw, -Math.PI / 2, true)
        const feet = await observe(env, () => rightClickAir(env), { settleTicks: 30 })
        check(env, JSON.stringify(feet.probeAfter.effects) !== JSON.stringify(feet.probeBefore.effects), 'the splash at the actor feet applied a potion effect', { before: feet.probeBefore.effects, after: feet.probeAfter.effects })
    },
    async omni_merge(env) {
        await prep(env)
        await giveVanilla(env, 'iron_axe', 1)
        const tools = omniTools(env)
        const slots = env.bot.inventory.slots
        const axe = slots.findIndex(item => item?.name === 'iron_axe')
        const omni = slots.findIndex(item => item && matchesBot(env.item, item))
        // Shift-click with the axe on the cursor onto the omni tool: the merge gesture.
        await click(env, axe, 0, 0)
        await shiftClick(env, omni)
        await ticks(env, 6)
        const state = await probe(env)
        const looseAxes = env.bot.inventory.items().filter(item => botItemSig(item) === 'iron_axe|[]').length + (state.cursor?.id === 'minecraft:iron_axe' ? state.cursor.count : 0)
        const now = omniTools(env)
        check(env, tools !== null && now === tools + 1 && looseAxes === 0, 'the axe merged into the omni tool', { looseAxes, tools: { was: tools, now } })
    },
    async omni_swap_on_mine(env) {
        await prep(env)
        await setBlock(env, 3, 0, 0, 'minecraft:oak_log')
        const result = await observe(env, async () => { await leftClickBlock(env, at(env, 3, 0, 0), 1); await ticks(env, 10) })
        const shown = shownTool(env.bot.heldItem)
        check(env, /_axe$/.test(shown ?? ''), 'mining a log shows the axe merged in the omni tool', { shown })
        untouched(env, result, 'omni tool kept')
    },
    async omni_right_click(env) {
        await prep(env, {
            setup: async () => {
                // The given omni tool holds no hoe: merge one in (omni on the cursor, shift-clicked onto the hoe) so pickaxe stays shown.
                await giveVanilla(env, 'netherite_hoe', 1)
                const slots = env.bot.inventory.slots
                const hoe = slots.findIndex(item => item?.name === 'netherite_hoe')
                await click(env, slots.findIndex(item => item && matchesBot(env.item, item)), 0, 0)
                await shiftClick(env, hoe)
                await ticks(env, 6)
                await selectItemInHotbar(env, 0)
                check(env, omniTools(env) === 5 && shownTool(env.bot.heldItem) === 'netherite_pickaxe', 'the held omni tool shows its pickaxe and holds a hoe', { tools: omniTools(env), shown: shownTool(env.bot.heldItem) })
            },
        })
        await setBlock(env, 3, -1, 0, 'minecraft:grass_block')
        const tools = omniTools(env)
        await rightClickBlock(env, at(env, 3, -1, 0))
        await ticks(env, 4)
        check(env, /_hoe$/.test(env.bot.heldItem?.name ?? ''), 'right-click on grass switched the omni tool to its hoe', { held: env.bot.heldItem?.name ?? null })
        await rightClickBlock(env, at(env, 3, -1, 0))
        await ticks(env, 4)
        check(env, blockAtPosition(env, at(env, 3, -1, 0)).name === 'farmland', 'the next right-click tilled the grass with the hoe', { block: blockAtPosition(env, at(env, 3, -1, 0)).name })
        check(env, omniTools(env) === tools, 'omni tool kept with every merged tool', { tools: { was: tools, now: omniTools(env) } })
    },
    async ma_merge(env) {
        await prep(env, { learn: true })
        await giveVanilla(env, 'netherite_chestplate', 1)
        await giveVanilla(env, 'elytra', 1)
        const merged = () => env.bot.inventory.items().filter(item => matchesBot(env.item, item)).length
        const loose = state => env.bot.inventory.items().filter(item => ['elytra|[]', 'netherite_chestplate|[]'].includes(botItemSig(item))).length
            + (/^minecraft:(elytra|netherite_chestplate)$/.test(state.cursor?.id ?? '') ? state.cursor.count : 0)
        const stacks = merged()
        const slots = env.bot.inventory.slots
        const elytra = slots.findIndex(item => botItemSig(item) === 'elytra|[]')
        const chest = slots.findIndex(item => item?.name === 'netherite_chestplate')
        // A plain elytra clicked onto a plain chestplate: the given stack is already full (two pieces at the one-level cap).
        await click(env, elytra, 0, 0)
        await click(env, chest, 0, 0)
        await ticks(env, 6)
        const left = loose(await probe(env))
        check(env, merged() === stacks + 1 && left === 0, 'the elytra merged onto the armor stack', { stacks: { was: stacks, now: merged() }, loosePieces: left })
    },
    async 'ma_split'(env) {
        await prep(env)
        const grounded = () => Object.values(env.bot.entities)
            .filter(entity => (entity.name === 'item' || entity.displayName === 'Item') && entity.position.distanceTo(env.bot.entity.position) <= 12)
            .map(entity => entity.getDroppedItem?.()).filter(stack => stack && !matchesBot(env.item, stack)).map(stack => stack.name)
        // The pieces drop at the actor's feet and are picked straight back up, so a piece counts on the ground or as a plain
        // stack gained in the inventory.
        const plainHeld = () => env.bot.inventory.items().filter(item => !matchesBot(env.item, item)).map(item => item.name)
        const heldBefore = plainHeld()
        const gained = () => plainHeld().filter((name, index, all) => all.filter(other => other === name).length > heldBefore.filter(other => other === name).length)
        const pieces = () => [...new Set([...grounded(), ...gained()])]
        const result = await observe(env, async () => {
            await withSneak(env, true, () => dropHeld(env))
            await env.context.waitUntil(() => pieces().length >= 2, { label: 'split pieces on the ground or picked up', timeoutMs: 3000 }).catch(() => {})
        })
        check(env, ['elytra', 'netherite_chestplate'].every(name => pieces().includes(name)), 'sneak + drop splits the merged armor into its elytra and chestplate', { pieces: pieces(), grounded: grounded(), gained: gained() })
        consumed(env, result, 1, 'the merged stack is gone once split (no whole copy left)')
    },
    async tc_right_entity(env) {
        await prep(env)
        await summon(env, 'minecraft:zombie', 3, 0, 0, '{NoAI:1b}')
        const zombie = await untilEntity(env, entity => entity.name === 'zombie', 'zombie visible')
        const result = await observe(env, () => rightClickEntity(env, zombie))
        check(env, result.sigAfter !== result.sigBefore && /minecraft:zombie/.test(result.sigAfter ?? ''), 'the compass item data records the creature kind', { heldBefore: result.sigBefore, heldAfter: result.sigAfter })
    },
    async tc_right(env) {
        await prep(env, {
            setup: async () => {
                // Level 1 remembers one kind, so cycling needs level 2 (three kinds).
                await qaSetup(env, 'learn', 'adapt:hunter/upgrade/apex_predator', 2)
                await summon(env, 'minecraft:zombie', 3, 0, 0, '{NoAI:1b}')
                const zombie = await untilEntity(env, entity => entity.name === 'zombie', 'zombie visible')
                await rightClickEntity(env, zombie)
                await ticks(env, 6)
                await summon(env, 'minecraft:skeleton', 3, 0, 3, '{NoAI:1b}')
                const skeleton = await untilEntity(env, entity => entity.name === 'skeleton', 'skeleton visible')
                await rightClickEntity(env, skeleton)
                await ticks(env, 6)
                const held = heldSig(env) ?? ''
                check(env, /minecraft:zombie/.test(held) && /minecraft:skeleton/.test(held), 'the compass remembers both kinds', { held })
                // a mob in the crosshair takes the click as an entity interact, so the air click needs the field empty
                for (const kind of ['zombie', 'skeleton']) await op(env, `/execute at ${env.name} run kill @e[type=minecraft:${kind},distance=..16]`, /Killed|No entity|No entities/).catch(() => {})
                await env.context.waitUntil(() => !Object.values(env.bot.entities).some(entity => ['zombie', 'skeleton'].includes(entity.name)),
                    { label: 'the summoned mobs are gone from the client', timeoutMs: 4000 }).catch(() => {})
            },
        })
        const result = await observe(env, () => rightClickAir(env))
        check(env, result.sigAfter !== result.sigBefore, 'right-click cycles the tracked kind (compass item data changed)', { heldBefore: result.sigBefore, heldAfter: result.sigAfter })
    },
    async ws_right(env) {
        await prep(env, { amount: 2 })
        await giveVanilla(env, 'iron_sword', 1)
        await selectItemInHotbar(env, 0)
        const sword = env.bot.inventory.items().find(item => item.name === 'iron_sword')
        await env.bot.equip(sword, 'off-hand')
        const result = await observe(env, () => rightClickAir(env))
        consumed(env, result, 1, 'one whetstone spent')
    },
    async ws_refuse(env) {
        await prep(env, { amount: 2 })
        const result = await observe(env, () => rightClickAir(env))
        untouched(env, result, 'no sword: whetstone kept')
        check(env, result.bars.length > 0, 'refusal message shown', { bars: result.bars })
    },
    async band_right(env) {
        await prep(env, { setup: () => giveRaw(env, BREWED_POTION, 1) })
        const result = await observe(env, () => rightClickAir(env))
        check(env, result.sigAfter !== result.sigBefore && loosePotions(env) === 0, 'right-click loaded the potion into the bandolier', { heldBefore: result.sigBefore, heldAfter: result.sigAfter, loosePotions: loosePotions(env) })
    },
    async band_sneak_right(env) {
        let loaded
        await prep(env, {
            setup: async () => {
                await giveRaw(env, BREWED_POTION, 1)
                const empty = heldSig(env)
                await rightClickAir(env)
                loaded = heldSig(env)
                check(env, loaded !== empty && loosePotions(env) === 0, 'the potion is loaded before unloading', { empty, loaded })
            },
        })
        const result = await observe(env, () => useOn(env, { sneak: true }))
        check(env, result.sigAfter !== loaded && loosePotions(env) === 1, 'sneak + right-click unloaded it', { loaded, heldAfter: result.sigAfter, loosePotions: loosePotions(env) })
    },
    async 'band_stacked'(env) {
        await prep(env, {
            setup: async () => {
                // The bandolier stacks to 1, so a stack of two only exists with its stack size raised.
                await giveRaw(env, BREWED_POTION, 1)
                // 26.3 inline modifiers take `type:`; `function:` gets no reply and timed the case out.
                await modifyHeld(env, 'minecraft:set_components', 'components:{"minecraft:max_stack_size":2}')
                await modifyHeld(env, 'minecraft:set_count', 'count:2')
                await env.context.waitUntil(() => env.bot.heldItem?.count === 2, { label: 'held bandolier stack of two', timeoutMs: 3000 }).catch(() => {})
                check(env, env.bot.heldItem?.count === 2 && matchesBot(env.item, env.bot.heldItem), 'a stack of two bandoliers is held', { held: env.bot.heldItem?.name ?? null, count: env.bot.heldItem?.count ?? 0 })
            },
        })
        const result = await observe(env, () => rightClickAir(env))
        untouched(env, result, 'both bandoliers kept')
        const refused = result.bars.some(bar => /not a stack/i.test(bar))
        check(env, result.sigAfter === result.sigBefore && loosePotions(env) === 1 && refused, 'a stacked bandolier refuses to load the carried potion with the stack message', { bars: result.bars, loosePotions: loosePotions(env) })
    },
    async band_cycle(env) {
        await prep(env)
        await giveVanilla(env, 'potion', 2)
        await giveRaw(env, 'splash_potion[potion_contents={potion:"minecraft:strength"}]', 1)
        await rightClickAir(env)
        await rightClickAir(env)
        const loaded = heldSig(env)
        check(env, loaded !== undefined, 'the bandolier is loaded and held', { loaded })
        // Paper: sneak + scroll cycles the loaded potion and the slot change is cancelled.
        const scrolled = await observe(env, () => withSneak(env, true, async () => {
            env.bot.setQuickBarSlot(1)
            await ticks(env, 10)
        }))
        check(env, scrolled.sigAfter !== loaded, 'sneak + scroll cycles the loaded potion', { loaded, after: scrolled.sigAfter })
        check(env, env.bot.quickBarSlot === 0, 'the scroll was cancelled: hotbar slot stays on the bandolier', { slot: env.bot.quickBarSlot })
        untouched(env, scrolled, 'scroll keeps the bandolier')
        // Paper: swap-hands is a normal swap; only a keyed modded client cycles with it (client lane).
        const swapped = await observe(env, () => withSneak(env, true, () => swapHands(env)))
        const off = env.bot.inventory.slots[45]
        check(env, matchesBot(env.item, off), 'sneak + swap-hands is an ordinary hand swap on Paper: the bandolier is in the off hand', { offhand: off?.name ?? null })
        untouched(env, swapped, 'swap keeps the bandolier')
    },
    async pc_right_block(env) {
        await prep(env, { amount: 2 })
        await giveVanilla(env, 'iron_pickaxe', 1)
        const stone = await setBlock(env, 3, 0, 0, 'minecraft:stone')
        const result = await observe(env, () => rightClickBlock(env, stone, {}), { settleTicks: 80 })
        check(env, blockAtPosition(env, stone).name !== 'stone' || entitySpawned(result, /firework|tnt/), 'the charge detonated or armed on the stone', { after: blockAtPosition(env, stone).name })
    },
    async pc_sneak(env) {
        await prep(env)
        const result = await observe(env, () => useOn(env, { sneak: true }))
        check(env, result.sigAfter !== result.sigBefore, 'sneak + right-click flips the stone discard setting stored on the charge', { stateWas: result.sigBefore, stateNow: result.sigAfter })
    },
    async ra_right_block(env) {
        await prep(env)
        const result = await observe(env, () => rightClickBlock(env, at(env, 3, -1, 0)))
        check(env, blockAtPosition(env, at(env, 3, 0, 0)).name !== 'air', 'the anchor was placed on the clicked face', { found: blockAtPosition(env, at(env, 3, 0, 0)).name })
        consumed(env, result, 1, 'one anchor spent')
    },
    // The break handler returns the anchor whoever holds Pocket Realm, so the control is a plain lodestone broken the same way.
    async ra_break(env) {
        const anchor = at(env, 3, 0, 0)
        await prep(env, {
            setup: async () => {
                await giveVanilla(env, 'iron_pickaxe', 1)
                await forgetStaleAnchors(env)
                await selectItemInHotbar(env, 0)
                await rightClickBlock(env, at(env, 3, -1, 0))
                await untilBlock(env, anchor, 'lodestone').catch(() => {})
                check(env, blockAtPosition(env, anchor).name === 'lodestone', 'the anchor stands where it was placed', { found: blockAtPosition(env, anchor).name })
                await setBlock(env, 3, 0, -3, 'minecraft:lodestone')
                await untilBlock(env, at(env, 3, 0, -3), 'lodestone')
            },
        })
        await env.bot.equip(env.bot.inventory.items().find(item => item.name === 'iron_pickaxe'), 'hand')
        const anchorItems = async () => { const state = await snapshot(env); return state.inventory + state.cursor + state.ground }
        const start = await anchorItems()
        await digAt(env, anchor)
        const fromAnchor = await anchorItems() - start
        check(env, fromAnchor === 1, 'breaking the placed anchor gives back one Rift Anchor item', { fromAnchor })
        check(env, groundItems(env, ['lodestone']) === 0, 'the anchor drops no plain lodestone', { plain: groundItems(env, ['lodestone']) })
        const mid = await anchorItems()
        await digAt(env, at(env, 3, 0, -3))
        const fromPlain = await anchorItems() - mid
        recordControl(env, { measure: 'Rift Anchor items from breaking the block', positive: fromAnchor, negative: fromPlain,
            positiveDetail: { block: 'placed anchor' }, negativeDetail: { block: 'plain lodestone', plain: groundItems(env, ['lodestone']) } })
    },
    async ts_right_block(env) {
        await prep(env, { setup: async () => { await giveVanilla(env, 'nautilus_shell', 2); await tideBasin(env) } })
        const shells = () => env.bot.inventory.count(env.bot.registry.itemsByName.nautilus_shell.id)
        const held = shells()
        const result = await observe(env, () => rightClickBlock(env, at(env, 3, -1, 0)), { settleTicks: 20 })
        check(env, blockAtPosition(env, at(env, 3, 0, 0)).name === 'sea_lantern', 'the shrine was placed in the water', { found: blockAtPosition(env, at(env, 3, 0, 0)).name })
        check(env, shells() === held - 1, 'it cost exactly one nautilus shell', { held, now: shells() })
        untouched(env, result, 'the shrine item is kept: the shell pays')
    },
    // The drop suppression covers any recorded shrine whoever breaks it, so the control is a plain sea lantern broken the same way.
    async ts_break(env) {
        const shrine = at(env, 3, 0, 0)
        await prep(env, {
            setup: async () => {
                await giveVanilla(env, 'nautilus_shell', 2)
                await tideBasin(env)
                await rightClickBlock(env, at(env, 3, -1, 0))
                await untilBlock(env, shrine, 'sea_lantern').catch(() => {})
                check(env, blockAtPosition(env, shrine).name === 'sea_lantern', 'the shrine stands in the water', { found: blockAtPosition(env, shrine).name })
                await setBlock(env, 3, 0, -3, 'minecraft:sea_lantern')
                await untilBlock(env, at(env, 3, 0, -3), 'sea_lantern')
            },
        })
        env.bot.setQuickBarSlot(8)
        await ticks(env, 2)
        await digAt(env, shrine)
        const fromShrine = groundItems(env, LANTERN_DROPS)
        check(env, fromShrine === 0, 'breaking the shrine drops no sea lantern loot', { fromShrine })
        await digAt(env, at(env, 3, 0, -3))
        const fromPlain = groundItems(env, LANTERN_DROPS) - fromShrine
        recordControl(env, { measure: 'sea lantern loot dropped by breaking the block', positive: fromShrine, negative: fromPlain,
            positiveDetail: { block: 'tide shrine' }, negativeDetail: { block: 'plain sea lantern' } })
    },
    async wh_sneak_right(env) {
        await prep(env, {
            setup: async () => {
                await summon(env, 'minecraft:wolf', 3, 0, 0, `{NoAI:1b,Owner:${uuidInts(env.bot.entity.uuid ?? env.bot.player?.uuid)}}`)
                await untilEntity(env, entity => entity.name === 'wolf', 'wolf visible')
                await op(env, `/tp @e[tag=${env.tag},limit=1] ${env.origin.x + 0.5} ${env.origin.y} ${env.origin.z + 20.5}`, /Teleported/)
                await ticks(env, 10)
            },
        })
        const far = nearestEntity(env, entity => entity.name === 'wolf', 64)?.position.distanceTo(env.bot.entity.position) ?? 0
        const result = await observe(env, () => useOn(env, { sneak: true }), { settleTicks: 30 })
        const near = nearestEntity(env, entity => entity.name === 'wolf', 64)?.position.distanceTo(env.bot.entity.position) ?? 99
        check(env, near < far - 8, 'sneak + right-click recalls the pet to the player', { far, near })
        untouched(env, result, 'whistle kept')
    },
    async 'wh_right_entity'(env) {
        // The whistle bonds through Alpha (TameBonds.Bonds): a strider nobody owns is bondable, and the bond is written on the mount.
        await prep(env, {
            setup: async () => {
                const reply = await qaCall(env, 'learn', ALPHA, 1)
                check(env, reply?.ok === true && Number(reply.level) > 0, `${ALPHA} is learned`, { reply })
                env.notes.owners = [...(env.notes.owners ?? []), ALPHA]
                await summon(env, 'minecraft:strider', 3, 0, 0, '{NoAI:1b}')
            },
        })
        const strider = await untilEntity(env, entity => entity.name === 'strider', 'strider visible')
        const bonded = async () => /taming_bond_owner/.test(await op(env, `/data get entity @e[tag=${env.tag},type=minecraft:strider,limit=1] BukkitValues`, /has the following|Found no/))
        const before = await bonded()
        const result = await observe(env, () => rightClickEntity(env, strider))
        const after = await bonded()
        check(env, !before && after, 'right-click with the whistle bonds the strider: the mount carries the bond owner', { bondedBefore: before, bondedAfter: after })
        untouched(env, result, 'whistle kept')
    },
    async sc_place(env) {
        await prep(env)
        const result = await observe(env, () => rightClickBlock(env, at(env, 3, -1, 0)))
        check(env, blockAtPosition(env, at(env, 3, 0, 0)).name !== 'air' || result.spawned.length > 0, 'a scarecrow post stands on the clicked block', { found: blockAtPosition(env, at(env, 3, 0, 0)).name })
        consumed(env, result, 1, 'one scarecrow item spent')
    },
    async sc_repair(env) {
        const post = at(env, 3, 0, 0)
        const crop = at(env, 4, 0, 0)
        const plainHay = () => env.bot.inventory.items().filter(item => item.name === 'hay_block' && !matchesBot(env.item, item))
        const hayCount = () => plainHay().reduce((total, item) => total + item.count, 0)
        await prep(env, {
            setup: async () => {
                await giveVanilla(env, 'hay_block', 2)
                await selectItemInHotbar(env, 0)
                await rightClickBlock(env, at(env, 3, -1, 0))
                await untilBlock(env, post, 'hay_block').catch(() => {})
                check(env, blockAtPosition(env, post).name === 'hay_block', 'the scarecrow post stands', { found: blockAtPosition(env, post).name })
                // A fresh post has no wear, and a repair only takes hay from a worn one: let it harvest a ripe crop into a chest first.
                await setBlock(env, 3, 0, 1, 'minecraft:chest')
                await setBlock(env, 4, -1, 0, 'minecraft:farmland')
                await setBlock(env, 4, 0, 0, 'minecraft:wheat[age=7]')
                await untilBlock(env, crop, 'wheat')
                const ripe = () => { const block = blockAtPosition(env, crop); return block?.name === 'wheat' && block.getProperties().age === 7 }
                await env.context.waitUntil(() => !ripe(), { label: 'the scarecrow harvests the ripe wheat', timeoutMs: 12000 }).catch(() => {})
                check(env, !ripe(), 'the scarecrow harvested the ripe wheat, so it has wear to repair', { crop: blockAtPosition(env, crop)?.name })
                // The wear is recorded after the break: let the harvest land in the chest before the hay click.
                await ticks(env, 40)
            },
        })
        await env.bot.equip(plainHay()[0], 'hand')
        const held = hayCount()
        await rightClickBlock(env, post)
        await ticks(env, 6)
        const spent = held - hayCount()
        const above = blockAtPosition(env, at(env, 3, 1, 0)).name
        check(env, spent === 1 && above === 'air', 'one hay bale went into the post as a repair, not onto it as a block', { held, spent, above })
    },
    // The post returns its tool whoever breaks it, so the control is a plain hay bale broken the same way.
    async sc_break(env) {
        const post = at(env, 3, 0, 0)
        await prep(env, {
            setup: async () => {
                await rightClickBlock(env, at(env, 3, -1, 0))
                await untilBlock(env, post, 'hay_block').catch(() => {})
                check(env, blockAtPosition(env, post).name === 'hay_block', 'the scarecrow post stands', { found: blockAtPosition(env, post).name })
                await setBlock(env, 3, 0, -3, 'minecraft:hay_block')
                await untilBlock(env, at(env, 3, 0, -3), 'hay_block')
            },
        })
        env.bot.setQuickBarSlot(8)
        await ticks(env, 2)
        const scarecrows = async () => { const state = await snapshot(env); return state.inventory + state.cursor + state.ground }
        const start = await scarecrows()
        await digAt(env, post)
        const fromPost = await scarecrows() - start
        check(env, fromPost === 1, 'the scarecrow item came back with its harvests', { fromPost })
        check(env, groundItems(env, ['hay_block']) === 0, 'the post drops no plain hay bale', { plain: groundItems(env, ['hay_block']) })
        const mid = await scarecrows()
        await digAt(env, at(env, 3, 0, -3))
        const fromPlain = await scarecrows() - mid
        recordControl(env, { measure: 'scarecrow items from breaking the block', positive: fromPost, negative: fromPlain,
            positiveDetail: { block: 'scarecrow post' }, negativeDetail: { block: 'plain hay bale', plain: groundItems(env, ['hay_block']) } })
    },
    async gs_first(env) {
        await prep(env)
        const corner = at(env, 3, -1, 0)
        const result = await observe(env, () => rightClickBlock(env, corner))
        const stored = (String(result.sigAfter).match(/-?\d+/g) ?? []).map(Number)
        check(env, result.sigAfter !== result.sigBefore && [corner.x, corner.y, corner.z].every(value => stored.includes(value)),
            'the stakes item records the first corner it was planted on', { corner, stakes: result.sigAfter })
    },
    async gs_second(env) {
        const bump = at(env, 3, 0, -1)
        const hole = at(env, 3, -1, 1)
        await prep(env, {
            setup: async () => {
                await giveVanilla(env, 'iron_shovel', 1)
                await giveVanilla(env, 'dirt', 8)
                // Inside the 3x3 between the stakes: one dirt block above the plane to dig, one hole in it to fill.
                await setBlock(env, 3, 0, -1, 'minecraft:dirt')
                await setBlock(env, 3, -2, 1, 'minecraft:stone')
                await setBlock(env, 3, -1, 1, 'minecraft:air')
                await untilBlock(env, bump, 'dirt')
                await untilBlock(env, hole, 'air')
                await selectItemInHotbar(env, 0)
                const first = await observe(env, () => rightClickBlock(env, at(env, 2, -1, -1)))
                check(env, first.sigAfter !== first.sigBefore, 'the first stake is planted', { stakes: first.sigAfter })
            },
        })
        await rightClickBlock(env, at(env, 4, -1, 1))
        const levelled = () => blockAtPosition(env, bump)?.name === 'air' && blockAtPosition(env, hole)?.name !== 'air'
        await env.context.waitUntil(levelled, { label: 'the staked area is levelled', timeoutMs: 10000 }).catch(() => {})
        check(env, levelled(), 'the second corner levelled the area: the dirt above the plane was dug and the hole filled',
            { bump: blockAtPosition(env, bump)?.name, hole: blockAtPosition(env, hole)?.name })
    },
    async gs_sneak(env) {
        await prep(env, { amount: 2, setup: () => rightClickBlock(env, at(env, 3, -1, 0)) })
        const set = heldSig(env)
        const result = await observe(env, () => useOn(env, { sneak: true }))
        check(env, result.sigAfter !== set, 'sneak + right-click pulls the stakes (item data changed)', { set, after: result.sigAfter })
    },
    async qv_right(env) {
        await prep(env)
        await giveVanilla(env, 'arrow', 12)
        const result = await observe(env, () => rightClickAir(env))
        check(env, env.bot.inventory.count(env.bot.registry.itemsByName.arrow.id) < 12 && result.sigAfter !== result.sigBefore, 'arrows moved from the inventory into the quiver', { arrows: env.bot.inventory.count(env.bot.registry.itemsByName.arrow.id) })
    },
    async qv_sneak(env) {
        await prep(env)
        await giveVanilla(env, 'arrow', 12)
        await rightClickAir(env)
        const stored = env.bot.inventory.count(env.bot.registry.itemsByName.arrow.id)
        await useOn(env, { sneak: true })
        check(env, env.bot.inventory.count(env.bot.registry.itemsByName.arrow.id) > stored, 'sneak + right-click takes arrows out', { stored, after: env.bot.inventory.count(env.bot.registry.itemsByName.arrow.id) })
    },
    async 'qv_restock'(env) {
        await prep(env)
        await giveVanilla(env, 'arrow', 12)
        await giveVanilla(env, 'bow', 1)
        await rightClickAir(env)
        // Stormshot restocks after a shot spends the last loose arrow of its kind. With every arrow stored, the bow had
        // nothing to draw and never shot, so one loose arrow is left to fire.
        await giveVanilla(env, 'arrow', 1)
        const loose = () => env.bot.inventory.count(env.bot.registry.itemsByName.arrow.id)
        const bow = env.bot.inventory.items().find(item => item.name === 'bow')
        await env.bot.equip(bow, 'hand')
        const result = await observe(env, async () => {
            // a draw the server drops spends no arrow, so the full draw is repeated until the last loose arrow is gone
            for (let attempt = 0; attempt < 3; attempt++) {
                const held = loose()
                env.bot.activateItem()
                await ticks(env, 25)
                env.bot.deactivateItem()
                await ticks(env, 8)
                if (loose() !== held) break
            }
        }, { settleTicks: 20 })
        check(env, result.spawned.some(entry => /arrow/.test(entry.type)), 'the bow fired the last loose arrow', { spawned: result.spawned })
        await env.context.waitUntil(() => loose() > 0, { label: 'arrows restocked from the quiver', timeoutMs: 3000 }).catch(() => {})
        check(env, loose() > 0, 'the quiver restocked arrows once the last loose one was shot', { loose: loose() })
    },
    async 'sp_use'(env) {
        await prep(env, { amount: 2 })
        await summon(env, 'minecraft:zombie', 5, 0, 0, '{NoAI:1b}')
        const zombie = await untilEntity(env, entity => entity.name === 'zombie', 'zombie visible')
        // Shadow Step needs the player unseen, and a standing player is always seen ("It sees you"): the use happens crouched.
        const result = await observe(env, () => withSneak(env, true, () => rightClickEntity(env, zombie)), { settleTicks: 10 })
        consumed(env, result, 1, 'one pellet spent')
        check(env, result.probeAfter.location.x !== result.probeBefore.location.x || result.probeAfter.location.z !== result.probeBefore.location.z, 'the player stepped behind the target', { before: result.probeBefore.location, after: result.probeAfter.location })
    },
    async 'sp_decoy'(env) {
        await prep(env, { amount: 2 })
        // A double tap is two sneak presses within 350 ms. Two withSneak calls wait for each crouch and stand to be reported
        // and put about 500 ms between the presses, so the taps go out directly: press, release, press, 2 ticks apart.
        const doubleTap = async () => {
            env.bot.setControlState('sneak', true)
            await ticks(env, 2)
            env.bot.setControlState('sneak', false)
            await ticks(env, 2)
            env.bot.setControlState('sneak', true)
            await ticks(env, 4)
            env.bot.setControlState('sneak', false)
        }
        const result = await observe(env, doubleTap, { settleTicks: 10 })
        check(env, result.after.inventory < result.before.inventory || result.spawned.length > 0, 'double sneak spent a pellet for a decoy', { spawned: result.spawned })
    },
    async crook_sneak_air(env) {
        // The roster opens for any sneaking crook holder; the control is the same gesture with a plain iron hoe.
        await prep(env, { setup: () => giveVanilla(env, 'iron_hoe', 1) })
        const sneakAir = async () => {
            await withSneak(env, true, () => rightClickAir(env, { hold: 2 }))
            await ticks(env, 6)
            const opened = Boolean(env.bot.currentWindow)
            await closeWindow(env)
            return opened
        }
        const opened = await sneakAir()
        check(env, opened, 'sneak + right-click air opens the roster window')
        const plain = env.bot.inventory.items().find(item => item.name === 'iron_hoe' && !matchesBot(env.item, item))
        await env.bot.equip(plain, 'hand')
        await ticks(env, 4)
        recordControl(env, { measure: 'window opened by sneak + right-click air', positive: opened, negative: await sneakAir() })
    },
    async node_attach(env) {
        // Node Weaving requires Animus Binding; the unlearned control forgets only Node Weaving.
        await qaSetup(env, 'learn', 'adapt:golem/animus_binding', 3)
        await prep(env)
        const result = await observe(env, () => withSneak(env, true, () => rightClickBlock(env, at(env, 3, -1, 0))))
        check(env, result.spawned.length > 0 || result.after.inventory < result.before.inventory, 'sneak + right-click on a face placed a node', { spawned: result.spawned })
    },
}

const LANTERN_DROPS = ['prismarine_crystals', 'sea_lantern']

/** Breaks the block at {@code position} as a player does, so the server fires its break event (a /setblock does not). */
async function digAt(env, position) {
    const block = blockAtPosition(env, position)
    await env.bot.dig(block, true, block.position.clone().set(0, 1, 0))
    await ticks(env, 15)
}

/** Plain dropped stacks of these materials near the player, leaving out the item under test. */
function groundItems(env, names, radius = 12) {
    let total = 0
    for (const entity of Object.values(env.bot.entities)) {
        if (entity.name !== 'item' && entity.displayName !== 'Item') continue
        if (entity.position.distanceTo(env.bot.entity.position) > radius) continue
        const stack = entity.getDroppedItem?.()
        if (stack && names.includes(stack.name) && !matchesBot(env.item, stack)) total += stack.count
    }
    return total
}

/** A glass-walled column of water two deep over (3, -1, 0): a Tide Shrine needs water at its spot and above it. */
export async function tideBasin(env) {
    await fill(env, [2, 0, -1], [4, 1, 1], 'minecraft:glass')
    await setBlock(env, 3, 0, 0, 'minecraft:water')
    await setBlock(env, 3, 1, 0, 'minecraft:water')
    await untilBlock(env, at(env, 3, 1, 0), 'water')
    const rim = at(env, 2.9, 2, 0.5)
    await op(env, `/tp ${env.name} ${rim.x} ${rim.y} ${rim.z}`, /Teleported/)
    await env.context.waitUntil(() => env.bot.entity.position.distanceTo(rim) < 0.05, {
        label: 'actor stands at the rim of the open basin', timeoutMs: 5000,
    })
}

/** Opens the Rift Eye's anchor menu and lists its anchor entries: window slot and block coordinates from the lore. */
export async function anchorMenu(env) {
    await closeWindow(env)
    await env.bot.equip(env.bot.inventory.items().find(item => item.name === 'ender_eye'), 'hand')
    await rightClickAir(env, { hold: 2 })
    await env.context.waitUntil(() => env.bot.currentWindow, { label: 'anchor menu opens', timeoutMs: 4000 }).catch(() => {})
    const window = env.bot.currentWindow
    const anchors = []
    if (window) {
        for (let slot = 0; slot < window.inventoryStart; slot++) {
            const item = window.slots[slot]
            const match = item && leafStrings(item.components ?? item.nbt ?? null).join(' ').match(/(-?\d+), (-?\d+), (-?\d+)/)
            if (match) anchors.push({ slot, x: Number(match[1]), y: Number(match[2]), z: Number(match[3]) })
        }
    }
    return { opened: Boolean(window), anchors }
}

/**
 * Anchors recorded by earlier cases outlive their blocks (the arena is cleared with /fill, which fires no break event) and
 * fill the cap. A trip to a missing anchor forgets it, so the eye is sent to each one in turn. Needs Pocket Realm learned.
 */
export async function forgetStaleAnchors(env) {
    const home = env.bot.entity.position.clone()
    if (!env.bot.inventory.items().some(item => item.name === 'ender_eye')) await qaSetup(env, 'give', 'rift/tool/eye', 1)
    await env.context.waitUntil(() => env.bot.inventory.items().some(item => item.name === 'ender_eye'), { label: 'client sees the Rift Eye', timeoutMs: 5000 })
    await giveVanilla(env, 'ender_pearl', 2)
    for (let round = 0; round < 4; round++) {
        const stale = (await anchorMenu(env)).anchors[0]
        if (!stale) break
        await op(env, `/setblock ${stale.x} ${stale.y} ${stale.z} minecraft:air`, /Changed|Could not|not loaded/i).catch(() => {})
        await click(env, stale.slot)
        // Channel at level 1 is 60 ticks.
        await ticks(env, 80)
    }
    const left = await anchorMenu(env)
    await closeWindow(env)
    if (env.bot.entity.position.distanceTo(home) > 1) await op(env, `/tp ${env.name} ${home.x} ${home.y} ${home.z}`, /Teleported/)
    check(env, left.opened && left.anchors.length === 0, 'anchors left by earlier runs are forgotten', { left: left.anchors })
}

/** Interactions whose observable effect this harness cannot reach; each carries the exact reason. */
export function blockedReason(interaction) {
    return cases.blockedByNeed[interaction] ?? null
}

export const backpackCase = id => BACKPACKS[id]
export const handledCase = id => HANDLED[id]
export const BACKPACK_IDS = Object.keys(BACKPACKS)
export const HANDLED_IDS = Object.keys(HANDLED)
