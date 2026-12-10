import { useOnCursor } from './vanilla-clicks.mjs'

export const MOUNTED_BOW_INPUT = 'mountedBow'

const GALLOP_SPEED = 0.1
const FULL_DRAW_TICKS = 20
const SHOTS = 'proofHorseBow'
const mounted = new WeakMap()

export class MountedBowSetupError extends Error {
  constructor(message) {
    super(`mounted bow setup: ${message}`)
  }
}

function requireSetup(condition, message) {
  if (!condition) throw new MountedBowSetupError(message)
}

const dataValue = reply => /(?:has the following entity data|has the following data): (\[[^\]]+\])/.exec(reply)?.[1]
const vector = reply => dataValue(reply)?.slice(1, -1).split(',').map(part => Number(part.trim().replace(/d$/i, '')))
const arrows = reply => Number(/Found (\d+) matching item/.exec(reply)?.[1])
const bowUses = reply => Number(/ has (\d+) \[?proofHorseBow\]?/.exec(reply)?.[1])
const horizontal = ([x, , z]) => Math.hypot(x, z)

export async function playMountedBow(driver, beat, { operator, names, wait }) {
  const { bot, state } = driver
  const rider = names.actor
  const horse = `execute as ${rider} on vehicle if entity @s[type=minecraft:horse,tag=hr] run data get entity @s`
  if (beat.hold.includes('use')) {
    const mount = bot.vehicle
    requireSetup(mount?.name === 'horse', 'client has no mounted horse before drawing')
    const owner = dataValue(await operator.run(`${horse} Owner`))
    const riderId = dataValue(await operator.run(`data get entity ${rider} UUID`))
    requireSetup(owner && owner === riderId, 'server rider does not own the mounted horse')
    const bow = await operator.run(`execute if items entity ${rider} weapon.mainhand minecraft:bow`)
    requireSetup(/Test passed/.test(bow) && bot.heldItem?.name === 'bow', 'bow is not in the main hand')
    const start = vector(await operator.run(`${horse} Pos`))
    requireSetup(start?.length === 3 && start.every(Number.isFinite), 'cannot read the mounted horse start position')
    const ammo = arrows(await operator.run(`clear ${rider} minecraft:arrow 0`))
    requireSetup(ammo === 16, `expected 16 arrows before drawing, got ${ammo}`)
    await operator.run(`scoreboard objectives add ${SHOTS} minecraft.used:minecraft.bow`)
    await operator.run(`scoreboard players set ${rider} ${SHOTS} 0`)
    const before = bowUses(await operator.run(`scoreboard players get ${rider} ${SHOTS}`))
    requireSetup(before === 0, 'could not establish a zero bow-use statistic')

    // A rider's first-person view clears its own mount. Use the regular in-air item packet for that view.
    const draw = useOnCursor(bot, { type: 'miss' })
    requireSetup(draw.packets.length === 1 && draw.packets[0].name === 'use_item' && draw.hand === 0 && bot.usingHeldItem,
      'main-hand bow use did not start')
    mounted.set(driver, { start, ammo, mountId: mount.id, tick: state.tick, lease: beat.ticks })
    driver.note('mounted bow draw', { horse: mount.id, owner, riderId, ammo, bowUses: before, packets: draw.packets, start })
    return
  }

  const draw = mounted.get(driver)
  try {
    requireSetup(draw && bot.vehicle?.id === draw.mountId && bot.heldItem?.name === 'bow' && bot.usingHeldItem,
      'actor did not stay mounted with the bow drawn')
    const motionBefore = vector(await operator.run(`${horse} Motion`))
    requireSetup(motionBefore?.length === 3 && motionBefore.every(Number.isFinite) && horizontal(motionBefore) >= GALLOP_SPEED,
      `horse below gallop speed before release, motion ${JSON.stringify(motionBefore)}`)
    const elapsed = state.tick - draw.tick
    requireSetup(elapsed >= FULL_DRAW_TICKS && elapsed < draw.lease, `bow was held for ${elapsed} ticks`)
    const releasedAt = state.tick
    bot.deactivateItem()
    driver.note('mounted bow release', { horse: draw.mountId, heldTicks: elapsed, motion: motionBefore, horizontalSpeed: horizontal(motionBefore) })

    await wait(1)
    const motionAfter = vector(await operator.run(`${horse} Motion`))
    const end = vector(await operator.run(`${horse} Pos`))
    const after = bowUses(await operator.run(`scoreboard players get ${rider} ${SHOTS}`))
    const ammo = arrows(await operator.run(`clear ${rider} minecraft:arrow 0`))
    const moved = end?.length === 3 && horizontal(end.map((coordinate, index) => coordinate - draw.start[index]))
    driver.note('mounted bow shot', { horse: draw.mountId, releasedAt, motion: motionAfter,
      horizontalSpeed: motionAfter?.length === 3 ? horizontal(motionAfter) : null, end, moved, ammo, bowUses: after })
    requireSetup(after === 1 && ammo === draw.ammo - 1, `expected one bow shot, found ${after} bow uses and ${ammo} arrows left`)
    requireSetup(bot.vehicle?.id === draw.mountId && moved >= GALLOP_SPEED && motionAfter?.length === 3 && motionAfter.every(Number.isFinite)
      && horizontal(motionAfter) >= GALLOP_SPEED, 'mounted horse did not keep moving at gallop speed through the shot')
  } finally {
    mounted.delete(driver)
    if (bot.usingHeldItem) bot.setQuickBarSlot((bot.quickBarSlot + 1) % 9)
    await operator.run(`scoreboard objectives remove ${SHOTS}`)
  }
}
