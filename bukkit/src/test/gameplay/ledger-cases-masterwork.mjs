import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'
import { ACTIONS, DEATH_SAVE_SLOTS, clearTagged, durability, maxLevelOf, worldMetrics, atActor, skillx } from './ledger-masterwork-actions.mjs'
import { buildSpec } from './ledger-masterwork-spec.mjs'
import { isAbsence, proveAbsence } from './ledger-absence.mjs'
// Same marker as ledger-plan.mjs ABSENT; importing ledger-plan here deadlocks its plan command, which imports this module.
const ABSENT = 'absent'

const HERE = path.dirname(fileURLToPath(import.meta.url))
const GAMEPLAY = 'bukkit/src/test/gameplay'
const MATRIX_FILE = `${GAMEPLAY}/adaptation-matrix.json`
const LANG_FILE = 'content/src/main/resources/adapt/lang/en_US.toml'
const BASE_MOVEMENT_SPEED = 0.1
const SKILL_ALIASES = { pickaxes: 'pickaxe' }

export const kinds = ['perk', 'masterwork-bonus', 'mastery', 'capstone']

export function caseFiles() {
    return ['ledger-cases-masterwork.mjs', 'ledger-masterwork-actions.mjs', 'ledger-masterwork-spec.mjs', 'ledger-masterwork-cases.json',
        'ledger-cases-adaptation.mjs', 'adaptation-matrix.json', 'ledger-absence.mjs', 'ledger-absence-cases.json'].map(file => `${GAMEPLAY}/${file}`)
}

export function defaultProject() {
    return path.resolve(HERE, '../../../..')
}

let tableCache
export function caseTable() {
    tableCache ??= JSON.parse(fs.readFileSync(path.join(HERE, 'ledger-masterwork-cases.json'), 'utf8'))
    return tableCache
}

/** A spec file override; without one the spec is read from the code (registerMastery calls and lang text). */
export function specPath(project) {
    return process.env.ADAPT_PROOF_MASTERWORK || null
}

const specCache = new Map()
export function loadSpec(project) {
    const file = specPath(project)
    const key = file ?? `code:${project}`
    if (!specCache.has(key)) {
        specCache.set(key, file ? { path: file, ...JSON.parse(fs.readFileSync(file, 'utf8')) } : { path: 'code', ...buildSpec(project) })
    }
    return specCache.get(key)
}

export function runtimeSkill(skill) {
    return SKILL_ALIASES[skill] ?? skill
}

export function normalizeName(name) {
    return String(name ?? '').toLowerCase().replace(/[^a-z0-9]+/g, '')
}

export function parseLangNames(toml) {
    const sections = new Map()
    let current = null
    for (const line of toml.split('\n')) {
        const header = /^\s*\[([^\]]+)\]\s*$/.exec(line)
        if (header) {
            current = header[1].trim()
            continue
        }
        const field = /^\s*(name|short_name)\s*=\s*"((?:[^"\\]|\\.)*)"/.exec(line)
        if (current && field) {
            const entry = sections.get(current) ?? {}
            entry[field[1] === 'name' ? 'name' : 'short'] = field[2].replace(/\\"/g, '"')
            sections.set(current, entry)
        }
    }
    return sections
}

/** Adaptation ids by lang section and by display name, read from the matrix, each class's lang key and en_US.toml. */
export function buildAdaptationIndex(project) {
    const matrix = JSON.parse(fs.readFileSync(path.join(project, MATRIX_FILE), 'utf8')).adaptations
    const lang = parseLangNames(fs.readFileSync(path.join(project, LANG_FILE), 'utf8'))
    const bySection = new Map()
    const byName = new Map()
    const skillOf = new Map()
    const requires = new Map()
    for (const adaptation of matrix) {
        const id = adaptation.name
        let source = ''
        try {
            source = fs.readFileSync(path.resolve(project, 'bukkit', adaptation.source), 'utf8')
        } catch {
            source = ''
        }
        // Classes without setLocalizationKey use their id path as the lang section.
        const section = /setLocalizationKey\("adapt\.([^"]+)"\)/.exec(source)?.[1] ?? id.slice('adapt:'.length).replace('/', '.')
        const skill = runtimeSkill(adaptation.skill)
        bySection.set(section, id)
        skillOf.set(id, skill)
        const listed = /requires\s*=\s*new ArrayList<>\(List\.of\(([^)]*)\)\)/.exec(source)?.[1] ?? ''
        requires.set(id, [...listed.matchAll(/"([^"@]+)@(\d+)"/g)].map(match => ({ id: match[1], level: Number(match[2]) })))
        const names = lang.get(section) ?? {}
        for (const name of new Set([names.name, names.short].filter(Boolean))) {
            const key = normalizeName(name)
            const list = byName.get(key) ?? []
            if (!list.some(item => item.id === id)) list.push({ id, skill })
            byName.set(key, list)
        }
    }
    return { bySection, byName, skillOf, requires, ids: new Set(skillOf.keys()) }
}

const indexCache = new Map()
export function adaptationIndex(project) {
    if (!indexCache.has(project)) indexCache.set(project, buildAdaptationIndex(project))
    return indexCache.get(project)
}

/** The adaptation id a display name or id names within {@code skill}; null when none or more than one match. */
export function resolveAdaptation(index, skill, nameOrId) {
    if (index.ids.has(nameOrId)) return nameOrId
    const matches = (index.byName.get(normalizeName(nameOrId)) ?? []).filter(item => item.skill === runtimeSkill(skill))
    return matches.length === 1 ? matches[0].id : null
}

/** The adaptation a masterwork-bonus ledger id belongs to: adapt:<lang section>/masterwork. */
export function bonusAdaptation(index, entryId) {
    const base = entryId.replace(/\/masterwork$/, '')
    if (index.ids.has(base)) return base
    return index.bySection.get(base.slice('adapt:'.length).replace('/', '.')) ?? null
}

export function findMastery(spec, id) {
    for (const skill of spec.skills ?? []) {
        const mastery = (skill.masteries ?? []).find(item => item.id === id)
        if (mastery) return { skill, mastery }
    }
    return null
}

export function findCapstone(spec, id) {
    return (spec.skills ?? []).find(skill => skill.capstone?.id === id) ?? null
}

/** Ids the build may register a spec Mastery under, most likely first. */
export function masteryCandidates(entry, specSkillId) {
    const [skill, name] = entry.id.split('.', 2)
    const snake = (name ?? '').replace(/-s-/g, 's_').replace(/-/g, '_')
    const ids = []
    if (entry.code_id) ids.push(`adapt:${entry.code_id}`)
    ids.push(`adapt:${skill}/${snake}`, `adapt:${runtimeSkill(specSkillId ?? skill)}/${snake}`, entry.id)
    return [...new Set(ids)]
}

/** The member a joint text names first (longest name wins a tie), else the first fused member. */
export function namedMember(text, fuses) {
    const lower = String(text ?? '').toLowerCase()
    let best = null
    for (const name of fuses) {
        const at = lower.indexOf(name.toLowerCase())
        if (at < 0) continue
        if (!best || at < best.at || (at === best.at && name.length > best.name.length)) best = { name, at }
    }
    return best?.name ?? fuses[0] ?? null
}

function ruleRow(rules, text) {
    for (const rule of rules ?? []) {
        if (new RegExp(rule.match, 'i').test(text ?? '')) {
            const { match, ...row } = rule
            return { ...row, rule: match }
        }
    }
    return null
}

/**
 * The effect row of an entry: a per-id override, else one built from the spec text (Masteries and capstones) or from
 * the adaptation's measured quantity (masterwork bonuses). Null when the entry has no row.
 */
export function rowFor(entry, { project = defaultProject(), table = caseTable() } = {}) {
    const override = table[entry.kind]?.[entry.id]
    if (entry.kind === 'perk') return override ? { ...override, source: 'override' } : null
    if (entry.kind === 'masterwork-bonus') {
        if (override) return { ...override, source: 'override' }
        return bonusAdaptation(adaptationIndex(project), entry.id) ? { ...table.bonusDefault, source: 'quantity' } : null
    }
    const spec = loadSpec(project)
    if (entry.kind === 'mastery') {
        const found = findMastery(spec, entry.id)
        if (!found) return override ? { ...override, source: 'override' } : null
        if (override) return { ...override, source: 'override' }
        const trigger = namedMember(found.mastery.joint, found.mastery.fuses)
        const rule = ruleRow(table.jointRules, found.mastery.joint)
        return { trigger, ...(rule ?? table.masteryDefault), source: rule ? 'joint-text' : 'member-quantity' }
    }
    if (entry.kind === 'capstone') {
        if (override) return { ...override, source: 'override' }
        const skill = findCapstone(spec, entry.id)
        if (!skill) return null
        const rule = ruleRow(table.capstoneRules, skill.capstone.upgrade)
        const perk = table.perk[`adapt:${runtimeSkill(skill.id)}/masterwork_perk`]
        if (rule && (rule.trigger || rule.steps || rule.action || perk)) {
            const base = perk ? Object.fromEntries(['trigger', 'steps', 'action', 'learn', 'level', 'give', 'setup', 'world', 'afterTicks']
                .filter(key => perk[key] !== undefined).map(key => [key, perk[key]])) : {}
            return { ...base, ...rule, source: 'upgrade-text' }
        }
        if (!perk) return null
        const checks = expandChecks(perk, {}, table).map(check => ({ ...check, op: ['less', 'ratioMax'].includes(check.op) ? check.op : 'greater' }))
        return { ...perk, pattern: undefined, checks, source: 'perk-stronger' }
    }
    return null
}

function qualify(id) {
    return String(id).includes(':') ? String(id) : `minecraft:${id}`
}

/** The probe reduced to the numbers metrics read. */
export function view(probe) {
    if (!probe || typeof probe !== 'object') return null
    const effect = {}
    const effectDuration = {}
    for (const item of probe.effects ?? []) {
        if (!item?.id) continue
        effect[qualify(item.id)] = (item.amplifier ?? 0) + 1
        effectDuration[qualify(item.id)] = item.duration ?? 0
    }
    const items = {}
    for (const slot of probe.inventory ?? []) {
        if (!slot?.id) continue
        items[qualify(slot.id)] = (items[qualify(slot.id)] ?? 0) + (slot.count ?? 0)
    }
    const attributes = probe.attributes ?? {}
    const speed = attributes['minecraft:movement_speed']
    const slowed = effect['minecraft:slowness'] > 0 || (typeof speed === 'number' && speed < BASE_MOVEMENT_SPEED - 1e-4)
    const xpLevel = probe.xpLevel ?? null
    return {
        health: probe.health ?? null,
        maxHealth: probe.maxHealth ?? null,
        food: probe.food ?? null,
        saturation: probe.saturation ?? null,
        nourish: probe.food == null ? null : probe.food + (probe.saturation ?? 0),
        xpLevel,
        xp: xpLevel == null ? null : xpLevel + (probe.xpProgress ?? 0),
        absorption: probe.absorption ?? null,
        attributes,
        effect,
        effectDuration,
        cooldowns: probe.cooldowns ?? {},
        items,
        location: probe.location ?? null,
        velocity: probe.velocity ?? null,
        slowed: slowed ? 1 : 0,
        power: probe.power ?? null,
        skills: probe.skills ?? {},
        masteryCost: probe.masteryCost ?? null,
        capstoneCost: probe.capstoneCost ?? null,
    }
}

function dig(value, keys) {
    let current = value
    for (const key of keys) {
        if (current == null) return null
        current = current[key]
    }
    return current ?? null
}

/** Horizontal distance the player moved between the two probes. */
export function displacement(before, after) {
    const a = before?.location
    const b = after?.location
    if (!a || !b) return null
    return Math.hypot(b.x - a.x, b.z - a.z)
}

/**
 * Reads observed.*, before.*, after.*, delta.* (after minus before; a missing side counts 0), world.<name> or
 * displacement.<actor|opponent> or gap.<path> from a sample.
 */
export function resolveMetric(sample, metric) {
    const [root, ...keys] = metric.split('.')
    if (root === 'observed' || root === 'world') return dig(sample[root], keys)
    if (root === 'before' || root === 'after') return dig(sample[root], keys)
    if (root === 'displacement') return displacement(sample.before?.[keys[0]], sample.after?.[keys[0]])
    // gap.<path>: horizontal distance from the actor to the probe at after.<path>, at the end of the sample.
    if (root === 'gap') return displacement(sample.after?.actor, dig(sample.after, keys))
    if (root === 'delta') {
        const after = dig(sample.after, keys)
        const before = dig(sample.before, keys)
        if (after == null && before == null) return null
        if ((after != null && typeof after !== 'number') || (before != null && typeof before !== 'number')) return null
        return (after ?? 0) - (before ?? 0)
    }
    throw new Error(`metric ${metric} must start with observed, before, after, delta, world, displacement or gap`)
}

function numeric(value) {
    return typeof value === 'number' && Number.isFinite(value)
}

function on(value) {
    return value != null && value !== false && value !== 0
}

export const RELATIONS = ['greater', 'less', 'equal', 'present', 'absent', 'ratioMax', 'ratioMin']

/** Whether {@code test} relates to {@code control} as the check says. */
export function evaluate(check, test, control) {
    const margin = check.margin ?? 0
    const tol = check.tol ?? 1e-6
    let ok
    let expected
    switch (check.op) {
        case 'greater':
            ok = numeric(test) && numeric(control) && test > control + margin
            expected = `test > control + ${margin}`
            break
        case 'less':
            ok = numeric(test) && numeric(control) && test < control - margin
            expected = `test < control - ${margin}`
            break
        case 'equal':
            ok = numeric(test) && Math.abs(test - check.value) <= tol
                && (!check.controlDiffers || (numeric(control) && Math.abs(control - check.value) > tol))
            expected = `test == ${check.value}` + (check.controlDiffers ? ` and control != ${check.value}` : '')
            break
        case 'present':
            ok = on(test) && !on(control)
            expected = 'present with, absent in control'
            break
        case 'absent':
            ok = !on(test) && on(control)
            expected = 'absent with, present in control'
            break
        case 'ratioMax':
            ok = numeric(test) && numeric(control) && control > 0 && test <= control * check.value
            expected = `test <= control * ${check.value}`
            break
        case 'ratioMin':
            ok = numeric(test) && numeric(control) && control > 0 && test >= control * check.value
            expected = `test >= control * ${check.value}`
            break
        default:
            throw new Error(`unknown relation ${check.op}`)
    }
    return { metric: check.metric, op: check.op, expected, test: test ?? null, control: control ?? null, ok: Boolean(ok) }
}

function fill(text, values) {
    return String(text).replace(/\{(\w+)\}/g, (match, key) => values[key] ?? match)
}

/** The row's checks with its placeholders filled; the row's margin applies where a check names none. */
export function expandChecks(row, values, table = caseTable()) {
    const base = row.checks ?? table.patterns[row.pattern]
    if (!base) throw new Error(`row has neither checks nor a known pattern (${row.pattern})`)
    const fields = { ...row, ...values }
    return base.map(check => ({
        ...check,
        metric: fill(check.metric, fields),
        margin: check.margin ?? row.margin ?? 0,
    }))
}

export function compare(checks, test, control) {
    return checks.map(check => {
        const result = evaluate(check, resolveMetric(test, check.metric), resolveMetric(control, check.metric))
        if (!String(check.metric).startsWith('observed')) return result
        // A member case that did not verify measured something other than its effect, so its quantity proves nothing.
        const unverified = [['test', test], ['control', control]].filter(([, sample]) => sample?.observed?.verify?.ok === false)
        if (!unverified.length) return result
        return { ...result, ok: false, expected: `${result.expected}, with both member cases verified`,
            unverified: unverified.map(([name, sample]) => `${name}: ${sample.observed.verify.message ?? 'not verified'}`) }
    })
}

/** The steps a row runs; a row without steps is one step. */
export function stepsOf(row) {
    if (row.steps) return row.steps
    return [{ ...row, action: row.action ?? 'measure' }]
}

/** One reply's outcome word: the enum the fixture reports, or the error text. */
export function outcome(record) {
    if (!record) return ''
    if (record.error) return String(record.error).toUpperCase()
    const reply = record.reply
    if (typeof reply === 'string') return reply.toUpperCase()
    const word = reply?.result ?? reply?.refused ?? reply?.purchase ?? reply?.outcome ?? reply?.status ?? reply?.reason
    return word == null ? '' : String(word).toUpperCase()
}

export function unknownOutcome(record) {
    return /UNAVAILABLE|UNKNOWN|NOT FOUND|NO SUCH|NOT REGISTERED|NO MASTERY|NO CAPSTONE/.test(outcome(record))
}

function playerName(who) {
    return who?.bot?.username ?? who?.username ?? who?.name ?? String(who)
}

function masterworkLevel() {
    return Number(process.env.ADAPT_PROOF_MASTERWORK_LEVEL || 20)
}

function startRun(entry, ctx) {
    const run = {
        entry,
        ctx,
        index: adaptationIndex(ctx.project ?? defaultProject()),
        player: playerName(ctx.actor),
        opponent: playerName(ctx.opponent),
        commands: [],
        assertions: [],
        samples: {},
        raw: {},
        controls: new Map(),
    }
    run.qa = (verb, ...args) => qa(run, verb, ...args)
    return run
}

async function qa(run, verb, ...args) {
    const fn = run.ctx.qa?.[verb]
    if (typeof fn !== 'function') throw new Error(`ledger-qa client has no ${verb}()`)
    const record = { verb, args }
    try {
        record.reply = await fn.call(run.ctx.qa, ...args)
    } catch (error) {
        record.error = String(error?.message ?? error)
    }
    run.commands.push(record)
    return record
}

function assertThat(run, name, ok, details = {}) {
    run.assertions.push({ name, ok: Boolean(ok), ...details })
    return Boolean(ok)
}

function errorsSince(ctx) {
    try {
        return ctx.errorsSince?.() ?? []
    } catch (error) {
        return [`errorsSince failed: ${error?.message ?? error}`]
    }
}

function finish(run, extra = {}) {
    const failed = run.assertions.filter(item => !item.ok)
    const status = run.assertions.length > 0 && failed.length === 0 ? 'pass' : 'fail'
    const evidence = {
        id: run.entry.id,
        kind: run.entry.kind,
        ...extra,
        ...(run.control ? { control: run.control } : {}),
        assertions: run.assertions,
        samples: run.samples,
        commands: run.commands,
        serverErrors: errorsSince(run.ctx),
    }
    if (status === 'fail') {
        evidence.reason = failed.map(item => item.name).join('; ') || 'no assertion ran'
        evidence.probes = run.raw
    }
    return { status, evidence }
}

function failNow(run, reason, extra = {}) {
    assertThat(run, reason, false)
    return finish(run, extra)
}

function blocked(run, reason, extra = {}) {
    return {
        status: 'blocked',
        evidence: { id: run.entry.id, kind: run.entry.kind, reason, ...extra, commands: run.commands, serverErrors: errorsSince(run.ctx) },
    }
}

async function probe(run, who, label) {
    const record = await qa(run, 'probe', who)
    if (label) run.raw[label] = record.reply ?? record.error
    return view(record.reply)
}

function skillState(state, skill) {
    const skills = state?.skills ?? {}
    return skills[skill] ?? skills[`adapt:${skill}`] ?? null
}

function knowledgeOf(state, skill) {
    return skillState(state, skill)?.knowledge ?? null
}

function holds(list, ids) {
    return (list ?? []).some(item => ids.includes(String(item)) || ids.includes(`adapt:${item}`))
}

let adaptationCases
async function measureAdaptation(ctx, id, options) {
    if (typeof ctx.measureAdaptation === 'function') return ctx.measureAdaptation(ctx, id, options)
    adaptationCases ??= await import('./ledger-cases-adaptation.mjs')
    if (typeof adaptationCases.measureAdaptation !== 'function') {
        throw new Error('ledger-cases-adaptation.mjs does not export measureAdaptation')
    }
    return adaptationCases.measureAdaptation(ctx, id, options)
}

/** Runs every masterwork case in the fixture arena, not at the overworld spawn, whose biome changes per server. */
export async function setup(ctx) {
    adaptationCases ??= await import('./ledger-cases-adaptation.mjs')
    await adaptationCases.enterArena(ctx)
}

class Inapplicable extends Error {}

async function measureStep(run, step, label) {
    const level = step.level === 'max' ? await maxLevelOf(run, step.trigger) : step.level ?? 1
    const measured = await measureAdaptation(run.ctx, step.trigger, {
        level, label, unlearned: run.controls.get(step.trigger), preserve: true, keepLearned: true,
    })
    if (measured?.applicable === false) throw new Inapplicable(`${step.trigger}: ${measured.reason}`)
    if (measured?.control) run.controls.set(step.trigger, measured.control)
    return {
        level, maxLevel: measured?.maxLevel ?? null, quantity: measured?.observed?.quantity ?? null,
        kind: measured?.observed?.kind ?? null, result: measured?.observed?.result ?? null,
        measurements: measured?.observed?.measurements ?? null, verify: measured?.verify ?? null, errors: measured?.errors ?? [],
    }
}

async function snapshot(run, label, row = {}) {
    const issued = run.commands.length
    const state = { actor: await probe(run, run.player, `${label}.actor`), opponent: await probe(run, run.opponent, `${label}.opponent`) }
    if (row.targets?.length) {
        state.target = {}
        for (const selector of row.targets) {
            // {opponent} and {player} name a player; the key drops the braces so a metric can name it.
            const key = selector.replace(/[{}]/g, '')
            const named = selector.replace(/\{opponent\}/g, run.opponent).replace(/\{player\}/g, run.player)
            const record = await qa(run, 'target', run.player, named)
            run.raw[`${label}.target.${key}`] = record.reply ?? record.error
            state.target[key] = targetView(record.reply)
        }
    }
    if (row.golems) {
        const record = await qa(run, 'golem', run.player, 'snapshot')
        run.raw[`${label}.golems`] = record.reply ?? record.error
        state.golems = golemView(record.reply)
    }
    // Probe calls that errored, kept off the metric paths: an absent reading is only an observed absence when none did.
    Object.defineProperty(state, 'errors', { value: run.commands.slice(issued).filter(record => record.error).map(record => `${record.verb}: ${record.error}`) })
    return state
}

/** A target probe reduced like a player probe, plus its adaptation marks and whether it was found alive. */
export function targetView(reply) {
    if (!reply?.found) return { found: 0 }
    return { ...view(reply), found: 1, dead: reply.dead ? 1 : 0, marks: reply.marks ?? {} }
}

/** The golem snapshot with the first golem and node lifted out, and totals the joint effects change. */
export function golemView(reply) {
    const golems = reply?.golems ?? []
    const nodes = reply?.nodes ?? []
    return {
        golems,
        nodes,
        golem: golems[0] ?? null,
        node: nodes[0] ?? null,
        golemEffect: Object.fromEntries((golems[0]?.effects ?? []).map(effect => [qualify(effect.id), (effect.amplifier ?? 0) + 1])),
        count: golems.length,
        carried: golems.reduce((sum, golem) => sum + (golem.carried ?? 0), 0),
        held: nodes.reduce((sum, node) => sum + (node.held ?? 0), 0),
    }
}

/** Runs the row's setup, steps and world queries once and keeps both players' state around them. */
async function sample(run, row, label, levelShift = 0) {
    // row.config: [[owner, field, value], ...] set live for this sample only, restored after its cleanup.
    for (const [owner, field, value] of row.config ?? []) await skillx(run, 'config', owner, field, value)
    try {
        return await sampleOnce(run, row, label, levelShift)
    } finally {
        if (row.config?.length) await skillx(run, 'restore')
    }
}

async function sampleOnce(run, row, label, levelShift) {
    for (const command of row.setup ?? []) await atActor(run, command)
    for (const item of row.give ?? []) await qa(run, 'give', run.player, item.item, item.amount ?? 1)
    if (row.golems) await qa(run, 'golem', run.player, 'clear')
    for (const call of Array.isArray(row.golems) ? row.golems : []) await qa(run, 'golem', run.player, ...call)
    if (row.settleTicks) await run.ctx.actor.bot.waitForTicks(row.settleTicks)
    const before = await snapshot(run, `${label}.before`, row)
    const steps = []
    for (const [i, step] of stepsOf(row).entries()) {
        const action = step.action ?? 'measure'
        if (action === 'measure') {
            steps.push(await measureStep(run, { ...step, level: shift(step.level, levelShift) }, steps.length ? `${label}#${i + 1}` : label))
        } else if (ACTIONS[action]) {
            steps.push(await ACTIONS[action](run, step))
        } else {
            throw new Error(`unknown action ${action}`)
        }
    }
    if (row.afterTicks) await run.ctx.actor.bot.waitForTicks(row.afterTicks)
    const world = await worldMetrics(run, row.world)
    const after = await snapshot(run, `${label}.after`, row)
    const fired = await firedStamps(run)
    if (row.golems) await qa(run, 'golem', run.player, 'clear')
    if (row.setup || row.world || row.golems) await clearTagged(run)
    for (const command of row.cleanup ?? []) await atActor(run, command)
    const last = steps.at(-1) ?? {}
    const sections = ['actor', 'opponent', ...(row.targets?.length ? ['target'] : []), ...(row.golems ? ['golems'] : [])]
    const result = { label, observed: { ...last, steps }, world: world.values, worldLines: world.lines, fired, before, after, sections }
    run.samples[label] = result
    return result
}

function shift(level, by) {
    if (!by) return level
    return (typeof level === 'number' ? level : 1) + by
}

/** A clean actor and opponent, the skill at the masterwork level, knowledge set and adaptations learned. */
async function prepare(run, { row, skill, knowledge, learn = [] }) {
    await qa(run, 'reset', run.player)
    await qa(run, 'reset', run.opponent)
    // Each sample starts off cooldown: an earlier sample's use (Stop the Clock, a death save) would refuse this one.
    if (typeof run.ctx.qa?.cooldowns === 'function') await qa(run, 'cooldowns', run.player)
    if (run.ctx.context) for (const slot of DEATH_SAVE_SLOTS) await durability(run, 'deathsave', slot)
    await qa(run, 'skill', run.player, skill, masterworkLevel())
    await primeControls(run, row)
    if (knowledge != null) await qa(run, 'knowledge', run.player, skill, knowledge)
    run.learned = learn.map(item => item.id)
    const plan = await withRequirements(run, learn)
    const skills = new Set([skill])
    for (const item of plan) {
        const other = run.index?.skillOf.get(item.id)
        if (other && !skills.has(other)) {
            skills.add(other)
            await qa(run, 'skill', run.player, other, masterworkLevel())
        }
    }
    if (plan.length > 3) await qa(run, 'power', run.player, plan.length + 2)
    for (const item of plan) await qa(run, 'learn', run.player, item.id, item.level)
}

/**
 * Runs each measured member's unlearned control once, before anything is learned: measured later beside its learned
 * partners, the control would see their effects and stop being a control.
 */
async function primeControls(run, row) {
    for (const step of row ? stepsOf(row) : []) {
        if ((step.action ?? 'measure') !== 'measure' || !step.trigger || run.controls.has(step.trigger)) continue
        const measured = await measureAdaptation(run.ctx, step.trigger, { level: 0, label: 'unlearned control', preserve: true })
        if (measured?.applicable === false) throw new Inapplicable(`${step.trigger}: ${measured.reason}`)
        if (measured?.control) run.controls.set(step.trigger, measured.control)
    }
}

/** The learn list with every config `requires` entry learned first, at the higher of the two levels asked. */
export async function withRequirements(run, learn) {
    const levels = new Map()
    const order = []
    const visit = async (id, level, depth) => {
        if (depth > 8) return
        for (const need of run.index?.requires.get(id) ?? []) await visit(need.id, need.level, depth + 1)
        if (!levels.has(id)) order.push(id)
        levels.set(id, Math.max(levels.get(id) ?? 0, level))
    }
    for (const item of learn) {
        await visit(item.id, item.level === 'max' ? await maxLevelOf(run, item.id) : item.level ?? 1, 0)
    }
    return order.map(id => ({ id, level: levels.get(id) }))
}

/** Last-fired ticks of the learned adaptations, so a failed sample shows which member never fired. */
async function firedStamps(run) {
    const stamps = {}
    for (const id of run.learned ?? []) {
        try {
            stamps[id] = (await qa(run, 'fired', run.player, id)).reply?.fired ?? null
        } catch (error) {
            stamps[id] = String(error?.message ?? error)
        }
    }
    return stamps
}

async function masterworkOn(run, skill) {
    const record = await qa(run, 'masterwork', run.player, skill, 'on')
    const word = outcome(record)
    const ok = (word.includes('MASTERWORKED') && !word.includes('ALREADY') && !word.includes('UN')) || record.reply?.masterworked === true
    assertThat(run, `masterwork ${skill} succeeds`, ok, { outcome: word })
    return ok
}

/** The skill's masterwork state read back from both snapshots of a sample: the bonus is only measured while it is held. */
export function assertMasterworkHeld(run, skill, sample, expected) {
    const read = name => sample?.[name]?.actor?.skills?.[skill]?.masterworked ?? null
    const before = read('before')
    const after = read('after')
    assertThat(run, `${sample?.label ?? 'sample'}: ${skill} masterworked is ${expected} before and after`,
        before === expected && after === expected, { before, after })
}

/** Resolves every display name a row names (trigger, step triggers, learn) to adaptation ids of {@code skill}. */
export function resolveRow(index, skill, row) {
    const missing = []
    const id = name => {
        if (!name) {
            missing.push('(no trigger)')
            return null
        }
        const found = resolveAdaptation(index, skill, name)
        if (!found) missing.push(name)
        return found
    }
    const steps = stepsOf(row).map(step => ((step.action ?? 'measure') === 'measure' ? { ...step, trigger: id(step.trigger) } : step))
    const learn = (row.learn ?? []).map(name => id(name))
    const resolved = { ...row, steps, trigger: steps.find(step => (step.action ?? 'measure') === 'measure')?.trigger ?? null }
    delete resolved.action
    return { row: resolved, learn: learn.filter(Boolean), missing }
}

function learnItems(ids, level) {
    return [...new Set(ids.filter(Boolean))].map(id => ({ id, level }))
}

function checkResults(run, label, checks, test, control) {
    for (const check of checks) {
        assertThat(run, `${label}: ${check.metric} ${check.expected}`, check.ok, { test: check.test, control: check.control })
    }
    run.control = controlEvidence(checks, test, control, label)
}

function sameValue(a, b) {
    if (typeof a === 'number' && typeof b === 'number') return Math.abs(a - b) <= 1e-9
    return JSON.stringify(a ?? null) === JSON.stringify(b ?? null)
}

const failedStep = step => {
    const result = step?.result
    return Boolean(result && typeof result === 'object' && !Array.isArray(result) && ('attemptFailed' in result || result.error != null))
}

/** True when the control sample was taken in full: its before and after snapshots exist and no measured step reports a failed trigger. */
export function sampleSetupOk(sample) {
    return Boolean(sample?.label && sample.before && sample.after) && !(sample.observed?.steps ?? []).some(failedStep)
}

/**
 * The snapshot proof behind an 'absent' reading of `metric` in `sample` (controlProblem's control.snapshots[side]): ok when every
 * snapshot the metric reads was taken without a probe error (and a measured step did not fail), complete when the sample has
 * before and after and every section its setup asked for, required = those sections plus the metric's parent path, fields = the
 * required paths actually present.
 */
export function absenceProof(sample, metric) {
    const [root, ...keys] = String(metric).split('.')
    const read = ['delta', 'displacement', 'gap'].includes(root) ? ['before', 'after'] : [root]
    const snapshots = read.filter(name => name === 'before' || name === 'after')
    const sections = sample?.sections ?? []
    const parent = root === 'displacement' ? keys.slice(0, 1) : keys.slice(0, -1)
    const required = [...new Set([...snapshots.flatMap(name => sections.map(section => `${name}.${section}`)),
        ...read.map(name => [name, ...parent].join('.'))])]
    const fields = required.filter(path => dig(sample, path.split('.')) !== null)
    const steps = sample?.observed?.steps ?? []
    const ok = read.every(name => sample?.[name] != null)
        && snapshots.every(name => Array.isArray(sample[name].errors) && sample[name].errors.length === 0)
        && (!read.includes('observed') || (!failedStep({ result: sample.observed }) && !steps.some(failedStep)))
    const complete = Boolean(sample?.label && sample.before && sample.after) && sections.length > 0
        && ['before', 'after'].every(name => sections.every(section => sample[name][section] != null))
    return { ok, complete, required, fields, sample: sample?.label ?? null }
}

/**
 * evidence.control for a compared pair of samples. measure is one passing check's metric (the first whose test and control
 * values differ, else the first passing one); positive and negative are that metric's observed values in the test and control
 * samples ('absent' when a fully taken sample has no such reading). differs needs both samples' setup to have completed and
 * both values to be observed.
 */
export function controlEvidence(checks, test, control, label) {
    const values = side => Object.fromEntries(checks.map(check => [check.metric, check[side] ?? null]))
    const present = value => value !== null && value !== undefined
    const testOk = sampleSetupOk(test)
    const controlOk = sampleSetupOk(control)
    const setupOk = testOk && controlOk
    // A metric missing from a snapshot that was really taken is an observed absence (no such effect, entity or block), not a missing reading.
    const reading = (value, taken) => (present(value) ? value : taken ? ABSENT : null)
    const passing = checks.filter(check => check.ok)
    const chosen = passing.find(check => !sameValue(reading(check.test, testOk), reading(check.control, controlOk))) ?? passing[0] ?? checks[0]
    const positive = reading(chosen?.test, testOk)
    const negative = reading(chosen?.control, controlOk)
    return {
        ran: Boolean(control?.label),
        setupOk,
        measure: chosen?.metric ?? null,
        positive,
        negative,
        differs: setupOk && Boolean(chosen?.ok) && present(positive) && present(negative) && !sameValue(positive, negative),
        comparison: label,
        positiveSample: test?.label ?? null,
        negativeSample: control?.label ?? null,
        values: { positive: values('test'), negative: values('control') },
        ...(positive === ABSENT || negative === ABSENT ? { snapshots: {
            ...(positive === ABSENT ? { positive: absenceProof(test, chosen.metric) } : {}),
            ...(negative === ABSENT ? { negative: absenceProof(control, chosen.metric) } : {}),
        } } : {}),
    }
}

function noRow(run) {
    return failNow(run, `no effect case for ${run.entry.id}`)
}

async function guard(run, body) {
    try {
        return await body()
    } catch (error) {
        if (error instanceof Inapplicable) return blocked(run, error.message)
        throw error
    }
}

async function levelOf(run, id, level) {
    if (level === 'max') return maxLevelOf(run, id)
    return level ?? 1
}

/**
 * The learned set one level above {@code learned} where each adaptation allows it, so a control without the masterwork
 * acts at the level the masterwork's bonus level gives the test. {@code shift} is 1 when the measured trigger was raised.
 */
async function raised(run, learned, trigger) {
    const items = []
    let shift = 0
    let capped = []
    for (const item of learned) {
        const level = await levelOf(run, item.id, item.level)
        const max = await maxLevelOf(run, item.id)
        if (level + 1 <= max) {
            items.push({ id: item.id, level: level + 1 })
            if (item.id === trigger) shift = 1
        } else {
            items.push({ id: item.id, level })
            capped.push(item.id)
        }
    }
    return { learn: items, shift, capped }
}

async function proveBonus(entry, ctx) {
    const run = startRun(entry, ctx)
    const project = ctx.project ?? defaultProject()
    const raw = rowFor(entry, { project })
    if (!raw) return noRow(run)
    const index = adaptationIndex(project)
    const adaptation = bonusAdaptation(index, entry.id)
    if (!adaptation) return failNow(run, `cannot map ${entry.id} to an adaptation id`)
    const skill = runtimeSkill(index.skillOf.get(adaptation) ?? entry.skill)
    const { row, learn, missing } = resolveRow(index, skill, { trigger: adaptation, ...raw })
    if (missing.length) return failNow(run, `row names no adaptation of ${skill}: ${missing.join(', ')}`)
    const checks = expandChecks(row, { adaptation: row.trigger ?? adaptation })
    const learned = learnItems([adaptation, ...learn, ...row.steps.map(step => step.trigger)], row.level ?? 1)

    return guard(run, async () => {
        const matched = await raised(run, learned, row.trigger)
        await prepare(run, { row, skill, learn: matched.learn })
        const control = await sample(run, row, 'not-masterworked-next-level', matched.shift)
        await prepare(run, { row, skill, learn: learned })
        if (!(await masterworkOn(run, skill))) return finish(run, { adaptation, row })
        const test = await sample(run, row, 'masterworked')
        assertMasterworkHeld(run, skill, test, true)
        assertMasterworkHeld(run, skill, control, false)
        checkResults(run, 'masterworked vs one level higher without the masterwork', compare(checks, test, control), test, control)
        return finish(run, {
            adaptation, row, source: raw.source,
            controlDescription: 'not masterworked, every learned adaptation one level higher where its max allows, so the +1 bonus level alone cannot pass',
            cappedAtMax: matched.capped,
        })
    })
}

function mutationPartner(ctx, skill) {
    for (const id of ctx.ledger?.keys?.() ?? []) {
        const match = /^adapt:mutated\/([^/]+)\/adapt\/([^/]+)$/.exec(id)
        if (match && runtimeSkill(match[1]) === skill) return match[2]
    }
    return null
}

/** A skill held in a mutation cannot be masterworked. */
async function proveExclusivity(run, skill) {
    const partner = mutationPartner(run.ctx, skill)
    if (!partner) return { exercised: false, reason: `no mutation pair with lead ${skill} in the ledger` }
    await qa(run, 'reset', run.player)
    await qa(run, 'skill', run.player, skill, masterworkLevel())
    await qa(run, 'skill', run.player, partner, masterworkLevel())
    const mutate = await qa(run, 'mutate', run.player, skill, partner)
    if (mutate.error || mutate.reply?.ok === false) return { exercised: false, partner, reason: `mutate refused: ${outcome(mutate)}` }
    const masterwork = await qa(run, 'masterwork', run.player, skill, 'on')
    assertThat(run, `masterwork of ${skill} refused while it is in a mutation with ${partner}`, outcome(masterwork).includes('MUTATED'),
        { outcome: outcome(masterwork) })
    return { exercised: true, partner, outcome: outcome(masterwork) }
}

async function provePerk(entry, ctx) {
    const run = startRun(entry, ctx)
    const raw = rowFor(entry, { project: ctx.project ?? defaultProject() })
    if (!raw) return noRow(run)
    const index = adaptationIndex(ctx.project ?? defaultProject())
    const skill = runtimeSkill(entry.skill)
    const { row, learn, missing } = resolveRow(index, skill, raw)
    if (missing.length) return failNow(run, `row names no adaptation of ${skill}: ${missing.join(', ')}`)
    const checks = expandChecks(row, { adaptation: row.trigger ?? '' })
    const learned = learnItems([...learn, ...row.steps.map(step => step.trigger)], row.level ?? 1)

    return guard(run, async () => {
        const matched = await raised(run, learned, row.trigger)
        await prepare(run, { row, skill, learn: matched.learn })
        const early = await qa(run, 'perk', run.player, skill, entry.id)
        assertThat(run, 'the perk is not active before the masterwork', early.reply?.active === false || /NOT_MASTERWORKED/.test(outcome(early)),
            { outcome: outcome(early), active: early.reply?.active ?? null })
        const control = await sample(run, row, 'not-masterworked-next-level', matched.shift)

        await prepare(run, { row, skill, learn: learned })
        if (!(await masterworkOn(run, skill))) return finish(run, { row })
        const held = await qa(run, 'perk', run.player, skill, entry.id)
        assertThat(run, 'the perk is active on the masterworked skill', held.reply?.active === true, { outcome: outcome(held) })
        const test = await sample(run, row, 'masterworked')
        checkResults(run, 'perk with the masterwork vs the same trigger without it', compare(checks, test, control), test, control)
        const exclusivity = await proveExclusivity(run, skill)
        return finish(run, { row, exclusivity, cappedAtMax: matched.capped })
    })
}

async function buyMastery(run, candidates, verb = 'buy') {
    let last = null
    for (const id of candidates) {
        last = await qa(run, 'mastery', run.player, id, verb)
        if (!unknownOutcome(last)) return { id, record: last }
    }
    return { id: null, record: last }
}

function costOf(state, field, fallback) {
    return numeric(state?.[field]) ? state[field] : fallback
}

async function proveMastery(entry, ctx) {
    const run = startRun(entry, ctx)
    const project = ctx.project ?? defaultProject()
    const spec = loadSpec(project)
    const found = findMastery(spec, entry.id)
    if (!found) return blocked(run, `mastery ${entry.id} is not in the masterwork spec ${spec.path}`)
    const skill = runtimeSkill(found.skill.id)
    const index = adaptationIndex(project)
    const members = found.mastery.fuses.map(name => ({ name, id: resolveAdaptation(index, skill, name) }))
    const raw = rowFor(entry, { project })
    const resolved = raw ? resolveRow(index, skill, raw) : null
    const row = resolved?.row
    const learn = learnItems([...members.map(item => item.id), ...(resolved?.learn ?? [])], row?.level ?? 1)
    const candidates = masteryCandidates(entry, found.skill.id)
    const knowledge = 100

    return guard(run, async () => {
        await prepare(run, { row, skill, knowledge, learn })
        const early = await buyMastery(run, candidates)
        if (!early.id) return blocked(run, `mastery ${entry.id} is not registered in this build`, { candidates, outcome: outcome(early.record) })
        const masteryId = early.id
        assertThat(run, 'buy before masterwork is refused as NOT_MASTERWORKED', outcome(early.record).includes('NOT_MASTERWORKED'),
            { outcome: outcome(early.record) })
        assertThat(run, 'every fused adaptation name maps to an adaptation id', members.every(item => item.id), { members })
        if (!row) return failNow(run, `no effect case for ${entry.id}`, { masteryId, members })
        if (resolved.missing.length) return failNow(run, `row names no adaptation of ${skill}: ${resolved.missing.join(', ')}`, { members })
        const checks = expandChecks(row, { adaptation: row.trigger ?? '' })

        // row.baselineChecks: checks on one more sample taken before the masterwork, e.g. `equal` on the plain member.
        const baseline = row.baselineChecks ? await sample(run, row, 'unmasterworked') : null
        const baselineResults = baseline ? compare(expandChecks({ checks: row.baselineChecks }, {}), baseline, {}) : []
        for (const check of baselineResults) {
            assertThat(run, `unmasterworked baseline: ${check.metric} ${check.expected}`, check.ok, { test: check.test })
        }
        if (!(await masterworkOn(run, skill))) return finish(run, { masteryId, members })
        const control = await sample(run, row, 'masterworked-without-mastery')

        await prepare(run, { row, skill, knowledge, learn })
        if (!(await masterworkOn(run, skill))) return finish(run, { masteryId, members })
        const before = await probe(run, run.player, 'buy.before')
        const cost = costOf(before, 'masteryCost', 20)
        const buy = await qa(run, 'mastery', run.player, masteryId, 'buy')
        const after = await probe(run, run.player, 'buy.after')
        const k0 = buy.reply?.knowledgeBefore ?? knowledgeOf(before, skill)
        const k1 = buy.reply?.knowledge ?? knowledgeOf(after, skill)
        assertThat(run, 'buy after masterwork succeeds', outcome(buy) === 'BOUGHT', { outcome: outcome(buy) })
        assertThat(run, `buy spends exactly ${cost} knowledge`, numeric(k0) && numeric(k1) && k0 - k1 === cost, { before: k0, after: k1, cost })
        assertThat(run, 'bought Mastery is listed on the skill', holds(skillState(after, skill)?.masteries, [masteryId, entry.id, masteryId.replace(/^adapt:/, '')]),
            { masteries: skillState(after, skill)?.masteries ?? null })
        const learnedMembers = members.filter(item => item.id).length
        const used0 = before?.power?.used
        const used1 = after?.power?.used
        if (learnedMembers >= 2) {
            assertThat(run, `bought Mastery holds its ${learnedMembers} learned members in one power slot`, numeric(used0) && numeric(used1) && used1 < used0,
                { usedBefore: used0, usedAfter: used1, members: learnedMembers })
        }

        const test = await sample(run, row, 'masterworked-with-mastery')
        checkResults(run, 'joint effect vs unbought Mastery', compare(checks, test, control), test, control)
        if (baseline) run.control.baseline = { sample: baseline.label, values: Object.fromEntries(baselineResults.map(check => [check.metric, check.test ?? null])) }

        const names = [masteryId, entry.id, masteryId.replace(/^adapt:/, '')]
        const beforeReset = knowledgeOf(await probe(run, run.player, 'reset.before'), skill)
        const reset = await qa(run, 'mastery', run.player, masteryId, 'reset')
        const afterReset = await probe(run, run.player, 'reset.after')
        assertThat(run, `mastery reset refunds ${cost} knowledge and drops the Mastery`,
            !reset.error && (reset.reply?.knowledge ?? NaN) - (reset.reply?.knowledgeBefore ?? NaN) === cost && reset.reply?.refund === cost
                && !holds(skillState(afterReset, skill)?.masteries, names),
            { before: reset.reply?.knowledgeBefore ?? beforeReset, after: reset.reply?.knowledge ?? null, cost, refund: reset.reply?.refund ?? null })

        await qa(run, 'mastery', run.player, masteryId, 'buy')
        const beforeOff = knowledgeOf(await probe(run, run.player, 'unmasterwork.before'), skill)
        const off = await qa(run, 'masterwork', run.player, skill, 'off')
        const released = await probe(run, run.player, 'unmasterwork.after')
        assertThat(run, `undoing the masterwork returns the ${cost} Mastery knowledge`,
            (off.reply?.knowledge ?? NaN) - (off.reply?.knowledgeBefore ?? NaN) === cost && !holds(skillState(released, skill)?.masteries, names),
            { before: off.reply?.knowledgeBefore ?? beforeOff, after: off.reply?.knowledge ?? null, cost })
        return finish(run, { masteryId, members, row, source: raw.source, cost })
    })
}

async function proveCapstone(entry, ctx) {
    const run = startRun(entry, ctx)
    const project = ctx.project ?? defaultProject()
    const spec = loadSpec(project)
    const specSkill = findCapstone(spec, entry.id)
    if (!specSkill) return blocked(run, `capstone ${entry.id} is not in the masterwork spec ${spec.path}`)
    const skill = runtimeSkill(specSkill.id)
    const index = adaptationIndex(project)
    const raw = rowFor(entry, { project })
    const resolved = raw ? resolveRow(index, skill, raw) : null
    const row = resolved?.row
    const masteries = specSkill.masteries ?? []
    const memberIds = masteries.flatMap(item => item.fuses.map(name => resolveAdaptation(index, skill, name)))
    const learn = learnItems([...memberIds, ...(resolved?.learn ?? []), ...(row?.steps ?? []).map(step => step.trigger)], row?.level ?? 1)
    const perkId = `adapt:${skill}/masterwork_perk`
    const knowledge = masteries.length * 20 + 30 + 50

    return guard(run, async () => {
        await prepare(run, { row, skill, knowledge, learn })
        if (!(await masterworkOn(run, skill))) return finish(run)
        const early = await qa(run, 'capstone', run.player, skill, 'buy')
        if (unknownOutcome(early)) return blocked(run, `capstone of ${skill} is not registered in this build`, { outcome: outcome(early) })
        assertThat(run, 'capstone refused with no Mastery bought (MASTERIES_MISSING)', outcome(early).includes('MASTERIES_MISSING'),
            { outcome: outcome(early) })

        const ids = []
        for (const mastery of masteries) {
            const bought = await buyMastery(run, masteryCandidates({ id: mastery.id, code_id: mastery.code_id ?? run.ctx.ledger?.get?.(mastery.id)?.code_id }, specSkill.id))
            ids.push({ spec: mastery.id, id: bought.id, outcome: outcome(bought.record) })
            if (ids.length === masteries.length - 1) {
                const partial = await qa(run, 'capstone', run.player, skill, 'buy')
                assertThat(run, 'capstone still refused with one Mastery missing', outcome(partial).includes('MASTERIES_MISSING'),
                    { outcome: outcome(partial) })
            }
        }
        if (ids.some(item => !item.id)) {
            return blocked(run, `Masteries of ${skill} not registered in this build: ${ids.filter(item => !item.id).map(item => item.spec).join(', ')}`, { masteries: ids })
        }
        assertThat(run, 'every Mastery of the skill is bought', ids.every(item => item.outcome === 'BOUGHT'), { masteries: ids })
        if (!row) return failNow(run, `no effect case for ${entry.id}`, { masteries: ids })
        if (resolved.missing.length) return failNow(run, `row names no adaptation of ${skill}: ${resolved.missing.join(', ')}`)
        const checks = expandChecks(row, { adaptation: row.trigger ?? '' })
        const perk = await qa(run, 'perk', run.player, skill, perkId)
        assertThat(run, 'the perk is active with every Mastery bought', perk.reply?.active === true, { outcome: outcome(perk) })
        const control = await sample(run, row, 'plain-perk')

        await prepare(run, { row, skill, knowledge, learn })
        if (!(await masterworkOn(run, skill))) return finish(run, { masteries: ids })
        for (const item of ids) await qa(run, 'mastery', run.player, item.id, 'buy')
        const before = await probe(run, run.player, 'capstone.before')
        const cost = costOf(before, 'capstoneCost', 30)
        const buy = await qa(run, 'capstone', run.player, skill, 'buy')
        const after = await probe(run, run.player, 'capstone.after')
        const k0 = buy.reply?.knowledgeBefore ?? knowledgeOf(before, skill)
        const k1 = buy.reply?.knowledge ?? knowledgeOf(after, skill)
        assertThat(run, 'capstone bought once every Mastery is held', outcome(buy) === 'BOUGHT', { outcome: outcome(buy) })
        assertThat(run, `capstone spends exactly ${cost} knowledge`, numeric(k0) && numeric(k1) && k0 - k1 === cost, { before: k0, after: k1, cost })
        assertThat(run, 'capstone is listed on the skill', Boolean(skillState(after, skill)?.capstone), { capstone: skillState(after, skill)?.capstone ?? null })
        const test = await sample(run, row, 'upgraded-perk')
        checkResults(run, 'capstone perk vs plain perk', compare(checks, test, control), test, control)
        return finish(run, { masteries: ids, row, source: raw.source, cost })
    })
}

export async function prove(entry, ctx) {
    if (isAbsence(entry)) return proveAbsence(entry, ctx)
    switch (entry.kind) {
        case 'masterwork-bonus':
            return proveBonus(entry, ctx)
        case 'perk':
            return provePerk(entry, ctx)
        case 'mastery':
            return proveMastery(entry, ctx)
        case 'capstone':
            return proveCapstone(entry, ctx)
        default:
            throw new Error(`ledger-cases-masterwork does not prove kind ${entry.kind}`)
    }
}

export async function teardown(ctx) {
    if (ctx?.context && !ctx.context.signal?.aborted) {
        try {
            await clearTagged({ ctx })
        } catch {
            // Server already gone.
        }
    }
}
