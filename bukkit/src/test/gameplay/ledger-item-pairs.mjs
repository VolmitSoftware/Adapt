/** Item-level proofs of the paired abilities each mutation tool drives: one ability per item, owner learned, setup-then-unlearn control. */
import {
    at, blockAtPosition, botItemSig, botItemState, buildArena, check, click, closeWindow, finishSetup, giveItem, giveRaw, giveVanilla,
    leftClickAir, matchesBot, op, openBlockWindow, probe, qaCall, record, rightClickAir, rightClickBlock, selectItemInHotbar, serverTicks, setBlock,
    settle, setupPhase, shiftClick, ticks, untilBlock, withSneak,
} from './ledger-item-actions.mjs'
import { qaSetup } from './ledger-item-families.mjs'
import cases from './ledger-item-cases.json' with { type: 'json' }

const posKey = position => `${position.x} ${position.y} ${position.z}`

/** Merges the lead and partner skills through the real mutation path and checks the probe shows the mutation. */
export async function mutatePair(env, { lead, partner, ability }) {
    for (const skill of [lead, partner]) {
        await qaSetup(env, 'skill', skill, 30)
        await qaSetup(env, 'knowledge', skill, 300)
    }
    await qaSetup(env, 'power', 40)
    const reply = await qaCall(env, 'mutate', lead, partner)
    check(env, reply?.ok === true, `mutation ${lead}+${partner}${ability ? ` (${ability})` : ''} is created through the real path`, { reply })
    const state = await probe(env)
    check(env, state.mutations.some(entry => entry.lead === lead), `probe shows the ${lead}+${partner} mutation`, { mutations: state.mutations.map(entry => entry.line) })
    return reply
}

/** Learns an adaptation at its top level; the first call reports the level count. */
export async function learnTop(env, id) {
    const first = await qaCall(env, 'learn', id, 1)
    const top = Number(first?.maxLevel ?? 1)
    const reply = first?.ok === true && top > 1 ? await qaCall(env, 'learn', id, top) : first
    check(env, reply?.ok === true && Number(reply.level) > 0, `${id} is learned`, { reply })
    return reply
}

/**
 * Mutates the pair that owns `ability` in the item's pair list, learns the mutation slot holding it and every parent the
 * ability works through, and names them all as the owners the control unlearns.
 */
export async function learnAbility(env, key, ability, slot, parents = []) {
    const pair = cases.pairs[key].find(entry => entry.ability === ability)
    if (!pair) throw new Error(`${key} lists no ${ability} pair`)
    await mutatePair(env, pair)
    const slotId = `adapt:mutated/${pair.lead}/adapt/${pair.partner}/${slot}`
    await learnTop(env, slotId)
    for (const parent of parents) await learnTop(env, parent)
    env.notes.owners = [slotId, ...parents]
    return pair
}

const probeCount = (state, id) => state.inventory.filter(entry => entry.id === id).reduce((total, entry) => total + entry.count, 0)
    + (state.cursor?.id === id ? state.cursor.count : 0)

const customised = item => Boolean(item) && botItemSig(item) !== `${item.name}|[]`

/** Moves one item matching `match` from the player part of the open window into grid cell `cell`. */
async function putOne(env, window, cell, match, label) {
    const source = window.slots.findIndex((item, slot) => slot >= window.inventoryStart && item && match(item))
    check(env, source >= 0, `${label} is in the inventory for the grid`)
    await click(env, source, 0, 0)
    await click(env, cell, 1, 0)
    if (window.selectedItem) await click(env, source, 0, 0)
}

/** Takes the result of the open crafting window into an empty inventory slot; false when no result showed. */
async function takeResult(env, window, timeoutMs = 3000) {
    const shown = await env.context.waitUntil(() => Boolean(window.slots[0]), { label: 'crafting result shows', timeoutMs }).then(() => true, () => false)
    if (!shown) return false
    await click(env, 0, 0, 0)
    const empty = window.slots.findIndex((item, slot) => slot >= window.inventoryStart && slot < window.inventoryEnd && !item)
    if (empty >= 0) await click(env, empty, 0, 0)
    await ticks(env, 4)
    return true
}

/** Opens the held backpack, shift-clicks every stack of `material` into it and closes it again. */
async function stockBackpack(env, material) {
    await selectItemInHotbar(env, 0)
    // Facing the sky: a mode toggle leaves the bot facing the crafting table, and an air click traced onto it stays the table's.
    await env.bot.look(env.bot.entity.yaw, Math.PI / 2, true)
    await ticks(env, 2)
    await rightClickAir(env, { hold: 2 })
    await env.context.waitUntil(() => env.bot.currentWindow, { label: 'backpack window opens', timeoutMs: 5000 })
    await ticks(env, 4)
    const window = env.bot.currentWindow
    for (let pass = 0; pass < 4; pass++) {
        const from = window.slots.findIndex((item, slot) => slot >= window.inventoryStart && item?.name === material)
        if (from < 0) break
        await shiftClick(env, from)
    }
    let stored = 0
    for (let slot = 0; slot < window.inventoryStart; slot++) if (window.slots[slot]?.name === material) stored += window.slots[slot].count
    check(env, stored > 0, `${material} is stored in the backpack`, { stored })
    await closeWindow(env)
    await ticks(env, 6)
    return stored
}

/** Puts the first stack of `material` in the hotbar and selects it. */
async function holdVanilla(env, material, hotbar = 1) {
    const item = env.bot.inventory.items().find(entry => entry.name === material)
    check(env, Boolean(item), `${material} is in the inventory`)
    if (item.slot !== 36 + hotbar) await env.bot.moveSlotItem(item.slot, 36 + hotbar)
    env.bot.setQuickBarSlot(hotbar)
    await ticks(env, 4)
}

const attributeOf = (attributes, pattern) => {
    const key = Object.keys(attributes ?? {}).find(name => pattern.test(name))
    return key ? Number(attributes[key]) : null
}

export const PAIR_CASES = {
    /** Fine Chalk (Crafting leading Architect): chalk wands crafted by hand roll Masterwork. */
    async chalk_pairs(env) {
        await setupPhase(env, async () => {
            await buildArena(env)
            await qaSetup(env, 'skill', 'architect', 30)
            // The original keeps its level through the mutation, so the unmutated control still crafts plain wands.
            await learnTop(env, 'adapt:architect/chalk_line')
            await learnAbility(env, 'chalk_pairs', 'Fine Chalk', 'third', ['adapt:crafting/upgrade/grand_artisan', 'adapt:architect/upgrade/master_builder'])
            await giveVanilla(env, 'string', 6)
            await giveVanilla(env, 'stick', 6)
        })
        await finishSetup(env)
        const table = await setBlock(env, 2, 0, 2, 'minecraft:crafting_table')
        const window = await openBlockWindow(env, table, /crafting/)
        let crafted = 0
        for (let craft = 0; craft < 6; craft++) {
            await putOne(env, window, 2, item => item.name === 'string' && !customised(item), 'string')
            await putOne(env, window, 5, item => item.name === 'stick' && !customised(item), 'stick')
            if (await takeResult(env, window)) crafted++
        }
        await settle(env)
        const wands = env.bot.inventory.items().filter(item => item.name === 'stick' && customised(item))
        const masterwork = wands.filter(item => /crafted_masterwork/.test(JSON.stringify(item.components ?? item.nbt ?? null))).length
        record(env, 'chalk wands crafted one at a time', { crafted, wands: wands.reduce((total, item) => total + item.count, 0), masterwork })
        check(env, masterwork > 0, 'six hand-crafted chalk wands include a Masterwork wand', { crafted, masterwork })
    },

    /** Salvage Portkey (Rift leading Seaborne): sneak + left-click air binds a chest under water out of reach, then opens it. */
    async portkey_pairs(env) {
        let chest
        await setupPhase(env, async () => {
            await buildArena(env)
            await learnAbility(env, 'portkey_pairs', 'Salvage Portkey', 'second', ['adapt:rift/access'])
            await giveItem(env, 1)
            await selectItemInHotbar(env, 0)
            chest = await setBlock(env, 7, 0, 0, 'minecraft:chest')
            for (const [dx, dz] of [[6, 1], [8, 1], [7, 2]]) await setBlock(env, dx, 0, dz, 'minecraft:stone')
            await setBlock(env, 7, 0, 1, 'minecraft:water')
            await untilBlock(env, chest, 'chest')
            await op(env, `/item replace block ${posKey(chest)} container.0 with minecraft:diamond 1`, /Replaced|replaced|Could not|not a container/i)
        })
        await finishSetup(env)
        const before = botItemState(env.bot.heldItem)
        await env.bot.lookAt(blockAtPosition(env, chest).position.offset(0.5, 0.5, 0.5), true)
        await withSneak(env, true, () => leftClickAir(env))
        await ticks(env, 10)
        const after = botItemState(env.bot.heldItem)
        check(env, after !== before, 'sneak + left-click air past reach binds the Portkey to the sunken chest (item data changed)', { before, after })
        await rightClickAir(env, { hold: 2 })
        await env.context.waitUntil(() => env.bot.currentWindow, { label: 'bound chest opens', timeoutMs: 4000 }).catch(() => {})
        const window = env.bot.currentWindow
        const diamond = window ? window.slots.slice(0, window.inventoryStart).some(item => item?.name === 'diamond') : false
        check(env, diamond, 'right-click opens the sunken chest remotely, showing its diamond', { window: window?.type ?? null })
        await closeWindow(env)
    },

    /** Whetted Pick (Swords leading Pickaxe): sneak + right-click a grindstone with a pickaxe raises block break speed. */
    async ws_pairs(env) {
        let grindstone
        await setupPhase(env, async () => {
            await buildArena(env)
            await learnAbility(env, 'ws_pairs', 'Whetted Pick', 'third', ['adapt:sword/whetstone_ritual'])
            await giveVanilla(env, 'iron_pickaxe', 1)
            await holdVanilla(env, 'iron_pickaxe', 0)
            await op(env, `/xp add ${env.name} 10 levels`, /Gave|levels/)
            grindstone = await setBlock(env, 3, 0, 0, 'minecraft:grindstone[face=floor]')
            await untilBlock(env, grindstone, 'grindstone')
        })
        await finishSetup(env)
        const base = attributeOf((await probe(env)).attributes, /block_break_speed/)
        await withSneak(env, true, () => rightClickBlock(env, grindstone))
        await ticks(env, 10)
        const honed = attributeOf((await probe(env)).attributes, /block_break_speed/)
        await closeWindow(env)
        check(env, base !== null && honed > base, 'the ritual on a pickaxe raises block break speed', { base, honed })
    },

    /** Omni Binding (Enchanting leading Excavation): a book clicked onto an OMNI tool is spent enchanting the tools inside. */
    async omni_pairs(env) {
        await setupPhase(env, async () => {
            await buildArena(env)
            await learnAbility(env, 'omni_pairs', 'Omni Binding', 'second')
            await giveItem(env, 1)
            await selectItemInHotbar(env, 0)
            await giveRaw(env, 'enchanted_book[stored_enchantments={mending:1}]', 1)
            await env.context.waitUntil(() => env.bot.inventory.items().some(item => item.name === 'enchanted_book'), { label: 'client sees the book', timeoutMs: 5000 })
        })
        await finishSetup(env)
        const slots = env.bot.inventory.slots
        const book = slots.findIndex(item => item?.name === 'enchanted_book')
        const omni = slots.findIndex(item => item && matchesBot(env.item, item))
        check(env, book >= 0 && omni >= 0, 'book and OMNI tool are both in the inventory', { book, omni })
        await click(env, book, 0, 0)
        await click(env, omni, 0, 0)
        await ticks(env, 6)
        await settle(env)
        const books = probeCount(await probe(env), 'minecraft:enchanted_book')
        check(env, books === 0, 'the book clicked onto the OMNI tool was spent binding it', { books })
        // The client sees enchantments as registry numbers; the server's own item data names them.
        const held = await op(env, `/data get entity ${env.name} SelectedItem`, /has the following|Found no/)
        const bound = /"?minecraft:mending"?\s*:\s*1/.test(held) && /netherite_pickaxe/.test(held)
        check(env, bound, 'the OMNI tool carries the book\'s Mending', { held: held.slice(0, 600) })
    },

    /** Snare Fence (Architect leading Hunter): one sneaking snare set lays a line of snares from the held stack. */
    async snare_pairs(env) {
        await setupPhase(env, async () => {
            await buildArena(env)
            await learnAbility(env, 'snare_pairs', 'Snare Fence', 'second', ['adapt:architect/upgrade/master_builder', 'adapt:hunter/upgrade/stalkers_trail'])
            await giveItem(env, 8)
            await selectItemInHotbar(env, 0)
        })
        await finishSetup(env)
        const before = probeCount(await probe(env), env.item.probeId)
        await withSneak(env, true, async () => {
            await rightClickBlock(env, at(env, 3, -1, 0))
            await ticks(env, 40)
        })
        const after = probeCount(await probe(env), env.item.probeId)
        check(env, before - after >= 2, 'one sneaking set laid a line of snares (two or more spent from the stack)', { held: before, left: after })
    },

    /** Template Copy (Crafting leading Architect): a recorded Mason's Template crafted with paper yields copies. */
    async 'mt_pairs'(env) {
        await setupPhase(env, async () => {
            await buildArena(env)
            await learnAbility(env, 'mt_pairs', 'Template Copy', 'second', ['adapt:architect/upgrade/skyhook'])
            await giveItem(env, 1)
            // The control's rerun still carries the copies the first run crafted: hold the blank template, not a recorded copy.
            const unrecorded = env.bot.inventory.items().find(item => matchesBot(env.item, item) && !/corner|pattern/.test(botItemState(item)))
            check(env, Boolean(unrecorded), 'a blank template is in the inventory')
            await env.bot.equip(unrecorded, 'hand')
            await ticks(env, 3)
            await setBlock(env, 3, 0, 0, 'minecraft:red_wool')
            await setBlock(env, 4, 0, 0, 'minecraft:blue_wool')
            await setBlock(env, 3, 1, 0, 'minecraft:green_wool')
            await untilBlock(env, at(env, 4, 0, 0), 'blue_wool')
            await untilBlock(env, at(env, 3, 1, 0), 'green_wool')
            const blank = botItemState(env.bot.heldItem)
            // The same corner again within 4 ticks is a held repeat: one refused click, and the template still holds one corner.
            await rightClickBlock(env, at(env, 3, 1, 0))
            await rightClickBlock(env, at(env, 3, 1, 0))
            const echoed = botItemState(env.bot.heldItem)
            check(env, /corner/.test(echoed) && !/pattern/.test(echoed), 'the same corner clicked again within 4 ticks is refused once: the template holds one corner', { blank, echoed })
            await serverTicks(env, 8)
            await rightClickBlock(env, at(env, 4, 0, 0))
            await ticks(env, 8)
            const recorded = botItemState(env.bot.heldItem)
            check(env, /pattern/.test(recorded), 'the opposite corner records the pattern into the template', { echoed, recorded })
            await giveVanilla(env, 'paper', 3)
        })
        await finishSetup(env)
        const before = probeCount(await probe(env), env.item.probeId)
        const table = await setBlock(env, 2, 0, 2, 'minecraft:crafting_table')
        const window = await openBlockWindow(env, table, /crafting/)
        const isTemplate = item => item.name === env.item.material && customised(item)
        await putOne(env, window, 1, isTemplate, 'the recorded template')
        await putOne(env, window, 2, item => item.name === 'paper' && !customised(item), 'plain paper')
        const shown = await takeResult(env, window)
        await settle(env)
        const after = probeCount(await probe(env), env.item.probeId)
        check(env, after > before, 'template + paper crafts copies of the recorded template', { templates: before, templatesAfter: after, shown })
    },

    /** Seed Satchel (Crafting leading Herbalism): sowing the last seed in hand refills the hand from the carried backpack. */
    async bp_seed_satchel(env) {
        await setupPhase(env, async () => {
            await buildArena(env)
            await qaSetup(env, 'skill', 'crafting', 30)
            await qaSetup(env, 'learn', 'adapt:crafting/backpacks', 3)
            await giveItem(env, 1)
            await giveVanilla(env, 'wheat_seeds', 16)
            await stockBackpack(env, 'wheat_seeds')
            await learnAbility(env, 'bp_seed_satchel', 'Seed Satchel', 'third', ['adapt:herbalism/upgrade/wildgrowth'])
            await setBlock(env, 3, -1, 0, 'minecraft:farmland')
            await untilBlock(env, at(env, 3, -1, 0), 'farmland')
            await giveVanilla(env, 'wheat_seeds', 1)
            await holdVanilla(env, 'wheat_seeds', 1)
        })
        await finishSetup(env)
        await rightClickBlock(env, at(env, 3, -1, 0))
        // The refill runs a server tick after the sowing click; under load that is later than any fixed client wait.
        let state = await probe(env)
        const handOf = probed => probed.inventory.find(entry => entry.slot === env.bot.quickBarSlot)
        await env.context.waitUntil(async () => {
            state = await probe(env)
            return handOf(state)?.id === 'minecraft:wheat_seeds'
        }, { label: 'hand refilled with seeds', timeoutMs: 3000 }).catch(() => {})
        const hand = handOf(state)
        const seeds = hand?.id === 'minecraft:wheat_seeds' ? hand.count : 0
        record(env, 'the clicked farmland after sowing', { crop: blockAtPosition(env, at(env, 3, 0, 0))?.name ?? null })
        check(env, seeds > 0, 'the hand emptied by sowing holds seeds drawn from the backpack', { seeds, hand: hand ?? null })
    },

    /** Bulk Artisan with Crafting masterworked: a shift-craft of one log draws the rest of the batch from the carried backpack. */
    async bp_bulk_artisan(env) {
        await setupPhase(env, async () => {
            await buildArena(env)
            await qaSetup(env, 'skill', 'crafting', 30)
            await qaSetup(env, 'knowledge', 'crafting', 500)
            await qaSetup(env, 'learn', 'adapt:crafting/backpacks', 3)
            await giveItem(env, 1)
            await giveVanilla(env, 'oak_log', 16)
            await stockBackpack(env, 'oak_log')
            await learnTop(env, 'adapt:crafting/bulk_artisan')
            const reply = await qaCall(env, 'masterwork', 'crafting', true)
            check(env, reply?.ok === true, 'Crafting is masterworked', { reply })
            await giveVanilla(env, 'oak_log', 1)
            env.notes.owners = ['adapt:crafting/bulk_artisan']
        })
        await finishSetup(env)
        const table = await setBlock(env, 2, 0, 2, 'minecraft:crafting_table')
        const window = await openBlockWindow(env, table, /crafting/)
        await putOne(env, window, 1, item => item.name === 'oak_log', 'the loose log')
        await env.context.waitUntil(() => window.slots[0]?.name === 'oak_planks', { label: 'planks result shows', timeoutMs: 4000 }).catch(() => {})
        await shiftClick(env, 0)
        await ticks(env, 10)
        await settle(env)
        const planks = probeCount(await probe(env), 'minecraft:oak_planks')
        check(env, planks > 4, 'one shift-crafted log yields a batch drawn from the backpack logs (more than 4 planks)', { planks })
    },
}
