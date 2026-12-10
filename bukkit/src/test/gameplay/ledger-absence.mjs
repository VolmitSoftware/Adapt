import fs from 'node:fs'
import path from 'node:path'
import { randomBytes } from 'node:crypto'
import { fileURLToPath } from 'node:url'
import { fixtureJson } from './fixture-json.mjs'
import { playerName } from './ledger-qa.mjs'

/**
 * Absence checks: content a platform or Minecraft version leaves out (an engine feature Bukkit lacks, an item, entity or
 * attribute the version lacks) must be offered nowhere there. One row per gated thing and version in
 * ledger-absence-cases.json; the row names a control of the same kind that the same server does offer, and every surface
 * is read once for both, so the paired control is the control subject listed where the gated one is not.
 */

const HERE = path.dirname(fileURLToPath(import.meta.url))
export const ABSENCE_FILE = 'bukkit/src/test/gameplay/ledger-absence-cases.json'
export const ABSENCE_PREFIX = 'absent:'

/** What each surface reads; a surface applies only to the subject kinds listed. */
export const SURFACES = Object.freeze({
    skillMenu: ['adaptation', 'signature'],
    skillsMenu: ['skill'],
    masterworkMenu: ['adaptation', 'mastery'],
    learn: ['adaptation', 'signature'],
    buy: ['mastery'],
    permissions: ['adaptation', 'skill'],
})

const MAX_PAGES = 12
const HOLD_NONE = /can hold no adaptation/

let tableCache
export function absenceTable() {
    tableCache ??= JSON.parse(fs.readFileSync(path.join(HERE, 'ledger-absence-cases.json'), 'utf8'))
    return tableCache
}

export function isAbsence(entry) {
    return String(entry?.id ?? '').startsWith(ABSENCE_PREFIX)
}

/** Rows the modded lane proves (proof_modded_absence.py) on a Fabric server of the gated version; no Bukkit build runs there. */
export const MODDED_LANE = 'modded'
export const MODDED_RUNNER = 'bukkit/src/test/client/ui/proof_modded_lane.py'
export const MODDED_SURFACES = Object.freeze({
    skillMenu: ['adaptation'], masterworkMenu: ['adaptation', 'mastery'], guide: ['adaptation'], learn: ['adaptation'],
    give: ['adaptation'], recipe: ['adaptation'], permissions: ['adaptation'],
})

export function isModdedRow(row) {
    return row?.lane === MODDED_LANE
}

/**
 * Item rows (kind item): an item registered only where declared content exists is offered by no Bukkit path. give:
 * /adapt give under each listed name; registry: vanilla /give of the item id; mix: the Witch's Shelf pour that would
 * make it (row.item names the item whose obtainer pours it) leaves a plain vanilla potion.
 */
export const ITEM_SURFACES = Object.freeze(['give', 'registry', 'mix'])
const GIVE_REPLY = /is not an Adapt item id or category|Gave \d+|Given/
const REGISTRY_REPLY = /Unknown item|Gave \d+/

function itemRowProblems(row) {
    const problems = []
    for (const key of ['target', 'control', 'skill', 'item']) if (typeof row[key] !== 'string' || !row[key]) problems.push(`no ${key}`)
    if (row.target === row.control) problems.push('control equals target')
    if (!Array.isArray(row.versions) || !row.versions.length) problems.push('no versions')
    if (!Array.isArray(row.surfaces) || !row.surfaces.length) problems.push('no surfaces')
    for (const surface of row.surfaces ?? []) if (!ITEM_SURFACES.includes(surface)) problems.push(`unknown item surface ${surface}`)
    if ((row.surfaces ?? []).includes('give') && !(row.give?.target?.length && row.give?.control?.length)) problems.push('surface give needs give.target and give.control')
    if ((row.surfaces ?? []).includes('registry') && !row.registry?.control) problems.push('surface registry needs registry.control')
    return problems
}

/** Problems of one row, empty when it is runnable: known kind, both subjects, surfaces that fit the kind, versions. */
export function rowProblems(row) {
    const problems = []
    if (!row || typeof row !== 'object') return ['no row']
    if (isModdedRow(row)) return moddedRowProblems(row)
    if (row.kind === 'item') return itemRowProblems(row)
    if (!['adaptation', 'signature', 'mastery', 'skill'].includes(row.kind)) problems.push(`unknown kind ${row.kind}`)
    if (typeof row.target !== 'string' || !row.target) problems.push('no target')
    if (typeof row.control !== 'string' || !row.control) problems.push('no control')
    if (row.target === row.control) problems.push('control equals target')
    if (typeof row.skill !== 'string' || !row.skill) problems.push('no skill')
    if (!Array.isArray(row.versions) || !row.versions.length) problems.push('no versions')
    if (!Array.isArray(row.surfaces) || !row.surfaces.length) problems.push('no surfaces')
    for (const surface of row.surfaces ?? []) {
        if (!SURFACES[surface]) problems.push(`unknown surface ${surface}`)
        else if (!SURFACES[surface].includes(row.kind)) problems.push(`surface ${surface} does not read a ${row.kind}`)
    }
    if (row.kind === 'signature' && !(Array.isArray(row.mutate) && row.mutate.length === 2)) problems.push('a signature row needs mutate [lead, partner]')
    if (row.kind === 'signature' && (row.surfaces ?? []).includes('skillMenu') && !row.menu) problems.push('a signature skillMenu needs menu (the mutated skill id)')
    return problems
}

const LISTED = { give: 'give', recipe: 'recipes', guide: 'guide' }

/** Problems of a modded row: the Bukkit checks plus a reference version where the subject exists, and the listed names per side. */
function moddedRowProblems(row) {
    const problems = []
    if (!['adaptation', 'mastery'].includes(row.kind)) problems.push(`unknown kind ${row.kind}`)
    for (const key of ['target', 'control', 'skill', 'reference']) if (typeof row[key] !== 'string' || !row[key]) problems.push(`no ${key}`)
    if (row.target === row.control) problems.push('control equals target')
    if (!Array.isArray(row.versions) || !row.versions.length) problems.push('no versions')
    if ((row.versions ?? []).includes(row.reference)) problems.push('the reference version is a gated version')
    if (!Array.isArray(row.surfaces) || !row.surfaces.length) problems.push('no surfaces')
    for (const surface of row.surfaces ?? []) {
        if (!MODDED_SURFACES[surface]) problems.push(`unknown surface ${surface}`)
        else if (!MODDED_SURFACES[surface].includes(row.kind)) problems.push(`surface ${surface} does not read a ${row.kind}`)
        else if (LISTED[surface] && !(row[LISTED[surface]]?.target?.length && row[LISTED[surface]]?.control?.length)) {
            problems.push(`surface ${surface} needs ${LISTED[surface]}.target and ${LISTED[surface]}.control`)
        }
    }
    return problems
}

/** Why the row cannot run on this server version, or null. */
export function versionProblem(row, version) {
    if (!version) return 'ADAPT_QA_MINECRAFT_VERSION is not set'
    return row.versions.includes(version) ? null : `checks Minecraft ${row.versions.join(', ')}; this server runs ${version}`
}

/** The element id a surface lists a subject under. */
export function elementId(surface, kind, id) {
    if (surface === 'skillMenu') return `ada-${id}`
    if (surface === 'skillsMenu') return `skill-${id.replace(/^adapt:/, '')}`
    if (surface === 'masterworkMenu') return kind === 'mastery' ? `entry-mastery:${id}` : `entry-${id}`
    return null
}

/** Use permission node of an id, as UsePermissions.useNode writes it. */
export function permissionNode(id) {
    const [namespace, rest] = id.includes(':') ? id.split(/:(.*)/s) : ['adapt', id]
    return `adapt.use.${namespace}.${rest.replace(/\//g, '.')}`
}

/** Permission nodes printed after the last "Permissions:" marker of a log slice; null when the marker is missing. */
export function printedNodes(text) {
    const at = String(text ?? '').lastIndexOf('Permissions:')
    if (at < 0) return null
    return new Set(String(text).slice(at).match(/adapt\.use\.[A-Za-z0-9_.\-]+/g) ?? [])
}

/**
 * Per subject, whether each surface offers it: { target: {surface: bool}, control: {surface: bool} }, plus the surfaces
 * whose read did not complete. A surface counts as read only when its snapshot is complete.
 */
export function evaluate(row, snapshots) {
    const target = {}
    const control = {}
    const incomplete = []
    for (const surface of row.surfaces) {
        const snapshot = snapshots[surface]
        if (!snapshot?.complete) {
            incomplete.push(surface)
            continue
        }
        target[surface] = Boolean(snapshot.target)
        control[surface] = Boolean(snapshot.control)
    }
    return { target, control, incomplete }
}

/**
 * The paired control: the control subject's offers (positive) against the gated subject's (negative), both read from the
 * same snapshots. setupOk needs every surface read completely and the control offered on each, so a broken menu or probe
 * can never stand in for absence.
 */
export function controlOf(row, evaluation) {
    const { target, control, incomplete } = evaluation
    const offeredEverywhere = row.surfaces.every(surface => control[surface] === true)
    const setupOk = incomplete.length === 0 && offeredEverywhere
    return {
        ran: true, setupOk, measure: `offered on ${row.surfaces.join('+')}`,
        positive: control, negative: target,
        differs: setupOk && JSON.stringify(control) !== JSON.stringify(target),
        positivePath: `${row.control} (registered on this server)`, negativePath: `${row.target} (gated: ${row.gate})`,
    }
}

/** pass when the gated subject is offered on no surface and the control on every one. */
export function verdictOf(row, evaluation) {
    const control = controlOf(row, evaluation)
    if (evaluation.incomplete.length) return { status: 'fail', reason: `surface read incomplete: ${evaluation.incomplete.join(', ')}`, control }
    const missing = row.surfaces.filter(surface => evaluation.control[surface] !== true)
    if (missing.length) return { status: 'fail', reason: `control ${row.control} not offered on ${missing.join(', ')}: the probe cannot tell absence apart`, control }
    const offered = row.surfaces.filter(surface => evaluation.target[surface] !== false)
    if (offered.length) return { status: 'fail', reason: `${row.target} is offered on ${offered.join(', ')} although ${row.gate}`, control }
    return { status: 'pass', control }
}

// ---- live probes -----------------------------------------------------------------------------------------------------

function session(ctx) {
    const transcript = []
    const prefix = randomBytes(3).toString('hex')
    let sequence = 0
    return {
        transcript,
        async exploit(action, ...args) {
            const token = `a${prefix}${(++sequence).toString(36)}`
            const command = ['/adaptqa proof exploit', playerName(ctx.actor), action, ...args.map(String), token].join(' ')
            try {
                const reply = await fixtureJson(ctx.context, command, `PROOF ${token}`, 20000)
                transcript.push({ command, reply })
                return reply
            } catch (error) {
                transcript.push({ command, error: error.message })
                return { ok: false, error: error.message }
            }
        },
        async op(command, expected = /./, timeoutMs = 5000) {
            try {
                await ctx.context.command(command, expected, timeoutMs)
                transcript.push({ command })
                return true
            } catch (error) {
                transcript.push({ command, error: error?.message ?? String(error) })
                return false
            }
        },
        async qa(method, ...args) {
            try {
                const reply = await ctx.qa[method](ctx.actor, ...args)
                transcript.push({ qa: method, args, reply })
                return reply
            } catch (error) {
                transcript.push({ qa: method, args, error: error.message })
                return { ok: false, error: error.message }
            }
        },
    }
}

const elementIds = reply => (reply?.elements ?? []).map(element => String(element.id))
const pageInfo = reply => (reply?.elements ?? []).find(element => element.id === 'page-info')?.name ?? null

/** Reads every page of the open menu once `anchor` ids show it arrived: { complete, ids, pages }. */
async function walkMenu(ctx, run, anchor, first = null) {
    let reply = first
    const deadline = Date.now() + 8000
    while (!(reply?.ok && elementIds(reply).some(anchor))) {
        if (Date.now() > deadline) return { complete: false, reason: 'menu did not open', last: reply }
        await ctx.context.sleep(400)
        reply = await run.exploit('elements')
    }
    const ids = new Set()
    const pages = []
    for (let page = 0; page < MAX_PAGES; page++) {
        for (const id of elementIds(reply)) ids.add(id)
        pages.push(pageInfo(reply))
        const next = (reply.elements ?? []).find(element => element.id === 'page-next' && element.clickable)
        if (!next) return { complete: true, ids, pages }
        const before = pageInfo(reply)
        const bot = ctx.actor.bot
        try {
            await ctx.context.waitUntil(() => bot.currentWindow?.slots?.[next.slot], { label: 'menu page-next reached the bot', timeoutMs: 5000 })
            await bot.clickWindow(next.slot, 0, 0)
        } catch (error) {
            return { complete: false, reason: `page-next click failed: ${error.message}`, ids, pages }
        }
        const turned = Date.now() + 5000
        do {
            await ctx.context.sleep(400)
            reply = await run.exploit('elements')
        } while (Date.now() < turned && (!reply?.ok || pageInfo(reply) === before))
        if (!reply?.ok || pageInfo(reply) === before) return { complete: false, reason: 'page did not turn', ids, pages }
    }
    return { complete: false, reason: `more than ${MAX_PAGES} pages`, ids, pages }
}

function closeWindow(ctx) {
    const bot = ctx.actor.bot
    if (bot.currentWindow) bot.closeWindow(bot.currentWindow)
}

async function listed(ctx, run, row, surface, open, anchor) {
    closeWindow(ctx)
    const first = await open()
    const walked = await walkMenu(ctx, run, anchor, first)
    const shown = id => walked.ids?.has(elementId(surface, row.kind, id)) ?? false
    return { complete: walked.complete, reason: walked.reason, pages: walked.pages, target: shown(row.target), control: shown(row.control), seen: walked.ids?.size ?? 0 }
}

async function learnable(run, id) {
    const reply = await run.qa('learn', id, 1)
    if (reply?.ok) {
        await run.qa('learn', id, 0)
        return { observed: true, learnable: true }
    }
    if (HOLD_NONE.test(reply?.error ?? '')) return { observed: true, learnable: false, error: reply.error }
    if (reply?.refused) return { observed: true, learnable: false, refused: reply.refused }
    return { observed: false, error: reply?.error }
}

async function permissionList(ctx, run, command) {
    const file = path.join(ctx.context.report?.server?.directory ?? '', 'logs/latest.log')
    let offset
    try { offset = fs.statSync(file).size } catch (error) { return { complete: false, reason: `no server log: ${error.message}` } }
    await run.op(command, /./, 8000)
    const deadline = Date.now() + 8000
    let nodes = null
    while (Date.now() < deadline) {
        await ctx.context.sleep(400)
        const text = fs.readFileSync(file).subarray(offset).toString('utf8')
        nodes = printedNodes(text)
        if (nodes?.size) break
    }
    if (!nodes?.size) return { complete: false, reason: `${command} printed no permission list` }
    return { complete: true, count: nodes.size, nodes }
}

/** Reads every surface of the row for both subjects. */
export async function readSurfaces(ctx, row, run) {
    const actor = playerName(ctx.actor)
    const snapshots = {}
    for (const surface of row.surfaces) {
        if (surface === 'skillMenu') {
            const target = row.kind === 'signature' ? row.menu : row.skill
            snapshots[surface] = await listed(ctx, run, row, surface, async () => {
                await run.op(`/adapt gui target=${target} player=${actor} force=true`, /./, 8000)
                return null
            }, id => id.startsWith('ada-'))
        } else if (surface === 'skillsMenu') {
            snapshots[surface] = await listed(ctx, run, row, surface, async () => {
                await run.op(`/adapt gui target=main player=${actor} force=true`, /./, 8000)
                return null
            }, id => id.startsWith('skill-'))
        } else if (surface === 'masterworkMenu') {
            snapshots[surface] = await listed(ctx, run, row, surface, () => run.exploit('menu', 'masterwork', row.skill), id => id.startsWith('entry-'))
        } else if (surface === 'learn') {
            const target = await learnable(run, row.target)
            const control = await learnable(run, row.control)
            snapshots[surface] = { complete: target.observed && control.observed, target: target.learnable, control: control.learnable, detail: { target, control } }
        } else if (surface === 'buy') {
            const target = await run.qa('mastery', row.target, 'buy')
            const control = await run.qa('mastery', row.control, 'buy')
            const read = reply => typeof reply?.result === 'string'
            snapshots[surface] = { complete: read(target) && read(control), target: target?.result === 'BOUGHT', control: control?.result === 'BOUGHT',
                detail: { target: target?.result ?? target?.error, control: control?.result ?? control?.error } }
        } else if (surface === 'permissions') {
            const printed = await permissionList(ctx, run, row.kind === 'skill' ? '/adapt debug skill-permissions' : '/adapt debug adaptation-permissions')
            snapshots[surface] = printed.complete
                ? { complete: true, target: printed.nodes.has(permissionNode(row.target)), control: printed.nodes.has(permissionNode(row.control)), count: printed.count }
                : { complete: false, reason: printed.reason }
        }
    }
    closeWindow(ctx)
    return snapshots
}

/** Proves one absence id: the gated subject is offered on no surface while the control is offered on all of them. */
export async function proveAbsence(entry, ctx, table = absenceTable()) {
    const row = table[entry.id]
    const problems = rowProblems(row)
    if (problems.length) return { status: 'fail', evidence: { reason: `absence row of ${entry.id}: ${problems.join('; ')}` } }
    if (isModdedRow(row)) return { status: 'blocked', evidence: { reason: `modded lane owns ${entry.id}: python3 ${MODDED_RUNNER} --ids ${entry.id}`, gate: row.gate } }
    const versionReason = versionProblem(row, process.env.ADAPT_QA_MINECRAFT_VERSION)
    if (versionReason) return { status: 'blocked', evidence: { reason: versionReason, gate: row.gate } }
    if (row.kind === 'item') return proveItemAbsence(row, ctx)
    const run = session(ctx)
    const steps = {}
    await run.qa('debug', true)
    try {
        if (row.surfaces.some(surface => surface === 'masterworkMenu' || surface === 'buy')) {
            steps.skill = await run.qa('skill', row.skill, 30)
            steps.knowledge = await run.qa('knowledge', row.skill, 500)
            steps.masterwork = await run.qa('masterwork', row.skill, true)
        }
        if (row.kind === 'signature') {
            steps.mutate = await run.qa('mutate', row.mutate[0], row.mutate[1])
        }
        const snapshots = await readSurfaces(ctx, row, run)
        const evaluation = evaluate(row, snapshots)
        const outcome = verdictOf(row, evaluation)
        const shown = Object.fromEntries(Object.entries(snapshots).map(([surface, snapshot]) => [surface, { ...snapshot, nodes: undefined }]))
        const evidence = { gate: row.gate, target: row.target, controlSubject: row.control, offered: evaluation, snapshots: shown, steps,
            control: outcome.control, transcript: run.transcript }
        if (outcome.status === 'pass') return { status: 'pass', evidence }
        return { status: 'fail', evidence: { ...evidence, reason: outcome.reason, serverErrors: await ctx.errorsSince?.() } }
    } finally {
        await run.qa('debug', false)
        if (row.kind === 'signature') await run.qa('unmutate', 'all')
    }
}

/** The line a command's reply matched, or null when none did in time. */
async function replyOf(ctx, run, command, expected) {
    try {
        const line = await ctx.context.command(command, expected, 8000)
        run.transcript.push({ command, reply: line })
        return typeof line === 'string' ? line : null
    } catch (error) {
        run.transcript.push({ command, error: error?.message ?? String(error) })
        return null
    }
}

/** Reads the item surfaces: give and registry by command replies, mix by pouring through the item's own obtainer. */
export async function readItemSurfaces(ctx, row, run) {
    const actor = playerName(ctx.actor)
    const snapshots = {}
    for (const surface of row.surfaces) {
        if (surface === 'give') {
            const read = async name => {
                const line = await replyOf(ctx, run, `/adapt give ${name} amount=1 player=${actor}`, GIVE_REPLY)
                return { name, observed: line !== null, given: line !== null && !/is not an Adapt item/.test(line), reply: line }
            }
            const target = []
            for (const name of row.give.target) target.push(await read(name))
            const control = []
            for (const name of row.give.control) control.push(await read(name))
            await run.op(`/clear ${actor}`, /./, 5000)
            snapshots.give = { complete: [...target, ...control].every(item => item.observed), target: target.some(item => item.given), control: control.every(item => item.given), detail: { target, control } }
        } else if (surface === 'registry') {
            const read = async id => {
                const line = await replyOf(ctx, run, `/give ${actor} ${id} 1`, REGISTRY_REPLY)
                return { id, observed: line !== null, registered: line !== null && !/Unknown item/.test(line), reply: line }
            }
            const target = await read(row.target)
            const control = await read(row.registry.control)
            await run.op(`/clear ${actor}`, /./, 5000)
            snapshots.registry = { complete: target.observed && control.observed, target: target.registered, control: control.registered, detail: { target, control } }
        } else if (surface === 'mix') {
            snapshots.mix = await pourMix(ctx, row)
        }
    }
    return snapshots
}

/**
 * The item's obtainer run as the item cases run it: it pours the Witch's Shelf mix and blocks when the pour stays a
 * plain vanilla potion. target: the Adapt item came out; control: the pour happened (two bottles became one).
 */
async function pourMix(ctx, row) {
    const actions = await import('./ledger-item-actions.mjs')
    const { OBTAINERS } = await import('./ledger-item-extra.mjs')
    const obtain = OBTAINERS[row.item]
    if (typeof obtain !== 'function') return { complete: false, reason: `no obtainer for ${row.item}` }
    const env = await actions.createEnv(ctx, { id: `${row.item}#mixed_throw`, item: row.item, kind: 'item-interaction' }, { id: row.item, give: null })
    let custom = false
    let error = null
    try {
        const reset = await actions.qaCall(env, 'reset')
        if (reset?.ok !== true) throw new Error(`qa reset refused before obtaining ${row.item}: ${JSON.stringify(reset).slice(0, 200)}`)
        await obtain(env, 1)
        custom = true
    } catch (thrown) {
        if (!(thrown instanceof actions.Blocked)) error = String(thrown?.message ?? thrown).slice(0, 300)
    } finally {
        await actions.disposeEnv(env)
    }
    const poured = env.steps.some(step => step.label === 'two splash potions mix into one mixed splash in the brewing stand' && step.ok !== false)
        || env.steps.some(step => /poured as a vanilla splash potion/.test(step.label ?? ''))
        || custom
    const plain = env.steps.find(step => /poured as a vanilla splash potion/.test(step.label ?? ''))
    return { complete: error === null || custom || Boolean(plain), target: custom, control: poured, plainMix: plain?.mix ?? null,
        ...(error ? { reason: error } : {}), steps: env.steps.slice(-12) }
}

/** Proves an item row: the item is offered on no surface, the control is on every one. */
async function proveItemAbsence(row, ctx) {
    const run = session(ctx)
    const snapshots = await readItemSurfaces(ctx, row, run)
    const evaluation = evaluate(row, snapshots)
    const outcome = verdictOf(row, evaluation)
    const evidence = { gate: row.gate, target: row.target, controlSubject: row.control, offered: evaluation, snapshots, control: outcome.control, transcript: run.transcript }
    if (outcome.status === 'pass') return { status: 'pass', evidence }
    return { status: 'fail', evidence: { ...evidence, reason: outcome.reason, serverErrors: await ctx.errorsSince?.() } }
}
