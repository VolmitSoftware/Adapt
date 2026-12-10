import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import test from 'node:test'
import { fileURLToPath } from 'node:url'
import { lookupScenario } from './ledger-beats.mjs'
import { NO_DIFFERENCE_REASON } from './ledger-plan.mjs'
import { enforceControl } from './ledger-run.mjs'
import {
  MASTERWORK_REFUSALS, MUTATE_REFUSALS, REQUIRED_LEVEL, UPGRADE_TOOLS, abilityLearnId, abilityVerdict, absenceProof, controlEvidence, caseFiles, classify,
  effectAsserts, fuelItem, heldLevel, kinds, observedValue, pairControl, prove, refusedFor, runSetupOk, scalingVerdict, timeoutMs, whetstoneGrind, withoutFuel,
} from './ledger-cases-mutation.mjs'

const PROJECT = fileURLToPath(new URL('../../../..', import.meta.url))
const LEDGER = JSON.parse(readFileSync(join(PROJECT, 'build/proof/ledger.json'), 'utf8'))
const ENTRIES = LEDGER.filter(entry => kinds.includes(entry.kind))
const LEDGER_MAP = new Map(LEDGER.map(entry => [entry.id, entry]))

test('kinds are mutation and mutation-upgrade', () => {
  assert.deepEqual(kinds, ['mutation', 'mutation-upgrade'])
})

test('classify recognises every mutation ledger id', () => {
  const counts = {}
  for (const entry of ENTRIES) counts[classify(entry).type] = (counts[classify(entry).type] ?? 0) + 1
  assert.deepEqual(counts, { pair: 552, ability: 1656, upgrade: 72, overcharge: 4 })
  assert.equal(abilityLearnId('adapt:mutated/a/adapt/b/signature/first'), 'adapt:mutated/a/adapt/b/first')
})

test('caseFiles name the module, the beat executor and the scenario file', () => {
  const ability = LEDGER_MAP.get('adapt:mutated/agility/adapt/architect/signature/first')
  assert.deepEqual(caseFiles(ability), ['bukkit/src/test/gameplay/ledger-cases-mutation.mjs', 'bukkit/src/test/gameplay/ledger-beats.mjs',
    'bukkit/src/test/gameplay/ledger-observe.mjs', 'bukkit/src/test/demo/scenarios/abilities/agility.json'])
  assert.ok(caseFiles(LEDGER_MAP.get('adapt:mutated/golemancy/adapt/pickaxe/signature/first')).includes('bukkit/src/test/client/ui/proof_mutation_inputs.py'))
  assert.deepEqual(caseFiles(LEDGER_MAP.get('adapt:agility/upgrade/slipstream')).at(-1), 'bukkit/src/test/demo/scenarios/upgrades/agility.json')
  assert.equal(caseFiles(LEDGER_MAP.get('adapt:mutated/agility/adapt/architect')).length, 3)
})

test('timeoutMs budgets every scenario run of a case at half speed plus setup', () => {
  assert.equal(timeoutMs(LEDGER_MAP.get('adapt:mutated/agility/adapt/architect')), 240000)
  const entry = LEDGER_MAP.get('adapt:mutated/agility/adapt/architect/signature/first')
  const ticks = lookupScenario(PROJECT, entry).scenario.maxTicks + 63
  assert.equal(timeoutMs(entry), 2 * (60000 + ticks * 100))
  assert.ok(timeoutMs(LEDGER_MAP.get('adapt:swords/upgrade/witherblade')) > 120000)
})

test('scenario coverage: every ability, upgrade and overcharge has a scenario', () => {
  const missing = ENTRIES.filter(entry => ['ability', 'upgrade', 'overcharge'].includes(classify(entry).type) && lookupScenario(PROJECT, entry).missing)
  assert.deepEqual(missing.map(entry => entry.id), [])
})

test('every upgrade tool belongs to an upgrade in the ledger', () => {
  for (const id of Object.keys(UPGRADE_TOOLS)) assert.ok(LEDGER_MAP.get(id)?.kind === 'mutation-upgrade', id)
})

const run = (status, asserts, reason) => ({ status, reason, asserts, marks: {}, ticks: 0 })
const fired = ok => ({ probe: 'fired', ok })
const effect = ok => ({ probe: 'command', ok, text: 'effect', detail: ok ? 'matched' : 'no match' })

test('an ability passes only when its effect holds with it and not without it', () => {
  assert.equal(abilityVerdict(run('pass', [fired(true), effect(true)]), run('fail', [fired(false), effect(false)])).status, 'pass')
  assert.equal(abilityVerdict(run('pass', [fired(true), effect(true)]), run('pass', [fired(false), effect(true)])).status, 'fail')
  assert.equal(abilityVerdict(run('pass', [fired(true)]), run('fail', [fired(false)])).status, 'fail')
  assert.match(abilityVerdict(run('pass', [fired(true)]), run('fail', [])).reason, /only the fired stamp/)
  assert.equal(abilityVerdict(run('fail', [fired(true), effect(false)]), run('blocked', [], 'not run')).status, 'fail')
  assert.equal(abilityVerdict(run('blocked', [], 'needs real client'), run('blocked', [], 'not run')).status, 'blocked')
  assert.equal(abilityVerdict(run('pass', [effect(true), effect(true)]), run('fail', [effect(true), effect(false)])).status, 'pass')
  assert.equal(abilityVerdict(run('pass', [effect(true)]), run('fail', [], 'maxTicks 200 exceeded')).status, 'fail')
})

test('an ability with a control predicate requires positive fall damage in the control reading', () => {
  const learned = run('pass', [fired(true), effect(true)])
  const assertions = [{}, { text: 'a damaging fall', controlMatch: '"fallDamage":[1-9]\\d*' }]
  const control = damage => run('fail', [fired(false), { ...effect(false), after: `{"fallDamage":${damage}}` }])
  assert.equal(abilityVerdict(learned, control(10), assertions).status, 'pass')
  assert.match(abilityVerdict(learned, control(0), assertions).reason, /control did not establish: a damaging fall/)
  assert.match(abilityVerdict(learned, run('fail', [fired(false)]), assertions).reason, /control did not establish/)
})

test('the control evidence compares one observed measure with and without the feature', () => {
  const dash = (ok, value) => ({ probe: 'snapshot', op: 'delta>', ok, text: 'dash', detail: '', after: '1', measured: { value, direction: 1 } })
  const evidence = controlEvidence(run('pass', [fired(true), dash(true, -10.06)]), run('fail', [fired(false), dash(false, -13.7)]))
  assert.deepEqual(evidence, { ran: true, setupOk: true, measure: 'dash', positive: -10.06, negative: -13.7, differs: true, controlReason: null,
    effects: [{ text: 'dash', withAbility: { ok: true, value: -10.06 }, control: { ok: false, value: -13.7 } }] })
  const matched = ok => ({ probe: 'command', op: 'match', ok, text: 'bleeds', after: ok ? 'Bleeding' : 'none' })
  const same = controlEvidence(run('pass', [matched(true)]), run('pass', [matched(true)]))
  assert.deepEqual([same.setupOk, same.measure, same.positive, same.negative, same.differs], [true, 'bleeds', true, true, false])
  const skipped = controlEvidence(run('pass', [matched(true)]), run('blocked', [], 'not run'))
  assert.deepEqual([skipped.ran, skipped.setupOk, skipped.negative, skipped.differs], [false, false, null, false])
})

test('a control that failed at setup or read nothing never differs', () => {
  const matched = ok => ({ probe: 'command', op: 'match', ok, text: 'bleeds', after: ok ? 'Bleeding' : 'none' })
  const refused = controlEvidence(run('pass', [matched(true)]), run('fail', [], 'setup command refused'))
  assert.deepEqual([refused.setupOk, refused.differs], [false, false])
  const stalled = controlEvidence(run('pass', [matched(true)]), { ...run('fail', [matched(false)], 'client physics stalled for 5s'), status: 'fail' })
  assert.deepEqual([stalled.setupOk, stalled.differs], [false, false])
  const aborted = controlEvidence(run('pass', [matched(true)]), run('fail', [matched(false)], 'maxTicks 200 exceeded'))
  assert.deepEqual([aborted.setupOk, aborted.differs], [false, false])
  const missing = { probe: 'command', op: 'after>', ok: false, text: 'bleeds', after: 'missing', measured: null }
  const unread = controlEvidence(run('pass', [{ ...missing, ok: true, after: '3', measured: { value: 3, direction: 1 } }]), run('fail', [missing]))
  assert.deepEqual([unread.setupOk, unread.measure, unread.positive, unread.negative, unread.differs], [true, null, null, null, false])
  const waited = controlEvidence(run('pass', [matched(true)]), run('fail', [matched(false)], 'waitFor block.brewing_stand.brew timed out after 80 ticks'))
  assert.deepEqual([waited.setupOk, waited.positive, waited.negative, waited.differs], [true, true, false, true])
})

test('observedValue reads numbers, presence and the after value, never a missing read', () => {
  assert.equal(observedValue({ op: 'exists', ok: false, after: 'missing' }), false)
  assert.equal(observedValue({ op: 'delta>', measured: { value: 4 }, after: '9' }), 4)
  assert.equal(observedValue({ op: 'after==', after: 'stone' }), 'stone')
  assert.equal(observedValue({ probe: 'command', op: 'after==', after: 'missing' }), undefined)
  assert.equal(observedValue({ probe: 'snapshot', op: 'delta>', before: 'missing', after: 'missing', measured: null }), 0)
  assert.equal(observedValue({ probe: 'snapshot', op: 'after==', before: 'stone', after: 'missing' }), 'absent')
  assert.equal(observedValue(undefined), undefined)
  assert.equal(runSetupOk(run('fail', [], 'setup command refused')), false)
})

test('an absent reading backs a pass only when the same run proved its snapshot complete', () => {
  const sections = ['player', 'effects']
  const sources = (beforeSections = sections, afterSections = sections, present = ['effects.weakness']) => ({
    before: { snapshot: { ok: true, sections: beforeSections, present } }, after: { snapshot: { ok: true, sections: afterSections, present } } })
  const weak = { probe: 'snapshot', op: 'after==', path: ['effects', 'weakness', 'amplifier'], text: 'weakness', ok: true, before: 'missing', after: '1', measured: null }
  const gone = { ...weak, ok: false, after: 'missing' }
  const counter = { probe: 'snapshot', op: 'delta>', path: ['effects', 'fires'], text: 'fires', ok: true, before: '0', after: '3', measured: { value: 3, direction: 1 } }
  const noCounter = { ...counter, ok: false, before: 'missing', after: 'missing', measured: null }
  const evidenceOf = (positive, negative, controlSources) => controlEvidence({ ...run('pass', [positive]), sources: sources() }, { ...run('fail', [negative]), sources: controlSources })
  const verdict = control => enforceControl({ status: 'pass', evidence: { control } })

  const complete = evidenceOf(weak, gone, sources())
  assert.deepEqual([complete.negative, complete.absent, complete.snapshots.negative],
    ['absent', ['negative'], { ok: true, complete: true, required: ['effects.weakness'], fields: ['player', 'effects', 'effects.weakness'] }])
  assert.equal(verdict(complete).status, 'pass')
  const zero = evidenceOf(counter, noCounter, sources())
  assert.deepEqual([zero.negative, zero.absent], [0, ['negative']])
  assert.equal(verdict(zero).status, 'pass')

  for (const [label, controlSources] of [['no snapshot recorded', undefined], ['sections differ between phases', sources(sections, ['player'])],
    ['empty snapshot', sources([], [])], ['required parent missing', sources(sections, sections, [])]]) {
    const refused = verdict(evidenceOf(weak, gone, controlSources))
    assert.deepEqual([refused.status, refused.evidence.reason], ['fail', NO_DIFFERENCE_REASON], label)
  }
  const errored = { ...sources(), after: { snapshot: { ok: false, sections, present: ['effects.weakness'] } } }
  assert.equal(absenceProof({ asserts: [gone], sources: errored }, gone).ok, false)
  assert.equal(verdict(evidenceOf(weak, gone, errored)).evidence.reason, NO_DIFFERENCE_REASON)
  const read = evidenceOf(counter, { ...counter, ok: false, after: '0', measured: { value: 0, direction: 1 } }, undefined)
  assert.equal(read.absent, undefined)
  assert.equal(verdict(read).status, 'pass')
})

test('the pair control differs only when the held level was read on both sides and differs', () => {
  const id = 'adapt:mutated/a/adapt/b/first'
  assert.deepEqual(pairControl(id, 0, 1), { ran: true, setupOk: true, measure: `${id} held level after learn 1`, positive: 1, negative: 0,
    differs: true, positivePath: 'on the mutated line', negativePath: 'without the mutation' })
  assert.equal(pairControl(id, 1, 1).differs, false)
  assert.equal(pairControl(id, 0, 0).differs, false)
  assert.deepEqual([pairControl(id, null, 1).setupOk, pairControl(id, null, 1).differs], [false, false])
  assert.deepEqual([pairControl(id, 0, 1, false).setupOk, pairControl(id, 0, 1, false).differs], [false, false])
})

test('effectAsserts leaves out the fired stamp', () => {
  assert.equal(effectAsserts({ assert: [{ probe: 'fired' }, { probe: 'snapshot' }] }).length, 1)
})

test('upgrade scaling compares max against level 1 in the assert direction', () => {
  const at = values => ({ asserts: values.map(measured => ({ text: 't', measured })) })
  assert.equal(scalingVerdict(at([{ value: 1, direction: 1 }]), at([{ value: 3, direction: 1 }])).ok, true)
  assert.equal(scalingVerdict(at([{ value: 3, direction: 1 }]), at([{ value: 1, direction: 1 }])).ok, false)
  assert.equal(scalingVerdict(at([{ value: -1, direction: -1 }]), at([{ value: -4, direction: -1 }])).ok, true)
  const unknown = scalingVerdict(at([{ value: 5, direction: 0 }]), at([{ value: 1, direction: 0 }]))
  assert.equal(unknown.ok, true)
  assert.equal(unknown.gated, 0)
})

test('refusals are read from the result names', () => {
  assert.ok(refusedFor({ ok: true, text: '{"result":"LEVEL_TOO_LOW"}' }, MUTATE_REFUSALS, 'LEVEL_TOO_LOW'))
  assert.ok(!refusedFor({ ok: true, text: '{"result":"MUTATED","line":"adapt:a+adapt:b"}' }, MUTATE_REFUSALS))
  assert.ok(refusedFor({ ok: false, text: 'ADAPT_QA ERROR Mutation refused: MASTERWORKED' }, MUTATE_REFUSALS, 'MASTERWORKED'))
  assert.ok(refusedFor({ ok: false, text: '{"ok":false,"refused":"MUTATED","result":"MUTATED"}' }, MASTERWORK_REFUSALS, 'MUTATED'))
  assert.ok(!refusedFor({ ok: true, text: '{"result":"MASTERWORKED"}' }, MASTERWORK_REFUSALS))
})

test('heldLevel finds ids in line upgrades, line abilities and adaptations in either ability form', () => {
  const probe = { mutations: [{ upgrades: { 'adapt:a/upgrade/x': 2 }, abilities: { 'adapt:mutated/a/adapt/b/signature/first': 1 } }], adaptations: { 'adapt:a/dash': 3 } }
  assert.equal(heldLevel(probe, 'adapt:a/upgrade/x'), 2)
  assert.equal(heldLevel(probe, 'adapt:mutated/a/adapt/b/first'), 1)
  assert.equal(heldLevel(probe, 'adapt:mutated/a/adapt/b/signature/first'), 1)
  assert.equal(heldLevel(probe, 'adapt:a/dash'), 3)
  assert.equal(heldLevel(probe, 'adapt:a/none'), 0)
})

test('ids without a scenario fail with "no scenario"', async () => {
  const ctx = { project: PROJECT, ledger: LEDGER_MAP }
  const real = LEDGER_MAP.get('adapt:mutated/architect/adapt/crafting/signature/first')
  const gap = await prove({ ...real, id: 'adapt:mutated/architect/adapt/nothing/signature/first', existing_scenario: null }, ctx)
  assert.deepEqual([gap.status, gap.evidence.reason], ['fail', 'no scenario'])
  const upgrade = LEDGER_MAP.get('adapt:swords/upgrade/witherblade#overcharge')
  const overcharge = await prove({ ...upgrade, id: 'adapt:swords/upgrade/nothing#overcharge', existing_scenario: null }, ctx)
  assert.deepEqual([overcharge.status, overcharge.evidence.reason], ['fail', 'no scenario'])
})

test('a scenario that needs a native screen is blocked for the real-client lane', async () => {
  const result = await prove(LEDGER_MAP.get('adapt:crafting/upgrade/field_workshop'), { project: PROJECT, ledger: LEDGER_MAP })
  assert.equal(result.status, 'blocked')
  assert.equal(result.evidence.reason, 'needs real client')
})

/** In-memory model of SkillMutations/SkillMasterworks with the reply and probe shapes of ProofFixtures/ProofProbe. */
function fakeQa(ledger, { lead, partner }, defects = {}) {
  const skills = {}
  const state = { mutation: null, learned: {}, origin: null }
  const skill = id => (skills[id] ??= { level: 0, xp: 0, knowledge: 0, masterworked: false, mutatedInto: null })
  const line = `adapt:${lead}+adapt:${partner}`
  const offered = new Set([...ledger.values()].filter(entry => entry.kind === 'mutation-upgrade' && !entry.id.includes('#') && [lead, partner].includes(entry.skill)).map(entry => entry.id))
  for (const slot of ['first', 'second', 'third']) offered.add(`adapt:mutated/${lead}/adapt/${partner}/${slot}`)
  const originals = new Set([...ledger.values()].filter(entry => entry.kind === 'adaptation' && [lead, partner].includes(entry.skill)).map(entry => entry.id))
  const refused = (reason, extra = {}) => ({ ok: false, refused: reason, result: reason, ...extra })
  return {
    skill: async (actor, id, level) => { Object.assign(skill(id), { level, xp: level * 100 }); return { ok: true, skill: id, level } },
    knowledge: async (actor, id, amount) => { skill(id).knowledge = amount; return { ok: true, skill: id, knowledge: amount } },
    masterwork: async (actor, id, mode) => {
      if (mode === 'off') { skill(id).masterworked = false; return { ok: true, result: 'UNMASTERWORKED' } }
      if (state.mutation && !defects.masterworkMutated) return refused('MUTATED')
      skill(id).masterworked = true
      return { ok: true, result: 'MASTERWORKED' }
    },
    mutate: async () => {
      const a = skill(lead)
      const b = skill(partner)
      if (a.masterworked || b.masterworked) return refused('MASTERWORKED', { line: null })
      if (!defects.ignoreLevel && (a.level < REQUIRED_LEVEL || b.level < REQUIRED_LEVEL)) return refused('LEVEL_TOO_LOW', { line: null })
      const lower = a.xp <= b.xp ? a : b
      state.origin = { lead: { ...a }, partner: { ...b } }
      state.mutation = { lead, partner, line, level: lower.level, knowledge: lower.knowledge }
      for (const parent of [a, b]) Object.assign(parent, { level: 0, xp: 0, knowledge: 0, mutatedInto: line })
      return { ok: true, result: 'MUTATED', line, level: state.mutation.level, knowledge: state.mutation.knowledge }
    },
    unmutate: async () => {
      const k = state.mutation.knowledge
      const share = Math.floor(k / 2)
      skills[lead] = { ...state.origin.lead, knowledge: defects.badSplit ? share : k - share, mutatedInto: null }
      skills[partner] = { ...state.origin.partner, knowledge: defects.badSplit ? k - share : share, mutatedInto: null }
      state.mutation = null
      state.learned = {}
      return { ok: true, result: 'UNMUTATED', unmutated: [line], mergedKnowledgeBefore: { [line]: k }, refunds: {} }
    },
    learn: async (actor, id, level) => {
      if (!state.mutation || !(offered.has(id) || originals.has(id))) return refused('SKILL_LINE_UNAVAILABLE')
      if (originals.has(id) && level <= 1) return { ok: true, result: 'NO_CHANGE', adaptation: id, level: 0, maxLevel: 3 }
      state.learned[id] = level
      return { ok: true, result: 'LEARNED', adaptation: id, level }
    },
    probe: async () => ({
      skills: structuredClone(skills),
      adaptations: { ...state.learned },
      mutations: state.mutation ? [{ ...state.mutation, upgrades: Object.fromEntries(Object.entries(state.learned).filter(([id]) => id.includes('/upgrade/'))),
        abilities: Object.fromEntries(Object.entries(state.learned).filter(([id]) => id.startsWith('adapt:mutated/'))), other: {} }] : [],
    }),
  }
}

test('a pair passes against production mutation rules and fails on each injected defect', async () => {
  const entry = LEDGER_MAP.get('adapt:mutated/agility/adapt/architect')
  const pair = classify(entry)
  const ctx = defects => ({ actor: { bot: { username: 'Ann' } }, ledger: LEDGER_MAP, qa: fakeQa(LEDGER_MAP, pair, defects), project: PROJECT })
  const good = await prove(entry, ctx({}))
  assert.equal(good.status, 'pass', JSON.stringify(good.evidence.checks.filter(item => item.ok === false)))
  assert.deepEqual([good.evidence.control.ran, good.evidence.control.setupOk, good.evidence.control.differs], [true, true, true])
  assert.deepEqual([good.evidence.control.positive, good.evidence.control.negative], [1, 0])
  for (const defect of ['ignoreLevel', 'masterworkMutated', 'badSplit']) {
    const bad = await prove(entry, ctx({ [defect]: true }))
    assert.equal(bad.status, 'fail', defect)
  }
})

test('an overcharge control drops only the Fuel the scenario counts', () => {
  const scenario = {
    grants: ['give {actor} minecraft:blaze_powder 8', 'give {actor} minecraft:stone 4'],
    pre: ['item replace entity {actor} hotbar.1 with minecraft:blaze_powder 8', 'say ready'],
    assert: [{ text: 'Fuel is spent', command: 'clear {actor} minecraft:blaze_powder 0' }, { text: 'stronger hit', command: 'data get entity {target} Health' }],
  }
  assert.equal(fuelItem(scenario), 'minecraft:blaze_powder')
  const control = withoutFuel(scenario, 'minecraft:blaze_powder')
  assert.deepEqual(control.grants, ['give {actor} minecraft:stone 4'])
  assert.deepEqual(control.pre, ['say ready'])
  assert.equal(fuelItem({ assert: [{ text: 'stronger hit', command: 'clear {actor} minecraft:stone 0' }] }), null)
})

test('whetstone grind comes from its exact stored item field', () => {
  const key = 'adapt:swords/tool/whetstone'
  const state = data => 'flint|' + JSON.stringify(data)
  const stored = grind => JSON.stringify({ grind })
  const compound = value => ({ type: 'compound', value })
  const string = value => ({ type: 'string', value })
  const values = entry => ({ PublicBukkitValues: { [key]: entry } })

  assert.equal(whetstoneGrind(state(values(stored('KEEN')))), 'KEEN')
  assert.equal(whetstoneGrind(state(compound({
    PublicBukkitValues: compound({ [key]: string(stored('KEEN')) }),
  }))), 'KEEN')
  assert.equal(whetstoneGrind(state(values(stored('SERRATED')))), 'SERRATED')
  assert.equal(whetstoneGrind(state(values('{'))), null)
  assert.equal(whetstoneGrind(state(values(JSON.stringify({ grind: { name: 'KEEN' } })))), null)
  assert.equal(whetstoneGrind(state({
    ...values(JSON.stringify({ other: 'KEEN' })),
    minecraftName: stored('KEEN'),
  })), null)
  assert.equal(whetstoneGrind(state({ PublicBukkitValues: { other: stored('KEEN') } })), null)
  assert.equal(whetstoneGrind(null), null)
})
