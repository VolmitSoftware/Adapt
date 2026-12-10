import { deepEqual, equal } from 'node:assert/strict'
import { test } from 'node:test'
import { bombSummary, bombTraceComplete, cadenceSummary, drawSummary } from './clock-probe.mjs'

const tick = 50_000_000

test('cadence retains the global and owner intervals and identifies late callbacks', () => {
    const trace = {
        retirementTick: 6,
        callbacks: [{
            mode: 'owner',
            intervalMs: 97,
            samples: [
                [tick, 2, 0, 34, true, 'region'],
                [3 * tick, 4, 100, 36, true, 'region'],
                [6 * tick, 7, 200, -1, false, 'global'],
            ],
        }],
    }
    const [row] = cadenceSummary(trace)
    deepEqual(row.globalTickIntervals, [2, 3])
    deepEqual(row.ownerTickIntervals, [2, -37])
    equal(row.minMs, 100)
    equal(row.maxMs, 150)
    equal(row.wrongOwner, 1)
    equal(row.callbacksAfterRetirement, 1)
})

test('draw measures expiry during a held draw and gives an unlearned draw zero slow-fall duration', () => {
    const trace = [
        [0, false, 0, 0, 80],
        [tick, true, 0, 0, 80],
        [2 * tick, true, 4, 0, 79],
        [3 * tick, true, 0, 0, 78],
    ]
    deepEqual(drawSummary(trace), { activation: 1, effectTicks: 1, durationMs: 50, continuedDrawing: true, movedDown: 2 })
    equal(drawSummary(trace.map(sample => sample.map((value, index) => index === 2 ? 0 : value))).durationMs, 0)
})

test('bomb keeps freeze and release evidence separate from the injected velocity', () => {
    const trace = [
        [0, true, true, 0, 1, 2, 0, 0, 0, 0],
        [tick, false, false, 0, 1, 2, 0, 0, 0, 0.75],
        [2 * tick, false, false, 0, 1, 2, 0, 0, 0, 0],
        [3 * tick, true, true, 0, 1, 2, 0.75, 0, 0, 0],
        [4 * tick, true, true, 0.6, 1, 2, 0.6, 0, 0, 0],
    ]
    const summary = bombSummary(trace)
    deepEqual(summary.applied, [{ tick: 1, x: 0.75 }])
    deepEqual(summary.firstReleasedVelocity, [0.75, 0, 0])
    equal(summary.firstUnlockedXStep, 0.6)
    equal(summary.durationMs, 100)
    equal(bombSummary(trace.slice(0, 1)).firstReleasedVelocity, null)
})

test('a lost target only completes a learned trial after the entire release window was sampled', () => {
    const error = 'Time Bomb target left the sampling region or was removed'
    const summary = { released: 61, releaseWindow: new Array(6) }
    equal(bombTraceComplete({ done: true, error }, true, summary), true)
    equal(bombTraceComplete({ done: true, error }, false, summary), false)
    equal(bombTraceComplete({ done: true, error }, true, { ...summary, releaseWindow: new Array(5) }), false)
    equal(bombTraceComplete({ done: true, error: 'Other error' }, true, summary), false)
})
