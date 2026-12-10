import assert from 'node:assert/strict'
import fs from 'node:fs'
import path from 'node:path'
import test from 'node:test'
import {
    absenceProof, adaptationIndex, bonusAdaptation, caseTable, compare, controlEvidence, defaultProject, evaluate, expandChecks, findCapstone, findMastery,
    loadSpec, masteryCandidates, namedMember, prove, RELATIONS, resolveAdaptation, resolveMetric, resolveRow, rowFor,
    runtimeSkill, sampleSetupOk, view, withRequirements, assertMasterworkHeld,
} from './ledger-cases-masterwork.mjs'
import { parseWorldNumber } from './ledger-masterwork-actions.mjs'
import { enforceControl } from './ledger-run.mjs'

const project = defaultProject()
const table = caseTable()
const spec = loadSpec(project)
const index = adaptationIndex(project)
const ledgerFile = process.env.ADAPT_PROOF_LEDGER || path.join(project, 'build/proof/ledger.json')
const ledger = fs.existsSync(ledgerFile) ? JSON.parse(fs.readFileSync(ledgerFile, 'utf8')) : null

function specEntries() {
    const masteries = spec.skills.flatMap(skill => skill.masteries.map(item => ({ id: item.id, kind: 'mastery', skill: skill.id })))
    const capstones = spec.skills.map(skill => ({ id: skill.capstone.id, kind: 'capstone', skill: skill.id }))
    const perks = spec.skills.map(skill => ({ id: `adapt:${runtimeSkill(skill.id)}/masterwork_perk`, kind: 'perk', skill: runtimeSkill(skill.id) }))
    return [...masteries, ...capstones, ...perks]
}

function ledgerEntries() {
    return (ledger ?? []).filter(entry => ['perk', 'masterwork-bonus', 'mastery', 'capstone'].includes(entry.kind))
}

function rowSkill(entry) {
    if (entry.kind === 'masterwork-bonus') return index.skillOf.get(bonusAdaptation(index, entry.id))
    if (entry.kind === 'mastery') return findMastery(spec, entry.id)?.skill.id ?? entry.skill
    return entry.skill
}

test('every ledger and spec perk, bonus, Mastery and capstone has an effect row whose names resolve', () => {
    const entries = new Map([...ledgerEntries(), ...specEntries()].map(entry => [entry.id, entry]))
    const report = {}
    const problems = []
    for (const entry of entries.values()) {
        if (entry.kind === 'mastery' && !findMastery(spec, entry.id)) continue
        if (entry.kind === 'capstone' && !findCapstone(spec, entry.id)) continue
        const row = rowFor(entry, { project })
        if (!row) {
            problems.push(`${entry.id}: no row`)
            continue
        }
        const skill = rowSkill(entry)
        const resolved = resolveRow(index, skill, entry.kind === 'masterwork-bonus' ? { trigger: bonusAdaptation(index, entry.id), ...row } : row)
        if (resolved.missing.length) problems.push(`${entry.id}: unresolved ${resolved.missing.join(', ')}`)
        const counts = report[entry.kind] ??= {}
        counts[row.source] = (counts[row.source] ?? 0) + 1
    }
    console.log('masterwork rows by source', JSON.stringify(report))
    assert.deepEqual(problems, [])
})

test('override rows name ids that exist in the ledger or the spec', () => {
    const ids = new Set([...ledgerEntries(), ...specEntries()].map(entry => entry.id))
    for (const kind of ['perk', 'masterwork-bonus', 'mastery', 'capstone']) {
        const stale = Object.keys(table[kind]).filter(id => !ids.has(id))
        if (stale.length) console.log(`${kind} override rows for ids not in the ledger or spec: ${stale.join(', ')}`)
        if (kind === 'masterwork-bonus' || kind === 'perk') assert.deepEqual(ledger ? stale : [], [])
    }
})

test('every masterwork-bonus ledger id maps to an adaptation of its skill', { skip: !ledger && 'no ledger' }, () => {
    const unmapped = ledger.filter(entry => entry.kind === 'masterwork-bonus')
        .filter(entry => !bonusAdaptation(index, entry.id)).map(entry => entry.id)
    assert.deepEqual(unmapped, [])
    assert.equal(bonusAdaptation(index, 'adapt:axe/leaf_miner/masterwork'), 'adapt:axe/leaf_veinminer')
    assert.equal(bonusAdaptation(index, 'adapt:seaborn/oxygen/masterwork'), 'adapt:seaborne/oxygen')
    assert.equal(bonusAdaptation(index, 'adapt:golemancy/masterwork/masterwork'), 'adapt:golem/masterwork')
})

test('every fused adaptation name in the spec maps to one adaptation of its skill', () => {
    const unmapped = []
    for (const skill of spec.skills) {
        for (const mastery of skill.masteries) {
            for (const name of mastery.fuses) {
                if (!resolveAdaptation(index, skill.id, name)) unmapped.push(`${mastery.id}: ${name}`)
            }
        }
    }
    assert.deepEqual(unmapped, [])
    assert.equal(resolveAdaptation(index, 'swords', 'Hamstring'), 'adapt:sword/hamstring')
    assert.equal(resolveAdaptation(index, 'golemancy', 'Animus Binding'), 'adapt:golem/animus_binding')
    assert.equal(resolveAdaptation(index, 'pickaxes', 'Veinminer'), 'adapt:pickaxe/veinminer')
})

test('generated Mastery rows trigger a fused member, and every row expands to known relations', () => {
    for (const skill of spec.skills) {
        for (const mastery of skill.masteries) {
            const row = rowFor({ id: mastery.id, kind: 'mastery' }, { project })
            if (row.source === 'override') continue
            assert.ok(mastery.fuses.includes(row.trigger), `${mastery.id}: trigger ${row.trigger}`)
        }
    }
    const rows = [...ledgerEntries(), ...specEntries()].map(entry => rowFor(entry, { project })).filter(Boolean)
    for (const row of rows) {
        for (const check of expandChecks(row, { adaptation: 'adapt:x/y' })) {
            assert.ok(RELATIONS.includes(check.op), check.op)
            assert.ok(!/\{\w+\}/.test(check.metric), `unfilled placeholder in ${check.metric}`)
            assert.match(check.metric, /^(observed|before|after|delta|world|displacement|gap)\./)
        }
    }
})

test('a joint text names its member and a keyword picks the pattern', () => {
    assert.equal(namedMember('Wall Jump: 2 more wall grabs', ['Wall Jump', 'Super Jump']), 'Wall Jump')
    assert.equal(namedMember('Nothing named here', ['A', 'B']), 'A')
    const row = rowFor({ id: 'swords.venomed-edge', kind: 'mastery' }, {
        project, table: { ...table, mastery: {} },
    })
    assert.equal(row.source, 'joint-text')
    assert.equal(row.pattern, 'targetSlowed')
})

test('mastery id candidates follow the code id, then the spec name', () => {
    assert.deepEqual(masteryCandidates({ id: 'swords.single-combat', code_id: 'swords/single_combat' }, 'swords'),
        ['adapt:swords/single_combat', 'swords.single-combat'])
    assert.deepEqual(masteryCandidates({ id: 'brewing.poisoner-s-rack' }, 'brewing'), ['adapt:brewing/poisoners_rack', 'brewing.poisoner-s-rack'])
    assert.deepEqual(masteryCandidates({ id: 'pickaxes.borer' }, 'pickaxes'), ['adapt:pickaxes/borer', 'adapt:pickaxe/borer', 'pickaxes.borer'])
})

test('relations compare test against control', () => {
    assert.equal(evaluate({ op: 'greater', margin: 0.1 }, 2, 1.8).ok, true)
    assert.equal(evaluate({ op: 'greater', margin: 0.1 }, 1.85, 1.8).ok, false)
    assert.equal(evaluate({ op: 'less' }, -3, -1).ok, true)
    assert.equal(evaluate({ op: 'less' }, null, -1).ok, false)
    assert.equal(evaluate({ op: 'equal', value: 0, tol: 0.01, controlDiffers: true }, 0, -2).ok, true)
    assert.equal(evaluate({ op: 'equal', value: 0, tol: 0.01, controlDiffers: true }, 0, 0).ok, false)
    assert.equal(evaluate({ op: 'equal', value: 0 }, 0, 0).ok, true)
    assert.equal(evaluate({ op: 'present' }, 1, 0).ok, true)
    assert.equal(evaluate({ op: 'present' }, 1, 1).ok, false)
    assert.equal(evaluate({ op: 'absent' }, null, 40).ok, true)
    assert.equal(evaluate({ op: 'absent' }, null, null).ok, false)
    assert.equal(evaluate({ op: 'ratioMax', value: 0.6 }, 50, 100).ok, true)
    assert.equal(evaluate({ op: 'ratioMax', value: 0.6 }, 70, 100).ok, false)
    assert.equal(evaluate({ op: 'ratioMin', value: 2 }, 200, 100).ok, true)
    assert.throws(() => evaluate({ op: 'bigger' }, 1, 0))
})

test('a member quantity counts only when both member cases verified', () => {
    const check = [{ metric: 'observed.quantity', op: 'greater' }]
    const sample = (quantity, ok) => ({ observed: { quantity, verify: { ok, message: ok ? null : 'golem stayed unbound' } } })
    assert.equal(compare(check, sample(199, true), sample(122, true))[0].ok, true)
    const flaky = compare(check, sample(199, true), sample(122, false))[0]
    assert.equal(flaky.ok, false)
    assert.deepEqual(flaky.unverified, ['control: golem stayed unbound'])
})

test('metrics read probe views, deltas and observations', () => {
    const before = { actor: view({ health: 20, food: 20, saturation: 5, inventory: [{ id: 'minecraft:arrow', count: 3 }] }) }
    const after = {
        actor: view({
            health: 18, food: 19, saturation: 0, cooldowns: { 'adapt:axe/chop': 40 },
            effects: [{ id: 'minecraft:resistance', amplifier: 1, duration: 60 }],
            attributes: { 'minecraft:movement_speed': 0.05 }, inventory: [{ id: 'arrow', count: 2 }, { id: 'minecraft:arrow', count: 4 }],
        }),
    }
    const sample = { before, after, observed: { damage: 3 } }
    assert.equal(resolveMetric(sample, 'delta.actor.health'), -2)
    assert.equal(resolveMetric(sample, 'delta.actor.nourish'), -6)
    assert.equal(resolveMetric(sample, 'after.actor.cooldowns.adapt:axe/chop'), 40)
    assert.equal(resolveMetric(sample, 'after.actor.effect.minecraft:resistance'), 2)
    assert.equal(resolveMetric(sample, 'after.actor.effect.minecraft:speed'), null)
    assert.equal(resolveMetric(sample, 'after.actor.effectDuration.minecraft:resistance'), 60)
    assert.equal(resolveMetric(sample, 'after.actor.slowed'), 1)
    assert.equal(resolveMetric(sample, 'delta.actor.items.minecraft:arrow'), 3)
    assert.equal(resolveMetric(sample, 'observed.damage'), 3)
    assert.throws(() => resolveMetric(sample, 'health'))
})

test('pattern placeholders fill from the row and the trigger', () => {
    const checks = expandChecks({ pattern: 'noCooldown' }, { adaptation: 'adapt:axe/chop' })
    assert.equal(checks[0].metric, 'after.actor.cooldowns.adapt:axe/chop')
    const attribute = expandChecks({ pattern: 'attributeUp', attribute: 'minecraft:armor', margin: 2.5 }, {})
    assert.deepEqual([attribute[0].metric, attribute[0].margin], ['after.actor.attributes.minecraft:armor', 2.5])
    const sampleOf = value => ({ after: { actor: view({ attributes: { 'minecraft:armor': value } }) } })
    assert.equal(compare(attribute, sampleOf(8), sampleOf(5))[0].ok, true)
    assert.equal(compare(attribute, sampleOf(7), sampleOf(5))[0].ok, false)
})

test('world queries read counts, data values and test results', () => {
    assert.equal(parseWorldNumber('Test passed, count: 3'), 3)
    assert.equal(parseWorldNumber('Test passed. Count: 4'), 4)
    assert.equal(parseWorldNumber('Test passed. Count: 0'), 0)
    assert.equal(parseWorldNumber('Test passed'), 1)
    assert.equal(parseWorldNumber('Test failed'), 0)
    assert.equal(parseWorldNumber('Zombie has the following entity data: 12.5f'), 12.5)
    assert.equal(parseWorldNumber('Successfully filled 9 block(s)'), 9)
    assert.equal(parseWorldNumber('nothing useful'), null)
})

/** A server holding one player's masterwork, knowledge, power and Masteries the way Masteries.java rules them. */
function simulatedServer({ skill, registered }) {
    const state = { masterworked: false, knowledge: 0, masteries: [], learned: new Set() }
    const used = () => (state.masteries.length && state.masterworked ? 1 : state.learned.size)
    return {
        state,
        qa: {
            async reset(name) {
                if (name === 'actor') Object.assign(state, { masterworked: false, knowledge: 0, masteries: [], learned: new Set() })
                return { ok: true }
            },
            async skill() { return { ok: true } },
            async knowledge(name, line, n) { state.knowledge = n; return { ok: true } },
            async learn(name, id) { state.learned.add(id); return { ok: true } },
            async give() { return { ok: true } },
            async power() { return { ok: true } },
            async masterwork(name, line, mode) {
                const knowledgeBefore = state.knowledge
                if (mode === 'off') {
                    state.knowledge += state.masteries.length * 20
                    Object.assign(state, { masteries: [], masterworked: false })
                    return { ok: true, result: 'UNMASTERWORKED', knowledgeBefore, knowledge: state.knowledge }
                }
                state.masterworked = true
                return { ok: true, result: 'MASTERWORKED', knowledgeBefore, knowledge: state.knowledge }
            },
            async perk() { return { ok: state.masterworked, result: state.masterworked ? 'HELD' : 'NOT_MASTERWORKED', active: state.masterworked } },
            async mastery(name, id, verb) {
                if (id !== registered) throw new Error(`ADAPT_QA ERROR No Mastery ${id}`)
                const knowledgeBefore = state.knowledge
                if (verb === 'reset') {
                    const refund = state.masteries.includes(id) ? 20 : 0
                    state.knowledge += refund
                    state.masteries = state.masteries.filter(item => item !== id)
                    return { ok: true, result: 'RESET', refund, knowledgeBefore, knowledge: state.knowledge }
                }
                if (!state.masterworked) return { ok: false, refused: 'NOT_MASTERWORKED', result: 'NOT_MASTERWORKED', knowledgeBefore, knowledge: state.knowledge }
                state.masteries.push(id)
                state.knowledge -= 20
                return { ok: true, result: 'BOUGHT', knowledgeBefore, knowledge: state.knowledge }
            },
            async probe(name) {
                if (name !== 'actor') return { health: 20, effects: [], attributes: { 'minecraft:movement_speed': 0.1 } }
                return {
                    health: 20, food: 20, saturation: 5, effects: [], attributes: {}, cooldowns: {}, masteryCost: 20,
                    power: { used: used(), max: 10 },
                    skills: { [skill]: { knowledge: state.knowledge, masterworked: state.masterworked, masteries: state.masteries } },
                }
            },
        },
    }
}

function fakeCtx(server, { opponentEffect, quantity } = {}) {
    return {
        project,
        actor: { bot: { username: 'actor', waitForTicks: async () => {} } },
        opponent: { bot: { username: 'opponent' } },
        qa: {
            ...server.qa,
            async probe(name) {
                const reply = await server.qa.probe(name)
                if (name === 'opponent' && opponentEffect && server.state.masteries.length) {
                    reply.effects = [{ id: opponentEffect, amplifier: 0, duration: 40 }]
                }
                return reply
            },
        },
        ledger: new Map(),
        measureAdaptation: async (ctx, id, { level }) => ({
            applicable: true, maxLevel: 5, control: { quantity: 0 },
            observed: { level, quantity: quantity ? quantity(level, server.state) : 1 },
        }),
        errorsSince: () => [],
        maxLevelOf: () => 5,
    }
}

const hexed = { id: 'unarmed.wrestler', kind: 'mastery', skill: 'unarmed' }
const hexedServer = () => simulatedServer({ skill: 'unarmed', registered: masteryCandidates(hexed, 'unarmed')[0] })

test('mastery case passes on refusal, exact cost, shared slot, joint effect and refunds', async () => {
    const result = await prove(hexed, fakeCtx(hexedServer(), { opponentEffect: 'minecraft:weakness' }))
    assert.equal(result.status, 'pass', JSON.stringify(result.evidence.assertions.filter(item => !item.ok)))
    const names = result.evidence.assertions.map(item => item.name)
    assert.ok(names.some(name => name.includes('NOT_MASTERWORKED')))
    assert.ok(names.some(name => name.includes('exactly 20 knowledge')))
    assert.ok(names.some(name => name.includes('one power slot')))
    const control = result.evidence.control
    assert.deepEqual([control.ran, control.setupOk, control.differs, control.positiveSample, control.negativeSample],
        [true, true, true, 'masterworked-with-mastery', 'masterworked-without-mastery'])
    assert.deepEqual([control.measure, control.positive, control.negative], ['after.opponent.effect.minecraft:weakness', 1, 'absent'])
    assert.deepEqual(control.snapshots.negative, { ok: true, complete: true, sample: 'masterworked-without-mastery',
        required: ['after.actor', 'after.opponent', 'after.opponent.effect'], fields: ['after.actor', 'after.opponent', 'after.opponent.effect'] })
    assert.equal(enforceControl(result).status, 'pass')
})

test('an absent reading backs a pass only with a complete, error-free snapshot', () => {
    const checks = [{ metric: 'after.opponent.effect.minecraft:weakness', op: 'present', margin: 0 }]
    const snap = (effects, errors = []) => Object.defineProperty({ actor: view({}), opponent: view({ effects }) }, 'errors', { value: errors })
    const sample = (label, effects, { errors, after = true, sections = ['actor', 'opponent'] } = {}) =>
        ({ label, before: snap([]), observed: { steps: [] }, after: after ? snap(effects, errors) : undefined, sections })
    const withIt = sample('with', [{ id: 'minecraft:weakness', amplifier: 0 }])
    const judged = without => enforceControl({ status: 'pass', evidence: { control: controlEvidence(compare(checks, withIt, without), withIt, without, 'weakness') } })
    assert.equal(judged(sample('without', [])).status, 'pass')
    const refusals = {
        errored: sample('without', [], { errors: ['probe: timed out'] }),
        missing: sample('without', [], { after: false }),
        partial: { ...sample('without', []), after: Object.defineProperty({ actor: view({}), opponent: null }, 'errors', { value: [] }) },
        unsectioned: sample('without', [], { sections: [] }),
    }
    for (const [name, without] of Object.entries(refusals)) {
        const outcome = judged(without)
        assert.equal(outcome.status, 'fail', name)
        assert.match(outcome.evidence.reason, /^control invalid/, name)
    }
    const proof = absenceProof(refusals.errored, checks[0].metric)
    assert.deepEqual([proof.ok, proof.complete], [false, true])
    assert.deepEqual([absenceProof(refusals.partial, checks[0].metric).complete, absenceProof(refusals.partial, checks[0].metric).fields.includes('after.opponent.effect')], [false, false])
})

test('mastery case fails when the joint effect does not show', async () => {
    const result = await prove(hexed, fakeCtx(hexedServer()))
    assert.equal(result.status, 'fail')
    assert.match(result.evidence.reason, /weakness/)
    assert.ok(result.evidence.probes)
})

test('a Mastery the build does not register is blocked, not failed', async () => {
    const server = simulatedServer({ skill: 'unarmed', registered: 'adapt:unarmed/other' })
    const result = await prove(hexed, fakeCtx(server, { opponentEffect: 'minecraft:weakness' }))
    assert.equal(result.status, 'blocked')
    assert.match(result.evidence.reason, /not registered in this build/)
})

test('a masterwork bonus passes only on an effect beyond the +1 bonus level', async () => {
    // Log Swap has no masterwork bonus in the ledger, so no per-id row can ever shadow the generic default.
    const entry = { id: 'adapt:axe/logswap/masterwork', kind: 'masterwork-bonus', skill: 'axes' }
    const levelOnly = await prove(entry, fakeCtx(simulatedServer({ skill: 'axes' }), { quantity: (level, state) => level + (state.masterworked ? 1 : 0) }))
    assert.equal(levelOnly.status, 'fail')
    const text = await prove(entry, fakeCtx(simulatedServer({ skill: 'axes' }), { quantity: (level, state) => level + (state.masterworked ? 1.5 : 0) }))
    assert.equal(text.status, 'pass', JSON.stringify(text.evidence.assertions))
    assert.equal(text.evidence.control.ran, true)
    assert.equal(text.evidence.control.differs, true)
    assert.equal(text.evidence.control.negativeSample, 'not-masterworked-next-level')
    assert.equal(text.evidence.control.setupOk, true)
})

test('control evidence differs only when a passing check saw different values', () => {
    const sample = (label, value, steps = []) => ({ label, before: {}, observed: { steps }, after: { actor: view({ attributes: { 'minecraft:armor': value } }) } })
    const checks = expandChecks({ pattern: 'attributeUp', attribute: 'minecraft:armor' }, {})
    const up = controlEvidence(compare(checks, sample('with', 8), sample('without', 5)), sample('with', 8), sample('without', 5), 'armor')
    assert.deepEqual([up.ran, up.setupOk, up.differs, up.measure, up.positive, up.negative],
        [true, true, true, 'after.actor.attributes.minecraft:armor', 8, 5])
    const broken = sample('without', 5, [{ result: { attemptFailed: 'arena floor missing' } }])
    const failedSetup = controlEvidence(compare(checks, sample('with', 8), broken), sample('with', 8), broken, 'armor')
    assert.deepEqual([failedSetup.setupOk, failedSetup.differs], [false, false])
    const equal = [{ metric: 'observed.quantity', op: 'equal', value: 0 }]
    const a = { label: 'a', before: {}, after: {}, observed: { quantity: 0 } }
    const b = { label: 'b', before: {}, after: {}, observed: { quantity: 0 } }
    const same = controlEvidence(compare(equal, a, b), a, b, 'eq')
    assert.deepEqual([same.ran, same.setupOk, same.differs], [true, true, false])
    assert.equal(controlEvidence(compare(checks, sample('with', 8), sample('with', 5)), sample('with', 8), undefined, 'none').ran, false)
})

test('an entry without an effect row fails with the no-effect reason', async () => {
    const result = await prove({ id: 'adapt:nothing/masterwork_perk', kind: 'perk', skill: 'nothing' }, fakeCtx(hexedServer()))
    assert.equal(result.status, 'fail')
    assert.match(result.evidence.reason, /no effect case for adapt:nothing\/masterwork_perk/)
})

test('members learn after their config requirements, across skills, at the higher level', async () => {
    const run = { index, ctx: { maxLevelOf: () => 5 } }
    const plan = await withRequirements(run, [{ id: 'adapt:golem/lumber_core', level: 1 }, { id: 'adapt:golem/bone_frame', level: 'max' }])
    assert.deepEqual(plan.map(item => item.id), ['adapt:golem/animus_binding', 'adapt:golem/node_weaving', 'adapt:golem/lumber_core',
        'adapt:tragoul/skeletal_servant', 'adapt:golem/bone_frame'])
    assert.equal(plan.at(-1).level, 5)
})

test('a step whose result carries error: null still counts as taken', () => {
    const sample = steps => ({ label: 's', before: {}, after: {}, observed: { steps } })
    assert.equal(sampleSetupOk(sample([{ result: { error: null, channelTicks: 43 } }])), true)
    assert.equal(sampleSetupOk(sample([{ result: { error: 'no channel' } }])), false)
    assert.equal(sampleSetupOk(sample([{ result: { attemptFailed: true } }])), false)
})

test('the masterwork state must hold through both snapshots of a sample', () => {
    const run = { assertions: [] }
    const state = flag => ({ actor: { skills: { kinetics: { masterworked: flag } } } })
    assertMasterworkHeld(run, 'kinetics', { label: 'masterworked', before: state(true), after: state(true) }, true)
    assertMasterworkHeld(run, 'kinetics', { label: 'masterworked', before: state(true), after: state(false) }, true)
    assertMasterworkHeld(run, 'kinetics', { label: 'control', before: state(false), after: state(false) }, false)
    assertMasterworkHeld(run, 'kinetics', { label: 'control', before: {}, after: {} }, false)
    assert.deepEqual(run.assertions.map(item => item.ok), [true, false, true, false])
})
