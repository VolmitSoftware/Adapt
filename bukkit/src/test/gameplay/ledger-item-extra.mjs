import {
    at, block, blockAtPosition, botItemSig, uuidInts, setupPhase, finishSetup, botItemState, buildArena, check, checkConserved, closeWindow, equipOffhand,
    giveItem, giveRaw, giveVanilla, leftClickAir, leftClickBlock, matchesBot, moveToSlot, nearestEntity, op, openBlockWindow, probe,
    qaCall, record, rightClickAir, rightClickBlock, rightClickEntity, selectItemInHotbar, serverTicks, setBlock, shiftClick, snapshot, summon, swapHands,
    ticks, untilBlock, untilEntity, withSneak, settle, recordControl, click, fill,
} from './ledger-item-actions.mjs'
import { observe, prep, untouched, consumed, heldSig, learnOwner, lookUp, bottlePrep, storedSeconds, bombCooldownClear, noteBombThrow, tideBasin, anchorMenu, forgetStaleAnchors } from './ledger-item-bespoke.mjs'
import { placeCells, qaSetup, learnGolemancyNames } from './ledger-item-families.mjs'
import cases from './ledger-item-cases.json' with { type: 'json' }
import { fixtureJson } from './fixture-json.mjs'
import { PAIR_CASES, learnAbility, learnTop, mutatePair } from './ledger-item-pairs.mjs'
import { RANGED_CASES } from './ledger-item-ranged.mjs'
import { UNBLOCK_CASES, UNBLOCK_OBTAIN } from './ledger-item-unblock.mjs'

const posKey = position => `${position.x} ${position.y} ${position.z}`

/** Lead and partner skills of a mutation tool id: adapt:mutated/<lead>/adapt/<partner>/... */
export function pairOfItem(id) {
    const match = String(id).match(/^adapt:mutated\/([a-z_]+)\/adapt\/([a-z_]+)\//)
    return match ? { lead: match[1], partner: match[2] } : null
}

const GOLEM_ADAPTATIONS = ['animus_binding', 'node_weaving', 'frost_frame', 'copper_frame', 'iron_frame', 'bone_frame', 'runic_augments', 'masterwork', 'mending', 'guardian_core', 'gatherer_core', 'stasis']

async function learnGolemancy(env) {
    await learnGolemancyNames(env, GOLEM_ADAPTATIONS, 3)
    // The binding ritual charges experience levels (golemancy.bind.levels); a fresh actor has none.
    await op(env, `/xp set ${env.name} 30 levels`, /Set .* experience|Set experience/)
}

/** Mutates the pair through the real path, learns its ability slot and each parent at the top level, and names them as owners. */
async function learnPairSlot(env, pair, slot, parents = []) {
    await mutatePair(env, pair)
    const owners = [`adapt:mutated/${pair.lead}/adapt/${pair.partner}/${slot}`, ...parents]
    for (const id of owners) await learnTop(env, id)
    env.notes.owners = owners
}

/** Pet Collar is Crafting leading Taming's third ability. Its Beast Recall parent works through One Mind, the upgrade that fuses it. */
const learnCollar = env => learnPairSlot(env, { lead: 'crafting', partner: 'taming', ability: 'Pet Collar' }, 'third', ['adapt:taming/upgrade/one_mind'])

async function windowOpened(env, action, label) {
    await action()
    await env.context.waitUntil(() => env.bot.currentWindow, { label, timeoutMs: 4000 }).catch(() => {})
    const opened = Boolean(env.bot.currentWindow)
    check(env, opened, label, { openWindow: (await probe(env)).openWindow })
    await closeWindow(env)
}

// ---------------------------------------------------------------------------------------------------------------------
// Golems
// ---------------------------------------------------------------------------------------------------------------------

/** Sets the item under test from a probe entry, for items that no give path creates. */
async function adoptItem(env, entry) {
    env.item.probeId = entry.id
    env.item.isCustom = Boolean(entry.custom)
    env.item.material = String(entry.material).replace(/^minecraft:/, '')
    env.item.name = entry.name ?? null
    await env.context.waitUntil(() => env.bot.inventory.items().some(item => item.name === env.item.material), { label: `client sees ${env.item.material}`, timeoutMs: 5000 })
    const held = env.bot.inventory.items().find(item => item.name === env.item.material)
    env.item.sig = botItemSig(held)
    record(env, `adopted ${entry.id}`, { material: env.item.material })
    return entry
}

async function holdEntry(env, predicate) {
    const entry = (await probe(env)).inventory.find(predicate)
    check(env, Boolean(entry), 'the wanted stack is in the inventory')
    if (entry.slot < 9) env.bot.setQuickBarSlot(entry.slot)
    await ticks(env, 4)
    return entry
}

const HOSTILES = ['#minecraft:undead', 'minecraft:creeper', 'minecraft:spider', 'minecraft:cave_spider', 'minecraft:witch', 'minecraft:enderman', 'minecraft:slime']

/** Removes natural hostiles a summoned snow golem would walk toward. A kill with no match sends no reply, so misses time out fast. */
async function killHostiles(env) {
    for (const type of HOSTILES) {
        await op(env, `/execute at ${env.name} run kill @e[type=${type},tag=!${env.tag},distance=..64]`, /Killed|No entity|No entities/, 400).catch(() => {})
    }
}

/** Hands a blank core to a fresh snow golem and runs the binding ritual; the core is spent and the golem is bound. */
async function bindGolem(env) {
    await learnGolemancy(env)
    // the binding ritual charges experience levels (golemancy.bind.levels); a fresh actor has none and the ritual is refused
    await op(env, `/xp set ${env.name} 30 levels`, /Set .* experience|Set experience/)
    await qaSetup(env, 'give', 'golemancy:blank_core', 1)
    const blankCores = async () => (await probe(env)).inventory.filter(entry => /^golemancy:blank_core(\/|$)/.test(entry.id)).reduce((sum, entry) => sum + entry.count, 0)
    await holdEntry(env, entry => /^golemancy:blank_core(\/|$)/.test(entry.id))
    // The ritual aborts once golem and owner are over 4 blocks apart (GolemAnimusBinding OWNER_REACH). A snow golem walks toward
    // any hostile in range before the ritual freezes it, so clear hostiles first, summon it 2 blocks out and bind at once.
    await killHostiles(env)
    await summon(env, 'minecraft:snow_golem', 2, 0, 0, '{}')
    const golem = await untilEntity(env, entity => entity.name === 'snow_golem', 'snow golem visible')
    const before = await blankCores()
    await sneakUse(env, golem, 90)
    const after = await blankCores()
    check(env, after === before - 1, 'the binding ritual spent one blank core: the golem is bound', { before, after })
    return golem
}

async function sneakUse(env, entity, wait = 10) {
    await withSneak(env, true, async () => {
        await env.bot.lookAt(entity.position.offset(0, 0.9, 0), true)
        env.bot._client.write('use_entity', { target: entity.id, hand: 0, location: { x: 0, y: 0, z: 0 }, sneaking: true })
        await ticks(env, wait)
    })
}

const CRATE_SIGNATURE = 'adapt:mutated/crafting/adapt/architect/first'

/**
 * Everything the Prefab Crate craft needs: the crafting+architect signature, a Mason's Template holding a recorded copy
 * (recorded through Skyhook, the template's owner, since the crate recipe refuses a blank template), the blocks that copy
 * packs, and a chest. Returns the template's material.
 */
async function crateIngredients(env) {
    for (const skill of ['crafting', 'architect']) {
        await qaSetup(env, 'skill', skill, 30)
        await qaSetup(env, 'knowledge', skill, 500)
    }
    await qaSetup(env, 'power', 40)
    const mutated = await qaSetup(env, 'mutate', 'crafting', 'architect', { allow: ['ALREADY_MUTATED'] })
    const learned = await qaSetup(env, 'learn', CRATE_SIGNATURE, 1)
    const skyhook = await qaSetup(env, 'learn', 'adapt:architect/upgrade/skyhook', 1)
    const template = await qaSetup(env, 'give', 'architect/tool/masons_template', 1)
    record(env, 'Prefab Crate signature learned and a template given', { mutated: mutated?.result, learned: learned?.ok, skyhook: skyhook?.ok, template: template?.slots?.[0]?.id ?? null })
    env.notes.owners = [CRATE_SIGNATURE]
    await holdEntry(env, entry => /masons_template/.test(entry.id))
    const blank = heldSig(env)
    await recordTemplate(env)
    check(env, heldSig(env) !== blank, 'two corners record a pattern into the Mason\'s Template', { blank, recorded: heldSig(env) })
    for (const [x, y] of [[3, 0], [4, 0], [3, 1]]) await setBlock(env, x, y, 0, 'minecraft:air')
    for (const wool of ['red_wool', 'blue_wool', 'green_wool']) await giveVanilla(env, wool, 1)
    await giveVanilla(env, 'chest', 1)
    return String(template?.slots?.[0]?.material ?? '').replace(/^minecraft:/, '')
}

/** Crafts the recorded template and a chest at a table and returns the Prefab Crate's probe entry. */
async function craftCrate(env, material) {
    const table = await setBlock(env, 2, 0, 0, 'minecraft:crafting_table')
    const window = await openBlockWindow(env, table, /crafting/)
    const source = name => window.slots.findIndex((item, slot) => slot >= window.inventoryStart && item?.name === name)
    await moveToSlot(env, source(material), 1)
    await moveToSlot(env, source('chest'), 2)
    await ticks(env, 8)
    check(env, Boolean(window.slots[0]), 'a Mason\'s Template and a chest craft into a Prefab Crate', { material, result: window.slots[0]?.name ?? null })
    await shiftClick(env, 0)
    await ticks(env, 6)
    await closeWindow(env)
    const entry = (await probe(env)).inventory.find(item => /prefab_crate/.test(item.id))
    check(env, Boolean(entry), 'the Prefab Crate is in the inventory')
    return entry
}

const OBTAIN = {
    /** Prefab Crate signature (crafting lead, architect partner): a recorded Mason's Template and a chest craft into the crate. */
    async 'adapt:crafting/tool/prefab_crate'(env) {
        return adoptItem(env, await craftCrate(env, await crateIngredients(env)))
    },
    async 'golemancy:dormant_golem'(env) {
        const golem = await bindGolem(env)
        await qaSetup(env, 'give', 'golemancy:crook', 1)
        await holdEntry(env, entry => /^golemancy:crook(\/|$)/.test(entry.id))
        await sneakUse(env, golem, 20)
        const entry = (await probe(env)).inventory.find(item => /dormant_golem/.test(item.id))
        check(env, Boolean(entry), 'the crook packed the bound golem into a Dormant Golem')
        return adoptItem(env, entry)
    },
    async 'golemancy:shattered_core'(env) {
        await bindGolem(env)
        // A bound golem leaves a Shattered Core only from Golem Mending's shatterLevel (4); learnGolemancy learns everything at 3.
        await learnTop(env, 'adapt:golem/mending')
        await op(env, `/kill @e[tag=${env.tag},type=minecraft:snow_golem]`, /Killed|No entity/)
        await ticks(env, 20)
        const drop = nearestEntity(env, entity => entity.name === 'item', 16)
        check(env, Boolean(drop), 'a dying bound golem drops a Shattered Core')
        await op(env, `/tp ${env.name} ${drop.position.x} ${drop.position.y} ${drop.position.z}`, /Teleported/)
        await ticks(env, 40)
        const entry = (await probe(env)).inventory.find(item => /shattered_core/.test(item.id))
        check(env, Boolean(entry), 'the owner picked the Shattered Core up')
        return adoptItem(env, entry)
    },
    async 'adapt:mixed_splash'(env) {
        await qaSetup(env, 'skill', 'brewing', 30)
        // Guard ids name the shared item guard as their source; the mix recipe belongs to the Witch's Shelf throw.
        await learnOwner(env, 5, 'mixed_throw')
        // Witch's Shelf mixes harmful effects only (Rules.harmfulOnly); a beneficial pair is left to vanilla brewing.
        await giveRaw(env, 'splash_potion[potion_contents={potion:"minecraft:weakness"}]', 1)
        await giveRaw(env, 'splash_potion[potion_contents={potion:"minecraft:slowness"}]', 1)
        await giveVanilla(env, 'glowstone_dust', 1)
        await giveVanilla(env, 'blaze_powder', 1)
        // Witch's Shelf mixes in a brewing stand: splash bottles, glowstone ingredient, fuel; the holder's click starts a 400 tick mix.
        const stand = await setBlock(env, 2, 0, 0, 'minecraft:brewing_stand')
        const window = await openBlockWindow(env, stand, /brewing/)
        const source = name => window.slots.findIndex((item, slot) => slot >= window.inventoryStart && item?.name === name)
        await moveToSlot(env, source('blaze_powder'), 4)
        await moveToSlot(env, source('glowstone_dust'), 3)
        for (const bottle of [0, 1]) await moveToSlot(env, source('splash_potion'), bottle)
        // The pour empties every bottle slot but one, which holds the mix.
        const mixed = () => { const filled = [0, 1, 2].filter(slot => window.slots[slot]); return filled.length === 1 ? filled[0] : undefined }
        const done = await env.context.waitUntil(() => mixed() !== undefined, { label: 'mixed splash poured', timeoutMs: 30000 }).then(() => true, () => false)
        check(env, done, 'two splash potions mix into one mixed splash in the brewing stand', { bottles: [0, 1, 2].map(slot => window.slots[slot]?.name ?? null), ingredient: window.slots[3]?.name ?? null, fuel: window.slots[4]?.name ?? null })
        await shiftClick(env, mixed())
        await ticks(env, 6)
        await closeWindow(env)
        const inventory = (await probe(env)).inventory
        const entry = inventory.find(item => item.custom && /mixed_splash/.test(item.id))
        // WitchsShelf.bottleMix swaps the pour for the registered item only where declared content exists (modded); on Bukkit
        // the mix stays a vanilla splash potion and no Adapt handler owns its throw.
        const plainMix = inventory.find(item => !item.custom && String(item.id).replace(/^minecraft:/, '') === 'splash_potion')
        if (!entry && plainMix) {
            record(env, 'the mix poured as a vanilla splash potion', { mix: plainMix })
            block(env, 'Mixed Splash is registered only where declared content exists (modded); on Bukkit the Witch\'s Shelf mix stays a vanilla splash potion')
        }
        check(env, Boolean(entry), 'the mixed splash is a custom item', { inventory: inventory.map(item => item.id) })
        return adoptItem(env, entry)
    },
}

/** Golem item kinds RevealRules.reveals lists: crook, placed node, blank or role core, dormant golem. */
const REVEALING_GOLEM_ITEM = /^golemancy:(crook|node\/|blank_core|core\/|dormant_golem)/
const GOLEM_DISPLAYS = /display|marker|interaction/

const golemDisplays = env => Object.values(env.bot.entities).filter(entity => GOLEM_DISPLAYS.test(entity.name ?? '')).length

/** Selects the stack, waits for the reveal to settle, and counts the display entities in view. */
async function displaysWhileHolding(env, predicate) {
    await holdEntry(env, predicate)
    await ticks(env, 40)
    return golemDisplays(env)
}

/** The node hitbox (an interaction entity, visible to everyone) on the top face of the block at (3, -1, dz). */
function nodeHitbox(env, dz) {
    const anchor = at(env, 3, -1, dz)
    const centre = { x: anchor.x + 0.5, y: anchor.y + 1, z: anchor.z + 0.5 }
    return Object.values(env.bot.entities).find(entity => entity.name === 'interaction'
        && Math.abs(entity.position.x - centre.x) < 1 && Math.abs(entity.position.y - centre.y) < 1.5 && Math.abs(entity.position.z - centre.z) < 1)
}

/**
 * Places one of two given nodes on a face no other case uses, so a node left by an earlier case cannot stand in for it, and keeps
 * the second node in hand: a node is a reveal item, and the node's displays are shown only while one is held.
 */
async function placeNode(env, dz) {
    await setupPhase(env, async () => {
        await buildArena(env)
        await learnGolemancy(env)
        env.notes.owners = ['adapt:golem/node_weaving']
        await giveItem(env, 2)
        // The reveal arms on a held-slot change, and a give into the selected slot sends none: select away, then back.
        env.bot.setQuickBarSlot(8)
        await ticks(env, 2)
        await selectItemInHotbar(env, 0)
    })
    await finishSetup(env)
    const held = () => env.bot.heldItem?.count ?? 0
    const before = held()
    await withSneak(env, true, () => rightClickBlock(env, at(env, 3, -1, dz)))
    await env.context.waitUntil(() => nodeHitbox(env, dz), { label: 'node hitbox visible', timeoutMs: 3000 }).catch(() => {})
    const node = nodeHitbox(env, dz)
    const nearby = Object.values(env.bot.entities).filter(entity => entity !== env.bot.entity && entity.position.distanceTo(env.bot.entity.position) < 8).map(entity => entity.name ?? entity.type)
    check(env, Boolean(node) && held() === before - 1, 'the node entity exists after sneak + right-click on a face', { before, after: held(), nearby })
    return node
}

const GOLEM = {
    async core_bind(env) {
        await setupPhase(env, async () => {
            await buildArena(env)
            await learnGolemancy(env)
            env.notes.owners = ['adapt:golem/animus_binding']
            await op(env, `/xp set ${env.name} 30 levels`, /Set .* experience|Set experience/)
            await giveItem(env, 1)
            await selectItemInHotbar(env, 0)
            await killHostiles(env)
        })
        await finishSetup(env)
        // the ritual aborts once golem and owner are over 4 blocks apart, so the golem stands 2 blocks out
        await summon(env, 'minecraft:snow_golem', 2, 0, 0, '{}')
        const golem = await untilEntity(env, entity => entity.name === 'snow_golem', 'snow golem visible')
        const before = await snapshot(env)
        await sneakUse(env, golem, 90)
        const after = await snapshot(env)
        checkConserved(env, 'the blank core is spent by the binding ritual', before, after, { expectedDelta: -1 })
    },
    /**
     * A role core is the binding core for an unbound golem (GolemAnimusBinding takes the held core as the golem's fixed primary
     * core); a golem already bound refuses it with "That golem is already bound". So the role core binds a fresh snow golem.
     */
    async 'core_role_bind'(env) {
        let golem
        await setupPhase(env, async () => {
            await buildArena(env)
            await learnGolemancy(env)
            const role = /core\/([a-z_]+)/.exec(env.item.probeId ?? env.item.id)?.[1]
            env.notes.owners = role ? [`adapt:golem/${role}_core`] : []
            for (const owner of env.notes.owners) await learnTop(env, owner)
            await op(env, `/xp set ${env.name} 30 levels`, /Set .* experience|Set experience/)
            await giveItem(env, 1)
            await selectItemInHotbar(env, 0)
            await killHostiles(env)
            await summon(env, 'minecraft:snow_golem', 2, 0, 0, '{}')
            golem = await untilEntity(env, entity => entity.name === 'snow_golem', 'snow golem visible')
        })
        await finishSetup(env)
        const before = await snapshot(env)
        await sneakUse(env, golem, 90)
        const after = await snapshot(env)
        checkConserved(env, 'the role core is spent assigning the role', before, after, { expectedDelta: -1 })
    },
    async crook_entity(env) {
        await buildArena(env)
        const golem = await bindGolem(env)
        await giveItem(env, 1)
        await giveVanilla(env, 'iron_hoe', 1)
        const opens = async predicate => {
            await holdEntry(env, predicate)
            await rightClickEntity(env, golem)
            await ticks(env, 8)
            const opened = Boolean(env.bot.currentWindow)
            const openWindow = (await probe(env)).openWindow
            await closeWindow(env)
            return { opened, openWindow }
        }
        // The plain hoe goes first so the crook's entity-click echo cannot reach it.
        const plain = await opens(entry => entry.id === 'minecraft:iron_hoe')
        const crook = await opens(entry => entry.id === env.item.probeId)
        check(env, crook.opened, 'right-click on the own golem with the crook opens the golem window', { openWindow: crook.openWindow })
        recordControl(env, { measure: 'golem window opened by right-click on the own golem', positive: crook.opened, negative: plain.opened, plainWindow: plain.openWindow })
    },
    async gl_reveal(env) {
        await buildArena(env)
        // The item first: a dormant golem or shattered core obtain consumes the golem it binds, and a given blank core would merge.
        await giveItem(env, 1)
        await bindGolem(env)
        await giveVanilla(env, 'stick', 1)
        const reveals = REVEALING_GOLEM_ITEM.test(env.item.id)
        if (!reveals) await qaSetup(env, 'give', 'golemancy:crook', 1)
        env.bot.setQuickBarSlot(8)
        await ticks(env, 30)
        const empty = golemDisplays(env)
        const stick = await displaysWhileHolding(env, entry => entry.id === 'minecraft:stick')
        const held = await displaysWhileHolding(env, entry => entry.id === env.item.probeId)
        let pair
        if (reveals) {
            check(env, held > stick, 'holding the golem item reveals labels or outlines (display entities appear)', { empty, stick, held })
            pair = { positive: held, negative: stick }
        } else {
            // Blank nodes, runes, shattered cores and masterwork hearts are not reveal items: only a crook, node, core or dormant golem is.
            const crook = await displaysWhileHolding(env, entry => /^golemancy:crook(\/|$)/.test(entry.id))
            check(env, held <= stick && crook > held, 'holding this golem item reveals nothing; a crook beside the same golem does', { empty, stick, held, crook })
            pair = { positive: crook, negative: held }
        }
        recordControl(env, { measure: 'golem display entities in view while holding', ...pair })
    },
    async dg_place(env) {
        await buildArena(env)
        await giveItem(env, 1)
        await selectItemInHotbar(env, 0)
        const golemsSince = start => env.spawned.slice(start).filter(entry => /golem/.test(entry.type))
        const spawned = env.spawned.length
        const before = await snapshot(env)
        await rightClickBlock(env, at(env, 3, -1, 3))
        await ticks(env, 30)
        const after = await snapshot(env)
        checkConserved(env, 'placing the dormant golem spends the item', before, after, { expectedDelta: -1 })
        check(env, blockAtPosition(env, at(env, 3, 0, 3)).name === 'air', 'no block was placed')
        const awakened = golemsSince(spawned)
        check(env, awakened.length > 0, 'the golem was awakened', { spawned: env.spawned.slice(spawned) })
        // Control: the plain base material used the same way awakens nothing.
        await giveVanilla(env, env.item.material, 1)
        await holdEntry(env, entry => entry.id === `minecraft:${env.item.material}`)
        const plainStart = env.spawned.length
        await rightClickBlock(env, at(env, 3, -1, -3))
        await ticks(env, 30)
        recordControl(env, { measure: 'golems awakened by placing the stack', positive: awakened.length, negative: golemsSince(plainStart).length, material: env.item.material })
    },
    async 'node_open'(env) {
        const node = await placeNode(env, 2)
        // NodeGestures opens the panel only for a crook in the main hand; the crook also keeps the node revealed.
        await qaSetup(env, 'give', 'golemancy:crook', 1)
        const opens = async predicate => {
            await holdEntry(env, predicate)
            await rightClickEntity(env, node)
            await ticks(env, 8)
            const opened = Boolean(env.bot.currentWindow)
            const openWindow = (await probe(env)).openWindow
            await closeWindow(env)
            return { opened, openWindow }
        }
        const plain = await opens(entry => entry.id === env.item.probeId)
        const crook = await opens(entry => /^golemancy:crook(\/|$)/.test(entry.id))
        check(env, crook.opened, 'right-click on the placed node opens its panel', { openWindow: crook.openWindow })
        recordControl(env, { measure: 'node panel opened by right-click on the node', positive: crook.opened, negative: plain.opened })
    },
    async 'node_break'(env) {
        const node = await placeNode(env, -2)
        const id = node.id
        for (let hit = 0; hit < 6; hit++) { await env.bot.attack(node); await ticks(env, 6) }
        const survived = Boolean(env.bot.entities[id])
        check(env, survived, 'the node entity survived six attacks')
        // Control: the owner's sneak + left-click with a crook is the one gesture that removes a node.
        await qaSetup(env, 'give', 'golemancy:crook', 1)
        await holdEntry(env, entry => /^golemancy:crook(\/|$)/.test(entry.id))
        await withSneak(env, true, async () => { await env.bot.attack(node); await ticks(env, 10) })
        await ticks(env, 10)
        recordControl(env, { measure: 'node hitbox still present after the attacks', positive: Boolean(env.bot.entities[id]), negative: survived })
    },
}

// ---------------------------------------------------------------------------------------------------------------------
// Template, crate, elevator
// ---------------------------------------------------------------------------------------------------------------------

async function buildPattern(env) {
    await setBlock(env, 3, 0, 0, 'minecraft:red_wool')
    await setBlock(env, 4, 0, 0, 'minecraft:blue_wool')
    await setBlock(env, 3, 1, 0, 'minecraft:green_wool')
    await untilBlock(env, at(env, 4, 0, 0), 'blue_wool')
    await untilBlock(env, at(env, 3, 1, 0), 'green_wool')
}

const WOOL = ['red_wool', 'blue_wool', 'green_wool']
const SKYHOOK = 'adapt:architect/upgrade/skyhook'
const WRECKING_HAND = 'adapt:architect/upgrade/wrecking_hand'

/** Records the pattern from two solid opposite corners, each a separate click a pause apart, and waits out the last corner's bind. */
async function recordTemplate(env) {
    await buildPattern(env)
    await rightClickBlock(env, at(env, 3, 1, 0))
    await serverTicks(env, 8)
    await rightClickBlock(env, at(env, 4, 0, 0))
    await serverTicks(env, 8)
}

/** The blocks a stamp pays for, carried in the inventory. */
async function giveWool(env) {
    for (const wool of WOOL) await giveVanilla(env, wool, 4)
}

/** Learns an architect upgrade on top of the prep's Skyhook. */
async function learnUpgrade(env, id, level) {
    const reply = await qaCall(env, 'learn', id, level)
    check(env, reply?.ok === true && Number(reply.level) >= level, `${id} is learned at level ${level}`, { reply })
}

/** Previews the recorded copy on the floor of the counted row, then builds it with a second click a pause later. */
async function stampFloor(env) {
    const wool = woolCount(env)
    await rightClickBlock(env, at(env, 3, -1, 3))
    const preview = woolCount(env)
    await serverTicks(env, 8)
    await rightClickBlock(env, at(env, 3, -1, 3))
    await env.context.waitUntil(() => woolCount(env) > wool, { label: 'the stamp lays wool', timeoutMs: 3000 }).catch(() => {})
    await ticks(env, 6)
    return { wool, preview, built: woolCount(env) }
}

const woolCount = env => WOOL.reduce((count, name) => count + [...Array(12).keys()].reduce((inner, dx) => inner + [0, 1, 2].filter(dy => blockAtPosition(env, at(env, dx, dy, 3))?.name === name).length, 0), 0)

const TEMPLATE = {
    async 'mt_copy'(env) {
        await prep(env)
        await buildPattern(env)
        const blank = heldSig(env)
        // Two different solid corners 3-4 ticks apart: a quick deliberate copy, not a held repeat.
        await rightClickBlock(env, at(env, 3, 1, 0))
        await rightClickBlock(env, at(env, 4, 0, 0))
        await ticks(env, 8)
        const recorded = heldSig(env)
        check(env, /pattern/.test(recorded), 'two opposite corners clicked 3-4 ticks apart record the pattern into the template', { blank, recorded })
    },
    async 'mt_stamp'(env) {
        await prep(env, { setup: () => giveWool(env) })
        await recordTemplate(env)
        const { wool, preview, built } = await stampFloor(env)
        check(env, preview === wool, 'the first click previews without building', { wool, preview })
        check(env, built > wool, 'the second click stamps the recorded blocks', { wool, built })
    },
    async 'mt_turn'(env) {
        // Mirroring needs Skyhook level 2.
        await prep(env, { setup: () => learnUpgrade(env, SKYHOOK, 3) })
        await recordTemplate(env)
        const before = heldSig(env)
        await leftClickBlock(env, at(env, 3, -1, 3))
        const rotated = heldSig(env)
        await withSneak(env, true, () => leftClickBlock(env, at(env, 3, -1, 3)))
        check(env, rotated !== before, 'left-click rotates the held pattern', { before, rotated })
        check(env, heldSig(env) !== rotated, 'sneak + left-click mirrors it', { rotated, mirrored: heldSig(env) })
    },
    async 'mt_undo'(env) {
        await prep(env, {
            setup: async () => {
                await learnUpgrade(env, WRECKING_HAND, 1)
                env.notes.owners = [...env.notes.owners, WRECKING_HAND]
                await giveWool(env)
            },
        })
        await recordTemplate(env)
        const { wool, built } = await stampFloor(env)
        check(env, built > wool, 'the stamp built the copy to undo', { wool, built })
        await lookUp(env)
        await withSneak(env, true, () => rightClickAir(env))
        await env.context.waitUntil(() => woolCount(env) < built, { label: 'the undo lifts the stamp', timeoutMs: 3000 }).catch(() => {})
        check(env, woolCount(env) < built, 'sneak + right-click on air removed the last stamp', { built, after: woolCount(env) })
    },
    async 'mt_mode'(env) {
        await prep(env, {
            setup: async () => {
                await learnUpgrade(env, WRECKING_HAND, 1)
                env.notes.owners = [...env.notes.owners, WRECKING_HAND]
            },
        })
        await recordTemplate(env)
        const stamp = heldSig(env)
        await swapHands(env)
        // The held template itself must flip to replace: a swap the template does not catch also changes the main hand.
        const replacing = heldSig(env)
        check(env, !/replace\\?"?:\s*true/.test(stamp) && /replace\\?"?:\s*true/.test(replacing), 'swap-hands toggles stamp/replace', { stamp, replacing })
        check(env, !(await probe(env)).inventory.some(entry => entry.slot === 40), 'the swap itself was cancelled')
    },
    async cr_craft(env) {
        const material = await setupPhase(env, async () => {
            await buildArena(env)
            return crateIngredients(env)
        })
        await finishSetup(env)
        await craftCrate(env, material)
        await settle(env)
        const left = (await probe(env)).inventory.filter(entry => /^minecraft:(red|blue|green)_wool$/.test(entry.id)).reduce((total, entry) => total + entry.count, 0)
        check(env, left === 0, 'the crate took the three wool blocks the recorded copy needs from the inventory', { left })
    },
    async cr_left(env) {
        await prep(env)
        const before = heldSig(env)
        await leftClickAir(env)
        await leftClickBlock(env, at(env, 3, -1, 0))
        check(env, heldSig(env) !== before, 'left-click rotates the crate', { was: before, now: heldSig(env) })
    },
    async cr_right_block(env) {
        await prep(env)
        const wool = woolCount(env)
        await rightClickBlock(env, at(env, 3, -1, 3))
        await rightClickBlock(env, at(env, 3, -1, 3))
        await ticks(env, 10)
        const state = await snapshot(env)
        check(env, state.inventory === 0 && woolCount(env) > wool, 'two right-clicks preview then unfold the crate: crate spent, blocks placed', { inventory: state.inventory, wool, now: woolCount(env) })
    },
}

const ELEVATOR = {
    async 'el_place'(env) {
        await prep(env, { learn: true, amount: 2 })
        // One placement: a second click into open air at (3,3,0) also placed a block there and spent the second elevator.
        const result = await observe(env, async () => {
            await rightClickBlock(env, at(env, 3, -1, 0))
        })
        check(env, blockAtPosition(env, at(env, 3, 0, 0)).name !== 'air', 'the elevator block stands where it was placed', { found: blockAtPosition(env, at(env, 3, 0, 0)).name })
        consumed(env, result, 1, 'one elevator spent per placement')
    },
    async 'el_jump'(env) {
        await elevatorPair(env)
        const y = env.bot.entity.position.y
        env.bot.setControlState('jump', true)
        await ticks(env, 6)
        env.bot.setControlState('jump', false)
        await ticks(env, 20)
        check(env, env.bot.entity.position.y > y + 2, 'jumping on the lower elevator teleports up to the aligned one', { from: y, to: env.bot.entity.position.y })
    },
    async 'el_sneak'(env) {
        await elevatorPair(env, { top: true })
        const y = env.bot.entity.position.y
        await withSneak(env, true, () => ticks(env, 10))
        await ticks(env, 10)
        check(env, env.bot.entity.position.y < y - 2, 'sneaking on the upper elevator teleports down', { from: y, to: env.bot.entity.position.y })
    },
    async 'el_break'(env) {
        await prep(env, { learn: true, amount: 1 })
        await rightClickBlock(env, at(env, 3, -1, 0))
        // The unlearned control places nothing; its break finds air and drops nothing.
        const spot = await untilBlock(env, at(env, 3, 0, 0), 'note_block').catch(() => null)
        // A player break: `/setblock ... destroy` fires no break event, so the elevator handler never saw it.
        if (spot?.name === 'note_block') await env.bot.dig(spot, true)
        await ticks(env, 10)
        const state = await snapshot(env)
        check(env, spot?.name === 'note_block' && state.inventory + state.ground === 1, 'breaking the elevator drops one elevator item, not the vanilla block', { placed: spot?.name ?? null, inventory: state.inventory, ground: state.ground })
    },
    async el_piston(env) {
        await prep(env, { learn: true, amount: 1 })
        await rightClickBlock(env, at(env, 3, -1, 0))
        await ticks(env, 6)
        const spot = at(env, 3, 0, 0)
        const placed = blockAtPosition(env, spot).name
        await setBlock(env, 2, 0, 0, 'minecraft:piston[facing=east]')
        await setBlock(env, 2, 1, 0, 'minecraft:redstone_block')
        await ticks(env, 20)
        check(env, blockAtPosition(env, spot).name === placed, 'a powered piston cannot push the elevator', { placed, now: blockAtPosition(env, spot).name })
    },
}

async function elevatorPair(env, { top = false } = {}) {
    await prep(env, { learn: true, amount: 2 })
    // Lower elevator on the floor at (3,0,0), upper at (3,3,0) against the east face of a stone at (2,3,0). The old setup
    // stood the actor in the lower cell, then overwrote the lower elevator with stone.
    await rightClickBlock(env, at(env, 3, -1, 0))
    // Soft waits: the unlearned control's placements are cancelled.
    await untilBlock(env, at(env, 3, 0, 0), 'note_block').catch(() => {})
    const support = await setBlock(env, 2, 3, 0, 'minecraft:stone')
    await untilBlock(env, support, 'stone')
    await selectItemInHotbar(env, 0)
    await rightClickBlock(env, support, { face: { x: 1, y: 0, z: 0 } })
    await untilBlock(env, at(env, 3, 3, 0), 'note_block').catch(() => {})
    await op(env, `/tp ${env.name} ${env.origin.x + 3.5} ${env.origin.y + (top ? 5 : 1)} ${env.origin.z + 0.5}`, /Teleported/)
    await ticks(env, 10)
}

// ---------------------------------------------------------------------------------------------------------------------
// Tools needing more setup
// ---------------------------------------------------------------------------------------------------------------------

const tool = {
    async 'gl_right'(env) {
        // The hook sits 14 blocks out (range 16 at level 1), so the reel runs ~16 ticks: long enough for a second click that
        // lands after the 5-tick use debounce while the line is still reeling.
        await prep(env)
        const wall = await setBlock(env, 14, 3, 0, 'minecraft:stone')
        await untilBlock(env, wall, 'stone')
        const aim = () => env.bot.lookAt(blockAtPosition(env, wall).position.offset(0.5, 0.5, 0.5), true)
        await aim()
        const sigBefore = heldSig(env)
        const bars = env.actionBar.length
        await rightClickAir(env, { hold: 2 })
        await ticks(env, 3)
        const reeling = (await probe(env)).velocity
        // Standing still reads about -0.08 on y from gravity, so only a sideways or upward pull counts.
        const pulled = Math.hypot(reeling.x, reeling.z) > 0.1 || reeling.y > 0.1
        check(env, pulled || heldSig(env) !== sigBefore, 'right-click toward a block in range reels the player in (velocity or charge changed)', { velocity: reeling, before: sigBefore, after: heldSig(env) })
        await ticks(env, 4)
        await aim()
        const again = await observe(env, () => rightClickAir(env, { hold: 2 }))
        const refusals = env.actionBar.slice(bars).filter(bar => /charge|reach|needs|blocked|protect/i.test(bar))
        check(env, pulled && refusals.length === 0, 'a second right-click while reeling lets go: no refusal and no new grapple', { bars: again.bars, refusals })
    },
    async 'gl_refuse'(env) {
        await prep(env)
        // Open sky within the 16-block range: blocks left above the arena by earlier cases would be hooked instead.
        await op(env, `/fill ${env.origin.x - 1} ${env.origin.y + 5} ${env.origin.z - 1} ${env.origin.x + 1} ${env.origin.y + 24} ${env.origin.z + 1} minecraft:air`, /Successfully|No blocks|filled/i)
        await env.bot.look(0, Math.PI / 2, true)
        const result = await observe(env, () => rightClickAir(env, { hold: 2 }))
        untouched(env, result, 'grappling line kept')
        const velocity = result.probeAfter.velocity
        const speed = Math.hypot(velocity.x, velocity.z)
        check(env, result.bars.some(bar => /out of reach/i.test(bar)) && speed < 0.2 && velocity.y < 0.1, 'aiming at open sky is refused with the out-of-reach message and no reel', { bars: result.bars, speed, velocityY: velocity.y })
    },
    async gl_release(env) {
        await prep(env)
        const wall = await setBlock(env, 10, 3, 0, 'minecraft:stone')
        await untilBlock(env, wall, 'stone')
        const hook = blockAtPosition(env, wall).position.offset(0.5, 0.5, 0.5)
        // Grapple from the origin, optionally teleport away at once, then measure how far the player moves in the next 10 ticks.
        const reel = async teleport => {
            await op(env, `/tp ${env.name} ${env.origin.x + 0.5} ${env.origin.y} ${env.origin.z + 0.5}`, /Teleported/)
            await ticks(env, 20)
            await env.bot.lookAt(hook, true)
            await rightClickAir(env, { hold: 2 })
            if (teleport) await op(env, `/tp ${env.name} ${env.origin.x - 4.5} ${env.origin.y} ${env.origin.z + 0.5}`, /Teleported/)
            const from = (await probe(env)).location
            await ticks(env, 10)
            const to = (await probe(env)).location
            return { teleport, from, to, moved: Math.hypot(to.x - from.x, to.y - from.y, to.z - from.z) }
        }
        const kept = await reel(false)
        record(env, 'without a teleport the line pulls the player', kept)
        await ticks(env, 40)
        const released = await reel(true)
        check(env, released.moved < 1, 'after a teleport the line is released and pulls no more', released)
        recordControl(env, { measure: 'player pulled over 1.5 blocks in the 10 ticks after the grapple', positive: { pulled: released.moved > 1.5 }, negative: { pulled: kept.moved > 1.5 },
            positiveDetail: released, negativeDetail: kept })
    },
    async bottle_passive(env) {
        await bottlePrep(env)
        const from = storedSeconds(env)
        await ticks(env, 120)
        const to = storedSeconds(env)
        check(env, to > from, 'a carried bottle stores time (item data grows)', { storedFrom: from, storedTo: to })
    },
    async 'bomb_launch'(env) {
        await buildArena(env)
        await giveItem(env, 3)
        await selectItemInHotbar(env, 0)
        const unlearned = await observe(env, () => rightClickAir(env), { settleTicks: 15 })
        check(env, !unlearned.spawned.some(entry => /snowball|potion|area_effect/.test(entry.type)), 'without the adaptation the launch is cancelled', { spawned: unlearned.spawned })
        untouched(env, unlearned, 'unlearned throw keeps the bomb')
        await learnOwner(env)
        await bombCooldownClear(env)
        const learned = await observe(env, () => rightClickAir(env), { settleTicks: 15 })
        noteBombThrow(env)
        const launched = result => result.spawned.filter(entry => /snowball|potion|area_effect/.test(entry.type)).map(entry => entry.type)
        check(env, launched(learned).length > 0, 'with the adaptation the projectile launches', { spawned: learned.spawned })
        recordControl(env, { measure: 'projectiles launched by the right-click', positive: launched(learned).length, negative: launched(unlearned).length,
            positiveDetail: { learned: true, launched: launched(learned) }, negativeDetail: { learned: false, launched: launched(unlearned) } })
    },
    async 'bomb_splash'(env) {
        await prep(env, { amount: 2, setup: () => bombCooldownClear(env) })
        const result = await observe(env, () => rightClickAir(env), { settleTicks: 80 })
        noteBombThrow(env)
        // The bomb removes the vanilla lingering cloud and opens its temporal dome (display entities) where the bolt lands.
        const point = entry => (String(entry.position).match(/-?[0-9.]+/g) ?? []).map(Number)
        const bolt = result.spawned.find(entry => /snowball|potion/.test(entry.type))
        const near = entry => bolt && Math.hypot(...point(entry).map((value, axis) => value - point(bolt)[axis])) <= 12
        const field = result.spawned.filter(entry => bolt && entry.at >= bolt.at && /_display|marker|interaction/.test(entry.type) && near(entry))
        check(env, Boolean(bolt) && field.length > 0, 'a temporal field was deployed where the bolt landed',
            { bolt: bolt ?? null, field: field.length, types: [...new Set(result.spawned.map(entry => entry.type))] })
    },
    async 'ma_auto_swap'(env) {
        const chestPiece = async () => (await probe(env)).inventory.find(entry => entry.slot === 38)
        // Swaps fire on block-changing moves and share a 3 s wait. A short walk lets each swap happen, then the wait runs out.
        const step = async () => {
            await env.bot.lookAt(env.bot.entity.position.offset(4, 1.6, 0), true)
            env.bot.setControlState('forward', true)
            await ticks(env, 8)
            env.bot.setControlState('forward', false)
            await ticks(env, 70)
        }
        await prep(env, {
            setup: async () => {
                // The swap acts on the worn chest piece only.
                await env.bot.equip(env.bot.inventory.slots[36], 'torso')
                await ticks(env, 4)
                const worn = await chestPiece()
                check(env, worn?.id === env.item.probeId, 'the merged armor is worn in the chest slot', { worn: worn ?? null })
            },
        })
        // On the ground the elytra form folds into the chestplate. Without this, the bot's first move after the teleport still
        // reported on-ground, folded it there and started the wait, so the fall swap never ran during a 20-block drop.
        await step()
        const grounded = await chestPiece()
        record(env, 'chest slot on the ground before the drop', { chest: grounded })
        await op(env, `/tp ${env.name} ${env.origin.x + 0.5} ${env.origin.y + 30} ${env.origin.z + 0.5}`, /Teleported/)
        let swapped = await chestPiece()
        for (let tick = 0; tick < 40 && swapped?.material !== 'minecraft:elytra'; tick += 2) {
            await ticks(env, 2)
            swapped = await chestPiece()
        }
        record(env, 'chest slot while falling', { chest: swapped })
        check(env, Boolean(swapped) && swapped.material !== grounded?.material, 'something is worn in the chest slot while falling', { grounded: grounded?.material ?? null, falling: swapped?.material ?? null })
        await env.context.waitUntil(() => env.bot.entity.onGround, { label: 'landed', timeoutMs: 8000 }).catch(() => {})
        await step()
        const landed = await probe(env)
        check(env, landed.inventory.find(entry => entry.slot === 38)?.material !== swapped.material, 'landing swaps the chest slot back', { falling: swapped.material, landed: landed.inventory.find(entry => entry.slot === 38)?.material })
    },
    async al_right(env) { await prep(env); await windowOpened(env, () => rightClickAir(env, { hold: 2 }), 'right-click opens the ledger window') },
    async ea_right(env) { await prep(env); await windowOpened(env, () => rightClickAir(env, { hold: 2 }), 'right-click opens the atlas window') },
    async wh_left_air(env) { await prep(env); await windowOpened(env, () => leftClickAir(env), 'left-click air opens the pack menu') },
    async tc_sneak_right(env) {
        // The kinds menu lists kills only; a /summon mob is farmed and records no kill, so the fixture spawns a natural one.
        await prep(env, {
            setup: async () => {
                const token = `tc${Date.now().toString(36)}`
                const zombie = await fixtureJson(env.context, `/adaptqa proof exploit ${env.name} mob zombie natural 2 0 0 1 noai ${token}`, `PROOF ${token}`, 20000)
                check(env, zombie?.farmed === false, 'a natural zombie stands next to the player', { zombie })
                try {
                    const seen = await untilEntity(env, entity => entity.name === 'zombie', 'zombie visible')
                    await env.bot.lookAt(seen.position.offset(0, 1, 0), true)
                    await env.bot.attack(seen)
                    await env.context.waitUntil(() => !nearestEntity(env, entity => entity.name === 'zombie'), { label: 'zombie killed', timeoutMs: 3000 }).catch(() => {})
                    await ticks(env, 4)
                } finally {
                    await op(env, `/kill ${zombie.uuid}`, /Killed|No entity|No entities/).catch(() => {})
                }
                // a corpse still on the client takes the click as an entity interact instead of the item use
                await env.context.waitUntil(() => !nearestEntity(env, entity => entity.name === 'zombie'), { label: 'zombie gone from the client', timeoutMs: 4000 }).catch(() => {})
                const held = heldSig(env) ?? ''
                check(env, /"killed\\*":\[\\*"minecraft:zombie/.test(held), 'the kill is recorded on the compass', { held })
            },
        })
        await windowOpened(env, () => withSneak(env, true, () => rightClickAir(env, { hold: 2 })), 'sneak + right-click opens the kinds menu')
    },
    // Explosions spare any recorded shrine whoever set it, so the control is a plain sea lantern in the same blast.
    async ts_explode(env) {
        const shrine = at(env, 3, 0, 0)
        const plain = at(env, 3, 0, 2)
        await prep(env, {
            setup: async () => {
                await giveVanilla(env, 'nautilus_shell', 2)
                await tideBasin(env)
                await rightClickBlock(env, at(env, 3, -1, 0))
                await untilBlock(env, shrine, 'sea_lantern').catch(() => {})
                check(env, blockAtPosition(env, shrine).name === 'sea_lantern', 'shrine placed', { found: blockAtPosition(env, shrine).name })
                // Water would swallow the blast: drain the basin and take its walls down before the TNT goes off.
                await fill(env, [2, 0, -1], [4, 1, 1], 'minecraft:air replace minecraft:water')
                await fill(env, [2, 0, -1], [4, 1, 1], 'minecraft:air replace minecraft:glass')
                await setBlock(env, 3, 0, 2, 'minecraft:sea_lantern')
                await untilBlock(env, plain, 'sea_lantern')
                // Out of the blast's reach (more than 8 blocks from the TNT).
                await op(env, `/tp ${env.name} ${env.origin.x - 0.5} ${env.origin.y} ${env.origin.z - 5.5}`, /Teleported/)
                await ticks(env, 10)
            },
        })
        await summon(env, 'minecraft:tnt', 3, 0, 1, '{fuse:20}')
        await ticks(env, 60)
        const standing = position => blockAtPosition(env, position).name === 'sea_lantern'
        check(env, standing(shrine), 'the explosion left the shrine block standing', { shrine: blockAtPosition(env, shrine).name, plain: blockAtPosition(env, plain).name })
        recordControl(env, { measure: 'sea lantern left standing by the same explosion', positive: standing(shrine), negative: standing(plain),
            positiveDetail: { block: 'tide shrine' }, negativeDetail: { block: 'plain sea lantern' } })
    },
    async sc_protect(env) {
        await prep(env)
        await rightClickBlock(env, at(env, 3, -1, 0))
        await ticks(env, 6)
        const post = blockAtPosition(env, at(env, 3, 0, 0)).name
        check(env, post !== 'air', 'post placed')
        await summon(env, 'minecraft:tnt', 4, 0, 0, '{fuse:20}')
        await setBlock(env, 3, 1, 1, 'minecraft:fire')
        await ticks(env, 60)
        check(env, blockAtPosition(env, at(env, 3, 0, 0)).name === post, 'explosion and fire left the post standing', { post, now: blockAtPosition(env, at(env, 3, 0, 0)).name })
    },
    async re_right(env) {
        const anchor = at(env, 3, 0, 0)
        const landing = { x: anchor.x + 0.5, y: anchor.y + 1, z: anchor.z + 0.5 }
        await prep(env, {
            setup: async () => {
                await forgetStaleAnchors(env)
                await qaSetup(env, 'give', 'rift/tool/anchor', 1)
                await env.context.waitUntil(() => env.bot.inventory.items().some(item => item.name === 'lodestone'), { label: 'client sees the Rift Anchor', timeoutMs: 5000 })
                await env.bot.equip(env.bot.inventory.items().find(item => item.name === 'lodestone'), 'hand')
                await rightClickBlock(env, at(env, 3, -1, 0))
                await untilBlock(env, anchor, 'lodestone').catch(() => {})
                check(env, blockAtPosition(env, anchor).name === 'lodestone', 'the anchor stands on the floor', { found: blockAtPosition(env, anchor).name })
                await op(env, `/tp ${env.name} ${env.origin.x - 0.5} ${env.origin.y} ${env.origin.z - 5.5}`, /Teleported/)
                await ticks(env, 10)
            },
        })
        const pearls = () => env.bot.inventory.count(env.bot.registry.itemsByName.ender_pearl.id)
        const held = pearls()
        const menu = await anchorMenu(env)
        check(env, menu.opened, 'right-click with the eye opens the anchor menu', { listed: menu.anchors })
        const entry = menu.anchors.find(listed => listed.x === anchor.x && listed.y === anchor.y && listed.z === anchor.z)
        check(env, Boolean(entry), 'the menu lists the placed anchor', { listed: menu.anchors, anchor })
        await click(env, entry.slot)
        const away = () => { const here = env.bot.entity.position; return Math.hypot(here.x - landing.x, here.y - landing.y, here.z - landing.z) }
        await env.context.waitUntil(() => away() < 1.5, { label: 'the eye carries the player to the anchor', timeoutMs: 10000 }).catch(() => {})
        const state = await probe(env)
        check(env, Math.hypot(state.location.x - landing.x, state.location.y - landing.y, state.location.z - landing.z) < 1.5, 'the eye travelled to the anchor', { location: state.location, landing })
        check(env, pearls() === held - 1, 'the trip cost one ender pearl', { held, now: pearls() })
    },
    async hw_punch(env) {
        await prep(env, { learn: true })
        await summon(env, 'minecraft:zombie', 2, 0, 0, '{NoAI:1b,PersistenceRequired:1b,Health:100f,Attributes:[{id:"minecraft:max_health",base:100}]}')
        const zombie = await untilEntity(env, entity => entity.name === 'zombie', 'zombie visible')
        const health = async () => Number((await op(env, `/data get entity @e[tag=${env.tag},limit=1] Health`, /has the following|No entity/)).match(/-?\d+(\.\d+)?/g)?.pop())
        env.bot.setQuickBarSlot(8)
        await ticks(env, 25)
        const start = await health()
        await env.bot.lookAt(zombie.position.offset(0, 1, 0), true)
        await env.bot.attack(zombie)
        await ticks(env, 25)
        const afterBare = await health()
        const bareFirst = start - afterBare
        await env.bot.attack(zombie)
        await ticks(env, 25)
        const bareSecond = afterBare - await health()
        const bare = Math.max(bareFirst, bareSecond)
        await selectItemInHotbar(env, 0)
        await equipOffhand(env)
        env.bot.setQuickBarSlot(8)
        await ticks(env, 25)
        const mid = await health()
        await env.bot.attack(zombie)
        await ticks(env, 25)
        const wrapped = mid - await health()
        check(env, wrapped > bare, 'a punch with wraps in the off hand hits harder than a bare punch', { bareFirst, bareSecond, wrapped })
    },
    async 'sap_fill'(env) {
        // Sap Bottling fills an empty glass bottle in the off hand, one log at a time (8 logs at the top level), into this potion.
        const logs = [-2, -1, 0, 1, 2].flatMap(dz => [[3, 0, dz], [3, 1, dz]])
        await prep(env, {
            learn: false,
            setup: async () => {
                await learnPairSlot(env, { lead: 'axes', partner: 'brewing', ability: 'Sap Bottling' }, 'second')
                for (const [dx, dy, dz] of logs) await setBlock(env, dx, dy, dz, 'minecraft:oak_log')
                await untilBlock(env, at(env, ...logs.at(-1)), 'oak_log')
                await giveVanilla(env, 'iron_axe', 1)
                await giveVanilla(env, 'glass_bottle', 1)
                await env.bot.equip(env.bot.inventory.items().find(item => item.name === 'iron_axe'), 'hand')
                await env.bot.equip(env.bot.inventory.items().find(item => item.name === 'glass_bottle'), 'off-hand')
            },
        })
        const offhand = () => env.bot.inventory.slots[45]
        const bottle = botItemState(offhand())
        let chopped = 0
        for (const [dx, dy, dz] of logs) {
            if (offhand()?.name === 'potion') break
            await env.bot.dig(blockAtPosition(env, at(env, dx, dy, dz)))
            chopped++
            await ticks(env, 4)
        }
        await ticks(env, 6)
        check(env, offhand()?.name === 'potion', 'chopping logs with an empty bottle in the off hand fills it into Bottled Absorption', { bottle, offhand: botItemState(offhand()), chopped })
    },
    async 'ch_right'(env) {
        // The chisel is Crafting leading Pickaxe's third ability and works through Ore Chisel, which the pair's Motherlode
        // upgrade stands in for. The item's owner list names no adaptation, so the generic learn taught nothing.
        await prep(env, { learn: false, setup: () => learnPairSlot(env, { lead: 'crafting', partner: 'pickaxe', ability: 'Chisel Kit' }, 'third', ['adapt:pickaxe/upgrade/motherlode']) })
        await setBlock(env, 3, 0, 0, 'minecraft:iron_ore')
        const before = heldSig(env)
        await rightClickBlock(env, at(env, 3, 0, 0))
        await ticks(env, 10)
        const state = await snapshot(env)
        check(env, blockAtPosition(env, at(env, 3, 0, 0)).name !== 'iron_ore' || heldSig(env) !== before || state.ground > 0, 'chiseling the ore changed the block, wore the kit or dropped a chip', { block: blockAtPosition(env, at(env, 3, 0, 0)).name })
    },
    async 'co_entity'(env) {
        await prep(env, { learn: false, setup: () => learnCollar(env) })
        await summon(env, 'minecraft:wolf', 3, 0, 0, `{NoAI:1b,Owner:${uuidInts(env.bot.entity.uuid ?? env.bot.player?.uuid)}}`)
        const wolf = await untilEntity(env, entity => entity.name === 'wolf', 'wolf visible')
        const result = await observe(env, () => rightClickEntity(env, wolf))
        const data = await op(env, `/data get entity @e[tag=${env.tag},limit=1] equipment`, /has the following|doesn't contain|Found no/)
        check(env, result.sigAfter !== result.sigBefore || result.after.inventory < result.before.inventory || /collar|body/i.test(data), 'right-click collared the pet (item changed or spent, or the pet carries the collar)', { data })
    },
    async 'co_air'(env) {
        // One collar goes on the pet, the second calls it.
        await prep(env, { learn: false, amount: 2, setup: () => learnCollar(env) })
        await summon(env, 'minecraft:wolf', 3, 0, 0, `{NoAI:1b,Owner:${uuidInts(env.bot.entity.uuid ?? env.bot.player?.uuid)}}`)
        const wolf = await untilEntity(env, entity => entity.name === 'wolf', 'wolf visible')
        await rightClickEntity(env, wolf)
        await op(env, `/tp @e[tag=${env.tag},limit=1] ${env.origin.x + 0.5} ${env.origin.y} ${env.origin.z + 20.5}`, /Teleported/)
        await ticks(env, 10)
        const far = nearestEntity(env, entity => entity.name === 'wolf', 64)?.position.distanceTo(env.bot.entity.position) ?? 0
        // PetCollar calls collared pets on a sneaking right-click with another collar.
        await lookUp(env)
        await withSneak(env, true, () => rightClickAir(env))
        await ticks(env, 30)
        const near = nearestEntity(env, entity => entity.name === 'wolf', 64)?.position.distanceTo(env.bot.entity.position) ?? 99
        check(env, near < far, 'right-click air called the collared pet closer', { far, near })
    },
    async 'bg_right'(env) {
        // Banked globes are Rift leading Trag'oul's third ability; the generic learn found no owner and taught nothing.
        await prep(env, { learn: false, setup: () => learnPairSlot(env, { lead: 'rift', partner: 'tragoul', ability: 'Banked Globes' }, 'third') })
        const result = await observe(env, () => rightClickAir(env))
        consumed(env, result, 1, 'one banked globe taken')
        check(env, result.probeAfter.absorption > result.probeBefore.absorption || result.probeAfter.effects.length > result.probeBefore.effects.length || result.probeAfter.health > result.probeBefore.health, 'the globe gave a buff', { before: result.probeBefore.effects, after: result.probeAfter.effects })
    },
    async 'kg_craft'(env) {
        let table
        await setupPhase(env, async () => {
            await buildArena(env)
            // A kept globe is spent by Crafting leading Trag'oul's first ability; the generic learn found no owner and taught nothing.
            await learnPairSlot(env, { lead: 'crafting', partner: 'tragoul', ability: 'Blood Set Craft' }, 'first')
            await giveItem(env, 2)
            await equipOffhand(env)
            await giveVanilla(env, 'iron_ingot', 3)
            await giveVanilla(env, 'stick', 2)
            table = await setBlock(env, 2, 0, 0, 'minecraft:crafting_table')
        })
        await finishSetup(env)
        const window = await openBlockWindow(env, table, /crafting/)
        await placeCells(env, window, ['iron_ingot', 'iron_ingot', 'iron_ingot', null, 'stick', null, null, 'stick', null], 1)
        await ticks(env, 8)
        check(env, Boolean(window.slots[0]), 'a vanilla pickaxe recipe still offers its result', { result: window.slots[0]?.name ?? null })
        // A plain take: the globe skips a shift-click batch craft (Refunds.batch), so the shift-click never spent it.
        await click(env, 0, 0, 0)
        await ticks(env, 8)
        await settle(env)
        const state = await snapshot(env)
        check(env, state.inventory + state.cursor === 1, 'the off-hand globe was spent by the craft (two given, one left)', { left: state.inventory })
    },
}



// ---------------------------------------------------------------------------------------------------------------------
// Pairs
// ---------------------------------------------------------------------------------------------------------------------

const PAIRS = {
    async 'bp_pet_strap'(env) {
        await setupPhase(env, async () => {
            await buildArena(env)
            await qaSetup(env, 'learn', 'adapt:crafting/backpacks', 3)
            await giveItem(env, 1)
            // Saddlebag Pets is the first mutation slot of Taming leading Crafting; the strap reads that slot's level, and the
            // ability names Fetch as a parent. A bare mutation leaves the slot at level 0 and the strap does nothing. Once Taming
            // is mutated Fetch is fused into One Mind (learning Fetch itself is SKILL_LINE_UNAVAILABLE), which lends Fetch its level.
            // The mutation also takes Crafting's originals: Backpacks (the strap's other parent) is fused into Field Workshop, which
            // lends Backpacks its level (upgrades/crafting.json); the Backpacks learned before the mutation is gone after it.
            await learnAbility(env, 'bp_pet_strap', 'Saddlebag Pets', 'first', ['adapt:taming/upgrade/one_mind', 'adapt:crafting/upgrade/field_workshop'])
            await selectItemInHotbar(env, 0)
            // The strap reads the server's main hand. Selecting the slot the client already holds sends no packet, so the
            // server can still hold another slot from an earlier case: change slots so both sides agree on slot 0.
            env.bot.setQuickBarSlot(8)
            await ticks(env, 2)
            env.bot.setQuickBarSlot(0)
            await ticks(env, 2)
            const held = await probe(env)
            check(env, held.heldSlot === 0 && held.inventory.some(entry => entry.slot === 0 && entry.id === env.item.probeId), 'the server holds the backpack in the main hand', { heldSlot: held.heldSlot, hotbar: held.inventory.filter(entry => entry.slot < 9) })
        })
        env.notes.owners = [...env.notes.owners, 'adapt:crafting/backpacks']
        await finishSetup(env)
        await summon(env, 'minecraft:wolf', 3, 0, 0, `{NoAI:1b,Owner:${uuidInts(env.bot.entity.uuid ?? env.bot.player?.uuid)}}`)
        const wolf = await untilEntity(env, entity => entity.name === 'wolf', 'wolf visible')
        const bundlesOnGround = async () => {
            const reply = await op(env, '/execute if entity @e[type=item,nbt={Item:{id:"minecraft:bundle"}}]', /Test (passed|failed)/i)
            return Number(/count:\s*(\d+)/i.exec(reply)?.[1] ?? 0)
        }
        const groundBefore = await bundlesOnGround()
        const before = await snapshot(env)
        await rightClickEntity(env, wolf)
        await ticks(env, 10)
        const after = await snapshot(env)
        // Server-side count of the strapped bag: Saddlebag Pets keeps it as adapt:taming_saddlebag_slots on the wolf.
        const wolfData = await op(env, `/data get entity @e[type=wolf,tag=${env.tag},limit=1] BukkitValues`, /BukkitValues|no elements|Found no|not found|entity data/i)
        const strapped = Number(/taming_saddlebag_slots"?\s*:\s*(\d+)/.exec(wolfData)?.[1] ?? 0)
        env.notes.petStrap = { before, after, strappedSlots: strapped, wolfData: String(wolfData).slice(0, 400), worldBundleItemsBefore: groundBefore, wolfOwner: String(await op(env, `/data get entity @e[type=wolf,tag=${env.tag},limit=1] Owner`, /Owner|no elements|Found no|not found|entity data/i)).slice(0, 200), worldBundleItemsAfter: await bundlesOnGround() }
        check(env, !(strapped > 0 && after.inventory + after.cursor + after.ground >= before.inventory + before.cursor + before.ground),
            'a strapped backpack is never also kept by the player (no duplication)', env.notes.petStrap)
        check(env, strapped > 0, 'the wolf wears the strapped backpack', env.notes.petStrap)
        checkConserved(env, 'the backpack is strapped onto the wolf (one spent)', before, after, { expectedDelta: -1 })
    },
    async bp_ballast(env) {
        await setupPhase(env, async () => {
            await buildArena(env)
            await qaSetup(env, 'learn', 'adapt:crafting/backpacks', 3)
            await giveItem(env, 1)
            await mutatePair(env, cases.pairs.bp_ballast[0])
            await giveVanilla(env, 'mace', 1)
        })
        await finishSetup(env)
        const base = (await probe(env)).attributes
        const mace = env.bot.inventory.items().find(item => item.name === 'mace')
        await env.bot.equip(mace, 'hand')
        await withSneak(env, true, async () => {
            await ticks(env, 30)
            const sneaking = (await probe(env)).attributes
            const key = Object.keys(sneaking).find(name => /knockback_resistance/.test(name))
            check(env, key && sneaking[key] > (base[key] ?? 0), 'sneaking with a mace and a carried backpack raises knockback resistance', { base: base[key], sneaking: sneaking[key] })
        })
    },
}

export const OBTAINERS = { ...OBTAIN, ...UNBLOCK_OBTAIN }

export const EXTRA = Object.freeze({
    ...GOLEM, ...TEMPLATE, ...ELEVATOR, ...tool, ...PAIRS, ...PAIR_CASES, ...RANGED_CASES, ...UNBLOCK_CASES,
})

/** Reasons the remaining interactions cannot be driven from a mineflayer bot. */
export const EXTRA_BLOCKED = Object.freeze({
    bp_worn_layer: 'the worn backpack layer is a client render layer; the real-client lane covers it',
    band_cycle_keybind: 'the bandolier key bindings reach only a mod server with a keyed modded client; the modded client lane covers it',
    chalk_legacy: 'legacy chalk stacks exist only in old saves: no give path, recipe or command creates one on this build',
    legacy_upgrade: 'legacy chalk stacks exist only in old saves: no give path, recipe or command creates one on this build',
    mh_slot: 'needs the golem window slot layout, which is client-rendered',
    rune_slot: 'needs the golem window slot layout, which is client-rendered',
    crook_block: 'arming the crook is a golem window action with no readable slot layout',
})
