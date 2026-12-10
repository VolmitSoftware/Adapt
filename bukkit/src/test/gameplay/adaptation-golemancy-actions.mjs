import { versionEntry } from './version-catalog.mjs'

/** Configured bound scale, or 1 where the version catalog lists the adaptation without the scale attribute. */
function boundScale(name, configured) {
    const entry = versionEntry(name)
    return entry?.status === 'partial' && entry.reason.includes('attribute minecraft:scale') ? 1 : configured
}

/** Waits at least minTicks, then up to timeoutMs more for done(state); a timeout is a normal outcome (unlearned controls never settle). */
async function settle(input, read, done, minTicks, timeoutMs, label) {
    await input.actor.bot.waitForTicks(minTicks)
    let state = await read()
    if (done(state)) return state
    try {
        await input.context.waitUntil(async () => done(state = await read()), { label, timeoutMs, intervalMs: 250 })
    } catch (error) {
        input.context.signal?.throwIfAborted()
    }
    return state
}

async function visibleGolem(input, key, label) {
    const state = (await input.snapshot()).golemancy[key]
    input.context.expect(Boolean(state), `Golemancy ${label} exists`)
    await input.context.waitUntil(() => Boolean(input.actor.bot.entities[state.entityId]), {
        label: `golemancy ${label} visible to player`, timeoutMs: 5000,
    })
    return input.actor.bot.entities[state.entityId]
}

function sneakInteract(bot, entity) {
    bot._client.write('use_entity', { target: entity.id, hand: 0, location: { x: 0, y: 0, z: 0 }, sneaking: true })
}

function bindGolem(key, label, aimHeight) {
    return async input => {
        const { actor, snapshot } = input
        const golem = await visibleGolem(input, key, label)
        // Binding charges a level tithe below level 5 (titheSnowByLevel 1,1,1,1,0); after a proof reset the actor holds 0 levels.
        await input.context.command(`/xp set ${actor.bot.username} 5 levels`, /experience levels/i, 5000)
        const notices = []
        const onNotice = text => notices.push(String(text))
        actor.bot.on('actionBar', onNotice)
        actor.bot.on('messagestr', onNotice)
        try {
            actor.bot.setControlState('sneak', true)
            try {
                await actor.bot.waitForTicks(4)
                await actor.bot.lookAt(golem.position.offset(0, aimHeight, 0), true)
                sneakInteract(actor.bot, golem)
            } finally {
                actor.bot.setControlState('sneak', false)
            }
            // The ritual takes 4 s at level 1 down to 2 s at level 5 (ritualSecondsByLevel), so wait for the binding to settle.
            const state = await settle(input, async () => (await snapshot()).golemancy[key], current => Boolean(current?.bound), 70, 4000, `golemancy ${label} ritual settles`)
            return state && { ...state, notices: notices.slice(-6) }
        } finally {
            actor.bot.off('actionBar', onNotice)
            actor.bot.off('messagestr', onNotice)
        }
    }
}

const bind = bindGolem('golem', 'snow golem', 0.9)
const bindCopper = bindGolem('copperGolem', 'copper golem', 0.5)
const bindIron = bindGolem('ironGolem', 'iron golem', 1.2)

/** Lumber, Rancher and Angler cores also fit iron golems; before copper golems exist (1.21.9) the stage spawns an iron golem. */
async function bindWorker(input) {
    return (await input.snapshot()).golemancy.copperGolem ? bindCopper(input) : bindIron(input)
}

async function signalHold(input) {
    const { actor, snapshot } = input
    const bound = await bind(input)
    actor.bot.setQuickBarSlot(1)
    await actor.bot.waitForTicks(4)
    await actor.bot.look(actor.bot.entity.yaw, Math.PI / 2, true)
    actor.bot.setControlState('sneak', true)
    try {
        await actor.bot.waitForTicks(4)
        actor.bot.swingArm('right')
        await actor.bot.waitForTicks(4)
    } finally {
        actor.bot.setControlState('sneak', false)
    }
    await actor.bot.waitForTicks(25)
    actor.bot.swingArm('right')
    await actor.bot.waitForTicks(20)
    return { bound, signaled: (await snapshot()).golemancy.golem }
}

async function placeNode(input) {
    const { context, actor, snapshot } = input
    const position = actor.bot.entity.position.clone().set(2, 100, 0)
    await context.waitUntil(() => actor.bot.blockAt(position)?.name === 'chest', {
        label: 'golemancy node chest available', timeoutMs: 5000,
    })
    // Staging clears the previous run's node, which flies its item back a few ticks later: count from what is held now.
    await actor.bot.waitForTicks(20)
    const nodeItemsBefore = (await snapshot()).golemancy.node.nodeItems
    actor.bot.setControlState('sneak', true)
    try {
        await actor.bot.waitForTicks(4)
        await actor.bot.activateBlock(actor.bot.blockAt(position))
        await actor.bot.waitForTicks(10)
    } finally {
        actor.bot.setControlState('sneak', false)
    }
    const node = (await snapshot()).golemancy.node
    return { ...node, nodeItemsBefore, used: nodeItemsBefore - node.nodeItems }
}

async function loadPlinth(input) {
    const { context, actor, snapshot } = input
    const center = actor.bot.entity.position.clone().set(2, 100, 3)
    await context.waitUntil(() => actor.bot.blockAt(center)?.name === 'lodestone', {
        label: 'golemancy plinth lodestone available', timeoutMs: 5000,
    })
    const sneakClick = async () => {
        actor.bot.setControlState('sneak', true)
        try {
            await actor.bot.waitForTicks(4)
            // The plinth only takes a rune from a sneaking player; under load the sneak can reach the server after the click.
            await context.waitUntil(async () => (await snapshot()).sneaking, { label: 'server sees the actor sneaking at the plinth', timeoutMs: 3000, intervalMs: 50 })
            await actor.bot.activateBlock(actor.bot.blockAt(center))
            await actor.bot.waitForTicks(20)
        } finally {
            actor.bot.setControlState('sneak', false)
        }
    }
    // A refused load (plinth chunk not indexed, protected, occupied) is told to the player; keep it for the report.
    const messages = []
    const onMessage = message => messages.push(message.toString())
    actor.bot.on('message', onMessage)
    try {
        const held = actor.bot.heldItem?.name ?? null
        await sneakClick()
        const loaded = (await snapshot()).golemancy.plinth
        actor.bot.setQuickBarSlot(1)
        await actor.bot.waitForTicks(2)
        await sneakClick()
        const retrieved = (await snapshot()).golemancy.plinth
        return { loaded, retrieved, held, messages: [...new Set(messages)] }
    } finally { actor.bot.off('message', onMessage) }
}

async function mendGolem(input) {
    const { actor, snapshot } = input
    const golem = await visibleGolem(input, 'golem', 'bound snow golem')
    await actor.bot.waitForTicks(4)
    await actor.bot.lookAt(golem.position.offset(0, 0.5, 0), true)
    actor.bot.activateEntity(golem)
    await actor.bot.waitForTicks(10)
    return (await snapshot()).golemancy.golem
}

async function packGolem(input) {
    const { actor, snapshot } = input
    const golem = await visibleGolem(input, 'golem', 'bound snow golem')
    actor.bot.setControlState('sneak', true)
    try {
        await actor.bot.waitForTicks(4)
        await actor.bot.lookAt(golem.position.offset(0, 0.5, 0), true)
        sneakInteract(actor.bot, golem)
        await actor.bot.waitForTicks(10)
    } finally {
        actor.bot.setControlState('sneak', false)
    }
    if (actor.bot.currentWindow) actor.bot.closeWindow(actor.bot.currentWindow)
    // Level 1 channels for 2 s (channelSecondsByLevel) while the Crook stays held; higher levels pack at once.
    const state = await settle(input, async () => (await snapshot()).golemancy, current => current.dormantGolems > 0, 0, 4000, 'stasis channel settles')
    return { golem: state.golem ?? null, dormantGolems: state.dormantGolems }
}

async function infuseHeart(input) {
    const { context, actor, snapshot } = input
    const approach = actor.bot.entity.position.clone().set(2.5, 100, 2.5)
    await context.command(`/tp ${actor.bot.username} 2.5 100 2.5`, /Teleported/)
    await context.waitUntil(() => actor.bot.entity.position.distanceTo(approach) < 0.05, {
        label: 'actor stands within reach of all plinth sockets', timeoutMs: 5000,
    })
    const center = actor.bot.entity.position.clone().set(2, 100, 3)
    await context.waitUntil(() => actor.bot.blockAt(center)?.name === 'lodestone', {
        label: 'golemancy plinth lodestone available', timeoutMs: 5000,
    })
    const spots = [center, center.offset(0, 0, -2), center.offset(2, 0, 0), center.offset(0, 0, 2), center.offset(-2, 0, 0)]
    for (let slot = 0; slot < spots.length; slot++) {
        actor.bot.setQuickBarSlot(slot)
        await actor.bot.waitForTicks(2)
        actor.bot.setControlState('sneak', true)
        try {
            await actor.bot.waitForTicks(4)
            await actor.bot.activateBlock(actor.bot.blockAt(spots[slot]))
            await actor.bot.waitForTicks(10)
        } finally {
            actor.bot.setControlState('sneak', false)
        }
    }
    actor.bot.setQuickBarSlot(spots.length)
    await actor.bot.waitForTicks(4)
    await actor.bot.activateBlock(actor.bot.blockAt(center))
    await actor.bot.waitForTicks(10)
    return (await snapshot()).golemancy.plinth
}

async function revealServant(input) {
    const { actor, snapshot } = input
    actor.bot.setControlState('sneak', true)
    try {
        await actor.bot.waitForTicks(3)
        await actor.bot.look(0, 0, true)
        actor.bot.activateItem()
        await actor.bot.waitForTicks(16)
        actor.bot.deactivateItem()
    } finally {
        actor.bot.setControlState('sneak', false)
    }
    const summoned = (await snapshot()).golemancy.servants
    actor.bot.setQuickBarSlot(1)
    await actor.bot.waitForTicks(30)
    return { summoned, revealed: (await snapshot()).golemancy.servants }
}

export const golemancyBehaviorCases = new Map([
    ['adapt:golem/animus_binding', {
        stage: 'golemancy-binding', trigger: bind,
        prepare: ({ equip }) => equip('firework_star'),
        description: 'sneak-right-clicking a snow golem with a Blank Animus Core binds it to the player after the ritual',
        sound: 'minecraft:block.enchantment_table.use', soundVolume: 0.7, soundPitchRange: [0.8, 1.6], particle: 'end_rod',
        async verify({ context, unlearned, active }) {
            context.expect(!unlearned.bound, 'Unlearned sneak-right-click leaves the snow golem unbound')
            context.expect(Math.abs(unlearned.scale - 1) < 0.0001, 'Unlearned snow golem keeps its normal size')
            context.expect(active.bound && active.boundToPlayer, 'Learned ritual binds the snow golem to the player')
            context.expect(Math.abs(active.scale - boundScale('adapt:golem/animus_binding', 0.5)) < 0.0001, 'Bound snow golem takes the configured frost scale where the server has golem scale, else keeps its size')
            context.expect(active.aware, 'Bound snow golem is awake after the ritual')
            return {
                assertions: ['unlearned snow golem stays unbound at normal size', 'learned ritual binds the golem to the player, shrinks it to 0.5 scale, and wakes it'],
                measurements: { unlearned, active },
            }
        },
    }],
    ['adapt:golem/frost_frame', {
        stage: 'golemancy-binding', trigger: bind, prerequisites: [{ name: 'adapt:golem/animus_binding', level: 5 }],
        // The binding ritual itself draws single snowflakes and a four-flake burst; the frost shard shatter is an eight-flake burst.
        prepare: ({ equip }) => equip('firework_star'), particle: 'snowflake', particleCount: 8, particleOffset: 0.2,
        description: 'binding a snow golem with Frost Frame learned raises its maximum health and heals it by the bonus',
        async verify({ context, unlearned, active }) {
            context.expect(unlearned.bound && unlearned.boundToPlayer, 'The snow golem binds while Frost Frame is unlearned')
            context.expect(Math.abs(unlearned.maxHealth - 4) < 0.0001, 'Without Frost Frame the bound snow golem keeps its 4 maximum health')
            context.expect(active.bound && active.boundToPlayer, 'The snow golem binds while Frost Frame is learned')
            context.expect(Math.abs(active.maxHealth - 24) < 0.0001, 'Frost Frame level 5 adds 20 maximum health to the bound snow golem')
            context.expect(Math.abs(active.health - 24) < 0.0001, 'The health bonus also heals the golem by 20')
            return {
                assertions: ['unlearned binding leaves the snow golem at 4 maximum health', 'learned binding raises the snow golem to 24 maximum health and heals it to full'],
                measurements: { unlearned, active },
                feedbackAbsent: 'binding fires no snowball, so no frost shard trail or shatter plays',
            }
        },
    }],
    ['adapt:golem/copper_frame', {
        stage: 'golemancy-copper-binding', trigger: bindCopper, prerequisites: [{ name: 'adapt:golem/animus_binding', level: 5 }],
        prepare: ({ equip }) => equip('firework_star'),
        description: 'binding a copper golem needs Copper Frame, which raises its maximum health, heals it by the bonus and makes it faster',
        async verify({ context, unlearned, active }) {
            context.expect(!unlearned.bound, 'Without Copper Frame the copper golem stays unbound')
            context.expect(active.bound && active.boundToPlayer, 'With Copper Frame the copper golem binds to the player')
            context.expect(Math.abs(active.maxHealth - (active.maxHealthBase + 20)) < 0.0001, 'Copper Frame level 5 adds 20 maximum health to the bound copper golem')
            context.expect(Math.abs(active.health - active.maxHealth) < 0.0001, 'The health bonus also heals the golem to its new maximum')
            context.expect(Math.abs(active.speed - active.speedBase * 1.2) < 0.0001, 'Copper Frame level 5 makes the unweathered copper golem 20% faster')
            return {
                assertions: ['unlearned binding leaves the copper golem unbound', 'learned binding adds 20 maximum health, heals the golem to full, and raises its speed by 20%'],
                measurements: { unlearned, active },
            }
        },
    }],
    ['adapt:golem/iron_frame', {
        stage: 'golemancy-iron-binding', trigger: bindIron, prerequisites: [{ name: 'adapt:golem/animus_binding', level: 5 }],
        prepare: ({ equip }) => equip('firework_star'),
        description: 'binding an iron golem needs Iron Frame, which raises its maximum health, armor and attack and heals it by the health bonus',
        async verify({ context, unlearned, active }) {
            context.expect(!unlearned.bound, 'Without Iron Frame the iron golem stays unbound')
            context.expect(active.bound && active.boundToPlayer, 'With Iron Frame the iron golem binds to the player')
            context.expect(Math.abs(active.scale - boundScale('adapt:golem/iron_frame', 0.36)) < 0.0001, 'The bound iron golem takes the configured iron scale where the server has golem scale, else keeps its size')
            context.expect(Math.abs(active.maxHealth - (active.maxHealthBase + 50)) < 0.0001, 'Iron Frame level 5 adds 50 maximum health to the bound iron golem')
            context.expect(Math.abs(active.health - active.maxHealth) < 0.0001, 'The health bonus also heals the golem to its new maximum')
            context.expect(Math.abs(active.armor - (active.armorBase + 10)) < 0.0001, 'Iron Frame level 5 adds 10 armor')
            context.expect(Math.abs(active.attack - (active.attackBase + 7.5)) < 0.0001, 'Iron Frame level 5 adds 7.5 attack damage')
            return {
                assertions: ['unlearned binding leaves the iron golem unbound', 'learned binding shrinks the golem to 0.36 scale, adds 50 maximum health, 10 armor and 7.5 attack, and heals it to full'],
                measurements: { unlearned, active },
            }
        },
    }],
    ['adapt:golem/gatherer_core', {
        stage: 'golemancy-gatherer-binding', trigger: bind,
        prerequisites: [{ name: 'adapt:golem/animus_binding', level: 5 }, { name: 'adapt:golem/node_weaving', level: 1 }],
        prepare: ({ equip }) => equip('firework_star'),
        description: 'binding a snow golem with a Gatherer Core needs Gatherer Core learned and turns the golem into a working Gatherer',
        async verify({ context, unlearned, active }) {
            context.expect(!unlearned.bound, 'Without Gatherer Core the snow golem refuses the Gatherer Core and stays unbound')
            context.expect(active.bound && active.boundToPlayer, 'With Gatherer Core the snow golem binds to the player')
            context.expect(active.core === 'gatherer', 'The bound golem carries the Gatherer Core')
            context.expect(active.mode === 'work', 'A new Gatherer starts in Work mode, gathering around its home')
            return {
                assertions: ['unlearned binding leaves the snow golem unbound', 'learned binding makes the snow golem a Gatherer in Work mode'],
                measurements: { unlearned, active },
            }
        },
    }],
    ['adapt:golem/guardian_core', {
        stage: 'golemancy-guardian-binding', trigger: bind, prerequisites: [{ name: 'adapt:golem/animus_binding', level: 5 }],
        prepare: ({ equip }) => equip('firework_star'),
        description: 'binding a snow golem with a Guardian Core needs Guardian Core learned and turns the golem into a working Guardian',
        async verify({ context, unlearned, active }) {
            context.expect(!unlearned.bound, 'Without Guardian Core the snow golem refuses the Guardian Core and stays unbound')
            context.expect(active.bound && active.boundToPlayer, 'With Guardian Core the snow golem binds to the player')
            context.expect(active.core === 'guardian', 'The bound golem carries the Guardian Core')
            context.expect(active.mode === 'work', 'A new Guardian starts in Work mode, guarding its home')
            return {
                assertions: ['unlearned binding leaves the snow golem unbound', 'learned binding makes the snow golem a Guardian in Work mode'],
                measurements: { unlearned, active },
            }
        },
    }],
    ['adapt:golem/harvester_core', {
        stage: 'golemancy-harvester-binding', trigger: bind,
        prerequisites: [{ name: 'adapt:golem/animus_binding', level: 5 }, { name: 'adapt:golem/node_weaving', level: 1 }],
        prepare: ({ equip }) => equip('firework_star'),
        description: 'binding a snow golem with a Harvester Core needs Harvester Core learned and turns the golem into a working Harvester',
        async verify({ context, unlearned, active }) {
            context.expect(!unlearned.bound, 'Without Harvester Core the snow golem refuses the Harvester Core and stays unbound')
            context.expect(active.bound && active.boundToPlayer, 'With Harvester Core the snow golem binds to the player')
            context.expect(active.core === 'harvester', 'The bound golem carries the Harvester Core')
            context.expect(active.mode === 'work', 'A new Harvester starts in Work mode, ready for Harvest Nodes')
            return {
                assertions: ['unlearned binding leaves the snow golem unbound', 'learned binding makes the snow golem a Harvester in Work mode'],
                measurements: { unlearned, active },
            }
        },
    }],
    ['adapt:golem/lumber_core', {
        stage: 'golemancy-lumber-binding', trigger: bindWorker,
        prerequisites: [{ name: 'adapt:golem/animus_binding', level: 5 }, { name: 'adapt:golem/node_weaving', level: 1 }, { name: 'adapt:golem/copper_frame', level: 1 }, { name: 'adapt:golem/iron_frame', level: 1 }],
        prepare: ({ equip }) => equip('firework_star'),
        description: 'binding a copper golem (iron before 1.21.9) with a Lumber Core needs Lumber Core learned and turns the golem into a working Lumber golem',
        async verify({ context, unlearned, active }) {
            context.expect(!unlearned.bound, 'Without Lumber Core the copper golem refuses the Lumber Core and stays unbound')
            context.expect(active.bound && active.boundToPlayer, 'With Lumber Core the copper golem binds to the player')
            context.expect(active.core === 'lumber', 'The bound golem carries the Lumber Core')
            context.expect(active.mode === 'work', 'A new Lumber golem starts in Work mode, ready for Lumber Nodes')
            return {
                assertions: ['unlearned binding leaves the copper golem unbound', 'learned binding makes the copper golem a Lumber golem in Work mode'],
                measurements: { unlearned, active },
            }
        },
    }],
    ['adapt:golem/breaker_core', {
        stage: 'golemancy-breaker-binding', trigger: bindIron,
        prerequisites: [{ name: 'adapt:golem/animus_binding', level: 5 }, { name: 'adapt:golem/node_weaving', level: 1 }, { name: 'adapt:golem/iron_frame', level: 1 }],
        prepare: ({ equip }) => equip('firework_star'),
        description: 'binding an iron golem with a Breaker Core needs Breaker Core learned and turns the golem into a working Breaker',
        async verify({ context, unlearned, active }) {
            context.expect(!unlearned.bound, 'Without Breaker Core the iron golem refuses the Breaker Core and stays unbound')
            context.expect(active.bound && active.boundToPlayer, 'With Breaker Core the iron golem binds to the player')
            context.expect(active.core === 'breaker', 'The bound golem carries the Breaker Core')
            context.expect(active.mode === 'work', 'A new Breaker starts in Work mode, ready for Breaker Nodes')
            return {
                assertions: ['unlearned binding leaves the iron golem unbound', 'learned binding makes the iron golem a Breaker in Work mode'],
                measurements: { unlearned, active },
            }
        },
    }],
    ['adapt:golem/rancher_core', {
        stage: 'golemancy-rancher-binding', trigger: bindWorker,
        prerequisites: [{ name: 'adapt:golem/animus_binding', level: 5 }, { name: 'adapt:golem/node_weaving', level: 1 }, { name: 'adapt:golem/copper_frame', level: 1 }, { name: 'adapt:golem/iron_frame', level: 1 }],
        prepare: ({ equip }) => equip('firework_star'),
        description: 'binding a copper golem (iron before 1.21.9) with a Rancher Core needs Rancher Core learned and turns the golem into a working Rancher',
        async verify({ context, unlearned, active }) {
            context.expect(!unlearned.bound, 'Without Rancher Core the copper golem refuses the Rancher Core and stays unbound')
            context.expect(active.bound && active.boundToPlayer, 'With Rancher Core the copper golem binds to the player')
            context.expect(active.core === 'rancher', 'The bound golem carries the Rancher Core')
            context.expect(active.mode === 'work', 'A new Rancher starts in Work mode, ready for Pasture Nodes')
            return {
                assertions: ['unlearned binding leaves the copper golem unbound', 'learned binding makes the copper golem a Rancher in Work mode'],
                measurements: { unlearned, active },
            }
        },
    }],
    ['adapt:golem/sorter_core', {
        stage: 'golemancy-sorter-binding', trigger: bindCopper,
        prerequisites: [{ name: 'adapt:golem/animus_binding', level: 5 }, { name: 'adapt:golem/node_weaving', level: 1 }, { name: 'adapt:golem/copper_frame', level: 1 }],
        prepare: ({ equip }) => equip('firework_star'),
        description: 'binding a copper golem with a Sorter Core needs Sorter Core learned and turns the golem into a working Sorter',
        async verify({ context, unlearned, active }) {
            context.expect(!unlearned.bound, 'Without Sorter Core the copper golem refuses the Sorter Core and stays unbound')
            context.expect(active.bound && active.boundToPlayer, 'With Sorter Core the copper golem binds to the player')
            context.expect(active.core === 'sorter', 'The bound golem carries the Sorter Core')
            context.expect(active.mode === 'work', 'A new Sorter starts in Work mode, ready for Input Nodes')
            return {
                assertions: ['unlearned binding leaves the copper golem unbound', 'learned binding makes the copper golem a Sorter in Work mode'],
                measurements: { unlearned, active },
            }
        },
    }],
    ['adapt:golem/angler_core', {
        stage: 'golemancy-angler-binding', trigger: bindWorker,
        prerequisites: [{ name: 'adapt:golem/animus_binding', level: 5 }, { name: 'adapt:golem/node_weaving', level: 1 }, { name: 'adapt:golem/copper_frame', level: 1 }, { name: 'adapt:golem/iron_frame', level: 1 }],
        prepare: ({ equip }) => equip('firework_star'),
        description: 'binding a copper golem (iron before 1.21.9) with an Angler Core needs Angler Core learned and turns the golem into a working Angler',
        async verify({ context, unlearned, active }) {
            context.expect(!unlearned.bound, 'Without Angler Core the copper golem refuses the Angler Core and stays unbound')
            context.expect(active.bound && active.boundToPlayer, 'With Angler Core the copper golem binds to the player')
            context.expect(active.core === 'angler', 'The bound golem carries the Angler Core')
            context.expect(active.mode === 'work', 'A new Angler starts in Work mode, ready for Fishing Nodes')
            return {
                assertions: ['unlearned binding leaves the copper golem unbound', 'learned binding makes the copper golem an Angler in Work mode'],
                measurements: { unlearned, active },
            }
        },
    }],
    ['adapt:golem/overseer', {
        stage: 'golemancy-overseer', trigger: signalHold, prerequisites: [{ name: 'adapt:golem/animus_binding', level: 5 }],
        prepare: ({ equip }) => equip('firework_star'),
        description: 'sneak-left-clicking the air with the Crook cycles the signal to Hold, and left-clicking sends it to the bound companion',
        async verify({ context, unlearned, active }) {
            context.expect(unlearned.bound.bound && unlearned.bound.mode === 'follow', 'Without Overseer the companion binds and follows the player')
            context.expect(unlearned.signaled.mode === 'follow', 'Without Overseer the Crook signal leaves the companion following')
            context.expect(active.bound.bound && active.bound.mode === 'follow', 'With Overseer the companion binds and follows the player')
            context.expect(active.signaled.mode === 'stay', 'With Overseer the Hold signal makes the companion stay')
            return {
                assertions: ['unlearned Crook signals leave the companion in Follow mode', 'learned Hold signal switches the companion to Stay mode'],
                measurements: { unlearned, active },
            }
        },
    }],
    ['adapt:golem/runic_augments', {
        stage: 'golemancy-plinth', trigger: loadPlinth, prerequisites: [{ name: 'adapt:golem/animus_binding', level: 2 }],
        prepare: ({ equip }) => equip('plenty_pottery_sherd'),
        description: 'sneak-right-clicking an Animus Plinth lodestone with a Blank Rune places it on the plinth, and an empty-hand sneak-right-click takes it back',
        async verify({ context, unlearned, active }) {
            context.expect(!unlearned.loaded.center && unlearned.loaded.blankRunes === 1, 'Without Runic Augments the plinth takes nothing and the Blank Rune stays with the player')
            context.expect(active.loaded.center === 'blank_rune' && active.loaded.blankRunes === 0,
                `With Runic Augments the Blank Rune moves onto the lodestone (held ${active.held}; told ${JSON.stringify(active.messages)})`)
            context.expect(!active.retrieved.center && active.retrieved.blankRunes === 1, 'An empty-hand sneak-right-click takes the Blank Rune back')
            return {
                assertions: ['unlearned click leaves the plinth empty and keeps the Blank Rune', 'learned click loads the Blank Rune onto the lodestone and an empty-hand click returns it'],
                measurements: { unlearned, active },
            }
        },
    }],
    ['adapt:golem/node_weaving', {
        stage: 'golemancy-node', trigger: placeNode, prerequisites: [{ name: 'adapt:golem/animus_binding', level: 1 }],
        prepare: ({ equip }) => equip('brick'),
        description: 'sneak-right-clicking the top of a chest with a Deposit Node anchors the node there and uses up one node item',
        sound: 'minecraft:block.amethyst_block.place', soundVolume: 0.6, soundPitch: 1.4, particle: 'end_rod', particleCount: 8, particleOffset: 0.2,
        quantity: ({ active }) => Number(active?.used),
        async verify({ context, unlearned, active }) {
            context.expect(unlearned.nodes === 0, 'Unlearned sneak-right-click anchors no node')
            context.expect(unlearned.used === 0, 'Unlearned player keeps every Deposit Node')
            context.expect(active.nodes === 1 && active.type === 'deposit' && active.face === 'UP', 'Learned sneak-right-click anchors a Deposit Node to the top of the chest')
            context.expect(active.ownedByPlayer, 'The anchored node belongs to the player')
            context.expect(active.used === 1, 'Placing the node uses up one Deposit Node')
            return {
                assertions: ['unlearned click anchors nothing and keeps both nodes', 'learned click anchors one player-owned Deposit Node on the chest top and uses one item'],
                measurements: { unlearned, active },
            }
        },
    }],
    ['adapt:golem/masterwork', {
        stage: 'golemancy-masterwork', trigger: infuseHeart,
        prerequisites: [{ name: 'adapt:golem/animus_binding', level: 5 }, { name: 'adapt:golem/runic_augments', level: 3 }],
        description: 'right-clicking a loaded Animus Plinth with the Crook starts the Masterwork Heart infusion once Masterwork is learned',
        async verify({ context, unlearned, active }) {
            context.expect(!unlearned.ritual, 'Without Masterwork the plinth refuses to start the Masterwork Heart infusion')
            context.expect(active.ritual, 'With Masterwork the Masterwork Heart infusion starts on the plinth')
            return {
                assertions: ['unlearned Crook click leaves the plinth idle', 'learned Crook click starts the Masterwork Heart ritual'],
                measurements: { unlearned, active },
            }
        },
    }],
    ['adapt:golem/mending', {
        stage: 'golemancy-mending', trigger: mendGolem, prerequisites: [{ name: 'adapt:golem/animus_binding', level: 1 }],
        prepare: ({ equip }) => equip('snow_block'),
        description: 'right-clicking your hurt bound snow golem with a snow block heals it by the base amount plus the level bonus',
        sound: 'minecraft:block.amethyst_block.chime', soundVolume: 0.6, soundPitch: 1.6, particle: 'heart',
        async verify({ context, unlearned, active }) {
            context.expect(unlearned.bound && unlearned.boundToPlayer, 'The snow golem is bound to the player before the unlearned click')
            context.expect(Math.abs(unlearned.health - 2) < 0.0001, 'Without Golem Mending the snow block leaves the golem at 2 health')
            context.expect(active.bound && active.boundToPlayer, 'The snow golem is bound to the player before the learned click')
            context.expect(active.health >= 6 - 0.0001 && active.health <= 7 + 0.0001, 'Golem Mending level 5 heals 2 health doubled by the level bonus')
            return {
                assertions: ['unlearned snow block click leaves the bound golem at 2 health', 'learned snow block click heals the bound golem by 4 health'],
                measurements: { unlearned, active },
            }
        },
    }],
    ['adapt:golem/bone_frame', {
        stage: 'golemancy-bone-frame', trigger: revealServant,
        prerequisites: [{ name: 'adapt:golem/animus_binding', level: 1 }, { name: 'adapt:tragoul/skeletal_servant', level: 5 }],
        prepare: ({ equip }) => equip('bone'),
        description: 'summoning a skeletal servant with bones and then holding the Crook puts an owner-only status label over the servant',
        async verify({ context, unlearned, active }) {
            context.expect(unlearned.summoned.count >= 1 && unlearned.revealed.labeled === 0, 'Without Bone Frame the summoned servant carries no status label')
            context.expect(active.summoned.count >= 1 && active.revealed.labeled >= 1, 'With Bone Frame holding the Crook labels the summoned servant')
            return {
                assertions: ['unlearned Crook reveal leaves the summoned servant unlabeled', 'learned Crook reveal puts a status label on the summoned servant'],
                measurements: { unlearned, active },
            }
        },
    }],
    ['adapt:golem/stasis', {
        stage: 'golemancy-stasis', trigger: packGolem, prerequisites: [{ name: 'adapt:golem/animus_binding', level: 2 }],
        prepare: ({ equip }) => equip('iron_hoe'),
        description: 'sneak-right-clicking your bound snow golem with the Crook packs it into a Dormant Golem in your inventory',
        sound: 'minecraft:block.respawn_anchor.deplete', soundVolume: 0.8, soundPitch: 1.4, particle: 'reverse_portal',
        async verify({ context, unlearned, active }) {
            context.expect(Boolean(unlearned.golem?.bound && unlearned.golem.boundToPlayer), 'Without Stasis the bound snow golem stays in the world')
            context.expect(unlearned.dormantGolems === 0, 'Without Stasis no Dormant Golem is handed out')
            context.expect(!active.golem, 'With Stasis the bound snow golem leaves the world')
            context.expect(active.dormantGolems === 1, 'With Stasis the player receives one Dormant Golem')
            return {
                assertions: ['unlearned Crook sneak-click leaves the bound golem in the world', 'learned Crook sneak-click packs the golem into one Dormant Golem'],
                measurements: { unlearned, active },
            }
        },
    }],
])
