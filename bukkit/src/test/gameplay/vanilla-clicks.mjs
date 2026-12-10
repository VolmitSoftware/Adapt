/**
 * Right clicks as the vanilla 26.1 client sends them (Minecraft.startUseItem): for the main hand and then the off hand,
 * an interact on the picked entity or a use-on on the picked block, then a use of the held item, until one predicts
 * success. Installed on every bot by bot-connect.mjs; activateBlock, activateEntity and activateItem go through it.
 * The recorded client sequences it reproduces are in ledger-item-click-recordings.json.
 */
import { installDigging } from './vanilla-digging.mjs'

export const BLOCK_REACH = 4.5
export const CREATIVE_BLOCK_REACH = 5
export const ENTITY_REACH = 3
export const CREATIVE_ENTITY_REACH = 5
const MAIN = 0
const OFF = 1

/** Blocks whose use with no item (main hand only) always succeeds, unless the player sneaks with something in either hand. */
export const INTERACTIVE_BLOCK = /(chest|barrel|shulker_box|furnace|smoker|crafting_table|crafter|brewing_stand|anvil|grindstone|smithing_table|stonecutter|loom|cartography_table|enchanting_table|beacon|hopper|dropper|dispenser|_door|_trapdoor|_fence_gate|lever|_button|_bed|bell|note_block|repeater|comparator|daylight_detector|decorated_pot|_sign|flower_pot|ender_chest|trapped_chest)$/
/** Interactive-looking blocks a player cannot open or toggle by hand. */
const NOT_BY_HAND = /^(iron_door|iron_trapdoor)$/
const props = block => { try { return block.getProperties?.() ?? {} } catch { return {} } }
const RAW_FOOD = /^(beef|porkchop|chicken|mutton|rabbit|cod|salmon|potato|kelp)$/
const BOOKISH = /^(book|enchanted_book|written_book|writable_book|knowledge_book)$/
/** Blocks whose use with no item depends on their state (JukeboxBlock, LecternBlock, ComposterBlock, CakeBlock ...). */
const CONDITIONAL_USE = {
    jukebox: (block) => props(block).has_record === true,
    lectern: (block) => props(block).has_book === true,
    composter: (block) => Number(props(block).level) === 8,
    cake: (block, bot) => (bot.food ?? 20) < 20 || creative(bot),
    respawn_anchor: (block) => Number(props(block).charges) > 0,
    chiseled_bookshelf: () => false,
    campfire: () => false,
    soul_campfire: () => false,
    cauldron: () => false,
    vault: () => false,
    trial_spawner: () => false,
}
/** Item-on-block uses that succeed client-side (useItemOn), in either hand. */
function itemUseOn(block, item, bot) {
    if (!item) return false
    const state = props(block)
    if (block.name === 'jukebox') return !state.has_record && /^music_disc_/.test(item.name)
    if (block.name === 'lectern') return !state.has_book && /^(written_book|writable_book)$/.test(item.name)
    if (block.name === 'chiseled_bookshelf') return BOOKISH.test(item.name)
    if (block.name === 'decorated_pot') return true
    if (/campfire$/.test(block.name)) return RAW_FOOD.test(item.name)
    if (block.name === 'cake') return /candle$/.test(item.name)
    if (block.name === 'respawn_anchor') return item.name === 'glowstone' && Number(state.charges ?? 0) < 4
    if (block.name === 'vault') return /trial_key$/.test(item.name)
    if (/cauldron$/.test(block.name)) return /(bucket|glass_bottle|potion)$/.test(item.name)
    return false
}
/** Entities the client's own interaction predicts as a success with any item. */
export const INTERACTIVE_ENTITY = /^(villager|wandering_trader|horse|donkey|mule|skeleton_horse|zombie_horse|camel|llama|trader_llama|.*_boat|.*_raft|boat|chest_boat|minecart|chest_minecart|furnace_minecart|hopper_minecart|command_block_minecart|item_frame|glow_item_frame)$/
/** Items whose use on these blocks succeeds client-side. */
const USE_ON = [
    [/_hoe$/, /^(dirt|grass_block|dirt_path|coarse_dirt|rooted_dirt)$/],
    [/_axe$/, /(_log|_wood|_stem|_hyphae|copper.*|bamboo_block)$/],
    [/_shovel$/, /^(grass_block|dirt|podzol|mycelium|coarse_dirt|rooted_dirt|campfire|soul_campfire)$/],
    [/^bone_meal$/, /(sapling|wheat|carrots|potatoes|beetroots|grass_block|moss_block|short_grass|fern|tall_grass|melon_stem|pumpkin_stem|sweet_berry_bush|cocoa|bamboo|kelp|seagrass|mangrove_propagule|azalea|_mushroom|torchflower_crop|pitcher_crop)$/],
    // buckets of fluid are BucketItem.use (an item use with its own fluid trace), not a use-on; powder snow is a block item
    [/^(flint_and_steel|fire_charge|powder_snow_bucket|armor_stand|item_frame|glow_item_frame|painting|end_crystal|.*_spawn_egg)$/, /./],
    [/minecart$/, /rail$/],
    [/^ender_eye$/, /^end_portal_frame$/],
    [/^honeycomb$/, /copper/],
]
/** Items whose use in air the client predicts as consuming the click without a swing (drawn, eaten, raised, drunk). */
export const CONSUME_ITEM = /^(bow|crossbow|shield|spyglass|trident|goat_horn|brush|potion|milk_bucket|honey_bottle|ominous_bottle|.*_spear)$/
/** Items whose use in air the client predicts as a success with a swing (thrown, cast, equipped, opened). */
export const SWING_ITEM = /^(snowball|egg|blue_egg|brown_egg|ender_pearl|experience_bottle|splash_potion|lingering_potion|wind_charge|fishing_rod|written_book|writable_book|.*_helmet|.*_chestplate|.*_leggings|.*_boots|elytra|turtle_helmet|carved_pumpkin)$/
/** Items whose use on these entities succeeds client-side. */
const USE_ON_ENTITY = [
    [/^name_tag$/, /./],
    [/^lead$/, /./],
    [/^saddle$/, /^(pig|strider|horse|donkey|mule|camel)$/],
    [/^shears$/, /^(sheep|mooshroom|snow_golem|bogged)$/],
    [/^(bucket|bowl)$/, /^(cow|mooshroom|goat)$/],
    [/^(wheat|wheat_seeds|carrot|potato|beetroot|golden_carrot|dandelion|seagrass|hay_block|cod|salmon|tropical_fish|slime_ball|bone|porkchop|beef|chicken|rotten_flesh|sweet_berries|glow_berries|cactus|torchflower_seeds|pitcher_pod|crimson_fungus|warped_fungus|spider_eye|kelp)$/, /^(cow|sheep|pig|chicken|goat|mooshroom|rabbit|horse|donkey|mule|llama|fox|cat|ocelot|wolf|panda|turtle|bee|axolotl|frog|camel|sniffer|armadillo|strider|hoglin|parrot)$/],
]

const FOOD = item => Boolean(item?.name) && /(apple|bread|beef|porkchop|chicken|mutton|rabbit|cod|salmon|potato|carrot|melon_slice|cookie|pie|stew|soup|berries|kelp|chorus_fruit|beetroot|tropical_fish|pufferfish|spider_eye|rotten_flesh)$/.test(item.name)
/** Vanilla foods with can_always_eat. */
const ALWAYS_EDIBLE = /^(golden_apple|enchanted_golden_apple|chorus_fruit|suspicious_stew)$/
const FLUID_BUCKET = /^(water_bucket|lava_bucket|.*fish_bucket|axolotl_bucket|tadpole_bucket)$/

/** The item's food component, from prismarine-item's 26.x component list, or null. */
function foodComponent(item) {
    const components = item?.components ?? []
    const found = Array.isArray(components) ? components.find(component => /(^|:)food$/.test(String(component.type ?? component.name ?? ''))) : null
    return found ? found.data ?? found.value ?? found : null
}

/** Whether a food is eaten at full hunger: can_always_eat on its food component, or a vanilla food that has it. */
export function canAlwaysEat(item) {
    const food = foodComponent(item)
    if (food && (food.can_always_eat !== undefined || food.canAlwaysEat !== undefined)) return Boolean(food.can_always_eat ?? food.canAlwaysEat)
    return ALWAYS_EDIBLE.test(item?.name ?? '')
}

/** A source block of water or lava on the look ray within reach, which an empty bucket's own fluid trace picks up. */
function fluidOnRay(bot) {
    if (typeof bot.blockAt !== 'function' || !bot.entity?.position) return false
    const eye = eyePosition(bot)
    const look = viewDirection(bot.entity.yaw, bot.entity.pitch)
    const Vector = bot.entity.position.constructor
    let previous = null
    for (let distance = 0; distance <= BLOCK_REACH; distance += 0.05) {
        const cell = [Math.floor(eye.x + look.x * distance), Math.floor(eye.y + look.y * distance), Math.floor(eye.z + look.z * distance)]
        if (previous && cell.every((value, index) => value === previous[index])) continue
        previous = cell
        const block = bot.blockAt(new Vector(...cell))
        if (!block) continue
        if (/^(water|lava)$/.test(block.name)) {
            let level = 0
            try { level = Number(block.getProperties?.().level ?? 0) } catch { level = 0 }
            if (level === 0) return true
            continue
        }
        if (block.boundingBox === 'block') return false
    }
    return false
}

export const handItem = (bot, hand) => (hand === MAIN ? bot.heldItem : bot.inventory?.slots?.[45]) ?? null

function creative(bot) {
    return bot.game?.gameMode === 'creative'
}

/** The vanilla look direction for mineflayer's yaw and pitch. */
export function viewDirection(yaw, pitch) {
    return { x: -Math.sin(yaw) * Math.cos(pitch), y: Math.sin(pitch), z: -Math.cos(yaw) * Math.cos(pitch) }
}

export function eyePosition(bot) {
    const position = bot.entity.position
    return { x: position.x, y: position.y + (bot.entity.eyeHeight ?? 1.62), z: position.z }
}

/** Ray against an entity's box: the distance and hit point, or null. */
export function rayBox(origin, direction, entity, limit) {
    const half = (entity.width ?? 0.6) / 2
    const low = [entity.position.x - half, entity.position.y, entity.position.z - half]
    const high = [entity.position.x + half, entity.position.y + (entity.height ?? 1.8), entity.position.z + half]
    const o = [origin.x, origin.y, origin.z]
    const d = [direction.x, direction.y, direction.z]
    let near = 0
    let far = limit
    for (let axis = 0; axis < 3; axis++) {
        if (Math.abs(d[axis]) < 1e-12) {
            if (o[axis] < low[axis] || o[axis] > high[axis]) return null
            continue
        }
        const a = (low[axis] - o[axis]) / d[axis]
        const b = (high[axis] - o[axis]) / d[axis]
        near = Math.max(near, Math.min(a, b))
        far = Math.min(far, Math.max(a, b))
        if (near > far) return null
    }
    return { distance: near, point: { x: o[0] + d[0] * near, y: o[1] + d[1] * near, z: o[2] + d[2] * near } }
}

const NOT_PICKABLE = /^(item|experience_orb|arrow|spectral_arrow|trident|area_effect_cloud|marker|block_display|item_display|text_display|interaction_hidden|lightning_bolt|evoker_fangs|fishing_bobber|snowball|egg|ender_pearl|potion|splash_potion|lingering_potion|experience_bottle|wind_charge|breeze_wind_charge|llama_spit|shulker_bullet|firework_rocket|eye_of_ender|small_fireball|fireball|dragon_fireball|wither_skull)$/

/** Blocks a crosshair ray passes through: no outline shape. */
const UNTARGETED = /^(air|cave_air|void_air|water|lava|light|structure_void|bubble_column|fire|soul_fire|moving_piston)$/

/**
 * The client traces outline shapes, mineflayer's raycast collision shapes, so plants, crops, saplings, buttons, levers,
 * torches and rails are invisible to it. The first such block along the ray (taken as its whole cell) wins when it is
 * nearer than the raycast hit.
 */
function nearerOutline(bot, eye, direction, reach, hit) {
    if (typeof bot.blockAt !== 'function') return hit
    const limit = hit?.intersect ? Math.hypot(hit.intersect.x - eye.x, hit.intersect.y - eye.y, hit.intersect.z - eye.z) : reach
    let previous = [Math.floor(eye.x), Math.floor(eye.y), Math.floor(eye.z)]
    for (let distance = 0; distance <= limit; distance += 0.02) {
        const point = eye.offset(direction.x * distance, direction.y * distance, direction.z * distance)
        const cell = [Math.floor(point.x), Math.floor(point.y), Math.floor(point.z)]
        if (cell[0] === previous[0] && cell[1] === previous[1] && cell[2] === previous[2]) continue
        const found = bot.blockAt(new eye.constructor(cell[0], cell[1], cell[2]))
        if (found && !UNTARGETED.test(found.name) && found.shapes?.length === 0) {
            const axis = cell.findIndex((value, index) => value !== previous[index])
            const step = cell[axis] - previous[axis]
            found.face = [[5, 4], [1, 0], [3, 2]][axis][step > 0 ? 1 : 0]
            found.intersect = point
            return found
        }
        previous = cell
    }
    return hit
}

/**
 * What the crosshair picks, as GameRenderer.pick does: the block the outline ray meets within block reach, unless a
 * pickable entity within entity reach is nearer.
 */
export function pick(bot) {
    // prismarine-world's raycast takes the bot's own vector class
    const Vector = bot.entity.position.constructor
    const at = eyePosition(bot)
    const look = viewDirection(bot.entity.yaw, bot.entity.pitch)
    const eye = new Vector(at.x, at.y, at.z)
    const direction = new Vector(look.x, look.y, look.z)
    const blockReach = creative(bot) ? CREATIVE_BLOCK_REACH : BLOCK_REACH
    const entityReach = creative(bot) ? CREATIVE_ENTITY_REACH : ENTITY_REACH
    const block = nearerOutline(bot, eye, direction, blockReach, bot.world?.raycast?.(eye, direction, blockReach) ?? null)
    const blockDistance = block?.intersect ? Math.hypot(block.intersect.x - eye.x, block.intersect.y - eye.y, block.intersect.z - eye.z) : Infinity
    let entity = null
    let best = Math.min(entityReach, blockDistance)
    for (const candidate of Object.values(bot.entities ?? {})) {
        if (candidate === bot.entity || !candidate?.position || (candidate.username && candidate.username === bot.username) || NOT_PICKABLE.test(candidate.name ?? '')) continue
        const hit = rayBox(eye, direction, candidate, best)
        if (hit && hit.distance <= best) { entity = { entity: candidate, point: hit.point }; best = hit.distance }
    }
    if (entity) return { type: 'entity', ...entity }
    if (block) return { type: 'block', block }
    return { type: 'miss' }
}

const sneaking = bot => Boolean(bot.getControlState?.('sneak') || bot.entity?.crouching)

/** The client's prediction for a use-on: 'success' (stops, swings), 'fail' (stops) or 'pass'. */
export function predictUseOn(bot, hand, block, item) {
    const anything = Boolean(handItem(bot, MAIN) || handItem(bot, OFF))
    const suppressed = sneaking(bot) && anything
    if (!suppressed) {
        if (itemUseOn(block, item, bot)) return 'success'
        if (hand === MAIN && !NOT_BY_HAND.test(block.name)) {
            const conditional = CONDITIONAL_USE[block.name]
            if (conditional ? conditional(block, bot) : INTERACTIVE_BLOCK.test(block.name)) return 'success'
        }
    }
    if (!item) return 'pass'
    if (bot.registry?.blocksByName?.[item.name] && item.name !== 'air') return 'success'
    if (USE_ON.some(([items, blocks]) => items.test(item.name) && blocks.test(block.name))) return 'success'
    return 'pass'
}

/** The client's prediction for an entity interaction. */
export function predictInteract(bot, entity, item) {
    if (INTERACTIVE_ENTITY.test(entity.name ?? '') && !sneaking(bot)) return 'success'
    if (item && USE_ON_ENTITY.some(([items, kinds]) => items.test(item.name) && kinds.test(entity.name ?? ''))) return 'success'
    return 'pass'
}

/** The client's prediction for a use of the held item: 'consume' (stops, no swing), 'swing' (stops, swings) or 'pass'. */
export function predictUse(bot, item, target = { type: 'miss' }) {
    if (!item) return 'pass'
    if (FOOD(item) || foodComponent(item)) return canAlwaysEat(item) || (bot.food ?? 20) < 20 || creative(bot) ? 'consume' : 'pass'
    if (/^(bow|crossbow)$/.test(item.name)) {
        const ammo = creative(bot) || (bot.inventory?.items?.() ?? []).some(other => /arrow|firework_rocket/.test(other.name))
        return ammo ? 'consume' : 'pass'
    }
    // BucketItem.use: a full bucket empties onto the block it traces, an empty one fills from a fluid source on the ray
    if (FLUID_BUCKET.test(item.name)) return target.type === 'block' ? 'swing' : 'pass'
    if (item.name === 'bucket') return fluidOnRay(bot) ? 'swing' : 'pass'
    if (CONSUME_ITEM.test(item.name)) return 'consume'
    if (SWING_ITEM.test(item.name)) return 'swing'
    return 'pass'
}

const DIRECTION = { '0,-1,0': 0, '0,1,0': 1, '0,0,-1': 2, '0,0,1': 3, '-1,0,0': 4, '1,0,0': 5 }

function yawDegrees(bot) {
    const degrees = (Math.PI - bot.entity.yaw) * 180 / Math.PI
    return ((degrees % 360) + 540) % 360 - 180
}

/**
 * One right click on whatever the crosshair picks now, written in one burst (one client tick). Returns what was picked,
 * the hand whose action succeeded (or null) and the packets written.
 */
export function useOnCursor(bot, target = pick(bot)) {
    const packets = []
    const write = (name, body) => { packets.push({ name, ...summary(name, body) }); bot._client.write(name, body) }
    const swing = hand => write('arm_animation', { hand })
    const done = hand => ({ target, hand, packets })
    for (const hand of [MAIN, OFF]) {
        const item = handItem(bot, hand)
        if (target.type === 'entity') {
            const { entity, point } = target
            write('use_entity', {
                target: entity.id, hand, sneaking: sneaking(bot),
                location: { x: point.x - entity.position.x, y: point.y - entity.position.y, z: point.z - entity.position.z },
            })
            if (predictInteract(bot, entity, item) === 'success') { swing(hand); return done(hand) }
        } else if (target.type === 'block') {
            const { block } = target
            const hit = block.intersect
            write('block_place', {
                hand, location: block.position, direction: block.face,
                cursorX: hit.x - block.position.x, cursorY: hit.y - block.position.y, cursorZ: hit.z - block.position.z,
                insideBlock: false, worldBorderHit: false, sequence: bot._nextSequence(),
            })
            const result = predictUseOn(bot, hand, block, item)
            if (result === 'success') { swing(hand); return done(hand) }
            if (result === 'fail') return done(null)
        }
        if (item) {
            write('use_item', { hand, sequence: bot._nextSequence(), rotation: { x: yawDegrees(bot), y: -bot.entity.pitch * 180 / Math.PI } })
            const result = predictUse(bot, item, target)
            if (result === 'consume') { bot.usingHeldItem = true; return done(hand) }
            if (result === 'swing') { swing(hand); return done(hand) }
        }
    }
    return done(null)
}

function summary(name, body) {
    const at = body.location
    if (name === 'block_place') return { hand: body.hand, pos: [at.x, at.y, at.z], face: body.direction, sequence: body.sequence }
    if (name === 'use_entity') return { hand: body.hand, target: body.target, sneaking: body.sneaking }
    if (name === 'use_item') return { hand: body.hand, sequence: body.sequence }
    return { hand: body.hand }
}

/** Every right click a bot attempted, in order, until the harness drains it (ledger-run.mjs adds it to each case report). */
export const clickLog = []
const CLICK_LOG_LIMIT = 500

/** The click log since the last drain, emptied. */
export function drainClicks() {
    return clickLog.splice(0, clickLog.length)
}

/** A click the harness meant to send that the vanilla client would not send. */
export class ClickNotSent extends Error {
    constructor(detail) {
        super(`harness: click not sent: ${detail.intended} (${detail.distance === null ? 'distance unknown' : `${detail.distance.toFixed(2)} blocks from the eye`}): ${detail.reason}`)
        this.name = 'ClickNotSent'
        this.detail = detail
    }
}

const round2 = value => Math.round(value * 100) / 100
const describeBlock = block => `${block.name} at ${block.position.x},${block.position.y},${block.position.z}`
const describeEntity = entity => `${entity.name ?? entity.type ?? 'entity'} #${entity.id}`
const describePick = target => target.type === 'block' ? describeBlock(target.block) : target.type === 'entity' ? describeEntity(target.entity) : 'nothing'

function record(bot, entry) {
    clickLog.push({ at: new Date().toISOString(), bot: bot.username ?? null, ...entry })
    if (clickLog.length > CLICK_LOG_LIMIT) clickLog.splice(0, clickLog.length - CLICK_LOG_LIMIT)
}

/**
 * Sends the click if the crosshair is on the intended target, else logs and throws ClickNotSent: the target is out of
 * the client's reach, the ray meets nothing, or it meets something else first.
 */
function clickOn(bot, call, intended, matches, point, reach) {
    const eye = eyePosition(bot)
    const distance = point ? round2(Math.hypot(point.x - eye.x, point.y - eye.y, point.z - eye.z)) : null
    const target = pick(bot)
    let reason = null
    if (!matches(target)) {
        if (distance !== null && distance > reach) reason = `out of reach (the client reaches ${reach})`
        else if (target.type === 'miss') reason = 'the crosshair ray meets nothing'
        else reason = `the crosshair ray meets ${describePick(target)} first`
    }
    if (reason) {
        const detail = { intended, distance, reason, picked: describePick(target) }
        record(bot, { call, intended, distance, picked: detail.picked, sent: false, reason, packets: [] })
        throw new ClickNotSent(detail)
    }
    const result = useOnCursor(bot, target)
    record(bot, { call, intended, distance, picked: describePick(target), sent: true, hand: result.hand, packets: result.packets })
    return result
}

/** Returns the promise with its rejection marked handled, so a caller that does not await it (mineflayer's openBlock) cannot crash the process; the error is still in the click log. */
function settled(promise) {
    promise.catch(() => {})
    return promise
}

/** The centre of the block's face on its shape (a chest's top is at 0.875), relative to the block. */
export function faceCentre(block, face) {
    const shapes = block.shapes?.length ? block.shapes : [[0, 0, 0, 1, 1, 1]]
    const low = [0, 1, 2].map(axis => Math.min(...shapes.map(shape => shape[axis])))
    const high = [0, 1, 2].map(axis => Math.max(...shapes.map(shape => shape[axis + 3])))
    const along = (axis, step) => (step > 0 ? high[axis] : step < 0 ? low[axis] : (low[axis] + high[axis]) / 2)
    return { x: along(0, face.x), y: along(1, face.y), z: along(2, face.z) }
}

/** The point of the entity's box nearest the eye, which is what the client's entity reach is measured to. */
function nearestOnBox(bot, entity) {
    const eye = eyePosition(bot)
    const half = (entity.width ?? 0.6) / 2
    const clamp = (value, low, high) => Math.min(Math.max(value, low), high)
    return { x: clamp(eye.x, entity.position.x - half, entity.position.x + half), y: clamp(eye.y, entity.position.y, entity.position.y + (entity.height ?? 1.8)),
        z: clamp(eye.z, entity.position.z - half, entity.position.z + half) }
}

/**
 * What stands between the eye and the point, as the crosshair ray meets it: another block or a pickable entity that is not
 * the target ({ block } or { entity }). Null when the line is clear.
 */
export function blockerOnLine(bot, eye, point, target) {
    const Vector = bot.entity.position.constructor
    const length = Math.hypot(point.x - eye.x, point.y - eye.y, point.z - eye.z)
    if (length < 1e-6) return null
    const from = new Vector(eye.x, eye.y, eye.z)
    const direction = new Vector((point.x - eye.x) / length, (point.y - eye.y) / length, (point.z - eye.z) / length)
    const hit = nearerOutline(bot, from, direction, length, bot.world?.raycast?.(from, direction, length) ?? null)
    const isTarget = block => target.block && block.position.x === target.block.position.x && block.position.y === target.block.position.y
        && block.position.z === target.block.position.z
    if (hit && !isTarget(hit)) {
        const at = hit.intersect ? Math.hypot(hit.intersect.x - eye.x, hit.intersect.y - eye.y, hit.intersect.z - eye.z) : 0
        if (at < length - 0.02) return describeBlock(hit)
    }
    for (const candidate of Object.values(bot.entities ?? {})) {
        if (candidate === bot.entity || candidate === target.entity || candidate.id === target.entity?.id || !candidate?.position
            || (candidate.username && candidate.username === bot.username) || NOT_PICKABLE.test(candidate.name ?? '')) continue
        const crossing = rayBox(eye, direction, candidate, length - 0.02)
        if (crossing) return describeEntity(candidate)
    }
    return null
}

/**
 * A cell on the bot's own floor about `keep` blocks across from the point, on the bot's side first, whose feet and head
 * are free, whose floor holds and, with a target, whose line to the point is clear: where a player walks up to click
 * something. Null when the ring around the point is walled in.
 */
export function standingSpot(bot, point, keep = 2, reach = BLOCK_REACH, target = null) {
    const feetY = Math.floor(bot.entity.position.y + 1e-6)
    const Vector = bot.entity.position.constructor
    const free = (x, y, z) => { const block = bot.blockAt(new Vector(x, y, z)); return block !== null && block.boundingBox === 'empty' }
    const solid = (x, y, z) => { const block = bot.blockAt(new Vector(x, y, z)); return block !== null && block.boundingBox === 'block' }
    const toward = Math.atan2(bot.entity.position.z - point.z, bot.entity.position.x - point.x)
    for (let step = 0; step < 16; step++) {
        const angle = toward + Math.PI / 8 * Math.ceil(step / 2) * (step % 2 ? 1 : -1)
        const x = Math.floor(point.x + Math.cos(angle) * keep)
        const z = Math.floor(point.z + Math.sin(angle) * keep)
        const eye = { x: x + 0.5, y: feetY + 1.62, z: z + 0.5 }
        const distance = Math.hypot(point.x - eye.x, point.y - eye.y, point.z - eye.z)
        if (distance > reach - 0.5 || distance < 1.2) continue
        if (!free(x, feetY, z) || !free(x, feetY + 1, z) || !solid(x, feetY - 1, z)) continue
        if (target && blockerOnLine(bot, eye, point, target)) continue
        return { x, y: feetY, z }
    }
    return null
}

/** Turns to the point and lets the rotation go out with the next movement packet before any click is written. */
export async function aim(bot, point) {
    const before = [bot.entity.yaw, bot.entity.pitch]
    await bot.lookAt(point, true)
    if (before[0] !== bot.entity.yaw || before[1] !== bot.entity.pitch) await bot.waitForTicks(1)
}

/** Mineflayer plugin: routes activateBlock, activateEntity and activateItem through useOnCursor, and digging through vanilla-digging.mjs. */
export function vanillaClicks(bot) {
    if (bot.vanillaClicks) return
    bot.vanillaClicks = true
    installDigging(bot, () => {
        const target = pick(bot)
        return target.type === 'block' ? { block: target.block, face: target.block.face } : null
    })
    const release = bot.deactivateItem?.bind(bot)
    bot.useOnCursor = () => useOnCursor(bot)
    const reach = () => (creative(bot) ? CREATIVE_BLOCK_REACH : BLOCK_REACH)
    const entityReach = () => (creative(bot) ? CREATIVE_ENTITY_REACH : ENTITY_REACH)
    const sameBlock = block => target => target.type === 'block' && target.block.position.x === block.position.x
        && target.block.position.y === block.position.y && target.block.position.z === block.position.z
    const sameEntity = entity => target => target.type === 'entity' && target.entity.id === entity.id
    bot.activateBlock = (block, direction, cursorPos) => settled((async () => {
        const face = direction ?? { x: 0, y: 1, z: 0 }
        const cursor = cursorPos ?? faceCentre(block, face)
        const point = block.position.offset(cursor.x, cursor.y, cursor.z)
        await aim(bot, point)
        return clickOn(bot, 'activateBlock', describeBlock(block), sameBlock(block), point, reach())
    })())
    bot.activateEntity = entity => settled((async () => {
        const point = entity.position.offset(0, (entity.height ?? 1.8) / 2, 0)
        await aim(bot, point)
        return clickOn(bot, 'activateEntity', describeEntity(entity), sameEntity(entity), nearestOnBox(bot, entity), entityReach())
    })())
    bot.activateEntityAt = (entity, position) => settled((async () => {
        await aim(bot, position)
        return clickOn(bot, 'activateEntityAt', describeEntity(entity), sameEntity(entity), nearestOnBox(bot, entity), entityReach())
    })())
    // mineflayer's placeBlock and placeEntity write their own block_place for the reference block after a look that
    // has not gone out yet, so the packet could name a block other than the crosshair's; they go through the click here
    bot._genericPlace = async (referenceBlock, faceVector, options = {}) => {
        let cursor = { x: 0.5 + faceVector.x * 0.5, y: 0.5 + faceVector.y * 0.5, z: 0.5 + faceVector.z * 0.5 }
        if (cursor.y === 0.5 && options.half === 'top') cursor.y += 0.25
        else if (cursor.y === 0.5 && options.half === 'bottom') cursor.y -= 0.25
        if (options.delta) cursor = { x: options.delta.x, y: options.delta.y, z: options.delta.z }
        await bot.activateBlock(referenceBlock, faceVector, cursor)
        return referenceBlock.position
    }
    bot.activateItem = () => {
        const result = useOnCursor(bot)
        const entry = { call: 'activateItem', intended: 'the held item', picked: describePick(result.target), hand: result.hand, packets: result.packets }
        if (!result.packets.length) {
            const reason = 'both hands are empty and the crosshair is on nothing, so the client sends nothing'
            record(bot, { ...entry, sent: false, reason })
            throw new ClickNotSent({ intended: 'the held item', distance: null, reason, picked: entry.picked })
        }
        record(bot, { ...entry, sent: true })
    }
    bot.deactivateItem = () => {
        // The client releases the use key without a packet unless an item is being used.
        if (bot.usingHeldItem && release) release()
        bot.usingHeldItem = false
    }
}

export const directionOf = face => DIRECTION[`${face.x},${face.y},${face.z}`]
