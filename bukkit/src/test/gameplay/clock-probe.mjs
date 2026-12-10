import { randomBytes } from 'node:crypto'
import { fixtureJson } from './fixture-json.mjs'
import { createQa } from './ledger-qa.mjs'
import { drainClicks, vanillaClicks } from './vanilla-clicks.mjs'

const AIR_DRAW = 'adapt:mutated/ranged/adapt/agility/first'
const TIME_BOMB = 'adapt:chronos/time_bomb'

const milliseconds = nanos => nanos / 1_000_000
const gaps = (samples, index) => samples.slice(1).map((sample, i) => sample[index] - samples[i][index])

export function cadenceSummary(trace) {
    return trace.callbacks.map(({ mode, intervalMs, samples }) => {
        const spacings = gaps(samples, 0).map(milliseconds).sort((a, b) => a - b)
        return {
            mode,
            intervalMs,
            count: samples.length,
            minMs: spacings[0],
            medianMs: spacings[Math.floor(spacings.length / 2)],
            maxMs: spacings.at(-1),
            globalTickIntervals: gaps(samples, 1),
            ownerTickIntervals: mode === 'owner' ? gaps(samples, 3) : [],
            wrongOwner: samples.filter(sample => !sample[4]).length,
            callbacksAfterRetirement: samples.filter(sample => sample[1] > trace.retirementTick).length,
            threads: [...new Set(samples.map(sample => sample[5]))],
        }
    })
}

export function drawSummary(samples) {
    const activation = samples.findIndex(sample => sample[1])
    const effect = samples.filter(sample => sample[2] > 0)
    const final = effect.at(-1)
    return {
        activation,
        effectTicks: effect.length,
        durationMs: final && activation >= 0 ? milliseconds(final[0] - samples[activation][0]) : 0,
        continuedDrawing: final !== undefined && samples.slice(samples.indexOf(final) + 1).some(sample => sample[1] && sample[2] === 0),
        movedDown: activation >= 0 ? samples[activation][4] - samples.at(-1)[4] : 0,
    }
}

export function bombSummary(samples) {
    const frozen = samples.findIndex(sample => !sample[1] && !sample[2])
    const released = frozen < 0 ? -1 : samples.findIndex((sample, index) => index > frozen && sample[1] && sample[2])
    const applied = samples.flatMap((sample, tick) => sample[9] === 0 ? [] : [{ tick, x: sample[9] }])
    const unlock = released < 0 ? null : samples[released]
    return {
        frozen,
        released,
        applied,
        durationMs: unlock ? milliseconds(unlock[0] - samples[frozen][0]) : null,
        firstReleasedVelocity: unlock?.slice(6, 9) ?? null,
        releaseWindow: unlock ? samples.slice(Math.max(0, released - 1), released + 5) : [],
        firstUnlockedXStep: unlock ? (samples[released + 1]?.[3] ?? unlock[3]) - unlock[3] : null,
    }
}

export function bombTraceComplete(trace, learned, summary) {
    if (!trace.done) return false
    if (!trace.error) return true
    return learned && summary.released >= 0 && summary.releaseWindow.length === 6
        && trace.error === 'Time Bomb target left the sampling region or was removed'
}

export default {
    name: 'adapt-clock-probe',
    description: 'Measure live ticker callbacks, Air Draw expiry and Time Bomb release.',
    async run(context) {
        const phase = context.options?.command ?? 'all'
        const bombTrials = {
            all: [[false, 'SINGLE'], [true, 'SINGLE'], [true, 'SERIES'], [true, 'CAP']],
            'bomb-series': [[true, 'SERIES']],
            'bomb-cap': [[true, 'CAP']],
        }
        context.expect(['cadence', 'draw', 'bomb', ...Object.keys(bombTrials)].includes(phase), 'Known clock probe phase', { phase })
        const evidence = context.report.clockProbe = { phase }
        const qa = createQa(context)
        const probe = async (...parts) => {
            const token = 'c' + randomBytes(4).toString('hex')
            return fixtureJson(context, ['/adaptqa clock-probe', ...parts, token].join(' '), 'CLOCK ' + token, 12_000)
        }
        const setup = (result, label) => context.expect(result.ok === true, label, result)
        const complete = trace => context.expect(trace.done && !trace.error, 'Probe sampling completed', { done: trace.done, error: trace.error })
        async function actor() {
            const connected = await context.connectActor('AQAc' + randomBytes(4).toString('hex'))
            vanillaClicks(connected.bot)
            setup(await qa.reset(connected), 'Reset probe player')
            return connected
        }

        try {
            if (phase === 'all' || phase === 'cadence') {
                const owner = await actor()
                context.expect((await probe('cadence', owner.bot.username)).started, 'Cadence measurement started')
                await owner.bot.waitForTicks(230)
                const trace = await probe('report')
                evidence.cadence = { trace, summary: cadenceSummary(trace) }
                complete(trace)
                context.expect(trace.referenceNanos.length === 208 && trace.callbacks.length === 8, 'Every interval has a global and owner sample')
                for (const row of evidence.cadence.summary) {
                    context.expect(row.count > 10 && row.wrongOwner === 0 && row.callbacksAfterRetirement === 0,
                        'Cadence reached the correct owner and stopped on retirement', row)
                }
            }

            if (phase === 'all' || phase === 'draw') {
                evidence.airDraw = []
                for (const level of [0, 1]) {
                    const archer = await actor()
                    const bot = archer.bot
                    if (level) {
                        setup(await qa.skill(archer, 'ranged', 30), 'Set Ranged level')
                        setup(await qa.skill(archer, 'agility', 30), 'Set Agility level')
                        setup(await qa.mutate(archer, 'ranged', 'agility'), 'Prepare Air Draw mutation')
                        const learned = await qa.learn(archer, AIR_DRAW, level)
                        context.expect(learned.ok && learned.level === level, 'Set and verify Air Draw level', learned)
                    }
                    setup(await qa.give(archer, 'minecraft:bow', 1), 'Give the draw bow')
                    setup(await qa.give(archer, 'minecraft:arrow', 8), 'Give draw arrows')
                    await context.waitUntil(() => bot.inventory.items().some(item => item.name === 'bow'), { label: 'Draw bow received' })
                    await bot.equip(bot.inventory.items().find(item => item.name === 'bow'), 'hand')
                    const { x, y, z } = (await qa.probe(archer)).location
                    context.expect((await probe('draw', bot.username)).started, 'Draw measurement started')
                    await bot.waitForTicks(4)
                    setup(await qa.place(archer, x, y + 85, z), 'Place archer above the landing block')
                    await bot.look(0, 0, true)
                    bot.activateItem()
                    await bot.waitForTicks(145)
                    bot.deactivateItem()
                    const trace = await probe('report')
                    const summary = drawSummary(trace.samples)
                    evidence.airDraw.push({ level, trace, summary, clicks: drainClicks() })
                    complete(trace)
                    context.expect(summary.activation >= 0 && summary.movedDown > 0, 'Verified the bow was active during a real fall', summary)
                    context.expect(level ? summary.effectTicks > 0 && summary.continuedDrawing : summary.effectTicks === 0,
                        'Learned draw applies slow fall and it expires while draw remains held', summary)
                }
            }

            const trials = bombTrials[phase === 'bomb' ? 'all' : phase]
            if (trials) {
                evidence.timeBomb = []
                for (const [learned, impulses] of trials) {
                    const thrower = await actor()
                    const bot = thrower.bot
                    if (learned) {
                        setup(await qa.skill(thrower, 'chronos', 30), 'Set Chronos level')
                        const level = await qa.learn(thrower, TIME_BOMB, 1)
                        context.expect(level.ok && level.level === 1, 'Set and verify Time Bomb level', level)
                    }
                    context.expect((await probe('bomb', bot.username, impulses, learned ? 'learned' : 'control')).started, 'Time Bomb measurement started')
                    await context.waitUntil(() => bot.inventory.items().some(stack => stack.name === 'lingering_potion'), { label: 'Time Bomb item received' })
                    await bot.equip(bot.inventory.items().find(stack => stack.name === 'lingering_potion'), 'hand')
                    const nearbyTarget = () => bot.nearestEntity(entity => entity.name === 'cow' && entity.position.distanceTo(bot.entity.position) < 5)
                    await context.waitUntil(nearbyTarget, { label: 'Time Bomb target became visible' })
                    const target = nearbyTarget()
                    await bot.lookAt(target.position.offset(0, 0.2, 0), true)
                    bot.setControlState('sneak', true)
                    await bot.waitForTicks(3)
                    bot.activateItem()
                    bot.deactivateItem()
                    bot.setControlState('sneak', false)
                    await bot.waitForTicks(180)
                    const trace = await probe('report')
                    const summary = bombSummary(trace.samples)
                    evidence.timeBomb.push({ learned, impulses, trace, summary, clicks: drainClicks() })
                    context.expect(bombTraceComplete(trace, learned, summary), 'Probe sampling completed through the release window',
                        { done: trace.done, error: trace.error, releaseSamples: summary.releaseWindow.length })
                    context.expect(summary.applied.length === (impulses === 'SINGLE' ? 1 : 8), 'All scheduled impulses were applied', summary)
                    context.expect(learned ? summary.released > summary.frozen && summary.frozen >= 0 : summary.frozen < 0,
                        'Learned Time Bomb freezes the target and it thaws without intervention', summary)
                }
            }
        } finally {
            evidence.setup = qa.transcript
        }
    },
}
