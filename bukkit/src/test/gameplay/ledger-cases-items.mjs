import { Blocked, ProofFailure, concreteItem, createEnv, disposeEnv, evidenceOf, giveTarget, giveRaw, giveVanilla, interactionOf, record, tallyTotal, botItemSig, controlOf, twinControl } from './ledger-item-actions.mjs'
import {
    guardBrewingStand, guardClickIntoFurnace, guardConsume, guardCraftIngredient, guardDispenser, guardEnchantingTable,
    guardGrindstone, guardHopperIntoFurnace, guardHopperIntoTakesItemBlock, guardInsertBlock, guardItemFrameArmorStandAllay, guardPlace,
    guardSmeltOrFuel, guardSmithingTable, guardStonecutterLoomCartography, guardUseVanilla, guardVillagerTrade, toolCrafter, toolOffhand,
    toolUnderlevel, qaSetup, learnEvery,
} from './ledger-item-families.mjs'
import { backpackCase, handledCase, learnOwner, loadReference } from './ledger-item-bespoke.mjs'
import { EXTRA, EXTRA_BLOCKED, OBTAINERS } from './ledger-item-extra.mjs'
import { HOPPER_CASES } from './ledger-item-hopper.mjs'
import { bpDeath, bpLogout, guardAnvil } from './ledger-item-lifecycle.mjs'

export const kinds = ['item-interaction']

const MODULE_FILES = [
    'bukkit/src/test/gameplay/ledger-cases-items.mjs',
    'bukkit/src/test/gameplay/ledger-item-actions.mjs',
    'bukkit/src/test/gameplay/ledger-item-families.mjs',
    'bukkit/src/test/gameplay/ledger-item-bespoke.mjs',
    'bukkit/src/test/gameplay/ledger-item-extra.mjs',
    'bukkit/src/test/gameplay/ledger-item-hopper.mjs',
    'bukkit/src/test/gameplay/ledger-item-lifecycle.mjs',
    'bukkit/src/test/gameplay/ledger-item-unblock.mjs',
    'bukkit/src/test/gameplay/ledger-item-unblock-call.mjs',
    'bukkit/src/test/gameplay/ledger-item-unblock-golem.mjs',
    'bukkit/src/test/gameplay/ledger-item-unblock-chalk.mjs',
    'bukkit/src/test/gameplay/ledger-item-unblock-items.mjs',
    'bukkit/src/test/gameplay/ledger-item-cases.json',
]

/** Generic guard families, keyed by interaction id. Golemancy recipe-book and trade ids reuse the matching guard. */
export const FAMILIES = Object.freeze({
    guard_smelt_or_fuel: guardSmeltOrFuel,
    guard_hopper_into_furnace: guardHopperIntoFurnace,
    guard_click_into_furnace: guardClickIntoFurnace,
    guard_craft_ingredient: guardCraftIngredient,
    guard_insert_block: guardInsertBlock,
    guard_hopper_into_takes_item_block: guardHopperIntoTakesItemBlock,
    guard_item_frame_armor_stand_allay: guardItemFrameArmorStandAllay,
    guard_consume: guardConsume,
    guard_dispenser: guardDispenser,
    guard_brewing_stand: guardBrewingStand,
    guard_enchanting_table: guardEnchantingTable,
    guard_anvil: guardAnvil,
    guard_grindstone: guardGrindstone,
    guard_smithing_table: guardSmithingTable,
    guard_stonecutter_loom_cartography: guardStonecutterLoomCartography,
    guard_place: guardPlace,
    guard_villager_trade: guardVillagerTrade,
    guard_use_vanilla: guardUseVanilla,
    tool_offhand: toolOffhand,
    tool_underlevel: toolUnderlevel,
    tool_crafter: toolCrafter,
    gl_recipe_book: guardCraftIngredient,
    gl_trade: guardVillagerTrade,
})

/** Backpack death and logout cases, owned by the lifecycle module. */
const LIFECYCLE = Object.freeze({ bp_death: bpDeath, bp_logout: bpLogout })

/** Route of one interaction id: { kind: 'family'|'backpack'|'handled'|'extra'|'blocked', run?, reason? } or null when unmapped. */
export function routeOf(interaction) {
    if (HOPPER_CASES[interaction]) return { kind: FAMILIES[interaction] ? 'family' : 'handled', name: interaction, run: HOPPER_CASES[interaction] }
    if (FAMILIES[interaction]) return { kind: 'family', name: interaction, run: FAMILIES[interaction] }
    if (LIFECYCLE[interaction]) return { kind: 'backpack', name: interaction, run: LIFECYCLE[interaction] }
    const backpack = backpackCase(interaction)
    if (backpack) return { kind: 'backpack', name: interaction, run: backpack }
    const handled = handledCase(interaction)
    if (handled) return { kind: 'handled', name: interaction, run: handled }
    if (EXTRA[interaction]) return { kind: 'extra', name: interaction, run: EXTRA[interaction] }
    if (EXTRA_BLOCKED[interaction]) return { kind: 'blocked', name: interaction, reason: EXTRA_BLOCKED[interaction] }
    return null
}

export function caseFiles() {
    return [...MODULE_FILES]
}

/** Vanilla items the guarded gesture does work for, used as the positive side of a family's negative control. */
export const STAND_INS = Object.freeze({
    guard_smelt_or_fuel: 'beef', guard_click_into_furnace: 'beef', guard_hopper_into_furnace: 'cobblestone',
    guard_hopper_into_takes_item_block: 'music_disc_13', guard_craft_ingredient: 'oak_planks', gl_recipe_book: 'oak_planks',
    guard_insert_block: 'music_disc_13', guard_item_frame_armor_stand_allay: 'stone', guard_consume: 'bread',
    guard_use_vanilla: 'snowball', guard_dispenser: 'arrow', guard_brewing_stand: 'blaze_powder',
    guard_enchanting_table: 'iron_sword', guard_anvil: 'iron_sword', guard_grindstone: 'iron_sword[enchantments={sharpness:3}]',
    guard_smithing_table: 'diamond_pickaxe', guard_stonecutter_loom_cartography: 'stone', guard_place: 'stone',
    guard_villager_trade: 'wheat', gl_trade: 'wheat', tool_offhand: 'snowball', tool_crafter: 'iron_pickaxe',
})

/** Cases whose item works for anyone: the control is the same gesture with a plain vanilla item that does nothing. */
export const VANILLA_TWINS = Object.freeze({
    orb_right_click: 'paper', orb_right_click_entity: 'paper', orb_double_fire: 'paper', mixed_throw: 'snowball',
    // Guards that hold whether or not the owner is learned: the vanilla item the same gesture does work for.
    bp_vanilla_bundling: 'bundle', bp_as_ingredient: 'oak_planks', portkey_offhand: 'snowball', eye_offhand: 'snowball',
    remote_place: 'redstone_torch',
    // A legacy chalk tool converts for anyone holding it; a plain stick does not.
    chalk_legacy: 'stick', legacy_upgrade: 'stick',
    // Guards that delegate to a family from a handled route: the family's stand-in for the same gesture.
    bottle_drink: 'potion', band_craft_loaded: 'leather',
})

/** Cases that assert an absence: the control is the legitimate twin, learned or the matching positive gesture. */
export const LEARNED_TWINS = Object.freeze(new Set(['bp_unlearned', 'tool_underlevel', 'chalk_level_gate']))
export const POSITIVE_TWINS = Object.freeze({
    bp_sneak: 'bp_open_main', bp_offhand: 'bp_open_main', ws_refuse: 'ws_right',
    bottle_craft_check: 'bottle_craft_swiftness',
})

/** Obtains a vanilla stack of one material (optionally with components) and points the item spec at it. */
export function vanillaObtain(spec) {
    const material = spec.split('[')[0]
    return async (env, amount) => {
        // A spec with components never shows up under its own text as an item name; the wait below is on the material.
        if (spec === material) await giveVanilla(env, spec, amount)
        else await giveRaw(env, spec, amount)
        await env.context.waitUntil(() => env.bot.inventory.items().some(item => item.name === material), { label: `client sees ${material}`, timeoutMs: 5000 })
        const held = env.bot.inventory.items().find(item => item.name === material)
        Object.assign(env.item, { probeId: `minecraft:${material}`, isCustom: false, material, name: null, sig: botItemSig(held), markers: [], give: null, family: null, variant: null })
        return null
    }
}

async function unlearnOwners(env) {
    const ids = new Set(env.notes.owners ?? [])
    if (env.item.family === 'backpack') ids.add('adapt:crafting/backpacks')
    await qaSetup(env, 'unmutate', { allow: ['NOT_MUTATED'] })
    for (const skill of env.notes.masterworks ?? []) await qaSetup(env, 'masterwork', skill, 'off')
    await learnEvery(env, [...ids], 0)
    record(env, 'control: owner adaptations unlearned after setup', { ids: [...ids] })
}

async function learnOwners(env) {
    await qaSetup(env, 'skill', 'crafting', 30)
    await learnOwner(env)
    if (env.item.family === 'backpack') await qaSetup(env, 'learn', 'adapt:crafting/backpacks', 3)
    record(env, 'control: owner adaptations learned after setup', { ids: env.notes.owners ?? [] })
}


/**
 * The negative control of a passed case: the same case body run once more where the feature under proof must not hold.
 * Guard families use a vanilla stand-in item the gesture works for; cases that assert an absence run their legitimate twin;
 * the rest unlearn the owner adaptation once setup is over, so the control reaches the same assertion. A control whose setup
 * failed, or that failed anywhere but at an assertion, is not a control (setupOk false, differs false).
 */
async function controlRun(entry, ctx, route, resolved, material, real) {
    const interaction = route.name
    const standIn = STAND_INS[interaction] ?? VANILLA_TWINS[interaction]
    const twinRoute = POSITIVE_TWINS[interaction] ? routeOf(POSITIVE_TWINS[interaction]) : null
    const kind = route.kind === 'family' || VANILLA_TWINS[interaction] ? 'vanilla' : twinRoute ? 'positive' : LEARNED_TWINS.has(interaction) ? 'learned' : 'unlearned'
    const twin = await createEnv(ctx, entry, kind === 'vanilla' ? { id: `minecraft:${(standIn ?? material).split('[')[0]}`, give: null, family: null } : resolved)
    twin.twin = kind
    twin.entry = entry
    if (kind === 'vanilla') twin.obtain = vanillaObtain(standIn ?? material)
    else twin.obtain = OBTAINERS[twin.item.id]
    if (kind === 'unlearned') twin.onSetupEnd = unlearnOwners
    if (kind === 'learned') twin.onSetupEnd = learnOwners
    let blocked = null
    let error = null
    let setupFailure = false
    try {
        if (kind !== 'vanilla') await qaSetup(twin, 'reset')
        await (twinRoute ?? route).run(twin)
    } catch (thrown) {
        if (thrown instanceof Blocked) blocked = thrown.message
        else if (thrown instanceof ProofFailure) setupFailure = thrown.setup === true
        else error = String(thrown?.message ?? thrown).slice(0, 300)
    } finally {
        await disposeEnv(twin)
    }
    const reached = kind === 'vanilla' || twin.setupDone === true
    if (kind === 'positive') {
        const worked = blocked === null && error === null && !setupFailure && reached
        return controlOf({
            measure: `${interaction} absent, ${POSITIVE_TWINS[interaction]} present`, setupOk: worked,
            positive: worked ? { effect: 'present', gesture: POSITIVE_TWINS[interaction] } : null, negative: { effect: 'absent', gesture: interaction },
            kind, ...(blocked ? { blocked } : {}), ...(error ? { setupError: error } : {}),
        })
    }
    const measured = twinControl(real.steps, twin.steps, { blocked, error, twinIsPositive: kind === 'learned' })
    const control = reached && !setupFailure ? measured : controlOf({ ...measured, setupOk: false })
    return { ...control, kind, ...(kind === 'vanilla' ? { standIn: standIn ?? material } : {}) }
}

export async function prove(entry, ctx) {
    const interaction = interactionOf(entry.id)
    const route = routeOf(interaction)
    if (!route) throw new Error(`item-interaction ${entry.id} has no family or bespoke case`)
    if (route.kind === 'blocked') {
        const clientOnly = entry.harness === 'real-client' ? 'needs real client: ' : ''
        return { status: 'blocked', evidence: { reason: `${clientOnly}${route.reason}`, interaction } }
    }
    const meta = loadReference(ctx.project).items.find(item => item.id === entry.item)
    const resolved = { ...concreteItem(entry.item), ...giveTarget(entry.item, meta?.obtain) }
    const env = await createEnv(ctx, entry, resolved)
    env.obtain = OBTAINERS[env.item.id]
    let material = null
    try {
        await route.run(env)
        if (route.kind === 'family' && !env.steps.some(step => step.before && step.after)) {
            throw new ProofFailure('guard passed without observing an item count before and after', evidenceOf(env))
        }
        material = env.item.material
        const evidence = { interaction, route: route.kind, ...evidenceOf(env) }
        await disposeEnv(env)
        env.disposed = true
        if (env.control) return { status: 'pass', evidence: { ...evidence, control: env.control } }
        evidence.control = await controlRun(entry, ctx, route, resolved, material, env)
        return { status: 'pass', evidence }
    } catch (error) {
        if (error instanceof Blocked) return { status: 'blocked', evidence: { reason: error.message, interaction, steps: env.steps } }
        if (error instanceof ProofFailure) {
            const counted = [...env.steps].reverse().find(step => step.before && step.after)
            const counts = counted ? ` (before ${tallyTotal(counted.before)}, after ${tallyTotal(counted.after)}, expected ${counted.expected ?? 'unchanged'})` : ''
            return { status: 'fail', evidence: { interaction, route: route.kind, ...error.evidence, reason: `${error.message}${counts}`.replace(/\s+/g, ' '), message: error.message } }
        }
        throw error
    } finally {
        if (!env.disposed) await disposeEnv(env)
    }
}
