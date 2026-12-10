import { randomBytes } from 'node:crypto'
import { createQa } from './ledger-qa.mjs'
import { guardedScenario } from './operator-guard.mjs'

/** Exercises every `/adaptqa proof` subcommand once on swords content and checks each reply against the probe. */
export default guardedScenario({
  name: 'adapt-ledger-qa-smoke',
  description: 'Drive every /adaptqa proof fixture subcommand once against swords content and assert the probe follows.',
  async run(context) {
    const suffix = randomBytes(4).toString('hex')
    const actor = await context.connectActor(`AQAp${suffix}`)
    const opponent = await context.connectActor(`AQAo${suffix}`)
    const qa = createQa(context)
    const evidence = context.report.adapt = { actor: actor.bot.username, steps: [] }
    const expect = (condition, message, details) => {
      evidence.steps.push({ message, pass: Boolean(condition) })
      context.expect(condition, message, details === undefined ? { transcript: qa.transcript.slice(-3) } : details)
    }
    try {
      const reset = await qa.reset(actor)
      expect(reset.ok && reset.reset === 'LIVE', 'reset runs the live data reset')
      const before = await qa.probe(actor)
      evidence.before = before
      expect(before.skills.swords.level === 0 && Object.keys(before.adaptations).length === 0 && before.inventory.length === 0
        && before.mutations.length === 0 && before.debug === false && before.gamemode === 'survival', 'fresh probe is empty')
      for (const field of ['player', 'tick', 'health', 'maxHealth', 'food', 'saturation', 'gamemode', 'location', 'velocity', 'effects',
        'attributes', 'debug', 'power', 'skills', 'adaptations', 'mutations', 'cooldowns', 'inventory', 'cursor', 'openWindow']) {
        expect(field in before, `probe has ${field}`)
      }

      const swords = await qa.skill(actor, 'swords', 30)
      expect(swords.ok && swords.level === 30, 'skill sets swords to 30')
      expect((await qa.skill(actor, 'agility', 30)).level === 30, 'skill sets agility to 30')
      const knowledge = await qa.knowledge(actor, 'swords', 200)
      expect(knowledge.ok && knowledge.knowledge === 200, 'knowledge sets swords knowledge to 200')
      const power = await qa.power(actor, 5)
      expect(power.ok && power.available >= 5, 'power makes 5 power available', power)
      const learned = await qa.learn(actor, 'adapt:sword/machete', 2)
      expect(learned.ok && learned.level === 2 && learned.maxLevel > 2, 'learn sets an intermediate level', learned)
      let probe = await qa.probe(actor)
      expect(probe.adaptations['adapt:sword/machete'] === 2 && probe.skills.swords.knowledge === 200, 'probe shows the learned level and knowledge')

      const masterwork = await qa.masterwork(actor, 'swords', true)
      expect(masterwork.ok && masterwork.result === 'MASTERWORKED', 'masterwork on uses the real path', masterwork)
      const perk = await qa.perk(actor, 'swords', 'adapt:swords/masterwork_perk')
      expect(perk.ok && perk.active, 'the masterwork perk is held', perk)
      const noPerk = await qa.perk(actor, 'swords', 'none')
      expect(!noPerk.ok && noPerk.refused === 'PERK_BOUND_TO_MASTERWORK', 'perk none is refused on this build', noPerk)
      const bought = await qa.mastery(actor, 'swords.venomed-edge', 'buy')
      expect(bought.ok && bought.knowledgeBefore - bought.knowledge === bought.cost && bought.active, 'mastery buy spends knowledge', bought)
      const again = await qa.mastery(actor, 'swords.venomed-edge', 'buy')
      expect(!again.ok && again.refused === 'ALREADY_BOUGHT', 'a second buy is refused with its reason', again)
      const early = await qa.capstone(actor, 'swords', 'buy')
      expect(!early.ok && early.refused === 'MASTERIES_MISSING', 'capstone is refused before every Mastery', early)
      for (const mastery of ['swords/bladedance', 'adapt:swords/single_combat']) {
        expect((await qa.mastery(actor, mastery, 'grant')).held, `mastery grant ${mastery}`)
      }
      const capstone = await qa.capstone(actor, 'swords', 'buy')
      expect(capstone.ok && capstone.knowledgeBefore - capstone.knowledge === capstone.cost && capstone.active, 'capstone buy spends knowledge', capstone)
      probe = await qa.probe(actor)
      expect(probe.skills.swords.masterworked && probe.skills.swords.capstone && probe.skills.swords.masteries.length === 3
        && probe.skills.swords.perk === 'adapt:swords/masterwork_perk', 'probe shows masterwork, masteries, capstone and perk', probe.skills.swords)

      const debugOn = await qa.debug(actor, true)
      expect(debugOn.debug === true, 'debug on')
      expect((await qa.probe(actor)).debug === true, 'probe shows debug on')
      expect((await qa.debug(actor, false)).debug === false, 'debug off')
      const cooldowns = await qa.cooldowns(actor)
      expect(cooldowns.ok && Object.keys(cooldowns.after).length === 0, 'cooldowns leaves nothing running', cooldowns)
      const fired = await qa.fired(actor, 'adapt:sword/machete')
      expect(fired.id === 'adapt:sword/machete' && 'fired' in fired, 'fired answers for an adaptation', fired)

      const given = await qa.give(actor, 'swords/tool/whetstone', 1, 'keen')
      expect(given.ok && given.slots.length === 1 && given.slots[0].custom, 'give hands out a custom whetstone', given)
      probe = await qa.probe(actor)
      expect(probe.inventory.some(item => item.custom && item.id.includes('whetstone')), 'probe recognises the whetstone as an Adapt item', probe.inventory)

      const vanilla = await qa.give(actor, 'minecraft:iron_sword', 1)
      expect(vanilla.ok && vanilla.slots.some(item => item.id === 'minecraft:iron_sword' && !item.custom), 'give hands out a vanilla item', vanilla)
      await qa.reset(opponent)
      const faced = await qa.face(actor, opponent, 2.5)
      expect(faced.ok, 'face places the actor in front of the opponent', faced)
      const [mine, theirs] = await Promise.all([qa.probe(actor), qa.probe(opponent)])
      const gap = Math.hypot(mine.location.x - theirs.location.x, mine.location.z - theirs.location.z)
      expect(Math.abs(gap - 2.5) < 0.6, 'actor stands 2.5 blocks from the opponent', { gap })
      const placed = await qa.place(actor, Math.floor(mine.location.x) + 0.5, mine.location.y, Math.floor(mine.location.z) + 0.5)
      expect(placed.ok, 'place teleports the actor', placed)

      const off = await qa.masterwork(actor, 'swords', false)
      expect(off.ok && off.refund === 50 && !off.masterworked, 'masterwork off refunds the Mastery and capstone knowledge', off)
      const mutated = await qa.mutate(actor, 'swords', 'agility')
      expect(mutated.ok && typeof mutated.line === 'string', 'mutate uses the real path and names the line', mutated)
      probe = await qa.probe(actor)
      expect(probe.mutations.length === 1 && probe.mutations[0].line === mutated.line && probe.mutations[0].lead === 'swords', 'probe shows the mutation', probe.mutations)
      const unmutated = await qa.unmutate(actor, 'swords')
      expect(unmutated.ok && unmutated.unmutated[0] === mutated.line && 'swords' in unmutated.refunds, 'unmutate reports refunds', unmutated)

      const cleared = await qa.reset(actor)
      evidence.reset = cleared
      const after = cleared.after
      expect(cleared.ok && after.skills.swords.level === 0 && after.skills.swords.knowledge === 0 && !after.skills.swords.masterworked
        && after.mutations.length === 0 && Object.keys(after.adaptations).length === 0 && after.inventory.length === 0
        && after.power.used === 0, 'reset leaves a fresh player', after)
      evidence.after = await qa.probe(actor)
    } finally {
      evidence.transcript = qa.transcript
    }
  },
})
