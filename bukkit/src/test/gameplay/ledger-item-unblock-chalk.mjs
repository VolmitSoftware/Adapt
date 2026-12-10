// Cases moved off the blocked list; see ledger-item-unblock-call.mjs for the fixture verb. Do not import ledger-item-extra.mjs.
import {
    at, blockAtPosition, botItemSig, botItemState, buildArena, check, finishSetup, giveItem, giveVanilla, leftClickBlock, op, probe, qaCall, record,
    rightClickBlock, selectItemInHotbar, setBlock, setupPhase, swapHands, ticks, untilBlock, withSneak,
} from './ledger-item-actions.mjs'
import { qaSetup } from './ledger-item-families.mjs'
import { heldSig, learnOwner, lookUp } from './ledger-item-bespoke.mjs'

/**
 * A retired single-shape chalk wand as an old save holds it. No recipe, menu or give path makes one on this build
 * (ChalkWandItem keeps the four only so saved stacks load and turn into the wand), so the fixture gives it: the registered
 * definition where one exists (modded), otherwise the stick marked with the retired tool key (Bukkit).
 */
async function legacyChalk(env) {
    const reply = await qaCall(env, 'give', 'adapt:chalk/straightedge', 1).catch(error => ({ ok: false, error: String(error?.message ?? error) }))
    record(env, 'fixture give: registered legacy adapt:chalk/straightedge', { reply })
    if (!reply?.ok) {
        await op(env, `/give ${env.name} minecraft:stick[custom_data={PublicBukkitValues:{"adapt:architect_chalk_tool":"straightedge"}}] 1`, /Gave /)
        await ticks(env, 4)
    }
    const entry = (await probe(env)).inventory.find(item => item.custom && /straightedge|chalk/.test(item.id))
    check(env, Boolean(entry), 'a legacy straightedge stack is in the inventory and probes as a custom item', { inventory: (await probe(env)).inventory })
    env.item.probeId = entry.id
    env.item.isCustom = true
    env.item.material = String(entry.material).replace(/^minecraft:/, '')
    env.item.name = entry.name ?? null
    await env.context.waitUntil(() => env.bot.inventory.items().some(item => item.name === env.item.material), { label: `client sees ${env.item.material}`, timeoutMs: 5000 })
    env.item.sig = botItemSig(env.bot.inventory.items().find(item => item.name === env.item.material))
    record(env, `obtained ${entry.id}`, { material: env.item.material, sig: env.item.sig })
    return entry
}

export const OBTAIN = Object.freeze({
    'adapt:chalk/straightedge': legacyChalk,
})

const CHALK_LINE = 'adapt:architect/chalk_line'
const MASTER_BUILDER = 'adapt:architect/upgrade/master_builder'
const LANDSHAPER = 'adapt:excavation/upgrade/landshaper'
const POUR_SLOT = 'adapt:mutated/excavation/adapt/architect/first'
const WOOL = ['red_wool', 'blue_wool', 'green_wool']

/** Learns an adaptation at its top level. */
async function learnTop(env, id) {
    const first = await qaCall(env, 'learn', id, 1)
    const top = Number(first?.maxLevel ?? 1)
    const reply = first?.ok === true && top > 1 ? await qaCall(env, 'learn', id, top) : first
    check(env, reply?.ok === true && Number(reply.level) > 0, `${id} is learned`, { reply })
    return reply
}

const heldState = env => heldSig(env) ?? ''

/** Hotbar slot holding the first inventory stack whose mineflayer state matches; -1 when none is in the hotbar. */
function hotbarOf(env, match) {
    for (let index = 0; index < 9; index++) if (match(env.bot.inventory.slots[36 + index])) return index
    return -1
}

const isWand = item => Boolean(item) && /architect_chalk_mode/.test(botItemState(item) ?? '')

/** The held chalk wand draws a two-point guide with the player's own clicks: left-click the first floor block, right-click the second. */
async function drawGuide(env, from, to, label) {
    const blank = heldState(env)
    await leftClickBlock(env, at(env, from[0], -1, from[1]))
    await ticks(env, 4)
    const started = heldState(env)
    await rightClickBlock(env, at(env, to[0], -1, to[1]))
    await ticks(env, 6)
    const finished = heldState(env)
    check(env, started !== blank && finished !== started && /architect_chalk_points/.test(finished),
        `${label}: a left-click and a right-click store a finished guide on the wand`, { blank, started, finished })
}

/** Gives a chalk wand through its give path and holds it in hotbar slot `index`. */
async function giveWand(env, index) {
    const reply = await qaCall(env, 'give', 'architect/chalk/wand', 1)
    check(env, reply?.ok === true, 'a chalk wand is given', { reply })
    await env.context.waitUntil(() => env.bot.inventory.items().some(isWand), { label: 'client sees the chalk wand', timeoutMs: 5000 })
    const wand = env.bot.inventory.items().find(isWand)
    if (wand.slot !== 36 + index) await env.bot.moveSlotItem(wand.slot, 36 + index)
    env.bot.setQuickBarSlot(index)
    await ticks(env, 4)
}

/** A stack of `material` in the off hand, the block the fill or pour lays. */
async function offhandBlock(env, material, amount) {
    await giveVanilla(env, material, amount)
    const stack = env.bot.inventory.items().find(item => item.name === material && item.slot !== 45)
    await env.bot.equip(stack, 'off-hand')
    await ticks(env, 4)
    check(env, env.bot.inventory.slots[45]?.name === material, `${material} is in the off hand`)
}

const countAt = (env, cells, name) => cells.filter(([x, y, z]) => blockAtPosition(env, at(env, x, y, z))?.name === name).length

/** Waits until at least one cell holds `name` (a build batch lays a few blocks a tick), then lets the batch finish. */
async function laid(env, cells, name, waitTicks = 60) {
    await env.context.waitUntil(() => countAt(env, cells, name) > 0, { label: `${name} laid`, timeoutMs: waitTicks * 50 }).catch(() => {})
    await ticks(env, 20)
    return countAt(env, cells, name)
}

const line = (x, z0, z1, y = 0) => Array.from({ length: z1 - z0 + 1 }, (_, index) => [x, y, z0 + index])

async function sneakUseAir(env) {
    await lookUp(env)
    await withSneak(env, true, async () => {
        env.bot.activateItem(false)
        await ticks(env, 3)
        env.bot.deactivateItem()
        await ticks(env, 3)
    })
}

const CASES_IMPL = {
    /** Master Builder: a finished LINE guide, stone in the off hand, sneak + right-click lays stone along the guide. */
    async 'chalk_fill'(env) {
        const guide = line(3, -2, 2)
        await setupPhase(env, async () => {
            await buildArena(env)
            await learnOwner(env)
            await giveItem(env, 1)
            await selectItemInHotbar(env, 0)
            await drawGuide(env, [3, -2], [3, 2], 'LINE guide')
            await offhandBlock(env, 'stone', 16)
            record(env, 'wand and supply before the fill', { held: heldState(env), owners: env.notes.owners })
        })
        await finishSetup(env)
        const before = countAt(env, guide, 'stone')
        await sneakUseAir(env)
        const after = await laid(env, guide, 'stone')
        check(env, before === 0 && after >= 3, 'sneak + right-click with the guide and an off-hand block fills stone along the guide', { before, after, cells: guide.length })
    },

    /** Architect masterwork Master Plan: a flat CUBE rectangle, stone in the off hand, sneak + right-click fills the rectangle in one batch. */
    async 'chalk_master_plan'(env) {
        const cells = []
        for (let x = 2; x <= 4; x++) for (let z = -1; z <= 1; z++) cells.push([x, 0, z])
        await setupPhase(env, async () => {
            await buildArena(env)
            await qaSetup(env, 'skill', 'architect', 30)
            await learnTop(env, CHALK_LINE)
            env.notes.owners = [CHALK_LINE]
            const masterwork = await qaCall(env, 'masterwork', 'architect', 'on')
            check(env, masterwork?.ok === true, 'Architect masterwork is on', { masterwork })
            env.notes.masterworks = ['architect']
            await giveItem(env, 1)
            await selectItemInHotbar(env, 0)
            const modeOf = () => (heldState(env).split('architect_chalk_mode')[1] ?? '').slice(0, 60).match(/\b(line|polyline|circle|arc|sphere|cube)\b/)?.[1] ?? null
            const modes = [modeOf()]
            for (let step = 0; step < 6 && modeOf() !== 'cube'; step++) {
                await swapHands(env)
                await ticks(env, 4)
                modes.push(modeOf())
            }
            check(env, modeOf() === 'cube', 'swap-hands steps the wand to CUBE mode (read off the held stack)', { modes, held: heldState(env) })
            await drawGuide(env, [2, -1], [4, 1], 'flat CUBE rectangle')
            await offhandBlock(env, 'stone', 16)
        })
        await finishSetup(env)
        const before = countAt(env, cells, 'stone')
        await sneakUseAir(env)
        const after = await laid(env, cells, 'stone')
        check(env, before === 0 && after >= 6, 'sneak + right-click fills the flat rectangle with the off-hand block', { before, after, cells: cells.length })
    },

    /** Foundation Pour: stakes in hand, a chalk guide on a hotbar wand, stone in the off hand; left-click pours the guide full. */
    async 'gs_foundation'(env) {
        const guide = line(3, -2, 2)
        await setupPhase(env, async () => {
            await buildArena(env)
            for (const skill of ['excavation', 'architect']) {
                await qaSetup(env, 'skill', skill, 30)
                await qaSetup(env, 'knowledge', skill, 500)
            }
            await qaSetup(env, 'power', 40)
            const mutated = await qaCall(env, 'mutate', 'excavation', 'architect')
            check(env, mutated?.ok === true, 'excavation+architect mutation is created', { mutated })
            // Foundation Pour requires Chalk Line; once Architect is in a mutation only Master Builder's loan holds it.
            for (const id of [POUR_SLOT, LANDSHAPER, MASTER_BUILDER]) await learnTop(env, id)
            env.notes.owners = [POUR_SLOT, LANDSHAPER, MASTER_BUILDER]
            await giveWand(env, 1)
            await drawGuide(env, [3, -2], [3, 2], 'LINE guide on the hotbar wand')
            await giveItem(env, 1)
            await selectItemInHotbar(env, 0)
            check(env, hotbarOf(env, isWand) === 1 && /architect_chalk_points/.test(botItemState(env.bot.inventory.slots[37]) ?? ''), 'the wand still carries the guide in the hotbar', { wand: botItemState(env.bot.inventory.slots[37]) })
            await offhandBlock(env, 'stone', 32)
        })
        await finishSetup(env)
        const before = countAt(env, guide, 'stone')
        await leftClickBlock(env, at(env, 1, -1, -3))
        const after = await laid(env, guide, 'stone')
        check(env, before === 0 && after >= 3, 'left-click with the stakes pours stone along the chalk guide', { before, after, cells: guide.length })
    },

    /** Skyhook: a recorded Mason's Template and a chalk guide on a hotbar wand; sneak + right-click a block repeats the copy along the guide. */
    async 'mt_repeat'(env) {
        const region = []
        for (let x = 0; x <= 7; x++) for (let y = 0; y <= 2; y++) for (let z = 1; z <= 4; z++) region.push([x, y, z])
        const woolIn = () => WOOL.reduce((total, name) => total + countAt(env, region, name), 0)
        await setupPhase(env, async () => {
            await buildArena(env)
            await learnOwner(env)
            // Drawing the guide needs Chalk Line, which a mutated Architect holds through Master Builder's loan.
            await learnTop(env, MASTER_BUILDER)
            env.notes.owners = [...(env.notes.owners ?? []), MASTER_BUILDER]
            await giveItem(env, 1)
            await selectItemInHotbar(env, 0)
            const blank = heldSig(env)
            await setBlock(env, 3, 0, 0, 'minecraft:red_wool')
            await setBlock(env, 4, 0, 0, 'minecraft:blue_wool')
            await setBlock(env, 3, 1, 0, 'minecraft:green_wool')
            await untilBlock(env, at(env, 4, 0, 0), 'blue_wool')
            await untilBlock(env, at(env, 3, 1, 0), 'green_wool')
            // Opposite solid corners 3-4 ticks apart: a corner is only ever a clicked block, never the air beside one.
            await rightClickBlock(env, at(env, 3, 1, 0))
            await rightClickBlock(env, at(env, 4, 0, 0))
            await ticks(env, 6)
            check(env, /pattern/.test(heldSig(env)), 'two corners record a pattern into the Mason\'s Template', { blank, recorded: heldSig(env) })
            for (const [x, y] of [[3, 0], [4, 0], [3, 1]]) await setBlock(env, x, y, 0, 'minecraft:air')
            for (const wool of WOOL) await giveVanilla(env, wool, 16)
            await giveWand(env, 1)
            await drawGuide(env, [0, 2], [4, 2], 'LINE guide on the hotbar wand')
            env.bot.setQuickBarSlot(0)
            await ticks(env, 4)
            check(env, hotbarOf(env, isWand) === 1, 'the wand with the guide stays in the hotbar')
        })
        await finishSetup(env)
        const before = woolIn()
        await withSneak(env, true, () => rightClickBlock(env, at(env, -1, -1, -3)))
        await env.context.waitUntil(() => woolIn() > before, { label: 'repeat lays wool', timeoutMs: 3000 }).catch(() => {})
        await ticks(env, 20)
        const after = woolIn()
        check(env, before === 0 && after >= 3, 'sneak + right-click repeats the recorded copy along the chalk guide', { before, after })
    },
}

export const CASES = Object.freeze(CASES_IMPL)
