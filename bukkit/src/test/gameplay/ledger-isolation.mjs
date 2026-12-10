import { randomBytes } from 'node:crypto'
import { fixtureJson } from './fixture-json.mjs'
import { playerName } from './ledger-qa.mjs'

const REPLY_TIMEOUT_MS = 20_000
const ARRIVAL_TIMEOUT_MS = 10_000
const ARRIVAL_RADIUS = 1.5
const POLL_MS = 50

/** The reply an `/adaptqa` build without the home command gives; the runner then keeps its old per-case reset only. */
export const UNSUPPORTED = /ADAPT_QA ERROR invalid fixture command/

const CLEAN_TIMEOUT_MS = 5_000
const PAD_TIMEOUT_MS = 10_000
const PAD_RETRY_MS = 1_000
const COUNT_OBJECTIVE = 'adaptiso'

/** The fixture arena GameplayFixture.setup creates (its _nether and _discovery companions keep their marked spots). */
export const ARENA_WORLD = /^adapt_gameplay_[0-9a-f]{32}$/
/** Where GameplayFixture.stage puts the actor: the arena centre, facing +x. */
export const ARENA_SPOT = { x: 0.5, y: 100, z: 0.5, yaw: -90, pitch: 0 }
/**
 * Every block the ledger rows build on, relative to the actor's start block: ledger-masterwork-cases.json reaches
 * x -40..66, y -1..83 and z -20..28 from it.
 */
export const CLEAN_BOX = { min: { x: -41, y: -1, z: -21 }, max: { x: 67, y: 85, z: 29 } }
/** GameplayFixture.resetArena's stone floor: the layer under the actor, 20 blocks each way. */
export const FLOOR_RADIUS = 20
/**
 * Where the opponent waits, relative to the actor's start block: behind the actor on both build axes, outside
 * CLEAN_BOX, and inside the 32-block tracking range so it still sees what spawns at the actor.
 */
export const PARK = { x: -16, z: -23 }
const AIR = new Set(['air', 'cave_air', 'void_air'])
const FOUND_LIMIT = 20

/**
 * Thrown when a bot cannot be put back, or the arena cannot be cleaned, before a case; the runner records the case as a
 * harness fault, not a game result. `reason` and `found` go into the case evidence when set.
 */
export class IsolationFault extends Error {
  constructor(message, options = {}) {
    super(message, options)
    this.name = 'IsolationFault'
    if (options.reason) this.reason = options.reason
    if (options.found) this.found = options.found
  }
}

const block = spot => ({ x: Math.floor(spot.x), y: Math.floor(spot.y), z: Math.floor(spot.z) })

/** The opponent's spot for an actor standing on `spot`: PARK from its block, facing the actor. */
export function parkingFor(spot, gamemode = 'survival') {
  const base = block(spot)
  return { world: spot.world, x: base.x + PARK.x + 0.5, y: base.y, z: base.z + PARK.z + 0.5, yaw: -45, pitch: 0, gamemode }
}

/** What a clean CLEAN_BOX holds at an offset from the actor's start block: the fixture floor, air everywhere else. */
export function cleanBlock(dx, dy, dz) {
  return dy === CLEAN_BOX.min.y && Math.abs(dx) <= FLOOR_RADIUS && Math.abs(dz) <= FLOOR_RADIUS ? 'stone' : 'air'
}

const range = (a, b) => `${a.x} ${a.y} ${a.z} ${b.x} ${b.y} ${b.z}`
const offset = (base, dx, dy, dz) => ({ x: base.x + dx, y: base.y + dy, z: base.z + dz })

/**
 * The fills that return CLEAN_BOX around `base` to its clean state, each under the 32768-block fill limit: air in
 * five-layer slabs above the floor, the fixture's stone floor, and air on the floor layer outside it.
 */
export function cleanFills(base) {
  const { min, max } = CLEAN_BOX
  const fills = []
  for (let y = min.y + 1; y <= max.y; y += 5) {
    fills.push(`fill ${range(offset(base, min.x, y, min.z), offset(base, max.x, Math.min(max.y, y + 4), max.z))} minecraft:air`)
  }
  const r = FLOOR_RADIUS
  const floor = min.y
  fills.push(`fill ${range(offset(base, -r, floor, -r), offset(base, r, floor, r))} minecraft:stone`)
  for (const [from, to] of [[[min.x, min.z], [-r - 1, max.z]], [[r + 1, min.z], [max.x, max.z]], [[-r, min.z], [r, -r - 1]], [[-r, r + 1], [r, max.z]]]) {
    fills.push(`fill ${range(offset(base, from[0], floor, from[1]), offset(base, to[0], floor, to[1]))} minecraft:air`)
  }
  return fills
}

/** The selector for every non-player entity inside CLEAN_BOX around `base`. */
export function strayEntities(base) {
  const { min, max } = CLEAN_BOX
  return `@e[type=!minecraft:player,x=${base.x + min.x},y=${base.y + min.y},z=${base.z + min.z},dx=${max.x - min.x},dy=${max.y - min.y},dz=${max.z - min.z}]`
}

/**
 * Every block of CLEAN_BOX around `base` that the client of `bot` sees differ from cleanBlock, and every chunk of it the
 * client has not loaded; at most FOUND_LIMIT blocks are listed, `dirty` counts them all.
 */
export function scanBlocks(bot, base) {
  const { min, max } = CLEAN_BOX
  const names = bot.registry?.blocksByStateId ?? {}
  const found = []
  const unloaded = []
  let dirty = 0
  for (let cx = Math.floor((base.x + min.x) / 16); cx <= Math.floor((base.x + max.x) / 16); cx++) {
    for (let cz = Math.floor((base.z + min.z) / 16); cz <= Math.floor((base.z + max.z) / 16); cz++) {
      const column = bot.world.getColumnAt({ x: cx * 16, y: 0, z: cz * 16 })
      if (!column) { unloaded.push([cx, cz]); continue }
      const x0 = Math.max(cx * 16, base.x + min.x)
      const x1 = Math.min(cx * 16 + 15, base.x + max.x)
      const z0 = Math.max(cz * 16, base.z + min.z)
      const z1 = Math.min(cz * 16 + 15, base.z + max.z)
      for (let x = x0; x <= x1; x++) {
        for (let z = z0; z <= z1; z++) {
          for (let dy = min.y; dy <= max.y; dy++) {
            const name = names[column.getBlockStateId({ x: x & 15, y: base.y + dy, z: z & 15 })]?.name ?? 'unknown'
            const expected = cleanBlock(x - base.x, dy, z - base.z)
            if (expected === 'air' ? AIR.has(name) : name === expected) continue
            dirty++
            if (found.length < FOUND_LIMIT) found.push({ block: name, expected, x, y: base.y + dy, z })
          }
        }
      }
    }
  }
  return { dirty, found, unloaded }
}

/** Non-player entities the client of `bot` sees inside CLEAN_BOX around `base`, by type and position. */
export function seenEntities(bot, base) {
  const { min, max } = CLEAN_BOX
  const inside = (value, low, high) => value >= low && value <= high + 1
  return Object.values(bot.entities ?? {})
    .filter(entity => entity !== bot.entity && entity.type !== 'player' && entity.position
      && inside(entity.position.x, base.x + min.x, base.x + max.x) && inside(entity.position.y, base.y + min.y, base.y + max.y)
      && inside(entity.position.z, base.z + min.z, base.z + max.z))
    .slice(0, FOUND_LIMIT)
    .map(entity => ({ entity: entity.name ?? entity.type, x: Number(entity.position.x.toFixed(1)), y: Number(entity.position.y.toFixed(1)), z: Number(entity.position.z.toFixed(1)) }))
}

const successors = new WeakMap()

/**
 * Records that `replacement` took over from `bot` after a planned relog. The runner keeps the bot objects it started with,
 * so a restore follows this chain to the live client instead of polling the position of one that quit.
 */
export function botReplaced(bot, replacement) {
  if (bot && replacement && bot !== replacement) successors.set(bot, replacement)
}

function liveBot(bot) {
  let current = bot
  while (successors.has(current)) current = successors.get(current)
  return current
}

function spotOf(reply) {
  const at = reply?.location
  if (!at || typeof at.world !== 'string' || ![at.x, at.y, at.z].every(Number.isFinite)) throw new Error(`home reply has no location: ${JSON.stringify(reply)}`)
  return { world: at.world, x: at.x, y: at.y, z: at.z, yaw: Number(at.yaw) || 0, pitch: Number(at.pitch) || 0, gamemode: String(reply.gamemode ?? 'survival') }
}

const distance = (position, spot) => Math.hypot(position.x - spot.x, position.y - spot.y, position.z - spot.z)

/**
 * Where the runner's bots stand between cases, through `/adaptqa home`: `mark` reads each bot's world, position and
 * gamemode on the server; `restore` respawns, dismounts, closes windows, clears transient vanilla state, teleports each
 * bot, and waits until the bot's own client has arrived. The operator goes to its home, the actor to its home (in the
 * fixture arena: ARENA_SPOT), the opponent to a pad at PARK from the actor, off every row's build area. `clean` then
 * returns the arena around the actor to the fixture's floor and air with no entities, and verifies it before the case.
 */
export function createIsolation(context, { send = fixtureJson, replyTimeoutMs = REPLY_TIMEOUT_MS, arrivalTimeoutMs = ARRIVAL_TIMEOUT_MS,
  pollMs = POLL_MS, cleanTimeoutMs = CLEAN_TIMEOUT_MS, padTimeoutMs = PAD_TIMEOUT_MS } = {}) {
  const prefix = randomBytes(3).toString('hex')
  let sequence = 0
  let objective = false
  let placed = null

  function call(args) {
    const token = `h${prefix}${(++sequence).toString(36)}`
    return send(context, ['/adaptqa home', ...args, token].join(' '), `HOME ${token}`, replyTimeoutMs)
  }

  /** Sends `lines` in order and resolves once the server has run them all. */
  async function commands(lines) {
    for (const line of lines) await context.command(line)
    const marker = `ISO ${prefix}${(++sequence).toString(36)}`
    await context.command(`/tellraw @s "${marker}"`, marker, replyTimeoutMs)
  }

  /** How many entities `selector` matches around the actor, counted on the server; null when the count never came back. */
  async function count(actorName, selector) {
    const holder = `#iso${prefix}`
    if (!objective) {
      await commands([`/scoreboard objectives add ${COUNT_OBJECTIVE} dummy`])
      objective = true
    }
    await commands([`/scoreboard players reset ${holder} ${COUNT_OBJECTIVE}`,
      `/execute at ${actorName} store result score ${holder} ${COUNT_OBJECTIVE} if entity ${selector}`])
    const reply = await context.command(`/scoreboard players get ${holder} ${COUNT_OBJECTIVE}`, new RegExp(`${holder} (has -?\\d+|.*none is set)`), replyTimeoutMs)
    const match = / has (-?\d+)/.exec(String(reply ?? ''))
    return match ? Number(match[1]) : null
  }

  async function waitFor(check) {
    const deadline = Date.now() + cleanTimeoutMs
    while (true) {
      context.signal?.throwIfAborted()
      const result = await check()
      if (result.ok || Date.now() >= deadline) return result
      await new Promise(resolve => setTimeout(resolve, pollMs))
    }
  }

  /**
   * Lays a stone pad under `park` with air above it and waits until the actor's client shows it. Right after the actor
   * arrives somewhere new the server may not have loaded the pad's chunk yet, and a fill there does nothing, so the fills
   * are sent again every PAD_RETRY_MS until the pad shows or `padTimeoutMs` runs out.
   */
  async function buildPad(actor, park) {
    const name = playerName(actor)
    const at = block(park)
    const names = actor.registry?.blocksByStateId ?? {}
    const blockName = dy => {
      const position = { x: at.x, y: at.y + dy, z: at.z }
      if (typeof actor.world.getColumnAt === 'function' && !actor.world.getColumnAt(position)) return 'unloaded'
      return names[actor.world.getBlockStateId(position)]?.name
    }
    const ready = () => blockName(-1) === 'stone' && AIR.has(blockName(0)) && AIR.has(blockName(1))
    const deadline = Date.now() + padTimeoutMs
    let sends = 0
    while (true) {
      context.signal?.throwIfAborted()
      await commands([`/execute at ${name} run fill ${range(offset(at, -1, -1, -1), offset(at, 1, -1, 1))} minecraft:stone`,
        `/execute at ${name} run fill ${range(offset(at, -1, 0, -1), offset(at, 1, 2, 1))} minecraft:air`])
      sends++
      const retry = Math.min(deadline, Date.now() + PAD_RETRY_MS)
      while (!ready() && Date.now() < retry) await new Promise(resolve => setTimeout(resolve, pollMs))
      if (ready()) return sends
      if (Date.now() >= deadline) {
        throw new IsolationFault(`parking pad for the opponent not in place at ${at.x} ${at.y} ${at.z} after ${sends} fills: `
          + `floor ${blockName(-1)}, feet ${blockName(0)}, head ${blockName(1)}`)
      }
    }
  }

  async function arrive(bot, spot) {
    const deadline = Date.now() + arrivalTimeoutMs
    while (true) {
      context.signal?.throwIfAborted()
      const position = bot.entity?.position
      if (position && distance(position, spot) <= ARRIVAL_RADIUS) return position
      if (Date.now() >= deadline) {
        throw new IsolationFault(`${bot.username} did not arrive at ${spot.world} ${spot.x.toFixed(1)} ${spot.y.toFixed(1)} ${spot.z.toFixed(1)} within ${arrivalTimeoutMs} ms`
          + (position ? `; client at ${position.x.toFixed(1)} ${position.y.toFixed(1)} ${position.z.toFixed(1)}` : '; client has no position'))
      }
      await new Promise(resolve => setTimeout(resolve, pollMs))
    }
  }

  async function sendReturn(bot, spot) {
    const name = playerName(bot)
    return call(['return', name, spot.world, spot.x, spot.y, spot.z, spot.yaw, spot.pitch, spot.gamemode])
  }

  return {
    /** Each bot's spot now, by name. */
    async mark(bots) {
      const spots = new Map()
      for (const bot of bots.map(liveBot)) spots.set(playerName(bot), spotOf(await call(['mark', playerName(bot)])))
      return spots
    },
    /**
     * Puts the operator on its spot in `homes`, the actor on its spot (ARENA_SPOT in the fixture arena) and the opponent
     * on a pad at PARK from the actor; a home whose world is gone falls back to `fallback`. Resolves to one evidence line
     * per bot and throws IsolationFault when a bot cannot be placed.
     */
    async restore(homes, { operator, actor, opponent }, fallback = homes) {
      const evidence = []
      const home = bot => {
        const name = playerName(bot)
        const spot = homes.get(name) ?? fallback.get(name)
        if (!spot) throw new IsolationFault(`no home recorded for ${name}`)
        return spot
      }
      const onArena = spot => (ARENA_WORLD.test(spot.world) ? { ...spot, ...ARENA_SPOT } : spot)
      if (operator) evidence.push((await place(liveBot(operator), home(operator), fallback, spot => spot)).line)
      const actorBot = liveBot(actor)
      const stood = await place(actorBot, onArena(home(actorBot)), fallback, onArena)
      evidence.push(stood.line)
      placed = { bot: actorBot, spot: stood.spot }
      if (opponent) {
        const opponentBot = liveBot(opponent)
        const park = parkingFor(stood.spot, home(opponentBot).gamemode)
        await buildPad(actorBot, park)
        evidence.push((await place(opponentBot, park, new Map(), spot => spot)).line)
      }
      return evidence
    },
    /**
     * In the fixture arena, removes every non-player entity in CLEAN_BOX around the actor's spot and returns its blocks to
     * cleanBlock, then waits until the server counts no entity there and the actor's client sees every block clean.
     * Throws IsolationFault 'harness: arena not clean' with what was found when that does not happen. Elsewhere the
     * case modules build their own arenas, and this resolves to { skipped }.
     */
    async clean() {
      if (!placed) throw new IsolationFault('clean before any restore')
      const { bot, spot } = placed
      if (!ARENA_WORLD.test(spot.world)) return { skipped: `${spot.world} is not the fixture arena` }
      const name = playerName(bot)
      const base = block(spot)
      const stray = strayEntities(base)
      // a killed mob lies dying for 20 ticks; sunk first, it leaves the box at once
      await commands([`/execute at ${name} as ${stray} at @s run tp @s ~ -400 ~`, `/execute at ${name} run kill ${stray}`,
        ...cleanFills(base).map(fill => `/execute at ${name} run ${fill}`)])
      const blocks = await waitFor(async () => {
        const scan = scanBlocks(bot, base)
        return { ...scan, ok: scan.dirty === 0 && scan.unloaded.length === 0 }
      })
      const entities = await waitFor(async () => {
        const counted = await count(name, stray)
        return { counted, ok: counted === 0 }
      })
      if (!blocks.ok || !entities.ok) {
        const found = { blocks: blocks.found, dirtyBlocks: blocks.dirty, unloadedChunks: blocks.unloaded, entities: seenEntities(bot, base),
          entityCount: entities.counted }
        throw new IsolationFault(`arena not clean around ${spot.world} ${base.x} ${base.y} ${base.z}: ${blocks.dirty} blocks off, `
          + `${blocks.unloaded.length} chunks unloaded, ${entities.counted ?? 'unknown'} entities`, { reason: 'harness: arena not clean', found })
      }
      return { world: spot.world, x: base.x, y: base.y, z: base.z, blocks: 'clean', entities: 0 }
    },
  }

  /** Returns `bot` to `spot`, or to its `fallback` spot (through `adjust`) when the world is gone, and waits for its client. */
  async function place(bot, spot, fallback, adjust) {
    const name = playerName(bot)
    let reply
    try {
      reply = await sendReturn(bot, spot)
      const other = fallback.get(name) ? adjust(fallback.get(name)) : null
      if (reply?.refused === 'WORLD_GONE' && other && other.world !== spot.world) {
        spot = other
        reply = await sendReturn(bot, spot)
      }
    } catch (error) {
      throw new IsolationFault(`home return for ${name} failed: ${error?.message ?? error}`, { cause: error })
    }
    if (reply?.ok !== true) throw new IsolationFault(`home return for ${name} refused: ${reply?.refused ?? JSON.stringify(reply)}`)
    await arrive(bot, spot)
    return {
      spot,
      line: { player: name, world: spot.world, x: spot.x, y: spot.y, z: spot.z, gamemode: spot.gamemode, from: reply.from?.world,
        respawned: reply.respawned === true, dismounted: reply.dismounted === true },
    }
  }
}
