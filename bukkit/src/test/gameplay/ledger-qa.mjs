import { randomBytes } from 'node:crypto'
import { fixtureJson } from './fixture-json.mjs'

/** Most transcript entries kept; older ones are dropped and counted, so a long run does not hold every probe. */
export const TRANSCRIPT_LIMIT = 500
const DEFAULT_TIMEOUT_MS = 10_000
const RESET_TIMEOUT_MS = 20_000
const MASTERY_ACTIONS = new Set(['buy', 'grant', 'reset'])
const GOLEM_ACTIONS = { bind: 4, mode: 1, health: 1, cargo: 2, node: 4, snapshot: 0, clear: 0 }

export function playerName(player) {
  const name = typeof player === 'string' ? player : player?.bot?.username ?? player?.username
  if (typeof name !== 'string' || !/^[A-Za-z0-9_]{1,16}$/.test(name)) throw new Error(`Not a player name or connected actor: ${String(name)}`)
  return name
}

function word(value, label) {
  const text = String(value)
  if (text.length === 0 || /\s/.test(text)) throw new Error(`${label} must be one word, found ${JSON.stringify(text)}`)
  return text
}

function whole(value, label) {
  if (!Number.isSafeInteger(value)) throw new Error(`${label} must be a whole number, found ${String(value)}`)
  return String(value)
}

function finite(value, label) {
  if (typeof value !== 'number' || !Number.isFinite(value)) throw new Error(`${label} must be a finite number, found ${String(value)}`)
  return String(value)
}

function onOff(value, label) {
  if (value === true || value === 'on') return 'on'
  if (value === false || value === 'off') return 'off'
  throw new Error(`${label} must be on or off, found ${String(value)}`)
}

/**
 * Client for `/adaptqa proof`, sent by the scenario's operator bot. Every method resolves to the reply JSON
 * (`ok`, `refused` when a game rule said no) and throws on `ADAPT_QA ERROR` or a timeout. Each call is recorded in
 * `transcript` as {command, reply, ms} (or {command, error, ms}).
 */
export function createQa(context, { timeoutMs = DEFAULT_TIMEOUT_MS, resetTimeoutMs = RESET_TIMEOUT_MS } = {}) {
  const prefix = randomBytes(3).toString('hex')
  let sequence = 0
  const transcript = []
  let dropped = 0
  let recorded = 0

  function record(entry) {
    transcript.push(entry)
    recorded++
    if (transcript.length > TRANSCRIPT_LIMIT) {
      transcript.splice(0, transcript.length - TRANSCRIPT_LIMIT)
      dropped = recorded - TRANSCRIPT_LIMIT
    }
  }

  function call(subcommand, player, args = [], wait = timeoutMs) {
    const name = playerName(player)
    const token = `p${prefix}${(++sequence).toString(36)}`
    return send(['/adaptqa proof', subcommand, name, ...args, token].join(' '), token, wait)
  }

  async function send(command, token, wait) {
    const started = Date.now()
    try {
      const reply = await fixtureJson(context, command, `PROOF ${token}`, wait)
      record({ command, reply, ms: Date.now() - started })
      return reply
    } catch (error) {
      record({ command, error: error.message, ms: Date.now() - started })
      throw error
    }
  }

  return {
    transcript,
    /** Where the transcript stands now; pass it to `since` to get the calls a case made. */
    mark: () => recorded,
    since: mark => transcript.slice(Math.max(0, transcript.length - (recorded - mark))),
    get dropped() { return dropped },
    reset: player => call('reset', player, [], resetTimeoutMs),
    skill: (player, skill, level) => call('skill', player, [word(skill, 'skill'), whole(level, 'level')]),
    knowledge: (player, skill, amount) => call('knowledge', player, [word(skill, 'skill'), whole(amount, 'knowledge')]),
    power: (player, amount) => call('power', player, [whole(amount, 'power')]),
    learn: (player, adaptation, level) => call('learn', player, [word(adaptation, 'adaptation'), whole(level, 'level')]),
    masterwork: (player, skill, on = true) => call('masterwork', player, [word(skill, 'skill'), onOff(on, 'masterwork')]),
    perk: (player, skill, perk) => call('perk', player, [word(skill, 'skill'), word(perk ?? 'none', 'perk')]),
    mastery: (player, mastery, action = 'buy') => {
      if (!MASTERY_ACTIONS.has(action)) throw new Error(`Mastery action must be buy, grant or reset, found ${action}`)
      return call('mastery', player, [word(mastery, 'mastery'), action])
    },
    capstone: (player, skill, action = 'buy') => {
      if (!MASTERY_ACTIONS.has(action)) throw new Error(`Capstone action must be buy, grant or reset, found ${action}`)
      return call('capstone', player, [word(skill, 'skill'), action])
    },
    mutate: (player, lead, partner) => call('mutate', player, [word(lead, 'lead'), word(partner, 'partner')]),
    unmutate: (player, lead = 'all') => call('unmutate', player, [word(lead, 'lead')]),
    give: (player, item, amount = 1, variant) => call('give', player,
      [word(item, 'item'), whole(amount, 'amount'), ...(variant === undefined || variant === null ? [] : [word(variant, 'variant')])]),
    debug: (player, on = true) => call('debug', player, [onOff(on, 'debug')]),
    cooldowns: player => call('cooldowns', player),
    probe: player => call('probe', player),
    fired: (player, adaptation) => call('fired', player, [word(adaptation, 'adaptation')]),
    /** Puts the player `distance` blocks in front of `other` and turns both to face each other. */
    face: (player, other, distance = 2) => call('face', player, [playerName(other), finite(distance, 'distance')]),
    place: (player, x, y, z) => call('place', player, [finite(x, 'x'), finite(y, 'y'), finite(z, 'z')]),
    /** A player by name, or the entity nearest the actor carrying scoreboard tag `selector`, with its adaptation marks. */
    target: (player, selector) => call('target', player, [word(selector, 'selector')]),
    /**
     * Golem staging through the Golemancy runtime: `bind <entity type> <core> <dx> <dz>`, `mode <mode>`,
     * `health <fraction>`, `cargo <item> <count>`, `node <type> <dx> <dy> <dz>`, `snapshot`, `clear`.
     */
    golem: (player, action, ...args) => {
      const arity = GOLEM_ACTIONS[action]
      if (arity === undefined) throw new Error(`Golem action must be one of ${Object.keys(GOLEM_ACTIONS).join(', ')}, found ${action}`)
      if (args.length !== arity) throw new Error(`Golem ${action} takes ${arity} arguments, found ${args.length}`)
      return call('golem', player, [action, ...args.map((value, index) => (typeof value === 'number' ? finite(value, `argument ${index + 1}`) : word(value, `argument ${index + 1}`)))])
    },
  }
}
