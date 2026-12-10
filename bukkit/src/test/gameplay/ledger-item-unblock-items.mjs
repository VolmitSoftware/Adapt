// Cases moved off the blocked list; see ledger-item-unblock-call.mjs for the fixture verb. Do not import ledger-item-extra.mjs.
import {
    buildArena, check, click, countBotInventory, closeWindow, finishSetup, giveItem, giveVanilla, nearestEntity, op, probe, qaCall, record, recordControl,
    rightClickAir, selectItemInHotbar, setBlock, setupPhase, summon, ticks, openBlockWindow,
} from './ledger-item-actions.mjs'
import { qaSetup } from './ledger-item-families.mjs'
import { learnOwner, lookUp, observe } from './ledger-item-bespoke.mjs'
import { fixtureJson } from './fixture-json.mjs'
import { unblockCall } from './ledger-item-unblock-call.mjs'

const WEBSHOT = 'adapt:ranged/webshot'
const RUNED_REFORGE = 'adapt:mutated/enchanting/adapt/crafting/first'
const GLOBE_BOTTLING = 'adapt:mutated/tragoul/adapt/brewing/third'
const BONE_HARVEST = 'adapt:tragoul/bone_harvest'
const CRAFTING_MASTERWORK = 'adapt:crafting/masterwork'

const strip = text => String(text ?? '').replace(/§./g, '')
let preferenceToken = 0

/** `/adaptqa preferences <player> <command>`: the preference fixture's reply (settings, menu slots). */
async function preferences(env, command) {
    const reply = await fixtureJson(env.context, `/adaptqa preferences ${env.name} ${command}`, `PREFERENCES ${command.split(' ')[0]}`, 10000)
    preferenceToken++
    return reply
}

const sneakSetting = state => state.settings.find(setting => setting.id === 'require-sneak')

/**
 * Opens Web Bomb's own preference menu and clicks its require-sneak control, as a player does from the skill menu; returns
 * the stored value read back afterwards.
 */
async function clickSneakPreference(env, want) {
    let state = await preferences(env, `open ${WEBSHOT}`)
    const setting = sneakSetting(state)
    check(env, Boolean(setting) && setting.visible === true, 'Web Bomb lists a visible require-sneak control', { settings: state.settings })
    // The adaptation page links its Settings page, where the personal controls sit.
    const settings = state.slots.find(item => strip(item.name) === 'Settings')
    check(env, Boolean(settings), 'the Web Bomb page shows its Settings button', { slots: state.slots.map(item => strip(item.name)) })
    await env.context.waitUntil(() => env.bot.currentWindow && env.bot.currentWindow.slots[settings.slot]?.name === String(settings.material).toLowerCase(),
        { label: 'Web Bomb page reaches the client', timeoutMs: 5000 })
    await click(env, settings.slot, 0, 0)
    let entry = null
    await env.context.waitUntil(async () => {
        state = await preferences(env, `snapshot ${WEBSHOT}`)
        entry = state.slots.find(item => strip(item.name) === strip(setting.label)) ?? null
        return Boolean(entry)
    }, { label: 'the Settings page opens', timeoutMs: 5000 }).catch(() => {})
    check(env, Boolean(entry), 'the require-sneak control shows in the Web Bomb menu', { label: setting.label, slots: state.slots.map(item => strip(item.name)) })
    await env.context.waitUntil(() => env.bot.currentWindow && env.bot.currentWindow.slots[entry.slot]?.name === String(entry.material).toLowerCase(),
        { label: 'Web Bomb menu reaches the client', timeoutMs: 5000 })
    await click(env, entry.slot, 0, 0)
    await env.context.waitUntil(async () => {
        state = await preferences(env, `snapshot ${WEBSHOT}`)
        return sneakSetting(state)?.value === want
    }, { label: `require-sneak becomes ${want}`, timeoutMs: 5000 }).catch(() => {})
    await closeWindow(env)
    const value = sneakSetting(state)?.value
    record(env, `require-sneak clicked to ${value}`, { stored: sneakSetting(state)?.stored })
    return value
}

/** Learns an adaptation at its top level. */
async function learnTop(env, id) {
    const first = await qaCall(env, 'learn', id, 1)
    const top = Number(first?.maxLevel ?? 1)
    const reply = first?.ok === true && top > 1 ? await qaCall(env, 'learn', id, top) : first
    check(env, reply?.ok === true && Number(reply.level) > 0, `${id} is learned`, { reply })
    return reply
}

/** Merges two skills through the real mutation path. */
async function mutate(env, lead, partner) {
    for (const skill of [lead, partner]) {
        await qaSetup(env, 'skill', skill, 30)
        await qaSetup(env, 'knowledge', skill, 300)
    }
    await qaSetup(env, 'power', 40)
    const reply = await qaCall(env, 'mutate', lead, partner)
    check(env, reply?.ok === true, `mutation ${lead}+${partner} is created through the real path`, { reply })
}

const probeCount = (state, id) => state.inventory.filter(entry => entry.id === id).reduce((total, entry) => total + entry.count, 0)
const strength = state => state.effects.find(effect => effect.id === 'minecraft:strength') ?? null

/** Bukkit inventory slot -> mineflayer window slot of the player inventory. */
const botSlot = slot => (slot === 40 ? 45 : slot < 9 ? 36 + slot : slot)

/** Drinks the held stack: holds use for the honey bottle's 40 ticks and a margin. */
async function drink(env) {
    await lookUp(env)
    await rightClickAir(env, { hold: 50 })
    await ticks(env, 6)
}

let hungerToken = 0
async function hunger(env, food) {
    const token = `ih${process.pid.toString(36)}${(++hungerToken).toString(36)}`
    await fixtureJson(env.context, `/adaptqa proof skillx ${env.name} hunger ${food} ${token}`, `PROOF ${token}`, 20000)
}

/** Kills tagged husks with real melee hits until Bone Harvest drops a globe; returns the globe as the client sees it. */
async function harvestGlobe(env) {
    const isGlobe = entity => entity.name === 'item' && /snowball|magma_cream|globe/.test(String(entity.getDroppedItem?.()?.name ?? ''))
    await giveVanilla(env, 'netherite_sword', 1)
    for (let kill = 0; kill < 14; kill++) {
        const sword = env.bot.inventory.items().find(item => item.name === 'netherite_sword')
        if (sword) await env.bot.equip(sword, 'hand')
        await summon(env, 'minecraft:husk', 2, 0, 0, '{NoAI:1b,Health:1f,DeathLootTable:"minecraft:empty",PersistenceRequired:1b}')
        const husk = await env.context.waitUntil(() => nearestEntity(env, entity => entity.name === 'husk', 6), { label: 'husk visible', timeoutMs: 5000 })
            .then(() => nearestEntity(env, entity => entity.name === 'husk', 6))
        await env.bot.lookAt(husk.position.offset(0, 1, 0), true)
        await env.bot.attack(husk)
        await ticks(env, 12)
        const globe = nearestEntity(env, isGlobe, 8)
        if (globe) {
            record(env, 'a husk killed with a melee hit dropped a Bone Harvest globe', { kills: kill + 1, item: globe.getDroppedItem?.()?.name })
            return globe
        }
    }
    check(env, false, 'a Bone Harvest globe dropped within 14 real kills')
    return null
}

/** Walks onto the globe (after its pickup delay) and reports bottles, potions and whether the globe is gone. */
async function walkOver(env, globe) {
    const before = await probe(env)
    await ticks(env, 12)
    await op(env, `/tp ${env.name} ${globe.position.x} ${globe.position.y} ${globe.position.z}`, /Teleported/)
    await ticks(env, 30)
    const after = await probe(env)
    await op(env, `/tp ${env.name} ${env.origin.x + 0.5} ${env.origin.y} ${env.origin.z + 0.5}`, /Teleported/)
    return {
        bottles: probeCount(after, 'minecraft:glass_bottle') - probeCount(before, 'minecraft:glass_bottle'),
        potions: probeCount(after, 'minecraft:potion') - probeCount(before, 'minecraft:potion'),
        globeGone: !Object.values(env.bot.entities).includes(globe) || !globe.isValid,
    }
}

const CASES_IMPL = {
    /** Web Snare: with require-sneak switched on in the Web Bomb menu, a right-click without sneaking throws nothing. */
    async 'webbomb_sneak_pref'(env) {
        await setupPhase(env, async () => {
            await buildArena(env)
            await learnOwner(env)
            await giveItem(env, 3)
            await selectItemInHotbar(env, 0)
        })
        await finishSetup(env)
        const on = await clickSneakPreference(env, 'ON')
        check(env, on === 'ON', 'clicking the control in the menu stores require-sneak ON', { value: on })
        await selectItemInHotbar(env, 0)
        await lookUp(env)
        const held = await observe(env, () => rightClickAir(env), { settleTicks: 30 })
        const spentOn = held.before.inventory - held.after.inventory
        check(env, spentOn === 0 && !held.spawned.some(entry => /snowball/.test(String(entry.type))), 'a right-click without sneaking throws no web bomb while require-sneak is on', { spentOn, spawned: held.spawned })
        const off = await clickSneakPreference(env, 'OFF')
        check(env, off === 'OFF', 'clicking the control again stores require-sneak OFF', { value: off })
        await selectItemInHotbar(env, 0)
        await lookUp(env)
        const thrown = await observe(env, () => rightClickAir(env), { settleTicks: 30 })
        const spentOff = thrown.before.inventory - thrown.after.inventory
        recordControl(env, { measure: 'web bombs a right-click without sneaking spends', positive: spentOn, negative: spentOff, setupOk: off === 'OFF', kind: 'preference-off' })
    },

    /** Runed Book: with a really crafted Masterwork piece in the off hand, a right-click presses its bonus into a blank book. */
    async 'rb_right'(env) {
        let rolled = null
        await setupPhase(env, async () => {
            await buildArena(env)
            // The bonus is rolled by a real craft with Crafting Masterwork, before Crafting is mutated.
            await qaSetup(env, 'skill', 'crafting', 30)
            await learnTop(env, CRAFTING_MASTERWORK)
            await giveVanilla(env, 'iron_ingot', 16)
            await giveVanilla(env, 'stick', 8)
            const table = await setBlock(env, 2, 0, 2, 'minecraft:crafting_table')
            const window = await openBlockWindow(env, table, /crafting/)
            for (let craft = 0; craft < 8 && !rolled; craft++) {
                for (const [cell, material] of [[2, 'iron_ingot'], [5, 'iron_ingot'], [8, 'stick']]) {
                    const source = window.slots.findIndex((item, slot) => slot >= window.inventoryStart && item?.name === material)
                    check(env, source >= 0, `${material} is in the inventory for the grid`)
                    await click(env, source, 0, 0)
                    await click(env, cell, 1, 0)
                    if (window.selectedItem) await click(env, source, 0, 0)
                }
                await env.context.waitUntil(() => window.slots[0]?.name === 'iron_sword', { label: 'iron sword result shows', timeoutMs: 3000 })
                await click(env, 0, 0, 0)
                const empty = window.slots.findIndex((item, slot) => slot >= window.inventoryStart && slot < window.inventoryEnd && !item)
                await click(env, empty, 0, 0)
                await ticks(env, 4)
                rolled = (await unblockCall(env, 'item', 'gear')).slots.find(entry => entry.type === 'minecraft:iron_sword' && entry.bonusShare > 0) ?? null
                record(env, `iron sword craft ${craft + 1}`, { rolled })
            }
            await closeWindow(env)
            check(env, Boolean(rolled), 'a hand-crafted iron sword rolled a Masterwork bonus', { rolled })
            await mutate(env, 'enchanting', 'crafting')
            await learnTop(env, RUNED_REFORGE)
            env.notes.owners = [RUNED_REFORGE]
            await giveItem(env, 1)
            const sword = env.bot.inventory.slots[botSlot(rolled.slot)]
            check(env, sword?.name === 'iron_sword', 'the client holds the rolled sword in the slot the server reports', { slot: rolled.slot, seen: sword?.name ?? null })
            await env.bot.equip(sword, 'off-hand')
            await ticks(env, 4)
            await selectItemInHotbar(env, 0)
        })
        await finishSetup(env)
        const before = await unblockCall(env, 'item', 'gear')
        const offBefore = before.slots.find(entry => entry.slot === 40)
        const bookBefore = before.slots.find(entry => entry.slot === before.heldSlot)
        check(env, offBefore?.bonusShare > 0 && bookBefore?.runedBook === true && bookBefore.bookShare === null, 'off hand holds the Masterwork sword and the main hand a blank Runed Book', { offBefore, bookBefore })
        await lookUp(env)
        await rightClickAir(env)
        await ticks(env, 6)
        const after = await unblockCall(env, 'item', 'gear')
        const offAfter = after.slots.find(entry => entry.slot === 40) ?? null
        const bookAfter = after.slots.find(entry => entry.slot === after.heldSlot) ?? null
        check(env, offAfter?.type === 'minecraft:iron_sword' && !(offAfter.bonusShare > 0) && bookAfter?.bookShare > 0,
            'the right-click pressed the sword\'s Masterwork bonus into the book (sword stripped, book holds a share)', { offAfter, bookAfter })
    },

    /** Blooded Vial: drinking it gives Strength for the ticks stored on the vial; a plain honey bottle gives none. */
    async 'bv_drink'(env) {
        await setupPhase(env, async () => {
            await buildArena(env)
            await giveItem(env, 1)
            await giveVanilla(env, 'honey_bottle', 1)
            await selectItemInHotbar(env, 0)
            await hunger(env, 6)
        })
        await finishSetup(env)
        const start = await probe(env)
        check(env, strength(start) === null, 'no Strength before drinking', { effects: start.effects })
        await drink(env)
        const drunk = await probe(env)
        const effect = strength(drunk)
        const vials = countBotInventory(env)
        // vial(1) stores 600 ticks (draughtTicksByLevel[0]); the read lags the drink by a few ticks.
        check(env, vials === 0 && effect && effect.duration > 500 && effect.duration <= 600, 'drinking the vial gives Strength for its stored ticks', { effect, vials })
        await op(env, `/effect clear ${env.name} minecraft:strength`, /Removed|no effect|Unable|effect/i).catch(() => {})
        await hunger(env, 6)
        const plain = env.bot.inventory.items().find(item => item.name === 'honey_bottle')
        let plainEffect = null
        if (plain) {
            await env.bot.equip(plain, 'hand')
            await ticks(env, 4)
            await drink(env)
            plainEffect = strength(await probe(env))
        }
        recordControl(env, { measure: 'Strength ticks after the drink', positive: effect?.duration ?? 0, negative: plainEffect?.duration ?? 0, setupOk: Boolean(plain), kind: 'vanilla', standIn: 'honey_bottle' })
    },

    /** Bottled Globe: a globe a real Bone Harvest kill dropped, walked over with an empty bottle, becomes a bottled potion. */
    async 'gb_pickup'(env) {
        await setupPhase(env, async () => {
            await buildArena(env)
            await qaSetup(env, 'skill', 'tragoul', 30)
            await learnTop(env, BONE_HARVEST)
            await mutate(env, 'tragoul', 'brewing')
            await learnTop(env, GLOBE_BOTTLING)
            env.notes.owners = [GLOBE_BOTTLING]
            await giveVanilla(env, 'glass_bottle', 4)
        })
        await finishSetup(env)
        const globe = await harvestGlobe(env)
        const learned = await walkOver(env, globe)
        check(env, learned.bottles === -1 && learned.potions === 1 && learned.globeGone, 'walking over the globe with a bottle bottles it: one bottle spent, one potion gained, globe gone', learned)
        await qaSetup(env, 'learn', GLOBE_BOTTLING, 0)
        const second = await harvestGlobe(env)
        const unlearned = await walkOver(env, second)
        recordControl(env, { measure: 'potions gained walking over a globe with a bottle', positive: learned.potions, negative: unlearned.potions, kind: 'unlearned', detail: unlearned })
    },
}

export const CASES = Object.freeze(CASES_IMPL)
