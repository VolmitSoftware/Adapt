/**
 * Click inputs a mineflayer bot cannot make with its own attack or use. A scenario row picks one with
 * { "verb": "click", "key": "attack", "input": "<name>" }; the real client ignores `input` and clicks as usual.
 * A row that names an input hashes this file (see BEAT_INPUT_FILE in ledger-sources.mjs).
 */

const STAB_REACH = 4.5

/**
 * A spear's left click: the client sends player action 7 (stab) and the server runs the jab, lunge included.
 * bot.attack sends an entity attack, which a spear never lands.
 */
function stab(driver) {
  const { bot } = driver
  const entity = bot.entityAtCursor?.(STAB_REACH) ?? null
  driver.note('stab', entity ? `entity ${entity.name} #${entity.id}` : 'air')
  bot._client.write('block_dig', { status: 7, location: { x: 0, y: 0, z: 0 }, face: 0, sequence: 0 })
}

export const BEAT_INPUTS = Object.freeze({ stab })

/** Plays the click input a beat names on its driver. */
export async function playInput(driver, beat) {
  const input = BEAT_INPUTS[beat.input]
  if (!input) throw new Error(`click input ${beat.input} is not supported`)
  await input(driver, beat)
}
