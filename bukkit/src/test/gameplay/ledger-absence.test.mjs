import test from 'node:test'
import assert from 'node:assert/strict'
import { existsSync, readFileSync } from 'node:fs'
import { join } from 'node:path'
import { fileURLToPath } from 'node:url'
import { absenceTable, controlOf, elementId, evaluate, isAbsence, permissionNode, printedNodes, rowProblems, verdictOf, versionProblem } from './ledger-absence.mjs'
import { controlProblem } from './ledger-plan.mjs'
import { caseKey, jsonRow } from './ledger-sources.mjs'

const PROJECT = fileURLToPath(new URL('../../../..', import.meta.url))
const ledgerPath = join(PROJECT, 'build/proof/ledger.json')
const ledger = existsSync(ledgerPath) ? JSON.parse(readFileSync(ledgerPath, 'utf8')) : null

const row = {
    kind: 'adaptation', skill: 'architect', target: 'adapt:architect/gravity_shift', control: 'adapt:architect/foundation',
    gate: 'no gravity frames', versions: ['26.3'], surfaces: ['skillMenu', 'learn'],
}
const read = (target, control) => ({ complete: true, target, control })

test('every absence row is runnable and names its gated subject and a different control', () => {
    for (const [id, value] of Object.entries(absenceTable())) {
        assert.ok(id.startsWith('absent:') && /@[\d.]+$/.test(id), id)
        assert.deepEqual(rowProblems(value), [], id)
        assert.ok(id.endsWith(`@${value.versions[0]}`), `${id} names the version it checks`)
    }
})

test('rowProblems refuses surfaces that cannot read the subject kind', () => {
    assert.match(rowProblems({ ...row, surfaces: ['buy'] }).join(), /surface buy does not read a adaptation/)
    assert.match(rowProblems({ ...row, control: row.target }).join(), /control equals target/)
    assert.match(rowProblems({ ...row, kind: 'signature', menu: 'm' }).join(), /mutate/)
})

test('item rows need the item, a give list per subject and a registry control', () => {
    const item = absenceTable()['absent:item/mixed_splash@26.3']
    assert.deepEqual(rowProblems(item), [])
    assert.match(rowProblems({ ...item, give: { target: ['mixed_splash'] } }).join(), /surface give needs give.target and give.control/)
    assert.match(rowProblems({ ...item, registry: {} }).join(), /surface registry needs registry.control/)
    assert.match(rowProblems({ ...item, surfaces: ['skillMenu'] }).join(), /unknown item surface skillMenu/)
    assert.match(rowProblems({ ...item, item: undefined }).join(), /no item/)
})

test('a row runs only on the versions it names', () => {
    assert.equal(versionProblem(row, '26.3'), null)
    assert.match(versionProblem(row, '1.21.1'), /checks Minecraft 26.3; this server runs 1.21.1/)
    assert.match(versionProblem(row, undefined), /not set/)
})

test('element ids follow the menus that list them', () => {
    assert.equal(elementId('skillMenu', 'adaptation', 'adapt:architect/foundation'), 'ada-adapt:architect/foundation')
    assert.equal(elementId('skillsMenu', 'skill', 'adapt:kinetics'), 'skill-kinetics')
    assert.equal(elementId('masterworkMenu', 'mastery', 'adapt:kinetics/pikeman'), 'entry-mastery:adapt:kinetics/pikeman')
    assert.equal(elementId('masterworkMenu', 'adaptation', 'adapt:golem/copper_frame'), 'entry-adapt:golem/copper_frame')
})

test('permission nodes are read only after the printed marker', () => {
    assert.equal(permissionNode('adapt:architect/gravity_shift'), 'adapt.use.adapt.architect.gravity_shift')
    assert.equal(printedNodes('adapt.use.adapt.old\nno marker here'.replace('marker', 'mark')), null)
    const nodes = printedNodes('[INFO]: adapt.use.adapt.stale\n[INFO]: [Adapt] Permissions: \nadapt.use.adapt.architect.foundation\nadapt.use.adapt.kinetics\n')
    assert.deepEqual([...nodes].sort(), ['adapt.use.adapt.architect.foundation', 'adapt.use.adapt.kinetics'])
})

test('absent everywhere with the control listed everywhere passes with a control the runner accepts', () => {
    const evaluation = evaluate(row, { skillMenu: read(false, true), learn: read(false, true) })
    const outcome = verdictOf(row, evaluation)
    assert.equal(outcome.status, 'pass')
    assert.equal(controlProblem(outcome.control), null)
})

test('a gated subject offered on any surface fails', () => {
    const outcome = verdictOf(row, evaluate(row, { skillMenu: read(true, true), learn: read(false, true) }))
    assert.equal(outcome.status, 'fail')
    assert.match(outcome.reason, /offered on skillMenu/)
})

test('a control missing from a surface is a setup failure, never an absence pass', () => {
    const outcome = verdictOf(row, evaluate(row, { skillMenu: read(false, false), learn: read(false, true) }))
    assert.equal(outcome.status, 'fail')
    assert.match(outcome.reason, /control adapt:architect\/foundation not offered on skillMenu/)
    assert.equal(outcome.control.setupOk, false)
    assert.notEqual(controlProblem(outcome.control), null)
})

test('an incomplete surface read fails and invalidates the control', () => {
    const outcome = verdictOf(row, evaluate(row, { skillMenu: { complete: false, reason: 'menu did not open' }, learn: read(false, true) }))
    assert.equal(outcome.status, 'fail')
    assert.match(outcome.reason, /incomplete: skillMenu/)
    assert.equal(controlOf(row, evaluate(row, { learn: read(false, true) })).setupOk, false)
})

test('absence ids are ledger mastery rows of the absence scope', { skip: !ledger && 'no ledger' }, () => {
    const ids = Object.keys(absenceTable())
    const entries = ledger.filter(entry => isAbsence(entry))
    assert.deepEqual(entries.map(entry => entry.id).sort(), [...ids].sort())
    for (const entry of entries) assert.equal(entry.kind, 'mastery')
})

test('the absence files own no existing ledger id, so adding them moves no other hash', { skip: !ledger && 'no ledger' }, () => {
    const table = absenceTable()
    const code = readFileSync(fileURLToPath(new URL('./ledger-absence.mjs', import.meta.url)), 'utf8')
    for (const entry of ledger.filter(item => !isAbsence(item))) {
        const key = caseKey(entry)
        assert.equal(jsonRow(table, key), undefined, `ledger-absence-cases.json has a row for ${entry.id}`)
        assert.ok(![`'${key}'`, `"${key}"`, `\`${key}\``].some(token => code.includes(token)), `ledger-absence.mjs quotes ${entry.id}`)
    }
})
