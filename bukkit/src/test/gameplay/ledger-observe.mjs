import { decodeSoundPacket, observeParticlePackets } from './feedback.mjs'

/*
 * What a mineflayer client sees of an effect: particle, sound, explosion, damage, effect and velocity packets, action-bar
 * text (the name matches any part of it, case and spaces ignored), server teleports of the actor (forced moves), entity
 * spawns, block changes, entity flags and poses sampled each tick, and the actor's longest airborne streak in ticks. Scenarios read it through `proofAssert` entries
 * with probe "client" and path ["seen", kind, name], optionally limited to the ticks between two beat marks.
 */

const LEVEL_EVENT_SOUNDS = Object.freeze({
  1029: 'minecraft:block.anvil.destroy', 1030: 'minecraft:block.anvil.use', 1031: 'minecraft:block.anvil.land',
  1035: 'minecraft:block.brewing_stand.brew', 1042: 'minecraft:block.grindstone.use', 1044: 'minecraft:block.smithing_table.use',
})

export const OBSERVE_RANGE = 64

/** Kinds a ["seen", kind, name] path reads; `max` kinds report the largest sample, the rest count events. */
export const SEEN_KINDS = Object.freeze({
  particle: 'count', sound: 'count', actionbar: 'count', spawn: 'count', block: 'count', effect: 'count', explosion: 'count', damage: 'count',
  teleport: 'count',
  velocity: 'max', flag: 'max', pose: 'max', airtime: 'max',
})

const FLAGS = Object.freeze({ fire: 0x01, sneak: 0x02, sprint: 0x08, swim: 0x10, invisible: 0x20, glow: 0x40, elytra: 0x80 })
const POSES = ['standing', 'fall_flying', 'sleeping', 'swimming', 'spin_attack', 'crouching', 'long_jumping', 'dying', 'croaking',
  'using_tongue', 'sitting', 'roaring', 'sniffing', 'emerging', 'digging', 'sliding', 'shooting', 'inhaling']
const WHO = new Set(['self', 'player', 'mob', '*'])
const BY_WHO = new Set(['damage', 'velocity', 'airtime'])

/** Resource ids compared without namespace or case; registry display names such as "Resistance" or "Fire Resistance" match too. */
const plain = name => String(name ?? '').replace(/^minecraft:/, '').toLowerCase().replace(/ /g, '_')

/** Whether a ["seen", ...] client path is one this module answers. */
export function seenPathSupported(path) {
  if (!Array.isArray(path) || path[0] !== 'seen' || !(path[1] in SEEN_KINDS)) return false
  if (path.length === 2) return true
  if (path.length !== 3 || typeof path[2] !== 'string') return false
  if (path[1] === 'flag') return path[2] in FLAGS || path[2] === '*'
  if (path[1] === 'airtime') return path[2] === 'self'
  if (path[1] === 'damage' || path[1] === 'velocity') return WHO.has(path[2])
  return true
}

/** Who an entity is to the observing bot. */
export function whoOf(bot, entity) {
  if (!entity) return 'mob'
  if (entity === bot.entity || entity.id === bot.entity?.id) return 'self'
  return entity.type === 'player' ? 'player' : 'mob'
}

/**
 * The value of a seen path over the recorded events: a count, or the largest sample for velocity, flag and pose.
 * window: { since, until } actor ticks (inclusive), either may be null; who: optional filter for the entity kind.
 */
export function seenValue(events, path, { since = null, until = null, who = null } = {}) {
  const kind = path[1]
  const name = path[2] ?? '*'
  const byWho = BY_WHO.has(kind) ? name : who ?? '*'
  const byName = BY_WHO.has(kind) ? '*' : plain(name)
  const matching = events.filter(event => event.kind === kind
    && (byName === '*' || (kind === 'actionbar' ? event.name.includes(byName) : event.name === byName))
    && (byWho === '*' || event.who === byWho)
    && (since === null || event.tick >= since)
    && (until === null || event.tick <= until))
  if (SEEN_KINDS[kind] === 'max') return matching.reduce((best, event) => Math.max(best, event.value), 0)
  return matching.length
}

/** Records what the bot sees until the returned detach() runs; samples flags and poses on `sample()` (each tick). */
export function createObserver(bot, clock) {
  const events = []
  const push = (kind, name, who, value = 1) => events.push({ kind, name: plain(name), who, value, tick: clock() })
  const client = bot._client
  const raw = typeof client?.on === 'function'
  const offs = []
  const on = (target, name, listener) => { target.on(name, listener); offs.push(() => target.off(name, listener)) }
  const entityWho = id => whoOf(bot, bot.entities?.[id])

  let particlesRaw = false
  if (raw) {
    try {
      offs.push(observeParticlePackets(bot, particle => push('particle', particle.name, '*'), () => {}))
      particlesRaw = true
    } catch {
      particlesRaw = false
    }
    const sound = packet => {
      try {
        const decoded = decodeSoundPacket(bot.registry, packet)
        if (decoded.name) push('sound', decoded.name, packet.entityId === undefined ? '*' : entityWho(packet.entityId))
      } catch {
        // a sound the registry cannot name is not evidence of anything
      }
    }
    on(client, 'sound_effect', sound)
    on(client, 'entity_sound_effect', sound)
    // some block sounds arrive as level events rather than sound packets
    on(client, 'world_event', packet => { const name = LEVEL_EVENT_SOUNDS[packet.effectId]; if (name) push('sound', name, '*') })
    // an explosion packet carries its own sound, so the blast is heard without a separate sound packet
    on(client, 'explosion', () => { push('explosion', 'explosion', '*'); push('sound', 'minecraft:entity.generic.explode', '*') })
    on(client, 'damage_event', packet => push('damage', 'damage', entityWho(packet.entityId)))
    on(client, 'entity_effect', packet => push('effect', bot.registry?.effects?.[packet.effectId]?.name ?? String(packet.effectId), entityWho(packet.entityId)))
    on(client, 'entity_velocity', packet => {
      const velocity = packet.velocity
      if (!velocity || ![velocity.x, velocity.y, velocity.z].every(Number.isFinite)) return
      push('velocity', 'velocity', entityWho(packet.entityId), Math.hypot(velocity.x, velocity.y, velocity.z))
    })
  } else {
    on(bot, 'soundEffectHeard', name => push('sound', name, '*'))
    on(bot, 'hardcodedSoundEffectHeard', id => { const name = bot.registry?.sounds?.[id]?.name; if (name) push('sound', name, '*') })
  }
  if (!particlesRaw) on(bot, 'particle', particle => push('particle', particle?.name ?? bot.registry?.particles?.[particle?.id]?.name, '*'))
  on(bot, 'actionBar', message => push('actionbar', typeof message?.toString === 'function' ? message.toString() : String(message ?? ''), '*'))
  on(bot, 'forcedMove', () => push('teleport', 'forced', 'self'))
  on(bot, 'entitySpawn', entity => push('spawn', entity?.name, whoOf(bot, entity)))
  on(bot, 'blockUpdate', (before, after) => { if (plain(before?.name) !== plain(after?.name)) push('block', after?.name ?? 'air', '*') })

  let airborne = 0
  function sample() {
    airborne = bot.entity && bot.entity.onGround === false ? airborne + 1 : 0
    if (airborne > 0) push('airtime', 'airtime', 'self', airborne)
    const counts = new Map()
    const add = (kind, name, who) => {
      const key = `${kind}\u0000${name}\u0000${who}`
      counts.set(key, (counts.get(key) ?? 0) + 1)
    }
    const origin = bot.entity?.position
    for (const entity of Object.values(bot.entities ?? {})) {
      if (!entity?.position || !origin || entity.position.distanceTo(origin) > OBSERVE_RANGE) continue
      const who = whoOf(bot, entity)
      const flags = entity.metadata?.[0]
      if (typeof flags === 'number') for (const [name, bit] of Object.entries(FLAGS)) if (flags & bit) add('flag', name, who)
      const pose = entity.metadata?.[6]
      const poseName = typeof pose === 'number' ? POSES[pose] : typeof pose === 'string' ? plain(pose).toLowerCase() : null
      if (poseName && poseName !== 'standing') add('pose', poseName, who)
    }
    for (const [key, value] of counts) {
      const [kind, name, who] = key.split('\u0000')
      push(kind, name, who, value)
    }
  }

  return {
    events,
    sample,
    clear: () => { events.length = 0 },
    detach: () => { for (const off of offs.splice(0)) off() },
  }
}

/** Every distinct thing seen, "kind name who" -> count (largest sample for velocity, flag and pose), for run evidence. */
export function seenSummary(events) {
  const summary = {}
  for (const event of events) {
    const key = `${event.kind} ${event.name} ${event.who}`
    summary[key] = SEEN_KINDS[event.kind] === 'max' ? Math.max(summary[key] ?? 0, Math.round(event.value * 1000) / 1000) : (summary[key] ?? 0) + 1
  }
  return summary
}
