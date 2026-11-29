import { randomBytes } from 'node:crypto'
import { fixtureJson } from './fixture-json.mjs'
import { synchronizePlayerInput } from './player-input.mjs'
import { synchronizePlayerVelocity } from './player-velocity.mjs'

const SERVANT = 'adapt:tragoul/skeletal_servant'
const HANDS = { GUARD: ['_sword', 'minecraft:shield'], BOWMAN: ['minecraft:bow', 'minecraft:air'], BERSERKER: ['_axe', 'minecraft:air'] }

export default {
    name: 'adapt-tragoul-loadout',
    description: 'Summon Skeletal Servants with a mixed loadout and then three bowmen, checking each role arms and fights as set.',
    async run(context) {
        const suffix = randomBytes(4).toString('hex')
        const actor = await context.connectActor(`AQAl${suffix}`)
        const opponent = await context.connectActor(`AQAm${suffix}`)
        const stops = [actor, opponent].flatMap(player => [synchronizePlayerInput(player.bot), synchronizePlayerVelocity(player.bot)])
        const evidence = context.report.tragoulLoadout = { trials: [] }
        let sequence = 0
        let setup = false
        const snapshot = () => {
            const token = `l${++sequence}`
            return fixtureJson(context, `/adaptqa snapshot ${actor.bot.username} ${token}`, `SNAPSHOT ${token}`)
        }
        const preference = command => fixtureJson(context, `/adaptqa preferences ${actor.bot.username} ${command}`,
            `PREFERENCES ${command.split(' ')[0]}`, 10000)
        const loadout = async roles => {
            for (let slot = 0; slot < roles.length; slot++) await preference(`set ${SERVANT} servant-slot-${slot + 1} ${roles[slot]}`)
        }
        const armed = (servant, role) => servant.mainHand.endsWith(HANDS[role][0]) && servant.offHand === HANDS[role][1]
        async function summon() {
            const bone = actor.bot.inventory.items().find(item => item.name === 'bone')
            context.expect(Boolean(bone), 'Actor holds bones')
            await actor.bot.equip(bone, 'hand')
            actor.bot.setControlState('sneak', true)
            await actor.bot.waitForTicks(3)
            await actor.bot.look(0, 0, true)
            actor.bot.activateItem()
            await actor.bot.waitForTicks(4)
            actor.bot.deactivateItem()
            actor.bot.setControlState('sneak', false)
            await actor.bot.waitForTicks(30)
        }
        try {
            await context.command(`/adaptqa setup ${actor.bot.username} ${opponent.bot.username}`, /^ADAPT_QA SETUP /, 60000)
            setup = true
            await preference(`learn ${SERVANT}`)
            await context.command('/adaptqa stage tragoul-qa-servant', /^ADAPT_QA STAGE tragoul-qa-servant$/, 10000)
            await actor.bot.waitForTicks(10)
            await context.step('A guard, a bowman and a berserker rise armed for their slots and fight the mark', async () => {
                const roles = ['GUARD', 'BOWMAN', 'BERSERKER']
                await loadout(roles)
                for (let count = 0; count < 3; count++) await summon()
                const raised = await snapshot()
                const servants = raised.tragoul.servants
                context.expect(servants.length === 3, 'Three servants are out', { servants })
                for (const role of roles) context.expect(servants.filter(servant => armed(servant, role)).length === 1, `One ${role} is armed for its role`, { servants })
                const target = actor.bot.entities[raised.tragoul.targets.primary.entityId]
                context.expect(Boolean(target), 'The marked cow is visible')
                await actor.bot.lookAt(target.position.offset(0, 0.8, 0), true)
                actor.bot.attack(target)
                await actor.bot.waitForTicks(160)
                const fought = await snapshot()
                const cow = fought.tragoul.targets.primary
                context.expect(cow.dead || (cow.health < raised.tragoul.targets.primary.health && cow.lastDamagerServant),
                    'The servants attack and damage the marked cow', { cow })
                evidence.trials.push({ roles, raised: servants, cow })
            })
            await context.step('Switching every slot to bowman rearms the living servants as three bowmen', async () => {
                await loadout(['BOWMAN', 'BOWMAN', 'BOWMAN'])
                await actor.bot.waitForTicks(10)
                const rearmed = (await snapshot()).tragoul.servants
                context.expect(rearmed.length > 0 && rearmed.every(servant => armed(servant, 'BOWMAN')), 'Every living servant holds a bow and no shield',
                    { servants: rearmed })
                evidence.trials.push({ roles: ['BOWMAN', 'BOWMAN', 'BOWMAN'], rearmed })
            })
        } finally {
            for (const player of [actor, opponent]) {
                player.bot.clearControlStates()
                player.bot.deactivateItem()
            }
            if (setup && !context.signal.aborted) await context.command('/adaptqa cleanup', /^ADAPT_QA CLEANUP$/, 15000)
            for (const stop of stops) stop()
        }
    },
}
