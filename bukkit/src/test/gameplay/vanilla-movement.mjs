/**
 * Bot movement under the attributes the 26.x client reads while it moves (LivingEntity.getGravity, getJumpPower,
 * maxUpStep, the sneaking speed and water movement efficiency). prismarine-physics hardcodes gravity 0.08, a 0.42 jump,
 * a 0.6 step and a 0.3 sneak factor, so a server-set attribute never reached the bot. With every attribute at its
 * default the engine runs untouched. Recorded client jumps it reproduces are in ledger-movement-recordings.json.
 *
 * movement_speed already reaches prismarine-physics once its wire name is aliased (26.x sends generic.movement_speed).
 * safe_fall_distance and fall_damage_multiplier are applied by the server alone: the client sends positions and the
 * server works out the fall, so the bot has nothing to apply for them.
 */

export const DEFAULTS = Object.freeze({ gravity: 0.08, jump_strength: 0.42, step_height: 0.6, sneaking_speed: 0.3, water_movement_efficiency: 0 })

/** An attribute's value with its modifiers (base, then add, then multiply base, then multiply total), as the client works it out. */
export function attributeValue(attribute) {
    if (!attribute) return null
    let total = attribute.value ?? attribute.base ?? 0
    const modifiers = attribute.modifiers ?? []
    for (const modifier of modifiers) if (modifier.operation === 0) total += modifier.amount
    const added = total
    for (const modifier of modifiers) if (modifier.operation === 1) total += added * modifier.amount
    for (const modifier of modifiers) if (modifier.operation === 2) total += total * modifier.amount
    return total
}

/** The attribute named `name` from an entity's attribute map, whatever namespace the wire used (minecraft:, generic., player.). */
export function readAttribute(attributes, name) {
    if (!attributes) return null
    for (const [key, value] of Object.entries(attributes)) {
        if (key.replace(/^.*[.:]/, '') === name) return attributeValue(value)
    }
    return null
}

/** The movement attributes the bot is under, each falling back to its default. */
export function movementAttributes(entity) {
    const out = {}
    for (const [name, fallback] of Object.entries(DEFAULTS)) out[name] = readAttribute(entity?.attributes, name) ?? fallback
    return out
}

const isDefault = values => Object.entries(DEFAULTS).every(([name, fallback]) => values[name] === fallback)

/**
 * One physics tick under the attributes. With defaults it is the engine's own simulatePlayer, untouched. Otherwise the
 * engine constants take the attribute values for this tick and are put back after it; the jump goes in through the
 * engine's jump boost term (prismarine adds 0.1 per level after its 0.42 base), so the jump the bot makes is
 * jump_strength times the block jump factor plus Jump Boost, as getJumpPower is.
 */
export function simulateWithAttributes(physics, simulate, state, world, values) {
    if (isDefault(values)) return simulate(state, world)
    const saved = { gravity: physics.gravity, waterGravity: physics.waterGravity, lavaGravity: physics.lavaGravity, stepHeight: physics.stepHeight, sneakSpeed: physics.sneakSpeed,
        liquidAcceleration: physics.liquidAcceleration }
    const scale = values.gravity / DEFAULTS.gravity
    physics.gravity = values.gravity
    physics.waterGravity = saved.waterGravity * scale
    physics.lavaGravity = saved.lavaGravity * scale
    physics.stepHeight = values.step_height
    physics.sneakSpeed = values.sneaking_speed
    const jumpBoost = state.jumpBoost
    const depthStrider = state.depthStrider
    if (values.jump_strength !== DEFAULTS.jump_strength) {
        const honey = physics.honeyblockJumpSpeed ?? 0.4
        const below = typeof world.getBlock === 'function' && state.pos?.floored ? world.getBlock(state.pos.floored().offset(0, -0.5, 0)) : null
        const factor = below?.name === 'honey_block' ? honey : 1
        state.jumpBoost = (jumpBoost ?? 0) + (Math.fround(values.jump_strength) - Math.fround(0.42)) * factor / 0.1
    }
    if (values.water_movement_efficiency > 0 && state.isInWater) waterEfficiency(physics, state, values)
    try {
        return simulate(state, world)
    } finally {
        Object.assign(physics, saved)
        state.jumpBoost = jumpBoost
        state.depthStrider = depthStrider
    }
}

/** Below 1, so the engine's depth-strider blend never reaches its fixed end (see waterEfficiency). */
const STRIDER_EDGE = 1 - 2.3e-8

/**
 * Water movement efficiency, as travelInWater applies it: horizontal inertia blends from 0.8 toward 0.546 and the
 * acceleration from 0.02 toward the walking speed (getSpeed), both by the efficiency (halved off the ground).
 * prismarine-physics has the inertia blend for Depth Strider but blends the acceleration toward a fixed 0.7, so the
 * engine's start acceleration is set so that its blend lands on the client's value. The blend weight stays a hair
 * under 1, where the engine would ignore the start value; the error that leaves is about 1e-8 a tick.
 */
function waterEfficiency(physics, state, values) {
    const efficiency = Math.min(Math.fround(values.water_movement_efficiency), STRIDER_EDGE)
    const weight = state.onGround ? efficiency : efficiency * 0.5
    const sprinting = Boolean(state.control?.sprint)
    const speed = (readAttribute(state.attributes, 'movement_speed') ?? 0.1) * (sprinting ? 1.3 : 1)
    const target = 0.02 + (speed - 0.02) * weight
    state.depthStrider = efficiency * 3
    physics.liquidAcceleration = (target - 0.7 * weight) / (1 - weight)
}

/** Mineflayer plugin: bot physics under the movement attributes, and every attribute also kept under its minecraft: name. */
export function vanillaMovement(bot) {
    if (bot.vanillaMovement) return
    bot.vanillaMovement = true
    bot.on('entityAttributes', entity => {
        for (const key of Object.keys(entity?.attributes ?? {})) {
            const bare = /^(?:(?:generic|player)\.)?([a-z_]+)$/.exec(key)
            if (bare) entity.attributes[`minecraft:${bare[1]}`] = entity.attributes[key]
        }
    })
    const install = () => {
        const physics = bot.physics
        if (!physics || physics.vanillaMovement) return
        physics.vanillaMovement = true
        const simulate = physics.simulatePlayer.bind(physics)
        physics.simulatePlayer = (state, world) => simulateWithAttributes(physics, simulate, state, world, movementAttributes(bot.entity))
    }
    install()
    bot.once('inject_allowed', install)
    bot.once('login', install)
}
