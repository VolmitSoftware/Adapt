import {
    at, backpackMode, blockAtPosition, botItemState, check, click, closeWindow, concreteItem, createEnv, disposeEnv,
    equipOffhand, evidenceOf, giveRaw, giveTarget, giveVanilla, matchesBot, op, probe, ProofFailure, recordControl, rightClickAir,
    rightClickBlock, rightClickEntity, selectItemInHotbar, serverTicks, setBlock, shiftClick, snapshot, summon, ticks,
    untilBlock, untilEntity, withSneak,
} from './ledger-item-actions.mjs'
import { loadReference, lookUp, prep } from './ledger-item-bespoke.mjs'
import { learnGolemancyNames, qaSetup } from './ledger-item-families.mjs'
import { learnAbility, learnTop, mutatePair } from './ledger-item-pairs.mjs'
import { caseFiles, kinds, prove as proveItem } from './ledger-cases-items.mjs'
import { OBTAINERS } from './ledger-item-extra.mjs'

export { caseFiles, kinds }

async function supplyLine(env) {
    const id = 'adapt:architect/supply_line'
    const expectedMode = env.item.mode.toUpperCase()
    const targets = [-3, 0, 3]
    const readLevel = async level => {
        const { level: actual } = await qaSetup(env, 'learn', id, level)
        check(env, actual === level, 'Supply Line level is read back', { expected: level, actual })
    }
    await prep(env, {
        learn: false,
        skills: ['crafting', 'architect'],
        setup: async () => {
            await qaSetup(env, 'learn', 'adapt:crafting/backpacks', 3)
            await readLevel(0)
            check(env, backpackMode(env.bot.heldItem) === expectedMode, 'the backpack uses the requested mode', { expectedMode, actual: backpackMode(env.bot.heldItem) })
        },
    })

    const open = async () => {
        await selectItemInHotbar(env, 0)
        await lookUp(env)
        await rightClickAir(env, { hold: 2 })
        await env.context.waitUntil(() => env.bot.currentWindow, { label: 'backpack window opens', timeoutMs: 5000 })
        await ticks(env, 4)
        return env.bot.currentWindow
    }
    const readStored = async () => {
        const window = await open()
        const stored = window.slots.slice(0, window.inventoryStart)
            .reduce((sum, stack) => sum + (stack?.name === 'cobblestone' ? stack.count : 0), 0)
        await closeWindow(env)
        await ticks(env, 6)
        return stored
    }
    await giveVanilla(env, 'cobblestone', 16)
    const window = await open()
    const from = window.slots.findIndex((stack, index) => index >= window.inventoryStart && stack?.name === 'cobblestone')
    check(env, from >= window.inventoryStart, 'sixteen cobblestone are available to store')
    await shiftClick(env, from)
    await closeWindow(env)
    await ticks(env, 6)
    const stored = await readStored()
    check(env, stored === 16, 'sixteen cobblestone are stored before either arm', { stored })

    const place = async () => {
        await giveVanilla(env, 'cobblestone')
        const stacks = env.bot.inventory.items().filter(stack => stack.name === 'cobblestone')
        check(env, stacks.reduce((sum, stack) => sum + stack.count, 0) === 1, 'the actor starts with one loose cobblestone')
        await env.bot.equip(stacks[0], 'hand')
        await ticks(env, 4)
        for (const z of targets) {
            await rightClickBlock(env, at(env, 2, -1, z), { face: { x: 0, y: 1, z: 0 } })
            await serverTicks(env, 3)
        }
        const placed = targets.filter(z => blockAtPosition(env, at(env, 2, 0, z))?.name === 'cobblestone').length
        const carried = (await probe(env)).inventory.filter(stack => stack.id === 'minecraft:cobblestone' && !stack.custom)
            .reduce((sum, stack) => sum + stack.count, 0)
        return { placed, carried, stored: await readStored() }
    }
    const unlearned = await place()
    check(env, unlearned.placed === 1 && unlearned.carried === 0 && unlearned.stored === stored,
        'level zero spends the loose block and leaves backpack storage intact', unlearned)
    for (const z of targets) {
        await setBlock(env, 2, 0, z, 'minecraft:air')
        await untilBlock(env, at(env, 2, 0, z), 'air')
    }
    await readLevel(3)
    const learned = await place()
    check(env, learned.placed === 3 && learned.stored < stored, 'Supply Line replenishes the hand from the backpack', learned)
    check(env, learned.stored + learned.carried + learned.placed === stored + 1, 'all cobblestone is accounted for', learned)
    recordControl(env, {
        measure: 'number of cobblestone blocks placed from one loose block',
        positive: learned.placed, negative: unlearned.placed, positiveDetail: learned, negativeDetail: unlearned, mode: expectedMode,
    })
}

async function handWraps(env) {
    const ability = 'adapt:mutated/crafting/adapt/unarmed/first'
    await prep(env, {
        learn: false,
        setup: async () => {
            await mutatePair(env, { lead: 'crafting', partner: 'unarmed' })
            await learnTop(env, ability)
            await equipOffhand(env)
            env.bot.setQuickBarSlot(8)
            await ticks(env, 25)
            check(env, !env.bot.heldItem, 'the player has an empty main hand')
            await summon(env, 'minecraft:zombie', 2, 0, 0, '{NoAI:1b,PersistenceRequired:1b}')
            await untilEntity(env, entity => entity.name === 'zombie', 'zombie visible')
            await op(env, `/effect give @e[tag=${env.tag},type=minecraft:zombie] minecraft:fire_resistance infinite 0 true`, /Applied|Gave/)
        },
    })
    const target = await untilEntity(env, entity => entity.name === 'zombie', 'zombie visible')
    const health = async () => Number((await op(env, `/data get entity @e[tag=${env.tag},type=minecraft:zombie,limit=1] Health`, /has the following/)).match(/entity data:\s*([\d.]+)f?/)?.[1])
    const punch = async () => {
        const before = await health()
        const wrapsBefore = botItemState(env.bot.inventory.slots[45])
        check(env, Number.isFinite(before) && wrapsBefore && env.bot.inventory.slots[45], 'target health and equipped wraps are observed')
        await env.bot.lookAt(target.position.offset(0, 1, 0), true)
        await env.bot.attack(target)
        await ticks(env, 25)
        const damage = before - await health()
        check(env, damage > 0, 'the bare-handed attack hit the target', { damage })
        return { damage, changed: botItemState(env.bot.inventory.slots[45]) !== wrapsBefore }
    }
    const { level } = await qaSetup(env, 'learn', ability, 0)
    check(env, level === 0, 'the equipped wraps are tested with the ability unlearned')
    const unlearned = await punch()
    check(env, !unlearned.changed, 'the unlearned hit leaves the wraps unchanged', unlearned)
    await learnTop(env, ability)
    await ticks(env, 25)
    const learned = await punch()
    check(env, learned.damage > unlearned.damage && learned.changed, 'learned wraps add damage and wear on the hit', { learned, unlearned })
    recordControl(env, { measure: 'health lost to a bare-handed hit while wearing wraps', positive: learned.damage,
        negative: unlearned.damage, positiveDetail: learned, negativeDetail: unlearned })
}

const GRAPPLE_UPGRADE = 'adapt:agility/upgrade/skyrunner'

async function grappleArena(env) {
    let wall
    await prep(env, {
        setup: async () => {
            wall = await setBlock(env, 14, 3, 0, 'minecraft:stone')
            await untilBlock(env, wall, 'stone')
        },
    })
    return blockAtPosition(env, wall).position.offset(0.5, 0.5, 0.5)
}

const horizontalSpeed = state => Math.hypot(state.velocity.x, state.velocity.z)

async function grappleClick(env, anchor) {
    await env.bot.lookAt(anchor, true)
    await ticks(env, 2)
    await rightClickAir(env, { hold: 2 })
    return probe(env)
}

async function grappleCast(env) {
    const anchor = await grappleArena(env)
    const { level } = await qaSetup(env, 'learn', GRAPPLE_UPGRADE, 0)
    check(env, level === 0, 'Skyrunner is unlearned for the same line and target')
    const original = env.bot.heldItem?.durabilityUsed
    const unlearned = await grappleClick(env, anchor)
    check(env, horizontalSpeed(unlearned) < 0.1 && env.bot.heldItem?.durabilityUsed === original,
        'the unlearned shot neither pulls nor wears the line', unlearned.velocity)
    await ticks(env, 25)
    await learnTop(env, GRAPPLE_UPGRADE)
    const before = env.bot.heldItem?.durabilityUsed ?? 0
    const learned = await grappleClick(env, anchor)
    const after = env.bot.heldItem?.durabilityUsed ?? 0
    check(env, horizontalSpeed(learned) > 0.25 && after > before,
        'the learned cast reels the player in and wears the line', { velocity: learned.velocity, before, after })
    const second = await grappleClick(env, anchor)
    await serverTicks(env, 5)
    const released = await probe(env)
    check(env, horizontalSpeed(released) < horizontalSpeed(learned) && env.bot.heldItem?.durabilityUsed === after,
        'the second click ends the sustained pull without another durability charge',
        { learned: learned.velocity, second: second.velocity, released: released.velocity, after })
    recordControl(env, { measure: 'horizontal speed after casting the same line at the same block',
        positive: horizontalSpeed(learned), negative: horizontalSpeed(unlearned) })
}

async function grappleTeleport(env) {
    const anchor = await grappleArena(env)
    const relocate = x => op(env, `/tp ${env.name} ${env.origin.x + x} ${env.origin.y} ${env.origin.z + 0.5}`, /Teleported/)
    const measure = async teleport => {
        await relocate(0.5)
        await serverTicks(env, 25)
        const active = await grappleClick(env, anchor)
        check(env, horizontalSpeed(active) > 0.25, 'the line is already reeling before the comparison', { teleport, velocity: active.velocity })
        if (teleport) await relocate(-4.5)
        const samples = []
        for (let tick = 0; tick < 3; tick++) {
            await serverTicks(env, 2)
            samples.push(horizontalSpeed(await probe(env)))
        }
        return { samples, sustainedSpeed: Math.min(...samples), peakSpeed: Math.max(...samples) }
    }
    const retained = await measure(false)
    const released = await measure(true)
    check(env, retained.sustainedSpeed > 0.25 && released.peakSpeed < 0.1, 'teleport stops the established pull', { retained, released })
    recordControl(env, { measure: 'peak horizontal speed after establishing a reel',
        positive: released.peakSpeed, negative: retained.peakSpeed, positiveDetail: released, negativeDetail: retained })
}

async function prefabUnderlevel(env) {
    const ability = 'adapt:mutated/crafting/adapt/architect/first'
    const target = () => at(env, 5, -1, 3)
    const unlearn = async () => {
        const { level } = await qaSetup(env, 'learn', ability, 0)
        check(env, level === 0, 'the crate signature is unlearned after crafting')
    }
    await prep(env, { learn: false, setup: unlearn })
    const placedWool = () => {
        let blocks = 0
        for (let x = 2; x <= 8; x++) {
            for (let y = 0; y <= 3; y++) {
                for (let z = 0; z <= 6; z++) {
                    const name = blockAtPosition(env, at(env, x, y, z))?.name
                    if (name === 'red_wool' || name === 'blue_wool' || name === 'green_wool') blocks++
                }
            }
        }
        return blocks
    }
    const useTwice = async () => {
        const before = placedWool()
        await rightClickBlock(env, target(), { face: { x: 0, y: 1, z: 0 } })
        await serverTicks(env, 6)
        await rightClickBlock(env, target(), { face: { x: 0, y: 1, z: 0 } })
        await serverTicks(env, 20)
        return { blocks: placedWool() - before, crates: (await snapshot(env)).inventory }
    }
    check(env, (await snapshot(env)).inventory === 1 && placedWool() === 0, 'the actor has the crafted crate and the build site is empty')
    const unlearned = await useTwice()
    check(env, unlearned.blocks === 0 && unlearned.crates === 1, 'the unlearned use preserves the crate and leaves the site empty', unlearned)
    await learnTop(env, ability)
    const learned = await useTwice()
    check(env, learned.blocks === 3 && learned.crates === 0, 'the learned use unfolds the three-block crate', learned)
    recordControl(env, { measure: 'wool blocks placed by using the same prefab crate',
        positive: unlearned.blocks, negative: learned.blocks, positiveDetail: unlearned, negativeDetail: learned })
}

const ELEVATOR = 'adapt:architect/elevator'

async function rideElevator(env) {
    const upper = env.entry.id.endsWith('#el_sneak')
    const height = 5
    const base = () => at(env, 3, 0, 0)
    const upperCell = () => at(env, 3, height, 0)
    await prep(env, {
        learn: false, amount: 2, skills: ['architect'],
        setup: async () => {
            await learnTop(env, ELEVATOR)
            await rightClickBlock(env, at(env, 3, -1, 0), { face: { x: 0, y: 1, z: 0 } })
            await untilBlock(env, base(), 'note_block')
            const support = await setBlock(env, 3, height - 1, 0, 'minecraft:stone')
            const scaffold = await setBlock(env, 1, height - 1, 0, 'minecraft:stone')
            await untilBlock(env, support, 'stone')
            await untilBlock(env, scaffold, 'stone')
            await op(env, `/tp ${env.name} ${scaffold.x + 0.5} ${scaffold.y + 1} ${scaffold.z + 0.5}`, /Teleported/)
            await serverTicks(env, 4)
            await rightClickBlock(env, support, { face: { x: 0, y: 1, z: 0 } })
            await untilBlock(env, upperCell(), 'note_block')
            await setBlock(env, 3, height - 1, 0, 'minecraft:air')
            await untilBlock(env, support, 'air')
            check(env, (await snapshot(env)).inventory === 0, 'both elevator items were placed')
        },
    })
    const originY = env.origin.y + (upper ? height : 0) + 1
    const destinationY = env.origin.y + (upper ? 0 : height) + 1
    const runInput = async () => {
        await op(env, `/tp ${env.name} ${env.origin.x + 3.5} ${originY} ${env.origin.z + 0.5}`, /Teleported/)
        await serverTicks(env, 10)
        const before = (await probe(env)).location
        check(env, Math.abs(before.y - originY) < 0.1, 'the actor is standing on the departure elevator', { before, originY })
        if (upper) await withSneak(env, true, () => ticks(env, 6))
        else {
            env.bot.setControlState('jump', true)
            await ticks(env, 4)
            env.bot.setControlState('jump', false)
        }
        await serverTicks(env, 25)
        return (await probe(env)).location
    }
    const { level } = await qaSetup(env, 'learn', ELEVATOR, 0)
    check(env, level === 0, 'the control leaves both elevator blocks in place and unlearns Elevator')
    const unlearned = await runInput()
    check(env, Math.abs(unlearned.y - originY) < 0.1, 'the control ends on the departure elevator', { unlearned, originY })
    await learnTop(env, ELEVATOR)
    const learned = await runInput()
    check(env, Math.abs(learned.y - destinationY) < 0.1, 'the learned actor arrives on the other elevator', { learned, destinationY })
    recordControl(env, { measure: 'final player Y after the same elevator input', positive: learned.y, negative: unlearned.y })
}

async function omniBinding(env) {
    let binding
    await prep(env, {
        learn: false,
        setup: async () => {
            const pair = await learnAbility(env, 'omni_pairs', 'Omni Binding', 'second')
            binding = `adapt:mutated/${pair.lead}/adapt/${pair.partner}/second`
            await giveRaw(env, 'enchanted_book[stored_enchantments={mending:1}]')
        },
    })
    const mendingOnOmni = async () => {
        await selectItemInHotbar(env, 0)
        const held = await op(env, `/data get entity ${env.name} SelectedItem`, /has the following/)
        return /"?minecraft:mending"?\s*:\s*1/.test(held) && /netherite_pickaxe/.test(held)
    }
    const applyBook = async () => {
        const slots = env.bot.inventory.slots
        const book = slots.findIndex(stack => stack?.name === 'enchanted_book')
        const omni = slots.findIndex(stack => matchesBot(env.item, stack))
        check(env, book >= 0 && omni >= 0, 'the book and the same OMNI tool are ready', { book, omni })
        await click(env, book, 0, 0)
        await serverTicks(env, 3)
        await click(env, omni, 0, 0)
        await serverTicks(env, 5)
        if (env.bot.inventory.selectedItem) {
            await click(env, book, 0, 0)
            await serverTicks(env, 3)
        }
        const state = await probe(env)
        const books = state.inventory.filter(stack => stack.id === 'minecraft:enchanted_book')
            .reduce((sum, stack) => sum + stack.count, 0)
        return { books, mending: await mendingOnOmni() }
    }
    check(env, !(await mendingOnOmni()), 'the given OMNI tool starts without Mending')
    const { level } = await qaSetup(env, 'learn', binding, 0)
    check(env, level === 0, 'Omni Binding is unlearned before the control')
    const unlearned = await applyBook()
    check(env, unlearned.books === 1 && !unlearned.mending, 'the unlearned click keeps the book and adds no enchantment', unlearned)
    await learnTop(env, binding)
    const learned = await applyBook()
    check(env, learned.books === 0 && learned.mending, 'the learned click binds Mending and spends the book', learned)
    recordControl(env, { measure: 'Mending present on the same OMNI tool after the book click',
        positive: learned.mending, negative: unlearned.mending, positiveDetail: learned, negativeDetail: unlearned })
}

async function nodePanel(env) {
    const support = () => at(env, 2, -1, 1)
    const hitbox = () => {
        const target = at(env, 2, 0, 1)
        return Object.values(env.bot.entities).find(entity => entity.name === 'interaction'
            && Math.hypot(entity.position.x - target.x - 0.5, entity.position.z - target.z - 0.5) < 0.8
            && Math.abs(entity.position.y - target.y) < 1)
    }
    await prep(env, {
        learn: false, amount: 2,
        setup: async () => {
            await learnGolemancyNames(env, ['animus_binding', 'node_weaving'], 3)
            await op(env, `/xp set ${env.name} 30 levels`, /Set .* experience|Set experience/)
            await untilBlock(env, support(), 'stone')
            const before = (await snapshot(env)).inventory
            await withSneak(env, true, () => rightClickBlock(env, support(), { face: { x: 0, y: 1, z: 0 } }))
            await env.context.waitUntil(hitbox, { label: 'the placed node has an interaction entity', timeoutMs: 5000 })
            check(env, before === 2 && (await snapshot(env)).inventory === 1, 'placing the node spends exactly one node item')
        },
    })
    const open = async () => {
        await env.context.waitUntil(hitbox, { label: 'node interaction entity is visible for the click', timeoutMs: 5000 })
        await rightClickEntity(env, hitbox())
        await serverTicks(env, 6)
        const window = env.bot.currentWindow
        const title = window ? String(window.title) : null
        await closeWindow(env)
        return { opened: Boolean(window), title }
    }
    const noCrook = await open()
    check(env, !noCrook.opened, 'the held node does not open the node panel', noCrook)
    const given = await qaSetup(env, 'give', 'golemancy:crook', 1)
    const material = given.slots.find(slot => slot.custom)?.material.replace(/^minecraft:/, '')
    await env.context.waitUntil(() => env.bot.inventory.items().some(item => item.name === material), { label: 'the crook arrives', timeoutMs: 5000 })
    await env.bot.equip(env.bot.inventory.items().find(item => item.name === material), 'hand')
    await serverTicks(env, 3)
    const crook = await open()
    check(env, crook.opened, 'the crook opens the placed node panel', crook)
    recordControl(env, { measure: 'node inventory opened by the same click', positive: crook.opened,
        negative: noCrook.opened, positiveDetail: crook, negativeDetail: noCrook })
}

const controlledItemCases = new Map([
    ['adapt:backpack#slots#bp_supply_line', supplyLine],
    ['adapt:backpack#bundle#bp_supply_line', supplyLine],
    ['adapt:mutated/crafting/adapt/unarmed/hand_wraps#hw_punch', handWraps],
    ['adapt:agility/tool/grappling_line#gl_right', grappleCast],
    ['adapt:agility/tool/grappling_line#gl_release', grappleTeleport],
    ['adapt:crafting/tool/prefab_crate#tool_underlevel', prefabUnderlevel],
    ['adapt:architect/elevator#el_jump', rideElevator],
    ['adapt:architect/elevator#el_sneak', rideElevator],
    ['adapt:omni_tool#omni_pairs', omniBinding],
    ['golemancy:node/<guard|collection|deposit|harvest|lumber|breaker|pasture|input|filter|fishing>#node_open', nodePanel],
])

export async function prove(entry, ctx) {
    const run = controlledItemCases.get(entry.id)
    if (!run) return proveItem(entry, ctx)
    const meta = loadReference(ctx.project).items.find(item => item.id === entry.item)
    const resolved = { ...concreteItem(entry.item), ...giveTarget(entry.item, meta?.obtain) }
    const env = await createEnv(ctx, entry, resolved)
    env.obtain = OBTAINERS[env.item.id]
    try {
        await run(env)
        return { status: 'pass', evidence: { ...evidenceOf(env), control: env.control } }
    } catch (error) {
        if (error instanceof ProofFailure) return { status: 'fail', evidence: { ...error.evidence, reason: error.message } }
        throw error
    } finally {
        await disposeEnv(env)
    }
}
