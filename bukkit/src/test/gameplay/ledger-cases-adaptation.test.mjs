import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import test from 'node:test'
import { behaviorCases, behaviorSources, runActivePhase, matchesRig } from './all-adaptations.mjs'
import { feedbackOverrides } from './adaptation-feedback-overrides.mjs'
import { caseFiles, checkMonotonic, controlComparison, effectSize, kinds, resultDifferences, measurementQuantity, prove, quantityReason, selectLevels } from './ledger-cases-adaptation.mjs'

const matrix = JSON.parse(readFileSync(new URL('./adaptation-matrix.json', import.meta.url), 'utf8')).adaptations

test('kinds covers adaptation entries only', () => {
  assert.deepEqual(kinds, ['adaptation'])
})

test('selectLevels picks 1, a middle level and max', () => {
  assert.deepEqual(selectLevels(1), { levels: [1], mid: null })
  assert.deepEqual(selectLevels(2), { levels: [1, 2], mid: null })
  assert.deepEqual(selectLevels(3), { levels: [1, 2, 3], mid: 2 })
  assert.deepEqual(selectLevels(4), { levels: [1, 2, 4], mid: 2 })
  assert.deepEqual(selectLevels(5), { levels: [1, 3, 5], mid: 3 })
  assert.deepEqual(selectLevels(10), { levels: [1, 5, 10], mid: 5 })
})

test('selectLevels keeps mid strictly between 1 and max for every max level', () => {
  for (let max = 3; max <= 40; max++) {
    const { mid } = selectLevels(max)
    assert.ok(mid > 1 && mid < max, `max ${max} mid ${mid}`)
  }
})

test('selectLevels rejects invalid max levels', () => {
  assert.throws(() => selectLevels(0))
  assert.throws(() => selectLevels(2.5))
  assert.throws(() => selectLevels(undefined))
})

test('checkMonotonic accepts control < L1 <= mid <= max', () => {
  assert.equal(checkMonotonic([{ level: 0, value: 0 }, { level: 1, value: 1 }, { level: 3, value: 1 }, { level: 5, value: 2.5 }]).ok, true)
})

test('checkMonotonic rejects a learned level equal to the control', () => {
  const result = checkMonotonic([{ level: 0, value: 1 }, { level: 1, value: 1 }, { level: 3, value: 2 }])
  assert.equal(result.ok, false)
  assert.match(result.violations[0], /level 1 .* not above level 0/)
})

test('checkMonotonic rejects a decreasing learned sequence and sorts by level', () => {
  const result = checkMonotonic([{ level: 5, value: 1 }, { level: 0, value: 0 }, { level: 3, value: 2 }, { level: 1, value: 1 }])
  assert.equal(result.ok, false)
  assert.match(result.violations[0], /level 5 .* below level 3/)
})

test('checkMonotonic rejects missing measurements', () => {
  assert.equal(checkMonotonic([{ level: 0, value: 0 }, { level: 1, value: null }]).ok, false)
  assert.equal(checkMonotonic([{ level: 0, value: 0 }, { level: 1, value: NaN }]).ok, false)
})

test('checkMonotonic tolerates floating point noise between learned levels', () => {
  assert.equal(checkMonotonic([{ level: 0, value: 0 }, { level: 1, value: 0.3 }, { level: 2, value: 0.1 + 0.2 }]).ok, true)
})

test('effectSize reads attribute deltas with direction', () => {
  const baseline = { attributes: { a: 1 } }
  assert.deepEqual(effectSize({ attribute: 'a' }, { baseline, snapshot: { attributes: { a: 1.5 } } }), { value: 0.5, kind: 'attribute', field: 'a' })
  assert.deepEqual(effectSize({ attribute: 'a', direction: 'decrease' }, { baseline, snapshot: { attributes: { a: 0.75 } } }), { value: 0.25, kind: 'attribute', field: 'a' })
})

test('effectSize reads effect amplifier, zero when absent', () => {
  const snapshot = { effects: [{ type: 'minecraft:speed', amplifier: 2 }] }
  assert.deepEqual(effectSize({ effect: 'minecraft:speed' }, { snapshot }), { value: 3, kind: 'effect', field: 'minecraft:speed' })
  assert.deepEqual(effectSize({ effect: 'minecraft:haste' }, { snapshot }), { value: 0, kind: 'effect', field: 'minecraft:haste' })
})

test('effectSize uses numeric verify measurements and a quantity hook, else null', () => {
  assert.deepEqual(effectSize({}, { measurements: { unlearned: 2, active: 5 } }), { value: 3, kind: 'measurement', field: '$' })
  assert.deepEqual(effectSize({ quantity: ({ active }) => active.n }, { activeResult: { n: 7 } }), { value: 7, kind: 'hook', field: null })
  assert.equal(effectSize({}, { measurements: { unlearned: { a: 1, b: 2 }, active: { a: 1, b: 2 } } }), null)
  assert.match(quantityReason({}, { unlearned: { a: 1, b: 2 }, active: { a: 1, b: 2 } }), /no candidate field differs.*a, b/)
  assert.match(quantityReason({}, { unlearned: { s: 'x' }, active: { s: 'y' } }), /no numeric pair/)
  assert.equal(quantityReason({ attribute: 'a' }, undefined), null)
})

test('caseFiles names this module, the suite, the matrix and the handler library', () => {
  const dir = 'bukkit/src/test/gameplay'
  assert.deepEqual(caseFiles({ id: 'adapt:agility/air_dash' }), [
    `${dir}/ledger-cases-adaptation.mjs`, `${dir}/all-adaptations.mjs`, `${dir}/adaptation-feedback-overrides.mjs`, `${dir}/adaptation-matrix.json`, `${dir}/${behaviorSources.get('adapt:agility/air_dash')}`])
  assert.match(caseFiles({ id: 'adapt:agility/air_dash' })[4], /adaptation-movement-actions\.mjs$/)
  assert.match(caseFiles({ id: 'adapt:agility/super_jump' })[4], /adaptation-actions\.mjs$/)
  assert.match(caseFiles({ id: 'adapt:discovery/sixth_sense' })[4], /adaptation-discovery-actions\.mjs$/)
})

test('caseFiles for an id without a handler lists only the shared files', () => {
  assert.equal(caseFiles({ id: 'adapt:nope/none' }).length, 4)
})

test('every matrix adaptation has a registered handler and a source library', () => {
  for (const { name } of matrix) {
    assert.ok(behaviorCases.has(name), `${name} has a behavior case`)
    assert.ok(behaviorSources.has(name), `${name} has a source library`)
  }
})

test('prove fails with "no activation case" for an id without a handler, without touching the server', async () => {
  const result = await prove({ id: 'adapt:nope/none', kind: 'adaptation' }, {})
  assert.equal(result.status, 'fail')
  assert.equal(result.evidence.reason, 'no activation case')
})

test('measurementQuantity reads the damage field of {target,before,after,damage} measurements', () => {
  const unlearned = { target: 'a', before: { health: 20 }, after: { health: 16 }, damage: 4 }
  const active = { target: 'a', before: { health: 20 }, after: { health: 13 }, damage: 7 }
  assert.deepEqual(measurementQuantity({ unlearned, active }), { value: 3, field: 'damage' })
  assert.deepEqual(measurementQuantity({ unlearned, active }, 'damage'), { value: 3, field: 'damage' })
})

test('measurementQuantity falls back to the before/after health change', () => {
  const unlearned = { before: { health: 20 }, after: { health: 18 }, note: 'x' }
  const active = { before: { health: 20 }, after: { health: 14 }, note: 'y' }
  assert.deepEqual(measurementQuantity({ unlearned, active }), { value: 4, field: 'after.health' })
  assert.deepEqual(measurementQuantity({ unlearned, active }, 'Δbefore>after.health'), { value: 4, field: 'Δbefore>after.health' })
})

test('measurementQuantity uses the only shared numeric field and names ambiguity otherwise', () => {
  assert.deepEqual(measurementQuantity({ unlearned: { amt: 1, tag: 's' }, active: { amt: 4, tag: 't' } }), { value: 3, field: 'amt' })
  assert.match(measurementQuantity({ unlearned: { amt: 1, bmt: 1 }, active: { amt: 1, bmt: 1 } }).reason, /no candidate field differs/)
  assert.match(measurementQuantity(undefined).reason, /no numeric pair/)
})

function stubSession() {
  const calls = []
  const bot = { clearControlStates() {}, waitForTicks: async () => {} }
  const context = { expect() {}, waitUntil: async () => {}, signal: undefined }
  const snap = { attributes: {}, effects: [] }
  return {
    calls,
    session: {
      context, actor: { bot }, opponent: { bot }, sounds: [], particles: [], displays: [], rigPositions: () => [],
      snapshot: async () => snap, equip: async () => {}, stage: async () => {}, learnPrerequisites: async () => {},
      learn: async (name, level, preserve = false) => { calls.push({ name, level, preserve }) },
    },
  }
}
const stubCase = { stage: 'x', trigger: async () => ({ n: 1 }), verify: async () => ({ assertions: ['ok'], measurements: { unlearned: 0, active: 1 } }) }
const stubSpecification = { sounds: [], particles: [], feedbackPresets: [] }
const stubControl = { unlearnedResult: {}, unlearned: { attributes: {}, effects: [] } }

test('runActivePhase replaces learned state and unlearns afterwards by default', async () => {
  const { session, calls } = stubSession()
  await runActivePhase(session, 'adapt:a/b', 3, stubCase, stubSpecification, stubControl, { lenient: true })
  assert.deepEqual(calls, [{ name: 'adapt:a/b', level: 3, preserve: false }, { name: 'adapt:a/b', level: 0, preserve: false }])
})

test('runActivePhase with preserve adds to the caller learned set', async () => {
  const { session, calls } = stubSession()
  await runActivePhase(session, 'adapt:a/b', 3, stubCase, stubSpecification, stubControl, { lenient: true, preserve: true })
  assert.deepEqual(calls.map(call => call.preserve), [true, true])
})

test('runActivePhase with keepLearned leaves the adaptation learned', async () => {
  const { session, calls } = stubSession()
  await runActivePhase(session, 'adapt:a/b', 3, stubCase, stubSpecification, stubControl, { lenient: true, keepLearned: true })
  assert.deepEqual(calls, [{ name: 'adapt:a/b', level: 3, preserve: false }])
})

test('measurementQuantity skips a health change that does not differ and picks the attribute that does', () => {
  const unlearned = { before: { health: 20, attributes: { 'minecraft:attack_speed': 1.6 } }, after: { health: 20, attributes: { 'minecraft:attack_speed': 1.6 } } }
  const active = { before: { health: 20, attributes: { 'minecraft:attack_speed': 1.6 } }, after: { health: 20, attributes: { 'minecraft:attack_speed': 1.92 } } }
  const pick = measurementQuantity({ unlearned, active })
  assert.equal(pick.field, 'after.attributes.minecraft:attack_speed')
  assert.ok(Math.abs(pick.value - 0.32) < 1e-9)
  const lower = { ...active, after: { health: 20, attributes: { 'minecraft:attack_speed': 1.76 } } }
  assert.ok(Math.abs(measurementQuantity({ unlearned, active: lower }, pick.field).value - 0.16) < 1e-9)
  assert.ok(Math.abs(measurementQuantity({ unlearned, active }, 'Δbefore>after.attributes.minecraft:attack_speed').value - 0.32) < 1e-9)
})

test('measurementQuantity reads nested target health changes and ignores position and tick leaves', () => {
  const unlearned = { after: { health: 20, tick: 5, location: { x: 1 }, guard: { targets: { secondary: { health: 20 } } } }, before: { health: 20, food: 20 } }
  const active = { after: { health: 20, tick: 99, location: { x: 8 }, guard: { targets: { secondary: { health: 16 } } } }, before: { health: 20, food: 20 } }
  assert.deepEqual(measurementQuantity({ unlearned, active }), { value: 4, field: 'after.guard.targets.secondary.health' })
})

test('measurementQuantity reads the later-minus-after bleed loss', () => {
  const unlearned = { after: { health: 16 }, later: { health: 16 } }
  const active = { after: { health: 16 }, later: { health: 14 } }
  const pick = measurementQuantity({ unlearned, active })
  assert.equal(pick.value, 2)
  assert.match(pick.field, /health/)
})

test('measurementQuantity prefers a differing damage field over a differing health change', () => {
  const unlearned = { damage: 4, before: { health: 20 }, after: { health: 16 } }
  const active = { damage: 7, before: { health: 20 }, after: { health: 13 } }
  assert.equal(measurementQuantity({ unlearned, active }).field, 'damage')
})

test('matchesRig accepts display entities near an actor and rejects distant or non-display ones', () => {
  const positions = [{ x: 0, y: 0, z: 0 }]
  assert.equal(matchesRig({ name: 'block_display', position: { x: 3, y: 1, z: 0 } }, { rig: {} }, positions), true)
  assert.equal(matchesRig({ name: 'block_display', position: { x: 30, y: 1, z: 0 } }, { rig: {} }, positions), false)
  assert.equal(matchesRig({ name: 'item_display', position: { x: 3, y: 1, z: 0 } }, { rig: { kinds: ['block_display'] } }, positions), false)
  assert.equal(matchesRig({ name: 'cow', position: { x: 1, y: 0, z: 0 } }, { rig: {} }, positions), false)
})

test('rig overrides name only registered adaptations and every one declares a rig', () => {
  for (const [name] of feedbackOverrides) {
    assert.ok(behaviorCases.has(name), name)
    assert.deepEqual(behaviorCases.get(name).rig, feedbackOverrides.get(name).rig)
  }
})

const run = (observed, control = {}) => ({ level: 3, observed, control: { executed: true, setupOk: true, quantity: null, unlearnedResult: null, ...control } })

test('controlComparison compares attribute, effect and hook quantities against the unlearned control', () => {
  const attribute = controlComparison(run({ kind: 'attribute', field: 'movement_speed', quantity: 0.02 }, { quantity: 0 }))
  assert.deepEqual([attribute.ran, attribute.setupOk, attribute.differs, attribute.measure, attribute.positive, attribute.negative],
    [true, true, true, 'attribute movement_speed', 0.02, 0])
  assert.equal(controlComparison(run({ kind: 'hook', quantity: 0 }, { quantity: 0 })).differs, false)
  assert.equal(controlComparison(run({ kind: 'effect', quantity: 1 }, { quantity: null })).differs, false)
})

test('controlComparison reads both sides of a measurement field', () => {
  const measurements = { unlearned: { damage: 4 }, active: { damage: 7 } }
  const result = controlComparison(run({ kind: 'measurement', field: 'damage', quantity: 3, measurements }))
  assert.equal(result.differs, true)
  assert.deepEqual([result.measure, result.negative, result.positive], ['measurement damage', 4, 7])
  const delta = controlComparison(run({ kind: 'measurement', field: 'Δbefore>after.health', quantity: 2,
    measurements: { unlearned: { before: { health: 20 }, after: { health: 19 } }, active: { before: { health: 20 }, after: { health: 17 } } } }))
  assert.deepEqual([delta.negative, delta.positive], [-1, -3])
})

test('controlComparison falls back to differing result leaves and refuses identical results', () => {
  const blocks = controlComparison(run({ kind: null, quantity: null, measurements: { unlearned: { after: ['air', 'oak_log'] }, active: { after: ['air', 'air'] } } }))
  assert.equal(blocks.differs, true)
  assert.equal(blocks.negative['after.1'], 'oak_log')
  const aliased = controlComparison(run({ kind: null, quantity: null, measurements: { control: { powered: true }, learned: { powered: false } } }))
  assert.equal(aliased.differs, true)
  const parsed = controlComparison(run({ kind: null, quantity: null, measurements: { unlearned: '{"tick":1,"stone":3}', active: '{"tick":9,"stone":4}' } }))
  assert.deepEqual(parsed.positive, { stone: 4 })
  assert.equal(parsed.measure, 'result stone')
  const same = controlComparison(run({ kind: null, quantity: null, result: { ok: true, tick: 5 } }, { unlearnedResult: { ok: true, tick: 2 } }))
  assert.equal(same.differs, false)
})

test('controlComparison reports ran false for a control that was not executed in this case', () => {
  const stale = run({ kind: 'attribute', quantity: 1 }, { quantity: 0, executed: undefined })
  assert.equal(controlComparison(stale).ran, false)
  assert.equal(controlComparison(stale).differs, false)
})

test('controlComparison never lets a failed control setup or a failed trigger count as a difference', () => {
  const brokenSetup = controlComparison(run({ kind: 'attribute', quantity: 1 }, { quantity: 0, setupOk: false }))
  assert.deepEqual([brokenSetup.setupOk, brokenSetup.differs], [false, false])
  const failedTrigger = controlComparison(run({ kind: null, quantity: null, result: { pulled: 3 } }, { unlearnedResult: { attemptFailed: 'arena missing' } }))
  assert.deepEqual([failedTrigger.differs, failedTrigger.negative], [false, null])
  const failedLearned = controlComparison(run({ kind: null, quantity: null, result: { error: 'timeout' } }, { unlearnedResult: { pulled: 0 } }))
  assert.deepEqual([failedLearned.setupOk, failedLearned.differs], [false, false])
  const missing = controlComparison(run({ kind: 'hook', quantity: 2 }, { quantity: undefined }))
  assert.deepEqual([missing.negative, missing.differs], [null, false])
})

test('resultDifferences reports array length changes and ignores id and position leaves', () => {
  assert.deepEqual(resultDifferences({ arrows: [1] }, { arrows: [2, 3] }), [{ path: 'arrows.length', negative: 1, positive: 2 }])
  assert.deepEqual(resultDifferences({ id: 1, x: 2, entityId: 3 }, { id: 9, x: 8, entityId: 7 }), [])
})
